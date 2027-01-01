# Cloud task: Git Dailer: shared reminders with Kove and Daysie

Approved by the owner on 1 January 2027. Written by the PC session (PDF Office) for the Git Dailer cloud session.
This is an extra task. Finish anything the owner has already marked urgent first.

## What to do

1. The shared reminders list with Kove and Daysie was agreed on 27 December. Compare it with the code and list what is built, what is missing and which app must go first.
2. Build the missing Git Dailer part. Keep the signature check on the other apps exactly as strict as it is now.
3. If a reminder has a date, offer "Open in Daysie" through the contract file.

Id prefix: `gitdailer:`

## Rules for the Daysie link

Daysie is our calendar app (`com.pocketcal.app`). The exact contract is in `docs/partners/DAYSIE-EVENT-INTENTS.md`, copied here from the Daysie repository. Follow that file.

1. **Only Daysie 1.5.4 and later understands the link, and 1.5.4 is not public yet.** Show "Add to Daysie" only when the INSERT intent resolves for the package `com.pocketcal.app`. Declare that package and intent under `<queries>` in the manifest, or Android hides Daysie from the check. Otherwise show no button. Catch `ActivityNotFoundException` too.
2. The user taps our button, then taps Save in Daysie. Never add anything in the background. Never say "Added" unless the result is `RESULT_OK`.
3. Everything stays on the phone. No server call, no analytics containing the event's content, no new permission.
4. Send a whole-day date as all-day, with UTC midnights. Do not put the time in the note.
5. Start the external id with this app's own prefix, given below. Put no name, number or other personal detail in the id.
6. Change only what this needs. Do not touch working features. Write the failing test first.

## Finish

- Unit tests for the intent: title, dates, all-day flag and id, plus the case where Daysie is missing or old.
- Say plainly in the report what was not tested on a phone. The PC session tests on the phone.
- No signing, no upload to Google Play and no deploy. Include this in the next planned version: do not make a release only for this.
- Push to your usual branch and add a short report beside this file.
