package show.jangregersen.buehne.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import show.jangregersen.buehne.App
import show.jangregersen.buehne.audio.ShowRuhe
import show.jangregersen.buehne.audio.VolleLautstaerke
import show.jangregersen.buehne.daten.Bestand
import show.jangregersen.buehne.daten.Gig
import show.jangregersen.buehne.daten.SetListe
import show.jangregersen.buehne.daten.dauerMs
import show.jangregersen.buehne.daten.zumZurueckholen
import show.jangregersen.buehne.spiel.Buehne
import show.jangregersen.buehne.spiel.OHNE_SET
import show.jangregersen.buehne.spiel.heute

// ── Übersicht (2.1.2027, Jan: „Möglichst wenige Klicks … trotzdem eine wirklich gute Übersicht“) ──
//
// Gigs und Sets an einem Ort, vorher waren es drei (Set-Klappe, Gig-Liste, Gig-Seite). Links die Gigs, rechts die Sets
// dazu. Ein Tipp links zeigt nur, erst ein Tipp auf ein Set wählt es. Sie liegt zwischen Kopf und Player-Leiste, auch
// während ein Song läuft. Auf und zu geht sie mit der Zurück-Taste oder mit dem Reiter oben links.
// Schwarz heißt: wird gezeigt. Der Haken heißt: ist gerade dran. Der Pfeil heißt wie überall: kommt danach.

/**
 * Links in der Übersicht: zuerst der Gig, aus dem gerade gespielt wird ([dran]), dann was noch kommt, dann die ohne
 * Datum, ganz unten die alten, der jüngste zuerst. So steht der, den Jan braucht, immer oben.
 */
fun gigsSortiert(gigs: List<Gig>, dran: Long?, heute: Long): List<Gig> {
    fun gruppe(g: Gig) = when { g.id == dran -> 0; g.datum >= heute && g.datum > 0 -> 1; g.datum <= 0 -> 2; else -> 3 }
    return gigs.sortedWith(compareBy<Gig>({ gruppe(it) }, { if (gruppe(it) == 3) -it.datum else it.datum }, { it.name.lowercase() }))
}

/** Was rechts neben einem Set steht, das gerade nicht dran ist: seine Länge, oder wie weit es schon gespielt ist. */
fun setStand(set: SetListe, b: Bestand): String {
    val gespielt = set.eintraege.count { it.gespielt }
    return when { set.eintraege.isEmpty() -> "leer"; gespielt > 0 -> "$gespielt / ${set.eintraege.size}"; else -> minuten(set.dauerMs(b)) }
}

private val SPALTEN_KOPF = 28.dp
private const val ZEILEN = 6
private val ZEILE_MINDESTENS = 38.dp

@Composable
fun Uebersicht(navi: Navi) {
    val b by App.ablage.stand.collectAsState()
    val z by App.buehne.zustand.collectAsState()
    val korb by App.ablage.korb.collectAsState()
    // Spielt Jan frei, steht der Gig oben, aus dem er kam: Ein Tipp, und er ist wieder in seinem Set.
    val dran = b.gigVonSet(z.setId)?.id ?: App.buehne.gigVorFrei
    val gigs = remember(b.gigs, dran) { gigsSortiert(b.gigs, dran, heute()) }
    val gig = b.gig(HauptZustand.uebersichtGig) ?: b.gig(dran) ?: gigs.firstOrNull()
    val weg = remember(b, korb) { korb.zumZurueckholen(b, System.currentTimeMillis()).size }
    val form = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 6.dp).clip(form).border(3.dp, Schwarz, form).padding(6.dp)) {
        Hinweise()
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // Beide Spalten haben dieselben Zeilen: links fünf Gigs und „Frei spielen“, rechts sechs Sets. Steht oben ein
            // Hinweis, sind es weniger Zeilen, aber gleich hohe.
            val platz = maxHeight - SPALTEN_KOPF
            val zeile = platz / (platz / ZEILE_MINDESTENS).toInt().coerceIn(2, ZEILEN) - 0.1.dp
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(0.88f)) {
                    Row(Modifier.fillMaxWidth().height(SPALTEN_KOPF).padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) { Etikett("Gigs") }
                    GigSpalte(navi, gigs, gig, weg, zeile, z)
                }
                Box(Modifier.width(2.5.dp).fillMaxHeight().background(Schwarz))
                Column(Modifier.weight(1f)) {
                    Row(Modifier.fillMaxWidth().height(SPALTEN_KOPF).padding(start = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (gig != null) {
                            Etikett(datumKurz(gig.datum), Modifier.weight(1f))
                            Box(
                                Modifier.width(58.dp).fillMaxHeight().tipp { navi.zu(Seite.GigSets(gig.id)) }.semantics { contentDescription = "Gig bearbeiten" },
                                contentAlignment = Alignment.Center
                            ) { Symbol(Sym.PUNKTE, Schwarz, 22.dp) }
                        }
                    }
                    SetSpalte(navi, gig, b, z, zeile)
                }
            }
        }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // „Bearbeiten“ meint das Set, das dran ist. Zeigt Jan gerade auf einen anderen Gig, meint er den.
            if (gig != null) TextKnopf("Bearbeiten", Modifier.weight(0.97f), hoehe = 46.dp, groesse = 15.sp, rand = 2.dp) {
                val set = z.setId?.takeIf { b.gigVonSet(it)?.id == gig.id }
                navi.zu(if (set != null) Seite.SetBearbeiten(set) else Seite.GigSets(gig.id))
            }
            TextKnopf("Neuer Gig", Modifier.weight(1.1f), hoehe = 46.dp, groesse = 15.sp, symbol = Sym.PLUS, rand = 2.dp) { neuerGig(navi) }
            TextKnopf("Fußschalter", Modifier.weight(1f), hoehe = 46.dp, groesse = 15.sp, rand = 2.dp) { navi.zu(Seite.Fuss) }
        }
    }
}

