# Interaction: navigation, back gesture, insets, motion and accessibility

> Page-level interaction rules. Component behaviour comes from Material 3 and Compose; this document
> only covers what the app has to decide itself.

## 1. Navigation

`NikonApp` holds the screens in `AppScreen { Home, Pair, Settings, About, Map }` and switches
between them with `AnimatedContent`:

```kotlin
AnimatedContent(
    targetState = screen,
    transitionSpec = {
        // forward: fade in + slide ¼ width (medium decelerate) together with fade out (short accelerate)
        // back:    reverse
    }
)
```

- Home is the root. Settings opens from the gear button on its root hub (`SettingsPage.Root`);
  Pair opens from Home or Settings and returns to where it came from (`pairReturnTo`). Map opens
  from the Home preview card and returns to Home; the expanded map keeps user pan/zoom and does
  not follow new fixes unless the user taps recenter.
- Settings subpages are a nested stack inside the Settings route, tracked by `settingsPage`:
  subpage → Settings root → Home. Opening Settings from Home always lands on the root hub.
  Opening About returns to the Settings root. Add camera opens Pair from the Cameras subpage;
  cancelling Pair returns to that Cameras page, and finishing Pair lands on Home.
- Details and dialogs are overlays layered on the current screen (`CameraDetailsSheet`,
  `AlertDialog`, `DropdownMenu`), not routes.
- Back from Pair returns to the previous screen; back from Map returns to Home; back from Settings
  or a Settings subpage follows the subpage → root → Home order; back from Home exits the app.
- Screen state (`screen`, `settingsPage`, `pairReturnTo`, `detailsCameraName`) is
  `rememberSaveable`.

## 2. Predictive back

- `enableOnBackInvokedCallback="true"` in the manifest; `MainActivity` calls `enableEdgeToEdge()`.
- `PredictiveBackHandler(enabled = screen != AppScreen.Home)` collects gesture progress into
  `backProgress` (0 → 1). The current screen's `graphicsLayer` translates 25% of the width right,
  scales to 0.92 and fades to 0.8 alpha; on commit the screen changes, on cancel the gesture resets.
- On the Settings route the same handler checks `settingsPage`: a subpage pops to the root hub
  first, and a second back leaves Settings for Home.
- The handler lives in `NikonApp` for screen navigation; the release-notes overlay is the one
  exception: while visible it registers its own `PredictiveBackHandler` (later in composition, so
  it wins) to scale the card and fade the scrim with the gesture before dismissing, and unregisters
  when hidden. Other screens never register their own back handlers.
- The `ModalBottomSheet` handles its own dismiss gesture.
- Overlays that need predictive back are drawn inside the activity window (`ReleaseNotesOverlay`)
  rather than a platform `Dialog`, whose back callback has no gesture-progress animation.

## 3. Insets and system UI

- Every screen is a `Scaffold`; pass its `PaddingValues` into `ScreenColumn(contentPadding = padding)`
  so the status bar and navigation bar are respected. Never hard-code a top inset. The Map page is
  the exception: its map fills the remaining space below the header, so it uses a non-scrolling
  `Column` with the same `PaddingValues` instead of `ScreenColumn`.
- `MainActivity` calls `enableEdgeToEdge()`; system bars are transparent and content scrolls under
  them.
- The IME is handled by `imePadding()` inside `ScreenColumn`; the manifest keeps
  `windowSoftInputMode="adjustResize"`.
- Rotating or resizing does not recreate the activity or drop the connection:
  `configChanges="orientation|screenSize|screenLayout|smallestScreenSize|density|keyboard|keyboardHidden|navigation"`.

## 4. Touch and targets

- Minimum touch target 48dp; buttons on Home are 52dp tall, banner action 48dp, Settings card actions
  44dp; Settings hub navigation rows and setting rows are min 56dp.
- Icon-only buttons: `FilledTonalIconButton` / `IconButton` (48dp), with a `contentDescription`.
- Chips and pills are not interactive unless they are a real control (`SegmentedButton` for location
  refresh cadence).
- No long-press-only actions: every action is visible as a button, a menu item or a row.
- Lists scroll vertically only; no nested vertical scroll inside the page scroll. The Advanced
  subpage's event log expands inline (not scrollable on its own), and the remove-pairing-data
  dialog keeps its bounded 320dp list.

## 5. Motion

Use `Motion.EmphasizedDecelerate` / `EmphasizedAccelerate` and `DurationShort` (180ms) /
`DurationMedium` (300ms). The full table is in [visual.md §5](./visual.md#5-motion).

- Enter with medium decelerate; exit with short accelerate.
- Expandable regions (Advanced, event log, banner) use `expandVertically` + `fadeIn` and
  `shrinkVertically` + `fadeOut`.
- Home's cold-start skeleton to content and the map's placeholder to map reveal are plain fades
  (`Crossfade` / `fadeIn` + `fadeOut`) with no scale or slide that would move the map. The
  skeletons themselves are static (no pulse loop), keeping previews and screenshot tests
  deterministic.
- State colors (hero container, status word) use `animateColorAsState` with medium duration; no
  sudden color jumps.
- Loops only for loading (`AppLoadingIndicator`); no decorative or attention-seeking animation.
- Motion is subtle: the back gesture is the largest movement in the app (25% translate, 8% scale).

## 6. Android 17 (targetSdk 37) requirements

| Requirement | Where |
| --- | --- |
| Edge-to-edge enforcement | `enableEdgeToEdge()` in `MainActivity`; all screens via `Scaffold` padding |
| Predictive back | manifest flag + `PredictiveBackHandler` in `NikonApp` |
| No orientation/size lock | manifest `configChanges`, no `screenOrientation` |
| Large screens | content capped at 640dp, centered in `ScreenColumn` |
| Local network access (Bluetooth) | manifest `ACCESS_LOCAL_NETWORK`; permissions flow in `PermissionHandler` |
| Material 3 Expressive | `MaterialExpressiveTheme`, `LoadingIndicator`, expressive color schemes |

## 7. Accessibility

- Contrast: semantic `on*` colors on their containers; body text `onSurface` / `onSurfaceVariant`
  only on `surface*` containers.
- Font scale: text uses theme styles without fixed line heights; only buttons have fixed heights.
- State is never color-only: pills carry words, battery shows a number.
- TalkBack: icon-only controls carry `contentDescription`; decorative glyphs pass `null`; grouped
  rows read the title first, then status.
- Reduce motion: the only infinite animation is the loading indicator; transitions are short and do
  not block input.

## 8. State restoration

- Transient UI state that should survive process death (`screen`, `settingsPage`, `pairReturnTo`,
  `detailsCameraName`, `eventLogExpanded`) uses `rememberSaveable`. The Settings subpage survives
  configuration changes; leaving and reopening Settings from Home resets it to the root hub.
- Persistent settings (auto-connect, sync clock, location cadence, spoofed controller ID) live in the
  service layer and are pushed into `UiState`; the UI never keeps its own copy.
- Home's cold-start gate lives in `MainViewModel.UiState.initialLoadComplete`: it is set only after
  the first service snapshot is copied and is never cleared by unbind/rebind.
- Dialogs hold the pending object in `remember { mutableStateOf<T?>(null) }` and are dismissed when
  the object disappears.
