package com.gitdailer.data.calllog.stats

/**
 * Short texts the user can send or keep: each has a plain-code version that always works, and a prompt
 * the optional on-device AI may use to word it better. Callers show the AI label only on AI text.
 */
object AiWriter {
    private fun first(name: String?) = name?.trim()?.split(' ')?.firstOrNull()?.takeIf { it.isNotBlank() && it.none(Char::isDigit) }

    fun missedCall(name: String?): String = first(name)?.let { "Hi $it, sorry I missed your call. I'll call you back soon." }
        ?: "Sorry I missed your call. I'll call you back soon."

    /** For Hindi or Hinglish the model is also told which form the sender uses; English is unchanged. */
    fun missedCallPrompt(
        name: String?,
        language: com.gitdailer.core.model.ReplyLanguage = com.gitdailer.core.model.ReplyLanguage.ENGLISH,
        gender: com.gitdailer.core.model.ReplyGender = com.gitdailer.core.model.ReplyGender.NEUTRAL,
    ): String = """
        Write one short, friendly text message (under 25 words) to ${first(name) ?: "a caller"} saying sorry for missing their call
        and that you'll call back soon. No emojis, no quotes, no sign-off.
    """.trimIndent() + com.gitdailer.data.local.replies.SmartReplies.languageHint(language, gender)?.let { "\n$it" }.orEmpty()

    fun birthday(name: String?): String = first(name)?.let { "Happy birthday, $it! Wishing you a wonderful year ahead." }
        ?: "Happy birthday! Wishing you a wonderful year ahead."

    fun birthdayPrompt(name: String?): String = """
        Write one warm birthday text message (under 25 words) to ${first(name) ?: "a friend"}. One emoji at most, no quotes, no sign-off.
    """.trimIndent()

    /** Plain tidy-up: single spaces, capital at each sentence start, a full stop at the end. */
    fun tidy(text: String): String {
        val t = text.trim().replace(Regex("[ \\t]+"), " ").replace(Regex(" *\\n *"), "\n")
        if (t.isEmpty()) return t
        val sentences = Regex("(^|[.!?]\\s+|\\n)(\\p{Ll})").replace(t) { m -> m.groupValues[1] + m.groupValues[2].uppercase() }
            .replace(Regex("\\bi\\b"), "I")
        return if (sentences.last() in ".!?") sentences else "$sentences."
    }

    fun tidyPrompt(text: String): String = """
        Fix the spelling, grammar and punctuation of this note. Keep every fact, name, number and time exactly. Do not add anything.
        Reply with the corrected note only.
        Note: $text
    """.trimIndent()

    /** True when the text is mostly Devanagari (Hindi, Marathi…), so translation goes to English; otherwise to Hindi. */
    fun isDevanagari(text: String): Boolean {
        val letters = text.filter(Char::isLetter)
        return letters.isNotEmpty() && letters.count { it in 'ऀ'..'ॿ' } * 2 >= letters.length
    }

    /** The language a note should be translated into by default: the opposite of the one it is written in. */
    fun defaultTargetHindi(text: String): Boolean = !isDevanagari(text)

    fun translatePrompt(text: String, toHindi: Boolean = defaultTargetHindi(text)): String {
        val to = if (toHindi) "Hindi (Devanagari script)" else "English"
        return """
            Translate this note into $to. Keep names, numbers and times as they are. Reply with the translation only.
            Note: $text
        """.trimIndent()
    }

    /** One line for a list: the first sentence, cut to [max] characters. */
    fun oneLine(text: String?, max: Int = 90): String? {
        val t = text?.trim()?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotEmpty() } ?: return null
        val s = Regex("^(.+?[.!?])(\\s|$)").find(t)?.groupValues?.get(1) ?: t
        return if (s.length <= max) s else s.take(max - 1).trimEnd() + "…"
    }
}
