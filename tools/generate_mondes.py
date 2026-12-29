#!/usr/bin/env python3
"""Produit le contenu de la 1.6.0 : biomes secondaires, créatures, textures et textes."""
import json
import math
import random
import struct
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent / 'src/main/resources'
A = ROOT / 'assets/terres_brisees'
D = ROOT / 'data/terres_brisees'
M = ROOT / 'data/minecraft'
NS = 'terres_brisees'

NEW_BIOMES = [
    dict(id='bois_des_lanternes', name='Bois des lanternes', dim='overworld', raw='bois_lanterne', built='planche_lanterne',
         raw_name='Bois de lanterne', built_name='Planche de lanterne', color=0xC4A24A, tool='axe',
         sky='#d8c878', fog='#efe0a8', grass='#b8a040', leaves='#d4b84a', water='#6a8a40',
         top='grass_block', host='dirt', particle='glow', music='forest'),
    dict(id='marais_de_soufre', name='Marais de soufre', dim='nether', raw='soufre_marais', built='brique_soufre',
         raw_name='Soufre de marais', built_name='Brique de soufre', color=0xD0C040, tool='pickaxe',
         sky='#c8b040', fog='#e0d070', grass='#c0b030', leaves='#d0c050', water='#8a8020',
         top='netherrack', host='netherrack', particle='sneeze', music='nether'),
    dict(id='iles_d_echo', name="Îles d'écho", dim='end', raw='pierre_echo', built='brique_echo',
         raw_name="Pierre d'écho", built_name="Brique d'écho", color=0x7A60C0, tool='pickaxe',
         sky='#2a1848', fog='#4a3080', grass='#6a50b0', leaves='#8060c8', water='#5040a0',
         top='end_stone', host='end_stone', particle='portal', music='end'),
    dict(id='nuees_d_argent', name="Nuées d'argent", dim='paradise', raw='marbre_nuee', built='brique_nuee',
         raw_name="Marbre de nuée", built_name='Brique de nuée', color=0xE8EEF4, tool='pickaxe',
         sky='#e8f4ff', fog='#ffffff', grass='#d0e8d8', leaves='#e8f0e0', water='#b0d8f0',
         top='grass_block', host='calcite', particle='end_rod', music='meadow'),
    dict(id='puits_d_encre', name="Puits d'encre", dim='hells', raw='encre_puits', built='brique_encre',
         raw_name="Encre de puits", built_name="Brique d'encre", color=0x1A1A28, tool='pickaxe',
         sky='#101018', fog='#181820', grass='#202028', leaves='#181820', water='#101018',
         top='deepslate', host='deepslate', particle='sculk_soul', music='deep'),
    dict(id='arene_fracture', name='Arène de la Fracture', dim='arena', raw='pierre_fracture', built='brique_fracture',
         raw_name='Pierre de fracture', built_name='Brique de fracture', color=0x6A5088, tool='pickaxe',
         sky='#000000', fog='#1c1424', grass='#4a3860', leaves='#5a4870', water='#302040',
         top='obsidian', host='obsidian', particle='reverse_portal', music='end'),
]

CREATURES = [
    ('cerf_des_brumes', 'Cerf des brumes', (168, 140, 96), (90, 70, 48), (240, 230, 200), 'cerf_des_brumes'),
    ('rodeur_des_racines', 'Rôdeur des racines', (48, 72, 36), (28, 40, 22), (180, 220, 80), 'rodeur_des_racines'),
    ('esprit_de_cendre', 'Esprit de cendre', (160, 150, 140), (90, 84, 78), (255, 180, 80), 'esprit_de_cendre'),
    ('salamandre_de_braise', 'Salamandre de braise', (180, 60, 24), (90, 24, 12), (255, 200, 60), 'salamandre_de_braise'),
    ('luciole_du_vide', 'Luciole du vide', (120, 80, 200), (60, 30, 120), (220, 180, 255), 'luciole_du_vide'),
    ('voile_du_vide', 'Voile du vide', (40, 24, 64), (20, 10, 36), (180, 120, 255), 'voile_du_vide'),
    ('bergeronnette_celeste', 'Bergeronnette céleste', (230, 230, 240), (180, 190, 210), (255, 220, 120), 'bergeronnette_celeste'),
    ('sentinelle_egaree', 'Sentinelle égarée', (220, 214, 196), (160, 150, 130), (255, 240, 180), 'sentinelle_egaree'),
    ('chauve_souris_des_cendres', 'Chauve-souris des cendres', (70, 66, 62), (40, 38, 36), (200, 180, 140), 'chauve_souris_des_cendres'),
    ('larve_abyssale', 'Larve abyssale', (36, 48, 40), (18, 24, 20), (80, 220, 140), 'larve_abyssale'),
    ('etincelle_du_coeur', 'Étincelle du Cœur', (180, 120, 220), (100, 60, 160), (255, 220, 255), 'etincelle_du_coeur'),
    ('echo_de_fracture', "Écho de fracture", (70, 40, 90), (30, 16, 48), (220, 140, 255), 'echo_de_fracture'),
]

