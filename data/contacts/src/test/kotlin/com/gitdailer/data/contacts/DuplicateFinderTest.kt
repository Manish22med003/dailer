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
        // Same number AND similar name ("Priya" / "Priya S" share no last-name initial, so number decides).
        assertThat(groups.single().reason).isEqualTo(DuplicateGroup.Reason.SAME_NUMBER)
        assertThat(groups.single().sharedNumber).isEqualTo("+91 98765 43210")
    }

    @Test fun `name and number together rank first`() {
        val groups = DuplicateFinder.find(listOf(
            c(1, "Anita Rao"), c(2, "Anita Rao (Work)"),
            c(3, "Dr. Vikram Shah", "+919811112222"), c(4, "Vikram Shah", "09811112222"),
        ))
        assertThat(groups.first().reason).isEqualTo(DuplicateGroup.Reason.NAME_AND_NUMBER)
        assertThat(groups.first().contacts.map { it.id }).containsExactly(3L, 4L)
        assertThat(groups[1].reason).isEqualTo(DuplicateGroup.Reason.SAME_NAME)
    }

    @Test fun `similar names`() {
        assertThat(DuplicateFinder.similar("Rahul S", "Rahul Sharma")).isTrue()
        assertThat(DuplicateFinder.similar("Rahul Sharma", "Rahul Sharmaa")).isTrue()
        assertThat(DuplicateFinder.similar("Rahul", "Rahul Verma")).isFalse()
        assertThat(DuplicateFinder.similar("Rahul Verma", "Rohit Verma")).isFalse()
        assertThat(DuplicateFinder.find(listOf(c(1, "Rahul S"), c(2, "Rahul Sharma"))).single().reason).isEqualTo(DuplicateGroup.Reason.SIMILAR_NAME)
    }

    @Test fun `chains of matches form one group`() {
        val groups = DuplicateFinder.find(listOf(c(1, "Meera", "9876500001"), c(2, "M Iyer", "9876500001", "9876500002"), c(3, "Meera Iyer", "9876500002")))
        assertThat(groups.single().contacts).hasSize(3)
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

    @Test fun `one edit check`() {
        assertThat(DuplicateFinder.withinOneEdit("sharma", "sharmaa")).isTrue()
        assertThat(DuplicateFinder.withinOneEdit("sharma", "sherma")).isTrue()
        assertThat(DuplicateFinder.withinOneEdit("sharma", "shrma")).isTrue()
        assertThat(DuplicateFinder.withinOneEdit("sharma", "verma")).isFalse()
        assertThat(DuplicateFinder.withinOneEdit("abcd", "abdc")).isFalse()
    }

    @Test fun `three thousand contacts stay fast`() {
        val first = listOf("Rahul", "Priya", "Amit", "Neha", "Vikram", "Anita", "Suresh", "Kavya", "Arjun", "Meera")
        val last = listOf("Sharma", "Verma", "Iyer", "Shah", "Rao", "Gupta", "Nair", "Das", "Khan", "Singh")
        val list = (0 until 3000).map { i -> c(i.toLong(), "${first[i % 10]} ${last[(i / 10) % 10]} $i", "+91 9${(100000000 + i * 7919L) % 1000000000}") }
        DuplicateFinder.find(list) // warm-up (JIT)
        val t0 = System.nanoTime()
        DuplicateFinder.find(list)
        val ms = (System.nanoTime() - t0) / 1_000_000
        println("duplicates 3000: $ms ms")
        assertThat(ms).isLessThan(2000L)
    }
}
