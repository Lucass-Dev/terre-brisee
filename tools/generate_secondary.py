#!/usr/bin/env python3
"""Produit les cinq niveaux des six bâtiments secondaires."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from schematic_io import Build, lang, mc, rd, read_nbt, tb, wr, write_nbt  # noqa: E402
from generate_levels import GATES, hall, lamp, lantern, pal, pillar, roof, slab, spire, tower  # noqa: E402


def cost(*pairs):
    return [{'item': mc(i), 'count': n} for i, n in pairs]


def need(b, l):
    return {'building': tb(b), 'level': l}


def door(b, x, z, wood='oak'):
    for y, half in ((1, 'lower'), (2, 'upper')):
        b.put(x, y, z, f'{wood}_door', facing='north', half=half, hinge='left', open='false', powered='false')


def facing(b, x, y, z, name, f='south'):
    b.put(x, y, z, name, facing=f)


def annex(b, x0, z0, x1, z1, h, P, items):
    hall(b, x0, z0, x1, z1, h, P, 'south')
    door(b, (x0 + x1) // 2, z1)
    for i, it in enumerate(items):
        x = x0 + 1 + i % (x1 - x0 - 1)
        z = z0 + 1 + i // (x1 - x0 - 1)
        name, props = it if isinstance(it, tuple) else (it, {})
        b.put(x, 1, z, name, **props)


def upper(b, cx, cz, P, h=3):
    y = max(b.top(cx + dx, cz + dz) for dx in (-1, 0, 1) for dz in (-1, 0, 1)) + 1
    # Support the new floor down to the roof below.
    for dx in (-1, 1):
        for dz in (-1, 1):
            t = b.top(cx + dx, cz + dz)
            if t + 1 < y:
                b.box(cx + dx, t + 1, cz + dz, cx + dx, y - 1, cz + dz, P['trim'])
    b.box(cx - 1, y, cz - 1, cx + 1, y, cz + 1, P['trim'])
    tower(b, cx, cz, 1, y + 1, y + h, P, open_=True)
    lantern(b, cx, y + 1, cz)
    spire(b, cx, cz, 1, y + h + 2, P)


def porch(b, x0, x1, z, P):
    b.box(x0, 0, z, x1, 0, z, P['floor'])
    lamp(b, x0, z, P, 1)
    lamp(b, x1, z, P, 1)


F = lambda n, f='south': (n, {'facing': f})
BARREL = ('barrel', {'facing': 'up', 'open': 'false'})
CHEST = ('chest', {'facing': 'south', 'type': 'single', 'waterlogged': 'false'})

EXISTING = {
    'salle_des_coffres': (pal('bricks', 'spruce_log', 'stone_bricks', 'stone_bricks', 'spruce_planks', 'spruce_stairs', 'spruce_planks'),
                          [BARREL, CHEST, BARREL], [CHEST, BARREL, CHEST]),
    'forge': (pal('stone_bricks', 'dark_oak_log', 'cobblestone', 'cobblestone', 'stone_bricks', 'stone_brick_stairs', 'iron_block'),
              [F('blast_furnace'), F('furnace'), 'smithing_table'], [F('stonecutter'), 'crafting_table', F('anvil')]),
    'cartographe': (pal('birch_planks', 'oak_log', 'oak_planks', 'oak_planks', 'oak_planks', 'oak_stairs', 'glowstone'),
                    ['cartography_table', 'bookshelf', 'bookshelf'], ['bookshelf', 'cartography_table', 'bookshelf']),
    'tour_alchimie': (pal('mossy_stone_bricks', 'spruce_log', 'stone_bricks', 'stone_bricks', 'spruce_planks', 'spruce_stairs', 'amethyst_block', 'purple_stained_glass'),
                      ['brewing_stand', 'cauldron', BARREL], ['enchanting_table', 'bookshelf', 'brewing_stand']),
}


def extend(name):
    P, left, right = EXISTING[name]
    (w, _, d), base = read_nbt(f'{name}/niveau_2')
    size = (w + 10, 24, d + 2)
    off = (5, 0, 0)
    b = Build(size, base, off)
    out = []
    annex(b, 0, 1, 4, 5, 3, P, left)
    out.append(dict(b.b))
    annex(b, w + 5, 1, w + 9, 5, 3, P, right)
    out.append(dict(b.b))
    upper(b, 5 + w // 2, d // 2, P)
    porch(b, 5, 4 + w, d, P)
    out.append(dict(b.b))
    return size, off, out


def farm():
    size = (17, 16, 15)
    b = Build(size)
    P = pal('red_terracotta', 'oak_log', 'oak_planks', 'oak_planks', 'dark_oak_planks', 'dark_oak_stairs', 'oak_planks')
    out = []

    def bed(x0, z0, x1, z1):
        # The inside of each bed stays free so players can till and plant it.
        b.ring(x0, z0, x1, z1, 0, 0, 'stripped_oak_log', axis='y')

    hall(b, 1, 0, 7, 5, 3, P, 'south')
    door(b, 4, 5)
    b.put(2, 1, 1, 'composter', level='0')
    b.put(3, 1, 1, 'hay_block', axis='y')
    b.put(6, 1, 1, 'barrel', facing='up', open='false')
    bed(1, 7, 7, 13)
    out.append(dict(b.b))
    bed(9, 7, 15, 13)
    b.box(8, 0, 6, 8, 0, 14, 'cobblestone')
    lamp(b, 8, 6, P, 1)
    out.append(dict(b.b))
    tower(b, 12, 3, 2, 0, 6, P)
    spire(b, 12, 3, 2, 8, P)
    b.put(9, 0, 2, 'hay_block', axis='y'); b.put(9, 1, 2, 'hay_block', axis='y'); b.put(9, 0, 3, 'hay_block', axis='x')
    out.append(dict(b.b))
    for x in range(0, 17):
        if x not in (7, 8, 9):
            b.put(x, 0, 14, 'oak_fence')
    for z in range(6, 14):
        b.put(0, 0, z, 'oak_fence'); b.put(16, 0, z, 'oak_fence')
    for x, z in ((0, 14), (16, 14), (0, 6), (16, 6)):
        lantern(b, x, 1, z)
    out.append(dict(b.b))
    upper(b, 4, 3, P, 2)
    for x in (1, 7, 9, 15):
        pillar(b, x, 7, 1, 2, 'oak_log')
        lantern(b, x, 3, 7)
    b.box(1, 3, 13, 7, 3, 13, 'oak_slab', type='bottom', waterlogged='false')
    for x in (1, 7):
        pillar(b, x, 13, 1, 2, 'oak_log')
    out.append(dict(b.b))
    return size, out


def museum():
    size = (17, 22, 13)
    b = Build(size)
    P = pal('smooth_quartz', 'quartz_pillar', 'chiseled_quartz_block', 'polished_andesite', 'smooth_quartz', 'smooth_quartz_stairs', 'gold_block')
    out = []
    hall(b, 4, 1, 12, 9, 4, P, 'south')
    door(b, 8, 9, 'dark_oak')
    for x in (5, 7, 9, 11):
        b.put(x, 1, 2, 'chiseled_stone_bricks')
    b.put(5, 1, 5, 'bookshelf'); b.put(11, 1, 5, 'bookshelf')
    out.append(dict(b.b))
    for x in (4, 6, 10, 12):
        pillar(b, x, 11, 0, 3, 'quartz_pillar')
    b.box(4, 4, 10, 12, 4, 11, 'smooth_quartz')
    b.box(4, 0, 10, 12, 0, 11, 'polished_andesite')
    out.append(dict(b.b))
    annex(b, 0, 2, 3, 8, 4, P, ['chiseled_stone_bricks', 'bookshelf'])
    out.append(dict(b.b))
    annex(b, 13, 2, 16, 8, 4, P, ['bookshelf', 'chiseled_stone_bricks'])
    out.append(dict(b.b))
    upper(b, 8, 5, P, 3)
    for x in (1, 15):
        b.box(x, 0, 11, x, 2, 11, 'quartz_block')
        b.put(x, 3, 11, 'sea_lantern')
    out.append(dict(b.b))
    return size, out


COSTS = {
    2: cost(('iron_ingot', 16), ('gold_ingot', 4)),
    3: cost(('iron_ingot', 24), ('gold_ingot', 8), ('diamond', 1)),
    4: cost(('iron_ingot', 32), ('gold_ingot', 12), ('diamond', 2)),
    5: cost(('iron_ingot', 48), ('gold_ingot', 16), ('diamond', 3)),
}


def required(name, level):
    """A secondary level opens a few town hall levels before the town hall asks for it."""
    gate = dict((l, f) for f, l in GATES[name])[level]
    return max(1, gate - 5)


def main(last=100):
    for name in EXISTING:
        size, off, levels = extend(name)
        d = rd(f'building/{name}')
        d['footprint'] = list(size)
        d['max_level'] = 5
        keep = [l for l in d['levels'] if l['level'] <= 2]
        for l in keep:
            l['offset'] = list(off)
        for i, blocks in enumerate(levels):
            n = 3 + i
            if required(name, n) > last:
                break
            write_nbt(f'{name}/niveau_{n}', blocks, size)
            keep.append({'level': n, 'schematic': tb(f'{name}/niveau_{n}'), 'requires': [need('mairie', required(name, n))], 'cost': COSTS[n]})
        d['levels'] = keep
        wr(f'building/{name}', d)
        print(name, [len(x) for x in levels])

    for name, order, (size, levels), start in (('ferme', 6, farm(), 10), ('musee', 7, museum(), 20)):
        out = []
        for i, blocks in enumerate(levels):
            n = i + 1
            if n > 1 and required(name, n) > last:
                break
            write_nbt(f'{name}/niveau_{n}', blocks, size)
            l = {'level': n, 'schematic': tb(f'{name}/niveau_{n}')}
            if n == 1:
                l['unlock'] = {'type': 'quest'}
                l['requires'] = [need('mairie', start)]
                l['cost'] = cost(('iron_ingot', 8))
            else:
                l['requires'] = [need('mairie', required(name, n))]
                l['cost'] = COSTS[n]
            out.append(l)
        wr(f'building/{name}', {'name': f'building.terres_brisees.{name}', 'description': f'building.terres_brisees.{name}.description',
                                'footprint': list(size), 'order': order, 'max_level': 5, 'levels': out})
        print(name, [len(x) for x in levels])

    st = rd('storage/salle_des_coffres')
    st['capacity'] = {'1': 54, '2': 108, '3': 162, '4': 216, '5': 270}
    wr('storage/salle_des_coffres', st)

    c = rd('comfort/teleport_village')
    c['tiers'] = c['tiers'][:1] + [t for t in [
        {'level': 3, 'cost': cost(('redstone', 1)), 'requires_item': mc('compass'), 'cooldown_seconds': 90},
        {'level': 4, 'cost': [], 'requires_item': mc('compass'), 'cooldown_seconds': 60},
        {'level': 5, 'cost': [], 'cooldown_seconds': 30}] if required('cartographe', t['level']) <= last]
    wr('comfort/teleport_village', c)
    c = rd('comfort/inventaire_conserve')
    c['tiers'] = c['tiers'][:1] + [t for t in [
        {'level': 3, 'cost': cost(('gold_ingot', 1)), 'requires_item': mc('glass_bottle'), 'cooldown_seconds': 420},
        {'level': 4, 'cost': cost(('gold_ingot', 1)), 'requires_item': mc('glass_bottle'), 'cooldown_seconds': 240},
        {'level': 5, 'cost': [], 'cooldown_seconds': 120}] if required('tour_alchimie', t['level']) <= last]
    wr('comfort/inventaire_conserve', c)

    wr('quest/ferme', {'title': 'quest.terres_brisees.ferme', 'description': 'quest.terres_brisees.ferme.description',
                       'category': 'side', 'order': 103, 'requires': [need('mairie', 10)],
                       'objectives': [{'type': 'collect', 'item': mc('wheat'), 'count': 24},
                                      {'type': 'collect', 'item': mc('bone_meal'), 'count': 16}],
                       'rewards': [{'type': 'unlock_schematic', 'building': tb('ferme'), 'level': 1},
                                   {'type': 'give_item', 'item': mc('bread'), 'count': 16}]})
    wr('quest/musee', {'title': 'quest.terres_brisees.musee', 'description': 'quest.terres_brisees.musee.description',
                       'category': 'side', 'order': 104, 'requires': [need('mairie', 20)],
                       'objectives': [{'type': 'find_structure', 'structure': '#minecraft:ruined_portal'},
                                      {'type': 'collect', 'item': mc('book'), 'count': 8},
                                      {'type': 'collect', 'item': mc('amethyst_shard'), 'count': 16}],
                       'rewards': [{'type': 'unlock_schematic', 'building': tb('musee'), 'level': 1},
                                   {'type': 'give_item', 'item': mc('item_frame'), 'count': 8}]})
    # Side quests that reward the higher levels of the farm and the forge.
    for i, (b, n, item, cnt) in enumerate((('ferme', 3, 'golden_carrot', 16), ('forge', 3, 'iron_ingot', 24),
                                           ('ferme', 5, 'golden_apple', 3), ('forge', 5, 'diamond', 4))):
        q = f'{b}_{n}'
        if required(b, n) > last:
            continue
        wr(f'quest/{q}', {'title': f'quest.terres_brisees.{q}', 'description': f'quest.terres_brisees.{q}.description',
                          'category': 'side', 'order': 105 + i, 'requires': [need(b, n - 1)], 'auto_start': True,
                          'objectives': [{'type': 'build', 'building': tb(b), 'level': n}],
                          'rewards': [{'type': 'give_item', 'item': mc(item), 'count': cnt}]})
    lang({
        'building.terres_brisees.ferme': 'Ferme',
        'building.terres_brisees.ferme.description': 'La grange du village et ses parcelles libres, où chacun peut labourer et planter.',
        'building.terres_brisees.musee': 'Musée',
        'building.terres_brisees.musee.description': 'Une galerie de quartz qui rassemble les souvenirs des Terres brisées.',
        'quest.terres_brisees.ferme': 'Nourrir le village',
        'quest.terres_brisees.ferme.description': 'Le village a faim. Rapportez du blé et de la poudre d’os pour lancer une ferme.',
        'quest.terres_brisees.musee': 'La mémoire des ruines',
        'quest.terres_brisees.musee.description': 'Explorez un portail en ruine et rapportez des livres et de l’améthyste pour fonder un musée.',
        'quest.terres_brisees.ferme_3': 'Le silo',
        'quest.terres_brisees.ferme_3.description': 'Agrandissez la ferme jusqu’au niveau 3.',
        'quest.terres_brisees.forge_3': 'L’atelier agrandi',
        'quest.terres_brisees.forge_3.description': 'Agrandissez la forge jusqu’au niveau 3.',
        'quest.terres_brisees.ferme_5': 'Le grenier du village',
        'quest.terres_brisees.ferme_5.description': 'Achevez la ferme au niveau 5.',
        'quest.terres_brisees.forge_5': 'La grande forge',
        'quest.terres_brisees.forge_5.description': 'Achevez la forge au niveau 5.',
    })


if __name__ == '__main__':
    main()
