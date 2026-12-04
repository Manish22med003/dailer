package com.gitdailer.domain.memory

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Passphrase protection for exported memory archives, so an export can be moved to a new phone or
 * stored anywhere without exposing conversations. PBKDF2-HMAC-SHA256 derives the key; the content is a
 * [StreamCipher] stream. Layout: "GDMX" | version:byte | iterations:int | salt[16] | StreamCipher stream.
 */
object ArchiveCrypto {
    private val MAGIC = "GDMX".toByteArray()
    const val ITERATIONS = 210_000
    const val MIN_PASSPHRASE = 8

    fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, iterations, 256)
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally { spec.clearPassword() }
    }

    /** Wraps [out]; everything written to the result is encrypted. Close it to finish the file. */
    fun encrypting(out: OutputStream, passphrase: CharArray, iterations: Int = ITERATIONS): OutputStream {
        require(passphrase.size >= MIN_PASSPHRASE) { "passphrase too short" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        out.write(MAGIC); out.write(1); out.write(ByteBuffer.allocate(4).putInt(iterations).array()); out.write(salt)
        return StreamCipher.Writer(out, deriveKey(passphrase, salt, iterations))
    }

    private const val HEAD = 4 + 1 + 4 + 16

    /** Opens an archive for streaming reads without loading it into memory. */
    fun open(src: StreamCipher.Source, passphrase: CharArray): StreamCipher.Reader {
        if (src.length < HEAD) throw IOException("Not a Git Dailer memory archive")
        val head = ByteArray(HEAD).also { src.readFully(0, it, 0, HEAD) }
        if (!head.copyOf(4).contentEquals(MAGIC)) throw IOException("Not a Git Dailer memory archive")
        if (head[4].toInt() != 1) throw IOException("Archive from a newer version")
        val iterations = ByteBuffer.wrap(head, 5, 4).int
        if (iterations !in 10_000..5_000_000) throw IOException("Damaged archive")
        val key = deriveKey(passphrase, head.copyOfRange(9, 25), iterations)
        val body = object : StreamCipher.Source {
            override val length: Long get() = src.length - HEAD
            override fun readFully(pos: Long, dst: ByteArray, off: Int, len: Int) = src.readFully(pos + HEAD, dst, off, len)
            override fun close() = src.close()
        }
        return try { StreamCipher.Reader.open(body, key) } catch (e: Exception) { throw IOException("Wrong passphrase or damaged archive", e) }
    }

    /** Reads and authenticates a whole (small) archive. Throws [IOException] on a wrong passphrase or damage. */
    fun decrypt(input: InputStream, passphrase: CharArray): ByteArray {
        val all = input.readBytes()
        return open(StreamCipher.BytesSource(all), passphrase).use { it.readAll() }
    }
}

/**
 * Minimal container inside an archive: named entries written one after another, so audio can be
 * streamed in and out without holding the whole archive in memory.
 * Entry: nameLength:int | name (UTF-8) | dataLength:long | data
 */
object ArchiveEntries {
    fun write(out: OutputStream, name: String, length: Long, data: InputStream) {
        val n = name.toByteArray()
        out.write(ByteBuffer.allocate(4).putInt(n.size).array()); out.write(n)
        out.write(ByteBuffer.allocate(8).putLong(length).array())
        var copied = 0L; val buf = ByteArray(32 * 1024)
        while (copied < length) {
            val r = data.read(buf, 0, minOf(buf.size.toLong(), length - copied).toInt()); if (r < 0) throw IOException("short entry $name")
            out.write(buf, 0, r); copied += r
        }
    }

    fun write(out: OutputStream, name: String, bytes: ByteArray) = write(out, name, bytes.size.toLong(), bytes.inputStream())

    /** Calls [visit] for each entry with a stream limited to that entry; unread bytes are skipped. */
    fun read(reader: StreamCipher.Reader, visit: (name: String, length: Long, data: InputStream) -> Unit) {
        var pos = 0L
        fun bytes(n: Int): ByteArray { val b = ByteArray(n); var got = 0; while (got < n) { val r = reader.read(pos + got, b, got, n - got); if (r <= 0) throw IOException("damaged archive"); got += r }; pos += n; return b }
        while (pos < reader.size) {
            val nameLen = ByteBuffer.wrap(bytes(4)).int
            if (nameLen !in 1..1024) throw IOException("damaged archive")
            val name = String(bytes(nameLen))
            val len = ByteBuffer.wrap(bytes(8)).long
            if (len < 0 || pos + len > reader.size) throw IOException("damaged archive")
            val start = pos
            val stream = object : InputStream() {
                var p = start
                override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) <= 0) -1 else b[0].toInt() and 0xFF }
                override fun read(b: ByteArray, off: Int, l: Int): Int {
                    if (p >= start + len) return -1
                    val n = reader.read(p, b, off, minOf(l.toLong(), start + len - p).toInt()); if (n > 0) p += n; return n
                }
            }
            visit(name, len, stream)
            pos = start + len
        }
    }
}
