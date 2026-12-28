#!/usr/bin/env python3
"""Produit l'extension 1.2.0 : monde vivant, familiers et agriculture avancée."""
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from schematic_io import D, ROOT, lang, mc, rd, tb, wr, write_nbt  # noqa: E402
from generate_secondary import BARREL, CHEST, COSTS, F, need  # noqa: E402
from generate_levels import pal  # noqa: E402
import extension_plans as plans  # noqa: E402
import secondary_tiers as tiers  # noqa: E402
import generate_extension as ext  # noqa: E402
import generate_expansion_assets as assets  # noqa: E402
import expansion_catalog as cat  # noqa: E402

L = ext.L
key = ext.key
fx = ext.fx
OWN = set(cat.ITEMS) | set(cat.BLOCKS) | {f'graines_{c}' for c in cat.CROPS}
ext.OWN |= OWN
it, c = ext.it, ext.c
ext.ACH[0] = 100
LANG = json.loads((ROOT / 'assets/terres_brisees/lang/fr_fr.json').read_text(encoding='utf-8'))


def name_of(i):
    if i in cat.ITEMS:
        return cat.ITEMS[i][0]
    if i in cat.BLOCKS:
        return cat.BLOCKS[i][0]
    return LANG.get(f'item.terres_brisees.{i}', i)


def biome_name(b):
    return LANG[f'biome.terres_brisees.{b}']


def quest(q, *a, **kw):
    ext.quest(q, *a, **kw)


def obj(kind, target, n=1):
    return ext.objective(kind, target, n)


def build(b, n):
    return {'type': 'build', 'building': tb(b), 'level': n}


reward = ext.reward

# ------------------------------------------------------------------ buildings

BUILDINGS = [
    ('menagerie', 'Ménagerie', ('ferme', 1), 10, ('leather', 8), 'lien_familier',
     'Le refuge où l’on adopte et entraîne les familiers.',
     pal('oak_planks', 'spruce_log', 'spruce_planks', 'spruce_planks', 'moss_block', 'spruce_stairs', 'hay_block'), 'spruce', 'hay_block',
     [BARREL, 'hay_block', CHEST, 'hay_block'], ['hay_block', BARREL], ['hay_block', 'composter']),
    ('relais_dimensions', 'Relais des dimensions', ('mairie', 20), 20, ('ender_pearl', 4), 'cle_relais',
     'Des portes stables relient la surface, le Paradis et les Enfers souterrains.',
     pal('polished_deepslate', 'quartz_pillar', 'deepslate_tiles', 'polished_andesite', 'deepslate_tiles', 'deepslate_tile_stairs', 'sea_lantern',
         'light_blue_stained_glass'), 'dark_oak', 'lodestone', ['amethyst_block', 'obsidian', 'amethyst_block', 'obsidian'],
     ['amethyst_block', 'bookshelf'], ['amethyst_block', 'bookshelf']),
    ('bastion_gardiens', 'Bastion des Gardiens', ('mairie', 10), 10, ('shield', 2), 'sceau_gardiens',
     'La forteresse des Gardiens de l’Aube alliés au village.',
     pal('stone_bricks', 'polished_andesite', 'chiseled_stone_bricks', 'stone_bricks', 'deepslate_bricks', 'deepslate_brick_stairs', 'gold_block',
         'red_stained_glass'), 'spruce', 'lodestone', [F('anvil'), 'smithing_table', F('anvil'), 'smithing_table'], [BARREL, CHEST], [BARREL, CHEST]),
    ('grange_moissonneurs', 'Grange des Moissonneurs', ('mairie', 10), 10, ('hay_block', 8), 'epices_moissonneurs',
     'Les réserves des Moissonneurs alliés au village.',
     pal('red_terracotta', 'oak_log', 'oak_planks', 'oak_planks', 'dark_oak_planks', 'dark_oak_stairs', 'hay_block'), 'oak', 'composter',
     ['hay_block', BARREL, 'hay_block', BARREL], ['hay_block', 'hay_block'], [BARREL, 'composter']),
    ('forge_artisans', 'Atelier des Artisans', ('mairie', 10), 10, ('copper_ingot', 16), 'rouage_artisans',
     'L’atelier de la Guilde des Artisans alliée au village.',
     pal('bricks', 'dark_oak_log', 'polished_andesite', 'smooth_stone', 'waxed_cut_copper', 'waxed_cut_copper_stairs', 'waxed_copper_block'), 'dark_oak',
     'smithing_table', [F('blast_furnace'), 'crafting_table', F('stonecutter'), F('anvil')], [BARREL, CHEST], ['crafting_table', BARREL]),
    ('comptoir_arpenteurs', 'Comptoir des Arpenteurs', ('mairie', 10), 10, ('map', 8), 'etoffe_arpenteurs',
     'Le comptoir des Arpenteurs alliés au village.',
     pal('smooth_sandstone', 'jungle_log', 'cut_sandstone', 'jungle_planks', 'green_terracotta', 'jungle_stairs', 'emerald_block'), 'jungle',
     'cartography_table', [CHEST, BARREL, CHEST, BARREL], ['bookshelf', CHEST], [BARREL, BARREL]),
]
BNAME = {b[0]: b[1] for b in BUILDINGS}
STATION = {}


def bname(b):
    return BNAME.get(b) or LANG[f'building.terres_brisees.{b}']


def buildings():
    for i, (b, name, pre, base, extra, icon, desc, P, wood, st, back, left, right) in enumerate(BUILDINGS):
        size, levels, station = plans.generic(P, wood, st, back, left, right)
        size, more = tiers.extend(levels[-1], size, P, *ext.GENERIC)
        levels = levels + more
        STATION[b] = station
        out = []
        for n, blocks in enumerate(levels, 1):
            write_nbt(f'{b}/niveau_{n}', blocks, size)
            lv = {'level': n, 'schematic': tb(f'{b}/niveau_{n}')}
            if n == 1:
                lv['unlock'] = {'type': 'quest'}
                lv['requires'] = [need(*pre)]
                lv['cost'] = c(('iron_ingot', 8), extra)
            else:
                lv['requires'] = [need('mairie', tiers.spread(base, 1, n) if b != 'menagerie' else (n * 2 if n <= 6 else tiers.spread(12, 6, n)))]
                lv['cost'] = list(COSTS[n] if n <= 5 else tiers.cost(n))
                if n == 12:
                    lv['cost'] += c(('plan_ancien', 1))
                if n == 20:
                    lv['cost'] += c(('cle_architecte', 1))
            out.append(lv)
        wr(f'building/{b}', {'name': key(f'building.terres_brisees.{b}', name),
                             'description': key(f'building.terres_brisees.{b}.description', desc),
                             'footprint': list(size), 'order': 19 + i, 'max_level': tiers.MAX, 'levels': out})
        quest(f'{b}_10', f'{name} : le dixième palier', f'Amenez le bâtiment {name} au niveau 10.', 700 + 2 * i, [need(b, 5)],
              [build(b, 10)], [reward('denier', 64), reward('diamond', 3)], auto_start=True)
        quest(f'{b}_20', f'{name} : le couronnement', f'Achevez le bâtiment {name} au niveau 20.', 701 + 2 * i, [need(b, 10)],
              [build(b, 20)], [reward('denier', 128), reward('netherite_scrap', 2)], auto_start=True)
        ext.achievement(f'monument_{b}_20', f'{name} niveau 20', f'Amenez le bâtiment {name} au niveau 20.', 'monument', icon, 'building', tb(b), 20,
                        'challenge')
        ext.page(f'batiment_{b}', 60 + i, name, desc + '\n\nSes services s’ouvrent depuis les Ateliers ou par un clic droit sur son poste de travail.',
                 requires=need(b, 1))

    quest('menagerie', 'Un refuge pour les familiers', 'Préparez un abri pour accueillir des familiers au village.', 690, [need('ferme', 1)],
          [obj('collect', 'leather', 8), obj('collect', 'wheat', 16)],
          [{'type': 'unlock_schematic', 'building': tb('menagerie'), 'level': 1}, reward('lien_familier', 1)])
    quest('relais_dimensions', 'Des portes stables', 'Rassemblez de quoi stabiliser un passage entre les dimensions.', 691, [need('mairie', 20)],
          [obj('collect', 'ender_pearl', 4), obj('collect', 'obsidian', 8)],
          [{'type': 'unlock_schematic', 'building': tb('relais_dimensions'), 'level': 1}, reward('denier', 24)])
    for i, (f, (b, name, ally, _)) in enumerate(cat.FACTION_BUILDINGS.items()):
        fn, goods, _ = ext.FACTIONS[f]
        quest(f'alliance_{f}', f'Alliance : {fn}',
              f'Gagnez 30 points de confiance auprès de {fn} à la taverne et au marché, puis rapportez leur marchandise.', 692 + i,
              [need('taverne', 1), need('marche', 1)], [obj('collect', goods, 2)],
              [{'type': 'unlock_schematic', 'building': tb(b), 'level': 1}, reward('sceau_alliance', 1)])


