package com.gitdailer.feature.incall

import com.gitdailer.telecom.core.CallSnapshot

/** When the incoming-call screen offers "Message", and who sends it. Pure, so it is unit-tested. */
object ReplyRules {
    /** Every real number gets the reply list, whether or not the phone's SMS app supports Telecom replies. */
    fun canReply(c: CallSnapshot): Boolean = !c.isHidden && c.number.isNotBlank() && !c.isEmergency

    /** Telecom sends the text itself only when the SMS app supports "respond via message"; else the SMS app opens. */
    fun telecomSends(c: CallSnapshot): Boolean = c.canRespondViaText
}

/**
 * 1.3 busy replies: when a declined-with-message text promises a call back, when to remind.
 * "in 10 min" → 10 min, "in an hour" → 60 min, "after 5 pm" → then, "call you back / later" → 30 min.
 * Null when the text promises nothing. Pure, so it is tested.
 */
object CallbackTime {
    private const val MIN = 60_000L
    private val inMinutes = Regex("""\bin\s+(\d{1,3})\s*(min|mins|minute|minutes)\b""")
    private val inHours = Regex("""\bin\s+(\d{1,2}|an|a|one)\s*(hr|hrs|hour|hours)\b""")
    private val atClock = Regex("""\b(?:after|at|by|around)\s+(\d{1,2})(?::(\d{2}))?\s*(am|pm)\b""")
    private val promise = Regex("""\b(call (you )?(back|later)|ring you|get back to you|call you)\b""")

    fun remindIn(text: String, now: java.time.ZonedDateTime): Long? {
        val t = text.lowercase()
        inMinutes.find(t)?.let { return it.groupValues[1].toLong().coerceIn(1, 600) * MIN }
        inHours.find(t)?.let { m -> val h = m.groupValues[1].toLongOrNull() ?: 1L; return h.coerceIn(1, 12) * 60 * MIN }
        atClock.find(t)?.let { m ->
            var h = m.groupValues[1].toInt() % 12
            if (m.groupValues[3] == "pm") h += 12
            val minute = m.groupValues[2].toIntOrNull() ?: 0
            if (minute > 59) return null
            var at = now.withHour(h).withMinute(minute).withSecond(0).withNano(0)
            if (!at.isAfter(now)) at = at.plusDays(1)
            return java.time.Duration.between(now, at).toMillis()
        }
        return if (promise.containsMatchIn(t)) 30 * MIN else null
    }
}
