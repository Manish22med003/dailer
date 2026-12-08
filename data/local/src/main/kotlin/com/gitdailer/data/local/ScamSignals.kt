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
