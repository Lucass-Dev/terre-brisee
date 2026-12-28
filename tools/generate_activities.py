"""Génère les activités secondaires : factions, métiers, contrats de chasse et boss optionnels."""
from schematic_io import lang, mc, tb, wr
import generate_bosses

L = {}


def key(k, text):
    k = f'activity.terres_brisees.{k}'
    L[k] = text
    return k


def items(*pairs):
    return [{'item': mc(i), 'count': n} for i, n in pairs]


def req(b, l):
    return [{'building': tb(b), 'level': l}]


RANKS = [(0, 'Étranger'), (30, 'Connaissance'), (80, 'Allié'), (160, 'Ami fidèle'), (300, 'Héros')]
for r, n in RANKS:
    key(f'rank.{r}', n)

# ------------------------------------------------------------------ factions
FACTIONS = [
    ('gardiens', 'Gardiens de l’Aube', 'Une confrérie de sentinelles qui veille sur les routes autour du village.',
     'iron_sword', 'Capitaine Aubin', 'weaponsmith', -8, 1,
     [('Ravitaillement des sentinelles', 0, [('bread', 16)], 10, [('iron_ingot', 4)]),
      ('Flèches pour la garde', 0, [('arrow', 32)], 10, [('emerald', 3)]),
      ('Trophées de la nuit', 0, [('bone', 16), ('rotten_flesh', 16)], 12, [('golden_carrot', 6)]),
      ('Armures de rechange', 80, [('iron_ingot', 16)], 20, [('diamond', 1)]),
      ('Éclat des remparts', 160, [('diamond', 3)], 30, [('golden_apple', 1)])],
     [(30, [('emerald', 4)], [('arrow', 32)]), (80, [('emerald', 8)], [('golden_apple', 1)]),
      (160, [('emerald', 16)], [('diamond', 3)]), (300, [('emerald', 32)], [('netherite_scrap', 1)])]),
    ('moissonneurs', 'Moissonneurs', 'Des paysans et des cueilleurs qui nourrissent les villages alentour.',
     'wheat', 'Mère Ysolde', 'farmer', -3, 1,
     [('Semences pour le printemps', 0, [('wheat_seeds', 32)], 10, [('bread', 8)]),
      ('Réserves d’hiver', 0, [('wheat', 32)], 10, [('emerald', 3)]),
      ('Engrais des champs', 0, [('bone_meal', 16)], 10, [('carrot', 8), ('potato', 8)]),
      ('Festin de la moisson', 80, [('pumpkin', 8), ('melon', 4)], 20, [('golden_carrot', 12)]),
      ('Miel des vergers', 160, [('honey_bottle', 4)], 30, [('experience_bottle', 8)])],
     [(30, [('emerald', 3)], [('bone_meal', 32)]), (80, [('emerald', 6)], [('golden_carrot', 16)]),
      (160, [('emerald', 12)], [('hay_block', 8)]), (300, [('emerald', 24)], [('enchanted_golden_apple', 1)])]),
    ('artisans', 'Guilde des Artisans', 'Forgerons et maçons qui façonnent les outils et les pierres du village.',
     'anvil', 'Maître Bram', 'toolsmith', 3, 1,
     [('Charbon pour la forge', 0, [('coal', 24)], 10, [('iron_ingot', 4)]),
      ('Cuivre des ateliers', 0, [('copper_ingot', 16)], 10, [('emerald', 3)]),
      ('Pierres de taille', 0, [('stone_bricks', 32)], 12, [('iron_ingot', 6)]),
      ('Or des orfèvres', 80, [('gold_ingot', 12)], 20, [('diamond', 1)]),
      ('Cristaux d’améthyste', 160, [('amethyst_shard', 24)], 30, [('diamond', 2)])],
     [(30, [('emerald', 4)], [('iron_ingot', 8)]), (80, [('emerald', 8)], [('gold_ingot', 8)]),
      (160, [('emerald', 14)], [('amethyst_shard', 32)]), (300, [('emerald', 32)], [('netherite_scrap', 1)])]),
    ('arpenteurs', 'Arpenteurs', 'Explorateurs et cartographes partis relever les terres brisées.',
     'compass', 'Exploratrice Lise', 'cartographer', 8, 5,
     [('Papier pour les cartes', 0, [('paper', 24)], 10, [('emerald', 3)]),
      ('Provisions de route', 0, [('cooked_beef', 12)], 12, [('iron_ingot', 4)]),
      ('Lanternes des expéditions', 0, [('torch', 32)], 10, [('lapis_lazuli', 8)]),
      ('Perles du voyage', 80, [('ender_pearl', 4)], 20, [('diamond', 1)]),
      ('Souvenirs du Nether', 160, [('blaze_rod', 6)], 30, [('experience_bottle', 12)])],
     [(30, [('emerald', 4)], [('ender_pearl', 2)]), (80, [('emerald', 8)], [('experience_bottle', 8)]),
      (160, [('emerald', 14)], [('blaze_rod', 6)]), (300, [('emerald', 28)], [('totem_of_undying', 1)])]),
]

