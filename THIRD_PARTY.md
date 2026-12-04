# Third-party code and assets

Git Dailer contains a small amount of code adapted from Apache-2.0 projects, plus binary
dependencies under permissive licences. No GPL, LGPL or AGPL code or artifact ships in the app.
The full licence texts are bundled in the app (Settings → Open-source licences) and in
`feature/settings/src/main/res/raw/`.

## Adapted source code

Every adapted file keeps its original copyright header and carries a
`Modified by Git Dailer in 2026: …` notice (Apache-2.0 §4(b)).

| Our file(s) | Origin | Commit | Licence | What changed |
|---|---|---|---|---|
| `core/smartdial/src/main/java/com/gitdailer/core/smartdial/aosp/SmartDialNameMatcher.java`, `SmartDialPrefix.java`, `SmartDialMatchPosition.java`, `SmartDialMap.java`, `CompositeSmartDialMap.java`, `LatinSmartDialMap.java`, `DialpadCharMappings.java` | AOSP Dialer, `java/com/android/dialer/smartdial/`, via OpenDialer `core/aosp/` | AOSP `544da8ba78258e430b16f08dfd5a95133f66dfb1`; OpenDialer `6b0fc397fcb8bbf8d6c0ccb72d55920a338317fd` | Apache-2.0 (© The Android Open Source Project) | Package renamed; Android `Context`, Guava and androidx removed so matching runs on the plain JVM; language supplied through `CompositeSmartDialMap.setLanguage` |
| `…/aosp/BulgarianSmartDialMap.java`, `RussianSmartDialMap.java`, `UkrainianSmartDialMap.java` | AOSP Dialer, `java/com/android/dialer/smartdial/map/` | `544da8ba78258e430b16f08dfd5a95133f66dfb1` | Apache-2.0 (© The Android Open Source Project) | Package renamed; Guava removed |
| `telecom/core/src/main/kotlin/com/gitdailer/telecom/core/CallDisplaySelector.kt` | OpenDialer `feature/inCall/.../service/CallDisplaySelector.kt` | `6b0fc397fcb8bbf8d6c0ccb72d55920a338317fd` | Apache-2.0 (© the OpenDialer authors) | Decoupled from `android.telecom` constants (pure Kotlin, unit-tested); extended states and rules |
| `telecom/core/src/main/kotlin/com/gitdailer/telecom/core/Policies.kt` (`CallActionPolicy`, `AudioRouteSelector`, `MissedCallTracker`) | OpenDialer `feature/inCall/.../service/CallActionPolicy.kt`, `AudioRouteSelector.kt`, `MissedCallTracker.kt` | `6b0fc397fcb8bbf8d6c0ccb72d55920a338317fd` | Apache-2.0 (© the OpenDialer authors) | Same as above; merged into one file |

About 2,700 lines in total. Everything else, including all UI, was written for Git Dailer.

Studied but **not** used (GPL-3.0, clean-room rule in `docs/foundation/02-licence-matrix.md`):
FossifyOrg/Phone, SimpleMobileTools/Simple-Dialer, NovaDial. RivoPhoneApp publishes no source.

## Bundled assets

| Asset | Licence |
|---|---|
| Inter typeface (`core/designsystem/src/main/res/font/inter_variable.ttf`), © The Inter Project Authors | SIL Open Font License 1.1 |
| App icon and all other artwork | Original |

## Runtime dependencies (binary, unmodified)

| Library | Licence |
|---|---|
| AndroidX: Compose, Material 3, Activity, Lifecycle, Navigation, Room, DataStore, Core | Apache-2.0 |
| Dagger / Hilt | Apache-2.0 |
| Kotlin standard library, kotlinx.coroutines | Apache-2.0 |
| Google libphonenumber (+ offline geocoder) | Apache-2.0 |
| Coil 3 | Apache-2.0 |
| Haze (`dev.chrisbanes.haze`) | Apache-2.0 |
| LiteRT-LM and LiteRT (`com.google.ai.edge`) | Apache-2.0 |
| ML Kit GenAI Prompt API (`com.google.mlkit:genai-prompt`) | ML Kit Terms of Service (Google APIs Terms) |

No AI model is bundled. A model the user imports (for example Gemma 3 270M) is governed by its own
licence (Gemma Terms of Use); Gemini Nano is provided by the device through Android AICore.

Test-only (not shipped): JUnit 4 (EPL-1.0), Robolectric (MIT), Truth, Turbine (Apache-2.0).
