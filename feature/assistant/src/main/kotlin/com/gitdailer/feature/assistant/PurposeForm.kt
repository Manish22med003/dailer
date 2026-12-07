package com.gitdailer.feature.assistant

/**
 * "Ask my assistant to call": the fields each purpose asks for, and the message the assistant says.
 * Every purpose sends both the written-out [message] (what the assistant reads) and the raw
 * fields as `details`, so the server script for that purpose can use either.
 */
object PurposeForm {
    enum class Field(val key: String, val required: Boolean, val numeric: Boolean = false) {
        MESSAGE("message", true),
        QUESTION("question", true),
        WHEN("when", true),
        PLACE("place", false),
        FROM("from", false),
        TO("to", true),
        MINUTES("minutes", true, numeric = true),
        NOTE("note", false),
        INSTRUCTIONS("instructions", true),
    }

    fun fields(p: OutboundRequest.Purpose): List<Field> = when (p) {
        OutboundRequest.Purpose.DELIVER_MESSAGE -> listOf(Field.MESSAGE)
        OutboundRequest.Purpose.ASK_QUESTION -> listOf(Field.QUESTION)
        OutboundRequest.Purpose.CONFIRM_APPOINTMENT -> listOf(Field.WHEN, Field.PLACE)
        OutboundRequest.Purpose.RESCHEDULE -> listOf(Field.FROM, Field.TO, Field.NOTE)
        OutboundRequest.Purpose.RUNNING_LATE -> listOf(Field.MINUTES, Field.NOTE)
        OutboundRequest.Purpose.CUSTOM -> listOf(Field.INSTRUCTIONS)
    }

    /** Purposes whose whole point is an answer: the reply switch starts on (the owner can still turn it off). */
    fun replyByDefault(p: OutboundRequest.Purpose): Boolean = when (p) {
        OutboundRequest.Purpose.ASK_QUESTION, OutboundRequest.Purpose.CONFIRM_APPOINTMENT, OutboundRequest.Purpose.RESCHEDULE -> true
        else -> false
    }

    private fun clean(v: String?) = v.orEmpty().trim().replace(Regex("\\s+"), " ")

    fun details(p: OutboundRequest.Purpose, values: Map<String, String>): Map<String, String> =
        fields(p).mapNotNull { f -> clean(values[f.key]).takeIf { it.isNotEmpty() }?.let { f.key to it } }.toMap()

    fun ready(p: OutboundRequest.Purpose, values: Map<String, String>): Boolean = fields(p).all { f ->
        val v = clean(values[f.key])
        when {
            !f.required -> true
            f.numeric -> v.toIntOrNull()?.let { it in 1..600 } == true
            else -> v.isNotEmpty()
        }
    }

    /** The sentence the assistant says, in English; the server translates when Hindi is chosen. */
    fun message(p: OutboundRequest.Purpose, values: Map<String, String>): String {
        val d = details(p, values)
        fun note() = d["note"]?.let { " ${sentence(it)}" }.orEmpty()
        return when (p) {
            OutboundRequest.Purpose.DELIVER_MESSAGE -> sentence(d["message"].orEmpty())
            OutboundRequest.Purpose.ASK_QUESTION -> d["question"].orEmpty().trimEnd('.', '!', ' ').let { if (it.endsWith("?")) it else "$it?" }
            OutboundRequest.Purpose.CONFIRM_APPOINTMENT ->
                "I'm calling to confirm the appointment on ${d["when"]}" + (d["place"]?.let { " at $it" } ?: "") + ". Is that still fine?"
            OutboundRequest.Purpose.RESCHEDULE ->
                (d["from"]?.let { "I need to move our appointment from $it to ${d["to"]}." } ?: "I need to move our appointment to ${d["to"]}.") +
                    " Does that work for you?" + note()
            OutboundRequest.Purpose.RUNNING_LATE -> {
                val m = d["minutes"]?.toIntOrNull() ?: 0
                "I'm running about $m minute${if (m == 1) "" else "s"} late. Sorry for the wait." + note()
            }
            OutboundRequest.Purpose.CUSTOM -> sentence(d["instructions"].orEmpty())
        }
    }

    private fun sentence(s: String): String {
        val t = s.trim()
        return if (t.isEmpty() || t.last() in ".!?") t else "$t."
    }
}
