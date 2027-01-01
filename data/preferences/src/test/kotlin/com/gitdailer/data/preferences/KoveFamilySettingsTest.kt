package com.gitdailer.data.preferences

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.gitdailer.core.model.FamilyUnknown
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

/** Kove contract v3: the family row's `updated_at_ms`, taking Kove's newer row, and the "Share with Kove" switch. */
class KoveFamilySettingsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val scopes = mutableListOf<CoroutineScope>()

    private fun repo(): SettingsRepository {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob()).also { scopes += it }
        val file = tmp.newFolder().resolve("settings.preferences_pb")
        return SettingsRepository(PreferenceDataStoreFactory.create(scope = scope, produceFile = { file }))
    }

    @After fun close() = scopes.forEach { it.cancel() }

    @Test fun updatedAtIsSetOnlyWhenAFamilySettingChanges() = runTest {
        val r = repo()
        assertThat(r.familyUpdatedAtNow()).isEqualTo(0L)
        r.updateSmart { it.copy(scamShield = false, whyCard = false) } // not family
        r.updateSmart { it.copy(familyContactName = "Asha") } // the name is ours alone, not in the contract
        r.updateSmart { it.copy(familyMode = it.familyMode) } // no change
        assertThat(r.familyUpdatedAtNow()).isEqualTo(0L)

        val before = System.currentTimeMillis()
        r.updateSmart { it.copy(familyMode = true) }
        assertThat(r.familyUpdatedAtNow()).isAtLeast(before)

        // Each of the four, including switching family mode off again.
        listOf<(com.gitdailer.core.model.SmartSettings) -> com.gitdailer.core.model.SmartSettings>(
            { it.copy(familyContactNumber = "+919800000001") },
            { it.copy(familyUnknown = FamilyUnknown.SILENCE) },
            { it.copy(familyScamAlert = false) },
            { it.copy(familyMode = false) },
        ).forEach { change ->
            r.applyKoveFamily(r.smartNow().familyMode, r.smartNow().familyContactNumber, r.smartNow().familyScamAlert, Long.MAX_VALUE - 1) // push the time away
            r.updateSmart(change)
            assertThat(r.familyUpdatedAtNow()).isLessThan(Long.MAX_VALUE - 1)
            assertThat(r.familyUpdatedAtNow()).isAtLeast(before)
        }
    }

    @Test fun koveNewerRowIsTakenButNotUnknownCallers() = runTest {
        val r = repo()
        r.updateSmart { it.copy(familyMode = false, familyUnknown = FamilyUnknown.SILENCE, familyContactNumber = "+919800000001", familyContactName = "Asha", familyScamAlert = false) }
        val ours = r.familyUpdatedAtNow()

        // Older or the same time: ours stays.
        assertThat(r.applyKoveFamily(true, "+919800000002", true, ours)).isFalse()
        assertThat(r.applyKoveFamily(true, "+919800000002", true, ours - 1)).isFalse()
        assertThat(r.smartNow().familyMode).isFalse()
        assertThat(r.smartNow().familyContactNumber).isEqualTo("+919800000001")

        assertThat(r.applyKoveFamily(true, "+919800000002", true, ours + 1000)).isTrue()
        val s = r.smartNow()
        assertThat(s.familyMode).isTrue()
        assertThat(s.familyContactNumber).isEqualTo("+919800000002")
        assertThat(s.familyContactName).isEmpty() // the name belonged to the old number
        assertThat(s.familyScamAlert).isTrue()
        assertThat(s.familyUnknown).isEqualTo(FamilyUnknown.SILENCE) // unknown_callers is each app's own
        assertThat(r.familyUpdatedAtNow()).isEqualTo(ours + 1000) // Kove's time is now ours

        // Switching off in Kove is also a change; the same number keeps our name for it.
        r.updateSmart { it.copy(familyContactName = "Ravi") }
        assertThat(r.applyKoveFamily(false, "+91 98000 00002", true, ours + 2000)).isTrue()
        assertThat(r.smartNow().familyMode).isFalse()
        assertThat(r.smartNow().familyContactName).isEqualTo("Ravi")
        assertThat(r.applyKoveFamily(false, null, false, ours + 3000)).isTrue()
        assertThat(r.smartNow().familyContactNumber).isEmpty()
    }

    @Test fun shareWithKoveIsOnByDefaultAndSurvivesExportAndImport() = runTest {
        val a = repo()
        assertThat(a.smartNow().shareWithKove).isTrue()
        a.updateSmart { it.copy(shareWithKove = false, familyMode = true) }
        assertThat(a.smartNow().shareWithKove).isFalse()

        val b = repo()
        b.importAll(a.exportAll())
        assertThat(b.smartNow().shareWithKove).isFalse()
        assertThat(b.smartNow().familyMode).isTrue()
        // The time is not part of a backup: a restored phone lets the newer setup win.
        assertThat(b.familyUpdatedAtNow()).isEqualTo(0L)
    }

    @Test fun shareWithDaysieIsOnByDefaultSavedAndBackedUp() = runTest {
        val a = repo()
        assertThat(a.smartNow().shareWithDaysie).isTrue()
        a.updateSmart { it.copy(shareWithDaysie = false) }
        assertThat(a.smartNow().shareWithDaysie).isFalse()
        assertThat(a.smartNow().shareWithKove).isTrue() // separate switches
        val b = repo()
        b.importAll(a.exportAll())
        assertThat(b.smartNow().shareWithDaysie).isFalse()
    }
}