for i, (fid, name, desc, icon, npc, prof, off, lvl, requests, trades) in enumerate(FACTIONS):
    wr(f'faction/{fid}', {
        'name': key(f'faction.{fid}', name), 'description': key(f'faction.{fid}.desc', desc), 'icon': mc(icon), 'order': i,
        'requires': req('mairie', lvl),
        'npc': {'name': key(f'faction.{fid}.npc', npc), 'building': tb('mairie'), 'profession': mc(prof), 'offset': off},
        'ranks': [{'reputation': r, 'name': f'activity.terres_brisees.rank.{r}'} for r, _ in RANKS],
        'requests': [{'name': key(f'faction.{fid}.request.{j}', n), 'reputation': rep, 'items': items(*it), 'gain': g,
                      'reward': items(*rw)} for j, (n, rep, it, g, rw) in enumerate(requests)],
        'trades': [{'reputation': rep, 'cost': items(*c), 'reward': items(*r)} for rep, c, r in trades],
    })

# ------------------------------------------------------------------ professions
XP = [0, 50, 150, 350, 700, 1200, 2000, 3200]
BONUS = [0, 0.10, 0.15, 0.20, 0.25, 0.30, 0.40, 0.50]


def src(t, targets, xp, **kw):
    return {'type': t, 'targets': [x if x.startswith('#') else mc(x) for x in targets], 'xp': xp, **kw}


ORES_COMMON = ['#minecraft:coal_ores', '#minecraft:copper_ores']
ORES_MID = ['#minecraft:iron_ores', '#minecraft:redstone_ores', '#minecraft:lapis_ores', 'nether_quartz_ore', 'nether_gold_ore']
ORES_RARE = ['#minecraft:gold_ores', '#minecraft:diamond_ores', '#minecraft:emerald_ores', 'ancient_debris']
HOSTILE = ['zombie', 'husk', 'drowned', 'skeleton', 'stray', 'bogged', 'spider', 'cave_spider', 'creeper', 'witch', 'slime',
           'pillager', 'vindicator', 'phantom', 'enderman', 'blaze', 'wither_skeleton', 'magma_cube', 'hoglin', 'piglin',
           'zombified_piglin', 'guardian', 'ghast', 'breeze', 'shulker', 'zombie_villager', 'evoker', 'ravager']
GAME = ['cow', 'pig', 'sheep', 'chicken', 'rabbit']

PROFESSIONS = [
    ('mineur', 'Mineur', 'Gagne de l’expérience en extrayant des minerais. Bonus : minerais en double et célérité.',
     'iron_pickaxe', 'haste',
     [src('break', ORES_COMMON, 5, ignore_same_drop=True), src('break', ORES_MID, 8, ignore_same_drop=True),
      src('break', ORES_RARE, 15, ignore_same_drop=True)], [('iron_ingot', 4), ('diamond', 1)]),
    ('bucheron', 'Bûcheron', 'Gagne de l’expérience en abattant des arbres. Bonus : bûches en double et célérité.',
     'iron_axe', 'haste', [src('break', ['#minecraft:overworld_natural_logs', 'crimson_stem', 'warped_stem'], 2)],
     [('oak_sapling', 8), ('emerald', 4)]),
    ('fermier', 'Fermier', 'Gagne de l’expérience en récoltant des cultures mûres. Bonus : récoltes en double et vitesse.',
     'iron_hoe', 'speed',
     [src('break', ['wheat', 'carrots', 'potatoes', 'beetroots'], 3, mature=True), src('break', ['melon', 'pumpkin'], 4)],
     [('bone_meal', 16), ('golden_carrot', 8)]),
    ('chasseur', 'Chasseur', 'Gagne de l’expérience en abattant monstres et gibier. Bonus : butin en double et force.',
     'bow', 'strength', [src('kill', HOSTILE, 6), src('kill', GAME, 2)], [('arrow', 32), ('golden_apple', 1)]),
    ('pecheur', 'Pêcheur', 'Gagne de l’expérience en pêchant. Bonus : prises en double et respiration aquatique.',
     'fishing_rod', 'water_breathing', [src('fish', [], 8)], [('cooked_cod', 8), ('emerald', 4)]),
    ('forgeron', 'Forgeron', 'Gagne de l’expérience en fondant des métaux et en forgeant des outils. Bonus : lingots en double et résistance au feu.',
     'blast_furnace', 'fire_resistance',
     [src('smelt', ['iron_ingot', 'gold_ingot', 'copper_ingot', 'netherite_scrap'], 2),
      src('craft', ['#minecraft:pickaxes', '#minecraft:axes', '#minecraft:swords', '#minecraft:shovels', '#minecraft:hoes'], 10)],
     [('iron_ingot', 6), ('diamond', 1)]),
]

