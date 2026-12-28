"""Quêtes des paliers 11 à 100 du Cœur du monde. Aucune ne demande d'éclat."""
import generate_quests
from schematic_io import lang, mc, tb, wr

BIOMES = {
    'is_forest': 'Forêt', 'is_river': 'Rivière', 'is_beach': 'Plage', 'is_mountain': 'Montagne', 'is_taiga': 'Taïga',
    'is_savanna': 'Savane', 'is_badlands': 'Badlands', 'is_hill': 'Collines', 'is_jungle': 'Jungle', 'is_nether': 'Nether',
    'is_end': 'End', 'is_ocean': 'Océan', 'is_deep_ocean': 'Océan profond',
}
STRUCTS = {
    '#minecraft:village': 'Village', '#minecraft:mineshaft': 'Mine abandonnée', '#minecraft:ruined_portal': 'Portail en ruine',
    '#minecraft:shipwreck': 'Épave', '#minecraft:ocean_ruin': 'Ruines sous-marines', 'minecraft:pillager_outpost': 'Avant-poste de pillards',
    'minecraft:desert_pyramid': 'Pyramide du désert', 'minecraft:jungle_pyramid': 'Temple de la jungle',
    'minecraft:swamp_hut': 'Cabane de sorcière', 'minecraft:igloo': 'Igloo', 'minecraft:trail_ruins': 'Ruines de sentier',
    'minecraft:trial_chambers': 'Chambres des épreuves', 'minecraft:fortress': 'Forteresse du Nether',
    'minecraft:bastion_remnant': 'Vestiges de bastion', 'minecraft:monument': 'Monument sous-marin',
    'minecraft:stronghold': 'Fort', 'minecraft:end_city': "Cité de l'End", 'minecraft:ancient_city': 'Ancienne cité',
    'minecraft:mansion': 'Manoir des bois',
}


def item_key(i):
    blocks = {'obsidian', 'crying_obsidian', 'glowstone', 'sea_lantern', 'prismarine', 'magma_block', 'end_stone',
              'purpur_block', 'quartz_block', 'sponge', 'sculk', 'amethyst_block', 'hay_block', 'bookshelf', 'tnt', 'glass', 'kelp'}
    return ('@block.minecraft.' if i in blocks else '@item.minecraft.') + i


# Per stage: collectibles (item, count), mobs, exploration biomes, structure, finale boss.
STAGES = {
    2: dict(items=[('iron_ingot', 24), ('leather', 16), ('copper_ingot', 32), ('redstone', 24), ('bone', 24), ('honeycomb', 8)],
            mobs=['zombie', 'skeleton', 'spider', 'creeper', 'husk'], biomes=['is_hill', 'is_ocean'],
            struct='#minecraft:mineshaft', boss='witch', finale='is_badlands', gem=('diamond', 4)),
    3: dict(items=[('gold_ingot', 16), ('lapis_lazuli', 24), ('amethyst_shard', 24), ('slime_ball', 12), ('gunpowder', 24), ('obsidian', 12)],
            mobs=['drowned', 'cave_spider', 'stray', 'slime', 'zombie'], biomes=['is_jungle', 'is_badlands'],
            struct='#minecraft:ruined_portal', boss='ravager', finale='is_jungle', gem=('diamond', 5)),
    4: dict(items=[('emerald', 8), ('gold_ingot', 24), ('rabbit_hide', 8), ('green_dye', 16), ('blaze_powder', 8), ('quartz', 24)],
            mobs=['pillager', 'vindicator', 'husk', 'magma_cube', 'piglin'], biomes=['is_nether', 'is_savanna'],
            struct='minecraft:desert_pyramid', boss='hoglin', finale='is_nether', gem=('diamond', 6)),
    5: dict(items=[('prismarine_shard', 24), ('prismarine_crystals', 12), ('ink_sac', 16), ('cod', 24), ('kelp', 48), ('nautilus_shell', 1)],
            mobs=['drowned', 'guardian', 'witch', 'bogged', 'zombie'], biomes=['is_deep_ocean', 'is_river'],
            struct='#minecraft:shipwreck', boss='guardian', finale='is_deep_ocean', gem=('prismarine_crystals', 32)),
    6: dict(items=[('quartz', 48), ('glowstone_dust', 32), ('nether_wart', 24), ('blaze_rod', 8), ('magma_cream', 12), ('ghast_tear', 2)],
            mobs=['blaze', 'wither_skeleton', 'ghast', 'piglin', 'zombified_piglin'], biomes=['is_nether', 'is_mountain'],
            struct='minecraft:fortress', boss='wither_skeleton', finale='is_nether', gem=('netherite_scrap', 1)),
    7: dict(items=[('crying_obsidian', 8), ('magma_block', 24), ('blaze_rod', 12), ('gold_ingot', 48), ('fire_charge', 8), ('nether_brick', 48)],
            mobs=['blaze', 'magma_cube', 'wither_skeleton', 'hoglin', 'ghast'], biomes=['is_nether', 'is_badlands'],
            struct='minecraft:bastion_remnant', boss='ghast', finale='is_nether', gem=('netherite_scrap', 2)),
    8: dict(items=[('ender_pearl', 16), ('end_stone', 48), ('chorus_fruit', 24), ('ender_eye', 8), ('purpur_block', 16), ('shulker_shell', 2)],
            mobs=['enderman', 'wither_skeleton', 'shulker', 'enderman', 'phantom'], biomes=['is_end', 'is_mountain'],
            struct='minecraft:stronghold', boss='shulker', finale='is_end', gem=('diamond', 8)),
    9: dict(items=[('emerald', 24), ('golden_carrot', 24), ('honey_bottle', 8), ('glow_berries', 24), ('amethyst_shard', 32), ('bookshelf', 8)],
            mobs=['breeze', 'witch', 'vindicator', 'pillager', 'phantom'], biomes=['is_jungle', 'is_forest'],
            struct='minecraft:trial_chambers', boss='evoker', finale='is_forest', gem=('diamond', 10)),
    10: dict(items=[('diamond', 6), ('ender_pearl', 16), ('shulker_shell', 4), ('blaze_rod', 16), ('ghast_tear', 4), ('amethyst_block', 16)],
             mobs=['enderman', 'wither_skeleton', 'blaze', 'shulker', 'breeze'], biomes=['is_end', 'is_nether'],
             struct='minecraft:end_city', boss='wither', finale='is_end', gem=('netherite_ingot', 1)),
}

