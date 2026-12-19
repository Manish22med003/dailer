package com.gitdailer.core.ai.heads

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.math.abs

/**
 * The Kotlin port against the Python reference (ml/dailer-heads/reference) on 206 generated questions in English, Hinglish
 * and Hindi: same token ids, same code readers, and the same final answer from the same model scores.
 */
@RunWith(RobolectricTestRunner::class)
class HeadsGoldenTest {
    private fun res(name: String) = javaClass.classLoader!!.getResourceAsStream("heads/$name")!!.readBytes().toString(Charsets.UTF_8)
    private val golden = JSONObject(res("golden.json"))
    private val rows = golden.getJSONArray("rows").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
    private val names = golden.getJSONArray("names").let { a -> (0 until a.length()).map { a.getString(it) } }
    private val tokenizer = HeadsTokenizer.fromJson(res("tokenizer.json"))

    private fun JSONArray.doubles() = DoubleArray(length()) { getDouble(it) }
    private fun Any?.orNull() = if (this == null || this == JSONObject.NULL) null else this

    @Test fun coversAllThreeLanguages() {
        assertThat(rows.size).isAtLeast(200)
        assertThat(rows.map { it.getString("lang") }.toSet()).containsAtLeast("en", "hinglish", "hi")
    }

    @Test fun tokenIdsMatchPython() {
        val bad = rows.filter { r ->
            val want = r.getJSONArray("ids").let { a -> (0 until a.length()).map { a.getInt(it) } }
            tokenizer.encode(r.getString("text"), 64).map { it.id } != want
        }.map { it.getString("text") to tokenizer.encode(it.getString("text"), 64).map { t -> t.piece } }
        assertThat(bad).isEmpty()
    }

    @Test fun codeReadersMatchPython() {
        for (r in rows) {
            val t = r.getString("text")
            assertWithMessage(t).that(HeadsGuardrails.words(t)).isEqualTo(r.getString("words"))
            val p = r.opt("read_period").orNull() as JSONArray?
            assertWithMessage(t).that(HeadsGuardrails.readPeriod(t)).isEqualTo(p?.let { it.getString(0) to it.getInt(1) })
            assertWithMessage(t).that(HeadsGuardrails.readType(t)).isEqualTo(r.opt("read_type").orNull())
            assertWithMessage(t).that(HeadsGuardrails.readOutcome(t)).isEqualTo(r.opt("read_outcome").orNull())
            assertWithMessage(t).that(HeadsGuardrails.unsupportedFilter(t)).isEqualTo(r.opt("unsupported").orNull())
            val (durs, range) = HeadsGuardrails.readDurations(t)
            val wantD = r.getJSONArray("durations")
            assertWithMessage(t).that(durs.size).isEqualTo(wantD.length())
            durs.forEachIndexed { i, d ->
                val w = wantD.getJSONObject(i)
                assertWithMessage(t).that(d.minutes).isWithin(1e-9).of(w.getDouble("minutes"))
                assertWithMessage(t).that(d.direction).isEqualTo(w.opt("direction").orNull())
                assertWithMessage(t).that(d.number).isEqualTo(w.getString("number"))
            }
            val wantR = r.opt("range").orNull() as JSONArray?
            assertWithMessage(t).that(range?.toList()).isEqualTo(wantR?.let { listOf(it.getDouble(0), it.getDouble(1)) })
            assertWithMessage(t).that(HeadsGuardrails.findContact(t, names)?.first).isEqualTo(r.opt("find_contact").orNull())
        }
    }

    @Test fun decodedAnswerMatchesPython() {
        val temperature = golden.getDouble("temperature")
        for (r in rows) {
            val t = r.getString("text")
            val l = r.getJSONObject("logits")
            val tags = l.getJSONArray("tags").let { a -> (0 until a.length()).map { a.getJSONArray(it).doubles() } }
            val out = HeadsGuardrails.Outputs(l.getJSONArray("intent").doubles(), l.getJSONArray("period").doubles(), l.getJSONArray("type").doubles(), tags)
            val got = HeadsGuardrails.historyResult(t, out, tokenizer.encode(t, 64), names, temperature)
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
}
