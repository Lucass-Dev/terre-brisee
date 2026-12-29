#!/usr/bin/env python3
"""Succès ajoutés, corrections des succès existants et déblocage des apparences.

- 85 succès répartis en douze thèmes, un succès de maîtrise par métier et par
  classe, et un succès final quand tout est au maximum.
- Corrections des succès à risque ou incohérents, avec des sources de secours
  au musée pour les pièces rares ou uniques.
- Chaque apparence de familier s’achète, ou se gagne par une quête ou un succès.

Le script peut être relancé sans effet de bord. Relancez-le après les
générateurs plus anciens.
"""
import json
import struct
import sys
import zlib
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import biome_blocks  # noqa: E402
from schematic_io import D, NS, ROOT, lang, rd, tb, wr  # noqa: E402

TEXT = json.loads((ROOT / f'assets/{NS}/lang/fr_fr.json').read_text(encoding='utf-8'))
NEW = {}
ADDED = []


def tr(key):
    return NEW.get(key, TEXT.get(key, key))


def folder(name):
    return {p.stem: rd(f'{name}/{p.stem}') for p in sorted((D / name).glob('*.json'))}


def it(name):
    """A mod item when it exists, otherwise a vanilla one."""
    if ':' in name:
        return name
    return tb(name) if (ROOT / f'assets/{NS}/items/{name}.json').exists() else f'minecraft:{name}'


def cost(*pairs):
    return [{'item': it(i), 'count': n} for i, n in pairs]


def keys(group, members, full=True):
    return [f'{group}|{tb(m) if full and ":" not in m else m}' for m in members]


def write(aid, name, desc, icon, kind, target=None, count=None, targets=None, threshold=None, cat='challenge', frame='goal',
          order=None):
    k = f'achievement.{NS}.{aid}'
    NEW[k], NEW[k + '.description'] = name, desc
    data = {'name': k, 'description': k + '.description', 'category': cat, 'icon': it(icon), 'order': order, 'type': kind}
    if count is not None:
        data['count'] = count
    data['advancement'] = tb(f'serveur/{aid}')
    if target is not None:
        data['target'] = target
    if targets is not None:
        data['targets'] = list(targets)
    if threshold is not None:
        data['threshold'] = threshold
    wr(f'achievement/{aid}', data)
    wr(f'advancement/serveur/{aid}', {
        'parent': tb('serveur/racine'),
        'criteria': {'obtenu': {'trigger': 'minecraft:impossible'}},
        'display': {'icon': {'id': it(icon)}, 'title': {'translate': k}, 'description': {'translate': k + '.description'},
                    'frame': frame, 'show_toast': True, 'announce_to_chat': False, 'hidden': False},
        'requirements': [['obtenu']],
    })


def add(aid, name, desc, icon, kind='progress', target=None, count=None, **kw):
    ADDED.append(aid)
    write('s_' + aid, name, desc, icon, kind, target, count, order=300 + len(ADDED), **kw)


def counter(aid, name, desc, icon, c, n, **kw):
    add(aid, name, desc, icon, 'workshop', c, n, **kw)


def measure(aid, name, desc, icon, m, n=None, targets=None, **kw):
    add(aid, name, desc, icon, 'progress', m, n, targets=targets, **kw)


def seen(aid, name, desc, icon, members, **kw):
    measure(aid, name, desc, icon, 'discoveries', targets=members, **kw)


X = rd('expansion/monde')
W = folder('workshop')
Q = folder('quest')
SHARDS = folder('shard')
MILES = [m['id'] for m in X['milestones']]
CROPS = [c['id'] for c in json.loads((ROOT / 'terres_brisees_expansion.json').read_text(encoding='utf-8'))['crops']]
BROKEN = ['ble_cendres', 'baie_braise', 'fleur_petales', 'racine_givre']
EXTRA = {'bois_des_lanternes': 'bois_lanterne', 'marais_de_soufre': 'soufre_marais', 'iles_d_echo': 'pierre_echo',
         'nuees_d_argent': 'marbre_nuee', 'puits_d_encre': 'encre_puits'}
