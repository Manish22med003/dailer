package com.gitdailer.domain.memory

import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Chunked AES-256-GCM for audio files. Audio is encrypted as it is written (no plaintext ever touches
 * storage) and can be decrypted at any offset for seeking. Each 64 KiB chunk has its own random IV and
 * authenticates its index and whether it is the last chunk, so chunks can't be reordered, dropped or
 * truncated without detection. A recording interrupted before [Writer.close] (a crash, a reboot) has no
 * final chunk; [Reader.open] with `recover = true` reads every complete chunk and reports it as truncated.
 *
 * Layout: "GDA1" | chunkSize:int | { iv[12] | ciphertext+tag }*
 */
object StreamCipher {
    const val CHUNK = 64 * 1024
    private const val IV = 12
    private const val TAG = 16
    private val MAGIC = byteArrayOf('G'.code.toByte(), 'D'.code.toByte(), 'A'.code.toByte(), '1'.code.toByte())
    const val HEADER = 8
    private val random = SecureRandom()

    fun newKey(): ByteArray = ByteArray(32).also { random.nextBytes(it) }

    private fun aad(index: Long, last: Boolean) = ByteBuffer.allocate(9).putLong(index).put(if (last) 1 else 0).array()

    class Writer(private val out: OutputStream, key: ByteArray, private val chunk: Int = CHUNK) : OutputStream() {
        private val spec = SecretKeySpec(key.copyOf(), "AES")
        private val buf = ByteArray(chunk)
        private var fill = 0
        private var index = 0L
        private var closed = false
        var plainBytes = 0L; private set

        init { out.write(MAGIC); out.write(ByteBuffer.allocate(4).putInt(chunk).array()) }

        override fun write(b: Int) { write(byteArrayOf(b.toByte()), 0, 1) }

        override fun write(b: ByteArray, off: Int, len: Int) {
            check(!closed) { "closed" }
            var o = off; var left = len
            while (left > 0) {
                val n = minOf(left, chunk - fill)
                System.arraycopy(b, o, buf, fill, n)
                fill += n; o += n; left -= n; plainBytes += n
                if (fill == chunk) emit(last = false)
            }
        }

        /** Pushes complete chunks to storage so an interruption loses at most one chunk (~16 s of audio). */
        override fun flush() { out.flush() }

        private fun emit(last: Boolean) {
            val iv = ByteArray(IV).also { random.nextBytes(it) }
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, spec, GCMParameterSpec(TAG * 8, iv))
            c.updateAAD(aad(index, last))
            out.write(iv); out.write(c.doFinal(buf, 0, fill))
            index++; fill = 0
        }

