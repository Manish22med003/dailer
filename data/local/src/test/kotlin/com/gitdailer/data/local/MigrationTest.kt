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

    @Test fun migrate4To5_addsAppCalls() = runTest {
        helper.createDatabase(DB5, 4).use { db ->
            db.execSQL("INSERT INTO caller_poster (lookupKey, font, color, showNumber, updatedAt) VALUES ('k', 'SERIF', 1, NULL, 1)")
        }
        helper.runMigrationsAndValidate(DB5, 5, true, AppDatabase.MIGRATION_4_5).close()
        helper.runMigrationsAndValidate(DB5, 6, true, AppDatabase.MIGRATION_5_6).close()
        val room = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java, DB5)
            .addMigrations(*AppDatabase.MIGRATIONS).allowMainThreadQueries().build()
        val repo = AppCallsRepository(room.appCalls())
        val t = 1_000_000_000L
        repo.record("com.whatsapp", "Asha", t, AppCallDetector.Kind.INCOMING, "k1")
        repo.record("com.whatsapp", "Asha", t + 5_000, AppCallDetector.Kind.INCOMING, "k1") // reposted while ringing
        repo.record("com.whatsapp", "Asha", t + 40_000, AppCallDetector.Kind.MISSED, "k2") // then missed
        repo.record("com.microsoft.teams", "Ravi", t + 60_000, AppCallDetector.Kind.MISSED, "k3")
        repo.record("com.whatsapp", "Meera", t + 70_000, AppCallDetector.Kind.OUTGOING, "k4") // Calling…
        repo.record("com.whatsapp", "Meera", t + 75_000, AppCallDetector.Kind.OUTGOING, "k4") // Ringing…
        repo.record("com.whatsapp", "Meera", t + 90_000, AppCallDetector.Kind.MISSED, "k5") // never turns your own call into missed
        repo.record("com.whatsapp", "Ravi", t + 100_000, AppCallDetector.Kind.INCOMING, "k6") // answered…
        repo.record("com.whatsapp", "Ravi", t + 110_000, AppCallDetector.Kind.OUTGOING, "k6") // …ongoing notification: same call
        repo.record("com.whatsapp", "Ravi", t + 280_000, AppCallDetector.Kind.OUTGOING, "k6") // still reposted after 3 min: same call
        val all = repo.observe(0).first()
        assertThat(all.map { it.title to it.missed }).containsExactly("Ravi" to false, "Meera" to false, "Ravi" to true, "Asha" to true).inOrder()
        assertThat(all.map { it.outgoing }).containsExactly(false, true, false, false).inOrder()
        repo.deleteApp("com.microsoft.teams")
        assertThat(repo.observe(0).first().map { it.app }.distinct()).containsExactly("com.whatsapp")
        room.close()
    }

    /** The first 1.2.1 (8) build left v5 (no `outgoing`) on test phones: those rows must survive the move to v6. */
    @Test fun migrate5To6_keepsFirstBuildRows() = runTest {
        helper.createDatabase(DB6, 5).use { db ->
            db.execSQL("INSERT INTO app_calls (app, title, at, missed, notificationKey) VALUES ('com.whatsapp', 'Asha', 5, 1, 'k')")
        }
        helper.runMigrationsAndValidate(DB6, 6, true, AppDatabase.MIGRATION_5_6).close()
        val room = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java, DB6)
            .addMigrations(*AppDatabase.MIGRATIONS).allowMainThreadQueries().build()
        val all = AppCallsRepository(room.appCalls()).observe(0).first()
        assertThat(all.map { Triple(it.title, it.missed, it.outgoing) }).containsExactly(Triple("Asha", true, false))
        room.close()
    }

    /** The owner's phone: v5 from the SECOND 1.2.1 build already had `outgoing` (no default). 5→6 must not crash ("duplicate column"). */
    @Test fun migrate5To6_whenSecondBuildAlreadyAddedOutgoing() = runTest {
        helper.createDatabase(DB7, 5).use { db ->
            db.execSQL("DROP TABLE `app_calls`")
            db.execSQL("CREATE TABLE IF NOT EXISTS `app_calls` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `app` TEXT NOT NULL, " +
                "`title` TEXT NOT NULL, `at` INTEGER NOT NULL, `missed` INTEGER NOT NULL, `notificationKey` TEXT, `outgoing` INTEGER NOT NULL)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_app_calls_app_at` ON `app_calls` (`app`, `at`)")
            db.execSQL("INSERT INTO app_calls (app, title, at, missed, notificationKey, outgoing) VALUES ('com.whatsapp', 'Meera', 9, 0, 'k', 1)")
        }
        helper.runMigrationsAndValidate(DB7, 6, true, AppDatabase.MIGRATION_5_6).close()
        helper.runMigrationsAndValidate(DB7, 7, true, AppDatabase.MIGRATION_6_7).close()
        val room = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java, DB7)
            .addMigrations(*AppDatabase.MIGRATIONS).allowMainThreadQueries().build()
        val all = AppCallsRepository(room.appCalls()).observe(0).first()
        assertThat(all.map { Triple(it.title, it.missed, it.outgoing) }).containsExactly(Triple("Meera", false, true))
        room.close()
    }

    /** Running 5→6 on a table that already has the column with its default changes nothing. */
    @Test fun migrate5To6_isIdempotent() = runTest {
        helper.createDatabase(DB8, 5).use { db ->
            db.execSQL("ALTER TABLE `app_calls` ADD COLUMN `outgoing` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("INSERT INTO app_calls (app, title, at, missed, notificationKey) VALUES ('com.whatsapp', 'Asha', 5, 1, 'k')")
        }
        helper.runMigrationsAndValidate(DB8, 6, true, AppDatabase.MIGRATION_5_6).use { db ->
            AppDatabase.migrate5To6(db) // a second run is harmless
            db.query("SELECT COUNT(*) FROM app_calls").use { c -> c.moveToFirst(); assertThat(c.getInt(0)).isEqualTo(1) }
        }
    }

    @Test fun migrate6To7_addsScamSignalsAndSharedSpam() = runTest {
        helper.createDatabase(DB9, 6).use { db ->
            db.execSQL("INSERT INTO app_calls (app, title, at, missed, notificationKey, outgoing) VALUES ('com.whatsapp', 'Asha', 5, 1, 'k', 0)")
        }
        helper.runMigrationsAndValidate(DB9, 7, true, AppDatabase.MIGRATION_6_7).close()
        val room = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java, DB9)
            .addMigrations(*AppDatabase.MIGRATIONS).allowMainThreadQueries().build()
        val signals = ScamSignalsRepository(room.scamSignals(), room.spamReports(), room.blockRules())
        signals.record("+919876543210", KoveContract.SPAM, KoveContract.R_SPAM_SERIES, at = 1_000_000L)
        signals.record("+919876543210", KoveContract.SPAM, KoveContract.R_SPAM_SERIES, at = 1_060_000L) // same call minute: one row
        assertThat(signals.forNumber("+919876543210", 0)).hasSize(1)
        val shared = SharedSpamRepository(room.sharedSpam())
        shared.apply(listOf(SharedSpamEntity("+911400000000", 0.9, "crowd", 5, 1)), emptyList())
        assertThat(shared.find("+911400000000")?.count).isEqualTo(5)
        shared.apply(emptyList(), listOf("+911400000000"))
        assertThat(shared.count()).isEqualTo(0)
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

    private companion object { const val DB = "migration-test.db"; const val DB3 = "migration-test-3.db"; const val DB4 = "migration-test-4.db"; const val DB5 = "migration-test-5.db"; const val DB6 = "migration-test-6.db"; const val DB7 = "migration-test-7.db"; const val DB8 = "migration-test-8.db"; const val DB9 = "migration-test-9.db" }
}
