# Git Dailer app task: "How should replies in Hindi sound?"
For: the Git Dailer cloud developer session (Android / Kotlin). Written 17 Dec 2026 from a read of
branch `claude/premium-android-dialer-mhmjn8` at a481a4a. No app code was changed.

## Owner decision (17 Dec 2026)
The user picks how their Hindi and Hinglish replies sound: **Neutral (default), Male, Female**.
- It is the gender of the **phone owner**, who is speaking. Never the caller's.
- Never guess it: not from a name, contact, Google account or photo, and not from `AssistantVoice` in
  `feature/assistant/.../AssistantProfile.kt` (that value is FEMALE even when the user never chose it).
- English replies do not change.

## Read this first: the app has no Hindi replies today
`SmartReplies.suggest()` returns English text only, `AiWriter.missedCall()` too, and there is no reply-language setting.
A gender filter alone would change nothing on screen, so step 3 (Hindi/Hinglish texts) is part of this task.
**Owner decision (17 Dec 2026):** add a second setting, "Reply language": **English (default)**, Hinglish, Hindi.
Show the Neutral / Male / Female choice only when Hinglish or Hindi is selected. Store it, back it up and pass it into
`ReplyContext` the same way as `replyGender` below. Do not follow the phone's language automatically.

## Changes
1. **Store the choice (on the phone).**
   - `core/model/src/main/kotlin/com/gitdailer/core/model/Settings.kt`: add
     `enum class ReplyGender(val wire: String) { NEUTRAL("neutral"), MALE("male"), FEMALE("female") }` and
     `val replyGender: ReplyGender = ReplyGender.NEUTRAL` in `SmartSettings`.
   - `data/preferences/src/main/kotlin/com/gitdailer/data/preferences/SettingsRepository.kt`: key
     `stringPreferencesKey("reply_gender")`; write it in `updateSmart`, read it in `toSmart` with `enumOr`
     (same pattern as `familyUnknown`), and add it to `K.strings` so it survives backup and restore.
   - Do not upload it to our server, web sync or the assistant profile.
2. **Settings screen.** `feature/settings/src/main/kotlin/com/gitdailer/feature/settings/SafetyPage.kt`, right after the
   `safety_calls_section` group that holds "Busy replies remind me". Use the existing `Segmented(title, options, selected, onSelect)`
   from `GeneralPages.kt` and `vm.update { it.copy(replyGender = ReplyGender.entries[i]) }`. Not Pro-gated.
   Strings in `feature/settings/src/main/res/values/strings.xml`: title "How should replies in Hindi sound?", options
   "Neutral", "Male", "Female", footnote e.g. "Neutral: baat karte hain. Male: baat karta hoon. Female: baat karti hoon."
3. **Rule replies.** `data/local/src/main/kotlin/com/gitdailer/data/local/replies/SmartReplies.kt`
   - Add `replyGender: ReplyGender = ReplyGender.NEUTRAL` and the reply language to `ReplyContext`
     (`:data:local` already depends on `:core:model`).
   - For Hindi/Hinglish take the texts from `reply_bank.json` (in this folder, ship it as an asset; do not retype it). Each entry has
     `kind`, `lang`, `gender` (`any` = English, `neutral`, `male`, `female`), `needs_time`, `text`. The
     conditions in `suggest()` and the English texts change only as listed in "Wording change" and "Situation rules" below. `{time}` is filled by code, 12-hour without AM/PM in Hindi/Hinglish ("4:30").
   - Filter, the same rule as `gender_ok()` in `data/reply_bank.py`:
     `reply.gender == "any" || reply.gender == "neutral" || reply.gender == setting.wire`.
   - Order: with Male or Female chosen, show that form first; use neutral only if it is missing. Never show two forms of the same reply.
   - Set `remindAt` from code as today. `CallbackTime` in `feature/incall/.../ReplyRules.kt` reads English only, so it cannot
     find a promise in a Hindi text.
