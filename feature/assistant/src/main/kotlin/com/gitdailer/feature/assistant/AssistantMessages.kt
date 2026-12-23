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
    /** 1.3 business mode: when the assistant booked an appointment, and its note. */
    val appointmentAt: String? = null,
    val appointmentNote: String? = null,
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

/** What happened to an "Ask my assistant to call" request; every refusal carries its real reason. */
enum class CallResult {
    STARTED, NOT_SET_UP, SIGN_IN_NEEDED,
    OUTSIDE_HOURS, SPAM_NUMBER, INVALID_NUMBER, NOT_ACTIVE, NO_MINUTES, TRY_AGAIN, NO_INTERNET,
    /** The account is active but no assistant number is linked to it on the server. */
    NO_NUMBER,
}

/** The assistant only calls people between 9 am and 9 pm, India time (the service's window, wherever the phone is). */
object CallHours {
    const val START = 9
    const val END = 21
    fun allowed(hourOfDay: Int): Boolean = hourOfDay in START until END
    fun allowedNow(): Boolean = allowed(java.time.ZonedDateTime.now(ScheduleLogic.ZONE).hour)
}

/** Which of the server's notes are new since the last fetch. */
object NewNotes {
    /**
     * [serverIds] is the server's full list, newest first; everything before [lastSeen] is new. Notes the user
     * deleted ([hidden]) are never new, but they still mark where "new" ends (the newest note may be a deleted one).
     */
    fun freshIds(serverIds: List<String>, lastSeen: String?, hidden: Set<String>): Set<String> =
        (if (lastSeen == null) serverIds else serverIds.takeWhile { it != lastSeen }).filter { it !in hidden }.toSet()
}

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
                appointmentAt = o.str("appointment_at"), appointmentNote = o.str("appointment_note"),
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

    /**
     * `POST /api/assistant/call`: the reason in the body (`error`, `reason` or `code`) wins; otherwise the HTTP status.
     * [code] null = the phone never reached the server.
     */
    fun callResult(code: Int?, body: String? = null): CallResult {
        if (code == null) return CallResult.NO_INTERNET
        if (code in 200..299) return CallResult.STARTED
        reason(body)?.let { return it }
        return when (code) {
            401 -> CallResult.SIGN_IN_NEEDED
            402, 403 -> CallResult.NOT_ACTIVE
            400, 422 -> CallResult.INVALID_NUMBER
            404, 501 -> CallResult.NOT_SET_UP
            else -> CallResult.TRY_AGAIN // 408, 429, 5xx
        }
    }

    private fun reason(body: String?): CallResult? {
        val o = runCatching { JSONObject(body ?: return null) }.getOrNull() ?: return null
        val r = listOf("error", "reason", "code").firstNotNullOfOrNull { o.str(it) }?.lowercase() ?: return null
        return when {
            "hour" in r || "outside" in r || "time_window" in r || "quiet" in r -> CallResult.OUTSIDE_HOURS
            "spam" in r || "blocked" in r || "dnd" in r -> CallResult.SPAM_NUMBER
            "no_number" in r -> CallResult.NO_NUMBER
            "invalid" in r || "number" in r -> CallResult.INVALID_NUMBER
            "minute" in r -> CallResult.NO_MINUTES
            "not_active" in r || "inactive" in r || "paused" in r || "subscription" in r || "unpaid" in r || "released" in r -> CallResult.NOT_ACTIVE
            "not_set_up" in r || "not_configured" in r || "disabled" in r -> CallResult.NOT_SET_UP
            "auth" in r || "sign" in r || "token" in r -> CallResult.SIGN_IN_NEEDED
            "rate" in r || "limit" in r || "busy" in r || "retry" in r || "again" in r -> CallResult.TRY_AGAIN
            else -> null
        }
    }
}

/** Talks to GIANT ROCK's server. Never throws; every failure becomes a result. */
object AssistantClient {
    private const val BASE = "https://dailer.giantrock.org/api/assistant/"
    const val ENDPOINT = BASE + "messages"

    /** Returns (HTTP code or null if unreachable, body when 2xx; with [errorBody] also the body of a refusal). */
    private fun request(method: String, path: String, token: String, json: JSONObject? = null, errorBody: Boolean = false): Pair<Int?, String?> = try {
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
            code to when {
                code in 200..299 -> c.inputStream.bufferedReader().use { it.readText() }
                errorBody -> runCatching { c.errorStream?.bufferedReader()?.use { it.readText().take(4_000) } }.getOrNull()
                else -> null
            }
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
        val (code, body) = request("POST", "call", token, json, errorBody = true)
        return AssistantJson.callResult(code, body)
    }

    // ---- 1.3 opt-in sync (web call history, contacts, spam reports) and the public shared spam list

    /** True when the server took the batch (2xx). */
    fun put(token: String?, path: String, json: JSONObject): Boolean = token != null && request("PUT", path, token, json).first in 200..299
    fun delete(token: String?, path: String): Boolean = token != null && request("DELETE", path, token).first in 200..299

    /** 1.4: the calls scheduled on the web page (the server makes them). Null when unreachable or not deployed yet. */
    fun scheduled(token: String?): String? {
        token ?: return null
        val (code, body) = request("GET", "scheduled", token)
        return if (code == 200) body else null
    }

    /** GET /api/spam/list?since= (no sign-in). Null when unreachable. */
    fun spamList(since: String?): String? = try {
        val url = "https://dailer.giantrock.org/api/spam/list" + (since?.let { "?since=" + URLEncoder.encode(it, "UTF-8") } ?: "")
        val c = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 10_000; readTimeout = 30_000; setRequestProperty("Accept", "application/json") }
        try { if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readText() } else null } finally { c.disconnect() }
    } catch (e: Exception) { null }

    /** True only when the server verified the purchase (HTTP 200). */
    fun verifyPurchase(token: String?, productId: String, purchaseToken: String): Boolean {
        token ?: return false
        return request("POST", "purchase", token, JSONObject().put("productId", productId).put("purchaseToken", purchaseToken)).first == 200
    }
}

private fun JSONObject.int(key: String): Int? = if (has(key) && !isNull(key)) optInt(key) else null
