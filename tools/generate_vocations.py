#!/usr/bin/env python3
"""Produit l'extension 1.3.0 : métiers et classes liés aux bâtiments, quatre bâtiments, ailes du musée et trophées."""
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from schematic_io import D, ROOT, lang, rd, tb, wr, write_nbt  # noqa: E402
from generate_secondary import BARREL, CHEST, COSTS, F, need  # noqa: E402
from generate_levels import pal  # noqa: E402
import extension_plans as plans  # noqa: E402
import secondary_tiers as tiers  # noqa: E402
import generate_extension as ext  # noqa: E402
import generate_extension_assets as assets  # noqa: E402

L = ext.L
key = ext.key
it, c = ext.it, ext.c
ext.ACH[0] = 200
LANG_FILE = ROOT / 'assets/terres_brisees/lang/fr_fr.json'


def reward(item, n):
    return ext.reward(item, n)


# ------------------------------------------------------------------ trophies

# creature: (french name with article, head colour, detail colour, head shape)
TROPHIES = {
    'zombie': ('de zombie', 0x4E8A4E, 0x1E2A1E, 'square'), 'skeleton': ('de squelette', 0xC8C8C0, 0x303030, 'square'),
    'spider': ('d’araignée', 0x3A3030, 0xC02020, 'wide'), 'creeper': ('de creeper', 0x50B040, 0x102010, 'square'),
    'enderman': ('d’enderman', 0x1A1420, 0xD070F0, 'square'), 'witch': ('de sorcière', 0x6A3A8A, 0x50A050, 'tall'),
    'slime': ('de slime', 0x78C860, 0x2E5A28, 'square'), 'phantom': ('de phantom', 0x4A5A9A, 0x80F080, 'wide'),
    'drowned': ('de noyé', 0x4A9A94, 0x70F0E0, 'square'), 'guardian': ('de gardien', 0x5A8A80, 0xE08030, 'round'),
    'squid': ('de calmar', 0x2E4A6A, 0x0E1A2A, 'tall'), 'glow_squid': ('de calmar luisant', 0x30B0A0, 0xE0FFF0, 'tall'),
    'pillager': ('de pillard', 0x8A9090, 0x3A2A20, 'tall'), 'vindicator': ('de vindicateur', 0x7A8280, 0x30A060, 'tall'),
    'evoker': ('d’évocateur', 0x9A9CA0, 0xE0C040, 'tall'), 'ravager': ('de ravageur', 0x6A625A, 0xE0D8C8, 'wide'),
    'blaze': ('de blaze', 0xF0B020, 0x503000, 'round'), 'ghast': ('de ghast', 0xE8E8E8, 0x606060, 'square'),
    'magma_cube': ('de cube de magma', 0x6A1E10, 0xF0A020, 'square'), 'hoglin': ('de hoglin', 0xB06A58, 0xE8D8B0, 'wide'),
    'wither_skeleton': ('de wither squelette', 0x34343A, 0x909098, 'square'), 'warden': ('de warden', 0x0E3A44, 0x30E0E0, 'wide'),
    'breeze': ('de breeze', 0x90A8E0, 0x304080, 'round'), 'piglin_brute': ('de brute piglin', 0xD09070, 0x604020, 'wide'),
    'shulker': ('de shulker', 0x9870A0, 0xF0E090, 'round'), 'elder_guardian': ('d’ancien gardien', 0xC8C0A8, 0xA040C0, 'round'),
    'loup_des_brumes': ('du loup des brumes', 0xA8B8C8, 0x3060A0, 'wide'),
    'colosse_des_moissons': ('du colosse des moissons', 0xC89830, 0x503010, 'square'),
    'forgeron_dechu': ('du forgeron déchu', 0x50505A, 0xF06010, 'square'),
    'spectre_des_cartes': ('du spectre des cartes', 0x60D0B0, 0xF0F0C0, 'tall'),
}
BOSS_TROPHIES = ['loup_des_brumes', 'colosse_des_moissons', 'forgeron_dechu', 'spectre_des_cartes']
ext.OWN |= {f'trophee_{m}' for m in TROPHIES}

HEADS = {
    'square': ['.oooooooo.', '.oaaaaaao.', '.oaaaaaao.', '.oaeaaeao.', '.oaeaaeao.', '.oaaeeaao.', '.oaaaaaao.', '.oooooooo.'],
    'wide': ['oo......oo', 'oaooooooao', 'oaaaaaaaao', 'oaeeaaeeao', 'oaaaaaaaao', 'oaaeeeeaao', '.oaaaaaao.', '..oooooo..'],
    'tall': ['..oooooo..', '.oaaaaaao.', '.oaaaaaao.', '.oeeaaeeo.', '.oaaaaaao.', '.oaaeeaao.', '..oaeeao..', '..oooooo..'],
    'round': ['...oooo...', '.ooaaaaoo.', '.oaaaaaao.', 'oaaeaaeaao', 'oaaaaaaaao', '.oaaeeaao.', '.ooaaaaoo.', '...oooo...'],
}


