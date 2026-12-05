package com.gitdailer.domain.memory

import kotlin.math.sqrt

/** Per-20 ms features of decoded audio. Small enough to keep for a whole hour (~180k frames). */
class FrameTrack(
    val frameMs: Int,
    val energyDb: DoubleArray,
    val zcr: DoubleArray,
    /** Pitch in Hz or NaN when unvoiced. */
    val pitch: DoubleArray,
    /** Left-minus-right level in dB for stereo input, or null for mono. */
    val balance: DoubleArray?,
) {
    val frames: Int get() = energyDb.size
    val durationMs: Long get() = frames.toLong() * frameMs

    fun spans(vad: Vad = Vad()): List<Span> = vad.detectFromEnergies(energyDb)

    /** Aggregates frame features over a span for [SpeakerDiarizer.cluster]. */
    fun features(span: Span): SpanFeatures {
        val a = (span.startMs / frameMs).toInt().coerceIn(0, frames)
        val b = (span.endMs / frameMs).toInt().coerceIn(a, frames)
        val idx = (a until b).toList().ifEmpty { listOf(a.coerceAtMost(frames - 1)) }.filter { it >= 0 }
        val loudest = idx.sortedByDescending { energyDb[it] }.take((idx.size * 0.7).toInt().coerceAtLeast(1))
        val pitches = idx.map { pitch[it] }.filter { !it.isNaN() }.sorted()
        return SpanFeatures(
            energyDb = loudest.map { energyDb[it] }.average(),
            zcr = loudest.map { zcr[it] }.average(),
            pitchHz = pitches.getOrNull(pitches.size / 2),
            balanceDb = balance?.let { bal -> loudest.map { bal[it] }.average() },
        )
    }

    /** [count] peaks (0–255) for drawing a waveform. */
    fun waveform(count: Int = 120): ByteArray {
        if (frames == 0) return ByteArray(count)
        return ByteArray(count) { i ->
            val a = (i.toLong() * frames / count).toInt(); val b = (((i + 1).toLong() * frames / count).toInt()).coerceAtLeast(a + 1).coerceAtMost(frames)
            val peak = (a until b).maxOfOrNull { energyDb[it] } ?: -120.0
            (((peak + 60.0) / 60.0).coerceIn(0.0, 1.0) * 255).toInt().toByte()
        }
    }
}

/**
 * Builds a [FrameTrack] from PCM that arrives in arbitrary chunks (as a decoder produces it), so a long
 * recording is analysed in constant memory. Input is 16 kHz; [right] is the second channel for stereo.
 */
class FrameAnalyzer(private val sampleRate: Int = 16_000, private val frameMs: Int = 20, private val stereo: Boolean = false) {
    private val frameLen = sampleRate * frameMs / 1000
    private val buf = ShortArray(frameLen * 2)
    private val bufR = ShortArray(frameLen * 2)
    private var fill = 0
    private val energy = DoubleList(); private val zcr = DoubleList(); private val pitch = DoubleList(); private val balance = DoubleList()

    fun add(mono: ShortArray, right: ShortArray? = null, count: Int = mono.size) {
        var i = 0
        while (i < count) {
            val n = minOf(count - i, frameLen * 2 - fill)
            System.arraycopy(mono, i, buf, fill, n)
            if (right != null) System.arraycopy(right, i, bufR, fill, n)
            fill += n; i += n
            if (fill == frameLen * 2) { analyse(right != null); fill = 0 }
        }
    }

    /** Two frames at a time: 40 ms is the window pitch needs. */
    private fun analyse(hasRight: Boolean) {
        val p = pitch8k(buf, frameLen * 2)
        for (f in 0..1) {
            val off = f * frameLen
            val e = Vad.rmsDb(buf, off, frameLen)
            energy.add(e)
            var c = 0; for (k in off + 1 until off + frameLen) if ((buf[k - 1] >= 0) != (buf[k] >= 0)) c++
            zcr.add(c.toDouble() / frameLen)
            pitch.add(if (e > -50) p else Double.NaN)
            if (stereo || hasRight) balance.add(e - Vad.rmsDb(bufR, off, frameLen))
        }
    }

    /** Autocorrelation pitch on a 2x-decimated window: 70–400 Hz, octave-safe (first strong peak). */
    private fun pitch8k(x: ShortArray, n: Int): Double {
        val half = n / 2
        val d = DoubleArray(half) { (x[2 * it] + x[2 * it + 1]) / 2.0 }
        val rate = sampleRate / 2
        val minLag = rate / 400; val maxLag = rate / 70
        val win = half - maxLag - 1
        if (win < 40) return Double.NaN
        var e0 = 0.0; for (i in 0 until win) e0 += d[i] * d[i]
        if (e0 / win < 200.0 * 200.0) return Double.NaN
        val r = DoubleArray(maxLag + 2)
        for (lag in minLag..maxLag + 1) {
            var c = 0.0; var e1 = 0.0
            for (i in 0 until win) { c += d[i] * d[i + lag]; e1 += d[i + lag] * d[i + lag] }
            r[lag] = c / sqrt(e0 * e1 + 1e-9)
        }
        val best = (minLag..maxLag).maxOf { r[it] }
        if (best < 0.5) return Double.NaN
        val lag = (minLag..maxLag).firstOrNull { l -> r[l] >= best * 0.9 && r[l] >= r[l - 1] && r[l] >= r[l + 1] } ?: return Double.NaN
        return rate.toDouble() / lag
    }

    fun finish(): FrameTrack {
        // Analyse a trailing partial pair by padding with silence.
        if (fill > 0) { for (k in fill until frameLen * 2) { buf[k] = 0; bufR[k] = 0 }; analyse(balance.size > 0 || stereo); fill = 0 }
        return FrameTrack(frameMs, energy.toArray(), zcr.toArray(), pitch.toArray(), if (balance.size > 0) balance.toArray() else null)
    }

    private class DoubleList {
        private var a = DoubleArray(1024); var size = 0; private set
        fun add(v: Double) { if (size == a.size) a = a.copyOf(a.size * 2); a[size++] = v }
        fun toArray() = a.copyOf(size)
    }

}