DROPS = [
    ('bois_de_cerf', 'Bois de cerf', (150, 110, 60)),
    ('griffe_de_rodeur', 'Griffe de rôdeur', (70, 90, 40)),
    ('flocon_de_cendre', 'Flocon de cendre', (180, 170, 160)),
    ('ecaille_de_braise', 'Écaille de braise', (200, 70, 30)),
    ('aile_de_luciole', 'Aile de luciole', (140, 100, 220)),
    ('lambeau_de_voile', 'Lambeau de voile', (50, 30, 80)),
    ('plume_celeste', 'Plume céleste', (240, 240, 250)),
    ('eclat_de_marbre', 'Éclat de marbre', (220, 210, 190)),
    ('membrane_cendreuse', 'Membrane cendreuse', (80, 74, 68)),
    ('croc_abyssal', 'Croc abyssal', (40, 80, 50)),
    ('etincelle_douce', 'Étincelle douce', (200, 150, 240)),
    ('fragment_d_echo', "Fragment d'écho", (90, 50, 120)),
    ('marque_gardien', 'Marque de gardien', (180, 140, 60)),
]


def png(path, w, h, px):
    raw = b''.join(b'\0' + bytes(c for x in range(w) for c in px[y * w + x]) for y in range(h))

    def chunk(t, d):
        return struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d))

    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0))
                     + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b''))


def read_png(path):
    data = path.read_bytes()
    assert data[:8] == b'\x89PNG\r\n\x1a\n'
    pos, w, h, raw = 8, 0, 0, b''
    while pos < len(data):
        n = struct.unpack('>I', data[pos:pos + 4])[0]
        tag = data[pos + 4:pos + 8]
        chunk = data[pos + 8:pos + 8 + n]
        if tag == b'IHDR':
            w, h = struct.unpack('>II', chunk[:8])
        elif tag == b'IDAT':
            raw += chunk
        pos += 12 + n
    dec = zlib.decompress(raw)
    px, stride = [], w * 4
    for y in range(h):
        row = dec[y * (stride + 1) + 1:(y + 1) * (stride + 1)]
        for x in range(w):
            px.append(tuple(row[x * 4:x * 4 + 4]))
    return w, h, px


