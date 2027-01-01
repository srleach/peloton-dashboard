"""Puts the parts together with stand-ins for the bike, motor and screws."""
import math
from dataclasses import dataclass

import cadquery as cq

import params as p
import parts as q

CAP = (.90, .88, .82)
RED, ORANGE, AMBER, BLUE, TEAL, GREY, STEEL, DARK, RUBBER = (
    (.78, .16, .15), (.93, .49, .19), (.97, .75, .28), (.20, .45, .72), (.22, .62, .60),
    (.62, .64, .67), (.75, .77, .80), (.25, .27, .30), (.16, .16, .18))


@dataclass
class Item:
    name: str
    shape: cq.Workplane
    group: str    # knob: moves with the knob. pinion, slide: move with the motor. fixed: bolted to the tube
    color: tuple
    printed: bool = False
    bike: bool = False


def assemble():
    items = []

    def add(name, shape, group, color, **kw):
        items.append(Item(name, shape, group, color, **kw))

    X, Y, Z = (1, 0, 0), (0, 1, 0), (0, 0, 1)
    DOWN = (0, 0, -1)
    c, dx = p.centre, p.dx

    # --- moves with the knob
    add("knob", q.knob(), "knob", RED, bike=True)
    add("ring_gear", q.ring_gear(), "knob", ORANGE, printed=True)
    add("hub_half_a", q.hub_half_a(), "knob", AMBER, printed=True)
    add("hub_half_b", q.hub_half_b(), "knob", AMBER, printed=True)
    jaw, pad = q.jaw(), q.jaw_pad()
    for a in p.jaw_angles:
        add(f"jaw_{a}", q.spin(jaw, a), "knob", BLUE, printed=True)
        add(f"jaw_pad_{a}", q.spin(pad, a), "knob", RUBBER, printed=True)
        z = p.jaw_screw_z
        add(f"jaw_screw_{a}", q.spin(q.bolt(4, 8, (p.jaw_rear_r - 1, 0, z), X), a), "knob", STEEL)
        add(f"jaw_nut_{a}", q.spin(q.nut(4, 7, 3.2, (44.3, 0, z), X, Y), a), "knob", STEEL)
    add("palm_cap", q.palm_cap(), "knob", CAP, printed=True)
    for a in p.hub_screw_angles:
        x, y = q.polar(p.hub_screw_r, a)
        t = q.polar(1, a + 90)
        add(f"hub_screw_{a}", q.bolt(3, 20, (x, y, 23), DOWN, 5.5, 3), "knob", STEEL)
        add(f"hub_nut_{a}", q.nut(3, 5.5, 2.4, (x, y, 5.4), Z, (*t, 0)), "knob", STEEL)

    # --- turns with the motor
    add("pinion", q.pinion_d() if p.shaft_flat else q.pinion_round(), "pinion", ORANGE, printed=True)
    flat = p.shaft_across_flat - p.shaft_d / 2 if p.shaft_flat else p.shaft_d / 2
    for a, r in ((0, flat), (90, p.shaft_d / 2)):
        s = q.bolt(3, 8, (r, 0, q.SET_Z), X)
        n = q.nut(3, 5.5, 2.4, (4.6, 0, q.SET_Z), X, Y)
        place = lambda w: q.spin(w, a + 180 / p.pinion_teeth).translate((c, 0, 0))  # noqa: E731, B023
        add(f"pinion_screw_{a}", place(s), "pinion", STEEL)
        add(f"pinion_nut_{a}", place(n), "pinion", STEEL)
    add("motor_shaft", q.motor_shaft(), "pinion", STEEL)
    add("bearing", q.bearing(), "pinion", STEEL)

    # --- slides with the motor when the centre distance is set
    add("motor", q.motor(), "slide", DARK)
    add("bearing_post", q.bearing_post(), "slide", TEAL, printed=True)
    add("mesh_guard", q.mesh_guard(), "slide", GREY, printed=True)
    top = q.ARM_Z[1]
    add("bearing_pin", q.bolt(5, 16, (c, 0, top), DOWN, 9.5, 2.75), "slide", STEEL)
    add("bearing_pin_nut", q.nut(5, 8, 4.0, (c, 0, q.ARM_Z[0] + .9), Z, X), "slide", STEEL)
    for sx in (-1, 1):
        for sy in (-1, 1):
            x, y = c + sx * 15.5, sy * 15.5
            add(f"motor_screw_{sx}_{sy}", q.bolt(3, 10, (x, y, p.plate_top + .5), DOWN, 5.5, 3), "slide", STEEL)
            add(f"motor_washer_{sx}_{sy}", q.ring(1.6, 3.5, p.plate_top, p.plate_top + .5, x, y), "slide", STEEL)
    for z in q.GUARD_BOLT_Z:
        add(f"guard_screw_{z:g}", q.bolt(3, 30, (91.5 + dx, 28, z), (-1, 0, 0), 5.5, 3), "slide", STEEL)
        add(f"guard_nut_{z:g}", q.nut(3, 5.5, 2.4, (63.1 + dx, 28, z), X, Y), "slide", STEEL)

    # --- bolted to the tube
    def sloped(w):
        return q.brace_side(q.tilted(w))
    add("tube", sloped(q.tube()), "fixed", (.33, .35, .38), bike=True)
    add("motor_housing", q.motor_housing(), "fixed", BLUE, printed=True)
    add("frame_saddle", sloped(q.frame_saddle()), "fixed", TEAL, printed=True)
    add("saddle_rubber", sloped(q.rubber()), "fixed", RUBBER)
    add("foot_rubber", sloped(q.rubber(foot=True)).intersect(
        q.brace_side(q.box(-200, 200, -200, p.brace_y0, -400, 0))), "fixed", RUBBER)
    for x in (72, 88):
        z = p.plate_top + 10
        add(f"post_washer_{x}", q.ring(2.15, 4.5, z, z + .8, x + dx, 47), "fixed", STEEL)
        add(f"post_screw_{x}", q.bolt(4, 25, (x + dx, 47, z + .8), DOWN, 7.6, 2.2), "fixed", STEEL)
        add(f"post_nylock_{x}", q.nut(4, 7, 5, (x + dx, 47, p.plate_bot + 1.4), DOWN, Y), "fixed", STEEL)
    shim = q.mount_shim(p.shim_nom)
    shim = shim.rotate((0, 0, 0), (1, 0, 0), 90).rotate((0, 0, 0), (0, 0, 1), 90)  # thickness along X
    t = math.copysign(p.tilt, p.tube_tilt)
    for s in (-1, 1):
        y, z = 36 * s, p.tube_mid_z + 36 * s * math.tan(t)
        add(f"mount_shim_{s}", sloped(shim.translate((p.x_saddle_back, y / math.cos(t), p.tube_mid_z))),
            "fixed", AMBER, printed=True)
        seat, out = q.saddle_bolt_seat(), p.x_ear + p.ear_t
        length = next(v for v in (20, 25, 30, 35, 40, 45, 50) if v >= out + 1 + 5.5 - seat)
        add(f"mount_bolt_{s}_M5x{length}",
            q.bolt(5, length, (seat, y, z), X, 8, 3.5, (0, -math.sin(t), math.cos(t))), "fixed", STEEL)
        add(f"mount_washer_{s}", q.cyl(5, (out, y, z), X, 1).cut(q.cyl(2.65, (out, y, z), X, 1)), "fixed", STEEL)
        add(f"mount_nut_{s}", q.nut(5, 8, 5, (out + 1, y, z), X, Z), "fixed", STEEL)
        add(f"strap_{s}", sloped(q.strap(s > 0)), "fixed", STEEL)
    add("support_brace", q.brace_side(q.support_brace()), "fixed", ORANGE, printed=True)
    add("brace_foot", q.brace_side(q.brace_foot()), "fixed", TEAL, printed=True)
    (x, z), (xl, zl) = p.brace_top, p.brace_low
    for name, w in (
            ("brace_bolt_top", q.bolt(5, 25, (x, -p.motor_side_y, z), (0, -1, 0), 9.5, 2.75)),
            ("brace_nut_top", q.nut(5, 8, 5, (x, p.brace_y0, z), (0, -1, 0), X)),
            ("brace_bolt_low", q.bolt(5, 25, (xl, p.brace_y1, zl), (0, -1, 0), 9.5, 2.75)),
            ("brace_nut_low", q.nut(5, 8, 5, (xl, p.brace_y0 - 8, zl), (0, -1, 0), X))):
        add(name, q.brace_side(w), "fixed", STEEL)
    return items


