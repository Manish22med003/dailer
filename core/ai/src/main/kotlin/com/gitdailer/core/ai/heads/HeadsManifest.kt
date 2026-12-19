package com.gitdailer.core.ai.heads

import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** One file of a model version, pinned by size and SHA-256 so any mirror is safe. */
data class HeadsFile(val name: String, val url: String, val size: Long, val sha256: String)

/**
 * `https://models.giantrock.org/dailer/manifest.json`: `{"version", "files": [{"name","url","size","sha256"}], "min_app_version"}`.
 * min_app_version is a versionCode (number) or a versionName ("1.5.0").
 */
data class HeadsManifest(val version: String, val files: List<HeadsFile>, val minAppVersion: String?) {
    fun supportsApp(versionCode: Long, versionName: String): Boolean {
        val min = minAppVersion?.trim().orEmpty()
        if (min.isEmpty()) return true
        min.toLongOrNull()?.let { return versionCode >= it }
        return compareVersions(versionName, min) >= 0
    }

    fun isNewerThan(installed: String?): Boolean = installed == null || compareVersions(version, installed) > 0

    companion object {
        const val URL = "https://models.giantrock.org/dailer/manifest.json"
        val REQUIRED = setOf(HeadsModel.MODEL, HeadsModel.TOKENIZER, HeadsModel.RUN, HeadsModel.CALIBRATION)
        private val NAME = Regex("[A-Za-z0-9._-]{1,64}")
        private val VERSION = Regex("[A-Za-z0-9._-]{1,40}")
        private val SHA = Regex("[0-9a-f]{64}")

        /** Null for anything malformed: a missing required file, a non-https URL, a bad hash, an odd file name. */
        fun parse(json: String): HeadsManifest? = runCatching {
            val o = JSONObject(json)
            val version = o.getString("version").takeIf { VERSION.matches(it) } ?: return null
            val arr = o.getJSONArray("files")
            val files = (0 until arr.length()).map { i ->
                val f = arr.getJSONObject(i)
                HeadsFile(f.getString("name"), f.getString("url"), f.getLong("size"), f.getString("sha256").lowercase())
            }
            if (files.any { !NAME.matches(it.name) || it.name.startsWith(".") || !it.url.startsWith("https://") || it.size <= 0 || !SHA.matches(it.sha256) }) return null
            if (files.map { it.name }.toSet().size != files.size || !files.map { it.name }.containsAll(REQUIRED)) return null
            val min = if (o.isNull("min_app_version")) null else o.opt("min_app_version")?.toString()
            HeadsManifest(version, files, min)
        }.getOrNull()

        /** Dotted numbers compared as numbers ("1.10" > "1.9"); other parts as text. */
        fun compareVersions(a: String, b: String): Int {
            val x = a.split('.', '-', '_'); val y = b.split('.', '-', '_')
            for (i in 0 until maxOf(x.size, y.size)) {
                val p = x.getOrElse(i) { "0" }; val q = y.getOrElse(i) { "0" }
                val c = if (p.toLongOrNull() != null && q.toLongOrNull() != null) p.toLong().compareTo(q.toLong()) else p.compareTo(q)
                if (c != 0) return c
            }
            return 0
        }

        fun verify(file: File, want: HeadsFile): Boolean = file.isFile && file.length() == want.size && sha256(file) == want.sha256

        fun sha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered(1 shl 16).use { input ->
                val buf = ByteArray(1 shl 16)
                while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