RAW = [b['raw'] for b in biome_blocks.BIOMES] + list(EXTRA.values())
SURFACE = [b['biome'] for b in biome_blocks.BIOMES if b['dim'] == 'overworld'] + ['bois_des_lanternes']
SKY = ['sanctuaire_celeste', 'prairies_celestes', 'vergers_dores', 'nuees_d_argent']
DEEP = ['abime_noir', 'galeries_de_cendre', 'fosses_ardentes', 'puits_d_encre']
BEYOND = ['minecraft:the_nether', 'minecraft:the_end', tb('paradis'), tb('enfers')]
PEACEFUL = ['cerf_des_brumes', 'esprit_de_cendre', 'luciole_du_vide', 'bergeronnette_celeste', 'chauve_souris_des_cendres',
            'etincelle_du_coeur']
HOSTILE = ['rodeur_des_racines', 'salamandre_de_braise', 'voile_du_vide', 'sentinelle_egaree', 'larve_abyssale', 'echo_de_fracture']
# The third appearance of each familiar recalls a biome.
BIOME_SKINS = {'glaneur': 'petales', 'eclaireur': 'azur', 'gardien': 'ecarlate', 'ondin': 'turquoise', 'passeur': 'celeste'}


def miles(prefix):
    return [m for m in MILES if m.startswith(prefix)]


def services(test):
    return [f'{w}/{s["id"]}' for w, d in W.items() for s in d['services'] if test(w, s)]


def quests(test):
    return [tb(q) for q in Q if test(q)]


