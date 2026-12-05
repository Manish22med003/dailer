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

/**
 * Context-aware suggestions: who you usually call around this time. Each past call counts more when it was
 * at a similar hour and on the same kind of day (weekday or weekend), and fades over a 30-day half-life.
 */
object ContextRank {
    private const val DAY_MS = 86_400_000.0
    /** About two recent calls at a similar time are needed before a contact is suggested. */
    const val MIN_SCORE = 1.5

    fun score(times: List<Long>, now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Double {
        val n = java.time.Instant.ofEpochMilli(now).atZone(zone)
        val nowHour = n.hour + n.minute / 60.0
        val nowWeekend = n.dayOfWeek.value >= 6
        return times.sumOf { t ->
            val age = (now - t) / DAY_MS
            if (age < 0 || age > 90) return@sumOf 0.0
            val z = java.time.Instant.ofEpochMilli(t).atZone(zone)
            val h = z.hour + z.minute / 60.0
            val dist = kotlin.math.abs(h - nowHour).let { minOf(it, 24 - it) }
            val hourW = when { dist <= 1.0 -> 1.0; dist <= 2.0 -> 0.4; else -> 0.0 }
            val dayW = when { z.dayOfWeek == n.dayOfWeek -> 1.0; (z.dayOfWeek.value >= 6) == nowWeekend -> 0.7; else -> 0.2 }
            Math.pow(0.5, age / 30.0) * hourW * dayW
        }
    }
}
