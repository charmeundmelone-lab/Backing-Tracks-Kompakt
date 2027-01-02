# Backing-Track-App für den Mudita Kompakt — Plan (Entwurf, 2026-11-09)

Stand: GrillMe Welle 1 mit Jan, noch kein Code.

## Entscheidungen von Jan

- Der Kompakt wird **alleiniger Zuspieler** auf der Bühne. Das alte Handy fällt weg.
- Ton: **erst Stereo wie bisher** (links Band fürs Publikum, rechts Click/Ansagen fürs Ohr),
  **USB-Multitrack zum CQ20B später** als zweiter Schritt.
- Mit einem Blick am Mikrofonständer lesbar: **jetziger + nächster Song, Restzeit, Lyrics**.
- Lyrics laufen **abschnittsweise** (ganze Strophe/Refrain als ruhige Seite, Umblättern beim
  Abschnittswechsel, Zeitpunkte aus der bisherigen Kalibrierung). Kein weiches Scrollen.
- Bedienung wie bisher, **Show-Automatik** trägt das Set. Das Verhalten der alten App ist gut
  und wird übernommen.
- **Loop fällt weg** (wird nie benutzt).
- Alles andere aus der alten App funktioniert laut Jan und wird übernommen: Archiv mit
  Ordner-Import, Song-Editor, Tempo-Filter, PDF-Lyrics, Gigs/Sets (Umschalten, Sortieren,
  gespielt, Restzeit), Ansagen, Pausen, Warnton, End-Aktionen, Mixer, Teleprompter-Kalibrierung.
- **Neu anfangen**: keine Datenübernahme vom alten Handy.
- **Vorbereitung komplett am Kompakt** (kein Laptop-Programm).
- **Schwarz auf Weiß**, wie Papier, Frontlicht für dunkle Bühnen.

## Gerätefakten (per adb gelesen)

- Android 12, arm64, 480×800 px bei 213 dpi (360×600 dp), 16 GB frei.
- Audio-Ausgänge laut System: Lautsprecher, Hörer, Bluetooth, USB-Audio (USB_DEVICE/USB_HEADSET).
  Ob eine Klinkenbuchse verbaut ist, lässt sich aus der Systemdatei nicht sicher ablesen →
  Ton-Test mit Jans echtem Kabel klärt das.
- Bekannte Kompakt-Fallen: Offline+-Schalter trennt die Mikrofone (Ansagen aufnehmen geht dann
  nicht), Mudita bremst nachinstallierte Apps im Hintergrund (RUN_ANY_IN_BACKGROUND,
  DuraSpeed), Lautstärketasten sind in vielen Apps zum Blättern belegt.

## Technik

- **Neue App mit eigenem Paketnamen in eigenem Repo** (`charmeundmelone-lab/Backing-Tracks-Kompakt`,
  privat, von Jan am 2026-11-09 so entschieden). Die alte App bleibt unverändert als Vorlage. Bewährter Kern wird übernommen
  und dabei durchgesehen ("sauber machen"): AudioEngine (ExoPlayer, Click rechts),
  Show-Automatik samt der Fixes vom 31.10., Datenmodell Songs/Gigs/Sets ohne Loop.
- **Oberfläche komplett neu für E-Ink**: keine Animationen, keine Wischgesten als einziger Weg,
  Seiten statt Scrollen, große Lato-Schrift, nur Schwarz/Weiß.
- Reihenfolge:
  1. Ton-Test am Kompakt: Stereo-Track über Jans Kabel, Click nur rechts. Scheitert das, ist
     alles andere egal.
  2. Entwürfe für den Bühnen-Bildschirm zeigen und mit Jan schärfen.
  3. Kern übernehmen und prüfen, dann Bildschirm für Bildschirm bauen, am Kompakt testen.

## Ton-Test am Kompakt (2026-11-09, erledigt)

Mini-App `show.jangregersen.tontest` (ohne Gradle gebaut, bleibt für den Kabeltest installiert):
Stereo-AudioTrack, links Akkord, rechts Click 120 BPM, Lautstärke 12 %.

- 48 kHz und 44,1 kHz laufen, Gerät arbeitet intern mit 48 kHz (256 Frames pro Puffer).
- 0 Aussetzer in 20 s, 15 s und 55 s. Wiedergabeuhr und echte Zeit laufen gleich
  (Abweichung unter 60 ms über 55 s).
- **Bildschirm 30 s aus: Ton läuft ohne Aussetzer weiter** (Vordergrund-Dienst, ohne eigene
  Ausnahmen für Muditas Hintergrund-Sperren).
- Latenz ca. 150–240 ms (großer Puffer, für Backing-Tracks ohne Belang).
- Ausgänge laut System: Hörer (mono), Lautsprecher (stereo), Telefon. USB-Audio meldet das
  System, ein USB-Gerät war nicht angesteckt (Port war mit dem Laptop belegt).
- **Nicht getestet:** der Weg über Jans echtes Kabel ins Pult. Das geht erst ohne
  Laptop-Kabel; Kommando dafür (Laptop per WLAN-adb oder Jan startet die App selbst):
  `adb shell am start -n show.jangregersen.tontest/.Start --ei sek 60 --ei rate 44100`.

## Design-Entscheidung (Claude, von Jan freigegeben: "volle Kontrolle")

Entwürfe: https://claude.ai/artifact/7BXLnocEYEibvLqdEqzeHo (sieben Bildschirme, 360×600 dp).
Auf dem Kompakt: App "Entwürfe" (`show.jangregersen.entwurf`), zeigt dieselben Bilder pixelgenau.

**Gewählt: Richtung B "Signal".** Jan hat B am 2026-11-09 am Kompakt geprüft: "sieht richtig gut aus".
Begründung aus dem Vergleich am echten Gerät:
- Schmale Schrift (Barlow Condensed / Semi Condensed) bringt bei gleicher Größe mehr
  Zeichen pro Zeile. Bei Richtung A (Serifen, Literata) brachen schon die Platzhalter-Zeilen
  und der Songtitel um, bei B nicht.
- Schwarzes Kopfband trennt "was läuft" sofort vom Rest, auch aus dem Augenwinkel.
- Nur Schwarz und Weiß, keine Grautöne (E-Ink zeigt Grau unruhig), keine Animationen.
- Lyrics 27 dp halbfett, Titel 38 dp, Restzeit 46 dp.

Festgelegte Bausteine:
- Kopfband: JETZT · Platz/Gesamt, Titel, Restzeit, Fortschritt als 20 Kästchen
  (gefüllt = gespielt). Ändert sich nur alle 5 %, also selten ein neues E-Ink-Bild.
- Lyrics abschnittsweise, Abschnittsname + Seitenpunkte. Schrift passt sich pro Abschnitt an
  (so groß wie möglich, nicht unter 24 dp). Zu lange Abschnitte werden an Leerzeilen geteilt,
  die Umblätter-Zeit wird anteilig nach Zeilen aus der Kalibrierung berechnet.
- Fußbereich: DANACH + nächster Song + Übergang (Ansage 0:20 / Pause 0:30 / nahtlos).
- Bedienleiste: Liste · Stopp · Pause/Play (schwarz) · Weiter, je 56 dp hoch.

## Bedienen ohne Scrollen

- **Bühne ↔ Setliste jederzeit, auch während der Song läuft** (Jans ausdrücklicher Wunsch):
  Knopf "Liste" in der Bedienleiste der Bühne und im Ansage-Bildschirm; in der Setliste ist
  das Kopfband der laufende Song mit Knopf "Bühne". Der Wechsel berührt die Wiedergabe nie.
  Tippen auf einen Song in der Setliste öffnet seine Karte (Ansage/Pause, als Nächstes),
  startet ihn aber nicht (Lehre aus der alten App: selectSong() würgte laufende Musik ab).
- **Listen sind Seiten**: feste Zeilenzahl pro Seite (Setliste 6 Songs à 64 dp),
  Blättern mit großen Knöpfen ‹ › unten, mit den Lautstärketasten (wie in Books) und per
  Wischen als dritter Weg. Seitenanzeige "Seite 1 von 2" mit Balken.
- **Springen statt Suchen** im Archiv: Tipp auf die Seitenanzeige öffnet ein A–Z-Raster
  (Buchstaben ohne Songs gestrichelt), darüber der Tempo-Filter.
- **Song verschieben = Aufnehmen und Ablegen**: "Verschieben" an, Song antippen → er ist
  "in der Hand" (gestrichelte Karte oben). Dann Zielsong antippen = "davor einfügen", oder
  "Ans Ende vom Set". Blättern nimmt den Song mit. Für kleine Schritte ▲ ▼ an der Karte.
  Kein Ziehen nötig.
- **Ansage/Pause** bekommt einen eigenen ruhigen Bildschirm: riesiger Countdown, nächster
  Song, Knöpfe Liste · Stopp · Starten.

## Bedienzonen (2026-11-09 abends, Claude, von Jan freigegeben: "voll auf deine Expertise")

Ziel: Profi auf der Bühne, kein Suchen in Menüs. Jede Live-Aktion höchstens zwei Tipps weit,
jede Bedienung hat auf jeder Seite denselben Platz.

1. **Oben, schwarzes Band = was läuft.** Immer der bereite oder laufende Song, Tipp = Bühne.
2. **Darunter die Seitenzeile:** links „‹“ zurück, Mitte Titel, rechts genau EIN Knopf für den
   wichtigsten Seitenwechsel (Setliste: „Sets“, Archiv: „Fertig“ bzw. „Songs holen“).
3. **Mitte = Inhalt als Seiten**, nie scrollen. Blättern auch mit den Lautstärketasten.
4. **Unten die feste Bedienleiste, daumennah:** außen immer die Blätterpfeile ‹ ›, dazwischen
   die Aktionen der Seite. Bühne: Liste · Stopp · Play · Weiter. Setliste: + Song · Umstellen.
5. **Hinweise erscheinen unten über der Leiste**, nie über Kopfband oder Knöpfen, und lassen
   Tipps durch. Fehler bleiben oben, bis man sie wegtippt.
6. Menüs („…“) nur noch für Seltenes, das live nie gebraucht wird (Set umbenennen, löschen).

Live-Wege:
- **Song dazuholen:** Setliste → „+ Song“ → Song antippen. Fertig. Oben steht ein Umschalter
  „Als Nächstes | Ans Ende“. Liegt ein Song aus dem Set bereit oder läuft, ist „Als Nächstes“
  vorgewählt; mehrere nacheinander behalten ihre Reihenfolge (2, 3, 4 …). Ein Haken-Tipp nimmt
  den Song wieder heraus, außer dem gerade bereiten.
- **Umstellen:** Setliste → „Umstellen“ → Song aufnehmen → vor Zielsong ablegen.
- **Song vorziehen:** Song antippen → „Als Nächstes“ (Karte), unterbricht nie.
- **Set wechseln:** Setliste → „Sets“.

## Schriftgröße (2026-11-09 abends)

Jan ist kurzsichtig und fand Schriften teils zu klein ("mach das Beste"). Entscheidung: Stufe 3
"Bühnenschrift" als Standard (`Schriftbild` in `ui/Bausteine.kt`): nichts unter 17 sp,
Etiketten 16 sp statt 11 sp, Text bis 30 sp um 16 % größer; Titel, Restzeit und Countdown
(ab 30 sp) unverändert. Damit alles passt, statt kleinerer Schrift weniger Text:
- Song-Karte: Beschriftungen von Pause und Songende links in der Zeile, unten eine Zeile
  Bearbeiten · Mixer · Entfernen, "Wieder offen" neben dem Hauptknopf.
- Hinweis "auch mit den Lautstärketasten" entfernt, Setliste oben nur "4/8 · noch 16 min",
  A–Z-Kästchen zeigen nur die Zahl, kurze Texte ("Keine Lyrics", "Tipp löschen").
Alle 16 Bildschirme in Stufe 3 am Kompakt fotografiert und geprüft, nichts abgeschnitten.
Zum Vergleichen bleibt `files/schrift.txt` (0–3) als Überschreibung.

## Weitere Bildschirme (2026-11-09, Richtung B)

Alle 14 Entwürfe liegen im Canvas und als Bilder in der App "Entwürfe" (Reihenfolge:
Bühne, Setliste, Ansage, Set wechseln, Song-Karte, Verschieben, Gigs, Archiv, A–Z, Editor,
Einmessen, Mixer, dann die verworfenen Richtungen A und C).

- **Kopfband-Regel:** Das schwarze Band oben zeigt immer den laufenden Song, sobald etwas
  läuft (Tipp darauf = zur Bühne). Läuft nichts, steht dort der Titel der Seite.
- **Gigs:** Karten mit Datumsblock, der nächste Gig hat einen schwarzen Datumsblock.
  Umschalter Gigs | Archiv oben. "Neuer Gig" unten.
- **Set wechseln:** ein Gig mit seinen Sets als große Karten (12 Fortschrittskästchen,
  laufendes Set schwarz). Schalter "Nach dem Set automatisch ins nächste", Sets sortieren,
  neues Set.
- **Song-Karte im Set** (Tipp auf einen Song, unterbricht nie): Als Nächstes spielen,
  Ansage anhören/neu aufnehmen, Pause danach (− keine +), Am Songende Weiter/Anhalten,
  Song bearbeiten, aus dem Set nehmen. Für gespielte Songs zusätzlich "Wieder auf
  nicht gespielt" (alter offener Wunsch aus der Backing-Tracks-App; im Entwurf nicht gezeichnet,
  weil dort ein offener Song gezeigt wird).
- **Archiv:** Seiten mit Anfangsbuchstabe groß oben links. Im Modus "Hinzufügen zu Set"
  hat jeder Song ein Plus, schon enthaltene einen schwarzen Haken. Mitte unten "A–Z · Seite"
  öffnet den Sprung.
- **Song-Editor:** drei Reiter (Daten, Lyrics, Ansage). Daten: Titel, Interpret, Tonart,
  Kapo (− +), Tempo (− + und Mittippen), unten die gefundenen Audiodateien mit Haken.
- **Lyrics einmessen:** Song läuft, Liste der Abschnitte, riesiger Knopf
  "JETZT BEGINNT Strophe 2". Letzten Tipp löschen, 10 s zurück.
- **Mixer:** pro Song, getrennt nach "Fürs Publikum · links" (Drums, Bass, Keys, Vocals) und
  "Nur im Ohr · rechts" (Click, Ansage). Stufen statt Schieberegler: − / 10 Balken / + / AUS.
- Arbeitstitel im Entwurf: "Bühnenblatt" (der App-Name ist noch nicht entschieden).

Werkzeug: `entwuerfe/werkzeug/render.sh` rendert alle Canvas-Dateien neu nach
`betrachter/assets`, danach `bau.sh betrachter` und per adb installieren.

## Offen (Welle 2)

- Kabeltest ins Pult: Jan verzichtet darauf, sein Kabel lief bisher immer. Ohne Kabel geprüft
  (2026-11-09): Kompakt meldet USB-Host-Betrieb (`android.hardware.usb.host`), USB-Audio-Treiber
  fest im Kernel (`CONFIG_SND_USB_AUDIO=y`), USB-Audio-HAL (`audio.usb.default.so`) und
  USB-Ausgang in der Audio-Policy. Der erste echte Gig-Probelauf ersetzt den Kabeltest.
- App-Name: erledigt, "TrikTrak" (Jan, 9.11.).
- Nächster Schritt: Kern aus der alten App übernehmen und dabei durchsehen, dann Bildschirm für
  Bildschirm bauen.

## Stand der App (2026-11-09 abends)

App-Code liegt in `app/` (Paket `show.jangregersen.buehne`, Name auf dem Gerät "TrikTrak"
(von Jan am 9.11. gewählt)). Gebaut mit Compose (nur foundation, kein Material),
eigene Ton-Engine (Mischpult, seit 9.11. abends statt Media3), Daten als JSON-Datei (`files/bestand.json`) statt Room.

Aufbau:
- `daten/`: Modell (Song, Gig, SetListe, Eintrag), Ablage (JSON, verzögertes Sichern),
  reine Änderungsfunktionen (verschieben, als Nächstes, nächster Song …).
- `audio/`: Engine (Schnittstelle für die Bühne), Mischpult (ein Faden, eine AudioTrack, alle Spuren
  sample-genau gemischt, Band fest links, Click/Cue/Ansage fest rechts, live regelbar), Quellen
  (WAV direkt, sonst MediaCodec), Spuren (Stereo-Datei oder Einzelspuren,
  Rolle aus dem Dateinamen), Import (Ordner-Regel der alten App, liest "KeyA K2" aus Namen),
  Aufnahme, Warnton, PDF-Lyrics.
- `spiel/Buehne.kt`: zentraler Steuerteil in der Application (überlebt Bildschirmwechsel),
  Show-Automatik (Ansage nach, Ansage vor, sonst stille Pause mit Warnton im letzten Drittel),
  Songende per STATE_ENDED, Vorladen des nächsten Songs, Set-Ende mit automatischem Wechsel.
  `WiedergabeDienst` hält den Prozess als Vordergrund-Dienst am Leben.
- `lyrics/`: Abschnitte (Labels wie [Chorus] werden deutsch), Einmess-Punkte, Seitenlauf.
- `ui/`: alle 14 Bildschirme aus den Entwürfen, Seitenlisten ohne Scrollen,
  Lautstärketasten blättern.

Am Kompakt getestet (9.11.): Import von 42 Stereo-Songs aus "Nothingphone" (in Sekunden),
Einzelspuren-Ordner, A–Z-Sprung, Gig anlegen mit Datum, Songs ins Set, Reihenfolge per
Aufnehmen/Ablegen über zwei Seiten, Song-Karte, Pause einstellen, Show-Automatik
(Song → 10 s Pause mit Countdown → nächster Song startet → "hält an" → nächster liegt bereit),
Lyrics abschnittsweise nach Einmess-Punkten und von Hand.
Noch nicht am Gerät getestet: Ansage aufnehmen (braucht Mikrofon-Erlaubnis von Jan),
Einmessen-Bildschirm, Mixer mit Einzelspuren, Probe im Editor, PDF-Import,
Wiedergabe mit ausgeschaltetem Bildschirm in der echten App, Kabel ins Pult.
Nicht übernommen: "Frei spielen" während einer Pause (selten gebraucht, kann nachkommen).
Testdaten auf dem Kompakt: Gig "Testgig", Ordner Music/Backing Tracks/Kurztest (3 Songs à 8 s).

Nachtrag 9.11. abends: Mixer, Editor-Probe, Einmessen, PDF-Import und Wiedergabe mit
ausgeschaltetem Bildschirm am Gerät geprüft. Ansage-Aufnahme und Ansage in der Automatik
(nur rechts) ebenfalls geprüft. Alle Gerätetests aus Welle 1 sind damit durch.

## Lyrics-Paket (Loop ab 12.11.)

Auftrag von Jan (12.11. abends, "vertraue dir voll und ganz", in einer Loop fertig machen, danach
die ganze App auf Herz und Nieren testen). Entwürfe: `entwuerfe/texte-holen/` (entwurf.html,
buehne.html, Bilder im Betrachter vorne). Quelle der Texte: LRCLIB (frei, ohne Konto,
User-Agent mit App-Namen Pflicht, Suche `/api/search?q=`, nacheinander mit Pause anfragen).
Test 12.11. mit Jans Titeln: 37/41 sofort, mit Suchwort 40/41.

Entscheidungen (Claude, Jan hat freie Hand gegeben):
- **Titel im Kopfband:** überall eine feste Größe statt Verkleinern. Langer Titel bricht in eine
  zweite Zeile um (gleiche Größe), die Kopfhöhe steht pro Song fest und ändert sich nie während
  des Songs. Restzeit wandert in die obere Zeile rechts.
- **Danach-Zeile:** immer sichtbar, aber kompakt in einer Zeile (kein Umbau gegen Songende, kein
  Neuaufbau der Seiten). Gewinn: mehr Platz für Lyrics.
- **Etiketten:** Pille oben links (Refrain schwarz, Strophe Rand, Bridge gestrichelt, Vorrefrain
  Rand dünn), rechts "dann <nächster Abschnitt>". Refrain-Text fett mit Strich links, Bridge
  gestrichelter Strich.
- **Orientierung (Ersatz fürs Mitscrollen der alten App, E-Ink-tauglich):** kein Laufen des
  Textes. Seite = Abschnitt, Blättern mit 1,5 s Vorlauf vor dem Einmess-Punkt. Innerhalb der
  Seite zeigt ein schwarzer Keil links die aktuelle Zeile und springt Zeile für Zeile im
  Songtempo (nur dieser kleine Bereich ändert sich). Zeilenzeiten: aus den Zeitmarken der
  Datenbank, auf Jans Einmess-Punkte gestreckt; ohne Zeitmarken nach Textlänge verteilt.
  Auf der letzten Zeile erscheint unten die erste Zeile des nächsten Abschnitts als Vorschau.
- **Automatisch eingemessen:** Passt die Länge des Originals bis auf ±3 s zur Länge des Tracks,
  setzt die App die Einmess-Punkte aus den Zeitmarken vor (als "vorläufig" gekennzeichnet,
  im Einmessen korrigierbar).
- **Abschnitte erkennen:** Wiederholter Block = Refrain, wiederholt direkt davor = Vorrefrain,
  einmaliger Block nach dem 2. Refrain = Bridge, aufeinanderfolgende Strophen-Stücke werden
  zusammengelegt. Danach immer die Seite "Abschnitte prüfen".
- Lyrics bleiben Text mit `[Etikett]`-Zeilen (von Hand änderbar). Zeitmarken liegen getrennt
  im Song (`zeilenZeiten`, `originalMs`) und gelten nur, solange die Zeilenzahl passt.

Arbeitsliste (abhaken mit [x], Datum dazu):
- [x] L1 Titel im Kopfband einheitlich (Bühne + Song-Karte), Danach kompakt (12.11., Gerätetest in L8)
- [x] L2 Logik: LRC lesen, Abschnitte erkennen, Zeitplan (Zeile + Seite), Vorschlag Einmess-Punkte; Unit-Tests
- [x] L3 Netz: LRCLIB-Suche (INTERNET-Recht, User-Agent, Pausen, Fehlertexte, Offline+-Hinweis)
- [x] L4 Ablauf "Texte holen" (Archiv-Feld, Ist es dieser?, Anderer/Suchwort, Nicht gefunden, Fertig) + "Text suchen" im Song
- [x] L5 Seite "Abschnitte prüfen" (Etikett ändern, mit vorigem zusammen)
- [x] L6 Bühne: Pillen, Refrain-/Bridge-Strich, "dann …", Zeilen-Keil, Vorschau, Vorlauf
- [x] L7 Einmessen: Etiketten, vorläufige Punkte, Zeilenzeiten neu strecken
- [ ] L8 Gerätetest aller neuen Abläufe am Kompakt (echte Songs). Pflicht: Bühne mit Offline+ an / ohne Netz prüfen (Jan 12.11.: App muss komplett offline gehen; Texte liegen nach "Ja" in bestand.json)
- [ ] L9 Gesamttest der App auf Logikfehler (alle Seiten, Show-Automatik, Daten), Fehler beheben.
  Prüfmaßstab (Jan, 12.11.): testen, als wäre ich Jan beim Auftritt. Sänger mit umgehängter
  Gitarre, Kompakt am Mikroständer (ca. 60–80 cm Abstand), Hände meist an der Gitarre, nur
  kurze Blicke und einzelne Tipps zwischen zwei Akkorden. Alles Wichtige muss aus der Entfernung
  lesbar sein, kein Tipp darf etwas Unumkehrbares auslösen, nichts darf springen oder verwirren.
  Dazu (Jan 12.11.): alles verständlich und intuitiv, jeder Knopf sagt in einfachen Worten, was
  passiert, jede Seite erklärt sich ohne Anleitung.
- [ ] L10 Übergabe in CLAUDE.md, Gedächtnis, Loop beenden

Stand 12.11. ca. 23:35 (Jan geht schlafen, Loop läuft weiter bis zum Wochenlimit):
- Am Gerät geprüft: Texte holen (einzeln, Two Princes), Abschnitte prüfen, Bühnentest mit
  mitlaufendem Keil + Blättern + geteilter Strophe, Einmessen mit Text, Weiter/Neu einmessen.
  Two Princes hat Text + Test-Einmesspunkte (aus dem Original umgerechnet, nicht von Jan).
- Zuletzt installiert: neue Danach-Zeile (Titel volle Breite, 2 Zeilen) – am Gerät NICHT mehr
  angesehen. Nach dem Neuinstallieren lag kein Song mehr bereit (Jan wählt das Set morgen neu).
- **GERÄTE-REGEL bis Jan es freigibt: nichts mehr am Kompakt installieren oder antippen.**
  Jan spielt am Fr 13.11. den Gig "Bar Eriksson" (8 Songs, keiner hat bisher Lyrics).
- Offen für L8/L9: Sammellauf "Texte holen" (mehrere Songs) am Gerät, Offline+-Test,
  Setliste: lange Titel werden neben den Kästchen (0:30, weiter) abgeschnitten → Kästchen in
  zweite Zeile; Seite "Keine Lyrics" auf der Bühne nutzt den Platz nicht.
  (Nachtrag 12.11. 23:50: Setliste zweizeilig und Sammellauf am Gerät geprüft, erledigt.)

### Umbau 13.11. nachts: eigener Ablauf + Zeilen-Tipps (Jans Wünsche, wörtlich sinngemäß)

1. "Es muss immer ersichtlich sein, welche Zeile ich gerade singen soll" – beim Einmessen UND
   auf der Bühne, mit Kontext oben und unten.
2. Jan singt oft NICHT in Originalstruktur: lässt Refrain/Strophe weg, bringt Teile an anderer
   Stelle wieder, lässt Teile ganz weg – individuell pro Song.
3. Einmessen ganz genau: "das Gesungene eintippen" – jede Zeile tippen, wenn sie gesungen wird.
4. Teile frei verschieben/einfügen (auch Instrumental ohne Text), vor UND nach dem Einmessen,
   "muss immer nachträglich möglich sein".