/** Die Gigs, darunter fest „Frei spielen“. Ganz unten in der Liste der Papierkorb, aber nur, wenn etwas drin liegt ([weg]). */
@Composable
private fun ColumnScope.GigSpalte(navi: Navi, gigs: List<Gig>, gezeigt: Gig?, weg: Int, zeile: Dp, z: Buehne.Zustand) {
    val liste: List<Gig?> = if (weg > 0) gigs + null else gigs
    SeitenListe(
        eintraege = liste, zeilenHoehe = zeile, modifier = Modifier.weight(1f), schluessel = "uebersicht-gigs",
        zeige = remember(gezeigt?.id) { Zeige(gigs.indexOf(gezeigt), nurWennVerdeckt = true) }, fussHoehe = 0.dp, oben = 0.dp, balken = true, fuss = { _, _, _, _, _ -> },
        leer = { T("Noch kein Gig", textStil(16.sp, gewicht = FontWeight.Bold), Modifier.padding(start = 10.dp, top = 8.dp)) }
    ) { i, g ->
        val schwarz = g != null && g.id == gezeigt?.id
        val linie = !schwarz && i < liste.lastIndex && !(gezeigt != null && liste[i + 1]?.id == gezeigt.id)
        if (g == null) UebersichtZeile("Gelöscht", zeile, linie = false, rechts = { f -> T("$weg", textStil(15.sp, f).knapp(), zeilen = 1); Symbol(Sym.UNDO, f, 15.dp) }) { navi.zu(Seite.Geloescht) }
        else UebersichtZeile(g.name, zeile, schwarz, linie) { HauptZustand.uebersichtGig = g.id }
    }
    Linie(Modifier.padding(horizontal = 8.dp), dicke = 2.dp)
    // 2.1.2027 (Jan: „einfach nach Lust und Laune zu spielen“), vorher „Ohne Set spielen“: Das Archiv geht auf, der angetippte
    // Song kommt als Nächster. Läuft noch ein Song aus dem Set, erst danach.
    val danach = z.setDanach == OHNE_SET
    UebersichtZeile(
        "Frei spielen", zeile - 2.dp, linie = false, rechts = { f -> if (danach) Symbol(Sym.PFEIL, f, 18.dp) else if (z.frei) Symbol(Sym.HAKEN, f, 17.dp) },
        beschreibung = if (danach) "kommt danach" else if (z.frei) "ist dran" else null
    ) { App.buehne.ohneSet(); HauptZustand.zumArchiv(); Tippsperre.setzen() }
}

