"""Règles de blocs utilisées par tools/generate_designs.py : formes, appuis, paliers et budgets."""
import re
from functools import lru_cache

from progress_materials import CATALOG, UNLOCK
from repair_progression import min_stage

DIRS = {'north': (0, 0, -1), 'south': (0, 0, 1), 'east': (1, 0, 0), 'west': (-1, 0, 0), 'up': (0, 1, 0), 'down': (0, -1, 0)}
OPP = {'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east', 'up': 'down', 'down': 'up'}
H4 = [(1, 0, 0), (-1, 0, 0), (0, 0, 1), (0, 0, -1)]
N6 = H4 + [(0, 1, 0), (0, -1, 0)]
DOWN, UP = (0, -1, 0), (0, 1, 0)
ENFORCED = {'facing', 'axis', 'half', 'type', 'rotation', 'attachment', 'face', 'hanging', 'orientation', 'part'}


def add(p, d): return (p[0] + d[0], p[1] + d[1], p[2] + d[2])
def short(st): return st[0].split(':', 1)[1]
def prop(st, k, default=None):
    for a, b in st[1]:
        if a == k:
            return b
    return default


def state(name, **props):
    return (name if ':' in name else 'minecraft:' + name, tuple(sorted(props.items())))


def with_props(st, **kw):
    d = dict(st[1])
    for k, v in kw.items():
        if v is None:
            d.pop(k, None)
        else:
            d[k] = v
    return (st[0], tuple(sorted(d.items())))


@lru_cache(None)
def key(st):
    return (st[0], tuple((a, b) for a, b in st[1] if a in ENFORCED))


FLOWERS = set('allium azure_bluet blue_orchid cornflower dandelion lily_of_the_valley orange_tulip oxeye_daisy poppy red_tulip '
              'white_tulip pink_tulip torchflower wither_rose open_eyeblossom closed_eyeblossom'.split())
TALL = set('large_fern lilac peony rose_bush sunflower tall_grass pitcher_plant'.split())
CROPS = set('wheat carrots potatoes beetroots melon_stem pumpkin_stem torchflower_crop'.split())
SMALL = FLOWERS | set('fern short_grass firefly_bush sweet_berry_bush pink_petals wildflowers bush azalea flowering_azalea'.split())
SOIL = set('dirt coarse_dirt rooted_dirt grass_block podzol mycelium moss_block pale_moss_block mud muddy_mangrove_roots farmland'.split())
NATURAL = set('dirt coarse_dirt rooted_dirt grass_block podzol mycelium moss_block gravel sand red_sand dirt_path mud'.split())

WORKSTATIONS = ('anvil', 'furnace', 'blast_furnace', 'smoker', 'brewing_stand', 'enchanting_table', 'crafting_table',
                'stonecutter', 'loom', 'grindstone', 'smithing_table', 'cartography_table', 'fletching_table', 'lectern',
                'composter', 'cauldron', 'chest', 'barrel')