Umsetzung (Code fertig, baut, Unit-Tests grün, am Gerät NOCH NICHT getestet):
- Modell `lyrics/Zeitplan.kt`: Songtext = Vorrat an Abschnitten. **Ablauf** = Liste `Teil`
  (abschnitt-Index oder `Ablauf.INSTRUMENTAL`, `startMs` -1 = nicht eingemessen, `zeilenMs` =
  getippte Zeilenanfänge) in Spielreihenfolge, gespeichert im Song-Feld `marken`
  ("a:ms" oder "a:ms:z1|z2|…", kommagetrennt; leer = alle Abschnitte in Textreihenfolge).
  Alte Daten ("a:ms") werden weiter gelesen. `Zeitplan.zeilenStarts`: getippte Zeilen exakt,
  Rest im Abstand des Originals (LRCLIB-Zeitmarken), sonst nach Textlänge.
- Seite **Teile & Ablauf** (`ui/SeitenTexte.kt`, `TeileUndAblauf`, Seite.Pruefen; auch nach
  "Ja, übernehmen" in Texte holen): Teil antippen → ↑ ↓, Doppeln, Weg, Etikett (Palette, springt
  weiter, "Mit vorigem verbinden" = Text-Bruchstücke zusammenlegen), + Instrumental, + Teil
  (aus dem Vorrat). Änderung nach dem Einmessen → Zeiten ab dieser Stelle gelöscht, Hinweis
  "ab Teil N bitte weiter einmessen".
- **Einmessen** (`ui/SeiteEinmessen.kt`, ersetzt das alte in SeitenSong.kt): großer Knopf zeigt
  die nächste Zeile ("Tippen, wenn du singst") bzw. "<Teil> beginnt" + erste Zeile; Tipp =
  Zeilenanfang. Oben Kontext: Zeile davor, laufende (fett, voller Keil), nächste (hohler Keil),
  Anfang des nächsten Teils. Darunter: Anderer Teil (Zeit sofort gemerkt, dann wählen → wird
  eingefügt), Auslassen (nächsten Teil aus dem Ablauf nehmen), Tipp weg, −10 s.
  Nicht laufend: Ablauf-Liste mit Zeiten, Song starten / Bühne prüfen / Weiter / Neu einmessen.
- **Bühne** (`ui/SeiteBuehne.kt`): Seiten in Ablauf-Reihenfolge (Wiederholungen, Instrumental-
  Seite), Keil nach `zeilenStarts`, Blättern 1,5 s vorher.

Prüfung 13.11. vormittags (ohne Gerät; baut, 49 Unit-Tests grün, am Gerät NOCH NICHT getestet):
- Einmess-Regeln stehen jetzt in `lyrics/Einmessung.kt` (ohne Bildschirm, Tests in
  `EinmessungTest.kt`); `SeiteEinmessen.kt` ruft sie nur noch auf.
- Kein Tipp löscht mehr Arbeit ohne Rückfrage: "Neu einmessen" fragt erst ("Ja, von vorn"),
  und löscht nur, wenn der Song wirklich startet (vorher: Zeiten weg, auch wenn ein Set-Song
  lief und die Probe verweigert wurde). "Weiter einmessen" löscht nichts mehr, spielt 5 s vor
  dem letzten Tipp weiter. In Teile & Ablauf kommt eine Rückfrage, sobald eine Änderung
  eingemessene Zeiten kosten würde. "Weg" lässt die Zeiten der anderen Teile stehen (der Track
  ändert sich ja nicht).
- Tipp-Zeit genau (`Buehne.positionJetzt()`, vorher bis 200 ms zu früh). Doppeltipp unter
  300 ms zählt nicht.
- "Anderer Teil": Steht der gewählte Teil ohnehin als Nächstes im Ablauf, wird er genommen
  statt doppelt eingefügt (Fall: letzte Zeile nicht getippt, Refrain beginnt).
- Text von Hand ändern (Editor, PDF anhängen) zieht den Ablauf mit
  (`Ablauf.nachTextAenderung`), vorher zeigten die Teile danach auf falsche Abschnitte.
- Alte Daten (nur eingemessene Abschnitte gespeichert) bekommen beim Laden alle Abschnitte
  (`Ablauf.ausAltemStand`, Kennzeichen `"ablauf": 1` im Song).
- Teile & Ablauf: "Mit vorigem verbinden" nur, wenn der Teil darüber im Text direkt davor
  steht; Etikett-Modus überspringt Instrumental.
- Bühne: Auf einer Instrumental-Seite steht unten immer die erste Zeile des nächsten Teils.
- Einmessen: Die Laufzeit im Kopf zeichnet allein neu (Vorgriff auf A2, E-Ink-Ruhe).

Arbeitsliste ab hier (für die nächste Session):
- [x] A1 (13.11. früh am Gerät, Ergebnis unten) Neuen Bau am Kompakt testen (nur nach Jans OK; Gig "Bar Eriksson" am Fr 13.11.!):
  Two Princes: Teile & Ablauf (verschieben, doppeln, Instrumental, Etikett, verbinden),
  Einmessen Zeile für Zeile mit Anderer Teil/Auslassen/Tipp weg/−10 s, danach "Auf der Bühne
  prüfen": Keil exakt, Wiederholung und Instrumental-Seite richtig, "dann …" stimmt.
- [ ] A2 (Lesbarkeit erledigt, Ergebnis unten; OFFEN: E-Ink-Ruhe muss Jan mit eigenen Augen sehen) Darstellung am Gerät prüfen: Einmessen-Kontext lesbar (21 sp), nichts abgeschnitten,
  langer Teilname auf dem großen Knopf, E-Ink ruhig (Einmessen zeichnet alle 200 ms neu → falls
  Flackern: Position nur bei Zeilenwechsel neu zeichnen, wie auf der Bühne mit derivedStateOf).
- [ ] A3 (Code geprüft: Meldung "Kein Internet. Ist WLAN an und der Offline+-Schalter aus?" ist da, `netz/Lrclib.kt`; OFFEN: am Gerät mit Offline+) L8-Rest: Bühne mit Offline+ an (Jan schaltet; Schalter ist Hardware), Texte holen
  ohne Netz → verständliche Meldung.
- [ ] A4 (Technik-Durchlauf erledigt, Ergebnis unten; OFFEN: Jans Test mit Gitarre am Mikroständer) L9 Gesamttest aus Jans Sicht (Gitarre um, Kompakt am Mikroständer 60–80 cm, kurze
  Blicke, Tipps zwischen zwei Akkorden): Set mit Test-Gig "Testlauf" (liegt schon an: Set 1 mit
  Test Eins; Test Zwei hat Ansagen, Two Princes hat Text), Show-Automatik, Pause, Ansage,
  Bühne ↔ Setliste während der Wiedergabe. Danach Test-Gig mit Jans OK löschen.
- [x] A5 (13.11., vorgezogen, braucht kein Gerät; entfernt) Aufräumen: `Abschnitte.markenLesen/markenSchreiben/markenNachZusammenlegen` und
  `Seitenlauf` sind Altlast (nur noch LogikTest) – entfernen oder auf Ablauf umstellen.
- [x] A6 (Jan, 13.11.: kein Regler; beim Öffnen volle Medienlautstärke, bleibt so, solange die App offen ist. Umgesetzt in `audio/VolleLautstaerke.kt`, am Gerät geprüft) Offene Idee (nicht umgesetzt, Jan fragen): In TrikTrak blättern die Lautstärketasten,
  Jan kann dort die Medienlautstärke nicht ändern → evtl. Lautstärke-Anzeige/-Regler in der App.
- [x] A7 (13.11. mittags: CLAUDE.md neu geschrieben, Arbeitsliste B am Ende dieser Datei) Übergabe in CLAUDE.md + PLAN.md nachziehen.

Gerätetest 13.11. früh (Bau von ca. 07:00 installiert, Jan hatte freigegeben):
- A1 an Two Princes: Verschieben fragt vor Zeitverlust (Abbrechen und Ja geprüft), Doppeln,
  + Instrumental, Etikett (Instrumental gesperrt), Weg (fragt bei eingemessenem Teil).
  Einmessen: Zeilen tippen, Letzter Tipp weg, 10 s zurück, Anderer Teil (nimmt den nächsten
  Teil, ohne ihn zu doppeln), Teil auslassen, Neu einmessen fragt, Weiter einmessen löscht
  nichts. Bühne: Keil + Rahmen auf der getippten Zeile, Seite blättert nach dem eigenen Ablauf,
  "dann …" stimmt, Instrumental-Seite mit Vorschau. Nur per Unit-Test geprüft, nicht am Gerät:
  "Mit vorigem verbinden" (ändert den Text) und der Doppeltipp-Schutz (adb tippt zu langsam).
- A2, am Gerät gefunden und behoben: Liste in Teile & Ablauf sprang beim Antippen (gewählter
  Teil rutschte nach oben, dadurch falscher Teil getroffen) → `Zeige.nurWennVerdeckt`; jetzt
  5 Teile pro Seite. Einmessen: vier Knöpfe waren abgeschnitten → zwei Reihen ("Anderer Teil",
  "Teil auslassen", "Letzter Tipp weg", "10 s zurück"); Kontext zeigt nur ganze Zeilen.
  Bühne: Rahmen um die laufende Zeile (Keil allein war aus 60–80 cm zu klein).
- A4 Technik: Test-Set gespielt, Bühne ↔ Liste während der Wiedergabe, Set-Ende, Song mit
  Ansagen + "hält an" → nächster Song bereit. Pause-Ansicht heute nicht noch einmal gespielt;
  ihr Code (spiel/Buehne.kt, AnsageAnsicht) ist gegenüber dem Bau vom 12.11. unverändert.
- Stand der Testdaten: Two Princes hat jetzt 11 Teile (Teil 5 = Instrumental), 4 eingemessen
  (von Claude per adb getippt, also Zufallszeiten: Jan misst neu ein). Section 5 heißt jetzt
  "Strophe 3" (vorher zweites "Strophe 1", durch Umbenennen neu gezählt). Test-Gig "Testlauf":
  Set 1 enthält andere Testsongs als vorher, alles gespielt. Sicherungen in `.geraet/`:
  `bestand-2026-11-13.json` (vor allen Tests), `alt-2026-11-13.apk` (Bau vom 12.11.).

### Jans Rückmeldung 13.11. vormittags (nach eigenem Test) – NICHTS umsetzen, erst vorschlagen

Jan wörtlich sinngemäß: "Ich möchte nicht, dass du irgendetwas änderst. Schlag mir sinnvoll vor,
wie es weitergeht." Stand: nur Vorschläge, Entscheidung offen.
1. Einmessen selbst "hat gut geklappt", der Keil läuft am Text entlang.
2. Teile neu ordnen am Kompakt: Jan kommt durcheinander. Er sieht pro Teil nur den ersten
   Textschnipsel, nicht den ganzen Text. Muss ausgeschlossen sein, dass er irgendwo
   durcheinandergerät.
3. Jan ist kurzsichtig: Der Bühnentext ist für ihn schwer lesbar (trotz Stufe 24–31 sp).
4. Lautstärke: in der App immer volle Medienlautstärke, von vornherein (früher aus Versehen
   halbe Lautstärke gehabt). Achtung: Am Gerät standen am 13.11. 5/15, CLAUDE.md nannte das
   bisher "Jan nutzt 5/15". Mit Jan klären.
5. Jans Idee: den "Editor" (Text, Teile, Reihenfolge) auf den Laptop auslagern. Und: seine
   Songteil-Labels aus Studio One übernehmen.

Geprüft (nur gelesen, 13.11.): Studio-One-Songs liegen in `Documents/Studio One/Songs*/*/*.song`.
Eine `.song` ist ein ZIP; in `Song/song.xml` steht der Arranger-Track:
`<ArrangerEvent start="140" length="32" name="Vers" …/>` (Start und Länge in Viertelnoten),
dazu `TempoMapSegment tempo="0.526…"` (Sekunden pro Viertel) und der Marker-Track
(`<MarkerEvent name="Chorus" start="…"/>`). 108 von 145 Songs haben Arranger-Teile mit Namen
(Intro, Vers, Chorus, Bridge, Instr, Tag, Outro, END), 11 haben benannte Marker (z. B.
ENGISHMAN), keiner nutzt die Lyrics-Spur. Damit lassen sich Jans Teile samt Reihenfolge UND
Startzeit auf dem Track auslesen. Vorbehalte: Das Format ist nicht offiziell beschrieben (aus
Jans Dateien abgelesen, Studio One 7); der Versatz zwischen Song-Anfang und exportierter Datei
muss an einem echten Song geprüft werden; welche `.song` zu welchem Track gehört, muss Jan
einmal zuordnen (Ordner heißen oft nur nach Datum).

