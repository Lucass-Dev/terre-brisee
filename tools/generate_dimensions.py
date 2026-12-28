#!/usr/bin/env python3
"""Generates the paradise and underground hell dimensions and the Nether and End adaptations."""
import json, os

ROOT = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'data')
NS = 'terres_brisees'


def out(path, data, ns=NS):
    p = os.path.join(ROOT, ns, path + '.json')
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, 'w') as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write('\n')


def tb(n): return f'{NS}:{n}'
def mc(n): return f'minecraft:{n}'
def st(b): return {'Name': b if ':' in b else mc(b)}
def blk(b): return {'type': mc('block'), 'result_state': st(b)}
def seq(*r): return {'type': mc('sequence'), 'sequence': list(r)}
def cond(c, r): return {'type': mc('condition'), 'if_true': c, 'then_run': r}
def biome(*b): return {'type': mc('biome'), 'biome_is': [tb(x) for x in b]}
def floor(o=0, add=False): return {'type': mc('stone_depth'), 'offset': o, 'add_surface_depth': add, 'secondary_depth_range': 0, 'surface_type': 'floor'}
def ceil(o=0): return {'type': mc('stone_depth'), 'offset': o, 'add_surface_depth': False, 'secondary_depth_range': 0, 'surface_type': 'ceiling'}
def nth(lo, hi, n='surface'): return {'type': mc('noise_threshold'), 'noise': mc(n), 'min_threshold': lo, 'max_threshold': hi}
def yabove(y): return {'type': mc('y_above'), 'anchor': {'absolute': y}, 'surface_depth_multiplier': 0, 'add_stone_depth': False}
def no(c): return {'type': mc('not'), 'invert': c}
def grad(a, av, b, bv): return {'type': mc('y_clamped_gradient'), 'from_y': a, 'from_value': av, 'to_y': b, 'to_value': bv}
def op(t, a, b): return {'type': mc(t), 'argument1': a, 'argument2': b}
def un(t, a): return {'type': mc(t), 'argument': a}


def router(final, temp):
    r = {k: 0.0 for k in ['barrier', 'continents', 'depth', 'erosion', 'fluid_level_floodedness', 'fluid_level_spread',
                          'lava', 'preliminary_surface_level', 'ridges', 'vegetation', 'vein_gap', 'vein_ridged', 'vein_toggle']}
    r['final_density'] = final
    r['temperature'] = temp
    return r


def noise(name, octave, amps, scale=0.25):
    out(f'worldgen/noise/{name}', {'firstOctave': octave, 'amplitudes': amps})
    out(f'worldgen/density_function/{name}', {'type': mc('noise'), 'noise': tb(name), 'xz_scale': scale, 'y_scale': 0.0})
    return tb(name)


def music(s): return {'default': {'sound': mc(s), 'min_delay': 12000, 'max_delay': 24000}}
def parts(p, prob): return [{'particle': {'type': mc(p)}, 'probability': prob}]
def amb(n): return {'loop': mc(f'ambient.{n}.loop'), 'additions': {'sound': mc(f'ambient.{n}.additions'), 'tick_chance': 0.0111},
                    'mood': {'sound': mc(f'ambient.{n}.mood'), 'tick_delay': 6000, 'block_search_extent': 8, 'offset': 2.0}}


def spawns(**kw):
    s = {k: [] for k in ['ambient', 'axolotls', 'creature', 'misc', 'monster', 'underground_water_creature', 'water_ambient', 'water_creature']}
    for k, v in kw.items():
        s[k] = [{'type': mc(t), 'weight': w, 'minCount': a, 'maxCount': b} for t, w, a, b in v]
    return s


def feats(**kw):
    steps = ['raw_generation', 'lakes', 'local_modifications', 'underground_structures', 'surface_structures', 'strongholds',
             'underground_ores', 'underground_decoration', 'fluid_springs', 'vegetal_decoration', 'top_layer_modification']
    return [[f if ':' in f else mc(f) for f in kw.get(s, [])] for s in steps]


