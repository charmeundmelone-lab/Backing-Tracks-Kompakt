package show.jangregersen.buehne.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import show.jangregersen.buehne.App
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.spiel.KapoSchritt
import show.jangregersen.buehne.spiel.kapoSchritt

// ── Kapo und Tonart des nächsten Songs (30.12.) ──────────────────────────────
// Jan: „Ich verpasse manchmal Tonart und Kapo zum nächsten Song während des Gigs.“ Zwei Bausteine,
// überall gleich: das kleine Schild (Leiste, Textseite) und die große Tafel zwischen zwei Songs.
// Schwarz auf hellem bzw. weiß auf schwarzem Grund gefüllt = der Kapo wandert, Jan muss umgreifen.

/** Der Pfeil „kommt danach“ (30.12., Jan: „Statt danach würde auch ein Pfeil reichen“), überall derselbe. */
@Composable
fun DanachPfeil(farbe: androidx.compose.ui.graphics.Color, groesse: Dp = 20.dp) {
    Box(Modifier.semantics { contentDescription = "DANACH" }) { Symbol(Sym.PFEIL, farbe, groesse) }
}

/** „KAPO 2 · D“, ohne Kapo „KAPO 0 · D“. Auf dem Schild steht statt des Worts das Zeichen, dieser Text beschreibt es. */
fun kapoTonartText(s: Song): String =
    "KAPO ${s.kapo.coerceAtLeast(0)}" + (s.tonart.trim().takeIf { it.isNotEmpty() }?.let { " · $it" } ?: "")

/** Kapo und Tonart kurz: Kapo-Zeichen, Bund, Tonart (31.12., Jan: „reichen mir abgekürzt … Vielleicht kaposymbol?“). */
@Composable
fun KapoKurz(song: Song, farbe: androidx.compose.ui.graphics.Color, groesse: Int) {
    Row(Modifier.semantics { contentDescription = kapoTonartText(song) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Symbol(Sym.KAPO, farbe, (groesse * 0.86f).dp)
        T("${song.kapo.coerceAtLeast(0)}" + (song.tonart.trim().takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""), titelStil(groesse.sp, farbe).knapp(), zeilen = 1, ueberlauf = TextOverflow.Visible)
    }
}

/** Kleines Schild mit Kapo und Tonart. [auffaellig] = gefüllt. */
@Composable
fun KapoSchild(song: Song, auffaellig: Boolean, aufSchwarz: Boolean, hoehe: Dp, modifier: Modifier = Modifier, groesse: Int = 20) {
    val vorne = if (aufSchwarz) Weiss else Schwarz
    val grund = if (aufSchwarz) Schwarz else Weiss
    val form = RoundedCornerShape(8.dp)
    Box(
        modifier.height(hoehe).clip(form).background(if (auffaellig) vorne else grund).border(2.dp, vorne, form)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) { KapoKurz(song, if (auffaellig) grund else vorne, groesse) }
}

/**
 * Was nach dem laufenden Song kommt, in EINER Zeile: Pfeil, Titel, Kapo und Tonart. Gleich in der Player-Leiste
 * und auf der Textseite (30.12.). [mitHalt] = auch zeigen, dass danach eine Ansage kommt oder angehalten wird.
 */
@Composable
fun DanachZeile(folge: show.jangregersen.buehne.spiel.Folge, aktuell: Song, aufSchwarz: Boolean, eingriff: String?, mitHalt: Boolean = false) {
    val vorne = if (aufSchwarz) Weiss else Schwarz
    val grund = if (aufSchwarz) Schwarz else Weiss
    val kommt = folge.song
    Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        // Fußschalter: Schleife, Sprung oder „Band weg“ steht dort, wo Jan ohnehin nach dem Nächsten schaut.
        if (eingriff != null) Box(Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(8.dp)).background(vorne).padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
            T(eingriff, titelStil(22.sp, grund).knapp(), zeilen = 1)
        } else {
            DanachPfeil(vorne, 20.dp)
            val name = kommt?.titel ?: if (folge.ohneSet) "im Archiv wählen" else "Set zu Ende"
            // Die Schrift sitzt tief in ihrer Zeile, deshalb etwas höher.
            Box(Modifier.weight(1f).offset(y = (-2).dp)) { PassenderTitel(if (kommt != null && folge.folgeSet != null) "${folge.folgeSet.name}: $name" else name, { titelStil(it, vorne).knapp() }, 22) }
            if (kommt != null) {
                if (mitHalt) {
                    if (!folge.weiter) Box(Modifier.semantics { contentDescription = "hält an" }) { Symbol(Sym.STOP, vorne, 16.dp) }
                    else if (aktuell.ansageNachher.isNotBlank() || kommt.ansageVorher.isNotBlank()) Box(Modifier.semantics { contentDescription = "Ansage" }) { Symbol(Sym.MIKRO, vorne, 18.dp) }
                }
                // Ohne Musikdatei käme er nicht (1.1.2027): Das muss Jan sehen, solange noch ein anderer läuft.
                val fehlend by App.buehne.fehlend.collectAsState()
                if (kommt.id in fehlend) T("Datei fehlt", titelStil(22.sp, vorne).knapp(), zeilen = 1)
                else KapoSchild(kommt, auffaellig = kapoSchritt(aktuell, kommt)?.wechsel == true, aufSchwarz = aufSchwarz, hoehe = 32.dp, groesse = 22)
            }
        }
    }
}

