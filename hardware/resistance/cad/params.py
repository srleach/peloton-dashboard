"""All dimensions for the knob turner, draft 3. Units: mm and degrees.

KNOWN    a published standard size (NEMA 17, M3).
MEASURED, PHOTO, GUESS  sizes of one bike. See below.
ASSUMED  a guess.
DESIGN   chosen here. Change it with care.

Axes: Z is the knob axis, up. Z = 0 is the TOP of the knob at rest.
Y runs along the bike, toward the seat and the motor. X is across it: +X is the rider's left.

Try a value without editing this file:
    python build.py --set neck_w=36 --set bend_w=44 --out /tmp/try
"""
import math
import os

# --- Bike. MEASURED with calipers. PHOTO: scaled from photos, good to a few mm. ---
knob_across = 58.4    # MEASURED largest width of the seven-lobed knob
knob_h = 52.7         # MEASURED
knob_gap = 25.6       # MEASURED underside of the knob to the top of the collar
rod_d = 13.1          # MEASURED
brake_travel = 25.6   # MEASURED full press at the lowest resistance: the knob meets the collar
collar_d = 29.5       # PHOTO   black collar on the neck. It can move, so nothing clamps to it
# Heights below are down from the TOP OF THE COLLAR.
neck_top = 13.0       # PHOTO   top of the neck
neck_w = 34.0         # PHOTO   MEASURE THIS: neck width across the bike, just below the collar
neck_back = 17.8      # PHOTO   neck's back face there, from the rod's centre
neck_front = 17.4     # PHOTO   neck's front face there
bend = 50.0           # PHOTO   where the neck's back bends into the long slope
bend_w = 40.0         # GUESS   MEASURE THIS: width across the bike at the bend
bend_back = 28.2      # PHOTO   back face at the bend
saddle = 15.0         # PHOTO   lowest point between neck and front tube
saddle_y = 22.8       # PHOTO   its distance in front of the rod
front_slope = 35.0    # PHOTO   the front tube rises at this angle to the collar
rear_slope = 36.0     # PHOTO   the frame falls at this angle behind the bend
ridge_w = 38.0        # PHOTO   width of the frame in front and behind

# --- Motor --------------------------------------------------------------------
motor_w = 42.3        # KNOWN   NEMA 17 body
motor_boss_d = 22.0   # KNOWN
motor_boss_h = 2.0    # KNOWN
shaft_d = 5.0         # KNOWN
motor_len = 40.0      # ASSUMED 20 to 48
shaft_len = 24.0      # ASSUMED from the mounting face. 15 to 30
shaft_flat = True     # ASSUMED picks the pinion shown in the assembly; both export
shaft_across_flat = 4.5  # ASSUMED

# --- Gears --------------------------------------------------------------------
module = 1.5          # DESIGN
pressure_angle = 25.0  # DESIGN
addendum = 1.5        # DESIGN
dedendum = 1.9        # DESIGN
root_fillet = 0.4     # DESIGN
face = 10.0           # DESIGN
centre_extra = 0.25   # DESIGN  centre distance beyond tight mesh
tooth_tip_chamfer = 0.5    # DESIGN
tooth_edge_chamfer = 0.2   # DESIGN

# --- Red push knob ------------------------------------------------------------
knob_fit = 0.3        # DESIGN  a side, push knob to bike knob
grip_bite = 0.3       # DESIGN  the crush ribs are this much too tight, a side
push_wall = 4.7       # DESIGN
flutes = 24           # DESIGN  knurl. The ring's ridges run in every second groove
flute_r = 2.4         # DESIGN
ridge_r = 1.7         # DESIGN
slide = 0.5           # DESIGN  a side, push knob to ring
margin = 4.0          # DESIGN  free drop below brake_travel. The collar stops the knob first
proud = 5.0           # DESIGN  push knob still above the case at the lowest position

# --- Case ---------------------------------------------------------------------
wall = 3.0            # DESIGN
clear = 2.0           # DESIGN  gap to the frame where the case does not grip
gear_up = 36.0        # DESIGN  gears above the collar. Clears the front tube
clamp_h = 38.0        # DESIGN  clamp reaches this far below the collar
pad_t = 1.5           # DESIGN  grip strip round the neck: old inner tube, tape or card
ledge_t = 4.0         # DESIGN  between motor and gears
roof_t = 3.0          # DESIGN
run = 0.35            # DESIGN  a side, ring journal to roof
screw_hole, screw_tap, screw_head = 3.4, 2.8, 6.4   # DESIGN  M3. Cuts its own thread in the plastic
m3_hole, m3_nut = 3.4, 5.7                          # DESIGN  electronics box

