# Changelog

Notable changes to the Android app (`nsg.apk`). Each version matches its release tag and the
`versionName` in `android/app/build.gradle.kts`; release notes on GitHub repeat the same entries
in Chinese and English. Format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## Unreleased

### Added

- Live location map on Home and a full-screen Map page with selectable keyless sources: OpenFreeMap globally, AMap in mainland China (GCJ-02 display only) and Google elsewhere. Map hosts, requests and the way to turn map traffic off are documented under [Network use](android/README.md#network-use).
- Location facts and **Send now** in Camera details, plus a detailed location status in Home and Settings (off, paused, finding, sharing, services off, permission denied, approximate only).
- **Use GPS** switch and **Sending accuracy** setting (10, 20, 50 or 100 m); automatic sends skip fixes with a larger horizontal error.
- Settings hub with grouped categories (Camera, Location, App, About) and focused subpages for Cameras, Connection & sync, Location, Map, Background & permissions and Advanced; each hub row shows a live summary.

### Changed

- Location acquisition requires **Use GPS** and either the app in the foreground or an active camera session (connected, connecting, reconnecting or bonding). In the background with no camera session, location updates and the keep-alive loop pause, Home shows "Paused until a camera connects" and the notification shows the camera/watcher state. Turning **Use GPS** on in the background without a camera stays paused until the app returns to the foreground or a camera connects.
- Every new connection, manual sync and manual send writes the latest known fix without a freshness or accuracy gate. Continuous automatic sends keep freshness, accuracy, distance and interval limits. Fixes without altitude are accepted and encoded at zero altitude.
- Home shows one location status line per state and a "Last sent" timestamp while sharing. The persistent "Sent to camera" line moved into the timestamp.
- Home shows a skeleton until the first service state loads. The map stays behind a neutral placeholder and fades in after its style and first camera position are ready. The connectivity chip appears only when the map is offline or its data is unavailable.
- GEO writes wait for camera acknowledgement before updating the sent state, throttling and the per-session sent count.

### Fixed

- Manual send refuses without a usable fix instead of sending a random placeholder payload.
- GATT writes run through a queue with an operation watchdog, retries and stale-callback guards (ported from upstream PR #34); a dropped write no longer stalls pairing.
- The Home header shows the app name instead of "Your camera".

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
