package com.gitdailer.feature.memory

import com.gitdailer.core.recording.Recognised
import com.gitdailer.core.recording.TranscriptionEngine
import com.gitdailer.core.recording.UtteranceResult
import com.gitdailer.feature.memory.pipeline.MemoryProcessor
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.OutputStream

/** B1: the phone's recogniser returning nothing for clear speech must not end as "No speech found". */
@RunWith(RobolectricTestRunner::class)
class EngineFallbackTest {
    private class Fake(override val name: String, private val result: UtteranceResult) : TranscriptionEngine {
        var calls = 0
        override fun available() = true
        override suspend fun recognise(languageTag: String?, writeAudio: (OutputStream) -> Unit): UtteranceResult { calls++; return result }
    }
    private val text = UtteranceResult.Text(Recognised("call me after five", null))

    @Test fun phoneEngineHearsNothing_offlineEngineTranscribes() = runTest {
        val phone = Fake("phone", UtteranceResult.NoSpeech); val offline = Fake("offline", text)
        val (idx, r) = MemoryProcessor.recogniseWithFallback(listOf(phone, offline), 0) { it.recognise(null) {} }
        assertThat(r).isEqualTo(text)
        assertThat(idx).isEqualTo(1) // later utterances go straight to the engine that works
    }

    @Test fun engineErrorAlsoFallsBack() = runTest {
        val phone = Fake("phone", UtteranceResult.Error(5)); val offline = Fake("offline", text)
        assertThat(MemoryProcessor.recogniseWithFallback(listOf(phone, offline), 0) { it.recognise(null) {} }.second).isEqualTo(text)
    }

    @Test fun workingEngineIsNotRetried() = runTest {
        val phone = Fake("phone", text); val offline = Fake("offline", text)
        MemoryProcessor.recogniseWithFallback(listOf(phone, offline), 0) { it.recognise(null) {} }
        assertThat(offline.calls).isEqualTo(0)
    }

    @Test fun noEngineCanRead_reportsTheFailureNotSuccess() = runTest {
        val phone = Fake("phone", UtteranceResult.NoSpeech)
        val (idx, r) = MemoryProcessor.recogniseWithFallback(listOf(phone), 0) { it.recognise(null) {} }
        assertThat(idx).isEqualTo(0); assertThat(r).isEqualTo(UtteranceResult.NoSpeech)
    }

    @Test fun missingLanguageTakesTheOtherEnginesAnswer() = runTest {
        val phone = Fake("phone", UtteranceResult.LanguageUnavailable); val offline = Fake("offline", UtteranceResult.NoSpeech)
        assertThat(MemoryProcessor.recogniseWithFallback(listOf(phone, offline), 0) { it.recognise(null) {} }.second).isEqualTo(UtteranceResult.NoSpeech)
    }

    @Test fun failureStageIsNotNoSpeech() {
        assertThat(MemoryProcessor.TRANSCRIBE_FAILED).isEqualTo("transcribe")
    }
}
