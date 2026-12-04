package com.gitdailer.feature.calls.minutes

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.OutputStream
import java.nio.ByteOrder

/**
 * Decodes a call recording (m4a, amr, mp3, ogg, wav… whatever the phone's codecs read) to 16 kHz
 * mono 16-bit PCM, the format Android's speech recogniser reads from a file descriptor.
 */
object RecordingAudio {
    const val RATE = 16_000

    class Unreadable(msg: String) : Exception(msg)

    /** Writes PCM to [out] and returns the recording's length in milliseconds. */
    fun decodeTo(context: Context, uri: Uri, out: OutputStream, cancelled: () -> Boolean = { false }): Long {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw Unreadable("no audio track")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            val codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val resampler = Resampler()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            try {
                while (!outputDone) {
                    if (cancelled()) throw InterruptedException()
                    if (!inputDone) {
                        val i = codec.dequeueInputBuffer(10_000)
                        if (i >= 0) {
                            val buf = codec.getInputBuffer(i)!!
                            val n = extractor.readSampleData(buf, 0)
                            if (n < 0) {
                                codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true
                            } else {
                                codec.queueInputBuffer(i, 0, n, extractor.sampleTime, 0); extractor.advance()
                            }
                        }
                    }
                    val o = codec.dequeueOutputBuffer(info, 10_000)
                    when {
                        o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            channels = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            rate = codec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        o >= 0 -> {
                            val buf = codec.getOutputBuffer(o)!!
                            buf.position(info.offset); buf.limit(info.offset + info.size)
                            val shorts = buf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val frames = shorts.remaining() / channels.coerceAtLeast(1)
                            val mono = ShortArray(frames)
                            for (f in 0 until frames) {
                                var sum = 0
                                for (c in 0 until channels) sum += shorts.get(f * channels + c)
                                mono[f] = (sum / channels).toShort()
                            }
                            out.write(resampler.process(mono, rate))
                            codec.releaseOutputBuffer(o, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                        }
                    }
                }
            } finally {
                runCatching { codec.stop() }; runCatching { codec.release() }
            }
            out.flush()
            return durationUs / 1000
        } catch (e: InterruptedException) {
            throw e
        } catch (e: Unreadable) {
            throw e
        } catch (e: Exception) {
            throw Unreadable(e.message ?: "decode failed")
        } finally {
            extractor.release()
        }
    }

    /** Linear-interpolation resampler to 16 kHz, carrying its position across buffers. */
    private class Resampler {
        private var pos = 0.0
        private var last: Short = 0
        fun process(input: ShortArray, rate: Int): ByteArray {
            if (input.isEmpty()) return ByteArray(0)
            val step = rate.toDouble() / RATE
            val out = ArrayList<Short>((input.size / step).toInt() + 2)
            while (pos < input.size) {
                val i = pos.toInt()
                val a = if (i == 0) last else input[i - 1]
                val b = input[i]
                val frac = pos - i
                out.add((a + (b - a) * frac).toInt().toShort())
                pos += step
            }
            pos -= input.size
            last = input.last()
            val bytes = ByteArray(out.size * 2)
            out.forEachIndexed { k, s -> bytes[2 * k] = (s.toInt() and 0xFF).toByte(); bytes[2 * k + 1] = ((s.toInt() shr 8) and 0xFF).toByte() }
            return bytes
        }
    }
}
