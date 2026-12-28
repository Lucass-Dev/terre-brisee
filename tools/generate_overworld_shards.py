#!/usr/bin/env python3
"""Génère les données des éclats de la surface pour une vague : generate_overworld_shards.py <vague>."""
import copy
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from shards_overworld import SHARDS  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent / 'src/main/resources'
D = ROOT / 'data/terres_brisees'
M = ROOT / 'data/minecraft'
NS = 'terres_brisees'


def tb(n): return f'{NS}:{n}'
def mc(n): return n if ':' in n else f'minecraft:{n}'
def st(b, **p): return {'Name': mc(b), **({'Properties': p} if p else {})}


def rd(p, root=D): return json.loads((root / (p + '.json')).read_text(encoding='utf-8'))


def wr(p, d, root=D):
    f = root / (p + '.json')
    f.parent.mkdir(parents=True, exist_ok=True)
    f.write_text(json.dumps(d, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')


def tag(p, v):
    f = M / (p + '.json')
    d = json.loads(f.read_text()) if f.exists() else {'values': []}
    if v not in d['values']:
        d['values'].append(v)
    wr(p, d, M)


LAND = ['plains', 'sunflower_plains', 'forest', 'flower_forest', 'birch_forest', 'old_growth_birch_forest', 'dark_forest',
        'pale_garden', 'taiga', 'old_growth_pine_taiga', 'old_growth_spruce_taiga', 'snowy_taiga', 'snowy_plains', 'savanna',
        'savanna_plateau', 'desert', 'jungle', 'sparse_jungle', 'bamboo_jungle', 'meadow', 'cherry_grove', 'swamp',
        'windswept_hills', 'windswept_forest', 'badlands', 'wooded_badlands']
# Twelve overworld shards share 60 % of the cells; the rest stays vanilla.
CELLS = ['vert'] + [s['c'] for s in SHARDS]
SHARE = 0.05


def injector(color, biome):
    i = CELLS.index(color)
    wr(f'lithostitched/biome_injector/{biome}', {
        'type': 'lithostitched:replace_partially', 'dimension': mc('overworld'), 'priority': 100 + i,
        'targets': [mc(b) for b in LAND], 'replacement': tb(biome),
        'parameters': {tb('regions_eclats'): {'min_inclusive': round(i * SHARE, 4), 'max_inclusive': round((i + 1) * SHARE - 0.0001, 4)},
                       tb('coeur_region'): {'max_inclusive': 0.8}}})


def regions():
    def cell(ret):
        return {'type': 'lithostitched:cellular', 'grid_dimensions': {'horizontal': 384, 'vertical': 0}, 'jitter': 0.8,
                'return_type': ret, 'salt': 16016}
    wr('worldgen/density_function/regions_eclats', cell('cell_value'))
    wr('worldgen/density_function/coeur_region', cell('distance_2_div'))
    injector('vert', 'jungle_primordiale')


TREES = {
    'oak': ({'type': mc('straight_trunk_placer'), 'base_height': 5, 'height_rand_a': 2, 'height_rand_b': 0},
            {'type': mc('blob_foliage_placer'), 'radius': 2, 'offset': 0, 'height': 3},
            {'type': mc('two_layers_feature_size'), 'limit': 1, 'lower_size': 0, 'upper_size': 1}),
    'spruce': ({'type': mc('straight_trunk_placer'), 'base_height': 6, 'height_rand_a': 2, 'height_rand_b': 1},
               {'type': mc('spruce_foliage_placer'), 'radius': 3, 'offset': 1, 'trunk_height': 1},
               {'type': mc('two_layers_feature_size'), 'limit': 2, 'lower_size': 0, 'upper_size': 2}),
    'acacia': ({'type': mc('forking_trunk_placer'), 'base_height': 5, 'height_rand_a': 2, 'height_rand_b': 2},
               {'type': mc('acacia_foliage_placer'), 'radius': 2, 'offset': 0},
               {'type': mc('two_layers_feature_size'), 'limit': 1, 'lower_size': 0, 'upper_size': 2}),
    'dark_oak': ({'type': mc('dark_oak_trunk_placer'), 'base_height': 6, 'height_rand_a': 2, 'height_rand_b': 1},
                 {'type': mc('dark_oak_foliage_placer'), 'radius': 0, 'offset': 0},
                 {'type': mc('three_layers_feature_size'), 'limit': 1, 'lower_size': 0, 'middle_size': 1, 'upper_limit': 1, 'upper_size': 2}),
    'fancy_oak': ({'type': mc('fancy_trunk_placer'), 'base_height': 3, 'height_rand_a': 11, 'height_rand_b': 0},
                  {'type': mc('fancy_foliage_placer'), 'radius': 2, 'offset': 4, 'height': 4},
                  {'type': mc('two_layers_feature_size'), 'limit': 0, 'lower_size': 0, 'upper_size': 0, 'min_clipped_height': 4}),
    'cherry': ({'type': mc('cherry_trunk_placer'), 'base_height': 7, 'height_rand_a': 1, 'height_rand_b': 0,
                'branch_count': {'type': mc('uniform'), 'min_inclusive': 1, 'max_inclusive': 3},
                'branch_horizontal_length': {'type': mc('uniform'), 'min_inclusive': 2, 'max_inclusive': 4},
                'branch_start_offset_from_top': {'min_inclusive': -4, 'max_inclusive': -3},
                'branch_end_offset_from_top': {'type': mc('uniform'), 'min_inclusive': -1, 'max_inclusive': 0}},
               {'type': mc('cherry_foliage_placer'), 'radius': 4, 'offset': 0, 'height': 5, 'wide_bottom_layer_hole_chance': 0.25,
                'corner_hole_chance': 0.25, 'hanging_leaves_chance': 0.16666667, 'hanging_leaves_extension_chance': 0.33333334},
               {'type': mc('two_layers_feature_size'), 'limit': 1, 'lower_size': 0, 'upper_size': 2}),
}


def prov(s): return {'type': mc('simple_state_provider'), 'state': s}


def feature(name, ftype, config, placement):
    wr(f'worldgen/configured_feature/{name}', {'type': mc(ftype), 'config': config})
    wr(f'worldgen/placed_feature/{name}', {'feature': tb(name), 'placement': placement})
    return tb(name)


def count(n):
    if n >= 1:
        return {'type': mc('count'), 'count': int(round(n))}
    return {'type': mc('rarity_filter'), 'chance': max(1, int(round(1 / n)))}


def surface(n, on):
    return [count(n), {'type': mc('in_square')}, {'type': mc('surface_water_depth_filter'), 'max_water_depth': 0},
            {'type': mc('heightmap'), 'heightmap': 'OCEAN_FLOOR'},
            {'type': mc('block_predicate_filter'), 'predicate': {'type': mc('matching_blocks'), 'blocks': [mc(b) for b in on], 'offset': [0, -1, 0]}},
            {'type': mc('biome')}]


def spread(r, y):
    t = lambda v: {'type': mc('trapezoid'), 'min': -v, 'max': v, 'plateau': 0}
    return {'type': mc('random_offset'), 'xz_spread': t(r), 'y_spread': t(y)}


def spawn(t, w, a, b): return {'type': mc(t), 'weight': w, 'minCount': a, 'maxCount': b}


def biome(s):
    c, name = s['c'], s['biome']
    base = rd('worldgen/biome/jungle_primordiale')
    top, patch, under = s['ground']
    on = [top, patch]
    kind, log, leaves, n = s['tree']
    tp, fp, ms = TREES[kind]
    tree = feature(f'arbre_{c}', 'tree', {
        'trunk_provider': prov(st(log, axis='y')), 'trunk_placer': tp,
        'foliage_provider': prov(st(leaves, distance='7', persistent='false', waterlogged='false')), 'foliage_placer': fp,
        'minimum_size': ms, 'decorators': [], 'ignore_vines': True,
        'below_trunk_provider': {'type': mc('rule_based_state_provider'), 'rules': []}}, surface(n, on))
    rock = feature(f'rocher_{c}', 'block_blob', {'state': st(s['rock']), 'can_place_on': {'type': mc('matching_blocks'), 'blocks': [mc(b) for b in on]}},
                   surface(0.25, on))
    spike = feature(f'aiguille_{c}', 'spike', {'state': st(s['spike']), 'can_place_on': {'type': mc('matching_blocks'), 'blocks': [mc(b) for b in on]},
                                               'can_replace': {'type': mc('matching_blocks'), 'blocks': [mc(b) for b in (top, patch, under, 'dirt', 'stone')]}},
                    surface(0.15, on))
    veg = [mc('glow_lichen'), tree]
    if top == 'grass_block':
        veg.append(mc('patch_grass_plain'))
    if s['plants']:
        veg.append(feature(f'plantes_{c}', 'simple_block', {'to_place': {'type': mc('weighted_state_provider'),
                   'entries': [{'data': st(p), 'weight': 1} for p in s['plants']]}},
                   [count(2), {'type': mc('in_square')}, {'type': mc('heightmap'), 'heightmap': 'MOTION_BLOCKING'}, {'type': mc('biome')},
                    {'type': mc('count'), 'count': 32}, spread(6, 2),
                    {'type': mc('block_predicate_filter'), 'predicate': {'type': mc('matching_block_tag'), 'tag': mc('air')}}]))
    feats = copy.deepcopy(base['features'])
    feats[1] = [mc('lake_lava_underground')]
    feats[2] = [mc('amethyst_geode'), rock, spike]
    feats[9] = veg
    p, prob = s['particle']
    attrs = {mc('audio/background_music'): {'default': {'sound': mc('music.overworld.' + s['music']), 'min_delay': 12000, 'max_delay': 24000}},
             mc('visual/sky_color'): s['sky'], mc('visual/fog_color'): s['fog'],
             mc('visual/ambient_particles'): [{'particle': {'type': mc(p)}, 'probability': prob}]}
    sp = copy.deepcopy(base['spawners'])
    sp['creature'] = [spawn(a, 10, 2, 3) for a in s['animals']]
    sp['monster'] = [spawn(m, 100, 2, 4) for m in s['mobs']] + [spawn('spider', 60, 1, 3), spawn('enderman', 10, 1, 2)]
    wr(f'worldgen/biome/{name}', {'attributes': attrs, 'carvers': base['carvers'], 'downfall': 0.6 if s['rain'] else 0.0,
        'effects': {'water_color': s['water'], 'grass_color': s['grass'], 'foliage_color': s['leaves']},
        'features': feats, 'has_precipitation': s['rain'], 'spawn_costs': {}, 'spawners': sp, 'temperature': s['temp']})

    def blk(b): return {'type': mc('block'), 'result_state': st(b)}
    def cond(i, r): return {'type': mc('condition'), 'if_true': i, 'then_run': r}
    def depth(add): return {'type': mc('stone_depth'), 'offset': 0, 'add_surface_depth': add, 'secondary_depth_range': 0, 'surface_type': 'floor'}
    dry = {'type': mc('water'), 'offset': -1, 'surface_depth_multiplier': 0, 'add_stone_depth': False}
    wr(f'lithostitched/worldgen_modifier/sol_{c}', {'type': 'lithostitched:add_surface_rule', 'levels': [mc('overworld')],
        'surface_rule': cond({'type': mc('above_preliminary_surface')}, cond({'type': mc('biome'), 'biome_is': [tb(name)]}, cond(dry, {
            'type': mc('sequence'), 'sequence': [
                cond(depth(False), {'type': mc('sequence'), 'sequence': [
                    cond({'type': mc('noise_threshold'), 'noise': mc('surface'), 'min_threshold': 0.45, 'max_threshold': 9}, blk(patch)),
                    blk(top)]}),
                cond(depth(True), blk(under))]})))})
    injector(c, name)
    for t in ('is_overworld', 'stronghold_biased_to', 'has_structure/mineshaft', 'has_structure/trial_chambers', 'has_structure/ruined_portal_standard'):
        tag(f'tags/worldgen/biome/{t}', tb(name))


def table(name, lo, hi, items):
    return {'type': mc('chest'), 'pools': [{'rolls': {'type': mc('uniform'), 'min': lo, 'max': hi}, 'entries': [
        {'type': mc('item'), 'name': mc(i), 'weight': w, 'functions': [{'function': mc('set_count'), 'count': {'type': mc('uniform'), 'min': a, 'max': b}}]}
        for i, w, a, b in items]}], 'random_sequence': tb(name)}


def content(s, idx, layout, lang):
    c = s['c']
    d = rd('shard/vert')
    d.update(color=c, biome=tb(s['biome']), advancement=tb('eclats/' + c))
    g = d['dungeon']
    top, patch, under = s['ground']
    g.update(template=tb('donjon/' + c), name=f'dungeon.{NS}.{c}', min_distance=400, max_distance=10000,
             entrance=layout['entrance'], boss_spawn=layout['boss'],
             guards=[{'entity': mc(e), 'pos': p, 'count': n} for (e, n), p in zip(s['guards'], layout['guards'])],
             chests=[{'pos': p, 'loot_table': tb(f'chests/donjon_{c}')} for p in layout['chests']]
             + [{'pos': layout['secret'], 'loot_table': tb(f'chests/donjon_{c}_secret')}],
             gates=[{'min': layout['gate'][0], 'max': layout['gate'][1], 'quest': tb('eclat_' + c)}],
             placement={'terrain': 'surface', 'foundation': mc(under if under != 'sand' else 'sandstone'), 'path': mc(top)})
    sc, hp, dmg, spd, arm = s['stats']
    si, sr, sd = s['slam']
    ak, ai, ap, ar = s['ability']
    d['boss'] = {'name': f'boss.{NS}.{c}', 'model': tb('gardien_' + c), 'scale': sc, 'health': hp, 'damage': dmg, 'speed': spd, 'armor': arm,
                 'scaling': {'health': 0.12, 'damage': 0.06, 'loot_rolls': 0.5}, 'enrage_at': 0.5,
                 'slam': {'interval': si, 'radius': sr, 'damage': sd}, 'ability': {'type': ak, 'interval': ai, 'power': ap, 'radius': ar},
                 'minion': mc(s['minion']), 'minions': 2, 'on_hit_effect': mc(s['effect']), 'shards': 1, 'loot_table': tb('boss/' + c)}
    wr('shard/' + c, d)
    wr('advancement/eclats/' + c, json.loads(json.dumps(rd('advancement/eclats/vert')).replace('eclat_vert', 'eclat_' + c)))
    wr('recipe/boussole_' + c, {'type': mc('crafting_shapeless'), 'category': 'equipment',
        'ingredients': [mc('compass'), mc('map'), mc(s['dye'] + '_dye'), mc(s['mat'])], 'result': {'id': tb('boussole_' + c)}})
    theme = [(i, 8, 2, 6) for i in s['loot']]
    common = [('iron_ingot', 8, 2, 6), ('emerald', 6, 1, 3), ('diamond', 2, 1, 2), ('amethyst_shard', 8, 2, 6), ('bread', 8, 2, 5), ('arrow', 6, 6, 16)]
    rich = [('emerald', 10, 2, 5), ('diamond', 5, 1, 2), ('gold_ingot', 8, 2, 6), ('amethyst_shard', 8, 3, 8), ('golden_apple', 3, 1, 1)] + [(i, 6, 4, 10) for i in s['loot'][:1]]
    wr(f'loot_table/chests/donjon_{c}', table(f'chests/donjon_{c}', 3, 6, theme + common))
    wr(f'loot_table/chests/donjon_{c}_secret', table(f'chests/donjon_{c}_secret', 3, 5, rich))
    wr(f'loot_table/boss/{c}', table(f'boss/{c}', 3, 5, rich))
    q = rd('quest/boussole_vert')
    q.update(title=f'quest.{NS}.boussole_{c}', description=f'quest.{NS}.boussole_{c}.description', order=140 + 2 * idx,
             objectives=[{'type': 'collect', 'item': mc('compass'), 'count': 1}, {'type': 'collect', 'item': mc(s['mat']), 'count': 2}])
    q['rewards'][0]['item'] = tb('boussole_' + c)
    wr('quest/boussole_' + c, q)
    q = rd('quest/eclat_vert')
    q.update(title=f'quest.{NS}.eclat_{c}', description=f'quest.{NS}.eclat_{c}.description', order=141 + 2 * idx, after=[tb('boussole_' + c)],
             objectives=[{'type': 'visit_biome', 'biome': tb(s['biome'])}, {'type': 'defeat_boss', 'shard': tb(c)}])
    wr('quest/eclat_' + c, q)
    lang.update({
        f'biome.{NS}.{s["biome"]}': s['bname'], f'dungeon.{NS}.{c}': s['dungeon'], f'boss.{NS}.{c}': s['boss'],
        f'advancement.{NS}.eclat_{c}': lang[f'item.{NS}.eclat_{c}'],
        f'advancement.{NS}.eclat_{c}.description': f"Vaincre {s['boss']} ({s['dungeon']}).",
        f'quest.{NS}.boussole_{c}': f"La boussole {s['adj']}",
        f'quest.{NS}.boussole_{c}.description': f"Le cartographe a repéré une énergie venue du biome {s['bname']}. Apportez-lui de quoi fabriquer une boussole capable de la suivre.",
        f'quest.{NS}.eclat_{c}': s['dungeon'],
        f'quest.{NS}.eclat_{c}.description': f"Suivez la boussole {s['adj']} jusqu'au biome {s['bname']} et vainquez {s['boss']}. Sa défaite ouvrira une salle secrète.",
    })


def main(wave):
    import generate_dungeons
    import generate_bosses
    regions()
    lp = ROOT / f'assets/{NS}/lang/fr_fr.json'
    lang = json.loads(lp.read_text(encoding='utf-8'))
    for i, s in enumerate(SHARDS):
        if s['wave'] != wave:
            continue
        biome(s)
        layout = generate_dungeons.make(s)
        generate_bosses.make(s)
        content(s, i, layout, lang)
    for f in ('fr_fr', 'en_us'):
        (ROOT / f'assets/{NS}/lang/{f}.json').write_text(json.dumps(lang, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')


if __name__ == '__main__':
    main(int(sys.argv[1]))
