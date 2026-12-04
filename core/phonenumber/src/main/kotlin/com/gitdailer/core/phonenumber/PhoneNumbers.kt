package com.gitdailer.core.phonenumber

import com.google.i18n.phonenumbers.AsYouTypeFormatter
import com.google.i18n.phonenumbers.NumberParseException
import com.google.i18n.phonenumbers.PhoneNumberUtil
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberFormat
import com.google.i18n.phonenumbers.Phonenumber.PhoneNumber
import com.google.i18n.phonenumbers.geocoding.PhoneNumberOfflineGeocoder
import java.util.Locale

/**
 * Offline phone-number parsing, formatting and region logic built on libphonenumber.
 *
 * Region resolution order (see research report pitfall #6): SIM country → network country →
 * device locale. Callers pass the already-resolved region ISO code.
 */
class PhoneNumbers(private val util: PhoneNumberUtil = PhoneNumberUtil.getInstance()) {

    fun parse(number: String, regionIso: String?): PhoneNumber? = try {
        util.parse(number, regionIso?.uppercase() ?: UNKNOWN_REGION)
    } catch (_: NumberParseException) {
        null
    }

    /** Pretty national format for numbers in [regionIso], international otherwise. */
    fun format(number: String, regionIso: String?): String {
        if (number.isBlank() || !number.any { it.isDigit() } || isServiceCode(number)) return number
        val parsed = parse(number, regionIso) ?: return number
        if (!util.isPossibleNumber(parsed)) return number
        val numberRegion = util.getRegionCodeForNumber(parsed)
        val fmt = if (regionIso != null && numberRegion.equals(regionIso, ignoreCase = true)) {
            PhoneNumberFormat.NATIONAL
        } else PhoneNumberFormat.INTERNATIONAL
        return util.format(parsed, fmt)
    }

    fun toE164(number: String, regionIso: String?): String? {
        val parsed = parse(number, regionIso) ?: return null
        return if (util.isPossibleNumber(parsed)) util.format(parsed, PhoneNumberFormat.E164) else null
    }

    /** libphonenumber line type name (MOBILE, PREMIUM_RATE, VOIP, ...) for valid numbers, else null. */
    fun lineTypeName(number: String, regionIso: String?): String? {
        val parsed = parse(number, regionIso) ?: return null
        if (!util.isValidNumber(parsed)) return null
        return util.getNumberType(parsed).name
    }

    /** Digits of the national significant number ("9876543210" for +91 98765 43210), or null. */
    fun nationalDigits(number: String, regionIso: String?): String? =
        parse(number, regionIso)?.let { util.getNationalSignificantNumber(it) }?.takeIf { it.isNotEmpty() }

    /** Region (ISO 3166 alpha-2) the number belongs to, if determinable. */
    fun regionOf(number: String, defaultRegion: String?): String? {
        val parsed = parse(number, defaultRegion) ?: return null
        return util.getRegionCodeForNumber(parsed)?.takeIf { it != UNKNOWN_REGION }
    }

    /** True if [number] dialled from a SIM in [simRegion] goes to another country. */
    fun isInternational(number: String, simRegion: String?): Boolean {
        if (simRegion == null || isServiceCode(number)) return false
        val region = regionOf(number, simRegion) ?: return false
        return !region.equals(simRegion, ignoreCase = true)
    }

    /** Offline location description (e.g. "London", "California") or null. */
    fun describeLocation(number: String, regionIso: String?, locale: Locale = Locale.getDefault()): String? {
        val parsed = parse(number, regionIso) ?: return null
        if (!util.isValidNumber(parsed)) return null
        val userRegion = regionIso?.uppercase()
        return runCatching {
            PhoneNumberOfflineGeocoder.getInstance().getDescriptionForNumber(parsed, locale, userRegion)
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /**
     * The other person's local time, for numbers whose time zones all agree right now (one country
     * zone, or a region whose zones share the offset). Null for ambiguous numbers (e.g. a US mobile
     * that could be in any of six zones).
     */
    fun localTime(number: String, regionIso: String?, now: java.time.Instant = java.time.Instant.now()): java.time.ZonedDateTime? {
        val parsed = parse(number, regionIso) ?: return null
        if (!util.isValidNumber(parsed)) return null
        val zones = runCatching { com.google.i18n.phonenumbers.PhoneNumberToTimeZonesMapper.getInstance().getTimeZonesForNumber(parsed) }
            .getOrNull().orEmpty()
            .mapNotNull { runCatching { java.time.ZoneId.of(it) }.getOrNull() }
        if (zones.isEmpty()) return null
        val offsets = zones.map { it.rules.getOffset(now) }.toSet()
        return if (offsets.size == 1) now.atZone(zones.first()) else null
    }

    /** Loose equality used for grouping and caller matching. */
    fun isSameNumber(a: String, b: String, regionIso: String?): Boolean {
        if (a == b) return true
        val da = a.filter { it.isDigit() }
        val db = b.filter { it.isDigit() }
        if (da.isEmpty() || db.isEmpty()) return a.equals(b, ignoreCase = true)
        val pa = parse(a, regionIso)
        val pb = parse(b, regionIso)
        if (pa != null && pb != null) {
            return when (util.isNumberMatch(pa, pb)) {
                PhoneNumberUtil.MatchType.EXACT_MATCH, PhoneNumberUtil.MatchType.NSN_MATCH -> true
                PhoneNumberUtil.MatchType.SHORT_NSN_MATCH -> minOf(da.length, db.length) >= 7
                else -> false
            }
        }
        return da == db
    }

    fun asYouTypeFormatter(regionIso: String?): NumberInputFormatter =
        NumberInputFormatter(util.getAsYouTypeFormatter(regionIso?.uppercase() ?: UNKNOWN_REGION))

    companion object {
        const val UNKNOWN_REGION = "ZZ"

        /** MMI / USSD / secret codes and very short service numbers are shown verbatim. */
        fun isServiceCode(number: String): Boolean =
            number.startsWith("*") || number.startsWith("#") || number.contains('#') ||
                (number.length in 1..3 && number.all { it.isDigit() })
    }
}

/** Stateless wrapper: formats a whole raw string as the user typed it. */
class NumberInputFormatter internal constructor(private val formatter: AsYouTypeFormatter) {
    @Synchronized
    fun format(raw: String): String {
        if (raw.isEmpty() || PhoneNumbers.isServiceCode(raw) || raw.any { !it.isDigit() && it != '+' }) return raw
        formatter.clear()
        var out = raw
        for (ch in raw) out = formatter.inputDigit(ch)
        return out
    }
}
