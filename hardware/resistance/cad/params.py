"""All dimensions for the knob turner, draft 2. Units: mm and degrees.

KNOWN    a published standard size (NEMA 17, M3).
ASSUMED  a guess. Nobody has measured it. Measure it before printing large parts.
DESIGN   chosen here. Change it with care.

Axes: Z is the knob axis, up. Z = 0 is the TOP of the knob at rest.
Y runs along the frame tube, toward the motor. X is across the bike, toward the knees.

Try a value without editing this file:
    python build.py --set tube_w=55 --set tube_shape=flat --out /tmp/try
"""
import math
import os

# --- Bike. NONE of these were measured. ---------------------------------------
knob_d = 60.0         # ASSUMED widest diameter of the knob. 40 to 75
knob_h = 30.0         # ASSUMED knob height
rod_d = 12.0          # ASSUMED display only
brake_travel = 25.0   # ASSUMED how far the knob presses down
knob_lift = 5.0       # ASSUMED rise of the knob over its turning range
tube_shape = "round"  # ASSUMED "round" or "flat" (box tube)
tube_w = 50.0         # ASSUMED frame tube width, X
tube_h = 50.0         # ASSUMED frame tube height, Z
tube_top_z = -70.0    # ASSUMED top of the tube, straight below the knob's centre
tube_tilt = 0.0       # ASSUMED tube slope. Positive if the tube rises toward the motor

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
margin = 10.0         # DESIGN  free drop below brake_travel
proud = 5.0           # DESIGN  push knob still above the case at the lowest position

# --- Case ---------------------------------------------------------------------
wall = 3.0            # DESIGN
pad_t = 1.5           # DESIGN  grip strip round the tube: old inner tube, tape or card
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
drop = brake_travel + margin                  # lowest position that must be clear
cavity_r = knob_d / 2 + knob_fit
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
tilt = math.radians(tube_tilt)
tube_mid0 = tube_top_z - tube_h / 2 / math.cos(tilt)   # tube centre under the knob
_k = math.tan(tilt)
crest = tube_top_z + max((centre - motor_half) * _k, (centre + motor_half) * _k)   # highest tube under the motor
_reach = tube_top_z + bore_r * abs(_k) + 2 + drop + knob_lift + 1    # lowest gear that the push knob can still fill
motor_face = max(crest + pad_t + 3.0 + motor_len, _reach - ledge_t - 0.3)   # a short motor is raised
motor_bot = motor_face - motor_len
gear_z0 = motor_face + ledge_t + 0.4
gear_z1 = gear_z0 + face
roof_z = gear_z1 + 0.5
case_top = roof_z + roof_t
push_bot = min(-15.0, gear_z0 - knob_lift - 1.0)
dome_top = max(case_top, motor_face + shaft_len + 3.5)   # cover over the motor shaft
push_top = max(case_top + drop + proud, dome_top + brake_travel + 8.0, 8.0)
shell_r = ring_tip_r + 0.6 + wall             # half the width at the knob
body_half = max(tube_w / 2 + pad_t + wall + .5, motor_half + wall)
col_front = centre + motor_half + 4.5         # screw columns, y
col_rear = -(ring_tip_r + 0.6 + 4.5)
tube_low = tube_mid0 - tube_h / 2 / math.cos(tilt) - pad_t    # underside under the knob


def validate():
    """Stop with a plain message if a value is outside what the parts can take."""
    def need(ok, msg):
        if not ok:
            raise SystemExit("PARAMETER PROBLEM: " + msg)
    need(40 <= knob_d <= 75, "knob_d must be 40 to 75.")
    need(tube_shape in ("round", "flat"), "tube_shape must be round or flat.")
    need(abs(tube_tilt) <= 25, "tube_tilt must be -25 to 25.")
    need(0 <= knob_lift <= 10, "knob_lift must be 0 to 10.")
    need(20 <= motor_len <= 48, "motor_len must be 20 to 48.")
    need(15 <= shaft_len <= 30, "shaft_len must be 15 to 30.")
    low = tube_top_z + bore_r * math.tan(abs(tilt)) + 2
    need(min(push_bot, -knob_h) - drop >= low,
         f"the knob comes down to z {min(push_bot, -knob_h) - drop:.1f}, but the tube is at {low:.1f}. "
         "Check tube_top_z and brake_travel.")
    need(case_top <= 25, f"the case would stand {case_top:.0f} mm above the knob. Use a shorter motor, "
         "or put the motor on the side where the tube is lower.")
