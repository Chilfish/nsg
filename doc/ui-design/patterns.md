# Page patterns

> Skeleton and building blocks for screens. Values in [visual.md](./visual.md), components in
> [components.md](./components.md), redundancy rules in [information-density.md](./information-density.md).

## 1. Each screen answers one question

Decide the screen's question first; pick content by that question, not by the data model.

| Screen | Question it answers | Primary action |
| --- | --- | --- |
| Home | How is my camera right now? | Connect / Disconnect / Wake camera / Sync clock & location |
| Map | Where am I on the map right now? | Recenter map |
| Pair | How do I get a camera paired? | Choose a camera / Search again / Done |
| Settings | Which behavior do I change? | Category hub → Cameras, Connection & sync, Location, Map, Background & permissions, Advanced, About |
| Camera details (sheet) | What are all the facts about this camera? | Reset pairing |
| About | Which version is this, where is the source, and is there a newer release? | Check / Download / Install update |

Every block on a screen must map to a row in this table. A block that does not belongs in Camera
details, or is deleted.

## 2. Screen skeleton

```
Scaffold(contentPadding = padding) {          // insets from the system
  ScreenColumn(contentPadding = padding, verticalArrangement = spacedBy(16.dp)) {
    Header                                    // FilledTonalIconButton + headlineLarge SemiBold
    <Screen content>
  }
}
```

- No `TopAppBar`. The header is a plain `Row`: a `FilledTonalIconButton` for back/close/settings and
  the page title at `headlineLarge` SemiBold, 12dp apart.
- Home: title "Your camera" (`home_title`) on the left, `FilledTonalIconButton(Settings)` on the
  right. Settings root: back button + "Settings". Settings subpages: back button + the subpage
  title (same `SettingsHeader` skeleton, back pops to the root). Pair: close button + "Pair a
  camera". Map: back button + "Location map".
- The camera name on Home is `headlineMedium` inside the hero, right under the status pill; it
  replaces a section title — no extra label above the card says what it is.
- The page-level scroll and width cap are inside `ScreenColumn`; screens do not add their own
  `verticalScroll`.

## 3. Page types

| Type | Screens | Structure |
| --- | --- | --- |
| Status hub | Home | One hero card + map preview + info tiles + activity + banner |
| Settings hub + subpages | Settings | Grouped category cards of navigation rows (hub); one focused section card per subpage |
| Map | Map | Header + full-screen interactive map with recenter action |
| Wizard | Pair | Header + stage content with `AnimatedContent` |
| Details sheet | Camera details | Header row + grouped cards + destructive action |

## 4. Home: the hero-first layout

The Home screen must feel spacious without being empty: state, location state and device state are
readable on one screen through cards and tone, not through explanatory text.

| Block | Content | Weight |
| --- | --- | --- |
| Hero card | Status pill, "Camera details" text button, camera name, one detail line, primary action | Heaviest: 26dp, 24dp padding, `primaryContainer` when connected |
| Map preview | `MapPreviewCard`: 200dp live map, custom marker, problem-only connectivity chip, no-location overlay, attribution, expand button | Second: 20dp corners, `surfaceContainerLow`; hidden when **Show map preview** is off |
| Info tiles | 2-column grid of `InfoTile`: label + 18dp glyph, value `titleLarge` | Second: 20dp, `surfaceContainerLow` |
| Recent activity | `ActivitySection`: last 5 `ActivityEvent` rows | Lightest: `surfaceContainerLow`, 32dp badges |
| Banner | `BackgroundBanner` when battery optimization is not exempt | Warning tone, only when needed |

Hero states:

- **No camera** (`EmptyCameraState`): 88dp `IconBadge(LocationOn)`, `headlineMedium` title, one body
  line, full-width 52dp "Pair a camera" button, and a 20dp `surfaceContainerLow` card with three
  `FeatureRow`s (camera auto-connect, location sharing, clock sync) explaining what pairing buys.
- **Connected**: `primaryContainer`; pill shows a dot + "Connected"; detail line is location state
  (Sharing your location / Finding your location… / Paused until a camera connects / Location is off),
  any status hint, and the latest transfer state ("Sending to camera…", "Sent to camera", or
  "GPS was not sent: …"); actions are a
  52dp "Sync clock & location" button and a full-width `TextButton` "Disconnect". Last-sent time is a
  detailed fact and lives in Camera details only.
