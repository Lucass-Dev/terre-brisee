#!/usr/bin/env python3
"""Génère le combat final, les collections du musée, les salles secrètes et les succès serveur."""
import json
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from schematic_io import ROOT, D, tb, mc, rd, wr, lang, write_nbt, Build
import generate_bosses

A = ROOT / 'assets/terres_brisees'
L = {}
LANG = json.loads((A / 'lang/fr_fr.json').read_text(encoding='utf-8'))

COLORS = [
    ('blanc', 0xF2F2F2), ('orange', 0xF9801D), ('magenta', 0xC74EBD), ('bleu_clair', 0x3AB3DA),
    ('jaune', 0xFED83D), ('vert_clair', 0x80C71F), ('rose', 0xF38BAA), ('gris', 0x6B7478),
    ('gris_clair', 0xB4B4AE), ('cyan', 0x169C9C), ('violet', 0x8932B8), ('bleu', 0x3C44AA),
    ('marron', 0x835432), ('vert', 0x3F8F2A), ('rouge', 0xC0302A), ('noir', 0x2A2A33),
]


def key(k, v):
    L[k] = v
    return k


def items(*pairs):
    return [{'item': mc(i), 'count': n} for i, n in pairs]


def req(b, n):
    return {'building': tb(b), 'level': n}


# ------------------------------------------------------------------ assets

import struct, zlib


def png(path, px):
    raw = b''.join(b'\0' + bytes(c for x in range(16) for c in px[y * 16 + x]) for y in range(16))

    def chunk(t, d):
        return struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d))
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', 16, 16, 8, 6, 0, 0, 0))
                     + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b''))


