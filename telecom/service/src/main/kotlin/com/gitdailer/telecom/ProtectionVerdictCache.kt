package com.gitdailer.telecom

import com.gitdailer.domain.protection.Verdict
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Hands the screening verdict to the in-call layer (the screening service runs first). */
@Singleton
class ProtectionVerdictCache @Inject constructor() {
    private data class Entry(val verdict: Verdict, val at: Long)
    private val map = ConcurrentHashMap<String, Entry>()

    fun put(number: String, verdict: Verdict) {
        prune()
        map[key(number)] = Entry(verdict, System.currentTimeMillis())
    }

    fun get(number: String): Verdict? = map[key(number)]?.takeIf { System.currentTimeMillis() - it.at < TTL }?.verdict

    private fun prune() {
        val now = System.currentTimeMillis()
        map.entries.removeIf { now - it.value.at > TTL }
    }

    private fun key(n: String): String = n.filter { it.isDigit() }.takeLast(9).ifEmpty { "hidden" }

    private companion object { const val TTL = 3 * 60_000L }
}
