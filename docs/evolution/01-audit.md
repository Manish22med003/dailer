# 01 — Audit: UI (A), features (B), performance & accessibility (J)

Audit phase, 2026-12-04, against branch state `9ef0a56` (Release 1.0.0 (3)). **No source code was
changed.** Method: every primary screen's code read; the six Play screenshots in
`release/1.0.0-2/screenshots/` inspected; telecom, data, protection and AI layers read; colour
contrast computed from the actual tokens. Every claim cites code. Claims marked *(inferred)* need a
device to confirm. Nothing here has been profiled on hardware: this cloud environment has no
emulator (see `docs/TESTING.md`), so §J lists what to **measure**, with the code-level risks found.

Severity: **S1** breaks a call or exposes private data · **S2** visible defect or data-loss risk ·
**S3** polish/consistency.

---

## Summary: the ten findings that matter most

| # | Sev | Finding | Where |
|---|---|---|---|
| 1 | S1 | **Calls waiting for a SIM choice are never resolved.** Telecom puts a call in `SELECT_PHONE_ACCOUNT` when another app (Contacts, browser, assistant) sends `ACTION_CALL` on a dual-SIM phone set to "ask every time". Nothing calls `Call.phoneAccountSelected()` (no occurrence in the repo), so the call sits at "Calling…" until hung up | `telecom/service/.../TelecomMapping.kt`, `telecom/core/.../CallDisplaySelector.kt` |
| 2 | S1 | **Private notes appear on the lock screen.** The ringing screen's brief card shows the latest note text; `InCallActivity` is `showWhenLocked` and there is no keyguard check. The "private lock screen" setting covers only the notification | `feature/incall/.../InCallScreen.kt` (BriefCard), `InCallActivity.kt` |
| 3 | S1 | **Encrypted notes also exist in plaintext.** `GoogleAutoBackup` writes `files/google_backup/snapshot.json` with decrypted notes (`includeNotes = true`) on every process start; Drive backup uploads the same plaintext JSON; file export is plaintext | `feature/settings/.../backup/GoogleAutoBackup.kt:58-74`, `BackupManager.kt:44-58`, `SettingsViewModels.kt` |
| 4 | S1 | **Exported `MissedCallReceiver` has no permission**, and its notification's "Call back" places a call directly; any app can post a convincing missed-call notification for a premium number *(inferred exploit path)* | `telecom/service/src/main/AndroidManifest.xml:49`, `CallActionReceiver.kt:35-41` |
| 5 | S2 | Failed calls say "Call ended" for most causes; no "try the other SIM" | `InCallScreen.kt` end state, `TelecomMapping.kt:48-65` |
| 6 | S2 | ~20 destructive actions run with no confirmation and no undo (delete call history entries, block, report, remove favourite, delete note, remove rules, restore backup, remove AI model…) and there is **no undo mechanism anywhere** (no Snackbar in the codebase) | see 02 §2–§8 |
| 7 | S2 | Default accent fails WCAG AA as text (3.30:1) and produces **black switch thumbs** | `core/designsystem/.../theme/Color.kt:41-55`, see 03 §1 |
| 8 | S2 | **English only** (`locales_config.xml` lists `en`), with hard-coded English strings in components; the product targets India (TRAI series, Jio) | `app/src/main/res/xml/locales_config.xml` |
| 9 | S2 | "Clear call history" leaves the private `call_archive` (up to 20 k rows, plaintext) intact; no retention limit is ever applied | `RecentsViewModel.kt` `clearAll`, `CallArchiveRepository.kt`, `Daos.kt` `deleteBefore` (unused) |
| 10 | S2 | No baseline profile, no macrobenchmarks, no adaptive layouts (landscape/tablet/foldable) | build files; no `WindowSizeClass` usage |

---

## A. Existing application UI audit

### A.1 Navigation and structure (keep)
- Four destinations in a floating glass pill: Favourites · Recents · Contacts · Keypad
  (`app/.../MainActivity.kt` `Home`). Detail screens via Navigation Compose. Settings has its own
  in-module back stack. **This works and stays.**
- Cold start always opens **Keypad** (`rememberSaveable { Tab.KEYPAD }`). Fine as default.
- Tab content is swapped with `when (tab)`, so **switching tabs discards scroll position and
  state** of the previous tab, and there is no transition. Fix with `SaveableStateHolder` per tab
  (no visual change).
- The ongoing-call pill sits over the status-bar area on every screen (good idea, see A.3).

### A.2 Visual language
What is strong: calm grey background with white grouped cards; Inter with tabular figures;
large titles; restrained glass on the nav pill, T9 card and in-call tray; deterministic avatar
gradients; dark theme tuned separately on OLED black.

