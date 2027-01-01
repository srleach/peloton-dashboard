"""Every part of the knob turner, one function a part. See params.py for units and axes.

Turner parts are returned where they sit in the assembly. build.py turns them
to their print position. The gauges and the electronics box have their own axes.
"""
import math
from functools import lru_cache

import cadquery as cq
import numpy as np
from scipy.optimize import brentq
from scipy.spatial import ConvexHull

import params as p

DX = p.dx


# --- helpers ------------------------------------------------------------------
def box(x0, x1, y0, y1, z0, z1):
    return cq.Workplane("XY").box(x1 - x0, y1 - y0, z1 - z0, centered=False).translate((x0, y0, z0))


def cyl(r, pos, direction, length):
    """A cylinder from pos, along direction."""
    return cq.Workplane(obj=cq.Solid.makeCylinder(r, length, cq.Vector(*pos), cq.Vector(*direction)))


def zcyl(r, z0, z1, x=0.0, y=0.0):
    return cyl(r, (x, y, z0), (0, 0, 1), z1 - z0)


def ring(r0, r1, z0, z1, x=0.0, y=0.0):
    return zcyl(r1, z0, z1, x, y).cut(zcyl(r0, z0 - 1, z1 + 1, x, y))


def prism(plane, pts, a, b):
    """Polygon on a plane through the origin, extruded from a to b along its normal."""
    return cq.Workplane(plane).workplane(offset=a).polyline(pts).close().extrude(b - a)


def xz_prism(pts, y0, y1):
    """Polygon of (x, z) points, from y0 to y1."""
    return prism("XZ", pts, -y1, -y0)


def slot_z(x0, x1, y, width, z0, z1):
    """Vertical-walled slot along X. x0 and x1 are the end centres."""
    s = zcyl(width / 2, z0, z1, x0, y)
    if x1 - x0 > 1e-6:
        s = s.union(box(x0, x1, y - width / 2, y + width / 2, z0, z1)).union(
            zcyl(width / 2, z0, z1, x1, y))
    return s


def hexagon(flats, pos, normal, flat_dir, length):
    """Hexagon prism. Two of its flats face +/- flat_dir."""
    n, f = cq.Vector(*normal).normalized(), cq.Vector(*flat_dir).normalized()
    plane = cq.Plane(origin=cq.Vector(*pos), xDir=n.cross(f), normal=n)
    return cq.Workplane(plane).polygon(6, flats / math.cos(math.pi / 6)).extrude(length)


def spin(wp, deg, x=0.0, y=0.0):
    return wp.rotate((x, y, 0), (x, y, 1), deg)


def polar(r, deg):
    return r * math.cos(math.radians(deg)), r * math.sin(math.radians(deg))


# --- gears --------------------------------------------------------------------
@lru_cache(maxsize=None)
def gear(teeth, z0, z1):
    """Full-depth involute gear with a tooth centred on +X. Backlash comes from the centres."""
    pa = math.radians(p.pressure_angle)
    rp = p.module * teeth / 2
    rb, rt, rr, rho = rp * math.cos(pa), rp + p.addendum, rp - p.dedendum, p.root_fillet

    def half_angle(r):
        a = math.acos(min(1.0, rb / max(r, rb)))
        return math.pi / (2 * teeth) + math.tan(pa) - pa - math.tan(a) + a

    radii = np.linspace(rr, rt, 4000)
    flank = np.array([[r * math.cos(half_angle(r)), -r * math.sin(half_angle(r))] for r in radii])

    def fillet_centre(beta):
        return np.array([math.cos(beta), -math.sin(beta)]) * (rr + rho)

    def miss(beta):
        return np.linalg.norm(flank - fillet_centre(beta), axis=1).min() - rho

    beta = brentq(miss, half_angle(rr) + 1e-4, math.pi / teeth)
    c = fillet_centre(beta)
    i = int(np.linalg.norm(flank - c, axis=1).argmin())
    foot = c * rr / (rr + rho)
    mid = c + rho * ((foot - c) + (flank[i] - c)) / np.linalg.norm((foot - c) + (flank[i] - c))
    start = radii[i]
    line_end = max(start, rb)
    curve = [(r * math.cos(half_angle(r)), -r * math.sin(half_angle(r)))
             for r in np.linspace(line_end, rt, 7)]

    def at(pt, k, flip=False):
        x, y = pt[0], -pt[1] if flip else pt[1]
        t = 2 * math.pi * k / teeth
        return x * math.cos(t) - y * math.sin(t), x * math.sin(t) + y * math.cos(t)

    w = cq.Workplane("XY").workplane(offset=z0).moveTo(*at(foot, 0))
    for k in range(teeth):
        w = w.threePointArc(at(mid, k), at(flank[i], k))
        if line_end > start + 1e-6:
            w = w.lineTo(*at(curve[0], k))
        w = w.spline([at(q, k) for q in curve[1:]], includeCurrent=True)
        w = w.threePointArc(at((rt, 0), k), at(curve[-1], k, True))
        w = w.spline([at(q, k, True) for q in curve[-2::-1]], includeCurrent=True)
        if line_end > start + 1e-6:
            w = w.lineTo(*at(flank[i], k, True))
        w = w.threePointArc(at(mid, k, True), at(foot, k, True))
        nxt = at(foot, k + 1)
        if k == teeth - 1:
            nxt = at(foot, 0)
        w = w.threePointArc(at((rr * math.cos(math.pi / teeth), rr * math.sin(math.pi / teeth)), k), nxt)
    g = w.close().extrude(z1 - z0)
    if p.tooth_edge_chamfer:
        g = g.faces("<Z or >Z").chamfer(p.tooth_edge_chamfer)
    t = p.tooth_tip_chamfer
    envelope = (cq.Workplane("XZ").polyline([(0, z0), (rt - t, z0), (rt + .1, z0 + t + .1),
                                             (rt + .1, z1 - t - .1), (rt - t, z1), (0, z1)])
                .close().revolve(360, (0, 0), (0, 1)))
    return g.intersect(envelope)


