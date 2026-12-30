package show.jangregersen.buehne.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import show.jangregersen.buehne.daten.Bestand
import show.jangregersen.buehne.daten.SetListe
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.dauerMs
import show.jangregersen.buehne.daten.mitPausenMs
import show.jangregersen.buehne.daten.Tempo
import show.jangregersen.buehne.daten.archivListe
import show.jangregersen.buehne.daten.schonImGig
import show.jangregersen.buehne.daten.songsHinzufuegen
import show.jangregersen.buehne.daten.anderesSet
import java.text.Normalizer

// ── Archiv (18.12., Jan: „Die Optik des Archivs gefällt mir nicht. Ich muss da schneller sein.“) ──
//
// Eine Liste für alles: oben die Songs A–Z, die heute noch nicht gespielt sind, darunter abgesetzt
// „Heute gespielt“. Rechts eine Buchstabenleiste: Tipp (oder Finger daraufhalten und gleiten)
// springt sofort zum Buchstaben. Ein Filter oben (Kapo, Tempo). Rechts an jeder Zeile steht, wo der
// Song heute steht (JETZT, DANACH, Set-Name). Dieselbe Liste im Reiter „Archiv“ und beim Füllen eines Sets.

fun buchstabe(titel: String): Char {
    val c = Normalizer.normalize(titel.trim().take(1), Normalizer.Form.NFD).firstOrNull()?.uppercaseChar() ?: '#'
    return if (c in 'A'..'Z') c else '#'
}

fun songInfo(s: Song): String = listOfNotNull(
    s.tonart.takeIf { it.isNotBlank() },
    if (s.kapo > 0) "Kapo ${s.kapo}" else null,
    if (s.bpm > 0) "${s.bpm} BPM" else null
).joinToString(" · ").ifEmpty { s.interpret }

/** Passt der Song zum Kapo-Filter? [kapo] -1 = alle, 0 = ohne Kapo, sonst der Bund. */
fun passtKapo(s: Song, kapo: Int) = kapo < 0 || s.kapo.coerceAtLeast(0) == kapo

/** „Kapo 2 · G · 3:36“, wie in der Setliste; ohne Kapo steht es ausdrücklich da. */
fun archivMeta(s: Song) = listOf(
    if (s.kapo > 0) "Kapo ${s.kapo}" else "ohne Kapo",
    s.tonart.trim(),
    if (s.dauerMs > 0) zeit(s.dauerMs) else ""
).filter { it.isNotBlank() }.joinToString(" · ")

/** Ein Platz in der Archiv-Liste: ein Song oder der Trenner „Heute gespielt“. */
sealed class ArchivPosten {
    data class Lied(val song: Song, val gespielt: Boolean) : ArchivPosten()
    data class Trenner(val zahl: Int) : ArchivPosten()
}

fun archivPosten(offen: List<Song>, gespielt: List<Song>): List<ArchivPosten> =
    offen.map { ArchivPosten.Lied(it, false) } +
        (if (gespielt.isEmpty()) emptyList() else listOf(ArchivPosten.Trenner(gespielt.size)) + gespielt.map { ArchivPosten.Lied(it, true) })

/** Schild rechts an einer Archiv-Zeile: [voll] = schwarz gefüllt (JETZT, DANACH, im Set). Mit [sym] steht nur das Zeichen da. */
data class Schild(val text: String, val voll: Boolean, val sym: Sym? = null)

/** Filter des Archivs, solange die App läuft (bleibt beim Wechsel zum Set erhalten). */
object ArchivFilterZustand {
    var kapo by mutableStateOf(-1)
    var tempo by mutableStateOf(Tempo.OHNE)
}

/**
 * Filter in EINER Zeile (18.12.): links Kapo (nur die Bünde, die vorkommen), rechts ein Tempo-Knopf,
 * der bei jedem Tipp weiterschaltet und immer sagt, was gerade gilt.
 */
