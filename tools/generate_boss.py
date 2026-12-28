#!/usr/bin/env python3
"""Génère le modèle GeckoLib, les animations et la texture du Gardien des racines.

Tout boss d'éclat suit la même convention d'animations : idle, walk, attack et slam.
"""
import json
import random
import struct
import zlib
from pathlib import Path

A = Path(__file__).resolve().parent.parent / "src/main/resources/assets/terres_brisees"
TEX = 128


def js(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")


def make(NAME, palette, style=None, seed=11):
    bones = []
    regions = []
    cursor = [0, 0, 0]


    def cube(origin, size, color):
        w, h, d = size
        uw, uh = 2 * (w + d), h + d
        if cursor[0] + uw > TEX:
            cursor[0], cursor[1], cursor[2] = 0, cursor[1] + cursor[2], 0
        u, v = cursor[0], cursor[1]
        cursor[0] += uw
        cursor[2] = max(cursor[2], uh)
        assert v + uh <= TEX
        regions.append((u, v, uw, uh, color))
        return {"origin": origin, "size": size, "uv": [u, v]}


    def bone(name, pivot, cubes=(), parent=None):
        b = {"name": name, "pivot": pivot}
        if parent:
            b["parent"] = parent
        if cubes:
            b["cubes"] = list(cubes)
        bones.append(b)


    BARK, MOSS, LEAF, GLOW, DARK = palette
    bone("root", [0, 0, 0])
    bone("body", [0, 14, 0], [cube([-8, 14, -5], [16, 16, 10], BARK), cube([-9, 26, -6], [18, 5, 12], MOSS),
                              cube([-3, 19, -6], [6, 6, 1], GLOW)], "root")
    bone("head", [0, 31, 0], [cube([-5, 31, -5], [10, 9, 10], BARK), cube([-6, 38, -6], [12, 3, 12], LEAF),
                              cube([-4, 34, -6], [3, 2, 1], GLOW), cube([1, 34, -6], [3, 2, 1], GLOW),
                              cube([-7, 40, -1], [2, 6, 2], DARK), cube([5, 40, -1], [2, 6, 2], DARK)], "body")
    bone("right_arm", [-11, 29, 0], [cube([-14, 10, -3], [6, 20, 6], BARK), cube([-15, 25, -4], [8, 6, 8], LEAF)], "body")
    bone("left_arm", [11, 29, 0], [cube([8, 10, -3], [6, 20, 6], BARK), cube([7, 25, -4], [8, 6, 8], LEAF)], "body")
    bone("right_leg", [-4, 14, 0], [cube([-7, 0, -3], [6, 14, 6], DARK)], "root")
    bone("left_leg", [4, 14, 0], [cube([1, 0, -3], [6, 14, 6], DARK)], "root")

    if style == "wings":
        bone("right_wing", [-6, 28, 5], [cube([-20, 18, 5], [14, 16, 1], LEAF)], "body")
        bone("left_wing", [6, 28, 5], [cube([6, 18, 5], [14, 16, 1], LEAF)], "body")
        bone("halo", [0, 44, 0], [cube([-5, 45, -5], [10, 1, 10], GLOW)], "head")
    elif style == "horns":
        bone("horns", [0, 38, 0], [cube([-9, 36, -2], [4, 3, 3], DARK), cube([5, 36, -2], [4, 3, 3], DARK),
                                   cube([-10, 39, -2], [2, 7, 2], GLOW), cube([8, 39, -2], [2, 7, 2], GLOW)], "head")
    elif style == "crown":
        bone("crown", [0, 41, 0], [cube([-4, 41, -4], [8, 3, 8], GLOW), cube([-1, 44, -1], [2, 5, 2], LEAF)], "head")
    elif style == "crystals":
        bone("crystals", [0, 26, 5], [cube([-6, 22, 5], [3, 12, 3], GLOW), cube([3, 22, 5], [3, 12, 3], GLOW),
                                      cube([-1, 26, 5], [2, 14, 2], LEAF)], "body")

    js(A / f"geckolib/models/entity/{NAME}.geo.json", {"format_version": "1.12.0", "minecraft:geometry": [{
        "description": {"identifier": f"geometry.{NAME}", "texture_width": TEX, "texture_height": TEX,
                        "visible_bounds_width": 4, "visible_bounds_height": 5, "visible_bounds_offset": [0, 2, 0]},
        "bones": bones}]})


    def rot(**frames):
        return {"rotation": {k[1:].replace("_", "."): v for k, v in frames.items()}}


    def pos(**frames):
        return {"position": {k[1:].replace("_", "."): v for k, v in frames.items()}}


    js(A / f"geckolib/animations/entity/{NAME}.animation.json", {"format_version": "1.8.0", "animations": {
        "idle": {"loop": True, "animation_length": 2.0, "bones": {
            "body": pos(t0=[0, 0, 0], t1=[0, 0.8, 0], t2=[0, 0, 0]),
            "head": rot(t0=[0, 0, 0], t1=[4, 0, 0], t2=[0, 0, 0]),
            "right_arm": rot(t0=[0, 0, 3], t1=[0, 0, 6], t2=[0, 0, 3]),
            "left_arm": rot(t0=[0, 0, -3], t1=[0, 0, -6], t2=[0, 0, -3])}},
        "walk": {"loop": True, "animation_length": 1.0, "bones": {
            "right_leg": rot(t0=[30, 0, 0], t0_5=[-30, 0, 0], t1=[30, 0, 0]),
            "left_leg": rot(t0=[-30, 0, 0], t0_5=[30, 0, 0], t1=[-30, 0, 0]),
            "right_arm": rot(t0=[-20, 0, 0], t0_5=[20, 0, 0], t1=[-20, 0, 0]),
            "left_arm": rot(t0=[20, 0, 0], t0_5=[-20, 0, 0], t1=[20, 0, 0])}},
        "attack": {"loop": False, "animation_length": 0.5, "bones": {
            "right_arm": rot(t0=[0, 0, 0], t0_2=[-120, 0, 0], t0_35=[-40, 0, 0], t0_5=[0, 0, 0]),
            "body": rot(t0=[0, 0, 0], t0_2=[0, 15, 0], t0_5=[0, 0, 0])}},
        "slam": {"loop": False, "animation_length": 1.1, "bones": {
            "right_arm": rot(t0=[0, 0, 0], t0_6=[-170, 0, 0], t0_75=[-60, 0, 0], t1_1=[0, 0, 0]),
            "left_arm": rot(t0=[0, 0, 0], t0_6=[-170, 0, 0], t0_75=[-60, 0, 0], t1_1=[0, 0, 0]),
            "body": rot(t0=[0, 0, 0], t0_6=[-10, 0, 0], t0_75=[20, 0, 0], t1_1=[0, 0, 0])}},
    }})

    rng = random.Random(seed)
    px = [(0, 0, 0, 0)] * (TEX * TEX)
    for u, v, w, h, (r, g, b) in regions:
        for y in range(v, v + h):
            for x in range(u, u + w):
                k = rng.uniform(0.82, 1.12) if (r, g, b) != GLOW else rng.uniform(0.95, 1.0)
                c = (r, g, b)
                if c == BARK and rng.random() < 0.12:
                    c = MOSS
                px[y * TEX + x] = tuple(min(255, int(ch * k)) for ch in c) + (255,)
    raw = b"".join(b"\0" + bytes(ch for x in range(TEX) for ch in px[y * TEX + x]) for y in range(TEX))


    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d))


    out = A / f"textures/entity/{NAME}.png"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", TEX, TEX, 8, 6, 0, 0, 0))
                    + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


make("gardien_vert", ((92, 66, 40), (70, 120, 45), (50, 150, 50), (120, 255, 110), (50, 38, 26)))
make("gardien_blanc", ((235, 232, 225), (212, 180, 90), (250, 250, 255), (255, 236, 150), (190, 185, 175)), "wings", 12)
make("gardien_noir", ((38, 36, 42), (60, 55, 66), (25, 24, 28), (90, 200, 230), (18, 17, 20)), "horns", 13)
make("gardien_orange", ((120, 50, 25), (200, 90, 20), (230, 120, 30), (255, 190, 60), (70, 30, 20)), "crown", 14)
make("gardien_violet", ((70, 40, 100), (120, 70, 160), (160, 100, 210), (220, 140, 255), (35, 20, 50)), "crystals", 15)