# --- parts on the knob --------------------------------------------------------
def ring_gear():
    g = gear(p.ring_teeth, 0, p.ring_face).cut(zcyl(p.bore_r, -1, 20))
    for a in p.hub_screw_angles:
        x, y = polar(p.hub_screw_r, a)
        g = g.cut(zcyl(p.m3_hole / 2, 2, 20, x, y))
        g = g.cut(spin(box(p.bore_r - 2, p.hub_screw_r + 3.3, -p.m3_nut / 2, p.m3_nut / 2, 3.6, 7.8), a))
    s = p.cap_leg_w / 2 + p.cap_fit
    for a in p.cap_angles:                          # lets the cap's hooks pass down if the collar jams
        g = g.cut(spin(box(p.bore_r - 3, p.cap_hook_r + p.cap_fit, -s, s, -1, 20), a))
    return g


HOOK_Z = 19.0  # the hook's catch starts here and slopes at 45 degrees


def _cap_channel():
    """(r, z) outline of the slot for a cap leg: wide below, with a 45 degree catch above."""
    r0, r1, r2 = p.bore_r - 3, p.cap_leg_r[1] + p.cap_fit, p.cap_hook_r + p.cap_fit
    z = HOOK_Z + .6
    return [(r0, 0), (r2, 0), (r2, z), (r1, z + r2 - r1), (r1, 60), (r0, 60)]


@lru_cache(maxsize=None)
def _hub():
    z0, z1 = p.ring_face, p.hub_top_z
    h = spin(ring(p.bore_r, p.hub_r, z0, z1), 90)   # puts the seam in the split, where it is cut away
    # round the top edge. No finger grips: hands belong on the palm cap
    r = 2.0
    prof = (cq.Workplane("XZ").moveTo(0, z0).lineTo(p.hub_r, z0).lineTo(p.hub_r, z1 - r)
            .radiusArc((p.hub_r - r, z1), -r).lineTo(0, z1).close().revolve(360, (0, 0), (0, 1)))
    h = h.intersect(spin(prof, 90))
    for a in p.jaw_angles:
        s = p.jaw_w / 2 + p.slide_fit
        h = h.cut(spin(box(p.bore_r - 3, 44, -s, s, z0 - 1, z1 + 1), a))
        nut = hexagon(p.m4_nut, (43.9, 0, p.jaw_screw_z), (1, 0, 0), (0, 1, 0), 3.7)
        nut = nut.union(box(43.9, 47.6, -p.m4_nut / 2, p.m4_nut / 2, p.jaw_screw_z, z1 + 1))
        h = h.cut(spin(nut, a)).cut(spin(cyl(p.m4_hole / 2, (43, 0, p.jaw_screw_z), (1, 0, 0), 12), a))
    s = p.cap_leg_w / 2 + p.cap_fit
    for a in p.cap_angles:
        h = h.cut(spin(xz_prism(_cap_channel(), -s, s), a))
    for a in p.hub_screw_angles:
        x, y = polar(p.hub_screw_r, a)
        h = h.cut(zcyl(p.m3_hole / 2, z0 - 1, z1 + 1, x, y)).cut(zcyl(3.25, 23, z1 + 1, x, y))
    return h


def hub_half_a():
    return _hub().intersect(box(0.2, 60, -60, 60, 0, 40))


def hub_half_b():
    return _hub().intersect(box(-60, -0.2, -60, 60, 0, 40))


V_JAW = math.radians(15)  # 150 degrees included


def jaw(size=None):
    """One jaw, at angle 0, for a knob of the given size."""
    size = p.knob_d if size is None else size
    r, y1, t = size / 2, p.jaw_w / 2, math.tan(V_JAW)
    apex = r / math.cos(V_JAW)
    top = p.knob_top_z + 3

    def face(back, z0, z1):
        a = apex + back
        return prism("XY", [(a, 0), (a - y1 * t, -y1), (p.jaw_rear_r, -y1),
                            (p.jaw_rear_r, y1), (a - y1 * t, y1)], z0, z1)

    b = face(p.pad_t, p.ring_face + .5, top)
    b = b.union(face(p.pad_t - 1.2, p.ring_face + .5, p.ring_face + 2.5))      # ledge under the pad
    lip = box(r - 6, p.jaw_rear_r, -y1, y1, p.knob_top_z, top)
    lip = lip.edges("|Y and <X and >Z").fillet(1.5).edges("|Y and <X and <Z").fillet(1.0)
    b = b.union(lip)
    b = b.edges("|Z and >X").chamfer(0.8)
    # a palm lands here when braking, so take the top corners off
    b = b.intersect(prism("YZ", [(-y1, 0), (y1, 0), (y1, top - 1), (y1 - 1, top), (1 - y1, top), (-y1, top - 1)],
                          0, 60))
    return b.cut(cyl(2.25, (p.jaw_rear_r - 1, 0, p.jaw_screw_z), (1, 0, 0), 5))


