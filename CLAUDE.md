# Backing-Tracks Kompakt (TrikTrak) — Projektkontext für Claude

Drei Programme in einem Repo: die App **TrikTrak** für den Mudita Kompakt (`app/`), das
Laptop-Programm **TrikTrak Werkstatt** (`werkstatt/`) und seit 30.12. die Anzeige-App **TrikTrak
Mitspieler** für ein zweites Handy (`mitspieler/`, Meldungsformat in `gemeinsam/`). TrikTrak und
Werkstatt benutzen denselben Text- und Ablauf-Code.

## Session-Start

1. Branch prüfen: `git branch` muss `* main` zeigen. Nur `main`, kein Feature-Branching.
2. Unten "Übergabe an die nächste Session" lesen. Das reicht zum Weitermachen.
3. In `PLAN.md` nur lesen, was die Aufgabe braucht: die **Arbeitsliste B** ganz am Ende, bei
   Bedarf die Abschnitte "Laptop-Programm" und "Jans Rückmeldung 13.11.". Der Rest ist Geschichte.

## Arbeitsweise

- Antworten auf Deutsch, einfach erklärt (Jan ist kein Entwickler), keine Floskeln.
- Fragen an Jan als anklickbare Optionen, eine pro Runde. Jan diktiert oft: "Modita/Monitor"
  heißt Mudita.
- **Wenn Jan durcheinanderkommt oder unsicher ist: erst Vorschläge mit Favorit, nichts ungefragt
  umbauen.** Ein klares "Ja, so will ich es" von ihm ist der Auftrag.
- Jans Maßstab (immer): Er singt mit Gitarre, der Kompakt hängt am Mikroständer (60–80 cm), er
  ist **kurzsichtig**. Die Zeile, die er gerade singt, muss eindeutig erkennbar sein, mit Kontext.
  Sein Ablauf weicht oft vom Original ab. Alles groß lesbar, nichts springt, jeder Knopf sagt in
  einfachen Worten, was passiert (Player-Knöpfe seit 30.12. nur Zeichen, Jans Wunsch), kein Tipp löst etwas Unumkehrbares aus.
- Optik: Die Session darf optische Anpassungen selbst entscheiden, solange Richtung B "Signal"
  bleibt (Schwarz auf Weiß, Barlow Condensed, schwarzes Kopfband). Jede sichtbare Änderung am
  Gerät per Foto prüfen und Jan kurz zeigen.
- Nach jedem fertigen Punkt: committen, pushen, in `PLAN.md` abhaken. Tokens sparen: nur nötige
  Dateien lesen, am Gerät meist `geraet.sh texte` statt Fotos.
- Das Repo ist **öffentlich**: nie Songtexte, `bestand.json` oder Jans Daten einchecken.

## Selbstkontrolle vor „fertig“ (Jans Auftrag 27.11.: „optimiere, wie du deine Arbeit selbst monitorst“)

1. Tests: `./gradlew --no-daemon -q :app:testDebugUnitTest :werkstatt:test :app:assembleDebug`, danach
   die Zahlen aus `app/build/test-results` und `werkstatt/build/test-results` zählen (nicht nur „kein
   Fehler gesehen“). Neue Logik bekommt Unit-Tests (Datenfunktionen in `Aenderungen.kt`, JSON in der Werkstatt).
2. Installieren nur mit Jans Ja: `sh werkzeug/testlauf.sh wartend` (wartet 3 min ohne Musik, sichert,
   vergleicht, öffnet danach TrikTrak einmal und gibt „Bitte nicht stören“ zurück).
3. Bedienung auf dem stummen Test-Handy am Laptop prüfen, nicht am Mudita: `sh werkzeug/testhandy.sh start` (im
   Hintergrund), `bereit`, dann `spiel ablaeufe`, mehrere Saaten `spiel sturm`, `affe` und, sobald ein Textfeld oder
   die Zurück-Taste betroffen ist, `tasten` (Bildschirm-Tastatur). Jeder neue Ablauf bekommt einen Schritt in
   `Nachspiel.kt`. Die alten Läufe `testlauf.sh ablauf|neu|alles|schnell` sind gesperrt.
4. Fotos jedes geänderten Bildschirms ansehen (`testhandy.sh tour`, viele auf einem Blatt): nichts abgeschnitten,
   nichts verdeckt (Hinweise liegen unten über der Liste), Schrift groß genug.
5. Danach: `mZenMode` aus, Jans `bestand.json` vorher/nachher gleich bzw. jede Abweichung per diff erklärt.
6. Werkstatt: Test-Instanz nur auf einer KOPIE in einem neuen Scratch-Ordner (nie Jans Datenordner,
   nie „Zum Mudita senden“), Antworten mit `node` als JSON lesen (grep scheitert an der Feldreihenfolge),
   Seite im eingebauten Browser ansehen, Instanz beenden, Port 47811 prüfen.
7. Committen, pushen, PLAN.md abhaken, Übergabe + Gedächtnis. Erst dann „fertig“ sagen, mit dem, was
   NICHT geprüft ist.
- Lehre 27.11.: Code nie per Shell-Skript mit `…; cp neu alt` umschreiben (scheiterte das Skript, war die
  Datei leer). Für Code das Edit-Werkzeug nehmen.

## Übergabe an die nächste Session (geschrieben 2026-11-15, ca. 00:55; Nachträge D, E, F unten drüber)

**Stand 2.1.2027 ~11:20: Fassung 41 INSTALLIERT (11:10, Arbeitsliste Z23, Jans Ja „Alles“), davor 40. Daten gleich.** Rückweg: `adb -s LD20241004967 install -r -d .geraet/fassung40-2027-01-02.apk`. Bild für Jan `.geraet/fassung41-navigation-gebaut-2027-01-02.png`.
- **Neue Navigation:** Die Setliste ist der Anfang. Die Zurück-Taste führt von jeder Seite mit EINEM Druck dorthin (Jan: zum Anfang nie mehrmals drücken). Auf der Setliste wechselt sie zum Text, wenn ein Song mit Text läuft, sonst zur Übersicht. Die Regel steht an einer Stelle, `druck` in `ui/Wurzel.kt`, nie pro Seite neu erfinden. `ui/Uebersicht.kt` (links Gigs, rechts Sets, „Frei spielen“) ersetzt Set-Klappe, Gig-Liste und „Ohne Set“. Jede Nebenseite hat oben links `SeitenKopf` mit „‹ wohin“, eine Seite zurück.
- **Ein Archiv statt zwei:** „Songs dazu“ ist das Archiv vom Hauptbildschirm mit offener Filterzeile. Überall gilt: Titel = kommt als Nächstes, „+“ = ins Set, „−“ = raus, auch aus einem anderen Set.
- **Tastatur (2.1. vormittags, Jans Auftrag, steckt in derselben APK):** Auch bei offener Bildschirm-Tastatur reicht EIN Druck auf Zurück. `Wurzel` fängt ihn vor der Tastatur ab, für alle Seiten, darum auf einzelnen Seiten nichts Eigenes einbauen. Nur zuklappen = Haken auf der Tastatur, auf der Eingabe-Seite (Notiz, Namen) ist der Haken das OK. Was Jan an einem Song tippt, ist mit jedem Buchstaben gespeichert (Notiz über `Seite.Eingabe.sofort`), Namen und neue Gigs brauchen OK. Das Feld, in dem er tippt, rückt über die Tastatur (`ueberDerTastatur` in `SeitenSong.kt`). Das Test-Handy hat Android 15 und macht der Tastatur keinen Platz, der Mudita (Android 12) tut es selbst; `imePadding()` in `Wurzel` gleicht das aus.
- **Als Nächstes (2.1. nachmittags nachgeprüft und neu geordnet, Z25):** Jan probiert 41 selbst aus („Das andere werde ich ausprobieren“). Vorgeschlagen, seine Wahl offen: erst ein kleines Reparatur-Paket als Fassung 42 (Song aus einem anderen Set mit einem Tipp herüberholen, das ist sein Wunsch vom 1.1. und geht in 41 im Archiv gar nicht, Z16b; drei nachgestellte Fehler aus Z17; Kabel vor Bluetooth, erst messen), dann die Stimmungsliste in der schlanken Fassung (Z24). Vor dem nächsten Gig ohne Bauen: ein Song über das Kabel, Fußschalter messen (X1/X2). NICHTS davon bauen, bevor er Ja sagt.
- Am Mudita geprüft (2.1. 11:12): Setliste, Übersicht, Archiv, Text, Song-Seite und Notiz mit HeliBoard (das Feld steht darüber). Ein Druck auf Zurück führt überall zur Setliste, auch bei offener Tastatur.
- NICHT geprüft am Mudita: Spielen mit 41, dazu aus 39/40 Fußschalter und echter Ton, die großen Ziffern vom Mikroständer aus, Abgleichen während ein Song läuft, ein Song über das Kabel nach dem Neustart.

