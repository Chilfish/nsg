# Visuals: color, shape, spacing, typography and motion

> Reusable visual rules. Values come from `android/app/src/main/java/info/skyblond/nsp/ui/theme/`
> (`Color.kt`, `Shapes.kt`, `Type.kt`, `Motion.kt`) and `Components.kt`. Component usage is in
> [components.md](./components.md), page structure in [patterns.md](./patterns.md), and the reasoning
> in [research.md](./research.md).

## 0. Design language

**Answer first, then list.** Opening a screen shows the current state and next step; details sit one
level down. Design the first screen for a 5-second scan.

**Hierarchy comes from omission.** Each screen keeps one primary action and one group of primary
values. Other actions drop to tonal or text buttons; low-frequency actions go into a menu.

**Surfaces stay calm.** Group with spacing and tonal surfaces; no dividers inside lists or between
cards. Cards only carry independent objects, one surface level per screen, never a card inside a card.

**Colors have a budget.** One accent, one neutral ramp, three semantic roles (primary, tertiary for
warnings, error for problems). Color expresses state; tone expresses grouping. Elevation is conveyed
by surface tone (`surfaceContainerLow` → `surfaceContainerHighest`), not shadows.

**Type builds rhythm.** Use the M3 scale as-is; separate levels by size step, weight and
`onSurfaceVariant`, not by ad-hoc sizes.

**Motion explains change.** Enter with emphasized decelerate, leave with emphasized accelerate; loops
only for loading.

## 1. Color

### 1.1 Source

`NikonSmartGPSTheme(dynamicColor = true)` picks `dynamicLightColorScheme` / `dynamicDarkColorScheme`
on API 31+, otherwise `AppLightColorScheme` / `AppDarkColorScheme` from `theme/Color.kt`
(`expressiveLightColorScheme()` / `darkColorScheme()` with deep teal-blue overrides).

| Role | Light | Dark | Use |
| --- | --- | --- | --- |
| `primary` | `#0F5A66` | `#8BD2DF` | Primary button, selected state, connected |
| `onPrimary` | `#FFFFFF` | `#00363D` | Text on primary |
| `primaryContainer` | `#A6F3FF` | `#0F4F5A` | Connected hero, icon badges, status pill |
| `onPrimaryContainer` | `#001F24` | `#A6F3FF` | Text on primary container |
| `secondary` / `secondaryContainer` | `#2F636D` / `#C5F6FF` | `#A9CED6` / `#234F58` | Neutral tonal actions |
| `tertiary` / `tertiaryContainer` | `#3E5B7E` / `#D5E3FF` | `#A9C7EE` / `#284563` | Warning banner, connecting state |
| `error` / `errorContainer` | M3 default | M3 default | Errors, low battery, destructive actions |
| `surface` / `background` | `#F6FAFA` | `#101414` | Page background |
| `onSurface` | `#171D1E` | `#DFE3E4` | Titles and values |
| `onSurfaceVariant` | `#3F484A` | `#BFC8CA` | Secondary text, labels, section titles |
| `surfaceContainerLow` → `Highest` | `#EEF4F5` → `#DDE4E5` | `#181C1D`, `#1C2021`, `#262B2B`, `#313636` | Cards, hero in non-connected states, badges |
| `outlineVariant` | `#BFC8CA` | `#3F484A` | Input borders only |

### 1.2 Rules

```kotlin
// Correct: semantic tokens
Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
    Text("Camera clock", color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// Wrong: hard-coded colors
Surface(color = Color(0xFFEEF4F5)) { Text("Camera clock", color = Color(0xFF888888)) }
```

- `Color(0x…)` is allowed only in `theme/Color.kt`.
- Accent color goes to content and interactive elements only: primary buttons, selected states,
  connected state. Section titles and labels use `onSurfaceVariant` or container colors.
- Treat the alpha-composited container as a color: a pill may use `contentColor.copy(alpha = 0.12f)`
  (hero status pill when connected) to tint the card it sits on.
- Check both themes; a semantic stays the same token name in light and dark.

### 1.3 Semantic status colors

| State | Container | Content | Where |
| --- | --- | --- | --- |
| Connected | `primaryContainer` | `onPrimaryContainer` | Home hero, status pill, Settings camera badge |
| Idle / waiting / reconnecting / error | `surfaceContainerHigh` | `onSurface` | Home hero |
| Asleep (standby) | `surfaceContainerHighest` | `onSurface` | Home hero, standby pills |
| Error reason | — (`error` text) | `error` | Hero detail line, Settings status |
| Connecting / pairing / bonding | `tertiaryContainer` | `onTertiaryContainer` | Settings status pill |
| Warning banner (background permission) | `tertiaryContainer` | `onTertiaryContainer` | `BackgroundBanner` |
| Low battery (< 20%), destructive entry | `errorContainer` | `onErrorContainer` | Battery pill/tile, Remove pairing data |

- `errorContainer` is reserved for things that need attention now: battery below 20%, removing
  pairing data. Ordinary states use neutral containers or `primaryContainer`.
- The connected hero's status pill uses `contentColor.copy(alpha = 0.12f)` so it sits on
  `primaryContainer` without a new token.

## 2. Shape

Corners come from `AppShapes` (`Shapes`), with slightly tighter steps than the Material default so
dense data does not look bubbly:

