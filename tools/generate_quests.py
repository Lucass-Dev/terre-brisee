#!/usr/bin/env python3
"""Enregistre les quêtes produites par les gabarits comme des quêtes ordinaires.

Applique les mêmes règles que QuestTemplate côté serveur. Une quête écrite à la
main qui porte le même identifiant est conservée : seules les quêtes marquées
« template » sont réécrites.
"""
import json
import re
from pathlib import Path

DATA = Path(__file__).resolve().parent.parent / "src/main/resources/data/terres_brisees"
PARAM = re.compile(r"\$\{([a-zA-Z0-9_]+)\}")


def substitute(v, params):
    if isinstance(v, dict):
        return {k: substitute(x, params) for k, x in v.items()}
    if isinstance(v, list):
        return [substitute(x, params) for x in v]
    if isinstance(v, str):
        m = PARAM.fullmatch(v)
        if m:
            return params[m.group(1)]
        return PARAM.sub(lambda m: str(params[m.group(1)]), v)
    return v


def expand(t):
    body, defaults = t["quest"], t.get("defaults", {})
    out = {}
    r = t.get("range")
    if r:
        for level in range(r["from"], r["to"] + 1):
            if level in r.get("skip", []):
                continue
            n = level - r["from"]
            p = dict(defaults, level=level)
            for k, values in r.get("cycle", {}).items():
                p[k] = values[n % len(values)]
            for k, c in r.get("curves", {}).items():
                v = c.get("base", 0) + c.get("per_level", 0) * n
                p[k] = min(c.get("max", 2**31 - 1), int(v + 0.5))
            p.update(r.get("overrides", {}).get(str(level), {}))
            out[substitute(r["id"], p)] = substitute(body, p)
    for inst in t.get("instances", []):
        out[inst["id"]] = substitute(body, {**defaults, **inst.get("params", {})})
    return out


def main():
    quests = DATA / "quest"
    quests.mkdir(exist_ok=True)
    for old in quests.glob("*.json"):
        if "template" in json.loads(old.read_text(encoding="utf-8")):
            old.unlink()
    count = 0
    for f in sorted((DATA / "quest_template").glob("*.json")):
        for qid, q in expand(json.loads(f.read_text(encoding="utf-8"))).items():
            target = quests / (qid.split(":", 1)[1] + ".json")
            if target.exists():
                continue
            target.write_text(json.dumps({"template": "terres_brisees:" + f.stem, **q}, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
            count += 1
    print(f"{count} quête(s) générée(s)")


if __name__ == "__main__":
    main()
