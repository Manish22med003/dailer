package com.gitdailer.feature.memory.pipeline

import android.content.Context
import androidx.work.WorkManager
import com.gitdailer.data.memory.ConversationRepository
import com.gitdailer.telecom.ReminderScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** Deletion that also cancels the conversation's queued work and the reminders it created. */
@Singleton
class MemoryOps @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: ConversationRepository,
    private val reminders: ReminderScheduler,
) {
    suspend fun delete(id: Long) {
        runCatching { WorkManager.getInstance(context).cancelUniqueWork("memory-process-$id") }
        repo.observeActions(id).first().forEach { a -> a.reminderId?.let { runCatching { reminders.cancel(it) } } }
        repo.deleteConversation(id)
    }
}
