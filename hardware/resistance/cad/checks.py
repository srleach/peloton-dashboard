"""Fit checks with real boolean intersections (manifold3d) on fine meshes."""
import math

import manifold3d as m3
import numpy as np
import trimesh

import params as p
import parts as q


def to_trimesh(wp, tol=None, ang=0.1):
    verts, tris = [], []
    for s in wp.vals():
        v, t = s.tessellate(tol or p.mesh_tol, ang)
        n = len(verts)
        verts += [(a.x, a.y, a.z) for a in v]
        tris += [(a + n, b + n, c + n) for a, b, c in t]
    m = trimesh.Trimesh(np.array(verts), np.array(tris), process=False)
    m.merge_vertices(digits_vertex=5)
    return m


def to_manifold(mesh, name=""):
    m = m3.Manifold(m3.Mesh(np.asarray(mesh.vertices, np.float32), np.asarray(mesh.faces, np.uint32)))
    if m.status() != m3.Error.NoError or m.volume() <= 0:
        raise RuntimeError(f"{name}: not a clean solid ({m.status()})")
    return m


def join(ms):
    return m3.Manifold.batch_boolean(list(ms), m3.OpType.Add)


def overlap(a, b):
    return (a ^ b).volume()


def gap(a, b):
    """Shortest distance. Looks nearby first, which is far quicker."""
    for reach in (8, 30, 200):
        g = a.min_gap(b, reach)
        if g < reach:
            break
    return g


class Report:
    def __init__(self):
        self.failed = 0

    def line(self, ok, text):
        self.failed += not ok
        print(("PASS  " if ok else "FAIL  ") + text, flush=True)


def check_stls(rep, folder, names):
    """Reads the files back, so this tests what will be printed."""
    print(f"\n1. STL files: watertight, one body, positive volume, within {p.bed:g} mm")
    for name in names:
        f = folder / f"{name}.stl"
        m = trimesh.load_mesh(f)
        bodies = len(m.split(only_watertight=False))
        ok = m.is_watertight and m.is_winding_consistent and m.volume > 0 and bodies == 1
        ok = bool(ok and max(m.extents) <= p.bed and f.stat().st_size < 5e6)
        e = " x ".join(f"{v:.1f}" for v in m.extents)
        rep.line(ok, f"{name:18s} {e:22s} {m.volume / 1000:6.1f} cm3  {m.volume * .00127:5.1f} g solid PETG"
                     f"  {bodies} body  {f.stat().st_size / 1e6:.2f} MB")


