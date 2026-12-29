#!/usr/bin/env python3
"""Retire des plans les matériaux trop avancés pour le stade du village.

Un bloc de l'End, du Nether, de l'océan ou des profondeurs ne reste que lorsque
le joueur peut déjà l'obtenir en quantité. Les positions déjà bâties gardent le
bloc du niveau précédent, escaliers et dalles compris.
"""
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from audit_materials import check  # noqa: E402
from progress_materials import carry_levels, carry_stages, mairie_required  # noqa: E402
from schematic_io import D, read_nbt, write_nbt  # noqa: E402

# Stade minimal, exprimé comme un niveau de mairie, avant de demander ce matériau.
GATES = (
    (('purpur', 'end_stone', 'end_rod', 'chorus'), 52),
    (('nether', 'blackstone', 'basalt', 'soul_', 'warped', 'crimson', 'shroomlight',
      'glowstone', 'quartz', 'magma'), 28),
    (('prismarine', 'sea_lantern'), 12),
    (('deepslate',), 6),
    (('calcite', 'amethyst'), 8),
    (('obsidian',), 16),
)

STAIR_PROPS = {'facing', 'half', 'shape', 'waterlogged'}
SLAB_PROPS = {'type', 'waterlogged'}


def buildings():
    found = {}
    for path in (D / 'building').glob('*.json'):
        found[path.stem] = json.loads(path.read_text(encoding='utf-8'))
    return found


def level_requires(data, level):
    reqs = []
    for lv in data.get('levels', []):
        if lv.get('level') == level:
            reqs.extend(lv.get('requires') or [])
    for seg in data.get('require_curve', []):
        if seg.get('from', 1) <= level <= seg.get('to', 10**9):
            every = max(1, seg.get('every', 1))
            reqs.append({
                'building': seg['building'],
                'level': seg.get('start', 1) + seg.get('step', 1) * ((level - seg.get('from', 1)) // every),
            })
    unlock = None
    for lv in data.get('levels', []):
        if lv.get('level') == 1:
            unlock = lv.get('unlock') or {}
    if level == 1 and unlock:
        reqs.extend(unlock.get('requires') or [])
        action = unlock.get('action') or {}
        if isinstance(action, dict):
            reqs.extend(action.get('requires') or [])
    for lv in data.get('levels', []):
        if lv.get('level') != level:
            continue
        action = ((lv.get('unlock') or {}).get('action') or {})
        if isinstance(action, dict):
            reqs.extend(action.get('requires') or [])
    return reqs


def effective_stage(building, level, catalog, memo):
    key = (building, level)
    if key in memo:
        return memo[key]
    if building in ('mairie', 'coeur'):
        memo[key] = level
        return level
    data = catalog[building]
    stage = max(1, mairie_required(data, level))
    for req in level_requires(data, level):
        other = req.get('building', '').split(':')[-1]
        if other in catalog:
            stage = max(stage, effective_stage(other, req.get('level', 1), catalog, memo))
    memo[key] = stage
    return stage


def min_stage(name):
    ident = name.split(':', 1)[-1]
    for needles, stage in GATES:
        if any(needle in ident for needle in needles):
            return stage
    return 0


def replacement(name, props):
    ident = name.split(':', 1)[-1]
    kept = dict(props)
    if ident.endswith('_stairs'):
        return 'minecraft:stone_brick_stairs', tuple(sorted((k, v) for k, v in kept.items() if k in STAIR_PROPS))
    if ident.endswith('_slab'):
        return 'minecraft:stone_brick_slab', tuple(sorted((k, v) for k, v in kept.items() if k in SLAB_PROPS))
    if ident.endswith('_wall'):
        return 'minecraft:cobblestone_wall', ()
    if ident in ('shroomlight', 'sea_lantern', 'glowstone'):
        return 'minecraft:lantern', ()
    if ident.endswith('_pillar') or ident == 'purpur_pillar':
        return 'minecraft:stone_bricks', ()
    return 'minecraft:stone_bricks', ()


def contains(pos, region):
    return (region[0] <= pos[0] <= region[3] and region[1] <= pos[1] <= region[4]
            and region[2] <= pos[2] <= region[5])


def owners(building, data):
    """Niveau où chaque position apparaît pour la première fois."""
    owned = {}
    if data.get('stages'):
        previous = {}
        for stage in sorted(data['stages'], key=lambda s: s['from']):
            rel = stage['schematic'].split(':', 1)[1]
            _, blocks = read_nbt(rel)
            count = stage['to'] - stage['from'] + 1
            slices = stage.get('slices') or []
            changed = [p for p, st in blocks.items() if previous.get(p) != st]
            changed += [p for p in previous if p not in blocks]
            owner = {}
            if not slices:
                changed.sort(key=lambda p: (p[1], p[0], p[2]))
                for i, p in enumerate(changed):
                    owner[p] = int(i * count / max(1, len(changed)))
            else:
                for p in changed:
                    found = count - 1
                    for s, regions in enumerate(slices):
                        if any(contains(p, r) for r in regions):
                            found = s
                            break
                    owner[p] = found
            for p in blocks:
                if p not in previous or previous.get(p) != blocks[p]:
                    owned.setdefault((rel, p), stage['from'] + owner.get(p, count - 1))
            previous = blocks
        return owned
    for lv in data.get('levels', []):
        if 'schematic' not in lv:
            continue
        rel = lv['schematic'].split(':', 1)[1]
        _, blocks = read_nbt(rel)
        for p in blocks:
            owned.setdefault((rel, p), lv['level'])
    return owned


def soften(building, data, catalog, memo):
    owned = owners(building, data)
    files = {}
    for (rel, pos), level in owned.items():
        files.setdefault(rel, []).append((level, pos))
    changed_files = 0
    replaced = 0
    for rel, items in files.items():
        size, blocks = read_nbt(rel)
        dirty = False
        for level, pos in items:
            state = blocks.get(pos)
            if not state:
                continue
            name, props = state
            need = min_stage(name)
            if need and effective_stage(building, level, catalog, memo) < need:
                blocks[pos] = replacement(name, props)
                dirty = True
                replaced += 1
        if dirty:
            write_nbt(rel, blocks, size)
            changed_files += 1
    return changed_files, replaced


def main():
    catalog = buildings()
    memo = {}
    files = replaced = 0
    for building, data in sorted(catalog.items()):
        n, r = soften(building, data, catalog, memo)
        files += n
        replaced += r
        carry_levels(building, data)
        carry_stages(building, data)
    # Le report peut ramener un bloc trop tôt depuis un niveau précédent déjà corrigé :
    # une seconde passe ne touche que ce qui reste trop avancé.
    for building, data in sorted(catalog.items()):
        n, r = soften(building, data, catalog, memo)
        files += n
        replaced += r
        carry_levels(building, data)
        carry_stages(building, data)
    print(f'fichiers retouchés {files}, blocs remplacés {replaced}')
    check(D)


if __name__ == '__main__':
    main()
