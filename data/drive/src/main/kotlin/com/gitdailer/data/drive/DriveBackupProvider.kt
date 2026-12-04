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
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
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
 * Backs up to a visible "Git Dailer" folder in the user's Google Drive with scope drive.file: the
 * app can only see files it created itself, never the user's other documents (or files of other
 * apps sharing the same Google Cloud project). Auth uses Google Identity Services'
 * AuthorizationClient, so no client ID lives in the code: Google matches the OAuth client by package
 * name and signing certificate, configured once in Google Cloud Console (docs/DRIVE_BACKUP.md).
 */
@Singleton
class DriveBackupProvider @Inject constructor() : CloudBackupProvider {
    override val displayName: String = "Google Drive"

    private val request: AuthorizationRequest =
        AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE_FILE))).build()

    override suspend fun authorize(activity: Activity): CloudAuth = runCatching {
        toAuth(Identity.getAuthorizationClient(activity).authorize(request).await())
    }.getOrElse { CloudAuth.Failed(it.message) }

    override suspend fun completeAuthorization(context: Context, data: Intent?): CloudAuth = runCatching {
        toAuth(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data))
    }.getOrElse { CloudAuth.Failed(it.message) }

    override suspend fun upload(context: Context, json: String): Result<Long> = withToken(context) { token ->
        put(token, FILE_NAME, "application/json", json.toByteArray(Charsets.UTF_8))
    }

    /** Saves (replaces by name) any file in the "Git Dailer" folder, e.g. a contacts .vcf. */
    override suspend fun uploadFile(context: Context, name: String, mimeType: String, bytes: ByteArray): Result<Long> = withToken(context) { token ->
        put(token, name, mimeType, bytes)
    }

    private fun put(token: String, name: String, mimeType: String, body: ByteArray): Long {
        val folder = folderId(token, create = true)!!
        val existing = findFileId(token, name, folder)
        val conn = if (existing == null) {
            val boundary = "gitdailer" + System.nanoTime()
            val meta = """{"name":${DriveJson.quote(name)},"parents":["$folder"],"mimeType":${DriveJson.quote(mimeType)}}"""
            val payload = buildString {
                append("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n")
                append("--$boundary\r\nContent-Type: $mimeType\r\n\r\n")
            }.toByteArray() + body + "\r\n--$boundary--\r\n".toByteArray()
            open("$UPLOAD/files?uploadType=multipart&fields=id,modifiedTime", "POST", token).apply {
                setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
                doOutput = true; outputStream.use { it.write(payload) }
            }
        } else {
            open("$UPLOAD/files/$existing?uploadType=media&fields=id,modifiedTime", "PATCH", token).apply {
                setRequestProperty("Content-Type", mimeType)
                doOutput = true; outputStream.use { it.write(body) }
            }
        }
        return DriveJson.modifiedTime(conn.readOk()) ?: System.currentTimeMillis()
    }

    /** The app's own "Git Dailer" folder (drive.file only ever lists files this app created). */
    private fun folderId(token: String, create: Boolean): String? {
        val q = "name='$FOLDER_NAME' and mimeType='$FOLDER_MIME' and trashed=false"
        DriveJson.firstId(open("$API/files?q=${enc(q)}&fields=files(id)&pageSize=1", "GET", token).readOk())?.let { return it }
        if (!create) return null
        val conn = open("$API/files?fields=id", "POST", token).apply {
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            doOutput = true
            outputStream.use { it.write("""{"name":"$FOLDER_NAME","mimeType":"$FOLDER_MIME"}""".toByteArray()) }
        }
        return DriveJson.firstId(conn.readOk())
    }

    override suspend fun latest(context: Context): Result<Long?> = withToken(context) { token ->
        val folder = folderId(token, create = false) ?: return@withToken null
        val q = "name='$FILE_NAME' and '$folder' in parents and trashed=false"
        val list = open("$API/files?q=${enc(q)}&fields=files(id,modifiedTime)&orderBy=modifiedTime%20desc&pageSize=1", "GET", token).readOk()
        DriveJson.modifiedTime(list)
    }

    override suspend fun download(context: Context): Result<String?> = withToken(context) { token ->
        val folder = folderId(token, create = false) ?: return@withToken null
        val id = findFileId(token, FILE_NAME, folder) ?: return@withToken null
        open("$API/files/$id?alt=media", "GET", token).readOk()
    }

    override suspend fun delete(context: Context): Result<Unit> = withToken(context) { token ->
        folderId(token, create = false)?.let { f -> findFileId(token, FILE_NAME, f)?.let { open("$API/files/$it", "DELETE", token).readOk() } }
        Unit
    }

    /** Delete account: optionally removes the whole "Git Dailer" folder, then revokes the Drive grant. */
    override suspend fun disconnect(context: Context, accountEmail: String?, deleteFiles: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (deleteFiles) {
                val token = token(context)
                folderId(token, create = false)?.let { open("$API/files/$it", "DELETE", token).readOk() }
            }
            if (accountEmail != null) {
                val req = RevokeAccessRequest.builder()
                    .setAccount(android.accounts.Account(accountEmail, "com.google"))
                    .setScopes(listOf(Scope(SCOPE_FILE))).build()
                Identity.getAuthorizationClient(context).revokeAccess(req).await()
            }
            Unit
        }.onFailure { AppLog.w("drive disconnect", it) }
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

    private fun findFileId(token: String, name: String, folder: String): String? {
        val q = "name=${DriveJson.queryLiteral(name)} and '$folder' in parents and trashed=false"
        return DriveJson.firstId(open("$API/files?q=${enc(q)}&fields=files(id)&pageSize=1", "GET", token).readOk())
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
        /** Only files this app creates; the one Drive scope on the shared GIANT ROCK consent screen. */
        const val SCOPE_FILE = "https://www.googleapis.com/auth/drive.file"
        const val FOLDER_NAME = "Git Dailer"
        private const val FOLDER_MIME = "application/vnd.google-apps.folder"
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
    /** A JSON string literal. */
    fun quote(s: String): String = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    /** A Drive query string literal ('...' with \ and ' escaped). */
    fun queryLiteral(s: String): String = "'" + s.replace("\\", "\\\\").replace("'", "\\'") + "'"
    fun modifiedTime(json: String): Long? = MODIFIED.find(json)?.groupValues?.get(1)?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }
}
