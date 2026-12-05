package com.gitdailer.core.recording

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.model.CallLogEntry
import com.gitdailer.core.model.CallType
import com.gitdailer.data.calllog.CallLogRepository
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.memory.AudioStorageManager
import com.gitdailer.data.memory.ConversationRepository
import com.gitdailer.data.memory.EncryptedMediaDataSource
import com.gitdailer.data.memory.MemorySettings
import com.gitdailer.data.memory.Source
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/** Who an imported recording is probably with. Shown as a suggestion the user can change. */
data class CallMatch(val number: String, val name: String?, val lookupKey: String?, val callDate: Long, val incoming: Boolean)

/**
 * Brings recordings in from outside: the file picker, the share sheet, and the phone maker's own call
 * recorder folder (linked once by the user through the system folder picker, so no broad storage
 * permission is needed). Files are encrypted as they are copied; the original is left untouched.
 * Each import is matched to a call by the number in the file name, or by time.
 */
@Singleton
class AudioImportManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val storage: AudioStorageManager,
    private val repo: ConversationRepository,
    private val callLog: CallLogRepository,
    private val contacts: ContactsRepository,
    private val settings: MemorySettings,
    private val processing: ProcessingScheduler,
) {
    data class Described(val name: String?, val size: Long?, val modified: Long?, val mime: String?)

    fun describe(uri: Uri): Described = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use null
            fun col(n: String) = c.getColumnIndex(n).takeIf { it >= 0 }
            Described(
                col(OpenableColumns.DISPLAY_NAME)?.let { c.getString(it) },
                col(OpenableColumns.SIZE)?.let { if (c.isNull(it)) null else c.getLong(it) },
                col(DocumentsContract.Document.COLUMN_LAST_MODIFIED)?.let { if (c.isNull(it)) null else c.getLong(it) }?.takeIf { it > 0 },
                context.contentResolver.getType(uri),
            )
        }
    }.getOrNull() ?: Described(null, null, null, context.contentResolver.getType(uri))

    /** Imports one file and queues it for transcription. Returns the conversation id. */
    suspend fun import(uri: Uri, source: Source): Long = withContext(Dispatchers.IO) {
        val d = describe(uri)
        val stored = context.contentResolver.openInputStream(uri)?.use { storage.importStream(it) } ?: throw java.io.IOException("Can't open file")
        val info = runCatching {
            EncryptedMediaDataSource(storage.openReader(stored.relPath, stored.wrappedKey)).use { PcmDecoder.probe(it) }
        }.getOrElse { storage.delete(stored.relPath); throw PcmDecoder.Unreadable("Not an audio file Android can read") }
        val match = runCatching { match(d.name, d.modified, info.durationMs) }.getOrNull()
        val startedAt = match?.callDate ?: d.modified?.let { it - info.durationMs } ?: System.currentTimeMillis()
        val title = match?.let { m -> context.getString(R.string.rec_title_call, m.name ?: m.number) }
            ?: d.name?.substringBeforeLast('.')?.take(80) ?: context.getString(R.string.rec_title_call_unknown)
        val id = repo.create(title, source, startedAt, ZoneId.systemDefault(), stored, info.mime, com.gitdailer.data.memory.ContactKeys.of(match?.lookupKey, match?.number),
            match?.name, match?.number)
        repo.setAudioInfo(id, info.durationMs, null)
        processing.enqueue(id)
        id
    }

    /** Recorders usually put the number or name and the time in the file name; otherwise use the time. */
    suspend fun match(fileName: String?, modified: Long?, durationMs: Long): CallMatch? {
        val recent = callLog.since(System.currentTimeMillis() - 60L * 86_400_000L, 1000).filter { !it.isPrivate && it.durationSeconds > 0 }
        val number = fileName?.let { Regex("""\+?\d[\d\s-]{6,}\d""").find(it)?.value?.filter { ch -> ch.isDigit() } }
        val byNumber = number?.let { n -> recent.filter { digits(it.number).takeLast(9) == n.takeLast(9) }
            .minByOrNull { e -> modified?.let { abs(e.date + e.durationSeconds * 1000 - it) } ?: 0L } }
        val byTime = modified?.let { m -> recent.minByOrNull { abs(it.date + it.durationSeconds * 1000 - m) }
            ?.takeIf { abs(it.date + it.durationSeconds * 1000 - m) < 10 * 60_000L && (durationMs <= 0 || abs(it.durationSeconds * 1000 - durationMs) < 120_000) } }
        val e: CallLogEntry = byNumber ?: byTime ?: return null
        val c = runCatching { contacts.lookupNumber(e.number) }.getOrNull()
        return CallMatch(e.number, c?.displayName ?: e.cachedName, c?.lookupKey?.takeUnless { c.isWork }, e.date,
            e.type == CallType.INCOMING || e.type == CallType.ANSWERED_EXTERNALLY)
    }

    /**
     * Imports recordings added to the linked recorder folder since the last scan. Safe to call often:
     * already-imported files are skipped by modification time.
     */
    suspend fun scanRecorderFolder(): Int = withContext(Dispatchers.IO) {
        val prefs = settings.get()
        val tree = prefs.recorderFolder?.let(Uri::parse) ?: return@withContext 0
        val since = prefs.recorderFolderLastScan
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val found = mutableListOf<Pair<Uri, Long>>()
        runCatching {
            context.contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val mime = c.getString(1) ?: ""; val mod = c.getLong(2); val name = c.getString(3) ?: ""
                    val audio = mime.startsWith("audio/") || name.substringAfterLast('.').lowercase() in AUDIO_EXT
                    if (audio && mod > since) found += DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)) to mod
                }
            }
        }.onFailure { AppLog.e("recorder folder scan failed", it) }
        var imported = 0; var newest = since
        for ((uri, mod) in found.sortedBy { it.second }) {
            runCatching { import(uri, Source.RECORDER_FOLDER); imported++ }.onFailure { AppLog.e("folder import failed", it) }
            newest = maxOf(newest, mod)
        }
        if (newest > since) settings.setFolderScanned(newest)
        imported
    }

    companion object {
        val AUDIO_EXT = setOf("m4a", "mp3", "aac", "amr", "3gp", "wav", "ogg", "opus", "flac", "awb", "mp4")
        fun digits(s: String) = s.filter(Char::isDigit)
    }
}
