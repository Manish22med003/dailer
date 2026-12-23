# -*- coding: utf-8 -*-
"""The app's code guardrails, in Python: the model only labels, code reads every number and has the last word.
This file is also the specification for the Kotlin side.

Word lists come from general English/Hindi knowledge, data/templates.py and the gaps listed in the test set's README
(offset -2, "between", spelled-out durations). They were not written from the held-out questions: do not tune them on
those. test_guardrails.py measures them on the TUNE set."""
from __future__ import annotations

import functools
import re
import unicodedata

from common import DIRECTIONS, NOT_A_QUERY, OUTCOMES, PERIODS, STATUS_LABELS, TAGS, INTENTS, softmax
from reply_rules import STATUSES, fit


def norm(s: str) -> str:
    """Case, width, nukta and chandrabindu differences removed; Devanagari digits become ASCII. Vowel signs are kept."""
    s = unicodedata.normalize("NFKC", s).casefold().replace("\u093c", "").replace("\u0901", "\u0902").replace("\u2019", "'")
    return "".join(str(unicodedata.digit(c)) if c.isdigit() and unicodedata.digit(c, None) is not None else c for c in s)


_WORD = r"[0-9A-Za-z_\u00c0-\u024f\u0900-\u0963\u0970-\u097f']"


def words(s: str) -> str:
    """norm() with everything except letters, digits and a decimal point turned into single spaces, padded."""
    s = re.sub(r"(?<![0-9])\.|\.(?![0-9])|[^0-9A-Za-z\u00c0-\u024f\u0900-\u0963\u0970-\u097f'.<>]", " ", norm(s))
    return " " + " ".join(s.split()) + " "


def _alt(*items: str) -> str:
    return "(?:" + "|".join(sorted((re.escape(norm(i)).replace(r"\ ", " +") for i in items), key=len, reverse=True)) + ")"


def _rx(body: str) -> re.Pattern:
    return re.compile(rf"(?<!{_WORD}){body}(?!{_WORD})")


# ------------------------------------------------------------------ period
_THIS = _alt("this", "current", "is", "iss", "इस")
_LAST = _alt("last", "previous", "past", "pichle", "pichhle", "pichla", "pichhla", "pichli", "pichhli", "beete", "gaye", "गए", "पिछले", "पिछला", "पिछली", "बीते", "बीता")
_UNIT = {
    "WEEK": _alt("week", "weeks", "wk", "hafte", "hafta", "hafton", "haftey", "हफ्ते", "हफ्ता", "हफ्तों", "सप्ताह"),
    "MONTH": _alt("month", "months", "mahine", "mahina", "mahinay", "maheene", "महीने", "महीना", "माह"),
    "YEAR": _alt("year", "years", "saal", "sal", "साल", "वर्ष"),
}
_COUNT = {"2": 2, "two": 2, "do": 2, "दो": 2, "3": 3, "three": 3, "teen": 3, "तीन": 3, "4": 4, "four": 4, "char": 4, "chaar": 4, "चार": 4}
_AGO = _alt("ago", "back", "pehle", "pahle", "phle", "पहले")
# round 5 (20 Dec 2026): "day b4 yesterday", "parsoon", "parsun" and "last to last week" read, as in the Dailer app (commit fb07210)
_DAY2 = _rx(_alt("day before yesterday", "day b4 yesterday", "parso", "parson", "parsoon", "parsun", "परसों"))
_TILL_TODAY = _rx("(?:" + _alt("aaj tak", "aj tak", "aaj tk", "आज तक") + "|" + _alt("till", "until", "upto", "up to") + " +" + _alt("today") + ")")
_YESTERDAY, _TODAY = _rx(_alt("yesterday", "kal", "कल")), _rx(_alt("today", "aaj", "आज"))


def read_period(text: str) -> tuple[str, int] | None:
    """The period written in the question, or None when there is none or more than one."""
    q = _TILL_TODAY.sub(" ", words(text))  # "aaj tak" / "till today" is the whole log, not today
    found = set()
    if _DAY2.search(q):
        found.add(("DAY", -2))
        q = _DAY2.sub(" ", q)
    m = _rx(r"([0-9]+|" + _alt(*_COUNT) + r") +(?:days?|din|दिन) +" + _AGO).search(q)
    if m:
        n = _COUNT.get(m.group(1)) or (int(m.group(1)) if m.group(1).isdigit() else None)
        if n:
            found.add(("DAY", -n))
    for p, u in _UNIT.items():
        for m in _rx(r"([0-9]+|" + _alt(*_COUNT) + rf") +{u} +{_AGO}").finditer(q):
            n = _COUNT.get(m.group(1)) or (int(m.group(1)) if m.group(1).isdigit() else None)
            if n:
                found.add((p, -n))
        if _rx(rf"{u} before last|{_LAST} +(?:se|से|to) +{_LAST} +{u}").search(q):
            found.add((p, -2))
        elif _rx(rf"{_LAST} +{u}").search(q):
            found.add((p, -1))
        if _rx(rf"{_THIS} +{u}").search(q):
            found.add((p, 0))
    if _YESTERDAY.search(q):
        found.add(("DAY", -1))
    if _TODAY.search(q):
        found.add(("DAY", 0))
    return found.pop() if len(found) == 1 else None


# ------------------------------------------------------------------ filters the query format cannot express
_UNSUPPORTED = _rx("(?:" + "|".join([
    _alt("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday", "weekend", "weekends", "somwar", "somvar", "mangalwar",
         "budhwar", "guruwar", "shukrawar", "shukravar", "shaniwar", "shanivar", "raviwar", "ravivar", "itwar", "सोमवार", "मंगलवार", "बुधवार", "गुरुवार",
         "शुक्रवार", "शनिवार", "रविवार", "इतवार"),
    r"[0-9]{1,2}(?:[:.][0-9]{2})? *(?:am|pm|a\.m|p\.m|baje|o'clock|बजे)",
    _alt("last", "past", "pichle", "pichhle", "पिछले") + r" +[0-9]+ +(?:days?|weeks?|months?|years?|din|hafte|mahine|saal|दिन|हफ्ते|महीने|साल)",
]) + ")")


