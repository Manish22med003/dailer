package com.gitdailer.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * App-private database. Every schema change ships an explicit migration (exported schemas live
 * in data/local/schemas); destructive fallback is never enabled.
 */
@Database(
    entities = [
        SimPreferenceEntity::class, FavoriteOrderEntity::class, ContactNoteEntity::class,
        BlockRuleEntity::class, SpamReportEntity::class, ReminderEntity::class,
        QuickResponseEntity::class, DismissedWarningEntity::class, CallArchiveEntity::class, CallerMediaEntity::class, CallerPosterEntity::class,
        AppCallEntity::class, ScamSignalEntity::class, SharedSpamEntity::class,
        AssistantJobEntity::class, AutoWishEntity::class,
    ],
    version = 8,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun simPreferences(): SimPreferenceDao
    abstract fun favoriteOrder(): FavoriteOrderDao
    abstract fun notes(): ContactNoteDao
    abstract fun blockRules(): BlockRuleDao
    abstract fun spamReports(): SpamReportDao
    abstract fun reminders(): ReminderDao
    abstract fun quickResponses(): QuickResponseDao
    abstract fun dismissedWarnings(): DismissedWarningDao
    abstract fun callArchive(): CallArchiveDao
    abstract fun callerMedia(): CallerMediaDao
    abstract fun callerPoster(): CallerPosterDao
    abstract fun appCalls(): AppCallDao
    abstract fun scamSignals(): ScamSignalDao
    abstract fun sharedSpam(): SharedSpamDao
    abstract fun assistantJobs(): AssistantJobDao
    abstract fun autoWishes(): AutoWishDao

    companion object {
        const val NAME = "gitdailer.db"
        /** Append migrations here, e.g. MIGRATION_1_2; tests verify every path. */
        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `call_archive` (`date` INTEGER NOT NULL, `number` TEXT NOT NULL, `type` TEXT NOT NULL, " +
                        "`normalizedNumber` TEXT, `durationSeconds` INTEGER NOT NULL, `phoneAccountComponent` TEXT, `phoneAccountId` TEXT, " +
                        "`cachedName` TEXT, `presentation` TEXT NOT NULL, PRIMARY KEY(`date`, `number`, `type`))",
                )
            }
        }
        val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `caller_media` (`lookupKey` TEXT NOT NULL, `path` TEXT NOT NULL, `kind` TEXT NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`lookupKey`))",
                )
            }
        }
        val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `caller_poster` (`lookupKey` TEXT NOT NULL, `font` TEXT NOT NULL, `color` INTEGER NOT NULL, " +
                        "`showNumber` INTEGER, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`lookupKey`))",
                )
            }
        }
        val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `app_calls` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `app` TEXT NOT NULL, " +
                        "`title` TEXT NOT NULL, `at` INTEGER NOT NULL, `missed` INTEGER NOT NULL, `notificationKey` TEXT)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_app_calls_app_at` ON `app_calls` (`app`, `at`)")
            }
        }
        /**
         * 1.2.1 (8) second build: calls you make from other apps. A NEW version, never an edit of 4→5, because the
         * first 1.2.1 (8) build already created v5 without this column on test phones. Rule: shipped/installed
         * migrations are never edited; add the next version instead.
         */
        val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) = migrate5To6(db)
        }

        /**
         * Idempotent (1.3): a test phone that ran the second 1.2.1 (8) build already has `outgoing` in v5, but
         * without the default Room expects. Three cases: column missing → add it; present without default →
         * rebuild the table with the default (rows kept); present with default → nothing to do.
         */
        internal fun migrate5To6(db: androidx.sqlite.db.SupportSQLiteDatabase) {
            var exists = false
            var hasDefault = false
            db.query("PRAGMA table_info(`app_calls`)").use { c ->
                val name = c.getColumnIndex("name")
                val dflt = c.getColumnIndex("dflt_value")
                while (c.moveToNext()) if (c.getString(name) == "outgoing") { exists = true; hasDefault = !c.isNull(dflt) }
            }
            when {
                !exists -> db.execSQL("ALTER TABLE `app_calls` ADD COLUMN `outgoing` INTEGER NOT NULL DEFAULT 0")
                !hasDefault -> {
                    db.execSQL(
                        "CREATE TABLE `app_calls_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `app` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                            "`at` INTEGER NOT NULL, `missed` INTEGER NOT NULL, `notificationKey` TEXT, `outgoing` INTEGER NOT NULL DEFAULT 0)",
                    )
                    db.execSQL("INSERT INTO `app_calls_new` (`id`, `app`, `title`, `at`, `missed`, `notificationKey`, `outgoing`) " +
                        "SELECT `id`, `app`, `title`, `at`, `missed`, `notificationKey`, `outgoing` FROM `app_calls`")
                    db.execSQL("DROP TABLE `app_calls`")
                    db.execSQL("ALTER TABLE `app_calls_new` RENAME TO `app_calls`")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_app_calls_app_at` ON `app_calls` (`app`, `at`)")
                }
            }
        }

        /** 1.3: scam signals (scam shield + the Kove link) and the shared spam list (download only, warn-only). */
        val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `scam_signal` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `number` TEXT NOT NULL, " +
                        "`verdict` TEXT NOT NULL, `reasonCode` TEXT NOT NULL, `at` INTEGER NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_scam_signal_number` ON `scam_signal` (`number`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_scam_signal_at` ON `scam_signal` (`at`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `shared_spam` (`number` TEXT NOT NULL, `score` REAL NOT NULL, `reason` TEXT NOT NULL, " +
                        "`count` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`number`))",
                )
            }
        }
        /** 1.4: scheduled assistant calls and the contacts wished automatically every year. Only new tables. */
        val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `assistant_job` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `batchId` TEXT NOT NULL, " +
                        "`number` TEXT NOT NULL, `name` TEXT, `purpose` TEXT NOT NULL, `message` TEXT NOT NULL, `detailsJson` TEXT NOT NULL, " +
                        "`replyNeeded` INTEGER NOT NULL, `hindi` INTEGER NOT NULL, `dueAt` INTEGER NOT NULL, `status` TEXT NOT NULL, " +
                        "`failure` TEXT, `attempts` INTEGER NOT NULL, `placedAt` INTEGER, `noteId` TEXT, `reply` TEXT, `summary` TEXT, " +
                        "`reached` INTEGER, `origin` TEXT NOT NULL, `originKey` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_assistant_job_dueAt` ON `assistant_job` (`dueAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_assistant_job_status` ON `assistant_job` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_assistant_job_originKey` ON `assistant_job` (`originKey`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `auto_wish` (`lookupKey` TEXT NOT NULL, `name` TEXT NOT NULL, `number` TEXT NOT NULL, " +
                        "`birthday` INTEGER NOT NULL, `anniversary` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`lookupKey`))",
                )
            }
        }
        val MIGRATIONS = arrayOf<androidx.room.migration.Migration>(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .addMigrations(*AppDatabase.MIGRATIONS)
            .build()

    @Provides fun simPrefs(db: AppDatabase) = db.simPreferences()
    @Provides fun favOrder(db: AppDatabase) = db.favoriteOrder()
    @Provides fun notes(db: AppDatabase) = db.notes()
    @Provides fun rules(db: AppDatabase) = db.blockRules()
    @Provides fun spam(db: AppDatabase) = db.spamReports()
    @Provides fun reminders(db: AppDatabase) = db.reminders()
    @Provides fun quick(db: AppDatabase) = db.quickResponses()
    @Provides fun dismissed(db: AppDatabase) = db.dismissedWarnings()
    @Provides fun callArchive(db: AppDatabase) = db.callArchive()
    @Provides fun callerMedia(db: AppDatabase) = db.callerMedia()
    @Provides fun callerPoster(db: AppDatabase) = db.callerPoster()
    @Provides fun appCalls(db: AppDatabase) = db.appCalls()
    @Provides fun scamSignals(db: AppDatabase) = db.scamSignals()
    @Provides fun sharedSpam(db: AppDatabase) = db.sharedSpam()
    @Provides fun assistantJobs(db: AppDatabase) = db.assistantJobs()
    @Provides fun autoWishes(db: AppDatabase) = db.autoWishes()
}
