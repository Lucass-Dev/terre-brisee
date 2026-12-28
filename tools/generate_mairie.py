#!/usr/bin/env python3
"""Génère le schéma vanilla de la mairie niveau 1.

Le fichier produit est un .nbt de structure Minecraft ordinaire. Il peut être
remplacé par un schéma enregistré en jeu avec un bloc de structure.
"""
import gzip
import io
import struct
from pathlib import Path

DATA_VERSION = 4790  # Minecraft 26.1.2
SX, SY, SZ = 11, 11, 9

blocks = {}


def put(x, y, z, name, **props):
    blocks[(x, y, z)] = ("minecraft:" + name, tuple(sorted(props.items())))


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


palette = []
index = {}
entries = []
for (x, y, z), key in sorted(blocks.items(), key=lambda kv: (kv[0][1], kv[0][0], kv[0][2])):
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
    named(9, "size", lst(3, [i32(SX), i32(SY), i32(SZ)])),
    named(9, "palette", lst(10, pal)),
    named(9, "blocks", lst(10, entries)),
    named(9, "entities", lst(10, [])),
]))

out = Path(__file__).resolve().parent.parent / "src/main/resources/data/terres_brisees/structure/mairie/niveau_1.nbt"
out.parent.mkdir(parents=True, exist_ok=True)
buf = io.BytesIO()
with gzip.GzipFile(fileobj=buf, mode="wb", mtime=0) as f:
    f.write(root)
out.write_bytes(buf.getvalue())
print(f"{len(blocks)} blocs -> {out}")