**Stand 2.1.2027 ~01:45: Fassung 40 INSTALLIERT (01:21, Jans Ja per Sprache), davor 39 (00:38). Arbeitsliste Z21/Z22 fertig.** Neujahrsgig mit 38: Jan „passt.“, aber Androids Hörschutz drehte um 18:56 mitten im Song den Ton ab, und er übersieht manchmal, dass es von selbst weitergeht. Seit 39 steht zur großen Tafel ein großer Countdown.
- **Hörschutz:** Android sperrt nach 20 Stunden lauter Musik. TrikTrak darf den Zähler am Mudita nicht selbst zurückstellen (das dürfen nur Systemprogramme), aber jeder Neustart tut es, weil TrikTrak die gespeicherte Zahl auf Anfang setzt (`audio/Hoerschutz.kt`). Ab 12 Stunden bittet es beim Öffnen um einen Neustart. Am Mudita geprüft: nach dem Neustart um 01:23 `mMusicActiveMs=1`, INACTIVE. Beim Neustart stellt Android das Kabel auf Stufe 2 und Bluetooth auf 10; TrikTrak stellt beim Öffnen und beim Einstecken wieder auf voll (nur im Code gelesen, mit Kabel am Mudita noch nicht gehört). Jan bleibt dabei, leiser stellen will er nicht.
- Das Recht `WRITE_SECURE_SETTINGS` ist gegeben und bleibt bei neuen Fassungen. Rückweg: `adb -s LD20241004967 install -r -d .geraet/fassung39-2027-01-02.apk` (auch `fassung38-2027-01-01.apk`).
- Beim Messen am Mudita: Ist TrikTrak offen, ist der Wecker stumm und `mZenMode` 1, das ist seine Show-Ruhe. Verglichen wird immer bei geschlossenem TrikTrak.

**Stand 1.1.2027 ~16:25: Fassung 38 INSTALLIERT (16:17, Arbeitsliste Z, Jans Ja), davor 37 (15:46) und 36 (14:44).** Auslöser war der misslungene Silvester-Gig (Jan: „grauenhaft“, „die app macht keinen spass“).
- **Rückweg:** `adb -s LD20241004967 install -r -d .geraet/fassung37-2027-01-01.apk` (auch `fassung36-2027-01-01.apk`, `fassung35-2027-01-01.apk`, `fassung34-2026-12-31.apk`; der Weg 34 → 35 → 34 ist geprüft, Daten bleiben). **NIE deinstallieren**, das löscht alle Sets und Texte (`allowBackup=false`). Werkstatt: `.geraet/werkstatt-vor-2027-01-01.jar`.
- **Ablauf-Regeln seit 35** (Einzelheiten in PLAN.md Z): Antippen = kommt als Nächstes, „Jetzt“ wechselt sofort, angefangen = war dran, „−“/„+“ ohne Rückfrage, grau heißt nur noch gespielt. Kein seitliches Wischen mehr (Z15). Automatik und Pausen hat Jan ausdrücklich behalten. Die große Tafel kommt nur nach einem Songende, nie beim Wählen, und die Zurück-Taste schließt sie (Z19). Die Pause in der Zeile ist antippbar (Z20), die Optik der Setliste gefällt ihm: nicht verändern.
- **Filter im Archiv = Jans Wahl A** (Z10): dezent, nur Zeichen, sie setzen sich beim Verlassen zurück. Nicht größer machen und nicht nach „Songs dazu“ verbannen. Sichtbare Änderungen IMMER vorher mit Jan absprechen: Er hat mich am 1.1. gestoppt, weil ich die Filter ohne Frage verschoben hatte.
- **Nichts darf verschwinden (Fassung 37, Z13):** Löschen nur über `Ablage.loeschen`, sonst `aendern` (legt Verschwundenes zurück und schreibt FEHLER in `files/geloescht.txt`). Neue Funktionen in `Aenderungen.kt`, die Gigs, Sets oder Songs anfassen, gehören in `PapierkorbTest.nichtsVerschwindetOhneLoeschen`. Fragt Jan nach Verschwundenem: `files/geloescht.txt`, `files/papierkorb.json`, `files/sicherung/`, dann `TrikTrak-Werkstatt\sicherungen`.
- **Werkzeuge:** `app/src/androidTest/…/Nachspiel.kt` spielt Abläufe, Tipp-Stürme und ganze Abende nach (`-e was ablaeufe|gig|sturm|ordner`, einzelne Abläufe mit `-e nur heraus`, nur Emulator; vor einer neuen Fassung mehrere Saaten im Sturm, eine allein übersieht Seltenes). Testdateien (`testmodus`, `test-leise` …) gelten nur noch 2 Stunden (`daten/Testdatei.kt`), ein vergessener Testmodus wie am 5.12. ist damit ausgeschlossen. `testlauf.sh installieren` bricht ohne Sicherung ab. Eigene Sicherungen NIE im Muster `mudita-*.json` in Jans Ordner legen: Dadurch sah ab 25.12. jeder Stand wie neu aus, und die 60 Sicherungen reichten nur noch fünf Stunden zurück (repariert).
- **Offen:** Z16b Songs zwischen Sets umziehen (erst mit Jans Ja), Z17 Reste aus der Gegenprüfung, Z18 Vorschläge. NICHT geprüft: Fußschalter und echter Ton mit 35 bis 38 am Mudita, Tafel und Pausen-Tipp dort mit dem Finger, Abgleichen während ein Song läuft.

**Stand 31.12. ~18:20: Fassung 34 INSTALLIERT (18:11, Arbeitsliste Y, Jans Ja „Ja, beides“), APK `.geraet/fassung34-2026-12-31.apk`, Rückweg `.geraet/fassung33-2026-12-31.apk`.** Jan live: gespielte Songs waren im Archiv „weg“ (Bereich „Heute gespielt“), beim neuen Gig waren Songs schon grau. Jetzt: alle Songs A–Z am Platz, gespielte nur grau mit Haken, ein Tipp lädt sie sofort ohne Rückfrage (Haken bleibt), spontan gespielte gelten pro Gig statt pro Tag, ein neuer Gig ist gleich aktiv und hat ein freies Archiv. Den Bereich „Heute gespielt“ und die Rückfrage NICHT wieder einbauen. 163 App-Tests + 36 Werkstatt-Tests grün, Ablauf auf dem stummen Emulator durchgespielt. Am Gerät Setliste und Archiv angesehen, Daten gleich. NICHT geprüft: Spielen am Mudita, das macht Jan live (Y7).

**Stand 31.12. ~08:30: Fassung 33 INSTALLIERT (08:28, Arbeitsliste W, Jans Ja), Rückweg `.geraet/fassung32-2026-12-30.apk`. Am Gerät erst der Hauptbildschirm angesehen, echter Chocolate und Gig offen.** Fassung 32: große Tafel mit Kapo und Tonart zwischen den Songs (`ui/Naechster.kt`), eine Rechnung für „danach“ (`spiel/Folge.kt`, nie wieder pro Seite selbst rechnen), Archiv mit Buchstabenfeld als einer Berührungsfläche, Set-Länge beim Bauen, keine schwarzen Hinweise dort. Fassung 33 (Jan: weniger vollgepackt, Player zu groß, Pfeil statt „Danach“): Player-Leiste neu, Zeichen statt Wörter, kein Grau auf Schwarz, Knöpfe ohne Wirkung sind weg. Die Zeichen-Knöpfe im Player sind Jans Wunsch, dort keine Wörter zurückbauen. Dazu 31.12.: Titel möglichst vollständig (rücken bis 21 % enger zusammen, `ENGSTE`), Kapo-Zeichen beim nächsten Song, Stopp heißt IMMER anhalten und an den Anfang; den Haken bekommt ein spät gestoppter Song erst, wenn Jan einen anderen nimmt (`Gestoppt` in `spiel/Buehne.kt`). **Danach dran: Chocolate frei belegbar, kurz/lang = Arbeitsliste X in PLAN.md** (nur geplant; X1 ist eine Messung mit Jan, erst dann bauen). Geprüft auf dem stummen Emulator (AVD `blatt35`, Port 5580, `-read-only -no-window -no-audio`, erfundene Songs in `files/bestand.json`). LEHRE: Der Mudita hat oben 48 px Statuszeile, die App nur 480×752. Im Emulator immer `wm size 480x752`, sonst fehlt am Gerät ein Song bzw. eine Textzeile. `testlauf.sh ablauf` kennt die neue Oberfläche noch nicht. `uiautomator` sieht den gezeichneten Liedtext nicht, dort Bilder vergleichen.

