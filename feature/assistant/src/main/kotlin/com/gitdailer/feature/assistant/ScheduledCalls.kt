package com.gitdailer.feature.assistant

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.gitdailer.core.common.AppLog
import com.gitdailer.data.local.AssistantJobDao
import com.gitdailer.data.local.AssistantJobEntity
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** One scheduled assistant call, as the screens see it. */
data class ScheduledCall(
    val id: Long,
    val batchId: String,
    val number: String,
    /** The name the assistant says for the person (the user can change it from the saved name). */
    val name: String?,
    val purpose: OutboundRequest.Purpose,
    val message: String,
    val details: Map<String, String>,
    val replyNeeded: Boolean,
    val hindi: Boolean,
    val dueAt: Long,
    val status: ScheduledCallStatus,
    val failure: CallResult?,
    val attempts: Int,
    val placedAt: Long?,
    val noteId: String?,
    val reply: String?,
    val summary: String?,
    val reached: Boolean?,
    val origin: ScheduledCallOrigin,
    /** Scheduled on dailer.giantrock.org/app: the server makes the call; [webId] is its id there. */
    val webId: String? = null,
)

/** Someone to call, with the name the assistant should say and (optionally) their own message. */
data class CallPerson(val number: String, val name: String?, val ownMessage: String? = null)

internal fun purposeOf(wire: String) = OutboundRequest.Purpose.entries.firstOrNull { it.wire == wire } ?: OutboundRequest.Purpose.DELIVER_MESSAGE

private fun AssistantJobEntity.toModel() = ScheduledCall(
    id, batchId, number, name, purposeOf(purpose), message,
    runCatching { JSONObject(detailsJson).let { o -> o.keys().asSequence().associateWith { k -> o.optString(k) } } }.getOrDefault(emptyMap()),
    replyNeeded, hindi, dueAt, ScheduledCallStatus.of(status), failure?.let { f -> CallResult.entries.firstOrNull { it.name == f } }, attempts,
    placedAt, noteId, reply, summary, reached, ScheduledCallOrigin.of(origin),
)

/**
 * 1.4 "Schedule a call": calls the call assistant makes later, by itself, kept on the phone. At the due time an
 * alarm wakes the app and [ScheduledCallWorker] asks the server to place the call (the same request as "Ask my
 * assistant to call"). When the assistant's note for that call comes back, its reply is filed here.
 */
