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


def hexagon(flats, pos, normal, flat_dir, length):
    """Hexagon prism. Two of its flats face +/- flat_dir."""
    n, f = cq.Vector(*normal).normalized(), cq.Vector(*flat_dir).normalized()
    plane = cq.Plane(origin=cq.Vector(*pos), xDir=n.cross(f), normal=n)
    return cq.Workplane(plane).polygon(6, flats / math.cos(math.pi / 6)).extrude(length)


def spin(wp, deg, x=0.0, y=0.0):
    return wp.rotate((x, y, 0), (x, y, 1), deg)


def polar(r, deg):
    return r * math.cos(math.radians(deg)), r * math.sin(math.radians(deg))


def slot_z(x0, x1, y, width, z0, z1):
    """Vertical-walled slot along X. x0 and x1 are the end centres."""
    s = zcyl(width / 2, z0, z1, x0, y)
    if x1 - x0 > 1e-6:
        s = s.union(box(x0, x1, y - width / 2, y + width / 2, z0, z1)).union(
            zcyl(width / 2, z0, z1, x1, y))
    return s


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
        try:
            g = g.faces("<Z or >Z").chamfer(p.tooth_edge_chamfer)
        except Exception:      # the CAD kernel cannot do this for some tooth counts. The tip cone below still helps
            pass
    t = p.tooth_tip_chamfer
    envelope = (cq.Workplane("XZ").polyline([(0, z0), (rt - t, z0), (rt + .1, z0 + t + .1),
                                             (rt + .1, z1 - t - .1), (rt - t, z1), (0, z1)])
                .close().revolve(360, (0, 0), (0, 1)))
    return g.intersect(envelope)


# --- parts that turn ----------------------------------------------------------
def _push_profile(z0, z1):
    b = zcyl(p.push_r, z0, z1)
    tool = None
    for k in range(p.flutes):
        x, y = polar(p.push_r + .4, 360 / p.flutes * k)
        c = zcyl(p.flute_r, z0 - 1, z1 + 1, x, y)
        tool = c if tool is None else tool.add(c)
    return b.cut(cq.Workplane(obj=cq.Compound.makeCompound(tool.vals())))


def push_knob():
    """The red part. It stands on the bike's knob: turn it, or press it to brake.
    The grooves are the grip, and they also let it slide down through the ring."""
    b = _push_profile(p.push_bot, p.push_top)
    edge = (cq.Workplane("XZ").polyline([(0, p.push_bot), (p.push_r - 1.2, p.push_bot), (p.push_r + 1, p.push_bot + 2.2),
            (p.push_r + 1, p.push_top - 4), (p.push_r - 3, p.push_top), (0, p.push_top)]).close().revolve(360, (0, 0), (0, 1)))
    b = b.intersect(edge)
    r = p.cavity_r
    hollow = zcyl(r, p.push_bot - 1, p.push_top - 4)
    for a in (0, 60, 120):                                 # ribs carry the push straight to the knob
        hollow = hollow.cut(spin(box(-r - 1, r + 1, -1.5, 1.5, 0, p.push_top), a))
    hollow = hollow.cut(ring(r - 6, r - 3, 0, p.push_top))
    b = b.cut(hollow)
    for k in range(9):                                     # crush ribs, with a lead-in
        x = r - p.knob_fit - p.grip_bite
        rib = xz_prism([(x, 1), (r + .5, 1), (r + .5, -13), (r, -13), (x, -10)], -.5, .5)
        b = b.union(spin(rib, 20 + 40 * k))
    for a in (7.5, 127.5, 247.5):                          # optional set screws from the printer's pulleys
        b = b.cut(spin(cyl(1.35, (r - 3, 0, -6), (1, 0, 0), 20), a))
    return b.clean()