def js(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')


def sprite(rows, palette):
    return [palette.get(ch, (0, 0, 0, 0)) for r in rows for ch in r]


RELIC = [
    '................',
    '.......oo.......',
    '......o##o......',
    '.....o#++#o.....',
    '....o#+..+#o....',
    '....o#+.g+#o....',
    '....o#+ggg+o....',
    '...o##+ggg+#o...',
    '...o#++.g.++#o..',
    '....o#+++++##o..',
    '.....o######o...',
    '......o#++#o....',
    '.....o######o...',
    '....o#++++++#o..',
    '....oooooooooo..',
    '................',
]
PAGE = [
    '................',
    '...oooooooooo...',
    '..oppppppppppo..',
    '..oppllllllppo..',
    '..oppppppppppo..',
    '..opplllllpppo..',
    '..oppppppppppo..',
    '..oppllllllppo..',
    '..oppppppppppo..',
    '..oppllllppppo..',
    '..opppppppsspo..',
    '..oppppppssspo..',
    '..opppppppsspo..',
    '..opppppppppo...',
    '...ooooooooo....',
    '................',
]
G = lambda v: (v, v, v, 255)
png(A / 'textures/item/relique.png', sprite(RELIC, {'#': G(190), '+': G(250)}))
# Fill the relic's inner gaps with a dark backing.
inner = sprite(RELIC, {'o': (50, 36, 20, 255), 'g': (255, 236, 170, 255)})
for y, r in enumerate(RELIC):
    xs = [i for i, ch in enumerate(r) if ch != '.']
    if xs:
        for x in range(xs[0], xs[-1]):
            if r[x] == '.':
                inner[y * 16 + x] = (60, 50, 40, 255)
png(A / 'textures/item/relique_contour.png', inner)
png(A / 'textures/item/page_journal.png', sprite(PAGE, {'s': G(240)}))
png(A / 'textures/item/page_journal_papier.png', sprite(PAGE, {'o': (92, 70, 44, 255), 'p': (232, 216, 176, 255), 'l': (120, 96, 70, 255)}))
for name, base in (('relique', 'relique_contour'), ('page_journal', 'page_journal_papier')):
    js(A / f'models/item/{name}.json', {'parent': 'minecraft:item/generated',
                                        'textures': {'layer0': tb(f'item/{name}'), 'layer1': tb(f'item/{base}')}})
    for c, rgb in COLORS:
        # Lift very dark tints so that they stay readable.
        r, g, b = (rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255
        lift = lambda v: min(255, int(v * 0.85 + 40))
        v = (lift(r) << 16) | (lift(g) << 8) | lift(b)
        js(A / f'items/{name}_{c}.json', {'model': {'type': 'minecraft:model', 'model': tb(f'item/{name}'),
                                                     'tints': [{'type': 'minecraft:constant', 'value': v - (1 << 24)}]}})

# ------------------------------------------------------------------ relics and journal

LORE = {
    'blanc': ('Plume du séraphin', 'Une plume de lumière tombée des nuées.',
              'Les prêtres des nuées croyaient le ciel éternel. Quand le Cœur s’est fendu, leur séraphin a perdu ses ailes de lumière.'),
    'orange': ('Braise éternelle', 'Un charbon qui brûle sans jamais se consumer.',
               'Les forgerons de la Fournaise voulaient refondre le Cœur. Ils n’ont réveillé qu’un colosse de braise.'),
    'magenta': ('Sceau arcanique', 'Un sceau gravé de runes oubliées.',
                'L’Archimage avait prédit la fracture. Personne ne l’a écouté, alors il s’est enfermé dans sa tour avec son savoir.'),
    'bleu_clair': ('Cœur de givre', 'Un cristal de glace qui ne fond jamais.',
                   'Dans la toundra, le temps s’est arrêté le jour du cataclysme. Le colosse de givre garde ce souvenir gelé.'),
    'jaune': ('Scarabée solaire', 'Un scarabée d’or des dunes.',
              'Le pharaon solaire régnait sur des jardins. Le sable les a recouverts en une seule nuit.'),
    'vert_clair': ('Corne verdoyante', 'Une corne couverte de mousse.',
                   'Les prairies étaient paisibles avant que la bête ne s’empare de l’éclat. Depuis, l’herbe y pousse sans fin.'),
    'rose': ('Diadème de pétales', 'Le diadème d’une reine oubliée.',
             'La reine des pétales offrait ses fleurs à chaque village. Elle n’a plus personne à qui les offrir.'),
    'gris': ('Noyau de granit', 'Le noyau d’un ancien golem.',
             'Les bâtisseurs de la forteresse ont sculpté un gardien de pierre. Il attend toujours leur retour.'),
    'gris_clair': ('Faux blafarde', 'Une lame pâle venue de l’ossuaire.',
                   'L’ossuaire abrite ceux qui ont vu la fracture. Le faucheur veille sur leur silence.'),
    'cyan': ('Perle des marées', 'Une perle qui chante comme la mer.',
             'Les marins du temple suivaient les marées. Le léviathan les a entraînés vers les profondeurs.'),
    'violet': ('Œil du vide', 'Un œil qui regarde au-delà du monde.',
               'Le veilleur du vide a vu ce qui se cachait derrière le Cœur. Il n’en a jamais parlé.'),
    'bleu': ('Orbe d’azur', 'L’orbe de l’oracle d’azur.',
             'L’oracle a annoncé que des bâtisseurs viendraient un jour recoudre le monde.'),
    'marron': ('Gland de l’ancien', 'Un gland vieux de mille ans.',
               'L’ancien des bois se souvient d’un temps où les forêts étaient reliées par une seule racine.'),
    'vert': ('Racine primordiale', 'Une racine de la jungle primordiale.',
             'Le gardien des racines protège le premier arbre du monde. Ses feuilles murmurent le nom du Cœur.'),
    'rouge': ('Épée écarlate', 'L’épée brisée d’un seigneur de guerre.',
              'Le seigneur écarlate a mené la dernière bataille pour le Cœur. Il l’a perdue avec tout son royaume.'),
    'noir': ('Couronne de l’abîme', 'Une couronne froide comme l’abîme.',
             'Au fond de l’abîme dort la Fracture elle-même. Quand le Cœur sera entier, elle s’éveillera.'),
}

relics, pages = [], []
for i, (c, _) in enumerate(COLORS):
    rname, rtext, ptext = LORE[c]
    shard = rd(f'shard/{c}')
    dungeon = LANG[shard['dungeon']['name']]
    boss = LANG[shard['boss']['name']]
    key(f'item.terres_brisees.relique_{c}', rname)
    key(f'item.terres_brisees.page_journal_{c}', f'Page de journal : {dungeon}')
    relics.append({'id': c, 'item': tb(f'relique_{c}'),
                   'hint': key(f'collection.terres_brisees.reliques.{c}.hint', f'Dans le coffre de la salle secrète : {dungeon}.'),
                   'text': key(f'collection.terres_brisees.reliques.{c}.text', rtext)})
    pages.append({'id': c, 'item': tb(f'page_journal_{c}'),
                  'hint': key(f'collection.terres_brisees.pages_journal.{c}.hint', f'Lâchée par {boss} ({dungeon}).'),
                  'text': key(f'collection.terres_brisees.pages_journal.{c}.text', ptext)})
    for table, item in ((f'loot_table/chests/donjon_{c}_secret', f'relique_{c}'), (f'loot_table/boss/{c}', f'page_journal_{c}')):
        t = rd(table)
        t['pools'] = [p for p in t['pools'] if not any(e.get('name') == tb(item) for e in p['entries'])]
        t['pools'].append({'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': tb(item)}]})
        wr(table, t)

    # Secret room next to its gate.
    d = shard['dungeon']
    chest = next(x['pos'] for x in d['chests'] if x['loot_table'].endswith('_secret'))
    gate = d['gates'][0]
    gx = gate['min'][0]
    step = 1 if chest[0] > gx else -1
    wr(f'secret_room/{c}', {
        'name': key(f'secret_room.terres_brisees.{c}', dungeon),
        'hint': key(f'secret_room.terres_brisees.{c}.hint', f'Cachée dans {dungeon}. Elle s’ouvre une fois la quête de l’éclat terminée.'),
        'order': i, 'shard': tb(c),
        'min': [gx + step, gate['min'][1], gate['min'][2]],
        'max': [chest[0], gate['max'][1], gate['max'][2]],
    })

