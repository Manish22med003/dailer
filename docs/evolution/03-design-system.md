# 03 — Design system recommendations (I)

Audit phase. No source code was changed. The existing system in `core/designsystem` is sound and
stays: Inter variable font, semantic `DialerColors`, `DialerTypography`, `DialerDimens`,
`DialerMotion`, `DialerLook`, semantic `Haptics`, and Haze glass used only over scrolling content.
This document proposes **token corrections and missing components**, not a new look.

Contrast figures below were computed with the WCAG 2.x relative-luminance formula against the
actual hex values in `core/designsystem/.../theme/Color.kt`.

---

## 1. Colour

### 1.1 Problems found

| # | Finding | Evidence | Impact |
|---|---|---|---|
| C1 | Default **Signal Green accent fails AA** as text: 3.30:1 on white, 3.05:1 on the `#F6F6F8` background. The comment says every accent was "tuned so text-on-accent and accent-on-surface pass WCAG AA". **Coral** (3.91:1) also fails; **Azure** (4.56) and **Rose** (4.60) pass by a hair on white and fail on the background | `Color.kt:41-50` | Accent is used as text for "Add to contacts", phone numbers and emails on the contact page, T9 highlights, banner actions and the period navigator in Statistics |
| C2 | **Black switch thumbs.** `onColorFor()` uses gamma-encoded channels with a 0.45 threshold, which returns near-black for `#16A34A`. `SettingsToggleRow` sets `checkedThumbColor = colors.onAccent`, so every "on" switch shows a black knob on green (visible in Play screenshot 06) | `Color.kt:52-55`, `Lists.kt` `SettingsToggleRow` | Looks broken; the single most visible polish defect |
| C3 | `textTertiary` is 2.72:1 on white (2.52 on background) but is used for the search placeholder and some trailing icons | `Color.kt:67`, `Scaffolding.kt` `SearchField` | Placeholder text fails AA; ⓘ icons fail the 3:1 non-text minimum |
| C4 | Hard-coded colours outside the token set: the ongoing-call pill gradients (`0xFF0E9F4F`, `0xFF22C55E`, `0xFF34D399`, hold amber), Calls Wrapped gradient, settings icon tiles | `MainActivity.kt` `OngoingCallPill`; stats; settings | Don't follow accent, dark theme or high contrast |
| C5 | Two greens in dark theme: accent `#34D399` (mint) and call `#22C55E`. Two greens in light theme: accent and call are identical, but the pill uses a third | `Color.kt` | Subtle inconsistency |
| C6 | Accent is used for **decoration** (filled header icons on Recents, edit pencil, back arrows) as well as meaning. Foundation principle 3 says "call actions and selection only" | Screenshots 02, 03, 05, 06 | Visual noise; the green stops signalling "this calls" |

### 1.2 Recommended tokens (light theme; dark keeps its current values unless noted)

| Token | Today | Proposed | Why |
|---|---|---|---|
| `accent` (Signal Green) | `#16A34A` | **`#15803D`** (5.02:1 on white, 4.65:1 on background) | Fixes C1 and C2 in one change: white text and thumbs now pass |
| `call` | `#16A34A` | unchanged | Large filled call button: 3:1 is enough for a 62 dp graphical object with a white glyph |
| `accent` Coral | `#E5484D` | `#C2410C`-family or `#D23B40` (4.73) | AA as text |
| `accent` Azure | `#0A6CFF` | `#0860E6` (5.49) | Margin on the grey background |
| `onAccent` | `onColorFor()` heuristic | **Explicit per palette** (white for all light accents after the change; dark text only for Graphite-dark and Amber-dark) | Deterministic; no gamma maths |
| `textTertiary` | `#9C9CA6` | **`#8A8A95`** (3.41:1) and **never for text**; placeholders move to `textSecondary` | Fixes C3 |
| new `accentText` | — | = `accent` in light, = `accent` in dark | Name the usage so future accents are checked as text |
| new `callLive`, `callHeld` | hard-coded | tokens, with dark and high-contrast variants | Fixes C4 for the pill |
| new `iconSecondary` | uses `textSecondary`/`textTertiary` ad hoc | `#6B6B76` light / `#9A9AA6` dark | One value for all non-accent icons |

Add a **unit test** that iterates every `AccentPalette` × theme × high-contrast and asserts
accent-on-surface ≥ 4.5:1 and onAccent-on-accent ≥ 4.5:1. It would have caught C1 and C2.

### 1.3 Usage rules (to write into `08-design-language.md` after approval)
1. Accent = call actions, selection state, links. Never for decorative toolbar icons.
2. Toolbar icons use `iconSecondary`, outlined style, 24 dp, in a 48 dp target.
3. Destructive = `danger`; it appears only inside a confirmation or undo, never as a top-level toolbar icon.
4. Missed-call red always comes with the missed glyph (already true).

---

## 2. Typography

| # | Finding | Evidence |
|---|---|---|
| T1 | The implementation is one step smaller than the written spec: spec Display 34 / Body 17 / Headline 17; code Display 28 / Body 15 / Headline 16 | `Type.kt:49-63` vs `docs/foundation/08-design-language.md` |
| T2 | Senior mode multiplies `sp` by 1.2 **on top of** the system font scale, so 200 % system scale + senior mode = 240 % and clipping in fixed-height rows | `Theme.kt` `scale = if (seniorMode) 1.2f` |
| T3 | Weight `650.coerceAtMost(700)` is a leftover expression | `Type.kt:51` |
| T4 | Keypad letters at 9 sp / 600 with 0.15 em tracking are small for older users; acceptable for the default, but senior mode should drop letters to keep digits large instead of shrinking both | `Type.kt:59` |

**Recommendation (do not jump to the spec numbers; they were written for an iOS-like density):**

