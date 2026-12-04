package com.gitdailer.core.phonenumber

/**
 * TRAI number series for commercial callers in India: promotional calls must come from 140-series
 * numbers, and banks, insurers and other regulated entities make service/transactional calls from
 * the 1600 series. Works offline from the number alone.
 */
object IndiaCallerSeries {
    enum class Kind { TELEMARKETING, REGISTERED_SERVICE }

    fun classify(number: String): Kind? {
        val digits = number.filter(Char::isDigit)
        val national = when {
            number.trim().startsWith("+") && digits.startsWith("91") -> digits.drop(2)
            number.trim().startsWith("+") -> return null // another country
            digits.startsWith("0091") -> digits.drop(4)
            digits.startsWith("0") -> digits.drop(1)
            else -> digits
        }
        return when {
            national.length == 10 && national.startsWith("1600") -> Kind.REGISTERED_SERVICE
            national.length in 10..13 && national.startsWith("140") -> Kind.TELEMARKETING
            else -> null
        }
    }
}
