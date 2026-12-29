#!/usr/bin/env python3
"""Transforme les maquettes détaillées en plans jouables, un niveau après l'autre.

Chaque dossier tools/designs/<bâtiment>/ contient des maquettes niveau_<N>.nbt alignées
sur la même origine, façade au sud, couche y = 0 dans le sol. Un fichier design.json
facultatif règle le bâtiment :
  raccords   {"20": "description"} : transitions où un retrait ou un remplacement est permis
  parcelles  true : les cultures laissent la place aux plantations du joueur
  poste      [x, y, z] : emplacement imposé du poste de travail
  bloc_poste identifiant du bloc utilisé comme poste de travail
  budgets    {"famille": plafond}
  monument   true : monument de cent niveaux, confié à tools/monuments.py

Le script écrit data/terres_brisees/design/<bâtiment>.json et les différences de chaque
niveau dans structure/design/<bâtiment>/. Les anciens plans restent en place pour les
mondes déjà commencés.

Usage : python3 tools/generate_designs.py [bâtiment ...]
"""
import heapq
import json
import math
import sys
from collections import Counter, defaultdict, deque
from multiprocessing import Pool
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import schematic_io  # noqa: E402
from design_blocks import *  # noqa: E402,F403
from progress_materials import decode  # noqa: E402
from repair_progression import buildings, effective_stage  # noqa: E402

SRC = Path(__file__).resolve().parent / 'designs'
AIR = ('minecraft:air', ())
N26 = [(a, b, c) for a in (-1, 0, 1) for b in (-1, 0, 1) for c in (-1, 0, 1) if (a, b, c) != (0, 0, 0)]


def load_source(folder):
    frames = {}
    for f in folder.glob('niveau_*.nbt'):
        frames[int(f.stem.split('_')[1])] = decode(f.read_bytes())[1]
    cfg = json.loads((folder / 'design.json').read_text(encoding='utf-8')) if (folder / 'design.json').exists() else {}
    return dict(sorted(frames.items())), cfg


def legacy(building, data, level):
    for lv in data.get('levels', []):
        if lv['level'] == level and 'schematic' in lv:
            o = lv.get('offset', (0, 0, 0))
            return {add(p, o): s for p, s in schematic_io.read_nbt(lv['schematic'].split(':')[1])[1].items() if s != AIR}
    for st in data.get('stages', []):
        if st['from'] <= level <= st['to'] and 'schematic' in st:
            o = st.get('offset', (0, 0, 0))
            return {add(p, o): s for p, s in schematic_io.read_nbt(st['schematic'].split(':')[1])[1].items() if s != AIR}
    return {}


def all_levels(data):
    out = {lv['level'] for lv in data.get('levels', []) if 'schematic' in lv}
    for st in data.get('stages', []):
        if 'schematic' in st:
            out |= set(range(st['from'], st['to'] + 1))
    return sorted(out)


def legacy_station(building):
    for f in sorted((schematic_io.D / 'workshop').glob('*.json')):
        d = json.loads(f.read_text(encoding='utf-8'))
        if d.get('building', '').split(':')[-1] == building and d.get('station'):
            return tuple(d['station'])
    return None


# ------------------------------------------------------------------ nettoyage

def normalize(st):
    n = short(st)
    if n in ('air', 'cave_air', 'structure_void'):
        return None
    if n in ALWAYS:
        new = ALWAYS[n]
        if new == 'wheat':
            return state('wheat', age='7')
        if new == 'cave_vines':
            return state('cave_vines', berries='true', age='25')
        if new == 'crafting_table':
            return state(new)
        st = reshape(st, new)
        n = new
    if st[0].startswith('terres_brisees:culture_'):
        return state('carrots', age='7')
    k = K(st)
    d = dict(st[1])
    if k == 'leaves':
        d['persistent'] = 'true'
    d.pop('candles', None)
    d.pop('flower_amount', None)
    d.pop('waterlogged', None)
    if n in ('furnace', 'blast_furnace', 'smoker'):
        d.pop('lit', None)
    if n == 'composter':
        d.pop('level', None)
    if n == 'sweet_berry_bush':
        d['age'] = '3'
    if n == 'bamboo':
        d['stage'] = '1'
    if k in ('fence', 'wall', 'pane'):
        d = {}
    if k == 'stairs':
        d.pop('shape', None)
    if k == 'scaffold':
        d = {}
    if n in ('chest', 'trapped_chest'):
        d['type'] = 'single'
    return (st[0], tuple(sorted(d.items())))


def clean(raw, cfg):
    cache, out = {}, {}
    for p, st in raw.items():
        if cfg.get('parcelles') and (K(st) == 'crop' or short(st) == 'farmland'):
            continue
        if st not in cache:
            cache[st] = normalize(st)
        if cache[st] is not None:
            out[p] = cache[st]
    # L'herbe du sol est laissée au terrain, sauf sous une plante.
    for p, st in list(out.items()):
        if p[1] == 0 and short(st) == 'grass_block':
            above = out.get(add(p, UP))
            if above is None or K(above) not in ('plant', 'tall', 'cane', 'carpet', 'floor', 'lantern', 'door', 'cluster', 'attach', 'bell', 'scaffold'):
                del out[p]
    return out


