# 02 — Licence Compatibility Matrix

Status: audited 2026-12-03 from the actual `LICENSE` files and source-file headers of each
repository (cloned locally), not from repository descriptions.

> This is an engineering assessment, not legal advice. Before commercial release, have counsel
> confirm the conclusions — especially the Apache-2.0 NOTICE handling and the GPL exclusion.

## Our licensing goal

The product must stay **commercially flexible**: we may want to ship it closed-source, with paid
tiers, on Google Play. That rules out any dependency or copied code whose licence forces us to
license the whole application under copyleft terms.

## Matrix

| # | Repository | Commit audited | Licence | Commercial use | Modify | Redistribution requirements | Attribution | Source disclosure | Copyleft | Safe to integrate into our commercial product? |
|---|---|---|---|---|---|---|---|---|---|---|
| 1 | [oxcened/opendialer](https://github.com/oxcened/opendialer) | `6b0fc39` (2026-09-27) | **Apache-2.0** | Yes | Yes | Include licence text; keep copyright/NOTICE; mark modified files | Yes (licence + headers) | No | No (permissive) | **Yes — primary reuse source** |
| 2 | AOSP Dialer ([platform/packages/apps/Dialer](https://android.googlesource.com/platform/packages/apps/Dialer)) | `544da8b` (2025-02-25) | **Apache-2.0** (per-file headers, "The Android Open Source Project") | Yes | Yes | Same as above | Yes | No | No | **Yes** — already partly vendored inside OpenDialer `core/aosp` |
| 3 | [FossifyOrg/Phone](https://github.com/FossifyOrg/Phone) (+ `org.fossify:commons` 7.1.3) | `eb1d385` (2026-11-24) | **GPL-3.0** | Yes, but only under GPL | Yes | Whole combined work must be GPL-3.0; provide complete corresponding source | Yes | **Yes, entire app** | **Strong** | **No — study only, no code copied** |
| 4 | [SimpleMobileTools/Simple-Dialer](https://github.com/SimpleMobileTools/Simple-Dialer) | `4a071ff` (2024-06-11, archived/unmaintained) | **GPL-3.0** | Under GPL only | Yes | As above | Yes | **Yes** | **Strong** | **No — study only** |
| 5 | [dhilipmpms/NovaDial](https://github.com/dhilipmpms/NovaDial) | `b4e81e1` (2026-11-28) | **GPL-3.0-or-later** (fork of Fossify; bundles GPL ShizuCallRecorder code with Section-7 additional terms) | Under GPL only | Yes | As above | Yes | **Yes** | **Strong** | **No — study only** |
| 6 | [user-grinch/RivoPhoneApp](https://github.com/user-grinch/RivoPhoneApp) | `88657a7` (2026-11-21) | **Proprietary — "All rights reserved"** | No | No | Not permitted | — | — | — | **No.** The repo contains only a README, marketing site and screenshots; **no app source is published**. Treated as a UX reference only (screenshots). |
| 7 | [chrisbanes/haze](https://github.com/chrisbanes/haze) (`dev.chrisbanes.haze:haze` 2.2.0 on Maven Central) | `6c4c137` (2026-12-03) | **Apache-2.0** | Yes | Yes | Licence + NOTICE in distribution | Yes | No | No | **Yes — as a binary dependency** (glass blur) |
| 8 | [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) (`io.github.kyant0:backdrop` 2.0.2) | `e09a0cb` (2026-12-02) | **Apache-2.0** | Yes | Yes | Licence + NOTICE | Yes | No | No | **Yes — candidate** for lens/refraction glass on API 33+; evaluate in spike before adopting |

### Platform / library dependencies we expect to use (all permissive)

| Library | Licence | Notes |
|---|---|---|
| AndroidX (Compose, Material3, Navigation, Room, DataStore, Lifecycle, Core, Activity) | Apache-2.0 | |
| Dagger / Hilt | Apache-2.0 | |
| Kotlin stdlib, kotlinx.coroutines, kotlinx.serialization | Apache-2.0 | |
| Coil 3 (contact photos) | Apache-2.0 | |
| Inter typeface (bundled font) | SIL OFL 1.1 | Free to bundle and use commercially; ship OFL text; may not sell the font by itself |
| Google libphonenumber (offline parsing, formatting, region/carrier hints) | Apache-2.0 | Size cost ~1–2 MB; evaluate vs. platform `PhoneNumberUtils` |
| Test: JUnit 4 (EPL-1.0), Robolectric (MIT), Turbine (Apache-2.0), Truth (Apache-2.0), MockK (Apache-2.0) | Permissive | Test-only; not shipped |

**Explicitly excluded:** Firebase Analytics / Crashlytics (present in OpenDialer — removed:
network telemetry conflicts with our privacy position), any advertising SDK, any GPL/LGPL/AGPL
artifact in the shipped binary.

## How the GPL repositories are used — clean-room rule

Ideas, Android API usage patterns and lists of pitfalls are not copyrightable. Specific source code
is. We therefore:

1. Read Fossify / Simple-Dialer / NovaDial **only to learn behaviour and pitfalls** (written up in
   `01-research-report.md`).
2. Never paste, transliterate or "port" their files, class structures or resource files.
3. Implement from Android documentation, AOSP (Apache-2.0) and OpenDialer (Apache-2.0).
4. Engineers writing a component should not have the corresponding GPL file open while writing it.

## Obligations we take on (Apache-2.0)

- Ship `LICENSE` text for Apache-2.0 and an in-app **Open-source licences** screen.
- Preserve the original copyright header on every imported file and add a line
  `Modified by <Company> in 2026: <summary>` (Apache-2.0 §4(b)).
- Record every imported file in `THIRD_PARTY.md` with origin repo, path, commit hash, licence and
  modification summary (created when the first file is imported).
- OpenDialer has no `NOTICE` file; AOSP files carry headers only. If a future upstream adds a NOTICE,
  we must reproduce it.
- Trademarks are not licensed: we do not use the names "OpenDialer", "Fossify", "Android Dialer",
  Apple, iPhone or OnePlus in our branding or store listing.
