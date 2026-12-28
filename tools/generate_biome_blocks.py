#!/usr/bin/env python3
"""Produit les blocs de biome, leurs recettes, leur génération et leur place dans les schémas."""
import json
import random
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from biome_blocks import BIOMES  # noqa: E402
from generate_extension_assets import A, D, ROOT, js, png, rgb, shade, light  # noqa: E402
from schematic_io import read_nbt, write_nbt, lang  # noqa: E402

NS = 'terres_brisees'
REPLACE = {
    'minecraft:stone_bricks', 'minecraft:cobblestone', 'minecraft:oak_planks', 'minecraft:spruce_planks',
    'minecraft:dark_oak_planks', 'minecraft:birch_planks', 'minecraft:bricks', 'minecraft:stone',
    'minecraft:andesite', 'minecraft:diorite', 'minecraft:granite', 'minecraft:mossy_cobblestone',
    'minecraft:sandstone', 'minecraft:smooth_stone', 'minecraft:deepslate_bricks', 'minecraft:nether_bricks',
    'minecraft:quartz_block', 'minecraft:purpur_block', 'minecraft:blackstone', 'minecraft:polished_blackstone',
    'minecraft:mud_bricks', 'minecraft:prismarine', 'minecraft:prismarine_bricks',
}
SKIP_DIRS = {'donjon', 'secret_room'}


