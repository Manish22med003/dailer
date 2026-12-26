package com.gitdailer.core.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiAutoTest {
    @Test fun startsByItselfOnceSignedIn() {
        assertTrue(AiAuto.shouldStart(signedIn = true, signInRequired = true, pro = true, choice = null))
        assertTrue(AiAuto.shouldStart(signedIn = true, signInRequired = true, pro = true, choice = true))
    }

    @Test fun waitsForSignIn() {
        assertFalse(AiAuto.shouldStart(signedIn = false, signInRequired = true, pro = true, choice = null))
        assertTrue(AiAuto.shouldStart(signedIn = false, signInRequired = false, pro = true, choice = null))
    }

    @Test fun staysOffWhenTheUserSwitchedItOff() {
        assertFalse(AiAuto.shouldStart(signedIn = true, signInRequired = true, pro = true, choice = false))
    }

    @Test fun needsPro() {
        assertFalse(AiAuto.shouldStart(signedIn = true, signInRequired = true, pro = false, choice = null))
    }
}