def jaw_pad(size=None):
    """TPU pad, glued in the jaw's shallow V. Fits every jaw."""
    size = p.knob_d if size is None else size
    a, y1, t = size / 2 / math.cos(V_JAW), p.jaw_w / 2, math.tan(V_JAW)
    b = a + p.pad_t
    return prism("XY", [(a, 0), (a - y1 * t, -y1), (b - y1 * t, -y1), (b, 0), (b - y1 * t, y1),
                        (a - y1 * t, y1)], p.ring_face + 2.7, p.knob_top_z - .2)


def palm_cap():
    """The rider presses and turns this. It stands on the knob between the jaws.

    Its legs turn the hub but slide freely down through the hub and gear. So a press reaches
    the knob even if the collar is stuck. Small hooks stop the cap lifting off.
    """
    top, r, w = p.cap_top, p.cap_r, p.cap_leg_w / 2
    b = (cq.Workplane("XZ").moveTo(0, top - 3.5).lineTo(r - 3, top - 3.5).lineTo(r - 3, top - p.cap_rim_h)
         .lineTo(r, top - p.cap_rim_h).lineTo(r, top - 2.5).radiusArc((r - 2.5, top), -2.5).lineTo(0, top)
         .close().revolve(360, (0, 0), (0, 1)))
    b = spin(b, 30)
    for k in range(18):                             # shallow grip flutes, below the rounded edge
        x, y = polar(r + 3.2, 20 * k)
        b = b.cut(zcyl(4, top - p.cap_rim_h - 1, top - 3.5, x, y))
    r0, r1 = p.cap_leg_r
    for a in p.cap_angles:
        b = b.union(spin(box(0, 33, -3, 3, p.cap_foot, top - 3), a))
        h = p.cap_hook_r
        leg = xz_prism([(r0, top - 3), (r0, 13.5), (r1 - .8, 13.5), (h, 13.5 + h - r1 + .8), (h, HOOK_Z),
                        (r1, HOOK_Z + h - r1), (r1, top - 3)], -w, w)
        b = b.union(spin(leg, a))
    return b.union(zcyl(7, p.cap_foot, top - 3)).clean()


# --- drive --------------------------------------------------------------------
HUB_Z = (p.teeth_bot - 9, p.teeth_bot)
SET_Z = p.teeth_bot - 4.5


def _pinion_blank():
    """Pinion on the Z axis, before its shaft bore is cut."""
    g = gear(p.pinion_teeth, p.teeth_bot, p.teeth_top)
    g = g.union(zcyl(11, *HUB_Z).faces("<Z").chamfer(.5))
    g = g.cut(zcyl(p.bearing_d / 2 + .025, p.teeth_top - p.bearing_w, p.teeth_top + 1))
    z = p.teeth_top - p.bearing_w
    g = g.cut(zcyl(5, p.teeth_top - 10, p.teeth_top))
    # 45 degree cone under the seat, so the seat is only 1 mm of overhang when printed upside down
    g = g.cut(cq.Workplane(obj=cq.Solid.makeCone(5, 7, 2, cq.Vector(0, 0, z - 2))))
    mouth = cq.Workplane(obj=cq.Solid.makeCone(p.bearing_d / 2 + .025, p.bearing_d / 2 + .525, .5,
                                             cq.Vector(0, 0, p.teeth_top - .5)))
    g = g.cut(mouth)
    for a in (0, 90):
        g = g.cut(spin(cyl(p.m3_hole / 2, (1, 0, SET_Z), (1, 0, 0), 15), a))
        g = g.cut(spin(box(4.5, 7.1, -p.m3_nut / 2, p.m3_nut / 2, HUB_Z[0] - 1, SET_Z + 3.5), a))
    return g


def _pinion(d_bore):
    top = HUB_Z[0] + 18
    bore = zcyl(p.shaft_d / 2 + .05, HUB_Z[0] - 1, top)
    if d_bore:
        flat = p.shaft_across_flat - p.shaft_d / 2 + .05
        bore = bore.intersect(box(-10, flat, -10, 10, -200, 200))
    return _pinion_blank().cut(bore)


def _place_pinion(g):
    return spin(g, 180 / p.pinion_teeth).translate((p.centre, 0, 0))


def pinion_round():
    return _place_pinion(_pinion(False))


def pinion_d():
    return _place_pinion(_pinion(True))


ARM_Z = (p.teeth_top + 1, p.teeth_top + 9)
GUARD_BOLT_Z = (-20.0, 0.0)


