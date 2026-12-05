package com.gitdailer.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LinksTest {
    @Test fun playLinksAreTheHttpsPages() {
        assertThat(Links.PRIVACY).isEqualTo("https://dailer.giantrock.org/privacy")
        assertThat(Links.DELETE_ACCOUNT).isEqualTo("https://dailer.giantrock.org/delete-account")
    }
}
