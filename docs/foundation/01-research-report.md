# 01 — Research Report & Repository Comparison

Method: every repository was cloned and its **source** read (not just its README). Commit hashes
are in `02-licence-matrix.md`. GPL-3.0 repositories were studied for behaviour and pitfalls only;
no code was copied from them (clean-room rule).

## 1. Repositories studied

| Repository | Language / UI | Size (Kotlin/Java files) | Architecture | min/target SDK | Tests | Activity | Verdict |
|---|---|---|---|---|---|---|---|
| **oxcened/opendialer** (Apache-2.0) | Kotlin + some Java, **Jetpack Compose** | 204 | Multi-module (core/data/feature), Hilt, Flow + legacy LiveData, use-case layer | 24 / 37 | ~12 meaningful unit-test files (audio routing, call action policy, display selection, missed-call tracker, dedupers) | Active; v0.3.4 (2026-09), 200+ commits | **Engineering base for Telecom and SmartDial.** UI not reused. |
| **AOSP Dialer** (Apache-2.0) | Java, XML | very large | Monolithic, internal APIs | — | Extensive but tied to the platform build | Dormant (last change Feb 2025, bot) | Source of proven algorithms (SmartDial, call-log grouping). Already partly inside OpenDialer. |
| **FossifyOrg/Phone** + Commons 7.1.3 (GPL-3.0) | Kotlin, XML + ViewBinding | 59 + Commons | Static singletons, EventBus, no DI/ViewModel | 26 / 36 | **0** | Active (2026-11) | Study only. Mature feature set, weak structure. |
| **SimpleMobileTools/Simple-Dialer** (GPL-3.0) | Kotlin, XML | 54 | Same as Fossify (its predecessor) | 23 / 34 | **0** | Archived (last code 2023) | Study only. |
| **dhilipmpms/NovaDial** (GPL-3.0) | Kotlin, XML (+1 Compose screen) | 107 | Fossify fork + caches, Shizuku | 26 / 36 | 57 unit tests, none telephony | Active (2026-11) | Study only. Valuable notification hardening lessons. Recording via Shizuku/scrcpy is not Play-viable. |
| **user-grinch/RivoPhoneApp** (Proprietary) | — | **0 (no source published)** | — | — | — | Releases via Play | UX reference (screenshots) only. |
| **chrisbanes/haze** (Apache-2.0) | Compose Multiplatform library | — | Library | 23 | Yes | Very active (2026-12-03) | **Adopt** as dependency for blur. |
| **Kyant0/AndroidLiquidGlass** `backdrop` (Apache-2.0) | Compose library (AGSL shaders) | — | Library | 21 (shader effects need 33+) | — | Very active (2026-12-02) | **Spike** for lens/refraction glass. |

## 2. Engineering comparison: best implementation per area