def bearing_post():
    """C shape in the YZ plane. Holds the pinion's top bearing."""
    z0, (a0, a1) = p.plate_top, ARM_Z
    x0 = 62.5 + DX
    foot = box(x0, 96 + DX, 20, 56, z0, z0 + 10).edges("|Z and >Y").chamfer(2)
    up = box(x0, 89 + DX, 20, 36, z0, a1)
    arm = box(x0, 82 + DX, -9, 36, a0, a1).edges("|X and <Y").chamfer(1.5)
    b = foot.union(up).union(arm).clean()
    fil = (prism("YZ", [(36, z0 + 10), (41, z0 + 10), (36, z0 + 15)], x0, 89 + DX)
           .cut(cyl(5, (x0 - 1, 41, z0 + 15), (1, 0, 0), 40)))
    gus = (prism("YZ", [(20, a0), (17, a0), (20, a0 - 3)], x0, 82 + DX)
           .cut(cyl(3, (x0 - 1, 17, a0 - 3), (1, 0, 0), 40)))
    b = b.union(fil).union(gus)
    c = p.centre
    b = b.cut(zcyl(2.6, a0 - 1, a1 + 1, c, 0))
    b = b.cut(hexagon(p.m5_nut, (c, 0, a0 - 1), (0, 0, 1), (1, 0, 0), 5.9))
    for x in (66, 82):
        b = b.cut(slot_z(x + DX, x + 8 + DX, 47, p.m4_hole, z0 - 1, z0 + 11))
    for z in GUARD_BOLT_Z:
        b = b.cut(cyl(p.m3_hole / 2, (x0 - 1, 28, z), (1, 0, 0), 40))
        b = b.cut(hexagon(p.m3_nut, (x0 - 1, 28, z), (1, 0, 0), (0, 1, 0), 4))
    return b


def mesh_guard():
    c = p.centre
    r0 = 89 + DX - c                                # its flat wall bolts to the post's back face
    r1 = r0 + 2.5
    zlo, zhi = p.teeth_bot - 5, p.fixed_top
    zroof = ARM_Z[1] + .25
    far = 60.0
    a = math.radians(-123)
    mid = math.radians(-61.5)
    sector = prism("XY", [(c, 0), (c + far * math.cos(a), far * math.sin(a)),
                          (c + 2 * far * math.cos(mid), 2 * far * math.sin(mid)), (c + far, 0)], zlo, zhi)
    shell = ring(r0, r1, zlo, zhi, c, 0).intersect(sector)
    side_wall = box(c + r0, c + r1, 0, 36, zlo, zhi).cut(
        box(c, c + 30, 19, 40, zlo - 1, p.plate_top + 11))
    roof = zcyl(r1, zroof, zhi, c, 0).union(box(c, c + r1, 0, 36, zroof, zhi)).union(
        box(62.5 + DX, c + r1, 0, 36, zroof, zhi))
    roof = roof.cut(zcyl(p.keepout_r + .7, zroof - 1, zhi + 1))
    roof = roof.cut(zcyl(5.5, zroof - 1, zhi + 1, c, 0))      # the pin's head sits in this hole
    brace = prism("XZ", [(c + r0, zroof), (c + r0 - 3, zroof), (c + r0, zroof - 3)], -19.5, 0)
    g = shell.union(side_wall).union(roof).union(brace).clean()
    for z in GUARD_BOLT_Z:
        g = g.cut(cyl(p.m3_hole / 2, (c + 10, 28, z), (1, 0, 0), 20))
    return g


# --- mount --------------------------------------------------------------------
def motor_housing():
    t, b, yi, yo = p.plate_top, p.plate_bot, p.motor_side_y, p.wall_out
    x0, x1 = 46 + DX, 98 + DX
    h = box(x0, x1, -46, 56, b, t)
    h = h.edges("|Z and >X").chamfer(3)
    h = h.union(box(64 + DX, 96 + DX, 41, 56, b - 4, b))
    for s in (-1, 1):
        ya, yb = sorted((s * yi, s * yo))
        w = xz_prism([(x0, b), (x1, b), (x1, b - 74), (60 + DX, b - 74), (60 + DX, b - 56),
                      (x0, b - 56)], ya, yb)
        # window: its pointed end is uppermost while printing
        w = w.cut(xz_prism([(57 + DX, b - 9), (89 + DX, b - 9), (89 + DX, b - 27),
                            (73 + DX, b - 43), (57 + DX, b - 27)], ya - 1, yb + 1))
        h = h.union(w)
        ea, eb = sorted((s * (yo - 1), s * 46))
        ear = box(x0, x0 + p.ear_t, ea, eb, b - 56, b)
        ear = ear.cut(cyl(p.m5_hole / 2, (x0 - 1, s * 36, p.ear_slot_z[1]), (1, 0, 0), 10))
        ear = ear.cut(cyl(p.m5_hole / 2, (x0 - 1, s * 36, p.ear_slot_z[0]), (1, 0, 0), 10))
        ear = ear.cut(box(x0 - 1, x0 + 9, s * 36 - p.m5_hole / 2, s * 36 + p.m5_hole / 2,
                          *p.ear_slot_z))
        h = h.union(ear)
        # 45 degree gussets: wall to plate, and ear to wall
        h = h.union(prism("YZ", [(s * (yo - .5), b + .5), (s * (yo + 4), b + .5), (s * (yo + 4), b),
                                 (s * yo, b - 4), (s * (yo - .5), b - 4)], x0, x1 - 3))
        h = h.union(prism("XY", [(x0 + p.ear_t - .5, s * (yo - .5)), (x0 + p.ear_t + 3, s * (yo - .5)),
                                 (x0 + p.ear_t + 3, s * yo), (x0 + p.ear_t, s * (yo + 3)),
                                 (x0 + p.ear_t - .5, s * (yo + 3))], b - 56, b))
    for x in (78, 94):                              # ribs under the post: they resist push along the tube
        h = h.union(prism("YZ", [(yo - .5, b + .5), (54, b + .5), (54, b - 2), (yo, b - 29), (yo - .5, b - 29)],
                          x + DX, x + 4 + DX))
    xa, xb = p.centre0 + p.slide_min, p.centre0 + p.slide_max
    h = h.cut(slot_z(xa, xb, 0, p.motor_boss_d + .6, b - 1, b + 2.4))
    h = h.cut(slot_z(xa, xb, 0, 8, b - 1, t + 1))
    for sx in (-1, 1):
        for sy in (-1, 1):
            q = p.motor_hole / 2
            h = h.cut(slot_z(xa + sx * q, xb + sx * q, sy * q, p.m3_hole, b - 1, t + 1))
    for x in (72, 88):
        h = h.cut(zcyl(p.m4_hole / 2, b - 10, t + 1, x + DX, 47))
        h = h.cut(hexagon(p.m4_nut, (x + DX, 47, b - 5), (0, 0, 1), (0, 1, 0), 6.4))
    h = h.cut(cyl(p.m5_hole / 2, (p.brace_top[0], -60, p.brace_top[1]), (0, 1, 0), 120))
    return h.cut(zcyl(3, b - 1, t + 1, 92 + DX, -40))


