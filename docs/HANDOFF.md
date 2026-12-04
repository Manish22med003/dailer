# Handoff: where the work stands

Branch: `claude/premium-android-dialer-mhmjn8`. Last release candidate sent: **rc9**. 218 unit tests and
lint pass at rc9. Nothing has been tested on a physical phone by the developer; only the owner's phone.

## Done since rc8 (pushed, compiles, not yet in an APK)

- Decline-with-message replies are prepared when the phone starts ringing (not when the sheet opens);
  the on-device AI suggestion gets 15 s instead of 2.5 s and appears when ready, marked with a sparkle.
- Contact page: **Summarise with AI** card (open promises, follow-ups, call rhythm from notes and
  history), labelled as on-device AI. `data/calllog/.../stats/AiSummaries.kt` + `AiSummariesTest`.

## Status at rc9 (built in the cloud session)

Items 1–3 and 5–13 below are **done in code** and in the rc9 APK. Still open:
- **4** Missed-call AI nudge (optional, not started).
- **10** Firebase Auth: blocked on `google-services.json` from the owner. Credential Manager sign-in is
  done (`data:account`); it lives outside `data:drive` because the app already holds INTERNET for the
  AI model download. Sign-in will fail with DEVELOPER_ERROR until `com.gitdailer.phone` and the signing
  SHA-1 are added as an Android client in the GIANT ROCK project.
- **13** The AI sign-in gate is behind `-Pgitdailer.signin=true` (off in test builds) so testing is not
  blocked by item 10. Turn it on for the Play build.
- Also new: the green ongoing-call pill with a live voice wave and timer.
- **After rc9:** 15 (call log only as default phone app, `rememberCallLogAction` + `AppPermissionTest`),
  17 (Firebase Auth via google-services; debug skips it) and 18 (Settings → Account → Delete account:
  Firebase `delete()` with Google re-auth, Drive `revokeAccess`, optional Drive folder delete, sign out)
  are done. 16: build with `-Pgitdailer.unsigned=true` for an unsigned AAB; the cloud session sends the
  AAB to the owner rather than pushing a `release/` branch unless the owner asks for that branch directly.

## Remaining work, in order

