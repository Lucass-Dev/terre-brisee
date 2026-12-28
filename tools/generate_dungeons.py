"""Construit un donjon propre à chaque éclat de la surface. L'entrée est toujours au sud."""
import gzip
import io
import math
import random
import struct
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / 'src/main/resources/data/terres_brisees/structure/donjon'


def _s(v):
    b = v.encode()
    return struct.pack('>H', len(b)) + b


def _n(t, name, p): return bytes([t]) + _s(name) + p
def _i(v): return struct.pack('>i', v)
def _c(e): return b''.join(e) + b'\0'
def _l(t, items): return bytes([t]) + _i(len(items)) + b''.join(items)


def write(name, blocks, size):
    pal, idx, ent = [], {}, []
    for (x, y, z), k in sorted(blocks.items(), key=lambda kv: (kv[0][1], kv[0][0], kv[0][2])):
        if k not in idx:
            idx[k] = len(pal)
            pal.append(k)
        ent.append(_c([_n(9, 'pos', _l(3, [_i(x), _i(y), _i(z)])), _n(3, 'state', _i(idx[k]))]))
    pl = []
    for n, props in pal:
        e = [_n(8, 'Name', _s('minecraft:' + n))]
        if props:
            e.append(_n(10, 'Properties', _c([_n(8, a, _s(b)) for a, b in props])))
        pl.append(_c(e))
    root = _n(10, '', _c([_n(3, 'DataVersion', _i(4790)), _n(9, 'size', _l(3, [_i(v) for v in size])),
                          _n(9, 'palette', _l(10, pl)), _n(9, 'blocks', _l(10, ent)), _n(9, 'entities', _l(10, []))]))
    buf = io.BytesIO()
    with gzip.GzipFile(fileobj=buf, mode='wb', mtime=0) as f:
        f.write(root)
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / f'{name}.nbt').write_bytes(buf.getvalue())


# arena half-width, arena depth, wall height, corridor length, antechamber half-width, total height
SHAPES = {
    'fortress': (11, 22, 10, 6, 7, 16), 'dome': (12, 24, 8, 5, 6, 18), 'pyramid': (12, 24, 7, 4, 5, 20),
    'pagoda': (10, 20, 8, 6, 6, 18), 'spires': (11, 22, 10, 5, 6, 22), 'lodge': (10, 20, 8, 7, 6, 16),
    'colonnade': (12, 22, 9, 4, 8, 13), 'keep': (10, 20, 12, 6, 6, 20), 'tower': (10, 20, 10, 6, 5, 26),
    'arena': (13, 26, 7, 4, 7, 12), 'crypt': (10, 22, 8, 8, 6, 14),
}


