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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
// Reiter „Archiv“ und beim Füllen eines Sets. Filter enden mit der Ansicht, in der sie stehen. Im Reiter „Archiv“ ist
// nur dann einer an, wenn die Filterzeile zu sehen ist: Über die Buchstaben findet Jan immer jeden Song.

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
    val filter = ArchivFilter()
    /** Im Reiter „Archiv“: Über der Liste steht die schmale Filterzeile, aufgemacht mit dem Trichter im Buchstabenfeld. */
    var filterZeile by mutableStateOf(false)

    /** Im Reiter „Archiv“ zurück zu den Buchstaben. Der Filter ist damit wieder aus. */
    fun zuBuchstaben() { feld = true; filterZeile = false; filter.aus() }

    /** Warum die Liste leer ist: am Filter liegt es nur, wenn einer an ist (sonst ist der letzte Song des Buchstabens gelöscht). */
    val leerText: String get() = if (filter.aktiv) "Keine Songs mit diesem Filter." else "Kein Song mit „${buchstabe ?: '#'}“."
}

/**
 * Höhe einer Archiv-Zeile: Im Hauptbildschirm passen genau sechs. So stehen die Songs zu fast jedem Buchstaben ohne
 * Blättern da (bei Jans 68 Songs: 19 von 21 Buchstaben).
 */
val ARCHIV_ZEILE = 55.dp

/**
 * Das Archiv, im Hauptbildschirm und bei „Songs dazu“ gleich. Der ganze Platz gehört entweder den Buchstaben (Felder
 * größer als eine Fingerkuppe) oder der Liste. [posten] sind alle Songs, den Filter wendet der Block selbst an.
 * [mitFuss] („Songs dazu“) = unter der Liste stehen Pfeile und der Weg zurück zu den Buchstaben; ohne ihn ist das der
 * Reiter „‹ A–Z“, und im Buchstabenfeld steht der Trichter.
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
    val filter = blick.filter
    val sicht = remember(posten, filter.kapo, filter.tempo) { if (filter.aktiv) posten.filter { filter.passt(it.song) } else posten }
    // Jede Liste merkt sich ihre Stelle: Kommt Jan von den Einstellungen eines Songs zurück, steht sie noch dort.
    val schluessel = { c: Char? -> "$merk/${filter.kapo}/${filter.tempo}${if (blick.kuenstler) "K" else "T"}${c ?: ""}" }
    if (blick.feld) {
        Lautstaerketasten { }
        val zeigen = { c: Char?, mitFilter: Boolean ->
            // Frisch gewählt beginnt sie oben.
            SeitenGedaechtnis.seiten[schluessel(c)] = 0
            // Ein zweiter Tipp, noch auf den Buchstaben gemeint, soll keinen Song treffen.
            Tippsperre.setzen(500)
            blick.buchstabe = c
            blick.filterZeile = mitFilter
            blick.feld = false
        }
        val trichter = !mitFuss && remember(posten) { filterbar(posten.map { it.song }) }
        BuchstabenFeld(
            sicht, blick.kuenstler, modifier.padding(horizontal = 10.dp, vertical = 8.dp), onKuenstler = { blick.kuenstler = !blick.kuenstler },
            onFilter = if (trichter) ({ zeigen(null, true) }) else null
        ) { c -> zeigen(c, false) }
    } else Column(modifier) {
        if (blick.filterZeile) FilterStreifen(filter, posten) { SeitenGedaechtnis.seiten[schluessel(blick.buchstabe)] = 0 }
        SeitenListe(
            eintraege = remember(sicht, blick.buchstabe, blick.kuenstler) { sicht.zuBuchstabe(blick.buchstabe, blick.kuenstler) },
            zeilenHoehe = ARCHIV_ZEILE, modifier = Modifier.weight(1f), schluessel = schluessel(blick.buchstabe),
            oben = 0.dp, balken = !mitFuss, fussHoehe = if (mitFuss) ARCHIV_FUSS else 0.dp,
            fuss = { s, n, _, zur, vor -> if (mitFuss) ArchivFuss(s, n, zur, vor) { blick.feld = true } }, leer = leer
        ) { _, p -> key(p.song.id) { zeile(p) } }
    }
}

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

/**
 * 30.12.: Eine einzige Berührungsfläche für viele Felder. Mit einem Knopf pro Feld gingen Tipps auf den runden Ecken, in
 * den Lücken und mit abrollendem Finger verloren. Hier zählt, wo der Finger aufsetzt. [felder] sind die, die etwas tun,
 * [orte] ihre Plätze. [onDruck] sagt, welches gerade gedrückt ist (null = keins mehr).
 */