- **In progress** (waiting, reconnecting, scanning, connecting, discovering, pairing, bonding):
  `surfaceContainerHigh`; pill shows `AppLoadingIndicator(14dp)` + status; actions are a
  `FilledTonalButton` "Disconnect".
- **Asleep** (standby): `surfaceContainerHighest`; pill "Camera asleep"; hint "Half-press the shutter
  to wake it, or tap Wake camera."; action is a 52dp "Wake camera" button with `PlayArrow`.
- **Idle with a saved camera**: `surfaceContainerHigh`; pill "Not connected"; action "Connect".
- **Error**: `surfaceContainerHigh`; pill uses `errorContainer` and shows the title
  `home_error_title`; detail line is the reason (`titleSmall`, `error`) followed by the hint
  (`bodyMedium`, `onSurfaceVariant`).

Info tiles (`InfoTiles`, `chunked(2)`, each row `height(IntrinsicSize.Min)`, single tile fills the row):

| State | Tiles |
| --- | --- |
| Connected | Battery (`BatteryGlyph`, `%d%%`, `error` below 20%), Camera clock (Synced / Off), Location updates (cadence) |
| Not connected | Auto-connect (On / Off), Set camera clock (On / Off), Location updates (cadence) |

Serial number and pairing fields are **not** on Home; they live in Camera details. Actions that
change settings are not on Home either; Home only shows current state and the connection action.

Cold-start skeleton:

- Until the view model has copied the first service snapshot into UI state, Home keeps the real
  header and background banner and renders `HomeSkeleton` in the final content structure: hero card
  block, 200dp map preview block (when **Show map preview** is on) and info tile blocks. Blocks use
  theme container colors and 20dp corners with static bars, so previews and screenshot tests stay
  deterministic. The skeleton does not compose the map or `EmptyCameraState`.
- `MainViewModel` copies the service's connection state, saved/discovered cameras, active/default
  camera, GPS state, GPS enabled, camera info and activity events synchronously and only then marks
  `initialLoadComplete = true`; ongoing collectors start afterwards. `HomeLoadingPolicy` maps that
  flag to `HomeContentPhase.Skeleton` / `Content`. The flag is never cleared, so unbinding and
  rebinding the service on stop/start returns straight to content.
- Skeleton to content is a plain fade (`Crossfade`, medium decelerate) with no scale or slide that
  could move the map.

Map preview (`MapPreviewCard`):

- 200dp rounded card (`LocationMap`), non-interactive, follows every new fix (initial camera span
  ~800m on the fix). The empty-camera state also shows it under the pair prompt, so a fresh install
  has a live map with the explicit **No location available** overlay until a fix arrives.
- The map surface stays behind a neutral `MapSurfaceSkeleton` until MapLibre reports the style is
  ready and the first camera position is applied (`MapRevealPolicy`), then fades in. The first
  camera position uses the fix from the initial snapshot, or one that arrives while the style is
  still loading; it never shows the fallback centre and then snaps to the cached fix. With no fix
  at all the fallback centre is the initial position and the **No location available** overlay
  appears. A load failure reveals the surface so the problem chip can show instead of an endless
  skeleton.
- Custom centred 20dp marker drawn as a `SymbolLayer` icon (no second system marker). The expand
  button (`ExpandGlyph`, top end, 48dp `FilledTonalIconButton`) opens the Map page.
- Top start connectivity chip is shown **only** for `Offline` and `Unavailable`, mirroring iOS
  `MapConnectivityStatus`. Offline uses `OfflineGlyph` on `tertiaryContainer`; map data unavailable
  uses `Warning` on `errorContainer`, so the two are distinguishable by icon, container color and
  text. `Checking`, `Loading` and `Available` render no chip; `MapConnectivityStatus.resolve`
  semantics are unchanged.
- Attribution sits bottom start in `labelSmall` on a translucent surface.
- When a GCJ-02 source (AMap) is selected, only the marker and camera use the converted coordinate;
  numeric UI and GEO payloads stay WGS-84.

Map page (`MapScreen`):

- Header skeleton (back button + "Location map"); the map fills the rest of the screen with the
  same held-until-ready reveal as the preview.
- Interactive pan/zoom, no recentering when new fixes arrive. The bottom-end recenter
  `FilledTonalIconButton` (shown only with a fix) is the only way to move the camera back to the
  current fix.
- Same marker, problem-only connectivity chip, no-location overlay and attribution as the preview.