def proposals():
    seasonal = [f'produit_{s[k].split(":")[1]}' for s in X['seasons'] for k in ('harvest', 'livestock')]
    processed = [f'produit_{p}' for p in ('farine_azur', 'fromage_affine', 'sauce_arcanique', 'confiture_celeste', 'poisson_fume',
                                          'soupe_lotus', 'brochette_abyssale', 'galette_doree', 'nectar_vide', 'cidre_declin',
                                          'the_givre', 'ragout_saisons')]
    adopted = [f'familier_{f["id"]}' for f in X['familiars']]
    all_skins = [f'familier_{f["id"]}_{s["id"]}' for f in X['familiars'] for s in f['skins']]
    secondary = len([b for b in folder('building') if b not in ('mairie', 'coeur')])
    gallery = len([c for c in folder('collection').values() if not c.get('wing')])

    # Village et construction
    add('premiere_pierre', 'Première pierre', 'Terminez la Mairie au niveau 1.', 'bricks', 'building', tb('mairie'), 1,
        cat='monument', frame='task')
    add('coeur_eveille', 'Cœur éveillé', 'Terminez la première étape du Cœur du monde (niveau 10).', 'amethyst_block', 'building',
        tb('coeur'), 10, cat='monument')
    add('grand_conseil', 'Grand conseil', 'Terminez la troisième étape de la Mairie (niveau 30).', 'bell', 'building', tb('mairie'),
        30, cat='monument')
    measure('bourg_anime', 'Bourg animé', 'Ayez 10 bâtiments secondaires construits.', 'scaffolding', 'buildings', 10,
            cat='monument')
    measure('cite_complete', 'Cité complète', f'Ayez les {secondary} bâtiments secondaires construits.', 'gold_block', 'buildings',
            secondary, cat='monument', frame='challenge')
    measure('ville_prospere', 'Ville prospère', 'Ayez 15 bâtiments secondaires au niveau 10 ou plus.', 'emerald_block', 'buildings',
            15, threshold=10, cat='monument', frame='challenge')
    counter('demenagement', 'Déménagement', 'Déplacez un bâtiment terminé.', 'piston', 's_deplacement', 1, frame='task')
    measure('reserves', 'Réserves du village', 'Ayez en même temps au moins 100 piles rangées dans la Salle des coffres.', 'barrel',
            'storage', 100)
    counter('chemin_retour', 'Chemin du retour', 'Utilisez 10 fois le confort « Retour au village ».', 'lodestone', 's_retour', 10)
    seen('tailleur_mondes', 'Tailleur de mondes', f'Obtenez chacun des {len(RAW)} blocs bruts des biomes des terres brisées.',
         'pierre_arcanique', keys('objet', RAW), frame='challenge')
    measure('soudure_mondes', 'Soudure des mondes', 'Forgez de la Pierre de fracture à la Forge.', 'pierre_fracture', 'services',
            targets=['forge/pierre_fracture'])

    # Dimensions et exploration
    seen('paradis', 'Au-dessus des nuages', 'Entrez au Paradis, par un portail ou par le relais.', 'marbre_celeste',
         keys('monde', ['paradis']), cat='exploration', frame='task')
    seen('enfers', 'Plus bas que les abysses', 'Entrez dans les Enfers souterrains, par un portail ou par le relais.',
         'pierre_abime', keys('monde', ['enfers']), cat='exploration', frame='task')
    seen('six_mondes', 'Voyageur des six mondes',
         'Visitez la surface, le Nether, l’End, le Paradis, les Enfers souterrains et l’Arène de la Fracture.', 'recovery_compass',
         keys('monde', ['minecraft:overworld'] + BEYOND + ['arene_finale']), cat='exploration', frame='challenge')
    seen('atlas_surface', 'Atlas de la surface', f'Visitez les {len(SURFACE)} biomes des terres brisées à la surface.',
         'filled_map', keys('biome', SURFACE), cat='exploration', frame='challenge')
    seen('jardins_ciel', 'Jardins du ciel',
         'Visitez les 4 biomes du Paradis : Sanctuaire céleste, Prairies célestes, Vergers dorés et Nuées d’argent.',
         'pierre_prairie', keys('biome', SKY), cat='exploration')
    seen('speleologue', 'Spéléologue des Enfers',
         'Visitez les 4 biomes des Enfers souterrains : Abîme noir, Galeries de cendre, Fosses ardentes et Puits d’encre.',
         'scorie_ardente', keys('biome', DEEP), cat='exploration')
    seen('terres_oubliees', 'Terres oubliées', 'Visitez le Bois des lanternes, le Marais de soufre et les Îles d’écho.',
         'bois_lanterne', keys('biome', ['bois_des_lanternes', 'marais_de_soufre', 'iles_d_echo']), cat='exploration')
    measure('passage_beni', 'Passage béni', 'Empruntez un passage béni du Relais des dimensions.', 'cle_relais', 'services', 1,
            services(lambda w, s: s.get('target', '').endswith('_beni')))
    measure('grand_arpenteur', 'Grand arpenteur', 'Ayez 25 structures relevées sur la carte.', 'carte_dessinee', 'structures', 25,
            cat='exploration')

    # Donjons et boss
    add('premiere_lueur', 'Première lueur', 'Obtenez une première couleur d’éclat.', 'eclat_jaune', 'shards', count=1, frame='task')
    add('passage_derobe', 'Passage dérobé', 'Découvrez une première salle secrète.', 'iron_door', 'secret_rooms', count=1,
        frame='task')
    add('fouilleur', 'Fouilleur de ruines', 'Découvrez 8 salles secrètes.', 'brush', 'secret_rooms', count=8)
    counter('heritage', 'Héritage des bâtisseurs', 'Installez une première relique de bâtisseur.', 'relique_batisseur_bleu',
            'x_relique', 1, frame='task')
    measure('retour_donjon', 'Retour au donjon', 'Vainquez une deuxième fois le même gardien d’éclat.', 'sceau_donjon',
            'shard_wins', 2)
    add('legende_naissante', 'Légende naissante', 'Vainquez un premier boss optionnel.', 'trophee_loup_des_brumes',
        'optional_bosses', count=1)
    measure('rival_legendes', 'Rival des légendes', 'Remportez 3 victoires contre chacun des 4 boss optionnels.',
            'trophee_forgeron_dechu', 'boss_wins', 4, threshold=3, frame='challenge')
    counter('compagnon_bataille', 'Compagnon de bataille',
            'Vainquez un gardien d’éclat ou un boss optionnel avec un familier actif à vos côtés.', 'wolf_armor', 's_compagnon', 1)

    # Créatures
    seen('naturaliste', 'Naturaliste',
         'Approchez-vous à moins de 8 blocs de chacune des 6 créatures paisibles : Cerf des brumes, Esprit de cendre, '
         'Luciole du vide, Bergeronnette céleste, Chauve-souris des cendres et Étincelle du Cœur.',
         'bois_de_cerf', keys('approche', PEACEFUL), cat='exploration')
    seen('bestiaire', 'Bestiaire des menaces',
         'Vainquez au moins une fois chacune des 6 créatures hostiles : Rôdeur des racines, Salamandre de braise, Voile du vide, '
         'Sentinelle égarée, Larve abyssale et Écho de fracture.', 'griffe_de_rodeur', keys('vaincu', HOSTILE))
    counter('traqueur', 'Traqueur des terres brisées', 'Vainquez 100 créatures hostiles des terres brisées.', 'croc_abyssal',
            's_creatures', 100)
    counter('porte_marques', 'Porte-marques', 'Obtenez 10 Marques de gardien sur les créatures hostiles.', 'marque_gardien',
            's_marques', 10)

    # Familiers
    measure('nouveau_compagnon', 'Nouveau compagnon', 'Adoptez un premier familier à la Ménagerie.', 'lien_familier', 'milestones',
            1, adopted, frame='task')
    measure('menagerie_complete', 'Ménagerie complète', 'Adoptez les 5 familiers.', 'lead', 'milestones', targets=adopted)
    measure('lien_indefectible', 'Lien indéfectible', 'Amenez un familier au niveau 10.', 'golden_carrot', 'familiar_level', 10)
    measure('garde_robe', 'Garde-robe de voyage',
            'Débloquez les 5 apparences inspirées des biomes : Pétales, Azur, Écarlate, Turquoise et Céleste.', 'pink_dye',
            'milestones', targets=[f'familier_{f}_{s}' for f, s in BIOME_SKINS.items()])
    measure('toutes_parures', 'Toutes les parures', f'Débloquez les {len(all_skins)} apparences de familiers.', 'leather_horse_armor',
            'milestones', targets=all_skins, frame='challenge')
    seen('guide_mondes', 'Guide des mondes', 'Emmenez le Passeur dans le Nether, l’End, le Paradis et les Enfers souterrains.',
         'ender_eye', keys('guide_passeur', BEYOND))

    # Agriculture et cuisine
    seen('jardinier', 'Jardinier accompli', f'Récoltez à maturité chacune des {len(CROPS)} cultures avancées.', 'melon_dore',
         keys('recolte', CROPS, False))
    seen('quatre_terres', 'Quatre terres brisées',
         'Obtenez chacun des 4 produits des cultures brisées : Blé de cendres, Baie de braise, Fleur de pétales et Racine de givre.',
         'baie_braise', keys('objet', BROKEN))
    seen('potager_mondes', 'Potager des mondes',
         'Récoltez à maturité un Lys céleste, une Spore abyssale, un Poivre infernal et un Fruit du vide.', 'lys_celeste',
         keys('recolte', ['lys_celeste', 'spore_abyssale', 'poivre_infernal', 'fruit_du_vide'], False))
    seen('jardin_aquatique', 'Jardin aquatique', 'Récoltez à maturité une Algue turquoise, un Lotus céleste et un Corail noir.',
         'lotus_celeste', keys('recolte', ['algue_turquoise', 'lotus_celeste', 'corail_noir'], False))
    measure('aquarium', 'Aquarium du village', 'Ayez en même temps 6 bassins d’aquaculture peuplés des 6 espèces différentes.',
            'alevin_koi_celeste', 'fish', 6)
    counter('grand_troupeau', 'Grand troupeau', 'Récoltez une mangeoire entourée d’au moins 5 animaux.', 'mangeoire', 's_troupeau', 5)
    measure('annee_champs', 'Une année aux champs', 'Obtenez les 4 récoltes de saison et les 4 produits d’élevage de saison.',
            'bourgeon_floraison', 'milestones', targets=seasonal)
    measure('maitre_queux', 'Maître queux', 'Cuisinez un Ragoût des quatre saisons à la Taverne.', 'ragout_saisons', 'services',
            targets=['taverne/x_ragout_saisons'])
    measure('garde_manger', 'Garde-manger du terroir', 'Obtenez les 12 produits transformés du terroir.', 'fromage_affine',
            'milestones', targets=processed)

    # Classes et métiers
    measure('combattant', 'Combattant aguerri', 'Atteignez le rang 5 dans une classe.', 'iron_chestplate', 'class_rank', 5)
    measure('maitre_voie', 'Maître de sa voie', 'Atteignez le rang 8 dans un métier ou une classe.', 'diamond_pickaxe', 'rank', 8,
            frame='challenge')
    measure('nouvelle_voie', 'Nouvelle voie', 'Possédez 3 vocations.', 'name_tag', 'vocations', 3, frame='task')
    measure('touche_a_tout', 'Touche-à-tout', 'Débloquez les 12 vocations.', 'bundle', 'vocations', 12)
    measure('polyvalent', 'Polyvalent', 'Atteignez le rang 3 dans 6 vocations différentes.', 'crafting_table', 'ranked', 6,
            threshold=3)

    # Factions et alliances
    measure('pacte_scelle', 'Pacte scellé', 'Concluez une alliance avec une faction.', 'white_banner', 'milestones', 1,
            miles('alliance_'), frame='task')
    measure('quatre_peuples', 'Union des quatre peuples', 'Concluez les alliances avec les 4 factions.', 'yellow_banner',
            'milestones', targets=miles('alliance_'))
    measure('appel_champions', 'Appel aux champions', 'Appelez au moins une fois chacun des 4 boss alliés.', 'goat_horn',
            'milestones', targets=miles('allie_'))
    measure('grande_alliance', 'Grande alliance', 'Remplissez un contrat « Grande alliance ».', 'sceau_alliance', 'services', 1,
            services(lambda w, s: s['id'] == 'x_commun_2'))
    add('heros_factions', 'Héros des factions', 'Atteignez le rang Héros (300 de réputation) auprès d’une faction.',
        'golden_helmet', 'reputation', count=300, frame='challenge')
    measure('ami_de_tous', 'Ami de tous', 'Atteignez 160 de réputation auprès des 4 factions.', 'cake', 'factions', 4,
            threshold=160, frame='challenge')
    measure('tableau_chasse', 'Tableau de chasse', 'Accomplissez 10 contrats de chasse différents.', 'crossbow', 'contracts', 10)

    # Événements
    counter('oeil_tempete', 'Œil de la tempête', 'Vainquez 15 monstres au cours d’une même marée de fracture.', 'lightning_rod',
            's_maree_max', 15)
    measure('trace_marees', 'Sur la trace des marées', 'Vainquez un monstre pendant des marées situées dans 3 biomes différents.',
            'crying_obsidian', 'discovered', 3, ['maree'])
    measure('veilleur_nuit', 'Veilleur de nuit', 'Réussissez le défi « Nuit de défense ».', 'lantern', 'milestones',
            targets=['defi_defense'])
    measure('calendrier', 'Calendrier du village', 'Profitez d’une offre de chacune des 4 saisons à la Taverne ou à la Serre des cendres.',
            'clock', 'milestones', targets=miles('saison_'))
    measure('routes_lointaines', 'Routes lointaines', 'Ramenez des caravanes venues de 3 biomes différents.', 'ambre_routes',
            'discovered', 3, ['caravane'])

    # Musée
    add('collection_eaux', 'Collection : Eaux brisées', 'Complétez la collection Eaux brisées du musée.', 'carpe_turquoise',
        'collection', tb('eaux_brisees'), 1)
    add('collection_caravanes', 'Collection : Trésors des caravanes', 'Complétez la collection Trésors des caravanes du musée.',
        'gemme_caravanes', 'collection', tb('caravanes'), 1)
    measure('memoire_retrouvee', 'Mémoire retrouvée', f'Complétez les {gallery} collections de la galerie.', 'decorated_pot',
            'gallery', gallery, frame='challenge')
    measure('salle_trophees', 'Salle des trophées', 'Donnez 15 trophées de chasse différents aux ailes du musée.',
            'trophee_creeper', 'trophies', 15)
    measure('mecene', 'Mécène', 'Donnez 100 pièces au musée.', 'painting', 'donations', 100)

    # Ateliers, alchimie et arcanes
    counter('expert_trouvailles', 'Expert en trouvailles', 'Identifiez 20 objets inconnus au Laboratoire ou au Musée.',
            'objet_inconnu', 'identify', 20)
    counter('oreille_attentive', 'Oreille attentive', 'Écoutez 10 rumeurs à la Taverne.', 'paper', 'rumor', 10)
    counter('lecteur_etoiles', 'Lecteur d’étoiles', 'Obtenez 5 indices de donjon à l’Observatoire.', 'spyglass', 'clue', 5)
    counter('boussole_parfaite', 'Boussole parfaite', 'Améliorez une boussole d’éclat au rang 5.', 'boussole_bleu', 's_boussole', 5)
    measure('accords', 'Accords multiples', 'Accordez-vous avec 8 éclats différents au Sanctuaire des fragments.', 'eclat_cyan',
            'services', 8, services(lambda w, s: s['type'] == 'attune'))
    counter('seize_voix', 'Les seize voix', 'Exposez les 16 éclats en même temps au Sanctuaire des fragments.', 'eclat_magenta',
            'exhibited_max', 16, frame='challenge')
    seen('quatre_elements', 'Les quatre éléments', 'Buvez chacune des 4 infusions de l’Alchimiste : feu, eau, terre et air.',
         'infusion_feu', keys('utilise', [f'infusion_{e}' for e in ('feu', 'eau', 'terre', 'air')]))
    seen('arsenal', 'Arsenal arcanique', 'Utilisez au moins une fois chacun des 5 objets arcaniques.', 'sceptre_bond',
         keys('utilise', ['baguette_lumiere', 'orbe_rappel', 'sceptre_bond', 'talisman_garde', 'grimoire_tempete']))
    counter('mains_or', 'Mains d’or', 'Réalisez 200 fabrications dans les ateliers.', 'smithing_table', 'craft', 200)
    measure('tournee_ateliers', 'Tournée des ateliers', 'Utilisez un service dans 20 ateliers différents.', 'stonecutter',
            'workshops', 20)

    # Quêtes
    trials = quests(lambda q: '_epreuve_' in q)
    local = quests(lambda q: q.startswith(('monde_', 'terroir_')))
    add('premiers_pas', 'Premiers pas', 'Terminez 10 quêtes.', 'book', 'quests', count=10, frame='task')
    add('chroniqueur', 'Chroniqueur infatigable', 'Terminez 200 quêtes.', 'bookshelf', 'quests', count=200, frame='challenge')
    measure('seize_boussoles', 'Seize boussoles', 'Terminez les 16 quêtes de boussole du Cartographe.', 'compass', 'quests',
            targets=quests(lambda q: q.startswith('boussole_')))
    measure('epreuves', 'Épreuves surmontées', f'Terminez les {len(trials)} quêtes d’épreuve qui débloquent un niveau de bâtiment.',
            'trial_key', 'quests', targets=trials, frame='challenge')
    measure('gens_du_pays', 'Gens du pays', 'Terminez les 7 quêtes du monde vivant et les 6 quêtes du terroir.', 'hay_block',
            'quests', targets=local)
    measure('dernier_chapitre', 'Le dernier chapitre', 'Terminez la quête d’épilogue « Le dernier palier ».', 'written_book',
            'quests', targets=[X['epilogue']['quests'][-1]], frame='challenge')
    assert len(ADDED) == 85, len(ADDED)


