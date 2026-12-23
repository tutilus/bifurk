#!/usr/bin/env bash
# Essaie une image du serveur, sans segments : BRouter doit lire le profil « safe », puis signaler la
# tuile manquante. S'il ne trouvait pas le profil, sa réponse serait vide.
set -euo pipefail
image="${1:?image à essayer}"
engine="${CONTAINER_ENGINE:-docker}"

id=$("$engine" run -d --read-only --tmpfs /tmp --cap-drop ALL -p 127.0.0.1::17777 "$image")
trap '"$engine" rm -f "$id" >/dev/null' EXIT
port=$("$engine" port "$id" 17777/tcp | head -1 | sed 's/.*://')
answer=
for _ in $(seq 20); do
  answer=$(curl -s "http://127.0.0.1:$port/brouter?lonlats=3.4616,46.8284%7C3.45,46.83&profile=safe&alternativeidx=0&format=geojson" || true)
  case "$answer" in *"E0_N45.rd5 not found"*) echo "Image $image : démarrage et profils vérifiés."; exit 0 ;; esac
  sleep 1
done
echo "Réponse inattendue : $answer" >&2
"$engine" logs "$id" >&2
exit 1
