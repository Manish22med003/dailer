package com.gitdailer.data.calllog

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.CallLog.Calls
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.IoDispatcher
import com.gitdailer.core.common.hasPermission
import com.gitdailer.core.common.observe
import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.CallType
import com.gitdailer.core.model.NumberPresentation
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

interface CallLogRepository {
    /** Newest-first; re-emits on provider change; empty without permission. */
    fun recent(limit: Int = DEFAULT_LIMIT): Flow<List<CallLogEntry>>
    fun forNumber(number: String, limit: Int = 200): Flow<List<CallLogEntry>>
    suspend fun byIds(ids: List<Long>): List<CallLogEntry>
    /** Entries for the same number (by trailing digits), newest first, scanning at most [scan] rows. */
    suspend fun historyFor(number: String, scan: Int = 1000): List<CallLogEntry>
    suspend fun delete(ids: List<Long>): Int
    suspend fun deleteAll(): Int
    /** Clears NEW / IS_READ on missed calls so the system badge and our notification agree. */
    suspend fun markMissedRead()
    suspend fun lastOutgoingNumber(): String?
    /** Every entry that started at or after [fromMillis], newest first (used to fill the statistics archive). */
    suspend fun since(fromMillis: Long, limit: Int = 5000): List<CallLogEntry>
    fun hasReadPermission(): Boolean

    companion object { const val DEFAULT_LIMIT = 500 }
}

@Singleton
class ProviderCallLogRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) : CallLogRepository {
    private val resolver get() = context.contentResolver

    override fun hasReadPermission() = context.hasPermission(Manifest.permission.READ_CALL_LOG)

    override fun recent(limit: Int): Flow<List<CallLogEntry>> = resolver.observe(Calls.CONTENT_URI).map {
        query(null, null, limit)
    }.flowOn(io)

    override fun forNumber(number: String, limit: Int): Flow<List<CallLogEntry>> = resolver.observe(Calls.CONTENT_URI).map {
        val all = query(null, null, CallLogRepository.DEFAULT_LIMIT * 4)
        val key = CallLogGrouper.defaultKey(all.firstOrNull { it.number == number } ?: return@map all.filter { it.number == number }.take(limit))
        all.filter { !it.isPrivate && CallLogGrouper.defaultKey(it) == key }.take(limit)
    }.flowOn(io)

    override suspend fun byIds(ids: List<Long>): List<CallLogEntry> = withContext(io) {
        if (ids.isEmpty()) emptyList() else query(Calls._ID + " IN (" + ids.joinToString(",") + ")", null, ids.size)
    }

    override suspend fun historyFor(number: String, scan: Int): List<CallLogEntry> = withContext(io) {
        val digits = number.filter { it.isDigit() }
        if (digits.isEmpty()) return@withContext emptyList()
        val key = if (digits.length > 9) digits.takeLast(9) else digits
        query(null, null, scan).filter { !it.isPrivate && CallLogGrouper.defaultKey(it) == key }
    }

    override suspend fun since(fromMillis: Long, limit: Int): List<CallLogEntry> = withContext(io) {
        query(Calls.DATE + " >= ?", arrayOf(fromMillis.toString()), limit)
    }

    private fun query(selection: String?, args: Array<String>?, limit: Int): List<CallLogEntry> {
        if (!hasReadPermission()) return emptyList()
        val uri: Uri = Calls.CONTENT_URI.buildUpon().appendQueryParameter(Calls.LIMIT_PARAM_KEY, limit.toString()).build()
        return try {
            resolver.query(uri, PROJECTION, selection, args, Calls.DEFAULT_SORT_ORDER)?.use { c -> buildList { while (c.moveToNext()) add(c.toEntry()) } }
                .orEmpty()
        } catch (e: SecurityException) {
            AppLog.w("call log permission missing", e); emptyList()
        } catch (e: Exception) {
            AppLog.e("call log query failed", e); emptyList()
        }
    }

