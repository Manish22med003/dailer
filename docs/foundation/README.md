# Product & Technical Foundation

> Written before implementation and approved (decisions below: brand "Git Dailer",
> minSdk 29, selective Apache-2.0 reuse, milestones M0→M5). For the code as built, see the root
> [README](../../README.md), [TESTING](../TESTING.md) and [THIRD_PARTY](../../THIRD_PARTY.md).
> Where these documents and the code differ, the code and those files are current.

Prepared 2026-12-03. This package answers the three briefs (the premium dialer master prompt, the
open-source research and reuse mandate, Vision 2036, and the communication-platform expansion)
**before implementation**, as requested.

| # | Document | Contents |
|---|---|---|
| 01 | [Research report](01-research-report.md) | Repositories studied from source, engineering comparison per area, consolidated pitfalls, recommended foundation |
| 02 | [Licence matrix](02-licence-matrix.md) | Licence audit of every candidate, obligations, GPL clean-room rule |
| 03 | [Vision 2036](03-product-vision-2036.md) | Vision, platform constraint, competitive analysis, ten-year technology forecast, differentiation, decision framework, business model |
| 04 | [Feature register](04-feature-register.md) | P0–P3 features, each with problem, solution, dependencies, platform limits, privacy, complexity, maintenance, tests, acceptance |
| 05 | [Architecture](05-architecture.md) | Modules, Telecom core, SPI/plugin boundaries, local-first AI, privacy and security architecture, threat model, **source-code reuse map** |
| 06 | [Engineering standards](06-engineering-standards.md) | API compatibility matrix, device test matrix, test strategy, migrations and backup, crash reporting, licence audit, release and rollback |
| 07 | [Roadmap & plan](07-roadmap-and-implementation-plan.md) | Ten-year horizons, milestone plan M0–M6, risks and unresolved issues |
| 08 | [Design language](08-design-language.md) | Visual principles, tokens, screen structures |

## Headline conclusions

1. **Foundation:** a fresh, modular Kotlin/Compose project. We import about 4,500 lines of
   Apache-2.0 code (AOSP SmartDial and OpenDialer's Telecom layer) with provenance, and write
   everything else, including a completely original UI.
2. **No GPL code.** Fossify, Simple-Dialer and NovaDial are GPL-3.0 and are used for lessons only.
   Rivo is proprietary and publishes no source.
3. **Hard platform truth:** call-audio features (captions, transcription, translation, AI screening,
   call summaries) are not available to a Play-distributed third-party dialer. They are P3,
   designed for but not built or faked.
4. **Privacy as proof:** v1 ships without the `INTERNET` permission.
5. **Reliability first:** the call path depends on nothing optional. Real-call validation requires
   physical devices, which this cloud environment cannot provide.

## Decisions (approved)

- **D1 — Brand and package name** (permanent once on Play).
- **D2 — minSdk 29 (Android 10)**, recommended, or 26 for wider reach at higher complexity.
- **D3 — Approve the selective Apache-2.0 reuse strategy** (vs. pure clean-room, or a GPL path).
- **D4 — Approve milestone order M0 → M5** for the first release.
