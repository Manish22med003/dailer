# 08 — Design Language (v1 specification)

Goal: calm, premium and timeless, with **its own identity**. It is inspired by the discipline of
Apple's Phone app and the practicality of ODialer, without copying either (no SF fonts, no iOS
glyphs, no OnePlus assets).

## Principles
1. **Content first, chrome last.** Names and numbers are the hero; controls recede.
2. **Glass is a material, not a decoration.** Used only where content scrolls beneath it
   (top bar, bottom navigation pill, sheets, in-call control tray, keypad backdrop). Never glass on glass.
3. **One accent, used sparingly.** Call actions and selection only. Missed calls use a dedicated
   semantic red with a glyph, so meaning never depends on colour alone.
4. **Motion explains.** Springs (no linear easing), 150–350 ms, interruptible. Reduced-motion
   variants are crossfades.
5. **Touch feels physical.** Press-down scale to 0.94 with a spring back, a haptic tick on key-down,
   and a stronger confirm on call-connect.

## Tokens (initial)
- **Type:** Inter (SIL OFL 1.1) bundled, with tabular figures for numbers and durations. Scale:
  Display 34/41 · Title 22/28 · Headline 17/22 semibold · Body 17/22 · Callout 15/20 ·
  Footnote 13/18 · Caption 12/16. Keypad digits 36 light; letters 10 medium with 1.5 sp tracking.
- **Spacing:** 4 pt grid; screen gutters 20; list row 64 (with avatar 44).
- **Shape:** keypad keys are circles (78 dp; 72 in compact height) or soft squircles
  (user option); cards 20; sheets 28 top corners.
- **Colour (light):** background `#F7F7F8`, surface `#FFFFFF`, glass tint `#FFFFFF @ 62 %` +
  blur 24 dp + 1 dp inner highlight `#FFFFFF @ 50 %`, primary text `#0B0B0F`, secondary
  `#6B6B76`, separator `#0B0B0F @ 8 %`.
- **Colour (dark):** background `#000000` (OLED), surface `#111114`, glass tint
  `#1C1C22 @ 58 %` + blur 28 dp + highlight `#FFFFFF @ 8 %`, primary text `#F5F5F7`, secondary
  `#9A9AA6`.
- **Accent default:** "Signal Green" `#1DB954`-family, tuned per theme for AA contrast;
  alternatives: Azure, Indigo, Coral, Amber, Graphite, Rose, Teal. Call = accent; end call = semantic red
  `#FF3B30`-family (tuned).
- **Avatars:** photo with subtle 0.5 dp inner stroke; initials on a soft two-stop gradient derived
  deterministically from the contact's lookup key (12 curated pairs; no random colours).

## Screens (structure)
- **Navigation:** floating glass pill at bottom with four destinations: Favourites · Recents ·
  Contacts · Keypad. Search lives in a pull-down field at the top of Recents and Contacts.
- **Keypad:** number display (auto-shrinking, formatted), T9 suggestions slide up as a glass
  card above the keys (top 3, "more" expands), 4×3 keys, bottom row: [SIM chip] [Call] [⌫].
- **Recents:** large title, "Call back" strip for prioritised missed calls, segmented filter
  (All · Missed · SIM 1 · SIM 2), rows with avatar · name (red if missed) · type glyph + SIM
  badge + count · time · ⓘ.
- **Contact profile:** hero (photo bleeding under the glass top bar with parallax), name,
  subtitle (organisation), action row (Call · Message · Video · Mail) as glass capsules, then
  grouped sections.
- **In-call:** full-bleed blurred contact photo or gradient; name, number/label, status/timer
  (tabular); glass control tray with 2×3 controls (Mute · Keypad · Audio · Add · Hold · More),
  a large red End button, and a SIM chip at the top. Incoming: slide-to-answer on the lock screen, buttons
  when unlocked, quick actions (Message, Remind me).

Screen-level specifications and Roborazzi baselines are produced in M0–M3 and become the source
of truth for visual regression.
