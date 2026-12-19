package com.gitdailer.core.ai.heads

import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HeadsManifestTest {
    @get:Rule val tmp = TemporaryFolder()

    private val sha = "a".repeat(64)
    private fun file(name: String, url: String = "https://models.giantrock.org/dailer/r2/$name", hash: String = sha) =
        """{"name":"$name","url":"$url","size":10,"sha256":"$hash"}"""
    private fun manifest(files: List<String>, min: String = "11", version: String = "2026.12.19") =
        """{"version":"$version","files":[${files.joinToString(",")}],"min_app_version":$min}"""
    private val all = listOf("model_int8.onnx", "tokenizer.json", "run.json", "calibration.json").map { file(it) }

    @Test fun parsesTheDocumentedShape() {
        val m = HeadsManifest.parse(manifest(all))!!
        assertThat(m.version).isEqualTo("2026.12.19")
        assertThat(m.files.map { it.name }).containsExactly("model_int8.onnx", "tokenizer.json", "run.json", "calibration.json")
        assertThat(m.minAppVersion).isEqualTo("11")
    }

    @Test fun rejectsUnsafeOrIncompleteManifests() {
        assertThat(HeadsManifest.parse(manifest(all.drop(1)))).isNull()
        assertThat(HeadsManifest.parse(manifest(all + file("x.bin", url = "http://example.com/x")))).isNull()
        assertThat(HeadsManifest.parse(manifest(all + file("y.bin", hash = "xyz")))).isNull()
        assertThat(HeadsManifest.parse(manifest(all + file("../evil")))).isNull()
        assertThat(HeadsManifest.parse(manifest(all + all.first()))).isNull()
        assertThat(HeadsManifest.parse(manifest(all, version = "../1"))).isNull()
        assertThat(HeadsManifest.parse("not json")).isNull()
    }

    @Test fun minAppVersionIsACodeOrAName() {
        assertThat(HeadsManifest.parse(manifest(all, min = "11"))!!.supportsApp(11, "1.5.0")).isTrue()
        assertThat(HeadsManifest.parse(manifest(all, min = "12"))!!.supportsApp(11, "1.5.0")).isFalse()
        assertThat(HeadsManifest.parse(manifest(all, min = "\"1.5.0\""))!!.supportsApp(11, "1.5.0")).isTrue()
        assertThat(HeadsManifest.parse(manifest(all, min = "\"1.10.0\""))!!.supportsApp(11, "1.9.3")).isFalse()
        assertThat(HeadsManifest.parse(manifest(all, min = "null"))!!.supportsApp(1, "0.1")).isTrue()
    }

    @Test fun onlyNewerVersionsReplaceTheInstalledOne() {
        val m = HeadsManifest.parse(manifest(all, version = "2026.12.19"))!!
        assertThat(m.isNewerThan(null)).isTrue()
        assertThat(m.isNewerThan("2026.12.2")).isTrue()
        assertThat(m.isNewerThan("2026.12.19")).isFalse()
        assertThat(m.isNewerThan("2027.1.1")).isFalse()
    }

    @Test fun verifyChecksSizeAndHash() {
        val f = tmp.newFile("model_int8.onnx").apply { writeText("0123456789") }
        val good = HeadsFile(f.name, "https://x/y", 10, HeadsManifest.sha256(f))
        assertThat(HeadsManifest.verify(f, good)).isTrue()
        assertThat(HeadsManifest.verify(f, good.copy(size = 11))).isFalse()
        assertThat(HeadsManifest.verify(f, good.copy(sha256 = sha))).isFalse()
    }
}