What weakens it (details and fixes in `03-design-system.md`):
- **Accent overuse.** Green appears on header icons, back arrows, edit pencil, links, phone numbers,
  emails, switches, nav selection and the call button (screenshots 02, 03, 05, 06). The call button
  no longer stands out as *the* action.
- **Mixed icon styles**: filled header icons, outlined info buttons, rounded elsewhere.
- **Type is one step small** for a phone app at arm's length (body 15, footnote 12).
- **Radius/spacing drift**: ten different corner radii; hard-coded colours in the pill, Wrapped card,
  settings icon tiles, calling-card editor, onboarding tile.
- **Translucent collapsed bar** on the contact page lets the action row's labels show through
  (screenshot 03; owner dropped that screenshot).

### A.3 Motion and haptics
- Springs everywhere with reduced-motion fallbacks; key press-on-down with haptic tick; haptic
  ticks on tab and segment changes: **excellent, keep.**
- The ongoing-call pill runs **two infinite animations** (a breathing animated shadow and a
  five-bar "voice wave") whenever a call is live and the app is open (`MainActivity.kt`
  `OngoingCallPill`, `VoiceWave`). The wave does not reflect audio (the app cannot read call audio),
  so it is decorative and implies something untrue; the animated shadow forces a redraw every frame
  for the whole call. Replace with a still dot and the timer.
- No list item animations (insert/remove), no shared transition into the in-call screen.

### A.4 Per-screen snapshot (full recommendations in `02-screen-recommendations.md`)

| Screen | Verdict | Biggest issue |
|---|---|---|
| Keypad | Excellent core | Empty top area unused; landscape clips *(inferred)* |
| Recents | Very good | Destructive actions without undo; header icons; strip duplicates rows |
| Favourites | Good | Remove without undo; ←/→ arrows for reorder in a grid |
| Contacts | Good | 2 taps to call; tiny A–Z targets |
| Incoming call | Functional | Notes on lock screen (S1); no pocket protection; plain entrance |
| Active call | Good | Disabled controls shown; no in-call note; no PiP |
| Contact profile | Rich | Call action lost on collapse; up to 6 crowded capsules; dials `firstOrNull()` not primary |
| Settings | Complete | Black switch thumbs, truncated titles, ~12 unguarded destructive actions |
| Statistics / Wrapped | Delightful | Two identical back arrows; fixed-height fields |

---

## B. Current feature implementation audit

Status legend: ✅ implemented and unit-tested · ◐ implemented with gaps · ○ absent.
"Device-verified" is **not** claimed for anything: `docs/TESTING.md` lists the device checklist as
outstanding, and 1.0.0 (3) was tested by the owner on one OnePlus (Android 14) only.

### B.1 Calling and in-call

| Feature | Status | Evidence / gap |
|---|---|---|
| Default-dialer role, onboarding, degraded states | ✅ | `Onboarding.kt`; call-log asked only with the role (Play policy) |
| Keypad, T9 (multi-script), formatting, paste, vanity, MMI, speed dial | ✅ | `core/smartdial`, `KeypadViewModel.kt`, `DialInputTest` |
| SIM chain contact → number → group → last → default → ask | ✅ | `telecom/core/SimResolver.kt` (pure, tested) |
| SIM choice requested **by Telecom** (`SELECT_PHONE_ACCOUNT`) | ○ **S1** | No `phoneAccountSelected()` call; see summary #1 |
| Emergency bypass | ✅ | `CallPlacer.kt` |
| InCallService with guarded callbacks, CallStyle, FSI, foreground | ✅ | `GitInCallService.kt` (`guard`), `CallNotifications.kt` |
| Notification update throttling | ✅ | 300 ms `collectLatest` per key |
| FSI fires once per ringing call | ◐ | Direct UI launch once; but every notification rebuild re-sets the FSI and incoming updates are not `onlyAlertOnce` *(inferred: re-alert on name/photo/verdict arrival)* |
| Mute, hold, DTMF, swap, merge, conference split/hang-up | ◐ | `MANAGE_CONFERENCE`/`DISCONNECT_FROM_CONFERENCE` mapped but not checked before showing controls |
| Audio routes with Bluetooth device names | ✅ | `AudioController.kt` (CallEndpoint 34+, legacy below); wired shows a generic label |
| HD and Wi-Fi badges | ✅ | `TelecomMapping.kt:79-80` |
| Disconnect reasons shown | ◐ **S2** | Only BUSY/ERROR/RESTRICTED get text; `getReason()`/`getLabel()` unused |
| Retry on other SIM | ○ | — |
| Proximity screen-off | ✅ | earpiece + active states only |
| Pocket/accidental-touch protection while ringing | ○ | — |
| Silenced (screened) calls stay quiet visually | ◐ | Ringer silenced, but the FSI/turnScreenOn UI still appears |
| Ongoing-call pill (app-wide) | ✅ | Decorative animations (A.3) |
| Picture-in-picture mini call | ○ | — |
| Announce caller (TTS) | ✅ | `CallerAnnouncer.kt` |
| Android Auto | ◐ | Nothing car-specific needed for cellular; not device-tested |
| Wear OS companion | ✅ | `wear/`, `WearBridge.kt` |

