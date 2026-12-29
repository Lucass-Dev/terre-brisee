#!/usr/bin/env python3
"""Vérifie que chaque matériau demandé par un bâtiment a une source en survie, disponible à temps.

L'audit lit les données du mod : génération reliée à un biome présent dans une
dimension accessible, butin du bloc cassé, recettes, ateliers, trouvailles,
boss, coffres et créatures. Il joue ensuite la progression d'un monde neuf :
un niveau n'est franchi que si ses prérequis sont remplis et si tous ses
matériaux sont déjà obtenables. Un bloc sans source, ou dont la seule source
dépend du niveau qui le demande, fait échouer l'audit (code de sortie 1).

Usage : python3 tools/audit_materials.py [--data DOSSIER] [--verbose]
"""
import argparse
import json
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import schematic_io  # noqa: E402
from schematic_io import D, NS  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent
WILDLIFE = ROOT / 'src/main/java/fr/terresbrisees/wildlife/Wildlife.java'

VANILLA_DIMENSIONS = ('minecraft:overworld', 'minecraft:the_nether', 'minecraft:the_end')
IGNORED = {'minecraft:air', 'minecraft:cave_air', 'minecraft:void_air', 'minecraft:structure_void',
           'minecraft:structure_block', 'minecraft:jigsaw'}
# Blocs et objets vanilla qu'un joueur en survie ne peut pas obtenir.
CREATIVE_ONLY = {'minecraft:' + n for n in (
    'bedrock', 'barrier', 'command_block', 'chain_command_block', 'repeating_command_block', 'end_portal_frame',
    'end_portal', 'end_gateway', 'nether_portal', 'spawner', 'trial_spawner', 'vault', 'reinforced_deepslate',
    'budding_amethyst', 'light', 'petrified_oak_slab', 'infested_stone', 'infested_cobblestone',
    'infested_stone_bricks', 'infested_mossy_stone_bricks', 'infested_cracked_stone_bricks',
    'infested_chiseled_stone_bricks', 'infested_deepslate', 'farmland', 'dirt_path', 'frosted_ice',
    'chorus_plant', 'suspicious_sand', 'suspicious_gravel', 'test_block', 'test_instance_block',
    'player_head', 'command_block_minecart', 'debug_stick', 'knowledge_book', 'structure_block', 'jigsaw',
    'structure_void')}


def placed_with(block):
    """Bloc que le joueur pose réellement dans un plan détaillé (voir Schematic.item)."""
    if block in ('minecraft:farmland', 'minecraft:dirt_path', 'minecraft:grass_block', 'minecraft:podzol', 'minecraft:mycelium'):
        return 'minecraft:dirt'
    if block.startswith('minecraft:potted_'):
        return 'minecraft:flower_pot'
    if block.endswith('_cauldron'):
        return 'minecraft:cauldron'
    return block


def path_of(ident):
    return ident.split(':', 1)[-1]


def custom(ident):
    return ident.startswith(NS + ':')


def walk(node):
    if isinstance(node, dict):
        yield node
        for v in node.values():
            yield from walk(v)
    elif isinstance(node, list):
        for v in node:
            yield from walk(v)


def as_list(v):
    if v is None:
        return []
    return v if isinstance(v, list) else [v]


def reqs(v):
    return [(path_of(r['building']), int(r.get('level', 1))) for r in as_list(v)]


class Source:
    """Une façon d'obtenir `outputs` si `gates` sont remplis et si chaque groupe d'entrées a une option disponible."""

    def __init__(self, label, outputs, gates=(), inputs=()):
        self.label = label
        self.outputs = [o for o in outputs if custom(o)]
        self.gates = list(gates)
        self.inputs = [tuple(i) if isinstance(i, (list, tuple)) else (i,) for i in inputs]


