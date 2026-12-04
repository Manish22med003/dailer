package com.gitdailer.phone

import android.content.Context
import android.content.Intent
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.ApplicationScope
import com.gitdailer.core.model.CallType
import com.gitdailer.data.calllog.CallLogRepository
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.local.FavoriteOrderRepository
import com.gitdailer.telecom.CallActionReceiver
import com.gitdailer.telecom.CallNotifications
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phone side of the Wear OS companion. Sends favourites and the last 10 calls to a paired watch
 * through Google Play services' Wearable Data Layer (Bluetooth / local link, no internet), and only
 * when a watch running Git Dailer is connected. Must match `WearSync` in the wear module.
 */
@Singleton
class WearBridge @Inject constructor(
    @ApplicationContext private val context: Context,
    private val contacts: ContactsRepository,
    private val order: FavoriteOrderRepository,
    private val callLog: CallLogRepository,
    @ApplicationScope private val scope: CoroutineScope,
) {
    fun push() {
        scope.launch {
            runCatching {
                val nodes = Wearable.getNodeClient(context).connectedNodes.await()
                if (nodes.isEmpty()) return@launch
                val favs = runCatching {
                    val all = contacts.contacts.first().filter { it.starred && it.phones.isNotEmpty() }
                    val pos = order.order.first().withIndex().associate { it.value to it.index }
                    all.sortedWith(compareBy({ pos[it.lookupKey] ?: Int.MAX_VALUE }, { it.sortKey.lowercase() })).take(12)
                }.getOrDefault(emptyList())
                val recents = if (callLog.hasReadPermission()) runCatching { callLog.recent(30).first() }.getOrDefault(emptyList())
                    .filter { !it.isPrivate && it.number.isNotBlank() }.distinctBy { it.number.filter(Char::isDigit).takeLast(9) }.take(10)
                else emptyList()
                val names = HashMap<String, String>()
                runCatching { contacts.contacts.first() }.getOrDefault(emptyList()).forEach { c ->
                    c.phones.forEach { p -> names.putIfAbsent(p.number.filter(Char::isDigit).takeLast(9), c.displayName) }
                }
                val req = PutDataMapRequest.create(PATH_PEOPLE).apply {
                    dataMap.putStringArrayList("favNames", ArrayList(favs.map { it.displayName }))
                    dataMap.putStringArrayList("favNumbers", ArrayList(favs.map { (it.phones.firstOrNull { p -> p.isPrimary } ?: it.phones.first()).number }))
                    dataMap.putStringArrayList("recNames", ArrayList(recents.map { names[it.number.filter(Char::isDigit).takeLast(9)] ?: it.cachedName ?: it.number }))
                    dataMap.putStringArrayList("recNumbers", ArrayList(recents.map { it.number }))
                    dataMap.putIntegerArrayList("recTypes", ArrayList(recents.map {
                        when (it.type) { CallType.MISSED, CallType.REJECTED -> 3; CallType.OUTGOING -> 2; else -> 1 }
                    }))
                    dataMap.putLongArray("recTimes", recents.map { it.date }.toLongArray())
                }.asPutDataRequest().setUrgent()
                Wearable.getDataClient(context).putDataItem(req).await()
            }.onFailure { AppLog.w("wear sync skipped", it) }
        }
    }

    companion object {
        const val PATH_PEOPLE = "/gitdailer/people"
        const val PATH_CALL = "/gitdailer/call"
    }
}

/** Receives "call this number" from the watch app and places the call through the normal call path. */
class WearCallService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != WearBridge.PATH_CALL) return
        val number = String(event.data, Charsets.UTF_8).filter { it.isDigit() || it in "+*#,;" }.take(32)
        if (number.isEmpty()) return
        sendBroadcast(
            Intent(this, CallActionReceiver::class.java).setAction(CallNotifications.ACTION_CALL_BACK)
                .putExtra(CallNotifications.EXTRA_NUMBER, number),
        )
    }
}