SPECIES = [
    ('vache', 'Vache', 'leather', 2, 'Dans les plaines et les forêts.'),
    ('cochon', 'Cochon', 'porkchop', 2, 'Dans les plaines et les forêts.'),
    ('mouton', 'Mouton', 'white_wool', 2, 'Dans les prairies.'),
    ('poule', 'Poule', 'feather', 2, 'Dans les plaines.'),
    ('lapin', 'Lapin', 'rabbit_hide', 1, 'Dans les déserts, les taïgas et les prés.'),
    ('morue', 'Morue', 'cod', 1, 'Dans les océans.'),
    ('saumon', 'Saumon', 'salmon', 1, 'Dans les rivières.'),
    ('calmar', 'Calmar', 'ink_sac', 1, 'Dans les océans et les rivières.'),
    ('calmar_luisant', 'Calmar luisant', 'glow_ink_sac', 1, 'Dans les eaux souterraines.'),
    ('zombie', 'Zombie', 'rotten_flesh', 2, 'La nuit, en surface.'),
    ('squelette', 'Squelette', 'bone', 2, 'La nuit, en surface.'),
    ('araignee', 'Araignée', 'spider_eye', 1, 'La nuit, en surface.'),
    ('creeper', 'Creeper', 'gunpowder', 2, 'La nuit, en surface.'),
    ('slime', 'Slime', 'slime_ball', 1, 'Dans les marais et les grottes à slimes.'),
    ('enderman', 'Enderman', 'ender_pearl', 1, 'La nuit et dans l’End.'),
    ('phantom', 'Phantom', 'phantom_membrane', 1, 'Après trois nuits sans dormir.'),
    ('gardien', 'Gardien', 'prismarine_shard', 2, 'Autour des monuments sous-marins.'),
    ('blaze', 'Blaze', 'blaze_rod', 1, 'Dans les forteresses du Nether.'),
    ('ghast', 'Ghast', 'ghast_tear', 1, 'Dans le Nether.'),
    ('cube_magma', 'Cube de magma', 'magma_cream', 1, 'Dans le Nether.'),
    ('breeze', 'Breeze', 'breeze_rod', 1, 'Dans les chambres des épreuves.'),
    ('shulker', 'Shulker', 'shulker_shell', 1, 'Dans les cités de l’End.'),
]
ORES = [
    ('charbon', 'Charbon', 'coal', 8, 'Dans la pierre, en surface et sous terre.'),
    ('cuivre', 'Cuivre', 'raw_copper', 8, 'Dans les grottes de surface.'),
    ('fer', 'Fer', 'raw_iron', 8, 'Dans les grottes et les montagnes.'),
    ('or', 'Or', 'raw_gold', 4, 'Sous le niveau de la mer et dans les badlands.'),
    ('redstone', 'Redstone', 'redstone', 8, 'Dans les profondeurs.'),
    ('lapis', 'Lapis-lazuli', 'lapis_lazuli', 8, 'Sous terre.'),
    ('diamant', 'Diamant', 'diamond', 1, 'Dans les couches les plus profondes.'),
    ('emeraude', 'Émeraude', 'emerald', 1, 'Dans les montagnes.'),
    ('amethyste', 'Améthyste', 'amethyst_shard', 4, 'Dans les géodes.'),
    ('quartz', 'Quartz du Nether', 'quartz', 8, 'Dans le Nether.'),
    ('or_nether', 'Or du Nether', 'gold_nugget', 8, 'Dans le Nether.'),
    ('debris', 'Débris antiques', 'netherite_scrap', 1, 'Dans les profondeurs du Nether.'),
]


