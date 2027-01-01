# Changelog

Notable changes to the Android app (`nsg.apk`). Each version matches its release tag and the
`versionName` in `android/app/build.gradle.kts`; release notes on GitHub repeat the same entries
in Chinese and English. Format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## Unreleased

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