def biome_def(name, attrs, effects, features, spawners, temp=0.8, carvers=None):
    out(f'worldgen/biome/{name}', {'has_precipitation': False, 'temperature': temp, 'downfall': 0.5, 'attributes': attrs,
                                   'effects': effects, 'carvers': carvers or [], 'features': features, 'spawn_costs': {}, 'spawners': spawners})


def source(entries):
    return {'type': mc('multi_noise'), 'biomes': [{'biome': tb(b), 'parameters': {
        'temperature': [lo, hi], 'humidity': 0, 'continentalness': 0, 'erosion': 0, 'depth': 0, 'weirdness': 0, 'offset': 0}} for b, lo, hi in entries]}


def feature(name, ftype, config, placement):
    out(f'worldgen/configured_feature/{name}', {'type': mc(ftype), 'config': config})
    out(f'worldgen/placed_feature/{name}', {'feature': tb(name), 'placement': placement})
    return tb(name)


def on_top(rarity):
    return [{'type': mc('rarity_filter'), 'chance': rarity}, {'type': mc('in_square')},
            {'type': mc('heightmap'), 'heightmap': 'MOTION_BLOCKING'}, {'type': mc('biome')}]


def cave_floor(count, lo, hi):
    return [{'type': mc('count'), 'count': count}, {'type': mc('in_square')},
            {'type': mc('height_range'), 'height': {'type': mc('uniform'), 'min_inclusive': {'absolute': lo}, 'max_inclusive': {'absolute': hi}}},
            {'type': mc('environment_scan'), 'direction_of_search': 'down', 'max_steps': 12,
             'target_condition': {'type': mc('solid')}, 'allowed_search_condition': {'type': mc('matching_block_tag'), 'tag': mc('air')}},
            {'type': mc('random_offset'), 'xz_spread': 0, 'y_spread': 1}, {'type': mc('biome')}]


def blob(b, on): return {'state': st(b), 'can_place_on': {'type': mc('matching_blocks'), 'blocks': [mc(x) for x in on]}}
def spike(b, on, rep): return {'state': st(b), 'can_place_on': {'type': mc('matching_blocks'), 'blocks': [mc(x) for x in on]},
                               'can_replace': {'type': mc('matching_blocks'), 'blocks': [mc(x) for x in rep]}}
def ore(b, target, size=24): return {'size': size, 'discard_chance_on_air_exposure': 0.0, 'targets': [
    {'target': {'predicate_type': mc('block_match'), 'block': mc(target)}, 'state': st(b)}]}
def spread(count, lo, hi):
    return [{'type': mc('count'), 'count': count}, {'type': mc('in_square')},
            {'type': mc('height_range'), 'height': {'type': mc('uniform'), 'min_inclusive': {'absolute': lo}, 'max_inclusive': {'absolute': hi}}},
            {'type': mc('biome')}]
def single(b): return {'to_place': {'type': mc('simple_state_provider'), 'state': st(b)}}


# ---------- Paradise ----------
tp = noise('paradis', -9, [1.0, 0.5])
islands = un('squeeze', op('mul', 0.64, un('interpolated', un('blend_density',
    op('add', -0.234375, op('mul', grad(4, 0.0, 32, 1.0), op('add', 0.234375,
        op('add', -23.4375, op('mul', grad(184, 1.0, 440, 0.0), op('add', 23.4375, mc('end/base_3d_noise')))))))))))
out('worldgen/noise_settings/paradis', {
    'sea_level': -64, 'disable_mob_generation': False, 'aquifers_enabled': False, 'ore_veins_enabled': False, 'legacy_random_source': False,
    'default_block': st('calcite'), 'default_fluid': st('air'),
    'noise': {'min_y': 0, 'height': 256, 'size_horizontal': 2, 'size_vertical': 1},
    'noise_router': router(islands, tp), 'spawn_target': [],
    'surface_rule': seq(
        cond(floor(), cond(biome('sanctuaire_celeste'), seq(cond(nth(0.35, 9), blk('white_concrete')), blk('grass_block')))),
        cond(floor(), blk('grass_block')),
        cond(floor(0, True), blk('dirt')),
        cond(ceil(1), blk('quartz_block')),
        cond(nth(-9, -0.45), blk('diorite')),
    )})
