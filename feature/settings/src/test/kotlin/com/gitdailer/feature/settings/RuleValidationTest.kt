package com.gitdailer.feature.settings

import com.gitdailer.core.model.BlockRule
import com.gitdailer.core.model.RuleAction
import com.gitdailer.core.model.RuleMatch
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RuleValidationTest {
    private fun r(m: RuleMatch, p: String = "", s: Int? = null, e: Int? = null) = BlockRule(match = m, pattern = p, action = RuleAction.BLOCK, startMinute = s, endMinute = e)

    @Test fun patternRequiredForNumberRules() {
        assertThat(RuleValidation.validate(r(RuleMatch.EXACT, "1"))).isEqualTo(RuleValidation.Error.PATTERN)
        assertThat(RuleValidation.validate(r(RuleMatch.PREFIX, "+1 415"))).isNull()
        assertThat(RuleValidation.validate(r(RuleMatch.HIDDEN))).isNull()
    }

    @Test fun countryCodeIsOneToThreeDigits() {
        assertThat(RuleValidation.validate(r(RuleMatch.COUNTRY_CODE, "+44"))).isNull()
        assertThat(RuleValidation.validate(r(RuleMatch.COUNTRY_CODE, "4444"))).isEqualTo(RuleValidation.Error.COUNTRY)
        assertThat(RuleValidation.validate(r(RuleMatch.COUNTRY_CODE, ""))).isEqualTo(RuleValidation.Error.COUNTRY)
    }

    @Test fun scheduleMustBeCompleteAndNonEmpty() {
        assertThat(RuleValidation.validate(r(RuleMatch.HIDDEN, s = 60))).isEqualTo(RuleValidation.Error.SCHEDULE)
        assertThat(RuleValidation.validate(r(RuleMatch.HIDDEN, s = 60, e = 60))).isEqualTo(RuleValidation.Error.SCHEDULE)
        assertThat(RuleValidation.validate(r(RuleMatch.HIDDEN, s = 22 * 60, e = 7 * 60))).isNull()
    }

    @Test fun normalizeKeepsPlusAndDigits() {
        assertThat(RuleValidation.normalize(r(RuleMatch.PREFIX, " +1 (415) ")).pattern).isEqualTo("+1415")
        assertThat(RuleValidation.normalize(r(RuleMatch.COUNTRY_CODE, "+44")).pattern).isEqualTo("44")
        assertThat(RuleValidation.normalize(r(RuleMatch.HIDDEN, "123")).pattern).isEmpty()
        assertThat(RuleValidation.normalize(r(RuleMatch.HIDDEN).copy(label = "  ")).label).isNull()
    }
}
