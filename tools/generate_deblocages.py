#!/usr/bin/env python3
"""Sources et textes ajoutés en 1.10.0 pour lever les blocages de progression.

- La pierre de fracture se forge à la forge niveau 5 dès la mairie 90, avant le
  premier plan qui la demande (salle des coffres 5, mairie 91).
- Les puits d'encre et les nuées d'argent occupent des parcelles réparties dans
  toute leur dimension, sur un bruit d'humidité qui leur est propre.
- Les textes de l'arène indiquent qu'on peut y revenir après la victoire.

Le script peut être relancé sans effet de bord.
"""
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from schematic_io import D, NS, ROOT, lang, tb  # noqa: E402

# Seuil du bruit d'humidité : environ 15 % de la dimension.
THRESHOLD = 0.3
SCATTERED = {'enfers': 'puits_d_encre', 'paradis': 'nuees_d_argent'}


def load(rel):
    return json.loads((D / f'{rel}.json').read_text(encoding='utf-8'))


def save(rel, data):
    path = D / f'{rel}.json'
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')


def item(name, count):
    return {'item': tb(name), 'count': count}


def scatter_biomes():
    for dim, biome in SCATTERED.items():
        name = f'{dim}_parcelles'
        save(f'worldgen/noise/{name}', {'firstOctave': -9, 'amplitudes': [1.0, 0.5]})
        save(f'worldgen/density_function/{name}',
             {'type': 'minecraft:noise', 'noise': tb(name), 'xz_scale': 1.0, 'y_scale': 0.0})
        path = D / f'worldgen/noise_settings/{dim}.json'
        path.write_text(path.read_text(encoding='utf-8').replace('"vegetation": 0.0', f'"vegetation": "{tb(name)}"'),
                        encoding='utf-8')
        data = load(f'dimension/{dim}')
        for entry in data['generator']['biome_source']['biomes']:
            params = entry['parameters']
            if entry['biome'] == tb(biome):
                params['temperature'] = [-2, 2]
                params['humidity'] = [THRESHOLD, 2]
            else:
                if params['temperature'][1] == 0.85:
                    params['temperature'][1] = 2
                params['humidity'] = [-2, THRESHOLD]
        save(f'dimension/{dim}', data)


def fracture_source():
    data = load('workshop/forge')
    service = {
        'id': 'pierre_fracture',
        'type': 'craft',
        'name': f'workshop.{NS}.forge.pierre_fracture',
        'level': 5,
        'description': f'workshop.{NS}.forge.pierre_fracture.desc',
        'cost': [item('encre_puits', 2), item('marbre_nuee', 2), item('cristal_du_coeur', 1)],
        'output': [item('pierre_fracture', 4)],
        'requires': [{'building': tb('mairie'), 'level': 90}],
    }
    data['services'] = [s for s in data['services'] if s['id'] != service['id']]
    # Juste après le premier service, pour rester visible sans défiler.
    data['services'].insert(1, service)
    save('workshop/forge', data)
    save('book/pierre_fracture', {
        'order': 20,
        'title': f'book.{NS}.pierre_fracture.title',
        'text': f'book.{NS}.pierre_fracture.text',
        'requires': {'building': tb('mairie'), 'level': 90},
    })


def texts():
    current = json.loads((ROOT / f'assets/{NS}/lang/fr_fr.json').read_text(encoding='utf-8'))
    entries = {
        f'workshop.{NS}.forge.pierre_fracture': 'Forger la pierre de fracture',
        f'workshop.{NS}.forge.pierre_fracture.desc':
            'Un cristal du Cœur soude l’encre des Enfers au marbre du Paradis. Quatre pierres donnent quatre briques de fracture.',
        f'book.{NS}.pierre_fracture.title': 'La pierre de fracture',
        f'book.{NS}.pierre_fracture.text':
            'À l’approche du réveil du Cœur, les derniers chantiers demandent une pierre capable de tenir face à la Fracture.\n\n'
            'Aucun biome n’en produit. À la forge niveau 5, ouvrez les Ateliers et choisissez « Forger la pierre de fracture » : '
            'deux encres de puits, deux marbres de nuée et un cristal du Cœur donnent quatre pierres de fracture.\n\n'
            'L’encre de puits se trouve dans les puits d’encre des Enfers souterrains, le marbre de nuée dans les nuées d’argent du Paradis. '
            'Assemblez quatre pierres pour obtenir quatre briques de fracture.',
        f'gui.{NS}.completion.revisit_arena': 'Retourner dans l’arène',
        f'gui.{NS}.completion.finale_done': 'Vaincu, histoire terminée. L’arène reste ouverte, sans son boss.',
        f'collection.{NS}.especes.etincelle_douce.hint': "Laissée par l'étincelle du Cœur, dans l'arène, même après la victoire.",
        f'collection.{NS}.especes.fragment_d_echo.hint': "Laissé par l'écho de fracture, dans l'arène, même après la victoire.",
    }
    key = f'book.{NS}.creatures.text'
    entries[key] = current[key].replace(
        "Dans l'arène, l'étincelle du Cœur et l'écho de fracture.",
        "Dans l'arène vivent l'étincelle du Cœur et l'écho de fracture, que l'on peut encore y trouver après la victoire.")
    key = f'book.{NS}.blocs_biomes.text'
    extra = '\n\nSeule la pierre de fracture ne se récolte pas : la forge apprend à la produire à la mairie niveau 90.'
    entries[key] = current[key] if extra in current[key] else current[key] + extra
    lang(entries)


if __name__ == '__main__':
    scatter_biomes()
    fracture_source()
    texts()
