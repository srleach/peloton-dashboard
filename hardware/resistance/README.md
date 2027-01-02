# Motorised resistance knob, draft 2

> **DRAFT. For test fitting only. Do not ride with it yet.**
>
> - Nothing here has been printed, fitted or tested. The checks are on the drawing only.
> - **Every bike size is a guess.** Measure first, then rebuild the files.
> - The rules in [the design note](../../docs/esp32-resistance.md#safety) come first. Above all: **pressing the knob straight down must always brake.**

![The assembled knob turner](images/assembly.png)

## What it is

For the original Peloton Bike, not the Bike+. A stepper motor from an old 3D printer turns the resistance knob. The motor stands on the frame tube, in line with the bike, so nothing sticks out beside it.

- The **red push knob** fits over the bike's own knob. Turn it, or press it to brake.
- Its grooves are the grip. They also run in a **toothed ring**, so the ring can turn the knob but the knob slides straight down through the ring.
- The ring stays at one height inside the case. A **pinion** on the motor turns it, 2.16 motor turns for each knob turn.
- The **case** is two halves screwed together round the frame tube. It also holds the motor. No drilling.
- With the motor driver off, you can turn the red knob by hand. You will feel the motor's light clicks.

![Cut view, at rest and pressed](images/section.png)

**Why the brake should stay free:** your hand pushes the red knob, and that stands on the bike's knob. Nothing else is in between. The gears, motor and case carry none of the push, and if the gears jam the knob can still slide down.

**Nothing to buy for the mechanical parts.** You need the old printer's motor, seven M3 screws, and something grippy to line the tube clamp. See [BOM.md](BOM.md). Wiring is in [ELECTRONICS.md](ELECTRONICS.md). More pictures: [exploded view](images/exploded.png), [all printed parts](images/parts.png).

## 1. Measure first

Do this on the bare bike. Put the results in `cad/params.py`, then rebuild (section 6).

| # | What | How | Parameter | Guess |
|---|---|---|---|---|
| 1 | Knob width | Widest part | `knob_d` | 60 mm (40 to 75) |
| 2 | Knob height | Top to underside | `knob_h` | 30 mm |
| 3 | Knob shape | Round, or with lobes or a taper? Take a photo | none | round, straight sides |
| 4 | Brake travel | Ruler beside the knob, released and pressed hard. Write it down for later | `brake_travel` | 25 mm |
| 5 | Rise of the knob | Height at lowest and highest resistance | `knob_lift` | 5 mm |
| 6 | Knob top to frame tube | Straight down from the knob's top | `tube_top_z` (negative) | -70 mm |
| 7 | Frame tube width and height | Calipers | `tube_w`, `tube_h` | 50, 50 mm |
| 8 | Frame tube shape | Round or oval, or flat sided | `tube_shape` | round |
| 9 | Frame tube slope | Phone level, compared with the knob's top | `tube_tilt`, positive if it rises toward the motor | 0 |
| 10 | Clear tube each side of the knob | It needs 52 mm one way and 90 mm the other | none | assumed yes |
| 11 | Anything fixed round the rod under the knob | Look for a collar, bracket or cable | none | assumed nothing |
| 12 | Motor length, shaft length, shaft shape | Calipers | `motor_len`, `shaft_len`, `shaft_flat` | 40, 24 mm, flat |

- The motor can go in front of the knob or behind it. Choose the side with more room. If the tube slopes, the side where it is **lower** keeps the unit lower.
- `build.py` refuses sizes that cannot work, and says why.

**Widths at the guessed sizes:** the case is 91 mm wide at the knob and 60 mm at the motor. The bare knob is 60 mm. The red knob stands 35 mm above the bike's knob.

## 2. Print

PETG, 0.4 mm nozzle, 0.20 mm layers. The STL files are already turned the right way up. Ready plates for a Bambu H2D are in [`3mf/`](3mf). Slice them yourself before printing. The times are slicer estimates for that printer.

| Plate | Parts | Supports | Walls, infill | Time | Weight |
|---|---|---|---|---|---|
| `gauges` | g1 caliper (2), g2 tube clamp slice (2), g3 knob ring | none | 2, 15% | 1h13 | 28 g |
| `push_knob` | red knob, top down | none | 4, 25% | 4h37 | 101 g |
| `case_and_gears` | both case halves, ring, both pinions | tree, for the case | 4, 25% | 17h | 346 g |

**Print the gauges first.**

- **g1 caliper:** for rough sizes, if you have no calipers. Good to about 0.5 mm.
- **g2 tube clamp:** two slices of the case. With your grip strip in place, they should just close round the tube.
- **g3 knob ring:** a slice of the red knob. It should push on firmly and turn the bike's knob without slipping. Change `knob_d` by 0.2 mm at a time until it does.

Use only one pinion: `pinion_d` for a shaft with a flat, `pinion_round` for a round one.

The electronics box is separate and optional. It has room for an emergency stop.

## 3. Put it together

Keep the motor wires and 12 V disconnected.

1. Drop the toothed ring over the bike's knob, collar up.
2. Push the red knob down through the ring and onto the bike's knob until it stands on top. If it slips when you turn it, fit up to three M3 set screws from the printer's belt pulleys in the small holes.
3. **Press it 20 times before you fit anything else.** Compare travel and return with your first measurements.
4. Push the pinion onto the motor shaft with its underside 4.4 mm above the motor's face. Use a set screw if it is loose.
5. Line the tube channel in both case halves with a 1.5 mm grip strip, such as old inner tube.
6. Put the motor in one half, plug side toward the end window. Offer that half to the tube so the ring drops into its slot and the teeth meet.
7. Close the other half. Nothing should need force. Fit the seven M3 x 16 screws from the left side, a little at a time. They cut their own thread, so stop when snug.
8. Turn the red knob by hand, a full turn at the top and a full turn while pressed. If it rubs, loosen the screws, centre the case on the knob and tighten again.
9. Tie the motor cable along the tube, clear of the cranks and flywheel.

## 4. Brake tests

Do these with **nobody riding** and the cranks clear. Press the centre of the red knob, then each edge. Do them before the first ride and after any change.

1. **Motor off:** 20 presses. Same travel as the bare knob, and full return every time.
2. **Motor holding,** at the current you will use. Same limits.
3. **Motor moving,** both ways. Same limits.
4. **Motor stalled:** hold the red knob still while it tries to turn, and press.
5. **By hand:** with the driver off, turn the knob through its whole range.
6. **Power cut:** pull the 12 V while it moves. The knob must turn by hand at once.

**Do not ride if** travel is shorter than the bare knob's, it does not come back up fully, pressing feels clearly harder, the case moves on the tube, or anything is cracked, loose or hot.

Before every ride, press it three times with the power off and three times with it on.

## 5. Known limits

- **The fit on the bike's knob matters most.** It is a push fit on a knob nobody has measured. Lobes or a taper will need a different inside shape.
- **Dirt or sweat in the grooves** could make the press stiff. They are open at the top. Wipe them, and do not use oil.
- **The knob is 35 mm taller,** so a push on its edge tips harder on the rod. Only a test on the bike can show whether that matters.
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
.venv/bin/python build.py --set tube_w=55 --set knob_d=63 --out /tmp/try     # try values, write elsewhere
```

Edit `params.py` to keep a value. Each is marked KNOWN, ASSUMED or DESIGN.

The checks cover file quality, collisions through the whole brake stroke and a full turn, gear contact, putting it together, a hand on the knob, and the screws. They do **not** cover strength, friction, push force, dirt or print errors.
