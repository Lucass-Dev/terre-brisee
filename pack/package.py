#!/usr/bin/env python3
"""Produit le pack client (.mrpack) et le paquet serveur (.zip) de Terres brisées.

Usage : pack/package.py [dossier de sortie]

Lancez d'abord ./gradlew build. Les mods tiers ne sont pas inclus : le pack client
les référence et l'installeur du serveur les télécharge depuis Modrinth.
"""
import json
import sys
import zipfile
from pathlib import Path

PACK = Path(__file__).resolve().parent
ROOT = PACK.parent


def properties():
    out = {}
    for line in (ROOT / 'gradle.properties').read_text(encoding='utf-8').splitlines():
        if '=' in line and not line.startswith('#'):
            k, v = line.split('=', 1)
            out[k.strip()] = v.strip()
    return out


def add(z, name, data, mode=0o644):
    info = zipfile.ZipInfo(name, date_time=(2026, 1, 1, 0, 0, 0))
    info.external_attr = (0o100000 | mode) << 16
    info.compress_type = zipfile.ZIP_DEFLATED
    z.writestr(info, data)


def client(manifest, version, jar, out):
    files = []
    for m in manifest['mods']:
        if m['side'] not in ('both', 'client'):
            continue
        files.append({
            'path': f"mods/{m['filename']}",
            'hashes': {'sha1': m['sha1'], 'sha512': m['sha512']},
            'env': {'client': 'required', 'server': 'required' if m['side'] == 'both' else 'unsupported'},
            'downloads': [m['url']],
            'fileSize': m['size'],
        })
    index = {
        'formatVersion': 1,
        'game': 'minecraft',
        'versionId': version,
        'name': 'Terres brisées',
        'summary': 'Reconstruisez le village ensemble et recousez le Cœur du monde.',
        'files': files,
        'dependencies': {'minecraft': manifest['minecraft'], 'neoforge': manifest['neoforge']},
    }
    path = out / f'terres-brisees-{version}.mrpack'
    with zipfile.ZipFile(path, 'w') as z:
        add(z, 'modrinth.index.json', json.dumps(index, indent=2, ensure_ascii=False) + '\n')
        add(z, f'overrides/mods/{jar.name}', jar.read_bytes())
        add(z, 'overrides/options.txt', (PACK / 'client/options.txt').read_bytes())
    return path


def server(manifest, version, jar, out):
    path = out / f'terres-brisees-serveur-{version}.zip'
    root = 'terres-brisees-serveur/'
    mods = ''.join(f"{m['filename']} {m['url']} {m['sha512']}\n" for m in manifest['mods'] if m['side'] in ('both', 'server'))
    with zipfile.ZipFile(path, 'w') as z:
        add(z, f'{root}mods/{jar.name}', jar.read_bytes())
        add(z, f'{root}mods-serveur.txt', mods)
        add(z, f'{root}manuel-installation.md', (PACK / 'manuel-installation.md').read_bytes())
        for f in sorted((PACK / 'serveur').iterdir()):
            text = f.read_text(encoding='utf-8').replace('@NEOFORGE@', manifest['neoforge'])
            if f.suffix in ('.bat', '.ps1'):
                text = text.replace('\n', '\r\n')
            # Windows PowerShell 5.1 reads scripts as ANSI unless they start with a BOM.
            data = text.encode('utf-8-sig' if f.suffix == '.ps1' else 'utf-8')
            add(z, root + f.name, data, 0o755 if f.suffix == '.sh' else 0o644)
    return path


def main():
    props = properties()
    version = props['mod_version']
    manifest = json.loads((PACK / 'mods.json').read_text(encoding='utf-8'))
    if manifest['minecraft'] != props['minecraft_version'] or manifest['neoforge'] != props['neo_version']:
        sys.exit('pack/mods.json et gradle.properties ne visent pas les mêmes versions.')
    jar = ROOT / 'build/libs' / f"{props['mod_id']}-{version}.jar"
    if not jar.exists():
        sys.exit(f'{jar} est introuvable. Lancez ./gradlew build.')
    out = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / 'build/pack'
    out.mkdir(parents=True, exist_ok=True)
    for p in (client(manifest, version, jar, out), server(manifest, version, jar, out)):
        print(p)
    (out / 'manuel-installation.md').write_bytes((PACK / 'manuel-installation.md').read_bytes())


if __name__ == '__main__':
    main()
