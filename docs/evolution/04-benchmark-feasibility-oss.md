# 04 — Competitor benchmark (E), Android feasibility matrix (F), open-source reuse (G)

Audit phase. No source code was changed. Builds on `docs/foundation/01-research-report.md`,
`02-licence-matrix.md` and `03-product-vision-2036.md`; those stay valid and are not repeated.

Competitor facts are from public product behaviour as of mid-2026. Re-check them before
marketing copy quotes any of them.

---

## E. Competitor benchmarking

We borrow **interaction principles**, not looks. Each row ends with the one lesson worth taking.

| Product | What it does best (2025–26) | Where it is weak | Principle we take | Git Dailer today |
|---|---|---|---|---|
| **Apple Phone (iOS 26)** | Unified layout (Favourites + Recents + Voicemail in one scroll, filters at top); Call Screening asks unknown callers for a reason; Hold Assist; Live Translation; strict typographic hierarchy | Weak T9, no dual-SIM finesse, few power features | **One calm surface for "who do I need to talk to?"** Hierarchy from type weight and space, not colour | Four tabs, good type scale; accent colour used for too many things (see 01 §A.2) |
| **Google Phone (Pixel, Material 3 Expressive)** | Call Screen, Hold for Me, Direct My Call, Scam Detection, Call Notes (all privileged); merged "Home" tab; calling cards; expressive swipe-to-answer with haptics | Cluttered settings, cloud spam lookups, Material look | **Expressive but purposeful motion on the two emotional moments: incoming call and call end** | Spring motion exists; incoming-call moment is plain buttons (see 02 §5) |
| **Samsung Phone (One UI 8)** | Dual-SIM polish, per-contact SIM, Bixby text call, Live Translate (privileged), large touch areas in the top half for one-handed reach | Chrome-heavy, partner services | **One-handed reach: put the action half of every screen in the bottom 60 %** | Large titles push content down; keypad and nav already bottom-weighted |
| **OnePlus / OPPO dialer** | Fast T9 with initials, "SIM per contact", clean recents with call-type filters | Brand-locked | **Power features that never get in the way** | Matches or exceeds (T9, SIM chain, filters) |
| **Nothing Phone (Nothing OS 3)** | Monochrome, dot-matrix accents, extreme restraint, very consistent icon weight | Few features | **Single icon weight and one accent everywhere** | Mixed filled/outlined icons, accent on header icons |
| **Truecaller** | Huge caller-ID graph, AI assistant answering calls | Uploads address books, ads, privacy history | **Anti-pattern.** Protection without uploading contacts | Local-only protection (keep) |
| **Rivo / Fossify / NovaDial** | Rivo: polished Compose. Fossify: honest FOSS feature set | Rivo closed; Fossify utilitarian XML | Proof that a private dialer can look premium | Already ahead on depth and polish |
| **Premium banking apps (Revolut, Monzo, HDFC/ICICI iMobile)** | Instant perceived start (skeletons, cached first frame), biometric lock UX, explicit confirmation states, undo on transfers | Over-animation in some | **Trust patterns: undo windows, explicit "done" states, calm security prompts** | Biometric history lock exists; no undo anywhere |
| **Linear / Things / Superhuman** | Keyboard-first speed, command search, optimistic UI | Not phone apps | **Optimistic actions + undo instead of confirmation dialogs** | Most destructive actions run with neither confirmation nor undo |

### Where Git Dailer already leads (verified in code)
- Honest, local protection with explainable reasons (`domain/protection`, `ProtectionEngine`).
- Dual-SIM chain: contact → number → group → last-used → system default → ask (`telecom/core/SimResolver.kt`).
- Calls Wrapped, statistics with a private archive, natural-language call questions (`data/calllog/stats`).
- After-call notes with reminders, calendar-aware decline replies, minutes from user recordings.
- Wear OS companion, favourites widget, quiet-hours tile, Android 12+ encrypted Google backup.

### Where it trails
1. **Incoming-call moment** (Google, Apple): no slide-to-answer, no expressive transition, no
   "ask what it's about" screening (privileged on Android; we can only offer a reply-by-text).
2. **Unified home surface** (Apple, Google): Favourites and Recents are separate tabs; the keypad is
   the cold-start default, so returning a missed call is two taps more than it needs to be.
3. **Languages**: English only (`app/src/main/res/xml/locales_config.xml`). Google, Samsung and
   Truecaller ship Hindi and the major Indian languages. This is the largest market gap for an app
   whose protection rules already target TRAI series.
4. **Tablet/foldable/landscape**: no adaptive layout (no `WindowSizeClass` anywhere).

---

## F. Android API feasibility matrix

Legend: **A** available to a Play-distributed default dialer now · **P** partial (works, with limits)
· **G** gated (privileged, OEM or carrier only) · **X** not feasible / policy-blocked.
"Status" is what the code does today: ✅ shipped · ◐ partial · ○ not started.

