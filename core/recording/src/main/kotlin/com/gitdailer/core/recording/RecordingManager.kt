package com.gitdailer.core.recording

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import com.gitdailer.core.common.AppLog
import com.gitdailer.data.memory.AudioStorageManager
import com.gitdailer.data.memory.ConversationRepository
import com.gitdailer.data.memory.Source
import com.gitdailer.domain.memory.FrameAnalyzer
import com.gitdailer.domain.memory.Vad
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.concurrent.thread

sealed interface RecState {
    data object Idle : RecState
    data class Recording(
        val conversationId: Long,
        val source: Source,
        val startedAt: Long,
        val elapsedMs: Long,
        val paused: Boolean,
        /** 0..1 input level for the live meter. */
        val level: Float,
        val contactName: String?,
    ) : RecState
    /** The platform silenced the microphone during a call; nothing was kept. */
    data object Silenced : RecState
    data class Failed(val reason: String) : RecState
    /** A recording just finished; the id is handed to processing. */
    data class Finished(val conversationId: Long) : RecState
}

/**
 * Records from the microphone into an encrypted AAC file: AudioRecord → MediaCodec AAC-LC (16 kHz mono,
 * 32 kbit/s, ~14 MB/hour) → ADTS frames → [com.gitdailer.domain.memory.StreamCipher]. No plaintext touches
 * storage. Complete chunks are flushed every few seconds so a crash or reboot loses at most a few seconds.
 * Runs on its own thread so it can never block the call screen or Telecom.
 */
