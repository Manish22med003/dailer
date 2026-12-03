# 05 — Technical, AI, Privacy & Security Architecture; Source-Code Reuse Map

## 1. Principles

1. **The calling path is sacred.** The call path runs `Telecom → InCallService → CallStateStore →
   in-call UI / notifications`. It depends on nothing optional: no AI, no network, no Room
   migration, no remote config. A failure anywhere else must not reach it.
2. **Local first, cloud optional, vendor-agnostic.** Every intelligent capability is an interface
   with a deterministic local implementation. Optional engines plug in behind it.
3. **Business logic is separate from presentation.** Feature UIs consume `StateFlow<UiState>` from
   ViewModels; the domain and data layers know nothing about Compose. The UI can be fully
   redesigned without touching telephony.
4. **Explainability.** Any automated decision (spam warning, suggestion, priority) carries a
   machine-readable `Reason` that the UI can show.
5. **Least privilege.** v1 ships **without the `INTERNET` permission**.

## 2. Module map (Gradle, Kotlin DSL, version catalog, convention plugins)

```
:app                         ← composition root: Application, MainActivity, NavHost, DI graph
:build-logic                 ← convention plugins (android-library, compose, hilt, test)

core/
  :core:model                ← pure Kotlin domain models (Contact, CallLogEntry, Sim, Reason…)
  :core:common               ← dispatchers, Result types, time, PII-safe logger
  :core:designsystem         ← tokens, typography, glass surfaces, keypad, avatars, motion, haptics
  :core:phonenumber          ← libphonenumber wrapper: parse/format/as-you-type/region resolution
  :core:smartdial            ← AOSP SmartDial (imported, Apache-2.0) + Kotlin index & ranking
  :core:testing              ← fakes, fixtures, test rules (test-only)

data/
  :data:contacts             ← ContactsContract repositories (read/write, groups, merge, vCard)
  :data:calllog              ← CallLog repository, grouping, paging, missed-call state
  :data:sim                  ← SimRegistry (PhoneAccount ↔ Subscription), roaming/country info
  :data:blocking             ← BlockedNumberContract + user rules storage
  :data:local                ← Room DB (app-private): favourites order, SIM prefs, notes,
                               rules, reminders, follow-ups, memory facts; migrations
  :data:preferences          ← DataStore (appearance, haptics, behaviour)

telecom/
  :telecom:core              ← CallStateStore, call model, CallActionPolicy, AudioRouteSelector
                               (pure Kotlin, heavily unit-tested; adapted from OpenDialer)
  :telecom:service           ← InCallService, notifications, proximity, missed calls,
                               CallPlacer, RoleManager integration, CallScreeningService host

domain/
  :domain:protection         ← spam/fraud rule engine (pure Kotlin), ReputationProvider SPI
  :domain:intelligence       ← IntelligenceEngine SPI, local rule-based NL interpreter,
                               suggestions/priority scoring (pure Kotlin)
  :domain:privacy            ← consent registry, data inventory, export & wipe orchestration,
                               Keystore-backed crypto

feature/                     ← each = Compose screens + ViewModels; depends on domain/data APIs only
  :feature:onboarding  :feature:dialpad   :feature:recents   :feature:calldetail
  :feature:contacts    :feature:contactdetail :feature:contactedit :feature:favourites
  :feature:incall      :feature:settings  :feature:protection :feature:dashboard (P2)
```

Modules for **cross-device**, **cloud AI** and **reputation network** are designed as SPIs (see §5)
but are **not created until they contain real code**. Empty placeholder modules would be fake
features.

**Dependency rule (enforced by a Gradle check):** `feature → domain/data API → core`;
`telecom:core` depends only on `core:model`/`core:common`; nothing depends on `feature:*`
except `:app`; `:telecom:service` never depends on `:domain:intelligence`.

### Runtime data flow

```
ContactsProvider ─┐                    ┌─> SmartDial index (memory) ─┐
CallLog provider ─┼─ ContentObservers ─┼─> Repositories (Flow) ──────┼─> ViewModels ─> Compose UI
Room / DataStore ─┘                    └─> Domain engines ───────────┘
Telecom ─> InCallService ─> CallStateStore (StateFlow) ─> InCallViewModel / CallNotificationManager
Telecom ─> CallScreeningService ─> ProtectionEngine (sync, <50 ms, fail-open)
```

