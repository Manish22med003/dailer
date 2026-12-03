# 06 — Engineering Standards: Compatibility, Testing, Data, Release

## 1. Android API compatibility matrix

Support policy: **minSdk 29 (Android 10)** through the latest stable release. Each new Android
version is validated in the beta period. minSdk is reviewed yearly and raised when the share of
active devices on the oldest version drops below about 3 %.

| Capability | 29 (10) | 30 (11) | 31 (12) | 33 (13) | 34 (14) | 35 (15) | 36 (16) | 37 (17) | Fallback / note |
|---|---|---|---|---|---|---|---|---|---|
| `RoleManager.ROLE_DIALER` | ✔ | ✔ | ✔ | ✔ | ✔ | ✔ | ✔ | ✔ | — |
| `InCallService` + `CallAudioState` routing | ✔ | ✔ | ✔ | ✔ | deprecated | deprecated | deprecated | deprecated | Used on 29–33 |
| `CallEndpoint` routing, `onMuteStateChanged` | — | — | — | — | ✔ | ✔ | ✔ | ✔ | 34+ |
| `TelephonyManager.getSubscriptionId(PhoneAccountHandle)` | — | ✔ | ✔ | ✔ | ✔ | ✔ | ✔ | ✔ | 29: match by handle id ↔ ICCID/subId |
| STIR/SHAKEN `getCallerNumberVerificationStatus` | — | ✔ | ✔ | ✔ | ✔ | ✔ | ✔ | ✔ | Hidden on 29 |
| `CallScreeningService` (default dialer) | ✔ | ✔ | ✔ | ✔ | ✔ | ✔ | ✔ | ✔ | — |
| `Notification.CallStyle` | — | — | ✔ | ✔ | ✔ | ✔ | ✔ | ✔ | 29–30: custom heads-up with actions |
| Full-screen intent (revocable, `canUseFullScreenIntent`) | ✔ | ✔ | ✔ | ✔ | revocable | revocable | revocable | revocable | Guide user to settings |
| FGS type `phoneCall` + `FOREGROUND_SERVICE_PHONE_CALL` | type ✔ | ✔ | ✔ | ✔ | permission required | ✔ | ✔ | ✔ | — |
| `POST_NOTIFICATIONS` runtime permission | — | — | — | ✔ | ✔ | ✔ | ✔ | ✔ | Implicit below 33 |
| `RenderEffect` blur (Haze) | — | — | ✔ | ✔ | ✔ | ✔ | ✔ | ✔ | Translucent scrim |
| AGSL `RuntimeShader` (lens glass) | — | — | — | ✔ | ✔ | ✔ | ✔ | ✔ | Blur only |
| `setHideOverlayWindows` | — | — | ✔ | ✔ | ✔ | ✔ | ✔ | ✔ | `filterTouchesWhenObscured` |
| On-device `SpeechRecognizer` | — | — | ✔ | ✔ | ✔ | ✔ | ✔ | ✔ | System recogniser with disclosure |
| `ApplicationExitInfo` (ANR/crash causes) | — | ✔ | ✔ | ✔ | ✔ | ✔ | ✔ | ✔ | UncaughtExceptionHandler only |
| Per-app language (`LocaleManager`) | — | — | — | ✔ | ✔ | ✔ | ✔ | ✔ | AppCompat delegate |
| Predictive back | — | — | — | opt-in | ✔ | ✔ | default | default | — |
| Edge-to-edge enforced | — | — | — | — | — | ✔ | ✔ | ✔ | We are edge-to-edge on all versions |
| VoIP call-log integration controls (dialer role) | — | — | — | — | — | — | — | ✔ | Track; no action unless the API requires it |

## 2. Device testing matrix

The real-device validation that release readiness depends on. Every row runs the
**call-reliability checklist** (§4.3).

| Tier | OEM / skin | Representative devices | Why |
|---|---|---|---|
| 1 | Google Pixel (stock) | Pixel 7a (A16), Pixel 9/10 (A17) | Reference platform, CallEndpoint, STIR/SHAKEN |
| 1 | Samsung One UI | Galaxy A55 (mid), S24/S25 (flagship) | Largest share; aggressive process management; custom call types |
| 1 | Xiaomi HyperOS | Redmi Note 13/14, Xiaomi 14/15 | Autostart and background restrictions; dual-SIM-heavy markets |
| 1 | OnePlus / OPPO ColorOS/OxygenOS | OnePlus 12/13, Nord | Direct competitor dialer; dual SIM |
| 2 | Motorola (near-stock) | Moto G series | Budget segment; low RAM |
| 2 | vivo OriginOS / Funtouch | V-series | India/SEA share |
| 2 | Nothing OS | Phone (2)/(3) | Design-conscious audience |
| 2 | Realme UI, Honor MagicOS, Sony | One each | Coverage |
| 3 | Tablets / foldables | Galaxy Z Fold, Pixel Tablet | Adaptive layouts, telephony-less tablets (graceful "calling not supported") |

Per-device configurations: dual physical SIM, physical + eSIM, single SIM, no SIM (graceful),
VoLTE on/off, Wi-Fi calling, Bluetooth headset, car (Android Auto), Wear OS watch.

**Environment note:** the cloud build environment used for development has no KVM, so it cannot
run an emulator. Automated tests there are JVM-based (unit + Robolectric + screenshot).
Instrumented and real-call tests must run on a device lab (a local Android Studio device, Firebase
Test Lab, or physical devices). **Real calling can only be validated on physical devices with SIM
cards.**

## 3. Test strategy