V_SADDLE = math.radians(10)  # 160 degrees included


def tilted(wp):
    """Slope a part with the tube. Higher on the -Y side, which is the brace side."""
    m = p.tube_mid_z
    return wp.rotate((0, 0, m), (1, 0, m), -math.degrees(p.tilt)) if p.tilt else wp


def brace_side(wp):
    """The brace side is +Y when the tube rises that way."""
    return wp.mirror("XZ") if p.tube_tilt > 0 else wp


def saddle_face_x():
    if p.tube_shape == "flat":
        return p.tube_w / 2 + p.rubber_t
    return p.v_apex(p.tube_w / 2, p.tube_h / 2)


def saddle_profile(back):
    """(x, z) outline of the saddle with its back at the given x."""
    f, m, h, c = saddle_face_x(), p.tube_mid_z, 25.0, 3.0
    d = 0 if p.tube_shape == "flat" else h * math.tan(V_SADDLE)
    return [(f, m), (f - d, m + h), (back - c, m + h), (back, m + h - c), (back, m - h + c),
            (back - c, m - h), (f - d, m - h)]


def saddle_bolt_seat():
    return saddle_face_x() + 4.2


def frame_saddle():
    b = xz_prism(saddle_profile(p.x_saddle_back), -73, 73)
    m = p.tube_mid_z
    for s in (-1, 1):
        ya, yb = sorted((s * 48, s * 70))
        b = b.cut(box(p.x_saddle_back - 2.5, p.x_saddle_back + 1, ya, yb, m - 40, m + 40))
        y = s * 36
        hole = None
        for d in (-1.25, 1.25):
            c = cyl(p.m5_hole / 2, (0, y + d, m), (1, 0, 0), 100)
            x = hexagon(p.m5_nut, (0, y + d, m), (1, 0, 0), (0, 0, 1), saddle_bolt_seat())
            hole = c.union(x) if hole is None else hole.union(c).union(x)
        hole = hole.union(box(0, 100, y - 1.25, y + 1.25, m - p.m5_hole / 2, m + p.m5_hole / 2))
        hole = hole.union(box(0, saddle_bolt_seat(), y - 1.25, y + 1.25, m - p.m5_nut / 2, m + p.m5_nut / 2))
        b = b.cut(hole)
    return b


def mount_shim(thick=2.0, wedge=0.0):
    """U-shaped shim for one bolt. Lies on z = 0 with its slot open toward -Y."""
    b = box(-11, 11, -23, 23, 0, 12).edges("|Z").chamfer(2)
    b = b.cut(slot_z(0, 0, 0, p.m5_hole + .3, -1, 20)).cut(box(-2.9, 2.9, -30, 0, -1, 20))
    top = thick + 46 * math.tan(math.radians(wedge))
    return b.intersect(prism("YZ", [(-23, 0), (23, 0), (23, top), (-23, thick)], -20, 20))


def support_brace():
    """Flat bar with its top bolt at the housing and a long slot at the tube end."""
    L, w = 98.0, 8.0
    b = box(0, L, -w, w, 0, 8).union(zcyl(w, 0, 8)).union(zcyl(w, 0, 8, L))
    b = b.faces("<Z or >Z").chamfer(.6)
    b = b.cut(zcyl(p.m5_hole / 2, -1, 9)).cut(slot_z(58, L, 0, p.m5_hole, -1, 9))
    (xt, zt), (xl, zl) = p.brace_top, p.brace_low
    b = b.rotate((0, 0, 0), (1, 0, 0), 90).translate((0, p.brace_y1, 0))   # now y0..y1, along X
    return b.rotate((0, 0, 0), (0, 1, 0), -math.degrees(math.atan2(zl - zt, xl - xt))).translate((xt, 0, zt))