def mastery():
    buildings = folder('building')
    existing = {(a.get('target'), a.get('count')) for a in folder('achievement').values() if a['type'] == 'building'}
    order = 400
    for b, d in buildings.items():
        top = d['levels'][-1]['level']
        if (tb(b), top) not in existing:
            order += 1
            n = tr(d['name'])
            write(f'monument_{b}_{top}', f'{n} niveau {top}', f'Amenez le bâtiment {n} au niveau {top}.', 'beacon', 'building',
                  tb(b), top, cat='monument', frame='challenge', order=order)
    vocations = []
    for fam, label in (('profession', 'du métier'), ('classe', 'de la classe')):
        for v, d in sorted(folder(fam).items(), key=lambda e: e[1].get('order', 0)):
            vocations.append(v)
            n, top = tr(d['name']), len(d['levels'])
            write(f'maitrise_{v}', f'Maîtrise : {n}', f'Atteignez le rang {top}, le rang maximum {label} {n}.', d['icon'],
                  'progress', 'mastery', top, [tb(v)], cat='mastery', frame='challenge', order=420 + len(vocations))
    write('maitrise_totale', 'Maîtrise absolue',
          'Amenez tous les bâtiments à leur niveau maximum et tous les métiers et toutes les classes à leur rang maximum.',
          'nether_star', 'progress', 'mastery_all', len(buildings) + len(vocations), cat='mastery', frame='challenge', order=450)


