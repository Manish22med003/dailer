package com.gitdailer.core.ai.heads

import org.json.JSONObject

/**
 * `prepare.json`, shipped next to a round 3+ model: how the question is laid out for the model and how its answer is read, as
 * data. A new round changes this file, not the app. The app knows a fixed set of building blocks by name (normalisers, readers
 * that fill a mask, decoders); a file that names one this app version does not have is refused, and the installed model stays.
 *
 * ```
 * { "prepare_version": 1,
 *   "heads_enabled": ["history"],
 *   "history": {
 *     "normalize": "words_v1", "max_tokens": 64,
 *     "masks": [{"token": "<per>", "reader": "contact"}, {"token": "<period>", "reader": "period"},
 *               {"token": "<range>", "reader": "duration_range"}, {"token": "<dur>", "reader": "duration"}],
 *     "decode": "direction_outcome_v1",
 *     "heads": {"intent": [...], "period": [...], "direction": [...], "outcome": [...], "tags": [...]},
 *     "common_words": "common_words.txt",
 *     "temperature": 1.96, "threshold": 0.5251 } }
 * ```
 * Unknown keys are ignored. temperature / threshold are optional: without them calibration.json "history" is used.
 * common_words is optional: a file in the model folder (listed in the manifest), one word per line, # for comments.
 */
data class HeadsPrepare(
    val enabled: Set<String>,
    val maxTokens: Int,
    /** reader name -> the mark written in its place; a reader that is not listed leaves its words in the text. */
    val masks: Map<String, String>,
    /** head (= model output) name -> its labels, in the model's order. */
    val heads: Map<String, List<String>>,
    val temperature: Double?,
    val threshold: Double?,
    /** Words never matched to a contact by a part of its name or by spelling alone: the file "common_words" names. */
    val commonWords: Set<String> = emptySet(),
) {
    val historyEnabled: Boolean get() = HISTORY in enabled

    companion object {
        const val FILE = "prepare.json"
        const val VERSION = 1
        const val HISTORY = "history"
        const val NORMALIZE = "words_v1"
        const val DECODE = "direction_outcome_v1"
        const val CONTACT = "contact"; const val PERIOD = "period"; const val RANGE = "duration_range"; const val DURATION = "duration"
        val READERS = setOf(CONTACT, PERIOD, RANGE, DURATION)
        /** The heads the "direction_outcome_v1" decoder reads. */
        val DECODE_HEADS = listOf("intent", "period", "direction", "outcome", "tags")
        private val TOKEN = Regex("<[a-z_]{1,16}>")
        private val PERIOD_LABEL = Regex("(NULL|DAY|WEEK|MONTH|YEAR):(0|-[0-9]{1,3})")

        /** Throws (with the reason) for a file this app version cannot follow exactly. */
        private val FILE_NAME = Regex("[A-Za-z0-9_-][A-Za-z0-9._-]{0,63}")

        /** One word per line; blank lines and lines starting with # are skipped (as guardrails.py reads it). */
        fun words(text: String): Set<String> = text.lines().filter { !it.startsWith("#") }.map { it.trim() }.filter { it.isNotEmpty() }.toSet()

        /** [file]: the text of a file in the model folder, or null when it is not there. */
        fun parse(json: String, file: (String) -> String? = { null }): HeadsPrepare {
            val o = JSONObject(json)
            check(o.getInt("prepare_version") == VERSION) { "prepare_version ${o.opt("prepare_version")} is not for this app" }
            val enabledArr = o.getJSONArray("heads_enabled")
            val enabled = (0 until enabledArr.length()).map { enabledArr.getString(it) }.toSet()
            val h = o.getJSONObject(HISTORY)
            check(h.getString("normalize") == NORMALIZE) { "unknown normalize" }
            check(h.getString("decode") == DECODE) { "unknown decode" }
            val maxTokens = h.getInt("max_tokens").also { check(it in 8..512) { "max_tokens" } }
            val masksArr = h.getJSONArray("masks")
            val masks = LinkedHashMap<String, String>()
            for (i in 0 until masksArr.length()) {
                val m = masksArr.getJSONObject(i)
                val reader = m.getString("reader"); val token = m.getString("token")
                check(reader in READERS) { "unknown reader $reader" }
                check(TOKEN.matches(token)) { "bad mask token" }
                check(masks.put(reader, token) == null) { "reader listed twice" }
            }
            check(masks.values.toSet().size == masks.size) { "one token for two readers" }
            val headsObj = h.getJSONObject("heads")
            val heads = DECODE_HEADS.associateWith { k ->
                val a = headsObj.getJSONArray(k)
                (0 until a.length()).map { a.getString(it) }.also { l -> check(l.size in 2..64 && l.toSet().size == l.size) { "labels of $k" } }
            }
            // The decoder reads labels by name, so their order and number may change; a name it cannot read may not.
            check(heads.getValue("period").all { PERIOD_LABEL.matches(it) }) { "period labels" }
            check(heads.getValue("direction").all { it in setOf("NULL", "INCOMING", "OUTGOING") }) { "direction labels" }
            check(heads.getValue("outcome").all { it in setOf("ANY", "MISSED", "REJECTED") }) { "outcome labels" }
            check(heads.getValue("tags").all { it == "O" || Regex("[BI]-(PER|MIN|MAX)").matches(it) }) { "tag labels" }
            val t = if (h.has("temperature")) h.getDouble("temperature").also { check(it > 0 && it.isFinite()) { "temperature" } } else null
            val th = if (h.has("threshold")) h.getDouble("threshold").also { check(it in 0.0..1.0) { "threshold" } } else null
            val common = if (h.has("common_words")) {
                val name = h.getString("common_words")
                check(FILE_NAME.matches(name)) { "common_words file name" }
                // Named but missing: the model was trained with it, so without it the contact reader would differ.
                words(checkNotNull(file(name)) { "$name is missing" })
            } else emptySet()
            return HeadsPrepare(enabled, maxTokens, masks, heads, t, th, common)
        }
    }
}
