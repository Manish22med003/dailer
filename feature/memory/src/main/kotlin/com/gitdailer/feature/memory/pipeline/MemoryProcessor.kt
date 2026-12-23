package com.gitdailer.feature.memory.pipeline

import android.content.Context
import android.telecom.TelecomManager
import com.gitdailer.core.ai.OnDeviceAi
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.recording.TranscriptionEngine
import com.gitdailer.core.recording.TranscriptionEngines
import com.gitdailer.core.recording.PcmDecoder
import com.gitdailer.core.recording.UtteranceResult
import com.gitdailer.data.memory.AudioStorageManager
import com.gitdailer.data.memory.ConversationRepository
import com.gitdailer.data.memory.EncryptedMediaDataSource
import com.gitdailer.data.memory.JobEntity
import com.gitdailer.data.memory.MemorySettings
import com.gitdailer.data.memory.Stage
import com.gitdailer.data.memory.TranscriptLine
import com.gitdailer.domain.memory.ActionExtractor
import com.gitdailer.domain.memory.AiSummary
import com.gitdailer.domain.memory.FrameAnalyzer
import com.gitdailer.domain.memory.MemoryFacts
import com.gitdailer.domain.memory.Span
import com.gitdailer.domain.memory.SpeakerDiarizer
import com.gitdailer.domain.memory.SummaryBuilder
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.sync.withLock
import javax.inject.Singleton

/**
 * The pipeline: decode → voice activity → speaker features → clustering → on-device recognition per
 * utterance (progress saved after each, so a crash resumes where it stopped) → extraction → summary
 * (optionally rewritten by the on-device model, grounded) → fact suggestions. Nothing leaves the phone.
 */
