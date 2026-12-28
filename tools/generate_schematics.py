#!/usr/bin/env python3
"""Génère les schémas vanilla des bâtiments du prototype.

Le fichier produit est un .nbt de structure Minecraft ordinaire. Il peut être
remplacé par un schéma enregistré en jeu avec un bloc de structure.
"""
import gzip
import json
import re
import io
import struct
from pathlib import Path

DATA_VERSION = 4790  # Minecraft 26.1.2
SX, SY, SZ = 11, 11, 9

blocks = {}


def put(x, y, z, name, **props):
    blocks[(x, y, z)] = (name if ":" in name else "minecraft:" + name, tuple(sorted(props.items())))


def stairs(x, y, z, name, facing, half="bottom"):
    put(x, y, z, name, facing=facing, half=half, shape="straight", waterlogged="false")


# Corps du bâtiment : x 1..9, z 1..7. La façade est côté sud (z = 7).
for x in range(1, 10):
    for z in range(1, 8):
        edge = x in (1, 9) or z in (1, 7)
        put(x, 0, z, "stone_bricks" if edge else "spruce_planks")

for y in range(1, 5):
    for x in range(1, 10):
        for z in range(1, 8):
            if not (x in (1, 9) or z in (1, 7)):
                continue
            corner = x in (1, 9) and z in (1, 7)
            pillar = z in (1, 7) and x in (4, 6)
            if corner or pillar:
                put(x, y, z, "oak_log", axis="y")
            elif y == 1:
                put(x, y, z, "cobblestone")
            else:
                put(x, y, z, "oak_planks")

# Fenêtres
for y in (2, 3):
    for x in (2, 3, 7, 8):
        put(x, y, 1, "glass")
        put(x, y, 7, "glass")
    for z in (3, 4, 5):
        put(1, y, z, "glass")
        put(9, y, z, "glass")

# Porte d'entrée
put(5, 1, 7, "oak_door", facing="north", half="lower", hinge="left", open="false", powered="false")
put(5, 2, 7, "oak_door", facing="north", half="upper", hinge="left", open="false", powered="false")
put(5, 3, 7, "glass")
stairs(5, 0, 8, "stone_brick_stairs", "north")

# Poutres du plafond
for x in range(1, 10):
    put(x, 5, 1, "oak_log", axis="x")
    put(x, 5, 7, "oak_log", axis="x")
for z in range(2, 7):
    put(1, 5, z, "oak_log", axis="z")
    put(9, 5, z, "oak_log", axis="z")

# Toit à deux pans, faîtage le long de x
for i in range(4):
    y = 5 + i
    for x in range(0, 11):
        stairs(x, y, i, "spruce_stairs", "south")
        stairs(x, y, 8 - i, "spruce_stairs", "north")
    for z in range(i + 1, 8 - i):
        if z in (1, 7) and y == 5:
            continue
        put(1, y, z, "oak_planks")
        put(9, y, z, "oak_planks")
put(1, 6, 4, "glass")
put(9, 6, 4, "glass")
for x in range(0, 11):
    put(x, 9, 4, "spruce_slab", type="bottom", waterlogged="false")
    put(x, 8, 4, "spruce_planks")

# Lanternes de façade
put(4, 3, 8, "wall_torch", facing="south")
put(6, 3, 8, "wall_torch", facing="south")

# Lanterne au-dessus de l'entrée
put(5, 4, 8, "oak_fence", north="true", south="false", east="false", west="false", waterlogged="false")
put(5, 3, 8, "lantern", hanging="true", waterlogged="false")

# Intérieur : estrade et éclairage
for x in range(4, 7):
    put(x, 1, 2, "spruce_slab", type="bottom", waterlogged="false")
put(5, 1, 3, "lectern", facing="south", has_book="false", powered="false")
put(2, 1, 2, "chest", facing="south", type="single", waterlogged="false")
put(8, 1, 2, "crafting_table")
put(2, 3, 6, "wall_torch", facing="east")
put(8, 3, 6, "wall_torch", facing="west")


# --- Écriture NBT ---
def s(v):
    b = v.encode()
    return struct.pack(">H", len(b)) + b


def named(t, name, payload):
    return bytes([t]) + s(name) + payload


