# 04 — Prioritised Feature Register

**P0** = essential for a dependable everyday dialer · **P1** = competitive differentiator ·
**P2** = advanced intelligence and convenience · **P3** = research / experimental (not scheduled).

Complexity: S (≤2 days) · M (≤1 week) · L (≤3 weeks) · XL (>3 weeks).
Maintenance: Low / Med / High (expected ongoing effort from OEM and Android-version churn).

Common testing vocabulary: **Unit** = JVM tests · **Robolectric** = JVM Android/Compose UI tests ·
**Instr.** = on-device/emulator instrumented tests · **Manual-HW** = the physical-device checklist
in `06-engineering-standards.md` (needs SIM cards and real networks; cannot be automated in CI).

Every feature has to work with AI, internet and cloud disabled unless it is marked otherwise.

---

## P0 — Dependable everyday dialer

### P0-01 Onboarding: default-dialer role and permissions
- **Problem:** The app cannot place or receive calls until it holds the dialer role. Users who deny permissions get broken screens in many dialers.
- **Solution:** A short, beautiful onboarding: value → request `ROLE_DIALER` via `RoleManager` → contextual runtime permissions (Contacts, Phone, Call log, Notifications). Each screen degrades gracefully, with an inline "Grant access" state; permissions are re-checked on resume.
- **Dependencies:** RoleManager (API 29+), Activity Result APIs.
- **Platform limits:** Call-log access needs the dialer role under Play policy. OEMs (MIUI/HyperOS, ColorOS) may need autostart/battery exemptions for reliable incoming calls.
- **Privacy:** Each permission explains exactly why it is needed; nothing is requested up front without context.
- **Complexity / maintenance:** M / Med.
- **Tests:** Robolectric per-permission state matrix (granted/denied/permanently denied/revoked while backgrounded); unit test of the role-state reducer; Manual-HW role removal and re-grant.
- **Acceptance:** With any combination of denied permissions, every screen renders without crashing and offers a path to fix it. Revocation is detected on resume.

### P0-02 Dial pad
- **Problem:** The keypad is the most-used surface. It must feel instant and satisfying.
- **Solution:** A 3×4 glass keypad with digit and letter rows, press scale and haptic tick, optional DTMF tones (`ToneGenerator`, user setting), long-press 0 → `+`, long-press 1 → voicemail, long-press 2–9 → speed dial (P1), backspace (long-press clears), paste/sanitise, as-you-type formatting (`PhoneNumberFormattingTextWatcher` logic / libphonenumber `AsYouTypeFormatter`), a call button, and the SIM chooser when needed.
- **Dependencies:** design system, haptics service, P0-03, P0-04, P0-05.
- **Platform limits:** None significant. Haptics vary by motor quality (use `HapticFeedbackConstants`, `VibrationEffect.Composition` when supported, API 30+).
- **Privacy:** None.
- **Complexity / maintenance:** M / Low.
- **Tests:** Unit (input reducer: insert, delete, long-press, paste sanitising, formatting); Robolectric UI (key semantics, TalkBack labels); Macrobenchmark key-to-frame latency (on device).
- **Acceptance:** Key press to glyph rendered in under one frame at 60 Hz on a mid-range device. All long-press actions work. Every key has a content description.

### P0-03 Smart T9 search
- **Problem:** Find a contact by typing digits for the name, initials or part of the number.
- **Solution:** The AOSP SmartDial matcher (Apache-2.0, via OpenDialer `core/aosp`) handles name/initials/number matching and Latin + Cyrillic + Greek maps. It runs over an in-memory index built from ContactsContract and is rebuilt on `ContentObserver` changes. Results are ranked by match quality and frecency (call-log counts), with matched characters highlighted.
- **Dependencies:** Contacts data layer, call-log data layer.
- **Platform limits:** Non-alphabetic scripts (CJK, Devanagari) have no natural T9 mapping; fall back to number match and transliteration (P1-14).
- **Privacy:** The index lives only in memory.
- **Complexity / maintenance:** M / Low.
- **Tests:** Unit: matcher golden tests (names with accents, initials, multiple numbers, +country codes, very long queries), ranking tests, perf test (5,000 synthetic contacts, p95 < 16 ms on JVM baseline).
- **Acceptance:** The results list updates on every keypress without jank on 5,000 contacts.

### P0-04 Outgoing call placement
- **Problem:** Calls must start reliably from the dialer, contacts, recents, notifications and external `tel:` intents.
- **Solution:** A single `CallPlacer` uses `TelecomManager.placeCall(uri, extras)` with the chosen `PhoneAccountHandle`. It handles `ACTION_DIAL`/`ACTION_VIEW tel:` (prefill) and `ACTION_CALL` (shown as dial prefill unless the caller holds `CALL_PHONE`, per platform rules), voicemail URIs, and `ACTION_CALL_EMERGENCY`.
- **Dependencies:** dialer role, `CALL_PHONE`.
- **Platform limits:** Emergency numbers must never be blocked by our UI, SIM pickers or rules (`TelephonyManager.isEmergencyNumber`, API 29+).
- **Privacy:** None.
- **Complexity / maintenance:** S / Med.
- **Tests:** Unit with a fake `TelecomGateway` (account selection, permission missing, no accounts, emergency short-circuit); intent-routing Robolectric tests; Manual-HW.
- **Acceptance:** Every entry point places the call or explains why it cannot. Emergency numbers bypass every prompt.

