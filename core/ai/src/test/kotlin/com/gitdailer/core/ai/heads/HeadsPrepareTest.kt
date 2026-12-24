package com.gitdailer.core.ai.heads

import com.google.common.truth.Truth.assertThat
import org.json.JSONObject
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** prepare.json: the model's input layout as data. What this app can follow is used; anything else is refused whole. */
@RunWith(RobolectricTestRunner::class)
class HeadsPrepareTest {
    private val dir = File("../../ml/dailer-heads/model-r6")
    private val shipped = File(dir, "prepare.json").readText()
    private val files: (String) -> String? = { File(dir, it).takeIf { f -> f.isFile }?.readText() }
    private fun edit(change: (JSONObject) -> Unit) = JSONObject(shipped).also(change).toString()

    @Test fun round6FileIsRead() {
        val p = HeadsPrepare.parse(shipped, files)
        assertThat(p.historyEnabled).isTrue()
        assertThat(p.maxTokens).isEqualTo(64)
        assertThat(p.masks).containsExactly("contact", "<per>", "period", "<period>", "duration_range", "<range>", "duration", "<dur>")
        assertThat(p.heads.keys).containsExactly("intent", "period", "direction", "outcome", "tags")
        assertThat(p.temperature).isEqualTo(1.96)
        assertThat(p.threshold).isEqualTo(0.5251)
    }

    @Test fun unknownKeysAreIgnored() {
        val p = HeadsPrepare.parse(file = files, json = edit { it.put("note", "anything"); it.getJSONObject("history").put("future_option", 3) })
        assertThat(p).isEqualTo(HeadsPrepare.parse(shipped, files))
    }

    @Test fun unknownVersionIsRefused() {
        assertThrows(IllegalStateException::class.java) { HeadsPrepare.parse(file = files, json = edit { it.put("prepare_version", 2) }) }
    }

    @Test fun aBuildingBlockThisAppDoesNotHaveIsRefused() {
        assertThrows(IllegalStateException::class.java) { HeadsPrepare.parse(file = files, json = edit { it.getJSONObject("history").put("normalize", "words_v2") }) }
        assertThrows(IllegalStateException::class.java) { HeadsPrepare.parse(file = files, json = edit { it.getJSONObject("history").put("decode", "something_new") }) }
        assertThrows(IllegalStateException::class.java) {
            HeadsPrepare.parse(file = files, json = edit { it.getJSONObject("history").getJSONArray("masks").put(JSONObject().put("token", "<place>").put("reader", "place")) })
        }
        assertThrows(IllegalStateException::class.java) {
            HeadsPrepare.parse(file = files, json = edit { it.getJSONObject("history").getJSONObject("heads").getJSONArray("direction").put("SIDEWAYS") })
        }
    }

    @Test fun aHeadThatIsNotEnabledDoesNotAnswer() {
        val p = HeadsPrepare.parse(file = files, json = edit { it.put("heads_enabled", org.json.JSONArray(listOf("reply"))) })
        assertThat(p.historyEnabled).isFalse()
    }

    @Test fun layoutFollowsTheFile() {
        val names = listOf("Rahul Sharma")
        val full = HeadsPrepare.parse(shipped, files)
        assertThat(HeadsGuardrails.prepare("calls from Rahul last week longer than 5 minutes", names, full).modelText)
            .isEqualTo("calls from <per> <period> longer than <dur>")
        // Another mark, and a reader left out: the same app follows the new layout.
        val other = HeadsPrepare.parse(file = files, json = edit { o ->
            val masks = o.getJSONObject("history").getJSONArray("masks")
            masks.getJSONObject(0).put("token", "<who>")
            masks.remove(1)
        })
        assertThat(HeadsGuardrails.prepare("calls from Rahul last week longer than 5 minutes", names, other).modelText)
            .isEqualTo("calls from <who> last week longer than <dur>")
    }

    @Test fun labelOrderMayChange() {
        // The decoder reads labels by name: a round that lists them in another order needs no new app.
        val p = HeadsPrepare.parse(file = files, json = edit { it.getJSONObject("history").getJSONObject("heads").put("outcome", org.json.JSONArray(listOf("REJECTED", "ANY", "MISSED"))) })
        assertThat(p.heads.getValue("outcome")).containsExactly("REJECTED", "ANY", "MISSED").inOrder()
    }

    @Test fun wordListComesFromTheModelFolder() {
        val p = HeadsPrepare.parse(shipped, files)
        assertThat(p.commonWords.size).isAtLeast(1500)
        assertThat(p.commonWords).containsAtLeast("aaj", "call")
        assertThat(p.commonWords.none { it.startsWith("#") || it.isBlank() }).isTrue()
        // Named but not in the folder: refused, so the installed model stays.
        assertThrows(IllegalStateException::class.java) { HeadsPrepare.parse(shipped) }
        assertThrows(IllegalStateException::class.java) { HeadsPrepare.parse(file = files, json = edit { it.getJSONObject("history").put("common_words", "../secret.txt") }) }
        // Not named: none (a model trained without one).
        assertThat(HeadsPrepare.parse(file = files, json = edit { it.getJSONObject("history").remove("common_words") }).commonWords).isEmpty()
    }

    @Test fun aCommonWordIsNotAContactByItsFirstName() {
        val names = listOf("Aaj Tak News", "Rahul Sharma")
        val p = HeadsPrepare.parse(shipped, files)
        assertThat(HeadsGuardrails.findContact("aaj kitni calls aayi", names, p.commonWords)).isNull()
        assertThat(HeadsGuardrails.findContact("aaj tak news ki call", names, p.commonWords)?.first).isEqualTo("Aaj Tak News") // the whole label still matches
        assertThat(HeadsGuardrails.findContact("rahul ki call", names, p.commonWords)?.first).isEqualTo("Rahul Sharma")
    }
}
