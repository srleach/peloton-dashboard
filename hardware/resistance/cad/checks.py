"""Fit checks with real boolean intersections (manifold3d) on fine meshes."""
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
    boxes = {n: np.array(M[n].bounding_box()) for n in names}
    bad, tested = [], 0
    for i, a in enumerate(names):
        for b in names[i + 1:]:
            if np.all(boxes[a][:3] <= boxes[b][3:]) and np.all(boxes[b][:3] <= boxes[a][3:]):
                tested += 1
                v = overlap(M[a], M[b])
                if v > tol:
                    bad.append(f"{a} / {b}: {v:.2f} mm3")
    rep.line(not bad, f"{tested} close pairs tested. " + ("; ".join(bad) or "No collisions"))

    def group(g):
        return join(M[n] for n in names if G[n] == g)
    knob, pin, slide, fixed = group("knob"), group("pinion"), group("slide"), group("fixed")
    gear = M["ring_gear"]
    c0 = p.centre
    drops = np.arange(-p.knob_lift, p.drop + .01, 2.5)
    step = 360 / p.ring_teeth

    def pinion_at(centre, turn):
        """Pinion turned to suit the ring gear turned by `turn` degrees, at a new centre distance."""
        return (pin.translate((-c0, 0, 0)).rotate((0, 0, -turn * p.ring_teeth / p.pinion_teeth))
                .translate((centre, 0, 0)))

    print("\n3. Brake stroke: knob group against everything that does not move with it")
    for centre in (p.centre0 + .1, c0, p.centre0 + p.slide_max):
        rest = slide.translate((centre - c0, 0, 0)) + fixed
        vol, small, at = 0.0, 1e9, 0
        pv = 0.0
        for d in drops:
            k = knob.translate((0, 0, -d))
            vol = max(vol, overlap(k, rest))
            g = gap(k, rest)
            if g < small:
                small, at = g, d
            pv = max(pv, overlap(k, pinion_at(centre, 0)))
        rep.line(vol <= tol and pv <= tol and small >= p.min_gap,
                 f"centres {centre:.1f}: {len(drops)} heights from {-drops[0]:+g} to {-drops[-1]:+g} mm. Largest "
                 f"overlap {vol:.3f} mm3 (pinion {pv:.3f}). Smallest gap {small:.2f} mm, at {-at:+g} mm")

    print("\n4. Turning the knob: gear and pinion turn together, 5 degree steps, full turn")
    near = slide.translate((p.centre0 + .1 - c0, 0, 0)) + fixed
    for d in sorted({-p.knob_lift, 0.0, p.brake_travel / 2, p.brake_travel, p.drop}):
        vol, small, pv = 0.0, 1e9, {}
        for a in range(0, 360, 5):
            k = knob.rotate((0, 0, a)).translate((0, 0, -d))
            vol = max(vol, overlap(k, near))
            small = min(small, gap(k, near))
            for e in (.1, .5, .9):
                pv[e] = max(pv.get(e, 0), overlap(k, pinion_at(p.centre0 + e, a)))
        rep.line(vol <= tol and small >= p.min_gap and max(pv.values()) <= tol,
                 f"height {-d:+6.1f}: overlap with fixed parts {vol:.3f} mm3, gap {small:.2f} mm; with the pinion at "
                 + ", ".join(f"+{e}: {v:.3f}" for e, v in pv.items()))

    print("\n5. Teeth")
    for e in (.1, .5, .9):
        v = max(overlap(gear.rotate((0, 0, t)), pinion_at(p.centre0 + e, t))
                for t in np.linspace(0, step, 24, endpoint=False))
        rep.line(v <= tol, f"one tooth in 24 steps, centres +{e}: overlap {v:.4f} mm3")
    v = max(overlap(gear.rotate((0, 0, t)), pinion_at(p.centre0 - .3, t)) for t in np.linspace(0, step, 6))
    rep.line(v > tol, f"control: centres 0.3 too close must collide, and does ({v:.1f} mm3)")
    lo, hi = p.teeth_bot + p.tooth_tip_chamfer, p.teeth_top - p.tooth_tip_chamfer
    def engaged(d):
        return min(hi, p.ring_face - d) - max(lo, -d)
    low = min(engaged(d) for d in drops if d >= 0)
    rep.line(low >= p.ring_face - .81 and engaged(-p.knob_lift) >= 10,
             f"face width in mesh: {engaged(0):.1f} mm at rest, {engaged(p.brake_travel):.1f} at full press, "
             f"{low:.1f} at the lowest check, {engaged(-p.knob_lift):.1f} at full lift (chamfered ends not counted)")
    park = min(gear.rotate((0, 0, t)).min_gap(pinion_at(p.centre0 + p.slide_max, 0), 10)
               for t in np.linspace(0, step, 8))
    rep.line(park > .5, f"parked at +{p.slide_max:g}: teeth are {park:.2f} mm apart")

    print("\n6. Space round the knob")
    still = slide + fixed
    zone = m3.Manifold.cylinder(300, p.keepout_r, p.keepout_r, 256).translate((0, 0, p.plate_top + 3.6))
    v = overlap(still, zone)
    rep.line(v <= tol, f"nothing fixed (pinion apart) within {p.keepout_r:g} mm of the axis above z "
                       f"{p.plate_top + 3.6:.1f}: {v:.3f} mm3")
    swept = [gear.translate((0, 0, -d)) for d in drops]
    low_gear = swept[-1]
    screws = join(M[n] for n in names if n.startswith(("motor_screw", "motor_washer")))
    want = [("arm of the bearing post", min(gap(g, M["bearing_post"]) for g in swept), 4.0),
            ("guard", min(gap(g, M["mesh_guard"]) for g in swept), 2.5),
            ("housing plate, gear at the lowest check", gap(low_gear, M["motor_housing"]), 9.5),
            ("pinion teeth, from the hub, teeth set 0.1 mm from tight",
             gap(M["hub_half_a"] + M["hub_half_b"], pinion_at(p.centre0 + .1, 0)), 1.2),
            ("motor screws, gear at the lowest check", gap(low_gear, screws), 6.0),
            ("frame tube, knob group at the lowest check",
             gap(knob.translate((0, 0, -p.drop)), M["tube"]), p.min_gap)]
    for t, g, need in want:
        rep.line(g >= need, f"gap to {t}: {g:.2f} mm (needs {need:g})")

    print("\n7. Fixed parts")
    for centre in (p.centre0 + p.slide_min, p.centre0 + p.slide_max):
        s = slide.translate((centre - c0, 0, 0))
        v = overlap(s, fixed) + overlap(pin.translate((centre - c0, 0, 0)), fixed)
        rep.line(v <= tol, f"motor, post and guard slid to {centre:g}: overlap with the mount {v:.3f} mm3")
    sweep = max(overlap(pinion_at(c0, a), still) for a in range(0, 360, 10))
    rep.line(sweep <= tol, f"pinion, its screws and bearing turn freely: overlap {sweep:.3f} mm3")
    ears = M["motor_housing"] ^ m3.Manifold.cube((p.ear_t + .5, 200, 90)).translate((p.x_ear, -100, -140))
    for t, b, need in (("housing ears", ears, 4), ("saddle", M["frame_saddle"], 4)):
        g = gap(M["support_brace"], b)
        rep.line(g >= need, f"brace to {t}: {g:.2f} mm (needs {need})")
    lowest = gap(knob.translate((0, 0, -p.drop)), fixed)
    rep.line(lowest >= p.min_gap, f"tube slope {p.tube_tilt:+g} degrees: lowest knob position to the tube, straps and "
             f"mount {lowest:.2f} mm (needs {p.min_gap:g})")

    print("\n8. A loose jaw cannot drop through the gear bore beside the knob")
    for s in p.jaw_sizes:
        k = max(45, s - 3)
        need = jaw_escape(s, k / 2)
        rep.line(need > .3, f"jaw {s} with a {k} mm knob: too thick by at least {need:.2f} mm in every position")

    check_hands(rep, M, still, pin, pinion_at)

    print("\n11. Electronics box")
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

    moving = sum(M[i.name].volume() for i in items if i.group == "knob" and i.printed) * .00127
    steel = sum(M[i.name].volume() for i in items if i.group == "knob" and not i.printed and not i.bike) * .0078
    print(f"\nAdded to the knob: {moving:.0f} g of plastic if solid, {steel:.0f} g of screws and nuts "
          f"(the slicer's weights are lower)")


