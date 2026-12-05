package com.gitdailer.domain.memory

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/**
 * A downloadable offline speech model (Vosk / Kaldi). Pinned by exact size and SHA-256: the file is
 * rejected unless both match, so a changed or tampered download is never unpacked.
 */
data class OfflineModel(
    val id: String,
    /** BCP-47 tags this model serves, best match first. */
    val languages: List<String>,
    val label: String,
    val url: String,
    val zipBytes: Long,
    val sha256: String,
    val unpackedBytes: Long,
    /** Top-level folder inside the zip. */
    val folder: String,
)

object OfflineModelCatalog {
    private const val BASE = "https://alphacephei.com/vosk/models/"
    const val SOURCE_HOST = "alphacephei.com"

    val MODELS = listOf(
        OfflineModel("en-in", listOf("en-IN"), "English (India) · Hinglish", BASE + "vosk-model-small-en-in-0.4.zip",
            37_573_330, "20663dcac4d5cb783a579c54d98339344a688e4ec6e1b4a4b059fd1235454cc7", 56_700_192, "vosk-model-small-en-in-0.4"),
        OfflineModel("hi", listOf("hi-IN", "hi"), "हिन्दी (Hindi)", BASE + "vosk-model-small-hi-0.22.zip",
            44_458_845, "7c50a10866889f0ac21d912c20537a055a597ed09fc1d3e5bcd798f9f0017e48", 82_084_166, "vosk-model-small-hi-0.22"),
        OfflineModel("en-us", listOf("en-US", "en-GB", "en"), "English (US/UK)", BASE + "vosk-model-small-en-us-0.15.zip",
            41_205_931, "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498", 70_898_967, "vosk-model-small-en-us-0.15"),
        OfflineModel("te", listOf("te-IN", "te"), "తెలుగు (Telugu)", BASE + "vosk-model-small-te-0.42.zip",
            60_544_249, "3e77b05becc7599a596ccebd8b22cb95eb4eca0cfca524827cdfbfd66af09497", 127_872_241, "vosk-model-small-te-0.42"),
        OfflineModel("gu", listOf("gu-IN", "gu"), "ગુજરાતી (Gujarati)", BASE + "vosk-model-small-gu-0.42.zip",
            108_054_987, "e87b7055e52b38a493a8308cf815b6fc05b9a89ef8aee18b4cbc2867cfc5f42a", 347_421_355, "vosk-model-small-gu-0.42"),
    )

    fun byId(id: String) = MODELS.firstOrNull { it.id == id }

    /**
     * The installed model to use for [tag] (null = the phone's language, [deviceTag]). Exact tag first,
     * then same language, then English (India) for any Indian English variant. Null if none fits: a Hindi
     * recording is never silently run through an English model.
     */
    fun forLanguage(tag: String?, deviceTag: String, installed: Set<String>): OfflineModel? {
        val want = (tag ?: deviceTag).replace('_', '-')
        val lang = want.substringBefore('-').lowercase()
        val usable = MODELS.filter { it.id in installed }
        return usable.firstOrNull { m -> m.languages.any { it.equals(want, ignoreCase = true) } }
            ?: usable.firstOrNull { m -> m.languages.any { it.substringBefore('-').equals(lang, ignoreCase = true) } }
    }
}

/** One recognised word with its time inside the utterance (seconds) and confidence (0..1). */
data class AsrWord(val word: String, val startSec: Float, val endSec: Float, val conf: Float)

data class AsrText(val text: String, val confidence: Float?, val words: List<AsrWord>)

/** Parses Vosk recognizer JSON (`{"result":[{"conf","start","end","word"}...],"text":"..."}`). */
object VoskJson {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(raw: String?): AsrText? {
        if (raw.isNullOrBlank()) return null
        val o = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        val words = (o["result"]?.let { runCatching { it.jsonArray }.getOrNull() } ?: emptyList()).mapNotNull { e ->
            val w = e as? JsonObject ?: return@mapNotNull null
            val word = w["word"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            AsrWord(word, w.num("start"), w.num("end"), w.num("conf", 1f).coerceIn(0f, 1f))
        }
        val text = o["text"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifEmpty { words.joinToString(" ") { it.word } }
        if (text.isEmpty()) return null
        return AsrText(text, words.takeIf { it.isNotEmpty() }?.map { it.conf }?.average()?.toFloat(), words)
    }

    /** Joins the pieces Vosk returns when it finds pauses inside one utterance. */
    fun merge(parts: List<AsrText>): AsrText? {
        if (parts.isEmpty()) return null
        val words = parts.flatMap { it.words }
        val conf = if (words.isNotEmpty()) words.map { it.conf }.average().toFloat() else parts.mapNotNull { it.confidence }.takeIf { it.isNotEmpty() }?.average()?.toFloat()
        return AsrText(parts.joinToString(" ") { it.text }.trim(), conf, words)
    }

    private fun JsonObject.num(k: String, default: Float = 0f) = this[k]?.jsonPrimitive?.floatOrNull ?: default
}

/** Guards unzipping against entries that would escape the target folder ("zip slip"). */
object SafeUnzip {
    /**
     * Where [entryName] goes under [root] after removing the model's top folder [strip], or null when
     * the entry is outside that folder, absolute, or climbs out with "..".
     */
    fun target(root: File, entryName: String, strip: String): File? {
        val name = entryName.replace('\\', '/')
        if (name.startsWith("/") || name.contains('\u0000')) return null
        val rel = when {
            name == "$strip/" || name == strip -> return null
            name.startsWith("$strip/") -> name.removePrefix("$strip/")
            else -> return null
        }
        if (rel.isEmpty() || rel.split('/').any { it == ".." }) return null
        val out = File(root, rel)
        val base = root.canonicalFile
        return out.takeIf { it.canonicalFile.path.startsWith(base.path + File.separator) }
    }
}
