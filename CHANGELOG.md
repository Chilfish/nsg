# Changelog

Notable changes to the Android app (`nsg.apk`). Each version matches its release tag and the
`versionName` in `android/app/build.gradle.kts`; release notes on GitHub repeat the same entries
in Chinese and English. Format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## Unreleased

## 1.2.1 - 2027-01-02

### Added

- In-app release notes dialog. The About update card shows a two-line teaser; tapping it opens an overlay with rendered Markdown, a 中文 / English switch, download, cancel and install actions, the APK download link and a link to the GitHub release.
- Skipped-version release notes. When the app is several versions behind, the update check fetches the manifests of skipped releases between the installed and latest version; the dialog lists their notes newest first and skips missing or note-less manifests.

### Changed

- Release builds enable R8 optimization, use MapLibre's OpenGL ES backend and include only `arm64-v8a` and `armeabi-v7a`, reducing the APK from 122 MB to 23 MB. Debug builds keep all ABIs for emulators.
- The release manifest generator writes `previousVersions` from `CHANGELOG.md` version headings so the app can find skipped releases.

## 1.2.0 - 2027-01-02

### Added

- Live location map on Home and a full-screen Map page. Sources are keyless: OpenFreeMap globally, AMap in mainland China (GCJ-02 display only) and Google elsewhere. Hosts, requests and how to turn map traffic off are documented under [Network use](android/README.md#network-use).
- Map privacy mask: covers the map with a frosted placeholder and a "Location blurred" chip so screenshots do not reveal the current position. Toggle it on the Home map card, the Map page or Settings → Map; it is off by default.
- Camera nicknames. Rename a saved camera from the Cameras list or Camera details; the nickname is used across Home, lists, notifications and logs, and survives reconnects.
- Location facts and **Send now** in Camera details. Home and Settings show a detailed location status: off, paused, finding, sharing, services off, permission denied or approximate only.
- **Use GPS** switch and **Sending accuracy** setting (10, 20, 50 or 100 m). Automatic sends skip fixes with a larger horizontal error.
- Settings hub with grouped categories (Camera, Location, App, About) and subpages for Cameras, Connection & sync, Location, Map, Background & permissions and Advanced. Each hub row shows a live summary.
- About page links to the upstream project and names the AGPL-3.0 licence.

### Changed

- Location acquisition requires **Use GPS** and either the app in the foreground or an active camera session. In the background with no camera session, location updates and the keep-alive loop pause; Home shows "Paused until a camera connects" and the notification shows the camera or watcher state. Turning **Use GPS** on in the background without a camera stays paused until the app returns to the foreground or a camera connects.
- New connections, manual syncs and manual sends write the latest known fix without a freshness or accuracy gate. Continuous automatic sends keep freshness, accuracy, distance and interval limits. Fixes without altitude are accepted and encoded at zero altitude.
- Home shows one location status line per state and a "Last sent" timestamp while sharing; the persistent "Sent to camera" line moved into the timestamp.
- Home shows a skeleton until the first service state loads. The map stays behind a neutral placeholder and fades in after its style and first camera position are ready. The connectivity chip appears only when the map is offline or its data is unavailable.
- GEO writes wait for camera acknowledgement before updating the sent state, throttling and the per-session sent count.
- Screen padding is tighter on Home, Settings and the camera details sheet.

### Fixed

- Manual send refuses without a usable fix instead of sending a random placeholder payload.
- GATT writes run through a queue with an operation watchdog, retries and stale-callback guards (ported from upstream PR #34); a dropped write no longer stalls pairing.
- Camera nicknames are kept after an automatic reconnect or a disconnect and reconnect cycle.
- The Home header shows the app name instead of "Your camera".
- The About licence link opens `LICENSE` on the default branch.

## 1.1.0 - 2027-01-01

First release published from `Chilfish/nsg` with the signed APK and `update-manifest.json` attached.
`versionCode` 4, signed with a new key: uninstall 1.0.x before installing this build.

### Added

- Manual update check on the About page. Check fetches `update-manifest.json` from the latest release, shows the release notes, downloads `nsg.apk`, verifies its sha256 and opens the system installer. Nothing runs in the background.
- Controller identity derived from `ANDROID_ID` and device model, so a reinstalled app finds the camera it paired with before. Pairing preferences are included in Android backup.
- Selective pairing-data removal in Settings: forget saved cameras, the controller name or the controller ID separately.
- About page with source and issue links and a third-party licence list generated from the runtime classpath.
- Location cadence presets (Power saver, Balanced, Realtime) and a camera clock sync toggle.

### Changed

- UI rebuilt with Material 3 Expressive Compose: home hero card, summary tiles, recent activity, camera details sheet, grouped settings, light/dark/dynamic colour, Chinese and English strings.
- Targets Android 17 (API 37); minimum is Android 13 (API 33). The debug build uses the `.dev` application ID and installs next to a release build.
- A sleeping camera shows "Camera asleep" and keeps a low-power watcher; it reconnects on half-press or **Wake camera**. Opening the app no longer wakes it.
- Release flow: pushing a `v*` tag validates the tag against `versionName`/`versionCode`, builds and signs the APK, verifies it with `apksigner` and `zipalign`, and opens a draft release with the APK and manifest. Notes and publishing are manual.

### Fixed

- GATT writes run through one FIFO queue with retries, and service discovery has a watchdog.
- Reconnect when the camera closes the link after a session (status 19) instead of treating it as a fatal error.
- Pairing handshake no longer hangs after classic bonding: the app polls the bond state, matches its bond by the stored classic address, and waits for Android 17 autonomous re-pairing.
- BLE scan failures are classified; reconnect scans switch to low-power batching while the screen is off.
- GEO timestamps are written in UTC, and a GEO write without a callback returns the connection to Ready after 10 s.
- The foreground service restarts when stopped externally, and settings intents no longer crash on devices without the target activity.
- SnapBridge device-ID extraction handles candidate ordering and 17-byte pairing messages; blank device names keep the saved camera name.
- Removing the last camera is not undone by the reinstall recovery scan.

[1.1.0]: https://github.com/Chilfish/nsg/compare/v1.0.2...v1.1.0
[1.2.0]: https://github.com/Chilfish/nsg/compare/v1.1.0...v1.2.0
[1.2.1]: https://github.com/Chilfish/nsg/compare/v1.2.0...v1.2.1