def fix(aid, name=None, desc=None, **changes):
    d = rd(f'achievement/{aid}')
    d.update(changes)
    wr(f'achievement/{aid}', d)
    if name:
        NEW[d['name']] = name
    if desc:
        NEW[d['description']] = desc


def fixes():
    fix('x_familiers', desc='Nourrissez vos familiers 20 fois, ou amenez un familier au niveau 10.', type='progress', target='fed')
    fix('x_echos', 'Chasseur d’échos', 'Vainquez les 16 gardiens d’éclat après la fin de La Fracture.', type='progress',
        target='milestones', targets=miles('echo_'))
    fix('x_relais', desc='Changez 20 fois de dimension par les portes du relais.')
    fix('x_defis', desc='Réussissez chacun des 4 défis de village.', type='progress', target='milestones', targets=miles('defi_'))
    fix('atelier_arcanes', desc='Apprenez les 5 savoirs arcaniques.', type='progress', target='known')
    fix('atelier_marche', type='progress', target='trades')
    fix('boss_final', 'Vainqueur de la Fracture')
    fix('reputation', 'Ami fidèle', 'Atteignez le rang Ami fidèle (160 de réputation) auprès d’une faction.')
    fix('metier', desc='Atteignez le rang 5 dans un métier.')
    fix('zombies', desc='Éliminez cent zombies, momifiés, noyés ou zombies-villageois.',
        targets=['minecraft:husk', 'minecraft:drowned', 'minecraft:zombie_villager'])

    # Sources de secours pour les pièces rares ou uniques du musée.
    offers = [
        ('secours_pigstep', 9, 'music_disc_pigstep', 'Retrouver le disque Pigstep', cost(('denier', 96), ('gold_block', 4))),
        ('secours_tete_dragon', 18, 'dragon_head', 'Reconstituer une tête de dragon', cost(('denier', 128), ('dragon_breath', 4))),
        ('secours_noyau', 20, 'heavy_core', 'Reconstituer un noyau lourd', cost(('denier', 128), ('breeze_rod', 16))),
        ('secours_oeuf', 20, 'dragon_egg', 'Reconstituer l’œuf de dragon',
         cost(('denier', 192), ('echo_fracture', 4), ('dragon_breath', 8))),
    ]
    w = rd('workshop/musee')
    w['services'] = [s for s in w['services'] if not s['id'].startswith('secours_')]
    for sid, level, item, name, price in offers:
        k = f'workshop.{NS}.musee.{sid}'
        NEW[k] = name
        NEW[k + '.desc'] = 'Le conservateur retrouve cette pièce rare pour compléter les ailes du musée.'
        w['services'].append({'id': sid, 'type': 'craft', 'name': k, 'level': level, 'description': k + '.desc', 'cost': price,
                              'output': cost((item, 1)), 'icon': it(item), 'cooldown_seconds': 1200})
    wr('workshop/musee', w)