# ------------------------------------------------------------------ workshops

class W:
    def __init__(self, b, desc=None, icon=None, order=0, **kw):
        self.b = b
        path = D / f'workshop/{b}.json'
        if b in BNAME or b == 'cartographe':
            self.d = {'building': tb(b), 'description': key(f'workshop.terres_brisees.{b}', desc), 'icon': it(icon), 'order': order}
            if b in STATION:
                self.d['station'] = list(STATION[b])
            self.d.update(**kw, services=[])
        else:
            self.d = json.loads(path.read_text(encoding='utf-8'))
            self.d['services'] = [s for s in self.d['services'] if not s['id'].startswith('x_')]
            for k, v in kw.items():
                self.d[k] = v

    def s(self, sid, kind, name, desc='', level=1, cost=None, out=None, **kw):
        sid = 'x_' + sid
        k = f'workshop.terres_brisees.{self.b}.{sid}'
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
        if 'loot' in kw:
            kw['loot'] = [{'item': it(i), 'count': n, 'weight': w} for i, n, w in kw['loot']]
        s.update(kw)
        self.d['services'].append(s)
        return f'{self.b}/{sid}'

    def x(self, sid, action, name, desc, level=1, **kw):
        return self.s(sid, 'expansion', name, desc, level, target=tb(action), **kw)

    def done(self):
        wr(f'workshop/{self.b}', self.d)


