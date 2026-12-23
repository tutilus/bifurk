#!/usr/bin/env bash
# Crée une clé d'API et son empreinte. Rien n'est enregistré : noter la clé tout de suite.
set -euo pipefail
key=$(openssl rand -hex 16)
echo "Clé, à saisir dans l'application :"
echo "  $key"
echo "Empreinte, pour la liste « users » du middleware basicAuth de Traefik :"
printf '  "bifurk:%s"\n' "$(printf '%s\n' "$key" | openssl passwd -apr1 -stdin)"
