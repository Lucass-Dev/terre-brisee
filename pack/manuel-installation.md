# Terres brisées 1.12.0 : manuel d’installation

Terres brisées est un modpack pour **Minecraft Java 26.1.2** avec **NeoForge 26.1.2.130**.

| Fichier | Pour qui |
| --- | --- |
| `terres-brisees-serveur-1.12.0.zip` | La personne qui héberge le serveur |
| `terres-brisees-1.12.0.mrpack` | Chaque joueur, y compris l’hôte s’il joue |

Les mods d’autres auteurs ne sont pas inclus dans ces fichiers. L’installation les télécharge automatiquement depuis Modrinth, une connexion Internet est donc nécessaire.

## Nouveautés de la version 1.12.0

Les trente bâtiments secondaires du village reçoivent de grands plans détaillés. Ils se construisent toujours bloc par bloc, et chacun de leurs vingt niveaux ajoute une partie visible. La mairie et le Cœur du monde gardent leurs plans. Le détail est dans [nouveautes-1.12.0.md](../nouveautes-1.12.0.md).

Les mondes créés de 1.0.0 à 1.11.0 restent jouables. Un bâtiment déjà terminé reste terminé et garde son apparence jusqu’à sa prochaine amélioration, qui le fait passer au nouveau plan. Un chantier déjà ouvert se termine avec l’ancien plan. Suivez la section « Mettre à jour » côté serveur, puis faites importer le nouveau `.mrpack` à chaque joueur.

## Commandes de test des bâtiments

Deux commandes de test, ajoutées en 1.9.0, font apparaître un bâtiment déjà terminé au niveau choisi : `/terres_brisees poser <batiment> <niveau>` le pose et `/terres_brisees batiments` liste les bâtiments. Le détail est dans [nouveautes-1.9.0.md](../nouveautes-1.9.0.md).

Ces commandes servent à tester le jeu. Elles sont réservées aux opérateurs (niveau de permission 2 ou plus, ou commandes autorisées en solo) et aux joueurs en mode créatif. Un joueur en survie qui n’est pas opérateur ne peut pas les utiliser.

```
/terres_brisees batiments
/terres_brisees poser <batiment> <niveau>
/terres_brisees poser <batiment> <niveau> <x> <y> <z>
/terres_brisees poser <batiment> <niveau> <x> <y> <z> <orientation>
```

| Commande | Effet |
| --- | --- |
| `/terres_brisees batiments` | Liste les identifiants des bâtiments, leurs niveaux possibles et ceux déjà placés. |
| `/terres_brisees poser <batiment> <niveau>` | Pose le bâtiment juste devant vous, à la hauteur de vos pieds, façade tournée vers vous. Si ce bâtiment est déjà placé, il est reconstruit sur place au niveau demandé. |
| `/terres_brisees poser <batiment> <niveau> <x> <y> <z>` | Pose le bâtiment à ces coordonnées, façade vers le sud. |
| `/terres_brisees poser <batiment> <niveau> <x> <y> <z> <orientation>` | Même chose, en choisissant le côté vers lequel regarde la façade : `nord`, `est`, `sud` ou `ouest`. |

`<batiment>` est l’identifiant donné par `/terres_brisees batiments`, par exemple `mairie`, `forge` ou `salle_des_coffres`. La touche `Tab` complète les identifiants et les niveaux. `<x> <y> <z>` désigne le coin bas nord-ouest de l’emplacement réservé au bâtiment, celui qu’affiche `/terres_brisees etat`. Les coordonnées relatives comme `~ ~ ~` fonctionnent. Pour un plan détaillé, la première couche s’encastre sous cette hauteur, si bien que `/terres_brisees etat` affiche un `y` inférieur d’un bloc.

Exemples :

```
/terres_brisees poser mairie 10
/terres_brisees poser taverne 5 100 64 -40 est
```

