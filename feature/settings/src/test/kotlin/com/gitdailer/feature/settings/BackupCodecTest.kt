package com.gitdailer.feature.settings

import com.gitdailer.core.model.BlockRule
import com.gitdailer.core.model.ContactNote
import com.gitdailer.core.model.Reminder
import com.gitdailer.core.model.ReminderKind
import com.gitdailer.core.model.RuleAction
import com.gitdailer.core.model.RuleMatch
import com.gitdailer.core.model.SimPreference
import com.gitdailer.core.model.SimPreferenceScope
import com.gitdailer.core.model.SpamReport
import com.gitdailer.feature.settings.backup.BackupCodec
import com.gitdailer.feature.settings.backup.BackupData
import com.gitdailer.feature.settings.backup.BackupFormatException
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BackupCodecTest {
    private val sample = BackupData(
        appVersion = "1.0.0", createdAt = 1234,
        settings = mapOf("accent" to "AZURE", "dtmf" to "false"),
        simPreferences = listOf(SimPreference(SimPreferenceScope.CONTACT, "lk1", "comp/1")),
        favouriteOrder = listOf("a", "b"),
        notes = listOf(ContactNote(0, "lk1", "Likes mornings", 1, 2)),
        rules = listOf(
            BlockRule(match = RuleMatch.PREFIX, pattern = "+1415", action = RuleAction.SILENCE, startMinute = 60, endMinute = 120, label = "Work", createdAt = 5),
            BlockRule(match = RuleMatch.HIDDEN, action = RuleAction.BLOCK, createdAt = 6),
        ),
        reports = listOf(SpamReport("+15550001", 7)),
        reminders = listOf(Reminder(0, ReminderKind.CALLBACK, "+1555", null, "Bob", null, 99, false, 8)),
        quickResponses = listOf("Busy"),
    )

    @Test fun roundTrip() {
        assertThat(BackupCodec.decode(BackupCodec.encode(sample))).isEqualTo(sample)
    }

    @Test fun rejectsForeignJson() {
        assertThrows(BackupFormatException::class.java) { BackupCodec.decode("""{"hello":1}""") }
        assertThrows(BackupFormatException::class.java) { BackupCodec.decode("not json") }
    }

    @Test fun rejectsFutureVersion() {
        val json = BackupCodec.encode(sample).replace("\"formatVersion\": 1", "\"formatVersion\": 99")
        assertThrows(BackupFormatException::class.java) { BackupCodec.decode(json) }
    }

    @Test fun ignoresUnknownEnumsAndFields() {
        val json = BackupCodec.encode(sample).replace("\"PREFIX\"", "\"FUTURE_MATCH\"").replace("\"format\":", "\"extra\": 1, \"format\":")
        val d = BackupCodec.decode(json)
        assertThat(d.rules).hasSize(1)
        assertThat(d.rules.single().match).isEqualTo(RuleMatch.HIDDEN)
    }

    @Test fun golden_v1() {
        // A v1 backup as written by 1.0.0 must restore forever.
        val golden = """{"format":"gitdailer-backup","formatVersion":1,"appVersion":"1.0.0","createdAt":1,
            "settings":{"theme_mode":"DARK"},"rules":[{"match":"EXACT","pattern":"123","action":"BLOCK","enabled":true,"startMinute":null,"endMinute":null,"label":null,"createdAt":0}]}"""
        val d = BackupCodec.decode(golden)
        assertThat(d.settings).containsEntry("theme_mode", "DARK")
        assertThat(d.rules.single().pattern).isEqualTo("123")
        assertThat(d.notes).isEmpty()
    }
}
