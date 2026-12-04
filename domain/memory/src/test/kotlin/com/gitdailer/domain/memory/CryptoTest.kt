package com.gitdailer.domain.memory

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.random.Random

class CryptoTest {
    private val key = StreamCipher.newKey()
    private fun data(n: Int) = Random(7).nextBytes(n)

    private fun encrypt(plain: ByteArray, chunk: Int = 4096): ByteArray {
        val out = ByteArrayOutputStream()
        StreamCipher.Writer(out, key, chunk).use { w -> var o = 0; while (o < plain.size) { val n = minOf(1000, plain.size - o); w.write(plain, o, n); o += n } }
        return out.toByteArray()
    }

    @Test fun roundTripAndRandomAccess() {
        val plain = data(50_000)
        val r = StreamCipher.Reader.open(StreamCipher.BytesSource(encrypt(plain)), key)
        assertThat(r.size).isEqualTo(50_000L)
        assertThat(r.readAll()).isEqualTo(plain)
        val mid = ByteArray(5000); r.read(12_345, mid, 0, 5000)
        assertThat(mid).isEqualTo(plain.copyOfRange(12_345, 17_345))
        assertThat(r.truncated).isFalse()
    }

    @Test fun exactChunkMultipleAndEmpty() {
        for (n in listOf(0, 4096, 8192)) {
            val plain = data(n)
            assertThat(StreamCipher.Reader.open(StreamCipher.BytesSource(encrypt(plain)), key).readAll()).isEqualTo(plain)
        }
    }

    @Test fun ciphertextHasNoPlaintext() {
        val plain = "secret conversation about money".repeat(500).toByteArray()
        val enc = String(encrypt(plain), Charsets.ISO_8859_1)
        assertThat(enc).doesNotContain("secret conversation")
    }

    @Test fun wrongKeyFails() {
        assertThrows(IOException::class.java) { StreamCipher.Reader.open(StreamCipher.BytesSource(encrypt(data(10_000))), StreamCipher.newKey()) }
    }

    @Test fun tamperingFails() {
        val enc = encrypt(data(10_000)); enc[enc.size - 20] = (enc[enc.size - 20].toInt() xor 1).toByte()
        assertThrows(IOException::class.java) { StreamCipher.Reader.open(StreamCipher.BytesSource(enc), key) }
    }

    @Test fun truncationIsDetectedThenRecovered() {
        val plain = data(20_000)
        val enc = encrypt(plain)
        // Drop the final chunk and half of the one before: as if the phone died mid-recording.
        val cut = enc.copyOf(StreamCipher.HEADER + 2 * (12 + 4096 + 16) + 500)
        assertThrows(IOException::class.java) { StreamCipher.Reader.open(StreamCipher.BytesSource(cut), key) }
        val r = StreamCipher.Reader.open(StreamCipher.BytesSource(cut), key, recover = true)
        assertThat(r.truncated).isTrue()
        assertThat(r.readAll()).isEqualTo(plain.copyOf(2 * 4096))
        val resealed = ByteArrayOutputStream().also { StreamCipher.reseal(r, it, key) }.toByteArray()
        assertThat(StreamCipher.Reader.open(StreamCipher.BytesSource(resealed), key).readAll()).isEqualTo(plain.copyOf(2 * 4096))
    }

    @Test fun archiveRoundTripWithEntries() {
        val out = ByteArrayOutputStream()
        ArchiveCrypto.encrypting(out, "correct horse".toCharArray(), iterations = 20_000).use { w ->
            ArchiveEntries.write(w, "conversations.json", "[{\"id\":1}]".toByteArray())
            ArchiveEntries.write(w, "audio/1.aac", data(70_000))
        }
        val reader = ArchiveCrypto.open(StreamCipher.BytesSource(out.toByteArray()), "correct horse".toCharArray())
        val seen = mutableMapOf<String, ByteArray>()
        ArchiveEntries.read(reader) { name, _, s -> seen[name] = s.readBytes() }
        assertThat(String(seen["conversations.json"]!!)).isEqualTo("[{\"id\":1}]")
        assertThat(seen["audio/1.aac"]).isEqualTo(data(70_000))
        assertThrows(IOException::class.java) { ArchiveCrypto.open(StreamCipher.BytesSource(out.toByteArray()), "wrong horse!".toCharArray()) }
    }
}