- Le bâtiment apparaît tout de suite terminé et protégé. Aucun matériau ni coût de validation n’est demandé, et les déblocages et prérequis sont ignorés.
- Il compte comme un bâtiment validé normalement : quêtes, conforts, sections du livre et complétion avancent en conséquence.
- À la première pose, le terrain et la végétation présents dans le volume de ce niveau sont effacés. Le contenu des coffres effacés tombe au sol. Choisissez un endroit dégagé.
- Chaque bâtiment n’existe qu’une fois par monde. Pour reconstruire sur place un bâtiment déjà placé, même en chantier, omettez les coordonnées.
- L’emplacement réservé, prévu pour le niveau maximal, ne peut chevaucher ni un autre bâtiment ni un donjon.
- Dans la console du serveur, retirez la barre oblique et indiquez les coordonnées d’un nouveau bâtiment.

- [Partie serveur](#partie-serveur)
- [Partie joueur](#partie-joueur)

---

## Partie serveur

### Ce qu’il faut

- Un ordinateur sous **Windows 10 ou 11** ou sous **Linux**, avec au moins **8 Go de mémoire vive**. 16 Go sont conseillés, surtout si vous jouez sur le même ordinateur.
- Environ **10 Go** d’espace disque libre.
- **Java 25**.
- Une connexion Internet.

### 1. Installer Java 25

**Sous Windows**

1. Téléchargez **Eclipse Temurin 25** pour Windows x64 sur [adoptium.net](https://adoptium.net/fr/temurin/releases/?version=25), au format `.msi`.
2. Lancez l’installeur. Dans la liste des options, activez **Add to PATH** et **Set JAVA_HOME variable**.
3. Terminez l’installation.

**Sous Linux**

Installez Java 25 depuis les dépôts de votre distribution, par exemple :

```sh
sudo apt install openjdk-25-jre-headless
```

Si votre distribution ne propose pas Java 25, suivez les instructions de [Temurin pour Linux](https://adoptium.net/installation/linux/). Installez aussi `curl` s’il manque.

Pour vérifier, ouvrez un terminal et tapez `java -version`. La réponse doit commencer par `25`.

### 2. Extraire le paquet

Créez un dossier réservé au serveur, par exemple `C:\Minecraft` sous Windows ou `~/minecraft` sous Linux, et extrayez-y `terres-brisees-serveur-1.12.0.zip`. Vous obtenez un dossier `terres-brisees-serveur`.

Sous Linux :

```sh
mkdir -p ~/minecraft
cd ~/minecraft
unzip ~/Téléchargements/terres-brisees-serveur-1.12.0.zip
cd terres-brisees-serveur
```

### 3. Lancer l’installation

**Sous Windows**, double-cliquez sur `installer.bat`. Si Windows affiche un avertissement de protection, cliquez sur **Informations complémentaires**, puis sur **Exécuter quand même**.

**Sous Linux**, dans le dossier du serveur :

```sh
chmod +x installer.sh demarrer.sh
./installer.sh
```

L’installeur vérifie Java, installe NeoForge, télécharge les mods du serveur et prépare les réglages. Il vous demande ensuite si vous acceptez le contrat de licence de Minecraft. Répondez `oui`.

L’installation est finie quand le message **Installation terminée** s’affiche. Vous pouvez relancer l’installeur sans risque : il garde votre monde et vos réglages.

### 4. Régler la mémoire

Le serveur utilise jusqu’à **6 Go** de mémoire vive. Pour changer cette valeur, ouvrez `user_jvm_args.txt` et modifiez la ligne `-Xmx6G`, par exemple en `-Xmx8G`. Gardez au moins 2 Go pour le système.

### 5. Démarrer le serveur

- **Sous Windows** : double-cliquez sur `demarrer.bat`.
- **Sous Linux** : lancez `./demarrer.sh`.

Le premier démarrage crée le monde et peut prendre quelques minutes. Le serveur est prêt quand la console affiche `Done`.

Pour l’arrêter proprement, tapez `stop` dans la console.

### 6. Autoriser les joueurs

Le serveur est protégé par une liste blanche : seuls les joueurs que vous ajoutez peuvent s’y connecter. Dans la console, ajoutez chaque joueur avec son pseudo Minecraft, vous compris :

```
whitelist add Pseudo
```

Pour vous donner les droits d’administration :

```
op VotrePseudo
```

### 7. Ouvrir le serveur à vos amis

**Sur le même réseau** (chez vous), vos amis utilisent l’adresse locale de l’ordinateur serveur. Vous la trouvez avec `ipconfig` sous Windows (ligne **Adresse IPv4**) ou `hostname -I` sous Linux. Elle ressemble à `192.168.1.20`. Si vous jouez sur l’ordinateur qui héberge le serveur, utilisez `localhost`.

**Depuis Internet**, il faut rediriger le port du serveur :

1. Ouvrez l’interface de votre box Internet.
2. Créez une redirection de port, parfois appelée NAT ou PAT, pour le port **25565** en **TCP** vers l’adresse locale de l’ordinateur serveur.
3. Autorisez ce port dans le pare-feu de l’ordinateur :
   - sous Windows, acceptez l’accès demandé pour Java au premier lancement, ou ajoutez une règle entrante TCP 25565 dans le pare-feu Windows Defender ;
   - sous Linux avec `ufw` : `sudo ufw allow 25565/tcp`.
4. Donnez à vos amis votre adresse IP publique, visible par exemple sur [monip.org](https://www.monip.org).

Si vous ne pouvez pas rediriger de port, un réseau privé virtuel comme Tailscale ou ZeroTier permet aussi de relier vos ordinateurs.

### 8. Prégénérer le monde (conseillé)

La prégénération prépare le terrain à l’avance et réduit les ralentissements pendant l’exploration. Dans la console :

```
chunky radius 3000
chunky start
```

Attendez la fin de l’opération avant d’inviter vos amis. `chunky pause` l’interrompt et `chunky continue` la reprend.

### 9. Sauvegardes

Le monde est stocké dans le dossier `world`. Pour une copie manuelle, arrêtez le serveur et copiez ce dossier ailleurs.

Le mod **Fast Backups** peut faire des sauvegardes automatiques. Installez d’abord **Git** et **Git LFS**, puis tapez dans la console :

```
backup init
backup set autoback-wait 60
backup set autoback-action local
```

Une sauvegarde est alors faite toutes les heures et à chaque arrêt du serveur. `backup list` affiche les sauvegardes et `backup help` les autres commandes.

### 10. Commandes utiles

| Commande | Effet |
| --- | --- |
| `terres_brisees etat` | Affiche les bâtiments |
| `terres_brisees batiments` | Liste les bâtiments et leurs niveaux |
| `terres_brisees poser <batiment> <niveau> <x> <y> <z>` | Pose un bâtiment terminé au niveau choisi |
| `terres_brisees progression` | Affiche la progression |
| `terres_brisees completion` | Affiche le pourcentage de complétion |
| `spark tps` | Affiche la fluidité du serveur |
| `whitelist remove Pseudo` | Retire un joueur de la liste blanche |

En jeu, faites précéder ces commandes d’une barre oblique `/`.

### 11. Mettre à jour

1. Arrêtez le serveur et sauvegardez le dossier `world`.
2. Extrayez le nouveau paquet serveur dans un autre dossier.
3. Remplacez le contenu du dossier `mods` de votre serveur par celui du nouveau paquet, puis remplacez `mods-serveur.txt` et les scripts d’installation.
4. Relancez l’installeur.

### En cas de problème

| Symptôme | Solution |
| --- | --- |
| « Java est introuvable » ou version trop ancienne | Installez Java 25 et rouvrez le terminal. |
| Un téléchargement échoue | Vérifiez la connexion Internet et relancez l’installeur. |
| Le serveur s’arrête aussitôt | Consultez `logs/latest.log`. |
| Un ami ne peut pas se connecter | Vérifiez la liste blanche, la redirection du port 25565 et le pare-feu. |
| Le serveur ralentit | Prégénérez le monde ou baissez `view-distance` dans `server.properties`. |

---

## Partie joueur

### Ce qu’il faut

- Un compte **Minecraft Java Edition**.
- Un ordinateur avec au moins **8 Go de mémoire vive**.
- Le fichier `terres-brisees-1.12.0.mrpack` envoyé par l’hôte du serveur.
- L’adresse du serveur, donnée par l’hôte.

Choisissez l’un des deux lanceurs ci-dessous. Ils installent eux-mêmes Minecraft, NeoForge, Java et les mods.

### Avec Prism Launcher

1. Téléchargez et installez [Prism Launcher](https://prismlauncher.org/download/).
2. Au premier lancement, connectez votre compte Microsoft.
3. Cliquez sur **Ajouter une instance** (**Add Instance**).
4. Choisissez **Importer** (**Import**) dans la colonne de gauche.
5. Sélectionnez le fichier `terres-brisees-1.12.0.mrpack`, puis validez avec **OK**.
6. Attendez la fin du téléchargement des mods.
7. Sélectionnez l’instance **Terres brisées**, cliquez sur **Modifier** (**Edit**), ouvrez **Paramètres** (**Settings**), puis l’onglet **Java**. Cochez **Mémoire** et réglez l’allocation maximale sur **4096 Mio** ou plus.
8. Cliquez sur **Lancer** (**Launch**).

### Avec la Modrinth App

1. Téléchargez et installez la [Modrinth App](https://modrinth.com/app).
2. Connectez votre compte Microsoft.
3. Cliquez sur le bouton **+** pour créer une instance.
4. Choisissez l’import depuis un fichier (**From file**) et sélectionnez `terres-brisees-1.12.0.mrpack`.
5. Attendez la fin du téléchargement des mods.
6. Dans les paramètres de l’instance, réglez la mémoire allouée sur **4 Go** ou plus.
7. Cliquez sur **Jouer** (**Play**).

### Rejoindre le serveur

1. Donnez votre pseudo Minecraft à l’hôte pour qu’il vous ajoute à la liste blanche.
2. Dans le menu principal, cliquez sur **Multijoueur**.
3. Cliquez sur **Ajouter un serveur**, saisissez l’adresse donnée par l’hôte et validez.
4. Sélectionnez le serveur et cliquez sur **Rejoindre le serveur**.

À votre première connexion, vous recevez le **livre d’aventure**. Faites un clic droit avec le livre en main pour l’ouvrir. Si vous le perdez, tapez `/terres_brisees livre`.

Dans l’onglet **Quêtes**, cliquez sur **En cours**, **Terminées** ou **À accepter** pour afficher les quêtes de ce groupe.

### Touches utiles

| Touche | Effet |
| --- | --- |
| `H` | Affiche ou masque les matériaux du chantier |
| `J` | Change le chantier suivi |
| `R` | Fait pivoter un schéma pendant son placement |
| `K` | Affiche le chantier posé couche par couche, ou revient au schéma entier |
| `Page haut` / `Page bas` | Monte ou descend d’une couche, une fois ce mode ouvert. `Maj` et la molette font de même. |

### Mettre à jour

Importez le nouveau fichier `.mrpack` de la même façon, puis supprimez l’ancienne instance.

### En cas de problème

| Symptôme | Solution |
| --- | --- |
| Le serveur refuse la connexion | Vérifiez que l’hôte a ajouté votre pseudo à la liste blanche. |
| Un message signale des mods différents | Vérifiez que vous utilisez la même version du pack que le serveur. |
| Le jeu est lent ou se ferme | Augmentez la mémoire allouée à l’instance. |
| Le jeu est en anglais | Choisissez le français dans **Options**, puis **Langue**. |

---

## Mods inclus

| Mod | Rôle | Serveur | Joueur |
| --- | --- | --- | --- |
| Terres brisées 1.12.0 | Le jeu | oui | oui |
| GeckoLib 5.5.3 | Animations des boss | oui | oui |
| Lithostitched 1.8.1 | Biomes des éclats | oui | oui |
| JEI 29.54.0.123 et MezzConfig 0.7.6 | Consultation des recettes | oui | oui |
| Lithium 0.24.7 | Fluidité | oui | oui |
| FerriteCore 9.0.0 | Mémoire | oui | oui |
| ModernFix 5.29.2 | Fluidité | oui | oui |
| spark 1.10.199 | Diagnostic | oui | oui |
| Chunky 1.5.116 | Prégénération du monde | oui | non |
| Fast Backups 0.33.1 | Sauvegardes | oui | non |
| Sodium 0.9.4 | Affichage | non | oui |
| Xaero’s Minimap 26.6.2 | Minicarte | non | oui |
| Xaero’s World Map 1.47.2 | Carte du monde | non | oui |
