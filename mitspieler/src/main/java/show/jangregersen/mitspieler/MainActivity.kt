package show.jangregersen.mitspieler

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Alles auf einem Bildschirm, nichts zu bedienen: Song, Tonart, Teil, was danach kommt, ganze Setliste. */
class MainActivity : ComponentActivity() {
    private lateinit var verbindung: Verbindung

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        verbindung = Verbindung(applicationContext)
        setContent {
            // Feste Schriftgrößen: Die Aufteilung ist auf Lesen aus einem Meter abgestimmt.
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, 1f)) {
                val bild by verbindung.bild.collectAsState()
                Anzeige(bild) { startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
            }
        }
    }

    override fun onStart() { super.onStart(); verbindung.an() }
    override fun onStop() { super.onStop(); verbindung.aus() }
}

private val Grund = Color(0xFF0B0C0E)
private val Karte = Color(0xFF1A1C20)
private val Weiss = Color(0xFFF7F7F5)
private val Leise = Color(0xFFA3A8B0)
private val Blass = Color(0xFF6B7078)
private val Gelb = Color(0xFFFFC933)
private val Gruen = Color(0xFF4CD483)
private val Rot = Color(0xFFFF7A66)

private val Schmal = FontFamily(
    Font(R.font.barlow_cond_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_cond_bold, FontWeight.Bold),
    Font(R.font.barlow_cond_extrabold, FontWeight.ExtraBold),
)

@Composable
private fun T(
    text: String, groesse: TextUnit, farbe: Color = Weiss, dicke: FontWeight = FontWeight.Bold,
    modifier: Modifier = Modifier, zeilen: Int = 1, mitte: Boolean = false,
) = BasicText(
    text, modifier, maxLines = zeilen, overflow = TextOverflow.Ellipsis,
    style = TextStyle(color = farbe, fontSize = groesse, lineHeight = groesse * 1.05f, fontWeight = dicke, fontFamily = Schmal,
        textAlign = if (mitte) TextAlign.Center else TextAlign.Start, fontFeatureSettings = "tnum"),
)

@Composable
private fun Anzeige(bild: Verbindung.Bild, wlanOeffnen: () -> Unit) {
    // Eigene Uhr, damit die Zeit zwischen den Meldungen und bei Funkpausen weiterläuft.
    var jetzt by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) { while (true) { jetzt = SystemClock.elapsedRealtime(); delay(200) } }

    Box(Modifier.fillMaxSize().background(Grund).safeDrawingPadding()) {
        if (bild.empfangen == 0L && !bild.verbunden) {
            Willkommen(bild, wlanOeffnen)
            return@Box
        }
        val a = Ansicht.von(bild.stand, maxOf(jetzt, bild.empfangen) - bild.empfangen)
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Column(Modifier.weight(1.25f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Kopf(bild, a)
                        Jetzt(bild.stand, a, 104.sp, flach = true)
                        Teile(bild.stand, a)
                    }
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Danach(bild.stand, a)
                        Setliste(bild, Modifier.weight(1f))
                    }
                }
            } else {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Kopf(bild, a)
                    Jetzt(bild.stand, a, 120.sp)
                    Teile(bild.stand, a)
                    Danach(bild.stand, a)
                    Setliste(bild, Modifier.weight(1f))
                }
            }
        }
    }
}

/** Oben: was gerade passiert, in einem Wort. Rechts Set und Platz, bei Funkloch ein deutlicher Hinweis. */
@Composable
private fun Kopf(bild: Verbindung.Bild, a: Ansicht) {
    val (wort, farbe) = when (a.lage) {
        Lage.LAEUFT -> "LÄUFT" to Gruen
        Lage.PAUSE -> "GLEICH" to Gelb
        Lage.SUCHT -> "SONG WIRD GESUCHT" to Gelb
        Lage.ANGEHALTEN -> "ANGEHALTEN" to Rot
        Lage.BEREIT -> "BEREIT" to Weiss
        Lage.SET_ENDE -> "SET ZU ENDE" to Weiss
        Lage.LEER -> "KEIN SONG" to Leise
    }
    Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.clip(RoundedCornerShape(6.dp)).background(farbe).padding(horizontal = 12.dp, vertical = 3.dp)) {
            T(wort, 22.sp, Grund, FontWeight.ExtraBold)
        }
        Spacer(Modifier.width(12.dp))
        val set = bild.liste.sets.firstOrNull { it.id == bild.stand.setId }
        val platz = set?.lieder?.indexOfFirst { it.id == bild.stand.lied?.id }?.takeIf { it >= 0 }?.let { " · ${it + 1} von ${set.lieder.size}" }.orEmpty()
        if (bild.verbunden) {
            T(set?.let { it.name + platz } ?: "Ohne Set", 20.sp, Leise, FontWeight.SemiBold, Modifier.weight(1f))
            Box(Modifier.size(12.dp).clip(CircleShape).background(Gruen))
        } else {
            T("Keine Verbindung, sucht weiter …", 20.sp, Rot, FontWeight.Bold, Modifier.weight(1f))
            Box(Modifier.size(12.dp).clip(CircleShape).border(2.dp, Rot, CircleShape))
        }
    }
}