4. **Pass it in.** `feature/incall/src/main/kotlin/com/gitdailer/feature/incall/InCallViewModel.kt`, `loadSmartReplies`:
   inside the coroutine read `settings.smartNow().replyGender` (not `smartSettings.value`, which may still be the default just
   after a cold start) and put it in `ReplyContext`.
5. **Reply ranking (when the trained model arrives).** Filter by gender in code first, then rank. The model input must be
   exactly this, with `gender` second:
   `lang=hi | gender=female | moment=ringing | time=16:05 | meeting_now=until 16:30 | meeting_soon=none | attempts=1 | contact=yes | caller=none | status:  || reply: <text>`
   (`lang` en/hinglish/hi; `moment` ringing/after_missed; `meeting_soon=ends HH:MM`; `caller` none/spam_suspected/emergency_or_service.)
6. **Free AI text.** `SmartReplies.aiPrompt` (and `AiWriter.missedCallPrompt`, used by `InsightsViewModel.draftMissed`): when the
   reply language is Hindi or Hinglish, tell the model which form the speaker uses. Nothing changes for English.

`HistoryQuery.kt` needs no change for this setting.

## Wording change (owner decision, 17 Dec 2026)
The app only knows that a time is busy, not why, so a smart reply must not claim a meeting (it may be a hospital visit or a funeral).
`reply_bank.json` in this folder already has the new texts. In `SmartReplies.kt` `suggest()`:
- busy now: "I'm busy until {time}. I'll call you back after."
- busy soon: "I'm about to get busy. I'll call you back around {time}."
- several calls: "Saw your calls. Is it urgent? Please text me." ("I'll step out" is removed)

`aiPrompt` must not tell the model it is a meeting either. Do not change texts the user picks or writes: the default quick replies
and the assistant's "I'm in a meeting" status stay. **The assistant's automatic calendar status also says busy
(owner decision, 17 Dec 2026):** "Busy right now, back after 3:30 PM" instead of "In a meeting, back after 3:30 PM". Change the spoken text, the
screen text and the settings footnote (`details_calendar_foot`). "In a meeting" stays when the owner picks it.

## Situation rules (owner decision, 17 Dec 2026)
A reply must not promise or claim something that is false for what the owner is doing. The rules are `fit()`, `read_status()` and
`rule_replies()` in `data/reply_bank.py` (training folder, not in this repo); everything the app needs is written here.
`reply_bank.json` in this folder has the new texts: prayer replies now suit every faith and praying at home ("Abhi prayer mein hain").

### A. Build now: these need no status
1. **4:00 to 5:59 am.** "It's late here. I'll call you tomorrow morning." is shown only from 22:00 to 3:59. From 4:00 to 5:59 show
   "Can't take calls right now. Please send me a text." (`TEXT_ME`, no reminder). Example: a call at 05:10 must not get "tomorrow morning".
2. **Busy soon.** Do not add `LATER_TIME` when an event starts within 10 minutes: now a call at 13:55 before a 14:00-14:45 event can
   get "I'll call you back at 2:30 PM", which is inside the event. Show `SOON_MEETING` only.

### B. Status comes from "Right now I'm..." (owner decision, 17 Dec 2026)
Use the assistant's existing choice (`Availability` in `feature/assistant/.../AssistantProfile.kt`); no new typing box. Add three choices:
at a hospital, in prayer, in class. Keep existing wire names unchanged; before shipping, check that our server and the Sarvam agent accept the
new ones (an old app reads an unknown name as UNAVAILABLE).
- Map the choice straight to a status, without `ReplyStatus.read`: DRIVING = `driving`, TRAVELLING = `travel`, SLEEPING = `asleep`,
  hospital = `hospital`, prayer = `prayer`, class = `class`. UNAVAILABLE, BUSY, IN_MEETING, OUT_OF_OFFICE, ON_HOLIDAY and UNWELL = `unknown`
  (no promise of "soon" or of a fixed time), but only if the owner really chose one: a default that was never chosen = `none`.
- Use it only while it is on and not expired, including a status the phone put on by itself (driving, sleeping). Never use calendar titles.
- Add `status` to `ReplyContext` (default `none`) and fill it in `loadSmartReplies`. It must also work when the assistant is off; if the choice
  cannot be read without the assistant, say so in the handoff instead of guessing.