        override fun close() {
            if (closed) return
            emit(last = true); closed = true
            out.flush(); out.close()
        }
    }

    /** Random-access bytes: a file, or memory in tests. */
    interface Source : AutoCloseable {
        val length: Long
        fun readFully(pos: Long, dst: ByteArray, off: Int, len: Int)
    }

    class FileSource(file: java.io.File) : Source {
        private val raf = RandomAccessFile(file, "r")
        override val length: Long get() = raf.length()
        @Synchronized override fun readFully(pos: Long, dst: ByteArray, off: Int, len: Int) { raf.seek(pos); raf.readFully(dst, off, len) }
        override fun close() = raf.close()
    }

    class BytesSource(private val bytes: ByteArray) : Source {
        override val length: Long get() = bytes.size.toLong()
        override fun readFully(pos: Long, dst: ByteArray, off: Int, len: Int) {
            if (pos + len > bytes.size) throw IOException("eof"); System.arraycopy(bytes, pos.toInt(), dst, off, len)
        }
        override fun close() {}
    }

    class Reader private constructor(
        private val src: Source,
        private val spec: SecretKeySpec,
        private val chunk: Int,
        private val chunks: Long,
        private val lastIsFinal: Boolean,
        val size: Long,
    ) : AutoCloseable {
        /** True when the file ended without its final chunk (an interrupted recording). */
        val truncated: Boolean get() = !lastIsFinal
        private var cacheIndex = -1L
        private var cache = ByteArray(0)

        @Synchronized
        fun read(position: Long, dst: ByteArray, off: Int, len: Int): Int {
            if (position >= size) return -1
            var pos = position; var o = off; var left = minOf(len.toLong(), size - position).toInt(); var total = 0
            while (left > 0) {
                val ci = pos / chunk
                val plain = chunk(ci)
                val within = (pos - ci * chunk).toInt()
                val n = minOf(left, plain.size - within)
                if (n <= 0) break
                System.arraycopy(plain, within, dst, o, n)
                pos += n; o += n; left -= n; total += n
            }
            return total
        }

        fun readAll(): ByteArray { val out = ByteArray(size.toInt()); read(0, out, 0, out.size); return out }

        private fun chunk(i: Long): ByteArray {
            if (i == cacheIndex) return cache
            cache = decrypt(src, spec, chunk, i, last = i == chunks - 1 && lastIsFinal, length = cipherLen(i))
            cacheIndex = i
            return cache
        }

        private fun cipherLen(i: Long): Int {
            val start = HEADER + i * (IV + chunk + TAG)
            return minOf((IV + chunk + TAG).toLong(), src.length - start).toInt()
        }

        override fun close() = src.close()

        companion object {
            fun open(src: Source, key: ByteArray, recover: Boolean = false): Reader {
                if (src.length < HEADER) throw IOException("not an encrypted audio file")
                val head = ByteArray(HEADER).also { src.readFully(0, it, 0, HEADER) }
                if (!head.copyOf(4).contentEquals(MAGIC)) throw IOException("not an encrypted audio file")
                val chunk = ByteBuffer.wrap(head, 4, 4).int
                require(chunk in 1024..(4 shl 20)) { "bad chunk size" }
                val spec = SecretKeySpec(key.copyOf(), "AES")
                val full = IV + chunk + TAG
                val body = src.length - HEADER
                val whole = body / full
                val rem = body % full
                // A trailing piece shorter than IV+TAG can't be a chunk: it is a torn write.
                val count = whole + if (rem >= IV + TAG) 1 else 0
                if (count == 0L) {
                    if (!recover) throw IOException("empty or truncated")
                    return Reader(src, spec, chunk, 0, false, 0)
                }
                val lastLen = if (rem >= IV + TAG) rem.toInt() else full
                return try {
                    val last = decrypt(src, spec, chunk, count - 1, last = true, length = lastLen)
                    Reader(src, spec, chunk, count, true, (count - 1) * chunk + last.size)
                } catch (e: AEADBadTagException) {
                    if (!recover) throw IOException("truncated or tampered", e)
                    // Interrupted recording: keep every chunk that authenticates as a non-final chunk.
                    var good = count
                    while (good > 0 && runCatching { decrypt(src, spec, chunk, good - 1, last = false, length = if (good == count) lastLen else full) }.isFailure) good--
                    val lastSize = if (good == 0L) 0 else decrypt(src, spec, chunk, good - 1, false, if (good == count) lastLen else full).size
                    Reader(src, spec, chunk, good, false, if (good == 0L) 0 else (good - 1) * chunk + lastSize)
                }
            }

            private fun decrypt(src: Source, spec: SecretKeySpec, chunk: Int, i: Long, last: Boolean, length: Int): ByteArray {
                val start = HEADER + i * (IV + chunk + TAG)
                val raw = ByteArray(length).also { src.readFully(start, it, 0, length) }
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, spec, GCMParameterSpec(TAG * 8, raw, 0, IV))
                c.updateAAD(aad(i, last))
                return c.doFinal(raw, IV, length - IV)
            }
        }
    }

    /**
     * Rewrites a recovered (truncated) stream as a properly closed one so later reads are strict.
     */
    fun reseal(reader: Reader, out: OutputStream, key: ByteArray) {
        Writer(out, key).use { w ->
            val buf = ByteArray(CHUNK); var pos = 0L
            while (true) { val n = reader.read(pos, buf, 0, buf.size); if (n <= 0) break; w.write(buf, 0, n); pos += n }
        }
    }
}