for i, (pid, name, desc, icon, effect, sources, rewards) in enumerate(PROFESSIONS):
    levels = []
    for n, xp in enumerate(XP):
        lv = {'xp': xp, 'bonus': BONUS[n]}
        if n >= 1:
            lv['effect'] = mc(effect)
            lv['amplifier'] = 1 if n >= 6 and effect in ('haste', 'speed') else 0
            r = rewards[1] if n % 2 == 0 else rewards[0]
            lv['reward'] = items((r[0], r[1] * (1 + n // 3)))
        levels.append(lv)
    wr(f'profession/{pid}', {'name': key(f'profession.{pid}', name), 'description': key(f'profession.{pid}.desc', desc),
                             'icon': mc(icon), 'order': i, 'requires': req('mairie', 1), 'sources': sources, 'levels': levels})

# ------------------------------------------------------------------ contracts
CONTRACTS = [
    ('morts_errants', 'Les morts errants', 'Des zombies rôdent près des chemins. Nettoyez les environs.', 'zombie', 5, 1,
     [('emerald', 4), ('iron_ingot', 4)], 'gardiens', 10),
    ('archers_des_bois', 'Archers des bois', 'Des squelettes tirent sur les voyageurs depuis la lisière.', 'skeleton', 5, 1,
     [('emerald', 4), ('arrow', 32)], 'gardiens', 10),
    ('toiles_du_grenier', 'Toiles du grenier', 'Des araignées ont envahi les granges des moissonneurs.', 'spider', 5, 1,
     [('emerald', 3), ('bread', 8)], 'moissonneurs', 10),
    ('poudre_aux_champs', 'Poudre aux champs', 'Des creepers menacent les cultures. Éliminez-les avant qu’ils n’explosent.', 'creeper', 4, 5,
     [('emerald', 6), ('gunpowder', 8)], 'moissonneurs', 12),
    ('gibier_du_festin', 'Gibier du festin', 'Les cuisines du village ont besoin de viande fraîche.', 'cow', 6, 1,
     [('emerald', 3), ('leather', 6)], 'moissonneurs', 8),
    ('noyes_de_la_rive', 'Les noyés de la rive', 'Des noyés remontent la rivière et attaquent les pêcheurs.', 'drowned', 4, 10,
     [('emerald', 6), ('copper_ingot', 12)], 'arpenteurs', 12),
    ('pillards_des_routes', 'Pillards des routes', 'Des pillards rançonnent les convois de la guilde.', 'pillager', 5, 10,
     [('emerald', 8), ('diamond', 1)], 'artisans', 15),
    ('ombres_de_la_nuit', 'Ombres de la nuit', 'Des endermen emportent les pierres des ateliers.', 'enderman', 4, 20,
     [('emerald', 10), ('ender_pearl', 4)], 'artisans', 15),
    ('sorcieres_du_marais', 'Sorcières du marais', 'Des sorcières empoisonnent les puits.', 'witch', 2, 20,
     [('emerald', 8), ('redstone', 16)], 'arpenteurs', 15),
    ('flammes_du_nether', 'Flammes du Nether', 'Les blazes d’une forteresse bloquent le passage des arpenteurs.', 'blaze', 5, 30,
     [('emerald', 12), ('blaze_rod', 4)], 'arpenteurs', 20),
    ('os_noirs', 'Os noirs', 'Des squelettes wither gardent les couloirs d’une forteresse.', 'wither_skeleton', 5, 40,
     [('emerald', 14), ('diamond', 2)], 'gardiens', 20),
    ('carapaces_de_lend', 'Carapaces de l’End', 'Des shulkers défendent les cités de l’End.', 'shulker', 3, 60,
     [('emerald', 16), ('shulker_shell', 2)], 'arpenteurs', 25),
]
for i, (cid, name, desc, target, n, lvl, reward, fac, rep) in enumerate(CONTRACTS):
    wr(f'contract/{cid}', {'name': key(f'contract.{cid}', name), 'description': key(f'contract.{cid}.desc', desc), 'order': i,
                           'requires': req('mairie', lvl), 'target': mc(target), 'count': n, 'reward': items(*reward),
                           'cooldown_seconds': 300, 'faction': tb(fac), 'reputation': rep})

# ------------------------------------------------------------------ optional bosses
BOSSES = [
    dict(id='loup_des_brumes', name='Loup des brumes', desc='Une bête légendaire qui hante les forêts. Une offrande de viande l’attire.',
         icon='bone', body='beast', colors=((90, 95, 110), (150, 155, 170), (60, 65, 80), (140, 220, 255), (40, 40, 50)),
         color='gris', lvl=1, dim='minecraft:overworld', offering=[('beef', 8), ('bone', 8)], health=80, damage=5, speed=0.32,
         armor=2, scale=1.3, ability=('leap', 120, 6, 3), minion='zombie', minions=1, fac='gardiens', rep=20,
         loot=[('diamond', 2, 2), ('emerald', 6, 10), ('iron_ingot', 8, 12), ('golden_apple', 1, 1)]),
    dict(id='colosse_des_moissons', name='Colosse des moissons', desc='Un géant de paille et de racines réveillé par une offrande de récoltes.',
         icon='hay_block', body='treant', colors=((150, 110, 50), (220, 180, 70), (110, 140, 40), (255, 200, 80), (80, 60, 30)),
         color='jaune', lvl=10, dim='minecraft:overworld', offering=[('hay_block', 4), ('pumpkin', 4)], health=120, damage=6,
         speed=0.24, armor=4, scale=1.2, ability=('nova', 160, 6, 5), minion='spider', minions=2, fac='moissonneurs', rep=25,
         loot=[('diamond', 2, 3), ('golden_carrot', 12, 16), ('emerald', 8, 12), ('experience_bottle', 8, 12)]),
    dict(id='forgeron_dechu', name='Forgeron déchu', desc='Un ancien maître de la guilde, consumé par la forge. Le métal l’appelle.',
         icon='anvil', body='brute', colors=((80, 70, 70), (160, 90, 50), (50, 45, 45), (255, 140, 40), (30, 30, 30)),
         color='orange', lvl=20, dim='minecraft:overworld', offering=[('iron_ingot', 16), ('gold_ingot', 8)], health=160, damage=8,
         speed=0.26, armor=8, scale=1.2, ability=('strike', 140, 8, 3), minion='skeleton', minions=2, fac='artisans', rep=30,
         loot=[('diamond', 3, 4), ('gold_ingot', 12, 16), ('iron_ingot', 16, 24), ('netherite_scrap', 1, 1)]),
    dict(id='spectre_des_cartes', name='Spectre des cartes', desc='L’ombre d’un explorateur perdu dans le Nether.',
         icon='map', body='reaper', colors=((60, 50, 80), (180, 170, 200), (40, 30, 60), (200, 120, 255), (25, 20, 35)),
         color='violet', lvl=30, dim='minecraft:the_nether', offering=[('blaze_rod', 4), ('ender_pearl', 4)], health=200, damage=9,
         speed=0.3, armor=6, scale=1.3, ability=('blink', 120, 8, 8), minion='wither_skeleton', minions=2, fac='arpenteurs', rep=35,
         loot=[('diamond', 4, 5), ('netherite_scrap', 1, 2), ('blaze_rod', 6, 10), ('totem_of_undying', 1, 1)]),
]


def entry(i, a, b, w=1):
    return {'type': 'minecraft:item', 'name': mc(i), 'weight': w,
            'functions': [{'function': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': a, 'max': b}}]}


for i, b in enumerate(BOSSES):
    bid = b['id']
    generate_bosses.make({'c': 'optionnel_' + bid, 'colors': b['colors'], 'body': b['body']})
    first, rest = b['loot'][0], b['loot'][1:]
    wr(f'loot_table/optional_boss/{bid}', {'type': 'minecraft:chest', 'pools': [
        {'rolls': 1, 'entries': [entry(*first)]},
        {'rolls': {'type': 'minecraft:uniform', 'min': 2, 'max': 3}, 'entries': [entry(*e) for e in rest]}],
        'random_sequence': tb(f'optional_boss/{bid}')})
    kind, interval, power, radius = b['ability']
    wr(f'optional_boss/{bid}', {
        'description': key(f'boss.{bid}.desc', b['desc']), 'icon': mc(b['icon']), 'order': i, 'requires': req('mairie', b['lvl']),
        'dimension': b['dim'], 'color': b['color'], 'offering': items(*b['offering']), 'cooldown_seconds': 600,
        'village_distance': 48, 'faction': tb(b['fac']), 'reputation': b['rep'],
        'loot_preview': items(*[(x[0], x[1]) for x in b['loot']]),
        'boss': {'name': key(f'boss.{bid}', b['name']), 'model': tb('gardien_optionnel_' + bid), 'scale': b['scale'],
                 'health': b['health'], 'damage': b['damage'], 'speed': b['speed'], 'armor': b['armor'],
                 'scaling': {'health': 0.08, 'damage': 0.04, 'loot_rolls': 0.25}, 'enrage_at': 0.5,
                 'slam': {'interval': 140, 'radius': 4, 'damage': b['damage']},
                 'minion': mc(b['minion']), 'minions': b['minions'], 'loot_table': tb(f'optional_boss/{bid}'),
                 'ability': {'type': kind, 'interval': interval, 'power': power, 'radius': radius}},
    })

UI = {
    'section.factions': 'Factions', 'section.professions': 'Métiers', 'section.contracts': 'Contrats de chasse',
    'section.bosses': 'Boss optionnels', 'empty': 'Rien pour le moment.', 'locked': 'Verrouillé',
    'reputation': 'Réputation : %s (%s)', 'request': '%s (+%s)', 'fulfill': 'Livrer', 'reward': 'Récompense',
    'trades': 'Échanges', 'trade': 'Échanger', 'needs_reputation': 'Réputation %s',
    'level': 'Niveau %s', 'level_active': 'Niveau %s · actif', 'level_of': 'Niveau %s / %s', 'max_level': 'Niveau maximal',
    'bonus_current': 'Bonus actuel', 'bonus_next': 'Au niveau %s', 'no_bonus': 'Aucun bonus pour l’instant.',
    'bonus_drop': '%s %% de chances de récolte en double', 'bonus_effect': 'Effet permanent : %s %s',
    'profession_active': 'C’est votre métier actuel.', 'choose': 'Choisir ce métier', 'switch': 'Passer à ce métier',
    'contract_progress': 'En cours %s/%s', 'cooldown': 'Disponible dans %s', 'available': 'Disponible',
    'gain_faction': '+%s de réputation : %s', 'contracts_done': 'Contrats accomplis : %s',
    'abandon': 'Abandonner le contrat', 'contract_busy': 'Un autre contrat est en cours', 'accept_contract': 'Accepter le contrat',
    'boss_active': 'Déjà invoqué', 'victories': 'Victoires : %s', 'boss_stats': '%s PV · %s dégâts',
    'boss_where': 'Lieu : %s, à %s blocs du village', 'offering': 'Offrande', 'loot': 'Butin',
    'summon': 'Invoquer', 'summon_title': 'Invoquer un boss', 'summon_confirm': 'Consommer l’offrande et invoquer %s près de vous ?',
}
MSG = {
    'locked': 'Cette activité n’est pas encore débloquée.', 'reputation': '%s : +%s de réputation (%s).',
    'rank_up': '%s vous considère désormais comme %s.', 'reputation_low': 'Il faut %s de réputation pour cet échange.',
    'profession_chosen': 'Vous exercez désormais le métier de %s.',
    'profession_level': '%s passe au niveau %s : %s %% de chances de récolte en double.',
    'contract_progress': '%s : %s/%s', 'contract_done': 'Contrat de chasse accompli : %s. La récompense vous a été remise.',
    'contract_busy': 'Vous avez déjà un contrat de chasse en cours.', 'cooldown': 'Disponible dans %s secondes.',
    'contract_accepted': 'Contrat de chasse accepté : %s.', 'boss_active': 'Ce boss a déjà été invoqué.',
    'boss_dimension': 'Ce boss ne peut pas être invoqué dans cette dimension.',
    'boss_peaceful': 'Aucun boss ne peut apparaître en difficulté paisible.',
    'boss_village': 'Éloignez-vous d’au moins %s blocs du village pour invoquer ce boss.',
    'boss_space': 'Il n’y a pas assez de place autour de vous pour invoquer ce boss.',
    'boss_summoned': '%s a invoqué %s !', 'boss_defeated': '%s a été vaincu ! Son butin est tombé.',
}
L.update({f'gui.terres_brisees.activity.{k}': v for k, v in UI.items()})
L.update({f'message.terres_brisees.activity.{k}': v for k, v in MSG.items()})
L['gui.terres_brisees.tab.activities'] = 'Activités'
L['entity.terres_brisees.boss_optionnel'] = 'Boss optionnel'
lang(L)
