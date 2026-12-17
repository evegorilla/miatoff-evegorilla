# MiatOff

[한국어 안내](README.ko.md) — the PC builder can run in Korean: `python miatoff_gui.py --lang ko`.

Open-source tweaks for the Mazda Connect infotainment in the **Mazda MX-5 (ND)**. You build a USB stick on your PC,
plug it into the car, and choose what to install. Every change can be undone, and the tool checks your car first and
refuses to touch anything it does not recognise.

> **Who this is for:** the **MX-5 ND1 and ND2** (EU, UK and US spec) with Mazda Connect on firmware **74.00.324**.
> Other Mazdas with the same head unit and firmware can use it too, untested so far. See
> [Support status](#support-status).

The installer does not look at the model: it acts only when the firmware and the exact file hashes match what it
knows, on any car. Meters Designer includes profiles for the other Mazdas with this head unit (Mazda2, Mazda3,
Mazda6, CX-3, CX-5, CX-8, CX-9) and the Fiat / Abarth 124 Spider, for selected markets. Check the
[regional Mazda Connect research](docs/19-mazda-connect-models.md) for hardware and firmware evidence.

> ⚠️ Modifying a head unit can leave it unusable and is not covered by Mazda's warranty. You use this at your own risk.
> Read [Is it safe?](#is-it-safe) first.

## Screenshots

The PC builder in Korean (this fork), and Meters / Home screens in the car (simulator values):

![PC builder, Korean UI](img/korean-ui.png)

| Meters DRIVE | Meters INFO |
|---|---|
| ![Meters DRIVE](img/meters-drive.png) | ![Meters INFO](img/meters-info.png) |
| **Meters TIRES (TPMS bridge)** | **Meters 2077** |
| ![Meters TIRES](img/meters-tires.png) | ![Meters 2077](img/meters-2077.png) |

![Home menu 2077](img/home-2077.png)

## What you can do

| Tweak | What it does |
|---|---|
| **Touch while driving** | The touchscreen keeps working in the Mazda menus while the car moves (uses TouchTune). |
| **Touch in Android Auto** | Tap, swipe and drag in Android Auto (uses the oem-aa-mod touch shim). |
| **Boot trim** | Stops things you don't use from starting at boot, each on its own: DVD/TV, SiriusXM, Pandora, Stitcher, Aha. |
| **Hide trimmed items in the menu** | Also hides the sources you stopped at boot in the Entertainment menu. |
| **Startup warning** | Skips the warning screen at startup. |
| **Shorter list delay** | Holding the Commander tilted starts scrolling a list after 0.15 s instead of 1.5 s (after MZD-AIO). |
| **Parking sensor graphics** | Semi-transparent parking sensor graphics over the camera picture (MZD-AIO's images, with a choice of car outline colour); the originals stay on the unit. |
| **Camera safety text** | Blanks the safety text over the reversing camera picture (MZD-AIO's blank image); the originals stay on the unit. |
| **Meters** | Gauges under *Applications*: speed, rpm, G-meter, lap timer, fed by the car's own data. No OBD adapter needed. |
| **Meters Designer** | Design your own Meters pages on the PC. Up to eight show in the car under *Applications → Meters → CUSTOM*. |
| **Home menu** | Your own Home screen: up to twelve shortcuts with your pictures, positions, knob order and destinations (also Meters, FM, DAB, Bluetooth, Android Auto, CarPlay). Installed with Meters; Mazda's files stay unchanged. |

You choose per tweak: **Install**, **Remove** or **Leave as-is**. The tool never changes anything you did not pick.

### Ready-made looks

What the built-in Meters sets and Home menus look like, so you can choose before building a stick. These are PC renders
of the car's own pages with simulated data (the Meters preview in [dev/README.md](dev/README.md) and the Designer's car
preview), not photos from a car. Each Meters picture shows every page of the set.

| Meters set | Pages |
|---|---|
| **Street** | ![Street](docs/images/previews/meters-street.png) |
| **Track** | ![Track](docs/images/previews/meters-track.png) |
| **Cyber** | ![Cyber](docs/images/previews/meters-cyber.png) |
| **2077** | ![2077](docs/images/previews/meters-y2077.png) |
| **2077 night** | ![2077 night](docs/images/previews/meters-y2077n.png) |

**Home menus:** Classic, Track, Cyber, 2077 and 2077 night, left to right and top to bottom.

![Home menus](docs/images/previews/home-menus.png)

## Support status

| Car | Firmware | Supported |
|---|---|---|
| MX-5 ND1 and ND2 (EU, UK and US spec) with Mazda Connect | 74.00.324 | Yes |
| Mazda2, Mazda3, Mazda6, CX-3, CX-5, CX-8, CX-9, Fiat / Abarth 124 Spider with the original Mazda Connect | 74.00.324 | Untested: **Check your car** decides; tweaks whose files differ are refused |
| MX-5 ND3 (2024 and later) | any | No: a different head unit |
| Any car | anything other than 74.00.324 (the patch letter, as in 324A, does not matter) | No: the tools refuse to change anything |

Check your firmware under *Settings → System → About → Version Information*. Stay on **74.00.324** and do **not**
upgrade to 74.00.331: it breaks wireless CarPlay more often and cannot be rolled back.

What was tested for each release is in [CHANGELOG.md](CHANGELOG.md).

### Reported by owners of other Mazdas

We only test in an MX-5, 

| Car | Result reported |
|---|---|
| Mazda 3, 2017 GT (3rd gen) | Works |
| Mazda 3, 2017, EU | Works |
| Mazda 6 (EU, firmware 74.00.324 EU N) | Works |
| Mazda 6, 2017, EU (74.00.324EU / `74.00.324A`, `sm.conf`) | Check, Commander knob, TouchTune, AA touch, all 5 boot trims + hidden menu items, startup warning, list delay, camera text and parking sensors work (Meters not tested) |

Another car or firmware? Run the check (below) and open an issue with only `SUMMARY.txt` from the dump. See
[CONTRIBUTING.md](CONTRIBUTING.md).

## What you need

- A **Windows, macOS or Linux PC**. Download the app from [Releases](https://github.com/CeyssensHelder/MiatOff/releases)
  (what changed is in [CHANGELOG.md](CHANGELOG.md)): no Python or other tools needed, and it works offline. **Windows** is what we use.
  The macOS and Linux downloads are untested so far. See [Opening the app](#opening-the-app).
- An **empty USB stick** formatted **FAT32** with an **MBR** partition table. 32 GB or smaller is easiest, because
  Windows will not format a bigger stick as FAT32; a bigger stick already in FAT32 is accepted too (not tried in a car by us).
- An **MX-5 ND1 or ND2**, or another car with the original Mazda Connect (untested), on firmware 74.00.324 (see
  [Support status](#support-status)).

## How to use it

Open MiatOff. The list on the left is the whole journey; **Back** and **Continue** are at the bottom.

1. **Prepare USB:** plug in your stick. MiatOff says whether the car can read it, and how to fix it if not. It never
   formats a drive.

   ![Prepare USB](docs/images/app-prepare.png)
2. **Check your car:** press **Make check stick**, put the stick in the car (engine on, home screen showing) and choose
   **FULL**. It only reads; it changes nothing. Bring the stick back and press **Read check results**. You get a plain answer
   per tweak: *Available*, *Installed*, *Not possible* or *Not checked*. The file-by-file report is under **Technical details**.

   ![Check results](docs/images/app-check.png)
3. **Choose tweaks:** every tweak starts at *Leave as-is*. Pick what you want to change. Anything the car cannot take stays
   greyed out.

   ![Choose tweaks](docs/images/app-choose.png)
4. **Review and prepare:** check the list and press **Prepare USB**. When you see **USB ready**, eject the stick safely.
5. **In the car:** engine on, wait for the home screen, plug the stick into the USB hub. A dialog offers your next step with
   **INSTALL** (or **REMOVE**) and **CANCEL**. Each step restarts the unit; leave the stick in and the next step appears
   once the screen is back. When everything is done you see "Your plan is complete".

You can answer each dialog (on the check stick too) by touch or with the Commander knob: turn to move the brackets,
press to choose, **Back** to cancel. The knob works on EU 74.00.324 units that match the [measured profile](aa-touch-stick/commander/README.md);
elsewhere the dialogs are touch-only. With the knob on, a dialog left alone for two minutes closes and nothing changes.

For a first try, choose **CANCEL** at the first dialog: nothing changes, but you get a log and a state file on the stick
that show the unit is recognised.

> Never confirm a Mazda *software update* screen. If one appears, cancel and remove the stick.

### Your own Meters pages

1. In the app, open **Design your Meters** and press **Open designer**. It opens in your web browser on this PC. The
   first time, it asks which car you have and which units you use (*Project → Car setup* changes it later). The Meters
   use that car for the rev warnings, the gear and the units, in the built-in styles too.
2. Design your pages and press **Send to MiatOff**. Back in the app, tick up to eight pages.
3. Under **Choose tweaks**, set Meters to *Install* (or *Update* if it is already on the car) and prepare the stick.
4. In the car, accept the step (**INSTALL**, or **REPAIR** for an update). The pages are under *Applications → Meters → CUSTOM*.

To change them later, repeat from step 2. Start with one simple page. More in [docs/15](docs/15-meters-designer.md).

### Your own Home menu

1. In the app, open **Design your menu**. Pick a built-in menu under **Your menus**, or press **Open designer**,
   design one and press **Send to MiatOff**. **Preview** shows a menu as the car draws it.
2. Choose the menu. Under **Choose tweaks > Interface**, set **Custom menu** to *Install* and Meters to *Install*
   (or *Update*), then prepare the stick.
3. In the car, accept **INSTALL** or **REPAIR**. Try a new menu parked first.

*Leave as-is* keeps the menu of your last stick when Meters is installed again. To get Mazda's own Home back, set
Custom menu to *Mazda's Home* (with Meters set to *Install*) and repeat, or remove Meters. More in
[docs/17](docs/17-unified-designer.md#home-menu-in-the-car).

### Opening the app

The downloads are not signed yet, so your computer warns you the first time. Only open a file you
downloaded from this project's Releases page; `SHA256SUMS.txt` there lists the checksum of each download.

- **Windows:** if SmartScreen says it protected your PC, choose **More info**, then **Run anyway**.
- **macOS:** open the app once and let it be refused. Then go to **System Settings > Privacy & Security**, press **Open Anyway**
  next to MiatOff and confirm.
- **Linux:** unpack the archive and run `MiatOff` inside the folder.

There is no need to turn off your computer's security settings.

To run from source instead (for developers): install Python 3 with Tk, clone this repository and run `python miatoff_gui.py`.

### Going back

- Choose **Remove** for the tweak and build a new stick; every change is restored byte for byte. One exception:
  while another tool (such as Kansei Link) still uses Opera's user scripts, removing Meters leaves the two
  `opera.ini` lines that switch them on, and the stock `fps.js` off, for that tool.
- If the Mazda menu misbehaves after Meters or the startup-warning tweak: put an empty file named `MIATOFF-RESTORE`
  in the root of the stick and plug it in. It puts those two back without any dialog.
- Last resort: reflash the official EU 74.00.324 firmware.

Details per stick, including exactly which files change on the car: [aa-touch-stick/README.md](aa-touch-stick/README.md).

### Next to Kansei Link

Meters can be installed on a car that has [Kansei Link](https://kanseilink.com) (a separate, paid gauge app), before
or after it. Both put their scripts in Opera's shared user script folder and switch user scripts on with the same two
lines, and MiatOff never touches Kansei Link's files. Use a separate USB stick for each, and never plug both in at
once. MiatOff waits while Kansei Link's installer runs. Not yet tested in a car with Kansei Link installed.

## Is it safe?

MiatOff changes the **head unit only**. It never touches the engine computer or the CAN bus, and it needs no OBD adapter.

- **It refuses anything unknown.** Every file is recognised by its exact sha256, as stock or as already patched. A different
  firmware, a modified file or an unknown state: nothing is changed, and the state is written to the stick.
- **No half-installed state.** Each file is staged, verified and swapped in with one atomic rename, in an order where
  every in-between state still boots. A power cut or a failure is rolled back or finished by the next run.
- **Backups and byte-exact removal.** Stock copies are kept on the unit and removal restores them exactly.
- **No boot loops from the Android Auto shim.** A crash can at most switch Android Auto off, not restart the whole unit.
- **Tested without a car:** a simulator replays installs, removals, power cuts and failures under BusyBox, including against
  the real stock files. What it cannot cover is the real unit, so **start with the dry run** described above.

Touch while driving removes a deliberate distraction limit. Follow your local law and keep your eyes on the road.

## Troubleshooting

- **Nothing happens when I plug the stick in.** Look for `miatoff-aa-touch.log` (or `miatoff-dump.log`) on the stick. If it
  is missing the script did not start: check FAT32 + MBR, that only one such stick is plugged in, and that the home screen
  was showing.
- **"This unit differs from the analysed state."** The firmware or a file is not the known one. Nothing was changed. Run
  the check and see the report.
- **The dialog comes back every time I start the car.** The stick is still plugged in. Remove it.

## Documentation

| For | Where |
|---|---|
| Exactly what each stick does on the car | [aa-touch-stick/README.md](aa-touch-stick/README.md), [dump-stick/README.md](dump-stick/README.md) |
| The Meters gauges and their data | [meters/README.md](meters/README.md), [meters-app/README.md](meters-app/README.md), [collector/README.md](collector/README.md) |
| How the head unit works, research and design notes | [docs/README.md](docs/README.md) |
| What we plan to do next | [TODO.md](TODO.md) |

## Contributing

Bug reports, new-firmware reports and pull requests are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) first. Never
upload a firmware dump; it contains copyrighted Mazda files and personal data.

### Developing with an AI assistant

If you use an AI coding assistant, point it at [`AGENTS.md`](AGENTS.md) first: it explains the layout, the safety rules
and how to run the tests. Background and open questions are in [`docs/ai/`](docs/ai/).

## Credits and thanks

MiatOff stands on the work of the Mazda Connect modding community. Thank you to:

- **Miatafy** for **[TouchTune](https://github.com/Miatafy/TouchTune)**, the free, open-source (GPL-3.0) touch-while-driving
  tool. MiatOff ships TouchTune 1.2.1 unmodified, uses its launcher mechanism and its install/verify/rollback approach as
  the blueprint for everything else, and hands over to it for the touch-while-driving step.
- **Vitaliy Kurokhtin** for **[oem-aa-mod](https://github.com/VitaliyKurokhtin/oem-aa-mod)** (AGPL-3.0), the Android Auto touch shim.
- **Trevor G Martin (Trevelopment)** for **[MZD-AIO](https://github.com/Trevelopment/MZD-AIO)** and MZD_Speedometer, which
  TouchTune and the Meters menu integration build on.
- **jmgao** ([mazda-connector](https://github.com/jmgao/mazda-connector)) for the safe boot-hook pattern, **junoh-moon**
  ([mazda-aa-dr](https://github.com/junoh-moon/mazda-aa-dr)) for hard-won warnings about the vehicle data service, and
  **silverchris** ([Mazda CMU documentation](https://silverchris.github.io/mazda-cmu-documentation/)) for the boot and recovery notes.
- The security researchers at ZDI/Trend Micro whose public work documents how the unit boots.
- The **Chakra Petch**, **Share Tech Mono**, **Rajdhani** and **Russo One** fonts (SIL Open Font License).

See [NOTICE](NOTICE) for the exact licences. MiatOff is not affiliated with or endorsed by Mazda. It contains no Mazda files;
the scripts only hold the hashes of the stock files they expect.

## Licence

MiatOff is GPL-3.0-or-later; see [LICENSE](LICENSE). Because it builds on GPL-3.0 and AGPL-3.0 work, anyone who
redistributes it must keep the notices in [NOTICE](NOTICE) and provide the source.