def trophy_texture(colour, detail, shape):
    """A wooden shield plaque carrying the creature's head."""
    wood, edge, light = assets.rgb(0x8A5A2E), assets.rgb(0x3E2612), assets.rgb(0xB07A44)
    empty = (0, 0, 0, 0)
    px = [empty] * 256
    rows = {1: (2, 13), 2: (1, 14), 3: (1, 14), 4: (1, 14), 5: (1, 14), 6: (1, 14), 7: (1, 14), 8: (1, 14), 9: (1, 14),
            10: (1, 14), 11: (2, 13), 12: (3, 12), 13: (4, 11), 14: (6, 9)}
    for y, (a, b) in rows.items():
        for x in range(a, b + 1):
            border = x in (a, b) or y in (1, 14) or (y >= 11 and not rows[y + 1][0] <= x <= rows[y + 1][1])
            px[y * 16 + x] = edge if border else light if y == 2 else wood
    pal_ = {'o': assets.rgb(assets.shade(colour, 0.45)), 'a': assets.rgb(colour), 'e': assets.rgb(detail)}
    for dy, row in enumerate(HEADS[shape]):
        for dx, ch in enumerate(row):
            if ch in pal_:
                px[(dy + 3) * 16 + dx + 3] = pal_[ch]
    return px


def trophies():
    for mob, (name, colour, detail, shape) in TROPHIES.items():
        item = f'trophee_{mob}'
        assets.item(item, trophy_texture(colour, detail, shape))
        key(f'item.terres_brisees.{item}', f'Trophée {name}')
        key(f'tooltip.terres_brisees.{item}', 'Victoire sur un boss optionnel.' if mob in BOSS_TROPHIES else
            f'Laissé parfois par la créature quand vous la vainquez. Le rang de Chasseur augmente les chances.')


# ------------------------------------------------------------------ buildings

BUILDINGS = [
    # id, name, mairie, level 1 cost, icon, description, palette, wood, station, back, left, right
    ('scierie', 'Scierie', 2, ('oak_log', 32), 'iron_axe', 'L’atelier du bois : grumes débitées, pousses et charbon de bois.',
     pal('oak_planks', 'oak_log', 'stripped_oak_log', 'spruce_planks', 'spruce_planks', 'spruce_stairs', 'hay_block'), 'oak', F('stonecutter'),
     ['oak_log', BARREL, 'oak_log', 'crafting_table'], ['oak_log', 'oak_log'], [BARREL, 'oak_log']),
    ('mine', 'Galerie des mineurs', 3, ('cobblestone', 48), 'iron_pickaxe', 'La cabane d’entrée de la galerie : torches, rails et minerais.',
     pal('cobblestone', 'spruce_log', 'stone_bricks', 'stone_bricks', 'deepslate_bricks', 'deepslate_brick_stairs', 'iron_block'), 'spruce',
     F('blast_furnace'), ['coal_block', BARREL, CHEST, 'crafting_table'], [BARREL, 'cobblestone'], [CHEST, 'coal_block']),
    ('cabane_peche', 'Cabane de pêche', 4, ('oak_planks', 48), 'fishing_rod', 'Cannes, appâts et fumage du poisson, les pieds au sec.',
     pal('spruce_planks', 'stripped_spruce_log', 'oak_planks', 'spruce_planks', 'dark_prismarine', 'dark_prismarine_stairs', 'sea_lantern'),
     'spruce', 'barrel', [BARREL, 'barrel', F('smoker'), 'crafting_table'], [BARREL, 'barrel'], [BARREL, 'composter']),
    ('pavillon_chasse', 'Pavillon de chasse', 5, ('leather', 8), 'bow', 'Le repaire des chasseurs : flèches, arcs et préparation des trophées.',
     pal('dark_oak_planks', 'dark_oak_log', 'stripped_dark_oak_log', 'dark_oak_planks', 'spruce_planks', 'spruce_stairs', 'hay_block'),
     'dark_oak', 'fletching_table', ['target', BARREL, CHEST, 'target'], ['hay_block', 'target'], [BARREL, 'hay_block']),
]
BNAME = {b[0]: b[1] for b in BUILDINGS}
STATION = {}