@lru_cache(None)
def kind(name):
    """Classe d'un bloc : cube, glass, leaves, stairs, slab, fence, wall, pane, door, trapdoor, plant, tall, crop, ..."""
    ns, n = name.split(':', 1)
    if ns != 'minecraft':
        if n.startswith('culture_'):
            return 'crop'
        if 'verre' in n or 'cristal' in n:
            return 'glass'
        return 'cube'
    if n == 'water': return 'water'
    if n in TALL: return 'tall'
    if n in CROPS: return 'crop'
    if n in ('brown_mushroom', 'red_mushroom'): return 'mushroom'
    if n in SMALL or n.endswith('_sapling') or n == 'dead_bush': return 'plant'
    if n == 'lily_pad': return 'lily'
    if n in ('sugar_cane', 'bamboo'): return 'cane'
    if n == 'vine': return 'vine'
    if n in ('hanging_roots', 'cave_vines', 'cave_vines_plant', 'spore_blossom'): return 'hang'
    if n.endswith('_leaves'): return 'leaves'
    if n.endswith('_stairs'): return 'stairs'
    if n.endswith('_slab'): return 'slab'
    if n.endswith('_fence_gate'): return 'gate'
    if n.endswith('_fence'): return 'fence'
    if n.endswith('_wall'): return 'wall'
    if n.endswith('_pane') or n.endswith('_bars'): return 'pane'
    if n.endswith('_trapdoor'): return 'trapdoor'
    if n.endswith('_door'): return 'door'
    if n.endswith('_bed'): return 'bed'
    if n.endswith('_carpet') or n == 'leaf_litter': return 'carpet'
    if n.endswith('lantern') and n not in ('sea_lantern', 'jack_o_lantern'): return 'lantern'
    if n.endswith('chain'): return 'chain'
    if n.endswith('_rod'): return 'rod'
    if n.endswith('_wall_banner') or n == 'ladder' or n.endswith('wall_torch') or n.endswith('_wall_sign'): return 'wallmount'
    if n.endswith('_banner') or n.endswith('torch'): return 'floor'
    if n.endswith('candle'): return 'floor'
    if n.endswith('pressure_plate') or n.endswith('rail'): return 'floor'
    if n in ('cake', 'flower_pot') or n.startswith('potted_'): return 'floor'
    if 'amethyst' in n and (n.endswith('cluster') or n.endswith('bud')): return 'cluster'
    if n == 'bell': return 'bell'
    if n in ('lever',) or n.endswith('_button'): return 'attach'
    if n == 'scaffolding': return 'scaffold'
    if n == 'cobweb': return 'web'
    if n in ('sand', 'red_sand', 'gravel') or n.endswith('concrete_powder'): return 'gravity'
    if 'glass' in n or n.endswith('grate') or n in ('ice',): return 'glass'
    if n in ('anvil', 'chipped_anvil', 'damaged_anvil', 'chest', 'trapped_chest', 'ender_chest', 'brewing_stand', 'enchanting_table',
             'stonecutter', 'grindstone', 'lectern', 'composter', 'cauldron', 'water_cauldron', 'lava_cauldron', 'campfire',
             'soul_campfire', 'decorated_pot', 'hopper', 'daylight_detector', 'farmland', 'dirt_path') or n.endswith('statue'):
        return 'prop'
    return 'cube'


def K(st): return kind(st[0])


def opaque(st):
    return st is not None and kind(st[0]) in ('cube', 'gravity')


def solid(st):
    """Bloc qui porte et qui retient l'eau."""
    return st is not None and kind(st[0]) in ('cube', 'gravity', 'glass', 'leaves')


def sturdy(st):
    return st is not None and kind(st[0]) in ('cube', 'gravity', 'glass')


def decor(st):
    return kind(st[0]) in ('plant', 'tall', 'crop', 'mushroom', 'lily', 'cane', 'vine', 'hang', 'carpet', 'lantern', 'wallmount',
                           'floor', 'cluster', 'bell', 'attach', 'web')


def passable(st):
    if st is None:
        return True
    k = kind(st[0])
    if k == 'trapdoor':
        return False
    if k == 'wallmount':
        return True
    return k in ('plant', 'tall', 'crop', 'mushroom', 'vine', 'hang', 'carpet', 'door', 'gate', 'attach', 'lily') or \
        short(st).endswith('pressure_plate') or short(st).endswith('rail') or short(st).endswith('torch')