out('dimension_type/paradis', {
    'has_skylight': True, 'has_ceiling': False, 'has_ender_dragon_fight': False, 'coordinate_scale': 1.0,
    'min_y': 0, 'height': 256, 'logical_height': 256, 'infiniburn': '#minecraft:infiniburn_overworld', 'ambient_light': 0.15,
    'monster_spawn_light_level': 0, 'monster_spawn_block_light_limit': 0, 'has_fixed_time': True,
    'attributes': {
        mc('audio/background_music'): music('music.overworld.meadow'),
        mc('gameplay/bed_rule'): {'can_sleep': 'never', 'can_set_spawn': 'always'},
        mc('gameplay/respawn_anchor_works'): False,
        mc('visual/sky_color'): '#bfe3ff', mc('visual/fog_color'): '#fff4dc',
        mc('visual/cloud_color'): '#eeffffff', mc('visual/cloud_height'): 60.0,
        mc('visual/ambient_light_color'): '#2a2a30'}})
q_rock = feature('rocher_celeste', 'block_blob', blob('quartz_block', ['grass_block', 'white_concrete']), on_top(3))
q_spike = feature('aiguille_celeste', 'spike', spike('smooth_quartz', ['grass_block', 'white_concrete'], ['grass_block', 'dirt', 'calcite', 'white_concrete']), on_top(6))
g_ore = feature('or_celeste', 'ore', ore('gold_ore', 'calcite', 12), spread(6, 40, 220))
animals = [('sheep', 12, 2, 4), ('rabbit', 8, 2, 3), ('horse', 3, 2, 3), ('allay', 2, 1, 2)]
biome_def('prairies_celestes', {mc('visual/sky_color'): '#bfe3ff', mc('visual/fog_color'): '#fff4dc',
                                mc('audio/background_music'): music('music.overworld.meadow'),
                                mc('visual/ambient_particles'): parts('end_rod', 0.001)},
          {'water_color': '#7fd8ff', 'grass_color': '#a8e6a0', 'foliage_color': '#c8f0b0'},
          feats(local_modifications=[q_rock], underground_ores=[g_ore],
                vegetal_decoration=['patch_grass_meadow', 'flower_meadow', 'trees_meadow', 'wildflowers_meadow']),
          spawns(creature=animals))
biome_def('vergers_dores', {mc('visual/sky_color'): '#ffd9e8', mc('visual/fog_color'): '#ffeef2',
                            mc('audio/background_music'): music('music.overworld.cherry_grove'),
                            mc('visual/ambient_particles'): parts('cherry_leaves', 0.01)},
          {'water_color': '#7fd8ff', 'grass_color': '#e8d98a', 'foliage_color': '#f2c94c'},
          feats(underground_ores=[g_ore], vegetal_decoration=['patch_grass_plain', 'flower_cherry', 'trees_cherry']),
          spawns(creature=animals))
biome_def('sanctuaire_celeste', {mc('visual/sky_color'): '#f4f8ff', mc('visual/fog_color'): '#ffffff',
                                 mc('audio/background_music'): music('music.overworld.meadow'),
                                 mc('visual/ambient_particles'): parts('end_rod', 0.003)},
          {'water_color': '#c8f0ff', 'grass_color': '#e8f4e0', 'foliage_color': '#f4fff0'},
          feats(local_modifications=[q_rock, q_spike], underground_ores=[g_ore], vegetal_decoration=['flower_meadow']),
          spawns(creature=animals))
out('dimension/paradis', {'type': tb('paradis'), 'generator': {'type': mc('noise'), 'settings': tb('paradis'),
    'biome_source': source([('vergers_dores', -2, -0.25), ('prairies_celestes', -0.25, 0.2), ('sanctuaire_celeste', 0.2, 2)])}})

# ---------- Underground hells ----------
th = noise('enfers', -9, [1.0, 0.5])
caves = un('squeeze', op('mul', 0.64, un('interpolated', un('blend_density',
    op('add', 2.5, op('mul', grad(-72, 0.0, -40, 1.0), op('add', -2.5,
        op('add', 0.9375, op('mul', grad(104, 1.0, 128, 0.0), op('add', -0.9375, mc('nether/base_3d_noise')))))))))))