| Layer | Tooling | Scope | Gate |
|---|---|---|---|
| Unit (pure Kotlin) | JUnit4, Truth, Turbine, coroutines-test | Telecom state store, action policy, route selector, SIM resolution chain, T9 matcher and index, grouping, protection rules, NL interpreter, backup serialisation | Every PR; ≥ 85 % line coverage on `telecom:core`, `domain:*`, `core:smartdial` |
| Robolectric / JVM UI | Robolectric, Compose UI test | Screens in every permission state, navigation graph, intents, notifications content, ContentProvider fakes | Every PR |
| Screenshot | Roborazzi | Every screen × light/dark × font scale 1.0/2.0 × compact/expanded × pseudo-locales | Every PR (diff review) |
| Accessibility | ATF checks inside Robolectric/Compose tests; manual TalkBack script | All screens | Every PR (automated); release (manual) |
| Instrumented | AndroidX Test, UI Automator | Role request flow, real ContactsProvider and CallLog writes, notification interaction | Nightly on device lab |
| Performance | Macrobenchmark, Baseline Profiles, JankStats | Cold start (< 400 ms p50 mid-range), keypad latency, recents and contacts scroll jank, T9 latency | Weekly + release |
| Process death / lifecycle | `ActivityScenario.recreate`, "Don't keep activities", `adb shell am kill` | In-call screen restores from `CallStateStore`; ViewModels use `SavedStateHandle` | Release |
| Telecom integration | Fake `TelecomGateway` (JVM). On device: test `ConnectionService` app that injects fake incoming calls through `TelecomManager.addNewIncomingCall` (a self-managed test harness, debug only) | Incoming, outgoing, multi-call, hold, conference transitions without SIMs | Nightly |
| Manual hardware | Call-reliability checklist | Real network calls on the device matrix | Every release candidate |
| Security | Lint security checks, manifest audit, dependency CVE scan, threat-model review | — | Release |

Regression policy: every fixed bug gets a test at the lowest layer that reproduces it.

### 4.3 Call-reliability checklist (release-blocking, per device)

Adapted from OpenDialer's `docs/CallReliabilityChecklist.md` (Apache-2.0), extended:
role set/removed/re-set; each permission denied and revoked while backgrounded; incoming call
unlocked/locked/backgrounded/after force-stop/after reboot; answer/decline/timeout → exactly one
missed notification; decline with SMS; outgoing from dialpad/contact/favourite/recents/notification/
external `tel:` link; SIM picker, per-contact SIM, removed SIM; earpiece/speaker/wired/BT (2 devices)/
car; mute; hold/resume; call waiting (hold and answer / end and answer); swap, merge, split; DTMF
to an IVR; voicemail on both SIMs; rotate/recreate during call; process kill during call → UI
restores; notification removed after last call; emergency-number path is not intercepted (verified
with the carrier test number only).

## 5. Database migrations and backup

- Room schemas exported to `data/local/schemas/` and committed. **Every schema change ships an
  explicit `Migration`.** `fallbackToDestructiveMigration` is forbidden in release.
- `MigrationTestHelper` tests every migration path from every released version (fixtures kept
  forever).
- The backup format is versioned JSON (`formatVersion`, `appVersion`, `createdAt`), with forward
  migration functions and golden backup files per released version in tests.
- **Offline operation:** 100 % of P0/P1 features work offline. In v1 the app has no network
  permission at all.

## 6. Crash reporting with opt-in privacy controls

v1 is local only: an `UncaughtExceptionHandler` plus `ApplicationExitInfo` produce a ring-buffer log with
PII scrubbing (digit runs ≥ 5 → `#`, contact names never logged by construction). Settings →
Diagnostics lets the user review the report and share it via the share sheet. If a networked
crash reporter is added later, it ships in a separate build flavour, is off by default with explicit
opt-in, and sends stack traces only (no breadcrumbs with user data).

## 7. Dependency and licence auditing

- A Gradle licence report plugin generates the in-app licences screen and fails CI on
  GPL/AGPL/LGPL/unknown licences in the release runtime classpath.
- `THIRD_PARTY.md` records copied source files (origin, commit, licence, modifications).
- Gradle dependency verification (checksums). Monthly dependency update review. CVE scan
  (OSV) in CI.

## 8. Release, rollout and rollback strategy

- **Versioning:** `versionCode` monotonically increasing; semantic `versionName`.
- **Channels:** internal (team) → closed beta (Play testing track, 1–2 weeks, including a
  device-matrix sign-off) → production **staged rollout** 1 % → 5 % → 20 % → 50 % → 100 %, with
  ≥ 48 h at each step.
- **Halt criteria:** crash-free sessions < 99.5 %, any InCallService crash cluster, any
  call-placement failure report, ANR rate > 0.3 %.
- **Rollback:** Play cannot downgrade installed apps, so "rollback" means **halt the rollout** and
  ship a hotfix built from the previous release tag with a higher `versionCode`. Release branches
  are kept for this. Risky features ship behind **local feature flags** (compile-time default +
  DataStore override) so they can be disabled in a hotfix without code removal.
- Database changes are additive-first (expand → migrate → contract over two releases) so a hotfix
  built from the previous code still opens the newer database.
- **Signing:** Play App Signing with an upload key held by the company (never committed). CI signs
  release builds only when key secrets are provided.

## 9. Coding standards

Kotlin official style plus ktlint/detekt; no `!!` in production code; all user-visible strings in
resources; icons centralised; no hard-coded dimensions outside design tokens; Compose stability
(immutable UI state, `@Immutable`/`@Stable`); main-thread–safe repositories (`Dispatchers.IO`
injected); no logging of PII.