FINALES = {
    2: ('La sorcière des terres arides', 'Une sorcière a dérobé les plans du sanctuaire. Retrouvez-la et reprenez-les.'),
    3: ('Le ravageur de la jungle', 'Un ravageur piétine les autels enfouis. Abattez-le avant qu’il ne détruise la suite du Cœur.'),
    4: ('Le gardien des braises', 'Le cadran solaire ne s’éveille qu’au contact des flammes du Nether.'),
    5: ('L’œil des abysses', 'Un gardien veille sur le secret des marées. Affrontez-le au fond de l’océan.'),
    6: ('Le squelette des forteresses', 'Un squelette wither garde la lentille de l’observatoire.'),
    7: ('Les larmes du Nether', 'La forge des braises réclame la défaite d’un ghast du Nether.'),
    8: ('Au-delà du portail', 'Le Cœur appelle depuis l’End. Franchissez le portail et ouvrez la voie.'),
    9: ('Le dernier évocateur', 'Un évocateur veut flétrir le jardin éternel. Arrêtez-le.'),
    10: ('Le réveil du Cœur', 'Le Cœur du monde est presque entier. Terrassez le Wither pour révéler son dernier palier.'),
}


def unlock(level):
    return {'type': 'unlock_schematic', 'building': tb('coeur'), 'level': level}


def give(item, n):
    return {'type': 'give_item', 'item': mc(item), 'count': n}


def title():
    return {'key': 'quest.terres_brisees.coeur_palier', 'args': ['${level}']}


