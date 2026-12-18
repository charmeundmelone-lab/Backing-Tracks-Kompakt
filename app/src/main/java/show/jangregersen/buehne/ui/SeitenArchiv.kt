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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import show.jangregersen.buehne.App
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.Tempo
import show.jangregersen.buehne.daten.archivListe
import show.jangregersen.buehne.daten.schonImGig
import show.jangregersen.buehne.daten.songsHinzufuegen
import show.jangregersen.buehne.daten.anderesSet
import show.jangregersen.buehne.daten.ausSetNehmen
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
    if (s.dauerMs > 0) zeit(s.dauerMs) else "",
    if (s.lyrics.isBlank()) "ohne Text" else ""
).filter { it.isNotBlank() }.joinToString(" · ")

/** Ein Platz in der Archiv-Liste: ein Song oder der Trenner „Heute gespielt“. */
sealed class ArchivPosten {
    data class Lied(val song: Song, val gespielt: Boolean) : ArchivPosten()
    data class Trenner(val zahl: Int) : ArchivPosten()
}

fun archivPosten(offen: List<Song>, gespielt: List<Song>): List<ArchivPosten> =
    offen.map { ArchivPosten.Lied(it, false) } +
        (if (gespielt.isEmpty()) emptyList() else listOf(ArchivPosten.Trenner(gespielt.size)) + gespielt.map { ArchivPosten.Lied(it, true) })

/** Schild rechts an einer Archiv-Zeile: [voll] = schwarz gefüllt (JETZT, DANACH, im Set). */
data class Schild(val text: String, val voll: Boolean)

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
val ARCHIV_ZEILE = 58.dp

/**
 * Die Archiv-Liste mit Buchstabenleiste. [wischRechts]/[wischLinks] (Text hinter der Zeile) nur live.
 */
@Composable
fun ArchivListe(
    posten: List<ArchivPosten>,
    merk: String,
    modifier: Modifier = Modifier,
    schild: (Song) -> Schild?,
    leer: @Composable () -> Unit,
    fussHoehe: Dp = 0.dp,
    fuss: @Composable (seite: Int, seiten: Int, zurueck: () -> Unit, vor: () -> Unit) -> Unit = { _, _, _, _ -> },
    blass: (Song) -> Boolean = { false },
    wischRechts: String? = null,
    wischLinks: String? = null,
    onRechts: (Song) -> Unit = {},
    onLinks: (Song) -> Unit = {},
    onLang: (Song) -> Unit,
    onTipp: (Song) -> Unit
) {
    var zeige by remember { mutableStateOf<Zeige?>(null) }
    val bereich = remember { mutableStateOf(0..0) }
    Row(modifier.fillMaxWidth()) {
        SeitenListe(
            eintraege = posten, zeilenHoehe = ARCHIV_ZEILE, modifier = Modifier.weight(1f), schluessel = merk, zeige = zeige, oben = 2.dp,
            fussHoehe = fussHoehe, fuss = { s, n, _, z, v -> fuss(s, n, z, v) }, leer = leer, bereich = bereich
        ) { _, p ->
            when (p) {
                is ArchivPosten.Trenner -> TrennerZeile(p.zahl)
                is ArchivPosten.Lied -> key(p.song.id) {
                    val s = p.song
                    val inhalt = @Composable { ArchivZeile(s, p.gespielt || blass(s), schild(s), onLang = { onLang(s) }) { onTipp(s) } }
                    if (wischRechts != null || wischLinks != null) WischZeile(s.id, wischRechts, wischLinks, onRechts = { onRechts(s) }, onLinks = { onLinks(s) }) { inhalt() }
                    else inhalt()
                }
            }
        }
        if (posten.size > 6) BuchstabenLeiste(posten, bereich.value) { i -> zeige = Zeige(i) }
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
                T(archivMeta(s), textStil(15.sp, farbe), zeilen = 1)
            }
            if (schild != null) {
                val form = RoundedCornerShape(8.dp)
                Box(
                    Modifier.clip(form).background(if (schild.voll) Schwarz else Weiss).border(2.dp, if (gespielt && !schild.voll) Grau else Schwarz, form).padding(horizontal = 7.dp, vertical = 2.dp)
                ) { T(schild.text, textStil(15.sp, if (schild.voll) Weiss else farbe, FontWeight.Bold).knapp(), zeilen = 1, ueberlauf = TextOverflow.Ellipsis) }
            }
        }
        Linie(Modifier.align(Alignment.BottomCenter).padding(horizontal = 10.dp))
    }
}

