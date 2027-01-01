package show.jangregersen.buehne.ui

import android.os.SystemClock
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import show.jangregersen.buehne.App
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.haeltAn
import show.jangregersen.buehne.daten.pauseStufe

// ── Eine Zeile für einen Song, überall dieselbe (1.1.2027) ───────────────────
//
// Jan nach Silvester: „songs müssen während des spielens leicht hinzugefügt werden können und entfernt genauso
// einfach“. Deshalb gilt in der Setliste, im Archiv und bei „Songs dazu“ dasselbe: Der Titel ist der eine Knopf
// (kommt als Nächstes), das Zeichen rechts der andere („−“ = raus aus dem Set, „+“ = ins Set). Kein Wischen, keine
// Rückfrage. Keine Nummern mehr davor, der Platz gehört dem Titel.

enum class ZeilenArt {
    OFFEN,
    /** Ist gerade dran: schwarz. */
    JETZT,
    /** Von Jan gewählt, kommt als Nächstes: dicker Rahmen und Pfeil. */
    DANACH,
    /** Grau, rechts der Haken. */
    GESPIELT,
    /** Nur beim Bauen eines Sets: Der Song steht schon in einem anderen Set dieses Gigs. Grau, ohne Zeichen. */
    VERGEBEN
}

/** Der Knopf rechts an der Zeile. */
enum class Zeichen { DAZU, RAUS }

/** So breit ist die Fläche für das Zeichen rechts, über die ganze Zeilenhöhe. Alles links davon gehört dem Titel. */
private val ZEICHEN_BREITE = 66.dp

/** Nach einem Tipp auf „+“ oder „−“ zählt der nächste erst dann: Das E-Ink zeigt den ersten mit Verzögerung, und ein ungeduldiger zweiter nähme ihn gleich wieder zurück. */
private const val ZEICHEN_SPERRE_MS = 1000L

/** „Kapo 2 · G · 3:36“; ohne Kapo steht es ausdrücklich da. [kurz] = hinter dem Künstler, da wäre sonst die Länge abgeschnitten. */
fun metaZeile(s: Song, kurz: Boolean = false) = listOf(
    if (s.kapo > 0) "Kapo ${s.kapo}" else if (kurz) "" else "ohne Kapo",
    if (kurz) "" else s.tonart.trim(),
    if (s.dauerMs > 0) zeit(s.dauerMs) else ""
).filter { it.isNotBlank() }.joinToString(" · ")

