package com.gitdailer.feature.memory.pipeline

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.gitdailer.core.recording.AudioImportManager
import com.gitdailer.core.recording.ProcessingScheduler
import com.gitdailer.core.recording.RecordingManager
import com.gitdailer.data.memory.ConversationRepository
import com.gitdailer.data.memory.PrivacyAndRetentionManager
import dagger.Binds
import dagger.Module
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@EntryPoint
@InstallIn(SingletonComponent::class)
interface MemoryWorkEntryPoint {
    fun processor(): MemoryProcessor
    fun repo(): ConversationRepository
    fun retention(): PrivacyAndRetentionManager
    fun importer(): AudioImportManager
    fun recorder(): RecordingManager
    fun scheduler(): MemoryScheduler
}

/** Processes one conversation. Unique per conversation; retried with backoff while a call is active. */
class ProcessConversationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getLong(KEY_ID, -1).takeIf { it > 0 } ?: return Result.failure()
        val ep = EntryPointAccessors.fromApplication(applicationContext, MemoryWorkEntryPoint::class.java)
        return when (ep.processor().process(id) { isStopped }) {
            MemoryProcessor.Outcome.DONE -> Result.success()
            MemoryProcessor.Outcome.RETRY_LATER -> Result.retry()
            MemoryProcessor.Outcome.FAILED -> Result.failure()
        }
    }

    companion object { const val KEY_ID = "conversationId" }
}

/** Daily: recover interrupted recordings, re-queue unfinished work, import new recorder-folder files, apply retention. */
class MemoryMaintenanceWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ep = EntryPointAccessors.fromApplication(applicationContext, MemoryWorkEntryPoint::class.java)
        runCatching { ep.recorder().recoverInterrupted() }
        runCatching { ep.repo().pendingProcessing().forEach { ep.scheduler().enqueue(it.id) } }
        runCatching { ep.importer().scanRecorderFolder() }
        runCatching { ep.retention().applyRetention() }
        return Result.success()
    }
}

@Singleton
class MemoryScheduler @Inject constructor(@ApplicationContext private val context: Context) : ProcessingScheduler {
    private val wm get() = WorkManager.getInstance(context)

    override fun enqueue(conversationId: Long) {
        val req = OneTimeWorkRequestBuilder<ProcessConversationWorker>()
            .setInputData(workDataOf(ProcessConversationWorker.KEY_ID to conversationId))
            .setConstraints(Constraints.Builder().setRequiresStorageNotLow(true).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(TAG)
            .build()
        wm.enqueueUniqueWork("memory-process-$conversationId", ExistingWorkPolicy.KEEP, req)
    }

    /** Re-run after a user change (language, speakers): replaces any queued run for this conversation. */
    fun restart(conversationId: Long) {
        val req = OneTimeWorkRequestBuilder<ProcessConversationWorker>()
            .setInputData(workDataOf(ProcessConversationWorker.KEY_ID to conversationId))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).addTag(TAG).build()
        wm.enqueueUniqueWork("memory-process-$conversationId", ExistingWorkPolicy.REPLACE, req)
    }

    fun scheduleMaintenance() {
        wm.enqueueUniquePeriodicWork("memory-maintenance", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<MemoryMaintenanceWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build()).build())
    }

    fun runMaintenanceNow() {
        wm.enqueueUniqueWork("memory-maintenance-now", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<MemoryMaintenanceWorker>().build())
    }

    companion object { const val TAG = "memory" }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class MemoryWorkModule {
    @Binds abstract fun scheduler(impl: MemoryScheduler): ProcessingScheduler
}
