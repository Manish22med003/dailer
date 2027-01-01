# Daysie (formerly PocketCal): app-link contract, copied for the Git Dailer cloud session

The cloud session has no access to the Daysie repo (github.com/manish22med003/pocketcal), so the PC copied the files that define the link here (read-only reference, NOT compiled: they sit under docs/).

- Source: manish22med003/pocketcal @ b7c7b85 (copied 2026-12-27).
- `TogetherContract.kt`: authority `com.pocketcal.app.together`, paths, columns, version, trusted signers (it pins Git Dailer Play C6:33…, Kove Play F0:46…, shared upload 3D:EA…).
- **Git Dailer's Play keys for partners (both must be pinned, 1 Jan 2027):** V3.0 (Android 16 and older) `C6:33:91:14:18:E1:A1:FB:EE:41:92:B9:AE:E0:04:C6:73:12:58:BD:79:07:BF:71:4F:15:42:FE:5F:68:54:A3` and V3.2 (Android 17+) `0F:AF:AB:69:08:8F:08:31:8D:F9:93:78:EF:7D:89:3A:21:74:59:53:83:A1:6D:4F:A0:5B:C2:10:0C:76:3E:3A`. The copy of `TogetherContract.kt` here is Daysie's code as of 27 Dec and pins only C6:33…; Daysie adds 0F:AF… on its side.
- `TogetherProvider.kt`: how Daysie serves it and checks the caller.
- `TogetherContractTest.kt`: its tests.
- **Daysie's own Play app-signing SHA-256** (for Git Dailer's `DaysieSigners.PLAY`): see the PC's note in docs/HANDOFF.md once read from the Play install (pending).
- Daysie is the same package (`com.pocketcal.app`); only the name changed (24 Dec).

Don't edit these copies; ask the PC (owner relays) for changes on Daysie's side.

## Added 27 Dec: reminder + event model (for the shared Reminders list)
- `Entities.kt` / `Daos.kt`: Daysie's Room tables (events, reminders, categories).
- `EventExpander.kt`: how repeating events (birthdays, anniversaries) are expanded to days.
- `ReminderScheduler.kt`: how Daysie rings its own reminders (rule for the shared list: the owning app rings, the others only list).
- `Tasks.kt`: cloud task sync. `DocumentReminders.kt`: document expiry reminders. `BuiltInCategory.kt`: categories.

