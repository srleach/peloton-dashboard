# Motorised resistance knob, draft 1

> **DRAFT. For test fitting only. Do not ride with it yet.**
>
> - Nothing here has been printed, fitted or tested. The checks are on the drawing only.
> - **Every bike size is a guess.** No published sizes for the knob, rod or frame could be found. Measure first.
> - It is not fail-safe. A broken, slipped or dirty part could make the brake harder to press.
> - The rules in [the design note](../../docs/esp32-resistance.md#safety) come first. Above all: **pressing the knob straight down must always brake.**

![The assembled knob turner](images/assembly.png)

## What it is

For the original Peloton Bike, not the Bike+. A stepper motor from an old 3D printer turns the resistance knob through two gears.

- A **collar** of three jaws, a split hub and a ring gear grips the knob.
- A tall **pinion** on the motor turns the ring gear at 4:1. The pinion never moves up or down. The ring gear slides along it when you press the knob.
- A **palm cap** stands on the knob. You press and turn the cap, not the collar. It keeps your hand above the fixed parts.
- The cap slides freely through the collar. So if the collar sticks, a press can still reach the knob, once it overcomes the grip of the jaws. This must be tested.
- The **housing, saddle and brace** hold the motor beside the frame tube with straps. No drilling.

![Cut view, at rest and pressed](images/section.png)

Wiring is in [ELECTRONICS.md](ELECTRONICS.md). Parts to buy are in [BOM.md](BOM.md). More pictures: [exploded view](images/exploded.png), [all printed parts](images/parts.png).

## Stop, and do not ride, if

- the knob travels less than it did with nothing fitted;
- it does not come back up fully, every time;
- pressing it takes over 10 N (about 1 kg) more than the bare knob, with the motor off, holding, moving or stalled;
- your hand or sleeve can touch the guard at full press;
- the brake does not bite in the stuck-collar test below;
- the gear wobbles more than 0.5 mm in and out and cannot be adjusted;
- the emergency stop or any release test in [ELECTRONICS.md](ELECTRONICS.md) fails;
- anything is cracked, loose, hot or has moved from its paint mark.

These limits are proposals. Nobody has tested them.

**Keep away from the gears:** fingers, hair, laces, sleeves and towels. Most of the ring gear is open, and so is a slot above the place where the gears meet. A cover there would move with the knob and hit the fixed parts, or stay still and risk blocking the brake. Never put a hand under the ring gear. It comes down to about 10 mm above the plate.

## 1. Measure first

Do this on the bare bike. Put the results in `cad/params.py`.

| # | What | How | Parameter | Default (guess) |
|---|---|---|---|---|
| 1 | Brake travel | Ruler beside the knob. Released, then pressed hard. Write this down for later | `brake_travel` | 25 mm |
| 2 | Brake push force | Press through a luggage scale or kitchen scale until it bites | none, keep for later | - |
| 3 | Rise of the knob | Height at lowest and highest resistance | `knob_lift` | 5 mm |
| 4 | Room under the knob | Press it fully. Look for anything within 60 mm of the rod | none | - |
| 5 | Knob width | Calipers, across the sides the jaws will grip | `knob_d` | 60 mm (45 to 68) |
| 6 | Knob sides | Straight for 15 mm, somewhere 2 to 17 mm below the top? | none | assumed yes |
| 7 | Knob top | Nearly flat? The cap stands on it | none | assumed yes |
| 8 | Turning force | String round the knob, pulled with the scale. Torque is force x knob radius. Try several places | none | 0.29 N.m at most |
| 9 | Turns, end to end | Count them | `knob_turns` | 4 |
| 10 | Frame tube width and height | Calipers | `tube_w`, `tube_h` | 50, 50 mm |
| 11 | Frame tube shape | Round or oval, or flat sided | `tube_shape` | round |
| 12 | Tube centre below the knob's **top** | Ruler. The value is 30 minus this distance | `tube_mid_z` | -85 (so 115 mm) |
| 13 | Tube slope | Phone level, along the tube. See below | `tube_tilt` | 0 (-15 to 15) |
| 14 | Under the tube | Is there 60 mm clear where the brace goes? Look for the brake mechanism | none | assumed yes |
| 15 | Motor length and shaft | Calipers | `motor_len`, `shaft_len`, `shaft_flat` | 48, 24 mm, flat |

- **Slope sign.** Stand facing the knob from the side away from the motor, so the motor is behind it. +Y is to your left for `side=1`, and to your right for `side=-1`. `tube_tilt` is positive when the tube rises toward +Y. The brace goes on the side where the tube is **higher**. Check the sign against a new picture before you print.
- **If the knob needs more than 0.29 N.m, stop.** The estimate is 0.58 N.m while moving, and the design note asks for twice what is needed. That estimate also assumes a 1.0 A RMS motor current, which is more than ELECTRONICS.md recommends. At 0.5 A RMS, expect about half.
- Both limits matter together. A wide knob with a sloped or tall tube may be refused. `build.py` says so in plain words.

| If this changes | Reprint |
|---|---|
| Knob width, 45 to 68 mm | Jaws only |
| Knob width over 68 mm | Nearly everything |
| Brake travel over 25 mm | Palm cap, pinion, bearing post, guard, brace foot |
| Tube width or shape | Saddle, brace foot |
| Tube height | Brace foot, and the saddle for a round tube |
| Tube height position or slope | Brace foot |
| Tube too wide for the saddle | Set `ring_teeth=64`, then nearly everything |
| Motor shaft | Pinion |

## 2. Print the gauges first

They take about 5 hours in all, and little plastic.

- **g1 caliper:** for rough sizes, if you have no calipers. Good to about 0.5 mm.
- **g2 envelope:** lower it over the knob. The knob must pass through the hole. Hold it level with the gear's place and press the knob. It must not touch anything. It also shows the motor's space, so check your knees. It is flat, so it does not show height: the cap stands 40 mm above the knob, and the guard ends 2 mm below the knob's top.
- **g3 coupon:** two gear pieces on pins. They should turn smoothly with a little play. If they bind, tune your printer before printing the real gears.
- **g4 jaw coupon:** try a jaw, an M4 nut and a pad. Tighten a spare one until it cracks, so you know how much is too much.

## 3. Print settings

PETG, 0.4 mm nozzle, 0.20 mm layers, **no supports**. The files are already turned the right way up.
Strong means 5 walls and 40% infill. Times are slicer estimates for one fast printer, for one piece.

| Part | Quantity | Orientation | Supports | Settings | Time | Weight |
|---|---|---|---|---|---|---|
| ring_gear | 1 | flat | none | strong | 6h00 | 53 g |
| hub_half_a, hub_half_b | 1 each | flat side down | none | strong | 2h55, 2h50 | 25, 24 g |
| palm_cap | 1 | palm side down | none | strong | 6h00 | 51 g |
| jaw_48, 54, 60 **or** 66 | 3 of one size | on its side | none | strong | 24 to 42 min | 3 to 6 g |
| jaw_pad | 3 | on its end | none | **TPU** | 7 min | 1 g |
| pinion_d **or** pinion_round | 1 | bearing end down | none | 100% infill, 0.12 to 0.16 mm layers | over 4h | 30 g or more |
| bearing_post | 1 | on its side | none | strong | 3h55 | 33 g |
| mesh_guard | 1 | roof down | none | strong | 2h15 | 20 g |
| motor_housing | 1 | plate down. ASA is better | none | strong | 8h25 | 72 g |
| frame_saddle | 1 | back down | none | strong | 9h15 | 83 g |
| support_brace | 1 | flat | none | strong | 1h20 | 11 g |
| brace_foot | 1 | tab down | none | strong | 1h50 | 16 g |
| mount_shim_1mm, 2mm | 2 each as needed | flat | none | standard | 8 to 12 min | 1 to 2 g |
| mount_wedge_1deg, 2deg | 2 each as needed | flat | none | standard | 11 to 12 min | 1 to 2 g |
| electronics_box | 1 | open side up | none | standard | 12h55 | - |
| electronics_lid | 1 | flat | none | standard | 4h25 | - |
| g1 beam, g1 slider | 1 each | flat | none | standard | 55, 31 min | - |
| g2_envelope | 1 | flat | none | standard | 1h30 | - |
| g3 arc, slice, base | 1 each | flat | none | standard | 36, 22, 43 min | - |
| g4_jaw_coupon | 1 | flat | none | standard | 23 min | - |

- Jaw sizes cover about 3 mm either side: 48 for 45 to 51, 54 for 51 to 57, 60 for 57 to 63, 66 for 63 to 68.
- The palm cap takes the full brake push. Its legs must flex a little to clip in. Inspect it for splits between layers.
- Measure your boards and emergency stop before printing the box.

## 4. Put it together

Keep the motor wires and 12 V disconnected until step 15.

**The knob**

1. Lower the ring gear over the knob in one piece, screw holes up. Put M3 nylocks in its slots.
2. Put M4 nuts in the hub's pockets. Fit both hub halves round the knob and screw them to the gear.
3. Glue the pads in the jaws. Drop the jaws in from the top. Their lips rest on the knob.
4. Tighten the three jaw screws in turn, a little at a time. Use just enough that the collar does not slip when you turn it by hand: about 0.05 N.m.
5. Turn the knob a full turn and watch the gear's edge against a fixed pointer. Adjust the jaws until it moves in and out by **0.5 mm or less**.
6. Stick 1 mm foam tape under the palm cap's three ribs. Push the cap down between the jaws until all three legs click under the hub and the ribs sit on the knob.
7. Press and release 20 times. Compare travel, force and return with your first measurements.

**The motor**

8. Put the motor in the housing from below, **before** the upper brace bolt, which blocks it. Leave its screws loose. The two screws nearest the knob end up under the gear. Reach them from the side with a short L-shaped 2.5 mm hex key.
9. Fit the pinion. Tighten both set screws now, one on the flat. Push the bearing into its top by hand.
10. Strap the saddle to the tube with rubber under it. Bolt the housing to it with the 2 mm shims and 10 mm washers. Tie the safety tether round the frame.
11. Fit the brace and its foot. The brace stops the motor side drooping. It does **not** resist the push along the tube when the motor turns the knob. The saddle and straps do that, so they must be tight.
12. Set the pinion parallel to the rod with shims and wedges. Check the gears at the top and bottom of the press.
13. Find the tightest place in a full turn. Slide the motor in until the teeth just touch, then back out **0.4 mm**. A strip of card of that thickness helps. Tighten the four motor screws. Check again with the knob fully down.
14. Fit the bearing post. Let it settle on the bearing before you tighten it. Fit the guard last. Put a paint mark across every nut, and on the tube beside the saddle.

**First power**

15. Finish the bench tests in [ELECTRONICS.md](ELECTRONICS.md) before connecting the mounted motor. Start at the lowest current.

To stop using it: slacken the four motor and two post screws and slide the motor out 5 mm. The gears are then apart.

## 5. Brake tests

### Before the first ride, and after any change

Do these with **nobody riding** and the cranks clear. Press the centre of the cap, then each edge.

1. **Motor off:** 20 presses. Same travel as the bare knob, full return, no more than 10 N extra.
2. **Motor holding,** at the current you will use. Same limits.
3. **Motor moving,** both ways. Same limits.
4. **Motor stalled:** hold the cap still while it tries to turn, and press.
5. **Collar stuck:** 12 V off. Rest the ring gear on blocks, so that it cannot go down. Do not wedge the knob itself. Press the cap. The brake must still bite, with no more than 60 N (about 6 kg) extra. If not, slacken the jaws slightly and try again. Recheck step 5 of the assembly afterwards.
6. **Emergency stop:** press it while the motor moves. The cap must turn freely by hand at once.

### Before every ride

1. Look: no cracks, no debris in the teeth, paint marks in line, straps tight, cap seated, cables clear.
2. **12 V off:** press the cap fully three times. It brakes, and comes back up each time. Turn it both ways by hand.
3. **12 V on, motor holding:** press it three times again. It feels the same.
4. Press the emergency stop. The cap turns freely.
5. If anything feels different, slide the motor out or take the whole thing off.

Recheck every screw after the first hour and the first day, then weekly. PETG slowly gives way under load, and softens near a hot motor.

## 6. Known limits

- **No home switch.** The knob turns several times, so a switch on the gear cannot find the start. The firmware must not accept targets until this is solved.
- **The cap makes the knob 40 mm taller.** A push on its edge tips harder on the rod than before. The tooth force also pushes the rod sideways, by about 19 N at full hold. Either could make the brake slide stick. Only a test on the bike can show it.
- **The collar and cap weigh about 190 g.** The brake's return spring must lift that.
- **The stuck-collar path relies on slip.** The jaw grip is about 50 N by estimate, and much more if the jaws are over-tightened. A shaped or tapered knob may not slide through at all.
- **The cap could come loose.** It is held by tape and three small hooks. Without it, a flat hand hits the guard. Do not ride without the cap.
- **Hand checks are simple shapes:** a flat hand, drooping fingers and a finger grip. A hand that hangs far over the motor side can still touch the guard.
- **Flex.** One computer model of an earlier version gave about 0.25 mm of movement at the gear at full hold. The housing has since gained ribs and has not been modelled again. With 0.4 mm of gap and 0.5 mm of wobble there is little to spare before the teeth lose good contact.
- **Motor strength is a guess.** It may not turn the knob at all.
- **More current means more brake friction.** At 1.0 A RMS, rough teeth can pass the 10 N limit. Use the least current that works, let go when idle, and use dry PTFE lubricant on the teeth.
- Turning the cap fast by hand makes the motor generate voltage. See [ELECTRONICS.md](ELECTRONICS.md#10-protection-parts).
- The motor side reaches about 100 mm from the knob. Check your knees.

## 7. Rebuild the files

Needs Python 3.12. It writes `stl/`, `step/` and `images/`, then runs the checks.

```sh
cd hardware/resistance/cad
python3.12 -m venv .venv
.venv/bin/pip install -r requirements.txt
.venv/bin/python build.py              # everything, about 2 minutes
.venv/bin/python build.py --ranges     # fit checks on 25 other sets of bike sizes, about 5 minutes
.venv/bin/python build.py --set tube_w=55 --set knob_d=63 --out /tmp/try     # try values, write elsewhere
```

With a sloped tube, some picture labels point to the wrong place. The parts are right.

Edit `params.py` to keep a value. Each is marked KNOWN, ASSUMED or DESIGN. `build.py` ends with `ALL CHECKS PASSED` or lists what failed.

The checks cover file quality, collisions through the whole brake stroke and a full turn, gear contact, a hand on the cap, a stuck collar and room in the box. They do **not** cover strength, friction, push force, dirt or print errors.
