#!/usr/bin/env python3
"""Produit les niveaux 11 à 100 de la mairie et du Cœur du monde : generate_levels.py <dernier niveau>."""
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from schematic_io import Build, mc, rd, read_nbt, regions, tb, wr, write_nbt, lang  # noqa: E402
import level_quests  # noqa: E402

MAIRIE = (41, 48, 37)
MAIRIE_OFF = (10, 0, 10)
COEUR = (33, 64, 33)
COEUR_OFF = (8, 0, 8)
K = tb('cristal_du_coeur')


def crystals_at(level):
    """Cristaux du Cœur posés à ce palier : de 10 au palier 11 à 19 au palier 100."""
    return 10 + (level - 10) // 10


def lantern(b, x, y, z):
    b.put(x, y, z, 'lantern', hanging='false', waterlogged='false')


def slab(b, x, y, z, name):
    b.put(x, y, z, name, type='bottom', waterlogged='false')


def stairs(b, x, y, z, name, facing):
    b.put(x, y, z, name, facing=facing, half='bottom', shape='straight', waterlogged='false')


def pillar(b, x, z, y0, y1, name):
    props = {'axis': 'y'} if name.endswith(('_log', '_pillar', 'pillar')) or name in ('quartz_pillar', 'purpur_pillar') else {}
    b.box(x, y0, z, x, y1, z, name, **props)


def roof(b, x0, z0, x1, z1, y, stair, full, cap):
    """Toit en pyramide posé sur un rectangle."""
    k = 0
    while x0 + k <= x1 - k and z0 + k <= z1 - k:
        a, c, e, f = x0 + k, z0 + k, x1 - k, z1 - k
        yy = y + k
        if e - a < 2 or f - c < 2:
            b.box(a, yy, c, e, yy, f, full)
            break
        for x in range(a, e + 1):
            stairs(b, x, yy, c, stair, 'south')
            stairs(b, x, yy, f, stair, 'north')
        for z in range(c + 1, f):
            stairs(b, a, yy, z, stair, 'east')
            stairs(b, e, yy, z, stair, 'west')
        k += 1
    cx, cz = (x0 + x1) // 2, (z0 + z1) // 2
    b.put(cx, b.top(cx, cz) + 1, cz, cap)


def hall(b, x0, z0, x1, z1, h, P, door='south'):
    """Une salle fermée avec fenêtres, porte et toit."""
    b.box(x0, 0, z0, x1, 0, z1, P['floor'])
    mx, mz = (x0 + x1) // 2, (z0 + z1) // 2
    for y in range(1, h + 1):
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                if not (x in (x0, x1) or z in (z0, z1)):
                    continue
                if x in (x0, x1) and z in (z0, z1):
                    pillar(b, x, z, y, y, P['post'])
                    continue
                opening = {'south': (mx, z1), 'north': (mx, z0), 'east': (x1, mz), 'west': (x0, mz)}[door]
                if (x, z) == opening and y <= 2:
                    continue
                win = y in (2, 3) and y < h and ((x in (x0, x1) and (z - z0) % 3 == 2) or (z in (z0, z1) and (x - x0) % 3 == 2))
                b.put(x, y, z, P['glass'] if win else P['wall'])
    b.box(x0, h + 1, z0, x1, h + 1, z1, P['trim'])
    roof(b, x0, z0, x1, z1, h + 2, P['stair'], P['roof'], P['cap'])
    lantern(b, mx, 1, mz)


def tower(b, cx, cz, r, y0, y1, P, open_=False):
    x0, x1, z0, z1 = cx - r, cx + r, cz - r, cz + r
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                if not (x in (x0, x1) or z in (z0, z1)):
                    continue
                if x in (x0, x1) and z in (z0, z1):
                    pillar(b, x, z, y, y, P['post'])
                elif open_:
                    continue
                elif (x == cx or z == cz) and (y - y0) % 4 in (1, 2):
                    b.put(x, y, z, P['glass'])
                else:
                    b.put(x, y, z, P['wall'])
    b.box(x0, y1 + 1, z0, x1, y1 + 1, z1, P['trim'])


def spire(b, cx, cz, r, y, P):
    roof(b, cx - r, cz - r, cx + r, cz + r, y, P['stair'], P['roof'], P['cap'])


