package com.gitdailer.domain.memory

import java.text.Normalizer

/** Tokenising shared by search, topics, dedupe and grounding. Works for Latin and Devanagari script. */
object Text {
    private val WORD = Regex("""[\p{L}\p{M}\p{N}₹]+(?:['’][\p{L}]+)?""")

    /** English + romanised Hindi function words that carry no topic. */
    val STOPWORDS: Set<String> = """
        a an the and or but if then so to of in on at for from by with about as is are was were be been being
        i me my mine we us our you your yours he him his she her they them their it its this that these those
        do does did done have has had will would shall should can could may might must not no yes ok okay
        just also very really too only than there here what when where which who whom why how all any some
        get got go going come coming say said tell told know think want like um uh hmm hello hi bye thanks thank
        haan han nahi nahin na ji acha accha achha theek thik hai hain tha thi the ho hoga hogi kar karo karna
        main mein mai hum tum aap ko ka ki ke se par pe bhi to toh kya kyun kaise kab kaha yeh ye woh wo voh
        aur ya lekin magar matlab bas abhi phir fir ek do
        है हैं था थी थे हो को का की के से पर भी तो क्या यह वह और या मैं हम तुम आप नहीं हाँ जी
    """.trim().split(Regex("""\s+""")).toSet()

    fun normalize(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFKC).lowercase().replace('’', '\'')

    fun tokens(s: String): List<String> = WORD.findAll(normalize(s)).map { it.value }.toList()

    fun contentTokens(s: String): List<String> = tokens(s).filter { it.length > 1 && it !in STOPWORDS }

    /** Very light stemming so "sending/sends/sent" and "quotations/quotation" meet. */
    fun stem(t: String): String = when {
        t.length > 5 && t.endsWith("ing") -> t.dropLast(3)
        t.length > 4 && t.endsWith("ies") -> t.dropLast(3) + "y"
        t.length > 4 && t.endsWith("es") && !t.endsWith("ses") -> t.dropLast(2)
        t.length > 3 && t.endsWith("s") && !t.endsWith("ss") -> t.dropLast(1)
        t.length > 4 && t.endsWith("ed") -> t.dropLast(2)
        else -> t
    }

    fun stems(s: String): List<String> = contentTokens(s).map(::stem)

    fun dedupeKey(text: String, who: Int?): String =
        (who?.toString() ?: "?") + ":" + stems(text).distinct().sorted().take(8).joinToString(" ")

    /** Jaccard overlap of content stems, 0..1. */
    fun overlap(a: String, b: String): Float {
        val x = stems(a).toSet(); val y = stems(b).toSet()
        if (x.isEmpty() || y.isEmpty()) return 0f
        return (x intersect y).size.toFloat() / (x union y).size
    }

    /** Fraction of [claim]'s content stems that appear in [source], 0..1. */
    fun coverage(claim: String, source: String): Float {
        val c = stems(claim).toSet(); if (c.isEmpty()) return 0f
        val s = stems(source).toSet()
        return (c intersect s).size.toFloat() / c.size
    }

    /** Splits an utterance into sentences (handles the Devanagari danda). */
    fun sentences(s: String): List<String> =
        s.split(Regex("""(?<=[.!?।])\s+""")).map { it.trim() }.filter { it.isNotEmpty() }

    fun clip(s: String, max: Int = 140): String = if (s.length <= max) s else s.take(max - 1).trimEnd() + "…"
}