/** Die Sets von [gig]. Tipp = seine Setliste. Läuft ein Song, beginnt das Set danach ([Buehne.setWaehlen]), zu sehen ist es gleich. */
@Composable
private fun ColumnScope.SetSpalte(navi: Navi, gig: Gig?, b: Bestand, z: Buehne.Zustand, zeile: Dp) {
    if (gig == null) { T("Leg unten einen Gig an. Oder spiel frei.", textStil(16.sp), Modifier.padding(start = 11.dp, top = 8.dp)); return }
    val sets = gig.sets
    SeitenListe(
        eintraege = sets, zeilenHoehe = zeile, modifier = Modifier.weight(1f), schluessel = "uebersicht-sets${gig.id}",
        zeige = remember(gig.id, z.setId) { Zeige(sets.indexOfFirst { it.id == z.setId }, nurWennVerdeckt = true) }, fussHoehe = 0.dp, oben = 0.dp, balken = true, fuss = { _, _, _, _, _ -> },
        leer = { T("Noch kein Set", textStil(16.sp, gewicht = FontWeight.Bold), Modifier.padding(start = 11.dp, top = 8.dp)) }
    ) { i, s ->
        val dran = s.id == z.setId
        val danach = s.id == z.setDanach
        UebersichtZeile(
            s.name, zeile, schwarz = dran, linie = !dran && i < sets.lastIndex && sets[i + 1].id != z.setId,
            rechts = { f ->
                if (danach) Symbol(Sym.PFEIL, f, 18.dp)
                else T(if (dran) "${s.eintraege.count { it.gespielt }} / ${s.eintraege.size}" else setStand(s, b), textStil(15.sp, f).knapp(), zeilen = 1)
                if (dran) Symbol(Sym.HAKEN, f, 17.dp)
            },
            beschreibung = if (danach) "kommt danach" else null
        ) {
            App.buehne.setWaehlen(s.id)
            HauptZustand.folgeZeigen = App.buehne.zustand.value.setDanach == s.id
            navi.zumAnfang()
            Tippsperre.setzen()
        }
    }
}

@Composable
private fun UebersichtZeile(text: String, hoehe: Dp, schwarz: Boolean = false, linie: Boolean, rechts: @Composable (Color) -> Unit = {}, beschreibung: String? = null, onTipp: () -> Unit) {
    val f = if (schwarz) Weiss else Schwarz
    Box(Modifier.fillMaxWidth().height(hoehe)) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 1.dp).clip(RoundedCornerShape(9.dp)).background(if (schwarz) Schwarz else Weiss)
                .tipp(onClick = onTipp).semantics { selected = schwarz; if (beschreibung != null) contentDescription = beschreibung }.padding(start = 7.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PassenderTitel(text, { titelStil(it, f).knapp() }, 23, modifier = Modifier.weight(1f))
            rechts(f)
        }
        if (linie) Linie(Modifier.align(Alignment.BottomCenter).padding(horizontal = 11.dp))
    }
}

// ── Was Jan wissen muss ──────────────────────────────────────────────────────

/** Ab hier passen nur noch gut zehn neue Songs drauf. */
private const val PLATZ_KNAPP_MB = 500L

/**
 * Selten und nur, wenn es etwas zu tun gibt: eine schwarze Zeile über den Gigs. Ohne den Zugriff auf „Bitte nicht stören“
 * gehen Mail-Töne über die Anlage (14.11.), und ein voller Speicher nimmt keine neuen Songs (1.1.2027).
 */
@Composable
private fun Hinweise() {
    val ctx = LocalContext.current
    var ruhe by remember { mutableStateOf(ShowRuhe.erlaubt(ctx)) }
    // Nach der Rückkehr aus den Einstellungen verschwindet die Zeile von selbst.
    LaunchedEffect(Unit) { if (!ruhe) { while (!ruhe) { delay(1000); ruhe = ShowRuhe.erlaubt(ctx) }; VolleLautstaerke.pruefen() } }
    val frei = remember { ctx.filesDir.usableSpace / 1_000_000 }
    if (!ruhe) HinweisZeile("Mail-Töne gehen noch über die Anlage. Tippen und „TrikTrak“ einschalten.") { ruheErlauben(ctx) }
    else if (frei < PLATZ_KNAPP_MB) HinweisZeile("Nur noch $frei MB frei. Am meisten bringt es, geladene Podcasts zu löschen.")
}

private fun ruheErlauben(ctx: Context) { runCatching { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) } }

@Composable
private fun HinweisZeile(text: String, onTipp: (() -> Unit)? = null) {
    Box(
        Modifier.padding(bottom = 3.dp).fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(Schwarz)
            .then(if (onTipp != null) Modifier.tipp(onClick = onTipp) else Modifier).padding(horizontal = 10.dp, vertical = 5.dp)
    ) { T(text, textStil(15.sp, Weiss, FontWeight.Bold).knapp(), zeilen = 2) }
}
