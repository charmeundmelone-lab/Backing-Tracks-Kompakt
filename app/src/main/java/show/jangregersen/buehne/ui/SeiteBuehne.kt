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
import androidx.compose.foundation.layout.offset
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
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.pauseDanach
import show.jangregersen.buehne.spiel.Folge
import show.jangregersen.buehne.spiel.folge
import show.jangregersen.buehne.spiel.kapoSchritt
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
        if (zurueckAmEnde && !z.probe && (z.songId != start.first || z.pause != null)) navi.vomText()
    }
    // In der Pause zeigt der Hauptbildschirm den nächsten Song mit Kapo und Tonart (30.12.).
    if (z.pause != null && !z.probe) return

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
    val pos by App.buehne.position.collectAsState()
    val angespielt = z.spielt || pos > 0
    // Die Bühne ist offen: Diesen Start hat der Hauptbildschirm nicht mehr zu beantworten
    // (sonst ginge der Text nach "Liste" sofort wieder auf).
    LaunchedEffect(z.startNr) { HauptZustand.gesehenerStart = z.startNr }
    // Hierher kommt Jan auch aus „Bearbeiten“ im Archiv: Auf der Textseite wartet keine Pause mehr.
    LaunchedEffect(Unit) { App.buehne.pauseHalten(false) }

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
            else OhneText(song)
        }
        // Im Foto-Test (Testblick) auch bei der Probe, damit der Text so viel Platz hat wie live.
        val testblick by Testblick.position.collectAsState()
        if (!z.probe || testblick != null) DanachBlock(folge(b, z), song, z.rueckgaengig != null, z.eingriffText)
        // Drei Knöpfe, immer an derselben Stelle (15.11.): Liste · Play/Pause · Beenden bzw. Überspringen.
        val knopfH = if (song.lyrics.isNotBlank()) 54.dp else 62.dp // 12.12.: bei Text etwas flacher, mehr Platz für die Zeilen
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = if (song.lyrics.isNotBlank()) 7.dp else 14.dp, top = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Knopf(Modifier.weight(1f), hoehe = knopfH, beschreibung = "Zur Setliste", onClick = { if (z.probe) navi.zurueck() else navi.vomText() }) { f ->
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
                    if (App.buehne.stoppTipp()) navi.vomText()
                }) { f ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Symbol(Sym.STOP, f, 18.dp)
                        T("Stopp", textStil(15.sp, f, FontWeight.Bold), zeilen = 1)
                    }
                }
                // 21.11.: immer dieselben Knöpfe wie in der Leiste; vor dem Start hat Stopp nur einen dünnen Rand.
                else -> Knopf(Modifier.weight(1f), Art.DUENN, knopfH, aktiv = false, beschreibung = "Stopp", onClick = { }) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        StoppLeer(Schwarz)
                        T("Stopp", textStil(15.sp, Schwarz, FontWeight.Bold), zeilen = 1)
                    }
                }
            }
        }
    }
    }
}

/** Probehören eines Songs ohne Text: nur Kapo und Tonart groß. Live zeigt Songs ohne Text der Hauptbildschirm. */
@Composable
private fun OhneText(song: Song) {
    // Die Lautstärketasten haben hier nichts zu blättern: nicht an Android weitergeben (sonst
    // blitzt der Lautstärkebalken auf und der Pegel springt kurz).
    Lautstaerketasten { }
    KapoTonart(song, 44.sp, 12.dp, Modifier.padding(horizontal = 14.dp, vertical = 12.dp))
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
        Column(Modifier.fillMaxWidth().background(Schwarz).padding(start = 18.dp, end = 18.dp, top = 2.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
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

/**
 * Unter dem Text: was danach kommt, immer an derselben Stelle. 30.12. (Jan: „Ich verpasse manchmal Tonart
 * und Kapo zum nächsten Song“): Kapo und Tonart stehen jetzt schon während des Songs als Schild dabei,
 * schwarz gefüllt, wenn der Kapo wandert. Feste Höhen, nichts verschiebt sich. Die Höhe ist knapp gerechnet:
 * Am Mudita (Statuszeile 36 dp) kostet jedes dp mehr eine Textzeile pro Hälfte, deshalb dort nachmessen.
 */
@Composable
private fun DanachBlock(folge: Folge, aktuell: Song, rueckgaengig: Boolean, eingriff: String?) {
    val naechster = folge.song
    Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 2.dp)) {
        Linie(dicke = 2.5.dp)
        Row(Modifier.fillMaxWidth().padding(top = 1.dp).height(53.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Row(Modifier.fillMaxWidth().height(26.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Etikett(if (folge.folgeSet != null) "Danach · ${folge.folgeSet.name}" else "Danach", Modifier.weight(1f, fill = false).padding(end = 3.dp))
                        if (naechster != null && !rueckgaengig) {
                            val (sym, text) = when {
                                !folge.weiter -> Sym.STOP to "hält an"
                                aktuell.ansageNachher.isNotBlank() -> Sym.MIKRO to "Ansage ${zeit(aktuell.ansageNachherMs)}"
                                naechster.ansageVorher.isNotBlank() -> Sym.MIKRO to "Ansage ${zeit(naechster.ansageVorherMs)}"
                                aktuell.pauseDanach > 0 -> null to "Pause ${pauseText(aktuell.pauseDanach)}"
                                else -> null to "ohne Pause"
                            }
                            if (sym != null) Symbol(sym, Schwarz, 13.dp)
                            T(text, textStil(15.sp).knapp(), zeilen = 1)
                        }
                    }
                    if (naechster != null) KapoSchild(naechster, auffaellig = kapoSchritt(aktuell, naechster)?.wechsel == true, aufSchwarz = false, hoehe = 26.dp, groesse = 20)
                }
                // Der Titel hat die ganze Breite für sich (Jan, 30.12.: „Wenn der Danach-Song zu lang ist, ist er nicht erkennbar“).
                Box(Modifier.fillMaxWidth().height(27.dp).offset(y = (-5).dp), contentAlignment = Alignment.CenterStart) {
                    // 30.12. (Fußschalter): Schleife, Sprung oder „Band weg“ steht dort, wo Jan ohnehin nach „Danach“ schaut.
                    if (eingriff != null) Box(Modifier.fillMaxWidth().height(26.dp).clip(RoundedCornerShape(10.dp)).background(Schwarz).padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                        T(eingriff, titelStil(20.sp, Weiss), zeilen = 1)
                    } else PassenderTitel(naechster?.titel ?: if (folge.ohneSet) "im Archiv wählen" else "Set zu Ende", { titelStil(it).knapp() }, 25)
                }
            }
            // Nach dem Antippen eines Songs (8 s): Rückgängig genau dort, wo man das Ergebnis sieht.
            if (rueckgaengig) TextKnopf("Rückgängig", Modifier, Art.VOLL, 48.dp, 16.sp, radius = 12.dp) { App.buehne.rueckgaengig() }
        }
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
private val TRENN_HOEHE = 6.dp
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
    BoxWithConstraints(modifier.padding(start = 8.dp, end = 10.dp, top = 2.dp, bottom = 0.dp)) {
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