@Composable
private fun <F> Modifier.einTipp(felder: List<F>, orte: List<FeldOrt>, toleranz: Dp, onDruck: (F?) -> Unit, onTipp: (F) -> Unit): Modifier {
    val druck by rememberUpdatedState(onDruck)
    val tipp by rememberUpdatedState(onTipp)
    return pointerInput(felder, orte) {
        awaitEachGesture {
            val runter = awaitFirstDown()
            val feld = feldTreffer(runter.position.x, runter.position.y, orte, toleranz.toPx())?.let { felder[it] } ?: return@awaitEachGesture
            druck(feld)
            var gilt = false
            try {
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == runter.id } ?: break
                    if (!c.pressed) { c.consume(); gilt = true; break }
                    // Weit weggezogen = doch nicht gemeint. Ein abrollender Finger bleibt weit darunter.
                    if ((c.position - runter.position).getDistance() > 48.dp.toPx()) break
                }
            } finally { druck(null) }
            if (gilt) tipp(feld)
        }
    }
}

private enum class FeldTat { BUCHSTABE, ALLE, KUENSTLER, FILTER }

/** Ein Feld: [spalte] und [breite] in Sechsteln der Reihe. Es zeigt [text] oder ein [zeichen]. */
private class Feld(val tat: FeldTat, val text: String, val groesse: Int, val reihe: Int, val spalte: Float, val breite: Float,
    val beschreibung: String, val aktiv: Boolean, val voll: Boolean = false, val zeichen: Sym? = null)

/**
 * A bis Z, jeder Buchstabe immer an derselben Stelle (Jan 18.12.: keine Gruppen). Ohne Song: blass und ohne Rahmen.
 * In der letzten Reihe dazu die Person (Buchstaben nach Künstler, schwarz = an), der Trichter ([onFilter], 1.1.2027)
 * und „Alle“.
 */
@Composable
private fun BuchstabenFeld(posten: List<ArchivSong>, kuenstler: Boolean, modifier: Modifier, onKuenstler: () -> Unit, onFilter: (() -> Unit)?, onWahl: (Char?) -> Unit) {
    val mitFilter = onFilter != null
    val felder = remember(posten, kuenstler, mitFilter) {
        val da = posten.buchstaben(kuenstler)
        val zahl = posten.size
        val buchstabe = { c: Char, reihe: Int, spalte: Int -> Feld(FeldTat.BUCHSTABE, "$c", 34, reihe, spalte.toFloat(), 1f, "Buchstabe $c", c in da) }
        buildList {
            ('A'..'Z').forEachIndexed { i, c -> add(buchstabe(c, i / 6, i % 6)) }
            // Titel mit Ziffer oder Zeichen am Anfang („99 Luftballons“), nur wenn es welche gibt.
            var ab = 2f
            if ('#' in da) { add(buchstabe('#', 4, 2)); ab += 1f }
            if (posten.any { it.song.interpret.isNotBlank() }) {
                add(Feld(FeldTat.KUENSTLER, "", 0, 4, ab, 1f, if (kuenstler) "Nach Titel" else "Nach Künstler", true, voll = kuenstler, zeichen = Sym.PERSON)); ab += 1f
            }
            if (mitFilter) { add(Feld(FeldTat.FILTER, "", 0, 4, ab, 1f, "Filter", true, zeichen = Sym.TRICHTER)); ab += 1f }
            val rest = 6f - ab
            add(Feld(FeldTat.ALLE, when { zahl == 0 -> "Keine"; rest < 2f -> "Alle"; else -> "Alle $zahl" }, 24, 4, ab, rest, "Alle Songs", zahl > 0, voll = true))
        }
    }
    val los = { f: Feld ->
        when (f.tat) { FeldTat.BUCHSTABE -> onWahl(f.text.first()); FeldTat.ALLE -> onWahl(null); FeldTat.KUENSTLER -> onKuenstler(); FeldTat.FILTER -> onFilter?.invoke() ?: Unit }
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
        Box(Modifier.fillMaxSize().einTipp(aktive, orte, 14.dp, { gedrueckt = it }, los)) {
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
                ) { if (f.zeichen != null) Symbol(f.zeichen, farbe, 28.dp) else T(f.text, titelStil(f.groesse.sp, farbe), zeilen = 1, ueberlauf = TextOverflow.Visible) }
            }
        }
    }
}

// ── Filter ───────────────────────────────────────────────────────────────────

/**
 * Filter nach Kapo und Tempo. Er gehört zu der Ansicht, in der er steht, und ist weg, sobald Jan sie verlässt
 * (1.1.2027: „sie sollen wieder zurückgestellt werden nach exit aus der ansicht“).
 */
