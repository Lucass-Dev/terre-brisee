#!/usr/bin/env python3
"""Produit l'extension 1.5.0 : trois bâtiments liés aux sections du livre, et le déblocage des pages."""
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from schematic_io import D, ROOT, lang, tb, wr, write_nbt, read_nbt  # noqa: E402
from generate_secondary import BARREL, CHEST, COSTS, F, need  # noqa: E402
from generate_levels import pal  # noqa: E402
import extension_plans as plans  # noqa: E402
import secondary_tiers as tiers  # noqa: E402
import generate_extension as ext  # noqa: E402
from biome_blocks import BIOMES  # noqa: E402
from generate_biome_blocks import REPLACE, NS  # noqa: E402

L = ext.L
key = ext.key
c = ext.c
ext.ACH[0] = 210

BUILDINGS = [
    ('atelier_taille', 'Atelier de taille', 1, ('stone', 32), 'minecraft:stonecutter',
     'On y taille les pierres, les terres et les écorces des biomes brisés.',
     pal('stone_bricks', 'cobblestone', 'stone', 'andesite', 'stone_bricks', 'stone_brick_stairs', 'smooth_stone'),
     'oak', F('stonecutter'),
     [BARREL, 'stone', CHEST, 'crafting_table'], [BARREL, 'cobblestone'], [CHEST, 'stone']),
    ('maison_vocations', 'Maison des vocations', 1, ('book', 8), 'minecraft:lectern',
     'Le lieu où l’on consigne les métiers et les classes du village.',
     pal('oak_planks', 'oak_log', 'stripped_oak_log', 'birch_planks', 'oak_planks', 'oak_stairs', 'bookshelf'),
     'oak', 'lectern',
     [BARREL, 'bookshelf', CHEST, 'crafting_table'], ['bookshelf', BARREL], [CHEST, 'bookshelf']),
    ('tour_marees', 'Tour des marées', 5, ('prismarine_shard', 16), 'minecraft:heart_of_the_sea',
     'On y lit les marées de fracture, les saisons et les routes des caravanes.',
     pal('prismarine_bricks', 'prismarine', 'dark_prismarine', 'prismarine_bricks', 'dark_prismarine', 'dark_prismarine_stairs', 'sea_lantern'),
     'spruce', 'sea_lantern',
     [BARREL, 'prismarine', CHEST, 'crafting_table'], [BARREL, 'prismarine'], [CHEST, 'sea_lantern']),
]

UNLOCKS = {
    'atelier_taille': ('La première taille', 'Rassemblez de la pierre pour ouvrir un atelier de taille.',
                       [ext.objective('collect', 'stone', 32), ext.objective('collect', 'cobblestone', 16)],
                       ext.reward('stone_pickaxe', 1)),
    'maison_vocations': ('Les voies du village', 'Rassemblez des livres pour ouvrir la maison des vocations.',
                         [ext.objective('collect', 'book', 8), ext.objective('collect', 'oak_planks', 24)],
                         ext.reward('book', 2)),
    'tour_marees': ('Lire la marée', 'Rassemblez des éclats de prismarine pour élever la tour des marées.',
                    [ext.objective('collect', 'prismarine_shard', 16), ext.objective('collect', 'oak_log', 16)],
                    ext.reward('compass', 1)),
}

# A few cuts, better than the crafting table, spread across the workshop levels.
CUTS = [
    ('jungle', 1, 'terre_primordiale', 'brique_primordiale'),
    ('prairies', 1, 'motte_vive', 'brique_vive'),
    ('automne', 3, 'ecorce_automne', 'planche_automne'),
    ('arcanes', 6, 'pierre_arcanique', 'brique_arcanique'),
    ('givre', 8, 'pierre_givre', 'brique_givre'),
    ('dunes', 10, 'gres_dore', 'brique_doree'),
    ('abime', 14, 'pierre_abime', 'brique_abime'),
    ('celeste', 18, 'marbre_celeste', 'brique_celeste'),
]

