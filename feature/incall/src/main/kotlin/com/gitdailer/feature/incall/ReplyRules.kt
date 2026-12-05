package com.gitdailer.feature.incall

import com.gitdailer.telecom.core.CallSnapshot

/** When the incoming-call screen offers "Message", and who sends it. Pure, so it is unit-tested. */
object ReplyRules {
    /** Every real number gets the reply list, whether or not the phone's SMS app supports Telecom replies. */
    fun canReply(c: CallSnapshot): Boolean = !c.isHidden && c.number.isNotBlank() && !c.isEmergency

    /** Telecom sends the text itself only when the SMS app supports "respond via message"; else the SMS app opens. */
    fun telecomSends(c: CallSnapshot): Boolean = c.canRespondViaText
}
