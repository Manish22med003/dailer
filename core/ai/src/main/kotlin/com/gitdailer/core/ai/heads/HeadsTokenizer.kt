package com.gitdailer.core.ai.heads

import org.json.JSONObject
import java.text.BreakIterator
import java.util.Base64

/** One token: its id and the [start, end) characters of the original text it covers (start == end for none). */
data class HeadsToken(val id: Int, val piece: String, val start: Int, val end: Int)

/**
 * The shipped `tokenizer.json` (SentencePiece Unigram) in plain Kotlin, the same as Hugging Face `tokenizers` does it:
 * Precompiled charsmap normaliser, runs of spaces to one, Metaspace ("▁", prefix space), Unigram Viterbi, `<s> … </s>`.
 * Checked against the Python tokenizer on generated questions (HeadsGoldenTest).
 */
class HeadsTokenizer private constructor(
    private val charsmap: CharsMap?,
    private val pieces: HashMap<String, Int>,
    private val scores: FloatArray,
    private val maxPieceLen: Int,
    private val unkId: Int,
    private val bosId: Int,
    private val eosId: Int,
) {
    private val unkScore: Double = (scores.minOrNull()?.toDouble() ?: 0.0) - 10.0

    /** Token ids with `<s>` and `</s>`; longer inputs keep the first maxLen-1 tokens and end with `</s>` (as common.encode). */
    fun encode(text: String, maxLen: Int): List<HeadsToken> {
        val norm = normalise(text)
        val out = ArrayList<HeadsToken>()
        out += HeadsToken(bosId, "<s>", 0, 0)
        // Metaspace: spaces become ▁, one ▁ in front, split so every word starts with ▁.
        val chars = StringBuilder(); val starts = ArrayList<Int>(); val ends = ArrayList<Int>()
        if (norm.isEmpty() || norm.text[0] != ' ') { chars.append(SPACE); starts += 0; ends += 0 }
        for (i in norm.text.indices) {
            val c = norm.text[i]
            chars.append(if (c == ' ') SPACE else c); starts += norm.starts[i]; ends += norm.ends[i]
        }
        var wordStart = 0
        for (i in 1..chars.length) {
            if (i == chars.length || chars[i] == SPACE) {
                if (i > wordStart) unigram(chars, wordStart, i, starts, ends, out)
                wordStart = i
            }
        }
        out += HeadsToken(eosId, "</s>", 0, 0)
        if (out.size > maxLen) {
            val kept = out.subList(0, maxLen - 1).toMutableList()
            kept += HeadsToken(eosId, "</s>", 0, 0)
            return kept
        }
        return out
    }

    private fun unigram(s: CharSequence, from: Int, to: Int, starts: List<Int>, ends: List<Int>, out: MutableList<HeadsToken>) {
        val n = to - from
        val best = DoubleArray(n + 1) { Double.NEGATIVE_INFINITY }
        val startAt = IntArray(n + 1) { -1 }
        val idAt = IntArray(n + 1) { -1 }
        best[0] = 0.0
        var pos = 0
        while (pos < n) {
            if (pos > 0 && startAt[pos] < 0) { pos++; continue }
            val here = best[pos]
            val cpLen = Character.charCount(Character.codePointAt(s, from + pos))
            var single = false
            var len = 1
            while (len <= maxPieceLen && pos + len <= n) {
                val id = pieces[s.subSequence(from + pos, from + pos + len).toString()]
                if (id != null) {
                    val cand = scores[id] + here
                    if (startAt[pos + len] < 0 || cand > best[pos + len]) { best[pos + len] = cand; startAt[pos + len] = pos; idAt[pos + len] = id }
                    if (len == cpLen) single = true
                }
                len++
            }
            if (!single) {
                val t = pos + cpLen
                val cand = unkScore + here
                if (startAt[t] < 0 || cand > best[t]) { best[t] = cand; startAt[t] = pos; idAt[t] = unkId }
            }
            pos += cpLen
        }
        val found = ArrayList<IntArray>()
        var e = n
        while (e > 0) { val b = startAt[e]; found += intArrayOf(b, e, idAt[e]); e = b }
        found.reverse()
        // fuse_unk: consecutive unknown pieces become one
        val fused = ArrayList<IntArray>()
        for (f in found) {
            val last = fused.lastOrNull()
            if (last != null && last[2] == unkId && f[2] == unkId) last[1] = f[1] else fused += f
        }
        for ((a, b, id) in fused) {
            var st = Int.MAX_VALUE; var en = -1
            for (k in from + a until from + b) if (ends[k] > starts[k]) { st = minOf(st, starts[k]); en = maxOf(en, ends[k]) }
            if (en < 0) { st = starts[from + a]; en = st }
            out += HeadsToken(id, s.subSequence(from + a, from + b).toString(), st, en)
        }
    }

    /** Normalised text and, per output char, the original range it came from. */
    private class Normalised(val text: String, val starts: IntArray, val ends: IntArray) { fun isEmpty() = text.isEmpty() }

    private fun normalise(input: String): Normalised {
        val sb = StringBuilder(); val st = ArrayList<Int>(); val en = ArrayList<Int>()
        fun put(piece: CharSequence, a: Int, b: Int) { for (c in piece) { sb.append(c); st += a; en += b } }
        val bi = BreakIterator.getCharacterInstance().apply { setText(input) }
        var a = bi.first(); var b = bi.next()
        while (b != BreakIterator.DONE) {
            val g = input.substring(a, b)
            val whole = if (g.toByteArray().size < 6) charsmap?.transform(g) else null
            if (whole != null) put(whole, a, b)
            else {
                var i = 0
                while (i < g.length) {
                    val cl = Character.charCount(g.codePointAt(i))
                    val part = g.substring(i, i + cl)
                    val t = charsmap?.transform(part)
                    if (t != null) put(t, a + i, a + i + cl) else for (k in 0 until cl) { sb.append(part[k]); st += a + i; en += a + i + cl }
                    i += cl
                }
            }
            a = b; b = bi.next()
        }
        // Replace " {2,}" with " ": keep the first space's range.
        val out = StringBuilder(); val os = ArrayList<Int>(); val oe = ArrayList<Int>()
        for (i in sb.indices) {
            if (sb[i] == ' ' && i > 0 && sb[i - 1] == ' ') continue
            out.append(sb[i]); os += st[i]; oe += en[i]
        }
        return Normalised(out.toString(), os.toIntArray(), oe.toIntArray())
    }

    /** sentencepiece's precompiled normaliser: a Darts double-array trie over UTF-8 bytes and a blob of replacements. */
    private class CharsMap(bytes: ByteArray) {
        private val units: IntArray
        private val normalized: ByteArray

        init {
            val trieSize = le32(bytes, 0)
            units = IntArray(trieSize / 4) { le32(bytes, 4 + it * 4) }
            normalized = bytes.copyOfRange(4 + trieSize, bytes.size)
        }

        fun transform(chunk: String): String? {
            val key = chunk.toByteArray(Charsets.UTF_8)
            var node = 0
            var unit = units[node]
            node = node xor offset(unit)
            for (byte in key) {
                val c = byte.toInt() and 0xFF
                node = node xor c
                if (node !in units.indices) return null
                unit = units[node]
                if (label(unit) != c) return null
                node = node xor offset(unit)
                if (hasLeaf(unit)) {
                    // the shortest key that is a prefix of the chunk, as spm_precompiled takes results[0]
                    val idx = value(units[node])
                    var end = idx
                    while (end < normalized.size && normalized[end] != 0.toByte()) end++
                    return String(normalized, idx, end - idx, Charsets.UTF_8)
                }
            }
            return null
        }

        private fun hasLeaf(u: Int) = (u ushr 8) and 1 == 1
        private fun value(u: Int) = u and 0x7FFFFFFF
        private fun label(u: Int) = u and (0x80000000.toInt() or 0xFF)
        private fun offset(u: Int) = (u ushr 10) shl ((u and (1 shl 9)) ushr 6)

        private companion object {
            fun le32(b: ByteArray, at: Int) = (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8) or
                ((b[at + 2].toInt() and 0xFF) shl 16) or ((b[at + 3].toInt() and 0xFF) shl 24)
        }
    }

    companion object {
        private const val SPACE = '\u2581'

        /** Reads the shipped tokenizer.json. Throws if it is not the expected kind (the model is then not used). */
        fun fromJson(json: String): HeadsTokenizer {
            val root = JSONObject(json)
            val model = root.getJSONObject("model")
            require(model.getString("type") == "Unigram") { "not a Unigram tokenizer" }
            val vocab = model.getJSONArray("vocab")
            val pieces = HashMap<String, Int>(vocab.length() * 2)
            val scores = FloatArray(vocab.length())
            var maxLen = 1
            for (i in 0 until vocab.length()) {
                val e = vocab.getJSONArray(i)
                val p = e.getString(0)
                pieces.putIfAbsent(p, i); scores[i] = e.getDouble(1).toFloat()
                maxLen = maxOf(maxLen, p.length)
            }
            var charsmap: CharsMap? = null
            root.optJSONObject("normalizer")?.let { n ->
                val list = if (n.optString("type") == "Sequence") n.getJSONArray("normalizers") else org.json.JSONArray().put(n)
                for (i in 0 until list.length()) {
                    val x = list.getJSONObject(i)
                    if (x.optString("type") == "Precompiled") charsmap = CharsMap(Base64.getDecoder().decode(x.getString("precompiled_charsmap")))
                }
            }
            fun special(name: String) = pieces[name] ?: error("missing $name")
            return HeadsTokenizer(charsmap, pieces, scores, maxLen, model.optInt("unk_id", special("<unk>")), special("<s>"), special("</s>"))
        }
    }
}