SERVICES = {
    'atelier_taille': [
        (f'taille_{sid}', f'Tailler : {built}', 'Quatre blocs bruts donnent cinq blocs taillés.', level,
         [(f'terres_brisees:{raw}', 4)], [(f'terres_brisees:{built}', 5)])
        for sid, level, raw, built in CUTS
    ],
    'maison_vocations': [
        ('notes', 'Relier un carnet de voie', 'Un carnet pour noter l’expérience des vocations.', 1,
         [('paper', 8), ('leather', 2)], [('book', 2)]),
        ('fleches', 'Préparer l’entraînement', '', 4, [('stick', 8), ('feather', 8), ('flint', 8)], [('arrow', 24)]),
        ('pain', 'Ration d’apprentissage', '', 8, [('wheat', 9)], [('bread', 6)]),
        ('boussole', 'Boussole d’exercice', '', 12, [('iron_ingot', 4), ('redstone', 1)], [('compass', 1)]),
        ('cartes', 'Cartes vierges', '', 16, [('paper', 16), ('compass', 1)], [('map', 4)]),
    ],
    'tour_marees': [
        ('lecture', 'Noter la marée', '', 1, [('paper', 4), ('ink_sac', 1)], [('map', 1)]),
        ('torches', 'Fanaux de veille', '', 4, [('coal', 4), ('stick', 4)], [('torch', 16)]),
        ('verre', 'Vitre de guet', '', 8, [('sand', 8)], [('glass', 8)]),
        ('lanternes', 'Lanternes de marée', '', 12, [('iron_nugget', 16), ('torch', 4)], [('lantern', 4)]),
        ('longuevue', 'Longue-vue de saison', '', 16, [('amethyst_shard', 4), ('copper_ingot', 2)], [('spyglass', 1)]),
    ],
}

WORKSHOP_DESC = {
    'atelier_taille': 'La taille des blocs de biome, avec un meilleur rendement qu’à l’établi.',
    'maison_vocations': 'Le nécessaire pour suivre les métiers et les classes.',
    'tour_marees': 'Cartes, fanaux et instruments pour lire le monde vivant.',
}

# Pages already tied to a building keep that building. The others receive a logical one.
PAGE_LINKS = {
    'coeur': ('coeur', 1),
    'premiere_etape': ('mairie', 10),
    'eclats': ('cartographe', 1),
    'dimensions': ('relais_dimensions', 1),
    'etape_2': ('coeur', 20),
    'etape_3': ('coeur', 30),
    'etape_4': ('coeur', 40),
    'etape_5': ('coeur', 50),
    'etape_6': ('coeur', 60),
    'etape_7': ('coeur', 70),
    'etape_8': ('coeur', 80),
    'etape_9': ('coeur', 90),
    'etape_10': ('coeur', 100),
    'fin': ('coeur', 100),
    'fin_secrete': ('musee', 20),
    'blocs_biomes': ('atelier_taille', 1),
    'chronique_avant': ('bibliotheque', 1),
    'chronique_fracture': ('bibliotheque', 1),
    'chronique_factions': ('bibliotheque', 3),
    'chronique_gardiens': ('bibliotheque', 6),
    'chronique_arcanes': ('bibliotheque', 10),
    'chronique_coeur': ('bibliotheque', 15),
    'monde_vivant': ('tour_marees', 1),
    'epilogue': ('coeur', 100),
    'vocations': ('maison_vocations', 1),
}

STATION = {}