def dump(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')


def texture(path, color, brick, seed):
    rnd = random.Random(seed)
    px = []
    for y in range(16):
        for x in range(16):
            n = rnd.random()
            c = color
            if brick:
                mortar = y % 4 == 0 or (x + (4 if (y // 4) % 2 else 0)) % 8 == 0
                c = shade(color, 0.55) if mortar else (light(color, 0.18) if n < 0.25 else shade(color, 0.85 + n * 0.2))
            else:
                c = light(color, 0.22) if n < 0.12 else shade(color, 0.72 + n * 0.35)
            px.append(rgb(c))
    png(path, px)


def assets(entry):
    for kind, ident, brick in (('raw', entry['raw'], False), ('built', entry['built'], True)):
        texture(A / f'textures/block/{ident}.png', entry['color'], brick, hash(ident) & 0xFFFFFFFF)
        js(A / f'models/block/{ident}.json', {'parent': 'minecraft:block/cube_all', 'textures': {'all': f'{NS}:block/{ident}'}})
        js(A / f'blockstates/{ident}.json', {'variants': {'': {'model': f'{NS}:block/{ident}'}}})
        js(A / f'items/{ident}.json', {'model': {'type': 'minecraft:model', 'model': f'{NS}:block/{ident}'}})
        dump(D / f'loot_table/blocks/{ident}.json', {
            'type': 'minecraft:block',
            'pools': [{'rolls': 1.0, 'bonus_rolls': 0.0, 'conditions': [{'condition': 'minecraft:survives_explosion'}],
                       'entries': [{'type': 'minecraft:item', 'name': f'{NS}:{ident}'}]}],
            'random_sequence': f'{NS}:blocks/{ident}',
        })
    dump(D / f'recipe/{entry["built"]}.json', {
        'type': 'minecraft:crafting_shaped',
        'category': 'building',
        'key': {'B': f'{NS}:{entry["raw"]}'},
        'pattern': ['BB', 'BB'],
        'result': {'id': f'{NS}:{entry["built"]}', 'count': 4},
    })


def worldgen(entry):
    raw = f'{NS}:{entry["raw"]}'
    ore = f'depot_{entry["biome"]}'
    dump(D / f'worldgen/configured_feature/{ore}.json', {
        'type': 'minecraft:ore',
        'config': {
            'size': 14,
            'discard_chance_on_air_exposure': 0.0,
            'targets': [{'target': {'predicate_type': 'minecraft:block_match', 'block': entry['host']},
                         'state': {'Name': raw}}],
        },
    })
    low, high = (-40, 80) if entry['dim'] == 'hells' else (0, 96) if entry['dim'] != 'paradise' else (40, 200)
    if entry['dim'] == 'nether':
        low, high = 20, 100
    if entry['dim'] == 'end':
        low, high = 40, 80
    dump(D / f'worldgen/placed_feature/{ore}.json', {
        'feature': f'{NS}:{ore}',
        'placement': [
            {'type': 'minecraft:count', 'count': 10},
            {'type': 'minecraft:in_square'},
            {'type': 'minecraft:height_range', 'height': {'type': 'minecraft:uniform',
                'min_inclusive': {'absolute': low}, 'max_inclusive': {'absolute': high}}},
            {'type': 'minecraft:biome'},
        ],
    })
    names = [f'{NS}:{ore}']
    if entry['place']:
        blob = f'amas_{entry["biome"]}'
        dump(D / f'worldgen/configured_feature/{blob}.json', {
            'type': 'minecraft:block_blob',
            'config': {'state': {'Name': raw},
                       'can_place_on': {'type': 'minecraft:matching_blocks', 'blocks': entry['place']}},
        })
        dump(D / f'worldgen/placed_feature/{blob}.json', {
            'feature': f'{NS}:{blob}',
            'placement': [
                {'type': 'minecraft:rarity_filter', 'chance': 2},
                {'type': 'minecraft:in_square'},
                {'type': 'minecraft:heightmap', 'heightmap': 'WORLD_SURFACE_WG'},
                {'type': 'minecraft:biome'},
            ],
        })
        names.append(f'{NS}:{blob}')
    biome_path = D / f'worldgen/biome/{entry["biome"]}.json'
    biome = json.loads(biome_path.read_text(encoding='utf-8'))
    features = biome['features']
    while len(features) < 11:
        features.append([])
    ore_step = 6 if len(features) > 6 else len(features) - 1
    if f'{NS}:{ore}' not in features[ore_step]:
        features[ore_step].append(f'{NS}:{ore}')
    if entry['place']:
        surf = 9 if len(features) > 9 else ore_step
        blob_id = f'{NS}:amas_{entry["biome"]}'
        if blob_id not in features[surf]:
            features[surf].append(blob_id)
    biome['features'] = features
    dump(biome_path, biome)
    if entry['rock']:
        rock = D / f'worldgen/configured_feature/{entry["rock"]}.json'
        if rock.exists():
            data = json.loads(rock.read_text(encoding='utf-8'))
            if data.get('type') == 'minecraft:block_blob':
                data['config']['state'] = {'Name': raw}
                dump(rock, data)


def stations():
    found = {}
    for path in (D / 'workshop').glob('*.json'):
        data = json.loads(path.read_text(encoding='utf-8'))
        station = data.get('station')
        building = data.get('building', '').split(':')[-1]
        if station and building:
            found.setdefault(building, set()).add(tuple(station))
    return found


def in_box(pos, box):
    x, y, z = pos
    return box[0] <= x <= box[3] and box[1] <= y <= box[4] and box[2] <= z <= box[5]


def patch_schematics():
    posts = stations()
    used = {entry['raw']: 0 for entry in BIOMES}
    used.update({entry['built']: 0 for entry in BIOMES})
    files = []
    root = D / 'structure'
    for path in sorted(root.rglob('*.nbt')):
        rel = path.relative_to(root).with_suffix('')
        if rel.parts[0] in SKIP_DIRS or rel.name == 'arene_finale':
            continue
        files.append(str(rel))
    index = 0
    for rel in files:
        size, blocks = read_nbt(rel)
        building = rel.split('/')[0]
        banned = posts.get(building, set())
        changed = False
        items = sorted(blocks.items(), key=lambda kv: (kv[0][1], kv[0][0], kv[0][2]))
        for pos, (name, props) in items:
            if pos in banned or name not in REPLACE or props:
                continue
            index += 1
            # Keep most of the original palette so the buildings stay readable.
            if index % 4 != 0:
                continue
            entry = BIOMES[(index // 4) % len(BIOMES)]
            # Walls and floors take the crafted block; a few positions keep the raw block.
            ident = entry['raw'] if (pos[0] + pos[1] + pos[2]) % 6 == 0 else entry['built']
            blocks[pos] = (f'{NS}:{ident}', ())
            used[ident] += 1
            changed = True
        if building == 'mairie' and rel.endswith('etape_1'):
            # The first town-hall slice is the floor: put both proof blocks there.
            placed = 0
            for pos, (name, props) in list(blocks.items()):
                if placed >= 8:
                    break
                if pos in banned or props:
                    continue
                if in_box(pos, [6, 0, 5, 14, 0, 11]) and name.startswith('minecraft:'):
                    ident = 'brique_primordiale' if placed % 2 == 0 else 'terre_primordiale'
                    blocks[pos] = (f'{NS}:{ident}', ())
                    used[ident] += 1
                    placed += 1
                    changed = True
        if changed:
            write_nbt(rel, blocks, size)
    missing = [k for k, n in used.items() if n == 0]
    if missing:
        # Guarantee every block appears, on the forge's first level if a palette had no room.
        size, blocks = read_nbt('forge/niveau_1')
        spots = [pos for pos, (name, props) in sorted(blocks.items()) if name in REPLACE and not props]
        for ident, pos in zip(missing, spots):
            blocks[pos] = (f'{NS}:{ident}', ())
            used[ident] += 1
        write_nbt('forge/niveau_1', blocks, size)
        missing = [k for k, n in used.items() if n == 0]
    if missing:
        raise SystemExit('blocs absents des schémas : ' + ', '.join(missing))
    return used


def tags_and_storage():
    tools = {'pickaxe': [], 'shovel': [], 'axe': []}
    nature, stone, wood = [], [], []
    for entry in BIOMES:
        tools[entry['tool']].append(f'{NS}:{entry["raw"]}')
        tools['pickaxe' if entry['built'] != 'planche_automne' else 'axe'].append(f'{NS}:{entry["built"]}')
        (nature if entry['tool'] == 'shovel' else wood if entry['tool'] == 'axe' else stone).append(f'{NS}:{entry["raw"]}')
        (wood if entry['built'] == 'planche_automne' else stone).append(f'{NS}:{entry["built"]}')
    for tool, values in tools.items():
        path = ROOT / f'data/minecraft/tags/block/mineable/{tool}.json'
        data = json.loads(path.read_text(encoding='utf-8'))
        for value in values:
            if value not in data['values']:
                data['values'].append(value)
        dump(path, data)
    storage = json.loads((D / 'storage/salle_des_coffres.json').read_text(encoding='utf-8'))
    by_id = {c['id']: c for c in storage['categories']}
    for ident in nature:
        if ident not in by_id['nature']['items']:
            by_id['nature']['items'].append(ident)
    for ident in stone:
        if ident not in by_id['pierre']['items']:
            by_id['pierre']['items'].append(ident)
    for ident in wood:
        if ident not in by_id['bois']['items']:
            by_id['bois']['items'].append(ident)
    dump(D / 'storage/salle_des_coffres.json', storage)


def texts():
    entries = {}
    for entry in BIOMES:
        entries[f'block.{NS}.{entry["raw"]}'] = entry['raw_name']
        entries[f'block.{NS}.{entry["built"]}'] = entry['built_name']
        entries[f'item.{NS}.{entry["raw"]}'] = entry['raw_name']
        entries[f'item.{NS}.{entry["built"]}'] = entry['built_name']
    entries['book.terres_brisees.blocs_biomes.title'] = 'Les pierres des biomes'
    entries['book.terres_brisees.blocs_biomes.text'] = (
        'Chaque biome brisé cache sa propre pierre, sa terre ou son écorce. '
        'Ramassez-en quatre blocs identiques et assemblez-les pour obtenir quatre blocs de construction.\n\n'
        'Les plans des bâtiments demandent désormais ces blocs taillés, et parfois la matière brute encore tirée du biome.'
    )
    lang(entries)
    dump(D / 'book/blocs_biomes.json', {
        'order': 18,
        'title': 'book.terres_brisees.blocs_biomes.title',
        'text': 'book.terres_brisees.blocs_biomes.text',
        'requires': {'building': 'terres_brisees:atelier_taille', 'level': 1},
    })


def main():
    for entry in BIOMES:
        assets(entry)
        worldgen(entry)
    tags_and_storage()
    texts()
    used = patch_schematics()
    print('blocs placés dans les schémas :', sum(used.values()))


if __name__ == '__main__':
    main()
