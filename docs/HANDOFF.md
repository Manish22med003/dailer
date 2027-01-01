# 📅 Daysie links task (cloud, 1 Jan 2027): done, NOT in 1.7.1; goes into the next planned version
Report: `docs/HANDOFF-CLOUD-2027-01-02-DAYSIE-LINKS-REPORT.md`.
- Built: "Add to Daysie" on each reminder (shown only when Daysie 1.5.4+ answers the intent) and the `reminders` path of our provider.
- Who may read `reminders`: Kove (same check, behind Share with Kove) and, by the owner's decision of 1 Jan, a pinned Daysie (this path only, behind the new "Share reminders with Daysie", on by default).
- The "Share with Kove" text no longer says "no names, no notes".
- Missing: Kove's and Daysie's reminders paths, which those apps must ship first.
- No written copy of the 27 Dec agreement exists, so the 26 Dec proposal's columns are used.
- 682 tests, 0 failures, lint clean. Nothing was tried on a phone.

# ✅ READY: 1.7.1 (16), built 2027-01-01 (cloud session). The two-key fix only. This is the one to sign.

Files in `release/1.7.1-16/` (unsigned). On top of 1.7.0 (15) plus commit bd6e35a, nothing else. **Permissions identical to 1.7.0 (15)** (aapt2). Wear: versionCode 100016, versionName 1.7.1. `testDebugUnitTest test :app:lintDebug`: **668 tests, 0 failures** (665 + 3 new), lint clean. **Nothing was tried on a phone.**

| File | SHA-256 |
|---|---|
| git-dailer-1.7.1-16-unsigned.apk | cfc06f90a73c59d3674350b7a7def3d29f51b4954d8574ee0354277ece7981ad |
| git-dailer-1.7.1-16-unsigned.aab | 2ad9b9df6b2438d1d6199757abc07c25a5d47d8cb81f6c7c1743eabf88962525 |
| git-dailer-wear-1.7.1-100016-unsigned.aab | cdb12267d6eab6c0a516da4dfea4f4e48d5598ba557a13c01b7e599e35ea530c |
| mapping.zip | 6cf321377db0b60e4045c2e73d7d7c6fc78b487e4a0837400677e9b2efaa6cf2 |
| mapping-wear.txt | de42ad5fce53c84cbd949466f407ab18f41e35d7521cf60a90cd03bacb2f4917 |

