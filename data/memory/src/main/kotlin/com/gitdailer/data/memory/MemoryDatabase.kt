package com.gitdailer.data.memory

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Conversation Memory has its own database file, separate from call notes and reminders, so it can be
 * exported, wiped or crypto-shredded without touching anything else. Version 1; future versions add
 * explicit [Migration]s and never fall back to destructive migration.
 */
@Database(
    entities = [ConversationEntity::class, SegmentEntity::class, SummaryEntity::class, ActionEntity::class,
        FactEntity::class, ContactPolicyEntity::class, JobEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class MemoryDatabase : RoomDatabase() {
    abstract fun dao(): MemoryDao

    companion object {
        const val NAME = "memory.db"
        val MIGRATIONS: Array<Migration> = emptyArray()
    }
}

@Module
@InstallIn(SingletonComponent::class)
object MemoryDatabaseModule {
    @Provides @Singleton
    fun db(@ApplicationContext context: Context): MemoryDatabase =
        Room.databaseBuilder(context, MemoryDatabase::class.java, MemoryDatabase.NAME)
            .addMigrations(*MemoryDatabase.MIGRATIONS)
            .build()

    @Provides fun dao(db: MemoryDatabase): MemoryDao = db.dao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class MemoryBindings {
    @Binds abstract fun cipher(impl: KeystoreMemoryCipher): MemoryCipher
}
