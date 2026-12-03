package com.gitdailer.telecom.core

object CallDuration {
    /** "0:07", "12:34", "1:02:03" — tabular in the UI. */
    fun format(totalSeconds: Long): String {
        val s = totalSeconds.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }
}
