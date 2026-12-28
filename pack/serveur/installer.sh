#!/usr/bin/env bash
# Installe le serveur Terres brisées sous Linux.
set -euo pipefail
cd "$(dirname "$0")"

NEOFORGE="@NEOFORGE@"
MEMOIRE="${MEMOIRE:-6G}"
ACCEPTE_EULA=0
for arg in "$@"; do
  case "$arg" in
    --accepte-eula) ACCEPTE_EULA=1 ;;
    --memoire=*) MEMOIRE="${arg#--memoire=}" ;;
    *) echo "Option inconnue : $arg (options : --accepte-eula, --memoire=6G)"; exit 1 ;;
  esac
done

erreur() { echo "Erreur : $*" >&2; exit 1; }

telecharger() {
  if command -v curl >/dev/null 2>&1; then
    curl -fsSL --retry 3 -A "terres-brisees" -o "$2" "$1"
  elif command -v wget >/dev/null 2>&1; then
    wget -q --tries=3 -U "terres-brisees" -O "$2" "$1"
  else
    erreur "installez curl ou wget."
  fi
}

empreinte() { sha512sum "$1" | cut -d' ' -f1; }

command -v java >/dev/null 2>&1 || erreur "Java est introuvable. Installez Java 25."
version=$(java -XshowSettings:properties -version 2>&1 | awk -F'= ' '/java.specification.version/ {print $2}')
[ "${version:-0}" -ge 25 ] 2>/dev/null || erreur "Java 25 ou plus récent est nécessaire (version trouvée : ${version:-inconnue})."
echo "Java $version trouvé."

if [ ! -f "libraries/net/neoforged/neoforge/$NEOFORGE/unix_args.txt" ]; then
  echo "Installation de NeoForge $NEOFORGE..."
  installeur="neoforge-$NEOFORGE-installer.jar"
  telecharger "https://maven.neoforged.net/releases/net/neoforged/neoforge/$NEOFORGE/$installeur" "$installeur"
  java -jar "$installeur" --installServer > installation-neoforge.log 2>&1 || erreur "l'installation de NeoForge a échoué. Consultez installation-neoforge.log."
  rm -f "$installeur" "$installeur.log"
fi
[ -f "libraries/net/neoforged/neoforge/$NEOFORGE/unix_args.txt" ] || erreur "NeoForge n'a pas été installé."
echo "NeoForge $NEOFORGE installé."

mkdir -p mods
while read -r fichier url sha; do
  [ -n "$fichier" ] || continue
  cible="mods/$fichier"
  if [ -f "$cible" ] && [ "$(empreinte "$cible")" = "$sha" ]; then
    echo "Déjà présent : $fichier"
    continue
  fi
  echo "Téléchargement : $fichier"
  telecharger "$url" "$cible.part" || erreur "impossible de télécharger $fichier."
  if [ "$(empreinte "$cible.part")" != "$sha" ]; then
    rm -f "$cible.part"
    erreur "le fichier $fichier est corrompu."
  fi
  mv "$cible.part" "$cible"
done < mods-serveur.txt

if ! grep -q '^-Xmx' user_jvm_args.txt 2>/dev/null; then
  printf -- '-Xms2G\n-Xmx%s\n' "$MEMOIRE" > user_jvm_args.txt
fi
if [ ! -f server.properties ]; then
  cp serveur.properties.modele server.properties
fi

if ! grep -q '^eula=true' eula.txt 2>/dev/null; then
  if [ "$ACCEPTE_EULA" -eq 0 ]; then
    echo
    echo "Pour lancer un serveur Minecraft, vous devez accepter le contrat de licence de Minecraft :"
    echo "https://aka.ms/MinecraftEULA"
    read -r -p "Acceptez-vous ce contrat ? (oui/non) " reponse || reponse=""
    case "$reponse" in
      o|O|oui|Oui|OUI) ACCEPTE_EULA=1 ;;
    esac
  fi
  if [ "$ACCEPTE_EULA" -eq 1 ]; then
    echo "eula=true" > eula.txt
  else
    echo "eula=false" > eula.txt
    erreur "contrat refusé. Relancez installer.sh pour l'accepter."
  fi
fi

echo
echo "Installation terminée. Lancez le serveur avec : ./demarrer.sh"
