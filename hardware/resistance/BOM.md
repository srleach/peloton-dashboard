# Parts to buy or find, draft 2

Printed parts are not listed here. For wiring, see [ELECTRONICS.md](ELECTRONICS.md).

## The short list: nothing to buy

For the mechanical parts and the first bench tests:

| Qty | Part | Where it comes from |
|---|---|---|
| 1 | NEMA 17 stepper and its cable | Old 3D printer |
| 7 | M3 x 16 screws (14 to 18 works) | Old 3D printer. They join the case and cut their own thread |
| up to 4 | M3 set screws, optional | The printer's belt pulleys. For a loose red knob or pinion |
| 1 | Grip strip, about 1.5 mm thick | Old inner tube, rubber mat or cloth tape. Lines the tube clamp |
| 1 | PETG, about 500 g | Two colours if you want a red knob |
| 1 each | ESP32, stepper driver on its daughter board, USB-C PD trigger and charger | You have or planned these. See the note in [ELECTRONICS.md](ELECTRONICS.md#0-first-bench-tests-with-nothing-bought) |

No bearings, nuts, straps or belts are used.

**Everything below is for the full electronics plan.** Do not buy it before the bench tests work.

- **[A]** means assumed or not confirmed.

## Useful for measuring and testing

| Qty | Part | Size | Check |
|---|---|---|---|
| 1 | Calipers | 150 mm | The printed gauge is only good to about 0.5 mm |
| 1 | Luggage scale | 0 to 20 kg or less | For knob torque and brake push force |
| 1 | Multimeter | DC volts, ohms | Needed before anything is connected |
| 1 | USB meter, in-line | 5 V, 0 to 3 A | For the tablet's port |
| 1 | OTG adapter | To fit the tablet's port. Probably Micro-USB **[A]** | Look at the port first. Must be sold as OTG |
| 1 each | Load resistors | 47, 20 and 10 ohm, 5 W; 15 ohm, 20 W or more | They get very hot |

## Salvage from the old printer

| Qty | Part | Needed | What to check |
|---|---|---|---|
| 1 | Stepper motor | NEMA 17: 42.3 mm square, holes 31 mm apart, M3, body 20 to 48 mm long | See below |
| 1 | Motor cable | Four wires, plug to fit the motor | No cuts. Plug is a tight fit. Wire order differs between makers |
| 1 | Driver module | A4988, DRV8825, TMC2208 or TMC2209, as a plug-in module | Many printers have drivers soldered down. Read the chip name and the two sense resistors |
| - | GT2 pulleys | Only their set screws | The belt is not used |

Do not reuse the printer's power supply without checking it. Many are 24 V. This design is for 12 V.

### Motor checks

1. **Size.** Measure the body, hole spacing and boss (22 mm wide, 2 mm high).
2. **Shaft.** 5 mm across. At least 15 mm must stick out; the design assumes 24 mm. Round or flat decides which pinion to print. One seller lists the Creality 42-40 with a [24 mm D shaft](https://grobotronics.com/creality-3d-42-40-stepper-motor.html?sl=en) **[A]**.
3. **Pulley.** Some are pressed on. Use a puller. Do not hammer the shaft.
4. **Coils.** Two pairs, each a few ohms and within 10% of each other. No connection between pairs, or from any wire to the case. A coil of about 1 to 5 ohm is normal. About 30 ohm is a high-voltage motor and will be weak here.
5. **Feel.** With no wires touching, it turns with light, even clicks. Short one pair: it gets stiffer. Any grinding or side play means reject it.
6. **Label.** Search the full number. Sellers give the Creality 42-34 as 0.8 A, 1 A and 1.5 A, all at about 0.4 N.m. I found no maker's datasheet. If unsure, treat it as 0.8 A.

## Electronics: bench setup

| Qty | Part | Size or rating | Check |
|---|---|---|---|
| 1 | ESP32 dev board | Plain ESP32, 30 or 38 pins, up to 58 x 30 mm | CP2102 or CH340 USB chip. S3 and C3 boards have different pins |
| 1 | Driver daughter board | For StepStick modules, up to 60 x 42 mm **[A]** | Works with 3.3 V logic. EN not tied low. No 5 V on its VDD pin |
| 1 | Driver module, if none salvaged | A4988 or DRV8825. Do not ride with a TMC module yet: see ELECTRONICS.md section 4 | With a heatsink. Buy one spare |
| 1 | USB-C PD trigger board | Fixed 12 V setting, up to 40 x 20 mm **[A]** | Measure its output every time |
| 1 | USB-C charger | **Must list 12 V**, 1.5 A or more | [Many do not offer 12 V](https://hackaday.com/2023/01/09/all-about-usb-c-power-delivery) |
| 1 | USB-C to USB-C cable | 60 W | |
| 1 | 5 V USB supply and cable | 1 A or more | For the ESP32 until the tablet's port is proven |
| 1 | USB data cable | Under 1 m | Not charge-only |
| 1 | Emergency stop | Latching, twist to release, 22 mm hole (16 mm option), **two normally closed contacts** | **DC** rating 2 A or more at 12 V or higher. Fits 65 mm of depth |
| 1 | Fuse and holder, F1 | 2 A slow-blow, in-line | |
| 1 | Diode D1 | 1N5822, 3 A 40 V Schottky | Band toward the driver |
| 1 | TVS diode D2 | SMBJ15A, one-way (not CA) | [15 V standoff, 24.4 V clamp](https://www.lcsc.com/product-detail/C83846.html) |
| 1 | Capacitor C1 | 100 uF, 35 V or more, low ESR | Right way round |
| 1 | Transistor Q1 | 2N3904 or similar NPN | Pin order varies by maker |
| 1 | Relay K1 | 5 V coil, **normally open** contact, 3 A or more at 30 V DC | Coil about 70 to 90 mA. Not a relay that is closed when unpowered |
| 1 | Transistor Q2 | 2N2222 or similar NPN | Drives the relay |
| 1 | Diode D3 | 1N4148 | Across the relay coil |
| 1 | Zener diode Z1 | 4.7 V, 0.5 W | At the driver's EN pin |
| 1 each | Resistors, 0.25 W | 68k, 470 ohm, 1k (the 1k is for TMC UART only) | 12 V sense, relay |
| 2 each | Resistors, 0.25 W | 4.7k, 220 ohm | Enable line, STEP and DIR |
| 5 | Resistors, 0.25 W | 10k | R1 and R2 on the enable line, two transistor bases, 12 V sense |
| 1 | Capacitor | 100 nF ceramic | 12 V sense |
| 1 | Diode, **TMC drivers only** | 1N5819, 1 A 40 V Schottky | From VIO (anode) to VM (cathode) |
| 1 set | Wire | 0.5 mm2 for 12 V, thin stranded for signals | |
| 1 set | Terminals, ferrules, heat-shrink, cable ties | | Motor plug must lock or screw down |

## Electronics: only for the final setup

Wait until the screen's plug and current are measured.

| Qty | Part | Size or rating | Check |
|---|---|---|---|
| 1 | Barrel splitter, or plug and two sockets | To match the screen's plug. **Size not confirmed** | 5 A or more. Check polarity with a meter |
| 1 | DC power meter, in-line | 12 V, 5 A or more, records the peak | To measure the screen |
| 1 | Inrush limiter (NTC) | 5 ohm cold, 2 A or more | |
| 0 or 1 | 12 V to 5 V converter | 1 A or more, input to 24 V or more | Not needed if the tablet powers the ESP32 directly |
| 0 or 1 | Fuse and holder, F2 | 1 A | Only with the converter |
| 0 or 1 | USB isolator | Full speed, 12 Mbps. 500 mA on the device side, or its own 5 V input | Recommended with the shared supply |
| 1 set | Wire | 0.75 mm2 for the 12 V tap | |

## Electronics box, if you print it

| Qty | Part | Where |
|---|---|---|
| 4 | M3 x 12 screw | Lid |
| 4 | M3 nut, plain | Slots under the lid |

Hold the boards with cable ties, or M3 screws through the slots.

## Not confirmed

- The screen supply's plug size. Replacement sellers agree on 12 V and 4.17 A, but reviews differ on the plug.
- The sizes of the trigger, daughter board and emergency stop. Measure yours before printing the box.
- The tablet's port type on this bike.
- The printer motor's current rating and shaft.
- No prices or stock were checked.
- These sources were read only as search extracts: the Creality motor listings and the TVS listing.
