# nsg - Nikon Smart GPS

An alternative to Nikon's SnapBridge that sends GPS location to Nikon Z cameras over Bluetooth smart-device mode.

## Relationship to upstream

This repository is a fork of [hurui200320/nsg](https://github.com/hurui200320/nsg), maintained by [Chilfish](https://github.com/Chilfish). Upstream is Rui Hu's original project: the iOS app, the ESP32 firmware, the Kotlin PoC, and the Android implementation written by [HowenXu](https://github.com/HowenXu) and merged through upstream pull requests.

The fork starts at upstream commit `9edc7e5` (2026-12-21) and diverges from there:

- Android is developed here: live location map, background location pause, grouped Settings hub, and the release and in-app update flow.
- iOS and ESP32 code comes from upstream. Only shared toolchain pins were updated.
- Upstream fixes are ported when they apply, such as the GATT queue hardening from upstream PR #34. Fork changes are not sent upstream automatically.
- Android releases, update manifests and release notes are published from this fork's [Releases](https://github.com/Chilfish/nsg/releases).

As of 2027-01-01 the fork is 58 commits ahead of the fork point (41 under `android/`), with 11 upstream commits not merged. See [upstream master](https://github.com/hurui200320/nsg/commits/master) for comparison.

## Why this project exists

SnapBridge often drops the Bluetooth link and drains the battery, and cameras sold in China have no built-in GPS. This fork keeps the upstream protocol work and rewrites the Android app with modern Android design: Material 3 Expressive, a grouped Settings hub, a live location map, and background location that pauses when no camera is connected.

The current build has been tested with a Nikon Z30 on an Android 17 phone.

## Android

The Android app is the main focus of this fork. It pairs new cameras, reconnects to saved ones, injects real GPS and network location over Bluetooth, syncs the phone clock, pauses location in the background when no camera is connected, and shows a live map from keyless sources. It runs as a low-power foreground service; the current build is tested with a Nikon Z30 on an Android 17 phone.

The UI uses Material 3 Expressive Compose. Map tiles and manual update checks are the only network traffic; see [network use](android/README.md#network-use).

Full documentation: [android/README.md](android/README.md) (Chinese: [android/README.zh-CN.md](android/README.zh-CN.md)). Related documents: [Android 17 pairing notes](doc/android17-pairing-notes.md), [camera standby wake notes](doc/android-standby-wake.md), [Nikon Z protocol reference](doc/nikon-z-gps.md), [UI design guidelines](doc/ui-design/README.md), [release and update flow](doc/release.md), and [CHANGELOG.md](CHANGELOG.md).

- 中文版：[**使用教程**](android/README.zh-CN.md#使用)
- English: [**Usage guide**](android/README.md#use)

## iOS

The iOS app provides GPS location from an iPhone to Nikon cameras over Bluetooth smart-device mode. It supports camera pairing, automatic reconnection to saved cameras, GPS sync with background location updates, a map preview, and configurable sending intervals and accuracy thresholds.

The app is distributed as source code. Build, sign, and install it on your own iPhone using Xcode and your Personal Team. See the iOS documentation for setup, signing, permissions, and screenshots:

- 中文版：[**使用教程**](ios/README.zh-CN.md)
- English: [**README**](ios/README.md)

## Kotlin PoC (Linux only, requires BlueZ)

Android's BLE stack is awkward to work with, so the core protocol started as a JVM proof of concept. The Kotlin PoC can pair new devices (tested with a Z 50 II and a Z 8), connect to saved devices, and send fake GPS payloads to the camera.

TODO: reconnect automatically when the camera wakes from idle, and support more than one BLE device at a time.

## ESP32

The dedicated hardware runs on the ESP32. The M5StackS3/CoreS3 idea was dropped because the ESP32-S3 supports BLE only and lacks Bluetooth Classic, which the Nikon smart-device protocol needs for bonding. The original ESP32 has both BLE and Bluetooth Classic, so it is the target platform.

The project moved from PlatformIO to [pioarduino](https://github.com/pioarduino/platform-espressif32) because the PlatformIO ESP32 platform stays on an older arduino-esp32 release.

The firmware can pair new cameras, talk to a u-blox GNSS module, parse NMEA and send TIME and GEO payloads over BLE. It runs on the ESP32 WROOM 32E; see [esp32/README.md](esp32/README.md) for details.

## Known camera quirks

### LCD coordinate display

The Nikon camera LCD shows GPS coordinates in **degrees + decimal minutes**, the same format the ESP32 device sends to the camera. Some fractional minutes render incorrectly.

For example, the camera shows `51.002'` as `51.2'`, while `51.688'` renders correctly. The failure is inconsistent and appears to depend on the digits of the fractional part.

The value stored in the photo's EXIF tag is correct in both cases (verified with `exiftool`), so geotagging is accurate. This is a display bug in the camera firmware, not in the payload encoding. Confirmed on a Z 50 II and a Z 8.

## Contributing

Contributions are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) for how to build the project, report bugs and submit changes. Contributors are listed in [CONTRIBUTORS.md](CONTRIBUTORS.md).

## License

This fork is released under the [GNU Affero General Public License v3.0](LICENSE) (AGPL-3.0). It is based on [hurui200320/nsg](https://github.com/hurui200320/nsg) by Rui Hu and contributors, also licensed under AGPL-3.0. Modifications in this fork are Copyright (C) 2027 [Chilfish](https://github.com/Chilfish/nsg). See [NOTICE](NOTICE) for details.
