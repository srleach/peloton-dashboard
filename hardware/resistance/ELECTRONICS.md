# Electronics, draft 3

Status: **a wiring plan. Nothing here has been built or tested.**
Read the safety section of [the design note](../../docs/esp32-resistance.md) first. It is binding.
Parts are in [BOM.md](BOM.md).

Tags used below:
**[A]** is an assumption to check. **[C]** is a calculation or estimate, not a measurement. **[P]** is a proposed limit. Linked facts have a source.

## 0. First bench tests with nothing bought

You can prove the idea with only the ESP32, driver, motor and PD trigger. This is for the **bench, and for fitting tests with nobody riding.**

| From | To |
|---|---|
| PD trigger 12 V and 0 V | Driver VMOT and GND |
| ESP32 3V3 and GND | Driver VDD and GND |
| ESP32 GPIO26, 27, 25 | STEP, DIR, EN (directly; **low = on**) |
| Motor | The driver's four motor pins |

- **The off switch is the 12 V plug.** Keep it in reach. Nothing else here can be trusted to stop the motor.
- Measure the trigger first (section 11), and do the daughter-board checks (section 3).
- The driver needs a 100 uF, 35 V capacitor across VMOT and GND, close to it. Many daughter boards have one fitted. If yours does not, take one from the printer's old mainboard. **Do not run without it.**
- Set the current limit before you connect the motor (section 5).
- Use an A4988 or DRV8825 here. A TMC driver can be damaged when its logic is powered and 12 V is off.
- If the ESP32 resets, EN may float and the motor may hold its position. It should not turn without step pulses, but a floating STEP wire can pick up noise.
- Set EN high when idle. That is also what lets you turn the red knob by hand.

**This design makes a motor fault less serious:** the brake press does not go through the motor or gears, and the rider can overpower the motor by hand. It can still raise the resistance without being asked. So the full plan below, with its emergency stop and relay, is still what I recommend before anyone rides with it under control.

## 1. Short answer: power and talk to the ESP32 from the tablet?

**Yes, aim for it. Do not rely on it yet.**

