package com.gitdailer.telecom

import com.gitdailer.telecom.core.AudioRoute
import com.gitdailer.telecom.core.CallsState
import kotlinx.coroutines.flow.StateFlow

/** Everything the in-call UI and notifications may do with live calls. All calls are no-ops when invalid. */
interface CallController {
    val state: StateFlow<CallsState>
    fun answer(id: String)
    fun reject(id: String, message: String? = null)
    fun end(id: String)
    /** End the other live call(s) and answer [id]. */
    fun endAndAnswer(id: String)
    fun toggleHold(id: String)
    fun swap()
    fun merge(id: String)
    fun split(id: String)
    fun playDtmf(id: String, digit: Char)
    fun stopDtmf(id: String)
    fun postDialContinue(id: String, proceed: Boolean)
    fun setMuted(muted: Boolean)
    fun toggleSpeaker()
    fun selectRoute(route: AudioRoute)
    fun cannedResponses(id: String): List<String>
}
