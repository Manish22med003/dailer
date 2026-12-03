package com.gitdailer.data.contacts

import com.gitdailer.core.model.ContactPhone
import com.gitdailer.core.model.ContactSummary
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DuplicateFinderTest {
    private fun c(id: Long, name: String, vararg numbers: String) = ContactSummary(
        id, "lk$id", name, null, null, false, numbers.mapIndexed { i, n -> ContactPhone(i.toLong(), n, null, 2, null, i == 0) },
    )

    @Test fun `same number in different formats is a duplicate`() {
        val groups = DuplicateFinder.find(listOf(c(1, "Priya", "+91 98765 43210"), c(2, "Priya S", "098765-43210"), c(3, "Other", "123456789")))
        assertThat(groups).hasSize(1)
        assertThat(groups.single().contacts.map { it.id }).containsExactly(1L, 2L)
        assertThat(groups.single().reason).isEqualTo(DuplicateGroup.Reason.SAME_NUMBER)
    }

    @Test fun `same name ignoring accents order and case`() {
        val groups = DuplicateFinder.find(listOf(c(1, "José Álvarez"), c(2, "alvarez, jose"), c(3, "Al")))
        assertThat(groups.single().reason).isEqualTo(DuplicateGroup.Reason.SAME_NAME)
    }

    @Test fun `short numbers are ignored`() {
        assertThat(DuplicateFinder.find(listOf(c(1, "A", "100"), c(2, "B", "100")))).isEmpty()
    }

    @Test fun `index labels`() {
        assertThat(ProviderContactsRepository.indexLabelFor("Émile")).isEqualTo("E")
        assertThat(ProviderContactsRepository.indexLabelFor("123")).isEqualTo("#")
        assertThat(ProviderContactsRepository.indexLabelFor("")).isEqualTo("#")
    }
}
