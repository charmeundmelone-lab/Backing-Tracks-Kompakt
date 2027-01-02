package show.jangregersen.buehne.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import show.jangregersen.buehne.App
import show.jangregersen.buehne.daten.Gig
import show.jangregersen.buehne.daten.SetListe
import show.jangregersen.buehne.daten.art
import show.jangregersen.buehne.daten.automatikUmschalten
import show.jangregersen.buehne.daten.dauerMs
import show.jangregersen.buehne.daten.gespieltZuruecksetzen
import show.jangregersen.buehne.daten.gigAendern
import show.jangregersen.buehne.daten.hat
import show.jangregersen.buehne.daten.mitGig
import show.jangregersen.buehne.daten.kopie
import show.jangregersen.buehne.daten.ohneGig
import show.jangregersen.buehne.daten.ohneSet
import show.jangregersen.buehne.daten.setAendern
import show.jangregersen.buehne.daten.setSchieben
import show.jangregersen.buehne.daten.wann
import show.jangregersen.buehne.daten.zumZurueckholen
import show.jangregersen.buehne.daten.zurueckgeholt
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

// Gigs und Sets wählt Jan seit 2.1.2027 in der Übersicht ([Uebersicht]). Hier steht alles, was sie verändert: anlegen,
// kopieren, umbenennen, löschen und zurückholen.

// ── Datum ────────────────────────────────────────────────────────────────────

fun datumKurz(tag: Long): String {
    if (tag <= 0) return "ohne Datum"
    val d = LocalDate.ofEpochDay(tag)
    return "${d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMAN).take(2)} ${d.dayOfMonth}.${d.monthValue}."
}

fun datumLesen(text: String): Long? {
    val t = text.trim()
    if (t.isEmpty()) return 0L
    val teile = t.split('.', '/', '-', ' ').filter { it.isNotBlank() }.map { it.toIntOrNull() ?: return null }
    if (teile.size < 2) return null
    val jahrJetzt = LocalDate.now().year
    val jahr = when {
        teile.size < 3 -> jahrJetzt
        teile[2] < 100 -> 2000 + teile[2]
        else -> teile[2]
    }
    return runCatching { LocalDate.of(jahr, teile[1], teile[0]).toEpochDay() }.getOrNull()
}

fun datumText(tag: Long): String = if (tag <= 0) "" else LocalDate.ofEpochDay(tag).let { "%02d.%02d.%d".format(it.dayOfMonth, it.monthValue, it.year) }

// ── Gelöscht (1.1.2027) ──────────────────────────────────────────────────────

/** Was in den letzten 30 Tagen gelöscht wurde, das Neueste oben. Ein Tipp holt es zurück. Solange die Seite offen ist, bleibt jede Zeile an ihrem Platz. */
@Composable
fun GeloeschtSeite(navi: Navi) {
    val b by App.ablage.stand.collectAsState()
    val liste = remember { App.ablage.korb.value.zumZurueckholen(App.ablage.jetzt, System.currentTimeMillis()) }
    Column(Modifier.fillMaxSize()) {
        SeitenKopf(navi, "Gelöscht")
        if (liste.isNotEmpty()) T("Ein Tipp holt es zurück.", textStil(16.sp), Modifier.padding(start = 18.dp, top = 10.dp), zeilen = 1)
        SeitenListe(
            eintraege = liste, zeilenHoehe = 74.dp, modifier = Modifier.weight(1f), schluessel = "geloescht${liste.firstOrNull()?.zeit}", oben = 6.dp,
            leer = { T("Hier liegt nichts.", titelStil(24.sp), Modifier.padding(18.dp)) }
        ) { _, g ->
            val da = b.hat(g)
            val form = RoundedCornerShape(14.dp)
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 5.dp).fillMaxWidth().height(64.dp).clip(form).border(1.5.dp, Schwarz, form)
                    .tipp(aktiv = !da) { App.ablage.aendern { it.zurueckgeholt(g) } }.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    T(g.name, titelStil(22.sp), zeilen = 1)
                    T(if (da) "Wieder da" else "${g.art()} · ${g.wann()}", textStil(14.sp), zeilen = 1)
                }
                Symbol(if (da) Sym.HAKEN else Sym.UNDO, Schwarz, 20.dp)
            }
        }
    }
}

/** Rückfrage vor dem Löschen. Der Name steht groß da (1.1.2027, vorher klein im Satz): Nach jedem Löschen rückt der nächste unter den Finger. */
fun loeschFrage(navi: Navi, name: String, was: String, aktion: () -> Unit) =
    navi.statt(Seite.Frage("„$name“ löschen?", "$was Zurückholen geht 30 Tage lang, in der Übersicht unter „Gelöscht“.", "Löschen", aktion))