@Singleton
class ScheduledCallsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: AssistantJobDao,
) {
    val all: Flow<List<ScheduledCall>> = dao.observeAll().map { l -> l.map { it.toModel() } }

    suspend fun get(id: Long): ScheduledCall? = dao.get(id)?.toModel()

    /** Saves one call per person, [ScheduleLogic.GAP_MS] apart from [start]. Returns the new ids. */
    suspend fun schedule(
        people: List<CallPerson>, start: Long, purpose: OutboundRequest.Purpose, details: Map<String, String>, message: String,
        replyNeeded: Boolean, hindi: Boolean, origin: ScheduledCallOrigin = ScheduledCallOrigin.MANUAL, originKey: String? = null,
    ): List<Long> {
        if (people.isEmpty()) return emptyList()
        val batch = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val times = ScheduleLogic.stagger(start, people.size)
        val rows = people.mapIndexed { i, p ->
            val own = p.ownMessage?.trim()?.takeIf { it.isNotEmpty() }
            AssistantJobEntity(
                batchId = batch, number = p.number, name = p.name?.trim()?.takeIf { it.isNotEmpty() },
                purpose = purpose.wire, message = (own ?: message).take(500),
                detailsJson = JSONObject((if (own != null) details + ("message" to own) else details) as Map<*, *>).toString(),
                replyNeeded = replyNeeded, hindi = hindi, dueAt = times[i], status = ScheduledCallStatus.SCHEDULED.name, failure = null,
                attempts = 0, placedAt = null, noteId = null, reply = null, summary = null, reached = null,
                origin = origin.name, originKey = originKey, createdAt = now, updatedAt = now,
            )
        }
        return dao.insertAll(rows).also { arm() }
    }

    /** Edit or reschedule: the call goes back to "scheduled" with the new details. */
    suspend fun update(id: Long, name: String?, purpose: OutboundRequest.Purpose, details: Map<String, String>, message: String,
                       replyNeeded: Boolean, hindi: Boolean, dueAt: Long) {
        val e = dao.get(id) ?: return
        dao.upsert(e.copy(name = name?.trim()?.takeIf { it.isNotEmpty() }, purpose = purpose.wire, detailsJson = JSONObject(details as Map<*, *>).toString(),
            message = message.take(500), replyNeeded = replyNeeded, hindi = hindi, dueAt = dueAt, status = ScheduledCallStatus.SCHEDULED.name,
            failure = null, attempts = 0, placedAt = null, noteId = null, reply = null, summary = null, reached = null,
            updatedAt = System.currentTimeMillis()))
        arm()
    }

    suspend fun reschedule(id: Long, dueAt: Long) {
        val e = dao.get(id) ?: return
        dao.upsert(e.copy(dueAt = dueAt, status = ScheduledCallStatus.SCHEDULED.name, failure = null, attempts = 0, placedAt = null,
            noteId = null, reply = null, summary = null, reached = null, updatedAt = System.currentTimeMillis()))
        arm()
    }

    suspend fun cancel(id: Long) {
        val e = dao.get(id) ?: return
        if (ScheduledCallStatus.of(e.status).upcoming) dao.upsert(e.copy(status = ScheduledCallStatus.CANCELLED.name, updatedAt = System.currentTimeMillis()))
        arm()
    }

    suspend fun delete(id: Long) { dao.delete(id); arm() }

    /** Wishes: true if one was already scheduled (or done) for this person, kind and date. */
    suspend fun hasOrigin(key: String): Boolean = dao.byOriginKey(key) != null

    /** Re-arms the alarm for the next scheduled call. Safe to call often. */
    suspend fun arm(minAt: Long = 0) {
        // A call left on "calling" (the app died during the request) gets a wake-up too, so [runDue] can try it again.
        val calling = dao.withStatus(ScheduledCallStatus.CALLING.name).map { it.updatedAt }
        ScheduledCallsScheduler.arm(context, ScheduleLogic.nextWake(dao.nextDue(), calling, minAt))
    }

    /**
     * Places the call that is due now (one per run; the next is armed at least [ScheduleLogic.GAP_MS] later).
     * Returns the call it placed or gave up on, for a notification.
     */
    internal suspend fun runDue(assistant: AssistantRepository, now: Long = System.currentTimeMillis()): Pair<ScheduledCall, ScheduleLogic.Outcome>? = lock.withLock {
        // A run that died half-way (app killed while "calling") is tried again.
        dao.withStatus(ScheduledCallStatus.CALLING.name).filter { it.updatedAt < now - ScheduleLogic.STALE_CALLING_MS }
            .forEach { dao.upsert(it.copy(status = ScheduledCallStatus.SCHEDULED.name, updatedAt = now)) }
        val job = dao.due(now + 30_000).firstOrNull() ?: run { arm(); return@withLock null }
        dao.upsert(job.copy(status = ScheduledCallStatus.CALLING.name, updatedAt = now))
        // If the app is killed during the request, this wake-up brings the call back instead of leaving it on "calling".
        arm()
        val model = job.toModel()
        val result = if (!ScheduleLogic.inHours(now)) CallResult.OUTSIDE_HOURS
            else runCatching { assistant.askToCall(OutboundRequest(job.number, job.name, model.purpose, job.message, job.replyNeeded, job.hindi, model.details)) }
                .getOrElse { AppLog.w("scheduled call", it); CallResult.TRY_AGAIN }
        val outcome = ScheduleLogic.outcome(result, job.attempts, now)
        val after = System.currentTimeMillis()
        dao.upsert(when (outcome) {
            ScheduleLogic.Outcome.Placed -> job.copy(status = ScheduledCallStatus.PLACED.name, placedAt = after, attempts = job.attempts + 1, failure = null, updatedAt = after)
            // Waiting for 9:00 is not one of the three tries.
            is ScheduleLogic.Outcome.Retry -> job.copy(status = ScheduledCallStatus.SCHEDULED.name, dueAt = outcome.at,
                attempts = job.attempts + if (result == CallResult.OUTSIDE_HOURS) 0 else 1, failure = result.name, updatedAt = after)
            is ScheduleLogic.Outcome.Failed -> job.copy(status = ScheduledCallStatus.FAILED.name, attempts = job.attempts + 1, failure = outcome.reason.name, updatedAt = after)
        })
        arm(minAt = if (outcome == ScheduleLogic.Outcome.Placed) after + ScheduleLogic.GAP_MS else 0)
        model to outcome
    }

    /** One run at a time: the alarm and the WorkManager wake-up can arrive together; a call is never placed twice. */
    private val lock = kotlinx.coroutines.sync.Mutex()

    /** Files the assistant's notes (from refresh) under the placed calls they answer. */
    suspend fun matchNotes(messages: List<AssistantMessage>) {
        val placed = dao.withStatus(ScheduledCallStatus.PLACED.name)
        if (placed.isEmpty()) return
        val notes = messages.filter { it.outbound }.mapNotNull { m -> ScheduleLogic.parseTime(m.startedAt)?.let { ScheduleLogic.NoteRef(m.id, m.caller, it) } }
        val matches = ScheduleLogic.match(placed.mapNotNull { j -> j.placedAt?.let { ScheduleLogic.PlacedCall(j.id, j.number, it) } }, notes, dao.usedNoteIds().toSet())
        val byId = messages.associateBy { it.id }
        matches.forEach { (jobId, noteId) ->
            val j = placed.first { it.id == jobId }
            val m = byId[noteId] ?: return@forEach
            val status = if (m.reached == false) ScheduledCallStatus.NO_ANSWER else ScheduledCallStatus.DONE
            dao.upsert(j.copy(status = status.name, noteId = noteId, reply = m.reply, summary = m.summary ?: m.reason, reached = m.reached,
                updatedAt = System.currentTimeMillis()))
        }
        // Finished calls are kept 60 days.
        dao.deleteFinishedBefore(System.currentTimeMillis() - 60L * 86_400_000)
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ScheduledCallsEntryPoint {
    fun scheduledCalls(): ScheduledCallsRepository
    fun assistantRepository(): AssistantRepository
}

/** Wakes the app for the next scheduled call: an idle-allowed alarm, plus a WorkManager job that survives reboots. */
object ScheduledCallsScheduler {
    private const val WORK = "assistant-scheduled-call"
    private const val WORK_NOW = "assistant-scheduled-call-now"
    private const val CHECK = "assistant-scheduled-result"

    fun arm(context: Context, at: Long?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(context, 41_001, Intent(context, ScheduledCallReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val wm = WorkManager.getInstance(context)
        if (at == null) {
            runCatching { alarms?.cancel(pi) }
            wm.cancelUniqueWork(WORK)
            return
        }
        runCatching { alarms?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }.onFailure { AppLog.w("scheduled call alarm", it) }
        val delay = (at - System.currentTimeMillis()).coerceAtLeast(0)
        wm.enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ScheduledWakeWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).build())
    }

    fun runNow(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NOW, ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<ScheduledCallWorker>().build())
    }

    /** After a call is placed: fetch the assistant's note a few minutes later (in case the push doesn't arrive). */
    fun checkResultsLater(context: Context) {
        val wm = WorkManager.getInstance(context)
        listOf(6L, 20L, 60L).forEach { min ->
            wm.enqueueUniqueWork("$CHECK-$min", ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<ScheduledResultWorker>().setInitialDelay(min, TimeUnit.MINUTES).build())
        }
    }
}

class ScheduledCallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) = ScheduledCallsScheduler.runNow(context.applicationContext)
}