# Deux apparences à acheter, de prix croissant, puis une quête et un succès ou une seconde quête.
SKINS = {
    'glaneur': [cost(('denier', 8), ('wheat', 16)), cost(('denier', 24), ('hay_block', 4)),
                ('quest', 'eclat_rose'), ('achievement', 'atelier_recoltes')],
    'eclaireur': [cost(('denier', 12), ('feather', 12)), cost(('denier', 32), ('spyglass', 1)),
                  ('quest', 'eclat_bleu'), ('achievement', 's_lecteur_etoiles')],
    'gardien': [cost(('denier', 16), ('iron_ingot', 8)), cost(('denier', 40), ('diamond', 2)),
                ('quest', 'eclat_rouge'), ('achievement', 'contrats')],
    'ondin': [cost(('denier', 20), ('prismarine_shard', 8)), cost(('denier', 48), ('nautilus_shell', 2)),
              ('quest', 'eclat_cyan'), ('quest', 'alchimiste_3')],
    'passeur': [cost(('denier', 24), ('ender_pearl', 4)), cost(('denier', 64), ('ender_eye', 4)),
                ('quest', 'eclat_blanc'), ('achievement', 's_guide_mondes')],
}


def read_png(path):
    data, pos, idat = path.read_bytes(), 8, b''
    while pos < len(data):
        n, kind = struct.unpack('>I4s', data[pos:pos + 8])
        body = data[pos + 8:pos + 8 + n]
        if kind == b'IHDR':
            w, h = struct.unpack('>II', body[:8])
        elif kind == b'IDAT':
            idat += body
        pos += 12 + n
    raw, stride, prev, rows = zlib.decompress(idat), w * 4, bytearray(w * 4), []
    for y in range(h):
        f = raw[y * (stride + 1)]
        row = bytearray(raw[y * (stride + 1) + 1:(y + 1) * (stride + 1)])
        for i in range(stride):
            a = row[i - 4] if i >= 4 else 0
            b, c = prev[i], prev[i - 4] if i >= 4 else 0
            if f == 1:
                row[i] = (row[i] + a) & 255
            elif f == 2:
                row[i] = (row[i] + b) & 255
            elif f == 3:
                row[i] = (row[i] + (a + b) // 2) & 255
            elif f == 4:
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                row[i] = (row[i] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        rows.append(row)
        prev = row
    return w, h, rows


def write_png(path, w, h, rows):
    def chunk(t, d):
        return struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d))
    raw = b''.join(b'\0' + bytes(r) for r in rows)
    path.write_bytes(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0))
                     + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b''))


