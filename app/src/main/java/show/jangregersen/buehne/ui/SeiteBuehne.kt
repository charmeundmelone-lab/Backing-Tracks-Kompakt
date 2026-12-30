package show.jangregersen.buehne.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import show.jangregersen.buehne.lyrics.Zeitplan
import show.jangregersen.buehne.lyrics.Ablauf
import show.jangregersen.buehne.lyrics.Abschnitt
import show.jangregersen.buehne.lyrics.Teil
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import show.jangregersen.buehne.App
import show.jangregersen.buehne.daten.weiterNach
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.pauseDanach
import show.jangregersen.buehne.daten.ersterOffener
import show.jangregersen.buehne.daten.kommtNach
import show.jangregersen.buehne.spiel.OHNE_SET
import show.jangregersen.buehne.daten.wasKommt
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import show.jangregersen.buehne.lyrics.Abschnitte
import show.jangregersen.buehne.lyrics.Lesefenster
import show.jangregersen.buehne.R

/** Ein Song auf der Bühne zum Ausprobieren (ohne Set): Lyrics, Blättern und Zeilen-Keil prüfen. */
@Composable
fun ProbeBuehneSeite(navi: Navi, songId: Long) {
    // Erst starten, wenn die vorige Seite weg ist (die beendet beim Verlassen ihre eigene Probe).
    LaunchedEffect(songId) { App.buehne.probe(songId) }
    DisposableEffect(Unit) { onDispose { App.buehne.probeEnde() } }
    BuehneSeite(navi, zurueckAmEnde = false)
}

