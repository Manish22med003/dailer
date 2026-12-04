# Git Dailer 1.0.0 (versionCode 2): unsigned build for signing on the owner's PC

| File | Use |
|---|---|
| `git-dailer-1.0.0-2-unsigned.aab` | Play upload (phone). Sign with the upload key |
| `git-dailer-1.0.0-2-unsigned.apk` | Universal APK (all ABIs) for sideload testing of Google sign-in. Sign with `apksigner sign --ks <upload keystore>` |
| `git-dailer-wear-1.0.0-100002-unsigned.aab` | Play upload (Wear OS), same key |
| `mapping.txt`, `mapping-wear.txt` | R8 mappings for Play |
| `PERMISSIONS.md` | Merged-manifest permissions and services |

Built from this branch with `./gradlew :app:bundleRelease :app:assembleRelease :wear:bundleRelease
-PappVersionCode=2 -PappVersionName=1.0.0 -Pgitdailer.drive=true -Pgitdailer.signin=true -Pgitdailer.unsigned=true`.
232 unit tests and lint pass. Delete this folder after 1.0.0 is on Play.

## Screenshots (`screenshots/`)

1080×1920 PNG, light theme (the in-call screen is always dark by design), made-up demo data only.
Rendered by `app/src/test/kotlin/com/gitdailer/phone/play/PlayScreenshots.kt` (Robolectric, fake contacts
and call-log providers): `./gradlew :app:testDebugUnitTest --tests '*PlayScreenshots*'` → `app/build/play-screenshots/`.
The contact page shows a private note; the AI summary card is not in it because on-device AI does not
run in the test environment.
