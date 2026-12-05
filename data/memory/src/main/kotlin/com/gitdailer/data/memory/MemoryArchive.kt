package com.gitdailer.data.memory

import com.gitdailer.domain.memory.ArchiveCrypto
import com.gitdailer.domain.memory.ArchiveEntries
import com.gitdailer.domain.memory.StreamCipher
import com.gitdailer.domain.memory.summaryFromJson
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Exports and imports all Conversation Memory as one passphrase-encrypted file (.gdmem). The passphrase
 * never leaves the phone and isn't stored; without it the file is unreadable. Audio is optional because
 * it is large. Imports add conversations alongside existing ones and re-encrypt audio with new keys.
 */
@Singleton
class MemoryArchive @Inject constructor(
    private val dao: MemoryDao,
    private val repo: ConversationRepository,
    private val audio: AudioStorageManager,
    private val cipher: MemoryCipher,
) {
    data class Result(val conversations: Int, val audioFiles: Int)

    suspend fun export(out: OutputStream, passphrase: CharArray, includeAudio: Boolean): Result {
        val convs = dao.all()
        val root = JSONObject().put("format", 1).put("exportedAt", System.currentTimeMillis())
        val arr = JSONArray()
        for (c in convs) {
            val m = repo.toModel(c)
            arr.put(JSONObject().apply {
                put("id", c.id); put("title", m.title); put("source", c.source.name); put("contactKey", c.contactKey ?: JSONObject.NULL)
                put("contactName", m.contactName ?: JSONObject.NULL); put("number", m.number ?: JSONObject.NULL)
                put("startedAt", c.startedAt); put("zone", c.zoneId); put("durationMs", c.durationMs); put("mime", c.audioMime ?: JSONObject.NULL)
                put("favourite", c.favourite); put("pinned", c.pinned); put("archived", c.archived); put("important", c.important)
                put("note", m.note ?: JSONObject.NULL); put("meSpeaker", c.meSpeaker ?: JSONObject.NULL); put("speakers", c.speakers)
                put("segments", JSONArray().also { a -> repo.transcript(c.id).forEach { s ->
                    a.put(JSONObject().put("idx", s.idx).put("start", s.startMs).put("end", s.endMs).put("speaker", s.speaker)
                        .put("sc", s.speakerConfidence.toDouble()).put("text", s.text).put("conf", s.confidence?.toDouble() ?: JSONObject.NULL))
                } })
                repo.summary(c.id)?.let { put("summary", it.toJson()) }
                put("actions", JSONArray().also { a -> dao.actions(c.id).forEach { x ->
                    a.put(JSONObject().put("kind", x.kind).put("rs", x.responsibleSpeaker ?: JSONObject.NULL).put("text", cipher.decrypt(x.textEnc) ?: "")
                        .put("dueAt", x.dueAt ?: JSONObject.NULL).put("amb", x.dueAmbiguous).put("phrase", x.duePhraseEnc?.let(cipher::decrypt) ?: JSONObject.NULL)
                        .put("seg", x.segmentIdx).put("start", x.startMs).put("conf", x.confidence.toDouble()).put("status", x.status).put("dedupe", x.dedupeKey))
                } })
                put("hasAudio", includeAudio && c.audioPath != null)
            })
        }
        root.put("conversations", arr)
        root.put("facts", JSONArray().also { a -> dao.allFacts().forEach { f ->
            a.put(JSONObject().put("contactKey", f.contactKey).put("text", cipher.decrypt(f.textEnc) ?: "").put("conv", f.conversationId ?: JSONObject.NULL)
                .put("seg", f.segmentIdx ?: JSONObject.NULL).put("at", f.sourceAt).put("state", f.state).put("pinned", f.pinned))
        } })
        root.put("policies", JSONArray().also { a -> dao.policies().forEach { p ->
            a.put(JSONObject().put("key", p.contactKey).put("locked", p.locked).put("noAi", p.excludeFromAi).put("never", p.neverRecord))
        } })
        var audioCount = 0
        ArchiveCrypto.encrypting(out, passphrase).use { w ->
            ArchiveEntries.write(w, "memory.json", root.toString().toByteArray())
            if (includeAudio) for (c in convs) {
                val path = c.audioPath ?: continue; val key = c.audioKey ?: continue
                val reader = runCatching { audio.openReader(path, key) }.getOrNull() ?: continue
                reader.use { r ->
                    val stream = object : InputStream() {
                        var p = 0L
                        override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) <= 0) -1 else b[0].toInt() and 0xFF }
                        override fun read(b: ByteArray, off: Int, len: Int): Int { val n = r.read(p, b, off, len); if (n > 0) p += n; return n }
                    }
                    ArchiveEntries.write(w, "audio/${c.id}", r.size, stream)
                }
                audioCount++
            }
        }
        return Result(convs.size, audioCount)
    }

    /** Reads a .gdmem file from [file] (copied to app storage first by the caller). */
    suspend fun import(file: File, passphrase: CharArray): Result {
        val reader = ArchiveCrypto.open(StreamCipher.FileSource(file), passphrase)
        var json: JSONObject? = null
        val idMap = HashMap<Long, Long>()
        var audioCount = 0
        val pendingAudio = HashMap<Long, StoredAudio>()
        reader.use { r ->
            ArchiveEntries.read(r) { name, _, data ->
                when {
                    name == "memory.json" -> json = JSONObject(String(data.readBytes()))
                    name.startsWith("audio/") -> {
                        val oldId = name.removePrefix("audio/").toLongOrNull() ?: return@read
                        pendingAudio[oldId] = audio.importStream(data); audioCount++
                    }
                }
            }
        }
        val root = json ?: throw IOException("Archive has no conversations")
        if (root.optInt("format") != 1) throw IOException("Unsupported archive")
        val arr = root.getJSONArray("conversations")
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val oldId = o.getLong("id")
            val stored = pendingAudio.remove(oldId)
            val id = repo.create(o.getString("title"), Source.valueOf(o.getString("source")), o.getLong("startedAt"),
                runCatching { ZoneId.of(o.getString("zone")) }.getOrDefault(ZoneId.systemDefault()), stored, o.optStringOrNull("mime"),
                o.optStringOrNull("contactKey"), o.optStringOrNull("contactName"), o.optStringOrNull("number"))
            idMap[oldId] = id
            val e = dao.conversation(id)!!
            dao.update(e.copy(durationMs = o.optLong("durationMs"), favourite = o.optBoolean("favourite"), pinned = o.optBoolean("pinned"),
                archived = o.optBoolean("archived"), important = o.optBoolean("important"), noteEnc = o.optStringOrNull("note")?.let(cipher::encrypt),
                meSpeaker = if (o.isNull("meSpeaker")) null else o.optInt("meSpeaker"), speakers = o.optInt("speakers"), stage = Stage.DONE))
            val segs = o.optJSONArray("segments") ?: JSONArray()
            repo.saveTranscript(id, (0 until segs.length()).map { k ->
                val s = segs.getJSONObject(k)
                TranscriptLine(0, s.getInt("idx"), s.getLong("start"), s.getLong("end"), s.getInt("speaker"), s.optDouble("sc", 0.5).toFloat(),
                    s.getString("text"), if (s.isNull("conf")) null else s.getDouble("conf").toFloat(), false)
            })
            o.optStringOrNull("summary")?.let(::summaryFromJson)?.let { repo.saveSummary(id, it) }
            val acts = o.optJSONArray("actions") ?: JSONArray()
            val now = System.currentTimeMillis()
            dao.insertActions((0 until acts.length()).map { k ->
                val a = acts.getJSONObject(k)
                ActionEntity(conversationId = id, kind = a.getString("kind"), owner = "UNKNOWN", responsibleSpeaker = if (a.isNull("rs")) null else a.getInt("rs"),
                    textEnc = cipher.encrypt(a.getString("text")), dueAt = if (a.isNull("dueAt")) null else a.getLong("dueAt"), dueAmbiguous = a.optBoolean("amb"),
                    duePhraseEnc = a.optStringOrNull("phrase")?.let(cipher::encrypt), segmentIdx = a.getInt("seg"), startMs = a.getLong("start"),
                    confidence = a.optDouble("conf", 0.5).toFloat(), status = a.getString("status"), reminderId = null, contactKey = e.contactKey,
                    dedupeKey = a.optString("dedupe"), createdAt = now, updatedAt = now)
            })
        }
        pendingAudio.values.forEach { audio.delete(it.relPath) }
        val facts = root.optJSONArray("facts") ?: JSONArray()
        for (i in 0 until facts.length()) {
            val f = facts.getJSONObject(i); val now = System.currentTimeMillis()
            dao.insertFact(FactEntity(contactKey = f.getString("contactKey"), textEnc = cipher.encrypt(f.getString("text")),
                conversationId = if (f.isNull("conv")) null else idMap[f.getLong("conv")], segmentIdx = if (f.isNull("seg")) null else f.getInt("seg"),
                sourceAt = f.getLong("at"), state = f.getString("state"), pinned = f.optBoolean("pinned"), createdAt = now, updatedAt = now))
        }
        val pol = root.optJSONArray("policies") ?: JSONArray()
        for (i in 0 until pol.length()) {
            val p = pol.getJSONObject(i)
            dao.upsertPolicy(ContactPolicyEntity(p.getString("key"), p.optBoolean("locked"), p.optBoolean("noAi"), p.optBoolean("never")))
        }
        return Result(arr.length(), audioCount)
    }

    private fun JSONObject.optStringOrNull(k: String): String? = if (isNull(k) || !has(k)) null else getString(k)
}
