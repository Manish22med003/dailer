# Git Dailer

A calm, private phone app for Android: Apple-Phone minimalism, practical power features and a
liquid-glass design. It is a real default dialer built on Android Telecom (`RoleManager`,
`InCallService`, `CallScreeningService`). No ads, no tracking; calls stay on the phone. The network is
used only for optional Google sign-in, Drive backup you turn on, the AI model download and Play updates.

- Package: `com.gitdailer.phone` · minSdk 29 (Android 10) · targetSdk 36
- Kotlin, Jetpack Compose, Hilt, Room, DataStore, coroutines; 25 Gradle modules (Drive backup is opt-in; `wear` is the watch app)

> **Status: release candidate, not yet device-validated.** The code builds, 232 automated tests
> pass and lint is clean. Calls, audio routing and OEM behaviour must still be checked on physical
> phones using the checklist in [docs/TESTING.md](docs/TESTING.md).

## Features

**Calling**
- Dial pad with T9 search across names and numbers (multi-language), auto-formatting, paste
  sanitising with vanity numbers, long-press `0`→`+`, `*`→pause, `#`→wait, `1`→voicemail
- MMI and secret codes, last-number recall, keypad tones and haptics
- Dual SIM done properly: per-contact and per-number SIM memory, last-used suggestion, system
  default, or ask with a same-country suggestion; roaming and international call warnings
- Emergency numbers bypass every prompt and check

**In call**
- Full-screen in-call UI over the lock screen, with a notification fallback (CallStyle)
- Mute, hold, keypad (DTMF), audio route picker (earpiece, speaker, wired, Bluetooth), add call,
  swap, merge, conference management, post-dial waits
- Call waiting: hold & answer, end & answer, decline; reply with a quick text; "remind me"
- Proximity screen-off; a green "return to call" pill on every screen with a live voice wave and timer
- Announce callers: the phone says "Call from Priya" while it rings (optional; quiet in silent mode
  unless headphones are connected)

**Recents, contacts, favourites**
- Grouped call history with filters (All, Missed, Unknown, per SIM), a call-back strip and call details
- Lock call history: Recents, call details and statistics ask for fingerprint, face or screen lock
  (the keypad and calling are never locked)
- Speed dial on keys 2–9, scheduled calls, temporary contacts that remove themselves, and birthday
  nudges
- Home-screen favourites widget and a Quick Settings tile for quiet hours
- Contacts with an A–Z scrubber, profile, editor, linking of duplicates, vCard export
- Private notes per contact, encrypted on the device
- Favourites grid with reordering (including accessibility actions)

**Protection**
- On-device call screening: rules (exact, prefix, country code, hidden, unknown callers) with
  block, silence, warn or always-allow actions and optional schedules
- Quiet hours, silence hidden or unknown callers, warnings for failed network verification and
  repeated short calls; contacts and people you recently called always get through
- Import a block list from a text or CSV file
- System blocked-numbers list (shared with the phone and carrier) and numbers you reported

**Insights and smart features (all offline)**
- Calls Wrapped: your year in calls (people, talk time, longest call, busiest day, peak hour)
- Call statistics: calls and talk time per day, week, month and year, top people by calls and by
  minutes, breakdown by direction and by calling app (WhatsApp, Teams…), with a private archive so
  totals outlive Android's short call-log window
