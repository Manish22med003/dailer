package com.gitdailer.data.memory

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoryDao {
    // Conversations
    @Insert suspend fun insert(c: ConversationEntity): Long
    @Update suspend fun update(c: ConversationEntity)
    @Query("SELECT * FROM conversation WHERE id = :id") suspend fun conversation(id: Long): ConversationEntity?
    @Query("SELECT * FROM conversation WHERE id = :id") fun observeConversation(id: Long): Flow<ConversationEntity?>
    @Query("SELECT * FROM conversation WHERE recording = 0 ORDER BY pinned DESC, startedAt DESC") fun observeAll(): Flow<List<ConversationEntity>>
    @Query("SELECT * FROM conversation WHERE recording = 0") suspend fun all(): List<ConversationEntity>
    @Query("SELECT * FROM conversation WHERE contactKey = :key AND recording = 0 ORDER BY startedAt DESC") fun observeForContact(key: String): Flow<List<ConversationEntity>>
    @Query("SELECT * FROM conversation WHERE contactKey = :key AND recording = 0 ORDER BY startedAt DESC") suspend fun forContact(key: String): List<ConversationEntity>
    @Query("SELECT * FROM conversation WHERE recording = 1") suspend fun unfinishedRecordings(): List<ConversationEntity>
    @Query("SELECT * FROM conversation WHERE stage IN ('QUEUED','DECODING','TRANSCRIBING','SUMMARISING')") suspend fun pendingProcessing(): List<ConversationEntity>
    @Query("DELETE FROM conversation WHERE id = :id") suspend fun deleteConversation(id: Long)
    @Query("SELECT COALESCE(SUM(audioBytes), 0) FROM conversation WHERE audioPath IS NOT NULL") fun observeAudioBytes(): Flow<Long>
    @Query("SELECT COUNT(*) FROM conversation WHERE recording = 0") fun observeCount(): Flow<Int>

    // Segments
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertSegments(s: List<SegmentEntity>)
    @Query("SELECT * FROM segment WHERE conversationId = :id ORDER BY idx") suspend fun segments(id: Long): List<SegmentEntity>
    @Query("SELECT * FROM segment WHERE conversationId = :id ORDER BY idx") fun observeSegments(id: Long): Flow<List<SegmentEntity>>
    @Query("SELECT * FROM segment") suspend fun allSegments(): List<SegmentEntity>
    @Query("DELETE FROM segment WHERE conversationId = :id") suspend fun deleteSegments(id: Long)
    @Query("UPDATE segment SET textEnc = :textEnc, edited = 1 WHERE id = :segmentId") suspend fun editSegment(segmentId: Long, textEnc: String)
    @Query("UPDATE segment SET speaker = :speaker, speakerConfidence = 1.0 WHERE id = :segmentId") suspend fun setSpeaker(segmentId: Long, speaker: Int)
    @Query("SELECT COUNT(*) FROM segment WHERE conversationId = :id") suspend fun segmentCount(id: Long): Int

    // Summaries
    @Upsert suspend fun upsertSummary(s: SummaryEntity)
    @Query("SELECT * FROM summary WHERE conversationId = :id") suspend fun summary(id: Long): SummaryEntity?
    @Query("SELECT * FROM summary WHERE conversationId = :id") fun observeSummary(id: Long): Flow<SummaryEntity?>
    @Query("SELECT * FROM summary") suspend fun allSummaries(): List<SummaryEntity>

    // Actions
    @Insert suspend fun insertActions(a: List<ActionEntity>): List<Long>
    @Update suspend fun updateAction(a: ActionEntity)
    @Query("SELECT * FROM action_item WHERE id = :id") suspend fun action(id: Long): ActionEntity?
    @Query("SELECT * FROM action_item WHERE conversationId = :id ORDER BY startMs") fun observeActions(id: Long): Flow<List<ActionEntity>>
    @Query("SELECT * FROM action_item WHERE conversationId = :id ORDER BY startMs") suspend fun actions(id: Long): List<ActionEntity>
    @Query("SELECT * FROM action_item") suspend fun allActions(): List<ActionEntity>
    @Query("SELECT * FROM action_item WHERE status IN ('PROPOSED','ACCEPTED','SNOOZED') ORDER BY COALESCE(dueAt, 9223372036854775807)") fun observeOpenActions(): Flow<List<ActionEntity>>
    @Query("SELECT * FROM action_item WHERE contactKey = :key") suspend fun actionsForContact(key: String): List<ActionEntity>
    @Query("DELETE FROM action_item WHERE conversationId = :id AND status = 'PROPOSED'") suspend fun deleteProposedActions(id: Long)

    // Facts
    @Insert suspend fun insertFact(f: FactEntity): Long
    @Update suspend fun updateFact(f: FactEntity)
    @Query("DELETE FROM memory_fact WHERE id = :id") suspend fun deleteFact(id: Long)
    @Query("SELECT * FROM memory_fact WHERE contactKey = :key ORDER BY pinned DESC, sourceAt DESC") fun observeFacts(key: String): Flow<List<FactEntity>>
    @Query("SELECT * FROM memory_fact WHERE contactKey = :key") suspend fun facts(key: String): List<FactEntity>
    @Query("SELECT * FROM memory_fact") suspend fun allFacts(): List<FactEntity>
    @Query("UPDATE memory_fact SET conversationId = NULL, segmentIdx = NULL WHERE conversationId = :id") suspend fun detachFacts(id: Long)

    // Contact policies
    @Upsert suspend fun upsertPolicy(p: ContactPolicyEntity)
    @Query("SELECT * FROM contact_policy WHERE contactKey = :key") suspend fun policy(key: String): ContactPolicyEntity?
    @Query("SELECT * FROM contact_policy WHERE contactKey = :key") fun observePolicy(key: String): Flow<ContactPolicyEntity?>
    @Query("SELECT * FROM contact_policy") suspend fun policies(): List<ContactPolicyEntity>

    // Jobs
    @Upsert suspend fun upsertJob(j: JobEntity)
    @Query("SELECT * FROM processing_job WHERE conversationId = :id") suspend fun job(id: Long): JobEntity?
    @Query("DELETE FROM processing_job WHERE conversationId = :id") suspend fun deleteJob(id: Long)

    @Transaction
    suspend fun replaceTranscript(id: Long, segments: List<SegmentEntity>) { deleteSegments(id); insertSegments(segments) }
}