bedrock_floor = cond({'type': mc('vertical_gradient'), 'random_name': mc('bedrock_floor'),
                      'true_at_and_below': {'above_bottom': 0}, 'false_at_and_above': {'above_bottom': 5}}, blk('bedrock'))
bedrock_roof = cond(no({'type': mc('vertical_gradient'), 'random_name': mc('bedrock_roof'),
                        'true_at_and_below': {'below_top': 5}, 'false_at_and_above': {'below_top': 0}}), blk('bedrock'))
out('worldgen/noise_settings/enfers', {
    'sea_level': -24, 'disable_mob_generation': False, 'aquifers_enabled': False, 'ore_veins_enabled': False, 'legacy_random_source': False,
    'default_block': st('deepslate'), 'default_fluid': {'Name': mc('lava'), 'Properties': {'level': '0'}},
    'noise': {'min_y': -64, 'height': 192, 'size_horizontal': 1, 'size_vertical': 2},
    'noise_router': router(caves, th), 'spawn_target': [],
    'surface_rule': seq(bedrock_floor, bedrock_roof,
        cond(biome('abime_noir'), seq(cond(floor(1), seq(cond(nth(0.4, 9), blk('sculk')), blk('blackstone'))), cond(ceil(1), blk('blackstone')))),
        cond(biome('galeries_de_cendre'), seq(cond(floor(1), seq(cond(nth(0.7, 9), blk('magma_block')), blk('tuff'))), cond(ceil(), blk('tuff')))),
        cond(biome('fosses_ardentes'), seq(cond(floor(1), seq(cond(nth(0.6, 9), blk('magma_block')), blk('basalt'))), cond(ceil(), blk('basalt')))),
    )})
out('dimension_type/enfers', {
    'has_skylight': False, 'has_ceiling': True, 'has_ender_dragon_fight': False, 'coordinate_scale': 1.0,
    'min_y': -64, 'height': 192, 'logical_height': 192, 'infiniburn': '#minecraft:infiniburn_nether', 'ambient_light': 0.2,
    'monster_spawn_light_level': 7, 'monster_spawn_block_light_limit': 15, 'has_fixed_time': True, 'skybox': 'none', 'cardinal_light': 'nether',
    'attributes': {
        mc('gameplay/bed_rule'): {'can_sleep': 'never', 'can_set_spawn': 'never', 'explodes': True},
        mc('gameplay/respawn_anchor_works'): True, mc('gameplay/water_evaporates'): True, mc('gameplay/can_start_raid'): False,
        mc('visual/ambient_light_color'): '#4a4252', mc('visual/fog_start_distance'): 8.0, mc('visual/fog_end_distance'): 80.0,
        mc('visual/sky_light_factor'): 0.0}})
obs = feature('obsidienne_abyssale', 'ore', ore('obsidian', 'deepslate', 30), spread(8, -40, 110))
coal = feature('charbon_abyssal', 'ore', ore('deepslate_coal_ore', 'deepslate', 17), spread(10, -40, 110))
iron = feature('fer_abyssal', 'ore', ore('deepslate_iron_ore', 'deepslate', 9), spread(8, -40, 110))
gold = feature('or_abyssal', 'ore', ore('deepslate_gold_ore', 'deepslate', 9), spread(5, -40, 110))
diam = feature('diamant_abyssal', 'ore', ore('deepslate_diamond_ore', 'deepslate', 6), spread(3, -50, 0))
lamp = feature('lueur_abyssale', 'ore', ore('shroomlight', 'deepslate', 14), spread(12, -20, 110))
ores = [obs, coal, iron, gold, diam, lamp]
soul = feature('feu_abyssal', 'simple_block', single('soul_fire'), cave_floor(2, -20, 100) + [
    {'type': mc('block_predicate_filter'), 'predicate': {'type': mc('matching_blocks'), 'blocks': mc('soul_soil'), 'offset': [0, -1, 0]}}])