@Singleton
class MemoryProcessor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: ConversationRepository,
    private val storage: AudioStorageManager,
    private val asr: TranscriptionEngines,
    private val settings: MemorySettings,
    private val ai: OnDeviceAi,
) {
    enum class Outcome { DONE, RETRY_LATER, FAILED }

    /** Calls are more important than transcripts: wait while the phone is in a call. */
    @android.annotation.SuppressLint("MissingPermission") // checked just above; the default dialer may also ask
    fun inCall(): Boolean {
        val mode = context.getSystemService(android.media.AudioManager::class.java)?.mode
        if (mode == android.media.AudioManager.MODE_IN_CALL || mode == android.media.AudioManager.MODE_IN_COMMUNICATION) return true
        if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_PHONE_STATE) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false
        return try { context.getSystemService(TelecomManager::class.java)?.isInCall == true } catch (_: SecurityException) { false }
    }

    /** One conversation at a time: the speech engines are shared, and two workers would fight over them. */
    private val processing = kotlinx.coroutines.sync.Mutex()

    suspend fun process(id: Long, isStopped: () -> Boolean = { false }): Outcome = processing.withLock { processOne(id, isStopped) }

    private suspend fun processOne(id: Long, isStopped: () -> Boolean): Outcome {
        val e = repo.entity(id) ?: return Outcome.DONE
        if (e.recording) return Outcome.RETRY_LATER
        if (inCall()) return Outcome.RETRY_LATER
        val path = e.audioPath; val key = e.audioKey
        if (path == null || key == null) {
            // No audio (deleted by retention): summaries can still be rebuilt from an existing transcript.
            if (repo.transcript(id).isNotEmpty()) summarise(id) else repo.setStage(id, Stage.DONE)
            return Outcome.DONE
        }
        try {
            var job = repo.job(id)
            if (job?.plan == null) {
                repo.setStage(id, Stage.DECODING)
                val analyzer = FrameAnalyzer()
                val ms = EncryptedMediaDataSource(storage.openReader(path, key)).use { src ->
                    PcmDecoder.decode(src, cancelled = isStopped) { mono, right, n -> analyzer.add(mono, right, n) }
                }
                val track = analyzer.finish()
                repo.setAudioInfo(id, maxOf(ms, e.durationMs), track.waveform())
                val spans = track.spans()
                if (spans.isEmpty()) { repo.setStage(id, Stage.NO_SPEECH); repo.clearJob(id); return Outcome.DONE }
                val d = SpeakerDiarizer.cluster(spans.map(track::features))
                repo.setSpeakers(id, d.speakers)
                val plan = spans.indices.joinToString(";") { i ->
                    "${spans[i].startMs},${spans[i].endMs},${d.assignments[i].speaker},${d.assignments[i].confidence}"
                }
                job = JobEntity(id, Stage.TRANSCRIBING, 0, plan, 0, null, System.currentTimeMillis())
                repo.saveJob(job)
                repo.saveTranscript(id, emptyList())
            }
            val plan = parsePlan(job.plan!!)
            val lang = repo.entity(id)?.language ?: settings.get().language
            // Phone recogniser first where it exists, then Git Dailer's offline model (per the user's setting).
            val engines = asr.candidates(lang)
            if (engines.isEmpty()) {
                repo.setStage(id, Stage.UNSUPPORTED, if (asr.anyAvailable()) "language" else null); repo.clearJob(id); return Outcome.DONE
            }
            var engineIdx = 0
            var next = job.nextUtterance
            var languageMissing = false
            val misses = mutableMapOf<String, Int>()
            AppLog.i("memory asr: engines=${engines.joinToString { it.name }} lang=$lang utterances=${plan.size}")
            while (next < plan.size) {
                if (isStopped()) { asr.closeAll(); return Outcome.RETRY_LATER }
                if (inCall()) { asr.closeAll(); return Outcome.RETRY_LATER }
                repo.setStage(id, Stage.TRANSCRIBING, "${next + 1}/${plan.size}")
                val u = plan[next]
                val feed: (java.io.OutputStream) -> Unit = { out ->
                    EncryptedMediaDataSource(storage.openReader(path, key)).use { src ->
                        PcmDecoder.decode(src, u.span.startMs, u.span.endMs) { mono, _, n ->
                            val bb = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN); bb.asShortBuffer().put(mono, 0, n); out.write(bb.array())
                        }
                    }
                }
                // The utterance has speech energy (it is a voice span), so an empty answer means the engine
                // failed, not silence: try the other engines on the same utterance and keep the one that works.
                if (engines.size > 1) AppLog.i("memory asr: utterance ${next + 1}/${plan.size} on ${engines[engineIdx].name}")
                val (usedIdx, r) = recogniseWithFallback(engines, engineIdx) { it.recognise(lang, feed) }
                if (usedIdx != engineIdx) { engines[engineIdx].close(); engineIdx = usedIdx }
                when (r) {
                    is UtteranceResult.Text -> repo.appendLines(id, listOf(TranscriptLine(0, next, u.span.startMs, u.span.endMs, u.speaker, u.confidence, r.r.text, r.r.confidence, false)))
                    UtteranceResult.LanguageUnavailable -> { languageMissing = true; break }
                    else -> misses.merge(engines[engineIdx].name, 1, Int::plus)
                }
                next++
                repo.saveJob(job.copy(nextUtterance = next, updatedAt = System.currentTimeMillis()))
            }
            asr.closeAll()
            AppLog.i("memory asr: done lines=${repo.transcript(id).size} misses=$misses")
            if (languageMissing) { repo.setStage(id, Stage.UNSUPPORTED, "language"); repo.clearJob(id); return Outcome.DONE }
            // Voice was detected, so nothing transcribed means the engines couldn't read it, not "no speech".
            if (repo.transcript(id).isEmpty()) { repo.setStage(id, Stage.FAILED, TRANSCRIBE_FAILED); repo.clearJob(id); return Outcome.DONE }
            summarise(id)
            repo.clearJob(id)
            return Outcome.DONE
        } catch (e: PcmDecoder.Unreadable) {
            repo.setStage(id, Stage.FAILED, "unreadable"); repo.clearJob(id); return Outcome.FAILED
        } catch (e: InterruptedException) {
            return Outcome.RETRY_LATER
        } catch (e: Exception) {
            AppLog.e("memory processing failed", e)
            // No job row yet means the audio could not even be opened or decoded (missing file, key gone,
            // cipher error): count those attempts too, or the conversation would retry for ever.
            val j = repo.job(id) ?: JobEntity(id, Stage.DECODING, 0, null, 0, null, System.currentTimeMillis())
            if (j.attempts >= 3) { repo.setStage(id, Stage.FAILED, e.javaClass.simpleName); repo.clearJob(id); return Outcome.FAILED }
            repo.saveJob(j.copy(attempts = j.attempts + 1, error = e.javaClass.simpleName, updatedAt = System.currentTimeMillis()))
            return Outcome.RETRY_LATER
        }
    }

    /**
     * Extracts actions, builds the summary and suggests facts from the stored transcript. Also used after
     * the user edits the transcript, reassigns speakers or asks for a concise/detailed summary.
     */
    suspend fun summarise(id: Long, detailed: Boolean? = null) {
        val c = repo.conversation(id) ?: return
        repo.setStage(id, Stage.SUMMARISING)
        val lines = repo.transcript(id)
        val segments = lines.map { it.toSegment() }
        val anchor = Instant.ofEpochMilli(c.startedAt).atZone(c.zone)
        val speakers = maxOf(c.speakers, segments.map { it.speaker }.distinct().size)
        val actions = ActionExtractor.extract(segments, anchor, speakers)
        val prefs = settings.get()
        val wantDetailed = detailed ?: prefs.detailedSummaries
        var summary = SummaryBuilder.build(segments, actions, c.speakerMap, c.contactName, anchor, wantDetailed)
        val excluded = c.contactKey != null && c.contactKey in repo.excludedContacts()
        if (prefs.useAi && !excluded && segments.isNotEmpty()) {
            val active = runCatching { ai.refresh().active != null }.getOrDefault(false)
            if (active) {
                val out = runCatching { ai.complete(AiSummary.prompt(segments, c.speakerMap, c.contactName, wantDetailed), timeoutMs = 60_000) }.getOrNull()
                summary = AiSummary.merge(summary, AiSummary.parse(out, segments))
            }
        }
        repo.saveSummary(id, summary)
        repo.saveExtracted(id, actions)
        // Facts are only proposed once the user said which voice is theirs, so we know who the contact is.
        val key = c.contactKey
        if (key != null && c.meSpeaker != null && speakers >= 2 && !excluded) {
            MemoryFacts.suggest(segments, 1 - c.meSpeaker!!.coerceIn(0, 1)).forEach { f ->
                repo.suggestFact(key, f.text, id, f.segmentIdx, c.startedAt)
            }
        }
        repo.setStage(id, Stage.DONE)
    }

    data class Planned(val span: Span, val speaker: Int, val confidence: Float)

    companion object {
        /**
         * Runs one utterance on the current engine and, if it doesn't return text, on each other engine.
         * The utterance has speech energy, so an empty answer means that engine failed, not silence.
         * Returns the index of the engine to keep using and the best result.
         */
        suspend fun recogniseWithFallback(
            engines: List<TranscriptionEngine>, current: Int, run: suspend (TranscriptionEngine) -> UtteranceResult,
        ): Pair<Int, UtteranceResult> {
            var r = run(engines[current])
            if (r is UtteranceResult.Text) return current to r
            AppLog.w("memory asr: ${engines[current].name} gave $r")
            for (j in engines.indices) {
                if (j == current) continue
                val r2 = run(engines[j])
                if (r2 is UtteranceResult.Text) return j to r2
                if (r is UtteranceResult.LanguageUnavailable) r = r2
            }
            return current to r
        }

        /** stageDetail when voice was found but no engine could transcribe it. */
        const val TRANSCRIBE_FAILED = "transcribe"

        fun parsePlan(plan: String): List<Planned> = plan.split(';').filter { it.isNotBlank() }.map { p ->
            val f = p.split(',')
            Planned(Span(f[0].toLong(), f[1].toLong()), f[2].toInt(), f[3].toFloat())
        }
    }
}
