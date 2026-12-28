# Changelog

Each release on the [Releases page](https://github.com/CeyssensHelder/MiatOff/releases) takes its notes from the section
with its version below. Everything is for the **MX-5 ND1 and ND2** with Mazda Connect on firmware **74.00.324** (the patch letter, as in 324A, does not matter) only;
the tools check the car first and change nothing they do not recognise. The Meters Designer's car setup also offers
other cars with the same head unit (from v1.0.2-rc.2 on), to fit the gauges to them. The installer was built and
tested on the MX-5; it never looks at the model, only at the firmware and the file hashes.

## v1.0.5-rc.1-ko.28

RaceLink v3.1.0: 웹소켓 전송 추가. 실기기 확인 전입니다.

- 웹소켓 서버 `ws://<기기IP>:8766/live` 추가, 최대 60회/초 push,
  RaceBox 25Hz GPS 보존. 기존 HTTP `:8765/live.txt` 유지.
- 부팅/앱 시작 자동 실행 토글(기본 ON).
- 버튼 아래 문구 "OBD·GPS 수신 → 웹소켓 → Race 화면".
- v3.0.7 위에 바로 덮어 설치할 수 있습니다.

자산: `racelink-v3.1.0.apk`, `miatoff-stick-ko24.zip` (스틱 ko.24 그대로).

RaceLink v3.1.0: WebSocket forwarding (ws://<ip>:8766/live, up to
60 pushes/s, 25Hz GPS preserved), auto-start on boot toggle, logic
caption updated. HTTP live.txt kept. Installs over v3.0.7. Not yet
verified on a real device. Stick unchanged (ko.24).

## v1.0.5-rc.1-ko.27

RaceLink v3.0.7: 가로 화면 상태 UI 정리. 실기기 확인 전입니다.

- 가로 고정, 왼쪽 3칸(OBD : 기기명 / GPS : 기기명 / 전송 : MX-5 ND),
  오른쪽 시작/중지 토글 버튼과 로직 설명.
- 트립리셋 버튼 제거. 기기명은 실제 연결 기기명으로 표시됩니다.
- 핵심 유지: OBDLink MX+ + RaceBox Mini 수신 → `:8765/live.txt` 전송.
- v3.0.1 위에 바로 덮어 설치할 수 있습니다 (같은 패키지·서명).

자산: `racelink-v3.0.7.apk` (카박스용 앱), `miatoff-stick-ko24.zip`
(스틱 변경 없음, ko.24 그대로).

RaceLink v3.0.7: landscape status UI. Left three cards
(OBD : device / GPS : device / Send : MX-5 ND), start/stop toggle on
the right with a logic caption; trip-reset button removed; device names
show the actually connected devices. Core unchanged: OBDLink MX+ +
RaceBox Mini reception forwarded as `:8765/live.txt`. Installs over
v3.0.1. Not yet verified on a real device. Stick unchanged (ko.24).

## v1.0.5-rc.1-ko.26

RaceLink v3.0.1: 미터박스 앱을 신호 전달 전용으로 정리했습니다. 실기기 확인 전입니다.

- 앱 이름 RaceLink, 아이콘 교체 (빨간 R + 링크 표시).
- 홈 런처와 게이지 WebView를 제거하고 상태 화면만 남겼습니다.
- 핵심 유지: OBDLink MX+ + RaceBox Mini 수신 → `:8765/live.txt` 전송.
- 패키지명과 서명 키가 같아 v2.2 위에 바로 덮어 설치할 수 있습니다.

자산: `racelink-v3.0.1.apk` (카박스용 앱), `miatoff-stick-ko24.zip`
(스틱 변경 없음, ko.24 그대로).

RaceLink v3.0.1: the meters-box app is now signal-forwarding only.
Renamed to RaceLink with a new icon; home launcher and gauge WebView
removed, status screen only. Core unchanged: OBDLink MX+ + RaceBox Mini
reception forwarded as `:8765/live.txt`. Same package and signing key,
installs over v2.2. Not yet verified on a real device. Stick unchanged
(ko.24).

## v1.0.5-rc.1-ko.25

meters-box v2.2: RaceBox Mini GPS 수신 추가. 실기기 확인 전입니다.

- 미터박스 앱이 OBDLink MX+와 함께 RaceBox Mini도 BLE로 받아, GPS 좌표·속도·
  헤딩·위성수·PDOP·G값을 기존 live.txt에 `gps_*`/`racebox_*` 필드로 얹어
  전송합니다. 앱 상태줄에 RaceBox 연결 상태가 표시됩니다.
- CMU 화면에 GPS를 표시하는 쪽은 아직 없습니다 (신호 전송까지만).
- v2.1 위에 바로 덮어 설치할 수 있습니다 (같은 서명 키).

자산: `miatoff-meters-box-v2.2.apk` (카박스용 앱), `miatoff-stick-ko24.zip`
(스틱 변경 없음, ko.24 그대로).

meters-box v2.2 adds RaceBox Mini reception: the box app now also connects
to a RaceBox Mini over BLE and forwards GPS position/speed/heading,
satellite count, PDOP and G values in the existing live.txt bridge as
`gps_*`/`racebox_*` fields, with connection state on the app status line.
No CMU-side GPS display yet — signal forwarding only. Installs over v2.1
(same signing key). Not yet verified with a real RaceBox. Stick unchanged
(ko.24).

## v1.0.5-rc.1-ko.24

CMU Wi-Fi AP 자동 시작 수정 (카플레이 유지). 실차 확인 전입니다.

- 무선 카플레이 AP가 먼저 떠 있으면(2026-12-27 실차: REPAIR 후 재부팅해도
  `CMU-<mac>`가 안 뜸) 콜렉터가 그 AP를 밀어내지 않고 유지합니다. 예전에는
  hostapd가 돌면 AP 시작을 건너뛰고 재시도까지 끝내서, 카플레이가 끝나도
  CMU AP가 영영 안 떴습니다. 이제 카플레이 AP가 끝날 때까지 기다렸다가
  그때 CMU AP를 시작합니다.
- 카플레이 AP 망에 붙은 브리지 박스를 찾을 수 있게, TPMS 탐색에 기본
  게이트웨이와 DHCP 리스 주소를 추가했습니다 (기존 ARP/192.168.53.20 탐색 유지).

자산: `miatoff-stick-ko24.zip` (FAT32 USB 루트에 풀어 CMU에 꽂고
Meters REPAIR/재설치). APK 변경 없음 (meters-box v2.1 그대로).

Collector fix, not yet verified in the car: when the wireless CarPlay AP
wins the hostapd race, the collector now keeps that AP instead of giving
up — it waits and starts the stock CMU AP only once the CarPlay AP ends
(before, the retry loop ended at once and CMU-<mac> never appeared).
TPMS bridge discovery also tries the default gateway and DHCP lease
addresses, so a bridge box joined to the CarPlay AP network is found
there. Stick only; the meters-box APK is unchanged (v2.1).

## v1.0.5-rc.1-ko.23

meters-box v2.1: 실차 피드백 수정 5가지.

- AVG FUEL이 km/L로 표시됩니다 (한국 단위 프로필 내장, 기존 L/100km로 떨어지던 문제 수정).
- G-FORCE 페이지 무반응 수정: CAN G 프레임을 매 버스트 읽고, 정지 상태 영점 학습과
  속도 미분/속도×요레이트 대체값으로 반응을 유지합니다. 상태줄에 실시간 G 값을 표시합니다.
- 타이어 정보(TPMS)가 안 뜨던 문제 수정: 콜렉터가 불완전 ARP 항목과 CMU AP 첫 리스
  주소(192.168.53.20)까지 탐색하고, 탐색 결과를 collector.log에 기록합니다.
- CMU Wi-Fi AP가 재부팅 후에도 자동으로 켜집니다 (콜렉터 시작 시 순정 AP 시작,
  `MO_WIFI_AP=0`으로 끌 수 있음). 스틱으로 콜렉터를 갱신한 뒤부터 적용됩니다.
- 남은 연료량 표시가 5분 평균으로만 갱신됩니다 (첫 값 즉시, 주유 같은 큰 점프는 조기 반영).

주의: APK 서명 키가 기존과 다릅니다. 박스에서 기존 앱을 삭제한 뒤 설치해야 하며,
홈 타일 배정과 트립이 초기화됩니다. 실차 확인 전입니다.

자산: `miatoff-meters-box-v2.1.apk` (카박스용 앱), `miatoff-stick-ko23.zip`
(FAT32 USB 루트에 풀어 CMU에 꽂고 Meters REPAIR/재설치).

Korean fork build (meters-box v2.1 + collector). Real-car fixes from 2026-12-26:
AVG FUEL now shows km/L in the Android box app (bundled Korea units profile;
it fell back to L/100km). G-FORCE: the CAN G frames (078/079) pass every
monitor burst instead of one burst in three, a stationary zero offset is
learned before the car first moves, and speed-derivative / speed×yaw
fallbacks keep the page responding if the CAN G frames go stale; the status
line shows the live G values. Fuel level is a 5-minute average (first sample
immediate, refuel jump early) instead of the sloshing raw value. CMU
collector: TPMS bridge discovery also tries incomplete ARP entries and the
CMU AP's usual first lease (192.168.53.20) and logs discovery state, and the
stock Wi-Fi AP is started at boot (collector start, retrying while the
driver comes up; `MO_WIFI_AP=0` opts out) so it survives reboots without the
toggle stick. Not yet verified in the car.

## v1.0.5-rc.1-ko.14

Korean fork build. Fix the Meters designer breaking on tire pages: tire signals now
have captions and simulated sample values, so tire starter cards preview and add
correctly instead of failing with a toLowerCase error.

## v1.0.5-rc.1-ko.13

Korean fork build. Meters now restores the last shown page on reload (after the reverse
camera or a phone call) instead of opening the style menu every time.

## v1.0.5-rc.1-ko.12

Korean fork build. Built-in Meters sets all get a tire page: STREET and TRACK TIRES,
CYBER TIRES, 2077 TIRES and 2077 NIGHT TIRES, each in its set's colours.
Also fixes the designer tests for the new starter page counts.

## v1.0.5-rc.1-ko.11

Korean fork build. Every custom starter style now has a tire page in its own colours
(Street/Track/Classic Analog/Minimal/Neon/Retro Digital TIRES, plus the existing 2077 TIRES),
with tire temperature small in each box corner.

## v1.0.5-rc.1-ko.10

Korean fork build. Custom starters: added 2077 INFO (Street INFO page restyled in 2077 yellow)
and 2077 G-FORCE; starter cards now show the actual page names
(2077 DRIVE / TIRES / INFO / G-FORCE).

## v1.0.5-rc.1-ko.9

Korean fork build. Fix: the 2077 telemetry (tires) starter page could not be added because the
temperature widgets overlap the pressure boxes without declared overlap exemptions.

## v1.0.5-rc.1-ko.8

Korean fork build. Custom designer gains a 2077 starter theme cloned from the built-in style (yellow on
black, red/cyan accents) with 2077 DRIVE and 2077 TIRES pages. Tire pressure (psi, red below 28) and tire
temperature are new custom signals; the TIRES page shows temperature small in each box's top-right corner.
Includes the ko.7 trip/intake fixes.

## v1.0.5-rc.1-ko.7

Korean fork build. Trip distance now converts miles to km (raw is 0.01 mile on this US car, verified
2026-12-19: 18.7 shown was miles, now 30.1 km). Intake air temperature shows one decimal like outside
temperature. Average fuel in km/L is the reciprocal of the L/100km value (6.5 L/100km = 15.4 km/L);
reinstall Meters from the PC app to apply.

## v1.0.5-rc.1-ko.6

Korean fork build. Collector now discovers the TPMS bridge automatically: last host that answered, the
phone-hotspot gateway, then ARP-table clients, so no fixed IP is needed when the phone joins the unit's own
AP. Includes miatoff-wifi-ap-stick.zip: a USB stick that toggles the stock CMU Wi-Fi access point (open AP
"CMU-<mac>", 192.168.53.1) for cars without Wi-Fi client mode; wireless CarPlay may drop while it is on.
Reinstall Meters/collector from the PC app to update the collector in the car.

## v1.0.5-rc.1-ko.5

Korean fork build. TPMS bridge fixes verified in the car (2026-12-19): BLUETOOTH_SCAN permission, three-step
RFCOMM connect fallback, and tire pressure now reported in psi (raw * 0.19914; it showed bar values before).
Note: disconnect the iPhone OBD app first, the OBDLink accepts one connection. Includes the Korea market card
from ko.4. Sensor-to-wheel mapping still unverified. Windows: if SmartScreen says it protected your PC, choose
**More info**, then **Run anyway**.

## v1.0.5-rc.1-ko.4

Korean fork build. The Meters Designer car setup now actually offers the Korea market card (it was missing from
the market list in ko.1-ko.3, so Korea could not be selected; km/L defaults apply). Includes the TPMS bridge
BLUETOOTH_SCAN permission fix from ko.3 (APK attached). Not tested in a car yet. Windows: if SmartScreen says it
protected your PC, choose **More info**, then **Run anyway**.

## v1.0.5-rc.1-ko.2

Korean fork build. Everything in v1.0.5-rc.1-ko.1, plus a TIRES page in the STREET Meters set showing tire
pressure (psi) and temperature per sensor from the CPDAY10 TPMS bridge app (`bridge/`, APK attached to the
release; OBDLink MX+ over Bluetooth, values served over the phone hotspot). The CYBERPUNK and 2077 headers now
read MIATOFF, and the 2077 header shows the release version. Sensor-to-wheel mapping and the temperature
scaling are unverified; not tested in a car yet. Windows: if SmartScreen says it protected your PC, choose
**More info**, then **Run anyway**.

## v1.0.5-rc.1-ko.1

Korean fork build of v1.0.5-rc.1 (evegorilla/miatoff-evegorilla). The PC app's guided window is translated into
Korean (`--lang ko` / `MIATOFF_LANG=ko`, auto-detected from the system language; English fallback), and README.ko.md
is included. In-car dialog text, the Meters Designer and logs stay English; tweak, installer and hash safety logic
are unchanged from v1.0.5-rc.1. Meters trip distance and average consumption scales are fixed from in-car
readings (trip raw is 10 m units, consumption raw is 0.1 L/100km units; they showed 162 km / 91.0 L/100km for
1.6 km / 9.1 L/100km). km/L is added as a consumption display unit, with a Korea market preset in the Meters
Designer car setup defaulting to it. Not tested in a car yet beyond that reading. Windows: if SmartScreen says it protected your PC, choose
**More info**, then **Run anyway**.

## v1.0.5-rc.1

Pre-release: a clock and stopwatch instrument for Meters, a no-caption choice for bigger instruments, car outline colours
for the parking sensors, and USB sticks over 32 GB. **Write the install stick again from this version** to get the new
Meters and sensor colours.

### New

- **Parking sensor car outline colours:** `MiniView/Car_sm.png` can now be tinted to match the car (`red`, `blue`,
  `grey`, `silver`, `black`, `yellow`, `orange`, `green`, alongside MZD-AIO's default `white`), with every colour's
  sha256 pinned in `SENSOR_CAR_TABLE`. **Not tested in a car yet.**
- **Clock and stopwatch instrument for Meters Designer pages** ([#60](https://github.com/CeyssensHelder/MiatOff/issues/60)):
  five styles, Modern (plain digits), Classic (analog face with hands), Sporty (seven-segment LED digits), Minimal
  (digits in a ring that fills with the seconds or minutes) and Cyberpunk (corner brackets, a magenta ghost and a
  seconds bar). The time is 24-hour or 12-hour, with optional seconds and an optional day of the week and/or day and
  month (for example `WED 09/12`). In **Stopwatch** mode, tap the instrument in the car to start or pause it and hold
  it to reset it; there is one stopwatch for all pages. In the designer, the Simulation controls start, pause and reset it.
  **Tried once in our car** (2017 EU ND1: a Modern clock and a Classic stopwatch on one page, both without caption), and
  it seemed to work; the other styles and other cars are not tried yet. The time comes from the head unit's own clock
  (`new Date()` in Opera). Pixel parity between the designer and the car renderer is tested on a PC. The date line covers the date
  part of #57; the unit's status-bar clock is not changed.

### Changed

- **No caption, bigger instrument:** *Show caption* is now in Basic, at the top of Content, for every instrument that
  has a caption: Above, Below or *No caption*, where the dial, digits, chart or clock grows into the freed space (this
  was already possible as *Caption position: hidden* under Advanced). With no caption the caption text settings are
  hidden, and a unit shown beside the caption moves beside the value instead of disappearing. Pages already saved keep
  their look.

### Fixed

- **Sticks over 32 GB** (issue #59): the app no longer refuses a USB stick for its size. A stick of any size is accepted
  when it is FAT32 on MBR with the volume as the first partition; the free-space check now counts 64 KB clusters, the
  largest FAT32 uses. Windows still only formats sticks of 32 GB or less as FAT32, so a bigger one needs another tool.
  *Not tested by us:* a stick over 32 GB in the car.

### Tested

- **In a 2017 Mazda6 (74.00.324EU; `version.ini` `74.00.324A` / `cmu150_EU`, `sm.conf`, USB `/tmp/mnt/sdb1`):**
  **Check your car** (FULL dump, check stick 1.5.0; every checked file and image matched the pinned EU ND1 stock
  hashes), the Commander knob in the check and install prompts, all five boot-trim groups (`aha` / variant `0v`) with
  the trimmed sources hidden in the Entertainment menu (`systemApp.js` variant `1v`), skipping the startup warning,
  shorter list delay, blank camera safety text (46 images), semi-transparent parking sensor graphics (44 images, white
  car from install stick 1.7.0), TouchTune 1.2.1 (touch while driving), and touch in Android Auto. Meters, the Home
  menu, and the tinted parking-sensor car outlines were not tested on it.

## v1.0.4

Everything from the three v1.0.4 release candidates in one stable release: Meters next to Kansei Link, peak markers and
an RX-7-style shift buzzer in Meters, the Commander knob on the Asian firmware, touch-free test sticks, the stick doctor
in the app, an Asia market with Mazda2 presets, and a firmware check that ignores the patch letter. **Write the check and
install sticks again from this version.** A car with Meters already on shows it as *incomplete* (the userscripts moved to
Opera's shared folder); **REPAIR** moves it over.

### New

- **Meters next to Kansei Link (install stick 1.8.0):** the userscripts are now `miatoff-*.js` in Opera's stock `userjs/`
  folder instead of a private folder, so Kansei Link and other tools that use Opera's user scripts keep working. The
  stock `fps.js` is renamed to `fps.js.miatoff-off` while Meters is on; other tools' files are never touched. Removing
  Meters next to another tool leaves what that tool needs; when it is gone too, REMOVE gives stock.
- **RX-7-style shift buzzer** (experimental, not tried in a car): a third choice in the Meters sound test, next to the
  files and the Mazda beep. A synthesised electrical buzzer at the shift point, not a recording of any car.
- **Peak hold in Meters:** dials and bars mark the session peak, tracked every frame; consumption in mpg marks the lowest
  reading.
- **Commander knob on the Asian firmware (`cmu150_ADR`):** the check and install prompts answer to the knob there too,
  with the EU mapping. Measured with the probe on a Mazda 2 (issue #31); other flavors stay on touch.
- **Stick doctor in the app:** *Back from the car? Explain what happened* reads the log and state of a returned stick and
  says in plain words what happened and what to do next. It changes nothing on the stick.
- **Touch-free test sticks** (`aa-touch-stick/commander/build_touchfree_sticks.py`) for cars with a broken screen: a
  check with no prompt, the knob test, the knob test with the opposite rotary direction, and the real check stick with the
  knob forced on.
- **Car setup: Asia market, Mazda2:** five 1.5 Skyactiv-G presets (Philippines, Singapore, Vietnam). The 2016 figures come
  from magazine and listing-site tables, not Mazda sheets, and say so; borrowed gearing and redlines are marked assumed.
  The Mazda2 card is redrawn over a 2023 side photo given by a Reddit user.

### Changed

- **Firmware check ignores the patch letter:** the installer, the dump stick and the dump checker accept `74.00.324` with
  any patch letter. Other versions are still refused.
- **The check stick's snapshot records what a knob profile needs:** firmware flavor, `jci-dialog` hash, `Virtual Keyboard`
  ID and input devices (check stick 1.5.1). The knob test no longer stops at the first unanswered prompt.
- **Launching Meters next to Kansei Link's loader**, and **Check your car** counting other tools' user scripts as
  *Available* for Meters. A MiatOff run while Kansei Link's installer is busy changes nothing.

### Tested

- Simulator (BusyBox): both install orders next to a stand-in for Kansei Link, the Meters 1.0 layout, power loss at every
  new step; dump-stick tests; the Meters Designer specs. The knob on `cmu150_ADR` is measured on a Mazda 2 only.
  **Not tested in a car:** Meters next to the real Kansei Link, the shift buzzer, peak hold, the stick doctor, the Asia
  presets, and the install stick's knob path in an Asian car.

## v1.0.4-rc.3

Pre-release: an Asia market and Mazda2 presets in the Meters Designer's car setup, a redrawn Mazda2 card, and a firmware
check that ignores the patch letter.

### New

- **Car setup: Asia market, Mazda2:** a new "Asia" market card with two 1.5 Skyactiv-G 6-speed automatic hatches, told
  apart by version. Philippines 2023: 110 PS / 141 Nm, 1,040 kg, 185/60R16 from Mazda Philippines; Singapore 2021:
  115 PS / 149 Nm, 1,082 kg, 185/65R15 or 185/60R16, with the gear ratios (3.529 to 0.594) and 4.319 final drive printed
  by Mazda Singapore. Three 2016 versions (Philippines hatch and sedan, Vietnam sedan) come from magazine and listing-site
  tables, not Mazda sheets, and say so. The Philippine and Vietnamese gearing is borrowed from Singapore and marked
  assumed, as is the redline. Not tried in a car.
- **Mazda2 card redrawn:** the car setup's Mazda2 blueprint is traced over a 2023 side photo (given to the project by a
  Reddit user) instead of the stretched CX-3 outline.

### Changed

- **Firmware check ignores the patch letter:** the installer, the dump stick and the dump checker accept `74.00.324` with
  any patch letter (324 and 324A were already reported working). Other versions are still refused.

### Tested

- The Meters Designer unit tests, the outline and custom-pages checks and the first-run browser spec. The new Asia
  presets and the redrawn Mazda2 card were not tried in a car; the 2016 figures are not from Mazda sheets.

## v1.0.4-rc.2

Pre-release: the Commander knob on the Asian firmware (`cmu150_ADR`), the peak markers in Meters, and the stick doctor in
the app. Write the check and install sticks again from this version to get the knob on `cmu150_ADR`.

### New

- **Commander knob on the Asian firmware (`cmu150_ADR`, issues #31 and #43):** the check and install prompts now answer
  to the knob on a unit whose firmware flavor is `cmu150_ADR`, with the same mapping as the EU unit. Its `jci-dialog`
  and `Virtual Keyboard` are the same as the EU unit's, and the probe on a Mazda 2 (issue #31) turned, tilted,
  pressed and went Back as expected with that mapping. Other flavors stay on touch.
- **Stick doctor in the app:** *Back from the car? Explain what happened* reads the log and state of a returned check
  or install stick and says in plain words what happened and what to do next. It changes nothing on the stick.
- **Peak hold in Meters:** dials and bars mark the session peak, and the car tracks it every frame, so a peak reached on
  another set or in the menu is kept. Consumption in mpg marks the lowest reading.
- **Touch-free test sticks** (`aa-touch-stick/commander/build_touchfree_sticks.py`): a check with no prompt, the knob
  test, the knob test with the opposite rotary direction, and the real check stick with the knob forced on. Every
  dialog closes by itself and nothing changes the unit.

### Changed

- **The check stick's snapshot records what a knob profile needs:** firmware flavor, `jci-dialog` hash, the
  `Virtual Keyboard` ID and the input devices (check stick 1.5.1).
- The knob test no longer stops at the first prompt that gets no answer, and no longer refuses another firmware.

### Tested

- Dump-stick tests and the Meters Designer specs. The knob on `cmu150_ADR` is measured with the probe on a Mazda 2; the
  install stick's knob path has not been tried in an Asian car. Peak hold and the stick doctor were not tried in a car.

## v1.0.4-rc.1

Pre-release for testing in a car: Meters next to Kansei Link, and the RX-7-style shift buzzer. **Not tested in a car yet.**
Meters can now live next to other tools that use Opera's user scripts, such as Kansei Link. Write the install stick
again from this version; a car with Meters already on shows it as *incomplete*, and **REPAIR** moves it over.

### New

- **RX-7-style shift buzzer** (experimental, not tried in a car): a third choice in the Meters sound test, next to the
  files and the Mazda beep. A loud electrical buzzer at the shift point, with no warning ticks before it. Tap the sound
  test again within 4 s to move on to it; the choice is kept. It is a synthesised sound, not a recording of any car,
  and it needs the Meters payload of this version (write the install stick again).

### Changed

- **Meters userscripts in Opera's shared folder (install stick 1.8.0):** Meters 1.0 pointed `opera.ini` at its own
  folder `userjs-miatoff/`, and Opera reads only one folder, so every other tool's scripts (Kansei Link, MZD-AIO style
  apps) stopped loading. The userscripts are now `miatoff-*.js` in the stock `userjs/` folder, the stock `fps.js` is
  renamed to `fps.js.miatoff-off` while Meters is on, and `opera.ini` gets only the two flag lines (the same bytes
  Kansei Link writes). Other tools' files are never touched.
- **REMOVE next to another tool:** while another tool still has a script in `userjs/`, removing Meters leaves those two
  lines and `fps.js` off for it; when it is gone too, Meters shows *incomplete* and REMOVE gives stock.
- **Kansei Link's installer:** a MiatOff run while it is busy changes nothing. The state file names Kansei Link and
  its version when it is installed.
- **Launching Meters next to Kansei Link's loader:** while Meters is launched, its row is the focussed one and carries
  the Drive Record event, so that loader does not open Kansei Link instead.
- **Check your car:** user scripts already on from another tool count as *Available* for Meters, and the Meters 1.0
  layout as *Installed*.

### Tested

- In the simulator only (BusyBox): both install orders next to a stand-in for Kansei Link, the Meters 1.0 layout,
  power loss at every new step. **Not tested in a car**, with or without Kansei Link.

## v1.0.3

Bug fix: the Commander knob now also works on the *Check your car* stick, not only on the install stick. Nothing
changes in what the sticks do to the car. Write the check stick again from this version to get the fix.

### Fixed

- **Commander knob in the check prompts:** the knob did nothing on the check stick, so a car with a broken
  touchscreen could not start a check. The check stick (dump 1.5.0) now carries the same helper and profile as the
  install stick: turn the knob to move the brackets across **FULL**, **SNAPSHOT** and **MORE** and on the calibration
  prompt, press it to choose, or press **Back** to cancel with nothing dumped. Same rules as the install prompts: touch
  still works, and any unit that does not match the measured EU 74.00.324A profile stays touch-only. Tested in our ND1.

## v1.0.2

The install prompts in the car now work with the Commander knob, the Meters car setup offers more cars, and the app
no longer turns away other Mazdas with the same head unit. It also has every fix from v1.0.2-rc.1 and v1.0.2-rc.2.
Update Meters from the app (*Update*, then **REPAIR** in the car) to get the Meters changes.

### New

- **Commander knob in the install prompts** (EU 74.00.324A): turn the knob to move the brackets to a button, press it
  to choose, or press **Back** to cancel. This is for a car whose touchscreen is broken: the whole installer can now
  be used without touching the screen. Touch still works on every prompt. While a prompt is open, the knob does not
  also move the Mazda screen behind it. The knob is used only when the firmware, Mazda's dialog program and the knob's
  input device match the profile measured in our ND1; on any other unit the prompts stay touch-only, as before. With
  the knob on, a prompt left alone for two minutes closes and the run ends with nothing changed. Tested in our ND1:
  a parked test stick, then an install run driven with the knob.
- **More cars in the Meters car setup** (experimental): besides the MX-5, the car setup offers the Mazda2, Mazda3,
  Mazda6, CX-3, CX-5, CX-8 and CX-9 with the original Mazda Connect, and the **Fiat / Abarth 124 Spider**, which has
  the same head unit. Each preset fills in the rev warnings, gearing, tyre size, power and weight from the maker's own
  data; values without a public source are marked *assumed* in the summary. European presets for the Mazda2, Mazda6
  and CX-3. Not tried in any of these cars; whether a car can be updated is still decided by **Check your car**.
- **Version** choice in the car setup where one engine comes in several outputs (for example the Mazda2 1.5 with 75,
  90 or 115 PS, or Fiat versus Abarth).
- **Custom warning margin:** *Turn the gauges red* has a **Custom** option, from 0 to 2000 rpm before the limiter.

### Changed

- **Other Mazdas in the app and README:** *Will this work on my car?* and the support table no longer turn away the
  other cars with the original Mazda Connect on 74.00.324A (Mazda2, Mazda3, Mazda6, CX-3, CX-5, CX-8, CX-9, Fiat /
  Abarth 124 Spider). The installer itself is unchanged: it already acted on any car whose firmware and files it
  recognises, and refuses the rest. Not tried in any of these cars.
- The car setup window has a blueprint look, with drawings of each car traced from photos at true scale. The
  *Continental Europe* market is now called *Europe*.
- All presets were checked against the sources they cite; the two whose source is no longer public are now marked
  *assumed*.
- The built-in driving simulator of the Meters page (`?src=sim`, for previews on a PC) drives with the gearing and rev
  limits of the car setup instead of always those of the ND1 1.5.

### Fixed

- **POWER page in hp, kW or lb-ft:** the chart was still numbered in PS and Nm. It now has a power axis on the left and
  a torque axis on the right, each in the chosen unit, and the legend and factory figures are converted too. With PS
  and Nm the page looks as before.
- **Commander knob turns ignored in Meters after touching the screen:** after a tap or swipe, turning the knob did
  nothing until you left Meters and opened it again (tilting and pressing still worked). Turns now keep working after
  touch.
- **"has unexpected permissions" on a unit that had other tweaks:** stock files owned by root (`775 0 0`), which other
  tools leave behind when they copy files in as root, were reported as BLOCKED. The check and the installer now accept
  that owner when the content is the known stock file; the replacement we write has the normal owner again. Any other
  mode or owner still blocks.

### Tested in a car

On our 2017 EU ND1: the Commander knob in the install prompts (a parked test stick, then an install run with the knob)
and Commander turns in Meters after touch. Not yet confirmed on the ND2 where the Meters knob problem was reported.
Not tried in a car: the POWER page in other units, the permissions fix, and the car setup for cars other than the
MX-5.

## v1.0.2-rc.2

Pre-release for testing more cars in the car setup, the Commander fix and the POWER page in other units. It also has
the permissions fix from v1.0.2-rc.1. Only the Commander fix has been tried in a car (our ND1). Update Meters from the
app (*Update*, then **REPAIR** in the car) to get the Meters changes.

### New

- **More cars in the Meters car setup** (experimental): besides the MX-5, the car setup offers the Mazda2, Mazda3,
  Mazda6, CX-3, CX-5, CX-8 and CX-9 with the original Mazda Connect, and the **Fiat / Abarth 124 Spider**, which has
  the same head unit. Each preset fills in the rev warnings, gearing, tyre size, power and weight from the maker's own
  data; values without a public source are marked *assumed* in the summary. European presets for the Mazda2, Mazda6
  and CX-3. Not tried in any of these cars; whether a car can be updated is still decided by **Check your car**.
- **Version** choice in the car setup where one engine comes in several outputs (for example the Mazda2 1.5 with 75,
  90 or 115 PS, or Fiat versus Abarth).
- **Custom warning margin:** *Turn the gauges red* has a **Custom** option, from 0 to 2000 rpm before the limiter.

### Changed

- The car setup window has a blueprint look, with drawings of each car traced from photos at true scale. The
  *Continental Europe* market is now called *Europe*.
- All presets were checked against the sources they cite; the two whose source is no longer public are now marked
  *assumed*.
- The built-in driving simulator of the Meters page (`?src=sim`, for previews on a PC) drives with the gearing and rev
  limits of the car setup instead of always those of the ND1 1.5.

### Fixed

- **POWER page in hp, kW or lb-ft:** the chart was still numbered in PS and Nm. It now has a power axis on the left and
  a torque axis on the right, each in the chosen unit, and the legend and factory figures are converted too. With PS
  and Nm the page looks as before. Not tried in a car yet.
- **Commander knob turns ignored in Meters after touching the screen:** after a tap or swipe, turning the knob did
  nothing until you left Meters and opened it again (tilting and pressing still worked). Turns now keep working after
  touch. Tested in our ND1; not yet confirmed on the ND2 where it was reported.
- **"has unexpected permissions" on a unit that had other tweaks** (from v1.0.2-rc.1): stock files owned by root
  (`775 0 0`) are accepted when the content is the known stock file.

## v1.0.2-rc.1

Pre-release for testing one fix. Not tested in a car yet.

### Fixed

- **"has unexpected permissions" on a unit that had other tweaks:** stock files whose owner was root (`775 0 0`) instead
  of the usual `775 1000 1000`, which other tools leave behind when they copy files in as root, were reported as
  BLOCKED. The check and the installer now accept that owner when the content is the known stock file; the replacement
  we write has the normal owner again. Any other mode or owner still blocks.

## v1.0.1

Fixes for Meters and the app, and the shift sound. Update Meters from the app (*Update*, then **REPAIR** in the car)
to get the Meters changes.

### New

- **Shift sound** (experimental): a shift beeper on the Meters pages. Ticks speed up from the amber line, then a
  steady tone at the shift point, a quarter of a second early when the revs rise fast, until you shift. Switch it on
  per built-in style in the app (for example Track on, Street off) and per custom page in the designer. Silent below
  5 km/h and on the limiter. The Meters style list has a sound test to choose between the sound files and the head
  unit's own beep; the Commander knob reaches it after the last style.
- **Verify USB** in the app: after preparing a stick, eject it, plug it in again and press **Verify USB**. It reads
  every file and your plan back from the stick itself and changes nothing on it.

### Fixed

- **Meters trailing the car by a few seconds:** the collector no longer starts a process for each update.
- Meters keeps updating when one read of the live data never finishes: it is dropped after two seconds and tried again.
- Stopping the Meters collector (before a Meters update or removal) now also ends its helper processes.
- The collector's log no longer grows when the car's data source keeps restarting.
- After a step of a plan with more steps to go, the car now says to leave the USB in instead of to remove it.
- The designer no longer fails to load when the app runs from a folder reached through a link (seen as a risk on macOS).

### Not tested by us

- Everything in this release is tested on the PC only, not in a car: the Meters lag fix, the shift sound (whether the
  head unit plays the sound file or only its own beep, and how loud either is over music) and the other fixes.
- The macOS and Linux downloads.

## v1.0.0

The first release of the MiatOff app for Windows, macOS and Linux: build a USB stick on your PC, plug it into the car
and choose per tweak to install, remove or leave it.

### What you can do

- **Check my car:** a read-only dump of the unit, and a checker that says what the tools recognise.
- **Touch while driving** (TouchTune) and **touch in Android Auto** (the oem-aa-mod shim).
- **Boot trim:** stop DVD/TV, SiriusXM, Pandora, Stitcher and Aha from starting, each on its own, and hide them in the
  Entertainment menu.
- **Startup warning** skipped, **shorter list delay**, blank **camera safety text**, semi-transparent **parking sensor
  graphics**.
- **Meters** under *Applications*: Street, Track, Cyberpunk, 2077 and 2077 NIGHT, fed by the car's own data (no OBD
  adapter). The app starts in the style menu with the last style highlighted.
- **Meters Designer** on the PC: up to eight of your own pages in the car under *Meters → CUSTOM*.
- **Car setup** in the designer: pick your MX-5 (ND1/ND2, 1.5/2.0, manual/automatic, region, tyre) and your units. The
  Meters then warn before the limiter (by a margin you choose), work out the gear from your car's gearing and show
  mph, °F, miles, mpg, hp or lb-ft, on the built-in styles and on your own pages.
- **Home menu:** your own Home screen with up to twelve shortcuts, or one of five built-in menus. Installed with
  Meters; Mazda's own Home files stay unchanged.

Every change is hash-guarded, backed up and can be removed again; see the README's
[Is it safe?](https://github.com/CeyssensHelder/MiatOff/blob/master/README.md#is-it-safe).

### Tested in a car

On our 2017 EU ND1: the dump, touch in Android Auto, boot trim, the startup warning, the shorter list delay, Meters, three custom Meters
pages and the Home menu. A contributor ran the check, the install and the wireless CarPlay edits on an EU ND2 (RF, 2.0,
2022), and tested the camera safety text and the parking sensor graphics (our car has no reversing camera).

### Not tested by us

- The car setup in a car: other engines, gearboxes and imperial units are tested on the PC only.
- The macOS and Linux downloads.

### Good to know

- The downloads are not signed yet, so Windows and macOS warn the first time you open them; see
  [Opening the app](https://github.com/CeyssensHelder/MiatOff/blob/master/README.md#opening-the-app). `SHA256SUMS.txt` lists the checksum of each download.
- Stay on firmware 74.00.324A. Not for the ND3 (2024 and later) or any other firmware.
- Installed a Home menu with an early build (before the *Custom menu* choice)? Updating Meters with Custom menu on
  *Leave as-is* may put Mazda's Home back. Set Custom menu to *Install* once with that Meters update to keep your menu.
- Open items are in the [TODO](https://github.com/CeyssensHelder/MiatOff/blob/master/TODO.md).
## v1.0.5-rc.1-ko.15

Korean fork build. New meters-android CarPlay AI box app: CAN DBC based collection (G value, yaw rate, steering angle, brake, actual gear), in-app trip and fuel economy calculation, TPMS diagnostic query, and a 2077 home menu (long-press a tile to match an app; can be set as the default launcher). DBC source: berumiya 6th-gen Mazda CAN DBC, CC-BY 4.0. Not tested on a real car or AI box yet.


## v1.0.5-rc.1-ko.16

Korean fork build. The meters-android box app is now v1.6 and includes a
built-in TPMS bridge: an HTTP server on port 8765 that serves TireP values
in bar, which fixes the 493 psi display bug. The separate TPMS bridge app is
no longer needed when using the box app (it is still included for CMU-only
users). Not yet tested in the car.

## v1.0.5-rc.1-ko.17

- Fix: tire pressure and temperature signals were missing from the UNITS validation in `tools/meters_library.py`, causing an "Invalid reading" error when sending custom pages with tire widgets.

## v1.0.5-rc.1-ko.18

- The custom 2077 DRIVE starter has been rebuilt to match the built-in 2077 DRIVE screen: new ramp2077 and blocks2077 bar variants, chamfer, tab and hazard shapes, and an inline number variant, with matching rendering in the designer and in the car.

## v1.0.5-rc.1-ko.19

- Meters box v1.7: CAN polling is much faster. Bursts that took about 4.5 s now take about 500 ms with adaptive polling: the fast IDs (0x202 and 0x0FD) are read every cycle, slower IDs rotate in groups, and diagnostics run round-robin.

- Wi-Fi AP stick: `dump.sh` has been fixed to always write its log and to use `start`/`stop` arguments.
- The 2077 header no longer shows a hardcoded ko.2 version.

## v1.0.5-rc.1-ko.20

- Meters box v1.8: new launcher icon — a 2077-style yellow gauge with an "M", provided as adaptive and legacy mipmaps (generated by `meters-android/make_icon.py`); `build.sh` now compiles the resources with `aapt2`.

## v1.0.5-rc.1-ko.21

Korean fork build. Meters box app v1.9: fix the back key on the Meters screen
jumping straight to the 2077 home. Back now goes one page level up first
(gauge -> previews -> style picker) and only leaves to the home screen from
the top level. Not yet verified in the car.

## v1.0.5-rc.1-ko.22

Korean fork build. Meters box app v2.0: CAN collection and the TPMS bridge now
run in a foreground service (CollectorService), so they keep running in the
background when another app (e.g. navigation) is in front. Not yet verified
in the car.
