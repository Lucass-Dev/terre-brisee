#!/usr/bin/env python3
"""Modèles et textures des objets, blocs et créatures de l'extension 1.2.0."""
import random
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import generate_extension_assets as base  # noqa: E402
from generate_extension_assets import A, D, ROOT, js, light, png, rgb, shade, sprite  # noqa: E402
import expansion_catalog as cat  # noqa: E402


def shape(rows):
    rows = rows.strip('\n').split('\n')
    rows = [r.ljust(16, '.')[:16] for r in rows]
    rows += ['.' * 16] * (16 - len(rows))
    return '\n' + '\n'.join(rows)


base.SHAPES.update({
    'fish': shape("""
................
................
................
.....ooooo......
...ooaaaaaoo..oo
..oahaaaaaaaooao
.oaobaaaaaaaaba.
.oaaaaaabaaaaao.
.oaaaaaabaaaaao.
..oaaaaaaaaaoba.
...ooaaaaaaaooao
.....ooooooo..oo
"""),
    'mushroom': shape("""
................
......oooo......
....ooaaaaoo....
...oahaaahhao...
..oaahaaaaaaao..
..oaaaaaahaaao..
..oooooooooooo..
......obbo......
......obbo......
......obbo......
.....obbbbo.....
.....oooooo.....
"""),
    'weed': shape("""
................
.......o........
......oao...o...
......oao..oao..
...o..oao..oao..
..oao.oao.oao...
..oao.oao.oao...
...oaooaooao....
....oaaaaao.....
.....oaaao......
.....oaaao......
....obbbbbo.....
....ooooooo.....
"""),
    'egg': shape("""
................
................
......oooo......
.....oaaaao.....
....oahaaaao....
....oahaabaao...
...oaaaaaaaao...
...oaabaaaaao...
...oaaaaaabaao..
...oaaaaaaaaao..
....oaabaaaao...
.....oaaaaao....
......ooooo.....
"""),
    'cheese': shape("""
................
................
................
.........ooo....
.......ooaaao...
.....ooaaaaao...
...ooaaaabaao...
..oaaaaaaaaao...
..ohhhhhhhhho...
..oaaabaaaaao...
..oaaaaaaabao...
..oabaaaaaaao...
..ooooooooooo...
"""),
    'skewer': shape("""
................
............oo..
...........oao..
..........oaao..
.........oaho...
........oaao....
.......oaho.....
......oaao......
.....oaho.......
....oaoo........
...obo..........
..obo...........
.obo............
.oo.............
"""),
    'relic': shape("""
................
......oooo......
.....obbbbo.....
....obaaaabo....
...obahaaaabo...
...obaahaaabo...
...obaaaaaabo...
...obaaaaaabo...
....obaaaabo....
.....obbbbo.....
......obbo......
.....obbbbo.....
....obbbbbbo....
....oooooooo....
"""),
})


def noise(seed, c, accent=None, border=None, alpha=255):
    r = random.Random(seed)
    px = []
    for y in range(16):
        for x in range(16):
            v = shade(c, r.uniform(0.85, 1.12))
            if accent is not None and r.random() < 0.12:
                v = accent
            if border is not None and (x in (0, 15) or y in (0, 15)):
                v = border
            px.append(rgb(v, alpha))
    return px


def block_loot(b):
    js(D / f'loot_table/blocks/{b}.json', {
        'type': 'minecraft:block', 'pools': [{'rolls': 1.0, 'bonus_rolls': 0.0, 'conditions': [{'condition': 'minecraft:survives_explosion'}],
                                              'entries': [{'type': 'minecraft:item', 'name': f'terres_brisees:{b}'}]}],
        'random_sequence': f'terres_brisees:blocks/{b}'})


def cube(b, px, translucent=False):
    png(A / f'textures/block/{b}.png', px)
    tex = {'force_translucent': True, 'sprite': f'terres_brisees:block/{b}'} if translucent else f'terres_brisees:block/{b}'
    js(A / f'models/block/{b}.json', {'parent': 'minecraft:block/cube_all', 'textures': {'all': tex}})
    js(A / f'blockstates/{b}.json', {'variants': {'': {'model': f'terres_brisees:block/{b}'}}})
    js(A / f'items/{b}.json', {'model': {'type': 'minecraft:model', 'model': f'terres_brisees:block/{b}'}})


