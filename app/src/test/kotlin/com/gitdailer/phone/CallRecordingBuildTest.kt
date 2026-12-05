package com.gitdailer.phone

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.gitdailer.core.recording.CallRecordingAccess
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The standard build (the one uploaded to Play) must not contain the call-recording Accessibility service. */
@RunWith(RobolectricTestRunner::class)
class CallRecordingBuildTest {
    @Test fun standardBuildHasNoRecordingService() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertThat(CallRecordingAccess.isAvailable(app)).isFalse()
        assertThat(CallRecordingAccess.isEnabled(app)).isFalse()
    }
}
