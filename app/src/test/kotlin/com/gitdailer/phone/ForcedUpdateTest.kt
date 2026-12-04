package com.gitdailer.phone

import androidx.test.core.app.ApplicationProvider
import com.google.android.play.core.appupdate.testing.FakeAppUpdateManager
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
class ForcedUpdateTest {
    @Test fun onlyPlayInstallsInRelease() {
        assertThat(UpdatePolicy.appliesTo(debug = false, installer = "com.android.vending")).isTrue()
        assertThat(UpdatePolicy.appliesTo(debug = true, installer = "com.android.vending")).isFalse()
        assertThat(UpdatePolicy.appliesTo(debug = false, installer = null)).isFalse()
        assertThat(UpdatePolicy.appliesTo(debug = false, installer = "com.android.packageinstaller")).isFalse()
    }

    @Test fun availableImmediateUpdateIsForced() {
        val fake = FakeAppUpdateManager(ApplicationProvider.getApplicationContext())
        fake.setUpdateAvailable(99, AppUpdateType.IMMEDIATE)
        var forced: Boolean? = null
        fake.appUpdateInfo.addOnSuccessListener { forced = UpdatePolicy.shouldForce(it.updateAvailability(), it.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertThat(forced).isTrue()
    }

    @Test fun noUpdateIsNotForced() {
        val fake = FakeAppUpdateManager(ApplicationProvider.getApplicationContext())
        fake.setUpdateNotAvailable()
        var forced: Boolean? = null
        fake.appUpdateInfo.addOnSuccessListener { forced = UpdatePolicy.shouldForce(it.updateAvailability(), it.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertThat(forced).isFalse()
    }

    @Test fun flexibleOnlyIsNotForcedAndResumedUpdateIs() {
        assertThat(UpdatePolicy.shouldForce(UpdateAvailability.UPDATE_AVAILABLE, immediateAllowed = false)).isFalse()
        assertThat(UpdatePolicy.shouldForce(UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS, immediateAllowed = true)).isTrue()
    }
}
