"""Niveaux 6 à 20 des bâtiments secondaires : tourelles, galerie haute et tour de couronnement."""
from schematic_io import Build
from generate_levels import lantern, pillar, roof, spire, tower

MAX = 20


def heights(b):
    top = {}
    for x, y, z in b.b:
        top[(x, z)] = max(top.get((x, z), -1), y)
    return top


def platform(b, cx, cz, r, P):
    top = heights(b)
    cells = [(cx + dx, cz + dz) for dx in range(-r, r + 1) for dz in range(-r, r + 1)]
    y = max(top.get(c, -1) for c in cells) + 1
    for dx in (-r, r):
        for dz in (-r, r):
            t = top.get((cx + dx, cz + dz), -1)
            if t + 1 < y:
                pillar(b, cx + dx, cz + dz, t + 1, y - 1, P['post'])
    b.box(cx - r, y, cz - r, cx + r, y, cz + r, P['trim'])
    return y


def storey(b, cx, cz, r, y0, h, P, open_=False):
    tower(b, cx, cz, r, y0, y0 + h - 1, P, open_)
    lantern(b, cx, y0, cz)
    return y0 + h


def extend(base, size, P, left, right, center):
    """Ajoute quinze niveaux au-dessus du plan du niveau 5. Renvoie (taille, niveaux)."""
    w, _, d = size
    b = Build((w, 80, d), base)
    out = []

    def snap():
        out.append(dict(b.b))

    # 6-10 : deux tourelles latérales.
    lx, lz = left
    rx, rz = right
    ly = platform(b, lx, lz, 1, P); snap()
    ly = storey(b, lx, lz, 1, ly + 1, 3, P); snap()
    ry = platform(b, rx, rz, 1, P); snap()
    ry = storey(b, rx, rz, 1, ry + 1, 3, P); snap()
    spire(b, lx, lz, 1, ly + 1, P); spire(b, rx, rz, 1, ry + 1, P); snap()

    # 11-15 : galerie haute sur le toit principal.
    cx, cz = center
    y = platform(b, cx, cz, 2, P); snap()
    for dx in (-2, 2):
        for dz in (-2, 2):
            pillar(b, cx + dx, cz + dz, y + 1, y + 3, P['post'])
    snap()
    b.ring(cx - 2, cz - 2, cx + 2, cz + 2, y + 1, y + 1, P['wall']); snap()
    b.ring(cx - 2, cz - 2, cx + 2, cz + 2, y + 2, y + 3, P['glass']); snap()
    b.box(cx - 2, y + 4, cz - 2, cx + 2, y + 4, cz + 2, P['trim'])
    lantern(b, cx, y + 1, cz); snap()

    # 16-20 : tour de couronnement.
    y += 5
    y = storey(b, cx, cz, 1, y, 2, P); snap()
    y = storey(b, cx, cz, 1, y + 1, 2, P, True); snap()
    for dx in (-2, 2):
        for dz in (-2, 2):
            lantern(b, cx + dx, y - 5, cz + dz)
    snap()
    spire(b, cx, cz, 1, y + 1, P); snap()
    t = b.top(cx, cz)
    b.put(cx, t + 1, cz, 'gold_block')
    b.put(cx, t + 2, cz, 'sea_lantern')
    snap()
    assert len(out) == 15
    for a, c in zip([base] + out, out):
        assert len(c) > len(a)
    h = max(yy for _, yy, _ in out[-1]) + 1
    return (w, max(h, size[1]), d), out


def cost(n):
    """Coût des niveaux 6 à 20."""
    k = n - 5
    items = [('iron_ingot', 16 + 2 * k), ('gold_ingot', 4 + k), ('diamond', 1 + k // 5)]
    if n % 5 == 0:
        items = [('iron_ingot', 32 + 2 * k), ('gold_ingot', 12 + k), ('diamond', 2 + n // 5 - 1)]
    if n == 20:
        items.append(('netherite_scrap', 1))
    return [{'item': f'minecraft:{i}', 'count': c} for i, c in items]


def spread(start, first, n, end=100):
    """Prérequis de mairie du niveau n, réparti entre start au niveau first et end au niveau 20."""
    return min(end, round(start + (end - start) * (n - first) / (MAX - first)))
