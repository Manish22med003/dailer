# Backups with Google

Git Dailer has two kinds of Google backup.

## 1. Android backup (on by default, no setup)

Settings → Backup & restore → **Back up with Google**.

- The app keeps one JSON snapshot in `files/google_backup/snapshot.json`. It holds settings, rules,
  reported numbers, notes, pending reminders, quick responses, SIM choices and favourites order.
  The snapshot is refreshed whenever you leave the app.
- Android's own backup (Backup by Google One) uploads it with the rest of the phone's backup. On
  Android 12+ it is only uploaded when the backup can be end-to-end encrypted with your screen
  lock (`disableIfNoEncryptionCapabilities`). On Android 10–11, `requireFlags="clientSideEncryption"`
  applies the same rule.
- On a new phone, or after a reinstall, Android restores the snapshot and Git Dailer imports it once
  on first launch. A marker in `noBackupFilesDir` (never backed up) tells a restored snapshot apart
  from our own.
- The database is not copied. Its sensitive fields are sealed with a Keystore key that never leaves
  the phone, so a copied database would be unreadable.
- The app itself still has no INTERNET permission: the system does the upload.

To test it, run `adb shell bmgr backupnow com.gitdailer.phone`, then uninstall, reinstall, and
open the app.

## 2. Google Drive backup (opt-in build)

This adds "Connect Google Drive", "Back up to Google Drive now" and "Restore from Google Drive"
to the Backup page. It uses a visible **"Git Dailer" folder** with scope `drive.file`, so Git Dailer can
see only files it created there (the backup and contacts .vcf) and none of your documents.

It needs the INTERNET permission, so it lives in the separate `data:drive` module. That module is
only compiled into the app when you ask for it:

```
./gradlew assembleRelease -Pgitdailer.drive=true
```

### One-time Google Cloud setup

Google Identity Services matches the app by package name and signing certificate. There is no
client ID or secret in the code.

1. Create a project at console.cloud.google.com.
2. Enable the **Google Drive API**.
3. OAuth consent screen: set it to External, add the scope `.../auth/drive.file`, and add test
   users until the app is verified.
4. Credentials → Create OAuth client ID → **Android**:
   - Package: `com.gitdailer.phone` (`com.gitdailer.phone.debug` for debug builds).
   - SHA-1: `keytool -list -v -keystore <your keystore>`. Make one client per signing key,
     including Play App Signing's key if you publish through Play.
5. Build with `-Pgitdailer.drive=true`.

The `drive.file` scope is non-sensitive, so Google does not require a security assessment.
