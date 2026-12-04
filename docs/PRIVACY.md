# Privacy

Git Dailer is designed so that privacy is verifiable, not promised.

- **No internet permission.** The release APK requests no `android.permission.INTERNET`
  (check with `aapt2 dump badging app-release.apk`). Nothing can be uploaded.
- **No analytics, ads or crash-reporting SDKs.** Errors go to an in-memory, PII-scrubbed journal
  (Settings → Diagnostics) that the user may choose to share.
- **Data stays where it already lives.** Contacts and call history are read from the system
  providers. Git Dailer's own data (settings, rules, reported numbers, SIM choices, favourites order,
  quick responses, reminders, private notes) is stored locally in Room and DataStore.
- **Private notes are encrypted at rest** with an Android Keystore key (AES-GCM).
- **No cloud backup.** Android Auto Backup and device transfer are disabled. Backups happen only
  when the user exports a file. Notes are excluded unless the user opts in, and the screen warns that
  the file holds them as plain text.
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
| `BIND_SERVICE` for AICore | Talking to Android's on-device Gemini Nano service (added by ML Kit) |
