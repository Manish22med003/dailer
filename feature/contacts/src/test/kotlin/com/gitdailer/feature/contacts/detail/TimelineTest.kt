package com.gitdailer.feature.contacts.detail

import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.CallType
import com.gitdailer.core.model.ContactNote
import com.gitdailer.core.model.NumberPresentation
import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineTest {
    private fun call(type: CallType, at: Long, dur: Long) =
        CallLogEntry(at, "1", null, type, at, dur, NumberPresentation.ALLOWED, null, null, null, null, null, null, null, false, true, false, false, false, null)

    @Test fun mergesNewestFirst() {
        val t = timelineOf(
            listOf(call(CallType.INCOMING, 100, 0), call(CallType.OUTGOING, 300, 60)),
            listOf(ContactNote(1, "k", "Rent", 200, 200)),
            emptyList(),
        )
        assertEquals(listOf(Moment.Kind.OUTGOING, Moment.Kind.NOTE, Moment.Kind.MISSED), t.map { it.kind })
    }
}
