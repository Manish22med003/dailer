package com.gitdailer.data.local.replies

import com.gitdailer.core.model.ReplyGender
import com.gitdailer.core.model.ReplyLanguage
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Suggestions shown while editing a quick response, read from the real reply bank. */
@RunWith(RobolectricTestRunner::class) // org.json
class EditorSuggestionsTest {
    private val bank = ReplyBank.parse(File("src/main/assets/reply_bank.json").readText())

    @Test fun oneMessagePerSituationWithNoTimeToFill() {
        val s = bank.editorSuggestions(ReplyLanguage.ENGLISH, ReplyGender.NEUTRAL, emptyList())
        assertThat(s).hasSize(ReplyBank.EDITOR_KINDS.size)
        assertThat(s.none { "{time}" in it }).isTrue()
        assertThat(s.first()).isEqualTo("Sorry, I can't talk right now. I'll call you back soon.")
    }

    @Test fun savedMessagesAreNotOfferedAgain() {
        val first = bank.editorSuggestions(ReplyLanguage.ENGLISH, ReplyGender.NEUTRAL, emptyList()).first()
        val s = bank.editorSuggestions(ReplyLanguage.ENGLISH, ReplyGender.NEUTRAL, listOf("  " + first.uppercase()))
        assertThat(s).doesNotContain(first)
        assertThat(s.first()).isEqualTo("Busy right now. Will get back to you shortly.")
    }

    @Test fun followsTheReplyLanguageAndWording() {
        val hi = bank.editorSuggestions(ReplyLanguage.HINDI, ReplyGender.FEMALE, emptyList())
        assertThat(hi).hasSize(ReplyBank.EDITOR_KINDS.size)
        assertThat(hi.all { t -> t.any { it in '\u0900'..'\u097F' } }).isTrue()
        val male = bank.entries.filter { it.lang == "hi" && it.gender == "male" }.map { it.text }
        assertThat(hi.none { it in male }).isTrue()
    }
}
