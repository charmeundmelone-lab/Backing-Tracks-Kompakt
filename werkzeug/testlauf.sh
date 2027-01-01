#!/bin/sh
# Testlauf für TrikTrak (15.11., Jans Wunsch: "Testen muss schneller gehen").
#
#   sh werkzeug/testlauf.sh bauen          Tests (App + Werkstatt) und App bauen
#   sh werkzeug/testlauf.sh installieren   Mudita-Daten sichern, App installieren, Daten vergleichen,
#                                          danach „Bitte nicht stören“ zurückgeben (GERÄTE-REGEL: nur mit Jans Ja im Chat)
#   sh werkzeug/testlauf.sh wartend        wie installieren, aber erst nach 3 min ohne Musik (Jan spielt evtl.)
#   sh werkzeug/testlauf.sh ablauf         Bedienung am Mudita im TESTMODUS durchspielen: eigene
#                                          Spielwiese (Gig "Testlauf"), Jans Daten bleiben unberührt.
#                                          Fotos + Bericht nach .geraet/testlauf/ (uebersicht.html)
#   sh werkzeug/testlauf.sh alles          bauen, dann ablauf (installiert NICHT)
#   sh werkzeug/testlauf.sh schnell        bauen, installieren, ablauf in einem Rutsch (nur mit Jans Ja)
#
# Der Ablauf bricht sofort ab, wenn TrikTrak gerade einen Song spielt, wenn eine andere App nach
# vorne kommt (Jan benutzt den Mudita) oder wenn der Bildschirm gesperrt ist. Am Ende werden
# Jans Daten (bestand.json) vorher/nachher Byte für Byte verglichen.
set -u
# Umlaute beim Vergleichen (grep -i) richtig behandeln.
export LC_ALL=C.UTF-8
R="$(cd "$(dirname "$0")/.." && pwd)"
ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
D="-s LD20241004967"
PKG=show.jangregersen.buehne
G="sh $R/werkzeug/geraet.sh"
O="$R/.geraet/testlauf"
export JAVA_HOME="${JAVA_HOME:-/c/Program Files/Android/Android Studio/jbr}"

adbs() { MSYS_NO_PATHCONV=1 "$ADB" $D "$@"; }
runas() { adbs shell run-as $PKG "$@"; }
sichern() { adbs exec-out run-as $PKG cat files/bestand.json > "$1"; }
# Spielt TrikTrak gerade hörbar? (Der Wiedergabe-Dienst bleibt auch nach dem Anhalten bestehen,
# darum zählt nur eine Tonausgabe von TrikTraks Nutzerkennung im Zustand "started".)
spielt() {
  uid=$(adbs shell dumpsys package $PKG | grep -m1 -oE "userId=[0-9]+" | cut -d= -f2)
  # Die stille Show-Spur (audio/Stille.kt, CONTENT_TYPE_UNKNOWN) zählt nicht, nur Musik.
  adbs shell dumpsys audio | grep "AudioPlaybackConfiguration" | grep "u/pid:$uid/" | grep "state:started" | grep -q "CONTENT_TYPE_MUSIC"
}
vorne() { adbs shell dumpsys window | grep mCurrentFocus | grep -q $PKG; }

bauen() {
  echo "== Tests und Bau"
  (cd "$R" && ./gradlew --no-daemon -q :app:testDebugUnitTest :werkstatt:test :app:assembleDebug) || { echo "BAU FEHLGESCHLAGEN"; exit 1; }
  echo "OK    Tests grün, App gebaut"
}