@Composable
fun ArchivFilter(alle: List<Song>, modifier: Modifier = Modifier) {
    var kapo by ArchivFilterZustand::kapo
    var tempo by ArchivFilterZustand::tempo
    val werte = (alle.map { it.kapo.coerceAtLeast(0) } + listOfNotNull(kapo.takeIf { it >= 0 })).distinct().sorted()
    val mitTempo = alle.any { it.tempo != Tempo.OHNE }
    Row(modifier.fillMaxWidth().height(38.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (werte.size >= 2) {
            T("Kapo", textStil(15.sp, gewicht = FontWeight.Bold), zeilen = 1)
            val optionen = listOf("alle") + werte.map { if (it == 0) "ohne" else "$it" }
            val gewaehlt = if (kapo < 0) 0 else werte.indexOf(kapo) + 1
            Box(Modifier.weight(1f)) { Segmente(optionen, gewaehlt, hoehe = 38.dp, groesse = 16.sp, breitNachText = true) { i -> kapo = if (i == 0) -1 else werte[i - 1] } }
        } else Box(Modifier.weight(1f))
        if (mitTempo) {
            val an = tempo != Tempo.OHNE
            val form = RoundedCornerShape(12.dp)
            Box(
                Modifier.height(38.dp).width(84.dp).clip(form).background(if (an) Schwarz else Weiss).border(2.5.dp, Schwarz, form)
                    .semantics { contentDescription = "Tempo-Filter: ${if (an) Tempo.name(tempo) else "alle"}" }
                    .tipp { tempo = (tempo + 1) % 4 },
                contentAlignment = Alignment.Center
            ) { T(if (an) Tempo.name(tempo) else "Tempo", textStil(16.sp, if (an) Weiss else Schwarz, FontWeight.Bold), zeilen = 1) }
        }
    }
}

/** Gilt der Filter für diesen Song? */
fun passtFilter(s: Song) = passtKapo(s, ArchivFilterZustand.kapo) && (ArchivFilterZustand.tempo == Tempo.OHNE || s.tempo == ArchivFilterZustand.tempo)

/** Höhe einer Archiv-Zeile: Titel groß wie in der Setliste, darunter Kapo · Tonart · Länge. */
val ARCHIV_ZEILE = 56.dp

/** Was im Archiv gerade zu sehen ist: das große Buchstabenfeld oder die Liste. */
class ArchivBlick(feld: Boolean) { var feld by mutableStateOf(feld) }

/** „nur Kapo 2 · langsam“, solange ein Filter an ist, sonst leer. */
fun filterText(): String = listOfNotNull(
    when (val k = ArchivFilterZustand.kapo) { -1 -> null; 0 -> "nur ohne Kapo"; else -> "nur Kapo $k" },
    if (ArchivFilterZustand.tempo != Tempo.OHNE) Tempo.name(ArchivFilterZustand.tempo) else null
).joinToString(" · ")

/**
 * Das Archiv, im Hauptbildschirm und bei „Songs dazu“ gleich (30.12., Jan: „Auf die Buchstaben tippen beim
 * Suchen geht manchmal gut und manchmal nicht“). Vorher standen 21 Buchstaben mit je 4 mm Breite neben der
 * Liste; rollte der Finger ab, sprang die Liste zum Nachbarn. Jetzt gehört der ganze Platz entweder den
 * Buchstaben (Felder größer als eine Fingerkuppe) oder der Liste. Gleich viele Tipps wie vorher.
 *
 * [filterImmer] = die Filter stehen auch über der Liste (beim Zusammenstellen eines Sets).
 */
@Composable
fun ArchivBlock(
    blick: ArchivBlick,
    posten: List<ArchivPosten>,
    alle: List<Song>,
    merk: String,
    modifier: Modifier = Modifier,
    filterImmer: Boolean = false,
    schild: (Song) -> Schild?,
    leer: @Composable () -> Unit,
    blass: (Song) -> Boolean = { false },
    onLang: (Song) -> Unit,
    onTipp: (Song) -> Unit
) {
    Column(modifier.fillMaxWidth()) {
        if (blick.feld || filterImmer) ArchivFilter(alle, Modifier.padding(start = 10.dp, end = 10.dp, top = 6.dp))
        if (blick.feld) {
            Lautstaerketasten { }
            BuchstabenFeld(posten, Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 8.dp)) { i ->
                // Die Liste baut sich gleich an der richtigen Stelle auf (auf E-Ink soll nichts nachspringen).
                SeitenGedaechtnis.seiten[merk] = i
                blick.feld = false
            }
        } else SeitenListe(
            eintraege = posten, zeilenHoehe = ARCHIV_ZEILE, modifier = Modifier.weight(1f), schluessel = merk, oben = 2.dp,
            fussHoehe = ARCHIV_FUSS, fuss = { s, n, _, zur, vor -> ArchivFuss(s, n, zur, vor) { blick.feld = true } }, leer = leer
        ) { _, p ->
            when (p) {
                is ArchivPosten.Trenner -> TrennerZeile(p.zahl)
                is ArchivPosten.Lied -> key(p.song.id) {
                    val s = p.song
                    ArchivZeile(s, p.gespielt || blass(s), schild(s), onLang = { onLang(s) }) { onTipp(s) }
                }
            }
        }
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

/** Sprungziele des Buchstabenfelds: Buchstabe → (Stelle in der Liste, sind dort nur schon gespielte?). */
fun buchstabenZiele(posten: List<ArchivPosten>): Map<Char, Pair<Int, Boolean>> {
    val ziele = LinkedHashMap<Char, Pair<Int, Boolean>>()
    posten.forEachIndexed { i, p ->
        if (p is ArchivPosten.Lied) {
            val c = buchstabe(p.song.titel)
            val da = ziele[c]
            if (da == null || (da.second && !p.gespielt)) ziele[c] = i to p.gespielt
        }
    }
    return ziele
}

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

/** Ein Feld des Buchstabenfelds: [spalte] und [breite] in Sechsteln der Reihe. */
private class Feld(val text: String, val groesse: Int, val reihe: Int, val spalte: Float, val breite: Float, val beschreibung: String,
    val ziel: Int?, val blass: Boolean = false, val voll: Boolean = false)

/**
 * A bis Z, jeder Buchstabe immer an derselben Stelle (Jan 18.12.: keine Gruppen). Ohne Song: blass und
 * ohne Rahmen. Sind alle Songs dazu schon gespielt: grau, der Tipp führt zu „Heute gespielt“.
 *
 * 30.12.: Eine einzige Berührungsfläche für alles. Mit einem Knopf pro Buchstabe gingen Tipps auf den runden
 * Ecken, in den Lücken und mit abrollendem Finger verloren. Jetzt zählt, wo der Finger aufsetzt.
 */
@Composable
private fun BuchstabenFeld(posten: List<ArchivPosten>, modifier: Modifier, onSprung: (Int) -> Unit) {
    val felder = remember(posten) {
        val ziele = buchstabenZiele(posten)
        val offen = posten.count { it is ArchivPosten.Lied && !it.gespielt }
        val trenner = posten.indexOfFirst { it is ArchivPosten.Trenner }
        val gespielt = (posten.getOrNull(trenner) as? ArchivPosten.Trenner)?.zahl ?: 0
        val buchstabe = { c: Char, reihe: Int, spalte: Int -> Feld("$c", 34, reihe, spalte.toFloat(), 1f, "Buchstabe $c", ziele[c]?.first, ziele[c]?.second == true) }
        buildList {
            ('A'..'Z').forEachIndexed { i, c -> add(buchstabe(c, i / 6, i % 6)) }
            // Titel mit Ziffer oder Zeichen am Anfang („99 Luftballons“), nur wenn es welche gibt.
            val ab = if ('#' in ziele) { add(buchstabe('#', 4, 2)); 3f } else 2f
            val breite = (6f - ab) / (if (gespielt > 0) 2 else 1)
            add(Feld(if (offen > 0) "Alle $offen" else "Keine", 24, 4, ab, breite, "Alle Songs", if (offen > 0) 0 else null, voll = true))
            if (gespielt > 0) add(Feld("Gespielt $gespielt", 20, 4, ab + breite, breite, "Heute gespielt", trenner))
        }
    }
    val los by rememberUpdatedState(onSprung)
    var gedrueckt by remember { mutableStateOf<Feld?>(null) }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val luecke = 6.dp
        val b = (maxWidth - luecke * 5) / 6
        val h = (maxHeight - luecke * 4) / 5
        val dichte = LocalDensity.current
        val aktive = remember(felder) { felder.filter { it.ziel != null } }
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
                if (gilt) feld.ziel?.let { los(it) }
            }
        }) {
            felder.forEach { f ->
                val aktiv = f.ziel != null
                // Beim Drücken sofort umgekehrt: auf E-Ink die einzige Rückmeldung, dass der Tipp ankam.
                val dunkel = aktiv && f.voll != (gedrueckt === f)
                val form = RoundedCornerShape(12.dp)
                val farbe = when { !aktiv -> FeldLeer; dunkel -> Weiss; f.blass -> Grau; else -> Schwarz }
                Box(
                    Modifier.offset((b + luecke) * f.spalte, (h + luecke) * f.reihe).width(b * f.breite + luecke * (f.breite - 1f)).height(h)
                        .clip(form).background(if (dunkel) Schwarz else Weiss)
                        .then(if (aktiv) Modifier.border(2.5.dp, if (f.blass) Grau else Schwarz, form) else Modifier)
                        .semantics { contentDescription = f.beschreibung; if (aktiv) onClick { los(f.ziel!!); true } else disabled() },
                    contentAlignment = Alignment.Center
                ) { T(f.text, titelStil(f.groesse.sp, farbe), zeilen = 1, ueberlauf = TextOverflow.Visible) }
            }
        }
    }
}