def lamp(b, x, z, P, y=0):
    b.box(x, y, z, x, y + 2, z, P['post'])
    lantern(b, x, y + 3, z)


def pal(wall, post, trim, floor, roof_, stair, cap, glass='glass'):
    return dict(wall=wall, post=post, trim=trim, floor=floor, roof=roof_, stair=stair, cap=cap, glass=glass)


MP = {
    2: pal('stone_bricks', 'spruce_log', 'polished_andesite', 'stone_bricks', 'spruce_planks', 'spruce_stairs', 'chiseled_stone_bricks'),
    3: pal('bricks', 'dark_oak_log', 'stone_bricks', 'polished_andesite', 'dark_oak_planks', 'dark_oak_stairs', 'bricks'),
    4: pal('polished_andesite', 'stone_bricks', 'chiseled_stone_bricks', 'stone_bricks', 'bricks', 'brick_stairs', 'glowstone'),
    5: pal('smooth_sandstone', 'cut_sandstone', 'chiseled_sandstone', 'sandstone', 'red_sandstone', 'red_sandstone_stairs', 'gold_block'),
    6: pal('deepslate_bricks', 'polished_deepslate', 'deepslate_tiles', 'cobbled_deepslate', 'deepslate_tiles', 'deepslate_tile_stairs', 'sea_lantern'),
    7: pal('calcite', 'stripped_birch_log', 'polished_diorite', 'smooth_stone', 'waxed_cut_copper', 'waxed_cut_copper_stairs', 'waxed_copper_block'),
    8: pal('quartz_bricks', 'quartz_pillar', 'smooth_quartz', 'quartz_block', 'smooth_quartz', 'smooth_quartz_stairs', 'gold_block'),
    9: pal('polished_blackstone_bricks', 'polished_blackstone', 'chiseled_polished_blackstone', 'blackstone', 'nether_bricks', 'nether_brick_stairs', 'shroomlight'),
    10: pal('end_stone_bricks', 'purpur_pillar', 'purpur_block', 'end_stone_bricks', 'purpur_block', 'purpur_stairs', 'sea_lantern', 'purple_stained_glass'),
}

MNAMES = {2: 'Hôtel de ville', 3: 'Grand conseil', 4: "Tour de l'horloge", 5: 'Palais du soleil', 6: 'Enceinte fortifiée',
          7: 'Galeries de cuivre', 8: 'Palais de quartz', 9: 'Citadelle noire', 10: 'Capitale des Terres brisées'}


