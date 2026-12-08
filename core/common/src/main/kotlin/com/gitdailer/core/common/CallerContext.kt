package com.gitdailer.core.common

/** The assistant's last call with a number: shown on the "why" card and read by the scam shield. */
data class CallerContext(
    /** Short note the assistant wrote (summary, else the caller's reason). AI-written. */
    val note: String?,
    /** The assistant's tag for that call ("delivery", "sales", …). */
    val category: String?,
    val at: Long?,
    /** What the caller said to the assistant, joined; empty when there was no transcript. */
    val callerText: String,
    /** When the caller said to call back ("after 5 pm"), if they did. */
    val callbackTime: String?,
)

/** Read by the calling screen; bound by the call assistant feature. */
interface CallerContextSource {
    suspend fun callerContext(number: String): CallerContext?
}
