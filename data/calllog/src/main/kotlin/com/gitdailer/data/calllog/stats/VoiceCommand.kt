package com.gitdailer.data.calllog.stats

/**
 * What a spoken phrase asks for: "call Mom", "message Rahul", "open insights", or anything else as a
 * search ("missed calls yesterday"). English and common Hinglish ("Mom ko call karo"). Pure, so it is tested.
 */
sealed interface VoiceCommand {
    data class Call(val who: String) : VoiceCommand
    data class Message(val who: String) : VoiceCommand
    data object Insights : VoiceCommand
    data class Search(val text: String) : VoiceCommand

    companion object {
        private val call = Regex("""^(?:please\s+)?(?:call|phone|ring|dial)\s+(.+?)(?:\s+(?:now|please))?$""")
        private val hiCall = Regex("""^(.+?)\s+ko\s+(?:call|phone|fon)\s*(?:karo|kar do|lagao|kijiye)?$""")
        private val msg = Regex("""^(?:please\s+)?(?:message|text|sms|whatsapp)\s+(.+?)(?:\s+(?:now|please))?$""")

        fun parse(spoken: String): VoiceCommand {
            val t = spoken.trim().lowercase().replace(Regex("\\s+"), " ").trimEnd('.', '!', '?')
            if (t.isEmpty()) return Search("")
            if (Regex("""^(?:open|show)\s+(?:my\s+)?insights$""").matches(t) || t == "who should i call" || t == "who should i call today") return Insights
            call.find(t)?.let { return Call(it.groupValues[1].trim()) }
            hiCall.find(t)?.let { return Call(it.groupValues[1].trim()) }
            msg.find(t)?.let { return Message(it.groupValues[1].trim()) }
            return Search(spoken.trim())
        }

        /** The best contact name for [who] among [names]: exact, then starts-with, then a word match. */
        fun match(who: String, names: Collection<String>): String? {
            val w = who.lowercase()
            return names.firstOrNull { it.equals(who, true) }
                ?: names.firstOrNull { it.lowercase().startsWith(w) }
                ?: names.firstOrNull { n -> n.lowercase().split(' ').any { it == w } }
        }
    }
}