class ArchivFilter {
    /** -1 = alle, 0 = ohne Kapo, sonst der Bund. */
    var kapo by mutableStateOf(-1)
    var tempo by mutableStateOf(Tempo.OHNE)
    val aktiv: Boolean get() = kapo >= 0 || tempo != Tempo.OHNE
    /** Was gerade gilt, für die Kopfzeile: „Kapo 2 · schnell“. null = kein Filter. */
    val text: String? get() = listOfNotNull("Kapo $kapo".takeIf { kapo >= 0 }, Tempo.name(tempo).lowercase().takeIf { tempo != Tempo.OHNE }).joinToString(" · ").ifEmpty { null }

    fun passt(s: Song) = (kapo < 0 || s.bund == kapo) && (tempo == Tempo.OHNE || s.tempo == tempo)
    fun aus() { kapo = -1; tempo = Tempo.OHNE }
    /** Ein Tipp wählt, noch einer auf dasselbe nimmt es zurück. */
    fun kapoTipp(k: Int) { kapo = if (kapo == k) -1 else k }
    fun tempoTipp(t: Int) { tempo = if (tempo == t) Tempo.OHNE else t }
    /** Gibt es mit diesem Kapo bzw. Tempo Songs, zusammen mit dem, was sonst schon gewählt ist? */
    fun hatKapo(songs: List<Song>, k: Int) = songs.any { it.bund == k && (tempo == Tempo.OHNE || it.tempo == tempo) }
    fun hatTempo(songs: List<Song>, t: Int) = songs.any { it.tempo == t && (kapo < 0 || it.bund == kapo) }
}

private val Song.bund: Int get() = kapo.coerceAtLeast(0)

/** Die Kapos, die unter diesen Songs vorkommen, 0 = ohne. */
fun kapos(songs: List<Song>): List<Int> = songs.map { it.bund }.distinct().sorted()

/** Lohnt sich ein Filter? Mit überall demselben Kapo und ohne Tempo hätte er nur Felder ohne Wirkung. */
fun filterbar(songs: List<Song>) = kapos(songs).size > 1 || songs.any { it.tempo != Tempo.OHNE }

private val STREIFEN = 50.dp

/** Ein Feld der Filterzeile: [ab] und [breite] in Breiten eines Kapo-Felds. */
private class StreifenFeld(val zeichen: Sym?, val text: String, val ab: Float, val breite: Float, val beschreibung: String, val an: Boolean, val aktiv: Boolean, val tat: () -> Unit)

/**
 * Die schmale Filterzeile über der Liste (1.1.2027, Jans Wahl: „möglichst dezent … gerne auch mit Symbolen“): Trichter,
 * Kapo, dann drei Noten für langsam, mittel, schnell. Gewählt ist schwarz, noch ein Tipp nimmt es zurück. Solange etwas
 * gewählt ist, ist auch der Trichter schwarz, und ein Tipp auf ihn setzt alles zurück. Was keinen Song brächte, ist blass.
 */
