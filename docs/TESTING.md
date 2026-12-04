# Testing

> Rule for this project: nothing is called "tested" unless a test actually ran. This page
> separates what has been verified automatically from what still needs physical devices.

## Automated (runs on any machine)

```
./gradlew testDebugUnitTest test     # JVM + Robolectric unit tests
./gradlew :app:lintDebug             # Android lint across all modules (checkDependencies)
./gradlew checkResourceCollisions    # also runs before every app build
```

Last run on 2026-12-03 for this release candidate: **119 tests, 0 failures**; **lint 0 errors**
(5 style warnings); release APK and AAB built with R8.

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
