#!/usr/bin/env bash
# Démarre le serveur Terres brisées sous Linux.
cd "$(dirname "$0")"
ARGS="libraries/net/neoforged/neoforge/@NEOFORGE@/unix_args.txt"
if [ ! -f "$ARGS" ]; then
  echo "Lancez d'abord ./installer.sh"
  exit 1
fi
exec java @user_jvm_args.txt @"$ARGS" nogui "$@"
