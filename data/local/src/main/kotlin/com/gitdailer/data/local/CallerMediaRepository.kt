package com.gitdailer.data.local

import android.content.Context
import android.net.Uri
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

enum class CallerMediaKind { VIDEO, ANIMATED, IMAGE }

data class CallerMedia(val lookupKey: String, val file: File, val kind: CallerMediaKind)

sealed interface CallerMediaResult {
    data class Saved(val media: CallerMedia) : CallerMediaResult
    data object TooLarge : CallerMediaResult
    data object Unsupported : CallerMediaResult
    data object Failed : CallerMediaResult
}

/**
 * Per-contact calling-screen media. The picked file is copied into app-private storage so it keeps
 * working after the original is moved or the picker's read grant expires; nothing leaves the device.
 */
@Singleton
class CallerMediaRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: CallerMediaDao,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private val dir: File get() = File(context.filesDir, "caller_media").apply { mkdirs() }

    fun observe(lookupKey: String): Flow<CallerMedia?> = dao.observe(lookupKey).map { it?.toModel() }

    suspend fun get(lookupKey: String): CallerMedia? = withContext(io) { dao.get(lookupKey)?.toModel() }

    suspend fun set(lookupKey: String, source: Uri): CallerMediaResult = withContext(io) {
        val resolver = context.contentResolver
        val mime = resolver.getType(source).orEmpty()
        val kind = kindOf(mime) ?: return@withContext CallerMediaResult.Unsupported
        val size = runCatching { resolver.openAssetFileDescriptor(source, "r")?.use { it.length } }.getOrNull() ?: -1L
        if (size > MAX_BYTES) return@withContext CallerMediaResult.TooLarge
        val target = File(dir, fileName(lookupKey, mime))
        val tmp = File(dir, target.name + ".part")
        try {
            var copied = 0L
            resolver.openInputStream(source)?.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        copied += n
                        if (copied > MAX_BYTES) return@withContext CallerMediaResult.TooLarge.also { tmp.delete() }
                        out.write(buf, 0, n)
                    }
                }
            } ?: return@withContext CallerMediaResult.Failed
            dao.get(lookupKey)?.let { old -> if (old.path != target.path) File(old.path).delete() }
            if (!tmp.renameTo(target)) { tmp.copyTo(target, overwrite = true); tmp.delete() }
            dao.upsert(CallerMediaEntity(lookupKey, target.path, kind.name, System.currentTimeMillis()))
            CallerMediaResult.Saved(CallerMedia(lookupKey, target, kind))
        } catch (e: Exception) {
            AppLog.w("caller media copy failed", e)
            tmp.delete()
            CallerMediaResult.Failed
        }
    }

    suspend fun rekey(old: String, new: String) = withContext(io) { dao.rekey(old, new) }

    suspend fun remove(lookupKey: String) = withContext(io) {
        dao.get(lookupKey)?.let { File(it.path).delete() }
        dao.delete(lookupKey)
    }

    private fun CallerMediaEntity.toModel(): CallerMedia? {
        val f = File(path)
        if (!f.exists()) return null
        return CallerMedia(lookupKey, f, runCatching { CallerMediaKind.valueOf(kind) }.getOrDefault(CallerMediaKind.IMAGE))
    }

    companion object {
        /** Keeps storage reasonable; a 15-second 1080p clip is typically well under this. */
        const val MAX_BYTES = 40L * 1024 * 1024

        fun kindOf(mime: String): CallerMediaKind? = when {
            mime.startsWith("video/") -> CallerMediaKind.VIDEO
            mime == "image/gif" || mime == "image/webp" -> CallerMediaKind.ANIMATED
            mime.startsWith("image/") -> CallerMediaKind.IMAGE
            else -> null
        }

        internal fun fileName(lookupKey: String, mime: String): String {
            val hash = MessageDigest.getInstance("SHA-256").digest(lookupKey.toByteArray()).joinToString("") { "%02x".format(it) }.take(24)
            val ext = when {
                mime.startsWith("video/") -> mime.substringAfter('/').substringBefore(';').ifBlank { "mp4" }
                else -> mime.substringAfter('/').ifBlank { "img" }
            }
            return "$hash.$ext"
        }
    }
}
