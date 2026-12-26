# Privacy

Git Dailer is designed so that privacy is verifiable, not promised.

- **The network is used only for three things the user chooses:** Google sign-in (Firebase
  Authentication), backup and contact export to the user's own Google Drive, and downloading the free
  343 MB Git Dailer AI model after the user taps Download (from Hugging Face, falling back to the
  ModelScope mirror; the file is checked against a pinned SHA-256 before it is installed). Calls,
  contacts, call history and analytics are never uploaded; notes leave the phone only inside a Drive
  backup the user starts. ML Kit's
  telemetry upload backend is removed from the build, and cleartext (http) traffic is disabled.
- **No analytics or ads SDKs. Error reports are the one thing sent to us (from 1.7).** When the app
  crashes, a short error report (app version, Android version, phone model and the last lines of the
  PII-scrubbed error journal: no names, numbers, contacts or account) is sent to
  `dailer.giantrock.org/api/diag` the next time the app opens, and deleted from the server after 90 days.
  The switch is Settings → "Diagnostics to improve services"; it is on by default and off stops it.
  The AI model now also downloads by itself after sign-in (no Download tap).
  **Owner to do before release:** update the public privacy policy and the Play Data safety form
  ("Diagnostics: crash logs, collected, not shared, optional"), and deploy the server route with
  `server/migrate-1.7.sql`.
- **Data stays where it already lives.** Contacts and call history are read from the system
  providers. Git Dailer's own data (settings, rules, reported numbers, SIM choices, favourites order,
  quick responses, reminders, private notes) is stored locally in Room and DataStore.
- **Private notes are encrypted at rest** with an Android Keystore key (AES-GCM).
- **Google backup is Android's own, end-to-end encrypted.** With "Back up with Google" on (the
  default), one JSON snapshot of Git Dailer's data, notes included, is left for Android's backup to
  upload. It is only uploaded when the phone can encrypt the backup with the screen lock, and it is
  restored on a new phone. The app doesn't upload it; the system does. Turning the
  switch off deletes the snapshot. The database, caller media and AI model are never backed up.
  Details: [DRIVE_BACKUP.md](DRIVE_BACKUP.md).
- **File backups** happen only when the user exports a file. Notes are excluded unless the user
  opts in, and the screen warns that the file holds them as plain text.
- **Google Drive backup is not in the default build.** It is only compiled in with `-Pgitdailer.drive=true`. It uses the `drive.file` scope and a visible "Git Dailer" folder,
  so it can only see files it created (the backup and any contacts .vcf you save there), never
  your other files. It uploads only when you tap it.
- **Continue with Google is optional.** Sign-in uses Android's Credential Manager. Only the email,
  name and photo link are kept on the phone to show who is signed in; the sign-in token is not
  kept by the app. In Play builds it is exchanged once with Firebase Auth (GIANT ROCK's shared
  Google login), which creates a Firebase user ID for that email. Signing out clears it; Settings →
  Account → Delete my Git Dailer data withdraws Drive access, can delete the "Git Dailer" Drive
  folder and signs out. It does not delete the shared GIANT ROCK login, which other GIANT ROCK apps
  also use; that is deleted at https://giantrock.org/delete-account. Data on the phone is never
  touched by either.
- Call assistant (optional): forwarded callers speak to a Sarvam AI agent; their message is stored on GIANT ROCK's server for 30 days and shown in the app.
- **Recordings you share stay on the phone.** "Minutes" uses only the on-device speech recogniser
  (it refuses to run when only an online recogniser exists) and on-device AI. The app does not
  record calls and does not keep a copy of the audio; only the text you save becomes a note.
- **Updates:** apps installed from Google Play ask Google Play whether a newer version exists (Play
  In-App Updates). When a required update is cancelled the app waits on an update screen; incoming
  calls, calls in progress and emergency calls keep working.
- **Announce callers** uses the phone's own text-to-speech engine.
- **Wear OS sync** sends favourites and recent calls (names, numbers, photo-free) only to your own
  paired watch over Google's Wearable Data Layer, and only when a watch is connected.
- **Statistics archive.** A private copy of the call log (numbers, times, durations, types) is kept in
  the app database so statistics cover more than Android's own history. It can be deleted from the
  statistics screen and is never exported except in a backup the user makes.
- **Caller media** (photos, GIFs, videos chosen for a contact) are copied into app-private storage.
- **Voice notes** use Android's speech recogniser, preferring the on-device recogniser (Android 12+);
  the microphone permission is requested only when the user taps the microphone. No audio is stored.
- **On-device AI is off by default.** When enabled it runs only on the phone (Gemini Nano through
  AICore, or a model file the user imports). Prompts contain call times, durations and the user's own
  note text; calendar event titles are never read. Gemini Nano is downloaded by Android, not by this app.
- **Calendar access is optional** and reads only busy start/end times for decline replies.
- **Call screening is on-device.** The protection engine uses local rules, contacts, recent
  calls and network verification status only.

## Permissions and why

| Permission | Used for |
|---|---|
| `CALL_PHONE`, `READ_PHONE_STATE` | Placing calls, listing SIMs, roaming status |
| `READ_CALL_LOG`, `WRITE_CALL_LOG` | Recents, call details, deleting history |
| `READ_CONTACTS`, `WRITE_CONTACTS` | Names and photos, search, editing, linking duplicates |
| `POST_NOTIFICATIONS` | Call, missed-call and reminder notifications |
| `USE_FULL_SCREEN_INTENT` | Incoming-call screen over the lock screen |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_PHONE_CALL` | Keeping the call alive and visible |
| `BLUETOOTH_CONNECT` | Bluetooth headset names in the audio picker |
| `MODIFY_AUDIO_SETTINGS`, `WAKE_LOCK`, `VIBRATE` | Audio routing, proximity screen-off, haptics |
| `RECEIVE_BOOT_COMPLETED` | Re-arming call-back reminders after a restart |
| `RECORD_AUDIO` (optional) | Dictating after-call notes; asked only when the microphone is tapped |
| `READ_CALENDAR` (optional) | Busy times for "in a meeting until 3:30" replies; asked from Settings → Smart features |
| `USE_BIOMETRIC` | Locking call history behind fingerprint, face or screen lock (optional setting) |
| `BIND_SERVICE` for AICore | Talking to Android's on-device Gemini Nano service (added by ML Kit) |