def top_side(name, top, side):
    png(A / f'textures/block/{name}_top.png', top)
    png(A / f'textures/block/{name}_side.png', side)
    js(A / f'models/block/{name}.json', {'parent': 'minecraft:block/cube_bottom_top', 'textures': {
        'top': f'terres_brisees:block/{name}_top', 'side': f'terres_brisees:block/{name}_side', 'bottom': f'terres_brisees:block/{name}_side'}})


def inner(px, c, m=2, seed=1):
    r = random.Random(seed)
    out = list(px)
    for y in range(m, 16 - m):
        for x in range(m, 16 - m):
            out[y * 16 + x] = rgb(shade(c, r.uniform(0.9, 1.1)))
    return out


def blocks():
    for i, (b, (_, kind, c, acc)) in enumerate(cat.BLOCKS.items()):
        if kind == 'glass':
            px = []
            for y in range(16):
                for x in range(16):
                    if x in (0, 15) or y in (0, 15):
                        px.append(rgb(acc, 230))
                    elif (x - y) % 7 == 0:
                        px.append(rgb(0xFFFFFF, 110))
                    else:
                        px.append(rgb(c, 50))
            cube(b, px, True)
        elif kind in ('basin', 'trough'):
            side = noise(i, c, border=shade(c, 0.6))
            for y in (5, 10):
                for x in range(16):
                    side[y * 16 + x] = rgb(shade(c, 0.7))
            empty = inner(noise(i, c), shade(c, 0.5))
            full = inner(noise(i, c), acc, seed=3)
            ready = inner(noise(i, c), light(acc, 0.25), seed=4)
            for x, y in ((5, 5), (6, 5), (9, 9), (10, 9), (7, 11)):
                ready[y * 16 + x] = rgb(0xF0C040)
            variants = {}
            for st, top in enumerate((empty, full, ready)):
                top_side(f'{b}_{st}', top, side)
                variants[f'state={st}'] = {'model': f'terres_brisees:block/{b}_{st}'}
            js(A / f'blockstates/{b}.json', {'variants': variants})
            js(A / f'items/{b}.json', {'model': {'type': 'minecraft:model', 'model': f'terres_brisees:block/{b}_1'}})
        elif kind == 'canal':
            side = noise(i, c, border=shade(c, 0.7))
            top = noise(i, c)
            for y in range(16):
                for x in range(4, 12):
                    top[y * 16 + x] = rgb(acc if (x + y) % 5 else light(acc, 0.3))
            top_side(b, top, side)
            js(A / f'blockstates/{b}.json', {'variants': {'': {'model': f'terres_brisees:block/{b}'}}})
            js(A / f'items/{b}.json', {'model': {'type': 'minecraft:model', 'model': f'terres_brisees:block/{b}'}})
        elif kind == 'gate':
            px = []
            for y in range(16):
                for x in range(16):
                    d = max(abs(x - 7.5), abs(y - 7.5))
                    v = c if d > 6 else light(acc, 0.5) if d < 2 else acc if d < 4 else shade(acc, 0.6)
                    px.append(rgb(v))
            cube(b, px)
        else:
            cube(b, noise(i, c, acc))
        block_loot(b)


# ------------------------------------------------------------------ creatures

TEX = 128


class Model:
    def __init__(self, name):
        self.name = name
        self.bones = []
        self.regions = []
        self.cur = [0, 0, 0]

    def cube(self, origin, size, slot):
        w, h, d = size
        uw, uh = 2 * (w + d), h + d
        if self.cur[0] + uw > TEX:
            self.cur = [0, self.cur[1] + self.cur[2], 0]
        u, v = self.cur[0], self.cur[1]
        self.cur[0] += uw
        self.cur[2] = max(self.cur[2], uh)
        assert v + uh <= TEX, self.name
        self.regions.append((u, v, uw, uh, slot))
        return {'origin': origin, 'size': size, 'uv': [u, v]}

    def bone(self, name, pivot, cubes=(), parent='root'):
        b = {'name': name, 'pivot': pivot}
        if parent:
            b['parent'] = parent
        if cubes:
            b['cubes'] = list(cubes)
        self.bones.append(b)

    def save(self, anims, bounds=2):
        js(A / f'geckolib/models/entity/{self.name}.geo.json', {'format_version': '1.12.0', 'minecraft:geometry': [{
            'description': {'identifier': f'geometry.{self.name}', 'texture_width': TEX, 'texture_height': TEX,
                            'visible_bounds_width': bounds, 'visible_bounds_height': bounds, 'visible_bounds_offset': [0, 0.5, 0]},
            'bones': self.bones}]})
        js(A / f'geckolib/animations/entity/{self.name}.animation.json', {'format_version': '1.8.0', 'animations': anims})

    def texture(self, name, palette, seed=1):
        r = random.Random(seed)
        px = [(0, 0, 0, 0)] * (TEX * TEX)
        for u, v, w, h, slot in self.regions:
            c = palette[slot]
            for y in range(v, v + h):
                for x in range(u, u + w):
                    k = r.uniform(0.88, 1.1)
                    col = palette[1] if slot == 0 and r.random() < 0.08 else c
                    px[y * TEX + x] = rgb(shade(col, k))
        png(A / f'textures/entity/{name}.png', px, TEX, TEX)