UNLOCKS = {
    'scierie': ('Le premier trait de scie', 'Rassemblez de quoi monter une scierie au village.',
                [ext.objective('collect', 'oak_log', 32), ext.objective('collect', 'stone', 8)], reward('iron_axe', 1)),
    'mine': ('Sous la colline', 'Préparez l’entrée d’une galerie pour les mineurs.',
             [ext.objective('collect', 'cobblestone', 64), ext.objective('collect', 'coal', 16)], reward('torch', 32)),
    'cabane_peche': ('Les pieds dans l’eau', 'Réunissez de quoi bâtir une cabane de pêche.',
                     [ext.objective('collect', 'oak_planks', 32), ext.objective('collect', 'string', 6)], reward('fishing_rod', 1)),
    'pavillon_chasse': ('Sur la piste', 'Débarrassez les abords du village et rapportez du cuir.',
                        [ext.objective('kill', 'zombie', 5), ext.objective('collect', 'leather', 6)], reward('arrow', 32)),
}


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
                             'footprint': list(size), 'order': 25 + i, 'max_level': tiers.MAX, 'levels': out})
        title, text, objectives, gift = UNLOCKS[b]
        ext.quest(b, title, text, 750 + i, [need('mairie', mairie)], objectives,
                  [{'type': 'unlock_schematic', 'building': tb(b), 'level': 1}, gift])
        ext.quest(f'{b}_10', f'{name} : le dixième palier', f'Amenez le bâtiment {name} au niveau 10.', 760 + 2 * i, [need(b, 5)],
                  [{'type': 'build', 'building': tb(b), 'level': 10}], [reward('denier', 64), reward('diamond', 3)], auto_start=True)
        ext.quest(f'{b}_20', f'{name} : le couronnement', f'Achevez le bâtiment {name} au niveau 20.', 761 + 2 * i, [need(b, 10)],
                  [{'type': 'build', 'building': tb(b), 'level': 20}], [reward('denier', 128), reward('netherite_scrap', 2)],
                  auto_start=True)
        ext.achievement(f'monument_{b}_20', f'{name} niveau 20', f'Amenez le bâtiment {name} au niveau 20.', 'monument', icon, 'building',
                        tb(b), 20, 'challenge')
        ext.page(f'batiment_{b}', 80 + i, name, desc + '\n\nSes services s’ouvrent depuis les Ateliers ou par un clic droit sur son poste '
                 'de travail.', requires=need(b, 1))


# ------------------------------------------------------------------ workshops

# building: [(service id, name, description, level, cost, output)]
SERVICES = {
    'scierie': [
        ('planches', 'Débiter des planches', 'Plus de planches par bûche.', 1, [('oak_log', 16)], [('oak_planks', 80)]),
        ('batons', 'Tailler des bâtons', '', 1, [('oak_planks', 16)], [('stick', 40)]),
        ('pousses', 'Préparer des pousses de chêne', '', 3, [('stick', 8), ('denier', 2)], [('oak_sapling', 6)]),
        ('bouleau', 'Préparer des pousses de bouleau', '', 6, [('stick', 8), ('denier', 3)], [('birch_sapling', 6)]),
        ('charbon', 'Charbon de bois', 'Sans four ni combustible.', 8, [('oak_log', 16)], [('charcoal', 20)]),
        ('etageres', 'Monter des bibliothèques', '', 12, [('oak_planks', 36), ('book', 9)], [('bookshelf', 8)]),
        ('sapins', 'Pousses de sapin et de cerisier', '', 16, [('stick', 16), ('denier', 6)], [('spruce_sapling', 6), ('cherry_sapling', 2)]),
    ],
    'mine': [
        ('torches', 'Lot de torches', '', 1, [('coal', 8), ('stick', 8)], [('torch', 48)]),
        ('cuivre', 'Affiner le cuivre', 'Meilleur rendement que le four.', 3, [('raw_copper', 16), ('coal', 2)], [('copper_ingot', 22)]),
        ('rails', 'Poser des rails', '', 5, [('iron_ingot', 6), ('stick', 1)], [('rail', 24)]),
        ('lanternes', 'Lanternes de galerie', '', 8, [('iron_nugget', 32), ('torch', 8)], [('lantern', 10)]),
        ('lapis', 'Trier le lapis', '', 11, [('cobblestone', 64), ('denier', 6)], [('lapis_lazuli', 8)]),
        ('tnt', 'Charges de mine', '', 14, [('gunpowder', 20), ('sand', 16)], [('tnt', 5)]),
        ('diamant', 'Passer les déblais au tamis', '', 18, [('cobblestone', 192), ('denier', 24)], [('diamond', 1)]),
    ],
    'cabane_peche': [
        ('canne', 'Monter une canne', '', 1, [('stick', 3), ('string', 2)], [('fishing_rod', 1)]),
        ('fumage_morue', 'Fumer la morue', '', 1, [('cod', 8), ('charcoal', 1)], [('cooked_cod', 10)]),
        ('fumage_saumon', 'Fumer le saumon', '', 4, [('salmon', 8), ('charcoal', 1)], [('cooked_salmon', 10)]),
        ('encre', 'Encre et papier huilé', '', 7, [('cod', 6), ('salmon', 2)], [('ink_sac', 4)]),
        ('etiquette', 'Étiquettes', '', 10, [('paper', 4), ('string', 4), ('denier', 8)], [('name_tag', 1)]),
        ('nautile', 'Draguer un nautile', '', 14, [('cod', 24), ('denier', 24)], [('nautilus_shell', 1)]),
    ],
    'pavillon_chasse': [
        ('fleches', 'Empenner des flèches', '', 1, [('flint', 8), ('stick', 8), ('feather', 8)], [('arrow', 48)]),
        ('arc', 'Bander un arc', '', 4, [('stick', 3), ('string', 3)], [('bow', 1)]),
        ('spectrales', 'Flèches spectrales', '', 8, [('arrow', 16), ('glowstone_dust', 8)], [('spectral_arrow', 16)]),
    ],
}
# Common trophies can also be prepared from the creature's remains: (creature, level, materials).
PREPARED = [('zombie', 2, [('rotten_flesh', 32)]), ('skeleton', 2, [('bone', 32)]), ('spider', 2, [('string', 24), ('spider_eye', 6)]),
            ('creeper', 2, [('gunpowder', 24)]), ('slime', 6, [('slime_ball', 24)]), ('enderman', 6, [('ender_pearl', 12)]),
            ('witch', 9, [('glowstone_dust', 16), ('redstone', 16), ('sugar', 16)]), ('phantom', 9, [('phantom_membrane', 8)]),
            ('drowned', 9, [('copper_ingot', 24), ('rotten_flesh', 16)]), ('squid', 9, [('ink_sac', 16)]),
            ('glow_squid', 12, [('glow_ink_sac', 16)]), ('guardian', 12, [('prismarine_shard', 24)]), ('blaze', 15, [('blaze_rod', 12)]),
            ('magma_cube', 15, [('magma_cream', 16)]), ('ghast', 17, [('ghast_tear', 4)])]