## 3. Technology stack

| Concern | Choice | Notes |
|---|---|---|
| Language | Kotlin 2.2+, Java 17 bytecode | |
| Build | AGP 9.x, Gradle Kotlin DSL, version catalog, convention plugins | |
| SDK | **minSdk 29** (proposed), target/compile **36** (move to 37 once its stable platform is installed) | See decision D2 in README |
| UI | Jetpack Compose (BOM), Material 3 *as a foundation only*, Navigation Compose (type-safe routes) | |
| Glass | Haze (API 31+ blur; scrim fallback), `backdrop` lens on 33+ after spike | |
| DI | Hilt | |
| Async | Coroutines + Flow | |
| Storage | Room (KSP), DataStore | Room schemas exported and committed |
| Images | Coil 3 with contact-photo fetcher (`openContactPhotoInputStream`) | |
| Numbers | libphonenumber (+ offline geocoder) | |
| Tests | JUnit4, Robolectric, Compose UI test, Turbine, Truth, Roborazzi (screenshots), Macrobenchmark + Baseline Profiles | |

## 4. Telecom architecture (the reliability core)

- **`CallStateStore`** (singleton, main-thread confined) holds the authoritative map of `CallId →
  CallSnapshot` (immutable). It is built from `Call.Callback` events. The UI and notifications are
  pure functions of this state.
- **`TelecomGateway`** interface wraps `TelecomManager`/`InCallService` commands (answer,
  reject, hold, DTMF, route, mute, placeCall). There is a fake implementation for tests.
- **Defensive service:** every callback body is wrapped. Exceptions are logged (PII-scrubbed)
  and the state is re-derived from `Call` objects. The foreground notification is started
  synchronously in `onCallAdded` before any other work.
- **Notification pipeline:** state → `NotificationModel` → coalesced (≥300 ms, final state always
  delivered) → `CallStyle` notification. PendingIntents carry `callId` and use `FLAG_UPDATE_CURRENT`
  and `FLAG_IMMUTABLE`. The full-screen intent fires once per ringing call.
- **Activity:** single-instance `InCallActivity`, `showWhenLocked`/`turnScreenOn`, no keyguard
  dismissal for incoming calls. It is recreated from `CallStateStore` after process or
  configuration changes.
- **Audio:** `AudioRouteController` uses the `CallEndpoint` APIs on 34+ and `CallAudioState` on
  29–33. It never touches `AudioManager.mode`.

## 5. Extensibility: SPI (plugin) boundaries

Internal plugin points are **Kotlin interfaces bound with Hilt multibindings**. They are
compile-time, in-process and not exported, so there is no IPC surface and no sensitive
internal API is exposed to third-party code. Raw `Call` objects never cross these boundaries.

| SPI | Default (shipped) | Future implementations |
|---|---|---|
| `IntelligenceEngine` (`interpret(query): StructuredQuery`, `summarise(notes)`) | `RuleBasedEngine` | `GeminiNanoEngine` (on-device, opt-in), `PrivateCloudEngine` (opt-in, vendor-agnostic HTTP) |
| `ReputationProvider` (`lookup(numberHashPrefix): Reputation?`) | `LocalReputation` (user reports and rules) | `CommunityReputation` (P3-06, k-anonymous) |
| `CallerIdentitySource` | Contacts + private contacts | Verified business registry (P3-07) |
| `AudioRoutingPolicy` | Manual only | Smart routing (P2-14) |
| `BackupTarget` | SAF file | E2E-encrypted sync (P3-09) |
| `DiagnosticsSink` | Local log + user share | Opt-in aggregate uploader (needs `INTERNET`, so a separate build flavour) |

Each optional SPI implementation is gated by a **capability check** (device support) and a **consent
check** (privacy registry) before it is ever invoked. Failure or timeout falls back to the default.

## 6. AI architecture: local first, cloud optional