| Style | Today | Proposed | Note |
|---|---|---|---|
| display (large titles) | 28/34 700 | **30/36 700** | Slightly more presence; titles currently feel close to `title` |
| title | 20/26 650 | 20/26 **600** | Clean weight |
| headline (row names) | 16/21 600, rows override to 500 | **17/22 500** | Names are the hero in lists (principle 1) |
| body | 15/20 | **16/22** | Android's default reading size; better at arm's length |
| callout | 14/19 | 14/20 | — |
| footnote | 12/16 | **13/18** | Subtitles currently look faint and small together with `textSecondary` |
| caption | 11/14 500 | 12/16 500 | Nav labels and SIM chips |
| keypadDigit | 28/32 300 | 32/36 **300** | Keys are 66 dp; digits look small inside them (screenshot 01) |
| dialedNumber | 30/36 400 auto-size | unchanged | Good |

Senior mode should **change layout, not multiply type**: larger keys, two-line rows, letters off,
and `scale = 1f` with sizes clamped by `LocalDensity.fontScale` (`min(fontScale, 2f)`).

Validate with Roborazzi at font scales 1.0, 1.3, 2.0 on every primary screen before merging.

---

## 3. Shape, spacing, elevation

Radii found in code: 8, 10, 12, 14, 16, 20, 24, 26, 28, 32 dp. Gutters: 16 (code) vs 20 (spec).

| Token | Value | Use |
|---|---|---|
| `radius.xs` | 8 | Settings icon tiles, chips' inner pills |
| `radius.sm` | 12 | Search field, segmented control |
| `radius.md` | 16 | Banners, suggestion rows |
| `radius.lg` | 20 | Grouped sections, cards (current) |
| `radius.xl` | 28 | Sheets, nav pill, T9 card |
| `radius.full` | circle | Keys, avatars, call buttons |
| `space` | 4, 8, 12, 16, 20, 24, 32, 48 | 4-pt scale; keep gutter **16** (more content on small phones) and update the spec to match |
| `elevation` | glass (blur) · flat surface · none | No drop shadows except the call buttons and the pill; remove the animated shadow on the pill (see 01 §J.1) |

Add `DialerShapes` and `DialerSpacing` objects to `DialerTheme` so screens stop hard-coding values.

---

## 4. Iconography

- Today: Material icons, mixed filled and outlined (`DialerIcons.kt`); Recents header shows three
  filled accent icons; ⓘ is outlined; edit is a filled pencil.
- Recommendation: **Material Symbols Rounded, weight 400, outlined** for every non-selected icon;
  **filled** only for the selected nav tab and the call/end buttons. One size grid: 20 (inline),
  24 (toolbar), 28 (in-call controls).
- Keep the custom glyphs that carry meaning (call direction arrows, missed arrow, SIM badges).

---

## 5. Motion and haptics

`DialerMotion` (springs, reduced-motion fallbacks) is good. Add:

| Token | Spec | Use |
|---|---|---|
| `motion.emphasised` | spring damping 0.75, stiffness MediumLow | Incoming-call entrance, call-connected transition |
| `motion.exit` | tween 160 ms FastOutLinearIn | Sheets and banners leaving |
| `motion.listItem` | `animateItem()` placement spring | Recents/favourites insert/remove (none today) |
| rule | No `infiniteRepeatable` outside the in-call screen and ringing state | Battery and calm (see 01 §J.1) |

Haptics (`Haptics.kt`) map well to platform constants. Add `callConnected()` (a short double tick
via `VibrationEffect.Composition` PRIMITIVE_CLICK ×2 on API 30+ when `areAllPrimitivesSupported`)
and `callEnded()` (single PRIMITIVE_THUD or `REJECT`). Drop `FLAG_IGNORE_VIEW_SETTING` (ignored on
API 33+); "Crisp" should choose stronger constants instead.

---

## 6. Components to add (each replaces ad-hoc code found in several screens)

| Component | Replaces / fixes | Behaviour |
|---|---|---|
| `ToggleRow` (fix of `SettingsToggleRow`) | Role announced as Button; title truncation | `Modifier.toggleable(role = Role.Switch)` on the row; switch decorative; title `maxLines = 2` |
| `DialerRow` title overflow | Truncated settings titles | `maxLines` parameter; default 1 for people lists, 2 for settings |
| `UndoHost` (snackbar) | Confirmation dialogs and Toasts | Optimistic delete/block/remove with 5 s undo; announces to TalkBack |
| `SwipeActionsRow` | No swipe actions | Recents: swipe right = call, left = message/delete (user-configurable); haptic at threshold (`thresholdCrossed()` already exists) |
| `SkeletonRow` | Blank screens while loading | Shown only if data takes > 150 ms |
| `ConfirmationMark` | Silent success | Brief check animation for "Saved", "Blocked", "Reminder set" |
| `ActionBar` (contact/call details) | Different action rows on contact vs details | Same 4 capsules everywhere: Call · Message · Video (if supported) · More |
| `AdaptiveHomeScaffold` | Phone-only layout | `NavigationSuiteScaffold`: pill on phones, rail in landscape/tablets, list-detail ≥ 840 dp |
| `IconButton48` | 20 dp clear-search icon, 6 dp-padded banner actions | Enforces a 48 dp hit area with a smaller glyph |

---

## 7. Dark, light and dynamic colour

- Keep OLED black and separately tuned dark tokens.
- Dynamic colour today replaces only the accent (surfaces stay neutral). Keep that: it preserves
  the app's identity. Run the contrast test from §1.2 against dynamic accents too, and fall back to
  the nearest palette accent when a wallpaper colour fails AA.
- High contrast: today it removes glass and darkens secondary text. Also thicken separators to
  1 dp and add a 1 dp outline to keypad keys and segmented controls.
