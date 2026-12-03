# 03 — Product Vision 2036, Competitive Analysis, Technology Forecast, Business Model

Working name in these documents: **"the app"** (branding is an open decision — see `README.md`).

---

## 1. The vision in one paragraph

People want to **reach the right person, know who is calling, communicate safely, remember what
matters, and do all of it without effort.** The app is the most beautiful, fastest and most
trustworthy way to do that on Android. It is an excellent dialer with every network, AI and cloud
feature switched off. Intelligence is quiet and local by default. It is never a dependency for
placing or answering a call, and it never invents facts about people.

### North-star qualities (in priority order when they conflict)

1. **Reliable.** Calling works every time the device and network can support it.
2. **Private.** Communication data stays on the device unless the user explicitly sends it elsewhere.
3. **Beautiful.** A calm, premium, timeless interface with its own identity, not an iOS copy.
4. **Intelligent.** It reduces work quietly and asks when unsure.
5. **Future-ready.** A modular architecture that absorbs new platform capabilities without a rewrite.

---

## 2. The constraint that shapes the strategy

A third-party Android app that holds the **default dialer role** has broad, legitimate access to:
placing and controlling calls (Telecom / `InCallService`), the call log, contacts, the system block
list, call screening (`CallScreeningService`), SIM/subscription info, the caller's STIR/SHAKEN
verification status (API 30+), audio *routing* and DTMF.

It does **not** get the **audio content of cellular calls.** Capturing voice-call audio requires
`CAPTURE_AUDIO_OUTPUT`, a signature/privileged permission available only to pre-installed system
apps. Since Android 9, Google has closed the workarounds, and Play policy forbids the Accessibility
API for call audio.
Google Phone's Call Screen, Call Notes and Scam Detection, and Samsung's Live Translate, work
because they ship as privileged system apps.

**Consequence:** live captions, call transcription, real-time translation, AI call screening that
*talks to the caller*, and call summaries are **not implementable** in a Play-distributed
third-party dialer today. We will not fake them. We design interfaces so they can light up if:
(a) the platform opens a sanctioned API, (b) we partner with an OEM for a privileged build, or
(c) the call is VoIP and our own (future) audio stack.

Our differentiation therefore comes from what we *can* do better than anyone: experience, speed,
metadata intelligence, protection, dual-SIM, accessibility and trust.

---

## 3. Competitive analysis

| Product | Strengths | Weaknesses | What we take as a lesson |
|---|---|---|---|
| **Google Phone** (Pixel/most OEMs) | Call Screen, Hold for Me, Direct My Call, on-device scam detection, Verified Calls, spam via Google | Generic Material layout, cluttered with Google features, cloud spam lookups, weak T9 in many locales, privileged-only AI | Protection and screening are what people value most. Match their *visible* quality with what third-party APIs allow. |
| **Samsung Phone** | Live Translate, Bixby Text Call, Smart Call (Hiya), call recording (regional), solid dual-SIM | Heavy One UI chrome, ads-adjacent partner services, Samsung-only | Dual-SIM polish matters in markets like India and SE Asia. |
| **Apple Phone (iOS 18–26)** | Typography, calm hierarchy, unified layout, Live Voicemail, call screening, call recording with announced consent, Live Translation | Not on Android; limited T9 and dialing power-features | Visual discipline and consent-announced AI are the bar to beat in feel. |
| **OnePlus ODialer** | Practical layout, strong T9, good dual-SIM, recording (regional), clean | Brand-locked, inconsistent across OxygenOS/ColorOS versions | Practical power-features (T9, SIM per contact) win daily-use loyalty. |
| **Truecaller** | Massive caller-ID database | Built by uploading users' address books; ads; privacy controversies | **Anti-pattern.** Our protection must never require uploading contact books. |
| **Fossify Phone / NovaDial** | FOSS, private, feature-complete basics | Utilitarian XML UI; GPL; NovaDial's call recording relies on Shizuku/ADB tricks | Proves demand for private dialers; shows OEM pitfalls (see research report). |
| **OpenDialer** | Modern Compose, modular, Apache-2.0, solid Telecom layer | Early-stage (v0.3.4), Material look, minimal tests, Firebase telemetry | Our engineering starting point for Telecom code (see reuse map). |
| **Rivo** | Polished Compose UI, Play-distributed | Proprietary; no source available | UX benchmark only. |

**Positioning:** *Truecaller-level protection without uploading your contacts, ODialer-level
practicality, and Apple-level calm, on any Android 10+ phone.*

---

## 4. Ten-year technology forecast (2026 → 2036)

Classification: **A** = available now to a third-party dialer · **D** = exists but in development,
limited or gated · **C** = credible future opportunity · **S** = speculative (do not build).