### B.2 History, contacts, relationships

| Feature | Status | Evidence / gap |
|---|---|---|
| Grouped recents, filters, call-back strip, search | ✅ | `RecentsViewModel.kt`, `CallLogGrouperTest` |
| Call details, block, report, SIM per number | ✅ | Delete without confirmation |
| Contacts list, A–Z, profile, editor, linking, vCard | ✅ | `ContactsRepository.kt`, `DuplicateFinderTest` |
| Favourites with reorder + widget | ✅ | — |
| Private encrypted notes | ◐ **S1** | AES-GCM/Keystore per field ✅; plaintext copies in backups (summary #3); lost key silently drops notes |
| Follow-ups, reminders, scheduled calls, birthdays, temporary contacts | ✅ | `FollowUpsTest`, `ReminderScheduler.kt`, `DailyCheck.kt` |
| Keep in touch, best time to call | ✅ | `Relationships.kt` |
| Relationship tags (family/friends/work) | ○ | System groups only |
| Timeline per contact | ◐ | Separate sections, not a timeline |
| History lock (biometric) | ◐ | UI gate only, `BIOMETRIC_WEAK`, in-memory state |

### B.3 Protection

| Feature | Status | Evidence / gap |
|---|---|---|
| Rules (exact/prefix/country/hidden/unknown) with schedules | ✅ | `ProtectionEngineTest` |
| Fail-open screening within budget | ◐ | Fails open ✅; `withTimeoutOrNull` cannot interrupt blocking IO inside it; history scan of 500 rows + report parsing at ring time |
| STIR/SHAKEN, repeated short calls, first-time callers, quiet hours, repeat-caller breakthrough | ✅ | — |
| Spam scorer (premium, VoIP, look-alike, international…) | ✅ | Never blocks (correct) |
| Explainable verdicts | ◐ | Only the first reason shown; scorer features discarded; verdicts kept 3 min in memory only, so "why was this blocked?" cannot be answered later |
| Learning from the user's decisions | ○ | Reports become blocks; "not spam", allow and silence decisions are not learned |
| System block list | ✅ | `systemBlocked` branch in the engine is dead code (never set) |
| Block-list import | ✅ | Up to 5 000 single-row transactions; should batch |

### B.4 Intelligence and AI

| Feature | Status | Evidence / gap |
|---|---|---|
| Calls Wrapped, statistics, private archive | ✅ | Archive has no retention and survives "clear history" |
| Natural-language call questions (rules) | ✅ | `HistoryQueryTest` |
| Gemini Nano engine + bundled Qwen3 0.6B (343 MB, SHA-256 pinned, resumable) | ✅ | `ModelDownloader.kt` |
| User-imported model file | ◐ | Not checksum-verified before native load |
| AI badges | ◐ | Icon without text/content description in the in-call reply sheet |
| AI decline replies while ringing | ◐ **S2** | Blocking 15 s generation on a `@Synchronized` engine at ring time; first use loads 343 MB *(inferred CPU/memory spike while ringing)* |
| Minutes from user recordings | ✅ | Android 13+ only |

### B.5 Data, backup, account

| Feature | Status | Evidence / gap |
|---|---|---|
| Android backup (E2E, `disableIfNoEncryptionCapabilities`) | ✅ | Snapshot rewritten on every process start (cost, plaintext) |
| File backup/restore | ◐ | Plaintext; restore not idempotent (notes/reminders duplicate); no preview |
| Drive backup (`drive.file`) | ◐ | Plaintext JSON + contacts .vcf |
| Database encryption | ◐ | Notes column only; call archive, reminders, reports, rules in plaintext |
| Delete my data / account | ✅ | Keeps the shared GIANT ROCK login (owner decision) |
| Forced update, Pro free year | ✅ | — |

---

## J. Performance and accessibility audit

### J.1 Performance risks found in code (measure before and after on the device matrix)

| # | Risk | Evidence | Fix direction |
|---|---|---|---|
| P1 | No baseline profile / profileinstaller | build files | Add `:baselineprofile` module with journeys: cold start → keypad → type 3 digits; Recents scroll; open contact |
| P2 | Full backup snapshot (DB read + decrypt + JSON write) on **every process start**, including starts caused by Telecom binding the InCallService or screening service, and on every `onStop` | `GitDailerApp.kt:27`, `MainActivity.onStop`, `GoogleAutoBackup.kt` | Debounced WorkManager job only when data changed (dirty flag), never on call-triggered starts |
| P3 | Main thread during incoming call: `isEmergencyNumber` binder call; caller photo decoded with `ImageDecoder` in the notification render loop | `CallStore.kt`, `CallNotifications.kt:165-177`, `GitInCallService.kt` | Move to `Dispatchers.Default`; post the notification without the photo first |
| P4 | Ring-time brief scans up to 3 000 call-log rows with libphonenumber comparisons | `InCallViewModel.kt` `brief()` | Query by normalised number (`Calls.CACHED_NORMALIZED_NUMBER`) or reuse the archive index |
| P5 | Ring-time AI reply generation (blocking, synchronized) | `InCallViewModel.kt:92`, `LocalModelEngine.kt` | Generate only when the user opens "Reply"; never preload the local model while ringing |
| P6 | Ongoing-call pill: infinite shadow + wave animations for the whole call | `MainActivity.kt` | Static indicator |
| P7 | Recents search recomputes grouping, formatting, geocoding for every row per keystroke | `RecentsViewModel.kt` | Precompute rows; filter; debounce |
| P8 | Contacts `ContentObserver` not debounced; each sync burst reruns two full address-book queries | `core/common/.../ContentObserverFlow.kt`, `ContactsRepository.kt` | `debounce(300)` after the first emission |
| P9 | T9 index rebuilt each time the keypad resubscribes after 10 s | `KeypadViewModel.kt` (`WhileSubscribed(10_000)`) | Hold the index in a singleton keyed by contacts version |
| P10 | `-keep class com.google.i18n.phonenumbers.** { *; }` prevents shrinking libphonenumber | `app/proguard-rules.pro` | Narrow keep rules to resources loading |
| P11 | Tab switch rebuilds the whole tab | `MainActivity.kt` `when (tab)` | `SaveableStateHolder`; keep ViewModels alive |

**Targets to adopt (from foundation P0 acceptance, made measurable):** cold start to first keypad
frame p50 < 400 ms on a mid-range device (Pixel 6a-class), key-down to glyph < 1 frame,
T9 results < 16 ms at 5 000 contacts, Recents first paint < 300 ms at 10 000 rows, incoming-call UI
visible < 500 ms after `onCallAdded`, zero frames > 32 ms while scrolling Recents (JankStats),
crash-free sessions ≥ 99.8 %, no infinite animations outside the call screen.

### J.2 Accessibility

| Area | Status | Gaps |
|---|---|---|
| TalkBack labels | Good on keys, nav, call buttons, favourites (custom reorder actions), accent picker | Settings switches announced as buttons; long-press menus not announced (`onLongClickLabel` missing); missed badge on call-back chips unlabeled; AI sparkle unlabeled in reply sheet; chart bars not individually readable; minutes speaker swap invisible |
| Touch targets ≥ 48 dp | `BareIconButton`, `PillButton` enforce it | Segmented control 36 dp; search clear 20 dp; A–Z letters; editor Save ~34 dp; type chip ~28 dp; stats chips 32 dp; colour swatches 40–44 dp |
| Font scale 200 % | Rows use `heightIn` (good) | Fixed heights: search field 44, Ask field 46, segmented 36; single-line titles; senior mode multiplies on top of system scale |
| Contrast | Primary/secondary text pass | Accent-as-text (3.30), tertiary text (2.72), Coral accent; hard-coded gradients |
| Colour independence | Missed calls use glyph + colour ✅ | Favourite star colour-only; stats peak bar alpha-only |
| Reduced motion | Honoured by `DialerMotion` | Pill animations ignore it partially (wave stops, shadow stops — OK); add system "remove animations" check (`Settings.Global.ANIMATOR_DURATION_SCALE == 0`) |
| High contrast | Removes glass, darkens text | Thicker separators/outlines missing; hard-coded colours not adjusted |
| Voice access | Visible labels match actions mostly | Icon-only header buttons need visible-label equivalents in the overflow |
| Hearing / RTT | ○ | No RTT support (`isRttActive` unused); P2-15 in the foundation register |

**Process recommendation:** add Accessibility Test Framework checks to the existing Robolectric
smoke tests and Roborazzi baselines at font scales 1.0/1.3/2.0 in light and dark for every primary
screen. Then a manual TalkBack pass on device per release (TESTING.md item 11).
