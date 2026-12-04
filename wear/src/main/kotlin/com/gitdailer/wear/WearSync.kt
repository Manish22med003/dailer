package com.gitdailer.wear

import android.content.Context
import android.net.Uri
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.DataItemBuffer
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.tasks.await

/** Watch side of the Data Layer contract (must match the phone's `WearBridge`). */
object WearSync {
    const val PATH_PEOPLE = "/gitdailer/people"
    const val PATH_CALL = "/gitdailer/call"
    const val CAPABILITY_PHONE = "gitdailer_phone"
    const val MISSED = 3
    const val OUTGOING = 2

    data class Person(val name: String, val number: String, val type: Int = 0, val time: Long = 0)
    data class People(val favourites: List<Person> = emptyList(), val recents: List<Person> = emptyList())

    fun uri(): Uri = Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(PATH_PEOPLE).build()

    fun read(items: DataItemBuffer): People = try {
        items.firstOrNull { it.uri.path == PATH_PEOPLE }?.let { fromMap(DataMapItem.fromDataItem(it).dataMap) } ?: People()
    } finally { items.release() }

    fun fromMap(m: DataMap): People {
        val fn = m.getStringArrayList("favNames").orEmpty()
        val fp = m.getStringArrayList("favNumbers").orEmpty()
        val rn = m.getStringArrayList("recNames").orEmpty()
        val rp = m.getStringArrayList("recNumbers").orEmpty()
        val rt = m.getIntegerArrayList("recTypes").orEmpty()
        val rw = m.getLongArray("recTimes") ?: LongArray(0)
        return People(
            favourites = fn.indices.filter { it < fp.size }.map { Person(fn[it], fp[it]) },
            recents = rn.indices.filter { it < rp.size }.map { Person(rn[it], rp[it], rt.getOrElse(it) { 0 }, rw.getOrElse(it) { 0L }) },
        )
    }

    /** Sends the number to the phone running Git Dailer, which places the call. False if no phone is reachable. */
    suspend fun askPhoneToCall(context: Context, number: String): Boolean {
        val nodes = Wearable.getCapabilityClient(context).getCapability(CAPABILITY_PHONE, CapabilityClient.FILTER_REACHABLE).await().nodes
        val node = nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull() ?: return false
        Wearable.getMessageClient(context).sendMessage(node.id, PATH_CALL, number.toByteArray(Charsets.UTF_8)).await()
        return true
    }
}
