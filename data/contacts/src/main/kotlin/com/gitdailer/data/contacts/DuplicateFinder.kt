package com.gitdailer.data.contacts

import com.gitdailer.core.model.ContactSummary
import java.text.Normalizer

/** A set of contacts that are probably the same person, with the reason. */
data class DuplicateGroup(val contacts: List<ContactSummary>, val reason: Reason) {
    enum class Reason { SAME_NUMBER, SAME_NAME }
}

/**
 * Finds likely duplicates by normalised phone number (last 9+ digits of the national number via
 * the provider's E.164 when present) and by normalised name. Pure logic; merging uses the
 * platform's reversible aggregation exceptions.
 */
object DuplicateFinder {
    fun find(contacts: List<ContactSummary>): List<DuplicateGroup> {
        val groups = ArrayList<DuplicateGroup>()
        val used = HashSet<Long>()
        val byNumber = HashMap<String, MutableList<ContactSummary>>()
        for (c in contacts) for (p in c.phones) {
            val key = numberKey(p.normalizedNumber ?: p.number) ?: continue
            val list = byNumber.getOrPut(key) { ArrayList() }
            if (list.none { it.id == c.id }) list += c
        }
        byNumber.values.filter { it.size > 1 }.forEach { list ->
            val fresh = list.filter { it.id !in used }
            if (fresh.size > 1) {
                groups += DuplicateGroup(fresh, DuplicateGroup.Reason.SAME_NUMBER)
                used += fresh.map { it.id }
            }
        }
        contacts.filter { it.id !in used }.groupBy { nameKey(it.displayName) }
            .filterKeys { it.length >= 3 }
            .values.filter { it.size > 1 }
            .forEach { groups += DuplicateGroup(it, DuplicateGroup.Reason.SAME_NAME) }
        return groups
    }

    internal fun numberKey(number: String): String? {
        val digits = number.filter { it.isDigit() }
        return if (digits.length < 7) null else digits.takeLast(9)
    }

    internal fun nameKey(name: String): String =
        Normalizer.normalize(name, Normalizer.Form.NFKD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase()
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
            .split(' ').sorted().joinToString(" ")
}
