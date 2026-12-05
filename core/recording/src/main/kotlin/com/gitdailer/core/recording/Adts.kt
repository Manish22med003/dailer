package com.gitdailer.core.recording

/** ADTS framing for raw AAC-LC frames, so the encrypted file is a plain .aac stream once decrypted. */
object Adts {
    private val RATES = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)

    fun header(frameLength: Int, sampleRate: Int, channels: Int): ByteArray {
        val freq = RATES.indexOf(sampleRate).also { require(it >= 0) { "unsupported rate" } }
        val len = frameLength + 7
        val profile = 2 // AAC LC
        return byteArrayOf(
            0xFF.toByte(),
            0xF1.toByte(), // MPEG-4, no CRC
            (((profile - 1) shl 6) or (freq shl 2) or (channels shr 2)).toByte(),
            (((channels and 3) shl 6) or (len shr 11)).toByte(),
            ((len and 0x7FF) shr 3).toByte(),
            (((len and 7) shl 5) or 0x1F).toByte(),
            0xFC.toByte(),
        )
    }
}
