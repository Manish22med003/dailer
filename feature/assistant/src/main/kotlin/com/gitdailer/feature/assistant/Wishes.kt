package com.gitdailer.feature.assistant

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.core.app.NotificationCompat
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.AutoWish
import com.gitdailer.core.common.AutoWishSource
import com.gitdailer.data.local.AutoWishDao
import com.gitdailer.data.local.AutoWishEntity
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private val Context.wishStore by preferencesDataStore("assistant_wishes")

/** Settings → Call assistant → Birthday & anniversary wishes. */
data class WishSettings(
    /** "Suggest": a notification 3 days before, asking whether to schedule a wish call. */
    val suggest: Boolean = true,
    val birthdays: Boolean = true,
    val anniversaries: Boolean = true,
    /** Time of day the wish call is made (minutes after midnight, inside 9 am–9 pm). */
    val minute: Int = 10 * 60,
    val hindi: Boolean = false,
    /** Null = the default wording. {name} and {owner} are filled in. */
    val birthdayText: String? = null,
    val anniversaryText: String? = null,
) {
    fun enabled(origin: ScheduledCallOrigin) = when (origin) {
        ScheduledCallOrigin.BIRTHDAY -> birthdays
        ScheduledCallOrigin.ANNIVERSARY -> anniversaries
        ScheduledCallOrigin.MANUAL -> false
    }
}

/** A birthday or anniversary coming up, from the phone's contacts. */
data class UpcomingEvent(val lookupKey: String, val name: String, val number: String?, val origin: ScheduledCallOrigin, val date: LocalDate)

/**
 * 1.4 wishes: the call assistant calls people on their birthday or anniversary and wishes them. Either the user
 * approves each one (a suggestion 3 days before, or from the list), or marks a contact "wish automatically every year".
 */
