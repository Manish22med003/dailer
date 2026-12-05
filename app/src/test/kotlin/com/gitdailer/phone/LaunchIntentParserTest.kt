package com.gitdailer.phone

import android.content.Intent
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LaunchIntentParserTest {
    @Test fun dialWithTelPrefillsKeypad() {
        val r = LaunchIntentParser.parse(Intent(Intent.ACTION_DIAL, Uri.parse("tel:+1%20555-0100")))
        assertThat(r).isEqualTo(LaunchRequest.Dial("+15550100"))
    }

    @Test fun viewTelPrefillsKeypadAndKeepsPauses() {
        val r = LaunchIntentParser.parse(Intent(Intent.ACTION_VIEW, Uri.parse("tel:5550100,123%23")))
        assertThat(r).isEqualTo(LaunchRequest.Dial("5550100,123#"))
    }

    @Test fun bareDialOpensEmptyKeypad() {
        assertThat(LaunchIntentParser.parse(Intent(Intent.ACTION_DIAL))).isEqualTo(LaunchRequest.Dial(null))
        assertThat(LaunchIntentParser.parse(Intent(Intent.ACTION_CALL_BUTTON))).isEqualTo(LaunchRequest.Dial(null))
    }

    @Test fun callLogMimeShowsRecents() {
        val i = Intent(Intent.ACTION_VIEW).setType("vnd.android.cursor.dir/calls")
        assertThat(LaunchIntentParser.parse(i)).isEqualTo(LaunchRequest.ShowRecents)
        assertThat(LaunchIntentParser.parse(Intent(MainActivity.ACTION_SHOW_RECENTS))).isEqualTo(LaunchRequest.ShowRecents)
    }

    @Test fun afterCallNote() {
        val i = Intent(MainActivity.ACTION_AFTER_CALL_NOTE).putExtra(MainActivity.EXTRA_NUMBER, "+91 98765 43210")
            .putExtra(MainActivity.EXTRA_NAME, "Mom").putExtra(MainActivity.EXTRA_LOOKUP_KEY, "lk1")
            .putExtra(MainActivity.EXTRA_ENDED_AT, 42L).putExtra(MainActivity.EXTRA_VOICE, true)
        assertThat(LaunchIntentParser.parse(i)).isEqualTo(LaunchRequest.AfterCallNote("+919876543210", "Mom", "lk1", 42L, true))
        // Missing contact key → ignored (notes belong to saved contacts).
        assertThat(LaunchIntentParser.parse(Intent(MainActivity.ACTION_AFTER_CALL_NOTE).putExtra(MainActivity.EXTRA_NUMBER, "123"))).isEqualTo(LaunchRequest.None)
    }

    @Test fun hostileInputIsSanitized() {
        assertThat(LaunchIntentParser.sanitize("javascript:alert(1)")).isEqualTo("1")
        assertThat(LaunchIntentParser.sanitize("abc")).isNull()
        assertThat(LaunchIntentParser.sanitize("1".repeat(500))!!.length).isEqualTo(64)
    }

    @Test fun unrelatedIntentsAreIgnored() {
        assertThat(LaunchIntentParser.parse(null)).isEqualTo(LaunchRequest.None)
        assertThat(LaunchIntentParser.parse(Intent(Intent.ACTION_MAIN))).isEqualTo(LaunchRequest.None)
        assertThat(LaunchIntentParser.parse(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")))).isEqualTo(LaunchRequest.None)
    }

    @Test fun assistantNotificationOpensMessages() {
        val i = Intent(Intent.ACTION_MAIN).putExtra(com.gitdailer.feature.assistant.AssistantSyncWorker.EXTRA_OPEN_MESSAGES, true)
        assertThat(LaunchIntentParser.parse(i)).isEqualTo(LaunchRequest.AssistantMessages)
    }
}