@Composable
private fun TrennerZeile(zahl: Int) {
    Row(Modifier.fillMaxWidth().height(ARCHIV_ZEILE).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f).height(2.dp).background(Schwarz))
        Box(Modifier.clip(RoundedCornerShape(8.dp)).background(Schwarz).padding(horizontal = 10.dp, vertical = 3.dp)) {
            T("HEUTE GESPIELT · $zahl", etikettStil(Weiss, 14.sp), zeilen = 1)
        }
        Box(Modifier.weight(1f).height(2.dp).background(Schwarz))
    }
}

/**
 * Eine Archiv-Zeile: Titel groß (23 sp, zu lange bekommen „…“), darunter Kapo · Tonart · Länge.
 * Gespielte Songs blass. Rechts das [schild]. Tipp und lang drücken wie in der Setliste.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ArchivZeile(s: Song, gespielt: Boolean, schild: Schild?, onLang: () -> Unit, onClick: () -> Unit) {
    val farbe = if (gespielt) Grau else Schwarz
    Box(Modifier.fillMaxWidth().height(ARCHIV_ZEILE)) {
        Row(
            Modifier.fillMaxSize().padding(start = 10.dp, end = 6.dp)
                .combinedClickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick, onLongClick = onLang)
                .padding(start = 6.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                PassenderTitel(s.titel, { titelStil(it, farbe).knapp() }, 24)
                // Songs mit Text tragen das Textzeichen (30.12., vorher stand bei fast allen „ohne Text“).
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    T(archivMeta(s), textStil(15.sp, farbe), zeilen = 1)
                    if (s.lyrics.isNotBlank()) Box(Modifier.semantics { contentDescription = "mit Text" }) { Symbol(Sym.ZEILEN, farbe, 14.dp) }
                }
            }
            if (schild != null) {
                val form = RoundedCornerShape(8.dp)
                if (schild.sym != null) Box(
                    Modifier.width(42.dp).height(30.dp).clip(form).background(Schwarz).semantics { contentDescription = schild.text }, contentAlignment = Alignment.Center
                ) { Symbol(schild.sym, Weiss, 17.dp) }
                else Box(
                    Modifier.clip(form).background(if (schild.voll) Schwarz else Weiss).border(2.dp, if (gespielt && !schild.voll) Grau else Schwarz, form).padding(horizontal = 7.dp, vertical = 2.dp)
                ) { T(schild.text, textStil(15.sp, if (schild.voll) Weiss else farbe, FontWeight.Bold).knapp(), zeilen = 1, ueberlauf = TextOverflow.Ellipsis) }
            }
        }
        Linie(Modifier.align(Alignment.BottomCenter).padding(horizontal = 10.dp))
    }
}

// ── Songs für ein Set wählen (Set bearbeiten → „Songs dazu“) ──────────────────

/**
 * Oben immer die Länge des Sets, sie zählt bei jedem Tipp mit (30.12.). Kein schwarzer Hinweis über der
 * Liste (Jan: „nimmt mir den Platz auf dem Bildschirm“): Das Schild IM SET und die Länge sagen alles, die
 * eine Antwort, die es braucht („steht schon in Set 2“), steht in der Zeile, in der sonst die Erklärung steht.
 */
