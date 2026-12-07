package com.gitdailer.feature.assistant

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class TranscriptTurn(val fromAgent: Boolean, val text: String)

/** One note the AI agent left (a call it took or made). Fields the server leaves out are null or empty, never a crash. */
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
    val outbound: Boolean = false,
    val kind: String? = null,
    val category: String? = null,
    val summary: String? = null,
    val reply: String? = null,
    val reached: Boolean? = null,
    val callbackNumber: String? = null,
    val needs: String? = null,
    val followUpAction: String? = null,
)

sealed interface FetchResult {
    data class Ok(val messages: List<AssistantMessage>) : FetchResult
    /** The server side isn't live yet (404/503), or the phone can't reach it. */
    data object NotSetUp : FetchResult
    data object SignInNeeded : FetchResult
}

/** `GET /api/assistant/config`. Null fields = the server didn't say. */
data class AssistantConfig(
    val number: String?,
    val status: String?,
    val minutesLeft: Int?,
    val renewsAt: String?,
    val salesOpen: Boolean,
    val minutesUnlimited: Boolean = false,
    val minutesIncluded: Int? = null,
    val minutesBonus: Int? = null,
    val minutesTotal: Int? = null,
    val minutesUsed: Int? = null,
)

/** The dashboard minutes card: what to show for the server's minute fields. */
sealed interface MinutesView {
    data object Unlimited : MinutesView
    /** "37 used of 130 · 93 left", "100 this month + 30 bought". */
    data class Detailed(val used: Int, val total: Int, val left: Int, val included: Int?, val bonus: Int?) : MinutesView {
        val progress: Float get() = if (total <= 0) 1f else (used.toFloat() / total).coerceIn(0f, 1f)
    }
    /** Older server: only "Minutes left: N". */
    data class LeftOnly(val left: Int) : MinutesView

    companion object {
        const val LOW = 10
        fun of(c: AssistantConfig?): MinutesView? {
            c ?: return null
            if (c.minutesUnlimited) return Unlimited
            val total = c.minutesTotal
            val used = c.minutesUsed
            if (total != null && used != null) {
                val left = c.minutesLeft ?: (total - used)
                return Detailed(used.coerceAtLeast(0), total.coerceAtLeast(0), left.coerceAtLeast(0), c.minutesIncluded, c.minutesBonus)
            }
            return c.minutesLeft?.let { LeftOnly(it.coerceAtLeast(0)) }
        }
        fun left(v: MinutesView): Int? = when (v) { Unlimited -> null; is Detailed -> v.left; is LeftOnly -> v.left }
    }
}

/** What the account status means for the screen. */
enum class StatusBanner { PAYMENT_FAILED, OUT_OF_MINUTES, RELEASED }

object AssistantStatus {
    fun banner(status: String?): StatusBanner? = when (status) {
        "paused_unpaid" -> StatusBanner.PAYMENT_FAILED
        "paused_no_minutes" -> StatusBanner.OUT_OF_MINUTES
        "released" -> StatusBanner.RELEASED
        else -> null
    }

    /** Plans are shown only once the server says sales are open (so nothing is sold that can't be delivered). */
    fun plansVisible(config: AssistantConfig?): Boolean = config?.salesOpen == true
}

enum class CallResult { STARTED, NOT_SET_UP, SIGN_IN_NEEDED }

