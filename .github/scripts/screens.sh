#!/bin/bash
# Test sur une télé Android virtuelle : installe l'appli, prend des captures, teste le nettoyage.
set -x
OUT=screens
mkdir -p $OUT
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
key() { adb shell input keyevent "$1"; sleep "${2:-2}"; }

adb root || true
sleep 3
adb install -r app/build/outputs/apk/release/app-release.apk 2>&1 | tee $OUT/install.txt
adb logcat -c

adb shell am start -n ca.accueiltv.app/.MainActivity
sleep 10
shot 1-accueil
key KEYCODE_DPAD_RIGHT
shot 2-focus-youtube
key KEYCODE_DPAD_DOWN
shot 3-focus-boutons
key KEYCODE_DPAD_CENTER 6
shot 4-toutes-les-applis
key KEYCODE_BACK 4
key KEYCODE_DPAD_RIGHT 1
key KEYCODE_DPAD_RIGHT 1
key KEYCODE_DPAD_CENTER 6
shot 5-confidentialite
key KEYCODE_DPAD_CENTER 4
shot 6-association
adb forward tcp:18080 tcp:8080
curl -s --max-time 10 http://127.0.0.1:18080/ > $OUT/page-telephone.html || true
adb tcpip 5555 || true
sleep 8
adb wait-for-device
adb devices
adb shell "netstat -ltn 2>/dev/null | grep 5555" > $OUT/port.txt || true
key KEYCODE_DPAD_DOWN 1
key KEYCODE_DPAD_CENTER 14
shot 7a-apres-clic
key KEYCODE_DPAD_RIGHT 1
shot 7b
key KEYCODE_DPAD_CENTER 8
shot 7c
key KEYCODE_DPAD_DOWN 1
shot 7d
key KEYCODE_DPAD_CENTER 30
shot 7e-nettoyage
adb shell settings get global private_dns_specifier > $OUT/etat.txt
adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME >> $OUT/etat.txt
adb shell pm list packages -d >> $OUT/etat.txt
key KEYCODE_HOME 6
shot 8-bouton-accueil

adb logcat -d > $OUT/logcat.txt
grep -n -A30 "FATAL EXCEPTION" $OUT/logcat.txt > $OUT/plantages.txt || echo "aucun plantage" > $OUT/plantages.txt
exit 0
