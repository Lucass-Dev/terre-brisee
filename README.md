# Terres brisées

Prototype du modpack Terres brisées pour Minecraft 26.1.2 et NeoForge 26.1.2.130 (Java 25).

## Contenu du prototype

- Livre d'aventure remis à la première connexion. `/terres_brisees livre` le rend s'il est perdu.
- Mairie (niveaux 1 à 3), salle des coffres et forge (niveaux 1 et 2). La salle des coffres et la forge se débloquent quand la mairie est construite.
- Schémas placés depuis le livre et visibles par tous les joueurs. Plusieurs bâtiments peuvent être en chantier en même temps.
- HUD des matériaux restants. `H` l'affiche ou le masque, `J` change le chantier suivi. Le suivi se règle aussi chantier par chantier dans le livre.
- Améliorations calculées par différence avec le niveau précédent. Seuls les emplacements modifiés sont ouverts.
- Abandon d'un chantier par son poseur s'il est le seul contributeur, sinon par un vote à la majorité des joueurs connectés.
- Registre des blocs posés par chaque joueur. Avec une salle des coffres, chacun récupère ses blocs ou les y envoie.
- Déplacement d'un bâtiment terminé avec son niveau et son contenu, contre un coût qui dépend de la distance et du niveau.
- Salle des coffres : stockage commun trié par catégorie, accessible depuis le livre.
- Validation du chantier après confirmation, puis protection des blocs de structure.
- État sauvegardé avec le monde.

## Développement

```sh
./gradlew build
./gradlew runClient
./gradlew runServer
```

Les mods du pack sont figés dans `pack/mods.json`. Pour les télécharger :

```sh
pack/fetch-mods.py server run/mods
pack/fetch-mods.py client run/mods
```

## Données

Les fichiers de `src/main/resources/data/terres_brisees/` définissent le contenu :

| Dossier | Contenu |
|---|---|
| `building/` | Bâtiments, emprise et niveaux |
| `cost/` | Coûts supplémentaires payés à la validation, et barème de déplacement dans `deplacement.json` |
| `structure/` | Schémas au format `.nbt` vanilla |
| `book/` | Pages du livre |
| `storage/` | Capacité et catégories de tri de la salle des coffres |

Le dossier `config/terres_brisees/datapack/` est chargé comme datapack prioritaire. Un fichier placé dans `data/terres_brisees/` à l'intérieur remplace celui du mod après un `/reload`.

Les schémas de test sont produits par `tools/generate_schematics.py`.

## Commandes d'administration

- `/terres_brisees etat`
- `/terres_brisees deverrouiller <batiment>`
- `/terres_brisees verrouiller <batiment>`
- `/terres_brisees completer <batiment>`
- `/terres_brisees retirer <batiment>`