def main(last):
    names = {f'tag.biome.minecraft.{k}': v for k, v in BIOMES.items()}
    names.update({f"structure.terres_brisees.{k.split(':')[1]}": v for k, v in STRUCTS.items()})
    names['quest.terres_brisees.coeur_ruines.description'] = \
        'Une carte ancienne désigne un lieu oublié : %1$s. Explorez-le et rapportez de quoi révéler le palier %2$s du Cœur.'
    names['quest.terres_brisees.coeur_village.description'] = \
        'Le village doit grandir avec le Cœur. Améliorez %1$s et rapportez de quoi révéler le palier %2$s.'
    from generate_levels import GATES

    for s in range(2, last // 10 + 1):
        S = STAGES[s]
        a = (s - 1) * 10 + 1
        kills = min(20, 6 + s)
        reward = give('iron_ingot' if s < 5 else 'gold_ingot', 4 + s)
        common = {'title': title(), 'category': 'main', 'order': '${level}'}
        rewards = [unlock('${level}'), reward]

        hunt = []
        for i, lv in enumerate([a, a + 1, a + 3, a + 4, a + 6, a + 7]):
            it, n = S['items'][i]
            mob = S['mobs'][i % len(S['mobs'])]
            k = 2 if mob in ('ghast', 'shulker', 'witch', 'breeze', 'vindicator', 'phantom') else kills
            hunt.append({'id': tb(f'coeur_palier_{lv}'), 'params': {
                'level': lv, 'item': mc(it), 'item_name': item_key(it), 'count': n,
                'mob': mc(mob), 'mob_name': f'@entity.minecraft.{mob}', 'kills': k}})
        wr(f'quest_template/coeur_etape_{s}', {'quest': {**common,
            'description': {'key': 'quest.terres_brisees.coeur_palier.description', 'args': ['${item_name}', '${mob_name}', '${level}']},
            'objectives': [{'type': 'collect', 'item': '${item}', 'count': '${count}'},
                           {'type': 'kill', 'entity': '${mob}', 'count': '${kills}'}],
            'rewards': rewards}, 'instances': hunt})

        it, n = S['items'][0]
        biome = S['biomes'][0]
        wr(f'quest_template/coeur_exploration_{s}', {'quest': {**common,
            'description': {'key': 'quest.terres_brisees.coeur_exploration.description', 'args': ['${biome_name}', '${level}']},
            'objectives': [{'type': 'visit_biome', 'biome': '${biome}'}, {'type': 'collect', 'item': '${item}', 'count': '${count}'}],
            'rewards': rewards}, 'instances': [{'id': tb(f'coeur_palier_{a + 2}'), 'params': {
                'level': a + 2, 'biome': f'#minecraft:{biome}', 'biome_name': f'@tag.biome.minecraft.{biome}',
                'item': mc(it), 'count': n}}]})

        it, n = S['items'][1]
        st = S['struct']
        wr(f'quest_template/coeur_ruines_{s}', {'quest': {**common,
            'description': {'key': 'quest.terres_brisees.coeur_ruines.description', 'args': ['${place}', '${level}']},
            'objectives': [{'type': 'find_structure', 'structure': '${structure}'}, {'type': 'collect', 'item': '${item}', 'count': '${count}'}],
            'rewards': rewards}, 'instances': [{'id': tb(f'coeur_palier_{a + 5}'), 'params': {
                'level': a + 5, 'structure': st, 'place': f"@structure.terres_brisees.{st.split(':')[1]}",
                'item': mc(it), 'count': n}}]})

        lv = a + 8
        options = [(b, l) for b, steps in GATES.items() for f, l in steps if f <= lv]
        # Ask for a secondary building level the town hall already requires.
        best = {}
        for b, l in options:
            best[b] = l
        b = sorted(best)[s % len(best)]
        it, n = S['items'][2]
        wr(f'quest_template/coeur_village_{s}', {'quest': {**common,
            'description': {'key': 'quest.terres_brisees.coeur_village.description', 'args': ['${bname}', '${level}']},
            'objectives': [{'type': 'build', 'building': '${building}', 'level': '${blevel}'},
                           {'type': 'collect', 'item': '${item}', 'count': '${count}'}],
            'rewards': rewards}, 'instances': [{'id': tb(f'coeur_palier_{lv}'), 'params': {
                'level': lv, 'building': tb(b), 'blevel': best[b], 'bname': f'@building.terres_brisees.{b}',
                'item': mc(it), 'count': n}}]})

        f = s * 10
        t, d = FINALES[s]
        names[f'quest.terres_brisees.coeur_palier_{f}'] = t
        names[f'quest.terres_brisees.coeur_palier_{f}.description'] = d
        page = f'etape_{s}'
        wr(f'book/{page}', {'order': 5 + s, 'title': f'book.terres_brisees.{page}.title',
                            'text': f'book.terres_brisees.{page}.text', 'locked': True})
        names[f'book.terres_brisees.{page}.title'] = f'Palier {f} du Cœur'
        names[f'book.terres_brisees.{page}.text'] = (
            'Le dernier palier du Cœur est révélé. Pour l’éveiller, réunissez un éclat de chacune des seize couleurs.'
            if f == 100 else
            f'Le palier {f} du Cœur est révélé. Chaque palier réclame davantage de cristaux du Cœur, taillés dans des éclats de n’importe quelle couleur.')
        wr(f'quest/coeur_palier_{f}', {
            'title': f'quest.terres_brisees.coeur_palier_{f}', 'description': f'quest.terres_brisees.coeur_palier_{f}.description',
            'category': 'main', 'order': f,
            'objectives': [{'type': 'visit_biome', 'biome': f"#minecraft:{S['finale']}"},
                           {'type': 'defeat_boss', 'entity': mc(S['boss']), 'count': 1},
                           {'type': 'collect', 'item': mc(S['gem'][0]), 'count': S['gem'][1]}],
            'rewards': [unlock(f), {'type': 'unlock_page', 'page': tb(page)}, give('golden_apple', 2 + s // 3)]})
    lang(names)
    generate_quests.main()
