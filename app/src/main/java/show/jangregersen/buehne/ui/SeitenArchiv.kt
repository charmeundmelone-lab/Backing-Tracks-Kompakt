package show.jangregersen.buehne.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import show.jangregersen.buehne.App
import show.jangregersen.buehne.daten.ArchivSong
import show.jangregersen.buehne.daten.Bestand
import show.jangregersen.buehne.daten.SetListe
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.Tempo
import show.jangregersen.buehne.daten.anderesSet
import show.jangregersen.buehne.daten.archivListe
import show.jangregersen.buehne.daten.buchstaben
import show.jangregersen.buehne.daten.dauerMs
import show.jangregersen.buehne.daten.hat
import show.jangregersen.buehne.daten.mitPausenMs
import show.jangregersen.buehne.daten.songsHinzufuegen
import show.jangregersen.buehne.daten.zuBuchstabe

// ── Archiv (1.1.2027, Jan nach Silvester: „songsuche ist auch fummelig“) ──
//
// Jeder Song ist zwei Tipps entfernt: Buchstabe, Titel. Zuerst kommt immer das Buchstabenfeld, danach stehen nur die
// Songs mit diesem Buchstaben da, fast immer ohne Blättern. Ein Feld schaltet auf Künstler um. Derselbe Baustein im
// Reiter „Archiv“ und beim Füllen eines Sets. Filter gibt es nur dort, und sie enden mit der Seite.

fun songInfo(s: Song): String = listOfNotNull(
    s.tonart.takeIf { it.isNotBlank() },
    if (s.kapo > 0) "Kapo ${s.kapo}" else null,
    if (s.bpm > 0) "${s.bpm} BPM" else null
).joinToString(" · ").ifEmpty { s.interpret }

/** Was im Archiv gerade zu sehen ist: das Buchstabenfeld oder die Songs zu einem Buchstaben ([buchstabe] null = alle). */
class ArchivBlick(feld: Boolean) {
    var feld by mutableStateOf(feld)
    var buchstabe by mutableStateOf<Char?>(null)
    /** Die Buchstaben meinen den Künstler statt den Titel. */
    var kuenstler by mutableStateOf(false)
}

/**
 * Höhe einer Archiv-Zeile: Im Hauptbildschirm passen genau sechs. So stehen die Songs zu fast jedem Buchstaben ohne
 * Blättern da (bei Jans 68 Songs: 19 von 21 Buchstaben).
 */
val ARCHIV_ZEILE = 55.dp

/**
 * Das Archiv, im Hauptbildschirm und bei „Songs dazu“ gleich. Der ganze Platz gehört entweder den Buchstaben (Felder
 * größer als eine Fingerkuppe) oder der Liste. [mitFuss] = unter der Liste stehen Pfeile und der Weg zurück zu den
 * Buchstaben; ohne ihn ist das der Reiter „‹ A–Z“.
 */
@Composable
fun ArchivBlock(
    blick: ArchivBlick,
    posten: List<ArchivSong>,
    merk: String,
    modifier: Modifier = Modifier,
    mitFuss: Boolean = false,
    leer: @Composable () -> Unit,
    zeile: @Composable (ArchivSong) -> Unit
) {
    if (blick.feld) {
        Lautstaerketasten { }
        BuchstabenFeld(posten, blick.kuenstler, modifier.padding(horizontal = 10.dp, vertical = 8.dp), onKuenstler = { blick.kuenstler = !blick.kuenstler }) { c ->
            // Frisch gewählt beginnt die Liste oben. Kommt Jan von den Einstellungen eines Songs zurück, steht sie noch dort.
            SeitenGedaechtnis.seiten[seitenSchluessel(merk, blick.kuenstler, c)] = 0
            // Ein zweiter Tipp, noch auf den Buchstaben gemeint, soll keinen Song treffen.
            Tippsperre.setzen(500)
            blick.buchstabe = c
            blick.feld = false
        }
    } else SeitenListe(
        eintraege = remember(posten, blick.buchstabe, blick.kuenstler) { posten.zuBuchstabe(blick.buchstabe, blick.kuenstler) },
        zeilenHoehe = ARCHIV_ZEILE, modifier = modifier, schluessel = seitenSchluessel(merk, blick.kuenstler, blick.buchstabe),
        oben = 0.dp, balken = !mitFuss, fussHoehe = if (mitFuss) ARCHIV_FUSS else 0.dp,
        fuss = { s, n, _, zur, vor -> if (mitFuss) ArchivFuss(s, n, zur, vor) { blick.feld = true } }, leer = leer
    ) { _, p -> key(p.song.id) { zeile(p) } }
}