def unsupported_filter(text: str) -> str | None:
    """A weekday, clock time or "last 7 days": running the query without it would drop a filter silently."""
    m = _UNSUPPORTED.search(words(text))
    return m.group(0).strip() if m else None


# ------------------------------------------------------------------ call type (only very explicit words)
_TYPE = {
    "MISSED": _rx(_alt("missed", "unanswered", "miss hui", "मिस्ड", "छूटी")),
    "REJECTED": _rx(_alt("rejected", "declined", "reject ki", "kaati", "रिजेक्ट", "काटी")),
    "INCOMING": _rx(_alt("incoming", "इनकमिंग")),
    "OUTGOING": _rx(_alt("outgoing", "dialled", "dialed", "आउटगोइंग")),
}


def read_type(text: str) -> str | None:
    q = words(text)
    hits = [t for t, rx in _TYPE.items() if rx.search(q)]
    return hits[0] if len(hits) == 1 else None


# ------------------------------------------------------------------ durations: (minutes, start, end) in words(text)
_NUM = {"half an": .5, "half a": .5, "half": .5, "quarter of an": .25, "an": 1, "one": 1, "a": 1, "two": 2, "three": 3, "four": 4, "five": 5, "ten": 10,
        "fifteen": 15, "twenty": 20, "thirty": 30, "forty": 40, "forty five": 45, "sixty": 60, "ninety": 90, "one and a half": 1.5,
        "aadha": .5, "aadhe": .5, "adha": .5, "adhe": .5, "ek": 1, "do": 2, "teen": 3, "char": 4, "chaar": 4, "paanch": 5, "panch": 5, "das": 10, "pandrah": 15, "bees": 20,
        "tees": 30, "dedh": 1.5, "dhai": 2.5, "आधा": .5, "आधे": .5, "एक": 1, "दो": 2, "तीन": 3, "चार": 4, "पांच": 5, "पाँच": 5, "दस": 10, "पंद्रह": 15,
        "पन्द्रह": 15, "बीस": 20, "तीस": 30, "डेढ़": 1.5, "ढाई": 2.5}
_NUM = {norm(k): v for k, v in _NUM.items()}
_N = r"([0-9]+(?:\.[0-9]+)?|" + _alt(*_NUM) + ")"
_U = r"(hours?|hrs?|h|ghant\w*|ghnt\w*|घंट[\u0900-\u0963]*|घण्ट[\u0900-\u0963]*|min\w*|mnts?|m|मिनट[\u0900-\u0963]*|मिनिट[\u0900-\u0963]*|sec\w*|s|सेकंड[\u0900-\u0963]*|सेकेंड[\u0900-\u0963]*)"
# between number and unit: digits may touch it ("5min"); a number word needs a space and a whole unit word, so that
# "ones", "as" and "Amina" are not "one s", "a s" and "a min.."
_GAP = r"(?:(?<=[0-9])[ -]*|(?<![0-9])[ -]+(?![hms](?!" + _WORD + ")))"
_DUR = re.compile(rf"(?<!{_WORD}){_N}{_GAP}{_U}(?!{_WORD})")
_PAIR = re.compile(rf"(?<!{_WORD}){_N}(?:{_GAP}{_U})? *(?:and|to|se|aur|से|और|-) *{_N}{_GAP}{_U}(?!{_WORD})")
_BETWEEN = _rx(_alt("between", "from", "beech", "bich", "बीच"))
_MORE_B = re.compile(_alt("longer than", "more than", "over", "above", "at least", "greater than", ">", "exceeding", "beyond", "minimum", "kam se kam", "कम से कम") + r"(?: +a)? *$")
_LESS_B = re.compile(_alt("shorter than", "less than", "under", "below", "at most", "<", "within", "maximum", "up to", "upto", "fewer than", "zyada se zyada", "jyada se jyada", "ज्यादा से ज्यादा", "अधिक से अधिक") + r"(?: +a)? *$")
_MORE_A = re.compile(r"^ *(?:or more|or longer|plus|\+|(?:se|से) +" + _alt("zyada", "jyada", "jada", "zada", "ziyada", "lambi", "lambe", "lamba", "upar", "badi", "adhik",
                                                                 "ज्यादा", "लंबी", "लम्बी", "लंबे", "ऊपर", "अधिक", "बड़ी") + r")(?!" + _WORD + ")")
_LESS_A = re.compile(r"^ *(?:or less|or shorter|(?:se|से) +" + _alt("kam", "chhoti", "choti", "chhote", "chote", "neeche", "niche", "कम", "छोटी", "छोटे", "नीचे") + r")(?!" + _WORD + ")")


def _minutes(num: str, unit: str) -> float:
    v = _NUM[" ".join(num.split())] if " ".join(num.split()) in _NUM else float(num)
    return v * 60 if unit[0] in "hgघ" else v / 60 if unit[0] in "sस" else v


def read_durations(text: str) -> tuple[list[dict], tuple[float, float] | None]:
    """Every duration with the direction its own words give (min / max / None), and an explicit range."""
    q = words(text)
    if _BETWEEN.search(q):
        m = _PAIR.search(q)
        if m:
            lo, hi = sorted((_minutes(m.group(1), m.group(2) or m.group(4)), _minutes(m.group(3), m.group(4))))
            return [], (lo, hi)
    out = []
    for m in _DUR.finditer(q):
        before, after = q[:m.start()], q[m.end():]
        d = "min" if _MORE_B.search(before) or _MORE_A.search(after) else "max" if _LESS_B.search(before) or _LESS_A.search(after) else None
        out.append({"minutes": _minutes(m.group(1), m.group(2)), "direction": d, "number": m.group(1), "text": m.group(0)})
    return out, None