@Composable
fun BuehneSeite(navi: Navi, zurueckAmEnde: Boolean = true) {
    val b by App.ablage.stand.collectAsState()
    val z by App.buehne.zustand.collectAsState()
    val song = b.song(z.songId)
    val set = b.set(z.setId)

    // Wie in der alten App: Ist der Song zu Ende (Pause beginnt oder der nächste liegt bereit),
    // geht es von selbst zurück zum Hauptbildschirm. Seit 15.11. abends ist die Bühne nur noch
    // die Text-Ansicht; alles andere zeigt der Hauptbildschirm.
    val start = remember { z.songId to (z.pause != null) }
    LaunchedEffect(z.songId, z.pause != null) {
        if (zurueckAmEnde && !z.probe && (z.songId != start.first || (z.pause != null && !start.second))) navi.zurSetliste()
    }

    val pause = z.pause
    if (pause != null && song != null) { AnsageAnsicht(navi, pause, song); return }

    if (song == null) {
        Column(Modifier.fillMaxSize()) {
            KopfBand("Bühne", "Nichts bereit")
            z.setDurch?.let { SetEndeHinweis(it) }
            Column(Modifier.padding(18.dp).weight(1f)) {
                T("Wähle ein Set, dann liegt hier der erste Song bereit.", textStil(18.sp))
            }
            Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextKnopf("Setliste", Modifier.weight(1f), symbol = Sym.LISTE) { navi.zurSetliste() }
                TextKnopf("Gigs", Modifier.weight(1f)) { navi.stapel.clear(); navi.stapel.add(Seite.Gigs) }
            }
        }
        return
    }

    val platz = set?.eintraege?.indexOfFirst { it.songId == song.id }?.let { if (it >= 0) "${it + 1} / ${set.eintraege.size}" else null }
    // 18.12.: auch ein Spontan-Song (im Archiv angetippt, steht nicht im Set).
    val naechsterId = set?.let { s -> s.kommtNach(song.id, z.danachIn(s.id)) }
    // Gewähltes Folge-Set (B: Set-Wechsel nur nach dem laufenden Song): "Danach" zeigt dessen ersten Song.
    val folgeSet = b.set(z.setDanach)
    // 18.12.: ohne Set kommt nur, was im Archiv angetippt ist.
    val ohneSet = z.setId == null && !z.probe
    val naechster = when {
        ohneSet -> b.song(z.danachIn(null))
        z.setDanach == OHNE_SET -> b.song(z.danach?.takeIf { it.setId == null }?.songId)
        folgeSet != null -> b.song(folgeSet.kommtNach(null, z.danachIn(folgeSet.id)))
        else -> b.song(naechsterId)
    }
    // 5.12.: Schalter am Set, ein Song auf „Stopp“ hält trotzdem an.
    val weiterHier = folgeSet == null && set?.weiterNach(song) == true
    val pos by App.buehne.position.collectAsState()
    val angespielt = z.spielt || pos > 0
    // Die Bühne ist offen: Diesen Start hat der Hauptbildschirm nicht mehr zu beantworten
    // (sonst ginge der Text nach "Liste" sofort wieder auf).
    LaunchedEffect(z.startNr) { HauptZustand.gesehenerStart = z.startNr }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        val zustandWort = if (z.probe) "Probe" else if (z.spielt) "Jetzt" else if (pos > 0) "Angehalten" else "Bereit"
        BuehnenKopf(song, if (z.probe) zustandWort else "$zustandWort${platz?.let { " · $it" } ?: ""}", z.dauerMs, z.spielt, kompakt = song.lyrics.isNotBlank())
        z.setDurch?.let { SetEndeHinweis(it) }
        // B21: Solange der Song nur bereitliegt, stehen Kapo und Tonart groß oben (zum Vorbereiten).
        // Beim Start verschwinden sie einmal, danach bleibt die Seite ruhig.
        // Ohne Text stehen Tonart und Kapo ohnehin groß im Inhalt (OhneText), dann nicht doppelt.
        if (!z.spielt && pos == 0L && !z.probe && song.lyrics.isNotBlank()) KapoTonart(song, 30.sp, 10.dp, Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (song.lyrics.isNotBlank()) LyricsBereich(song, z.dauerMs)
            else OhneText(song, if (z.probe || folgeSet != null) emptyList() else set?.let { s -> s.wasKommt(song.id, z.danachIn(s.id)) }?.drop(2).orEmpty(), set?.id)
        }
        // Im Foto-Test (Testblick) auch bei der Probe, damit der Text so viel Platz hat wie live.
        val testblick by Testblick.position.collectAsState()
        if (!z.probe || testblick != null) DanachBlock(
            naechster, song, weiterHier && !ohneSet, naechster == null && !ohneSet && z.setDanach != OHNE_SET,
            if (z.setDanach == OHNE_SET) "Ohne Set" else folgeSet?.name, z.rueckgaengig != null, einzeilig = song.lyrics.isNotBlank(),
            leer = if (ohneSet || z.setDanach == OHNE_SET) "im Archiv wählen" else "–", eingriff = z.eingriffText
        )
        // Drei Knöpfe, immer an derselben Stelle (15.11.): Liste · Play/Pause · Beenden bzw. Überspringen.
        val knopfH = if (song.lyrics.isNotBlank()) 54.dp else 62.dp // 12.12.: bei Text etwas flacher, mehr Platz für die Zeilen
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = if (song.lyrics.isNotBlank()) 10.dp else 14.dp, top = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Knopf(Modifier.weight(1f), hoehe = knopfH, beschreibung = "Zur Setliste", onClick = { if (z.probe) navi.zurueck() else navi.zurSetliste() }) { f ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Symbol(Sym.LISTE, f, 20.dp)
                    T(if (z.probe) "Zurück" else "Liste", textStil(15.sp, f, FontWeight.Bold), zeilen = 1)
                }
            }
            SymbolKnopf(if (z.spielt) Sym.PAUSE else Sym.PLAY, if (z.spielt) "Pause" else "Abspielen", Modifier.weight(1.5f), Art.VOLL, hoehe = knopfH, groesse = 26.dp) { App.buehne.playPause() }
            when {
                z.probe -> SymbolKnopf(Sym.STOP, "Stopp", Modifier.weight(1f), hoehe = knopfH, groesse = 20.dp) { App.buehne.stopp() }
                // 20.11. (Jan): Stopp = anhalten, an den Anfang, zurück zur Set-Ansicht. Der Song bleibt dran.
                // 12.12. (Jan): ein Tipp genügt, dann blendet er aus und es geht zur Set-Ansicht
                // (vorher seit 27.11. zwei Tipps mit „Nochmal tippen“).
                angespielt -> Knopf(Modifier.weight(1f), Art.UMRISS, knopfH, beschreibung = "Stopp", onClick = {
                    if (App.buehne.stoppTipp()) navi.zurSetliste()
                }) { f ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Symbol(Sym.STOP, f, 18.dp)
                        T("Stopp", textStil(15.sp, f, FontWeight.Bold), zeilen = 1)
                    }
                }
                // 21.11.: immer dieselben Knöpfe wie in der Leiste; vor dem Start ist Stopp nur ausgegraut.
                else -> Knopf(Modifier.weight(1f), hoehe = knopfH, aktiv = false, beschreibung = "Stopp", onClick = { }) { f ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Symbol(Sym.STOP, f, 18.dp)
                        T("Stopp", textStil(15.sp, f, FontWeight.Bold), zeilen = 1)
                    }
                }
            }
        }
    }
    }
}

/**
 * Bühne ohne Text (die meisten Songs): Kapo und Tonart groß wie bisher, darunter, was nach dem
 * "Danach"-Song kommt. Antippen holt einen Song nach vorn (Jans eine Regel, 15.11.).
 */
