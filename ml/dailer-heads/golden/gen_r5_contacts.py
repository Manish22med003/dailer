# Golden data for the round 5 contact rules: reference-r5/guardrails.py on phone-style contacts and questions.
import itertools, json, random, sys
sys.path.insert(0, sys.argv[1])
import guardrails as G

NAMES = ["Mummy", "Papa", "Bhaiya", "Didi", "Sir", "Mama Ji", "मौसी", "Chacha", "Nani", "Bhabhi", "Jiju", "Bunty", "Pinky", "Deepak", "Deepika",
         "Vijay", "Shreya", "Rohan Sharma", "Rahul", "राहुल वर्मा", "Chowkidar", "Credit Card", "Cable Wala", "Plumber", "प्लंबर राजू",
         "Dr. Sharma", "Mehta Ji", "Neha", "Kutty", "Monty", "Coach Amit", "Priya Singh", "Office", "Verma Sahab", "Tauji", "बुआ"]
PEOPLE = ["mummy", "maa", "papa", "bhaiya", "bhai", "didi", "sir", "mama ji", "mama", "मामा जी", "mausi", "मौसी", "masi", "chacha", "chachu", "nani", "naniji",
          "bhabhi", "jiju", "jija", "bunty", "bunty bhaiya", "बंटी", "pinky", "पिंकी", "deepak", "दीपक", "deepika", "दीपिका", "vijay", "विजय", "shreya", "rohan",
          "रोहन", "rahul", "राहुल", "chowkidar", "चौकीदार", "credit card", "क्रेडिट कार्ड", "cable wala", "plumber", "प्लंबर", "dr sharma", "sharma", "doctor",
          "mehta", "neha", "नेहा", "kutty", "monty", "coach", "amit", "priya", "office", "verma sahab", "verma", "वर्मा साहब", "tauji", "tau", "bua", "बुआ जी",
          "manny", "callz", "kuch"]
FRAMES = ["how many calls from {p} today", "{p} ko kitni call ki", "{p} se last call kab hui", "{p} की कितनी कॉल आई", "calls with {p} this week",
          "{p} ne kitni baar call kiya", "longest call with {p}", "{p} se kitni der baat hui", "कल {p} से कितनी बात हुई"]
EXTRA = ["bhaiya ke saath ki call, manager puch raha hai", "कुछ calls dikhao", "5 minat se lambi calls", "मिनिट वाली calls", "callz from yesterday",
         "kitni calls aayi aaj", "काटीथी कौन", "sir ki call aayi thi kya", "bunty bhaiya ka phone", "भैया बंटी की कॉल"]
rnd = random.Random(5)
qs = [f.format(p=p) for p in PEOPLE for f in rnd.sample(FRAMES, 3)] + EXTRA
words_all = sorted({w for n in NAMES + PEOPLE for w in G.words(n).split()})
rows = []
for q in qs:
    fc = G.find_contact(q, NAMES)
    rows.append({"text": q, "find_contact": list(fc) if fc else None})
spans = [{"span": p, "match_person": G.match_person(p, NAMES)} for p in PEOPLE]
sk = [{"word": w, "plain": G.skeleton(w), "name": G.skeleton(w, True), "last_vowel": G._last_vowel(w)} for w in words_all]
json.dump({"names": NAMES, "rows": rows, "spans": spans, "skeletons": sk}, open(sys.argv[2], "w"), ensure_ascii=False, indent=0)
print(len(rows), sum(1 for r in rows if r["find_contact"]), len(spans), len(sk))
