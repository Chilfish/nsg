# nsg Android remote

English | [中文](README.zh-CN.md)

The Android app turns a spare phone into a GPS source for Nikon Z cameras. It connects over Bluetooth smart-device mode and continuously writes location data into the camera, so photos come out geotagged.

This is the Android part of [hurui200320/nsg](https://github.com/hurui200320/nsg). The SnapBridge pairing protocol was reverse engineered by [gkoh/furble](https://github.com/gkoh/furble). The device-ID recovery algorithm lives in [snapbridge-id-extractor](https://github.com/HowenXu/snapbridge-id-extractor).

## Status

The app works and is used regularly. The current version is 1.1.0.

It has been tested on a Nikon Z7 II and a Nikon Z30. In theory it should work with any Z camera that supports SnapBridge smart-device mode over Bluetooth. Only Bluetooth mode is implemented, so Z-mount mirrorless cameras and the last generation of DSLRs with Bluetooth are supported.

Phones tested so far: Huawei Mate 40 Pro, Huawei MatePad Pro 10.8, and an Android 17 (API 37) device. The minimum Android version is Android 13 (API 33); the app targets Android 17 (API 37).

## What it does

- Pairs a new camera with a guided flow and lists nearby cameras.
- Connects to saved cameras, including a preferred camera at startup, and reconnects when the camera is switched on.
- Recovers the SnapBridge device identity from an existing pairing, so you can switch between SnapBridge and this app without deleting the pairing record.
- Injects real GPS and network location into the camera, with a user-selected update cadence (Power saver, Balanced, Realtime).
- Tracks location with a persisted **Use GPS** switch: fixes are only acquired while the app is in the foreground or a camera session is active or actively connecting. In the background with no camera session, location updates pause to save battery, and the latest fix is cached and written once a camera connects.
- Shows a live location map on Home (preview card, expandable to full screen) with keyless map sources: OpenFreeMap vector tiles globally, AMap raster tiles in mainland China (GCJ-02 display conversion only), and Google raster tiles elsewhere; the source can be changed in Settings and is remembered.
- Syncs the phone clock to the camera's `TIME` characteristic on connect (UTC timestamp plus timezone offsets).
- Keeps a foreground service alive in the background with an adaptive BLE watcher: a short fast scan window after activity, then a low-power scan for standby.
- Detects a powered-on camera that has gone to sleep (screen off, Bluetooth still advertising) and stays passive: it keeps a low-power watcher and connects only when the camera wakes (half-press) or the user taps **Wake camera**; opening the app does not wake the camera.
- Uses a Material 3 Expressive Compose UI with a Home screen (status, location, recent activity, camera details), a Pair flow, Settings, a camera details sheet, light/dark/dynamic colour, and Chinese/English localization.
- Shows camera model, battery level and serial number when the camera exposes them; tests and Compose previews use mock data.

## Documentation

- [Android 17 pairing and BLE reliability notes](../doc/android17-pairing-notes.md)
- [Camera standby wake and BLE availability notes](../doc/android-standby-wake.md)
- [Nikon Z Bluetooth smart-mode protocol](../doc/nikon-z-gps.md)
- [UI design guidelines](../doc/ui-design/README.md)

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

Once the status is **Connected**, the camera LCD shows the GPS indicator or coordinates. Photos taken at that point should contain location data in EXIF.

The Home screen centres on a hero card with the connection state and, while connected, the live location status. Below it, tiles summarise the camera clock, battery and location-update cadence (or auto-connect, clock and last shared time while disconnected), followed by recent activity and the camera facts. Serial number and pairing details live in the **Camera details** sheet. **Sync clock & location** pushes both immediately; **Camera details** opens the camera info sheet and pairing reset.

You can leave the app in the background. The foreground service keeps the connection alive and, while a camera is connected, continues sending location updates at the cadence chosen in Settings. Location acquisition runs only while **Use GPS** is on and either the app is open in the foreground or a camera session is active (connected) or actively connecting (Connecting, Reconnecting, Bonding). In the background with no camera session—camera off, asleep, or simply waiting—location updates and the keep-alive send loop are paused, and the notification shows the camera/watcher status instead of GPS-only text. A camera that powers on in the background resumes acquisition during the connection attempt; returning to the foreground also resumes it, and while locating without a camera the notification shows GPS-only status with a **Turn off GPS** action. Turning **Use GPS** off stops acquisition everywhere; turning it on in the background without a camera stays paused until the app comes to the foreground or a camera connects. When the camera is powered on but asleep, Home shows **Camera asleep** and offers **Wake camera**; the app does not wake a sleeping camera on its own, and half-pressing the shutter also wakes it and reconnects automatically.

## Settings

Open **Settings** from the Home screen. The important options are:

- **Connection & sync**: **Connect automatically** (reconnect when the camera is switched on), **Set camera clock** (write the `TIME` characteristic on connect), and **Use GPS** (acquire location only while the app is open or a camera is connected; pauses in the background with no camera; turning it off does not affect the camera connection).
- **Location updates**: **Power saver** (on connect, then every 5 minutes), **Balanced** (about every minute, or when you move), and **Realtime** (every 15 seconds while moving).
- **Map**: **Show map preview** (shows the Home map card; turning it off also hides the expand button, so the full-screen map cannot be opened) and **Map source** (OpenFreeMap, AMap, or Google, with a line describing the selected source's region and coordinate system). A mainland China region defaults to AMap and other regions to OpenFreeMap; an explicit choice is saved and overrides the default.
- **Preferred camera**: the camera to use when more than one is saved.
- **Background**: battery-optimisation exemption status and a shortcut to allow background running.
- **Permissions**: location and notification access status.
- **Cameras**: connect now, make automatic / stop connecting automatically, recover controller ID from SnapBridge, connect with a saved controller ID, reset pairing, and forget a camera.
- **Advanced**: controller name shown to the camera and the controller ID (normally filled in automatically).

## Network use

The app uses the network in two places: map data for the optional live map, and the manual update check in **About → Updates**. Location updates to the camera use Bluetooth only.

The map is rendered by MapLibre Native (BSD-2-Clause). It is listed with the other third-party licences in **About → Open source licences**.

### Map traffic

While the Home map preview or the full-screen map is on screen, the app requests data from the host of the selected source:

| Map source | Hosts | Requests |
| --- | --- | --- |
| OpenFreeMap | `tiles.openfreemap.org` | Style JSON, vector tiles, raster layers from the style, fonts/glyphs and sprites |
| AMap | `wprd01.is.autonavi.com` to `wprd04.is.autonavi.com` | Raster tiles; the URL carries tile `x`, `y`, `z` and fixed style parameters |
| Google | `mt0.google.com` to `mt3.google.com` | Raster tiles; the URL carries tile `x`, `y`, `z` and a fixed layer parameter |

Tile requests contain the tile coordinates (`x`, `y`, `z`) of the area being viewed and fixed source parameters. Because the map centres on the current fix, those tile coordinates reveal roughly where the phone is. The app adds no account, device or location identifier to map requests, and the marker is drawn locally: the fix is not sent to the map server beyond the tile coordinates of the area being viewed. As with any HTTP request, the server sees the phone's IP address.

When AMap is selected, the marker and map camera use a GCJ-02 copy of the fix. The conversion is display-only: the Nikon GEO payload and the numeric coordinates on screen stay WGS-84.

Each source shows its attribution on the map: `© OpenFreeMap © OpenStreetMap contributors`, `© AMap (AutoNavi)` or `© Google`.

The AMap and Google endpoints are the vendors' public keyless tile CDNs, not their official SDK services. They need no API key or account, and their availability and terms can change.

To turn map traffic off, set **Settings → Map → Show map preview** to off. The Home map card and its expand button disappear, so the full-screen map cannot be opened either, and the app sends no map requests.

### Manual updates

**About → Updates → Check** is the only update path and only runs when tapped; nothing checks for updates on launch or in the background. Check requests `releases/latest/download/update-manifest.json` from `github.com` (no GitHub API). If the manifest offers a newer version, **Download** fetches the APK URL from the manifest (a GitHub release asset) through the system DownloadManager, checks its `sha256`, and hands it to the system installer. The manifest request sends `User-Agent: NSG-Android` and no account or device identifier.


## Known issues

- Do not clear SnapBridge's data or reinstall it. It will generate a new identity and you will need to run the extraction again.
- The Nikon camera LCD sometimes renders fractional minutes incorrectly. For example, `51.002'` may appear as `51.2'`. The EXIF value written to the photo is still correct.
- Only Bluetooth smart-device mode is supported. Cameras that require Wi-Fi only are out of scope.
- Some Chinese ROMs kill background services aggressively. The battery and autostart settings matter more than the app itself on those phones.

## Build

Local release builds are unsigned by default, so any clean checkout can build without a keystore:

```bash
cd android
./gradlew assembleRelease
```

The output is `app/build/outputs/apk/release/app-release-unsigned.apk`.

Run the unit tests, lint and debug build with:

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Compose previews for the main screens live in
`app/src/main/java/info/skyblond/nsp/ui/Previews.kt`. The end-to-end UI flow tests are in
`app/src/androidTest/java/info/skyblond/nsp/NikonAppFlowTest.kt` and run on a connected
device or emulator with `./gradlew :app:connectedDebugAndroidTest`.

The debug build uses the `info.skyblond.nsp.dev` application ID so it can be installed next
to a release build. Do not run both builds at the same time on the same phone: both
foreground services scan and reconnect for the same camera.

The release workflow builds, signs, verifies, and uploads a signed `nsg.apk` plus an
`update-manifest.json` asset when a `v*` tag is pushed, and creates a **draft** GitHub Release;
the maintainer writes the release notes and publishes it with the `gh` CLI. The full process is
in [`doc/release.md`](../doc/release.md).

The in-app **About → Updates → Check** action is manual: it reads
`releases/latest/download/update-manifest.json`, shows the release notes when a newer version
exists, downloads the APK (checked against `sha256`) and hands it to the system installer.
The workflow needs these repository secrets:

| Secret | Meaning |
| --- | --- |
| `KEYSTORE_BASE64` | Base64 of the release keystore |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Key alias |
| `KEY_PASSWORD` | Key password |

The project is licensed under the terms in the repository root. See [CONTRIBUTORS.md](../CONTRIBUTORS.md) for contributors.