def check_fit(rep, items):
    M = {i.name: to_manifold(to_trimesh(i.shape), i.name) for i in items}
    G = {i.name: i.group for i in items}
    names = list(M)
    tol = p.overlap_tol

    print(f"\n2. Assembled at rest: every pair of {len(names)} solids. Collision means more than {tol} mm3")
    bad = []
    for i, a in enumerate(names):
        for b in names[i + 1:]:
            v = overlap(M[a], M[b])
            if v > tol and {a, b} != {"knob", "push_knob"}:
                bad.append(f"{a} and {b} by {v:.2f} mm3")
    rep.line(not bad, "; ".join(bad) or "no collisions")
    v = overlap(M["knob"], M["push_knob"])
    rep.line(1 < v < 80, f"the crush ribs bite the bike's knob, as meant: {v:.0f} mm3")

    fixed = join(M[n] for n in names if G[n] == "fixed")
    case = M["case_left"] + M["case_right"]
    press = M["knob"] + M["push_knob"]
    ring = M["ring_gear"]
    drive = M["pinion"] + M["motor_shaft"]

    print("\n3. Brake press: bike knob and push knob move down. Ring, motor and case stay still")
    heights = [float(h) for h in np.append(np.arange(0.0, -p.brake_travel, -2.5), -p.brake_travel)]
    for dx, dy in ((0, 0), (.35, 0), (-.25, .25)):
        worst = max(overlap(press.translate((dx, dy, h)), ring + fixed + drive) for h in heights)
        rep.line(worst <= tol, f"{len(heights)} heights from 0 to -{p.brake_travel:g} mm, {math.hypot(dx, dy):.2f} mm off centre: "
                 f"overlap {worst:.3f} mm3")
    red = M["push_knob"]
    g = min(gap(red.translate((0, 0, h)), fixed) for h in (0, -p.brake_travel / 2, -p.brake_travel))
    rep.line(g >= .8, f"smallest gap from the red knob to the case, motor and frame: {g:.2f} mm (needs 0.8)")
    g = gap(red.translate((0, 0, -p.brake_travel)), M["frame"])
    rep.line(g >= 3, f"fully pressed, the red knob stays {g:.1f} mm off the front tube (needs 3, as the tube is scaled from a photo)")
    deep = p.brake_travel + 3                              # the collar can move, so do not rely on it as the stop
    v = overlap(press.translate((0, 0, -deep)), case + M["motor"] + ring + drive)
    rep.line(v <= tol, f"3 mm past the full press, neither knob touches the case or gears: overlap {v:.3f} mm3. The case never stops the brake")
    v = overlap(press.translate((0, 0, -p.brake_travel - 6)), case)
    rep.line(v > 1, f"control: 6 mm past the full press must touch, and does ({v:.0f} mm3)")
    left = p.push_top - p.drop - p.case_top
    rep.line(left >= p.proud - .01, f"{p.margin:g} mm past the full press, the push knob still stands {left:.1f} mm above the case")
    rep.line(p.push_bot < p.gear_z0, "the push knob fills the whole ring at rest")
    rep.line(gap(M["collar"] + M["rod"], case) >= 2, "the case does not touch the collar or the rod")
    rep.line(gap(ring + drive + M["motor"], M["frame"]) >= 5, f"gears and motor clear the frame by {gap(ring + drive + M['motor'], M['frame']):.1f} mm")
    rest = gap(M["knob"], join([M["push_knob"] ^ m3.Manifold.cylinder(40, 20, 20, 64)]))
    rep.line(rest < .02, f"the push knob stands on the bike's knob, so the press goes straight to it: gap {rest:.2f} mm")

    print("\n4. Turning")
    pitch = 360 / p.ring_teeth
    back = (0, -p.centre, 0)

    def turned(a, off=0.0):
        return ring.rotate((0, 0, a)), drive.translate(back).rotate((0, 0, -a * p.ring_teeth / p.pinion_teeth)).translate(
            (0, p.centre + off, 0))
    steps = [pitch * k / 12 for k in range(12)]
    for off in (-.15, 0, .5):
        worst = max(overlap(*turned(a, off)) for a in steps)
        rep.line(worst <= tol, f"teeth through one pitch, centres {off:+.2f} mm: overlap {worst:.4f} mm3")
    close = max(overlap(*turned(a, -.9)) for a in steps)
    rep.line(close > .5, f"control: centres 0.9 mm too close must collide, and do ({close:.1f} mm3)")
    worst = 0
    for k in range(24):
        r, d = turned(15.0 * k + .7 * k)
        worst = max(worst, overlap(r, fixed), overlap(d, case), overlap(press.rotate((0, 0, 15.7 * k)), fixed + r))
    rep.line(worst <= tol, f"ring, pinion and push knob through a full turn inside the case: overlap {worst:.3f} mm3")
    ahead = ring.rotate((0, 0, 4.0))
    v = overlap(ahead, M["push_knob"])
    rep.line(v > 1, f"control: the ring cannot turn 4 degrees without taking the push knob with it ({v:.0f} mm3)")
    rep.line(True, f"{p.ring_teeth}:{p.pinion_teeth} teeth, {p.ring_teeth / p.pinion_teeth:.2f} motor turns for each knob turn")

    print("\n5. Putting it together: each half slides in from its own side, with ring, motor and knob in place")
    inside = join([M["knob"], M["push_knob"], ring, drive, M["motor"], M["collar"], M["frame"]])
    for n, s in (("case_left", 1), ("case_right", -1)):
        worst = max(overlap(M[n].translate((s * d, 0, 0)), inside) for d in (.5, 2, 5, 10, 15, 20, 30, 45, 60))
        rep.line(worst <= tol, f"{n}: overlap on the way in {worst:.3f} mm3")
    g = (p.push_r + .3 - p.ridge_r) - p.knob_tip
    rep.line(g > 1, f"the ring passes over the bike's knob with {g:.1f} mm to spare a side")

    print("\n6. Knees and hands")
    bb = case.bounding_box()
    rep.line(bb[3] <= p.shell_r + .1, f"at the knob the case reaches {bb[3]:.1f} mm from the centre line; the bare knob reaches {p.knob_d / 2:.1f}")
    print(f"      Beside the motor it reaches {p.body_half:.1f} mm")
    print(f"      The red knob stands {p.push_top:.0f} mm above the bike's knob. The case runs from y {bb[1]:.0f} to {bb[4]:.0f}, so it ends {bb[4] - p.knob_d / 2:.0f} mm behind the knob")
    hand = to_manifold(to_trimesh(q.box(-90, 90, -45, 45, p.push_top, p.push_top + 20)))
    worst = 0
    for a in range(0, 180, 30):
        worst = max(worst, max(overlap(hand.rotate((0, 0, a)).translate((0, 0, -float(h))), fixed) for h in np.linspace(5, p.brake_travel, 4)))
    rep.line(worst <= tol, f"flat hand, 180 x 90 mm, 6 directions, pressed {p.brake_travel:g} mm: overlap with the case {worst:.3f} mm3")

    print("\n7. Screws: each needs solid plastic to bite in, clear of everything inside")
    for y, z in q.case_screws():
        hole = to_manifold(to_trimesh(q.cyl(p.screw_tap / 2 + 1.6, (0.1, y, z), (1, 0, 0), 9)))
        solid = overlap(hole, M["case_left"]) / (math.pi * ((p.screw_tap / 2 + 1.6) ** 2 - (p.screw_tap / 2) ** 2) * 9)
        head = to_manifold(to_trimesh(q.cyl(p.screw_head / 2, (-9, y, z), (1, 0, 0), 2.8)))
        rep.line(solid > .97 and overlap(head, fixed + ring + drive) < tol, f"screw at y {y:.0f}, z {z:.0f}: {100 * solid:.0f}% of a 1.6 mm wall round the thread")

    print("\n8. Grip on the neck")
    strip = to_manifold(to_trimesh(q.neck_solid(p.pad_t + .3))) - to_manifold(to_trimesh(q.neck_solid(p.pad_t)))
    zone = to_manifold(to_trimesh(q.box(-60, 60, -60, 60, p.clamp_bot, p.base - p.neck_top)))
    held = overlap(strip ^ zone, case) / (strip ^ zone).volume()
    rep.line(held > .5, f"the clamp backs {100 * held:.0f}% of the neck's surface over {p.clamp_h - p.neck_top:g} mm of height (needs 50)")

    print("\n9. Electronics box")
    base, lid = (to_manifold(to_trimesh(w)) for w in (q.electronics_box(), q.electronics_lid()))
    v = overlap(base, lid)
    rep.line(v <= tol, f"lid on box: overlap {v:.3f} mm3")
    for x, y, ux, uy in q.LID_POSTS:                       # an M3 nut slid in, centred on its screw hole
        n = q.hexagon(5.5, (x, y, p.box_h - 6.9), (0, 0, 1), (uy, -ux, 0), 2.4)
        v = overlap(to_manifold(to_trimesh(n)), base)
        rep.line(v <= tol, f"lid nut at {x:g}, {y:g}: overlap {v:.3f} mm3")
    for name, w in q.board_envelopes().items():
        m = to_manifold(to_trimesh(w))
        v = overlap(m, base + lid)
        rep.line(v <= tol, f"room for {name}: overlap {v:.3f} mm3")

    print(f"\nAdded to the bike's knob: about {M['push_knob'].volume() * .00127:.0f} g if solid")