installieren() {
  echo "== Installieren"
  timeout 10 "$ADB" $D wait-for-device 2>/dev/null || { echo "GERAET NICHT ERREICHBAR"; exit 2; }
  if spielt; then echo "ABBRUCH: TrikTrak spielt gerade einen Song."; exit 3; fi
  stempel=$(date +%Y-%m-%d-%H%M)
  sichern "$R/.geraet/bestand-$stempel-vor-install.json"
  # Ohne lesbare Sicherung wird nicht installiert (1.1.2027). Rückweg auf eine ältere Fassung: adb install -r -d <apk>,
  # nie deinstallieren, damit wären Jans Daten weg.
  grep -q '"songs"' "$R/.geraet/bestand-$stempel-vor-install.json" || { echo "ABBRUCH: Die Sicherung vom Mudita ist leer oder nicht lesbar. Es wurde nichts installiert."; exit 4; }
  # Windows-Pfad nötig: adbs schaltet die Pfad-Umwandlung von Git-Bash aus.
  apk=$(cygpath -w "$R/app/build/outputs/apk/debug/app-debug.apk")
  davor=$(adbs shell dumpsys window | grep -m1 mCurrentFocus)
  erg=$(adbs install -r "$apk" 2>&1 | tail -1)
  case "$erg" in Success*) echo "OK    App installiert" ;; *) echo "INSTALLATION FEHLGESCHLAGEN: $erg" ;; esac
  sichern "$O-nach-install.json"
  if cmp -s "$R/.geraet/bestand-$stempel-vor-install.json" "$O-nach-install.json"; then echo "OK    Jans Daten nach dem Installieren unverändert"; else echo "ACHTUNG: Daten weichen ab"; fi
  rm -f "$O-nach-install.json"
  # 1.1.2027: Schreibt Jan gerade in einer anderen App (WhatsApp …), bleibt sein Bildschirm, wie er ist. Zu richten gibt
  # es nichts, solange „Bitte nicht stören“ aus ist.
  case "$davor" in
    *"$PKG"*|*[Ll]auncher*|*inkos*|*NotificationShade*|*null*|"") ;;
    *) if adbs shell dumpsys notification | grep -q "mZenMode=ZEN_MODE_OFF"; then
         echo "OK    „Bitte nicht stören“ ist aus. TrikTrak nicht geöffnet, vorne ist eine andere App."; return
       fi ;;
  esac
  # Lehre 27.11.: Die Installation beendet TrikTrak hart. Lief vorher eine Show, bleibt „Bitte nicht
  # stören“ an (Anrufe stumm). Einmal öffnen und mit Home verlassen gibt die alte Einstellung zurück.
  adbs shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
  ping -n 7 127.0.0.1 >/dev/null 2>&1 || sleep 6
  adbs shell input keyevent 3
  ping -n 4 127.0.0.1 >/dev/null 2>&1 || sleep 3
  if adbs shell dumpsys notification | grep -q "mZenMode=ZEN_MODE_OFF"; then echo "OK    „Bitte nicht stören“ ist aus"
  else echo "ACHTUNG: „Bitte nicht stören“ ist noch an – nachsehen"; fi
}