### A. Advanced calling

| Feature | Class | API / mechanism | Limits | Status |
|---|---|---|---|---|
| Predictive dialling (suggestions with empty input) | A | Call log + contacts frecency, local | None | ○ (T9 only once typing starts) |
| Context-aware number suggestions | A | Time-of-day/weekday frequency (already computed for "best time to call") | Must explain why | ◐ |
| Country formatting & recognition | A | libphonenumber `AsYouTypeFormatter`, region from SIM → network → locale | — | ✅ |
| Vanity numbers | A | Letter→digit on paste | — | ✅ |
| Intelligent redial | A | Last outgoing + last missed; long-press call button | — | ◐ (last-number recall) |
| Smart missed-call recovery | A | Call-back strip, missed-call notification actions, follow-ups | — | ✅ |
| Dual-SIM failure detection + retry on other SIM | **A** | `Call.Details.getDisconnectCause()` codes `ERROR`, `RESTRICTED`, `BUSY`, `OTHER` with carrier reason; offer "Try with SIM 2" via `placeCall` with the other `PhoneAccountHandle` | Must be **user-confirmed**, never auto-redial (could double-charge or redial an emergency); OEM cause codes vary | ○ |
| Per-contact SIM preference | A | Local store | — | ✅ |
| SIP / VoIP extensibility | P | Jetpack `core-telecom` `CallsManager` for our own VoIP; platform SIP API is deprecated | Needs our own audio stack and a server | ○ (keep interface reserved) |
| International calling intelligence | A | libphonenumber + timezone mapping | — | ✅ (local time, late-night prompt) |
| Premium-rate warnings | A | libphonenumber `PhoneNumberType.PREMIUM_RATE`, `SHARED_COST` | Metadata quality varies by country | ✅ (spam scorer) |
| Call quality indicators | P | `PROPERTY_HIGH_DEF_AUDIO`, `PROPERTY_WIFI` | Real-time MOS/jitter needs `READ_PRECISE_PHONE_STATE` (privileged) | ◐ (HD, Wi-Fi) |
| HD Voice / VoLTE / VoNR badges | P | HD and Wi-Fi from `Call.Details`; VoLTE/VoNR only inferable from `TelephonyDisplayInfo`/`ServiceState` (data network, not the call bearer) | Do not label a call "VoNR" from data-network state: it would often be wrong | ◐ |
| Accidental touch protection | A | Proximity wake lock (earpiece only) + ignore touches for ~500 ms after answer + pocket detection (proximity covered at ring time) | — | ◐ (proximity) |
| Floating mini-call window | **A** | Picture-in-picture for `InCallActivity` (`setPictureInPictureParams`, auto-enter API 31+), plus the existing in-app pill | Some OEMs restrict PiP for calls; must keep notification controls | ○ |
| Automotive integration | A | Cellular calls placed through Telecom appear in Android Auto automatically; correct `CallStyle` notifications + audio focus are what matter | No custom car UI for cellular calls | ◐ (needs device test) |
| Advanced conference management | P | `Call.getChildren()`, `CAPABILITY_SEPARATE_FROM_CONFERENCE`, `CAPABILITY_DISCONNECT_FROM_CONFERENCE` | Carrier/IMS dependent | ✅ (verify on device) |

### B. In-call

| Feature | Class | Notes | Status |
|---|---|---|---|
| Call-screen transitions | A | Shared-element avatar from notification/pill → in-call; `AnimatedContent` between ringing/active/ended | ◐ |
| Call-state recovery | A | Telecom rebinds `InCallService` after process death; UI reads `CallStore` | ✅ (device test pending) |
| Bluetooth/wired awareness with device names | A | `CallEndpoint` (34+) gives names and types; `CallAudioState.supportedBluetoothDevices` below | ◐ (see 01 §B) |
| Quick notes during a call | A | In-call "Note" control writes to the encrypted notes store; prefill the after-call sheet | ○ |
| Floating return-to-call | A | Pill exists in-app; PiP for outside the app | ◐ |
| Lock-screen behaviour | A | `showWhenLocked`/`turnScreenOn`; never dismiss keyguard for incoming | ✅ |

### C–E. Relationships, trust, AI

