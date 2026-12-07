package com.gitdailer.data.local

import android.content.Intent
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppCallBackTest {
    private val voice = "vnd.android.cursor.item/vnd.com.whatsapp.voip.call"
    private val video = "vnd.android.cursor.item/vnd.com.whatsapp.video.call"

    @Test fun voiceBeforeVideo() {
        assertThat(AppCallLinks.pickCallRow("com.whatsapp", listOf(7L to video, 9L to voice))).isEqualTo(9L to voice)
        assertThat(AppCallLinks.pickCallRow("com.whatsapp", listOf(7L to video))).isEqualTo(7L to video)
    }

    @Test fun otherAppsRowsAndProfilesIgnored() {
        // A WhatsApp Business row is not used for WhatsApp, nor a message/profile row.
        assertThat(AppCallLinks.pickCallRow("com.whatsapp", listOf(1L to "vnd.android.cursor.item/vnd.com.whatsapp.w4b.voip.call",
            2L to "vnd.android.cursor.item/vnd.com.whatsapp.profile"))).isNull()
        assertThat(AppCallLinks.pickCallRow("com.whatsapp.w4b", listOf(1L to "vnd.android.cursor.item/vnd.com.whatsapp.w4b.voip.call")))
            .isEqualTo(1L to "vnd.android.cursor.item/vnd.com.whatsapp.w4b.voip.call")
    }

    @Test fun teamsHasNoCallRowSoItOpensTheApp() {
        assertThat(AppCallLinks.callMimes("com.microsoft.teams")).isEmpty()
        assertThat(AppCallLinks.pickCallRow("com.microsoft.teams", listOf(1L to voice))).isNull()
    }

    @Test fun everyAppWithRowsHasAVoiceRowFirst() {
        listOf("com.whatsapp", "com.whatsapp.w4b", "org.thoughtcrime.securesms", "org.telegram.messenger", "com.google.android.apps.tachyon")
            .forEach { assertThat(AppCallLinks.callMimes(it).first()).doesNotContain("video") }
    }

    @Test fun intentGoesOnlyToThatApp() {
        val i = AppCallLinks.callIntent("com.whatsapp", 42L, voice)
        assertThat(i.action).isEqualTo(Intent.ACTION_VIEW)
        assertThat(i.`package`).isEqualTo("com.whatsapp")
        assertThat(i.type).isEqualTo(voice)
        assertThat(i.data.toString()).isEqualTo("content://com.android.contacts/data/42")
    }
}