## 5. Settings hub and subpages

Settings is a two-level stack: a scannable hub of navigation rows and six focused subpages.

### 5.1 Settings root hub

`SettingsPage.Root` renders four `SettingsSection` groups of `SettingsNavRow`s (20dp section
spacing, 10dp title-to-card spacing):

| Group | Rows (title — live one-line summary) |
| --- | --- |
| Camera (`settings_group_camera`) | **Cameras** — connected camera, saved count or empty text; **Connection & sync** — auto-connect and clock-sync On/Off |
| Location (`settings_section_location`) | **Location** — GPS on/off, cadence label and accuracy (or "GPS off"); **Map** — map preview on/off and selected source label |
| App (`settings_group_app`) | **Background & permissions** — `Background allowed/not allowed · Permissions allowed` (or the first permission gap: location not allowed, approximate location, notifications not allowed); **Advanced** — "Default identity" or "Custom identity · <name/ID>" |
| About (`settings_section_about`) | **About this app** — `Version <version> · Source on GitHub`; opens the existing About screen |

`SettingsNavRow`: full-width clickable row, min height **56dp**, padding 16/12, one merged
accessibility node; 40dp `GlyphBadge` (14dp corners, `secondaryContainer`), 20dp icon; title
`titleMedium`; summary `bodySmall` `onSurfaceVariant` (one line, ellipsized); trailing 18dp chevron.
The hub has no toggles, text fields or inline status cards: every row navigates, and its summary
reflects live state.

### 5.2 Settings subpages

Every subpage uses the shared header skeleton (back button + page title) and `ScreenColumn`
(20dp spacing), with a single 20dp `surfaceContainerLow` card holding only that category's
controls. Back (header or system/predictive) returns to the root before leaving for Home.

| Page | Page title | Content |
| --- | --- | --- |
| Cameras | `cameras_title` | `SavedCameraCard` list (or `cameras_empty`) inside the card, then `InCardActionRow`s: Add camera; Connect with saved controller ID (only with a fixed ID); Remove pairing data (destructive, only when pairing data exists). Dialogs are unchanged |
| Connection & sync | `settings_section_camera` | `SettingSwitchRow` Auto connect, Set camera clock |
| Location | `settings_section_location` | `SettingSwitchRow` Use GPS (with `settings_gps_body`: runs while open or a camera is connected, pauses in the background without one), `LocationRefreshSetting`, `LocationAccuracySetting` |
| Map | `settings_section_map` | `SettingSwitchRow` Show map preview (`Place`), `MapSourceSetting` segmented picker (OpenFreeMap / AMap / Google) with the selected source's description |
| Background & permissions | `settings_page_background_permissions` | `SettingStatusRow` Let the app run in the background (`CheckCircle`), Location access (`LocationOn`), Notifications (`Notifications`); status rows open the system settings or background exemption flow |
| Advanced | `settings_page_advanced` | `settings_advanced_body` note; `SettingsSection` "Controller identity" with two `OutlinedTextField`s (controller name, controller ID); Event log card with a 56dp disclosure row (`AutoMirrored.Filled.List`, 36dp badge, chevron) expanding the last 30 events inline |

The Cameras card's first state is the empty text `cameras_empty` when nothing is saved.

`SavedCameraCard` (inside the Cameras card, padding 16/12):

1. Row: 44dp `GlyphBadge` (`primaryContainer` if connected, else `surfaceContainerHighest`) with
   `CameraGlyph`; name `titleMedium` SemiBold; serial / controller ID `bodySmall`; `MoreVert` menu.
2. Status pills row (6dp apart, top 10dp) when there is state to show: connected (primary container),
   connecting (tertiary container + status text), Default, battery (error container below 20%).
3. Action row (8dp apart, top 12dp): tonal primary ("Connect now" / "Disconnect") with weight 1 +
   `TextButton` "Stop auto" (or "Cancel" outlined while connecting).

`InCardActionRow`: flat row, padding 16/14, 36dp badge (14dp corners; `errorContainer` when
destructive), title `titleMedium`, trailing 18dp `KeyboardArrowRight`.

Setting rows: title `titleMedium`; a body line only when the title alone cannot say it (empty
strings are not rendered). `SettingStatusRow` places an animated status word (`animateColorAsState`)
after the title and a chevron at the end.

## 6. Pair screen

