package com.gitdailer.core.smartdial

import com.gitdailer.core.smartdial.aosp.CompositeSmartDialMap
import com.gitdailer.core.smartdial.aosp.SmartDialNameMatcher

/** A searchable entry: [item] is returned untouched in results. */
data class SmartDialCandidate<T>(
    val item: T,
    val name: String,
    val numbers: List<String>,
    /** Ranking boost in [0, 1] (e.g. favourites, frequency). */
    val boost: Double = 0.0,
)

enum class MatchKind { NAME_PREFIX, NAME_TOKEN, NAME_INITIALS, NUMBER_PREFIX, NUMBER_CONTAINS }

data class SmartDialHit<T>(
    val item: T,
    val kind: MatchKind,
    /** Character ranges of [SmartDialCandidate.name] that matched (end exclusive). */
    val nameMatches: List<IntRange>,
    val matchedNumber: String?,
    /** Character range of [matchedNumber] that matched (end exclusive). */
    val numberMatch: IntRange?,
    val score: Double,
)

/**
 * Immutable T9 index built on the AOSP SmartDial matcher. Construction precomputes, per
 * candidate, the dialpad digits of every name token start and the digit-only form of every
 * number so a query only runs the full matcher on plausible candidates.
 *
 * Thread-safe: the AOSP matcher holds per-query state, so a new matcher is created per search.
 */
class SmartDialIndex<T>(candidates: List<SmartDialCandidate<T>>) {

    private class Entry<T>(
        val candidate: SmartDialCandidate<T>,
        val nameDigits: String,
        val tokenStartDigits: Set<Char>,
        val digitNumbers: List<Pair<String, String>>,
    )

    private val entries: List<Entry<T>> = candidates.map { c ->
        val (digits, starts) = nameToDigits(c.name)
        Entry(
            candidate = c,
            nameDigits = digits,
            tokenStartDigits = starts,
            digitNumbers = c.numbers.map { it to digitsOnly(it) }.filter { it.second.isNotEmpty() },
        )
    }

    val size: Int get() = entries.size

    fun search(rawQuery: String, limit: Int = 60): List<SmartDialHit<T>> {
        val query = rawQuery.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        if (query.isEmpty()) return emptyList()
        val digitQuery = query.filter { it.isDigit() }
        val nameSearchable = digitQuery.length == query.length && digitQuery.isNotEmpty()
        val first = digitQuery.firstOrNull()
        val hits = ArrayList<SmartDialHit<T>>()
        val matcher = SmartDialNameMatcher(digitQuery)
        for (e in entries) {
            var best: SmartDialHit<T>? = null
            if (nameSearchable && first != null && first in e.tokenStartDigits &&
                e.nameDigits.length >= digitQuery.length && matcher.matches(e.candidate.name)
            ) {
                val ranges = matcher.matchPositions.map { it.start until it.end }
                val kind = when {
                    ranges.size > 1 -> MatchKind.NAME_INITIALS
                    ranges.firstOrNull()?.first == 0 -> MatchKind.NAME_PREFIX
                    else -> MatchKind.NAME_TOKEN
                }
                best = SmartDialHit(e.candidate.item, kind, ranges, null, null, score(kind, e.candidate.boost, digitQuery.length, e.nameDigits.length))
            }
            if (digitQuery.isNotEmpty()) {
                for ((original, digits) in e.digitNumbers) {
                    val pos = matcher.matchesNumber(original, digitQuery)
                    val hit = if (pos != null) {
                        SmartDialHit(e.candidate.item, MatchKind.NUMBER_PREFIX, emptyList(), original, pos.start until pos.end,
                            score(MatchKind.NUMBER_PREFIX, e.candidate.boost, digitQuery.length, digits.length))
                    } else if (digitQuery.length >= 3 && digits.contains(digitQuery)) {
                        SmartDialHit(e.candidate.item, MatchKind.NUMBER_CONTAINS, emptyList(), original,
                            containsRange(original, digitQuery),
                            score(MatchKind.NUMBER_CONTAINS, e.candidate.boost, digitQuery.length, digits.length))
                    } else null
                    if (hit != null && (best == null || hit.score > best.score)) best = hit
                }
            }
            if (best != null) hits += best
        }
        hits.sortWith(compareByDescending<SmartDialHit<T>> { it.score }.thenBy { nameOf(it) })
        return if (hits.size > limit) hits.subList(0, limit).toList() else hits
    }

    private val itemNames: Map<T, String> by lazy { entries.associate { it.candidate.item to it.candidate.name } }
    private fun nameOf(hit: SmartDialHit<T>): String = itemNames[hit.item].orEmpty()

    companion object {
        private val BASE = mapOf(
            MatchKind.NAME_PREFIX to 4.0,
            MatchKind.NUMBER_PREFIX to 3.5,
            MatchKind.NAME_INITIALS to 3.2,
            MatchKind.NAME_TOKEN to 3.0,
            MatchKind.NUMBER_CONTAINS to 1.5,
        )

        internal fun score(kind: MatchKind, boost: Double, queryLen: Int, targetLen: Int): Double {
            val coverage = if (targetLen == 0) 0.0 else queryLen.toDouble() / targetLen
            return BASE.getValue(kind) + 0.5 * coverage.coerceAtMost(1.0) + boost.coerceIn(0.0, 1.0)
        }

        internal fun digitsOnly(s: String): String = s.filter { it.isDigit() }

        /** Dialpad digits for every mappable char, and the digit of every token's first char. */
        internal fun nameToDigits(name: String): Pair<String, Set<Char>> {
            val digits = StringBuilder()
            val starts = HashSet<Char>()
            var atTokenStart = true
            for (raw in name) {
                val ch = CompositeSmartDialMap.normalizeCharacter(raw)
                if (CompositeSmartDialMap.isValidDialpadCharacter(ch)) {
                    val d = if (CompositeSmartDialMap.isValidDialpadAlphabeticChar(ch)) {
                        CompositeSmartDialMap.getDialpadNumericCharacter(ch)
                    } else ch
                    digits.append(d)
                    if (atTokenStart) starts += d
                    atTokenStart = false
                } else {
                    atTokenStart = true
                }
            }
            return digits.toString() to starts
        }

        private fun containsRange(original: String, digitQuery: String): IntRange? {
            // Map the digit-only match back onto the original (formatted) number.
            val digitPositions = original.indices.filter { original[it].isDigit() }
            val digits = digitPositions.map { original[it] }.joinToString("")
            val idx = digits.indexOf(digitQuery)
            if (idx < 0) return null
            return digitPositions[idx]..digitPositions[idx + digitQuery.length - 1]
        }
    }
}