def mairie_stage(b, s):
    P = MP[s]
    # The original house occupies x 11..29, z 10..26, its belfry centred on (20, 18).
    if s == 2:
        hall(b, 2, 12, 9, 22, 4, P, 'south')
        hall(b, 31, 12, 38, 22, 4, P, 'south')
        b.box(10, 0, 15, 10, 0, 19, P['floor'])
        b.box(30, 0, 15, 30, 0, 19, P['floor'])
        b.box(14, 0, 27, 26, 0, 30, P['floor'])
    elif s == 3:
        hall(b, 12, 1, 28, 8, 5, P, 'south')
        b.box(19, 0, 9, 21, 0, 9, P['floor'])
        for x in (13, 27):
            lamp(b, x, 30, P)
    elif s == 4:
        # Clock tower rising from the belfry.
        b.box(18, 14, 16, 22, 14, 20, P['trim'])
        tower(b, 20, 18, 2, 15, 22, P)
        b.box(20, 19, 21, 20, 21, 21, 'glowstone')
        b.put(19, 20, 21, 'glowstone'); b.put(21, 20, 21, 'glowstone')
        spire(b, 20, 18, 2, 24, P)
        for x in (16, 24):
            pillar(b, x, 31, 0, 5, P['post'])
            b.put(x, 6, 31, P['cap'])
        b.box(17, 5, 31, 23, 5, 31, P['trim'])
        b.box(10, 0, 31, 30, 0, 33, P['floor'])
        for x in (10, 30):
            tower(b, x, 27, 1, 0, 6, P)
            spire(b, x, 27, 1, 8, P)
    elif s == 5:
        for cx in (5, 35):
            tower(b, cx, 5, 2, 0, 9, P)
            spire(b, cx, 5, 2, 11, P)
        for cx in (5, 35):
            tower(b, cx, 30, 2, 0, 7, P)
            spire(b, cx, 30, 2, 9, P)
    elif s == 6:
        for x in range(0, 41):
            for z in (0, 36):
                if z == 36 and 17 <= x <= 23:
                    continue
                b.box(x, 0, z, x, 2, z, P['wall'])
                if x % 2 == 0:
                    b.put(x, 3, z, P['trim'])
        for z in range(1, 36):
            for x in (0, 40):
                b.box(x, 0, z, x, 2, z, P['wall'])
                if z % 2 == 0:
                    b.put(x, 3, z, P['trim'])
        for x in (16, 24):
            b.box(x, 0, 36, x, 6, 36, P['post'])
            b.put(x, 7, 36, P['cap'])
        b.box(17, 6, 36, 23, 6, 36, P['trim'])
        b.box(19, 0, 31, 21, 0, 36, P['floor'])
    elif s == 7:
        for cx in (5, 35):
            y = b.top(cx, 17) + 1
            b.box(cx - 1, y, 16, cx + 1, y, 18, P['trim'])
            tower(b, cx, 17, 1, y + 1, y + 3, P, open_=True)
            spire(b, cx, 17, 1, y + 5, P)
        for x in range(10, 31, 2):
            if 17 <= x <= 23:
                continue
            pillar(b, x, 34, 0, 3, P['post'])
        b.box(10, 4, 34, 16, 4, 34, P['trim'])
        b.box(24, 4, 34, 30, 4, 34, P['trim'])
        for x in range(11, 30, 4):
            if not 17 <= x <= 23:
                lantern(b, x, 5, 34)
        for x in (1, 39):
            b.box(x, 0, 10, x, 0, 26, P['floor'])
        # Copper galleries along the side walls.
        for x in (1, 39):
            for z in range(10, 27, 4):
                pillar(b, x, z, 1, 4, P['post'])
            b.box(x, 5, 10, x, 5, 26, P['roof'])
        for x0 in (9, 29):
            hall(b, x0, 1, x0 + 2, 8, 3, P, 'south')
    elif s == 8:
        for cx in (5, 35):
            y = b.top(cx, 5) + 1
            b.box(cx - 1, y, 4, cx + 1, y, 6, P['trim'])
            tower(b, cx, 5, 1, y + 1, y + 6, P)
            spire(b, cx, 5, 1, y + 8, P)
        y = b.top(20, 4) + 1
        b.box(18, y, 3, 22, y, 5, P['trim'])
        for x in (18, 22):
            pillar(b, x, 4, y + 1, y + 3, P['post'])
        b.box(18, y + 4, 3, 22, y + 4, 5, P['roof'])
        b.put(20, y + 5, 4, P['cap'])
        for x in (12, 28):
            b.box(x, 1, 28, x, 4, 28, P['wall'])
            b.put(x, 5, 28, P['cap'])
        for x0 in (2, 31):
            b.box(x0, 0, 24, x0 + 7, 0, 26, P['floor'])
            for x in (x0, x0 + 7):
                pillar(b, x, 25, 1, 5, P['post'])
            b.box(x0, 6, 25, x0 + 7, 6, 25, P['trim'])
        for x in range(12, 29, 2):
            pillar(b, x, 9, 0, 3, P['post'])
        b.box(12, 4, 9, 28, 4, 9, P['roof'])
    elif s == 9:
        for x, z in ((0, 0), (40, 0), (0, 36), (40, 36)):
            x0, z0 = (0 if x == 0 else 38), (0 if z == 0 else 34)
            tower(b, x0 + 1, z0 + 1, 1, 0, 8, P)
            spire(b, x0 + 1, z0 + 1, 1, 10, P)
        for cx in (5, 35):
            y = b.top(cx, 30) + 1
            b.box(cx - 1, y, 29, cx + 1, y, 31, P['trim'])
            tower(b, cx, 30, 1, y + 1, y + 4, P)
            spire(b, cx, 30, 1, y + 6, P)
        for x in range(4, 38, 4):
            b.put(x, 4, 0, P['cap'])
    elif s == 10:
        # Crown the enclosure with a raised parapet.
        for x in range(3, 38):
            if not 15 <= x <= 25:
                b.put(x, 3, 36, P['wall'])
            b.put(x, 3, 0, P['wall'])
        for z in range(3, 34):
            b.put(0, 3, z, P['wall']); b.put(40, 3, z, P['wall'])
        y = b.top(20, 18) + 1
        b.box(19, y, 17, 21, y, 19, P['trim'])
        tower(b, 20, 18, 1, y + 1, y + 6, P)
        spire(b, 20, 18, 1, y + 8, P)
        t = b.top(20, 18)
        b.box(20, t + 1, 18, 20, t + 3, 18, 'end_rod', facing='up')
        for cx in (5, 35):
            t = b.top(cx, 5) + 1
            b.box(cx, t, 5, cx, t + 3, 5, P['trim'])
            b.put(cx, t + 4, 5, P['cap'])
        for x in range(2, 39, 3):
            if not 15 <= x <= 25:
                b.put(x, b.top(x, 36) + 1, 36, P['cap'])
        for x in (14, 26):
            b.box(x, 0, 32, x, 5, 32, P['wall'])
            b.put(x, 6, 32, 'gold_block')
            lantern(b, x, 7, 32)
        for cx in (5, 35):
            t = b.top(cx, 17) + 1
            b.box(cx - 1, t, 16, cx + 1, t, 18, P['trim'])
            tower(b, cx, 17, 1, t + 1, t + 3, P)
            spire(b, cx, 17, 1, t + 5, P)