/** The response contracts of `/api/assistant/...`. Unknown or missing fields are tolerated. */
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
                durationS = if (o.has("duration_s") && !o.isNull("duration_s")) o.optInt("duration_s") else null,
                callerName = o.str("caller_name"), reason = o.str("reason"), callbackTime = o.str("callback_time"),
                urgent = o.optBoolean("urgent", false), transcript = turns,
                outbound = o.str("direction") == "outbound", kind = o.str("kind"), category = o.str("category"),
                summary = o.str("summary"), reply = o.str("reply"),
                reached = if (o.has("reached") && !o.isNull("reached")) o.optBoolean("reached") else null,
                callbackNumber = o.str("callback_number"), needs = o.str("needs"), followUpAction = o.str("follow_up_action"),
            )
        }
    }

    fun config(body: String?): AssistantConfig? = runCatching {
        val o = JSONObject(body ?: return null)
        AssistantConfig(
            number = o.str("number")?.let { AssistantCodes.normalise(it) },
            status = o.str("status"),
            minutesLeft = if (o.has("minutes_left") && !o.isNull("minutes_left")) o.optInt("minutes_left") else null,
            renewsAt = o.str("renews_at"),
            salesOpen = o.optBoolean("sales_open", false),
            minutesUnlimited = o.optBoolean("minutes_unlimited", false),
            minutesIncluded = o.int("minutes_included"),
            minutesBonus = o.int("minutes_bonus"),
            minutesTotal = o.int("minutes_total"),
            minutesUsed = o.int("minutes_used"),
        )
    }.getOrNull()

    /** `GET /api/assistant/numbers` → `{"numbers":["+91…", …]}`. Only valid international numbers are kept. */
    fun numbers(body: String?): List<String> = runCatching {
        val arr = JSONObject(body ?: return emptyList()).optJSONArray("numbers") ?: return emptyList()
        (0 until arr.length()).mapNotNull { AssistantCodes.normalise(arr.optString(it)) }.distinct()
    }.getOrDefault(emptyList())

    private fun JSONObject.str(key: String): String? = if (!has(key) || isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() }

    /** Maps an HTTP outcome to what the screen shows. [code] null = no connection. */
    fun classify(code: Int?, body: String?): FetchResult = when (code) {
        200 -> FetchResult.Ok(parse(body.orEmpty()))
        401, 403 -> FetchResult.SignInNeeded
        else -> FetchResult.NotSetUp
    }

    fun callResult(code: Int?): CallResult = when (code) {
        200, 201, 202 -> CallResult.STARTED
        401, 403 -> CallResult.SIGN_IN_NEEDED
        else -> CallResult.NOT_SET_UP
    }
}

/** Talks to GIANT ROCK's server. Never throws; every failure becomes a result. */
object AssistantClient {
    private const val BASE = "https://dailer.giantrock.org/api/assistant/"
    const val ENDPOINT = BASE + "messages"

    /** Returns (HTTP code or null if unreachable, body when 2xx). */
    private fun request(method: String, path: String, token: String, json: JSONObject? = null): Pair<Int?, String?> = try {
        val c = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000; readTimeout = 15_000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
            if (json != null) { doOutput = true; setRequestProperty("Content-Type", "application/json") }
        }
        try {
            json?.let { body -> c.outputStream.use { it.write(body.toString().toByteArray()) } }
            val code = c.responseCode
            code to (if (code in 200..299) c.inputStream.bufferedReader().use { it.readText() } else null)
        } finally { c.disconnect() }
    } catch (e: Exception) { null to null }

    fun fetch(token: String?, since: String?): FetchResult {
        if (token == null) return FetchResult.SignInNeeded
        val (code, body) = request("GET", "messages" + (since?.let { "?since=" + URLEncoder.encode(it, "UTF-8") } ?: ""), token)
        return AssistantJson.classify(code, body)
    }

    fun config(token: String?): AssistantConfig? {
        token ?: return null
        val (code, body) = request("GET", "config", token)
        return if (code == 200) AssistantJson.config(body) else null
    }

    /** Best effort: 404 or no network is ignored. */
    fun putSettings(token: String?, json: JSONObject) { token?.let { request("PUT", "settings", it, json) } }

    /** Free numbers the user can pick from. Null when the server can't offer any (not set up, offline, not signed in). */
    fun numbers(token: String?): List<String>? {
        token ?: return null
        val (code, body) = request("GET", "numbers", token)
        return if (code == 200) AssistantJson.numbers(body).ifEmpty { null } else null
    }

    /** Reserves [number] for this user. True only when the server confirmed (HTTP 200). */
    fun claimNumber(token: String?, number: String): Boolean {
        token ?: return false
        return request("POST", "number", token, JSONObject().put("number", number)).first == 200
    }

    /** Best effort: registers this phone for instant note notifications. */
    fun putFcmToken(token: String?, fcm: String) { token?.let { request("POST", "fcm-token", it, JSONObject().put("token", fcm)) } }

    /** Best effort: VIP numbers (always put through) and spam numbers (refused politely). */
    fun putLists(token: String?, json: JSONObject) { token?.let { request("PUT", "lists", it, json) } }

    /** Best effort: the user's name, business, note and voice for the agent. 404 or no network is ignored. */
    fun putProfile(token: String?, json: JSONObject) { token?.let { request("PUT", "profile", it, json) } }

    fun call(token: String?, json: JSONObject): CallResult {
        token ?: return CallResult.SIGN_IN_NEEDED
        return AssistantJson.callResult(request("POST", "call", token, json).first)
    }

    /** True only when the server verified the purchase (HTTP 200). */
    fun verifyPurchase(token: String?, productId: String, purchaseToken: String): Boolean {
        token ?: return false
        return request("POST", "purchase", token, JSONObject().put("productId", productId).put("purchaseToken", purchaseToken)).first == 200
    }
}

private fun JSONObject.int(key: String): Int? = if (has(key) && !isNull(key)) optInt(key) else null