def make(s):
    style = s['style']
    hw, depth, wh, cl, aw, H = SHAPES[style]
    wall, wall2, trim, accent, floor, light, core, color = s['pal']
    glass = s['dye'] + '_stained_glass'
    rng = random.Random(s['c'])
    W = 2 * hw + 1
    cx = hw
    z0 = 0
    z1 = depth
    c0, c1 = z1, z1 + cl
    a0, a1 = c1, c1 + 8
    L = a1 + 3
    B = {}

    def put(x, y, z, n, **p):
        if 0 <= x < W and 0 <= y < H and 0 <= z < L:
            B[(x, y, z)] = (n, tuple(sorted(p.items())))

    def box(x0, y0, za, x1, y1, zb, n):
        for x in range(x0, x1 + 1):
            for y in range(y0, y1 + 1):
                for z in range(za, zb + 1):
                    put(x, y, z, n() if callable(n) else n)

    def brick():
        r = rng.random()
        return wall if r < 0.7 else wall2 if r < 0.92 else trim

    for x in range(W):
        for z in range(L):
            put(x, 0, z, s['ground'][1] if rng.random() < 0.3 else s['ground'][0])
            for y in range(1, H):
                put(x, y, z, 'air')

    def room(x0, za, x1, zb, h):
        box(x0, 0, za, x1, h, zb, brick)
        box(x0 + 1, 1, za + 1, x1 - 1, h - 1, zb - 1, 'air')
        for x in range(x0 + 1, x1):
            for z in range(za + 1, zb):
                put(x, 0, z, floor if (x + z) % 2 else wall2)

    room(0, z0, W - 1, z1, wh)
    room(cx - 3, c0, cx + 3, c1, 5)
    room(cx - aw, a0, cx + aw, a1, 6)
    box(cx - 1, 1, c0, cx + 1, 4, c1, 'air')
    box(cx - 1, 1, a1, cx + 1, 3, a1, 'air')
    box(cx - 2, 0, a1 + 1, cx + 2, 0, L - 1, trim)
    for x in (cx - 2, cx + 2):
        box(x, 1, a1 + 1, x, 4, a1 + 1, accent)
        put(x, 5, a1 + 1, light)
    box(cx - 1, 4, a1 + 1, cx + 1, 4, a1 + 1, color)

    bz = depth // 2
    # Arena decoration
    for x in range(1, W - 1):
        for z in range(1, z1):
            d = math.hypot(x - cx, z - bz)
            if d < 1:
                put(x, 0, z, core)
            elif d < 3.5:
                put(x, 0, z, color)
            elif 5 < d < 6:
                put(x, 0, z, accent)
    for x in range(2, W - 2, 3):
        put(x, 4, 0, glass)
        put(x, 5, 0, glass)
    for z in range(2, z1 - 1, 3):
        for x in (0, W - 1):
            put(x, 4, z, glass)
            put(x, 5, z, glass)
    for x, z in ((3, 3), (W - 4, 3), (3, z1 - 3), (W - 4, z1 - 3)):
        box(x, 1, z, x, wh - 1, z, trim)
        put(x, 3, z, light)
    for x in range(3, W - 3, 4):
        for z in range(3, z1 - 2, 4):
            put(x, wh, z, light)

    # Exterior silhouette
    if style == 'fortress':
        for x in range(W):
            for z in range(z1 + 1):
                if (x in (0, W - 1) or z in (0, z1)) and (x + z) % 2 == 0:
                    put(x, wh + 1, z, trim)
        for x, z in ((0, 0), (W - 3, 0), (0, z1 - 2), (W - 3, z1 - 2)):
            box(x, wh, z, x + 2, wh + 4, z + 2, brick)
            put(x + 1, wh + 5, z + 1, light)
    elif style == 'dome':
        for x in range(W):
            for z in range(z1 + 1):
                d = math.hypot(x - cx, z - bz) / hw
                if d < 1:
                    top = wh + int((H - wh - 1) * math.sqrt(1 - d * d))
                    box(x, wh, z, x, top, z, color if int(d * 6) % 2 else wall)
        put(cx, H - 1, bz, light)
    elif style == 'pyramid':
        for k in range(H - wh):
            if k > hw:
                break
            box(k, wh + k, k, W - 1 - k, wh + k, z1 - k, wall if k % 3 else color)
        put(cx, min(H - 1, wh + hw), bz, core)
    elif style == 'pagoda':
        for tier in range(3):
            y = wh + tier * 3
            m = tier * 3
            box(m, y, m, W - 1 - m, y, z1 - m, color)
            box(m + 1, y + 1, m + 1, W - 2 - m, y + 2, z1 - m - 1, wall)
        box(cx, wh + 9, bz, cx, H - 1, bz, accent)
    elif style == 'spires':
        for x, z, h in ((1, 1, 10), (W - 2, 1, 10), (1, z1 - 1, 8), (W - 2, z1 - 1, 8), (cx, bz, 11)):
            for k in range(h):
                r = 1 if k < h // 2 else 0
                box(x - r, wh + k, z - r, x + r, wh + k, z + r, wall2 if k % 2 else wall)
            put(x, wh + h, z, light)
    elif style == 'lodge':
        for k in range(hw + 1):
            y = wh + k // 2
            box(k, y, 0, k, y, z1, trim)
            box(W - 1 - k, y, 0, W - 1 - k, y, z1, trim)
            if k:
                box(k, wh, 0, W - 1 - k, y - 1 if y > wh else wh, 0, wall)
                box(k, wh, z1, W - 1 - k, y - 1 if y > wh else wh, z1, wall)
        for x in (0, W - 1):
            for z in range(0, z1 + 1, 4):
                box(x, 0, z, x, wh, z, 'spruce_log')
    elif style == 'colonnade':
        for x in range(0, W, 3):
            for z in (0, z1):
                box(x, wh + 1, z, x, wh + 2, z, accent)
        box(0, wh + 3, 0, W - 1, wh + 3, 0, color)
        box(0, wh + 3, z1, W - 1, wh + 3, z1, color)
        for z in range(0, z1 + 1, 3):
            box(0, wh + 1, z, 0, wh + 2, z, accent)
            box(W - 1, wh + 1, z, W - 1, wh + 2, z, accent)
        box(0, wh + 3, 0, 0, wh + 3, z1, color)
        box(W - 1, wh + 3, 0, W - 1, wh + 3, z1, color)
    elif style == 'keep':
        box(cx - 4, wh, bz - 4, cx + 4, wh + 6, bz + 4, brick)
        for x in range(cx - 4, cx + 5, 2):
            put(x, wh + 7, bz - 4, trim)
            put(x, wh + 7, bz + 4, trim)
        for z in range(bz - 4, bz + 5, 2):
            put(cx - 4, wh + 7, z, trim)
            put(cx + 4, wh + 7, z, trim)
        put(cx, wh + 7, bz, light)
    elif style == 'tower':
        for k in range(H - wh):
            r = max(0, 4 - k // 4)
            for x in range(cx - r, cx + r + 1):
                for z in range(bz - r, bz + r + 1):
                    if math.hypot(x - cx, z - bz) <= r + 0.5:
                        put(x, wh + k, z, color if k % 4 == 0 else wall)
        put(cx, H - 1, bz, light)
    elif style == 'arena':
        for x in range(2, W - 2):
            for z in range(2, z1 - 1):
                if math.hypot(x - cx, z - bz) < hw - 2:
                    put(x, wh, z, 'air')
        for x in range(0, W, 2):
            put(x, wh + 1, 0, accent)
            put(x, wh + 1, z1, accent)
    elif style == 'crypt':
        for k in range(5):
            box(k + 1, wh + k, k + 1, W - 2 - k, wh + k, z1 - 1 - k, wall2 if k % 2 else wall)
        box(cx, wh + 5, bz - 3, cx, wh + 5, bz + 3, accent)
        box(cx - 2, wh + 5, bz, cx + 2, wh + 5, bz, accent)

    # Restore arena lighting that a roof may have covered
    for x in range(2, W - 2, 3):
        for z in range(2, z1 - 1, 3):
            if B[(x, wh, z)][0] != 'air':
                put(x, wh, z, light)
    for x in range(4, W - 4, 4):
        put(x, 2, 0, light)
    for z in range(4, z1 - 3, 4):
        put(0, 2, z, light)
        put(W - 1, 2, z, light)

    # Antechamber
    for x, z in ((cx - aw + 2, a0 + 2), (cx + aw - 2, a0 + 2), (cx - aw + 2, a1 - 2), (cx + aw - 2, a1 - 2)):
        put(x, 6, z, light)
    put(cx, 5, (c0 + c1) // 2, light)
    chests = [[cx - aw + 1, 1, a0 + 1], [cx + aw - 1, 1, a1 - 1]]
    put(*chests[0], 'chest', facing='east', type='single', waterlogged='false')
    put(*chests[1], 'chest', facing='west', type='single', waterlogged='false')

    # Secret room east of the corridor
    sz0 = c0
    sz1 = c0 + 4 if cl >= 4 else c1
    sx0, sx1 = cx + 3, cx + 8
    room(sx0, sz0, sx1, sz1, 4)
    box(sx0, 1, sz0 + 1, sx0, 3, sz1 - 1, accent)
    secret = [sx1 - 1, 1, (sz0 + sz1) // 2]
    put(*secret, 'chest', facing='west', type='single', waterlogged='false')
    put(sx0 + 2, 4, (sz0 + sz1) // 2, light)

    write(s['c'], B, (W, H, L))
    return dict(entrance=[cx, 1, a1 + 1], boss=[cx, 1, bz],
                guards=[[cx - 3, 1, a0 + 4], [cx + 3, 1, a0 + 4], [cx, 1, (c0 + c1) // 2]],
                chests=chests, secret=secret, gate=[[sx0, 1, sz0 + 1], [sx0, 3, sz1 - 1]])
