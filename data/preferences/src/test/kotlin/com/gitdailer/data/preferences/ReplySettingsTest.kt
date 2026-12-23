package com.gitdailer.data.preferences

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.gitdailer.core.model.ReplyGender
import com.gitdailer.core.model.ReplyLanguage
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** "How should replies in Hindi sound?" and "Reply language": stored on the phone and kept by backup and restore. */
class ReplySettingsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val scopes = mutableListOf<CoroutineScope>()

    private fun repo(): SettingsRepository {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob()).also { scopes += it }
        val file = tmp.newFolder().resolve("settings.preferences_pb")
        return SettingsRepository(PreferenceDataStoreFactory.create(scope = scope, produceFile = { file }))
    }

    @After fun close() = scopes.forEach { it.cancel() }

    @Test fun missingValuesReadAsDefaults() = runTest {
        val s = repo().smartNow()
        assertThat(s.replyGender).isEqualTo(ReplyGender.NEUTRAL)
        assertThat(s.replyLanguage).isEqualTo(ReplyLanguage.ENGLISH)
    }

    @Test fun unknownStoredValueReadsAsNeutral() = runTest {
        val r = repo()
        r.importAll(mapOf("reply_gender" to "robot", "reply_language" to "klingon"))
        assertThat(r.smartNow().replyGender).isEqualTo(ReplyGender.NEUTRAL)
        assertThat(r.smartNow().replyLanguage).isEqualTo(ReplyLanguage.ENGLISH)
    }

    @Test fun choiceIsStoredAndSurvivesExportAndImport() = runTest {
        val a = repo()
        a.updateSmart { it.copy(replyGender = ReplyGender.FEMALE, replyLanguage = ReplyLanguage.HINGLISH) }
        assertThat(a.smartNow().replyGender).isEqualTo(ReplyGender.FEMALE)
        assertThat(a.smartNow().replyLanguage).isEqualTo(ReplyLanguage.HINGLISH)
        // Other smart settings are untouched.
        assertThat(a.smartNow().busyReplies).isTrue()

        val b = repo()
        b.importAll(a.exportAll())
        assertThat(b.smartNow().replyGender).isEqualTo(ReplyGender.FEMALE)
        assertThat(b.smartNow().replyLanguage).isEqualTo(ReplyLanguage.HINGLISH)

        a.updateSmart { it.copy(replyGender = ReplyGender.MALE, replyLanguage = ReplyLanguage.HINDI) }
        b.importAll(a.exportAll())
        assertThat(b.smartNow().replyGender).isEqualTo(ReplyGender.MALE)
        assertThat(b.smartNow().replyLanguage).isEqualTo(ReplyLanguage.HINDI)
    }

    @Test fun callSettingsSurviveExportAndImport() = runTest {
        val a = repo()
        a.updateBehaviour { it.copy(missedDigest = false, slideToAnswer = true, appCalls = !it.appCalls, appCallsOff = setOf("com.one.app", "org.two")) }
        val want = a.behaviourNow()

        val b = repo()
        b.importAll(a.exportAll())
        val got = b.behaviourNow()
        assertThat(got.missedDigest).isFalse()
        assertThat(got.slideToAnswer).isTrue()
        assertThat(got.appCalls).isEqualTo(want.appCalls)
        assertThat(got.appCallsOff).containsExactly("com.one.app", "org.two")
    }
}