/**
 * Buchstabenfeld rechts (18.12.): jeder Anfangsbuchstabe ein eigenes Feld (Jan: „gebündelte
 * Buchstabenfelder sind für mich Zeitfresser“), zuletzt ein Haken für „Heute gespielt“. Damit
 * 21 Buchstaben groß lesbar bleiben, stehen sie in Spalten, gelesen wie Text (A B C, D E F …).
 * Tipp springt; hält man den Finger darauf und gleitet, springt die Liste mit. Schwarz hinterlegt
 * sind die Buchstaben, die gerade auf der Seite stehen.
 */
@Composable
private fun BuchstabenLeiste(posten: List<ArchivPosten>, sichtbar: IntRange, onSprung: (Int) -> Unit) {
    val marken = remember(posten) {
        val l = mutableListOf<Pair<String, Int>>()
        posten.forEachIndexed { i, p ->
            when (p) {
                is ArchivPosten.Trenner -> l.add("✓" to i)
                is ArchivPosten.Lied -> if (!p.gespielt) { val c = buchstabe(p.song.titel).toString(); if (l.none { it.first == c }) l.add(c to i) }
            }
        }
        l.toList()
    }
    if (marken.size < 2) return
    val sprung by rememberUpdatedState(onSprung)
    // Welche Marken liegen auf der sichtbaren Seite? (Marke i reicht bis vor Marke i+1.)
    val an = marken.indices.filter { i ->
        val von = marken[i].second
        val bis = (marken.getOrNull(i + 1)?.second ?: posten.size) - 1
        von <= sichtbar.last && bis >= sichtbar.first
    }.toSet()
    BoxWithConstraints(Modifier.fillMaxHeight().padding(top = 2.dp, bottom = 2.dp, end = 4.dp)) {
        // Jedes Feld mindestens 30 dp hoch (vorher 21 Buchstaben à 12 dp, 11 sp); reicht die Höhe nicht, kommen Spalten dazu.
        val zeilenMax = (maxHeight / 30.dp).toInt().coerceAtLeast(1)
        val spalten = (marken.size + zeilenMax - 1) / zeilenMax
        val zeilen = (marken.size + spalten - 1) / spalten
        val feldH = maxHeight / zeilen
        val feldB = 27.dp
        val schrift = (feldH.value * 0.62f).coerceIn(14f, 21f).sp
        val dichte = LocalDensity.current
        val breitePx = with(dichte) { (feldB * spalten).toPx() }
        val hoehePx = constraints.maxHeight.toFloat()
        Column(
            Modifier.width(feldB * spalten).fillMaxHeight().clip(RoundedCornerShape(10.dp)).border(2.dp, Schwarz, RoundedCornerShape(10.dp))
                .semantics { contentDescription = "Buchstabenleiste" }
                .pointerInput(marken, spalten) {
                    awaitEachGesture {
                        val runter = awaitFirstDown(requireUnconsumed = false)
                        var zuletzt = -1
                        fun spring(x: Float, y: Float) {
                            val sp = (x / breitePx * spalten).toInt().coerceIn(0, spalten - 1)
                            val ze = (y / hoehePx * zeilen).toInt().coerceIn(0, zeilen - 1)
                            val i = ze * spalten + sp
                            if (i < marken.size && i != zuletzt) { zuletzt = i; sprung(marken[i].second) }
                        }
                        spring(runter.position.x, runter.position.y); runter.consume()
                        while (true) {
                            val ev = awaitPointerEvent()
                            val c = ev.changes.firstOrNull { it.id == runter.id } ?: break
                            if (!c.pressed) break
                            spring(c.position.x, c.position.y); c.consume()
                        }
                    }
                }
        ) {
            for (ze in 0 until zeilen) Row(Modifier.height(feldH)) {
                for (sp in 0 until spalten) {
                    val i = ze * spalten + sp
                    val c = marken.getOrNull(i)?.first
                    val hell = i !in an
                    Box(Modifier.width(feldB).fillMaxHeight().background(if (c != null && !hell) Schwarz else Weiss), contentAlignment = Alignment.Center) {
                        if (c != null) T(c, titelStil(schrift, if (hell) Schwarz else Weiss), zeilen = 1, ueberlauf = TextOverflow.Visible)
                    }
                }
            }
        }
    }
}