def i32(v):
    return struct.pack(">i", v)


def compound(entries):
    return b"".join(entries) + b"\x00"


def lst(t, items):
    return bytes([t if items else 0]) + i32(len(items)) + b"".join(items)


def write(path, size):
    palette, index, entries = [], {}, []
    for (x, y, z), key in sorted(blocks.items(), key=lambda kv: (kv[0][1], kv[0][0], kv[0][2])):
        assert 0 <= x < size[0] and 0 <= y < size[1] and 0 <= z < size[2], (path, x, y, z)
        if key not in index:
            index[key] = len(palette)
            palette.append(key)
        entries.append(compound([
            named(9, "pos", lst(3, [i32(x), i32(y), i32(z)])),
            named(3, "state", i32(index[key])),
        ]))
    pal = []
    for name, props in palette:
        e = [named(8, "Name", s(name))]
        if props:
            e.append(named(10, "Properties", compound([named(8, k, s(v)) for k, v in props])))
        pal.append(compound(e))
    root = named(10, "", compound([
        named(3, "DataVersion", i32(DATA_VERSION)),
        named(9, "size", lst(3, [i32(v) for v in size])),
        named(9, "palette", lst(10, pal)),
        named(9, "blocks", lst(10, entries)),
        named(9, "entities", lst(10, [])),
    ]))
    out = Path(__file__).resolve().parent.parent / "src/main/resources/data/terres_brisees/structure" / (path + ".nbt")
    out.parent.mkdir(parents=True, exist_ok=True)
    buf = io.BytesIO()
    with gzip.GzipFile(fileobj=buf, mode="wb", mtime=0) as f:
        f.write(root)
    out.write_bytes(buf.getvalue())
    print(f"{len(blocks)} blocs -> {path}")


def replace(old, new):
    for pos, (name, props) in list(blocks.items()):
        if name == "minecraft:" + old:
            blocks[pos] = ("minecraft:" + new, props)


def fence(x, y, z, name="oak_fence"):
    put(x, y, z, name, north="false", south="false", east="false", west="false", waterlogged="false")


def door(x, y, z, name="oak_door"):
    put(x, y, z, name, facing="north", half="lower", hinge="left", open="false", powered="false")
    put(x, y + 1, z, name, facing="north", half="upper", hinge="left", open="false", powered="false")


# Mairie, première grande étape : la maison de départ entourée d'ajouts successifs.
MAIRIE = (21, 20, 17)
OX, OZ = 5, 4
core = dict(blocks)
blocks.clear()
for (x, y, z), v in core.items():
    blocks[(x + OX, y, z + OZ)] = v


# Chaque niveau d'une grande étape est décrit par les blocs qu'il ajoute.
# Ces positions deviennent les régions « slices » de l'étape dans le JSON du bâtiment.
steps = []
seen = {}


def step():
    added = [p for p, v in blocks.items() if seen.get(p) != v]
    steps.append(added)
    seen.clear()
    seen.update(blocks)


def regions(points):
    pts = set(points)
    runs = {}
    for y, z in sorted({(p[1], p[2]) for p in pts}):
        xs = sorted(p[0] for p in pts if p[1] == y and p[2] == z)
        a = b = xs[0]
        for x in xs[1:] + [None]:
            if x is not None and x == b + 1:
                b = x
                continue
            runs.setdefault((y, a, b), []).append(z)
            a = b = x
    flat = {}
    for (y, a, b), zs in runs.items():
        zs.sort()
        c = d = zs[0]
        for z in zs[1:] + [None]:
            if z is not None and z == d + 1:
                d = z
                continue
            flat.setdefault((a, b, c, d), []).append(y)
            c = d = z
    out = []
    for (a, b, c, d), ys in flat.items():
        ys.sort()
        e = f = ys[0]
        for y in ys[1:] + [None]:
            if y is not None and y == f + 1:
                f = y
                continue
            out.append([a, e, c, b, f, d])
            e = f = y
    return sorted(out, key=lambda r: (r[1], r[0], r[2]))


