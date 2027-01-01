# UI design system

> Entry point for the UI rules of this app: design tokens, page structure, state feedback, interaction
> conventions and the reasoning behind them.
> Scope: every Compose screen under `android/app/src/main/java/info/skyblond/nsp/ui/`. New to the
> codebase? Read this page first, then the document listed in the map below.

## 1. Document map

| Document | Content | Read when |
| --- | --- | --- |
| [visual.md](./visual.md) | Color tokens, shape scale, spacing grid, typography, motion | Writing styles, changing tokens, reviewing visuals |
| [components.md](./components.md) | `ScreenColumn`, `SectionCard`, `StatusPill`, `GlyphBadge`, `Glyphs.kt`, `AppLoadingIndicator`, `Skeleton.kt`, `SettingsComponents.kt` | Using or adding a shared UI component |
| [patterns.md](./patterns.md) | Screen skeleton, page types, hero card, info tiles, settings hub and subpages, camera details sheet | Building a new screen or restructuring one |
| [information-density.md](./information-density.md) | One screen, one question; the four redundancy signals; the deletion checklist | After writing a screen, when reviewing UI |
| [feedback.md](./feedback.md) | Empty, loading, error, blocking states, banners, status copy | Wiring data to UI, writing status text |
| [interaction.md](./interaction.md) | Predictive back, navigation, sheets, Android 17 edge-to-edge, motion, accessibility | Wiring navigation, insets and gestures |
| [research.md](./research.md) | Sources: Material 3 Expressive, Android mobile design guidance, information-density notes; adopted vs. rejected | Challenging a rule or bringing in a new practice |

This directory holds reusable rules only. It does not record page progress, screenshots or dated
redesign logs. Screenshot references live in
`android/app/src/screenshotTestDebug/reference/`; the test itself in
`android/app/src/screenshotTest/kotlin/.../PreviewScreenshots.kt`.

## 2. Design stance

1. **Answer first.** Open a screen and see the current state and the next step immediately; details
   live one level down.
2. **Hierarchy comes from omission.** Each screen keeps one primary action and one group of primary
   values. Everything else is tonal or text.
3. **Surfaces stay calm.** Group with spacing and tonal surfaces, not dividers. Cards carry
   independent objects; a card never contains another card.
4. **Tokens are the source of color.** Colors come from `MaterialTheme.colorScheme`; shapes from
   `AppShapes`; motion from `Motion`. Hex literals live only in `theme/Color.kt`.
5. **Dynamic color, brand fallback.** API 31+ uses the wallpaper-derived scheme; older devices fall
   back to the deep teal-blue `AppLightColorScheme` / `AppDarkColorScheme`.
6. **Components first.** Reuse `Components.kt`, `Glyphs.kt`, `SettingsComponents.kt` and
   `Skeleton.kt` before writing a new layout; no synonym components.
7. **State is honest.** Loading, empty, asleep and error each have their own state. `0` appears only
   when it is really zero.
8. **Docs are facts.** Paths, component names and tokens follow the code; change the doc with the
   code.

## 3. AI self-check before generating UI

- [ ] Can the screen's question be answered in the table in [patterns.md §1](./patterns.md#1-each-screen-answers-one-question)? If not, drop the section or move it to Camera details.
- [ ] Colors come only from `MaterialTheme.colorScheme`; no `Color(0x…)` outside `theme/Color.kt`.
- [ ] Light and dark both work; check both with `@PreviewLightDark` or the screenshot set.
- [ ] Corners come from `AppShapes` or the shared radius levels (26 / 20 / 14 / 12dp); no ad-hoc values.
- [ ] Spacing is on the 4dp grid and uses the values in [visual.md §3](./visual.md#3-spacing); the screen sits in `ScreenColumn`.
- [ ] One primary button per section; secondary actions are `TextButton` / tonal.
- [ ] No `HorizontalDivider` between list items or cards.
- [ ] Same fact appears once; no ordinal footnotes, no "View details →" style entry points.
- [ ] Every icon carries data or an action; no decorative watermarks.
- [ ] Interactive elements are ≥ 48dp tall or reach 48dp touch target; icon-only buttons have a `contentDescription`.
- [ ] Status colors follow the table in [visual.md §1.3](./visual.md#13-semantic-status-colors).
- [ ] Strings exist in both `values/strings.xml` and `values-zh/strings.xml`; empty bodies are skipped by the UI layer.
- [ ] New states are added as `@PreviewTest` functions and the reference images are regenerated.

## 4. Current conventions

| Item | Decision |
| --- | --- |
| Stack | Jetpack Compose, Material 3 (Expressive) `MaterialExpressiveTheme`, Compose BOM 2026.12.00, Kotlin 2.5 |
| SDK | `targetSdk` 37 (Android 17); `enableEdgeToEdge()` in `MainActivity`; `enableOnBackInvokedCallback="true"` in the manifest |
| Theme | `NikonSmartGPSTheme(darkTheme, dynamicColor = true)`; `isSystemInDarkTheme()` for light/dark |
| Primary color | Dynamic color on API 31+; fallback deep teal-blue `primary #0F5A66` (light) / `#8BD2DF` (dark) |
| Shapes | `AppShapes` 6 / 10 / 14 / 20 / 26dp; pages use 26 / 20 / 14 / 12dp + full pill |
| Typography | `AppTypography = Typography()` (M3 Expressive scale); hierarchy from size, weight and `onSurfaceVariant` |
| Layout | Single column, `ScreenColumn`, 16dp horizontal padding, 640dp max width, vertical scroll |
| Icons | `material-icons-core` + `Glyphs.kt` (`CameraGlyph`, `ClockGlyph`, `BatteryGlyph`, `OfflineGlyph`, `ExpandGlyph`, `BluetoothGlyph`); no extended icon pack |
| Feedback | `AppLoadingIndicator` (M3 Expressive `LoadingIndicator`), `StatusPill`, `CenteredMessage`, `BackgroundBanner`; `HomeSkeleton` and `MapSurfaceSkeleton` for first load |
| Overlays | `ModalBottomSheet` for Camera details; `DropdownMenu` for per-camera actions; `AlertDialog` for destructive confirmation |
| Navigation | Five routes in `NikonApp` (`Home`, `Pair`, `Settings`, `About`, `Map`) switched with `AnimatedContent`; Settings keeps a nested `SettingsPage` stack (root hub → subpage); `PredictiveBackHandler` drives the back gesture |
| Verification | `@PreviewTest` screenshots, `NikonAppFlowTest` e2e, unit tests, lint |

## 5. Maintenance

- When adding, moving or deleting a document, update this page.
- Change the rule here first, then the code; this directory keeps no one-off redesign notes.
- Every UI change runs `./gradlew :app:updateDebugScreenshotTest`, then `:app:testDebugUnitTest`,
  `:app:lintDebug`; e2e on an emulator or device with `:app:connectedDebugAndroidTest`.
- Review in the order of [research.md §5](./research.md#5-review-method).
