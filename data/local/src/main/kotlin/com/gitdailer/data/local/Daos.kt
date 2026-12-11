package com.gitdailer.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SimPreferenceDao {
    @Query("SELECT * FROM sim_preference") fun observeAll(): Flow<List<SimPreferenceEntity>>
    @Query("SELECT * FROM sim_preference") suspend fun all(): List<SimPreferenceEntity>
    @Query("SELECT * FROM sim_preference WHERE `key` = :key") suspend fun get(key: String): SimPreferenceEntity?
    @Upsert suspend fun upsert(e: SimPreferenceEntity)
    @Query("DELETE FROM sim_preference WHERE `key` = :key") suspend fun delete(key: String)
    @Query("DELETE FROM sim_preference WHERE simKey = :simKey") suspend fun deleteForSim(simKey: String)
    @Query("DELETE FROM sim_preference") suspend fun clear()
}

@Dao
interface FavoriteOrderDao {
    @Query("SELECT * FROM favorite_order ORDER BY position") fun observe(): Flow<List<FavoriteOrderEntity>>
    @Query("SELECT * FROM favorite_order ORDER BY position") suspend fun all(): List<FavoriteOrderEntity>
    @Transaction
    suspend fun replace(order: List<String>) {
        clear()
        insertAll(order.mapIndexed { i, k -> FavoriteOrderEntity(k, i) })
    }
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(e: List<FavoriteOrderEntity>)
    @Query("DELETE FROM favorite_order") suspend fun clear()
}

@Dao
interface ContactNoteDao {
    @Query("SELECT * FROM contact_note WHERE lookupKey = :lookupKey ORDER BY updatedAt DESC")
    fun observeFor(lookupKey: String): Flow<List<ContactNoteEntity>>
    @Query("SELECT * FROM contact_note ORDER BY updatedAt DESC") fun observeAll(): Flow<List<ContactNoteEntity>>
    @Query("SELECT * FROM contact_note") suspend fun all(): List<ContactNoteEntity>
    @Upsert suspend fun upsert(e: ContactNoteEntity): Long
    @Query("DELETE FROM contact_note WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM contact_note") suspend fun clear()
    @Query("SELECT COUNT(*) FROM contact_note") fun count(): Flow<Int>
    @Query("UPDATE contact_note SET lookupKey = :new WHERE lookupKey = :old") suspend fun rekey(old: String, new: String)
}

@Dao
interface BlockRuleDao {
    @Query("SELECT * FROM block_rule ORDER BY createdAt") fun observe(): Flow<List<BlockRuleEntity>>
    @Query("SELECT * FROM block_rule ORDER BY createdAt") suspend fun all(): List<BlockRuleEntity>
    @Upsert suspend fun upsert(e: BlockRuleEntity): Long
    @Query("DELETE FROM block_rule WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM block_rule") suspend fun clear()
}

@Dao
interface SpamReportDao {
    @Query("SELECT * FROM spam_report ORDER BY reportedAt DESC") fun observe(): Flow<List<SpamReportEntity>>
    @Query("SELECT * FROM spam_report") suspend fun all(): List<SpamReportEntity>
    @Upsert suspend fun upsert(e: SpamReportEntity)
    @Query("DELETE FROM spam_report WHERE number = :number") suspend fun delete(number: String)
    @Query("DELETE FROM spam_report") suspend fun clear()
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminder WHERE done = 0 ORDER BY dueAt") fun observePending(): Flow<List<ReminderEntity>>
    @Query("SELECT * FROM reminder ORDER BY dueAt") suspend fun all(): List<ReminderEntity>
    @Query("SELECT * FROM reminder WHERE id = :id") suspend fun get(id: Long): ReminderEntity?
    @Upsert suspend fun upsert(e: ReminderEntity): Long
    @Query("UPDATE reminder SET done = 1 WHERE id = :id") suspend fun markDone(id: Long)
    @Query("DELETE FROM reminder WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM reminder") suspend fun clear()
}

@Dao
interface QuickResponseDao {
    @Query("SELECT * FROM quick_response ORDER BY position") fun observe(): Flow<List<QuickResponseEntity>>
    @Query("SELECT * FROM quick_response ORDER BY position") suspend fun all(): List<QuickResponseEntity>
    @Upsert suspend fun upsert(e: QuickResponseEntity): Long
    @Query("DELETE FROM quick_response WHERE id = :id") suspend fun delete(id: Long)
    @Query("SELECT COUNT(*) FROM quick_response") suspend fun count(): Int
    @Query("DELETE FROM quick_response") suspend fun clear()
}

@Dao
interface DismissedWarningDao {
    @Query("SELECT COUNT(*) > 0 FROM dismissed_warning WHERE number = :number AND kind = :kind")
    suspend fun isDismissed(number: String, kind: String): Boolean
    @Upsert suspend fun upsert(e: DismissedWarningEntity)
    @Query("SELECT * FROM dismissed_warning") suspend fun all(): List<DismissedWarningEntity>
    @Query("DELETE FROM dismissed_warning") suspend fun clear()
}

@Dao
interface CallArchiveDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(rows: List<CallArchiveEntity>)
    @Query("SELECT * FROM call_archive WHERE date >= :from ORDER BY date DESC") suspend fun since(from: Long): List<CallArchiveEntity>
    @Query("SELECT MAX(date) FROM call_archive") suspend fun newest(): Long?
    @Query("SELECT MIN(date) FROM call_archive") suspend fun oldest(): Long?
    @Query("SELECT COUNT(*) FROM call_archive") suspend fun count(): Int
    @Query("DELETE FROM call_archive WHERE date < :before") suspend fun deleteBefore(before: Long): Int
    @Query("DELETE FROM call_archive") suspend fun clear()
}

