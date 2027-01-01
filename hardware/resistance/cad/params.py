"""All dimensions for the knob turner, draft 1. Units: mm and degrees.

KNOWN    a published standard size (NEMA 17, M3, 625 bearing).
ASSUMED  a guess. Nobody has measured it. Measure it before printing large parts.
DESIGN   chosen here. Change it with care.

Axes: Z is the knob axis, up. Z = 0 is the underside of the ring gear at rest.
X points from the knob to the motor. Y runs along the frame tube.

Try a value without editing this file:
    python build.py --set tube_w=55 --set tube_shape=flat --out /tmp/try
"""
import math
import os

# --- Bike. NONE of these were measured. ---------------------------------------
knob_d = 60.0         # ASSUMED across the gripped side. Jaw sets cover 45 to 68
knob_h = 30.0         # ASSUMED knob height. Display only; no part depends on it
knob_top_z = 30.0     # DESIGN  top of the knob. Fixed datum: the jaws hang from it
rod_d = 12.0          # ASSUMED display only
brake_travel = 25.0   # ASSUMED how far the knob presses down. Over 25 changes the parts
knob_lift = 5.0       # ASSUMED rise of the knob over its turning range. 0 to 5
knob_turns = 4.0      # ASSUMED turns end to end. 2 to 6. No part depends on it
tube_shape = "round"  # ASSUMED "round" or "flat" (box tube)
tube_w = 50.0         # ASSUMED frame tube width, X. 30 to 60 round, 30 to 64 flat
tube_h = 50.0         # ASSUMED frame tube height, Z. 40 to 80
tube_mid_z = -85.0    # ASSUMED tube centre below the gear. See "Limits" in validate()
tube_tilt = 0.0       # ASSUMED tube slope along Y, -15 to 15. Cuts the brace foot to suit
side = 1              # DESIGN  +1 motor toward +X, -1 mirrors the turner parts

# --- Motor --------------------------------------------------------------------
motor_w = 42.3        # KNOWN   NEMA 17 body
motor_hole = 31.0     # KNOWN   NEMA 17 hole spacing, M3
motor_boss_d = 22.0   # KNOWN   NEMA 17 boss
motor_boss_h = 2.0    # KNOWN
shaft_d = 5.0         # KNOWN
motor_len = 48.0      # ASSUMED 34 to 48 fits as drawn
shaft_len = 24.0      # ASSUMED from the mounting face. Minimum 20
shaft_flat = True     # ASSUMED picks the pinion shown in the assembly; both export
shaft_across_flat = 4.5  # ASSUMED

# --- Gears --------------------------------------------------------------------
module = 2.0          # DESIGN
pressure_angle = 25.0  # DESIGN
pinion_teeth = 14     # DESIGN
ring_teeth = 56       # DESIGN  4:1. Use 64 if the tube is too wide for the saddle
addendum = 2.0        # DESIGN
dedendum = 2.5        # DESIGN
root_fillet = 0.5     # DESIGN
ring_face = 12.0      # DESIGN
centre_extra = 0.4    # DESIGN  set centre distance beyond tight mesh
tooth_tip_chamfer = 0.8   # DESIGN  cone on the tooth tips at both ends
tooth_edge_chamfer = 0.25  # DESIGN all round the tooth ends, against first-layer flare

# --- Clearances and hardware --------------------------------------------------
margin = 10.0         # DESIGN  extra free drop below brake_travel
slide_fit = 0.25      # DESIGN  a side
m3_hole, m4_hole, m5_hole = 3.4, 4.5, 5.5      # DESIGN
m3_nut, m4_nut, m5_nut = 5.7, 7.2, 8.2         # DESIGN  pocket across flats
strap_w = 20.0        # DESIGN
strap_t = 1.2         # ASSUMED strap thickness, display and checks
rubber_t = 3.0        # DESIGN  rubber between tube and mount
pad_t = 2.0           # DESIGN  jaw pad
shim_nom = 2.0        # DESIGN  shim in the nominal build
bearing_d, bearing_bore, bearing_w = 16.0, 5.0, 5.0  # KNOWN 625 bearing
slide_min, slide_max = -1.0, 5.0  # DESIGN motor slots, from tight mesh centre

# --- Knob connector -----------------------------------------------------------
bore_r = 37.5         # DESIGN  ring gear and hub bore
hub_r = 52.5          # DESIGN  leaves 4.9 mm of wall behind the jaw nuts
hub_top_z = 28.0      # DESIGN
hub_screw_r = 43.5    # DESIGN
hub_screw_angles = (-40, 40, -83, 83, 97, 150, 210, 263)  # DESIGN
jaw_angles = (0, 120, 240)     # DESIGN
jaw_sizes = (48, 54, 60, 66)   # DESIGN  each covers about +/-3 on diameter
jaw_w = 20.0          # DESIGN
jaw_rear_r = 41.5     # DESIGN  back of the jaw at its nominal size
jaw_screw_z = 20.0    # DESIGN

# --- Palm cap: what the rider presses and turns. It rests on the knob, not on the collar
cap_angles = (60, 180, 300)    # DESIGN  ribs and legs, between the jaws
cap_r = 41.0          # DESIGN  small enough for fingers to pass the guard
cap_pad_t = 1.0       # DESIGN  foam tape between the cap and the knob
cap_spare = 7.0       # DESIGN  palm height left above the fixed parts at the lowest position
cap_rim_h = 9.0       # DESIGN
cap_leg_w = 14.0      # DESIGN
cap_leg_r = (36.3, 39.6)  # DESIGN
cap_hook_r = 41.7     # DESIGN
cap_fit = 0.5         # DESIGN  a side, leg to hub. Loose on purpose

