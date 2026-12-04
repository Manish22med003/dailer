package com.gitdailer.data.calllog.stats

import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.IoDispatcher
import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.CallType
import com.gitdailer.core.model.NumberPresentation
import com.gitdailer.data.calllog.CallLogRepository
import com.gitdailer.data.local.CallArchiveDao
import com.gitdailer.data.local.CallArchiveEntity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps a private on-device copy of the call log so statistics can cover more than the ~500 calls
 * Android retains. Copying happens only when the app is open; nothing leaves the device.
 */
@Singleton
class CallArchiveRepository @Inject constructor(
    private val callLog: CallLogRepository,
    private val dao: CallArchiveDao,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private val lock = Mutex()

    /** Copies calls newer than the archive's newest row (with a day of overlap); returns rows written. */
    suspend fun sync(): Int = withContext(io) {
        lock.withLock {
            if (!callLog.hasReadPermission()) return@withLock 0
            val newest = dao.newest()
            val from = newest?.let { it - OVERLAP_MS } ?: 0L
            val rows = callLog.since(from, if (newest == null) FIRST_SYNC_LIMIT else SYNC_LIMIT).map { it.toArchive() }
            if (rows.isNotEmpty()) dao.insertAll(rows)
            AppLog.d("call archive synced ${rows.size}")
            rows.size
        }
    }

    suspend fun since(fromMillis: Long): List<CallLogEntry> = withContext(io) { dao.since(fromMillis).map { it.toEntry() } }
    suspend fun oldest(): Long? = withContext(io) { dao.oldest() }
    suspend fun clear() = withContext(io) { lock.withLock { dao.clear() } }

    private companion object {
        const val OVERLAP_MS = 24L * 60 * 60 * 1000
        const val SYNC_LIMIT = 5000
        const val FIRST_SYNC_LIMIT = 20000
    }
}

internal fun CallLogEntry.toArchive() = CallArchiveEntity(
    date = date, number = number, type = type.name, normalizedNumber = normalizedNumber, durationSeconds = durationSeconds,
    phoneAccountComponent = phoneAccountComponent, phoneAccountId = phoneAccountId, cachedName = cachedName, presentation = presentation.name,
)

internal fun CallArchiveEntity.toEntry() = CallLogEntry(
    id = -date, number = number, normalizedNumber = normalizedNumber,
    type = runCatching { CallType.valueOf(type) }.getOrDefault(CallType.UNKNOWN),
    date = date, durationSeconds = durationSeconds,
    presentation = runCatching { NumberPresentation.valueOf(presentation) }.getOrDefault(NumberPresentation.UNKNOWN),
    phoneAccountComponent = phoneAccountComponent, phoneAccountId = phoneAccountId, cachedName = cachedName,
    cachedLookupUri = null, cachedPhotoUri = null, geocodedLocation = null, countryIso = null,
    isNew = false, isRead = true, isVideo = false, isWifi = false, isHdAudio = false, voicemailUri = null,
)