| Area | Today (Dec 2026) | Class for us | Forecast & our stance |
|---|---|---|---|
| Telecom framework | `InCallService`, `CallEndpoint` API (34+), `CallScreeningService`, `BlockedNumberContract`, RoleManager | **A** | Stable core; yearly incremental changes (for example Android 17 per-app VoIP call-log controls). Track each release; keep a Telecom adapter layer. |
| On-device LLM | Gemini Nano via ML Kit GenAI Prompt API (alpha; flagship devices only; foreground-only; rate-limited); LiteRT for custom models | **D** | Treat as optional accelerator behind an `IntelligenceEngine` interface; deterministic fallback always present. Broad mid-range availability is plausible by 2028–2030 (C). |
| Natural-language search over local data | Deterministic parsers plus small on-device models | **A** (rules) / **D** (LLM) | Ship a rule-based interpreter first ("missed calls from Priya last week"). Upgrade with an on-device LLM where available. |
| Speech recognition (user's own voice, outside calls) | `SpeechRecognizer` on-device (API 31+) | **A** | Voice navigation ("call Mum on work SIM") is feasible now. |
| Call-audio AI (captions, translation, summaries, screening conversation) | Privileged only | **D/C** | Not feasible on Play today. Interface reserved. Revisit each Android release, or via an OEM partnership. |
| Caller verification | STIR/SHAKEN status via `Call.Details#getCallerNumberVerificationStatus` (API 30+); carrier-dependent (strong in US, weak elsewhere); Branded Calling / RCS Verified Business (carrier/Google programs) | **A** (STIR) / **D** (branded) | Show "verified by network" honestly when present; never claim verification otherwise. |
| Scam/fraud prevention | Local heuristics, user rules, privacy-preserving reputation lookups (k-anonymous hash-prefix, like Safe Browsing) | **A** (local) / **C** (community service) | Local engine in v1. Community reputation needs a backend: design the protocol now, build it after product-market fit. |
| Privacy-preserving ML | Federated learning, differential privacy, private set membership | **C** | Use for aggregate spam signals later; do not depend on it. |
| RCS / messaging interop | No public third-party RCS API on Android; messaging handled by the SMS/RCS role app | **D** | Hand off to the default messaging app via intents. No fake integration. |
| Satellite | Android 15+ system-level satellite SMS (carrier/OEM); no third-party calling API | **S → C** | Show system connectivity state only if an API is exposed. Do not build. |
| Cross-device | Wear OS Telecom integration (automatic for system calls); Android Auto shows default dialer calls via Telecom; tablets via adaptive layouts; Cross-Device SDK (developer preview, uncertain) | **A** (Auto/Wear via Telecom, tablets) / **D** (continuity) | Ensure correct Telecom behaviour so Auto/Wear work; adaptive layouts; companion apps later. |
| Digital identity | Passkeys/Credential Manager; verifiable credentials (EU eIDAS 2.0 wallets ~2026–2027) | **C** | Possible future "verified business card" exchange. Research only. |
| Accessibility | TalkBack, font scaling to 200% (Android 14+), Live Caption (system, not available to us for calls), switch access, hearing-aid routing via `CallEndpoint` | **A** | Make first-class: senior mode, large keypad, high contrast, reduced motion. |
| AI agents acting on your behalf | Assistants (Gemini) can trigger `ACTION_CALL`/`DIAL` intents | **A** (as intent target) / **S** (autonomous calling agents) | Be an excellent intent target and expose App Actions/shortcuts. Never simulate a human on calls. |

---

## 5. Differentiation strategy

We compete on **depth in ten things**, not breadth:

1. **Calm, premium design** with its own identity (glass used with restraint, editorial
   typography, consistent motion).
2. **Fastest search on Android**: T9 + fuzzy + transliteration-aware matching in under 16 ms
   on 5,000 contacts, fully offline.
3. **Honest protection**: local rules, STIR/SHAKEN status, the system block list, pattern
   heuristics. Clear about evidence ("Unknown number, first call, not in contacts"), never alarmist.
4. **Quiet intelligence**: local natural-language search, callback reminders and missed-call
   priority, with every inference explainable ("Suggested because you call Rahul most Mondays").
5. **Best dual-SIM experience**: per-contact SIM, last-used memory, work/personal separation,
   roaming and international-call warnings.
6. **Privacy you can verify**: the v1 binary does not request `INTERNET` at all.
7. **Universal contact organisation**: groups, notes, private contacts, duplicate merge, vCard
   portability.
8. **Accessibility leadership**: senior mode, large keypad, voice navigation, full TalkBack.
9. **Consistency**: one design system across phones, foldables and tablets, on Android 10–17+.
10. **Personalisation without clutter**: accent colours, keypad style and haptics, under one
    "Appearance" page.

### Product decision framework (applied to every feature in `04-feature-register.md`)

1. Solves a real problem? 2. Matters in 5 years? 3. Useful in 10 years? 4. Android supports it?
5. Privacy compliant? 6. Improves core calling? 7. Maintenance cost? 8. Works offline?
9. Reliable to implement? 10. Better than alternatives? A feature that fails 4 or 9 is **rejected
or parked**, however attractive it is for marketing.

---

## 6. Commercial sustainability model

| Tier | Contents | Principle |
|---|---|---|
| **Free, forever** | Full dialer, contacts, recents, in-call, dual-SIM, T9, blocking, local spam rules, themes (light/dark), accessibility | **Calling and safety are never paywalled.** No ads anywhere. |
| **Plus** (one-time or low annual) | Premium appearance packs, extra accent palettes, keypad styles and sounds, advanced dashboard, contact groups automation, scheduled callbacks, encrypted backup | Personalisation and convenience |
| **Protect** (subscription, later) | Community reputation network (privacy-preserving), verified-business database, advanced scam heuristics updates | Has real recurring server cost, so it is fairly priced as a subscription |
| **Intelligence** (later) | Optional private cloud AI for tasks on-device models cannot do, with clear per-request disclosure | Optional, vendor-agnostic, revocable |

Rules: transparent pricing; no dark patterns; no selling or sharing of communication data; cloud
costs incurred only by opted-in paying users; no vendor lock-in (AI and reputation providers sit
behind interfaces).

Monetisation **starts only after** reliability and retention targets are met (crash-free sessions
≥ 99.8 %, call-placement success ≥ 99.9 % of attempts the platform accepts).
