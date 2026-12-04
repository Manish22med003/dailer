# GIT DAILER evolution, 2027–2037: audit and consolidated specification

**Status: audit phase complete, awaiting owner approval. No source code was changed.**
Date: 2026-12-04. Baseline: commit `9ef0a56` (Release 1.0.0 (3), 232 unit tests, lint clean,
device validation still outstanding per `docs/TESTING.md`).

This folder builds on `docs/foundation/` (research, licences, Vision 2036, feature register,
architecture, standards, roadmap, design language). Those documents remain valid. Nothing here asks
to redesign the app: the four-tab navigation, glass pill, Inter typography, calm grey and white
surfaces, keypad behaviour and privacy-first stance all stay.

## Deliverables

| Brief item | Where |
|---|---|
| A. Existing UI audit | [01-audit.md](01-audit.md) §A |
| B. Feature implementation audit | [01-audit.md](01-audit.md) §B |
| C. Screen-by-screen recommendations | [02-screen-recommendations.md](02-screen-recommendations.md) |
| D. Missing feature discovery | [05-discovery-backlog-roadmap.md](05-discovery-backlog-roadmap.md) §D |
| E. Competitor benchmarking | [04-benchmark-feasibility-oss.md](04-benchmark-feasibility-oss.md) §E |
| F. Android API feasibility matrix | [04-benchmark-feasibility-oss.md](04-benchmark-feasibility-oss.md) §F |
| G. Open-source reuse with licences | [04-benchmark-feasibility-oss.md](04-benchmark-feasibility-oss.md) §G |
| H. Prioritised backlog | [05-discovery-backlog-roadmap.md](05-discovery-backlog-roadmap.md) §H |
| I. Design system recommendations | [03-design-system.md](03-design-system.md) |
| J. Performance and accessibility audit | [01-audit.md](01-audit.md) §J |
| K. 2027–2037 roadmap | [05-discovery-backlog-roadmap.md](05-discovery-backlog-roadmap.md) §K |
| L. Consolidated specification | this file, below |

---

## L. Consolidated GIT DAILER specification

### L.1 Product definition
Git Dailer is a private, local-first default phone app for Android 10+ that makes reaching the
right person, knowing who is calling, staying safe and remembering what matters effortless. It is a
complete dialer with every AI, network and cloud feature switched off. Intelligence is on the device,
explainable and optional. It never fakes a capability the platform does not give it.

### L.2 What is preserved (identity contract)
1. Four destinations in the floating glass pill: Favourites · Recents · Contacts · Keypad.
2. Keypad behaviour: press-on-down, T9 card rising from the keys, long-press actions, SIM chip, backspace.
3. Visual identity: Inter, grey background with white grouped cards, OLED-black dark theme, glass
   only over scrolling content, deterministic avatar gradients, springs with reduced-motion fallbacks.
4. Row tap in Recents = call back; tap on a favourite = call.
5. Local-only protection that never blocks on heuristics; emergency calls bypass everything.
6. Every AI output labelled; every feature works with AI off.

### L.3 What changes (summary of approved-if-you-agree changes)

| Area | Change | Reference |
|---|---|---|
| Reliability | In-call SIM picker; disconnect reasons; "Try with SIM 2"; silenced calls stay dark; ring-time work off the main thread | 01 summary, 02 §5–6, 05 E0 |
| Privacy | No notes on lock screen; no plaintext note snapshots; protected missed-call receiver; archive cleared with history; then encrypted backups with recovery key, SQLCipher, retention, Privacy dashboard | 01 §B.5, 05 E0/E2 |
| Visual | Accent darkened to `#15803D` (AA), white switch thumbs, tertiary text fix, accent only for calls/selection, one icon style, type one step larger, shape/spacing tokens | 03 |
| Interaction | Undo instead of silent destruction; swipe actions; long-press redial; predictive keypad suggestions; contact page keeps Call when collapsed; slide-to-answer on the lock screen only | 02 |
| Accessibility | Switch semantics, 48 dp targets, no fixed text heights, chart values, long-press labels, a11y checks in tests | 01 §J.2 |
| Performance | Baseline profile, benchmarks, JankStats, no infinite pill animations, debounced observers, no backup work at cold start | 01 §J.1 |
| Reach | Hindi then 7 Indian languages, Indic T9, adaptive layouts, PiP, launcher shortcuts | 05 |
| Differentiators | Private Trust Engine v2, relationship layer, AI Call Companion, monthly digest | 04 §F (validation), 05 E2 |

### L.4 Definition of done (applies to every backlog item)
1. Unit tests for logic; Robolectric UI test for the screen state; Roborazzi baselines in light,
   dark and font scales 1.0/1.3/2.0 for visual changes.
2. Accessibility Test Framework checks pass; TalkBack walkthrough recorded in the PR.
3. No regression in the tap count of the screen's main job (02 §0).
4. Verified on at least one physical device for anything touching Telecom, audio, notifications or
   OEM behaviour; the device and Android version are written in the PR. **Until then the item is
   "implemented, not device-verified", never "done".**
5. Feature completion matrix (§L.5) updated in the same PR. Mock or placeholder UI is never marked done.

### L.5 Feature completion matrix (starting state)

The current state of every feature is in `01-audit.md` §B (✅ / ◐ / ○). During implementation,
each E-item in `05` §H gets a row here: `Planned → In progress → Implemented (tests) → Device-verified`.

| ID | Item | State |
|---|---|---|
| E0-1 … E0-11 | Trust fixes | Planned |
| E1-1 … E1-15 | Polish and quick wins | Planned |
| E2-1 … E2-12 | 2027 differentiators | Planned |

### L.6 Implementation rules (from the brief)
Incremental, one screen or one concern per pull request; existing architecture kept (feature modules,
pure-Kotlin `telecom/core` and `domain/protection`, Hilt, Room migrations without destructive
fallback); no new dependency without a licence check against `docs/foundation/02-licence-matrix.md`;
backward compatible with minSdk 29; every meaningful change documented in `docs/HANDOFF.md`.

---

## Decisions needed from the owner before implementation

1. **Approve the E0 trust fixes as a 1.0.x update** (they include two privacy issues and one dual-SIM
   calling defect). The cancelled versionCode 4 could carry them together with the privacy-policy link.
2. **Accent change** from `#16A34A` to `#15803D` in light theme (slightly deeper green; the call button
   keeps today's green). Alternative: keep the colour and accept AA failures for green text.
3. **Remove the animated voice wave** from the ongoing-call pill (it doesn't reflect real audio).
4. **"Include private notes in backups"**: default off (more private) or on (today's behaviour)?
5. **Language order** after Hindi.
6. Which E2 differentiator to lead 2.0 with (recommendation: Private Trust Engine v2 + encrypted backup).