@Singleton
class RecordingManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val storage: AudioStorageManager,
    private val repo: ConversationRepository,
    private val capability: RecordingCapabilityDetector,
    private val processing: dagger.Lazy<ProcessingScheduler>,
) {
    private val _state = MutableStateFlow<RecState>(RecState.Idle)
    val state: StateFlow<RecState> = _state.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stopFlag = AtomicBoolean(false)
    private val pauseFlag = AtomicBoolean(false)
    private var worker: Thread? = null

    val isActive: Boolean get() = _state.value is RecState.Recording

    /** Call only after RECORD_AUDIO is granted and consent accepted, from a visible screen (via [RecordingService]). */
    @SuppressLint("MissingPermission")
    @Synchronized
    fun start(source: Source, contactKey: String?, contactName: String?, number: String?): Boolean {
        if (isActive) return false
        stopFlag.set(false); pauseFlag.set(false)
        val title = when {
            source == Source.CALL_MIC && contactName != null -> context.getString(R.string.rec_title_call, contactName)
            source == Source.CALL_MIC -> context.getString(R.string.rec_title_call_unknown)
            else -> context.getString(R.string.rec_title_voice)
        }
        val startedAt = System.currentTimeMillis()
        val out = storage.newWriter()
        val id = runBlocking {
            repo.create(title, source, startedAt, ZoneId.systemDefault(),
                com.gitdailer.data.memory.StoredAudio(out.relPath, out.wrappedKey, 0), "audio/aac", contactKey, contactName, number, recording = true)
        }
        _state.value = RecState.Recording(id, source, startedAt, 0, false, 0f, contactName)
        worker = thread(name = "memory-recorder", priority = Thread.NORM_PRIORITY) { loop(id, source, out, contactName, startedAt) }
        return true
    }

    fun pause() { if (isActive) pauseFlag.set(true) }
    fun resume() { if (isActive) pauseFlag.set(false) }
    fun stop() { stopFlag.set(true) }

    /** Clears a terminal state (Finished, Silenced, Failed) once the UI has shown it. */
    fun acknowledge() { if (!isActive) _state.value = RecState.Idle }

    @SuppressLint("MissingPermission")
    private fun loop(id: Long, source: Source, out: AudioStorageManager.NewAudio, contactName: String?, startedAt: Long) {
        val rate = 16_000
        val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096)
        // Calls use the unprocessed recognition input: VOICE_COMMUNICATION's echo cancellation would remove the other person.
        val audioSource = if (source == Source.CALL_MIC) MediaRecorder.AudioSource.VOICE_RECOGNITION else MediaRecorder.AudioSource.MIC
        var record: AudioRecord? = null
        var codec: MediaCodec? = null
        val am = context.getSystemService(AudioManager::class.java)
        val silencedByPlatform = AtomicBoolean(false)
        val callback = object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
                val session = record?.audioSessionId ?: return
                if (configs.any { it.clientAudioSessionId == session && it.isClientSilenced }) silencedByPlatform.set(true)
            }
        }
        var samples = 0L
        var outcome: RecState = RecState.Failed("unknown")
        val analyzer = FrameAnalyzer(rate)
        var probeSilent = true
        try {
            record = AudioRecord(audioSource, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 2)
            if (record.state != AudioRecord.STATE_INITIALIZED) throw IllegalStateException("microphone unavailable")
            am?.registerAudioRecordingCallback(callback, Handler(Looper.getMainLooper()))
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 1).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, 32_000)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, minBuf * 2)
                }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
            record.startRecording()
            var recordingNow = true
            val pcm = ShortArray(minBuf / 2)
            val info = MediaCodec.BufferInfo()
            var lastFlush = System.currentTimeMillis()
            var probed = false
            while (true) {
                val stopping = stopFlag.get()
                if (pauseFlag.get() && !stopping) {
                    if (recordingNow) { record.stop(); recordingNow = false }
                    publish(id, source, startedAt, samples, true, 0f, contactName)
                    Thread.sleep(60); continue
                }
                if (!recordingNow && !stopping) { record.startRecording(); recordingNow = true }
                val n = if (stopping) 0 else record.read(pcm, 0, pcm.size)
                if (n < 0) throw IllegalStateException("read error $n")
                if (n > 0) {
                    analyzer.add(pcm, null, n)
                    if (!Vad.isSilent(pcm.copyOf(n), RecordingCapabilityDetector.SILENCE_DB)) probeSilent = false
                    feed(codec, pcm, n, samples * 1_000_000 / rate, info, out)
                    samples += n
                    var peak = 0; for (k in 0 until n) peak = maxOf(peak, kotlin.math.abs(pcm[k].toInt()))
                    publish(id, source, startedAt, samples, false, peak / 32768f, contactName)
                }
                // In-call: after a few seconds, ask whether Android silenced us. If so, keep nothing.
                if (!probed && samples * 1000 / rate >= RecordingCapabilityDetector.CHECK_AFTER_MS) {
                    probed = true
                    // A quiet room is fine for a voice note; only Android muting the app counts there.
                    val isCall = source == Source.CALL_MIC
                    if (silencedByPlatform.get() || (isCall && probeSilent)) {
                        if (isCall) capability.record(InCallCapability.SILENCED)
                        outcome = RecState.Silenced
                        break
                    } else if (isCall) capability.record(InCallCapability.MIC_ALLOWED)
                }
                if (stopping) {
                    // Keep trying until end-of-stream is queued (draining frees input buffers), or drain never ends.
                    var queued = false
                    for (attempt in 0 until 200) {
                        val i = codec.dequeueInputBuffer(10_000)
                        if (i >= 0) { codec.queueInputBuffer(i, 0, 0, samples * 1_000_000 / rate, MediaCodec.BUFFER_FLAG_END_OF_STREAM); queued = true; break }
                        drain(codec, info, out, untilEos = false)
                    }
                    if (queued) drain(codec, info, out, untilEos = true)
                    outcome = RecState.Finished(id)
                    break
                }
                drain(codec, info, out, untilEos = false)
                if (System.currentTimeMillis() - lastFlush > 4_000) { out.writer.flush(); lastFlush = System.currentTimeMillis() }
            }
        } catch (e: Exception) {
            AppLog.e("recording failed", e)
            outcome = RecState.Failed(e.message ?: "error")
        } finally {
            runCatching { am?.unregisterAudioRecordingCallback(callback) }
            runCatching { record?.stop() }; runCatching { record?.release() }
            runCatching { codec?.stop() }; runCatching { codec?.release() }
        }
        val durationMs = samples * 1000 / rate
        scope.launch {
            when {
                outcome is RecState.Finished && durationMs >= 500 -> {
                    runCatching { out.writer.close() }
                    repo.finishRecording(id, durationMs, out.file.length(), analyzer.finish().waveform(), interrupted = false)
                    // Queue it here too: the service may already be gone (stopped by Android) when this lands.
                    runCatching { processing.get().enqueue(id) }
                }
                else -> {
                    // Silenced, failed or too short: delete it rather than keep an empty or fake recording.
                    runCatching { out.writer.close() }
                    repo.deleteConversation(id)
                    if (outcome is RecState.Finished) outcome = RecState.Failed("too short")
                }
            }
            _state.value = outcome
        }
    }

    private fun publish(id: Long, source: Source, startedAt: Long, samples: Long, paused: Boolean, level: Float, name: String?) {
        _state.value = RecState.Recording(id, source, startedAt, samples * 1000 / 16_000, paused, level.coerceIn(0f, 1f), name)
    }

    private fun feed(codec: MediaCodec, pcm: ShortArray, n: Int, ptsUs: Long, info: MediaCodec.BufferInfo, out: AudioStorageManager.NewAudio) {
        var off = 0
        while (off < n) {
            val i = codec.dequeueInputBuffer(10_000)
            // Input full: empty the output side so the encoder can make progress.
            if (i < 0) { drain(codec, info, out, untilEos = false); continue }
            val buf = codec.getInputBuffer(i)!!.apply { clear() }
            val count = minOf(n - off, buf.capacity() / 2)
            val bb = java.nio.ByteBuffer.allocate(count * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            bb.asShortBuffer().put(pcm, off, count)
            buf.put(bb.array())
            codec.queueInputBuffer(i, 0, count * 2, ptsUs + off * 1_000_000L / 16_000, 0)
            off += count
        }
    }

    private fun drain(codec: MediaCodec, info: MediaCodec.BufferInfo, out: AudioStorageManager.NewAudio, untilEos: Boolean) {
        while (true) {
            val o = codec.dequeueOutputBuffer(info, if (untilEos) 10_000 else 0)
            when {
                o >= 0 -> {
                    val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (!isConfig && info.size > 0) {
                        val data = ByteArray(info.size)
                        codec.getOutputBuffer(o)!!.apply { position(info.offset); get(data) }
                        out.writer.write(Adts.header(data.size, 16_000, 1))
                        out.writer.write(data)
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
                o == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!untilEos) return
                else -> Unit
            }
        }
    }

    /**
     * After a crash or reboot: seals interrupted recordings (keeping every complete chunk) and queues them,
     * or deletes ones with nothing usable. Never touches the recording in progress.
     */
    suspend fun recoverInterrupted() {
        val active = (state.value as? RecState.Recording)?.conversationId
        for (c in repo.unfinishedRecordings()) {
            if (c.id == active) continue
            val size = if (c.audioPath != null && c.audioKey != null) storage.recover(c.audioPath!!, c.audioKey!!) else null
            if (size == null || size < 4096) repo.deleteConversation(c.id)
            else repo.finishRecording(c.id, durationMs = size * 8_000 / 32_000, bytes = size, waveform = null, interrupted = true)
        }
    }
}