private fun seitenSchluessel(merk: String, kuenstler: Boolean, c: Char?) = "$merk${if (kuenstler) "K" else "T"}${c ?: ""}"

private val ARCHIV_FUSS = 56.dp

/** Unter der Liste: zurück und vor blättern, in der Mitte zum Buchstabenfeld. Alles daumengroß. */
@Composable
private fun ArchivFuss(seite: Int, seiten: Int, zurueck: () -> Unit, vor: () -> Unit, onFeld: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(ARCHIV_FUSS).padding(horizontal = 10.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SymbolKnopf(Sym.LINKS, "Vorige Seite", Modifier.width(74.dp), hoehe = 46.dp, groesse = 20.dp, aktiv = seite > 0, onClick = zurueck)
        Knopf(Modifier.weight(1f), Art.VOLL, 46.dp, beschreibung = "Buchstaben", onClick = onFeld) { f ->
            T("A–Z", titelStil(26.sp, f), zeilen = 1)
            if (seiten > 1) T("Seite ${seite + 1} / $seiten", textStil(14.sp, f), zeilen = 1)
        }
        SymbolKnopf(Sym.RECHTS, "Nächste Seite", Modifier.width(74.dp), hoehe = 46.dp, groesse = 20.dp, aktiv = seite < seiten - 1, onClick = vor)
    }
}

// ── Buchstabenfeld ───────────────────────────────────────────────────────────

private val FeldLeer = androidx.compose.ui.graphics.Color(0xFFBDBDBD)

/** Rechteck eines Felds in Pixeln, für [feldTreffer]. */
class FeldOrt(val links: Float, val oben: Float, val rechts: Float, val unten: Float)

/**
 * Welches Feld meint der Finger? Das, in dem er liegt; daneben (Lücke, runde Ecke, blasser Nachbar) das
 * nächste innerhalb von [toleranz]. null = nichts in der Nähe. [orte] enthält nur Felder, die etwas tun.
 */
fun feldTreffer(x: Float, y: Float, orte: List<FeldOrt>, toleranz: Float): Int? {
    var bestes: Int? = null
    var bisher = Float.MAX_VALUE
    orte.forEachIndexed { i, o ->
        val dx = maxOf(o.links - x, 0f, x - o.rechts)
        val dy = maxOf(o.oben - y, 0f, y - o.unten)
        val weg = dx * dx + dy * dy
        if (weg < bisher) { bisher = weg; bestes = i }
    }
    return bestes.takeIf { bisher <= toleranz * toleranz }
}

private enum class FeldTat { BUCHSTABE, ALLE, KUENSTLER }

/** Ein Feld: [spalte] und [breite] in Sechsteln der Reihe. */
private class Feld(val tat: FeldTat, val text: String, val groesse: Int, val reihe: Int, val spalte: Float, val breite: Float,
    val beschreibung: String, val aktiv: Boolean, val voll: Boolean = false)

/**
 * A bis Z, jeder Buchstabe immer an derselben Stelle (Jan 18.12.: keine Gruppen). Ohne Song: blass und ohne Rahmen.
 * In der letzten Reihe dazu „Künstler“ (bzw. zurück zu „Titel“) und „Alle“.
 *
 * 30.12.: Eine einzige Berührungsfläche für alles. Mit einem Knopf pro Buchstabe gingen Tipps auf den runden
 * Ecken, in den Lücken und mit abrollendem Finger verloren. Jetzt zählt, wo der Finger aufsetzt.
 */
