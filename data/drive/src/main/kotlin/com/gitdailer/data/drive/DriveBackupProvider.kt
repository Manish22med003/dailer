package com.gitdailer.data.drive

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.CloudAuth
import com.gitdailer.core.common.CloudBackupProvider
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Backs up to the app's hidden folder in the user's Google Drive (scope drive.appdata: the app can
 * see only its own file, never the user's documents). Auth uses Google Identity Services'
 * AuthorizationClient, so no client ID lives in the code: Google matches the OAuth client by package
 * name and signing certificate, configured once in Google Cloud Console (docs/DRIVE_BACKUP.md).
 */
@Singleton
class DriveBackupProvider @Inject constructor() : CloudBackupProvider {
    override val displayName: String = "Google Drive"

    private val request: AuthorizationRequest =
        AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE_APPDATA))).build()

    override suspend fun authorize(activity: Activity): CloudAuth = runCatching {
        toAuth(Identity.getAuthorizationClient(activity).authorize(request).await())
    }.getOrElse { CloudAuth.Failed(it.message) }

    override suspend fun completeAuthorization(context: Context, data: Intent?): CloudAuth = runCatching {
        toAuth(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data))
    }.getOrElse { CloudAuth.Failed(it.message) }

    override suspend fun upload(context: Context, json: String): Result<Long> = withToken(context) { token ->
        val existing = findFileId(token)
        val body = json.toByteArray(Charsets.UTF_8)
        val conn = if (existing == null) {
            // Multipart create in appDataFolder.
            val boundary = "gitdailer" + System.nanoTime()
            val meta = """{"name":"$FILE_NAME","parents":["appDataFolder"],"mimeType":"application/json"}"""
            val payload = buildString {
                append("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n")
                append("--$boundary\r\nContent-Type: application/json\r\n\r\n")
            }.toByteArray() + body + "\r\n--$boundary--\r\n".toByteArray()
            open("$UPLOAD/files?uploadType=multipart&fields=id,modifiedTime", "POST", token).apply {
                setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
                doOutput = true; outputStream.use { it.write(payload) }
            }
        } else {
            open("$UPLOAD/files/$existing?uploadType=media&fields=id,modifiedTime", "PATCH", token).apply {
                setRequestProperty("Content-Type", "application/json")
                doOutput = true; outputStream.use { it.write(body) }
            }
        }
        DriveJson.modifiedTime(conn.readOk()) ?: System.currentTimeMillis()
    }

    override suspend fun latest(context: Context): Result<Long?> = withToken(context) { token ->
        val list = open("$API/files?spaces=appDataFolder&q=${enc("name='$FILE_NAME'")}&fields=files(id,modifiedTime)&orderBy=modifiedTime%20desc&pageSize=1", "GET", token).readOk()
        DriveJson.modifiedTime(list)
    }

    override suspend fun download(context: Context): Result<String?> = withToken(context) { token ->
        val id = findFileId(token) ?: return@withToken null
        open("$API/files/$id?alt=media", "GET", token).readOk()
    }

    override suspend fun delete(context: Context): Result<Unit> = withToken(context) { token ->
        findFileId(token)?.let { open("$API/files/$it", "DELETE", token).readOk() }
        Unit
    }

    // ---------------------------------------------------------------------------------------

    private fun toAuth(r: AuthorizationResult): CloudAuth = when {
        r.hasResolution() -> r.pendingIntent?.intentSender?.let { CloudAuth.NeedsConsent(it) } ?: CloudAuth.Failed("consent unavailable")
        r.accessToken != null -> CloudAuth.Ready
        else -> CloudAuth.Failed("no access token")
    }

    /** A fresh token without UI; fails if the user hasn't granted access yet. */
    private suspend fun token(context: Context): String {
        val r = Identity.getAuthorizationClient(context).authorize(request).await()
        if (r.hasResolution()) throw IOException("Google Drive access not granted")
        return r.accessToken ?: throw IOException("no access token")
    }

    private suspend fun <T> withToken(context: Context, block: (String) -> T): Result<T> = withContext(Dispatchers.IO) {
        runCatching { block(token(context)) }.onFailure { AppLog.w("drive backup", it) }
    }

    private fun findFileId(token: String): String? {
        val list = open("$API/files?spaces=appDataFolder&q=${enc("name='$FILE_NAME'")}&fields=files(id)&pageSize=1", "GET", token).readOk()
        return DriveJson.firstId(list)
    }

    private fun open(url: String, method: String, token: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            if (method == "PATCH") { requestMethod = "POST"; setRequestProperty("X-HTTP-Method-Override", "PATCH") } else requestMethod = method
            setRequestProperty("Authorization", "Bearer $token")
            connectTimeout = 15_000; readTimeout = 30_000
        }

    private fun HttpURLConnection.readOk(): String = try {
        val code = responseCode
        if (code !in 200..299) {
            val err = errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            throw IOException("Drive HTTP $code ${err.take(200)}")
        }
        inputStream.bufferedReader().use { it.readText() }
    } finally { disconnect() }

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resumeWithException(it) }
        addOnCanceledListener { cont.cancel() }
    }

    companion object {
        const val SCOPE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"
        const val FILE_NAME = "git-dailer-backup.json"
        private const val API = "https://www.googleapis.com/drive/v3"
        private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
    }
}

/** Tiny parsing of Drive's JSON replies (org.json is available on Android; kept pure for tests). */
internal object DriveJson {
    private val ID = Regex("\"id\"\\s*:\\s*\"([^\"]+)\"")
    private val MODIFIED = Regex("\"modifiedTime\"\\s*:\\s*\"([^\"]+)\"")
    fun firstId(json: String): String? = ID.find(json)?.groupValues?.get(1)
    fun modifiedTime(json: String): Long? = MODIFIED.find(json)?.groupValues?.get(1)?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }
}
