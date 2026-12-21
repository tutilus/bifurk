#!/usr/bin/env bash
# Crée (ou recrée) l'AVD de développement « bifurk » : image AOSP Android 15 sans services Google,
# GPU de l'hôte, 4 Go de RAM, 4 cœurs, Quick Boot. À lancer depuis `nix develop`.
set -euo pipefail

NAME="${1:-bifurk}"
ABI="x86_64"
[ "$(uname -m)" = "aarch64" ] && ABI="arm64-v8a"
IMAGE="system-images;android-35;default;$ABI"

: "${ANDROID_HOME:?lancez ce script depuis nix develop}"
AVDMANAGER="$(ls "$ANDROID_HOME"/cmdline-tools/*/bin/avdmanager | head -1)"

echo no | "$AVDMANAGER" create avd --force --name "$NAME" --package "$IMAGE" --device pixel_6

CONFIG="$HOME/.android/avd/$NAME.avd/config.ini"
set_opt() { # remplace ou ajoute une clé du config.ini
  if grep -q "^$1=" "$CONFIG"; then sed -i "s|^$1=.*|$1=$2|" "$CONFIG"; else echo "$1=$2" >> "$CONFIG"; fi
}
set_opt hw.gpu.enabled yes
set_opt hw.gpu.mode host
set_opt hw.ramSize 4G
set_opt hw.cpu.ncore 4
set_opt hw.keyboard yes
set_opt fastboot.forceFastBoot yes
set_opt fastboot.forceColdBoot no

echo "AVD « $NAME » prêt. Lancement : emulator -avd $NAME &"
echo "Fermez l'émulateur par sa croix pour enregistrer l'état : les démarrages suivants sont rapides."
