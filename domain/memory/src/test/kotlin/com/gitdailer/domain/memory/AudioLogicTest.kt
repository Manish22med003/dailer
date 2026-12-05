package com.gitdailer.domain.memory

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

class AudioLogicTest {
    private val rate = 16_000

    private fun tone(ms: Int, hz: Double, amp: Double): ShortArray =
        ShortArray(rate * ms / 1000) { i -> (amp * 32767 * sin(2 * PI * hz * i / rate) * (0.8 + 0.2 * sin(2 * PI * 3.0 * i / rate))).toInt().toShort() }

    private fun noise(ms: Int, amp: Double, r: Random = Random(1)): ShortArray =
        ShortArray(rate * ms / 1000) { ((r.nextDouble() * 2 - 1) * amp * 32767).toInt().toShort() }

    private fun concat(vararg parts: ShortArray): ShortArray { val out = ShortArray(parts.sumOf { it.size }); var o = 0; parts.forEach { it.copyInto(out, o); o += it.size }; return out }

    @Test fun vadFindsUtterancesWithTimestamps() {
        val pcm = concat(noise(1000, 0.002), tone(1500, 160.0, 0.4), noise(1200, 0.002), tone(2000, 240.0, 0.4), noise(800, 0.002))
        val spans = Vad().detect(pcm)
        assertThat(spans).hasSize(2)
        assertThat(spans[0].startMs).isWithin(60).of(1000)
        assertThat(spans[0].endMs).isWithin(100).of(2500)
        assertThat(spans[1].startMs).isWithin(60).of(3700)
    }

    @Test fun digitalSilenceHasNoSpeechAndIsDetectedAsSilenced() {
        val silent = ShortArray(rate * 2)
        assertThat(Vad().detect(silent)).isEmpty()
        assertThat(Vad.isSilent(silent)).isTrue()
        assertThat(Vad.isSilent(tone(500, 200.0, 0.2))).isFalse()
    }

    @Test fun longSpeechIsSplit() {
        val spans = Vad(maxSpanMs = 5_000).detect(tone(12_000, 150.0, 0.3))
        assertThat(spans.size).isAtLeast(3)
        assertThat(spans.all { it.lengthMs <= 5_000 }).isTrue()
    }

    @Test fun twoVoicesByPitchAreSeparated() {
        val parts = listOf(tone(1500, 110.0, 0.4), tone(1500, 230.0, 0.3), tone(1500, 115.0, 0.4), tone(1500, 225.0, 0.3), tone(1500, 108.0, 0.4))
        val pcm = concat(*parts.flatMap { listOf(it, noise(600, 0.002)) }.toTypedArray())
        val spans = Vad().detect(pcm)
        assertThat(spans).hasSize(5)
        val f = spans.map { SpeakerDiarizer.features(pcm, rate, it) }
        val d = SpeakerDiarizer.cluster(f)
        assertThat(d.speakers).isEqualTo(2)
        assertThat(d.assignments.map { it.speaker }).containsExactly(0, 1, 0, 1, 0).inOrder()
    }

    @Test fun oneVoiceStaysOneSpeaker() {
        val parts = (0 until 4).map { tone(1500, 150.0 + it, 0.35) }
        val pcm = concat(*parts.flatMap { listOf(it, noise(600, 0.002)) }.toTypedArray())
        val f = Vad().detect(pcm).map { SpeakerDiarizer.features(pcm, rate, it) }
        assertThat(SpeakerDiarizer.cluster(f).speakers).isEqualTo(1)
    }

    @Test fun stereoBalanceSeparatesCallSides() {
        val f = listOf(
            SpanFeatures(-20.0, 0.05, 150.0, 12.0), SpanFeatures(-20.0, 0.05, 152.0, -11.0),
            SpanFeatures(-21.0, 0.05, 149.0, 13.0), SpanFeatures(-19.0, 0.05, 151.0, -12.0),
        )
        val d = SpeakerDiarizer.cluster(f)
        assertThat(d.assignments.map { it.speaker }).containsExactly(0, 1, 0, 1).inOrder()
        assertThat(d.averageConfidence).isGreaterThan(0.8f)
    }
}

class FrameAnalyzerTest {
    private val rate = 16_000
    private fun tone(ms: Int, hz: Double, amp: Double) = ShortArray(rate * ms / 1000) { i -> (amp * 32767 * kotlin.math.sin(2 * Math.PI * hz * i / rate)).toInt().toShort() }

    @Test fun streamingMatchesWholeBufferAndSeparatesPitch() {
        val parts = listOf(tone(1500, 120.0, 0.4), ShortArray(9600), tone(1500, 240.0, 0.3), ShortArray(9600), tone(1500, 118.0, 0.4), ShortArray(9600))
        val all = ShortArray(parts.sumOf { it.size }).also { var o = 0; parts.forEach { p -> p.copyInto(it, o); o += p.size } }
        val fa = FrameAnalyzer()
        var o = 0; val r = java.util.Random(3)
        while (o < all.size) { val n = minOf(all.size - o, 100 + r.nextInt(3000)); fa.add(all.copyOfRange(o, o + n)); o += n }
        val track = fa.finish()
        assertThat(track.durationMs).isWithin(40).of(6300)
        val spans = track.spans()
        assertThat(spans).hasSize(3)
        val f = spans.map { track.features(it) }
        assertThat(f[0].pitchHz!!).isWithin(10.0).of(120.0)
        assertThat(f[1].pitchHz!!).isWithin(15.0).of(240.0)
        assertThat(SpeakerDiarizer.cluster(f).assignments.map { it.speaker }).containsExactly(0, 1, 0).inOrder()
        assertThat(track.waveform(60).any { it.toInt() and 0xFF > 150 }).isTrue()
    }
}
