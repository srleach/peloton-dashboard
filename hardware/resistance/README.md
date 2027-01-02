# Resistance knob turner, draft 3

> **DRAFT. For test fitting only. Do not ride with it yet.** Nothing here has been printed or fitted.
>
> - The knob is **measured**. The neck and frame are **scaled from photos**, good to a few millimetres. Check them with the gauges before printing the case.
> - It is drawn for one bike. Yours may differ.
> - The rules in [the design note](../../docs/esp32-resistance.md#safety) come first. Above all: **pressing the knob straight down must always brake.**

![The assembled knob turner](images/assembly.png)

## What it is

For the original Peloton Bike, not the Bike+. A stepper motor from an old 3D printer turns the resistance knob. The motor hangs just behind the knob, on the seat side, in line with the frame.

- The **red push knob** fits over the bike's seven-lobed knob. Turn it, or press it to brake.
- Its grooves are the grip. They also run in a **toothed ring**, so the ring can turn the knob but the knob slides straight down through the ring.
- The ring stays at one height inside the case. A **pinion** on the motor turns it, 2.16 motor turns for each knob turn.
- The **case** is two halves that clamp the short neck under the knob. It also holds the motor. No drilling. It does not touch the black collar on the neck, which can move.
- With the motor driver off, you can turn the red knob by hand. You will feel the motor's light clicks.

![Cut view, at rest and pressed](images/section.png)

**Why the brake should stay free:** your hand pushes the red knob, and that stands on the bike's knob. Nothing else is in between. The gears, motor and case carry none of the push. The case has at least 3 mm to spare below a full press, so the bike's own stop comes first.

**Nothing to buy for the mechanical parts.** You need the old printer's motor, seven M3 screws, and something grippy to line the clamp. See [BOM.md](BOM.md). Wiring is in [ELECTRONICS.md](ELECTRONICS.md). More pictures: [exploded view](images/exploded.png), [all printed parts](images/parts.png).

## 1. Sizes used

All are in `cad/params.py`. Heights are down from the top of the black collar.

| What | Parameter | Value | From |
|---|---|---|---|
| Knob, largest width across the lobes | `knob_across` | 58.4 mm | Calipers |
| Knob height | `knob_h` | 52.7 mm | Calipers |
| Underside of the knob to the collar, also the full brake press | `knob_gap`, `brake_travel` | 25.6 mm | Calipers |
| Rod | `rod_d` | 13.1 mm | Calipers |
| Seven-lobed outline | `knob_r` | lobes 3.3 mm deep | Photo |
| **Neck width, just below the collar** | `neck_w` | 34 mm | Photo. **Measure it** |
| **Neck width at the bend, 50 mm down** | `bend_w` | 40 mm | **Guess. Measure it** |
| Neck front and back | `neck_front`, `neck_back`, `bend_back` | 17.4, 17.8, 28.2 mm from the rod's centre | Photo |
| Slopes in front and behind | `front_slope`, `rear_slope` | 35 and 36 degrees to the collar | Photo |
| Motor length, shaft length | `motor_len`, `shaft_len` | 40, 24 mm | Assumed |

- The full press is at the lowest resistance. It is shorter at higher resistance.
- The knob does not rise or fall as it turns.
- `build.py` refuses sizes that cannot work, and says why.

**Space it takes:** 91 mm wide at the knob and 50 mm at the motor. It ends 62 mm behind the bike's knob. The red knob stands 11 mm above the bike's knob.

## 2. Print

PETG, 0.4 mm nozzle, 0.20 mm layers. The STL files are already turned the right way up. Ready plates for a Bambu H2D are in [`3mf/`](3mf). Slice them yourself before printing. The times are slicer estimates for that printer.

| Plate | Parts | Supports | Walls, infill | Time | Weight |
|---|---|---|---|---|---|
| `gauges` | g1 knob ring, g3 front and back cards | none | 2, 15% | 53 min | 24 g |
| `neck_clamp` | g2 neck clamp (2) | tree | 3, 15% | 3h45 | 68 g |
| `push_knob` | red knob, top down | none | 4, 25% | 3h04 | 71 g |
| `case_and_gears` | both case halves, ring, both pinions | tree, for the case | 4, 25% | 12h | 239 g |

Print them in that order, and stop if one does not fit.

- **g1 knob ring:** a slice of the red knob. Line up its lobes and push it down over the bike's knob. It should go on firmly and turn the knob without slipping. Change `knob_across` by 0.2 mm at a time until it does.
- **g3 cards:** stand each on the collar with its edge against the rod, in line with the bike. `g3_front_card` should follow the front tube, and `g3_back_card` the neck and the slope behind it, with an even 2 mm gap. A card that touches, or a gap that grows, means a photo size is wrong.
- **g2 neck clamp:** the clamp part of the case. With your grip strip in place, its two halves should just close round the neck with three screws, and not turn when you twist it.

Use only one pinion: `pinion_d` for a shaft with a flat, `pinion_round` for a round one.

The electronics box is separate and optional. It has room for an emergency stop.

## 3. Put it together

Keep the motor wires and 12 V disconnected.

1. Drop the toothed ring over the bike's knob, collar up.
2. Line up the lobes and push the red knob down through the ring until it stands on the bike's knob. If it slips when you turn it, fit up to three M3 set screws from the printer's belt pulleys in the small holes.
3. **Press it 20 times before you fit anything else.** Compare travel and return with your first measurements.
4. Push the pinion onto the motor shaft with its underside 4.4 mm above the motor's face. Use a set screw if it is loose.
5. Line the neck channel in both case halves with a 1.5 mm grip strip, such as old inner tube.
6. Put the motor in one half, plug side toward the seat. Offer that half to the neck so the ring drops into its slot and the teeth meet.
7. Close the other half. Nothing should need force. Fit the seven M3 x 16 screws from the rider's right, a little at a time. They cut their own thread, so stop when snug.
8. Turn the red knob by hand, a full turn at the top and a full turn while pressed. If it rubs, loosen the screws, centre the case on the knob and tighten again.
9. Tie the motor cable along the frame, clear of the cranks and flywheel.

## 4. Brake tests

Do these with **nobody riding** and the cranks clear. Press the centre of the red knob, then each edge. Do them before the first ride and after any change.

1. **Motor off:** 20 presses. Same travel as the bare knob, and full return every time.
2. **Motor holding,** at the current you will use. Same limits.
3. **Motor moving,** both ways. Same limits.
4. **Motor stalled:** hold the red knob still while it tries to turn, and press.
5. **By hand:** with the driver off, turn the knob through its whole range.
6. **Power cut:** pull the 12 V while it moves. The knob must turn by hand at once.

**Do not ride if** travel is shorter than the bare knob's, it does not come back up fully, pressing feels clearly harder, the case moves on the neck, or anything is cracked, loose or hot.

Before every ride, press it three times with the power off and three times with it on.

## 5. Known limits

- **The fit on the bike's knob matters most.** The outline comes from a photo, scaled to the caliper reading. The g1 ring tests it.
- **Dirt or sweat in the grooves** could make the press stiff. They are open at the top. Wipe them, and do not use oil.
- **The neck shape is the least certain.** The case clamps 25 mm of its height and the neck widens downward, so the clamp could creep up if it is loose.
- **The motor hangs behind the clamp.** Check that it does not droop or shake after a few rides.
- **The knob is 11 mm taller,** so a push on its edge tips harder on the rod. Only a test on the bike can show whether that matters.
- **The red knob adds about 100 g.** The brake's return spring must lift it.
- **Motor strength is untested.** Estimate: about 0.35 N.m at the knob with 0.7 A RMS. A knob that turns easily should be well inside that.
- **PETG softens near a hot motor.** Keep the motor's case under 50 C. Use the least current that works, and let go when idle.
- **No home switch.** The knob turns several times, so a simple switch cannot find the start. Firmware must not accept targets until this is solved.
- **The case needs supports** on its outside, so that face will be rougher.

## 6. Rebuild the files

Needs Python 3.12. It writes `stl/`, `step/` and `images/`, then runs the checks. It does not rebuild the `3mf/` plates.

```sh
cd hardware/resistance/cad
python3.12 -m venv .venv
.venv/bin/pip install -r requirements.txt
.venv/bin/python build.py              # everything, just over a minute
.venv/bin/python build.py --ranges     # fit checks on 17 other sets of sizes, about a minute
.venv/bin/python build.py --set neck_w=36 --set bend_w=44 --out /tmp/try     # try values, write elsewhere
```

Edit `params.py` to keep a value. Each is marked MEASURED, PHOTO, GUESS, KNOWN, ASSUMED or DESIGN.

The checks cover file quality, collisions through the whole brake stroke and a full turn, gear contact, putting it together, a hand on the knob, and the screws. They do **not** cover strength, friction, push force, dirt or print errors.
