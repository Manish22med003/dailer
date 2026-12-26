package com.pocketcal.app.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface EventDao {
    /** Every event. A personal calendar is small, so the UI expands occurrences in memory. */
    @Query("SELECT * FROM events ORDER BY startDate, title")
    fun observeAll(): Flow<List<EventEntity>>

    @Query("SELECT * FROM events ORDER BY startDate, title")
    suspend fun getAll(): List<EventEntity>

    @Upsert
    suspend fun upsert(event: EventEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(events: List<EventEntity>)

    @Delete
    suspend fun delete(event: EventEntity)

    @Query("DELETE FROM events WHERE categoryId = :categoryId")
    suspend fun deleteInCategory(categoryId: Long)

    @Query("DELETE FROM events")
    suspend fun deleteAll()
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY sortOrder, id")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sortOrder, id")
    suspend fun getAll(): List<CategoryEntity>

    /** Returns the row id, so a new category can be selected right after saving. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(category: CategoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(categories: List<CategoryEntity>)

    @Delete
    suspend fun delete(category: CategoryEntity)

    @Query("DELETE FROM categories WHERE builtInKey IS NULL")
    suspend fun deleteCustom()
}

@Dao
interface DayNoteDao {
    @Query("SELECT * FROM day_notes ORDER BY date, id")
    fun observeAll(): Flow<List<DayNoteEntity>>

    @Query("SELECT * FROM day_notes ORDER BY date, id")
    suspend fun getAll(): List<DayNoteEntity>

    @Upsert
    suspend fun upsert(note: DayNoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(notes: List<DayNoteEntity>)

    @Delete
    suspend fun delete(note: DayNoteEntity)

    @Query("DELETE FROM day_notes")
    suspend fun deleteAll()
}

@Dao
interface FamilyDao {
    @Query("SELECT * FROM family_people ORDER BY isMe DESC, name")
    fun observePeople(): Flow<List<FamilyPerson>>

    @Query("SELECT * FROM family_links")
    fun observeLinks(): Flow<List<FamilyLink>>

    @Query("SELECT * FROM family_people ORDER BY isMe DESC, name")
    suspend fun getPeople(): List<FamilyPerson>

    @Query("SELECT * FROM family_links")
    suspend fun getLinks(): List<FamilyLink>

    @Upsert
    suspend fun upsertPeople(people: List<FamilyPerson>)

    @Upsert
    suspend fun upsertLinks(links: List<FamilyLink>)

    @Query("DELETE FROM family_people WHERE uid IN (:uids)")
    suspend fun deletePeople(uids: List<String>)

    @Query("DELETE FROM family_links WHERE uid IN (:uids)")
    suspend fun deleteLinks(uids: List<String>)

    /** Every link that touches one of [uids], so deleting a person leaves no loose ends. */
    @Query("DELETE FROM family_links WHERE fromUid IN (:uids) OR toUid IN (:uids)")
    suspend fun deleteLinksOf(uids: List<String>)

    @Query("DELETE FROM family_people")
    suspend fun deleteAllPeople()

    @Query("DELETE FROM family_links")
    suspend fun deleteAllLinks()
}
