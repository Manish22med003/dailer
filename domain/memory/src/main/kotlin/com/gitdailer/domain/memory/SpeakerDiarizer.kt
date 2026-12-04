package com.gitdailer.domain.memory

import kotlin.math.abs
import kotlin.math.sqrt

/** Acoustic features of one utterance. [balanceDb] is left-minus-right level for stereo recordings, else null. */
data class SpanFeatures(
    val energyDb: Double,
    val zcr: Double,
    val pitchHz: Double?,
    val balanceDb: Double?,
)

data class SpeakerAssignment(val speaker: Int, val confidence: Float)

data class Diarization(val speakers: Int, val assignments: List<SpeakerAssignment>) {
    val averageConfidence: Float get() = if (assignments.isEmpty()) 0f else assignments.map { it.confidence }.average().toFloat()
}

/**
 * On-device speaker separation for two-party calls. It clusters utterances by voice features into at
 * most two speakers. Many phone-maker recorders save stereo with each side on its own channel; when
 * that is present it dominates, and separation is near-certain. On mono audio, pitch and timbre are
 * used and the confidence is honest about how separable the voices were. Speaker 1 is whoever spoke first.
 */
object SpeakerDiarizer {
    fun features(pcm: ShortArray, sampleRate: Int, span: Span, right: ShortArray? = null): SpanFeatures {
        val from = (span.startMs * sampleRate / 1000).toInt().coerceIn(0, pcm.size)
        val to = (span.endMs * sampleRate / 1000).toInt().coerceIn(from, pcm.size)
        val n = to - from
        val energy = Vad.rmsDb(pcm, from, n)
        var crossings = 0
        for (i in from + 1 until to) if ((pcm[i - 1] >= 0) != (pcm[i] >= 0)) crossings++
        val zcr = if (n > 1) crossings.toDouble() / n else 0.0
        val balance = right?.let { r -> energy - Vad.rmsDb(r, from.coerceAtMost(r.size), n.coerceAtMost(r.size - from.coerceAtMost(r.size))) }
        return SpanFeatures(energy, zcr, pitch(pcm, from, to, sampleRate), balance)
    }

    /** Median autocorrelation pitch over 40 ms windows, 70–400 Hz, voiced windows only. */
    fun pitch(pcm: ShortArray, from: Int, to: Int, sampleRate: Int): Double? {
        val win = sampleRate * 40 / 1000
        val minLag = sampleRate / 400; val maxLag = sampleRate / 70
        val found = mutableListOf<Double>()
        var start = from
        while (start + win + maxLag < to) {
            var e0 = 0.0
            for (i in start until start + win) e0 += pcm[i].toDouble() * pcm[i]
            if (e0 / win > 300.0 * 300.0) {
                val r = DoubleArray(maxLag + 2)
                for (lag in minLag..maxLag + 1) {
                    var c = 0.0; var e1 = 0.0
                    for (i in start until start + win) { c += pcm[i].toDouble() * pcm[i + lag]; e1 += pcm[i + lag].toDouble() * pcm[i + lag] }
                    r[lag] = c / sqrt(e0 * e1 + 1e-9)
                }
                val best = (minLag..maxLag).maxOf { r[it] }
                // The first strong peak is the period; later peaks at 2x, 3x the lag are sub-octave errors.
                val bestLag = (minLag..maxLag).firstOrNull { l -> r[l] >= best * 0.9 && r[l] >= r[l - 1] && r[l] >= r[l + 1] } ?: 0
                if (best > 0.5 && bestLag > 0) found += sampleRate.toDouble() / bestLag
            }
            start += win
        }
        return found.sorted().getOrNull(found.size / 2)
    }

