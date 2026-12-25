#!/usr/bin/env bash
# Crée la clé qui signe l'APK, hors du dépôt. À lancer une seule fois, depuis `nix develop`.
# Une clé perdue ne se remplace pas : Android refuse une mise à jour signée par une autre clé.
set -euo pipefail

DIR="${BIFURK_SIGNING_DIR:-$HOME/.config/bifurk}"
STORE="$DIR/release.p12"
PASSWORD="$DIR/release.password"
if [ -e "$STORE" ] || [ -e "$PASSWORD" ]; then
  echo "Une clé existe déjà dans $DIR : rien n'a été modifié." >&2
  exit 1
fi

umask 077
mkdir -p "$DIR"
head -c 24 /dev/urandom | base64 | tr -d '/+=\n' > "$PASSWORD"
keytool -genkeypair -storetype PKCS12 -keystore "$STORE" -storepass:file "$PASSWORD" \
  -alias bifurk -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=Bifurk" 2>/dev/null

cat <<EOF
Clé créée :
  $STORE
  $PASSWORD

1. Sauvegardez ces deux fichiers ailleurs que sur cette machine (gestionnaire de mots de passe).
2. Pour la CI, ajoutez deux secrets au dépôt GitHub (Settings → Secrets and variables → Actions) :
     APK_KEY           résultat de : base64 -w0 "$STORE"
     APK_KEY_PASSWORD  contenu de  : $PASSWORD
EOF
