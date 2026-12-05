package com.gitdailer.data.memory

import com.gitdailer.domain.memory.ActionKind
import com.gitdailer.domain.memory.ActionStatus
import com.gitdailer.domain.memory.ConversationSummary
import com.gitdailer.domain.memory.Doc
import com.gitdailer.domain.memory.ExtractedAction
import com.gitdailer.domain.memory.OpenItem
import com.gitdailer.domain.memory.Party
import com.gitdailer.domain.memory.PromiseTracker
import com.gitdailer.domain.memory.RetentionMode
import com.gitdailer.domain.memory.SpeakerMap
import com.gitdailer.domain.memory.TrackedItem
import com.gitdailer.domain.memory.summaryFromJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The one place Conversation Memory data is read and written. Text is encrypted on the way in and
 * decrypted on the way out; nothing else in the app touches the database or the cipher directly.
 */
@Singleton
class ConversationRepository @Inject constructor(
    private val dao: MemoryDao,
    private val cipher: MemoryCipher,
    private val audio: AudioStorageManager,
) {
    private fun enc(s: String?) = s?.let(cipher::encrypt)
    private fun dec(s: String?) = s?.let(cipher::decrypt)

    fun toModel(e: ConversationEntity) = Conversation(
        id = e.id, title = dec(e.titleEnc) ?: "", source = e.source, contactKey = e.contactKey, contactName = dec(e.contactNameEnc),
        number = dec(e.numberEnc), startedAt = e.startedAt, zone = runCatching { ZoneId.of(e.zoneId) }.getOrDefault(ZoneId.systemDefault()),
        durationMs = e.durationMs, hasAudio = e.audioPath != null, audioBytes = e.audioBytes, waveform = e.waveform, stage = e.stage,
        stageDetail = e.stageDetail, favourite = e.favourite, pinned = e.pinned, archived = e.archived, important = e.important,
        retention = e.retention?.let { runCatching { RetentionMode.valueOf(it) }.getOrNull() }, note = dec(e.noteEnc),
        meSpeaker = e.meSpeaker, speakers = e.speakers, interrupted = e.interrupted, language = e.language,
    )

    private fun line(s: SegmentEntity) = TranscriptLine(s.id, s.idx, s.startMs, s.endMs, s.speaker, s.speakerConfidence,
        dec(s.textEnc) ?: "", s.confidence, s.edited)

    private fun action(a: ActionEntity, c: ConversationEntity?) = ActionItem(
        id = a.id, conversationId = a.conversationId, kind = ActionKind.valueOf(a.kind),
        owner = a.responsibleSpeaker?.let { SpeakerMap(c?.meSpeaker).partyOf(it) } ?: Party.UNKNOWN,
        responsibleSpeaker = a.responsibleSpeaker, text = dec(a.textEnc) ?: "", dueAt = a.dueAt, dueAmbiguous = a.dueAmbiguous,
        duePhrase = dec(a.duePhraseEnc), segmentIdx = a.segmentIdx, startMs = a.startMs, confidence = a.confidence,
        status = ActionStatus.valueOf(a.status), reminderId = a.reminderId, contactKey = a.contactKey,
        contactName = c?.let { dec(it.contactNameEnc) }, conversationAt = c?.startedAt ?: a.createdAt,
    )

    private fun fact(f: FactEntity) = MemoryFact(f.id, f.contactKey, dec(f.textEnc) ?: "", f.conversationId, f.segmentIdx, f.sourceAt,
        f.state == "CONFIRMED", f.pinned)

    // ---- Reading
    // Decryption runs off the main thread (.flowOn): these re-emit after every processing step.
    fun observeConversations(): Flow<List<Conversation>> = dao.observeAll().map { l -> l.map(::toModel) }.flowOn(Dispatchers.Default)
    fun observeConversation(id: Long): Flow<Conversation?> = dao.observeConversation(id).map { it?.let(::toModel) }.flowOn(Dispatchers.Default)
    fun observeForContact(key: String): Flow<List<Conversation>> = dao.observeForContact(key).map { l -> l.map(::toModel) }.flowOn(Dispatchers.Default)
    suspend fun conversation(id: Long): Conversation? = dao.conversation(id)?.let(::toModel)
    suspend fun entity(id: Long): ConversationEntity? = dao.conversation(id)
    fun observeTranscript(id: Long): Flow<List<TranscriptLine>> = dao.observeSegments(id).map { l -> l.map(::line) }.flowOn(Dispatchers.Default)
    suspend fun transcript(id: Long): List<TranscriptLine> = dao.segments(id).map(::line)
    fun observeSummary(id: Long): Flow<ConversationSummary?> = dao.observeSummary(id).map { s -> s?.let { dec(it.jsonEnc) }?.let(::summaryFromJson) }.flowOn(Dispatchers.Default)
    suspend fun summary(id: Long): ConversationSummary? = dao.summary(id)?.let { dec(it.jsonEnc) }?.let(::summaryFromJson)
    fun observeActions(id: Long): Flow<List<ActionItem>> =
        combine(dao.observeActions(id), dao.observeConversation(id)) { a, c -> a.map { action(it, c) } }
    fun observeOpenActions(): Flow<List<ActionItem>> = combine(dao.observeOpenActions(), dao.observeAll()) { a, cs ->
        val byId = cs.associateBy { it.id }; a.map { action(it, byId[it.conversationId]) }
    }
    fun observeFacts(key: String): Flow<List<MemoryFact>> = dao.observeFacts(key).map { l -> l.map(::fact) }
    suspend fun facts(key: String): List<MemoryFact> = dao.facts(key).map(::fact)
    fun observeAudioBytes(): Flow<Long> = dao.observeAudioBytes()
    fun observeCount(): Flow<Int> = dao.observeCount()
    fun observePolicy(key: String): Flow<ContactPolicy> = dao.observePolicy(key).map { p ->
        ContactPolicy(key, p?.locked ?: false, p?.excludeFromAi ?: false, p?.neverRecord ?: false)
    }
    suspend fun policy(key: String) = dao.policy(key).let { p -> ContactPolicy(key, p?.locked ?: false, p?.excludeFromAi ?: false, p?.neverRecord ?: false) }

    // ---- Creating
    suspend fun create(
        title: String, source: Source, startedAt: Long, zone: ZoneId, stored: StoredAudio?, mime: String?,
        contactKey: String? = null, contactName: String? = null, number: String? = null, recording: Boolean = false,
    ): Long {
        val now = System.currentTimeMillis()
        return dao.insert(ConversationEntity(
            titleEnc = enc(title), source = source, contactKey = contactKey, contactNameEnc = enc(contactName), numberEnc = enc(number),
            startedAt = startedAt, zoneId = zone.id, durationMs = 0, audioPath = stored?.relPath, audioMime = mime,
            audioBytes = stored?.bytes ?: 0, audioKey = stored?.wrappedKey, waveform = null,
            stage = if (recording) Stage.NONE else Stage.QUEUED, stageDetail = null, recording = recording, createdAt = now, updatedAt = now,
        ))
    }

    private suspend fun edit(id: Long, f: (ConversationEntity) -> ConversationEntity) {
        dao.conversation(id)?.let { dao.update(f(it).copy(updatedAt = System.currentTimeMillis())) }
    }

    suspend fun finishRecording(id: Long, durationMs: Long, bytes: Long, waveform: ByteArray?, interrupted: Boolean) = edit(id) {
        it.copy(recording = false, durationMs = durationMs, audioBytes = bytes, waveform = waveform, interrupted = interrupted, stage = Stage.QUEUED)
    }
    suspend fun setAudioInfo(id: Long, durationMs: Long, waveform: ByteArray?) = edit(id) { it.copy(durationMs = durationMs, waveform = waveform ?: it.waveform) }
    suspend fun setStage(id: Long, stage: Stage, detail: String? = null) = edit(id) { it.copy(stage = stage, stageDetail = detail) }
    suspend fun rename(id: Long, title: String) = edit(id) { it.copy(titleEnc = enc(title.trim().take(120))) }
    suspend fun setFavourite(id: Long, on: Boolean) = edit(id) { it.copy(favourite = on) }
    suspend fun setPinned(id: Long, on: Boolean) = edit(id) { it.copy(pinned = on) }
    suspend fun setArchived(id: Long, on: Boolean) = edit(id) { it.copy(archived = on) }
    suspend fun setImportant(id: Long, on: Boolean) = edit(id) { it.copy(important = on) }
    suspend fun setNote(id: Long, note: String?) = edit(id) { it.copy(noteEnc = enc(note?.takeIf { n -> n.isNotBlank() })) }
    suspend fun setRetention(id: Long, mode: RetentionMode?) = edit(id) { it.copy(retention = mode?.name) }
    suspend fun setLanguage(id: Long, tag: String?) = edit(id) { it.copy(language = tag) }
    suspend fun setContact(id: Long, key: String?, name: String?, number: String?) {
        edit(id) { it.copy(contactKey = key, contactNameEnc = enc(name), numberEnc = enc(number)) }
        dao.actions(id).forEach { dao.updateAction(it.copy(contactKey = key)) }
    }
    suspend fun setMeSpeaker(id: Long, speaker: Int?) = edit(id) { it.copy(meSpeaker = speaker) }
    suspend fun setSpeakers(id: Long, n: Int) = edit(id) { it.copy(speakers = n) }

    suspend fun editLine(segmentId: Long, text: String) = dao.editSegment(segmentId, cipher.encrypt(text.trim()))
    suspend fun setLineSpeaker(segmentId: Long, speaker: Int) = dao.setSpeaker(segmentId, speaker)

    suspend fun saveTranscript(id: Long, lines: List<TranscriptLine>) = dao.replaceTranscript(id, lines.map {
        SegmentEntity(conversationId = id, idx = it.idx, startMs = it.startMs, endMs = it.endMs, speaker = it.speaker,
            speakerConfidence = it.speakerConfidence, textEnc = cipher.encrypt(it.text), confidence = it.confidence)
    })
    suspend fun appendLines(id: Long, lines: List<TranscriptLine>) = dao.insertSegments(lines.map {
        SegmentEntity(conversationId = id, idx = it.idx, startMs = it.startMs, endMs = it.endMs, speaker = it.speaker,
            speakerConfidence = it.speakerConfidence, textEnc = cipher.encrypt(it.text), confidence = it.confidence)
    })

    suspend fun saveSummary(id: Long, s: ConversationSummary) =
        dao.upsertSummary(SummaryEntity(id, cipher.encrypt(s.toJson()), s.origin.name, s.detailed, System.currentTimeMillis()))

    /**
     * Stores extracted items. Earlier unreviewed proposals for this conversation are replaced; items the
     * user already accepted, completed or dismissed are kept and never proposed again.
     */
    suspend fun saveExtracted(id: Long, extracted: List<ExtractedAction>) {
        val c = dao.conversation(id) ?: return
        dao.deleteProposedActions(id)
        val existing = (c.contactKey?.let { dao.actionsForContact(it) } ?: dao.actions(id))
            .map { TrackedItem(it.dedupeKey, it.contactKey, ActionStatus.valueOf(it.status), it.dueAt) }
        val obligations = PromiseTracker.proposals(extracted, existing, c.contactKey)
        val others = extracted.filter { !it.isObligation }.filter { e -> existing.none { it.dedupeKey == e.dedupeKey } }
        val now = System.currentTimeMillis()
        dao.insertActions((obligations + others).map { a ->
            ActionEntity(conversationId = id, kind = a.kind.name, owner = Party.UNKNOWN.name, responsibleSpeaker = a.responsibleSpeaker,
                textEnc = cipher.encrypt(a.text), dueAt = a.due?.atMillis, dueAmbiguous = a.due?.ambiguous ?: false,
                duePhraseEnc = enc(a.due?.phrase), segmentIdx = a.segmentIdx, startMs = a.startMs, confidence = a.confidence,
                status = ActionStatus.PROPOSED.name, reminderId = null, contactKey = c.contactKey, dedupeKey = a.dedupeKey,
                createdAt = now, updatedAt = now)
        })
    }

    suspend fun setActionStatus(actionId: Long, status: ActionStatus, reminderId: Long? = null, dueAt: Long? = null) {
        val a = dao.action(actionId) ?: return
        dao.updateAction(a.copy(status = status.name, reminderId = reminderId ?: a.reminderId, dueAt = dueAt ?: a.dueAt,
            dueAmbiguous = if (dueAt != null) false else a.dueAmbiguous, updatedAt = System.currentTimeMillis()))
    }
    suspend fun editAction(actionId: Long, text: String) {
        val a = dao.action(actionId) ?: return
        dao.updateAction(a.copy(textEnc = cipher.encrypt(text.trim()), updatedAt = System.currentTimeMillis()))
    }
    suspend fun setActionResponsible(actionId: Long, speaker: Int?) {
        val a = dao.action(actionId) ?: return
        dao.updateAction(a.copy(responsibleSpeaker = speaker, updatedAt = System.currentTimeMillis()))
    }
    suspend fun action(actionId: Long): ActionItem? = dao.action(actionId)?.let { action(it, dao.conversation(it.conversationId)) }

    // ---- Facts
    suspend fun suggestFact(key: String, text: String, conversationId: Long, segmentIdx: Int, at: Long) {
        val existing = dao.facts(key).mapNotNull { dec(it.textEnc) }
        if (existing.any { com.gitdailer.domain.memory.Text.overlap(it, text) > 0.7f }) return
        val now = System.currentTimeMillis()
        dao.insertFact(FactEntity(contactKey = key, textEnc = cipher.encrypt(text), conversationId = conversationId, segmentIdx = segmentIdx,
            sourceAt = at, state = "SUGGESTED", createdAt = now, updatedAt = now))
    }
    suspend fun addFact(key: String, text: String) {
        val now = System.currentTimeMillis()
        dao.insertFact(FactEntity(contactKey = key, textEnc = cipher.encrypt(text.trim()), conversationId = null, segmentIdx = null,
            sourceAt = now, state = "CONFIRMED", createdAt = now, updatedAt = now))
    }
    private suspend fun editFact(id: Long, key: String, f: (FactEntity) -> FactEntity) {
        dao.facts(key).firstOrNull { it.id == id }?.let { dao.updateFact(f(it).copy(updatedAt = System.currentTimeMillis())) }
    }
    suspend fun confirmFact(id: Long, key: String) = editFact(id, key) { it.copy(state = "CONFIRMED") }
    suspend fun pinFact(id: Long, key: String, on: Boolean) = editFact(id, key) { it.copy(pinned = on) }
    suspend fun updateFactText(id: Long, key: String, text: String) = editFact(id, key) { it.copy(textEnc = cipher.encrypt(text.trim()), state = "CONFIRMED") }
    suspend fun deleteFact(id: Long) = dao.deleteFact(id)

    // ---- Policies
    suspend fun setPolicy(p: ContactPolicy) = dao.upsertPolicy(ContactPolicyEntity(p.contactKey, p.locked, p.excludeFromAi, p.neverRecord))
    suspend fun excludedContacts(): Set<String> = dao.policies().filter { it.excludeFromAi }.map { it.contactKey }.toSet()
    suspend fun lockedContacts(): Set<String> = dao.policies().filter { it.locked }.map { it.contactKey }.toSet()

    // ---- Search and answers (contacts excluded from AI and locked contacts are never searched)
    suspend fun searchCorpus(includeLocked: Boolean = false): Pair<List<Doc>, List<OpenItem>> {
        val hidden = excludedContacts() + if (includeLocked) emptySet() else lockedContacts()
        val convs = dao.all().filter { it.contactKey == null || it.contactKey !in hidden }.associateBy { it.id }
        val names = convs.mapValues { dec(it.value.contactNameEnc) }
        val docs = ArrayList<Doc>()
        dao.allSegments().forEach { s ->
            val c = convs[s.conversationId] ?: return@forEach
            val t = dec(s.textEnc) ?: return@forEach
            docs += Doc(c.id, Doc.Kind.SEGMENT, t, s.idx, s.startMs, c.startedAt, c.contactKey, names[c.id])
        }
        dao.allSummaries().forEach { s ->
            val c = convs[s.conversationId] ?: return@forEach
            val sum = dec(s.jsonEnc)?.let(::summaryFromJson) ?: return@forEach
            val text = (sum.executive.map { it.text } + sum.topics).joinToString(". ")
            if (text.isNotBlank()) docs += Doc(c.id, Doc.Kind.SUMMARY, text, sum.executive.firstOrNull()?.segmentIdx, sum.executive.firstOrNull()?.startMs, c.startedAt, c.contactKey, names[c.id])
        }
        val open = ArrayList<OpenItem>()
        dao.allActions().forEach { a ->
            val c = convs[a.conversationId] ?: return@forEach
            val text = dec(a.textEnc) ?: return@forEach
            val kind = ActionKind.valueOf(a.kind)
            val status = ActionStatus.valueOf(a.status)
            if (status == ActionStatus.DISMISSED) return@forEach
            docs += Doc(c.id, Doc.Kind.ACTION, text, a.segmentIdx, a.startMs, c.startedAt, c.contactKey, names[c.id], actionKind = kind)
            if (kind == ActionKind.COMMITMENT || kind == ActionKind.REQUEST) if (PromiseTracker.isOpen(status) && status != ActionStatus.PROPOSED) {
                val owner = a.responsibleSpeaker?.let { SpeakerMap(c.meSpeaker).partyOf(it) } ?: Party.UNKNOWN
                open += OpenItem(a.id, c.id, text, owner, c.contactKey, names[c.id], a.dueAt, a.segmentIdx, a.startMs, c.startedAt, kind)
            }
        }
        convs.values.forEach { c -> dec(c.noteEnc)?.let { docs += Doc(c.id, Doc.Kind.NOTE, it, null, null, c.startedAt, c.contactKey, names[c.id]) } }
        dao.allFacts().filter { it.state == "CONFIRMED" && it.contactKey !in hidden }.forEach { f ->
            val c = f.conversationId?.let { convs[it] }
            docs += Doc(f.conversationId ?: 0, Doc.Kind.FACT, dec(f.textEnc) ?: return@forEach, f.segmentIdx, null, f.sourceAt, f.contactKey, c?.let { names[it.id] })
        }
        return docs to open
    }

    suspend fun contactNames(): List<String> = dao.all().mapNotNull { dec(it.contactNameEnc) }.distinct()

    // ---- Jobs
    suspend fun job(id: Long) = dao.job(id)
    suspend fun saveJob(j: JobEntity) = dao.upsertJob(j)
    suspend fun clearJob(id: Long) = dao.deleteJob(id)
    suspend fun pendingProcessing() = dao.pendingProcessing()
    suspend fun unfinishedRecordings() = dao.unfinishedRecordings()

    // ---- Deleting
    /** Deletes the audio and its key; transcript and summary stay. */
    suspend fun deleteAudio(id: Long) {
        val c = dao.conversation(id) ?: return
        audio.delete(c.audioPath)
        dao.update(c.copy(audioPath = null, audioKey = null, audioBytes = 0, updatedAt = System.currentTimeMillis()))
    }

    /** Deletes the words; summary, actions and facts stay. Audio must already be gone (it could be re-transcribed). */
    suspend fun deleteTranscript(id: Long) {
        deleteAudio(id)
        dao.deleteSegments(id)
        dao.deleteJob(id)
    }

    suspend fun deleteConversation(id: Long) {
        val c = dao.conversation(id) ?: return
        audio.delete(c.audioPath)
        dao.detachFacts(id)
        dao.deleteJob(id)
        dao.deleteConversation(id)
    }
}
