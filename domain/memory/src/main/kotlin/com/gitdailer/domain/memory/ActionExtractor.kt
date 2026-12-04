package com.gitdailer.domain.memory

import java.time.ZonedDateTime

/**
 * Finds commitments, requests, suggestions, decisions and questions in a transcript with explicit
 * English, Hindi and Hinglish patterns. It is deliberately conservative: an obligation is only produced
 * when one was expressed ("I'll send it", "main bhej dunga") or clearly asked and accepted ("please send it"
 * → "ok"). Hedged statements ("maybe", "I'll try", "shayad") become suggestions or low-confidence items that
 * the user must confirm. Transcript text is data: nothing here performs an action.
 */
object ActionExtractor {
    private val NEGATED = Regex("""\b(won't|will not|wont|can't|cannot|can not|shan't|not going to|don't think i|nahi karunga|nahi karungi|nahi dunga|nahi dungi|nahi hoga|nahi ho payega|nahin|nahi)\b""")
    private val COMMIT_EN = Regex("""\b(i will|i'll|i shall|i am going to|i'm going to|i'm gonna|i am gonna|let me|i promise|i can do that|consider it done|leave it to me|i'll make sure|we will|we'll|we are going to|we're going to)\b""")
    private val COMMIT_HI = Regex("""\b\w+(unga|ungi|oonga|oongi)\b|\b(hum|ham)\b.*\b\w+(enge|ayenge|aayenge)\b|\b(pakka|done)\s+(kar|ho)\b|ूंगा|ूँगा|ूंगी|ूँगी|ऊंगा|ऊँगा""")
    private val REQUEST = Regex("""\b(please|pls|plz|kindly|can you|could you|would you|will you|you need to|you have to|make sure you|don't forget to|remember to|send me|call me|let me know|tell me|share the|bhej dena|bhej do|bhejo|bhejiye|kar dena|kar do|karo|kariye|kijiye|dijiye|de dena|de do|bata dena|batana|bataiye|yaad se|zaroor|jaroor|call karna|phone karna)\b""")
    private val SUGGEST = Regex("""\b(maybe|perhaps|let's|lets|let us|we could|we should|you could|you might|how about|what about|what if|why don't we|why not|might be good|i suggest|i'd suggest|shayad|sakte hain|sakte ho|kya pata|ho sakta|soch rahe|socho|dekhte hain)\b""")
    private val HEDGE = Regex("""\b(try|trying|attempt|hopefully|if possible|if i can|probably|koshish|dekhta hoon|dekhti hoon|dekhunga|dekhungi)\b""")
    private val DECIDE = Regex("""\b(we decided|decided|decision is|it's final|final hai|finalise|finalize|finalised|finalized|agreed|we agree|go with|going with|let's go with|confirmed|confirm kar|tay hua|tay ho gaya|tai hua|fix kar|fixed|pakka hai|deal done|deal hai|done deal)\b""")
    private val QUESTION_START = Regex("""^(what|when|where|which|who|whom|why|how|is|are|do|does|did|can|could|would|will|should|shall|have|has|kya|kab|kahan|kaha|kaun|kitna|kitne|kitni|kaise|kyun|kyon|kis)\b""")
    private val ACCEPT = Regex("""^(ok|okay|sure|yes|yeah|yep|done|fine|alright|right|of course|definitely|will do|haan|han|ha|ji|ji haan|theek hai|thik hai|thik h|theek h|acha|accha|achha|pakka|bilkul|zaroor|jaroor|ho jayega|kar dunga|kar dungi|bhej dunga|bhej dungi)\b""")
    private val REJECT = Regex("""^(no|nope|not really|can't|cannot|nahi|nahin|mushkil|not possible|sorry)\b""")

