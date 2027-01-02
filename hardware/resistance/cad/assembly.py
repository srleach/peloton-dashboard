"""Puts the parts together with stand-ins for the bike, motor and screws."""
from dataclasses import dataclass

import cadquery as cq

import params as p
import parts as q

RED, MAROON, ORANGE, AMBER, BLUE, NAVY, STEEL, DARK = (
    (.80, .13, .13), (.45, .20, .20), (.93, .49, .19), (.97, .75, .28), (.25, .29, .34), (.33, .38, .44),
    (.75, .77, .80), (.25, .27, .30))


@dataclass
class Item:
    name: str
    shape: cq.Workplane
    group: str    # press: turns, and moves down when braking. turn: ring. drive: pinion and shaft. fixed: on the frame
    color: tuple


def assemble():
    items = []

    def add(*a):
        items.append(Item(*a))
    add("knob", q.knob(), "press", MAROON)
    add("rod", q.rod(), "press", STEEL)
    add("push_knob", q.push_knob(), "press", RED)
    add("ring_gear", q.ring_gear(), "turn", AMBER)
    add("pinion", q.pinion_d() if p.shaft_flat else q.pinion_round(), "drive", ORANGE)
    add("motor_shaft", q.motor_shaft(), "drive", STEEL)
    add("motor", q.motor(), "fixed", DARK)
    add("case_left", q.case_left(), "fixed", BLUE)
    add("case_right", q.case_right(), "fixed", NAVY)
    add("collar", q.collar(), "fixed", DARK)
    add("frame", q.frame(), "fixed", DARK)
    return items


def print_parts():
    """{name: (shape on the bed, how many to print)}"""
    def rot(w, axis, deg):
        return w.rotate((0, 0, 0), axis, deg)

    X, Y = (1, 0, 0), (0, 1, 0)
    parts = {
        "push_knob": rot(q.push_knob(), X, 180), "ring_gear": q.ring_gear(),
        "pinion_d": q.pinion_d(), "pinion_round": q.pinion_round(),
        "case_left": rot(q.case_left(), Y, 90), "case_right": rot(q.case_right(), Y, -90),
        "electronics_box": q.electronics_box(), "electronics_lid": rot(q.electronics_lid(), X, 180),
        "g1_knob_ring": q.g1_knob_ring(),
        "g2_neck_left": rot(q.g2_neck_left(), Y, 90), "g2_neck_right": rot(q.g2_neck_right(), Y, -90),
        "g3_front_card": rot(q.g3_front_card(), Y, 90), "g3_back_card": rot(q.g3_back_card(), Y, 90)}
    out = {}
    for n, w in parts.items():
        b = w.val().BoundingBox()
        out[n] = (w.translate((-(b.xmin + b.xmax) / 2, -(b.ymin + b.ymax) / 2, -b.zmin)), 1)
    return out
