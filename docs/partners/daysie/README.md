# Daysie (formerly PocketCal): app-link contract, copied for the Git Dailer cloud session

The cloud session has no access to the Daysie repo (github.com/manish22med003/pocketcal), so the PC copied the files that define the link here (read-only reference, NOT compiled: they sit under docs/).

- Source: manish22med003/pocketcal @ b7c7b85 (copied 2026-12-27).
- `TogetherContract.kt`: authority `com.pocketcal.app.together`, paths, columns, version, trusted signers (it pins Git Dailer Play C6:33…, Kove Play F0:46…, shared upload 3D:EA…).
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

