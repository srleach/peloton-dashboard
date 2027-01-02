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
    im.convert("P", palette=Image.ADAPTIVE, colors=255).save(path, optimize=True)


GUESS = "Knob measured. Neck and frame scaled from photos, so check them with the gauges first."


def all_images(items, plates, folder):
    T = {i.name: checks.to_trimesh(i.shape, .05, .15) for i in items}
    C = {i.name: i.color for i in items}
    group = {i.name: i.group for i in items}
    f0, top, c, ct = p.motor_face, p.push_top, p.centre, p.case_top

    # 1. assembly
    view = (1, .75, .5)
    im, px = scene([(m, C[n], 1) for n, m in T.items()], (1800, 1350), view, zoom=.9, shift=(0, -.05))
    title(im, "Knob turner, draft 3: assembled", GUESS)
    callouts(im, [
        ("red knob: turn it, or press to brake", (0, -20, top), "R"),
        ("gears inside", (20, -36, ct), "R"), ("front tube (bike)", (p.ridge_w / 2, -65, p.front_z(-65) - 12), "R"),
        ("case clamps round the neck", (p.body_half, 2, p.clamp_bot + 12), "R"),
        ("motor inside, behind the knob", (p.body_half, c, p.motor_bot + 20), "L"),
        ("frame (bike), toward the seat", (p.ridge_w / 2, 85, p.base - 105), "L")], px)
    finish(im, folder / "assembly.png")

    # 2. section along the bike, at rest and pressed
    cut = {}
    for n, m in T.items():
        s = checks.to_manifold(m, n).trim_by_plane((-1, 0, 0), -0.01)
        if not s.is_empty():
            o = s.to_mesh()
            cut[n] = trimesh.Trimesh(np.asarray(o.vert_properties)[:, :3], np.asarray(o.tri_verts))
    bounds = [(0, p.col_front - 16, p.clamp_bot - 30), (0, p.col_back + 16, top + 16)]
    W, H = 1000, 1000
    out = Image.new("RGB", (2 * W, H + 150), "white")
    for k, d in enumerate((0, p.brake_travel)):
        ms = [(moved(m, (0, 0, -d if group[n] == "press" else 0)), C[n], 1) for n, m in cut.items()]
        im, px = scene(ms, (W, H), (1, 0, 0), bounds=bounds)
        out.paste(im, (W * k, 150))
        dr = ImageDraw.Draw(out)
        dr.text((W * k + 40, 125), ("At rest", f"Pressed down {d:g} mm (full travel)")[k],
                font=ImageFont.truetype(BOLD, 24), fill=INK)
        f = ImageFont.truetype(FONT, 20)

        def note(t, pt, at, k=k, px=px, dr=dr, f=f):
            x, y = px(pt)
            tx, ty = px(at)
            x, y, tx, ty = x + W * k, y + 150, tx + W * k, ty + 150
            w = dr.textlength(t, font=f)
            dr.line([(x, y), (tx, ty)], fill=INK, width=2)
            dr.ellipse([x - 4, y - 4, x + 4, y + 4], fill=INK)
            dr.rectangle([tx - w / 2 - 5, ty - 14, tx + w / 2 + 5, ty + 14], fill="white", outline=SOFT)
            dr.text((tx - w / 2, ty - 12), t, font=f, fill=INK)
        if k == 0:
            note("red push knob", (0, 18, top - 3), (0, 62, top - 3))
            note("toothed ring", (0, 39, p.gear_z0 + 5), (0, 46, -10))
            note("pinion", (0, c + 12, p.gear_z0 + 5), (0, c + 28, -14))
            note("motor", (0, c, p.motor_bot + 20), (0, c, p.motor_bot + 20))
            note("bike's knob", (0, -8, -16), (0, -8, -16))
            note("collar", (0, -11, p.base - 6), (0, -42, p.base + 12))
            note("neck", (0, 13, p.base - 30), (0, 2, p.base - 30))
            note("case", (0, 27, p.base - 20), (0, 56, p.base - 34))
        else:
            note("the ring has not moved", (0, 39, p.gear_z0 + 5), (0, 62, -8))
            note("the press goes straight to the bike's knob", (0, -8, -d + 1), (0, 22, top - 2))
    title(out, "How the brake works: cut along the centre line of the bike", GUESS)
    finish(out, folder / "section.png")

    # 3. exploded
    off = {"push_knob": (0, 0, 120), "ring_gear": (0, 0, 78), "knob": (0, 0, 0), "rod": (0, 0, 0), "collar": (0, 0, 0), "pinion": (0, 0, 78),
           "motor": (0, 0, 22), "motor_shaft": (0, 0, 22), "case_left": (95, 0, 0), "case_right": (-95, 0, 0), "frame": (0, 0, 0)}
    im, px = scene([(moved(T[n], v), C[n], 1) for n, v in off.items()], (1900, 1500), view, zoom=.93, shift=(0, -.05))
    title(im, "Exploded view (screws left out)", GUESS)
    callouts(im, [
        ("red push knob", (20, -28, top + 100), "R"), ("toothed ring", (30, -28, p.gear_z0 + 83), "R"),
        ("bike's knob", (22, -18, -18), "R"), ("case, left half", (95 + p.body_half, 2, p.clamp_bot + 12), "R"),
        ("pinion", (10, c + 10, p.gear_z0 + 83), "L"), ("motor", (10, c + 21, f0 + 5), "L"),
        ("case, right half", (-95, c + 20, f0 + 2), "L"), ("frame (bike)", (p.ridge_w / 2, 85, p.base - 105), "L")], px)
    finish(im, folder / "exploded.png")

    # 4. contact sheet, each part as it sits on the print bed
    cols, cell = 5, (340, 300)
    rows = -(-len(plates) // cols)
    sheet = Image.new("RGB", (cols * cell[0] + 40, rows * cell[1] + 150), "white")
    f, fb = ImageFont.truetype(FONT, 16), ImageFont.truetype(BOLD, 19)
    for k, (n, (w, _)) in enumerate(plates.items()):
        color = C.get(n) or ((.62, .66, .36) if n[0] == "g" else C["pinion"] if n.startswith("pinion") else (.60, .62, .66))
        m = checks.to_trimesh(w, .05, .15)
        flat = m.extents[2] < 9 and max(m.extents[:2]) > 20
        im, _ = scene([(m, color, 1)], (cell[0] - 20, cell[1] - 66), (-.45, -.7, 1.3) if flat else (-.6, -1, .85), zoom=.95)
        x, y = 20 + cell[0] * (k % cols), 130 + cell[1] * (k // cols)
        sheet.paste(im, (x + 10, y))
        d = ImageDraw.Draw(sheet)
        e = " x ".join(f"{v:.0f}" if v >= 10 else f"{v:.1f}" for v in m.extents)
        d.text((x + 14, y + cell[1] - 62), n, font=fb, fill=INK)
        d.text((x + 14, y + cell[1] - 38), e + " mm", font=f, fill=SOFT)
    title(sheet, "Printed parts, in print position", "Not to one scale. Print one of the two pinions. Print the g gauges first.")
    finish(sheet, folder / "parts.png")