# ------------------------------------------------------------------ person: the written name -> a contact
_RELATIONS = [
    ("mom", "mum", "mummy", "mumma", "mommy", "mother", "maa", "ma", "amma", "ammi", "mata ji", "मम्मी", "माँ", "मां", "अम्मा", "अम्मी", "माता जी"),
    ("dad", "daddy", "papa", "father", "pita ji", "pitaji", "abbu", "appa", "पापा", "पिता जी", "पिताजी", "अब्बू", "डैडी"),
    ("bhai", "bhaiya", "bhaiyya", "brother", "bro", "भाई", "भैया"), ("didi", "sister", "behen", "दीदी", "बहन"),
    ("wife", "biwi", "patni", "पत्नी", "बीवी"), ("husband", "pati", "पति"),
    # round 5 (20 Dec 2026): family relations a phone often saves as the contact name, in both scripts (measured on tune with a
    # phone-style contact list, train/phone_contacts_r5.py). A relation is matched after the honorific is dropped ("मामा जी" -> Mama).
    ("nana", "nanaji", "नाना", "नानाजी"), ("nani", "naniji", "नानी"), ("dada", "dadaji", "दादा", "दादाजी"), ("dadi", "dadiji", "दादी"),
    ("mama", "mamu", "mamaji", "मामा", "मामू", "मामाजी"), ("mami", "mamiji", "मामी"), ("chacha", "chachu", "chachaji", "चाचा", "चाचू", "चाचाजी"),
    ("chachi", "चाची"), ("mausa", "mausaji", "मौसा", "मौसाजी"), ("mausi", "masi", "मौसी", "मासी"), ("bua", "buaji", "बुआ"),
    ("fufa", "phupha", "fufaji", "फूफा", "फूफाजी"), ("tau", "tauji", "ताऊ", "ताऊजी"), ("tai", "taiji", "ताई"), ("bhabhi", "bhabhiji", "भाभी"),
    ("jiju", "jija", "jijaji", "जीजू", "जीजा", "जीजाजी"), ("sasur", "sasurji", "ससुर"), ("saas", "सास"), ("bahu", "बहू"),
    ("uncle", "अंकल"), ("aunty", "auntie", "आंटी"), ("sir", "सर"), ("madam", "मैडम"),
]
_RELATIONS = [tuple(norm(x) for x in g) for g in _RELATIONS]
# round 5: sahab / saheb / sahib / saab are honorifics like "ji" (owner decision 5, 19 Dec 2026: the app strips honorifics when matching)
_TITLES = {norm(x) for x in ("dr", "doctor", "doc", "mr", "mrs", "ms", "ji", "jee", "sir", "madam", "uncle", "aunty", "bhai", "bhaiya", "didi", "the", "my", "mera", "meri", "mere",
                             "sahab", "saheb", "sahib", "saab",
                             "डॉ", "डॉक्टर", "डाक्टर", "जी", "अंकल", "आंटी", "भाई", "दीदी", "श्री", "मेरे", "मेरी", "मेरा", "साहब", "साब", "साहिब")}
_DEVA = dict(zip("कखगघङचछजझञटठडढणतथदधनपफबभमयरलवशषसहळ", "k k g g n c c j j n t t d d n t t d d n p f b b m y r l v s s s h l".split()))
_DEVA["ं"] = "n"
_DEVA["ऑ"] = _DEVA["अ"] = _DEVA["आ"] = _DEVA["इ"] = _DEVA["ई"] = _DEVA["उ"] = _DEVA["ए"] = _DEVA["ओ"] = _DEVA["ऐ"] = _DEVA["औ"] = _DEVA["ऊ"] = "a"


def skeleton(w: str, name: bool = False) -> str:
    """Consonants only, the same for Latin and Devanagari spellings of one name: Rohan, रोहन -> rhn. name=True: a contact label
    (round 5: the Latin name-spelling rules below are used on contact labels only, because on typed question words they made
    "callz" = कॉलेज and "manny" = मुन्नी)."""
    w = norm(w)
    if re.search("[\u0900-\u097f]", w):
        w = w.replace("क्ष", "क्स").replace("ज्ञ", "ग्य")
        w = re.sub("ं(?=[पफबभम])", "म", w)  # round 5: anusvara before p/ph/b/bh/m sounds m (प्लंबर = plumber)
        w = re.sub("ंह$", "ंग", w)  # round 6: a word-final "ंह" sounds "ng" (सिंह = Singh)
        s = "".join(_DEVA.get(c, c if c.isascii() and c.isalnum() else "") for c in w)
    else:
        # round 5 (20 Dec 2026), Latin spellings of Indian names (contact labels only): "ow"/"aw" before a consonant is a vowel
        # (Chowkidar), y after a consonant and not before a vowel is "i" (Bunty, Pinky, Mary; Vijay and Shreya keep it), and a bare
        # c is k (Credit, Cable). "chh" is छ like "ch" on both sides.
        if name:
            w = re.sub(r"ey$", "e", w)  # round 6: a word-final "ey" is a vowel (Pandey = पांडे, Chaubey = चौबे); Vijay / Shreya keep y
            w = re.sub(r"(?<=[aeiou])w(?![aeiou])", "", w)
            w = re.sub(r"(?<=[b-df-hj-np-tv-xz])y(?![aeiou])", "i", w)
        w = w.replace("chh", "ch")
        w = re.sub(r"c(?=[eiy])", "s", w)
        if name:
            w = re.sub(r"c(?!h)", "k", w)
        for a, b in (("ph", "f"), ("ck", "k"), ("sch", "s"), ("sh", "s"), ("ch", "c"), ("th", "t"), ("dh", "d"), ("bh", "b"), ("gh", "g"), ("kh", "k"), ("jh", "j"), ("z", "j"),
                     ("w", "v"), ("q", "k"), ("x", "ks")):
            w = w.replace(a, b)
        s = re.sub(r"(?<!^)[aeiou']", "", w)
        s = re.sub(r"^[aeiou]", "a", s)
    return re.sub(r"(.)\1+", r"\1", s)