- Header: `FilledTonalIconButton(Close)` + "Pair a camera".
- Stages are `PairStage { Search, Progress, Success, Error }`, switched with `AnimatedContent`.
- Search: short title (`titleMedium`) plus one line of guidance (`bodyMedium`, `onSurfaceVariant`)
  above a `SectionCard` (padding `vertical 4dp`, `animateContentSize`) that lists found cameras as
  `CameraRow`s in a `Column(spacedBy(2.dp))`. Each `CameraRow` is a 40dp, 14dp-corner
  `GlyphBadge(primaryContainer)` with `CameraGlyph`, name `titleMedium`, address `bodySmall`, and a
  `StatusPill` when the camera was already set up. No dividers between rows.
- Searching: `CenteredState` with `AppLoadingIndicator(48.dp)` and `CenteredMessage`.
- Not found: `CenteredState` with `CenteredMessage` and a `FilledTonalButton` "Search again".
- Progress: `CenteredState(topPadding = 48.dp)` with `AppLoadingIndicator(56.dp)`, step title
  (`CenteredMessage`) and, for bonding, a hint line.
- Success: 64dp `IconBadge(CheckCircle, primary)` + `CenteredMessage` + full-width "Done" `Button`.
- Error: 64dp `IconBadge(Warning, errorContainer)` + `CenteredMessage` with the generic title, the
  technical reason as `bodySmall` `onSurfaceVariant` centered, and a retry `Button`.

## 7. Camera details sheet

`ModalBottomSheet`; header `Row` with 48dp `GlyphBadge(primaryContainer)` + camera name
`titleLarge` SemiBold + a `StatusPill` (Connected, or Default). Body: three `DetailsCard` groups,
each a `labelLarge` `onSurfaceVariant` title plus a 20dp `surfaceContainerLow` surface of
`DetailRow`s (min height 44dp, padding vertical 8, label `bodyMedium` `onSurfaceVariant` weight 0.9,
value `bodyMedium` end-aligned weight 1.1, monospace for identifiers):

| Group | Rows |
| --- | --- |
| Device | Model, Serial, Battery |
| Pairing | Controller ID (`0x%08X`), Controller name, Bluetooth address (all monospace) |
| Location (always) | Latitude (`%.6f° N/S`), Longitude (`%.6f° E/W`, monospace), Accuracy (`±%1$.0f m` or Unavailable), Altitude (`%1$.0f m` or Unavailable), Last sent, Sent this session |

Location facts are phone-side and appear in every connection state. The Location card ends with a
full-width 48dp `FilledTonalButton` "Send now" wired to the service's manual send path. It is enabled
only while connected, GPS on, and a usable fix is ready, and shows the reason when disabled (not
connected, GPS off, waiting or rejected fix, paused until a camera connects, sending, or paused
after a failed transfer). Last-sent time appears here only, not on Home.

Bottom: a 20dp surface at `errorContainer.copy(alpha = 0.55f)` holding a `TextButton` with `Delete`
icon and "Remove pairing data" (text in `error`), opening an `AlertDialog` to confirm.

## 8. Accessibility

- Touch targets: buttons ≥ 48dp (52dp on Home, 48dp banner, 44dp minimum within Settings cards);
  Settings hub navigation rows are min 56dp and merge title + summary into one node; icon buttons
  are 48dp `IconButton` / `FilledTonalIconButton`; `DetailRow` min height 44dp.
- `DetailRow` merges its label and value into one accessibility node so screen readers announce the
  pair together.
- Every string from resources (`stringResource`); no literal UI text in composables.
- Icon-only controls carry `contentDescription`; icons that repeat a text label use `null`.
- Status is never color-only: pill text names the state; battery shows both number and glyph color.
- Text scales with the system font size: use `Text` with theme styles, no fixed heights on text
  containers other than button heights.
- Both `values/strings.xml` and `values-zh/strings.xml` carry every key.

## 9. Checklist for new screens

- [ ] The screen's question is in the table in §1; every block maps to it.
- [ ] `Scaffold` + `ScreenColumn(contentPadding = padding)`; no `TopAppBar`.
- [ ] One hero or primary card; no divider; cards do not nest.
- [ ] Every state has a `@PreviewTest`: empty, loading/in-progress, error, connected (light + dark).
- [ ] Tokens only: color, shape, motion from the theme.
- [ ] Strings in both locales; no explanatory subtitles unless the title cannot say it.
- [ ] Screenshot references regenerated with `:app:updateDebugScreenshotTest`.
