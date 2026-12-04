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

    @Test fun migrate2To3_addsCallerMedia() = runTest {
        helper.createDatabase(DB3, 2).use { db ->
            db.execSQL("INSERT INTO call_archive (date, number, type, durationSeconds, presentation) VALUES (5, '+1', 'INCOMING', 3, 'ALLOWED')")
        }
        helper.runMigrationsAndValidate(DB3, 3, true, AppDatabase.MIGRATION_2_3).close()
        val room = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java, DB3)
            .addMigrations(*AppDatabase.MIGRATIONS).allowMainThreadQueries().build()
        assertThat(room.callArchive().count()).isEqualTo(1)
        room.callerMedia().upsert(CallerMediaEntity("key", "/x.mp4", "VIDEO", 1))
        assertThat(room.callerMedia().get("key")?.kind).isEqualTo("VIDEO")
        room.close()
    }

    @Test fun migrate3To4_addsCallerPoster() = runTest {
        helper.createDatabase(DB4, 3).use { db ->
            db.execSQL("INSERT INTO caller_media (lookupKey, path, kind, updatedAt) VALUES ('k', '/a.gif', 'ANIMATED', 1)")
        }
        helper.runMigrationsAndValidate(DB4, 4, true, AppDatabase.MIGRATION_3_4).close()
        val room = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java, DB4)
            .addMigrations(*AppDatabase.MIGRATIONS).allowMainThreadQueries().build()
        assertThat(room.callerMedia().get("k")?.kind).isEqualTo("ANIMATED")
        val repo = CallerPosterRepository(room.callerPoster())
        repo.save(CallerPoster("k", PosterFont.SERIF, 0xFFF2C14EL, showNumber = false))
        val p = repo.observe("k").first()!!
        assertThat(p.font).isEqualTo(PosterFont.SERIF)
        assertThat(p.showNumber).isFalse()
        room.close()
    }

    @Test fun mediaKinds() {
        assertThat(CallerMediaRepository.kindOf("video/mp4")).isEqualTo(CallerMediaKind.VIDEO)
        assertThat(CallerMediaRepository.kindOf("image/gif")).isEqualTo(CallerMediaKind.ANIMATED)
        assertThat(CallerMediaRepository.kindOf("image/jpeg")).isEqualTo(CallerMediaKind.IMAGE)
        assertThat(CallerMediaRepository.kindOf("audio/mpeg")).isNull()
        assertThat(CallerMediaRepository.fileName("abc", "video/mp4")).endsWith(".mp4")
        assertThat(CallerMediaRepository.fileName("abc", "video/mp4")).doesNotContain("abc")
    }

    private companion object { const val DB = "migration-test.db"; const val DB3 = "migration-test-3.db"; const val DB4 = "migration-test-4.db" }
}