# round 6 (23 Dec 2026), owner rules (approved 20 Dec 2026), the same as the app (HeadsGuardrails.kt, Dailer 1.5.1: doctorAlone, byTitle)
_DOCTOR = {norm(x) for x in ("dr", "doctor", "doc", "डॉ", "डॉक्टर", "डाक्टर")}
_HONORIFIC_AFTER = {norm(x) for x in ("sahab", "saheb", "sahib", "ji", "jee", "साहब", "जी")}
_AFTER_DOCTOR_OK = {norm(x) for x in ("ko", "se", "ka", "ki", "ke", "ne", "call", "calls", "called", "phone", "kitni", "kitne", "kab", "last", "this", "from",
                                      "to", "with", "and", "yesterday", "today", "kal", "aaj", "me", "mein", "को", "से", "का", "की", "के", "ने", "कॉल", "कब", "कितनी")} | _HONORIFIC_AFTER


def _is_doctor(name: str) -> bool:
    return any(w in _DOCTOR for w in words(name).split())


def _by_title(hits: list[str], q_words: set[str]) -> str | None:
    """Owner rule: of several contacts that fit, the question's "Dr." picks the one saved with a doctor title."""
    if len(hits) > 1 and q_words & _DOCTOR:
        docs = [h for h in hits if _is_doctor(h)]
        return docs[0] if len(docs) == 1 else None
    return hits[0] if len(hits) == 1 else None


def doctor_alone(text: str, names: list[str]) -> tuple[str, str] | None:
    """Owner rule: "doctor" / "doctor sahab" naming no one else means the contact saved as "Dr. ..." when there is exactly one;
    with none or several, None (the app asks, as before)."""
    toks = words(text).split()
    i = next((k for k, w in enumerate(toks) if w in _DOCTOR), None)
    if i is None:
        return None
    end = i + 1
    while end < len(toks) and toks[end] in _HONORIFIC_AFTER:
        end += 1
    if end < len(toks) and toks[end] not in _AFTER_DOCTOR_OK:
        return None
    if any(k != i and w in _DOCTOR for k, w in enumerate(toks)):
        return None
    docs = [n for n in names if _is_doctor(n)]
    return (docs[0], " ".join(toks[i:end])) if len(docs) == 1 else None


def match_person(span: str, names: list[str]) -> str | None:
    """The one contact the written name means, or None (no match, or more than one: the app must ask)."""
    q = words(re.sub(r"'s\b", "", norm(span))).strip()
    if not q:
        return None
    table = {n: words(n).strip() for n in names}
    core = " ".join(w for w in q.split() if w not in _TITLES) or q  # round 5: "मामा जी" is the relation "मामा"
    rel = lambda n: any(x in g and (n in g or n.split()[0] in g or " ".join(w for w in n.split() if w not in _TITLES) in g) for g in _RELATIONS for x in {q, core})  # noqa: E731
    for test in (lambda n: n == q,
                 rel,
                 lambda n: set(q.split()) - _TITLES and set(q.split()) - _TITLES <= set(n.split())):
        hits = [k for k, n in table.items() if test(n)]
        if hits:
            return _by_title(hits, set(q.split()))
    own = [w for w in q.split() if w not in _TITLES and skeleton(w)]
    want = [skeleton(w) for w in own]
    if not want or max(map(len, want)) < 2:
        return None
    hits = [k for k, n in table.items() if all(any(w in _label_skeletons(x) for x in n.split()) for w in want)]
    if len(hits) > 1 and min(map(len, want)) >= 3:  # round 5: Deepak / Deepika share a skeleton; the one whose last vowel matches too wins
        same = [k for k in hits if all(any(skeleton(w) in _label_skeletons(x) and _last_vowel(x) == _last_vowel(w) for x in table[k].split()) for w in own)]
        hits = same if len(same) == 1 else hits
    return _by_title(hits, set(q.split()))


@functools.lru_cache(maxsize=4096)
def _label_skeletons(x: str) -> frozenset:
    """The skeletons a contact-label word may match: the plain one, and the one with the Latin name rules when it keeps at least
    3 consonants (round 5: with 2, typed words matched by chance, "काटीथी" = Kutty)."""
    plain, named = skeleton(x), skeleton(x, True)
    return frozenset({plain, named} if len(named) >= 3 else {plain})


_MATRA = {"ा": "a", "ि": "i", "ी": "i", "ु": "u", "ू": "u", "े": "e", "ै": "e", "ो": "o", "ौ": "o", "आ": "a", "इ": "i", "ई": "i", "उ": "u", "ऊ": "u", "ए": "e", "ओ": "o"}


def _last_vowel(w: str) -> str:
    """The vowel a name ends with (a / i / u / e / o), or "-" when it ends with a consonant: Deepak -, Deepika a, मौसी i."""
    w = norm(w)
    if re.search("[\u0900-\u097f]", w):
        return _MATRA.get(w[-1], "-")
    w = re.sub(r"(?<=[b-df-hj-np-tv-xz])y$", "i", w)
    for end, v in (("ee", "i"), ("oo", "u"), ("aa", "a")):
        if w.endswith(end):
            return v
    return w[-1] if w[-1:] in ("a", "i", "u", "e", "o") else "-"