CP = {
    2: ('stone_bricks', 'polished_andesite', 'waxed_cut_copper', 'glowstone'),
    3: ('deepslate_bricks', 'polished_deepslate', 'amethyst_block', 'sea_lantern'),
    4: ('smooth_sandstone', 'cut_sandstone', 'yellow_terracotta', 'ochre_froglight'),
    5: ('prismarine_bricks', 'dark_prismarine', 'prismarine', 'sea_lantern'),
    6: ('quartz_bricks', 'smooth_quartz', 'blue_terracotta', 'sea_lantern'),
    7: ('polished_blackstone_bricks', 'polished_blackstone', 'red_nether_bricks', 'shroomlight'),
    8: ('end_stone_bricks', 'purpur_block', 'obsidian', 'pearlescent_froglight'),
    9: ('calcite', 'smooth_quartz', 'lime_terracotta', 'verdant_froglight'),
    10: ('smooth_quartz', 'quartz_bricks', 'gold_block', 'sea_lantern'),
}
CNAMES = {2: 'Sanctuaire', 3: 'Autel des profondeurs', 4: 'Cadran solaire', 5: 'Fontaine des marées', 6: 'Observatoire',
          7: 'Forge des braises', 8: 'Portail du vide', 9: 'Jardin éternel', 10: 'Réveil du Cœur'}


