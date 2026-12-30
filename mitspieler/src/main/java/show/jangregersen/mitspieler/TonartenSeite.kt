package show.jangregersen.mitspieler

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Tonarten eintragen, ein Tipp pro Song: oben die Songs, unten alle 24 Tonarten. Nach dem Tipp ist von
 * selbst der nächste Song ohne Tonart dran. Wählt Jan vorne einen anderen Song, springt die Seite mit.
 */
@Composable
internal fun TonartenSeite(bild: Verbindung.Bild, von: Long, eintragen: (Long, String) -> Unit, zu: () -> Unit) {
    BackHandler(onBack = zu)
    val archiv = bild.liste.archiv
    // Die Reihenfolge steht fest, solange die Seite offen ist, sonst hüpfen die Zeilen beim Eintragen.
    val folge = remember(archiv.map { it.id }.toSet()) { Tonarten.reihenfolge(bild.liste) }
    val vorne = bild.stand.lied?.id
    var wahl by rememberSaveable {
        mutableStateOf(von.takeIf { v -> archiv.any { it.id == v } }
            ?: vorne?.takeIf { v -> archiv.any { it.id == v && it.tonart.isBlank() } }
            ?: Tonarten.naechsterOhne(folge, null, bild.liste) ?: folge.firstOrNull())
    }
    var vorneZuletzt by rememberSaveable { mutableStateOf(vorne) }
    LaunchedEffect(vorne) {
        if (vorne != vorneZuletzt && vorne != null && folge.contains(vorne)) wahl = vorne
        vorneZuletzt = vorne
    }
    val lied = archiv.firstOrNull { it.id == wahl }
    val setzen: (String) -> Unit = { t ->
        if (lied != null) {
            val fehlte = lied.tonart.isBlank()
            eintragen(lied.id, t)
            // Nur beim Abarbeiten weiterspringen. Wer eine Tonart verbessert, will das Ergebnis sehen.
            if (fehlte && t.isNotBlank()) Tonarten.naechsterOhne(folge, lied.id, bild.liste)?.let { wahl = it }
        }
    }

    Box(Modifier.fillMaxSize().background(Grund).safeDrawingPadding()) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Column(Modifier.weight(1f).fillMaxHeight()) { Oben(bild, zu); Songs(archiv, folge, wahl, bild, Modifier.weight(1f)) { wahl = it } }
                    Column(Modifier.weight(1.1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom) { Tasten(lied, setzen) }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Oben(bild, zu)
                    Songs(archiv, folge, wahl, bild, Modifier.weight(1f)) { wahl = it }
                    Spacer(Modifier.height(8.dp))
                    Tasten(lied, setzen)
                }
            }
        }
    }
}

@Composable
private fun Oben(bild: Verbindung.Bild, zu: () -> Unit) {
    val fehlen = bild.liste.archiv.count { it.tonart.isBlank() }
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T(when (fehlen) { 0 -> "Alle Tonarten da"; 1 -> "1 Tonart fehlt"; else -> "$fehlen Tonarten fehlen" }, 30.sp, Weiss, FontWeight.ExtraBold)
            val n = bild.offen.size
            when {
                bild.verbunden && n == 0 -> T("Auf beiden Geräten gleich", 18.sp, Gruen, FontWeight.SemiBold)
                bild.verbunden -> T("Wird übertragen …", 18.sp, Gelb, FontWeight.SemiBold)
                n == 0 -> T("Keine Verbindung zum Mudita", 18.sp, Rot, FontWeight.SemiBold)
                else -> T("$n gemerkt, der Mudita bekommt sie später", 18.sp, Rot, FontWeight.SemiBold)
            }
        }
        Box(Modifier.height(48.dp).clip(RoundedCornerShape(10.dp)).background(Weiss).clickable(onClick = zu).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
            T("Fertig", 24.sp, Grund, FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun Songs(archiv: List<Lied>, folge: List<Long>, wahl: Long?, bild: Verbindung.Bild, modifier: Modifier, waehlen: (Long) -> Unit) {
    val lieder = remember(archiv) { archiv.associateBy { it.id } }
    val liste = rememberLazyListState()
    LaunchedEffect(wahl) { folge.indexOf(wahl).takeIf { it >= 0 }?.let { liste.animateScrollToItem((it - 1).coerceAtLeast(0)) } }
    LazyColumn(modifier.fillMaxWidth(), liste) {
        items(folge.size, key = { folge[it] }) { i ->
            val l = lieder[folge[i]] ?: return@items
            val dran = l.id == wahl
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).background(if (dran) Weiss else Color.Transparent)
                    .clickable { waehlen(l.id) }.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                T(l.titel, 25.sp, if (dran) Grund else Weiss, if (dran) FontWeight.ExtraBold else FontWeight.SemiBold, Modifier.weight(1f))
                if (l.id == bild.stand.lied?.id) {
                    T("VORNE", 14.sp, if (dran) Grund else Leise, FontWeight.Bold, Modifier.padding(start = 8.dp))
                }
                Spacer(Modifier.width(10.dp))
                val farbe = when { l.tonart.isBlank() -> if (dran) Grund else Blass; dran -> Grund; l.id in bild.offen -> Leise; else -> Gelb }
                T(Ansicht.tonart(l.tonart), 27.sp, farbe, FontWeight.ExtraBold, Modifier.widthIn(min = 48.dp), mitte = true)
            }
        }
    }
}

