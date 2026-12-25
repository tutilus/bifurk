#!/usr/bin/env bash
# Compile l'APK optimisé, vérifie sa signature et le range dans build/apk/. Utilisé en local et par la CI.
# Les options sont passées à Gradle, par exemple -Pbifurk.abi=x86_64 pour l'émulateur.
set -euo pipefail
cd "$(dirname "$0")/.."

DIR="${BIFURK_SIGNING_DIR:-$HOME/.config/bifurk}"
if [ ! -f "$DIR/release.p12" ] || [ ! -f "$DIR/release.password" ]; then
  echo "Aucune clé de signature dans $DIR : lancez d'abord « task apk:key »." >&2
  exit 1
fi

./gradlew assembleRelease "$@"
version="$(sed -n 's/^val appVersion = "\(.*\)".*/\1/p' app/build.gradle.kts)"
mkdir -p build/apk
out="build/apk/bifurk-$version.apk"
cp app/build/outputs/apk/release/app-release.apk "$out"
"$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --print-certs "$out" | grep 'SHA-256'
ls -lh "$out"
