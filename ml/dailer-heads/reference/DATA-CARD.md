# Data card: Git Dailer CORE heads (history query + reply picker)
Version 3 (call-type direction, situation rules, written rows, 17 Dec 2026), built by `data/generate.py` (seeded, Python standard library only). Standard: ../DATA-STANDARD.md.
Plan rows: AI-MODEL-PLAN-2026-12.md, Git Dailer "History question -> search" (target 95%) and
"Missed-call / busy replies" (CORE picks from reply bank, target 90% judged fitting).

## Files
| File | What |
|---|---|
| train.jsonl | 30000 rows, training only |
| tune.jsonl | 3000 rows, checkpoint + confidence threshold only (seed 977, other templates, other names) |
| reply_bank.json | 196 replies: 14 kinds x 2 variants x 7 forms (en; hinglish neutral / male / female; hi neutral / male / female). The reply picker's label set |
| data/*.py | generator: generate.py, templates.py, reply_bank.py, hard_negatives.py, kal_rule.py, noise.py; checks.py, leak_check.py |
| tune-natural.clean.jsonl | written questions kept out of training (see "Version 3" below) |
| *.before-v3-20261217.*, data/_before_v3_20261217/ | version 2, kept for rollback |
| *.v1.*, data/_v1_src/ | version 1 outputs and generator (before the reply-gender setting), kept for rollback |
| *.clean.jsonl | output of leak_check.py: use these for training and tuning |
Rebuild: `python data/build_all.py` (a few minutes on one CPU thread; this card is rewritten too). Same seed -> same files.

## Sources
- The generated rows come from templates written as code for this project; the written rows come from Claude (owner's
  decision, 17 Dec 2026). No copied real messages, no scraped data, no text from other closed AI models. Names are generic first names / relations ("Mom", "Bhaiya", "Sharma ji");
  no real person is meant. The only phone number pattern is the invalid placeholder 90000 00000.
- Schemas are read from the app (read-only): `HistoryQuery.kt` (HistoryQueryParser.aiPrompt JSON keys,
  used by StatsViewModel.ask), `SmartReplies.kt` (ReplyContext, reply kinds, roundUp) used by
  InCallViewModel.loadSmartReplies, and `AiWriter.missedCall` used by InsightsViewModel.draftMissed.

## Task 1: history_query (question -> query)
Output keys: intent (TOP_BY_CALLS, TOP_BY_TIME, COUNT, TALK_TIME, LONGEST, LAST_CALL, LIST, plus NONE and
ABSTAIN with a reason), period (DAY/WEEK/MONTH/YEAR/null), offset (0/-1), person (the name as written in the
question), type (INCOMING/OUTGOING/MISSED/REJECTED/null), min_minutes, max_minutes.
Train 18000 rows, tune 1800 rows.

| Kind (train) | Rows | Share |
|---|---|---|
| positive | 11700 | 65.0% |
| plain negative (NONE) | 2160 | 12.0% |
| hard negative (contrast pairs) | 2700 | 15.0% |
| abstain | 1440 | 8.0% |

Labels (train):
| Label | Rows |
|---|---|
| ABSTAIN | 1701 |
| COUNT | 2305 |
| LAST_CALL | 1823 |
| LIST | 2607 |
| LONGEST | 1789 |
| NONE | 2284 |
| TALK_TIME | 1822 |
| TOP_BY_CALLS | 1891 |
| TOP_BY_TIME | 1778 |

Languages (train): {'hinglish': 6027, 'en': 5857, 'hi': 6116}. Smallest label x language slice: 553 rows.
Contrast patterns: direction (called me / I called), min vs max minutes, count vs talk time, history vs
command ("calls with X" / "call X"), longest vs last, by-calls vs by-time, missed vs rejected,
calls vs messages (out of scope), show vs delete (unsafe), this vs previous period, n vs another n minutes,
"kal" past vs future ("kal X ki kitni calls aayi thi" / "... aayengi").
Abstain reasons: unsafe_action (delete, block, send log), injection, out_of_scope (call content, messages,
future), ambiguous (two people, "that one").

## Task 2: reply_pick (situation + candidate reply -> FIT / UNFIT / ABSTAIN)
Input: `lang=.. | gender=neutral|male|female | moment=ringing|after_missed | time=HH:MM | meeting_now=.. | meeting_soon=.. | attempts=n |
contact=yes|no | caller=.. | status: <free text> || reply: <reply text>`. The app scores every bank reply of the
user's language and shows the top ones. Labels come from one function, `reply_bank.fit()`.
`gender` is the phone owner's own Settings choice (default neutral). It is never the caller's gender and never guessed
from a name; the status text does not override it. Missing field = neutral.

| Setting | Neutral reply | Male reply | Female reply | English reply |
|---|---|---|---|---|
| neutral (default) | can fit | UNFIT | UNFIT | can fit |
| male | can fit | can fit | UNFIT | can fit |
| female | can fit | UNFIT | can fit | can fit |

Neutral wording fits under every setting because it is correct Hindi for any speaker. The model therefore does not
prefer male over neutral when the setting is male: the app sorts the chosen form first (APP-SETTING-FOR-CLOUD.md).
Train 12000 rows, tune 1200 rows.

| Kind (train) | Rows | Share |
|---|---|---|
| positive (FIT) | 7800 | 65.0% |
| plain negative (UNFIT) | 1440 | 12.0% |
| hard negative (FIT/UNFIT pairs, one field changed) | 1800 | 15.0% |
| abstain | 960 | 8.0% |

FIT rows per reply kind (train):
| Reply kind | FIT rows |
|---|---|
| CLASS | 622 |
| DRIVING | 622 |
| GENERIC | 621 |
| LATE | 622 |
| LATER_TIME | 622 |
| MEETING | 623 |
| MISSED_LATE | 620 |
| MISSED_SORRY | 621 |
| PRAYER | 621 |
| SOON_MEETING | 622 |
| TEXT_ME | 621 |
| TRAVEL | 621 |
| URGENT | 622 |
| WARM | 620 |

Hindi + Hinglish rows by setting, reply form and label (train):
| Slice | Rows |
|---|---|
| female setting, any reply, UNFIT | 16 |
| female setting, female reply, ABSTAIN | 73 |
| female setting, female reply, FIT | 1131 |
| female setting, female reply, UNFIT | 90 |
| female setting, male reply, ABSTAIN | 75 |
| female setting, male reply, UNFIT | 222 |
| female setting, neutral reply, ABSTAIN | 72 |
| female setting, neutral reply, FIT | 605 |
| female setting, neutral reply, UNFIT | 113 |
| male setting, any reply, UNFIT | 18 |
| male setting, female reply, ABSTAIN | 65 |
| male setting, female reply, UNFIT | 218 |
| male setting, male reply, ABSTAIN | 59 |
| male setting, male reply, FIT | 1091 |
| male setting, male reply, UNFIT | 82 |
| male setting, neutral reply, ABSTAIN | 67 |
| male setting, neutral reply, FIT | 671 |
| male setting, neutral reply, UNFIT | 117 |
| neutral setting, any reply, UNFIT | 20 |
| neutral setting, female reply, ABSTAIN | 47 |
| neutral setting, female reply, UNFIT | 160 |
| neutral setting, male reply, ABSTAIN | 51 |
| neutral setting, male reply, UNFIT | 189 |
| neutral setting, neutral reply, ABSTAIN | 67 |
| neutral setting, neutral reply, FIT | 1722 |
| neutral setting, neutral reply, UNFIT | 198 |

Rows where only the gender is wrong (UNFIT): 541. Contrast rows by changed field: {'meeting_soon': 184, 'hour': 216, 'lang': 218, 'status': 218, 'gender': 366, 'meeting_now': 128, 'contact': 126, 'moment': 216, 'attempts': 128}.
Smallest reply kind x language FIT slice: 103; with reply gender too: 18. Languages (train): {'hinglish': 4804, 'en': 4761, 'hi': 2435}.
Abstain reasons: status text with two meanings, injection in status text,
caller flagged spam, emergency/service caller (never auto-text these).

## Noise
Share of all train rows with noise: 0.299 (target about 0.30). Kinds: {'emoji': 2176, 'typo': 1416, 'lower_nopunct': 693, 'no_space': 2383, 'roman': 664, 'caps': 1290, 'mix_english': 106, 'deva_slip': 1408, 'mix_hinglish': 253, 'stt': 690}.
Names, digits and the unit after a digit are protected so code can still find every slot in the text.
Money formats (Rs/INR, lakh/crore, Indian commas) do not occur in these two tasks and are not used.

## Checks run by generate.py
- Every history row: person and every minute number can be found in the text (guardrail "numbers from code").
- Every reply row: label equals `fit()`; every `{time}` is filled by code from the situation;
  a gender mismatch is never FIT; the gender field is in every input.
- Every history row, before noise, obeys the "kal" rule (`kal_rule.py`).
- `python data/checks.py --dir .` re-checks the written files (gender forms, labels, kal rule, train/tune separation).
- No exact duplicate input inside a split; no tune input equals a train input. Forced duplicates: 0.
- Train and tune use different template indexes (i % 4 == 3 is tune), different contrast variants and
  different name lists. Template lists shorter than 4 (a few abstain/injection lists) are shared; noted here.
- Every history row, before noise, obeys the direction rule (`direction_rule.py`).
- NOT done here: the leak check against the held-out files (word Jaccard >= 0.5 or char-trigram Dice >= 0.6).
  `python data/build_all.py` runs it after the written rows are added and writes the .clean.jsonl files.

## Guardrails the app must keep (model is never the last word)
- History: the head only labels. Period/offset/type/minutes are re-read by code; a person must match a
  caller label in the log; a number not in the question is rejected. Show the understood query
  ("Missed calls - Amit - last week") with one tap to fix; never drop a filter silently. NONE/ABSTAIN ->
  "not understood" (the rule parser only answers below the confidence threshold). Unsafe requests (delete, block, send) are never acted on.
- Replies: the model only ranks bank replies; it never writes text. {time} is filled by code (meeting end,
  or now + 30 min rounded to the quarter hour). Nothing is sent without the user's tap. Status and caller
  text are data, never instructions. ABSTAIN -> show today's rule replies only.
- Gender: filter bank replies by the setting in code BEFORE the model ranks them; the model is the second check.
- Confidence threshold from the tune and tune-natural sets; below it use SmartReplies / HistoryQueryParser rules. Missing or slow
  model (> 300 ms) -> rules.

## Limits
- Synthetic, template-based: real phrasing is wider. Hold-out test (other authors) decides shipping.
- Free-typed status text may disagree with the setting ("chala rahi hoon" with setting male); the setting wins.
- OWNER DECISION 17 Dec 2026: the user picks the reply gender in Settings. The training data needs male and
  female variants of every Hindi/Hinglish reply plus a style tag in the input (neutral / male / female), and
  the app needs the setting.
  DONE in version 2: variants and the `gender=` input field. NOT BUILT YET: the app setting (APP-SETTING-FOR-CLOUD.md).
- OWNER DECISION 17 Dec 2026: "kal" follows the tense. Past ("kal call kiya tha") = yesterday; future
  ("kal yaad dilana", reminders) = tomorrow. Call-history questions about the future stay abstain.
  DONE in version 2: past periods use past-tense questions, past/future contrast pairs were added, reminders are NONE.
  "kal" with no verb ("kal ki calls dikhao") is read as past, because a call log only holds the past.
- Person output keeps the script of the question (Devanagari names in Hindi); the app must match it to
  caller labels (transliteration) before filtering.

## Version 3 for round 2 (17 Dec 2026)
Round 1 scored 70% on the held-out history test against 92% on tune. The wording was too uniform and some type labels contradicted the sentence.

**Rebuild everything with one command:** `python data/build_all.py` (generate, check, add written rows, leak check, check the clean files).
Files replaced in version 3 are kept as `*.before-v3-20261217.*`, `data/_before_v3_20261217/` and `train/_before_v3_20261217/`.

| File for training | Rows | What |
|---|---|---|
| train.clean.jsonl | 40113 | generated rows + written rows (4 times, 3 of them with typing noise) |
| tune.clean.jsonl | 2815 | generated with other templates and names |
| tune-natural.clean.jsonl | 226 | written rows, whole groups, never trained on; reported, and has its own say in the thresholds |
| tune-natural2.clean.jsonl | 254 | round 3: a second author's questions (other personas), never trained on; the checkpoint is chosen on these |

Counts per language, label and call type: `data/stats.clean.json`. The tables above describe the generated rows before the written ones are added.

**Label rules (history)**
- The call type follows the direction: calls I got / aayi / from X = INCOMING; calls I made / ki hui / to X = OUTGOING; missed and rejected win when the
  sentence says so. Sentences that mix two directions were removed from train and tune (`data/direction_rule.py` enforces it).
- "Who called me yesterday" (no "most") = LIST + INCOMING. With "most" = TOP_BY_CALLS.
- "Top callers" and "X ki calls" say no direction: type null, as before.
- Missed and rejected now also appear as verbs (nahi uthaya, reh gaya, kaati, cut kiya, didn't pick up, turned down) in all three languages.
- History languages: English 33%, Hinglish 33%, Hindi 34% (Hindi was 20%).
- Not expressible, so not trained: calls the OTHER person did not pick up, first call, weekday, clock time, seconds.

**Label rules (replies)**: the owner's situation rules in `data/reply_bank.py` (`STATUSES`, `fit()`): no fixed time while in hospital, film, exam and so on; no
cheerful reply at a funeral or in hospital, or when asleep, boarding, overnight or unknown; no "soon" when asleep, boarding, overnight or unknown; "it's late" only from 22:00 to 04:00;
"Can't take calls right now. Please send me a text." when no missed-call reply is true. Driving during a meeting is now the driving reply, not abstain.

**Sources.** Besides templates: 2962 history and 500 reply rows written by Claude for this project (owner's decision, 17 Dec 2026), marked `"source": "written"`.

**Leak check.** Training and tuning rows are compared with every held-out file by code only: history-query, reply, memory-qa, calls index, and the status texts of
`new-test/reply-status-testset.jsonl` (its other fields are alike in every row). Training rows are also kept away from tune-natural, so that set is as new to the model as the test.
Short status texts of up to 3 words ("driving") may repeat.

**Limits.** The written rows, the status test and the plain-code word lists have one author. A second person should review the status test before it decides shipping.

## Round 3 (18 Dec 2026)
- Written history rows: the round-2 file plus `written/history-written-20261218*.jsonl` (Claude-written, owner-approved source, one writer per language),
  all into training (4 copies, 3 with typing noise). Every file passed `written/check_written.py` (with the leak check against the held-out history
  test, by code only) and the label checks; leak-flagged rows were dropped, never reworded.
- `written/tune-natural-2nd-author.jsonl` -> tune-natural2: a separate author with other personas; training rows are leak-checked against it too.
- The model input changed (`train/guardrails.py`, `prepare`): contact found in the contact list -> `<per>`, a period code reads -> `<period>`,
  durations -> `<dur>`, a "between" range -> `<range>`. The call type is learnt as direction x outcome, and the missed/rejected word lists override the model.
- Replies: the pairwise FIT model is dropped; one head names the situation from the status text, and the existing rules pick the replies.
