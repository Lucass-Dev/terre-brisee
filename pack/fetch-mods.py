#!/usr/bin/env python3
"""Télécharge les mods du pack listés dans pack/mods.json.

Usage : pack/fetch-mods.py <client|server> <dossier mods>
"""
import hashlib
import json
import sys
from pathlib import Path
from urllib.request import Request, urlopen


def main():
    if len(sys.argv) != 3 or sys.argv[1] not in ("client", "server"):
        sys.exit(__doc__)
    side, target = sys.argv[1], Path(sys.argv[2])
    target.mkdir(parents=True, exist_ok=True)
    manifest = json.loads((Path(__file__).parent / "mods.json").read_text(encoding="utf-8"))
    for mod in manifest["mods"]:
        if mod["side"] not in ("both", side):
            continue
        dest = target / mod["filename"]
        if dest.exists() and hashlib.sha512(dest.read_bytes()).hexdigest() == mod["sha512"]:
            continue
        with urlopen(Request(mod["url"], headers={"User-Agent": "terres-brisees"})) as r:
            data = r.read()
        if hashlib.sha512(data).hexdigest() != mod["sha512"]:
            sys.exit(f"Empreinte invalide pour {mod['filename']}")
        dest.write_bytes(data)
        print(f"{mod['slug']} {mod['version']}")


if __name__ == "__main__":
    main()
