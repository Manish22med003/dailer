package com.gitdailer.feature.calls.keypad

/** Pure editing rules for the dial field. Cursor editing is append/delete at the end (keypad UX). */
object DialInput {
    const val MAX_LENGTH = 64
    private val DIALABLE = Regex("[0-9+*#,;]")

    fun append(current: String, ch: Char): String = if (current.length >= MAX_LENGTH) current else current + ch

    fun backspace(current: String): String = current.dropLast(1)

    /** Keeps dialable characters from pasted text; letters are converted with the keypad map (1-800-FLOWERS). */
    /**
     * Keeps dialable characters. Letters become keypad digits only inside a whitespace-separated
     * token that already contains a digit (vanity numbers like "1-800-FLOWERS"), so surrounding
     * words in pasted text are dropped.
     */
    fun sanitizePaste(text: String): String {
        val out = StringBuilder()
        for (token in text.split(WHITESPACE)) {
            val vanity = token.any { it.isDigit() }
            for (c in token) {
                when {
                    DIALABLE.matches(c.toString()) -> if (c != '+' || out.isEmpty()) out.append(c)
                    vanity && c.isLetter() -> letterToDigit(c)?.let(out::append)
                }
            }
        }
        return out.toString().take(MAX_LENGTH)
    }
    private val WHITESPACE = Regex("\\s+")

    fun letterToDigit(c: Char): Char? = when (c.lowercaseChar()) {
        in "abc" -> '2'; in "def" -> '3'; in "ghi" -> '4'; in "jkl" -> '5'
        in "mno" -> '6'; in "pqrs" -> '7'; in "tuv" -> '8'; in "wxyz" -> '9'
        else -> null
    }

    /** `*#*#4636#*#*`-style codes are handed to the system as soon as they are complete. */
    fun secretCode(input: String): String? = SECRET.matchEntire(input)?.groupValues?.get(1)
    private val SECRET = Regex("""\*#\*#([0-9]+)#\*#\*""")

    /** USSD/MMI codes like *#06# or *123# are sent through Telecom instead of being dialled. */
    fun isMmi(input: String): Boolean = input.length >= 3 && (input.startsWith("*") || input.startsWith("#")) && input.endsWith("#")
}

/** Ranks contacts by how often and how recently they were called (exponential decay, 14-day half-life). */
object Frecency {
    private const val HALF_LIFE_DAYS = 14.0
    private const val DAY_MS = 86_400_000.0

    fun score(callTimes: List<Long>, now: Long): Double =
        callTimes.sumOf { t ->
            val ageDays = ((now - t).coerceAtLeast(0)) / DAY_MS
            Math.pow(0.5, ageDays / HALF_LIFE_DAYS)
        }

    /** Maps raw frecency to a bounded ranking boost (0..1) so it never overrides match quality. */
    fun boost(score: Double, starred: Boolean): Double = (score / (score + 3.0)) * 0.8 + if (starred) 0.2 else 0.0
}