def plain_look(fid, sid):
    """The dull look of a familiar that wears no appearance."""
    tex = ROOT / f'assets/{NS}/textures/entity'
    w, h, rows = read_png(tex / f'familier_{fid}_{sid}.png')
    for r in rows:
        for i in range(0, len(r), 4):
            v = int(40 + (r[i] * 0.3 + r[i + 1] * 0.59 + r[i + 2] * 0.11) * 0.6)
            r[i], r[i + 1], r[i + 2] = min(255, v + 8), min(255, v + 3), v
    write_png(tex / f'familier_{fid}_neutre.png', w, h, rows)


def skins():
    x = rd('expansion/monde')
    hints = {m['id']: m['hint'] for m in x['milestones']}
    for f in x['familiars']:
        for s, rule in zip(f['skins'], SKINS[f['id']]):
            for old in ('level', 'biome', 'requires', 'cost', 'target'):
                s.pop(old, None)
            if isinstance(rule, list):
                s['unlock'], s['cost'] = 'cost', rule
                hint = 'Achetez cette apparence à la ménagerie.'
            else:
                how, target = rule
                s['unlock'], s['target'] = how, tb(target)
                if how == 'quest':
                    hint = f'Terminez la quête « {tr(Q[target]["title"])} ».'
                else:
                    a = rd(f'achievement/{target}')
                    hint = f'Obtenez le succès « {tr(a["name"])} » : {tr(a["description"])}'
            NEW[s['hint']] = hint
            NEW[hints[f'familier_{f["id"]}_{s["id"]}']] = hint
        plain_look(f['id'], f['skins'][0]['id'])
    wr('expansion/monde', x)


