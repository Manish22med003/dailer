# Daysie event intents (for Kove)

How another app opens a filled-in event in Daysie. Written for the Kove session.

**Status: built and unit-tested only. Nothing here was tested on a device, and nothing was tested with Kove.**

**Changed in Daysie 1.5.4 (1 January 2027): an event can have a time of day.** `beginTime` and `endTime` are now kept
as times when `allDay` is false or missing. Before, only their dates were used. See "Dates and times" below.
Kove no longer needs to write "At 7:30 PM" at the top of the note.

Daysie's package is `com.pocketcal.app`. The activity is `com.pocketcal.app.MainActivity`.
Code: `app/src/main/java/com/pocketcal/app/intents/EventIntents.kt`.

## The two intents

| | New event | Open a saved event |
|---|---|---|
| Action | `Intent.ACTION_INSERT` | `Intent.ACTION_VIEW` |
| Type | `vnd.android.cursor.dir/event` | `vnd.android.cursor.item/event` |
| Category | `DEFAULT` (added by `startActivity`) | `DEFAULT` |

Set the type with `setType(...)`. Daysie does not read the data URI.
Set the package to `com.pocketcal.app`, or Android may show a chooser with other calendar apps.

These are the standard Android calendar intents. **Any app on the phone can send them, not only Kove.**
Daysie does not check who the sender is. So:

- Daysie never saves by itself. The user must tap Save.
- Every extra is treated as untrusted.
- An extra can never change a saved event.

## Extras for INSERT

All extras are optional. A wrong type, a bad value or a value that is too long never fails the request. It is dropped and the rest is used.

| Extra | Type | Use in Daysie | Limit |
|---|---|---|---|
| `title` (`CalendarContract.Events.TITLE`) | String | Title | 120 characters, one line |
| `description` (`Events.DESCRIPTION`) | String | Note | 2,000 characters |
| `eventLocation` (`Events.EVENT_LOCATION`) | String | Added to the note on a new line | 200 characters; note still 2,000 in total |
| `beginTime` (`CalendarContract.EXTRA_EVENT_BEGIN_TIME`) | long, epoch milliseconds | Start date, and start time when not all-day | Years 1900 to 2200 |
| `endTime` (`CalendarContract.EXTRA_EVENT_END_TIME`) | long, epoch milliseconds | End date, and end time when not all-day | Years 1900 to 2200 |
| `allDay` (`CalendarContract.EXTRA_EVENT_ALL_DAY`) | boolean | How the times are read | |
| `rrule` (`Events.RRULE`) | String | Repeats yearly | Only `FREQ=YEARLY` |
| `com.pocketcal.app.EXTERNAL_ID` | String | Your id for the event | 1 to 128 characters |

Longer text is cut to the limit. Control characters are removed.

### Dates and times

An event in Daysie is all-day, or it has a start time and an optional end time.
Times are the phone's own wall time, to the minute. Daysie stores no time zone.

**All-day: `allDay = true`.**

- The times are read in UTC, as CalendarContract says. Send UTC midnight of the first day as `beginTime`. Send UTC midnight of the day **after** the last day as `endTime`.
- The event has no time of day. This is unchanged from before 1.5.4.

**Timed: `allDay` false or missing.**

- `beginTime` and `endTime` are read in the phone's time zone. The date and the time of day both come from there.
  7:30 PM on 12 January in Los Angeles is saved as 12 January, 7:30 PM, although it is already 13 January in UTC.
- Seconds are dropped.
- No `endTime`: the event has a start time and no end time.
- `endTime` on the same day: it is the end time. It must be at least one minute after the start, or it is dropped.
- `endTime` on a later day: the event runs from the start day to that day, with both times. An event from 10:00 PM to 2:00 AM is two days.
- `endTime` at exactly midnight: the event ends on the day before and has no end time. 10:00 PM to midnight is one day, start 10:00 PM.
- `beginTime` at exactly local midnight, with no `endTime` or an `endTime` that is also local midnight: read as all-day.
  This is for senders that mark whole days with local midnights and no flag. To send an event that really starts at midnight, give it an end time.
- After Save, Daysie reminds the user at the start time minus the lead the user chose in the editor (30 minutes unless changed), when the event's category reminds.
  The sender cannot set the lead.

**Both.**

- No `beginTime`, or one outside 1900 to 2200: the editor opens on today, all-day.
- `endTime` before or equal to `beginTime`, or outside the range: the end is dropped. The event is one day. A start time is kept.
- An event longer than 366 days: the end date and the end time are dropped.
- `endTime` without `beginTime` is ignored.

**Where a time cannot be kept.** Some events in Daysie are always all-day:

- An event that repeats every year (`rrule` with `FREQ=YEARLY`). It opens as repeating and all-day.
- An event in a category that is whole days by nature: Birthday, Anniversary, Holiday, Off / Leave and Documents.

In both cases the editor still holds the time you sent. If the user switches to "One Day" or picks a category that takes a time,
the time is shown again. It is saved only then. Nothing tells the sender which happened.

### Repeat

- `FREQ=YEARLY` (with no `INTERVAL`, or `INTERVAL=1`) opens the event as repeating every year. The end date is then not used.
- Daysie repeats yearly without an end. `COUNT` and `UNTIL` are ignored.
- Every other rule is ignored. The event does not repeat.

### Category

Daysie picks its usual default category. The user can change it in the editor. The sender cannot choose it.

