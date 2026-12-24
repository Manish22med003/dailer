package com.gitdailer.core.ai.heads

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.math.abs

/**
 * The round 3+ reader against the Python reference (ml/dailer-heads/reference-r6) on the round 6 model: the same masked input,
 * the same token ids, and the same final answer from the same model scores. The layout comes from the shipped
 * model-r6/prepare.json, as on the phone. Rows: ml/dailer-heads/golden/gen_r6.py.
 */
@RunWith(RobolectricTestRunner::class)
class HeadsGoldenR6Test {
    private val model = File("../../ml/dailer-heads/model-r6")
    private val golden = JSONObject(javaClass.classLoader!!.getResourceAsStream("heads/golden_r6.json")!!.readBytes().toString(Charsets.UTF_8))
    private val rows = golden.getJSONArray("rows").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
    private val names = golden.getJSONArray("names").let { a -> (0 until a.length()).map { a.getString(it) } }
    private val spec = HeadsPrepare.parse(File(model, "prepare.json").readText()) { File(model, it).takeIf { f -> f.isFile }?.readText() }
    private val tokenizer = HeadsTokenizer.fromJson(File(model, "tokenizer.json").readText())

    private fun JSONArray.doubles() = DoubleArray(length()) { getDouble(it) }
    private fun Any?.orNull() = if (this == null || this == JSONObject.NULL) null else this

    @Test fun coversAllThreeLanguagesAndEveryMask() {
        assertThat(rows.size).isAtLeast(200)
        assertThat(rows.map { it.getString("lang") }.toSet()).containsAtLeast("en", "hinglish", "hi")
        for (mark in spec.masks.values) assertWithMessage(mark).that(rows.count { it.getString("model_text").contains(mark) }).isAtLeast(2)
    }

    @Test fun maskedInputMatchesPython() {
        for (r in rows) {
            val t = r.getString("text")
            val p = HeadsGuardrails.prepare(t, names, spec)
            assertWithMessage(t).that(p.modelText).isEqualTo(r.getString("model_text"))
            assertWithMessage(t).that(p.contact).isEqualTo(r.opt("contact").orNull())
        }
    }

    @Test fun tokenIdsMatchPython() {
        val bad = rows.filter { r ->
            val want = r.getJSONArray("ids").let { a -> (0 until a.length()).map { a.getInt(it) } }
            tokenizer.encode(r.getString("model_text"), spec.maxTokens).map { it.id } != want
        }.map { it.getString("model_text") }
        assertThat(bad).isEmpty()
    }

    @Test fun decodedAnswerMatchesPython() {
        val temperature = spec.temperature!!
        for (r in rows) {
            val t = r.getString("text")
            val l = r.getJSONObject("logits")
            val tags = l.getJSONArray("tags").let { a -> (0 until a.length()).map { a.getJSONArray(it).doubles() } }
            val heads = listOf("intent", "period", "direction", "outcome").associateWith { l.getJSONArray(it).doubles() }
            val prep = HeadsGuardrails.prepare(t, names, spec)
            val got = HeadsGuardrails.historyResult(t, prep, HeadsGuardrails.HeadOutputs(heads, tags), tokenizer.encode(prep.modelText, spec.maxTokens), names, spec, temperature)
            val want = r.getJSONObject("result")
            assertWithMessage(t).that(got.intent).isEqualTo(want.getString("intent"))
            assertWithMessage(t).that(got.why).isEqualTo(want.opt("why").orNull())
            assertWithMessage(t).that(abs(got.confidence - want.getDouble("confidence"))).isLessThan(1e-3)
            val q = want.opt("query").orNull() as JSONObject?
            if (q == null) { assertWithMessage(t).that(got.query).isNull(); continue }
            val g = got.query!!
            assertWithMessage(t).that(g.intent).isEqualTo(q.getString("intent"))
            assertWithMessage(t).that(g.period).isEqualTo(q.opt("period").orNull())
            assertWithMessage(t).that(g.offset).isEqualTo(q.getInt("offset"))
            assertWithMessage(t).that(g.person).isEqualTo(q.opt("person").orNull())
            assertWithMessage(t).that(g.type).isEqualTo(q.opt("type").orNull())
            assertWithMessage(t).that(g.minSeconds).isEqualTo((q.opt("min_seconds").orNull() as Number?)?.toLong())
            assertWithMessage(t).that(g.maxSeconds).isEqualTo((q.opt("max_seconds").orNull() as Number?)?.toLong())
        }
    }

    /** Round 6 spelling rules: Pandey = पांडे, Singh = सिंह. */
    @Test fun pandeyAndSinghMatchAcrossScripts() {
        val contacts = listOf("Suresh Pandey", "Priya Singh", "Rohan")
        assertThat(HeadsGuardrails.matchPerson("पांडे", contacts)).isEqualTo("Suresh Pandey")
        assertThat(HeadsGuardrails.matchPerson("सिंह", contacts)).isEqualTo("Priya Singh")
        assertThat(HeadsGuardrails.skeleton("Pandey", name = true)).isEqualTo(HeadsGuardrails.skeleton("पांडे"))
        assertThat(HeadsGuardrails.skeleton("Singh", name = true)).isEqualTo(HeadsGuardrails.skeleton("सिंह"))
        // Vijay and Shreya keep their y.
        assertThat(HeadsGuardrails.skeleton("Vijay", name = true)).isEqualTo("vjy")
    }
}
