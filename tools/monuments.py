"""Adaptation des deux monuments de cent niveaux : la mairie et le Cœur du monde.

Appelé par tools/generate_designs.py pour les dossiers dont design.json porte "monument": true.
Leurs maquettes sont enregistrées en différences, une par étape de dix niveaux (l'air marque un
retrait). Chaque étape, la première comprise, est répartie sur ses dix niveaux.
"""
import json
import math
from collections import Counter, defaultdict, deque

import generate_designs as G
import schematic_io
from design_blocks import *  # noqa: F403
from progress_materials import decode

CRYSTAL = 'terres_brisees:cristal_du_coeur'
LIGHTS = ('pearlescent_froglight', 'sea_lantern', 'ochre_froglight', 'verdant_froglight', 'glowstone', 'shroomlight')


def is_monument(building):
    f = G.SRC / building / 'design.json'
    return f.exists() and json.loads(f.read_text(encoding='utf-8')).get('monument', False)


def load(building):
    cfg = json.loads((G.SRC / building / 'design.json').read_text(encoding='utf-8'))
    files = sorted((int(f.stem.split('_')[1]), f) for f in (G.SRC / building).glob('niveau_*.nbt'))
    frames, cur, size = {}, {}, None
    for L, f in files:
        size, delta = decode(f.read_bytes())
        for p, s in delta.items():
            if s[0] == G.AIR[0]:
                cur.pop(p, None)
            else:
                cur[p] = s
        frames[L] = dict(cur)
    return frames, tuple(size), cfg


def noise(x, y, z, s=0):
    v = ((x * 73856093) ^ (y * 19349663) ^ (z * 83492791) ^ (s * 2654435761)) & 0xffffffff
    v = ((v ^ (v >> 13)) * 1274126177) & 0xffffffff
    return ((v ^ (v >> 16)) & 0xffff) / 65536