- `ReplyStatus.read` (step 1) is needed only for the owner's own note text, if the app uses it here.

**Step 1: read the status.** New pure function `ReplyStatus.read(text)`. The order matters:
1. Blank text = `none`.
2. Normalise the text and every phrase the same way: lower case; `Normalizer` NFD; remove U+093C (nukta); change U+0901 to U+0902;
   keep only a-z, 0-9 and U+0900-U+0963, with one space between words and one at each end. Match whole phrases: `" $text ".contains(" $phrase ")`.
3. Collect every status with a matching phrase. If `overnight` or `boarding` matched, drop `travel`.
4. Not exactly one status left = `unknown`.
5. Any doubt phrase matches = `unknown`. For `driving` and `asleep` the "other person" phrases count as doubt too.
6. Otherwise that status. Never guess, and do not add fuzzy matching: spelling mistakes are the trained model's job.

| Status | Phrases (English, Hinglish, Hindi) |
|---|---|
| `driving` | driving, at the wheel, gaadi chala raha, gaadi chala rahi, chala raha hoon, chala rahi hoon, drive kar raha, drive kar rahi, ड्राइविंग, चला रहा हूँ, चला रही हूँ, ड्राइव कर रहा, ड्राइव कर रही |
| `class` | in class, lecture, tuition, class mein, class chal, coaching, क्लास में, क्लास चल, लेक्चर, ट्यूशन, कोचिंग |
| `prayer` | praying, prayer, temple, mosque, church, gurudwara, puja kar, puja mein, puja chal, namaz, mandir, masjid, पूजा कर, पूजा में, पूजा चल, नमाज़, प्रार्थना, मंदिर, मस्जिद, चर्च, गुरुद्वारे |
| `travel` | travel, travelling, train, on the bus, metro, safar, bus mein, सफ़र, यात्रा, ट्रेन, बस में, मेट्रो |
| `gym` | gym, workout, yoga, kasrat, जिम, कसरत, योग |
| `hospital` | hospital, icu, surgery, aspatal, अस्पताल, हॉस्पिटल, आईसीयू, ऑपरेशन |
| `funeral` | funeral, cremation, condolence, antim sanskar, shok sabha, अंतिम संस्कार, शोक सभा |
| `film` | movie, film, cinema, फ़िल्म, मूवी, सिनेमा |
| `exam` | exam, pariksha, परीक्षा, एग्ज़ाम |
| `wedding` | wedding, shaadi, शादी |
| `asleep` | sleeping, asleep, so raha, so rahi, सो रहा, सो रही |
| `boarding` | boarding, flight, बोर्डिंग, फ़्लाइट |
| `overnight` | overnight, night train, night bus, raat ki train, raat ki bus, raat bhar ka safar, रात की ट्रेन, रात की बस, रात भर का सफ़र |
| doubt | or, maybe, not, tomorrow, over, finished, ended, parked, cancelled, back from, waiting, licence, license, test, ya, shayad, nahi, kal, khatam, wapas, cancel, या, शायद, नहीं, कल, ख़त्म, वापस, रद्द, लाइसेंस |
| other person | is driving, is sleeping, driver, raha hai, rahi hai, rahe hain, ड्राइवर, रहा है, रही है, रहे हैं |

**Step 2: which replies may be shown.** "Yes" means the status allows it; the usual conditions (clock, calendar, attempts, contact) still apply.

| Status | Own reply | Fixed time (`LATER_TIME`) | "Soon" (`GENERIC`, `MISSED_SORRY`) | Cheerful (`WARM`) | `TEXT_ME` |
|---|---|---|---|---|---|
| none, gym | - | yes | yes | yes | yes |
| driving | `DRIVING` | no | yes | yes | no |
| class | `CLASS` | no | yes | yes | yes |
| prayer | `PRAYER` | no | yes | yes | yes |
| travel | `TRAVEL` | no | yes | yes | yes |
| film, exam, wedding | - | no | yes | yes | yes |
| hospital, funeral | - | no | yes | **no** | yes |
| asleep | - | no | **no** | **no** | yes |
| boarding, overnight | `TRAVEL` | no | **no** | **no** | yes |
| unknown | - | no | **no** | **no** | yes |