def foot_face_z():
    return p.tube_mid_z - p.foot_face


def foot_profile():
    f, w = foot_face_z(), .4 * p.tube_w
    d = 0 if p.tube_shape == "flat" else w * math.tan(V_SADDLE)
    z = f - 10
    return [(0, f), (w, f + d), (w, z + 2), (w - 2, z), (2 - w, z), (-w, z + 2), (-w, f + d)]


def brace_foot():
    """Drawn level, sloped with the tube, then cut square to the brace, with a square tab."""
    y0, zl = p.brace_y0, foot_face_z() - 10
    b = xz_prism(foot_profile(), -73, y0 + 20)
    # strap channel. Its outer end slopes at 45 degrees so it prints without support
    b = b.cut(prism("YZ", [(-48, zl - 1), (-48, zl + 2.5), (-69, zl + 2.5), (-71.5, zl), (-71.5, zl - 1)],
                    -60, 60))
    b = tilted(b).intersect(box(-100, 100, -200, y0, -400, 0))
    (x, z), zb = p.brace_low, p.foot_bot
    w, up = .4 * p.tube_w, 2 + 8 * math.tan(p.tilt)
    far = max(w - 2, x + 8)
    tab = xz_prism([(2 - w, zb + up), (far, zb + up), (far, min(zb, z + 8)), (x + 8, z), (x - 8, z),
                    (2 - w, zb)], y0 - 8, y0)
    b = b.union(tab).union(cyl(8, (x, y0 - 8, z), (0, 1, 0), 8))
    return b.cut(cyl(p.m5_hole / 2, (x, y0 - 20, z), (0, 1, 0), 40)).clean()


# --- electronics box. Inside corner at x = y = z = 0 --------------------------
LID_POSTS = [(4.5, 49, 1, 0), (70.5, 4.5, 0, 1), (170.5, 43, -1, 0), (92.5, 83.5, 0, -1)]


def _tie_bar(x, y, along_x=True):
    a, b = (7, 3) if along_x else (3, 7)
    t = box(x - a, x + a, y - b, y + b, -.5, 7)
    return t.cut(box(x - 3, x + 3, y - 9, y + 9, 0, 4) if along_x else box(x - 9, x + 9, y - 3, y + 3, 0, 4))


def electronics_box():
    L, W, H, t = p.box_l, p.box_w, p.box_h, p.box_wall
    b = box(-t, L + t, -t, W + t, -t, H).edges("|Z").fillet(3).cut(box(0, L, 0, W, 0, H + 1))
    for x in (40, 135):                                    # strap tabs on the long sides
        for s in (0, 1):
            y0, y1 = ((-t - 15, -t + .5), (W + t - .5, W + t + 15))[s]
            tab = box(x - 17, x + 17, y0, y1, -t, 2).edges("|Z and " + ("<Y", ">Y")[s]).fillet(4)
            yc = (-t - 8, W + t + 8)[s]
            b = b.union(tab).cut(box(x - 11, x + 11, yc - 2, yc + 2, -t - 1, 5))
    for x, y, ux, uy in LID_POSTS:
        b = b.union(box(x - 4.5, x + 4.5, y - 4.5, y + 4.5, -.5, H)).cut(zcyl(p.m3_hole / 2, H - 14, H + 1, x, y))
        n = box(-2.85, 2.85, -3.3, 12, H - 7.2, H - 4.2)
        n = n.rotate((0, 0, 0), (0, 0, 1), math.degrees(math.atan2(-ux, uy))).translate((x, y, 0))
        b = b.cut(n)
    # boards: low fences with tie holes, so no board size is fixed
    for y0, y1, x0, x1, holes in ((1.6, 4, 113, 165, (126, 152)), (36, 38.4, 113, 165, (126, 152)),
                                  (54, 56, 3, 43, (14, 32)), (80, 82, 3, 43, (14, 32))):
        b = b.union(box(x0, x1, y0, y1, -.5, 7))
        for x in holes:
            b = b.cut(box(x - 3, x + 3, y0 - 1, y1 + 1, .6, 3.4))
    b = b.union(box(110.5, 112.9, 12, 28, -.5, 7)).union(box(p.pd_l, p.pd_l + 2.4, 62, 74, -.5, 7))
    # driver pad: slots for M3 screws or ties, sunk underneath
    b = b.union(box(100, 165, 42, 86, -.5, 3))
    for y in (47, 58, 69, 80):
        for x0, x1 in ((105, 128), (137, 160)):
            b = b.cut(slot_z(x0, x1, y, 3.4, -t - 1, 5)).cut(slot_z(x0, x1, y, 7, -t - 1, .3))
    # openings
    b = b.cut(cyl(p.estop_d / 2, (-t - 1, 22, 23), (1, 0, 0), t + 1.01))
    b = b.cut(box(-t - 1, .01, 68 - 6.5, 68 + 6.5, 2, 10))
    b = b.cut(box(L - .01, L + t + 1, 20 - 7, 20 + 7, 1.5, 17.5))
    for x in (61, 80):                                     # cable exits with a pointed top
        b = b.cut(xz_prism([(x - 3.5, 5), (x + 3.5, 5), (x + 3.5, 9.5), (x, 13), (x - 3.5, 9.5)], W - 1, W + t + 1))
        b = b.union(_tie_bar(x, W - 12))
    for k in range(10):
        x = 104 + 6 * k
        b = b.cut(box(x, x + 2.5, W - 1, W + t + 1, 20, 40))
    for y in (50, 57, 64, 71, 78):                         # end vents. Their outer ends sit lower (+Y is down)
        b = b.cut(prism("XY", [(L - .1, y - .1), (L - .1, y + 2.4), (L + t + .1, y + 5.1), (L + t + .1, y + 2.6)], 12, 40))
    for txt, z in (("12 V", 27), ("MOTOR ONLY", 18)):
        plane = cq.Plane(origin=(-t, 68, z), xDir=(0, -1, 0), normal=(-1, 0, 0))
        b = b.union(cq.Workplane(plane).workplane(offset=-.3).text(txt, 5.5, 1.1, kind="bold"))
    return b


