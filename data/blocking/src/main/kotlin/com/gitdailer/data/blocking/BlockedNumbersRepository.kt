package com.gitdailer.data.blocking

import android.content.ContentValues
import android.content.Context
import android.provider.BlockedNumberContract
import android.provider.BlockedNumberContract.BlockedNumbers
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.IoDispatcher
import com.gitdailer.core.common.observe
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

data class BlockedNumber(val id: Long, val number: String, val e164: String?)

/**
 * Wrapper around the system block list (shared with SMS and the platform). Only the default
 * dialer / SMS app may read or write it; every call degrades safely when we are not.
 */
interface BlockedNumbersRepository {
    val blocked: Flow<List<BlockedNumber>>
    fun canBlock(): Boolean
    suspend fun isBlocked(number: String): Boolean
    fun isBlockedBlocking(number: String): Boolean
    suspend fun block(number: String): Boolean
    suspend fun unblock(number: String): Boolean
}

@Singleton
class SystemBlockedNumbersRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) : BlockedNumbersRepository {
    private val resolver get() = context.contentResolver

    override fun canBlock(): Boolean = runCatching { BlockedNumberContract.canCurrentUserBlockNumbers(context) }.getOrDefault(false)

    override val blocked: Flow<List<BlockedNumber>> = resolver.observe(BlockedNumbers.CONTENT_URI).map {
        if (!canBlock()) return@map emptyList()
        try {
            resolver.query(
                BlockedNumbers.CONTENT_URI,
                arrayOf(BlockedNumbers.COLUMN_ID, BlockedNumbers.COLUMN_ORIGINAL_NUMBER, BlockedNumbers.COLUMN_E164_NUMBER),
                null, null, null,
            )?.use { c -> buildList { while (c.moveToNext()) add(BlockedNumber(c.getLong(0), c.getString(1).orEmpty(), c.getString(2))) } }
                .orEmpty()
        } catch (e: Exception) {
            AppLog.w("block list unavailable", e); emptyList()
        }
    }.flowOn(io)

    override suspend fun isBlocked(number: String): Boolean = withContext(io) { isBlockedBlocking(number) }

    override fun isBlockedBlocking(number: String): Boolean =
        number.isNotBlank() && runCatching { BlockedNumberContract.isBlocked(context, number) }.getOrDefault(false)

    override suspend fun block(number: String): Boolean = withContext(io) {
        if (number.isBlank() || !canBlock()) return@withContext false
        if (isBlockedBlocking(number)) return@withContext true
        val values = ContentValues().apply { put(BlockedNumbers.COLUMN_ORIGINAL_NUMBER, number) }
        runCatching { resolver.insert(BlockedNumbers.CONTENT_URI, values) != null }
            .onFailure { AppLog.e("block failed", it) }.getOrDefault(false)
    }

    override suspend fun unblock(number: String): Boolean = withContext(io) {
        if (number.isBlank() || !canBlock()) return@withContext false
        runCatching { BlockedNumberContract.unblock(context, number) > 0 }
            .onFailure { AppLog.e("unblock failed", it) }.getOrDefault(false)
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BlockingModule {
    @Binds abstract fun blocked(impl: SystemBlockedNumbersRepository): BlockedNumbersRepository
}
