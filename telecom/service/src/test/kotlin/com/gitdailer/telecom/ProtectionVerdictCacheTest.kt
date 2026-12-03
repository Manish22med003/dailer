package com.gitdailer.telecom

import com.gitdailer.core.model.RuleAction
import com.gitdailer.domain.protection.Verdict
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ProtectionVerdictCacheTest {
    private val silence = Verdict(RuleAction.SILENCE, emptyList())

    @Test fun matchesAcrossFormatsByLastNineDigits() {
        val cache = ProtectionVerdictCache()
        cache.put("+1 (202) 555-0123", silence)
        assertThat(cache.get("2025550123")).isEqualTo(silence)
        assertThat(cache.get("+12025550199")).isNull()
    }

    @Test fun hiddenNumbersShareOneKey() {
        val cache = ProtectionVerdictCache()
        cache.put("", silence)
        assertThat(cache.get("")).isEqualTo(silence)
    }
}