- Ask about your calls in plain English ("who did I talk to most last month", "missed calls this
  week", "calls longer than 10 minutes"), answered by a built-in parser
- After-call notes: a quiet prompt after a real conversation with a contact; speak or type, and a
  call-back time in the note ("call her back Friday at 5") becomes a reminder
- Smart decline replies that know your calendar busy times, the hour and repeat attempts; a reply
  promising a time schedules a reminder to keep it
- Call brief on the call screen: when you last talked, for how long, missed tries since, last note
- Offline spam guard: an on-device pattern score (premium-rate, look-alike numbers, repeated short
  calls…) that can only warn, never block
- Calling cards: full-screen photo, GIF or video, poster-style name fonts and colours, and a
  per-contact choice to show or hide the number
- Caller name from the network (CNAP) when the operator sends one, and TRAI series labels
  (140 telemarketing, 1600 banks and services)
- Repeated calls ring: a second call within 3 minutes gets past quiet hours and silencing
- Their local time on international calls, with a late-night prompt
- Keep in touch: Favourites suggests people you usually talk to but haven't lately
- Best time to call each contact, from when your conversations happen
- WhatsApp voice, video and chat buttons on contacts and in Recents (when WhatsApp is installed)
- Duplicate finder by number, exact and similar names, with one-tap linking
- Work profile: caller ID, contact search and calendar, when the admin allows it
- Optional on-device AI (Gemini Nano via Android AICore, or Git Dailer AI: the free Qwen3 0.6B
  model, downloaded and installed inside the app with one tap, checksum-verified) that refines the features above; every feature works without it

**AI and call notes (on the phone)**
- Summarise with AI on each contact and on call details; an AI line on Calls Wrapped; decline
  replies prepared while the phone rings. Everything AI writes carries an AI badge
- Follow-ups: after a call, suggested "call back about…" reminders (from your note, or found by AI)
  with a chosen time; reminders have Snooze 1 hour
- Minutes from a recording: share a recording you made (e.g. with your phone's built-in recorder)
  to Git Dailer, and it transcribes it on the device, matches the call, guesses who said what, and
  writes a summary and action items you can save as a note and reminders. Needs Android 13+ with an
  on-device speech recogniser; who-said-what is a best guess

**Watch, SIMs and accounts**
- Wear OS app: favourites and recent calls on the watch, tap to call from the phone
- SIM by contact group (e.g. Work → SIM 2)
- Move phone-only contacts into your Google account; save contacts as a .vcf to Google Drive
- Optional Continue with Google (only email and name are shown; can be required for AI in builds
  made with `-Pgitdailer.signin=true`)

**Personalisation and data**
- Light, dark or system theme; 8 accent colours plus wallpaper colours on Android 12+; round or
  squircle keys; three haptic levels; glass effects; high contrast; reduced motion; larger layout
- Back up with Google (Android's end-to-end encrypted backup, restored on a new phone), file
  backup and restore, and opt-in Google Drive backup ([docs/DRIVE_BACKUP.md](docs/DRIVE_BACKUP.md)); call-back reminders
- Permissions overview, PII-scrubbed diagnostics, open-source licences

Not included, deliberately: call recording and live call transcription. Android does not give
third-party dialers call audio, so Git Dailer only works with recordings you made yourself and share to it. Nothing is faked; see `docs/foundation/04-feature-register.md`.

## Architecture

```
app                     navigation, onboarding, intents, DI wiring
feature/calls           keypad, recents, favourites, call details
feature/contacts        contacts list, profile, editor
feature/incall          InCallActivity and in-call UI
feature/settings        settings, protection rules, backup, diagnostics, licences
wear                    Wear OS companion (favourites, recents, call from phone)
telecom/service         InCallService, call store, notifications, screening, placement, reminders
telecom/core            pure-Kotlin call model and policies (unit-tested)
domain/protection       pure-Kotlin protection engine (unit-tested)
data/*                  contacts, call log, blocking, SIM, Room DB, DataStore settings, account, drive
core/*                  model, common, design system, shared UI, SmartDial, phone numbers
```

Logic that decides behaviour (call selection, controls, SIM choice, protection) lives in plain
JVM modules with no Android dependency, so it is fast to test. Platform callbacks are wrapped so
an exception can never take down the InCallService.

## Build

See [docs/BUILD.md](docs/BUILD.md). In short:

```
./gradlew testDebugUnitTest test :app:lintDebug
./gradlew :app:assembleRelease :app:bundleRelease
```

Release signing uses environment variables only. Without them the release build is debug-signed
and must not be published.

## Documentation

- [docs/TESTING.md](docs/TESTING.md): what is automated, and the device checklist still to do
- [docs/PRIVACY.md](docs/PRIVACY.md): data handling and each permission's purpose
- [docs/BUILD.md](docs/BUILD.md): build, signing, release checklist
- [THIRD_PARTY.md](THIRD_PARTY.md): adapted code and licences
- [docs/foundation/](docs/foundation/README.md): research, licence audit, Vision 2036, feature
  register, architecture, standards, roadmap and design language (written before implementation)
