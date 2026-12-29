#!/usr/bin/env python3
"""Rend progressifs les matériaux et les coûts de validation des bâtiments.

Les schémas d'avant la 1.4.0 fournissent la palette d'origine. Les blocs de biome
ne reviennent que sur les parties ajoutées à un stade où le joueur peut déjà les
récolter, en quantité croissante. Un niveau suivant ne coûte pas moins que le précédent.
"""
import gzip
import json
import struct
import subprocess
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from biome_blocks import BIOMES  # noqa: E402
from schematic_io import D, dump, read_nbt, write_nbt  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent
BASE = '966aa41'
NS = 'terres_brisees'

REPLACE = {
    'minecraft:stone_bricks', 'minecraft:cobblestone', 'minecraft:oak_planks', 'minecraft:spruce_planks',
    'minecraft:dark_oak_planks', 'minecraft:birch_planks', 'minecraft:bricks', 'minecraft:stone',
    'minecraft:andesite', 'minecraft:diorite', 'minecraft:granite', 'minecraft:mossy_cobblestone',
    'minecraft:sandstone', 'minecraft:smooth_stone', 'minecraft:deepslate_bricks', 'minecraft:nether_bricks',
    'minecraft:quartz_block', 'minecraft:purpur_block', 'minecraft:blackstone', 'minecraft:polished_blackstone',
    'minecraft:mud_bricks', 'minecraft:prismarine', 'minecraft:prismarine_bricks',
    'minecraft:polished_andesite', 'minecraft:chiseled_stone_bricks',
}

# Stade à partir duquel le bloc peut être demandé. Le stade est le niveau de la
# mairie, ou le niveau du bâtiment lui-même pour la mairie et le Cœur.
UNLOCK = {}
for i, biome in enumerate((
    'jungle_primordiale', 'prairies_vives', 'bois_d_automne', 'vallee_arcanique',
    'dunes_dorees', 'jardins_de_petales', 'landes_de_pierre', 'foret_azur',
    'toundra_gelee', 'foret_blafarde', 'marais_turquoise', 'terres_ecarlates',
)):
    UNLOCK[biome] = 4 + i
UNLOCK['bois_des_lanternes'] = 16
UNLOCK['braises_orange'] = 28
UNLOCK['marais_de_soufre'] = 32
UNLOCK['sanctuaire_celeste'] = 42
UNLOCK['prairies_celestes'] = 45
UNLOCK['vergers_dores'] = 48
UNLOCK['jardins_violets'] = 52
UNLOCK['iles_d_echo'] = 56
UNLOCK['abime_noir'] = 62
UNLOCK['galeries_de_cendre'] = 66
UNLOCK['fosses_ardentes'] = 70
UNLOCK['puits_d_encre'] = 74
UNLOCK['nuees_d_argent'] = 78
# La pierre de fracture se forge dès la mairie 90 (tools/generate_deblocages.py).
UNLOCK['arene_fracture'] = 90

CATALOG = []
for entry in BIOMES:
    CATALOG.append((entry['biome'], entry['raw'], entry['built'], entry['dim']))
CATALOG += [
    ('bois_des_lanternes', 'bois_lanterne', 'planche_lanterne', 'overworld'),
    ('marais_de_soufre', 'soufre_marais', 'brique_soufre', 'nether'),
    ('iles_d_echo', 'pierre_echo', 'brique_echo', 'end'),
    ('nuees_d_argent', 'marbre_nuee', 'brique_nuee', 'paradise'),
    ('puits_d_encre', 'encre_puits', 'brique_encre', 'hells'),
    ('arene_fracture', 'pierre_fracture', 'brique_fracture', 'arena'),
]
BIOME_IDS = {f'{NS}:{raw}' for _, raw, _, _ in CATALOG} | {f'{NS}:{built}' for _, _, built, _ in CATALOG}

