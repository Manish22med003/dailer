package com.gitdailer.feature.assistant

/** Which calls the operator forwards to the assistant number. */
enum class ForwardType(val code: Int) { NO_ANSWER(61), BUSY(67), UNREACHABLE(62) }

/**
 * Operator (GSM supplementary service) codes for conditional call forwarding. Pure, so it is tested.
 * Only the three conditional types are ever cleared: never `##002#`, which would wipe all of the user's
 * forwarding, including any they set up themselves.
 */
object AssistantCodes {
    /** Seconds the phone rings before an unanswered call is forwarded. */
    const val NO_ANSWER_SECONDS = 20

    private val E164 = Regex("""^\+[1-9]\d{7,14}$""")

    /** Normalises what the user typed ("+91 80642 72006") and accepts only a full international number. */
    fun normalise(input: String): String? = input.filter { it.isDigit() || it == '+' }.takeIf { E164.matches(it) }

    fun on(type: ForwardType, number: String): String {
        val n = requireNotNull(normalise(number)) { "not an international number" }
        return when (type) {
            ForwardType.NO_ANSWER -> "**${type.code}*$n*11*$NO_ANSWER_SECONDS#"
            else -> "**${type.code}*$n#"
        }
    }

    fun off(type: ForwardType): String = "##${type.code}#"

    fun status(type: ForwardType): String = "*#${type.code}#"

    /** One-tap "Turn on my assistant": every conditional forward, in a fixed order. */
    fun allOn(number: String): List<String> = ForwardType.entries.map { on(it, number) }

    /** The same, for only the types the user chose in the setup (kept in the fixed order). */
    fun someOn(number: String, types: Set<ForwardType>): List<String> = ForwardType.entries.filter { it in types }.map { on(it, number) }

    /** One-tap "Turn off my assistant": clears only the three conditional forwards. */
    fun allOff(): List<String> = ForwardType.entries.map { off(it) }
}