def check_hands(rep, M, still, pin, pinion_at):
    """A hand is not part of the model, so stand-ins are swept through the brake stroke."""
    tol = p.overlap_tol
    print("\n9. The rider's hand")
    top, steps = p.cap_top, np.arange(-p.knob_lift, p.drop + .01, 2.5)
    fixed = still + pin
    high = fixed.bounding_box()[5]
    rep.line(high <= p.fixed_top + .01, f"highest fixed point z {high:.2f}; palm at z {top - p.drop:.1f} at the lowest check")
    slab = m3.Manifold.cube((180, 90, 20), True).translate((0, 0, top + 10))
    worst = max(overlap(slab.translate((sx, sy, -d)).rotate((0, 0, a)), fixed)
                for d in steps for a in range(0, 180, 30) for sx in (-40, 0, 40) for sy in (-25, 25))
    rep.line(worst <= tol, f"flat hand, 180 x 90 mm, 6 directions, 6 offsets, down {p.drop:g} mm: overlap {worst:.3f} mm3")
    # fingers drooping 15 degrees outside the cap, out to 110 mm
    r, fall = p.cap_r, (110 - p.cap_r) * np.tan(np.radians(15))
    droop = m3.Manifold.cylinder(fall, 110, r, 128).translate((0, 0, top - fall)) - m3.Manifold.cylinder(
        fall + 1, 110 - .1, r - .1, 128).translate((0, 0, top - fall - .5))
    down = [d for d in steps if d <= p.brake_travel]
    worst = max(overlap(droop.translate((0, 0, -d)), fixed) for d in down)
    rep.line(worst <= tol, f"fingers drooping 15 degrees, full {p.brake_travel:g} mm press: overlap {worst:.3f} mm3")
    grip = m3.Manifold.cylinder(25, r + 16, r + 16, 128) - m3.Manifold.cylinder(25, r, r, 128)
    grip = grip.translate((0, 0, top - 25))
    worst = max(overlap(grip.translate((0, 0, -d)), fixed) for d in down)
    g = gap(grip, fixed)
    rep.line(worst <= tol and g >= 15, f"fingers 16 mm thick and 25 mm deep round the cap: overlap {worst:.3f} mm3 over "
             f"the press, gap {g:.1f} mm at rest")

    print("\n10. Collar stuck: gear, hub and jaws held still while the cap pushes the knob down")
    moves = M["knob"] + M["palm_cap"]
    collar = join(m for n, m in M.items() if n.startswith(("ring_gear", "hub_", "jaw_")))
    for at in (0.0, p.brake_travel / 2):
        rest = collar.translate((0, 0, -at)) + fixed
        v = max(overlap(moves.translate((0, 0, -d)), rest) for d in np.arange(at, p.brake_travel + 2.01, 1))
        rep.line(v <= tol, f"stuck at {-at:+g} mm: knob and cap go on to -{p.brake_travel + 2:g} mm, overlap {v:.3f} mm3")
    up = overlap(M["palm_cap"].translate((0, 0, 3)), collar)
    rep.line(up > 1, f"control: the cap cannot lift 3 mm without bending its legs ({up:.1f} mm3)")
    print("      Drawing only. The friction of the jaws on the knob still has to be overcome. Test it.")


def jaw_escape(size, knob_r):
    """Smallest interference over all positions, jaw outline against bore and knob (both round)."""
    sec = to_manifold(to_trimesh(q.jaw(size))).slice((p.ring_face + p.knob_top_z) / 2 + 3)
    poly = np.concatenate([np.asarray(c) for c in sec.to_polygons()])
    a, b = poly, np.roll(poly, -1, axis=0)
    t = np.linspace(0, 1, 30)[:, None, None]
    edge = (a + (b - a) * t).reshape(-1, 2)
    best = 1e9
    for x in np.arange(-12, 12, .1):
        for y in np.arange(0, 12, .2):       # turning about the axis adds nothing: both are round
            r = np.hypot(edge[:, 0] + x, edge[:, 1] + y)
            best = min(best, max(r.max() - p.bore_r, knob_r - r.min()))
    return best