def ring_gear():
    """Turns inside the case at a fixed height. The push knob slides through it."""
    g = gear(p.ring_teeth, p.gear_z0, p.gear_z1)
    g = g.union(zcyl(p.journal_r, p.gear_z1 - 1, p.case_top))
    g = g.cut(zcyl(p.push_r + p.slide, p.gear_z0 - 1, p.case_top + 1))
    for k in range(p.flutes // 2):
        x, y = polar(p.push_r + .3, 720 / p.flutes * k)
        g = g.union(zcyl(p.ridge_r, p.gear_z0, p.case_top, x, y))
    return g.clean()


def _pinion(flat):
    g = gear(p.pinion_teeth, p.gear_z0, p.gear_z1)
    bore = zcyl(p.shaft_d / 2 + .05, p.gear_z0 - 1, p.gear_z1 + 1)
    if flat:
        bore = bore.cut(box(p.shaft_across_flat - p.shaft_d / 2 + .05, 5, -5, 5, p.gear_z0 - 2, p.gear_z1 + 2))
    g = g.cut(bore)
    zm = (p.gear_z0 + p.gear_z1) / 2
    g = g.cut(cyl(1.35, (1, 0, zm), (1, 0, 0), 40))        # optional set screw
    for k in range(5):                                     # less plastic
        x, y = polar(p.pinion_pitch_r * .6, 36 + 72 * k)
        g = g.cut(zcyl(p.pinion_pitch_r * .17, p.gear_z0 - 1, p.gear_z1 + 1, x, y))
    return g


def _place(g):
    """Puts a gap of the pinion opposite a tooth of the ring."""
    pitch = 360 / p.ring_teeth
    off = 90 % pitch                                       # from the ring's nearest tooth to +Y, clockwise
    return spin(g, -90 + 180 / p.pinion_teeth + off * p.ring_teeth / p.pinion_teeth).translate((0, p.centre, 0))


def pinion_d():
    return _place(_pinion(True))


def pinion_round():
    return _place(_pinion(False))


# --- the case -----------------------------------------------------------------
def tilted(wp):
    return wp.rotate((0, 0, p.tube_mid0), (1, 0, p.tube_mid0), p.tube_tilt) if p.tube_tilt else wp


def outline(discs, step=6):
    """Smooth outline round some discs (r, y) on the centre line."""
    pts = np.array([(r * math.cos(t), y + r * math.sin(t)) for r, y in discs for t in np.radians(np.arange(0, 360, step))])
    return [tuple(pts[i]) for i in ConvexHull(pts).vertices]


def tube_solid(extra, y0, y1):
    w, h, m = p.tube_w / 2 + extra, p.tube_h / 2 + extra, p.tube_mid0
    if p.tube_shape == "flat":
        t = box(-w, w, y0, y1, m - h, m + h).edges("|Y").fillet(3)
    else:
        t = cq.Workplane("XZ").center(0, m).ellipse(w, h).extrude(y1 - y0).translate((0, y1, 0))
    return tilted(t)


def case_screws():
    """(y, z) of each screw. They run along X, through the left half into the right half."""
    low = -5.5
    rows = [(p.col_rear, p.case_top - 6), (p.col_rear, p.motor_face - 22),
            (p.col_front, p.case_top - 6), (p.col_front, p.motor_bot + 20)]
    for y in (p.col_rear + 2, p.centre / 2 - 2, p.col_front - 2):
        rows.append((y, p.tube_low + y * math.tan(p.tilt) + low))
    return rows


def _case():
    f, top, c = p.motor_face, p.case_top, p.centre
    y0, y1 = p.col_rear - 5, p.col_front + 5
    r2 = p.pinion_tip_r + .6 + p.wall
    # lower body round tube and motor, its underside parallel to the tube
    w, u = p.body_half, p.tube_low
    keel = xz_prism([(-w, u - p.wall + 12), (-13, u - p.wall), (-13, u - 11), (13, u - 11), (13, u - p.wall),
                     (w, u - p.wall + 12), (w, 200), (-w, 200)], y0 - 60, y1 + 60)
    b = box(-w, w, y0, y1, -300, f + p.ledge_t - 2).edges("|Z").fillet(14).intersect(tilted(keel))
    # skirt round the push knob's path, then the gear housing, tapering down to the body
    b = b.union(zcyl(p.bore_r + p.wall, p.tube_mid0, f))
    shape = outline([(p.shell_r, 0), (r2, c), (13, y0 + 12), (13, y1 - 12)])
    z = f - 3
    b = b.union(prism("XY", shape, z, top - 2)).union(
        cq.Workplane("XY").workplane(offset=top - 2).polyline(shape).close().extrude(2, taper=40))
    drop = max(p.shell_r - w, 4)
    low = [(min(max(x, -w), w), y) for x, y in shape]
    b = b.union(cq.Workplane("XY").workplane(offset=z).polyline(shape).close().workplane(offset=-drop).polyline(low).close().loft(ruled=True))
    b = b.union(box(-10, 10, y0, y0 + 11, p.tube_mid0, f)).union(box(-10, 10, y1 - 11, y1, p.tube_mid0, f))
    b = b.union(zcyl(9, top - 1, p.dome_top, 0, c))    # over the motor shaft

    b = b.cut(tube_solid(p.pad_t, y0 - 80, y1 + 80))
    b = b.cut(zcyl(p.bore_r, p.tube_mid0, f + p.ledge_t + 1))
    b = b.cut(zcyl(p.ring_tip_r + .6, f + p.ledge_t, p.roof_z)).cut(zcyl(p.pinion_tip_r + .6, f + p.ledge_t, p.roof_z, 0, c))
    b = b.cut(zcyl(p.journal_r + p.run, p.roof_z - 1, top + 9))
    h = p.motor_half
    b = b.cut(box(-h, h, c - h, c + h, p.motor_bot, f))
    b = b.cut(zcyl(p.motor_boss_d / 2 + .4, f - 1, f + p.ledge_t + 1, 0, c))
    b = b.cut(zcyl(p.shaft_d / 2 + 1, f, f + p.shaft_len + 1.5, 0, c))
    b = b.cut(box(-9, 9, c, y1 + 5, p.motor_bot, p.motor_bot + 13))          # motor plug and cable
    for y in (c - 12, c, c + 12):                                            # cooling
        b = b.cut(box(-90, 90, y - 2.5, y + 2.5, p.motor_bot + 4, f - 5))
    for y, z in case_screws():
        b = b.cut(cyl(p.screw_hole / 2, (-6.1, y, z), (1, 0, 0), 6.2)).cut(cyl(p.screw_head / 2, (-100, y, z), (1, 0, 0), 94))
        b = b.cut(cyl(p.screw_tap / 2, (0, y, z), (1, 0, 0), 12))
    return b.clean()


@lru_cache(maxsize=None)
def _half(s):
    return _case().intersect(box(0 if s > 0 else -200, 200 if s > 0 else 0, -300, 300, -300, 300))


def case_left():
    return _half(-1)


def case_right():
    return _half(1)


# --- electronics box ----------------------------------------------------------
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


def g2_tube_left():
    """A slice of the case. The pair should clamp the tube, with your grip strip in place."""
    y = p.col_front - 2
    return case_left().intersect(box(-200, 200, y - 6, y + 6, -400, p.motor_bot - 1))


def g2_tube_right():
    y = p.col_front - 2
    return case_right().intersect(box(-200, 200, y - 6, y + 6, -400, p.motor_bot - 1))


def g3_knob_ring():
    """A slice of the push knob. It should push onto the bike's knob and turn it without slipping."""
    return push_knob().intersect(zcyl(100, -13, -1))


# --- stand-ins: bought, or part of the bike ------------------------------------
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


def knob():
    return zcyl(p.knob_d / 2, -p.knob_h, 0).faces(">Z").edges().fillet(2)


def rod():
    return zcyl(p.rod_d / 2, p.tube_mid0 + 5, -p.knob_h)


def motor():
    f, h, c = p.motor_face, p.motor_w / 2, p.centre
    m = box(-h, h, c - h, c + h, p.motor_bot, f).edges("|Z").chamfer(4)
    m = m.union(zcyl(p.motor_boss_d / 2, f - 1, f + p.motor_boss_h, 0, c))
    return m.union(box(-8, 8, c + h - 1, c + h + 7, p.motor_bot + 1, p.motor_bot + 11))


def motor_shaft():
    s = zcyl(p.shaft_d / 2, p.motor_face + p.motor_boss_h, p.motor_face + p.shaft_len)
    if p.shaft_flat:
        s = s.cut(box(p.shaft_across_flat - p.shaft_d / 2, 5, -5, 5, p.gear_z0 - 1, 200))
    return _place(s)


def tube():
    return tube_solid(0, p.col_rear - 45, p.col_front + 45).cut(tube_solid(-3, -400, 400)).cut(
        zcyl(p.rod_d / 2 + 2, p.tube_mid0, 100))