## What changed (the PC's four points)
1. `KoveLink.kt`: `TrustedSigners.KOVE_PLAY_LEGACY` = `36:7A…26:F3` (Kove's V3.0 signer, Android 16 and older) is added to `KOVE_PINS`; `KOVE_PLAY` (F0:46…, V3.2) stays. This one list is used by our provider's caller check, so Kove installed from Play on the owner's Android 14 phone is now let in.
2. `DaysieLink.kt`: `DaysieSigners.PLAY_V32` = `C7:53…AA:86` (Daysie's V3.2 signer, Android 17+) is added to `PINS`; `PLAY` (D6:85…, V3.0) stays.
3. Tests: `KoveContractTest.koveFromPlayIsTrustedWithEitherKey`, `KoveContractTest.dailerOwnPlayKeysAreBothKnown`, `DaysieContractTest.daysieFromPlayIsTrustedWithEitherKey`. Each app is trusted with either key; a stranger, the right key on the wrong package, and Git Dailer's own keys still fail. The existing pin-list test was updated from three to four Daysie pins (`allowListIsTheFourKnownPins`). All were written first and failed before the fix.
4. Git Dailer's own keys for partners: `TrustedSigners.DAILER_PLAY_V32` = `0F:AF…3E:3A` sits beside `DAILER_PLAY` (C6:33…), and `docs/partners/daysie/README.md` lists both. The copy of Daysie's `TogetherContract.kt` in `docs/partners/daysie/` was not edited (it is Daysie's code); Daysie and Kove add 0F:AF… on their side, as the PC said.

## Owner test list
1. Install Kove from Play and Git Dailer 1.7.1 on the Android 14 phone. Kove's Git Dailer features (recent scam contacts, one ask, family) should now get data. In 1.7.0 they got nothing.
2. With Daysie from Play installed: a Daysie away status and a birthday row on Recents still work (Android 14 uses D6:85…, which was already trusted).
3. Android 17+ (if a phone is available): the same two checks. This is what the new V3.2 pins are for.

# ▶▶ FOR THE NEXT BUILD (PC, 2027-01-01): Play signs every app with TWO keys. Add the missing pins
1.7.0 (15) is LIVE on Play (27 Dec). **Don't build just for this.** Put it in the next build; the owner decides when.

Google Play signs each app with a **V3.0 signer** (Android ≤16, SDK ≤36) and a **V3.2 signer** (Android 17+, SDK ≥37). The PC read all of them from Play-installed APKs on the owner's phone with `apksigner verify --print-certs` (1 Jan).

| App | V3.0, Android ≤16 (SHA-256) | V3.2 classical, Android 17+ (SHA-256) |
|---|---|---|
| Kove `org.giantrock.kove` | `36:7A:A9:BD:C5:C6:D3:E5:09:AD:FE:D3:33:1B:1F:B2:52:81:70:30:72:AB:AD:2E:C0:2C:4F:04:E1:65:26:F3` | `F0:46:FC:01:71:46:0F:1A:38:B4:FC:1A:6D:A4:7C:7E:8B:24:5C:8A:D1:B1:4B:0E:A9:AC:C7:BD:E1:88:D7:C5` |
| Daysie `com.pocketcal.app` | `D6:85:39:96:76:29:FF:B9:E8:FC:53:66:52:00:E7:45:D3:81:89:7E:4D:EA:28:68:EA:FE:53:06:CD:69:D0:61` | `C7:53:ED:1A:E6:FE:09:D1:FB:CF:06:CD:02:AF:27:94:4D:E4:F9:0F:3E:67:5A:AF:42:18:BE:51:B6:E4:AA:86` |
| Git Dailer (for partners) | `C6:33:91:14:18:E1:A1:FB:EE:41:92:B9:AE:E0:04:C6:73:12:58:BD:79:07:BF:71:4F:15:42:FE:5F:68:54:A3` | `0F:AF:AB:69:08:8F:08:31:8D:F9:93:78:EF:7D:89:3A:21:74:59:53:83:A1:6D:4F:A0:5B:C2:10:0C:76:3E:3A` |

**Bug in 1.7.0:**
- `KoveLink.kt` trusts only Kove's Android 17+ key (`KOVE_PLAY` = F0:46…).
- `DaysieSigners.PLAY` holds only Daysie's Android ≤16 key (D6:85…).
- The owner's phone is Android 14, so **Git Dailer rejects Play-installed Kove today** (fail closed: no data, no crash). On Android 17+ it would reject Daysie.

**Fix (change nothing else):**
1. `KoveLink.kt`: add `KOVE_PLAY_LEGACY = "36:7A…26:F3"` to `KOVE_PINS`, and keep F0:46.
2. `DaysieLink.kt`: add `PLAY_V32 = "C7:53…AA:86"` to `PINS`, and keep D6:85.
3. Tests: each app is trusted with either key, and a stranger still fails.
4. Git Dailer's own partner pins: wherever Git Dailer tells partners its key (the docs/partners copy, TOGETHER notes), list both C6:33… and 0F:AF….

The PC tells Kove and Daysie to pin Git Dailer's 0F:AF… as well.

# 🔑 FROM THE PC (2026-12-27, owner away): Daysie Play key + notes on 1.7.0

1. **`DaysieSigners.PLAY` = `D6:85:39:96:76:29:FF:B9:E8:FC:53:66:52:00:E7:45:D3:81:89:7E:4D:EA:28:68:EA:FE:53:06:CD:69:D0:61`** (Daysie com.pocketcal.app, production vc10, read via the Play API `generatedApks`; the same call returns Git Dailer's known C6:33…54:A3, so the method is verified).
   Put it in the trust list and add a test. Without it the Daysie link fails closed on every Play install.
2. **UPDATE 27 Dec evening: versionCode 14 is now USED.** The owner chose to test the 26 Dec build (adf634a) through Play **internal testing**, so vc14 is on the internal track. **Build the final as 1.7.0 (versionCode 15)**, not 14, with item 1 + the Wi-Fi-only change. Put the files in `release/1.7.0-15/`.
3. **Owner decision (27 Dec): the automatic AI download runs on Wi-Fi ONLY.**
   - Change the auto-download job to an unmetered network (WorkManager `NetworkType.UNMETERED`), never mobile data. If the phone is on mobile data, wait quietly; no prompt, no error.
   - Keep the user's manual "Download now" button as it is today. Change only the automatic trigger, nothing else (no-regressions rule). Add a test that the automatic job requires UNMETERED.
   - Still waiting for the owner: diagnostics upload: server `/api/diag` + `migrate-1.7.sql` deploy + privacy + Data safety need the owner's OK (via PDF Office) before 1.7.0 ships.
4. **Reminders:** still waiting for the Kove and Daysie answers. Don't build.

# 🤝 FROM THE PC (2026-12-27): Kove + Daysie help for the cloud (answers to "FOR THE PC SESSION: one Reminders list")

1. **Daysie repo access:** the PC copied Daysie's link contract into **`docs/partners/daysie/`** (TogetherContract.kt, TogetherProvider.kt, TogetherContractTest.kt + README; source manish22med003/pocketcal). Read it there; it isn't compiled.
   Daysie IS the same package `com.pocketcal.app` and the same authority `com.pocketcal.app.together` (renamed 24 Dec; same signing keys).
   The owner can also attach the repo `manish22med003/pocketcal` to your session for full access.
2. **Daysie's Play app-signing SHA-256** (`DaysieSigners.PLAY`, empty today):
   - The PC will read it from the Play install on the owner's phone and add it here. Keep the TODO and the fail-closed behaviour until then.
   - Known pins: shared upload 3D:EA…0B:73, Git Dailer Play C6:33…54:A3, Kove Play F0:46…D7:C5.
3. **Reminders proposal:** sent to both sessions, which will answer in `Z:\GIANTROCK\_handoff\dailer\FROM-KOVE-reminders.md` / `FROM-DAYSIE-reminders.md`. The PC relays the answers here.
   - Kove note: `_handoff\kove\FROM-GITDAILER-2026-12-27-reminders.md`.
   - Daysie note: `_handoff\pocketcal\…`.
   - **Don't build the reminders contract until it's agreed.**
4. **Kove contract v3:** Kove's side is NOT built yet (the Kove repo on the PC is at 22 Dec). Git Dailer's v3 side stays as shipped in 1.6.0 (it falls back to v2/none).
5. **Live now:**
   - 1.6.0 (13) is in Production.
   - The round-6 AI is published (models.giantrock.org/dailer manifest v6, min_app_version 13).
   - Google sign-in on Play installs is fixed (the Play SHAs are in Firebase).
   - Your 26 Dec work on `ccr-4a762fe2-ff3o1j` (improvements + Daysie link v1) goes into the NEXT single build. The owner rule: one upload when everything is complete.
# ▶▶ FOR THE PC SESSION: one Reminders list across Git Dailer, Kove and PocketCal/Daysie (proposal, 2026-12-26)

**Owner asked (26 Dec):** "Talk to Kove and PocketCal/Daysie to integrate for reminders." The cloud session cannot
message those sessions and has no PocketCal repository (Kove's `gccera/safetext` is attached read-only), so this is a
proposal for the PC to relay. **Nothing is built yet on any side.** Git Dailer will build its part once the columns
are agreed.

**Goal for the user:** Git Dailer's Reminders page (today: only call-back reminders, usually empty) also shows what
the other two apps know, and a call-back reminder made in Git Dailer shows on the PocketCal/Daysie day.

**What each app has today**
- Git Dailer: table `reminder` (`kind` CALLBACK | FOLLOW_UP, `number`, `lookupKey`, `displayName`, `note`, `dueAt` ms, `done`). Alarm and notification are ours.
- Kove: bill reminders (`bills/BillReminders.kt`) and dates found in messages (`core.common.reminder.ReminderCandidate`, handed to the calendar by intent). No provider exposes them.
- PocketCal: `TogetherContract` v1 (`status`, `occasions`), read-only, PocketCal → us. No reminders path.

**Proposed contract (read-only providers, same trust rule as today: caller's signing certificate is checked on every call, fail closed)**

1. Git Dailer adds path `reminders` to its existing provider (contract v4). Rows that are not done and due within 30 days:
   `id`, `kind` (`callback` | `follow_up`), `due_at` (ms), `name` (nullable), `number` (nullable), `note` (nullable), `updated_at`. `notifyChange` on every insert, done or delete.
   Readers: PocketCal/Daysie (shows them on the day) and Kove (may show "you promised to call back" in the chat with that number).
2. Kove adds path `reminders`: bills and message dates the user accepted.
   `id`, `kind` (`bill` | `message_date`), `due_at` (ms), `title`, `number` (nullable, the sender), `amount` (nullable, text), `updated_at`.
3. PocketCal adds path `reminders?days=n` to `TogetherContract` (VERSION 2): the user's own reminders and tasks with a time.
   `id`, `kind` (`reminder` | `task`), `due_at` (ms), `title`, `updated_at`.
4. Each app only reads. Each keeps its own alarm; a reminder is never rung twice: the app that owns the row rings, the others only list it with the owner's name ("from Kove"). Tapping a foreign row opens the owning app (`deep_link` column, optional).

**Questions the PC should put to the Kove and PocketCal sessions**
- Are these columns right for you? Anything you cannot give (Kove: are bill amounts allowed to leave the app, even on the phone)?
- Which settings switch gates it on your side? Git Dailer will reuse "Share with Kove" for Kove and add one switch for PocketCal.
- PocketCal: is "Daysie" the same package (`com.pocketcal.app`) and the same signing certificate, or a new one to pin?
- Data safety: everything stays on the phone (provider to provider), so no Play form change is expected. Confirm.

**Git Dailer work once agreed (cloud):** provider path + tests, a reader for each app (like `PocketCalReader`), the
Reminders page listing all three sources, HANDOFF READY note. No new permission is needed.

---
# ✅ READY: 1.7.0 (15), built 2026-12-27 (cloud session). This is the one to sign.

Files in `release/1.7.0-15/` (unsigned). versionCode 15 because 14 is used by the internal test. **Permissions identical to 1.6.0 (13)** (aapt2); manifest changes: `<queries>` gains `us.zoom.videomeetings`, the Daysie comment. 665 tests, 0 failures; lintDebug clean. **Nothing was tried on a phone.**

| File | SHA-256 |
|---|---|
| git-dailer-1.7.0-15-unsigned.apk | d8e3e17277ba9d825d78cad71e8f20b6361aee1919a36000a791054943bb80ab |
| git-dailer-1.7.0-15-unsigned.aab | e597bb0ad839a6aad9f7ec1fb33bf40e9f6709c20334760182c400c302d57ad9 |
| git-dailer-wear-1.7.0-100015-unsigned.aab | 393e997ed7cb041e5ee11a0db65bfd493f1aa5466b103876fc6e33bfb9205441 |
| mapping.zip | 16841bba9b49b8fcac135e97de2d551acc1b91da718ac84907e65539b2c287d5 |
| mapping-wear.txt | de42ad5fce53c84cbd949466f407ab18f41e35d7521cf60a90cd03bacb2f4917 |

`release/1.7.0-14/` holds the 27 Dec morning rebuild (4d3debe), which had the silent-download side effect below; don't ship it. The internal-test build is adf634a.

## On top of the 26 Dec work (asked by the PC, 27 Dec), nothing else changed
1. **`DaysieSigners.PLAY`** = `D6:85:39…D0:61` is in the trust list (`data/local/.../DaysieLink.kt`). Test `DaysieContractTest.daysieFromGooglePlayIsTrusted`.
2. **Automatic AI download: Wi-Fi only, otherwise exactly like the user's own.** The download uses Android's `DownloadManager` (no WorkManager job), so the rule is `setAllowedOverMetered(false)`. Three modes in `ModelDownloadNetwork`: `USER` (shown, any network), `AUTOMATIC` (shown, Wi-Fi only; `ModelDownloader.startAuto()`, called from `GitDailerApp` after sign-in), `UPDATE` (unseen, Wi-Fi only; as before). The automatic one shows progress in Settings ("waiting" while on mobile data), reaches Done and switches the AI on when installed.
   - **Tap on Download / the switch while the automatic one is queued:** held back for Wi-Fi → it is cancelled and started again on any network (the user asked). Already running on Wi-Fi → left alone, progress kept. Progress cannot be carried across the restart: DownloadManager cannot change a queued request's network rule. In practice a download held back for Wi-Fi has usually not started.
   - Tests: `ModelDownloadNetworkTest` (4: Wi-Fi only, user on any network, shown like the user's own, tap restarts only a download waiting for Wi-Fi). The DownloadManager calls themselves are not run in a test.

## Diagnostics upload: NOT switched off in this build (owner has not approved the server/privacy part)
The code is kept as it was. The switch "Diagnostics to improve services" is ON by default, so after a crash the app tries `POST https://dailer.giantrock.org/api/diag` at the next start. Until the Worker route is deployed the server answers not-found, nothing is stored, and the report is dropped (not retried). The app makes that request whether or not the server is ready. If the owner wants the app silent until approval, it needs one small change (default the switch to off, or skip the send); say so and it is a rebuild.
Before 1.7.0 ships with it on: deploy `server/src/diag.ts` + the route in `index.ts`, run `server/migrate-1.7.sql`, update the public privacy policy and the Play Data safety form. `docs/PRIVACY.md` is updated.

## Still open
- Reminders contract: NOT built (waiting for Kove and Daysie).
- Switching On-device AI off deletes the model; on downloads it again (any network, because the user asked).

## What changed (owner's list, 26 Dec)
- **Recents:** "Show numbers" switch (⋮ menu and Settings; default off). One Sparkle icon opens Insights.
- **Insights + Call statistics are one screen** (`InsightsHubScreen`): tabs Summary | Statistics, story bubbles on top ("This week", the year) opening a full-screen story (`StoryPlayer`). Summary is cards with icons: 3 number tiles, people as swipeable cards, week tiles with icons. Statistics tiles have icons. Statistics stays Pro.
- **Ask about your calls:** mic button (the phone's speech screen), the heard question is asked at once.
- **Smart quiet hours card:** "Turn on" button sets quiet hours to the suggested hours.
- **Relationships + Daysie:** a person whose name matches a Daysie birthday/anniversary in the next 31 days shows a cake icon and the date (`DaysieContract.matchOccasions`).
- **Contact page:** summary always open, one small card per fact with an icon (`BriefFacts`); "Best time to call" card on top with Call (inside the window) or Remind me (schedules for the next window); custom dates saved as `20200210` show as a date; Calling card row says "Contact photo" instead of "Off" when the contact has a photo; wish switches lost their second line (ⓘ).
- **Calling card:** picture looks (Original, B&W, Warm, Cool, Vivid, Fade), in the editor and on the calling screen (photos and GIFs, not videos). Stored inside the existing `font` column ("HEAVY/MONO"): no database migration.
- **Own ringtones:** 10 tones made by `tools/ringtones.py` (pure synthesis, nothing borrowed) in `core/ui/res/raw`. Contact → Ringtone opens the app's chooser (listen, pick, "More from this phone"). Settings → Ringtones adds a tone to the phone's ringtone list ("On this device") and opens the phone's sound settings; the app cannot set the phone-wide ringtone itself without a new permission.
- **Settings:** second lines removed (ⓘ dialogs instead) on Account, Calls from other apps, Scam shield, Smart features, Backup, About, Licences, Diagnostics, Quick responses; sign-out is an icon top right; Zoom added to calls from other apps; quick response editor is a sheet with preview and suggestions; Duplicates page rebuilt with "Link all" / "Ignore all"; Drive connects by itself when Google backup is switched on; "Error report" page moved into About.

## Owner test list
1. Recents ⋮ → Show numbers on/off. Sparkle → Summary / Statistics tabs; tap "This week" and the year bubble.
2. Statistics → mic → ask "missed calls this week".
3. Insights → Smart quiet hours → Turn on; check Settings → Spam & protection → Quiet hours.
4. A contact with calls: summary cards show without tapping; Best time card → Call / Remind me.
5. Contact with Wedding/Engagement/Bday custom dates: shown as dates.
6. Calling card → pick B&W → Done → receive a call from that contact.
7. Contact → Ringtone → listen, pick "Sunrise", get a call from them. Settings → Ringtones → pick one → phone's ringtone list shows it under On this device. **The tones were never listened to by a person; judge the sound.**
8. Sign in on a fresh install: AI model starts downloading alone; switch off → model removed.
9. Settings → Backup: switch Google on, Drive connects without the extra row.
10. Settings → Duplicates: Link all.
11. With Daysie installed: a birthday in Daysie for a contact shows on Recents (today/tomorrow) and on Insights → Relationships.

# 📅 Daysie link v1 (cloud session, 2026-12-26, branch `daysie-link-v1`): in 1.7.0 (14)

Daysie is the GIANT ROCK calendar, called PocketCal until now. Its package `com.pocketcal.app` and authority `com.pocketcal.app.together` keep the old name on purpose, and its rows still say `source = "pocketcal"`. Everything else on our side is named Daysie (`DaysieLink.kt` with `DaysieContract` + `DaysieSigners`, `DaysieReader.kt`, `DaysieSync.kt`). On top of 1.6.0 (13); version name and code not changed; no new permission, no manifest change (the `<queries>` entry was already in 1.6.0).

**Contract:** Daysie's `TogetherContract` VERSION 1, read-only, one way Daysie → us: `version`, `status`, `occasions?days=n` (details in the "PocketCal link v1" section at the end of this file).

**Trust (fail closed).** We read Daysie only when it is installed AND `hasSigningCertificate` says yes for one pin in `DaysieSigners.PINS` (checked before every read). No match, no signature, a malformed pin or any exception = treated as not installed.
| Pin | SHA-256 |
|---|---|
| `DaysieSigners.RELEASE` (the first release key, from the PocketCal days) | `E1:8E:33:4F:47:F1:5E:A6:5D:3E:45:A7:59:13:1D:AA:31:57:98:9A:22:10:01:2E:43:90:D7:53:0E:3A:64:7B` |
| `TrustedSigners.SHARED_UPLOAD` (shared GIANT ROCK upload key, test builds; the same constant the Kove link uses) | `3D:EA:A3:46:9E:B1:8A:3E:4C:B1:1A:6B:FD:AF:A9:E1:4F:5B:03:10:58:DA:CF:D0:E0:E6:AE:78:73:E7:0B:73` |
| `DaysieSigners.PLAY` (Daysie's Play app-signing key) | **EMPTY, ignored while empty** |

**Owner: fill `DaysieSigners.PLAY`** in `data/local/.../DaysieLink.kt` with the SHA-256 from Play Console → Test and release → App integrity → App signing (Daysie). Until then a Daysie installed from Google Play is not trusted and the link is off for it. Daysie's side already allows us with the Dailer Play key or the shared upload key.

**What landed:**
- Away status, unchanged rule: `leave` → Out of office, `holiday` → On holiday, `travel` → Travelling, with "back tomorrow / on Monday / on 5 January", under **Follow my calendar** (assistant on). Order: driving, Daysie away, calendar busy, sleeping.
- New, `app/.../DaysieSync.kt` (started in `GitDailerApp`, same shape as `KoveFamilySync`): a ContentObserver on Daysie's `status` URI while the assistant and Follow my calendar are on and a trusted Daysie is installed. A change runs `AssistantRepository.applyCalendar()` 2 s later. The 30-minute sync and the assistant page still run it as before. Only while our process is alive; a Daysie installed after the app started is noticed at the next app start or switch change (until then: the 30-minute sync).
- New, Recents: one row under the phone-contact birthday card (same GroupedSection row, Cake / Star icon, soft "Call" pill) when Daysie has a birthday or anniversary **today or tomorrow** and **exactly one** phone contact has exactly that name (letter case and extra spaces aside) and a number. "🎂 Rahul turns 30 today", "🎂 Rahul's birthday is tomorrow", "🎉 Asha's anniversary is today". Tap the row or the pill = call through the normal call path (`CallLauncher`, so SIM choice and confirmations apply). No contact, two contacts with that name, or the contact's birthday is already in the birthday card: nothing is shown. Hidden while searching or filtering, like the birthday card. Read each time Recents is shown. Pure rule: `DaysieContract.suggestion()`.
- Privacy: nothing read from Daysie is stored, logged or sent. The occasion lives in the Recents view model's memory only. The one thing that goes on is what Follow my calendar already did: the assistant status itself (state + back-on day), saved in the profile and sent to the assistant server like any status; never a holiday name, title or person's name.

**Tested:** JVM unit tests only. `DaysieContractTest` (15: parsing, allow-list match / no match / empty placeholder ignored / case and colons, suggestion rules), `AutoStatusTest` (the 3 away tests, renamed). `./gradlew testDebugUnitTest test :app:lintDebug :app:assembleDebug` on 2026-12-26: **633 tests, 0 failures** (625 + 8 new); lint 0 errors (163 warnings, of which 4 are in new lines and of kinds the project already carries: 2 PluralsCandidate on "turns %d today / tomorrow", 2 UseKtx on `Uri.parse`); debug APKs assemble. No release build was made.
**NOT tested:** nothing ran on a phone or against a real Daysie. Not checked: that the pins match a real Daysie install; that the observer fires across the two apps; the Recents row on a screen; whether Daysie's occasion `name` is the bare person's name (if Daysie sends "Rahul's birthday" as the title, no contact matches and nothing shows).

# ✅ READY: 1.6.0 (13), all 9 items + common_words.txt (cloud session, rebuilt 2026-12-24)

Files in `release/1.6.0-13/` (unsigned). Permissions identical to 1.5.1 (12); the only manifest change is `<queries>` com.pocketcal.app. 625 tests, 0 failures; lintDebug clean. Not tried on a phone, and the ONNX file itself is not run in the JVM tests (the Python reference ran it; the Kotlin is checked against those scores).

| File | SHA-256 |
|---|---|
| git-dailer-1.6.0-13-unsigned.apk | 49e5007f2c0b3633197accbe37ecac94c24067b5c3ea0a4db38897e6572a3031 |
| git-dailer-1.6.0-13-unsigned.aab | 4eeed5bc9659e69a10b72a8a05f4556c6fee3b2f2cb7ddc1ae3cd700f7276566 |
| git-dailer-wear-1.6.0-100013-unsigned.aab | f872664ea43a458bf7f191f67f4f156ce708eb108594499da51b4d2702536a76 |
| mapping.zip | c42c50df473cca30aae699f207d0d168e2372a411ca334e1bee6d29b0d9df570 |
| mapping-wear.txt | de42ad5fce53c84cbd949466f407ab18f41e35d7521cf60a90cd03bacb2f4917 |

## Items 1-7: AI round 6 reader, layout as data
- `core/ai/.../heads/HeadsPrepare.kt` (parser), `HeadsGuardrails.prepare()` + the round 3+ `historyResult` (direction/outcome), `HeadsModel` (uses prepare.json when present; without it the round 2 path, unchanged).
- Golden: `HeadsGoldenR6Test` on 223 questions through model-r6 (`golden/gen_r6.py`): masked input, token ids and decoded answer all equal to Python. `HeadsGoldenTest` (r2) and the r5 contact golden still pass. `HeadsPrepareTest` (7).
- Pandey = पांडे, Singh = सिंह ported. Nothing else changed in `reference-r6/guardrails.py` (doctor rules were already in).
- **common_words.txt (SigmaTab 3365e81):** the app reads it from the downloaded model folder, named by `history.common_words` in prepare.json; nothing is bundled in the APK. Goldens regenerated with the file present: `HeadsGoldenR6Test` (223 rows) and the new `ContactGoldenR6Test` (the r5 contact set run on reference-r6 with the list) both equal Python. A round 2 model (no prepare.json) runs without the list, as before. **Publish `common_words.txt` in `dailer/r6/` and list it in the manifest `files`** (SHA-256 `7375cc52a38e9881e6ba6100210f1a93b14d037407a09e436f36e4ccd3aac023`, 14,356 bytes); if prepare.json names it and it is missing, the model is refused.

### prepare.json schema (version 1)
**The r6 file is ready: `ml/dailer-heads/model-r6/prepare.json`** (SHA-256 `686659959b6d7fa10ac3e919563bdc1390091d7ce3e5c835f831a618b78aeed4`). Upload it and `common_words.txt` to `dailer/r6/` and list both in the manifest `files` like the other four.

```json
{
 "prepare_version": 1,
 "round": 6,
 "heads_enabled": ["history"],
 "history": {
  "normalize": "words_v1",
  "max_tokens": 64,
  "masks": [
   {"token": "<per>", "reader": "contact"},
   {"token": "<period>", "reader": "period"},
   {"token": "<range>", "reader": "duration_range"},
   {"token": "<dur>", "reader": "duration"}
  ],
  "decode": "direction_outcome_v1",
  "common_words": "common_words.txt",
  "heads": {
   "intent": ["TOP_BY_CALLS", "TOP_BY_TIME", "COUNT", "TALK_TIME", "LONGEST", "LAST_CALL", "LIST", "NONE", "ABSTAIN"],
   "period": ["NULL:0", "DAY:0", "DAY:-1", "WEEK:0", "WEEK:-1", "MONTH:0", "MONTH:-1", "YEAR:0", "YEAR:-1"],
   "direction": ["NULL", "INCOMING", "OUTGOING"],
   "outcome": ["ANY", "MISSED", "REJECTED"],
   "tags": ["O", "B-PER", "I-PER", "B-MIN", "I-MIN", "B-MAX", "I-MAX"]
  },
  "temperature": 1.96,
  "threshold": 0.5251
 }
}
```

| key | meaning |
|---|---|
| `prepare_version` | must be 1. Any other value: the model is refused and the installed one stays. |
| `heads_enabled` | `"history"` in the list = the model may answer call-history questions. Not listed = its output is ignored and the rules decide. Other names are ignored (replies always use the plain rules). |
| `history.normalize` | `"words_v1"` = `guardrails.words()`. |
| `history.max_tokens` | 8-512. |
| `history.masks` | `{token, reader}` pairs. Readers the app has: `contact` (find_contact), `period` (read_period spans), `duration_range` ("between" pair), `duration` (each duration). Token = `<a-z_>` up to 16 letters. Leave a reader out and its words stay in the text. |
| `history.decode` | `"direction_outcome_v1"` = reference-r6 `history_result`. |
| `history.heads` | output name → labels in the model's order, for `intent`, `period`, `direction`, `outcome`, `tags`. Must equal run.json `labels`. Labels are read by name, so order and count may change. Period labels are `UNIT:offset` (NULL/DAY/WEEK/MONTH/YEAR). An intent the app does not know = "not a query" (rules answer). |
| `history.common_words` | optional file name in the model folder: one word per line, `#` comments. Words never matched to a contact by a part of its name or by spelling alone (a whole label still matches). Named but missing = refused. |
| `history.temperature`, `history.threshold` | optional; without them calibration.json `history` is used. |

- Unknown keys are ignored.
- Refused (old model kept): unknown version, normalize, decode or reader; a direction/outcome/tag/period label the decoder cannot read; a head the ONNX file does not output; run.json disagreeing.
- **Needs a new app:** a new reader (a new kind of mask), a new normaliser, a new decoder or a new head the decoder must combine. **Needs no new app:** new weights, thresholds, labels reordered or added to intent/period, other mask tokens, dropping a mask, max length, switching the head off.

## Item 8: Kove contract v3 (our side)
- Provider: `version` (3), `ask?numbers=&days=`, `family`; `recent`, signer check and pins unchanged. Reader: `version()` falls back to v2; 1 s timeout; any failure = no data.
- Contact page → Ask: "When did X last contact me?" merges our last call with Kove's last SMS; newest wins ("…was a message on Mon 7 Dec").
- Family mode: read from Kove at start and on change; newer `updated_at_ms` wins (also for off). `unknown_callers` is never copied.
- **Share with Kove** switch (Scam shield & family, on by default; turning off explains in a dialog). Off = `ask`/`family` serve nothing and we don't read Kove.
- Open: `notifyChange` fires for family/share changes only (not for each new call or scam signal); the merge is in the contact ask only, not Stats → Ask; the switch shows even without Kove; family mode turned on from Kove does not switch on big buttons.

## Item 9: Daysie link v1 (PocketCal at the time)
Merged `pocketcal-link-v1` as it was; its tests pass. Read at the 30-minute sync and when the assistant page opens (no observer yet).

## Owner test list
1. Update over 1.5.1; app opens, calls work, Stats → Ask answers as before (round 2 model still installed).
2. Stats → Ask without a model (Smart features → Remove Git Dailer AI): "missed calls yesterday", "calls longer than 30 minutes" still answer.
3. After SigmaTab publishes r6 with `min_app_version: 13`: on Wi-Fi the model updates by itself within a day (or Remove, then Get). Then try: "पांडे को कल कितनी कॉल की", "सिंह की मिस्ड कॉल", "doctor sahab ko kab call kiya", "calls between 5 and 10 minutes last month", "parsoon kitni calls aayi", "calls last to last week".
4. A phone still on 1.5.1 keeps round 2 after the manifest bump.
5. Kove (once its v3 side is built): contact → Ask "When did Rohan last contact me?" after an SMS from Rohan newer than his last call. Turn family mode on in Kove → it is on in Git Dailer; turn it off here → off in Kove. Share with Kove off → neither happens.
6. Without Kove installed: nothing changes, no errors.
7. Daysie on leave today + Call assistant on + Follow my calendar on → assistant status "Out of office, back on …". Daysie not installed → no change. (1.6.0 (13) trusts only Daysie's first release key; the wider list is on `daysie-link-v1`.)
8. 1.5.1 fixes still hold: custom decline message opens; keypad keeps the number when the SIM sheet is dismissed.

# ▶▶ NOW: BUILD 1.6.0 (versionCode 13, wear 100013): AI round 6 reader, layout as DATA (owner, 2026-12-23)

1.5.1 (12) passed the owner's test and is in Play review. **Do not touch working features.** No new permissions. Failing test first.
Source: SigmaTab's round 6 is on `origin/ai/dailer-heads` commit **42a1791** (`ml/dailer-heads/model-r6/` + `reference-r6/` + README).
Note from SigmaTab (on the PC): `Z:\GIANTROCK\_handoff\dailer\FROM-SIGMATAB-2026-12-23.md`, summarised here.

**Owner decision:**
- **Round 6 = beta for CALL-HISTORY questions only.** Held-out: history 94.7% (fresh 94.2%), wrong query shown 4.2%.
- **Replies stay on the plain rules.** Model+rules is worse there: first reply not wrong 96.6% vs 98.3%, and it stays silent when it should in only 6/33 cases vs 27/33 for the rules.

**Build ONE app update that makes the model's input layout DATA, not code**, so r7, r8… and any layout change ship through Cloudflare with no new app:
1. **`prepare.json` next to the model** (in `dailer/r<N>/`, listed in the manifest like the other files; required for round 3+, absent = round 2 behaviour). It describes everything `reference-r6/common.py prepare()` does:
   - normalise and lowercase rules;
   - masking tokens (`<per>`, `<period>`, `<dur>`, `<range>`, …) and which reader fills each;
   - field order, separators, max length;
   - the head list with their labels, temperatures and thresholds (or point to calibration.json);
   - **`"heads_enabled": ["history"]`**: only enabled heads may answer. A disabled head's output is ignored, and the rules decide.
   - Unknown keys are ignored, unknown versions are refused, and the old model is kept.
2. **Decoder for round 3+ outputs** (direction/outcome/status heads instead of `type`), driven by `run.json` and `prepare.json`. Keep the round 2 path exactly as it is (phones on 1.5.x keep r2).
3. **The output check** accepts a model when its outputs match what `prepare.json` declares (no hard-coded r2 list for r3+).
4. **Port `reference-r6/guardrails.py`'s new rules:** Pandey = पांडे and Singh = सिंह (spelling map). Doctor rules are already in 1.5.1. Align anything else r6 changed and list it.
5. **Golden test on model-r6:** Kotlin vs Python on the r6 golden set (generate like `golden/gen.py` / `gen_r5_contacts.py`): token ids, masked input, every head, and the decoded answer. The r2 golden test must still pass.
6. **min_app_version:** this build is 13 (`1.6.0`). Phones below that ignore r6 via the existing manifest rule.
7. Stats → Ask must still answer with the rules when the model is missing, refused or below threshold (same order as today).

**Also in 1.6.0 (owner, 23 Dec: "APK uploaded once, when everything is complete", so carry ALL pending app changes):**
8. **Kove contract v3: owner said YES.** Build the Git Dailer side exactly as in the "📝 PROPOSAL: Kove contract v3" section below:
   - `version`, `ask?numbers=&days=` (K2 one ask) and the family path (K5).
   - Same authority, same in-code signer check and pins; v2 `recent` unchanged.
   - Fall back to v2 when Kove has no `version` path.
   - "When did X last contact me?" merges Git Dailer calls + Kove SMS (newest wins).
   - Family mode is set up once and read by the other app.
   - The PC sends the contract to the Kove session for Kove's side.
9. **PocketCal link v1: owner said YES.**
   - Merge branch `origin/pocketcal-link-v1` (b76c6ca: PocketCalContract/Reader, `<queries>` com.pocketcal.app, leave/holiday/travel → assistant status under "Follow my calendar", state + dates only).
   - Finish it to the same standard (tests green). The `<queries>` entry is the only manifest change; no permission.

**Done means:**
- Tests + lint green, permissions identical to 1.5.1.
- Unsigned phone AAB + APK + wear AAB in `release/1.6.0-13/`.
- READY above this with:
  - the exact `prepare.json` schema + an example for r6;
  - a test list for the owner;
  - push.
- After the owner tests it and 1.6.0 is live, the PC tells SigmaTab to publish `dailer/r6/` (+ prepare.json) and bump the manifest with `min_app_version: 13`.

---

# ✅ READY: 1.5.1 (12) quality pass (cloud session, 2026-12-23)

Files in `release/1.5.1-12/` (unsigned; sign as usual). Permissions identical to 1.5.0 (11). 578 tests, 0 failures; lintDebug clean. Not tried on a phone (no emulator here).

| File | SHA-256 |
|---|---|
| git-dailer-1.5.1-12-unsigned.apk | 421ddfb89c46c79fb78e7eb32d460531ffc835e1125417a82b1c27d0856c3494 |
| git-dailer-1.5.1-12-unsigned.aab | ec58f2f12b5543bd1247aff548767247fcdbc1dd546d5d22a46315a01c8deecf |
| git-dailer-wear-1.5.1-100012-unsigned.aab | 6c0324ac697e949581ad512d98a0f22fff1912fbe5e6b1fad508b6f85ba79895 |
| mapping.zip | 3a0abaa673f2d742cc3d02e81ab7f8011abe1f529d15135096321c2dc37b312c |
| mapping-wear.txt | de42ad5fce53c84cbd949466f407ab18f41e35d7521cf60a90cd03bacb2f4917 |

Also carries the read_period fixes and the round 5 rules (first APK with them).

**Fixed (found by a code review of every area):**
- **Call screen:** "Custom message" on an incoming call never opened; Redial bar and busy auto-redial closed after ~2 s; no call screen when notifications or the incoming channel are blocked; call screen is now portrait only (End button vanished in landscape); scam card, brief and replies are judged again once the contact is known; voice answer no longer loops on recogniser errors; caller announcement can't speak after answering or over a live call; slide-to-answer has a TalkBack label.
- **Keypad / calls:** typed number is kept until the call is really placed; "Delete from history" asks first and says how many calls; TalkBack "+" on 0 no longer eats a digit; "Calls longer than 30 minutes" lists the calls; a contact named "The …" no longer hijacks questions; contact talk-time totals cover all calls (was the latest 50); private numbers are left out of the missed-call digest and labelled in stats.
- **Git Dailer AI download:** Cancel really cancels; a model that fails to install is not re-downloaded daily; no polling while a Wi-Fi update waits; no "0 B / -1 B"; a **Remove Git Dailer AI** row; the download rows show even with an imported model.
- **Call assistant:** a scheduled call can't stick on "Calling…"; deleting the newest note doesn't mark old notes new; the on/off switch ignores double taps, finishes after leaving the page and restores forwarding when turned on; the schedule form survives rotation; the 9am–9pm window is India time and a late call moves to 9:00 next day; Plans shows an error with Try again; a wish that can't be scheduled says so.
- **Conversations:** unreadable audio ends in "failed" with Process again (was an endless spinner); reminders: today works, past days blocked, old reminder cancelled, Track sets none.
- **Settings:** backup restore keeps missed-call digest, app calls, slide to answer; block-list import runs off the main thread; larger tap targets; TalkBack labels from resources.

**Left as is (say if wanted):** restore still marks onboarding done; hard-coded English in Insights/ContactAsk sentences (only English ships); retention delete-all keeps reminders (documented behaviour); segmented tabs stay 36dp; wish time is read as India time on a phone abroad.

# 🌐 Git Dailer AI hosting is LIVE (PC, 2026-12-21)

- `https://models.giantrock.org/dailer/manifest.json` (version "2", min_app_version 11) points to `dailer/r2/{model_int8.onnx,tokenizer.json,run.json,calibration.json}` in R2 bucket **statz-ai-models** (the bucket behind models.giantrock.org). Bytes = `origin/ai/dailer-heads` model-r2, SHA-256 verified after upload.
- The owner downloaded it in 1.5.0 on 21 Dec with no errors.
- New model: upload to `dailer/r<N>/` FIRST, then replace `dailer/manifest.json` with a higher version (the app updates on Wi-Fi). Only after it passes 95% on the held-out test.

# 🧠 Round 5 AI rules in the app: all 4 done (cloud session, 2026-12-21)

`ml/dailer-heads/reference-r5/` (PC, 4f2b1f4) is merged and ported into `core/ai/.../heads/HeadsGuardrails.kt`. Not in an APK yet: it goes into the next build.
1. **Contact matching:** ported exactly from `reference-r5/guardrails.py`.
   - Family relations in both scripts (mama, chachu, naniji, jija, bua, मौसी…), matched after the honorific ("मामा जी" → Mama).
   - sahab / saheb / sahib / saab are honorifics.
   - Latin name spellings on contact labels only (Bunty, Pinky, Chowkidar, Credit), and anusvara before p/b/m (प्लंबर = Plumber).
   - Deepak vs Deepika: the last vowel decides.
   - A contact saved only as a title ("Bhaiya", "Sir") is used only when no named contact fits, unless the name sits next to it ("Bunty bhaiya").
   - Everyday Hindi words and duration units are never a contact.
   - **Test:** `ContactGoldenR5Test` compares Kotlin with Python on 205 questions, 65 written names and 71 spellings (`ml/dailer-heads/golden/gen_r5_contacts.py`). All match. On 43 of the questions round 5 answers differently from round 2.
2. **Owner rule "doctor" / "doctor sahab"** (one Dr contact = that contact) and **the "Dr." title tie-break:** kept from 4fd328e (`ContactMatchR5Test`).
   - `reference-r5` does not have these two rules. The golden test allows exactly these differences: Python asks, and the app picks the doctor.
   - **PC:** please add both rules to the Python reference so training and the app agree.
3. **Time words:** done in fb07210 (`ReadPeriodTest`); also in reference-r5.
4. **Reply threshold:** `HeadsGuardrails.replyStatus` (`ReplyThresholdTest`).
   - At or above `calibration.json` → `reply.threshold` (after its temperature), the status head names the situation.
   - Below it, or with `null` (round 2), the rules decide.
   - `STATUS_LABELS` and `statusInput` follow `reference-r5/common.py`.
- **Still needed before a round-5 model can be downloaded by the app (needs a new APK, not only the manifest):**
  - A round 3+ model reads masked text (`prepare()`: `<per>`, `<period>`, `<dur>`, `<range>`) and has direction/outcome/status heads instead of `type`.
  - The app decodes round 2 only. It refuses any other model (the output check), and the old model stays.
  - To do: port `prepare()` and round-3 `history_result`, and wire `replyStatus` to the status head. This needs the round-5 `model_int8.onnx`, `tokenizer.json`, `run.json` and `calibration.json` on GitHub for the golden test.
  - Set `min_app_version` in the manifest to that app version.

# 📝 PROPOSAL: Kove contract v3 (K2 "one ask", K5 "family mode across both apps"), for the owner to relay to the Kove session (gccera/safetext docs/TOGETHER.md)

**Unchanged from v2:**
- The authorities: `com.gitdailer.phone.recent_scam_contacts` and `org.giantrock.kove.recent_scam_contacts`.
- The access rules: read-only, exported with no manifest permission, and the caller is checked in code on every call (`Binder.getCallingUid` → packages → `hasSigningCertificate(pkg, sha256, CERT_INPUT_SHA256)`).
- The same three pins in `TrustedSigners`. Access fails closed with a SecurityException.
- The `recent` path and its columns, so a v2 reader keeps working.
- No text and no names. Numbers are E.164. Nothing leaves the phone.

**New in v3:** three paths on the same authority.
1. `version`: one row, column `version` (INTEGER, 3). A v2 app has no such path and throws `IllegalArgumentException`, so the reader falls back to v2 behaviour.
2. `ask?numbers=<E164>[,<E164>…]&days=<n>` (K2 "one ask"):
   - One row per number the other app has anything for; no row when it has nothing.
   - At most 10 numbers per query. `days` defaults to 30, maximum 365.
   - The asking app resolves a contact to its numbers itself, asks its own data and the other app's, and merges the results. Example: "When did Rohan last contact me?" gets the call from Git Dailer and the SMS from Kove, and the newest wins.

   | column | type | meaning |
   |---|---|---|
   | `number` | TEXT | E.164, as asked |
   | `last_at_ms` | INTEGER | newest contact in either direction (call for us, SMS for Kove); NULL if none in the window |
   | `last_direction` | TEXT | `in` \| `out` \| NULL |
   | `count_in` | INTEGER | incoming calls (us) / received SMS (Kove) in the window |
   | `count_out` | INTEGER | outgoing calls / sent SMS in the window |
   | `count_missed` | INTEGER | missed + rejected calls (us); always 0 for Kove |
   | `talk_s` | INTEGER | total talk seconds (us); 0 for Kove |
   | `verdict` | TEXT | as in v2 (`scam`\|`spam`\|`blocked`\|`otp_recent`\|`bank_recent`) or NULL |
   | `reason_code` | TEXT | v2 reason codes, or NULL |
   | `source` | TEXT | `dailer` \| `kove` |

   Counts and times only: no message text, no names, no call notes. The answer is computed on demand and never stored by the other app.
3. `family` (K5 "family mode across both apps"): exactly one row.

   | column | type | meaning |
   |---|---|---|
   | `enabled` | INTEGER | 1 or 0 |
   | `family_number` | TEXT | E.164 of the family member, or NULL (no name: each app shows the number, or its own contact name for it) |
   | `unknown_callers` | TEXT | `assistant` \| `silence` (Git Dailer); `filter` \| `none` (Kove: what it does with unknown senders) |
   | `scam_alert` | INTEGER | 1 = alert the family member on a scam warning |
   | `updated_at_ms` | INTEGER | when the user last changed any of these in that app |
   | `source` | TEXT | `dailer` \| `kove` |

   - One setup in either app: each app reads the other's row when it starts and on change, and uses whichever has the newer `updated_at_ms`. Turning it off is also a change: `enabled=0` with a newer time wins.
   - Each app keeps its own copy, and nothing is written into the other app, because both providers stay read-only.
   - `unknown_callers` applies only to the app that owns it. The other app takes `enabled`, `family_number` and `scam_alert`.

**Change notify:**
- Each app calls `notifyChange` on `.../recent`, `.../family` and `.../ask` when its data changes.
- The other app listens with a `ContentObserver`; package visibility comes from the `<queries>` entries both apps already have.
- No broadcasts.

**Reader rules:**
- Never block the UI.
- Time out after 1 s.
- A failure, SecurityException or missing path means "no data", never an error shown to the user.

**For the owner (OK needed before building v3):**
- (a) K2 lets each GIANT ROCK app see call and SMS counts and times for numbers the other app asks about, on the phone only. Is that OK as is, or behind a switch "Share with Kove / Git Dailer" (on by default, under Scam shield & family)? Recommendation: the switch, on by default.
- (b) K5 shares the family member's number between the two apps on the phone. OK?
- (c) The Kove session must confirm the column names and its `unknown_callers` values. Nothing is built until both sessions agree. Git Dailer's side is about half a day after agreement.

---

# ✅ READY: 1.5.0 (11) (cloud session, 2026-12-19)

**versionCode 11 / 1.5.0, wear 100011.** Unsigned files are in `release/1.5.0-11/`; sign them on the PC. Don't upload to Play from here. **Nothing here was tested on a device.**
**Tests:** 540 unit tests, 0 failures, 0 errors (`testDebugUnitTest` plus the JVM modules' `test`). `lintDebug` is clean.
**Permissions vs 1.4.0 (10):** identical (`aapt2 dump permissions`).

| File | SHA-256 |
|---|---|
| git-dailer-1.5.0-11-unsigned.aab | 40662fa68f888395c562c982ec85c21b764f52a6123259d33a13c02f7f61fcdc |
| git-dailer-1.5.0-11-unsigned.apk | 94aa35598f832a44f9f3a603f3fc7508dfa6bf837b56bbe07f1e3c29a814cdc3 |
| git-dailer-wear-1.5.0-100011-unsigned.aab | 97b750595f269ea3d81b7602dddcbe873f65bf95e7d90890427289c6564db6ae |
| mapping.zip | f2ba976ffb23ac2b548e9113907d6ceb59b45bb6ef09b49f0145831fbe3bc7a2 |
| mapping-wear.txt | de42ad5fce53c84cbd949466f407ab18f41e35d7521cf60a90cd03bacb2f4917 |

## A. Git Dailer's own model replaces the Qwen download (343 MB → ~20 MB)
- `core/ai/.../heads/`:
  - `HeadsTokenizer`: the Unigram tokenizer from `tokenizer.json`.
  - `HeadsGuardrails`: `guardrails.py`'s readers and the decoding, ported to Kotlin.
  - `HeadsModel`: ONNX Runtime 1.32.0 with 64 tokens. It takes the labels from `run.json` and the temperature and threshold from `calibration.json`.
  - `HeadsManifest`: the manifest format and its checks.
- **Round 2 vs round 3:** the model in `model-r2/` is round 2. It reads plain text and has one `type` head.
  - `reference/guardrails.history_result` is round 3: masked input, and direction and outcome heads.
  - So the app decodes round 2 (`r2_result` in `ml/dailer-heads/golden/gen.py`). The code readers are unchanged, and `read_outcome` still overrides the type.
  - A downloaded model must have the outputs intent, period, type and tags, and the same labels. Otherwise it is refused and the old one is kept.
  - A round-3 model needs `prepare()` ported and a new app version. Set `min_app_version` accordingly.
- **Tests:** `HeadsGoldenTest` compares Kotlin with Python on 206 generated questions (English, Hinglish, Hindi and odd inputs). Token ids, every code reader and the decoded answer all match. There are also `HeadsManifestTest` and `HeadsQueryTest`.
- **Order in Stats → Ask:**
  1. The rules answer when they are confident.
  2. Otherwise the model answers, only when AI is on and it is above the 0.9236 threshold.
  3. Otherwise the existing generative engine (Gemini Nano or an imported model) is tried.
  4. Otherwise "not understood".
  - Smart replies keep the rules.
- **Updates without a new APK:** the app reads `https://models.giantrock.org/dailer/manifest.json`.
  - The first download starts when the user taps it, on any network. After that it checks once a day at app start and downloads a newer version on **Wi-Fi only**.
  - Every file's size and SHA-256 are checked, then the new version is loaded and asks one question before it becomes active. On any error the old model stays.
  - `min_app_version` can be a versionCode (`11`) or a versionName (`"1.5.0"`).
  - **The manifest and the files must be live on models.giantrock.org** before users tap "Get Git Dailer AI"; until then the download shows "didn't finish".
- **Qwen:** the download and the onboarding AI step are removed. The Settings → Smart features download is "20 MB". Qwen models that are already installed or imported keep working.
- **Size:** ONNX Runtime adds about 15 MB per phone. The universal APK is 77 MB (was 51 MB). ONNX Runtime ships for ARM only (`jniLibs.excludes` on x86/x86_64), so both files stay under GitHub's 100 MB limit. On an x86 emulator the model fails to load and the rules answer.

## B. Reply language and Hindi reply gender (`docs/tasks/hindi-reply-settings.md`)
- Settings → Safety shows **Reply language** (English / Hinglish / Hindi). For Hinglish or Hindi it also shows **How should replies in Hindi sound?** (Neutral / Male / Female). The bank is `data/local/src/main/assets/reply_bank.json`.
- Situation rules (prayer, hospital, travel, sleep): the assistant has the new statuses at hospital, in prayer and in class. The calendar's automatic status is now "busy".
- Step 5 (model ranking for replies) is not built: `calibration.json` has no reply threshold ("keep the rules").
- **Check before shipping:** the server and the Sarvam agent must accept `at_hospital`, `in_prayer`, `in_class` and `busy`. An old app reads an unknown name as "unavailable".

# ✅ READY: 1.4.0 (10) (cloud session, 2026-12-11)

**versionCode 10 / 1.4.0, wear 100010.** Unsigned files are in `release/1.4.0-10/`; sign them on the PC. **Nothing here was tested on a device.**
Only the owner's 1.4 asks were done; nothing else in 1.3.0 was changed.
What was tested: **491 unit tests, 0 failures** (new: NameMatchTest, ContactSearchWordsTest, ScheduleLogicTest, WebScheduledJsonTest, Migration7To8Test), and `lintDebug` is clean. Server: `tsc --strict` clean, and the inline web scripts pass `node --check`.
No existing test was changed. The new setup guide keeps "Welcome to Git Dailer" and "Not now" (skip everything) on its first page, as 1.3.0 had.

**Permissions vs 1.3.0 (9):** **identical** (`aapt2 dump permissions`). No new permission. Scheduled calls use an inexact alarm (no exact-alarm permission) plus WorkManager.
**New manifest entries:** the receivers `com.gitdailer.feature.assistant.ScheduledCallReceiver` and `com.gitdailer.feature.assistant.WishActionReceiver`, both not exported.
Workers (no manifest entry): `ScheduledWakeWorker`, `ScheduledCallWorker` and `ScheduledResultWorker` (once each, as calls come due), and `WishPlannerWorker` (every 6 h).
**DB:** v8 adds two tables, `assistant_job` (scheduled calls) and `auto_wish` (contacts wished every year), through the new migration `MIGRATION_7_8`. The older migrations are untouched.

## What's new, and how to test it (per item)
1. **Search by separate words.** Contacts and Recents search now also match when every word you type starts a word of the name, in any order. "syk amit" and "amit syk" both find "SYK AO Amit kumar"; the old matching still works as before.
   - Test: save a contact as "SYK AO Amit kumar", then search "syk amit", "amit syk" and "ao ku".
2. **Guided setup for new users** (first run, or Settings → Support → **Setup guide** to see it again)
   - Pages: Welcome → default phone app → permissions → calls from other apps (notification access) → sign in with Google → download the on-device AI → done (checklist).
   - Every page explains why, can be skipped, and moves on by itself once the step is done. "Not now" on the first page and "Skip setup" at the top skip everything.
   - Test: clear app data (or use Setup guide), then go through each page. Check that each step really changes, and that skipping leaves the app usable.
3. **Teams (or any app) installed only in the work profile**
   - Cause found: the app name and icon were looked up in the personal profile only, so a work-only app (Teams) was treated as a normal mobile call.
   - Fix: it now also looks in the work profile (LauncherApps, no permission), and shows the badged name ("Work Teams") and icon. Tapping opens the work app.
   - Limit: if your company's work-profile policy stops personal apps from reading work notifications, Android never delivers them and no app can see those calls. The log line `AppCallListener` now shows `work=true` for work notifications.
   - Test: get a Teams call in the work profile. It should show in Recents as Teams (work). If nothing shows, check logcat for `AppCallListener ... work=true`. If that line never appears, the work policy is blocking it.
4. **Scheduled assistant calls** (Call assistant → **Scheduled calls**, or "Schedule for later" on Ask my assistant to call)
   - Set the date and time, the reason or message, and reply needed (yes/no) with Hindi or English. Add one or more people by typing a number or picking from contacts.
   - With more than one person, the same message goes to everyone, unless you write an own message for someone.
   - Calls go one at a time, at least 3 minutes apart, only between 9 am and 9 pm IST. If the line is busy, it tries again (3 tries, 5 minutes apart).
   - The list has three sections:
     - **Upcoming:** edit, reschedule or cancel.
     - **Waiting for result.**
     - **Done:** status, the reply and the summary, matched from the call note. Remove is available here.
   - Calls scheduled on the web show in the same list (cancel only).
   - Limits:
     - The phone must be on with internet at the time.
     - Android may delay the alarm by a few minutes in deep sleep (no exact-alarm permission).
   - Test: schedule two people 5 minutes from now. Both should be called about 3 minutes apart. Check the status and reply after the calls. Then try edit, reschedule and cancel on a new one.
5. **Birthday and anniversary wishes** (Call assistant → **Wishes**, plus a switch on the contact page)
   - "Ask me 3 days before" (on by default): a notification with **Schedule** / **Ignore**. Schedule books a wish call on the day at your chosen time (default 10:00, 9 am–9 pm). Ignore does nothing.
   - Contact page → "Wish their birthday every year" / "anniversary": the wish call is booked automatically every year, without asking. Shown only when the assistant is on and the contact has that date saved.
   - The Wishes page also has: the next 30 days with Schedule now, the list of contacts wished every year, the time, the language, and the message text ({name} is replaced).
   - Test: give a contact a birthday 3 days from today. Within about 6 hours the notification should come (the check runs every 6 hours, and at once when you turn on an "every year" switch). Tap Schedule and check it in Scheduled calls. Also try the "every year" switch on a contact with a birthday today or tomorrow.
6. **Name to use** (Ask my assistant to call, scheduled calls, wishes)
   - A "Name to use" field per person. It starts as the name saved in your phone and can be changed (e.g. "Amit ji"). The assistant says this name, not the saved one.
7. **Ask my assistant to call, and scheduled calls, on the web** (`/app` → **Assistant calls** tab, needs the server deploy below)
   - People (number, with contact suggestions), name to use, own message, the message, reply needed, language. Then **Call now**, or **Later** with a date and time → Schedule.
   - The list below shows the scheduled calls with status, reply and summary, and has Edit/reschedule, Cancel and Remove.
   - Web-scheduled calls are placed by the server (every-minute cron), so the phone does not need to be on. They also show in the app's Scheduled calls list.

## For the PC: server deploy (1.4)
1. Run `server/migrate-1.4.sql` on the live D1 (new table `scheduled_calls`).
2. In the Worker config, add the every-minute cron next to the daily one: `"triggers": { "crons": ["30 21 * * *", "* * * * *"] }` (server/README.md is updated).
3. Optional: set the var `PUBLIC_ORIGIN` (default `https://dailer.giantrock.org`).
4. Copy `server/src/*.ts` and deploy. The new routes are `GET/POST /api/scheduled` and `PUT/DELETE /api/scheduled/<id>`. `POST /api/call` behaves as before.
No Sarvam prompt change is needed: the name to use goes in the existing `contact_name`.

---

# ✅ READY: 1.3.0 (9) (cloud session, 2026-12-08)

**versionCode 9 / 1.3.0, wear 100009.** Unsigned files are in `release/1.3.0-9/`; sign them on the PC. **Nothing here was tested on a device.**
What was tested: **411 unit tests, 0 failures**, and `lintDebug` is clean. No existing test was changed to make it pass: `MigrationTest` only gained new DB-name constants.

**Permissions vs 1.2.1 (8):** **identical** (`aapt2 dump permissions`, 26 entries, no new runtime or install-time permission).
**New manifest entries:**
- the provider `.RecentScamContactsProvider`, authority `com.gitdailer.phone.recent_scam_contacts`. It is exported with no permission and checks the caller in code (Kove contract v2).
- `<queries><package android:name="org.giantrock.kove"/></queries>`.
- the receiver `com.gitdailer.feature.assistant.AutoStatusReceiver` (not exported). It listens for `ACL_CONNECTED` and `ACL_DISCONNECTED` to re-check "Driving" when a car kit connects. It uses BLUETOOTH_CONNECT, which the app already asks for.
- Workers (no manifest entry): `CloudSyncWorker` runs daily, `AutoStatusWorker` runs once per Bluetooth change.

**DB:**
- v7 adds two tables, `scam_signal` and `shared_spam`, through the new migration `MIGRATION_6_7`.
- `MIGRATION_5_6` is now idempotent. It reads `PRAGMA table_info` first, then does one of three things: adds the column, rebuilds the table with `DEFAULT 0`, or does nothing. It is tested with a v5 DB that already has `outgoing`.

## What's new, and how to test it (per item)
Pro items are scam shield, why card, busy replies and family mode. They use the existing Pro check, so everyone has them during the free year. Everything else is free.
All new switches are under **Settings → Scam shield & family**, which is new and sits under Protection. Nothing in the 1.2.1 screens changed apart from the additions below.

1. **Auto status: driving / sleeping** (both switches **off** by default)
   - What it does:
     - "Driving" turns on while the phone is in car mode, or while a car-audio or hands-free Bluetooth device is the audio output (Android 12+, using the BLUETOOTH_CONNECT permission you already granted).
     - "Sleeping" turns on during your sleep hours (default 23:00–07:00), or when Do Not Disturb is on between 21:00 and 09:00.
     - Priority is driving, then meeting (calendar), then sleeping.
     - Your own status comes back afterwards, unless you changed it in the meantime.
     - It is checked when you open the assistant page, every 30 minutes, and 20 s after a Bluetooth device connects or disconnects.
   - Test:
     - Turn on Driving and connect the car (or turn on car mode). Within about 30 s the assistant's status should read Driving. Call your assistant number from another phone: it should say you are driving.
     - Disconnect: your old status should be back.
     - Turn on Sleeping, set the sleep hours to cover now, then open the Call assistant page: the status should read Sleeping, back after the end time.
   - Not done:
     - **ACTIVITY_RECOGNITION was not added.** Owner question: do you want real "in a vehicle" detection without Bluetooth or car mode? That needs this new runtime permission.
     - DND's own "Driving" rule can't be read without notification-policy access, so it is not used.
2. **Web call history, contacts and export** (switch **off** by default, consent dialog, needs sign-in)
   - What it does: Settings → Scam shield & family → "Call history on the web", then "I agree". Once a day, and shortly after you switch it on, the phone copies the last 90 days of calls (number, name, time, length, type; hidden numbers are skipped) and your contacts (names and numbers).
   - Switching it off deletes everything from the server.
   - Web `/app` has new tabs:
     - **Calls**, with All and Missed filters, a Call button, Export CSV and Delete everything;
     - **Contacts**, with search, Call, WhatsApp, Export VCF and Export CSV;
     - **Appointments**.
   - Test (after the server is deployed):
     - Turn it on, wait a minute, open dailer.giantrock.org/app, then check Calls and Missed against your phone's Recents.
     - Open Contacts, search, and try Call and WhatsApp. Export the VCF and import it into Google Contacts.
     - Turn the switch off and reload: the web page should be empty.
3. **Business mode** (Call assistant → Your details → Business)
   - What it does:
     - "Business mode" with an FAQ list. The assistant answers from it.
     - "Book appointments" with booking hours.
     - When the agent books a slot, the note shows a green "Appointment: …" chip, and the slot appears on the web Appointments tab.
   - Test: needs the Sarvam prompt change (below). Then turn it on, add two FAQ lines, call the assistant and ask one. Ask to book a time.
4. **Scam shield, live warning on the calling screen** (Pro, **on**, on the phone only, no recording, no microphone)
   - What it does: an orange card under the caller details while the call rings and during it. It warns about:
     - "digital arrest"
     - police / CBI
     - courier / customs
     - "account blocked"
     - KYC
     - "Never share an OTP"
   - Where the warnings come from:
     - The pattern warnings above come from what that caller said to your AI assistant, if it answered them before.
     - "Never share an OTP" also shows when Kove saw a bank/OTP SMS in the last 10 minutes and an unsaved number is now calling.
     - "This caller sent you a scam text" / "Kove flagged a text from this number N min ago" (Kove scam SMS, last 24 h).
     - "You blocked this number in Kove".
     - "Reported as spam by other Git Dailer users" (the shared list).
     - "Looks like a spam caller" (the existing spam score).
   - Serious warnings add: "Don't share OTPs, PINs or pay anyone. Hang up if unsure."
   - It only warns: it never blocks or hangs up. Contacts only get a warning for a real scam signal (assistant transcript or Kove scam SMS).
   - Test:
     - Have a second phone (not a contact) call your assistant number and say "this is CBI, your parcel has drugs". Then call you from that phone: the card should say police/CBI.
     - With Kove 1.0.3 installed: send that phone's fake-KYC SMS to yourself, then get a call from it within 24 h. The card should read "Kove flagged a text … N min ago".
5. **Caller "why" card** (Pro, **on**)
   - What it does: under the existing "Last talked…" card, while the call rings, it shows:
     - "You said you'd call back (in 20 min)" when a call-back reminder is pending for this number;
     - "Last call with your assistant 2 days ago · Delivery" plus "AI note: …" (the assistant's note, labelled AI) and "Asked you to call back after 5 pm".
   - Test:
     - Decline a call with "I'll call you back in 10 min", then have the same number call again: the promise line should show.
     - For a number that reached your assistant before, the AI note should show.
6. **Busy replies and an automatic reminder** (Pro, **on**)
   - What it does: when a decline message promises a call back, a reminder is set by itself. The time comes from the text: "in 10 min", "in an hour", "after 5 pm", or 30 min for "call you back / later". The reply's own time wins.
   - When Kove is installed, the reply opens in Kove. If that fails, it opens in the normal SMS app.
   - Test:
     - Decline with "I'll call after 5 pm": Settings → Reminders should show a reminder at 5 pm.
     - With Kove installed: the reply should open in Kove.
7. **Family / elderly mode** (Pro, **off**)
   - What it does:
     - Turning it on also turns on the big-button layout; you can turn that off under Appearance.
     - Only saved contacts ring. Emergency numbers, numbers you allowed or called recently, and a second call within 3 minutes always ring.
     - Others go to the assistant if it is set up with busy forwarding on that SIM (switch "Others go to the assistant"). Otherwise they are silenced and still logged.
     - Set a family member (name and number). On a serious scam warning, the card shows "Text <name>" and "WhatsApp". Each opens your SMS app or WhatsApp with a ready message, and you tap Send. No SMS permission is used.
   - Test:
     - Turn it on and call from an unsaved number: the phone should not ring (or the call goes to the assistant). A contact should ring normally.
     - Call twice within 3 minutes from the unsaved number: the second call should ring.
8. **Shared spam list**
   - Download is **on**, warn-only. "Share my spam reports" is **off**, with a consent dialog, and needs sign-in.
   - What it does:
     - Once a day, with battery not low, the phone downloads the list delta into Room.
     - An unsaved caller on the list rings with "Caution: reported by other users" plus the scam card.
     - With sharing on, your Spam marks (number only, reason "spam_marked") are sent. Turning it off deletes your reports from the server.
     - Server: a number joins the list after 3 or more different users report it within 30 days. 1600-series (registered banks and services) is never listed. 140-series stays an on-phone rule as before.
   - Test (after deploy):
     - With three test accounts, mark the same number as spam with sharing on, then wait for the server's daily cron, or run it.
     - Next day (or clear app data), a call from that number should show the caution.
- **Kove (contract v2, exactly as agreed):**
  - Our read-only provider returns `number|verdict|reason_code|at_ms|source`:
    - suspicious/spam calls from screening, last 30 min;
    - your Spam marks and exact block rules, 180 days;
    - scam patterns the assistant heard (`assistant_flagged`).
  - Callers are checked on every query (`hasSigningCertificate`, SHA-256), and access fails closed. The three pins are in `TrustedSigners.kt`. We read Kove v2 and v1.
  - K1 (cross-channel shield), K3 (one block list, read side), K4 (busy reply via Kove) and K7 (the contextual scam card) are done.
  - Test: install Kove 1.0.3, then mark a number as spam in Git Dailer. Kove should see it. A non-Kove app querying our provider gets a SecurityException.

## Later (not in this build, on purpose)
- **K2 "one ask"** and **K5 "family mode across both apps"**: both need new provider paths beyond the agreed contract v2 (`recent` only). Agree a v3 with the Kove session first.
- **K6** (one web, link header): spec says later.
- 8(c) open-data allow-list (in-mob-prefix, government helplines): optional; not added.
- ACTIVITY_RECOGNITION driving detection: owner question above.

## For the owner's OK before release (Data safety / privacy)
- **Call logs + Contacts: collected, optional (off by default, consent), for app functionality, not shared.** This is web call history: 90 days on the GIANT ROCK server, deletable from /app or by turning the switch off.
- **Phone numbers you mark as spam: collected, optional (off by default, consent), linked to the account, used for the shared spam list, not sold.**
  Only numbers reported by 3 or more users are published, without who reported them.
- Update the privacy page for both. The call-log declaration is unchanged (READ_CALL_LOG was already declared).

## For the PC: server deploy
1. Run `server/migrate-1.3.sql` on the live D1 (new tables: calllog, web_contacts, spam_reports, spam_list).
2. Copy `server/src/*.ts` (new `spam.ts`) and deploy. `/api/spam/list` is public and already covered by `run_worker_first: /api/*`.
3. Optional test: `server/test/spam.test.ts` (tsc + node). It passed here.

## For the PC: Sarvam prompt (inbound agents, both voices)
- New on-start variables:
  - `business_mode` ("true"/"false")
  - `faq` (the owner's "question? answer" lines)
  - `booking_on`
  - `booking_info` (when bookable)
  - `booked_slots` (upcoming, "YYYY-MM-DD HH:MM; …")
- When `business_mode` is true: answer only from `faq` and `shareable_info`, and keep it short.
- When `booking_on` is true: offer a time within `booking_info` that is not in `booked_slots`, then confirm it once.
- Output variables to add:
  - `appointment_at` ("YYYY-MM-DD HH:MM", India time)
  - `appointment_note` (what for, max 100 chars)
- Status words already exist: `availability` = `driving` / `sleeping`, with `back_on` like "after 7:00 AM". Please make sure both are spoken naturally.
- Nothing else in the prompts needs to change.

---

# ▶▶ NOW: BUILD 1.3.0 (versionCode 9, wear 100009). Owner said GO on 2026-12-08

1.2.1 (8) fifth build is final and passed the owner's test (incl. "Ask my assistant to call" end to end, after the PC fixed the server's
Sarvam key). Build the whole of "📋 NEXT UPDATE (1.3)" + "1.3 also: Git Dailer + Kove together" below, in ONE build. Read both sections; they are the spec.

**Context that changed since the plan was written:**
- **The GIANT ROCK Play account is TERMINATED (8 Dec); an appeal is pending.** Build normally (AAB + APK), but: don't add or change Play Billing products;
  keep the existing Pro check as is (first year free, so everyone is Pro today). Release will be via Play if the appeal wins, else a website APK (owner decides).
- The Kove link: pin BOTH the shared upload cert SHA-256 (the PC-signed installs everyone has today) AND each app's Play app-signing SHA-256
  (values: ask the PC in READY if not in the repo; do NOT guess). Kove's side is built by the Kove session; the contract is below; don't change it.
- Server work goes in `server/` (the PC copies it to dailer-site and PDF Office deploys). Sarvam agent prompt changes: the PC does them, so list what you need in READY.

**Rules (owner, strict):**
- Do NOT change any working 1.2.1 feature, screen, text or default unless an item below needs it. No regressions. Failing test first for logic.
- **No new runtime permission without the owner's OK.** Item 1 driving: use signals we already have (car Bluetooth if the permission is already
  granted, Android Auto/car mode, DND "Driving" mode). If real driving detection needs ACTIVITY_RECOGNITION, do NOT add it: list it in READY as a question.
  Bedtime: the app's own sleep hours + DND schedule. Item 4 scam shield: no recording / no new mic permission.
- Item 8 shared spam list: build it with the **"Share my spam reports" switch OFF by default** + a consent screen; the download of the shared
  list (warn-only) can be on. The owner must OK the Data safety/privacy change before release, so list it in READY.
- **DB:** new migrations only (v6→7…); never edit an existing one. Also make `MIGRATION_5_6` idempotent (PRAGMA check before the ALTER, test with a
  v5 DB that already has `outgoing`). The owner's phone crashed once on this.
- Pro gating per "Plan placement" (scam shield, family mode, why card, busy replies = Pro; the rest free).
- Keep the speed work (baseline profile); extend it to the new screens.
- If something can't be done safely, ship the rest and mark it "later" in READY. Don't block the build.

**Kove contract, agreed with the Kove session on 2026-12-08 (this REPLACES the "knownSigner" wording in the section below):**
- `signature|knownSigner` exists only from API 31 and degrades to plain `signature` on 29–30, which would lock out an app with a different
  app-signing key. So **export our provider WITHOUT a manifest permission** and check the caller in code on EVERY call:
  `Binder.getCallingUid()` → packages → `PackageManager.hasSigningCertificate(pkg, sha256, CERT_INPUT_SHA256)` against a pinned list; fail closed (SecurityException).
- Our provider: authority `com.gitdailer.phone.recent_scam_contacts`, path `recent`, read-only. Pins: Kove's Play app-signing SHA-256, the shared upload SHA-256 (+ our own).
  Pins (public cert fingerprints; keep them in ONE editable list, e.g. `TrustedSigners.kt`, because app-signing keys sit in the suspended Play account and may change):
  - Kove Play app-signing: `F0:46:FC:01:71:46:0F:1A:38:B4:FC:1A:6D:A4:7C:7E:8B:24:5C:8A:D1:B1:4B:0E:A9:AC:C7:BD:E1:88:D7:C5`
  - Shared upload key (the PC checked it against the signed 1.2.1 APK): `3D:EA:A3:46:9E:B1:8A:3E:4C:B1:1A:6B:FD:AF:A9:E1:4F:5B:03:10:58:DA:CF:D0:E0:E6:AE:78:73:E7:0B:73`
  - Git Dailer Play app-signing (our own, for completeness): `C6:33:91:14:18:E1:A1:FB:EE:41:92:B9:AE:E0:04:C6:73:12:58:BD:79:07:BF:71:4F:15:42:FE:5F:68:54:A3`
  Allowed callers = package `org.giantrock.kove` signed by one of the first two (and our own package).
- Kove's provider: `content://org.giantrock.kove.recent_scam_contacts/recent` (no permission; it checks us in code). Contract VERSION 2 columns, used by BOTH apps:
  `number` (E.164) | `verdict` (`scam`|`spam`|`blocked`|`otp_recent`|`bank_recent`) | `reason_code` | `at_ms` | `source` (`kove` / `dailer`).
  Kove reason codes: fake_kyc, account_block, refund_bait, electricity_cut, job_offer, fake_customer_care, otp_request, brand_impersonation,
  lookalike_link, user_blocked, none. Ours add: spam_marked, spam_series, scam_pattern, assistant_flagged, user_blocked.
  Windows: Kove scam/spam SMS 24 h, blocked 180 days, otp/bank recent via `?minutes=` (default 10, max 60). Ours: suspicious/spam calls 30 min, blocked 180 days.
  Read Kove's VERSION 1 too, if it's what's installed (columns _id|number|display|reason="blocked_in_kove"|blocked_at), treating it as verdict=blocked.
- No text, no names, nothing off the phone. SMS reasons to our D1 are still NOT approved.

**Done means:** all tests + lint green (no existing test edited to fit), permissions diff vs 1.2.1 (8) listed (ideally none), new manifest entries listed,
unsigned phone AAB+APK + wear AAB in `release/1.3.0-9/`, a "✅ READY: 1.3.0 (9)" section above this with a per-item test list for the owner, push.

---

# ✅ READY: 1.2.1 (8) FIFTH build: only two fixes, nothing else touched (cloud session, 2026-12-08)

Still **versionCode 8 / 1.2.1**. Replaces the files in `release/1.2.1-8/`. **Not tested on a device.**
1. **Answer/Decline pulse no longer hard rings:** a soft glow (filled radial gradient, no outline) swells out from each button and fades;
   slower (2.6 s) and fainter. With reduce motion: a still soft halo.
2. **Ask my assistant to call ("Deliver a message") refused:** a number typed in by hand during setup was saved only on the phone, so the server
   had no number for the account and refused every outbound call as "not active". Now, when a call is refused like that and the server says the
   account is active but has no number, the app links the phone's number (same `POST number` as picking it from the list) and retries once.
   If the server won't link it, the app says "Your assistant number isn't linked to your account yet…".
   **Server (deploy from the PC):** `POST call` now answers `{"error":"no_number"}` (still 404) when the account is active but has no number,
   instead of "not_active". If the owner's number is not in the `numbers` table as unclaimed, link it on the server side (set `users.number`).
- Tests + lint green; permissions identical to 1.2.0 (7).

# 📱 PC device check of the FOURTH build (2026-12-08 01:05, owner's OnePlus)

- Signed with the upload key and installed. Start-up (`am start -W`, 5 runs): third build 300–333 ms (avg 320) → fourth build 288–307 ms (avg 294), about 8% faster.
- Owner's earlier test of the third build: all PASSED except tapping a WhatsApp call (now D). Waiting on the owner to check D on the phone.
- **For 1.3 (don't rebuild 1.2.1 for this):** `MIGRATION_5_6` crashed ONCE on the owner's phone at 00:11 with
  "duplicate column name: outgoing". The phone had v5 from the SECOND build (where 4→5 had been edited to add `outgoing`). Only the owner's
  test phone ever had that DB, and Play users go 4→5→6, so there's no user impact. In 1.3 make 5→6 check `PRAGMA table_info(app_calls)` before the ALTER (idempotent), with a test.

# ✅ READY: 1.2.1 (8) FOURTH build: third device test items D and E (cloud session, 2026-12-08)

Still **versionCode 8 / 1.2.1** (wear 100008). Replaces the files in `release/1.2.1-8/`. **Not tested on a device.**
The desktop's "▶▶ NOW: 1.2.1 (8) third device test" section was **not on origin** when this was built (the desktop's local commits
have still not been pushed: on the PC run `git pull` first, then push-dailer.cmd). Items follow the owner's forwarded screenshots.
Nothing else was changed.

- **D. Tap a WhatsApp call in Recents = call back on WhatsApp.** For a saved contact the app uses the contact's WhatsApp call data row
  (`vnd.com.whatsapp.voip.call`, else `vnd.com.whatsapp.video.call`) with ACTION_VIEW + setPackage("com.whatsapp"), exactly like WhatsApp's own
  entry on the contact card. Same for WhatsApp Business (`w4b`), Signal, Telegram and Google Meet when they put a call row on the contact;
  Teams has none. Otherwise it opens the chat (notification link) or the app with the toast **"Open WhatsApp to call back"**.
  Long-press still offers **"Open in WhatsApp"** (opens the chat) and **"Remove"**. Tests: voice row before video, other apps' rows ignored, intent goes only to that app.
- **E. Speed/smoothness, zero UI/feature/behaviour change.** Added a baseline profile for Git Dailer's own code and coroutines
  (`app/src/main/baseline-prof.txt`): Android compiles those classes ahead of time (at Play install; for a sideloaded APK through
  ProfileInstaller, which was already in the app) instead of interpreting them the first time each screen opens.
  **Measured here:** profile in the release APK **13,906 → 17,236 bytes (same in the AAB's bundle metadata for Play)** (before it held only the libraries' own profiles; none of the app's code).
  **Not measured here:** start-up time. No emulator in the cloud, so there are no real before/after timings. Safety valve: no code path was touched, so this carries no behaviour risk. Owner/desktop, to measure on the phone:
  1. install the build, open it once, wait about 1 min, then `adb shell cmd package compile -m speed-profile -f com.gitdailer.phone`
  2. 5 times: `adb shell am force-stop com.gitdailer.phone` then `adb shell am start -W -n com.gitdailer.phone/.MainActivity`, note `TotalTime`
  3. compare with the same steps on the previous APK.
  Every existing test passes unchanged.

- `testDebugUnitTest` + `lintDebug` green: **382 tests, 0 failures** (5 new for D; no existing test edited).
- Checked: versionCode 8 / 1.2.1; **`aapt2 dump permissions` identical to 1.2.0 (7)**; no new manifest entries. Same five files in `release/1.2.1-8/` (unsigned; sign on the PC).

# (SUPERSEDED by the fourth build above) READY: 1.2.1 (8) THIRD build: second device test items A, B, C (cloud session, 2026-12-07)

Still **versionCode 8 / 1.2.1** (wear 100008). Replaces the files in `release/1.2.1-8/`. **Not tested on a device.**
The desktop's "▶▶ NOW: 1.2.1 (8) second device test" section (commit 163e163) had **not reached origin** when this was built
(the desktop push was probably rejected because the branch had moved: run `git pull` then push again). Items follow the owner's forwarded text.

- **A. WhatsApp/Teams call detection without the wording.** Any `category=call` notification from the six apps is a call:
  full-screen or `android.callType` 1 = **incoming**, otherwise **outgoing**; missed = `missed_call` category or missed wording (as before).
  Name = title, else the CallStyle call person, else **"Unknown"** (never "WhatsApp"). An answered call's "ongoing" notification, reposted
  while you talk, merges into the same call (sliding 3-minute window), so it never becomes a second entry.
  **INFO logs, tag `GitDailer`, for call notifications only** (package, category, callType, full-screen, whether title/person/text exist, result;
  never names, numbers or text): `adb logcat -s GitDailer:I` while making/receiving a WhatsApp call.
- **B. Database: the first build's v5 is untouched.** `MIGRATION_4_5` and `schemas/.../5.json` are restored byte-for-byte to the first
  1.2.1 (8) build. The `outgoing` column comes from a **new `MIGRATION_5_6` (DB v6)**, `ALTER TABLE app_calls ADD COLUMN outgoing … DEFAULT 0`.
  Tested: 4→5→6, and a v5 database from the first build keeps its rows. Rule written into the code: shipped/installed migrations are never edited.
- **C. Real reason when an assistant call is refused** (was "Assistant calling isn't set up yet" for every refusal: the app threw the server's
  error body away and treated any non-401 code as "not set up"). Now: **outside 9 am–9 pm** (phone time) Send is greyed out with
  "Your assistant calls people only between 9 am and 9 pm."; spam/DND number; invalid number; not active; out of minutes; try again; no internet.
  The server's reason is read from the error body (`error`, `reason` or `code`, e.g. `outside_hours`, `spam_number`, `invalid_number`,
  `not_active`, `paused_no_minutes`, `rate_limited`, `not_set_up`); without one, 401 sign in, 402/403 not active, 400/422 invalid number,
  404/501 not set up, other codes try again, no connection = no internet. **Desktop: please check these names match the server.**

- `testDebugUnitTest` + `lintDebug` green: **377 tests, 0 failures** (new: category=call detection, caller name/Unknown, ongoing merge, 5→6 migration with first-build rows, refusal reasons, 9–9 hours).
- Checked: versionCode 8 / 1.2.1; **`aapt2 dump permissions` identical to 1.2.0 (7)**; no new manifest entries. Same five files in `release/1.2.1-8/` (unsigned; sign on the PC).

# (SUPERSEDED by the third build above) READY: 1.2.1 (8) REBUILT with the device-test fixes, items 1–7 (cloud session, 2026-12-07)

Still **versionCode 8 / 1.2.1** (wear 100008): 8 was never uploaded. This rebuild replaces the files in `release/1.2.1-8/`.
The "▶▶ NOW: 1.2.1 (8) DEVICE TEST RESULTS" section was not on origin when this was built, so items follow the list the owner forwarded.
**Not tested on a device.**

1. **WhatsApp/Teams calls in Recents: outgoing, incoming and missed.** CallStyle `android.callType` is read (works when the notification
   has no words), name comes from the call person if the title is empty, text falls back to big text / sub text / ticker. Already-showing
   call notifications are picked up when access is turned on, and the listener asks to be rebound if Android drops it.
   **Outgoing calls ("Calling…", "Ringing…") are now saved** and shown with the outgoing arrow. DB v5 gains an `outgoing` column; v5 never shipped, so the 4→5 migration was edited in place (tested).
   Settings home now shows **"Notification access: On/Off"** under Calls from other apps.
2. **Birthday card in Recents** (top of the list, birthdays in the next 7 days, "today / tomorrow / in N days", tap opens the contact, **Wish** opens an SMS with a ready message).
   The **Today widget** shows "Birthdays this week" with names, e.g. "Asha today · Ravi in 3 days".
3. **Date/time overflow:** the birthday picker's "Don't include year" row is inside the scrolling area (2 lines max), so it no longer covers "Select date"; the date+time dialog scrolls too.
4. **Pulse moved off the face onto Answer/Decline** (rings around each button; a still ring when motion is reduced). New **Slide to answer**
   (slide right to answer, left to decline; TalkBack actions for both). Buttons are the default; switch in **Settings → Calling → Slide to answer**.
5. **Account page:** Settings home shows your name (or "Not signed in"); tapping it opens Account with Sign in / Sign out, **Pro features**,
   **Delete my Git Dailer data** (Drive access, optional Drive folder, sign-in; phone data stays) and **Delete your GIANT ROCK account** (opens the request page).
6. **Every "Ask my assistant to call" purpose has its own form:** Deliver a message (message), Ask a question (question), Confirm appointment
   (day and time + optional place), Reschedule (optional current time + new time + optional note), Running late (minutes, 1–600 + optional note),
   Custom (instructions). The app writes one short sentence (shown as "The assistant will say: …") and "Needs reply" starts on for question,
   confirm and reschedule. **Request contract addition for the server:** `details` object with the raw fields
   (`message`, `question`, `when`, `place`, `from`, `to`, `minutes`, `note`, `instructions`, only those filled). `message` still carries the full sentence, so old scripts keep working.
7. **Minutes card** on the Assistant dashboard from `GET /api/assistant/config`: "Minutes: 37 used of 130 · 93 left" + bar, "100 this month + 30 bought",
   "Calls your assistant answers and calls it makes for you both count. Each call counts in whole minutes (45 s = 1 min).", "Minutes: Unlimited"
   when `minutes_unlimited`, falls back to "Minutes left: N" when the new fields are missing, amber at ≤ 10 left, **Buy minutes** button at 0.

- `testDebugUnitTest` + `lintDebug` green: **371 tests, 0 failures** (11 new: purpose forms, minutes card, outgoing/CallStyle detection, v5 outgoing migration).
- Checked: phone versionCode 8 / versionName 1.2.1. **`aapt2 dump permissions` identical to 1.2.0 (7)** (no new permission; no new manifest entries since the first 1.2.1 (8) build).
- Files in `release/1.2.1-8/` (unsigned): `git-dailer-1.2.1-8-unsigned.aab`, `git-dailer-1.2.1-8-unsigned.apk`,
  `git-dailer-wear-1.2.1-100008-unsigned.aab`, `mapping.zip`, `mapping-wear.txt`. Sign on the PC.

# (SUPERSEDED by the rebuild above) READY: 1.2.1 (8), first build, device-test fixes + widgets + Wrapped + calls from other apps (cloud session, 2026-12-07)

- `testDebugUnitTest` + `lintDebug` green: **360 tests, 0 failures** (3 UI tests updated: Settings and Call statistics now open
  from the Recents ⋮ menu; the one-time app-calls screen is answered first).
- Checked: phone versionCode 8 / versionName 1.2.1, watch 100008. **`aapt2 dump permissions` identical to 1.2.0 (7)** (no new uses-permission).
- **New manifest entries (list for Play / Data safety):**
  - `AppCallListener` service, protected by `android.permission.BIND_NOTIFICATION_LISTENER_SERVICE` (exported, as Android requires).
    Works only after the user turns on Notification access. **Owner: update Data safety before upload** ("App activity / Other actions":
    collected, optional, processed on device only, not shared).
  - `<queries>` for the six apps (com.whatsapp, com.whatsapp.w4b, com.microsoft.teams, com.google.android.apps.tachyon,
    org.thoughtcrime.securesms, org.telegram.messenger): only to show their names and icons.
  - `androidx.core.content.FileProvider` (`com.gitdailer.phone.share`, not exported): shares the Wrapped card image from the cache.
  - `TodayWidget` and `MissedCallsWidget` receivers (exported=false).
- Files in `release/1.2.1-8/` (unsigned): `git-dailer-1.2.1-8-unsigned.aab`, `git-dailer-1.2.1-8-unsigned.apk`,
  `git-dailer-wear-1.2.1-100008-unsigned.aab`, `mapping.zip`, `mapping-wear.txt`. Sign on the PC. **Not tested on a device.**
- Database version 4 → 5 (new `app_calls` table, explicit migration, tested; no destructive fallback).

**P0**
- 12/13 AI crash: `LocalModelEngine` rewritten as recommended: Backend.CPU only, synchronous `sendMessage` only (no async callback
  thread at all), a fresh conversation per request closed after it returns, every load/generate/close on ONE worker thread (so the
  engine can never be closed mid-generation), a request while busy returns null at once (plain result), the caller waits ≤ 20 s but
  the generation is never cancelled, 60 s idle close on the same thread. Extra R8 keep rules for the JNI callback classes.
  `OnDeviceAi.complete` never throws. Tidy shows "AI unavailable right now. Did a simple tidy instead." when AI can't help;
  Tidy/Translate can no longer leave the dialog stuck busy. Device test please: Tidy then Translate back to back, and leave mid-AI.
- 13 Translate asks the language: Hindi / English sheet, the suggested one (opposite of the note's language) first.
  (litertlm stays 0.20.1, which has the same synchronous API; not downgraded to 0.16.1.)

**P1**
- 8 Insights: root cause, the Insights route was never registered in navigation, so the ✨ tap did nothing. Wired; "Text them" waits ≤ 8 s.
- 5 Summarise: plain-code bullets (2–5 "•" points) show instantly, AI refines in the background (shimmer + "Refining with on-device AI…", 20 s).
- 2 Recents top bar: ✨ Insights + ⋮ (Statistics, Conversations, Clear history, Settings). Large titles are one line, ellipsized, everywhere.
- 14 Birthday: date picker title/headline one line and scrollable (editor + "Pick a date and time"; time uses compact keyboard entry).
  Card shows when a birthday is within 7 days ("today", "tomorrow", "in N days"); "Birthday wishes" in the contact ⋮ menu whenever a birthday is saved.
- 23 Tilt glass: it was wired but leaned only ~1–2° on real tilts. Now amplified (×3, up to 14°), parallax drift, brighter sheen, clipped to the
  photo circle; one-time "Tilt your phone" hint under a contact photo. (Off when Reduce motion is on in the app.)
- 24 Ring pulse: root cause, with a full-screen contact photo (the owner's case) the avatar AND the pulse were hidden. Now the rings ripple over
  full-screen photos/video too, accent + white, three beats; a still glow ring when animations are off. Lock screen uses the same screen.

**P2**
- Widgets (Material You colours on Android 12+, dark mode, no new permissions): Call next (photo, "Promised to call back" first),
  Quick dial (the favourites widget, now with photos), new **Today** (2×2 / 4×2 responsive: to call back, promises due, birthdays, spam blocked),
  new **Missed calls** (latest waiting callers, Call back button each).
- Wrapped "Play your year": spring slide/scale page transitions, gradients that follow the accent colour, drifting light, spring counters,
  close button, last page = share card (totals only, no names) + Share.

**P3: calls from other apps (FREE)**
- WhatsApp, WhatsApp Business, Teams, Google Meet, Signal, Telegram: incoming and missed call notifications are saved (app, name, time,
  missed/incoming) in our own table; message text is never stored; nothing leaves the phone; kept 90 days.
- Recents merges them by time with the app's icon on the avatar; tap opens the chat (notification link while alive) or the app; long press: Open / Remove.
- One-time ask on the home screen after the update (and right after onboarding for new users): Allow → Notification access screen; Not now → never asked again.
- Settings → "Recents: calls from other apps": master switch + one per app (turning one off deletes its entries), access status, limits stated.
- Detection is by notification category/full-screen/words (tested); real notifications from each app still need checking on the device.

# (DONE, see READY 1.2.1 (8) above) 1.2.0 (7) DEVICE TEST RESULTS → fix + add, then build 1.2.1 (versionCode 8) ONCE

Owner tested 1.2.0 (7) signed on the OnePlus MT2111 (Android 14) on 2026-12-07. vc7 is NOT uploaded; still use **versionCode 8 / 1.2.1**
(wear 100008) so nothing collides. Rules: fix only what's listed, never touch working features, failing test first where possible,
`testDebugUnitTest lintDebug` green, list the permission diff vs 1.2.0 (7) in READY. Build into `release/1.2.1-8/` (same five files).

**Passed (don't touch):** 1, 3, 4, 6, 7 (search, contact icons, star, My details page, Smart features list), 15 Ask about contact,
16 smart search, 17 inbox summaries, 18 calendar status, 19 spam reasons, 20 duplicates, 21 7 pm digest, 22 assistant restyle,
25 swipe call/message, 26 voice commands, 28 timeline, 30 focus modes, 24 Reply action on the incoming-call notification.

**Also broken (owner, 2026-12-07):**
- **23 Tilt glass contact photo**: owner sees no effect on a contact with a photo. Check it is wired (sensor listener registered,
  not disabled by reduce-motion or a power-saver check), make the effect clearly visible (a few dp parallax plus a light sheen), and also
  show a subtle one-time hint the first time ("tilt your phone").
- **24 Ringing pulse**: the pulse visualiser doesn't show on an incoming call (the Reply action does). Make sure it renders on our in-call /
  incoming screen (InCallService UI) on Android 14 OnePlus, including when the screen is locked.

**P0: crashes (fix first)**
- **12 Note Tidy and 13 Translate crash the app**: native SIGSEGV (null pointer) in `liblitertlm_jni.so` on `callback_thread`, during
  generation. Full tombstones: `docs/device-logs/1.2.0-7-crash-tidy-translate.txt` (+ `1.2.0-7-ai-context.txt`). Likely the generation
  callback runs after the engine/session is closed or released (or two generations at once, or a cancelled coroutine). Make the AI wrapper
  crash-proof: one session at a time (mutex), never close while a callback can still fire, keep a strong reference to the callback object,
  timeout plus fallback to the plain-code result. An AI failure must NEVER close the app: plain result + small "AI unavailable" note.
  **Recommended design (from the Kove session, same Qwen3-0.6B litertlm file):** litertlm-android 0.16.1, Backend.CPU only; ONE Engine
  per process, created lazily, closed after 60 s idle; a Mutex around everything (one request at a time; a new request while busy returns
  the plain result instead of queueing); the **synchronous** API only: `engine.createConversation(ConversationConfig(topK=1, temperature 0,
  maxOutputToken 160)).use { it.sendMessage(prompt) }`, a fresh conversation per request, closed only after sendMessage returns (no
  async/streaming callback → no callback_thread to race); the caller waits ≤20 s, but the generate job is never cancelled or closed
  mid-generate; the idle close joins the running job first. Test on the device: Tidy then Translate back to back, and leave the screen mid-AI.
- **13 Translate** must ask the language: a sheet with Hindi / English (default = the other one from the detected language).

**P1: broken**
- **8 Insights**: the Recents ✨ sparkle icon does nothing; Insights never opens. (So 9 relationship health/tags/quiet hours/promises,
  10 140/1600/1800 purpose, 11 "Text them" were untestable: make sure they work once it opens.)
- **5 Summarise**: works but too slow. Show the plain-code summary instantly and refine with AI in the background (shimmer), with a timeout.
  Output is **bullet points** (3–5 short bullets), not a paragraph.
- **2 Recents top bar**: too many icons and the "Recents" title overflows. Keep at most 2 icons visible (search, ✨ Insights); move the
  rest into a ⋮ overflow menu; the title must never wrap or clip (largeTitle collapses; ellipsize).
- **14 Birthday**: in the date/time picker, the "select date" and "time" text overflows (fix for small widths, large fonts). And there's no
  obvious way to open the birthday card: show it on the contact page when a birthday is within 7 days (and on the birthday), plus an
  "Birthday wishes" action in the contact's ⋮ menu any time a birthday is saved.

**P2: improvements the owner asked for (Claude designs, owner reviews on device)**
- **27 Widgets**: make "Call next" richer (photo, reason "promised to call back", one tap to call). Add a **"Today" insights widget**
  (missed calls to return, call-back promises due, birthdays today, spam blocked count) in 2×2 and 4×2, and a small **Quick dial** widget
  (4 favourites), and a **Missed calls** widget (latest missed calls with a call-back button each). Owner chose all four.
  Glance/RemoteViews, Material You colours, dark mode. No new permissions.
- **29 Wrapped "Play your year"** (owner chose "cinematic story"): more cinematic: full-screen story pages with smoother motion (shared-element, spring), animated
  counters, gradient backgrounds that follow the accent colour, share card image at the end. Keep it on-device.

**P3: NEW: WhatsApp / Teams / other app calls in Recents** (owner: "one unified Recents, a setting for which to show")
- Android exposes no call log for these apps, so use a **NotificationListenerService**: when WhatsApp, WhatsApp Business, Teams, Google
  Meet, Signal or Telegram post an incoming-call or missed-call notification, save an entry (app, name/title, time, missed or incoming)
  in our own Room table. Nothing leaves the phone.
- Recents shows them merged, with the app's icon badge; tap → open that app (chat deep link when the notification has a contentIntent).
- **Owner decision: ON by default.** Android still needs the user to grant Notification access, so: a friendly one-screen ask at
  first launch after the update (and in onboarding for new users): what is read, nothing leaves the phone, [Allow] opens the system
  Notification access screen, [Not now] skips (ask again only from Settings, never nag). Once granted, all apps are on.
- Settings → Recents → "Calls from other apps": master switch plus one switch per app (all ON). Turning one off deletes its saved entries.
- Apps (owner chose all): WhatsApp, WhatsApp Business, Microsoft Teams, Google Meet, Signal, Telegram.
- Limits to state in the UI: only calls that rang on this phone after you turn it on; outgoing calls and call length aren't available.
- This is a new permission (BIND_NOTIFICATION_LISTENER_SERVICE service); list it in READY. The owner must update Data safety
  (PDF Office) before upload: "App activity / Other actions": collected, optional, on-device only, not shared.

When done: mark READY at the top, push to **claude/premium-android-dialer-mhmjn8**. The PC signs, installs and the owner tests again.

# ✅ READY: 1.2.0 (7), approved AI features + futuristic UI (cloud session, 2026-12-07)

- `testDebugUnitTest` + `lintDebug` green: **306 tests, 0 failures** (one test updated: incoming call now has 3 actions, Reply added).
- Checked: phone versionCode 7 / versionName 1.2.0, watch 100007. **Permissions identical to 1.1.1 (6)** (`aapt2 dump permissions`, no diff).
- Files in `release/1.2.0-7/` (unsigned): `git-dailer-1.2.0-7-unsigned.aab`, `git-dailer-1.2.0-7-unsigned.apk`,
  `git-dailer-wear-1.2.0-100007-unsigned.aab`, `mapping.zip`, `mapping-wear.txt`. Sign on the PC. **Not tested on a device.**
- versionCode 7 is safe whether or not 1.1.1 (6) was uploaded. The web history/contacts items of the "NEXT UPDATE (1.2)" plan below are NOT in this build.

Everything the owner approved on 2026-12-06/07. All written and compiled in the cloud. **Not tested on a device.**
Spam auto-update from a GIANT ROCK server list is **not built**: it still needs the owner's decision (Data safety + privacy page change).
The spam list now updates itself on the phone instead (learned from your own call log; nothing is downloaded).

**Bugs fixed (owner report):** contacts/recents search typing, contact action icons (auto-size labels, Mail only with an email,
star in the top bar), "Summarise" always answers (plain summary, AI refines it), My details as its own page, AI feature list in Smart features.

**AI features (all on the phone; plain code first, on-device AI only rewords):**
1. Insights page (Recents → sparkle icon): missed-call digest, who to call today, weekly summary, relationship health, smart tags,
   smart quiet hours, call-back promises, purpose of 140/1600/1800 numbers.
2. "Sorry I missed your call" text (Insights → Text them). 3. Note Tidy and Translate (Hindi ⇄ English, needs AI).
4. Birthday card with drafted wishes on the contact page. 5. One-line message summaries in the assistant inbox.
6. Ask about a contact (contact page). 7. Smart Recents search: "missed calls yesterday", "calls from the bank last week".
8. Follow my calendar: the assistant says "in a meeting, back after 3:30 PM" during busy events (times only, never titles).
9. Spam reasons on the call screen ("140 series: telemarketing", "similar numbers called today", "one-ring call from abroad").
10. Duplicates explained in plain words with a confidence. 11. Evening missed-call digest notification (7 pm, can be turned off).

**Spam guard upgrade (`domain/protection`):** new features TELEMARKETING_SERIES (140), REGULATED_SERVICE (1600, lowers the score),
CAMPAIGN_BURST, LEARNED_SPAM_BLOCK (`SpamLearner`, from the last 30 days of your own log), INTERNATIONAL_ONE_RING. Still warn-only.

**Futuristic UI (2-10):** tilt glass contact photo, ringing pulse visualiser, "Call next" home-screen widget, voice commands (mic in Recents
search: "call Mom", "text Rahul", "who should I call today"), contact timeline, animated year story (Wrapped → Play your year),
quick replies on the incoming-call notification (watches show them), swipe right to call / left to message in Recents, focus modes
(Everyone / Focus / Sleep) in Protection. Call assistant dashboard and inbox restyled (gradient hero, status chips, tinted tiles, chat bubbles).

**New manifest entries:** `NextCallWidget` receiver (exported=false). No new permissions expected (READ_CALENDAR was already declared;
voice uses the system speech dialog, no RECORD_AUDIO). Check with `aapt2 dump permissions` against `release/1.1.1-6/`.

# ✅ READY: 1.1.1 (6) REBUILT, final build before the pause (cloud session, 2026-12-05)

- Includes everything up to `ccdd39c`: no-answer forwarding fix (`**61*<n>**15#`) and the assistant dashboard redesign.
- `testDebugUnitTest lintDebug` green on the first run, **no fixes needed**: **247 tests, 0 failures**.
- Checked: phone versionCode 6 / versionName 1.1.1, watch 100006.
- **Permissions identical** to the first vc6 build (`aapt2 dump permissions`, no diff).
- `release/1.1.1-6/` overwritten with the same five files (unsigned). Sign on the PC. Not tested on a device.

# (DONE, see READY above) REBUILD 1.1.1 (versionCode 6). FINAL build before a one-month pause

vc6 was never uploaded, so **keep versionCode 6 / versionName 1.1.1** (wear 100006). Overwrite `release/1.1.1-6/` with the same five files.
Steps: `./gradlew testDebugUnitTest lintDebug` → fix only compile/lint errors, minimally (no redesign, don't touch anything else) → build → mark READY → push to
**claude/premium-android-dialer-mhmjn8**. Permissions must be identical to the first vc6 build (no new ones).

What changed since the first vc6 build (all in `feature/assistant`):
1. **No-answer forwarding fix**: `AssistantCodes` now dials `**61*<n>**15#` (universal form, 15 s, no `*11` service class); busy already worked.
   Tests updated (`AssistantCodesTest`, `AssistantProfileTest`).
2. **Assistant dashboard redesign** (`AssistantScreens.kt`, `CallAssistantScreen` after the setup gate): hero card (on/off switch, number,
   minutes or "Free until"), status banner, "Right now I'm…" chips (`QuickStatus`), 2×2 tiles (`Tile`: notes, my details, set up again,
   plans/how it works), and everything else under "More settings". New strings `dash_*`. Uses `FlowRow` (opt-in `ExperimentalLayoutApi`).
3. Server-side only, nothing for you to build: Play purchase verification (`server/src/play.ts`), web theme = app theme.

# 📋 NEXT UPDATE (1.3), owner-approved 2026-12-07. NOT in 1.2.1 (8): start only after 1.2.1 is READY and the owner says go

Owner picked all of these (one build):
1. **Auto status from driving and bedtime** (Activity Recognition for driving, if no new permission is needed; otherwise ask the owner
   first. Bedtime from Digital Wellbeing / DND schedule or the app's own sleep hours). The assistant says "driving" or "sleeping".
2. **Web call history + missed calls + contacts + export** (the 1.2 web plan below, unchanged: opt-in, server-stored, 90 days, VCF/CSV).
3. **Phase 3 business:** call-and-book, appointments, business mode, FAQ answers for the assistant.
4. **Scam shield (live warning):** on the in-call screen, warn when the call matches scam patterns (OTP, KYC, "account blocked", "courier
   customs", "police/CBI", digital arrest). On-device only. Uses the call-screening signals plus the assistant transcript when the AI
   answers. No call recording or new mic permission unless the owner approves it separately.
5. **Caller "why" card:** on the incoming-call screen, show the last assistant note, a pending call-back promise and the last call's
   tag for that number.
6. **Busy smart replies + reminder:** decline with a quick reply ("In a meeting, will call at 4") and auto-create a call-back reminder.
7. **Family / elderly mode:** big buttons, only contacts can ring (others go to the assistant or are silenced), scam-call alert sent to
   a chosen family member (SMS via the user's own SMS app or a WhatsApp share intent, no new permission).
8. **Shared spam list, auto-updated (no paid server):** reuse the existing Cloudflare Worker + D1 at dailer.giantrock.org (free tier).
   - Sources: (a) crowd: numbers marked Spam in the app by ≥3 different users within 30 days (the app already sends its spam list
     to the server for assistant users; extend it to all signed-in users who opt in); (b) rule-based series (140 telemarketing,
     1600 regulated: already on-device); (c) optional open data: Indian mobile prefixes by operator/circle (github.com/hstsethi/in-mob-prefix,
     CC BY 4.0) and an official government helplines list (CC BY 4.0, from the datameet community) as a "verified, never spam" allow-list.
   - Server: a daily cron builds `spam-list.json` (number, score, reason, count) and serves `GET /api/spam/list?since=` (delta).
   - App: WorkManager once a day (Wi-Fi or any network, battery not low) downloads the delta into Room; warn-only, the user can override.
   - **Needs before shipping:** owner OK on the Data safety change (phone numbers marked spam are shared with the GIANT ROCK server,
     anonymously, optional), the privacy page updated, and a "Share my spam reports" switch (on only after consent).

**Plan placement (owner, 2026-12-07):** FREE for everyone: other-app calls in Recents, all widgets, 7 pm digest (no Pro check in 1.2.1).
PRO (free first year, then ₹299/yr; included in AI Assistant): scam shield, family mode, caller "why" card, busy smart replies, plus all
AI features as before. Gate these behind the existing Pro check in 1.3.

## 1.3 also: Git Dailer + Kove "together" (owner approved ALL on 2026-12-07; ships with Git Dailer 1.3 + Kove 1.0.3)

Rules: each app works fully alone; extras only when both are installed; no code moves between repos; nothing leaves the phone.
- **Connection:** an exported read-only ContentProvider in each app, permission `signature|knownSigner` + `android:knownCerts` = the other
  app's **Play app-signing** SHA-256 (the apps have different Google app-signing keys even though they share the upload key; PDF Office has
  both full values). Pin BOTH the other app's app-signing SHA-256 (Play installs) AND the shared upload SHA-256 (the owner's PC-signed
  test installs); never only the upload cert. API 29–30 (ours) / 26–30 (Kove): in the provider, check Binder.getCallingUid → package → `hasSigningCertificate(SHA-256)`
  against a pinned list. Rows only: `number (E.164) | verdict | reason_code | at_ms | source (sms/call)`. No text, no names. Change notify
  via a signature-protected broadcast or ContentObserver.
1. **Cross-channel scam shield:** our `recent_scam_contacts` (suspicious/spam calls, last 30 min, reason); read Kove's (scam SMS, last 24 h,
   reason codes: fake KYC, account block, refund bait, electricity cut, job offer, fake customer care, OTP/credential request,
   brand impersonation, look-alike link; plus "sent an OTP/bank SMS in the last N min"). The in-call scam shield says "This caller texted
   you a fake-KYC message 10 min ago".
2. **One "ask":** each app answers from its own data through the provider; the asking app merges the answers.
3. **One block list:** BlockedNumberContract (both hold default roles) + the shared JSON format `{number, score 0..1, reason, source, count, at}`.
   Kove contributing SMS reasons to our D1 list needs a separate owner OK + Data safety on both apps (not approved yet).
4. **Busy reply via Kove:** when Kove is installed and has a chat with the caller, send via Kove (ACTION_SENDTO smsto: with setPackage),
   otherwise the system default.
5. **Family mode across both:** one setup in either app; the other reads the family contact through the provider.
6. **One GIANT ROCK web** (later, after our web call history): a link-across header first.
7. **Better together:** contextual cards only when relevant (e.g. a scam call from a number that also texted), Play listings cross-link.
   GIANT ROCK Pro bundle: owner says **decide later**.

# 📋 NEXT UPDATE (1.2), owner-approved 2026-12-05. Not in 1.1.1 (6)

One update (owner: build once):
- **Web: full call history + missed calls** at dailer.giantrock.org/app, **stored on the GIANT ROCK server** (owner choice).
  - Opt-in switch "Show my calls on the web" (off by default, consent screen).
  - `PUT /api/assistant/calllog` (batch, dedupe by id), kept 90 days, deletable.
  - A Calls tab with a Missed filter.
- **Web: contacts** (view, search, call/WhatsApp) and **export** in the browser (VCF + CSV). Same opt-in; `PUT /api/assistant/contacts`.
- **Phase 2:** status set automatically from calendar, driving and bedtime; AI reply drafts; daily digest.
- **Phase 3:** call-and-book, appointments, business mode, FAQ.
- Before shipping: Data safety adds Call logs + Contacts (collected, optional, app functionality, not shared); update the privacy page; re-check the call-log declaration.
# ✅ READY: 1.1.1 (6), built by the cloud session (2026-12-05)

- Includes everything up to `52d6883`: guided setup, instant notes (FCM), callback reminders, VIP / Spam / Not spam,
  put-through switches + my number, "Next:" line.
- Compile, `testDebugUnitTest` and `lintDebug`: green on the first run, **no fixes needed**. **247 tests, 0 failures**.
- Checked: phone versionCode 6 / versionName 1.1.1, watch 100006.
- **Permission diff vs 1.1.0 (5)** (`aapt2 dump permissions`): one added, `com.google.android.c2dm.permission.RECEIVE`
  (from firebase-messaging, owner-approved). Nothing else. Foreground-service types unchanged.
- Files in `release/1.1.1-6/` (unsigned): `git-dailer-1.1.1-6-unsigned.aab`, `git-dailer-1.1.1-6-unsigned.apk`,
  `git-dailer-wear-1.1.1-100006-unsigned.aab`, `mapping.zip`, `mapping-wear.txt`. Sign on the PC. Not tested on a device.

# (DONE, see READY above) BUILD ONLY → 1.1.1 (versionCode 6), ONE build with everything below

Owner: "complete all work, build one time". The PC session wrote all the code (it can't compile here). Your job: `./gradlew testDebugUnitTest lintDebug`,
fix only compile/lint errors minimally (don't redesign), then build **versionCode 6, versionName 1.1.1** (wear 100006) into `release/1.1.1-6/`:
`git-dailer-1.1.1-6-unsigned.aab`, `git-dailer-1.1.1-6-unsigned.apk`, `git-dailer-wear-1.1.1-100006-unsigned.aab`, `mapping.zip`, `mapping-wear.txt`.
Mark READY and push to **claude/premium-android-dialer-mhmjn8**.

**Allowed permission changes (owner-approved):** whatever `firebase-messaging` merges in (`com.google.android.c2dm.permission.RECEIVE` etc.). Nothing else new.
List the permission diff vs 1.1.0 (5) in READY.

Added since 1.1.0 (5), all in `feature/assistant` (+ two module deps):
1. **Guided setup** (`AssistantSetup.kt`): full-screen onboarding, one question per screen, opened by Call assistant until finished.
2. **Instant notes**: `AssistantPush.kt` (`AssistantMessagingService` FCM data messages → notification + refresh; token → `POST /api/assistant/fcm-token`).
   The manifest service is in `feature/assistant/src/main/AndroidManifest.xml`. New deps: `firebase-messaging` (BoM), `:telecom:service`, `:data:blocking`.
   Debug builds have no Firebase: every Firebase call is in `runCatching`.
3. **Callback reminders**: `AssistantRepository.remindFor`: each new note's agreed callback ("after one hour", "Monday 11") → `NoteExtractor` →
   `ReminderScheduler.add` (once per note id); urgent with no time → 10 minutes.
4. **VIP / Spam / Not spam** on each note: lists in DataStore → `PUT /api/assistant/lists`. Spam also goes to the phone block list via
   `BlockedNumbersRepository.block` (so it's declined automatically next time); Not spam unblocks.
5. **Put urgent / VIP calls through to me**: two switches (default on) + "Your mobile number" in the profile (`my_number`), in the setup and the dashboard.
6. Notes show `needs` / `follow_up_action` ("Next: …").
Tests to add if quick: `remindFor` parsing ("after one hour" → ~1 h; urgent + no time → 10 min; same id twice → once).

The server (`server/`) is NOT part of the app build; the PDF Office session deploys it.
# (DONE, see READY above) BUILD ONLY → 1.1.1 (versionCode 6)

The owner found the Call assistant setup too hard ("Apple-level onboarding, no secondary text"). The PC session wrote a
**full-screen guided setup** (feature/assistant only). Your job: compile, run tests and lint, fix only compile/lint errors
minimally, then build **versionCode 6, versionName 1.1.1** (wear 100006) into `release/1.1.1-6/` with names
`git-dailer-1.1.1-6-unsigned.aab`, `git-dailer-1.1.1-6-unsigned.apk`, `git-dailer-wear-1.1.1-100006-unsigned.aab`, `mapping.zip`,
`mapping-wear.txt`. No new permissions. Mark READY, push to **claude/premium-android-dialer-mhmjn8**.

What the PC wrote:
- `AssistantSetup.kt` (new): `AssistantSetupWizard`, 6 screens with one question each: Welcome → Your name + Male/Female → Choose your number
  (server list via `GET /api/assistant/numbers`, typed field if none) → When should it answer (3 cards, all on) → Turn on (✓✓✓ progress)
  → All set. Uses `DialerTheme.typography.headline`/`body`/`bodyStrong`, `DialerIcons.Sparkle`/`Check`/`Back`, `PillButton`.
- `AssistantScreens.kt`: `CallAssistantScreen` shows the wizard until `setupDone`; then the dashboard, plus a "Set up again" row.
- `AssistantViewModels.kt`: `setupDone`, `numbers`/`loadNumbers`, `chooseNumber`, `startAssistant`, `confirmSetup`, `markSetupDone`, `runSetupAgain`.
- `AssistantRepository.kt`: `setupDone` flag, `availableNumbers`, `claimNumber`. `AssistantMessages.kt`: `AssistantClient.numbers`/`claimNumber`,
  `AssistantJson.numbers`. `AssistantCodes.someOn`. Strings `setup_*`. Tests added to `AssistantProfileTest`.
# ✅ READY: 1.1.0 (5), rebuilt by the cloud session (2026-12-05) with the PC's assistant code

- Includes everything up to `e173490` (assistant profile, gender + voice, one-tap on/off, availability / back-on).
- Compile: no errors. Only fix: `AssistantProfileTest` now runs under Robolectric (plain JVM tests get the
  stub `org.json`, whose `put()` returns null). Test-only, no app code changed.
- `testDebugUnitTest lintDebug` green: **244 tests, 0 failures**.
- Checked: phone versionCode 5 / versionName 1.1.0, watch 100005. **Permissions identical** to the previous
  1.1.0 (5) APK (`aapt2 dump permissions`).
- Files overwritten in `release/1.1.0-5/` (same 5 names, unsigned). Sign on the PC. Not tested on a device.

# (DONE, see READY above) BUILD ONLY

The PC session already WROTE the code for the two items below (it could not compile; the PC has too little RAM). Your job is only:
1. `./gradlew testDebugUnitTest lintDebug`. Fix only compile or lint errors in these files, minimally. Don't redesign.
2. Rebuild 1.1.0 (5) exactly as before into `release/1.1.0-5/` (same 5 file names), compare the permissions (no change allowed), mark READY at the top of this file, and push.

What the PC wrote (feature/assistant only):
- `AssistantProfile.kt` (new): name, business, note, voice (female/male), validation, JSON for `PUT /api/assistant/profile`.
- `AssistantCodes.kt`: `allOn()`/`allOff()` for one tap (never `##002#`).
- `AssistantMessages.kt`: `AssistantClient.putProfile`.
- `AssistantRepository.kt`: profile in DataStore (`AssistantSettings.profile`), `saveProfile`, `setAllConfirmed`.
- `AssistantViewModels.kt`: `saveProfile`, `runOneTap` (dials the 3 codes 6 s apart with progress), `confirmOneTap`.
- `AssistantScreens.kt`: a 'Your assistant' section (name, business, note chips, Female/Male), and 'Turn on my assistant' / 'Turn off' buttons per SIM with a progress dialog.
- `strings.xml`: the new strings. Test: `AssistantProfileTest.kt`.
- Also written on PC: `Availability` (Right now I'm…: not available, busy, in a meeting, driving, out of office, on holiday, travelling, unwell, sleeping), `backOn` ('Monday'), `shareableInfo` (office hours etc.), all in `AssistantProfile` + the Your assistant card (uses `FlowRow`; keep the opt-in if your Compose needs it) and sent in the profile JSON as `availability`, `back_on`, `shareable_info` (the Sarvam agent's variable names).
- Owner rule: the user picks their OWN gender (Male/Female); a male user gets the male-voice agent, a female user the female-voice agent. The wire field stays `voice`. Every user's own name is used; there is never a default name.

# (done by the PC session; see above) ONLY these two, then rebuild 1.1.0 (5)

1. **B6.4 one-tap:** the 'Turn on my assistant' / 'Turn off my assistant' buttons that run the operator codes for the user, plus the Female/Male voice choice (no audio samples).
2. **B6.3 wizard, short version:** 3 screens only: your name, business name (optional), and note for callers (optional). Then the voice screen, then 'Turn on my assistant'. Save and PUT /api/assistant/profile as specified.

**Deferred to 1.2 (do NOT do now):** B6.5 follow-up list and Spam/Real, B6.6 AI helpers, the wizard's callback-hours and ask-fields screens. Same no-regressions rule, no new permissions. Then rebuild 1.1.0 (5) into release/1.1.0-5 and mark READY.

# READY: 1.1.0 (5)

**Release files** are in `release/1.1.0-5/` (unsigned; the owner signs on the PC; rebuilt with B6):
- `git-dailer-1.1.0-5-unsigned.aab`
- `git-dailer-1.1.0-5-unsigned.apk`
- `git-dailer-wear-1.1.0-100005-unsigned.aab`
- `mapping.zip`
- `mapping-wear.txt`

**Build flags:** `-PappVersionCode=5 -PappVersionName=1.1.0 -Pgitdailer.drive=true -Pgitdailer.signin=true -Pgitdailer.unsigned=true`, plus `:wear:bundleRelease`.

**Checks:** `testDebugUnitTest lintDebug` green: **238 tests, 0 failures**, none deleted or weakened.

**Permissions** (compared with `aapt2 dump permissions` against the 1.0.0 (4) APK): identical **except `com.android.vending.BILLING`**, added by the Play Billing Library. It is the one change B6.2 allows.

**Fixes:** B1–B5 as listed under "1.1.0 (5): B1–B5 details" below, plus B6.

## B6.1: rest of the call assistant
- **Routing switches** (Settings → Call assistant → "Send to my assistant"): waiting calls, first-time callers, unknown numbers, and calls to my assistant number. All are **off by default**.
  - The first three need Busy forwarding confirmed on the SIM the call arrives on. Turning one on without that opens a dialog that explains why.
  - In `ProtectionScreeningService` this is one isolated check after the existing verdict, and only for calls that would ring anyway (ALLOW/WARN). Block and silence verdicts are untouched.
  - When it applies, the call is declined (`setRejectCall`, no notification, still in the call log), so the operator's busy forwarding sends it to the assistant.
  - Emergency numbers, favourites and "Always allow" rule numbers are never redirected.
  - With the switches off, the response is exactly the vc4 one. `AssistantRoutingTest.defaultsNeverRedirect` covers every combination of call facts.
  - The switch state goes to `PUT /api/assistant/settings` (best effort; 404 is ignored).
- **Ask my assistant to call:**
  - Appears on the contact page, in call details, and in the keypad number's long-press menu. The keypad has no ⋮ menu, so it went into the existing one. It shows only while the call assistant is on.
  - The sheet asks for the purpose (6 options), the message, "Need a reply?" and Hindi or English. A Confirm dialog comes before the call.
  - Sends `POST /api/assistant/call`. Then shows "Your assistant is calling <name>…". On 404/503 it shows "Assistant calling isn't set up yet."
  - One number, and only one call at a time.
- **Assistant notes** (renamed from "Assistant messages"; same endpoint):
  - New fields: direction, kind, category, summary, reply, reached, callback_number.
  - Filters: All, Inbound, Outbound, Urgent.
  - **Save to contact notes** adds the summary as an encrypted private contact note. "Save assistant notes to contacts automatically" is off by default.
- **`GET /api/assistant/config`** runs when the page opens. A server number fills the field read-only and shows the minutes left. On 404, 503 or no network it silently falls back to the typed number.
- **Not done (needs the owner's OK; it would widen the change):**
  - Recents rows don't show a "Sent to assistant" label. Redirected calls appear as declined calls. Adding the label means changing the Recents row data for every call.

## B6.2: Play Billing
- Billing Library **9.1.0** (latest stable).
- Products:
  - Subscription `ai_assistant_monthly`.
  - Packs `minutes_30`, `minutes_60`, `minutes_120`.
- **Plans** is in Settings → Call assistant and shows **only when `/api/assistant/config` returns `"sales_open": true`**, so it is hidden today. It shows the minutes left, the renewal date, prices from Play, and Subscribe/Buy buttons.
- **Verification:** every purchase goes to `POST /api/assistant/purchase` (`productId`, `purchaseToken`). It is acknowledged (subscription) or consumed (pack) **only after HTTP 200**. Otherwise it stays unacknowledged, so Play refunds it. Unacknowledged purchases are retried when Plans opens.
- **Status banners:**
  - `paused_unpaid`: "Payment failed…" with a button to Play's subscription page.
  - `paused_no_minutes`: "Out of minutes" with Buy minutes.
  - `released`: "…released. Subscribe…".
- **Pro:** an active `ai_assistant_monthly` sets `purchased` in `ProStatus.isPro` (via `SettingsRepository.setAssistantSubscribed`). Pro is still always on in 1.x (`ENFORCED = false`), so nothing changes for anyone today.
- **Tests:**
  - `AssistantBillingTest`: the product list, ack/consume only after server 200, Pro with an active subscription.
  - `AssistantStatusTest`: the sales gate, every banner, both config paths, the notes contract, the outbound JSON, 404/503 → not set up.

## Files changed for B6 (on top of the B1–B5 list below)
- `core/common/AssistantRouting.kt` (new) and `AssistantRoutingTest.kt`: the pure routing rule and the switches interface.
- `telecom/service/ProtectionScreeningService.kt`: the one isolated routing check plus the declined response.
- `data/preferences/SettingsRepository.kt`: `isPro` counts an active assistant subscription; adds `setAssistantSubscribed`.
- `gradle/libs.versions.toml`: Billing Library 9.1.0, the only new dependency.
- `feature/assistant/**`:
  - client (config, settings, call, purchase)
  - repository (switches, config, outbound calls, saving to contacts)
  - billing
  - Plans and Ask-to-call screens
  - notes filters
  - strings and tests
  - new deps on data:contacts, data:local, data:preferences
- `feature/contacts/ContactDetailScreen.kt` and strings: the optional "Ask my assistant to call" row.
- `feature/calls/CallDetailsScreen.kt`, `KeypadScreen.kt` and strings: the same entry, optional.
- `app/MainActivity.kt`: Plans and Ask-to-call routes; entry points shown only while the assistant is on.

---

# ✅ B6 (owner, 2026-12-05): DONE and included in the rebuilt 1.1.0 (5). Original request kept below

The owner hasn't signed or uploaded vc5 yet, so it is still one build. The owner's no-regressions rule applies (see below):
separate code, nothing that works today changes, all default-off, no new permissions.

**B6.1:** the rest of the B5 spec added after you started: the routing switches (waiting / first-time / unknown callers
via `ProtectionScreeningService` reject + busy forwarding; emergency, favourites and always-ring never redirected),
**Ask my assistant to call** (outbound), **Assistant notes** (in/out, filters, Save to contact notes), and
`GET /api/assistant/config` filling the number. All exact in the B5 spec section further down; agent designs are in
`docs/SARVAM_AGENTS.md`.

**B6.2: Google Play Billing for the AI Assistant (owner pricing, 2026-12-05):**
- **One plan only:** subscription `ai_assistant_monthly`, **₹999/month**, includes the assistant number, **100 minutes per month**
  and **Pro** (while it's active, `isPro()` is true, with no separate Pro purchase needed).
- **Extra minutes:** consumable packs at ₹10/min: `minutes_30` ₹300, `minutes_60` ₹600, `minutes_120` ₹1,200. Prepaid; the
  service pauses at 0 minutes.
- Play Billing Library (latest stable). Purchase screens in Settings → Call assistant → **Plans**. Show the remaining
  minutes and the renewal date from `GET /api/assistant/config` (`minutes_left`, `status`, `renews_at`).
- **The server verifies every purchase:** send `{productId, purchaseToken}` to `POST /api/assistant/purchase`; acknowledge
  (subscriptions) or consume (packs) **only after the server returns 200**.
- **Sales gate:** show Plans only when `/api/assistant/config` returns `"sales_open": true`. Until the server and
  Play products exist, Plans is hidden. Then nothing can be bought that can't be delivered, and Play doesn't
  auto-refund unacknowledged purchases.
- `status` handling: `active` → normal; `paused_unpaid` → banner "Payment failed: your assistant is paused. Fix payment in
  Google Play" with a link to Play's subscription page; `paused_no_minutes` → "Out of minutes" with Buy minutes;
  `released` → "Your assistant number was released. Subscribe to get a new one."
- The app permission `com.android.vending.BILLING` (added by the Billing Library) is the **only** permission change
  allowed. List it in the build notes.
- Tests: the product list, the sales-gate hidden/shown states, ack-only-after-server-200, every status banner,
  and that `isPro()` is true with an active `ai_assistant_monthly`.

**B6.3: Assistant setup wizard (owner, 2026-12-05: "every user is different").** It opens the first time the user taps
Settings → Call assistant (and is re-runnable from that page, "Edit my assistant"). Each step is one screen with Back/Next and is skippable except Name:
1. **Your name**: how the assistant introduces you ("This is ___'s assistant"). First name, required, 1–30 characters, prefilled from the Google account's first name.
2. **Business name** (optional): "Sharma Traders". The assistant says "…'s assistant at Sharma Traders".
3. **What callers should hear** (optional, ≤120 characters): "I'm in meetings until 6 pm", "I'm driving". Shown with 4 quick chips.
4. **When you usually call back** (optional): chips "Within an hour", "Same day", "Weekdays after 6 pm", "Custom…".
5. **What to ask callers**: checkboxes, Name ✓, Reason ✓, Callback time ✓, Callback number, Urgent ✓ (at least Reason).
6. **When to send calls**: the routing switches from B5 (unanswered / busy / off / waiting / first-time / unknown), with the operator-code flow.
7. **Review**: it plays nothing and shows the sentence the caller will hear; then **Save**.
Saved locally (DataStore) and sent with `PUT https://dailer.giantrock.org/api/assistant/profile` (Bearer Firebase ID token):
`{"owner_name","business_name","owner_note","callback_hours","ask_fields":"name,reason,callback_time,urgent"}`. 404/503 is ignored and it retries on the next open.
The server passes these per call to the Sarvam agent's start variables of the **same names** (already created in the
Git Dailer Sarvam workspace: `owner_name`, `business_name`, `owner_note`, `callback_hours`, `ask_fields`). Tests: validation,
the ask_fields string, the profile JSON, and the wizard resuming at the right step.

**B6.4: Make it effortless (owner: "no user will pay for something complex; the wizard must be very easy").**
- **One-tap forwarding:** in the wizard's "When to send calls" step and on the Call assistant page, ONE button **"Turn on my assistant"**
  runs the chosen operator codes one after another on the chosen SIM (wait for each MMI result, then the next), with a
  progress line ("Setting up 1 of 3…") and a final ✓ or a plain-language fix ("Your operator didn't accept this; tap to set it in phone settings"
  → opens `android.settings.CALL_FORWARDING`/the SIM call settings intent where available). ONE button **"Turn off my assistant"** clears them.
  The user never sees or types a `**61*` code.
- **Wizard step 1b: Assistant voice:** "Female" or "Male" with a 3-second **sample** each (bundle two short MP3s in assets, 60 KB each max; the
  PC session supplies them). Saved as `voice: "female"|"male"` in the profile. The server binds the user's number to the matching Sarvam agent.
- Wizard copy: very short, friendly, one decision per screen, large buttons, a progress dots bar. Default answers are pre-selected so
  the user can tap **Next** all the way through.

**B6.5: Follow-up list and Spam/Real (owner).**
- **Follow-ups** tab in Assistant notes: every inbound note with a non-empty `needs` or `follow_up_action` (new contract fields, plus
  `caller_language`) shows as a to-do: caller, what they need, suggested next step, and buttons **Call back**, **Message**, **Done** (ticks it off),
  **Remind me** (uses the existing reminder scheduler).
- On every note: **Mark as Spam** / **Mark as Real**. Spam → add the number to the app's existing **block list**, so the existing protection
  engine **declines it automatically next time** (no new blocking code; reuse what exists). Real → add to an "always ring" allow-list so
  the assistant routing never takes it. Notes with category `sales_spam`/`scam_suspected` show a **"Looks like spam: block?"** chip (one tap).
- Sync the marks to `PUT /api/assistant/marks` (best effort) so the server agent can greet "real" callers by name next time.

**B6.6: AI where it helps (owner: "use AI wherever").** Using the existing on-device AI only (no new network calls), and only when AI is on:
a one-line **daily digest** at the top of Assistant notes ("3 calls: 1 urgent from Asha about the quote"), **suggested reply text** for
Message ("Hi Asha, I'll send the quote by 6"), and **auto-sorting** of follow-ups (urgent first). Label every AI output "on-device AI" as
the app already does. If AI is off, those parts are simply hidden.

**Sarvam agents (already live in the Git Dailer workspace; for the server):**
- inbound female `Git-Dailer--e62cee15-8dc0`, inbound male `Git-Dailer--ae1baec1-f8b9`
- outbound female `Git-Dailer--ddfbea85-906a`, outbound male `Git-Dailer--bbb58d32-5ce2`
- start variables: `owner_name`, `business_name`, `owner_note`, `callback_hours`, `ask_fields`, `caller_known`, `caller_first_name`, `call_kind`, `last_outbound_purpose`
- after-call fields: `caller_name`, `reason`, `needs`, `follow_up_action`, `callback_time`, `callback_number`, `urgent`, `category`, `summary`, `caller_language`, `answer_to_purpose`
- Sarvam detects and switches the caller's language itself (11 Indian languages + English)

**Server side (later, not in this build), for reference:** customer numbers live in the GCC ERA Sarvam workspace (owner's
decision for customers), with one number per customer and one shared agent that gets `owner_name` per call. Payment failure
→ **pause immediately**; payment recovered → resume; after 30 days unpaid → release the number. Play real-time developer
notifications drive this.

# 1.1.0 (5): B1–B5 details

Files are in `release/1.1.0-5/` (unsigned; the owner signs on the PC). Built with
`-PappVersionCode=5 -PappVersionName=1.1.0 -Pgitdailer.drive=true -Pgitdailer.signin=true -Pgitdailer.unsigned=true`, plus `:wear:bundleRelease` (wear 100005).
(Checks and permissions: see READY at the top.)

## Fixes
- **B1 "No speech found" on clear audio.** The phone's own recogniser (OnePlus) returns "no speech" or an error for recorded audio, and the app gave up.
  - Each utterance now falls back to the next engine (e.g. the offline model).
  - If every engine fails on audio that has voice in it, the stage is now "Couldn't transcribe" with a **Download speech model** button and **Process again**, instead of "No speech found".
  - Test: `EngineFallbackTest`.
  - A real-WAV test isn't possible: Robolectric has no MediaCodec. The fallback helper is tested instead.
- **B2 Conversations pass.** Found and fixed:
  - Two processing runs could overlap; there is now a process-wide lock.
  - A finished recording wasn't queued for processing.
  - The recording notification timer restarted on every update.
  - A decoder error was misread as "unreadable file".
  - Retry backoff was too aggressive; it is now linear.
  - The audio player loaded on the main thread.
  - Playback kept going after leaving the screen; it now pauses.
  - Repository flows ran on the main thread.
  - The list didn't refresh on language, speaker or waveform changes (`equals`).
  - Ask showed a blank answer, and an old answer could cancel a new one.
- **B3 Quick/smart replies not showing.** The Message button was hidden unless Telecom reported "respond via text", which OnePlus doesn't.
  - Now: decline and open the SMS app with the reply filled in.
  - Hidden, emergency and blank numbers still get no button.
  - Test: `ReplyRulesTest`.
- **B4 Privacy link.** Settings → About has "Privacy policy" and "Delete account and data", and onboarding has a "Privacy policy" link.
  - Test: `LinksTest`.
- **B5 Call assistant (app side only, no server code, no FCM).**
  - **Settings → Call assistant:**
    - Off by default.
    - E.164 number field.
    - Per SIM, three switches dialled via `TelecomManager.placeCall` with the SIM's PhoneAccountHandle: `**61*n*11*20#`, `**67*n#`, `**62*n#` to turn on; `##61#`, `##67#`, `##62#` to turn off. **Never `##002#`.**
    - A switch is kept only after the user confirms the operator's reply.
    - "Check status" dials `*#61#`, `*#67#`, `*#62#`.
    - The explainer is in a "How it works" dialog.
    - Turning the feature off clears all three on each SIM.
  - **Messages screen:**
    - `GET /api/assistant/messages` with the Firebase ID token.
    - Not signed in shows "Sign in to see messages".
    - 404, 503 or no network shows "Assistant messages aren't set up yet". It never crashes.
    - Each message shows the name (or local contact name), number, reason, callback time, an urgent badge and an expandable transcript.
    - Buttons: Call back, Message, Delete (hides it locally).
    - Reached from Call assistant, and from a Recents chip when there are unread messages.
  - **Background:** WorkManager every 30 min with battery not low. There is no network constraint because ACCESS_NETWORK_STATE is removed on purpose. It posts "AI took a message from <name>"; tapping it opens the messages screen. The last-seen id is stored in DataStore.
  - `docs/PRIVACY.md` has the Sarvam line.
  - Tests: `AssistantCodesTest`, `AssistantJsonTest` (parsing, missing fields, 404/503/no network → not set up), and a `LaunchIntentParserTest` case.

## Every changed file since 1.0.0 (4)
- `app/build.gradle.kts`: adds `:feature:assistant`. The `.rec` lines only affect the separate callrec sideload build, not Play.
- `app/src/callrec/res/values/strings.xml`: the callrec build's name, "Git Dailer rec" (not in Play builds).
- `app/.../LaunchIntent.kt`: the notification extra opens the assistant messages screen.
- `app/.../MainActivity.kt`: B1 settings route from Conversation; B5 routes, the Settings row callback, and the Recents unread chip.
- `app/.../Onboarding.kt` and `app/src/main/res/values/strings.xml`: B4 privacy link.
- `app/src/test/.../LaunchIntentParserTest.kt`: B5 launch test.
- `app/src/test/.../MainActivitySmokeTest.kt`: scrolls to a settings row before failing. The new row pushed "Duplicate contacts" off-screen, and the test errored before reaching its own scroll. Same assertions.
- `core/common/.../AccountProvider.kt`: `idToken()`, default null. B5 auth.
- `core/common/.../Links.kt` and `LinksTest.kt`: B4 URLs.
- `core/recording/PcmDecoder.kt`, `RecordingManager.kt`, `RecordingService.kt`: B2 (decoder errors, queue after recording, notification timer).
- `data/account/.../GoogleAccountProvider.kt`: Firebase ID token for B5.
- `data/memory/.../ConversationRepository.kt`, `Models.kt`: B2 (off-main-thread flows, list refresh).
- `feature/assistant/**` (new module): B5 codes, client, repository, sync worker, screens, strings and tests. Empty `consumer-rules.pro` (needed by the module conventions).
- `feature/calls/.../RecentsScreen.kt` and strings: B5 unread chip.
- `feature/incall/InCallScreen.kt`, `InCallViewModel.kt`, `ReplyRules.kt`, `ReplyRulesTest.kt`: B3.
- `feature/memory/.../MemoryProcessor.kt`, `EngineFallbackTest.kt`: B1 fallback and B2 lock.
- `feature/memory/.../MemoryWork.kt`: B2 linear backoff.
- `feature/memory/.../AskScreen.kt`: B2 Ask fixes.
- `feature/memory/.../ConversationScreen.kt`, `ConversationViewModel.kt`, `MemoryCommon.kt` and strings: B1 stage and button; B2 pause and IO load.
- `feature/settings/.../SettingsScreen.kt`, `SupportPages.kt` and strings: B4 rows and the B5 Call assistant row.
- `settings.gradle.kts`: includes `:feature:assistant`.
- `docs/PRIVACY.md`: Call assistant line.

**Notes for the owner:**
- B2 needed small edits in `core/recording` and `data/memory`, listed above. Nothing else in them changed.
- The Messages screen shows "not set up yet" until the server endpoint is live.

---

# Handoff: where the work stands

Branch: `ccr-4a762fe2-ff3o1j` (everything pushed, 2026-12-05). **199 unit tests and lint pass.**
Nothing has been tested on a physical phone by the developer; only the owner's phone.

## ▶ NEXT FOR THE CLOUD SESSION: one FINAL build, 1.1.0 (versionCode 5)

The owner will install and upload **once**. They don't want rework. Do B1–B5 below completely, verify each one, then build. Nothing else goes in this build. When done, write 'READY: 1.1.0 (5)' at the top of this file with the list of fixes and changed files.

## 🐞 OWNER BUGS on the signed 1.0.0 (4), OnePlus MT2111 / Android 14 (2026-12-05). FIX BEFORE PLAY REVIEW

### ⛔ OWNER'S RULE FOR THIS FIX: no new bugs, don't touch what works

- **Change only the code these bugs need.** No refactors, no renames, no new features, no design changes, no
  dependency or Gradle upgrades, no "while I'm here" clean-ups. If a file isn't needed for B1–B5, don't edit it.
- **Everything that works today must work exactly the same:** calling, in-call screen, floating pill, keypad,
  recents, contacts, favourites, blocking/protection, notes and reminders, Google sign-in, Drive backup,
  forced update, Pro page, AI, Wear.
- For each bug: first write a test that fails because of the bug, then fix it, then the test passes.
- Before building: the full `testDebugUnitTest lintDebug` must be green with **no tests deleted or weakened**,
  plus `git diff --stat` reviewed. List every changed file in this section with one line on why.
- Version 4's manifest permissions must stay the same (compare the merged manifest). Add no new permission.
- If a fix would need a risky or wide change, **don't do it**. Write it here and ask the owner.

vc4 is uploaded to Production but **not sent for review**. The owner wants these fixed first. Ship the fixes as
**versionCode 5, versionName 1.1.0** into `release/1.1.0-5/` (same flags as the Play row below; wear **100005**).
The owner signs on the PC (`sign-dailer-5.cmd`) and replaces vc4 in the same release.

| # | Bug | What the owner saw | Where to look |
|---|---|---|---|
| B1 | **Conversations: "No speech found" on a recording that has clear audio** | Recorded a voice note (Conversations → Voice note → Start recording, ~10 s of speech). Playback is audible, but processing ends "No speech found". | `core/recording/TranscriptionEngine.kt:109-113` maps an empty result or `ERROR_NO_MATCH`/`ERROR_SPEECH_TIMEOUT` to NoSpeech. Likely the system `SpeechRecognizer` path is used (no Vosk model downloaded) and OnePlus's on-device recogniser can't take file/`EXTRA_AUDIO_SOURCE` input, or a sample-rate/channel mismatch (recording format vs the 16 kHz mono PCM the recogniser expects), or Vosk is used without a model. Fix: (1) log engine, model and format with AppLog; (2) decode to 16 kHz mono PCM before any engine; (3) if no offline engine can transcribe, show "Download a speech model" (with the button) instead of "No speech found"; (4) never say "no speech" when RMS shows speech, and say "Couldn't transcribe" instead. Add tests with a real speech WAV fixture |
| B2 | **"Lots of bugs" in Conversations** (owner's words) | Unspecified. | Walk the flow: record → stop → processing stages → transcript/summary/actions tabs → playback → delete → Ask. **Only report** what's broken in this section; fix only clear, contained bugs in the Conversations module, and leave everything else as is. The owner will list specific bugs if more are found |
| B3 | **Smart replies / predefined quick replies not showing** | When declining a call, the reply options (the predefined "Can't talk now…" list and the AI smart replies) don't appear in the app. | The decline-with-message sheet and Settings → Quick responses. Check the defaults exist on a fresh install (DataStore seed), that the sheet opens from the incoming-call screen and the floating pill, and that AI suggestions show when AI is on (or are hidden cleanly when it's off). Also check the predefined list is editable in Settings |
| B4 | **Privacy link in the app (item 25)** | Play may require it. Do it now, since a rebuild is needed anyway | Item 25 below, unchanged |
| B5 | **NEW (owner asked to include): Call assistant (Sarvam), app side only** | Plan: `docs/SARVAM_PLAN.md`. Built so it needs **no app update later** | See "B5 spec" below. A new, separate module `feature/assistant`; the only touch to existing code is one Settings row and its nav route. **No new permissions** (it uses CALL_PHONE + INTERNET, which the app already has). No FCM |

### B5 spec: Call assistant (exact; don't extend)

1. **Settings → Call assistant** (new row, Pro feature; `isPro()` is true in 1.x). Off by default.
   - "Assistant number" field (E.164, validated; the owner types their own Sarvam number; **never hard-code a number**).
   - **Customer-ready (so no rework later):** on opening the page, if signed in, call `GET https://dailer.giantrock.org/api/assistant/config` (Bearer Firebase ID token). Response `{"number":"+91…","status":"active|trial|expired","minutes_left":60}` → fill the number field read-only and show status and minutes. On 404/503/network error, fall back silently to the typed number. Test both paths.
   - Per SIM, three switches: **No answer** (after 20 s), **Busy**, **Unreachable**.
   - Turning a switch on dials the operator code through the chosen SIM with `TelecomManager.placeCall(Uri.fromParts("tel", code, null), extras with PhoneAccountHandle)`:
     on `**61*<num>*11*20#`, `**67*<num>#`, `**62*<num>#`; off `##61#`, `##67#`, `##62#`. **Never `##002#`.**
     Show the operator's reply (the MMI result), and keep the switch state only after you confirm it.
   - A "Check status" button (`*#61#`, `*#67#`, `*#62#`). A short explainer: "Calls you miss go to your AI assistant. Your operator may charge for forwarded calls."
   - Turning the whole feature off clears all three per SIM.
   - **Routing switches (owner, 2026-12-05), each one on/off, all OFF by default.** Shown as "Send to my assistant":
     | Switch | How it works |
     |---|---|
     | Unanswered calls | Operator `**61*` (above) |
     | When I'm busy / I decline | Operator `**67*` (above) |
     | Phone off / no signal | Operator `**62*` (above) |
     | **Waiting calls** (a 2nd call while on a call) | The app rejects the waiting call, so the operator's busy forwarding sends it to the assistant. Needs "busy" on; the switch is disabled with a hint otherwise |
     | **First-time callers** (number never seen in the call log or contacts) | `ProtectionScreeningService` rejects the call (`setRejectCall(true)`, no notification, logged in Recents as "Sent to assistant"), so busy forwarding takes it. Needs "busy" on |
     | **Unknown numbers** (not in contacts) | Same mechanism. Needs "busy" on |
     | **Calls to my assistant number** (direct and callbacks) | Server/agent side only. The app sends the flag in `PUT /api/assistant/settings`; nothing local |
     The screening change must be **one isolated check at the start of the existing decision**, behind these switches. With
     the switches off, screening behaves **exactly** as in vc4: add a test proving the default path is unchanged. Emergency
     numbers, favourites and contacts marked "always ring" are never redirected.
   - The app sends the switch state to `PUT https://dailer.giantrock.org/api/assistant/settings` (best effort; 404 is ignored).
2. **Ask my assistant to call** (outbound): a button on the contact page and call details, and in the keypad's ⋮ menu.
   A sheet asks for: purpose (Deliver a message / Ask a question / Confirm appointment / Reschedule / Running late /
   Custom), the message in the owner's own words, "Need a reply?" (switch), language (Hindi/English). **Confirm**, then
   `POST https://dailer.giantrock.org/api/assistant/call` with `{to, contact_name, purpose, message, reply_needed, language}`
   (Bearer Firebase ID token). Show "Your assistant is calling <name>…"; the result shows up as an Assistant note.
   On 404/503: "Assistant calling isn't set up yet." Outbound only to the number picked, one call at a time; never bulk.
   Agent definitions: `docs/SARVAM_AGENTS.md`.
3. **Assistant notes** (the review screen; this replaces "Assistant messages" below and keeps the same endpoint and
   contract, plus fields `direction` (inbound|outbound), `kind` (forwarded|callback|direct|outbound), `category`,
   `summary`, `reply`, `reached`, `callback_number`). Filters: All / Inbound / Outbound / Urgent. Extra button
   **Save to contact notes** (adds the summary as a private note on that contact; the switch "Save assistant notes to
   contacts automatically" is off by default).
4. **Assistant messages** screen, reached from the Call assistant page and from a chip on Recents' missed-call strip when there are unread messages:
   - Gets `GET https://dailer.giantrock.org/api/assistant/messages?since=<iso>` with `Authorization: Bearer <Firebase ID token>`. It needs Google sign-in; when not signed in, show "Sign in to see messages".
   - Response contract (the server will match it exactly):
     `{"messages":[{"id":"…","caller":"+91…","agent_number":"+91…","started_at":"ISO","duration_s":42,"caller_name":"…","reason":"…","callback_time":"…","urgent":false,"transcript":[{"role":"agent|user","text":"…"}]}]}`.
     A 404/503 or network error shows "Assistant messages aren't set up yet". It must never crash or block anything.
   - Each item: caller name (or contact name looked up by `caller` locally) and number, reason, callback time, an urgent badge, time and a transcript (expandable). Buttons **Call back**, **Message**, **Delete** (local hide).
   - Fetch on screen open, plus a WorkManager periodic job every 30 min (unmetered or any network, battery not low) that posts a **local** notification "AI took a message from <name>" for new items. Store the last-seen id in DataStore.
5. The privacy policy text change is done on the website by the PC session. Add one line to `docs/PRIVACY.md`: "Call assistant (optional): forwarded callers speak to a Sarvam AI agent; their message is stored on GIANT ROCK's server for 30 days and shown in the app."
6. Tests: operator-code builder (per type, on/off, E.164, never `##002#`), JSON parsing of the contract (including missing fields), the 404 → "not set up" state, the routing rules (first-time/unknown/waiting; emergency, favourites and always-ring never redirected), and that the default screening path is unchanged.
7. The server side (`/api/assistant/*`, the on-start hook and the Sarvam webhook) is **not** in this build. Don't write server code here.

Then: `testDebugUnitTest lintDebug`, build vc5, push. Exact file names (the PC script expects them): `release/1.1.0-5/git-dailer-1.1.0-5-unsigned.aab`, `git-dailer-1.1.0-5-unsigned.apk`, `git-dailer-wear-1.1.0-100005-unsigned.aab`, `mapping.zip`, `mapping-wear.txt`. Write in this section exactly what was fixed.

## ▶ CURRENT STATE (2026-12-05, latest)

### Three builds, three purposes

| Build | Command flags | Package / name | Signed | Sent to owner |
|---|---|---|---|---|
| **Play release** | `-PappVersionCode=4 -PappVersionName=1.0.0 -Pgitdailer.drive=true -Pgitdailer.signin=true -Pgitdailer.unsigned=true` (+ `:wear:bundleRelease`) | `com.gitdailer.phone`, "Git Dailer" | **Unsigned** (owner signs with upload key) | AAB, APK, watch AAB in `release/1.0.0-4/` |
| **Play-safe sideload** | `-PappVersionCode=1001 -PappVersionName=1.0.1 -Pgitdailer.drive=true -Pgitdailer.signin=true -Pgitdailer.unsigned=true`, then apksigner with the cloud debug key | `com.gitdailer.phone`, "Git Dailer" | Cloud key | `GitDailer-PlaySafe.apk` |
| **Personal recording** | `-PappVersionCode=1001 -PappVersionName=1.0.1-rec -Pgitdailer.callrec=true -Pgitdailer.unsigned=true`, then apksigner with the cloud debug key | `com.gitdailer.phone.rec`, **"Git Dailer rec"** | Cloud key | `Git Dailer rec.apk` |

Sign command: `/opt/android-sdk/build-tools/37.0.0/apksigner sign --ks ~/.android/debug.keystore --ks-pass pass:android --key-pass pass:android --out dist/<name>.apk app/build/outputs/apk/release/app-universal-release-unsigned.apk` (delete `*.idsig`). `dist/` is gitignored.
Run `./gradlew --stop` and `--no-parallel` before each release build (R8 runs out of memory otherwise).

`-Pgitdailer.callrec=true` now adds `applicationIdSuffix ".rec"`, the label "Git Dailer rec" (`app/src/callrec/res`),
and skips `process*GoogleServices` (google-services.json has no `.rec` client; Firebase simply isn't initialised).
It still refuses to combine with `drive`. Never upload a callrec build to Play.

### Install problems the owner hit, and why (don't repeat)

| Owner saw | Cause | Rule |
|---|---|---|
| "App not installed" | APK versionCode 1 vs installed Play build (vc 2–4) + different signing key | Sideload builds use versionCode **1000+**. Changing key needs an uninstall. |
| "Package appears to be invalid" | Owner opened an **unsigned** APK | Only send signed APKs for phone installs; label unsigned ones clearly. |
| Play Protect "App blocked to protect your device" | Accessibility service (call recording) in a sideloaded app, India fraud protection | Recording build needs Play Protect scanning off during install. Play-safe build has no Accessibility, no SMS. |
| Google sign-in does nothing | Cloud key SHA-1 `EE:27:BD:EA…` isn't registered; only the upload key `DF:DE:0D:5D…` is | Sign-in works only when signed with the owner's upload key. |

### Done today (all pushed)

- After-call note: an edited follow-up date/time is kept (`distinctUntilChanged` + `edited` flag); words still being dictated are saved on Save; times "9 p.m.", "5.30 pm", "tomorrow 6 pm", "11:15", "8 o'clock" parse correctly (`NoteExtractor.normalize`, `bareClock`); a past time in the picker shows a message.
- On-device AI faster: LiteRT-LM GPU backend with CPU fallback (crash-safe flag `gpu_ok`), warm-up on `refresh()`, `maxNumTokens` 1280, streamed output capped at 1500 chars so timeouts really cancel.
- Floating call pill: Hold button. One-handed keypad (Settings → Appearance: Off/Left/Right). Answer by voice while ringing (Settings → Calling; `VoiceAnswer.kt`, `VoiceCommands` tested).
- Build guard test for the recording service removed (owner's request).
- Copy-paste prompt for the owner's messaging app ("message island") was sent in chat (`dist/message-island-prompt.txt`, not in git).

### Open / waiting on the owner

- Play review may ask for an **in-app privacy policy link** (item 25 below). The owner cancelled it; add it only if Play rejects.
- Sarvam AI call agent (forward unanswered calls to a cloud AI number): needs a Sarvam account, an Indian virtual number and a server.
- Not built: Android Auto, tablet/foldable layouts, photo-based caller themes, groups/tags, calling goals, community intelligence.

## ✅ RELEASE 1.0.0 (4) BUILT (2026-12-05, owner request)

`release/1.0.0-4/`: `git-dailer-1.0.0-4-unsigned.aab`, `git-dailer-1.0.0-4-unsigned.apk`,
`git-dailer-wear-1.0.0-100004-unsigned.aab`, `mapping-wear.txt`, `mapping.zip` (unzip to `mapping.txt`;
zipped because it is over GitHub's 100 MB limit). Flags: `-PappVersionCode=4 -PappVersionName=1.0.0
-Pgitdailer.drive=true -Pgitdailer.signin=true -Pgitdailer.unsigned=true`. No call recording service
(Play build). The privacy policy link in the app (item 25) was NOT added. The AAB/APK in `release/1.0.0-3/` are deleted.
Personal sideload builds use `-PappVersionCode=1000+ -Pgitdailer.callrec=true`.

## (superseded) Owner first cancelled versionCode 4, then asked for it later the same day: it is built, see above. Item 25 itself is still not done.

The dead in-app link is fixed on the web instead: giantrock.org/delete-account redirects to dailer.giantrock.org/delete-account, which links to /privacy. Keep the notes below for a later update.

### (cancelled) item 25, privacy policy link in the app

Play's review requires the privacy policy to be **accessible from within the app**. The app has no link
to it (grep: no `dailer.giantrock.org/privacy` anywhere). Version 3 is NOT submitted yet. The owner will
replace it with version 4 in the same release. Small change only:

1. **Settings → About** (`SupportPages.kt` `AboutPage`, near the "Private by design" banner at line ~181):
   add two rows that open the browser (`Intent.ACTION_VIEW`, catch `ActivityNotFoundException`):
   - "Privacy policy" → `https://dailer.giantrock.org/privacy`
   - "Delete account and data" → `https://dailer.giantrock.org/delete-account`
2. **Onboarding** (first screen): a small text link "Privacy policy" under the welcome text, same URL.
   This is Play's "prominent disclosure" point before the call-log permission.
3. **Settings → Account**: the existing giantrock.org/delete-account link (item 20) should point to
   `https://dailer.giantrock.org/delete-account`. The owner dropped the shared giantrock.org page;
   `giantrock.org/delete-account` returns 404.
4. Strings in `values/strings.xml` (+ any translations present). Put the URLs in ONE constant
   (e.g. `core/common` `Links.PRIVACY`, `Links.DELETE_ACCOUNT`). Add a unit test that the constants are the
   https URLs above.
5. `testDebugUnitTest lintDebug` green, then build like item 16 but **`-PappVersionCode=4`** (wear
   **100004**), unsigned, into a NEW folder `release/1.0.0-4/`:
   `git-dailer-1.0.0-4-unsigned.aab`, `git-dailer-1.0.0-4-unsigned.apk`,
   `git-dailer-wear-1.0.0-100004-unsigned.aab`, `mapping.txt`, `mapping-wear.txt`.
   Delete the AAB/APK in `release/1.0.0-3/` (keep the mappings). Push.

The owner signs with `sign-dailer-4.cmd` on the PC.

## ▶▶ DONE: rebuild the SAME code as versionCode 3. Nothing else changes

Play already holds versionCode 2: the owner uploaded the first signed build, from before item 23. The final
code (commit `495b489` + docs) must go out as **versionCode 3, versionName 1.0.0**. **No code changes.**
Build exactly as item 16 with `-PappVersionCode=3 -PappVersionName=1.0.0 -Pgitdailer.drive=true
-Pgitdailer.signin=true -Pgitdailer.unsigned=true` (wear: versionCode **100003**). Commit to a NEW folder
`release/1.0.0-3/`:
- `git-dailer-1.0.0-3-unsigned.aab`
- `git-dailer-1.0.0-3-unsigned.apk`
- `git-dailer-wear-1.0.0-100003-unsigned.aab`
- `mapping.txt`, `mapping-wear.txt`

Then delete the AAB/APK files in `release/1.0.0-2/` (keep its `screenshots/` and `videos/`). Push.
The owner signs with `sign-dailer-3.cmd` on the PC and uploads once.

**✅ Done (cloud, 2026-12-05):** `release/1.0.0-3/` committed with the five files above, built from the
same code as `495b489` (only docs changed since). Checked: phone APK versionCode 3 / versionName 1.0.0,
watch AAB versionCode 100003. The AAB/APK files in `release/1.0.0-2/` are deleted; its screenshots, videos
script, mappings and docs are kept.

## ✅ CLOUD SESSION RESULT (2026-12-04)

- **23 done and pushed.** The "Pro features free until …" row now opens a Pro page: free-until date,
  what Pro includes, what is free forever, ₹299/year after the free year, no buy button. The onboarding
  text is now "A calm, private phone app. No ads, no tracking. Your calls stay on your phone." The About
  privacy text and README no longer claim "no internet". `release/1.0.0-2/` is rebuilt (same names,
  overwritten). Lint and tests pass, and the permissions are unchanged, so `PERMISSIONS.md` stays as it was.
  Not tested on a device.
- **24 blocked here: this cloud container has no Android emulator and no KVM**, so it cannot record the
  videos. On the PC, start an Android Studio emulator (API 34, Google Play image) and run
  `bash release/1.0.0-2/videos/record-videos.sh <apk>`. The script installs the APK fresh, seeds demo
  call history, prompts you through each step, records with `screenrecord` (30 s cap) and saves
  `video-1-default-dialer.mp4` and `video-2-phone-call.mp4` next to it. Commit them there.
- **20, 19, 21, 22 done and pushed** (details in the status table below). 232 unit tests + lint pass.
- **1.0.0 (2) build is committed on this branch in `release/1.0.0-2/`** with the exact names below,
  plus `README.md` and `PERMISSIONS.md`. All files are under 100 MB (`mapping.txt` is 94 MB; GitHub
  warns above 50 MB but accepts it). Sign on the PC with `sign-dailer.cmd`.
- **Manifest fix in this build:** LiteRT-LM pulled in Play Asset Delivery, which declared
  `ExtractionForegroundService` with `dataSync`. Removed (with its two siblings) in
  `core/ai/src/main/AndroidManifest.xml`; the only FGS type is now `phoneCall`. `USE_FULL_SCREEN_INTENT` stays.
  Untested on a device: on-device AI should be unaffected (the app downloads its own model and never
  uses asset packs), but check AI once on the phone.
- **Screenshots done:** `release/1.0.0-2/screenshots/01-keypad.png` … `06-protection.png`, 1080×1920, demo
  data (Asha Rao, Vikram Shah…), rendered by `app/src/test/.../play/PlayScreenshots.kt`. In-call is dark by design;
  the contact page shows a private note but no AI card (on-device AI can't run in the test).

## ▶ NEXT FOR THE CLOUD SESSION (owner's request, 2026-12-04, via the PC session)

Order (as in "Next session" below): **20 → 19 → 21 → 22 → `testDebugUnitTest lintDebug` → rebuild 16.**

**Owner test of the signed 1.0.0 (2) APK on a OnePlus (Android 14), 2026-12-04:** install OK, set as default
phone app OK, **Continue with Google works** (item 19 + the upload-key SHA-1 confirmed). Two fixes for a
rebuild (still versionCode 2, nothing is uploaded to Play yet), item 23:

| 23 | **(a) "Pro features free until …" does nothing when tapped.** `SettingsScreen.kt:264` is a `SettingsNavRow` with `onClick = {}` and a chevron, so it looks tappable. Make it open a small **Pro** page: "Pro is free for you until <date>". List what Pro includes (on-device AI, Google Drive backup + contact export, Calls Wrapped + statistics, calling cards, call minutes). Add "Free forever: calling, contacts, recents, blocking and protection". Say "After your free year, Pro is ₹299 a year. We'll remind you before it ends; nothing is charged automatically." No buy button in 1.0.0. **(b) Onboarding copy is out of date:** `app/.../values/strings.xml` `onboarding_body` says "no internet access", but the app now uses the internet for Google sign-in, Drive and the AI model download. Change it to "A calm, private phone app. No ads, no tracking. Your calls stay on your phone." Check that no other string still claims "no internet". Then rebuild 16 into `release/1.0.0-2/` (same names, overwrite) and push |

| 24 | **Play declaration videos, on an emulator (owner decision: not on the owner's phone)** | Two MP4s, each ≤30 s, 1080×1920 or the emulator's native portrait, demo data only, with the release build from item 23 (debug is fine if Firebase is skipped). **(1) `video-1-default-dialer.mp4`**: fresh install → onboarding "Set as default phone app" → the system "Set Git Dailer as your default phone app?" dialog → choose Git Dailer → Set as default → Recents shows call history. **(2) `video-2-phone-call.mp4`**: place a call from the keypad to a demo number (emulator: `adb emu gsm call` for incoming, or outgoing to any number) → in-call screen with timer → the ongoing-call notification and the green call pill → end the call. `adb shell screenrecord`. Commit to `release/1.0.0-2/videos/`. The PDF Office session uploads them as unlisted YouTube videos for the call-log and `phoneCall` FGS declarations |

**Screenshot 03 (contact page): dropped by the owner. Don't re-render it; the listing uses 01, 02, 04, 05, 06.**

**Delivery of the 1.0.0 build. The owner wants it in git, not only in chat.** Your safety check blocks
new branches, so **commit the files on THIS branch** (`claude/premium-android-dialer-mhmjn8`) in the
folder `release/1.0.0-2/`, with these exact names (the owner's `sign-dailer.cmd` expects them):

| File | What |
|---|---|
| `release/1.0.0-2/git-dailer-1.0.0-2-unsigned.aab` | phone AAB, versionCode 2, 1.0.0, `-Pgitdailer.drive=true -Pgitdailer.signin=true -Pgitdailer.unsigned=true` |
| `release/1.0.0-2/git-dailer-1.0.0-2-unsigned.apk` | unsigned **universal** release APK, same flags (owner test of Google sign-in) |
| `release/1.0.0-2/git-dailer-wear-1.0.0-100002-unsigned.aab` | watch AAB |
| `release/1.0.0-2/mapping.txt` (+ `mapping-wear.txt`) | R8 mappings |
| `release/1.0.0-2/PERMISSIONS.md` | from the **merged release manifest**: every `uses-permission`, and every service with its `foregroundServiceType`. Say whether `USE_FULL_SCREEN_INTENT` stays (source: phoneCall only in `telecom/service`; DATA_SYNC removed in `core/ai`). Check that WorkManager or any library adds no other FGS type |

Each file is under GitHub's 100 MB limit. If one isn't, say so in your chat. Delete the folder in the commit after
1.0.0 is on Play. Push after each item so the PC sees progress. The remote moved to
`https://github.com/Manish22med003/dailer.git`; if a push fails, give the exact error.

**After the build (lower priority): Play phone screenshots.** The PC can't reach the owner's phone over
Wi-Fi debugging yet, so render 6 screenshots with Roborazzi/Paparazzi (or a Compose screenshot test)
at **1080×1920 PNG**, light theme, **demo data only** (made-up names like Asha Rao, Vikram Shah, numbers
+91 98xxx 0xxxx; no real contacts): 1 Keypad with T9 results, 2 Recents, 3 Contact page with notes and
AI summary, 4 In-call screen, 5 Call statistics / Calls Wrapped, 6 Protection settings. Commit them to
`release/1.0.0-2/screenshots/01-keypad.png` … `06-protection.png`. No device frames, no text overlays.

Play side is ready: listing, graphics, Data safety, https://dailer.giantrock.org/privacy and
/delete-account are live. Only the build is missing.

## Current status (updated by the cloud session, 2026-12-04)

| # | Status |
|---|---|
| 1–3, 5–9, 11–13 | **Done** (in rc9). AI everywhere, Wear OS, SIM by group, announce callers, call minutes, follow-ups, contacts to Google, VCF to Drive, Drive on `drive.file`, AI sign-in gate (`-Pgitdailer.signin=true`) |
| 4 | Open (optional): missed-call AI nudge, not started |
| 10, 17 | **Done after rc9**: Credential Manager sign-in (`data:account`) + Firebase Auth via google-services (release only; debug skips `process*DebugGoogleServices`, Firebase then absent) |
| 14 | **Done**: rc9 built and sent |
| 15 | **Done after rc9**: call log requested only with the dialer role (`AppPermission.requestable`, `rememberCallLogAction`, `AppPermissionTest`) |
| 16 | **Done**: `release/1.0.0-2/` on this branch (see result above). Earlier note: **Partly**: unsigned AABs built with `-Pgitdailer.unsigned=true` and sent to the owner. **Not pushed to `release/1.0.0-2`**: the cloud session's safety check blocks pushing other branches. Rebuild after 19–22 |
| 18 | **Done, replaced by 20** |
| 19 | **Done**: `SignInResult.Failed(unavailable)`, `SignInErrors`, `SignInMessage`; Settings and the AI gate show "isn't available in this build" / "Couldn't sign in. Try again."; class, status code and type logged; release Firebase failure returns Failed and saves nothing. Tests in `core/common/.../AccountTest.kt` |
| 20 | **Done**: "Delete my Git Dailer data" (`AccountDataEraser`: revoke Drive, optional folder delete, forget + sign out); `currentUser.delete()` removed; row links to giantrock.org/delete-account. Tests with fakes |
| 21 | **Done**: `ForcedUpdate.kt` (`UpdatePolicy`, `UpdateRequiredScreen` with emergency-only dialling) + `MainActivity.onResume` IMMEDIATE flow; Play installs + release only; `ForcedUpdateTest` with `FakeAppUpdateManager`; PRIVACY line |
| 22 | **Done**: `ProStatus` (ENFORCED=false → always Pro), DataStore `pro_free_year_started_at` (earliest wins, in backups), one `isPro` gate (stats, cards, minutes, AI), Account row "Pro features free until <date>", About line. `ProStatusTest` |
| Also new | Green ongoing-call pill with live voice wave + timer (`OngoingCallPill` in `MainActivity.kt`) |

**Next session, in order:** 20 → 19 → 21 → 22 → full `testDebugUnitTest lintDebug` → rebuild 16
(`:app:bundleRelease :wear:bundleRelease :app:assembleRelease -PappVersionCode=2 -PappVersionName=1.0.0
-Pgitdailer.drive=true -Pgitdailer.signin=true -Pgitdailer.unsigned=true`) → owner signs on PC.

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
| 21 | **Forced update (owner decision 2026-12-04; must ship IN 1.0.0, before 16, so 1.0 users can be forced later)** | Play In-App Updates (`com.google.android.play:app-update-ktx`). On every `MainActivity.onResume`: `appUpdateManager.appUpdateInfo`; if `updateAvailability() == UPDATE_AVAILABLE` (or `DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS`) and `isUpdateTypeAllowed(IMMEDIATE)`, start the **IMMEDIATE** flow. If the user cancels or it fails, show a full-screen "Update Git Dailer to continue" with an Update button (re-launches the flow, else opens the Play listing). **Safety exceptions, never blocked:** answering/ending incoming calls (InCallActivity + InCallService), the in-call screen, and emergency dialling (the keypad must still dial 112/911/108 etc. via `PhoneNumberUtils.isEmergencyNumber`). Only the rest of the app is locked. Skip the check for non-Play installs (`getInstallSourceInfo` ≠ `com.android.vending`) and in debug. No server needed. Test with `FakeAppUpdateManager`. Add a line to PRIVACY.md: the app asks Google Play if an update exists |
| 22 | **Pro: free first year (owner decision 2026-12-04). 1.0.0 part only, before 16** | Business model: calling, contacts, recents, blocking/protection stay **free forever**. **Pro** = AI features, Drive backup (+ VCF to Drive), Calls Wrapped + call statistics, calling cards, call minutes. Every new user gets Pro **free for 1 year**, then **₹299/year**. 1.0.0 has NO billing and NO purchase UI (the listing says no in-app purchases). In 1.0.0 only: (a) `ProStatus` in DataStore: `freeYearStartedAt` = first app open (keep the earliest value; include it in the Android backup snapshot and the Drive backup so a new phone/reinstall keeps the original date); (b) one `isPro()` check (true while `now < start + 365 days`) around the Pro features, always true in 1.0.0, so 1.1 only flips the gate; (c) Settings → Account shows "Pro features free until <date>" and the About screen says "Calling, contacts and blocking are free forever". No server, no network. Billing itself ships in a later update well before the first year ends (forced update, item 21, makes sure everyone gets it). **Payments (owner decision):** Google Play Billing (yearly subscription ₹299) inside the Android app; Razorpay on the 1.1 web app (dailer.giantrock.org). Pro bought either way unlocks both, keyed to the Google account (the Worker keeps the entitlement in 1.1) |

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

## After 1.0: GIANT ROCK integrations (owner decision 2026-12-04: Kove items G1-G3 + G6 happen AFTER both apps launch; not in 1.0; do not build yet)

Rules: each app keeps working 100% alone; extras turn on only when both are installed (same GIANT ROCK signing key, signature-protected sharing). Repos stay where they are (Kove: gccera/safetext; Git Dailer: this repo); no code moves between accounts.

| # | With | Item | Notes |
|---|---|---|---|
| G1 | Kove (org.giantrock.kove, SMS) | Shared AI model | Each app exposes its verified Qwen3 file read-only through a provider; before downloading, use the other app's file if its SHA-256 matches. Send Kove the authority and URI when built |
| G2 | Kove | Shared spam rules + block list | Android's `BlockedNumberContract` is the shared block list (default dialer + default SMS app). The rules library is a copy per repo until the owner OKs code moving between repos (this repo is under manish22med003) |
| G3 | Kove | Contact cards | Recent SMS in call details, calls in Kove threads. Decline-with-text already reaches Kove (its RespondViaMessageService) |
| ~~G4~~ | Rokvault | ~~Scam-call shield~~ | **Declined by the owner 2026-12-04. Do not build.** |
| ~~G5~~ | Rokvault | ~~Fill phone-banking PIN~~ | **Declined by the owner 2026-12-04. Do not build.** (Emergency speed-dial, shared approve pattern and a More-apps row with Rokvault were declined too.) |
| G6 | Kove only (Rokvault declined) | App-to-app trust | `protectionLevel="knownSigner"` + `knownCerts` (each app's Play app-signing SHA-256, known after its first Play upload) and a runtime `hasSigningCertificate(SHA256)` allow-list for API 26–30 |

## Next task (owner decisions, 17 Dec 2026): reply language and Hindi reply gender
Spec: `docs/tasks/hindi-reply-settings.md`; texts: `docs/tasks/reply_bank.json`. Batch it into the next planned build; no separate release. Wording change included: replies say "busy", never "meeting", and "I'll step out" is removed (see "Wording change" in the spec). Situation rules added too: build part A now; part B takes the status from "Right now I'm..." (owner, 17 Dec). The assistant's automatic calendar status now says "busy", not "in a meeting".


# 📅 PocketCal link v1: Git Dailer side landed (cloud session, 2026-12-21, branch `pocketcal-link-v1`)

> PocketCal is now called **Daysie**. Newer state (names, trust list, observer, Recents row): "Daysie link v1" at the top of this file. Kept below as written.

**Contract (PocketCal's `TogetherContract` VERSION 1, read-only, one way PocketCal → us):**
- Authority `com.pocketcal.app.together`, exported with no manifest permission. PocketCal checks OUR signing cert on every call (Dailer Play key or the shared GIANT ROCK upload key) and throws SecurityException otherwise.
- `version`: one row, `version` = 1.
- `status`: one row about today: `state` (`working`|`weekend`|`holiday`|`leave`|`travel`), `label` (holiday name, or null), `until_date` (last away day, ISO), `back_on_date` (first working day after, ISO), `source`.
- `occasions?days=n` (default 7, max 31): `name`, `date` (ISO), `kind` (`birthday`|`anniversary`), `years` (nullable), `source`.
- We trust PocketCal only when it is installed AND signed with its release cert `E1:8E:33:4F:47:F1:5E:A6:5D:3E:45:A7:59:13:1D:AA:31:57:98:9A:22:10:01:2E:43:90:D7:53:0E:3A:64:7B` (`hasSigningCertificate`, checked before every read). Fail closed: anything else returns nothing.

**What landed:**
- `data/local/.../PocketCalLink.kt`: pure `PocketCalContract` (constants, pin, tolerant row parsing; unknown state/kind or missing name/date drops the row). Tests: `PocketCalContractTest` (7).
- `data/local/.../PocketCalReader.kt` (Hilt singleton): `trusted()`, `version()`, `status()`, `occasions(days)`. Catches SecurityException, IllegalArgumentException and any provider failure, returns null/empty. Blocking: call off the main thread.
- `app` manifest: `<queries><package android:name="com.pocketcal.app"/></queries>`.
- Assistant: `AssistantRepository.applyCalendar()` reads `status()` under the existing **Follow my calendar** switch (assistant on). `AutoStatus.away()` maps `leave` → Out of office, `holiday` → On holiday, `travel` → Travelling, with back-on "tomorrow" / "on Monday" / "on 5 January". Order: driving, then PocketCal away, then calendar busy, then sleeping. Only the state and dates are used; the holiday name and any titles are never sent. Restoring the user's own status afterwards uses the existing logic. Tests: 3 new in `AutoStatusTest`.
- Birthdays/anniversaries: reader only, no UI yet (candidate: the wish planner, "Call Rahul, he turns 30 today").

**Open:** not tested on a device or against a real PocketCal install. The assistant does not yet re-check when PocketCal changes (PocketCal calls `notifyChange` on `status`/`occasions`; a `ContentObserver` could trigger `AutoStatusWorker`). Today it is picked up at the 30-minute sync and when the assistant page opens. The trust pin is PocketCal's release key only (no shared upload key), as asked.
