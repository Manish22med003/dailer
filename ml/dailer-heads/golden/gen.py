import sys, json, random, re
sys.path.insert(0, sys.argv[1])
import numpy as np, onnxruntime as ort
from tokenizers import Tokenizer
import guardrails as G
from common import encode, softmax
M = sys.argv[2]
tok = Tokenizer.from_file(M + "/tokenizer.json"); tok.no_padding(); tok.no_truncation()
sess = ort.InferenceSession(M + "/model_int8.onnx", providers=["CPUExecutionProvider"])
names_out = [o.name for o in sess.get_outputs()]
INTENTS = ["TOP_BY_CALLS","TOP_BY_TIME","COUNT","TALK_TIME","LONGEST","LAST_CALL","LIST","NONE","ABSTAIN"]
PERIODS = ["NULL:0","DAY:0","DAY:-1","WEEK:0","WEEK:-1","MONTH:0","MONTH:-1","YEAR:0","YEAR:-1"]
TYPES = ["NULL","INCOMING","OUTGOING","MISSED","REJECTED"]
TAGS = ["O","B-PER","I-PER","B-MIN","I-MIN","B-MAX","I-MAX"]
T = 1.379
NAMES = ["Rahul Sharma", "Mummy", "Papa", "Neha", "Dr. Amit Kumar", "Priya Singh", "राहुल वर्मा", "Office", "Rohan", "Sunita Aunty"]

def spans(text, out):
    G.TAGS = TAGS
    return G.spans(text, out)

def r2_result(text, out, names):
    """Round 2 decoding: plain text in, one call-type head. Code readers have the last word (guardrails.py)."""
    p = {k: softmax(np.asarray(out[k], dtype=np.float64) / T) for k in ("intent", "period", "type")}
    intent = INTENTS[int(p["intent"].argmax())]
    conf = float(p["intent"].max())
    res = {"intent": intent, "confidence": conf, "query": None, "why": None}
    if intent in ("NONE", "ABSTAIN"):
        return {**res, "why": "not_query"}
    sp = spans(text, {"tags": np.asarray(out["tags"]), "offsets": out["offsets"]})
    per, off = PERIODS[int(p["period"].argmax())].split(":")
    period = (None, 0) if per == "NULL" else (per, int(off))
    written = G.read_period(text)
    if written:
        period = written
    else:
        conf *= float(p["period"].max())
    outcome = G.read_outcome(text)
    if outcome:
        typ = outcome
    else:
        typ = TYPES[int(p["type"].argmax())]
        conf *= float(p["type"].max())
        if typ == "NULL":
            typ = None
    if typ is None:
        typ = G.read_type(text)
    durs, both = G.read_durations(text)
    lo = hi = None
    if both:
        lo, hi = both
    for d in durs:
        tagged = next((k.lower() for k in ("MIN", "MAX") if k in sp and G.words(sp[k]["text"]).strip() and d["number"] in G.words(sp[k]["text"]).split()), None)
        way = d["direction"] or tagged
        if way is None or (way == "min" and lo is not None) or (way == "max" and hi is not None):
            return {**res, "confidence": conf, "why": "duration"}
        if way == "min":
            lo = d["minutes"]
        else:
            hi = d["minutes"]
    if G.unsupported_filter(text):
        return {**res, "confidence": conf, "why": "unsupported"}
    found = G.find_contact(text, names)
    if found:
        person = found[0]
    elif "PER" in sp:
        conf *= sp["PER"]["p"]
        person = G.match_person(sp["PER"]["text"], names) or G.name_in_text(text, names)
        if person is None:
            return {**res, "confidence": conf, "why": "no_contact"}
    else:
        person = G.name_in_text(text, names)
    sec = lambda v: None if v is None else int(round(v * 60))
    return {**res, "confidence": conf, "query": {"intent": intent, "period": period[0], "offset": period[1], "person": person, "type": typ,
            "min_seconds": sec(lo), "max_seconds": sec(hi)}}

rnd = random.Random(7)
EN = ["How many times did I call {n} {p}?", "who did I talk to the most {p}", "missed calls {p}", "how long did I talk to {n} {p}",
      "show calls longer than {d} {p}", "when did I last speak to {n}", "longest call {p}", "calls from {n} shorter than {d}",
      "how many calls did {n} make to me {p}", "rejected calls {p}", "what is the weather today", "top callers {p}",
      "calls between 5 and 10 minutes {p}", "incoming calls from {n} on Monday", "set an alarm for 7 am", "how much time on calls {p}",
      "outgoing calls {p}", "did I miss any call from {n} {p}"]
