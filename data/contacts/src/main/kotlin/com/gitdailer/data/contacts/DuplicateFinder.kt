package com.gitdailer.data.contacts

import com.gitdailer.core.model.ContactSummary
import java.text.Normalizer

/** A set of contacts that are probably the same person, with the strongest reason and a 0..1 confidence. */
data class DuplicateGroup(
    val contacts: List<ContactSummary>,
    val reason: Reason,
    val confidence: Float = reason.baseConfidence,
    /** The shared phone number, when the match is by number. */
    val sharedNumber: String? = null,
) {
    enum class Reason(val baseConfidence: Float) {
        /** Same number and same or similar name: almost certainly one person. */
        NAME_AND_NUMBER(0.99f),
        SAME_NUMBER(0.9f),
        SAME_NAME(0.75f),
        /** Typos, initials, titles or labels ("Rahul S" / "Rahul Sharma (Work)"). */
        SIMILAR_NAME(0.55f),
    }
}

/**
 * Finds likely duplicates fully offline. Contacts are linked when they share a phone number
 * (compared on the last 9 digits, so "+91 98765 43210" = "098765-43210") or have the same or a
 * similar name; linked contacts are gathered into one group (union-find), so A~B and B~C give one
 * group of three. Merging uses the platform's reversible contact linking.
 */
