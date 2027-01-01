# Components

> How to use the shared Compose components in
> `android/app/src/main/java/info/skyblond/nsp/ui/`. Prefer these over new layouts; no synonym
> components. Screen assembly is in [patterns.md](./patterns.md), values in [visual.md](./visual.md).

## 1. Shared components

All are in package `info.skyblond.nsp.ui`.

### `ScreenColumn`

```kotlin
@Composable
fun ScreenColumn(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(12.dp),
    content: @Composable ColumnScope.() -> Unit
)
```

- The single scroll container for every full screen: `fillMaxSize`, IME-aware (`imePadding`), content
  centered, `widthIn(max = 640.dp)`, horizontal padding 16dp, vertical padding 4dp, `verticalScroll`.
- Pass the `PaddingValues` from `Scaffold` as `contentPadding` so status and navigation bar insets
  are respected. Never hard-code a top inset.
- Override `verticalArrangement` per screen: 16dp on Home, 20dp on Settings (root and every
  subpage), 16dp on Pair.

### `SectionCard`

`Surface` with `fillMaxWidth`, default shape `shapes.large` (20dp), default color
`surfaceContainerLow`, default padding 16dp, content in a `Column`. Use for groups of rows. Do not
nest a `SectionCard` in another; use a tonal `Surface` tile or a plain `Row` inside.

### `SectionHeader`

`labelLarge`, `primary`, padding `start 4dp, top 16dp, bottom 2dp`. Used with `SectionCard` groups.
Screens that group by `SettingsSection` use their own `titleSmall` + `onSurfaceVariant` title instead;
do not use both in one screen.

### `CenteredState` / `CenteredMessage`

`CenteredState` is a centered `Column` with `topPadding = 40.dp`, `spacedBy(12.dp)`. `CenteredMessage`
is a `titleMedium` title plus optional `bodyMedium` on `onSurfaceVariant`, centered. Use together for
empty, searching and result states; put the action button or `StatusPill` inside `CenteredState`
after the message.

### `StatusPill`

```kotlin
@Composable
fun StatusPill(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    containerColor: Color = colorScheme.secondaryContainer,
    contentColor: Color = colorScheme.onSecondaryContainer
)
```