@Composable
private fun FilterStreifen(filter: ArchivFilter, posten: List<ArchivSong>, onAnders: () -> Unit) {
    val felder = remember(posten, filter.kapo, filter.tempo) {
        val songs = posten.map { it.song }
        buildList {
            // Der Griff reicht bis über das Kapo-Zeichen daneben: Auch ein Tipp darauf setzt zurück.
            add(StreifenFeld(Sym.TRICHTER, "", 0f, 1.25f, "Filter aus", filter.aktiv, filter.aktiv) { filter.aus() })
            var ab = KAPO_AB
            kapos(songs).takeIf { it.size > 1 }?.forEach { k ->
                add(StreifenFeld(null, "$k", ab, 1f, "Kapo $k", filter.kapo == k, filter.hatKapo(songs, k)) { filter.kapoTipp(k) }); ab += 1f
            }
            if (songs.any { it.tempo != Tempo.OHNE }) listOf(Tempo.LANGSAM to Sym.NOTE_LANGSAM, Tempo.MITTEL to Sym.NOTE_MITTEL, Tempo.SCHNELL to Sym.NOTE_SCHNELL).forEachIndexed { i, (t, z) ->
                add(StreifenFeld(z, "", ab + 0.4f + i * 1.15f, 1.15f, Tempo.name(t), filter.tempo == t, filter.hatTempo(songs, t)) { filter.tempoTipp(t) })
            }
        }
    }
    val mitKapo = felder.any { it.text.isNotEmpty() }
    val ende = felder.last().let { it.ab + it.breite }
    var gedrueckt by remember { mutableStateOf<StreifenFeld?>(null) }
    Column {
        BoxWithConstraints(Modifier.fillMaxWidth().height(STREIFEN)) {
            val rand = 6.dp
            val eins = (maxWidth - rand * 2) / ende
            val dichte = LocalDensity.current
            val aktive = remember(felder) { felder.filter { it.aktiv } }
            val orte = remember(aktive, maxWidth) {
                with(dichte) {
                    aktive.map { f ->
                        val breite = if (f.zeichen == Sym.TRICHTER && mitKapo) KAPO_AB else f.breite
                        FeldOrt((rand + eins * f.ab).toPx(), 0f, (rand + eins * (f.ab + breite)).toPx(), STREIFEN.toPx())
                    }
                }
            }
            Box(Modifier.fillMaxSize().einTipp(aktive, orte, 8.dp, { gedrueckt = it }) { f -> f.tat(); onAnders() }) {
                felder.forEach { f ->
                    val dunkel = f.aktiv && f.an != (gedrueckt === f)
                    // Der Trichter ist ohne Filter nur ein Zeichen, kein blasses Feld.
                    val farbe = when { dunkel -> Weiss; f.aktiv || f.zeichen == Sym.TRICHTER -> Schwarz; else -> FeldLeer }
                    Box(
                        Modifier.offset(rand + eins * f.ab, 5.dp).width(eins * f.breite).height(STREIFEN - 10.dp).padding(horizontal = 1.dp)
                            .clip(RoundedCornerShape(9.dp)).background(if (dunkel) Schwarz else Weiss)
                            .semantics { contentDescription = f.beschreibung; selected = f.an; if (f.aktiv) onClick { f.tat(); onAnders(); true } else disabled() },
                        contentAlignment = Alignment.Center
                    ) { if (f.zeichen != null) Symbol(f.zeichen, farbe, 24.dp) else T(f.text, titelStil(27.sp, farbe), zeilen = 1, ueberlauf = TextOverflow.Visible) }
                }
                if (mitKapo) Box(Modifier.offset(rand + eins * 1.25f, 0.dp).width(eins * (KAPO_AB - 1.25f)).height(STREIFEN), contentAlignment = Alignment.Center) { Symbol(Sym.KAPO, Schwarz, 19.dp) }
                val noten = felder.firstOrNull { it.zeichen == Sym.NOTE_LANGSAM }
                if (mitKapo && noten != null) Box(Modifier.offset(rand + eins * (noten.ab - 0.2f) - 1.dp, 12.dp).width(2.dp).height(STREIFEN - 24.dp).background(Schwarz))
            }
        }
        Linie(dicke = 2.dp)
    }
}

/** Hier beginnen die Kapo-Felder, davor stehen Trichter und Kapo-Zeichen. */
private const val KAPO_AB = 2.25f

// ── Songs für ein Set wählen (Set bearbeiten → „Songs dazu“) ──────────────────

/**
 * Filter in EINER Zeile (18.12.): links Kapo (nur die Bünde, die vorkommen), rechts ein Tempo-Knopf,
 * der bei jedem Tipp weiterschaltet und immer sagt, was gerade gilt.
 */
@Composable
private fun FilterZeile(filter: ArchivFilter, alle: List<Song>, modifier: Modifier = Modifier) {
    val werte = (kapos(alle) + listOfNotNull(filter.kapo.takeIf { it >= 0 })).distinct().sorted()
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
    val blick = seite.blick
    val filter = blick.filter
    val posten = remember(b.songs) { b.archivListe(null, emptySet()) }
    var antwort by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = blick.feld) { blick.feld = false }
    Column(Modifier.fillMaxSize()) {
        // Der Pfeil tut dasselbe wie die Taste am Gerät: Stehen die Buchstaben da, erst zurück zur Liste (1.1.2027).
        KopfBand("Songs dazu", zielSet.name, zurueck = { if (blick.feld) blick.feld = false else navi.zurueck() }, rechts = { WeisserKnopfImBand("Fertig") { navi.zurueck() } })
        SetLaenge(zielSet, b, antwort)
        LaunchedEffect(antwort) { if (antwort != null) { kotlinx.coroutines.delay(5000); antwort = null } }
        FilterZeile(filter, b.songs, Modifier.padding(start = 10.dp, end = 10.dp, top = 6.dp))
        ArchivBlock(
            blick, posten, "setarchiv${zielSet.id}", Modifier.weight(1f), mitFuss = true,
            leer = { T(if (b.songs.isEmpty()) "Noch keine Songs. Neue Songs kommen vom Laptop: in der Werkstatt „Abgleichen“." else blick.leerText, titelStil(24.sp), Modifier.padding(18.dp)) }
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
