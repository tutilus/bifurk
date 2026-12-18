#!/usr/bin/env bash
# Télécharge ou met à jour les segments BRouter (.rd5) depuis brouter.de.
# Ne retélécharge une tuile que si le serveur en a une plus récente (If-Modified-Since).
#
#   ./update-segments.sh                 # tuiles de tiles-dev.txt (développement)
#   ./update-segments.sh tiles-france.txt
#   ./update-segments.sh E0_N45 E5_N45   # tuiles explicites
#
# Cron hebdomadaire (VPS), par exemple le lundi à 4 h :
#   0 4 * * 1  cd /chemin/bifurk/server && ./update-segments.sh tiles-france.txt >> segments.log 2>&1
set -euo pipefail
cd "$(dirname "$0")"

BASE_URL="${BROUTER_SEGMENTS_URL:-https://brouter.de/brouter/segments4}"
DEST="segments4"
mkdir -p "$DEST"

tiles=()
if [ $# -eq 0 ]; then set -- tiles-dev.txt; fi
for arg in "$@"; do
    if [ -f "$arg" ]; then
        while read -r t _; do [[ -z "$t" || "$t" == \#* ]] || tiles+=("$t"); done < "$arg"
    else
        tiles+=("$arg")
    fi
done

for t in "${tiles[@]}"; do
    [[ "$t" =~ ^[EW][0-9]+_[NS][0-9]+$ ]] || { echo "Tuile invalide : $t" >&2; exit 1; }
    f="$DEST/$t.rd5"
    tmp="$f.part"
    cond=()
    [ -f "$f" ] && cond=(-z "$f")
    code=$(curl -fsSL --retry 3 -R "${cond[@]}" -o "$tmp" -w '%{http_code}' "$BASE_URL/$t.rd5")
    if [ "$code" = "200" ] && [ -s "$tmp" ]; then
        mv -f "$tmp" "$f"
        echo "$(date -Is) $t mise à jour ($(du -h "$f" | cut -f1))"
    else
        rm -f "$tmp"
        echo "$(date -Is) $t déjà à jour (HTTP $code)"
    fi
done
# BRouter relit les fichiers .rd5 à chaque requête : pas de redémarrage nécessaire.