def electronics_lid():
    """No openings: sweat drips from above."""
    L, W, H, t = p.box_l, p.box_w, p.box_h, p.box_wall
    b = box(-t, L + t, -t, W + t, H, H + t).edges("|Z").fillet(3).faces(">Z").chamfer(.6)
    lip = box(.4, L - .4, .4, W - .4, H - 3, H).cut(box(2.4, L - 2.4, 2.4, W - 2.4, H - 4, H))
    for x, y, _, _ in LID_POSTS:
        lip = lip.cut(box(x - 5.2, x + 5.2, y - 5.2, y + 5.2, H - 4, H))
    b = b.union(lip)
    for x, y, _, _ in LID_POSTS:
        b = b.cut(zcyl(p.m3_hole / 2, H - 5, H + 5, x, y))
    return b


def board_envelopes():
    """Largest sizes the bays were drawn for. All ASSUMED; the boards were not measured."""
    return {
        "e-stop body, 40 dia x 65 deep": cyl(20, (.1, 22, 23), (1, 0, 0), 65),
        "PD trigger board, 40 x 20": box(.1, 40, 58, 78, 3.6, 15),
        "ESP32 board, 58 x 30": box(117, p.box_l - .1, 5, 35, 3.6, 25),
        "driver board, 60 x 42, with 25 above": box(102, 162, 43, 85, 3.1, 30),
    }


# --- fit gauges ---------------------------------------------------------------
def g1_caliper_beam():
    """Read the scale at the slider's left edge. Zero is the inner face of the fixed jaw."""
    b = box(-12, 132, 0, 18, 0, 3).union(box(-12, 0, -40, 1, 0, 3))
    b = b.edges("|Z and <X").chamfer(1.5)
    for k in range(101):
        b = b.cut(box(k - .2, k + .2, 18 - (8 if k % 10 == 0 else 6 if k % 5 == 0 else 4), 19, 2.6, 4))
    for k in range(0, 101, 10):
        b = b.cut(cq.Workplane("XY").workplane(offset=2.6).center(k, 6).text(str(k), 5, 1))
    return b


def g1_caliper_slider():
    b = box(0, 25, -4, 22, -2.2, 5.6).union(box(0, 12, -40, -3, -2.2, 3))
    b = b.edges("|X").edges(">Y or <Y").chamfer(.6)
    return b.cut(box(-1, 26, -.2, 18.2, -.2, 3.3)).cut(box(-1, 7, 8, 18.2, 3, 7))


def g2_envelope():
    r = box(46 + DX, 101 + DX, -46, 56, 0, 1.2).edges("|Z and >X").fillet(4)
    r = r.cut(box(54 + DX, 93 + DX, -38, 48, -1, 2))
    return r.union(zcyl(p.keepout_r, 0, 1.2)).cut(zcyl(p.bore_r, -1, 2))


def g3_ring_arc():
    half = 180 / p.ring_teeth * 6
    g = gear(p.ring_teeth, 0, 8)
    x, y = polar(90, half)
    wedge = prism("XY", [(0, 0), (x, -y), (x, y)], -1, 9)
    g = g.intersect(wedge).cut(box(-1, p.ring_pitch_r - 12, -40, 40, -1, 9))
    return g.union(box(0, p.ring_pitch_r - 11, -7, 7, 0, 8)).union(zcyl(9, 0, 8)).cut(zcyl(2.55, -1, 9))


def g3_pinion_slice():
    return gear(p.pinion_teeth, 0, 8).cut(zcyl(2.55, -1, 9))


def g3_base():
    b = box(-11, p.centre + 11, -11, 11, 0, 4).edges("|Z").fillet(4)
    for x in (0, p.centre):
        b = b.union(zcyl(4.5, 4, 5, x)).union(zcyl(2.45, 4, 15, x).faces(">Z").chamfer(.5))
    return b


def g4_jaw_coupon():
    x, y = polar(90, 21)
    return _hub().intersect(prism("XY", [(0, 0), (x, -y), (x, y)], 0, 40))