def write_slices(building):
    path = Path(__file__).resolve().parent.parent / "src/main/resources/data/terres_brisees/building" / (building + ".json")
    text = path.read_text(encoding="utf-8")
    body = ",\n".join("        [" + ", ".join(json.dumps(r) for r in regions(st)) + "]" for st in steps)
    new = re.sub(r'"slices": \[\n.*?\n?      \]', '"slices": [\n' + body + '\n      ]', text, flags=re.S)
    assert new != text or body in text
    path.write_text(new, encoding="utf-8")
    print(building, "blocs par niveau :", [len(st) for st in steps])
    steps.clear()
    seen.clear()


def m(x, y, z, name, **props):
    put(x + OX, y, z + OZ, name, **props)


def ms(x, y, z, name, facing, half="bottom"):
    stairs(x + OX, y, z + OZ, name, facing, half)


step()
# 2 : perron et parvis
for x in range(2, 9):
    for z in (9, 10):
        m(x, 0, z, "stone_bricks")
for x in (4, 6):
    ms(x, 0, 8, "stone_brick_stairs", "north")
step()
# 3 : mobilier intérieur
for x in (3, 7):
    m(x, 1, 2, "bookshelf")
    m(x, 2, 2, "bookshelf")
m(8, 1, 5, "barrel", facing="up", open="false")
m(2, 1, 5, "cartography_table")
for x in range(2, 9):
    for z in range(4, 7):
        if (x, z) not in ((2, 5), (8, 5)):
            m(x, 1, z, "red_carpet")
step()
# 4 : aile ouest
def wing(x0, x1):
    for x in range(x0, x1 + 1):
        for z in range(2, 7):
            m(x, 0, z, "stone_bricks")
    for y in range(1, 4):
        for x in range(x0, x1 + 1):
            for z in range(2, 7):
                edge = z in (2, 6) or x == (x0 if x0 < 0 else x1)
                if not edge:
                    continue
                if z in (2, 6) and x == (x0 if x0 < 0 else x1):
                    m(x, y, z, "oak_log", axis="y")
                elif y == 2 and z == 4:
                    m(x, y, z, "glass")
                else:
                    m(x, y, z, "oak_planks")
    for x in range(x0, x1 + 1):
        for z in range(2, 7):
            m(x, 4, z, "spruce_slab", type="bottom", waterlogged="false")


wing(-4, -1)
for y in (1, 2, 3):
    m(0, y, 2, "oak_planks")
    m(0, y, 6, "oak_planks")
for z in range(2, 7):
    m(0, 0, z, "stone_bricks")
    m(0, 4, z, "spruce_slab", type="bottom", waterlogged="false")
step()
# 5 : aile est
wing(11, 14)
for y in (1, 2, 3):
    m(10, y, 2, "oak_planks")
    m(10, y, 6, "oak_planks")
for z in range(2, 7):
    m(10, 0, z, "stone_bricks")
    m(10, 4, z, "spruce_slab", type="bottom", waterlogged="false")
step()
# 6 : annexe arrière
for x in range(2, 9):
    for z in range(-4, 0):
        m(x, 0, z, "stone_bricks")
        m(x, 4, z, "spruce_slab", type="bottom", waterlogged="false")
for y in range(1, 4):
    for x in range(2, 9):
        m(x, y, -4, "glass" if y == 2 and x in (4, 5, 6) else "oak_planks")
    for z in range(-3, 0):
        m(2, y, z, "oak_planks")
        m(8, y, z, "oak_planks")
for z in (0,):
    for x in range(2, 9):
        m(x, 0, z, "stone_bricks")
        m(x, 4, z, "spruce_slab", type="bottom", waterlogged="false")
    for y in range(1, 4):
        m(2, y, z, "oak_planks")
        m(8, y, z, "oak_planks")
step()
# 7 : lampadaires du parvis
for x in (1, 9):
    for y in range(0, 3):
        fence(x + OX, y, 10 + OZ)
    m(x, 3, 10, "lantern", hanging="false", waterlogged="false")
for x in range(3, 8):
    m(x, 0, 11, "cobblestone")
    m(x, 0, 12, "cobblestone")
step()
# 8 : base du beffroi
for x in range(3, 8):
    for z in range(2, 7):
        if x in (3, 7) or z in (2, 6):
            # Le beffroi repose sur le toit.
            roof = 5 + min(z, 8 - z)
            for y in range(roof + 1, 11):
                m(x, y, z, "stone_bricks")