@Composable
private fun BuchstabenFeld(posten: List<ArchivSong>, kuenstler: Boolean, modifier: Modifier, onKuenstler: () -> Unit, onWahl: (Char?) -> Unit) {
    val felder = remember(posten, kuenstler) {
        val da = posten.buchstaben(kuenstler)
        val zahl = posten.size
        val buchstabe = { c: Char, reihe: Int, spalte: Int -> Feld(FeldTat.BUCHSTABE, "$c", 34, reihe, spalte.toFloat(), 1f, "Buchstabe $c", c in da) }
        buildList {
            ('A'..'Z').forEachIndexed { i, c -> add(buchstabe(c, i / 6, i % 6)) }
            // Titel mit Ziffer oder Zeichen am Anfang („99 Luftballons“), nur wenn es welche gibt.
            val ab = if ('#' in da) { add(buchstabe('#', 4, 2)); 3f } else 2f
            val mitKuenstler = posten.any { it.song.interpret.isNotBlank() }
            val b = if (mitKuenstler) (6f - ab) / 2 else 0f
            if (mitKuenstler) add(Feld(FeldTat.KUENSTLER, if (kuenstler) "Titel" else "Künstler", 23, 4, ab, b, if (kuenstler) "Nach Titel" else "Nach Künstler", true))
            add(Feld(FeldTat.ALLE, if (zahl > 0) "Alle $zahl" else "Keine", 24, 4, ab + b, 6f - ab - b, "Alle Songs", zahl > 0, voll = true))
        }
    }
    val los by rememberUpdatedState { f: Feld ->
        when (f.tat) { FeldTat.BUCHSTABE -> onWahl(f.text.first()); FeldTat.ALLE -> onWahl(null); FeldTat.KUENSTLER -> onKuenstler() }
    }
    var gedrueckt by remember { mutableStateOf<Feld?>(null) }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val luecke = 6.dp
        val b = (maxWidth - luecke * 5) / 6
        val h = (maxHeight - luecke * 4) / 5
        val dichte = LocalDensity.current
        val aktive = remember(felder) { felder.filter { it.aktiv } }
        val orte = remember(aktive, maxWidth, maxHeight) {
            with(dichte) {
                aktive.map { f ->
                    val x = (b + luecke) * f.spalte; val y = (h + luecke) * f.reihe
                    FeldOrt(x.toPx(), y.toPx(), (x + b * f.breite + luecke * (f.breite - 1f)).toPx(), (y + h).toPx())
                }
            }
        }
        Box(Modifier.fillMaxSize().pointerInput(aktive, orte) {
            awaitEachGesture {
                val runter = awaitFirstDown()
                val feld = feldTreffer(runter.position.x, runter.position.y, orte, 14.dp.toPx())?.let { aktive[it] } ?: return@awaitEachGesture
                gedrueckt = feld
                var gilt = false
                try {
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == runter.id } ?: break
                        if (!c.pressed) { c.consume(); gilt = true; break }
                        // Weit weggezogen = doch nicht gemeint. Ein abrollender Finger bleibt weit darunter.
                        if ((c.position - runter.position).getDistance() > 48.dp.toPx()) break
                    }
                } finally { gedrueckt = null }
                if (gilt) los(feld)
            }
        }) {
            felder.forEach { f ->
                // Beim Drücken sofort umgekehrt: auf E-Ink die einzige Rückmeldung, dass der Tipp ankam.
                val dunkel = f.aktiv && f.voll != (gedrueckt === f)
                val form = RoundedCornerShape(12.dp)
                val farbe = when { !f.aktiv -> FeldLeer; dunkel -> Weiss; else -> Schwarz }
                Box(
                    Modifier.offset((b + luecke) * f.spalte, (h + luecke) * f.reihe).width(b * f.breite + luecke * (f.breite - 1f)).height(h)
                        .clip(form).background(if (dunkel) Schwarz else Weiss)
                        .then(if (f.aktiv) Modifier.border(2.5.dp, Schwarz, form) else Modifier)
                        .semantics { contentDescription = f.beschreibung; if (f.aktiv) onClick { los(f); true } else disabled() },
                    contentAlignment = Alignment.Center
                ) { T(f.text, titelStil(f.groesse.sp, farbe), zeilen = 1, ueberlauf = TextOverflow.Visible) }
            }
        }
    }
}