/**
 * Die große Tafel zwischen zwei Songs: Titel, darunter KAPO und TONART so groß, wie es geht, auch
 * aus zwei Metern lesbar. [vorher] = der Song, der gerade zu Ende ging. [raus] = Titel, den Jan hier eben mit „−“
 * herausgenommen hat: Er steht statt [ober] da, ein Tipp darauf holt ihn zurück ([onZurueck]).
 */
@Composable
fun NaechsterTafel(song: Song, vorher: Song?, ober: String, modifier: Modifier = Modifier, raus: String? = null, onZurueck: () -> Unit = {}, rechts: (@Composable () -> Unit)? = null) {
    val schritt = kapoSchritt(vorher, song)
    Column(
        modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 10.dp)
            .semantics { contentDescription = "Als Nächstes" },
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Ohne Set steht hier nichts dazu, dann rückt der Pfeil vor den Titel und die Werte werden größer.
        val oben = ober.isNotEmpty() || rechts != null
        if (oben) Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (raus != null) Row(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(9.dp)).border(2.5.dp, Schwarz, RoundedCornerShape(9.dp)).tipp(onClick = onZurueck)
                    .semantics { contentDescription = "Zurückholen: $raus" }.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Symbol(Sym.UNDO, Schwarz, 18.dp)
                T(raus, textStil(17.sp, gewicht = FontWeight.Bold).knapp(), Modifier.weight(1f), zeilen = 1, durchgestrichen = true)
            } else Row(Modifier.weight(1f).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DanachPfeil(Schwarz, 26.dp)
                Etikett(ober)
            }
            rechts?.invoke()
        }
        // Hier darf ein langer Titel zwei Zeilen haben, abgeschnitten nützt er nichts (Jan, 30.12.).
        Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!oben) DanachPfeil(Schwarz, 26.dp)
            T(song.titel, titelStil(36.sp).copy(lineHeight = 37.sp), zeilen = 2)
        }
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GrosserWert("Kapo", if (song.kapo > 0) "${song.kapo}" else "ohne", schritt, Modifier.weight(1f))
            GrosserWert("Tonart", song.tonart.trim().ifEmpty { "–" }, null, Modifier.weight(1f))
        }
        if (song.notiz.isNotBlank()) Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Etikett("Notiz")
            T(song.notiz, textStil(24.sp, gewicht = FontWeight.Bold), Modifier.weight(1f), zeilen = 2)
        }
    }
}

private val WERT_GROESSEN = listOf(150, 128, 108, 92, 78, 66, 54, 44, 34)

/** Ein Kasten der Tafel. Wandert der Kapo, ist er schwarz gefüllt; darunter steht, was zu tun ist. */
@Composable
private fun GrosserWert(name: String, wert: String, schritt: KapoSchritt?, modifier: Modifier) {
    val voll = schritt?.wechsel == true
    val vorne = if (voll) Weiss else Schwarz
    val form = RoundedCornerShape(16.dp)
    Column(
        modifier.fillMaxHeight().clip(form).background(if (voll) Schwarz else Weiss).border(3.dp, Schwarz, form).padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        T(name.uppercase(), etikettStil(vorne, 17.sp), zeilen = 1)
        val messer = rememberTextMeasurer()
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val dichte = LocalDensity.current
            // Die größte Schrift, die in den Kasten passt („2“ wird riesig, „ohne“ und „F#m7“ kleiner).
            val sp = WERT_GROESSEN.firstOrNull { g ->
                with(dichte) { g.sp.toPx() } <= constraints.maxHeight &&
                    messer.measure(wert, titelStil(g.sp).copy(lineHeight = g.sp), maxLines = 1, softWrap = false).size.width <= constraints.maxWidth
            } ?: WERT_GROESSEN.last()
            T(wert, titelStil(sp.sp, vorne).copy(lineHeight = sp.sp), zeilen = 1, ueberlauf = TextOverflow.Visible)
        }
        // Immer gleich hoch, damit beide Werte auf einer Linie stehen.
        Box(Modifier.height(26.dp), contentAlignment = Alignment.Center) {
            if (schritt != null) T(schritt.text, textStil(18.sp, vorne, FontWeight.Bold).knapp(), zeilen = 1)
        }
    }
}
