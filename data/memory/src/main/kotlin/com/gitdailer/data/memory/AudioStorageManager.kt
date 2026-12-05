package com.gitdailer.data.memory

import android.content.Context
import android.media.MediaDataSource
import com.gitdailer.domain.memory.StreamCipher
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** An encrypted audio file and the wrapped key that opens it. */
data class StoredAudio(val relPath: String, val wrappedKey: String, val bytes: Long)

/**
 * Keeps conversation audio encrypted on disk. Each file has its own random AES-256 key, wrapped by the
 * Keystore key and stored in the database; the file itself is a [StreamCipher] stream. Audio lives in
 * no-backup storage so Android's cloud backup never copies it. Plaintext audio is never written to disk:
 * recordings are encrypted as they are encoded, imports as they are copied, and playback and decoding
 * read through [EncryptedMediaDataSource].
 */
@Singleton
class AudioStorageManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cipher: MemoryCipher,
) {
    val dir: File get() = File(context.noBackupFilesDir, "memory-audio").apply { mkdirs() }

    fun file(relPath: String) = File(dir, relPath.substringAfterLast('/'))

    /** A writer for a new recording. Close it to finish the file; an unclosed file can still be recovered. */
    class NewAudio(val relPath: String, val wrappedKey: String, val writer: StreamCipher.Writer, val file: File)

    fun newWriter(): NewAudio {
        val key = StreamCipher.newKey()
        val name = UUID.randomUUID().toString() + ".gda"
        val f = File(dir, name)
        val writer = StreamCipher.Writer(BufferedOutputStream(FileOutputStream(f), StreamCipher.CHUNK), key)
        return NewAudio(name, cipher.wrapKey(key), writer, f).also { key.fill(0) }
    }

    /** Copies and encrypts an imported or shared file. Fails cleanly (no partial file left) on error. */
    fun importStream(input: InputStream, maxBytes: Long = MAX_IMPORT): StoredAudio {
        val n = newWriter()
        try {
            n.writer.use { w ->
                val buf = ByteArray(64 * 1024); var total = 0L
                while (true) {
                    val r = input.read(buf); if (r < 0) break
                    total += r
                    if (total > maxBytes) throw IOException("too large")
                    w.write(buf, 0, r)
                }
            }
            return StoredAudio(n.relPath, n.wrappedKey, n.file.length())
        } catch (e: Exception) {
            n.file.delete(); throw e
        }
    }

    fun openReader(relPath: String, wrappedKey: String, recover: Boolean = false): StreamCipher.Reader {
        val key = cipher.unwrapKey(wrappedKey) ?: throw IOException("Audio key unavailable")
        try { return StreamCipher.Reader.open(StreamCipher.FileSource(file(relPath)), key, recover) } finally { key.fill(0) }
    }

    /**
     * Writes the decrypted audio to [out] (a file the user chose to save outside the app).
     * Returns true only if every byte was written.
     */
    fun exportPlain(relPath: String, wrappedKey: String, out: java.io.OutputStream): Boolean =
        openReader(relPath, wrappedKey).use { r ->
            val buf = ByteArray(1 shl 16); var p = 0L
            while (p < r.size) { val n = r.read(p, buf, 0, buf.size); if (n <= 0) break; out.write(buf, 0, n); p += n }
            out.flush()
            p == r.size
        }

    /** Turns an interrupted recording into a normal sealed file. Returns the new size or null if nothing was saved. */
    fun recover(relPath: String, wrappedKey: String): Long? {
        val reader = runCatching { openReader(relPath, wrappedKey, recover = true) }.getOrNull() ?: return null
        reader.use { r ->
            if (!r.truncated) return file(relPath).length()
            if (r.size == 0L) return null
            val key = cipher.unwrapKey(wrappedKey) ?: return null
            val tmp = File(dir, relPath + ".tmp")
            FileOutputStream(tmp).use { StreamCipher.reseal(r, it, key) }
            key.fill(0)
            if (!tmp.renameTo(file(relPath))) { tmp.delete(); return null }
        }
        return file(relPath).length()
    }

    /**
     * Deletes a file. The key in the database is deleted by the caller in the same step, so any copy that
     * flash storage keeps internally is unreadable (crypto-shredding).
     */
    fun delete(relPath: String?) { relPath?.let { file(it).delete(); File(dir, "$it.tmp").delete() } }

    fun deleteAll() { dir.listFiles()?.forEach { it.delete() } }

    fun usageBytes(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0L

    companion object {
        const val MAX_IMPORT = 1L shl 30 // 1 GiB
    }
}

/** Lets MediaPlayer and MediaExtractor read encrypted audio directly, with seeking. */
class EncryptedMediaDataSource(private val reader: StreamCipher.Reader) : MediaDataSource() {
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int =
        if (size == 0) 0 else reader.read(position, buffer, offset, size)
    override fun getSize(): Long = reader.size
    override fun close() = reader.close()
}