@Composable
private fun OhneText(song: Song, dann: List<show.jangregersen.buehne.daten.Eintrag>, setId: Long?) {
    val b by App.ablage.stand.collectAsState()
    // Die Lautstärketasten haben hier nichts zu blättern: nicht an Android weitergeben (sonst
    // blitzt der Lautstärkebalken auf und der Pegel springt kurz).
    Lautstaerketasten { }
    Column(Modifier.fillMaxSize().padding(top = 12.dp)) {
        KapoTonart(song, 44.sp, 12.dp, Modifier.padding(horizontal = 14.dp))
        if (dann.isEmpty() || setId == null) return@Column
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(top = 10.dp)) {
            val zeilen = ((maxHeight - 30.dp) / 56.dp).toInt().coerceAtLeast(0)
            if (zeilen == 0) return@BoxWithConstraints
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().height(30.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Etikett("Dann", Modifier.weight(1f))
                    Etikett("Antippen = als Nächstes")
                }
                Linie(Modifier.padding(horizontal = 10.dp))
                val set = b.set(setId)
                dann.take(zeilen).forEach { e ->
                    val s = b.song(e.songId) ?: return@forEach
                    val nr = (set?.eintraege?.indexOfFirst { it.songId == e.songId } ?: -1) + 1
                    Row(
                        Modifier.padding(horizontal = 10.dp).fillMaxWidth().height(55.dp).tipp { App.buehne.vorziehen(setId, s.id) }.padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        T(if (nr > 0) "$nr" else "", titelStil(22.sp), Modifier.width(26.dp), zeilen = 1)
                        PassenderTitel(s.titel, { textStil(it) }, 24, 16, Modifier.weight(1f))
                        T(zeit(s.dauerMs), titelStil(20.sp, gewicht = FontWeight.SemiBold), zeilen = 1)
                    }
                    Linie(Modifier.padding(horizontal = 10.dp))
                }
            }
        }
    }
}

/** Eine Größe für alle Songtitel im Bühnenkopf. */
const val TITEL_SP = 34f

@Composable
private fun BuehnenKopf(song: Song, ober: String, dauerMs: Long, spielt: Boolean, kompakt: Boolean = false) {
    val pos by App.buehne.position.collectAsState()
    val dauer = if (dauerMs > 0) dauerMs else song.dauerMs
    val rest = (dauer - pos).coerceAtLeast(0)
    val voll = if (dauer > 0) ((pos * 20) / dauer).toInt().coerceIn(0, 20) else 0
    // Feste Höhe und feste Breite für die Zeit: Der Kopf darf sich beim Herunterzählen nie
    // verändern, sonst baut das E-Ink jede Sekunde den ganzen Balken neu auf.
    // 12.12.: Bei Songs mit Text etwas kleiner (32 statt 38), der Platz geht an die Liedzeilen.
    val zeitSp = if (kompakt) 32.sp else 38.sp
    val zeitStil = titelStil(zeitSp, Weiss).copy(lineHeight = zeitSp, fontFeatureSettings = "tnum")
    val messer = rememberTextMeasurer()
    val zeitBreite = with(LocalDensity.current) {
        val muster = zeit(maxOf(dauer, song.dauerMs)).replace(Regex("[0-9]"), "0")
        messer.measure(muster, zeitStil).size.width.toDp()
    }
    // Titel immer in derselben Größe (Jan, 12.11.: "einheitlich, auf keinen Fall durcheinander").
    // Lange Titel brechen in eine zweite Zeile um statt zu schrumpfen; die Kopfhöhe steht damit
    // pro Song fest. Die Restzeit steht oben rechts in fester Breite.
    // 4.12. (Lesezeile, "Platz bestens nutzen"): Bei Songs mit Text Titel und Restzeit in EINER
    // Reihe, gleiche Größen; zu lange Titel enden mit "…". Das bringt eine Textzeile mehr.
    if (kompakt) {
        Column(Modifier.fillMaxWidth().background(Schwarz).padding(start = 18.dp, end = 18.dp, top = 5.dp, bottom = 7.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                T(song.titel, titelStil(28.sp, Weiss).copy(lineHeight = 30.sp), Modifier.weight(1f).padding(end = 10.dp), zeilen = 1)
                Box(Modifier.width(zeitBreite), contentAlignment = Alignment.BottomEnd) {
                    T(zeit(if (spielt || pos > 0) rest else dauer), zeitStil, zeilen = 1)
                }
            }
            Kaestchen(20, voll, Weiss, hoehe = 6.dp)
        }
        return
    }
    Column(Modifier.fillMaxWidth().background(Schwarz).padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Etikett(ober, Modifier.weight(1f).padding(bottom = 4.dp), Weiss)
            Etikett(if (spielt || pos > 0) "noch" else "Länge", Modifier.padding(end = 8.dp, bottom = 4.dp), Weiss)
            Box(Modifier.width(zeitBreite), contentAlignment = Alignment.BottomEnd) {
                T(zeit(if (spielt || pos > 0) rest else dauer), zeitStil, zeilen = 1)
            }
        }
        T(song.titel, titelStil(TITEL_SP.sp, Weiss).copy(lineHeight = (TITEL_SP * 1.02f).sp), zeilen = 2)
        Kaestchen(20, voll, Weiss, hoehe = 6.dp)
    }
}

/** Bleibt stehen, bis wieder gespielt oder ein anderes Set gewählt wird. */
@Composable
fun SetEndeHinweis(text: String) {
    Row(
        Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp).fillMaxWidth()
            .border(3.dp, Schwarz, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Symbol(Sym.HAKEN, Schwarz, 24.dp)
        Column(Modifier.weight(1f)) {
            Etikett("Set-Ende")
            T(text, textStil(18.sp, gewicht = FontWeight.Bold), zeilen = 2)
        }
    }
}