// ── Songs für ein Set wählen (Set bearbeiten → „Songs dazu“) ──────────────────

/**
 * Filter beim Zusammenstellen eines Sets. Er gehört zu der Seite, auf der er steht, und ist weg, sobald Jan sie verlässt
 * (1.1.2027: „sie sollen wieder zurückgestellt werden nach exit aus der ansicht“).
 */
class ArchivFilter {
    /** -1 = alle, 0 = ohne Kapo, sonst der Bund. */
    var kapo by mutableStateOf(-1)
    var tempo by mutableStateOf(Tempo.OHNE)
    fun passt(s: Song) = (kapo < 0 || s.kapo.coerceAtLeast(0) == kapo) && (tempo == Tempo.OHNE || s.tempo == tempo)
}

/**
 * Filter in EINER Zeile (18.12.): links Kapo (nur die Bünde, die vorkommen), rechts ein Tempo-Knopf,
 * der bei jedem Tipp weiterschaltet und immer sagt, was gerade gilt.
 */
@Composable
private fun FilterZeile(filter: ArchivFilter, alle: List<Song>, modifier: Modifier = Modifier) {
    val werte = (alle.map { it.kapo.coerceAtLeast(0) } + listOfNotNull(filter.kapo.takeIf { it >= 0 })).distinct().sorted()
    Row(modifier.fillMaxWidth().height(38.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (werte.size >= 2) {
            T("Kapo", textStil(15.sp, gewicht = FontWeight.Bold), zeilen = 1)
            val optionen = listOf("alle") + werte.map { if (it == 0) "ohne" else "$it" }
            val gewaehlt = if (filter.kapo < 0) 0 else werte.indexOf(filter.kapo) + 1
            Box(Modifier.weight(1f)) { Segmente(optionen, gewaehlt, hoehe = 38.dp, groesse = 16.sp, breitNachText = true) { i -> filter.kapo = if (i == 0) -1 else werte[i - 1] } }
        } else Box(Modifier.weight(1f))
        if (alle.any { it.tempo != Tempo.OHNE }) {
            val an = filter.tempo != Tempo.OHNE
            val form = RoundedCornerShape(12.dp)
            Box(
                Modifier.height(38.dp).width(84.dp).clip(form).background(if (an) Schwarz else Weiss).border(2.5.dp, Schwarz, form)
                    .semantics { contentDescription = "Tempo-Filter: ${if (an) Tempo.name(filter.tempo) else "alle"}" }
                    .tipp { filter.tempo = (filter.tempo + 1) % 4 },
                contentAlignment = Alignment.Center
            ) { T(if (an) Tempo.name(filter.tempo) else "Tempo", textStil(16.sp, if (an) Weiss else Schwarz, FontWeight.Bold), zeilen = 1) }
        }
    }
}

/**
 * Oben immer die Länge des Sets, sie zählt bei jedem Tipp mit (30.12.). Kein schwarzer Hinweis über der
 * Liste (Jan: „nimmt mir den Platz auf dem Bildschirm“): Das Zeichen an der Zeile und die Länge sagen alles, die
 * eine Antwort, die es braucht („steht schon in Set 2“), steht in der Zeile, in der sonst die Erklärung steht.
 * Hier tut die ganze Zeile dasselbe wie ihr Zeichen: dazu, noch einmal = wieder raus.
 */
@Composable
fun ArchivSeite(navi: Navi, seite: Seite.Archiv) {
    val b by App.ablage.stand.collectAsState()
    val zielSet = b.set(seite.zielSetId) ?: run { WegHier(navi); return }
    val filter = seite.filter
    val blick = seite.blick
    val posten = remember(b.songs, filter.kapo, filter.tempo) { b.archivListe(null, emptySet()) { filter.passt(it) } }
    var antwort by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = blick.feld) { blick.feld = false }
    Column(Modifier.fillMaxSize()) {
        KopfBand("Songs dazu", zielSet.name, zurueck = { navi.zurueck() }, rechts = { WeisserKnopfImBand("Fertig") { navi.zurueck() } })
        SetLaenge(zielSet, b, antwort)
        LaunchedEffect(antwort) { if (antwort != null) { kotlinx.coroutines.delay(5000); antwort = null } }
        FilterZeile(filter, b.songs, Modifier.padding(start = 10.dp, end = 10.dp, top = 6.dp))
        ArchivBlock(
            blick, posten, "setarchiv${zielSet.id}/${filter.kapo}/${filter.tempo}", Modifier.weight(1f), mitFuss = true,
            leer = { T(if (b.songs.isEmpty()) "Noch keine Songs. Neue Songs kommen vom Laptop: in der Werkstatt „Abgleichen“." else "Keine Songs mit diesem Filter.", titelStil(24.sp), Modifier.padding(18.dp)) }
        ) { p ->
            val s = p.song
            val drin = zielSet.hat(s.id)
            val anderes = b.anderesSet(zielSet.id, s.id)
            val umschalten = {
                antwort = null
                when {
                    drin -> App.buehne.ausSetNehmen(zielSet.id, s.id, zeigen = false)
                    anderes != null -> antwort = "Steht schon in „$anderes“."
                    else -> App.ablage.aendern { it.songsHinzufuegen(zielSet.id, listOf(s.id)) }
                }
            }
            SongZeile(
                s, if (!drin && anderes != null) ZeilenArt.VERGEBEN else ZeilenArt.OFFEN, ARCHIV_ZEILE, 24,
                vorne = when { blick.kuenstler -> s.interpret; !drin && anderes != null -> anderes; else -> "" }, mitText = true,
                zeichen = when { drin -> Zeichen.RAUS; anderes != null -> null; else -> Zeichen.DAZU }, imArchiv = true,
                onZeichen = umschalten, onLang = { navi.zu(Seite.Editor(s.id)) }, onTipp = null
            )
        }
    }
}