STANDIN = {}
for biome, raw, built, dim in CATALOG:
    if raw in ('terre_primordiale', 'motte_vive', 'terre_petales', 'vase_turquoise', 'cendre_tassee', 'terre_verger'):
        STANDIN[f'{NS}:{raw}'] = 'minecraft:dirt'
    elif raw in ('ecorce_automne', 'bois_lanterne'):
        STANDIN[f'{NS}:{raw}'] = 'minecraft:oak_log'
    elif raw in ('gres_dore',):
        STANDIN[f'{NS}:{raw}'] = 'minecraft:sandstone'
    elif dim == 'nether':
        STANDIN[f'{NS}:{raw}'] = 'minecraft:netherrack'
    elif dim == 'end':
        STANDIN[f'{NS}:{raw}'] = 'minecraft:end_stone'
    elif dim == 'paradise':
        STANDIN[f'{NS}:{raw}'] = 'minecraft:calcite'
    elif dim == 'hells':
        STANDIN[f'{NS}:{raw}'] = 'minecraft:deepslate'
    else:
        STANDIN[f'{NS}:{raw}'] = 'minecraft:stone'
    if built in ('planche_automne', 'planche_lanterne'):
        STANDIN[f'{NS}:{built}'] = 'minecraft:oak_planks'
    elif dim == 'nether':
        STANDIN[f'{NS}:{built}'] = 'minecraft:nether_bricks'
    elif dim == 'end':
        STANDIN[f'{NS}:{built}'] = 'minecraft:purpur_block'
    elif dim == 'hells':
        STANDIN[f'{NS}:{built}'] = 'minecraft:deepslate_bricks'
    else:
        STANDIN[f'{NS}:{built}'] = 'minecraft:stone_bricks'


def git_nbt(rel):
    path = f'src/main/resources/data/terres_brisees/structure/{rel}.nbt'
    try:
        raw = subprocess.check_output(['git', '-C', str(ROOT), 'show', f'{BASE}:{path}'], stderr=subprocess.DEVNULL)
    except subprocess.CalledProcessError:
        return None
    tmp = Path('/tmp/tb-base.nbt')
    tmp.write_bytes(raw)
    # read_nbt only reads the structure folder; decode here.
    return decode(raw)


def decode(raw):
    b = gzip.decompress(raw)
    pos = [0]

    def take(n):
        v = b[pos[0]:pos[0] + n]
        pos[0] += n
        return v

    def num(fmt):
        return struct.unpack(fmt, take(struct.calcsize(fmt)))[0]

    def string():
        return take(num('>H')).decode()

    def payload(t):
        if t == 1:
            return num('>b')
        if t == 2:
            return num('>h')
        if t == 3:
            return num('>i')
        if t == 4:
            return num('>q')
        if t == 5:
            return num('>f')
        if t == 6:
            return num('>d')
        if t == 8:
            return string()
        if t == 9:
            et, n = num('>b'), num('>i')
            return [payload(et) for _ in range(n)]
        if t == 10:
            out = {}
            while True:
                ct = num('>b')
                if ct == 0:
                    return out
                k = string()
                out[k] = payload(ct)
        raise ValueError(t)

    num('>b')
    string()
    root = payload(10)
    pal = [(p['Name'], tuple(sorted(p.get('Properties', {}).items()))) for p in root['palette']]
    return tuple(root['size']), {tuple(e['pos']): pal[e['state']] for e in root['blocks']}


def stations():
    found = {}
    folder = D / 'workshop'
    if not folder.exists():
        return found
    for path in folder.glob('*.json'):
        data = json.loads(path.read_text(encoding='utf-8'))
        station = data.get('station')
        building = data.get('building', '').split(':')[-1]
        if station and building:
            found.setdefault(building, set()).add(tuple(station))
    return found