// ── Neuer Gig ────────────────────────────────────────────────────────────────

fun neuerGig(navi: Navi) {
    navi.zu(Seite.Eingabe("Neuer Gig", "", hinweis = "Name, zum Beispiel „Sommerfest“") { name ->
        if (name.isBlank()) return@Eingabe
        navi.ersetzen(Seite.Eingabe("Datum", "", zahl = true, hinweis = "Für „${name.trim()}“. TT.MM.JJJJ, leer lassen = ohne Datum") { text ->
            val tag = datumLesen(text) ?: 0L
            val a = App.ablage
            val gigId = a.neueId(); val setId = a.neueId()
            a.aendern { it.mitGig(Gig(gigId, name.trim(), tag, listOf(SetListe(setId, "Set 1")))) }
            App.buehne.neuerGig(setId, tag)
            zumNeuenGig(navi, gigId)
        })
    })
}

/**
 * Gig kopieren (27.11.): neuer Name und Datum, dann steht eine Kopie mit allen Sets, Songs,
 * Songende-Einstellungen und Jokern da, alles wieder ungespielt. Man landet in der Kopie.
 */
private fun gigKopieren(navi: Navi, vorlageId: Long) {
    val vorlage = App.ablage.jetzt.gig(vorlageId) ?: return
    navi.statt(Seite.Eingabe("Gig kopieren", vorlage.name, hinweis = "Name für die Kopie. Alle Sets und Songs kommen mit, alles wieder ungespielt.") { name ->
        if (name.isBlank()) return@Eingabe
        val neuerName = name.trim()
        navi.ersetzen(Seite.Eingabe("Datum", "", zahl = true, hinweis = "Für „$neuerName“. TT.MM.JJJJ, leer lassen = ohne Datum") { text ->
            val tag = datumLesen(text) ?: 0L
            val a = App.ablage
            val quelle = a.jetzt.gig(vorlageId) ?: return@Eingabe
            // Nummern vorher holen: neueId() ändert den Bestand selbst, nicht innerhalb von aendern { }.
            val gigId = a.neueId()
            val setIds = quelle.sets.map { a.neueId() }.iterator()
            val kopie = quelle.kopie(gigId, neuerName, tag) { setIds.next() }
            a.aendern { it.mitGig(kopie) }
            App.buehne.neuerGig(kopie.sets.firstOrNull()?.id, tag)
            zumNeuenGig(navi, gigId)
        })
    })
}

/** Ist sein erstes Set gleich dran ([show.jangregersen.buehne.spiel.Buehne.neuerGig]), steht es da und will Songs. Sonst zeigt ihn die Übersicht. */
private fun zumNeuenGig(navi: Navi, gigId: Long) {
    if (App.ablage.jetzt.gigVonSet(App.buehne.zustand.value.setId)?.id == gigId) navi.zumAnfang()
    else { HauptZustand.uebersichtAuf(gigId); navi.zurSetliste() }
}

// ── Menüs ────────────────────────────────────────────────────────────────────

private fun punkt(text: String, tat: () -> Unit): Pair<String, () -> Unit> = text to tat

/** Alles, was mit dem ganzen Gig geht. */
private fun gigMenue(navi: Navi, gigId: Long) {
    val gig = App.ablage.jetzt.gig(gigId) ?: return
    val songs = gig.sets.sumOf { it.eintraege.size }
    navi.zu(Seite.Menue(gig.name, listOf(
        punkt("Umbenennen") { navi.statt(Seite.Eingabe("Gig umbenennen", gig.name) { n -> if (n.isNotBlank()) App.ablage.aendern { it.gigAendern(gigId) { g -> g.copy(name = n.trim()) } }; navi.zurueck() }) },
        punkt("Datum ändern") { navi.statt(Seite.Eingabe("Datum", datumText(gig.datum), zahl = true, hinweis = "TT.MM.JJJJ, leer = ohne Datum") { t -> val d = datumLesen(t); if (d != null) App.ablage.aendern { it.gigAendern(gigId) { g -> g.copy(datum = d) } }; navi.zurueck() }) },
        // 27.11. (Jans Wunsch aus dem StageTraxx-Vergleich).
        punkt("Gig kopieren") { gigKopieren(navi, gigId) },
        punkt("Gig löschen") {
            loeschFrage(navi, gig.name, "Der ganze Gig mit ${if (gig.sets.size == 1) "einem Set" else "${gig.sets.size} Sets"} und $songs Songs. Die Songs bleiben im Archiv.") {
                App.ablage.loeschen { it.ohneGig(gigId) }; navi.zurueck(); navi.zurueck()
            }
        }
    )))
}