### P0-05 Dual-SIM selection at call time
- **Problem:** On dual-SIM phones users need to choose a SIM quickly or have the system default respected.
- **Solution:** Respect `getDefaultOutgoingPhoneAccount`. If it is "ask every time", show a glass SIM sheet with carrier name, colour, number and slot. Map `PhoneAccountHandle` to a subscription via `TelephonyManager.getSubscriptionId(handle)` (API 30+) with a fallback by ICCID/subscription-id string. Show SIM badges in recents (`CallLog.Calls.PHONE_ACCOUNT_ID`).
- **Dependencies:** `READ_PHONE_STATE`, SubscriptionManager.
- **Platform limits:** Handle-to-subscription mapping differs by OEM and Android version. eSIM hot-swap changes the subscriptions; listen with `OnSubscriptionsChangedListener`.
- **Privacy:** Phone numbers of the user's own SIMs are shown only locally.
- **Complexity / maintenance:** M / High.
- **Tests:** Unit mapping tests with fixtures from known OEM formats; Robolectric shadow subscriptions; Manual-HW dual-physical and eSIM.
- **Acceptance:** The correct SIM is used in 100 % of manual matrix runs. A SIM removed mid-session is handled with a message, not a crash.

### P0-06 InCallService: incoming and outgoing call lifecycle
- **Problem:** The core of a real dialer: show, answer, reject and end calls on the lock screen, in the background and in the foreground.
- **Solution:** An `InCallService` drives a single-source-of-truth `CallStateStore` (StateFlow) that the UI and notifications observe. Incoming calls get a `CallStyle` notification with a full-screen intent (when `canUseFullScreenIntent()` is true; otherwise heads-up plus guidance). An ongoing-call foreground service uses type `phoneCall`. `InCallActivity` uses `setShowWhenLocked` and `setTurnScreenOn`. A proximity wake lock is used during earpiece calls. Ringing is left to Telecom (`android.telecom.IN_CALL_SERVICE_RINGING` = true; the app plays ringtone and vibration per contact ringtone).
- **Dependencies:** OpenDialer Telecom layer (adapted), notifications, `USE_FULL_SCREEN_INTENT`, `FOREGROUND_SERVICE_PHONE_CALL`, `POST_NOTIFICATIONS`.
- **Platform limits:** Android 14+ restricts full-screen intents to calling and alarm apps (we qualify) but users can revoke it. Some OEMs kill background processes, though the bound `InCallService` survives. Since Android 10, activities cannot be started from the background except through the full-screen intent.
- **Privacy:** Caller info stays on device.
- **Complexity / maintenance:** XL / High.
- **Tests:** Unit: state store transitions with a fake `Call` wrapper (dialing → active → holding → disconnected, multiple calls, conference); Robolectric in-call UI states; Manual-HW checklist (locked/unlocked/background, answer/decline/timeout).
- **Acceptance:** Every row of the call-reliability checklist passes on the device matrix. Zero stuck notifications.

### P0-07 In-call controls
- **Problem:** Mute, speaker, Bluetooth, keypad, hold, add call, swap, merge and end must reflect the real state.
- **Solution:** Controls are bound to `Call` capabilities (`CAPABILITY_HOLD`, `CAPABILITY_MERGE_CONFERENCE`, `CAPABILITY_SWAP_CONFERENCE`, `canAddCall`). Audio routing uses the `CallEndpoint` APIs on 34+ and `CallAudioState` below 34, with a route picker sheet when more than two routes exist. DTMF uses `playDtmfTone`/`stopDtmfTone`. Buttons the call does not support are hidden or disabled with a reason, never dead.
- **Dependencies:** P0-06.
- **Platform limits:** Hold and merge are carrier-dependent. Some OEMs misreport Bluetooth endpoints.
- **Privacy:** None.
- **Complexity / maintenance:** L / High.
- **Tests:** Unit: capability→control mapping, route selector (ported OpenDialer tests); Robolectric UI; Manual-HW BT/wired/speaker matrix.
- **Acceptance:** No control is ever shown enabled when the platform would reject it. Route changes reflect within 500 ms.

### P0-08 Call waiting and multi-call
- **Problem:** A second incoming call while on a call must be clear and safe to handle.
- **Solution:** A secondary-call banner with three options: hold and answer, end and answer, or decline. Swap, merge and a conference-management sheet (split/disconnect participants when `CAPABILITY_SEPARATE_FROM_CONFERENCE`/`DISCONNECT_FROM_CONFERENCE` are present).
- **Dependencies:** P0-06/07.
- **Platform limits:** Carrier and IMS dependent.
- **Privacy:** None.
- **Complexity / maintenance:** L / High.
- **Tests:** Unit display selector (primary/secondary selection); Manual-HW.
- **Acceptance:** Ending any one call leaves the remaining call visible and controllable.