@Dao
interface CallerMediaDao {
    @Upsert suspend fun upsert(row: CallerMediaEntity)
    @Query("SELECT * FROM caller_media WHERE lookupKey = :lookupKey") suspend fun get(lookupKey: String): CallerMediaEntity?
    @Query("SELECT * FROM caller_media WHERE lookupKey = :lookupKey") fun observe(lookupKey: String): Flow<CallerMediaEntity?>
    @Query("SELECT * FROM caller_media") suspend fun all(): List<CallerMediaEntity>
    @Query("DELETE FROM caller_media WHERE lookupKey = :lookupKey") suspend fun delete(lookupKey: String)
    @Query("UPDATE OR REPLACE caller_media SET lookupKey = :new WHERE lookupKey = :old") suspend fun rekey(old: String, new: String)
}

@Dao
interface CallerPosterDao {
    @Upsert suspend fun upsert(row: CallerPosterEntity)
    @Query("SELECT * FROM caller_poster WHERE lookupKey = :lookupKey") fun observe(lookupKey: String): Flow<CallerPosterEntity?>
    @Query("SELECT * FROM caller_poster") suspend fun all(): List<CallerPosterEntity>
    @Query("DELETE FROM caller_poster WHERE lookupKey = :lookupKey") suspend fun delete(lookupKey: String)
}

@Dao
interface AppCallDao {
    @Query("SELECT * FROM app_calls WHERE at >= :from ORDER BY at DESC")
    fun observeSince(from: Long): Flow<List<AppCallEntity>>

    @Insert suspend fun insert(e: AppCallEntity): Long

    /** The latest entry for this caller in this app since [from], to turn a ringing call into a missed one. */
    @Query("SELECT * FROM app_calls WHERE app = :app AND title = :title AND at >= :from ORDER BY at DESC LIMIT 1")
    suspend fun latest(app: String, title: String, from: Long): AppCallEntity?

    @Query("UPDATE app_calls SET missed = 1 WHERE id = :id") suspend fun markMissed(id: Long)
    @Query("DELETE FROM app_calls WHERE app = :app") suspend fun deleteApp(app: String)
    @Query("DELETE FROM app_calls WHERE at < :before") suspend fun deleteOlder(before: Long)
    @Query("DELETE FROM app_calls WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM app_calls") suspend fun clear()
}

@Dao
interface ScamSignalDao {
    @Insert suspend fun insert(e: ScamSignalEntity): Long
    @Query("SELECT * FROM scam_signal WHERE at >= :from ORDER BY at DESC")
    suspend fun since(from: Long): List<ScamSignalEntity>
    @Query("SELECT * FROM scam_signal WHERE number = :number AND at >= :from ORDER BY at DESC")
    suspend fun forNumber(number: String, from: Long): List<ScamSignalEntity>
    @Query("DELETE FROM scam_signal WHERE at < :before") suspend fun deleteOlder(before: Long)
}

@Dao
interface SharedSpamDao {
    @androidx.room.Upsert suspend fun upsert(rows: List<SharedSpamEntity>)
    @Query("SELECT * FROM shared_spam WHERE number = :number") suspend fun find(number: String): SharedSpamEntity?
    @Query("DELETE FROM shared_spam WHERE number IN (:numbers)") suspend fun delete(numbers: List<String>)
    @Query("SELECT COUNT(*) FROM shared_spam") suspend fun count(): Int
    @Query("DELETE FROM shared_spam") suspend fun clear()
}

@Dao
interface AssistantJobDao {
    @Query("SELECT * FROM assistant_job ORDER BY dueAt") fun observeAll(): Flow<List<AssistantJobEntity>>
    @Query("SELECT * FROM assistant_job WHERE id = :id") suspend fun get(id: Long): AssistantJobEntity?
    @Query("SELECT * FROM assistant_job WHERE status = :status ORDER BY dueAt") suspend fun withStatus(status: String): List<AssistantJobEntity>
    @Query("SELECT * FROM assistant_job WHERE status = 'SCHEDULED' AND dueAt <= :until ORDER BY dueAt") suspend fun due(until: Long): List<AssistantJobEntity>
    @Query("SELECT MIN(dueAt) FROM assistant_job WHERE status = 'SCHEDULED'") suspend fun nextDue(): Long?
    @Query("SELECT * FROM assistant_job WHERE originKey = :key LIMIT 1") suspend fun byOriginKey(key: String): AssistantJobEntity?
    @Query("SELECT noteId FROM assistant_job WHERE noteId IS NOT NULL") suspend fun usedNoteIds(): List<String>
    @Insert suspend fun insertAll(rows: List<AssistantJobEntity>): List<Long>
    @Upsert suspend fun upsert(row: AssistantJobEntity): Long
    @Query("DELETE FROM assistant_job WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM assistant_job WHERE status IN ('DONE', 'NO_ANSWER', 'FAILED', 'CANCELLED') AND updatedAt < :before") suspend fun deleteFinishedBefore(before: Long)
}

@Dao
interface AutoWishDao {
    @Query("SELECT * FROM auto_wish ORDER BY name") fun observeAll(): Flow<List<AutoWishEntity>>
    @Query("SELECT * FROM auto_wish") suspend fun all(): List<AutoWishEntity>
    @Query("SELECT * FROM auto_wish WHERE lookupKey = :key") fun observe(key: String): Flow<AutoWishEntity?>
    @Upsert suspend fun upsert(row: AutoWishEntity)
    @Query("DELETE FROM auto_wish WHERE lookupKey = :key") suspend fun delete(key: String)
}
