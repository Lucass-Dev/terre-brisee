#!/usr/bin/env python3
"""Génère les modèles et textures des 16 éclats, des 16 boussoles et du cristal du Cœur.

Les éclats et les boussoles partagent une texture grise teintée par la couleur de l'éclat.
"""
import json
import math
import random
import struct
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent / "src/main/resources"
A = ROOT / "assets/terres_brisees"
D = ROOT / "data/terres_brisees"

COLORS = [
    ("blanc", 0xF2F2F2), ("orange", 0xF9801D), ("magenta", 0xC74EBD), ("bleu_clair", 0x3AB3DA),
    ("jaune", 0xFED83D), ("vert_clair", 0x80C71F), ("rose", 0xF38BAA), ("gris", 0x6B7478),
    ("gris_clair", 0xB4B4AE), ("cyan", 0x169C9C), ("violet", 0x8932B8), ("bleu", 0x3C44AA),
    ("marron", 0x835432), ("vert", 0x3F8F2A), ("rouge", 0xC0302A), ("noir", 0x2A2A33),
]


def png(path, w, h, px):
    raw = b"".join(b"\0" + bytes(c for x in range(w) for c in px[y * w + x]) for y in range(h))

    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d))

    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
                     + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


def js(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


def canvas(w=16, h=16):
    return [(0, 0, 0, 0)] * (w * h)


def grey(v):
    v = max(0, min(255, int(v)))
    return (v, v, v, 255)


def tint(rgb):
    return {"type": "minecraft:constant", "value": rgb - (1 << 24)}


# Éclat : un cristal en losange, contour sombre non teinté et corps teinté.
body, edge = canvas(), canvas()
for y in range(16):
    for x in range(16):
        d = abs(x - 7.5) * 1.6 + abs(y - 7.5)
        if d <= 6.2:
            body[y * 16 + x] = grey(255 if x < 8 and y < 9 else 200 if x < 8 else 150)
        elif d <= 7.6:
            edge[y * 16 + x] = (30, 26, 36, 255)
png(A / "textures/item/eclat.png", 16, 16, body)
png(A / "textures/item/eclat_contour.png", 16, 16, edge)
js(A / "models/item/eclat.json", {"parent": "minecraft:item/generated",
                                  "textures": {"layer0": "terres_brisees:item/eclat", "layer1": "terres_brisees:item/eclat_contour"}})

# Boussole : anneau teinté, cadran sombre et aiguille pour chacune des 32 directions.
ring = canvas()
for y in range(16):
    for x in range(16):
        r = math.hypot(x - 7.5, y - 7.5)
        if 5.2 < r <= 7.6:
            ring[y * 16 + x] = grey(255 if y < 8 else 190)
png(A / "textures/item/boussole_anneau.png", 16, 16, ring)
for i in range(32):
    face = canvas()
    for y in range(16):
        for x in range(16):
            if math.hypot(x - 7.5, y - 7.5) <= 5.2:
                face[y * 16 + x] = (38, 34, 44, 255)
    a = i / 32 * 2 * math.pi
    dx, dy = -math.sin(a), math.cos(a)
    for k in range(-8, 10):
        t = k / 2
        x, y = int(round(7.5 + dx * t)), int(round(7.5 + dy * t))
        face[y * 16 + x] = (255, 70, 60, 255) if k > 0 else (220, 220, 220, 255)
    png(A / f"textures/item/boussole_{i:02}.png", 16, 16, face)
    js(A / f"models/item/boussole_{i:02}.json", {"parent": "minecraft:item/generated",
       "textures": {"layer0": "terres_brisees:item/boussole_anneau", "layer1": f"terres_brisees:item/boussole_{i:02}"}})

for name, rgb in COLORS:
    js(A / f"items/eclat_{name}.json", {"model": {"type": "minecraft:model", "model": "terres_brisees:item/eclat", "tints": [tint(rgb)]}})
    entries = [{"threshold": 0.0 if n == 0 else n - 0.5,
                "model": {"type": "minecraft:model", "model": f"terres_brisees:item/boussole_{(n + 16) % 32:02}", "tints": [tint(rgb)]}}
               for n in range(33)]
    js(A / f"items/boussole_{name}.json", {"model": {"type": "minecraft:range_dispatch", "property": "minecraft:compass",
                                                     "scale": 32.0, "target": "lodestone", "entries": entries}})

js(D / "tags/item/eclats.json", {"values": [f"terres_brisees:eclat_{n}" for n, _ in COLORS]})

# Cristal du Cœur.
rng = random.Random(3)
block = canvas()
for y in range(16):
    for x in range(16):
        v = 0.5 + 0.5 * math.sin((x + y) * 0.7) * math.cos((x - y) * 0.4)
        v = max(0, min(1, v + rng.uniform(-0.12, 0.12)))
        c = (int(120 + 120 * v), int(60 + 120 * v), int(170 + 85 * v), 255)
        if x in (0, 15) or y in (0, 15):
            c = (70, 40, 100, 255)
        block[y * 16 + x] = c
png(A / "textures/block/cristal_du_coeur.png", 16, 16, block)
js(A / "blockstates/cristal_du_coeur.json", {"variants": {"": {"model": "terres_brisees:block/cristal_du_coeur"}}})
js(A / "models/block/cristal_du_coeur.json", {"parent": "minecraft:block/cube_all", "textures": {"all": "terres_brisees:block/cristal_du_coeur"}})
js(A / "items/cristal_du_coeur.json", {"model": {"type": "minecraft:model", "model": "terres_brisees:block/cristal_du_coeur"}})

# Portails des dimensions.
for name, frame, core, glow in (("portail_paradis", (230, 225, 210), (120, 190, 255), (255, 245, 190)),
                                ("portail_enfers", (40, 36, 44), (90, 10, 10), (255, 90, 30))):
    tex = canvas()
    for y in range(16):
        for x in range(16):
            r = math.hypot(x - 7.5, y - 7.5)
            if x < 2 or y < 2 or x > 13 or y > 13:
                c = frame
            else:
                v = 0.5 + 0.5 * math.sin(r * 1.4 + math.atan2(y - 7.5, x - 7.5) * 2)
                c = tuple(int(a + (b - a) * v) for a, b in zip(core, glow))
            tex[y * 16 + x] = c + (255,)
    png(A / f"textures/block/{name}.png", 16, 16, tex)
    js(A / f"blockstates/{name}.json", {"variants": {"": {"model": f"terres_brisees:block/{name}"}}})
    js(A / f"models/block/{name}.json", {"parent": "minecraft:block/cube_all", "textures": {"all": f"terres_brisees:block/{name}"}})
    js(A / f"items/{name}.json", {"model": {"type": "minecraft:model", "model": f"terres_brisees:block/{name}"}})
