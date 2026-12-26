package com.gitdailer.core.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AppTonesTest {
    @Test fun tenTonesEachItsOwnSoundAndName() {
        assertThat(AppTones.ALL).hasSize(10)
        assertThat(AppTones.ALL.map { it.id }.toSet()).hasSize(10)
        assertThat(AppTones.ALL.map { it.raw }.toSet()).hasSize(10)
        assertThat(AppTones.ALL.map { it.name }.toSet()).hasSize(10)
    }
}