def simple(col, rows):
    return [{'id': i, 'item': mc(it), 'count': n, 'name': key(f'collection.terres_brisees.{col}.{i}', nm),
             'hint': key(f'collection.terres_brisees.{col}.{i}.hint', h)} for i, nm, it, n, h in rows]


COLLECTIONS = [
    ('reliques', 'Reliques', 'Les reliques des seize gardiens, cachées dans les salles secrètes des donjons.', tb('relique_jaune'), relics,
     items(('diamond', 8), ('golden_apple', 4))),
    ('pages_journal', 'Pages de journal', 'Les pages du journal des anciens, gardées par les boss des éclats.', tb('page_journal_bleu'), pages,
     items(('experience_bottle', 32), ('emerald', 16))),
    ('especes', 'Espèces', 'Un témoin de chaque espèce qui peuple le monde.', mc('feather'), simple('especes', SPECIES),
     items(('diamond', 4), ('emerald', 16))),
    ('minerais', 'Minerais', 'Les minerais arrachés aux profondeurs.', mc('diamond'), simple('minerais', ORES),
     items(('netherite_scrap', 2), ('diamond', 4))),
]
for i, (cid, name, desc, icon, entries, reward) in enumerate(COLLECTIONS):
    wr(f'collection/{cid}', {
        'name': key(f'collection.terres_brisees.{cid}', name),
        'description': key(f'collection.terres_brisees.{cid}.description', desc),
        'icon': icon, 'order': i, 'requires': req('musee', 1), 'entries': entries, 'reward': reward,
    })

# ------------------------------------------------------------------ advancements


def adv(path, icon, title, desc, frame='task', parent='terres_brisees:serveur/racine', hidden=False):
    wr(f'advancement/serveur/{path}', {
        'parent': parent,
        'criteria': {'obtenu': {'trigger': 'minecraft:impossible'}},
        'display': {'icon': {'id': mc(icon)}, 'title': {'translate': title}, 'description': {'translate': desc},
                    'frame': frame, 'show_toast': True, 'announce_to_chat': False, 'hidden': hidden},
        'requirements': [['obtenu']],
    })
    return tb(f'serveur/{path}')


wr('advancement/serveur/racine', {
    'criteria': {'tick': {'trigger': 'minecraft:tick'}},
    'display': {'icon': {'id': mc('nether_star')},
                'title': {'translate': key('advancement.terres_brisees.serveur', 'Succès du serveur')},
                'description': {'translate': key('advancement.terres_brisees.serveur.description', 'Les exploits partagés par tous les joueurs.')},
                'background': 'minecraft:gui/advancements/backgrounds/stone', 'show_toast': False, 'announce_to_chat': False},
    'requirements': [['tick']],
})