### P0-09 Missed-call notifications
- **Problem:** The default dialer is responsible for missed-call notifications (`ACTION_SHOW_MISSED_CALLS_NOTIFICATION`).
- **Solution:** Handle the Telecom broadcast. Show a notification grouped per caller with Call back and Message actions. Clear it via `TelecomManager.cancelMissedCallsNotification()` and mark entries read when recents is viewed.
- **Dependencies:** Notifications, call log.
- **Platform limits:** Behaviour differs slightly when the app is not running; use the broadcast plus call-log reconciliation.
- **Privacy:** Lock-screen visibility follows the system setting, with a private-mode option.
- **Complexity / maintenance:** M / Med.
- **Tests:** Unit (MissedCallTracker reconciliation); Robolectric notification content; Manual-HW.
- **Acceptance:** Exactly one notification per missed episode. Actions work after force-stop. A call declined in-app is not counted as missed.

### P0-10 Recents
- **Problem:** History must be fast to scan and act on.
- **Solution:** A call-log Flow (ContentObserver-backed) groups consecutive calls from the same number/type/day (AOSP `CallLogGroupBuilder` rules). Each row has an avatar, name or formatted number, type glyph (incoming/outgoing/missed/rejected/blocked/voicemail), SIM badge, time and count. Tap calls back; the trailing info button opens details. Swipe actions: message and delete. Filter chips: All, Missed, plus per-SIM when dual. Sticky date headers. An elegant empty state.
- **Dependencies:** `READ_CALL_LOG` (dialer role), contacts lookup cache.
- **Platform limits:** `WRITE_CALL_LOG` is needed for delete. Some OEMs add custom call types; map unknown types to a neutral icon.
- **Privacy:** Read on demand; never copied off-device.
- **Complexity / maintenance:** L / Med.
- **Tests:** Unit grouping golden tests; Robolectric list/empty/permission-denied states; perf: 10,000-row call log scroll (Macrobenchmark).
- **Acceptance:** First paint under 300 ms on 10,000 rows (paged). Correct grouping. Delete works and updates the list.

### P0-11 Call history details
- **Problem:** Users need the full story of calls with one number.
- **Solution:** A detail screen showing the header (contact or number with geocoded location from libphonenumber offline data), then every call in the group with type, date/time, duration and SIM. Actions: call, message, video (when the contact has a video-capable data row or the IMS account supports video), save as contact (insert/edit intent), copy, block/unblock, report spam (local), delete.
- **Dependencies:** P0-10, P0-16.
- **Platform limits:** Video calling depends on carrier ViLTE (`PhoneAccount.CAPABILITY_VIDEO_CALLING`). Hide it when absent.
- **Privacy:** Local.
- **Complexity / maintenance:** M / Low.
- **Tests:** Robolectric; unit for action availability.
- **Acceptance:** Every action works or is hidden when unsupported.

### P0-12 Contacts list
- **Problem:** Large address books must scroll smoothly and be searchable instantly.
- **Solution:** ContactsContract query (projection-minimal, `Contacts.CONTENT_URI` + `Data` for numbers) produces a sorted list with sticky letter headers, a fast-scroll A–Z index with haptic ticks, search (name, number, organisation, email), photo thumbnails via Coil with initials fallback, and favourites at the top. Account filter where multiple accounts exist.
- **Dependencies:** `READ_CONTACTS`.
- **Platform limits:** Sort keys and phonebook labels vary by locale. Use `Contacts.SORT_KEY_PRIMARY` and `ContactsContract.Contacts.EXTRA_ADDRESS_BOOK_INDEX`.
- **Privacy:** Never uploaded.
- **Complexity / maintenance:** M / Low.
- **Tests:** Unit index builder; Robolectric with fake ContentProvider; perf scroll.
- **Acceptance:** 5,000 contacts scroll at device refresh rate with no dropped frames in Macrobenchmark (p90).

### P0-13 Contact details
- **Problem:** A profile must be beautiful and immediately useful.
- **Solution:** Large photo/initials hero with parallax glass header. Primary actions: Call, Message, Video (when supported), Email. All numbers (type label, default marker, per-number SIM preference in P1), emails, addresses (map intent), organisation, website, birthday, notes, linked accounts. A recent-interactions section from the call log. Edit and share (vCard) actions.
- **Dependencies:** P0-12, call log.
- **Platform limits:** Third-party account data rows (WhatsApp, Signal etc.) appear as `Data` rows with custom mimetypes. We can show and launch them via their declared intents but have no further access.
- **Privacy:** Local.
- **Complexity / maintenance:** M / Low.
- **Tests:** Robolectric with fixtures; screenshot tests (light/dark).
- **Acceptance:** All fields render; every action launches the right intent or is hidden.

### P0-14 Create, edit and delete contacts
- **Problem:** Native contact management without leaving the app.
- **Solution:** Our own editor (name parts, phones with types, emails, address, organisation, birthday, note, photo) writes via `ContentProviderOperation` batches to the chosen account (device or Google, from `AccountManager`/`RawContacts`). Delete with undo snackbar (deferred commit).
- **Dependencies:** `WRITE_CONTACTS`.
- **Platform limits:** Some account types are read-only (`ACCOUNT_TYPE_AND_DATA_SET` sync adapters with `supportsUploading=false`); detect this and offer "edit in account app".
- **Privacy:** Local.
- **Complexity / maintenance:** L / Med.
- **Tests:** Robolectric provider tests for operation batches; unit validation.
- **Acceptance:** Created contacts appear in the system Contacts app and sync. Editing preserves fields we do not display.