def workshops():
    # Market
    m = W('marche')
    for s in m.d['services']:
        if s.get('faction') and s['type'] in ('buy', 'sell') and not s.get('reputation'):
            s['reputation'] = 1
    m.x('caravane', 'caravane', 'Envoyer une caravane', 'Lance une caravane vers un biome brisé lointain. Escortez-la à l’aller et au retour.',
        cost=[('denier', 12), ('bread', 8)], icon='gemme_caravanes', cooldown_seconds=300)
    goods = [('riz_azur', 8, 12, 1), ('melon_dore', 8, 14, 1), ('carpe_turquoise', 4, 12, 1), ('truite_givre', 4, 14, 2),
             ('anguille_braise', 4, 14, 2), ('poisson_lune', 4, 16, 3), ('koi_celeste', 4, 22, 5), ('raie_abyssale', 4, 24, 6),
             ('algue_turquoise', 8, 10, 1), ('lotus_celeste', 4, 18, 5), ('corail_noir', 4, 20, 6), ('tomate_arcanique', 8, 14, 2),
             ('safran_pale', 4, 16, 3), ('lys_celeste', 4, 20, 5), ('spore_abyssale', 4, 22, 6), ('poivre_infernal', 4, 16, 4),
             ('fruit_du_vide', 4, 24, 8), ('farine_azur', 4, 14, 2), ('fromage_affine', 2, 16, 3), ('poisson_fume', 4, 18, 2)]
    for g, n, p, lv in goods:
        m.s(f'vendre_{g}', 'sell', f'Vendre : {name_of(g)}', 'Le prix suit le cours du jour.', lv, cost=[(g, n)], icon=g, price=p)
        if g in ('riz_azur', 'melon_dore', 'carpe_turquoise', 'farine_azur'):
            m.s(f'acheter_{g}', 'buy', f'Acheter : {name_of(g)}', 'Le prix suit le cours du jour.', lv, out=[(g, n)], icon=g, price=p)
    for g in cat.RARE:
        m.s(f'vendre_{g}', 'sell', f'Vendre : {name_of(g)}', 'Les marchands paient cher les marchandises de caravane.', 1, cost=[(g, 1)], icon=g, price=48)
    for s, _, _ in cat.SEASONS:
        for g in (cat.SEASONAL[s], cat.LIVESTOCK[s]):
            m.s(f'vendre_{g}', 'sell', f'Vendre : {name_of(g)}', 'Produit de saison.', 1, cost=[(g, 4)], icon=g, price=16)
    m.s('acheter_appat', 'buy', 'Acheter : Appâts', 'Pour nourrir les bassins d’aquaculture.', 1, out=[('appat', 8)], price=8)
    m.s('acheter_fourrage', 'buy', 'Acheter : Fourrage', 'Pour remplir les mangeoires.', 1, out=[('fourrage', 8)], price=8)
    for i, f in enumerate(ext.FACTIONS):
        g = ['poisson_fume', 'fromage_affine', 'sauce_arcanique', 'galette_doree'][i]
        m.s(f'commande_{f}', 'sell', f'Commande de {ext.FACTIONS[f][0]} : {name_of(g)}', 'Cette faction achète vos produits et s’en souvient.', 1,
            cost=[(g, 2)], icon=g, price=20, faction=f, reputation=3, cooldown_seconds=60)
    m.s('acheter_alevin', 'buy', 'Acheter : Alevin de carpe turquoise', 'Les Moissonneurs élèvent des alevins.', 1, out=[('alevin_carpe_turquoise', 1)],
        price=12, faction='moissonneurs', reputation=1)
    m.done()

    # Tavern
    t = W('taverne')
    t.s('soupe_lotus', 'craft', 'Cuisiner une soupe de lotus', cat.ITEMS['soupe_lotus'][1], 3,
        cost=[('lotus_celeste', 1), ('riz_azur', 2), ('bowl', 1)], out=[('soupe_lotus', 2)])
    t.s('brochette', 'craft', 'Griller une brochette abyssale', cat.ITEMS['brochette_abyssale'][1], 5,
        cost=[('raie_abyssale', 1), ('spore_abyssale', 1), ('poivre_infernal', 1), ('stick', 1)], out=[('brochette_abyssale', 2)])
    t.s('galette', 'craft', 'Cuire une galette dorée', cat.ITEMS['galette_doree'][1], 1,
        cost=[('farine_azur', 1), ('melon_dore', 1), ('egg', 1)], out=[('galette_doree', 2)])
    t.s('poisson_sauce', 'craft', 'Poisson à la sauce arcanique', 'Un plat de la maison.', 2,
        cost=[('poisson_lune', 1), ('sauce_arcanique', 1)], out=[('poisson_fume', 3)])
    t.s('ragout_saisons', 'craft', 'Ragoût des quatre saisons', cat.ITEMS['ragout_saisons'][1], 10,
        cost=[(cat.SEASONAL[s], 1) for s, _, _ in cat.SEASONS] + [('bowl', 1)], out=[('ragout_saisons', 2)])
    seasonal = {
        'floraison': ('fromage_affine', [('lait_floraison', 1), ('bourgeon_floraison', 2)], 'moissonneurs'),
        'ardeur': ('galette_doree', [('fruit_ardeur', 2), ('farine_azur', 1)], 'artisans'),
        'declin': ('cidre_declin', [('feuille_declin', 2), ('oeuf_declin', 1), ('glass_bottle', 1)], 'arpenteurs'),
        'givre': ('the_givre', [('baie_givre', 2), ('glass_bottle', 1)], 'gardiens'),
    }
    for s, sn, _ in cat.SEASONS:
        dish, cost, f = seasonal[s]
        t.s(f'saison_{s}', 'craft', f'{sn} : {name_of(dish)}', f'Offre de la saison {sn.lower()}.', 1, cost=cost, out=[(dish, 3)], season=s)
        t.s(f'contrat_{s}', 'contract', f'Contrat de {sn.lower()}', f'Une commande propre à la saison {sn.lower()}.', 1,
            cost=[(cat.SEASONAL[s], 6), (cat.LIVESTOCK[s], 2)], out=[('denier', 32)], icon=cat.SEASONAL[s], faction=f, reputation=8,
            season=s, cooldown_seconds=300)
    t.s('contrat_poisson', 'contract', 'Contrat : la marée du jour', 'Livrez des poissons fumés.', 2, cost=[('poisson_fume', 6)], out=[('denier', 28)],
        icon='poisson_fume', faction='moissonneurs', reputation=6, group='contrats_terroir')
    t.s('contrat_fromage', 'contract', 'Contrat : le plateau de fromages', 'Livrez des fromages affinés.', 3, cost=[('fromage_affine', 4)],
        out=[('denier', 32)], icon='fromage_affine', faction='gardiens', reputation=6, group='contrats_terroir')
    t.s('contrat_rare', 'contract', 'Contrat : l’encens des voyageurs', 'Livrez une marchandise de caravane.', 4, cost=[('encens_ancien', 1)],
        out=[('denier', 64)], icon='encens_ancien', faction='arpenteurs', reputation=10, group='contrats_terroir')
    t.done()

    # Farm
    f = W('ferme')
    f.s('fourrage', 'craft', 'Préparer du fourrage', cat.ITEMS['fourrage'][1], cost=[('wheat', 4), ('wheat_seeds', 4)], out=[('fourrage', 6)])
    f.s('appat', 'craft', 'Préparer des appâts', cat.ITEMS['appat'][1], cost=[('wheat_seeds', 4), ('cod', 1)], out=[('appat', 6)])
    f.s('canal', 'craft', 'Creuser des canaux d’irrigation', 'Accélère les cultures voisines et permet les cultures irriguées.',
        cost=[('stone_bricks', 4), ('water_bucket', 1)], out=[('canal_irrigation', 4), ('bucket', 1)])
    f.s('bassin', 'craft', 'Construire un bassin d’aquaculture', 'À poser contre de l’eau. Relâchez-y un alevin puis nourrissez-le.',
        cost=[('oak_planks', 8), ('glass', 4), ('water_bucket', 1)], out=[('bassin_aquaculture', 1), ('bucket', 1)])
    f.s('mangeoire', 'craft', 'Construire une mangeoire', 'Remplie de fourrage, elle récolte le produit de saison des animaux proches.',
        cost=[('oak_planks', 6), ('hay_block', 1)], out=[('mangeoire', 1)])
    f.s('lit_algues', 'craft', 'Préparer un lit d’algues', 'Support des cultures aquatiques.', cost=[('sand', 2), ('kelp', 2)], out=[('lit_algues', 2)])
    f.s('graines_riz', 'craft', 'Semences de riz d’azur', cost=[('wheat_seeds', 4), ('kelp', 2)], out=[('graines_riz_azur', 2)], cooldown_seconds=120)
    f.s('graines_melon', 'craft', 'Semences de melon doré', cost=[('melon_seeds', 2), ('gold_nugget', 4)], out=[('graines_melon_dore', 2)],
        cooldown_seconds=120)
    f.s('graines_algue', 'craft', 'Semences d’algue turquoise', cost=[('kelp', 4), ('bone_meal', 2)], out=[('graines_algue_turquoise', 2)],
        cooldown_seconds=120)
    f.s('farine', 'craft', 'Moudre la farine d’azur', cost=[('riz_azur', 3)], out=[('farine_azur', 2)])
    f.s('fumer', 'craft', 'Fumer du poisson', cost=[('carpe_turquoise', 2), ('coal', 1)], out=[('poisson_fume', 3)])
    f.s('fumer_truite', 'craft', 'Fumer de la truite', level=2, cost=[('truite_givre', 2), ('coal', 1)], out=[('poisson_fume', 4)])
    f.s('fromage', 'craft', 'Affiner du fromage', level=2, cost=[('lait_floraison', 2)], out=[('fromage_affine', 2)])
    f.s('fromage_simple', 'craft', 'Fromage de ferme', level=3, cost=[('milk_bucket', 1), ('riz_azur', 2)], out=[('fromage_affine', 1), ('bucket', 1)])
    f.s('engrais', 'craft', 'Préparer de l’engrais riche', cat.ITEMS['engrais'][1], 2, cost=[('bone_meal', 4), ('algue_turquoise', 2)], out=[('engrais', 4)])
    f.s('friandise', 'craft', 'Friandises de familier', level=1, cost=[('farine_azur', 1), ('melon_dore', 1)], out=[('friandise', 3)])
    f.done()

    # Greenhouse
    g = W('serre_des_cendres')
    g.s('verre_serre', 'craft', 'Verre de serre', 'Posé au-dessus des cultures, il accélère leur pousse.', cost=[('glass', 8), ('bone_meal', 2)],
        out=[('verre_serre', 8)])
    for i, cr in enumerate(['tomate_arcanique', 'safran_pale']):
        g.s(f'semence_{cr}', 'craft', f'Semences : {name_of(cr)}', level=1 + 2 * i, cost=[('wheat_seeds', 4), ('bone_meal', 4), ('denier', 6)],
            out=[(f'graines_{cr}', 2)], cooldown_seconds=120)
        g.s(f'bac_{cr}', 'grow', f'Bac : {name_of(cr)}', 'Confiez des graines à un bac de la serre, puis revenez récolter.', 1 + 2 * i,
            cost=[(f'graines_{cr}', 1)], out=[(cr, 4), (f'graines_{cr}', 2)], seconds=150)
    for s, sn, _ in cat.SEASONS:
        p = cat.SEASONAL[s]
        g.s(f'bac_{s}', 'grow', f'Bac de {sn.lower()}', f'Culture de saison : {name_of(p)}.', 1, cost=[('wheat_seeds', 2), ('bone_meal', 2)],
            out=[(p, 6)], seconds=120, season=s)
    g.s('sauce', 'craft', 'Préparer une sauce arcanique', level=2, cost=[('tomate_arcanique', 3), ('safran_pale', 1)], out=[('sauce_arcanique', 2)])
    g.s('confiture', 'craft', 'Confiture céleste', level=4, cost=[('lys_celeste', 2), ('sugar', 1), ('glass_bottle', 1)], out=[('confiture_celeste', 2)])
    g.s('nectar', 'craft', 'Presser un nectar du vide', level=6, cost=[('fruit_du_vide', 2), ('glass_bottle', 1)], out=[('nectar_vide', 2)])
    g.s('engrais_serre', 'fertilize', 'Engrais riche', 'Fait avancer toutes les cultures plantées dans la serre.', 2, cost=[('engrais', 1)],
        icon='engrais', cooldown_seconds=30)
    for cr, soil, mat, lv in [('lys_celeste', 'terreau_celeste', 'quartz', 4), ('spore_abyssale', 'terreau_abyssal', 'deepslate', 6),
                              ('poivre_infernal', 'terreau_infernal', 'netherrack', 3), ('fruit_du_vide', 'terreau_vide', 'end_stone', 8)]:
        g.s(soil, 'craft', name_of(soil), f'Support de la culture {name_of(cr)}.', lv, cost=[('dirt', 2), (mat, 2), ('bone_meal', 1)], out=[(soil, 2)])
    g.done()

    # Cartographer
    k = W('cartographe', 'Le cartographe dessine les cartes des lieux que vous avez visités.', 'carte_dessinee', 20)
    k.s('carte', 'craft', 'Dessiner une carte', cat.ITEMS['carte_dessinee'][1], cost=[('map', 1), ('paper', 4), ('ink_sac', 1)], out=[('carte_dessinee', 1)])
    k.s('cartes', 'craft', 'Cartes vierges', level=5, cost=[('paper', 8), ('compass', 1)], out=[('map', 4)])
    k.x('releve', 'releve', 'Faire le relevé', 'Compte les structures visitées et les coffres encore fermés.', 1, icon='filled_map')
    k.done()

    o = W('observatoire')
    o.s('carte_stellaire', 'craft', 'Tracer une carte stellaire', cat.ITEMS['carte_stellaire'][1], 2,
        cost=[('carte_dessinee', 1), ('carte_celeste', 1)], out=[('carte_stellaire', 1)])
    o.x('maree', 'maree', 'Observer la marée de fracture', 'Indique le biome instable et le temps qu’il reste.', 1, icon='fragment_maree')
    o.done()

    # Links with other existing buildings
    a = W('alchimiste')
    a.s('remede_lotus', 'craft', 'Remède au lotus', 'Un remède tiré des cultures aquatiques.', 2, cost=[('glass_bottle', 2), ('algue_turquoise', 3)],
        out=[('remede', 3)], requires=[need('tour_alchimie', 1)])
    a.s('antidote_spore', 'craft', 'Antidote aux spores', level=4, cost=[('glass_bottle', 2), ('spore_abyssale', 2)], out=[('antidote', 3)],
        requires=[need('tour_alchimie', 2)])
    a.done()
    fo = W('forge')
    fo.s('trempe', 'craft', 'Trempe au poivre infernal', level=3, cost=[('raw_iron', 8), ('poivre_infernal', 1)], out=[('iron_ingot', 16)])
    fo.done()
    ca = W('caserne')
    ca.s('rations_terroir', 'craft', 'Rations du terroir', level=2, cost=[('fromage_affine', 1), ('poisson_fume', 2)], out=[('ration_soldat', 6)])
    ca.done()
    la = W('laboratoire')
    la.s('analyse_maree', 'craft', 'Analyser un fragment de marée', level=1, cost=[('fragment_maree', 3)], out=[('essence_arcanique', 2), ('objet_inconnu', 1)])
    la.done()
    bi = W('bibliotheque')
    bi.s('encre', 'craft', 'Encre de corail', level=2, cost=[('corail_noir', 1), ('paper', 8)], out=[('page_dechiree', 3)])
    bi.done()
    ve = W('verrerie')
    ve.s('verre_serre', 'craft', 'Souffler du verre de serre', cost=[('glass', 8), ('sand', 4)], out=[('verre_serre', 12)])
    ve.done()
    ec = W('ecole_des_arcanes')
    ec.s('essence_lys', 'craft', 'Essence de lys céleste', level=3, cost=[('lys_celeste', 2), ('lapis_lazuli', 2)], out=[('essence_arcanique', 4)])
    ec.done()
    mu = W('musee')
    mu.s('ambre', 'craft', 'Céder un ambre des routes', cost=[('ambre_routes', 1)], out=[('denier', 64), ('experience_bottle', 8)])
    mu.done()
    sa = W('sanctuaire_des_fragments')
    sa.s('echo', 'craft', 'Recueillir un écho de la Fracture', cost=[('echo_fracture', 1)], out=[('cristal_du_coeur', 16), ('denier', 32)])
    sa.done()

    # Menagerie
    me = W('menagerie', 'Adoptez des familiers et nourrissez-les pour les faire progresser.', 'lien_familier', 21)
    me.x('familiers', 'familiers', 'Voir les familiers', 'Ouvre l’écran des familiers.', icon='lien_familier')
    me.s('lien', 'craft', 'Tresser un lien de familier', cat.ITEMS['lien_familier'][1], cost=[('string', 4), ('gold_ingot', 2), ('denier', 8)],
         out=[('lien_familier', 1)])
    me.s('friandise', 'craft', 'Friandises', cat.ITEMS['friandise'][1], cost=[('wheat', 4), ('cod', 1)], out=[('friandise', 2)])
    me.x('entrainer', 'entrainer', 'Entraîner le familier actif', 'Donne beaucoup d’expérience au familier qui vous suit.', 3,
         cost=[('friandise', 2), ('denier', 10)], icon='friandise', cooldown_seconds=120)
    me.x('entrainer_maitre', 'entrainer_maitre', 'Entraînement de maître', 'Un entraînement intensif pour le familier actif.', 12,
         cost=[('friandise', 4), ('denier', 24)], icon='friandise', cooldown_seconds=180)
    me.done()

    # Relay
    r = W('relais_dimensions', 'Des portes stables entre la surface, le Paradis et les Enfers souterrains.', 'cle_relais', 22,
          settings={'cooldown_per_level': 0.9})
    r.x('paradis', 'relais_paradis', 'Porte du Paradis', 'Vous transporte vers la porte stable du Paradis.', 1, icon='portail_paradis',
        cooldown_seconds=60)
    r.x('enfers', 'relais_enfers', 'Porte des Enfers souterrains', 'Vous transporte vers la porte stable des Enfers souterrains.', 5,
        icon='portail_enfers', cooldown_seconds=60)
    r.x('surface', 'relais_surface', 'Retour à la surface', 'Vous ramène devant le relais des dimensions.', 1, icon='grass_block', cooldown_seconds=30)
    r.x('paradis_beni', 'relais_paradis_beni', 'Passage béni vers le Paradis', 'Un voyage accompagné de bénédictions.', 10, cost=[('cle_relais', 1)],
        icon='portail_paradis', cooldown_seconds=120, effects=[fx('slow_falling', 180), fx('regeneration', 30), fx('speed', 180)])
    r.x('enfers_beni', 'relais_enfers_beni', 'Passage béni vers les Enfers', 'Un voyage accompagné de bénédictions.', 10, cost=[('cle_relais', 1)],
        icon='portail_enfers', cooldown_seconds=120, effects=[fx('fire_resistance', 180), fx('night_vision', 180), fx('resistance', 180)])
    r.s('cle', 'craft', 'Forger une clé de relais', level=1, cost=[('gold_ingot', 2), ('ender_pearl', 1)], out=[('cle_relais', 2)])
    r.s('ancrage', 'craft', 'Ancrage des dimensions', 'Le relais achevé recueille des ressources des deux mondes.', 20,
        cost=[('cle_relais', 1)], out=[('graines_lys_celeste', 4), ('graines_spore_abyssale', 4), ('terreau_celeste', 4), ('terreau_abyssal', 4)],
        cooldown_seconds=600)
    r.done()

    # Factions
    order = list(cat.FACTION_BUILDINGS)
    joint = {
        'gardiens': ('artisans', [('iron_ingot', 16), ('ration_soldat', 4)]),
        'moissonneurs': ('arpenteurs', [('farine_azur', 4), ('melon_dore', 8)]),
        'artisans': ('moissonneurs', [('copper_ingot', 16), ('redstone', 8)]),
        'arpenteurs': ('gardiens', [('map', 4), ('poisson_fume', 4)]),
    }
    for i, f in enumerate(order):
        b, name, ally, _ = cat.FACTION_BUILDINGS[f]
        fn, goods, _ = ext.FACTIONS[f]
        other, cost = joint[f]
        on = ext.FACTIONS[other][0]
        w = W(b, f'Contrats communs et boss allié. Faction : {fn}.', goods, 23 + i)
        w.x('commun', f'commun_{other}', f'Contrat commun : {on}', f'Livrez cette commande au nom de deux factions : {fn} et {on}.', 1, cost=cost,
            out=[('denier', 40), ('sceau_alliance', 1)], icon='sceau_alliance', faction=f, reputation=10, cooldown_seconds=300)
        w.x('commun_2', f'commun_{order[(i + 2) % 4]}', f'Grande alliance : {ext.FACTIONS[order[(i + 2) % 4]][0]}',
            'Une commande commune plus ambitieuse.', 8, cost=[(goods, 2), (cat.RARE[i], 1)], out=[('denier', 96), ('sceau_alliance', 2)],
            icon='sceau_alliance', faction=f, reputation=15, cooldown_seconds=600)
        w.x('allie', f'allie_{f}', f'Appeler : {ally}', f'{ally} combat à vos côtés pendant 3 minutes.', 5, cost=[('sceau_alliance', 1)],
            icon=goods, faction=f, cooldown_seconds=600)
        w.s('offrande', 'round', f'Offrande : {fn}', 'Renforce votre alliance.', 1, cost=[('denier', 16), ('bread', 8)], icon=goods, faction=f,
            reputation=6, cooldown_seconds=600)
        w.s('marchandise', 'craft', f'Produire : {ext.FACTIONS[f][2]}', level=3, cost=[('denier', 20)], out=[(goods, 1)], cooldown_seconds=300)
        w.s('tresor', 'craft', 'Trésor de l’alliance', level=15, cost=[('sceau_alliance', 4)], out=[('diamond', 4), (cat.RARE[i], 1)],
            cooldown_seconds=900)
        w.done()