```
User query ─> IntelligenceRouter
               ├─ 1. RuleBasedEngine (always; deterministic; offline)
               ├─ 2. On-device LLM (if available ∧ consented ∧ foreground) — rewrite only
               └─ 3. Cloud engine (if subscribed ∧ consented per category ∧ online) — rewrite only
            ─> StructuredQuery ─> LocalQueryExecutor (Contacts / CallLog / Notes) ─> Results + Reasons
```

- **LLMs only translate language into a structured query.** Execution is always deterministic and
  local, so results can only reference real records. This makes fabrication architecturally
  impossible. If there is no match, the app says so. If there are several matches, it asks.
- The cloud payload is limited to the query text, plus redacted context only with explicit
  consent. Contact books and call logs are never uploaded.
- Model and vendor replacement is a new SPI implementation, with no app-wide changes.
- Every AI-derived item is labelled in the UI ("Suggested", with reason).

## 7. Privacy architecture

| Data | Source of truth | Copied by us? | Storage | Leaves device? |
|---|---|---|---|---|
| Contacts | ContactsProvider | Memory index only | — | Never (except user-initiated vCard export) |
| Call log | CallLog provider | No | — | Never |
| Private contacts and notes | Our Room DB | — | Encrypted fields (AES-GCM, Keystore key) | Only in a user-created encrypted backup |
| SIM preferences, rules, reminders | Room | — | Room (app-private) | Backup only |
| Memory facts (P2) | Derived | — | Encrypted | Never; viewable, exportable, deletable |
| Settings | DataStore | — | App-private | Backup only |
| Diagnostics | Local | — | Scrubbed log, 7-day rotation | Only when the user shares it |

- A **data inventory screen** ("What this app stores") lists each category with counts and
  per-category delete, plus "Export everything" and "Erase everything".
- A **consent registry** keeps a per-capability record (`ai.onDevice`, `ai.cloud`, `memory`,
  `diagnostics.share`, `mic.voiceSearch`) with a timestamp. Revoking a consent deletes the
  derived data.
- `android:allowBackup` uses explicit `dataExtractionRules`. Encrypted tables and keys are excluded
  from cloud backup. Device-to-device transfer is allowed only for non-sensitive settings.

## 8. Security architecture and threat model (STRIDE summary)

| Threat | Vector | Mitigation |
|---|---|---|
| **Spoofed** intents placing calls | Exported activity receiving `ACTION_CALL` from any app | Treat external `CALL` as `DIAL` (prefill + user confirmation) unless the platform already authorised it. Our internal call actions are not exported. |
| Malicious deep links / `tel:` injection | `tel:` URIs with USSD/MMI payloads (`*#…#`), RTL overrides, very long strings | Sanitise and normalise input. Show MMI codes explicitly before execution. Length limits. Strip bidi control characters in display. |
| **Tampering** with notification actions | Other apps sending broadcasts to our receivers | Receivers not exported. `FLAG_IMMUTABLE` PendingIntents. Call-id validation. |
| **Repudiation / info disclosure** via logs | Numbers in logcat or crash logs | PII-safe logger (numbers hashed or masked by type). Release builds strip verbose logs (R8 `-assumenosideeffects`). |
| Data extraction from a stolen or rooted device | File access to Room DB | Field encryption with Keystore keys (StrongBox when available). Sensitive features can require biometric unlock (private contacts). |
| Backup leakage | Auto Backup to cloud | `dataExtractionRules` exclusions. User backups are encrypted with a password-derived key. |
| **DoS** of the call path | Crash loops in optional modules | Isolation: the call path doesn't depend on them. Screening is fail-open. Strict timeouts. |
| **Elevation**: exported components | ContentProviders and services | Only Telecom-required components are exported, each protected by a system permission (`BIND_INCALL_SERVICE`, `BIND_SCREENING_SERVICE`). |
| Supply chain | Malicious or compromised dependency | Minimal dependency set. Gradle dependency verification (`verification-metadata.xml`) with checksums. Licence and CVE audit in CI. Renovate-style controlled updates. |
| Overlay / tapjacking during calls | Overlay apps over the answer UI | `setHideOverlayWindows(true)` on the in-call window (API 31+, `HIDE_OVERLAY_WINDOWS`). `filterTouchesWhenObscured` on critical buttons. |