HL = ["{n} se {p} kitni baar baat hui", "{p} sabse zyada kisse baat hui", "{p} kitni missed calls aayi", "{n} ko aakhri call kab kiya",
      "{p} {d} se lambi calls dikhao", "{n} ki call kyun nahi uthayi", "{p} kitna time phone pe raha", "{n} ka call kaat diya {p}",
      "{p} sabse lambi call kaunsi thi", "aaj tak {n} se kitni baat hui", "kal {n} ne kitni baar call kiya", "{d} se kam wali calls {p}",
      "mausam kaisa hai", "{p} kaun sabse zyada call karta hai"]
HI = ["{p} {n} से कितनी बार बात हुई", "{p} सबसे ज्यादा किससे बात हुई", "{p} कितनी मिस्ड कॉल आईं", "{n} को आखिरी कॉल कब की",
      "{p} सबसे लंबी कॉल कौन सी थी", "{p} कितना समय फोन पर बात की", "{n} की कॉल क्यों नहीं उठाई", "{p} {d} से लंबी कॉल दिखाओ",
      "आज मौसम कैसा है", "परसों {n} से बात हुई क्या", "{p} कितनी कॉल काटी"]
PE = ["today", "yesterday", "last week", "this week", "this month", "last month", "this year", "last year", "2 days ago", "the day before yesterday", ""]
PL = ["aaj", "kal", "pichle hafte", "is hafte", "is mahine", "pichle mahine", "is saal", "parso", "2 din pehle", ""]
PH = ["आज", "कल", "पिछले हफ्ते", "इस हफ्ते", "इस महीने", "पिछले महीने", "इस साल", "परसों", ""]
NE = ["Rahul", "Mummy", "mom", "Papa", "Neha", "Dr Amit", "Priya", "Rohan", "Sunita aunty", "Vikram", "neha's"]
NH = ["Rahul", "mummy", "maa", "papa", "Neha", "Amit", "Priya", "Rohan", "राहुल", "Vikram"]
NHI = ["राहुल", "मम्मी", "पापा", "नेहा", "अमित", "प्रिया", "रोहन", "माँ"]
DE = ["10 minutes", "5 min", "an hour", "half an hour", "30 seconds", "2 hours", "ten minutes"]
DH = ["10 minute", "5 min", "aadha ghanta", "ek ghante", "2 ghante", "das minute"]
DHI = ["10 मिनट", "पांच मिनट", "एक घंटे", "आधा घंटा"]
qs = []
def fill(t, P, N, D):
    return " ".join(t.format(p=rnd.choice(P), n=rnd.choice(N), d=rnd.choice(D)).split())
for _ in range(70): qs.append(("en", fill(rnd.choice(EN), PE, NE, DE)))
for _ in range(65): qs.append(("hinglish", fill(rnd.choice(HL), PL, NH, DH)))
for _ in range(65): qs.append(("hi", fill(rnd.choice(HI), PH, NHI, DHI)))
# odd inputs the tokenizer must survive
qs += [("en", "  CALLS   from  RAHUL!!  "), ("en", "ｆｕｌｌ ｗｉｄｔｈ calls"), ("hi", "राहुल़ से बात"), ("en", "calls 😀 today"),
       ("en", "a" * 300), ("hinglish", "Kal\tkitni\ncalls")]
rows = []
for lang, q in qs:
    ids, mask, offs = encode(tok, [q], 64)
    res = dict(zip(names_out, sess.run(None, {"input_ids": ids, "attention_mask": mask})))
    out = {k: v[0] for k, v in res.items()}
    out["offsets"] = offs[0]
    r = r2_result(q, out, NAMES)
    durs, both = G.read_durations(q)
    fc = G.find_contact(q, NAMES)
    rows.append({
        "lang": lang, "text": q, "ids": [int(x) for x in ids[0]],
        "logits": {k: np.round(out[k].astype(np.float64), 5).tolist() for k in ("intent", "period", "type", "tags")},
        "read_period": list(G.read_period(q)) if G.read_period(q) else None, "read_type": G.read_type(q),
        "read_outcome": G.read_outcome(q), "unsupported": G.unsupported_filter(q),
        "durations": [{"minutes": d["minutes"], "direction": d["direction"], "number": d["number"]} for d in durs],
        "range": list(both) if both else None, "find_contact": fc[0] if fc else None,
        "words": G.words(q),
        "result": r,
    })
json.dump({"names": NAMES, "temperature": T, "rows": rows}, open(sys.argv[3], "w", encoding="utf-8"), ensure_ascii=False)
print(len(rows), sum(1 for r in rows if r["result"]["query"]), "answered;", sum(1 for r in rows if r["result"]["query"] and r["result"]["confidence"] >= 0.9236), "above threshold")
