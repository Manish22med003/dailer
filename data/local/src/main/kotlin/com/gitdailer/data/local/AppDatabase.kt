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
        QuickResponseEntity::class, DismissedWarningEntity::class, CallArchiveEntity::class,
    ],
    version = 2,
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
        val MIGRATIONS = arrayOf<androidx.room.migration.Migration>(MIGRATION_1_2)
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
}