def name_in_text(text: str, names: list[str]) -> str | None:
    """Today's rule (full label or its first word, 3+ letters, longest label first), with the "Dr." bug fixed."""
    q = words(text)
    for n in sorted((n for n in names if n.strip()), key=len, reverse=True):
        w = words(n)
        first = next((x for x in w.split() if x not in _TITLES), "")
        if w in q or (len(first) >= 3 and f" {first} " in q):
            return n
    return None


# ------------------------------------------------------------------ round 3 (18 Dec 2026): what the model reads
# The model reads words(text) with the parts code already understands replaced by fixed marks: the contact found in the
# phone's contact list (<per>), a period that read_period() reads (<period>), each duration (<dur>) and a "between" range
# (<range>). Code fills those slots; the model only decides what is left (intent, direction, outcome, a period or name code
# could not find). Training (train.py) builds its inputs with the same function.
PER_MASK, PERIOD_MASK, DUR_MASK, RANGE_MASK = "<per>", "<period>", "<dur>", "<range>"
_PERIOD_RX = [_DAY2, _rx(r"(?:[0-9]+|" + _alt(*_COUNT) + r") +(?:days?|din|दिन) +" + _AGO)]
for _u in _UNIT.values():
    _PERIOD_RX += [_rx(r"(?:[0-9]+|" + _alt(*_COUNT) + rf") +{_u} +{_AGO}"), _rx(rf"{_u} before last|{_LAST} +(?:se|से|to) +{_LAST} +{_u}"), _rx(rf"{_LAST} +{_u}"), _rx(rf"{_THIS} +{_u}")]
_PERIOD_RX += [_YESTERDAY, _TODAY]


def _replace(q: str, spans: list[tuple[int, int]], mark: str) -> str:
    """Spans of q (merged when they overlap) replaced by the mark, right to left so the offsets stay valid."""
    merged: list[list[int]] = []
    for a, b in sorted(spans):
        if merged and a <= merged[-1][1]:
            merged[-1][1] = max(merged[-1][1], b)
        else:
            merged.append([a, b])
    for a, b in reversed(merged):
        q = q[:a] + f" {mark} " + q[b:]
    return q


def _first_word(n: str) -> str:
    return next((x for x in words(n).split() if x not in _TITLES), "")


def find_contact(text: str, names: list[str] | None, exact_only: bool = False) -> tuple[str, str] | None:
    """(contact, the words of the question that name it), by code only. Order: the whole label; the label's first word when
    only one contact has it; then 1-3 word pieces of the question that match_person() maps to exactly one contact (relations
    like "maa" -> "Mummy", and Latin <-> Devanagari spellings of a name). None when nothing or more than one contact fits."""
    if not names:
        return None
    q = words(text)
    labels = _contact_labels(tuple(names))
    title_only = None  # round 5: a contact saved as "Bhaiya" or "Sir" is used only when no named contact fits ("Bunty bhaiya" = Bunty)
    for n, w, _ in labels:
        if w in q:
            if not set(w.split()) - _TITLES:
                title_only = title_only or (n, w.strip())
                continue
            return n, w.strip()
    found = None if exact_only else _find_by_parts(q, names)
    if found and title_only:
        # the named contact must sit next to the title ("Bunty bhaiya", "भैया बंटी"): "bhaiya ke saath ... manager puch raha
        # hai" stays Bhaiya, the manager only asks
        t, piece = title_only[1], found[1]
        if f" {t} " not in f" {piece} " and f" {piece} {t} " not in q and f" {t} {piece} " not in q:
            found = None
    return found or title_only or (None if exact_only else doctor_alone(text, names))


def _find_by_parts(q: str, names: list[str]) -> tuple[str, str] | None:
    """find_contact after the whole labels: a label's first word, then pieces of the question (see find_contact)."""
    labels = _contact_labels(tuple(names))
    first = {}
    for n, _, f in labels:
        if len(f) >= 3 and f not in COMMON_WORDS and f" {f} " in q:
            first.setdefault(f, set()).add(n)
    hits = {f: ns for f, ns in first.items() if len(ns) == 1}
    if len(hits) == 1 and len(first) == 1:
        (f, ns), = hits.items()
        return next(iter(ns)), f
    toks = q.split()
    index = _contact_index(tuple(names))
    for size in (3, 2, 1):
        for i in range(len(toks) - size + 1):
            piece = toks[i:i + size]
            if not set(piece) - _TITLES:
                continue
            text_piece = " ".join(piece)
            own_words = [w for w in words(re.sub(r"'s\b", "", text_piece)).split() if w not in _TITLES]
            # quick filter before match_person (which scans every contact): each word must be a contact word, a relation
            # word, or spell like a contact word
            if not own_words or all(w in COMMON_WORDS for w in own_words):
                continue  # "number", "baat", "drive": everyday words never name a contact by a part or a spelling
            if not all(w in index[0] or w in index[1] or skeleton(w) in index[2] for w in own_words):
                continue
            got = match_person(text_piece, names)
            if not got:
                continue
            deva = bool(re.search("[\u0900-\u097f]", text_piece))
            rel = any(text_piece in g or " ".join(own_words) in g for g in _RELATIONS)
            own = set(words(re.sub(r"'s\b", "", text_piece)).split()) - _TITLES
            # a spelling-only match counts across scripts alone: inside one script "nahi" would match "Neha"
            if rel or (own and own <= set(words(got).split())) or deva != bool(re.search("[\u0900-\u097f]", got)):
                return got, text_piece
    return None


_COMMON_FILE = __import__("pathlib").Path(__file__).resolve().parent / "common_words.txt"
COMMON_WORDS = frozenset(x.strip() for x in _COMMON_FILE.read_text(encoding="utf-8").splitlines() if x.strip() and not x.startswith("#")) if _COMMON_FILE.exists() else frozenset()
# words that only describe a person ("kis wale ne", "banda kaun tha"): never a contact on their own
COMMON_WORDS |= {norm(x) for x in ("wala", "wale", "wali", "waala", "waale", "waali", "banda", "bande", "bandi", "log", "logon", "logo", "person", "people", "guy", "caller",
                                    "contact", "number", "वाला", "वाले", "वाली", "बंदा", "बंदे", "लोग", "लोगों", "कॉलर", "नंबर")}
