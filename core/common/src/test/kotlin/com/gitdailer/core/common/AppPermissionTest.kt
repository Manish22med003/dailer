package com.gitdailer.core.common

import android.Manifest
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Play policy: the call log is requested only while Git Dailer is the default phone app. */
class AppPermissionTest {
    @Test fun callLogLeftOutWithoutRole() {
        val p = AppPermission.requestable(AppPermission.all, roleHeld = false)
        assertThat(p).containsNoneOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG)
        assertThat(p).containsAtLeast(Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS)
    }

    @Test fun callLogIncludedWithRole() {
        val p = AppPermission.requestable(AppPermission.core, roleHeld = true)
        assertThat(p).containsAtLeast(Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG)
    }
}
