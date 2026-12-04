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

class EditorMergeTest {
    private val numbers = com.gitdailer.core.phonenumber.PhoneNumbers()

    @Test fun mergeAddsOnlyNewValues_andKeepsExistingName() {
        val target = ContactDraft(givenName = "Asha", phones = listOf(DraftField("+91 98765 43210", 2)), emails = listOf(DraftField("a@x.com", 1)), note = "old")
        val typed = ContactDraft(givenName = "Ash", company = "Acme", phones = listOf(DraftField("09876543210", 2), DraftField("+91 99999 00000", 3)),
            emails = listOf(DraftField("A@X.com", 1), DraftField("b@y.com", 1)), note = "new", starred = true)
        val m = com.gitdailer.feature.contacts.editor.EditorMerge.merge(target, typed, "IN", numbers)
        assertThat(m.givenName).isEqualTo("Asha")
        assertThat(m.company).isEqualTo("Acme")
        assertThat(m.phones.map { it.value }).containsExactly("+91 98765 43210", "+91 99999 00000").inOrder()
        assertThat(m.emails.map { it.value }).containsExactly("a@x.com", "b@y.com").inOrder()
        assertThat(m.note).isEqualTo("old\nnew")
        assertThat(m.starred).isTrue()
    }

    @Test fun anniversaryIsValidated() {
        assertThat(EditorValidation.validate(ContactDraft(givenName = "A", anniversary = "2020-02-30"))).isEqualTo(EditorError.BIRTHDAY)
        assertThat(EditorValidation.validate(ContactDraft(givenName = "A", anniversary = "--06-01"))).isNull()
    }
}