| Feature | Class | Notes | Status |
|---|---|---|---|
| Private contact timeline (calls + notes + reminders) | A | All local data | ◐ (pieces exist on contact page) |
| Relationship tags (family, friends, work, business) | A | Local tag table keyed by lookup key; optionally mirror to Contacts groups | ○ (system groups only) |
| Follow-up engine, callback suggestions, reminders | A | — | ✅ |
| Birthday/event intelligence | A | `CommonDataKinds.Event` | ✅ (birthdays) / ○ (anniversaries, custom events) |
| Communication frequency insights | A | — | ✅ |
| On-device suspicious-number detection, explainable warnings | A | — | ✅ |
| Spoofing risk indicator | P | STIR/SHAKEN `getCallerNumberVerificationStatus` (API 30+); meaningful mainly in US/CA | ✅ |
| Personal blocklist learning | **A** | Learn from the user's own block/silence/decline-within-2s/never-answered decisions; suggest rules, never auto-block | ○ |
| Schedule-aware screening | A | Quiet hours + rule schedules | ✅ |
| Community intelligence with privacy | P | k-anonymous hash-prefix lookups (Safe Browsing model) or private set membership; needs a server, moderation, legal process | ○ (design only) |
| AI call preparation brief | A | Local notes + history; Gemini Nano (AICore) or bundled Qwen3 0.6B | ✅ |
| Live transcription / summaries of **cellular call audio** | **X** | `CAPTURE_AUDIO_OUTPUT` is privileged; Play bans accessibility-based capture | Not built (correct) |
| Transcribing a recording the user made and shared | A | `SpeechRecognizer` on-device (API 33+ for files) or bundled ASR | ✅ |
| Speaker identification | P | Heuristic today; on-device diarisation (sherpa-onnx) would improve it | ◐ |
| Multilingual transcription | P | Depends on installed on-device recogniser languages; bundled Whisper-class model adds 40–150 MB | ◐ |
| Calendar-aware smart decline | A | `CalendarContract` busy times | ✅ |
| Natural-language history search | A | Rule parser; LLM optional | ✅ |
| Model download management | A | WorkManager/DownloadManager, checksum | ✅ |
| AI-generated content labelling | A | Badge on every AI output | ✅ |

### F–J. Contacts, identity, insights, ecosystem, privacy

| Feature | Class | Notes | Status |
|---|---|---|---|
| Duplicate detection & linking | A | `AggregationExceptions` | ✅ |
| Contact enrichment from authorised sources | P | Only from accounts already on the phone (Contacts directories) or user-pasted vCards; no scraping, no lookups | ○ |
| Multiple phone identities / business profiles | A | Per-SIM "identity" (name, signature reply text, work hours) | ○ |
| Export & portability | A | vCard, JSON backup | ✅ |
| Caller cards: photo, GIF, video, fonts, colours | A | — | ✅ |
| Monthly/annual reports, trends, best time | A | — | ✅ |
| Personal communication goals | A | Local, opt-in ("call Mum weekly") built on keep-in-touch | ◐ |
| Wear OS | A | Data Layer companion | ✅ |
| Android Auto | A | Via Telecom | ◐ (device test) |
| Widgets | A | RemoteViews today; Glance for adaptive sizes | ✅ / ◐ |
| Quick Settings | A | Quiet-hours tile | ✅ |
| App shortcuts (long-press launcher icon: "Call Mum", "Missed calls") | A | `ShortcutManagerCompat` dynamic shortcuts | ○ |
| Google Calendar / Contacts / Drive | A | Calendar read, Contacts provider, Drive `drive.file` | ✅ |
| Work profile | A | Enterprise contacts | ✅ |
| Foldables / tablets | A | `WindowSizeClass`, list-detail | ○ |
| Desktop companion / cross-device | P | Web app plan v1.1 (E2E-encrypted history via Drive, call-from-browser via FCM) in `docs/HANDOFF.md` | ○ (approved, not started) |
| Whole-database encryption | A | SQLCipher via Room `SupportOpenHelperFactory`, key wrapped by Keystore | ○ (field-level for notes only) |
| Biometric app lock | A | `BiometricPrompt` | ◐ (history only) |
| Encrypted backups + recovery key | A | Tink AES-GCM; key from a user passphrase (Argon2id) or a printed recovery key | ○ (plain JSON file backup) |
| Backup versioning + restore preview | A | Keep N snapshots; show counts before merge | ○ |
| Secure deletion | P | Delete rows, `VACUUM`, delete cipher key (crypto-shredding). Flash storage makes overwrite-based "secure erase" unreliable; crypto-shredding is the honest method | ○ |
| Privacy & permission dashboard | A | — | ✅ (permissions page) / ◐ (no data inventory) |
| Retention controls (auto-delete notes/archive after N months) | A | WorkManager | ○ |

### The five differentiators — validation

