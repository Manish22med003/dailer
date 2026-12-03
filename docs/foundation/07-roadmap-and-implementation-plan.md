# 07 — Ten-Year Roadmap, Implementation Plan, Risks

## 1. Strategic roadmap (horizons, reassessed every 6 months)

| Horizon | Theme | Committed outcomes | Gated on |
|---|---|---|---|
| **2026–2027** | Establish excellence | All P0 plus most P1 features: premium dialer, contacts, recents, reliable calling, dual-SIM excellence, T9, local protection, accessibility, brand | Device-matrix sign-off |
| **2028–2029** | Intelligent communication | P2: natural-language search, reminders and follow-ups, missed-call priority, dashboard, memory (opt-in), voice navigation, on-device LLM enhancement; Protect tier with community reputation (P3-06 → P1) | On-device model availability on mid-range; funding for backend |
| **2030–2031** | Personal communication assistant | Richer on-device assistance, adaptive accessibility, cross-device (Wear/Auto polish, tablet companion), encrypted sync | Platform continuity APIs |
| **2032–2033** | Connected platform | Verified identity (business, credentials), interoperability with new standards | Standards maturity |
| **2034–2036** | Adaptive experience | Proactive assistance under user control; new voice interfaces; call-audio AI **only if** platform or OEM access exists, with consent announcements | Platform policy |

These are horizons, not promises. A feature moves into a release only after it passes the decision
framework (`03-product-vision-2036.md` §5).

## 2. Implementation plan: incremental, always shippable

Each milestone ends with a green build, passing tests, and an app that is **usable as a dialer
from M2 onward**.

| Milestone | Scope | Exit criteria |
|---|---|---|
| **M0 — Foundation** | Project skeleton (modules, convention plugins, version catalog), CI script, design-system v1 (tokens, type, glass surfaces, keypad, avatars, list rows, nav pill), app shell with 4 tabs (Favourites · Recents · Contacts · Keypad), onboarding (role and permissions with every degraded state), settings skeleton (appearance), licence screen, `THIRD_PARTY.md` | `assembleDebug` and `testDebugUnitTest` green; screenshots light and dark |
| **M1 — Dial & place calls** | Keypad (all long-press actions, formatting, tones, haptics), SmartDial import + index + ranking, `CallPlacer` + SIM registry + SIM sheet + per-contact SIM preference, intents (`DIAL`/`VIEW tel:`/`CALL`), emergency short-circuit | Unit coverage on SmartDial, SIM resolution, placement; Robolectric keypad tests |
| **M2 — Real calling** | Telecom import and hardening: InCallService, CallStateStore, notifications (incoming FSI, ongoing, missed), InCallActivity (all controls, route picker, DTMF keypad, hold, add call, swap, merge, conference sheet, call waiting), proximity, decline with SMS | State-machine tests; Robolectric in-call UI; **device checklist on ≥1 phone (requires your hardware)** |
| **M3 — History & contacts** | Recents (grouping, paging, filters, swipe, missed strip), call details, contacts list (A–Z, search), contact details, editor (create/edit/delete), favourites, blocking from anywhere, voicemail | Grouping golden tests; provider-fake tests; perf benchmarks |
| **M4 — Differentiators** | Protection engine and screening service, user rules, roaming/international warnings, duplicate merge, notes (system + private encrypted), vCard, groups, app backup/restore, senior mode, high contrast, reduced motion, haptics settings, accent colours, adaptive tablet layout, birthday reminders | Rule-engine truth tables; backup round-trips; screenshot matrix |
| **M5 — Release candidate** | Baseline profiles, R8 rules, accessibility audit, security review, signed AAB/APK pipeline, docs (build, install, privacy policy draft, Play data-safety answers) | Release build passes all automated gates; manual matrix outstanding items listed honestly |
| **M6+ — Intelligence (P2)** | NL search (rule engine), reminders and follow-ups, dashboard, memory with inventory screen, voice search, optional Gemini Nano engine | Golden query suite; never-fabricate tests |

## 3. Known risks and unresolved issues

| # | Risk | Impact | Mitigation / status |
|---|---|---|---|
| R1 | **No real-device or emulator testing in the cloud dev environment** (no KVM, no SIM) | Calling flows can't be proven here | JVM tests here; device checklist must run on your hardware or a device lab before any production claim. **Open.** |
| R2 | Call-audio AI features (captions, transcription, translation, AI screening, summaries) are impossible for a Play-distributed third-party dialer | Vision gap vs. Google/Samsung/Apple | Classified P3; SPI reserved; OEM partnership is the only near-term path. **Product decision accepted.** |
| R3 | OEM fragmentation (handle↔subscription mapping, background killing, BT endpoint misreporting) | Wrong SIM, missed incoming UI | Device matrix, defensive fallbacks, telemetry-free diagnostics export |
| R4 | Play policy review for call-log and phone permissions | Rejection delays | Only request permissions that the default-dialer role permits; clear in-app disclosures; data-safety form accurate |
| R5 | Community spam intelligence needs a backend, moderation and legal process | Protection weaker than Truecaller for unseen numbers | Honest local engine first; design privacy-preserving protocol; build when funded |
| R6 | Glass effects cost GPU on low-end devices | Jank | Tiered rendering (lens ≥33, blur ≥31, scrim below) plus automatic downgrade when JankStats detects sustained jank |
| R7 | Imported OpenDialer code is early-stage (v0.3.x) | Latent bugs | Import only well-scoped files with tests; add our own tests before integration; track upstream fixes |
| R8 | ML Kit GenAI API is alpha and vendor-specific | Churn | Behind SPI, opt-in, never required |
| R9 | Libphonenumber size (~2 MB with geocoder) | APK size | App Bundle; evaluate dropping geocoder data for unused regions |
| R10 | Brand and package name undecided | Package id is permanent after Play publication | **Decision needed (D1)** |
| R11 | Release signing keys | Can't produce a Play-uploadable signed AAB without your upload key | Pipeline supports a key via environment variables; we generate an unsigned AAB plus a debug-signed APK until you provide one |
