# Android 17 Changes, Pairing Reliability and BLE Fixes — Investigation Notes

> Notes from an audit of the `android/` app (January 2027): Android 17 (API 37) adaptation,
> pairing-flow troubleshooting, and the fixes that followed.
> The protocol itself is documented in [`nikon-z-gps.md`](nikon-z-gps.md); the Android PoC
> architecture is in [`android-poc.md`](android-poc.md); the standby-wake investigation is in
> [`android-standby-wake.md`](android-standby-wake.md).
> Test setup: a phone running Android 17 (API 37) and a Nikon Z30 camera in Bluetooth
> smart-device pairing mode.

## 1. Background and Method

Three goals:

1. Audit the Android app against the Z-series findings (BLE advertisements, wireless entry
   points, hardware notes).
2. Adapt to Android 17 (API 37) behavior changes so pairing/connecting is more robust.
3. Fix the pairing stalls reproduced on real hardware.

Diagnostics used on the device (all reproducible):

```sh
adb -s <serial> logcat -d -v time -s CameraBleManager NikonPairingSession CameraConnectionService
adb -s <serial> shell dumpsys bluetooth_manager | grep -A30 'Bonded devices'
adb -s <serial> shell dumpsys activity broadcasts history   # check whether a broadcast was skipped
adb -s <serial> shell dumpsys activity broadcasts | grep -B2 -A6 <package>   # dynamic receivers
adb -s <serial> shell dumpsys package <pkg> | grep -E 'targetSdk|runtime permissions'
```

---

## 2. Android 17 (API 37) Behavior Changes and Adaptations

| Change | Impact | Adaptation |
|---|---|---|
| `ACCESS_LOCAL_NETWORK` runtime permission (part of the `NEARBY_DEVICES` group; guards GATT, Bluetooth discovery and other local network access) | With `targetSdk >= 37` Bluetooth is blocked until it is granted; devices upgraded from an older OS may get a separate prompt | Declared in the manifest; `PermissionHandler.runtimeForSdk` adds it when `sdk >= 37`; the grant callback re-checks `RequiredPermissions.allGranted` instead of trusting the result map. The project now compiles against API 37 (minor API level 2) and still references the permission as a string constant |
| Large screens ignore orientation / size restrictions | Rotation can recreate the Activity and tear down the connection | `MainActivity` declares `configChanges` (orientation/screenSize/screenLayout/smallestScreenSize/density/keyboard/keyboardHidden/navigation) |
| Autonomous re-pairing for bonded peripherals: the system may silently repair a lost bond; on failure it sends `ACTION_KEY_MISSING` (API 36+) | A lost bond may come back by itself, or need a manual re-pair | The receiver also listens for `ACTION_KEY_MISSING` (`RECEIVER_NOT_EXPORTED`) and logs it |
| Protected broadcasts are no longer delivered to dynamically registered receivers in background processes (Android 15+, see §4.1) | `ACTION_BOND_STATE_CHANGED` never arrives, so the pairing flow hangs | Poll `device.bondState` instead (§4.2) |
| The `Looper` overload of `requestLocationUpdates` is deprecated since API 30 | Location updates may stop arriving on new releases | API 30+ uses the `Executor` overload (`ContextCompat.getMainExecutor`); older branches kept |
| `minSdk` raised from 24 to 33; `targetSdk` from 36 to 37 | Android 13+ only, which matches the Bluetooth APIs the app already uses | `android/app/build.gradle.kts` changed; API < 33 branches simplified |
| Debug and release builds clashing | Installing one replaces the other and they share data | Debug build type adds `applicationIdSuffix = ".dev"` and `versionNameSuffix = "-dev"` |

---

## 3. Audit Findings (Fixed)

### 3.1 GATT operation serialization (`CameraBleManager.kt`)

Android allows only one in-flight GATT operation per connection. The old code let CCCD,
PAIR, ID and GEO writes overlap, and did not retry failures. Rewritten to:

- a FIFO queue with a single `inFlight` slot; every write (CCCD, PAIR, ID, GEO) goes through it;
- `attempt()` returns a `BluetoothStatusCodes` value; non-`SUCCESS` results are retried up to
  three times before `BleEvent.WriteDone(..., GATT_FAILURE)` is reported;
- service discovery has a 6 s watchdog and one retry, then the GATT client is closed;
- a bug where `enqueueDescriptor()` queued the CCCD write without calling `drainQueue()`
  (so the subscription never completed) was fixed by draining right after enqueueing.

### 3.2 Pairing state machine timeouts and cleanup (`NikonPairingSession.kt`)

- 8 s timeouts: no stage 2 after the stage 1 write was accepted; no stage 4 after stage 3;
  the ID write is retried once on failure;
- a CCCD subscription failure reconnects and resubscribes (`MAX_DISCOVERY_RETRIES = 2`);
- `teardownActiveSession()` clears callbacks, timers and the GATT client before every new
  user-initiated operation so stale callbacks cannot interleave;