@Composable
private fun DanachBlock(naechster: Song?, aktuell: Song, weiter: Boolean, setEnde: Boolean, folgeSet: String? = null, rueckgaengig: Boolean = false, einzeilig: Boolean = false, leer: String = "–", eingriff: String? = null) {
    // Immer sichtbar, immer an derselben Stelle. Der nächste Titel bekommt die volle Breite und
    // bricht lieber um, als abgeschnitten zu werden (Jan: "wirklich gut lesbar").
    Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = if (einzeilig) 2.dp else 6.dp)) {
        Linie(dicke = 2.5.dp)
        // Feste Höhe: Ob rechts der Pausen-Hinweis oder "Rückgängig" steht, nichts verschiebt sich.
        // 12.12.: Bei Songs mit Text steht der nächste Titel mit in dieser einen Reihe (mehr Platz für den Text).
        val titelDanach = naechster?.titel ?: if (setEnde) "Set zu Ende" else leer
        Row(Modifier.fillMaxWidth().padding(top = 5.dp).height(34.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (eingriff != null) {
                // 30.12. (Fußschalter): Schleife, Sprung oder „Band weg“ steht dort, wo Jan ohnehin nach „Danach“ schaut.
                Box(Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(10.dp)).background(Schwarz).padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                    T(eingriff, titelStil(22.sp, Weiss), zeilen = 1)
                }
            } else if (einzeilig) {
                Etikett(if (folgeSet != null) "Danach · $folgeSet" else "Danach")
                T(titelDanach, titelStil(24.sp), Modifier.weight(1f), zeilen = 1)
            } else Etikett(if (folgeSet != null) "Danach · $folgeSet" else "Danach", Modifier.weight(1f))
            // Nach dem Antippen eines Songs (8 s): Rückgängig genau dort, wo man das Ergebnis sieht.
            if (rueckgaengig) TextKnopf("Rückgängig", Modifier, Art.VOLL, 34.dp, 16.sp, radius = 10.dp) { App.buehne.rueckgaengig() }
            else if (naechster != null && eingriff == null) {
                val (sym, text) = when {
                    !weiter -> Sym.STOP to "hält an"
                    aktuell.ansageNachher.isNotBlank() -> Sym.MIKRO to "Ansage ${zeit(aktuell.ansageNachherMs)}"
                    naechster.ansageVorher.isNotBlank() -> Sym.MIKRO to "Ansage ${zeit(naechster.ansageVorherMs)}"
                    aktuell.pauseDanach > 0 -> null to "Pause ${pauseText(aktuell.pauseDanach)}"
                    else -> null to "ohne Pause"
                }
                Row(
                    Modifier.border(2.dp, Schwarz, RoundedCornerShape(10.dp)).padding(horizontal = 9.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (sym != null) Symbol(sym, Schwarz, 16.dp)
                    T(text, textStil(16.sp, gewicht = FontWeight.Bold), zeilen = 1)
                }
            }
        }
        if (!einzeilig) T(titelDanach, titelStil(28.sp).copy(lineHeight = 29.sp), Modifier.fillMaxWidth().padding(top = 2.dp), zeilen = 2)
    }
}

// ── Lyrics: feste Lesezeile (4.12., Jans Wahl) ───────────────────────────────

/** Breite der Spalte links neben dem Text: Strich (Refrain/Bridge) und Zeilen-Keil. */
private val RINNE = 30.dp
/** Höhe einer Etiketten-Reihe (REFRAIN usw.) im laufenden Text, samt Luft darüber. */
private val ETIKETT_HOEHE = 31.dp
/** Einzug der Folgezeile, wenn eine gesungene Zeile auf zwei Bildschirmzeilen steht. */
private val EINZUG = 20.dp
/** Platz für die Trennlinie zwischen den zwei Hälften. */
private val TRENN_HOEHE = 8.dp
private val Trennfarbe = androidx.compose.ui.graphics.Color(0xFF9A9A9A)
/** Schon gesungene Zeilen über der Lesezeile: Kontext, aber sichtbar erledigt. */
private val Gesungen = androidx.compose.ui.graphics.Color(0xFF6A6A6A)

/** Nur für Fotos im Test (Datei `test-lesezeile`, nur mit `test-leise`): Lyrics zu dieser Stelle zeigen. */
object Testblick {
    val position = kotlinx.coroutines.flow.MutableStateFlow<Long?>(null)
}

/**
 * Text auf der Bühne (12.12.): Der Text steht still, nur die Marke (Rahmen + Keil) wandert von
 * Zeile zu Zeile. Zwei feste Hälften wie zwei Buchseiten: Ist Jan unten angekommen, liest er oben
 * weiter, denn sobald die Marke nach unten wechselt, steht oben schon, was danach kommt (und
 * umgekehrt). Neu gezeichnet wird nur die Hälfte, auf die er gerade nicht schaut.
 * Ohne Einmess-Punkte blättert er von Hand eine Hälfte weiter (Tipp links/rechts, Lautstärketasten).
 */
