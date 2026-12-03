package com.gitdailer.feature.settings

import com.gitdailer.core.model.BlockRule
import com.gitdailer.core.model.RuleMatch

/** Validation for the rule editor, kept pure so it is unit-tested. */
object RuleValidation {
    enum class Error { PATTERN, COUNTRY, SCHEDULE }

    fun needsPattern(match: RuleMatch) = match == RuleMatch.EXACT || match == RuleMatch.PREFIX || match == RuleMatch.COUNTRY_CODE

    fun validate(rule: BlockRule): Error? {
        val digits = rule.pattern.count { it.isDigit() }
        when (rule.match) {
            RuleMatch.EXACT, RuleMatch.PREFIX -> if (digits < 2) return Error.PATTERN
            RuleMatch.COUNTRY_CODE -> if (digits !in 1..3) return Error.COUNTRY
            RuleMatch.HIDDEN, RuleMatch.UNKNOWN_CALLERS -> Unit
        }
        if ((rule.startMinute == null) != (rule.endMinute == null)) return Error.SCHEDULE
        if (rule.startMinute != null && rule.startMinute == rule.endMinute) return Error.SCHEDULE
        return null
    }

    /** Stores only what the engine reads: digits, plus a leading '+' for prefixes. */
    fun normalize(rule: BlockRule): BlockRule {
        val p = rule.pattern.trim()
        val pattern = when (rule.match) {
            RuleMatch.EXACT -> (if (p.startsWith("+")) "+" else "") + p.filter { it.isDigit() }
            RuleMatch.PREFIX -> (if (p.startsWith("+")) "+" else "") + p.filter { it.isDigit() }
            RuleMatch.COUNTRY_CODE -> p.filter { it.isDigit() }
            RuleMatch.HIDDEN, RuleMatch.UNKNOWN_CALLERS -> ""
        }
        return rule.copy(pattern = pattern, label = rule.label?.trim()?.takeIf { it.isNotEmpty() })
    }
}
