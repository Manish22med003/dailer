# Building and releasing

## Requirements
- JDK 17+ (the build uses Gradle 9.7 via the wrapper)
- Android SDK with platform 37 and recent build tools (`local.properties` → `sdk.dir`)

## Common tasks
```
./gradlew :app:assembleDebug          # debug APK (applicationId com.gitdailer.phone.debug)
./gradlew testDebugUnitTest test      # all unit + Robolectric tests
./gradlew :app:lintDebug              # lint, all modules
./gradlew :app:assembleRelease        # release APK  → app/build/outputs/apk/release/
./gradlew :app:bundleRelease          # Play bundle  → app/build/outputs/bundle/release/
```
On machines with little memory add `--max-workers=2`.

## Release signing
Signing secrets are never committed. Provide them through the environment:

```
export GITDAILER_KEYSTORE=/secure/path/release.jks
export GITDAILER_KEYSTORE_PASSWORD=…
export GITDAILER_KEY_ALIAS=…
export GITDAILER_KEY_PASSWORD=…
./gradlew :app:bundleRelease
```

Without these variables the release build is **signed with the debug key**. It installs for
testing but must not be uploaded to Google Play. For Play, enrol in Play App Signing and upload
the AAB signed with your upload key.

## Versioning
`appVersionName` and `appVersionCode` in `gradle.properties`.

## Release checklist
1. All automated checks are green (`docs/TESTING.md`).
2. Device checklist completed on the device matrix.
3. Confirm the release APK has no `INTERNET` permission.
4. Update `THIRD_PARTY.md` if dependencies changed.
5. Tag the release.