class Audit:
    def __init__(self, data=D):
        self.data = Path(data)
        self.cache = {}
        self.sources = []
        self.table_gates = {}
        self.dim_gates = {d: [] for d in VANILLA_DIMENSIONS}
        self.biome_dim = {}
        self.levels = {}
        self.quests = {}

    # ------------------------------------------------------------ lecture

    def load(self, rel):
        path = self.data / f'{rel}.json'
        return json.loads(path.read_text(encoding='utf-8')) if path.exists() else None

    def folder(self, rel):
        base = self.data / rel
        return {f'{NS}:{p.relative_to(base).with_suffix("").as_posix()}': json.loads(p.read_text(encoding='utf-8'))
                for p in sorted(base.rglob('*.json'))}

    def schematic(self, ident, offset=(0, 0, 0)):
        key = (ident, tuple(offset))
        if key not in self.cache:
            saved = schematic_io.D
            schematic_io.D = self.data
            try:
                _, blocks = schematic_io.read_nbt(path_of(ident))
            finally:
                schematic_io.D = saved
            ox, oy, oz = offset
            self.cache[key] = {(x + ox, y + oy, z + oz): st for (x, y, z), st in blocks.items() if st[0] not in IGNORED}
        return self.cache[key]

    def tag(self, kind, ident):
        if not ident.startswith('#'):
            return [ident]
        ns, _, name = ident[1:].partition(':')
        path = self.data.parent / ns / 'tags' / kind / f'{name}.json'
        if not path.exists():
            return [] if ns == NS else [ident]
        out = []
        for v in json.loads(path.read_text(encoding='utf-8')).get('values', []):
            out += self.tag(kind, v['id'] if isinstance(v, dict) else v)
        return out

    def loot(self, table, seen=()):
        if table in seen or not custom(table):
            return []
        out = []
        for node in walk(self.load(f'loot_table/{path_of(table)}') or {}):
            kind = node.get('type')
            if kind == 'minecraft:item':
                out.append(node['name'])
            elif kind == 'minecraft:loot_table' and isinstance(node.get('value'), str):
                out += self.loot(node['value'], (*seen, table))
            elif kind == 'minecraft:tag':
                out += self.tag('item', '#' + node['name'].lstrip('#'))
        return out

    def add(self, label, outputs, gates=(), inputs=()):
        s = Source(label, outputs, gates, inputs)
        if s.outputs:
            self.sources.append(s)

    # ------------------------------------------------------------ progression

    def read_buildings(self):
        curves = {k: v['segments'] for k, v in self.folder('cost_curve').items()}
        costs = {k: v.get('items', []) for k, v in self.folder('cost').items()}
        self.openers = {}
        for ident, data in self.folder('building').items():
            b = path_of(ident)
            plans = {}
            previous = {}
            for st in sorted(data.get('stages', []), key=lambda s: s['from']):
                if 'schematic' not in st:
                    continue
                off = st.get('offset', (0, 0, 0))
                full = self.schematic(st['schematic'], off)
                count = st['to'] - st['from'] + 1
                slices = [[(r[0] + off[0], r[1] + off[1], r[2] + off[2], r[3] + off[0], r[4] + off[1], r[5] + off[2])
                           for r in sl] for sl in st.get('slices', [])]
                changed = [p for p, s in full.items() if previous.get(p) != s] + [p for p in previous if p not in full]
                owner = {}
                if not slices:
                    changed.sort(key=lambda p: (p[1], p[0], p[2]))
                    owner = {p: i * count // len(changed) for i, p in enumerate(changed)}
                else:
                    for x, y, z in changed:
                        owner[(x, y, z)] = next((i for i, sl in enumerate(slices)
                                                 if any(r[0] <= x <= r[3] and r[1] <= y <= r[4] and r[2] <= z <= r[5]
                                                        for r in sl)), count - 1)
                for i in range(count):
                    plans[st['from'] + i] = {full[p][0] for p, o in owner.items() if o == i and p in full}
                previous = full
            over = {lv['level']: lv for lv in data.get('levels', [])}
            for n, lv in over.items():
                if 'schematic' in lv:
                    plans[n] = {s[0] for s in self.schematic(lv['schematic'], lv.get('offset', (0, 0, 0))).values()}
            design = self.load(f'design/{b}')
            if design:
                # Les plans détaillés remplacent les anciens ; chaque fichier ne contient que les ajouts du niveau.
                plans = {lv['level']: {placed_with(s[0]) for s in self.schematic(lv['schematic']).values()}
                         for lv in design['levels']}
            last = None
            for n in sorted(plans):
                lv = over.get(n, {})
                need = {}
                for seg in data.get('require_curve', []):
                    start = seg.get('from', 1)
                    if start <= n <= seg.get('to', 10**9):
                        r = min(seg.get('max', 10**9), seg.get('start', 1) + seg.get('step', 1) * ((n - start) // seg.get('every', 1)))
                        if r > 0:
                            need[path_of(seg['building'])] = r
                need.update(reqs(lv.get('requires')))
                gates = list(need.items())
                if last is not None:
                    gates.append((b, last))
                unlock = lv.get('unlock', data.get('level_unlock', {}))
                gates += reqs(unlock.get('requires'))
                items = set(plans[n])
                if 'item' in unlock:
                    items.add(unlock['item'])
                if 'cost' in lv:
                    c = lv['cost']
                    items |= {e['item'] for e in (costs[c] if isinstance(c, str) else c)}
                else:
                    items |= {seg['item'] for seg in curves.get(data.get('cost_curve'), [])
                              if seg['from'] <= n <= seg.get('to', 10**9)}
                if 'all_shards' in lv:
                    items |= {f'{NS}:eclat_{s["color"]}' for s in self.shards.values()}
                if 'opens_quest' in lv:
                    self.openers[lv['opens_quest']] = (b, n)
                if data.get('opens_quest_pattern'):
                    self.openers.setdefault(data['opens_quest_pattern'].replace('{level}', str(n)), (b, n))
                self.levels[(b, n)] = (gates, items, unlock.get('type') == 'quest')
                last = n

    def quest_gates(self, q, seen=()):
        data = self.quests.get(q)
        if data is None or q in seen:
            return []
        gates = reqs(data.get('requires'))
        if q in self.openers:
            gates.append(self.openers[q])
        for o in data.get('objectives', []):
            if o.get('type') == 'build':
                gates += reqs(o)
            elif o.get('type') == 'defeat_boss':
                gates += self.boss_gates(o.get('shard'), (*seen, q))
        for a in data.get('after', []):
            gates += self.quest_gates(a, (*seen, q))
        return gates

    def boss_gates(self, ident, seen=()):
        if ident in self.finales:
            return reqs(self.finales[ident]['requires'])
        if ident in self.shards:
            s = self.shards[ident]
            gates = list(self.dim_gates.get(s['dimension'], []))
            for g in s.get('dungeon', {}).get('gates', []):
                if 'quest' in g:
                    gates += self.quest_gates(g['quest'], seen)
            return gates
        return []

    # ------------------------------------------------------------ sources

    def read_sources(self):
        self.shards = self.folder('shard')
        self.finales = self.folder('finale')
        self.quests = self.folder('quest')
        for f in self.finales.values():
            self.dim_gates[f['dimension']] = reqs(f['requires'])
        for p in self.folder('portal').values():
            self.dim_gates.setdefault(p['dimension'], [])
        self.read_buildings()

        unlockers = {}
        for q, data in self.quests.items():
            for r in data.get('rewards', []):
                if r.get('type') == 'unlock_schematic':
                    unlockers.setdefault((path_of(r['building']), int(r.get('level', 1))), []).append(q)
        for key, (gates, _, by_quest) in self.levels.items():
            if by_quest and len(unlockers.get(key, [])) == 1:
                gates += self.quest_gates(unlockers[key][0])

        self.read_worldgen()
        self.read_recipes()
        self.read_workshops()
        self.read_loot()
        if WILDLIFE.exists():
            for sid, dim, drop in re.findall(r'new Species\("(\w+)", "([\w:]+)", \w+, "(\w+)"', WILDLIFE.read_text(encoding='utf-8')):
                if dim in self.dim_gates:
                    self.add(f'créature {sid}', [f'{NS}:{drop}'], self.dim_gates[dim])

    def placed(self, label, node, gates):
        for n in walk(node):
            block = n.get('Name')
            if isinstance(block, str) and custom(block):
                self.add(label, self.loot(f'{NS}:blocks/{path_of(block)}'), gates)

    def feature(self, label, ref, gates):
        placed = self.load(f'worldgen/placed_feature/{path_of(ref)}') if isinstance(ref, str) else ref
        if not placed:
            return
        conf = placed.get('feature')
        if isinstance(conf, str):
            conf = self.load(f'worldgen/configured_feature/{path_of(conf)}') if custom(conf) else None
        self.placed(label, conf, gates)

    def read_worldgen(self):
        for inj in self.folder('lithostitched/biome_injector').values():
            if inj.get('dimension') in self.dim_gates and inj.get('targets'):
                self.biome_dim[inj['replacement']] = inj['dimension']
        for dim, data in self.folder('dimension').items():
            if dim not in self.dim_gates:
                continue
            gen = data['generator']
            if gen.get('type') != 'minecraft:noise':
                continue
            for e in gen.get('biome_source', {}).get('biomes', []):
                self.biome_dim[e['biome']] = dim
            if isinstance(gen.get('settings'), str) and custom(gen['settings']):
                settings = self.load(f'worldgen/noise_settings/{path_of(gen["settings"])}') or {}
                self.placed(f'terrain de {path_of(dim)}', [settings.get('surface_rule'), settings.get('default_block')],
                            self.dim_gates[dim])
        for biome, dim in self.biome_dim.items():
            data = self.load(f'worldgen/biome/{path_of(biome)}') or {}
            for step in data.get('features', []):
                for ref in as_list(step):
                    if isinstance(ref, dict) or custom(ref):
                        self.feature(f'génération dans {path_of(biome)}', ref, self.dim_gates[dim])
        for ident, mod in self.folder('lithostitched/worldgen_modifier').items():
            if mod['type'] == 'lithostitched:add_surface_rule':
                for dim in as_list(mod.get('levels')):
                    if dim in self.dim_gates:
                        self.placed(f'surface {path_of(ident)}', mod.get('surface_rule'), self.dim_gates[dim])
            elif mod['type'] == 'lithostitched:add_features':
                for ref in as_list(mod.get('features')):
                    if custom(ref):
                        self.feature(f'génération {path_of(ident)}', ref, [])

    def ingredient(self, v):
        out = []
        for i in as_list(v):
            if isinstance(i, dict):
                i = i.get('item') or ('#' + i['tag'] if 'tag' in i else None)
                if i is None:
                    continue
            out += self.tag('item', i)
        return out

    def read_recipes(self):
        for ident, r in self.folder('recipe').items():
            result = r.get('result')
            if not isinstance(result, dict):
                continue
            if 'key' in r:
                used = set(''.join(r.get('pattern', []))) - {' '}
                inputs = [self.ingredient(r['key'][c]) for c in sorted(used)]
            elif 'ingredients' in r:
                inputs = [self.ingredient(i) for i in r['ingredients']]
            elif 'ingredient' in r:
                inputs = [self.ingredient(r['ingredient'])]
            else:
                continue
            self.add(f'recette {path_of(ident)}', [result['id']], inputs=inputs)

    def read_workshops(self):
        shops = self.folder('workshop')
        shard_items = [f'{NS}:eclat_{s["color"]}' for s in self.shards.values()]
        known = {f'{path_of(w)}/{s["id"]}': (data, s) for w, data in shops.items() for s in data.get('services', [])}

        def gates_of(data, s, depth=0):
            g = [(path_of(data['building']), s.get('level', 1))] + reqs(s.get('requires'))
            if s.get('unlock') in known and depth < 5:
                g += gates_of(*known[s['unlock']], depth + 1)
            return g

        for key, (data, s) in known.items():
            inputs = [c['item'] for c in s.get('cost', [])]
            if s.get('shards'):
                inputs.append(shard_items)
            outputs = [o['item'] for k in ('output', 'loot', 'failure') for o in s.get(k, [])]
            self.add(f'atelier {key}', outputs, gates_of(data, s), inputs)
        for ident, f in self.folder('find').items():
            if f.get('chance', 0) <= 0:
                continue
            gates = reqs(f.get('requires'))
            biomes = f.get('biomes') or []
            if biomes:
                dims = [self.biome_dim[b] for b in biomes if b in self.biome_dim]
                if not dims and all(custom(b) for b in biomes):
                    continue
                if dims and all(custom(b) for b in biomes):
                    gates += min((self.dim_gates[d] for d in dims), key=len)
            self.add(f'trouvaille {path_of(ident)}', [f['item']], gates)

    def table(self, label, table, gates, inputs=()):
        self.table_gates.setdefault(table, (gates, inputs))
        self.add(label, self.loot(table), gates, inputs)

    def read_loot(self):
        for ident, s in self.shards.items():
            gates = self.boss_gates(ident)
            if s.get('boss', {}).get('shards', 1) > 0:
                self.add(f'boss {path_of(ident)}', [f'{NS}:eclat_{s["color"]}'], gates)
            for n in walk(s):
                if isinstance(n.get('loot_table'), str):
                    self.table(f'donjon {path_of(ident)}', n['loot_table'], gates)
        for ident, f in self.finales.items():
            gates = reqs(f['requires'])
            for n in walk(f):
                if isinstance(n.get('loot_table'), str):
                    self.table('boss final', n['loot_table'], gates)
        for ident, b in self.folder('optional_boss').items():
            for n in walk(b):
                if isinstance(n.get('loot_table'), str):
                    self.table(f'boss {path_of(ident)}', n['loot_table'], reqs(b.get('requires')),
                               [o['item'] for o in b.get('offering', [])])
        for ident, m in self.folder('loot_modifiers').items():
            for n in walk(m.get('conditions', [])):
                target = n.get('loot_table_id')
                if not target:
                    continue
                if target.startswith('minecraft:'):
                    self.add(f'butin {path_of(ident)}', self.loot(m['table']))
                elif target in self.table_gates:
                    self.add(f'butin {path_of(ident)}', self.loot(m['table']), *self.table_gates[target])

    # ------------------------------------------------------------ simulation

    def run(self):
        self.read_sources()
        have = {}
        done = set()

        def ok(item):
            if item in CREATIVE_ONLY:
                return False
            return not custom(item) or item in have

        def met(gates):
            return all(g in done for g in gates)

        pending = list(self.sources)
        todo = dict(self.levels)
        moved = True
        while moved:
            moved = False
            rest = []
            for s in pending:
                if met(s.gates) and all(any(ok(i) for i in group) for group in s.inputs):
                    for o in s.outputs:
                        have.setdefault(o, s.label)
                    moved = True
                else:
                    rest.append(s)
            pending = rest
            for key in list(todo):
                gates, items, _ = todo[key]
                if met(gates) and all(ok(i) for i in items):
                    done.add(key)
                    del todo[key]
                    moved = True
        self.have = have

        errors = []
        for key in sorted(todo):
            gates, items, _ = todo[key]
            if not met(gates):
                continue
            for item in sorted(i for i in items if not ok(i)):
                errors.append(f'{key[0]} niveau {key[1]} : {item} {self.explain(item)}')
        if todo and not errors:
            key = min(todo)
            missing = ', '.join(f'{b} {n}' for b, n in todo[key][0] if (b, n) not in done)
            errors.append(f'{key[0]} niveau {key[1]} : prérequis inatteignables ({missing})')
        return errors

    def explain(self, item, seen=()):
        if item in CREATIVE_ONLY:
            return "n'a aucune source en survie (objet du mode créatif)"
        sources = [s for s in self.sources if item in s.outputs]
        if not sources:
            return "n'a aucune source en survie"
        s = sources[0]
        for group in s.inputs:
            if group and not any(not custom(i) or i in self.have for i in group) and group[0] not in seen:
                return f'dépend de {group[0]} ({s.label}), qui {self.explain(group[0], (*seen, item))}'
        gates = ', '.join(f'{b} {n}' for b, n in s.gates) or 'aucun prérequis'
        return f"n'est pas encore obtenable ({s.label} demande {gates})"

    def unsourced(self, items):
        """Objets qu'aucune chaîne de sources ne fournit, même avec tous les bâtiments terminés."""
        have = set()
        ok = lambda i: i not in CREATIVE_ONLY and (not custom(i) or i in have)  # noqa: E731
        moved = True
        while moved:
            moved = False
            for s in self.sources:
                if not set(s.outputs) <= have and all(any(ok(i) for i in g) for g in s.inputs):
                    have |= set(s.outputs)
                    moved = True
        return sorted(i for i in items if not ok(i))


def check(data=D):
    errors = Audit(data).run()
    if errors:
        raise SystemExit('Audit des matériaux refusé :\n  ' + '\n  '.join(errors))


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument('--data', default=str(D), help='dossier data/terres_brisees à auditer')
    parser.add_argument('--verbose', action='store_true', help='affiche la source retenue pour chaque matériau')
    args = parser.parse_args()
    audit = Audit(args.data)
    errors = audit.run()
    used = {i for _, items, _ in audit.levels.values() for i in items}
    if args.verbose:
        for i in sorted(i for i in used if custom(i) and i in audit.have):
            print(f'{i} <- {audit.have[i]}')
    if errors:
        print('Audit des matériaux refusé :')
        for e in errors:
            print('  ' + e)
        sys.exit(1)
    print(f'Audit des matériaux : {len(audit.levels)} niveaux, {len(used)} matériaux, tous obtenables à temps.')


if __name__ == '__main__':
    main()