# ------------------------------------------------------------------ expansion definitions

MILESTONES = []


def milestone(part, mid, name, hint, icon):
    k = f'expansion.terres_brisees.milestone.{mid}'
    MILESTONES.append({'id': mid, 'part': part, 'name': key(k, name), 'hint': key(k + '.hint', hint), 'icon': it(icon)})


def definitions():
    seasons = [{'id': s, 'name': key(f'expansion.terres_brisees.season.{s}', n), 'color': col, 'harvest': tb(cat.SEASONAL[s]),
                'livestock': tb(cat.LIVESTOCK[s])} for s, n, col in cat.SEASONS]
    biomes = sorted(p.stem for p in (D / 'worldgen/biome').glob('*.json'))
    familiars = []
    for i, (fid, n, role, kind, lv, cost, desc, skins) in enumerate(cat.FAMILIARS):
        k = f'expansion.terres_brisees.familiar.{fid}'
        sk = []
        for sid, sn, pal_, (how, target, num) in skins:
            hint = {'base': 'Disponible dès l’adoption.', 'level': f'Atteindre le niveau {num} avec ce familier.',
                    'biome': f'Visiter le biome {biome_name(target)} avec ce familier.' if how == 'biome' else '',
                    'building': f'Amener {bname(target)} au niveau {num}.' if how == 'building' else ''}[how]
            e = {'id': sid, 'name': key(f'{k}.{sid}', sn), 'hint': key(f'{k}.{sid}.hint', hint), 'unlock': how, 'color': pal_[0],
                 'accent': pal_[1], 'glow': pal_[2]}
            if how == 'level':
                e['level'] = num
            elif how == 'biome':
                e['biome'] = tb(target)
            elif how == 'building':
                e['requires'] = need(target, num)
            sk.append(e)
            milestone('familiers', f'familier_{fid}_{sid}', f'{n} : {sn}', hint, 'lien_familier')
        milestone('familiers', f'familier_{fid}', f'Adopter : {n}', f'Adoptez ce familier à la ménagerie niveau {lv}.', 'lien_familier')
        familiars.append({'id': fid, 'name': key(k, n), 'role': key(k + '.role', role), 'description': key(k + '.desc', desc), 'kind': kind,
                          'requires': need('menagerie', lv), 'cost': c(*cost), 'skins': sk})

    fish = [{'id': f, 'fry': tb('alevin_' + f), 'product': tb(f), 'biomes': [tb(b) for b in bs], 'dimension': dim, 'color': col}
            for f, (_, col, bs, dim) in cat.FISH.items()]
    relics = [{'id': col, 'room': tb(col), 'item': tb('relique_batisseur_' + col), 'building': tb(b),
               'effect': key(f'expansion.terres_brisees.relic.{col}', cat.RELIC_EFFECT.get(b, 'Rendement accru et délais réduits pour ce bâtiment.'))}
              for col, (b, _, _) in cat.RELICS.items()]
    alliances = [{'faction': tb(f), 'building': tb(b), 'ally': key(f'expansion.terres_brisees.ally.{f}', ally), 'trust': 30}
                 for f, (b, _, ally, _) in cat.FACTION_BUILDINGS.items()]
    challenges = [
        {'id': 'defense', 'kind': 'defense', 'name': key('expansion.terres_brisees.challenge.defense', 'Nuit de défense'),
         'description': key('expansion.terres_brisees.challenge.defense.desc', 'Repoussez les assaillants du village pendant la nuit.'),
         'goal': 20, 'icon': mc('shield'), 'reward': c(('denier', 48), ('diamond', 2))},
        {'id': 'livraison', 'kind': 'delivery', 'name': key('expansion.terres_brisees.challenge.livraison', 'Livraison avant la nuit'),
         'description': key('expansion.terres_brisees.challenge.livraison.desc', 'Livrez ensemble la commande avant la fin du jour.'),
         'goal': 64, 'item': mc('bread'), 'icon': mc('bread'), 'reward': c(('denier', 48), ('emerald', 8))},
        {'id': 'moisson', 'kind': 'harvest', 'name': key('expansion.terres_brisees.challenge.moisson', 'Grande moisson'),
         'description': key('expansion.terres_brisees.challenge.moisson.desc', 'Récoltez ensemble des cultures mûres avant la fin du jour.'),
         'goal': 48, 'icon': mc('wheat'), 'reward': c(('denier', 40), ('engrais', 8))},
        {'id': 'chasse', 'kind': 'hunt', 'name': key('expansion.terres_brisees.challenge.chasse', 'Chasse collective'),
         'description': key('expansion.terres_brisees.challenge.chasse.desc', 'Vainquez ensemble des monstres avant la fin du jour.'),
         'goal': 30, 'icon': mc('iron_sword'), 'reward': c(('denier', 40), ('insigne', 3))},
    ]

    # Milestones
    for p in list(cat.CROPS) + list(cat.FISH) + list(cat.SEASONAL.values()) + list(cat.LIVESTOCK.values()) + cat.PROCESSED:
        hint = cat.ITEMS[p][1]
        milestone('terroir', f'produit_{p}', name_of(p), hint, p)
    milestone('monde', 'maree', 'Affronter une marée de fracture', 'Vainquez un monstre dans un biome en pleine marée de fracture.', 'fragment_maree')
    milestone('monde', 'caravane', 'Escorter une caravane', 'Ramenez une caravane au marché.', 'gemme_caravanes')
    for r in cat.RARE:
        milestone('monde', f'rare_{r}', name_of(r), 'Marchandise rare rapportée par une caravane.', r)
    milestone('monde', 'relais_paradis', 'Porte du Paradis', 'Empruntez la porte du Paradis du relais des dimensions.', 'portail_paradis')
    milestone('monde', 'relais_enfers', 'Porte des Enfers', 'Empruntez la porte des Enfers souterrains du relais des dimensions.', 'portail_enfers')
    for s, sn, _ in cat.SEASONS:
        milestone('monde', f'saison_{s}', f'Saison : {sn}', f'Profitez d’une offre de la saison {sn.lower()} à la taverne ou à la serre.', cat.SEASONAL[s])
    for f, (b, name, ally, _) in cat.FACTION_BUILDINGS.items():
        milestone('monde', f'alliance_{f}', f'Alliance : {ext.FACTIONS[f][0]}', 'Gagnez 30 points de confiance à la taverne et au marché.', ext.FACTIONS[f][1])
        milestone('monde', f'allie_{f}', f'Appeler {ally}', f'Appelez ce boss allié depuis {name} niveau 5.', 'sceau_alliance')
    milestone('monde', 'contrat_commun', 'Contrat commun', 'Remplissez un contrat commun dans un bâtiment de faction.', 'sceau_alliance')
    milestone('monde', 'carte', 'Lire une carte dessinée', 'Utilisez une carte dessinée ou stellaire.', 'carte_dessinee')
    for ch in challenges:
        milestone('monde', f'defi_{ch["id"]}', L[ch['name']], 'Réussissez ce défi de village.', ch['icon'])
    for col, (b, bn, rn) in cat.RELICS.items():
        milestone('monde', f'relique_{col}', rn, f'Trouvez cette relique dans la salle secrète de {LANG["secret_room.terres_brisees." + col]} et installez-la.',
                  'relique_batisseur_' + col)
    for col in cat.COLORS:
        sh = rd(f'shard/{col}')
        milestone('epilogue', f'echo_{col}', f'Écho : {LANG[sh["boss"]["name"]]}', 'Vainquez ce boss après la fin de La Fracture.', 'echo_fracture')
    for i, (q, t) in enumerate([('epilogue_1', 'Les échos de la Fracture'), ('epilogue_2', 'Le monde recousu'), ('epilogue_3', 'Le dernier palier')]):
        milestone('epilogue', q, t, 'Terminez cette quête d’épilogue.', 'echo_fracture')

    wr('expansion/monde', {
        'season_days': 3, 'seasons': seasons, 'biomes': [tb(b) for b in biomes],
        'tide': {'every_days': 6, 'days': 3, 'fragment': tb('fragment_maree'), 'requires': need('mairie', 5)},
        'caravan': {'building': tb('marche'), 'goods': [tb(r) for r in cat.RARE], 'escort_radius': 16},
        'relay': {'building': tb('relais_dimensions'), 'gate': tb('porte_relais')},
        'menagerie': {'building': tb('menagerie'), 'treat': tb('friandise'), 'max_level': 10},
        'farm': {'bait': tb('appat'), 'fodder': tb('fourrage'), 'fertilizer': tb('engrais'), 'fish': fish},
        'familiars': familiars, 'relics': relics, 'alliances': alliances, 'challenges': challenges,
        'challenge_requires': need('mairie', 5),
        'epilogue': {'echo': tb('echo_fracture'), 'quests': [tb(f'epilogue_{i}') for i in (1, 2, 3)]},
        'milestones': MILESTONES,
    })


