package com.gitdailer.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DiagnosticsReportTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun phoneNumbersNeverLeave() {
        val json = DiagnosticsReport.json("1.7.0", 34, "OnePlus MT2111", listOf("1 E call to +91 98765 43210 failed"))
        assertThat(json).doesNotContain("98765")
        assertThat(json).doesNotContain("43210")
        assertThat(json).startsWith("{\"app\":\"1.7.0\",\"android\":34,\"device\":\"OnePlus MT2111\",\"lines\":[")
    }

    @Test fun reportIsCapped() {
        val many = (1..500).map { "E " + "x".repeat(2_000) }
        val lines = DiagnosticsReport.lines(many)
        assertThat(lines).hasSize(DiagnosticsReport.MAX_LINES)
        assertThat(lines.all { it.length <= DiagnosticsReport.MAX_LINE }).isTrue()
    }

    @Test fun quotesAndNewLinesAreEscaped() {
        val json = DiagnosticsReport.json("1", 34, "d", listOf("a \"b\" \\ c\nd"))
        assertThat(json).endsWith("\"lines\":[\"a \\\"b\\\" \\\\ c\\nd\"]}")
    }

    @Test fun pendingReportIsReadOnceThenGone() {
        DiagnosticsReport.savePending(tmp.root, listOf("1 FATAL boom", "2 E call to 9876543210"))
        val first = DiagnosticsReport.takePending(tmp.root)
        assertThat(first).hasSize(2)
        assertThat(first[1]).doesNotContain("9876543210")
        assertThat(DiagnosticsReport.takePending(tmp.root)).isEmpty()
    }
}
