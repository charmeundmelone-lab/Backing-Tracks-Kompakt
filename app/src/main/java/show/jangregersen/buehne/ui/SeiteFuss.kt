package show.jangregersen.buehne.ui

import android.content.Intent
import android.provider.Settings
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import show.jangregersen.buehne.App
import show.jangregersen.buehne.fuss.Belegung
import show.jangregersen.buehne.fuss.FussFunk
import show.jangregersen.buehne.fuss.Taste
import show.jangregersen.buehne.fuss.Tat

/** So lange zeigt die Seite, welcher Taster getreten wurde. */
private const val TRITT_ZEIGEN_MS = 2500L

/**
 * Fußschalter (30.12.): was jeder Taster tut. Solange diese Seite offen ist, löst ein Tritt nichts aus,
 * sein Feld wird nur schwarz. So sieht Jan, ob er ankommt, ohne dass Musik losgeht.
 */
@Composable
fun FussSeite(navi: Navi) {
    val belegung by App.belegung.stand.collectAsState()
    val stand by App.fuss.stand.collectAsState()
    val signal by App.fuss.signal.collectAsState()
    val ctx = LocalContext.current
    var tritt by remember { mutableStateOf<Taste?>(null) }
    var nr by remember { mutableStateOf(0) }
    Fusstasten { t -> tritt = t; nr++ }
    LaunchedEffect(Unit) { App.fuss.nochmal() }
    LaunchedEffect(nr) { if (nr > 0) { delay(TRITT_ZEIGEN_MS); tritt = null } }

    Column(Modifier.fillMaxSize()) {
        SeitenKopf(navi, "Fußschalter")
        Column(Modifier.padding(horizontal = 14.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp).height(26.dp).tipp { if (stand == FussFunk.Stand.KOPPELN) ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }, verticalAlignment = Alignment.CenterVertically) {
                T(
                    when (stand) {
                        FussFunk.Stand.VERBUNDEN -> if ((signal ?: 0) < FussFunk.SCHWACH) "Verbunden, Empfang schwach. Näher ran." else "Verbunden. Tritt drauf zum Ausprobieren."
                        FussFunk.Stand.OHNE_TASTER -> "Taster fehlen. Schalte ihn aus und wieder ein."
                        FussFunk.Stand.KOPPELN -> "Gefunden. Hier tippen, dann „FootCtrlPlus“."
                        FussFunk.Stand.SUCHT -> "Nicht verbunden. Schalte ihn ein."
                        FussFunk.Stand.AUS -> "Nicht verbunden. Ist Bluetooth am Mudita an?"
                    }, textStil(17.sp, gewicht = FontWeight.Bold), zeilen = 1
                )
            }
            Taste.entries.forEach { t -> TasterKarte(t, belegung.getValue(t), t == tritt, Modifier.weight(1f)) { navi.zu(Seite.FussWahl(t)) } }
        }
        FussZeile {
            // Gilt sie schon, gibt es nichts zurückzusetzen: kein Knopf, der Platz bleibt.
            if (belegung == Belegung.GRUND) Abstand(56.dp) else TextKnopf("Grundbelegung", Modifier.fillMaxWidth()) {
                navi.zu(Seite.Frage("Grundbelegung?", "Dann gilt wieder: ${Belegung.kurz(Belegung.GRUND)}.", "Ja, zurücksetzen") {
                    App.belegung.grundbelegung(); navi.zurueck()
                })
            }
        }
    }
}

@Composable
private fun TasterKarte(t: Taste, tat: Tat, getreten: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val form = RoundedCornerShape(14.dp)
    val f = if (getreten) Weiss else Schwarz
    Row(
        modifier.fillMaxWidth().clip(form).background(if (getreten) Schwarz else Weiss).border(2.5.dp, Schwarz, form)
            .tipp(onClick = onClick).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(50.dp).clip(RoundedCornerShape(10.dp)).background(f), contentAlignment = Alignment.Center) {
            T(t.name, titelStil(34.sp, if (getreten) Schwarz else Weiss), zeilen = 1)
        }
        Column(Modifier.weight(1f)) {
            T(tat.titel, titelStil(23.sp, f).knapp(), zeilen = 1)
            T(tat.text, textStil(16.sp, f).knapp(1.15f), zeilen = 1)
        }
        Symbol(Sym.RECHTS, f, 16.dp)
    }
}

/** Auswahl für einen Taster. Ein Tipp wählt und führt zurück. */
@Composable
fun FussWahlSeite(navi: Navi, taste: Taste) {
    val belegung by App.belegung.stand.collectAsState()
    val jetzt = belegung.getValue(taste)
    val genaue = remember { App.buehne.songsMitTeilen() }
    // Auch hier löst ein Tritt nichts aus.
    Fusstasten { }
    Column(Modifier.fillMaxSize()) {
        SeitenKopf(navi, "Taster $taste tut …")
        SeitenListe(
            eintraege = Tat.entries, zeilenHoehe = 64.dp, modifier = Modifier.weight(1f), schluessel = "fusswahl-$taste", oben = 6.dp,
            zeige = remember(taste) { Zeige(jetzt.ordinal, nurWennVerdeckt = true) }
        ) { _, tat ->
            val auchAuf = Taste.entries.filter { it != taste && belegung[it] == tat }
            val schild = when {
                tat == Tat.NICHTS -> null
                auchAuf.isNotEmpty() -> "schon auf ${auchAuf.joinToString(", ")}"
                tat.genau -> "bei $genaue Songs"
                else -> null
            }
            TatZeile(tat, tat == jetzt, schild) { App.belegung.setzen(taste, tat); navi.zurueck() }
        }
    }
}

@Composable
private fun TatZeile(tat: Tat, an: Boolean, schild: String?, onClick: () -> Unit) {
    val form = RoundedCornerShape(12.dp)
    val f = if (an) Weiss else Schwarz
    Row(
        Modifier.padding(horizontal = 14.dp, vertical = 3.dp).fillMaxWidth().height(58.dp).clip(form).background(if (an) Schwarz else Weiss)
            .border(1.5.dp, Schwarz, form).tipp(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                T(tat.titel, titelStil(21.sp, f).knapp(1f), Modifier.weight(1f), zeilen = 1)
                if (schild != null) Etikett(schild, farbe = f)
            }
            T(tat.text, textStil(16.sp, f).knapp(1.1f), zeilen = 1)
        }
        if (an) Symbol(Sym.HAKEN, f, 20.dp)
    }
}