def restore(rel, blocks):
    old = git_nbt(rel)
    old_blocks = old[1] if old else {}
    out = {}
    for pos, (name, props) in blocks.items():
        if name not in BIOME_IDS:
            out[pos] = (name, props)
            continue
        prev = old_blocks.get(pos)
        if prev and prev[0] not in BIOME_IDS:
            out[pos] = prev
        else:
            out[pos] = (STANDIN.get(name, 'minecraft:stone_bricks'), ())
    return out


def contains(pos, region):
    return (region[0] <= pos[0] <= region[3] and region[1] <= pos[1] <= region[4]
            and region[2] <= pos[2] <= region[5])


def first_levels(building):
    """Niveau auquel chaque position du schéma apparaît pour la première fois."""
    data = json.loads((D / 'building' / f'{building}.json').read_text(encoding='utf-8'))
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
        return owned, data
    for lv in data.get('levels', []):
        if 'schematic' not in lv:
            continue
        rel = lv['schematic'].split(':', 1)[1]
        _, blocks = read_nbt(rel)
        for p in blocks:
            owned.setdefault((rel, p), lv['level'])
    return owned, data


def mairie_required(data, level):
    best = 0
    for seg in data.get('require_curve', []):
        if seg.get('building') != 'terres_brisees:mairie':
            continue
        if seg.get('from', 1) <= level <= seg.get('to', 10**9):
            every = max(1, seg.get('every', 1))
            best = max(best, seg.get('start', 1) + seg.get('step', 1) * ((level - seg.get('from', 1)) // every))
    for lv in data.get('levels', []):
        if lv.get('level') != level:
            continue
        for req in lv.get('requires', []):
            if req.get('building') == 'terres_brisees:mairie':
                best = max(best, req.get('level', 0))
    return best


def stage_for(building, data, level):
    if building in ('mairie', 'coeur'):
        return level
    req = mairie_required(data, level)
    return max(req, 1)


UNSOURCED = set()


def allowed(stage):
    return [item for item in CATALOG if UNLOCK[item[0]] <= stage and item[1] not in UNSOURCED and item[2] not in UNSOURCED]


def want_count(stage):
    if stage < 4:
        return 0
    # Quelques blocs au début, puis un peu plus à chaque palier.
    return min(180, 4 + (stage - 4) * 2)


def paint(building, data, owned, banned, used):
    files = {}
    for (rel, pos), level in owned.items():
        files.setdefault(rel, []).append((level, pos))
    # Positions déjà peintes, pour qu'une étape suivante ne réécrive pas le niveau précédent.
    painted = {}
    for rel in sorted(files, key=lambda r: min(lv for lv, _ in files[r])):
        size, blocks = read_nbt(rel)
        blocks = restore(rel, blocks)
        stage_level = min(lv for lv, _ in files[rel])
        # Pour un fichier d'étape, le stade retenu est celui du premier niveau qui montre chaque position.
        candidates = []
        for level, pos in files[rel]:
            name, props = blocks.get(pos, ('', ()))
            if pos in banned or props or name not in REPLACE:
                continue
            if pos in painted.get(rel, {}):
                continue
            candidates.append((level, pos))
        candidates.sort()
        # Compte déjà présent si une étape précédente a peint des positions conservées.
        present = sum(1 for name, _ in blocks.values() if name in BIOME_IDS)
        for level, pos in candidates:
            stage = stage_for(building, data, level)
            pool = allowed(stage)
            if not pool or present >= want_count(stage):
                continue
            # Un bloc sur trois parmi les positions éligibles, pour garder la palette lisible.
            if (pos[0] * 3 + pos[1] * 5 + pos[2] * 7 + level) % 3 != 0:
                continue
            biome, raw, built, _ = pool[(pos[0] + pos[2] + level) % len(pool)]
            # La matière brute arrive un palier après le bloc taillé, et moins souvent.
            raw_ok = stage >= UNLOCK[biome] + 2 and (pos[0] + pos[1] + pos[2]) % 5 == 0
            ident = raw if raw_ok else built
            blocks[pos] = (f'{NS}:{ident}', ())
            painted.setdefault(rel, {})[pos] = ident
            used[ident] = used.get(ident, 0) + 1
            present += 1
        write_nbt(rel, blocks, size)
    return painted


def carry_stages(building, data):
    """Une étape garde le bloc de l'étape précédente quand la position ne change pas de rôle."""
    if not data.get('stages'):
        return
    stages = sorted(data['stages'], key=lambda s: s['from'])
    prev_rel = None
    prev = None
    for stage in stages:
        rel = stage['schematic'].split(':', 1)[1]
        size, blocks = read_nbt(rel)
        if prev is not None:
            changed = False
            for pos, state in list(blocks.items()):
                old = prev.get(pos)
                if old and old != state:
                    # La position était déjà bâtie : le niveau suivant ajoute, il ne remplace pas.
                    # Les escaliers et les dalles ont des propriétés : elles suivent le bloc conservé.
                    blocks[pos] = old
                    changed = True
            if changed:
                write_nbt(rel, blocks, size)
                _, blocks = read_nbt(rel)
        prev = blocks
        prev_rel = rel
    return prev_rel


def carry_levels(building, data):
    levels = [lv for lv in data.get('levels', []) if 'schematic' in lv]
    levels.sort(key=lambda lv: lv['level'])
    prev = None
    for lv in levels:
        rel = lv['schematic'].split(':', 1)[1]
        size, blocks = read_nbt(rel)
        if prev is not None:
            changed = False
            for pos, state in list(blocks.items()):
                old = prev.get(pos)
                if old and old != state:
                    # Garde le bloc déjà demandé, pour que le niveau suivant ajoute sans retirer.
                    blocks[pos] = old
                    changed = True
            if changed:
                write_nbt(rel, blocks, size)
                _, blocks = read_nbt(rel)
        prev = blocks


def ensure_used(used):
    missing = [ident for _, raw, built, _ in CATALOG for ident in (raw, built)
               if used.get(ident, 0) == 0 and ident not in UNSOURCED]
    if not missing:
        return
    # Place les blocs encore absents sur la dernière étape de la mairie, déjà au stade final.
    rel = 'mairie/etape_10'
    size, blocks = read_nbt(rel)
    spots = [pos for pos, (name, props) in sorted(blocks.items(), key=lambda kv: (kv[0][1], kv[0][0], kv[0][2]))
             if name in REPLACE and not props]
    for ident, pos in zip(missing, spots):
        blocks[pos] = (f'{NS}:{ident}', ())
        used[ident] = used.get(ident, 0) + 1
    write_nbt(rel, blocks, size)
    missing = [ident for _, raw, built, _ in CATALOG for ident in (raw, built)
               if used.get(ident, 0) == 0 and ident not in UNSOURCED]
    if missing:
        raise SystemExit('blocs encore absents : ' + ', '.join(missing))


def curve_at(seg, level):
    n = level - seg['from']
    v = (seg.get('base', 0) + seg.get('per_level', 0) * n) * (seg.get('growth', 1) ** n)
    return int(max(0, min(seg.get('max', 10**9), round(v))))


def resolved_cost(data, level, curves, costs):
    cost = {}
    if data.get('cost_curve'):
        cid = data['cost_curve'].split(':', 1)[1]
        for seg in curves[cid]:
            if seg['from'] <= level <= seg.get('to', 10**9):
                c = curve_at(seg, level)
                if c:
                    cost[seg['item']] = cost.get(seg['item'], 0) + c
    for lv in data.get('levels', []):
        if lv.get('level') != level or 'cost' not in lv:
            continue
        raw = lv['cost']
        if isinstance(raw, str):
            raw = costs[raw.split(':', 1)[1]]
        cost = {c['item']: c['count'] for c in raw}
    return cost


def raise_costs():
    curves = {}
    for path in (D / 'cost_curve').glob('*.json'):
        curves[path.stem] = json.loads(path.read_text(encoding='utf-8'))['segments']
    costs = {}
    for path in (D / 'cost').glob('*.json'):
        data = json.loads(path.read_text(encoding='utf-8'))
        if 'items' in data:
            costs[path.stem] = data['items']
    for path in sorted((D / 'building').glob('*.json')):
        data = json.loads(path.read_text(encoding='utf-8'))
        levels = sorted({lv['level'] for lv in data.get('levels', [])} | set(range(1, data.get('max_level', 1) + 1)))
        if data.get('stages'):
            levels = list(range(1, data.get('max_level', 1) + 1))
        elif data.get('levels'):
            levels = [lv['level'] for lv in data['levels']]
        prev = {}
        overrides = {lv['level']: lv for lv in data.get('levels', [])}
        changed = False
        for level in levels:
            cost = resolved_cost(data, level, curves, costs)
            raised = dict(cost)
            for item, count in prev.items():
                if item.endswith('plan_ancien') or item.endswith('sceau_donjon') or item.endswith('cle_architecte'):
                    continue
                if raised.get(item, 0) < count:
                    raised[item] = count
            # Un palier suivant demande au moins un lingot de plus quand le coût est métallique.
            metals = [i for i in raised if i.endswith('_ingot')]
            if prev and metals and sum(raised.get(i, 0) for i in metals) <= sum(prev.get(i, 0) for i in metals if i in prev):
                metals.sort()
                raised[metals[0]] = raised.get(metals[0], 0) + 2
            if raised != cost or (level in overrides and 'cost' in overrides[level] and raised != cost):
                if raised != cost:
                    lv = overrides.get(level)
                    if lv is None:
                        lv = {'level': level}
                        data.setdefault('levels', []).append(lv)
                        overrides[level] = lv
                    lv['cost'] = [{'item': i, 'count': n} for i, n in raised.items()]
                    changed = True
            prev = {i: n for i, n in raised.items()
                    if not i.endswith(('plan_ancien', 'sceau_donjon', 'cle_architecte'))}
        if changed:
            data['levels'] = sorted(data.get('levels', []), key=lambda lv: lv['level'])
            path.write_text(dump(data), encoding='utf-8')
            print('coûts relevés', path.stem)


def main():
    from audit_materials import Audit, check
    if '--check' in sys.argv:
        check(D)
        print('Audit des matériaux : tous les matériaux sont obtenables à temps.')
        return
    audit = Audit(D)
    audit.read_sources()
    UNSOURCED.update(i.split(':', 1)[1] for i in audit.unsourced(BIOME_IDS))
    if UNSOURCED:
        print('blocs sans source en survie, écartés des plans :', ', '.join(sorted(UNSOURCED)))
    posts = stations()
    used = {}
    for path in sorted((D / 'building').glob('*.json')):
        building = path.stem
        owned, data = first_levels(building)
        # Les fichiers ont pu être réécrits : relire les niveaux après restauration fichier par fichier.
        paint(building, data, owned, posts.get(building, set()), used)
        carry_levels(building, data)
        carry_stages(building, data)
    # carry peut avoir retiré des blocs de biome posés trop tôt sur une position héritée.
    used = {}
    for path in (D / 'structure').rglob('*.nbt'):
        rel = str(path.relative_to(D / 'structure').with_suffix(''))
        if rel.split('/')[0] in ('donjon', 'secret_room') or rel == 'arene_finale':
            continue
        _, blocks = read_nbt(rel)
        for name, _ in blocks.values():
            if name.startswith(NS + ':'):
                ident = name.split(':', 1)[1]
                if any(ident in (raw, built) for _, raw, built, _ in CATALOG):
                    used[ident] = used.get(ident, 0) + 1
    ensure_used(used)
    raise_costs()
    print('blocs de biome encore présents :', sum(used.values()))
    check(D)


if __name__ == '__main__':
    main()
