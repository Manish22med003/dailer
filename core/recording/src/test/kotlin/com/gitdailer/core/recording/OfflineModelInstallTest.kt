package com.gitdailer.core.recording

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.gitdailer.domain.memory.OfflineModel
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class OfflineModelInstallTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val manager = OfflineModelManager(context)

    private fun zip(entries: Map<String, String>): File {
        val f = File.createTempFile("model", ".zip", context.cacheDir)
        ZipOutputStream(f.outputStream()).use { z -> entries.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } }
        return f
    }
    private fun sha(f: File) = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }
    private fun model(f: File, sha: String = sha(f), size: Long = f.length()) =
        OfflineModel("test", listOf("xx"), "Test", "https://example.invalid/m.zip", size, sha, 1_000, "vosk-model-test")

    @Test fun verifiedZipUnpacksWithoutItsTopFolder() {
        val f = zip(mapOf("vosk-model-test/am/final.mdl" to "am", "vosk-model-test/conf/model.conf" to "conf"))
        assertThat(manager.install(model(f), f)).isTrue()
        assertThat(File(manager.dir("test"), "am/final.mdl").readText()).isEqualTo("am")
        assertThat(manager.isInstalled("test")).isTrue()
        manager.delete("test")
        assertThat(manager.isInstalled("test")).isFalse()
    }

    @Test fun wrongHashOrSizeIsNeverUnpacked() {
        val f = zip(mapOf("vosk-model-test/am/final.mdl" to "am"))
        assertThat(manager.install(model(f, sha = "0".repeat(64)), f)).isFalse()
        assertThat(manager.install(model(f, size = f.length() + 1), f)).isFalse()
        assertThat(manager.isInstalled("test")).isFalse()
    }

    @Test fun zipWithoutAcousticModelIsRejectedAndEscapesAreSkipped() {
        val f = zip(mapOf("vosk-model-test/../../evil.txt" to "x", "vosk-model-test/readme" to "r"))
        assertThat(manager.install(model(f), f)).isFalse()
        assertThat(manager.isInstalled("test")).isFalse()
        assertThat(File(manager.dir("test").parentFile!!.parentFile, "evil.txt").exists()).isFalse()
    }
}
