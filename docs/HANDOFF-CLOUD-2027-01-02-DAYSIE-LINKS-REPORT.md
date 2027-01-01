# Report: Git Dailer: shared reminders with Kove and Daysie (cloud session, 1 Jan 2027)

Answer to `docs/HANDOFF-CLOUD-2027-01-02-DAYSIE-LINKS.md`. Built and unit-tested only. **Nothing was tried on a phone, with Kove, or with Daysie.** No signing, no upload, no deploy, no release made for this: it goes into the next planned version (after 1.7.1).

## 1. The shared reminders list: what is built, what is missing, who goes first

The repo has no record of the 27 Dec agreement itself, only Git Dailer's proposal of 26 Dec (`docs/HANDOFF.md`, "one Reminders list"). I compared the code with that proposal. If the agreed version differs, tell the cloud which columns changed.

| Part | State before | Now |
|---|---|---|
| Git Dailer `reminders` path in its provider | missing | **built** (below) |
| Kove `reminders` path (bills, message dates) | not in any Kove code the cloud can see | missing, Kove's side |
| Daysie `reminders?days=n` (`TogetherContract` VERSION 2) | the copy in `docs/partners/daysie/` is VERSION 1, no such path | missing, Daysie's side |
| Git Dailer readers for Kove's and Daysie's rows, and their rows on our Reminders page | missing | still missing: they need Kove's and Daysie's paths first |
| Tap a row from another app to open it there (`deep_link`) | missing | still missing (needs the other apps' columns) |
| Git Dailer reminder → Daysie day | missing | **"Add to Daysie" built** (section 2), the user saves it in Daysie |

**Who goes first:** Kove and Daysie. Git Dailer's path is ready now. Git Dailer reads theirs once they ship. Daysie needs a way to read ours, too (below).

### What was built: `reminders` path
- `content://com.gitdailer.phone.recent_scam_contacts/reminders`, code in `data/local/.../SharedReminders.kt` and `RecentScamContactsProvider`.
  - Columns as proposed: `id`, `kind` (`callback` | `follow_up`), `due_at` (ms), `name`, `number`, `note`, `updated_at` (ms; we have no edit time, so this is when the reminder was made).
  - `id` is `gitdailer:reminder/<row number>`, the same id as the Daysie event.
- Rows: reminders that are not done and are due within 30 days (overdue ones included), oldest first.
- **Signature check unchanged:** the same caller check as every other path. Today only a Kove signed with a pinned key may read it, and our own app. No rows while "Share with Kove" is off.
- The contract `version` row stays 3. Raising it would have changed how Git Dailer reads Kove. A reader finds the new path by asking for it (an unknown path throws `IllegalArgumentException`, as `version` did for v2).
- `notifyChange` on `.../reminders` whenever a reminder is added, done or removed (`KoveFamilySync`).
- **Daysie cannot read it yet.** Letting Daysie in means adding Daysie (pinned by `DaysieSigners.PINS`) to our provider's caller check. I did not, because the task said to keep the check as strict as it is. **Owner decision:** let a pinned Daysie read `reminders` (only that path), yes or no? "Add to Daysie" covers the user's need until then.
- This path serves a name, a number and a note, unlike `recent`, `ask` and `family`, which serve none. That is what the proposal listed, and it stays on the phone (provider to provider).

## 2. "Add to Daysie" on a reminder

Settings → Reminders: each reminder gets an **Add to Daysie** button next to Cancel reminder. It follows `docs/partners/DAYSIE-EVENT-INTENTS.md`:
- **Shown only when Daysie answers the intent.** That means `ACTION_INSERT` with type `vnd.android.cursor.dir/event` and package `com.pocketcal.app` resolves to Daysie: Daysie 1.5.4 and later. Daysie missing or older: no button. The manifest `<queries>` now declares that intent (the package was already there). `ActivityNotFoundException` is caught.
- The tap opens Daysie's editor filled in. The user taps Save there. "Added to Daysie" is shown only for `RESULT_OK`. Nothing is added in the background, and no `FLAG_ACTIVITY_NEW_TASK` is set (it would lose the result).
- **The event:**
  - Title: "Call <name or number>" (one line, at most 120 characters).
  - Note: the reminder's note, or no note.
  - A reminder has a time, so it is sent as a timed event: `allDay` false, `beginTime` = the reminder's time, no end. The time is not in the note.
  - The id is `gitdailer:reminder/<row number>`: no name, number or other personal detail. It uses Daysie's allowed characters; an id that doesn't fit is not sent.
  - A second tap on the same reminder opens the event already saved in Daysie (Daysie's same-id rule), never a copy.
- A whole-day item would be sent as all-day with UTC midnights (`DaysieEvents.allDay`, tested). No Git Dailer reminder is whole-day today, so nothing uses it yet.
- Nothing goes to a server, no analytics, no new permission.
- Code: `data/local/.../DaysieEvents.kt`, the Reminders page in `feature/settings/.../DataPages.kt`, 3 strings.

## Tests (written first, failed before the code)
- `DaysieEventsTest` (8, Robolectric): the intent's action, type, package, title, note, all-day flag, times and id; the id has no name or number and fits Daysie's rules; the title is one line and cut; whole day as UTC midnights; no button when Daysie is missing or too old; button for Daysie 1.5.4; only `RESULT_OK` counts as added.
- `SharedRemindersTest` (4): columns, which reminders are served, the fields, blank text as null.
- Full run: see the result line at the end of this file.

## Not tested (the PC tests on the phone)
- Nothing ran on a phone. Daysie 1.5.4 is not public, so the button has never been seen. Not seen: the button appearing, Daysie's editor opening filled in, the result coming back, and the "Added to Daysie" message.
- The `reminders` path was never read by a real Kove; the `notifyChange` was never seen by a real observer.
- The Reminders row with two buttons was not looked at on a small screen: a long name may wrap.

## Result
`./gradlew testDebugUnitTest test :app:lintDebug` on 1 Jan 2027: **680 tests, 0 failures** (668 + 12 new), lint clean. Debug only; no release build for this.