# ------------------------------------------------------------------ items, recipes, finds

def items():
    for i, (n, tip, _) in cat.ITEMS.items():
        key(f'item.terres_brisees.{i}', n)
        key(f'tooltip.terres_brisees.{i}', tip)
    for b, (n, *_) in cat.BLOCKS.items():
        key(f'block.terres_brisees.{b}', n)
    for cr in cat.CROPS:
        n = name_of(cr)
        key(f'item.terres_brisees.graines_{cr}', f'Graines : {n}')
        key(f'block.terres_brisees.culture_{cr}', n)
    key('entity.terres_brisees.familier', 'Familier')
    key('entity.terres_brisees.caravane', 'Caravane')
    key('entity.terres_brisees.allie', 'Boss allié')
    ext.use('soupe_lotus', effects=[fx('regeneration', 15)])
    ext.use('brochette_abyssale', effects=[fx('strength', 90)])
    ext.use('galette_doree', effects=[fx('haste', 90)])
    ext.use('nectar_vide', effects=[fx('slow_falling', 120)])
    ext.use('cidre_declin', effects=[fx('resistance', 90)])
    ext.use('the_givre', effects=[fx('fire_resistance', 120)])
    ext.use('ragout_saisons', effects=[fx('strength', 180), fx('resistance', 180)])
    ext.use('confiture_celeste', effects=[fx('jump_boost', 60)])

    def shapeless(out, n, *ins, name=None):
        wr(f'recipe/x_{name or out}', {'type': 'minecraft:crafting_shapeless', 'category': 'misc', 'ingredients': [it(i) for i in ins],
                                       'result': {'id': it(out), 'count': n}})

    def shaped(out, n, pattern, keys):
        wr(f'recipe/x_{out}', {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'key': {k: it(v) for k, v in keys.items()},
                               'pattern': pattern, 'result': {'id': it(out), 'count': n}})

    shaped('bassin_aquaculture', 1, ['P P', 'GWG', 'PPP'], {'P': 'oak_planks', 'G': 'glass', 'W': 'water_bucket'})
    shaped('canal_irrigation', 4, ['S S', 'SWS', 'SSS'], {'S': 'stone_bricks', 'W': 'water_bucket'})
    shaped('mangeoire', 1, ['P P', 'PHP', 'PPP'], {'P': 'oak_planks', 'H': 'hay_block'})
    shapeless('verre_serre', 4, 'glass', 'glass', 'glass', 'glass', 'bone_meal')
    shapeless('lit_algues', 2, 'sand', 'sand', 'kelp', 'kelp')
    shapeless('appat', 4, 'wheat_seeds', 'wheat_seeds', 'cod')
    shapeless('fourrage', 4, 'wheat', 'wheat', 'wheat_seeds')
    shapeless('engrais', 2, 'bone_meal', 'bone_meal', 'algue_turquoise')
    shapeless('farine_azur', 1, 'riz_azur', 'riz_azur', 'riz_azur')
    shapeless('friandise', 2, 'wheat', 'wheat', 'cod')
    shapeless('terreau_celeste', 2, 'dirt', 'dirt', 'quartz', 'bone_meal')
    shapeless('terreau_abyssal', 2, 'dirt', 'dirt', 'deepslate', 'bone_meal')
    shapeless('terreau_infernal', 2, 'dirt', 'dirt', 'netherrack', 'bone_meal')
    shapeless('terreau_vide', 2, 'dirt', 'dirt', 'end_stone', 'bone_meal')
    for f in cat.FISH:
        wr(f'recipe/x_fumer_{f}', {'type': 'minecraft:smoking', 'category': 'food', 'ingredient': tb(f),
                                   'result': {'id': tb('poisson_fume')}, 'experience': 0.35, 'cookingtime': 100})
    for cr in cat.CROPS:
        shapeless(f'graines_{cr}', 1, cr)
    for f in cat.FISH:
        shapeless('alevin_' + f, 1, f, f, 'appat')
    js = assets.js
    js(ROOT / 'data/minecraft/tags/block/mineable/pickaxe.json', {'values': ['terres_brisees:cristal_du_coeur', 'terres_brisees:portail_paradis',
                                                                             'terres_brisees:portail_enfers', tb('canal_irrigation'), tb('porte_relais')]})
    js(ROOT / 'data/minecraft/tags/block/mineable/axe.json', {'values': [tb('bassin_aquaculture'), tb('mangeoire')]})
    js(ROOT / 'data/minecraft/tags/block/mineable/shovel.json', {'values': [tb(b) for b, v in cat.BLOCKS.items() if v[1] == 'soil']})

    plants = ['short_grass', 'tall_grass', 'fern', 'large_fern', '#minecraft:flowers', '#minecraft:leaves', 'grass_block', 'dirt', 'sand',
              'red_sand', 'snow_block', 'snow', 'netherrack', 'stone', 'podzol', 'coarse_dirt', 'mycelium', 'moss_block', 'mud', 'rooted_dirt',
              'end_stone', 'deepslate', 'blackstone', 'calcite', 'terracotta', 'kelp', 'seagrass', 'gravel', 'clay', 'basalt', 'tuff',
              'crimson_nylium', 'warped_nylium', 'soul_sand', 'soul_soil', 'chorus_plant', 'chorus_flower']
    monsters = ['zombie', 'skeleton', 'spider', 'creeper', 'husk', 'stray', 'drowned', 'witch', 'enderman', 'pillager', 'blaze', 'wither_skeleton',
                'zombified_piglin', 'magma_cube', 'ghast', 'hoglin', 'piglin', 'shulker', 'phantom', 'slime', 'cave_spider', 'vex', 'bogged']
    for cr, (_, _, _, _, biomes) in cat.CROPS.items():
        ext.find(f'x_graines_{cr}', 'break', plants, f'graines_{cr}', 0.04, biomes, requires=('ferme', 1))
        ext.find(f'x_graines_{cr}_monstre', 'kill', monsters, f'graines_{cr}', 0.15, biomes, requires=('ferme', 1))
    for f, (_, _, biomes, _) in cat.FISH.items():
        ext.find(f'x_alevin_{f}', 'kill', monsters + ['cod', 'salmon', 'tropical_fish', 'squid', 'guardian'], 'alevin_' + f, 0.15, biomes,
                 requires=('ferme', 1))
        ext.find(f'x_alevin_{f}_sol', 'break', plants, 'alevin_' + f, 0.01, biomes, requires=('ferme', 1))