/** The delayed wake-up (survives reboots): starts a run. Kept apart so a run re-arming the next wake-up never cancels itself. */
class ScheduledWakeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result { ScheduledCallsScheduler.runNow(applicationContext); return Result.success() }
}

/** Places the scheduled call that is due, then arms the next one. No network constraint (the app has no network-state permission). */
class ScheduledCallWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ep = EntryPointAccessors.fromApplication(applicationContext, ScheduledCallsEntryPoint::class.java)
        val done = runCatching { ep.scheduledCalls().runDue(ep.assistantRepository()) }.onFailure { AppLog.w("scheduled call run", it) }.getOrNull()
        if (done != null) {
            val (call, outcome) = done
            when (outcome) {
                ScheduleLogic.Outcome.Placed -> ScheduledCallsScheduler.checkResultsLater(applicationContext)
                is ScheduleLogic.Outcome.Failed -> ScheduledCallNotifications.failed(applicationContext, call, outcome.reason)
                is ScheduleLogic.Outcome.Retry -> Unit
            }
        }
        return Result.success()
    }
}

/** Fetches the assistant's notes so a placed call gets its reply (the notes' own notifications show as usual). */
class ScheduledResultWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ep = EntryPointAccessors.fromApplication(applicationContext, ScheduledCallsEntryPoint::class.java)
        runCatching { ep.assistantRepository().refresh() }
        return Result.success()
    }
}

object ScheduledCallNotifications {
    private const val CHANNEL = "assistant_scheduled"
    const val EXTRA_OPEN_SCHEDULED = "com.gitdailer.assistant.OPEN_SCHEDULED"

    internal fun channel(context: Context): NotificationManager? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return null
        val nm = context.getSystemService(NotificationManager::class.java) ?: return null
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.sched_channel), NotificationManager.IMPORTANCE_DEFAULT))
        }
        return nm
    }

    internal fun openApp(context: Context, request: Int): PendingIntent? = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
        PendingIntent.getActivity(context, request, it.putExtra(EXTRA_OPEN_SCHEDULED, true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    internal const val CHANNEL_ID = CHANNEL

    fun failed(context: Context, call: ScheduledCall, reason: CallResult) {
        val nm = channel(context) ?: return
        val who = call.name ?: call.number
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(context.getString(R.string.sched_failed_title, who))
            .setContentText(context.getString(failureText(reason)))
            .setAutoCancel(true)
            .apply { openApp(context, call.id.toInt())?.let(::setContentIntent) }
            .build()
        runCatching { nm.notify(42_000 + (call.id % 10_000).toInt(), n) }
    }

    fun failureText(r: CallResult): Int = when (r) {
        CallResult.OUTSIDE_HOURS -> R.string.ask_outside_hours
        CallResult.NOT_SET_UP -> R.string.assistant_call_not_set_up
        CallResult.SIGN_IN_NEEDED -> R.string.ask_sign_in
        CallResult.SPAM_NUMBER -> R.string.ask_spam_number
        CallResult.INVALID_NUMBER -> R.string.ask_invalid_number
        CallResult.NOT_ACTIVE -> R.string.ask_not_active
        CallResult.NO_MINUTES -> R.string.ask_no_minutes
        CallResult.TRY_AGAIN -> R.string.ask_try_again
        CallResult.NO_INTERNET -> R.string.ask_no_internet
        CallResult.NO_NUMBER -> R.string.ask_no_number
        CallResult.STARTED -> R.string.sched_status_placed
    }
}
