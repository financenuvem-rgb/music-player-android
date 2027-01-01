#!/usr/bin/env bash
# Instala o APK entregue antes, cria uma lista e um ajuste, instala o APK novo por cima e confere que os dois ficaram.
set -euo pipefail
PKG=com.musicplayer.app
DB=/data/data/$PKG/databases/music.db
PREFS=/data/data/$PKG/files/datastore/user_preferences.json
ANTIGO=$(find antigo -name app-play-debug.apk | head -1)
NOVO=$(find novo -name app-play-debug.apk | head -1)

abrir() { adb shell am start -W -n $PKG/.MainActivity; sleep 12; adb shell pidof $PKG; adb shell am force-stop $PKG; sleep 2; }
versao() { adb shell dumpsys package $PKG | grep -m1 versionCode; }

# Logo depois de ligar, o emulador às vezes ainda recusa a conexão.
for tentativa in 1 2 3 4 5; do adb wait-for-device; adb root && break; [ "$tentativa" = 5 ] && exit 1; sleep 5; done
adb wait-for-device; sleep 3
adb install -g "$ANTIGO"
versao; abrir
adb shell "sqlite3 $DB \"INSERT INTO playlist(name,type,createdAt,updatedAt) VALUES('Lista do teste','manual',1,1)\""
adb shell "run-as $PKG sh -c 'mkdir -p files/datastore; echo {\\\"themeMode\\\":\\\"DARK\\\"} > files/datastore/user_preferences.json'"
adb shell cat $PREFS

# Sem desinstalar. Falha aqui se a assinatura mudar ou o versionCode cair.
adb install -r "$NOVO"
versao; abrir
LISTA=$(adb shell "sqlite3 $DB \"SELECT name FROM playlist WHERE type='manual'\"" | tr -d '\r')
AJUSTES=$(adb shell cat $PREFS)
echo "lista depois: $LISTA"; echo "ajustes depois: $AJUSTES"
[ "$LISTA" = "Lista do teste" ]
echo "$AJUSTES" | grep -q DARK
echo "Atualizou por cima com lista e ajustes preservados."
