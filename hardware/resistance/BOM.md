# Parts to buy or find, draft 1

Printed parts are not listed here. For wiring, see [ELECTRONICS.md](ELECTRONICS.md).

**Do not buy everything now.** Print the gauges and measure the knob, brake and frame first. Those results can change the mechanical parts.

- Counts come from the draft 1 design and include no spares. Buy a few extra screws and nuts.
- Nothing has been assembled yet. Check each screw length against the printed part.
- **[A]** means assumed or not confirmed.

## Buy first: to measure and test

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
| 1 | Stepper motor | NEMA 17: 42.3 mm square, holes 31 mm apart, M3, body 34 to 48 mm long | See below |
| 1 | Motor cable | Four wires, plug to fit the motor | No cuts. Plug is a tight fit. Wire order differs between makers |
| 1 | Driver module | A4988, DRV8825, TMC2208 or TMC2209, as a plug-in module | Many printers have drivers soldered down. Read the chip name and the two sense resistors |
| 1 | Bearing, if it has one | 625: 5 x 16 x 5 mm | Spins quietly, no grit, no play. They cost little: buy new if unsure |
| - | GT2 belt and pulleys | **Not used in draft 1** | Keep them. Belt drive is the fallback |

Do not reuse the printer's power supply without checking it. Many are 24 V. This design is for 12 V.

### Motor checks

1. **Size.** Measure the body, hole spacing and boss (22 mm wide, 2 mm high).
2. **Shaft.** 5 mm across. At least 20 mm must stick out; the design assumes 24 mm. Round or flat decides which pinion to print. One seller lists the Creality 42-40 with a [24 mm D shaft](https://grobotronics.com/creality-3d-42-40-stepper-motor.html?sl=en) **[A]**.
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

## Mechanical

| Qty | Part | Size | Check |
|---|---|---|---|
| 1 | Bearing | 625-2RS or 625ZZ, [5 x 16 x 5 mm](https://uk.rs-online.com/web/p/products/6189878) | The pocket is 16.05 mm. Do not hammer it in |
| 1 | Rubber sheet | 3 mm, about 150 x 150 mm | Under the saddle and brace foot |
| 1 | Foam tape, double-sided | 1 mm, strong type, about 60 x 60 mm | Holds the palm cap on the knob |
| 1 | TPU filament or rubber sheet | 2 mm, for three jaw pads | |
| 2 | Hose clamps, stainless, or cam straps | 20 mm wide. Length to suit the frame tube | Measure round the tube **and** saddle. Cover sharp ends |
| 1 | Safety tether | Steel cable or nylon strap to fit a 6 mm hole | Round the frame, separate from the straps |
| 1 | Dry PTFE lubricant | Plastic-safe | Keep it off the jaws, pads and flywheel |
| 1 | PETG filament, or ASA for the motor housing | 1 kg | Check the sliced weights first |

## Screws and nuts

Steel, metric. No heat-set inserts are used.

| Qty | Screw | Where |
|---|---|---|
| 8 | M3 x 20 socket head | Hub to ring gear |
| 2 | M3 x 8 set screw | Pinion to motor shaft |
| 4 | M3 x 10 | Motor to housing |
| 2 | M3 x 30 | Guard to bearing post |
| 4 | M3 x 12 | Electronics box lid |
| 3 | M4 x 8 set screw, **cup point** | Jaws. Buy three each of M4 x 6 and x 10 too |
| 2 | M4 x 25 | Bearing post to housing. 20 mm is too short for a washer and a nylock |
| 1 | M5 x 16 button head | Bearing pin. 16 mm long under the head |
| 2 | M5 x 30, **hex head** | Saddle to housing. The head sits in a hex pocket. Length depends on tube width |
| 2 | M5 x 25 button head | Brace ends |

| Qty | Nut or washer | Where |
|---|---|---|
| 8 | M3 nylock | Ring gear |
| 2 | M3 nut, plain (2.4 mm) | Pinion. A nylock does not fit |
| 2 | M3 nut, plain | Guard recess, 3 mm deep |
| 4 | M3 nut, plain | Box lid. The slot is 3 mm high |
| 3 | M4 nut, plain (3.2 mm) | Jaws. The pocket is 3.6 mm, so a nylock does not fit |
| 2 | M4 nylock | Bearing post |
| 1 | M5 nut, plain, 4 mm thick (DIN 934) | Bearing pin. The pocket is 4.9 mm deep |
| 4 | M5 nylock | Saddle and brace |
| 4 | M3 washer, 7 mm across, 0.5 mm thick | Motor slots |
| 2 | M4 washer | Post slots |
| 2 | M5 washer, **10 mm across** | Saddle bolts, under the nuts on the housing. A large one lands on a rib and sits crooked |
| 1 | M5 washer, large | Brace slot |

- Hold the boards in the box with cable ties, or M3 screws through the slots.
- Plain nuts can work loose. Put a paint mark across each one, and check the marks before every ride.
- Avoid liquid thread-lock. Some types crack plastics.
- **Jaw screws:** tighten a little at a time, with a short key held near its bend. About 0.05 N.m is plenty. Too tight can crack the hub, and it also stops the knob sliding through a stuck collar. Use the length that ends below the hub's outer surface at all three jaws.

## Not confirmed

- The screen supply's plug size. Replacement sellers agree on 12 V and 4.17 A, but reviews differ on the plug.
- The sizes of the trigger, daughter board and emergency stop. Measure yours before printing the box.
- The tablet's port type on this bike.
- The printer motor's current rating and shaft.
- No prices or stock were checked.
- These sources were read only as search extracts: the Creality motor listings, the 625 bearing listing and the TVS listing.
