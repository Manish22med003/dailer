"""Golden rows for the round 3+ reader (prepare.json layout): Kotlin (HeadsGuardrails.prepare + historyResult) vs reference-r6.
Run: python gen_r6.py <reference-r6 dir (+ reply_rules.py)> <model-r6 dir> <out.json>"""
import sys, json, random
sys.path.insert(0, sys.argv[1])
import numpy as np, onnxruntime as ort
from tokenizers import Tokenizer
import guardrails as G
from common import encode
M = sys.argv[2]
tok = Tokenizer.from_file(M + "/tokenizer.json"); tok.no_padding(); tok.no_truncation()
sess = ort.InferenceSession(M + "/model_int8.onnx", providers=["CPUExecutionProvider"])
names_out = [o.name for o in sess.get_outputs()]
SPEC = json.load(open(M + "/prepare.json", encoding="utf-8"))["history"]
T = SPEC["temperature"]
NAMES = ["Rahul Sharma", "Mummy", "Papa", "Neha", "Dr. Amit Kumar", "Priya Singh", "राहुल वर्मा", "Office", "Rohan", "Sunita Aunty", "Suresh Pandey", "Amit Verma"]
WHY = {"model says": "not_query", "model is not": "not_query", "a duration": "duration", "the query format": "unsupported", "no single contact": "no_contact"}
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
# round 6: the new spelling rules, the doctor rules, ranges and the period fixes
qs += [("hi", "पांडे को कल कितनी कॉल की"), ("hi", "प्रिया सिंह से आखिरी बार कब बात हुई"), ("hi", "सिंह की कितनी मिस्ड कॉल आईं"),
       ("hinglish", "pandey ji se pichle hafte kitni baat hui"), ("en", "how many calls from doctor this month"),
       ("hinglish", "doctor sahab ko kab call kiya"), ("en", "calls with Dr Amit longer than 5 minutes"), ("en", "amit ko kitni baar call kiya"),
       ("en", "calls between 5 and 10 minutes last month"), ("en", "calls from Rahul between 2 and 4 minutes"),
       ("en", "missed calls day b4 yesterday"), ("hinglish", "parsoon kitni calls aayi"), ("en", "calls last to last week"),
       ("en", "calls longer than 10 minutes and shorter than an hour"), ("en", "till today how many calls with mummy"),
       ("hinglish", "aaj tak papa se kitni baat hui"), ("en", "outgoing calls to office over 2 min yesterday")]
rows = []
for lang, q in qs:
    prep = G.prepare(q, NAMES)
    mt = prep["model_text"]
    ids, mask, offs = encode(tok, [mt], SPEC["max_tokens"])
    res = dict(zip(names_out, sess.run(None, {"input_ids": ids, "attention_mask": mask})))
    out = {k: v[0] for k, v in res.items()}
    out["offsets"] = offs[0]
    r = G.history_result(q, out, NAMES, temperature=T, prep=prep)
    if r["why"]:
        r["why"] = next(v for k, v in WHY.items() if r["why"].startswith(k))
    rows.append({
        "lang": lang, "text": q, "model_text": mt, "contact": prep["contact"], "ids": [int(x) for x in ids[0]],
        "logits": {k: np.round(out[k].astype(np.float64), 5).tolist() for k in ("intent", "period", "direction", "outcome", "tags")},
        "result": r,
    })
json.dump({"names": NAMES, "rows": rows}, open(sys.argv[3], "w", encoding="utf-8"), ensure_ascii=False)
print(len(rows), sum(1 for r in rows if r["result"]["query"]), "answered;", sum(1 for r in rows if r["result"]["query"] and r["result"]["confidence"] >= SPEC["threshold"]), "above threshold;",
      sum(1 for r in rows if "<" in r["model_text"]), "masked")