def patch(p, sc=3, s=0):
    """Valeur stable par petite plaque, pour garder une texture en taches."""
    x, y, z = p
    return noise((x + (y // sc) % 2) // sc, y // sc, (z + (y // sc) % 2) // sc, s)


# ------------------------------------------------------------------ matériaux

ALWAYS_HERE = {
    'light': None, 'waxed_weathered_copper_golem_statue': 'decorated_pot', 'cave_vines': 'flowering_azalea_leaves',
    'cave_vines_plant': 'azalea_leaves', 'observer': 'polished_blackstone', 'waxed_oxidized_copper_bulb': 'sea_lantern',
    'tinted_glass': 'gray_stained_glass',
}

# Remplaçants propres aux monuments quand un matériau n'est pas encore disponible.
LOOK_HERE = {
    'brique_abime': 'deepslate_tiles', 'brique_givre': 'light_blue_terracotta',
    'polished_blackstone_bricks': 'deepslate_bricks', 'cracked_polished_blackstone_bricks': 'cracked_deepslate_tiles',
    'polished_blackstone': 'polished_deepslate', 'dark_prismarine': 'cyan_terracotta',
    'end_rod': 'waxed_oxidized_lightning_rod', 'pearlescent_froglight': 'sea_lantern',
    'warped_planks': 'spruce_planks', 'warped_stairs': 'spruce_stairs', 'warped_fence': 'spruce_fence',
}
for _src, _dst in (('polished_blackstone_brick', 'deepslate_tile'), ('polished_blackstone', 'polished_deepslate'),
                   ('dark_prismarine', 'deepslate_tile')):
    for _k in ('stairs', 'slab', 'wall'):
        LOOK_HERE[f'{_src}_{_k}'] = f'{_dst}_{_k}'


def avail(st, stage):
    for _ in range(6):
        if st is None or gate(st[0]) <= stage:
            return st
        n = short(st)
        if n == 'amethyst_cluster':
            return state('purple_candle', lit='true') if prop(st, 'facing', 'up') == 'up' else None
        st = reshape(st, LOOK_HERE[n]) if n in LOOK_HERE else lookalike(st)
    return st if st is None or gate(st[0]) <= stage else None


def prepare(raw):
    out = {}
    for p, st in raw.items():
        n = short(st)
        if n in ALWAYS_HERE:
            if ALWAYS_HERE[n] is None:
                continue
            st = state(ALWAYS_HERE[n])
        out[p] = st
    out = G.clean(out, {})
    cache = {}
    for p, st in out.items():
        if st not in cache:
            cache[st] = with_props(st, distance=None) if K(st) == 'leaves' else st
        out[p] = cache[st]
    return out


def opaque_(st):
    return st is not None and (K(st) in ('cube', 'gravity') or st[0] == CRYSTAL)


def hollow(frames):
    """Vide l'intérieur invisible des volumes pleins, cristal compris."""
    solid_ = {L: {p for p, s in f.items() if opaque_(s)} for L, f in frames.items()}
    last = frames[max(frames)]
    wet = {add(p, d) for p, s in last.items() if K(s) == 'water' for d in N6}
    gone = set()
    for p in solid_[max(frames)]:
        n = short(last[p])
        if n in WORKSTATIONS or n in SOIL or p in wet:
            continue
        nb = [(p[0] + a, p[1] + b, p[2] + c) for a, b, c in N6 if p[1] + b >= 0]
        if all(q in solid_[max(frames)] for q in nb) and all(all(q in s for q in nb) for s in solid_.values() if p in s):
            gone.add(p)
    drop(frames, gone)
    return gone


def drop(frames, gone):
    for f in frames.values():
        for p in gone:
            f.pop(p, None)


# ------------------------------------------------------------------ Cœur du monde

C, RING, ROOM = 49, 74, 150
CLAW_PTS = [(0, 22, 6.2), (12, 24, 5.2), (28, 26, 4.4), (48, 28, 4.0), (96, 28, 4.0), (112, 27, 3.8),
            (124, 24.5, 3.6), (134, 20, 3.4), (141, 15, 3.2), (145, 11, 3.0)]
# Cristaux du Cœur cumulés à la fin de chaque étape : au plus ceux de l'ancien plan.
FRACTURE = 128
CRYSTALS = [33, 124, 235, 356, 487, 628, 779, 940, 1111, 1292]
# Ascenseur de cristal : (niveau, socle, arrivée, destination). Le cristal à toucher est posé sur le socle.
LIFTS = [
    (40, (51, 1, 70), (48, 75, 87), 'anneau'),
    (40, (46, 75, 87), (49, 1, 72), 'sol'),
    (90, (52, 75, 87), (49, 151, 62), 'salle'),
    (90, (51, 151, 63), (50, 75, 87), 'anneau'),
]


def camp(p): return 36 <= p[0] <= 40 and 60 <= p[2] <= 64 and p[1] <= 4


def rad(p): return math.hypot(p[0] - C, p[2] - C)


def claw_at(y):
    for (y0, t0, w0), (y1, t1, w1) in zip(CLAW_PTS, CLAW_PTS[1:]):
        if y0 <= y <= y1:
            f = (y - y0) / (y1 - y0)
            return t0 + (t1 - t0) * f, w0 + (w1 - w0) * f
    return CLAW_PTS[-1][1:]


def shaft_r(y):
    if y < 16: return 9.2 - (y - 5) * 0.3
    if y < 58: return 5.9 - (y - 16) * 0.03
    return 4.7 + (y - 57) * 0.45


def heart_r(y):
    if y <= 100: return ((y - 70) / 30) ** 0.85 * 22.5
    return ((138 - y) / 38) ** 1.05 * 22.5


def in_heart(p, k=1.0):
    x, y, z = p
    yy = 100 + (y - 100) / k
    if not 70 <= yy <= 138:
        return False
    dx, dz = abs(x - C), abs(z - C)
    return max(dx, dz) * 0.55 + (dx + dz) * 0.45 <= heart_r(yy) * k + 0.25


def thin_shells(frames):
    """Ramène à un bloc la doublure intérieure, invisible, des griffes et du fût."""
    last = frames[max(frames)]

    def depth(p):
        x, y, z = p
        if 20 <= y <= 96:
            t, w = claw_at(y)
            t = round(t * 2) / 2
            d = math.hypot(abs(x - C) - t, abs(z - C) - t)
            if d <= w:
                return w - d
        if 26 <= y <= 66 and rad(p) <= shaft_r(y):
            return shaft_r(y) - rad(p)
        return -1

    gone = set()
    for p, st in last.items():
        if not opaque_(st):
            continue
        d = depth(p)
        if d < 1.3:
            continue
        # Seuls les vides tournés vers l'intérieur sont admis.
        if all(opaque_(last.get(add(p, e))) or (e != DOWN and depth(add(p, e)) > d) for e in N6):
            gone.add(p)
    drop(frames, gone)
    return gone


def light(p, st):
    """Garde la lueur du cristal avec moins de blocs lumineux."""
    x, y, z = p
    n = short(st)
    r = rad(p)
    pale = state('white_concrete')
    if y < 30 and r < 8:
        # Éclat de départ : quelques cristaux du Cœur éclairent la gaine de verre.
        if (x, z) == (C, C):
            return state(CRYSTAL) if y % 3 == 1 else state('pink_stained_glass')
        if r > 2.5 and y == 7:
            return state(CRYSTAL)
        return state('white_stained_glass' if n == 'sea_lantern' else 'pink_stained_glass')
    if 71 <= y <= 138 and in_heart(p):
        if (x, z) == (C, C) and in_heart(p, 0.56):
            return st if y % 4 == 0 else pale
        if in_heart(p, 0.56):
            return st if (x + y + z) % 2 == 0 else pale
        return st
    if 88 <= y <= 116 and 27.5 <= r <= 30.5:
        return st if (x + y + z) % 2 == 0 else pale
    if 138 < y < 142:
        return st if (x, z) == (C, C) else pale
    return st


def coeur_materials(frames):
    done, crystals = {}, 0
    for i, L in enumerate(frames):
        f = frames[L]
        start = L - 9
        fresh = {}
        # La dernière étape garde quelques briques de fracture, que la forge sait alors produire.
        sealed = set()
        if start > gate('terres_brisees:brique_fracture'):
            cand = [p for p, st in f.items() if p not in done and short(st) == 'brique_fracture']
            sealed = set(sorted(cand, key=lambda p: (patch(p, 2, 5), p))[:FRACTURE])
        for p in sorted(f, key=lambda q: (q[1], q[0], q[2])):
            if p in done:
                continue
            st = f[p]
            n = short(st)
            x, y, z = p
            if p in sealed:
                pass
            elif n == 'brique_fracture':
                # La pierre de fracture coûte du cristal : même teinte à toutes les étapes.
                st = state('deepslate_tiles' if patch(p, 3, 3) < 0.2 else 'blue_terracotta')
            elif n == 'pierre_fracture':
                st = state('blue_terracotta')
            elif n in ('brique_echo', 'pierre_echo') and start < 56:
                st = state('purple_concrete' if patch(p, 3, 7) < 0.25 else 'blue_terracotta')
            elif n == 'brique_abime' and start < 62:
                st = state('deepslate_tiles')
            elif n in LIGHTS:
                st = light(p, st)
            elif n == 'daylight_detector' and (x + z) % 2:
                st = state('polished_blackstone_slab', type='bottom')
            elif n == 'blast_furnace' and abs(z - C) == 25:
                st = state('furnace', facing=prop(st, 'facing'))
            elif n == 'anvil' and z < C:
                st = state('smithing_table')
            elif n == 'flowering_azalea' and f.get(add(p, DOWN)) and short(f[add(p, DOWN)]) not in SOIL:
                st = state('moss_carpet')
            fresh[p] = st
        want = [p for p, st in fresh.items() if st[0] == CRYSTAL]
        room = max(0, CRYSTALS[i] - crystals - sum(1 for s, *_ in LIFTS if s == L))
        if len(want) > room:
            # Les cristaux gardés sont répartis sur toute la hauteur, de préférence à découvert.
            def exposed(p):
                return any(not opaque_(f.get(add(p, d))) for d in H4)
            ranked = sorted(want, key=lambda p: (not exposed(p), noise(*p, 11)))
            keep = set(ranked[:room])
            for p in want:
                if p not in keep:
                    fresh[p] = state('amethyst_block')
        crystals += min(room, len(want)) + sum(1 for s, *_ in LIFTS if s == L)
        for p, st in fresh.items():
            done[p] = st if L == 10 else avail(st, start)
        frames[L] = {p: done[p] for p in f if done[p] is not None}


def coeur_access(frames):
    for L, f in frames.items():
        for s, base, land, _ in LIFTS:
            if L >= s:
                f[base] = state('polished_deepslate')
                f[add(base, UP)] = state(CRYSTAL)
                f.pop(land, None)
                f.pop(add(land, UP), None)
        if L >= 40:
            # Passage voûté à travers chacune des quatre griffes, pour faire le tour de l'anneau.
            for sx in (-1, 1):
                for sz in (-1, 1):
                    for i in range(22, 35):
                        for j in range(22, 35):
                            if math.hypot(i - 28, j - 28) > 6:
                                continue
                            off = abs((i + j - 56) / 1.414)
                            x, z = C + sx * i, C + sz * j
                            if off < 1.5:
                                f.setdefault((x, RING, z), state('polished_tuff'))
                                for y in range(RING + 1, RING + (5 if off < 0.8 else 4)):
                                    f.pop((x, y, z), None)
                                if off < 0.8:
                                    f[(x, RING + 5, z)] = state('sea_lantern' if abs(i - j) <= 1 else 'polished_tuff')
        if L >= 60:
            # Porte de la coupole d'observation et retrait du garde-corps qui la traversait.
            ox, oz = C + 38, C - 14
            for p in [p for p in f if p[1] == RING + 1 and math.hypot(p[0] - ox, p[2] - oz) < 6.8 and K(f[p]) == 'wall']:
                del f[p]
            for x in range(ox - 7, ox - 4):
                for z in (oz - 1, oz, oz + 1):
                    for y in (RING + 1, RING + 2, RING + 3):
                        f.pop((x, y, z), None)
            for z in range(oz + 5, oz + 8):
                for x in (ox - 1, ox, ox + 1):
                    for y in (RING + 1, RING + 2, RING + 3):
                        f.pop((x, y, z), None)
        if L >= 90:
            # Éclairage de la salle de commande, pris dans le plancher.
            for k in range(8):
                for r, off in ((8, 0), (13, 0), (16, 22.5)):
                    a = math.radians(k * 45 + off)
                    p = (round(C + r * math.cos(a)), ROOM, round(C + r * math.sin(a)))
                    if p in f:
                        f[p] = state('sea_lantern')
        if L >= 100:
            for dx, dz in ((6, 0), (-6, 0), (0, 6), (0, -6)):
                p = (C + dx, ROOM + 27, C + dz)
                if p in f:
                    f[p] = state('sea_lantern')


# ------------------------------------------------------------------ mairie

def mairie_materials(frames):
    done = {}
    for L, f in frames.items():
        out = {}
        for p, st in f.items():
            k = (p, st)
            if k not in done:
                n = short(st)
                new = st
                if n == 'bookshelf' and L > 10 and not (p[1] in (3, 5) and (p[0] + p[2] + p[1] // 2) % 2 == 0):
                    new = state('spruce_planks' if p[1] % 2 else 'dark_oak_planks')
                elif n == 'bell' and abs(p[0] - 99) + abs(p[2] - 30) == 4:
                    new = state('lantern', hanging='true')
                done[k] = new if L == 10 else avail(new, L - 9)
            if done[k] is not None:
                out[p] = done[k]
        out[(96, 2, 40)] = state('chest', facing='south', type='single')
        frames[L] = out
    # Aucune fleur ne pousse là où la veine de cristal remplacera la terre.
    vein = {p for f in frames.values() for p, st in f.items() if st[0] == CRYSTAL}
    drop(frames, {q for f in frames.values() for q in (add(p, UP) for p in vein) if q in f and K(f[q]) == 'plant'})


# ------------------------------------------------------------------ découpage

def zone(building, p):
    x, y, z = p
    if building == 'coeur':
        r = rad(p)
        q = (x >= C) * 2 + (z < C)
        if y <= 5:
            return (0, int(((math.degrees(math.atan2(z - C, x - C)) - 90 + 45) % 360) // 90))
        if y >= 140 and r < 27:
            return (4, 0)
        if 71 <= y <= 138 and in_heart(p):
            return (3, 0)
        if r < 12 and y <= 70:
            return (1, 0)
        return (2, q)
    d, side = abs(x - 99), int(x > 99)
    if d <= 11:
        return (0, 1 if z < 39 else 0 if z < 70 else 2)
    if d <= 22 and z >= 62:
        return (0, 2)
    if d <= 24 and z < 64:
        return (1, side)
    if d <= 46:
        return (2, side + (2 if z >= 64 else 0))
    return (3, side + (2 if z > (60 if side == 0 else 55) else 0))


def order_span(building, added):
    groups = defaultdict(list)
    for p in added:
        groups[zone(building, p)].append(p)
    cen = {k: tuple(sum(p[i] for p in v) / len(v) for i in range(3)) for k, v in groups.items()}
    big = [k for k, v in groups.items() if len(v) >= len(added) / 25] or list(groups)
    for k in sorted(groups):
        if k not in big:
            groups[min(big, key=lambda b: (math.dist(cen[b], cen[k]), b))] += groups.pop(k)

    def rank(k):
        low = min(p[1] for p in groups[k])
        if building == 'coeur':
            return (0 if k[0] == 0 else 1 + low // 25, k)
        return (k[0], k[1])

    order = []
    for k in sorted(groups, key=rank):
        v = groups[k]
        y0 = min(p[1] for p in v)
        if building == 'coeur':
            if k[0] == 0:
                order += sorted(v, key=lambda p: (rad(p) + 2 * p[1], p))
            else:
                # Monte par assises en tournant autour du centre.
                order += sorted(v, key=lambda p: (p[1] + (math.atan2(p[2] - C, p[0] - C) + math.pi) / (2 * math.pi) * 4, p))
        else:
            xs = [p[0] for p in v]; zs = [p[2] for p in v]
            wide = max(max(xs) - min(xs), max(zs) - min(zs)) > 18
            # Un corps large avance par travées depuis le centre ; un corps étroit monte par assises.
            w = 0.8 if wide else 0.2
            order += sorted(v, key=lambda p: ((p[1] - y0) + w * math.dist((p[0], p[2]), (99, 45)), p))
    return order


def first_levels(building, B):
    """Répartit la première étape : un début modeste, puis la toiture quand l'ardoise est disponible."""
    if building == 'coeur':
        def part(p):
            x, y, z = p
            r = rad(p)
            return 0 if camp(p) or rad(p) < 13.5 else 1
        phases = [(0, 4), (1, 6)]

        def k(p):
            x, y, z = p
            if part(p) == 1:
                return ((x < C) * 2 + (z < C), y, p)
            return (99 if camp(p) else y, rad(p), p)
    else:
        def part(p):
            x, y, z = p
            if z >= 39 and y >= 11:
                return 2
            return 0 if z >= 39 or x < 89 else 1
        phases = [(0, 3), (1, 4), (2, 3)]

        def k(p):
            x, y, z = p
            if part(p) == 0:
                return (y if y > 1 else 0, z if y > 1 else 0, math.dist((x, z), (99, 45)), p)
            return (y, abs(x - 99) if part(p) == 1 else -abs(x - 99), p)
    own, at = {}, 0
    for ph, n in phases:
        cells = sorted((p for p in B if part(p) == ph), key=k)
        weights = [0.7 + 0.6 * i / max(1, n - 1) for i in range(n)]
        for p, i in cut(cells, weights).items():
            own[p] = at + i
        at += n
    return own


def cut(order, weights):
    total, own, i, acc = sum(weights), {}, 0, weights[0]
    for j, p in enumerate(order):
        while i < len(weights) - 1 and j >= len(order) * acc / total:
            i += 1
            acc += weights[i]
        own[p] = i
    return own


def split(building, L, A, B, n, pinned):
    added = [p for p in B if p not in A and p not in pinned]
    if not A:
        own = first_levels(building, added)
    else:
        own = cut(order_span(building, added), [0.85 + 0.3 * i / (n - 1) for i in range(n)])
    stages = [L - n + 1 + i for i in range(n)]
    for p in added:
        if gate(B[p][0]) > stages[own[p]]:
            new = avail(B[p], stages[own[p]])
            if new is None:
                own[p] = n - 1
            else:
                B[p] = new
    # Raccords : avec la construction voisine.
    near = {}
    for p in added[::5]:
        near.setdefault((p[0] // 8, p[1] // 8, p[2] // 8), own[p])
    for group in G.components([p for p in A if p not in B or key(A[p]) != key(B[p])]):
        c = min(group)
        cell = (c[0] // 8, c[1] // 8, c[2] // 8)
        t = near[min(near, key=lambda q: (math.dist(q, cell), q))]
        for p in group:
            own[p] = t
    own.update(pinned)
    G.settle(A, B, own, n, stages)
    return own


# ------------------------------------------------------------------ assemblage

def support_all(frames, dropped):
    prev = {}
    for L in frames:
        frozen = frozenset(p for p, s in frames[L].items() if prev.get(p) == s)
        G.fix_support(frames[L], frozen, dropped)
        prev = frames[L]


def build(building):
    raw, size, cfg = load(building)
    keys = list(raw)
    frames = {L: prepare(raw.pop(L)) for L in keys}
    hollowed = set()
    if building == 'coeur':
        hollowed |= thin_shells(frames)
        hollowed |= hollow(frames)
        coeur_materials(frames)
        coeur_access(frames)
    else:
        hollowed |= hollow(frames)
        mairie_materials(frames)
    dropped = Counter()
    stages = {L: L - 9 for L in keys}
    support_all(frames, dropped)
    G.reconcile(frames, stages, cfg)
    support_all(frames, dropped)
    G.reconcile(frames, stages, cfg)

    deltas, cur, carried = {}, {}, {}
    for L in keys:
        src = frames[L]
        B = dict(src)
        for p, (old, new) in list(carried.items()):
            if src.get(p) == old:
                if new is None:
                    del B[p]
                else:
                    B[p] = new
            else:
                del carried[p]
        pinned = {}
        if building == 'coeur':
            for s, base, _, _ in LIFTS:
                if s == L:
                    pinned[base] = pinned[add(base, UP)] = 9
        own = split(building, L, cur, B, 10, pinned)
        for p in own:
            if p in src and B.get(p) != src[p]:
                carried[p] = (src[p], B.get(p))
        for i in range(10):
            deltas[L - 9 + i] = {}
        for p, i in own.items():
            deltas[L - 9 + i][p] = B.get(p, G.AIR)
        cur = B
    return deltas, size, cfg, len(cur), dict(hollowed=len(hollowed), dropped=dropped)


def write(building):
    deltas, size, cfg, total, info = build(building)
    folder = schematic_io.D / 'structure' / 'design' / building
    if folder.exists():
        for f in folder.glob('*.nbt'):
            f.unlink()
    entries = []
    for L in sorted(deltas):
        rel = f'design/{building}/niveau_{L}'
        schematic_io.write_nbt(rel, deltas[L], size)
        entries.append({'level': L, 'schematic': schematic_io.tb(rel)})
    doc = {'footprint': list(size), 'sink': 1, 'monument': True, 'entrance': cfg['entree']}
    if cfg.get('etapes'):
        names = {f'stage.terres_brisees.{building}.design.{i}': name for i, name in enumerate(cfg['etapes'], 1)}
        doc['stages'] = {str(i * 10 + 1): k for i, k in enumerate(names)}
        schematic_io.lang(names)
    if building == 'coeur':
        doc['lifts'] = [{'level': s, 'from': list(add(b, UP)), 'to': list(t), 'name': f'message.terres_brisees.lift_{n}'}
                        for s, b, t, n in LIFTS]
    if cfg.get('raccords'):
        doc['joints'] = dict(cfg['raccords'])
    doc['levels'] = entries
    schematic_io.wr(f'design/{building}', doc)
    return f"{building}: {len(deltas[1])} -> {total} blocs, {info['hollowed']} masqués, retraits {dict(info['dropped'].most_common(6))}"


# ------------------------------------------------------------------ vérification

def walk_from(w, start):
    seen, todo = {start}, deque([start])
    while todo:
        for q in w.steps(todo.popleft()):
            if q not in seen:
                seen.add(q); todo.append(q)
    return seen


def check(building, catalog):
    doc = schematic_io.rd(f'design/{building}')
    errors, rows = [], []
    if [e['level'] for e in doc['levels']] != G.all_levels(catalog[building]):
        errors.append('niveaux manquants ou en trop')
    keys = sorted(int(f.stem.split('_')[1]) for f in (G.SRC / building).glob('niveau_*.nbt'))
    joints = {int(k) for k in doc.get('joints', {})}
    size = tuple(doc['footprint'])
    cur = {}
    for e in doc['levels']:
        L = e['level']
        delta = decode((schematic_io.D / 'structure' / (e['schematic'].split(':')[1] + '.nbt')).read_bytes())[1]
        added, changed, removed = [], [], []
        for p, s in delta.items():
            if s[0] == G.AIR[0]:
                if cur.pop(p, None) is not None:
                    removed.append(p)
                continue
            if p not in cur:
                added.append(p)
            elif key(cur[p]) != key(s):
                changed.append(p)
            cur[p] = s
        rows.append((L, len(cur), len(added), len(removed) + len(changed)))
        if len(added) <= len(removed):
            errors.append(f"niveau {L} : le nombre de blocs n'augmente pas")
        if (removed or changed) and next((k for k in keys if k >= L), None) not in joints:
            errors.append(f'niveau {L} : {len(removed) + len(changed)} bloc(s) retiré(s) ou remplacé(s) hors raccord')
        if not any(not all(opaque(cur.get(add(p, d))) for d in N6) for p in added):
            errors.append(f'niveau {L} : aucun ajout visible')
        early = Counter(cur[p][0] for p in added + changed if gate(cur[p][0]) > L)
        if early:
            errors.append(f'niveau {L} : matériau trop tôt {dict(early)}')
        for p in added + changed:
            s = cur[p]
            if not all(0 <= p[i] < size[i] for i in range(3)):
                errors.append(f'niveau {L} : bloc hors emprise')
                break
            q = partner(p, s)
            if q is not None and (q not in cur or cur[q][0] != s[0] or second_half(cur[q]) == second_half(s)):
                errors.append(f'niveau {L} : moitié manquante pour {s[0]} en {p}')
                break
        if L in keys:
            w = G.Walk(cur, size)
            door = tuple(doc['entrance'])
            outside = w.reach()
            if door not in outside:
                errors.append(f'niveau {L} : entrée inaccessible')
            lifts = [l for l in doc.get('lifts', []) if l['level'] <= L]
            areas = [outside]
            for l in lifts:
                to = tuple(l['to'])
                if not w.stand(to):
                    errors.append(f"niveau {L} : arrivée d'ascenseur bloquée en {to}")
                else:
                    areas.append(walk_from(w, to))
            if lifts and not all(any((C + dx, RING + 1, C + dz) in a for a in areas) for dx, dz in ((0, -38), (-38, 0), (38, 0))):
                errors.append(f"niveau {L} : une partie de l'anneau est inaccessible")
            if L >= 60 and not any((C + 36, RING + 1, C - 14) in a for a in areas):
                errors.append(f'niveau {L} : coupole inaccessible')
            for l in lifts:
                at = tuple(l['from'])
                if at not in cur or cur[at][0] != CRYSTAL:
                    errors.append(f"niveau {L} : ascenseur absent en {at}")
                elif not any(G.touches(a, at) for a in areas):
                    errors.append(f"niveau {L} : ascenseur inaccessible en {at}")
    return errors, rows