ACH = []
for sid, target, icon, name in [
    ('village', '#minecraft:village', 'bell', 'Un village'),
    ('mine', '#minecraft:mineshaft', 'rail', 'Une mine abandonnée'),
    ('portail', '#minecraft:ruined_portal', 'crying_obsidian', 'Un portail en ruine'),
    ('epave', '#minecraft:shipwreck', 'oak_boat', 'Une épave'),
    ('avant_poste', 'minecraft:pillager_outpost', 'crossbow', 'Un avant-poste de pillards'),
    ('pyramide', 'minecraft:desert_pyramid', 'sandstone', 'Une pyramide du désert'),
    ('epreuves', 'minecraft:trial_chambers', 'trial_key', 'Des chambres des épreuves'),
    ('fort', 'minecraft:stronghold', 'ender_eye', 'Un fort'),
    ('monument', 'minecraft:monument', 'prismarine', 'Un monument sous-marin'),
    ('forteresse', 'minecraft:fortress', 'nether_bricks', 'Une forteresse du Nether'),
    ('bastion', 'minecraft:bastion_remnant', 'gilded_blackstone', 'Des vestiges de bastion'),
    ('cite_end', 'minecraft:end_city', 'purpur_block', 'Une cité de l’End'),
]:
    ACH.append((f'structure_{sid}', 'structure', icon, LANG["structure.terres_brisees." + target.lstrip("#").split(":")[1]],
                f'Découvrez {name[0].lower() + name[1:]}.', 'structure', target, 1))
for bid, lvl, icon in [('mairie', 10, 'oak_log'), ('mairie', 50, 'stone_bricks'), ('mairie', 100, 'beacon'),
                       ('coeur', 50, 'amethyst_shard'), ('coeur', 100, 'terres_brisees:cristal_du_coeur'),
                       ('ferme', 5, 'wheat'), ('tour_alchimie', 5, 'brewing_stand'), ('cartographe', 5, 'map'),
                       ('musee', 5, 'item_frame'), ('forge', 5, 'anvil'), ('salle_des_coffres', 5, 'chest')]:
    bn = LANG[f'building.terres_brisees.{bid}']
    ACH.append((f'monument_{bid}_{lvl}', 'monument', icon, f'{bn} niveau {lvl}', f'Amenez le bâtiment {bn} au niveau {lvl}.', 'building', tb(bid), lvl))
for cid, name, *_r in COLLECTIONS:
    icon = next(x[3] for x in COLLECTIONS if x[0] == cid)
    ACH.append((f'collection_{cid}', 'challenge', icon, f'Collection : {name}', f'Complétez la collection {name} du musée.', 'collection', tb(cid), 1))
ACH += [
    ('explorateur', 'challenge', 'chest', 'Explorateur des ombres', 'Découvrez les seize salles secrètes.', 'secret_rooms', '', 16),
    ('huit_eclats', 'challenge', 'terres_brisees:eclat_bleu', 'Huit couleurs', 'Obtenez huit couleurs d’éclat.', 'shards', '', 8),
    ('seize_eclats', 'challenge', 'terres_brisees:eclat_blanc', 'Toutes les couleurs', 'Obtenez les seize couleurs d’éclat.', 'shards', '', 16),
    ('boss_optionnels', 'challenge', 'iron_sword', 'Chasseur de légendes', 'Vainquez les quatre boss optionnels.', 'optional_bosses', '', 4),
    ('reputation', 'challenge', 'emerald', 'Allié fidèle', 'Atteignez 160 de réputation auprès d’une faction.', 'reputation', '', 160),
    ('metier', 'challenge', 'iron_pickaxe', 'Artisan confirmé', 'Atteignez le niveau 5 dans un métier.', 'profession', '', 5),
    ('contrats', 'challenge', 'bow', 'Chasseur aguerri', 'Accomplissez dix contrats de chasse.', 'contracts', '', 10),
    ('quetes', 'challenge', 'writable_book', 'Aventuriers', 'Terminez cent quêtes.', 'quests', '', 100),
    ('zombies', 'challenge', 'rotten_flesh', 'Nettoyage', 'Éliminez cent zombies.', 'kill', 'minecraft:zombie', 100),
    ('creepers', 'challenge', 'gunpowder', 'Démineur', 'Éliminez cinquante creepers.', 'kill', 'minecraft:creeper', 50),
    ('wither', 'challenge', 'nether_star', 'Fléau du Wither', 'Vainquez le Wither.', 'kill', 'minecraft:wither', 1),
    ('boss_final', 'challenge', 'dragon_head', 'Le monde recousu', 'Vainquez le boss final.', 'final_boss', '', 1),
]
for i, (aid, cat, icon, name, desc, kind, target, count) in enumerate(ACH):
    t = key(f'achievement.terres_brisees.{aid}', name)
    d = key(f'achievement.terres_brisees.{aid}.description', desc)
    o = {'name': t, 'description': d, 'category': cat, 'icon': mc(icon), 'order': i, 'type': kind, 'count': count,
         'advancement': adv(aid, icon, t, d, 'goal' if cat != 'structure' else 'task')}
    if target:
        o['target'] = target
    wr(f'achievement/{aid}', o)

