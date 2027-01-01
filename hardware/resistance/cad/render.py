"""Shaded pictures with VTK, labelled with Pillow."""
import matplotlib
import numpy as np
import trimesh
import vtk
from PIL import Image, ImageDraw, ImageFont
from vtk.util.numpy_support import numpy_to_vtk, numpy_to_vtkIdTypeArray, vtk_to_numpy

import checks
import params as p
import parts

FONT = matplotlib.get_data_path() + "/fonts/ttf/DejaVuSans.ttf"
BOLD = matplotlib.get_data_path() + "/fonts/ttf/DejaVuSans-Bold.ttf"
INK, SOFT = (35, 38, 43), (110, 116, 124)
SS = 2  # drawn at twice the size, then reduced


def poly(mesh):
    d = vtk.vtkPolyData()
    pts = vtk.vtkPoints()
    pts.SetData(numpy_to_vtk(np.asarray(mesh.vertices, float), deep=1))
    f = np.asarray(mesh.faces, np.int64)
    cells = vtk.vtkCellArray()
    cells.SetCells(len(f), numpy_to_vtkIdTypeArray(np.c_[np.full(len(f), 3), f].ravel(), deep=1))
    d.SetPoints(pts)
    d.SetPolys(cells)
    return d


def scene(meshes, size, direction, up=(0, 0, 1), zoom=1.0, bounds=None, shift=(0, 0)):
    """meshes: [(trimesh, colour, opacity)]. Returns the picture and a world-to-pixel function."""
    ren = vtk.vtkRenderer()
    ren.SetBackground(1, 1, 1)
    for m, color, opacity in meshes:
        d = poly(m)
        n = vtk.vtkPolyDataNormals()
        n.SetInputData(d)
        n.SetFeatureAngle(30)
        n.SplittingOn()
        mp = vtk.vtkPolyDataMapper()
        mp.SetInputConnection(n.GetOutputPort())
        mp.ScalarVisibilityOff()
        a = vtk.vtkActor()
        a.SetMapper(mp)
        pr = a.GetProperty()
        pr.SetColor(*color)
        pr.SetOpacity(opacity)
        pr.SetAmbient(.28)
        pr.SetDiffuse(.72)
        pr.SetSpecular(.12)
        pr.SetSpecularPower(20)
        ren.AddActor(a)
        e = vtk.vtkFeatureEdges()
        e.SetInputData(d)
        e.SetFeatureAngle(32)
        e.ColoringOff()
        em = vtk.vtkPolyDataMapper()
        em.SetInputConnection(e.GetOutputPort())
        em.SetResolveCoincidentTopologyToPolygonOffset()
        em.SetRelativeCoincidentTopologyLineOffsetParameters(-1, -1)
        ea = vtk.vtkActor()
        ea.SetMapper(em)
        ea.GetProperty().SetColor(*(c * .45 for c in color))
        ea.GetProperty().SetLineWidth(1.3 * SS)
        ea.GetProperty().SetLighting(False)
        ea.GetProperty().SetOpacity(opacity)
        ren.AddActor(ea)
    win = vtk.vtkRenderWindow()
    win.SetOffScreenRendering(1)
    win.SetMultiSamples(4)
    win.SetSize(size[0] * SS, size[1] * SS)
    win.AddRenderer(ren)
    d = np.array(direction, float)
    d /= np.linalg.norm(d)
    cam = ren.GetActiveCamera()
    cam.ParallelProjectionOn()
    cam.SetFocalPoint(0, 0, 0)
    cam.SetPosition(*(d * 1000))
    cam.SetViewUp(*up)
    right = np.cross(up, d)
    right /= np.linalg.norm(right)
    v = np.cross(d, right)
    pts = np.concatenate([np.asarray(m.vertices) for m, _, _ in meshes]) if bounds is None else np.array(bounds)
    x, y = pts @ right, pts @ v
    mid = right * (x.min() + x.max()) / 2 + v * (y.min() + y.max()) / 2
    half = max((y.max() - y.min()) / 2, (x.max() - x.min()) / 2 * size[1] / size[0]) * 1.05 / zoom
    mid = mid - right * shift[0] * half - v * shift[1] * half
    cam.SetFocalPoint(*mid)
    cam.SetPosition(*(mid + d * 1000))
    cam.SetParallelScale(half)
    ren.ResetCameraClippingRange()
    for pos, k in (((.3, .5, 1), .62), ((-1, .2, .6), .32), ((1, -.3, .3), .18)):
        li = vtk.vtkLight()
        li.SetLightTypeToCameraLight()
        li.SetPosition(*pos)
        li.SetFocalPoint(0, 0, 0)
        li.SetIntensity(k * 1.1)
        ren.AddLight(li)
    win.Render()
    grab = vtk.vtkWindowToImageFilter()
    grab.SetInput(win)
    grab.ReadFrontBufferOff()
    grab.Update()
    o = grab.GetOutput()
    w, h, _ = o.GetDimensions()
    im = Image.fromarray(vtk_to_numpy(o.GetPointData().GetScalars()).reshape(h, w, -1)[::-1, :, :3].copy())
    im = im.resize(size, Image.LANCZOS)

    win.Finalize()

    def to_px(pt):
        q = np.array(pt, float) - mid
        return (size[0] / 2 + q @ right / half * size[1] / 2, size[1] / 2 - q @ v / half * size[1] / 2)
    return im, to_px


