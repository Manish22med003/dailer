package com.gitdailer.core.ai.heads

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Round 5 contact-matching rules (round 4 misses were mostly contact matching). */
class ContactMatchR5Test {
    private fun find(q: String, names: List<String>) = HeadsGuardrails.findContact(q, names)?.first

    @Test fun drTitleTellsTwoSameNamesApart() {
        val names = listOf("Dr Mehta Clinic", "Mehta Ji")
        assertThat(find("calls from dr mehta", names)).isEqualTo("Dr Mehta Clinic")
        assertThat(find("calls from doctor mehta", names)).isEqualTo("Dr Mehta Clinic")
        assertThat(find("calls from mehta ji", names)).isEqualTo("Mehta Ji")
        val anils = listOf("Dr. Anil Sharma", "Anil Kumar")
        assertThat(find("calls from dr anil", anils)).isEqualTo("Dr. Anil Sharma")
        assertThat(find("how long did I talk to Dr. Anil", anils)).isEqualTo("Dr. Anil Sharma")
        // Without a title it stays ambiguous: the app asks.
        assertThat(find("calls from anil", anils)).isNull()
    }

    @Test fun honorificsAreStripped() {
        val names = listOf("Verma", "Rohan")
        assertThat(find("calls from verma sahab", names)).isEqualTo("Verma")
        assertThat(find("calls from shri verma", names)).isEqualTo("Verma")
        assertThat(find("वर्मा साहब की कॉल", names)).isEqualTo("Verma")
    }

    @Test fun doctorAloneMeansTheOneDrContact() {
        val one = listOf("Dr. Sharma", "Rohan", "Mummy")
        for (q in listOf("calls from doctor", "calls from doctor sahab", "doctor sahab ko kitni call ki", "when did the doctor call",
                "how many calls from dr", "डॉक्टर साहब की कॉल")) {
            assertThat(find(q, one)).isEqualTo("Dr. Sharma")
        }
        assertThat(find("calls from doctor", listOf("Doctor Gupta", "Rohan"))).isEqualTo("Doctor Gupta")
    }

    @Test fun doctorAloneAsksWithZeroOrTwoDrContacts() {
        assertThat(find("calls from doctor", listOf("Rohan", "Drishti"))).isNull()
        assertThat(find("calls from doctor sahab", listOf("Dr. Sharma", "Dr Mehta Clinic", "Rohan"))).isNull()
    }

    @Test fun doctorWithAnotherNameIsNotTheDrContact() {
        // "dr sharma" is not Dr. Rao: an unknown name after the title must not fall back to the only doctor.
        assertThat(find("calls from dr sharma", listOf("Dr. Rao", "Drishti"))).isNull()
        assertThat(find("calls from doctor gupta", listOf("Dr. Rao"))).isNull()
        // Drishti is not a doctor just because her name starts with "dr".
        assertThat(find("calls from doctor", listOf("Drishti"))).isNull()
    }

    @Test fun relationWordsStillMapAndLongestLabelFirst() {
        assertThat(find("calls from mom", listOf("Mummy", "Rohan"))).isEqualTo("Mummy")
        assertThat(find("calls from rohan sharma", listOf("Rohan", "Rohan Sharma"))).isEqualTo("Rohan Sharma")
    }
}
