package com.gitdailer.data.local.replies

import android.content.res.AssetManager
import com.gitdailer.core.model.ReplyGender
import com.gitdailer.core.model.ReplyLanguage
import org.json.JSONArray

/**
 * The reply texts in every language, shipped as the asset `reply_bank.json` (the same file the reply model is
 * trained on, never retyped). Each entry has `kind`, `lang` (en / hinglish / hi), `gender` (`any` = English,
 * `neutral`, `male`, `female`), `needs_time` and `text`; `{time}` is filled in by code.
 */
class ReplyBank(val entries: List<Entry>) {
    data class Entry(val id: String, val kind: String, val lang: String, val gender: String, val needsTime: Boolean, val text: String) {
        /** 1 or 2: the `_1` / `_2` text of a kind ("hinglish_driving_1_f" = 1). */
        val variant: Int get() = id.removeSuffix("_m").removeSuffix("_f").substringAfterLast('_').toIntOrNull() ?: 0
    }

    /**
     * The text of [kind] in [lang] for the speaker's [gender]: the male or female form first, the neutral form
     * only if that is missing. Never two forms of one reply. Null when the bank has no such text.
     */
    fun text(kind: SmartReply.Kind, variant: Int, lang: ReplyLanguage, gender: ReplyGender): String? {
        val candidates = entries.filter { it.kind == kind.name && it.lang == lang.wire && it.variant == variant && genderOk(it.gender, gender) }
        return (candidates.firstOrNull { it.gender == gender.wire && gender != ReplyGender.NEUTRAL }
            ?: candidates.firstOrNull { it.gender == "neutral" || it.gender == "any" })?.text
    }

    companion object {
        val EMPTY = ReplyBank(emptyList())
        const val ASSET = "reply_bank.json"

        /** Same rule as `gender_ok()` in the training code. */
        fun genderOk(replyGender: String, setting: ReplyGender): Boolean =
            replyGender == "any" || replyGender == "neutral" || replyGender == setting.wire

        fun parse(json: String): ReplyBank {
            val arr = JSONArray(json)
            return ReplyBank((0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Entry(o.getString("id"), o.getString("kind"), o.getString("lang"), o.getString("gender"), o.optBoolean("needs_time"), o.getString("text"))
            })
        }

        @Volatile private var cached: ReplyBank? = null

        /** Reads the bank once; an unreadable bank is empty, so replies fall back to English. */
        fun load(assets: AssetManager): ReplyBank = cached ?: runCatching {
            parse(assets.open(ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() })
        }.getOrDefault(EMPTY).also { if (it.entries.isNotEmpty()) cached = it }
    }
}
