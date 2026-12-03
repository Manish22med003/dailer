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
