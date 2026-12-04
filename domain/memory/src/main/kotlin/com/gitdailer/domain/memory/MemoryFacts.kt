package com.gitdailer.domain.memory

/** A suggestion for long-term contact memory, always with its source. Never confirmed automatically. */
data class FactSuggestion(val text: String, val segmentIdx: Int, val startMs: Long, val confidence: Float)

/**
 * Proposes facts worth remembering about a contact ("birthday is on 12 March", "moved to Pune",
 * "prefers WhatsApp"). Only things the contact said about themselves are proposed, they stay
 * "suggested" until the user confirms, and low-confidence speech is skipped entirely.
 */
object MemoryFacts {
    private val PATTERNS = listOf(
        Regex("""\b(my|mera|meri)\s+(birthday|anniversary|janamdin|shaadi)\b"""),
        Regex("""\b(i work at|i work for|i joined|i've joined|i am working|main .* mein kaam|my company|meri company|my office)\b"""),
        Regex("""\b(i live in|i moved to|i'm moving to|we moved to|shift ho|shifting to|i stay in|main .* mein rehta|main .* mein rehti)\b"""),
        Regex("""\b(my (wife|husband|son|daughter|mother|father|mom|dad|brother|sister|kids?|children|boss|manager))\b"""),
        Regex("""\b(i prefer|i like|i don't like|i hate|i'm allergic|allergic to|i'm vegetarian|i am vegetarian|i don't eat|mujhe pasand)\b"""),
        Regex("""\b(call me (on|at|after|before)|whatsapp me|email me|best time to (call|reach)|don't call (me )?(on|after|before))\b"""),
        Regex("""\b(my (new )?(number|email|address) is)\b"""),
    )

    fun suggest(segments: List<Segment>, contactSpeaker: Int?): List<FactSuggestion> {
        if (contactSpeaker == null) return emptyList()
        return segments.filter { it.speaker == contactSpeaker && (it.confidence ?: 1f) >= UNCERTAIN_BELOW }.flatMap { seg ->
            Text.sentences(seg.text).filter { s -> val n = Text.normalize(s); PATTERNS.any { it.containsMatchIn(n) } && !n.trimEnd().endsWith("?") }
                .map { FactSuggestion(Text.clip(it, 160), seg.idx, seg.startMs, seg.confidence ?: 0.75f) }
        }.distinctBy { Text.dedupeKey(it.text, null) }
    }
}
