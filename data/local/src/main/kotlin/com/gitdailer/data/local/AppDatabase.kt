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
        AppCallEntity::class,
    ],
    version = 6,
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
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `app_calls` ADD COLUMN `outgoing` INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATIONS = arrayOf<androidx.room.migration.Migration>(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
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
}
