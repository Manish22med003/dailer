package com.gitdailer.data.local.notes

/** One stretch of speech between pauses, attributed to the user or the other person. */
data class MinutesTurn(val text: String, val mine: Boolean)

/** Minutes of a call made from a recording: summary, action items and who said what. */
data class Minutes(
    val turns: List<MinutesTurn>,
    val summary: String? = null,
    val actions: List<String> = emptyList(),
    /** True when speakers were guessed (pauses + AI), so the UI says so and lets the user fix them. */
    val speakersGuessed: Boolean = true,
)

object CallMinutes {
    /** Without AI: alternate speakers, starting with whoever usually speaks first (the one who answers). */
    fun alternate(segments: List<String>, youSpeakFirst: Boolean): List<MinutesTurn> =
        segments.map { it.trim() }.filter { it.isNotEmpty() }.mapIndexed { i, t -> MinutesTurn(t, mine = (i % 2 == 0) == youSpeakFirst) }

    fun speakersPrompt(name: String, segments: List<String>): String = buildString {
        appendLine("These numbered lines are a phone call between the user (\"me\") and $name (\"them\"), in order.")
        appendLine("For every line, answer on its own line: number: me   or   number: them")
        segments.take(80).forEachIndexed { i, s -> appendLine("${i + 1}. ${s.take(200)}") }
    }

    /** Applies "3: me" / "4: them" answers; lines the model skipped keep their fallback speaker. */
    fun applySpeakers(raw: String?, fallback: List<MinutesTurn>): List<MinutesTurn> {
        if (raw.isNullOrBlank()) return fallback
        val map = HashMap<Int, Boolean>()
        Regex("""(?m)^\s*(\d{1,3})\s*[:.)-]\s*(me|them|user|$|.*)""", RegexOption.IGNORE_CASE).findAll(raw).forEach { m ->
            val who = m.groupValues[2].trim().lowercase()
            val n = m.groupValues[1].toInt() - 1
            when {
                who.startsWith("me") || who.startsWith("user") -> map[n] = true
                who.startsWith("them") -> map[n] = false
            }
        }
        return fallback.mapIndexed { i, t -> map[i]?.let { t.copy(mine = it) } ?: t }
    }

    fun summaryPrompt(name: String, turns: List<MinutesTurn>): String = buildString {
        appendLine("Here is a phone call between the user and $name.")
        appendLine("Write a summary in 2 or 3 sentences. Then list each action item or promise on its own line starting with \"- \".")
        appendLine("Use only what was said. Do not invent anything.")
        turns.take(120).forEach { appendLine((if (it.mine) "Me: " else "$name: ") + it.text.take(300)) }
    }

    /** Splits the model's answer into summary text and "- " action lines. */
    fun parseSummary(raw: String?): Pair<String?, List<String>> {
        if (raw.isNullOrBlank()) return null to emptyList()
        val lines = raw.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.contains("http", true) && !it.contains('{') }
        val actions = lines.filter { it.startsWith("- ") || it.startsWith("* ") || it.startsWith("• ") }
            .map { it.drop(2).trim().replaceFirstChar { c -> c.uppercase() } }.filter { it.length in 3..140 }.distinct().take(8)
        val summary = lines.filterNot { it.startsWith("- ") || it.startsWith("* ") || it.startsWith("• ") }
            .filterNot { it.endsWith(":") && it.length < 30 }
            .joinToString(" ").replace(Regex("^(summary|minutes)\\s*:\\s*", RegexOption.IGNORE_CASE), "").trim()
        return summary.takeIf { it.length in 10..900 } to actions
    }

    /** The private note saved for the contact. */
    fun noteText(name: String, dateLabel: String, m: Minutes): String = buildString {
        appendLine("Call minutes · $dateLabel")
        m.summary?.let { appendLine(); appendLine(it) }
        if (m.actions.isNotEmpty()) {
            appendLine(); appendLine("Action items:")
            m.actions.forEach { appendLine("• $it") }
        }
        if (m.turns.isNotEmpty()) {
            appendLine(); appendLine(if (m.speakersGuessed) "Transcript (speakers guessed):" else "Transcript:")
            m.turns.forEach { appendLine((if (it.mine) "You: " else "$name: ") + it.text) }
        }
    }.trim().take(20_000)
}