**Stand 30.12. ~20:32: Fassung 31 INSTALLIERT (Arbeitsliste U, Jans Ja): Fußschalter M-Vave Chocolate Plus, kabellos.** Er meldet sich als Bluetooth-Tastatur „FootCtrlPlus“ und schickt F1–F4 (so im Hersteller-Programm Midi Suite eingestellt), belegt wird im Menü „Fußschalter“. MIDI über Funk kommt am Mudita nie an, nicht noch einmal versuchen. Schwachpunkt ist der schwache Sender im Chocolate: bis −86 dBm sauber, ab etwa −92 reißt es ab, Messwerte und Grenzen in PLAN.md U4/U5. Messen: `adb logcat -s Fussschalter` (Signal alle 5 s, jede Taste mit Verzug, Abrisse). Bluetooth muss am Mudita an sein, Flugzeugmodus schaltet es aus (betrifft T16). Rückweg `.geraet/fassung30-2026-12-30.apk`, vor dem Fußschalter `.geraet/fassung28-2026-12-30.apk`.

**Stand 30.12. ~10:25: Fassung 28 + Mitspieler 2 INSTALLIERT (T14/T15, Latenz, Jans Ja).** APKs `.geraet/fassung28-2026-12-30.apk`, `.geraet/mitspieler2-2026-12-30.apk`, Rückweg Fassung 27 / Mitspieler 1. Kern: Uhrenabgleich zwischen beiden Geräten, Messwerte in PLAN.md T14/T15. Messen am Gerät: `adb logcat -s Mitspieler` (Uhren, Stelle nach dem Start, Tonpuffer). Offen T16: Flugzeugmodus + WLAN am Gig-Tag einmal mit Jan durchspielen, dazu T5c. Jan trifft Benedikt am 30.12., danach nach Eindrücken fragen. Messen ohne zweites Gerät: beide Apps auf einem Emulator (gleiche Uhr, wahrer Versatz 0), dazwischen ein Node-Proxy, der jede Zeile verzögert und mitschreibt: `am - uhr` in den Stand-Zeilen ist der Fehler des Abgleichs. Im frischen Emulator vorher Google-Dienste abschalten, sonst ist er überlastet.

**Stand 30.12. ~09:30: Fassung 27 (Mudita) und die neue App „TrikTrak Mitspieler“ (Nothing Phone) INSTALLIERT (Arbeitsliste T, Jans Ja).** Rückweg `.geraet/fassung26-2026-12-26.apk`. Neu: Nachrichten kommen sofort zurück, wenn Jan TrikTrak verlässt; TrikTrak schickt Setliste und Spielstand per WLAN an ein zweites Handy (Nothing Phone macht den Hotspot, Mudita verbindet sich einmal). Dazu (T6–T10): Tonarten am zweiten Handy eintragen, Startsignal mit Countdown bis zum Einsatz der Band, Songteile aus Studio One (`werkzeug/mitspieler-teile.js` → `files/mitspieler-teile.txt` auf dem Mudita, nur für die Anzeige, ändert nichts an Jans Text). Nur auf dem Emulator geprüft. In `.geraet/`: `fassung27-2026-12-30.apk`, `mitspieler1-2026-12-30.apk`, `mitspieler-teile-2026-12-30.txt`. Beide Apps auf den echten Geräten im Heim-WLAN geprüft (T5b), Hotspot, Reichweite und Akku noch nicht (T5c). Offen T13: Mitteilungen auf dem Nothing Phone verdecken den Songtitel. Zwei Emulatoren: Anzeige mit `files/test-adresse.txt` = `10.0.2.2:47820`. Testen auf einem einzigen Emulator geht: `adb forward tcp:47820 tcp:47820`, beide Apps installieren, Bildschirmgröße mit `wm size`/`wm density` wechseln.

**Stand 26.12. ~02:10: Fassung 26 INSTALLIERT (Arbeitsliste S, Jans Ja: „installiere bitte sofort auf mudita“).** Jan: „wenn ich schließe, dann bleibt die Lautstärke immer voll aufgerissen“. TrikTrak hielt sie nach einem Song im Set noch 15 min fest, auch auf dem Startbildschirm. Jetzt lässt es beim Verlassen sofort los, wenn nichts läuft (`audio/LautstaerkeMerker.kt`, Stufe pro Ausgang in `files/lautstaerke-vorher.txt`, übersteht hartes Ende). Song/Pause und gesperrter Bildschirm in der Set-Pause halten weiter voll. „Bitte nicht stören“ unverändert. 119 App-Tests grün, Ablauf mit Set auf dem Emulator geprüft (8 von 8 Werten). NICHT gelaufen: Werkstatt-Tests (Akku), `testlauf.sh ablauf` und ein Test am Mudita selbst. Rückweg `.geraet/fassung25-2026-12-26.apk`.

**Stand 26.12. ~00:50: Fassung 25 INSTALLIERT (Arbeitsliste R, Commit 11b0ab9, Jans Ja), Werkstatt `installDist` gemacht.** Beim Abgleichen blieben alte Netz-Zeiten der Teile auf dem Mudita stehen, obwohl neu gemessene kamen (Kiss, Ich fühl mich Disco), und die Werkstatt meldete trotzdem „Alles gleich“. Jetzt haben nur Zeiten Vorrang, die Jan getippt oder mit „Passt so“ bestätigt hat (`Abgleich.textUndTeile`, gilt in App UND Werkstatt). 109 App- + 36 Werkstatt-Tests grün. NICHT geprüft: ein echtes Senden mit der neuen Regel (kommt beim nächsten Einmessen, z. B. Seven Nation Army). Rückweg `.geraet/fassung24-2026-12-26.apk`.

**Stand 18.12. ~15:30: Fassung 24 „Premium“ INSTALLIERT (Arbeitsliste Q in PLAN.md, Jans Ja „du darfst auf dem Mudita testen“).** Jan: schwer zu navigieren, Archiv langsam, doppelte Songs in Gigs, gespielte nicht raus. Jetzt: ein Song pro Gig (Doppelte werden beim Laden zusammengelegt, Sicherung `bestand-vor-aufraeumen-*.json` im App-Ordner; NICHTS zieht zwischen Sets um, Jans Modell: Songs im Gig sind im Archiv grau, ein Tipp im Archiv = Spontan-Song, steht nicht im Set, kommt einmal als Nächstes, in der Setliste mit „+“, danach grau unter „Heute gespielt“; „Songs dazu“: Tipp = dazu, nochmal = raus, kein Hinweis), neuer Spieltag = Haken des Gigs weg (`spiel/Tagesbuch.kt`, bis 6 Uhr zählt der Vortag), Archiv neu (offen A–Z oben, „Heute gespielt“ unten, Buchstabenfeld rechts: jeder Buchstabe ein eigenes Feld in Spalten, Jan will KEINE Gruppen wie „K–N“), Joker komplett weg, „Ohne Set spielen“ über die Set-Klappe, Pause: Archiv offen = Pause wartet, Leiste „Anderer Song · Jetzt starten · Anhalten“. Kurztest am Gerät: `sh werkzeug/testlauf.sh neu` (der alte `ablauf` kennt noch Joker und 8-s-Songs). Rückweg `.geraet/fassung23-2026-12-18.apk`, Daten vor dem Umbau `.geraet/bestand-2026-12-18-vor-umbau.json`. Lehre: Testskripte nie als Kopie aus dem Scratch-Ordner starten (sie finden das Repo über ihren eigenen Pfad). Offen: Jan probiert live.

**Stand 12.12. ~13:35: Fassung 23 (versionCode 23): Zeilen-Marke springt 600 statt 300 ms vor der Zeile (`Zeitplan.ZEILE_VORLAUF_MS`).** Jan nach dem Live-Test von Common People: „passt. manchmal eine Winzigkeit zu spät“; gewählt „Überall 0,3 s früher“. Messung: Jan tippt beim Einmessen im Mittel 0,31 s nach dem Gesangseinsatz. Am selben Tag: Common-People-Text per Whisper gegen das Original gekürzt und ab dem Refrain berechnet eingemessen (nicht im Repo, Skripte in `D:\SongBauer\skripte`, siehe Gedächtnis `project_text_abgleich`), über die Werkstatt gesendet; Werkstatt `installDist` gemacht (vorher Stand 27.11.). Rückweg `.geraet/fassung22b-2026-12-12.apk`.

**Stand 12.12. ~02:50: Fassung 22b INSTALLIERT (P11).** Jan testete Common People live: Nach Play stand der Bildschirm ~2,7 s still, die Textseite kam erst bei 3:59 (Umbrüche mit dem TextMeasurer). Jetzt Android-Paint in `TextHaelften`; nicht nachgemessen, Jan testet selbst live. Seine „Falsche Stelle“ (Marke am Anfang woanders) ließ sich nicht nachstellen: erst nach seinem Live-Test weitersuchen. Common People steht in Set 1 von „Janni“ jetzt als gespielt (Jan stoppte nach der Hälfte). APK `.geraet/fassung22b-2026-12-12.apk`.

