#!/usr/bin/env bash
# Crée une clé d'API, écrit son empreinte dans .env et affiche la clé une seule fois.
# L'ancienne clé cesse de fonctionner au prochain `docker compose up -d`.
set -euo pipefail
cd "$(dirname "$0")"
[ -f .env ] || { echo "Copiez d'abord .env.example en .env." >&2; exit 1; }

key=$(openssl rand -hex 16)
hash=$(printf '%s\n' "$key" | openssl passwd -apr1 -stdin)

umask 077
tmp=$(mktemp .env.XXXXXX)
trap 'rm -f "$tmp"' EXIT
grep -v '^BIFURK_AUTH=' .env > "$tmp" || true
# Apostrophes : Compose ne doit pas interpréter les « $ » de l'empreinte.
printf "BIFURK_AUTH='bifurk:%s'\n" "$hash" >> "$tmp"
mv "$tmp" .env

echo "Clé (à noter maintenant, elle n'est gardée nulle part) : $key"
echo "Pour l'appliquer : docker compose up -d"