def quests():
    quest('terroir_champs', 'Les champs irrigués', 'Cultivez du riz d’azur et du melon doré près d’un canal d’irrigation.', 720, [need('ferme', 1)],
          [obj('collect', 'riz_azur', 8), obj('collect', 'melon_dore', 8)], [reward('denier', 32), reward('engrais', 4)])
    quest('terroir_bassin', 'Les bassins du village', 'Élevez des carpes turquoise dans un bassin d’aquaculture.', 721, [need('ferme', 1)],
          [obj('collect', 'carpe_turquoise', 6), obj('collect', 'algue_turquoise', 6)], [reward('denier', 32), reward('appat', 8)])
    quest('terroir_elevage', 'L’élevage au fil des saisons', 'Récoltez les produits d’élevage de deux saisons.', 722, [need('ferme', 1)],
          [obj('collect', 'lait_floraison', 4), obj('collect', 'oeuf_declin', 4)], [reward('denier', 40), reward('fourrage', 8)])
    quest('terroir_serre', 'Sous le verre', 'Cultivez des tomates arcaniques et du safran pâle sous serre.', 723, [need('serre_des_cendres', 1)],
          [obj('collect', 'tomate_arcanique', 8), obj('collect', 'safran_pale', 4)], [reward('denier', 40), reward('verre_serre', 8)])
    quest('terroir_dimensions', 'Jardins d’ailleurs', 'Rapportez les cultures des quatre autres dimensions.', 724, [need('serre_des_cendres', 3)],
          [obj('collect', 'lys_celeste', 4), obj('collect', 'spore_abyssale', 4), obj('collect', 'poivre_infernal', 4), obj('collect', 'fruit_du_vide', 4)],
          [reward('denier', 80), reward('diamond', 3)])
    quest('terroir_cuisine', 'La table du terroir', 'Servez les nouveaux plats de la taverne.', 725, [need('taverne', 5)],
          [obj('collect', 'soupe_lotus', 2), obj('collect', 'brochette_abyssale', 2), obj('collect', 'galette_doree', 2)], [reward('denier', 64)])
    quest('monde_maree', 'La marée de fracture', 'Rapportez des fragments de marée lâchés par les monstres d’un biome instable.', 730,
          [need('mairie', 5)], [obj('collect', 'fragment_maree', 8)], [reward('denier', 40), reward('diamond', 1)])
    quest('monde_caravane', 'La route des caravanes', 'Escortez des caravanes et rapportez leurs marchandises rares.', 731, [need('marche', 1)],
          [obj('collect', 'soie_lointaine', 1), obj('collect', 'ambre_routes', 1)], [reward('denier', 64), reward('emerald', 8)])
    quest('monde_carte', 'Le monde dessiné', 'Faites dessiner une carte par le cartographe.', 732, [need('cartographe', 1)],
          [obj('collect', 'carte_dessinee', 1)], [reward('denier', 16), reward('map', 4)])
    quest('monde_saisons', 'Le cycle des saisons', 'Rassemblez une récolte de chaque saison.', 733, [need('taverne', 1)],
          [obj('collect', cat.SEASONAL[s], 4) for s, _, _ in cat.SEASONS], [reward('denier', 48), reward('ragout_saisons', 2)])
    quest('monde_relais', 'Entre ciel et abîme', 'Amenez le relais des dimensions au niveau 5.', 734, [need('relais_dimensions', 1)],
          [build('relais_dimensions', 5)], [reward('cle_relais', 2), reward('denier', 32)], auto_start=True)
    quest('monde_familiers', 'Compagnons de route', 'Amenez la ménagerie au niveau 6 pour accueillir tous les familiers.', 735, [need('menagerie', 1)],
          [build('menagerie', 6)], [reward('lien_familier', 2), reward('friandise', 8)], auto_start=True)
    quest('monde_alliance', 'Quatre bannières', 'Bâtissez les quatre bâtiments de faction.', 736, [need('taverne', 1), need('marche', 1)],
          [build(b, 1) for b, *_ in cat.FACTION_BUILDINGS.values()], [reward('sceau_alliance', 4), reward('diamond', 4)])
    quest('epilogue_1', 'Les échos de la Fracture', 'La Fracture est refermée, mais ses échos hantent encore les donjons. Rapportez-en.', 740,
          [need('coeur', 100)], [obj('collect', 'echo_fracture', 4)], [reward('diamond', 6), reward('denier', 96), {'type': 'unlock_page', 'page': tb('epilogue')}], after=[tb('boss_final')], auto_start=True)
    quest('epilogue_2', 'Le monde recousu', 'Montrez que le monde réuni prospère en réunissant ses meilleurs produits.', 741, [need('coeur', 100)],
          [obj('collect', 'ragout_saisons', 2), obj('collect', 'gemme_caravanes', 1), obj('collect', 'sceau_alliance', 2)],
          [reward('netherite_ingot', 1)], after=[tb('epilogue_1')], auto_start=True)
    quest('epilogue_3', 'Le dernier palier', 'Rassemblez les derniers échos de la Fracture pour clore l’épilogue.', 742, [need('coeur', 100)],
          [obj('collect', 'echo_fracture', 12)], [reward('nether_star', 1), reward('denier', 256)], after=[tb('epilogue_2')], auto_start=True)

    for a, t, d, icon, counter, n in [
            ('x_marees', 'Briseur de marées', 'Vainquez 30 monstres pendant une marée de fracture.', 'fragment_maree', 'x_maree', 30),
            ('x_caravanes', 'Maître des caravanes', 'Ramenez 5 caravanes au marché.', 'gemme_caravanes', 'x_caravane', 5),
            ('x_relais', 'Passeur de mondes', 'Empruntez 20 fois les portes du relais.', 'cle_relais', 'x_relais', 20),
            ('x_defis', 'Pilier du village', 'Réussissez 4 défis de village.', 'shield', 'x_defi', 4),
            ('x_aquaculture', 'Pisciculteur', 'Faites 30 récoltes dans les bassins d’aquaculture.', 'carpe_turquoise', 'x_bassin', 30),
            ('x_elevage', 'Éleveur des saisons', 'Faites 20 récoltes d’élevage.', 'lait_floraison', 'x_elevage', 20),
            ('x_champs', 'Agriculteur averti', 'Récoltez 100 cultures avancées.', 'riz_azur', 'x_culture', 100),
            ('x_familiers', 'Ami des familiers', 'Nourrissez vos familiers 20 fois.', 'friandise', 'x_friandise', 20),
            ('x_alliances', 'Diplomate', 'Remplissez 8 contrats communs.', 'sceau_alliance', 'x_commun', 8),
            ('x_reliques', 'Gardien des reliques', 'Installez les 16 reliques de bâtisseur.', 'relique_batisseur_blanc', 'x_relique', 16),
            ('x_echos', 'Après la Fracture', 'Vainquez 16 boss après la fin de La Fracture.', 'echo_fracture', 'x_echo', 16)]:
        ext.achievement(a, t, d, 'challenge', icon, 'workshop', counter, n)

    def collection(cid, name, desc, icon, order, req, entries):
        wr(f'collection/{cid}', {'name': key(f'collection.terres_brisees.{cid}', name),
                                 'description': key(f'collection.terres_brisees.{cid}.description', desc), 'icon': it(icon), 'order': order,
                                 'requires': need(*req), 'entries': [{'id': e, 'item': it(e), 'hint': f'tooltip.terres_brisees.{e}'} for e in entries],
                                 'reward': c(('diamond', 3), ('denier', 64))})
    collection('eaux_brisees', 'Eaux brisées', 'Les poissons et créatures d’eau élevés dans les bassins.', 'carpe_turquoise', 5, ('ferme', 1), list(cat.FISH))
    collection('caravanes', 'Trésors des caravanes', 'Les marchandises rares rapportées par les caravanes.', 'gemme_caravanes', 6, ('marche', 1), cat.RARE)


