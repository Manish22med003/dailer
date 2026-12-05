# Testing

> Rule for this project: nothing is called "tested" unless a test actually ran. This page
> separates what has been verified automatically from what still needs physical devices.

## Automated (runs on any machine)

```
./gradlew testDebugUnitTest test     # JVM + Robolectric unit tests
./gradlew :app:lintDebug             # Android lint across all modules (checkDependencies)
./gradlew checkResourceCollisions    # also runs before every app build
```

Last run on 2026-12-05: **309 tests, 0 failures**; **lint 0 errors**. That run includes the
conversation-memory modules (`domain:memory`, `data:memory`, `core:recording`, `feature:memory`).

| Area | What is covered |
|---|---|
| `core:smartdial` | T9 name and number matching, multi-language maps, match positions |
| `core:phonenumber` | Parsing, formatting, E.164, region detection, same-number checks |
| `core:common` | PII scrubbing for diagnostics |
| `domain:protection` | Full rule precedence: emergency, system-blocked, allow rules, contacts, quiet hours, heuristics |
| `telecom:core` | Primary/secondary call selection, in-call control availability, audio route choice, missed-call tracking, SIM resolution chain, duration formatting |
| `telecom:service` | Call notifications (channels, full-screen intent, CallStyle fallback, private lock screen, localized protection reasons), verdict cache |
| `data:*` | Call-log grouping, duplicate detection, Room DAOs, field encryption for notes |
| `feature:*` | Paste sanitising and secret codes, contact search, contact editor validation, rule validation, backup format (round trip, golden v1 file, unknown fields, future versions rejected) |
| `domain:memory`, `data:memory`, `core:recording`, `feature:memory` | Date resolution, action extraction (commitment vs suggestion), summary A–K and AI grounding, prompt-injection neutralising, search and cited answers, speaker clustering, voice activity, chunked AES-GCM audio (tamper, truncation, recovery), passphrase archive, encrypted Room storage, retention, crypto-shred, pipeline end to end on stored transcripts |
| `app` | Launch intents (DIAL/VIEW/tel sanitising, call-log intent), and **Robolectric smoke tests that start `MainActivity` with the real Hilt graph**: onboarding, all four tabs, every Settings page |

## Not yet verified: needs physical devices

This project was built in a cloud environment with no emulator or hardware. The items below
depend on Telecom, the modem or OEM behaviour and **have not been run on a device**. Treat them
as the acceptance checklist before any store release.

### Device matrix (minimum)

| Device | Why |
|---|---|
| Pixel (Android 15/16) | Reference platform, CallEndpoint audio API, full-screen intent permission |
| Samsung Galaxy (One UI, dual SIM) | Most common OEM, aggressive battery management, dual SIM |
| OnePlus / Oppo (ColorOS) | Dual SIM, custom telephony stack |
| Xiaomi (HyperOS) | Autostart and battery restrictions |
| One Android 10 device | minSdk 29: CallAudioState path, legacy subscription listener |

### Checklist