/**
 * [vorne] steht vor Kapo und Tonart: in welchem Set der Song steht, oder sein Künstler. [pauseGilt] = die Pause danach
 * zeigen; false: Die Automatik des Sets ist aus, sie wirkt nicht und ist grau. [mitText] = Songs mit Liedtext tragen
 * das Textzeichen. [raus] = eben herausgenommen: durchgestrichen an seinem Platz, bis der nächste Song startet. Dann
 * holt die ganze Zeile ihn zurück, man muss das „+“ nicht treffen. Fehlt die Musikdatei, steht das statt Kapo und
 * Tonart da. [imArchiv]: Dort ist das „−“ schwarz gefüllt, so
 * sieht man sofort, welche Songs schon im Set sind. [onPause] = Tipp auf die Pause, null = nur zum Ansehen.
 * [onTipp] null = die ganze Zeile tut, was ihr Zeichen tut.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongZeile(
    s: Song,
    art: ZeilenArt,
    hoehe: Dp,
    titelSp: Int,
    vorne: String = "",
    pauseGilt: Boolean? = null,
    mitText: Boolean = false,
    raus: Boolean = false,
    zeichen: Zeichen?,
    imArchiv: Boolean = false,
    onZeichen: () -> Unit,
    onLang: () -> Unit,
    onPause: (() -> Unit)? = null,
    onTipp: (() -> Unit)?
) {
    val zuletzt = remember { longArrayOf(0L) }
    val zeichenTipp = {
        val um = SystemClock.elapsedRealtime()
        if (um - zuletzt[0] > ZEICHEN_SPERRE_MS) { zuletzt[0] = um; onZeichen() }
    }
    val fehlend by App.buehne.fehlend.collectAsState()
    val fehlt = s.id in fehlend && !raus
    val jetzt = art == ZeilenArt.JETZT
    val danach = art == ZeilenArt.DANACH
    val farbe = when (art) { ZeilenArt.JETZT -> Weiss; ZeilenArt.GESPIELT, ZeilenArt.VERGEBEN -> Grau; else -> Schwarz }
    val form = RoundedCornerShape(12.dp)
    val metaSp = if (titelSp >= 26) 17.sp else 15.sp
    val wort = when { raus -> "Herausgenommen"; jetzt -> "Jetzt dran"; danach -> "Danach dran"; art == ZeilenArt.GESPIELT -> "Gespielt"; else -> null }
    Box(Modifier.fillMaxWidth().height(hoehe)) {
        Row(
            Modifier.fillMaxSize().padding(start = 6.dp, end = 10.dp, top = 1.dp, bottom = 1.dp)
                .then(when { jetzt -> Modifier.clip(form).background(Schwarz); danach -> Modifier.clip(form).border(3.dp, Schwarz, form); else -> Modifier })
                .combinedClickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = if (raus || onTipp == null) zeichenTipp else onTipp, onLongClick = onLang)
                .then(if (wort != null) Modifier.semantics { contentDescription = wort } else Modifier),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(start = 10.dp).offset(y = (-1).dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                PassenderTitel(s.titel, { titelStil(it, farbe).knapp() }, titelSp, durchgestrichen = raus)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (danach) DanachPfeil(farbe, 17.dp)
                    // 27.11.: Hat der Song, der jetzt dran ist, eine Notiz, steht sie hier; Kapo und Tonart davor nur kurz.
                    val notizHier = jetzt && !raus && !fehlt && s.notiz.isNotBlank()
                    if (notizHier) KapoKurz(s, farbe, 18)
                    T(when { raus -> "Ist raus · Tipp holt ihn zurück"; fehlt -> "Musikdatei fehlt"; notizHier -> s.notiz; vorne.isNotBlank() -> "$vorne · ${metaZeile(s, kurz = vorne == s.interpret)}"; else -> metaZeile(s) },
                        textStil(metaSp, farbe, if (notizHier || raus || fehlt) FontWeight.Bold else FontWeight.SemiBold), Modifier.weight(1f, fill = false), zeilen = 1)
                    if (art != ZeilenArt.GESPIELT && !raus && !fehlt) {
                        if (mitText && s.lyrics.isNotBlank()) Box(Modifier.semantics { contentDescription = "mit Text" }) { Symbol(Sym.ZEILEN, farbe, 14.dp) }
                        if (pauseGilt != null) {
                            if (s.ansageVorher.isNotBlank() || s.ansageNachher.isNotBlank()) Symbol(Sym.MIKRO, farbe, 15.dp)
                            PausenAnzeige(s, if (pauseGilt) farbe else Grau, onPause, onLang)
                        }
                    }
                }
            }
            when {
                zeichen != null -> ZeichenKnopf(zeichen, s, aufSchwarz = jetzt, voll = imArchiv && zeichen == Zeichen.RAUS, zeichenTipp)
                art == ZeilenArt.GESPIELT -> Box(Modifier.width(ZEICHEN_BREITE), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(28.dp).border(2.dp, Grau, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) { Symbol(Sym.HAKEN, Grau, 14.dp) }
                }
                else -> Box(Modifier.width(ZEICHEN_BREITE))
            }
        }
        if (!jetzt && !danach) Linie(Modifier.align(Alignment.BottomCenter).padding(horizontal = 10.dp))
    }
}

/**
 * Die Pause nach dem Song. Ein Tipp darauf schaltet auf die nächste Stufe (1.1.2027, Jan: „das wäre cool, wenn ich auf
 * die 30 Sekunden drücken könnte“). Sie sieht dabei aus wie zuvor. Die Tippfläche ist größer als das Zeichen, endet
 * aber auf halber Höhe der Zeile: Darüber steht der Titel, und der wählt den Song. Nach dem Gig am 4.12. waren zehn
 * Pausen verstellt, vermutlich durch Tipps, die den Song meinten. Lang drücken öffnet auch hier die Einstellungen.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PausenAnzeige(s: Song, farbe: Color, onTipp: (() -> Unit)?, onLang: () -> Unit) {
    val sonst = LocalViewConfiguration.current
    // Android macht kleine Tippflächen von selbst 48 dp groß. Die reichte hier bis in den Titel hinein.
    val genau = remember(sonst) { object : ViewConfiguration by sonst { override val minimumTouchTargetSize = DpSize.Zero } }
    CompositionLocalProvider(LocalViewConfiguration provides genau) {
        Row(
            (if (onTipp == null) Modifier else Modifier.ueberstehend(PAUSE_RAND)
                .combinedClickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTipp, onLongClick = onLang)
                .padding(PAUSE_RAND))
                .semantics { contentDescription = "Pause nach ${s.titel}" },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Symbol(if (s.haeltAn) Sym.STOP else Sym.PAUSE, farbe, 11.dp)
            T(stufeText(s.pauseStufe), textStil(15.sp, farbe, FontWeight.Bold), zeilen = 1)
        }
    }
}

/** So weit reicht die Tippfläche der Pause über das Zeichen hinaus: nach oben bis zur Mitte der Zeile, nach unten bis zu ihrem Rand. */
private val PAUSE_RAND = PaddingValues(start = 10.dp, top = 7.dp, end = 22.dp, bottom = 6.dp)