object DuplicateFinder {
    fun find(contacts: List<ContactSummary>): List<DuplicateGroup> {
        val n = contacts.size
        val parent = IntArray(n) { it }
        fun root(i: Int): Int { var x = i; while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x] }; return x }
        fun join(a: Int, b: Int) { val ra = root(a); val rb = root(b); if (ra != rb) parent[rb] = ra }

        // Edges by number.
        val byNumber = HashMap<String, MutableList<Int>>()
        contacts.forEachIndexed { i, c -> c.phones.mapNotNull { numberKey(it.normalizedNumber ?: it.number) }.toSet().forEach { byNumber.getOrPut(it) { ArrayList() } += i } }
        val numberPairs = HashMap<Pair<Int, Int>, String>()
        byNumber.forEach { (key, list) ->
            for (a in list.indices) for (b in a + 1 until list.size) { join(list[a], list[b]); numberPairs[list[a] to list[b]] = key }
        }
        // Edges by name. Tokens are computed once per contact; exact matches use a hash map, and the
        // fuzzy pass only compares names sharing the same first token (or first letter + length band),
        // so a few thousand contacts take milliseconds instead of millions of regex runs.
        val toks = contacts.map { tokens(it.displayName) }
        val keys = toks.map { it.sorted().joinToString(" ") }
        val nameLevel = HashMap<Pair<Int, Int>, DuplicateGroup.Reason>()
        val valid = contacts.indices.filter { keys[it].length >= 3 && keys[it].any(Char::isLetter) }
        valid.groupBy { keys[it] }.values.forEach { same ->
            for (a in same.indices) for (b in a + 1 until same.size) { nameLevel[same[a] to same[b]] = DuplicateGroup.Reason.SAME_NAME; join(same[a], same[b]) }
        }
        // Same first name → initial / typo checks within that small bucket.
        valid.groupBy { toks[it].first() }.values.filter { it.size in 2..400 }.forEach { idx ->
            for (a in idx.indices) for (b in a + 1 until idx.size) {
                val i = idx[a]; val j = idx[b]
                if (keys[i] == keys[j] || (i to j) in nameLevel) continue
                if (similarTokens(toks[i], toks[j])) { nameLevel[i to j] = DuplicateGroup.Reason.SIMILAR_NAME; join(i, j) }
            }
        }
        // One-typo names whose first token differs ("Rahul" / "Rahull"): bucket by first letter + length.
        valid.groupBy { val j = toks[it].joinToString(" "); "${j.first()}${j.length / 3}" }.values.filter { it.size in 2..400 }.forEach { idx ->
            for (a in idx.indices) for (b in a + 1 until idx.size) {
                val i = idx[a]; val j = idx[b]
                if (keys[i] == keys[j] || (i to j) in nameLevel || toks[i].first() == toks[j].first()) continue
                val ja = toks[i].joinToString(" "); val jb = toks[j].joinToString(" ")
                if (minOf(ja.length, jb.length) >= 6 && withinOneEdit(ja, jb)) { nameLevel[i to j] = DuplicateGroup.Reason.SIMILAR_NAME; join(i, j) }
            }
        }

        return contacts.indices.groupBy(::root).values.filter { it.size > 1 }.map { members ->
            val pairs = members.flatMapIndexed { a, i -> members.drop(a + 1).map { j -> minOf(i, j) to maxOf(i, j) } }
            val numberHit = pairs.firstNotNullOfOrNull { numberPairs[it] }
            val anyNumber = pairs.any { it in numberPairs }
            val bestName = pairs.mapNotNull { nameLevel[it] }.minByOrNull { it.ordinal }
            val bothOnSamePair = pairs.any { it in numberPairs && it in nameLevel }
            val reason = when {
                bothOnSamePair -> DuplicateGroup.Reason.NAME_AND_NUMBER
                anyNumber -> DuplicateGroup.Reason.SAME_NUMBER
                bestName != null -> bestName
                else -> DuplicateGroup.Reason.SIMILAR_NAME
            }
            val sharedNumber = numberHit?.let { key ->
                members.asSequence().flatMap { contacts[it].phones.asSequence() }.firstOrNull { numberKey(it.normalizedNumber ?: it.number) == key }?.number
            }
            DuplicateGroup(members.map { contacts[it] }, reason, reason.baseConfidence, sharedNumber)
        }.sortedWith(compareByDescending<DuplicateGroup> { it.confidence }.thenBy { it.contacts.first().displayName.lowercase() })
    }

    internal fun numberKey(number: String): String? {
        val digits = number.filter { it.isDigit() }
        return if (digits.length < 7) null else digits.takeLast(9)
    }

    private val titles = setOf("mr", "mrs", "ms", "miss", "dr", "prof", "sir", "shri", "smt", "sri", "er", "adv", "ca")
    private val labels = setOf("work", "office", "home", "personal", "new", "old", "mobile", "cell", "jio", "airtel", "vi", "bsnl", "whatsapp", "wa", "2", "1")

    /** Accent-, case-, punctuation- and order-insensitive name, without titles and labels like "(Work)". */
    internal fun nameKey(name: String): String = tokens(name).sorted().joinToString(" ")

    private val MARKS = Regex("\\p{M}+")
    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")

    private fun tokens(name: String): List<String> =
        Normalizer.normalize(name, Normalizer.Form.NFKD)
            .replace(MARKS, "")
            .lowercase()
            .replace(NON_WORD, " ")
            .trim().split(' ').filter { it.isNotEmpty() && it !in titles && it !in labels }

    /**
     * Similar but not identical names: one typo in a longer name ("Rahul Sharma" / "Rahul Sharmaa"),
     * or the same first name with a matching last-name initial ("Rahul S" / "Rahul Sharma").
     * A bare shared first name ("Rahul" / "Rahul Verma") is NOT enough: too many people share one.
     */
    internal fun similar(a: String, b: String): Boolean = similarTokens(tokens(a), tokens(b))

    private fun similarTokens(ta: List<String>, tb: List<String>): Boolean {
        if (ta.isEmpty() || tb.isEmpty()) return false
        val ja = ta.joinToString(" "); val jb = tb.joinToString(" ")
        if (minOf(ja.length, jb.length) >= 6 && withinOneEdit(ja, jb)) return true
        if (ta.size >= 2 && tb.size >= 2 && ta[0] == tb[0]) {
            val la = ta.last(); val lb = tb.last()
            if ((la.length == 1 || lb.length == 1) && la[0] == lb[0]) return true
        }
        return false
    }

    /** True when [a] and [b] differ by at most one insert, delete or substitution (linear time). */
    internal fun withinOneEdit(a: String, b: String): Boolean {
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        val (s, l) = if (a.length <= b.length) a to b else b to a
        var i = 0; var j = 0; var edited = false
        while (i < s.length && j < l.length) {
            if (s[i] == l[j]) { i++; j++; continue }
            if (edited) return false
            edited = true
            if (s.length == l.length) i++ // substitution
            j++ // (insertion into the shorter one otherwise)
        }
        return true
    }

}