@Composable
private fun LyricsBereich(song: Song, dauerMs: Long) {
    val abschnitte = remember(song.lyrics) { Abschnitte.zerlegen(song.lyrics) }
    // Reihen in Jans Ablauf (Teile weg, wiederholt, umgestellt, Instrumental).
    val ablauf = remember(song.marken, abschnitte) { Ablauf.von(song.marken, abschnitte) }
    val reihen = remember(abschnitte, ablauf) { Lesefenster.reihen(abschnitte, ablauf) }
    if (reihen.isEmpty()) return
    val mitZeiten = Ablauf.hatZeiten(ablauf)
    val dauer = if (dauerMs > 0) dauerMs else song.dauerMs
    val starts = remember(song.lyrics, song.marken, song.zeilenZeiten, dauer) {
        Zeitplan.zeilenStarts(abschnitte, ablauf, Zeitplan.zeitenLesen(song.zeilenZeiten), dauer)
    }
    // collectAsState: nur so merkt derivedStateOf, dass sich die Position ändert.
    val echt = App.buehne.position.collectAsState()
    val test = Testblick.position.collectAsState()
    // Nur neu zeichnen, wenn die Zeile wechselt (nicht bei jedem 200-ms-Takt).
    val auto by remember(reihen, starts, mitZeiten) {
        derivedStateOf {
            if (!mitZeiten) Lesefenster.anker(reihen, null).first to false
            else Lesefenster.anker(reihen, Lesefenster.zeileMitPausen(ablauf, starts, (test.value ?: echt.value) + Zeitplan.ZEILE_VORLAUF_MS))
        }
    }
    val (autoAnker, laeuft) = auto
    // Von Hand geblättert: vorwärts gilt, bis der Gesang dort ankommt; rückwärts (nachsehen)
    // bis zur nächsten Zeile. Ohne Zeiten steht die Automatik still, die Hand gilt immer.
    var hand by remember(song.id) { mutableStateOf<Pair<Int, Int>?>(null) } // (Hand-Lesezeile, Automatik beim Tipp)
    val vonHand = hand?.let { (h, a) -> if ((h > a && autoAnker < h) || (h <= a && autoAnker == a)) h else null }
    val anker = (vonHand ?: autoAnker).coerceIn(0, reihen.lastIndex)
    TextHaelften(reihen, anker, laeuft, marke = mitZeiten && vonHand == null, Modifier.fillMaxSize(), blaettern = { neu -> hand = neu to autoAnker })
}

/**
 * Schrift, Zeilenhöhen und Umbrüche der Bühne, einmal pro Song und Breite berechnet.
 * [neben]: Schilder, die in derselben Reihe rechts neben dem Schild dieser Reihe stehen (ihre eigene Reihe hat Höhe 0).
 */
private class Satz(val zeilen: List<List<String>>, val hoehen: List<Int>, val bloecke: List<IntRange>, val neben: List<List<String>>)

/**
 * Die zwei Hälften. [anker] = Lesezeile, [laeuft] = sie wird gerade gesungen (voller Keil und
 * Rahmen), sonst kommt sie gleich (hohler Keil). [marke] = false: keine Marke (von Hand geblättert).
 * [blaettern] = null: kein Blättern (beim Einmessen), sonst bekommt es die neue Lesezeile.
 * Auch das Einmessen zeigt den Text so, damit er dort genauso aussieht wie live.
 */