A security review is run before each release, covering the threat model, `apkanalyzer` manifest
audit, exported components, network access (none) and dependency CVEs.

## 9. Source-code reuse map

Origin: **oxcened/opendialer @ `6b0fc397fcb8bbf8d6c0ccb72d55920a338317fd`** (Apache-2.0), unless
noted otherwise. All imports keep their original headers and add a modification notice. Every
file is recorded in `THIRD_PARTY.md`.

| Target module | Source file(s) | Original author | Action | Required changes | Tests carried over |
|---|---|---|---|---|---|
| `:core:smartdial` | `core/aosp/{SmartDialNameMatcher, SmartDialPrefix, SmartDialMatchPosition, SmartDialMap, LatinSmartDialMap, CompositeSmartDialMap, DialpadCharMappings, QueryFilteringUtil, LocaleUtils}.java` | **AOSP** (Apache-2.0) | Import as Java, then convert to Kotlin incrementally | Package rename, remove unused Android deps, add a non-Latin map audit | New golden tests (OpenDialer has none here) |
| `:core:smartdial` | `core/aosp/{QueryBoldingUtil, PhoneNumberHelper, UriUtils}.java` | AOSP | Evaluate; import only what is used | — | New |
| `:telecom:core` | `feature/inCall/service/{AudioRouteSelector, CallActionPolicy, CallDisplaySelector, CallDisplayState, CallAudioUiState, MissedCallTracker}.kt` | OpenDialer | Import, adapt to our `CallSnapshot` model | Remove Android types from pure logic where possible | `AudioRouteSelectorTest`, `CallActionPolicyTest`, `CallDisplaySelectorTest`, `MissedCallTrackerTest` |
| `:telecom:service` | `InCallServiceImpl.kt`, `TelecomAdapter.kt`, `CallsHandler.kt`, `OngoingCall.kt`, `OngoingCallHelper.kt`, `CallHardwareManager.kt`, `ProximitySensor.kt` | OpenDialer | Import and refactor into `CallStateStore` + `TelecomGateway` | Defensive wrappers, call ids, Flow-only, remove activity-start side effects from store | `TelecomAdapterTest` |
| `:telecom:service` | `CallNotificationManager.kt` | OpenDialer | Import and harden | Coalescing, FSI-once, call-keyed immutable PendingIntents (independently implemented from documented lessons) | New |
| `:telecom:service` | `data/calls/CallPlacementRepositoryImpl.kt`, `core/common/telecom/CallPlacementRepository.kt` | OpenDialer | Import and extend | SIM preference chain, `getSubscriptionId(handle)`, emergency short-circuit | New |
| `:telecom:service` | `core/common/DefaultPhoneManagerImpl.kt` | OpenDialer | Import, simplify for minSdk 29 | Drop the pre-Q branch | `DefaultPhoneManagerImplTest` |
| `:feature:dialpad` | `feature/contactsSearch/DialpadTextEditing.kt`, `core/common/ui/DialpadTonePlayer.kt` | OpenDialer | Import | Silent-mode tone suppression | `DialpadTextEditingTest` |
| `:data:blocking` | `data/calls/BlockedNumbersData.kt` | OpenDialer | Import | `canCurrentUserBlockNumbers` check | New |
| `:data:calllog` | Grouping rules from AOSP `CallLogGroupBuilder.java` (platform/packages/apps/Dialer @ `544da8b`) | AOSP | **Reimplement** in Kotlin from the AOSP algorithm (attributed) | — | New golden tests |

**Not reused:** all OpenDialer UI (Compose screens, theme, icons), `UpdateChecker`, Firebase,
the `App.java`/`MainActivity` shell, contacts and call-log repositories (rewritten for
ContentObserver Flow and paging), and all GPL code.

Estimated imported code: about 3,000 lines of AOSP SmartDial and about 1,500 lines of OpenDialer
Telecom logic. Everything else (UI, design system, data layers, protection, intelligence, privacy)
is original.