def title(im, text, sub):
    d = ImageDraw.Draw(im)
    d.text((40, 30), text, font=ImageFont.truetype(BOLD, 34), fill=INK)
    d.text((40, 78), sub, font=ImageFont.truetype(FONT, 21), fill=SOFT)


def callouts(im, labels, to_px, top=150, bottom=40):
    """labels: [(text, world point, 'L' or 'R')]. Lines never cross: labels keep the points' order."""
    d, f = ImageDraw.Draw(im), ImageFont.truetype(FONT, 22)
    W, H = im.size
    for s in "LR":
        col = sorted([(to_px(pt), t) for t, pt, k in labels if k == s], key=lambda q: q[0][1])
        ys = [q[0][1] for q in col]
        gap = 50
        for i in range(len(ys)):
            ys[i] = max(ys[i], top if i == 0 else ys[i - 1] + gap)
        for i in reversed(range(len(ys))):
            ys[i] = min(ys[i], H - bottom if i == len(ys) - 1 else ys[i + 1] - gap)
        for ((x, y), t), ly in zip(col, ys):
            w = d.textlength(t, font=f)
            tx = 40 if s == "L" else W - 40 - w
            ex = tx + w + 10 if s == "L" else tx - 10
            d.line([(ex, ly), (x, y)], fill=(255, 255, 255), width=5)
            d.line([(ex, ly), (x, y)], fill=INK, width=2)
            d.ellipse([x - 5, y - 5, x + 5, y + 5], fill=INK, outline=(255, 255, 255))
            d.text((tx, ly - 14), t, font=f, fill=INK)


def moved(m, v):
    m = m.copy()
    m.apply_translation(v)
    return m


def finish(im, path):
    if p.side < 0:
        d = ImageDraw.Draw(im)
        d.text((40, im.size[1] - 40), "Shown for side = +1. Your parts are mirrored.",
               font=ImageFont.truetype(FONT, 20), fill=(180, 40, 30))
    im.convert("P", palette=Image.ADAPTIVE, colors=255).save(path, optimize=True)


GUESS = "Every bike size here is a guess. The knob, rod and tube are stand-ins."


