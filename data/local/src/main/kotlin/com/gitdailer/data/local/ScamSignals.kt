package com.gitdailer.data.local

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async

/** Suspicious / spam / blocked calls this phone saw (1.3): read by the scam shield and served to Kove. */
@Singleton
class ScamSignalsRepository @Inject constructor(
    private val dao: ScamSignalDao,
    private val spam: SpamReportDao,
    private val rules: BlockRuleDao,
) {
    suspend fun record(e164: String, verdict: String, reasonCode: String, at: Long = System.currentTimeMillis()) {
        // One row per number+verdict within the suspicious window is enough.
        val recent = dao.forNumber(e164, at - KoveContract.SUSPICIOUS_WINDOW_MS)
        if (recent.none { it.verdict == verdict }) dao.insert(ScamSignalEntity(number = e164, verdict = verdict, reasonCode = reasonCode, at = at))
        dao.deleteOlder(at - KoveContract.BLOCKED_WINDOW_MS)
    }

    suspend fun forNumber(e164: String, since: Long): List<ScamSignalEntity> = dao.forNumber(e164, since)

    /** Rows for the provider (called on a binder thread). */
    suspend fun providerRows(now: Long = System.currentTimeMillis()): List<KoveContract.Row> =
        KoveContract.ourRows(dao.since(now - KoveContract.BLOCKED_WINDOW_MS), spam.all(), rules.all(), now)
}

/** The downloaded community spam list (warn-only). */
@Singleton
class SharedSpamRepository @Inject constructor(private val dao: SharedSpamDao) {
    suspend fun find(e164: String): SharedSpamEntity? = dao.find(e164)
    suspend fun apply(upserts: List<SharedSpamEntity>, removed: List<String>) {
        if (upserts.isNotEmpty()) dao.upsert(upserts)
        if (removed.isNotEmpty()) removed.chunked(500).forEach { dao.delete(it) }
    }
    suspend fun count(): Int = dao.count()
}

/**
 * Reads Kove's `recent_scam_contacts` (v2, or v1 if that's what is installed). Empty when Kove isn't installed,
 * refuses us, or anything fails: Git Dailer works fully alone. Never throws.
 */
@Singleton
class KoveReader @Inject constructor(@dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context) {
    fun installed(): Boolean = runCatching { context.packageManager.getPackageInfo(KoveContract.KOVE_PACKAGE, 0); true }.getOrDefault(false)

