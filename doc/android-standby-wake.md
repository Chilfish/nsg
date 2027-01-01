# Android Camera Standby Wake and BLE Availability — Investigation Notes

> Notes from investigating why a Nikon Z camera still reacts to Bluetooth while it is
> powered on but asleep (screen off), and how the Android app uses that behavior without
> draining the camera battery. See [`nikon-z-gps.md`](nikon-z-gps.md) for the protocol and
> [`android17-pairing-notes.md`](android17-pairing-notes.md) for the pairing reliability work.

## 1. Summary

A camera that is **powered on but in standby** keeps advertising over BLE and can be woken
by a BLE connection. The screen stays off, but the lens/aperture may actuate. The camera
then drops the first link before GATT is usable and accepts a fast reconnect to the now-awake
camera.

The app uses this in two ways:

- It watches the camera's standardised BLE advertisement state byte passively. An awake
  advertisement (half-press / power on, `state=0x1E`) reconnects immediately.
- A sleeping advertisement (`state=0x1F`) is only shown as **Camera asleep** and kept in a
  low-power watcher. The app does **not** start a wake on its own. The user can still tap
  **Wake camera**; that explicit action performs the wake-probe retry chain and then
  connects. A camera that keeps falling asleep is never woken repeatedly by background logic.

## 2. Observed Camera Behavior

### 2.1 Advertisement state byte

Nikon reconnect advertisements carry 7 bytes of manufacturer data:

| Byte | Field | Notes |
|---|---|---|
| 0–1 | `companyID` | `0x0399` (Nikon), little-endian |
| 2–5 | `device` | Expected 4-byte device ID, little-endian |
| 6 | `state` | `0x1E` awake, `0x1F` powered-on standby |

Values other than `0x1E`/`0x1F` have not been confirmed. The app treats unknown values as
awake (`null` in `BleHelpers.extractCameraStandby`) and connects normally, which is the
conservative choice: a missed wake is worse than an extra connection attempt.

### 2.2 What happens on a wake connection

From logs captured on the test device (Nikon Z30, Android 17):

```text
16:43:14.057  standby advertisement (...1f), rssi ...
              connect starts
              connect completes after ~2.45 s
              status=19 (GATT_CONN_TERMINATE_PEER_USER) ~1.2 s later,
              before GATT services were discovered
16:43:19.843  awake advertisement (...1e)
              connect completes in ~0.07 s
              handshake / TIME / GEO succeed, state = Ready
```

The first connection is a **wake probe**: it makes the camera wake up, then the camera
closes the link before the app can use GATT. The next connection to the awake camera is
fast and completes the normal handshake.

The camera also returns to standby after roughly one to two minutes of inactivity while
connected. Before this change, the app's watcher reconnected on every advertisement, which
woke the camera again and again:

```text
16:36:52 -> 16:37:03
16:38:58 -> 16:39:11
16:41:05 -> 16:41:15
16:43:11 -> 16:43:22
```

That produced repeated lens/aperture noise and camera battery drain even when nobody was
using the camera.

### 2.3 Nikon camera setting

Nikon's **Send while off** setting (Network > Bluetooth on the camera) controls whether the
camera may communicate with a smart device while it is off or in standby. With it enabled,
the behavior above is available; third-party relays also advertise "sleep standby &
auto-wake" using the same mechanism.

## 3. App Implementation

### 3.1 Detection

- `BleHelpers.extractCameraStandby()` reads byte 4 of the manufacturer data after the
  company ID (raw byte 6) and maps `0x1E`/`0x1F` to awake/standby.
- `CameraAvailabilityScanner` passes the parsed standby flag to the service callback and
  keeps scanning when the service decides not to connect.
- `ConnectionState.Standby` represents "powered on, asleep, waiting for the user".
- The Home screen and notification show **Camera asleep**, and the primary button becomes
  **Wake camera**.

### 3.2 Passive standby (no automatic wake)

`CameraConnectionService` never starts a wake when it sees a standby advertisement
(`state=0x1F`): the camera is shown in `Standby`, the watcher stays in low-power scan mode,
and no connection attempt is made. A half-press (`state=0x1E`) or an explicit **Wake camera**
action is required. Opening the app or changing auto-connect settings only refreshes the
passive watcher; it no longer resets a wake window or starts an auto wake. `markUserActivity()`
is kept only to mark a manual connect so the one-off wake-probe retry chain is allowed to
finish.

### 3.3 Wake-probe retry

When a reconnect to a standby camera drops before GATT services are discovered
(`status=19` or a `Disconnected` event while `!gattReadyForAttempt`), `NikonPairingSession`
calls `Host.onStandbyWakeProbe()`. The service:

- marks `pendingWake = true`;
- retries the watcher after `STANDBY_WAKE_RETRY_MS` (1 second) instead of the normal 2 second
  handshake retry;
- allows at most `MAX_WAKE_PROBE_RETRIES` (2) probe retries for a passive attempt, and
  permits the short retry chain after a manual **Wake camera** action before stopping and
  waiting for a real wake.

When the retry reaches `Ready`, the app shows "Camera woken over Bluetooth (screen stays
off)" and clears the probe budget only for a manual wake, so a camera that keeps falling
asleep cannot loop forever.

### 3.4 Power-aware watcher

`CameraAvailabilityScanner` uses `SCAN_MODE_BALANCED` for a short hot window (2 minutes)
after activity or a lost connection, then downgrades to `SCAN_MODE_LOW_POWER` for standby.
While connected the watcher is stopped. Repeated standby advertisements are throttled to one
notice every 10 seconds to keep logs and UI updates quiet.

## 4. UX Rules

| Situation | Behavior |
|---|---|
| Camera switched on / half-press (awake advertisement) | Connect immediately; no wake budget involved |
| Camera asleep (standby advertisement) | Show **Camera asleep**; keep low-power scan; do not wake |
| Camera still asleep | Stay in **Standby**; no background wake loop |
| User opens the app | Keep passive watcher; do not wake a sleeping camera |
| User taps **Wake camera** | Explicit manual connect flow; wakes the camera and retries the probe chain |
| Camera powered off | No advertisement; stay in **Waiting for camera** |

## 5. Verification

- Unit tests cover the advertisement state parser (`BleHelpersTest.parsesAwakeAndStandbyAdvertisementStates`)
  and the UTC timestamp encoding used by the GPS payload (`GeoPayloadGeneratorTest`).
- On-device logs show the expected sequence for a manual wake: standby advertisement ->
  explicit **Wake camera** -> wake probe -> `status=19` before GATT -> 1 second retry ->
  awake advertisement -> fast connection -> Ready.
- Passive standby was verified by watching the sleep timestamps: while the camera keeps
  advertising `state=0x1F`, the app stays in `Standby` and makes no connection attempt until
  a half-press or the user taps **Wake camera**.

## 6. Caveats

- Do not run the debug (`info.skyblond.nsp.dev`) and release (`info.skyblond.nsp`) builds at
  the same time on one phone. Both foreground services scan and reconnect for the same
  camera, competing for the link and making logs misleading.
- The standby/awake byte values are confirmed on the test camera only; unknown values fall
  back to the old always-connect behavior.
- If the camera powers off while the app is showing `Standby`, the UI can stay in that state
  until the next advertisement or user action; the next connection attempt or app foreground
  updates it.
