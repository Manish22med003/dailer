# 02 — Screen-by-screen UI/UX recommendations (C)

Audit phase. No source code was changed. Ordered by how often each screen is used.

Each recommendation follows the rule set in the brief: **current → problem → proposal → why it is
better → what is preserved**. Every proposal was checked against the quality gates in §0. Where a
line number is given it was verified; other findings cite the file only.

"Before" evidence: the Play screenshots in `release/1.0.0-2/screenshots/` (light theme, demo data)
plus code reading. "After" mock-ups and Roborazzi baselines are produced at the start of the
implementation phase, one screen per pull request (see `05` §K).

## 0. Quality gates applied to every proposal

A proposal is rejected if it makes dialling slower, adds a tap to a frequent job, hides an action,
reduces readability, adds clutter or decorative motion, harms accessibility, or breaks the
four-tab navigation. Proposals that failed a gate are listed at the end (§10) with the reason.

---

## 1. Keypad (`feature/calls/.../keypad/KeypadScreen.kt`)

What is excellent and stays: press-on-down keys with spring scale and a haptic tick; T9 results
in a glass card that grows upward from the keys (best match nearest the thumb); long-press 0/1/2–9/*/#;
auto-sizing formatted number; paste/copy menu; SIM chip only on dual-SIM; backspace only with input.

| # | Current | Problem | Proposal | Why better |
|---|---|---|---|---|
| K1 | Empty input shows ~40 % blank screen above the number display (screenshot 01) | Prime screen space unused on the default tab | **Predictive suggestions when input is empty**: up to 3 rows in the same glass card: unreturned missed call (red glyph), a scheduled call due now, and the top frecency contact for this hour. Each row says why ("Missed 10 min ago", "Usually call at this time"). Off switch in Settings → Smart | One tap to the most likely call; reuses the existing card, so no new visual element. No layout shift: the card already occupies that space while typing |
| K2 | "Add to contacts" is the only action for an unknown number | Google/Apple also offer "Add to existing contact" and "Send message" | Replace the link with a compact row of text actions: **Create contact · Add to existing · Message** | Common jobs in one tap instead of leaving to Contacts |
| K3 | Keypad has a fixed column with no scroll | **Landscape and split-screen clip the keypad** (4 keys × 58–66 dp + display + call row + nav pill exceed ~360 dp height). Inferred from the layout; verify on device | Landscape: keypad on the right half, suggestions/number on the left (`WindowSizeClass` compact height). Split-screen: shrink keys to 52 dp minimum, hide letters | Usable on foldables (half-open) and in landscape cars/desks |
| K4 | Digits 28 sp light inside 66 dp keys | Digits look small for the key size (screenshot 01) | Digits 32 sp (see 03 §2) | Better legibility at no layout cost |
| K5 | Hard-coded English key descriptions "Star", "Pound", "Voicemail", "Plus" (`core/designsystem/.../component/Keypad.kt`) | Not localisable | Move to string resources | Required for any translation work |
| K6 | Speed-dial assignment leaves the app (system `ACTION_PICK`) and confirms with a Toast | Inconsistent with the in-app sheets used elsewhere | Reuse the favourites picker sheet; confirm with `ConfirmationMark` | Consistent, faster |
| K7 | Long-press on the call button does nothing | Redial is a frequent job | **Long-press Call = redial last number** (with haptic `longPress` and a TalkBack custom action). Tap with empty input keeps today's recall behaviour | Zero visual change, saves 2 taps |
| K8 | No video-call entry | Video calling is carrier-dependent | Only when a SIM account reports `CAPABILITY_VIDEO_CALLING`: a small video glyph left of backspace | Hidden when unsupported, so no clutter |

## 2. Recents (`feature/calls/.../recents/RecentsScreen.kt`, `RecentsViewModel.kt`)

Keep: row tap = call back (with "Call X" click label); grouping; filters incl. per-SIM; call-type
glyph plus colour; filter-specific empty states; stable keys; the Call back strip idea.

| # | Current | Problem | Proposal | Why better |
|---|---|---|---|---|
| R1 | Header: three **filled accent** icons (Stats, Clear all, Settings) in the scrolling large title; the collapsed bar gets none (`RecentsScreen.kt:160`) | Decorative accent; destructive "clear all" is a top-level icon; Stats and Settings unreachable after scrolling | Header keeps **Stats** (outlined, `iconSecondary`) + an overflow **⋯** menu (Settings, Clear call history). The same two icons appear in the collapsed bar | Calmer header, destructive action one level deeper, actions always reachable |
| R2 | Call back strip repeats rows that also appear directly below | Duplication in the first screenful (screenshot 02) | Keep the strip **only when the missed rows are not in the first visible screenful**, or show it as one summary row ("2 missed calls to return ›" expanding inline). The strip's missed badge gets a content description | Same capability, less repetition, TalkBack says "missed" |
| R3 | Delete, Block, Report spam run immediately; Clear all confirms but has no undo | Easy to lose data or block by mistake | **Optimistic action + 5 s undo snackbar** for delete/block/report; Clear all keeps its confirmation and adds a title | Faster than dialogs, safer than today |
| R4 | No swipe actions; long-press menu not announced (`DialerRow` sets no `onLongClickLabel`) | Slower than peers; hidden for TalkBack | **Swipe right = call, swipe left = message** (configurable: message/delete/block), haptic at threshold, plus TalkBack custom actions on every row | One-handed speed; full accessibility parity |
| R5 | Blank while loading | Looks broken on slow devices | Skeleton rows after 150 ms | Perceived speed |
| R6 | Search recomputes grouping, formatting and location for all rows per keystroke (`RecentsViewModel.kt`) | Wasteful CPU on big logs | Pre-compute display rows once; filter the prepared list; debounce 80 ms | Smooth typing on 10 k rows |
| R7 | Info button is outlined while all other icons are rounded | Inconsistent | Unified icon set (03 §4) | — |
| R8 | Two adjacent rows for the same person (e.g. "Priya Nair" at 2:05 and 2:00, screenshot 02) | Grouping splits by call type; correct per AOSP rules but reads as duplication | Keep AOSP grouping; show a count badge "(2)" with mixed-type glyphs when consecutive calls with the same number are within 1 hour | Shorter list, same information |

## 3. Favourites (`feature/calls/.../favourites/FavouritesScreen.kt`)

Keep: 1-tap call, reorder with accessibility actions, keep-in-touch card, empty state.

| # | Current | Problem | Proposal |
|---|---|---|---|
| F1 | Remove favourite: immediate, no undo | Accidental loss | Undo snackbar |
| F2 | Edit mode uses ← / → arrows for "move up/down" in a grid | Wrong metaphor | Drag to reorder (long-press lift with haptic) + keep the TalkBack custom actions; arrows removed |
| F3 | Keep-in-touch rows put Dismiss right beside Call | Mis-tap risk | Dismiss by swipe or in the row's overflow; Call stays as the single trailing button |
| F4 | Picker sheet fixed at 480 dp | Overflows on small screens/large fonts | `heightIn(max = 90 % of screen)` |
| F5 | Edit/Done is a bare clickable text (< 48 dp, no button role) | Accessibility | `TextButton` with 48 dp target |
| F6 | Favourites and Recents are separate destinations | Apple and Google merged them into one "home" scroll | **Do not merge** (see §10). Instead add an optional "Recent with favourites" row on top of Favourites: the last 3 people you talked to, as avatars |

## 4. Contacts (`feature/contacts/.../list/ContactsListScreen.kt`)

Keep: sticky headers, A–Z scrubber with descriptions, work-profile section, stable keys.

| # | Current | Problem | Proposal |
|---|---|---|---|
| CL1 | Calling a contact takes 2 taps (row → Call); no long-press or swipe | Slower than Recents and peers | Long-press menu (Call, Message, Favourite, Share, Delete) and the same swipe actions as Recents. Row tap stays = open profile (predictable) |
| CL2 | Scrubber letters have ~6 dp padding | Hard to hit; vertical drag only | 24 dp wide hit strip on the edge; tap and drag; bubble preview of the letter with a tick haptic per letter (exists) |
| CL3 | Favourite star has no description and uses the warning colour | Meaning by colour only | Content description "Favourite"; `iconSecondary` |
| CL4 | No loading indicator | — | Skeleton rows |
| CL5 | No groups/tags filter | Relationship features need an entry point | A chip row under search: **All · Favourites · Family · Work · …** (from relationship tags, see 05 §H) shown only when the user has tags |

## 5. Incoming call (`feature/incall/.../InCallScreen.kt`)

Keep: full-screen over keyguard without dismissing it; contact media (photo/GIF/video) calling
cards; quick actions (Message, Remind me); call brief.

| # | Current | Problem | Proposal | Why better |
|---|---|---|---|---|
| IC1 | Answer/decline are buttons in every state | On the lock screen, buttons are easy to trigger in a pocket; no "moment" | **Locked: slide-to-answer** (horizontal track, haptic threshold, TalkBack falls back to two buttons with custom actions). **Unlocked: buttons** (as foundation spec §Screens already says) | Accidental-answer protection where it matters, speed where it doesn't |
| IC2 | Entrance is a plain activity start | Missed premium moment | Avatar scales in with `motion.emphasised`, name fades up 60 ms later, background colour sampled from the calling card. Reduced motion → crossfade. Total ≤ 350 ms, never delays the answer control | Feels premium; zero impact on answer speed |
| IC3 | Spam/protection warning presentation (see `ProtectionScreeningService` verdicts) | Must be impossible to miss without alarming | A single line under the name with icon + reason ("Possible spam: 6 short calls today, not in contacts"), danger colour only for high confidence | Explainable, calm |
| IC4 | No touch guard after answer | Cheek presses before proximity engages | Ignore touches for 500 ms after answer and while proximity is covered at ring time | Fewer accidental mutes/hang-ups |
| IC5 | The ringing screen's brief card shows the latest private note even on the lock screen | **Privacy defect (S1)** | While `KeyguardManager.isKeyguardLocked`, show only "Last talked 3 days ago"; notes and AI text appear after unlock | Notes stay private; the useful context stays |
| IC6 | A call that Telecom parks in `SELECT_PHONE_ACCOUNT` shows "Calling…" forever | **Reliability defect (S1)** | Show the existing SIM sheet inside the call screen, call `phoneAccountSelected(handle, remember)`; pre-select via the SIM chain | Calls from other apps work on "ask every time" dual-SIM phones |
| IC7 | A screened "silence" call still lights the screen | Defeats silencing | Silenced calls: no FSI, no `turnScreenOn`; a quiet notification only | Silence means silence |

## 6. Active call (`InCallScreen.kt`, screenshot 04)

Keep: blurred/gradient background from the contact; tray of large circular controls; red End
button; SIM chip ("via Jio"); HD label; DTMF keypad; conference sheet; audio route picker.

| # | Current | Problem | Proposal |
|---|---|---|---|
| AC1 | 5 controls in a 3+2 grid; Add call shown disabled | Disabled control adds noise | 2 × 3 grid: Mute · Keypad · Audio · Add · Hold · **Note**. Hide (not disable) controls the call can't do; "More" appears only if > 6 |
| AC2 | No in-call notes | Commitments forgotten | **Note** control opens a small sheet (keyboard or dictation); text pre-fills the after-call note. Encrypted like other notes |
| AC3 | Audio control label "Speaker" even with Bluetooth connected | Ambiguous route state | When > 2 routes: label shows the active route's **device name** ("Pixel Buds"), tap opens the route sheet |
| AC4 | Leaving the app shows only the notification | No glanceable call outside the app | **Picture-in-picture** mini window (name, timer, mute, end) when the user goes home during a call; opt-out in settings |
| AC5 | Call ended → screen closes | Abrupt; no confirmation of duration | 1.2 s "Call ended · 3:07" state, then close (skippable by tap; skipped entirely when the after-call note sheet will open) |
| AC7 | Failed calls end with "Call ended" for most causes | User doesn't know why or what to do | End state shows the reason in plain words (Telecom `getLabel()`/`getReason()` mapped) and, on dual-SIM, **"Try with SIM 2"** (user-confirmed, never automatic, never for emergency numbers) |
| AC6 | Quality indicators: HD only | Users asked for VoLTE/VoNR | Show **HD** and **Wi-Fi calling** (real properties). Do **not** show VoLTE/VoNR (not reliably exposed to third-party apps; see 04 §F) |

## 7. Contact profile (`feature/contacts/.../detail/ContactDetailScreen.kt`, screenshot 03)

Keep: private encrypted notes, recent calls, schedule a call, SIM per contact, best time to call,
AI brief with badge, delete confirmation, accounts footer.

| # | Current | Problem | Proposal |
|---|---|---|---|
| CP1 | Back/Edit float over the hero; the action row scrolls under a translucent bar, so labels show through (screenshot 03) and **Call disappears** once collapsed | Legibility + lost primary action | Collapsed bar becomes opaque-enough glass (tint ≥ 0.85 when blur unavailable) and **shows a compact Call button** next to Edit |
| CP2 | Call capsule dials `phones.firstOrNull()` (`ContactDetailScreen.kt:147`); Favourites dials `primaryPhone` | Same person, different number by screen | Use one resolver: super-primary → last used → first |
| CP3 | Up to 6 equal capsules (Call, Message, WhatsApp, Video, Mail, Star); Mail shown disabled | Crowded on 360 dp; ellipsized labels | Max 4: **Call · Message · Video (if supported) · More** (More = WhatsApp, Mail, Favourite, Share). Favourite moves to the top bar as a star |
| CP4 | Delete note, remove follow-up, block run immediately | Data loss | Undo snackbar |
| CP5 | Recent-call rows not tappable | Dead end | Tap opens call details for that call |
| CP6 | Long names wrap without limit in the display style | Very tall header | `maxLines = 2`, auto-size down to `title` |
| CP7 | Notes, calls, reminders in separate sections | No sense of the relationship over time | **Timeline** section (calls, notes, reminders, follow-ups interleaved by date), collapsed to the last 5 items. Feature in 05 §H |

## 8. Settings (`feature/settings/*`, screenshot 06)

Keep: in-module back stack, default-role banner, explicit privacy copy, permission page, rule
editor validation, delete-account flow with Drive checkbox, accent picker semantics.

| # | Current | Problem | Proposal |
|---|---|---|---|
| S1 | Switch thumbs are black; titles truncate ("Warn about failed caller verif…") | Looks broken; unreadable | Token fix (03 §1.2) + `ToggleRow` with 2-line titles and switch semantics |
| S2 | Hard-coded settings icon palette (`SettingsScreen.kt`), mixed icon sets | No dark/high-contrast variants | Tokenised tile colours with dark variants; one icon set |
| S3 | ~12 destructive actions without confirmation or undo (remove rule, remove all imported rules, cancel reminder, restore backup, remove AI model, clear diagnostics, speed-dial row tap removes it) | Data loss | Restore and "remove all" → confirmation with preview counts; the rest → undo snackbar; speed-dial row tap opens an edit sheet instead of removing |
| S4 | Tapping the account row signs out (after a dialog) | Unexpected meaning of a row tap | Account row opens an Account page (status, Pro, sign out, delete data) |
| S5 | File reads and diagnostics built on the main thread (Protection import, licence text, diagnostics) | Jank risk | Move to ViewModel + IO dispatcher |
| S6 | No search in Settings | ~60 settings across pages | Settings search field at top (filters titles and subtitles) |
| S7 | No privacy dashboard | Trust is the brand | **Privacy** page: what is stored (counts per data type), where (device, Android backup, Drive), retention, export, erase. See 05 §J |

## 9. Secondary screens

- **Call details**: "Delete from history" deletes all listed calls and navigates back with no
  confirmation (`CallDetailsScreen.kt:171`) → undo snackbar on the previous screen. Unify the
  action bar with the contact profile.
- **Statistics** (screenshot 05): two identical back arrows (top bar and "previous period") → period
  navigator uses ‹ › chevrons as a pair; hard-coded Wrapped gradient → tokenised gradient with a
  high-contrast flat variant; Ask field fixed 46 dp → `heightIn(min = 48.dp)`; chips 32 dp → 48 dp
  targets; chart gets per-bar TalkBack values.
- **After-call note**: Close discards typed text without asking → confirm if dirty (the editor
  already does this); follow-up rows have a doubled toggle (row + switch) → single `toggleable`.
- **Minutes**: tap-to-swap speaker is invisible → explicit "Swap speakers" action and a hint line.
- **Calling card editor**: hard-coded strings ("Name", "colour") and colours → resources/tokens;
  Cancel should revert a picked media file.
- **Onboarding**: add heading semantics to step titles; keep the one-tap "Set up everything".
- **Widget**: shows first names only (two "John"s are indistinguishable) → first name + last
  initial; add a 2×2 "missed calls" variant.

## 10. Proposals rejected by the quality gates

| Idea | Gate failed | Decision |
|---|---|---|
| Merge Favourites and Recents into one Home tab (Apple/Google pattern) | Breaks existing navigation; owner likes current app | Rejected; F6 gives the benefit without moving tabs |
| Open the app on Recents instead of Keypad | Changes established workflow | Rejected as default; offer "Open to: Keypad / Recents / Favourites / Last used" in Settings |
| Liquid-glass refraction (Kyant backdrop) on keys | Adds GPU cost to the most-used screen, no usability gain | Rejected for keys; may be spiked for the nav pill only |
| Animated gradient backgrounds on the incoming screen | Decorative motion | Rejected; static sampled colour + single entrance |
| "Live voice wave" in the ongoing-call pill (shipped) | Decorative and implies audio analysis the app does not do | **Recommend removal** → a still green dot + timer (see 01 §A.3) |
