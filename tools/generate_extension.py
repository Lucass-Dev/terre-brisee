#!/usr/bin/env python3
"""Produit l'extension 1.1.0 : onze bâtiments, leurs ateliers, objets, quêtes, pages et succès."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from schematic_io import lang, mc, rd, read_nbt, tb, wr, write_nbt  # noqa: E402
from generate_secondary import COSTS, EXISTING, need  # noqa: E402
from generate_levels import pal  # noqa: E402
from extension_plans import PALETTES, PLANS  # noqa: E402
import secondary_tiers as tiers  # noqa: E402
import generate_extension_assets as assets  # noqa: E402

L = {}
OWN = set(assets.ITEMS) | {f'graines_{c}' for c in assets.CROPS} | {'verre_eclat', 'cristal_du_coeur'}


def it(n):
    if ':' in n:
        return n
    return tb(n) if n in OWN or n.startswith(('eclat_', 'boussole_')) else mc(n)


def c(*pairs):
    return [{'item': it(i), 'count': n} for i, n in pairs]


def fx(e, s=60, a=0):
    return {'effect': mc(e), 'seconds': s, 'amplifier': a}


def key(k, v):
    L[k] = v
    return k


# ------------------------------------------------------------------ buildings

B = [
    # id, name, prerequisite, mairie base, extra cost, icon
    ('taverne', 'Taverne', ('mairie', 5), 5, ('bread', 16), 'biere_braise'),
    ('marche', 'Marché', ('mairie', 8), 8, ('emerald', 8), 'denier'),
    ('caserne', 'Caserne', ('mairie', 10), 10, ('shield', 2), 'banniere_garde'),
    ('alchimiste', 'Alchimiste', ('tour_alchimie', 1), 5, ('glass_bottle', 8), 'remede'),
    ('serre_des_cendres', 'Serre des cendres', ('ferme', 1), 10, ('glass', 32), 'ble_cendres'),
    ('laboratoire', 'Laboratoire', ('mairie', 15), 15, ('redstone', 16), 'lentille_analyse'),
    ('verrerie', 'Verrerie', ('forge', 2), 10, ('sand', 32), 'prisme'),
    ('bibliotheque', 'Bibliothèque', ('mairie', 20), 20, ('bookshelf', 8), 'chronique_avant'),
    ('observatoire', 'Observatoire', ('cartographe', 2), 15, ('spyglass', 1), 'astrolabe'),
    ('ecole_des_arcanes', 'École des arcanes', ('mairie', 25), 25, ('lapis_lazuli', 32), 'essence_arcanique'),
    ('sanctuaire_des_fragments', 'Sanctuaire des fragments', ('mairie', 30), 30, ('amethyst_block', 8), 'poussiere_accord'),
]
NAMES = {b[0]: b[1] for b in B}

DESC = {
    'taverne': 'Le lieu où l’on se repose, où l’on prend des contrats et où circulent les rumeurs sur les donjons.',
    'marche': 'Des étals où le village et les factions échangent leurs marchandises contre des deniers, à des prix changeants.',
    'caserne': 'Le quartier des soldats : contrats de chasse, défense du village et postes de garde.',
    'alchimiste': 'Une officine adossée à la tour d’alchimie, qui prépare remèdes, antidotes et infusions d’éclats.',
    'serre_des_cendres': 'Une serre vitrée où prospèrent les cultures des biomes brisés. Ses parcelles restent libres pour vos plantations.',
    'laboratoire': 'On y identifie les objets inconnus, on y révèle des recettes et on y expérimente sur les éclats.',
    'verrerie': 'Les fours de la verrerie fondent les cristaux du Cœur et tirent du verre des éclats.',
    'bibliotheque': 'Des rayonnages où l’on restaure les chroniques perdues des Terres brisées.',
    'observatoire': 'Une coupole tournée vers le ciel, qui lit les astres, les éclats et les secrets des donjons.',
    'ecole_des_arcanes': 'En grandissant, l’école enseigne de nouveaux savoirs arcaniques et les outils qui vont avec.',
    'sanctuaire_des_fragments': 'Un temple ouvert où l’on expose les éclats, où l’on s’accorde avec eux et où l’on améliore les boussoles.',
}

STORY = {
    'taverne': ('Une chope au coin du feu', 'Les voyageurs s’arrêtent de nouveau au village. Autour du feu de la taverne, on échange des nouvelles des donjons et des contrats à remplir.\n\nCliquez droit sur le comptoir ou ouvrez les Ateliers depuis ce livre pour vous reposer, écouter une rumeur ou offrir une tournée à une faction.'),
    'marche': ('Le bruit des deniers', 'Les étals se sont remplis. Les marchands du village et les envoyés des factions négocient en deniers.\n\nLes prix changent chaque jour. Vendre beaucoup d’une même marchandise fait baisser son cours, en acheter beaucoup le fait monter.'),
    'caserne': ('La garde veille', 'Des soldats montent désormais la garde. Les monstres qui approchent des bâtiments du village sont affaiblis et ralentis.\n\nLa caserne confie des contrats de chasse, installe des postes de garde et peut sonner l’alarme.'),
    'alchimiste': ('L’officine', 'Au pied de la tour d’alchimie, l’alchimiste distille remèdes et antidotes.\n\nSes préparations les plus puissantes demandent une tour d’alchimie plus avancée, et chaque niveau de la tour augmente le rendement de l’officine.'),
    'serre_des_cendres': ('Ce qui pousse dans les cendres', 'Les biomes brisés ont donné naissance à des plantes étranges. À l’air libre elles poussent lentement, mais sous les vitres de la serre elles s’épanouissent.\n\nLabourez les parcelles libres de la serre ou confiez vos graines à ses bacs. La taverne et le marché attendent vos récoltes.'),
    'laboratoire': ('Sous la lentille', 'Le laboratoire étudie ce que personne ne comprend. Les objets inconnus trouvés sur les monstres et dans les minerais y révèlent leur nature.\n\nSes recherches dévoilent des recettes pour tout le village, et ses expériences sur les éclats ne réussissent pas toujours.'),
    'verrerie': ('Le feu et le cristal', 'Les fours de la verrerie rougeoient jour et nuit. On y façonne les cristaux du Cœur avec plus de finesse qu’à l’établi, et l’on y souffle un verre lumineux tiré des éclats.'),
    'bibliotheque': ('Les pages retrouvées', 'Les chroniques des Terres brisées ont été dispersées par la Fracture. Les pages déchirées que l’on retrouve peuvent être restaurées à la bibliothèque.\n\nLisez chaque chronique pour l’inscrire dans ce livre, puis confiez-la à la collection des Chroniques.'),
    'observatoire': ('Lire le ciel', 'Depuis la coupole de l’observatoire, on suit la course des jours, les phases de la lune et l’humeur du ciel.\n\nLes astres trahissent aussi la position des éclats et les secrets des donjons.'),
    'ecole_des_arcanes': ('Les savoirs interdits', 'L’école des arcanes a rouvert ses portes. À mesure qu’elle grandit, elle enseigne de nouveaux savoirs, et chaque savoir permet de façonner un outil arcanique.'),
    'sanctuaire_des_fragments': ('L’accord des fragments', 'Dans le sanctuaire, les éclats exposés chantent à l’unisson. Un voyageur peut s’accorder avec l’un d’eux pour en recevoir la bénédiction.\n\nLes boussoles y gagnent aussi en précision, rang après rang.'),
}

QUESTS = {
    'taverne': ('Une table pour les voyageurs', 'Rapportez de quoi ouvrir une taverne au village.', [('collect', 'cooked_beef', 12), ('collect', 'barrel', 4)]),
    'marche': ('Les premiers étals', 'Rassemblez des marchandises pour lancer le marché.', [('collect', 'emerald', 8), ('collect', 'white_wool', 16)]),
    'caserne': ('Lever la garde', 'Repoussez les morts errants et équipez les futurs soldats.', [('kill', 'zombie', 10), ('collect', 'iron_sword', 2)]),
    'alchimiste': ('L’apprenti de la tour', 'La tour d’alchimie a besoin d’une officine. Apportez des fioles et des verrues du Nether.', [('collect', 'glass_bottle', 8), ('collect', 'nether_wart', 8)]),
    'serre_des_cendres': ('Graines d’ailleurs', 'Visitez les Terres écarlates et rapportez de quoi bâtir une serre.', [('visit_biome', 'terres_ecarlates', 1), ('collect', 'bone_meal', 24)]),
    'laboratoire': ('Un objet sans nom', 'Trouvez un objet inconnu sur les monstres ou dans les minerais, et apportez de la redstone.', [('collect', 'objet_inconnu', 1), ('collect', 'redstone', 16)]),
    'verrerie': ('Le sable et la flamme', 'La forge peut accueillir une verrerie. Apportez du sable et du charbon.', [('collect', 'sand', 32), ('collect', 'coal', 16)]),
    'bibliotheque': ('Les pages dispersées', 'Retrouvez des pages déchirées sur les monstres et apportez des livres.', [('collect', 'page_dechiree', 3), ('collect', 'book', 8)]),
    'observatoire': ('Vers les étoiles', 'Le cartographe veut lever les yeux. Apportez une longue-vue et de l’améthyste.', [('collect', 'spyglass', 1), ('collect', 'amethyst_shard', 12)]),
    'ecole_des_arcanes': ('L’appel des arcanes', 'Visitez la Vallée arcanique et rapportez du lapis-lazuli.', [('visit_biome', 'vallee_arcanique', 1), ('collect', 'lapis_lazuli', 24)]),
    'sanctuaire_des_fragments': ('Un abri pour les fragments', 'Préparez un sanctuaire digne des éclats.', [('collect', 'quartz_block', 16), ('collect', 'amethyst_shard', 24)]),
}

MASTERY = {
    'taverne': ('Le festin du village', 'Servez des ragoûts de cendres et portez la taverne au niveau 3.', ('ragout_cendres', 6)),
    'marche': ('Une bourse bien garnie', 'Amenez le marché au niveau 3 et réunissez des deniers.', ('denier', 48)),
    'caserne': ('Les vétérans', 'Amenez la caserne au niveau 3 et rapportez des insignes de chasse.', ('insigne', 4)),
    'alchimiste': ('Le maître des remèdes', 'Amenez l’alchimiste au niveau 3 et préparez des antidotes.', ('antidote', 4)),
    'serre_des_cendres': ('La moisson des cendres', 'Amenez la serre au niveau 3 et récoltez du blé de cendres.', ('ble_cendres', 16)),
    'laboratoire': ('L’œil du chercheur', 'Amenez le laboratoire au niveau 3 et façonnez des lentilles d’analyse.', ('lentille_analyse', 3)),
    'verrerie': ('Le maître verrier', 'Amenez la verrerie au niveau 3 et fournissez du verre teinté.', ('tinted_glass', 8)),
    'bibliotheque': ('Le gardien des archives', 'Amenez la bibliothèque au niveau 3 et rapportez des pages déchirées.', ('page_dechiree', 8)),
    'observatoire': ('La carte du ciel', 'Amenez l’observatoire au niveau 3 et tracez des cartes célestes.', ('carte_celeste', 3)),
    'ecole_des_arcanes': ('L’adepte', 'Amenez l’école des arcanes au niveau 3 et rassemblez de l’essence arcanique.', ('essence_arcanique', 8)),
    'sanctuaire_des_fragments': ('Le chœur des fragments', 'Amenez le sanctuaire au niveau 3 et apportez de l’améthyste.', ('amethyst_block', 8)),
}


def objective(kind, target, n):
    if kind == 'collect':
        return {'type': kind, 'item': it(target), 'count': n}
    if kind == 'kill':
        return {'type': kind, 'entity': mc(target), 'count': n}
    if kind == 'find_structure':
        return {'type': kind, 'structure': target}
    if kind == 'visit_biome':
        return {'type': kind, 'biome': tb(target)}
    raise ValueError(kind)


def reward(i, n):
    return {'type': 'give_item', 'item': it(i), 'count': n}


def quest(q, title, desc, order, requires, objectives, rewards, **kw):
    wr(f'quest/{q}', {'title': key(f'quest.terres_brisees.{q}', title), 'description': key(f'quest.terres_brisees.{q}.description', desc),
                      'category': 'side', 'order': order, 'requires': requires, **kw, 'objectives': objectives, 'rewards': rewards})


def page(p, order, title, text, **kw):
    wr(f'book/{p}', {'order': order, 'title': key(f'book.terres_brisees.{p}.title', title), 'text': key(f'book.terres_brisees.{p}.text', text), **kw})


ACH = [39]


def achievement(a, title, desc, category, icon, kind, target, count, frame='goal'):
    name = key(f'achievement.terres_brisees.{a}', title)
    d = key(f'achievement.terres_brisees.{a}.description', desc)
    wr(f'advancement/serveur/{a}', {'parent': tb('serveur/racine'), 'criteria': {'obtenu': {'trigger': 'minecraft:impossible'}},
                                    'display': {'icon': {'id': it(icon)}, 'title': {'translate': name}, 'description': {'translate': d},
                                                'frame': frame, 'show_toast': True, 'announce_to_chat': False, 'hidden': False},
                                    'requirements': [['obtenu']]})
    wr(f'achievement/{a}', {'name': name, 'description': d, 'category': category, 'icon': it(icon), 'order': ACH[0], 'type': kind,
                            'count': count, 'advancement': tb(f'serveur/{a}'), 'target': target})
    ACH[0] += 1


STATIONS = {}
GENERIC = ((1, 5), (15, 5), (8, 5))
ANCHORS = {'marche': ((2, 7), (16, 7), (9, 3)), 'caserne': ((4, 6), (14, 6), (9, 4)), 'serre_des_cendres': ((1, 7), (15, 7), (8, 6)),
           'observatoire': ((2, 6), (14, 6), (8, 6)), 'ecole_des_arcanes': ((2, 4), (16, 4), (9, 6)),
           'sanctuaire_des_fragments': ((1, 1), (15, 1), (8, 8))}
OLD = [('salle_des_coffres', 'Salle des coffres', 'chest'), ('forge', 'Forge', 'anvil'), ('cartographe', 'Cartographe', 'compass'),
       ('tour_alchimie', 'Tour d’alchimie', 'brewing_stand'), ('ferme', 'Ferme', 'wheat'), ('musee', 'Musée', 'item_frame')]


def milestones(b, name, icon, i):
    quest(f'{b}_10', f'{name} : le dixième palier', f'Amenez le bâtiment {name} au niveau 10.', 200 + 2 * i, [need(b, 5)],
          [{'type': 'build', 'building': tb(b), 'level': 10}], [reward('denier', 64), reward('diamond', 3)], auto_start=True)
    quest(f'{b}_20', f'{name} : le couronnement', f'Achevez le bâtiment {name} au niveau 20.', 201 + 2 * i, [need(b, 10)],
          [{'type': 'build', 'building': tb(b), 'level': 20}], [reward('denier', 128), reward('netherite_scrap', 2)], auto_start=True)
    achievement(f'monument_{b}_20', f'{name} niveau 20', f'Amenez le bâtiment {name} au niveau 20.', 'monument', icon, 'building', tb(b), 20,
                'challenge')


OLD_GATES = {'salle_des_coffres': {15: 'plan_ancien'}, 'forge': {10: 'quest', 20: 'sceau_donjon'},
             'cartographe': {10: 'quest', 15: 'plan_ancien'}, 'tour_alchimie': {10: 'quest', 20: 'cle_architecte'},
             'ferme': {15: 'plan_ancien'}, 'musee': {10: 'quest', 20: 'sceau_donjon'}}
TREASURES = {
    'plan_ancien': ('Plan ancien', 'Trouvé dans les coffres des structures et des donjons.'),
    'sceau_donjon': ('Sceau de donjon', 'Trouvé dans les coffres des donjons d’éclats et des structures dangereuses.'),
    'cle_architecte': ('Clé d’architecte', 'Trouvée dans les coffres secrets des donjons d’éclats et des structures les plus rares.'),
}
TRIALS = {
    'taverne': [('Explorer un village', 'Visitez un village pour y recruter un tavernier.', [('find_structure', '#minecraft:village', 1)]),
                ('La recette perdue', 'Rapportez des gâteaux et un sceau de donjon.', [('collect', 'cake', 2), ('collect', 'sceau_donjon', 1)])],
    'marche': [('La route des épaves', 'Fouillez une épave pour retrouver des marchandises.', [('find_structure', '#minecraft:shipwreck', 1), ('collect', 'emerald', 16)]),
               ('Le trésor des pirates', 'Rapportez un sceau de donjon et des lingots d’or.', [('collect', 'sceau_donjon', 1), ('collect', 'gold_ingot', 16)])],
    'caserne': [('L’avant-poste', 'Repérez un avant-poste de pillards et repoussez-les.', [('find_structure', 'minecraft:pillager_outpost', 1), ('kill', 'pillager', 5)]),
                ('L’épreuve des champions', 'Entrez dans des chambres d’épreuves et rapportez un sceau de donjon.', [('find_structure', 'minecraft:trial_chambers', 1), ('collect', 'sceau_donjon', 1)])],
    'alchimiste': [('Les herbes du marais', 'Vainquez des sorcières et rapportez leurs fioles.', [('kill', 'witch', 3), ('collect', 'glass_bottle', 16)]),
                   ('L’élixir des profondeurs', 'Rapportez un sceau de donjon et des larmes de ghast.', [('collect', 'sceau_donjon', 1), ('collect', 'ghast_tear', 2)])],
    'serre_des_cendres': [('Les graines du désert', 'Explorez une pyramide du désert.', [('find_structure', 'minecraft:desert_pyramid', 1)]),
                          ('La floraison rare', 'Rapportez un sceau de donjon et des fleurs de pétales.', [('collect', 'sceau_donjon', 1), ('collect', 'fleur_petales', 16)])],
    'laboratoire': [('Les galeries oubliées', 'Descendez dans une mine abandonnée.', [('find_structure', '#minecraft:mineshaft', 1), ('collect', 'objet_inconnu', 2)]),
                    ('L’échantillon interdit', 'Rapportez un sceau de donjon et de la redstone.', [('collect', 'sceau_donjon', 1), ('collect', 'redstone', 32)])],
    'verrerie': [('Le sable des ruines', 'Explorez un portail en ruine et rapportez du quartz.', [('find_structure', '#minecraft:ruined_portal', 1), ('collect', 'quartz', 16)]),
                 ('Le feu des forteresses', 'Entrez dans une forteresse du Nether et rapportez un sceau de donjon.', [('find_structure', 'minecraft:fortress', 1), ('collect', 'sceau_donjon', 1)])],
    'bibliotheque': [('Les archives enfouies', 'Trouvez un fort et rapportez des pages déchirées.', [('find_structure', 'minecraft:stronghold', 1), ('collect', 'page_dechiree', 4)]),
                     ('Le codex scellé', 'Rapportez un sceau de donjon et des livres.', [('collect', 'sceau_donjon', 1), ('collect', 'book', 16)])],
    'observatoire': [('Les étoiles du désert', 'Observez le ciel depuis une pyramide du désert.', [('find_structure', 'minecraft:desert_pyramid', 1), ('collect', 'carte_celeste', 2)]),
                     ('La lunette perdue', 'Rapportez un sceau de donjon et de l’améthyste.', [('collect', 'sceau_donjon', 1), ('collect', 'amethyst_shard', 24)])],
    'ecole_des_arcanes': [('Les ombres de l’End', 'Vainquez des endermen et rapportez de l’essence arcanique.', [('kill', 'enderman', 6), ('collect', 'essence_arcanique', 6)]),
                          ('Le rituel du bastion', 'Entrez dans un vestige de bastion et rapportez un sceau de donjon.', [('find_structure', 'minecraft:bastion_remnant', 1), ('collect', 'sceau_donjon', 1)])],
    'sanctuaire_des_fragments': [('Le pèlerinage', 'Visitez les Landes de pierre et rapportez du quartz.', [('visit_biome', 'landes_de_pierre', 1), ('collect', 'quartz_block', 16)]),
                                 ('L’offrande des donjons', 'Rapportez un sceau de donjon et des diamants.', [('collect', 'sceau_donjon', 1), ('collect', 'diamond', 4)])],
    'forge': [('Le métal des mines', 'Explorez une mine abandonnée et rapportez du fer.', [('find_structure', '#minecraft:mineshaft', 1), ('collect', 'raw_iron', 32)])],
    'cartographe': [('Les cartes englouties', 'Fouillez une épave et rapportez des cartes.', [('find_structure', '#minecraft:shipwreck', 1), ('collect', 'map', 8)])],
    'tour_alchimie': [('Les braises du Nether', 'Vainquez des blazes et rapportez leurs bâtons.', [('kill', 'blaze', 6), ('collect', 'blaze_rod', 4)])],
    'musee': [('Les vestiges du désert', 'Explorez une pyramide du désert et rapportez de l’or.', [('find_structure', 'minecraft:desert_pyramid', 1), ('collect', 'gold_ingot', 16)])],
}


def gates(b, name, i, table):
    d = rd(f'building/{b}')
    trials = iter(TRIALS.get(b, []))
    for n, kind in table.items():
        lv = next(l for l in d['levels'] if l['level'] == n)
        if kind == 'quest':
            t, desc, objs = next(trials)
            lv['unlock'] = {'type': 'quest'}
            quest(f'{b}_epreuve_{n}', t, f'{desc} Cette quête débloque le niveau {n} du bâtiment {name}.', 300 + i * 20 + n,
                  [need(b, n - 1)], [objective(*o) for o in objs],
                  [{'type': 'unlock_schematic', 'building': tb(b), 'level': n}, reward('denier', 16)], auto_start=True)
        else:
            lv['cost'] = lv['cost'] + c((kind, 1))
    wr(f'building/{b}', d)


def treasures():
    ITEM_NAMES.update(TREASURES)
    key('gui.terres_brisees.treasure', 'Trésor à rapporter : %s × %s')

    def table(name, entries):
        wr(f'loot_table/tresors/{name}', {'type': 'minecraft:chest', 'pools': [
            {'rolls': 1.0, 'bonus_rolls': 0.0, 'conditions': [{'condition': 'minecraft:random_chance', 'chance': ch}],
             'entries': [{'type': 'minecraft:item', 'name': tb(item)}]} for item, ch in entries],
            'random_sequence': tb(f'tresors/{name}')})

    def inject(name, targets):
        wr(f'loot_modifiers/{name}', {'type': 'neoforge:add_table', 'table': tb(f'tresors/{name}'), 'conditions': [
            {'condition': 'minecraft:any_of', 'terms': [{'condition': 'neoforge:loot_table_id', 'loot_table_id': t} for t in targets]}]})

    table('donjon', [('plan_ancien', 0.6), ('sceau_donjon', 0.5), ('cle_architecte', 0.15)])
    table('secret', [('sceau_donjon', 0.8), ('cle_architecte', 0.6)])
    table('structure', [('plan_ancien', 0.35)])
    table('structure_rare', [('plan_ancien', 0.4), ('sceau_donjon', 0.3), ('cle_architecte', 0.2)])
    colors = ['blanc', 'orange', 'magenta', 'bleu_clair', 'jaune', 'vert_clair', 'rose', 'gris', 'gris_clair', 'cyan', 'violet', 'bleu', 'marron', 'vert', 'rouge', 'noir']
    inject('donjon', [tb(f'chests/donjon_{c_}') for c_ in colors])
    inject('secret', [tb(f'chests/donjon_{c_}_secret') for c_ in colors])
    inject('structure', [mc(f'chests/{x}') for x in ('abandoned_mineshaft', 'simple_dungeon', 'desert_pyramid', 'jungle_temple', 'pillager_outpost',
                                                      'ruined_portal', 'shipwreck_treasure', 'shipwreck_map', 'igloo_chest', 'buried_treasure',
                                                      'underwater_ruin_big', 'trial_chambers/corridor', 'village/village_cartographer',
                                                      'village/village_weaponsmith', 'village/village_temple')])
    inject('structure_rare', [mc(f'chests/{x}') for x in ('stronghold_corridor', 'stronghold_crossing', 'stronghold_library', 'nether_bridge',
                                                          'bastion_treasure', 'bastion_other', 'end_city_treasure', 'ancient_city',
                                                          'woodland_mansion', 'trial_chambers/reward')])
    page('ameliorations', 19, 'Les secrets des bâtisseurs',
         'Chaque bâtiment secondaire du village peut monter jusqu’au niveau 20.\n\n'
         'Certains paliers demandent d’abord de terminer une quête. D’autres exigent un trésor trouvé dans un coffre : '
         'un plan ancien dans les structures et les donjons, un sceau de donjon dans les donjons d’éclats, '
         'ou une clé d’architecte dans les salles secrètes et les structures les plus rares.\n\n'
         'La fiche de chaque bâtiment indique ce qu’il faut rapporter pour son prochain niveau.', requires=need('mairie', 1))


def existing():
    pals = {k: v[0] for k, v in EXISTING.items()}
    pals['ferme'] = pal('red_terracotta', 'oak_log', 'oak_planks', 'oak_planks', 'dark_oak_planks', 'dark_oak_stairs', 'oak_planks')
    pals['musee'] = pal('smooth_quartz', 'quartz_pillar', 'chiseled_quartz_block', 'polished_andesite', 'smooth_quartz', 'smooth_quartz_stairs', 'gold_block')
    for i, (b, name, icon) in enumerate(OLD):
        d = rd(f'building/{b}')
        size, base = read_nbt(f'{b}/niveau_5')
        w = size[0]
        anchors = {'ferme': ((2, 2), (12, 3), (4, 3)), 'musee': GENERIC}.get(b, ((2, 3), (w - 3, 3), (w // 2, 3)))
        new_size, more = tiers.extend(base, size, pals[b], *anchors)
        levels = [l for l in d['levels'] if l['level'] <= 5]
        start = levels[-1]['requires'][0]['level']
        for n, blocks in enumerate(more, 6):
            write_nbt(f'{b}/niveau_{n}', blocks, new_size)
            levels.append({'level': n, 'schematic': tb(f'{b}/niveau_{n}'), 'requires': [need('mairie', tiers.spread(start, 5, n))],
                           'cost': tiers.cost(n)})
        d['levels'] = levels
        d['footprint'] = list(new_size)
        d['max_level'] = tiers.MAX
        wr(f'building/{b}', d)
        milestones(b, name, icon, len(B) + i)
        gates(b, name, len(B) + i, OLD_GATES[b])
    key('quest.terres_brisees.ferme_5.description', 'Amenez la ferme au niveau 5.')
    key('quest.terres_brisees.forge_5.description', 'Amenez la forge au niveau 5.')
    st = rd('storage/salle_des_coffres')
    st['capacity'] = {str(n): 54 * n if n <= 5 else 270 + 27 * (n - 5) for n in range(1, tiers.MAX + 1)}
    wr('storage/salle_des_coffres', st)
    for c, cds in (('teleport_village', (20, 10, 5)), ('inventaire_conserve', (90, 60, 30))):
        cd = rd(f'comfort/{c}')
        cd['tiers'] = [t for t in cd['tiers'] if t['level'] <= 5] + [{'level': n, 'cost': [], 'cooldown_seconds': s} for n, s in zip((10, 15, 20), cds)]
        wr(f'comfort/{c}', cd)


def buildings():
    for i, (b, name, pre, base, extra, icon) in enumerate(B):
        size, levels, st = PLANS[b]()
        size, more = tiers.extend(levels[-1], size, PALETTES[-1], *ANCHORS.get(b, GENERIC))
        levels = levels + more
        STATIONS[b] = st
        out = []
        for n, blocks in enumerate(levels, 1):
            write_nbt(f'{b}/niveau_{n}', blocks, size)
            lv = {'level': n, 'schematic': tb(f'{b}/niveau_{n}')}
            if n == 1:
                lv['unlock'] = {'type': 'quest'}
                lv['requires'] = [need(*pre)]
                lv['cost'] = c(('iron_ingot', 8), extra)
            else:
                lv['requires'] = [need('mairie', tiers.spread(base, 1, n))]
                lv['cost'] = COSTS[n] if n <= 5 else tiers.cost(n)
            out.append(lv)
        wr(f'building/{b}', {'name': key(f'building.terres_brisees.{b}', name),
                             'description': key(f'building.terres_brisees.{b}.description', DESC[b]),
                             'footprint': list(size), 'order': 8 + i, 'max_level': tiers.MAX, 'levels': out})
        t, d, objs = QUESTS[b]
        quest(b, t, d, 170 + i, [need(*pre)], [objective(*o) for o in objs],
              [{'type': 'unlock_schematic', 'building': tb(b), 'level': 1}, reward('denier', 16)])
        t, d, (item, n) = MASTERY[b]
        quest(f'{b}_3', t, d, 181 + i, [need(b, 1)], [{'type': 'build', 'building': tb(b), 'level': 3}, objective('collect', item, n)],
              [reward('denier', 48), reward('diamond', 2)], auto_start=True)
        page(f'batiment_{b}', 20 + i, *STORY[b], requires=need(b, 1))
        milestones(b, name, icon, i)
        gates(b, name, i, {8: 'quest', 12: 'plan_ancien', 16: 'quest', 20: 'cle_architecte'})

    # Bridges with the existing side quests.
    quest('village_vivant', 'Un village vivant', 'Après la forge et la salle des coffres, donnez au village une taverne et un marché.', 192,
          [need('mairie', 8)], [{'type': 'build', 'building': tb('taverne'), 'level': 1}, {'type': 'build', 'building': tb('marche'), 'level': 1}],
          [reward('denier', 32), reward('emerald', 8)], after=[tb('artisans')], auto_start=True)
    quest('memoire_du_monde', 'La mémoire du monde', 'Le musée et la bibliothèque gardent ensemble le passé des Terres brisées.', 193,
          [need('musee', 1)], [{'type': 'build', 'building': tb('bibliotheque'), 'level': 1}, objective('collect', 'chronique_avant', 1)],
          [reward('experience_bottle', 16), reward('denier', 32)], after=[tb('musee')], auto_start=True)
    quest('oeil_du_cartographe', 'L’œil du cartographe', 'Prolongez le travail du cartographe en bâtissant un observatoire.', 194,
          [need('cartographe', 2)], [{'type': 'build', 'building': tb('observatoire'), 'level': 1}, objective('collect', 'carte_celeste', 1)],
          [reward('map', 8), reward('denier', 24)], auto_start=True)


# ------------------------------------------------------------------ workshops

SPREAD = {1: 1, 2: 3, 3: 6, 4: 10, 5: 15}


def curve(start, end):
    return [round(start + (end - start) * i / (tiers.MAX - 1)) for i in range(tiers.MAX)]


class W:
    def __init__(self, b, desc, **kw):
        self.b = b
        self.d = {'building': tb(b), 'description': key(f'workshop.terres_brisees.{b}', desc)}
        if b in NAMES:
            i = [x[0] for x in B].index(b)
            self.d.update(icon=it(B[i][5]), order=i, station=list(STATIONS[b]))
        else:
            i = [x[0] for x in OLD].index(b)
            self.d.update(icon=it(OLD[i][2]), order=len(B) + i)
        self.d.update(**kw, services=[])

    def s(self, sid, kind, name, desc='', level=1, cost=None, out=None, **kw):
        k = f'workshop.terres_brisees.{self.b}.{sid}'
        if self.b in NAMES and level in SPREAD:
            level = SPREAD[level]
        s = {'id': sid, 'type': kind, 'name': key(k, name), 'level': level}
        if desc:
            s['description'] = key(k + '.desc', desc)
        if cost:
            s['cost'] = c(*cost)
        if out:
            s['output'] = c(*out)
        if 'icon' in kw:
            kw['icon'] = it(kw['icon'])
        if 'faction' in kw:
            kw['faction'] = tb(kw['faction'])
        if 'failure' in kw:
            kw['failure'] = c(*kw['failure'])
        if 'loot' in kw:
            kw['loot'] = [{'item': it(i), 'count': n, 'weight': w} for i, n, w in kw['loot']]
        s.update(kw)
        self.d['services'].append(s)
        return f'{self.b}/{sid}'

    def done(self):
        wr(f'workshop/{self.b}', self.d)


FACTIONS = {'gardiens': ('Gardiens de l’Aube', 'sceau_gardiens', 'Sceau des Gardiens'),
            'moissonneurs': ('Moissonneurs', 'epices_moissonneurs', 'Épices des Moissonneurs'),
            'artisans': ('Guilde des Artisans', 'rouage_artisans', 'Rouage des Artisans'),
            'arpenteurs': ('Arpenteurs', 'etoffe_arpenteurs', 'Étoffe des Arpenteurs')}

ITEM_NAMES = {
    'denier': ('Denier', 'La monnaie du marché et de la taverne.'),
    'objet_inconnu': ('Objet inconnu', 'Le laboratoire peut révéler sa nature.'),
    'poussiere_eclat': ('Poussière d’éclat', 'Un résidu scintillant d’éclat broyé.'),
    'noyau_instable': ('Noyau instable', 'Le fruit d’une expérience risquée sur les éclats.'),
    'lentille_analyse': ('Lentille d’analyse', 'Sert aux recherches du laboratoire.'),
    'etoffe_arpenteurs': ('Étoffe des Arpenteurs', 'Marchandise des Arpenteurs.'),
    'sceau_gardiens': ('Sceau des Gardiens', 'Marchandise des Gardiens de l’Aube.'),
    'epices_moissonneurs': ('Épices des Moissonneurs', 'Marchandise des Moissonneurs.'),
    'rouage_artisans': ('Rouage des Artisans', 'Marchandise de la Guilde des Artisans.'),
    'essence_arcanique': ('Essence arcanique', 'La matière première de l’école des arcanes.'),
    'carte_celeste': ('Carte céleste', 'Clic droit : lit la position des éclats. Consommée à l’usage.'),
    'poussiere_accord': ('Poussière d’accord', 'Accorde les voyageurs et les boussoles au sanctuaire.'),
    'prisme': ('Prisme', 'Un cristal taillé par la verrerie.'),
    'page_dechiree': ('Page déchirée', 'La bibliothèque restaure les chroniques avec ces pages.'),
    'banniere_garde': ('Bannière de garde', 'Nécessaire pour installer un poste de garde.'),
    'insigne': ('Insigne de chasse', 'Gagné en remplissant les contrats de la caserne.'),
    'ragout_cendres': ('Ragoût de cendres', 'Régénération pendant 10 s.'),
    'biere_braise': ('Bière de braise', 'Force pendant 60 s.'),
    'tarte_petales': ('Tarte aux pétales', 'Vitesse pendant 90 s.'),
    'chope_givre': ('Chope de givre', 'Résistance au feu pendant 90 s.'),
    'ration_soldat': ('Ration de soldat', 'Résistance pendant 60 s.'),
    'remede': ('Remède', 'Rend 4 cœurs.'),
    'grand_remede': ('Grand remède', 'Rend 10 cœurs et donne Régénération.'),
    'antidote': ('Antidote', 'Dissipe tous les effets néfastes et éteint les flammes.'),
    'antidote_majeur': ('Antidote majeur', 'Dissipe les effets néfastes, soigne et protège.'),
    'infusion_feu': ('Infusion de feu', 'Force et résistance au feu pendant 5 min.'),
    'infusion_eau': ('Infusion d’eau', 'Respiration aquatique et grâce du dauphin pendant 5 min.'),
    'infusion_terre': ('Infusion de terre', 'Célérité et résistance pendant 5 min.'),
    'infusion_air': ('Infusion d’air', 'Vitesse et saut amélioré pendant 5 min.'),
    'baguette_lumiere': ('Baguette de lumière', 'Révèle les monstres proches et donne la vision nocturne.'),
    'orbe_rappel': ('Orbe de rappel', 'Vous ramène devant la mairie.'),
    'sceptre_bond': ('Sceptre de bond', 'Vous projette en avant de quelques blocs.'),
    'talisman_garde': ('Talisman de garde', 'Protège vous et vos alliés proches.'),
    'grimoire_tempete': ('Grimoire de tempête', 'Foudroie les monstres alentour.'),
    'astrolabe': ('Astrolabe', 'Clic droit : lit le ciel.'),
    'ble_cendres': ('Blé de cendres', 'Culture des Terres écarlates et des Landes de pierre.'),
    'baie_braise': ('Baie de braise', 'Culture des Braises orange et du Bois d’automne.'),
    'fleur_petales': ('Fleur de pétales', 'Culture des Jardins de pétales et des Prairies vives.'),
    'racine_givre': ('Racine de givre', 'Culture de la Toundra gelée et de la Forêt d’azur.'),
}
CROP_BIOMES = {'ble_cendres': ['terres_ecarlates', 'landes_de_pierre', 'galeries_de_cendre'],
               'baie_braise': ['braises_orange', 'bois_d_automne', 'fosses_ardentes'],
               'fleur_petales': ['jardins_de_petales', 'prairies_vives', 'vergers_dores'],
               'racine_givre': ['toundra_gelee', 'foret_azur', 'prairies_celestes']}

CHRONICLES = [
    ('chronique_avant', 'Chronique d’avant la Fracture', 1, 'Avant la Fracture, les seize terres ne formaient qu’un seul royaume. Le Cœur du monde battait au centre des plaines, et chaque saison suivait son rythme.'),
    ('chronique_fracture', 'Chronique de la Fracture', 1, 'Nul ne sait qui frappa le Cœur. On raconte seulement qu’un matin le ciel se fendit, et que seize éclats tombèrent en brûlant la terre de leurs couleurs.'),
    ('chronique_factions', 'Chronique des factions', 2, 'Des survivants naquirent quatre peuples. Les Gardiens jurèrent de protéger, les Moissonneurs de nourrir, les Artisans de rebâtir et les Arpenteurs de retrouver ce qui était perdu.'),
    ('chronique_gardiens', 'Chronique des gardiens d’éclats', 3, 'Chaque éclat attira à lui une bête. Corrompues par sa lumière, elles bâtirent des donjons autour de leur trésor et n’en sortirent plus.'),
    ('chronique_arcanes', 'Chronique des arcanes', 4, 'Les premiers arcanistes apprirent à écouter le bourdonnement des éclats. Ils en tirèrent la lumière, le bond et la tempête, mais payèrent cher leur curiosité.'),
    ('chronique_coeur', 'Chronique du Cœur', 5, 'Le dernier feuillet promet qu’un jour les seize fragments chanteront de nouveau ensemble. Alors le Cœur se refermera, et les Terres brisées se souviendront de leur ancien nom.'),
]


def workshops():
    # Laboratory first, since its research unlocks recipes elsewhere.
    lab = W('laboratoire', 'Identifiez les objets inconnus, menez des recherches et expérimentez sur les éclats.',
            settings={'chance_per_level': 0.02})
    lab.s('identifier', 'identify', 'Identifier un objet inconnu', 'Révèle ce que cache un objet inconnu.', cost=[('objet_inconnu', 1)],
          icon='objet_inconnu', loot=[('lentille_analyse', 1, 3), ('page_dechiree', 2, 3), ('essence_arcanique', 2, 3), ('denier', 12, 3),
                                      ('diamond', 1, 1), ('emerald', 4, 2), ('amethyst_shard', 6, 2), ('golden_apple', 1, 1)])
    lab.s('lentille', 'craft', 'Tailler une lentille d’analyse', cost=[('glass', 4), ('copper_ingot', 2), ('amethyst_shard', 1)],
          out=[('lentille_analyse', 1)])
    lab.s('broyer', 'craft', 'Broyer un éclat', 'Réduit un éclat de n’importe quelle couleur en poussière.', shards=1,
          out=[('poussiere_eclat', 4)])
    r_remede = lab.s('recherche_remede', 'research', 'Recherche : le grand remède', 'Révèle la recette du grand remède chez l’alchimiste.',
                     cost=[('lentille_analyse', 1), ('glistering_melon_slice', 2)], icon='writable_book')
    lab.s('experience_eclat', 'experiment', 'Expérience : fusion d’éclat', 'Tente de stabiliser un éclat. Un échec laisse de la poussière et vous étourdit.',
          shards=1, cost=[('redstone', 8)], out=[('noyau_instable', 1)], failure=[('poussiere_eclat', 1)], chance=0.5,
          effects=[fx('nausea', 8)])
    r_antidote = lab.s('recherche_antidote', 'research', 'Recherche : l’antidote majeur', 'Révèle la recette de l’antidote majeur chez l’alchimiste.', 2,
                       cost=[('lentille_analyse', 1), ('spider_eye', 4), ('honey_bottle', 1)], icon='writable_book')
    r_prisme = lab.s('recherche_prisme', 'research', 'Recherche : le prisme', 'Révèle la taille du prisme à la verrerie.', 2,
                     cost=[('lentille_analyse', 2), ('amethyst_block', 2)], icon='writable_book')
    lab.s('experience_noyau', 'experiment', 'Expérience : résonance', 'Fait résonner un noyau instable pour en tirer des cristaux du Cœur.', 3,
          cost=[('noyau_instable', 1), ('amethyst_shard', 8)], out=[('cristal_du_coeur', 16)], failure=[('poussiere_eclat', 2)], chance=0.55,
          effects=[fx('weakness', 20)])
    r_accord = lab.s('recherche_accord', 'research', 'Recherche : l’accord', 'Révèle la préparation de la poussière d’accord au sanctuaire.', 3,
                     cost=[('lentille_analyse', 2), ('gold_ingot', 4), ('lapis_lazuli', 8)], icon='writable_book')
    lab.s('identifier_lot', 'identify', 'Analyse approfondie', 'Une identification plus fine, aux résultats plus rares.', 4,
          cost=[('objet_inconnu', 2), ('lentille_analyse', 1)], icon='lentille_analyse',
          loot=[('diamond', 2, 2), ('essence_arcanique', 6, 3), ('page_dechiree', 5, 2), ('denier', 40, 2), ('echo_shard', 1, 1), ('netherite_scrap', 1, 1)])
    r_tempete = lab.s('recherche_tempete', 'research', 'Recherche : la tempête', 'Révèle comment condenser la tempête à l’école des arcanes.', 4,
                      cost=[('lentille_analyse', 3), ('noyau_instable', 1), ('lightning_rod', 1)], icon='writable_book')
    lab.s('experience_ultime', 'experiment', 'Expérience : écho de la Fracture', 'La plus audacieuse des expériences du laboratoire.', 5,
          shards=2, cost=[('noyau_instable', 1), ('diamond', 1)], out=[('noyau_instable', 3), ('cristal_du_coeur', 24)],
          failure=[('poussiere_eclat', 4)], chance=0.7, effects=[fx('blindness', 5)])
    lab.s('analyse_fine', 'identify', 'Analyse de maître', 'Le laboratoire achevé perce les secrets les mieux gardés.', 20,
          cost=[('objet_inconnu', 3), ('lentille_analyse', 2)], icon='lentille_analyse',
          loot=[('diamond', 4, 3), ('netherite_scrap', 2, 2), ('essence_arcanique', 12, 3), ('denier', 96, 2), ('totem_of_undying', 1, 1)])
    lab.done()

    # Tavern
    t = W('taverne', 'Contrats, rumeurs, repos et tournées offertes aux factions.', settings={'cooldown_per_level': 0.96})
    t.s('repos', 'rest', 'Prendre une chambre', 'Rend toute la vie et la faim, dissipe les effets néfastes et donne un repos réparateur.',
        cost=[('denier', 4)], icon='red_bed', cooldown_seconds=300, effects=[fx('regeneration', 30), fx('absorption', 120)])
    t.s('rumeur', 'rumor', 'Écouter une rumeur', 'Un voyageur parle d’un donjon. Plus la taverne grandit, plus la rumeur est précise.',
        cost=[('denier', 3)], icon='paper', cooldown_seconds=60)
    t.s('ragout', 'craft', 'Cuisiner un ragoût de cendres', cost=[('ble_cendres', 3), ('bowl', 1), ('beef', 1)], out=[('ragout_cendres', 2)])
    t.s('biere', 'craft', 'Brasser une bière de braise', level=2, cost=[('baie_braise', 2), ('wheat', 2), ('glass_bottle', 1)], out=[('biere_braise', 2)])
    t.s('tarte', 'craft', 'Cuire une tarte aux pétales', level=3, cost=[('fleur_petales', 2), ('sugar', 1), ('egg', 1), ('wheat', 2)], out=[('tarte_petales', 2)])
    t.s('givre', 'craft', 'Servir une chope de givre', level=4, cost=[('racine_givre', 2), ('glass_bottle', 1)], out=[('chope_givre', 2)])
    for sid, name, lv, cost, pay, f in [
            ('contrat_pain', 'Contrat : le pain des voyageurs', 1, [('bread', 16)], 12, 'moissonneurs'),
            ('contrat_bois', 'Contrat : le bois de chauffe', 1, [('coal', 16)], 12, 'artisans'),
            ('contrat_fleches', 'Contrat : les carquois', 1, [('arrow', 32)], 12, 'gardiens'),
            ('contrat_ragout', 'Contrat : la soupe du soir', 2, [('ragout_cendres', 4)], 24, 'moissonneurs'),
            ('contrat_biere', 'Contrat : la fête des récoltes', 2, [('biere_braise', 4)], 24, 'arpenteurs'),
            ('contrat_tarte', 'Contrat : le banquet', 3, [('tarte_petales', 4)], 32, 'gardiens'),
            ('contrat_givre', 'Contrat : la veillée d’hiver', 4, [('chope_givre', 4)], 36, 'artisans'),
            ('contrat_festin', 'Contrat : le grand festin', 5, [('ragout_cendres', 4), ('biere_braise', 4), ('tarte_petales', 4)], 80, 'moissonneurs')]:
        t.s(sid, 'contract', name, 'Livrez la commande affichée. Un autre contrat prend sa place ensuite.', lv, cost=cost, out=[('denier', pay)],
            icon=cost[0][0], faction=f, reputation=5 + lv * 2, group='contrats')
    for f, (fn, goods, _) in FACTIONS.items():
        t.s(f'tournee_{f}', 'round', f'Tournée pour les {fn}' if f != 'artisans' else 'Tournée pour la Guilde des Artisans',
            'Offrez à boire à cette faction pour gagner sa confiance.', 1, cost=[('denier', 10), ('bread', 4)], icon=goods,
            faction=f, reputation=8, cooldown_seconds=600)
    t.s('banquet', 'rest', 'Le grand banquet', 'Un festin qui rend toutes vos forces et vous renforce longtemps.', 5,
        cost=[('denier', 20), ('epices_moissonneurs', 1)], icon='cake', cooldown_seconds=900,
        effects=[fx('strength', 120), fx('resistance', 120), fx('absorption', 180, 1)])
    t.s('contrat_couronne', 'contract', 'Contrat : le banquet du couronnement', 'Livrez la commande affichée. Un autre contrat prend sa place ensuite.', 20,
        cost=[('ragout_cendres', 6), ('tarte_petales', 6), ('chope_givre', 6)], out=[('denier', 128)], icon='ragout_cendres',
        faction='gardiens', reputation=20, group='contrats')
    t.done()

    # Market
    m = W('marche', 'Achetez et vendez en deniers. Les prix évoluent chaque jour et selon l’offre et la demande.', currency=tb('denier'),
          settings={'daily_swing': 0.25, 'spread': 0.2, 'edge_per_level': 0.008, 'pressure_step': 5, 'pressure_max': 50, 'pressure_decay_seconds': 120})

    def trade(item, n, price, lv=1, name=None, **kw):
        label = name or ITEM_NAMES.get(item, (item,))[0]
        m.s(f'vendre_{item}', 'sell', f'Vendre : {label}', 'Le prix suit le cours du jour.', lv, cost=[(item, n)], icon=item, price=price, **kw)
        m.s(f'acheter_{item}', 'buy', f'Acheter : {label}', 'Le prix suit le cours du jour.', lv, out=[(item, n)], icon=item, price=price, **kw)

    trade('wheat', 16, 6, name='Blé')
    trade('iron_ingot', 4, 12, name='Lingots de fer')
    trade('oak_log', 16, 6, name='Bûches de chêne')
    trade('ble_cendres', 8, 14)
    trade('baie_braise', 8, 16, 2)
    trade('gold_ingot', 4, 16, 2, name='Lingots d’or')
    trade('fleur_petales', 8, 18, 3)
    trade('racine_givre', 8, 20, 3)
    trade('diamond', 1, 40, 4, name='Diamant')
    trade('emerald', 4, 16, 1, name='Émeraudes')
    for i, (f, (fn, goods, gn)) in enumerate(FACTIONS.items()):
        trade(goods, 1, 24, 1 + i // 2, gn, faction=f, min_reputation=30)
    m.s('acheter_objet_inconnu', 'buy', 'Acheter : Objet inconnu', 'Un colporteur des Arpenteurs vend une trouvaille.', 2,
        out=[('objet_inconnu', 1)], price=20, faction='arpenteurs', min_reputation=80, reputation=1)
    m.s('acheter_page', 'buy', 'Acheter : Pages déchirées', 'Des feuillets récupérés par les Arpenteurs.', 3,
        out=[('page_dechiree', 2)], price=18, faction='arpenteurs', min_reputation=30)
    m.s('acheter_essence', 'buy', 'Acheter : Essence arcanique', 'Une fiole rare de la Guilde des Artisans.', 4,
        out=[('essence_arcanique', 2)], price=24, faction='artisans', min_reputation=80)
    m.s('acheter_totem', 'buy', 'Acheter : Totem d’immortalité', 'Le trésor des Gardiens de l’Aube.', 5,
        out=[('totem_of_undying', 1)], price=200, faction='gardiens', min_reputation=160, cooldown_seconds=1800)
    m.s('acheter_graines', 'buy', 'Acheter : Graines de blé de cendres', 'Les Moissonneurs partagent leurs semences.', 1,
        out=[('graines_ble_cendres', 4)], price=10, faction='moissonneurs', min_reputation=30)
    trade('netherite_scrap', 1, 120, 20, name='Fragment de netherite')
    m.done()

    # Barracks
    k = W('caserne', 'La caserne protège le village, poste des gardes et confie des chasses.',
          tables={'guards': curve(1, 8), 'defense_radius': curve(24, 80)}, settings={'alarm_damage': 3})
    k.s('banniere', 'craft', 'Coudre une bannière de garde', cost=[('red_wool', 4), ('stick', 4), ('iron_ingot', 4)], out=[('banniere_garde', 1)])
    k.s('garde', 'guard', 'Installer un poste de garde', 'Un gardien de fer veille devant un bâtiment du village.', cost=[('banniere_garde', 1), ('iron_block', 2)],
        icon='banniere_garde')
    k.s('alarme', 'alarm', 'Sonner l’alarme', 'Pendant une minute, les monstres proches du village sont frappés et les défenseurs renforcés.',
        cost=[('denier', 5)], icon='bell', seconds=60, cooldown_seconds=300, effects=[fx('strength'), fx('resistance')])
    k.s('ration', 'craft', 'Préparer des rations', cost=[('bread', 3), ('cooked_beef', 2)], out=[('ration_soldat', 3)])
    hunts = [('garde_zombies', 'Patrouille contre les zombies', 'zombie', 10, 1), ('garde_squelettes', 'Chasse aux archers', 'skeleton', 10, 1),
             ('garde_creepers', 'Déminage des abords', 'creeper', 8, 2), ('garde_araignees', 'Nettoyage des toiles', 'spider', 10, 2),
             ('garde_endermen', 'Traque des ombres', 'enderman', 6, 3), ('garde_sorcieres', 'Procès des sorcières', 'witch', 4, 4),
             ('garde_pillards', 'Défense des remparts', 'pillager', 12, 4), ('garde_ravageur', 'Abattre le ravageur', 'ravager', 1, 5)]
    for i, (h, hn, mob, n, lv) in enumerate(hunts):
        wr(f'contract/{h}', {'name': key(f'activity.terres_brisees.contract.{h}', hn),
                             'description': key(f'activity.terres_brisees.contract.{h}.desc', 'Un contrat de chasse affiché à la caserne.'),
                             'order': 20 + i, 'requires': [need('caserne', SPREAD[lv])], 'target': mc(mob), 'count': n,
                             'reward': c(('insigne', 1 + lv // 2), ('denier', 10 + 6 * lv)), 'cooldown_seconds': 300,
                             'faction': tb('gardiens'), 'reputation': 8 + 2 * lv})
        k.s(h, 'hunt', hn, 'Acceptez ce contrat de chasse de la caserne.', lv, icon=f'{mob}_spawn_egg', target=tb(h))
    k.s('insigne_armure', 'craft', 'Échanger des insignes : plastron', 'La caserne récompense ses chasseurs.', 3, cost=[('insigne', 6)], out=[('diamond_chestplate', 1)])
    k.s('insigne_epee', 'craft', 'Échanger des insignes : épée', level=2, cost=[('insigne', 4)], out=[('diamond_sword', 1)])
    k.s('sceau', 'craft', 'Forger un sceau des Gardiens', level=4, cost=[('insigne', 2), ('gold_ingot', 2)], out=[('sceau_gardiens', 1)])
    k.s('insigne_netherite', 'craft', 'Échanger des insignes : lingot de netherite', level=5, cost=[('insigne', 16)], out=[('netherite_ingot', 1)])
    k.s('rations_campagne', 'craft', 'Rations de campagne', 'Prépare les rations de toute une escouade.', 20,
        cost=[('ble_cendres', 6), ('cooked_beef', 4)], out=[('ration_soldat', 12)])
    k.done()

    # Alchemist
    a = W('alchimiste', 'Remèdes, antidotes et infusions. La tour d’alchimie augmente le rendement.', settings={'yield_bonus': 0.25, 'yield_bonus_max': 5})
    T = lambda n: [need('tour_alchimie', n)]
    a.s('remede', 'craft', 'Remède', 'Rend 4 cœurs.', cost=[('glass_bottle', 2), ('glistering_melon_slice', 1), ('sugar', 1)], out=[('remede', 2)], requires=T(1))
    a.s('antidote', 'craft', 'Antidote', 'Dissipe les effets néfastes.', cost=[('glass_bottle', 2), ('spider_eye', 1), ('honey_bottle', 1)], out=[('antidote', 2)], requires=T(1))
    a.s('grand_remede', 'craft', 'Grand remède', 'Rend 10 cœurs et régénère.', 2, cost=[('remede', 2), ('golden_carrot', 1), ('ble_cendres', 2)],
        out=[('grand_remede', 1)], requires=T(2), unlock=r_remede)
    a.s('infusion_feu', 'craft', 'Infusion de feu', 'Force et résistance au feu.', 2, cost=[('poussiere_eclat', 1), ('glass_bottle', 1), ('baie_braise', 2), ('magma_cream', 1)],
        out=[('infusion_feu', 1)], requires=T(2))
    a.s('infusion_eau', 'craft', 'Infusion d’eau', 'Respiration aquatique et nage rapide.', 3, cost=[('poussiere_eclat', 1), ('glass_bottle', 1), ('racine_givre', 2), ('kelp', 4)],
        out=[('infusion_eau', 1)], requires=T(2))
    a.s('antidote_majeur', 'craft', 'Antidote majeur', 'Dissipe, soigne et protège.', 3, cost=[('antidote', 2), ('fleur_petales', 2), ('ghast_tear', 1)],
        out=[('antidote_majeur', 1)], requires=T(2), unlock=r_antidote)
    a.s('infusion_terre', 'craft', 'Infusion de terre', 'Célérité et résistance.', 4, cost=[('poussiere_eclat', 1), ('glass_bottle', 1), ('ble_cendres', 3), ('iron_ingot', 2)],
        out=[('infusion_terre', 1)], requires=T(3))
    a.s('infusion_air', 'craft', 'Infusion d’air', 'Vitesse et saut amélioré.', 5, cost=[('poussiere_eclat', 1), ('glass_bottle', 1), ('fleur_petales', 2), ('phantom_membrane', 1)],
        out=[('infusion_air', 1)], requires=T(4))
    a.s('distiller', 'craft', 'Distiller un éclat', 'L’officine sait aussi extraire la poussière d’un éclat.', 2, shards=1, cost=[('blaze_powder', 1)],
        out=[('poussiere_eclat', 3)], requires=T(2))
    a.s('reserve', 'craft', 'Réserve de l’officine', 'Une grande préparation de remèdes et d’antidotes.', 20,
        cost=[('grand_remede', 1), ('antidote_majeur', 1), ('glass_bottle', 4), ('fleur_petales', 4)],
        out=[('grand_remede', 3), ('antidote_majeur', 3)], requires=T(15))
    a.done()

    # Greenhouse
    g = W('serre_des_cendres', 'Faites pousser les cultures des biomes brisés dans les bacs ou sur les parcelles libres.',
          tables={'plots': curve(1, 4)}, settings={'grow_per_level': 0.94})
    g.s('fertiliser', 'fertilize', 'Fertiliser la serre', 'Fait avancer toutes les cultures plantées dans la serre.', cost=[('bone_meal', 8)],
        icon='bone_meal', cooldown_seconds=60)
    for i, (cr, _) in enumerate(CROP_BIOMES.items()):
        lv = 1 + i
        nm = ITEM_NAMES[cr][0]
        g.s(f'semence_{cr}', 'craft', f'Semences : {nm}', 'La serre prépare quelques graines.', lv,
            cost=[('wheat_seeds', 4), ('bone_meal', 4), ('denier', 4 + 2 * i)], out=[(f'graines_{cr}', 2)], cooldown_seconds=120)
        g.s(f'bac_{cr}', 'grow', f'Bac : {nm}', 'Confiez des graines à un bac de la serre, puis revenez récolter.', lv,
            cost=[(f'graines_{cr}', 1)], out=[(cr, 4), (f'graines_{cr}', 2)], seconds=120 + 30 * i)
    g.s('epices', 'craft', 'Moudre des épices des Moissonneurs', level=5, cost=[('ble_cendres', 4), ('baie_braise', 4), ('fleur_petales', 4), ('racine_givre', 4)],
        out=[('epices_moissonneurs', 2)])
    g.s('semences_rares', 'craft', 'Semences rares', 'La serre achevée multiplie toutes les graines.', 20,
        cost=[('bone_meal', 16), ('denier', 20)], out=[(f'graines_{cr}', 4) for cr in CROP_BIOMES], cooldown_seconds=300)
    g.done()

    # Glassworks
    v = W('verrerie', 'Cristaux du Cœur, verre d’éclat et prismes.')
    v.s('cristal', 'craft', 'Fondre des cristaux du Cœur', 'Un meilleur rendement qu’à l’établi.', shards=1, cost=[('amethyst_shard', 4)], out=[('cristal_du_coeur', 12)])
    v.s('verre', 'craft', 'Souffler du verre d’éclat', 'Un verre lumineux tiré des éclats.', cost=[('poussiere_eclat', 1), ('glass', 4)], out=[('verre_eclat', 8)])
    v.s('verre_brut', 'craft', 'Fondre un éclat en verre', shards=1, cost=[('glass', 16)], out=[('verre_eclat', 24)])
    v.s('teinte', 'craft', 'Verre teinté', level=2, cost=[('glass', 2), ('amethyst_shard', 2)], out=[('tinted_glass', 4)])
    v.s('prisme', 'craft', 'Tailler un prisme', level=2, cost=[('verre_eclat', 8), ('diamond', 1)], out=[('prisme', 1)], unlock=r_prisme)
    v.s('cristal_raffine', 'craft', 'Cristaux du Cœur raffinés', level=3, shards=1, cost=[('amethyst_block', 2), ('gold_ingot', 2)], out=[('cristal_du_coeur', 32)])
    v.s('lentilles', 'craft', 'Polir des lentilles', level=3, cost=[('glass', 8), ('copper_ingot', 4)], out=[('lentille_analyse', 2)])
    v.s('cristal_poussiere', 'craft', 'Recristalliser la poussière', level=4, cost=[('poussiere_eclat', 2), ('amethyst_shard', 4)], out=[('cristal_du_coeur', 8)])
    v.s('grand_cristal', 'craft', 'La grande coulée', level=5, cost=[('prisme', 1), ('noyau_instable', 1)], shards=1, out=[('cristal_du_coeur', 64)])
    v.s('prismes_jumeaux', 'craft', 'Prismes jumeaux', 'Taille deux prismes d’une seule coulée.', 20,
        cost=[('verre_eclat', 12), ('diamond', 1)], out=[('prisme', 2)])
    v.done()

    # Library
    li = W('bibliotheque', 'Restaurez les chroniques perdues. Lisez-les, puis confiez-les à la collection des Chroniques.')
    li.s('recopier', 'craft', 'Recopier des feuillets', 'Les copistes reconstituent une page déchirée.', cost=[('paper', 8), ('ink_sac', 2)],
         out=[('page_dechiree', 1)], cooldown_seconds=180)
    for i, (ch, nm, lv, text) in enumerate(CHRONICLES):
        li.s(ch, 'lore', nm, 'Restaure cette chronique et l’inscrit dans le livre.', lv, cost=[('page_dechiree', 3 + i), ('book', 1)],
             out=[(ch, 1)], target=tb(ch))
        page(ch, 40 + i, nm, text, locked=True)
        ITEM_NAMES[ch] = (nm, 'Clic droit : lire la chronique.')
    li.s('etude', 'craft', 'Étudier les archives', 'Les archives livrent un peu de savoir.', 2, cost=[('page_dechiree', 2)], out=[('experience_bottle', 8)],
         cooldown_seconds=120)
    li.s('essence', 'craft', 'Déchiffrer un grimoire', level=3, cost=[('page_dechiree', 3), ('lapis_lazuli', 4)], out=[('essence_arcanique', 2)])
    li.s('etoffe', 'craft', 'Relier un atlas des Arpenteurs', level=4, cost=[('page_dechiree', 4), ('leather', 2)], out=[('etoffe_arpenteurs', 1)])
    li.s('reliure', 'craft', 'Reliure de maître', 'Les archives complètes livrent leur savoir le plus précieux.', 20,
         cost=[('page_dechiree', 4), ('lapis_lazuli', 8)], out=[('experience_bottle', 32)], cooldown_seconds=300)
    li.done()
    entries = [{'id': ch, 'item': tb(ch), 'hint': key(f'collection.terres_brisees.chroniques.{ch}.hint', f'À restaurer à la bibliothèque niveau {SPREAD[lv]}.'),
                'text': f'book.terres_brisees.{ch}.text'} for ch, _, lv, _ in CHRONICLES]
    wr('collection/chroniques', {'name': key('collection.terres_brisees.chroniques', 'Chroniques'),
                                 'description': key('collection.terres_brisees.chroniques.description', 'Les chroniques restaurées à la bibliothèque.'),
                                 'icon': tb('chronique_fracture'), 'order': 4, 'requires': need('bibliotheque', 1), 'entries': entries,
                                 'reward': c(('diamond', 4), ('denier', 64))})

    # Observatory
    o = W('observatoire', 'Lisez le ciel et les éclats, et découvrez les secrets des donjons.', settings={'cooldown_per_level': 0.95})
    o.s('ciel', 'sky', 'Lire le ciel', 'Donne le jour, l’heure, la phase de la lune et la météo, et trace une carte céleste.',
        cost=[('paper', 2)], out=[('carte_celeste', 1)], cooldown_seconds=180)
    o.s('eclats', 'shards', 'Lire les éclats', 'Compte les éclats retrouvés et indique le plus proche qui manque.', cost=[('denier', 4)],
        icon='eclat_violet', cooldown_seconds=60)
    o.s('astrolabe', 'craft', 'Assembler un astrolabe', cost=[('gold_ingot', 4), ('copper_ingot', 4), ('compass', 1)], out=[('astrolabe', 1)])
    o.s('indice', 'clue', 'Chercher un indice de donjon', 'Révèle la position d’un donjon et la force de son gardien. Dès le niveau 3, un indice sur sa salle secrète.',
        2, cost=[('carte_celeste', 1), ('denier', 8)], icon='filled_map', cooldown_seconds=240)
    o.s('veille', 'craft', 'Veille astronomique', 'Une nuit d’observation rapporte de l’essence arcanique.', 3, cost=[('carte_celeste', 2)],
        out=[('essence_arcanique', 3)], cooldown_seconds=300)
    o.s('rouage', 'craft', 'Calibrer un rouage des Artisans', level=4, cost=[('copper_ingot', 8), ('redstone', 8), ('carte_celeste', 1)], out=[('rouage_artisans', 1)])
    o.s('lunette', 'clue', 'La grande lunette', 'Une observation précise qui rapporte aussi une trouvaille.', 5, cost=[('prisme', 1)],
        out=[('objet_inconnu', 3)], icon='spyglass', cooldown_seconds=600)
    o.s('atlas', 'craft', 'Atlas céleste', 'Assemble plusieurs cartes célestes en une seule veille.', 20,
        cost=[('paper', 8), ('glowstone_dust', 8)], out=[('carte_celeste', 4)], cooldown_seconds=300)
    o.done()

    # Arcane school
    e = W('ecole_des_arcanes', 'Apprenez les savoirs que l’école dévoile en grandissant, puis façonnez l’outil qui leur correspond.')
    e.s('essence', 'craft', 'Extraire de l’essence arcanique', cost=[('lapis_lazuli', 4), ('amethyst_shard', 2)], out=[('essence_arcanique', 2)])
    arcana = [('lumiere', 'Savoir de la lumière', 'baguette_lumiere', [('essence_arcanique', 4), ('glowstone_dust', 4), ('stick', 1)]),
              ('rappel', 'Savoir du rappel', 'orbe_rappel', [('essence_arcanique', 6), ('ender_pearl', 2), ('compass', 1)]),
              ('bond', 'Savoir du bond', 'sceptre_bond', [('essence_arcanique', 8), ('ender_pearl', 4), ('blaze_rod', 1)]),
              ('garde', 'Savoir de la garde', 'talisman_garde', [('essence_arcanique', 10), ('gold_ingot', 4), ('diamond', 1)]),
              ('tempete', 'Savoir de la tempête', 'grimoire_tempete', [('essence_arcanique', 12), ('noyau_instable', 1), ('book', 1)])]
    for i, (s, nm, tool, cost) in enumerate(arcana, 1):
        learned = e.s(f'savoir_{s}', 'learn', nm, f'Apprend à façonner : {ITEM_NAMES[tool][0]}.', i,
                      cost=[('essence_arcanique', 2 * i), ('book', 1)], icon='enchanted_book', effects=[fx('luck', 120)])
        e.s(tool, 'craft', ITEM_NAMES[tool][0], ITEM_NAMES[tool][1], i, cost=cost, out=[(tool, 1)], unlock=learned)
    e.s('etude_tempete', 'craft', 'Condenser la tempête', 'Condense un noyau instable pour le grimoire de tempête.', 5,
        cost=[('poussiere_eclat', 6), ('essence_arcanique', 4)], out=[('noyau_instable', 1)], unlock=r_tempete)
    e.s('essence_concentree', 'craft', 'Essence concentrée', 'Le secret des archimages pour concentrer l’essence.', 20,
        cost=[('lapis_lazuli', 8), ('amethyst_shard', 4)], out=[('essence_arcanique', 8)])
    e.done()

    # Sanctuary
    colors = ['blanc', 'orange', 'magenta', 'bleu_clair', 'jaune', 'vert_clair', 'rose', 'gris', 'gris_clair', 'cyan', 'violet', 'bleu', 'marron', 'vert', 'rouge', 'noir']
    boons = ['slow_falling', 'fire_resistance', 'luck', 'speed', 'haste', 'jump_boost', 'regeneration', 'resistance', 'night_vision',
             'water_breathing', 'slow_falling', 'dolphins_grace', 'haste', 'health_boost', 'strength', 'night_vision']
    sa = W('sanctuaire_des_fragments', 'Exposez les éclats, accordez-vous avec l’un d’eux et améliorez vos boussoles.',
           tables={'slots': curve(3, 16)}, settings={'harmony': 8}, attunements={col: fx(b) for col, b in zip(colors, boons)})
    sa.s('poussiere', 'craft', 'Préparer de la poussière d’accord', shards=1, cost=[('gold_ingot', 2)], out=[('poussiere_accord', 4)])
    sa.s('poussiere_fine', 'craft', 'Poussière d’accord raffinée', 'Une méthode révélée par le laboratoire.', 2, cost=[('poussiere_eclat', 2), ('gold_ingot', 1)],
         out=[('poussiere_accord', 4)], unlock=r_accord)
    sa.s('boussole', 'compass', 'Améliorer une boussole', 'Monte d’un rang la boussole tenue en main ou la moins améliorée, jusqu’au niveau du sanctuaire (rang 5 au plus).',
         cost=[('poussiere_accord', 2)], icon='boussole_violet')
    for col in colors:
        for kind in ('exhibit', 'retrieve', 'attune'):
            sa.s(f'{kind}_{col}', kind, {'exhibit': 'Exposer', 'retrieve': 'Reprendre', 'attune': 'S’accorder'}[kind],
                 'Recevez la bénédiction de cet éclat. Huit éclats exposés la renforcent.' if kind == 'attune' else '',
                 cost=[('poussiere_accord', 1)] if kind == 'attune' else None, icon=f'eclat_{col}', target=tb(col))
    sa.s('poussiere_abondante', 'craft', 'Poussière d’accord abondante', 'Recueille la poussière des fragments exposés.', 20,
         cost=[('poussiere_eclat', 2), ('gold_ingot', 2)], out=[('poussiere_accord', 8)])
    sa.done()

    # Small workshops of the older buildings.
    f = W('forge', 'Les forgerons affinent les métaux et préparent des équipements.')
    f.s('affiner_fer', 'craft', 'Affiner le fer', cost=[('raw_iron', 8), ('coal', 2)], out=[('iron_ingot', 12)])
    f.s('affiner_or', 'craft', 'Affiner l’or', level=6, cost=[('raw_gold', 8), ('coal', 2)], out=[('gold_ingot', 12)])
    f.s('armure', 'craft', 'Forger une armure de fer', level=10, cost=[('iron_ingot', 40)],
        out=[('iron_helmet', 1), ('iron_chestplate', 1), ('iron_leggings', 1), ('iron_boots', 1)])
    f.s('outils', 'craft', 'Outils de diamant', level=15, cost=[('diamond', 6), ('stick', 4)], out=[('diamond_pickaxe', 1), ('diamond_axe', 1), ('diamond_shovel', 1)])
    f.s('netherite', 'craft', 'Frapper la netherite', level=20, cost=[('netherite_scrap', 3), ('gold_ingot', 4)], out=[('netherite_ingot', 1)],
        cooldown_seconds=600)
    f.done()

    fm = W('ferme', 'La ferme transforme vos récoltes et vous nourrit.')
    fm.s('pain', 'craft', 'Cuire du pain', cost=[('wheat', 6)], out=[('bread', 4)])
    fm.s('repas', 'rest', 'Repas des champs', 'Un repas qui rend vos forces.', 6, cost=[('wheat', 8), ('carrot', 4)], icon='bread',
         cooldown_seconds=300, effects=[fx('haste', 120)])
    fm.s('compost', 'craft', 'Compost', level=10, cost=[('wheat_seeds', 16)], out=[('bone_meal', 16)])
    fm.s('carottes', 'craft', 'Carottes dorées', level=15, cost=[('carrot', 8), ('gold_nugget', 32)], out=[('golden_carrot', 8)])
    fm.s('moisson', 'craft', 'Grande moisson', 'La ferme achevée partage ses réserves.', 20, cost=[('denier', 20)],
         out=[('wheat', 32), ('carrot', 32), ('potato', 32), ('hay_block', 4)], cooldown_seconds=600)
    fm.done()

    mu = W('musee', 'Les conservateurs du musée échangent leurs trouvailles et restaurent des curiosités.')
    mu.s('vitrine', 'craft', 'Préparer des vitrines', cost=[('glass', 4), ('leather', 1)], out=[('item_frame', 4)])
    mu.s('expertise', 'identify', 'Expertise', 'Le musée examine un objet inconnu.', 6, cost=[('objet_inconnu', 1)], icon='objet_inconnu',
         loot=[('denier', 20, 3), ('page_dechiree', 3, 3), ('emerald', 6, 2), ('diamond', 1, 1)])
    mu.s('visite', 'rest', 'Visite guidée', 'Une visite inspirante.', 10, cost=[('denier', 8)], icon='painting', cooldown_seconds=300,
         effects=[fx('luck', 120), fx('speed', 60)])
    mu.s('antiquaire', 'craft', 'Vendre une antiquité', level=15, cost=[('objet_inconnu', 2)], out=[('denier', 48)])
    mu.s('don', 'craft', 'Don du conservateur', level=20, cost=[('page_dechiree', 6), ('denier', 20)], out=[('experience_bottle', 32), ('diamond', 2)],
         cooldown_seconds=600)
    mu.done()


# ------------------------------------------------------------------ items and finds

def use(item, power='none', **kw):
    wr(f'item_use/{item}', {'item': tb(item), 'power': power, **kw})


def items():
    use('ragout_cendres', effects=[fx('regeneration', 10)])
    use('biere_braise', effects=[fx('strength', 60)])
    use('tarte_petales', effects=[fx('speed', 90)])
    use('chope_givre', effects=[fx('fire_resistance', 90)])
    use('ration_soldat', effects=[fx('resistance', 60)])
    use('baie_braise', effects=[fx('fire_resistance', 10)])
    use('remede', 'heal', amount=8)
    use('grand_remede', 'heal', amount=20, effects=[fx('regeneration', 15, 1)])
    use('antidote', 'cure')
    use('antidote_majeur', 'cure', amount=8, effects=[fx('resistance', 60), fx('absorption', 120)])
    use('infusion_feu', effects=[fx('strength', 300), fx('fire_resistance', 300)])
    use('infusion_eau', effects=[fx('water_breathing', 300), fx('dolphins_grace', 300)])
    use('infusion_terre', effects=[fx('haste', 300, 1), fx('resistance', 300)])
    use('infusion_air', effects=[fx('speed', 300, 1), fx('jump_boost', 300, 1)])
    use('baguette_lumiere', 'light', radius=24, cooldown_seconds=10, effects=[fx('night_vision', 120)])
    use('orbe_rappel', 'recall', destination=tb('mairie'), cooldown_seconds=120)
    use('sceptre_bond', 'blink', radius=10, cooldown_seconds=3)
    use('talisman_garde', 'ward', radius=10, cooldown_seconds=60, effects=[fx('resistance', 30), fx('absorption', 60, 1)])
    use('grimoire_tempete', 'storm', radius=12, amount=10, cooldown_seconds=20)
    use('astrolabe', 'sky', cooldown_seconds=5)
    use('carte_celeste', 'shards')
    for ch, *_ in CHRONICLES:
        use(ch, 'read', text=f'book.terres_brisees.{ch}.text', page=tb(ch))
    for k, (n, tip) in ITEM_NAMES.items():
        key(f'item.terres_brisees.{k}', n)
        key(f'tooltip.terres_brisees.{k}', tip)
    for cr in CROP_BIOMES:
        n = ITEM_NAMES[cr][0]
        key(f'item.terres_brisees.graines_{cr}', f'Graines : {n}')
        key(f'block.terres_brisees.culture_{cr}', n)
    key('block.terres_brisees.verre_eclat', 'Verre d’éclat')


def find(fid, kind, targets, item, chance, biomes=(), count=1, requires=None):
    d = {'type': kind, 'targets': [t if t.startswith('#') else mc(t) for t in targets], 'chance': chance, 'item': tb(item), 'count': count}
    if biomes:
        d['biomes'] = [tb(b) for b in biomes]
    if requires:
        d['requires'] = need(*requires)
    wr(f'find/{fid}', d)


def finds():
    monsters = ['zombie', 'skeleton', 'spider', 'creeper', 'husk', 'stray', 'drowned', 'witch', 'enderman', 'pillager', 'blaze', 'wither_skeleton']
    ores = ['#minecraft:coal_ores', '#minecraft:iron_ores', '#minecraft:copper_ores', '#minecraft:gold_ores', '#minecraft:redstone_ores',
            '#minecraft:lapis_ores', '#minecraft:diamond_ores', '#minecraft:emerald_ores']
    find('objet_inconnu_monstres', 'kill', monsters, 'objet_inconnu', 0.06, requires=('mairie', 15))
    find('objet_inconnu_minerais', 'break', ores, 'objet_inconnu', 0.03, requires=('mairie', 15))
    find('page_monstres', 'kill', monsters, 'page_dechiree', 0.1, requires=('mairie', 20))
    find('page_minerais', 'break', ores, 'page_dechiree', 0.04, requires=('mairie', 20))
    find('essence_minerais', 'break', ['#minecraft:lapis_ores', 'amethyst_cluster'], 'essence_arcanique', 0.25, requires=('mairie', 25))
    find('essence_vallee', 'kill', monsters, 'essence_arcanique', 0.3, ['vallee_arcanique'], requires=('mairie', 25))
    plants = ['short_grass', 'tall_grass', 'fern', 'large_fern', '#minecraft:flowers', '#minecraft:leaves', 'grass_block', 'dirt', 'sand',
              'red_sand', 'snow_block', 'snow', 'netherrack', 'stone', 'podzol', 'coarse_dirt', 'mycelium', 'moss_block', 'mud', 'rooted_dirt']
    for cr, biomes in CROP_BIOMES.items():
        find(f'graines_{cr}', 'break', plants, f'graines_{cr}', 0.08, biomes, requires=('ferme', 1))


def achievements():
    for a, t, d, icon, counter, n in [
            ('atelier_recherches', 'Chercheur acharné', 'Menez 5 recherches au laboratoire.', 'lentille_analyse', 'research', 5),
            ('atelier_experiences', 'Expériences réussies', 'Réussissez 5 expériences sur les éclats.', 'noyau_instable', 'experiment_ok', 5),
            ('atelier_marche', 'Négociant', 'Concluez 50 échanges au marché.', 'denier', 'atelier_marche', 50),
            ('atelier_taverne', 'Pilier de taverne', 'Remplissez 10 contrats de taverne.', 'biere_braise', 'contract', 10),
            ('atelier_arcanes', 'Archimage', 'Apprenez 5 savoirs arcaniques.', 'grimoire_tempete', 'learn', 5),
            ('atelier_sanctuaire', 'Harmonie des fragments', 'Exposez 8 éclats en même temps au sanctuaire.', 'eclat_violet', 'exhibited_max', 8),
            ('atelier_recoltes', 'Moisson des cendres', 'Faites 50 récoltes de cultures brisées.', 'ble_cendres', 'harvest', 50),
            ('atelier_garde', 'Remparts vivants', 'Installez 4 postes de garde.', 'banniere_garde', 'guard', 4)]:
        achievement(a, t, d, 'challenge', icon, 'workshop', counter, n)
    achievement('collection_chroniques', 'Chroniques complètes', 'Confiez les six chroniques à la collection.', 'challenge',
                'chronique_coeur', 'collection', tb('chroniques'), 1)


GUI = {
    'title': 'Ateliers du village', 'button': 'Ateliers', 'open': 'Ouvrir l’atelier', 'unbuilt': 'Non construit',
    'known': 'Acquis', 'hidden': 'Inconnu', 'hidden_name': 'Recette inconnue', 'hidden_from': 'Révélée par : %s',
    'needs': '%s niv. %s', 'harvest': 'Récolter', 'pick_shard': 'Choisissez un éclat à exposer ou avec lequel vous accorder.',
    'attuned': 'Accordé', 'attune_effect': 'Accord : %s',
    'status.market': 'Jour %s · Vous avez %s denier(s)', 'status.guards': 'Postes de garde : %s/%s · Défense : %s blocs',
    'status.alarm': 'Alarme : %s s', 'status.exhibits': 'Éclats exposés : %s/%s', 'status.attuned': 'Accord : %s',
    'status.plots': 'Bacs occupés : %s/%s', 'status.research': 'Recherches : %s/%s', 'status.known': 'Savoirs appris : %s/%s',
    'tip.shards': '− %s éclat(s) de n’importe quelle couleur', 'tip.chance': 'Chance de réussite : %s %%', 'tip.grow': 'Pousse en %s',
}
KINDS = {'craft': 'Fabriquer', 'identify': 'Identifier', 'research': 'Chercher', 'experiment': 'Tenter', 'learn': 'Apprendre',
         'buy': 'Acheter', 'sell': 'Vendre', 'contract': 'Livrer', 'rumor': 'Écouter', 'rest': 'Se reposer', 'round': 'Offrir',
         'hunt': 'Accepter', 'alarm': 'Sonner', 'guard': 'Installer', 'sky': 'Observer', 'shards': 'Observer', 'clue': 'Chercher',
         'exhibit': 'Exposer cet éclat', 'retrieve': 'Reprendre', 'attune': 'S’accorder', 'compass': 'Améliorer', 'lore': 'Restaurer',
         'grow': 'Planter', 'fertilize': 'Fertiliser'}
MSG = {
    'locked': 'Il faut %s au niveau %s.', 'unknown': 'Cette recette n’a pas encore été découverte.',
    'not_offered': 'Ce contrat n’est plus affiché.', 'cooldown': 'Patientez encore %s s.', 'reputation_low': 'Il faut %s de réputation auprès de cette faction.',
    'missing_shards': 'Il faut %s éclat(s).', 'already_known': 'C’est déjà connu.', 'no_dungeon': 'Aucun donjon n’est connu pour l’instant.',
    'crafted': 'Vous obtenez %s.', 'identified': 'L’objet inconnu était en réalité : %s.',
    'researched': '%s terminée. Recette révélée : %s.', 'researched_alone': '%s terminée.',
    'experiment_ok': '%s réussie ! Vous obtenez %s.', 'experiment_failed': '%s ratée… Il ne reste que %s.',
    'learned': 'Vous avez appris : %s.', 'bought': 'Acheté : %s pour %s denier(s).', 'sold': 'Vendu : %s pour %s denier(s).',
    'contract_done': '%s rempli. Récompense : %s.',
    'rumor': 'On murmure que %s se cache dans le biome %s, gardé par %s.', 'rumor_where': 'Ce serait vers le %s, à environ %s blocs.',
    'rumor_dimension': 'Il faudrait aller vers %s.', 'rumor_ability': 'On dit que son gardien %s.', 'rumor_effect': 'Ses coups infligent %s.',
    'rested': 'Vous vous êtes reposé. Vos forces sont revenues.', 'round': 'Vous offrez une tournée à %s : +%s de réputation.',
    'hunt': 'Chasse acceptée : %s. Vainquez %s × %s.', 'hunt_running': 'Cette chasse est en cours : %s/%s.',
    'alarm': 'L’alarme sonne ! Le village se défend pendant %s s.', 'guards_full': 'Tous les postes de garde sont occupés (%s).',
    'guard': 'Poste de garde installé (%s/%s).', 'guard_name': 'Garde du village %s',
    'sky': 'Jour %s, %s. Lune : %s. %s', 'sky.dawn': 'à l’aube', 'sky.day': 'en plein jour', 'sky.dusk': 'au crépuscule', 'sky.night': 'en pleine nuit',
    'weather.clear': 'Le ciel restera dégagé environ %s min.', 'weather.rain': 'La pluie durera encore environ %s min.',
    'weather.storm': 'L’orage grondera encore environ %s min.',
    'shards': 'Éclats retrouvés : %s/%s.', 'shards_nearest': 'Le plus proche qui manque est %s, vers le %s à %s blocs.',
    'clue': '%s se trouve vers %s, en X %s et Z %s. %s y veille avec %s points de vie et %s garde(s).',
    'clue_room': 'Salle secrète : %s',
    'already_exhibited': 'Cet éclat est déjà exposé.', 'slots_full': 'Le sanctuaire est plein (%s éclats).', 'not_exhibited': 'Cet éclat n’est pas exposé.',
    'exhibited': '%s est exposé (%s/%s).', 'retrieved': 'Vous reprenez %s.', 'attuned': 'Vous êtes accordé avec %s : %s.',
    'no_compass': 'Aucune boussole d’éclat à améliorer jusqu’au rang %s.', 'compass_upgraded': '%s atteint le rang %s. %s',
    'compass_tier.1': 'Elle révèle les coordonnées du donjon.', 'compass_tier.2': 'Elle pointe aussi depuis une autre dimension.',
    'compass_tier.3': 'Elle décrit le gardien et la salle secrète.', 'compass_tier.4': 'Elle vous donne de la vitesse.',
    'compass_tier.5': 'Elle vous donne vision nocturne et résistance.',
    'compass_coords': '%s : X %s, Y %s, Z %s, vers le %s.', 'compass_boss': 'Gardien : %s (%s points de vie).',
    'lore': '%s restaurée et inscrite dans le livre.', 'plots_full': 'Tous vos bacs sont occupés (%s).',
    'planted': '%s : la culture sera prête dans %s s.', 'growing': 'La culture pousse encore : %s s.', 'harvested': 'Récolte : %s.',
    'no_crops': 'Aucune culture en croissance dans la serre.', 'fertilized': '%s culture(s) ont avancé.',
    'no_village': 'La mairie n’est pas encore bâtie.', 'no_room': 'Pas assez de place pour bondir.', 'no_target': 'Aucun monstre à proximité.',
}
DIRS = ['nord', 'nord-est', 'est', 'sud-est', 'sud', 'sud-ouest', 'ouest', 'nord-ouest']
MOONS = ['pleine lune', 'gibbeuse décroissante', 'dernier quartier', 'dernier croissant', 'nouvelle lune', 'premier croissant',
         'premier quartier', 'gibbeuse croissante']
ABILITIES = {'leap': 'bondit sur ses proies', 'blink': 'se téléporte', 'pull': 'attire ses ennemis', 'nova': 'libère une onde de choc',
             'strike': 'frappe avec une force terrible', 'heal': 'se soigne', 'summon': 'appelle des renforts', 'volley': 'lance des salves'}


def texts():
    for k, v in GUI.items():
        key(f'gui.terres_brisees.workshop.{k}', v)
    for k, v in KINDS.items():
        key(f'gui.terres_brisees.workshop.kind.{k}', v)
    for k, v in MSG.items():
        key(f'message.terres_brisees.workshop.{k}', v)
    for i, v in enumerate(DIRS):
        key(f'message.terres_brisees.workshop.dir.{i}', v)
    for i, v in enumerate(MOONS):
        key(f'message.terres_brisees.workshop.moon.{i}', v)
    for k, v in ABILITIES.items():
        key(f'message.terres_brisees.workshop.ability.{k}', v)
    key('tooltip.terres_brisees.compass_tier', 'Accordée au rang %s')


def main():
    assets.main()
    buildings()
    existing()
    workshops()
    treasures()
    items()
    finds()
    achievements()
    texts()
    lang(L)


if __name__ == '__main__':
    main()
