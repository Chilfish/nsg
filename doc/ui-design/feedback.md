# Empty, loading, error and feedback

> Rules for states and status copy. When adding a screen, pick components and wording here; page
> skeleton in [patterns.md](./patterns.md), component signatures in [components.md](./components.md).

## 1. Empty states

An empty state answers three things:

1. What this is;
2. Why it is empty now;
3. What to do next.

Home with no camera (`EmptyCameraState`): 88dp `IconBadge(LocationOn)`, `headlineMedium` title, one
`bodyMedium` line, a full-width 52dp "Pair a camera" button, and a card of three `FeatureRow`s that
say what pairing gives you (connects on power-on, shares your location, sets the camera clock).
They explain the value, not the button.

| Situation | Title | Body | Action |
| --- | --- | --- | --- |
| No camera paired (Home) | `home_no_camera_title` | one line: what the app will do once paired | Pair a camera |
| No saved cameras (Settings) | `cameras_empty` text line, no icon | — | Add camera row below |
| No camera found (Pair) | `pair_not_found` | `pair_not_found_hint`: turn the camera on and stay nearby | Search again |
| Nothing shared yet | tile value "Never" (`home_tile_never`) | — | — |

- Copy states facts; no apologies or filler.
- Empty states match data: no camera → pair; nothing saved → add.
- No fake data or placeholder cards once a screen has data. The first Home load uses `HomeSkeleton`
  and the map surface holds `MapSurfaceSkeleton`; both are documented in [patterns.md §4](./patterns.md#4-home-the-hero-first-layout).

## 2. Loading

- Use `AppLoadingIndicator` (M3 Expressive `LoadingIndicator`) at 40dp by default; 48dp while
  searching, 56dp while pairing. Inside the hero pill a 14dp indicator replaces the status dot.
- Loading text names the step: "Connecting…", "Bonding…", "Looking for a camera…". Never "Loading".
- In-progress connection states (scanning, connecting, reconnecting, discovering, pairing, bonding)
  use `surfaceContainerHigh` on Home and show a "Disconnect" / cancel action; the user can always
  stop.
- On cold start, Home keeps its header and background banner and shows the static `HomeSkeleton`
  until the first service snapshot arrives. The map stays behind `MapSurfaceSkeleton` until its
  style and the first camera position are ready, then fades in.
- Content that refreshes in place keeps its last value and does not flash to a spinner (e.g. GPS
  location during reconnect).

## 3. Errors

| Where | Title | Reason | Next step |
| --- | --- | --- | --- |
| Home hero | pill "Couldn’t connect" (`home_error_title`), title line `home_error_title` in `titleSmall` `error`, reason line `titleSmall` `error` | technical reason from `ConnectionState.Error(reason)` | hint `bodyMedium` `onSurfaceVariant` (`home_error_hint`), action "Connect" |
| Pair | 64dp `IconBadge(Warning, errorContainer)` + "Couldn’t set up the camera" (`pair_error_title`), `pair_error_body` | reason as `bodySmall` centered | full-width "Search again" button |
| Settings status row | status word "Not allowed" (`settings_*_denied`) in `error` (`ok = false`) | — | tap opens the relevant settings |
| Battery below 20% | value in `error`, pill `errorContainer` | — | — |

- Errors give the next step, not just the exception name: reason in `titleSmall` + `error`, advice
  in `bodyMedium`.
- Never show a raw stack trace; the technical reason is the exception message, kept short by the
  service layer.
- An error in one camera does not blank the rest of the screen.

## 4. Overlays

- Camera details: `ModalBottomSheet` with states Hidden / Expanded only.
- Per-camera actions: `DropdownMenu` from the `MoreVert` button, items verb-led ("Camera details",
  "Recover controller ID from SnapBridge", "Forget").
- Destructive confirmation: `AlertDialog` with the consequence as text, destructive button in
  `error`, disabled until valid (Remove pairing data requires at least one checkbox).
- Dismiss by tapping outside, back gesture or the close action; never trap the user.

## 5. Success

- No toasts or snackbars for state that is already visible: a connected camera changes the hero to
  `primaryContainer` with the "Connected" pill; a sync is recorded in Recent activity.
- Pair success is its own stage with a check badge and "Done".
- After a destructive action, the object disappears from the list and the empty state takes over.

## 6. Copy rules

UI says the result, not the method.

- Switch and status row titles that already say it get **no** subtitle. Only when the title cannot say
  it, add one `bodyMedium` line. Empty strings are treated as "no body" by the UI
  (`stringResource(...).ifBlank { null }`) — never render an empty `Text`.
- Status words are short: "Camera asleep", "Connected", "Looking for a camera…". A hint with an
  action is one sentence: "Half-press the shutter to wake it, or tap Wake camera."
- Settings labels follow Google's settings copy guidance: verb or noun phrase first, no repetition of
  the section title, no generic "Settings" / "Change".
- Button text is a verb: "Pair a camera", "Connect", "Disconnect", "Wake camera", "Sync clock &
  location", "Done", "Search again", "Stop auto", "Cancel".
- Numbers carry units: `78%`, `±8 m`, `17:20`.
- Both `values/strings.xml` (English) and `values-zh/strings.xml` (Simplified Chinese) must contain
  every key; Chinese copy uses 「」 only in quotes of another label, and keeps the same brevity.
- Where a string is a format (`%1$s`, `%d%%`), the placeholder set must match in both locales.

## 7. State matrix

| Home state | Hero container | Pill | Primary action |
| --- | --- | --- | --- |
| No camera | — (empty state) | — | Pair a camera |
| Idle (saved camera) | `surfaceContainerHigh` | "Not connected" | Connect |
| Waiting / reconnecting / scanning / connecting / discovering / pairing / bonding | `surfaceContainerHigh` | spinner + status | Disconnect (tonal) |
| Standby | `surfaceContainerHighest` | "Camera asleep" | Wake camera |
| Connected (Ready / Busy) | `primaryContainer` | dot + "Connected" | Sync clock & location |
| Error | `surfaceContainerHigh` | "Couldn't connect" (`errorContainer`) | Connect |
