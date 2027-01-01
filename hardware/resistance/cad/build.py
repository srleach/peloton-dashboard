"""Builds everything: STL, STEP and pictures, then runs the checks.

    python build.py                     all of it, about 2 minutes
    python build.py --no-images         skip the pictures
    python build.py --ranges            try 25 other sets of bike sizes, about 5 minutes
    python build.py --set knob_d=63 --out /tmp/try     try a value, write elsewhere

Exits with 1 if any check fails.
"""
import argparse
import os
import re
import sys
import time
from pathlib import Path


def main():
    ap = argparse.ArgumentParser(description="Build the knob turner parts.")
    ap.add_argument("--set", action="append", default=[], metavar="NAME=VALUE", help="override a parameter")
    ap.add_argument("--out", type=Path, default=Path(__file__).resolve().parent.parent)
    ap.add_argument("--no-images", action="store_true")
    ap.add_argument("--checks-only", action="store_true", help="fit checks only, write no files")
    ap.add_argument("--ranges", action="store_true", help="run the fit checks on other bike sizes, write no files")
    args = ap.parse_args()
    if args.ranges:
        return ranges()
    os.environ["KNOB_TURNER_SET"] = ";".join(args.set)   # read by params.py

    import cadquery as cq

    import params as p
    p.validate()
    import assembly
    import checks

    start = time.time()
    rep = checks.Report()
    items = assembly.assemble()
    if not args.checks_only:
        stl, step, images = (args.out / n for n in ("stl", "step", "images"))
        for d in (stl, step, images):
            d.mkdir(parents=True, exist_ok=True)
        plates = assembly.print_parts()
        for name, (w, _) in plates.items():
            cq.exporters.export(w, str(stl / f"{name}.stl"), tolerance=.015, angularTolerance=.15)
            write_step(w, step / f"{name}.step")
        asm = cq.Assembly(name="knob_turner")
        for i in items:
            asm.add(i.shape if p.side > 0 else i.shape.mirror("YZ"), name=i.name, color=cq.Color(*i.color))
        asm.export(str(step / "assembly.step"), write_pcurves=False)
        clean_step(step / "assembly.step")
        print(f"Wrote {len(plates)} parts and the assembly in {time.time() - start:.0f} s")
        if not args.no_images:
            import render
            render.all_images(items, plates, images)
            print(f"Pictures done at {time.time() - start:.0f} s")
        checks.check_stls(rep, stl, plates)
    checks.check_fit(rep, items)
    print(f"\n{'ALL CHECKS PASSED' if not rep.failed else str(rep.failed) + ' CHECKS FAILED'}"
          f"  ({time.time() - start:.0f} s)")
    print("These checks cover the drawing only. Every bike size in params.py is still a guess.")
    return 1 if rep.failed else 0


# Bike sizes to try, and whether params.py must refuse them.
CASES = [("tube_tilt=15", 1), ("tube_tilt=-15", 1), ("tube_tilt=5", 1), ("tube_tilt=-8", 1),
         ("tube_mid_z=-90 tube_tilt=15", 1), ("tube_mid_z=-98", 1), ("tube_mid_z=-98 tube_h=40", 1),
         ("tube_mid_z=-68", 1), ("tube_h=80", 1), ("tube_h=70 tube_tilt=-8 tube_mid_z=-90", 1),
         ("tube_w=30 side=-1", 1), ("tube_w=60", 1), ("tube_shape=flat tube_w=64 tube_h=40", 1),
         ("tube_shape=flat tube_tilt=10", 1), ("brake_travel=35 tube_mid_z=-90", 1),
         ("brake_travel=5 knob_d=45 knob_lift=0", 1), ("knob_d=68", 1), ("ring_teeth=64 tube_w=64", 1),
         ("tube_mid_z=-65", 0), ("tube_mid_z=-70 tube_tilt=15", 0), ("tube_h=80 tube_tilt=15", 0), ("brake_travel=35 tube_tilt=15", 0),
         ("tube_mid_z=-98 tube_tilt=15", 0), ("tube_w=70", 0), ("knob_d=75", 0)]


def ranges():
    import subprocess
    from concurrent.futures import ThreadPoolExecutor

    def run(case):
        text, works = case
        cmd = [sys.executable, __file__, "--checks-only"] + [x for v in text.split() for x in ("--set", v)]
        r = subprocess.run(cmd, capture_output=True, text=True)
        out = r.stdout + r.stderr
        refused = "PARAMETER PROBLEM" in out
        ok = r.returncode == 0 if works else refused
        why = [x for x in out.splitlines() if x.startswith(("FAIL", "PARAMETER"))] or ([] if ok else out.splitlines()[-1:])
        return ok, f"{text:44s} {'fits' if works and ok else 'refused' if refused else 'DOES NOT FIT'}", why
    bad = 0
    with ThreadPoolExecutor(6) as pool:
        for ok, text, why in pool.map(run, CASES):
            bad += not ok
            print(("PASS  " if ok else "FAIL  ") + text, *why, sep="\n        ", flush=True)
    print(f"\n{bad} of {len(CASES)} cases went wrong")
    return 1 if bad else 0


def write_step(w, path):
    import cadquery as cq
    cq.exporters.export(w, str(path), opt={"write_pcurves": False})   # half the file size
    clean_step(path)


def clean_step(path):
    """Fixed date in the header, so unchanged parts give unchanged files."""
    s = path.read_text()
    path.write_text(re.sub(r"'\d{4}-\d\d-\d\dT[\d:]+'", "'2000-01-01T00:00:00'", s, count=1))


if __name__ == "__main__":
    sys.exit(main())
