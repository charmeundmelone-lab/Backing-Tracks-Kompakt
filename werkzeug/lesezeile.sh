#!/bin/sh
# Foto-Test der festen Lesezeile (4.12.): zeigt die Probe-Bühne eines Songs an festen Stellen,
# ohne dass der Song läuft, und macht je ein Foto nach .geraet/lesezeile/.
#
#   sh werkzeug/lesezeile.sh SONGID MS [MS ...]    z. B. sh werkzeug/lesezeile.sh 39 10000 30000
#   sh werkzeug/lesezeile.sh ende                  Probe schließen, test-leise weg
#
# Braucht eine App ab 4.12. Legt files/test-leise an (Lautstärke bleibt, keine Ruhe), nur dann
# reagiert die App auf files/test-lesezeile. Jans Daten werden nicht geändert.
cd "$(dirname "$0")/.." || exit 1
ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
D="-s LD20241004967"
PKG=show.jangregersen.buehne
OUT=.geraet/lesezeile
mkdir -p "$OUT"
export MSYS_NO_PATHCONV=1
schreib() { "$ADB" $D shell "run-as $PKG sh -c 'echo $1 > files/test-lesezeile'"; }

if [ "$1" = ende ]; then
  schreib ende; sleep 2
  "$ADB" $D shell "run-as $PKG rm -f files/test-leise files/test-lesezeile"
  echo "Probe zu, test-leise weg"; exit 0
fi

id=$1; shift
"$ADB" $D shell "run-as $PKG touch files/test-leise"
erste=1
for ms in "$@"; do
  schreib "$id $ms"
  if [ $erste = 1 ]; then sleep 5; erste=0; else sleep 2; fi
  "$ADB" $D exec-out screencap -p > "$OUT/$id-$ms.png"
  echo "$OUT/$id-$ms.png"
done