### P0-15 Favourites
- **Problem:** One-tap access to key people.
- **Solution:** Uses the system `STARRED` flag so favourites stay in sync with other apps. The order is stored in Room (sync-safe). A grid of large avatars with a quick-call tap and a long-press menu (choose number, message, remove). Add via a picker.
- **Dependencies:** Contacts, Room.
- **Platform limits:** None.
- **Privacy:** Local.
- **Complexity / maintenance:** S / Low.
- **Tests:** Unit ordering merge logic; Robolectric.
- **Acceptance:** Starring in any app is reflected here, and vice versa.

### P0-16 Number blocking
- **Problem:** Stop unwanted callers.
- **Solution:** `BlockedNumberContract` (system list, available to the default dialer) with add/remove from recents, details and settings. A blocked-calls view in recents (type `BLOCKED_TYPE`).
- **Dependencies:** dialer role.
- **Platform limits:** `canCurrentUserBlockNumbers()` must be checked (false for secondary users or work profile).
- **Privacy:** Stored by the system, not uploaded.
- **Complexity / maintenance:** S / Low.
- **Tests:** Robolectric shadow; unit.
- **Acceptance:** A blocked number never rings (system-enforced). Unblock works.

### P0-17 Voicemail
- **Problem:** Reach voicemail quickly; play visual voicemail where the carrier supports it.
- **Solution:** Long-press 1 places `voicemail:` URI on the right SIM. Voicemail entries in recents. Visual voicemail playback when `VoicemailContract` rows with content exist (`ADD_VOICEMAIL`/`READ_VOICEMAIL` access for the default dialer). Settings link to the carrier voicemail configuration (`TelephonyManager.ACTION_CONFIGURE_VOICEMAIL`).
- **Dependencies:** dialer role.
- **Platform limits:** Visual voicemail requires carrier OMTP support and the platform VVM client. It is absent for most carriers, so we hide it when there are no rows.
- **Privacy:** Audio stays on device.
- **Complexity / maintenance:** M / Med.
- **Tests:** Unit; Robolectric fake provider; Manual-HW where a carrier supports it.
- **Acceptance:** Voicemail call works on both SIMs. VVM is either fully functional or not shown.

### P0-18 Light and dark themes
- **Problem:** Comfort day and night.
- **Solution:** System / Light / Dark with design tokens tuned separately for each (dark is not merely inverted).
- **Dependencies:** design system.
- **Complexity / maintenance:** S / Low.
- **Tests:** Paparazzi/Roborazzi screenshot tests for every screen in both themes.
- **Acceptance:** WCAG AA contrast for all text in both themes.

### P0-19 Accessibility baseline
- **Problem:** A phone app is essential infrastructure; it must work for everyone.
- **Solution:** Content descriptions and semantics on every control, 48 dp minimum touch targets, font scale to 200 % without clipping, logical focus order, TalkBack announcements for call-state changes, and no information conveyed by colour alone (call type uses glyph + colour).
- **Complexity / maintenance:** M / Med.
- **Tests:** Compose semantics tests; Accessibility Test Framework checks in Robolectric (`AccessibilityChecks.enable()` equivalent); manual TalkBack pass.
- **Acceptance:** Zero ATF errors. Every flow can be completed with TalkBack only.

### P0-20 Emergency-call correctness
- **Problem:** Safety-critical.
- **Solution:** Detect emergency numbers. Bypass SIM prompts, block rules and confirmations. Never intercept `ACTION_CALL_EMERGENCY`. Keep the in-call UI minimal and robust for emergency calls. Never block emergency callbacks (system-enforced; we never suppress them).
- **Complexity / maintenance:** S / Med.
- **Tests:** Unit routing tests; Manual-HW verification with the carrier test number where available (never dial a real emergency number in testing).
- **Acceptance:** No code path can delay or block an emergency call.

### P0-21 Quick-response messages
- **Problem:** Decline with a text.
- **Solution:** Editable quick responses. Decline sends the SMS via the default SMS app intent (`SENDTO`). Note that `Call.reject(true, text)` is only honoured by some OEMs; we use the system-supported path with a fallback.
- **Complexity / maintenance:** S / Low.
- **Tests:** Unit; Robolectric settings screen.
- **Acceptance:** Declining with a message rejects the call and opens or sends the message.

---

## P1 — Competitive differentiators

### P1-01 Liquid-glass design system
- **Problem:** Generic Material UIs feel cheap; badly done glassmorphism feels cheaper.
- **Solution:** An in-house `designsystem` module: colour tokens, type scale, spacing grid, motion specs, a glass surface (Haze blur on API 31+, lens/refraction via `backdrop` on 33+ if the spike passes, tinted translucency fallback below 31), keypad, avatar, list rows, sheets, top bars and a bottom navigation pill.
- **Platform limits:** `RenderEffect` blur requires API 31. Below that, fall back to solid translucent surfaces with no faux blur.
- **Privacy:** None.
- **Complexity / maintenance:** L / Med.
- **Tests:** Screenshot tests across API 29/31/34/36 rendering paths; GPU frame-time benchmarks.
- **Acceptance:** Blur surfaces keep 120 Hz on flagship devices and 60 Hz on mid-range with no dropped frames during scroll (Macrobenchmark).

