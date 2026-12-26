package com.gitdailer.data.local

import com.gitdailer.data.local.AppCallDetector.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppCallDetectorTest {
    private fun k(pkg: String = "com.whatsapp", cat: String? = "call", title: String? = "Asha", text: String? = null, full: Boolean = false, summary: Boolean = false, type: Int = 0) =
        AppCallDetector.classify(pkg, cat, title, text, full, summary, type)

    @Test fun zoomCallsAreSeen() {
        assertEquals("Zoom", AppCallDetector.APPS["us.zoom.videomeetings"])
        assertEquals(Kind.INCOMING, k(pkg = "us.zoom.videomeetings", full = true))
        assertEquals(Kind.MISSED, k(pkg = "us.zoom.videomeetings", cat = "missed_call", text = "Missed call"))
    }

    @Test fun outgoingCalls() {
        assertEquals(Kind.OUTGOING, k(text = "Calling…"))
        assertEquals(Kind.OUTGOING, k(text = "Ringing…"))
        assertEquals(Kind.OUTGOING, k(pkg = "com.microsoft.teams", text = "Calling..."))
        assertEquals(Kind.OUTGOING, k(pkg = "org.telegram.messenger", text = "Outgoing voice call"))
    }

    @Test fun callStyleWithoutWords() {
        // Android 12+ CallStyle: the type says incoming even when the text is empty.
        assertEquals(Kind.INCOMING, k(text = null, type = AppCallDetector.CALL_TYPE_INCOMING))
        // Ongoing CallStyle: a call you are making (an answered incoming one is the same call, merged when saved).
        assertEquals(Kind.OUTGOING, k(text = null, type = AppCallDetector.CALL_TYPE_ONGOING))
    }

    @Test fun categoryCallIgnoresWording() {
        // The owner's WhatsApp (OnePlus, Android 14): category=call with wording the old check rejected.
        assertEquals(Kind.INCOMING, k(text = "WhatsApp voice call", full = true))
        assertEquals(Kind.INCOMING, k(text = "वॉइस कॉल", type = AppCallDetector.CALL_TYPE_INCOMING))
        assertEquals(Kind.OUTGOING, k(text = "WhatsApp voice call"))
        assertEquals(Kind.OUTGOING, k(text = null))
        assertEquals(Kind.OUTGOING, k(pkg = "com.microsoft.teams", text = "00:12"))
        assertEquals(Kind.INCOMING, k(title = null, text = null, full = true)) // saved as the call person or "Unknown"
        assertEquals(Kind.MISSED, k(text = "Missed voice call"))
        assertNull(k(cat = "msg", title = "Asha", text = "WhatsApp voice call")) // a message, not a call
    }

    @Test fun callerName() {
        assertEquals("Asha", AppCallDetector.callerName("com.whatsapp", "Asha", "Ignored"))
        assertEquals("Ravi", AppCallDetector.callerName("com.whatsapp", "  ", "Ravi"))
        assertEquals("Ravi", AppCallDetector.callerName("com.whatsapp", "WhatsApp", "Ravi"))
        assertEquals(AppCallDetector.UNKNOWN, AppCallDetector.callerName("com.whatsapp", null, null))
        assertEquals(AppCallDetector.UNKNOWN, AppCallDetector.callerName("com.whatsapp", "WhatsApp", " "))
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
        assertNull(k(cat = "msg", text = "See you at 5"))
        assertNull(k(pkg = "com.example.other", text = "Incoming voice call"))
        assertNull(k(title = "WhatsApp", text = "3 missed voice calls"))
        assertNull(k(cat = "missed_call", text = "2 missed calls"))
        assertNull(k(text = "Incoming voice call", summary = true))
        assertNull(k(cat = null, title = "  ", text = "Incoming voice call"))
    }
}