def support(st):
    """Décalage du bloc qui porte celui-ci, ou None."""
    k = K(st)
    if k in ('tall', 'door'):
        return DOWN
    if k in ('plant', 'crop', 'mushroom', 'lily', 'cane', 'carpet', 'floor', 'gravity', 'scaffold'):
        return DOWN
    if k == 'hang':
        return UP
    if k == 'lantern':
        return UP if prop(st, 'hanging') == 'true' else DOWN
    if k == 'wallmount':
        return DIRS[OPP[prop(st, 'facing', 'north')]]
    if k == 'cluster':
        return DIRS[OPP[prop(st, 'facing', 'up')]]
    if k == 'bell':
        a = prop(st, 'attachment', 'floor')
        return UP if a == 'ceiling' else DOWN if a == 'floor' else DIRS[prop(st, 'facing', 'north')]
    if k == 'attach':
        f = prop(st, 'face', 'wall')
        return UP if f == 'ceiling' else DOWN if f == 'floor' else DIRS[OPP[prop(st, 'facing', 'north')]]
    if k == 'vine':
        for d in ('north', 'south', 'east', 'west', 'up'):
            if prop(st, d) == 'true':
                return DIRS[d]
        return UP
    return None


def partner(p, st):
    """Autre moitié d'un bloc double."""
    k = K(st)
    if k in ('tall', 'door'):
        return add(p, DOWN if prop(st, 'half') == 'upper' else UP)
    if k == 'bed':
        f = prop(st, 'facing', 'north')
        return add(p, DIRS[OPP[f]] if prop(st, 'part') == 'head' else DIRS[f])
    return None


def second_half(st):
    return prop(st, 'half') == 'upper' or prop(st, 'part') == 'head'


def holds(st, below, side):
    """Le bloc `below`, du côté `side`, peut-il porter `st` ?"""
    if below is None:
        return False
    k, n, b, bk = K(st), short(st), short(below), K(below)
    if k in ('tall', 'door') and prop(st, 'half') == 'upper':
        return below[0] == st[0]
    if k == 'gravity':
        return bk not in ('water', 'plant', 'tall', 'crop', 'mushroom', 'lily', 'vine', 'hang', 'web') and not b.endswith('torch')
    if k == 'crop':
        return b == 'farmland'
    if k == 'mushroom':
        return b in ('podzol', 'mycelium')
    if k in ('plant', 'tall'):
        if n == 'dead_bush':
            return b in SOIL or b in ('sand', 'red_sand') or 'terracotta' in b
        if 'azalea' in n and b == 'clay':
            return True
        return b in SOIL
    if k == 'lily':
        return bk == 'water'
    if k == 'cane':
        if n == 'bamboo':
            return b == 'bamboo' or (b in SOIL and b != 'farmland') or b in ('sand', 'red_sand', 'gravel')
        return b == 'sugar_cane' or (b in SOIL and b != 'farmland') or b in ('sand', 'red_sand')
    if k == 'carpet':
        return bk not in ('water',)
    if k == 'hang':
        return sturdy(below) or (bk == 'hang' and 'cave' in n and 'cave' in b)
    if k == 'vine':
        return sturdy(below) or bk == 'leaves'
    if k == 'scaffold':
        return bk == 'scaffold' or solid(below)
    if n == 'flower_pot' or n.startswith('potted_'):
        return True
    if n.endswith('banner') or n == 'cake':
        return solid(below) or bk in ('stairs', 'slab', 'fence', 'wall')
    if b in ('farmland', 'dirt_path') or (bk == 'prop' and b in ('chest', 'enchanting_table', 'composter', 'cauldron', 'water_cauldron')):
        return False
    if sturdy(below):
        return True
    if bk == 'slab':
        t = prop(below, 'type', 'bottom')
        return t == 'double' or (side == DOWN and t == 'top') or (side == UP and t == 'bottom')
    if bk == 'stairs':
        h = prop(below, 'half', 'bottom')
        return (side == DOWN and h == 'top') or (side == UP and h == 'bottom')
    if k in ('lantern', 'floor', 'bell') and side in (DOWN, UP):
        if bk in ('fence', 'wall', 'pane'):
            return True
        if k == 'lantern' and side == UP and bk == 'chain':
            return prop(below, 'axis', 'y') == 'y'
        if bk == 'trapdoor' and prop(below, 'open') != 'true':
            h = prop(below, 'half', 'bottom')
            return (side == DOWN and h == 'top') or (side == UP and h == 'bottom')
        if side == DOWN and b in ('barrel',):
            return True
    return False