1. **Default role:** request from onboarding and from Settings; decline once, then accept; revoke in system settings and confirm the app degrades without crashing.
2. **Outgoing:** single SIM; dual SIM with "ask every time"; per-contact and per-number SIM memory; roaming and international warnings; emergency number (verify it bypasses all prompts; use the carrier's test procedure, never a real emergency call); MMI codes such as `*#06#`; pauses and waits (`,` `;`).
3. **Incoming:** locked and unlocked; full-screen intent on Android 14+ with the permission granted and revoked; answer and decline from the notification; reply with a quick response.
4. **In call:** mute, hold, DTMF, speaker, wired headset, Bluetooth headset (with and without BLUETOOTH_CONNECT), proximity screen-off, add call, swap, merge, conference split.
5. **Call waiting:** hold & answer, end & answer, decline.
6. **Protection:** screening silences or blocks per rules within the 3.5 s budget; contacts always ring; system-blocked numbers; quiet hours across midnight.
7. **Missed calls:** notification appears once (no duplicate with the system), call back and message actions, cleared when Recents opens.
8. **Reminders:** fire after reboot (BOOT_COMPLETED reschedule); inexact timing is acceptable.
9. **Process death:** kill the app during a call; Telecom rebinds the InCallService and the UI recovers.
10. **Backup:** export on device A, restore on device B; vCard export opens in another contacts app.
11. **Accessibility:** TalkBack through the keypad, in-call controls and settings; font scale 200 %; Larger layout; Reduce motion.
12. **Smart features:** AI model download on Wi-Fi and mobile data, airplane mode mid-download, cancel; speed dial (long-press 2–9, assign, remove); scheduled call fires; temporary contact disappears after its date; birthday notification at 9:00; favourites widget calls on tap; Quick Settings tile toggles quiet hours; block-list import from a file.
13. **Lock call history:** with a fingerprint, with only a PIN, and with no screen lock (must not lock you out); relocks a minute after leaving the app; keypad and an incoming call still work while locked.
14. **Work profile:** caller ID and search for work contacts when the admin allows it, and graceful absence when not.
15. **WhatsApp:** voice, video and chat buttons appear only when WhatsApp (or Business) is installed and open the right chat.
16. **Ongoing-call pill:** leave an active call; the green pill slides in with a moving voice wave and a running timer; it turns amber and still when the call is on hold; the bars stay still with Reduce motion on; tapping returns to the call.
17. **Announce callers:** ringer on, silent and vibrate (speaks only with headphones in silent/vibrate); stops on answer, decline or hang-up; not spoken for blocked/silenced callers.
18. **Follow-ups:** after a call, suggested follow-ups appear in the note sheet; change the time; save; the reminder shows "Call X" with the reason, Call and Snooze 1 hour; it also lists on the contact page.
19. **Minutes:** from call details, the Minutes screen still transcribes a recording from the phone's own recorder (Android 13+). Audio shared to Git Dailer now opens the encrypted conversation library (item 25).
20. **AI cards:** Summarise with AI on a contact and on call details; the AI line on Calls Wrapped; each carries the AI badge; nothing shows when AI is off.
21. **SIM by group:** assign a group to SIM 2; a contact in that group dials on SIM 2 unless the contact has its own choice.
22. **Move to Google / Drive:** move phone-only contacts to the Google account (notes and favourites follow); save contacts .vcf to Drive in a `-Pgitdailer.drive=true` build; only the "Git Dailer" folder is touched.
23. **Continue with Google:** sign in and out from Settings; with `-Pgitdailer.signin=true`, turning on AI asks for sign-in first. Expect DEVELOPER_ERROR until the package and SHA-1 are registered in the Google Cloud project.
24. **Wear OS:** install the wear APK signed with the same key; favourites and recents appear after opening and leaving the phone app; tapping a person calls from the phone.
26. **Floating call pill:** Settings → Calling → Floating call pill (second group). Turning it on opens Android's "Display over other apps" page the first time. During a call press Home: a black pill appears just below the status bar with the timer and moving bars (amber "On hold" when held). Tap it: name, Mute, Speaker, Open and End appear, and it folds back after 6 s. Open returns to the call screen; End hangs up and the pill disappears. Returning to Git Dailer hides it (the in-app green bar takes over). Turn the permission off in Android settings: no pill, the call notification still works. Check on a phone with a punch-hole camera and in landscape.
27. **Intelligent redial:** call a busy number: the ended screen shows "Redial in 5" and calls again on the same SIM (up to 3 times); Cancel stops it. An unanswered call shows Redial and Close only. Emergency numbers never redial.
28. **Suggested now:** with an empty keypad, people you often call around this time of day appear above the keypad (after about two recent calls at a similar time).
29. **Network & carrier:** Settings → Network & carrier shows, per SIM, carrier, "Calls over" (4G VoLTE / 5G VoNR / Wi-Fi calling / 3G / 2G), mobile data (5G shows as 5G on NSA networks), signal bars and dBm, roaming. Compare with the status bar; Refresh updates it.
30. **Personal call recording (APK built with `-Pgitdailer.callrec=true`):** Conversation settings → Call recording → Turn on in Accessibility settings → enable "Git Dailer call recording". During a call a Record button appears; Stop shows the time. Check both voices are audible on playback (earpiece, speaker, Bluetooth). Turn on "Record every call": answered calls record and stop when the call ends. A notification shows while recording. If Android still silences the app, "Microphone in use" appears and nothing is saved. A standard (Play) build shows none of this.
25. **Conversation memory** (tracker: [`docs/memory/03-implementation-tracker.md`](memory/03-implementation-tracker.md)):
    1. Import a 5-minute call recording from Files; share one from the phone's recorder. Each is matched to the right call or contact. Turn on airplane mode: nothing changes, because nothing goes online.
    2. On an Android 13+ phone with an on-device recogniser: lines appear one by one with times. Choose English (India) for Hinglish and Hindi for Hindi. On a phone without one, the conversation says "No on-device transcription" and keeps the audio.
    2a. **Offline speech models.** Conversation settings → Offline speech models → English (India) → Download. The row shows a percentage, then "Installed"; turn on airplane mode and process a recording: lines appear with times. Repeat with Hindi on an Android 10–12 phone (no phone recogniser). Set Speech engine to "Offline model" on an Android 13+ phone and confirm it uses the model. Delete the model: the row goes back to its size and the storage is freed. Interrupt a download (Wi-Fi off) and check it shows "Waiting for network" and resumes. Note the APK size: Vosk adds about 10 MB per CPU type (the universal APK about 30 MB more).
    3. With two speakers, pick "Which voice is yours?". Commitments move to You and the other person. A low-confidence speaker shows "?", and a low-confidence line shows "uncertain".
    4. Summary sections A–K. Tap a bullet and playback starts there. Switch between concise and detailed. Long-press a bullet to edit it.
    5. In Actions, "I'll send the quote tomorrow" is a commitment with a date and "maybe we should…" is a suggestion. Nothing becomes a reminder until you tap. "Next Friday or so" asks for a date. Remind me sets a reminder that fires and shows on the contact page. Snooze, reschedule, done and not-a-task all work, and a reminder is cancelled when its conversation is deleted.
    6. Contact page → Conversations shows the brief, facts to confirm and the timeline. Keep out of AI hides them from Ask. Lock asks for a fingerprint.
    7. In Ask, try "what did Rahul promise?", "what's pending?" and "decisions last month". Each answer lists sources, and tapping one opens the conversation at that moment.
    8. Voice note: start, pause, resume and stop from the screen and from the notification. Kill the app mid-recording, reopen it, and the audio up to the last few seconds is kept and marked interrupted.
    9. **No call recording UI:** during a call the in-call screen has no Record button. Start a voice note during a call: if Android mutes the microphone, the recorder shows "Microphone in use" and saves nothing. Calling keeps working.
    10. Link the recorder folder (usually Recordings/Call on Samsung, MIUI/sound_recorder/call_rec on Xiaomi; check on the device). Make a call with the phone's own recorder on, then tap "Import new recordings now".
    11. Retention: set "Delete audio after 30 days" and use per-conversation "Delete audio now, keep transcript". Audio goes and the transcript stays. Delete everything wipes the library and the key.
    11a. Conversation menu → Save audio to Files: the warning appears, then the file picker. The saved file plays in another app and matches the original length. Cancel the picker and nothing is written.
    12. Export an encrypted backup with and without audio, restore it on another phone with the passphrase, and confirm a wrong passphrase fails.
    13. Lock conversations: with a fingerprint, with only a PIN, and with no screen lock (the toggle is disabled). It relocks a minute after leaving.
    14. Long recording (60+ minutes): processing runs in the background, waits during a call, survives a reboot and resumes at the line where it stopped.

