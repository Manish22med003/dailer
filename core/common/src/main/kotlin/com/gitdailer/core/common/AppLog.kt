package com.gitdailer.core.common

import android.util.Log

/**
 * Logging that cannot leak phone numbers: every message is passed through [Pii.scrub] and
 * debug/verbose output is compiled out of release builds by R8 (see app proguard rules).
 * Contact names must never be passed to the logger.
 */
object AppLog {
    private const val TAG = "GitDailer"

    fun d(msg: String) { Log.d(TAG, Pii.scrub(msg)) }
    fun i(msg: String) { Log.i(TAG, Pii.scrub(msg)) }
    fun w(msg: String, t: Throwable? = null) { Log.w(TAG, Pii.scrub(msg), t?.let(Pii::scrubThrowable)) }
    fun e(msg: String, t: Throwable? = null) {
        Log.e(TAG, Pii.scrub(msg), t?.let(Pii::scrubThrowable))
        CrashJournal.record("E", msg, t)
    }
}

object Pii {
    private val digitRun = Regex("\\+?[0-9][0-9 ()\\-.]{3,}[0-9]")

    /** Replaces any run of 5+ digits (with separators) by '#' characters. */
    fun scrub(text: String): String = digitRun.replace(text) { m -> "#".repeat(m.value.count { it.isDigit() }.coerceAtMost(4)) + "…" }

    fun scrubThrowable(t: Throwable): Throwable {
        val scrubbed = Throwable("${t.javaClass.name}: ${scrub(t.message.orEmpty())}")
        scrubbed.stackTrace = t.stackTrace
        t.cause?.let { scrubbed.initCause(scrubThrowable(it)) }
        return scrubbed
    }

    /** Masks a number for display in diagnostics: keeps the last two digits. */
    fun mask(number: String?): String {
        if (number.isNullOrEmpty()) return "<none>"
        val digits = number.filter { it.isDigit() }
        return if (digits.length <= 2) "**" else "*".repeat(digits.length - 2) + digits.takeLast(2)
    }
}

/**
 * In-memory ring buffer of recent errors (PII-scrubbed). The user can share it from Settings; with
 * "Diagnostics to improve services" on, a crash sends it to Git Dailer at the next start ([DiagnosticsReport]).
 */
object CrashJournal {
    private const val CAPACITY = 200
    private val lines = ArrayDeque<String>()

    @Synchronized
    fun record(level: String, msg: String, t: Throwable? = null) {
        val line = buildString {
            append(System.currentTimeMillis()).append(' ').append(level).append(' ').append(Pii.scrub(msg))
            if (t != null) append(" | ").append(t.javaClass.simpleName).append(": ").append(Pii.scrub(t.message.orEmpty()))
        }
        lines.addLast(line)
        while (lines.size > CAPACITY) lines.removeFirst()
    }

    @Synchronized fun snapshot(): List<String> = lines.toList()
    @Synchronized fun clear() = lines.clear()
}