def js(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')


def shade(c, f):
    return tuple(max(0, min(255, int(v * f))) for v in c[:3]) + (255,)


def mix(a, b, t):
    return tuple(int(a[i] * (1 - t) + b[i] * t) for i in range(3)) + (255,)


def rgb(v):
    return ((v >> 16) & 255, (v >> 8) & 255, v & 255)


def block_tex(path, color, kind, seed):
    rnd = random.Random(seed)
    base = rgb(color)
    px = []
    for y in range(16):
        for x in range(16):
            n = rnd.random()
            if kind == 'brick':
                mortar = y % 4 == 0 or (x + (4 if (y // 4) % 2 else 0)) % 8 == 0
                c = shade(base, 0.45) if mortar else shade(base, 0.78 + n * 0.28)
                if not mortar and (x + y) % 5 == 0:
                    c = mix(c, (255, 255, 255), 0.12)
            elif kind == 'plank':
                seam = x % 4 == 0
                grain = 0.75 + 0.2 * math.sin(y * 0.8 + (hash(str(seed)) % 17)) + n * 0.08
                c = shade(base, 0.5) if seam else shade(base, grain)
            elif kind == 'wood':
                ring = abs((x - 8) ** 2 + (y - 8) ** 2 - 20) < 6
                c = shade(base, 0.55 if ring else 0.8 + n * 0.2)
            else:
                speck = n > 0.82
                c = shade(base, 0.7 + n * 0.35)
                if speck:
                    c = mix(c, (40, 30, 20), 0.35)
                if y < 2:
                    c = mix(c, (255, 255, 255), 0.08)
            px.append(c if len(c) == 4 else c + (255,))
    png(path, 16, 16, px)


def item_tex(path, color, seed):
    rnd = random.Random(seed)
    px = [(0, 0, 0, 0)] * 256
    for y in range(16):
        for x in range(16):
            d = abs(x - 7.5) + abs(y - 8)
            if d < 6.2:
                edge = d > 5.1
                c = shade(color, 0.45) if edge else shade(color, 0.75 + rnd.random() * 0.3)
                if x < 7 and y < 8 and not edge:
                    c = mix(c, (255, 255, 255), 0.25)
                px[y * 16 + x] = c
    png(path, 16, 16, px)


def lang_update(extra):
    for name in ('fr_fr', 'en_us'):
        p = A / f'lang/{name}.json'
        data = json.loads(p.read_text(encoding='utf-8'))
        data.update(extra)
        p.write_text(json.dumps(data, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')


def add_tag(path, values):
    data = json.loads(path.read_text(encoding='utf-8')) if path.exists() else {'values': []}
    for v in values:
        if v not in data['values']:
            data['values'].append(v)
    js(path, data)


def biome_json(b, creatures):
    feats = [[] for _ in range(11)]
    if b['dim'] in ('overworld', 'paradise'):
        feats[9] = ['minecraft:patch_grass_plain'] if b['top'] == 'grass_block' else []
    spawners = {k: [] for k in ['ambient', 'axolotls', 'creature', 'misc', 'monster',
                                'underground_water_creature', 'water_ambient', 'water_creature']}
    for cid, hostile in creatures:
        bucket = 'monster' if hostile else 'creature'
        spawners[bucket].append({'type': f'{NS}:{cid}', 'weight': 40 if hostile else 18, 'minCount': 1, 'maxCount': 2 if hostile else 3})
    return {
        'has_precipitation': b['dim'] == 'overworld',
        'temperature': 0.7,
        'downfall': 0.4,
        'attributes': {
            'minecraft:visual/sky_color': b['sky'],
            'minecraft:visual/fog_color': b['fog'],
            'minecraft:visual/ambient_particles': [{'particle': {'type': 'minecraft:' + b['particle']}, 'probability': 0.02}],
        },
        'effects': {'water_color': b['water'], 'grass_color': b['grass'], 'foliage_color': b['leaves']},
        'carvers': ['minecraft:cave'] if b['dim'] == 'overworld' else [],
        'features': feats,
        'spawn_costs': {},
        'spawners': spawners,
    }


def geo(name, shape, colors):
    bones, regions, cur = [], [], [0, 0, 0]
    tex = 64

    def cube(o, sz, col):
        w, h, d = sz
        uw, uh = 2 * (w + d), h + d
        if cur[0] + uw > tex:
            cur[0], cur[1], cur[2] = 0, cur[1] + cur[2], 0
        u, v = cur[0], cur[1]
        cur[0] += uw
        cur[2] = max(cur[2], uh)
        regions.append((u, v, uw, uh, col))
        return {'origin': list(o), 'size': list(sz), 'uv': [u, v]}

    def bone(n, pivot, cubes=(), parent=None):
        b = {'name': n, 'pivot': list(pivot)}
        if parent:
            b['parent'] = parent
        if cubes:
            b['cubes'] = list(cubes)
        bones.append(b)

    M, K, G = colors
    tex = 128
    bone('root', (0, 0, 0))
    # Silhouettes invented for this pack: no cow, deer, bat, bird or zombie body.
    if shape == 'cerf_des_brumes':
        bone('body', (0, 10, 0), [cube((-3, 8, -3), (6, 10, 6), M), cube((-5, 14, -2), (10, 2, 4), K),
                                cube((-1, 16, -4), (2, 2, 1), G)], 'root')
        bone('head', (0, 18, 0), [cube((-2, 18, -2), (4, 5, 4), K),
                                cube((-8, 22, -1), (6, 2, 2), M), cube((2, 22, -1), (6, 2, 2), M),
                                cube((-9, 24, -1), (2, 5, 2), G), cube((7, 24, -1), (2, 5, 2), G),
                                cube((-6, 26, -1), (2, 3, 2), G), cube((4, 26, -1), (2, 3, 2), G)], 'body')
        bone('right_leg', (-2, 8, 0), [cube((-3, 2, -1), (2, 6, 2), K), cube((-4, 0, -2), (4, 2, 4), G)], 'root')
        bone('left_leg', (2, 8, 0), [cube((1, 2, -1), (2, 6, 2), K), cube((0, 0, -2), (4, 2, 4), G)], 'root')
    elif shape == 'rodeur_des_racines':
        bone('body', (0, 6, 0), [cube((-6, 3, -7), (12, 6, 14), M), cube((-4, 8, -4), (8, 3, 8), K),
                                cube((-2, 9, -8), (4, 2, 2), G)], 'root')
        bone('right_leg', (-5, 4, -4), [cube((-8, 0, -6), (3, 5, 3), K), cube((-7, 0, 4), (2, 4, 6), M)], 'root')
        bone('left_leg', (5, 4, -4), [cube((5, 0, -6), (3, 5, 3), K), cube((5, 0, 4), (2, 4, 6), M)], 'root')
        bone('right_arm', (-6, 6, 2), [cube((-12, 4, 0), (6, 2, 2), K)], 'body')
        bone('left_arm', (6, 6, 2), [cube((6, 4, 0), (6, 2, 2), K)], 'body')
    elif shape == 'esprit_de_cendre':
        bone('body', (0, 8, 0), [cube((-2, 6, -2), (4, 12, 4), M), cube((-4, 10, -1), (8, 3, 2), K),
                                cube((-1, 16, -3), (2, 3, 2), G)], 'root')
        bone('head', (0, 18, 0), [cube((-3, 18, -3), (6, 4, 6), K), cube((-2, 20, -4), (4, 1, 1), G)], 'body')
        bone('right_leg', (-3, 8, 0), [cube((-6, 4, -1), (3, 8, 2), K)], 'body')
        bone('left_leg', (3, 8, 0), [cube((3, 4, -1), (3, 8, 2), K)], 'body')
    elif shape == 'salamandre_de_braise':
        bone('body', (0, 4, 0), [cube((-3, 2, -10), (6, 4, 8), M), cube((-4, 3, -3), (8, 5, 7), K),
                                cube((-3, 2, 3), (6, 4, 8), M), cube((-1, 6, -11), (2, 2, 2), G)], 'root')
        bone('right_leg', (-4, 3, -2), [cube((-7, 0, -4), (3, 3, 8), K)], 'root')
        bone('left_leg', (4, 3, -2), [cube((4, 0, -4), (3, 3, 8), K)], 'root')
        bone('head', (0, 6, -10), [cube((-2, 4, -14), (4, 3, 4), M), cube((-3, 7, -12), (6, 2, 1), G)], 'body')
    elif shape == 'luciole_du_vide':
        bone('body', (0, 10, 0), [cube((-2, 8, -2), (4, 4, 4), M), cube((-1, 9, -3), (2, 2, 1), G),
                                cube((-7, 10, -1), (5, 1, 6), K), cube((2, 10, -1), (5, 1, 6), K),
                                cube((-6, 12, 1), (4, 1, 4), G), cube((2, 12, 1), (4, 1, 4), G)], 'root')
        bone('right_leg', (0, 8, 0), [], 'root')
        bone('left_leg', (0, 8, 0), [], 'root')
    elif shape == 'voile_du_vide':
        bone('body', (0, 12, 0), [cube((-7, 4, -1), (14, 16, 1), M), cube((-5, 8, 0), (10, 10, 1), K),
                                cube((-2, 16, -2), (4, 4, 1), G)], 'root')
        bone('right_leg', (-4, 6, 0), [cube((-6, 0, -1), (3, 6, 1), K)], 'root')
        bone('left_leg', (4, 6, 0), [cube((3, 0, -1), (3, 6, 1), K)], 'root')
        bone('head', (0, 20, 0), [cube((-3, 20, -2), (6, 3, 3), K)], 'body')
    elif shape == 'bergeronnette_celeste':
        bone('body', (0, 12, 0), [cube((-1, 10, -1), (2, 6, 2), G), cube((-6, 12, -1), (5, 1, 8), M),
                                cube((1, 12, -1), (5, 1, 8), M), cube((-1, 14, 2), (2, 1, 10), K)], 'root')
        bone('right_leg', (0, 10, 0), [], 'root')
        bone('left_leg', (0, 10, 0), [], 'root')
    elif shape == 'sentinelle_egaree':
        bone('body', (0, 4, 0), [cube((-3, 0, -3), (6, 16, 6), M), cube((-4, 16, -4), (8, 5, 8), K),
                                cube((-2, 18, -5), (4, 2, 1), G), cube((-8, 12, -1), (3, 3, 3), G),
                                cube((5, 12, -1), (3, 3, 3), G)], 'root')
        bone('right_leg', (0, 0, 0), [], 'root')
        bone('left_leg', (0, 0, 0), [], 'root')
    elif shape == 'chauve_souris_des_cendres':
        bone('body', (0, 10, 0), [cube((-2, 9, -2), (4, 3, 5), M),
                                cube((-10, 10, -2), (8, 1, 7), K), cube((2, 10, -2), (8, 1, 7), K),
                                cube((-1, 11, -3), (2, 1, 1), G)], 'root')
        bone('right_leg', (0, 9, 0), [], 'root')
        bone('left_leg', (0, 9, 0), [], 'root')
    elif shape == 'larve_abyssale':
        bone('body', (0, 3, 0), [cube((-3, 1, -8), (6, 4, 5), M), cube((-4, 2, -3), (8, 5, 5), K),
                                cube((-3, 1, 2), (6, 4, 5), M), cube((-2, 4, -9), (1, 1, 1), G),
                                cube((1, 4, -9), (1, 1, 1), G)], 'root')
        bone('right_leg', (-3, 2, 0), [cube((-5, 0, -2), (2, 2, 4), K)], 'root')
        bone('left_leg', (3, 2, 0), [cube((3, 0, -2), (2, 2, 4), K)], 'root')
    elif shape == 'etincelle_du_coeur':
        bone('body', (0, 10, 0), [cube((-3, 8, -2), (6, 6, 4), M), cube((-2, 9, -3), (4, 4, 1), G),
                                cube((-6, 12, 0), (3, 3, 3), K), cube((3, 12, 0), (3, 3, 3), K),
                                cube((-1, 14, -1), (2, 3, 2), G)], 'root')
        bone('right_leg', (0, 8, 0), [], 'root')
        bone('left_leg', (0, 8, 0), [], 'root')
    else:
        bone('body', (0, 8, 0), [cube((-4, 2, -1), (3, 14, 2), M), cube((2, 4, -1), (3, 10, 2), K),
                                cube((-1, 10, -2), (3, 6, 1), G), cube((-6, 12, 0), (2, 2, 2), G),
                                cube((5, 6, 0), (2, 2, 2), K)], 'root')
        bone('right_leg', (-2, 2, 0), [cube((-3, 0, -1), (2, 3, 2), K)], 'root')
        bone('left_leg', (3, 4, 0), [cube((2, 0, -1), (2, 4, 2), M)], 'root')

    js(A / f'geckolib/models/entity/{name}.geo.json', {'format_version': '1.12.0', 'minecraft:geometry': [{
        'description': {'identifier': f'geometry.{name}', 'texture_width': tex, 'texture_height': tex,
                        'visible_bounds_width': 4, 'visible_bounds_height': 4, 'visible_bounds_offset': [0, 1.5, 0]},
        'bones': bones}]})
    js(A / f'geckolib/animations/entity/{name}.animation.json', {'format_version': '1.8.0', 'animations': {
        'idle': {'loop': True, 'animation_length': 2.0, 'bones': {
            'body': {'position': {'0.0': [0, 0, 0], '1.0': [0, 0.4, 0], '2.0': [0, 0, 0]}}}},
        'walk': {'loop': True, 'animation_length': 0.8, 'bones': {
            'right_leg': {'rotation': {'0.0': [20, 0, 0], '0.4': [-20, 0, 0], '0.8': [20, 0, 0]}},
            'left_leg': {'rotation': {'0.0': [-20, 0, 0], '0.4': [20, 0, 0], '0.8': [-20, 0, 0]}}}},
        'attack': {'loop': False, 'animation_length': 0.4, 'bones': {
            'body': {'rotation': {'0.0': [0, 0, 0], '0.2': [12, 0, 0], '0.4': [0, 0, 0]}}}}}})
    px = [(0, 0, 0, 0)] * (tex * tex)
    rnd = random.Random(name)
    for u, v, w, h, col in regions:
        for y in range(v, min(tex, v + h)):
            for x in range(u, min(tex, u + w)):
                f = 0.82 + rnd.random() * 0.28
                if x == u or y == v:
                    f *= 0.7
                px[y * tex + x] = shade(col, f)
    png(A / f'textures/entity/{name}.png', tex, tex, px)


def retouch_entity(path):
    w, h, px = read_png(path)
    out = []
    for y in range(h):
        for x in range(w):
            r, g, b, a = px[y * w + x]
            if a < 16:
                out.append((r, g, b, a))
                continue
            # Lift contrast and paint a darker rim so the old flat fills read as drawn surfaces.
            lum = (r + g + b) / 3
            f = 0.72 if lum < 40 else 1.08 if lum > 180 else 0.96
            edge = x == 0 or y == 0 or px[y * w + max(0, x - 1)][3] < 16
            if edge:
                f *= 0.75
            out.append((max(0, min(255, int(r * f))), max(0, min(255, int(g * f))), max(0, min(255, int(b * f))), a))
    png(path, w, h, out)


def write_blocks():
    for b in NEW_BIOMES:
        for ident, kind, tool_name in ((b['raw'], 'wood' if b['tool'] == 'axe' else 'raw', b['raw_name']),
                                       (b['built'], 'plank' if b['tool'] == 'axe' else 'brick', b['built_name'])):
            block_tex(A / f'textures/block/{ident}.png', b['color'], kind, ident)
            js(A / f'blockstates/{ident}.json', {'variants': {'': {'model': f'{NS}:block/{ident}'}}})
            js(A / f'models/block/{ident}.json', {'parent': 'minecraft:block/cube_all', 'textures': {'all': f'{NS}:block/{ident}'}})
            js(A / f'items/{ident}.json', {'model': {'type': 'minecraft:model', 'model': f'{NS}:block/{ident}'}})
            js(D / f'loot_table/blocks/{ident}.json', {
                'type': 'minecraft:block',
                'pools': [{'rolls': 1, 'bonus_rolls': 0, 'conditions': [{'condition': 'minecraft:survives_explosion'}],
                           'entries': [{'type': 'minecraft:item', 'name': f'{NS}:{ident}'}]}],
                'random_sequence': f'{NS}:blocks/{ident}'})
        js(D / f'recipe/{b["built"]}.json', {
            'type': 'minecraft:crafting_shaped', 'category': 'building',
            'key': {'B': f'{NS}:{b["raw"]}'}, 'pattern': ['BB', 'BB'],
            'result': {'id': f'{NS}:{b["built"]}', 'count': 4}})
        tool = {'axe': 'axe', 'pickaxe': 'pickaxe', 'shovel': 'shovel'}[b['tool']]
        add_tag(M / f'tags/block/mineable/{tool}.json', [f'{NS}:{b["raw"]}'])
        add_tag(M / 'tags/block/mineable/pickaxe.json', [f'{NS}:{b["built"]}'] if b['tool'] != 'axe' else [])
        if b['tool'] == 'axe':
            add_tag(M / 'tags/block/mineable/axe.json', [f'{NS}:{b["built"]}'])


def write_biomes():
    dim_creatures = {
        'overworld': [('cerf_des_brumes', False), ('rodeur_des_racines', True)],
        'nether': [('esprit_de_cendre', False), ('salamandre_de_braise', True)],
        'end': [('luciole_du_vide', False), ('voile_du_vide', True)],
        'paradise': [('bergeronnette_celeste', False), ('sentinelle_egaree', True)],
        'hells': [('chauve_souris_des_cendres', False), ('larve_abyssale', True)],
        'arena': [('etincelle_du_coeur', False), ('echo_de_fracture', True)],
    }
    for b in NEW_BIOMES:
        js(D / f'worldgen/biome/{b["id"]}.json', biome_json(b, dim_creatures[b['dim']]))
    # Existing shard biomes also receive the creatures of their dimension.
    mapping = {
        'jungle_primordiale': 'overworld', 'prairies_vives': 'overworld', 'vallee_arcanique': 'overworld',
        'toundra_gelee': 'overworld', 'dunes_dorees': 'overworld', 'jardins_de_petales': 'overworld',
        'landes_de_pierre': 'overworld', 'foret_blafarde': 'overworld', 'marais_turquoise': 'overworld',
        'foret_azur': 'overworld', 'bois_d_automne': 'overworld', 'terres_ecarlates': 'overworld',
        'braises_orange': 'nether', 'jardins_violets': 'end',
        'sanctuaire_celeste': 'paradise', 'prairies_celestes': 'paradise', 'vergers_dores': 'paradise',
        'abime_noir': 'hells', 'fosses_ardentes': 'hells', 'galeries_de_cendre': 'hells',
    }
    for biome, dim in mapping.items():
        path = D / f'worldgen/biome/{biome}.json'
        data = json.loads(path.read_text(encoding='utf-8'))
        for cid, hostile in dim_creatures[dim]:
            bucket = 'monster' if hostile else 'creature'
            entry = {'type': f'{NS}:{cid}', 'weight': 30 if hostile else 14, 'minCount': 1, 'maxCount': 2}
            if entry not in data['spawners'].setdefault(bucket, []):
                data['spawners'][bucket].append(entry)
        parts = data.setdefault('attributes', {}).setdefault('minecraft:visual/ambient_particles', [])
        if not parts:
            parts.append({'particle': {'type': 'minecraft:glow'}, 'probability': 0.006})
        js(path, data)

    js(D / 'lithostitched/biome_injector/bois_des_lanternes.json', {
        'type': 'lithostitched:replace_partially', 'dimension': 'minecraft:overworld', 'priority': 140,
        'targets': ['minecraft:forest', 'minecraft:birch_forest', 'minecraft:flower_forest', 'minecraft:plains'],
        'replacement': f'{NS}:bois_des_lanternes',
        'parameters': {f'{NS}:regions_eclats': {'min_inclusive': 0.60, 'max_inclusive': 0.6499}}})
    js(D / 'lithostitched/biome_injector/marais_de_soufre.json', {
        'type': 'lithostitched:replace_partially', 'dimension': 'minecraft:the_nether',
        'targets': '#minecraft:is_nether', 'replacement': f'{NS}:marais_de_soufre',
        'parameters': {f'{NS}:eclat_orange': {'min_inclusive': -0.2, 'max_inclusive': 0.05}}})
    js(D / 'lithostitched/biome_injector/iles_d_echo.json', {
        'type': 'lithostitched:replace_partially', 'dimension': 'minecraft:the_end',
        'targets': ['minecraft:end_midlands', 'minecraft:end_barrens'], 'replacement': f'{NS}:iles_d_echo',
        'parameters': {f'{NS}:eclat_violet': {'min_inclusive': -0.15, 'max_inclusive': 0.05}}})
    add_tag(M / 'tags/worldgen/biome/is_overworld.json', [f'{NS}:bois_des_lanternes'])
    add_tag(M / 'tags/worldgen/biome/is_nether.json', [f'{NS}:marais_de_soufre'])
    add_tag(M / 'tags/worldgen/biome/is_end.json', [f'{NS}:iles_d_echo'])

    for dim, biome, slot in (
            ('paradis', 'nuees_d_argent', 0),
            ('enfers', 'puits_d_encre', 0)):
        path = D / f'dimension/{dim}.json'
        data = json.loads(path.read_text(encoding='utf-8'))
        biomes = data['generator']['biome_source']['biomes']
        if not any(x['biome'] == f'{NS}:{biome}' for x in biomes):
            biomes.append({'biome': f'{NS}:{biome}', 'parameters': {
                'temperature': [0.85, 2] if dim == 'paradis' else [0.85, 2],
                'humidity': 0, 'continentalness': 0, 'erosion': 0, 'depth': 0, 'weirdness': 0, 'offset': 0}})
            # Shrink the previous last range so the new biome owns the hot end.
            biomes[-2]['parameters']['temperature'][1] = 0.85
        js(path, data)

    arena = json.loads((D / 'dimension/arene_finale.json').read_text(encoding='utf-8'))
    arena['generator']['settings']['biome'] = f'{NS}:arene_fracture'
    js(D / 'dimension/arene_finale.json', arena)
    paradis = json.loads((D / 'dimension_type/paradis.json').read_text(encoding='utf-8'))
    paradis['monster_spawn_light_level'] = 7
    paradis['monster_spawn_block_light_limit'] = 7
    js(D / 'dimension_type/paradis.json', paradis)
    arena_type = json.loads((D / 'dimension_type/arene_finale.json').read_text(encoding='utf-8'))
    arena_type['monster_spawn_light_level'] = 7
    arena_type['monster_spawn_block_light_limit'] = 15
    js(D / 'dimension_type/arene_finale.json', arena_type)


def write_creatures():
    extra = {}
    for cid, name, main, dark, glow, shape in CREATURES:
        geo(cid, shape, (main, dark, glow))
        extra[f'entity.{NS}.{cid}'] = name
    for iid, name, color in DROPS:
        item_tex(A / f'textures/item/{iid}.png', color, iid)
        js(A / f'items/{iid}.json', {'model': {'type': 'minecraft:model', 'model': f'{NS}:item/{iid}'}})
        js(A / f'models/item/{iid}.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{NS}:item/{iid}'}})
        extra[f'item.{NS}.{iid}'] = name
    extra['message.terres_brisees.donjon_ouvert'] = "La marque ouvre l'entrée de %s."
    extra['book.terres_brisees.creatures.title'] = 'Les créatures des mondes'
    extra['book.terres_brisees.creatures.text'] = (
        "Chaque monde a ses habitants. En surface, le cerf des brumes fuit et le rôdeur des racines chasse. "
        "Le Nether cache l'esprit de cendre et la salamandre de braise. L'End a la luciole et le voile du vide. "
        "Le Paradis nourrit la bergeronnette céleste et la sentinelle égarée. Les Enfers souterrains abritent "
        "la chauve-souris des cendres et la larve abyssale. Dans l'arène, l'étincelle du Cœur et l'écho de fracture.\n\n"
        "Les créatures hostiles laissent parfois une marque de gardien. Cette marque ouvre l'entrée scellée d'un donjon. "
        "Les donjons ne se dressent plus dans chaque parcelle de leur biome : beaucoup de terres n'ont qu'un repère de pierre.")
    for b in NEW_BIOMES:
        extra[f'biome.{NS}.{b["id"]}'] = b['name']
        extra[f'block.{NS}.{b["raw"]}'] = b['raw_name']
        extra[f'block.{NS}.{b["built"]}'] = b['built_name']
        extra[f'item.{NS}.{b["raw"]}'] = b['raw_name']
        extra[f'item.{NS}.{b["built"]}'] = b['built_name']
    lang_update(extra)
    js(D / 'book/creatures.json', {
        'order': 71,
        'title': 'book.terres_brisees.creatures.title',
        'text': 'book.terres_brisees.creatures.text',
        'requires': {'building': f'{NS}:tour_marees', 'level': 1}})


def write_museum():
    path = D / 'collection/especes.json'
    data = json.loads(path.read_text(encoding='utf-8'))
    hints = {
        'bois_de_cerf': 'Laisse par le cerf des brumes, en surface.',
        'griffe_de_rodeur': 'Laisse par le rôdeur des racines, en surface.',
        'flocon_de_cendre': "Laisse par l'esprit de cendre, dans le Nether.",
        'ecaille_de_braise': 'Laisse par la salamandre de braise, dans le Nether.',
        'aile_de_luciole': 'Laisse par la luciole du vide, dans l’End.',
        'lambeau_de_voile': 'Laisse par le voile du vide, dans l’End.',
        'plume_celeste': 'Laisse par la bergeronnette céleste, au Paradis.',
        'eclat_de_marbre': 'Laisse par la sentinelle égarée, au Paradis.',
        'membrane_cendreuse': 'Laisse par la chauve-souris des cendres, aux Enfers.',
        'croc_abyssal': 'Laisse par la larve abyssale, aux Enfers.',
        'etincelle_douce': "Laisse par l'étincelle du Cœur, dans l'arène.",
        'fragment_d_echo': "Laisse par l'écho de fracture, dans l'arène.",
    }
    have = {e['id'] for e in data['entries']}
    extra = {}
    for iid, name, _c in DROPS:
        if iid == 'marque_gardien' or iid in have:
            continue
        data['entries'].append({
            'id': iid, 'item': f'{NS}:{iid}', 'count': 1,
            'name': f'collection.{NS}.especes.{iid}',
            'hint': f'collection.{NS}.especes.{iid}.hint'})
        extra[f'collection.{NS}.especes.{iid}'] = name
        extra[f'collection.{NS}.especes.{iid}.hint'] = hints[iid]
    js(path, data)
    lang_update(extra)


def write_storage():
    path = D / 'storage/salle_des_coffres.json'
    data = json.loads(path.read_text(encoding='utf-8'))
    for cat in data['categories']:
        if cat['id'] == 'pierre':
            for b in NEW_BIOMES:
                for ident in (b['raw'], b['built']):
                    if b['tool'] != 'axe' and f'{NS}:{ident}' not in cat['items']:
                        cat['items'].append(f'{NS}:{ident}')
        if cat['id'] == 'bois':
            for ident in ('bois_lanterne', 'planche_lanterne'):
                if f'{NS}:{ident}' not in cat['items']:
                    cat['items'].append(f'{NS}:{ident}')
    js(path, data)


def redraw_existing():
    blocks = list((A / 'textures/block').glob('*.png'))
    for p in blocks:
        # Keep portal and crop animations if taller than 16.
        w, h, _ = read_png(p)
        if w != 16 or h != 16:
            continue
        kind = 'brick' if p.stem.startswith('brique') or p.stem.startswith('planche') else 'raw'
        if p.stem.startswith('planche') or 'ecorce' in p.stem:
            kind = 'plank' if p.stem.startswith('planche') else 'wood'
        # Sample the old average color so the redraw stays in the same family.
        _w, _h, px = read_png(p)
        cols = [c for c in px if c[3] > 16]
        if not cols:
            continue
        avg = tuple(sum(c[i] for c in cols) // len(cols) for i in range(3))
        color = (avg[0] << 16) | (avg[1] << 8) | avg[2]
        block_tex(p, color, kind, p.stem)
    for p in (A / 'textures/entity').glob('gardien*.png'):
        retouch_entity(p)
    for p in list((A / 'textures/item').glob('*.png')):
        if p.stem in {d[0] for d in DROPS}:
            continue
        w, h, px = read_png(p)
        if w != 16 or h != 16:
            continue
        out = []
        for y in range(16):
            for x in range(16):
                r, g, b, a = px[y * 16 + x]
                if a < 16:
                    out.append((r, g, b, a))
                    continue
                edge = x == 0 or y == 0 or px[y * 16 + max(0, x - 1)][3] < 16 or px[max(0, y - 1) * 16 + x][3] < 16
                f = 0.7 if edge else 1.05
                out.append((max(0, min(255, int(r * f))), max(0, min(255, int(g * f))), max(0, min(255, int(b * f))), a))
        png(p, 16, 16, out)


def main():
    write_blocks()
    write_biomes()
    write_creatures()
    write_museum()
    write_storage()
    redraw_existing()
    import generate_deblocages
    generate_deblocages.scatter_biomes()
    generate_deblocages.texts()
    print('1.6.0 content written')


if __name__ == '__main__':
    main()