- if Bluetooth is off the session reports `error_bluetooth_off` instead of waiting;
- discovered cameras are de-duplicated by name (the camera's BLE address is random);
  a scan with no results after 15 s tells the user to put the camera in pairing mode.

### 3.3 Forced re-pairing and stale records

- New `resetPairing()`: cancels jobs, removes the system bond (via reflection on the hidden
  `BluetoothDevice.removeBond()`), clears the saved camera and fixed device ID, returns to Idle.
  The UI exposes a "Reset pairing" button, also enabled in the error state.
- "Pair new camera" tears down any old session first and clears the discovered list, so old
  records no longer linger.
- If the camera already holds a pairing record (it advertises the device ID it expects, e.g.
  from SnapBridge), the app adopts or auto-extracts that identity instead of asking the user
  to delete records.

### 3.4 Fixed device ID connect

- When a manual fixed device ID is configured, the empty saved-cameras dialog offers
  "Connect with fixed ID" for a one-off test: nothing is saved and no system bond is created.

### 3.5 Controller name tied to the adapter address

`ensureSpoofName()` records the `BluetoothAdapter.address` the generated controller name
(`Android_<model>_<random>`) belongs to; if the adapter address changes, a new name is
generated so the camera is not left pointing at an orphaned bond.

---

## 4. Why Pairing Hung: Two Root Causes

### 4.1 Root cause 1: `ACTION_BOND_STATE_CHANGED` dropped for a background process

Log from a fresh pairing where both the camera and the phone confirmed the passkey:

```
14:57:29.184 NikonPairingSession: Target camera found via classic discovery, creating bond
14:57:29.189 NikonPairingSession: createBond() from discovery returned true
14:57:32.084 BluetoothBondStateMachine: ACTION_PAIRING_REQUEST device=<camera> variant=2 pairingAlgo=3
14:57:35.385 bt_btif_dm: device=<camera>, success=true   -> BT_BOND_STATE_BONDED
14:57:35.652 BluetoothBondStateMachine: ACTION_BOND_STATE_CHANGED <camera> BOND_BONDING => BOND_BONDED
```

After that the app logged nothing more — 20 s later it reported "pairing request not
confirmed", and the camera kept waiting for the connection.

`dumpsys activity broadcasts history` shows that `BOND_STATE_CHANGED` was delivered to the
system, SystemUI, the OEM Bluetooth app, GMS, etc. (`terminalCount=24`), but **not** to the
app, even though the app's dynamic `ReceiverList` was registered.

- The system pairing dialog (`com.android.settings/.bluetooth.BluetoothPairingDialog`) is in
  front while the user confirms, so the app process is no longer foreground.
- Since Android 15, protected broadcasts are skipped for registered receivers in
  non-foreground processes. `BOND_STATE_CHANGED` requires `BLUETOOTH_CONNECT`, which is not a
  signature-only permission (`isSignaturePerm` is false), so it gets no exemption.

Result: the app never saw `BOND_BONDED`, `isAwaitingBond` stayed true, the timeout fired, and
the camera — whose side of the bond had succeeded — was left waiting.

### 4.2 Fix: poll the bond state

After `createBond()` returns true, `startBondPolling(device)` reads `device.bondState` every
300 ms (reading the property is not subject to broadcast delivery rules). On `BOND_BONDED` it
calls the shared `handleBondCompleted(address)` — the same path the broadcast receiver uses,
and idempotent:

```
handleBondCompleted(address)
  -> remember classicBondedAddress, stopClassicDiscovery(), reconnectAfterBonding()
```

- The broadcast path stays (it still works while in the foreground); both paths converge on
  `handleBondCompleted`.
- The poller gives up after 90 s and is cancelled with `cancelBondPolling()` by `dispose()`,
  `disconnect()`, `teardownActiveSession()` and `handleBondCompleted()`.
- The "pairing request not confirmed" timeout was widened from 20 s to 60 s (reading the
  passkey takes time).
- A bond created after removing a stale bond starts the poller too.

### 4.3 Root cause 2: "own bond" cannot be identified by the controller name

The old `findOwnBondedClassicDevice(controllerName)` only matched a system bond whose name
equalled our controller name, to separate our bond from a SnapBridge leftover on the same
camera. On real hardware the system bond list keeps showing the camera's own name:

```
<CAMERA_CLASSIC_ADDR> [ DUAL ] [0x080620] [Pairing Algorithm BR/EDR: 3] <CAMERA_BLE_NAME>
```

The camera does **not** rename itself to the controller name we wrote. So the lookup never
matched: after a disconnect or re-entering the screen the app could not recognise its own
bond and ran classic discovery again, found the BOND_BONDED device as a "stale" bond,
removed it, and re-paired — a loop.

Fix:

- `PairedCamera` gains an optional `classicAddress` field (old JSON without it still loads);
- `onBonded()` / `reconnectAfterBonding()` store `classicBondedAddress` there;
- `checkBondedAndFinish()` calls `findOwnBondedClassicDevice(camera)`, which matches the
  system bond list by `classicAddress` rather than by name;
- a BOND_BONDED classic device that is not our recorded bond is still treated as a leftover
  from another app and removed before re-pairing.

### 4.4 Other fixes

- `onBonded()` did not assign `classicBondedAddress`, so `classicBondComplete` was lost on
  the next `connectCurrentDevice()`; fixed.
- `BluetoothAdapter.address` can throw `SecurityException`; `ensureSpoofName()` guards it.
- After the handshake completes, the camera closes the GATT link with `status=19`
  (`GATT_CONN_TERMINATE_PEER_USER`). On API 33+ this arrives as `onConnectionStateChange`
  with an error status, which the session treated as a fatal Bluetooth error. It is now
  recognised as a supervision-style drop and routed through `scheduleReconnectAfterDrop()`
  (same 1 s backoff as the `Disconnected` event), so an established session keeps
  reconnecting instead of surfacing an error. Drops within 2 s of `onBonded()` are ignored as
  hand-off noise from the camera.

---

## 5. Verification

- Unit tests: `./gradlew :app:testDebugUnitTest` covers the permission sets for Android 13–17
  (`RequiredPermissionsTest`) and `classicAddress` JSON round-trip / old-format compatibility
  (`PairedCameraTest`).
- On-device: a fresh pairing runs BLE handshake → ID write → classic discovery of the camera
  by name → `createBond` → system passkey dialog → after `BOND_BONDED` the log shows
  `Bond poll: ... is BOND_BONDED` and `Bonded while waiting for classic bond; reconnecting`,
  then the handshake repeats and the session reaches Ready with the camera saved (including
  `classicAddress`).
- Debug APK install: `adb install -r app/build/outputs/apk/debug/app-debug.apk`
  (package `info.skyblond.nsp.dev`).

## 6. Open Items and Caveats

| Item | Note |
|---|---|
| Camera bond name | On the Z30 the system bond list keeps the camera's own name after bonding; it is unknown whether other models rename. The code no longer depends on the name. |
| `removeBond()` | Hidden API, called via reflection; if a future Android version blocks hidden APIs this needs another approach. |
| Stale bond removal | "Pair new camera" removes a BOND_BONDED classic device that is not ours. If the phone also uses SnapBridge with that camera, that bond is removed too — an intentional trade-off. |
| OEM re-pairing logs | OEM stacks can log their own "remote initiated bonding, skip removing the bond" messages; these do not affect the flow. |
| `ACCESS_LOCAL_NETWORK` | Same `NEARBY_DEVICES` group; granted together with `BLUETOOTH_SCAN`/`CONNECT`, but requested explicitly so an upgrade prompt is handled. |
| Location | The app sends the phone's real GPS/network location; a placeholder fix is only used when the user explicitly sends before a fix is available. The foreground service requests location updates and needs `ACCESS_FINE_LOCATION`, requested separately from Bluetooth. |

---

## 7. Reinstall recovery and selective pairing-data removal

Uninstalling the app used to delete its `SharedPreferences` while the camera and the system
kept their pairing records, so the next install had to delete both sides and pair again.

- **Stable controller identity**: `ControllerIdentity` derives the 4-byte device ID (LSB
  `0x01`), nonce and SnapBridge-style controller name from `Settings.Secure.ANDROID_ID` +
  `Build.MODEL` (SHA-256). Android 8+ keeps `ANDROID_ID` stable across uninstall/reinstall
  for the same signing key and user, so a fresh install recreates the same identity.
- **Recovery scan**: when no cameras are saved and recovery was not explicitly blocked, the
  service scans for Nikon manufacturer data whose advertised device ID matches the stable
  identity, finds the matching classic Bluetooth bond, rebuilds the `PairedCamera` record and
  reconnects without re-pairing. It requires the bond to still exist; otherwise the normal
  pairing flow is used.
- **Backup**: `hasFragileUserData="true"` and explicit `sharedpref` includes in
  `backup_rules.xml` / `data_extraction_rules.xml` keep the prefs when the system offers to
  restore them.
- **Selective removal**: Settings lists the records this app actually saved (saved cameras,
  the controller name and the fixed controller ID). The user picks which ones to remove;
  selected cameras also lose their matching system Bluetooth bond. Removing the last camera
  sets `auto_recovery_blocked` so the recovery scan does not bring it back until a new pairing
  succeeds. Camera-side records are never modified.
- **Caveat**: pairings created by older builds with a random controller identity cannot be
  reconstructed after an uninstall; they need one fresh pairing (or a restored backup) before
  the stable identity applies.
