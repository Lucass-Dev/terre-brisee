#!/usr/bin/env python3
"""Ajoute une façade et un couronnement distincts à chaque donjon d'éclat.

La taille au sol, l'entrée, le boss, les coffres et les portes restent en place.
Seule la hauteur peut monter, pour le couronnement.
"""
import gzip
import io
import json
import struct
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent / 'src/main/resources/data/terres_brisees'
DONJON = ROOT / 'structure/donjon'

# pillar, crown, accent, light, hanging
LOOK = {
    'vert': ('jungle_log', 'moss_block', 'mossy_stone_bricks', 'shroomlight', 'moss_block'),
    'blanc': ('quartz_pillar', 'quartz_bricks', 'smooth_quartz', 'sea_lantern', 'white_stained_glass'),
    'noir': ('polished_blackstone', 'crying_obsidian', 'blackstone', 'shroomlight', 'iron_chain'),
    'orange': ('magma_block', 'orange_terracotta', 'smooth_basalt', 'shroomlight', 'iron_chain'),
    'violet': ('obsidian', 'amethyst_block', 'crying_obsidian', 'pearlescent_froglight', 'amethyst_block'),
    'rouge': ('red_nether_bricks', 'red_concrete', 'chiseled_red_sandstone', 'shroomlight', 'iron_bars'),
    'bleu': ('prismarine_bricks', 'lapis_block', 'dark_prismarine', 'sea_lantern', 'blue_stained_glass'),
    'jaune': ('cut_sandstone', 'gold_block', 'chiseled_sandstone', 'ochre_froglight', 'yellow_stained_glass'),
    'rose': ('cherry_log', 'pink_concrete', 'cherry_planks', 'pearlescent_froglight', 'pink_stained_glass'),
    'bleu_clair': ('packed_ice', 'blue_ice', 'snow_block', 'sea_lantern', 'iron_chain'),
    'marron': ('dark_oak_log', 'brown_mushroom_block', 'stripped_dark_oak_wood', 'shroomlight', 'dark_oak_leaves'),
    'cyan': ('prismarine', 'sea_lantern', 'dark_prismarine', 'sea_lantern', 'cyan_stained_glass'),
    'gris': ('stone_bricks', 'iron_block', 'chiseled_stone_bricks', 'glowstone', 'iron_bars'),
    'magenta': ('amethyst_block', 'magenta_concrete', 'polished_deepslate', 'pearlescent_froglight', 'amethyst_block'),
    'vert_clair': ('mossy_stone_bricks', 'moss_block', 'lime_terracotta', 'verdant_froglight', 'moss_block'),
    'gris_clair': ('bone_block', 'calcite', 'polished_diorite', 'sea_lantern', 'iron_chain'),
}


def _s(v):
    b = v.encode()
    return struct.pack('>H', len(b)) + b


def _n(t, name, p):
    return bytes([t]) + _s(name) + p


def _i(v):
    return struct.pack('>i', v)


def _c(e):
    return b''.join(e) + b'\0'


def _l(t, items):
    return bytes([t]) + _i(len(items)) + b''.join(items)


class Reader:
    def __init__(self, data):
        self.d = data
        self.i = 0

    def u8(self):
        v = self.d[self.i]
        self.i += 1
        return v

    def raw(self, n):
        v = self.d[self.i:self.i + n]
        self.i += n
        return v

    def name(self):
        n = struct.unpack('>H', self.raw(2))[0]
        return self.raw(n).decode()

    def payload(self, t):
        if t == 1:
            return struct.unpack('>b', self.raw(1))[0]
        if t == 2:
            return struct.unpack('>h', self.raw(2))[0]
        if t == 3:
            return struct.unpack('>i', self.raw(4))[0]
        if t == 4:
            return struct.unpack('>q', self.raw(8))[0]
        if t == 5:
            return struct.unpack('>f', self.raw(4))[0]
        if t == 6:
            return struct.unpack('>d', self.raw(8))[0]
        if t == 7:
            n = struct.unpack('>i', self.raw(4))[0]
            return self.raw(n)
        if t == 8:
            n = struct.unpack('>H', self.raw(2))[0]
            return self.raw(n).decode()
        if t == 9:
            et = self.u8()
            n = struct.unpack('>i', self.raw(4))[0]
            return [self.payload(et) for _ in range(n)]
        if t == 10:
            out = {}
            while True:
                nt = self.u8()
                if nt == 0:
                    return out
                key = self.name()
                out[key] = self.payload(nt)
        if t == 11:
            n = struct.unpack('>i', self.raw(4))[0]
            return [struct.unpack('>i', self.raw(4))[0] for _ in range(n)]
        if t == 12:
            n = struct.unpack('>i', self.raw(4))[0]
            return [struct.unpack('>q', self.raw(8))[0] for _ in range(n)]
        raise ValueError(t)


