package com.gitdailer.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gitdailer.core.model.BlockRule
import com.gitdailer.core.model.Reminder
import com.gitdailer.core.model.ReminderKind
import com.gitdailer.core.model.RuleAction
import com.gitdailer.core.model.RuleMatch
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Reversible fake cipher: the Keystore is unavailable on the JVM. */
private class FakeCipher : FieldCipher {
    override fun encrypt(plain: String) = "enc:" + plain.reversed()
    override fun decrypt(cipherText: String) = if (cipherText.startsWith("enc:")) cipherText.removePrefix("enc:").reversed() else null
}

@RunWith(RobolectricTestRunner::class)
class LocalRepositoriesTest {
    private lateinit var db: AppDatabase

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After fun tearDown() = db.close()

    @Test fun `sim preferences per contact and number`() = runTest {
        val repo = SimPreferenceRepository(db.simPreferences())
        repo.setForContact("lk1", "comp/1")
        repo.setForNumber("+14155550100", "comp/2")
        assertThat(repo.forContact("lk1")).isEqualTo("comp/1")
        assertThat(repo.forNumber("+14155550100")).isEqualTo("comp/2")
        repo.removeForSim("comp/1")
        assertThat(repo.forContact("lk1")).isNull()
        repo.setForNumber("+14155550100", null)
        assertThat(repo.forNumber("+14155550100")).isNull()
    }

    @Test fun `notes are stored encrypted and decrypted on read`() = runTest {
        val repo = NotesRepository(db.notes(), FakeCipher())
        repo.save("lk", "Asked about the invoice")
        assertThat(db.notes().all().single().cipherText).doesNotContain("invoice")
        assertThat(repo.notesFor("lk").first().single().text).isEqualTo("Asked about the invoice")
    }

    @Test fun `undecryptable notes are skipped not crashed`() = runTest {
        db.notes().upsert(ContactNoteEntity(0, "lk", "garbage", 1, 1))
        val repo = NotesRepository(db.notes(), FakeCipher())
        assertThat(repo.snapshot()).isEmpty()
    }

    @Test fun `rules round trip`() = runTest {
        val repo = RulesRepository(db.blockRules(), db.spamReports())
        repo.save(BlockRule(match = RuleMatch.PREFIX, pattern = "+1900", action = RuleAction.BLOCK, startMinute = 60, endMinute = 120))
        val r = repo.rulesNow().single()
        assertThat(r.match).isEqualTo(RuleMatch.PREFIX)
        assertThat(r.startMinute).isEqualTo(60)
        repo.report("+15550001")
        assertThat(repo.reportsNow().single().number).isEqualTo("+15550001")
    }

    @Test fun `reminders pending flow excludes done`() = runTest {
        val repo = RemindersRepository(db.reminders())
        val id = repo.add(Reminder(kind = ReminderKind.CALLBACK, number = "1", lookupKey = null, displayName = "A", note = null, dueAt = 10))
        repo.add(Reminder(kind = ReminderKind.FOLLOW_UP, number = "2", lookupKey = null, displayName = "B", note = "x", dueAt = 5))
        assertThat(repo.pending.first().map { it.displayName }).containsExactly("B", "A").inOrder()
        repo.markDone(id)
        assertThat(repo.pending.first().map { it.displayName }).containsExactly("B")
    }

    @Test fun `favorite order replace`() = runTest {
        val repo = FavoriteOrderRepository(db.favoriteOrder())
        repo.setOrder(listOf("b", "a", "c"))
        assertThat(repo.order.first()).containsExactly("b", "a", "c").inOrder()
    }

    @Test fun quickResponses_upgradeOnlyUneditedDefaults() = runTest {
        val repo = QuickResponsesRepository(db.quickResponses())
        val old = listOf("a", "b"); val new = listOf("1", "2", "3")
        repo.ensureDefaults(old)
        repo.ensureDefaults(new, previousDefaults = old)
        assertThat(repo.snapshot()).containsExactly("1", "2", "3").inOrder()
        repo.replaceAll(listOf("mine"))
        repo.ensureDefaults(listOf("x"), previousDefaults = new)
        assertThat(repo.snapshot()).containsExactly("mine")
    }
}
