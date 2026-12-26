package com.gitdailer.feature.calls.recents

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Recents, "Show numbers": a saved contact's second line. Off (the default) it stays exactly as before. */
class ContactSubtitleTest {
    @Test fun offShowsTheLabelOnly() {
        assertThat(contactSubtitle("Mobile", "98765 43210", showNumber = false)).isEqualTo("Mobile")
    }

    @Test fun onShowsTheNumberBeforeTheLabel() {
        assertThat(contactSubtitle("Mobile", "98765 43210", showNumber = true)).isEqualTo("98765 43210 · Mobile")
    }

    @Test fun noNumberShowsTheLabelOnly() {
        assertThat(contactSubtitle("Incoming", "", showNumber = true)).isEqualTo("Incoming")
    }
}
