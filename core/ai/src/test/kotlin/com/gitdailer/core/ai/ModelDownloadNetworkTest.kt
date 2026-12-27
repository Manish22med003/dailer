package com.gitdailer.core.ai

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ModelDownloadNetworkTest {
    /** Owner, 27 Dec 2026: the download nobody tapped for never uses mobile data. */
    @Test fun automaticDownloadNeedsWifi() {
        assertThat(ModelDownloadNetwork.allowedOverMetered(ModelDownloadNetwork.AUTOMATIC)).isFalse()
        assertThat(ModelDownloadNetwork.allowedOverMetered(ModelDownloadNetwork.UPDATE)).isFalse()
    }

    @Test fun aDownloadTheUserAskedForGoesOnAnyNetwork() {
        assertThat(ModelDownloadNetwork.allowedOverMetered(ModelDownloadNetwork.USER)).isTrue()
    }

    /** The automatic download is shown and finished like the user's own: only the network rule differs. */
    @Test fun automaticDownloadIsShownLikeTheUsersOwn() {
        assertThat(ModelDownloadNetwork.AUTOMATIC.quiet).isEqualTo(ModelDownloadNetwork.USER.quiet)
        assertThat(ModelDownloadNetwork.AUTOMATIC.quiet).isFalse()
        assertThat(ModelDownloadNetwork.AUTOMATIC.copy(wifiOnly = false)).isEqualTo(ModelDownloadNetwork.USER)
        assertThat(ModelDownloadNetwork.UPDATE.quiet).isTrue()
    }

    /** A tap restarts on any network only when the automatic download is held back for Wi-Fi; a running one keeps its progress. */
    @Test fun tapRestartsOnlyADownloadWaitingForWifi() {
        assertThat(ModelDownloadNetwork.restartOnTap(wifiOnly = true, pausedForWifi = true)).isTrue()
        assertThat(ModelDownloadNetwork.restartOnTap(wifiOnly = true, pausedForWifi = false)).isFalse()
        assertThat(ModelDownloadNetwork.restartOnTap(wifiOnly = false, pausedForWifi = true)).isFalse()
    }
}