@Singleton
class WishesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: AutoWishDao,
    private val scheduled: ScheduledCallsRepository,
    private val assistant: AssistantRepository,
) : AutoWishSource {
    private object K {
        val suggest = booleanPreferencesKey("suggest")
        val birthdays = booleanPreferencesKey("birthdays")
        val anniversaries = booleanPreferencesKey("anniversaries")
        val minute = intPreferencesKey("minute")
        val hindi = booleanPreferencesKey("hindi")
        val birthdayText = stringPreferencesKey("birthday_text")
        val anniversaryText = stringPreferencesKey("anniversary_text")
        val prompted = stringSetPreferencesKey("prompted")
    }

    private val store get() = context.wishStore

    val settings: Flow<WishSettings> = store.data.map { p ->
        WishSettings(p[K.suggest] ?: true, p[K.birthdays] ?: true, p[K.anniversaries] ?: true, p[K.minute] ?: 600, p[K.hindi] ?: false,
            p[K.birthdayText], p[K.anniversaryText])
    }

    suspend fun save(s: WishSettings) = store.edit { p ->
        p[K.suggest] = s.suggest; p[K.birthdays] = s.birthdays; p[K.anniversaries] = s.anniversaries
        p[K.minute] = s.minute.coerceIn(CallHours.START * 60, CallHours.END * 60 - 15); p[K.hindi] = s.hindi
        s.birthdayText?.trim()?.takeIf { it.isNotEmpty() }?.let { p[K.birthdayText] = it } ?: p.remove(K.birthdayText)
        s.anniversaryText?.trim()?.takeIf { it.isNotEmpty() }?.let { p[K.anniversaryText] = it } ?: p.remove(K.anniversaryText)
    }

    val autoList: Flow<List<AutoWishEntity>> = dao.observeAll()

    override fun observe(lookupKey: String): Flow<AutoWish?> = dao.observe(lookupKey).map { e -> e?.let { AutoWish(it.birthday, it.anniversary) } }

    override suspend fun set(lookupKey: String, name: String, number: String, wish: AutoWish) {
        if (!wish.birthday && !wish.anniversary) dao.delete(lookupKey)
        else dao.upsert(AutoWishEntity(lookupKey, name, number, wish.birthday, wish.anniversary, System.currentTimeMillis()))
        WishPlannerWorker.runNow(context)
    }

    override fun assistantOn(): Flow<Boolean> = assistant.settings.map { it.enabled }

    fun defaultText(origin: ScheduledCallOrigin): String = context.getString(
        if (origin == ScheduledCallOrigin.ANNIVERSARY) R.string.wish_default_anniversary else R.string.wish_default_birthday)

    suspend fun message(origin: ScheduledCallOrigin, name: String): String {
        val s = settings.first()
        val template = (if (origin == ScheduledCallOrigin.ANNIVERSARY) s.anniversaryText else s.birthdayText) ?: defaultText(origin)
        return ScheduleLogic.fill(template, name, assistant.settings.first().profile.ownerName)
    }

    /** When the wish call for [date] is made: the chosen time; today after that time, a few minutes from now if still in hours. */
    suspend fun wishTime(date: LocalDate, now: Long = System.currentTimeMillis()): Long? {
        val zone = ScheduleLogic.ZONE // the 9 am to 9 pm window is India time
        val m = settings.first().minute
        val at = date.atTime(LocalTime.of(m / 60, m % 60)).atZone(zone).toInstant().toEpochMilli()
        if (at > now + 60_000) return at
        val soon = now + 5 * 60_000
        return if (date == LocalDate.now(zone) && ScheduleLogic.inHours(soon)) soon else null
    }

    /** Schedules the wish call for [e] (once). Returns when it will be made, or null if it couldn't be. */
    suspend fun scheduleWish(e: UpcomingEvent, spokenName: String? = null): Long? {
        val number = e.number ?: return null
        val key = ScheduleLogic.wishKey(e.lookupKey, e.origin, e.date)
        if (scheduled.hasOrigin(key)) return null
        val at = wishTime(e.date) ?: return null
        val name = spokenName?.trim()?.takeIf { it.isNotEmpty() } ?: e.name
        val text = message(e.origin, name)
        scheduled.schedule(listOf(CallPerson(number, name)), at, OutboundRequest.Purpose.DELIVER_MESSAGE, mapOf("message" to text), text,
            replyNeeded = false, hindi = settings.first().hindi, origin = e.origin, originKey = key)
        return at
    }

    suspend fun alreadyScheduled(e: UpcomingEvent) = scheduled.hasOrigin(ScheduleLogic.wishKey(e.lookupKey, e.origin, e.date))

    /** Birthdays and anniversaries in the next [days] days (today included), soonest first. */
    suspend fun upcoming(days: Int, today: LocalDate = LocalDate.now()): List<UpcomingEvent> = withContext(Dispatchers.IO) {
        val s = settings.first()
        val out = ArrayList<UpcomingEvent>()
        runCatching {
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data.LOOKUP_KEY, ContactsContract.Data.DISPLAY_NAME_PRIMARY, Event.START_DATE, Event.TYPE),
                "${ContactsContract.Data.MIMETYPE} = ? AND ${Event.TYPE} IN (?, ?)",
                arrayOf(Event.CONTENT_ITEM_TYPE, Event.TYPE_BIRTHDAY.toString(), Event.TYPE_ANNIVERSARY.toString()), null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val key = c.getString(0) ?: continue
                    val md = ScheduleLogic.monthDay(c.getString(2)) ?: continue
                    val origin = if (c.getInt(3) == Event.TYPE_ANNIVERSARY) ScheduledCallOrigin.ANNIVERSARY else ScheduledCallOrigin.BIRTHDAY
                    if (!s.enabled(origin)) continue
                    val date = ScheduleLogic.next(md, today)
                    if (date.toEpochDay() - today.toEpochDay() > days) continue
                    if (out.any { it.lookupKey == key && it.origin == origin }) continue
                    out += UpcomingEvent(key, c.getString(1).orEmpty(), null, origin, date)
                }
            }
        }.onFailure { AppLog.w("wish events", it) }
        out.map { it.copy(number = numberFor(it.lookupKey)) }.sortedBy { it.date }
    }

    /** The contact's number to call: default number first, then mobile, then any. */
    private fun numberFor(lookupKey: String): String? = runCatching {
        context.contentResolver.query(Phone.CONTENT_URI, arrayOf(Phone.NUMBER, Phone.IS_SUPER_PRIMARY, Phone.TYPE),
            "${Phone.LOOKUP_KEY} = ?", arrayOf(lookupKey), null)?.use { c ->
            val rows = ArrayList<Triple<String, Int, Int>>()
            while (c.moveToNext()) c.getString(0)?.let { rows += Triple(it, c.getInt(1), c.getInt(2)) }
            rows.sortedWith(compareByDescending<Triple<String, Int, Int>> { it.second }.thenBy { if (it.third == Phone.TYPE_MOBILE) 0 else 1 })
                .firstOrNull()?.first
        }
    }.getOrNull()

    /**
     * The daily look-ahead: contacts marked "every year" get their wish scheduled; for everyone else (when
     * suggestions are on) a notification asks, once, 3 days before (or as soon as the app sees it, if later).
     */
    suspend fun plan() {
        if (!assistant.settings.first().enabled) return
        val s = settings.first()
        val auto = dao.all().associateBy { it.lookupKey }
        val prompted = store.data.first()[K.prompted].orEmpty()
        val newlyPrompted = HashSet<String>()
        upcoming(ScheduleLogic.SUGGEST_DAYS).forEach { e ->
            val key = ScheduleLogic.wishKey(e.lookupKey, e.origin, e.date)
            if (scheduled.hasOrigin(key)) return@forEach
            val mark = auto[e.lookupKey]
            val isAuto = mark != null && (if (e.origin == ScheduledCallOrigin.BIRTHDAY) mark.birthday else mark.anniversary)
            if (isAuto) {
                scheduleWish(e.copy(number = e.number ?: mark?.number))
            } else if (s.suggest && key !in prompted && e.number != null && wishTime(e.date) != null) {
                WishNotifications.suggest(context, e)
                newlyPrompted += key
            }
        }
        if (newlyPrompted.isNotEmpty()) store.edit { p -> p[K.prompted] = (p[K.prompted].orEmpty() + newlyPrompted).toList().takeLast(400).toSet() }
    }
}