step()
# 9 : étage du beffroi
for x in (3, 7):
    for z in (2, 6):
        for y in (11, 12):
            m(x, y, z, "oak_log", axis="y")
for x in range(3, 8):
    for z in range(2, 7):
        m(x, 13, z, "spruce_planks")
m(5, 12, 4, "lantern", hanging="true", waterlogged="false")
step()
# 10 : flèche du beffroi
for x in range(3, 8):
    ms(x, 14, 2, "brick_stairs", "south")
    ms(x, 14, 6, "brick_stairs", "north")
for z in range(3, 6):
    ms(3, 14, z, "brick_stairs", "east")
    ms(7, 14, z, "brick_stairs", "west")
for x in range(4, 7):
    for z in range(3, 6):
        m(x, 14, z, "bricks")
m(5, 15, 4, "chiseled_stone_bricks")
m(5, 16, 4, "lantern", hanging="false", waterlogged="false")
step()
write("mairie/etape_1", MAIRIE)
write_slices("mairie")


# Cœur du monde, première grande étape : un socle monumental qui s'élève palier après palier.
blocks.clear()
C = 8


def ring(r, y, name, **props):
    for x in range(C - r, C + r + 1):
        for z in range(C - r, C + r + 1):
            if abs(x - C) == r or abs(z - C) == r:
                put(x, y, z, name, **props)


def disc(r, y, name, **props):
    for x in range(C - r, C + r + 1):
        for z in range(C - r, C + r + 1):
            put(x, y, z, name, **props)


# 1 : fondations
disc(3, 0, "stone_bricks")
put(C, 0, C, "chiseled_stone_bricks")
step()
# 2 : plateforme
ring(4, 0, "polished_andesite")
ring(5, 0, "stone_bricks")
step()
# 3 : piliers d'angle
for dx in (-4, 4):
    for dz in (-4, 4):
        for y in range(1, 5):
            put(C + dx, y, C + dz, "stone_bricks")
step()
# 4 : autel central
disc(1, 1, "polished_andesite")
put(C, 2, C, "amethyst_block")
step()
K = "terres_brisees:cristal_du_coeur"


def crystals(points):
    for x, y, z in points:
        put(C + x, y, C + z, K)


# 5 : marches (2 cristaux)
for i in range(-1, 2):
    stairs(C + i, 0, C + 6, "stone_brick_stairs", "north")
    stairs(C + i, 0, C - 6, "stone_brick_stairs", "south")
    stairs(C + 6, 0, C + i, "stone_brick_stairs", "west")
    stairs(C - 6, 0, C + i, "stone_brick_stairs", "east")
crystals([(0, 1, 4), (0, 1, -4)])
step()
# 6 : arches (3 cristaux)
ring(4, 5, "stone_bricks")
crystals([(0, 5, 4), (0, 5, -4), (4, 5, 0)])
step()
# 7 : colonnes intérieures (4 cristaux)
for dx, dz in ((-2, -2), (2, -2), (-2, 2), (2, 2)):
    for y in range(1, 7):
        put(C + dx, y, C + dz, "waxed_copper_block")
crystals([(dx, 6, dz) for dx in (-2, 2) for dz in (-2, 2)])
step()
# 8 : couronne (6 cristaux)
ring(2, 7, "waxed_cut_copper")
crystals([(-2, 7, -2), (2, 7, -2), (-2, 7, 2), (2, 7, 2), (0, 7, -2), (0, 7, 2)])
step()
# 9 : cristal (8 cristaux)
crystals([(0, y, 0) for y in range(3, 7)] + [(1, 4, 0), (-1, 4, 0), (0, 4, 1), (0, 4, -1)])
step()
# 10 : sommet (10 cristaux)
disc(1, 8, "waxed_cut_copper")
for dx, dz in ((-2, 0), (2, 0), (0, -2), (0, 2)):
    put(C + dx, 8, C + dz, "waxed_cut_copper")