- The split is right. The tablet feeds only the ESP32. The motor gets its own 12 V. Motor current stays out of the tablet.
- One cable carries data and power. There is no pairing and no radio link to lose.
- It removes the 5 V converter from the final build.
- It is **not proven on this bike.** Android reports USB host support, but nobody has checked that the outside port switches to host mode, gives 5 V, or gives enough current.
- Owners of another add-on give mixed reports. Some say a Peloton screen can power it [only through an OTG cable](https://www.dcrainmaker.com/2021/04/peloton-power-data-broadcaster-dfc-launches-hands-on-details.html). These are reader comments, about power only, and may be about other models.
- It does not save power. The tablet's 5 V still comes out of the screen's 50 W supply.

**Until section 2 passes, power the ESP32 from its own 5 V USB supply.** The motor side is the same either way.

### Four things to get right

1. **Losing USB must release the motor.** A pull-up to the ESP32's 3.3 V does not do this on every driver. Use both off switches in section 4: the enable circuit and relay K1.
2. **TMC drivers can be damaged** when logic power is on and 12 V is off. Tablet USB plus an emergency stop creates exactly that state. See section 5.
3. **Never join two 5 V sources.** Never put 12 V on any USB pin.
4. **Motor return current must not flow through the tablet.** See section 7.

## 2. Test the tablet's port first

Use a cheap bare ESP32 board. Connect no driver, no motor and no 12 V.
Set up wireless debugging before you start. The port cannot be a debug port and a host port at once.

Look at the socket first. Reports for the original bike describe [a spare Micro-USB port](https://www.crowdsupply.com/intelligenate/data-fitness-connector/updates/user-guides-and-faqs) **[A]**. You will then need a Micro-USB **OTG** adapter, which ties the ID pin to ground. A normal cable does not. Never feed 5 V into this port from a hub or "powered OTG" cable.

| # | Test | Pass **[P]** | If it fails |
|---|---|---|---|
| 1 | OTG adapter and USB meter, no load | 4.75 to 5.25 V within 10 s | Try one other OTG adapter, then use the fallback |
| 2 | Plug in the bare ESP32. Run `adb shell dumpsys usb` over Wi-Fi | The USB-serial chip is listed, and the built-in ANT+ stick is still listed | Fallback |
| 3 | Load the port for 10 min each: 47 ohm (about 0.1 A), 20 ohm (0.25 A), 10 ohm (0.5 A). Use 5 W resistors. They get hot | At least 4.75 V at 0.5 A, no USB reset | If only 0.25 A passes, use the fallback for power |
| 4 | ESP32 running with its radio on for 1 hour | No brown-out or reset in its log | Fallback for power |
| 5 | Send and answer a message 5 times a second for 1 hour, with a video playing | No gap over 1 s | Use Bluetooth |
| 6 | Let the screen sleep. Restart the tablet. Cold start it. Do each 5 times | The ESP32 returns each time without touching the cable | Note the steps needed. Losing power is safe; not returning is a nuisance |
| 7 | Pull the plug and refit it, 10 times | The app reconnects. Note if a permission prompt appears | Fix in the app |

Why these numbers:

- A USB 2.0 device may take [100 mA before it is configured and up to 500 mA after](https://developerhelp.microchip.com/xwiki/bin/view/applications/usb/power-delivery/battery-charging/). Do not load the port past 0.5 A.
- Espressif asks for a supply of [at least 0.5 A at 3.3 V](https://www.espressif.com/sites/default/files/documentation/esp32-wroom-32_datasheet_en.pdf) for the module. Average use is lower. Short radio peaks are what cause resets.
- Android says a device in host mode [powers the bus](https://developer.android.com/develop/connectivity/usb/host). That is the rule for Android, not proof for this port.

**Fallback order**

1. Tablet data works, power does not: use a **self-powered USB isolator** (section 7), fed by the 5 V converter.
2. Neither works: use Bluetooth, and power the ESP32 from a 5 V USB supply now and a converter later.

## 3. Bench setup: USB-C PD trigger at 12 V

Motor clamped to the bench, off the bike.

```text
 USB-C charger that lists 12 V
        |
 PD trigger set to 12 V   (MEASURE: 11.4 to 12.6 V, before the next part is connected)
        |
        +12 V ---[ F1 2 A ]---[ D1 1N5822 |>| ]---[ E-STOP pole 1, NC ]---[ K1, NO ]---+--- VMOT
                                                                                      |
                                                            C1 100 uF 35 V  ==  D2 TVS  ==   DRIVER ==4 wires== MOTOR
                                                                                      |      BOARD
        0 V -------------------------------------------------------------------------+--- GND (STAR POINT)
                                                                                 |
 Tablet USB, or its own 5 V supply ==USB== ESP32 --- GND, one wire ---------------+
                                             |------ 3V3 --> driver VDD / VIO
                                             |------ GPIO26 --> STEP
                                             |------ GPIO27 --> DIR
                                             |------ GPIO25 --> Q1 --> E-STOP pole 2, NC --> EN
                                             |------ GPIO18 --> Q2 --> K1 coil (fed from the ESP32's 5 V pin)
                                             |<----- GPIO34 <-- divider from VMOT (12 V present?)
```

The order matters. C1, D2 and the driver sit **after** the emergency stop, close together. Then the motor's stored energy always has somewhere to go.

### 12 V wiring

| From | To | Wire | Notes |
|---|---|---|---|
| Trigger + | F1 | 0.5 mm2 or thicker, red | F1 within 100 mm of the source |
| F1 | D1 anode | same | D1 blocks reverse polarity |
| D1 cathode (band) | E-stop pole 1 | same | Normally closed contact |
| E-stop pole 1 | K1 contact (COM) | same | |
| K1 contact (NO) | Driver VMOT | same | Nothing else may use this wire except section 4's two dividers |
| Trigger - | Driver GND | same, black | Star point. Do not switch this wire |
| C1 and D2 | Across VMOT and GND | under 30 mm | C1 stripe to GND. D2 band to VMOT |
| Driver 1A 1B, 2A 2B | Motor coils | the motor's own lead | Screw terminal or locking plug |

### Logic wiring

| ESP32 | Driver or part | Notes |
|---|---|---|
| GND | Driver logic GND | One wire, to the star point |
| 3V3 | VDD or VIO | **3.3 V, not 5 V.** See the daughter-board checks below |
| GPIO26 | STEP | 100 to 330 ohm in series is a good idea |
| GPIO27 | DIR | same |
| GPIO25 | Q1 base, through 4.7k | High = motor on. Not wired straight to EN |
| GPIO18 | Q2 base, through 470 ohm | High = relay K1 closed. 10k from base to GND |
| GPIO32 (TX), GPIO33 (RX) | TMC2209 PDN_UART | Only for UART. TX through 1k, RX direct **[A: check your module]** |
| GPIO35 | TMC2209 DIAG | Optional |
| GPIO34 | 12 V sense | See section 4 |
| GPIO23 | Reserved for a home switch | Draft 1 has no home switch. Firmware must refuse targets until that is solved |

### Check the daughter board before use

These boards are sold with little documentation. Sellers quote [5 V logic](https://robojax.com/products.php?pid=865), and I found no schematic.

- With the driver module removed, apply 12 V. Measure the VDD pin. **If you find 5 V there, the board has its own regulator.** Do not join it to the ESP32's 3V3.
- Check that EN is not tied to GND by a jumper or track. If it is, the motor cannot be released. Cut the link.
- Check which way round the module fits. Backwards destroys it.
- On DRV8825 and A4988 modules, SLEEP and RESET must be high to run.

## 4. Two ways to switch the motor off

EN is **low = on** for all four drivers. So a wire that merely breaks can turn the motor *on*. One circuit alone cannot be trusted. There are two, and they fail differently:

1. **The enable line.** Held off from the 12 V side. Fast.
2. **Relay K1.** A normally open contact in the 12 V motor feed, held closed only by the ESP32. It opens when USB power goes, whatever EN is doing.

**The trap:** the DRV8825 has an [internal pull-down on its enable pin](https://www.ti.com/lit/ds/symlink/drv8825.pdf), so its default is on. It also makes its own logic supply from 12 V. If EN is pulled up only to the ESP32's 3.3 V, that pull-up dies when USB is lost. The motor may then stay powered. So the pull-up comes from the 12 V side.

```text
 VMOT ---+--[ R1 10k ]--+
         |              |
         +--[ R2 10k ]--+----+--------+------- driver EN   (high = OFF)
                             |        |
                         [R3 4.7k]  Z1 4.7 V zener (band to EN)
                             |        |
                            GND      GND

 EN ---[ E-STOP pole 2, NC ]--- Q1 collector     Q1 emitter --- GND
 GPIO25 ---[ 4.7k ]---+--- Q1 base               Q1: 2N3904 or similar NPN
                    [10k]
                      |
                     GND

 ESP32 5 V pin ---[ K1 coil, with D3 1N4148 across it, band to 5 V ]--- Q2 collector
 GPIO18 ---[ 470 ]----+--- Q2 base               Q2 emitter --- GND
                    [10k]                        Q2: 2N2222 or similar NPN
                      |
                     GND

 VMOT ---[ 68k ]---+--- GPIO34      12 V reads about 1.5 V
                   |
                 [10k] parallel 100 nF
                   |
                  GND
```

- R1 and R2 do the same job. Either one alone must hold EN high.
- **Solder R1, R2, R3 and Z1 at the driver's own EN, VMOT and GND pins.** Then a break in the wires to Q1 or the e-stop leaves the motor off.
- K1: 5 V coil, **normally open** contact, 3 A or more at 30 V DC. The coil takes about 70 to 90 mA **[A]** from the ESP32's 5 V. Count that in the section 2 port test.
- The 470 ohm resistor gives Q2 about 5 mA of base current **[C]**, enough to switch the coil fully on. A much larger value could let the relay drop out during a ride. Check that Q2 has under 0.3 V from collector to emitter with K1 closed.
- C1 and D2 stay on the driver's side of K1, so the motor's stored energy still has somewhere to go.

| Event | What happens | Motor |
|---|---|---|
| ESP32 resets or is starting | GPIO25 and GPIO18 float. The 10k resistors turn Q1 and Q2 off | Released |
| USB power lost, 12 V still on | K1 has no coil power, so it opens. EN is also held high | Released by K1 for every driver. By EN alone: from the datasheets for A4988 and DRV8825, **untested for TMC** |
| Firmware hangs | Hardware watchdog resets the ESP32 | Released after the watchdog time |
| USB data stops, or the app dies | 1 s command watchdog sets GPIO25 and GPIO18 low | Released |
| E-stop pressed | Pole 2 opens EN. Pole 1 cuts 12 V | Released, then unpowered |
| One e-stop pole welds shut | The other pole still acts | Released |
| R1 **or** R2 breaks | The other holds EN high | Released |
| R1 **and** R2 break, EN wire breaks, EN is wet, Z1 or Q1 shorts | EN goes low and stays low. Software opens K1 | Released by K1 |
| K1 welds shut | EN still works. The start-up check below finds it | Released |
| K1 welds **and** EN is stuck low | Software cannot release it | **On until the e-stop is pressed** |

Calculated EN levels with the motor released **[C]**:

| Supply | R1 and R2 fitted | One of them broken |
|---|---|---|
| 12 V | about 4 to 4.7 V, held down by Z1 | 3.6 V |
| 9 V | about 4 V | 2.7 V |

The DRV8825 needs 2.2 V. The A4988 needs 70% of its logic supply, so 2.3 V. **Measure it: at least 2.6 V in every case, and never over 5.0 V [P].**

**These levels are for the A4988 and DRV8825 only.** A TMC pin may not go far above its 3.3 V logic supply. EN needs a different clamp for TMC modules, and nobody has designed it yet. Do not ride with a TMC module until that is done and tested.

Firmware rules for this circuit:

- **Before closing K1,** read the 12 V sense. If it shows 12 V, K1 is welded or C1 is still charged. Wait 10 s. If it stays, report a fault and refuse to move.
- To start: close K1, wait for 12 V on the sense, then set GPIO25 high. To release: GPIO25 low first, then open K1.
- Below 10 V on the 12 V sense, set GPIO25 low and open K1. Also set STEP, DIR and UART low.
- When 12 V returns, stay released. The rider must ask again, and the position is lost.
- Set GPIO25 and GPIO18 low as the first lines of start-up code.

**Prove it on the bench.** Hold the motor at 12 V, then do each of these. The shaft must turn freely within 1 s, and at once for the e-stop: pull USB; press the ESP32 reset button; stop the app; press the e-stop. Repeat this on the bike before anyone rides.

**Then break things on purpose,** with the power off for each change. The motor must still release every time:

1. Lift R1. Refit it and lift R2.
2. Unplug the wire from the driver's EN to Q1.
3. Lift both R1 and R2. Only K1 is left to release it.
4. Fit a link across K1. Only EN is left to release it. The start-up check must also refuse to move.
5. Feed it from 9 V with R1 lifted, for the A4988 and DRV8825.

### Emergency stop

- Use a latching, twist-to-release mushroom button with **two normally closed contacts**.
- Pole 1 breaks motor 12 V. Pole 2 breaks the enable line. No software is involved.
- Check its **DC** rating. AC ratings such as "10 A 600 V" do not apply. Aim for 2 A or more at 12 V DC or higher. Listings for [one well-known 2NC block](https://www.se.com/mk/en/product/ZB5AZ104/single-contact-block-with-body-fixing-collar-harmony-xb5-plastic-screw-clamp-terminal-2nc) quote low DC-13 (inductive) figures, so read the datasheet.
- Never put the switch in the motor's own four wires.
- One supplier of TMC modules says [not to cut the supply while the motor is moving](https://learn.watterott.com/silentstepstick/faq/), and to use EN. Our safety rule needs the supply cut. Pole 2, C1 and D2 are there to make that safe for the driver. Test it with a spare driver.

## 5. Which driver

| | A4988 | DRV8825 | TMC2208 | TMC2209 |
|---|---|---|---|---|
| Motor supply | [8 to 35 V](https://www.pololu.com/product/1182) | [8.2 to 45 V](https://www.pololu.com/product/2133) | [5.5 to 35 V](https://learn.watterott.com/silentstepstick/pinconfig/tmc2208/) as listed by one maker | [4.75 to 28 V](https://electronilab.co/wp-content/uploads/2023/10/TMC2209-V1.2-manual.pdf) (BigTreeTech) |
| Logic on, 12 V off | Safe: ["special power-on sequencing is not required"](https://www.pololu.com/file/0J450/a4988_DMOS_microstepping_driver_with_translator.pdf) | No separate logic supply. No warning found | **Can be damaged** | **Can be damaged** |
| Noise | Louder | Louder | Quiet | Quiet |
| Stall sensing | No | No | No | Yes, by UART |

**For the first bench tests use an A4988 or DRV8825 if you have one.** The design note's choice, the TMC2209, is quieter and can sense a stall, but it needs the open points in this section and section 4 solved first.

**If you use a TMC module:** the maker of a common version warns that with logic power but no motor supply, [a high current can flow into the logic pins and damage the chip](https://learn.watterott.com/silentstepstick/pinconfig/). Its cure is a Schottky diode **from VIO (anode) to VM (cathode)**. Fit a 1N5819, 40 V, unless your module already has one. With the diode, C1 charges to about 3 V from the ESP32's 3.3 V pin. Check that this does not reset the ESP32. **With relay K1 this diode is required, not optional.** K1 is open whenever the ESP32 starts, so logic is on and 12 V is off every time. I have not checked the TMC datasheet limits for a live EN pin with no logic supply. Keep to the A4988 or DRV8825 for riding until someone has.

### Current limit

Set it with the **motor unplugged**, and the power off when you unplug it. Turn the small potentiometer and measure VREF to GND. Use an insulated screwdriver.

The makers count current differently. A4988 and DRV8825 limits are **peak**. TMC formulas give **RMS**. Peak = 1.41 x RMS.

| Driver | Formula | First test: 0.35 A RMS (0.5 peak) | Normal: 0.5 A RMS (0.7 peak) | Upper: 0.7 A RMS (1.0 peak) |
|---|---|---|---|---|
| DRV8825 | [VREF = peak / 2](https://www.pololu.com/product/2133) | 0.25 V | 0.35 V | 0.50 V |
| A4988, 0.068 ohm | [VREF = 8 x peak x R](https://www.pololu.com/product/1182) | 0.27 V | 0.38 V | 0.54 V |
| A4988, 0.050 ohm | same | 0.20 V | 0.28 V | 0.40 V |
| A4988, 0.100 ohm | same | 0.40 V | 0.56 V | 0.80 V |
| TMC2209, 0.11 ohm | [VREF = 1.41 x RMS](https://learn.watterott.com/silentstepstick/faq/) | 0.49 V | 0.71 V | 0.99 V |
| TMC2208, 0.11 ohm | Same formula **[A]** | 0.49 V | 0.71 V | 0.99 V |

- **Read the two sense resistors on your module.** R068 is 0.068 ohm, R100 is 0.100 and R110 is 0.110. A wrong guess doubles or halves the current.
- A BigTreeTech TMC2209 leaves the factory at [about 0.9 A](https://electronilab.co/wp-content/uploads/2023/10/TMC2209-V1.2-manual.pdf). Turn it down first. On that module clockwise **lowers** the current. Others may differ.
- With TMC UART control, the software current setting can override the potentiometer.
- **Know your motor's rating.** Listings for the same old-printer motor, the Creality 42-34, range from 0.8 to 1.5 A. I found no maker's datasheet. Start at half the rating or less. If you do not know it, treat it as 0.8 A and stay at or below 0.5 A RMS.
- **Torque.** Setting "1.0 A" on an A4988 or DRV8825 gives 0.7 A RMS and about 0.19 N.m at the motor **[C]**. Through the 2.16:1 gears that is about 0.35 N.m at the knob after losses. The knob is said to turn very easily, so start at 0.35 A RMS and raise it only if it skips. Recheck the brake press after every increase.
- Fit a heatsink. The A4988 carries [about 1 A](https://www.pololu.com/product/1182) and the DRV8825 [about 1.5 A](https://www.pololu.com/product/2133) without one, in open air. A closed box is worse.
- Check the motor after 30 min of holding. Keep its case under 50 C **[P]**, because PETG softens.

## 6. Safe ESP32 pins

This is for the plain ESP32 on a 30 or 38 pin DevKit. An ESP32-S3, C3 or C6 has different pins.

| Pins | Use | Why |
|---|---|---|
| 25, 26, 27, 32, 33 | **Use these first** | [Output off, no pull resistor, during and after reset](https://www.espressif.com/sites/default/files/documentation/esp32_datasheet_en.pdf) |
| 18, 19, 21, 22, 23 | Good for switches and extras | Not strapping pins |
| 34, 35, 36, 39 | Inputs only | [No internal pull-ups](https://docs.espressif.com/projects/esp-idf/en/stable/esp32/api-reference/peripherals/gpio.html). 34 and 35 can read voltage while Wi-Fi is on |
| 0, 2, 5, 12, 15 | **Avoid** | [Strapping pins](https://docs.espressif.com/projects/esptool/en/latest/esp32/advanced-topics/boot-mode-selection.html), read at reset. GPIO12 held high can stop the board starting |
| 1, 3 | **Avoid** | The USB serial link |
| 6 to 11 | **Never** | Connected to the flash chip |
| 16, 17 | Avoid | [Reserved on WROVER boards](https://docs.espressif.com/projects/esp-dev-kits/en/latest/esp32/esp32-devkitc/user_guide.html) |
| 13, 14 | Avoid if you can | Debug pins, with pull resistors after reset |

## 7. Grounds, the USB shield and isolation

The ESP32 and driver must share a ground, or STEP and EN have no reference.

On the bench with a separate charger this is simple. **In the final setup it makes a loop.** The screen's supply, the tablet, the USB cable and the driver all join at 0 V. Motor current then has two ways home: the proper 0 V wire, or the USB ground and shield **through the tablet**. If the proper wire comes loose, all of it goes through the tablet.

Do this:

- Run a thick 0 V wire from the driver straight to the 12 V tap. Use a screwed or locking joint.
- Join the ESP32's ground at the driver's star point, with one wire.
- Do not bolt the USB shell, the driver ground or the motor case to the bike frame.
- Keep motor wires twisted and away from the USB cable. Keep USB under 1 m **[P]**.
- **Measure.** With the motor holding, then moving, read the DC voltage between tablet USB ground and ESP32 ground. Under 20 mV is good **[P]**. Over 50 mV, or any USB dropout when the motor starts, means fix the wiring or isolate.

**Use a USB isolator when:**

- the final 12 V tap is in use. I recommend it there, because the tablet is hard to replace;
- the voltage check fails or USB drops out;
- a mains-earthed computer is connected while 12 V is live;
- you are not sure how a charger is earthed.

It is optional on the bench with a two-pin charger and a tablet on its own supply.

**What to buy:** a *full-speed* (12 Mbps) USB isolator, such as one using the [ADuM3160 or ADuM4160](https://www.analog.com/en/products/adum3160.html). That chip passes data only. The ESP32 side needs its own 5 V. Some modules add a small isolated converter, often too weak for an ESP32's radio peaks **[A]**. Look for 500 mA on the device side, or an input for your own 5 V.

**An isolator changes the power plan.** Unless the module passes 500 mA across, the ESP32 needs the 5 V converter. Then tablet USB is data only.

## 8. Final setup: 12 V tap in line with the screen

**Do not build this until the screen's draw and plug are measured (section 9).**

```text
 Screen's 12 V supply
        |
   barrel splitter, no cutting of the original cable
        |
        +------------------------------------------------> screen (unchanged)
        |
        +--[ F1 2 A ]--[ D1 ]--+--[ inrush limiter ]--[ E-STOP pole 1 ]--[ K1 ]--> VMOT, C1, D2, driver
                               |
                               +--[ F2 1 A ]--[ 12 V to 5 V converter ]--> ESP32   (only if needed)
        0 V --------------------- thick wire ---------------------------> driver GND (star)
```

| From | To | Notes |
|---|---|---|
| Supply plug | Splitter | Same plug size and polarity as the original, rated 5 A or more |
| Splitter leg 1 | Screen | Nothing in this path: no fuse, no switch, no e-stop |
| Splitter leg 2 + | F1, then D1 | F1 within 100 mm of the splitter |
| D1 cathode | Inrush limiter, e-stop pole 1, K1, VMOT | Then as on the bench |
| D1 cathode | F2, then converter input | **Before** the e-stop, so the ESP32 can report a stop |
| Splitter leg 2 - | Driver GND | 0.75 mm2, secured |
| Logic, enable, 12 V sense | As on the bench | No change |

D1 has a second job here. It stops energy from a hand-turned motor pushing back into the screen's supply.

### Which converters are needed

| ESP32 powered by | Stepper | ESP32 | Converters |
|---|---|---|---|
| Tablet USB, no isolator | 12 V direct | Tablet's 5 V | **None** |
| Tablet USB data, through an isolator | 12 V direct | Converter into the isolator's device side | One 12 V to 5 V |
| Bluetooth | 12 V direct | Converter into the 5 V pin | One 12 V to 5 V |

- **The stepper does not need a converter.** The driver controls current itself and runs from 12 V.
- Choose a 5 V converter rated 1 A or more, with input to at least 24 V. Set an adjustable one to 5.0 V **before** connecting it.
- Espressif says to use [one and only one](https://docs.espressif.com/projects/esp-dev-kits/en/latest/esp32/esp32-devkitc/user_guide.html) of USB, the 5V pin or the 3V3 pin. **Unplug the converter before you plug in a laptop to program it.**

## 9. The 50 W budget

Replacement sellers list the supply as 12 V, 4.17 A, so 50 W. Read the label on yours. The screen's own draw is unknown.

| Load | Allow | Basis |
|---|---|---|
| Motor and driver | 10 W, 0.8 A | **[C]** 2 to 7 W at 0.5 to 1.0 A RMS in a 3.2 ohm motor, plus losses |
| ESP32, from tablet or converter | 3 W | **[C]** 0.5 A at 5 V, plus losses |
| Reserve | 10 W, 20% | **[P]** |
| **Left for the screen's peak** | **27 W, about 2.2 A** | Remainder |

If the screen peaks above 2.2 A, do not share. Keep a separate 12 V supply for the motor. A bigger shared supply is possible, but it must match voltage, plug and polarity, and a fault in it could damage the screen.

### Measure the screen's draw

1. Unplug the supply. Measure the plug's outer and inner diameter with calipers. Reviews of replacements [mention 5.5 mm and 2.1 mm](https://www.desertcart.ni/products/522128968-12v-4-17a-ac-adapter-power-cord-replacement-for-peloton), but that is **not confirmed**. A 2.1 and a 2.5 mm pin look alike.
2. Plug it in, away from the bike. Measure voltage and **which contact is positive**.
3. Make a test lead from a matching plug and socket with an in-line DC power meter, rated 5 A or more. Do not cut the original cable. Check the far end's voltage and polarity before it meets the screen.
4. Record the peak current and lowest voltage during: cold start; full brightness; loud video over Wi-Fi; 30 min of riding; and with the ESP32 on the USB port.
5. Without that meter, use a mains plug-in meter. It reads high, because it includes the supply's losses. That is the safe direction.
6. Most meters miss short peaks. So after fitting the tap, watch the voltage at the screen's plug as the motor starts. It must stay at or above 11.4 V **[P]**, with no flicker or restart.

## 10. Protection parts

| Part | Choice | Why |
|---|---|---|
| Fuse F1 | 2 A slow-blow | Protects the wire. It does **not** protect the driver or limit torque |
| Reverse polarity D1 | 1N5822 Schottky, 3 A 40 V | Drops [about 0.4 to 0.5 V](https://mouser.com/datasheet/2/761/semt_s_a0009150518_1-2295022.pdf), under 0.5 W |
| Bulk capacitor C1 | 100 uF, 35 V or more, low ESR | Pololu asks for [at least 47 uF close to the board](https://www.pololu.com/product/2133), and warns of spikes that kill drivers even on 12 V |
| TVS D2 | SMBJ15A, one-way type | Idle at 15 V. Clamps at [up to 24.4 V](https://www.lcsc.com/product-detail/C83846.html), below every limit in section 5 |
| Inrush limiter | NTC, 5 ohm cold, 2 A or more | Final setup only. Limits the first surge to about 2.4 A **[C]** |

- **A fuse may never blow on the bench.** A charger that gives 12 V at 1.5 A shuts down first. That is fine.
- A capacitor looks like a short circuit for an instant. Shared with the screen, that dip could restart the tablet. Hence the inrush limiter.
- The limiter only works when cold. Wait a minute before resetting the e-stop after a run.
- D2 is for short spikes. It will overheat on a steady 20 V. It does not replace measuring the trigger.
- **Turning the knob by hand makes the motor a generator.** At 2 knob turns a second the estimate is about 7 V for a motor rated 1.5 A, and **about 14 V for one rated 0.8 A** **[C]**. Spun faster, it can push D2 into conduction. Z1 then protects EN.
- **Do not spin the knob fast with the motor fitted.** With the supply off, C1 can hold a charge and the driver's light can glow.
- Bench test: power off, spin the shaft by hand, then slowly with a drill. Log VMOT, EN and the temperature of D2. Stop at 20 V on VMOT. Write down the speed, and keep the knob below 40% of it, because the gears multiply by 2.16.

## 11. PD trigger traps

- **12 V is optional in USB Power Delivery.** The standard steps are 5, 9, 15 and 20 V, and [12 V is "more of a convention"](https://hackaday.com/2023/01/09/all-about-usb-c-power-delivery). Many good chargers do not offer it. Look for "12V" in the small print on the charger.
- If 12 V is missing, you may get 5 V or something else. One user who chose 12 V [got 9 V](https://community.frame.work/t/60w-charger-12v-output/81007).
- A wrong switch or solder link can ask for 15 or 20 V.
- Prefer a trigger with a fixed 12 V setting. On button types, a press can change it.
- At 9 V, A4988 and DRV8825 **do** run. Section 4 is drawn to release them at 9 V, but this is not tested. Do not use a supply that gives 9 V.
- At 5 V, A4988 and DRV8825 will not run. A TMC2209 may run weakly and look like a mechanical fault.
- Use a charger of 18 W (12 V, 1.5 A) or more, and a USB-C to USB-C cable.

**Each session, and after any change of charger, cable or trigger:**

1. Disconnect the driver's 12 V plug.
2. Measure the trigger's output. Accept 11.4 to 12.6 V. Check the polarity.
3. Load it with 15 ohm, 20 W or more, for 10 s. That is 0.8 A. It gets very hot. It must stay above 11.4 V.
4. Remove power, wait for zero volts, then connect the driver.

## 12. Never unplug a live motor

**Connecting or disconnecting the motor while the driver is powered [can destroy the driver](https://www.pololu.com/product/2133).** A loose plug does the same.

- Before touching a motor wire: e-stop in, 12 V unplugged, wait until VMOT reads under 1 V.
- Use screw terminals or a locking plug, and tie the cable down.
- Do not turn the knob while you work on the wires.
- To find the coils: with the motor disconnected, two wires of one coil read a few ohms. Wires of different coils read open circuit.

## 13. How wired USB changes the Bluetooth advice

The design note recommends Bluetooth (BLE). That comparison was with Wi-Fi only. It did not consider a cable.

**Proposed change: wired USB first if section 2 passes. Keep BLE as the fallback.** The design note now points here.

| | USB cable | BLE |
|---|---|---|
| Radio load shared with heart rate | None | Yes |
| Pairing, or a neighbour connecting | None | Bonding needed |
| Power for the ESP32 | Same cable, if proven | Separate |
| Electrical risk to the tablet | **Yes.** Shared ground | None |
| Cable near moving parts | **Yes.** Route and tie it | None |
| Works on this tablet | **Unknown** | Bluetooth is there. This link is untested |

What stays the same: both messages, the sequence numbers, the 1 s watchdog, homing, limits and every safety rule.

What is new for USB:

- Serial has no message edges. Add a start marker, length and CRC to each message. Drop any that fail.
- The ESP32 prints start-up text on the same port. The app must ignore it.
- Opening the port can reset many boards, because [DTR and RTS are wired to reset and boot](https://docs.espressif.com/projects/esptool/en/latest/esp32/advanced-topics/boot-mode-selection.html). Section 4 keeps the motor released. Homing is lost each time.
- An ESP32 behind a USB-serial chip cannot see the app close. Only the watchdog covers that.
- Android needs the rider's [permission for the device](https://developer.android.com/develop/connectivity/usb/host). [usb-serial-for-android](https://github.com/mik3y/usb-serial-for-android) supports the common CP2102 and CH340 chips.
- Use one control link at a time. Ignore motion commands from the other.

## 14. Bench order

1. Test the tablet's port (section 2).
2. Measure the trigger (section 11).
3. Build the enable circuit with no driver module fitted. With 12 V on, EN reads at least 2.6 V and no more than 5.0 V. With GPIO25 high, it reads under 0.3 V. Press the e-stop: it returns high, or 12 V is gone. Check that K1 opens when USB is pulled.
4. Fit the driver. Set the current limit to the first test value, with no motor.
5. Power off. Connect the motor. Power on.
6. Run the four release tests in section 4, then the five broken-part tests.
7. Press the e-stop while the motor moves, 20 times. Use a scope on VMOT if you can: it should stay under 25 V.
8. Turn the shaft by hand with the power off, then with 12 V on and the motor released.
9. Only then mount it, and follow the brake checks in the README.

## 15. Keep sweat and water out

The box sits near a sweating rider, because the emergency stop must be in reach. Salt water across EN and ground can turn the motor on. It can also put 12 V onto logic pins, and harm the tablet through the USB cable.

- **Mount it with the long cable side facing down.** That side has the two cable holes and most vents. The lid and the sides then face sideways. Never point a vent up.
- The lid has no openings. The end vents slope down and out, when the box is mounted this way.
- Let every cable hang in a loop below the box before it goes in, so drips fall off.
- Cover the gaps round the USB plug and trigger opening with tape or a cable boot.
- Cover the driver board's solder side with conformal coating or a plastic sheet. Keep coating off plugs, the potentiometer and the heatsink.
- Never hang a towel or bottle over it.
- Fewer vents means more heat. Run a 30 min hold with the lid on. The air inside must stay under 50 C and the driver's heatsink under 80 C **[P]**. If not, lower the current. Do not open up the lid.
- After a wet ride, pull the 12 V plug and look inside.

## 16. Not confirmed

- Whether the tablet's outside port can act as a host, give 5 V or give 0.5 A. Its connector type on this bike.
- The screen supply's plug size and polarity, and the screen's draw.
- The rating of the motor, and which driver and daughter board will be used.
- What TMC chips do when logic power is lost but 12 V stays, or when EN is driven with no logic power. I could not open the maker's datasheet. Test it.
- The TMC2208 formula, and its sense resistor on your module.
- PD trigger behaviour when 12 V is missing. It depends on the trigger and charger.
- The whole enable, relay and e-stop circuit. It is calculated, not tested.

**Sources read only as search extracts**, because the page did not open for me: the add-on maker's guide (Micro-USB port), the adapter reviews (plug size), the Microchip USB page, the Schneider contact block, the daughter-board listing, the 9 V trigger report, the isolator page, and the TVS and Schottky listings. Check these before you rely on them.