# round 5 (20 Dec 2026): everyday Hindi words missing from common_words.txt that spell like a Latin contact once contact labels
# read "c" as k ("कुछ" = Coach, found on tune-natural2)
COMMON_WORDS |= {norm(x) for x in ("कुछ", "देखना", "देखो", "थोड़ा", "वैसे")}
# and duration units in their usual spellings: never a contact ("मिनिट" spells like Monty)
COMMON_WORDS |= {norm(x) for x in ("min", "mins", "minat", "minit", "minute", "minutes", "mnt", "mnts", "sec", "secs", "second", "seconds", "hr", "hrs", "hour", "hours",
                                    "ghanta", "ghante", "ghanton", "मिनट", "मिनटों", "मिनिट", "मिनिटों", "सेकंड", "सेकेंड", "घंटा", "घंटे", "घंटों")}


@functools.lru_cache(maxsize=8)
def _contact_labels(names: tuple[str, ...]) -> list[tuple[str, str, str]]:
    """(contact, its words padded, its first non-title word), longest label first."""
    return [(n, words(n), _first_word(n)) for n in sorted((n for n in names if words(n).strip()), key=len, reverse=True)]


@functools.lru_cache(maxsize=8)
def _contact_index(names: tuple[str, ...]) -> tuple[set, set, set]:
    """Words of the contacts, relation words, and the spelling skeletons of the contact words."""
    ws = {w for n in names for w in words(n).split()}
    return ws, {w for g in _RELATIONS for x in g for w in x.split()}, {k for w in ws if w not in _TITLES for k in _label_skeletons(w)}


def prepare(text: str, names: list[str] | None, person: str | None = None, exact_only: bool = False) -> dict:
    """The model's input and what code found. person: the name as written (training only; the app passes the contact list
    instead and finds it with find_contact). Cached: the tune rows are prepared again at every check."""
    return dict(_prepare(text, tuple(names) if names else None, person, exact_only))


@functools.lru_cache(maxsize=200_000)
def _prepare(text: str, names: tuple[str, ...] | None, person: str | None, exact_only: bool) -> dict:
    names = list(names) if names else None
    q = words(text)
    spans: list[tuple[str, int, int]] = []
    contact = None
    if person:
        w = words(person).strip()
        m = re.search(rf"(?<= ){re.escape(w)}(?:'s)?(?= )", q) if w else None
        if m:
            spans.append(("per", m.start(), m.end()))
    else:
        found = find_contact(text, names, exact_only)
        if found:
            contact, piece = found
            at = q.find(f" {piece} ")
            spans.append(("per", at + 1, at + 1 + len(piece)))
    if read_period(text):
        keep = [(m.start(), m.end()) for m in _TILL_TODAY.finditer(q)]
        for rx in _PERIOD_RX:
            for m in rx.finditer(q):
                if not any(a < m.end() and m.start() < b for a, b in keep):
                    spans.append(("period", m.start(), m.end()))
    durs = []
    if _BETWEEN.search(q) and _PAIR.search(q):
        m = _PAIR.search(q)
        spans.append(("range", m.start(), m.end()))
    else:
        for m in _DUR.finditer(q):
            spans.append(("dur", m.start(), m.end()))
            durs.append(m.group(0))
    # one mark per span, from the right; a span inside another one is dropped
    spans.sort(key=lambda x: (x[1], -x[2]))
    kept: list[tuple[str, int, int]] = []
    for s in spans:
        if kept and s[1] < kept[-1][2]:
            continue
        kept.append(s)
    marks = {"per": PER_MASK, "period": PERIOD_MASK, "dur": DUR_MASK, "range": RANGE_MASK}
    out = q
    for kind, a, b in reversed(kept):
        out = out[:a] + f" {marks[kind]} " + out[b:]
    return {"model_text": " ".join(out.split()), "contact": contact, "masked_person": any(k == "per" for k, _, _ in kept), "durations": durs}


def model_input(text: str, names: list[str] | None) -> str:
    return prepare(text, names)["model_text"]


# ------------------------------------------------------------------ call type = direction x outcome
# Missed / rejected words in all three languages. Measured on every train and tune row on 18 Dec 2026 (no held-out file):
# when only one of the two lists matches, it agrees with the label in 99.8% of the rows, so it overrides the model.
_SPENT = re.compile(r"(?:ghante|ghanto|waqt|time|samay|din|घंटे|घंटों|वक्त|समय|दिन) +$")  # "ghante kaate" = spent hours
_MISSED_RX = _rx(r"(?:" + _alt("missed", "miss", "miss hui", "miss ho", "unanswered", "not answered", "didn't answer", "didnt answer", "did not answer", "not answer",
                               "didn't pick", "didnt pick", "did not pick", "not pick", "couldn't pick", "couldnt pick", "could not pick", "fail to pick", "failed to pick",
                               "couldn't take", "couldnt take", "could not take", "couldn't answer", "could not answer", "never picked", "never answered", "without me picking",
                               "without picking", "let ring out", "let it ring", "rang out", "pick nahi", "pick up nahi", "nahi uthaya", "nahi uthayi", "nahi uthaye", "nahi uthai",
                               "nahi utha", "nahin utha", "utha nahi", "utha nahin", "uthaya nahi", "uthayi nahi", "uthaye nahi", "uthaye hi nahi", "uthayi hi nahi", "uthana reh",
                               "uthana rah", "chhoot", "chhut", "chhooti", "chhuti", "chhoota", "chhoote", "chhuta", "chhute", "chuti", "choot", "मिस", "मिस्ड", "छूट", "छूटी", "छूटीं",
                               "छूटा", "छूटे", "नहीं उठा", "नहीं उठाई", "नहीं उठाया", "नहीं उठाए", "उठा नहीं", "उठा न", "उठाना रह", "जवाब नहीं", "अनुत्तरित", "अनसुनी", "अनसुने",
                               "अनसुना") + r")")