| # | Item | Notes |
|---|---|---|
| 1 | AI line on the Calls Wrapped card | `AiSummaries.wrappedPrompt(w)` exists; call it from `StatsViewModel.refresh()` when AI is active, show under the card with a sparkle and "on-device AI" label |
| 2 | Summarise with AI on Call details | Reuse `AiSummaries.contactPrompt` for the number's history (no notes for unknown numbers) |
| 3 | AI badge consistency | Ask answers already say "on-device AI"; Tidy up and replies use the sparkle. Check every AI output carries a label |
| 4 | Missed-call AI nudge (optional) | e.g. "Asha tried 3 times; your note says invoice due Friday", in the missed-call notification's big text, only when AI is active and the model answers within a few seconds |
| 5 | Wear OS companion | New `wear` module, same applicationId `com.gitdailer.phone`, minSdk 30, Wear Compose. Phone pushes favourites + last 10 recents via Data Layer (`play-services-wearable`) on `MainActivity.onStop`; watch sends `/call` message with number; phone `WearableListenerService` places the call via the existing call placer. Call notifications already reach watches through Android's notification bridging and Bluetooth calling. |
| 6 | SIM by contact group | Rule "contacts in group X use SIM Y"; read `ContactsContract.Groups`, add to `SimSelector` after per-contact memory |
| 7 | Announce caller name ("call reading") | On incoming call, speak "Call from Asha" with `TextToSpeech` after the first ring, ringer volume lowered while speaking; setting in General (off by default), also only-when-headphones option. Skip for blocked/silenced calls |
| 8 | Notes from a call recording | Android does not let third-party dialers record calls (call audio is system-only since Android 10; the accessibility workaround is banned on Play). Real route: the user picks a recording made by the phone's own recorder (Samsung, Xiaomi, OnePlus, Google Phone where available) or shares it to Git Dailer → transcribe on device (`SpeechRecognizer` with `EXTRA_AUDIO_SOURCE`, Android 13+, on-device recogniser) → `OnDeviceAi` writes summary + action items + call-back time → saved as a private note on the matched contact (match by number/time in the file name or call log). Add a share target for audio/*. Never claim the app records calls. **Minutes view the user can see**: a screen per recording with summary, action items and a transcript split into turns labelled "You" / contact name. Android's recogniser has no speaker separation, so turns come from pauses and the AI's guess from context; label it "speakers guessed", let the user tap a turn to swap the speaker, and save the corrected minutes with the note. If the recording is stereo (some recorders put each side on its own channel), split by channel instead, which is exact |
| 9 | Follow-up reminders with a reason | Already there: an after-call note with a time ("call her back Friday at 5") becomes a call-back reminder (`ReminderExtractor` → `ReminderScheduler`). Extend it: (a) when AI is active, ask the model for follow-ups in the note, the AI contact brief and call minutes ("send the quote", "confirm Tuesday's visit") as JSON `{reason, when?}`; (b) show them as suggested reminders the user confirms with one tap (never set silently); no time given → suggest tomorrow 10 AM, editable; (c) store the reason in `Reminder.note` and show it in the notification: "Call Asha: send the quote" with Call and Snooze buttons; (d) list open follow-ups on the contact page and in Favourites' keep-in-touch card. Without AI, keep the rule parser and add phrases like "follow up", "get back to", "remind me to" |
| 10 | Google sign-in, asked only when needed (owner decision 2026-12-04) | No sign-in at first launch and no account wall: calling, contacts and recents never need an account. Show "Continue with Google" only when the user turns on (a) Google contact backup, (b) VCF export to Drive, or (c) AI features. Same flow as PDF Office ("one GIANT ROCK login"): Credential Manager `GetSignInWithGoogleOption(serverClientId = <web client ID below>)` → Google ID token → Firebase Auth `signInWithCredential(GoogleAuthProvider.getCredential(idToken, null))`. Drive access is a separate step: `Identity.getAuthorizationClient` with the Drive scope, asked only when Drive is first used. Settings → Account shows email, name and photo, with Sign out (Firebase signOut + `ClearCredentialStateRequest` + revoke the Drive grant). Keep all of this in the opt-in `data:drive` module so the default build still has no INTERNET permission. Add `google-services.json` for `com.gitdailer.phone` once the owner sends it (it holds no secrets) |
| 11 | Contacts to Google | (a) Contacts backup: in the contact editor and Settings, let the user pick their Google account as the save location (`RawContacts.ACCOUNT_TYPE = "com.google"`) so Android's own sync uploads them to Google Contacts. Offer "Move phone-only contacts to Google" in bulk, with a preview. No extra scope needed. (b) **VCF to Drive**: export all or selected contacts as one `.vcf` (`ContactsContract.Contacts.CONTENT_MULTI_VCARD_URI`) and upload it to a visible "Git Dailer" Drive folder (`drive.file`). Also offer a plain save to phone storage that needs no sign-in. Show the last export time |
| 12 | Switch Drive backup to `drive.file` | The shared consent screen allows only `drive.file`; `drive.appdata` is not on it, and adding it would change the screen PDF Office uses. Move `DriveBackupProvider` from the app-data folder to `drive.file` in the same visible "Git Dailer" folder as the VCF. Never read or list files the app did not create: other GIANT ROCK apps share this project |
| 13 | AI features behind sign-in | The AI runs on the phone and sends nothing out, so sign-in here is the owner's product choice, not a technical need. When the user turns on Smart features or taps "Download AI model", ask them to sign in first. If they say no, keep AI off and explain why. Say on that screen that the AI still runs only on the phone. **No server push notifications** (owner decision): local notifications stay as they are |
| 14 | rc9 | `testDebugUnitTest test lintDebug`, update README test count and features, PRIVACY (Wear Data Layer is local Bluetooth, no internet), TESTING checklist, release APK (+ wear APK) |
| 15 | **Play policy: ask for Call log only as the default phone app** (blocks the Play release) | Play allows READ/WRITE_CALL_LOG only while the app is the default dialer. "Set up everything" already asks for the role first, but: (a) `Onboarding.kt` roleLauncher callback chains to the permission request even when the role was declined; (b) the Onboarding "Permissions" step, the Recents `PermissionPrompt`, and Settings → Permissions (`SupportPages.kt`) ask for call log without the role. Fix: leave READ/WRITE_CALL_LOG out of every request unless `DialerRole.isHeld()`; otherwise show "Make Git Dailer your phone app" (role request) in their place. Add a unit test. Recordings stay on the SAF picker (`OpenDocument`) and the `audio/*` share target: never add READ_MEDIA_AUDIO or MANAGE_EXTERNAL_STORAGE |
| 16 | **Release AAB for Play: versionCode 2, versionName 1.0.0** (after 15) | `./gradlew :app:bundleRelease -PappVersionCode=2 -PappVersionName=1.0.0 -Pgitdailer.drive=true -Pgitdailer.signin=true` **UNSIGNED** (no signing config, no keystore here). Push the `.aab` to a new branch `release/1.0.0-2` (with `app/build/outputs/mapping/release/mapping.txt`). The owner's PC signs it with the PDF Office upload key and uploads to Play Internal testing. Also put the wear AAB there if it is ready |
| 17 | **Firebase Auth: `app/google-services.json` is here now** (before 16) | Registered 2026-12-04 in `pdf-office-giantrock`. The file holds only `com.gitdailer.phone` (Android client `1044745183886-i2fqjeklb6irqks4hj1kc9rhsij61lvs`, web/serverClientId `1044745183886-2i3u73h22amimff2poesn7n3pu0lfm9g`), registered with the PDF Office upload-key SHA-1 `DF:DE:0D:5D:0A:11:52:5D:99:14:75:87:32:7F:CC:13:3B:86:49:C9`. Add the `com.google.gms.google-services` plugin and Firebase Auth (BoM) and finish item 10's `signInWithCredential`. There is **no `.debug` client** (cloud debug keys change every session): disable the `process*DebugGoogleServices` task and use a fake auth in debug, so debug builds still compile and run. Do not edit the JSON by hand |
| 18 | **Delete account (Play requirement for apps with sign-in)** (before 16) | Settings → Account → "Delete account": confirm, then Firebase `currentUser.delete()` (re-authenticate with Google if it asks), revoke the Drive grant, sign out, and offer to also delete the "Git Dailer" Drive folder (default off; local data stays). Also a public page `https://dailer.giantrock.org/delete-account` explaining the in-app steps and support@giantrock.org (the PDF Office session publishes it). Listing, Data safety and all Play answers are in `docs/PLAY.md`; keep it true if 15–18 change what leaves the phone |
| 19 | **Owner bug (rc9): Google sign-in, "after selecting the account nothing happens"** (before 16) | Expected cause: rc9 is signed with the cloud key, whose SHA-1 is not registered in `pdf-office-giantrock` (only the PDF Office upload key is), so Google returns DEVELOPER_ERROR / no ID token. That part is not a code bug. **The code bug:** the failure is silent. Only Settings maps `SignInResult.Failed` to `account_failed`; the AI gate, Drive backup, VCF to Drive and Link flows must show it too. Show a clear message ("Google sign-in isn't available in this build" when the failure is DEVELOPER_ERROR / code 10 or no Firebase app; otherwise "Couldn't sign in. Try again.") and log the exception class and status code with `AppLog`. Also handle the Firebase step: `signInWithCredential` failing must return `Failed`, not a half-signed-in state. Add tests with a fake provider. **For owner testing before Play:** with item 16 also build an **unsigned universal release APK** (`assembleRelease`, same flags) and push it to `release/1.0.0-2`; the owner's PC signs it with the upload key, so sign-in works in that sideloaded APK |
| 20 | **Delete account must NOT delete the shared GIANT ROCK login** (owner decision 2026-12-04; replaces the Firebase part of 18; before 16) | The Firebase user is shared by every GIANT ROCK app (PDF Office, Kove, …), so `currentUser.delete()` would sign the user out of all of them and break their accounts. **Remove the `currentUser.delete()` call.** "Delete account" in Settings → Account becomes **"Delete my Git Dailer data"**: confirm → revoke the Drive grant → offer to delete the "Git Dailer" Drive folder (default off) → clear the stored email/name/photo → Firebase signOut + `ClearCredentialStateRequest`. Phone data stays. Under it add a line + link: "To delete your GIANT ROCK account used by all GIANT ROCK apps, go to giantrock.org/delete-account" (opens the browser; the PDF Office session publishes that page). Update strings, PRIVACY.md and tests (fake provider: assert `delete()` is never called) |