| Token | Value | Use |
| --- | --- | --- |
| `extraSmall` | 6dp | Inputs, small chips |
| `small` | 10dp | Small controls |
| `medium` | 14dp | Icon badges inside cards, buttons with icon, feature rows |
| `large` | 20dp | Cards: info tiles, settings cards, activity card, banners |
| `extraLarge` | 26dp | The Home hero card only |
| Circle | full | `StatusPill`, circular icon badges (empty state, sheet header) |

Levels express hierarchy: hero 26 → card 20 → tile/badge 14 → small badge 12 (activity rows); all
Settings badges (hub 40dp, row/action 36dp, camera 44dp) use 14dp corners. Do not mix more than
four radii in one screen.

## 3. Spacing

Use the 4dp grid: 2, 4, 6, 8, 10, 12, 16, 20, 24dp.

| Position | Value |
| --- | --- |
| Screen horizontal padding | 20dp (inside `ScreenColumn`) |
| Top of content to first title | 8dp (`ScreenColumn` vertical padding) |
| Between page sections | 16dp (Home: `ScreenColumn(verticalArrangement = spacedBy(16.dp))`), 20dp (Settings) |
| Section title to card | 10dp / title row padding `start 4dp, top 16dp, bottom 2dp` (`SectionHeader`) |
| Between cards | 12dp (Home groups); 10dp (Settings cards); 20dp between Settings groups/pages |
| Card inner padding | 16dp; info tiles 20dp (label + value); hero 24dp |
| Icon to text in a row | 12dp |
| Elements in one row | 8dp; status pills 6dp apart |
| Title to body | 2–4dp |
| Button height | 52dp for full-width primary actions on Home; 48dp banner button; 44dp minimum in Settings cards; 56dp minimum on Settings rows (hub navigation, switches, status rows) |

- Max content width 640dp, centered; narrow screens first.
- Every screen is a single vertical scroll container (`ScreenColumn`); no horizontal scrolling, no
  horizontal overflow.
- No `HorizontalDivider` between list items or cards; grouping is spacing plus tonal surfaces.
- Long text is not ellipsized: camera names may wrap to two lines; only status pills and single-line
  values truncate.

## 4. Typography

`AppTypography = Typography()` — the M3 Expressive scale. No custom font family.

| Element | Style | Weight / color |
| --- | --- | --- |
| Page title (Home, Settings root and subpages, Pair) | `headlineLarge` | SemiBold |
| Hero camera name, empty-state title | `headlineMedium` | SemiBold |
| Info tile value | `titleLarge` | SemiBold |
| Row / switch / camera title | `titleMedium` | — |
| Error reason, discovery step | `titleSmall` | `error` / `onSurfaceVariant` |
| Body text, settings subtitle | `bodyMedium` | `onSurfaceVariant` for secondary |
| Settings hub row summary | `bodySmall` | `onSurfaceVariant`, single line, ellipsized |
| Serial, controller ID, Bluetooth address | `bodySmall` / `bodyMedium` | Monospace (`FontFamily.Monospace`) |
| Section title | `titleSmall` | `onSurfaceVariant` |
| Status pill, tile label, activity time | `labelMedium` / `labelSmall` | `onSurfaceVariant` for labels |
| Data field values | `bodyMedium` | Medium, monospace in Camera details |

- One card uses at most three of: title, body, secondary.
- Numbers carry units: `78%`, `±8 m`, `17:20`, `0x0A0B0C0D`; coordinates use six decimals with a
  hemisphere (`31.230416° N`).
- Times show `HH:mm` only; the day is implied by "today".

## 5. Motion

Curves and durations come from `theme/Motion.kt`; no raw numbers in screens.

```kotlin
object Motion {
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    const val DurationShort = 180   // exit, pill switching
    const val DurationMedium = 300  // enter, size change
}
```

| Change | API | Spec |
| --- | --- | --- |
| Screen switch | `AnimatedContent` in `NikonApp` | Enter `fadeIn` + slide ¼ width, medium decelerate; exit `fadeOut`, short accelerate |
| Settings page switch | `AnimatedContent` in `SettingsScreen` | Same as screen switch; root → subpage is forward, subpage → root is back |
| Back gesture | `PredictiveBackHandler` + `graphicsLayer` | `backProgress` 0→1: translate 25% width, scale 0.92, alpha 0.8; cancels on release |
| Pair stage, discovery stage | `AnimatedContent` | Same enter/exit as screens |
| Camera list growth | `animateContentSize` | Medium decelerate |
| Event log disclosure (Advanced subpage) | `AnimatedVisibility` | `expandVertically` + `fadeIn` (medium decelerate) / `shrinkVertically` + `fadeOut` (short accelerate) |
| Banner appear | `AnimatedVisibility` | `expandVertically` + `fadeIn` (medium) |
| Hero and status colors | `animateColorAsState` | `tween(DurationMedium)` |
| Loading | `AppLoadingIndicator` | M3 Expressive `LoadingIndicator`; inside pills at 14dp |

Looping animations only for loading. No decorative motion.

## 6. Anti-patterns

| Don't | Do |
| --- | --- |
| `HorizontalDivider` between rows or cards | Spacing, tonal surfaces, pills |
| Decorative corner watermarks on the hero | Let type and tone carry the hierarchy |
| Two accent-colored buttons in one card | One primary + one text/tonal |
| Literal hex or `Color.Gray` in a screen | `MaterialTheme.colorScheme.*` |
| Ad-hoc `RoundedCornerShape(18.dp)` | `AppShapes` token or one of 26/20/14/12 |
| Repeating a value in a subtitle | One place per fact |