    /** All rows Kove serves now (scam/spam SMS 24 h, blocked 180 days, otp/bank in the last [otpMinutes]). */
    fun rows(otpMinutes: Int = KoveContract.OTP_MINUTES): List<KoveContract.Row> {
        if (!installed()) return emptyList()
        val uri = android.net.Uri.parse("content://${KoveContract.KOVE_AUTHORITY}/${KoveContract.PATH}")
            .buildUpon().appendQueryParameter("minutes", otpMinutes.coerceIn(1, 60).toString()).build()
        return runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val out = ArrayList<KoveContract.Row>()
                while (c.moveToNext() && out.size < 2000) {
                    val m = HashMap<String, Any?>()
                    for (i in 0 until c.columnCount) m[c.getColumnName(i)] = when (c.getType(i)) {
                        android.database.Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
                        android.database.Cursor.FIELD_TYPE_STRING -> c.getString(i)
                        else -> null
                    }
                    KoveContract.fromKove(m)?.let(out::add)
                }
                out
            }.orEmpty()
        }.getOrDefault(emptyList())
    }

    /** Kove's rows for one number (matched on the last 10 digits). */
    fun rowsFor(number: String, otpMinutes: Int = KoveContract.OTP_MINUTES): List<KoveContract.Row> {
        val key = number.filter(Char::isDigit).takeLast(10).takeIf { it.length >= 6 } ?: return emptyList()
        return rows(otpMinutes).filter { it.number.filter(Char::isDigit).takeLast(10) == key }
    }

    // ---- Contract v3 (version / ask / family). Never on the caller's thread, 1 s at most, any failure = no data. ----
    private val io = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    @Volatile private var knownVersion = 0

    private fun uri(path: String): android.net.Uri = android.net.Uri.parse("content://${KoveContract.KOVE_AUTHORITY}/$path")

    /** Kove's `family` URI, for a ContentObserver. */
    val familyUri: android.net.Uri get() = uri(KoveContract.PATH_FAMILY)

    /**
     * The rows of [uri] as column → value. Runs on an IO thread of its own, so a provider that hangs costs the caller
     * [KoveContract.READ_TIMEOUT_MS] at most. Throws what the provider throws (IllegalArgumentException for a path
     * it doesn't have), and IllegalStateException on a timeout.
     */
    private suspend fun maps(uri: android.net.Uri, max: Int): List<Map<String, Any?>> {
        val signal = android.os.CancellationSignal()
        val work = io.async {
            context.contentResolver.query(uri, null, null, null, null, signal)?.use { c ->
                val out = ArrayList<Map<String, Any?>>()
                while (c.moveToNext() && out.size < max) {
                    val m = HashMap<String, Any?>()
                    for (i in 0 until c.columnCount) m[c.getColumnName(i)] = when (c.getType(i)) {
                        android.database.Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
                        android.database.Cursor.FIELD_TYPE_STRING -> c.getString(i)
                        else -> null
                    }
                    out.add(m)
                }
                out
            }.orEmpty()
        }
        val rows = kotlinx.coroutines.withTimeoutOrNull(KoveContract.READ_TIMEOUT_MS) { work.await() }
        if (rows == null) {
            runCatching { signal.cancel() }
            work.cancel()
            throw IllegalStateException("Kove did not answer in time")
        }
        return rows
    }

    /** "No data" instead of any failure (a refusal, a missing path, a timeout); cancellation is passed on. */
    private suspend fun <T> orNull(block: suspend () -> T): T? = try {
        block()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /**
     * Kove's contract version: 0 when Kove isn't installed, refuses us or doesn't answer; 2 when it has no `version`
     * path (a v2 Kove: only [rows] works); otherwise what its `version` row says.
     */
    suspend fun version(): Int {
        if (knownVersion >= KoveContract.VERSION) return knownVersion
        if (!installed()) return 0
        val v = orNull {
            KoveContract.versionOrV2 {
                (maps(uri(KoveContract.PATH_VERSION), 1).firstOrNull()?.get(KoveContract.COL_VERSION) as? Number)?.toInt()
            }
        } ?: 0
        if (v >= KoveContract.VERSION) knownVersion = v
        return v
    }

    /**
     * K2 "one ask": what Kove has for [numbers] (E.164, at most 10) in the last [days]: SMS counts and times, no
     * text. Empty with a v2 Kove or on any failure.
     */
    suspend fun ask(numbers: List<String>, days: Int = KoveContract.ASK_DAYS_DEFAULT): List<KoveContract.AskRow> {
        val q = KoveContract.parseAsk(numbers.joinToString(","), days.toString())
        if (q.numbers.isEmpty() || version() < KoveContract.VERSION) return emptyList()
        val uri = uri(KoveContract.PATH_ASK).buildUpon()
            .appendQueryParameter(KoveContract.PARAM_NUMBERS, q.numbers.joinToString(","))
            .appendQueryParameter(KoveContract.PARAM_DAYS, q.days.toString()).build()
        return orNull { maps(uri, KoveContract.ASK_MAX_NUMBERS).mapNotNull(KoveContract::askFromKove) }.orEmpty()
    }

    /** K5: Kove's one `family` row, or null (v2 Kove, no row, any failure). */
    suspend fun family(): KoveContract.FamilyRow? {
        if (version() < KoveContract.VERSION) return null
        return orNull { maps(familyUri, 1).firstOrNull()?.let(KoveContract::familyFromKove) }
    }
}
