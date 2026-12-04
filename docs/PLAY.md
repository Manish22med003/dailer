# Google Play: Git Dailer 1.0.0

Checked against the code at `24acd37` (rc9) on 2026-12-04. The Play build is
`-Pgitdailer.drive=true -Pgitdailer.signin=true` with Firebase Auth (HANDOFF item 17).
Re-check the **Data safety** section if items 15–17 change what leaves the phone.

## 1. Store listing

| Field | Value |
|---|---|
| App name (≤30) | `Git Dailer: Phone & Contacts` |
| Short description (≤80) | `A calm, private phone app. Smart call tools and AI that run on your phone.` |
| Category | Communication |
| Tags | Phone, Dialer, Contacts, Caller ID, Call blocker |
| Email | support@giantrock.org |
| Website | https://dailer.giantrock.org |
| Privacy policy | https://dailer.giantrock.org/privacy |
| Price | Free, no ads, no in-app purchases |

### Full description (≤4000)

```
Git Dailer is a calm, private phone app for Android. Names and numbers come first, the controls stay out of the way, and the smart features run on your phone.

CALLING
• Dial pad with T9 search across names and numbers, number formatting and last-number recall
• Dual SIM made simple: remembers the SIM for each contact, warns before roaming or international calls
• Speed dial on keys 2–9 and scheduled calls
• Emergency numbers always go straight through

IN CALL
• Full-screen call screen, also over the lock screen
• Mute, hold, keypad, speaker and Bluetooth, add, swap and merge calls
• Call waiting, decline with a quick reply, and "remind me"
• A "return to call" pill on every screen
• Optional: the phone says the caller's name while it rings

RECENTS, CONTACTS AND FAVOURITES
• Grouped call history with filters and a call-back strip for missed calls
• Lock your call history with fingerprint, face or screen lock
• Contacts with private notes, duplicate finder, and vCard export
• Favourites grid, home-screen widget and a quiet-hours tile
• Calling cards: a full-screen photo, GIF or video for each contact

PROTECTION
• Call screening rules: block, silence or warn by number, prefix, country, hidden or unknown callers
• Quiet hours that still let contacts and repeated urgent calls through
• An offline spam score that can warn you, and import of a block list
• Caller name from your network when your operator sends it, and labels for telemarketing and bank number series

INSIGHTS
• Calls Wrapped: your year in calls
• Call statistics by day, week, month and year
• Ask about your calls in plain English, like "missed calls this week"
• Keep in touch and best time to call suggestions

NOTES AND REMINDERS
• After-call notes by voice or text; "call her back Friday at 5" becomes a reminder
• Follow-up reminders with the reason, and snooze
• Minutes from a recording: share a recording made by your phone's own recorder and get a summary and action items, made on the phone

OPTIONAL AI, ON YOUR PHONE
Turn on on-device AI to get contact summaries, smarter decline replies and call briefs. The AI runs on your phone; your calls and contacts are not sent anywhere for it. Every AI result is labelled.

YOUR DATA
• Works without an account
• Optional Google sign-in for Google Drive backup, contact export to Drive and AI features
• Backups go to a "Git Dailer" folder in your own Google Drive
• No ads and no tracking

Git Dailer needs to be your default phone app to show and manage calls and call history. Made by GIANT ROCK.
```

### Release notes (1.0.0)

```
First release of Git Dailer: a calm, private phone app with call screening, notes and reminders, call insights and optional on-device AI.
```

## 2. Graphics

| Asset | Status |
|---|---|
| Icon 512×512 PNG | Not in the repo. Render from `app/src/main/res/drawable/ic_launcher_foreground.xml` on white `#FFFFFF`, 32-bit PNG. See the brand kit: https://claude.ai/artifact/UUCq5NMyVGbbSXMBH9jAnZ |
| Feature graphic 1024×500 | Not made yet. Brand kit: copper mark on white or Mist `#F6F6F8`, "Git Dailer" in Inter 700, a short line ("A calm, private phone app"). No device frames, no small text |
| Phone screenshots (2–8, 9:16, ≥1080 px) | **None in the repo** (no Paparazzi/Roborazzi PNGs are committed). Best: the owner takes them on a real phone (Keypad, Recents, Contact page, In-call, Call statistics, Protection settings) with demo contacts, not real ones. Alternative: the cloud session renders them from a Compose screenshot test |
| Wear OS screenshots | Only if the wear AAB is uploaded in this release |

## 3. Data safety (Play build)

What leaves the phone in 1.0.0 (code check):

