package com.gitdailer.data.local

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class Migration7To8Test {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test fun migrate7To8_keepsDataAndAddsScheduledCallsAndAutoWishes() = runTest {
        helper.createDatabase(DB, 7).use { db ->
            db.execSQL("INSERT INTO quick_response (id, text, position) VALUES (1, 'Busy', 0)")
            db.execSQL("INSERT INTO shared_spam (number, score, reason, count, updatedAt) VALUES ('+911400000000', 0.9, 'crowd', 5, 1)")
        }
        helper.runMigrationsAndValidate(DB, 8, true, AppDatabase.MIGRATION_7_8).close()
        val room = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java, DB)
            .addMigrations(*AppDatabase.MIGRATIONS).allowMainThreadQueries().build()
        assertThat(room.quickResponses().all().map { it.text }).containsExactly("Busy")
        assertThat(room.sharedSpam().count()).isEqualTo(1)

        val jobs = room.assistantJobs()
        val ids = jobs.insertAll(listOf(job("+919876543210", 2_000), job("+919812345678", 1_000)))
        assertThat(ids).hasSize(2)
        assertThat(jobs.nextDue()).isEqualTo(1_000)
        assertThat(jobs.due(1_500).map { it.number }).containsExactly("+919812345678")
        jobs.upsert(jobs.get(ids[1])!!.copy(status = "CANCELLED"))
        assertThat(jobs.nextDue()).isEqualTo(2_000)
        assertThat(jobs.byOriginKey("k|BIRTHDAY|2026-12-14")).isNull()

        val wishes = room.autoWishes()
        wishes.upsert(AutoWishEntity("k", "Amit", "+919876543210", birthday = true, anniversary = false, createdAt = 1))
        assertThat(wishes.observe("k").first()?.birthday).isTrue()
        wishes.delete("k")
        assertThat(wishes.all()).isEmpty()
        room.close()
    }

    private fun job(number: String, dueAt: Long) = AssistantJobEntity(
        batchId = "b", number = number, name = null, purpose = "deliver_message", message = "Hi", detailsJson = "{}",
        replyNeeded = false, hindi = false, dueAt = dueAt, status = "SCHEDULED", failure = null, attempts = 0, placedAt = null,
        noteId = null, reply = null, summary = null, reached = null, origin = "MANUAL", originKey = null, createdAt = 0, updatedAt = 0,
    )

    private companion object { const val DB = "migration-test-7-8.db" }
}