GUI = {
    'title': 'Le monde des Terres brisées', 'button': 'Monde', 'familiars_button': 'Familiers',
    'tab.world': 'Saisons', 'tab.caravan': 'Caravane', 'tab.alliances': 'Alliances', 'tab.challenge': 'Défi', 'tab.relics': 'Reliques',
    'tab.epilogue': 'Épilogue',
    'season': 'Saison du village : %s', 'season_left': 'Prochaine saison dans %s jour(s)', 'here': 'Ici : %s', 'harvest': 'Récolte : %s',
    'livestock': 'Élevage : %s', 'biomes': 'Saisons des biomes brisés',
    'tide': 'Marée de fracture : %s', 'tide_left': 'Encore %s jour(s). Les monstres y sont plus nombreux, les coffres et les cultures plus généreux.',
    'tide_none': 'Aucune marée de fracture en cours.', 'tide_next': 'Prochaine marée dans %s jour(s).', 'tide_locked': 'Les marées commencent à la mairie 5.',
    'caravan_none': 'Aucune caravane en route. Lancez-en une depuis l’atelier du marché.',
    'caravan_go': 'En route vers %s', 'caravan_back': 'Retour vers le marché', 'caravan_pos': 'Position : X %s, Z %s',
    'caravan_dest': 'Destination : X %s, Z %s', 'caravan_wait': 'La caravane attend son escorte.', 'caravan_moving': 'La caravane avance.',
    'caravan_hint': 'Restez à moins de 16 blocs de la caravane pour qu’elle avance.', 'caravan_abandon': 'Abandonner la caravane',
    'trust': 'Confiance : %s/%s', 'allied': 'Allié', 'alliance_hint': 'La réputation gagnée à la taverne et au marché renforce la confiance des factions.',
    'challenge_none': 'Aucun défi cette semaine.', 'challenge_locked': 'Les défis de village commencent à la mairie 5.',
    'challenge_start': 'Lancer le défi', 'challenge_deliver': 'Livrer', 'challenge_ready': 'Le défi de la semaine attend d’être lancé.',
    'challenge_running': 'Défi en cours : %s/%s', 'challenge_done': 'Défi réussi cette semaine.', 'challenge_failed': 'Défi échoué cette semaine.',
    'challenge_left': 'Temps restant : %s', 'challenge_next': 'Nouveau défi dans %s jour(s).', 'reward': 'Récompense : %s',
    'relic_install': 'Installer', 'relic_installed': 'Installée', 'relic_missing': 'À trouver', 'relics_count': 'Reliques installées : %s/%s',
    'epilogue_locked': 'L’épilogue s’ouvre une fois La Fracture vaincue.',
    'epilogue_open': 'Les donjons d’après la Fracture sont plus dangereux. Chaque boss vaincu laisse un écho.',
    'epilogue_count': 'Après la Fracture : %s/%s',
    'familiars': 'Familiers', 'adopt': 'Adopter', 'summon': 'Appeler', 'dismiss': 'Renvoyer', 'feed': 'Nourrir', 'level': 'Niveau %s',
    'xp': 'Expérience : %s/%s', 'max': 'Niveau maximal', 'skins': 'Apparences', 'choose': 'Choisir', 'chosen': 'Choisie', 'locked': 'Verrouillée',
    'not_owned': 'Non adopté', 'active': 'Actif', 'collection': 'Collection : %s/%s', 'cost': 'Coût :', 'feed_hint': 'Une friandise donne 20 points d’expérience.',
    'map': 'Carte dessinée', 'map_star': 'Carte stellaire', 'map_empty': 'Aucune structure visitée dans cette dimension.',
    'map_structures': 'Structures visitées : %s', 'map_chests': 'Coffres encore fermés : %s', 'map_you': 'Vous', 'map_structure': 'Structure',
    'map_chest': 'Coffre fermé', 'map_dungeon': 'Donjon', 'map_village': 'Village', 'map_zoom_in': '+', 'map_zoom_out': '−',
    'hud_season': '%s', 'hud_tide': 'Marée de fracture', 'hud_caravan': 'Caravane : %s', 'hud_challenge': 'Défi : %s/%s',
    'season_only': 'Saison : %s',
}
MSG = {
    'tide_start': 'Une marée de fracture agite le biome %s pendant %s jours !', 'tide_end': 'La marée de fracture s’est apaisée.',
    'tide_chest': 'La marée de fracture a enrichi ce coffre.', 'tide_info': 'Marée de fracture dans le biome %s, encore %s jour(s).',
    'tide_none': 'Aucune marée de fracture. La prochaine arrive dans %s jour(s).',
    'season': 'Nouvelle saison au village : %s.',
    'caravan_start': 'La caravane part vers %s (X %s, Z %s). Escortez-la !', 'caravan_busy': 'Une caravane est déjà en route.',
    'caravan_none_found': 'Aucun biome lointain n’a été trouvé.', 'caravan_arrived': 'La caravane a chargé ses marchandises. Ramenez-la au marché.',
    'caravan_done': 'La caravane est rentrée ! Vous recevez %s.', 'caravan_ambush': 'Embuscade ! Protégez la caravane.',
    'caravan_wait': 'La caravane attend son escorte.', 'caravan_lost': 'La caravane a été abandonnée.', 'caravan_name': 'Caravane du marché',
    'relay': 'Vous franchissez la porte vers %s.', 'relay_locked': 'Le relais des dimensions n’est pas bâti.',
    'familiar_adopted': '%s vous rejoint !', 'familiar_owned': 'Vous avez déjà ce familier.', 'familiar_level': '%s atteint le niveau %s.',
    'familiar_skin': 'Nouvelle apparence pour %s : %s.', 'familiar_none': 'Aucun familier ne vous suit.', 'familiar_fed': '%s gagne %s points d’expérience.',
    'familiar_max': 'Ce familier est déjà au niveau maximal.', 'familiar_chest': '%s flaire un coffre fermé en X %s, Y %s, Z %s.',
    'familiar_found': '%s vous rapporte %s.',
    'basin_water': 'Le bassin doit toucher de l’eau.', 'basin_empty': 'Relâchez un alevin dans ce bassin.', 'basin_stocked': '%s vit désormais dans ce bassin.',
    'basin_fed': 'Le bassin est nourri. La récolte sera prête dans %s s.', 'basin_growing': 'Le bassin produit encore : %s s.',
    'basin_hungry': 'Nourrissez le bassin avec un appât.', 'basin_harvest': 'Récolte du bassin : %s.', 'basin_full': 'Ce bassin est déjà occupé.',
    'trough_empty': 'Remplissez la mangeoire avec du fourrage.', 'trough_fed': 'La mangeoire est remplie. Récolte dans %s s.',
    'trough_growing': 'Les animaux se nourrissent encore : %s s.', 'trough_no_animal': 'Aucun animal d’élevage à proximité.',
    'trough_harvest': 'Récolte d’élevage (%s) : %s.',
    'crop_irrigated': 'Cette culture a besoin d’un canal d’irrigation à proximité.', 'crop_greenhouse': 'Cette culture a besoin d’un verre de serre au-dessus.',
    'alliance': 'Alliance scellée avec %s ! Le plan du bâtiment %s est débloqué.',
    'ally': '%s combat à vos côtés !', 'ally_gone': '%s retourne auprès de sa faction.', 'ally_busy': 'Un boss allié combat déjà à vos côtés.',
    'common': 'Contrat commun rempli. Vous recevez %s.',
    'challenge_new': 'Nouveau défi de village : %s. Lancez-le depuis l’écran Monde.', 'challenge_start': 'Défi lancé : %s !',
    'challenge_done': 'Défi de village réussi : %s !', 'challenge_failed': 'Défi de village échoué : %s.',
    'challenge_delivered': '%s livre %s objet(s) pour le défi.', 'challenge_night': 'La nuit tombe sur le village. Défendez-le !',
    'challenge_wrong_time': 'Ce défi se lance en journée.',
    'relic_found': 'Vous trouvez une relique de bâtisseur : %s.', 'relic_installed': '%s est installée. %s est amélioré.',
    'relic_already': 'Cette relique est déjà installée.',
    'map_found': 'Structure relevée sur la carte : %s.', 'map_summary': '%s structure(s) visitée(s), %s coffre(s) encore fermé(s).',
    'epilogue_open': 'Après la Fracture, les donjons sont devenus plus dangereux. Un dernier palier de complétion s’ouvre.',
    'echo': 'Un écho de la Fracture est tombé.', 'milestone': 'Complétion : %s',
    'fertilized': 'L’engrais fait pousser la culture.',
}