/** Wie lang das Set ist: groß die Musik, daneben mit den Pausen dazwischen. Steht über jeder Seite, die ein Set verändert. */
@Composable
fun SetLaenge(set: SetListe, b: Bestand, antwort: String? = null) {
    val musik = set.dauerMs(b)
    val ganz = set.mitPausenMs(b)
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth().height(46.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            T(minuten(musik), titelStil(40.sp).copy(fontFeatureSettings = "tnum"), Modifier.weight(1f).semantics { contentDescription = "Set-Länge ${minuten(musik)}" }, zeilen = 1)
            // Eine Antwort („Steht schon in Set 2“) steht ein paar Sekunden hier; die Länge links bleibt immer stehen.
            if (antwort != null) T(antwort, textStil(16.sp, gewicht = FontWeight.Bold).knapp(), Modifier.weight(1.6f), zeilen = 2)
            else Column(horizontalAlignment = Alignment.End) {
                T("${set.eintraege.size} ${if (set.eintraege.size == 1) "Song" else "Songs"}", textStil(16.sp, gewicht = FontWeight.Bold).knapp(), zeilen = 1)
                T(if (minuten(ganz) != minuten(musik)) "mit Pausen ${minuten(ganz)}" else "nur Musik", textStil(16.sp).knapp(), zeilen = 1)
            }
        }
        Linie(dicke = 2.5.dp)
    }
}