- `MEETING` and `SOON_MEETING` stay allowed with every status: their time comes from the owner's calendar.
- `URGENT` and `LATE` are not used while driving. `GENERIC` and `WARM` are not used from 22:00 to 5:59; `WARM` only for saved contacts and not during an event.
- **After a missed call** (`moment=after_missed`): `MISSED_SORRY` from 6:00 to 21:59, `MISSED_LATE` from 22:00 to 3:59, `URGENT` as above, and also
  `DRIVING` or `CLASS` when that is the status. If neither missed-call reply is allowed (4:00-5:59, or a "no soon" status by day), use `TEXT_ME`;
  while driving the `DRIVING` reply is there.

**Step 3: order.** Keep the allowed replies in this order, one per kind, at most 3. Use the `_1` text, but for `TRAVEL` the `_2` text
(`_1` also claims a weak network, which may be untrue):
`URGENT > DRIVING > CLASS > PRAYER > TRAVEL > MEETING > SOON_MEETING > LATE > MISSED_LATE > MISSED_SORRY > LATER_TIME > GENERIC > TEXT_ME > WARM`.
With an **empty** status keep today's list and order: do not add `GENERIC`, `TEXT_ME` or `WARM`, except `TEXT_ME` at 4:00-5:59.
Add the missing names to `SmartReply.Kind`. `remindAt` stays null for every kind without a time; `LATE` keeps its morning reminder.

| Situation (English) | Shown first | Must not be shown |
|---|---|---|
| "driving", event until 4:30 PM | I'm driving right now. I'll call you when I stop. | Please send me a text. |
| "at the hospital", 2:10 PM, contact | Sorry, I can't talk right now. I'll call you back soon. | I'll call you back at 2:45 PM. / Hey, can't pick up now... |
| "sleeping", 11:00 AM | Can't take calls right now. Please send me a text. | I'll call you back soon. / I'll call you back at 11:30 AM. |
| "boarding now", 1:40 PM | Travelling right now. Will call once I arrive. | I'll call you back soon. |
| "my husband is driving" (unknown) | Can't take calls right now. Please send me a text. | I'm driving right now. |
| "in class", after a missed call, 12:05 PM | I'm in class right now. I'll call you after it ends. | I'll call you back at 12:45 PM. |
| "fixing a tap" (unknown) | Can't take calls right now. Please send me a text. | I'll call you back soon. |

## Tests (write first)
In `data/local/src/test/kotlin/com/gitdailer/data/local/replies/SmartRepliesTest.kt`:
- Default: no `karta/karti/raha hoon/rahi hoon/sakta/sakti/करता/करती` in any Hindi/Hinglish reply. Note that "meeting chal rahi hai",
  "lecture chal raha hai" and "baat nahi ho sakti" are neutral: those words agree with the noun, not the speaker.
- Male never returns a `female` reply, Female never a `male` one, for every kind.
- English output is the same under all three settings, and all existing tests still pass. Update only the
  tests that check the old "meeting" or "step out" wording.
- Situation rules: every row of the example table above; 3:59, 4:00, 5:59 and 6:00; an event in 5 minutes gives no `LATER_TIME`; every status at every
  hour, ringing and after a missed call, gives at least one reply in all three languages.
- `ReplyStatus.read`: one phrase per status and language, "gaadi chala rahi hoon" = driving, "गाडी चला रहा हूं" (no nukta) = driving, "bhai drive kar raha hai",
  "car parked", "kal exam hai", "gym ya class" and "Pooja ke saath" = unknown.
- Settings round trip: an unknown or missing stored value reads as NEUTRAL; export and import keep the choice.

## Done when
Choosing Female and the reply language Hinglish shows "Gaadi chala rahi hoon..." style replies on the incoming screen; Neutral shows
"Gaadi chala rahe hain..."; the choice survives an app restart.
