package com.gitdailer.core.recording

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RecordingUnitTest {
    @Test fun adtsHeaderEncodesLengthRateAndChannels() {
        val h = Adts.header(frameLength = 300, sampleRate = 16_000, channels = 1)
        assertThat(h.size).isEqualTo(7)
        assertThat(h[0].toInt() and 0xFF).isEqualTo(0xFF)
        assertThat(h[1].toInt() and 0xF6).isEqualTo(0xF0) // sync + MPEG-4 + layer 0
        assertThat((h[2].toInt() shr 2) and 0xF).isEqualTo(8) // 16 kHz index
        assertThat((h[2].toInt() shr 6) and 3).isEqualTo(1) // AAC LC
        val len = ((h[3].toInt() and 3) shl 11) or ((h[4].toInt() and 0xFF) shl 3) or ((h[5].toInt() and 0xFF) shr 5)
        assertThat(len).isEqualTo(307)
    }

    @Test fun resamplerKeepsDurationAcrossBuffers() {
        val r = PcmDecoder.Resampler()
        var out = 0
        repeat(10) { out += r.process(ShortArray(4410) { 1000 }, 44_100).size }
        assertThat(out).isWithin(3).of(16_000)
        assertThat(PcmDecoder.Resampler().process(ShortArray(160) { 5 }, 16_000)).hasLength(160)
    }

    @Test fun allPartyCountriesAreWarnedOnly() {
        assertThat(RecordingConsentManager.ALL_PARTY).contains("us")
        assertThat(RecordingConsentManager.ALL_PARTY).doesNotContain("in")
    }
}
