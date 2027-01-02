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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import show.jangregersen.buehne.App
import show.jangregersen.buehne.daten.Bestand
import show.jangregersen.buehne.daten.Eintrag
import show.jangregersen.buehne.daten.SetListe
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.PAUSE_STOPP
import show.jangregersen.buehne.daten.PAUSE_STUFEN
import show.jangregersen.buehne.daten.automatikUmschalten
import show.jangregersen.buehne.daten.dauerMs
import show.jangregersen.buehne.daten.mitPausenMs
import show.jangregersen.buehne.daten.naechsteStufe
import show.jangregersen.buehne.daten.pauseStufe
import show.jangregersen.buehne.daten.schieben
import show.jangregersen.buehne.daten.songAendern
import show.jangregersen.buehne.daten.verschieben

/** Ein Tipp auf die Pause: nächste Stufe (Stopp → 0 s → 10 s → 30 s → 1 min → 2 min). */
fun pauseWeiter(songId: Long) =
    App.ablage.aendern { it.songAendern(songId) { x -> x.copy(pauseSek = naechsteStufe(x.pauseStufe)) } }

fun pauseText(sek: Int): String = when {
    sek <= 0 -> "0 s"
    sek < 60 -> "$sek s"
    sek % 60 == 0 -> "${sek / 60} min"
    else -> "%d:%02d min".format(sek / 60, sek % 60)
}

/** Eine Pausen-Stufe (Speicherwert) als kurzer Text: „Stopp“, „0 s“, „30 s“, „1 min“ … */
fun stufeText(stufe: Int): String = if (stufe == PAUSE_STOPP) "Stopp" else pauseText(stufe)

/**
 * Die Pausen als Knopfreihe (Jans Wahl 15.11., seit 5.12. mit „Stopp“ vorne). Steht ein alter
 * Wert drin (z. B. 20 s), ist keiner gewählt.
 */
@Composable
fun PausenWahl(song: Song, modifier: Modifier = Modifier, hoehe: androidx.compose.ui.unit.Dp = 50.dp) {
    Segmente(PAUSE_STUFEN.map { stufeText(it) }, PAUSE_STUFEN.indexOf(song.pauseStufe), modifier, hoehe = hoehe, groesse = 16.sp) { i ->
        App.ablage.aendern { it.songAendern(song.id) { s -> s.copy(pauseSek = PAUSE_STUFEN[i]) } }
    }
}

// ── Set bearbeiten (Vorbereiten) ─────────────────────────────────────────────

@Composable
fun SetBearbeitenSeite(navi: Navi, setId: Long) {
    val b by App.ablage.stand.collectAsState()
    val set = b.set(setId) ?: run { WegHier(navi); return }
    Column(Modifier.fillMaxSize()) {
        SeitenKopf(navi, "Bearbeiten", rechts = { PunkteImBand("Set-Menü") { setMenue(navi, set.id) } })
        SetLaenge(set, b)
        // 5.12.: derselbe Schalter wie auf der Set-Karte.
        Row(Modifier.padding(start = 14.dp, end = 18.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AutomatikSchalter(set.automatik, Schwarz, Weiss) { App.ablage.aendern { it.automatikUmschalten(set.id) } }
        }
        SeitenListe(
            eintraege = set.eintraege, zeilenHoehe = 58.dp, modifier = Modifier.weight(1f), schluessel = "bearb$setId",
            fussHoehe = AKTIONSLEISTE_HOEHE,
            fuss = { s, n, _, zur, vor ->
                AktionsLeiste(s, n, zur, vor, listOf(
                    Aktion("Songs", Sym.PLUS, voll = true) { navi.zu(Seite.Archiv(setId)) },
                    Aktion("Umstellen") { navi.zu(Seite.Umstellen(setId)) }
                ))
            },
            leer = {
                Column(Modifier.padding(18.dp)) {
                    T("Dieses Set ist noch leer.", titelStil(26.sp))
                    Abstand(12.dp)
                    TextKnopf("Songs hinzufügen", Modifier.fillMaxWidth(), Art.VOLL, symbol = Sym.PLUS) { navi.zu(Seite.Archiv(setId)) }
                }
            }
        ) { i, e ->
            val s = b.song(e.songId) ?: return@SeitenListe
            BearbeitenZeile(i + 1, s, e, set.automatik) { navi.zu(Seite.SongKarte(setId, s.id)) }
        }
    }
}

/** Welches Set und wie lang: groß der Name mit der Musik, daneben mit den Pausen dazwischen. Ein langer Name wird gekürzt, die Zeit nie. */
@Composable
private fun SetLaenge(set: SetListe, b: Bestand) {
    val musik = set.dauerMs(b)
    val ganz = set.mitPausenMs(b)
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth().height(46.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                T(set.name, titelStil(32.sp), Modifier.weight(1f, fill = false), zeilen = 1)
                T("· ${minuten(musik)}", titelStil(32.sp).copy(fontFeatureSettings = "tnum"), Modifier.semantics { contentDescription = "Set-Länge ${minuten(musik)}" }, zeilen = 1)
            }
            Column(horizontalAlignment = Alignment.End) {
                T("${set.eintraege.size} ${if (set.eintraege.size == 1) "Song" else "Songs"}", textStil(16.sp, gewicht = FontWeight.Bold).knapp(), zeilen = 1)
                T(if (minuten(ganz) != minuten(musik)) "mit Pausen ${minuten(ganz)}" else "nur Musik", textStil(16.sp).knapp(), zeilen = 1)
            }
        }
        Linie(dicke = 2.5.dp)
    }
}

