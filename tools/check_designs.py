#!/usr/bin/env python3
"""Vérifie que les plans détaillés gardent la construction d'origine, niveau par niveau.

Pour chaque bâtiment de data/terres_brisees/design/ :
  - un plan existe pour chaque niveau du bâtiment ;
  - chaque plan contient le précédent, sans retrait ni remplacement hors des raccords déclarés ;
  - le nombre de blocs augmente à chaque niveau et chaque niveau ajoute des blocs visibles ;
  - les matériaux ajoutés sont disponibles au stade du niveau ;
  - le poste de travail existe et reste accessible à chaque niveau.

Usage : python3 tools/check_designs.py [--detail] [bâtiment ...]
"""
import sys
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import schematic_io  # noqa: E402
from design_blocks import K, N6, add, gate, key, opaque, partner, second_half  # noqa: E402
from generate_designs import AIR, SRC, Walk, all_levels, legacy_station, load_source, touches  # noqa: E402
from progress_materials import decode  # noqa: E402
from repair_progression import buildings, effective_stage  # noqa: E402


def plans(building):
    """{niveau: {position: état}} reconstruit à partir des différences."""
    doc = schematic_io.rd(f'design/{building}')
    out, cur = {}, {}
    for e in doc['levels']:
        delta = decode((schematic_io.D / 'structure' / (e['schematic'].split(':')[1] + '.nbt')).read_bytes())[1]
        for p, s in delta.items():
            if s[0] == AIR[0]:
                cur.pop(p, None)
            else:
                cur[p] = s
        out[e['level']] = dict(cur)
    return doc, out


def check(building, catalog):
    if schematic_io.rd(f'design/{building}').get('monument'):
        import monuments
        return monuments.check(building, catalog)
    doc, levels = plans(building)
    errors, rows = [], []
    expected = all_levels(catalog[building])
    if list(levels) != expected:
        errors.append('niveaux manquants ou en trop')
    keys = list(load_source(SRC / building)[0]) if (SRC / building).is_dir() else [max(levels)]
    joints = {int(k) for k in doc.get('joints', {})}
    size = tuple(doc['footprint'])
    station = tuple(doc['station']) if 'station' in doc else None
    if legacy_station(building) is not None and station is None:
        errors.append('poste de travail absent')
    memo, stage, prev = {}, 0, None
    for L, cur in levels.items():
        stage = max(stage, effective_stage(building, L, catalog, memo))
        old = prev or {}
        added = [p for p in cur if p not in old]
        removed = [p for p in old if p not in cur]
        changed = [p for p in old if p in cur and key(old[p]) != key(cur[p])]
        rows.append((L, len(cur), len(added), len(removed) + len(changed)))
        if prev is not None:
            if len(cur) <= len(prev):
                errors.append(f'niveau {L} : le nombre de blocs n\'augmente pas')
            target = next((k for k in keys if k >= L), max(levels))
            if (removed or changed) and target not in joints:
                errors.append(f'niveau {L} : {len(removed) + len(changed)} bloc(s) retiré(s) ou remplacé(s) hors raccord')
            if not any(not all(opaque(cur.get(add(p, d))) for d in N6) for p in added):
                errors.append(f'niveau {L} : aucun ajout visible')
        early = Counter(cur[p][0] for p in added + changed if gate(cur[p][0]) > stage)
        if early:
            errors.append(f'niveau {L} : matériau trop tôt {dict(early)}')
        for p, s in cur.items():
            if not all(0 <= p[i] < size[i] for i in range(3)):
                errors.append(f'niveau {L} : bloc hors emprise')
                break
            q = partner(p, s)
            if q is not None and (q not in cur or cur[q][0] != s[0] or second_half(cur[q]) == second_half(s)):
                errors.append(f'niveau {L} : moitié manquante pour {s[0]} en {p}')
                break
        if station:
            if station not in cur or cur[station] != levels[expected[0]].get(station):
                errors.append(f'niveau {L} : poste de travail absent ou modifié')
            elif not touches(Walk(cur, size).reach(), station):
                errors.append(f'niveau {L} : poste de travail inaccessible')
        prev = cur
    return errors, rows


def main():
    detail = '--detail' in sys.argv
    names = [a for a in sys.argv[1:] if a != '--detail'] or sorted(f.stem for f in (schematic_io.D / 'design').glob('*.json'))
    catalog = buildings()
    bad = 0
    for b in names:
        errors, rows = check(b, catalog)
        if detail:
            print(b, ' '.join(f'{L}:{n}(+{a}' + (f'~{r})' if r else ')') for L, n, a, r in rows))
        for e in errors:
            print(f'{b} : {e}')
        bad += bool(errors)
    if bad:
        print(f'ÉCHEC : {bad} bâtiment(s) sur {len(names)} en défaut')
        sys.exit(1)
    print(f'OK : construction additive respectée pour les {len(names)} bâtiments')


if __name__ == '__main__':
    main()