| Idea | Feasible? | User demand evidence | Verdict |
|---|---|---|---|
| **1. Personal Communication OS** (one private history across channels) | **Partial.** Cellular calls: yes. Third-party VoIP calls appear in the system call log only when the app writes them (Android 17 per-app VoIP call-log integration helps). SMS needs the SMS role (that's Kove). WhatsApp/Signal messages: only through notification access, which Play treats as sensitive and users distrust | Strong for "who did I last talk to and about what"; weak for reading other apps' messages | **Build the call+notes+reminders timeline (A). Add Kove SMS via the signed provider (G3 in HANDOFF). Do not read other apps' notifications.** |
| **2. Relationship intelligence** | Yes, all local | Keep-in-touch and best-time already used | **Build:** tags, cadence goals, timeline, "drifting" nudges. Strict opt-in, no scoring of people shown to anyone else |
| **3. Private Trust Engine** (learns from own decisions) | Yes | Spam is the #1 reason people change dialers in India | **Build first.** Suggest-only learning; every suggestion explains its evidence |
| **4. AI Call Companion** | Yes before and after the call; **no** during the call (no audio) | Notes + follow-ups already used | **Extend:** in-call quick note, commitment tracking, pre-call brief on the pill. Never claim it "listened" |
| **5. Life Calling Intelligence** | Yes | Wrapped is shareable; weekly digest is common in fitness/banking apps | **Build lightly:** monthly digest notification (opt-in), goals. Avoid gamification and guilt |

---

## G. Open-source reuse recommendations

Only permissive licences. GPL projects remain study-only under the clean-room rule in
`docs/foundation/02-licence-matrix.md`. Verify each licence file at the exact version before adding.

| Need | Library | Licence | Recommendation |
|---|---|---|---|
| Whole-DB encryption | **SQLCipher for Android** (`net.zetetic:sqlcipher-android`) | BSD-style (Zetetic community licence) | **Adopt** for Room via `SupportOpenHelperFactory`; key random 256-bit, wrapped by an Android Keystore AES key. ~3–4 MB per ABI; measure cold start |
| Backup encryption, recovery keys | **Google Tink** (`com.google.crypto.tink:tink-android`) | Apache-2.0 | **Adopt** for AEAD (AES-256-GCM) and streaming AEAD for large backups. Pair with Argon2id (via `argon2kt`, MIT) or PBKDF2-HMAC-SHA256 (platform) for passphrases |
| Startup performance | **AndroidX Baseline Profile + Macrobenchmark + ProfileInstaller** | Apache-2.0 | **Adopt now.** None present today. Typically 20–30 % faster cold start for Compose apps |
| Jank monitoring | **AndroidX JankStats** | Apache-2.0 | **Adopt** (local only; also drives the glass downgrade planned in foundation R6) |
| Screenshot regression | **Roborazzi** | Apache-2.0 | **Adopt.** The project already renders Play screenshots with Robolectric; turn that into per-screen light/dark/200 % font baselines |
| Accessibility checks in tests | **Accessibility Test Framework for Android** (via Espresso/Robolectric `AccessibilityChecks`) | Apache-2.0 | **Adopt** in Robolectric UI tests |
| Adaptive layouts | **Compose Material3 Adaptive** (`material3-adaptive`, `adaptive-navigation-suite`, `adaptive-layout`) | Apache-2.0 | **Adopt** for list-detail on tablets/foldables and a navigation rail in landscape |
| Widgets | **Jetpack Glance** | Apache-2.0 | **Optional**; RemoteViews works. Move only when adding sizes (2×2 missed calls, 4×1 favourites) |
| Drag-reorder favourites | **Calvin-LL/Reorderable** | Apache-2.0 | **Optional**; current reorder works. Adopt if drag feel is poor on device |
| Offline speech for shared recordings | **sherpa-onnx** (k2-fsa) | Apache-2.0 | **Spike**: on-device ASR + speaker diarisation; improves who-said-what and works below Android 13. Models 30–200 MB, download on demand |
| Alternative ASR | **whisper.cpp** | MIT | **Spike** (heavier; better multilingual) |
| Offline ASR (lighter) | **Vosk** | Apache-2.0 | Fallback option for low-end devices |
| On-device LLM runtime | **LiteRT-LM** (already used) / MediaPipe LLM Inference | Apache-2.0 | **Keep** LiteRT-LM; keep Gemini Nano engine behind `OnDeviceAi` |
| Phone metadata | **libphonenumber** + `carrier` + `geocoder` modules | Apache-2.0 | **Keep**; consider the `carrier` module for "first call from this operator" signals (offline) |
| Transliteration for Indic T9 | **ICU4J `Transliterator`** (platform `android.icu.text.Transliterator`, API 29+) | Unicode/ICU licence (permissive) | **Adopt (platform, zero size)** to map Devanagari/Tamil/Bengali names to Latin for T9 |
| Charts | Hand-rolled Canvas (current) | — | **Keep.** No chart library needed; current bars are light |
| Telecom reference | OpenDialer, AOSP Dialer | Apache-2.0 | Keep following upstream fixes (foundation R7) |

**Do not adopt:** Lottie for core UI (size, motion noise), Firebase Analytics/Crashlytics (privacy
position), any ad/attribution SDK, Accompanist (deprecated), GPL dialers' code.
