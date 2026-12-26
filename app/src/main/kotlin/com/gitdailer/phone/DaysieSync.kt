package com.gitdailer.phone

import android.content.Context
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.ApplicationScope
import com.gitdailer.core.common.di.IoDispatcher
import com.gitdailer.core.common.observe
import com.gitdailer.data.local.DaysieReader
import com.gitdailer.feature.assistant.AssistantRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Daysie link v1: when Daysie (the GIANT ROCK calendar) says today's status changed, the assistant's automatic
 * status is checked again straight away instead of at the next 30-minute sync. Watches only while the call
 * assistant and "Follow my calendar" are both on and a genuine Daysie is installed. The change notice carries no
 * data; the check itself is [AssistantRepository.applyCalendar], the same one the sync runs. Nothing read from
 * Daysie is stored, logged or sent; nothing is written into Daysie.
 */
@Singleton
class DaysieSync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val assistant: AssistantRepository,
    private val daysie: DaysieReader,
    @ApplicationScope private val scope: CoroutineScope,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    fun start() {
        scope.launch {
            assistant.settings.map { it.enabled && it.followCalendar }.distinctUntilChanged().collectLatest { follow ->
                if (!follow || !withContext(io) { daysie.trusted() }) return@collectLatest
                // The first emission is "now": dropped, so the app start does nothing it did not do before.
                context.contentResolver.observe(daysie.statusUri, notifyForDescendants = false).drop(1).collect {
                    // Daysie may save several days in a row; the flow keeps only the newest notice while we wait and
                    // a check that has started is never cut short.
                    delay(SETTLE_MS)
                    try {
                        assistant.applyCalendar()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLog.w("daysie status", e)
                    }
                }
            }
        }
    }

    private companion object {
        const val SETTLE_MS = 2_000L
    }
}
