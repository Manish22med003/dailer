package com.gitdailer.feature.contacts

import com.gitdailer.core.model.ContactPhone
import com.gitdailer.core.model.ContactSummary
import com.gitdailer.feature.contacts.list.ContactSearch
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ContactSearchTest {
    private fun c(id: Long, name: String, label: String, vararg n: String) =
        ContactSummary(id, "k$id", name, null, null, false, n.map { ContactPhone(0, it, null, 2, null, false) }, indexLabel = label)

    private val list = listOf(c(1, "Ángela Ruiz", "A", "+34 600 111 222"), c(2, "Bob Stone", "B", "555-0100"), c(3, "123 Taxi", "#", "123"), c(4, "Anil Kumar", "A"))

    @Test fun accentInsensitive() { assertThat(ContactSearch.filter(list, "ange").map { it.id }).containsExactly(1L) }
    @Test fun tokenPrefix() { assertThat(ContactSearch.filter(list, "sto").map { it.id }).containsExactly(2L) }
    @Test fun numberDigits() { assertThat(ContactSearch.filter(list, "0100").map { it.id }).containsExactly(2L) }
    @Test fun emptyQueryReturnsAll() { assertThat(ContactSearch.filter(list, " ")).hasSize(4) }
    @Test fun sectionsHashLast() {
        val s = ContactSearch.sections(list)
        assertThat(s.map { it.label }).containsExactly("A", "B", "#").inOrder()
        assertThat(s.first().contacts.map { it.id }).containsExactly(1L, 4L)
    }
}

class ContactSearchWordsTest {
    private fun c(id: Long, name: String) =
        ContactSummary(id, "k$id", name, null, null, false, emptyList(), indexLabel = name.take(1))

    private val list = listOf(c(1, "SYK AO Amit kumar"), c(2, "Amit Shah"), c(3, "SYK Rahul"))

    @Test fun separateWordsAnyOrder() {
        assertThat(ContactSearch.filter(list, "syk amit").map { it.id }).containsExactly(1L)
        assertThat(ContactSearch.filter(list, "amit syk").map { it.id }).containsExactly(1L)
        assertThat(ContactSearch.filter(list, "amit").map { it.id }).containsExactly(1L, 2L)
    }
}
