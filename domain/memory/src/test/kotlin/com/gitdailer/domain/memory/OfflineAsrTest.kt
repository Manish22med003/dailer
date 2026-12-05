package com.gitdailer.domain.memory

import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OfflineAsrTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun catalogIsPinnedAndUnique() {
        val m = OfflineModelCatalog.MODELS
        assertThat(m.map { it.id }.toSet()).hasSize(m.size)
        m.forEach {
            assertThat(it.sha256).matches("[0-9a-f]{64}")
            assertThat(it.url).startsWith("https://${OfflineModelCatalog.SOURCE_HOST}/")
            assertThat(it.url).endsWith("${it.folder}.zip")
            assertThat(it.zipBytes).isGreaterThan(1_000_000)
            assertThat(it.unpackedBytes).isGreaterThan(it.zipBytes)
        }
    }

    @Test fun languageChoiceNeverCrossesLanguages() {
        val all = OfflineModelCatalog.MODELS.map { it.id }.toSet()
        assertThat(OfflineModelCatalog.forLanguage("en-IN", "en-US", all)?.id).isEqualTo("en-in")
        assertThat(OfflineModelCatalog.forLanguage("hi-IN", "en-IN", all)?.id).isEqualTo("hi")
        assertThat(OfflineModelCatalog.forLanguage("en-GB", "en-IN", all)?.id).isEqualTo("en-us")
        assertThat(OfflineModelCatalog.forLanguage(null, "te_IN", all)?.id).isEqualTo("te")
        // Same language, different region: falls back within the language.
        assertThat(OfflineModelCatalog.forLanguage("en-AU", "hi-IN", setOf("en-in"))?.id).isEqualTo("en-in")
        // A Hindi recording is never run through an English model.
        assertThat(OfflineModelCatalog.forLanguage("hi-IN", "en-IN", setOf("en-in", "en-us"))).isNull()
        assertThat(OfflineModelCatalog.forLanguage("en-IN", "en-IN", emptySet())).isNull()
    }

    @Test fun parsesVoskResultWithWords() {
        val r = VoskJson.parse("""{"result":[{"conf":1.0,"end":1.02,"start":0.6,"word":"send"},{"conf":0.5,"end":1.4,"start":1.05,"word":"quote"}],"text":"send quote"}""")!!
        assertThat(r.text).isEqualTo("send quote")
        assertThat(r.confidence).isWithin(0.001f).of(0.75f)
        assertThat(r.words[1].startSec).isWithin(0.001f).of(1.05f)
    }

    @Test fun emptyAndMalformedResultsAreNoSpeech() {
        assertThat(VoskJson.parse("""{"text":""}""")).isNull()
        assertThat(VoskJson.parse("""{"partial":"hel"}""")).isNull()
        assertThat(VoskJson.parse("not json")).isNull()
        assertThat(VoskJson.parse(null)).isNull()
        // Without word timing (setWords off) the text still counts, with unknown confidence.
        assertThat(VoskJson.parse("""{"text":"kal milte hain"}""")!!.confidence).isNull()
    }

    @Test fun mergesPiecesOfOneUtterance() {
        val a = VoskJson.parse("""{"result":[{"conf":1.0,"end":1,"start":0,"word":"main"}],"text":"main"}""")!!
        val b = VoskJson.parse("""{"result":[{"conf":0.6,"end":2,"start":1.5,"word":"kal"},{"conf":0.8,"end":2.5,"start":2.1,"word":"bhejunga"}],"text":"kal bhejunga"}""")!!
        val m = VoskJson.merge(listOf(a, b))!!
        assertThat(m.text).isEqualTo("main kal bhejunga")
        assertThat(m.confidence).isWithin(0.001f).of(0.8f)
        assertThat(VoskJson.merge(emptyList())).isNull()
    }

    @Test fun unzipRejectsEscapes() {
        val root = tmp.newFolder("model")
        val strip = "vosk-model-small-hi-0.22"
        assertThat(SafeUnzip.target(root, "$strip/am/final.mdl", strip)!!.path).endsWith("model/am/final.mdl")
        assertThat(SafeUnzip.target(root, "$strip/", strip)).isNull()
        assertThat(SafeUnzip.target(root, "$strip/../../evil.so", strip)).isNull()
        assertThat(SafeUnzip.target(root, "/etc/passwd", strip)).isNull()
        assertThat(SafeUnzip.target(root, "other/am/final.mdl", strip)).isNull()
        assertThat(SafeUnzip.target(root, "$strip\\..\\x", strip)).isNull()
    }
}