@Composable
fun TextHaelften(reihen: List<Lesefenster.Reihe>, anker: Int, laeuft: Boolean, marke: Boolean, modifier: Modifier, blaettern: ((Int) -> Unit)? = null) {
    val messer = rememberTextMeasurer()
    val dichte = LocalDensity.current
    val kontext = androidx.compose.ui.platform.LocalContext.current
    BoxWithConstraints(modifier.padding(start = 8.dp, end = 10.dp, top = 3.dp, bottom = 2.dp)) {
        val textBreitePx = with(dichte) { (maxWidth - RINNE).roundToPx() }
        val trennPx = with(dichte) { TRENN_HOEHE.roundToPx() }
        val platz = (with(dichte) { maxHeight.roundToPx() } - trennPx) / 2
        // Eine gesungene Zeile: ihre Bildschirmzeilen eng beieinander (reihePx), dazu etwas Luft
        // zur nächsten gesungenen Zeile. So sieht man auf einen Blick, was zusammengehört.
        val zeilePx = with(dichte) { (BUEHNE_SP * ZEILEN_FAKTOR).sp.roundToPx() }
        val reihePx = with(dichte) { (BUEHNE_SP * REIHEN_FAKTOR).sp.roundToPx() }
        val satz = remember(reihen, textBreitePx, platz) {
            val etikettPx = with(dichte) { ETIKETT_HOEHE.roundToPx() }
            val einzugPx = with(dichte) { EINZUG.roundToPx() }
            // 12.12. (Jan: „nach Play läuft der Text nicht sofort mit“): Mit dem TextMeasurer brauchte
            // der Mudita für die Umbrüche eines langen Songs ~3 s (Common People: Bildschirm stand
            // nach Play still, die Textseite kam erst bei 3:59). Jetzt misst Android-Paint mit
            // derselben Schriftdatei, jede Textzeile nur einmal; 3 dp Reserve gegen Rundung.
            val schrift = with(dichte) { BUEHNE_SP.sp.toPx() }
            val stifte = listOf(R.font.barlow_cond_semibold, R.font.barlow_cond_bold).map { res ->
                android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = androidx.core.content.res.ResourcesCompat.getFont(kontext, res)
                    textSize = schrift
                }
            }
            val reserve = with(dichte) { 3.dp.roundToPx() }
            val fertig = HashMap<Pair<String, Boolean>, List<String>>()
            val zeilen = reihen.map { r ->
                if (!r.istText) emptyList()
                else {
                    val fett = Abschnitte.art(r.name) == Abschnitte.Art.REFRAIN
                    val stift = stifte[if (fett) 1 else 0]
                    fertig.getOrPut(r.text to fett) {
                        Lesefenster.umbrechen(r.text, textBreitePx - reserve, einzugPx) { kotlin.math.ceil(stift.measureText(it)).toInt() }
                    }
                }
            }
            // 12.12. (Foto There She Goes): Teile ohne Gesang direkt hintereinander (z. B. zweimal
            // Instrumental, dann Refrain) stapelten ihre Schilder; die Einheit wurde höher als eine
            // Hälfte und lief über die Trennlinie. Jetzt stehen solche Schilder nebeneinander, solange
            // sie in eine Reihe passen.
            val pillStil = TextStyle(fontFamily = Halbschmal, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 1.2.sp)
            val randPx = with(dichte) { (26.dp + 8.dp).roundToPx() }
            val reiheBreitePx = with(dichte) { (maxWidth - 6.dp).roundToPx() }
            fun pillPx(n: String) = messer.measure(n.uppercase(), pillStil, softWrap = false).size.width + randPx
            val neben = MutableList(reihen.size) { emptyList<String>() }
            val versteckt = BooleanArray(reihen.size)
            var i = 0
            while (i < reihen.size) {
                if (reihen[i].zeile != Lesefenster.ETIKETT) { i++; continue }
                var breite = pillPx(reihen[i].name)
                val dazu = mutableListOf<String>()
                var j = i + 1
                while (j < reihen.size && reihen[j].zeile == Lesefenster.ETIKETT) {
                    val w = pillPx(reihen[j].name)
                    if (breite + w > reiheBreitePx) break
                    breite += w; dazu += reihen[j].name; versteckt[j] = true; j++
                }
                neben[i] = dazu
                i = j
            }
            val hoehen = reihen.indices.map { k -> when { versteckt[k] -> 0; reihen[k].istText -> zeilen[k].size * reihePx + (zeilePx - reihePx); else -> etikettPx } }
            Satz(zeilen, hoehen, Lesefenster.bloecke(reihen, hoehen, platz), neben)
        }
        val c = Lesefenster.blockVon(satz.bloecke, anker)
        val (oben, unten) = Lesefenster.haelften(c, satz.bloecke.size)
        if (blaettern != null) Lautstaerketasten { vor -> blaettern(Lesefenster.blaetternBlock(reihen, satz.bloecke, anker, vor)) }
        val zeileDp = with(dichte) { reihePx.toDp() }
        val luftDp = with(dichte) { (zeilePx - reihePx).toDp() }
        val platzDp = with(dichte) { platz.toDp() }

        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                for ((nr, b) in listOf(oben, unten).withIndex()) {
                    Column(Modifier.fillMaxWidth().height(platzDp)) {
                        if (b >= 0) for (i in satz.bloecke[b]) {
                            // Vorbei: alles vor der Lesezeile, und der vorige Block, wenn er am Songende stehen bleibt.
                            if (satz.hoehen[i] > 0) TextReihe(reihen[i], satz.zeilen[i], with(dichte) { satz.hoehen[i].toDp() }, zeileDp, luftDp,
                                vorbei = b < c || i < anker, lesezeile = marke && i == anker, laeuft = laeuft, neben = satz.neben[i])
                        }
                    }
                    // Trennlinie zwischen den Hälften: zwei Seiten, die man nacheinander liest.
                    if (nr == 0) Box(Modifier.fillMaxWidth().height(TRENN_HOEHE), contentAlignment = Alignment.Center) {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp).height(1.5.dp).background(Trennfarbe))
                    }
                }
            }
            if (blaettern != null) Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight().tipp { blaettern(Lesefenster.blaetternBlock(reihen, satz.bloecke, anker, false)) })
                Box(Modifier.weight(1f).fillMaxHeight().tipp { blaettern(Lesefenster.blaetternBlock(reihen, satz.bloecke, anker, true)) })
            }
        }
    }
}

