"""Plans des onze bâtiments de l'extension 1.1.0. Chaque plan renvoie (taille, niveaux, poste)."""
from schematic_io import Build
from generate_levels import hall, lamp, lantern, pillar, roof, spire, stairs, tower
from generate_levels import pal as _pal
from generate_secondary import BARREL, CHEST, F, annex, door, upper


PALETTES = []


def pal(*a, **kw):
    P = _pal(*a, **kw)
    PALETTES.append(P)
    return P


def put(b, x, y, z, it):
    name, props = it if isinstance(it, tuple) else (it, {})
    b.put(x, y, z, name, **props)


def room(b, x0, z0, x1, z1, h, P, wood='oak'):
    hall(b, x0, z0, x1, z1, h, P, 'south')
    door(b, (x0 + x1) // 2, z1, wood)


def furn(b, x0, z0, items):
    for i, it in enumerate(items):
        if it:
            put(b, x0 + i, 1, z0, it)


def table(b, x, z, wood='oak'):
    b.put(x, 1, z, f'{wood}_fence')
    b.put(x, 2, z, f'{wood}_pressure_plate')


def stall(b, x0, z0, color, goods):
    """Un étal de marché ouvert sur l'avant."""
    b.box(x0, 0, z0, x0 + 4, 0, z0 + 3, 'spruce_planks')
    for x in (x0, x0 + 4):
        for z in (z0, z0 + 3):
            b.box(x, 1, z, x, 3, z, 'spruce_fence')
    for x in range(x0, x0 + 5):
        b.box(x, 4, z0, x, 4, z0 + 3, f'{color}_wool' if x % 2 == 0 else 'white_wool')
    for i, g in enumerate(goods):
        put(b, x0 + 1 + i, 1, z0, g)
    b.box(x0 + 1, 1, z0 + 3, x0 + 3, 1, z0 + 3, 'spruce_slab', type='top', waterlogged='false')


def dome(b, cx, cz, y, r, name, cap):
    for k in range(r + 1):
        rr = r - k
        for x in range(cx - rr, cx + rr + 1):
            for z in range(cz - rr, cz + rr + 1):
                if (x - cx) ** 2 + (z - cz) ** 2 <= rr * rr + rr:
                    b.put(x, y + k, z, name)
    b.put(cx, y + r + 1, cz, cap)


def battlements(b, x0, z0, x1, z1, y, name):
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if (x in (x0, x1) or z in (z0, z1)) and (x + z) % 2 == 0:
                b.put(x, y, z, name)


def generic(P, wood, station, back, left, right, h=4, extra=None):
    """Salle principale, puis deux ailes, un parvis et un étage."""
    size = (17, 26, 13)
    b = Build(size)
    out = []
    room(b, 4, 1, 12, 9, h, P, wood)
    st = (8, 1, 2)
    put(b, *st, station)
    for i, it in enumerate(back):
        put(b, (5, 6, 10, 11, 7, 9)[i], 1, 2, it)
    out.append(dict(b.b))
    annex(b, 0, 2, 3, 8, 3, P, left)
    out.append(dict(b.b))
    annex(b, 13, 2, 16, 8, 3, P, right)
    out.append(dict(b.b))
    b.box(4, 0, 10, 12, 0, 12, P['floor'])
    for x in (4, 12):
        lamp(b, x, 12, P, 1)
    if extra:
        extra(b, P)
    out.append(dict(b.b))
    upper(b, 8, 5, P, 3)
    for x in (1, 15):
        b.box(x, 0, 11, x, 1, 11, P['trim'])
        lantern(b, x, 2, 11)
    out.append(dict(b.b))
    return size, out, st


def taverne():
    P = pal('oak_planks', 'spruce_log', 'spruce_planks', 'spruce_planks', 'dark_oak_planks', 'dark_oak_stairs', 'bricks')
    size = (17, 24, 14)
    b = Build(size)
    out = []
    room(b, 3, 1, 13, 9, 4, P, 'spruce')
    st = (8, 1, 3)
    b.put(*st, 'spruce_planks')
    b.box(5, 1, 3, 11, 1, 3, 'spruce_planks')
    furn(b, 4, 2, [BARREL, BARREL, F('smoker'), None, None, None, BARREL, BARREL, BARREL])
    for x in (5, 11):
        table(b, x, 6)
        stairs(b, x - 1, 1, 6, 'oak_stairs', 'west')
        stairs(b, x + 1, 1, 6, 'oak_stairs', 'east')
    out.append(dict(b.b))
    b.box(3, 0, 10, 13, 0, 12, 'spruce_planks')
    for x in (3, 13):
        pillar(b, x, 12, 1, 3, 'spruce_log')
    b.box(3, 4, 10, 13, 4, 12, 'dark_oak_slab', type='bottom', waterlogged='false')
    table(b, 5, 11)
    table(b, 11, 11)
    out.append(dict(b.b))
    annex(b, 0, 2, 2, 8, 3, P, [BARREL, BARREL])
    out.append(dict(b.b))
    annex(b, 14, 2, 16, 8, 3, P, [BARREL, CHEST])
    out.append(dict(b.b))
    upper(b, 8, 5, P, 3)
    b.box(12, 6, 2, 12, 11, 2, 'bricks')
    for x in (1, 15):
        lamp(b, x, 12, P)
    out.append(dict(b.b))
    return size, out, st


def marche():
    P = pal('smooth_sandstone', 'oak_log', 'cut_sandstone', 'smooth_stone', 'bricks', 'brick_stairs', 'gold_block')
    size = (19, 20, 17)
    b = Build(size)
    out = []
    b.box(6, 0, 5, 12, 0, 16, 'smooth_stone')
    room(b, 6, 0, 12, 5, 3, P)
    st = (9, 1, 1)
    b.put(*st, 'chiseled_sandstone')
    furn(b, 7, 1, [BARREL, CHEST, None, CHEST, BARREL])
    stall(b, 0, 6, 'red', ['hay_block', 'pumpkin', BARREL])
    out.append(dict(b.b))
    stall(b, 14, 6, 'blue', [BARREL, 'melon', 'hay_block'])
    out.append(dict(b.b))
    stall(b, 0, 12, 'green', ['white_wool', 'loom', 'blue_wool'])
    out.append(dict(b.b))
    stall(b, 14, 12, 'yellow', ['iron_block', F('stonecutter'), 'waxed_copper_block'])
    out.append(dict(b.b))
    b.ring(8, 9, 10, 11, 1, 1, 'stone_bricks')
    b.put(9, 1, 10, 'sea_lantern')
    b.put(9, 2, 10, 'chiseled_stone_bricks')
    lantern(b, 9, 3, 10)
    upper(b, 9, 3, P, 2)
    out.append(dict(b.b))
    return size, out, st


def caserne():
    P = pal('stone_bricks', 'polished_andesite', 'chiseled_stone_bricks', 'cobblestone', 'deepslate_tiles', 'deepslate_tile_stairs', 'iron_block')
    size = (19, 22, 15)
    b = Build(size)
    out = []
    b.box(3, 0, 1, 15, 0, 8, P['floor'])
    b.ring(3, 1, 15, 8, 1, 4, P['wall'])
    for y in (1, 2):
        del b.b[(9, y, 8)]
    door(b, 9, 8, 'spruce')
    for x in (5, 7, 11, 13):
        b.put(x, 2, 8, 'glass', force=True)
        b.put(x, 2, 1, 'glass', force=True)
    b.box(3, 5, 1, 15, 5, 8, P['trim'])
    battlements(b, 3, 1, 15, 8, 6, P['wall'])
    st = (9, 1, 2)
    b.put(*st, 'fletching_table')
    furn(b, 4, 2, [CHEST, 'smithing_table', BARREL, None, None, None, None, None, BARREL, CHEST, 'target'])
    lantern(b, 9, 1, 5)
    out.append(dict(b.b))
    b.box(3, 0, 9, 15, 0, 14, 'cobblestone')
    for x in (5, 13):
        b.put(x, 1, 12, 'hay_block', axis='y')
        b.put(x, 2, 12, 'target')
    out.append(dict(b.b))
    tower(b, 1, 2, 1, 0, 8, P)
    battlements(b, 0, 1, 2, 3, 10, P['wall'])
    lantern(b, 1, 10, 2)
    out.append(dict(b.b))
    tower(b, 17, 2, 1, 0, 8, P)
    battlements(b, 16, 1, 18, 3, 10, P['wall'])
    lantern(b, 17, 10, 2)
    out.append(dict(b.b))
    tower(b, 9, 4, 2, 6, 11, P)
    spire(b, 9, 4, 2, 13, P)
    for x in (3, 15):
        b.box(x, 1, 14, x, 3, 14, P['post'])
        b.put(x, 4, 14, 'red_wool')
        lantern(b, x, 5, 14)
    out.append(dict(b.b))
    return size, out, st


def alchimiste():
    P = pal('mud_bricks', 'dark_oak_log', 'mossy_stone_bricks', 'dark_oak_planks', 'mossy_cobblestone', 'mossy_cobblestone_stairs',
            'shroomlight', 'lime_stained_glass')
    return generic(P, 'dark_oak', 'cauldron', ['brewing_stand', 'flower_pot', 'flower_pot', BARREL],
                   [BARREL, 'composter', 'moss_block'], ['brewing_stand', 'cauldron', 'bookshelf'])


def serre_des_cendres():
    P = pal('glass', 'spruce_log', 'spruce_planks', 'spruce_planks', 'spruce_planks', 'spruce_stairs', 'shroomlight')
    size = (17, 18, 15)
    b = Build(size)
    out = []

    def house(x0, z0, x1, z1, h):
        b.ring(x0, z0, x1, z1, 0, 0, 'stone_bricks')
        b.ring(x0, z0, x1, z1, 1, h, 'glass')
        for x in (x0, x1):
            for z in (z0, z1):
                b.box(x, 1, z, x, h, z, 'spruce_log', force=True, axis='y')
        mx = (x0 + x1) // 2
        for y in (1, 2):
            del b.b[(mx, y, z1)]
        door(b, mx, z1, 'spruce')
        b.box(mx, 0, z0 + 1, mx, 0, z1 - 1, 'spruce_planks')
        b.box(x0, h + 1, z0, x1, h + 1, z1, 'glass')
        b.ring(x0, z0, x1, z1, h + 1, h + 1, 'spruce_planks', force=True)

    house(4, 1, 12, 11, 4)
    b.box(5, 0, 2, 11, 0, 2, 'spruce_planks')
    st = (8, 1, 2)
    b.put(*st, 'composter', level='0')
    furn(b, 5, 2, ['flower_pot', BARREL, None, None, None, 'hay_block', 'flower_pot'])
    out.append(dict(b.b))
    house(0, 3, 3, 11, 3)
    out.append(dict(b.b))
    house(13, 3, 16, 11, 3)
    out.append(dict(b.b))
    b.box(6, 0, 12, 10, 0, 14, 'stone_bricks')
    for x in (6, 10):
        lamp(b, x, 14, P, 1)
    out.append(dict(b.b))
    for k in range(1, 4):
        b.ring(4 + k, 1 + k, 12 - k, 11 - k, 5 + k, 5 + k, 'glass')
    b.box(8, 8, 5, 8, 8, 7, 'glass')
    b.put(8, 9, 6, 'shroomlight')
    out.append(dict(b.b))
    return size, out, st


def laboratoire():
    P = pal('white_terracotta', 'polished_andesite', 'smooth_stone', 'smooth_stone', 'waxed_cut_copper', 'waxed_cut_copper_stairs',
            'sea_lantern', 'light_blue_stained_glass')
    return generic(P, 'birch', 'crafting_table', ['brewing_stand', 'amethyst_block', F('observer'), 'cauldron'],
                   ['redstone_lamp', 'waxed_copper_block', BARREL], ['bookshelf', 'enchanting_table', 'bookshelf'],
                   extra=lambda b, P: [b.box(x, 0, 11, x, 2, 11, 'waxed_copper_block') for x in (0, 16)])


def verrerie():
    P = pal('bricks', 'polished_blackstone_bricks', 'smooth_stone', 'stone_bricks', 'bricks', 'brick_stairs', 'magma_block', 'orange_stained_glass')
    size, out, st = generic(P, 'spruce', F('blast_furnace'), [F('furnace'), 'glass', 'glass', F('furnace')],
                            ['sandstone', 'glass', BARREL], [F('furnace'), 'amethyst_block', 'glass'])
    b = Build(size, out[2])
    for x in (5, 11):
        b.box(x, 6, 2, x, 13, 2, 'bricks')
        b.put(x, 14, 2, 'magma_block')
    out[2] = dict(b.b)
    for i in (3, 4):
        merged = dict(out[i])
        for k, v in b.b.items():
            merged.setdefault(k, v)
        out[i] = merged
    return size, out, st


def bibliotheque():
    P = pal('dark_oak_planks', 'stripped_dark_oak_log', 'stone_bricks', 'dark_oak_planks', 'deepslate_tiles', 'deepslate_tile_stairs', 'gold_block')

    def shelves(b, P):
        for x in (5, 11):
            b.box(x, 1, 4, x, 2, 7, 'bookshelf')
    return generic(P, 'dark_oak', 'chiseled_bookshelf', ['bookshelf'] * 4, ['bookshelf'] * 5, ['bookshelf'] * 5, h=5, extra=shelves)


def observatoire():
    P = pal('calcite', 'polished_deepslate', 'polished_diorite', 'polished_andesite', 'deepslate_tiles', 'deepslate_tile_stairs', 'sea_lantern',
            'blue_stained_glass')
    size = (17, 30, 15)
    b = Build(size)
    out = []
    room(b, 5, 3, 11, 9, 4, P, 'spruce')
    st = (8, 1, 4)
    b.put(*st, 'cartography_table')
    furn(b, 6, 4, ['bookshelf', None, None, None, 'bookshelf'])
    out.append(dict(b.b))
    y = b.top(8, 6) + 1
    for dx in (-2, 2):
        for dz in (-2, 2):
            t = b.top(8 + dx, 6 + dz)
            if t + 1 < y:
                b.box(8 + dx, t + 1, 6 + dz, 8 + dx, y - 1, 6 + dz, P['trim'])
    b.box(6, y, 4, 10, y, 8, P['trim'])
    tower(b, 8, 6, 2, y + 1, y + 5, P)
    out.append(dict(b.b))
    dome(b, 8, 6, y + 7, 2, 'waxed_oxidized_cut_copper', 'sea_lantern')
    out.append(dict(b.b))
    annex(b, 0, 4, 4, 9, 3, P, ['bookshelf', 'cartography_table', 'bookshelf'])
    annex(b, 12, 4, 16, 9, 3, P, ['bookshelf', BARREL, 'bookshelf'])
    out.append(dict(b.b))
    b.box(5, 0, 10, 11, 0, 14, P['floor'])
    for x, z in ((5, 14), (11, 14), (1, 13), (15, 13)):
        b.box(x, 0, z, x, 2, z, P['post'])
        b.put(x, 3, z, 'sea_lantern')
    b.put(8, 1, 12, 'daylight_detector')
    out.append(dict(b.b))
    return size, out, st


def ecole_des_arcanes():
    P = pal('purple_terracotta', 'purpur_pillar', 'amethyst_block', 'polished_deepslate', 'purpur_block', 'purpur_stairs', 'sea_lantern',
            'magenta_stained_glass')
    P['trim'] = 'polished_deepslate'
    size = (19, 30, 15)
    b = Build(size)
    out = []
    room(b, 5, 2, 13, 10, 5, P, 'dark_oak')
    st = (9, 1, 3)
    b.put(*st, 'enchanting_table')
    furn(b, 6, 3, ['bookshelf', 'bookshelf', None, None, None, 'bookshelf', 'bookshelf'])
    for x in (6, 12):
        b.box(x, 1, 5, x, 2, 8, 'bookshelf')
    out.append(dict(b.b))
    tower(b, 2, 4, 2, 0, 10, P)
    spire(b, 2, 4, 2, 12, P)
    out.append(dict(b.b))
    tower(b, 16, 4, 2, 0, 10, P)
    spire(b, 16, 4, 2, 12, P)
    out.append(dict(b.b))
    b.box(5, 0, 11, 13, 0, 14, P['floor'])
    for x in (5, 13):
        b.box(x, 1, 13, x, 3, 13, 'purpur_pillar', axis='y')
        b.put(x, 4, 13, 'amethyst_block')
    out.append(dict(b.b))
    upper(b, 9, 6, P, 5)
    for x in (2, 16):
        b.box(x, 0, 11, x, 1, 11, P['trim'])
        b.put(x, 2, 11, 'sea_lantern')
    out.append(dict(b.b))
    return size, out, st


def sanctuaire_des_fragments():
    P = pal('smooth_quartz', 'quartz_pillar', 'chiseled_quartz_block', 'polished_andesite', 'smooth_quartz', 'smooth_quartz_stairs', 'sea_lantern',
            'purple_stained_glass')
    size = (17, 24, 17)
    b = Build(size)
    out = []
    b.box(4, 0, 4, 12, 0, 12, P['floor'])
    for x, z in ((4, 4), (12, 4), (4, 12), (12, 12), (8, 4), (4, 8), (12, 8)):
        pillar(b, x, z, 1, 5, 'quartz_pillar')
    b.box(4, 6, 4, 12, 6, 12, P['trim'])
    st = (8, 1, 8)
    b.put(*st, 'amethyst_block')
    b.put(8, 2, 8, 'sea_lantern')
    out.append(dict(b.b))
    colors = ['white', 'orange', 'magenta', 'light_blue', 'yellow', 'lime', 'pink', 'gray',
              'light_gray', 'cyan', 'purple', 'blue', 'brown', 'green', 'red', 'black']
    spots = [(5, 5), (6, 5), (7, 5), (9, 5), (10, 5), (11, 5), (5, 6), (11, 6), (5, 7), (11, 7), (5, 9), (11, 9), (5, 10), (11, 10), (5, 11), (11, 11)]
    for (x, z), c in zip(spots[:8], colors):
        b.put(x, 1, z, 'quartz_block')
        b.put(x, 2, z, f'{c}_stained_glass')
    out.append(dict(b.b))
    for (x, z), c in zip(spots[8:], colors[8:]):
        b.put(x, 1, z, 'quartz_block')
        b.put(x, 2, z, f'{c}_stained_glass')
    out.append(dict(b.b))
    roof(b, 4, 4, 12, 12, 7, P['stair'], P['roof'], P['cap'])
    b.box(7, 0, 13, 9, 0, 16, P['floor'])
    out.append(dict(b.b))
    for x, z in ((1, 1), (15, 1), (1, 15), (15, 15)):
        tower(b, x, z, 1, 0, 6, P)
        spire(b, x, z, 1, 8, P)
    out.append(dict(b.b))
    return size, out, st


PLANS = {f.__name__: f for f in (taverne, marche, caserne, alchimiste, serre_des_cendres, laboratoire, verrerie, bibliotheque,
                                 observatoire, ecole_des_arcanes, sanctuaire_des_fragments)}
