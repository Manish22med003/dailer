package com.gitdailer.feature.assistant

import com.gitdailer.data.local.replies.ReplyStatus
import org.json.JSONObject

/** Which voice the user's AI assistant speaks with: the user's own gender. The server binds the user's number to the matching agent. */
enum class AssistantVoice(val wire: String) { FEMALE("female"), MALE("male");
    companion object { fun from(wire: String?): AssistantVoice = entries.firstOrNull { it.wire == wire } ?: FEMALE }
}

/** "Right now I'm…": what the assistant tells callers, in general words only. Wire values match the Sarvam agent's `availability`. */
enum class Availability(val wire: String) {
    UNAVAILABLE("unavailable"), BUSY("busy"), IN_MEETING("in_meeting"), DRIVING("driving"), OUT_OF_OFFICE("out_of_office"),
    ON_HOLIDAY("on_holiday"), TRAVELLING("travelling"), UNWELL("unwell"), SLEEPING("sleeping"),
    // Added for the smart replies (17 Dec 2026). An old app reads an unknown name as UNAVAILABLE.
    AT_HOSPITAL("at_hospital"), IN_PRAYER("in_prayer"), IN_CLASS("in_class");
    companion object { fun from(wire: String?): Availability = entries.firstOrNull { it.wire == wire } ?: UNAVAILABLE }

    /**
     * The smart-reply status for this choice, straight from the choice (no text is read). General statuses are
     * "unknown" (no promise of "soon" or of a fixed time); the default that was never [chosen] is "none".
     */
    fun replyStatus(chosen: Boolean): ReplyStatus = when (this) {
        DRIVING -> ReplyStatus.DRIVING
        TRAVELLING -> ReplyStatus.TRAVEL
        SLEEPING -> ReplyStatus.ASLEEP
        AT_HOSPITAL -> ReplyStatus.HOSPITAL
        IN_PRAYER -> ReplyStatus.PRAYER
        IN_CLASS -> ReplyStatus.CLASS
        UNAVAILABLE -> if (chosen) ReplyStatus.UNKNOWN else ReplyStatus.NONE
        BUSY, IN_MEETING, OUT_OF_OFFICE, ON_HOLIDAY, UNWELL -> ReplyStatus.UNKNOWN
    }
}

/**
 * The smart-reply status from the stored "Right now I'm..." wire name. Nothing stored = "none". The default
 * ("unavailable") counts only when the owner picked it ([chosen]): the setup saves it without asking.
 */
fun replyStatusFor(wire: String?, chosen: Boolean): ReplyStatus =
    if (wire == null) ReplyStatus.NONE else Availability.from(wire).replyStatus(chosen)

/**
 * What the user tells their assistant about themselves. Pure, so it is tested.
 * Sent to `PUT /api/assistant/profile`; the server passes the same names to the Sarvam agent per call.
 */
data class AssistantProfile(
    val ownerName: String = "",
    val businessName: String = "",
    val ownerNote: String = "",
    val voice: AssistantVoice = AssistantVoice.FEMALE,
    val availability: Availability = Availability.UNAVAILABLE,
    /** When the user is back or free, in words: "Monday", "after 6 pm today". */
    val backOn: String = "",
    /** Facts the user allows the assistant to share: office hours, website, shop address. */
    val shareableInfo: String = "",
    /** The user's own mobile number: urgent and VIP calls are put through to it. */
    val myNumber: String = "",
    /** 1.3 business mode: the assistant answers common questions ([faq]) and can book appointments. */
    val businessMode: Boolean = false,
    /** "Question? Answer" lines the assistant may use. */
    val faq: String = "",
    val bookingOn: Boolean = false,
    /** When appointments can be booked ("Mon–Sat 10 am–6 pm, 30 minutes each"). */
    val bookingInfo: String = "",
) {
    /** A first name is required; the others are optional. */
    val isValid: Boolean get() = cleanName(ownerName) != null

    fun cleaned(): AssistantProfile = copy(
        ownerName = cleanName(ownerName).orEmpty(),
        businessName = businessName.trim().take(MAX_BUSINESS),
        ownerNote = ownerNote.trim().take(MAX_NOTE),
        backOn = backOn.trim().take(MAX_BACK_ON),
        shareableInfo = shareableInfo.trim().take(MAX_SHAREABLE),
        myNumber = AssistantCodes.normalise(myNumber).orEmpty(),
        faq = faq.trim().take(MAX_FAQ),
        bookingInfo = bookingInfo.trim().take(MAX_BOOKING),
    )

    fun toJson(): JSONObject = cleaned().let { p ->
        JSONObject()
            .put("owner_name", p.ownerName)
            .put("business_name", p.businessName)
            .put("owner_note", p.ownerNote)
            .put("voice", p.voice.wire)
            .put("availability", p.availability.wire)
            .put("back_on", p.backOn)
            .put("shareable_info", p.shareableInfo)
            .put("my_number", p.myNumber)
            .put("business_mode", p.businessMode)
            .put("faq", p.faq)
            .put("booking_on", p.bookingOn)
            .put("booking_info", p.bookingInfo)
    }

    companion object {
        const val MAX_NAME = 30
        const val MAX_BUSINESS = 60
        const val MAX_NOTE = 120
        const val MAX_BACK_ON = 40
        const val MAX_SHAREABLE = 300
        const val MAX_FAQ = 1500
        const val MAX_BOOKING = 300

        /** Trims and collapses spaces; null when empty or too long. */
        fun cleanName(input: String): String? =
            input.trim().replace(Regex("\\s+"), " ").takeIf { it.isNotEmpty() && it.length <= MAX_NAME }
    }
}