# ------------------------------------------------------------------ paliers

BIOME_STAGE = {f'terres_brisees:{x}': UNLOCK.get(b, 0) for b, r, x2, _ in CATALOG for x in (r, x2)}
EXTRA_GATES = (('froglight', 28), ('crying_obsidian', 28), ('gilded', 28))


@lru_cache(None)
def gate(name):
    if name in BIOME_STAGE:
        return BIOME_STAGE[name]
    n = name.split(':', 1)[1]
    if name == 'terres_brisees:verre_eclat':
        return 20
    for needle, s in EXTRA_GATES:
        if needle in n:
            return max(s, min_stage(name))
    return min_stage(name)


LOOK = {
    'brique_abime': 'deepslate_tiles', 'brique_arcanique': 'purple_concrete', 'brique_ardente': 'red_terracotta',
    'brique_azur': 'blue_concrete', 'brique_blafarde': 'stone_bricks', 'brique_braise': 'orange_terracotta',
    'brique_celeste': 'calcite', 'brique_cendre': 'tuff_bricks', 'brique_doree': 'cut_sandstone', 'brique_ecarlate': 'red_concrete',
    'brique_echo': 'blue_terracotta', 'brique_encre': 'black_concrete', 'brique_fracture': 'purple_terracotta',
    'brique_givre': 'light_blue_terracotta', 'brique_granit': 'tuff_bricks', 'brique_nuee': 'polished_diorite',
    'brique_petales': 'pink_terracotta', 'brique_prairie': 'lime_terracotta', 'brique_primordiale': 'green_concrete',
    'brique_soufre': 'yellow_terracotta', 'brique_turquoise': 'cyan_concrete', 'brique_verger': 'yellow_terracotta',
    'brique_vide': 'purple_concrete', 'brique_vive': 'lime_terracotta', 'cendre_tassee': 'tuff',
    'planche_automne': 'dark_oak_planks', 'planche_lanterne': 'spruce_planks', 'verre_eclat': 'purple_stained_glass',
    'calcite': 'polished_diorite', 'amethyst_block': 'purple_concrete', 'obsidian': 'black_concrete',
    'crying_obsidian': 'purple_concrete', 'sea_lantern': 'white_concrete', 'shroomlight': 'ochre_froglight',
    'ochre_froglight': 'yellow_terracotta', 'pearlescent_froglight': 'pink_terracotta', 'verdant_froglight': 'lime_terracotta',
    'glowstone': 'yellow_terracotta', 'magma_block': 'orange_terracotta', 'netherrack': 'red_terracotta',
    'nether_wart_block': 'red_concrete', 'end_stone': 'sandstone', 'end_stone_bricks': 'cut_sandstone',
    'quartz_block': 'white_concrete', 'smooth_quartz': 'white_concrete', 'quartz_bricks': 'polished_diorite',
    'chiseled_quartz_block': 'polished_diorite', 'quartz_pillar': 'polished_diorite', 'end_rod': 'lightning_rod',
    'soul_lantern': 'lantern', 'amethyst_cluster': 'purple_candle', 'small_amethyst_bud': 'purple_candle',
    'medium_amethyst_bud': 'purple_candle', 'large_amethyst_bud': 'purple_candle', 'crimson_stem': 'mangrove_log',
    'warped_stem': 'oak_log', 'basalt': 'tuff', 'polished_basalt': 'polished_tuff',
}
FAMILIES = (
    ('cobbled_deepslate', 'cobblestone', 'cobblestone'), ('deepslate_brick', 'stone_brick', 'stone_bricks'),
    ('deepslate_tile', 'tuff_brick', 'tuff_bricks'), ('polished_deepslate', 'polished_tuff', 'polished_tuff'),
    ('chiseled_deepslate', 'tuff_brick', 'chiseled_tuff_bricks'), ('deepslate', 'tuff', 'tuff'),
    ('polished_blackstone_brick', 'tuff_brick', 'tuff_bricks'), ('blackstone', 'tuff', 'tuff'),
    ('nether_brick', 'brick', 'bricks'), ('smooth_quartz', 'diorite', 'white_concrete'), ('quartz', 'diorite', 'white_concrete'),
    ('dark_prismarine', 'mossy_stone_brick', 'cyan_terracotta'), ('prismarine', 'stone_brick', 'cyan_concrete'),
    ('purpur', 'diorite', 'magenta_terracotta'),
)