## Version 1.1: Git Dailer on the web (owner approved 2026-12-04; start after 1.0.0 is live on Play)

Web app at **dailer.giantrock.org/app**. The public site at dailer.giantrock.org is already live (Cloudflare Worker `dailer-site`, GIANT ROCK account, kept on the owner's PC; the privacy page will be /privacy). The web app is added to that Worker under /app; the owner deploys. Same GIANT ROCK Google sign-in (web client above).

| # | Item | Notes |
|---|---|---|
| W0 | **Web sign-in only for app users** (owner rule 2026-12-04) | The web page accepts a Google account only if that account has signed in to the Git Dailer **Android app** first. The shared GIANT ROCK project also holds PDF Office/Rokvault users, so a Firebase account alone is not enough. Phone: after Firebase sign-in, call the Worker `POST /dailer/register` with the Firebase ID token + a **Play Integrity** token; the Worker verifies both and sets a custom claim `dailer: true` (plus registers the phone for W3). Web: after Google sign-in, read the ID token; no `dailer` claim → sign out and show "Sign in with Google in the Git Dailer app on your phone first, then come back" with the Play link. The Worker checks the claim on every request too (never trust the page alone). Signing out of every phone, or deleting the account in the app, clears the claim |
| W4 | **Three ways to sign in on the web** (owner decision 2026-12-04: all three) | All three end in the same web session (a Firebase custom token from the Worker), and all obey W0: only a Git Dailer app user gets in. **(a) QR from the app (main button):** the page shows a QR (random 32-byte request id, single use, 2-minute expiry; the Worker stores only its SHA-256). The app scans it (Settings → "Sign in on a computer"), shows "Sign in on Chrome · Windows · near <city>?" and a 2-digit match code also shown on the page; Approve sends the request id + the app's Firebase ID token to the Worker, which checks the `dailer` claim, marks it approved, and the page's poll gets the custom token. The phone lists signed-in browsers and can sign each out. Reuse the step order, quotas, TTL and denial lockout from Rokvault's `server/src/pairing.ts` (no vault crypto). **(b) Continue with Google:** as W0. **(c) Sign in with Rokvault:** standard OIDC (PKCE + PAR) against Rokvault's provider (`/.well-known/openid-configuration`, see Rokvault `docs/SIGN_IN_WITH_ROKVAULT.md`). Rokvault gives a per-app (pairwise) `sub`, so the user first links Rokvault inside the Git Dailer app (Settings → Account → "Link Rokvault", one OIDC round trip; the Worker stores `sub → uid`). On the web, an unlinked `sub` gets "Link Rokvault in the Git Dailer app first". The Rokvault client for Git Dailer is registered by the Rokvault side (`/admin/oidc/clients`), with the owner's OK. **Rokvault's rules (from the Rokvault session, 2026-12-04):** the OIDC client is the dailer-site **Worker**, not the app. Client auth `private_key_jwt` ES256 only (aud `https://rokvault.giantrock.org`); PAR required; PKCE S256; check `iss`. Publish the PUBLIC JWK at a `jwks_uri` on dailer.giantrock.org; the private key only as a Worker secret. Redirect `https://dailer.giantrock.org/app/auth/rokvault`, scopes `openid profile`, first-party. Android linking: Custom Tab → Worker `/app/auth/rokvault/start` → https callback → App Link back to the app with a one-time code (the same pattern as PDF Office, pdfplayer commits cfaeda4/24daaa2). `sub` is pairwise per domain (sector dailer.giantrock.org), so web and app get the same `sub`. Link by `sub` (never by email alone: W0 still needs the `dailer` claim). When live, post the `jwks_uri` and the exact redirect URIs on the Rokvault board (passmanager `BOARD.md`) |
| W1 | Contacts on the web | Contacts already sync to Google (item 11). The web page links to contacts.google.com; no Contacts API scope (it is sensitive and needs Google verification) |
| W2 | Call history on the web, end-to-end encrypted | Off by default; Settings → "See calls on the web". The phone encrypts the call history (AES-GCM, key from a user passphrase via Argon2id/PBKDF2; the passphrase never leaves the phone) and uploads it to the user's Drive "Git Dailer" folder (`drive.file`). The web page downloads it and decrypts it in the browser. Forgotten passphrase = the web copy can't be read (say so). **Before coding:** confirm Play's Call Log policy allows a user-initiated, encrypted upload to the user's own Drive; if not, drop W2 and say why. Update PRIVACY and Data safety |
| W3 | Call from the browser | Owner allows server push **only for this**. Web "Call" → a small Cloudflare Worker (verifies the Firebase ID token) → FCM to that user's own phones → the phone shows a "Call Asha?" notification; tapping it dials (Android blocks calls started from the background). Store FCM tokens per user; no other push |

Build: `./gradlew testDebugUnitTest test lintDebug`, then `./gradlew :app:assembleRelease`
(delete `app/build/intermediates/shrunk_resources_proto_format` first if a release build complains).
Watch-outs: string names must be unique across modules; use `LocalResources.current` not
`LocalContext.current.resources`, and `LocalConfiguration.current.locales[0]` not `Locale.getDefault()`
in composables (lint errors).

## Google Cloud project (shared GIANT ROCK login)

Owner decision 2026-12-04: reuse the GIANT ROCK project that PDF Office, Rokvault and Munshi already use.
Do not create a new Firebase or Cloud project.

- Project ID: `pdf-office-giantrock`. Consent screen brand "GIANT ROCK", verified, in production.
- Web client ID (public, used as `serverClientId`):
  `1044745183886-2i3u73h22amimff2poesn7n3pu0lfm9g.apps.googleusercontent.com`
- Scopes: `drive.file` only. AI needs no Google scope.
- Registering `com.gitdailer.phone` in the project is done from the owner's PC (PDF Office session),
  with the SHA-1 and SHA-256 of every key: debug, upload, and Play app signing after the first upload.
- Gotchas: package + SHA-1 must be unique across all Google projects (409 ALREADY_EXISTS means it is
  registered somewhere else; delete that Android OAuth client first). If the Play app-signing SHA-1 is
  missing, Play-installed builds fail with DEVELOPER_ERROR (code 10). 
- Signing (owner decision 2026-12-04): Git Dailer **reuses the PDF Office upload key**. The key stays on
  the owner's PC and never comes to this session. Build the release APK/AAB unsigned (or debug-signed)
  and the owner's PC signs it. Google sign-in therefore works only in PC-signed builds, not in
  cloud debug builds; test the sign-in UI with fakes. `app/google-services.json` comes from the owner's PC.

## What the owner needs to provide

| # | Needed | Why | How |
|---|---|---|---|
| 1 | Test rc8 on your phone and report what's broken | Calls, audio, OEM behaviour can only be checked on a real device | Follow `docs/TESTING.md`; send screenshots of anything wrong |
| 2 | List of features you see as "not completed" | So the next session fixes exactly those | A short list or screenshots |
| 3 | Release signing key | Play Store needs a stable key; without it builds are debug-signed | Create a keystore yourself (`keytool`), keep it private, set the env vars in `docs/BUILD.md`. Never send it in chat or commit it |
| 4 | Google Cloud project for Drive backup (optional) | Drive needs an OAuth client for the app's package + signing key | Steps in `docs/DRIVE_BACKUP.md`; build with `-Pgitdailer.drive=true` |
| 5 | Play Console account and forms | Default-dialer apps need the call-log/phone permissions declaration, privacy policy URL, data-safety form | Play Console; texts can be drafted from `docs/PRIVACY.md` |
| 6 | A Wear OS watch (for item 5) | To test the watch app; the emulator covers basics only | Pair it with your phone; install the wear APK with the same signing key |
| 7 | Privacy policy hosting | Play requires a public URL | Publish `docs/PRIVACY.md` (e.g. GitHub Pages) |

## After 1.0: GIANT ROCK integrations (proposed 2026-12-04, waiting on the owner's OK; do not build yet)

| # | With | Item | Notes |
|---|---|---|---|
| G1 | Kove (org.giantrock.kove, SMS) | Shared AI model | Each app exposes its verified Qwen3 file read-only through a provider; before downloading, use the other app's file if its SHA-256 matches. Send Kove the authority and URI when built |
| G2 | Kove | Shared spam rules + block list | Android's `BlockedNumberContract` is the shared block list (default dialer + default SMS app). The rules library is a copy per repo until the owner OKs code moving between repos (this repo is under manish22med003) |
| G3 | Kove | Contact cards | Recent SMS in call details, calls in Kove threads. Decline-with-text already reaches Kove (its RespondViaMessageService) |
| ~~G4~~ | Rokvault | ~~Scam-call shield~~ | **Declined by the owner 2026-12-04. Do not build.** |
| ~~G5~~ | Rokvault | ~~Fill phone-banking PIN~~ | **Declined by the owner 2026-12-04. Do not build.** (Emergency speed-dial, shared approve pattern and a More-apps row with Rokvault were declined too.) |
| G6 | Kove only (Rokvault declined) | App-to-app trust | `protectionLevel="knownSigner"` + `knownCerts` (each app's Play app-signing SHA-256, known after its first Play upload) and a runtime `hasSigningCertificate(SHA256)` allow-list for API 26–30 |