def print_parts():
    """name -> (solid in print position, how many to print, needs mirroring for side = -1)."""
    def turn(w, axis, deg):
        return w.rotate((0, 0, 0), axis, deg)
    X, Y = (1, 0, 0), (0, 1, 0)
    tab = -math.degrees(math.atan2(p.brace_low[1] - p.brace_top[1], p.brace_low[0] - p.brace_top[0]))
    out = {
        "ring_gear": (q.ring_gear(), 1, 1),
        "hub_half_a": (q.hub_half_a(), 1, 1),
        "hub_half_b": (q.hub_half_b(), 1, 1),
        **{f"jaw_{s}": (turn(q.jaw(s), X, 90), 3, 0) for s in p.jaw_sizes},
        "palm_cap": (turn(q.palm_cap(), X, 180), 1, 0),
        "jaw_pad": (q.jaw_pad(), 3, 0),
        "pinion_round": (turn(q.pinion_round(), X, 180), 1, 1),
        "pinion_d": (turn(q.pinion_d(), X, 180), 1, 1),
        "bearing_post": (turn(q.bearing_post(), Y, -90), 1, 1),
        "mesh_guard": (turn(q.mesh_guard(), X, 180), 1, 1),
        "motor_housing": (turn(q.motor_housing(), X, 180), 1, 1),
        "frame_saddle": (turn(q.frame_saddle(), Y, 90), 1, 1),
        "mount_shim_1mm": (q.mount_shim(1), 2, 0),
        "mount_shim_2mm": (q.mount_shim(2), 2, 0),
        "mount_wedge_1deg": (q.mount_shim(1, 1), 2, 0),
        "mount_wedge_2deg": (q.mount_shim(1, 2), 2, 0),
        "support_brace": (turn(turn(q.support_brace(), Y, -tab), X, -90), 1, 1),
        "brace_foot": (q.brace_side(q.brace_foot()).rotate((0, 0, 0), X, 90 if p.tube_tilt > 0 else -90), 1, 1),
        "electronics_box": (q.electronics_box(), 1, 0),
        "electronics_lid": (turn(q.electronics_lid(), X, 180), 1, 0),
        "g1_caliper_beam": (q.g1_caliper_beam(), 1, 0),
        "g1_caliper_slider": (q.g1_caliper_slider(), 1, 0),
        "g2_envelope": (q.g2_envelope(), 1, 1),
        "g3_ring_arc": (q.g3_ring_arc(), 1, 0),
        "g3_pinion_slice": (q.g3_pinion_slice(), 1, 0),
        "g3_base": (q.g3_base(), 1, 0),
        "g4_jaw_coupon": (q.g4_jaw_coupon(), 1, 0),
    }
    done = {}
    for name, (w, n, handed) in out.items():
        if handed and p.side < 0:
            w = w.mirror("YZ")
        bb = w.val().BoundingBox() if w.solids().size() == 1 else w.combine().val().BoundingBox()
        done[name] = (w.translate((-(bb.xmin + bb.xmax) / 2, -(bb.ymin + bb.ymax) / 2, -bb.zmin)), n)
    return done
