package com.gitdailer.core.ai

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ModelDownloadNetworkTest {
    /** Owner, 27 Dec 2026: the download nobody tapped for never uses mobile data. */
    @Test fun automaticDownloadNeedsWifi() {
        assertThat(ModelDownloadNetwork.allowedOverMetered(automatic = ModelDownloadNetwork.AUTOMATIC)).isFalse()
    }

    @Test fun aDownloadTheUserAskedForGoesOnAnyNetwork() {
        assertThat(ModelDownloadNetwork.allowedOverMetered(automatic = false)).isTrue()
    }
}