Volle Lautstärke (13.11., Jans ausdrücklicher Auftrag: "sobald ich die App öffne … und das soll so
bleiben, solange die App geöffnet ist"): `audio/VolleLautstaerke.kt`. Gilt, solange die App zu
sehen ist oder ein Song/eine Pause läuft (auch bei dunklem Bildschirm); wird sie von außen
verstellt, springt sie zurück auf voll. Beim Verlassen der App kommt die Lautstärke von vorher
zurück (Claudes Entscheidung, damit Kopfhörer in anderen Apps nicht plötzlich auf voll stehen;
Jan weiß es, kann geändert werden). Am Gerät geprüft: 5 → öffnen 15 → von außen 7 gesetzt → 15 →
Home 5 → öffnen 15. NICHT geprüft: mit Jans Kabel/Anlage (Android kann mit Kopfhörer-Ausgang
eine Schutzgrenze setzen; dann zeigt die App "Die Lautstärke lässt sich nicht auf voll stellen").
Tests am Gerät: vorher `run-as show.jangregersen.buehne touch files/test-leise` (dann fasst die
App die Lautstärke nicht an), danach die Datei wieder löschen.

Fertige Songs (Jan, 13.11.): In Studio One liegen auch Entwürfe. Maßgeblich sind die fertigen
Dateien in `C:\Users\HUAWEI\Music\Backing Tracks\Nothingphone` (42 WAV; Jan: Ordner darf in
"Mudita" umbenannt werden, noch NICHT umbenannt). Abgleich nach Namen (nur gelesen): 31 der 42
haben einen gleichnamigen Studio-One-Song, 27 davon mit Arranger-Teilen. Ohne automatischen
Treffer: Dont look back in anger, Ein Hoch auf uns, Englishman in New York (heißt in Studio One
"ENGISHMAN", hat Marker statt Arranger-Teile), Friday Love, Grenade, Put your records drums new,
Remember us (2×), Sunny, Talking Revolution, Thats alright Mama. Für die müsste Jan die
Studio-One-Datei einmal von Hand zuordnen oder die Teile ohne Studio One anlegen.

### Laptop-Programm "TrikTrak Werkstatt" (begonnen 13.11. vormittags, Jans Auftrag)

Entscheidungen von Jan (13.11.):
- "Alles Sinnvolle in ein Laptop-Programm, das wir später mit dem Mudita synchronisieren."
- Text und Teile: NUR am Laptop (am Mudita ansehen und einmessen, nicht mehr umbauen).
- Gigs, Setlisten, Songdaten, neue Songs, Ansagen: am Laptop UND weiter am Mudita.
- Maßgeblich sind die fertigen Songs in `Music\Backing Tracks\Nothingphone`, nicht die Entwürfe.
- Claudes Entscheidung (Jan fragte, was am sinnvollsten ist): Bau in drei Stufen.
  Stufe 1 Text & Teile + Studio One, Stufe 2 Gigs & Setlisten, Stufe 3 neue Songs, Songdaten,
  Ansagen.

Stand Stufe 1 (baut, 11 + 6 neue Tests grün, im Browser an einer Datenkopie geprüft):
- Modul `werkstatt/` (Kotlin/JVM, kleiner Server nur auf 127.0.0.1, Seite im Browser). Benutzt
  DENSELBEN Code wie die App (`lyrics/*`, `daten/Modell.kt`, `Aenderungen.kt`, neu
  `daten/BestandJson.kt`, `lyrics/Abgleich.kt`), nichts doppelt.
- Start: Doppelklick auf `TrikTrak-Werkstatt.bat` (Fenster offen lassen). Bauen:
  `./gradlew --no-daemon -q :werkstatt:installDist`, Tests `:werkstatt:test`. Anschluss 47811
  (8765 ist auf Jans Laptop belegt), weicht bei Bedarf aus.
- Arbeitsdaten AUSSERHALB des Repos: `C:\Users\HUAWEI\TrikTrak-Werkstatt\` (bestand.json,
  zustand.json, sicherungen/). Das Repo ist öffentlich: nie Songtexte einchecken.
- Kann: "Vom Mudita holen" (liest nur, per adb), Songliste mit Suche/Filter, pro Song Karten in
  Ablauf-Reihenfolge mit VOLLEM Text, Ziehen/▲▼/Doppeln/Weg, anderen Text auf einen Platz legen,
  Teil an einer Zeile teilen, an vorigen hängen, umbenennen, Text bearbeiten, Rückgängig (50
  Schritte), Rückfrage vor Zeitverlust. Studio One: Datei wird nach Namen gefunden oder von Hand
  gewählt, Teile mit Zeiten angezeigt, "Ablauf daraus vorschlagen", Text ein Fach weiter/zurück.
- Studio-One-Format (an Jans Dateien geprüft): Zeiten je Angabe in Vierteln (`timeFormat="2"`)
  ODER Sekunden (`timeFormat="0"`), beides kommt vor. ZIP mit Latin-1 öffnen (Umlaute in
  Dateinamen). Jan exportiert genau den Bereich seiner Arranger-Teile: Bei 15 von 21 Songs endet
  der letzte Teil auf 0,1 s genau am Ende der fertigen WAV. Weicht es über 3 s ab (z. B.
  Wonderwall, Jolene), warnt das Programm.
- Jans Labels sind lose ("Vers" steht bei ihm auch über Refrains). Deshalb legt der Vorschlag den
  Internet-Text der Reihe nach in seine Teile; Namen entscheiden nur, wo sicher kein Gesang ist.
  Probe: Bei "Two Princes" ergibt der Vorschlag exakt Jans selbst eingetippte Reihenfolge, Zeiten
  0–2 s neben seinen Tipps. "There she goes" stimmt ebenfalls.

OFFEN in Stufe 1:
- [ ] "Zum Mudita senden": App-Seite fehlt (App liest beim Start `files/eingang.json` und führt mit
  `Abgleich.textUndTeile` zusammen; Laptop schreibt die Datei per adb). Erst NACH dem Gig am
  13.11. installieren. Bis dahin bleibt alles nur auf dem Laptop.
- [ ] "Vom Mudita holen" mit angeschlossenem Gerät testen (am 13.11. war es gerade abgezogen;
  die Fehlermeldung "Kein Mudita gefunden" ist geprüft).
- [ ] Text aus dem Internet holen (LRCLIB) in der Werkstatt (Code `netz/Lrclib.kt` ist eingebunden,
  Seite fehlt). Bisher: Text einfügen von Hand.
- [ ] Jans eigene Labels für Teile ohne Gesang auf der Bühne zeigen (Intro, Solo, Outro statt
  "Instrumental").
- [ ] Am Mudita "Teile & Ablauf" auf Ansehen mit vollem Text zurückbauen (Jans Wunsch).
- [ ] Jan probiert die Werkstatt aus und sagt, wo er hängen bleibt.
- [ ] Lesbarkeit auf der Bühne (kurzsichtig): Probeseiten in drei Größen, noch nicht begonnen.

### Arbeitsliste B (ab 13.11. mittags, für die nächste Session) – HIER WEITERMACHEN

Reihenfolge ist Empfehlung. Was Jan zuerst will, geht vor. Reste der alten Liste A stehen unten.

Laptop-Programm, Stufe 1 fertig machen:
- [x] B1 (13.11. nachmittags: 46 Songs geholt, Sicherung beim zweiten Holen da, Laptop-Änderung übersteht Holen per Test `holenVorDerUebernahme`) "Vom Mudita holen" mit angeschlossenem, entsperrtem Kompakt testen (liest nur). Prüfen:
  Songs erscheinen, Sicherung liegt in `TrikTrak-Werkstatt\sicherungen\`, eine Laptop-Änderung an
  Text/Teilen übersteht ein zweites Holen (`Arbeit.vomGeraet` + `Abgleich.textUndTeile`).
- [x] B2 (13.11. nachmittags gebaut, App-Fassung 2 installiert, am Gerät mit "Test Eins" hin und zurück geprüft, Daten danach Byte für Byte wie vorher. App sieht alle 2 s nach, nur wenn sie zu sehen ist, nichts spielt und keine Text-/Einmess-Seite offen ist; Werkstatt wartet 10 s auf die Übernahme) "Zum Mudita senden". Entwurf: Laptop schreibt die geänderten Songs als
  `files/eingang.json` aufs Gerät (per adb: `push` nach `/data/local/tmp`, dann `run-as … cp`;
  `run-as` geht, weil Debug-Bau). Die App liest die Datei beim Start/Wiederkehren, führt pro Song
  mit `Abgleich.textUndTeile(geraet, laptop)` zusammen, löscht die Datei und zeigt einen Hinweis.
  Nicht `bestand.json` direkt überschreiben: Die App hält den Bestand im Speicher und schriebe
  ihn wieder drüber. Laptop sendet nur, wenn die installierte App das kann (`versionCode`
  hochzählen und per `dumpsys package` prüfen). Nach dem Senden `geaendert` leeren und frisch
  holen. Am Gerät erst installieren, wenn Jan es freigibt (vorher `bestand.json` sichern).
- [x] B3 (13.11.: Reiter "Text aus dem Internet", bis 8 Treffer, Rückfrage, wenn eingemessene Zeiten verloren gingen; mit der Testkopie geprüft) Text aus dem Internet in der Werkstatt holen (LRCLIB). `netz/Lrclib.kt`,
  `lyrics/Erkennung.kt` und `Uebernahme.kt` sind schon eingebunden; es fehlen der Aufruf in
  `Main.kt` und die Seite (Treffer zeigen, wählen, übernehmen). Bis dahin: Text von Hand einfügen.
- [x] B4 (13.11. ca. 15:10 mit Jans OK installiert, am Gerät mit Foto geprüft. Jan wählte "Alles weg": auch Texte holen, Text bearbeiten und "Aus PDF" am Mudita entfernt; Teile-Seite zeigt vollen Text, Lautstärketasten blättern. Seite TexteHolen und TeileUndAblauf sind jetzt unerreichbar, später löschen) Am Mudita "Teile & Ablauf" zurückbauen auf Ansehen mit vollem Text (Jans Wunsch: Text und
  Teile nur am Laptop). Erst wenn B2 läuft, sonst kann er nirgends mehr ordnen.

Lesbarkeit (Jan ist kurzsichtig, Bühnentext 24–31 sp ist ihm zu klein):
- [x] B5 (13.11. ca. 15:30: JAN WÄHLT B, also "halbe Seite" mit 40 sp und 3 Zeilen. Seiten A 30 sp/6 Zeilen, B 40 sp/3 Zeilen, C große Zeile 52 sp + nächste 34 sp stehen in der App "Entwürfe" ganz vorne, installiert. Fehlt nur: Jan schaut am Mikroständer) Drei Probeseiten in verschiedenen Schriftgrößen als Bilder in die App "Entwürfe" legen
  (`entwuerfe/werkzeug/render.sh`, `bau.sh betrachter`), Jan stellt den Kompakt an den
  Mikroständer und sagt, welche er lesen kann. TrikTrak dafür nicht anfassen.
- [ ] B6 (Jan hat am 13.11. Seite B gewählt = Claudes Favorit "halbe Seite", Vorlage `entwuerfe/lesbarkeit/probe.html#b`. 13.11. 15:29 GEBAUT, NICHT INSTALLIERT, Commit 8ab856d: fest 40 sp, Zeilenabstand 1,2, lange Zeilen brechen um, Abschnitte gleichmäßig auf Seiten verteilt (`seitenTeilen` in Abschnitte.kt), mitten im Teil blättert die Seite erst 0,3 s vor der Zeile statt 1,5 s, Keil und Vorschau größer. 13.11. 16:20 auf Jans Wunsch VOR dem Gig installiert; am Ständer war ihm 40 "etwas zu groß" für schnelle Songs, 17:26 mit 34 sp installiert ("erstmal gut, bis uns etwas Besseres einfällt"). Rückweg: `.geraet/vor-b6-2026-11-13.apk`. Jan dann: "da ist noch mehr Platz nach unten". 17:40 installiert: Lyrics in Barlow Condensed (Schmal) 34 sp, Zeilenabstand 1,12, schmalere Ränder, Seiten werden voll gemacht statt gleichmäßig verteilt (6 Bildschirmzeilen; Bed of Roses Strophe 1 auf 3 statt 7 Seiten, Foto `.geraet/b6-112.png`). Set danach wieder auf "There she goes" bereit. Fehlt: Jans Eindruck nach dem Gig) Danach die Bühne umbauen. Claudes Favorit "halbe Seite": deutlich größere Schrift, 4–5
  Zeilen pro Seite, Text steht ruhig, nur Rahmen/Keil wandern, es wird öfter geblättert.
  Alternative "große Zeile": laufende Zeile riesig, darunter die nächste (wechselt bei jeder
  Zeile). Jan hat noch nicht gewählt.

Werkstatt verbessern (nach Jans erstem Ausprobieren):
- [ ] B7 Jan probiert die Werkstatt aus (Doppelklick `TrikTrak-Werkstatt.bat`) und sagt, wo er
  hängen bleibt. Noch nicht mit ihm zusammen angesehen.
- [x] B8 (14.11.: Werkstatt-Karte ohne Gesang hat "Auf der Bühne: Instrumental | Intro | Solo | Zwischenspiel | Outro | Eigener Name"; `Abgleich.ohneGesangBenennen` legt einen leeren Abschnitt "[Name]" hinten an, Zeiten bleiben; mit Testkopie geprüft. Kompakt zeigt den Namen schon mit der installierten App, weil die Bühne `Ablauf.name` nutzt; am Gerät noch nicht gesehen. Grenze: "Text ab hier ↓" schiebt benannte Plätze wie Text mit, siehe B9) Jans eigene Labels für Teile ohne Gesang auf der Bühne zeigen (Intro, Solo, Outro statt
  "Instrumental"). Weg: leerer Textabschnitt mit diesem Namen (`[Intro]` ohne Zeilen), ein Teil
  ohne Zeilen gilt überall schon als Instrumental.
- [x] B9 (14.11., Jans Wahl: Karten ohne Gesang bleiben an ihrer Zeit, nur gesungener Text rückt; unbenannte Instrumental-Fächer hinter dem letzten Text nehmen Text auf; Knopf auf Karten ohne Gesang ausgeblendet; Test `soloBleibtStehenNurTextRueckt`) "Text ab hier ↓" schiebt bisher die ganze Folge samt leerer Fächer. Mit Jan klären, ob
  nur die Texte wandern sollen.
- [x] B10 (14.11. geprüft: schon im Code, `StudioOne.ausXml` nimmt benannte Marker, wenn kein Arranger-Track da ist, Hinweis "Teile aus den Markern gelesen"; Knopf "Andere Datei" wählt von Hand) Für Songs ohne gleichnamige Studio-One-Datei (11 von 42, Liste oben unter "Fertige
  Songs") die Datei von Hand wählen lassen; für Songs mit Markern statt Arranger-Teilen prüfen.

Stufen 2 und 3:
- [x] B11 (14.11. gebaut, NICHT am Gerät geprüft: Jans Regel "Mudita schützen" in `daten/GigAbgleich.kt` (Abdruck ohne gespielt, Laptop-Neues mit negativen Nummern, Mudita vergibt echte); App-Fassung 4 übernimmt `gigs` aus eingang.json; Werkstatt merkt Basis je Gig (`Arbeit.gigsGeaendert`), holt vor dem Senden, Konflikte → Mudita-Stand bleibt, Laptop-Fassung in `sicherungen/laptop-gig-*`; Seite "Gigs" mit Gigs, Sets, Songs, Ziehen, "danach weiter", Datum, Auto-Weiter. Tests: GigAbgleichTest + 6 Werkstatt-Tests; Seite mit Testkopie durchgeklickt. Senden von Gigs geht erst, wenn App-Fassung 4 auf dem Mudita ist) Stufe 2: Gigs und Setlisten am Laptop (bleiben auch am Mudita). Braucht eine Regel für
  beidseitige Änderungen (Vorschlag: pro Set gewinnt die neuere Änderung, Zeitstempel fehlen noch
  im Modell).
- [x] B12 (14.11.; Ansagen nimmt Jan nur am Mudita auf, kein Laptop-Teil nötig; Kopieren am Gerät geprüft: Werkstatt-Seite "Neue Songs" vergleicht den Laptop-Ordner mit dem Mudita-Ordner (Größe per stat), kopiert Angekreuztes per adb push (erst .kommt, dann umbenennen) und sendet neuSuchen; die App liest dann alle freigegebenen Ordner neu (Ablage.neuSuchen → Import.ordnerHolen, vorhandene Songs bekommen nur die neue Länge). Tonart/Kapo = B22. Titel und BPM jetzt auch in der Tabelle Songdaten. Offen: Ansagen am Laptop) Stufe 3: neue Songs aus `Music\Backing Tracks\Nothingphone` aufs Gerät, Songdaten
  (Titel, Tonart, Kapo, BPM), Ansagen.

Lücken, die Claude am 13.11. gefunden hat (Jan hat B13–B15 gewählt, Akku-Warnung abgelehnt):
- [x] B13 (13.11.) Sicherheitsnetz: Werkstatt holt beim Start, wenn der Mudita dranhängt; jede
  Änderung auf dem Mudita landet als `sicherungen/mudita-*.json` (60 bleiben); Knopf
  "Sicherungen" spielt einen Stand ganz zurück (App hebt den Stand davor als
  `bestand-vor-wiederherstellung-*.json` auf). Am Gerät mit gleichem Stand geprüft.
  Grenze: Musikdateien selbst sichert das nicht (die liegen auf dem Mudita, Originale in
  `Music\Backing Tracks\Nothingphone`). Nach Neuinstallation mit Datenverlust müssten die Dateien
  neu verknüpft werden.
- [x] B14 (13.11.: Knopf "Gig-Check", mit ungefährer Set-Länge inkl. Ansagen/Pausen; Musikdatei prüft nur der Mudita) Gig-Check am Laptop: pro Gig und Set eine Liste, welche Songs noch keinen Text haben,
  nicht eingemessen sind oder deren Musikdatei fehlt.
- [x] B15 (13.11.) Desktop-Symbol "TrikTrak Werkstatt" (startet die `.bat` mit kleinem Fenster).
- [x] B16 (13.11.) Doppelstart der Werkstatt: Der zweite Start öffnet nur die laufende Seite,
  statt eine zweite Werkstatt auf dieselben Dateien loszulassen.

Reste der Liste A und Kleines:
- [ ] A2-Rest: Jan schaut, ob das E-Ink beim Einmessen ruhig bleibt (kein Flackern).
- [ ] A3-Rest: Bühne mit Offline+ an (Hardware-Schalter, Jan schaltet), "Texte holen" ohne Netz.
- [ ] A4-Rest: Jans Gesamttest mit Gitarre am Mikroständer.
- [ ] Volle Lautstärke mit Jans Kabel an der Anlage prüfen (Schutzgrenze bei Kopfhörer-Ausgang?).
  Jan fragen, ob "beim Verlassen der App zurück auf die alte Lautstärke" für ihn passt.
- [ ] Test-Gig "Testlauf" und Testsongs löschen, nur mit Jans OK.
- [ ] Ordner `Nothingphone` in "Mudita" umbenennen (Jan erlaubt es). Vorher prüfen, was den Pfad
  benutzt (Werkstatt noch nicht, alte Skripte im Ordner, Jans Gewohnheit).
- [ ] Nicht am Gerät geprüft, nur per Unit-Test: "Mit vorigem verbinden", Doppeltipp-Schutz.

### Gig 13.11. abends (Bar Eriksson) – Rückmeldung 14.11.
- [x] B17 (14.11.) Ausgangspegel: Jan fand den Kompakt lauter als das Nothing Phone (gleicher
  USB-Adapter "USB PnP Audio Device", beide auf voll). Ausgelesen per `dumpsys audio` /
  `media.audio_policy`: Kompakt 15/15 = 0 dB, Nothing 3a 16/16 = −2 dB (seine Kurve endet dort),
  keine Schutzsperre an beiden, alte App schwächt nichts ab. TrikTrak gibt jetzt 2 dB weniger aus
  (`Mischpult.AUSGANG_DB`, gilt auch für Ansagen), Medienlautstärke bleibt voll. Gebaut, Tests
  grün, am 14.11. 01:51 installiert (Daten gleich).
- [ ] Laut Protokoll steckte der Adapter am Gig nur 20:04–20:22 am Kompakt, ab 20:23 am Nothing
  Phone. Jan fragen, warum er gewechselt hat (er nannte "Bedienung zwischen den Songs").
- [x] "Perfect K1.wav": Band-Kanal (links) ist stumm (−108 dB), nur Click drauf. Geklärt 17.12.: Das
  Studio-One-Projekt hatte nie Musik (Spuren leer). Jan: "So lassen", er spielt Perfect allein zum Click.
- Jans Rückmeldung zur Bedienung (14.11., gesammelt, NOCH NICHTS UMBAUEN, erst Vorschläge mit Favorit):
  - Zurück-Taste landet falsch, alle drei Fälle erlebt: (a) Setliste → Song-Karte → "Jetzt
    bereitlegen" → Bühne, Zurück führt zur Song-Karte statt zur Setliste (`zurBuehne` legt die Bühne
    auf die Karte); (b) Setliste ↔ "Sets" im Kreis, der Stapel wächst (`navi.zu` statt zurück);
    (c) einmal zu oft Zurück und TrikTrak ging zu (`BackHandler` → `beenden()` auf Gigs).
  - Anderen Song wählen, alle vier Lagen erlebt: Song im Set vorziehen, Song nicht im Set (Archiv),
    während Pause/Ansage umentscheiden ("Erst den laufenden Song stoppen"), zu viele Schritte
    (Setliste → Karte → Bereitlegen → Bühne → Play).
  - Unklare Beschriftung auf der Song-Karte: "Bereitlegen" / "Als Nächstes" (spielt es sofort?
    rückt es vor?) und "Wieder offen".
  - Grund für den Wechsel aufs Nothing Phone am Gig um 20:23: Bedienung zu umständlich.
  - Bühnentext live: "Gut lesbar, passt" (34 sp schmal, volle Seiten).
  - Songwechsel lief grundsätzlich wie gewünscht. Aber in der Pause will Jan manchmal den Timer
    anhalten (noch etwas erzählen) oder mit einem anderen Song weitermachen. Befund: "Stopp" in der
    Pause (`Buehne.stopp`) hält die Automatik schon an und legt den nächsten Song bereit, die
    Beschriftung sagt das nicht. Anderer Song aus der Pause heraus: Liste → Karte bietet nur
    "Als Nächstes".
  - Wunsch: In der Pause groß sehen, welcher Kapo und welche Tonart der nächste Song hat, zum
    Vorbereiten. Heute nur klein in der Infozeile (`songInfo`, 16 sp). Daten: nur 10 von 46 Songs
    haben einen Kapo, 8 eine Tonart, der Rest müsste eingetragen werden (Werkstatt Stufe 3 oder Kompakt).
  - Jans Wahl: Kapo und Tonart für alle Songs am Laptop in der Werkstatt eintragen (Tabelle mit
    allen Songs, dann "Zum Mudita senden").

Jans Entscheidungen 14.11. nachts (Vorschläge mit Favorit, jeweils "so bauen"):
- [x] B18 (gebaut 14.11., nicht am Gerät geprüft) Zurück-Taste fester Weg: Bühne → Setliste → Sets des Gigs → Gigs, egal wie man kam.
  Song-Karte, Mixer, Archiv → Seite, von der sie geöffnet wurden. Auf der Gig-Übersicht schließt
  Zurück die App NICHT (passiert nichts). Setliste ↔ Sets darf den Stapel nicht wachsen lassen.
- [x] B19 (gebaut 14.11., `SeiteSongWahl.kt`; Archiv-Tipp schaltet nicht mehr aus, öffnet die Auswahl; "Jetzt spielen" rückt den Song vor den bisher nächsten; nicht am Gerät geprüft) Anderen Song wählen: Tipp auf Song in der Setliste zeigt zuerst zwei große Knöpfe
  "Jetzt spielen" (legt auf der Bühne bereit, Play drückt Jan selbst; geht auch in der Pause, die
  Pause endet) und "Danach spielen" (hinter den laufenden). Einstellungen dahinter unter kleinem
  Knopf "Einstellungen". Setliste bekommt "Aus dem Archiv" (A–Z) mit denselben zwei Knöpfen, Song
  wird ins Set eingefügt. Solange ein Song läuft: nur "Danach spielen".
- [x] B20 (gebaut 14.11.) Beschriftungen: "Jetzt spielen", "Danach spielen", "Wieder offen" → "Nochmal einplanen";
  Pause: "Stopp" → "Timer anhalten", "Liste" → "Anderer Song", "Starten" → "Jetzt starten".
- [x] B21 (gebaut 14.11., `KapoTonart` in `SeiteSongWahl.kt`, auch auf der Auswahlseite) Kapo/Tonart groß: Pausen-Bildschirm mit kleinerer Restzeit und zwei großen Kästen
  (Kapo, Tonart; Kapo 0 = "ohne", Tonart leer = "–"), dieselben Kästen auf der Bühne, solange ein
  Song bereitliegt und nicht läuft.
- [x] B22 (gebaut 14.11., in Test-Werkstatt geprüft; `Abgleich.textUndTeile` übernimmt jetzt Tonart+Kapo vom Laptop, braucht die neue App) Werkstatt-Seite "Songdaten": Tabelle aller Songs (Titel, Tonart, Kapo), durchtippen,
  dann "Zum Mudita senden". OHNE Vorschläge aus Dateinamen (Jans Wahl).
- Gerätetest 14.11. 02:25–02:35 (installiert 02:30, Daten vor/nach gleich): Setliste ↔ Sets ohne
  Kreis, Zurück Bühne → Setliste → Sets → Gigs, auf Gigs bleibt die App offen; Auswahlseite (im Set,
  aus dem Archiv), "Jetzt spielen", "Danach spielen" fügt hinter dem bereiten Song ein; Pause mit
  Kapo/Tonart-Kästen und neuen Knöpfen (Foto `.geraet/b21-pause.png`); Kästen auf der Bühne vor dem
  Start. Seite war mit Jetzt-Band zu lang → kompakter gemacht. NICHT geprüft: "Timer anhalten"
  (kam zu spät), Werkstatt-Neufassung (`installDist` erst, wenn Jans Werkstatt zu ist).
  Rest: "Test Eins" steht jetzt im Test-Gig "Testlauf". Kleinigkeit offen: Auswahlseite sagt bei
  bereitem Song "Zeigt den Song mit Text", auch bei Songs ohne Text.

Jans Meldung 14.11. morgens (vom Gig) – selbstständig behoben:
- [x] B23 Mail-Ton kam über die Anlage → `audio/ShowRuhe.kt`: "Bitte nicht stören" (nur Medien
  dürfen durch, keine Mail/SMS/Anrufe/Wecker), solange TrikTrak die Lautstärke hält; danach genau
  die alte Einstellung zurück (Merker `files/ruhe-vorher.txt`, auch nach Absturz). Braucht einmal
  Jans Erlaubnis (Einstellungen → Zugriff während „Bitte nicht stören“ → TrikTrak); bis dahin
  Karte "Show-Ruhe erlauben" auf der Gigs-Seite. Manifest: ACCESS_NOTIFICATION_POLICY.
- [x] B24 Kein Ton nach Android-Frage "über den Schwellenwert?" → Ursache: Gehörschutz-Sperre für
  Kopfhörer/USB (Kompakt: `mSafeUsbMediaVolumeIndex=20` = Stufe 2 von 15, praktisch stumm).
  Android blockiert das Hochstellen durch die App dann ohne Meldung und schaltet die Sperre nach
  einer Spielzeit wieder ein (`mMusicActiveMs` zählt). Jetzt: `VolleLautstaerke.gedrosselt` →
  großer Hinweis über allen Seiten mit Knopf "Ton freigeben" (stellt mit FLAG_SHOW_UI auf voll,
  Android zeigt dann sein Fenster mit OK). Am Gerät nur simuliert (`files/test-gedrosselt`
  zusammen mit `files/test-leise`); ob Androids Fenster beim Knopf wirklich kommt, zeigt sich erst,
  wenn die Sperre wieder aktiv ist.
- B23 am Gerät geprüft (14.11. 09:05): Jan hat den Zugriff erlaubt. TrikTrak offen → ZEN_MODE_IMPORTANT_INTERRUPTIONS,
  nur PRIORITY_CATEGORY_MEDIA; Home → ZEN_MODE_OFF, alte Regel (Wecker+Medien, Unterhaltungen "none") genau zurück,
  Merker weg, Lautstärke wieder 12. Nicht geprüft: ein echter Mail-Ton (Shell-Test hätte eine Benachrichtigung
  in Jans Liste hinterlassen).
- Gerätetest 14.11. 14:14–14:20 (App-Fassung 4 installiert, Daten vorher/nachher Byte für Byte gleich):
  B11 Gig senden: "Testlauf" am Laptop umbenannt + Song umgestellt → kam an, gespielt-Haken blieben.
  Konfliktfall: Laptop benennt um, am Mudita "automatisch ins nächste" umgeschaltet → Mudita-Stand
  blieb, Meldung kam, Laptop-Fassung in sicherungen/laptop-gig-*. Danach über den Laptop exakt
  zurückgestellt. B12: Vergleich fand zuerst fälschlich alles "neu" – Ursache: doppelte
  Anführungszeichen kommen unter Windows nicht heil bei adb an → `Geraet.shText` mit einfachen
  Anführungszeichen. Danach 42/42 "gleich"; "Can't judge a book K0.wav" (Apostroph!) testweise neu
  kopiert (kein .kommt-Rest, Datei neu geschrieben), TrikTrak hat neu eingelesen (Ordner-Freigaben
  14:18:33 erneuert), keine Datenänderung. Noch nicht geprüft: ein wirklich neuer Song (nach Jans
  Neu-Export von "Perfect").

Jans Wünsche 14.11. nachmittags (Arbeitsliste C):
- [x] C1 Pfeile "‹ Voriger" / "Nächster ›" auf den Einstellungsseiten (`SongPfeile` in
  `ui/SeitenSong.kt`): Einstellungen im Set blättern in der Setliste, Bearbeiten aus dem Archiv
  von A bis Z (wie die Archivliste), aus dem Set geöffnet in der Setliste (`Seite.Editor.setId`).
  `Navi.songWechseln` stellt alle Song-Seiten im Stapel um, Zurück führt so zum gezeigten Song.
  Reiter bleibt beim Blättern; Mittippen/Probe/Aufnahme gehören zum alten Song (`key(songId)`).
- [x] C2 "Einstellungen sofort speichern": war schon so (Ablage schreibt 0,3 s nach jeder Änderung,
  dazu beim Verlassen). Jetzt sichtbar: "gespeichert" unter "3 von 14", beim Pfeil-Wechsel wird
  sofort geschrieben, Knopf "Fertig" auf der Bearbeiten-Seite entfernt (sah nach Speichern aus).
  Daten-Reiter dafür enger (Felder 44 dp, ohne Überschrift "Tempo"), Probe/Mixer/Löschen sichtbar.
- [x] C3 Tempo-Filter: Jan wollte erst Kapo, korrigierte sich auf Tempo. Filter gab es schon, kein
  Song hatte einen Stempel. BPM aus dem Click gemessen (`werkzeug/ClickTempo.java`, rechter Kanal,
  häufigster Abstand), Grenzen < 90 Langsam, 90–119 Mittel, ab 120 Schnell; gefühltes Tempo bei
  Achtel-Click/6/8 (Perfect 180, Tennessee Whiskey 150, Bed of Roses 160); Mrs. Robinson und
  Can't judge a book (Click 200) → Schnell. Jans eigener Stempel bleibt ("All night Long" Schnell).
  Ergebnis: 14 Langsam, 18 Mittel, 11 Schnell, Testsongs ohne. BPM-Feld = Click-Tempo im Ohr.
  Werkstatt "Songdaten" hat Spalte "Tempo", `Abgleich.textUndTeile` übernimmt den Stempel.
- Gerätetest 14.11. 17:05–17:12: App-Fassung 5 installiert (Daten vorher/nachher Byte für Byte
  gleich), Pfeile auf der Bearbeiten-Seite (Fotos `.geraet/editor5b.png`), Stempel per
  Test-Werkstatt gesendet: auf dem Mudita nur BPM/Tempo geändert, Gigs gleich, Filter "Schnell"
  zeigt 11 (`.geraet/archiv-schnell.png`). Jans Werkstatt: Songs 3 und 14 sind dort seit 13.11.
  "geändert, nicht gesendet" → BPM/Stempel dort nachgetragen, sonst hätte das nächste Senden sie
  geleert (Grundproblem: bei offenen Songs gewinnen die Laptop-Songdaten). NICHT am Gerät
  geprüft: Pfeile auf der Einstellungen-Seite im Set (Jan hat nur "El Circo" mit leerem Set).

Gig "El Circo" Sa 14.11. abends (C4–C6):
- [x] C4 Setliste: 3 Sets à ~40 min, 30 s Pause zwischen Songs, 60 s vor Kapo-Wechsel, Show-Automatik
  ("weiter" bei jedem Eintrag, Gig "automatisch ins nächste"). Spannungskurve: Set 1 ruhig
  anfangen (K3-Block Landslide/Crazy/Valerie/That's alright Mama, dann ohne Kapo), Set 2 stark
  (Jolene, dann K2-Block bis Take on Me), Set 3 ruhiger (K2-Balladen, dann ohne Kapo bis
  Sweet Caroline). Je Set ein Kapo-Wechsel; Set 2 endet und Set 3 beginnt mit Kapo 2.
  Wichtig: Jan korrigierte während der Planung Kapo/Tempo vieler Songs am Mudita (neue Pfeile) und
  löschte Ein Hoch auf uns, Sunny, Remember us (ohne Kapo), Country Roads (Einzelspuren) → Plan
  neu gerechnet. Danach nahm er "Sitting Waiting Wishing" aus Set 1 (Set 1 jetzt 35:45).
  Weg: Sets/Songs/"weiter" per Test-Werkstatt (`gig`-API), Pausen per Tippen am Mudita
  (Pause gehört zum Song, nicht zum Eintrag; Werkstatt kann sie nicht). Achtung beim Tippen:
  Antippen eines Sets in der Set-Übersicht macht es AKTIV und legt seinen ersten Song bereit →
  am Ende Set 1 wieder antippen. Lange Titel brechen um und schieben die Pause-Knöpfe nach unten.
- [x] C5 Jolene.wav (818 s, ab 190 s nur Rauschen −63 dB, Loop in Studio One) auf 191 s gekürzt
  (`werkzeug/WavEnde.java`, Kopf unverändert, Anfang Byte für Byte gleich). Original:
  `Music\Backing Tracks\Sicherung-Originale\Jolene-vor-Kuerzung-2026-11-14.wav`.
- [x] C6 Erster echter Lauf "Neue Songs" (geänderte Datei): klappt, ABER "neu einlesen" holt
  gelöschte Songs zurück, solange ihre Dateien im Musikordner liegen. Umgangen durch kurzes
  Parken der 4 Dateien in `/sdcard/Download/TrikTrak-geparkt` (danach zurück, Ordner weg).
  Offen (Verbesserung): App sollte beim Neu-Einlesen bekannte, gelöschte Dateien nicht wieder
  anlegen (z. B. Liste "gelöscht" im Bestand) – mit Jan klären.

15.11. nachts:
- [x] C7 Werkstatt überschreibt Songdaten vom Mudita nicht mehr (Jan: "Was ich am Mudita einstelle,
  bleibt"; Anlass: Bed of Roses Kapo 2 am Mudita, Laptop-Fassung Kapo 0, Song am Laptop offen).
  `Arbeit.songBasis` + `songdatenMischen`: pro Feld Laptop nur, wenn dort geändert. Alte offene
  Songs ohne Basis nehmen die Mudita-Werte. 3 neue Tests. Jans Werkstatt einmal geholt: Songs 3/14
  waren nur wegen Kapo "offen" (Text längst angekommen), jetzt nichts offen.
- [x] Automatische Mudita-Sicherung (Windows-Aufgabe "TrikTrak-Sicherung", alle 5 Min., siehe CLAUDE.md).

## Arbeitsliste D: "TrikTrak einfach" (15.11., nach El Circo)

Jans Rückmeldung zu El Circo: TrikTrak lief den ganzen Abend, aber beim Spielen unübersichtlich,
zu viele Tipps (Liste → Song → Menü). Auftrag: Weltklasse-Bedienung, einfach, wenig Tipps,
schlank, Lesbarkeit mindestens wie bisher (Jan ist kurzsichtig, Lesbarkeit war "sehr gut").
Entwurf: `entwuerfe/einfach/` (8 Seiten, Bilder in `bilder/`), von Jan angenommen.

- [x] D1 Fehler: Set antippen, während ein Song lief, machte das andere Set sofort aktiv (Song ohne
  Haken, Automatik stand, nächster Song aus dem falschen Set; erklärt vermutlich die fehlenden
  Haken in Set 1/2 nach El Circo). Jetzt: Set beginnt nach dem laufenden Song (`Zustand.setDanach`,
  `setDanachBeginnen`), in der Pause zwischen Songs sofort. Set-Karte zeigt "kommt danach".
- [x] D2 Eine Regel "Antippen = kommt als Nächstes" (`Bestand.vorziehen`, `Buehne.vorziehen`):
  läuft ein Song → danach; Pause → ersetzt den wartenden Song, Countdown läuft weiter; nichts
  läuft → sofort bereit. Danach automatisch zurück zur Bühne, 8 s "Rückgängig". Auswahlseite
  (SeiteSongWahl) entfernt. Gilt in Setliste, Bühne ("Dann"-Liste) und Archiv ("Wunschsong").
- [x] D3 Bühne: drei Knöpfe (Liste · Play/Pause · Beenden bzw. Weiter). Beenden braucht zweiten
  Tipp und macht weiter wie am Songende (`Buehne.beenden`). Ohne Text: Kapo/Tonart 44 sp wie
  bisher + "Dann"-Liste der folgenden Songs (antippbar) statt leerer Fläche; BPM-Kasten entfällt.
  Lautstärketasten auf Bühne ohne Text tun nichts mehr (vorher Android-Lautstärkebalken).
- [x] D4 Pause-Seite: "Jetzt starten" breit, darunter "Anderer Song" | "Anhalten" (vorher drei
  abgeschnittene Knöpfe).
- [x] D5 Setliste live: ein Kopf (Gig · gespielt · Restzeit, Set-Name ▾ = Sets, "Bühne"), oben was
  kommt (`SetListe.wasKommt`), gespielte in einer Zeile unten (antippbar), immer ab Seite 1,
  zweite Zeile nur bei Abweichung ("hält an", Ansage), unten nur "Wunschsong".
- [x] D6 "Set bearbeiten" (neue Seite, über ⋯ am Set): Songs dazu (Archiv: Tipp = ans Ende),
  Umstellen, Tipp = Einstellungen des Songs; Pause/Ende je Zeile sichtbar.
- [x] D7 Am Gig-Tag (bis 6 Uhr zählt der Vortag) öffnet TrikTrak gleich auf der Bühne, erstes
  offenes Set bereit (`Buehne.gigHeute`).
- [x] D8 Abend-Protokoll `files/protokoll.txt` (Start, zu Ende, beendet nach m:ss, übersprungen).
- [x] D9 Testlauf-Skript `werkzeug/testlauf.sh` + Testmodus (`files/testmodus` → test-bestand.json,
  Spielwiese `Bestand.testlauf`, Jans Daten unberührt, vorher/nachher-Vergleich). Symbol-Knöpfe
  haben jetzt Namen (contentDescription), damit das Skript sie findet.
- [x] D10 Installiert (Jans Ja), drei Testläufe am Gerät. Nachgebessert: angehaltener Song heißt
  "Angehalten · noch m:ss"; Rückgängig im Danach-Block bzw. bei "Als Nächstes"; Bühnen-Hinweise
  über "Danach" (verdeckten Kapo/Countdown); Wunschsong-Liste klar beschriftet; Pause-Seite ohne
  doppelte Zeile; neue Songs übernehmen das übliche Songende des Sets (`ueblichesEnde`, sonst hätte
  ein Wunschsong die Automatik gestoppt). Letzter Lauf: 17/17 OK, Jans Daten unverändert.
- [ ] D11 Jan probiert Fassung 6 selbst (mit echtem Set, mit Ton). Ungetestet am Gerät: Bühne mit
  echtem Text während der Wiedergabe, Ansagen, Start am Gig-Tag mit einem neuen Gig.

## Arbeitsliste E: Pausen, Titel, Wiederholung (15.11. mittags, Jans Rückmeldung zu Fassung 6)

Jan: "Im Prinzip läuft es gar nicht schlecht." Menüführung noch hakelig (zu viele Seiten), das
kommt später. Jetzt umsetzen:

- [x] E1 Pausen schnell umschalten: 0 s · 10 s · 30 s · 1 min · 2 min, jeder Song ohne Eintrag
  10 s (Jans Nachtrag: "0 Sekunden kann auch noch mit rein, standardmäßig 10"). Gespeichert:
  0 = kein Eintrag (10 s), -1 = `KEINE_PAUSE` (0 s), sonst Sekunden, damit alte Daten ohne
  Umschreiben gelten (`PAUSE_WAHL`, `Song.pauseDanach`, `pauseSpeichern`, `naechstePause`;
  Werkstatt-Spielzeit nimmt `pauseDanach`). Einstellungen-Karte und Bearbeiten:
  fünf Knöpfe nebeneinander (`PausenWahl`). "Set bearbeiten": Pausen-Knopf rechts in jeder Zeile,
  ein Tipp schaltet weiter (10 s → 30 s → 1 min → 2 min → 0 s → 10 s). Automatik nimmt immer die Pause des fertigen Songs (früher bei 0 die
  des nächsten). Jans Daten 15.11.: 11× 0 (→ 10 s), 24× 30 s, 7× 1 min.
- [x] E2 Songtitel immer ganz sichtbar, Zeile gleich hoch (`PassenderTitel`: Schrift wird kleiner
  statt "…" oder Umbruch). Einstellungen-Karte 30→18 sp, Bearbeiten, Archiv, Setliste (laufender
  Song), Umstellen, Bühne "Dann"-Liste.
- [x] E3 Im Gig keine Wiederholung ohne Rückfrage (`schonImGig`, `wiederholungsFrage`): Archiv
  (Wunschsong und Songs dazu) zeigt eingeplante Songs grau mit "eingeplant · Set 2" bzw.
  "gespielt · Set 1"; Tipp fragt "Nochmal spielen?" / "Nochmal einplanen?". Ein offener Song im
  selben Set wird ohne Frage nach vorn geholt. Setliste: gespielten Song antippen fragt auch.
- [x] E4 Fassung 7 installiert (Jans Ja, 15.11. ~09:25), `testlauf.sh ablauf` 25/25 OK, neue
  Schritte: Pausen-Knopf rundum, Karte mit fünf Pausen, Archiv grau, Rückfrage. Danach auf Jans
  Wunsch die 3 El-Circo-Sets wie am Abend zurückgeholt (Stand 15.11. 00:41, alle ungespielt; seine
  6 nachts in Set 1 ergänzten Songs sind raus) über `eingang.json` mit `"ganz": true`; Stand davor
  auf dem Mudita als `bestand-vor-wiederherstellung-1794731333417.json` und in
  `.geraet/bestand-vor-sets-zurueck.json`.
- [x] E6 Pausen-Kästchen in der normalen Setliste (Jan fand die Pausen in "Set bearbeiten" nicht):
  kleines umrandetes Kästchen "Pause 30 s" wie in Fassung 5 (13 sp), unter jedem offenen Song und
  beim laufenden Song; Tipp schaltet weiter (`PausenKaestchen`), unsichtbar vergrößerte Tippfläche.
- [ ] E5 Menüführung schlanker (Jan: "zu viele Menüs, zwischen denen man hin und her schaltet"),
  später. Erst Vorschläge mit Favorit.

## Arbeitsliste F: Bedienung wie die alte App (15.11. abends, Jans Auftrag)

Jan: "Ich kann mit der App so nicht arbeiten. Da war die alte Backing Track App wesentlich besser."
Entscheidung: Bedienung wie die alte App, aber Optik und Textgrößen wie Fassung 7 ("super"),
Pausen-Kästchen bleiben, alles für E-Ink und die kleine Größe. Vermisst hat er: alles auf einem
Bildschirm, Player-Leiste unten, Archiv als zweiter Reiter, Wischen (rechts = ganz nach oben/als
Nächstes, links = ganz nach unten), "aber diesmal perfekt funktionierend". Entwurf: `entwuerfe/wie-alt/`.

- [x] F1 Hauptbildschirm `ui/SeiteHaupt.kt` (ersetzt die Live-Setliste, `Seite.Setliste`): Kopf mit
  Reitern "Set ⌄" und "Archiv", Liste in der Mitte, feste Player-Leiste unten (Zustand, Restzeit,
  Titel, Fortschritt bzw. Kapo/Tonart, Knöpfe Text · Play/Pause · Beenden (2 Tipps) bzw. Weiter; in
  der Pause Countdown, "Jetzt starten", "Anhalten"). Reiter bleibt beim Zurückkommen (`HauptZustand`).
- [x] F2 Wischen (`WischZeile`): rechts = `Buehne.vorziehen`, links = neu `Buehne.ansEnde` /
  `Bestand.ansEnde`, je 8 s Rückgängig (Band unten über der Liste). E-Ink: Zeile springt einmal zur
  Seite, sobald es zählt (64 dp), dahinter steht, was passiert. Geste hängt an der Song-ID und ruft
  die Aktionen über `rememberUpdatedState` (Fehler der alten App: Stale Capture). Gespielte Songs:
  rechts = nochmal (Rückfrage). Archiv: gleiche Gesten, mit Rückfrage bei Wiederholung.
- [x] F3 Antippen eines Songs = Einstellungen (SongKarte bzw. Editor), startet nie Musik. Set
  wechseln über die Set-Klappe (Tipp auf den Set-Reiter), dort auch "Set bearbeiten" und "Alle Gigs".
- [x] F4 Text: Knopf in der Leiste öffnet die Bühne (Text-Ansicht wie bisher); am Songende geht es
  von selbst zurück (`BuehneSeite(zurueckAmEnde)`). In der Pause ist "Text" aus.
- [x] F5 App öffnet am Gig-Tag auf dem Hauptbildschirm; Gig-Sets und Wunschsong führen dorthin.
  `werkzeug/testlauf.sh` neu (Wischen per `geraet.sh wisch`), versionCode 8. Tests grün.
- [x] F6 Installiert (15.11. 17:43), `testlauf.sh schnell` 23/23. Nachgebessert: Schild „Nächster“ (abgeschnitten neben „hält an“ → schwarze Nummer, Schild nur wenn es passt), Pausen-Countdown 40 sp. Testskript gibt „Bitte nicht stören“ jetzt sauber zurück.
- [x] F7 Jan hat Fassung 8 am 20.11. mit dem El-Circo-Set ausprobiert: "prinzipiell schön", Wünsche → Arbeitsliste G.

## Arbeitsliste G: Jans Rückmeldung zu Fassung 8 (20.11.)

Jan öffnete das El-Circo-Set. "Prinzipiell finde ich es schön so, wie es ist" (sensibel: nur
diese Punkte ändern). Er wählte bei der Leiste Variante A.

- [x] G1 Liste: Der Song, der jetzt dran ist (läuft oder liegt bereit), steht oben in der Liste,
  schwarz hinterlegt mit Schild „JETZT“ (`JetztZeile`). Bisher stand er nur in der Leiste.
- [x] G2 Leiste (Variante A): groß „DANACH <Titel>“ (bzw. „Set-Ende“ oder „Set B: <Titel>“);
  Zustand, Zeit, Fortschritt bzw. Kapo/Tonart und Knöpfe gehören zum jetzigen Song.
- [x] G3 Text von selbst: Startet ein Set-Song mit Text ab 0:00, geht die Text-Ansicht auf
  (`Zustand.startNr`, `HauptZustand.gesehenerStart`); am Songende zurück (wie bisher). Ohne Text
  bleibt die Set-Ansicht. „Liste“ auf der Bühne führt zurück, der Text springt nicht wieder auf.
- [x] G4 Stopp (ein Tipp, Leiste und Bühne): hält an, springt an den Anfang, Song bleibt dran
  und wird nicht abgehakt; von der Bühne zurück zur Set-Ansicht. Danach erscheint „Weiter“.
  Wischen nach rechts legt dann sofort den anderen Song bereit. „Beenden“ mit zwei Tipps ist weg.
- [x] G5 Blättern per Wischen hoch/runter in allen Seitenlisten (`seitenWischen`), springt
  ohne Gleiten; die letzte Zeile einer Seite steht auf der nächsten oben noch einmal.
  Lautstärketasten blättern weiter mit, sind aber nicht mehr angeschrieben.
- [x] G6 Archiv dichter: Zeilen 48 dp (`ArchivZeile(kompakt)`), Tempo-Leiste 32 dp: 4–5 statt 3 Songs.
- [x] G7 Fassung 9 (versionCode 9) installiert 20.11. 16:05 (Jans Ja), `testlauf.sh ablauf`
  25/26; der eine Fehler war das Testskript (8-s-Song schon zu Ende), Foto korrekt, Schritt
  angepasst. Rückweg `.geraet/fassung8-2026-11-15.apk`, Kopie `.geraet/fassung9-2026-11-20.apk`.
- [x] G8 Jan probierte Fassung 9: Schrift teils abgeschnitten, zu wenige Songs → Arbeitsliste H.

## Arbeitsliste H: Set-Ansicht schöner und lesbar (20.11. nachmittags)

Jan: "Schriften werden abgeschnitten dargestellt teilweise. Zu wenige Songs in Set-Ansicht.
Kompakter und schöner, Schriftgrößen möglichst beibehalten." Danach, als 6 Songs zu sehen waren:
"Lieber nur 5 Songs auf eine Seite, dafür bessere Lesbarkeit in den Sets."

- [x] H1 Abgeschnittene Unterlängen (g, p, y): `PassenderTitel` zeichnet mit `TextOverflow.Visible`
  (die Breite ist schon geprüft). Schildchen haben wieder normale Zeilenhöhe, dafür keine Luft im
  Rahmen (gekürzte Zeilenhöhe kappte dort die Buchstaben). Neu `TextStyle.knapp()` in Bausteine.kt.
- [x] H2 Set-Zeilen neu: Titel allein in der Zeile, mittig, groß (30 sp, notfalls kleiner bis 18),
  Nummer 26 sp; rechts Länge (24 sp) und darunter die Pause als „‖ 30 s“ (Tipp = nächste Pause)
  bzw. „hält an“. Mikro vor dem Titel. 5 Songs pro Seite (64 dp, Jans Wahl). JETZT-Zeile schwarz
  ohne Schild (Beschreibung „Jetzt dran“ für Tests).
- [x] H3 Fußzeile im Set weg, dafür Seitenpunkte rechts (`SeitenListe(seitenPunkte)`, wie inkOS).
- [x] H4 Kopf flacher (Reiter 40 dp), Leiste flacher: Zustand und Kapo/Tonart links übereinander
  neben der großen Zeit, Knöpfe 54 dp (`PLAYER_HOEHE` 160).
- [x] H5 Archiv: 6 statt 3 Songs (Zeilen 47 dp, Tempo-Leiste 30 dp), Infozeile mit Abstand.
- [x] H6 Fassung 10 (versionCode 10) installiert, `testlauf.sh ablauf` 26/26. Kopie
  `.geraet/fassung10-2026-11-20.apk`, Rückweg `.geraet/fassung9-2026-11-20.apk`.
- [x] H7 Jan zu Fassung 10 (21.11.): alte App "haushoch überlegen" → Arbeitsliste I.

## Arbeitsliste I: Bedienung wie die alte Backing-Tracks-App (21.11.)

Jan: "Die alte App ist immer noch haushoch überlegen ... ich komme da total durcheinander."
Beispiele: Schrift wird je nach Titellänge kleiner ("total doof"); Tipp auf einen Song öffnet den
Editor, er will ihn auswählen und spielen. Auftrag: alte App ansehen (GitHub
charmeundmelone-lab/Backing-Tracks, lokal C:\Users\HUAWEI\Backing-Tracks), Plan machen, selbst
nachbessern, Prototyp zum Testen geben. Lesbarkeit vor Menge.

Was die alte App ausmacht (aus MainScreen.kt, GigManagementScreen.kt, PlayerViewModel.kt):
- Ein Bildschirm: Reiter oben, Liste, Player unten. Schrift fest (Titel 20 sp, Ellipse).
- Setliste behält die Reihenfolge; gespielte Songs bleiben an ihrem Platz, nur blass; der
  aktuelle Song ist markiert. Zeile: Nummer · Titel, darunter Tonart · Kapo · Dauer.
- Tipp auf einen Song = auswählen (`loadSetAsQueue` → `selectSong`): er liegt bereit, Play startet.
  Gespielter Song: Rückfrage "Heute bereits gespielt. Trotzdem verwenden?". Wischen rechts =
  als Nächstes, links = ans Ende. Editor nur übers Archiv.
- Player: Restzeit, aktueller Titel groß, darunter "⏭ nächster Song · Capo"; Knöpfe immer gleich
  (Play/Pause breit, Stopp, Loop). Stopp = anhalten, an den Anfang. Mit Text: Text geht beim
  Start auf, am Songende zu.

Plan (Fassung 11):
- [x] I1 Nirgends mehr kleinere Schrift: `PassenderTitel` kürzt zu lange Titel mit "…", Größe fest.
- [x] I2 Setliste wie alt: Reihenfolge bleibt, gespielte Songs blass mit Haken an ihrem Platz,
  aktueller Song schwarz. Zeile: Nummer · Titel (fest, groß), darunter Kapo · Tonart · Länge und
  das Pausen-Schildchen. 5 Songs pro Seite; die Seite folgt dem aktuellen Song nur, wenn er
  sonst nicht zu sehen wäre.
- [x] I3 Tipp auf einen Song = auswählen (liegt bereit, Play startet). Läuft gerade ein Song,
  kommt der angetippte als Nächstes (Hinweis mit Rückgängig, nichts bricht ab). Gespielt:
  Rückfrage. Lang drücken = Einstellungen. Wischen bleibt.
- [x] I4 Archiv nach derselben Regel: Tipp = auswählen (ins Set), lang drücken = Bearbeiten.
- [x] I5 Leiste wie alt: aktueller Titel groß + Restzeit, darunter "Danach: … · Kapo",
  Fortschritt als Linie, immer dieselben drei Knöpfe Text · Play/Pause · Stopp (in der Pause:
  Play = jetzt starten, Stopp = Automatik anhalten). "Weiter" entfällt (anderen Song antippen).
- [x] I6 Testlauf anpassen, Fotos am echten Set prüfen, selbst nachbessern, installieren.
- [x] I7 Selbst nachgebessert: Leiste flacher (5 Songs passen auch beim echten Set), Text „Alle
  Songs gespielt“ statt „Set wählen“, ausgegrauter Play-Knopf zeigt sein Zeichen, Text-Ansicht hat
  dieselben drei Knöpfe (Stopp ausgegraut statt „Weiter“). `geraet.sh lang` + `testlauf.sh`
  (lange drücken, Tipp wählt aus): 28/28. Fassung 11 installiert 21.11., Kopie
  `.geraet/fassung11-2026-11-21.apk`, Rückweg `.geraet/fassung10-2026-11-20.apk`.
- [x] I8 Jan probiert Fassung 11 (21.11. abends): „viel besser“. Rückmeldung → Arbeitsliste J.

## Arbeitsliste J – Fassung 12 (21.11. abends, Jans Rückmeldung zu Fassung 11)

Jan: „viel besser“. Fehler: Set ließ sich nicht öffnen („Noch kein Set gewählt“), solange ein
Song angehalten war; nach Stopp ging es. Wünsche: Kapo-Filter. Akku sehr hoch. In langen Pausen
kam die Bildschirmsperre, gelegentlich knackte es über die PA. Unsinniges finden und berichten.

- [x] J1 Set wählen bei angehaltenem Song: Nur ein laufender Song schiebt das Set nach hinten.
  Angehalten = Song wird beendet (kein Haken), das neue Set liegt sofort bereit. Hauptbildschirm
  zeigt notfalls das gewählte Folge-Set statt „Noch kein Set gewählt“.
- [x] J2 Kapo-Filter in beiden Archiv-Ansichten (alle · ohne · nur vorkommende Bünde).
- [x] J3 Show-Modus: Set aktiv und in der letzten Stunde gespielt/getippt (versteckt: 15 min)
  → Bildschirm bleibt an (jede Seite), Lautstärke + „Bitte nicht stören“ bleiben, Dienst hält
  den Prozess, stille Tonspur (`audio/Stille.kt`) hält die USB-Ausgabe wach (Android legt sie
  sonst 3 s nach dem letzten Ton schlafen, gemessen am Kompakt).
- [x] J4 Akku: Takt im Leerlauf 1×/s statt 5×/s, angehaltene Mischpulte schlafen 500 ms statt
  30 ms, Bildschirm nur noch im Show-Modus wach (früher immer auf dem Hauptbildschirm).
- [x] J5 Testlauf: Schritte „set-trotz-pause“, „wieder-set-b“, „kapo-filter“. Gebaut, Tests grün.
- [x] J7 (Jan: „1 2“) Set antippen, während ein Song läuft: Reiter „Set“ zeigt das gewählte Set als
  Vorschau (Band „Vorschau · beginnt nach diesem Song“ + Knopf „Zu Set …“, umgekehrt „Ansehen“).
  Tipp in der Vorschau stellt den Song dort nach vorne, der laufende bleibt unberührt.
- [x] J8 Letztes Set gemerkt (files/letztes-set.txt): nach Neustart liegt es bereit, die App
  öffnet auf dem Hauptbildschirm. Restzeit-Anzeige bleibt (Jan mag sie), erst messen, falls
  der Akku weiter leer läuft.
- [x] J6a Installiert 21.11. ~18:20 (Jans Ja), Daten gleich. testlauf 13 OK / 20 FEHLT: alles Folgefehler aus Schritt 9 (8-s-Testsong war vor dem Tipp auf „Pause“ schon zu Ende, Set B begann dann richtig). set-trotz-pause und kapo-filter OK. Vorschau am Gerät NICHT geprüft. Lehre: force-stop im aufraeumen lässt „Bitte nicht stören“ an, weil der Show-Modus es nach Home noch 15 min hält → aufraeumen anpassen. Jan behält Fassung 12 für den Gig am 21.11. abends.
- [ ] J6 Mit Jans Ja installieren, testlauf, Stille per `dumpsys media.audio_flinger`
  prüfen (Standby: no während der Pause), dann Jan an der PA probieren lassen.

## Arbeitsliste K – Fassung 13 (27.11., Vergleich mit StageTraxx 4.1)

Jan ließ die Bedienlogik mit StageTraxx vergleichen (Handbuch, nur iOS/Mac) und wählte daraus
„Stopp sicherer machen“. Befund: Stopp liegt neben Play, ein Tipp schnitt den Song hart ab und
Play begann ihn von vorn. StageTraxx blendet aus und kennt Doppeltipp-Schutz.

- [x] K1 Stopp während ein Song läuft: erster Tipp macht den Knopf scharf (weiß bzw. schwarz,
  „Nochmal tippen“, 4 s), erst der zweite hält an (`Buehne.stoppTipp`). Angehalten, in der Pause
  zwischen Songs und beim Probehören weiter ein Tipp. Kein echter Doppeltipp, weil E-Ink träge ist.
- [x] K2 Stopp blendet 1,5 s aus (`Engine.ausblendenUndStoppen`, `Mischpult.lautstaerke` über
  AudioTrack.setVolume), dann an den Anfang. Play während des Ausblendens = von vorn.
  Songende während des Ausblendens zählt nicht (spielt = false sofort).
- [x] K3 testlauf.sh Schritte „stopp-scharf“, „stopp-ausgeblendet“.
- [x] K4a Installiert 27.11. ~13:19 (Jans Ja), Daten gleich, Kopie `.geraet/fassung13-2026-11-27.apk`. testlauf: stopp-scharf + stopp-ausgeblendet OK (zweiter Tipp in der letzten Sekunde: Song zählt nicht als gespielt, steht wieder am Anfang), Rest wie vorher (Skriptfehler ab Schritt 9).
- [ ] K4 Jan prüft das Ausblenden mit eigenen Ohren.
- [x] K5 Fassung 14 (27.11. ~13:35, installiert): Show beginnt erst mit Ton (Song/Pause/Ansage), App-Start und Antippen verlängern nur eine laufende Show (`letzteAktion` = NIE, `beruehrt`). Vorher blieb „Bitte nicht stören“ nach jedem Öffnen 15 min an. Mit `files/test-leise` schaltet die App die Ruhe nie ein (testlauf beendet hart). Geprüft: öffnen → Ruhe an (gewollt, B23), Home → sofort aus; testlauf → danach aus, 26 OK, Daten gleich. Kopie `.geraet/fassung14-2026-11-27.apk`.
- Offen aus dem Vergleich (erledigt K5): Fehler „Bitte nicht stören“ bleibt nach jedem Öffnen 15 min an (App-Start
  zählt als Show, `letzteAktion` = Startzeit); Vorschlag „DANACH-Schild statt Umsortieren“ (Set behält
  den Plan); testlauf-Schritte 9/12 scheitern am Skript (8-s-Songs zu kurz, Rückfrage „Nochmal spielen?“).
- [x] K6 (Fassung 15 gebaut und installiert 27.11. ~14:15, Jans Ja; Schild rechts oben auf dem Rahmen, links verdeckte es am Gerät den Titel; testlauf danach-schild/-zurueck/-stopp OK, Set-Reihenfolge bleibt) Entwurf „DANACH-Schild statt Umsortieren“ (27.11., `entwuerfe/danach/`, 4 Bilder, im Betrachter
  vorne als `0-danach-0N.png`). Regeln: Tipp/Wischen rechts auf einen offenen Song verschiebt nichts mehr.
  Läuft nichts, ist er sofort dran (schwarz, an seinem Platz); läuft etwas, bekommt er das Schild DANACH
  (dicker Rahmen, ein Schild pro Set, neuer Tipp versetzt es, 8 s Rückgängig). Nach ihm geht es mit dem
  ersten offenen Song von oben weiter (der Plan). Wunschsong aus dem Archiv kommt ans Ende mit Schild.
  Wischen links „ans Ende“ bleibt (einziges Umstellen). Set ist nach dem Gig wie geplant. Jans Urteil offen.
- [x] K7 Fassung 16 (27.11., installiert 15:14 nach 3 min Stille, Jans Ja; Ton-Anzeige am Gerät gesehen: „TON: LAUTSPRECHER“ mit Laptop am USB; früher aufhören und Notiz am Gerät NICHT geprüft): Stopp nach mehr als der Hälfte = Song
  beendet (3 s Ausblenden, Haken, nächster liegt bereit, `songBeendet`), davor wie bisher; Anzeige, wohin
  der Ton geht (`audio/TonAusgang.kt`, Leiste: „BEREIT · 1/3 · USB“ bzw. weißes Schild „TON: BLUETOOTH“);
  Notiz pro Song (`Song.notiz`, nur am Mudita in den Song-Einstellungen, steht in der Jetzt-Zeile statt
  Kapo/Tonart/Länge und unter Kapo/Tonart in Textansicht und Pause). Werkstatt zeigt die Notiz nicht,
  lässt sie aber stehen (Test `notizVomMuditaUeberstehtSendenVomLaptop`). testlauf.sh nicht angepasst
  (Jan: „ändere nichts“): Schritt 2b kann jetzt den Haken-Fall treffen.
- [x] K8 Fassung 17 (27.11., gebaut, 76 App- + 29 Werkstatt-Tests grün, NICHT installiert, Mudita war abgezogen):
  **Joker** (`Gig.joker`, im Abdruck nur wenn nicht leer; Reiter „Joker“ zwischen Set und Archiv: Tipp/rechts
  = als Nächstes, kommt ans Ende des Sets, links = ans Ende; „Joker festlegen/bearbeiten“ = Archiv im
  Joker-Modus, Tipp = Joker ja/nein; auch im Gig-Menü ⋯), **Gig kopieren** (Gig-Menü ⋯; `Gig.kopie`, alles
  ungespielt, Joker mit), **Filter „noch nicht dran“** (Schalter rechts der Tempo-Leiste im Archiv-Reiter und
  in der Archiv-Seite mit Ziel-Set/Joker, `nochNichtDran`). Werkstatt: Joker-Kasten (hinzufügen/Weg) und
  „Gig kopieren“ auf der Seite Gigs (API `kopieren`, `jokerHinzu`, `jokerWeg`), an Datenkopie geprüft,
  eingespielt (installDist). Selbstkontrolle: `geraet.sh wo`, testlauf.sh repariert (Schritt 9 Tipps in
  einem Rutsch, Schritt 12 bestätigt „Nochmal spielen?“), neue Schritte ton-anzeige, stopp-angehalten,
  frueh-beendet, notiz, filter-an, joker-*, gig-kopie; `installieren` gibt die Ruhe zurück, `wartend`
  installiert erst nach 3 min Stille; Prüfliste in CLAUDE.md. Neue Skriptschritte noch nie am Gerät gelaufen.

## Arbeitsliste L – Fassung 18 (3.12., Jan: „Wecker und Systemtöne gehen nicht, auch nach Neustart“)

Ursache: Die Show-Ruhe hing (schon vor Jans Neustart), „Bitte nicht stören“ übersteht Neustarts. Nur
TrikTrak öffnen half. Jan wollte, dass die App das selbst aufhebt („Ja, einbauen“).

- [x] L1 `audio/RuheWache.kt`: Empfänger für BOOT_COMPLETED, MY_PACKAGE_REPLACED und eine eigene Wache
  (AlarmManager `setAndAllowWhileIdle`, alle 15 min, nur solange `files/ruhe-vorher.txt` liegt). Ein frischer
  App-Start reicht, weil beim Start keine Show läuft und `VolleLautstaerke.pruefen()` dann `ShowRuhe.aus` ruft.
  `ShowRuhe.an` plant die Wache, `aus` sagt sie ab. Testwert `files/test-wache` (Sekunden, 5–3600).
  Unit-Test `RuheWacheTest` (79 App- + 29 Werkstatt-Tests grün). Installiert per `testlauf.sh wartend`, Daten gleich.
- [x] L2 Am Gerät geprüft: Installation bei offener App → Ruhe nach 3 s weg (MY_PACKAGE_REPLACED). Offene
  App → Wache lässt die Ruhe an (lief alle ~35 s mit Testwert). Absturz (`am crash`, Mudita-Fenster „Anwendung
  schließen“) → siehe L3.
- [x] L3 Absturz ohne Neustart: `am crash` 22:49, Fenster geschlossen 22:51, Wache (echte 15 min, Android-Fenster) löste 23:03:31 aus, frischer Prozess gab die Ruhe zurück (Wecker + Medien erlaubt, Merker weg, keine Wache mehr geplant). Lücke: Die Medienlautstärke blieb nach dem Absturz auf voll (alte Stufe stand nur im Speicher), von Hand auf 5 zurück.
- [x] L4 Neustart (Jans Ja, 3.12. 23:05): Ruhe per Absturz hängen lassen, `adb reboot`, Jan entsperrte 23:07:03, BOOT_COMPLETED 23:07:32 → Ruhe weg, Wecker erlaubt. DuraSpeed bremste den Empfang nicht. Danach Lautsprecher von Hand auf 5, Audio-frei-Ausnahmen neu gesetzt (alle OK).


## Arbeitsliste M – Fassung 19 (4.12., Jan: „ich erkenne zu spät, welche Zeile als Nächstes kommt“)

Jan: Schriftgröße bleibt (gefällt ihm). Die Vorschau unten kam erst auf der letzten Zeile und nur, wenn
Platz war (oft gar nicht), sonst musste er aufs Umblättern warten. Er wählte das Teleprompter-Prinzip
„feste Lesezeile“ (statt halbseitig blättern), mit „Platz bestens nutzen“.

- [x] M1 `lyrics/Lesefenster.kt`: Text als Kette von Reihen (Etikett, Zeilen, „Schluss“) in Jans Ablauf;
  Lesezeile = laufende Zeile (voller Keil + Rahmen) bzw. nächste gesungene (leerer Keil = kommt gleich);
  `ausschnitt` = feste Stelle (Platz für 2 Zeilen darüber), nur ganze Reihen, am Songanfang rückt die
  Lesezeile hoch statt Platz zu verschenken; `zeileMitPausen`: nach anderthalb typischen Zeilenlängen
  hinter der letzten Zeile eines Teils springt die Lesezeile schon zur nächsten gesungenen (Solo, Pause);
  `blaettern` von Hand (bisher unterste Reihe wird Lesezeile). `LesefensterTest` (8 Tests).
- [x] M2 Bühne (`SeiteBuehne.kt` `LyricsBereich`): Teleprompter statt Abschnitts-Seiten, Gesungenes darüber
  grau (0x6A6A6A), Etiketten als Pille im Text, Refrain-/Bridge-Strich pro Reihe, angeschnittene nächste
  Zeile mit „…“ statt leerem Platz, unten 8 dp Luft. Oben-Zeile mit Pille/„dann …“ und Vorschau-Kasten weg.
- [x] M3 Platz: Kopf bei Songs mit Text einzeilig (Titel 34 sp + Restzeit, ohne „Jetzt · 3/12“), Danach-Titel
  einzeilig mit „…“. Songs ohne Text unverändert.
- [x] M4 Prüfen: `werkzeug/lesezeile.sh SONGID MS …` (Probe-Bühne an fester Stelle, Fotos nach
  `.geraet/lesezeile/`, nur mit `files/test-leise`; `ende` räumt auf). Geprüft: Two Princes (Anfang, Mitte,
  Pause nach Strophe 1, Seitenwechsel-Stelle), There She Goes (Instrumental), Bed of Roses (langsam, lange
  Zeilen), Lautstärketaste blättert. 87 App- + 29 Werkstatt-Tests grün, Fassung 19 installiert, Daten gleich.
- [x] M5 Jan probiert live mit Ton (schnell + langsam). 4.12.: „super, läuft“. Offen zu beobachten: E-Ink-Nachzieher, weil bei jeder
  Zeile der Textbereich neu gezeichnet wird; Lücke oben, wenn die Zeile davor umbricht (feste Stelle bleibt).

## Arbeitsliste N – Fassung 20 (5.12., Jan: „die Pausen kamen beim Spielen nicht“)

Ursache am 4.12. abends: Die drei Sets von El Circo wurden neu angelegt, neue Sets setzten jeden Song
auf „Am Ende: Anhalten“. Damit gab es keine Automatik und keine Pause; die Liste zeigte trotzdem „30 s“,
„hält an“ erschien nur, wenn wenigstens ein Song auf „Weiter“ stand. Sofortmaßnahme 5.12. 10:29: alle
33 Einträge per eingang.json auf „Weiter“ (`.geraet/bestand-2026-12-05-vor-weiter.json`). Jans Wunsch
danach (mit Claudes zwei Korrekturen, „Ja, so bauen“): ein Schalter pro Set, „Stopp“ als Pausen-Stufe.

- [x] N1 Datenmodell: `SetListe.automatik` (neue Sets: an), `Eintrag.ende` weg. Datei schreibt pro Eintrag
  weiter `"ende"` (für ältere Fassungen); ohne `"automatik"` gilt die Mehrheit der alten Enden
  (`BestandJson.automatikAusAltdaten`, leeres Set = an). `GigAbgleich.abdruck` sieht für einheitliche Sets
  aus wie vorher. Pausen: `PAUSE_STOPP` (-2), Standard ohne Eintrag 30 s (vorher 10 s), Stufen
  Stopp · 0 s · 10 s · 30 s · 1 min · 2 min (`PAUSE_STUFEN`, `naechsteStufe`, `Song.haeltAn`, `pauseStufe`).
  Der Schalter fasst keine Pausen an (die gehören zum Song und gelten in allen Gigs).
- [x] N2 Wiedergabe: `SetListe.weiterNach(song)` = Automatik an und Song nicht auf Stopp (Buehne, Bühne „hält an“).
- [x] N3 Bildschirme: Set-Karte mit Schalter „▶ Auto weiter“ / „■ Hält an“ (`AutomatikSchalter`, Karte 106 dp),
  derselbe Schalter oben in „Set bearbeiten“; Pausen-Kästchen grau, wenn die Automatik aus ist, zeigt
  „■ Stopp“; Song-Einstellungen ohne „Am Ende“, Pausen-Reihe mit 6 Knöpfen über volle Breite.
- [x] N4 Werkstatt: Häkchen „Automatisch weiter“ pro Set statt „danach weiter“ pro Song (`setAuto`),
  „hält an“ bei Songs auf Stopp. `installDist` steht aus (Jans Werkstatt lief).
- [x] N5 Tests: 90 App- + 31 Werkstatt-Tests grün (neu: automatikSchalterUndStopp, neuesSetHatAutomatik,
  automatikImAbdruck, automatikUndStoppHinUndZurueck, automatikAusAltdaten). Jans echte Daten mit dem neuen
  Code gelesen: El Circo 3× an, Stand vom 4.12. abends 3× aus, hin und zurück gleich.
- [~] N6 Installiert 5.12. (Jans Ja), Daten vor/nach gleich, „Bitte nicht stören“ aus. Foto: mit 106-dp-Karte
  passten nur 2 Sets pro Seite → Karte kompakt (80 dp, Schalter in der Titelzeile, Kästchen-Reihe weg,
  Commit 9950793), jetzt 3 Sets auf einer Seite (Foto f20-karten3). Noch offen: Fotos Schalter aus / graue
  Kästchen, Set bearbeiten, Song-Einstellungen mit Stopp (USB war weg, Testmodus noch auf dem Gerät!).
- [ ] N7 Jan probiert: Schalter, Stopp, eine echte Pause mit Ton.

## Arbeitsliste O – Fassung 21 (12.12., Jan: „man kommt beim Lesen durcheinander“, „Einmessen unübersichtlich, doppelte Funktionen“)

Jans Auftrag: selbstständig, „ein für alle Mal“, bei gleicher Schriftgröße (34 sp); kurze Prüfungen am Gerät.
Befund am Gerät (Common People): nur EINE kommende Zeile sichtbar, fast jede Zeile bricht um, der Text rückte
bei jeder Zeile hoch (E-Ink zeichnet alle ~2 s den ganzen Textbereich neu).

- [x] O1 `Lesefenster`: zwei feste Hälften statt Teleprompter (`bloecke`, `haelften`, `blaetternBlock`). Text steht
  still, nur die Marke wandert; kommt die Marke in die andere Hälfte, wird die gerade gelesene ersetzt durch das, was
  danach kommt. Etiketten kleben an ihrer nächsten Zeile. `umbrechen`: zweizeilig möglichst gleichmäßig, nach Komma
  bevorzugt, Folgezeile eingerückt und enger (1,04 statt 1,12). 11 neue Tests.
- [x] O2 Platz: Kopf bei Text 28/32 sp, „Danach“ einzeilig, Knöpfe 54 dp, Etikett 31 dp → 2–4 Zeilen pro Hälfte.
- [x] O3 Einmessen: Einmessen-Startseite weg (wiederholte „Teile ansehen“/„Auf der Bühne prüfen“). Lyrics-Reiter =
  einzige Schaltzentrale (ein Satz Stand, ein Hauptknopf, „Ganzen Text lesen“, „Neu einmessen“ mit Rückfrage).
  Einmessen startet sofort, Text wie auf der Bühne, Tipp-Knopf, nur „Nochmal“ (`Einmessung.nochmal`: 4 s vor den
  letzten Tipp, ersetzt „Letzter Tipp weg“ + „10 s zurück“), „Anderer Teil“, „Auslassen“; Songende/„Fertig“ → zurück.
- [x] O4 Gerät: 97 App- + 35 Werkstatt-Tests grün, Fassung 21 installiert (Jan hatte den Mudita dafür übergeben).
  Fotos: Common People, Bed of Roses (GIFs in `.geraet/`), Seven Nation Army von Hand blättern, Einmessen Country
  Roads (ohne Tipps) und „Weiter einmessen“ Common People. Daten unverändert (außer Jans eigener Änderung 01:30).
- [ ] O5 Jan probiert live mit Ton (schnell + langsam) und misst einen Song neu ein. Rückweg `.geraet/fassung20-2026-12-12.apk`.

## Arbeitsliste P – Fassung 22 und Plan „perfekt bedienbar am Mikroständer“ (12.12.)

Jans Auftrag: „perfekte Bedienbarkeit, Ablesbarkeit … das ist ein Mikroständer, die Sachen müssen wirklich schnell
gehen“. Einmessen: überzählige Teile „müssen schnell raus, ohne neu einzumessen … idiotensicher“. Stopp „soll auf
einen Klick reagieren“.

- [x] P1 Stopp mit EINEM Tipp (Leiste und Bühne). `Buehne.stoppTipp` ohne „scharf“-Stufe, Knöpfe ohne „Nochmal
  tippen“, testlauf-Schritt 2b angepasst. Vor der Hälfte: ausblenden, an den Anfang; nach der Hälfte: beendet.
- [x] P2 Einmessen: mittlerer Knopf „<Teil> kommt jetzt“ (ersetzt „Auslassen“). Ein Tipp: die geplanten Teile davor
  fliegen raus, der genannte Teil ist ab jetzt gemessen (`Einmessung.alternativen`, `kommtJetzt`). Läuft der Song bis
  zum Ende und geplante Teile kamen nie, fragt die Seite einmal „Weglassen“ (Favorit) / „Behalten“
  (`uebrig`, `ohneUebrige`). „Fertig“ fragt nicht (dann geht es später weiter). 3 neue Tests, 100 + 35 grün.
- [x] P3 Fassung 22 installiert (Jans Ja, 12.12. ~02:05) und geprüft, im Testmodus: Stopp ein Tipp in der Leiste
  (Am I Wrong) und auf der Bühne (Good Riddance, zurück zur Setliste), Musik jeweils aus. Einmessen There She Goes:
  „Refrain kommt jetzt“ warf „Instrumental · Instrumental“ raus, am Songende kam die Frage, „Weglassen“ kürzte den
  Ablauf. Dabei gefunden und behoben: „Anderer Teil“ war abgeschnitten (Breiten), „Fertig“ stand während der Frage
  doppelt (jetzt weg), gleichnamige Teile (Good Riddance: viermal „Refrain“) → Knopf zeigt dann die erste Zeile
  (`Einmessung.aufschrift`), mehrere Schilder ohne Gesang hintereinander stapelten sich über die Trennlinie → jetzt
  nebeneinander (`TextHaelften`, Foto There She Goes 1:52). 101 + 35 Tests grün, Daten vorher = nachher.

Plan danach (Reihenfolge = Nutzen am Ständer; jeweils erst Jans Ja):
- [ ] P4 Fehlgriff-Schutz für Stopp (Favorit): Stopp liegt 8–10 dp neben Play und wirkt jetzt sofort. Statt
  Rückfrage ein Rückweg: nach Stopp vor der Hälfte 5 s lang ein großer Knopf „Weiterspielen ab 1:23“.
- [ ] P5 Fußpedal (sobald das AirTurn DUO 500 da ist, Tasten vorher per adb testbar): links Play/Pause, rechts auf
  der Bühne blättern (Songs ohne Zeiten) und beim Einmessen „Zeile beginnt“. Damit misst Jan mit dem Fuß ein und
  spielt dabei Gitarre.
- [ ] P6 Text-Zeitpunkt pro Song nachstellen ohne Neu-Einmessen: im Lyrics-Reiter „Text kommt früher / später“ in
  0,25-s-Schritten (heute fest 0,3 s Vorlauf, `Zeitplan.ZEILE_VORLAUF_MS`).
- [ ] P7 Nach Jans Live-Probe (O5) die Textanzeige nachschärfen: Zeilen pro Hälfte, Grau der gelesenen Zeilen,
  Etiketten Refrain/Strophe kleiner oder weg, Vorlauf. Nur auf Rückmeldung, nichts auf Verdacht.
- [ ] P8 Einmessen, Aufnahme hat einen Teil MEHR als der Text (z. B. Refrain doppelt): in „Anderer Teil“ steht der
  eben gesungene Teil ganz oben, damit es auch dort ein Tipp bleibt.
- [ ] P9 Live-Knöpfe am Ständer messen statt schätzen: 54 dp ≈ 8,6 mm Höhe. Ziel für Play/Stopp ≥ 10 mm und mehr
  Abstand zwischen beiden, ohne Textzeilen zu verlieren (Foto-Prüfung).
- [ ] P10 testlauf: Schritte für „kommt jetzt“ und die Rest-Frage (Testsong mit Platzhaltertext).
- [x] P11 (12.12. ~02:45, Jan live mit Common People: „nach Play läuft der Text nicht sofort mit“, Klick „Falsche
  Stelle“). Nachgestellt im Testmodus (Fotoserie `.geraet/start/`): Nach Play stand der Bildschirm ~2,7 s still (Zeit
  blieb auf 4:02), die Textseite kam erst bei 3:59, weil `TextHaelften` alle Umbrüche mit dem TextMeasurer maß
  (~1000 Messungen). Jetzt Android-Paint mit derselben Schriftdatei, jede Zeile einmal (3 dp Reserve). Installiert,
  NICHT am Gerät nachgemessen (Jan testet selbst live). Die Marke stand im Nachstellen ab Start richtig auf Zeile 1
  („Falsche Stelle“ nicht nachgestellt; Verdacht: Tipps während des Stillstands landeten danach als Blättern im Text).
- [x] P12 Protokoll: Stopp nach der Hälfte schreibt „gestoppt nach 0:00“ (Position erst nach dem Ausblenden gelesen).
  Erledigt 18.12. in Fassung 24: `Buehne.stoppPosMs` merkt die Stelle beim Stopp-Tipp.

## Arbeitsliste Q – Fassung 24 „Premium“ (18.12.)

Jans Auftrag: „schwer zu navigieren“, „spontanes Hinzufügen aus dem Archiv nicht gut gelöst“, „viele doppelte Songs in
meinen Gigs“, „gespielte werden manchmal nicht aus dem Archiv rausgenommen“, „Optik des Archivs gefällt mir nicht, ich
muss da schneller sein“. Dann: „mach aus dieser App ein Premium-Produkt, selbstständig … Songs ausschließlich aus dem
Archiv heraus spielen … prüfe dich selbst“. Nachgereicht: In der Pause zwischen zwei Songs alles zeigen und „sehr
einfach aus dem Automodus herauskommen“ (Ansage, anderer Song).

Befunde in Jans Daten (Sicherung `.geraet/bestand-2026-12-18-vor-umbau.json`, Protokoll vom 17.12.): Im Gig „Janni“
standen 9 Songs in 2–3 Sets (Common People und Bitter Sweet Symphony in allen drei), entstanden beim Neuaufbau am 14.12.
Haken galten nur pro Set (Common People in Set 3 gespielt, in Set 2 offen, 11 min später nochmal gestartet). „Janni“
lief an mehreren Tagen, die Haken blieben stehen. 6 Fehlstarts am 17.12., meist lief die Pause ab, während Jan suchte.
Joker nie benutzt. Zwei verschiedene Archive (Reiter und eigene Seite) mit anderer Optik und anderem Tippen.

- [x] Q1 Ein Song pro Gig. Beim Laden räumt `Ablage` doppelte auf (`einmalProGig`: erste Stelle bleibt, irgendwo
  gespielt = gespielt), Sicherung `bestand-vor-aufraeumen-*.json` im App-Ordner, Hinweis beim Start. Rückfrage nur
  noch, wenn der Song heute schon gespielt wurde (Gig-Haken oder Tagesbuch).
  Erst „Umziehen“ gebaut (Song wanderte aus einem anderen Set her); Jan am selben Tag: „finde ich kompliziert“. Jetzt
  sein Modell: **Nichts zieht zwischen Sets um.** Songs, die im Gig stehen, sind im Archiv grau. Ein Tipp im Archiv
  macht den Song zum Spontan-Song: Er steht NICHT im Set, kommt aber als Nächstes (`SetListe.kommtNach`) und erscheint
  in der Setliste für dieses eine Mal mit „+“ statt Nummer. Nach dem Spielen ist er weg und steht grau unter „Heute
  gespielt“ (Haken im Tagesbuch; steht er in einem anderen Set, bekommt er dort den Haken, `Bestand.setMit`). Kein
  Hinweis, kein Rückgängig-Band, kein Wischen im Archiv. „Songs dazu“: Tipp = dazu (Schild IM SET), nochmal tippen =
  wieder raus (`ausSetNehmen`), kein Hinweis über der Liste, mehrere Songs hintereinander; Songs aus anderen Sets
  grau, Tipp sagt nur „steht schon in „Set X““. Werkstatt: `Gig.songDazu`, Songs aus anderen Sets grau in der Auswahl.
  Pausen-Zeile ohne Ton-Schild (am Foto war „startet von selbst“ abgeschnitten).
- [x] Q2 Neuer Tag, neue Haken: `spiel/Tagesbuch.kt` merkt pro Gig den Spieltag (bis 6 Uhr zählt der Vortag). Wird
  ein Gig an einem späteren Tag wieder gewählt (oder steht er beim Minutentakt offen), sind alle seine Songs offen.
  Ohne Eintrag gilt das Protokoll (`letzterSpieltag`).
- [x] Q3 Archiv neu (`ui/SeitenArchiv.kt`, eine Liste für Reiter und „Songs dazu“): offene Songs A–Z oben, „Heute
  gespielt“ abgesetzt unten, Buchstabenfeld rechts (Tipp oder Finger gleiten lassen), ein Filter (Kapo + ein
  Tempo-Knopf), Zeilen 58 dp mit Titel 24 sp und „Kapo · Tonart · Länge“, Schild rechts (JETZT/BEREIT/DANACH/Set-Name).
  Nach dem ersten Foto: 21 Buchstaben in EINER Spalte waren 12 dp hoch (11 sp, überlappend). Gruppen wie „K–N“ hat
  Jan abgelehnt („gebündelte Buchstabenfelder sind für mich Zeitfresser“): jetzt jeder Buchstabe ein eigenes Feld,
  mindestens 30 dp hoch, in Spalten zu 27 dp, gelesen wie Text (A B C / D E F …). Kapo-Filter: „alle“/„ohne“ breiter
  als die Ziffern (`Segmente(breitNachText)`), vorher „o…“.
- [x] Q4 Joker-Reiter, Joker-Seite, „noch nicht dran“-Filter, Sprung-Seite und `Seite.Archiv(wunsch/joker)` entfernt,
  in der Werkstatt der Joker-Kasten. Das Feld `Gig.joker` bleibt in den Daten (Verträglichkeit).
- [x] Q5 Ohne Set spielen: Set-Klappe „Ohne Set spielen“ (läuft ein Song: danach). Tipp im Archiv legt bereit bzw.
  danach bereit (DANACH), keine Automatik, Haken im Tagesbuch („Heute gespielt“). Reiter heißt „Ohne Set“, die Klappe
  zeigt für den Rückweg die Sets des Gigs, aus dem Jan kam. Merkt sich „frei:<tag>“, App startet dann ohne Set.
- [x] Q6 Pause: Öffnet Jan in der Pause das Archiv, wartet der Countdown („Pause wartet, bis du wählst“). Leiste in der
  Pause: „Anderer Song“ (links, Archiv) · „Jetzt starten“ · „Anhalten“ (Automatik aus, nächster liegt bereit, Play
  startet ihn). Zeile oben sagt „startet von selbst“.
- [x] Q7 App startet immer auf dem Hauptbildschirm (ohne Set und Song gleich im Archiv); Gigs-Seite „Archiv“ führt
  dorthin. Test-Gig im Testmodus mit 5 eigenen Songs (Set B hatte Songs aus Set A). Leeres Set: „Songs dazu“ führt
  direkt zur Songauswahl (vorher über „Set bearbeiten“). Im Testmodus heißt die Aufräum-Sicherung
  `test-bestand-vor-aufraeumen-*.json` (vorher sah sie aus wie eine Sicherung von Jans Daten).
- [x] Q8 104 App- + 35 Werkstatt-Tests grün (5 neue). Installiert 18.12. ~15:09 (Jans Ja), erster Start: „Janni“
  ohne Doppelte, Haken vom 17.12. offen, sonst Daten gleich. Rückweg `.geraet/fassung23-2026-12-18.apk`.
- [ ] Q9 `sh werkzeug/testlauf.sh neu` (kurzer Ablauf nur für Fassung 24) am Gerät, Fotos ansehen.
- [ ] Q10 Jan probiert live. Offen: Werkstatt `installDist` (wenn Jans Werkstatt zu ist); der alte `ablauf` kennt
  noch Joker und die 8-s-Testsongs (neu schreiben oder kürzen).

## Arbeitsliste R – Fassung 25 (26.12., Jan: „Ja, ändern“)

Anlass: Kiss und Ich fühl mich Disco wurden neu eingemessen, nach „Abgleichen“ standen auf dem Mudita Text und
Zeilenzeiten neu, die Teil-Zeiten (`marken`) aber alt. `Abgleich.textUndTeile` hielt die Netz-Zeiten für getippt.
- [x] R1 Vorrang haben nur Zeiten, die Jan getippt oder mit „Passt so“ bestätigt hat. Sind die auf dem Mudita nur
  vorläufig oder gibt es keine, gelten die vom Laptop für den ganzen Song. Bleibt etwas Getipptes stehen, gilt der
  Song nicht mehr als vorläufig (sonst überschriebe das nächste Senden die getippten Zeiten).
- [x] R2 109 App- + 36 Werkstatt-Tests grün (6 neue, 4 davon scheitern mit der alten Regel).
- [x] R3 Fassung 25 installiert (26.12. 00:48, Jans Ja) und Werkstatt `installDist`: Die Regel steckt in beiden
  Programmen. Daten danach gleich. Rückweg `.geraet/fassung24-2026-12-26.apk`.
- [ ] R4 Beim nächsten Einmessen eines Songs mit Netz-Zeiten `marken` auf dem Mudita gegenprüfen (erstes echtes Senden).

## Arbeitsliste S – Fassung 26 (26.12., Jan: „installiere bitte sofort auf mudita“)

Anlass: Lautstärke blieb nach dem Schließen auf voll, die leiser-Taste wurde zurückgestellt (15 min Show-Nachlauf).
- [x] S1 Beim Verlassen (Home, andere App) sofort zurück auf die alte Stufe, wenn kein Song und keine Pause läuft.
  Bildschirm gesperrt in der Set-Pause: bleibt voll.
- [x] S2 Alte Stufe pro Ausgang in einer Datei, damit sie ein hartes Ende übersteht. 10 neue Tests, 119 App-Tests grün.
- [x] S3 Fassung 26 installiert (26.12. ~02:10), Daten danach gleich. Rückweg `.geraet/fassung25-2026-12-26.apk`.
- [ ] S4 Jans Test am Mudita. Die Stufe steht einmalig noch auf 15 (die alte war schon verloren), Jan stellt sie einmal selbst ein.

## Arbeitsliste T – Fassung 27 und „TrikTrak Mitspieler“ (30.12.)

Anlass: Mitspieler sollen auf einem zweiten Handy (Nothing Phone) sehen, was TrikTrak gerade tut. Jan: „super
Überblick über alles, was gerade bei mir vorne passiert“, „einfach einzurichten“. Direkt Mudita ↔ Nothing Phone,
nicht über das Pult.
- [x] T1 `audio/VolleLautstaerke.kt`: „Bitte nicht stören“ geht beim Verlassen sofort aus (vorher bis 15 min später),
  gleiche Regel wie die Lautstärke. `audio/ShowRuhe.kt`: stumme Mitteilungen klappen während der Show auch nicht auf.
- [x] T2 TrikTrak sendet Setliste und Spielstand (`mitspieler/Sender.kt`, `Bericht.kt`, Port 47820, gemeinsames Format
  in `gemeinsam/src/…/Meldung.kt`). Ohne Knopf, nur lesend, eigene Fäden, höchstens 4 Geräte aus dem eigenen Netz.
- [x] T3 Neue App `mitspieler/` (Paket show.jangregersen.mitspieler): sucht TrikTrak im WLAN oder im eigenen Hotspot,
  zeigt Lage, Song, Tonart, Restzeit, Songteil mit Vorwarnung, Danach, ganze Setliste. Läuft ohne Verbindung weiter.
- [x] T4 Tests: 124 App, 7 Mitspieler, 36 Werkstatt grün. Emulator (Android 15): Song → Pause → nächster Song, Abriss
  und Wiederverbinden, 12 Störverbindungen, SMS während und nach der Show, Hoch- und Querformat.
- [x] T5 INSTALLIERT 30.12. ~09:27 (Jans Ja „Ja, installieren“): Fassung 27 + `files/mitspieler-teile.txt` auf dem Mudita,
  Mitspieler 1 auf dem Nothing Phone. Daten vorher/nachher gleich, „Bitte nicht stören“ aus. Im Heim-WLAN bekommt das
  Nothing Phone Gruß, Liste (65 Songs) und Stand vom Mudita (per `nc`, die App selbst war dabei nicht offen).
  Rückweg `.geraet/fassung26-2026-12-26.apk`.
- [x] T5b Test auf den echten Geräten im Heim-WLAN (30.12. ~09:30, Jan: „Teste du“; Testmodus mit Kopie, danach aufgeräumt,
  Daten gleich): finden sich in ~3 s, Restzeit auf beiden sekundengleich, Startsignal, Band-Countdown, Songende → Pause →
  3-2-1 → nächster Song, Stopp, Tonart während des Songs eingetragen und am Mudita gespeichert, WLAN aus/an: zählt weiter,
  nach ~4 s wieder verbunden.
- [ ] T5c Offen: Hotspot, Reichweite, Störgeräusche an der Anlage, Akku über einen Abend.
- [x] T14 Latenz (30.12., Jan: „Perfektioniere die Latenz soweit wie möglich“), TrikTrak Fassung 28 + Mitspieler 2, GEBAUT,
  NICHT INSTALLIERT. Uhrenabgleich (`gemeinsam/…/Uhrenabgleich.kt`, Ping-Pong beim Verbinden, danach selten): Der Stand sagt,
  wann er galt, die Laufzeit im Funk zählt nicht mehr. Stelle = was man gerade hört (`Mischpult.hoerbarFrames`), Meldungen
  warten nicht mehr auf die Antwort der letzten, Anzeige zeichnet genau zum Wechsel (`Ansicht.bisWechsel`), Grün nach der Pause
  ohne auf den Funk zu warten, Tonarten gehen sofort hinaus, WLAN der Anzeige nur zwischen den Songs wach (Akku).
  Gemessen am Emulator (beide Apps auf einem Gerät, Funk künstlich verzögert): 3–25 ms Funk: Fehler vorher im Mittel 15 ms,
  jetzt 0; 5–150 ms: vorher 82, jetzt 1–8. Alt und neu verstehen sich in beide Richtungen.
- [x] T15 Fassung 28 + Mitspieler 2 INSTALLIERT (30.12. ~10:18, Jans Ja) und über den Hotspot des Mudita gemessen: Uhren
  höchstens 3 ms daneben nach 3–4 Zeilen, Tonpuffer 90–120 ms wird gemeldet und abgezogen. Fund am Gerät: Das Startsignal
  wartete 0,3–0,4 s, bis der E-Ink-Bildschirm gezeichnet war. Jetzt liest ein eigener Faden ab (`Mitspieler-Ablesen`), das
  Signal geht hinaus, bevor der erste Ton zu hören ist. Fehler dort beenden TrikTrak nie (`CoroutineExceptionHandler`).
  Pause → 3-2-1 → Start, Stopp und 4× schnell Play/Stopp geprüft.
- [ ] T16 Gig-Tag: Mobilfunk allein geht am Mudita nur über den Flugzeugmodus (Schnellmenü: von oben wischen, Knöpfe WLAN,
  Hotspot, Bluetooth, Flugzeug). „Mobile Daten“ (Einstellungen → Netzwerk → Mobiles Netzwerk) schaltet nur das Internet ab.
  Android erlaubt WLAN im Flugzeugmodus (`airplane_mode_toggleable_radios`). Offen: einmal mit Jan umschalten, Nothing Phone
  als Hotspot, und prüfen, ob die Anzeige sich findet und ob der Mudita-Hotspot im Flugzeugmodus geht.
- [ ] T13 Mitteilungen auf dem Nothing Phone klappen über den Songtitel der Anzeige (30.12. gesehen). Vorschlag: „Bitte nicht
  stören“, solange die Mitspieler-App vorne ist, wie bei TrikTrak. Braucht Jans Wahl und einmal seine Erlaubnis am Handy.
- [x] T6 Tonarten auf dem zweiten Handy eintragen (`mitspieler/…/TonartenSeite.kt`, `Tonarten.kt`): Liste, 24 Tasten,
  springt zum nächsten Song ohne Tonart, geht auch ohne Verbindung und gleicht sich später ab. Hat Jan am Mudita selbst
  etwas geändert, gilt seins. Die 36 fehlenden trägt Jan mit dem Pianisten von Hand ein (seine Wahl, nichts vorschlagen).
- [x] T7 Akku: gesendet wird nur bei Änderungen, sonst alle 3 s ein Lebenszeichen; kein WifiLock; Suche ohne Verbindung
  nur alle 15 s; Bildschirm darf nach 10 min ohne Verbindung ausgehen. Echter Verbrauch nicht gemessen.
- [x] T8 Songteile für die Anzeige aus Studio One: `werkzeug/mitspieler-teile.js` nimmt den Arranger nur, wenn die Länge
  zum Track passt UND jeder Teil auf einem Click liegt. 18 Songs neu, 20 hat Jan eingemessen (haben Vorrang), 27 ohne.
  Ändert sich ein Track, gelten seine Werte nicht mehr. Nach neuen Songs: Skript neu laufen lassen, Datei neu aufspielen.
- [x] T9 Startsignal (Jan: „Wie weiß er, wann ein Song gestartet worden ist?“): letzte 3 s der Pause groß in Gelb, beim Start
  1,8 s alles grün mit Song und Tonart, danach Countdown „Band setzt ein in“. Einsatz an 64 von 65 Tracks gemessen.
- [x] T10 Spontan-Songs stehen mit „+“ in der Setliste der Anzeige. TrikTrak-Leiste: Tonart nicht mehr in Großbuchstaben,
  neben dem Ton-Schild steht nur der Kapo.
- [ ] T11 Teile für die 27 Songs ohne (meist Song-Bauer oder andere Länge) und automatisch beim Abgleichen in der Werkstatt.
  Erst Jans Wahl. Dazu offen: Teilnamen aus Studio One einmal mit Jan durchsehen (Zeiten stimmen, Namen sind lose).
- [ ] T12 Optischer Click: nur wenn Jan ihn nach dem ersten echten Test noch will (Schläge vorab schicken, Uhren abgleichen).
- Stand der Tests 30.12.: 126 App, 16 Mitspieler, 36 Werkstatt grün. Zwei Emulatoren über Funk: 7 Tonarten schnell
  hintereinander, 2 ohne Verbindung, Eingriffe am Mudita (Song antippen, wischen, Spontan-Song, Start, Stopp).
- Bekannt: Liegt TrikTrak im Hintergrund und nichts läuft, meldet die Anzeige „Keine Verbindung“ (vermutlich friert
  Android die App ein). Sobald TrikTrak vorne ist, kommt sie wieder.

## Arbeitsliste U: Fußschalter M-Vave Chocolate Plus (30.12., Jans Auftrag, kabellos)

- [x] U1 Menü „Fußschalter“ in TrikTrak: jeder Taster (A–D) frei belegbar (`fuss/Fussschalter.kt`, `ui/SeiteFuss.kt`).
- [x] U2 Chocolate umgestellt: MIDI über Funk kommt am Mudita nie an (auch nicht in einem eigenen Horch-Programm). Darum
  im Hersteller-Programm „Midi Suite“ (USB, Laptop) auf „Custom Keyboard“, Seite 1, A=F1, B=F2, C=F3, D=F4. Rückweg:
  Midi Suite → „Program Switch A“. F-Tasten statt Pfeile, weil Android einen Pfeildruck nach einer Berührung verschluckt.
- [x] U3 Fassung 30: Tritte kommen als Tasten an, nur vom Gerät „FootCtrl…“, nur wenn TrikTrak vorn ist. 3–9 ms.
- [x] U4 Funk gemessen. Der Chocolate funkt schwach: aufeinander −60, bei 1 m −79 bis −86, bei 1,2 m bis −93 dBm. Bis −86
  kamen 1.485 von 1.485 Antworten an (längste 83 ms), WLAN am Mudita stört nicht. Ab etwa −92 reißt es ab. Drehen bringt
  nichts Verlässliches, Langstrecken-Funk (Coded PHY) lehnt der Chocolate ab (status 6).
- [x] U5 Fassung 31: Nach einem Abriss verbindet TrikTrak 60 s lang direkt und immer wieder statt zu suchen. Vorher sperrte
  Android die Suche („scanning too frequently“, 16 s ohne Versuch). Fest bleiben: 5 s, bis der Abriss auffällt (Vorgabe des
  Chocolate), und rund 6 s, bis Android die Taster wieder annimmt.
- [x] U6 Jans Test ohne Kabel (30.12. 21:25–21:27, echte Songs, kurz angespielt): 22 Tritte, laut Jan kam alles an, Verzug 3–8 ms
  (einmal 42), kein Abriss. Danach weitere 9 min verbunden. Empfang −81 bis −92 dBm, also zeitweise an der Grenze.
- [ ] U7 Offen: ein ganzer Song bzw. ein Gig-Abend; Wiederverbinden mit Fassung 31 nach einem echten Abriss (kam im Test nicht vor).
- Merken: B und C zusammen 3 s halten schaltet laut Anleitung den Funk am Chocolate aus und ein.
- Wird der Funk auf der Bühne doch zu schwach: Pedal mit mehr Reichweite (AirTurn QUAD 500, 4 Taster, laut Händlern 60 m).
  Dann `FussFunk.istFussschalter` um den Namen erweitern und die Tasten im Pedal auf F1–F4 legen.

## Arbeitsliste V: Fassung 32, Logikfehler, einfacher, schöner (30.12., Jans Auftrag „lautlos aber perfekt“)

Jans Wünsche dazu, wörtlich: „Ich verpasse manchmal Tonart und Kapo zum nächsten Song“, „Auf die Buchstaben tippen beim
suchen geht manchmal gut und manchmal nicht“, „Beim Erstellung der Sets will ich immer wissen. Wie lang sie sind“, „keinen
schwarzen, gut gemeinten Hinweis“ beim Set-Erstellen, „Wenn der danach Song zu lang ist, ist er nicht erkennbar womöglich?“

- [x] V1 Eine Rechnung für „was kommt danach“ (`spiel/Folge.kt`): Leiste, Textseite, große Tafel und Mitspieler-Handy zeigen
  dasselbe, was `Buehne` dann startet. Beim letzten Song im Set steht schon der erste vom nächsten Set mit Kapo da.
- [x] V2 Große Tafel zwischen zwei Songs (`ui/Naechster.kt`): Titel, KAPO und TONART riesig, schwarz mit „aufsetzen/umsetzen,
  war 2/abnehmen“, wenn der Kapo wandert. Kommt schon beim Ausklingen. „Liste“ holt die Setliste.
- [x] V3 Danach-Titel in Leiste und Textseite über die volle Breite, Kapo·Tonart als Schild (gefüllt = Kapo wandert).
- [x] V4 Archiv öffnet mit Buchstabenfeld (6×5, jeder Buchstabe ein Feld). Eine Berührungsfläche: Ecken, Lücken und ein
  abrollender Finger treffen das nächste Feld (`feldTreffer`). Wischen zählt überall erst ab 20 dp, vorher ging der Tipp verloren.
- [x] V5 „Songs dazu“ und „Set bearbeiten“: Set-Länge immer oben, mit und ohne Pausen. Keine schwarzen Hinweise dort.
- [x] V6 Logikfehler: falscher Song nach Stopp und schnellem Tipp; Play am Set-Ende startete den letzten neu; Play beim Ausklingen
  startete den alten neu; gelöschtes Set im Lauf; letzter Tipp gilt gegen Folge-Set; freier Song wurde beim Tipp ins Set
  abgeschnitten; Pause lief auf „Nochmal spielen?“ ab; Umstellen und Haken-Zurücksetzen legen den neuen ersten bereit; alte
  Haken eines Folge-Sets vom Vortag; getretene Pause lief beim Öffnen einer Seite weiter.
- [x] V7 Daten: `bestand.json` mit Kopie `.davor` (wird geladen, wenn die Datei kaputt ist, mit Hinweis), Post vom Laptop ohne lange Sperre.
- [x] V8 Geprüft: 159 App- und 36 Werkstatt-Tests, 16 Abläufe, Fußschalter-Tasten, Buchstaben-Treffer und 500 Zufallstipps auf dem
  stummen Emulator. Zweiter Prüfer über den ganzen Unterschied: 10 Funde, alle behoben.
- [x] V9 Fassung 32 mit Jans Ja installiert (30.12. 23:21), Daten Byte für Byte gleich, „Bitte nicht stören“ aus, Bildschirme angesehen.
  Rückweg `.geraet/fassung31-2026-12-30.apk`. Am Gerät waren nur 4 statt 5 Songs zu sehen: Statuszeile (36 dp) im Emulator vergessen.
- [ ] V10 Offen am echten Gerät: E-Ink-Bild der Tafel, Fußschalter mit der neuen Oberfläche, Jans Urteil.
- Vorschlag, nicht gebaut: In „Set bearbeiten“ Stellen markieren, an denen der Kapo wandert und die Pause unter 30 s liegt.

## Arbeitsliste W: Fassung 33, schlanker (30.12. nachts)

Jan nach Fassung 32: „Der Kontrast der unteren Knöpfe am Rand im Player ist nicht gut“, „Statt danach würde auch ein Pfeil reichen. Prüfe
generell wo Symbole besser sein würden … Nicht so vollgepackt“, „Ich finde den Player Balken generell unübersichtlich und zu groß“,
„teilweise schlecht lesbar“, „Bitte technisch und optisch perfekt lösen“.

- [x] W1 Mudita-Höhe (752 px): wieder 5 Songs pro Seite, 4 Textzeilen oben, unten jetzt 5.
- [x] W2 Kein Grau auf Schwarz. Knöpfe, die gerade nichts tun können, sind weg; die Plätze der anderen bleiben.
- [x] W3 Zeichen statt Wörter: Pfeil statt DANACH, Haken und Uhr im Kopf, Ton-Ausgang und Fußschalter oben im Kopf, Undo, Knöpfe.
- [x] W4 Player-Leiste neu, 201 statt 255 px: Song mit Zeit, eine Zeile für den nächsten Griff, Knöpfe. „KAPO 0“ statt „OHNE KAPO“.
- [x] W5 Textseite: dieselbe Danach-Zeile (`DanachZeile` in `ui/Naechster.kt`). „Songs dazu“ zeigt 6 statt 5 Songs, Archiv 5 statt 4.
- [x] W6 Titel möglichst vollständig (Jan, 31.12.): Zu lange Titel rücken bis 21 % enger zusammen, gleich hoch, erst dann „…“
  (`PassenderTitel`, `ENGSTE`). An allen Songs gerechnet: 65 von 66 stehen überall ganz da.
- [x] W7 Kapo-Zeichen statt „KAPO“ beim nächsten Song (`Sym.KAPO`, `KapoKurz`), kurz „2 · Am“.
- [x] W8 Stopp heißt immer „anhalten und an den Anfang“, auch nach der Hälfte (Jan, 31.12.). Vorher galt der Song ab der Hälfte als
  gespielt und der nächste lag bereit. Den Haken bekommt er jetzt, sobald Jan danach einen anderen Song nimmt (`Gestoppt` in
  `spiel/Buehne.kt`); „Rückgängig“ nimmt ihn wieder weg. Früh gestoppt = Fehlstart, nie ein Haken.
- [x] W9 Aufgeräumt: Fußschalter-Seiten nicht mehr gequetscht, Song bearbeiten mit schwarzem Kopf wie alle Seiten, Gigs ohne doppelte
  Überschrift, leere Leiste mit einem Satz in der Mitte, kein schwarzer Hinweis mehr, wenn nichts bereitliegt.
- [x] W10 Mit Jans Ja installiert am 31.12. um 08:28 (`.geraet/fassung33-2026-12-31.apk`, Rückweg `fassung32-2026-12-30.apk`). `bestand.json` und Fußschalter-Belegung gleich, „Bitte nicht stören“ aus, Hauptbildschirm per Foto am Gerät angesehen. Die übrigen Seiten, der echte Chocolate und ein ganzer Gig mit Fassung 33 sind noch nicht am Gerät geprüft.

## Arbeitsliste X: Chocolate frei belegbar, kurz und lang (geplant 31.12., noch nichts gebaut)

Jan: „Das alles soll highly customisable werden. Also die Treter meine ich. Gerne auch long und shortpress.“ Entwurf:
`entwuerfe/fussschalter/bilder/` (`node entwurf.js` baut die Seiten neu). Reihenfolge einhalten: X1 entscheidet, wie X3 gebaut wird.

**Neuer Vorschlag 2.1.2027 nachmittags: vier Taster, vier Wörter, ganz ohne langen Druck.** Jan: „Überlege mal wie wir die Fußschalter clever
belegen könnten bitte. Auch wenn langer druck nicht geht“. Bild `.geraet/vorschlag-fussschalter-vier-woerter-2027-01-02.png`. Seine Wahl ist offen,
nichts gebaut. Ersetzt die Grundbelegung unten, frei belegbar bleibt alles. X1 (kurz/lang messen) ist dafür nicht mehr nötig, langer Druck wäre nur
Zugabe (z. B. Band weg). X2 (Gruppenwechsel absichern) bleibt Pflicht vor dem ersten Gig damit.

| Taster | Song läuft | Zwischen den Songs |
|---|---|---|
| A Stimmung | danach kommt die Stimmungsliste (Z24), nochmal = doch nicht | ihr erster offener Song liegt bereit, nochmal = zurück ins Set |
| B Anderer | danach kommt ein anderer Song, nochmal = noch einen weiter | ein anderer Song liegt bereit |
| C Los | tut nichts | startet sofort |
| D Halt | Song blendet aus, liegt wieder am Anfang (wie `Tat.STOPP`) | Countdown bleibt stehen, Tafel bleibt (`pauseWartet` an, nicht umschalten) |

- Reihenfolge: Ein Fehltritt auf den Nachbarn darf beim Singen nie den Song abbrechen. Von den 24 Reihenfolgen erfüllen das nur vier, alle mit Halt
  außen und Los daneben, weil Los beim Spielen nichts tut. Steht der Chocolate auf der anderen Seite: spiegeln.
- Abläufe: redet noch = Halt · Fehlstart = Halt, Los · passt nicht = Anderer, Los · Saal will tanzen = Stimmung · sofort wechseln = Stimmung oder Anderer,
  dann Halt, Los · Song abkürzen und weiter = Halt, Anderer, Los (nach Halt liegt derselbe Song wieder da, Jans Regel vom 31.12.).
- Abweichung von Jans Idee, ihm sagen: Er wollte „noch mal drücken“ = die Liste spielt. Hier startet immer Los, und der zweite Tritt auf Stimmung führt
  zurück ins Set. Sonst gäbe es am Fuß keinen Rückweg, und ein Doppeltritt würde einen Song starten.
- Belege aus beiden Gigs (Protokoll und gesicherte Setlisten): 19 Starts von selbst, 9 davon abgebrochen oder neu gestartet (Z26), dafür ist Halt da.
  13-mal nahm er im selben Set einen anderen Song als den, der dran war, 10-mal lag der höchstens zwei Plätze weiter, dafür ist Anderer da. Blättern (heute
  C und D) braucht er kaum: Bei 27 von 28 Songs mit Text läuft der Text von selbst, nur Country Roads hat keine Zeiten, dort die Lautstärketasten.
- Heute steht Play/Pause auf A: Ein Fehltritt hält dort den laufenden Song an. Los darf darum nur starten.
- Beim Bauen: neue `Tat` ans Ende anhängen (LOS, HALT, ANDERER, mit Z24 STIMMUNG). „Anderer“ nimmt den nächsten offenen nach dem, der gerade als „→“
  dasteht, aus der Quelle, die dran ist (Set oder Liste). Der übersprungene Song darf erst wiederkommen, wenn sonst nichts offen ist: `kommtNach` nimmt
  sonst wieder den ersten offenen von oben, und er käme gleich danach noch einmal (so war es an Silvester mit Landslide). In der Pause bleiben nach einer
  neuen Wahl mindestens 10 s wie beim Antippen (`NEU_GEWAEHLT_SEK`). Jans Datei `fussbelegung.txt` nur mit seinem Ja umstellen.

**Was feststeht (Recherche 31.12.)**
- In der Betriebsart „Custom Keyboard“ kennt der Chocolate Plus pro Taster genau eine Taste. Eigenes kurz/lang hat er nur in den
  MIDI-Betriebsarten, und MIDI kommt am Mudita nie an (U). TrikTrak muss kurz und lang also selbst aus „Taste runter“ und „Taste
  hoch“ erkennen. Quelle: github.com/jonpikereally/ChocoEdit, PROTOCOL.md.
- Ob er die Taste beim Halten wirklich unten lässt, steht nirgends. TrikTrak hat bisher nur „runter“ mitgeschrieben.
- Zwei Taster zusammen haben eigene Aufgaben: A+B und C+D wechseln die Tastengruppe (sechs Gruppen), B+C 3 s schaltet den Funk ab,
  A+D 5 s setzt zurück. Kombinationen kommen darum nicht in die Belegung.
- Risiko, das heute schon besteht: Nur Gruppe 1 schickt F1–F4. Tritt Jan auf der Bühne aus Versehen A+B, schickt der Chocolate
  womöglich andere Tasten, und alle vier Taster wirken tot. X2 schließt das.

**Regeln, nach denen gebaut wird**
1. Hat ein Taster nur eine kurze Aufgabe, wirkt er sofort beim Auftreten, wie heute. Nur wo auch „lang“ belegt ist, wartet „kurz“ aufs Loslassen.
2. „Lang“ wirkt in dem Moment, in dem die Zeit um ist, nicht erst beim Loslassen. So merkt Jan am Fuß, wann er loslassen kann.
3. Ein Tritt löst höchstens eine Sache aus. Reißt der Funk mitten im Halten ab, passiert nichts.
4. Alte Belegung bleibt: Die Datei `fussbelegung.txt` behält `A=PLAY`, dazu kommen `A.lang=…` und `lang=600`. Fassung 33 liest sie weiter.
5. Eingestellt wird nur am Mudita. Solange die Seite offen ist, löst kein Tritt etwas aus, das Feld wird schwarz.

**Grundbelegung (Vorschlag)**

| Taster | kurz | lang |
|---|---|---|
| A | Play / Pause | frei, damit Play sofort reagiert |
| B | Stopp, zurück zum Anfang | Fertig, nächster Song liegt bereit |
| C | Zurück | Band weg / wieder da |
| D | Weiter | Nächsten Griff groß zeigen |

**Auswahl in vier Gruppen** (fett = neu)
- Spielen: Play / Pause, Stopp, **Fertig, nächster Song** (blendet aus, Haken, nächster bereit), Von vorn, Pause anhalten, Frei
- Anzeige: Weiter, Zurück, **Nächsten Griff groß zeigen** (Tafel mit Kapo und Tonart, 5 s, auch mitten im Song), **Text / Setliste**
- Band: Band weg / wieder da, **Click weg / wieder da**
- Teile: Teil im Kreis, Teil einmal mehr, Zum letzten Refrain, Zum Schluss (nur Songs mit Teilen aus Studio One)

„Weiter“ und „Zurück“ blättern beim Spielen im Text. Zwischen den Songs wählen sie den nächsten oder vorigen Song, statt nur die Seite
umzublättern: Dann kommt Jan ohne Hand zum richtigen Song. Vorher fragen, das ändert heutiges Verhalten.

**Schritte**
- [ ] X1 Messen, mit Jan, etwa 3 Minuten, nichts installieren: `adb shell getevent -lt` am Mudita. Je Taster zehnmal normal treten, dann
  dreimal 2 s halten, am Platz, wo er beim Gig steht. Fertig, wenn für jeden Taster die Zeit zwischen runter und hoch bekannt ist.
  - Taste bleibt unten: kurz/lang wie geplant. „Lang“ muss mindestens doppelt so lang sein wie der längste kurze Tritt (Start 0,6 s).
  - Runter und hoch kommen sofort: kein Halten möglich. Dann „doppelt treten“ statt „lang“ (zwei Tritte in 0,4 s), gleiche Seite, gleiche
    Belegung. „Kurz“ wartet dann 0,4 s, aber nur bei Tastern mit zweiter Aufgabe.
  - Hoch kommt bei schwachem Funk deutlich verspätet: „Lang“ auf 1 s, und auf „lang“ nur Aufgaben, die nichts kaputt machen.
- [ ] X2 Schutz gegen Gruppenwechsel, mit Jan und USB-Kabel am Laptop: in der Midi Suite alle sechs Gruppen auf F1–F4. Vorher die
  jetzige Einstellung sichern. Fertig, wenn nach A+B und nach C+D alle vier Taster weiter ankommen. Der Schutz hilft auch ohne kurz/lang.
- [ ] X3 Erkennung als eigene, reine Klasse (runter/hoch/Uhrzeit rein, kurz/lang raus), dazu `ACTION_UP` in `MainActivity`. Unit-Tests:
  kurz, lang, genau an der Grenze, Prellen, Dauer-Wiederholung von Android, zwei Taster gleichzeitig, hoch fehlt (Abriss), hoch ohne
  runter, Belegung ohne „lang“ wirkt sofort. Die Sperre von 250 ms muss bei „doppelt“ weg.
- [ ] X4 Neue Aufgaben: Fertig + nächster Song, Nächster Griff, Text / Setliste, Click weg. Jede mit einem Ablauf auf dem stummen Emulator.
- [ ] X5 Seite „Fußschalter“ nach dem Entwurf: vier Taster, zwei Spalten, darunter die Zeit für „lang“. Alte Belegungen einlesen testen.
- [ ] X6 Rückmeldung beim Spielen: Aufgaben, die man nicht sofort sieht (Band weg, Kreis, Pause anhalten), stehen wie heute in der
  Pfeil-Zeile. Kein schwarzer Hinweis über Text oder Liste.
- [ ] X7 Abnahme mit Jan am Mikroständer: je Taster zehnmal kurz und zehnmal lang, 80 von 80 richtig, im Protokoll gezählt. Danach ein
  ganzes Set nur mit dem Fuß. Erst dann gilt es als gig-fest. Rückweg: Fassung 33.

**Bewusst nicht dabei:** Taster-Kombinationen (siehe oben), eine zweite Ebene über die Gruppen (auf der Bühne sieht Jan nicht, in welcher er
ist), eigene Belegung pro Gig oder Set (erst, wenn ihm mit acht Plätzen etwas fehlt).

## Arbeitsliste Y: Fassung 34, gespielte Songs bleiben am Platz (31.12. abends, Jans „Major-Problem“)

Jan nach dem Spielen am 31.12.: Songs aus dem Archiv „sind auf einmal weg“, sie lagen im Bereich „Heute gespielt“. „Ich will einfach nur,
dass gespielte Songs ausgegraut werden. Ich brauche auch kein Kindermädchen.“ Dazu: Beim neuen Gig waren Songs schon grau oder weg.

**Ursache (am Tagesbuch und Protokoll vom 31.12. belegt):** Spontan gespielte Songs galten für den ganzen Tag, nicht für den Gig. Mittags
probte Jan in „El Circo“, nachmittags legte er „Eriksson“ an, dort waren die Songs der Probe schon verbraucht. Außerdem blieb nach dem
Anlegen das alte Set aktiv, das Archiv zeigte also weiter dessen graue Songs.

- [x] Y1 Archiv: alle Songs A–Z, jeder immer an seinem Platz. Gespielt = grau mit Haken. Bereich und Feld „Gespielt“ sind weg, „Alle“ zählt alle.
- [x] Y2 Tipp auf einen gespielten Song lädt ihn sofort (Archiv, Setliste, Wischen). Läuft einer, kommt er danach. Keine Rückfrage. Er behält
  seinen Haken, danach geht es mit dem ersten offenen Song weiter.
- [x] Y3 Spontan gespielte Songs gelten nur in ihrem Gig (`spiel/Tagesbuch.kt`, neue Zeile „spontan“, ältere Fassungen überlesen sie).
- [x] Y4 Neuer oder kopierter Gig ohne Datum oder von heute: sein erstes Set ist gleich aktiv (`Buehne.neuerGig`), nicht während etwas läuft.
- [x] Y5 Unit-Tests und der ganze Ablauf auf dem stummen Emulator mit erfundenen Songs: Probe spielen, neuer Gig, Archiv frei, Neustart.
- [x] Y6 Am 31.12. um 18:11 mit Jans Ja installiert, 67 Songs und 4 Gigs gleich. Rückweg Fassung 33.
- [x] Y7 Jan spielt damit. (Silvester-Gig, siehe Arbeitsliste Z.)

## Arbeitsliste Z: Fassung 35 bis 40, Bühne neu gedacht (1.1.2027, nach dem Silvester-Gig)

Jan: „mein giig war grauenhaft. songs nicht mehr gefunden. spontane songwechsel sind durch komische applogik kompliziert. und kein
speicherplatz auf n mudita.“ Dazu: „songsuch ist auch fummelig. es existiert viel logikballast“, „die app macht keinen spass“, „filtir
sind toll um playlists zu erstelln. aaber sie sollen wieder zurückgestellt werden nach exit“, „songs müssen während des spielens leicht
hinzugefügt werden könne und entfernt genauso einfach. landslide kam immer wieder, obwohl ich den song gar nicht mehr im set habsen
wollte. automatik ist also in ordnung“. Auftrag: „Ich erwarte nichts anderes als die perfekte Backing-Track-App.“

**Was das Protokoll vom Gig zeigt (53 Starts, 23:28 bis 3:06):** In 29 von 53 Fällen nahm Jan einen anderen Song als den
vorgeschlagenen. Ein abgebrochener Song blieb offen und kam deshalb nach jedem Song wieder (Landslide zweimal angefangen, 26 s und 14 s).
Den laufenden und den nächsten Song konnte man nirgends aus dem Set nehmen. Neuen Song antippen, Stopp, Play: Es startete wieder der alte.

**Regeln der neuen Fassung**
- Antippen = kommt als Nächstes. „Jetzt“ in der Leiste wechselt sofort, mit kurzem Ausblenden, und nur, wenn der neue Song geöffnet ist.
- **Was angefangen war, war dran:** Nimmt Jan einen anderen Song, bekommt der angefangene seinen Haken (ab 10 s, davor Fehlstart). Ein
  Tipp holt ihn zurück. Übersprungene Songs bleiben offen. Ab der Hälfte der Länge zählt er als gespielt (ein Archiv-Song steht dann im
  Set), davor nur als angespielt: Solche sind nach einer Stunde ohne Musik wieder offen, denn Jan probt oft am Nachmittag im selben Gig.
- Zweiter Tipp auf den gewählten Song nimmt die Wahl zurück, aber erst ab 1,5 s (davor ist es ein Doppeltipp).
- In der Pause etwas anderes gewählt: Es bleiben mindestens 10 s, um den Kapo umzusetzen.
- „−“ nimmt einen Song aus dem Set, auch den laufenden und den nächsten, ohne Rückfrage. Er steht bis zum nächsten Songstart
  durchgestrichen da, „+“ holt ihn zurück. „+“ im Archiv holt einen Song ins Set, gleich hinter den laufenden.
- Ein Archiv-Song, der gespielt wurde, steht danach im Set. Ein Fehltipp hinterlässt nichts.
- Grau heißt nur noch: gespielt. Automatisch weiter und die Pausen bleiben, wie sie sind.

- [x] Z1 Ablauf in `spiel/Buehne.kt`: angefangen = war dran, Stopp legt den gewählten Song bereit, `jetzt()`, „−“ und „+“ mit Zurückholen.
  Weg: Rückgängig mit 8-s-Frist, „ans Ende“, zweierlei Ausblenden.
- [x] Z2 Setliste und Archiv mit derselben Zeile: links der Titel (Tipp = als Nächstes), rechts ein festes Feld „−“ oder „+“. Kein Wischen.
- [x] Z3 Archiv öffnet mit dem Buchstabenfeld (A–Z groß, Titel oder Künstler), danach nur die Songs mit diesem Buchstaben. Filter gab es in
  Fassung 35 nur noch in „Songs dazu“. Das war falsch gedacht, seit Fassung 36 sind sie wieder im Archiv (Z10).
- [x] Z4 Leiste und Textseite: vier feste Plätze (Text/Liste · Play · Stopp · Jetzt). Das Zwischenbild hat „Liste“ und „−“.
- [x] Z5 Ausfälle: Android darf TrikTrak nicht mit seinem Dateidienst beenden, ein Lesefehler mitten im Song ist kein Songende, Dateien
  öffnen im Hintergrund, Speichern meldet Fehler, Gig-Check auf fehlende Dateien und vollen Speicher.
- [x] Z6 Unit-Tests, Silvester-Gig auf dem stummen Emulator nachgespielt, Gegenprüfung durch frische Augen. Werkzeug dafür:
  `app/src/androidTest/…/Nachspiel.kt`, nur für den Emulator: `adb shell am instrument -w -e was ablaeufe|gig|sturm
  show.jangregersen.buehne.test/show.jangregersen.buehne.Nachspiel` (`gig` liest den Abend aus `files/nachspiel.txt`, `sturm` tippt wild,
  Wiederholung mit `-e saat N`). Ergebnis 1.1.: 51 Starts ohne Fehler, kein abgebrochener Song kam wieder. Dabei gefunden und behoben:
  Haken landete im alten Gig, wenn der neue mit demselben Song beginnt; „Jetzt“ direkt nach dem Antippen konnte ins Leere gehen.
- [x] Z7 Speicher auf dem Mudita: 0,3 → 4,1 GB frei. Aussortierte Backing-Tracks und Tamplin auf die Karte, gehörte Podcasts gelöscht,
  automatische Downloads aus.
- [x] Z8 Installieren (Jans Auftrag vom 1.1.: „ich habe es angeschlossen, du kannst loslegen“), Daten vorher und nachher gleich. Rückweg
  `.geraet/fassung34-2026-12-31.apk`. Fassung 36 seit 14:44 drauf (Jans Ja).
- [x] Z9 Jan spielt damit (erster Gig am 1.1. abends, mit Fassung 38). Sein Urteil: „passt.“ Ein Tonabbruch mitten im Song durch Androids
  Hörschutz (Z21), und er übersah manchmal, dass es von selbst weitergeht (Z22).
- [x] Z10 Fassung 36: **Filter zurück im Archiv, Jans Wahl A** („möglichst dezent … gerne auch mit Symbolen“). Trichter neben „Alle“, dann
  eine schmale Zeile über der Liste: Trichter, Kapo, drei Noten für langsam, mittel, schnell. Ein Filter gilt nur, solange die Zeile zu
  sehen ist: zurück zu den Buchstaben, ein gewählter Song, der Reiter „Set“ oder neu geöffnet = aus. Ein Tipp auf den schwarzen Trichter
  oder das Kapo-Zeichen setzt alles zurück. Variante B war Jan zu groß. Die Taste am Gerät geht überall denselben Weg wie der Pfeil
  oben links (`Navi.taste()`). Dazu: letzter Soundcheck-Song wäre abends übersprungen worden, Play-Tipp im Moment des Selbststarts,
  Stopp + „−“, pausierter Song + anderer angetippt, fehlende Musikdatei (der nächste Song kommt).
- [x] Z11 Werkstatt: „Abgleichen“ einmal ganz gegen den Emulator durchgespielt (falsches adb, Kopie der Daten, 35 Prüfungen). Gefunden und
  behoben: Kamen in derselben Sendung neue Songs dazu, ging die Meldung verloren, dass am Mudita etwas anders ist. `installDist` am
  1.1. 15:13, Rückweg `.geraet/werkstatt-vor-2027-01-01.jar`. Die 5-Minuten-Sicherung legte vom 25.12. bis 1.1. bei jedem Lauf eine Datei
  an, auch ohne Änderung, und die 60 reichten nur noch fünf Stunden zurück (eine von Claude von Hand benannte Datei stand beim
  Sortieren oben). Repariert; sie behält jetzt die neuesten 60 und den letzten Stand jedes Tages.
- [x] Z12 **„dass da Songs manchmal verschwunden sind“, untersucht:** 234 gespeicherte Stände vom 13.11. bis 1.1. nacheinander verglichen.
  Kein Song und kein Gig ging je von selbst verloren. Vier Songs hatte Jan am 14.11. gelöscht (C3), das Neu-Einlesen holte sie am
  3.12. zurück, am 4.12. wurden sie mit den Testsongs wieder entfernt. Am 4.12. wurden außerdem viele Songs umbenannt und stehen seitdem
  unter einem anderen Buchstaben. Musikordner am Laptop und Archiv: 68 zu 68, keiner fehlt. 16 ältere fertige Tracks (Dezember 2024) lagen
  nie in diesem Ordner und waren deshalb nie in TrikTrak. Bis Fassung 34 waren eingeplante Songs im Archiv grau und leicht zu übersehen.
- [x] Z13 **Fassung 37, Schutz** (Jan: „dass da nichts verschwinden kann auf mysteriöse Art und Weise“):
  - Löschen geht nur noch über `Ablage.loeschen` (die drei Knöpfe bei Gig, Set und Song). Alles andere läuft über `aendern`: Fehlt danach
    etwas, kommt es sofort zurück und steht als FEHLER in `files/geloescht.txt`.
  - „Zuletzt gelöscht · N“ unten in der Gig-Liste, nur wenn es etwas gibt. Ein Tipp holt Gig, Set oder Song an den alten Platz zurück,
    30 Tage lang (`daten/Papierkorb.kt`, `files/papierkorb.json`). Was inzwischen neu gebaut ist, geht vor.
  - Die Frage vor dem Löschen nennt den Namen groß im Titel. Im Emulator traf schnelles Tippen auf dieselbe Stelle immer den nächsten
    Gig, weil die Liste nachrückt.
  - `files/geloescht.txt`: was wann wodurch verschwand, auch jeder aus einem Set genommene Song. `files/sicherung/`: letzter Stand
    jedes Tages, 30 Tage, springt ein, wenn `bestand.json` und `.davor` unlesbar sind.
  - Geprüft: 36.000 zufällige Bedienschritte im Unit-Test, auf dem Emulator Gigs, Sets und Song gelöscht (auch mit Doppeltipps) und
    zurückgeholt, danach gleich wie am Anfang; beide Dateien zerstört, die Tageskopie sprang ein.
  - Dabei vom Tipp-Sturm gefunden und behoben (selten und harmlos): In Gig A einen Song mit „−“ herausgenommen,
    dann Gig B mit demselben Song gewählt: Dort galt er auch als heraus, ein Stopp-Tipp legte den nächsten bereit.
- [x] Z14 Fassung 37 am 1.1. um 15:46 installiert (Jan: „Jetzt bitte“), Daten Byte für Byte gleich, „Bitte nicht stören“ aus. APK `.geraet/fassung37-2027-01-01.apk`, Rückweg `.geraet/fassung36-2027-01-01.apk`.
- [x] Z15 Wischgesten (Jan: „Käme das für uns in Frage?“): Empfehlung NEIN für seitliches Wischen auf Zeilen. Stage Traxx 4 braucht es, weil
  die Zeilen dort keine Knöpfe haben, und verlangt danach noch einen zweiten Tipp; die Anleitung warnt vor versehentlichem Auslösen
  auf der Bühne. Auf E-Ink folgt die Zeile dem Finger nicht. Hoch/runter = blättern bleibt. Bis Fassung 34 gab es Wischen (rechts = als
  Nächstes, links = ans Ende); will Jan es zurück, dann nur zusätzlich zu den Knöpfen.
- [x] Z16 Navigation einfacher, Vorschläge 1–3: aufgegangen in Z23, gebaut am 2.1.
- [ ] Z16b **Song aus einem anderen Set herüberholen, mit einem Tipp.** Jans Wunsch vom 1.1. („ich konnte den dann nicht für das Set auswählen,
  wo ich es reinmachen wollte“), Fassung 41 löst ihn NICHT. Nur mit Jans Ja bauen.
  - Am 2.1. nachmittags auf dem stummen Test-Handy nachgestellt: Bei einem Song aus Set 4 steht ein schwarzes „−“, genau wie bei den eigenen.
    In „Songs dazu“ nimmt der erste Tipp ihn nur aus Set 4, erst der zweite legt ihn in Set 1. Im Archiv auf dem Hauptbildschirm geht es gar
    nicht: „+“ macht das „−“ rückgängig, er springt zurück in Set 4 (`insSet`, `wiederRein`).
  - Vorschlag (Bild `.geraet/vorschlag-herueberholen-2027-01-02.png`): eine Regel für beide Seiten. „+“ = in das Set, das gerade dran ist, egal wo
    der Song liegt. „−“ nur bei Songs aus diesem Set. Nochmal tippen bringt ihn an seinen alten Platz im alten Set. Gespielte ohne Zeichen, wie heute.
  - Vorgeschichte, ihm dazusagen: Am 18.12. war „Umziehen“ schon einmal gebaut, Jan am selben Tag „finde ich kompliziert“, seitdem war es gesperrt
    (Q1, „Nichts zieht zwischen Sets um“). Genau an dieser Sperre hing er am 1.1. Unterschied jetzt: Es zieht nur um, wenn er auf „+“ tippt. Der
    Tipp auf den Titel bleibt „kommt als Nächstes“ und lässt jedes Set, wie es ist.
  - Verworfen: der erste Entwurf, ihn über die Song-Karte in ein anderes Set zu schieben. Falsche Richtung (Jan will holen, nicht wegschieben).
  - Beim Bauen: `dazu()` verweigert heute Songs, die schon im Gig sind (`schonImGig`). Die neue Funktion gehört in
    `PapierkorbTest.nichtsVerschwindetOhneLoeschen`, der Ablauf in `Nachspiel.kt`.
- [ ] Z17 Aus der Gegenprüfung, nach dem Gig: „Danach“ zeigt den laufenden Gast-Song selbst (Folge.kt) · `insSet` beachtet das übergebene
  Set nicht · **„−“ und gleich „+“ verliert die Wahl (nachgestellt 2.1.)** · gelöschter laufender Song · **letzter offener Song entfernt, während er
  nur bereitliegt (nachgestellt 2.1.): Die Leiste sagt „Alle Songs gespielt“, es gibt kein Play mehr, und Set 2 liegt nicht bereit** (`setFertig` in
  `nachruecken()`) · **„Jetzt“ ohne Wirkung, wenn nichts folgt (nachgestellt 2.1.): Song läuft, „Frei spielen“ antippen, der Knopf erscheint und
  tut nichts** (`Zustand.gewaehlt` ist auch bei `OHNE_SET` wahr) · Vermutung: Speichern unter der Sperre bremst (sichtbar
  mit `adb logcat -s Mischpult`, „Tonausgabe lief leer“).
- [ ] Z18 Vorschläge an Jan: C6 ist jetzt leicht zu lösen (beim Neu-Einlesen Dateien auslassen, deren Song im Papierkorb liegt; FALSCH, siehe Z25) · es gibt
  seit Fassung 24 keinen Knopf mehr, um den Musikordner freizugeben · Songs, die Jan nachmittags nur anspielt, sind abends wieder offen
  (gelöst am 1.1., `soundcheckVorbei`), ganz gespielte bleiben bis zum nächsten Tag grau.
- [x] Z19 **Fassung 38, große Tafel nur nach einem Songende** (Jan vor dem Neujahrsgig: „das ist sehr störend … eigentlich nur dazu gedacht, …
  wenn ein Song endet und der neue Song bereitgelegt wird“). Nachgestellt in Fassung 37: Sie kam auch beim zweiten Tipp auf den Song, der
  bereitliegt, und nach jeder Wahl im Archiv, und die Zurück-Taste tat dort nichts. Jetzt gilt eine Regel (`HauptZustand.tafelGilt`,
  `Zustand.vonSelbst`): Sie kommt nur, wenn ein Song von selbst zu Ende geht, auch vor einem Halt durch „Stopp“. Eigene Wahl, „Liste“ und
  die Zurück-Taste schließen sie bis zum nächsten Songende. Ohne Set steht sie weiter immer da, dort gibt es keine Liste.
- [x] Z20 Pause in der Setliste wieder antippbar (Jan: „das wäre cool, wenn ich auf die 30 Sekunden … drücken könnte“, Optik „sehr schön …
  gar nichts verändern“). Ein Tipp = nächste Stufe. Ich hatte das mit Fassung 35 ohne Absprache entfernt, weil nach dem Gig am 4.12. zehn
  Pausen verstellt waren. Deshalb reicht die Tippfläche nur bis zur halben Höhe der Zeile (76 × 34 dp, gemessen), der Titel wählt den Song.
  Geprüft auf dem stummen Emulator: 224 + 47 + 24 Unit-Tests, alle Abläufe (neu: „Große Tafel nur nach einem Songende“), zwei Tipp-Stürme, je 0
  Fehler, dazu alle Wege von Hand mit Fotos. Installiert am 1.1. um 16:17 (Jan: „Ja, bitte jetzt aufspielen“), Daten gleich. Am Mudita nur Start und
  Hauptbildschirm angesehen, Tafel und Pausen-Tipp dort nicht. APK `.geraet/fassung38-2027-01-01.apk`.
- [x] Z21 **Androids Hörschutz nie mehr mitten im Song** (Jan nach dem Neujahrsgig: „android hat gefragt ob ich sicher bin die
  lautstärke so laut zu machen … das darf nicht passieren“). Am 1.1. um 18:56:35, 2:49 min im Song, drehte Android auf Stufe 2 von 15.
  Nachgelesen im Android des Mudita (`services.jar`): Jede Minute Musik über der Schwelle an USB, Kabel oder Bluetooth zählt, egal aus
  welcher App, nach 20 Stunden sperrt es. Nach dem OK beginnt der Zähler bei 1. Damit ist B24 überholt, dort hatte TrikTrak nur den Hinweis.
  - **Fassung 39** (2.1. um 00:38 installiert, Jan: „Ja, aufspielen“, Daten gleich, Recht `WRITE_SECURE_SETTINGS` gegeben) wollte den Zähler bei
    jedem Öffnen zurückstellen. **Der Mudita lehnt das ab:** Den Ton-Dienst neu einlesen lassen dürfen nur Systemprogramme
    (`reloadAudioSettings` → SecurityException MANAGE_ROLE_HOLDERS). Im Emulator war das nicht zu sehen.
  - Darum am 2.1. gegen 00:45 vom Laptop aus zurückgestellt, seitdem zählt er wieder ab null. Das geht nur mit diesem MuditaOS
    (`…/20261116`) so: `settings put secure unsafe_volume_music_active_ms 2; service call audio 48`. 2 statt 1, sonst hält TrikTrak die Zahl für
    seine eigene. Der Dienst liest dabei auch alle gespeicherten Lautstärken neu ein: Klingeln über Bluetooth sprang von 9 auf 2
    (zurückgestellt), also vorher und nachher `dumpsys audio` vergleichen.
  - **Fassung 40:** Beim Hochfahren liest der Dienst den Zähler aus den Einstellungen, und dort darf TrikTrak lesen und schreiben. Es merkt sich
    Androids Zahl (`files/hoerschutz.txt`) und stellt sie beim Öffnen, Verlassen und Ausschalten auf Anfang. Jeder Neustart des Mudita setzt
    die 20 Stunden damit zurück. Ab 12 gezählten Stunden steht beim Öffnen im Problem-Feld „Schalte den Mudita vor dem nächsten Gig einmal aus
    und wieder ein …“, höchstens einmal pro Stunde, nie während der Show, ein Tipp nimmt es weg. Kommt TrikTrak nicht an den Zähler (z. B. nach
    einem MuditaOS-Update), steht dort „Steck den Mudita … an den Laptop und sag Claude Bescheid“. Die Karte auf der Gig-Seite aus 39 ist weg.
  - Geprüft mit 40 auf dem stummen Emulator (Android 15, dort arbeitet der Zähler genauso): 230 + 47 + 24 Unit-Tests, alle Abläufe und ein
    Tipp-Sturm (401), je 0 Fehler. Ausschalten mit offenem TrikTrak: danach Zähler 1, keine Meldung mehr. Meldung mit und ohne Recht, bei
    5,5 Stunden keine, Tipp und Play nehmen sie weg, Fotos angesehen. Installiert am 2.1. um 01:21 (Jan: „dann spielen wir
    jetzt mal die neue Fassung erst mal drauf“), Daten gleich. **Neustart am Mudita um 01:23: danach Zähler 1, Sperre INACTIVE, Daten gleich.**
    Beim Neustart stellt Android das Kabel auf Stufe 2 und Bluetooth auf 10 (vorher je 15). TrikTrak stellt beim Öffnen und 1,5 s nach dem
    Einstecken wieder auf voll, das habe ich nur im Code gelesen. **Noch nicht gehört: ein Song über das Kabel nach einem Neustart.**
    Jan kennt den Neustart und bleibt dabei. Den Mudita leiser stellen und am Pult ausgleichen „kommt nicht in Frage“.
  - Denkbare Ergänzung, nur mit Jans Ja: Die Sicherung am Laptop (läuft alle 5 min, wenn der Mudita dranhängt) stellt den Zähler gleich mit zurück.
  - Nicht geklärt: In zwei von fünf Stürmen stand die Oberfläche einmal 1,9 und 2,8 s, in den drei danach höchstens 0,1 bis 0,4 s (39 und 40
    gleich). Das Nachspiel nennt jetzt den Griff dazu. In den drei Läufen war es das Öffnen der App, kein Griff beim Spielen.
  - Verworfen: andere Ton-Art (`USAGE_ASSISTANT`) würde nicht gezählt, läuft aber über einen Ausgang, der am Mudita Aussetzer hat. Nicht
    ausprobiert: ein USB-Adapter ohne Mikrofon-Eingang. Gezählt werden nur Kabel, Bluetooth und USB-Headsets, der jetzige gilt als Headset.
- [x] Z22 **Fassung 39, Countdown zur großen Tafel** (Jan: „gut sichtbar bis zum nächsten song. weil manchmal fällt mir nicht auf wenn dder song auf auto
  weiter läuft“). Solange die Tafel steht und es von selbst weitergeht, gehört der Platz über den Knöpfen nur der Zeit: „startet von
  selbst in 0:26“, Ziffern 95 px hoch. Titel, Kapo und Tonart stehen schon auf der Tafel, sie bleiben so groß wie vorher. Hält es an, steht
  dort keine Zahl. Die Leiste unter der Liste ist unverändert. Geprüft auf dem stummen Emulator: 228 + 47 + 24 Unit-Tests, alle Abläufe, zwei
  Tipp-Stürme (391, 392), je 0 Fehler, dazu Fotos. Seit 2.1. um 00:38 auf dem Mudita, dort habe ich nur den Hauptbildschirm angesehen.
- [x] Z23 **Navigation: ein Druck, und du bist auf der Setliste** (Jans Ja am 2.1. nachts: „Ja, bauen“, mit nur einem Archiv. Installiert am 2.1. um 11:10, Jan: „Alles“). Jan: „der hardwareseitige Zurück-Button … hat jetzt
  teilweise keine Funktion mehr … als ich dich beauftragt habe, möglichst effizient zu sein, da hatte ich was anderes gemeint … Möglichst wenige
  Klicks sind wichtig. Aber trotzdem eine wirklich gute Übersicht, eine vernünftige Logik dahinter und etwas Einheitliches.“
  - Im Emulator auf 17 Bildschirmen gedrückt: Tot ist die Taste nur auf der Setliste (mit und ohne laufenden Song) und auf der Seite „Ohne Set“.
    Das kam mit Fassung 37 (`Navi.taste`), damit ein Druck zu viel nicht bei den Gigs landet. Sonst geht sie überall eine Seite zurück.
  - Dazu uneinheitlich: Ein Set wählt man an drei Stellen (Set-Klappe, Gig-Seite, Gig-Liste). „Alle Gigs“ öffnet nur den einen Gig. Nach einer Wahl
    im Archiv kommt beim Singen der Text von selbst zurück, nach einer Wahl in der Setliste nicht.
  - Im ersten Entwurf ging die Taste Seite für Seite zurück. Jans Einwand (2.1., per Sprache): „wenn ich jetzt zum Anfang gehen will, dann muss
    ich ja mehrere Male, ähm, und das ist nur ein Beispiel, dann muss ich ja mehrere Male klicken.“ Im Emulator gezählt: heute bis zu fünfmal
    (Gig umbenennen: Tastatur, Eingabe, Gig-Menü, Gig-Seite, Gig-Liste).
  - Vorschlag: Die Setliste ist der Anfang, **ein Druck auf die Taste führt von jeder Seite sofort dorthin.** Auf der Setliste selbst wechselt sie
    hin und her: läuft ein Song mit Text, zum Text, sonst zur Übersicht. Die Übersicht liegt
    an der Stelle der Set-Klappe und hat zwei Spalten: links die Gigs, rechts die Sets des angetippten Gigs und „Ohne Set“, darunter Bearbeiten,
    Neuer Gig und Fußschalter. Ein Tipp auf einen Gig zeigt nur seine Sets, gewechselt wird erst mit dem Tipp auf ein Set. Gig-Liste und Gig-Seite fallen als Wahlseiten weg, Ändern geht über „…“. Alle Nebenseiten bekommen oben links denselben Knopf
    (Vorschlag 1 vom 1.1.), er geht genau eine Seite zurück und sagt, wohin. Ein Doppeldruck darf nur einmal zählen, weil das E-Ink nachhinkt.
  - Viele Gigs (Jan: „Und wenn ich mehr Gigs habe, muss ich dann nach unten scrollen oder wie?“): Untereinander passten neben vier Sets nur zwei
    weitere Zeilen, darum die zwei Spalten. Sechs Gigs und fünf Sets passen ohne Blättern, danach wischt man wie in der Setliste. Der aktuelle Gig
    steht oben, dann die kommenden, alte unten (heute nach Datum aufsteigend, `SeitenGigs.kt`).
  - Ein Archiv statt zwei (Vorschlag 2 vom 1.1., Jan am 2.1.: „Was war noch mal dein Gedanke? Wie ist es denn im Moment?“). Heute heißt ein Tipp
    auf den Titel im Archiv „kommt als Nächstes“, bei „Songs dazu“ dagegen „ins Set“. Grau heißt dort „steht in einem anderen Set“, sonst „schon
    gespielt“, dazu andere Filter und Knöpfe. Vorschlag: „Songs dazu“ öffnet das Archiv vom Hauptbildschirm mit offener Filterzeile, im Reiter
    zählt die Set-Länge mit. Überall gilt: Titel = als Nächstes, „+“ = ins Set, „−“ = raus. Nachteil: Beim Bauen muss man das Plus treffen,
    heute reicht dort die ganze Zeile. Jan dazu: „das klappt gut mit dem Plus“. Bild `.geraet/vorschlag-ein-archiv-2027-01-02.png`.
  - Frei spielen (Jan am 2.1.: „ich möchte manchmal einfach, ohne dass ich irgendwo, erst 'n Gig öffnen muss oder 'n Set oder so, einfach frei
    spielen“, „einfach nach Lust und Laune“). Gibt es heute als „Ohne Set spielen“ in der Set-Klappe: Das Archiv geht auf, nichts startet von
    selbst, nach jedem Song geht es wieder auf, und das bleibt über das Schließen hinaus so (`letztes-set.txt` = `frei:…`), bis Jan ein Set wählt
    oder ein Gig-Tag kommt. Im neuen Entwurf heißt der Punkt „Frei spielen“ und steht links fest unter den Gigs, nicht rechts unter den Sets
    (im Bild steht dort noch „Ohne Set“). Links passen dann fünf Gigs ohne Blättern, rechts sechs Sets.
  - Klicks heute → neu: zurück zum Anfang bis zu 5 → 1, nächsten Song beim Singen umwählen 3 → 2, Set aus einem anderen Gig 5 → 3, neuer Gig 4 → 2, anderes Set 2 → 2.
  - **Gebaut am 2.1. nachts als Fassung 41, installiert am 2.1. um 11:10, Daten gleich.** Am Mudita angesehen: Setliste, Übersicht, Archiv, Text,
    Song-Seite, Notiz. Ein Druck auf Zurück führt überall zur Setliste. Gespielt hat Jan damit noch nicht. Wo was steht: `ui/Wurzel.kt` (`druck`, `Navi.taste`, `SeitenKopf`), `ui/Uebersicht.kt`,
    `ui/SeiteHaupt.kt` (`Ansicht`, `SongsDazuSeite`), `ui/SeitenArchiv.kt`. Zwei schnelle Drücke zählen einmal (700 ms).
  - Beim Ansehen dazugekommen: Spielt Jan frei und ein Song ohne Text läuft, steht gleich das Archiv da (vorher eine Seite mit dem Knopf „Zum
    Archiv“, ein Tipp mehr). Listen mit nur einer Seite haben keine toten Blätter-Knöpfe mehr. Die App öffnet sich ohne Umweg über das Archiv.
  - Was umgezogen ist: „Zuletzt gelöscht“ → Übersicht, Zeile „Gelöscht“. Gig-Liste und „Alle Gigs“ → Übersicht links. „Ohne Set spielen“ → „Frei
    spielen“. „Fertig“, Kreuz und „Abbrechen“ in Eingaben → Knopf oben links. Weißer Knopf „Set“/„Text“ auf Nebenseiten → Zurück-Taste. Ein Tipp
    auf ein Set in der Gig-Seite bearbeitet es, gewählt wird in der Übersicht. „Songs dazu“: nur „+“ stellt ins Set, die Zeile heißt „kommt als Nächstes“.
  - Geprüft auf dem stummen Emulator: 239 + 47 + 24 Unit-Tests, 35 Abläufe (neu: frei spielen, mitten im Set), Tipp-Stürme 11 bis 14 und 1350 zufällige
    Tipps samt Zurück-Taste auf der Oberfläche, alles ohne Fehler. Jede Seite als Foto angesehen, mit und ohne laufenden Song.
  - **Nachtrag 2.1. vormittags, auch in Fassung 41 (Jan: „Bitte löse noch das tastaturproblem mit den zwei Klicks“):** Ein Druck führt jetzt auch
    bei offener Tastatur zur Setliste, auf jeder Seite (`onInterceptKeyBeforeSoftKeyboard` in `Wurzel`, vorher nur auf der Eingabe-Seite). Nur
    zuklappen geht mit dem Haken auf der Tastatur. Getipptes am Song bleibt immer, seitdem auch die Notiz (`Seite.Eingabe.sofort`); ein neuer Name
    oder Gig gilt erst mit OK.
    Dabei gefunden: Beim Interpret und bei der Tonart lag das Feld unter der Tastatur, man tippte blind. Jetzt rückt es darüber (`ueberDerTastatur`).
    Prüfung `testhandy.sh tasten` (16 Punkte, 0 Fehler, die alte Fassung fällt durch), dazu eine Probe-Fassung mit dem Platzmachen von
    Android 12. Am Mudita mit Jans HeliBoard geprüft (2.1. 11:12): Das Notizfeld steht über der Tastatur, ein Druck auf Zurück führt zur Setliste,
    der Haken ist auf der Eingabe-Seite das OK. Bearbeiten-Seite (Interpret, Tonart) dort nicht angesehen.
  - `testlauf.sh ablauf|neu|alles|schnell` ist gesperrt: Die Schritte kennen nur die alte Oberfläche und träfen am Mudita etwas anderes. Ersatz:
    `werkzeug/testhandy.sh` (stummer Emulator: Abläufe, Stürme, zufällige Finger, Fotos).
  - Bilder: `.geraet/vorschlag-navigation-3-2027-01-02.png` (alles) und `.geraet/vorschlag-viele-gigs-2027-01-02.png` (Übersicht), Quelle
    `.geraet/vorschlag-navigation-3-2027-01-02.js` (nicht im Repo, zeigt Jans Songs).
- [ ] Z24 **Stimmungsliste** (Jans Idee vom 2.1. nachts, per Sprache: NUR PRÜFEN und morgens Vorschläge zeigen, nichts bauen). Eine feste Liste für alle
  Gigs mit oft gespielten, tanzbaren Songs, um auf die Stimmung im Saal einzugehen. Ein Knopf am Fußschalter und einer in der App: einmal drücken
  öffnet sie, noch einmal drücken startet sie. Was an dem Abend schon gespielt ist, wird übersprungen, und was aus ihr läuft, gilt auch im Set als
  gespielt. Zurück ins Set geht es auch ohne Fußschalter, und benutzbar ist sie auch ganz ohne ihn. Seine Bedingungen: „der Button muss so gut
  platziert sein, dass er die jetzige Form der Trick Track App nicht stört“, „mit einem lange Drücken kann man diese Liste bearbeiten“, „das muss
  ja alles miteinander richtig gut verzahnt werden“, „das muss wirklich Hand und Fuß haben“.
  - **Nachgeprüft am 2.1. nachmittags: Der Entwurf von nachts (unten) hatte zu viele Sonderregeln. Es gilt diese schlanke Fassung**, Bild
    `.geraet/vorschlag-stimmungsliste-schlank-2027-01-02.png`. Die Liste verhält sich wie ein Set, das bei jedem Gig dabei ist.
    - 1. Druck: Sie ist dran statt Set 1. Die Leiste zeigt ihren ersten offenen Song bereit, und Play startet genau den. (Nachts sollte Play noch den
      Song aus Set 1 starten, während die Liste zu sehen war: falscher Song auf der Bühne.) 2. Druck: startet ihn, sobald kein Song mehr läuft.
      Ein Druck während eines Songs bricht nie etwas ab.
    - Beim Singen (nur mit dem Fuß möglich) bleibt der Text stehen, allein die Zeile „→ nächster Song“ unten zeigt ihn mit Flamme. Nachts hätte
      die Liste den Text verdeckt, mit einer 10-Sekunden-Uhr für den Rückweg.
    - Zurück: Zurück-Taste oder Tipp auf „Set 1“, dort weiter, wo er war (so am 2.1. nachts mit Jan besprochen, im Entwurf vergessen). Kein
      dritter Druck am Fuß: auf E-Ink verzählt man sich.
    - Pausen wie sonst auch, keine eigenen 10 s (Z26). Keine Taubzeit nach dem Start. Es bleibt nur: Doppeldruck zählt einmal.
    - Es bleiben drei Regeln, und das sind seine: eine Liste für alle Gigs, Gespieltes wird übersprungen, was aus ihr läuft, gilt auch im Set.
    - Jede Zeile wie im Set, auch mit „−“ und Pause. Sind alle gespielt, steht die Liste grau da, und ein Tipp spielt trotzdem (Regel seit 34).
  - Songauswahl überdenken: An Silvester wären von den zehn vorgeschlagenen um 1:52 Uhr sechs und um 3:07 Uhr acht schon ganz gespielt gewesen, und
    neun der zehn stehen in seinen Neujahr-Sets 3 und 4. Die Liste wäre fast leer, wenn er sie braucht. Besser mehr Songs oder solche, die er nicht
    fest in die Sets legt (25 haben den Stempel „schnell“).
  - **Jan am 2.1. nachmittags:** Der Filter „schnell“ ist NICHT seine Liste, nicht wieder als Ersatz anbieten. Er meint eine „global gültige
    Setlist“: Es gibt sie nur einmal, mit Songs, die er selbst aussucht, und sie ist bei jedem Gig dieselbe. So gezeichnet in
    `.geraet/erklaerung-liste-fuer-alle-gigs-2027-01-02.png`, seine Bestätigung ist offen. Play bleibt dort klein an seinem Platz wie in der App, im
    Bild „schlank“ war es zu breit.
  - Falle beim Bauen: `folge()` ist nur die Anzeige und das Vorladen. Was wirklich startet, holt `Buehne` an fünf Stellen selbst mit `kommtNach`.
    Ein Zweig nur in `folge()` zeigt „Kiss“ und spielt den Set-Song. Erst eine gemeinsame Rechnung, dann die Liste.
  - Der Taster am Fuß: Vorschlag vom 2.1. nachmittags in Arbeitsliste X („vier Taster, vier Wörter“), geht ohne langen Druck. Dort startet „Los“, und der
    zweite Tritt auf „Stimmung“ führt zurück ins Set. Nimmt Jan das, gilt es auch für die Flamme auf dem Bildschirm (an, nochmal = aus).
  - **Geprüft am 2.1. nachts, nichts gebaut (Ablauf überholt, technische Hinweise gelten weiter).** Bilder auf echten Fotos der App: `.geraet/vorschlag-stimmungsliste-2027-01-02.png` (Ablauf),
    `.geraet/vorschlag-stimmungsliste-platz-2027-01-02.png` (drei Plätze für den Knopf), `.geraet/vorschlag-stimmungsliste-pflege-2027-01-02.png`
    (bearbeiten, Fußschalter), Quelle `.geraet/vorschlag-stimmungsliste-2027-01-02.js`. Songvorschlag für die erste Füllung:
    `.geraet/vorschlag-stimmungsliste-songs-2027-01-02.md` (Jans Daten, nicht im Repo).
  - **Favorit: ein Set, das bei jedem Gig dabei ist.** Technisch kein Set, sondern eine zweite Quelle für Songs: `z.setId` bleibt das Heimat-Set,
    dazu ein Merker im `Zustand` und ein Zweig in `folge()`. Weil alles „danach“ aus `folge()` kommt, ziehen Leiste, Textseite, große Tafel,
    Vorladen und die Anzeige am zweiten Handy von selbst mit.
  - Ablauf: Der 1. Druck zeigt nur die Liste, der erste offene Song ist eingerahmt. Die Leiste unten bleibt beim Set, Play startet also weiter den
    Set-Song. In der Pause wartet die Pause wie beim Archiv. Der 2. Druck startet: läuft nichts oder läuft die Pause, sofort, sonst direkt nach dem
    laufenden Song, und beim Singen kommt der Text zurück. Sofort wechseln geht wie immer mit „Jetzt“. Danach kommt Song für Song aus der Liste, bis Jan
    zurückgeht: Tipp auf „Set 1“, am Fuß der 3. Druck. Nach dem laufenden Song geht es beim ersten offenen Song des Sets weiter. Ist in der Liste
    nichts mehr offen, geht es von selbst im Set weiter. Ein Tipp auf einen Song der Liste heißt „kommt als Nächstes“, ab dort läuft sie weiter.
  - Schutz: Der 2. Druck zählt nur, wenn die Liste wirklich zu sehen ist. Doppeldruck zählt einmal (700 ms), nach dem Start rund 3 s taub (E-Ink
    hinkt nach). Öffnet er sie am Fuß beim Singen und tut nichts, kommt nach 10 s der Text zurück. Keine „−“ in der Liste, geändert wird nur beim
    Bearbeiten. Im Archiv und in „Songs dazu“ fehlt der Knopf nicht, in „Songs dazu“ ist er aus.
  - Überspringen: Haken in allen Sets des Gigs und `tagesbuch.frei[gig]`, um Mitternacht hilft `heute()`. Folge: Songs der Liste, die in Set 3 oder 4
    stehen, sind dort dann auch gespielt, das Set wird kürzer. Die Restzeit im Kopf zeigt es.
  - Drei Fallen im heutigen Code: (1) Ein nur angefangener Song, der in keinem Set steht, wird nicht gemerkt (`abhaken(ganz = false)`), er käme
    wieder. Muss auch als gespielt gelten. (2) `vorziehen` schreibt einen Gast fest ins Set (`einfuegenNach`). Songs der Liste dürfen das nicht,
    sonst wächst sein Set jeden Abend: abhaken, wo sie schon stehen, sonst nur ins Tagesbuch. (3) Speichern als neues freiwilliges Feld oben in
    `bestand.json` (dann ist es in der automatischen Sicherung). Beim Zurückholen einer alten Sicherung ohne das Feld (`Ablage.kt`) die jetzige Liste
    behalten, gelöschte Songs fallen heraus, eine ältere App-Fassung verliert das Feld.
  - Pause zwischen den Songs der Liste: fest 10 s statt 30 s, Play startet sofort.
  - Knopf: **A (Favorit) Flamme zwischen „Set 1“ und „Archiv“** (px: Set 13–222, Flamme 234–297, Archiv 309–467, beide Reiter bleiben unter dem
    Finger). B vierter Platz im Player: dort erscheint „Jetzt“, ein Fehlgriff bräche den laufenden Song ab. C Zeile in der Übersicht: Hauptbildschirm
    unverändert, aber 3 statt 2 Tipps.
  - Lang drücken = bearbeiten, dieselbe Seite wie beim Set (Umstellen, „+ Songs“ mit dem einen Archiv). Leere Liste: Der Druck öffnet gleich „+ Songs“.
  - Fußschalter: neue `Tat` ans Ende anhängen, Jan wählt den Taster auf der Seite „Fußschalter“. Alle vier sind belegt, Vorschlag C (Zurückblättern
    kann auch die Lautstärketaste). Lang drücken am Fuß erst mit Arbeitsliste X.
  - Vorgeschichte: Die Joker-Liste pro Gig (27.11. bis 18.12.) hat er nie benutzt, sie ist raus. Unterschied jetzt: eine Liste für alle Gigs, ein
    Knopf, sie überspringt von selbst.
  - Offen für Jan: Platz des Knopfs (A), und ob der 2. Druck beim Singen nach dem Song (Favorit) oder sofort wechselt. Dann erst bauen.
- [ ] Z25 **Alle offenen Vorschläge, sortiert, neu geordnet am 2.1. nachmittags** (Jan: „schau das aber nochmal durch, wo Fehler in deinem Denken
  sind“). Nichts davon ist gebaut, jeder braucht sein Ja. Reihenfolge jetzt: erst was ihn auf der Bühne wirklich gestört hat, dann seine eigenen
  Ideen, meine zuletzt. Dazu hat ein zweiter Prüfer ohne meine Liste gegengelesen, seine Funde sind nachgeprüft und eingearbeitet.
  0. **Ohne Bauen, vor dem nächsten Gig:** Jan probiert Fassung 41 aus. Ein Song über das Kabel (nach dem Neustart vom 2.1. noch nie gehört, Android
     stellt das Kabel dabei auf Stufe 2, TrikTrak soll es auf voll stellen). Fußschalter messen (X1, X2): geht „lang“, und was passiert nach einem Tritt
     auf zwei Taster zugleich. Nachsehen, ob die alte App auf dem Nothing Phone noch läuft und welche Songs sie hat, als Notlösung, falls der
     Mudita ausfällt. Ob er den Fußschalter bei einem der beiden Gigs benutzt hat, steht nicht im Protokoll: fragen.
  1. **Kleines Reparatur-Paket (wäre Fassung 42):**
     a) Song aus einem anderen Set mit einem Tipp herüberholen (Z16b), das ist sein Wunsch vom 1.1.
     b) Drei nachgestellte Fehler aus Z17: letzter offener Song heraus → Set 2 liegt bereit; „−“ und gleich „+“ behält die Wahl; „Jetzt“ nur, wenn
        es etwas tut. Zum ersten: Die Liste bleibt bei Set 1 stehen, damit „+“ den Song noch zurückholt, nur die Leiste zeigt den ersten Song
        von Set 2 (mit „Set 2“ daneben). `setFertig` allein würde auf Set 2 springen, und der durchgestrichene Song wäre nicht mehr zu sehen.
        Erklärbilder Heute/Danach: `.geraet/erklaerung-reparatur-1` bis `-5-2027-01-02.png` (in Worten hatte Jan sie teilweise nicht verstanden).
     c) Kabel vor Bluetooth (`setPreferredDevice` an der Tonspur). Im Audio-Dienst von MuditaOS nachgelesen (`AudioDeviceInventory`): Wer zuletzt
        verbunden wird, bekommt den Ton. Kabel nach den Kopfhörern gesteckt: Kabel. Verbinden sich die Kopfhörer, während das Kabel steckt: Der Ton
        springt in die Kopfhörer. Für den Fußschalter ist Bluetooth am Gig an. Passiert ist es noch nie. Erst am Mudita messen, dann als sicher
        melden. Nebenwirkung, vorher sagen: Steckt das Kabel, hört er über die Kopfhörer nichts. Bis dahin: Kopfhörer am Gig in der Hülle lassen.
  2. **Stimmungsliste, schlank** (Z24), zusammen mit
  3. **Fußschalter: vier Taster, vier Wörter** (Arbeitsliste X, oben), ohne langen Druck. Kurz/lang (X3 bis X7) nur noch als Zugabe.
  4. **Gelöscht bleibt gelöscht** (C6), größer als gedacht, nicht eilig. Solange die Datei auf dem Laptop liegt, hält die Werkstatt den Song für neu
     (`NeueSongs.plan`: kein Titel = neu), er kommt also beim nächsten Abgleichen zurück, auch ohne andere neue Dateien (passiert am 3.12., Z12).
     Einfach im Papierkorb nachsehen (Z18) wäre falsch: Der hält 30 Tage, und ein neu exportierter Song mit gleichem Namen käme dann nie an. Es
     braucht eine dauerhafte Liste, die beide Programme lesen, und „andere Datei = wieder neu“. Am 2.1. käme keiner zurück: 69 Dateien, 68 Songs,
     die eine ist wirklich neu.
  5. **TrikTrak auf einem Ersatzgerät**, später. Mehr Arbeit, als hier stand: Auf einem neuen Handy kann TrikTrak den Musikordner gar nicht
     freigegeben bekommen, den Knopf dafür gibt es seit Fassung 24 nicht mehr. Das gilt auch, falls der Mudita einmal ersetzt wird.
  - Gestrichen, weil es kein Problem gibt, das sie lösen: Rückweg nach einem Fehlgriff auf Stopp (P4; das Protokoll kann ihn nicht belegen, Jan hat sich
    nie beschwert) · Setliste als PDF aus der App (einmal gebraucht, das geht auf Zuruf im Chat) · Songs packen mit FLAC (4,1 GB frei, gemessen:
    bitgenau, 43 % der Größe; erst wenn der Platz knapp wird, und dann zuerst seine eigene Idee, die Speicherkarte) · Knopf „Platz freigeben“
    (widerspricht „nichts darf verschwinden“).
  - Abgeraten: Wischen in der Liste (Z15). Leiser stellen wegen des Hörschutzes will Jan nicht (Z21).
- [x] Z26 **Automatik in den Protokollen** (2.1., nur beobachtet, NICHTS ändern: Jan will sie behalten). Silvester (Fassung 34) und Neujahr (38)
  zusammen: 19 Starts von selbst, 9 davon gleich abgebrochen oder neu gestartet (6 von 15, 3 von 4). Ein Teil davon an Silvester kam vom Fehler mit
  Landslide. Von Hand startete er am Neujahrsabend frühestens 33 s nach dem letzten Song, in der Mitte 105 s, an Silvester in der Hälfte der Fälle unter
  30 s. Beides vor dem großen Countdown (39), sagt also noch nichts über 41: nach dem nächsten Gig wieder auszählen. Ohne Bauen geht für ruhige
  Abende der Schalter „Auto weiter / Hält an“ am Set (Übersicht → Bearbeiten), dann laufen aber auch gewollte 0-s-Übergänge nicht von selbst.
