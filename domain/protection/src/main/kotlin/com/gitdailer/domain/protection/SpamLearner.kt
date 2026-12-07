package com.gitdailer.domain.protection

/**
 * The spam list that keeps itself up to date on the phone, from your own call log: no server, no
 * downloads. Number blocks that keep sending calls you decline or cut short are learned, and bursts of
 * similar numbers in a day are spotted. Pure, so it is tested.
 */
object SpamLearner {
    /** One earlier call: national digits, whether it went unanswered or lasted under 10 s, and whether the number is saved. */
    data class Seen(val digits: String, val date: Long, val unansweredOrShort: Boolean, val talked: Boolean, val saved: Boolean)

    private const val DAY = 86_400_000L

    /** Other unsaved numbers sharing the first 7 of [digits] that called in the last 24 hours. */
    fun campaignToday(seen: List<Seen>, digits: String, now: Long): Int {
        if (digits.length < 9) return 0
        val p = digits.take(digits.length - 3)
        return seen.filter { !it.saved && it.digits != digits && it.digits.length == digits.length && it.digits.startsWith(p) && now - it.date in 0 until DAY }
            .map { it.digits }.distinct().size
    }

    /**
     * Unsaved numbers in the same 10,000-number block as [digits] that, in the last 30 days, you only ever
     * declined, missed or cut short (never a real talk). Three or more marks the block as learned spam.
     */
    fun learnedBlock(seen: List<Seen>, digits: String, now: Long): Int {
        if (digits.length < 9) return 0
        val p = digits.take(digits.length - 4)
        return seen.filter { !it.saved && it.digits != digits && it.digits.length == digits.length && it.digits.startsWith(p) && now - it.date in 0 until 30 * DAY }
            .groupBy { it.digits }
            .count { (_, calls) -> calls.none { it.talked } && calls.all { it.unansweredOrShort } }
    }
}
