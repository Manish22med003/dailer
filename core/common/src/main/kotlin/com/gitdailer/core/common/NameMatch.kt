package com.gitdailer.core.common

import java.text.Normalizer

/**
 * Text search on names, shared by Contacts and Recents. Case- and accent-insensitive.
 * A name matches when it contains the whole query (the old rule), or when every word of the query starts a
 * word of the name, in any order: "syk amit" finds "SYK AO Amit kumar".
 */
object NameMatch {
    private val marks = Regex("\\p{M}+")
    private val separators = Regex("[^\\p{L}\\p{N}]+")

    fun normalize(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD).replace(marks, "").lowercase()

    fun words(s: String): List<String> = normalize(s).split(separators).filter { it.isNotEmpty() }

    fun matches(name: String, query: String): Boolean {
        val q = normalize(query.trim())
        if (q.isEmpty()) return true
        val n = normalize(name)
        if (n.contains(q)) return true
        val qWords = q.split(separators).filter { it.isNotEmpty() }
        if (qWords.isEmpty()) return false
        val nWords = n.split(separators).filter { it.isNotEmpty() }
        return qWords.all { w -> nWords.any { it.startsWith(w) } }
    }
}
