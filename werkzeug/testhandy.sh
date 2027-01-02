#!/bin/sh
# Stummes Test-Handy am Laptop (Emulator blatt35, Port 5580). Ersetzt seit 2.1.2027 die Tipp-Läufe am Mudita.
# Jeder Befehl geht nur an emulator-5580, NIE an den Mudita. Ablage: .geraet/testhandy/ (nicht im Repo, zeigt Jans Songs).
#
#   sh werkzeug/testhandy.sh start      Emulator starten (bleibt im Vordergrund, also im Hintergrund aufrufen; Ende verwirft alles)
#   sh werkzeug/testhandy.sh bereit     danach einmal: warten, Bildschirm wie am Mudita, App + Nachspiel aufspielen, Testdaten, öffnen
#   … apk | daten | auf | zu            einzeln. daten = Kopie der neuesten .geraet/bestand-*.json, stille WAVs, alle Haken weg
#   … tour blatt.png "name|k; p 1; t 375 64" …   tippen und fotografieren in einem Rutsch, alle Fotos auf einem Blatt
#                                       k = Zurück-Taste, t X Y = Tipp, l X Y = lang, w X Y X2 Y2 = wischen, p N = N Sekunden warten.
#                                       Nach jedem Seitenwechsel p 1: 0,7 s lang zählt dort absichtlich kein Tipp (Tippsperre).
#   … wo                                alles Antippbare mit Koordinaten (den gezeichneten Liedtext sieht es nicht)
#   … spiel ablaeufe [Name]             Abläufe aus Nachspiel.kt, alle oder nur die, die so heißen
#   … spiel sturm SAAT [SEKUNDEN]       Tipp-Sturm; vor einer neuen Fassung mehrere Saaten, eine allein übersieht Seltenes
#   … affe SAAT [TIPPS]                 zufällige Finger samt Zurück-Taste auf der echten Oberfläche, zählt Abstürze
#   … tasten                            auf jeder Seite mit Tastatur tippen: Feld zu sehen, EIN Druck zur Setliste, Text noch da (rund 1,5 Minuten)
set -u
export MSYS_NO_PATHCONV=1
R="$(cd "$(dirname "$0")/.." && pwd -W)"
SDK="$LOCALAPPDATA/Android/Sdk"
P=show.jangregersen.buehne
T=/data/local/tmp/triktrak
O="$R/.geraet/testhandy"; mkdir -p "$O/fotos"
adbe() { "$SDK/platform-tools/adb.exe" -s emulator-5580 "$@"; }
abstuerze() { adbe logcat -d | grep -A12 "FATAL EXCEPTION\|ANR in $P" | head -24; }

apk() {
  adbe install -r -g "$R/app/build/outputs/apk/debug/app-debug.apk" 2>&1 | tail -1
  adbe install -r -g "$R/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk" 2>&1 | tail -1
}
daten() {
  adbe shell "am force-stop $P; rm -rf $T"
  node "$R/werkzeug/testhandy.js" daten "$(ls -t "$R"/.geraet/bestand-*.json | head -1)" "$O/daten" || return 1
  adbe push "$O/daten" $T > /dev/null && adbe shell "sh $T/aussen.sh; run-as $P sh $T/innen.sh"
}
auf() { adbe shell "monkey -p $P -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1"; }

case "${1:-}" in
  start) cd "$SDK" && exec emulator/emulator.exe -avd blatt35 -port 5580 -read-only -no-window -no-audio -no-boot-anim -no-snapshot-save ;;
  bereit)
    adbe wait-for-device
    until [ "$(adbe shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do sleep 2; done
    # Der Mudita hat oben 48 px Statuszeile, der App bleiben 480×752. Ohne das fehlt am Gerät später eine Zeile.
    adbe shell "wm size 480x752; wm density 213"; apk; adbe shell "cmd notification allow_dnd $P"; daten; auf ;;
  apk) apk ;;
  daten) daten ;;
  auf) auf ;;
  zu) adbe shell am force-stop $P ;;
  wo) adbe exec-out uiautomator dump --compressed /dev/tty 2>/dev/null > "$O/wo.xml"; node "$R/werkzeug/testhandy.js" wo "$O/wo.xml" ;;
  tour)
    ziel=$2; shift 2; namen=""; F=/data/local/tmp/tour
    b="k() { input keyevent 4; }; t() { input tap \$1 \$2; }; l() { input swipe \$1 \$2 \$1 \$2 800; }; w() { input swipe \$1 \$2 \$3 \$4 200; }; p() { sleep \$1; }; rm -rf $F; mkdir -p $F;"
    for s in "$@"; do n=${s%%|*}; b="$b ${s#*|}; sleep 0.9; screencap -p $F/$n.png;"; namen="$namen $n"; done
    adbe shell "$b" 2>&1 | head -5
    for n in $namen; do adbe pull $F/$n.png "$O/fotos/$n.png" > /dev/null 2>&1; done
    C:/Users/HUAWEI/SongBauerC/python/python.exe -I "$R/werkzeug/testhandy-blatt.py" "$O/fotos" "$ziel" $namen ;;
  spiel)
    was=$2; log="$O/spiel-$was-${3:-alle}.log"; daten > /dev/null; adbe logcat -c
    case $was in
      ablaeufe) set -- ${3:+-e nur "$(printf %s "$3" | sed 's/ /\\ /g')"} ;;
      *) set -- -e saat "${3:-1}" -e dauer "${4:-50}" ;;
    esac
    adbe shell am instrument -w -e was "$was" "$@" $P.test/$P.Nachspiel > "$log" 2>&1
    abstuerze >> "$log"; grep -i "fehler\|FATAL\|ANR in" "$log" | tail -12; echo "$log" ;;
  affe)
    log="$O/affe-$2.log"; adbe logcat -c
    adbe shell "monkey -p $P -c android.intent.category.LAUNCHER -s $2 --throttle 110 --pct-touch 74 --pct-motion 4 --pct-majornav 18 --pct-syskeys 0 --pct-nav 0 --pct-trackball 0 --pct-appswitch 0 --pct-flip 0 --pct-rotation 0 --pct-pinchzoom 0 --pct-anyevent 4 ${3:-450}" > "$log" 2>&1
    echo "Saat $2: $(grep -c 'CRASH\|NOT RESPONDING' "$log") Abstürze · $(grep 'Events injected\|aborted' "$log" | tr '\n' ' ')"; abstuerze ;;
  tasten) daten > /dev/null; auf; sleep 3; node "$R/werkzeug/testhandy.js" tasten "$SDK/platform-tools/adb.exe" "$O/daten/bestand.json" ;;
  *) sed -n 2,15p "$0"; exit 1 ;;
esac