def rot(**f):
    return {'rotation': {k[1:].replace('_', '.'): v for k, v in f.items()}}


def pos(**f):
    return {'position': {k[1:].replace('_', '.'): v for k, v in f.items()}}


def anim(length, bones, loop=True):
    return {'loop': loop, 'animation_length': length, 'bones': bones}


def quadruped(name, body=(6, 5, 8), head=5, leg=4, ears=2, tail=4, extra=None):
    m = Model(name)
    bw, bh, bd = body
    m.bone('root', [0, 0, 0], parent=None)
    y = leg
    m.bone('body', [0, y, 0], [m.cube([-bw // 2, y, -bd // 2], [bw, bh, bd], 0), m.cube([-bw // 2 + 1, y + bh, -bd // 2 + 1], [bw - 2, 1, bd - 2], 1)])
    hz = -bd // 2 - head + 1
    hy = y + bh - 2
    m.bone('head', [0, hy, -bd // 2], [m.cube([-head // 2, hy, hz], [head, head, head], 0),
                                        m.cube([-1, hy, hz - 2], [2, 2, 2], 1),
                                        m.cube([-head // 2, hy + head - 2, hz - 1], [1, 1, 1], 2),
                                        m.cube([head // 2 - (1 - head % 2), hy + head - 2, hz - 1], [1, 1, 1], 2),
                                        m.cube([-head // 2, hy + head, hz + 2], [1, ears, 1], 1),
                                        m.cube([head // 2 - (1 - head % 2), hy + head, hz + 2], [1, ears, 1], 1)], 'body')
    m.bone('tail', [0, y + bh - 1, bd // 2], [m.cube([-1, y + bh - 2, bd // 2], [2, 2, tail], 1)], 'body')
    legs = []
    for n, (sx, sz) in {'fl': (-1, -1), 'fr': (1, -1), 'bl': (-1, 1), 'br': (1, 1)}.items():
        x = -bw // 2 if sx < 0 else bw // 2 - 2
        z = -bd // 2 if sz < 0 else bd // 2 - 2
        m.bone(n, [x + 1, y, z + 1], [m.cube([x, 0, z], [2, y, 2], 1)])
        legs.append(n)
    if extra:
        extra(m, y, bw, bh, bd, hy, hz, head)
    walk = {n: rot(t0=[30 if i % 3 == 0 else -30, 0, 0], t0_3=[-30 if i % 3 == 0 else 30, 0, 0], t0_6=[30 if i % 3 == 0 else -30, 0, 0])
            for i, n in enumerate(legs)}
    m.save({'idle': anim(2.0, {'tail': rot(t0=[0, -15, 0], t1=[0, 15, 0], t2=[0, -15, 0]), 'head': rot(t0=[0, 0, 0], t1=[5, 0, 0], t2=[0, 0, 0])}),
            'walk': anim(0.6, walk),
            'attack': anim(0.4, {'head': rot(t0=[0, 0, 0], t0_2=[25, 0, 0], t0_4=[0, 0, 0])}, False)})
    return m


def bird(name):
    m = Model(name)
    m.bone('root', [0, 0, 0], parent=None)
    m.bone('body', [0, 6, 0], [m.cube([-2, 5, -3], [4, 4, 6], 0), m.cube([-1, 6, 3], [2, 1, 4], 1)])
    m.bone('head', [0, 8, -3], [m.cube([-2, 7, -6], [4, 4, 4], 0), m.cube([-1, 8, -8], [2, 1, 2], 2),
                                m.cube([-3, 9, -5], [1, 1, 1], 2), m.cube([2, 9, -5], [1, 1, 1], 2)], 'body')
    m.bone('lw', [-2, 8, 0], [m.cube([-9, 8, -2], [7, 1, 4], 1)], 'body')
    m.bone('rw', [2, 8, 0], [m.cube([2, 8, -2], [7, 1, 4], 1)], 'body')
    flap = {'lw': rot(t0=[0, 0, -30], t0_25=[0, 0, 30], t0_5=[0, 0, -30]), 'rw': rot(t0=[0, 0, 30], t0_25=[0, 0, -30], t0_5=[0, 0, 30])}
    m.save({'idle': anim(0.5, flap), 'walk': anim(0.5, flap), 'attack': anim(0.4, {'head': rot(t0=[0, 0, 0], t0_2=[20, 0, 0], t0_4=[0, 0, 0])}, False)})
    return m


def fish(name):
    m = Model(name)
    m.bone('root', [0, 0, 0], parent=None)
    m.bone('body', [0, 6, 0], [m.cube([-2, 4, -4], [4, 5, 8], 0), m.cube([0, 9, -2], [1, 2, 4], 1),
                               m.cube([-3, 7, -3], [1, 1, 1], 2), m.cube([2, 7, -3], [1, 1, 1], 2),
                               m.cube([-4, 5, -1], [2, 1, 2], 1), m.cube([2, 5, -1], [2, 1, 2], 1)])
    m.bone('tail', [0, 6, 4], [m.cube([0, 3, 4], [1, 7, 3], 1)], 'body')
    sw = {'tail': rot(t0=[0, -25, 0], t0_5=[0, 25, 0], t1=[0, -25, 0]), 'body': pos(t0=[0, 0, 0], t0_5=[0, 1, 0], t1=[0, 0, 0])}
    m.save({'idle': anim(1.0, sw), 'walk': anim(1.0, sw), 'attack': anim(0.4, {'body': rot(t0=[0, 0, 0], t0_2=[15, 0, 0], t0_4=[0, 0, 0])}, False)})
    return m


def wisp(name):
    m = Model(name)
    m.bone('root', [0, 0, 0], parent=None)
    m.bone('body', [0, 7, 0], [m.cube([-3, 4, -3], [6, 6, 6], 0), m.cube([-2, 7, -4], [1, 2, 1], 2), m.cube([1, 7, -4], [1, 2, 1], 2),
                               m.cube([-2, 10, -2], [4, 1, 4], 1), m.cube([-1, 1, -1], [2, 3, 2], 1)])
    m.bone('ring', [0, 7, 0], [m.cube([-6, 6, -1], [2, 2, 2], 2), m.cube([4, 6, -1], [2, 2, 2], 2)], 'body')
    fl = {'body': pos(t0=[0, 0, 0], t1=[0, 2, 0], t2=[0, 0, 0]), 'ring': rot(t0=[0, 0, 0], t1=[0, 180, 0], t2=[0, 360, 0])}
    m.save({'idle': anim(2.0, fl), 'walk': anim(2.0, fl), 'attack': anim(0.4, {'body': rot(t0=[0, 0, 0], t0_2=[0, 90, 0], t0_4=[0, 0, 0])}, False)})
    return m


def caravan():
    m = Model('caravane')
    m.bone('root', [0, 0, 0], parent=None)
    m.bone('body', [0, 6, 0], [m.cube([-7, 5, -9], [14, 3, 18], 0), m.cube([-6, 8, -8], [12, 9, 16], 1),
                               m.cube([-5, 17, -7], [10, 2, 14], 2), m.cube([-1, 6, -16], [2, 2, 7], 0)])
    for n, x, z in (('w1', -9, -6), ('w2', 7, -6), ('w3', -9, 6), ('w4', 7, 6)):
        m.bone(n, [x + 1, 4, z], [m.cube([x, 0, z - 4], [2, 8, 8], 0)])
    spin = {n: rot(t0=[0, 0, 0], t1=[360, 0, 0]) for n in ('w1', 'w2', 'w3', 'w4')}
    m.save({'idle': anim(2.0, {'body': pos(t0=[0, 0, 0], t2=[0, 0, 0])}), 'walk': anim(1.0, spin),
            'attack': anim(0.4, {'body': rot(t0=[0, 0, 0], t0_4=[0, 0, 0])}, False)}, 3)
    m.texture('caravane', (0x8A5A2E, 0xE8DCC0, 0xB04030))


def ally():
    m = Model('allie')
    m.bone('root', [0, 0, 0], parent=None)
    m.bone('body', [0, 12, 0], [m.cube([-6, 12, -4], [12, 12, 8], 0), m.cube([-2, 16, -5], [4, 4, 1], 2)])
    m.bone('head', [0, 24, 0], [m.cube([-4, 24, -4], [8, 8, 8], 0), m.cube([-3, 27, -5], [2, 1, 1], 2), m.cube([1, 27, -5], [2, 1, 1], 2),
                                m.cube([-1, 32, -3], [2, 3, 6], 1)], 'body')
    m.bone('la', [-8, 23, 0], [m.cube([-10, 11, -2], [4, 13, 4], 1)], 'body')
    m.bone('ra', [8, 23, 0], [m.cube([6, 11, -2], [4, 13, 4], 1)], 'body')
    m.bone('ll', [-3, 12, 0], [m.cube([-5, 0, -2], [4, 12, 4], 1)])
    m.bone('rl', [3, 12, 0], [m.cube([1, 0, -2], [4, 12, 4], 1)])
    m.save({'idle': anim(2.0, {'la': rot(t0=[0, 0, 3], t1=[0, 0, 7], t2=[0, 0, 3]), 'ra': rot(t0=[0, 0, -3], t1=[0, 0, -7], t2=[0, 0, -3])}),
            'walk': anim(1.0, {'ll': rot(t0=[30, 0, 0], t0_5=[-30, 0, 0], t1=[30, 0, 0]), 'rl': rot(t0=[-30, 0, 0], t0_5=[30, 0, 0], t1=[-30, 0, 0]),
                               'la': rot(t0=[-20, 0, 0], t0_5=[20, 0, 0], t1=[-20, 0, 0]), 'ra': rot(t0=[20, 0, 0], t0_5=[-20, 0, 0], t1=[20, 0, 0])}),
            'attack': anim(0.5, {'ra': rot(t0=[0, 0, 0], t0_2=[-120, 0, 0], t0_5=[0, 0, 0])}, False)}, 4)
    for i, (f, (_, _, _, pal)) in enumerate(cat.FACTION_BUILDINGS.items()):
        m.texture(f'allie_{f}', pal, i)


def basket(m, y, bw, bh, bd, hy, hz, head):
    m.bone('basket', [0, y + bh, 0], [m.cube([-2, y + bh + 1, -1], [4, 3, 4], 2)], 'body')


def armor(m, y, bw, bh, bd, hy, hz, head):
    m.bone('armor', [0, y + bh, 0], [m.cube([-bw // 2 - 1, y + 1, -bd // 2 + 1], [bw + 2, bh, 3], 2)], 'body')


def creatures():
    models = {'glaneur': quadruped('familier_glaneur', extra=basket),
              'eclaireur': bird('familier_eclaireur'),
              'gardien': quadruped('familier_gardien', (7, 6, 10), 6, 5, 2, 5, armor),
              'ondin': fish('familier_ondin'),
              'passeur': wisp('familier_passeur')}
    for f in cat.FAMILIARS:
        for i, (s, _, pal, _) in enumerate(f[7]):
            models[f[0]].texture(f'familier_{f[0]}_{s}', pal, i + 1)
    caravan()
    ally()


def main():
    for name, (_, _, spec) in cat.ITEMS.items():
        base.item(name, sprite(*spec), spec[0] == 'wand')
    for name, (_, _, stem, fruit, _) in cat.CROPS.items():
        base.item(f'graines_{name}', sprite('seeds', fruit))
        base.crop(name, stem, fruit)
    blocks()
    creatures()
    crops = [f'terres_brisees:culture_{c}' for c in list(base.CROPS) + list(cat.CROPS)]
    js(ROOT / 'data/minecraft/tags/block/crops.json', {'values': crops})
    js(ROOT / 'data/minecraft/tags/block/maintains_farmland.json', {'values': crops})
    js(ROOT / 'terres_brisees_expansion.json', cat.registry())


if __name__ == '__main__':
    main()