def texts():
    for k, v in GUI.items():
        key(f'gui.terres_brisees.expansion.{k}', v)
    for k, v in MSG.items():
        key(f'message.terres_brisees.expansion.{k}', v)
    key('gui.terres_brisees.workshop.kind.expansion', 'Lancer')
    key('gui.terres_brisees.completion.tab.expansion', 'Terres brisées')
    for p, n in [('familiers', 'Familiers'), ('terroir', 'Terroir'), ('monde', 'Monde vivant'), ('epilogue', 'Après la Fracture')]:
        key(f'gui.terres_brisees.completion.part.{p}', n)
    structures = {'village': 'Village', 'desert_pyramid': 'Pyramide du désert', 'jungle_pyramid': 'Temple de la jungle', 'swamp_hut': 'Cabane de sorcière',
                  'igloo': 'Igloo', 'pillager_outpost': 'Avant-poste de pillards', 'mansion': 'Manoir', 'monument': 'Monument océanique',
                  'mineshaft': 'Mine abandonnée', 'stronghold': 'Fort', 'ruined_portal': 'Portail en ruine', 'shipwreck': 'Épave',
                  'ocean_ruin': 'Ruines océaniques', 'buried_treasure': 'Trésor enfoui', 'fortress': 'Forteresse du Nether',
                  'bastion_remnant': 'Vestige de bastion', 'end_city': 'Cité de l’End', 'ancient_city': 'Ancienne cité',
                  'trail_ruins': 'Ruines de sentier', 'trial_chambers': 'Chambres d’épreuves', 'nether_fossil': 'Fossile du Nether',
                  'other': 'Structure'}
    for k, v in structures.items():
        key(f'expansion.terres_brisees.structure.{k}', v)
    ext.page('monde_vivant', 70, 'Un monde qui change',
             'Les biomes brisés vivent au rythme de quatre saisons : floraison, ardeur, déclin et givre. Chacune apporte ses récoltes et ses offres.\n\n'
             'De temps à autre, une marée de fracture rend un biome instable. Les monstres y pullulent, mais les coffres et les cultures y sont plus généreux.\n\n'
             'Ouvrez l’écran Monde depuis ce livre pour suivre les saisons, les marées, les caravanes, les alliances et les défis du village.',
             requires=need('tour_marees', 1))
    ext.page('terroir', 71, 'Le terroir des Terres brisées',
             'La ferme enseigne de nouvelles façons de produire. Posez un canal d’irrigation près de vos champs, un bassin d’aquaculture contre l’eau '
             'et une mangeoire près de vos animaux.\n\nLe verre de serre protège les cultures fragiles, et chaque dimension a son terreau et sa culture.',
             requires=need('ferme', 1))
    ext.page('epilogue', 72, 'Après la Fracture',
             'La Fracture est refermée, mais ses échos résonnent encore dans les donjons. Leurs gardiens sont plus redoutables qu’avant.\n\n'
             'Affrontez-les de nouveau pour accomplir le dernier palier de votre aventure.', locked=True)


def main():
    assets.main()
    ext.OWN |= {'portail_paradis', 'portail_enfers'}
    buildings()
    workshops()
    definitions()
    items()
    quests()
    texts()
    lang(L)


if __name__ == '__main__':
    main()