@Composable
private fun BearbeitenZeile(nr: Int, s: Song, e: Eintrag, automatik: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 10.dp).fillMaxWidth().height(57.dp).tipp(onClick = onClick).padding(start = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(Modifier.width(26.dp), contentAlignment = Alignment.Center) {
            if (e.gespielt) Box(Modifier.size(22.dp).clip(RoundedCornerShape(11.dp)).background(Schwarz), contentAlignment = Alignment.Center) { Symbol(Sym.HAKEN, Weiss, 13.dp) }
            else T("$nr", titelStil(22.sp))
        }
        Column(Modifier.weight(1f)) {
            // 22 statt 24 (31.12.): So stehen alle Titel bis auf einen ganz da, der Pausen-Kasten daneben braucht seinen Platz.
            PassenderTitel(s.titel, { titelStil(it).knapp() }, 22)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (s.ansageVorher.isNotBlank() || s.ansageNachher.isNotBlank()) Symbol(Sym.MIKRO, Schwarz, 14.dp)
                // 30.12.: Kapo, Tonart und Länge statt „dann weiter“ (das sagt schon der Kasten rechts): So sieht Jan
                // beim Bauen, wo der Kapo wandert.
                T(metaZeile(s), textStil(15.sp).knapp(), zeilen = 1)
            }
        }
        // Jans Wunsch 15.11.: Pause mit einem Tipp umschalten (seit 5.12. mit „Stopp“). Ist die
        // Automatik des Sets aus, wirkt die Pause nicht: grau, aber weiter einstellbar.
        val form = RoundedCornerShape(12.dp)
        val f = if (automatik) Schwarz else Grau
        Box(
            Modifier.width(66.dp).height(46.dp).clip(form).border(2.5.dp, f, form)
                .semantics { contentDescription = "Pause umschalten" }
                .tipp { pauseWeiter(s.id) },
            contentAlignment = Alignment.Center
        ) {
            T(stufeText(s.pauseStufe), titelStil(22.sp, f), zeilen = 1)
        }
    }
    Linie(Modifier.padding(horizontal = 10.dp))
}

/** Die Reihenfolge im Set ändern (seit 2.1.2027 eine eigene Seite): erst den Song antippen, dann seinen neuen Platz. */
@Composable
fun UmstellenSeite(navi: Navi, setId: Long) {
    val b by App.ablage.stand.collectAsState()
    val eintraege = (b.set(setId) ?: run { WegHier(navi); return }).eintraege
    var inHand by remember { mutableStateOf<Long?>(null) }
    val onNehmen = { id: Long? -> inHand = id }
    Column(Modifier.fillMaxSize()) {
        SeitenKopf(navi, "Umstellen")
        val hand = inHand?.takeIf { id -> eintraege.any { it.songId == id } }?.let { b.song(it) }
        if (hand != null) {
            val pos = eintraege.indexOfFirst { it.songId == hand.id } + 1
            Row(
                Modifier.padding(start = 10.dp, end = 10.dp, top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).gestrichelt(14.dp, 2.5.dp).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Etikett("In der Hand · Platz $pos")
                    T(hand.titel, textStil(22.sp, gewicht = FontWeight.Bold), zeilen = 1)
                }
                SymbolKnopf(Sym.HOCH, "Einen Platz nach oben", Modifier.width(48.dp), hoehe = 48.dp, groesse = 18.dp) { App.buehne.setOrdnen(setId) { it.schieben(setId, hand.id, -1) } }
                SymbolKnopf(Sym.RUNTER, "Einen Platz nach unten", Modifier.width(48.dp), hoehe = 48.dp, groesse = 18.dp) { App.buehne.setOrdnen(setId) { it.schieben(setId, hand.id, 1) } }
                SymbolKnopf(Sym.KREUZ, "Loslassen", Modifier.width(48.dp), Art.OHNE, hoehe = 48.dp, groesse = 16.dp) { onNehmen(null) }
            }
            T("Tippe auf den Song, vor den er soll.", textStil(15.sp), Modifier.padding(start = 18.dp, top = 8.dp))
        } else {
            T("Tippe den Song an, den du verschieben willst.", textStil(16.sp), Modifier.padding(start = 18.dp, end = 18.dp, top = 12.dp))
        }
        val liste = eintraege.filter { it.songId != hand?.id }
        SeitenListe(
            eintraege = liste, zeilenHoehe = 56.dp, modifier = Modifier.weight(1f), schluessel = "versch$setId", oben = 4.dp,
            fussHoehe = if (hand != null) 140.dp else 78.dp,
            fuss = { s, n, _, z, v ->
                Column {
                    if (hand != null) TextKnopf("Ans Ende vom Set", Modifier.padding(horizontal = 10.dp).fillMaxWidth(), Art.DUENN, hoehe = 48.dp, groesse = 16.sp) {
                        App.buehne.setOrdnen(setId) { it.verschieben(setId, hand.id, null) }; onNehmen(null)
                    }
                    Blaetterleiste(s, n, z, v, mitteKlein = if (hand != null) "Blättern nimmt den Song mit" else null)
                }
            }
        ) { _, e ->
            val s = b.song(e.songId) ?: return@SeitenListe
            val nr = eintraege.indexOf(e) + 1
            Row(
                Modifier.padding(horizontal = 10.dp).fillMaxWidth().height(56.dp).tipp {
                    if (hand == null) onNehmen(s.id) else { App.buehne.setOrdnen(setId) { it.verschieben(setId, hand.id, s.id) }; onNehmen(null) }
                }.padding(start = 6.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (hand != null) Symbol(Sym.RECHTS, Schwarz, 14.dp)
                T("$nr", titelStil(20.sp), Modifier.width(24.dp))
                PassenderTitel(s.titel, { textStil(it) }, 21, 15, Modifier.weight(1f), durchgestrichen = e.gespielt)
                if (hand != null) Etikett("davor")
            }
            Linie(Modifier.padding(horizontal = 10.dp))
        }
    }
}