**Stand 12.12. ~02:10: Fassung 22 INSTALLIERT (Arbeitsliste P, Jans Ja).** Stopp reagiert auf einen Tipp (Jans Wunsch, die Zwei-Tipp-Stufe ist raus). Einmessen: mittlerer Knopf „<Teil> kommt jetzt“ wirft überzählige geplante Teile mit einem Tipp raus (`Einmessung.kommtJetzt`; bei gleichem Namen zeigt er die erste Zeile, `aufschrift`), am echten Songende fragt die Seite nach Teilen, die nie kamen („Weglassen“/„Behalten“). Bühne: Schilder von Teilen ohne Gesang stehen nebeneinander (vorher gestapelt, liefen über die Trennlinie). 101 App- + 35 Werkstatt-Tests grün, am Gerät geprüft, Daten gleich. Rückweg `.geraet/fassung21-2026-12-12.apk`. Offen: Jan probiert live (O5 + P), danach Plan P4–P10 in PLAN.md (Favorit P4: 5 s „Weiterspielen“ nach Stopp als Fehlgriff-Schutz). Lehren: Der Testmodus (`files/testmodus` + `test-leise`) baut den Gig „Testlauf“ jetzt aus echten Songs (Am I Wrong, Good Riddance, That’s All Right), die 8-s-Testsongs gibt es nicht mehr; zum Lyrics-Reiter: Song lang drücken → „Bearbeiten“ → „Lyrics“. Nach dem Testmodus: Home, force-stop, Testdateien löschen, neu öffnen (Lautsprecher wieder 15).

**Stand 12.12. ~01:45: Fassung 21 INSTALLIERT (Arbeitsliste O, Commits 96a584e + f3582e9).** Jan: Text „beim Lesen durcheinander“, Einmessen „unübersichtlich, doppelte Funktionen“. Bühne: zwei feste Hälften statt Teleprompter (Text steht still, nur die Marke wandert, ersetzt wird immer die Hälfte, die gerade nicht gelesen wird; `Lesefenster.bloecke/haelften/umbrechen`, `TextHaelften` in SeiteBuehne.kt, auch beim Einmessen benutzt). Einmessen: Lyrics-Reiter ist die einzige Schaltzentrale, Einmessen-Seite startet sofort und kennt nur Tipp, „Nochmal“, „Anderer Teil“, „Auslassen“. Fotoprüfung weiter mit `sh werkzeug/lesezeile.sh SONGID MS …` (danach `ende`). Offen O5: Jan probiert live. Rückweg `.geraet/fassung20-2026-12-12.apk`. Lehre: Nach `adb install` ist TrikTrak zu, `lesezeile.sh` braucht es offen (vorher per monkey starten); nach Tests mit `test-leise` TrikTrak einmal verlassen und neu öffnen, sonst bleibt die Lautstärke leise. Die alte Medienlautstärke außerhalb von TrikTrak ging durch das Installieren verloren (bekannte Lücke), stand danach auf 15.