def fix_support(b, frozen=frozenset(), log=None):
    """Répare ou retire ce qui ne tiendrait pas en survie. Les blocs figés ne bougent pas."""
    for _ in range(6):
        changed = False
        order = sorted(b, key=lambda q: q[1])
        order = [p for p in reversed(order) if K(b[p]) == 'hang'] + [p for p in order if K(b[p]) != 'hang']
        for p in order:
            st = b.get(p)
            if st is None or p in frozen:
                continue
            k = K(st)
            q = partner(p, st)
            if q is not None:
                o = b.get(q)
                if o is None or o[0] != st[0] or second_half(o) == second_half(st) or partner(q, o) != p:
                    del b[p]
                    changed = True
                    continue
                if k == 'bed' and prop(o, 'facing') != prop(st, 'facing'):
                    del b[p]
                    changed = True
                    continue
            if k == 'water':
                if p[1] > 0 and any(not (solid(b.get(add(p, d))) or (b.get(add(p, d)) and K(b[add(p, d)]) == 'water')) for d in H4 + [DOWN]):
                    b[p] = state('light_blue_stained_glass')
                    changed = True
                continue
            if short(st) in ('farmland', 'dirt_path'):
                above = b.get(add(p, UP))
                if above is not None and not decor(above) and K(above) != 'gate':
                    b[p] = state('coarse_dirt')
                    changed = True
                elif short(st) == 'farmland' and not any(b.get((p[0] + i, p[1] + j, p[2] + l)) == state('water')
                                                         for i in range(-4, 5) for l in range(-4, 5) for j in (0, 1)):
                    b[p] = state('rooted_dirt')
                    changed = True
                continue
            d = support(st)
            if d is None:
                continue
            s = add(p, d)
            if s[1] < 0:
                continue
            below = b.get(s)
            if holds(st, below, d):
                continue
            changed = True
            if k == 'gravity':
                b[p] = state({'gravel': 'andesite', 'sand': 'sandstone', 'red_sand': 'red_sandstone'}.get(short(st), 'stone'))
                continue
            if k == 'crop':
                if below is not None and short(below) in SOIL:
                    b[p] = state('fern') if short(st) in ('carrots', 'beetroots') else state('short_grass')
                    continue
            if k in ('plant', 'tall', 'mushroom', 'cane') and not second_half(st) and s not in frozen:
                soil = state('podzol') if k == 'mushroom' else state('grass_block') if s[1] == 0 else state('moss_block')
                if (below is None and s[1] == 0) or (below is not None and K(below) == 'cube' and short(below) in NATURAL | {'tuff', 'stone', 'andesite', 'cobblestone', 'mossy_cobblestone'}):
                    b[s] = soil
                    continue
            if d == DOWN and below is None and s[1] == 0 and k not in ('lily', 'crop') and s not in frozen:
                b[s] = state('cobblestone')
                continue
            if k == 'lantern':
                other = with_props(st, hanging='false' if d == UP else 'true')
                od = support(other)
                if holds(other, b.get(add(p, od)), od):
                    b[p] = other
                    continue
            if k == 'cluster':
                for f in ('up', 'down', 'north', 'south', 'east', 'west'):
                    other = with_props(st, facing=f)
                    od = support(other)
                    if holds(other, b.get(add(p, od)), od):
                        b[p] = other
                        break
                else:
                    del b[p]
                continue
            if k == 'vine' and b.get(add(p, UP)) and K(b[add(p, UP)]) == 'vine':
                up = b[add(p, UP)]
                if any(prop(st, f) == 'true' and prop(up, f) == 'true' for f in ('north', 'south', 'east', 'west')):
                    continue
            if log is not None:
                log[short(st)] += 1
            del b[p]
            if q is not None and q not in frozen:
                b.pop(q, None)
        if not changed:
            break
    return b


# ------------------------------------------------------------------ croissance additive

def same_role(a, b):
    return opaque(a) and opaque(b) and budget(a[0]) is None and budget(b[0]) is None and \
        not any(t in short(a) + short(b) for t in ('froglight', 'sea_lantern', 'shroomlight', 'glowstone', 'magma', 'bookshelf', 'bulb'))


def enclosed(b, p):
    return all(add(p, d)[1] < 0 or opaque(b.get(add(p, d))) for d in N6)