### P1-02 Accent colours and appearance
- **Solution:** Curated accent palette (8–12 colours) plus Material You dynamic colour as an option, keypad style (round/soft-square), and font weight. Stored in DataStore.
- **Complexity / maintenance:** S / Low. **Tests:** screenshot matrix. **Acceptance:** Every accent passes AA contrast on its surfaces.

### P1-03 Haptic settings
- **Solution:** Off / Subtle / Crisp. Keypad, index scroller, swipe-threshold and call-connected haptics are mapped to `HapticFeedbackConstants` and primitives when supported.
- **Complexity / maintenance:** S / Low. **Tests:** unit mapping; Manual-HW feel review. **Acceptance:** "Off" produces zero vibrations from the app.

### P1-04 Preferred SIM per contact, and remember last-used SIM
- **Problem:** Dual-SIM users repeatedly pick the same SIM for the same person.
- **Solution:** Per-contact (lookup key) and per-number SIM preference stored in Room. Optional "use last SIM used with this number" from `CallLog.PHONE_ACCOUNT_ID`. Resolution order: explicit per-number → per-contact → last-used (if enabled) → system default → ask.
- **Platform limits:** A preference must be invalidated when its SIM disappears.
- **Privacy:** Local only.
- **Complexity / maintenance:** M / Med.
- **Tests:** Unit resolution-order truth table; migration tests.
- **Acceptance:** A call to a contact with a preference never prompts while that SIM is present.

### P1-05 Roaming and international-call warnings
- **Solution:** Before placing a call, check `TelephonyManager.isNetworkRoaming` for the chosen subscription and compare the destination country (libphonenumber) with the SIM's country (`getSimCountryIso`). Show a non-blocking confirmation with "Don't ask again for this number".
- **Platform limits:** Roaming status needs `READ_PHONE_STATE`; accuracy is carrier-dependent.
- **Complexity / maintenance:** S / Low. **Tests:** unit decision table. **Acceptance:** Never shown for emergency calls; never shown twice once dismissed for a number.

### P1-06 Local spam and fraud protection engine
- **Problem:** Scam calls are the top complaint about phones worldwide.
- **Solution:** A `CallScreeningService` (bound automatically for the default dialer) runs a local, explainable rule engine:
  (1) the system block list (enforced by the system), (2) user rules (P1-07), (3) STIR/SHAKEN `VERIFICATION_STATUS_FAILED` → warn or silence, (4) heuristics: hidden/withheld number, number not in contacts and never called, prefix lists the user enables (e.g. premium-rate), very short repeated ring-and-hang patterns from the call log, numbers the user reported. Each outcome is Allow, Warn (label on the incoming UI with the reason), Silence (to voicemail plus notification) or Reject. The screening decision must return within the platform deadline (~5 s); target under 50 ms.
- **Platform limits:** The screening service gets call details only, not audio. No reputation for never-seen numbers without a network service (P3-06).
- **Privacy:** All on device; no lookups in v1.
- **Complexity / maintenance:** L / Med.
- **Tests:** Unit rule engine (property tests, truth tables, explanation strings); Robolectric service binding; Manual-HW.
- **Acceptance:** Every warning names its evidence. Contacts and emergency numbers are never warned or blocked. Decision latency p99 under 50 ms.

### P1-07 User-defined block rules
- **Solution:** Rules by exact number, prefix, country code, "all unknown", "hidden numbers" and schedule (e.g. unknown numbers silenced 22:00–07:00). Ordered rules with allow-list exceptions (contacts, favourites, recent outgoing).
- **Complexity / maintenance:** M / Low. **Tests:** unit evaluator; Room migration. **Acceptance:** Rules are evaluated identically by the screening service and the "why was this blocked?" explanation.

### P1-08 Duplicate detection and merge
- **Problem:** Synced address books accumulate duplicates.
- **Solution:** Candidate detection by normalised E.164 number, normalised name (Unicode NFKD, case-folded) and email, scored. Merge uses `AggregationExceptions.TYPE_KEEP_TOGETHER` (the native, reversible join), and split reverses it.
- **Platform limits:** Aggregation is the platform's. We never delete raw contacts during a merge.
- **Privacy:** Local.
- **Complexity / maintenance:** M / Low.
- **Tests:** Unit scoring golden tests; Robolectric provider operations.
- **Acceptance:** Merge is reversible. No data loss.

### P1-09 Contact notes
- **Solution:** Two kinds of notes: the system `Note` data row (portable, syncs with the account) and app-private notes (Room, encrypted with a Keystore-backed key), which the user chooses at creation. Private notes are shown in contact details and the incoming-call screen ("Last time: asked about invoice").
- **Privacy:** Private notes never leave the device except via an encrypted backup the user creates.
- **Complexity / maintenance:** M / Low. **Tests:** unit crypto round-trip; migration. **Acceptance:** Private notes are unreadable from `adb backup`/file extraction without the key.