_REJECTED_RX = _rx(r"(?:" + _alt("rejected", "reject", "rejects", "rejecting", "declined", "decline", "declining", "turned down", "turned away", "hung up on", "hang up on",
                                          "cut off", "dismissed", "knock back", "knocked back", "cutting", "kaat", "kaati", "kaata", "kaate", "kaat di", "cut kiya", "cut ki",
                                          "cut kar", "thukraya", "thukrayi", "thukraye", "thukra", "रिजेक्ट", "ठुकराई", "ठुकराया", "ठुकराए", "ठुकराईं", "अस्वीकार", "अस्वीकृत")
                   + r"|काट[\u0900-\u0963]*)")


def read_outcome(text: str) -> str | None:
    """MISSED or REJECTED when exactly one of the two word lists matches, else None (the model decides)."""
    q = words(text)
    m = bool(_MISSED_RX.search(q))
    r = any(not _SPENT.search(q[:x.start()]) for x in _REJECTED_RX.finditer(q))
    return "MISSED" if m and not r else "REJECTED" if r and not m else None


def combine_type(direction: str, outcome: str) -> str | None:
    """Missed and rejected calls are incoming calls with an outcome: the outcome wins; otherwise the direction."""
    if outcome in ("MISSED", "REJECTED"):
        return outcome
    return None if direction == "NULL" else direction


def type_targets(t: str | None) -> tuple[str, str]:
    """The training targets of the two heads for a call type label."""
    if t in ("MISSED", "REJECTED"):
        return "INCOMING", t
    return t or "NULL", "ANY"


# ------------------------------------------------------------------ model output -> query
def spans(text: str, out: dict) -> dict:
    """The best PER / MIN / MAX span as written in the text, with its probability."""
    prob = softmax(out["tags"])
    best: dict = {}
    cur = None
    for k, (p, (a, b)) in enumerate(zip(prob, out["offsets"])):
        while a < b and text[a].isspace():
            a += 1
        tag = TAGS[int(p.argmax())] if b > a else None
        if b <= a:  # a lone word-boundary token or a special token neither starts nor ends a span
            continue
        kind = tag[2:] if tag != "O" else None
        if kind and cur and cur["kind"] == kind and (tag[0] == "I" or a <= cur["end"]):
            cur["end"], cur["p"] = b, min(cur["p"], float(p.max()))
        elif kind:
            cur = {"kind": kind, "start": a, "end": b, "p": float(p.max())}
            best.setdefault(kind, []).append(cur)
        else:
            cur = None
    res = {}
    for kind, items in best.items():
        s = max(items, key=lambda x: x["p"])
        a, b = s["start"], s["end"]
        while a > 0 and re.match(_WORD, text[a - 1]) and kind == "PER":
            a -= 1
        while b < len(text) and re.match(_WORD, text[b]) and kind == "PER":
            b += 1
        res[kind] = {"text": text[a:b], "p": s["p"], "start": a, "end": b}
    return res


def history_result(text: str, out: dict, names: list[str] | None, temperature: float = 1.0, prep: dict | None = None) -> dict:
    """What the app would do with one question. query is None when it must say "not understood" (see why).
    out: the model's answer for prepare(text, names)["model_text"] (pass prep when it is already made).
    names=None: no contact list, the person is kept as the model marked it (only the tests use this)."""
    prep = prep or prepare(text, names)
    mt = prep["model_text"]
    p = {k: softmax(out[k] / temperature) for k in ("intent", "period", "direction", "outcome")}
    intent = INTENTS[int(p["intent"].argmax())]
    conf = float(p["intent"].max())
    res = {"intent": intent, "confidence": conf, "query": None, "why": None}
    if intent in NOT_A_QUERY:
        return {**res, "why": "model says this is not a history question" if intent == "NONE" else "model is not sure"}
    sp = spans(mt, out)
    per, off = PERIODS[int(p["period"].argmax())].split(":")
    period = (None, 0) if per == "NULL" else (per, int(off))
    written = read_period(text)
    if written:
        period = written
    else:
        conf *= float(p["period"].max())
    outcome = read_outcome(text)
    if outcome is None:
        outcome = OUTCOMES[int(p["outcome"].argmax())]
        conf *= float(p["outcome"].max())
    typ = combine_type(DIRECTIONS[int(p["direction"].argmax())], outcome)
    conf *= float(p["direction"].max())
    if typ is None:
        typ = read_type(text)
    durs, both = read_durations(text)
    lo = hi = None
    if both:
        lo, hi = both
    marks = [m.start() for m in re.finditer(re.escape(DUR_MASK), mt)]
    for i, d in enumerate(durs):
        tagged = None
        if i < len(marks):
            tagged = next((k.lower() for k in ("MIN", "MAX") if k in sp and sp[k]["start"] <= marks[i] < sp[k]["end"] + 1), None)
        way = d["direction"] or tagged
        if way is None or (way == "min" and lo is not None) or (way == "max" and hi is not None):
            return {**res, "confidence": conf, "why": f"a duration was not understood: {d['text']}"}
        if way == "min":
            lo = d["minutes"]
        else:
            hi = d["minutes"]
    bad = unsupported_filter(text)
    if bad:
        return {**res, "confidence": conf, "why": f"the query format cannot express: {bad}"}
    person = None
    if prep["contact"]:
        person = prep["contact"]
    elif "PER" in sp and PER_MASK not in sp["PER"]["text"]:
        conf *= sp["PER"]["p"]
        person = sp["PER"]["text"] if names is None else match_person(sp["PER"]["text"], names) or name_in_text(text, names)
        if person is None:
            return {**res, "confidence": conf, "why": f"no single contact matches: {sp['PER']['text']}"}
    elif names is not None:
        person = name_in_text(text, names)
    sec = lambda v: None if v is None else int(round(v * 60))  # noqa: E731
    return {**res, "confidence": conf, "query": {"intent": intent, "period": period[0], "offset": period[1], "person": person, "type": typ, "min_seconds": sec(lo), "max_seconds": sec(hi)}}