/** Der Song mit seiner Tonart, so groß es geht. */
@Composable
private fun Jetzt(s: Stand, a: Ansicht, tonGroesse: TextUnit, flach: Boolean = false) {
    val lied = s.lied
    if (lied == null) {
        T("Vorne ist noch kein Song gewählt", 34.sp, Leise, zeilen = 2)
        return
    }
    Column(Modifier.fillMaxWidth()) {
        T(lied.titel, if (flach) 40.sp else 46.sp, Weiss, FontWeight.ExtraBold, zeilen = if (flach) 1 else 2)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                T("TONART", 16.sp, Leise, FontWeight.SemiBold)
                // Fehlt sie in TrikTrak, soll das nicht wie eine Angabe aussehen. Lange wie „B dorisch“ kleiner.
                if (lied.tonart.isBlank()) T("nicht eingetragen", 30.sp, Blass, FontWeight.SemiBold, Modifier.padding(vertical = 20.dp))
                else T(Ansicht.tonart(lied.tonart), if (lied.tonart.trim().length > 4) tonGroesse * 0.45f else tonGroesse, Gelb, FontWeight.ExtraBold)
            }
            Column(horizontalAlignment = Alignment.End) {
                when (a.lage) {
                    Lage.PAUSE -> {
                        T("STARTET IN", 16.sp, Leise, FontWeight.SemiBold)
                        T(Ansicht.zeit(a.startInSek * 1000L), 64.sp, Weiss, FontWeight.ExtraBold)
                    }
                    Lage.LAEUFT, Lage.ANGEHALTEN -> {
                        T("NOCH", 16.sp, Leise, FontWeight.SemiBold)
                        T(Ansicht.zeit(s.dauerMs - a.positionMs), 64.sp, Weiss, FontWeight.ExtraBold)
                    }
                    else -> {
                        T("LÄNGE", 16.sp, Leise, FontWeight.SemiBold)
                        T(Ansicht.zeit(s.dauerMs), 64.sp, Leise, FontWeight.ExtraBold)
                    }
                }
                if (lied.bpm > 0) T("${lied.bpm} BPM", 24.sp, Leise, FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(8.dp))
        Balken(if (s.dauerMs > 0) a.positionMs.toFloat() / s.dauerMs else 0f, Weiss, 6.dp)
        if (lied.notiz.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().border(2.dp, Gelb, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 8.dp)) {
                T(lied.notiz, 26.sp, Gelb, zeilen = 2)
            }
        }
    }
}

/** Songteil jetzt und gleich. Kurz vor dem Wechsel wird die Karte gelb. Ohne eingemessene Teile fehlt sie ganz. */
@Composable
private fun Teile(s: Stand, a: Ansicht) {
    if (s.teile.isEmpty() || (a.teilJetzt == null && a.teilGleich == null)) return
    val nah = a.teilNah
    val vorn = if (nah) Grund else Weiss
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (nah) Gelb else Karte).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(a.teilJetzt ?: "Vorspiel", 34.sp, vorn, FontWeight.ExtraBold, Modifier.weight(1f))
            if (a.teilGleich != null) {
                T("dann ${a.teilGleich}", 26.sp, if (nah) Grund else Leise, FontWeight.Bold, Modifier.widthIn(max = 190.dp))
                Spacer(Modifier.width(10.dp))
                T(Ansicht.zeit(a.teilInSek * 1000L), 34.sp, vorn, FontWeight.ExtraBold)
            }
        }
        Spacer(Modifier.height(8.dp))
        Balken(a.teilAnteil, vorn, 5.dp, if (nah) Color(0x40000000) else Color(0xFF34373D))
    }
}

