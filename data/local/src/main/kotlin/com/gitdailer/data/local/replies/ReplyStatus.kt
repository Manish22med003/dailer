package com.gitdailer.data.local.replies

import java.text.Normalizer

/**
 * What the phone owner is doing, as far as the smart replies may know it. [NONE] = nothing set (today's replies);
 * [UNKNOWN] = something is set but it is not clear what, so no reply promises "soon" or a fixed time.
 */
enum class ReplyStatus(val wire: String) {
    NONE("none"), UNKNOWN("unknown"), DRIVING("driving"), CLASS("class"), PRAYER("prayer"), TRAVEL("travel"), GYM("gym"),
    HOSPITAL("hospital"), FUNERAL("funeral"), FILM("film"), EXAM("exam"), WEDDING("wedding"), ASLEEP("asleep"),
    BOARDING("boarding"), OVERNIGHT("overnight");

    companion object {
        // First: the phrase lists below are normalised with it while the companion is set up.
        private val NOT_KEPT = Regex("[^a-z0-9\u0900-\u0963]+")

        private val PHRASES: Map<ReplyStatus, List<String>> = mapOf(
            DRIVING to listOf("driving", "at the wheel", "gaadi chala raha", "gaadi chala rahi", "chala raha hoon", "chala rahi hoon", "drive kar raha",
                "drive kar rahi", "ड्राइविंग", "चला रहा हूँ", "चला रही हूँ", "ड्राइव कर रहा", "ड्राइव कर रही"),
            CLASS to listOf("in class", "lecture", "tuition", "class mein", "class chal", "coaching", "क्लास में", "क्लास चल", "लेक्चर", "ट्यूशन", "कोचिंग"),
            PRAYER to listOf("praying", "prayer", "temple", "mosque", "church", "gurudwara", "puja kar", "puja mein", "puja chal", "namaz", "mandir",
                "masjid", "पूजा कर", "पूजा में", "पूजा चल", "नमाज़", "प्रार्थना", "मंदिर", "मस्जिद", "चर्च", "गुरुद्वारे"),
            TRAVEL to listOf("travel", "travelling", "train", "on the bus", "metro", "safar", "bus mein", "सफ़र", "यात्रा", "ट्रेन", "बस में", "मेट्रो"),
            GYM to listOf("gym", "workout", "yoga", "kasrat", "जिम", "कसरत", "योग"),
            HOSPITAL to listOf("hospital", "icu", "surgery", "aspatal", "अस्पताल", "हॉस्पिटल", "आईसीयू", "ऑपरेशन"),
            FUNERAL to listOf("funeral", "cremation", "condolence", "antim sanskar", "shok sabha", "अंतिम संस्कार", "शोक सभा"),
            FILM to listOf("movie", "film", "cinema", "फ़िल्म", "मूवी", "सिनेमा"),
            EXAM to listOf("exam", "pariksha", "परीक्षा", "एग्ज़ाम"),
            WEDDING to listOf("wedding", "shaadi", "शादी"),
            ASLEEP to listOf("sleeping", "asleep", "so raha", "so rahi", "सो रहा", "सो रही"),
            BOARDING to listOf("boarding", "flight", "बोर्डिंग", "फ़्लाइट"),
            OVERNIGHT to listOf("overnight", "night train", "night bus", "raat ki train", "raat ki bus", "raat bhar ka safar", "रात की ट्रेन",
                "रात की बस", "रात भर का सफ़र"),
        ).mapValues { (_, l) -> l.map(::normalise) }

        private val DOUBT = listOf("or", "maybe", "not", "tomorrow", "over", "finished", "ended", "parked", "cancelled", "back from", "waiting",
            "licence", "license", "test", "ya", "shayad", "nahi", "kal", "khatam", "wapas", "cancel", "या", "शायद", "नहीं", "कल", "ख़त्म", "वापस",
            "रद्द", "लाइसेंस").map(::normalise)

        /** "Someone else is driving / sleeping": doubt for [DRIVING] and [ASLEEP]. */
        private val OTHER_PERSON = listOf("is driving", "is sleeping", "driver", "raha hai", "rahi hai", "rahe hain", "ड्राइवर", "रहा है", "रही है",
            "रहे हैं").map(::normalise)

        /** Lower case, NFD, no nukta, chandrabindu as anusvara; only a-z, 0-9 and Devanagari, one space between words and at each end. */
        fun normalise(text: String): String {
            val t = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace("\u093C", "").replace('\u0901', '\u0902')
            return " " + t.replace(NOT_KEPT, " ").trim() + " "
        }

        private fun String.has(phrase: String) = contains(phrase)

        /**
         * The status in the owner's own words. Whole phrases only, no guessing and no fuzzy matching
         * (spelling mistakes are the trained model's job): anything unclear is [UNKNOWN].
         */
        fun read(text: String?): ReplyStatus {
            if (text.isNullOrBlank()) return NONE
            val t = normalise(text)
            val found = PHRASES.filter { (_, phrases) -> phrases.any { t.has(it) } }.keys.toMutableSet()
            if (OVERNIGHT in found || BOARDING in found) found -= TRAVEL
            val status = found.singleOrNull() ?: return UNKNOWN
            if (DOUBT.any { t.has(it) }) return UNKNOWN
            if ((status == DRIVING || status == ASLEEP) && OTHER_PERSON.any { t.has(it) }) return UNKNOWN
            return status
        }
    }
}

/** Where the incoming screen gets the owner's status ("Right now I'm..." in the call assistant). */
interface ReplyStatusSource {
    suspend fun replyStatus(): ReplyStatus
}
