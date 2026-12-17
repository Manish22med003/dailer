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
     `kind`, `lang`, `gender` (`any` = English, `neutral`, `male`, `female`), `needs_time`, `text`. Keep the
     conditions in `suggest()` as they are. English texts change only as listed in "Wording change" below. `{time}` is filled by code, 12-hour without AM/PM in Hindi/Hinglish ("4:30").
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
and the assistant's "I'm in a meeting" status stay. Whether the assistant's automatic calendar status should also say "busy" is not decided.

## Tests (write first)
In `data/local/src/test/kotlin/com/gitdailer/data/local/replies/SmartRepliesTest.kt`:
- Default: no `karta/karti/raha hoon/rahi hoon/sakta/sakti/करता/करती` in any Hindi/Hinglish reply. Note that "meeting chal rahi hai",
  "lecture chal raha hai" and "baat nahi ho sakti" are neutral: those words agree with the noun, not the speaker.
- Male never returns a `female` reply, Female never a `male` one, for every kind.
- English output is the same under all three settings, and all existing tests still pass. Update only the
  tests that check the old "meeting" or "step out" wording.
- Settings round trip: an unknown or missing stored value reads as NEUTRAL; export and import keep the choice.

## Done when
Choosing Female and the reply language Hinglish shows "Gaadi chala rahi hoon..." style replies on the incoming screen; Neutral shows
"Gaadi chala rahe hain..."; the choice survives an app restart.
