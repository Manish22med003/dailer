# Git Dailer

A calm, private phone app for Android: Apple-Phone minimalism, practical power features and a
liquid-glass design. It is a real default dialer built on Android Telecom (`RoleManager`,
`InCallService`, `CallScreeningService`) and ships without the internet permission.

- Package: `com.gitdailer.phone` · minSdk 29 (Android 10) · targetSdk 36
- Kotlin, Jetpack Compose, Hilt, Room, DataStore, coroutines; 21 Gradle modules

> **Status: release candidate, not yet device-validated.** The code builds, 119 automated tests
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
- Proximity screen-off; a "return to call" pill on every screen

**Recents, contacts, favourites**
- Grouped call history with filters (All, Missed, per SIM), a call-back strip and call details
- Contacts with an A–Z scrubber, profile, editor, linking of duplicates, vCard export
- Private notes per contact, encrypted on the device
- Favourites grid with reordering (including accessibility actions)

**Protection**
- On-device call screening: rules (exact, prefix, country code, hidden, unknown callers) with
  block, silence, warn or always-allow actions and optional schedules
- Quiet hours, silence hidden or unknown callers, warnings for failed network verification and
  repeated short calls; contacts and people you recently called always get through
- System blocked-numbers list (shared with the phone and carrier) and numbers you reported

**Personalisation and data**
- Light, dark or system theme; 8 accent colours plus wallpaper colours on Android 12+; round or
  squircle keys; three haptic levels; glass effects; high contrast; reduced motion; larger layout
- Versioned backup and restore to a file you choose (no cloud); call-back reminders
- Permissions overview, PII-scrubbed diagnostics, open-source licences

Not included, deliberately: call recording, transcription and AI call features. Android does not
give third-party dialers call audio. Nothing is faked; see `docs/foundation/04-feature-register.md`.

## Architecture

```
app                     navigation, onboarding, intents, DI wiring
feature/calls           keypad, recents, favourites, call details
feature/contacts        contacts list, profile, editor
feature/incall          InCallActivity and in-call UI
feature/settings        settings, protection rules, backup, diagnostics, licences
telecom/service         InCallService, call store, notifications, screening, placement, reminders
telecom/core            pure-Kotlin call model and policies (unit-tested)
domain/protection       pure-Kotlin protection engine (unit-tested)
data/*                  contacts, call log, blocking, SIM, Room DB, DataStore settings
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