### P1-10 vCard import and export
- **Solution:** Export selected or all contacts to `.vcf` (vCard 3.0/4.0) via the Storage Access Framework. Import via the system `ACTION_VIEW text/x-vcard` into a chosen account. Share a single contact.
- **Platform limits:** Import through the platform importer is the most robust; our own parser is used only for previews.
- **Complexity / maintenance:** M / Low. **Tests:** unit round-trip golden files (unicode, photos, multiple numbers). **Acceptance:** Round-trip export → import preserves all supported fields.

### P1-11 App-data backup and restore
- **Problem:** Notes, rules, SIM preferences and settings must survive a phone change.
- **Solution:** A versioned JSON backup (kotlinx.serialization) of Room and DataStore, optionally encrypted (AES-GCM, password-derived key via PBKDF2/Argon2), written via SAF. Restore validates schema version and migrates. Auto Backup rules exclude unencrypted sensitive tables.
- **Complexity / maintenance:** M / Med. **Tests:** unit round-trip across every schema version (fixtures kept forever). **Acceptance:** A backup from any released version restores on the latest.

### P1-12 Senior mode and large dial pad
- **Solution:** A single switch: larger type (+30 %), large keypad, simplified tabs (Favourites + Keypad + Recents), confirmation before calling, high-contrast tokens, and slower motion.
- **Complexity / maintenance:** M / Low. **Tests:** screenshot; usability review. **Acceptance:** Every key ≥ 72 dp; all text ≥ 20 sp.

### P1-13 High contrast and reduced motion
- **Solution:** Honour the system "remove animations" (`ANIMATOR_DURATION_SCALE` = 0) and high-contrast text, plus in-app toggles. Glass is replaced by opaque surfaces in high contrast.
- **Complexity / maintenance:** S / Low. **Tests:** screenshot; unit token selection. **Acceptance:** AAA contrast in high-contrast mode.

### P1-14 Multilingual interface and international T9
- **Solution:** All strings in resources; RTL mirroring; plurals; AOSP `CompositeSmartDialMap` for Latin/Cyrillic/Greek; transliteration fallback (ICU `Transliterator`, API 29+ `android.icu`) for other scripts. Launch languages are a business decision; English first.
- **Complexity / maintenance:** M / Med. **Tests:** pseudo-locale (en-XA, ar-XB) screenshots; unit T9 per script. **Acceptance:** No truncation in pseudo-locales.

### P1-15 Contact groups
- **Solution:** `ContactsContract.Groups` per account. Browse, create and assign. Group call/message actions where meaningful (message → multi-recipient SMS intent).
- **Complexity / maintenance:** M / Low. **Tests:** Robolectric provider. **Acceptance:** Groups sync with the account.

### P1-16 Missed-call prioritisation
- **Solution:** Missed calls are ranked by explainable signals (favourite, frequently called, repeated attempts within 15 min, returned or not) and shown at the top of recents as a "Call back" strip until handled. No ML is required.
- **Complexity / maintenance:** S / Low. **Tests:** unit scoring. **Acceptance:** Each priority item shows its reason.

### P1-17 Call history filtering and search
- **Solution:** Filters for type, SIM, contact/unknown and date range; search by name or number.
- **Complexity / maintenance:** S / Low. **Tests:** unit query builder. **Acceptance:** Filters combine correctly.

### P1-18 Tablets, foldables and adaptive layout
- **Solution:** Window size classes: list–detail panes on expanded widths; the keypad stays thumb-sized. Hinge-aware layout on foldables.
- **Complexity / maintenance:** M / Med. **Tests:** screenshot at compact/medium/expanded. **Acceptance:** No stretched layouts at any width.

### P1-19 Android Auto, Wear OS and Bluetooth correctness
- **Solution:** No custom app needed. These surfaces use Telecom, so correct `InCallService` behaviour (capabilities, `onBringToForeground`, notification actions) makes Auto, Wear and car/headset buttons work.
- **Complexity / maintenance:** S / Med. **Tests:** Manual-HW (Auto Desktop Head Unit, Wear emulator, BT headset). **Acceptance:** Answer and hang-up work from car, watch and headset.

### P1-20 Birthday and anniversary reminders
- **Solution:** Read `Event` rows. A daily WorkManager job (no persistent service) posts a notification on the day with Call and Message actions. Opt-in.
- **Complexity / maintenance:** S / Low. **Tests:** unit date logic (Feb 29, no-year birthdays). **Acceptance:** Exactly one notification per event per year.

---

## P2 — Advanced intelligence and convenience

All P2 intelligence is **opt-in, local, explainable and deletable**. Each feature names its signals.