- Full-round `Surface`, 12dp / 6dp padding, `labelMedium`, optional 16dp icon.
- Colors are always passed by the caller, following [visual.md §1.3](./visual.md#13-semantic-status-colors).
- The Home hero uses its own pill (`HeroStatusPill`) because it hosts an inline loading dot at 14dp.

### `GlyphBadge` / `IconBadge`

`GlyphBadge` is a `Surface` of `size` (default 44dp) with a shape (default `CircleShape`), container
and content color, centered content. `IconBadge` wraps an `ImageVector` at `size * 0.5f` inside a
`GlyphBadge` (default 48dp). Use as the leading visual of rows, cards and empty states. Sizes in use:
88dp (empty state), 48dp (sheet header), 44dp (camera rows), 40dp (Settings hub navigation rows),
36dp (settings rows and in-card action rows), 32dp (activity rows).

### Settings components (`SettingsComponents.kt` / `SettingsPages.kt`)

| Component | Role |
| --- | --- |
| `SettingsPage` | Enum of the Settings stack: `Root`, `Cameras`, `Connection`, `Location`, `Map`, `BackgroundPermissions`, `Advanced`; each carries its page title resource |
| `SettingsScreen` | Hosts the Settings stack; switches pages with `AnimatedContent` in `NikonApp`'s page state, owns the forget and remove-pairing dialogs |
| `SettingsHeader` | Shared header skeleton: `FilledTonalIconButton(ArrowBack)` + page title `headlineLarge` SemiBold |
| `SettingsCard` / `SettingsSection` | 20dp `surfaceContainerLow` card and `titleSmall` `onSurfaceVariant` section title + card |
| `SettingsNavRow` | Hub navigation row: min 56dp, 40dp `secondaryContainer` badge (14dp corners, 20dp icon), `titleMedium` title, one-line `bodySmall` live summary, 18dp chevron; merged clickable semantics |
| `InCardActionRow` | Flat action row inside a card: 36dp badge (14dp corners, `errorContainer` when destructive), title, optional subtitle, chevron |
| `SettingSwitchRow` / `SettingStatusRow` | 56dp setting rows with 36dp badge; switch row ends in `Switch`, status row ends in chevron and shows an animated status word |
| `LocationRefreshSetting` / `LocationAccuracySetting` / `MapSourceSetting` | Segmented-button pickers with a title row and description line |
| `CamerasPage` / `ConnectionPage` / `LocationPage` / `MapPage` / `BackgroundPermissionsPage` / `AdvancedPage` | Focused subpage contents (see [patterns.md §5](./patterns.md#5-settings-hub-and-subpages)) |
| `SavedCameraCard` / `RemovePairingDataDialog` | Camera management card and destructive pairing-data dialog |

Previews and screenshot tests pass `page` directly to `SettingsScreen` to render each subpage;
`NikonApp` owns the `settingsPage` state and back handling.

### `AppLoadingIndicator`

Wraps M3 Expressive `LoadingIndicator` with `size` (default 40dp) and `color` (default `primary`). Use
for in-progress states; do not draw custom spinners.

### Map components (`LocationMap.kt` / `MapLibreMapCanvas.kt`)

| Component | Role |
| --- | --- |
| `LocationMap` | Shared map surface for the Home preview and the Map page: converts the WGS-84 fix for display (GCJ-02 only when the selected source uses it), holds a neutral `MapSurfaceSkeleton` behind `MapRevealPolicy` until style + initial camera are ready (or loading failed), then fades in marker, problem-only connectivity chip, no-location overlay and attribution; delegates to MapLibre in the app or a deterministic placeholder in previews/tests |
| `MapPreviewCard` | 200dp Home preview card with the top-end expand button (`ExpandGlyph`) |
| `MapScreen` | Full-screen interactive map page with header skeleton and bottom-end recenter button |
| `MapLibreMapCanvas` | `AndroidView` hosting MapLibre `MapView` with lifecycle observer, style loader (vector style URL or raster `TileSet`), `SymbolLayer` marker and camera follow policy; reports reveal readiness once the style is ready and the first camera position (snapshot/loading fix or fallback) is applied; `MapView.onDestroy()` runs on dispose |
| `MapConnectivityBadge` | Top-start pill, only for problem states: offline (`OfflineGlyph`, `tertiaryContainer`), map data unavailable (`Warning`, `errorContainer`); silent for checking/loading/available |
| `NoLocationOverlay` | Centred `LocationOn` + "No location available" surface when there is no valid fix |

Previews and instrumented UI tests provide `LocalMapRendering = MapRendering.Placeholder` (auto in
inspection mode) so no MapLibre classes or network are touched; `LocalMapConnectivityOverride`
pins the connectivity state and `LocalMapRevealOverride` pins the placeholder reveal state for
deterministic tests.

### `HomeSkeleton` / `MapSurfaceSkeleton` (`Skeleton.kt`)

`HomeSkeleton(showMapPreview)` is the static cold-start placeholder in the final Home structure:
20dp hero card block with skeleton bars, 200dp map preview block when the preview is enabled, and
a 2-column info tile grid. `MapSurfaceSkeleton` is the neutral `surfaceContainerHighest` surface
that holds the map area until `MapRevealPolicy` allows the reveal. Both use theme container colors,
20dp corners and no animation, so previews and screenshot tests are deterministic.

## 2. Glyphs

`Glyphs.kt` draws outline Canvas glyphs for concepts `material-icons-core` does not ship. They tint
from `LocalContentColor` (or `tint`) and default to `Modifier.size(20.dp)`; pass a size when a
different one is needed.

| Glyph | Concept | Where used |
| --- | --- | --- |
| `CameraGlyph` | A camera | Empty-state feature rows, Settings Cameras hub row and camera badge, Pair rows, details sheet header |
| `ClockGlyph` | Camera clock | Feature rows, Home clock tile, Settings sync-clock row, activity rows |
| `BatteryGlyph(level, …)` | Battery with fill by percent | Home battery tile |
| `BluetoothGlyph` | Bluetooth | Defined for pairing contexts; not used on any current screen |
| `ExpandGlyph` | Corner-bracket expand icon | Home map preview expand button |
| `OfflineGlyph` | Wireless signal with a slash | Offline map connectivity chip |

Use `material-icons-core` for everything else (`Settings`, `LocationOn`, `Refresh`, `PlayArrow`,
`Add`, `Delete`, `CheckCircle`, `Notifications`, `Build`, `Warning`, `Info`, `MoreVert`,
`ArrowBack`, `Close`, `KeyboardArrowRight`, `AutoMirrored.Filled.Send`, `AutoMirrored.Filled.List`).
Do not add the extended icon pack.

## 3. Icon budget

Icons appear in three places only: primary action buttons, navigation entries, and status or category
markers.

| Context | Size |
| --- | --- |
| Button icon | 20dp (empty-state button 20dp, other full-width buttons 18–20dp) |
| Row leading icon (settings rows, feature rows) | 18dp |
| Settings hub row icon inside 40dp badge | 20dp |
| Glyph inside 44dp badge | 22dp |
| Activity row glyph inside 32dp badge | 16dp |
| Hero pill icon | 16dp |
| Trailing chevron in settings rows | 18dp |

- Decorative icons are removed: no corner watermark on the hero, no icons next to dividers.
- The same icon is not repeated in one row: if the title row already has the glyph, the button does not
  repeat it.
- Button icon to text gap 8dp.
- Every icon-only button carries a `contentDescription` from strings; decorative icons use `null`.

## 4. Overlays

| Overlay | Component | Use |
| --- | --- | --- |
| Camera details | `ModalBottomSheet` + `rememberBottomSheetState(SheetValue.Hidden, setOf(Hidden, Expanded))` | Facts, Send now, and reset pairing |
| Camera actions | `DropdownMenu` on `MoreVert` | Camera details, Recover controller ID from SnapBridge, Forget |
| Confirm destructive | `AlertDialog` | Remove pairing data (checkbox list), Reset pairing, Forget camera |

- The sheet has two states only (hidden / expanded): it is a details panel, not a drag-resizable drawer.
- Destructive confirm buttons use `error` text and stay disabled until a valid choice is made.

## 5. Anti-patterns

| Don't | Do |
| --- | --- |
| New `Card` wrapper | `SectionCard` or tonal `Surface` |
| `HorizontalDivider` between list items | Spacing and tonal surfaces |
| `CircularProgressIndicator` | `AppLoadingIndicator` or the hero pill dot |
| Extended `material-icons-extended` | `material-icons-core` + `Glyphs.kt` |
| Same glyph in the row title and the row button | Glyph once, button text only |
| Hard-coded top padding for status bar | `Scaffold` `PaddingValues` into `ScreenColumn` |