ICONS = {'scierie': 'iron_axe', 'mine': 'iron_pickaxe', 'cabane_peche': 'fishing_rod', 'pavillon_chasse': 'bow'}
WORKSHOP_DESC = {
    'scierie': 'Les scieurs débitent le bois bien mieux qu’à l’établi.',
    'mine': 'Les mineurs échangent leur savoir-faire contre vos matériaux.',
    'cabane_peche': 'Le matériel du pêcheur et le fumoir au bord de l’eau.',
    'pavillon_chasse': 'Flèches, arcs, et préparation des trophées pour le musée.',
}


def workshops():
    for i, (b, services) in enumerate(SERVICES.items()):
        out = []
        services = list(services)
        if b == 'pavillon_chasse':
            for mob, level, materials in PREPARED:
                services.append((f'trophee_{mob}', f'Préparer : Trophée {TROPHIES[mob][0]}', '', level, materials + [('denier', 6)],
                                 [(f'trophee_{mob}', 1)]))
        for sid, name, desc, level, cost, output in services:
            k = f'workshop.terres_brisees.{b}.{sid}'
            s = {'id': sid, 'type': 'craft', 'name': key(k, name), 'level': level, 'cost': c(*cost), 'output': c(*output)}
            if desc:
                s['description'] = key(k + '.desc', desc)
            out.append(s)
        wr(f'workshop/{b}', {'building': tb(b), 'description': key(f'workshop.terres_brisees.{b}', WORKSHOP_DESC[b]),
                             'icon': it(ICONS[b]), 'order': 30 + i, 'station': list(STATION[b]), 'services': out})


# ------------------------------------------------------------------ vocations

XP = [0, 50, 150, 350, 700, 1200, 2000, 3200]
# Level of the linked building that each rank asks for.
GATES = [0, 0, 0, 1, 4, 8, 14, 20]


def goal(kind, target, n):
    return {'type': kind, 'entity' if kind == 'kill' else 'item': it(target), 'count': n}


def quest_of(goals, rewards):
    return {'objectives': [goal(*g) for g in goals], 'reward': c(*rewards)}