def read(path):
    data = gzip.open(path).read()
    r = Reader(data)
    assert r.u8() == 10
    r.name()
    return r.payload(10)


def write(path, size, palette, blocks):
    pal, idx, ent = [], {}, []
    for (x, y, z), key in sorted(blocks.items(), key=lambda kv: (kv[0][1], kv[0][0], kv[0][2])):
        if key not in idx:
            idx[key] = len(pal)
            pal.append(key)
        ent.append(_c([_n(9, 'pos', _l(3, [_i(x), _i(y), _i(z)])), _n(3, 'state', _i(idx[key]))]))
    pl = []
    for name, props in pal:
        e = [_n(8, 'Name', _s(name if name.startswith('minecraft:') else 'minecraft:' + name))]
        if props:
            e.append(_n(10, 'Properties', _c([_n(8, a, _s(b)) for a, b in props])))
        pl.append(_c(e))
    root = _n(10, '', _c([
        _n(3, 'DataVersion', _i(4790)),
        _n(9, 'size', _l(3, [_i(v) for v in size])),
        _n(9, 'palette', _l(10, pl)),
        _n(9, 'blocks', _l(10, ent)),
        _n(9, 'entities', _l(10, [])),
    ]))
    buf = io.BytesIO()
    with gzip.GzipFile(fileobj=buf, mode='wb', mtime=0) as f:
        f.write(root)
    path.write_bytes(buf.getvalue())


def key_of(palette, state):
    entry = palette[state]
    name = entry['Name']
    props = tuple(sorted(entry.get('Properties', {}).items()))
    return name, props


def rework(color):
    path = DONJON / f'{color}.nbt'
    root = read(path)
    w, h, l = root['size']
    palette = root['palette']
    blocks = {}
    for b in root['blocks']:
        x, y, z = b['pos']
        blocks[(x, y, z)] = key_of(palette, b['state'])
    shard = json.loads((ROOT / f'shard/{color}.json').read_text())
    ex, ey, ez = shard['dungeon']['entrance']
    bx, _, bz = shard['dungeon']['boss_spawn']
    pillar, crown, accent, light, hang = LOOK[color]
    new_h = h + 8

    def put(x, y, z, name, **props):
        if 0 <= x < w and 0 <= y < new_h and 0 <= z < l:
            blocks[(x, y, z)] = ('minecraft:' + name, tuple(sorted(props.items())))

    def solid_top(x, z):
        top = 0
        for y in range(h):
            name = blocks.get((x, y, z), ('minecraft:air', ()))[0]
            if name != 'minecraft:air':
                top = y
        return top

    # Façade : deux piliers et une arche, la porte reste libre.
    for x in (ex - 3, ex + 3):
        for y in range(1, 8):
            put(x, y, ez, pillar)
        put(x, 8, ez, light)
    for x in range(ex - 3, ex + 4):
        put(x, 7, ez, accent)
        if x not in (ex - 1, ex, ex + 1):
            put(x, 6, ez, hang)
    put(ex, 8, ez, crown)

    # Couronnement propre à la couleur, au-dessus du toit, sans toucher au sol de l'arène.
    top = solid_top(bx, bz)
    base = max(top + 1, h)
    for dx, dz in ((0, 0), (2, 0), (-2, 0), (0, 2), (0, -2)):
        x, z = bx + dx, bz + dz
        if not (0 <= x < w and 0 <= z < l):
            continue
        height = 6 if dx == 0 and dz == 0 else 3
        for k in range(height):
            put(x, base + k, z, crown if k == height - 1 else pillar)
        put(x, base + height, z, light)
    # Anneau bas autour du couronnement, visible de loin.
    for dx in range(-3, 4):
        for dz in range(-3, 4):
            if max(abs(dx), abs(dz)) != 3:
                continue
            x, z = bx + dx, bz + dz
            if 0 <= x < w and 0 <= z < l:
                put(x, base, z, accent)

    # La porte et le point du boss restent dégagés.
    for y in range(ey, ey + 3):
        for x in (ex - 1, ex, ex + 1):
            blocks[(x, y, ez)] = ('minecraft:air', ())
    for y in range(1, 4):
        blocks[(bx, y, bz)] = ('minecraft:air', ())

    write(path, (w, new_h, l), None, blocks)
    print(color, 'size', w, new_h, l, 'blocks', len(blocks))


def main():
    for color in LOOK:
        rework(color)


if __name__ == '__main__':
    main()