# --- dummy parts for the assembly. Bought, or part of the bike ----------------
def bolt(d, length, pos, direction, head_d=0.0, head_h=0.0, hex_dir=None):
    """Shank from pos along direction; the head sits behind pos. Shank 0.1 under size."""
    v = cq.Vector(*direction).normalized()
    b = cyl((d - .1) / 2, pos, direction, length)
    if head_h:
        q = (cq.Vector(*pos) - v * head_h).toTuple()
        if hex_dir:
            b = b.union(hexagon(head_d, q, direction, hex_dir, head_h))
        else:
            b = b.union(cyl(head_d / 2, q, direction, head_h))
    return b


def nut(d, flats, thick, pos, direction, flat_dir):
    return hexagon(flats, pos, direction, flat_dir, thick).cut(
        cyl(d / 2, pos, direction, thick))


def knob():
    r, z1 = p.knob_d / 2, p.knob_top_z
    k = zcyl(r, z1 - p.knob_h, z1)
    for a in (60, 180, 300):
        x, y = polar(r + 14, a)
        k = k.cut(zcyl(16.5, -100, 100, x, y))
    return k.faces(">Z").edges().fillet(3)


def rod():
    return zcyl(p.rod_d / 2, -75, p.knob_top_z - p.knob_h + 1)


def rubber(foot=False):
    """Rubber sheet in the V of the saddle or the brace foot, trimmed to the tube."""
    k = p.rubber_t / (1 if p.tube_shape == "flat" else math.cos(V_SADDLE))
    if foot:
        pts, w = foot_profile(), .4 * p.tube_w
        line = [(-w, pts[6][1]), pts[0], (w, pts[1][1])]
        r = xz_prism(line + [(x, z + k) for x, z in reversed(line)], -73, p.brace_y0)
        r = r.intersect(box(1 - w, w - 1, -80, 0, -300, 0))
    else:
        pts = saddle_profile(p.x_saddle_back)
        line = [pts[1], pts[0], pts[6]]
        r = xz_prism(line + [(x - k, z) for x, z in reversed(line)], -73, 73)
        m = p.tube_mid_z
        r = r.intersect(box(-90, 90, -80, 80, m - 24, m + 24))
    return r


def _tube_points(extra=0.0, n=72):
    w, h, m = p.tube_w / 2 + extra, p.tube_h / 2 + extra, p.tube_mid_z
    if p.tube_shape == "flat":
        return [(-w, m - h), (w, m - h), (w, m + h), (-w, m + h)]
    return [(w * math.cos(t), m + h * math.sin(t)) for t in np.linspace(0, 2 * math.pi, n, endpoint=False)]


def tube():
    """3 mm wall, for the picture only. The real wall and hole were not measured."""
    if p.tube_shape == "flat":
        t, bore = xz_prism(_tube_points(), -95, 95), xz_prism(_tube_points(-3), -96, 96)
    else:
        t, bore = (cq.Workplane("XZ").workplane(offset=-95).center(0, p.tube_mid_z).ellipse(
            p.tube_w / 2 - k, p.tube_h / 2 - k).extrude(190) for k in (0, 3))
    return t.cut(bore).cut(zcyl(p.rod_d / 2 + 2, p.tube_mid_z, 0))


def strap(positive_y):
    """Stretched loop round the tube and saddle, and round the brace foot on the -Y side."""
    m, back = p.tube_mid_z, p.x_saddle_back
    pts = _tube_points(.1)
    front = saddle_profile(back)[1][0]
    pts += [(x, m + k * z) for k in (-1, 1) for x, z in ((front, 25), (back - 3, 25), (back - 2.5, 24.5))]
    if not positive_y:
        pts += [(k * .4 * p.tube_w, foot_face_z() - 7.5) for k in (-1, 1)]
    pts = np.array(pts)
    hull = [tuple(q) for q in pts[ConvexHull(pts).vertices]]
    y0, y1 = (49, 69) if positive_y else (-69, -49)
    inner = xz_prism(hull, y0, y1)
    wire = cq.Workplane("XZ").workplane(offset=-y1).polyline(hull).close().offset2D(p.strap_t)
    return wire.extrude(y1 - y0).cut(inner)


def motor():
    b, c, q = p.plate_bot, p.centre, p.motor_w / 2
    m = box(c - q, c + q, -q, q, b - p.motor_len, b).edges("|Z").chamfer(4)
    m = m.union(zcyl(p.motor_boss_d / 2, b, b + p.motor_boss_h, c))
    for sx in (-1, 1):
        for sy in (-1, 1):
            m = m.cut(zcyl(1.5, b - 5, b + 1, c + sx * 15.5, sy * 15.5))
    return m


def motor_shaft():
    b = p.plate_bot
    s = zcyl(p.shaft_d / 2, b + p.motor_boss_h, b + p.shaft_len)
    if p.shaft_flat:
        s = s.cut(box(p.shaft_across_flat - p.shaft_d / 2, 9, -9, 9, b + 5, b + 99))
    return _place_pinion(s)


def bearing():
    z = p.teeth_top - p.bearing_w
    return ring(p.bearing_bore / 2, p.bearing_d / 2, z, p.teeth_top, p.centre, 0)