PROFESSIONS = {
    'mineur': ('mine', 'Pierre et minerais. Chaque rang donne une chance de récolte en double.',
               [('collect', 'cobblestone', 64), ('collect', 'coal', 24)], [('iron_pickaxe', 1), ('torch', 32)]),
    'bucheron': ('scierie', 'Troncs abattus. Chaque rang donne une chance de récolte en double.',
                 [('collect', 'oak_log', 48), ('collect', 'apple', 2)], [('iron_axe', 1)]),
    'fermier': ('ferme', 'Récoltes mûres. Chaque rang donne une chance de récolte en double.',
                [('collect', 'wheat', 32), ('collect', 'carrot', 16)], [('iron_hoe', 1), ('bone_meal', 16)]),
    'chasseur': ('pavillon_chasse', 'Créatures vaincues. Butin doublé parfois, et plus de trophées.',
                 [('kill', 'zombie', 8), ('kill', 'skeleton', 5), ('collect', 'leather', 8)], [('bow', 1), ('arrow', 32)]),
    'pecheur': ('cabane_peche', 'Prises à la canne. Chaque rang donne une chance de prise en double.',
                [('collect', 'cod', 12), ('collect', 'salmon', 4)], [('fishing_rod', 1), ('bread', 8)]),
    'forgeron': ('forge', 'Fonte et forge. Chaque rang donne une chance de lingot en plus.',
                 [('collect', 'iron_ingot', 24), ('collect', 'coal', 16)], [('anvil', 1)]),
}

# id: (name, icon, order, building, bonus kind, description, bonuses, effects per rank, sources, quest goals, quest reward, rank rewards)
ARCANE = [tb(i) for i in ['baguette_lumiere', 'orbe_rappel', 'sceptre_bond', 'talisman_garde', 'grimoire_tempete']]
DRINKS = ['minecraft:potion'] + [tb(i) for i in ['remede', 'grand_remede', 'antidote', 'antidote_majeur', 'infusion_feu', 'infusion_eau',
                                                  'infusion_terre', 'infusion_air']]


def source(kind, xp, targets=()):
    s = {'type': kind, 'xp': xp}
    if targets:
        s['targets'] = list(targets)
    return s


CLASSES = {
    'guerrier': ('Guerrier', 'iron_sword', 20, 'caserne', 'melee', 'Créatures vaincues au corps à corps. Frappe plus fort.',
                 [0, .05, .08, .10, .12, .15, .18, .22], {5: ('health_boost', 0), 8: ('health_boost', 1)},
                 [source('melee_kill', 4)],
                 [('kill', 'zombie', 10), ('kill', 'spider', 5), ('collect', 'iron_ingot', 16)], [('iron_sword', 1), ('shield', 1)],
                 [('cooked_beef', 16), ('iron_ingot', 8), ('golden_apple', 2), ('cooked_beef', 32), ('diamond', 2), ('golden_apple', 4),
                  ('diamond', 5)]),
    'rodeur': ('Rôdeur', 'bow', 21, 'cartographe', 'ranged', 'Créatures vaincues à distance. Les projectiles font plus de dégâts.',
               [0, .06, .10, .12, .15, .18, .22, .28], {4: ('jump_boost', 0), 8: ('night_vision', 0)},
               [source('ranged_kill', 5)],
               [('kill', 'skeleton', 8), ('collect', 'arrow', 32), ('collect', 'feather', 16)], [('bow', 1), ('arrow', 64)],
               [('arrow', 32), ('arrow', 48), ('golden_carrot', 8), ('spectral_arrow', 32), ('diamond', 2), ('arrow', 64), ('diamond', 5)]),
    'gardien': ('Gardien', 'shield', 22, 'bastion_gardiens', 'guard', 'Coups bloqués au bouclier. Les blessures sont réduites.',
                [0, .03, .05, .07, .09, .11, .13, .16], {8: ('resistance', 0)},
                [source('shield', 3), source('shield_kill', 4)],
                [('kill', 'zombie', 10), ('kill', 'creeper', 4), ('collect', 'iron_ingot', 16)], [('shield', 1), ('iron_chestplate', 1)],
                [('bread', 16), ('iron_ingot', 8), ('golden_apple', 2), ('shield', 1), ('diamond', 2), ('golden_apple', 4), ('diamond', 5)]),
    'arcaniste': ('Arcaniste', 'enchanted_book', 23, 'ecole_des_arcanes', 'arcane',
                  'Enchantements, objets magiques, créatures étranges. La magie frappe plus fort.',
                  [0, .08, .12, .16, .20, .25, .30, .40], {4: ('luck', 0), 7: ('luck', 1)},
                  [source('enchant', 15), source('kill', 6, ['minecraft:witch', 'minecraft:evoker', 'minecraft:vex', 'minecraft:enderman',
                                                             'minecraft:blaze', 'minecraft:breeze']),
                   source('arcane_kill', 4), source('use_item', 5, ARCANE)],
                  [('kill', 'enderman', 3), ('collect', 'book', 8), ('collect', 'lapis_lazuli', 24)], [('experience_bottle', 16)],
                  [('lapis_lazuli', 16), ('experience_bottle', 8), ('experience_bottle', 16), ('lapis_lazuli', 32), ('diamond', 2),
                   ('experience_bottle', 32), ('diamond', 5)]),
    'soigneur': ('Soigneur', 'glistering_melon_slice', 24, 'alchimiste', 'healing',
                 'Potions brassées, remèdes et potions bus. Les soins reçus sont renforcés.',
                 [0, .10, .15, .20, .25, .30, .40, .50], {8: ('regeneration', 0)},
                 [source('brew', 8), source('drink', 4, DRINKS)],
                 [('collect', 'glass_bottle', 8), ('collect', 'spider_eye', 6), ('collect', 'golden_carrot', 4)], [('brewing_stand', 1)],
                 [('glass_bottle', 8), ('spider_eye', 4), ('golden_carrot', 8), ('glistering_melon_slice', 8), ('diamond', 2),
                  ('golden_apple', 4), ('diamond', 5)]),
    'dompteur': ('Dompteur', 'lead', 25, 'menagerie', 'familiar',
                 'Élevage, apprivoisement et combats aux côtés d’un familier. Le familier progresse plus vite.',
                 [0, .10, .15, .20, .25, .30, .40, .50], {8: ('hero_of_the_village', 0)},
                 [source('breed', 6), source('tame', 20), source('familiar_kill', 3)],
                 [('kill', 'zombie', 5), ('collect', 'bone', 16), ('collect', 'wheat', 24)], [('lead', 2), ('name_tag', 1)],
                 [('bone', 16), ('lead', 2), ('name_tag', 1), ('golden_carrot', 8), ('diamond', 2), ('golden_carrot', 16), ('diamond', 5)]),
}