    override suspend fun delete(ids: List<Long>): Int = withContext(io) {
        if (ids.isEmpty()) return@withContext 0
        write { resolver.delete(Calls.CONTENT_URI, Calls._ID + " IN (" + ids.joinToString(",") + ")", null) } ?: 0
    }

    override suspend fun deleteAll(): Int = withContext(io) { write { resolver.delete(Calls.CONTENT_URI, null, null) } ?: 0 }

    override suspend fun markMissedRead() = withContext(io) {
        val values = ContentValues().apply { put(Calls.NEW, 0); put(Calls.IS_READ, 1) }
        write {
            resolver.update(Calls.CONTENT_URI, values, Calls.TYPE + "=? AND (" + Calls.NEW + "=1 OR " + Calls.IS_READ + "=0)", arrayOf(Calls.MISSED_TYPE.toString()))
        }
        Unit
    }

    override suspend fun lastOutgoingNumber(): String? = withContext(io) {
        runCatching { Calls.getLastOutgoingCall(context) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private inline fun <T> write(block: () -> T): T? = try { block() } catch (e: Exception) { AppLog.e("call log write failed", e); null }

    companion object {
        private val PROJECTION = arrayOf(
            Calls._ID, Calls.NUMBER, Calls.CACHED_NORMALIZED_NUMBER, Calls.TYPE, Calls.DATE, Calls.DURATION,
            Calls.NUMBER_PRESENTATION, Calls.PHONE_ACCOUNT_COMPONENT_NAME, Calls.PHONE_ACCOUNT_ID, Calls.CACHED_NAME,
            Calls.CACHED_LOOKUP_URI, Calls.CACHED_PHOTO_URI, Calls.GEOCODED_LOCATION, Calls.COUNTRY_ISO, Calls.NEW,
            Calls.IS_READ, Calls.FEATURES, Calls.VOICEMAIL_URI,
        )

        private fun Cursor.str(i: Int): String? = if (isNull(i)) null else getString(i)

        internal fun Cursor.toEntry(): CallLogEntry {
            val features = getInt(16)
            return CallLogEntry(
                id = getLong(0), number = str(1).orEmpty(), normalizedNumber = str(2), type = mapType(getInt(3)),
                date = getLong(4), durationSeconds = getLong(5), presentation = mapPresentation(getInt(6)),
                phoneAccountComponent = str(7), phoneAccountId = str(8), cachedName = str(9), cachedLookupUri = str(10),
                cachedPhotoUri = str(11), geocodedLocation = str(12), countryIso = str(13), isNew = getInt(14) != 0,
                isRead = !isNull(15) && getInt(15) != 0,
                isVideo = features and Calls.FEATURES_VIDEO != 0,
                isWifi = features and Calls.FEATURES_WIFI != 0,
                isHdAudio = features and Calls.FEATURES_HD_CALL != 0,
                voicemailUri = str(17),
            )
        }

        fun mapType(t: Int): CallType = when (t) {
            Calls.INCOMING_TYPE -> CallType.INCOMING
            Calls.OUTGOING_TYPE -> CallType.OUTGOING
            Calls.MISSED_TYPE -> CallType.MISSED
            Calls.VOICEMAIL_TYPE -> CallType.VOICEMAIL
            Calls.REJECTED_TYPE -> CallType.REJECTED
            Calls.BLOCKED_TYPE -> CallType.BLOCKED
            Calls.ANSWERED_EXTERNALLY_TYPE -> CallType.ANSWERED_EXTERNALLY
            else -> CallType.UNKNOWN
        }

        fun mapPresentation(p: Int): NumberPresentation = when (p) {
            Calls.PRESENTATION_ALLOWED -> NumberPresentation.ALLOWED
            Calls.PRESENTATION_RESTRICTED -> NumberPresentation.RESTRICTED
            Calls.PRESENTATION_PAYPHONE -> NumberPresentation.PAYPHONE
            else -> NumberPresentation.UNKNOWN
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class CallLogModule {
    @Binds abstract fun callLog(impl: ProviderCallLogRepository): CallLogRepository
}
