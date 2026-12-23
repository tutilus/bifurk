#!/usr/bin/env bash
# Vérifie un serveur déployé : clé exigée, envoi de profils fermé, calcul avec un profil de Bifurk.
#   ./check.sh https://routage.exemple.fr      # demande la clé (ou variable BIFURK_KEY)
set -euo pipefail
url="${1:?adresse du serveur}"; url="${url%/}"
if [ -z "${BIFURK_KEY:-}" ]; then read -rsp "Clé : " BIFURK_KEY; echo; fi
# Trajet de 1,5 km à Decize, dans la tuile de développement comme dans celles de France.
route="$url/brouter?lonlats=3.4616,46.8284%7C3.4500,46.8300&profile=safe&alternativeidx=0&format=geojson"
failed=0

# La clé passe par l'entrée standard : elle n'apparaît pas dans la liste des processus.
request() { # clé, options curl…
  local key="$1"; shift
  if [ -n "$key" ]; then printf 'user = "bifurk:%s"\n' "$key"; fi |
    curl -sS -o /dev/null -w '%{http_code}' --max-time 90 ${CURL_OPTS:-} -K - "$@" || true
}
expect() { # libellé, code attendu, code reçu
  if [ "$2" = "$3" ]; then echo "ok      $1"; else echo "ÉCHEC   $1 : $3 au lieu de $2"; failed=1; fi
}
expect "sans clé, refusé" 401 "$(request "" "$route")"
expect "mauvaise clé, refusée" 401 "$(request "fausse" "$route")"
expect "avec la clé, itinéraire calculé" 200 "$(request "$BIFURK_KEY" "$route")"
expect "envoi de profil fermé, même avec la clé" 404 "$(request "$BIFURK_KEY" -X POST --data 'x' "$url/brouter/profile")"
exit $failed