soil = feature('terre_des_ames_abyssale', 'ore', ore('soul_soil', 'blackstone', 40), spread(10, -20, 110))
hellmobs = [('skeleton', 60, 2, 4), ('zombie', 60, 2, 4), ('wither_skeleton', 20, 1, 2), ('magma_cube', 30, 1, 3), ('cave_spider', 30, 2, 3)]
biome_def('galeries_de_cendre', {mc('visual/fog_color'): '#2a2626', mc('audio/ambient_sounds'): amb('basalt_deltas'),
                                 mc('audio/background_music'): music('music.overworld.deep_dark'),
                                 mc('visual/ambient_particles'): parts('ash', 0.02)},
          {'water_color': '#3a3a40'}, feats(underground_ores=ores), spawns(monster=hellmobs), 1.5)
biome_def('fosses_ardentes', {mc('visual/fog_color'): '#3a1408', mc('audio/ambient_sounds'): amb('nether_wastes'),
                              mc('audio/background_music'): music('music.nether.nether_wastes'),
                              mc('visual/ambient_particles'): parts('white_ash', 0.04)},
          {'water_color': '#3a3a40'}, feats(underground_ores=ores), spawns(monster=hellmobs), 2.0)
biome_def('abime_noir', {mc('visual/fog_color'): '#14141e', mc('audio/ambient_sounds'): amb('soul_sand_valley'),
                         mc('audio/background_music'): music('music.overworld.deep_dark'),
                         mc('visual/ambient_particles'): parts('sculk_soul', 0.003)},
          {'water_color': '#1a1a20'}, feats(underground_ores=ores + [soil], underground_decoration=[soul]),
          spawns(monster=hellmobs), 1.0)
out('dimension/enfers', {'type': tb('enfers'), 'generator': {'type': mc('noise'), 'settings': tb('enfers'),
    'biome_source': source([('fosses_ardentes', -2, -0.25), ('galeries_de_cendre', -0.25, 0.2), ('abime_noir', 0.2, 2)])}})

# ---------- Nether ----------
tn = noise('eclat_orange', -8, [1.0, 0.5])
ember = feature('braises_orange', 'ore', ore('magma_block', 'netherrack', 24), spread(4, 32, 120))
honey = feature('cristal_orange', 'ore', ore('shroomlight', 'netherrack', 10), spread(5, 32, 120))
biome_def('braises_orange', {mc('visual/fog_color'): '#c2560c', mc('audio/ambient_sounds'): amb('crimson_forest'),
                             mc('audio/background_music'): music('music.nether.crimson_forest'),
                             mc('visual/ambient_particles'): parts('flame', 0.002)},
          {'water_color': '#3f76e4'},
          feats(underground_ores=[ember, honey], underground_decoration=['spring_open', 'patch_fire', 'glowstone_extra', 'glowstone',
                'ore_magma', 'spring_closed', 'ore_gravel_nether', 'ore_blackstone', 'ore_gold_nether', 'ore_quartz_nether',
                'ore_ancient_debris_large', 'ore_debris_small']),
          spawns(monster=[('magma_cube', 60, 2, 4), ('blaze', 20, 1, 2), ('zombified_piglin', 60, 2, 4), ('ghast', 10, 1, 1)],
                 creature=[('strider', 60, 1, 2)]), 2.0, [mc('nether_cave')])
out('lithostitched/biome_injector/braises_orange', {'type': 'lithostitched:replace_partially', 'dimension': mc('the_nether'),
    'targets': '#minecraft:is_nether', 'replacement': tb('braises_orange'), 'parameters': {tn: {'min_inclusive': 0.3}}})
out('lithostitched/worldgen_modifier/sol_braises_orange', {'type': 'lithostitched:add_surface_rule', 'levels': [mc('the_nether')],
    'surface_rule': cond(biome('braises_orange'), cond(yabove(33), cond(no(yabove(118)), seq(
        cond(floor(1), seq(cond(nth(0.7, 9), blk('magma_block')), cond(nth(0.0, 0.7), blk('orange_terracotta')), blk('red_sandstone'))),
        cond(ceil(), blk('orange_terracotta'))))))})
