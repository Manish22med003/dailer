package com.gitdailer.data.local

import com.gitdailer.data.local.AppCallDetector.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppCallDetectorTest {
    private fun k(pkg: String = "com.whatsapp", cat: String? = "call", title: String? = "Asha", text: String? = null, full: Boolean = false, summary: Boolean = false, type: Int = 0) =
        AppCallDetector.classify(pkg, cat, title, text, full, summary, type)

    @Test fun outgoingCalls() {
        assertEquals(Kind.OUTGOING, k(text = "Calling…"))
        assertEquals(Kind.OUTGOING, k(text = "Ringing…"))
        assertEquals(Kind.OUTGOING, k(pkg = "com.microsoft.teams", text = "Calling..."))
        assertEquals(Kind.OUTGOING, k(pkg = "org.telegram.messenger", text = "Outgoing voice call"))
    }

    @Test fun callStyleWithoutWords() {
        // Android 12+ CallStyle: the type says incoming even when the text is empty.
        assertEquals(Kind.INCOMING, k(text = null, type = AppCallDetector.CALL_TYPE_INCOMING))
        assertNull(k(text = null, type = AppCallDetector.CALL_TYPE_ONGOING))
    }

    @Test fun incomingCalls() {
        assertEquals(Kind.INCOMING, k(text = "Incoming voice call", full = true))
        assertEquals(Kind.INCOMING, k(text = "Incoming video call"))
        assertEquals(Kind.INCOMING, k(pkg = "com.microsoft.teams", text = "is calling you"))
        assertEquals(Kind.INCOMING, k(pkg = "org.telegram.messenger", text = "Telegram call", full = true))
    }

    @Test fun missedCalls() {
        assertEquals(Kind.MISSED, k(cat = "missed_call", text = "Missed voice call"))
        assertEquals(Kind.MISSED, k(cat = null, text = "Missed video call"))
        assertEquals(Kind.MISSED, k(pkg = "org.thoughtcrime.securesms", cat = null, text = "Missed call"))
    }

    @Test fun notCalls() {
        assertNull(k(text = "Ongoing voice call")) // answered call, no full screen
        assertNull(k(cat = "msg", text = "See you at 5"))
        assertNull(k(pkg = "com.example.other", text = "Incoming voice call"))
        assertNull(k(title = "WhatsApp", text = "3 missed voice calls"))
        assertNull(k(cat = "missed_call", text = "2 missed calls"))
        assertNull(k(text = "Incoming voice call", summary = true))
        assertNull(k(title = "  ", text = "Incoming voice call"))
    }
}