def reconcile(frames, stages, cfg):
    """Rend les maquettes additives. Seules les transitions déclarées gardent des raccords."""
    keys = list(frames)
    joints = {int(k) for k in cfg.get('raccords', {})}

    def carry_back(i, p, old, new):
        # Applique `new` à cette position dans les maquettes antérieures qui portaient `old`.
        j = i
        while j >= 0 and frames[keys[j]].get(p) == old:
            if new is None:
                del frames[keys[j]][p]
            else:
                frames[keys[j]][p] = new
            j -= 1

    def first_stage(i, p, old):
        j = i
        while j > 0 and frames[keys[j - 1]].get(p) == old:
            j -= 1
        return stages[keys[j]]

    for i in range(1, len(keys)):
        A, B = frames[keys[i - 1]], frames[keys[i]]
        joint = keys[i] in joints
        for p in sorted(A):
            a = A.get(p)
            if a is None:
                continue
            b = B.get(p)
            if b is not None and key(a) == key(b):
                B[p] = a
                continue
            if b is not None:
                early = gate(b[0]) <= first_stage(i - 1, p, a) and partner(p, a) is None and partner(p, b) is None
                if joint:
                    if same_role(a, b) and (p[1] == 0 or enclosed(B, p) or family(a) == family(b)):
                        if early and p[1] == 0:
                            carry_back(i - 1, p, a, b)
                        else:
                            B[p] = a
                    elif K(a) == K(b) and K(a) in ('stairs', 'slab', 'fence', 'wall', 'trapdoor') and a[1] == b[1]:
                        B[p] = a
                    continue
                if early and (decor(a) or K(a) == 'leaves' or same_role(a, b) or K(a) == K(b) or p[1] == 0):
                    carry_back(i - 1, p, a, b)
                elif decor(a) or (K(a) == 'leaves' and K(b) != 'leaves'):
                    q = partner(p, a)
                    carry_back(i - 1, p, a, None)
                    if q is not None and q in A:
                        carry_back(i - 1, q, A[q], None)
                else:
                    q = partner(p, b)
                    B[p] = a
                    if q is not None and q not in A:
                        B.pop(q, None)
            else:
                if p[1] == 0:
                    B[p] = a
                    continue
                minor = decor(a) or K(a) == 'leaves'
                if joint and not minor:
                    continue
                if not joint and not minor and hidden_inside(B, p):
                    B[p] = a
                    continue
                q = partner(p, a)
                carry_back(i - 1, p, a, None)
                if q is not None and q in A:
                    carry_back(i - 1, q, A[q], None)
        # Un bloc double gardé d'une maquette à l'autre reste entier.
        for p, a in list(A.items()):
            q = partner(p, a)
            if q is not None and B.get(p) == a and q in A and B.get(q) != A[q]:
                if joint:
                    B.pop(p)
                else:
                    B[q] = A[q]


def family(st):
    n = short(st)
    for f in ('deepslate', 'blackstone', 'sandstone', 'quartz', 'tuff', 'copper', 'prismarine', 'purpur'):
        if f in n:
            return f
    if n in ('stone', 'stone_bricks', 'cobblestone', 'andesite', 'polished_andesite', 'smooth_stone', 'mossy_cobblestone',
             'mossy_stone_bricks', 'cracked_stone_bricks', 'chiseled_stone_bricks'):
        return 'stone'
    if n in NATURAL:
        return 'soil'
    return n


def hidden_inside(b, p):
    x, y, z = p
    return all(any(opaque(b.get((x + d[0] * i, y + d[1] * i, z + d[2] * i))) for i in range(1, 12)) for d in H4 + [UP])


def hollow(frames):
    """Vide l'intérieur invisible des volumes pleins."""
    last = frames[max(frames)]
    gone = []
    for p, st in last.items():
        if not opaque(st) or short(st) in WORKSTATIONS or short(st) in SOIL:
            continue
        if p[1] == 0:
            if any(K(last.get(add(p, d), AIR)) == 'water' for d in H4):
                continue
        if all(enclosed(f, p) for f in frames.values() if p in f):
            gone.append(p)
    for p in gone:
        for f in frames.values():
            f.pop(p, None)
    return set(gone)