def vocations():
    for pid, (building, desc, goals, gift) in PROFESSIONS.items():
        d = rd(f'profession/{pid}')
        d.pop('requires', None)
        d['building'] = tb(building)
        d['bonus'] = 'drops'
        for i, lv in enumerate(d['levels']):
            if GATES[i]:
                lv['building'] = GATES[i]
            else:
                lv.pop('building', None)
        d['quest'] = quest_of(goals, gift)
        wr(f'profession/{pid}', d)
        key(f'activity.terres_brisees.profession.{pid}.desc', desc)
    for cid, (name, icon, order, building, kind, desc, bonus, effects, sources, goals, gift, rank_rewards) in CLASSES.items():
        levels = []
        effect = None
        for i, xp in enumerate(XP):
            lv = {'xp': xp, 'bonus': bonus[i]}
            effect = effects.get(i + 1, effect)
            if effect:
                lv['effect'], lv['amplifier'] = f'minecraft:{effect[0]}', effect[1]
            if i:
                lv['reward'] = c(rank_rewards[i - 1])
            if GATES[i]:
                lv['building'] = GATES[i]
            levels.append(lv)
        wr(f'classe/{cid}', {'name': key(f'activity.terres_brisees.classe.{cid}', name),
                             'description': key(f'activity.terres_brisees.classe.{cid}.desc', desc), 'icon': it(icon), 'order': order,
                             'building': tb(building), 'bonus': kind, 'sources': sources, 'levels': levels,
                             'quest': quest_of(goals, gift)})


# ------------------------------------------------------------------ museum wings

def armor(material):
    return [f'{material}_{p}' for p in ['helmet', 'chestplate', 'leggings', 'boots']]


def heads(*mobs):
    return [f'trophee_{m}' for m in mobs]