### P2-01 Natural-language search
- **Problem:** "Call the person who called me about the insurance last week."
- **Solution:** A local deterministic interpreter (grammar + entity extraction over dates, call types, SIMs, names, numbers, notes) produces a structured query over the call log, contacts and private notes. The insurance example works **only if** the word "insurance" exists in local data (a note, organisation or contact name). Otherwise the app says so and shows last week's unknown callers. With multiple matches it asks the user to choose and never guesses. Optional on-device LLM rewriting (P2-17) improves recall but uses the same executor.
- **Platform limits:** We have no call content, so we cannot know what a call was "about" without user notes.
- **Privacy:** Local only.
- **Complexity / maintenance:** L / Med.
- **Tests:** Golden query-set (≥200 phrasings) → expected structured query; never-fabricate tests (no match → explicit "no match").
- **Acceptance:** 100 % of results trace to concrete records. No invented identities.

### P2-02 Callback reminders and scheduled callbacks
- **Solution:** "Remind me to call back" from a missed call, notification or details: in 1 h, tonight, tomorrow, or a custom time. Uses WorkManager or `AlarmManager.setExactAndAllowWhileIdle` when the user chose an exact time (`SCHEDULE_EXACT_ALARM` is restricted on 14+; prefer inexact windows).
- **Complexity / maintenance:** M / Low. **Tests:** unit scheduling; Robolectric WorkManager. **Acceptance:** The reminder fires within the chosen window and survives reboot.

### P2-03 Follow-up tracking
- **Solution:** A per-contact follow-up item (text, due date) created manually or from a post-call prompt (opt-in "Add a note?" after calls longer than N minutes). Listed in the dashboard.
- **Complexity / maintenance:** M / Low. **Tests:** unit; migration. **Acceptance:** Follow-ups export and delete fully.

### P2-04 Personal communication timeline
- **Solution:** A per-contact and global chronological view combining calls, notes, follow-ups and reminders. SMS is excluded: SMS read access is restricted to the default SMS app under Play policy.
- **Platform limits:** No access to messaging-app content.
- **Complexity / maintenance:** M / Low. **Tests:** unit merge/sort. **Acceptance:** The timeline matches the source records exactly.

### P2-05 Communication command centre (optional dashboard)
- **Solution:** An opt-in tab replacing nothing by default. Cards: missed-to-return, pending callbacks, follow-ups, birthdays today, protection summary (calls screened this week and why), simple insights (time on calls per week, by SIM). Every card can be hidden.
- **Complexity / maintenance:** M / Low. **Tests:** Robolectric; unit aggregations. **Acceptance:** When disabled, no dashboard code runs at startup.

### P2-06 Contextual suggestions
- **Solution:** Frecency × time-of-day × day-of-week ranking of likely contacts, shown in the empty dial pad and search. Explanation available on long-press.
- **Complexity / maintenance:** M / Low. **Tests:** unit ranking with synthetic histories. **Acceptance:** Suggestions computed in under 20 ms; disabled → none shown.

### P2-07 Intelligent SIM recommendation
- **Solution:** When there is no explicit preference, suggest the SIM by: the destination country matching the SIM country, the SIM historically used for this contact, and work/personal label (P2-08). Shown as a pre-selected choice, never silently enforced.
- **Complexity / maintenance:** S / Low. **Tests:** unit. **Acceptance:** Always overridable.

### P2-08 Call categorisation and work/personal separation
- **Solution:** Labels derived from the SIM label, contact group/account (e.g. work account) or a manual tag. Filters in recents and the dashboard. Respects Android work profiles (work contacts via `ContactsContract.Directory.ENTERPRISE_*` only when policy allows).
- **Complexity / maintenance:** M / Med. **Tests:** unit. **Acceptance:** Labels are explainable and editable.

### P2-09 Private contacts
- **Problem:** Some contacts should not be visible to other apps or sync accounts.
- **Solution:** An app-private encrypted store (Room + Keystore) used for caller-ID and search in our app only.
- **Platform limits:** Calls to and from private contacts still appear **by number** in the system call log (the platform writes it). Other apps see the number but not the name. The UI tells users exactly this.
- **Complexity / maintenance:** L / Med. **Tests:** unit crypto; Robolectric. **Acceptance:** The private contact name never appears in the ContactsProvider.

### P2-10 Personal communication memory
- **Solution:** Opt-in derived facts with source links: usual calling hours per contact, frequently contacted people, last interaction. A "What the app knows" screen lists each fact, why it exists, and lets the user delete it or wipe everything. Export as JSON.
- **Privacy:** Local, encrypted, no hidden profiling.
- **Complexity / maintenance:** M / Low. **Tests:** unit derivations; deletion completeness tests. **Acceptance:** After a wipe, no derived data remains (verified by DB inspection test).

### P2-11 Voice navigation
- **Solution:** A mic button in search uses `SpeechRecognizer.createOnDeviceSpeechRecognizer` (API 31+; falls back to the system recogniser with a disclosure if it is not on-device). Recognised text goes to the P2-01 interpreter, and a confirmation is shown before calling.
- **Platform limits:** Needs `RECORD_AUDIO` (requested only on first mic use). On-device language availability varies.
- **Complexity / maintenance:** M / Med. **Tests:** unit on transcripts; Manual-HW. **Acceptance:** Never places a call without explicit confirmation.

