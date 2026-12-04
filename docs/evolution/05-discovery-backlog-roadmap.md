# 05 — Missing-feature discovery (D), prioritised backlog (H), 2027–2037 roadmap (K)

Audit phase. No source code was changed. Feasibility classes (A/P/G/X) come from
`04-benchmark-feasibility-oss.md` §F. The foundation register (`docs/foundation/04-feature-register.md`)
remains the source of truth for P0–P3 features already specified; this backlog adds the **evolution**
items and the defects found in this audit, and supersedes nothing without approval.

---

## D. Missing-feature discovery

Beyond the brief's mandatory list, the audit found these gaps (user value × feasibility):

| # | Gap | Who it helps | Class | Notes |
|---|---|---|---|---|
| D1 | **Indian languages + Indic T9** (Hindi first; then Bengali, Marathi, Telugu, Tamil, Gujarati, Kannada, Malayalam) | The core market | A | UI strings + T9 over transliterated names via platform ICU `Transliterator` (zero size) |
| D2 | **SIM picker for Telecom-requested choice** | Every dual-SIM user calling from other apps | A | Defect #1 in 01 |
| D3 | **Undo everywhere** | Everyone | A | One `UndoHost` component |
| D4 | **"Why was this call blocked/silenced?" log** | Users who miss real calls | A | Persist verdict + reasons 30 days (encrypted); show in call details |
| D5 | **Missed-call digest** when several calls were silenced during quiet hours ("3 calls silenced, 1 from a contact") | Quiet-hours users | A | One morning notification |
| D6 | **Launcher shortcuts** (long-press icon: top 3 people, "Missed calls", "New contact") | Everyone | A | `ShortcutManagerCompat` |
| D7 | **Open-to setting** (Keypad/Recents/Favourites/Last used) | Habit differences | A | Keeps default unchanged |
| D8 | **Call reason / "calling about"** for outgoing calls: optional one-line subject saved as a note and shown on the pill | Business users | A | Local only (no network delivery to the callee; RCS call composer is not available to third-party apps) |
| D9 | **Unknown-number context**: carrier/region line from offline metadata ("Mobile · Karnataka · Jio") | Everyone | A | libphonenumber geocoder + carrier modules (offline) |
| D10 | **Business hours awareness** for saved businesses ("Closed now, opens 9:00") | Everyone | A (manual) | From a user-entered field in the contact; no lookups |
| D11 | **Do-not-disturb aware ringing for favourites** (break through DND with the user's consent) | Families | P | Uses system DND priority-contacts settings; we deep-link, not override |
| D12 | **Accessibility: RTT** | Deaf/hard-of-hearing | P | Carrier-dependent; foundation P2-15 |
| D13 | **Voice commands inside the app** ("Call Asha on SIM 2") | Drivers, accessibility | A | On-device `SpeechRecognizer`; foundation P2-11 |
| D14 | **Data retention controls + crypto-shred** | Privacy | A | — |
| D15 | **Per-SIM identity** (work SIM: separate quick replies, work hours, auto-silence outside hours) | Dual-SIM professionals | A | Extends SIM-by-group |
| D16 | **Emergency information card** (ICE contacts, medical notes shown from lock screen if the user opts in) | Safety | A | Mirrors system emergency info; links to it where present |

---

## H. Prioritised feature backlog

Priority: **E0** = fix before or with the next release (defects, privacy) · **E1** = next two
releases (high value, low risk) · **E2** = 2027 differentiators · **E3** = later / research.
Effort: S ≤ 2 days · M ≤ 1 week · L ≤ 3 weeks · XL > 3 weeks. Every item needs tests and a device
check before it can be marked done (see §L.4 of `00-README.md`).

### E0 — Defects and privacy (ship as 1.0.x)

| ID | Item | Effort | Acceptance |
|---|---|---|---|
| E0-1 | In-call SIM picker for `SELECT_PHONE_ACCOUNT` → `phoneAccountSelected()` | M | ACTION_CALL from Contacts on a dual-SIM "ask" phone connects on the chosen SIM |
| E0-2 | Hide notes/AI brief on the ringing screen while the keyguard is locked | S | Locked: no note text visible; unlocked: unchanged |
| E0-3 | Stop the plaintext snapshot: write it only when Google backup is on, only when data changed, never on Telecom-triggered starts; exclude notes unless the user opts in ("Include private notes in backup") | M | No `snapshot.json` with notes unless opted in; no snapshot work on InCallService cold start |
| E0-4 | Protect `MissedCallReceiver` (restrict to Telecom's broadcast permission — verify the exact permission against AOSP Telecom before shipping) and make notification "Call back" open the app with the number for non-contacts | S | A third-party app can no longer trigger the notification |
| E0-5 | Accent and switch tokens (03 §1.2) + contrast unit test | S | All accents ≥ 4.5:1; white thumbs |
| E0-6 | `ToggleRow` semantics + 2-line titles | S | TalkBack says "switch, on"; no truncated titles at 1.0 font scale |
| E0-7 | Disconnect reasons in plain language | S | Each `DisconnectCause` code maps to a sentence |
| E0-8 | "Clear call history" also clears the archive (with a checkbox, default on) | S | Archive count 0 after clear |
| E0-9 | Silenced calls don't light the screen | S | Device checklist item 6 extended |
| E0-10 | Restore is idempotent (dedupe notes/reminders by content + timestamp) | S | Restoring twice yields the same data |
| E0-11 | Move ring-time AI reply generation to on-demand; photo decode and emergency check off main thread | M | No CPU spike > 200 ms on the main thread during ring (systrace) |

### E1 — Polish and quick wins (1.1–1.2)

| ID | Item | Effort |
|---|---|---|
| E1-1 | `UndoHost` + optimistic delete/block/remove across all screens | M |
| E1-2 | Recents header (Stats + overflow), actions in collapsed bar, call-back strip de-duplication | S |
| E1-3 | Swipe actions + TalkBack custom actions on Recents and Contacts | M |
| E1-4 | Contact profile: opaque collapsed bar with Call, 4-capsule action bar, primary-number resolver, tappable recent calls | M |
| E1-5 | Typography step-up + senior mode as layout (03 §2) with Roborazzi baselines at 1.0/1.3/2.0 | M |
| E1-6 | Icon set unification; tokenised pill/Wrapped/settings colours | S |
| E1-7 | Replace pill animations with a still indicator | S |
| E1-8 | Keypad: predictive suggestions when empty, long-press Call = redial, Create/Add-to-existing/Message actions | M |
| E1-9 | Tab state preservation (`SaveableStateHolder`) + open-to setting | S |
| E1-10 | Baseline profile + macrobenchmarks + JankStats; fix P2–P11 from 01 §J.1 | L |
| E1-11 | Hindi localisation + string-resource sweep (all hard-coded strings) | L |
| E1-12 | Indic T9 via ICU transliteration | M |
| E1-13 | Launcher shortcuts; widget names with last initial | S |
| E1-14 | Accessibility sweep: targets, fixed heights, chart values, labels (01 §J.2) | M |
| E1-15 | Locked-screen slide-to-answer + 500 ms touch guard + entrance motion | M |

### E2 — 2027 differentiators

| ID | Item | Differentiator | Effort |
|---|---|---|---|
| E2-1 | **Private Trust Engine v2**: verdict log with all reasons (D4), learn from "not spam"/allow/block/decline-fast/never-answered to *suggest* rules, explainable scorer features, weekly "protection report" | 3 | L |
| E2-2 | **Encrypted backup v2**: Tink AES-GCM, passphrase (Argon2id) or 24-word recovery key, versioned snapshots (keep 5), restore preview with counts, Drive + file | J | L |
| E2-3 | **Whole-database encryption** (SQLCipher, Keystore-wrapped key), data retention controls, crypto-shred on erase, Privacy dashboard | J | L |
| E2-4 | **Relationship layer**: tags (Family/Friends/Work/Business + custom), cadence goals ("weekly with Mum"), drifting nudges, contact timeline | 2 | L |
| E2-5 | **AI Call Companion**: in-call Note control, pre-call brief on the pill and on long-press of a favourite, commitment tracking ("You promised to send the quote — due Fri") | 4 | M |
| E2-6 | **Dual-SIM resilience**: "Try with SIM 2" after failure, per-SIM identity (D15), SIM health hints (no service / roaming) on the keypad chip | A | M |
| E2-7 | **Picture-in-picture call window** | B | M |
| E2-8 | **Adaptive layouts**: landscape keypad, navigation rail, list-detail on tablets/foldables, table-top posture in-call | D | L |
| E2-9 | **Monthly digest** (opt-in notification) and personal communication goals | 5 | S |
| E2-10 | More Indian languages (7) | — | L |
| E2-11 | **Minutes v2**: on-device diarisation (sherpa-onnx spike), works below Android 13, multilingual | E | L |
| E2-12 | Kove integration (shared model, shared rules, SMS on the timeline) — already approved for after both launches (HANDOFF G1–G3, G6) | 1 | L |

### E3 — Later / research

| ID | Item | Gate |
|---|---|---|
| E3-1 | Community reputation (k-anonymous hash-prefix), Protect tier | Backend, moderation, legal; foundation R5 |
| E3-2 | Web companion (v1.1 plan: E2E-encrypted history via Drive, call from browser) | Owner approved after 1.0 is live; schedule after E2-2 so it reuses the backup crypto |
| E3-3 | VoIP via `core-telecom` with our own audio stack (enables real in-call AI on *our* calls only) | Server + cost |
| E3-4 | Call-audio AI for cellular calls | Platform/OEM access (class G/X today) |
| E3-5 | Verified business identity / credential exchange (eIDAS wallets, branded calling) | Standards maturity |
| E3-6 | Personal Communication OS across other apps' messages | Rejected while it would require notification access (privacy, Play policy) |

---

## K. 2027–2037 product roadmap

Horizons, not promises; reassessed every 6 months against the foundation decision framework
(`03-product-vision-2036.md` §5). Each release is shippable on its own and must pass the device
matrix before Play rollout.

| When | Release theme | Contents | Exit criteria |
|---|---|---|---|
| **Dec 2026 – Jan 2027** | **1.0.x Trust fixes** | E0-1 … E0-11 | Device checklist rows 2, 3, 6, 10 pass on OnePlus + Samsung + Pixel; no plaintext notes outside the DB |
| **Q1 2027** | **1.1 Refined** (screen-by-screen polish) | E1-1 … E1-9, E1-13 – E1-15; one screen per PR in the order Keypad → Recents → Favourites → Contacts → Incoming → Active call → Contact profile → Settings | Roborazzi baselines light/dark × 3 font scales; TalkBack pass; no regression in tap counts (§0 gates in 02) |
| **Q2 2027** | **1.2 Fast & local** | E1-10 (performance), E1-11/12 (Hindi + Indic T9) | Cold start p50 < 400 ms (mid-range), 0 jank frames > 32 ms in Recents scroll benchmark |
| **H2 2027** | **2.0 Private intelligence** | E2-1 Trust Engine v2, E2-2/E2-3 encryption & privacy dashboard, E2-5 AI Companion, E2-6 dual-SIM resilience, E2-7 PiP | Every AI/trust suggestion explainable; backup restore drill passes on a second device |
| **2028** | **2.x Relationships & reach** | E2-4 relationship layer, E2-8 adaptive layouts, E2-9 digest, E2-10 languages, E2-11 minutes v2, E2-12 Kove, E3-2 web companion | Retention and crash-free targets from foundation §6 before any paid tier changes |
| **2029–2030** | **Protect & companion devices** | E3-1 community reputation (if funded), Wear/Auto polish, tablet companion, on-device LLM upgrades as mid-range NPUs mature | Privacy review of the protocol by an external party |
| **2031–2033** | **Connected identity** | Verified business/credential cards (E3-5), RCS/branded-calling display where platform APIs open, encrypted multi-device sync | Standards and platform APIs available to third-party dialers |
| **2034–2037** | **Adaptive communication** | Proactive assistance under explicit user control; new voice interfaces; call-audio AI **only** if a sanctioned platform/OEM path exists, with consent announcements; our own VoIP (E3-3) if commercially justified | Platform policy; never simulate a human on a call |

### Things that will not be built (unless the platform changes)
- Recording or transcribing cellular calls through accessibility or root tricks.
- Uploading the user's address book for caller ID.
- Ads, trackers, selling or sharing communication data.
- Automatic redial on another SIM without the user confirming.
