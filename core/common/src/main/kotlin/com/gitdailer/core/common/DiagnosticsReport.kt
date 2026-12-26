package com.gitdailer.core.common

import java.io.File

/**
 * "Diagnostics to improve services" (owner, 26 Dec 2026). When the app crashes, the scrubbed error journal is
 * kept in a small private file; at the next start it is sent to Git Dailer if the switch is on, and deleted
 * either way. The report carries no account, no phone number and no name: only the app version, the Android
 * version, the phone model and the error lines (already passed through [Pii.scrub]).
 */
object DiagnosticsReport {
    const val URL = "https://dailer.giantrock.org/api/diag"
    const val MAX_LINES = 60
    const val MAX_LINE = 400
    private const val FILE = "diag/pending.txt"

    /** The newest [MAX_LINES] lines, scrubbed once more and cut to [MAX_LINE] characters. */
    fun lines(journal: List<String>): List<String> = journal.takeLast(MAX_LINES).map { Pii.scrub(it).take(MAX_LINE) }

    /** The JSON body: `{"app","android","device","lines":[...]}`. */
    fun json(appVersion: String, android: Int, device: String, journal: List<String>): String = buildString {
        append("{\"app\":").append(quote(appVersion)).append(",\"android\":").append(android)
        append(",\"device\":").append(quote(device.take(60))).append(",\"lines\":[")
        lines(journal).forEachIndexed { i, l -> if (i > 0) append(','); append(quote(l)) }
        append("]}")
    }

    private fun quote(s: String): String = buildString {
        append('"')
        s.forEach { c ->
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c == '\n' -> append("\\n")
                c < ' ' -> append(' ')
                else -> append(c)
            }
        }
        append('"')
    }

    /** Called from the crash handler: must not throw and must be quick. */
    fun savePending(filesDir: File, journal: List<String>) {
        runCatching { File(filesDir, FILE).apply { parentFile?.mkdirs() }.writeText(lines(journal).joinToString("\n")) }
    }

    /** The saved report, removed from disk: it is sent once or not at all. */
    fun takePending(filesDir: File): List<String> = runCatching {
        val f = File(filesDir, FILE)
        if (!f.exists()) emptyList() else f.readLines().filter { it.isNotBlank() }.also { f.delete() }
    }.getOrDefault(emptyList())
}