### P2-12 Contact relationship management
- **Solution:** Tags, relationship (`Relation` data rows where portable), last-contacted, and a "drifting apart" nudge (opt-in) for favourites not called in N weeks.
- **Complexity / maintenance:** M / Low. **Tests:** unit. **Acceptance:** Nudges are opt-in and rate-limited.

### P2-13 Call quality information
- **Solution:** Show what the platform exposes: HD voice (`Call.Details.PROPERTY_HIGH_DEF_AUDIO`), Wi-Fi calling (`PROPERTY_WIFI`), network type and signal level of the active subscription (`TelephonyManager`), and RTT capability.
- **Platform limits:** No MOS/jitter metrics are available to third-party apps; we do not invent a "quality score".
- **Complexity / maintenance:** S / Med. **Tests:** unit mapping. **Acceptance:** Only real platform values are displayed.

### P2-14 Intelligent audio routing
- **Solution:** User rules: prefer Bluetooth when connected, auto-speaker when the screen is face-up and proximity is far (opt-in), prefer hearing aids. Applied via `CallEndpoint` on 34+.
- **Complexity / maintenance:** M / High (device variance). **Tests:** unit rule engine; Manual-HW. **Acceptance:** A manual route change always overrides automation for the rest of the call.

### P2-15 Hearing accessibility and RTT
- **Solution:** Real-Time Text (`Call.RttCall`, API 28+) where the carrier supports it, including upgrade requests; a flash/visual ringer option; custom vibration patterns per contact; preference for the hearing-aid route.
- **Platform limits:** RTT availability is carrier- and region-dependent (US and some EU carriers).
- **Complexity / maintenance:** L / Med. **Tests:** unit RTT text buffer; Manual-HW on an RTT-capable carrier. **Acceptance:** RTT is fully functional where supported and hidden elsewhere.

### P2-16 Opt-in diagnostics and crash reporting
- **Solution:** A local crash and ANR log (our own `UncaughtExceptionHandler` + `ApplicationExitInfo`, API 30+) with PII scrubbing (numbers and names removed). The user can review and share a report via the share sheet. No automatic upload in v1 (the app has no `INTERNET` permission). A later optional backend has explicit opt-in and aggregate metrics only.
- **Complexity / maintenance:** M / Low. **Tests:** unit scrubbing (fuzz with numbers and names). **Acceptance:** No phone number or name survives scrubbing in test corpora.

### P2-17 On-device LLM enhancement
- **Solution:** An `IntelligenceEngine` implementation backed by ML Kit GenAI (Gemini Nano) where `checkStatus()` reports availability. Used only for query rewriting (P2-01) and summarising **the user's own notes and metadata**, never call content (we don't have it).
- **Platform limits:** Alpha API; flagship devices only; foreground-only; rate limits; Google Play services dependency (adds Google dependency → opt-in, off by default).
- **Complexity / maintenance:** M / High (API churn). **Tests:** contract tests shared with the rule engine; fallback tests. **Acceptance:** With the engine unavailable, behaviour is identical to the rule-based path.

---

## P3 — Research and experimental (not scheduled; reviewed every 6 months)

| ID | Feature | Status / blocker | What would unblock it | Privacy note |
|---|---|---|---|---|
| P3-01 | Live captions during cellular calls | Blocked: no call-audio access (`CAPTURE_AUDIO_OUTPUT` privileged) | Platform API for the default dialer, OEM privileged build, or VoIP calls on our own stack | Must announce to all parties where the law requires |
| P3-02 | Call transcription / recording | Blocked as above; also jurisdiction-dependent consent law | Same as above, plus a consent announcement system | Never secret; visible indicator plus announcement |
| P3-03 | Real-time translation | Blocked (audio) | Same as above | On-device only |
| P3-04 | AI call screening (assistant converses with caller) | Blocked: needs audio injection and capture | Same as above; must disclose AI to the caller | Never simulate a human |
| P3-05 | Call summaries and action extraction | Blocked (no content). The **note-based** version is P2 | Same as above | — |
| P3-06 | Community reputation network | Feasible but needs a backend, abuse handling and an appeal process | Product–market fit and funding; protocol: k-anonymous hash-prefix lookups, reports signed by device-bound keys, rate limiting, human-reviewed appeals | Never upload contact books or call logs; lookups reveal only a hash prefix |
| P3-07 | Verified business identity | Depends on carrier/Google Branded Calling or our own verified registry | Partnership or registry | Display only cryptographically or network-verified identity |
| P3-08 | Desktop companion and call continuity | No general third-party continuity API; Cross-Device SDK uncertain | Stable platform API; or a companion using our own E2E-encrypted relay (control only, not audio) | E2E encryption mandatory |
| P3-09 | Secure preference sync | Feasible (E2E encrypted blob in user-chosen storage, e.g. Drive via SAF or our server) | After P1-11 backup format stabilises | Zero-knowledge encryption |
| P3-10 | Cross-device notifications | Wear mirrors notifications automatically (A). Others depend on P3-08 | — | — |
| P3-11 | Universal communication identity (verifiable credentials) | Standards maturing (eIDAS 2.0 wallets) | Wallet APIs on Android (Credential Manager digital credentials) | Selective disclosure only |
| P3-12 | Satellite awareness | No third-party API | Platform API | — |
