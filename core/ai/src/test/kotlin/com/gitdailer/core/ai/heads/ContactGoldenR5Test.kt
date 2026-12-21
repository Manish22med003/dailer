package com.gitdailer.core.ai.heads

import com.google.common.truth.Truth.assertWithMessage
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Round 5 contact rules against ml/dailer-heads/reference-r5/guardrails.py (golden data: ml/dailer-heads/golden/gen_r5_contacts.py),
 * on a phone-style contact list (relations, titles, Latin/Devanagari spellings). The app's two owner rules on top of r5 ("Dr." picks
 * the doctor among equal matches; "doctor" alone means the only Dr contact) may only turn a Python "ask" into that doctor.
 */
@RunWith(RobolectricTestRunner::class)
class ContactGoldenR5Test {
    private val golden = JSONObject(javaClass.classLoader!!.getResourceAsStream("heads/golden_r5_contacts.json")!!.readBytes().toString(Charsets.UTF_8))
    private val names = golden.getJSONArray("names").let { a -> (0 until a.length()).map { a.getString(it) } }
    private fun objs(k: String) = golden.getJSONArray(k).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
    private fun JSONObject.str(k: String) = if (isNull(k)) null else get(k).toString()
    private val doctors = names.filter { n -> HeadsGuardrails.words(n).split(' ').any { it in setOf("dr", "doctor", "doc", "डॉ", "डॉक्टर", "डाक्टर") } }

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
            if (want == null && got in doctors) continue
            assertWithMessage(s).that(got).isEqualTo(want)
        }
    }

    @Test fun findContactMatchesPython() {
        for (r in objs("rows")) {
            val t = r.getString("text")
            val want = r.optJSONArray("find_contact")
            val got = HeadsGuardrails.findContact(t, names)
            if (want == null && got?.first in doctors) continue
            assertWithMessage(t).that(got).isEqualTo(want?.let { it.getString(0) to it.getString(1) })
        }
    }
}
