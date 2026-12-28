"""Construit un modèle GeckoLib distinct pour chaque boss de la surface."""
import json
import random
import struct
import zlib
from pathlib import Path

A = Path(__file__).resolve().parent.parent / 'src/main/resources/assets/terres_brisees'
TEX = 256


def js(p, d):
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(json.dumps(d, indent=2) + '\n', encoding='utf-8')


def make(s):
    name = 'gardien_' + s['c']
    M, L, S, G, K = s['colors']
    bones, regions, cur = [], [], [0, 0, 0]

    def cube(o, sz, col):
        w, h, d = sz
        uw, uh = 2 * (w + d), h + d
        if cur[0] + uw > TEX:
            cur[0], cur[1], cur[2] = 0, cur[1] + cur[2], 0
        u, v = cur[0], cur[1]
        cur[0] += uw
        cur[2] = max(cur[2], uh)
        assert v + uh <= TEX
        regions.append((u, v, uw, uh, col))
        return {'origin': list(o), 'size': list(sz), 'uv': [u, v]}

    def bone(n, pivot, cubes=(), parent=None, rot=None):
        b = {'name': n, 'pivot': list(pivot)}
        if parent:
            b['parent'] = parent
        if rot:
            b['rotation'] = list(rot)
        if cubes:
            b['cubes'] = list(cubes)
        bones.append(b)

    def eyes(y, z, dx=3):
        return [cube((-dx - 1, y, z - 1), (2, 2, 1), G), cube((dx - 1, y, z - 1), (2, 2, 1), G)]

    def humanoid(bw=14, bh=16, bd=8, leg=14, arm=4, head=9, body=M, limb=M, legs=K, robe=False):
        top = leg + bh
        bone('root', (0, 0, 0))
        parts = [cube((-bw // 2, leg, -bd // 2), (bw, bh, bd), body), cube((-2, leg + bh // 2, -bd // 2 - 1), (4, 4, 1), G)]
        if robe:
            parts.append(cube((-bw // 2 - 1, 2, -bd // 2 - 1), (bw + 2, leg, bd + 2), S))
        bone('body', (0, leg, 0), parts, 'root')
        bone('head', (0, top, 0), [cube((-head // 2, top, -head // 2), (head, head, head), L)] + eyes(top + head // 2, -head // 2), 'body')
        ax = bw // 2 + arm // 2
        bone('right_arm', (-ax, top - 2, 0), [cube((-bw // 2 - arm, top - bh - 2, -arm // 2), (arm, bh + 2, arm), limb)], 'body')
        bone('left_arm', (ax, top - 2, 0), [cube((bw // 2, top - bh - 2, -arm // 2), (arm, bh + 2, arm), limb)], 'body')
        lw = max(3, bw // 3)
        bone('right_leg', (-lw // 2 - 1, leg, 0), [cube((-lw - 1, 0, -lw // 2), (lw, leg, lw), legs)], 'root')
        bone('left_leg', (lw // 2 + 1, leg, 0), [cube((1, 0, -lw // 2), (lw, leg, lw), legs)], 'root')
        return top, ax

    k = s['body']
    if k == 'knight':
        t, ax = humanoid(bw=14, bh=16, bd=8, arm=5)
        bone('helmet', (0, t, 0), [cube((-5, t + 6, -5), (10, 4, 10), S), cube((-1, t + 10, -4), (2, 5, 8), G)], 'head')
        bone('sword', (-ax, t - 16, 0), [cube((-ax - 1, t - 17, -18), (2, 2, 16), L), cube((-ax - 3, t - 18, -3), (6, 4, 1), G)], 'right_arm')
        bone('shield', (ax, t - 10, 0), [cube((ax + 2, t - 16, -6), (2, 12, 10), S)], 'left_arm')
        bone('cape', (0, t, 4), [cube((-7, 6, 4), (14, t - 6, 1), S)], 'body')
    elif k == 'mage':
        t, ax = humanoid(bw=12, bh=14, bd=7, leg=16, arm=4, robe=True, limb=S)
        bone('hat', (0, t + 9, 0), [cube((-7, t + 9, -7), (14, 1, 14), S), cube((-4, t + 10, -4), (8, 6, 8), S), cube((-2, t + 16, -2), (4, 6, 4), S)], 'head')
        bone('staff', (-ax, t - 12, 0), [cube((-ax - 1, 0, -5), (2, t + 8, 2), K), cube((-ax - 2, t + 8, -6), (4, 4, 4), G)], 'right_arm')
    elif k == 'pharaoh':
        t, ax = humanoid(bw=14, bh=16, bd=8, arm=5)
        bone('nemes', (0, t, 0), [cube((-6, t + 5, -5), (12, 5, 10), S), cube((-7, t - 4, -3), (2, 10, 5), S), cube((5, t - 4, -3), (2, 10, 5), S),
                                  cube((-1, t + 10, -5), (2, 3, 2), G)], 'head')
        bone('collar', (0, t, 0), [cube((-9, t - 3, -5), (18, 3, 10), G)], 'body')
        bone('crook', (-ax, t - 16, 0), [cube((-ax - 1, t - 30, -4), (2, 24, 2), G)], 'right_arm')
    elif k == 'fairy':
        t, ax = humanoid(bw=10, bh=12, bd=6, leg=14, arm=3, head=8, robe=True)
        bone('wings', (0, t - 4, 3), [cube((-18, t - 10, 3), (14, 16, 1), L), cube((4, t - 10, 3), (14, 16, 1), L),
                                      cube((-14, t - 18, 3), (10, 8, 1), G), cube((4, t - 18, 3), (10, 8, 1), G)], 'body')
        bone('crown', (0, t + 8, 0), [cube((-4, t + 8, -4), (8, 2, 8), S), cube((-1, t + 10, -1), (2, 4, 2), G)], 'head')
    elif k == 'golem':
        t, ax = humanoid(bw=20, bh=18, bd=12, leg=10, arm=8, head=10, legs=S)
        bone('spikes', (0, t, 0), [cube((-12, t, -2), (4, 8, 4), L), cube((8, t, -2), (4, 8, 4), L), cube((-3, t - 8, 6), (6, 12, 4), L)], 'body')
        bone('brow', (0, t, 0), [cube((-6, t + 7, -6), (12, 3, 12), S)], 'head')
    elif k == 'treant':
        t, ax = humanoid(bw=12, bh=22, bd=10, leg=10, arm=4, head=10, legs=K)
        bone('canopy', (0, t + 10, 0), [cube((-12, t + 8, -12), (24, 8, 24), S), cube((-8, t + 16, -8), (16, 5, 16), L)], 'head')
        bone('branch_r', (-ax, t - 4, 0), [cube((-ax - 8, t - 2, -1), (8, 2, 2), K)], 'right_arm')
        bone('branch_l', (ax, t - 4, 0), [cube((ax, t - 2, -1), (8, 2, 2), K)], 'left_arm')
    elif k == 'serpent':
        bone('root', (0, 0, 0))
        bone('body', (0, 4, 0), [cube((-6, 0, -6), (12, 10, 12), M), cube((-5, 10, -5), (10, 12, 10), L), cube((-4, 22, -4), (8, 10, 8), M)], 'root')
        bone('head', (0, 32, 0), [cube((-6, 32, -8), (12, 8, 12), M), cube((-10, 28, 0), (20, 12, 2), S)] + eyes(36, -8), 'body')
        bone('right_arm', (-5, 22, 0), [cube((-12, 14, -2), (8, 3, 4), S)], 'body')
        bone('left_arm', (5, 22, 0), [cube((4, 14, -2), (8, 3, 4), S)], 'body')
        bone('right_leg', (0, 4, 6), [cube((-4, 0, 6), (8, 6, 12), M)], 'root')
        bone('left_leg', (0, 3, 18), [cube((-2, 0, 18), (4, 4, 10), L)], 'root')
    elif k == 'brute':
        t, ax = humanoid(bw=22, bh=16, bd=14, leg=12, arm=9, head=8, legs=S)
        bone('shoulders', (0, t, 0), [cube((-20, t - 2, -6), (10, 6, 12), S), cube((10, t - 2, -6), (10, 6, 12), S)], 'body')
        bone('fist_r', (-ax, t - 16, 0), [cube((-ax - 6, t - 24, -6), (12, 8, 12), K)], 'right_arm')
        bone('fist_l', (ax, t - 16, 0), [cube((ax - 6, t - 24, -6), (12, 8, 12), K)], 'left_arm')
    elif k == 'witch':
        t, ax = humanoid(bw=12, bh=14, bd=8, leg=14, arm=4, robe=True, limb=S)
        bone('hat', (0, t + 9, 0), [cube((-8, t + 9, -8), (16, 2, 16), K), cube((-4, t + 11, -4), (8, 5, 8), K), cube((-2, t + 16, -1), (5, 6, 5), K)], 'head')
        bone('orbs', (0, t, 0), [cube((-16, t + 2, -2), (4, 4, 4), G), cube((12, t + 2, -2), (4, 4, 4), G), cube((-2, t - 6, 8), (4, 4, 4), G)], 'body')
    elif k == 'beast':
        bone('root', (0, 0, 0))
        bone('body', (0, 12, 0), [cube((-8, 10, -12), (16, 12, 24), M), cube((-6, 22, -10), (12, 3, 18), S)], 'root')
        bone('head', (0, 18, -12), [cube((-6, 14, -22), (12, 10, 10), L), cube((-3, 14, -27), (6, 5, 5), S)] + eyes(20, -22), 'body')
        bone('right_arm', (-6, 12, -8), [cube((-9, 0, -11), (5, 12, 5), K)], 'body')
        bone('left_arm', (6, 12, -8), [cube((4, 0, -11), (5, 12, 5), K)], 'body')
        bone('right_leg', (-6, 12, 8), [cube((-9, 0, 6), (5, 12, 5), K)], 'root')
        bone('left_leg', (6, 12, 8), [cube((4, 0, 6), (5, 12, 5), K)], 'root')
        bone('tail', (0, 18, 12), [cube((-2, 16, 12), (4, 4, 12), S)], 'body')
    elif k == 'reaper':
        t, ax = humanoid(bw=10, bh=16, bd=6, leg=16, arm=3, head=8, body=S, limb=S, legs=K, robe=True)
        bone('hood', (0, t, 0), [cube((-5, t + 6, -5), (10, 4, 10), K), cube((-5, t, 3), (10, 8, 2), K)], 'head')
        bone('scythe', (-ax, t - 16, 0), [cube((-ax - 1, 0, -4), (2, t + 12, 2), K), cube((-ax - 1, t + 10, -18), (2, 3, 16), L)], 'right_arm')

    js(A / f'geckolib/models/entity/{name}.geo.json', {'format_version': '1.12.0', 'minecraft:geometry': [{
        'description': {'identifier': f'geometry.{name}', 'texture_width': TEX, 'texture_height': TEX,
                        'visible_bounds_width': 5, 'visible_bounds_height': 6, 'visible_bounds_offset': [0, 2, 0]}, 'bones': bones}]})

    def r(**f): return {'rotation': {a[1:].replace('_', '.'): v for a, v in f.items()}}
    def p(**f): return {'position': {a[1:].replace('_', '.'): v for a, v in f.items()}}
    sw = 12 if k == 'serpent' else 25
    js(A / f'geckolib/animations/entity/{name}.animation.json', {'format_version': '1.8.0', 'animations': {
        'idle': {'loop': True, 'animation_length': 2.0, 'bones': {
            'body': p(t0=[0, 0, 0], t1=[0, 0.8, 0], t2=[0, 0, 0]), 'head': r(t0=[0, 0, 0], t1=[4, 0, 0], t2=[0, 0, 0]),
            'right_arm': r(t0=[0, 0, 3], t1=[0, 0, 6], t2=[0, 0, 3]), 'left_arm': r(t0=[0, 0, -3], t1=[0, 0, -6], t2=[0, 0, -3])}},
        'walk': {'loop': True, 'animation_length': 1.0, 'bones': {
            'right_leg': r(t0=[sw, 0, 0], t0_5=[-sw, 0, 0], t1=[sw, 0, 0]), 'left_leg': r(t0=[-sw, 0, 0], t0_5=[sw, 0, 0], t1=[-sw, 0, 0]),
            'right_arm': r(t0=[-20, 0, 0], t0_5=[20, 0, 0], t1=[-20, 0, 0]), 'left_arm': r(t0=[20, 0, 0], t0_5=[-20, 0, 0], t1=[20, 0, 0])}},
        'attack': {'loop': False, 'animation_length': 0.5, 'bones': {
            'right_arm': r(t0=[0, 0, 0], t0_2=[-100, 0, 0], t0_35=[-40, 0, 0], t0_5=[0, 0, 0]), 'body': r(t0=[0, 0, 0], t0_2=[0, 15, 0], t0_5=[0, 0, 0])}},
        'slam': {'loop': False, 'animation_length': 1.1, 'bones': {
            'right_arm': r(t0=[0, 0, 0], t0_6=[-150, 0, 0], t0_75=[-60, 0, 0], t1_1=[0, 0, 0]),
            'left_arm': r(t0=[0, 0, 0], t0_6=[-150, 0, 0], t0_75=[-60, 0, 0], t1_1=[0, 0, 0]),
            'body': r(t0=[0, 0, 0], t0_6=[-10, 0, 0], t0_75=[15, 0, 0], t1_1=[0, 0, 0])}}}})

    rng = random.Random(name)
    px = bytearray(TEX * TEX * 4)
    for u, v, w, h, col in regions:
        for y in range(v, v + h):
            for x in range(u, u + w):
                f = rng.uniform(0.85, 1.1) if col != G else 1.0
                if col != G and (x + y) % 7 == 0:
                    f *= 0.85
                i = (y * TEX + x) * 4
                px[i:i + 4] = bytes([min(255, int(ch * f)) for ch in col] + [255])
    raw = b''.join(b'\0' + bytes(px[y * TEX * 4:(y + 1) * TEX * 4]) for y in range(TEX))

    def ch(t, d): return struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d))
    o = A / f'textures/entity/{name}.png'
    o.write_bytes(b'\x89PNG\r\n\x1a\n' + ch(b'IHDR', struct.pack('>IIBBBBB', TEX, TEX, 8, 6, 0, 0, 0)) + ch(b'IDAT', zlib.compress(raw, 9)) + ch(b'IEND', b''))