def reshape(st, new):
    """Remplace le matériau en gardant les propriétés compatibles avec la nouvelle forme."""
    full = new if ':' in new else 'minecraft:' + new
    if kind(full) == K(st) and K(st) != 'cube':
        return (full, st[1])
    if kind(full) == 'cube' and (new.endswith(('_log', '_wood', '_pillar', 'hay_block', 'bone_block', 'basalt'))):
        return (full, (('axis', prop(st, 'axis', 'y')),))
    if kind(full) == 'lantern':
        return (full, (('hanging', prop(st, 'hanging', 'false')),))
    if kind(full) == 'rod':
        return (full, (('facing', prop(st, 'facing', 'up')),))
    return (full, ())


def lookalike(st):
    n = short(st)
    if n in LOOK:
        return reshape(st, LOOK[n])
    for fam, shape, cube in FAMILIES:
        if fam in n:
            for suf in ('_stairs', '_slab', '_wall'):
                if n.endswith(suf):
                    return reshape(st, shape + suf)
            return reshape(st, cube)
    k = K(st)
    if k in ('stairs', 'slab', 'wall'):
        return reshape(st, 'stone_brick_' + k)
    if k == 'lantern':
        return reshape(st, 'lantern')
    if k in ('cube', 'glass'):
        return reshape(st, 'stone_bricks')
    return None


def available(st, stage):
    """Le bloc lui-même, ou le plus proche disponible à ce stade."""
    for _ in range(4):
        if st is None or gate(st[0]) <= stage:
            return st
        st = lookalike(st)
    return st if st is None or gate(st[0]) <= stage else None


# ------------------------------------------------------------------ budgets

# Blocs remplacés d'office : Toucher de soie obligatoire, pousse incontrôlée ou mécanique gênante.
ALWAYS = {
    'coal_ore': 'tuff', 'iron_ore': 'granite', 'copper_ore': 'orange_terracotta', 'gold_ore': 'yellow_terracotta',
    'redstone_ore': 'red_terracotta', 'lapis_ore': 'blue_terracotta', 'diamond_ore': 'light_blue_terracotta',
    'emerald_ore': 'green_terracotta', 'small_amethyst_bud': 'amethyst_cluster', 'medium_amethyst_bud': 'amethyst_cluster',
    'large_amethyst_bud': 'amethyst_cluster', 'redstone_lamp': 'ochre_froglight', 'piston': 'smooth_stone',
    'observer': 'polished_andesite', 'crafter': 'crafting_table', 'torchflower': 'orange_tulip', 'sugar_cane': 'bamboo',
    'cave_vines_plant': 'cave_vines', 'packed_ice': 'light_blue_concrete', 'blue_ice': 'light_blue_concrete',
    'honey_block': 'orange_stained_glass', 'waxed_copper_golem_statue': 'decorated_pot', 'lava_cauldron': 'water_cauldron',
    'oak_sapling': 'fern', 'birch_sapling': 'fern', 'spruce_sapling': 'fern', 'jungle_sapling': 'fern',
    'acacia_sapling': 'fern', 'dark_oak_sapling': 'fern', 'cherry_sapling': 'fern', 'bamboo_sapling': 'bamboo',
    'melon_stem': 'wheat', 'pumpkin_stem': 'wheat', 'magma_block': 'orange_terracotta',
    'sweet_berry_bush': 'fern', 'scaffolding': 'spruce_fence',
}