@Composable
private fun TextReihe(r: Lesefenster.Reihe, zeilen: List<String>, h: Dp, zeileDp: Dp, luftDp: Dp, vorbei: Boolean, lesezeile: Boolean, laeuft: Boolean, neben: List<String> = emptyList()) {
    when (r.zeile) {
        Lesefenster.ETIKETT -> Row(Modifier.height(h).fillMaxWidth().padding(start = 6.dp, bottom = 3.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AbschnittPille(r.name, hoehe = 26.dp, groesse = 15.sp)
            for (n in neben) AbschnittPille(n, hoehe = 26.dp, groesse = 15.sp)
        }
        Lesefenster.ENDE -> Row(Modifier.height(h).fillMaxWidth().padding(start = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Etikett("Schluss")
            Linie(Modifier.weight(1f).padding(bottom = 6.dp))
        }
        else -> {
            val art = Abschnitte.art(r.name)
            val farbe = if (vorbei) Gesungen else Schwarz
            val stil = lyricsStil(BUEHNE_SP, art == Abschnitte.Art.REFRAIN, farbe).copy(lineHeight = (BUEHNE_SP * REIHEN_FAKTOR).sp)
            Row(Modifier.height(h).fillMaxWidth()) {
                // Strich links: Refrain dick, Bridge gestrichelt (Reihe an Reihe ergibt einen Strich).
                Box(Modifier.width(6.dp).fillMaxHeight()) {
                    when (art) {
                        Abschnitte.Art.REFRAIN -> Box(Modifier.width(6.dp).fillMaxHeight().background(farbe))
                        Abschnitte.Art.BRIDGE -> Box(Modifier.width(6.dp).fillMaxHeight().strichelLinie())
                        else -> {}
                    }
                }
                // Die laufende Zeile bekommt zusätzlich einen Rahmen (samt Umbruch): aus 60–80 cm
                // ist der Keil allein zu klein. Der Rahmen wird nur gezeichnet, nichts verschiebt sich.
                val rahmen = lesezeile && laeuft
                Row(Modifier.weight(1f).fillMaxHeight().then(if (rahmen) Modifier.drawBehind {
                    val rr = 8.dp.toPx()
                    drawRoundRect(Schwarz, topLeft = androidx.compose.ui.geometry.Offset(-2.dp.toPx(), 0f), size = androidx.compose.ui.geometry.Size(size.width + 6.dp.toPx(), size.height),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(rr, rr), style = Stroke(width = 2.5.dp.toPx()))
                } else Modifier)) {
                    Box(Modifier.width(RINNE - 6.dp).padding(end = 4.dp, top = luftDp / 2).height(zeileDp), contentAlignment = Alignment.Center) {
                        if (lesezeile) Keil(laeuft)
                    }
                    // Jede Bildschirmzeile für sich: Umbruch so, wie ihn Lesefenster.umbrechen gewählt hat.
                    Column(Modifier.padding(top = luftDp / 2)) {
                        zeilen.forEachIndexed { k, z ->
                            Box(Modifier.height(zeileDp).padding(start = if (k > 0) EINZUG else 0.dp), contentAlignment = Alignment.CenterStart) {
                                T(z, stil, zeilen = 1, ueberlauf = androidx.compose.ui.text.style.TextOverflow.Visible)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Keil(voll: Boolean) {
    Canvas(Modifier.size(width = 19.dp, height = 27.dp)) {
        val p = Path().apply { moveTo(0f, 0f); lineTo(size.width, size.height / 2); lineTo(0f, size.height); close() }
        if (voll) drawPath(p, Schwarz) else drawPath(p, Schwarz, style = Stroke(width = 2.5.dp.toPx()))
    }
}

private fun Modifier.strichelLinie(): Modifier = this.drawBehind {
    val dicke = 3.dp.toPx(); val stueck = 8.dp.toPx(); val luecke = 6.dp.toPx()
    var y = 0f
    while (y < size.height) {
        drawRect(Schwarz, topLeft = androidx.compose.ui.geometry.Offset(0f, y), size = androidx.compose.ui.geometry.Size(dicke, minOf(stueck, size.height - y)))
        y += stueck + luecke
    }
}

private fun lyricsStil(sp: Float, fett: Boolean = false, farbe: androidx.compose.ui.graphics.Color = Schwarz) = TextStyle(fontFamily = Schmal, fontWeight = if (fett) FontWeight.Bold else FontWeight.SemiBold, fontSize = sp.sp, lineHeight = (sp * ZEILEN_FAKTOR).sp, color = farbe)

/** Schrift der Bühne. Jan wählte am 13.11. Probeseite B (40), am Ständer war ihm 40 dann zu groß für schnelle Songs: 34 "erstmal gut" (vorher 24–31). */
private const val BUEHNE_SP = 34f
/** Zeilenabstand der Lyrics (mal Schriftgröße). */
private const val ZEILEN_FAKTOR = 1.12f
/** Abstand der Bildschirmzeilen innerhalb EINER umbrochenen gesungenen Zeile (enger als zwischen zwei Zeilen). */
private const val REIHEN_FAKTOR = 1.04f

// ── Ansage / Pause zwischen den Songs ────────────────────────────────────────

@Composable
private fun AnsageAnsicht(navi: Navi, pause: show.jangregersen.buehne.spiel.Buehne.Pause, kommt: Song) {
    val b = App.ablage.jetzt
    val set = b.set(App.buehne.zustand.value.setId)
    val platz = set?.eintraege?.indexOfFirst { it.songId == kommt.id }?.let { if (it >= 0) "${it + 1} / ${set.eintraege.size}" else "" } ?: ""
    Lautstaerketasten { }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(Schwarz).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (pause.art == "Ansage") Symbol(Sym.MIKRO, Weiss, 22.dp)
            Column {
                Etikett("Zwischen den Songs", farbe = Weiss)
                T(if (pause.art == "Ansage") "Ansage läuft im Ohr" else "Stille Pause", titelStil(26.sp, Weiss), zeilen = 1)
            }
        }
        // B21: Restzeit kleiner als früher (150 sp), dafür Kapo und Tonart des nächsten Songs groß,
        // damit Jan sich in der Pause vorbereiten kann.
        Column(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Etikett("Gleich geht es weiter in")
            T(zeit(pause.restSek * 1000L), titelStil(92.sp).copy(lineHeight = 90.sp, fontFeatureSettings = "tnum"), zeilen = 1)
            val voll = if (pause.gesamtSek > 0) (((pause.gesamtSek - pause.restSek) * 10) / pause.gesamtSek).coerceIn(0, 10) else 0
            // Die Beschreibungszeile darunter ist seit 15.11. weg: Sie wiederholte nur den Kopf und
            // klebte bei wenig Platz an der Trennlinie.
            Kaestchen(10, voll, Schwarz, Modifier.width(250.dp), 8.dp)
        }
        Column(Modifier.padding(horizontal = 18.dp)) {
            Linie(dicke = 2.5.dp)
            val rueck by App.buehne.zustand.collectAsState()
            // Feste Höhe: "Rückgängig" (8 s nach "Anderer Song") verschiebt nichts.
            Row(Modifier.fillMaxWidth().padding(top = 4.dp).height(36.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Etikett("Als Nächstes${if (platz.isNotEmpty()) " · $platz" else ""} · ${zeit(kommt.dauerMs)}", Modifier.weight(1f))
                if (rueck.rueckgaengig != null) TextKnopf("Rückgängig", Modifier, Art.VOLL, 34.dp, 16.sp, radius = 10.dp) { App.buehne.rueckgaengig() }
            }
            T(kommt.titel, titelStil(34.sp).copy(lineHeight = 35.sp), zeilen = 2)
            Abstand(10.dp)
            KapoTonart(kommt)
            Abstand(12.dp)
        }
        // B20: Jeder Knopf sagt, was passiert. Seit 15.11. zweizeilig, damit kein Text abgeschnitten
        // wird. "Anderer Song" führt zur Liste: der angetippte Song ersetzt den wartenden, der
        // Countdown läuft weiter.
        Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Knopf(Modifier.fillMaxWidth(), Art.VOLL, 58.dp, onClick = { App.buehne.pauseUeberspringen() }) { f ->
                Symbol(Sym.PLAY, f, 20.dp); T("Jetzt starten", textStil(21.sp, f, FontWeight.Bold), zeilen = 1)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextKnopf("Anderer Song", Modifier.weight(1f), hoehe = 54.dp, groesse = 18.sp) { navi.zurSetliste() }
                TextKnopf("Anhalten", Modifier.weight(1f), hoehe = 54.dp, groesse = 18.sp) { App.buehne.stopp() }
            }
        }
    }
}


/**
 * Kapo und Tonart als zwei große Kästen (B21). Kapo 0 = "ohne", Tonart leer = "–", damit die Kästen
 * immer gleich stehen und nichts springt.
 */
@Composable
fun KapoTonart(song: Song, groesse: TextUnit = 44.sp, innen: Dp = 12.dp, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf("Kapo" to (if (song.kapo > 0) "${song.kapo}" else "ohne"), "Tonart" to song.tonart.ifBlank { "–" }).forEach { (et, wert) ->
                Column(Modifier.weight(1f).border(2.5.dp, Schwarz, RoundedCornerShape(14.dp)).padding(horizontal = innen, vertical = innen * 0.6f)) {
                    Etikett(et)
                    T(wert, titelStil(groesse).copy(lineHeight = groesse * 1.02f), zeilen = 1)
                }
            }
        }
        // 27.11.: Notiz für die Bühne (Song-Einstellungen), groß und fett direkt unter Kapo und Tonart.
        if (song.notiz.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Etikett("Notiz")
                T(song.notiz, textStil(if (groesse.value >= 40f) 26.sp else 22.sp, Schwarz, FontWeight.Bold), Modifier.weight(1f), zeilen = 2)
            }
        }
    }
}