    fun cluster(features: List<SpanFeatures>): Diarization {
        if (features.isEmpty()) return Diarization(0, emptyList())
        if (features.size == 1) return Diarization(1, listOf(SpeakerAssignment(0, 0.5f)))
        val stereo = features.count { it.balanceDb != null } == features.size &&
            features.map { it.balanceDb!! }.let { b -> (b.max() - b.min()) > 6.0 }
        val vectors = if (stereo) {
            // Channel balance separates the two sides of a stereo call recording almost perfectly.
            features.map { doubleArrayOf(it.balanceDb!! * 3.0, it.pitchHz ?: 0.0) }
        } else {
            val pitches = features.mapNotNull { it.pitchHz }
            val meanPitch = if (pitches.isEmpty()) 0.0 else pitches.average()
            features.map { doubleArrayOf((it.pitchHz ?: meanPitch) * 2.0, it.zcr, it.energyDb) }
        }
        val z = standardize(vectors)
        val (labels, centroids) = kMeans2(z)
        val d0 = centroids[0]; val d1 = centroids[1]
        val separation = dist(d0, d1)
        // Two clusters that sit close together are one voice, not two.
        val minSeparation = if (stereo) 1.0 else 1.6
        // Standardising stretches tiny differences, so also require a real-world gap between the clusters:
        // 6 dB of channel balance on stereo, or a 15 % pitch / 8 dB level difference on mono.
        fun mean(k: Int, f: (SpanFeatures) -> Double?) = features.indices.filter { labels[it] == k }.mapNotNull { f(features[it]) }.takeIf { it.isNotEmpty() }?.average()
        val realGap = if (stereo) {
            abs((mean(0) { it.balanceDb } ?: 0.0) - (mean(1) { it.balanceDb } ?: 0.0)) >= 6.0
        } else {
            val p0 = mean(0) { it.pitchHz }; val p1 = mean(1) { it.pitchHz }
            val pitchGap = p0 != null && p1 != null && abs(p0 - p1) / minOf(p0, p1) >= 0.15
            val levelGap = abs((mean(0) { it.energyDb } ?: 0.0) - (mean(1) { it.energyDb } ?: 0.0)) >= 8.0
            pitchGap || levelGap
        }
        if (separation < minSeparation || labels.distinct().size < 2 || !realGap) {
            return Diarization(1, features.map { SpeakerAssignment(0, 0.5f) })
        }
        val firstLabel = labels[0]
        val assignments = z.mapIndexed { i, v ->
            val own = dist(v, centroids[labels[i]]); val other = dist(v, centroids[1 - labels[i]])
            val margin = ((other - own) / (other + own + 1e-9)).toFloat().coerceIn(0f, 1f)
            val conf = (0.5f + margin * 0.5f).let { if (stereo) (it + 0.15f).coerceAtMost(0.98f) else it.coerceAtMost(0.9f) }
            SpeakerAssignment(if (labels[i] == firstLabel) 0 else 1, conf)
        }
        return Diarization(2, smooth(assignments))
    }

    /** A single short utterance flanked by the same speaker with low confidence is most likely that speaker. */
    private fun smooth(a: List<SpeakerAssignment>): List<SpeakerAssignment> = a.mapIndexed { i, s ->
        if (i in 1 until a.lastIndex && s.confidence < 0.6f && a[i - 1].speaker == a[i + 1].speaker &&
            a[i - 1].speaker != s.speaker && a[i - 1].confidence > 0.7f && a[i + 1].confidence > 0.7f
        ) SpeakerAssignment(a[i - 1].speaker, 0.55f) else s
    }

    private fun standardize(v: List<DoubleArray>): List<DoubleArray> {
        val dims = v[0].size
        val mean = DoubleArray(dims) { d -> v.sumOf { it[d] } / v.size }
        val sd = DoubleArray(dims) { d -> sqrt(v.sumOf { (it[d] - mean[d]).let { x -> x * x } } / v.size).let { s -> if (s < 1e-6) 1.0 else s } }
        return v.map { x -> DoubleArray(dims) { d -> (x[d] - mean[d]) / sd[d] } }
    }

    private fun dist(a: DoubleArray, b: DoubleArray): Double { var s = 0.0; for (i in a.indices) s += (a[i] - b[i]) * (a[i] - b[i]); return sqrt(s) }

    /** Deterministic 2-means: start from the two mutually farthest points. */
    private fun kMeans2(z: List<DoubleArray>): Pair<IntArray, Array<DoubleArray>> {
        var a = 0; var b = 1; var far = -1.0
        val p0 = z.indices.maxBy { dist(z[it], z[0]) }
        val p1 = z.indices.maxBy { dist(z[it], z[p0]) }
        if (dist(z[p0], z[p1]) > far) { a = p0; b = p1; far = dist(z[p0], z[p1]) }
        val c = arrayOf(z[a].copyOf(), z[b].copyOf())
        val labels = IntArray(z.size)
        repeat(25) {
            var changed = false
            for (i in z.indices) { val l = if (dist(z[i], c[0]) <= dist(z[i], c[1])) 0 else 1; if (labels[i] != l) { labels[i] = l; changed = true } }
            for (k in 0..1) {
                val members = z.indices.filter { labels[it] == k }
                if (members.isNotEmpty()) for (d in c[k].indices) c[k][d] = members.sumOf { z[it][d] } / members.size
            }
            if (!changed && it > 0) return labels to c
        }
        return labels to c
    }

}