| Area | OpenDialer (Apache) | Fossify / NovaDial (GPL, study only) | AOSP (Apache) | **Best choice for us** |
|---|---|---|---|---|
| **Dial pad** | Compose dialpad, shared tone player, text-editing helper with tests | Touch-down entry, multi-touch pressed-set, tone muted in silent mode, `sendDialerSpecialCode` for `*#*#…#*#*`; NovaDial adds MMI/USSD via `handleMmi` | `DialpadFragment`, as-you-type formatting | **Own Compose keypad** (new design). Reuse OpenDialer's tested text-editing logic. Implement press-on-down, multi-touch, silent-mode tones, secret codes and MMI handling ourselves from platform docs. |
| **Number formatting** | Platform utils | No as-you-type; formats by UI locale (bug) | `PhoneNumberFormattingTextWatcher` | **libphonenumber `AsYouTypeFormatter`**, region from **SIM country → network country → locale**. |
| **Contacts** | Repositories with Flow; contact dedupe; favourites/profile data | Full re-query each screen, no observer, linear scans for caller-ID; NovaDial adds observer cache | `ContactInfoHelper` (via OpenDialer `callsCache`) | **Own repository**: ContentObserver-driven Flow, minimal projections, `PhoneLookup` for caller-ID, NovaDial's lesson about never caching a pre-permission empty list. |
| **Recents** | Repository + mapping tests | `Calls.LIMIT_PARAM_KEY` paging (Google issue 175198972), `NUMBER_PRESENTATION`, consecutive grouping with same SIM/day | `CallLogGroupBuilder` | **AOSP grouping rules** reimplemented in Kotlin, with tests; LIMIT_PARAM_KEY paging; presentation handling. |
| **T9** | **AOSP SmartDial** (`SmartDialNameMatcher`, `SmartDialPrefix`, `CompositeSmartDialMap`, Latin/Cyrillic/Greek…) | Substring on full rescan per keystroke; Cyrillic only when locale is `ru`; no initials | Origin of SmartDial | **AOSP SmartDial via OpenDialer `core/aosp`** + a precomputed in-memory index + frecency ranking. Clearly the best of the three. |
| **Calling (outgoing)** | `CallPlacementRepositoryImpl`: default account → single → picker; voicemail URI | Order: forced picker → intent extra → per-number SIM → default → picker; `STATE_SELECT_PHONE_ACCOUNT` handled | — | **OpenDialer placement** extended with per-contact SIM, `STATE_SELECT_PHONE_ACCOUNT`, emergency short-circuit. |
| **Incoming / InCallService** | Hilt-injected `InCallServiceImpl`, `CallsHandler` StateFlow store, **`CallStyle`** notifications, `startForeground(..., PHONE_CALL)`, `canUseFullScreenIntent()` check, proximity sensor, reliability checklist | Fossify: RemoteViews notification, no foreground service, sets `AudioManager.mode` itself (wrong). NovaDial: phoneCall FGS, **300 ms notification coalescing**, FSI once per ringing call, `FLAG_UPDATE_CURRENT`, call-keyed actions | `InCallUI` (huge) | **OpenDialer's service layer**, hardened with NovaDial's *lessons* (re-implemented): update throttling, FSI-once, call-keyed PendingIntents, never stop an FGS before `startForeground`. |
| **Dual SIM** | Handle → subscription by `subscriptionId.toString() == handle.id` (fragile) | Labels from `PhoneAccount`; per-number preference keyed by E.164; **index-based "SIM 1/2" (bug)** | — | **Own `SimRegistry`**: `TelephonyManager.getSubscriptionId(handle)` (API 30+) with fallbacks; identity = serialized `PhoneAccountHandle`; per-contact + per-number preferences; duplicate-label handling. |
| **Call controls** | **`CallEndpoint` (34+) with `CallAudioState` fallback**, route picker, mute via Telecom; unit-tested route selector and action policy | Deprecated `CallAudioState` only; mute via AudioManager (wrong); good conference capability gating | — | **OpenDialer `TelecomAdapter` + `AudioRouteSelector` + `CallActionPolicy`** (with their tests), plus Fossify-style capability gating for conference management (re-implemented). |
| **Blocking** | `BlockedNumbersData` for block/unblock | `CallScreeningService` responding within **5 s**; fail-open on errors (#705); hidden/unknown options | — | **Own rule engine** in `CallScreeningService` (fail-open, <50 ms), system `BlockedNumberContract` for lists. |
| **Architecture** | Best of the set: modular, DI, Compose. Some legacy (LiveData, Java, Gson, Picasso, Guava 21, Firebase) | Singletons, EventBus, XML | Monolith | **OpenDialer-style modularisation**, modernised (pure Flow/coroutines, no Firebase/Gson/Picasso/Guava). |
| **UI** | Material 3 look | Utilitarian XML | Legacy | **Entirely new in-house design system** (glass, typography, motion). |
| **Testing** | Some real unit tests + reliability checklist | None (Fossify), few non-telephony (NovaDial) | Platform | **Ours must exceed all**: unit + Robolectric UI + screenshot + benchmarks + manual HW checklist. |

## 3. Key pitfalls (consolidated from source reading and changelogs)

1. **A crash in the InCallService makes Telecom fall back to the system dialer mid-call** (NovaDial #116). The service layer must be defensive. Never stop a foreground service before `startForeground` has run.
2. Call notifications: use `CallStyle` with the `phoneCall` FGS type. Show the full-screen intent **once** per ringing call. Check `canUseFullScreenIntent()` (Android 14+ revocable).
3. **Throttle notification updates** (Android drops updates faster than about 5/s). Always post the final state. Use `FLAG_UPDATE_CURRENT`. Tag actions with a call id so stale Answer taps are ignored.
4. Audio: `CallEndpoint` on 34+, `CallAudioState` below. Read mute from Telecom. **Never set `AudioManager.mode` yourself.**
5. `CallScreeningService` must respond within 5 s and **fail open**: never block everyone on an error or missing permission.
6. Number lookup must be region-aware (`PhoneLookup`, `NORMALIZED_NUMBER`, SIM-country hint). No "last 9 digits" heuristics or hard-coded country prefixes.
7. Identify SIMs by `PhoneAccountHandle`, never by list index. Handle duplicate SIM labels and `STATE_SELECT_PHONE_ACCOUNT`.
8. Call log: page with `Calls.LIMIT_PARAM_KEY`, honour `NUMBER_PRESENTATION`, and mark missed calls as seen or Telecom re-reports them after reboot (NovaDial #99).
9. T9 needs a precomputed index with initials/word-start matching and per-script maps regardless of UI locale. Never rescan every contact on each keystroke.
10. Lock screen: show over the keyguard **without forcing an unlock** for incoming calls. Proximity wake lock only on earpiece. Never launch settings from `onPause` during a call (NovaDial #88).
11. Don't use Commons-style default-dialer checks. Use `RoleManager.isRoleHeld(ROLE_DIALER)`.
12. Never log phone numbers (NovaDial does). Our logger scrubs PII by construction.

## 4. Other ecosystems investigated

- **Android Telecom framework / Jetpack `core-telecom`:** `core-telecom` (`CallsManager`) is for **VoIP apps** registering their own calls, not for default dialers. Not needed for cellular calling; relevant only if we add our own VoIP later. Android 17 adds per-app VoIP call-log controls that devices with the dialer role must support. To track: [Android 17 VoIP call-log integration](https://developer.android.com/blog/posts/bring-native-visibility-to-your-vo-ip-app-experience-with-telecom-s-latest-alpha), [Support third-party calling apps (AOSP)](https://source.android.com/docs/core/connect/third-party-call-apps).
- **Contacts Provider:** the platform documentation is the reference. AOSP Contacts (Apache-2.0) is useful for aggregation-exception (merge/split) behaviour.
- **Compose dialers:** OpenDialer and Rivo (closed) are the only notable Compose dialers. Rivo shows the market appetite for a polished Compose dialer.
- **Call-audio access:** confirmed **privileged-only** (`CAPTURE_AUDIO_OUTPUT`). See [Sharing audio input](https://developer.android.com/media/platform/sharing-audio-input). This drives the P3 classification of captions, transcription and translation.
- **On-device AI:** ML Kit GenAI Prompt API (Gemini Nano via AICore) is alpha. It is limited to flagship devices, foreground-only and rate-limited. See [ML Kit GenAI overview](https://developers.google.com/ml-kit/genai) and the [Prompt API alpha announcement](https://android-developers.googleblog.com/2025/10/ml-kit-genai-prompt-api-alpha-release.html).
- **Premium UI libraries:** Haze (blur, API 31+ real blur, scrim fallback below) and Kyant `backdrop` (AGSL lens/refraction "liquid glass", API 33+). Both Apache-2.0.

## 5. Recommended technical foundation

**Selective, attributed reuse rather than a fork.** Create a fresh project with our own modules, import a
small set of Apache-2.0 files with headers preserved, modernise them, and write everything else.

Reasons not to fork OpenDialer wholesale: its legacy dependencies (Firebase, Gson, Picasso, Guava 21,
LiveData, mixed Java), its Material UI that we would replace anyway, its update checker that needs
`INTERNET`, and its `dev.alenajam.*` package and naming. The valuable parts (Telecom service
layer, audio routing, SmartDial, placement) total roughly 2,500 lines, which is very manageable
to import cleanly with full provenance.
