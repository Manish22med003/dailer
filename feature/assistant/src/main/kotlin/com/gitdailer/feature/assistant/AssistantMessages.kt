package com.gitdailer.feature.assistant

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class TranscriptTurn(val fromAgent: Boolean, val text: String)

/** One message the AI agent took. Fields the server leaves out are null or empty, never a crash. */
data class AssistantMessage(
    val id: String,
    val caller: String,
    val agentNumber: String?,
    val startedAt: String?,
    val durationS: Int?,
    val callerName: String?,
    val reason: String?,
    val callbackTime: String?,
    val urgent: Boolean,
    val transcript: List<TranscriptTurn>,
)

sealed interface FetchResult {
    data class Ok(val messages: List<AssistantMessage>) : FetchResult
    /** The server side isn't live yet (404/503), or the phone can't reach it. */
    data object NotSetUp : FetchResult
    data object SignInNeeded : FetchResult
}

/** The response contract of `GET /api/assistant/messages`. Unknown or missing fields are tolerated. */
object AssistantJson {
    fun parse(body: String): List<AssistantMessage> {
        val arr = runCatching { JSONObject(body).optJSONArray("messages") }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.str("id") ?: return@mapNotNull null
            val caller = o.str("caller") ?: return@mapNotNull null
            val turns = o.optJSONArray("transcript")?.let { t ->
                (0 until t.length()).mapNotNull { k ->
                    val turn = t.optJSONObject(k) ?: return@mapNotNull null
                    val text = turn.str("text") ?: return@mapNotNull null
                    TranscriptTurn(fromAgent = turn.optString("role") == "agent", text = text)
                }
            }.orEmpty()
            AssistantMessage(
                id = id, caller = caller, agentNumber = o.str("agent_number"), startedAt = o.str("started_at"),
                durationS = if (o.has("duration_s")) o.optInt("duration_s") else null,
                callerName = o.str("caller_name"), reason = o.str("reason"), callbackTime = o.str("callback_time"),
                urgent = o.optBoolean("urgent", false), transcript = turns,
            )
        }
    }

    private fun JSONObject.str(key: String): String? = if (isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() }

    /** Maps an HTTP outcome to what the screen shows. [code] null = no connection. */
    fun classify(code: Int?, body: String?): FetchResult = when (code) {
        200 -> FetchResult.Ok(parse(body.orEmpty()))
        401, 403 -> FetchResult.SignInNeeded
        else -> FetchResult.NotSetUp
    }
}

/** Fetches messages from GIANT ROCK's server. Never throws; every failure becomes a [FetchResult]. */
object AssistantClient {
    const val ENDPOINT = "https://dailer.giantrock.org/api/assistant/messages"

    fun fetch(token: String?, since: String?): FetchResult {
        if (token == null) return FetchResult.SignInNeeded
        val url = ENDPOINT + (since?.let { "?since=" + URLEncoder.encode(it, "UTF-8") } ?: "")
        return try {
            val c = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000; readTimeout = 15_000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json")
            }
            try {
                val code = c.responseCode
                val body = if (code == 200) c.inputStream.bufferedReader().use { it.readText() } else null
                AssistantJson.classify(code, body)
            } finally { c.disconnect() }
        } catch (e: Exception) {
            AssistantJson.classify(null, null)
        }
    }
}
