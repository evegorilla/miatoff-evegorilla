# RaceLink (Android AI box)

Signal forwarding only: receives OBDLink MX+ (Bluetooth SPP CAN/OBD) and
RaceBox Mini (BLE GPS) and serves `http://<box IP>:8765/live.txt` for the
CMU Race screen, plus the same body pushed over
`ws://<box IP>:8766/live` (v3.1.0). Status screen only — no gauges, no
home launcher (removed in v3.0; package `org.miatoff.metersbox` kept so
it installs over meters-box v2.2).


## Collector design (v1.7)

Real-car v1.6 froze badly: all 10 DBC IDs at once overflowed the adapter
buffer over Bluetooth (`BUFFER FULL`), and the diagnostic phase after every
4.5 s burst froze the gauges for seconds. v1.7:

- Short monitor bursts (~500 ms, halved adaptively on `BUFFER FULL`, min
  200 ms): `ATH1` + `ATCAF0` + `STCMM0` set once, then per burst `STFAC` +
  `STFPA <id>,7FF` for only the fast IDs (`202` rpm/speed/throttle, `0FD`
  gear — every burst) plus one rotating slow group (`078`/`079` g/brake/yaw,
  `082`/`215` steer/wheels, `09E`/`420`/`4FA` fuel/temps; `167` dropped as
  redundant with `202` throttle), then `STM`. Stopped with a single
  character, waiting for `>`, per the OBDLink FRPM. `OUT OF MEMORY` still
  retries with four grouped pattern/mask filters.
- Chunked 8 KB Bluetooth reads (byte-at-a-time could not drain the
  adapter), per-ID decode decimation (fast 30 ms, slow 80 ms), gauge flush
  every 50 ms.
- Diagnostics one task at a time every ~10 bursts (~5 s), round-robin:
  load (0104) + fuel rate, voltage (0142, status only) + stale-CAN mode-01
  fallbacks, TPMS (720/728 service 22, so ~every 15 s).
- If ~30 bursts in a row see no frames, falls back to the v1.0 mode-01
  polling loop until reconnect.
- Tire pressure channel is bar (`raw * 0.01373`); the built-in TIRES page
  shows bar × 14.5038 psi. `build.sh` patches the bundled copy of
  `meters/js/custom.js` (repo file untouched) to convert bar → psi for the
  custom pages, which read the channel as psi.
- Page loads with `?src=none`, so neither the simulator nor the poller runs;
  only `MeterData.ingest()` calls from the collector feed the gauges.
- Auto-starts when a paired OBDLink is present; reconnects every 3 s on error.
  Pair the MX+ in Android settings first (disconnect any phone OBD app).

## Signal table (channel ← CAN ID / DBC signal)

| Channel | ID | Signal (start\|len @0+) | Scale |
|---|---|---|---|
| gLong | 0x078 | Longi_Acc_Corr 7\|16 | ×0.000512295 −29.2787 G |
| brake | 0x078 | BrakePressure 39\|16 | ×0.001 −40 bar, clamped ≥0 |
| gLat | 0x079 | Lateral_Acc_Corr_maybe 7\|16 | −(×0.000512295 −29.2787) G |
| yaw | 0x079 | YawRate_Corr 31\|16 | −(×0.223437 −114.4) °/s |
| steer | 0x082 | Steering_Wheel_Absolute_Angle 23\|16 | ×0.05 −1600 ° |
| fuel | 0x09E | Fuel_Tank 47\|8 | ×0.2 L → % of 45 L |
| gear | 0x0FD | MT_Gear_Actual 19\|3 | 0=N, 1–6 (7 ignored) |
| throttle | 0x167 | APP 7\|10 | ×0.1 % |
| rpm | 0x202 | EngineRPM 7\|16 | ×0.25 |
| speed | 0x202 | VehicleSpeed 23\|16 | ×0.01 km/h |
| throttle | 0x202 | APP 39\|16 | ×0.0015625 % |
| wheel1–4 | 0x215 | WheelSpeed_1–4 7/23/39/55\|16 | ×0.01 −100 km/h (speed fallback only; no Meters channel) |
| coolant | 0x420 | CoolantTemp 7\|8 | −40 °C |
| outside | 0x420 | AmbientTemp 55\|16 | ×0.25 −3200 °C (sanity-gated) |
| iat | 0x4FA | IAT_Sensor_No1 39\|8 | −40 °C |

gLat/yaw are negated to match the Meters convention (+ = turning right),
following the CMU collector's provisional raw-sign assumption; the DBC does
not state signs.

Trip, econ and clutch (v1.2) are computed in the app: the CMU channels
(`PID_Drv1Dstnc_curr`, `Drv1AvlFuelE`, `DR_ClutchSW`) are smdb fields with
no CAN ID in the DBC/repo (the Windows exe is built from the same repo, so
it has no extra mapping). Trip integrates CAN/OBD speed (gaps > 5 s are not
integrated), persists in SharedPreferences across restarts, and resets —
together with econ — by long-pressing the 트립리셋 button in the top bar.
Econ is average L/100km since reset from fuel used, integrated from PID
015E fuel rate when supported, else estimated from MAF 0110 at AFR 14.7 /
0.745 kg/L (rough under enrichment/fuel cut); if neither PID answers, econ
is not fed. Clutch is inferred as neutral-while-moving from CAN gear +
speed; `app.js` derivedGear() returns the reported CAN gear before
consulting clutch, so it cannot break gear display (it only ambers the
gear-box border), and it is not fed at all in OBD-polling fallback.
`Clutch_Related` (0x165, 22|7) is undecoded in the DBC, so it is not used.
Still unavailable: battery SOC, slope; load and TPMS come from diagnostics
as above.