# --- Electronics box ----------------------------------------------------------
box_l, box_w, box_h = 175.0, 88.0, 46.0  # DESIGN  inside
box_wall = 2.5        # DESIGN
estop_d = 22.3        # ASSUMED panel hole. Use 16.2 for a small e-stop
pd_w, pd_l = 24.0, 45.0      # ASSUMED bay for a trigger board up to 20 x 40
esp_w, esp_l = 32.0, 62.0    # ASSUMED bay for 30 and 38 pin boards to 58 x 30

# --- Check limits -------------------------------------------------------------
overlap_tol = 0.05    # mm3. More than this is a collision
mesh_tol = 0.01       # mm, surface error of the meshes used in the checks
bed = 220.0           # mm

# Values given on the command line (build.py --set) replace the ones above.
for _item in filter(None, os.environ.get("KNOB_TURNER_SET", "").split(";")):
    _k, _v = _item.split("=", 1)
    if _k not in globals() or _k.startswith("_"):
        raise SystemExit(f"unknown parameter: {_k}")
    _old = globals()[_k]
    if isinstance(_old, bool):
        globals()[_k] = _v.lower() in ("1", "true", "yes")
    else:
        globals()[_k] = type(_old)(_v)

# --- Derived. Do not edit. ----------------------------------------------------
base = -(knob_h + knob_gap)                   # top of the collar
# Knob outline traced from a photo: r = a + b cos 7t + c cos 14t, scaled to knob_across
_a, _b, _c = 27.73, 1.62, 0.36
_s = knob_across / 58.4
knob_r = (_a * _s, _b * _s, _c * _s)
knob_tip = sum(knob_r)                        # lobe tips
knob_d = 2 * knob_tip
drop = brake_travel + margin                  # lowest position that must be clear
cavity_r = knob_tip + knob_fit
push_r = cavity_r + push_wall
bore_r = push_r + 1.0                         # hole in the case for the push knob
ring_teeth = math.ceil((push_r + slide + 2.7 + dedendum) * 2 / module)
ring_pitch_r = module * ring_teeth / 2
ring_root_r = ring_pitch_r - dedendum
ring_tip_r = ring_pitch_r + addendum
journal_r = ring_root_r - .1
motor_half = motor_w / 2 + 0.2
pinion_teeth = math.ceil((bore_r + 1.6 + motor_half - ring_pitch_r) * 2 / module)
pinion_pitch_r = module * pinion_teeth / 2
pinion_tip_r = pinion_pitch_r + addendum
centre = ring_pitch_r + pinion_pitch_r + centre_extra
gear_z0 = base + gear_up
gear_z1 = gear_z0 + face
motor_face = gear_z0 - ledge_t - 0.4
motor_bot = motor_face - motor_len
roof_z = gear_z1 + 0.5
case_top = roof_z + roof_t
push_bot = gear_z0 - 1.0
floor_top = push_bot - drop                   # floor under the push knob
pocket_z = base - 3.5                         # deeper floor under the bike's knob, so the case never stops the brake
pocket_r = knob_tip + 2.0
clamp_bot = base - clamp_h
dome_top = max(case_top, motor_face + shaft_len + 3.5)   # cover over the motor shaft
push_top = max(case_top + drop + proud, dome_top + brake_travel + 5.0, 6.0)
shell_r = ring_tip_r + 0.6 + wall             # half the width at the knob
body_half = max(bend_w / 2 + pad_t + wall + .5, motor_half + wall)
col_back = centre + motor_half + 4.5          # screw columns, y
col_front = -(ring_tip_r + 0.6 + 4.5)


def neck(z):
    """Half width, back and front of the neck at height z."""
    t = min(1.2, max(0.0, (base - neck_top - z) / (bend - neck_top)))
    return (neck_w + (bend_w - neck_w) * t) / 2, neck_back + (bend_back - neck_back) * t, neck_front + 12 * t


def front_z(y):
    """Top of the front tube at y (negative is forward)."""
    return base - saddle + (-y - saddle_y) * math.tan(math.radians(front_slope))


def validate():
    """Stop with a plain message if a value is outside what the parts can take."""
    def need(ok, msg):
        if not ok:
            raise SystemExit("PARAMETER PROBLEM: " + msg)
    need(50 <= knob_across <= 66, "knob_across must be 50 to 66.")
    need(28 <= neck_w <= 46 and 28 <= bend_w <= 60, "neck_w must be 28 to 46 and bend_w 28 to 60.")
    need(20 <= motor_len <= 48, "motor_len must be 20 to 48.")
    need(18 <= shaft_len <= 30, "shaft_len must be 18 to 30.")
    need(push_bot <= -25, "the red knob would not reach far enough down the bike's knob. Lower gear_up.")
    need(push_bot - brake_travel >= front_z(-push_r) + 3, "the red knob would hit the front tube when pressed. Raise gear_up.")
    need(base + 12.5 - 3.2 >= front_z(-bore_r - 8.5) + 1.3 * clear, "the front screw would be too close to the front tube. Raise gear_up.")