# wing number: (id, name, icon, description, entries)
WINGS = [
    ('pionniers', 'Armurerie des pionniers', 'leather_chestplate', 'La première tenue des habitants : le cuir.', armor('leather')),
    ('chasse_commune', 'Trophées de chasse', 'trophee_zombie', 'Les créatures qui rôdent autour du village.',
     heads('zombie', 'skeleton', 'spider', 'creeper')),
    ('cuivre', 'Armurerie de cuivre', 'copper_chestplate', 'L’âge du cuivre.', armor('copper')),
    ('nuit', 'Trophées de la nuit', 'trophee_enderman', 'Les visiteurs des nuits sans sommeil.', heads('enderman', 'witch', 'slime', 'phantom')),
    ('fer', 'Armurerie de fer', 'iron_chestplate', 'La garde du village.', armor('iron')),
    ('poteries', 'Salle des tessons', 'archer_pottery_sherd', 'Des tessons retrouvés sous le sable et le gravier.',
     [f'{s}_pottery_sherd' for s in ['angler', 'archer', 'arms_up', 'miner', 'prize', 'heart']]),
    ('eaux', 'Trophées des eaux', 'trophee_guardian', 'Ce que l’on affronte sous la surface.', heads('drowned', 'guardian', 'squid', 'glow_squid')),
    ('mailles', 'Armurerie de mailles', 'chainmail_chestplate', 'Les cottes rapportées des coffres et des marchands.', armor('chainmail')),
    ('musique', 'Salon de musique', 'music_disc_cat', 'Les disques retrouvés.',
     [f'music_disc_{d}' for d in ['13', 'cat', 'blocks', 'chirp', 'far', 'mall', 'pigstep']]),
    ('pillards', 'Trophées des pillards', 'trophee_pillager', 'Les bannières noires et leurs maîtres.',
     heads('pillager', 'vindicator', 'evoker', 'ravager')),
    ('or', 'Armurerie d’or', 'golden_chestplate', 'L’apparat.', armor('golden')),
    ('montures', 'Écuries', 'saddle', 'La selle et les protections des montures.',
     ['saddle', 'leather_horse_armor', 'iron_horse_armor', 'golden_horse_armor', 'diamond_horse_armor']),
    ('nether', 'Trophées du Nether', 'trophee_blaze', 'Les créatures des profondeurs brûlantes.',
     heads('blaze', 'ghast', 'magma_cube', 'hoglin', 'wither_skeleton')),
    ('diamant', 'Armurerie de diamant', 'diamond_chestplate', 'La tenue des grands explorateurs.', armor('diamond')),
    ('gabarits', 'Ornements de forge', 'sentry_armor_trim_smithing_template', 'Les gabarits des anciens forgerons.',
     [f'{t}_armor_trim_smithing_template' for t in ['coast', 'dune', 'eye', 'sentry', 'snout', 'wild']]),
    ('profondeurs', 'Grands trophées', 'trophee_warden', 'Les adversaires les plus redoutés.',
     heads('warden', 'breeze', 'piglin_brute', 'shulker', 'elder_guardian')),
    ('abysses', 'Équipements légendaires', 'trident', 'Des pièces que peu de voyageurs rapportent.',
     ['turtle_helmet', 'elytra', 'shield', 'trident']),
    ('tetes', 'Galerie des têtes', 'dragon_head', 'Une collection qui impose le silence.',
     ['skeleton_skull', 'zombie_head', 'creeper_head', 'piglin_head', 'wither_skeleton_skull', 'dragon_head']),
    ('netherite', 'Armurerie de netherite', 'netherite_chestplate', 'Le sommet de la forge.', armor('netherite')),
    ('honneur', 'Salle d’honneur', 'nether_star', 'Les victoires dont le village se souviendra.',
     heads(*BOSS_TROPHIES) + ['nether_star', 'dragon_egg', 'heavy_core']),
]


def museum():
    assert len(WINGS) == 20
    for n, (wid, name, icon, desc, entries) in enumerate(WINGS, 1):
        out = []
        for e in entries:
            entry = {'id': e, 'item': it(e)}
            if e.startswith('trophee_'):
                entry['hint'] = f'tooltip.terres_brisees.{e}'
            out.append(entry)
        wr(f'collection/aile_{n:02d}_{wid}', {'name': key(f'collection.terres_brisees.aile_{wid}', f'Aile {n} : {name}'),
                                             'description': key(f'collection.terres_brisees.aile_{wid}.description', desc),
                                             'icon': it(icon), 'order': 10 + n, 'wing': n, 'requires': need('musee', n), 'entries': out,
                                             'reward': c(('denier', 16 + 4 * n), ('experience_bottle', 4 + n))})
    for a, title, desc, icon, count, frame in [
            ('ailes_1', 'Première aile', 'Complétez une aile du musée.', 'item_frame', 1, 'task'),
            ('ailes_5', 'Conservateur', 'Complétez cinq ailes du musée.', 'armor_stand', 5, 'goal'),
            ('ailes_10', 'Grand conservateur', 'Complétez dix ailes du musée.', 'trophee_zombie', 10, 'goal'),
            ('ailes_20', 'Le musée du monde', 'Complétez les vingt ailes du musée.', 'dragon_egg', 20, 'challenge')]:
        ext.achievement(a, title, desc, 'challenge', icon, 'wings', 'wings', count, frame)


# ------------------------------------------------------------------ texts