The usual default is the first category in the user's list, which is Birthday unless the user changed the order.
Birthday cannot have a time. So for a **timed** event that does not repeat yearly, Daysie picks differently, to keep the time you sent:

1. the usual default, if it can have a time;
2. otherwise the first category the user made themselves;
3. otherwise Business Travel, the only built-in category that can have a time.

An all-day event and a yearly event still open in the usual default, as before.

## The external id

`com.pocketcal.app.EXTERNAL_ID` is your own id for the event. Daysie stores it on the event when the user saves.

- Allowed characters: `A-Z a-z 0-9 . _ : @ / + = -`. Length 1 to 128.
- An id with any other character, or a longer one, is **ignored**. It is not cut. The event then opens with no id.
- Ids are shared by all apps. Daysie cannot know reliably which app sent an intent. Start your ids with your own prefix, for example `kove:`.

**The same-id rule.** INSERT with an id that a saved event already has opens that saved event, as it was saved. It is never a second copy. The extras of the second INSERT are not used. Kove cannot change a saved event through this intent; only the user can, in the editor.
This covers the time as well: a second INSERT cannot add, change or remove the time of a saved event.

If the user deleted the event, INSERT with that id opens a new filled-in event again.

The id is kept in Daysie backups and comes back on restore. So are the times.

## VIEW

Send the id in the same extra, `com.pocketcal.app.EXTERNAL_ID`.

- An event has that id: Daysie opens it in the editor.
- No event has that id, or the id is missing or not allowed: Daysie shows the calendar. The result is cancelled. Daysie stays open.

## Results

Use `startActivityForResult` (or an `ActivityResultLauncher`).

| Result | Meaning |
|---|---|
| `RESULT_OK` | The user tapped Save and the event is stored. |
| `RESULT_CANCELED` | Anything else: Cancel, back, swipe down, Delete, or the user left. |

- The result has no data. No event details go back to the sender.
- After Save or Cancel, Daysie closes and the user is back in your app.
- One exception: Daysie was already open and the intent was sent with `FLAG_ACTIVITY_NEW_TASK`. Then the editor opens in the Daysie that is open, Daysie stays open afterwards, and Android delivers no result. Do not add that flag.
- `RESULT_OK` after VIEW means the user saved the event again in the editor, with or without changes.
- If you use plain `startActivity`, it works the same but you get no result.

## What the user may see first

- First launch of Daysie: the welcome, then sign-in, then the filled-in event.
- App lock on: the lock, then the event. The lock is never skipped.
- Free plan with 50 saved events: Save on a new event shows Daysie's normal upgrade message. Nothing is saved. If the user then closes the editor, the result is cancelled. Opening a saved event is never blocked.

## Example

```kotlin
private val addToDaysie = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
    if (result.resultCode == Activity.RESULT_OK) {
        // The user saved the event in Daysie.
    } else {
        // Not saved.
    }
}

fun openInDaysie(taskId: Long, title: String, notes: String, day: LocalDate) {
    val begin = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val end = day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val intent = Intent(Intent.ACTION_INSERT)
        .setType("vnd.android.cursor.dir/event")
        .setPackage("com.pocketcal.app")
        .putExtra(CalendarContract.Events.TITLE, title)
        .putExtra(CalendarContract.Events.DESCRIPTION, notes)
        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
        .putExtra("com.pocketcal.app.EXTERNAL_ID", "kove:task/$taskId")
    try {
        addToDaysie.launch(intent)
    } catch (e: ActivityNotFoundException) {
        // Daysie is not installed, or its version is older than this feature.
    }
}
```

A timed event is the same with real times and `allDay` false. Do not add the time to the note.

```kotlin
fun openTimedInDaysie(taskId: Long, title: String, notes: String, start: ZonedDateTime, end: ZonedDateTime?) {
    val intent = Intent(Intent.ACTION_INSERT)
        .setType("vnd.android.cursor.dir/event")
        .setPackage("com.pocketcal.app")
        .putExtra(CalendarContract.Events.TITLE, title)
        .putExtra(CalendarContract.Events.DESCRIPTION, notes)
        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, false)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start.toInstant().toEpochMilli())
        .putExtra("com.pocketcal.app.EXTERNAL_ID", "kove:task/$taskId")
    if (end != null) intent.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end.toInstant().toEpochMilli())
    addToDaysie.launch(intent)
}
```

**Older Daysie.** Daysie 1.5.3 and earlier do not have these intents at all. A Daysie that has the intents but not the
times was never released. So if the intent resolves, the times are kept; Kove needs no version check for this.

To open the saved event later, send `Intent.ACTION_VIEW` with type `vnd.android.cursor.item/event`, the same package and the same id extra.

On Android 11 and later, Kove needs a `<queries>` entry for `com.pocketcal.app` in its manifest only if it wants to check that Daysie is installed before sending. Sending and catching `ActivityNotFoundException` needs none.

## Not tested

- Nothing was run on a phone or an emulator. The rules above are covered by unit tests on the JVM only.
- Nothing was tried with Kove.
- Not seen on a device: the result reaching the sender, the first-launch order, the app lock, rotation, and reopening from Recents.
- The database changes (version 4 to 5 for the id, 5 to 6 for the times) are covered by a migration test that runs on the JVM, not on a phone.
- The time pickers, the reminder at the chosen time and how a timed event looks in each view were not seen on a device.