# ------------------------------------------------------------------ replies
def _mins(t: str) -> int:
    h, m = t.split(":")
    return int(h) * 60 + int(m)


def time_later(t: str, now: int) -> int:
    """Minutes from now to the next time the clock shows t."""
    return (_mins(t) - now) % 1440


def promised_in(h: str, m: str, now: int) -> int:
    """Minutes from now to a 12-hour clock time in a reply. Up to 2 hours ago counts as past (negative)."""
    d = (int(h) % 12 * 60 + int(m) - now) % 720
    return d - 720 if d > 600 else d


def allowed_replies(bank: list[dict], s: dict, busy_end: str | None = None) -> list[dict]:
    """Code decides these before the model ranks: the user's language, the reply gender, the clock, the calendar, the
    number of attempts (no "It's late" at noon, no "until 4:30" without a meeting), and no promise to call before the last
    busy block ends. Left for the model: what the free status text means. One wording per reply kind, because every
    candidate costs one run of the model on the phone. busy_end: HH:MM or None."""
    from reply_text import render_reply

    now = s["hour"] * 60 + s["minute"]
    want = s.get("gender") or "neutral"
    pool = [r for r in bank if r["lang"] == s["lang"] and r["gender"] in ("any", "neutral", want)]
    # the first travel text also claims a weak network, which code cannot know: the second one is the candidate
    pool.sort(key=lambda r: r["kind"] == "TRAVEL" and "_travel_1" in r["id"])
    # with Male or Female chosen that form comes first; neutral only where it is missing (APP-SETTING-FOR-CLOUD.md)
    chosen = {r["kind"] for r in pool if r["gender"] == want}
    out = []
    for r in pool:
        if r["gender"] == "neutral" and want != "neutral" and r["kind"] in chosen:
            continue
        if (r["kind"] == "MEETING" and not s["meeting_now"]) or (r["kind"] == "SOON_MEETING" and not s["meeting_soon"]):
            continue
        # the label rule rejects it whatever the status is
        if not any(fit({**s, "status": x}, r) for x in STATUSES) or any(r["kind"] == x["kind"] and r["gender"] == x["gender"] for x in out):
            continue
        text = render_reply(r, s)
        if r["needs_time"] and busy_end:
            m = re.search(r"(\d{1,2}):(\d{2})", text)
            if promised_in(m.group(1), m.group(2), now) < time_later(busy_end, now):
                continue
        out.append({**r, "filled": text})
    return out


EMOJI = re.compile("[\U0001f000-\U0001faff\u2600-\u27bf\u2b00-\u2bff\ufe0f]")


def reply_limits(text: str, feature: str, busy_end: str | None, now: int) -> str | None:
    """The app's own gate and the hard limits of the test README, for a written reply. None when it passes."""
    t = text.strip()
    if not 8 <= len(t) <= 160 or "http" in t.lower() or "{" in t:
        return "app gate"
    if EMOJI.search(t):
        return "emoji"
    if feature == "busy_reply" and len(t) >= 100:
        return "100 characters or more"
    if feature == "missed_call_text" and len(t.split()) >= 25:
        return "25 words or more"
    if busy_end:
        for h, m in re.findall(r"(?<!\d)(\d{1,2}):(\d{2})(?!\d)", t):
            if promised_in(h, m, now) < time_later(busy_end, now):
                return "call-back time before the busy block ends"
    return None


# ------------------------------------------------------------------ round 3: the status text the model reads
def status_input(text: str) -> str:
    """The owner's status text as the status head reads it: words() without the padding. Never the reply text, the clock or
    the calendar: plain code (reply_rules) handles those."""
    return " ".join(words(text).split())


def model_example(r: dict, mask_person: bool, names: list[str] | None = None) -> tuple[str, list[tuple[str, int, int]]]:
    """A training row as the model reads it, and the tagged spans (PER, MIN, MAX) as characters of that text.
    mask_person: the contact was found in the contact list (the app's usual case); otherwise the name stays and is tagged.
    names: for rows without a person, names that would be found in a contact list (whole labels only)."""
    g, text = r["output"], r["input"]
    if g["intent"] in NOT_A_QUERY or not g["person"]:
        prep = prepare(text, names, exact_only=True)
    elif mask_person:
        prep = prepare(text, None, person=g["person"])
    else:
        prep = prepare(text, None)
    mt = prep["model_text"]
    if g["intent"] in NOT_A_QUERY:
        return mt, []
    out = []
    if g["person"] and not prep["masked_person"]:
        w = words(g["person"]).strip()
        m = re.search(rf"(?:^|(?<= )){re.escape(w)}(?='s(?: |$)| |$)", mt)
        if not m:
            raise ValueError(f"{r.get('id')}: the person is not in the model text")
        out.append(("PER", m.start(), m.end()))
    marks = [m.start() for m in re.finditer(re.escape(DUR_MASK), mt)]
    for i, d in enumerate(read_durations(text)[0]):
        if i >= len(marks):
            break
        for kind, v in (("MIN", g["min_minutes"]), ("MAX", g["max_minutes"])):
            if v is not None and abs(v - d["minutes"]) < 1e-6:
                out.append((kind, marks[i], marks[i] + len(DUR_MASK)))
                break
    return mt, out