crystals([(dx, 8, dz) for dx in (-1, 0, 1) for dz in (-1, 0, 1)] + [(0, 9, 0)])
put(C, 10, C, "waxed_lightning_rod", facing="up", powered="false", waterlogged="false")
step()
write("coeur/etape_1", (17, 24, 17))
write_slices("coeur")


def hall(w, d, h, floor, wall, pillar, roof):
    blocks.clear()
    for x in range(w):
        for z in range(d):
            put(x, 0, z, floor)
    for y in range(1, h + 1):
        for x in range(w):
            for z in range(d):
                if x in (0, w - 1) or z in (0, d - 1):
                    if x in (0, w - 1) and z in (0, d - 1):
                        put(x, y, z, pillar, axis="y")
                    else:
                        put(x, y, z, wall)
    for x in range(w):
        for z in range(d):
            put(x, h + 1, z, roof, type="bottom", waterlogged="false")
    door(w // 2, 1, d - 1)


# Salle des coffres
hall(9, 7, 3, "stone_bricks", "spruce_planks", "spruce_log", "spruce_slab")
for x in (1, 3, 5, 7):
    put(x, 1, 1, "chest", facing="south", type="single", waterlogged="false")
put(1, 1, 3, "barrel", facing="up", open="false")
put(7, 1, 3, "barrel", facing="up", open="false")
put(2, 2, 6, "glass")
put(6, 2, 6, "glass")
put(4, 3, 1, "wall_torch", facing="south")
write("salle_des_coffres/niveau_1", (9, 7, 7))
for x in (2, 4, 6):
    put(x, 1, 1, "barrel", facing="south", open="false")
for x in (1, 3, 5, 7):
    put(x, 2, 1, "barrel", facing="south", open="false")
replace("spruce_planks", "bricks")
put(4, 4, 3, "spruce_planks")
put(4, 5, 3, "lantern", hanging="false", waterlogged="false")
write("salle_des_coffres/niveau_2", (9, 7, 7))

# Forge
hall(7, 7, 3, "cobblestone", "stone_bricks", "dark_oak_log", "stone_brick_slab")
put(1, 1, 1, "furnace", facing="south", lit="false")
put(2, 1, 1, "furnace", facing="south", lit="false")
put(4, 1, 1, "smithing_table")
put(5, 1, 1, "anvil", facing="west")
put(3, 3, 1, "wall_torch", facing="south")
put(1, 2, 6, "glass")
put(5, 2, 6, "glass")
write("forge/niveau_1", (7, 8, 7))
put(3, 1, 1, "blast_furnace", facing="south", lit="false")
for y in range(5, 8):
    put(1, y, 1, "bricks")
put(1, 4, 1, "bricks")
write("forge/niveau_2", (7, 8, 7))


# Cartographe
hall(7, 7, 3, "oak_planks", "birch_planks", "oak_log", "oak_slab")
put(1, 1, 1, "cartography_table")
put(5, 1, 1, "bookshelf")
put(3, 1, 1, "lectern", facing="south", has_book="false", powered="false")
put(1, 2, 6, "glass")
put(5, 2, 6, "glass")
write("cartographe/niveau_1", (7, 9, 7))
for x in range(2, 5):
    for z in range(2, 5):
        put(x, 4, z, "oak_planks")
        if x != 3 or z != 3:
            put(x, 5, z, "glass")
        put(x, 6, z, "oak_slab", type="bottom", waterlogged="false")
put(3, 7, 3, "lantern", hanging="false", waterlogged="false")
put(3, 6, 3, "oak_planks")
put(1, 1, 3, "bookshelf")
write("cartographe/niveau_2", (7, 9, 7))

# Tour d'alchimie
hall(7, 7, 3, "stone_bricks", "mossy_stone_bricks", "spruce_log", "spruce_slab")
put(1, 1, 1, "cauldron")
put(2, 1, 1, "brewing_stand", has_bottle_0="false", has_bottle_1="false", has_bottle_2="false")
put(5, 1, 1, "barrel", facing="up", open="false")
put(1, 2, 6, "glass")
put(5, 2, 6, "glass")
write("tour_alchimie/niveau_1", (7, 10, 7))
for x in range(1, 6):
    for z in range(1, 6):
        put(x, 4, z, "spruce_planks")
        if x in (1, 5) or z in (1, 5):
            for y in (5, 6):
                put(x, y, z, "glass" if (x == 3 or z == 3) and y == 6 else "mossy_stone_bricks")
        put(x, 7, z, "spruce_slab", type="bottom", waterlogged="false")
write("tour_alchimie/niveau_2", (7, 10, 7))


# Donjon de l'éclat vert : un temple envahi par la végétation. L'entrée est au sud (z maximal).
import random
rng = random.Random(7)
DX, DY, DZ = 25, 14, 37
blocks.clear()
for x in range(DX):
    for y in range(DY):
        for z in range(DZ):
            put(x, y, z, "air")


def stone():
    r = rng.random()
    return "mossy_stone_bricks" if r < 0.55 else "cracked_stone_bricks" if r < 0.7 else "stone_bricks"


def box(x0, y0, z0, x1, y1, z1, name):
    for x in range(x0, x1 + 1):
        for y in range(y0, y1 + 1):
            for z in range(z0, z1 + 1):
                put(x, y, z, name() if callable(name) else name)


def room(x0, z0, x1, z1, h):
    box(x0, 0, z0, x1, h, z1, stone)
    box(x0 + 1, 1, z0 + 1, x1 - 1, h - 1, z1 - 1, "air")
    for x in range(x0 + 1, x1):
        for z in range(z0 + 1, z1):
            if rng.random() < 0.25:
                put(x, 0, z, "moss_block")


# Arène du boss, couloir, antichambre et entrée.
room(0, 0, 24, 20, 10)
room(9, 20, 15, 26, 5)
room(5, 26, 19, 34, 6)
box(11, 1, 20, 13, 4, 20, "air")
box(11, 1, 26, 13, 4, 26, "air")
box(11, 1, 34, 13, 3, 34, "air")
box(10, 0, 35, 14, 0, 36, "mossy_cobblestone")
for x in (10, 14):
    box(x, 1, 35, x, 4, 35, "chiseled_stone_bricks")
    put(x, 5, 35, "lantern", hanging="false", waterlogged="false")
box(11, 4, 35, 13, 4, 35, "mossy_stone_bricks")

# Piliers et éclairage de l'arène.
for x, z in ((4, 4), (20, 4), (4, 16), (20, 16)):
    box(x, 1, z, x, 9, z, "mossy_stone_bricks")
    put(x, 4, z, "verdant_froglight", axis="y")
for x in range(3, 22, 3):
    put(x, 6, 0, "green_stained_glass")
    put(x, 7, 0, "green_stained_glass")
for z in range(3, 18, 3):
    for x in (0, 24):
        put(x, 6, z, "green_stained_glass")
        put(x, 7, z, "green_stained_glass")
for x in range(4, 21, 4):
    for z in range(3, 19, 5):
        put(x, 10, z, "verdant_froglight", axis="y")
for dx in range(-2, 3):
    for dz in range(-2, 3):
        if abs(dx) + abs(dz) <= 3:
            put(12 + dx, 0, 10 + dz, "emerald_block" if dx == 0 and dz == 0 else "mossy_cobblestone")

# Toit végétal.
for x in range(0, 25):
    for z in range(0, 21):
        if rng.random() < 0.3:
            put(x, 11, z, "jungle_leaves", distance="1", persistent="true", waterlogged="false")
for x, z in ((0, 0), (24, 0), (0, 20), (24, 20)):
    box(x, 11, z, x, 12, z, "mossy_stone_bricks")
    put(x, 13, z, "verdant_froglight", axis="y")

# Antichambre.
for x, z in ((7, 28), (17, 28), (7, 32), (17, 32)):
    put(x, 6, z, "verdant_froglight", axis="y")
put(12, 5, 23, "verdant_froglight", axis="y")
put(6, 1, 27, "chest", facing="east", type="single", waterlogged="false")
put(18, 1, 33, "chest", facing="west", type="single", waterlogged="false")

# Salle secrète à l'ouest du couloir, fermée par une porte scellée.
room(4, 21, 9, 25, 4)
box(9, 1, 22, 9, 3, 24, "chiseled_stone_bricks")
put(5, 1, 23, "chest", facing="east", type="single", waterlogged="false")
put(6, 4, 23, "verdant_froglight", axis="y")
for x in range(DX):
    for z in range(DZ):
        if blocks[(x, 0, z)][0] == "minecraft:air":
            if rng.random() < 0.4:
                put(x, 0, z, "moss_block")
            else:
                put(x, 0, z, "grass_block", snowy="false")
write("donjon/vert", (DX, DY, DZ))


# Donjons des autres dimensions : même plan que le Temple des racines, avec une autre palette.
base = dict(blocks)
PALETTES = {
    "blanc": dict(mossy_stone_bricks="quartz_bricks", cracked_stone_bricks="smooth_quartz", stone_bricks="quartz_block",
                  chiseled_stone_bricks="chiseled_quartz_block", moss_block="calcite", mossy_cobblestone="smooth_quartz",
                  verdant_froglight="sea_lantern", green_stained_glass="white_stained_glass", emerald_block="diamond_block",
                  jungle_leaves="white_wool", grass_block="calcite"),
    "noir": dict(mossy_stone_bricks="polished_blackstone_bricks", cracked_stone_bricks="cracked_polished_blackstone_bricks",
                 stone_bricks="blackstone", chiseled_stone_bricks="chiseled_polished_blackstone", moss_block="polished_blackstone",
                 mossy_cobblestone="obsidian", verdant_froglight="sea_lantern", green_stained_glass="black_stained_glass",
                 emerald_block="coal_block", jungle_leaves="blackstone", grass_block="blackstone", lantern="soul_lantern"),
    "orange": dict(mossy_stone_bricks="red_nether_bricks", cracked_stone_bricks="orange_terracotta", stone_bricks="nether_bricks",
                   chiseled_stone_bricks="chiseled_nether_bricks", moss_block="orange_terracotta", mossy_cobblestone="cut_copper",
                   verdant_froglight="ochre_froglight", green_stained_glass="orange_stained_glass", emerald_block="copper_block",
                   jungle_leaves="red_nether_bricks", grass_block="netherrack"),
    "violet": dict(mossy_stone_bricks="purpur_block", cracked_stone_bricks="purple_terracotta", stone_bricks="purpur_block",
                   chiseled_stone_bricks="purpur_pillar", moss_block="end_stone_bricks", mossy_cobblestone="obsidian",
                   verdant_froglight="pearlescent_froglight", green_stained_glass="purple_stained_glass", emerald_block="amethyst_block",
                   jungle_leaves="purpur_block", grass_block="end_stone"),
}
ROOMS = [(0, 0, 24, 20, 10), (9, 20, 15, 26, 5), (5, 26, 19, 34, 6), (4, 21, 9, 25, 4)]
for color, pal in PALETTES.items():
    blocks.clear()
    for p, (name, props) in base.items():
        short = name.split(":")[1]
        new = pal.get(short, short)
        if new == short or new.endswith("froglight") or new.endswith("lantern"):
            blocks[p] = ("minecraft:" + new, props)
        else:
            blocks[p] = ("minecraft:" + new, ())
    if color == "blanc":
        # Toit ouvert sur le ciel au-dessus de l'arène.
        for x in range(7, 18):
            for z in range(5, 16):
                put(x, 10, z, "air")
                put(x, 11, z, "air")
    if color in ("noir", "orange"):
        # Sous terre, la roche entoure les salles.
        rock = "deepslate" if color == "noir" else "netherrack"
        for (x, y, z), (name, _) in list(blocks.items()):
            if name != "minecraft:air" or y == 0:
                continue
            inside = any(x0 < x < x1 and z0 < z < z1 and y < h for x0, z0, x1, z1, h in ROOMS)
            door = 11 <= x <= 13 and y <= 4 and z >= 20
            if not inside and not door:
                put(x, y, z, rock)
        for x in range(5, 20, 7):
            put(x, 1, 1, "soul_lantern" if color == "noir" else "lantern", hanging="false", waterlogged="false")
    if color == "violet":
        for x, z in ((2, 2), (22, 2), (2, 18), (22, 18)):
            box(x, 11, z, x, 13, z, "obsidian")
    write("donjon/" + color, (DX, DY, DZ))