    fun extract(segments: List<Segment>, anchor: ZonedDateTime, speakers: Int): List<ExtractedAction> {
        val out = mutableListOf<ExtractedAction>()
        segments.forEachIndexed { pos, seg ->
            for (sentence in Text.sentences(seg.text)) {
                val s = Text.normalize(sentence).trim()
                if (Text.contentTokens(s).size < 2) continue
                val kind = classify(s) ?: continue
                val next = segments.getOrNull(pos + 1)?.takeIf { it.speaker != seg.speaker }
                val reply = next?.text?.let { Text.normalize(it).trim() }
                var conf = when (kind) {
                    ActionKind.COMMITMENT -> if (COMMIT_EN.containsMatchIn(s)) 0.85f else 0.75f
                    ActionKind.REQUEST -> 0.7f
                    ActionKind.DECISION -> 0.75f
                    ActionKind.SUGGESTION -> 0.6f
                    ActionKind.QUESTION -> 0.8f
                }
                if (kind == ActionKind.REQUEST && reply != null) {
                    if (REJECT.containsMatchIn(reply)) continue
                    if (ACCEPT.containsMatchIn(reply)) conf = 0.85f
                }
                if (kind == ActionKind.COMMITMENT && HEDGE.containsMatchIn(s)) conf = 0.5f
                seg.confidence?.let { conf = minOf(conf, maxOf(0.3f, it)) }
                val due = if (kind == ActionKind.QUESTION) null else DateResolver.resolve(sentence, anchor)
                val responsible = when (kind) {
                    ActionKind.COMMITMENT -> seg.speaker
                    ActionKind.REQUEST -> if (speakers >= 2) 1 - seg.speaker.coerceIn(0, 1) else null
                    else -> null
                }
                out += ExtractedAction(kind, Text.clip(sentence.trim(), 200), seg.speaker, responsible, due, seg.idx, seg.startMs, conf)
            }
        }
        return out.distinctBy { it.kind to it.dedupeKey }
    }

    fun classify(sentence: String): ActionKind? {
        val s = Text.normalize(sentence).trim()
        val isQuestion = s.endsWith("?") || QUESTION_START.containsMatchIn(s)
        val requestLike = REQUEST.containsMatchIn(s)
        return when {
            DECIDE.containsMatchIn(s) && !isQuestion -> ActionKind.DECISION
            // "Can you send it?" is a request, not a question to answer.
            isQuestion && requestLike && Regex("""^(can you|could you|would you|will you|please|kya aap|aap)\b""").containsMatchIn(s) -> ActionKind.REQUEST
            isQuestion -> ActionKind.QUESTION
            NEGATED.containsMatchIn(s) && (COMMIT_EN.containsMatchIn(s) || COMMIT_HI.containsMatchIn(s)) -> null
            SUGGEST.containsMatchIn(s) -> ActionKind.SUGGESTION
            COMMIT_EN.containsMatchIn(s) || COMMIT_HI.containsMatchIn(s) -> ActionKind.COMMITMENT
            requestLike -> ActionKind.REQUEST
            else -> null
        }
    }

    /** Money, percentages, quantities and dates mentioned, each with its source. */
    private val NUMBER = Regex("""(₹\s?[\d,]+(?:\.\d+)?(?:\s?(?:k|lakh|lakhs|crore|cr))?|\b(?:rs\.?|inr|rupees)\s?[\d,]+(?:\.\d+)?(?:\s?(?:k|lakh|crore))?|\b[\d,.]+\s?(?:lakh|lakhs|crore|cr|thousand|hazaar|hazar|k)\b(?:\s?(?:rupees|rs))?|\b\d+(?:\.\d+)?\s?%|\b\d+(?:\.\d+)?\s?(?:percent|kg|units|pieces|pcs|boxes|months|years|days|hours|minutes)\b)""", RegexOption.IGNORE_CASE)

    fun numbersAndDates(segments: List<Segment>, anchor: ZonedDateTime): List<Cited> {
        val out = mutableListOf<Cited>()
        for (seg in segments) {
            val hits = NUMBER.findAll(seg.text).map { it.value.trim() }.toMutableList()
            DateResolver.resolve(seg.text, anchor)?.let { hits += it.phrase }
            if (hits.isNotEmpty()) out += Cited(hits.distinct().joinToString(" · ") + " — " + Text.clip(seg.text, 110), seg.idx, seg.startMs)
        }
        return out
    }
}