## Tests

`tests/CanDecoderTest.java` — hand-built frames for every signal above plus
Motorola byte-crossing extraction cases (29 checks):

```sh
javac -d /tmp/cantest src/org/miatoff/metersbox/CanDecoder.java tests/CanDecoderTest.java
java -cp /tmp/cantest org.miatoff.metersbox.CanDecoderTest
javac -d /tmp/triptest src/org/miatoff/metersbox/TripEcon.java tests/TripEconTest.java
java -cp /tmp/triptest org.miatoff.metersbox.TripEconTest
```

Build: `./build.sh [output.apk]` (no Gradle; same toolchain as `../bridge/`).
Not tested in a car or on an AI box yet: whether the MX+ firmware accepts
STFPA/STM as documented, actual frame rates and BUFFER FULL behaviour over
Bluetooth, DBC sign conventions (gLat/yaw/steer), gear value 7, fuel-litre
accuracy, TPMS alongside monitor bursts, and WebView scaling on the box.

## HOME menu (v1.3)

The app now starts on a 2077-style HOME screen (`HomeActivity`, also
registered for the HOME category so it can be chosen as the box's default
launcher): six angular tiles — NAVIGATION, METERS, ANDROID AUTO,
ENTERTAINMENT, COMMUNICATION, SETTINGS. Tap launches the assigned app;
long-press opens a picker of installed launchable apps (plus the internal
Meters gauges, Android Settings, or clear). Assignments persist in
SharedPreferences (`tile_pkg_<n>`); the assigned app's name shows under
each tile. Defaults: NAVIGATION -> TMap (`com.skt.tmap.ku`) if installed,
METERS -> internal gauges, ENTERTAINMENT -> YouTube if installed,
SETTINGS -> Android Settings, ANDROID AUTO / COMMUNICATION unassigned
(tap opens the picker; the box is CarPlay-fixed so an AA app may not
exist). Tapping a tile whose app is missing also opens the picker. Back
from Meters returns to HOME; the collector stops when the Meters activity
is destroyed and auto-starts again on re-entry.

## TPMS bridge (v1.6)

While the collector runs (Meters screen), the app serves
`http://<box IP>:8765/live.txt` for the CMU collector — the same endpoint
the separate `../bridge/` app provided, so that app is no longer needed.
The status bar shows the bridge address; if port 8765 is already in use
(e.g. the old bridge app is still running) the gauges keep working and
only the bridge feed is unavailable.

Format: `TireP1-4` / `TireT1-4` lines with `LiveSeq` last, updated after
each TPMS diagnostic poll. **TireP is in bar** (`raw * 0.01373`), matching
the Meters channel's canonical unit; the CMU built-in TIRES page converts
bar × 14.5038 to psi. The old bridge v1.3 served psi instead, which made
the CMU page show ~493 psi — do not reintroduce that.

## v2.1 real-car fixes (2026-12-26)

- **AVG FUEL in km/L:** `build.sh` bundles a Korea units car profile
  (and patches the custom-pages default), so the INFO tile no longer
  falls back to L/100km.
- **G-FORCE response:** CAN G frames (`078`/`079`) are fast IDs now
  (every burst, 30 ms decimation) instead of one slow-group burst in
  three. `GForce.java` learns a stationary zero offset before the car
  first moves (capped at 0.25 G) and falls back to speed-derivative
  gLong / speed×yaw gLat when the CAN G frames are stale for over
  2 s. The status line shows the live `G lat/long` values.
- **Fuel level:** `FuelLevel.java` publishes a 5-minute average
  (first sample immediate; a sustained jump of 8+ points publishes
  after 60 s, e.g. refuelling) instead of the sloshing raw level.
- Tests: `tests/FuelLevelGForceTest.java` covers both helpers.

## v3.1.0: WebSocket push + auto-start

- Pure-Java RFC 6455 WebSocket server (`LiveWebSocketServer.java`, no
  libraries) on `ws://<box IP>:8766/live`. Text frames carry the same
  `key=value` body as `live.txt`; OBD/CAN channels now appear as
  `obd_*` lines (`obd_rpm`, `obd_speed_kmh`, `obd_throttle_pct`,
  `obd_gear`, `obd_steer_deg`, `obd_brake_bar`, `obd_glat`,
  `obd_glong`, `obd_yaw_dps`, `obd_coolant_c`, `obd_voltage_v`, …)
  before `LiveSeq`, on both transports — existing Tire/gps/racebox
  lines and LiveSeq-last are unchanged, and HTTP `:8765/live.txt`
  stays for the CMU. A fresh snapshot is sent on connect; updates are
  pushed on every RaceBox sample (25 Hz, the old ~5 Hz live.txt
  throttle is gone), every OBD flush and every TPMS poll, coalesced
  to at most 60 pushes/s (latest wins). Multiple clients, ping/pong,
  close echo, masked client frames enforced. The 전송 card shows the
  `ws://` address and connected client count.
- Auto-start toggle on the status screen (SharedPreferences
  `autoStart`, default ON as app launch already auto-started): ON
  starts the collector on `BOOT_COMPLETED` (last-used device, else a
  bonded OBDLink) and on app launch. Android 12+ may refuse the
  foreground-service start from the boot broadcast; the receiver then
  falls back to opening the app. Not verified on a real box yet.
- Tests: `tests/WebSocketServerTest.java` (RFC examples + live session
  over pipes); `BridgeFormatTest` covers the `obd_*` lines.
