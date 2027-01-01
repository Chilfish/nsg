# nsg Android

English | [中文](README.zh-CN.md)

The Android app turns a spare phone into a GPS source for Nikon Z cameras. It connects over Bluetooth smart-device mode and writes your location into the camera, so photos come out geotagged.

<p align="center">
  <img src="../doc/home-and-settings.png" alt="Home screen with a connected Nikon Z30 and the grouped Settings hub" width="80%">
</p>

This app is part of [Chilfish's fork](https://github.com/Chilfish/nsg) of [hurui200320/nsg](https://github.com/hurui200320/nsg), built on the Android implementation written by [HowenXu](https://github.com/HowenXu) and merged upstream. See [Relationship to upstream](../README.md#relationship-to-upstream). The SnapBridge pairing protocol was reverse engineered by [gkoh/furble](https://github.com/gkoh/furble); device-ID recovery lives in [snapbridge-id-extractor](https://github.com/HowenXu/snapbridge-id-extractor).

## Features

- Pairs new cameras with a guided flow and reconnects to saved ones, including a preferred camera at startup.
- Recovers the SnapBridge device identity from an existing pairing, so you can switch between SnapBridge and this app without deleting anything.
- Sends real GPS and network location to the camera at a chosen cadence and accuracy limit.
- Runs as a low-power foreground service. Location pauses in the background when no camera is connected, and the latest fix is sent once a camera connects.
- Keeps a low-power BLE watcher in the background: a short fast scan after activity, then a slower scan.
- Shows a live map on Home and in a full-screen view, with keyless sources for mainland China and the rest of the world.
- Syncs the phone clock on connect and shows camera model, battery and serial number when the camera reports them.
- Detects a powered-on camera that has gone to sleep and waits for a half-press or **Wake camera** instead of waking it on its own.
- Uses Material 3 Expressive Compose, light/dark/dynamic colour and Chinese/English UI.

## Compatibility

Latest release: 1.2.1. Version history: [CHANGELOG.md](../CHANGELOG.md).

Tested with a Nikon Z7 II and Z30. It should work with any Z camera that supports SnapBridge smart-device mode over Bluetooth; only Bluetooth mode is implemented. Phones tested: Huawei Mate 40 Pro, Huawei MatePad Pro 10.8 and an Android 17 (API 37) device. Minimum Android 13 (API 33), target Android 17 (API 37).

## Install

Download `nsg.apk` from [Releases](https://github.com/Chilfish/nsg/releases) and install it.

On first launch, grant:

- Location permission, used for GPS.
- Bluetooth permission, used to connect to the camera.
- Notification permission, needed by the foreground service.
- Battery-optimisation exemption. On Chinese ROMs, also add the app to the autostart/background whitelist.

## Pair a camera

### Camera already used with SnapBridge

This is the common case.

1. Open the app and tap **Pair a camera**.
2. Put the camera in pairing mode: **Connect to smart device → Pairing (Bluetooth) → Start pairing**.
3. Pick the camera from the list.
4. If the camera already has a SnapBridge pairing record, the app recovers or adopts the device ID automatically. Progress is shown on the Pair screen.
5. When it finishes, the app connects and the status becomes **Connected**.

After that, use **Connect** on Home for normal connections. Switching back to SnapBridge does not require deleting anything.

### New camera

Tap **Pair a camera**, select the camera, and confirm the system Bluetooth pairing dialog.

## Use

Once the status is **Connected**, the camera LCD shows the GPS indicator or coordinates. Photos taken then should contain location data in EXIF.

Home shows the connection state and one location status line in the hero card. Below it are tiles for the camera clock, battery and location cadence, then recent activity and camera facts. Serial number, pairing details, full location facts and **Send now** live in **Camera details**. **Sync clock & location** pushes the time and current location right away.

Tap the Home map card to open the full-screen map. The map shows the current fix, has a recentre button, and labels offline or unavailable map data; numeric coordinates stay WGS-84.

Leave the app in the background and the foreground service keeps the camera connection alive. While a camera is connected, it keeps sending location at the chosen cadence.

Location is acquired only while **Use GPS** is on and the app is open or a camera session is active (connected, connecting, reconnecting or bonding). In the background with no camera session, location pauses, Home shows **Paused until a camera connects**, and the notification shows the camera/watcher state. A camera that powers on resumes location during the connection attempt. **Use GPS** turned on in the background without a camera stays paused until the app returns to the foreground or a camera connects.

Every new connection, **Sync clock & location** and **Send now** send the latest known fix. Continuous updates still require a fresh fix within **Sending accuracy**; fixes without altitude are sent at sea level.

When a powered-on camera is asleep, Home shows **Camera asleep** and offers **Wake camera**. The app does not wake it on its own; half-pressing the shutter also wakes it and reconnects.

## Settings

Settings opens on a hub of four groups. Each row shows a live summary and opens a focused subpage; the back button or system back returns to the hub first.

**Camera**
- **Cameras**: connect now, preferred camera, camera details, recover controller ID from SnapBridge, connect with a saved controller ID, remove pairing data, add or forget a camera.
- **Connection & sync**: **Connect automatically** and **Set camera clock**.

**Location**
- **Location**: **Use GPS**, **Location updates** (Power saver, Balanced, Realtime) and **Sending accuracy** (10 to 100 m).
- **Map**: **Show map preview** and **Map source** (OpenFreeMap, AMap, Google).

**App**
- **Background & permissions**: background running, location access and notification status.
- **Advanced**: controller name, controller ID and the event log.

**About**
- **About this app**: version, source links, update check and open source licences.

Power saver sends on connect and every 5 minutes; Balanced about every minute or when you move; Realtime every 15 seconds while moving. **Sending accuracy** skips fixes with a larger horizontal error.

**Map source** defaults to AMap in mainland China and OpenFreeMap elsewhere; a manual choice is saved. Turning off **Show map preview** also hides the full-screen map.

Turning **Use GPS** off stops location without disconnecting the camera.

## Network use

The app uses the network in two places: map data for the live map, and the manual update check in **About → Updates**. Location updates to the camera use Bluetooth only.

The map is rendered by MapLibre Native (BSD-2-Clause). It is listed with the other third-party licences in **About → Open source licences**.

### Map traffic

While the Home map preview or the full-screen map is visible, the app requests data from the selected source:

| Map source | Hosts | Requests |
| --- | --- | --- |
| OpenFreeMap | `tiles.openfreemap.org` | Style JSON, vector tiles, raster layers from the style, fonts/glyphs and sprites |
| AMap | `wprd01.is.autonavi.com` to `wprd04.is.autonavi.com` | Raster tiles; the URL carries tile `x`, `y`, `z` and fixed style parameters |
| Google | `mt0.google.com` to `mt3.google.com` | Raster tiles; the URL carries tile `x`, `y`, `z` and a fixed layer parameter |

Tile requests carry the tile coordinates (`x`, `y`, `z`) of the viewed area and fixed source parameters. Because the map centres on the current fix, those coordinates reveal roughly where the phone is. The app adds no account, device or location identifier, and the marker is drawn locally; the map server only sees the viewed tile area and the phone's IP address.

When AMap is selected, the marker and camera use a GCJ-02 copy of the fix for display only. The Nikon GEO payload and the numeric coordinates on screen stay WGS-84.

Each source shows its attribution on the map: `© OpenFreeMap © OpenStreetMap contributors`, `© AMap (AutoNavi)` or `© Google`. The AMap and Google endpoints are the vendors' public keyless tile CDNs, not official SDK services. They need no API key or account, and their availability and terms can change.

To turn map traffic off, open **Settings → Location → Map** and turn off **Show map preview**. The Home map card and expand button disappear, the full-screen map cannot be opened, and the app sends no map requests.

### Manual updates

**About → Updates → Check** is the only update path and runs only when tapped; nothing checks on launch or in the background. It requests `releases/latest/download/update-manifest.json` from `github.com` (no GitHub API). When a newer version is offered, **Download** fetches the APK from the manifest through the system DownloadManager, checks its `sha256` and hands it to the system installer. The request sends `User-Agent: NSG-Android` and no account or device identifier.

## Known issues

- Do not clear SnapBridge's data or reinstall it. It generates a new identity and you will need to run the recovery again.
- The Nikon camera LCD sometimes renders fractional minutes incorrectly, for example `51.002'` as `51.2'`. The EXIF value is still correct.
- Only Bluetooth smart-device mode is supported; Wi-Fi-only cameras are out of scope.
- Some Chinese ROMs kill background services aggressively. Battery and autostart settings matter more than the app's own options on those phones.

## Build

Local release builds are unsigned by default, so a clean checkout builds without a keystore:

```bash
cd android
./gradlew assembleRelease
```

The output is `app/build/outputs/apk/release/app-release-unsigned.apk`. Release builds are minified with R8, use MapLibre's OpenGL ES backend, and include `arm64-v8a` and `armeabi-v7a` only; debug builds keep all ABIs for emulators.

Run the unit tests, lint and debug build with:

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Compose previews for the main screens live in `app/src/main/java/info/skyblond/nsp/ui/Previews.kt`. The end-to-end UI flow tests are in `app/src/androidTest/java/info/skyblond/nsp/NikonAppFlowTest.kt` and run on a connected device or emulator with `./gradlew :app:connectedDebugAndroidTest`.

The debug build uses the `info.skyblond.nsp.dev` application ID so it can be installed next to a release build. Do not run both builds at the same time on the same phone: both foreground services scan and reconnect for the same camera.

Pushing a `v*` tag builds, signs and uploads a signed `nsg.apk` plus `update-manifest.json` and opens a **draft** GitHub Release. The maintainer writes the notes and publishes it with the `gh` CLI; see [`doc/release.md`](../doc/release.md). The workflow needs these repository secrets:

| Secret | Meaning |
| --- | --- |
| `KEYSTORE_BASE64` | Base64 of the release keystore |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Key alias |
| `KEY_PASSWORD` | Key password |

## Documentation

- [Android 17 pairing and BLE reliability notes](../doc/android17-pairing-notes.md)
- [Camera standby wake and BLE availability notes](../doc/android-standby-wake.md)
- [Nikon Z Bluetooth smart-mode protocol](../doc/nikon-z-gps.md)
- [UI design guidelines](../doc/ui-design/README.md)

See [CONTRIBUTORS.md](../CONTRIBUTORS.md) for contributors. The project is licensed under the terms in the repository root.
