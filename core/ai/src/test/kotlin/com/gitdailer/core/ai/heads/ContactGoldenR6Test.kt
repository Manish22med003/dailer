package com.gitdailer.core.ai.heads

import com.google.common.truth.Truth.assertWithMessage
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

import java.io.File

/**
 * The contact rules as a round 6 model uses them: reference-r6/guardrails.py with its common_words.txt present (golden data:
 * gen_r5_contacts.py run on reference-r6), against the app reading the same list from the model folder. Exact match: the doctor
 * rules are in the round 6 reference too.
 */
@RunWith(RobolectricTestRunner::class)
class ContactGoldenR6Test {
    private val golden = JSONObject(javaClass.classLoader!!.getResourceAsStream("heads/golden_r6_contacts.json")!!.readBytes().toString(Charsets.UTF_8))
    private val names = golden.getJSONArray("names").let { a -> (0 until a.length()).map { a.getString(it) } }
    private fun objs(k: String) = golden.getJSONArray(k).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
    private fun JSONObject.str(k: String) = if (isNull(k)) null else get(k).toString()
    private val common = HeadsPrepare.words(File("../../ml/dailer-heads/model-r6/common_words.txt").readText())

    @Test fun skeletonsMatchPython() {
        for (r in objs("skeletons")) {
            val w = r.getString("word")
            assertWithMessage(w).that(HeadsGuardrails.skeleton(w)).isEqualTo(r.getString("plain"))
            assertWithMessage(w).that(HeadsGuardrails.skeleton(w, name = true)).isEqualTo(r.getString("name"))
            assertWithMessage(w).that(HeadsGuardrails.lastVowel(w)).isEqualTo(r.getString("last_vowel"))
        }
    }

    @Test fun matchPersonMatchesPython() {
        for (r in objs("spans")) {
            val s = r.getString("span")
            val want = r.str("match_person")
            val got = HeadsGuardrails.matchPerson(s, names)
            assertWithMessage(s).that(got).isEqualTo(want)
        }
    }

    @Test fun findContactMatchesPython() {
        for (r in objs("rows")) {
            val t = r.getString("text")
            val want = r.optJSONArray("find_contact")
            val got = HeadsGuardrails.findContact(t, names, common)
            assertWithMessage(t).that(got).isEqualTo(want?.let { it.getString(0) to it.getString(1) })
        }
    }
}