# Baut Jan gerade an einem Set? Dann wurde bestand.json in der letzten Minute gespeichert (1.1.2027). Das Installieren
# beendet TrikTrak hart, seine letzte Änderung wäre weg.
baut() {
  set -- $(adbs shell "date +%s; run-as $PKG stat -c %Y files/bestand.json" | tr -d '\r')
  [ $# = 2 ] && [ $(($1 - $2)) -lt 60 ]
}

# installieren erst, wenn 3 Minuten am Stück keine Musik lief (länger als die längste Pause zwischen
# zwei Songs, 2 min): so wird nie ein laufendes Set mit Automatik abgebrochen. Wartet höchstens 60 min.
wartend() {
  still=0; ende=$(( $(date +%s) + 3600 ))
  while [ "$(date +%s)" -lt $ende ]; do
    # Fehlt der Mudita (Kabel ab), zählt das nicht als Stille (27.11. am Gerät gesehen).
    if ! "$ADB" devices | grep -q "LD20241004967.*device"; then still=0
    elif spielt || baut; then still=0; else still=$((still + 15)); fi
    if [ $still -ge 180 ]; then echo "3 min still um $(date +%H:%M)"; installieren; return; fi
    sleep 15
  done
  echo "In einer Stunde nie 3 Minuten still: NICHT installiert."
}

# ── Ablauf ───────────────────────────────────────────────────────────────────

N=0; FEHLER=0; BERICHT=""
texte() { $G texte 2>/dev/null; }

# warte VERSUCHE TEXT…: bis alle Texte sichtbar sind (Groß/klein egal). Ein Versuch ≈ 1–2 s.
warte() {
  v=$1; shift
  while [ "$v" -gt 0 ]; do
    T=$(texte); ok=1
    for x in "$@"; do printf '%s\n' "$T" | grep -qiF -- "$x" || { ok=0; break; }; done
    [ $ok = 1 ] && return 0
    v=$((v - 1))
  done
  return 1
}

abbruch() { echo "ABBRUCH: $1"; aufraeumen; bericht; exit 4; }

tippe() {
  vorne || abbruch "TrikTrak ist nicht vorne (Jan benutzt den Mudita oder er ist gesperrt)."
  $G tap "$1" "${2:-0}" >/dev/null || { echo "FEHLT Knopf „$1“"; FEHLER=$((FEHLER + 1)); BERICHT="$BERICHT|FEHLT Knopf $1"; return 1; }
}

# Zweimal tippen (Beenden): der zweite Tipp sofort auf dieselbe Stelle, ohne neu zu suchen.
tippe_zweimal() {
  vorne || abbruch "TrikTrak ist nicht vorne."
  xy=$($G tap "$1" | sed -n 's/^tap .* @ //p')
  [ -n "$xy" ] || { echo "FEHLT Knopf „$1“"; FEHLER=$((FEHLER + 1)); return 1; }
  $G xy $xy >/dev/null
}

# wische "Text" rechts|links: über die Zeile mit diesem Text wischen (Hauptbildschirm).
wische() {
  vorne || abbruch "TrikTrak ist nicht vorne."
  $G wisch "$1" "$2" >/dev/null || { echo "FEHLT Zeile „$1“"; FEHLER=$((FEHLER + 1)); BERICHT="$BERICHT|FEHLT Zeile $1"; return 1; }
}

# lange "Text": lange auf die Zeile mit diesem Text drücken (Einstellungen).
lange() {
  vorne || abbruch "TrikTrak ist nicht vorne."
  $G lang "$1" >/dev/null || { echo "FEHLT Zeile „$1“"; FEHLER=$((FEHLER + 1)); BERICHT="$BERICHT|FEHLT Zeile $1"; return 1; }
}

# pruefe NAME VERSUCHE TEXT…: warten, Foto, Ergebnis merken.
pruefe() {
  name=$1; shift; v=$1; shift
  N=$((N + 1)); bild=$(printf '%02d-%s' $N "$name")
  if warte "$v" "$@"; then erg="OK   "; else erg="FEHLT"; FEHLER=$((FEHLER + 1)); fi
  adbs exec-out screencap -p > "$O/$bild.png"
  echo "$erg $name"; [ "$erg" = "FEHLT" ] && echo "      erwartet: $*"
  BERICHT="$BERICHT|$erg|$bild|$name|$*"
}

aufraeumen() {
  # Nie mitten in einem Song beenden: erst anhalten (Pause-Knopf), dann App schließen.
  if spielt && vorne; then $G tap "Pause" >/dev/null 2>&1; fi
  # Erst Home: TrikTrak verlässt sich normal und gibt dabei "Bitte nicht stören" und die
  # Lautstärke zurück. (Lehre 15.11.: Ein hartes force-stop ließ "Bitte nicht stören" an,
  # Anrufe kamen nicht mehr durch.) Erst danach hart beenden.
  adbs shell input keyevent 3
  ping -n 3 127.0.0.1 >/dev/null 2>&1 || sleep 2
  adbs shell am force-stop $PKG
  runas cp files/protokoll-test.txt files/protokoll-test-letzter.txt 2>/dev/null
  adbs exec-out run-as $PKG cat files/protokoll-test.txt > "$O/protokoll-test.txt" 2>/dev/null
  runas rm -f files/testmodus files/test-leise files/test-bestand.json files/protokoll-test.txt files/letztes-set-test.txt
  if adbs shell dumpsys notification | grep -q "mZenMode=ZEN_MODE_OFF"; then echo "OK    „Bitte nicht stören“ ist aus"
  else echo "ACHTUNG: „Bitte nicht stören“ ist noch an – TrikTrak öffnen und mit Home verlassen"; FEHLER=$((FEHLER + 1)); fi
  sichern "$O/nachher.json"
  if cmp -s "$O/vorher.json" "$O/nachher.json"; then echo "OK    Jans Daten unverändert (bestand.json vorher = nachher)"
  else echo "ACHTUNG: bestand.json hat sich verändert (Jan hat parallel gearbeitet?) – vorher.json/nachher.json vergleichen"; FEHLER=$((FEHLER + 1)); fi
}

bericht() {
  {
    echo '<!doctype html><meta charset="utf-8"><title>Testlauf</title><style>body{font-family:sans-serif;background:#eee;margin:20px}div{display:inline-block;width:250px;margin:8px;vertical-align:top}img{width:240px;border:1px solid #999}b.f{color:#b00}</style>'
    echo "<h2>TrikTrak Testlauf $(date '+%d.%m.%Y %H:%M') · $FEHLER Fehler</h2>"
    printf '%s' "$BERICHT" | tr '|' '\n' | awk 'BEGIN{RS="";FS="\n"}{for(i=1;i<=NF;i+=4){ if($i=="")continue; e=$i; b=$(i+1); n=$(i+2); x=$(i+3); cls=(e~/FEHLT/)?" class=f":""; printf "<div><b%s>%s %s</b><br><img src=\"%s.png\"><br><small>%s</small></div>\n", cls, e, n, b, x }}'
  } > "$O/uebersicht.html"
  echo "== Ergebnis: $FEHLER Fehler · Fotos und Übersicht: $O/uebersicht.html"
}

ablauf() {
  echo "== Ablauf im Testmodus"
  timeout 10 "$ADB" $D wait-for-device 2>/dev/null || { echo "GERAET NICHT ERREICHBAR"; exit 2; }
  if spielt; then echo "ABBRUCH: TrikTrak spielt gerade einen Song. Finger weg."; exit 3; fi
  rm -rf "$O"; mkdir -p "$O"
  sichern "$O/vorher.json"
  [ -s "$O/vorher.json" ] || { echo "ABBRUCH: bestand.json nicht lesbar"; exit 3; }
  # Spielwiese anlegen: Testmodus + leise (TrikTrak dreht sonst die Lautstärke voll auf).
  runas rm -f files/test-bestand.json files/protokoll-test.txt files/letztes-set-test.txt
  runas touch files/testmodus files/test-leise
  adbs shell am force-stop $PKG
  adbs shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1

  # Hauptbildschirm (Fassung 9, 20.11.): Liste mit schwarz markiertem Song „JETZT“, Leiste nennt
  # „Danach“, Text geht beim Start von selbst auf und am Songende zu, Stopp = an den Anfang.
  # Testdaten: Set A = Test Eins (mit Text, Automatik), Test Zwei (Automatik), Test Drei (hält an);
  # Set B = Test Drei, Test Eins. Alle Testsongs 8 s, Pause 20 s.
  # 1 Öffnen am Gig-Tag = Hauptbildschirm, erstes Set, erster Song markiert, Leiste zeigt „Danach“
  pruefe start 10 "Set A" "Joker" "Archiv" "Jetzt dran" "Test Eins" "Danach" "Test Zwei" "Bereit" "Abspielen"
  vorne || abbruch "TrikTrak kam nicht nach vorne (Bildschirm gesperrt?)."
  # 1b (27.11.) Wohin der Ton geht: beim Testen hängt der Laptop am USB, also der Lautsprecher.
  pruefe ton-anzeige 3 "TON: LAUTSPRECHER"
  # 2 Play: Test Eins hat Text, also geht der Text von selbst auf; anhalten, dann Stopp = an den Anfang
  tippe "Abspielen"; tippe "Pause"
  pruefe text-automatisch 5 "Test Eins" "Liste" "Angehalten" "Stopp"
  tippe "Stopp"
  pruefe stopp-anfang 5 "Archiv" "Jetzt dran" "Test Eins" "Bereit" "Abspielen"
  # 2b (12.12., Jan: Stopp auf EINEN Tipp) Stopp, während der Song läuft, vor der Hälfte: ein Tipp
  # blendet aus und stellt an den Anfang. Koordinate vorher holen (geraet.sh wo), damit es vor der
  # Hälfte des 8-s-Testsongs passiert (sonst gälte er als beendet, siehe 2d).
  tippe "Abspielen"
  vorne || abbruch "TrikTrak ist nicht vorne."
  ko_stopp=$($G wo "Stopp")
  [ -n "$ko_stopp" ] && adbs shell input tap $ko_stopp
  pruefe stopp-angehalten 6 "Archiv" "Jetzt dran" "Test Eins" "Bereit" "Abspielen"
  # 2c (27.11.) DANACH-Schild: Song angespielt (pausiert), anderen Song antippen = Schild, nichts rückt.
  tippe "Abspielen"; tippe "Pause"
  tippe "Zur Setliste"
  tippe "Test Drei"
  pruefe danach-schild 5 "Danach dran" "Test Drei“ kommt als Nächstes" "Rückgängig"
  tippe "Rückgängig"
  pruefe danach-zurueck 5 "Zurückgenommen"
  tippe "Stopp"
  pruefe danach-stopp 5 "Jetzt dran" "Test Eins" "Bereit" "Abspielen"
  # 2d (27.11.) Früher aufhören: nach der Hälfte zweimal Stopp = Song beendet (3 s Ausblenden,
  # Haken, nächster liegt bereit). Beide Tipps in einem adb-Aufruf. Danach Test Eins wieder offen
  # und bereit machen („Nochmal spielen?“ → Ja), damit die folgenden Schritte gleich bleiben.
  tippe "Abspielen"
  vorne || abbruch "TrikTrak ist nicht vorne."
  ko_stopp=$($G wo "Stopp")
  ping -n 6 127.0.0.1 >/dev/null 2>&1 || sleep 5
  [ -n "$ko_stopp" ] && adbs shell "input tap $ko_stopp; input tap $ko_stopp"
  pruefe frueh-beendet 8 "Test Eins“ beendet." "Test Zwei“ liegt bereit."
  tippe "Test Eins"
  warte 3 "Nochmal spielen?" && tippe "Ja, als Nächstes"
  pruefe frueh-zurueck 5 "Jetzt dran" "Test Eins" "Bereit"
  # 3 Pausen-Kästchen: Tipp schaltet weiter (Test Zwei, das zweite Kästchen: 20 s → 30 s)
  tippe "Pause umschalten" 1
  pruefe pause-kaestchen 4 "30 s"
  # 4 Wischen nach links = ans Ende, dann Rückgängig
  wische "Test Zwei" links
  pruefe wisch-links 5 "Test Zwei“ steht jetzt am Ende" "Rückgängig"
  tippe "Rückgängig"
  pruefe rueckgaengig 5 "Zurückgenommen"
  # 5 Wischen nach rechts, solange nichts läuft = liegt sofort bereit (wird JETZT)
  wische "Test Drei" rechts
  pruefe wisch-rechts 5 "Test Drei“ liegt bereit" "Rückgängig"
  # 6 Lang drücken = Einstellungen (startet keine Musik); Tipp = auswählen (21.11., wie die alte App)
  lange "Test Zwei"
  pruefe antippen-karte 5 "Test Zwei" "0 s" "10 s" "30 s" "1 min" "2 min" "Notiz schreiben"
  # 6b (27.11.) Notiz für die Bühne: eintippen, steht dann auf dem Knopf (nur Spielwiese).
  tippe "Notiz schreiben"
  warte 4 "Notiz für" >/dev/null
  adbs shell input text "Drop%sD"
  tippe "OK"
  pruefe notiz 5 "Drop D"
  tippe "Schließen"
  tippe "Test Zwei"
  pruefe tipp-waehlt-aus 5 "Test Zwei“ liegt bereit" "Rückgängig"
  tippe "Rückgängig"
  pruefe tipp-rueckgaengig 5 "Zurückgenommen"
  # 7 Song ohne Text: bleibt auf dem Hauptbildschirm; hält am Ende an, danach ist Test Eins dran
  tippe "Abspielen"
  pruefe ohne-text-bleibt 4 "Archiv" "Läuft" "Test Drei" "Stopp"
  pruefe songende-haelt-an 15 "Jetzt dran" "Test Eins" "Bereit" "Danach" "Test Zwei"
  # 8 Song mit Text und Automatik: Text geht auf, am Songende zu, dann Pause in der Leiste
  tippe "Abspielen"
  pruefe text-auf 5 "Test Eins" "Liste" "Stopp"
  pruefe text-zu-pause 20 "Pause · gleich" "Test Zwei" "Jetzt starten" "Anhalten"
  # Die Testpause ist kurz (20 s): ist sie schon abgelaufen, läuft der Song von selbst.
  texte | grep -qF "Jetzt starten" && tippe "Jetzt starten"; tippe "Pause"
  pruefe jetzt-starten 5 "Test Zwei" "Stopp" "Archiv"
  # 9 Set wechseln, während ein Song läuft: beginnt erst danach, bis dahin Vorschau (21.11.).
  # Ein angehaltener Song hält das Set nicht mehr auf, darum erst weiterspielen, dann wählen,
  # dann anhalten (die Testsongs sind nur 8 s lang).
  tippe "Set A"
  pruefe set-klappe 5 "Sets · Testlauf" "Set B" "Set bearbeiten" "Alle Gigs"
  # 27.11.: Die drei Tipps in einem adb-Aufruf (vorher geholte Koordinaten), sonst ist der
  # 8-s-Testsong zu Ende, bevor „Pause“ kommt (war der Grund für die Fehlerkette ab hier).
  ko_play=$($G wo "Abspielen"); ko_setb=$($G wo "Set B")
  [ -n "$ko_play" ] && [ -n "$ko_setb" ] && adbs shell "input tap $ko_play; sleep 0.4; input tap $ko_setb; sleep 0.6; input tap $ko_play"
  pruefe set-vorschau 5 "Vorschau · beginnt nach diesem Song" "Zu „Set A“" "Test Drei"
  # Tipp in der Vorschau: der Song steht dort vorne, der laufende bleibt
  tippe "Test Eins"
  pruefe vorschau-tipp 5 "mit „Test Eins“" "Rückgängig"
  tippe "Rückgängig"
  tippe "Zu „Set A“"
  pruefe set-danach 5 "Nach diesem Song beginnt „Set B“" "Ansehen"
  tippe "Abspielen"
  pruefe set-b-bereit 15 "Set B" "Bereit · 1 / 2" "Test Drei"
  # 9b (21.11., Jans Fehler): Song angespielt und angehalten, dann anderes Set wählen. Früher kam
  # „Noch kein Set gewählt“ bzw. das Set kam nie; jetzt ist das gewählte Set sofort da.
  tippe "Abspielen"; tippe "Pause"
  tippe "Set B"; tippe "Set A"
  pruefe set-trotz-pause 5 "Set A" "Testlauf ·" "Archiv"
  tippe "Set A"; tippe "Set B"
  pruefe wieder-set-b 5 "Set B" "Bereit · 1 / 2" "Test Drei"
  # 10 Reiter Archiv: nach rechts wischen = liegt bereit
  tippe "Archiv"
  pruefe archiv 5 "Wischen plant in „Set B“ ein" "Langsam" "springen"
  fuss=$(texte | grep -o "^A–Z · Seite [^[]* springen" | head -1)
  tippe "$fuss"; tippe "T"
  wische "Take on Me" rechts
  pruefe archiv-wisch-rechts 5 "Take on Me" "liegt bereit" "Rückgängig"
  # 11 Nach oben wischen blättert im Archiv (bis Test Zwei zu sehen ist); schon eingeplant = Rückfrage
  v=4; while [ $v -gt 0 ] && ! texte | grep -qF "Test Zwei"; do vorne && adbs shell input swipe 240 430 240 230 300; v=$((v - 1)); done
  wische "Test Zwei" links
  pruefe rueckfrage 5 "Nochmal einplanen?" "Test Zwei" "Ja, ans Ende" "Abbrechen"
  tippe "Abbrechen"
  pruefe abbrechen 5 "Archiv" "Langsam"
  # 11b Kapo-Filter (21.11.): nur Songs mit Kapo 2, dann wieder alle
  tippe "2"
  pruefe kapo-filter 5 "Kapo" "alle" "Kapo 2"
  tippe "alle"
  # 11c (27.11.) Filter „noch nicht dran“: an und wieder aus.
  tippe "noch nicht dran: aus"
  pruefe filter-an 4 "noch nicht dran: an"
  tippe "noch nicht dran: an"
  # 11d (27.11.) Joker: Reiter leer → festlegen (Talking Revolution) → im Reiter antippen = liegt bereit
  # (kommt ans Ende des Sets) → Rückgängig. Alles nur auf der Spielwiese.
  tippe "Joker"
  pruefe joker-leer 4 "Noch keine Joker" "Joker festlegen"
  tippe "Joker festlegen"
  pruefe joker-seite 5 "Joker für Testlauf" "0 Joker"
  tippe "tippen zum Springen"; tippe "T"
  tippe "Talking Revolution"
  pruefe joker-dazu 5 "ist jetzt Joker" "1 Joker"
  tippe "Fertig"
  pruefe joker-reiter 5 "Talking Revolution" "Joker bearbeiten"
  tippe "Talking Revolution"
  pruefe joker-tipp 5 "steht am Ende und liegt bereit" "Rückgängig"
  tippe "Rückgängig"
  pruefe joker-zurueck 5 "Zurückgenommen"
  # 12 Text geht von selbst auf; „Liste“ führt zurück und der Text springt nicht wieder auf
  tippe "Set B"
  wische "Test Eins" rechts
  # Test Eins lief schon in Set A: die App fragt zu Recht nach (27.11.: Skript blieb hier hängen).
  warte 3 "Nochmal spielen?" && tippe "Ja, als Nächstes"
  pruefe text-knopf 5 "Jetzt dran" "Test Eins" "Bereit" "Text zeigen"
  tippe "Abspielen"
  pruefe text-auf-set-b 5 "Test Eins" "Liste" "Stopp"
  tippe "Zur Setliste"
  # Der Testsong ist nur 8 s lang: beim Nachsehen kann er schon zu Ende sein, darum kein "Stopp".
  pruefe liste-bleibt 4 "Archiv" "Set B"
  pruefe zurueck-nach-songende 20 "Archiv" "Set B" "Abspielen"
  # 13 Vorbereiten: Set bearbeiten über die Set-Klappe
  tippe "Set B"
  tippe "Set bearbeiten"
  pruefe set-bearbeiten 5 "Bearbeiten" "Umstellen" "Songs"
  tippe "Fertig"
  pruefe zurueck-haupt 5 "Archiv" "Set B"
  # 14 (27.11.) Gig kopieren über das Gig-Menü (⋯): Name und Datum bestätigen, man landet in der
  # Kopie mit beiden Sets. Nur auf der Spielwiese, verschwindet beim Aufräumen.
  tippe "Set B"; tippe "Alle Gigs"
  pruefe gig-seite 5 "Testlauf" "Set A" "Set B"
  tippe "Gig bearbeiten"
  pruefe gig-menue 4 "Joker bearbeiten (1)" "Gig kopieren"
  tippe "Gig kopieren"
  warte 4 "Gig kopieren" "OK" >/dev/null && tippe "OK"
  warte 4 "Datum für" "OK" >/dev/null && tippe "OK"
  pruefe gig-kopie 6 "ist eine Kopie von „Testlauf“" "Set A" "Set B"

  aufraeumen
  bericht
}

# ── Fassung 24 (18.12.): kurzer Ablauf nur für das Neue ─────────────────────────
# Test-Gig „Testlauf“: Set A = Am I Wrong (2:26, ohne Text), Good Riddance, That's All Right;
# Set B = There She Goes, Mad World (die fünf kürzesten Songs, ein Song pro Gig). Pause 20 s.
# archivsuche "Titel": im Buchstabenfeld den Anfangsbuchstaben antippen (verträgt auch Marken wie
# „K–N“), dann blättern, bis der Titel zu sehen ist. Fehlt er nach 4 Seiten: FEHLT.
nurtext() { texte | sed 's/ \[[0-9,]*\]\[[0-9,]*\]$//'; }   # texte ohne die Koordinaten hinten
archivsuche() {
  c=$(printf '%s' "$1" | cut -c1)
  m=$(nurtext | awk -v c="$c" '/^[A-Z](–[A-Z])?$/ { a = substr($0, 1, 1); z = substr($0, length($0), 1); if (a <= c && c <= z) { print; exit } }')
  [ -n "$m" ] && tippe "$m"
  for _ in 1 2 3 4; do
    nurtext | grep -qxF -- "$1" && return 0
    tippe "Nächste Seite" || break
  done
  nurtext | grep -qxF -- "$1" && return 0
  echo "FEHLT Archiv: „$1“ nicht gefunden"; FEHLER=$((FEHLER + 1)); BERICHT="$BERICHT|FEHLT Archiv $1"; return 1
}

neu() {
  echo "== Fassung 24: Archiv, ein Song pro Gig, ohne Set, Pause"
  timeout 10 "$ADB" $D wait-for-device 2>/dev/null || { echo "GERAET NICHT ERREICHBAR"; exit 2; }
  if spielt; then echo "ABBRUCH: TrikTrak spielt gerade einen Song. Finger weg."; exit 3; fi
  rm -rf "$O"; mkdir -p "$O"
  sichern "$O/vorher.json"
  [ -s "$O/vorher.json" ] || { echo "ABBRUCH: bestand.json nicht lesbar"; exit 3; }
  runas rm -f files/test-bestand.json files/protokoll-test.txt files/letztes-set-test.txt files/tagesbuch-test.txt
  runas touch files/testmodus files/test-leise
  adbs shell am force-stop $PKG
  adbs shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
  # 1 Start: Hauptbildschirm mit zwei Reitern, kein Joker mehr
  pruefe start 10 "Set A" "Archiv" "Am I Wrong" "Abspielen"
  vorne || abbruch "TrikTrak kam nicht nach vorne (Bildschirm gesperrt?)."
  if nurtext | grep -qxF "Joker"; then echo "FEHLT Joker-Reiter ist noch da"; FEHLER=$((FEHLER + 1)); fi
  # 2 Archiv: ein Filter, Buchstabenleiste, Seitenzahl
  tippe "Archiv"
  pruefe archiv 5 "Tipp = kommt als Nächstes" "Kapo" "Buchstabenleiste"
  # 3 Spontan-Song (18.12., Jans Modell): Mad World steht in Set B und ist im Archiv grau. Tipp legt
  # ihn in Set A bereit, ohne Hinweis und ohne Umziehen; die Setliste zeigt ihn einmal mit „+“.
  archivsuche "Mad World" && tippe "Mad World"
  pruefe spontan 5 "BEREIT" "Mad World"
  tippe "Set A"
  pruefe spontan-set 5 "+" "Mad World" "Am I Wrong"
  tippe "Am I Wrong"
  pruefe spontan-weg 5 "Am I Wrong“ liegt bereit"
  if nurtext | grep -qxF "Mad World"; then echo "FEHLT Mad World steht noch in Set A"; FEHLER=$((FEHLER + 1)); BERICHT="$BERICHT|FEHLT spontan-weg Mad World"; fi
  # 3b „Songs dazu“ (Set bearbeiten → Songs): Tipp = dazu (Schild IM SET), nochmal = wieder raus,
  # kein Hinweis über der Liste. Ein Song aus Set B bleibt, wo er ist.
  tippe "Set A"
  tippe "Set bearbeiten"
  warte 5 "Songs" >/dev/null && tippe "Songs"
  pruefe songs-dazu 5 "Songs dazu für" "Set A · 3 Songs" "nochmal tippen = wieder raus"
  archivsuche "Wonderwall" && tippe "Wonderwall"
  pruefe dazu-tipp 5 "IM SET" "Set A · 4 Songs"
  tippe "Wonderwall"
  pruefe dazu-raus 5 "Set A · 3 Songs"
  archivsuche "Mad World" && tippe "Mad World"
  pruefe dazu-anderes 5 "steht schon in „Set B“" "Set A · 3 Songs"
  tippe "Fertig"
  warte 5 "Fertig" >/dev/null && tippe "Fertig"
  pruefe dazu-zurueck 5 "Set A" "Archiv" "Am I Wrong"
  if nurtext | grep -qxF "Wonderwall"; then echo "FEHLT Wonderwall steht noch in Set A"; FEHLER=$((FEHLER + 1)); BERICHT="$BERICHT|FEHLT dazu-raus Wonderwall"; fi
  # 4 Ohne Set: Set-Klappe → „Ohne Set spielen“ → Archiv; Tipp legt bereit; Reiter heißt „Ohne Set“
  # (Der Reiter „Set A“ ist nach Schritt 3b schon vorne: ein Tipp öffnet die Klappe.)
  tippe "Set A"
  pruefe set-klappe 5 "Ohne Set spielen" "Set B" "Alle Gigs"
  tippe "Ohne Set spielen"
  pruefe ohne-set 5 "Archiv · Tipp legt den Song bereit"
  archivsuche "Mad World" && tippe "Mad World"
  pruefe frei-bereit 5 "BEREIT" "Mad World"
  tippe "Ohne Set"
  pruefe frei-reiter 5 "Ohne Set · liegt bereit" "Mad World" "Zum Archiv"
  # 5 Frei spielen und anhalten (Mad World hat Text: die Bühne geht auf)
  tippe "Abspielen"
  ping -n 4 127.0.0.1 >/dev/null 2>&1 || sleep 3
  tippe "Stopp"
  warte 4 "Zur Setliste" >/dev/null && tippe "Zur Setliste"
  pruefe frei-stopp 6 "Mad World" "Bereit"
  # 6 Zurück ins Set: die Klappe zeigt die Sets des Gigs, aus dem Jan kam (Reiter ist schon vorne: ein Tipp)
  tippe "Ohne Set"
  pruefe klappe-frei 5 "Sets · Testlauf" "Set A" "Set B"
  tippe "Set A"
  pruefe zurueck-set 5 "Set A" "Am I Wrong" "Bereit"
  # 7 Pause zwischen zwei Songs: Am I Wrong (2:26) zu Ende spielen lassen, dann die Pause (20 s)
  tippe "Abspielen"
  pruefe pause 200 "startet von selbst" "Anderer Song" "Jetzt starten" "Anhalten"
  tippe "Anderer Song"
  pruefe pause-wartet 5 "Pause wartet, bis du wählst" "Buchstabenleiste"
  ping -n 26 127.0.0.1 >/dev/null 2>&1 || sleep 25
  pruefe pause-haelt 3 "Pause wartet, bis du wählst"
  tippe "Set A"
  tippe "Anhalten"
  pruefe angehalten 5 "Angehalten." "Good Riddance“ liegt bereit"
  aufraeumen
  runas rm -f files/tagesbuch-test.txt
  bericht
}

case "${1:-}" in
  neu) neu ;;
  bauen) bauen ;;
  installieren) installieren ;;
  wartend) wartend ;;
  ablauf) ablauf ;;
  alles) bauen; ablauf ;;
  schnell) bauen; installieren; ablauf ;;
  *) sed -n 2,15p "$0" ;;
esac