def all_images(items, plates, folder):
    T = {i.name: checks.to_trimesh(i.shape, .05, .15) for i in items}
    C = {i.name: i.color for i in items}
    group = {i.name: i.group for i in items}
    dx, c = p.dx, p.centre
    rod = checks.to_trimesh(parts.rod(), .05)
    rodc = (.6, .62, .65)

    # 1. assembly
    view = (.62, -1, .62)
    meshes = [(m, C[n], 1) for n, m in T.items()] + [(rod, rodc, 1)]
    im, px = scene(meshes, (1800, 1350), view, zoom=.94, shift=(0, -.05))
    title(im, "Knob turner, draft 1: assembled", GUESS)
    callouts(im, [
        ("palm cap: press and turn here", (-10, -12, p.cap_top), "L"), ("jaw, 3 off", (-18, -34, 33), "L"),
        ("split hub", (-20, -48.5, 22), "L"), ("ring gear", (-10, -57.5, 6), "L"),
        ("frame tube (bike)", (10, -90, p.tube_mid_z + 18), "L"),
        ("strap", (24, -60, p.tube_mid_z + 15), "L"),
        ("frame saddle", (40, -73, p.tube_mid_z - 5), "L"),
        ("brace foot", (12, -73, p.tube_bot - 7), "L"),
        ("mesh guard", (c + 8, -19, 5), "R"), ("bearing post", (94 + dx, 50, p.plate_top + 9), "R"),
        ("motor housing", (98 + dx, 10, p.plate_bot + 3), "R"),
        ("NEMA 17 motor", (c + 21, 5, p.plate_bot - 30), "R"),
        ("support brace", (55, p.brace_y0, -121), "R")], px)
    finish(im, folder / "assembly.png")

    # 2. section, at rest and pressed
    cut = {}
    for n, m in list(T.items()) + [("rod", rod)]:
        s = checks.to_manifold(m, n).trim_by_plane((0, 1, 0), 0.01)
        if not s.is_empty():

            o = s.to_mesh()
            cut[n] = trimesh.Trimesh(np.asarray(o.vert_properties)[:, :3], np.asarray(o.tri_verts))
    C["rod"], group["rod"] = rodc, "knob"
    bounds = [(-62, 0, -142), (112 + dx, 0, p.cap_top + 8)]
    out = Image.new("RGB", (2000, 1180), "white")
    for k, d in enumerate((0, p.brake_travel)):
        ms = [(moved(m, (0, 0, -d if group[n] == "knob" else 0)), C[n], 1) for n, m in cut.items()]
        im, px = scene(ms, (1000, 1030), (0, -1, 0), bounds=bounds)
        out.paste(im, (1000 * k, 150))
        dr = ImageDraw.Draw(out)
        dr.text((1000 * k + 40, 125), ("At rest", f"Knob pressed down {d:g} mm (ASSUMED full travel)")[k],
                font=ImageFont.truetype(BOLD, 24), fill=INK)
        f = ImageFont.truetype(FONT, 20)

        def note(t, pt, at, k=k, px=px, dr=dr, f=f):
            x, y = px(pt)
            tx, ty = px(at)
            x, y, tx, ty = x + 1000 * k, y + 150, tx + 1000 * k, ty + 150
            w = dr.textlength(t, font=f)
            dr.line([(x, y), (tx, ty)], fill=INK, width=2)
            dr.ellipse([x - 4, y - 4, x + 4, y + 4], fill=INK)
            dr.rectangle([tx - w / 2 - 5, ty - 14, tx + w / 2 + 5, ty + 14], fill="white", outline=SOFT)
            dr.text((tx - w / 2, ty - 12), t, font=f, fill=INK)
        if k == 0:
            note("ring gear", (-50, 0, 6), (-44, 0, -18))
            note("jaw and screw", (39, 0, 26), (66, 0, 48))
            note("palm cap stands on the knob", (-20, 0, p.cap_top - 2), (30, 0, p.cap_top + 9))
            note("tall pinion stays put", (c + 4, 0, -25), (88, 0, -66))
            note("top bearing", (c + 5, 0, p.teeth_top - 2), (100, 0, 38))
            note("motor", (c, 0, -85), (c, 0, -112))
            note("frame tube", (1.5 - p.tube_w / 2, 0, p.tube_mid_z), (-44, 0, p.tube_mid_z - 30))
            note("rubber", (p.tube_w / 2 + 1.5, 0, p.tube_mid_z), (18, 0, p.tube_mid_z - 42))
        else:
            note("gear has slid down the pinion", (57, 0, 6 - d), (8, 0, -50))
            note("palm stays above the fixed parts", (30, 0, p.cap_top - d), (45, 0, p.cap_top - d + 20))
    title(out, "How the brake stays free: cut through the knob and motor", GUESS)
    finish(out, folder / "section.png")

    # 3. exploded
    off = {"knob": (0, 0, 0), "ring_gear": (0, 0, -42), "hub_half_a": (30, 0, 32), "hub_half_b": (-30, 0, 32),
           "palm_cap": (0, 0, 75), "pinion": (66, 10, 58), "bearing": (66, 10, 80), "bearing_post": (130, 60, 45), "mesh_guard": (170, -150, 40),
           "motor_housing": (75, 0, -45), "motor": (75, 0, -125), "frame_saddle": (28, 0, -45),
           "tube": (0, 0, -45), "brace_foot": (0, 0, -85), "support_brace": (30, -45, -85)}
    show = []
    for n, m in T.items():
        v = off.get(n)
        if n.startswith("jaw_") and n.split("_")[-1].isdigit():
            a = np.radians(int(n.split("_")[-1]))
            r = 42 if "nut" not in n and "screw" not in n else 62
            r -= 14 if "pad" in n else 0
            v = (r * np.cos(a), r * np.sin(a), 75)
        elif n.startswith("mount_shim"):
            v = (48, 0, -45)
        if v is not None:
            show.append((moved(m, v), C[n], 1))
    im, px = scene(show, (1800, 1500), view, zoom=.92, shift=(0, -.05))
    title(im, "Exploded view (most screws and the straps left out)", GUESS)
    callouts(im, [
        ("palm cap", (-15, -25, p.cap_top + 75), "L"),
        ("jaws, pads and set screws", (-18 - 21, -32 - 36, 105), "L"),
        ("split hub, half b", (-32, -47, 50), "L"), ("knob (bike)", (-28, -8, 20), "L"),
        ("ring gear drops on in one piece", (-35, -46, -36), "L"),
        ("frame tube (bike)", (5, -90, p.tube_mid_z - 25), "L"),
        ("brace foot", (0, -73, p.tube_bot - 92), "L"),
        ("saddle", (68, -73, p.tube_mid_z - 45), "L"),
        ("mesh guard", (c + 185, -168, 30), "R"), ("pinion", (c + 76, -2, 50), "R"),
        ("625 bearing", (c + 71, 4, p.teeth_top + 80), "R"),
        ("bearing post", (219 + dx, 96, 10), "R"), ("motor housing", (173 + dx, 0, p.plate_bot - 42), "R"),
        ("motor", (c + 96, 0, p.plate_bot - 150), "R"), ("support brace", (80, p.brace_y0 - 45, -203), "R"),
        ], px)
    finish(im, folder / "exploded.png")

    # 4. contact sheet, each part as it sits on the print bed
    cols, cell = 6, (340, 300)
    rows = -(-len(plates) // cols)
    sheet = Image.new("RGB", (cols * cell[0] + 40, rows * cell[1] + 150), "white")
    tint = {"g": (.62, .66, .36), "e": (.60, .62, .66)}
    f, fb = ImageFont.truetype(FONT, 16), ImageFont.truetype(BOLD, 19)
    for k, (n, (w, count)) in enumerate(plates.items()):
        color = C.get(n) or (tint["g"] if n[0] == "g" else tint["e"] if n.startswith("elec") else
                            C["jaw_0"] if n.startswith("jaw_") and n != "jaw_pad" else (.3, .3, .33) if n == "jaw_pad"
                            else C["pinion"] if "pinion" in n else C["mount_shim_1"])
        m = checks.to_trimesh(w, .05, .15)
        flat = m.extents[2] < 9 and max(m.extents[:2]) > 20
        im, _ = scene([(m, color, 1)], (cell[0] - 20, cell[1] - 66), (-.45, -.7, 1.3) if flat else (-.6, -1, .85), zoom=.95)
        x, y = 20 + cell[0] * (k % cols), 130 + cell[1] * (k // cols)
        sheet.paste(im, (x + 10, y))
        d = ImageDraw.Draw(sheet)
        e = " x ".join(f"{v:.0f}" if v >= 10 else f"{v:.1f}" for v in m.extents)
        d.text((x + 14, y + cell[1] - 62), n + (f"  (print {count})" if count > 1 else ""), font=fb, fill=INK)
        d.text((x + 14, y + cell[1] - 38), e + " mm", font=f, fill=SOFT)
    title(sheet, "Printed parts, in print position", "Not to one scale. Print one jaw size only, and one of the two pinions. "
          "Print the g1 to g4 gauges first.")
    finish(sheet, folder / "parts.png")
