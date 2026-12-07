package com.gitdailer.feature.settings

import com.gitdailer.core.model.ProtectionSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FocusModesTest {
    @Test fun defaultsAreEveryone() = assertEquals(FocusMode.EVERYONE, FocusMode.of(ProtectionSettings()))

    @Test fun roundTrips() = FocusMode.entries.forEach { assertEquals(it, FocusMode.of(it.applyTo(ProtectionSettings()))) }

    @Test fun customIsNull() = assertNull(FocusMode.of(ProtectionSettings(silenceUnknown = true)))
}