out('lithostitched/worldgen_modifier/atmosphere_nether', {'type': 'lithostitched:set_dimension_attributes', 'dimension_types': mc('the_nether'),
    'attributes': {mc('visual/ambient_light_color'): '#3a2414', mc('visual/fog_end_distance'): 112.0}})
vein = feature('veine_de_braise', 'ore', ore('orange_terracotta', 'netherrack', 20), spread(2, 32, 120))
out('lithostitched/worldgen_modifier/veines_nether', {'type': 'lithostitched:add_features', 'biomes': '#minecraft:is_nether',
    'features': vein, 'step': 'underground_ores'})

# ---------- End ----------
te = noise('eclat_violet', -8, [1.0, 0.5])
am_spike = feature('cristal_violet', 'spike', spike('amethyst_block', ['end_stone', 'purpur_block', 'purple_terracotta'],
                                                    ['end_stone', 'purpur_block', 'purple_terracotta', 'obsidian']), on_top(3))
am_rock = feature('rocher_violet', 'block_blob', blob('crying_obsidian', ['end_stone', 'purpur_block', 'purple_terracotta']), on_top(6))
biome_def('jardins_violets', {mc('visual/fog_color'): '#3a1a5a', mc('visual/ambient_particles'): parts('portal', 0.02)},
          {'water_color': '#8a4fd0'},
          feats(local_modifications=[am_spike, am_rock], surface_structures=['end_gateway_return'], vegetal_decoration=['chorus_plant']),
          spawns(monster=[('enderman', 10, 2, 4), ('endermite', 2, 1, 2)]), 0.5)
out('lithostitched/biome_injector/jardins_violets', {'type': 'lithostitched:replace_partially', 'dimension': mc('the_end'),
    'targets': [mc('end_highlands'), mc('end_midlands')], 'replacement': tb('jardins_violets'), 'parameters': {te: {'min_inclusive': 0.1}}})
out('lithostitched/worldgen_modifier/sol_jardins_violets', {'type': 'lithostitched:add_surface_rule', 'levels': [mc('the_end')],
    'surface_rule': cond(biome('jardins_violets'), seq(
        cond(floor(), seq(cond(nth(0.3, 9), blk('purpur_block')), cond(nth(-0.2, 0.3), blk('purple_terracotta')), blk('end_stone'))),
        cond(ceil(1), blk('obsidian'))))})
out('lithostitched/worldgen_modifier/atmosphere_end', {'type': 'lithostitched:set_dimension_attributes', 'dimension_types': mc('the_end'),
    'attributes': {mc('visual/fog_color'): '#24132e', mc('visual/ambient_light_color'): '#4a3a5a', mc('visual/sky_light_color'): '#b070e0'}})
out('lithostitched/worldgen_modifier/particules_end', {'type': 'lithostitched:set_biome_attributes',
    'biomes': [mc('end_highlands'), mc('end_midlands'), mc('end_barrens'), mc('small_end_islands')],
    'attributes': {mc('visual/ambient_particles'): parts('reverse_portal', 0.004)}})
small = feature('eclat_d_amethyste', 'block_blob', blob('amethyst_block', ['end_stone']), on_top(10))
out('lithostitched/worldgen_modifier/cristaux_end', {'type': 'lithostitched:add_features', 'biomes': [mc('end_highlands'), mc('end_midlands')],
    'features': small, 'step': 'local_modifications'})

out('tags/worldgen/biome/is_nether', {'replace': False, 'values': [tb('braises_orange')]}, 'minecraft')
out('tags/worldgen/biome/is_end', {'replace': False, 'values': [tb('jardins_violets')]}, 'minecraft')

# ---------- Portals ----------
out('portal/paradis', {'block': tb('portail_paradis'), 'dimension': tb('paradis'), 'terrain': 'island', 'min_y': 40, 'max_y': 220,
                       'platform': mc('smooth_quartz')})
out('portal/enfers', {'block': tb('portail_enfers'), 'dimension': tb('enfers'), 'terrain': 'cave', 'min_y': -16, 'max_y': 100,
                      'platform': mc('polished_blackstone_bricks'), 'max_source_y': 0})