// ── Songs für ein Set wählen (Set bearbeiten → „Songs dazu“) ──────────────────

@Composable
fun ArchivSeite(navi: Navi, zielSetId: Long) {
    val b by App.ablage.stand.collectAsState()
    val zielSet = b.set(zielSetId) ?: run { WegHier(navi); return }
    val (offen, gespielt) = b.archivListe(zielSet.id, emptySet()) { passtFilter(it) }
    val imGig = b.schonImGig(zielSet.id)
    val kapo = ArchivFilterZustand.kapo
    val tempo = ArchivFilterZustand.tempo
    Rahmen(navi, "Songs dazu für", "${zielSet.name} · ${zielSet.eintraege.size} ${if (zielSet.eintraege.size == 1) "Song" else "Songs"}", rechts = {
        WeisserKnopfImBand("Fertig") { navi.zurueck() }
    }) {
        // 18.12. (Jan: „der Dialog verschwindet nicht … dann kann ich die anderen Songs nicht sehen … mehrere
        // Songs auf einmal?“): Jeder Tipp nimmt einen Song dazu, ein zweiter Tipp wieder heraus. Kein Hinweis
        // über der Liste: Das Schild IM SET und die Zahl oben zeigen es sofort. Nichts zieht zwischen Sets um.
        T("Tipp = dazu, nochmal tippen = wieder raus. Grau = steht schon in einem anderen Set.", textStil(15.sp), Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp), zeilen = 2)
        ArchivFilter(b.songs, Modifier.padding(start = 10.dp, end = 10.dp, top = 6.dp))
        ArchivListe(
            posten = archivPosten(offen, gespielt), merk = "setarchiv${zielSet.id}$kapo$tempo", modifier = Modifier.weight(1f).padding(top = 4.dp),
            schild = { s ->
                val f = imGig[s.id]?.firstOrNull()
                when {
                    f == null -> null
                    f.setId == zielSet.id -> Schild("IM SET", true)
                    else -> Schild(f.setName, false)
                }
            },
            leer = { T(if (b.songs.isEmpty()) "Noch keine Songs. Neue Songs kommen vom Laptop: in der Werkstatt „Abgleichen“." else "Keine Songs mit diesem Filter.", titelStil(24.sp), Modifier.padding(18.dp)) },
            // 18.12.: dieselbe Fußzeile wie im Archiv-Reiter (die Blätterleiste wurde neben dem Buchstabenfeld zu „Seite 14 vo…“).
            fussHoehe = FUSS_HOEHE, fuss = { s, n, z, v -> SeitenFuss(s, n, z, v, if (n > 1) "Seite ${s + 1} von $n" else null) },
            blass = { s -> imGig[s.id]?.any { it.setId != zielSet.id } == true },
            onLang = { s -> navi.zu(Seite.Editor(s.id)) }
        ) { s ->
            val z = App.buehne.zustand.value
            val drin = zielSet.eintraege.any { it.songId == s.id }
            val anderes = b.anderesSet(zielSet.id, s.id)
            when {
                drin && z.songId == s.id && z.setId == zielSet.id -> App.buehne.hinweis("„${s.titel}“ ist gerade dran und bleibt im Set.")
                drin -> App.ablage.aendern { it.ausSetNehmen(zielSet.id, s.id) }
                anderes != null -> App.buehne.hinweis("„${s.titel}“ steht schon in „$anderes“.")
                else -> App.ablage.aendern { it.songsHinzufuegen(zielSet.id, listOf(s.id)) }
            }
        }
    }
}
