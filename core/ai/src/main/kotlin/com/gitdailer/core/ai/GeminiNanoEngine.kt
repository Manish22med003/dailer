package com.gitdailer.core.ai

import com.gitdailer.core.common.AppLog
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel

/** Gemini Nano via ML Kit's Prompt API. Only present on phones whose AICore ships the model. */
internal class GeminiNanoEngine {
    private val model: GenerativeModel? by lazy { runCatching { Generation.getClient() }.onFailure { AppLog.w("nano client unavailable", it) }.getOrNull() }

    suspend fun state(): NanoState {
        val m = model ?: return NanoState.UNAVAILABLE
        return when (runCatching { m.checkStatus() }.getOrDefault(FeatureStatus.UNAVAILABLE)) {
            FeatureStatus.AVAILABLE -> NanoState.READY
            FeatureStatus.DOWNLOADABLE -> NanoState.DOWNLOADABLE
            FeatureStatus.DOWNLOADING -> NanoState.DOWNLOADING
            else -> NanoState.UNAVAILABLE
        }
    }

    suspend fun download(onProgress: suspend () -> Unit) {
        val m = model ?: return
        runCatching {
            m.download().collect { s ->
                if (s is DownloadStatus.DownloadCompleted || s is DownloadStatus.DownloadFailed) onProgress()
            }
        }.onFailure { AppLog.w("nano download failed", it) }
    }

    suspend fun generate(prompt: String): String? = model?.generateContent(prompt)?.candidates?.firstOrNull()?.text
}
