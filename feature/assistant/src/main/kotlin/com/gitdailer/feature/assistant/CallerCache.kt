package com.gitdailer.feature.assistant

import com.gitdailer.core.common.CallerContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * The assistant's last call per caller, kept on the phone (app storage, not backed up) so the calling
 * screen can show it without the network. Pure, so it is tested.
 */
object CallerCache {
    private const val MAX = 150

    fun digits(n: String) = n.filter(Char::isDigit).takeLast(10)

    fun parseAt(s: String?): Long? = s?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull()
        ?: runCatching { java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull()
        ?: runCatching { java.time.LocalDateTime.parse(it.replace(' ', 'T')).atZone(java.time.ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull() }

    fun contextOf(m: AssistantMessage): CallerContext = CallerContext(
        note = (m.summary ?: m.reason)?.trim()?.takeIf { it.isNotEmpty() }?.let { if (it.length > 110) it.take(107).trimEnd() + "…" else it },
        category = m.category?.takeIf { it.isNotBlank() },
        at = parseAt(m.startedAt),
        callerText = m.transcript.filter { !it.fromAgent }.joinToString(" ") { it.text }.take(2000),
        callbackTime = m.callbackTime?.takeIf { it.isNotBlank() },
    )

    /** Newest inbound call from [number] (server lists newest first; outbound calls the owner asked for are skipped). */
    fun find(messages: List<AssistantMessage>, number: String): CallerContext? {
        val d = digits(number).takeIf { it.length >= 6 } ?: return null
        return messages.filter { !it.outbound && digits(it.caller) == d }.maxByOrNull { parseAt(it.startedAt) ?: 0L }?.let(::contextOf)
    }

    fun encode(messages: List<AssistantMessage>): String = JSONArray().apply {
        messages.filter { !it.outbound }.take(MAX).forEach { m ->
            val c = contextOf(m)
            put(JSONObject().put("n", digits(m.caller)).put("at", c.at ?: 0L).put("note", c.note.orEmpty())
                .put("cat", c.category.orEmpty()).put("text", c.callerText).put("cb", c.callbackTime.orEmpty()))
        }
    }.toString()

    fun decodeFind(json: String, number: String): CallerContext? = runCatching {
        val d = digits(number).takeIf { it.length >= 6 } ?: return null
        val a = JSONArray(json)
        (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optString("n") == d }.maxByOrNull { it.optLong("at") }?.let { o ->
            CallerContext(o.optString("note").ifBlank { null }, o.optString("cat").ifBlank { null }, o.optLong("at").takeIf { it > 0 },
                o.optString("text"), o.optString("cb").ifBlank { null })
        }
    }.getOrNull()
}