@Composable
private fun Danach(s: Stand, a: Ansicht) {
    val d = s.danach
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Karte).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            val wie = when {
                d == null -> ""
                !s.weiter -> " · startet von Hand"
                s.pauseSek > 0 -> " · nach ${Ansicht.zeit(s.pauseSek * 1000L)} Pause"
                else -> " · sofort"
            }
            T("DANACH$wie", 17.sp, Leise, FontWeight.SemiBold)
            T(d?.titel ?: if (a.lage == Lage.LEER) "–" else "Letzter Song im Set", 30.sp, if (d == null) Leise else Weiss, FontWeight.Bold)
        }
        if (d != null) {
            Spacer(Modifier.width(12.dp))
            T(Ansicht.tonart(d.tonart), 48.sp, if (d.tonart.isBlank()) Blass else Gelb, FontWeight.ExtraBold)
        }
    }
}

/** Alle Sets des Abends. Der laufende Song bleibt von selbst im Blick, Blättern mit dem Finger geht auch. */
@Composable
private fun Setliste(bild: Verbindung.Bild, modifier: Modifier) {
    val zeilen = remember(bild.liste) {
        bild.liste.sets.flatMap { s -> listOf<Pair<SetInfo, Lied?>>(s to null) + s.lieder.map { s to it } }
    }
    val lied = bild.stand.lied?.id
    val dran = zeilen.indexOfFirst { (s, l) -> l != null && l.id == lied && s.id == bild.stand.setId }
    val liste = rememberLazyListState()
    LaunchedEffect(dran, zeilen.size) { if (dran >= 0) liste.animateScrollToItem((dran - 1).coerceAtLeast(0)) }
    LazyColumn(modifier.fillMaxWidth(), liste) {
        items(zeilen.size) { i ->
            val (set, l) = zeilen[i]
            if (l == null) {
                T(set.name.uppercase(), 17.sp, Leise, FontWeight.SemiBold, Modifier.padding(top = if (i == 0) 0.dp else 14.dp, bottom = 4.dp))
            } else {
                val jetzt = i == dran
                val farbe = when { jetzt -> Grund; l.gespielt -> Blass; else -> Weiss }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 42.dp).clip(RoundedCornerShape(8.dp)).background(if (jetzt) Weiss else Color.Transparent)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    T(l.titel, 25.sp, farbe, if (jetzt) FontWeight.ExtraBold else FontWeight.SemiBold, Modifier.weight(1f))
                    if (l.id == bild.stand.danach?.id && !jetzt) {
                        Box(Modifier.clip(RoundedCornerShape(4.dp)).border(1.5.dp, Gelb, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 1.dp)) {
                            T("DANACH", 14.sp, Gelb)
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    T(Ansicht.tonart(l.tonart), 27.sp, if (jetzt) Grund else if (l.gespielt || l.tonart.isBlank()) Blass else Gelb, FontWeight.ExtraBold, Modifier.widthIn(min = 44.dp), mitte = true)
                }
            }
        }
    }
}

@Composable
private fun Balken(anteil: Float, farbe: Color, hoehe: Dp, spur: Color = Color(0xFF34373D)) {
    Box(Modifier.fillMaxWidth().height(hoehe).clip(RoundedCornerShape(50)).background(spur)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(anteil.coerceIn(0f, 1f)).background(farbe))
    }
}

/** Solange noch nie etwas ankam: was zu tun ist, in der richtigen Reihenfolge. */
@Composable
private fun Willkommen(bild: Verbindung.Bild, wlanOeffnen: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.Center) {
        T(if (bild.ohneWlan) "Hotspot einschalten" else "Sucht TrikTrak …", 46.sp, Weiss, FontWeight.ExtraBold, zeilen = 2)
        Spacer(Modifier.height(24.dp))
        Schritt("1", "Auf diesem Handy den Hotspot einschalten.", fertig = !bild.ohneWlan)
        Schritt("2", "Den Mudita mit diesem WLAN verbinden. Nur beim ersten Mal nötig.")
        Schritt("3", "Auf dem Mudita TrikTrak öffnen.")
        Spacer(Modifier.height(20.dp))
        T("Der Rest geht von selbst. Beide Geräte im selben WLAN geht auch.", 24.sp, Leise, FontWeight.SemiBold, zeilen = 3)
        if (bild.ohneWlan) {
            Spacer(Modifier.height(28.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Gelb).clickable { wlanOeffnen() }.padding(vertical = 16.dp),
                contentAlignment = Alignment.Center,
            ) { T("Einstellungen öffnen", 28.sp, Grund, FontWeight.ExtraBold) }
        }
    }
}

@Composable
private fun Schritt(nr: String, text: String, fertig: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        T(if (fertig) "✓" else nr, 28.sp, if (fertig) Gruen else Gelb, FontWeight.ExtraBold, Modifier.width(34.dp))
        T(text, 28.sp, if (fertig) Leise else Weiss, FontWeight.SemiBold, zeilen = 3)
    }
}
