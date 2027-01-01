# UI design references

> Written 2027-01. Summarizes the basis of the rules: platform guidance, usability notes and the
> information-density analysis; separates what was adopted from what was rejected. Concrete rules
> live in [visual.md](./visual.md), [patterns.md](./patterns.md), [feedback.md](./feedback.md) and
> [information-density.md](./information-density.md).

## 1. Method and scope

- **Source priority**: Google / Android official design guidance (Material 3, Material 3 Expressive,
  Android mobile design, Android 17 behavior changes) → Compose / Material 3 component docs →
  internal analysis (`AI 生成界面的信息密度问题`) → community practice.
- **Evidence types**: specs say "what should be"; the density analysis says "why generated UIs go
  wrong"; component docs give the defaults and constraints.
- **Timeliness**: Material 3 Expressive and the Compose libraries move quickly; versions quoted here
  are those in `android/gradle/libs.versions.toml` (Compose BOM 2026.12.00, AGP 9.5, targetSdk 37).
- **Scope**: this is a single-purpose companion app (camera connection, GPS sharing, clock sync).
  It has no content-heavy pages, no media, no social feeds. Rules for those are out of scope.

## 2. Conclusions map

| Topic | Consensus | How this app adopts it | Doc |
| --- | --- | --- | --- |
| Information hierarchy | One answer per screen; few size steps | Hero card + tiles + activity on Home | [patterns.md §4](./patterns.md#4-home-the-hero-first-layout) |
| Progressive disclosure | Keep frequent items on top — details on demand | Camera details sheet; Advanced subpage in Settings | [patterns.md §5](./patterns.md#5-settings-hub-and-subpages), [patterns.md §7](./patterns.md#7-camera-details-sheet) |
| Cards vs lists | Cards for heterogeneous content; tonal surfaces within | `SectionCard` groups; `SavedCameraCard` rows inside one card | [components.md](./components.md) |
| Dividers | Use only when spacing fails | No dividers; spacing + tone | [visual.md §6](./visual.md#6-anti-patterns) |
| Color | Limited hues; semantic colors for state | Dynamic color + deep teal-blue fallback; status table | [visual.md §1](./visual.md#1-color) |
| Type scale | M3 Expressive scale; weight for emphasis | `Typography()` defaults; SemiBold for titles | [visual.md §4](./visual.md#4-typography) |
| Spacing | 4dp grid | 16dp screen padding, 16/20dp sections, 12/10dp gaps | [visual.md §3](./visual.md#3-spacing) |
| Icons | Use icons for recognition, not decoration | Icon budget, core + custom glyphs | [components.md §3](./components.md#3-icon-budget) |
| Motion | Motion explains change; Expressive curves | `Motion` constants, predictive back transform | [visual.md §5](./visual.md#5-motion) |
| Predictive back | Every back-capable surface should preview its destination | `PredictiveBackHandler` with progress-driven transform | [interaction.md §2](./interaction.md#2-predictive-back) |
| Edge-to-edge | Content draws under system bars, insets applied by layout | `enableEdgeToEdge`, `Scaffold` padding, `ScreenColumn` | [interaction.md §3](./interaction.md#3-insets-and-system-ui) |
| Info density | One focus per screen; data dense, explanations sparse | Delete list and four signals | [information-density.md](./information-density.md) |
| Status feedback | Each state has its own component and copy | Hero state matrix, `StatusPill`, banners | [feedback.md §7](./feedback.md#7-state-matrix) |

## 3. Source summaries

### 3.1 Material 3 Expressive

**Type**: component and design guidance. **Status**: experimental APIs in Compose Material 3
(`@OptIn(ExperimentalMaterial3ExpressiveApi::class)`), used via `MaterialExpressiveTheme`.

- **What it adds**: expressive color schemes, a softer shape scale, new motion patterns and
  components (`LoadingIndicator`, button groups, expressive `ProgressIndicator` shapes), and the
  typography updates in M3 Expressive.
- **Adopted**: `MaterialExpressiveTheme`, `expressiveLightColorScheme` as the base for the fallback
  palette, `LoadingIndicator` for all progress, expressive motion curves (emphasized decelerate /
  accelerate).
- **Not adopted**: expressive splashy containers on every card (too loud for a utility), floating
  toolbars, button groups where a single primary action is enough.
- **Risk**: APIs are experimental and can change between BOMs; if a component changes signature,
  follow the new one rather than pinning old code.

### 3.2 Material 3 color system

- **Roles**: `primary` for the most prominent action, `primaryContainer` for a highlighted surface,
  `surfaceContainer*` tones to separate surfaces without shadows, `error` for failures.
- **Dynamic color**: wallpaper-derived tones on Android 12+; the app still ships a brand fallback
  for older devices.
- **Adopted**: semantic tokens only; of the tonal surfaces Home uses Low / High / Highest and cards
  use Low; connected hero uses `primaryContainer`.
- **Rejected**: `secondaryContainer` as a status color (too close to primary to mean "neutral");
  it remains the default of `StatusPill` for non-semantic tags (e.g. "Already paired").

### 3.3 Android mobile design guidance (design & quality)

Summarized from Google's Android design pages (developer.android.com/design/ui/mobile and
developer.android.com/design & quality guidelines):

- **Design for one-handed use**: primary actions in the thumb zone, bottom of the screen; top
  areas for titles and status.
- **Touch targets**: 48dp minimum interactive size.
- **Navigation conventions**: back goes up one level; system gestures should work, especially
  predictive back on Android 14+.
- **Layout**: responsive to window size classes; do not stretch text lines to the full width on
  tablets.
- **Typography and color contrast**: accessible contrast, no color-only signals.
- **Motion**: transitions that preserve context; shared-element or directional transitions over
  arbitrary slides.
- **Adopted**: 48dp targets, 640dp max width, directional page transition, back gesture, predictive
  back, cancelable states.
- **Not adopted (yet)**: window size class adaptive layouts (NavigationRail for expanded widths) —
  the single-column 640dp cap is the first step; an adaptive layout is a future change.

### 3.4 Android 17 behavior changes (targetSdk 37)

- **Edge-to-edge is enforced**: apps targeting 35+ already draw edge-to-edge and opt-out is gone;
  targeting 37 has no opt-out. Insets must be handled by the layout.
- **Predictive back**: `OnBackInvokedCallback` is the default; legacy key listeners no longer get
  back.
- **Adaptive layouts / orientation**: large-screen users override orientations on 36+; apps should
  adapt instead of locking.
- **Local network protection**: local network access (including Bluetooth classic discovery) needs
  `ACCESS_LOCAL_NETWORK` on 37+; this app declares it and pre-grants come with the Bluetooth
  permissions.
- **Adopted**: as listed in [interaction.md §6](./interaction.md#6-android-17-targetsdk-37-requirements).

### 3.5 Information density

**Type**: internal analysis based on AI-generated UI failure modes.

- **Core claim**: generated UIs optimize for "showing everything" instead of answering a question.
  Value density is good; explanatory density is the problem.
- **Signals**: repeated facts, footnotes and definitions, self-evident entries, fields that exist
  only because the model exists.
- **Adopted**: the delete list and acceptance pass in [information-density.md](./information-density.md);
  empty-string-as-no-body convention; serials and pairing identifiers moved to Camera details.
- **Tension**: the first redesign round removed too much (Home became empty, Settings looked
  dated). The counter rule is recorded in [patterns.md §4](./patterns.md#4-home-the-hero-first-layout):
  remove explanations, not structure; replace a removed block with tone, type, or a better-placed
  fact, not with nothing.

### 3.6 Compose and Compose screenshot testing

- **State**: `UiState` is a data class built by `MainViewModel`; screens are stateless and take
  `UiState` + lambdas. This is what makes both previews and e2e tests possible.
- **Previews**: `@PreviewTest` (com.android.compose.screenshot plugin, alpha16) renders layoutlib
  images compared against `screenshotTestDebug/reference/`. Known limits: `LoadingIndicator` renders
  a single static frame, `ModalBottomSheet` renders blank.
- **e2e**: `NikonAppFlowTest` in `androidTest` drives a mutable `UiState` through Compose test
  rules to cover navigation, dialogs and the pairing state machine.
- **Adopted**: every screen state has a reference screenshot; UI changes are judged by the rendered
  image, not by the imagined one.

## 4. Adopted vs rejected summary

| Proposal | Decision | Why |
| --- | --- | --- |
| `TopAppBar` on every screen | Rejected | Large titles in a plain header give more presence and avoid the "old settings app" look |
| `HorizontalDivider` between rows | Rejected | Divider lines dominate screens with many rows; spacing + tone is calmer |
| Decorative hero watermark glyph | Rejected | Decoration, not data |
| Serial number on Home | Rejected | Low-frequency fact; lives in Camera details |
| Explanatory subtitles under every setting | Rejected | Redundancy signal; kept only where the title cannot say it |
| Two-column tiles grid | Adopted | Removes the uniform single-column density without adding text |
| `primaryContainer` hero when connected | Adopted | State visible from across the room; matches M3 "container" role |
| NavigationRail for tablets | Deferred | Not needed yet; 640dp cap covers current users |
| `material-icons-extended` | Rejected | Big dependency; custom glyphs in `Glyphs.kt` cover the gap |

## 5. Review method

Order of review for a UI change:

1. **Read the rules**: which document above applies to the change; does it need a rule change first?
2. **Three-second and squint tests** ([information-density.md §4](./information-density.md#4-acceptance-pass)).
3. **Render**: run `./gradlew :app:updateDebugScreenshotTest` and read the images (light and dark).
4. **Compare**: reference diffs show unintended changes; every diff must be explainable by the
   change.
5. **State coverage**: empty, loading, error, connected, asleep — all present as previews.
6. **Interaction**: back gesture, sheet, dialogs; run `./gradlew :app:connectedDebugAndroidTest`
   when a device or emulator is available.
7. **Tests and lint**: `:app:testDebugUnitTest`, `:app:lintDebug`.
