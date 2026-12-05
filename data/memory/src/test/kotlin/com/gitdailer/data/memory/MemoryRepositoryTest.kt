package com.gitdailer.data.memory

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gitdailer.domain.memory.ActionExtractor
import com.gitdailer.domain.memory.ActionKind
import com.gitdailer.domain.memory.ActionStatus
import com.gitdailer.domain.memory.Answerer
import com.gitdailer.domain.memory.Party
import com.gitdailer.domain.memory.RetentionMode
import com.gitdailer.domain.memory.RetentionRule
import com.gitdailer.domain.memory.SpeakerMap
import com.gitdailer.domain.memory.SummaryBuilder
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Base64

/** Stand-in for the Keystore cipher (Robolectric has no AndroidKeyStore). Marks text so tests can see it was encrypted. */
class FakeCipher : MemoryCipher {
    var destroyed = false
    override fun encrypt(plain: String) = "ENC:" + Base64.getEncoder().encodeToString(plain.toByteArray())
    override fun decrypt(cipherText: String) = if (destroyed || !cipherText.startsWith("ENC:")) null else String(Base64.getDecoder().decode(cipherText.removePrefix("ENC:")))
    override fun wrapKey(raw: ByteArray) = encrypt(Base64.getEncoder().encodeToString(raw))
    override fun unwrapKey(wrapped: String) = decrypt(wrapped)?.let { Base64.getDecoder().decode(it) }
    override fun destroy() { destroyed = true }
}

