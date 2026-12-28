# Terres brisées

Prototype du modpack Terres brisées pour Minecraft 26.1.2 et NeoForge 26.1.2.130 (Java 25).

## Contenu du prototype

- Livre d'aventure remis à la première connexion. `/terres_brisees livre` le rend s'il est perdu.
- Mairie et Cœur du monde (niveaux 1 à 10), salle des coffres, forge, cartographe et tour d'alchimie (niveaux 1 et 2).
- Chaque niveau de la mairie ouvre une quête qui débloque le palier correspondant du Cœur du monde. La mairie suivante demande le palier précédent du Cœur.
- Quêtes partagées par tout le serveur, à accepter et suivre dans le livre. La salle des coffres et le cartographe s'obtiennent par une quête, la forge en portant un fourneau et la tour d'alchimie en fabriquant un chaudron.
- Interface de progression ouverte par la mairie : niveau actuel, prochaine grande étape, prérequis manquants et tranches de 10 niveaux.
- Conforts débloqués par une amélioration : retour au village avec le cartographe niveau 2 et inventaire préservé avec la tour d'alchimie niveau 2.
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
| `building/` | Bâtiments, emprise, grandes étapes découpées en niveaux, courbes de prérequis et déblocages |
| `cost_curve/` | Courbes de coûts selon le niveau |
| `quest/` | Quêtes : objectifs et récompenses |
| `quest_template/` | Gabarits de quêtes |
| `comfort/` | Capacités de confort, déblocage, coût et recharge |
| `progression/` | Déblocage et suivi de l'interface de progression |
| `cost/` | Coûts supplémentaires payés à la validation, et barème de déplacement dans `deplacement.json` |
| `structure/` | Schémas au format `.nbt` vanilla |
| `book/` | Pages du livre |
| `storage/` | Capacité et catégories de tri de la salle des coffres |

Le dossier `config/terres_brisees/datapack/` est chargé comme datapack prioritaire. Un fichier placé dans `data/terres_brisees/` à l'intérieur remplace celui du mod après un `/reload`.

Les schémas sont produits par `tools/generate_schematics.py`, qui écrit aussi le découpage des grandes étapes dans `building/`.
`tools/generate_quests.py` enregistre les quêtes issues des gabarits dans `quest/`. Un gabarit dont les quêtes ne sont pas enregistrées est développé au chargement.

## Commandes d'administration

- `/terres_brisees etat`
- `/terres_brisees progression`
- `/terres_brisees terminer_quete <quete>`
- `/terres_brisees deverrouiller <batiment>`
- `/terres_brisees verrouiller <batiment>`
- `/terres_brisees completer <batiment>`
- `/terres_brisees retirer <batiment>`