**Stand 11.12. ~14:45: Testmodus-Rest vom 5.12. AUFGERÄUMT (Jans Ja).** Jan: „neue Songs in der Werkstatt nicht bearbeitbar“. Ursache: `files/testmodus` + `files/test-leise` lagen seit 5.12. auf dem Mudita. Folgen: TrikTrak arbeitete nur mit `test-bestand.json` (Jan spielte so am 5.12. abends und 6.12., ohne volle Lautstärke und ohne Show-Ruhe), ignorierte jede `eingang.json`, die Werkstatt sah nur `bestand.json` vom 5.12.; die 5 neuen WAVs lagen im Mudita-Ordner, „Neue Songs“ zeigte sie als „gleich“, TrikTrak kannte sie nicht. Repariert: echte Daten + Jans Testmodus-Änderungen (Gig „Janni“ #86, 10 Pausen; Am I Wrong 20 s war Testlauf-Rest, blieb 30) per run-as geschrieben, Testdateien weg, `test-bestand.json` → `test-bestand-alt-20261211.json`, liegengebliebene `eingang.json` (neuSuchen) übernommen: 49 Songs (89–93 neu, ohne Künstler), Gigs El Circo + Janni, zen_mode 0. Sicherungen: `TrikTrak-Werkstatt\sicherungen\echt-bestand-vor-reparatur-20261211.json`, `testmodus-bestand-20261211.json`, `testmodus-protokoll-20261211.txt`. Danach (Jan: „Dein Favorit bitte“) **Werkstatt: ein Knopf „Abgleichen“** statt „Vom Mudita holen“/„Zum Mudita senden“/Seite „Neue Songs“ (alle drei entfernt). Kasten oben sagt in einem Satz, was ansteht (`Abgleichstand.kt`, `/api/status`, Seite fragt alle 8 s), rot bei Testmodus (`Geraet.zustand`). `abgleichen()` in Main.kt: Testmodus → Fehler; wartende alte Sendung → TrikTrak per `am start` öffnen; holen; `NeueSongs.plan` kopiert NEU/ANDERS und lässt neu einlesen, auch wenn die Datei schon drauf liegt, TrikTrak sie aber nicht kennt; senden; übernimmt TrikTrak nicht binnen 10 s → öffnen und 20 s warten; nach Neu-Einlesen wartet `Geraet.bestandMitSongs`, bis die neuen Songs gespeichert sind (TrikTrak speichert ~5 s verzögert). 35 Werkstatt-Tests (4 neu) + 90 App-Tests grün. Geprüft in Test-Werkstatt (Port 47812, Kopie der Daten, `-Duser.home` auf Scheinordner für „1 neuer Song“): Status, Abgleichen ohne Änderungen (Mudita unverändert), Optik aller Zustände. NICHT geprüft: echtes Kopieren/Senden mit neuem Song über den neuen Knopf. Offen: `installDist`, sobald Jans Werkstatt zu ist. Fußschalter: Jan wartet aufs Pedal (Favorit AirTurn DUO 500), dann TrikTrak an dessen Tasten anpassen. Lehre: In Git Bash vor adb-Pfaden wie `/data/local/tmp` `MSYS_NO_PATHCONV=1` setzen.

**Stand 5.12. ~11:15: Fassung 20 INSTALLIERT (Arbeitsliste N, Commits ec86a5e + 9950793 kompakte Set-Karte, 3 Sets pro Seite). ACHTUNG: Testmodus kann noch auf dem Gerät liegen (files/testmodus), USB brach beim Fotografieren ab: zuerst aufräumen (Home, force-stop, Testdateien löschen, mZenMode prüfen, bestand.json mit .geraet/bestand-2026-12-05-nach-fotos.json vergleichen).** Lehre: TaskStop auf `testlauf.sh wartend` beendet die sh-Schleife nicht, sie installierte später allein; danach immer prüfen, dass kein Skript mehr läuft. Früherer Stand: Jan: „Pausen kamen beim Spielen nicht“. Ursache: Am 4.12. abends wurden die El-Circo-Sets neu angelegt, neue Sets standen pro Song auf „Anhalten“ (versteckt, Liste zeigte trotzdem „30 s“). Sofort repariert per eingang.json (alle „Weiter“, 10:29). Neu: Schalter „▶ Auto weiter / ■ Hält an“ pro Set auf der Set-Karte und in „Set bearbeiten“ (`SetListe.automatik`, neue Sets an), „Stopp“ als Pausen-Stufe am Song (`PAUSE_STOPP`), Standardpause ohne Eintrag 30 s, „Am Ende“ in den Song-Einstellungen weg, Werkstatt mit Häkchen pro Set. Alte Daten: Mehrheit der alten Enden (`automatikAusAltdaten`). 90 + 31 Tests grün, Jans echte Daten geprüft. Offen N6: mit Jans Ja `testlauf.sh wartend`, dann Fotos der vier Bildschirme; Werkstatt `installDist`, wenn Jans Werkstatt aus ist. Noch offen aus dem Gig 4.12.: 10 Pausen wurden live verstellt (Liste mit vorher/nachher im Chat vom 5.12.; Sicherung `TrikTrak-Werkstatt\sicherungen\mudita-20261204-193917.json`), Jan hat nicht entschieden, ob zurückholen. Lehre: Hilfsskripte mit `node script.js datei` lesen die Datei aus `process.argv[2]`, nicht `[1]` (ein Skript hat sich selbst umgeschrieben statt Modell.kt); für Code das Edit-Werkzeug nehmen.

**Stand 4.12. ~14:50: Fassung 19 INSTALLIERT (Arbeitsliste M, feste Lesezeile).** Jan erkannte die nächste Zeile zu spät (Vorschau-Kasten kam spät oder gar nicht). Jetzt Teleprompter: Lesezeile an fester Stelle mit Rahmen und Keil, Gesungenes grau darüber, alles Kommende darunter über Abschnitte hinweg, in Pausen springt die Lesezeile schon zur nächsten gesungenen Zeile (`lyrics/Lesefenster.kt`). Kopf bei Songs mit Text einzeilig. Schrift 34 sp unverändert (Jans Wunsch). Fotoprüfung schnell mit `sh werkzeug/lesezeile.sh SONGID MS …` (danach `ende`); Song-IDs mit Text: 3 Bed of Roses, 14 Here I Go Again, 38 There She Goes, 39 Two Princes, 71 Good Riddance, 7 Country Roads (ohne Zeiten). Jan will kurze, knackige Prüfungen, keinen langen Testlauf. Offen M5: Jan probiert live.

**Stand 3.12. ~22:55: Fassung 18 INSTALLIERT (Arbeitsliste L).** Jan meldete: Wecker und Systemtöne stumm, auch nach Neustart. Ursache: hängende Show-Ruhe. Neu `audio/RuheWache.kt`: weckt TrikTrak nach Neustart, nach Installation und alle 15 min, solange der Merker liegt; ein frischer Start gibt die Ruhe zurück. Damit gilt die alte Lehre „nach Installation TrikTrak öffnen + Home“ nicht mehr zwingend (Installation geprüft: Ruhe nach 3 s weg; Absturz geprüft: Wache gab die Ruhe nach ~14 min zurück, Medienlautstärke bleibt dabei auf voll). Neustart geprüft (L4, 23:07): Ruhe 30 s nach dem Entsperren weg. Offene Lücke: Nach Absturz/Neustart mitten in der Ruhe bleibt die Medienlautstärke auf voll (alte Stufe nur im Speicher). Bei „kein Ton/Wecker“ zuerst `settings get global zen_mode` und `enabler=` in `dumpsys notification`. Achtung beim Testen: `run-as … kill` geht nicht (fremder PID-Raum), Absturz per `am crash show.jangregersen.buehne`, danach Muditas Fenster „Anwendung schließen“ antippen.

**Stand 27.11. ~16:10: Fassung 17 INSTALLIERT (Gig am Abend). Ton-Schild steht jetzt NEBEN dem Zustand. Mit echten Daten geprüft: Hauptbildschirm, Joker- und Archiv-Reiter, Ruhe aus, Daten gleich. testlauf: 87 FEHLT = Kette aus zu späten Tipps (uiautomator braucht 2–3 s pro Auslesen, 8-s-Songs zu kurz) – nächste Session: Play/Stopp-Koordinaten einmal am Anfang holen, zeitkritische Tipps ohne Auslesen; Joker/Kopie/Filter/Notiz/früher aufhören am Gerät noch nicht durchgeprüft. Kosmetik: Tempo-Leiste im Archiv-Reiter kürzt „Lang…“/„Schnel“ neben „noch nicht dran“. War: Fassung 17 GEBAUT, NICHT INSTALLIERT (K8: Joker-Reiter, Gig kopieren, Filter „noch nicht dran“, Werkstatt mit Joker und Kopie bereits eingespielt). Nächster Schritt: Mudita anschließen, mit Jans Ja `testlauf.sh wartend`, dann `ablauf` (neue Schritte zum ersten Mal), Fotos prüfen. Davor: Fassung 16 INSTALLIERT (K7: Stopp nach der Hälfte = beendet mit 3 s Ausblenden und Haken, Leiste zeigt den Ton-Ausgang, Notiz pro Song nur am Mudita). LEHRE: Installieren während der Show-Ruhe (nach Spielen) lässt „Bitte nicht stören“ an, weil der Prozess hart endet → nach jeder Installation TrikTrak einmal öffnen und mit Home verlassen, mZenMode prüfen (testlauf.sh nicht geändert, Jans Wunsch). Erster Start von Fassung 16 schreibt in bestand.json ein leeres „notiz“ pro Song (sonst gleich). Offen: Joker-Liste, Gig kopieren, Filter „noch nicht dran“ (Jans Wahl). Davor Fassung 15 (K6): Antippen sortiert nicht mehr um, der Song bekommt das Schild DANACH (`Zustand.danach`, nicht gespeichert) bzw. ist sofort dran, danach geht es mit dem ersten offenen Song von oben weiter (`naechster`, `anfang`, `einplanen` in Aenderungen.kt). Davor Fassung 14: Stopp will während des Songs einen zweiten Tipp („Nochmal tippen“, 4 s) und blendet 1,5 s aus (K1–K4); „Bitte nicht stören“ nur noch, solange die App offen ist oder eine echte Show läuft (K5, vorher 15 min nach jedem Öffnen). Mit `files/test-leise` keine Ruhe mehr, testlauf lässt sie aus. Offen: Jan hört das Ausblenden; Vorschlag DANACH-Schild statt Umsortieren; testlauf-Schritte ab 9 scheitern am Skript (8-s-Songs). Rückweg `.geraet/fassung12-2026-11-21.apk`.**

**Stand 21.11. ~18:15 (installiert 18:20): Fassung 12 (Arbeitsliste J): Set wählen trotz angehaltenem Song, Kapo-Filter im Archiv, Show-Modus (Bildschirm wach, stille Tonspur gegen Knacksen, Lautstärke/Ruhe bleiben in der Set-Pause), Akku-Sparen im Leerlauf, Vorschau des Folge-Sets, letztes Set gemerkt. APK `.geraet/fassung12-2026-11-21.apk`. Offen J6: installieren (Jans Ja), testlauf, Stille messen.**

**Stand 21.11. ~15:00: Fassung 11 INSTALLIERT (Arbeitsliste I, Bedienung nach der alten Backing-Tracks-App): Setliste in fester Reihenfolge, gespielte blass, aktueller schwarz; Tipp = auswählen (läuft etwas: als Nächstes), lang drücken = Einstellungen, Archiv genauso; feste Schriftgrößen (PassenderTitel kürzt mit „…“); Leiste = jetziger Song groß + Zeit, darunter „Danach: … · Kapo“, immer Text · Play · Stopp. testlauf 28/28. Offen I8: Jan probiert. Achtung: Jans Set 1 war am 21.11. komplett gespielt und umsortiert (seine Daten).**

**Stand 20.11. ~16:40: Fassung 10 INSTALLIERT, testlauf 26/26, Arbeitsliste H (Set-Zeilen groß, 5 pro Seite, Titel allein in der Zeile, Länge + „‖ 30 s“ rechts, Seitenpunkte statt Fußzeile, Archiv 6 Songs, nichts mehr abgeschnitten). Offen H7: Jan probiert.**

**Stand 20.11. ~16:15: Fassung 9 INSTALLIERT (Jans Ja), `testlauf.sh ablauf` 25/26 (Fehler war das
Skript, angepasst). Arbeitsliste G in PLAN.md: Liste markiert den Song „JETZT“, Leiste zeigt groß
„DANACH“ (Jans Variante A), Text geht beim Start von selbst auf und am Songende zu, Stopp = ein Tipp,
an den Anfang, Song bleibt dran, Blättern per Wischen hoch/runter (eine Zeile Überlappung), Archiv
dichter. Jan: „prinzipiell schön“, also nur auf seinen Wunsch umbauen. Offen: G8 Jan probiert selbst.**

**Stand 15.11. ~17:50: Fassung 8 INSTALLIERT (17:43, Jans Ja), `testlauf.sh schnell` 23/23 OK (Lauf 2;
Lauf 3 nach der Schild-Korrektur abgebrochen, weil Jan das Telefon brauchte, App-Stand 75882a2 ist drauf).
LEHRE: force-stop ließ „Bitte nicht stören“ an (Anrufe stumm!) – aufraeumen geht jetzt erst über Home.
Offen: F7 Jan probiert selbst; Archiv zeigt nur 3 Songs pro Seite (14 Seiten), evtl. dichter machen.**

**Neu 15.11. abends (Arbeitsliste F, PLAN.md): Bedienung wie die alte App, Fassung 8 (versionCode 8)
GEBAUT, NOCH NICHT INSTALLIERT.** Jan konnte mit Fassung 7 "so nicht arbeiten"; die alte App war
besser. Jetzt: ein Hauptbildschirm `ui/SeiteHaupt.kt` (Reiter "Set ⌄"/"Archiv", Liste, feste
Player-Leiste unten), Wischen rechts = als Nächstes, links = ans Ende (`WischZeile`,
`Buehne.ansEnde`), Antippen = Einstellungen, Set wechseln über die Set-Klappe, Text-Knopf öffnet die
Bühne (geht am Songende zurück). Optik und Pausen-Kästchen wie Fassung 7 (Jans Wunsch).
Entwurf: `entwuerfe/wie-alt/`. `testlauf.sh ablauf` ist auf die neue Bedienung umgeschrieben
(`geraet.sh wisch`), aber noch nie am Gerät gelaufen: Schritte können anfangs an Kleinigkeiten
(Texte, Koordinaten) hängen. Nächster Schritt: mit Jans Ja installieren, `ablauf`, Fotos ansehen,
nachbessern. Rückweg: `.geraet/fassung7-2026-11-15.apk`.

**Neu 15.11. vormittags (Arbeitsliste E, PLAN.md): Fassung 7 (versionCode 7) INSTALLIERT,
`testlauf.sh ablauf` 25/25 OK.** Pausen nur noch 0 s · 10 s · 30 s · 1 min · 2 min, jeder Song ohne
Eintrag 10 s (gespeichert 0 = Standard 10 s, -1 = 0 s); "Set bearbeiten" hat rechts je Zeile einen
Pausen-Knopf (ein Tipp = nächster Wert). Songtitel schrumpfen statt umzubrechen (`PassenderTitel`).
Im Gig eingeplante Songs stehen im Archiv grau, nochmal einplanen/spielen nur nach Rückfrage.
El-Circo-Sets auf Jans Wunsch auf den Stand vom Abend zurückgesetzt (alle ungespielt).
Dazu E6: in der normalen Setliste wieder das kleine Pausen-Kästchen aus Fassung 5 unter jedem
offenen Song, ein Tipp schaltet die Pause weiter (Jan fand die Pausen in "Set bearbeiten" nicht).
Werkstatt: `Main.kt` rechnet die Pause jetzt mit `pauseDanach`, `installDist` steht noch aus
(nur wenn Jans Werkstatt aus ist). Offen: E5 Menüführung schlanker (später, erst Vorschläge).
Rückwege App: `.geraet/fassung7-2026-11-15.apk` (jetzt installiert), `.geraet/fassung5-2026-11-14.apk` (Fassung 6 nicht gesichert).

**Neu 15.11. (Arbeitsliste D, PLAN.md): "TrikTrak einfach", Fassung 6 (versionCode 6), auf dem
Mudita INSTALLIERT (15.11. ~02:00, Stand nach D10), `testlauf.sh ablauf` 17/17 OK.** Rückweg:
`.geraet/fassung5-2026-11-14.apk`. Offen D11: Jan probiert selbst mit echtem Set und Ton. Jan fand El Circo beim Spielen
unübersichtlich und will Weltklasse-Bedienung bei mindestens gleicher Lesbarkeit. Kern: eine
Regel "Antippen = kommt als Nächstes" (Setliste, Bühne, Wunschsong), Bühne mit drei Knöpfen
(Liste · Play/Pause · Beenden mit zweitem Tipp), Set-Wechsel nur nach dem laufenden Song,
"Set bearbeiten" getrennt (⋯ am Set), Start am Gig-Tag direkt auf der Bühne, Abend-Protokoll
`files/protokoll.txt`. Auswahlseite SongWahl ist weg. Entwurf: `entwuerfe/einfach/`.
**Testen jetzt mit `sh werkzeug/testlauf.sh`** (`bauen` · `installieren` nur mit Jans Ja ·
`ablauf` = Testmodus mit Spielwiese, tippt alle Live-Abläufe durch, Fotos + `.geraet/testlauf/uebersicht.html`,
vergleicht Jans `bestand.json` vorher/nachher; ca. 3 Min.). Das Skript bricht ab, wenn TrikTrak
hörbar spielt (prüft die Tonausgabe, nicht den Dienst: der bleibt nach dem Anhalten bestehen) oder
eine andere App vorne ist. Nach jeder Änderung an der Bedienung: `bauen`, `installieren` (Ja!),
`ablauf`, Fotos ansehen, neue Abläufe als Schritte ins Skript. Jans Auftrag bleibt: "prüfe und
verbessere, bis die App ein absoluter Traum ist".

**Stand in einem Satz:** Arbeitsliste B fertig bis auf B7 (Jan bedient die Werkstatt selbst)
und einen Test mit einer wirklich neuen Datei; Arbeitsliste C (C1–C6, Ende von PLAN.md) fertig.
`main`, alles committet und gepusht, alle Tests grün (`:app:testDebugUnitTest`,
`:werkstatt:test` mit 24 Tests). Auf dem Kompakt läuft **App-Fassung 5** (versionCode 5, Bau
von `94cb219`, App-Code seither unverändert), installiert 14.11. 17:08. Die Werkstatt hinter
Jans Desktop-Symbol ist auf dem neuesten Stand (`installDist` nach `94cb219`).

**Neu am 15.11. nachts (C7):** Werkstatt überschreibt Songdaten vom Mudita nicht mehr (Jans
Regel: "Was ich am Mudita einstelle, bleibt"). Pro offenem Song merkt sie sich die Songdaten
vom Mudita als Basis (`Arbeit.songBasis`, in `zustand.json`); beim Holen/Senden gilt pro Feld
(Titel, Tonart, Kapo, BPM, Tempo): am Laptop geändert → Laptop, sonst → Mudita
(`songdatenMischen`). Text und Teile weiter vom Laptop. Tests in `WerkstattTest` (27 grün).
Nebenbefund: Songs 3/14 waren nur wegen Kapo scheinbar offen, ihr Text war längst auf dem
Mudita; in Jans Werkstatt ist jetzt nichts mehr offen, Bed of Roses dort Kapo 2. Werkstatt
eingespielt (`installDist`). Restlücke: Ändert Jan am Mudita einen Wert, während eine Sendung
dort noch unübernommen liegt (z. B. Bearbeiten-Seite offen), gilt beim Übernehmen der Stand vom
Senden; dafür müsste die App selbst mischen (nicht gebaut).

**Neu am 15.11. nachts:** Automatische Mudita-Sicherung (Windows-Aufgabe "TrikTrak-Sicherung",
alle 5 Minuten, nur bei Änderung, nur lesend) nach `TrikTrak-Werkstatt\sicherungen\mudita-*.json`,
Log `TrikTrak-Werkstatt\sicherung.log`. Eingerichtet und getestet, Details unten bei "TrikTrak
Werkstatt". Bei Fragen zu verlorenen Daten zuerst dort nachsehen.

**Was am 14.11. nachmittags/abends dazukam (Details PLAN.md C1–C6):**
- C1/C2: Pfeile "‹ Voriger" / "Nächster ›" auf Einstellungen (im Set: Setliste) und Bearbeiten
  (Archiv A–Z bzw. Setliste), "gespeichert" sichtbar, Knopf "Fertig" weg. Jan hat die Pfeile
  sofort benutzt und alle Songs selbst durchgesehen.
- C3: Alle Songs haben BPM (aus dem Click gemessen, `werkzeug/ClickTempo.java`) und
  Tempo-Stempel; Werkstatt "Songdaten" hat Spalte "Tempo", `Abgleich.textUndTeile` übernimmt sie.
  Danach hat Jan am Mudita viele Kapo- und einige Tempo-Werte korrigiert (z. B. viele Songs
  Kapo 2, Riptide Kapo 5) und gelöscht: Ein Hoch auf uns, Sunny, Remember us (ohne Kapo),
  Country Roads (Einzelspuren). Jetzt 42 Songs. Diese Werte am Mudita gelten.
- C4: Gig "El Circo" (Sa 14.11.) mit 3 Sets, Show-Automatik, Pausen 30 s / 60 s vor
  Kapo-Wechsel, je Set ein Kapo-Block (Set 1 K3, Set 2 K2 nach Jolene, Set 3 K2 zuerst).
- C5: `Jolene.wav` auf 3:11 gekürzt (`werkzeug/WavEnde.java`), Original in
  `Music\Backing Tracks\Sicherung-Originale\`.
- C6: "Neue Songs" klappt mit geänderter Datei, ABER das Neu-Einlesen holt gelöschte Songs zurück,
  solange ihre Dateien im Musikordner liegen. Umgehung: Dateien vorher parken (PLAN.md C6).

**Stand nach dem Gig (Mudita-Daten 15.11. 00:41, `.geraet/bestand-2026-11-15.json`):**
In Set 3 sind The World I've known, Tennessee Whiskey und Bed of Roses als gespielt markiert,
in Set 1 und 2 nichts. Jan hat "Englishman in New York" an den Anfang von Set 1 gezogen.
"All night Long" ist NICHT in Set 1 (mein Vorschlag war: ans Ende von Set 1, Two Princes Pause
1:00). Wie der Abend lief, ist unbekannt: Jan fragen.

**Als Nächstes:**
1. Jan nach "El Circo" fragen: Lief TrikTrak den ganzen Abend? Warum nur Set 3 gespielt
   markiert (Sets 1/2 auf dem Nothing? oder Haken nur bei Set 3?). Automatik mit Pausen,
   Warnton, "Timer anhalten", Kapo-Wechsel, Show-Ruhe, Lautstärke. Probleme gehen vor allem.
2. C6 verbessern (mit Jan klären): beim Neu-Einlesen gelöschte Dateien nicht wieder anlegen
   (z. B. Liste "gelöscht" im Bestand), damit "Neue Songs" ohne Parken geht.
3. B7: Jan probiert die Werkstatt selbst (Songdaten, Gigs, Neue Songs, Teile benennen,
   Text ab hier ↓). Zuschauen, wo er hängt; erst Vorschläge mit Favorit, dann bauen.
4. Erledigt 17.12.: "Perfect" hat links keine Musik, weil das Studio-One-Projekt (28.08.) nie welche hatte
   (Spuren Gitarre/Bass/Drums leer, nur Cues + Click). Jan: "So lassen", er spielt Perfect allein zum Click.
5. Offen, nicht dringend: "Timer anhalten" am Gerät ansehen (B20); OK-Fenster bei "Ton freigeben" (B24);
   Testsongs "Test Eins/Zwei/Drei" (nur mit Jans OK löschen); tote Seiten
   TexteHolen/TeileUndAblauf.

**Lehren 14.11.:**
- Jan arbeitet oft gleichzeitig am Mudita. Vor jedem Schreiben frisch sichern und mit der
  letzten Sicherung vergleichen (`cmp`), bei Abweichung erst nachsehen, was er geändert hat.
- In der Set-Übersicht macht Antippen eines Sets es AKTIV und legt seinen ersten Song bereit:
  nach Arbeiten an anderen Sets das richtige Set wieder antippen.
- Die Pause gehört zum Song (`pauseSek`), nicht zum Set-Eintrag; die Werkstatt kann sie nicht
  setzen. Am Mudita tippen; lange Titel brechen um und schieben die Knöpfe nach unten.
- TrikTrak übernimmt `eingang.json` nicht, solange eine Bearbeiten-/Einmessen-Seite offen ist.


**Was am 13./14.11. vormittags dazukam (Details und Gerätetests am Ende von PLAN.md):**
- Gig 13.11. "Bar Eriksson": Jan wechselte nach 18 Minuten aufs Nothing Phone, weil die
  Bedienung hakte. Daraus B18–B22: Zurück folgt einem festen Weg (Bühne → Setliste → Sets →
  Gigs, auf Gigs geht die App nicht mehr zu); Tipp auf einen Song öffnet die Auswahlseite
  (`ui/SeiteSongWahl.kt`) mit "Jetzt spielen" (legt bereit, auch aus der Pause; rückt vor den
  bisher nächsten) und "Danach spielen"; Einstellungen dahinter; klare Knöpfe ("Nochmal
  einplanen", "Timer anhalten", "Anderer Song", "Jetzt starten"); Kapo und Tonart groß in der
  Pause und auf der Bühne vor dem Start (`KapoTonart`); Archiv-Tipp nimmt keinen Song mehr aus
  Versehen aus dem Set.
- B17: Kompakt war 2 dB lauter als das Nothing Phone 3a (gemessen per `dumpsys`: Nothing-Kurve
  endet bei −2 dB). `Mischpult.AUSGANG_DB = -2`, Medienlautstärke bleibt voll.
- B23 Show-Ruhe (`audio/ShowRuhe.kt`): "Bitte nicht stören" nur für Medien, solange TrikTrak die
  Lautstärke hält; danach genau die alte Regel zurück (Merker `files/ruhe-vorher.txt`). Jan hat
  den Zugriff erteilt (Einstellungen → Zugriff während „Bitte nicht stören“ → TrikTrak).
- B24 (Stand seit 2.1.2027: Z21): Androids Gehörschutz-Sperre für Kopfhörer/USB (Kompakt: Stufe 2 von 15, praktisch stumm)
  blockiert das Hochstellen ohne Meldung und kommt nach Spielzeit wieder. Jetzt großer Hinweis
  "Ton gedrosselt" mit Knopf "Ton freigeben" (`VolleLautstaerke.gedrosselt`, `freigeben()`).
  Simulation: `files/test-leise` + `files/test-gedrosselt`.
- Werkstatt: Songdaten-Tabelle (Titel, Tonart, Kapo, BPM; `Abgleich.textUndTeile` übernimmt sie);
  Plätze ohne Gesang benennen (B8, leerer Abschnitt "[Intro]", `Abgleich.ohneGesangBenennen`);
  B9 "Text ab hier ↓" rückt nur gesungenen Text, Intro/Solo bleiben an ihrer Zeit;
  B11 Seite "Gigs" (Regel "Mudita schützen" in `daten/GigAbgleich.kt`: Laptop ersetzt einen Gig
  nur, wenn er am Mudita seit dem Holen unverändert ist; sonst bleibt der Mudita-Stand, die
  Laptop-Fassung landet in `sicherungen/laptop-gig-*`; neue Gigs/Sets am Laptop haben negative
  Nummern, der Mudita vergibt echte); B12 Seite "Neue Songs" (vergleicht
  `Music\Backing Tracks\Nothingphone` mit dem Mudita-Ordner, kopiert per adb, App liest dann
  alle freigegebenen Ordner neu). Ansagen nimmt Jan nur am Mudita auf (seine Wahl).
- Gig- und Song-Senden verlangt App-Fassung 4 (`Geraet.GIGS_AB`), sonst sendet die Werkstatt
  nichts. Vor dem Senden holt sie frisch und meldet Konflikte.

**Jans Entscheidungen, die weiter gelten:**
- Text und Teile NUR am Laptop. Gigs, Setlisten, Songdaten, neue Songs am Laptop UND am Mudita.
  Ansagen nur am Mudita.
- Maßgeblich sind die fertigen Songs in `C:\Users\HUAWEI\Music\Backing Tracks\Nothingphone`
  (42 WAV). Umbenennen in "Mudita" ist erlaubt, aber jetzt hängen die Werkstatt
  (`NeueSongs.laptopOrdner`) und der Ordner auf dem Mudita daran: vorher anpassen.
- Bühne: 34 sp Barlow Condensed (Schmal), volle Seiten; live "gut lesbar, passt" (13.11.).
- Lautstärke in TrikTrak immer voll (minus 2 dB in der App).

**TrikTrak Werkstatt:**
- Start für Jan: Desktop-Symbol "TrikTrak Werkstatt" (oder `TrikTrak-Werkstatt.bat`), öffnet
  `http://127.0.0.1:47811`. Seiten: Songliste mit Teile-Karten, Text, Text aus dem Internet,
  Gigs, Gig-Check, Songdaten, Sicherungen; oben der Kasten mit dem Knopf „Abgleichen“ (seit 11.12.).
- Bauen: `JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" ./gradlew --no-daemon -q :werkstatt:test :werkstatt:installDist`.
  `installDist` nur, wenn Jans Werkstatt aus ist (sonst ist die jar gesperrt), danach startet die
  `.bat` den neuen Stand.
- Arbeitsdaten außerhalb des Repos: `C:\Users\HUAWEI\TrikTrak-Werkstatt\` (`bestand.json`,
  `zustand.json` mit `geaendert`, `gigsGeaendert`, `gigsGesendet`, `sicherungen/`). Holt beim
  Start automatisch, wenn der Mudita dranhängt.
- **Automatische Sicherung (seit 15.11., Jans Wunsch):** Windows-Aufgabe "TrikTrak-Sicherung"
  alle 5 Minuten → `TrikTrak-Werkstatt\TrikTrak-Sicherung-Start.exe` (ohne Fenster) →
  `TrikTrak-Sicherung.ps1`. Hängt der Mudita per USB dran, holt sie `bestand.json` und legt
  `sicherungen\mudita-JJJJMMTT-HHMMSS.json` an, nur bei Änderung (gleiches Format wie die
  Werkstatt, erscheint auf deren Seite "Sicherungen"; die neuesten 60 bleiben). Nur lesend.
  Log: `TrikTrak-Werkstatt\sicherung.log`. Quellen im Repo: `werkzeug/TrikTrak-Sicherung.ps1`
  und `werkzeug/TrikTrak-Sicherung-Start.cs` (Bauanleitung im Kopf); nach Änderung ps1 in den
  Datenordner kopieren. Aus/an: `Disable-ScheduledTask` / `Enable-ScheduledTask -TaskName "TrikTrak-Sicherung"`.
  Ersetzt NICHT das frische Sichern direkt vor eigenem Schreiben/Installieren.
- Selbst testen, ohne Jans Daten anzufassen: jars aus `werkstatt/build/install/werkstatt/lib/`
  in einen Scratch-Ordner kopieren, `java -Dtriktrak.daten=<Ordner mit /> -Dfile.encoding=UTF-8 -cp "lib/*" show.jangregersen.werkstatt.MainKt --ohne-browser`
  im Hintergrund starten (leerer Datenordner = frisch vom Mudita holen), per `curl` oder im
  eingebauten Browser testen (POST braucht `X-TrikTrak: 1`). Nur starten, wenn Jans Werkstatt aus
  ist; danach beenden (`Get-NetTCPConnection -LocalPort 47811 -State Listen | % { Stop-Process -Id $_.OwningProcess -Force }`)
  und prüfen, dass kein `java.exe` mit "werkstatt" mehr läuft. Sendet die Testinstanz, ändert
  das den echten Mudita: nur am Test-Gig "Testlauf", danach exakt zurückstellen und mit der
  Sicherung vergleichen (`cmp`).
- **Lehre 14.11.:** Unter Windows kommen doppelte Anführungszeichen nicht heil bei `adb shell`
  an. Pfade für die Mudita-Shell immer mit `Geraet.shText` (einfache Anführungszeichen) bauen.

**Studio One (an Jans Dateien geprüft):**
- Songs: `C:\Users\HUAWEI\Documents\Studio One\Songs*\<Ordner>\<Name>.song`, ZIP, darin
  `Song/song.xml`. Nur lesen, ZIP mit Latin-1 öffnen. Zeiten in Vierteln (`timeFormat="2"`) oder
  Sekunden (`timeFormat="0"`), auch gemischt. Ohne Arranger-Track nimmt die Werkstatt benannte
  Marker. Jan exportiert genau seine Arranger-Teile; über 3 s Längenunterschied = andere Fassung.
- Jans Labels sind lose ("Vers" auch über Refrains, "OURTO"): seine Teile sind Zeit-Fächer, der
  Text wird der Reihe nach hineingelegt.

**Kompakt (Gerät):**
- **GERÄTE-REGEL:** Installieren und Tippen nur mit Jans Ja im Chat (gilt pro Auftrag). Vor JEDEM
  Tipp `sh werkzeug/geraet.sh fokus`. Läuft TrikTrak mit einem Song: Finger weg. Jan nutzt den
  Kompakt selbst und hat oft Bluetooth-Kopfhörer verbunden.
- Vor jeder Installation `bestand.json` sichern und danach per `cmp` vergleichen (bisher immer
  Byte für Byte gleich). Rückwege: `.geraet/fassung5-2026-11-14.apk` (jetzt installiert), `.geraet/fassung4-2026-11-14.apk`,
  `.geraet/vor-b6-2026-11-13.apk`, `.geraet/vor-b2-2026-11-13.apk`, `.geraet/alt-2026-11-13.apk`;
  Daten zuletzt `.geraet/bestand-2026-11-15.json` (nach dem Gig), davor
  `.geraet/bestand-2026-11-14-elcirco-fertig.json`. Ältere Fassungen können
  `eingang.json` mit Gigs nicht lesen.
- **Lautstärke:** TrikTrak stellt die Medienlautstärke beim Öffnen für das aktuelle Ausgabegerät
  auf voll und gibt beim Verlassen genau dessen alte Stufe zurück (Lautsprecher stand zuletzt
  auf 12, Bluetooth-Kopfhörer auf 2). Für Tests mit Ton VORHER `files/test-leise` anlegen,
  danach löschen und prüfen. Gleichzeitig schaltet TrikTrak "Bitte nicht stören" (nur Medien) an
  und beim Verlassen zurück; prüfen mit `dumpsys notification | grep mZenMode`.
- Werte aus `dumpsys audio`: USB-Adapter "USB PnP Audio Device" läuft auf 15/15 = 0 dB;
  Gehörschutz-Sperre `mSafeUsbMediaVolumeIndex=20` (Stufe 2), Zustand zuletzt INACTIVE.
- Nothing Phone 3a ist per WLAN-adb erreichbar (Jan schaltet "Kabelloses Debugging" ein, dann
  `adb mdns services` → `adb connect`). Diente zum Vergleich der Lautstärke-Kurven.
- PIN-Sperre: Claude kann nicht entsperren. Gesperrt geht nur Sichern und Installieren.

**Werkzeuge:**
- App bauen: `JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" ./gradlew --no-daemon -q :app:testDebugUnitTest :app:assembleDebug`,
  danach `df -h /c` (14.11.: 17 GB frei). JSON-Tests gehören in `werkstatt/src/test` (in
  App-Unit-Tests ist `org.json` nur eine Attrappe).
- Gerät: `"$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" -s LD20241004967 …`, Sichern:
  `MSYS_NO_PATHCONV=1 adb … exec-out run-as show.jangregersen.buehne cat files/bestand.json > .geraet/bestand-DATUM.json`,
  Installieren: `adb … install -r app/build/outputs/apk/debug/app-debug.apk`.
- Steuern: `sh werkzeug/geraet.sh fokus | texte | tap "Text" [n] | shot name | key 25 | xy X Y`
  (Bilder in `.geraet/`). Starten: `adb … shell monkey -p show.jangregersen.buehne -c android.intent.category.LAUNCHER 1`.
  Symbol-Knöpfe stehen nicht in `texte`: Koordinaten aus einem Foto. Bühne unten: Liste ≈ (64,757),
  Play ≈ (286,757).
- Bash-Heredocs mit Kotlin/JS scheitern hier manchmal: Dateien mit dem Write-Werkzeug schreiben.
  Kein Python auf dem Laptop; für Auswertungen Java-Einzeldateien (`java Datei.java`) aus dem JBR.

**Code-Landkarte (nur das Nötige lesen):**
- Gemeinsam (App + Werkstatt, frei von Android-Teilen halten; Liste in `werkstatt/build.gradle.kts`):
  `lyrics/*` (Abschnitte, Zeitplan, Einmessung, Abgleich, Erkennung, Uebernahme),
  `daten/Modell.kt`, `daten/Aenderungen.kt`, `daten/BestandJson.kt`, `daten/GigAbgleich.kt`,
  `netz/Lrclib.kt`. Wer dort ändert, baut beide Testläufe.
- Nur App: `ui/Wurzel.kt` (Navi mit festem Weg, Hinweis "Ton gedrosselt"), `ui/SeiteSongWahl.kt`,
  `ui/SeiteBuehne.kt` (Bühne, Pausen-Bildschirm), `ui/SeiteSetliste.kt`, `ui/SeitenSong.kt`
  (Einstellungen-Karte, Mixer), `ui/SeitenArchiv.kt`, `ui/SeitenGigs.kt` (Karte "Show-Ruhe
  erlauben"), `spiel/Buehne.kt` (Zustand, Automatik, `jetztBereitlegen`), `audio/Mischpult.kt`
  (`AUSGANG_DB`), `audio/VolleLautstaerke.kt`, `audio/ShowRuhe.kt`, `audio/Import.kt`,
  `daten/Ablage.kt` (`eingangUebernehmen`, `neuSuchen`).
- Nur Werkstatt (`werkstatt/src/main/kotlin/…/werkstatt/`): `Main.kt` (alle `/api/`-Aufrufe,
  `sendenAlles`, `gigTun`), `Arbeit.kt` (Arbeitskopie, Gig-Basis, `gigsDarauflegen`),
  `StudioOne.kt` (`Vorschlag`, `nachHinten`/`nachVorn`), `Geraet.kt` (adb, `shText`,
  `musikKopieren`), `NeueSongs.kt`; Seite in `werkstatt/src/main/resources/web/`.
- Tests: `app/src/test/…/LyricsTest.kt`, `EinmessungTest.kt`, `LogikTest.kt`,
  `GigAbgleichTest.kt`; `werkstatt/src/test/…/WerkstattTest.kt`.

**Nicht TrikTrak, aber am 14.11. besprochen:** Jan hat eine Idee "Songaufbau" (Takte pro Teil aus
der Originalaufnahme erkennen → Studio-One-Vorlage für Drumloops) als eigenes Projekt
vorgemerkt. Notiz: `C:\Users\HUAWEI\Projektideen\Songaufbau.md`. Nicht in TrikTrak einbauen,
solange Jan es nicht sagt.

## Gerät: Grundwissen

- Mudita Kompakt, E-Ink, 480×800, Dichte 213. USB-adb, Seriennummer `LD20241004967`. Wird es
  nicht erkannt: `adb kill-server`, `adb start-server`, kurz warten. Die Verbindung setzt manchmal
  kurz aus (`geraet.sh` wartet bis 10 s).
- Nie `am start -S` / force-stop auf WebView-Apps (schwarzer Bildschirm bis zum Neustart).
- Lautstärketasten außerhalb von TrikTrak: MuditaOS gibt sie in jeder App an den Klingelton, nur Apps mit laufender
  MediaSession bekommen sie für die Musik. In WhatsApp stellt seit 2.1.2027 unser Tastenwächter 1.2 den Ton
  (`C:\Users\HUAWEI\kompakt-tastenwaechter\UEBERGABE.md`). Die Stufe merkt sich Bluetooth für jeden Kopfhörer einzeln.
  Meldet Jan „zu leise“ oder „Tasten tun nichts“: erst dort nachsehen, dann bei TrikTrak.
- In TrikTrak blättern die Lautstärketasten. Mudita bremst nachinstallierte Apps im Hintergrund;
  die Wiedergabe läuft als Vordergrund-Dienst trotzdem durch.
- Entwürfe: `sh entwuerfe/werkzeug/render.sh` rendert Vorschau-Bilder, `sh entwuerfe/werkzeug/bau.sh betrachter`
  baut die App "Entwürfe" (zeigt PNGs auf dem Kompakt, ohne TrikTrak anzufassen). Canvas:
  https://claude.ai/artifact/7BXLnocEYEibvLqdEqzeHo, Quelle in `entwuerfe/canvas/`.

## Bekannte Kleinigkeiten

Testsongs "Test Eins/Zwei/Drei" im Archiv (alle drei im Test-Gig "Testlauf"), Platzhalter-Lyrics in "Test Eins" und "Country Roads",
App-Symbol offen (inkOS zeigt nur Namen). Der Abschnitt
"Strophe 1" kann in einem Text zweimal vorkommen (Wiederholung); beim Umbenennen werden Strophen
neu durchgezählt.
