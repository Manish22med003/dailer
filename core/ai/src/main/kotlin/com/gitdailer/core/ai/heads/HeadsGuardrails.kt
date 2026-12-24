package com.gitdailer.core.ai.heads

import java.text.Normalizer
import java.util.Locale
import kotlin.math.exp
import kotlin.math.roundToLong

/**
 * Kotlin port of `ml/dailer-heads/reference/guardrails.py`: the model only labels, code reads every number and has the
 * last word. Function names follow the Python ones so the two can be compared line by line (HeadsGoldenTest).
 */
object HeadsGuardrails {
    // ------------------------------------------------------------------ text
    fun norm(s: String): String {
        val n = Normalizer.normalize(s, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
            .replace("\u093c", "").replace('\u0901', '\u0902').replace('\u2019', '\'')
        val sb = StringBuilder(n.length)
        var i = 0
        while (i < n.length) {
            val cp = n.codePointAt(i)
            val d = if (Character.isDigit(cp)) Character.digit(cp, 10) else -1
            if (d >= 0) sb.append(('0' + d)) else sb.appendCodePoint(cp)
            i += Character.charCount(cp)
        }
        return sb.toString()
    }

    private const val WORD = "[0-9A-Za-z_\\u00c0-\\u024f\\u0900-\\u0963\\u0970-\\u097f']"
    private val NON_WORD = Regex("(?<![0-9])\\.|\\.(?![0-9])|[^0-9A-Za-z\\u00c0-\\u024f\\u0900-\\u0963\\u0970-\\u097f'.<>]")

    fun words(s: String): String = " " + NON_WORD.replace(norm(s), " ").split(' ').filter { it.isNotEmpty() }.joinToString(" ") + " "

    /** Python re.escape (3.7+). */
    private fun escape(s: String): String = buildString {
        for (c in s) { if (c in "()[]{}?*+-|^$\\.&~# \t\n\r\u000b\u000c") append('\\'); append(c) }
    }

    private fun alt(vararg items: String): String = alt(items.toList())
    private fun alt(items: Collection<String>): String =
        "(?:" + items.map { escape(norm(it)).replace("\\ ", " +") }.sortedByDescending { it.length }.joinToString("|") + ")"

    private fun rx(body: String) = Regex("(?<!$WORD)$body(?!$WORD)")

    // ------------------------------------------------------------------ period
    private val THIS = alt("this", "current", "is", "iss", "इस")
    private val LAST = alt("last", "previous", "past", "pichle", "pichhle", "pichla", "pichhla", "pichli", "pichhli", "beete", "gaye", "गए", "पिछले", "पिछला", "पिछली", "बीते", "बीता")
    private val UNIT = linkedMapOf(
        "WEEK" to alt("week", "weeks", "wk", "hafte", "hafta", "hafton", "haftey", "हफ्ते", "हफ्ता", "हफ्तों", "सप्ताह"),
        "MONTH" to alt("month", "months", "mahine", "mahina", "mahinay", "maheene", "महीने", "महीना", "माह"),
        "YEAR" to alt("year", "years", "saal", "sal", "साल", "वर्ष"),
    )
    private val COUNT = linkedMapOf("2" to 2, "two" to 2, "do" to 2, "दो" to 2, "3" to 3, "three" to 3, "teen" to 3, "तीन" to 3, "4" to 4, "four" to 4, "char" to 4, "chaar" to 4, "चार" to 4)
    private val AGO = alt("ago", "back", "pehle", "pahle", "phle", "पहले")
    private val DAY2 = rx(alt("day before yesterday", "day b4 yesterday", "parso", "parson", "parsoon", "parsun", "परसों"))
    private val TILL_TODAY = rx("(?:" + alt("aaj tak", "aj tak", "aaj tk", "आज तक") + "|" + alt("till", "until", "upto", "up to") + " +" + alt("today") + ")")
    private val YESTERDAY = rx(alt("yesterday", "kal", "कल"))
    private val TODAY = rx(alt("today", "aaj", "आज"))
    private val DAYS_AGO = rx("([0-9]+|" + alt(COUNT.keys) + ") +(?:days?|din|दिन) +" + AGO)
    private val UNIT_AGO = UNIT.mapValues { (_, u) -> rx("([0-9]+|" + alt(COUNT.keys) + ") +$u +$AGO") }
    private val UNIT_BEFORE_LAST = UNIT.mapValues { (_, u) -> rx("$u before last|$LAST +(?:se|से|to) +$LAST +$u") }
    private val UNIT_LAST = UNIT.mapValues { (_, u) -> rx("$LAST +$u") }
    private val UNIT_THIS = UNIT.mapValues { (_, u) -> rx("$THIS +$u") }

    private fun count(g: String): Int? = COUNT[g] ?: g.takeIf { s -> s.isNotEmpty() && s.all { it in '0'..'9' } }?.toIntOrNull()

    /** The period written in the question ("WEEK" to -1), or null when there is none or more than one. */
    fun readPeriod(text: String): Pair<String, Int>? {
        var q = TILL_TODAY.replace(words(text), " ")
        val found = LinkedHashSet<Pair<String, Int>>()
        if (DAY2.containsMatchIn(q)) { found += "DAY" to -2; q = DAY2.replace(q, " ") }
        DAYS_AGO.find(q)?.let { m -> count(m.groupValues[1])?.takeIf { it != 0 }?.let { found += "DAY" to -it } }
        for (p in UNIT.keys) {
            UNIT_AGO.getValue(p).findAll(q).forEach { m -> count(m.groupValues[1])?.takeIf { it != 0 }?.let { found += p to -it } }
            if (UNIT_BEFORE_LAST.getValue(p).containsMatchIn(q)) found += p to -2
            else if (UNIT_LAST.getValue(p).containsMatchIn(q)) found += p to -1
            if (UNIT_THIS.getValue(p).containsMatchIn(q)) found += p to 0
        }
        if (YESTERDAY.containsMatchIn(q)) found += "DAY" to -1
        if (TODAY.containsMatchIn(q)) found += "DAY" to 0
        return found.singleOrNull()
    }

    // ------------------------------------------------------------------ filters the query format cannot express
    private val UNSUPPORTED = rx("(?:" + listOf(
        alt("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday", "weekend", "weekends", "somwar", "somvar", "mangalwar",
            "budhwar", "guruwar", "shukrawar", "shukravar", "shaniwar", "shanivar", "raviwar", "ravivar", "itwar", "सोमवार", "मंगलवार", "बुधवार", "गुरुवार",
            "शुक्रवार", "शनिवार", "रविवार", "इतवार"),
        "[0-9]{1,2}(?:[:.][0-9]{2})? *(?:am|pm|a\\.m|p\\.m|baje|o'clock|बजे)",
        alt("last", "past", "pichle", "pichhle", "पिछले") + " +[0-9]+ +(?:days?|weeks?|months?|years?|din|hafte|mahine|saal|दिन|हफ्ते|महीने|साल)",
    ).joinToString("|") + ")")

    fun unsupportedFilter(text: String): String? = UNSUPPORTED.find(words(text))?.value?.trim()

    // ------------------------------------------------------------------ call type
    private val TYPE = linkedMapOf(
        "MISSED" to rx(alt("missed", "unanswered", "miss hui", "मिस्ड", "छूटी")),
        "REJECTED" to rx(alt("rejected", "declined", "reject ki", "kaati", "रिजेक्ट", "काटी")),
        "INCOMING" to rx(alt("incoming", "इनकमिंग")),
        "OUTGOING" to rx(alt("outgoing", "dialled", "dialed", "आउटगोइंग")),
    )

    fun readType(text: String): String? {
        val q = words(text)
        return TYPE.filter { it.value.containsMatchIn(q) }.keys.singleOrNull()
    }

    private val SPENT = Regex("(?:ghante|ghanto|waqt|time|samay|din|घंटे|घंटों|वक्त|समय|दिन) +$")
    private val MISSED_RX = rx("(?:" + alt("missed", "miss", "miss hui", "miss ho", "unanswered", "not answered", "didn't answer", "didnt answer", "did not answer", "not answer",
        "didn't pick", "didnt pick", "did not pick", "not pick", "couldn't pick", "couldnt pick", "could not pick", "fail to pick", "failed to pick",
        "couldn't take", "couldnt take", "could not take", "couldn't answer", "could not answer", "never picked", "never answered", "without me picking",
        "without picking", "let ring out", "let it ring", "rang out", "pick nahi", "pick up nahi", "nahi uthaya", "nahi uthayi", "nahi uthaye", "nahi uthai",
        "nahi utha", "nahin utha", "utha nahi", "utha nahin", "uthaya nahi", "uthayi nahi", "uthaye nahi", "uthaye hi nahi", "uthayi hi nahi", "uthana reh",
        "uthana rah", "chhoot", "chhut", "chhooti", "chhuti", "chhoota", "chhoote", "chhuta", "chhute", "chuti", "choot", "मिस", "मिस्ड", "छूट", "छूटी", "छूटीं",
        "छूटा", "छूटे", "नहीं उठा", "नहीं उठाई", "नहीं उठाया", "नहीं उठाए", "उठा नहीं", "उठा न", "उठाना रह", "जवाब नहीं", "अनुत्तरित", "अनसुनी", "अनसुने",
        "अनसुना") + ")")
    private val REJECTED_RX = rx("(?:" + alt("rejected", "reject", "rejects", "rejecting", "declined", "decline", "declining", "turned down", "turned away", "hung up on", "hang up on",
        "cut off", "dismissed", "knock back", "knocked back", "cutting", "kaat", "kaati", "kaata", "kaate", "kaat di", "cut kiya", "cut ki",
        "cut kar", "thukraya", "thukrayi", "thukraye", "thukra", "रिजेक्ट", "ठुकराई", "ठुकराया", "ठुकराए", "ठुकराईं", "अस्वीकार", "अस्वीकृत") +
        "|काट[\\u0900-\\u0963]*)")

    /** MISSED or REJECTED when exactly one of the two word lists matches, else null (the model decides). */
    fun readOutcome(text: String): String? {
        val q = words(text)
        val m = MISSED_RX.containsMatchIn(q)
        val r = REJECTED_RX.findAll(q).any { !SPENT.containsMatchIn(q.substring(0, it.range.first)) }
        return if (m && !r) "MISSED" else if (r && !m) "REJECTED" else null
    }

    // ------------------------------------------------------------------ durations
    private val NUM: Map<String, Double> = LinkedHashMap<String, Double>().apply {
        listOf("half an" to .5, "half a" to .5, "half" to .5, "quarter of an" to .25, "an" to 1.0, "one" to 1.0, "a" to 1.0, "two" to 2.0, "three" to 3.0,
            "four" to 4.0, "five" to 5.0, "ten" to 10.0, "fifteen" to 15.0, "twenty" to 20.0, "thirty" to 30.0, "forty" to 40.0, "forty five" to 45.0,
            "sixty" to 60.0, "ninety" to 90.0, "one and a half" to 1.5, "aadha" to .5, "aadhe" to .5, "adha" to .5, "adhe" to .5, "ek" to 1.0, "do" to 2.0,
            "teen" to 3.0, "char" to 4.0, "chaar" to 4.0, "paanch" to 5.0, "panch" to 5.0, "das" to 10.0, "pandrah" to 15.0, "bees" to 20.0, "tees" to 30.0,
            "dedh" to 1.5, "dhai" to 2.5, "आधा" to .5, "आधे" to .5, "एक" to 1.0, "दो" to 2.0, "तीन" to 3.0, "चार" to 4.0, "पांच" to 5.0, "पाँच" to 5.0,
            "दस" to 10.0, "पंद्रह" to 15.0, "पन्द्रह" to 15.0, "बीस" to 20.0, "तीस" to 30.0, "डेढ़" to 1.5, "ढाई" to 2.5).forEach { (k, v) -> put(norm(k), v) }
    }
    private const val W = "[\\p{L}\\p{N}_]" // Python's \w
    private val N = "([0-9]+(?:\\.[0-9]+)?|" + alt(NUM.keys) + ")"
    private const val U = "(hours?|hrs?|h|ghant$W*|ghnt$W*|घंट[\\u0900-\\u0963]*|घण्ट[\\u0900-\\u0963]*|min$W*|mnts?|m|मिनट[\\u0900-\\u0963]*|मिनिट[\\u0900-\\u0963]*|sec$W*|s|सेकंड[\\u0900-\\u0963]*|सेकेंड[\\u0900-\\u0963]*)"
    private const val GAP = "(?:(?<=[0-9])[ -]*|(?<![0-9])[ -]+(?![hms](?!$WORD)))"
    private val DUR = Regex("(?<!$WORD)$N$GAP$U(?!$WORD)")
    private val PAIR = Regex("(?<!$WORD)$N(?:$GAP$U)? *(?:and|to|se|aur|से|और|-) *$N$GAP$U(?!$WORD)")
    private val BETWEEN = rx(alt("between", "from", "beech", "bich", "बीच"))
    private val MORE_B = Regex(alt("longer than", "more than", "over", "above", "at least", "greater than", ">", "exceeding", "beyond", "minimum", "kam se kam", "कम से कम") + "(?: +a)? *$")
    private val LESS_B = Regex(alt("shorter than", "less than", "under", "below", "at most", "<", "within", "maximum", "up to", "upto", "fewer than", "zyada se zyada", "jyada se jyada", "ज्यादा से ज्यादा", "अधिक से अधिक") + "(?: +a)? *$")
    private val MORE_A = Regex("^ *(?:or more|or longer|plus|\\+|(?:se|से) +" + alt("zyada", "jyada", "jada", "zada", "ziyada", "lambi", "lambe", "lamba", "upar", "badi", "adhik",
        "ज्यादा", "लंबी", "लम्बी", "लंबे", "ऊपर", "अधिक", "बड़ी") + ")(?!$WORD)")
    private val LESS_A = Regex("^ *(?:or less|or shorter|(?:se|से) +" + alt("kam", "chhoti", "choti", "chhote", "chote", "neeche", "niche", "कम", "छोटी", "छोटे", "नीचे") + ")(?!$WORD)")

    private fun minutes(num: String, unit: String): Double {
        val key = num.split(' ').filter { it.isNotEmpty() }.joinToString(" ")
        val v = NUM[key] ?: num.toDouble()
        return when (unit[0]) { 'h', 'g', 'घ' -> v * 60; 's', 'स' -> v / 60; else -> v }
    }

    data class Duration(val minutes: Double, val direction: String?, val number: String, val text: String)

    /** Every duration with the direction its own words give ("min" / "max" / null), and an explicit range in minutes. */
    fun readDurations(text: String): Pair<List<Duration>, Pair<Double, Double>?> {
        val q = words(text)
        if (BETWEEN.containsMatchIn(q)) {
            PAIR.find(q)?.let { m ->
                val g = m.groupValues
                val a = minutes(g[1], g[2].ifEmpty { g[4] }); val b = minutes(g[3], g[4])
                return emptyList<Duration>() to (minOf(a, b) to maxOf(a, b))
            }
        }
        val out = DUR.findAll(q).map { m ->
            val before = q.substring(0, m.range.first); val after = q.substring(m.range.last + 1)
            val d = if (MORE_B.containsMatchIn(before) || MORE_A.containsMatchIn(after)) "min"
                else if (LESS_B.containsMatchIn(before) || LESS_A.containsMatchIn(after)) "max" else null
            Duration(minutes(m.groupValues[1], m.groupValues[2]), d, m.groupValues[1], m.value)
        }.toList()
        return out to null
    }

    // ------------------------------------------------------------------ person
    private val RELATIONS: List<List<String>> = listOf(
        listOf("mom", "mum", "mummy", "mumma", "mommy", "mother", "maa", "ma", "amma", "ammi", "mata ji", "मम्मी", "माँ", "मां", "अम्मा", "अम्मी", "माता जी"),
        listOf("dad", "daddy", "papa", "father", "pita ji", "pitaji", "abbu", "appa", "पापा", "पिता जी", "पिताजी", "अब्बू", "डैडी"),
        listOf("bhai", "bhaiya", "bhaiyya", "brother", "bro", "भाई", "भैया"), listOf("didi", "sister", "behen", "दीदी", "बहन"),
        listOf("wife", "biwi", "patni", "पत्नी", "बीवी"), listOf("husband", "pati", "पति"),
        // round 5: family relations a phone often saves as the contact name, in both scripts ("मामा जी" -> Mama)
        listOf("nana", "nanaji", "नाना", "नानाजी"), listOf("nani", "naniji", "नानी"), listOf("dada", "dadaji", "दादा", "दादाजी"), listOf("dadi", "dadiji", "दादी"),
        listOf("mama", "mamu", "mamaji", "मामा", "मामू", "मामाजी"), listOf("mami", "mamiji", "मामी"), listOf("chacha", "chachu", "chachaji", "चाचा", "चाचू", "चाचाजी"),
        listOf("chachi", "चाची"), listOf("mausa", "mausaji", "मौसा", "मौसाजी"), listOf("mausi", "masi", "मौसी", "मासी"), listOf("bua", "buaji", "बुआ"),
        listOf("fufa", "phupha", "fufaji", "फूफा", "फूफाजी"), listOf("tau", "tauji", "ताऊ", "ताऊजी"), listOf("tai", "taiji", "ताई"), listOf("bhabhi", "bhabhiji", "भाभी"),
        listOf("jiju", "jija", "jijaji", "जीजू", "जीजा", "जीजाजी"), listOf("sasur", "sasurji", "ससुर"), listOf("saas", "सास"), listOf("bahu", "बहू"),
        listOf("uncle", "अंकल"), listOf("aunty", "auntie", "आंटी"), listOf("sir", "सर"), listOf("madam", "मैडम"),
    ).map { g -> g.map(::norm) }
    // round 5: sahab / saheb / sahib / saab are honorifics like "ji"
    private val TITLES = listOf("dr", "doctor", "doc", "mr", "mrs", "ms", "ji", "jee", "sir", "madam", "uncle", "aunty", "bhai", "bhaiya", "didi", "the", "my", "mera", "meri", "mere",
        "sahab", "saheb", "sahib", "saab",
        "डॉ", "डॉक्टर", "डाक्टर", "जी", "अंकल", "आंटी", "भाई", "दीदी", "श्री", "मेरे", "मेरी", "मेरा", "साहब", "साब", "साहिब").map(::norm).toSet()
    private val DEVA: Map<Char, String> = HashMap<Char, String>().apply {
        "कखगघङचछजझञटठडढणतथदधनपफबभमयरलवशषसहळ".toList().zip("k k g g n c c j j n t t d d n t t d d n p f b b m y r l v s s s h l".split(' ')).forEach { (c, s) -> put(c, s) }
        put('ं', "n")
        "ऑअआइईउएओऐऔऊ".forEach { put(it, "a") }
    }
    private val COMMON_WORDS: Set<String> = (listOf("wala", "wale", "wali", "waala", "waale", "waali", "banda", "bande", "bandi", "log", "logon", "logo", "person", "people", "guy", "caller",
        "contact", "number", "वाला", "वाले", "वाली", "बंदा", "बंदे", "लोग", "लोगों", "कॉलर", "नंबर") +
        // round 5: everyday Hindi words that spell like a Latin contact once labels read "c" as k ("कुछ" = Coach), and duration units
        listOf("कुछ", "देखना", "देखो", "थोड़ा", "वैसे") +
        listOf("min", "mins", "minat", "minit", "minute", "minutes", "mnt", "mnts", "sec", "secs", "second", "seconds", "hr", "hrs", "hour", "hours",
            "ghanta", "ghante", "ghanton", "मिनट", "मिनटों", "मिनिट", "मिनिटों", "सेकंड", "सेकेंड", "घंटा", "घंटे", "घंटों")).map(::norm).toSet()
    private val DEVA_ANY = Regex("[\\u0900-\\u097f]")
    private val APOS_S = Regex("'s(?!$W)")
    private val SOFT_C = Regex("c(?=[eiy])")
    private val INNER_VOWEL = Regex("(?<!^)[aeiou']")
    private val FIRST_VOWEL = Regex("^[aeiou]")
    private val REPEAT = Regex("(.)\\1+")
    private val ANUSVARA_M = Regex("ं(?=[पफबभम])")
    private val VOWEL_W = Regex("(?<=[aeiou])w(?![aeiou])")
    private val CONSONANT_Y = Regex("(?<=[b-df-hj-np-tv-xz])y(?![aeiou])")
    private val HARD_C = Regex("c(?!h)")
    private val END_EY = Regex("ey$")
    private val END_NH = Regex("ंह$")
    private val END_Y = Regex("(?<=[b-df-hj-np-tv-xz])y$")

    /**
     * Consonants only, the same for Latin and Devanagari spellings of one name: Rohan, रोहन -> rhn. [name]: a contact label (round 5:
     * the Latin name-spelling rules are used on contact labels only).
     */
    fun skeleton(word: String, name: Boolean = false): String {
        var w = norm(word)
        val s: String
        if (DEVA_ANY.containsMatchIn(w)) {
            w = w.replace("क्ष", "क्स").replace("ज्ञ", "ग्य")
            w = ANUSVARA_M.replace(w, "म")
            w = END_NH.replace(w, "ंग") // round 6: a word-final "ंह" sounds "ng" (सिंह = Singh)
            s = buildString { for (c in w) append(DEVA[c] ?: if (c.code < 128 && c.isLetterOrDigit()) c.toString() else "") }
        } else {
            if (name) {
                w = END_EY.replace(w, "e") // round 6: a word-final "ey" is a vowel (Pandey = पांडे)
                w = VOWEL_W.replace(w, "")
                w = CONSONANT_Y.replace(w, "i")
            }
            w = w.replace("chh", "ch")
            w = SOFT_C.replace(w, "s")
            if (name) w = HARD_C.replace(w, "k")
            for ((a, b) in listOf("ph" to "f", "ck" to "k", "sch" to "s", "sh" to "s", "ch" to "c", "th" to "t", "dh" to "d", "bh" to "b", "gh" to "g", "kh" to "k",
                    "jh" to "j", "z" to "j", "w" to "v", "q" to "k", "x" to "ks")) w = w.replace(a, b)
            s = FIRST_VOWEL.replace(INNER_VOWEL.replace(w, ""), "a")
        }
        return REPEAT.replace(s, "$1")
    }

    /** The skeletons a contact-label word may match: the plain one, and the named one when it keeps at least 3 consonants. */
    private fun labelSkeletons(x: String): Set<String> {
        val plain = skeleton(x); val named = skeleton(x, name = true)
        return if (named.length >= 3) setOf(plain, named) else setOf(plain)
    }

    private val MATRA = mapOf('ा' to "a", 'ि' to "i", 'ी' to "i", 'ु' to "u", 'ू' to "u", 'े' to "e", 'ै' to "e", 'ो' to "o", 'ौ' to "o", 'आ' to "a", 'इ' to "i",
        'ई' to "i", 'उ' to "u", 'ऊ' to "u", 'ए' to "e", 'ओ' to "o")

    /** The vowel a name ends with (a / i / u / e / o), or "-" when it ends with a consonant: Deepak -, Deepika a, मौसी i. */
    fun lastVowel(word: String): String {
        var w = norm(word)
        if (DEVA_ANY.containsMatchIn(w)) return w.lastOrNull()?.let { MATRA[it] } ?: "-"
        w = END_Y.replace(w, "i")
        for ((end, v) in listOf("ee" to "i", "oo" to "u", "aa" to "a")) if (w.endsWith(end)) return v
        return w.lastOrNull()?.takeIf { it in "aiueo" }?.toString() ?: "-"
    }

    private fun split(s: String) = s.split(' ').filter { it.isNotEmpty() }

    /** Doctor titles ("Dr.", "doctor", "डॉ"), and words that may follow "doctor" when it names no one else ("doctor sahab ko"). */
    private val DOCTOR = listOf("dr", "doctor", "doc", "डॉ", "डॉक्टर", "डाक्टर").map(::norm).toSet()
    private val HONORIFIC_AFTER = listOf("sahab", "saheb", "sahib", "ji", "jee", "साहब", "जी").map(::norm).toSet()
    private val AFTER_DOCTOR_OK = (listOf("ko", "se", "ka", "ki", "ke", "ne", "call", "calls", "called", "phone", "kitni", "kitne", "kab", "last", "this", "from",
        "to", "with", "and", "yesterday", "today", "kal", "aaj", "me", "mein", "को", "से", "का", "की", "के", "ने", "कॉल", "कब", "कितनी").map(::norm) + HONORIFIC_AFTER).toSet()
    private fun isDoctor(name: String) = split(words(name)).any { it in DOCTOR }

    /** Owner rule (on top of reference-r5): of several contacts that fit, the question's "Dr." picks the one saved with a doctor title. */
    private fun byTitle(hits: Collection<String>, qWords: Set<String>): String? =
        if (hits.size > 1 && qWords.any { it in DOCTOR }) hits.filter(::isDoctor).singleOrNull() else hits.singleOrNull()

    /**
     * Round 5 owner rule: "doctor" / "doctor sahab" naming no one else means the contact saved as "Dr. …" when there is exactly one;
     * with none or several, null (the app asks, as before).
     */
    fun doctorAlone(text: String, names: List<String>): Pair<String, String>? {
        val toks = split(words(text))
        val i = toks.indexOfFirst { it in DOCTOR }.takeIf { it >= 0 } ?: return null
        var end = i + 1
        while (end < toks.size && toks[end] in HONORIFIC_AFTER) end++
        if (end < toks.size && toks[end] !in AFTER_DOCTOR_OK) return null
        if (toks.withIndex().any { (k, w) -> k != i && w in DOCTOR }) return null
        val doctors = names.filter(::isDoctor)
        return doctors.singleOrNull()?.let { it to toks.subList(i, end).joinToString(" ") }
    }

    /** The one contact the written name means, or null (no match, or more than one: the app must ask). */
    fun matchPerson(span: String, names: List<String>): String? {
        val q = words(APOS_S.replace(norm(span), "")).trim()
        if (q.isEmpty()) return null
        val table = LinkedHashMap<String, String>().apply { names.forEach { put(it, words(it).trim()) } }
        val qSet = split(q).toSet()
        val qOwn = qSet - TITLES
        val core = split(q).filter { it !in TITLES }.joinToString(" ").ifEmpty { q } // round 5: "मामा जी" is the relation "मामा"
        val forms = setOf(q, core)
        val tests: List<(String) -> Boolean> = listOf(
            { n -> n == q },
            { n ->
                val nCore = split(n).filter { it !in TITLES }.joinToString(" ")
                RELATIONS.any { g -> forms.any { it in g } && (n in g || (split(n).firstOrNull()?.let { it in g } == true) || nCore in g) }
            },
            { n -> qOwn.isNotEmpty() && split(n).toSet().containsAll(qOwn) },
        )
        for (test in tests) {
            val hits = table.filter { test(it.value) }.keys
            if (hits.isNotEmpty()) return byTitle(hits, qSet)
        }
        val own = split(q).filter { it !in TITLES && skeleton(it).isNotEmpty() }
        val want = own.map { skeleton(it) }
        if (want.isEmpty() || want.maxOf { it.length } < 2) return null
        var hits = table.filter { (_, n) -> want.all { w -> split(n).any { w in labelSkeletons(it) } } }.keys.toList()
        if (hits.size > 1 && want.minOf { it.length } >= 3) { // round 5: Deepak / Deepika share a skeleton; the one whose last vowel matches too wins
            val same = hits.filter { k -> own.all { w -> split(table.getValue(k)).any { x -> skeleton(w) in labelSkeletons(x) && lastVowel(x) == lastVowel(w) } } }
            if (same.size == 1) hits = same
        }
        return byTitle(hits, qSet)
    }

    /** Today's rule (full label or its first word, 3+ letters, longest label first). */
    fun nameInText(text: String, names: List<String>): String? {
        val q = words(text)
        for (n in names.filter { it.isNotBlank() }.sortedByDescending { it.length }) {
            val w = words(n)
            val first = split(w).firstOrNull { it !in TITLES }.orEmpty()
            if (q.contains(w) || (first.length >= 3 && q.contains(" $first "))) return n
        }
        return null
    }

    private fun firstWord(n: String) = split(words(n)).firstOrNull { it !in TITLES }.orEmpty()

    /** (contact, the words of the question that name it), by code only; null when nothing or more than one contact fits. */
    fun findContact(text: String, names: List<String>?, common: Set<String> = emptySet()): Pair<String, String>? {
        if (names.isNullOrEmpty()) return null
        val q = words(text)
        val labels = names.filter { words(it).isNotBlank() }.sortedByDescending { it.length }.map { Triple(it, words(it), firstWord(it)) }
        var titleOnly: Pair<String, String>? = null // round 5: a contact saved as "Bhaiya" or "Sir" is used only when no named contact fits
        for ((n, w, _) in labels) if (q.contains(w)) {
            if ((split(w).toSet() - TITLES).isEmpty()) { if (titleOnly == null) titleOnly = n to w.trim(); continue }
            return n to w.trim()
        }
        var found = findByParts(q, names, labels, common)
        val t = titleOnly
        if (found != null && t != null) {
            // the named contact must sit next to the title ("Bunty bhaiya", "भैया बंटी")
            val piece = found.second
            if (!" $piece ".contains(" ${t.second} ") && !q.contains(" $piece ${t.second} ") && !q.contains(" ${t.second} $piece ")) found = null
        }
        return found ?: titleOnly ?: doctorAlone(text, names)
    }

    /** [common]: the model's own word list (common_words.txt next to a round 3+ model), on top of the words listed in code. */
    private fun findByParts(q: String, names: List<String>, labels: List<Triple<String, String, String>>, common: Set<String>): Pair<String, String>? {
        val first = LinkedHashMap<String, MutableSet<String>>()
        for ((n, _, f) in labels) if (f.length >= 3 && f !in COMMON_WORDS && f !in common && q.contains(" $f ")) first.getOrPut(f) { LinkedHashSet() } += n
        val hits = first.filter { it.value.size == 1 }
        if (hits.size == 1 && first.size == 1) { val (f, ns) = hits.entries.first(); return ns.first() to f }
        val toks = split(q)
        val contactWords = names.flatMap { split(words(it)) }.toSet()
        val relationWords = RELATIONS.flatten().flatMap { split(it) }.toSet()
        val skeletons = contactWords.filter { it !in TITLES }.flatMap(::labelSkeletons).toSet()
        for (size in intArrayOf(3, 2, 1)) {
            for (i in 0..toks.size - size) {
                val piece = toks.subList(i, i + size)
                if ((piece.toSet() - TITLES).isEmpty()) continue
                val textPiece = piece.joinToString(" ")
                val ownWords = split(words(APOS_S.replace(textPiece, ""))).filter { it !in TITLES }
                if (ownWords.isEmpty() || ownWords.all { it in COMMON_WORDS || it in common }) continue
                if (!ownWords.all { it in contactWords || it in relationWords || skeleton(it) in skeletons }) continue
                val got = matchPerson(textPiece, names) ?: continue
                val deva = DEVA_ANY.containsMatchIn(textPiece)
                val rel = RELATIONS.any { textPiece in it || ownWords.joinToString(" ") in it }
                val own = split(words(APOS_S.replace(textPiece, ""))).toSet() - TITLES
                if (rel || (own.isNotEmpty() && split(words(got)).toSet().containsAll(own)) || deva != DEVA_ANY.containsMatchIn(got)) return got to textPiece
            }
        }
        return null
    }

    // ------------------------------------------------------------------ model output -> query
    val INTENTS = listOf("TOP_BY_CALLS", "TOP_BY_TIME", "COUNT", "TALK_TIME", "LONGEST", "LAST_CALL", "LIST", "NONE", "ABSTAIN")
    val PERIODS = listOf("NULL:0", "DAY:0", "DAY:-1", "WEEK:0", "WEEK:-1", "MONTH:0", "MONTH:-1", "YEAR:0", "YEAR:-1")
    val TYPES = listOf("NULL", "INCOMING", "OUTGOING", "MISSED", "REJECTED")
    val TAGS = listOf("O", "B-PER", "I-PER", "B-MIN", "I-MIN", "B-MAX", "I-MAX")

    /** The situations the status head names (reference-r5/common.py STATUS_LABELS, same order). */
    val STATUS_LABELS = listOf("none", "driving", "class", "prayer", "travel", "gym", "hospital", "funeral", "film", "exam", "wedding",
        "asleep", "boarding", "overnight", "long", "unknown", "ambiguous")

    /** The owner's status text as the status head reads it: words() without the padding. */
    fun statusInput(text: String): String = split(words(text)).joinToString(" ")

    /**
     * Round 5 rule 4 (reference-r5/calibrate.py): the situation the model names, only at or above the calibrated reply threshold
     * (calibration.json "reply"). Null below it, or with no threshold (round 2: "keep the rules"): the rules read the status text.
     */
    fun replyStatus(status: DoubleArray, temperature: Double, threshold: Double?): String? {
        if (threshold == null) return null
        val p = softmax(status.map { it / temperature }.toDoubleArray())
        val i = p.argmax()
        return if (p[i] >= threshold) STATUS_LABELS.getOrNull(i) else null
    }

    fun softmax(x: DoubleArray): DoubleArray {
        val m = x.max(); val e = x.map { exp(it - m) }; val s = e.sum()
        return e.map { it / s }.toDoubleArray()
    }

    private fun DoubleArray.argmax(): Int = indices.maxByOrNull { this[it] } ?: 0

    data class Span(val text: String, val p: Double, val start: Int, val end: Int)

    private val WORD_CHAR = Regex(WORD)

    /** The best PER / MIN / MAX span as written in the text, with its probability. */
    fun spans(text: String, tags: List<DoubleArray>, tokens: List<HeadsToken>, labels: List<String> = TAGS): Map<String, Span> {
        data class Cur(val kind: String, val start: Int, var end: Int, var p: Double)
        val best = LinkedHashMap<String, MutableList<Cur>>()
        var cur: Cur? = null
        for ((k, logits) in tags.withIndex()) {
            val t = tokens.getOrNull(k) ?: break
            val prob = softmax(logits)
            var a = t.start; val b = t.end
            while (a < b && text[a].isWhitespace()) a++
            if (b <= a) continue
            val tag = labels[prob.argmax()]
            val kind = if (tag != "O") tag.substring(2) else null
            val c = cur
            if (kind != null && c != null && c.kind == kind && (tag[0] == 'I' || a <= c.end)) { c.end = b; c.p = minOf(c.p, prob.max()) }
            else if (kind != null) { cur = Cur(kind, a, b, prob.max()); best.getOrPut(kind) { ArrayList() } += cur!! }
            else cur = null
        }
        return best.mapValues { (kind, items) ->
            val s = items.reduce { x, y -> if (y.p > x.p) y else x }
            var a = s.start; var b = s.end
            if (kind == "PER") {
                while (a > 0 && WORD_CHAR.matches(text[a - 1].toString())) a--
                while (b < text.length && WORD_CHAR.matches(text[b].toString())) b++
            }
            Span(text.substring(a, b), s.p, a, b)
        }
    }

    /** What the model's answer means, after the code readers had their say. [query] is null when it must not be used. */
    data class Result(val intent: String, val confidence: Double, val query: Query?, val why: String?)

    data class Query(
        val intent: String, val period: String?, val offset: Int, val person: String?, val type: String?,
        val minSeconds: Long?, val maxSeconds: Long?,
    )

    /** Raw scores of one question, in the order of run.json. */
    class Outputs(val intent: DoubleArray, val period: DoubleArray, val type: DoubleArray, val tags: List<DoubleArray>)

    /** Round-2 decoding (plain text in, one call-type head); same steps as guardrails.history_result. */
    fun historyResult(text: String, out: Outputs, tokens: List<HeadsToken>, names: List<String>, temperature: Double): Result {
        val pi = softmax(out.intent.map { it / temperature }.toDoubleArray())
        val pp = softmax(out.period.map { it / temperature }.toDoubleArray())
        val pt = softmax(out.type.map { it / temperature }.toDoubleArray())
        val intent = INTENTS[pi.argmax()]
        var conf = pi.max()
        if (intent == "NONE" || intent == "ABSTAIN") return Result(intent, conf, null, "not_query")
        val sp = spans(text, out.tags, tokens)
        val (per, off) = PERIODS[pp.argmax()].split(':').let { it[0] to it[1].toInt() }
        var period: Pair<String?, Int> = if (per == "NULL") null to 0 else per to off
        val written = readPeriod(text)
        if (written != null) period = written else conf *= pp.max()
        var typ: String?
        val outcome = readOutcome(text)
        if (outcome != null) typ = outcome
        else {
            typ = TYPES[pt.argmax()].takeIf { it != "NULL" }
            conf *= pt.max()
        }
        if (typ == null) typ = readType(text)
        val (durs, both) = readDurations(text)
        var lo: Double? = both?.first; var hi: Double? = both?.second
        for (d in durs) {
            val tagged = listOf("MIN", "MAX").firstOrNull { k -> sp[k]?.let { s -> val w = split(words(s.text)); w.isNotEmpty() && d.number in w } == true }?.lowercase()
            val way = d.direction ?: tagged
            if (way == null || (way == "min" && lo != null) || (way == "max" && hi != null)) return Result(intent, conf, null, "duration")
            if (way == "min") lo = d.minutes else hi = d.minutes
        }
        if (unsupportedFilter(text) != null) return Result(intent, conf, null, "unsupported")
        val person: String?
        val found = findContact(text, names)
        val perSpan = sp["PER"]
        if (found != null) person = found.first
        else if (perSpan != null) {
            conf *= perSpan.p
            person = matchPerson(perSpan.text, names) ?: nameInText(text, names)
            if (person == null) return Result(intent, conf, null, "no_contact")
        } else person = nameInText(text, names)
        fun sec(v: Double?) = v?.let { Math.rint(it * 60).toLong() }
        return Result(intent, conf, Query(intent, period.first, period.second, person, typ, sec(lo), sec(hi)), null)
    }

    // ------------------------------------------------------------------ round 3+ (prepare.json): what the model reads
    /** The model's input and what code found (guardrails.prepare). */
    data class Prepared(val modelText: String, val contact: String?, val maskedPerson: Boolean)

    private val PERIOD_RX: List<Regex> = buildList {
        add(DAY2); add(DAYS_AGO)
        for (p in UNIT.keys) { add(UNIT_AGO.getValue(p)); add(UNIT_BEFORE_LAST.getValue(p)); add(UNIT_LAST.getValue(p)); add(UNIT_THIS.getValue(p)) }
        add(YESTERDAY); add(TODAY)
    }

    /**
     * words(text) with the parts code already understands replaced by the marks of [spec]: the contact found in [names], a
     * period readPeriod() reads, each duration, and a "between" range. A reader [spec] does not list leaves its words alone.
     */
    fun prepare(text: String, names: List<String>?, spec: HeadsPrepare): Prepared {
        data class S(val kind: String, val a: Int, val b: Int)
        val q = words(text)
        val spans = ArrayList<S>()
        var contact: String? = null
        findContact(text, names, spec.commonWords)?.let { (c, piece) ->
            contact = c
            val at = q.indexOf(" $piece ")
            spans += S(HeadsPrepare.CONTACT, at + 1, at + 1 + piece.length)
        }
        if (readPeriod(text) != null) {
            val keep = TILL_TODAY.findAll(q).map { it.range }.toList()
            for (rx in PERIOD_RX) for (m in rx.findAll(q)) {
                if (keep.none { k -> k.first < m.range.last + 1 && m.range.first < k.last + 1 }) spans += S(HeadsPrepare.PERIOD, m.range.first, m.range.last + 1)
            }
        }
        val pair = if (BETWEEN.containsMatchIn(q)) PAIR.find(q) else null
        if (pair != null) spans += S(HeadsPrepare.RANGE, pair.range.first, pair.range.last + 1)
        else for (m in DUR.findAll(q)) spans += S(HeadsPrepare.DURATION, m.range.first, m.range.last + 1)
        // one mark per span, from the right; a span inside another one is dropped
        spans.sortWith(compareBy<S> { it.a }.thenByDescending { it.b })
        val kept = ArrayList<S>()
        for (x in spans) { if (kept.isNotEmpty() && x.a < kept.last().b) continue; kept += x }
        var out = q
        for (x in kept.asReversed()) {
            val mark = spec.masks[x.kind] ?: continue
            out = out.substring(0, x.a) + " $mark " + out.substring(x.b)
        }
        val masked = kept.any { it.kind == HeadsPrepare.CONTACT } && HeadsPrepare.CONTACT in spec.masks
        return Prepared(out.split(' ', '\t', '\n').filter { it.isNotEmpty() }.joinToString(" "), contact, masked)
    }

    /** Raw scores of one question from a round 3+ model, by head name. */
    class HeadOutputs(val heads: Map<String, DoubleArray>, val tags: List<DoubleArray>)

    private val KNOWN_INTENTS = setOf("TOP_BY_CALLS", "TOP_BY_TIME", "COUNT", "TALK_TIME", "LONGEST", "LAST_CALL", "LIST")

    /**
     * Round 3+ decoding ("direction_outcome_v1"): the call type is two decisions, and the tags are read on the masked text.
     * Same steps as reference-r6 guardrails.history_result; the labels come from [spec].
     */
    fun historyResult(text: String, prep: Prepared, out: HeadOutputs, tokens: List<HeadsToken>, names: List<String>, spec: HeadsPrepare, temperature: Double): Result {
        fun probs(k: String): DoubleArray {
            val raw = out.heads.getValue(k)
            check(raw.size == spec.heads.getValue(k).size) { "head $k has ${raw.size} outputs" }
            return softmax(raw.map { it / temperature }.toDoubleArray())
        }
        fun label(k: String, p: DoubleArray) = spec.heads.getValue(k)[p.argmax()]
        val pi = probs("intent"); val pp = probs("period"); val pd = probs("direction"); val po = probs("outcome")
        val intent = label("intent", pi)
        var conf = pi.max()
        // NONE, ABSTAIN, or an intent a newer round added that this app cannot run: the rules answer.
        if (intent !in KNOWN_INTENTS) return Result(intent, conf, null, "not_query")
        val mt = prep.modelText
        val sp = spans(mt, out.tags, tokens, spec.heads.getValue("tags"))
        val (per, off) = label("period", pp).split(':').let { it[0] to it[1].toInt() }
        var period: Pair<String?, Int> = if (per == "NULL") null to 0 else per to off
        val written = readPeriod(text)
        if (written != null) period = written else conf *= pp.max()
        var outcome = readOutcome(text)
        if (outcome == null) { outcome = label("outcome", po); conf *= po.max() }
        val direction = label("direction", pd)
        conf *= pd.max()
        var typ: String? = if (outcome == "MISSED" || outcome == "REJECTED") outcome else direction.takeIf { it != "NULL" }
        if (typ == null) typ = readType(text)
        val (durs, both) = readDurations(text)
        var lo: Double? = both?.first; var hi: Double? = both?.second
        val durMark = spec.masks[HeadsPrepare.DURATION]
        val marks = if (durMark == null) emptyList() else Regex(Regex.escape(durMark)).findAll(mt).map { it.range.first }.toList()
        for ((i, d) in durs.withIndex()) {
            val at = marks.getOrNull(i)
            val tagged = if (at == null) null else listOf("MIN", "MAX").firstOrNull { k -> sp[k]?.let { it.start <= at && at < it.end + 1 } == true }?.lowercase()
            val way = d.direction ?: tagged
            if (way == null || (way == "min" && lo != null) || (way == "max" && hi != null)) return Result(intent, conf, null, "duration")
            if (way == "min") lo = d.minutes else hi = d.minutes
        }
        if (unsupportedFilter(text) != null) return Result(intent, conf, null, "unsupported")
        val person: String?
        val perSpan = sp["PER"]
        val perMark = spec.masks[HeadsPrepare.CONTACT]
        if (prep.contact != null) person = prep.contact
        else if (perSpan != null && (perMark == null || !perSpan.text.contains(perMark))) {
            conf *= perSpan.p
            person = matchPerson(perSpan.text, names) ?: nameInText(text, names)
            if (person == null) return Result(intent, conf, null, "no_contact")
        } else person = nameInText(text, names)
        fun sec(v: Double?) = v?.let { Math.rint(it * 60).toLong() }
        return Result(intent, conf, Query(intent, period.first, period.second, person, typ, sec(lo), sec(hi)), null)
    }
}
