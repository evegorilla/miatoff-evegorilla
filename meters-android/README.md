# MiatOff Meters (Android AI box)

Meters gauges (`../meters/`) in a fullscreen landscape WebView, with an Android
equivalent of the CMU collector: the CMU collector reads Mazda D-Bus/smdb, so
this app listens to the HS-CAN broadcast frames via a paired OBDLink MX+
(Bluetooth SPP), decoded per `MX5ND_6thGenMazda_HSCAN.dbc` from
[CAN_DBC_6thGenMazda](https://github.com/berumiya/CAN_DBC_6thGenMazda)
by berumiya 990S labo, licensed CC-BY 4.0. Signal definitions used here are
derived from that DBC; see `CanDecoder.java` for the table in code.

## Collector design (v1.2)

- Monitor bursts (~4.5 s): `ATH1` + `ATCAF0` (raw frames — with auto
  formatting on, the adapter would eat the first data byte as a PCI byte),
  pass filters `STFPA <id>,7FF` for the IDs below after `STFAC`, `STCMM0`
  (silent, no ACKs), then `STM` (filtered monitor; `ATMA`/`STMA` would pass
  everything). Stopped with a single character, waiting for `STOPPED` + `>`,
  per the OBDLink FRPM. `BUFFER FULL` ends the burst early and the next cycle
  restarts monitoring. If adding filters returns `OUT OF MEMORY`, retries
  with four grouped pattern/mask filters (`000,700` / `160,7F8` / `200,700` /
  `400,700`); unknown IDs are ignored by the decoder.
- Between bursts: `ATCAF1` + `ATH0` + `STFA` (automatic filtering), then
  diagnostics for what CAN does not broadcast: engine load (0104), module
  voltage (0142, status line only — the Meters `battery` channel is
  state-of-charge %, not volts), TPMS from the instrument cluster (720/728,
  service 22, 2A05–2A08 pressure, 2A0A–2A0D temperature, every other burst),
  and mode-01 fallbacks for coolant/intake/fuel/ambient if their CAN frames
  have been missing for 10 s.
- If three monitor bursts in a row see no frames (filters/monitor
  unsupported, or the bus is asleep), falls back to the v1.0 mode-01 polling
  loop until reconnect. Gauges therefore freeze briefly (~0.5–1 s) every
  ~5 s during the diagnostic phase; that is the price of TPMS/load.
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