# ------------------------------------------------------------------ final arena

wr('dimension_type/arene_finale', {
    'has_skylight': False, 'has_ceiling': False, 'has_ender_dragon_fight': False, 'coordinate_scale': 1.0,
    'min_y': 0, 'height': 256, 'logical_height': 256, 'infiniburn': '#minecraft:infiniburn_end',
    'ambient_light': 0.6, 'monster_spawn_light_level': 0, 'monster_spawn_block_light_limit': 0,
    'has_fixed_time': True, 'skybox': 'end',
    'attributes': {
        'minecraft:gameplay/bed_rule': {'can_sleep': 'never', 'can_set_spawn': 'never', 'explodes': True},
        'minecraft:gameplay/respawn_anchor_works': False,
        'minecraft:gameplay/can_start_raid': False,
        'minecraft:visual/ambient_light_color': '#8a7aa0',
        'minecraft:visual/fog_color': '#1c1424',
        'minecraft:visual/sky_color': '#000000',
        'minecraft:visual/sky_light_factor': 0.0,
    },
})
wr('dimension/arene_finale', {'type': tb('arene_finale'), 'generator': {'type': 'minecraft:flat', 'settings': {
    'biome': 'minecraft:the_void', 'features': False, 'lakes': False,
    'layers': [{'block': 'minecraft:air', 'height': 1}], 'structure_overrides': []}}})
key('dimension_name.terres_brisees.terres_brisees.arene_finale', 'l’arène de la Fracture')

S, H = 41, 24
C = S // 2
b = Build((S, H, S))
GLASS = ['white', 'orange', 'magenta', 'light_blue', 'yellow', 'lime', 'pink', 'gray',
         'light_gray', 'cyan', 'purple', 'blue', 'brown', 'green', 'red', 'black']
for x in range(S):
    for z in range(S):
        r = math.hypot(x - C, z - C)
        if r > 20:
            continue
        b.put(x, 0, z, 'obsidian')
        floor = 'polished_blackstone_bricks' if (x + z) % 2 else 'polished_blackstone'
        if r < 3:
            floor = 'terres_brisees:cristal_du_coeur'
        elif 9 < r < 10.2:
            floor = 'crying_obsidian'
        b.put(x, 1, z, floor)
        if r > 18.5:
            b.box(x, 2, z, x, 3, z, 'polished_blackstone_bricks')
            b.box(x, 4, z, x, H - 1, z, 'barrier')
        b.put(x, H - 1, z, 'barrier')
for i, g in enumerate(GLASS):
    a = 2 * math.pi * i / 16
    x, z = round(C + 17 * math.cos(a)), round(C + 17 * math.sin(a))
    b.box(x, 2, z, x, 6, z, 'obsidian')
    b.put(x, 7, z, f'{g}_stained_glass')
    b.put(x, 8, z, 'end_rod', facing='up')
    lx, lz = round(C + 13 * math.cos(a)), round(C + 13 * math.sin(a))
    b.put(lx, 1, lz, 'sea_lantern', force=True)