/** Alles, was mit dem ganzen Set geht. Aufgemacht von seiner Karte auf der Gig-Seite und von „Set bearbeiten“. */
fun setMenue(navi: Navi, setId: Long) {
    val gig = App.ablage.jetzt.gigVonSet(setId) ?: return
    val set = gig.sets.first { it.id == setId }
    val platz = gig.sets.indexOf(set)
    navi.zu(Seite.Menue(set.name, listOfNotNull(
        punkt("Umbenennen") { navi.statt(Seite.Eingabe("Set umbenennen", set.name) { n -> if (n.isNotBlank()) App.ablage.aendern { it.setAendern(setId) { s -> s.copy(name = n.trim()) } }; navi.zurueck() }) },
        if (platz > 0) punkt("Nach vorne") { App.ablage.aendern { it.setSchieben(gig.id, setId, -1) }; navi.zurueck() } else null,
        if (platz < gig.sets.size - 1) punkt("Nach hinten") { App.ablage.aendern { it.setSchieben(gig.id, setId, 1) }; navi.zurueck() } else null,
        punkt("Alle wieder auf „nicht gespielt“") { App.buehne.setOrdnen(setId, vonVorn = true) { it.gespieltZuruecksetzen(setId) }; navi.zurueck() },
        punkt("Set löschen") { loeschFrage(navi, set.name, "Ein Set aus „${gig.name}“ mit ${set.eintraege.size} Songs. Die Songs bleiben im Archiv.") { App.ablage.loeschen { it.ohneSet(setId) }; navi.zurueck() } }
    )))
}

/** Ein Menü ist eine ganze Seite mit großen Zeilen, kein schwebendes Fenster (ruhig auf E-Ink). Zurück geht es wie überall oben links. */
@Composable
fun MenueSeite(navi: Navi, seite: Seite.Menue) {
    Lautstaerketasten { }
    Column(Modifier.fillMaxSize()) {
        SeitenKopf(navi, seite.titel)
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            seite.punkte.forEach { (text, tat) -> TextKnopf(text, Modifier.fillMaxWidth(), hoehe = 56.dp, groesse = 18.sp, onClick = tat) }
        }
    }
}

// ── Gig bearbeiten ───────────────────────────────────────────────────────────

/** Die Sets eines Gigs, um sie zu ändern. Gewählt wird in der Übersicht, hier öffnet ein Tipp auf eine Karte ihre Songs zum Bearbeiten. */
@Composable
fun GigSetsSeite(navi: Navi, gigId: Long) {
    val b by App.ablage.stand.collectAsState()
    val z by App.buehne.zustand.collectAsState()
    val gig = b.gig(gigId) ?: run { WegHier(navi); return }
    Column(Modifier.fillMaxSize()) {
        SeitenKopf(navi, gig.name, rechts = { PunkteImBand("Gig-Menü") { gigMenue(navi, gigId) } })
        T("${datumKurz(gig.datum)} · ${gig.sets.sumOf { it.eintraege.size }} Songs · ${minuten(gig.sets.sumOf { it.dauerMs(b) })}", textStil(16.sp, gewicht = FontWeight.Bold), Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp), zeilen = 1)
        SeitenListe(
            eintraege = gig.sets, zeilenHoehe = SET_KARTE + 10.dp, modifier = Modifier.weight(1f), schluessel = "sets$gigId", oben = 4.dp,
            fussHoehe = 140.dp,
            fuss = { s, n, _, zz, v ->
                Column {
                    Row(
                        Modifier.padding(horizontal = 14.dp).fillMaxWidth().height(52.dp).tipp { App.ablage.aendern { it.gigAendern(gigId) { g -> g.copy(autoWeiter = !g.autoWeiter) } } },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Haekchen(gig.autoWeiter)
                        T("Nach dem Set automatisch ins nächste", textStil(17.sp, gewicht = FontWeight.Bold))
                    }
                    FussZeile {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TextKnopf("Neues Set", Modifier.weight(1f), hoehe = 52.dp, symbol = Sym.PLUS) {
                                val id = App.ablage.neueId()
                                App.ablage.aendern { it.gigAendern(gigId) { g -> g.copy(sets = g.sets + SetListe(id, "Set ${g.sets.size + 1}")) } }
                            }
                            if (n > 1) {
                                SymbolKnopf(Sym.LINKS, "Vorige Seite", Modifier.width(56.dp), hoehe = 52.dp, aktiv = s > 0, onClick = zz)
                                SymbolKnopf(Sym.RECHTS, "Nächste Seite", Modifier.width(56.dp), hoehe = 52.dp, aktiv = s < n - 1, onClick = v)
                            }
                        }
                    }
                }
            }
        ) { i, set ->
            SetKarte(i + 1, set, aktiv = set.id == z.setId, laeuft = set.id == z.setId && z.spielt, danach = set.id == z.setDanach, onMenue = { setMenue(navi, set.id) }) { navi.zu(Seite.SetBearbeiten(set.id)) }
        }
    }
}

