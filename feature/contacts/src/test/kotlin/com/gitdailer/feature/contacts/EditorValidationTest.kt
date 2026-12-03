package com.gitdailer.feature.contacts

import com.gitdailer.data.contacts.ContactDraft
import com.gitdailer.data.contacts.DraftField
import com.gitdailer.feature.contacts.editor.EditorError
import com.gitdailer.feature.contacts.editor.EditorValidation
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class EditorValidationTest {
    @Test fun emptyDraftRejected() { assertThat(EditorValidation.validate(ContactDraft())).isEqualTo(EditorError.EMPTY) }
    @Test fun numberOnlyAccepted() { assertThat(EditorValidation.validate(ContactDraft(phones = listOf(DraftField("123"))))).isNull() }
    @Test fun nameOnlyAccepted() { assertThat(EditorValidation.validate(ContactDraft(givenName = "Ana"))).isNull() }
    @Test fun birthdays() {
        assertThat(EditorValidation.isValidBirthday("1990-05-14")).isTrue()
        assertThat(EditorValidation.isValidBirthday("--02-29")).isTrue()
        assertThat(EditorValidation.isValidBirthday("1990-13-01")).isFalse()
        assertThat(EditorValidation.isValidBirthday("14/05/1990")).isFalse()
        assertThat(EditorValidation.validate(ContactDraft(givenName = "A", birthday = "bad"))).isEqualTo(EditorError.BIRTHDAY)
    }
}