write_nbt('arene_finale', b.b, b.size)

generate_bosses.make({'c': 'final', 'body': 'reaper',
                      'colors': ((40, 30, 60), (150, 90, 220), (20, 15, 30), (255, 220, 120), (10, 8, 15))})
wr('loot_table/boss/final', {'type': 'minecraft:chest', 'pools': [
    {'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': mc(i), 'functions': [{'function': 'minecraft:set_count', 'count': n}]}]}
    for i, n in (('netherite_ingot', 2), ('diamond', 16), ('enchanted_golden_apple', 1), ('experience_bottle', 32))]})

ENDING = ('Le Cœur recousu',
          'La Fracture s’effondre et sa lumière rejoint le Cœur du monde. Pour la première fois depuis le cataclysme, les seize couleurs '
          'battent d’un même rythme.\n\nLes villages renaissent, les routes se rouvrent et les Terres brisées ne sont plus qu’un souvenir. '
          'L’histoire principale est terminée.\n\nMais le monde garde encore des secrets pour ceux qui voudront tout accomplir.')
SECRET = ('L’aube des bâtisseurs',
          'Chaque quête accomplie, chaque gardien vaincu, chaque salle découverte et chaque pièce exposée au musée : vous avez rendu au monde '
          'toute sa mémoire.\n\nLe Cœur s’ouvre une dernière fois et vous montre ce qu’il cachait : le monde n’avait pas été brisé par le hasard. '
          'Les anciens l’avaient confié à ceux qui sauraient le rebâtir ensemble.\n\nVous êtes désormais les gardiens des Terres réunies.')
for pid, order, (t, x) in (('fin', 16, ENDING), ('fin_secrete', 17, SECRET)):
    wr(f'book/{pid}', {'order': order, 'title': key(f'book.terres_brisees.{pid}.title', t),
                       'text': key(f'book.terres_brisees.{pid}.text', x), 'locked': True})

wr('quest/boss_final', {
    'title': key('quest.terres_brisees.boss_final', 'La Fracture'),
    'description': key('quest.terres_brisees.boss_final.description',
                       'Le Cœur du monde est entier, et la Fracture qui l’avait brisé s’est éveillée. '
                       'Ouvrez l’écran Complétion du livre pour rejoindre son arène et la vaincre.'),
    'category': 'main', 'order': 101, 'requires': [req('coeur', 100)], 'auto_start': True,
    'objectives': [{'type': 'defeat_boss', 'entity': tb('boss_final'), 'count': 1}],
    'rewards': [{'type': 'unlock_page', 'page': tb('fin')}],
})

wr('finale/fracture', {
    'requires': req('coeur', 100), 'quest': tb('boss_final'), 'dimension': tb('arene_finale'), 'color': 'violet',
    'arena': {'template': tb('arene_finale'), 'origin': [-20, 64, -20], 'entrance': [C, 2, C + 14], 'boss_spawn': [C, 2, C - 6]},
    'boss': {
        'name': key('boss.terres_brisees.final', 'La Fracture'), 'model': tb('gardien_final'), 'scale': 1.6,
        'health': 600, 'damage': 14, 'speed': 0.3, 'armor': 12,
        'scaling': {'health': 0, 'damage': 0, 'loot_rolls': 0}, 'enrage_at': 0.5,
        'slam': {'interval': 100, 'radius': 6, 'damage': 12},
        'minion': 'minecraft:wither_skeleton', 'minions': 3, 'on_hit_effect': 'minecraft:wither',
        'loot_table': tb('boss/final'),
        'ability': {'type': 'nova', 'interval': 140, 'power': 10, 'radius': 7},
    },
    'ending': {'title': 'book.terres_brisees.fin.title', 'text': 'book.terres_brisees.fin.text', 'page': tb('fin'),
               'advancement': adv('fin', 'terres_brisees:cristal_du_coeur', 'book.terres_brisees.fin.title',
                                  key('advancement.terres_brisees.fin.description', 'Terminez l’histoire principale.'), 'challenge'),
               'reward': items(('totem_of_undying', 1))},
    'secret_ending': {'title': 'book.terres_brisees.fin_secrete.title', 'text': 'book.terres_brisees.fin_secrete.text',
                      'page': tb('fin_secrete'),
                      'advancement': adv('fin_secrete', 'beacon', 'book.terres_brisees.fin_secrete.title',
                                         key('advancement.terres_brisees.fin_secrete.description', 'Atteignez 100 % de complétion.'),
                                         'challenge', hidden=True),
                      'reward': items(('elytra', 1), ('nether_star', 1))},
})

