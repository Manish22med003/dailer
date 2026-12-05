package com.gitdailer.core.recording

import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.IOException
import java.nio.ByteOrder

/**
 * Decodes encrypted audio (through a [MediaDataSource], never a plaintext file) to 16 kHz 16-bit PCM.
 * Delivers mono (channels averaged) and, for stereo input, the right channel too so speakers on
 * separate channels can be told apart. Can decode a time range for per-utterance recognition.
 */
object PcmDecoder {
    const val RATE = 16_000

    class Unreadable(msg: String) : IOException(msg)

    data class Info(val durationMs: Long, val channels: Int, val mime: String)

    fun probe(source: MediaDataSource): Info {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(source)
            val t = audioTrack(ex)
            val f = ex.getTrackFormat(t)
            val d = if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) / 1000 else 0L
            return Info(d, f.getInteger(MediaFormat.KEY_CHANNEL_COUNT), f.getString(MediaFormat.KEY_MIME) ?: "audio/*")
        } catch (e: Unreadable) { throw e } catch (e: Exception) { throw Unreadable(e.message ?: "unreadable") } finally { ex.release() }
    }

    private fun audioTrack(ex: MediaExtractor): Int = (0 until ex.trackCount).firstOrNull {
        ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
    } ?: throw Unreadable("no audio track")

    /**
     * Decodes [startMs, endMs) (endMs = Long.MAX_VALUE for all) and calls [sink] with 16 kHz mono PCM and,
     * for stereo, the right channel. Returns the number of milliseconds delivered.
     */
    fun decode(
        source: MediaDataSource,
        startMs: Long = 0,
        endMs: Long = Long.MAX_VALUE,
        cancelled: () -> Boolean = { false },
        sink: (mono: ShortArray, right: ShortArray?, count: Int) -> Unit,
    ): Long {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            // Only a file with no readable audio is "unreadable"; codec or I/O hiccups are retried.
            try { ex.setDataSource(source) } catch (e: Exception) { throw Unreadable(e.message ?: "no audio") }
            val track = audioTrack(ex)
            ex.selectTrack(track)
            val format = ex.getTrackFormat(track)
            if (startMs > 0) ex.seekTo(startMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).apply { configure(format, null, null, 0); start() }
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val left = Resampler(); val rightR = Resampler()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var delivered = 0L
            while (true) {
                if (cancelled()) throw InterruptedException()
                if (!inputDone) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val n = ex.readSampleData(codec.getInputBuffer(i)!!, 0)
                        if (n < 0 || ex.sampleTime > endMs * 1000 + 200_000) {
                            codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true
                        } else { codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    channels = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    rate = codec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                } else if (o >= 0) {
                    val ptsMs = info.presentationTimeUs / 1000
                    if (info.size > 0 && ptsMs < endMs) {
                        val buf = codec.getOutputBuffer(o)!!
                        buf.position(info.offset); buf.limit(info.offset + info.size)
                        val sh = buf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val frames = sh.remaining() / channels.coerceAtLeast(1)
                        val frameMs = 1000.0 / rate
                        // Skip what lies before the requested start (decoding starts at a sync point).
                        val skip = if (ptsMs < startMs) ((startMs - ptsMs) / frameMs).toInt().coerceAtMost(frames) else 0
                        val keepUntil = if (endMs == Long.MAX_VALUE) frames else (((endMs - ptsMs) / frameMs).toInt()).coerceIn(skip, frames)
                        val m = ShortArray(keepUntil - skip); val r = if (channels >= 2) ShortArray(keepUntil - skip) else null
                        for (f in skip until keepUntil) {
                            var sum = 0; for (c in 0 until channels) sum += sh.get(f * channels + c)
                            m[f - skip] = (sum / channels).toShort()
                            if (r != null) r[f - skip] = sh.get(f * channels + 1)
                        }
                        val mm = left.process(m, rate); val rr = r?.let { rightR.process(it, rate) }
                        val n = if (rr != null) minOf(mm.size, rr.size) else mm.size
                        if (n > 0) { sink(mm, rr, n); delivered += n * 1000L / RATE }
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            return delivered
        } finally {
            runCatching { codec?.stop() }; runCatching { codec?.release() }; ex.release()
        }
    }

    /** Linear-interpolation resampler to 16 kHz that keeps its phase across buffers. */
    class Resampler {
        private var pos = 0.0
        private var last: Short = 0
        fun process(input: ShortArray, rate: Int): ShortArray {
            if (input.isEmpty()) return ShortArray(0)
            if (rate == RATE) return input
            val step = rate.toDouble() / RATE
            val out = ShortArray(((input.size - pos) / step).toInt() + 2)
            var k = 0
            while (pos < input.size) {
                val i = pos.toInt()
                val a = if (i == 0) last else input[i - 1]
                val b = input[i]
                out[k++] = (a + (b - a) * (pos - i)).toInt().toShort()
                pos += step
            }
            pos -= input.size; last = input.last()
            return out.copyOf(k)
        }
    }
}
