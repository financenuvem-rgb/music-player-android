#!/usr/bin/env bash
# Coleta registros de medição do R1 via adb (ver docs/roteiros/R1-medicoes.md).
# Uso: tools/medir-r1.sh <etapa> [arquivo-saida]
#   info       dados do aparelho (modelo, Android, HyperOS, armazenamento)
#   logs       salva os registros MP-Probe do app (indexação, busca, EQ, underruns)
#   bateria-ini zera as estatísticas de bateria antes de um teste de 2 h
#   bateria-fim salva batterystats e bugreport para o Battery Historian
#   contar     quantas faixas o MediaStore tem indexadas
set -euo pipefail
PKG=com.musicplayer.app
ETAPA=${1:?etapa}; SAIDA=${2:-"r1-$ETAPA-$(date +%Y%m%d-%H%M%S).txt"}
case "$ETAPA" in
  info)
    {
      echo "modelo=$(adb shell getprop ro.product.model)"
      echo "fabricante=$(adb shell getprop ro.product.manufacturer)"
      echo "android=$(adb shell getprop ro.build.version.release) sdk=$(adb shell getprop ro.build.version.sdk)"
      echo "hyperos=$(adb shell getprop ro.mi.os.version.name) $(adb shell getprop ro.mi.os.version.incremental)"
      echo "build=$(adb shell getprop ro.build.fingerprint)"
      echo "ram=$(adb shell cat /proc/meminfo | head -1)"
      echo "armazenamento=$(adb shell getprop ro.boot.storage_type 2>/dev/null)"
      echo "app=$(adb shell dumpsys package $PKG | grep -m1 versionName)"
      echo "efeitos_audio:"; adb shell dumpsys media.audio_flinger | grep -iE "effect|Dirac|Dolby|misound" | head -40
    } | tee "$SAIDA" ;;
  logs) adb logcat -d -v time -s MP-Probe | tee "$SAIDA" ;;
  bateria-ini) adb shell dumpsys batterystats --reset; adb shell dumpsys batterystats --enable full-wake-history; echo "zerado $(date)";;
  bateria-fim) adb shell dumpsys batterystats > "$SAIDA"; adb bugreport "${SAIDA%.txt}-bugreport.zip"; echo "salvo $SAIDA";;
  contar) adb shell content query --uri content://media/external/audio/media --projection _id | grep -c "Row:" ;;
  *) echo "etapa desconhecida"; exit 1;;
esac