@Composable
fun ArchivSeite(navi: Navi, zielSetId: Long) {
    val b by App.ablage.stand.collectAsState()
    val zielSet = b.set(zielSetId) ?: run { WegHier(navi); return }
    val (offen, gespielt) = b.archivListe(zielSet.id, emptySet()) { passtFilter(it) }
    val imGig = b.schonImGig(zielSet.id)
    val blick = remember(zielSetId) { ArchivBlick(feld = false) }
    var antwort by remember { mutableStateOf<String?>(null) }
    androidx.activity.compose.BackHandler(enabled = blick.feld) { blick.feld = false }
    Column(Modifier.fillMaxSize()) {
        KopfBand("Songs dazu", zielSet.name, zurueck = { navi.zurueck() }, rechts = { WeisserKnopfImBand("Fertig") { navi.zurueck() } })
        SetLaenge(zielSet, b, antwort)
        androidx.compose.runtime.LaunchedEffect(antwort) { if (antwort != null) { kotlinx.coroutines.delay(5000); antwort = null } }
        ArchivBlock(
            blick, archivPosten(offen, gespielt), b.songs, "setarchiv${zielSet.id}${ArchivFilterZustand.kapo}${ArchivFilterZustand.tempo}",
            Modifier.weight(1f), filterImmer = true,
            schild = { s ->
                val f = imGig[s.id]?.firstOrNull()
                when {
                    f == null -> null
                    f.setId == zielSet.id -> Schild("IM SET", true, Sym.HAKEN)
                    else -> Schild(f.setName, false)
                }
            },
            leer = { T(if (b.songs.isEmpty()) "Noch keine Songs. Neue Songs kommen vom Laptop: in der Werkstatt „Abgleichen“." else "Keine Songs mit diesem Filter.", titelStil(24.sp), Modifier.padding(18.dp)) },
            blass = { s -> imGig[s.id]?.any { it.setId != zielSet.id } == true },
            onLang = { s -> navi.zu(Seite.Editor(s.id)) }
        ) { s ->
            val z = App.buehne.zustand.value
            val drin = zielSet.eintraege.any { it.songId == s.id }
            val anderes = b.anderesSet(zielSet.id, s.id)
            antwort = null
            when {
                drin && z.songId == s.id && z.setId == zielSet.id -> antwort = "„${s.titel}“ ist gerade dran."
                drin -> App.buehne.ausSetNehmen(zielSet.id, s.id)
                anderes != null -> antwort = "Steht schon in „$anderes“."
                else -> App.ablage.aendern { it.songsHinzufuegen(zielSet.id, listOf(s.id)) }
            }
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
