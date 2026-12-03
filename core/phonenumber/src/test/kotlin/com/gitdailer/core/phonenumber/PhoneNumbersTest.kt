package com.gitdailer.core.phonenumber

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.Locale

class PhoneNumbersTest {
    private val p = PhoneNumbers()

    @Test fun `formats national numbers in home region`() {
        assertThat(p.format("4155550100", "US")).isEqualTo("(415) 555-0100")
        assertThat(p.format("+919876543210", "IN")).isEqualTo("098765 43210")
    }

    @Test fun `formats foreign numbers internationally`() {
        assertThat(p.format("+442079460958", "US")).isEqualTo("+44 20 7946 0958")
    }

    @Test fun `service codes are untouched`() {
        assertThat(p.format("*#06#", "US")).isEqualTo("*#06#")
        assertThat(p.format("112", "DE")).isEqualTo("112")
    }

    @Test fun `e164 conversion`() {
        assertThat(p.toE164("020 7946 0958", "GB")).isEqualTo("+442079460958")
        assertThat(p.toE164("abc", "GB")).isNull()
    }

    @Test fun `international detection uses sim region`() {
        assertThat(p.isInternational("+442079460958", "US")).isTrue()
        assertThat(p.isInternational("4155550100", "US")).isFalse()
        assertThat(p.isInternational("*123#", "US")).isFalse()
        assertThat(p.isInternational("+442079460958", null)).isFalse()
    }

    @Test fun `same number across formats`() {
        assertThat(p.isSameNumber("+1 415-555-0100", "(415) 555 0100", "US")).isTrue()
        assertThat(p.isSameNumber("4155550100", "4155550101", "US")).isFalse()
        assertThat(p.isSameNumber("", "", "US")).isTrue()
    }

    @Test fun `as you type formatting`() {
        val f = p.asYouTypeFormatter("US")
        assertThat(f.format("415555")).isEqualTo("415-555")
        assertThat(f.format("4155550100")).isEqualTo("(415) 555-0100")
        assertThat(f.format("*#06#")).isEqualTo("*#06#")
    }

    @Test fun `offline geocoding`() {
        assertThat(p.describeLocation("+442079460958", "US", Locale.ENGLISH)).isEqualTo("United Kingdom")
        assertThat(p.describeLocation("+442079460958", "GB", Locale.ENGLISH)).isEqualTo("London")
    }
}