# ------------------------------------------------------------------ interface

UI = {
    'title': 'Complétion', 'back': 'Retour', 'close': 'Fermer',
    'tab.overview': 'Vue d’ensemble', 'tab.museum': 'Musée', 'tab.rooms': 'Salles secrètes', 'tab.bosses': 'Boss',
    'tab.achievements': 'Succès',
    'percent': 'Complétion : %s %% (%s / %s)', 'percent_short': 'Complétion : %s %%',
    'part.quests': 'Quêtes', 'part.bosses': 'Boss', 'part.rooms': 'Salles secrètes', 'part.museum': 'Musée',
    'part.achievements': 'Succès serveur',
    'finale': 'Combat final : %s', 'finale_locked': 'Terminez %s niveau %s pour ouvrir le combat final.',
    'finale_open': 'Le combat final est ouvert.', 'finale_done': 'Vaincu. L’histoire principale est terminée.',
    'enter_arena': 'Entrer dans l’arène', 'leave_arena': 'Quitter l’arène', 'read_ending': 'Relire la fin',
    'ending': 'Fin de l’histoire', 'secret_ending': 'Fin secrète',
    'secret_locked': 'Atteignez 100 % de complétion pour la débloquer.',
    'donated': 'Exposé au musée.', 'needs': 'À donner : %s × %s', 'donate': 'Donner', 'donate_all': 'Donner tout ce que je porte',
    'found': 'Découverte', 'hidden': 'Cachée', 'defeated': 'Vaincu', 'undefeated': 'À vaincre',
    'optional_boss': 'Boss optionnel, à invoquer depuis l’onglet Activités.',
    'final_boss': 'Boss final, après le dernier palier du Cœur du monde.',
    'obtained': 'Obtenu', 'pending': 'À obtenir',
    'category.structure': 'Structure découverte', 'category.monument': 'Monument', 'category.challenge': 'Défi',
}
MSG = {
    'finale_open': 'Le combat final est ouvert : %s vous attend. Rejoignez son arène depuis l’écran Complétion du livre.',
    'secret_ending': 'Complétion à 100 %% ! La fin secrète est débloquée : %s.',
    'achievement': 'Succès serveur obtenu : %s',
    'room_found': '%s a découvert une salle secrète : %s',
    'museum_locked': 'Il faut d’abord construire %s niveau %s.',
    'nothing_to_donate': 'Vous n’avez rien à donner pour cette collection.',
    'donated': '%s a donné %s pièce(s) au musée (%s).',
    'collection_done': 'Collection du musée complète : %s !',
    'finale_locked': 'Le combat final n’est pas ouvert.',
    'finale_peaceful': 'Le combat final est impossible en difficulté paisible.',
    'story_done': 'Boss final vaincu : %s. L’histoire principale est terminée !',
}
L.update({f'gui.terres_brisees.completion.{k}': v for k, v in UI.items()})
L.update({f'message.terres_brisees.completion.{k}': v for k, v in MSG.items()})
L.update({
    'gui.terres_brisees.completion_button': 'Complétion %s %%',
    'gui.terres_brisees.progress_total': 'Niveaux du village : %s %% · %s quête(s) terminée(s)',
    'entity.terres_brisees.boss_final': 'La Fracture',
    'command.terres_brisees.unknown_part': 'Partie inconnue : %s (quetes, boss, salles, musee, succes).',
    'command.terres_brisees.bad_level': 'Impossible de fixer le niveau %s : le bâtiment doit être terminé et ce niveau doit exister.',
})
lang(L)
print(f'{len(COLLECTIONS)} collections, {sum(len(c[4]) for c in COLLECTIONS)} pièces, {len(ACH)} succès')