# --- Electronics box ----------------------------------------------------------
box_l, box_w, box_h = 175.0, 88.0, 46.0  # DESIGN  inside
box_wall = 2.5        # DESIGN
estop_d = 22.3        # ASSUMED panel hole. Use 16.2 for a small e-stop
pd_w, pd_l = 24.0, 45.0      # ASSUMED bay for a trigger board up to 20 x 40
esp_w, esp_l = 32.0, 62.0    # ASSUMED bay for 30 and 38 pin boards to 58 x 30

# --- Check limits -------------------------------------------------------------
overlap_tol = 0.05    # mm3. More than this is a collision
mesh_tol = 0.01       # mm, surface error of the meshes used in the checks
min_gap = 2.0         # mm, moving knob parts to fixed parts, except the pinion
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
pinion_pitch_r = module * pinion_teeth / 2
ring_pitch_r = module * ring_teeth / 2
ring_tip_r = ring_pitch_r + addendum
pinion_tip_r = pinion_pitch_r + addendum
centre0 = ring_pitch_r + pinion_pitch_r       # tight mesh
centre = centre0 + centre_extra               # as assembled
dx = centre0 - 70.0                           # moves the motor side for 64 teeth
drop = max(brake_travel, 25.0) + margin       # lowest position that must be clear
plate_top = -(drop + 10.0)
plate_bot = plate_top - 6.0                   # motor mounting face
teeth_bot = -drop
teeth_top = 16.0                              # covers a lift of 5
x_ear = 46.0 + dx
ear_t = 6.0
x_saddle_back = x_ear - shim_nom
saddle_t = x_saddle_back - tube_w / 2 - rubber_t
keepout_r = ring_tip_r + 2.0
fixed_top = teeth_top + 12.0                  # nothing fixed may be higher than this
jaw_top = knob_top_z + 3.0
cap_top = fixed_top + drop + cap_spare + .3 * dx
cap_foot = knob_top_z + cap_pad_t
motor_side_y = motor_w / 2 + 0.5              # inner face of the housing walls
wall = 5.0
wall_out = motor_side_y + wall
brace_y0, brace_y1 = -(wall_out + 8.0), -wall_out
brace_top = (78.0 + dx, plate_bot - 65.0)     # x, z of the bolt in the housing
tube_bot = tube_mid_z - tube_h / 2
tilt = math.radians(abs(tube_tilt))           # the brace goes on the side where the tube is higher
ear_slot_z = (plate_bot - 49.0, plate_bot - 9.0)   # bolt centres, lowest and highest


def v_apex(a, b, v=math.radians(10)):
    """Tube centre to the bottom of a 160 degree V, with rubber, for an a x b ellipse."""
    return (math.hypot(a * math.cos(v), b * math.sin(v)) + rubber_t) / math.cos(v)


foot_face = (tube_h / 2 + rubber_t) if tube_shape == "flat" else v_apex(tube_h / 2, tube_w / 2)
foot_bot = tube_mid_z - brace_y0 * math.tan(tilt) - (foot_face + 10.0) / math.cos(tilt)  # at the brace
saddle_bot = tube_mid_z - brace_y1 * math.tan(tilt) - 25.0 / math.cos(tilt)              # at the brace
# the bar (8 mm half width) must pass 5 mm under the saddle's back corner
_pass = (saddle_bot - 14.5 - brace_top[1]) / (brace_top[0] - x_saddle_back)
brace_low = (8.0, min(foot_bot - 7.6, plate_bot - 77.0, brace_top[1] + _pass * (brace_top[0] - 8.0)))
brace_len = math.dist(brace_top, brace_low)


def validate():
    """Stop with a plain message if a value is outside what the parts can take."""
    def need(ok, msg):
        if not ok:
            raise SystemExit("PARAMETER PROBLEM: " + msg)
    need(45 <= knob_d <= 68, "knob_d must be 45 to 68. A bigger knob needs a bigger bore.")
    need(tube_shape in ("round", "flat"), "tube_shape must be round or flat.")
    need(side in (1, -1), "side must be 1 or -1.")
    # Limits on the tube. The gear comes down to -drop, and its teeth reach 58 mm along the tube.
    need(abs(tube_tilt) <= 15, "tube_tilt must be -15 to 15.")
    half = max(tube_h / 2 + strap_t + .1, 25.0)
    high = tube_mid_z + ring_tip_r * math.tan(tilt) + half / math.cos(tilt)
    need(high <= -(drop + 6), f"the tube or strap reaches z {high:.1f} beside the gear, which needs "
         f"{-(drop + 6):.1f} or lower. The knob would hit it. Check tube_mid_z, tube_h and tube_tilt.")
    lo, hi = tube_mid_z - 36 * math.tan(tilt), tube_mid_z + 36 * math.tan(tilt)
    need(ear_slot_z[0] <= lo and hi <= ear_slot_z[1],
         f"the saddle bolts land at z {lo:.1f} and {hi:.1f}, but the housing slots cover "
         f"{ear_slot_z[0]:.0f} to {ear_slot_z[1]:.0f}.")
    need(saddle_t >= (10.5 if tube_shape == "round" else 9.0),
         "the tube is too wide for the saddle. Try ring_teeth=64.")
    need(34 <= motor_len <= 48, "motor_len must be 34 to 48.")
    need(shaft_len >= 20, "shaft_len must be 20 or more.")
    need(58 <= brace_len <= 98, "the brace cannot reach the tube. Change support_brace.")
    need(0 <= knob_lift <= 5, "knob_lift must be 0 to 5.")
    need(cap_top - cap_rim_h - jaw_top >= brake_travel + 2, "the palm cap is too low to brake with a jammed collar.")
    need(5 <= brake_travel, "brake_travel must be 5 or more.")