def check():
    known_services = set(services(lambda w, s: True))
    for p in (D / 'achievement').glob('*.json'):
        a = rd(f'achievement/{p.stem}')
        if a['type'] != 'progress':
            continue
        members = a.get('targets', [])
        assert a.get('count', len(members)) <= max(len(members), a.get('count', 0)) and (members or 'count' in a), p
        if members:
            assert a.get('count', len(members)) <= len(members) or a['target'] in ('discovered', 'mastery'), p
        for m in members:
            if a['target'] == 'milestones':
                assert m in MILES, m
            elif a['target'] == 'services':
                assert m in known_services, m
            elif a['target'] == 'quests':
                assert m.split(':')[1] in Q, m
            elif m.startswith('recolte|'):
                assert m[8:] in CROPS, m


def main():
    NEW[f'gui.{NS}.completion.category.exploration'] = 'Exploration'
    NEW[f'gui.{NS}.completion.category.mastery'] = 'Maîtrise'
    NEW[f'gui.{NS}.expansion.buy'] = 'Acheter'
    NEW[f'gui.{NS}.expansion.no_skin'] = '· aucune apparence débloquée'
    proposals()
    mastery()
    fixes()
    skins()
    check()
    lang(NEW)
    print(f'{len(ADDED)} succès ajoutés, {len(list((D / "achievement").glob("*.json")))} au total')


if __name__ == '__main__':
    main()