def limit(frames, cfg):
    """Plafonne les matériaux précieux. Les premiers posés restent, répartis sur le bâtiment."""
    caps = cfg.get('budgets', {})
    used = Counter()
    chosen = {}
    for L, f in frames.items():
        groups = defaultdict(list)
        for p, st in f.items():
            if budget(st[0]) and (p, st[0]) not in chosen:
                groups[budget(st[0])].append(p)
        for (fam, cap), todo in sorted(groups.items()):
            cap = caps.get(fam, cap)
            cells = defaultdict(list)
            for p in sorted(todo, key=lambda p: (-p[1] if fam == 'precieux' else p[1], p)):
                cells[(p[0] // 5, p[1] // 5, p[2] // 5)].append(p)
            ranked = []
            for c, ps in cells.items():
                step = 1 if cap <= 8 else 8
                for i, p in enumerate(ps):
                    ranked.append((i // step, len(ps) > 8, -c[1] if fam == 'precieux' else c[1], c, i, p))
            for *_, p in sorted(ranked):
                chosen[(p, f[p][0])] = used[fam] < cap
                used[fam] += chosen[(p, f[p][0])]
        for p, st in list(f.items()):
            if budget(st[0]) and not chosen[(p, st[0])]:
                new = cheaper(st)
                if new is None:
                    del f[p]
                else:
                    f[p] = new
    return used


def gate_frame(f, prev, stage):
    for p, st in list(f.items()):
        if gate(st[0]) > stage and prev.get(p) != st:
            new = available(st, stage)
            if new is None:
                del f[p]
            else:
                f[p] = new


# ------------------------------------------------------------------ accès et poste

class Walk:
    """Cases où un joueur tient debout, et celles qu'il atteint depuis l'extérieur."""

    def __init__(self, b, size):
        self.b, self.size = b, size
        self.block = {p for p, st in b.items() if not passable(st)}
        self.top = defaultdict(int)
        for (x, y, z) in self.block:
            if y > self.top[(x, z)]:
                self.top[(x, z)] = y

    def free(self, p):
        return p not in self.block

    def stand(self, p):
        x, y, z = p
        if y < 1 or p in self.block or (x, y + 1, z) in self.block:
            return False
        g = (x, y - 1, z)
        if y == 1:
            st = self.b.get(g)
            return st is None or K(st) != 'water'
        return g in self.block and K(self.b[g]) not in ('fence', 'wall', 'water', 'pane', 'lantern', 'chain', 'rod')

    def steps(self, p):
        x, y, z = p
        for dx, _, dz in H4:
            for dy in (0, 1, -1):
                q = (x + dx, y + dy, z + dz)
                if -1 <= q[0] <= self.size[0] and -1 <= q[2] <= self.size[2] and self.stand(q):
                    if dy == 1 and not self.free((x, y + 2, z)):
                        continue
                    yield q

    def reach(self):
        W, _, D = self.size
        seen = set()
        todo = deque()
        for x in range(-1, W + 1):
            for z in (-1, D):
                todo.append((x, 1, z)); seen.add((x, 1, z))
        for z in range(0, D):
            for x in (-1, W):
                todo.append((x, 1, z)); seen.add((x, 1, z))
        while todo:
            p = todo.popleft()
            for q in self.steps(p):
                if q not in seen:
                    seen.add(q); todo.append(q)
        return seen

    def roofed(self, p):
        return self.top.get((p[0], p[2]), 0) > p[1] + 1


def carve(frames, cells):
    for f in frames.values():
        for c in cells:
            st = f.pop(c, None)
            if st is not None:
                q = partner(c, st)
                if q is not None:
                    f.pop(q, None)


def open_rooms(frames, size, hollowed=frozenset(), minimum=16):
    """Ouvre une porte vers la plus grande pièce fermée du rez-de-chaussée."""
    opened = 0
    for L in frames:
        f = frames[L]
        for _ in range(1):
            w = Walk(f, size)
            seen = w.reach()
            rooms, visited = [], set()
            for x in range(size[0]):
                for z in range(size[2]):
                    for y in (1, 2):
                        p = (x, y, z)
                        if p in seen or p in visited or p in hollowed or not w.stand(p) or not w.roofed(p):
                            continue
                        room, todo = {p}, [p]
                        while todo:
                            c = todo.pop()
                            for q in w.steps(c):
                                if q not in room and q not in seen and q not in hollowed:
                                    room.add(q); todo.append(q)
                        visited |= room
                        if len(room) >= minimum:
                            rooms.append(room)
            if not rooms:
                break
            room = max(rooms, key=len)
            path = tunnel(w, room, seen)
            if not path:
                break
            door(frames, f, path)
            opened += 1
    return opened


def door(frames, f, path):
    """Dégage le passage et pose une porte dans le mur traversé."""
    feet = path[::2]
    spot = None
    for i, p in enumerate(feet[1:], 1):
        if opaque(f.get(p)) and opaque(f.get(add(p, UP))) and sturdy(f.get(add(p, (0, 2, 0)))):
            d = (feet[i - 1][0] - p[0], 0, feet[i - 1][2] - p[2])
            facing = next(k for k, v in DIRS.items() if v == d)
            g = f.get(add(p, DOWN))
            if (g is None and p[1] == 1) or sturdy(g):
                spot = (p, facing)
            break
    carve(frames, path)
    if spot:
        p, facing = spot
        later = False
        for fr in frames.values():
            later = later or fr is f
            if later:
                fr[p] = state('spruce_door', facing=facing, half='lower')
                fr[add(p, UP)] = state('spruce_door', facing=facing, half='upper')
        if p[1] == 1:
            for fr in frames.values():
                fr.setdefault(add(p, DOWN), state('cobblestone'))


def tunnel(w, room, seen, limit_=3):
    """Chemin le moins destructeur entre une pièce et l'extérieur."""
    dist, prev, heap = {}, {}, []
    for p in room:
        dist[p] = 0
        heapq.heappush(heap, (0, p))
    W, _, D = w.size
    while heap:
        c, p = heapq.heappop(heap)
        if c > dist.get(p, 1e9):
            continue
        if c > limit_ * 3:
            return None
        if p in seen:
            cells = []
            while p in prev:
                cells += [p, add(p, UP)]
                p = prev[p]
            return cells
        for d in H4:
            q = add(p, d)
            if not (-1 <= q[0] <= W and -1 <= q[2] <= D):
                continue
            cost = 0.2 if d == DIRS['south'] else 0.4
            bad = False
            for cell in (q, add(q, UP)):
                st = w.b.get(cell)
                if cell in w.block:
                    if K(st) in ('water', 'prop') or short(st) in WORKSTATIONS:
                        bad = True
                    cost += 3
            if bad or (q[1] > 1 and add(q, DOWN) not in w.block):
                continue
            if c + cost < dist.get(q, 1e9):
                dist[q] = c + cost
                prev[q] = p
                heapq.heappush(heap, (c + cost, q))
    return None


def touches(seen, p):
    return [add(p, d) for d in H4 if add(p, d) in seen] + [add(add(p, d), DOWN) for d in H4 if add(add(p, d), DOWN) in seen]


def station_state(name):
    n = name.split(':')[1]
    if n in ('furnace', 'blast_furnace', 'smoker', 'stonecutter', 'loom', 'chest', 'lectern', 'carved_pumpkin'):
        return state(name, facing='south')
    if n == 'chiseled_bookshelf':
        return state(name, facing='south')
    if n == 'lantern':
        return state(name, hanging='false')
    if n == 'hay_block':
        return state(name, axis='y')
    if n == 'barrel':
        return state(name, facing='up')
    return state(name)


def spots(frames, size, walks):
    """Emplacements libres à tous les niveaux, accessibles, adossés à un mur et proches de l'entrée."""
    first = frames[min(frames)]
    core = [p for p in first if p[1] >= 1] or list(first)
    cx = sum(p[0] for p in core) / len(core)
    front = max(p[2] for p in core)
    taken = set().union(*frames.values())
    w0, s0 = walks[0]
    out = []
    for p in s0:
        x, y, z = p
        if not (1 <= x < size[0] - 1 and 1 <= z < size[2] - 1) or y > 2:
            continue
        if p in taken or add(p, UP) in taken or add(p, (0, 2, 0)) in taken:
            continue
        walls = [d for d in H4 if sturdy(first.get(add(p, d)))]
        if not walls:
            continue
        if any(first.get(add(p, d)) and K(first[add(p, d)]) in ('door', 'gate', 'stairs') for d in H4):
            continue
        g = first.get(add(p, DOWN))
        if g is not None and not (opaque(g) or K(g) == 'glass'):
            continue
        if any(f.get(add(p, DOWN)) is not None and not sturdy(f[add(p, DOWN)]) for f in frames.values()):
            continue
        access = [add(p, d) for d in H4 if all(add(p, d) in s for _, s in walks) and add(p, d) not in taken]
        if not access:
            continue
        score = abs(x - cx) * 0.6 + abs(front - z) * 0.5 + (0 if w0.roofed(p) else 6) - len(walls) * 1.5
        if len(walls) >= 3:
            score += 4
        out.append((score, p, access))
    out.sort()
    return out


def place_station(frames, size, name, cfg):
    walks = []
    for f in frames.values():
        w = Walk(f, size)
        walks.append((w, w.reach()))
    first = frames[min(frames)]
    if 'poste' in cfg:
        p = tuple(cfg['poste'])
        st = first.get(p) or station_state(name)
        for f in frames.values():
            f[p] = st
        return p, walks
    # Réutilise un bloc identique de la maquette s'il reste en place et accessible partout.
    core = [p for p in first if p[1] >= 1] or list(first)
    cx = sum(p[0] for p in core) / len(core)
    front = max(p[2] for p in core)
    reuse = []
    if short((name, ())) not in ('spruce_planks', 'oak_planks', 'stone_bricks'):
        for p, st in first.items():
            if st[0] == name and 1 <= p[1] <= 2 and all(f.get(p) == st for f in frames.values()) \
                    and all(touches(s, p) for _, s in walks):
                reuse.append((abs(p[0] - cx) * 0.6 + abs(front - p[2]) * 0.5 + (0 if walks[0][0].roofed(p) else 4), p))
    if reuse:
        return min(reuse)[1], walks
    options = spots(frames, size, walks) or loose_spots(frames, size, walks, cx, front)
    if not options:
        raise ValueError('aucun emplacement pour le poste de travail')
    _, p, _ = options[0]
    put_all(frames, p, station_state(name))
    return p, walks


def loose_spots(frames, size, walks, cx, front):
    """Repli quand aucun emplacement idéal n'existe, par exemple sur un ponton."""
    taken = set().union(*frames.values())
    out = []
    for p in walks[0][1]:
        x, y, z = p
        if not (0 <= x < size[0] and 0 <= z < size[2]) or p in taken or add(p, UP) in taken:
            continue
        if any(add(p, DOWN) in f and not solid(f[add(p, DOWN)]) for f in frames.values()):
            continue
        access = [add(p, d) for d in H4 if all(add(p, d) in s for _, s in walks)]
        if len(access) < 2:
            continue
        out.append((abs(x - cx) * 0.6 + abs(front - z) * 0.5 + y, p, access))
    return sorted(out)


def put_all(frames, p, st):
    for f in frames.values():
        f[p] = st
        g = add(p, DOWN)
        if g[1] == 0 and g not in f:
            f[g] = state('cobblestone') if support(st) else f.get(g)
            if f[g] is None:
                del f[g]


def furnish(frames, size, wanted):
    """Ajoute à l'intérieur les établis de l'ancien plan qui manquent à la maquette."""
    if not wanted:
        return []
    walks = []
    for f in frames.values():
        w = Walk(f, size)
        walks.append((w, w.reach()))
    placed, keep = [], set()
    options = [o for o in spots(frames, size, walks) if walks[0][0].roofed(o[1])]
    for name in wanted:
        for _, p, access in options:
            if p in keep or any(abs(p[0] - q[0]) + abs(p[2] - q[2]) < 2 for q in placed):
                continue
            free = [a for a in access if a not in placed]
            if not free:
                continue
            put_all(frames, p, station_state(name))
            placed.append(p)
            keep.add(free[0])
            break
    return placed


# ------------------------------------------------------------------ découpage en niveaux

def components(cells, nb=N26):
    left, out = set(cells), []
    for start in sorted(left):
        if start not in left:
            continue
        left.remove(start)
        comp, todo = [start], [start]
        while todo:
            p = todo.pop()
            for d in nb:
                q = add(p, d)
                if q in left:
                    left.remove(q); comp.append(q); todo.append(q)
        out.append(comp)
    return out


def nearest_map(sources, size):
    """Pour chaque colonne, la colonne source la plus proche."""
    W, _, D = size
    near = {c: c for c in sources}
    todo = deque(sorted(near))
    while todo:
        c = todo.popleft()
        for dx, _, dz in H4:
            q = (c[0] + dx, c[1] + dz)
            if 0 <= q[0] < W and 0 <= q[1] < D and q not in near:
                near[q] = near[c]; todo.append(q)
    return near


def grow(comp, A, anchor):
    """Ordre de construction d'un élément : du bas vers le haut, en partant de ce qui existe."""
    cells = set(comp)
    xs = [p[0] for p in comp]; zs = [p[2] for p in comp]
    wide = max(max(xs) - min(xs), max(zs) - min(zs)) > 14
    seeds = [p for p in comp if p[1] <= 1 or any(add(p, d) in A for d in N6)] or [min(comp, key=lambda p: (p[1], p))]
    start = min(seeds, key=lambda p: (math.dist((p[0], p[2]), anchor) + 2 * p[1], p))
    # Un élément large avance par travées ; un élément étroit monte par assises.
    wx, wy = (1.0, 0.9) if wide else (0.15, 3.0)

    def prio(p):
        return wy * (p[1] - min(start[1], p[1]) if p[1] >= start[1] else 0) + wx * math.dist((p[0], p[2]), (start[0], start[2]))

    heap = [(prio(start), start)]
    for s in seeds:
        if s != start:
            heap.append((prio(s) + 0.5, s))
    heapq.heapify(heap)
    queued = set(seeds)
    order = []
    while len(order) < len(comp):
        if not heap:
            rest = min(cells - queued, key=lambda p: (p[1], p))
            queued.add(rest); heap.append((prio(rest), rest))
        _, p = heapq.heappop(heap)
        order.append(p)
        for d in N26:
            q = add(p, d)
            if q in cells and q not in queued:
                queued.add(q)
                heapq.heappush(heap, (prio(q), q))
    return order


def split(A, B, n, size, stages):
    """Répartit le passage de A à B sur n niveaux. Renvoie {position: indice du niveau}."""
    added = [p for p in B if p not in A]
    changed = [p for p in A if p in B and key(A[p]) != key(B[p])]
    removed = [p for p in A if p not in B]
    core = [p for p in A if p[1] >= 1] or list(A) or [(size[0] // 2, 1, size[2] // 2)]
    anchor = (sum(p[0] for p in core) / len(core), sum(p[2] for p in core) / len(core))

    main = [p for p in added if p[1] >= 1 and not decor(B[p]) and K(B[p]) != 'water']
    if len(main) < n * 3:
        main = [p for p in added if not second_half(B[p])]
    mainset = set(main)
    comps = components(main)
    avg = len(main) / n

    # Les éléments proches du cœur viennent d'abord ; ceux qui demandent un matériau tardif attendent.
    def rank(c):
        d = min(math.dist((p[0], p[2]), anchor) for p in c[::max(1, len(c) // 50)])
        late = max(gate(B[p][0]) for p in c)
        delay = sum(1 for s in stages if s < late)
        return (d + delay * 6 + min(p[1] for p in c) * 0.3, min(c))
    comps.sort(key=rank)
    # Garde un vrai élément pour le dernier niveau.
    if len(comps) > 2 and len(comps[-1]) < avg * 0.5:
        cands = [i for i, c in enumerate(comps) if avg * 0.5 <= len(c) <= avg * 2 and i >= len(comps) // 2]
        if cands:
            comps.append(comps.pop(cands[-1]))

    order = []
    bounds = []
    for c in comps:
        order += grow(c, A, anchor)
        bounds.append(len(order))

    # Parts croissantes, ajustées aux limites des éléments quand c'est proche.
    weights = [1 + 0.5 * i / max(1, n - 1) for i in range(n)]
    total = sum(weights)
    cuts, acc = [], 0
    for i in range(n - 1):
        acc += weights[i]
        target = round(len(order) * acc / total)
        lo = (cuts[-1] if cuts else 0) + max(1, int(avg * 0.45))
        hi = len(order) - (n - 1 - i) * max(1, int(avg * 0.3))
        snap = [b for b in bounds if lo <= b <= hi and abs(b - target) <= avg * 0.35]
        cut = min(snap, key=lambda b: abs(b - target)) if snap else max(lo, min(hi, target))
        cuts.append(cut)
    # Retarde, quand c'est possible, les blocs dont le matériau n'est pas encore disponible.
    for j, p in enumerate(order):
        g = gate(B[p][0])
        if g <= stages[0]:
            continue
        first = next((i for i in range(n) if stages[i] >= g), n - 1)
        if first == 0 or j >= cuts[first - 1]:
            continue
        room = max(3, int(avg * 0.4))
        if j < first * room:
            continue
        for i in range(first):
            cuts[i] = min(cuts[i], j - (first - 1 - i) * room)
        for i in range(1, first):
            cuts[i] = max(cuts[i], cuts[i - 1] + 1)
    own = {}
    i = 0
    for j, p in enumerate(order):
        while i < len(cuts) and j >= cuts[i]:
            i += 1
        own[p] = i

    # Le sol et le décor suivent la structure la plus proche.
    col = {}
    for p in order:
        c = (p[0], p[2])
        if c not in col or p[1] < col[c][1]:
            col[c] = p
    near = nearest_map(col, size)

    def follow(p):
        c = near.get((p[0], p[2]))
        return own[col[c]] if c else n - 1

    for p in added:
        if p in own:
            continue
        d = support(B[p])
        q = add(p, d) if d else None
        if q in own:
            own[p] = own[q]
        else:
            hit = next((own[add(p, e)] for e in N26 if add(p, e) in own and add(p, e) in mainset), None)
            own[p] = hit if hit is not None else follow(p)

    # Un bassin se remplit d'un seul coup.
    for pool in components([p for p in added if K(B[p]) == 'water'], N6):
        t = max(own[p] for p in pool) if len(pool) < 60 else min(own[p] for p in pool)
        for p in pool:
            own[p] = t
            for d in H4 + [DOWN]:
                q = add(p, d)
                if q in own and q not in A and p[1] > 0:
                    own[q] = min(own[q], t)

    # Raccords : chaque groupe part avec la construction qui le remplace.
    lookup = defaultdict(list)
    for p in order[::max(1, len(order) // 1500)]:
        lookup[(p[0] // 4, p[1] // 4, p[2] // 4)].append(p)

    def closest(p):
        for r in range(0, 6):
            c = (p[0] // 4, p[1] // 4, p[2] // 4)
            best = None
            for a in range(-r, r + 1):
                for b in range(-r, r + 1):
                    for e in range(-r, r + 1):
                        for q in lookup.get((c[0] + a, c[1] + b, c[2] + e), ()):
                            dd = (math.dist(p, q), q)
                            if best is None or dd < best:
                                best = dd
            if best:
                return own[best[1]]
        return follow(p)

    for group in components(changed + removed):
        sample = group[::max(1, len(group) // 12)]
        t = min(closest(p) for p in sample)
        for p in group:
            own[p] = t
    soften_early(A, B, own, stages)
    settle(A, B, own, n, stages)
    balance(A, B, own, n, order)
    settle(A, B, own, n, stages)
    return own


def settle(A, B, own, n, stages):
    """Un bloc n'arrive jamais avant son appui ni avant que son matériau soit disponible."""
    for p in own:
        if p in B:
            g = gate(B[p][0])
            while own[p] < n - 1 and stages[own[p]] < g:
                own[p] += 1
    deps = []
    for p, st in B.items():
        if p not in own:
            continue
        q = partner(p, st)
        if q is not None and q in own and q in B:
            deps.append((q, p, 'same'))
        d = support(st)
        if d is not None:
            s = add(p, d)
            if s in own and s in B:
                deps.append((s, p, 'after'))
        elif K(st) == 'water' and p[1] > 0:
            for e in H4 + [DOWN]:
                s = add(p, e)
                if s in own and s in B:
                    deps.append((s, p, 'after'))
        elif K(st) in ('stairs', 'slab', 'cube', 'glass', 'fence', 'wall', 'pane', 'leaves', 'trapdoor', 'chain', 'rod', 'prop', 'gate'):
            # Évite qu'un bloc flotte seul en attendant ses voisins.
            if p not in A and p[1] > 1 and not any(add(p, e) in A for e in N6):
                nb = [add(p, e) for e in N26 if add(p, e) in own and add(p, e) in B and not decor(B[add(p, e)])]
                if nb:
                    deps.append((min(nb, key=lambda q: (own[q], q)), p, 'after'))
    # Ce qui reposait sur un bloc retiré part au plus tard avec lui.
    gone = []
    for p, st in A.items():
        if p not in own:
            continue
        d = support(st)
        q = partner(p, st)
        if q is not None and q in own and q in A:
            gone.append((q, p))
        if d is not None:
            s = add(p, d)
            if s in own and s in A:
                gone.append((s, p))
        if K(st) == 'water' and p[1] > 0:
            for e in H4 + [DOWN]:
                s = add(p, e)
                if s in own and s in A:
                    gone.append((s, p))
    for _ in range(40):
        moved = False
        for s, p in gone:
            if own[p] > own[s]:
                if p in B and gate(B[p][0]) > stages[own[s]]:
                    own[s] = own[p]
                else:
                    own[p] = own[s]
                moved = True
        for s, p, how in deps:
            if how == 'same' and own[p] != own[s]:
                own[p] = own[s] = max(own[p], own[s]); moved = True
            elif own[p] < own[s]:
                own[p] = own[s]; moved = True
        if not moved:
            break


def balance(A, B, own, n, order):
    """Garantit que chaque niveau agrandit le bâtiment."""
    for _ in range(n * 2):
        net = Counter()
        for p, i in own.items():
            net[i] += (p in B) - (p in A)
        need = max(3, len(order) // (n * 4))
        weak = [i for i in range(n) if net[i] < need]
        if not weak:
            return
        i = weak[0]
        missing = need - net[i] + 2
        # Avance des ajouts du niveau suivant, sinon retarde des retraits.
        donors = [p for p in order if own[p] > i and own[p] == min((j for j in range(i + 1, n) if net[j] > need * 2), default=-1)]
        if donors:
            for p in donors[:missing]:
                own[p] = i
            continue
        donors = [p for p in reversed(order) if own[p] < i and net[own[p]] > need * 2]
        if donors:
            src = own[donors[0]]
            for p in [p for p in donors if own[p] == src][:missing]:
                own[p] = i
            continue
        return


# ------------------------------------------------------------------ assemblage

def build(building):
    catalog = buildings()
    data = catalog[building]
    raw, cfg = load_source(SRC / building)
    levels = all_levels(data)
    keys = list(raw)
    if keys[0] != levels[0] or keys[-1] != levels[-1] or any(k not in levels for k in keys):
        raise ValueError(f'{building} : les maquettes doivent couvrir les niveaux {levels[0]} à {levels[-1]}')
    memo, stage, top = {}, {}, 0
    for L in levels:
        top = max(top, effective_stage(building, L, catalog, memo))
        stage[L] = top

    frames = {L: clean(raw[L], cfg) for L in keys}
    allp = [p for f in frames.values() for p in f]
    size = tuple(max(p[i] for p in allp) + 1 for i in range(3))
    dropped = Counter()

    prev = {}
    for L in keys:
        gate_frame(frames[L], prev, stage[L])
        fix_support(frames[L], log=dropped)
        prev = frames[L]
    reconcile(frames, stage, cfg)
    hollowed = hollow(frames)
    limit(frames, cfg)
    opened = open_rooms(frames, size, hollowed)

    old_first, old_last = legacy(building, data, levels[0]), legacy(building, data, levels[-1])
    station = None
    old_station = legacy_station(building)
    if old_station is not None:
        st = old_first.get(old_station) or old_last.get(old_station)
        name = cfg.get('bloc_poste') or (st[0] if st else 'minecraft:crafting_table')
        station, _ = place_station(frames, size, name, cfg)
    have = {short(s) for s in frames[keys[0]].values()} | {short(s) for s in frames[keys[-1]].values()}
    have = {'cauldron' if h.endswith('cauldron') else h for h in have}
    wanted = sorted({short(s) for s in old_last.values()} & set(WORKSTATIONS) - have)
    furnished = furnish(frames, size, ['minecraft:' + w for w in wanted])

    prev = {}
    for L in keys:
        frozen = frozenset(p for p, s in frames[L].items() if prev.get(p) == s) | ({station} if station else set())
        fix_support(frames[L], frozen, dropped)
        prev = frames[L]
    reconcile(frames, stage, cfg)
    prev = {}
    for L in keys:
        frozen = frozenset(p for p, s in frames[L].items() if prev.get(p) == s) | ({station} if station else set())
        fix_support(frames[L], frozen, dropped)
        prev = frames[L]

    out = {keys[0]: frames[keys[0]]}
    for a, b in zip(keys, keys[1:]):
        span = [L for L in levels if a < L <= b]
        A, B = out[a], dict(frames[b])
        st = [stage[L] for L in span]
        own = split(A, B, len(span), size, st)
        cur = dict(A)
        for i, L in enumerate(span):
            for p, j in own.items():
                if j == i:
                    if p in B:
                        cur[p] = B[p]
                    else:
                        cur.pop(p, None)
            out[L] = dict(cur)
        # Les substitutions faites ici valent pour la suite.
        for later in keys:
            if later > b:
                for p, s in B.items():
                    if frames[b].get(p) != s and frames[later].get(p) == frames[b].get(p):
                        frames[later][p] = s
                for p in frames[b]:
                    if p not in B and frames[later].get(p) == frames[b][p]:
                        del frames[later][p]
    return out, size, station, cfg, dict(hollowed=len(hollowed), opened=opened, furnished=len(furnished), dropped=dropped)


def soften_early(A, B, own, stages):
    """Un matériau encore indisponible au milieu d'un élément prend l'aspect d'un bloc voisin."""
    n = len(stages)
    swapped = False
    # Un décor ou un petit groupe isolé attend simplement son niveau.
    early = [p for p, i in own.items() if p in B and gate(B[p][0]) > stages[i]]
    for group in components(early):
        if len(group) <= 12 and all(decor(B[p]) or K(B[p]) in ('rod', 'prop') for p in group):
            continue
        for p in group:
            i = own[p]
            new = available(B[p], stages[i])
            if p in A or new is None:
                own[p] = n - 1
            else:
                B[p] = new
                swapped = True
    if swapped:
        frozen = frozenset(p for p in B if p in A or own.get(p) is None)
        before = set(B)
        fix_support(B, frozen)
        for p in before - set(B):
            own.pop(p, None)
        for p in set(B) - before:
            own[p] = own.get(add(p, UP), n - 1)


def write(building):
    import monuments
    if monuments.is_monument(building):
        return monuments.write(building)
    out, size, station, cfg, info = build(building)
    folder = schematic_io.D / 'structure' / 'design' / building
    if folder.exists():
        for f in folder.glob('*.nbt'):
            f.unlink()
    entries, prev = [], {}
    for L in sorted(out):
        cur = out[L]
        delta = {p: s for p, s in cur.items() if prev.get(p) != s}
        delta.update({p: AIR for p in prev if p not in cur})
        rel = f'design/{building}/niveau_{L}'
        schematic_io.write_nbt(rel, delta, size)
        entries.append({'level': L, 'schematic': schematic_io.tb(rel)})
        prev = cur
    doc = {'footprint': list(size), 'sink': 1}
    if station:
        doc['station'] = list(station)
    if cfg.get('raccords'):
        doc['joints'] = {k: v for k, v in cfg['raccords'].items()}
    doc['levels'] = entries
    schematic_io.wr(f'design/{building}', doc)
    return f"{building}: {len(out[min(out)])} -> {len(out[max(out)])} blocs, poste {station}, {info['opened']} passage(s), " \
           f"{info['furnished']} établi(s), retraits {dict(info['dropped'].most_common(4))}"


def main():
    names = sys.argv[1:] or sorted(d.name for d in SRC.iterdir() if d.is_dir())
    with Pool(min(4, len(names))) as pool:
        for line in pool.imap(write, names):
            print(line, flush=True)


if __name__ == '__main__':
    main()
