#!/usr/bin/env bash
# Attend qu'Android ait fini de démarrer, puis installe et lance Bifurk. À lancer depuis `nix develop`.
# (adb voit l'émulateur bien avant que le gestionnaire de paquets soit prêt : installer trop tôt
# donne « cmd: Can't find service: package ».)
set -euo pipefail
cd "$(dirname "$0")/.."

echo "Attente de l'appareil…"
adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] \
  && adb shell service check package 2>/dev/null | grep -q found; do
  sleep 2
done
echo "Android est prêt."

./gradlew installDebug
adb shell am start -n fr.bifurk.debug/fr.bifurk.MainActivity >/dev/null
echo "Bifurk est lancé."
