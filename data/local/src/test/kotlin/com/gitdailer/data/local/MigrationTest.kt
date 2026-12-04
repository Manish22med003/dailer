package com.gitdailer.data.local

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test fun migrate1To2_keepsDataAndAddsArchive() = runTest {
        helper.createDatabase(DB, 1).use { db ->
            db.execSQL("INSERT INTO quick_response (id, text, position) VALUES (1, 'Busy', 0)")
        }
        helper.runMigrationsAndValidate(DB, 2, true, AppDatabase.MIGRATION_1_2).close()

        val room = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java, DB)
            .addMigrations(*AppDatabase.MIGRATIONS).allowMainThreadQueries().build()
        assertThat(room.quickResponses().all().map { it.text }).containsExactly("Busy")
        room.callArchive().insertAll(listOf(CallArchiveEntity(10, "+1555", "OUTGOING", null, 60, null, null, null, "ALLOWED")))
        room.callArchive().insertAll(listOf(CallArchiveEntity(10, "+1555", "OUTGOING", null, 61, null, null, null, "ALLOWED"))) // same call re-synced
        assertThat(room.callArchive().count()).isEqualTo(1)
        assertThat(room.callArchive().since(0).single().durationSeconds).isEqualTo(61)
        room.close()
    }

    private companion object { const val DB = "migration-test.db" }
}
