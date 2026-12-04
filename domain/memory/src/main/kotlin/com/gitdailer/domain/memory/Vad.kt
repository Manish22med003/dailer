package com.gitdailer.domain.memory

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/** A stretch of speech in the decoded audio, in milliseconds. */
data class Span(val startMs: Long, val endMs: Long) {
    val lengthMs: Long get() = endMs - startMs
}

/**
 * Energy-based voice-activity detection over 16-bit PCM. It adapts to the recording's noise floor
 * (the 10th-percentile frame energy) so quiet phone recordings and loud speaker recordings both work.
 * Output spans are utterances: speech joined across short pauses, split at long ones and capped in length
 * so each can be recognised and timestamped on its own.
 */
class Vad(
    private val sampleRate: Int = 16_000,
    private val frameMs: Int = 20,
    private val minSpeechMs: Long = 300,
    private val joinGapMs: Long = 450,
    private val maxSpanMs: Long = 25_000,
    private val marginDb: Double = 9.0,
) {
    val frameSamples: Int get() = sampleRate * frameMs / 1000

    /** Frame energies in dBFS for mono PCM. */
    fun frameEnergies(pcm: ShortArray): DoubleArray {
        val n = pcm.size / frameSamples
        return DoubleArray(n) { f -> rmsDb(pcm, f * frameSamples, frameSamples) }
    }

    fun detect(pcm: ShortArray): List<Span> = detectFromEnergies(frameEnergies(pcm))

    fun detectFromEnergies(energy: DoubleArray): List<Span> {
        if (energy.isEmpty()) return emptyList()
        val sorted = energy.sorted()
        val floor = sorted[(sorted.size * 0.10).toInt().coerceIn(0, sorted.size - 1)]
        val peak = sorted[(sorted.size * 0.98).toInt().coerceIn(0, sorted.size - 1)]
        // Pure silence (or a silenced capture) has no speech at all.
        if (peak < -70.0) return emptyList()
        val threshold = max(floor + marginDb, -55.0).coerceAtMost(peak - 3.0)
        val voiced = BooleanArray(energy.size) { energy[it] >= threshold }
        // Hangover: keep 2 frames after speech so word endings aren't cut.
        for (i in voiced.indices.reversed()) if (voiced[i]) { for (k in 1..2) if (i + k < voiced.size) voiced[i + k] = true }
        val raw = mutableListOf<Span>()
        var start = -1
        for (i in voiced.indices) {
            if (voiced[i] && start < 0) start = i
            if ((!voiced[i] || i == voiced.lastIndex) && start >= 0) {
                val end = if (voiced[i]) i + 1 else i
                raw += Span(start.toLong() * frameMs, end.toLong() * frameMs); start = -1
            }
        }
        val joined = mutableListOf<Span>()
        for (s in raw) {
            val last = joined.lastOrNull()
            if (last != null && s.startMs - last.endMs <= joinGapMs && s.endMs - last.startMs <= maxSpanMs) {
                joined[joined.lastIndex] = Span(last.startMs, s.endMs)
            } else joined += s
        }
        return joined.filter { it.lengthMs >= minSpeechMs }.flatMap { split(it) }
    }

    private fun split(s: Span): List<Span> {
        if (s.lengthMs <= maxSpanMs) return listOf(s)
        val out = mutableListOf<Span>(); var t = s.startMs
        while (t < s.endMs) { val e = minOf(t + maxSpanMs, s.endMs); out += Span(t, e); t = e }
        return out
    }

    companion object {
        fun rmsDb(pcm: ShortArray, from: Int, count: Int): Double {
            var sum = 0.0; val end = minOf(pcm.size, from + count)
            for (i in from until end) { val v = pcm[i] / 32768.0; sum += v * v }
            val n = (end - from).coerceAtLeast(1)
            val rms = sqrt(sum / n)
            return if (rms <= 1e-9) -120.0 else 20 * log10(rms)
        }

        /** True when the buffer is digital silence or near it: what a silenced in-call capture looks like. */
        fun isSilent(pcm: ShortArray, thresholdDb: Double = -75.0): Boolean = rmsDb(pcm, 0, pcm.size) < thresholdDb
    }
}
