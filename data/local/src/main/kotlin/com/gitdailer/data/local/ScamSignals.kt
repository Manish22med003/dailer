package com.gitdailer.data.local

import javax.inject.Inject
import javax.inject.Singleton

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
}