def buildings():
    for i, (b, name, mairie, extra, icon, desc, P, wood, st, back, left, right) in enumerate(BUILDINGS):
        size, levels, station = plans.generic(P, wood, st, back, left, right)
        size, more = tiers.extend(levels[-1], size, P, *ext.GENERIC)
        STATION[b] = station
        out = []
        for n, blocks in enumerate(levels + more, 1):
            write_nbt(f'{b}/niveau_{n}', blocks, size)
            lv = {'level': n, 'schematic': tb(f'{b}/niveau_{n}')}
            if n == 1:
                lv['unlock'] = {'type': 'quest'}
                lv['requires'] = [need('mairie', mairie)]
                lv['cost'] = c(('iron_ingot', 8), extra)
            else:
                lv['requires'] = [need('mairie', tiers.spread(mairie, 1, n))]
                lv['cost'] = list(COSTS[n] if n <= 5 else tiers.cost(n))
                if n == 12:
                    lv['cost'] += c(('plan_ancien', 1))
                if n == 20:
                    lv['cost'] += c(('cle_architecte', 1))
            out.append(lv)
        wr(f'building/{b}', {'name': key(f'building.terres_brisees.{b}', name),
                             'description': key(f'building.terres_brisees.{b}.description', desc),
                             'footprint': list(size), 'order': 29 + i, 'max_level': tiers.MAX, 'levels': out})
        title, text, objectives, gift = UNLOCKS[b]
        ext.quest(b, title, text, 800 + i, [need('mairie', mairie)], objectives,
                  [{'type': 'unlock_schematic', 'building': tb(b), 'level': 1}, gift])
        ext.quest(f'{b}_10', f'{name} : le dixième palier', f'Amenez le bâtiment {name} au niveau 10.', 810 + 2 * i,
                  [need(b, 5)], [{'type': 'build', 'building': tb(b), 'level': 10}],
                  [ext.reward('denier', 64), ext.reward('diamond', 3)], auto_start=True)
        ext.quest(f'{b}_20', f'{name} : le couronnement', f'Achevez le bâtiment {name} au niveau 20.', 811 + 2 * i,
                  [need(b, 10)], [{'type': 'build', 'building': tb(b), 'level': 20}],
                  [ext.reward('denier', 128), ext.reward('netherite_scrap', 2)], auto_start=True)
        ext.achievement(f'monument_{b}_20', f'{name} niveau 20', f'Amenez le bâtiment {name} au niveau 20.',
                        'monument', icon, 'building', tb(b), 20, 'challenge')
        ext.page(f'batiment_{b}', 92 + i, name,
                 desc + '\n\nSes services s’ouvrent depuis les Ateliers ou par un clic droit sur son poste de travail.',
                 requires=need(b, 1))


def workshops():
    icons = {b[0]: b[4] for b in BUILDINGS}
    for i, (b, services) in enumerate(SERVICES.items()):
        out = []
        for sid, name, desc, level, cost, output in services:
            k = f'workshop.terres_brisees.{b}.{sid}'
            s = {'id': sid, 'type': 'craft', 'name': key(k, name), 'level': level,
                 'cost': [{'item': item if ':' in item else f'minecraft:{item}', 'count': n} for item, n in cost],
                 'output': [{'item': item if ':' in item else f'minecraft:{item}', 'count': n} for item, n in output]}
            if desc:
                s['description'] = key(k + '.desc', desc)
            out.append(s)
        wr(f'workshop/{b}', {'building': tb(b), 'description': key(f'workshop.terres_brisees.{b}', WORKSHOP_DESC[b]),
                             'icon': icons[b], 'order': 40 + i, 'station': list(STATION[b]), 'services': out})


def patch_new_schematics():
    """Place biome blocks only in the new buildings, without rewriting the older plans."""
    index = 0
    for b, *_ in BUILDINGS:
        station = tuple(STATION[b])
        for n in range(1, 21):
            rel = f'{b}/niveau_{n}'
            size, blocks = read_nbt(rel)
            changed = False
            for pos, (name, props) in sorted(blocks.items(), key=lambda kv: (kv[0][1], kv[0][0], kv[0][2])):
                if pos == station or name not in REPLACE or props:
                    continue
                index += 1
                if index % 4 != 0:
                    continue
                entry = BIOMES[(index // 4) % len(BIOMES)]
                ident = entry['raw'] if (pos[0] + pos[1] + pos[2]) % 6 == 0 else entry['built']
                blocks[pos] = (f'{NS}:{ident}', ())
                changed = True
            if changed:
                write_nbt(rel, blocks, size)


def link_pages():
    for page, (building, level) in PAGE_LINKS.items():
        path = D / f'book/{page}.json'
        data = json.loads(path.read_text(encoding='utf-8'))
        data['requires'] = need(building, level)
        path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')
    key('gui.terres_brisees.page_locked', 'Cette section n’est pas encore révélée.')
    key('gui.terres_brisees.page_locked_building', 'Cette section s’ouvre quand %s atteint le niveau %s.')


def main():
    buildings()
    workshops()
    patch_new_schematics()
    link_pages()
    lang(L)


if __name__ == '__main__':
    main()