@dagger.Module
@InstallIn(SingletonComponent::class)
abstract class WishesModule {
    @dagger.Binds abstract fun autoWish(repo: WishesRepository): AutoWishSource
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WishesEntryPoint {
    fun wishes(): WishesRepository
}

/** Runs the wish look-ahead every 6 hours (only does anything while the call assistant is on). */
class WishPlannerWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { EntryPointAccessors.fromApplication(applicationContext, WishesEntryPoint::class.java).wishes().plan() }
            .onFailure { AppLog.w("wish planner", it) }
        return Result.success()
    }

    companion object {
        private const val NAME = "assistant-wish-planner"
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<WishPlannerWorker>(6, TimeUnit.HOURS).build())
        }
        fun runNow(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork("$NAME-now", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<WishPlannerWorker>().build())
        }
    }
}

object WishNotifications {
    internal const val ACTION_SCHEDULE = "com.gitdailer.assistant.WISH_SCHEDULE"
    internal const val ACTION_IGNORE = "com.gitdailer.assistant.WISH_IGNORE"
    internal const val X_KEY = "lookup"; internal const val X_NAME = "name"; internal const val X_NUMBER = "number"
    internal const val X_ORIGIN = "origin"; internal const val X_DATE = "date"

    fun id(e: UpcomingEvent) = 43_000 + (ScheduleLogic.wishKey(e.lookupKey, e.origin, e.date).hashCode() and 0x3FFF)

    fun suggest(context: Context, e: UpcomingEvent) {
        val nm = ScheduledCallNotifications.channel(context) ?: return
        fun action(a: String) = PendingIntent.getBroadcast(context, id(e) + if (a == ACTION_SCHEDULE) 1 else 2,
            Intent(context, WishActionReceiver::class.java).setAction(a).putExtra(X_KEY, e.lookupKey).putExtra(X_NAME, e.name)
                .putExtra(X_NUMBER, e.number).putExtra(X_ORIGIN, e.origin.name).putExtra(X_DATE, e.date.toString()),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val day = e.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
        val title = context.getString(if (e.origin == ScheduledCallOrigin.ANNIVERSARY) R.string.wish_suggest_anniversary else R.string.wish_suggest_birthday, e.name, day)
        val n = NotificationCompat.Builder(context, ScheduledCallNotifications.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_my_calendar)
            .setContentTitle(title)
            .setContentText(context.getString(R.string.wish_suggest_text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.wish_suggest_text)))
            .addAction(0, context.getString(R.string.wish_action_schedule), action(ACTION_SCHEDULE))
            .addAction(0, context.getString(R.string.wish_action_ignore), action(ACTION_IGNORE))
            .setAutoCancel(true)
            .apply { ScheduledCallNotifications.openApp(context, id(e))?.let(::setContentIntent) }
            .build()
        runCatching { nm.notify(id(e), n) }
    }

    fun scheduled(context: Context, e: UpcomingEvent, at: Long?) {
        val nm = ScheduledCallNotifications.channel(context) ?: return
        val text = if (at == null) context.getString(R.string.wish_not_scheduled)
            else context.getString(R.string.wish_scheduled_at, e.name,
                java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(at)))
        val n = NotificationCompat.Builder(context, ScheduledCallNotifications.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_my_calendar)
            .setContentTitle(text)
            .setAutoCancel(true)
            .setTimeoutAfter(10_000)
            .apply { ScheduledCallNotifications.openApp(context, id(e))?.let(::setContentIntent) }
            .build()
        runCatching { nm.notify(id(e), n) }
    }
}

/** "Schedule" / "Ignore" on a wish suggestion. */
class WishActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val e = UpcomingEvent(intent.getStringExtra(WishNotifications.X_KEY) ?: return, intent.getStringExtra(WishNotifications.X_NAME).orEmpty(),
            intent.getStringExtra(WishNotifications.X_NUMBER), ScheduledCallOrigin.of(intent.getStringExtra(WishNotifications.X_ORIGIN).orEmpty()),
            runCatching { LocalDate.parse(intent.getStringExtra(WishNotifications.X_DATE)) }.getOrNull() ?: return)
        val nm = context.getSystemService(android.app.NotificationManager::class.java)
        if (intent.action != WishNotifications.ACTION_SCHEDULE) { nm?.cancel(WishNotifications.id(e)); return }
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val at = runCatching { EntryPointAccessors.fromApplication(app, WishesEntryPoint::class.java).wishes().scheduleWish(e) }.getOrNull()
                WishNotifications.scheduled(app, e, at)
            } finally { pending.finish() }
        }
    }
}