| Where to | What | When |
|---|---|---|
| Google / Firebase Auth (GIANT ROCK project `pdf-office-giantrock`) | Google account name, email, profile photo URL, Firebase user ID | Only if the user taps "Continue with Google" (backup, VCF to Drive, AI) |
| Google Drive API (user's own Drive, `drive.file`) | Backup snapshot (settings, rules, reported numbers, private notes, reminders, quick replies, SIM choices, favourites order) and `.vcf` contact exports | Only when the user turns on Drive backup or exports |
| huggingface.co, or the modelscope.cn mirror if Hugging Face fails | A file download (IP address only; no user data) | Only when the user taps "Download AI model" |
| No GIANT ROCK server | Nothing | 1.0.0 makes no Worker calls; that starts in 1.1 |

Answers:

- **Does the app collect or share user data?** Yes (collected; not shared).
- **Personal info → Name, Email address, User IDs:** collected, **optional**, purpose **Account management** (+ App functionality). Not shared. Not processed ephemerally.
- **Contacts:** collected, optional, purpose **App functionality** (VCF export and backup to the user's own Drive, started by the user).
- **App activity → Other user-generated content** (private notes, reminders in the backup): collected, optional, App functionality.
- **Call logs:** not in the Drive backup snapshot, so **not collected**. Re-check if the backup changes (version 1.1 W2 will change this).
- **Encrypted in transit:** Yes (HTTPS for every request).
- **Users can request deletion:** Yes. **Play requires account deletion** for apps with sign-in: an in-app "Delete account" (Settings → Account) **and** a web page, e.g. `https://dailer.giantrock.org/delete-account`. → HANDOFF item 18.
- **Independent security review:** No. **Families policy:** not applicable.
- The AI model download is not user data. Say "the network is used for sign-in, Google Drive and the AI model download" in the privacy policy.

## 4. Permission declarations

| Declaration | Answer |
|---|---|
| **Call log** (READ/WRITE_CALL_LOG) | Core functionality: **Default Phone handler**. Asked only while Git Dailer holds `ROLE_DIALER` (HANDOFF item 15 must be done first). Video ≤30 s: install → "Set up everything" → the system "Set Git Dailer as your default phone app" prompt → Recents showing history |
| **Full-screen intent** (USE_FULL_SCREEN_INTENT) | Calling: incoming-call screen while locked. Dialers qualify |
| **Foreground service type `phoneCall`** | Used by the InCallService while a call is active. Video: place a call → the ongoing call notification and pill → end the call |
| **SMS** | None. "Message" buttons open the user's SMS app (`ACTION_SENDTO`); no SMS permission |
| Other permissions (no form) | CALL_PHONE, READ_PHONE_STATE, READ/WRITE_CONTACTS, RECORD_AUDIO (voice notes, on-device speech), READ_CALENDAR (busy times for decline replies, work calendar), BLUETOOTH_CONNECT, POST_NOTIFICATIONS, USE_BIOMETRIC, VIBRATE, WAKE_LOCK, RECEIVE_BOOT_COMPLETED (re-arm reminders), MODIFY_AUDIO_SETTINGS, FOREGROUND_SERVICE, INTERNET |

**Who records the videos:** the owner, on a real phone. An emulator has no SIM, so it can't show a real call or the default-dialer flow properly. Upload as **unlisted** YouTube videos.

## 5. Content rating (IARC)

Category: **Utility, productivity, communication or other**. Violence, sex, language, drugs, gambling: No. Users interact or exchange content with other users inside the app: **No** (calls go through the phone network; Git Dailer has no chat or sharing between users). Shares the user's location: **No**. Digital purchases: **No**. Expected rating: Everyone / PEGI 3 / 3+.

## 6. Other forms

| Form | Answer |
|---|---|
| Target audience | **18+** (keeps it out of the Families program; it reads call logs and contacts) |
| Ads | No ads |
| News / Government / Financial / Health / COVID | No |
| App access | **Some functionality is restricted**: AI features need sign-in. Note: "All calling features work without an account. To try AI features, tap Continue with Google with any Google account." No test account needed |
| Data deletion URL | `https://dailer.giantrock.org/delete-account` (to publish, see item 18) |

## 7. Release

1. Cloud: HANDOFF items 15, 17, 18, then 16 → unsigned AAB, versionCode 2 / 1.0.0, branch `release/1.0.0-2`, with `mapping.txt` and the merged-manifest permission list.
2. Owner's PC: `sign-dailer.cmd` signs it with the PDF Office upload key (the owner types the password).
3. PDF Office session: upload to **Internal testing**, then add the Play app-signing SHA-1/SHA-256 to Firebase (`com.gitdailer.phone`).
4. The owner tests once, then approves **Production**.
