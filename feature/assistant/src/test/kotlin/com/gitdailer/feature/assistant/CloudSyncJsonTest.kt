package com.gitdailer.feature.assistant

import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.CallType
import com.gitdailer.core.model.NumberPresentation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CloudSyncJsonTest {
    @Test fun spamDeltaParsesAndDropsBadRows() {
        val d = CloudSyncJson.spamDelta("""{"now":"2026-12-08T10:00:00Z","items":[{"number":"+919876543210","score":0.7,"reason":"fake_kyc","source":"crowd","count":5,"at":"x"},
            {"number":"12345","score":1}],"removed":["+911111111111"]}""", 42L)!!
        assertEquals("2026-12-08T10:00:00Z", d.now)
        assertEquals(1, d.items.size)
        assertEquals("+919876543210", d.items[0].number); assertEquals(0.7, d.items[0].score, 0.0001); assertEquals(5, d.items[0].count); assertEquals(42L, d.items[0].updatedAt)
        assertEquals(listOf("+911111111111"), d.removed)
        assertNull(CloudSyncJson.spamDelta("nope", 0))
    }

    @Test fun profileSendsBusinessFields() {
        val j = AssistantProfile("Asha", businessMode = true, faq = " Open Sunday? No ", bookingOn = true, bookingInfo = "10-6").toJson()
        assertTrue(j.getBoolean("business_mode")); assertEquals("Open Sunday? No", j.getString("faq"))
        assertTrue(j.getBoolean("booking_on")); assertEquals("10-6", j.getString("booking_info"))
    }

    @Test fun appointmentParsed() {
        val m = AssistantJson.parse("""{"messages":[{"id":"1","caller":"+91987","appointment_at":"2026-12-09 15:00","appointment_note":"Haircut"}]}""").single()
        assertEquals("2026-12-09 15:00", m.appointmentAt); assertEquals("Haircut", m.appointmentNote)
    }

    @Test fun callsSkipHiddenAndMapTypes() {
        fun e(id: Long, n: String, t: CallType) = CallLogEntry(id = id, number = n, normalizedNumber = null, type = t, date = 1000L * id, durationSeconds = 30,
            presentation = NumberPresentation.ALLOWED, phoneAccountComponent = null, phoneAccountId = null, cachedName = "Asha", cachedLookupUri = null,
            cachedPhotoUri = null, geocodedLocation = null, countryIso = null, isNew = false, isRead = true, isVideo = false, isWifi = false, isHdAudio = false, voicemailUri = null)
        val out = CloudSyncJson.calls(listOf(e(1, "+919876543210", CallType.MISSED), e(2, "", CallType.INCOMING), e(3, "98765", CallType.ANSWERED_EXTERNALLY)))
        assertEquals(2, out.size)
        assertEquals("missed", out[0].getString("type")); assertEquals("1", out[0].getString("id")); assertEquals("Asha", out[0].getString("name"))
        assertEquals("incoming", out[1].getString("type"))
    }
}