def coeur_stage(b, s):
    wall, trim, accent, light = CP[s]
    C = 16

    def p(dx, y, dz, n):
        b.put(C + dx, y, C + dz, n)

    def ring(r, y, n, every=1):
        i = 0
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1):
                if abs(dx) == r or abs(dz) == r:
                    if i % every == 0:
                        p(dx, y, dz, n)
                    i += 1

    def circle(r, y, n, step=1):
        seen = set()
        for k in range(0, 360, step):
            a = math.radians(k)
            q = (round(r * math.cos(a)), round(r * math.sin(a)))
            if q not in seen:
                seen.add(q)
                p(q[0], y, q[1], n)

    base = 11 + (s - 2) * 5
    # Each stage raises the central spire by five blocks.
    for dx in range(-1, 2):
        for dz in range(-1, 2):
            p(dx, base, dz, trim)
    for y in range(base + 1, base + 4):
        p(0, y, 0, accent)
        for dx, dz in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
            p(dx, y, dz, wall)
    for dx in range(-1, 2):
        for dz in range(-1, 2):
            p(dx, base + 4, dz, trim)

    # A raised terrace around the spire, growing with each stage.
    r = 2 + (s % 3)
    for dx in range(-r, r + 1):
        for dz in range(-r, r + 1):
            if max(abs(dx), abs(dz)) >= 2:
                p(dx, base, dz, wall if (dx + dz) % 2 else trim)

    if s == 2:
        ring(7, 0, wall); ring(8, 0, trim); ring(9, 0, wall)
        ring(7, 1, trim, 2)
        for dx in (-7, 7):
            for dz in (-7, 7):
                for y in range(1, 7):
                    p(dx, y, dz, wall)
                p(dx, 7, dz, light)
        ring(7, 7, trim)
    elif s == 3:
        ring(10, 0, wall); ring(11, 0, trim)
        ring(10, 1, wall, 3)
        for dx, dz in ((0, 10), (0, -10), (10, 0), (-10, 0)):
            for y in range(1, 9):
                p(dx, y, dz, wall if y % 3 else accent)
            p(dx, 9, dz, light)
        ring(3, base, trim)
        for dx, dz in ((3, 0), (-3, 0), (0, 3), (0, -3)):
            p(dx, base + 1, dz, light)
    elif s == 4:
        circle(13, 0, wall); circle(12, 0, trim); circle(14, 0, wall)
        circle(13, 6, trim, 3)
        for k in range(8):
            a = math.radians(k * 45 + 22.5)
            dx, dz = round(13 * math.cos(a)), round(13 * math.sin(a))
            p(dx, 0, dz, wall)
            for y in range(1, 7):
                p(dx, y, dz, trim)
            p(dx, 7, dz, light)
        circle(4, base + 2, accent)
        for d in (2, 3):
            for sx, sz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                p(sx * d, base + 2, sz * d, trim)
    elif s == 5:
        circle(15, 0, wall); circle(16, 0, trim)
        circle(15, 1, trim, 6)
        for dx, dz in ((10, 10), (-10, 10), (10, -10), (-10, -10)):
            p(dx, 0, dz, wall)
            for y in range(1, 11):
                p(dx, y, dz, wall if y % 4 else accent)
            p(dx, 11, dz, light)
        for k in range(4):
            ring(2 + k, base + k, trim if k % 2 else wall, 1 if k < 2 else 2)
    elif s == 6:
        for dx in (-5, 5):
            for dz in (-5, 5):
                for y in range(8, base + 1):
                    p(dx, y, dz, wall)
                p(dx, base + 1, dz, light)
        for dx in (-5, 5):
            for dz in (-5, 5):
                p(dx, 7, dz, trim)
                p(dx + (1 if dx > 0 else -1), 7, dz, trim)
                p(dx + (2 if dx > 0 else -2), 7, dz, trim)
        ring(5, base, trim); ring(5, base + 1, wall, 2); ring(6, base, wall)
        for dx, dz in ((10, 10), (-10, 10), (10, -10), (-10, -10)):
            t = b.top(C + dx, C + dz)
            for y in range(t + 1, t + 6):
                p(dx, y, dz, wall)
            p(dx, t + 6, dz, light)
        for d in (2, 3, 4):
            for sx, sz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                p(sx * d, base, sz * d, accent)
    elif s == 7:
        circle(12, 1, wall)
        circle(12, 2, accent, 4)
        circle(7, base + 1, trim)
        for k in range(16):
            a = math.radians(k * 22.5)
            dx, dz = round(12 * math.cos(a)), round(12 * math.sin(a))
            p(dx, 0, dz, wall)
            h = 4 + (k % 2) * 3
            for y in range(1, h):
                p(dx, y, dz, accent if y == h - 1 else wall)
            p(dx, h, dz, light)
        for d in range(2, 7):
            for sx, sz in ((1, 1), (-1, 1), (1, -1), (-1, -1)):
                p(sx * d, base + 1 + (d - 2) // 2, sz * d, trim)
        for sx, sz in ((1, 1), (-1, 1), (1, -1), (-1, -1)):
            p(sx * 6, base + 4, sz * 6, light)
    elif s == 8:
        circle(11, 1, wall); circle(11, 2, trim, 2)
        for r, y in ((6, base), (5, base + 2), (4, base + 4)):
            circle(r, y, accent if r == 5 else trim)
            for d in range(2, r):
                for sx, sz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    p(sx * d, y, sz * d, wall)
        for dx, dz in ((0, 10), (0, -10), (10, 0), (-10, 0)):
            t = b.top(C + dx, C + dz)
            for y in range(t + 1, t + 8):
                p(dx, y, dz, wall)
            p(dx, t + 8, dz, light)
    elif s == 9:
        for dx in range(-15, 16):
            for dz in range(-15, 16):
                d = math.hypot(dx, dz)
                if 13.5 < d < 14.5 and (dx + dz) % 2 == 0:
                    p(dx, 0, dz, 'moss_block')
                    if (dx * 3 + dz) % 5 == 0:
                        b.put(C + dx, 1, C + dz, 'flowering_azalea_leaves', distance='1', persistent='true', waterlogged='false')
        for k in range(12):
            a = math.radians(k * 30)
            dx, dz = round(8 * math.cos(a)), round(8 * math.sin(a))
            for y in range(base - 2, base + 3):
                p(dx, y, dz, trim if y != base else accent)
        circle(8, base, wall); circle(9, base, trim); circle(8, base + 3, accent, 2)
        for d in range(2, 8):
            for sx, sz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                p(sx * d, base, sz * d, wall)
    elif s == 10:
        for k in range(16):
            a = math.radians(k * 22.5)
            dx, dz = round(5 * math.cos(a)), round(5 * math.sin(a))
            for y in range(base, base + 6):
                p(dx, y, dz, wall)
            p(dx, base + 6, dz, light)
        circle(5, base, trim); circle(6, base, wall); circle(5, base + 5, trim)
        circle(16, 1, wall); circle(16, 2, trim, 3)
        for d in range(2, 5):
            for sx, sz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                p(sx * d, base, sz * d, trim)
        for y in range(base + 5, base + 10):
            p(0, y, 0, accent)
        for d in (1, 2):
            for sx, sz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                p(sx * d, base + 7, sz * d, trim)
        p(0, base + 10, 0, 'diamond_block')
        p(0, base + 11, 0, light)


def order(points):
    """Construction order: from the ground up, sweeping around the building."""
    return sorted(points, key=lambda q: (q[1] // 2, q[0] // 6, q[2] // 6, q[1], q[0], q[2]))


def split(points, n=10):
    pts = order(points)
    return [pts[len(pts) * i // n: len(pts) * (i + 1) // n] for i in range(n)]


def build(name, size, off, stage_fn, last, names):
    _, base = read_nbt(f'{name}/etape_1')
    b = Build(size, base, off)
    d = rd(f'building/{name}')
    d['footprint'] = list(size)
    first = d['stages'][0]
    first['offset'] = list(off)
    stages = [first]
    report = []
    for s in range(2, last // 10 + 1):
        stage_fn(b, s)
        added = b.take()
        parts = split(added)
        if name == 'coeur':
            for i, part in enumerate(parts):
                lvl = (s - 1) * 10 + i + 1
                n = crystals_at(lvl)
                assert len(part) >= n + 4, (lvl, len(part))
                # Spread the crystals through the level's blocks.
                for j in range(n):
                    q = part[(j * len(part)) // n]
                    b.b[q] = (K, ())
        write_nbt(f'{name}/etape_{s}', b.b, size)
        stages.append({'name': f'stage.terres_brisees.{name}.{s}', 'from': (s - 1) * 10 + 1, 'to': s * 10,
                       'schematic': tb(f'{name}/etape_{s}'), 'slices': [regions(p) for p in parts]})
        report.append((s, len(added), len(b.b)))
    if last < 100:
        s = last // 10 + 1
        stages.append({'name': f'stage.terres_brisees.{name}.{s}', 'from': last + 1, 'to': last + 10})
    d['stages'] = stages
    lang({f'stage.terres_brisees.{name}.{k}': v for k, v in names.items() if k <= last // 10 + 1})
    print(name, report)
    return d


def seg(item, a, z, base, per, mx, growth=1.0):
    return {'item': mc(item), 'from': a, 'to': z, 'base': base, 'per_level': per, 'growth': growth, 'max': mx}


def costs():
    wr('recipe/cristal_du_coeur_raffine', {'type': 'minecraft:crafting_shaped', 'category': 'building',
        'key': {'E': '#terres_brisees:eclats', 'A': mc('amethyst_block'), 'G': mc('gold_ingot')},
        'pattern': ['AGA', 'GEG', 'AGA'], 'result': {'id': K, 'count': 24}})
    adv = rd('advancement/recipes/cristal_du_coeur')
    adv['criteria']['has_the_recipe']['conditions']['recipe'] = tb('cristal_du_coeur_raffine')
    adv['rewards']['recipes'] = [tb('cristal_du_coeur_raffine')]
    wr('advancement/recipes/cristal_du_coeur_raffine', adv)
    wr('cost_curve/mairie', {'segments': [
        seg('iron_ingot', 1, 10, 4, 1.5, 256, 1.02), seg('gold_ingot', 6, 10, 2, 1, 128, 1.02),
        seg('iron_ingot', 11, 100, 24, 0.6, 80), seg('gold_ingot', 11, 100, 8, 0.3, 36),
        seg('redstone', 21, 100, 8, 0.3, 32), seg('diamond', 31, 100, 1, 0.06, 6),
        seg('quartz', 51, 100, 8, 0.4, 32), seg('ender_pearl', 71, 100, 1, 0.1, 4),
        seg('netherite_scrap', 91, 100, 1, 0.1, 2)]})
    wr('cost_curve/coeur', {'segments': [
        seg('copper_ingot', 1, 10, 6, 2, 256, 1.02), seg('amethyst_shard', 4, 10, 4, 1.5, 192, 1.02),
        seg('copper_ingot', 11, 100, 32, 0.6, 96), seg('amethyst_shard', 11, 100, 16, 0.4, 56),
        seg('lapis_lazuli', 21, 100, 8, 0.3, 32), seg('emerald', 41, 100, 2, 0.1, 8),
        seg('glowstone_dust', 51, 100, 8, 0.3, 24), seg('blaze_rod', 61, 100, 1, 0.1, 5),
        seg('chorus_fruit', 81, 100, 8, 0.4, 16)]})


def req(building, a, z, start, every=1, step=0, mx=None):
    r = {'building': tb(building), 'from': a, 'to': z, 'start': start, 'every': every, 'step': step}
    if mx is not None:
        r['max'] = mx
    return r


# Secondary building levels asked by the town hall, as (from level, required level).
GATES = {
    'forge': [(3, 1), (7, 2), (21, 3), (51, 4), (81, 5)],
    'cartographe': [(5, 1), (9, 2), (31, 3), (61, 4), (91, 5)],
    'salle_des_coffres': [(12, 2), (41, 3), (71, 4), (96, 5)],
    'ferme': [(15, 1), (25, 2), (45, 3), (65, 4), (85, 5)],
    'tour_alchimie': [(20, 1), (35, 2), (55, 3), (75, 4), (95, 5)],
    'musee': [(30, 1), (50, 2), (70, 3), (90, 4), (100, 5)],
}


def gates(last):
    out = [req('coeur', 2, 100, 1, 1, 1)]
    for bld, steps in GATES.items():
        for i, (a, lv) in enumerate(steps):
            if a > last:
                break
            z = steps[i + 1][0] - 1 if i + 1 < len(steps) else 100
            out.append(req(bld, a, z, lv))
    return out


def main(last):
    assert last % 10 == 0 and 20 <= last <= 100
    costs()
    m = build('mairie', MAIRIE, MAIRIE_OFF, mairie_stage, last, MNAMES)
    m['require_curve'] = gates(last)
    m['levels'] = [l for l in m['levels'] if l['level'] <= 10]
    for s in range(2, last // 10 + 1):
        n = s * 10
        m['levels'].append({'level': n, 'cost': [{'item': mc('iron_ingot'), 'count': 32 + 4 * s},
                                                 {'item': mc('gold_ingot'), 'count': 8 + 2 * s},
                                                 {'item': mc('diamond'), 'count': s}]})
    wr('building/mairie', m)

    c = build('coeur', COEUR, COEUR_OFF, coeur_stage, last, CNAMES)
    c['levels'] = [l for l in c['levels'] if l['level'] <= 10]
    for s in range(2, last // 10 + 1):
        n = s * 10
        if n == 100:
            c['levels'].append({'level': 100, 'cost': [], 'all_shards': 1})
        else:
            c['levels'].append({'level': n, 'cost': [{'item': mc('amethyst_shard'), 'count': 32 + 3 * s},
                                                     {'item': mc('diamond'), 'count': 1 + s // 2}]})
    wr('building/coeur', c)
    import generate_secondary
    generate_secondary.main(last)
    level_quests.main(last)


if __name__ == '__main__':
    main(int(sys.argv[1]))