# famille : (motif, plafond par bâtiment). Au-delà du plafond, un bloc proche et bon marché prend le relais.
BUDGETS = (
    ('precieux', r'^(gold_block|raw_gold_block|emerald_block|diamond_block|netherite_block|lapis_block|redstone_block)$', 6),
    ('fer', r'^(iron_block|raw_iron_block)$', 8),
    ('cuivre_brut', r'^(raw_copper_block|waxed_(exposed_|weathered_|oxidized_)?copper(_block)?)$', 16),
    ('charbon', r'^coal_block$', 8),
    ('enclume', r'anvil$', 2),
    ('enchantement', r'^enchanting_table$', 1),
    ('eclat', r'^verre_eclat$', 96),
    ('obsidienne', r'obsidian$', 96),
    ('os', r'^(bone_block|honeycomb_block|dried_kelp_block)$', 24),
    ('divers', r'^(cake|jukebox|hopper|bell|lodestone|cobweb)$', 4),
    ('lumiere', r'(froglight|sea_lantern|shroomlight|glowstone)$', 64),
    ('livres', r'^bookshelf$', 96),
    ('foin', r'^hay_block$', 160),
)

CHEAP = {
    'gold_block': 'yellow_concrete', 'raw_gold_block': 'yellow_terracotta', 'emerald_block': 'lime_concrete',
    'diamond_block': 'light_blue_concrete', 'netherite_block': 'black_concrete', 'lapis_block': 'blue_concrete',
    'redstone_block': 'red_concrete', 'iron_block': 'light_gray_concrete', 'raw_iron_block': 'white_terracotta',
    'raw_copper_block': 'orange_terracotta', 'waxed_copper_block': 'waxed_cut_copper', 'waxed_exposed_copper': 'waxed_exposed_cut_copper',
    'waxed_weathered_copper': 'waxed_weathered_cut_copper', 'waxed_oxidized_copper': 'waxed_oxidized_cut_copper',
    'coal_block': 'black_concrete', 'anvil': 'smithing_table', 'chipped_anvil': 'smithing_table', 'damaged_anvil': 'smithing_table',
    'enchanting_table': 'lectern', 'verre_eclat': 'purple_stained_glass', 'obsidian': 'black_concrete',
    'crying_obsidian': 'purple_concrete', 'bone_block': 'white_terracotta', 'honeycomb_block': 'orange_concrete',
    'dried_kelp_block': 'green_terracotta', 'cake': 'decorated_pot', 'jukebox': 'note_block', 'hopper': 'cauldron',
    'bell': 'lantern', 'lodestone': 'chiseled_stone_bricks', 'cobweb': None,
    'ochre_froglight': 'yellow_stained_glass', 'pearlescent_froglight': 'pink_stained_glass',
    'verdant_froglight': 'lime_stained_glass', 'sea_lantern': 'white_stained_glass', 'shroomlight': 'orange_stained_glass',
    'glowstone': 'yellow_stained_glass', 'bookshelf': 'oak_planks', 'hay_block': 'bamboo_mosaic',
}


@lru_cache(None)
def budget(name):
    n = name.split(':', 1)[1]
    for fam, pat, cap in BUDGETS:
        if re.search(pat, n):
            return fam, cap
    return None


def cheaper(st):
    new = CHEAP.get(short(st))
    if new is None:
        return None
    if new == 'lantern':
        return state('lantern', hanging='true' if prop(st, 'attachment') == 'ceiling' else 'false')
    if new == 'lectern':
        return state('lectern', facing='south')
    if new == 'cauldron':
        return state('cauldron')
    return reshape(st, new)