GUI = {
    'activity.section.classes': 'Classes',
    'activity.section.metiers': 'Métiers',
    'activity.section.contracts': 'Contrats',
    'activity.section.bosses': 'Boss',
    'activity.quest_running': 'Quête en cours',
    'activity.to_unlock': 'À débloquer',
    'activity.linked_building': 'Bâtiment : %s (niveau %s)',
    'activity.capped': 'Rang %s bloqué : %s niveau %s requis.',
    'activity.bonus_next_building': 'Rang %s (bâtiment niveau %s)',
    'activity.unlock_quest': 'Quête de déblocage',
    'activity.goal_kill': 'Vaincre : %s',
    'activity.goal_collect': 'Remettre : %s',
    'activity.start_quest': 'Commencer la quête',
    'activity.build_first': 'Construisez d’abord : %s',
    'activity.deliver': 'Remettre les objets',
    'activity.start_choice': 'Faire le choix de départ',
    'activity.bonus.drops': '%s %% de récolte en double',
    'activity.bonus.melee': '+%s %% de dégâts au corps à corps',
    'activity.bonus.ranged': '+%s %% de dégâts à distance',
    'activity.bonus.guard': '−%s %% de dégâts reçus',
    'activity.bonus.arcane': '+%s %% de dégâts magiques',
    'activity.bonus.healing': '+%s %% de soins reçus',
    'activity.bonus.familiar': '+%s %% d’expérience du familier',
    'start.title': 'Votre voie',
    'start.intro': 'Choisissez une classe et un métier. Les autres s’obtiennent ensuite par des quêtes.',
    'start.intro_class': 'Vos métiers sont conservés. Choisissez une classe. Les autres s’obtiennent ensuite par des quêtes.',
    'start.intro_job': 'Choisissez un métier. Les autres s’obtiennent ensuite par des quêtes.',
    'start.classe': 'Classe',
    'start.metier': 'Métier',
    'start.classe_held': 'Classes déjà acquises',
    'start.metier_held': 'Métiers déjà acquis',
    'start.confirm': 'Commencer l’aventure',
    'start.building': 'Bâtiment : %s',
    'completion.part.vocations': 'Vocations',
    'completion.gallery': 'Galerie',
    'completion.wings': 'Ailes',
    'completion.wing_locked': '%s niv. %s',
}
MSG = {
    'choice_incomplete': 'Choisissez une classe et un métier.',
    'chosen': 'Votre voie : %s. Les autres classes et métiers se débloquent par des quêtes, dans le livre.',
    'building': 'Il faut d’abord construire : %s (niveau %s).',
    'quest_started': 'Quête de vocation commencée : %s.',
    'nothing_to_deliver': 'Vous n’avez rien à remettre pour cette quête.',
    'unlocked': 'Nouvelle vocation débloquée : %s !',
    'level': '%s passe au rang %s : %s.',
    'capped': '%s attend le rang %s : améliorez %s au niveau %s.',
    'quest_progress': 'Quête %s : %s / %s',
}
REMOVED = ['gui.terres_brisees.activity.section.professions', 'gui.terres_brisees.activity.level_active',
           'gui.terres_brisees.activity.profession_active', 'gui.terres_brisees.activity.choose', 'gui.terres_brisees.activity.switch',
           'gui.terres_brisees.activity.bonus_drop', 'message.terres_brisees.activity.profession_chosen',
           'message.terres_brisees.activity.profession_level']


def texts():
    for k, v in GUI.items():
        key(f'gui.terres_brisees.{k}', v)
    for k, v in MSG.items():
        key(f'message.terres_brisees.vocation.{k}', v)
    ext.page('vocations', 90, 'Métiers et classes',
             'Au début, vous choisissez une classe et un métier. Les dix autres s’obtiennent par des quêtes : construisez le bâtiment lié, puis '
             'lancez la quête dans Activités.\n\nVous pouvez tous les cumuler. Les trois premiers rangs sont libres ; les suivants demandent '
             'un bâtiment plus avancé.', requires=need('maison_vocations', 1))
    ext.page('ailes_musee', 91, 'Les ailes du musée',
             'Chaque amélioration du musée ouvre une nouvelle aile : armures, trophées de chasse, poteries, disques et bien d’autres.\n\n'
             'Les dons se font dans Complétion, onglet Musée, rubrique Ailes. Un objet enchanté, renommé ou porté n’est jamais pris.',
             requires=need('musee', 1))


def remove_lang():
    for name in ('fr_fr', 'en_us'):
        f = ROOT / f'assets/terres_brisees/lang/{name}.json'
        d = json.loads(f.read_text(encoding='utf-8'))
        for k in REMOVED:
            d.pop(k, None)
        f.write_text(json.dumps(d, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')


def main():
    trophies()
    buildings()
    workshops()
    vocations()
    museum()
    texts()
    lang(L)
    remove_lang()


if __name__ == '__main__':
    main()
