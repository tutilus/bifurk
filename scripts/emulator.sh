#!/usr/bin/env bash
# Lance l'émulateur de développement avec le GPU de la machine. À lancer depuis `nix develop`.
#
#   scripts/emulator.sh            # GPU NVIDIA s'il existe (équivalent de prime-run), sinon Intel/Mesa
#   scripts/emulator.sh --intel    # GPU intégré (moins de chauffe et de consommation)
#   scripts/emulator.sh --soft     # rendu logiciel, en dernier recours (lent)
#   scripts/emulator.sh -- <options de l'émulateur>   # ex. -- -no-window
#
# Pourquoi : l'émulateur fourni par Nix ne trouve pas, seul, les pilotes graphiques d'une distribution
# qui n'est pas NixOS (Vulkan : VK_ERROR_INCOMPATIBLE_DRIVER, « Could not start renderer »).
# On lui indique les pilotes du système (/usr/share/vulkan, /usr/share/glvnd, /usr/lib).
set -euo pipefail

AVD="${AVD:-bifurk}"
GPU=auto
EXTRA=()
while [ $# -gt 0 ]; do
  case "$1" in
    --intel) GPU=intel ;;
    --nvidia) GPU=nvidia ;;
    --soft) GPU=soft ;;
    --) shift; EXTRA=("$@"); break ;;
    *) echo "option inconnue : $1" >&2; exit 2 ;;
  esac
  shift
done

ICD=/usr/share/vulkan/icd.d
EGL=/usr/share/glvnd/egl_vendor.d
if [ "$GPU" = auto ]; then
  if [ -f "$ICD/nvidia_icd.json" ]; then GPU=nvidia; elif [ -d "$ICD" ]; then GPU=intel; else GPU=host; fi
fi

case "$GPU" in
  nvidia)
    export __NV_PRIME_RENDER_OFFLOAD=1 __VK_LAYER_NV_optimus=NVIDIA_only __GLX_VENDOR_LIBRARY_NAME=nvidia
    export VK_ICD_FILENAMES="$ICD/nvidia_icd.json" __EGL_VENDOR_LIBRARY_FILENAMES="$EGL/10_nvidia.json"
    export LD_LIBRARY_PATH=/usr/lib
    MODE=host ;;
  intel)
    export VK_ICD_FILENAMES="$(ls "$ICD"/intel_icd*.json "$ICD"/radeon_icd*.json 2>/dev/null | head -1)"
    export __EGL_VENDOR_LIBRARY_FILENAMES="$EGL/50_mesa.json"
    export LD_LIBRARY_PATH=/usr/lib
    MODE=host ;;
  host) MODE=host ;;          # NixOS : rien à indiquer
  soft) MODE=swiftshader_indirect ;;
esac

echo "Émulateur « $AVD », GPU : $GPU"
exec emulator -avd "$AVD" -gpu "$MODE" "${EXTRA[@]}"