@Composable
private fun SetKarte(nr: Int, set: SetListe, aktiv: Boolean, laeuft: Boolean, danach: Boolean, onMenue: () -> Unit, onClick: () -> Unit) {
    val b = App.ablage.jetzt
    val gespielt = set.eintraege.count { it.gespielt }
    val gesamt = set.eintraege.size
    val grund = if (aktiv) Schwarz else Weiss
    val vorne = if (aktiv) Weiss else Schwarz
    val form = RoundedCornerShape(14.dp)
    val etikett = when {
        laeuft -> "läuft"
        danach -> "kommt danach"
        aktiv -> "aktiv"
        gesamt > 0 && gespielt == gesamt -> "gespielt"
        else -> ""
    }
    Column(
        Modifier.padding(horizontal = 14.dp, vertical = 5.dp).fillMaxWidth().height(SET_KARTE).clip(form).background(grund)
            .border(2.5.dp, Schwarz, form).tipp(onClick = onClick).padding(start = 14.dp, end = 10.dp, top = 6.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Oben: Name, rechts der Schalter „Automatisch weiter“ (Jans Wunsch 5.12.) und das Menü.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            T("$nr · ${set.name}", titelStil(25.sp, vorne), Modifier.weight(1f), zeilen = 1)
            AutomatikSchalter(set.automatik, vorne, grund) { App.ablage.aendern { it.automatikUmschalten(set.id) } }
            Box(Modifier.size(40.dp).tipp(onClick = onMenue).semantics { contentDescription = "Set-Menü" }, contentAlignment = Alignment.Center) { Symbol(Sym.PUNKTE, vorne, 20.dp) }
        }
        // Unten: Stand und Zustand (seit 5.12. ohne Kästchen-Leiste, damit drei Sets auf eine Seite passen).
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val rest = set.dauerMs(b, nurOffene = true)
            T(if (gesamt == 0) "noch leer" else "$gespielt von $gesamt · ${if (gespielt in 1 until gesamt) "noch " else ""}${minuten(if (gespielt > 0) rest else set.dauerMs(b))}", textStil(16.sp, vorne), Modifier.weight(1f), zeilen = 1)
            if (etikett.isNotEmpty()) Etikett(etikett, Modifier.padding(end = 10.dp), farbe = vorne)
        }
    }
}

/** Höhe einer Set-Karte (5.12.: Schalter oben neben dem Namen). So passen drei Sets auf eine Seite. */
private val SET_KARTE = 80.dp

/**
 * Schalter „Automatisch weiter“ eines Sets (Jans Wunsch 5.12.). Sagt in beiden Zuständen, was
 * passiert: an = schwarz gefüllt „▶ Auto weiter“ (nach jedem Song die Pause, dann der nächste),
 * aus = Rahmen „■ Hält an“ (nach jedem Song anhalten). Ein Tipp schaltet um.
 */
@Composable
fun AutomatikSchalter(an: Boolean, vorne: Color, grund: Color, onUmschalten: () -> Unit) {
    val form = RoundedCornerShape(10.dp)
    val schrift = if (an) grund else vorne
    Row(
        Modifier.height(38.dp).clip(form).background(if (an) vorne else grund).border(2.5.dp, vorne, form)
            .semantics { contentDescription = if (an) "Automatisch weiter ist an, tippen zum Ausschalten" else "Automatisch weiter ist aus, tippen zum Einschalten" }
            .tipp(onClick = onUmschalten).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Symbol(if (an) Sym.PLAY else Sym.STOP, schrift, 14.dp)
        T(if (an) "Auto weiter" else "Hält an", textStil(17.sp, schrift, FontWeight.Bold), zeilen = 1)
    }
}

/** Seite ohne Inhalt mehr (z. B. gelöscht): sicher zurück, außerhalb der Komposition. */
@Composable
fun WegHier(navi: Navi) {
    androidx.compose.runtime.LaunchedEffect(Unit) { navi.zurueck() }
}

@Composable
fun Haekchen(an: Boolean) {
    val form = RoundedCornerShape(6.dp)
    Box(Modifier.size(28.dp).clip(form).background(if (an) Schwarz else Weiss).border(2.5.dp, Schwarz, form), contentAlignment = Alignment.Center) {
        if (an) Symbol(Sym.HAKEN, Weiss, 16.dp)
    }
}