@RunWith(RobolectricTestRunner::class)
class MemoryRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: MemoryDatabase
    private lateinit var cipher: FakeCipher
    private lateinit var audio: AudioStorageManager
    private lateinit var repo: ConversationRepository
    private val zone = ZoneId.of("Asia/Kolkata")
    private val anchor = ZonedDateTime.of(2026, 12, 2, 11, 0, 0, 0, zone)

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, MemoryDatabase::class.java).allowMainThreadQueries().build()
        cipher = FakeCipher()
        audio = AudioStorageManager(context, cipher)
        repo = ConversationRepository(db.dao(), cipher, audio)
    }

    @After fun tearDown() { db.close(); audio.deleteAll() }

    private val lines = listOf(
        TranscriptLine(0, 0, 0, 4000, 0, 0.9f, "Can you send me the quotation by Friday?", 0.9f, false),
        TranscriptLine(0, 1, 4000, 8000, 1, 0.9f, "Sure, I will send the solar quotation on Friday morning.", 0.9f, false),
        TranscriptLine(0, 2, 8000, 12000, 0, 0.9f, "Maybe we should meet next month.", 0.9f, false),
    )

    private suspend fun seed(): Long {
        val stored = audio.importStream(ByteArray(100_000) { (it % 251).toByte() }.inputStream())
        val id = repo.create("Call with Rahul", Source.IMPORT, anchor.toInstant().toEpochMilli(), zone, stored, "audio/mp4", "k1", "Rahul", "+919800000000")
        repo.saveTranscript(id, lines)
        repo.setMeSpeaker(id, 0)
        val segs = lines.map { it.toSegment() }
        val ex = ActionExtractor.extract(segs, anchor, 2)
        repo.saveExtracted(id, ex)
        repo.saveSummary(id, SummaryBuilder.build(segs, ex, SpeakerMap(0), "Rahul", anchor))
        return id
    }

    @Test fun textIsEncryptedAtRestAndAudioFileHasNoPlaintext() = runTest {
        val id = seed()
        val raw = db.dao().segments(id).first()
        assertThat(raw.textEnc).startsWith("ENC:")
        assertThat(db.dao().conversation(id)!!.titleEnc).startsWith("ENC:")
        val e = db.dao().conversation(id)!!
        val file = audio.file(e.audioPath!!)
        assertThat(file.readBytes().toList().windowed(16).none { w -> w == (0 until 16).map { (it % 251).toByte() } }).isTrue()
        assertThat(audio.openReader(e.audioPath!!, e.audioKey!!).readAll()).isEqualTo(ByteArray(100_000) { (it % 251).toByte() })
        assertThat(repo.transcript(id).map { it.text }).isEqualTo(lines.map { it.text })
    }

    @Test fun savedAudioIsTheOriginalBytes() = runTest {
        val e = db.dao().conversation(seed())!!
        val out = java.io.ByteArrayOutputStream()
        assertThat(audio.exportPlain(e.audioPath!!, e.audioKey!!, out)).isTrue()
        assertThat(out.toByteArray()).isEqualTo(ByteArray(100_000) { (it % 251).toByte() })
    }

    @Test fun actionsAreProposalsWithOwners() = runTest {
        val id = seed()
        val items = repo.observeActions(id).first()
        val promise = items.first { it.kind == ActionKind.COMMITMENT }
        assertThat(promise.owner).isEqualTo(Party.THEM)
        assertThat(promise.status).isEqualTo(ActionStatus.PROPOSED)
        assertThat(items.first { it.kind == ActionKind.SUGGESTION }.owner).isEqualTo(Party.UNKNOWN)
        // Reassigning speakers flips ownership without re-extraction.
        repo.setMeSpeaker(id, 1)
        assertThat(repo.observeActions(id).first().first { it.kind == ActionKind.COMMITMENT }.owner).isEqualTo(Party.ME)
    }

    @Test fun reprocessingDoesNotDuplicateReviewedItems() = runTest {
        val id = seed()
        val promise = repo.observeActions(id).first().first { it.kind == ActionKind.COMMITMENT }
        repo.setActionStatus(promise.id, ActionStatus.DISMISSED)
        repo.saveExtracted(id, ActionExtractor.extract(lines.map { it.toSegment() }, anchor, 2))
        assertThat(repo.observeActions(id).first().count { it.kind == ActionKind.COMMITMENT }).isEqualTo(1)
    }

    @Test fun acceptedPromiseIsAnsweredWithCitation() = runTest {
        val id = seed()
        val promise = repo.observeActions(id).first().first { it.kind == ActionKind.COMMITMENT }
        repo.setActionStatus(promise.id, ActionStatus.ACCEPTED, reminderId = 7)
        val (docs, open) = repo.searchCorpus()
        val a = Answerer.answer("What did Rahul promise?", docs, open, repo.contactNames(), System.currentTimeMillis())
        assertThat(a.citations.single().startMs).isEqualTo(4000L)
        assertThat(a.citations.single().conversationId).isEqualTo(id)
    }

    @Test fun excludedContactIsNotSearchable() = runTest {
        seed()
        repo.setPolicy(ContactPolicy("k1", locked = false, excludeFromAi = true, neverRecord = false))
        val (docs, _) = repo.searchCorpus()
        assertThat(docs).isEmpty()
    }

    @Test fun factsNeedConfirmation() = runTest {
        val id = seed()
        repo.suggestFact("k1", "I moved to Pune", id, 1, 0)
        repo.suggestFact("k1", "I moved to Pune.", id, 1, 0) // near-duplicate ignored
        val f = repo.facts("k1")
        assertThat(f).hasSize(1)
        assertThat(f.single().confirmed).isFalse()
        repo.confirmFact(f.single().id, "k1")
        assertThat(repo.facts("k1").single().confirmed).isTrue()
    }

    @Test fun retentionTranscriptOnlyDeletesAudioKeepsWords() = runTest {
        val id = seed()
        val path = db.dao().conversation(id)!!.audioPath!!
        val settings = MemorySettings(context).apply { setRetention(RetentionRule(RetentionMode.TRANSCRIPT_ONLY, 0)) }
        val mgr = PrivacyAndRetentionManager(context, db, repo, audio, cipher, settings)
        assertThat(mgr.applyRetention()).isEqualTo(1)
        val c = repo.conversation(id)!!
        assertThat(c.hasAudio).isFalse()
        assertThat(audio.file(path).exists()).isFalse()
        assertThat(repo.transcript(id)).hasSize(3)
        settings.clear()
    }

    @Test fun deleteConversationRemovesFileAndKeepsDetachedFacts() = runTest {
        val id = seed()
        repo.addFact("k1", "Prefers WhatsApp")
        val path = db.dao().conversation(id)!!.audioPath!!
        repo.deleteConversation(id)
        assertThat(audio.file(path).exists()).isFalse()
        assertThat(db.dao().segments(id)).isEmpty()
        assertThat(db.dao().allActions()).isEmpty()
        assertThat(repo.facts("k1")).hasSize(1)
    }

    @Test fun deleteEverythingShredsKey() = runTest {
        seed()
        val mgr = PrivacyAndRetentionManager(context, db, repo, audio, cipher, MemorySettings(context))
        mgr.deleteEverything()
        assertThat(db.dao().all()).isEmpty()
        assertThat(audio.usageBytes()).isEqualTo(0L)
        assertThat(cipher.destroyed).isTrue()
    }

    @Test fun recoversInterruptedRecording() = runTest {
        val n = audio.newWriter()
        n.writer.write(ByteArray(200_000) { 3 }); n.writer.flush()
        // No close(): simulate a crash. The buffered tail is lost, complete chunks survive.
        val size = audio.recover(n.relPath, n.wrappedKey)
        assertThat(size).isNotNull()
        val r = audio.openReader(n.relPath, n.wrappedKey)
        assertThat(r.truncated).isFalse()
        assertThat(r.size).isAtLeast(65_536L)
    }

    @Test fun archiveRoundTripIncludingAudio() = runTest {
        val id = seed()
        repo.addFact("k1", "Prefers WhatsApp")
        val archive = MemoryArchive(db.dao(), repo, audio, cipher)
        val out = ByteArrayOutputStream()
        val res = archive.export(out, "long passphrase".toCharArray(), includeAudio = true)
        assertThat(res).isEqualTo(MemoryArchive.Result(1, 1))
        val f = File(context.cacheDir, "a.gdmem").apply { writeBytes(out.toByteArray()) }
        assertThat(String(out.toByteArray(), Charsets.ISO_8859_1)).doesNotContain("quotation")
        repo.deleteConversation(id)
        val back = archive.import(f, "long passphrase".toCharArray())
        assertThat(back).isEqualTo(MemoryArchive.Result(1, 1))
        val c = repo.observeConversations().first().single()
        assertThat(c.title).isEqualTo("Call with Rahul")
        assertThat(c.hasAudio).isTrue()
        assertThat(repo.transcript(c.id).map { it.text }).isEqualTo(lines.map { it.text })
        assertThat(repo.summary(c.id)).isNotNull()
        assertThrows(IOException::class.java) { kotlinx.coroutines.runBlocking { archive.import(f, "wrong passphrase".toCharArray()) } }
    }
}