/** Was hier drin liegt, darf um [rand] überstehen, ohne Platz zu brauchen: Größer wird nur die Tippfläche, zu sehen ist davon nichts. */
private fun Modifier.ueberstehend(rand: PaddingValues) = layout { inhalt, grenzen ->
    val links = rand.calculateLeftPadding(layoutDirection).roundToPx()
    val oben = rand.calculateTopPadding().roundToPx()
    val breit = links + rand.calculateRightPadding(layoutDirection).roundToPx()
    val hoch = oben + rand.calculateBottomPadding().roundToPx()
    val p = inhalt.measure(grenzen.offset(breit, hoch))
    layout((p.width - breit).coerceAtLeast(0), (p.height - hoch).coerceAtLeast(0)) { p.place(-links, -oben) }
}

@Composable
private fun ZeichenKnopf(zeichen: Zeichen, s: Song, aufSchwarz: Boolean, voll: Boolean, onClick: () -> Unit) {
    val quelle = remember { MutableInteractionSource() }
    val gedrueckt by quelle.collectIsPressedAsState()
    val umgekehrt = voll != gedrueckt
    val vorne = if (aufSchwarz) Weiss else Schwarz
    val grund = if (aufSchwarz) Schwarz else Weiss
    val form = RoundedCornerShape(12.dp)
    val dazu = zeichen == Zeichen.DAZU
    Box(
        Modifier.width(ZEICHEN_BREITE).fillMaxHeight().clickable(interactionSource = quelle, indication = null, onClick = onClick)
            .semantics { contentDescription = if (dazu) "Dazu: ${s.titel}" else "Raus: ${s.titel}" },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(46.dp).clip(form).background(if (umgekehrt) vorne else grund).border(2.5.dp, vorne, form), contentAlignment = Alignment.Center) {
            Symbol(if (dazu) Sym.PLUS else Sym.MINUS, if (umgekehrt) grund else vorne, 20.dp)
        }
    }
}