/** Alle 24 Tonarten. Hat Jan einen Kapo drauf, steht klein darunter, was er dafür greift. */
@Composable
private fun Tasten(lied: Lied?, setzen: (String) -> Unit) {
    var schreiben by remember(lied?.id) { mutableStateOf(false) }
    if (lied == null) return
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Karte).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        T(lied.titel, 28.sp, Weiss, FontWeight.ExtraBold)
        T(if (lied.kapo > 0) "Klingend, so wie am Klavier. Jan spielt mit Kapo ${lied.kapo}, klein steht sein Griff." else "Klingend, so wie am Klavier. Jan spielt ohne Kapo.",
            18.sp, Leise, FontWeight.SemiBold, zeilen = 2)
        if (schreiben) { Freitext(lied, { setzen(it); schreiben = false }) { schreiben = false }; return@Column }
        Feld("DUR", Tonarten.DUR, lied, setzen)
        Feld("MOLL", Tonarten.MOLL, lied, setzen)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Neben("Selbst schreiben", Modifier.weight(1f)) { schreiben = true }
            if (lied.tonart.isNotBlank()) Neben("Löschen", Modifier.weight(1f)) { setzen("") }
        }
    }
}

@Composable
private fun Feld(name: String, tonarten: List<String>, lied: Lied, setzen: (String) -> Unit) {
    T(name, 15.sp, Leise, FontWeight.Bold, Modifier.padding(top = 2.dp))
    for (reihe in tonarten.chunked(6)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (t in reihe) {
            val an = Tonarten.gleich(t, lied.tonart)
            Column(
                Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(8.dp)).background(if (an) Gelb else Color(0xFF2B2E34)).clickable { setzen(t) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                T(Ansicht.tonart(t), 26.sp, if (an) Grund else Weiss, FontWeight.ExtraBold)
                // Das deutsche H heißt hier B, wie in TrikTrak.
                val klein = Tonarten.griff(t, lied.kapo)?.let { "Griff ${Ansicht.tonart(it)}" } ?: when (t) { "B" -> "= H"; "Bm" -> "= Hm"; else -> null }
                if (klein != null) T(klein, 13.sp, if (an) Grund else Leise, FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun Neben(text: String, modifier: Modifier, tun: () -> Unit) {
    Box(modifier.height(44.dp).clip(RoundedCornerShape(8.dp)).border(1.5.dp, Blass, RoundedCornerShape(8.dp)).clickable(onClick = tun), contentAlignment = Alignment.Center) {
        T(text, 20.sp, Leise)
    }
}

/** Für alles, was keine einfache Tonart ist, z. B. „G → A“. */
@Composable
private fun Freitext(lied: Lied, fertig: (String) -> Unit, zurueck: () -> Unit) {
    var t by remember { mutableStateOf(lied.tonart) }
    val fokus = remember { FocusRequester() }
    LaunchedEffect(Unit) { fokus.requestFocus() }
    BackHandler(onBack = zurueck)
    BasicTextField(
        t, { t = it.take(Wunsch.MAX_TONART) }, singleLine = true,
        textStyle = TextStyle(color = Weiss, fontSize = 30.sp, fontWeight = FontWeight.Bold), cursorBrush = SolidColor(Gelb),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { fertig(t) }),
        modifier = Modifier.fillMaxWidth().focusRequester(fokus).border(2.dp, Gelb, RoundedCornerShape(8.dp)).padding(12.dp),
    )
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Neben("Zurück", Modifier.weight(1f), zurueck)
        Neben("Speichern", Modifier.weight(1f)) { fertig(t) }
    }
}
