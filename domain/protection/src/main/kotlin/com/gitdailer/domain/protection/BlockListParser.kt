package com.gitdailer.domain.protection

/**
 * Reads phone numbers from a shared spam list (one per line, CSV, or pasted text). Takes the first
 * number-looking token per line, keeps a leading "+", ignores comments (#, //) and junk, dedupes.
 */
object BlockListParser {
    private val NUMBER = Regex("""\+?[\d\s().-]{6,24}""")
    const val MAX = 5_000

    fun parse(text: String): List<String> {
        val out = LinkedHashSet<String>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue
            val m = NUMBER.find(line) ?: continue
            val token = m.value.trim()
            val digits = token.filter(Char::isDigit)
            if (digits.length !in 6..15) continue
            out += (if (token.startsWith("+")) "+" else "") + digits
            if (out.size >= MAX) break
        }
        return out.toList()
    }
}
