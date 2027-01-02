package show.jangregersen.buehne.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import show.jangregersen.buehne.R

// ── Schrift und Farbe: nur Schwarz und Weiß ─────────────────────────────────

val Schwarz = Color.Black
val Weiss = Color.White
/** Für Songs, die im Gig schon eingeplant sind (Jans Wunsch 15.11.). */
val Grau = Color(0xFF8C8C8C)

val Schmal = FontFamily(
    Font(R.font.barlow_cond_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_cond_bold, FontWeight.Bold),
    Font(R.font.barlow_cond_extrabold, FontWeight.ExtraBold)
)
val Halbschmal = FontFamily(
    Font(R.font.barlow_semi_medium, FontWeight.Medium),
    Font(R.font.barlow_semi_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_semi_bold, FontWeight.Bold)
)

/**
 * Schriftstufe für die ganze App. 0 = Ausgangslage (Etiketten 11 sp), 1 = Feinschliff,
 * 2 = Kräftig, 3 = Bühnenschrift. Große Schrift ab 30 sp (Titel, Countdown) bleibt immer gleich,
 * damit nichts aus dem Rahmen läuft; angehoben wird der kleine und mittlere Bereich.
 */
object Schriftbild {
    // Jan ist kurzsichtig und hat "das Beste" gewählt (9.11.): Bühnenschrift ist Standard.
    var stufe by mutableIntStateOf(3)
    private val faktor = floatArrayOf(1f, 1f, 1.08f, 1.16f)
    private val minimum = floatArrayOf(0f, 14f, 16f, 17f)
    private val etikett = floatArrayOf(11f, 13f, 14.5f, 16f)
    private val sperrung = floatArrayOf(0.16f, 0.12f, 0.10f, 0.08f)
    fun groesse(g: TextUnit): TextUnit {
        val v = g.value
        if (v >= 30f) return g
        return maxOf(v * faktor[stufe], minimum[stufe]).coerceAtMost(maxOf(v, 30f)).sp
    }
    val etikettGroesse get() = etikett[stufe].sp
    val etikettSperrung get() = sperrung[stufe].em
}

fun titelStil(groesse: TextUnit, farbe: Color = Schwarz, gewicht: FontWeight = FontWeight.Bold): TextStyle {
    val g = Schriftbild.groesse(groesse)
    return TextStyle(fontFamily = Schmal, fontWeight = gewicht, fontSize = g, color = farbe, lineHeight = g * 1.05f)
}

fun textStil(groesse: TextUnit, farbe: Color = Schwarz, gewicht: FontWeight = FontWeight.SemiBold): TextStyle {
    val g = Schriftbild.groesse(groesse)
    return TextStyle(fontFamily = Halbschmal, fontWeight = gewicht, fontSize = g, color = farbe, lineHeight = g * 1.22f)
}

fun etikettStil(farbe: Color = Schwarz, groesse: TextUnit? = null) =
    TextStyle(fontFamily = Halbschmal, fontWeight = FontWeight.Bold, fontSize = groesse?.let { Schriftbild.groesse(it) } ?: Schriftbild.etikettGroesse, color = farbe, letterSpacing = Schriftbild.etikettSperrung)

@Composable
fun T(text: String, stil: TextStyle, modifier: Modifier = Modifier, zeilen: Int = Int.MAX_VALUE, mitte: Boolean = false, durchgestrichen: Boolean = false, ueberlauf: TextOverflow? = null) {
    BasicText(
        text = text,
        style = stil.copy(
            textAlign = if (mitte) TextAlign.Center else stil.textAlign,
            textDecoration = if (durchgestrichen) TextDecoration.LineThrough else null
        ),
        modifier = modifier,
        maxLines = zeilen,
        overflow = ueberlauf ?: if (zeilen == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis
    )
}

private const val ENGSTE = 0.79f
private fun TextStyle.eng(f: Float) = if (f < 1f) copy(textGeometricTransform = androidx.compose.ui.text.style.TextGeometricTransform(scaleX = f)) else this

/**
 * Ein Songtitel in einer Zeile, immer in derselben Schriftgröße [gross] (21.11., Jan: dass die
 * Schrift je nach Titellänge kleiner wird, ist "total doof"; die alte App hatte feste Größen).
 * Passt er nicht, rücken die Buchstaben zusammen, gleich hoch und bis zu 21 % schmaler (31.12., Jan: „Titel
 * möchte ich gerne möglichst vollständig haben“); so passen 65 seiner 66 Titel. Erst danach kürzt „…“.
 * [klein] gibt es nur noch aus Verträglichkeit.
 */
@Composable
fun PassenderTitel(text: String, stil: (TextUnit) -> TextStyle, gross: Int, @Suppress("UNUSED_PARAMETER") klein: Int = gross, modifier: Modifier = Modifier, durchgestrichen: Boolean = false) {
    val messer = rememberTextMeasurer()
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        val breite = constraints.maxWidth
        val basis = stil(gross.sp)
        val hoehe = with(androidx.compose.ui.platform.LocalDensity.current) { basis.lineHeight.toDp() }
        val enge = remember(text, breite, gross) {
            val voll = messer.measure(text, basis, maxLines = 1, softWrap = false).size.width
            var e = if (voll <= breite) 1f else (breite.toFloat() / voll).coerceIn(ENGSTE, 1f)
            // Die Breite wächst nicht ganz gleichmäßig mit, darum nachmessen statt nur rechnen.
            while (e < 1f && e > ENGSTE && messer.measure(text, basis.eng(e), maxLines = 1, softWrap = false).size.width > breite) e = (e - 0.01f).coerceAtLeast(ENGSTE)
            e
        }
        val s = basis.eng(enge)
        val passt = { t: String -> messer.measure(t, s, maxLines = 1, softWrap = false).size.width <= breite }
        val anzeige = remember(text, breite, gross) {
            if (passt(text)) text
            else {
                var n = text.length - 1
                while (n > 1 && !passt(text.take(n).trimEnd() + "…")) n--
                text.take(n).trimEnd() + "…"
            }
        }
        // Die Breite ist oben schon geprüft. Unterlängen (g, p, y) dürfen über die knappe
        // Zeilenhöhe hinausragen statt abgeschnitten zu werden (20.11., "Here I go again").
        Box(Modifier.height(hoehe), contentAlignment = Alignment.CenterStart) {
            T(anzeige, s, zeilen = 1, durchgestrichen = durchgestrichen, ueberlauf = TextOverflow.Visible)
        }
    }
}

@Composable
fun Etikett(text: String, modifier: Modifier = Modifier, farbe: Color = Schwarz) =
    T(text.uppercase(), etikettStil(farbe), modifier, zeilen = 1)

// ── Tippen ohne Wellen-Effekt; gedrückt = invertiert (E-Ink-Rückmeldung) ─────

@Composable
fun Modifier.tipp(aktiv: Boolean = true, onClick: () -> Unit): Modifier {
    val quelle = remember { MutableInteractionSource() }
    return this.clickable(interactionSource = quelle, indication = null, enabled = aktiv, onClick = onClick)
}

enum class Art { UMRISS, VOLL, GESTRICHELT, DUENN, OHNE }

@Composable
fun Knopf(
    modifier: Modifier = Modifier,
    art: Art = Art.UMRISS,
    hoehe: Dp = 56.dp,
    radius: Dp = 14.dp,
    aktiv: Boolean = true,
    beschreibung: String? = null,
    /** Luft links und rechts vom Inhalt. */
    rand: Dp = 10.dp,
    onClick: () -> Unit,
    inhalt: @Composable RowScope.(farbe: Color) -> Unit
) {
    val quelle = remember { MutableInteractionSource() }
    val gedrueckt by quelle.collectIsPressedAsState()
    val voll = (art == Art.VOLL) != gedrueckt
    val grund = if (voll) Schwarz else Weiss
    val vorne = if (voll) Weiss else Schwarz
    val form = RoundedCornerShape(radius)
    var m = modifier.height(hoehe).clip(form).background(grund)
    m = when (art) {
        Art.UMRISS, Art.VOLL -> m.border(2.5.dp, Schwarz, form)
        Art.DUENN -> m.border(1.5.dp, Schwarz, form)
        Art.GESTRICHELT -> m.gestrichelt(radius)
        Art.OHNE -> m
    }
    Row(
        modifier = m
            .clickable(interactionSource = quelle, indication = null, enabled = aktiv, onClickLabel = beschreibung, onClick = onClick)
            // Name für Symbol-Knöpfe: so findet werkzeug/testlauf.sh sie (und Vorlese-Hilfen auch).
            .then(if (beschreibung != null) Modifier.semantics { contentDescription = beschreibung } else Modifier)
            .padding(horizontal = rand),
        horizontalArrangement = Arrangement.spacedBy(if (rand < 10.dp) 5.dp else 8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) { inhalt(if (aktiv) vorne else vorne.copy(alpha = 0.35f)) }
}

@Composable
fun TextKnopf(text: String, modifier: Modifier = Modifier, art: Art = Art.UMRISS, hoehe: Dp = 56.dp, groesse: TextUnit = 17.sp, symbol: Sym? = null, aktiv: Boolean = true, radius: Dp = 14.dp, rand: Dp = 10.dp, onClick: () -> Unit) {
    Knopf(modifier, art, hoehe, radius, aktiv = aktiv, rand = rand, onClick = onClick) { f ->
        if (symbol != null) Symbol(symbol, f, 20.dp)
        T(text, textStil(groesse, f, FontWeight.Bold), zeilen = 1)
    }
}

@Composable
fun SymbolKnopf(sym: Sym, beschreibung: String, modifier: Modifier = Modifier, art: Art = Art.UMRISS, hoehe: Dp = 56.dp, groesse: Dp = 22.dp, aktiv: Boolean = true, onClick: () -> Unit) {
    Knopf(modifier, art, hoehe, aktiv = aktiv, beschreibung = beschreibung, onClick = onClick) { f -> Symbol(sym, f, groesse) }
}

fun Modifier.gestrichelt(radius: Dp, breite: Dp = 1.5.dp): Modifier = this.drawWithStrich(radius, breite)

private fun Modifier.drawWithStrich(radius: Dp, breite: Dp): Modifier = this.drawBehind {
    val w = breite.toPx()
    drawRoundRect(
        color = Schwarz,
        topLeft = Offset(w / 2, w / 2),
        size = Size(size.width - w, size.height - w),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius.toPx()),
        style = Stroke(width = w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
    )
}

@Composable
fun Linie(modifier: Modifier = Modifier, dicke: Dp = 1.dp) =
    Box(modifier.fillMaxWidth().height(dicke).background(Schwarz))

// ── Symbole (selbst gezeichnet, Strichstärke wie Mudita) ────────────────────

enum class Sym { PLAY, PAUSE, STOP, WEITER, LISTE, MIKRO, HAKEN, PLUS, MINUS, KREUZ, LINKS, RECHTS, HOCH, RUNTER, ORDNER, PUNKTE, ZEILEN, AUFNAHME, ZURUECK10,
    // 30.12. (Jan: „Statt danach würde auch ein Pfeil reichen … Nicht so vollgepackt“)
    PFEIL, UNDO, UHR, KAPO, FUSS, LAUTSPRECHER, KOPFHOERER, BLUETOOTH, STECKER,
    // 1.1.2027 (Jan: Filter „möglichst dezent … gerne auch mit Symbolen“): die Noten stehen für langsam, mittel, schnell.
    TRICHTER, PERSON, NOTE_LANGSAM, NOTE_MITTEL, NOTE_SCHNELL }

@Composable
fun Symbol(sym: Sym, farbe: Color, groesse: Dp = 22.dp) {
    Canvas(Modifier.size(groesse)) { zeichne(sym, farbe) }
}

private fun DrawScope.zeichne(sym: Sym, f: Color) {
    val w = size.width; val h = size.height
    val s = w * 0.12f
    val strich = Stroke(width = s, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun pfad(vararg p: Pair<Float, Float>, zu: Boolean = false, fuellen: Boolean = false) {
        val pa = Path().apply { moveTo(p[0].first * w, p[0].second * h); p.drop(1).forEach { lineTo(it.first * w, it.second * h) }; if (zu) close() }
        if (fuellen) drawPath(pa, f) else drawPath(pa, f, style = strich)
    }
    fun notenkopf(x: Float, y: Float) = rotate(-22f, Offset(x * w, y * h)) { drawOval(f, Offset((x - 0.18f) * w, (y - 0.13f) * h), Size(0.36f * w, 0.26f * h)) }
    fun strichAb(x1: Float, y1: Float, x2: Float, y2: Float, dick: Float) = drawLine(f, Offset(x1 * w, y1 * h), Offset(x2 * w, y2 * h), dick * w)
    when (sym) {
        Sym.PLAY -> pfad(0.2f to 0.1f, 0.88f to 0.5f, 0.2f to 0.9f, zu = true, fuellen = true)
        Sym.PAUSE -> { drawRect(f, Offset(0.15f * w, 0.08f * h), Size(0.25f * w, 0.84f * h)); drawRect(f, Offset(0.6f * w, 0.08f * h), Size(0.25f * w, 0.84f * h)) }
        Sym.STOP -> drawRoundRect(f, Offset(0.12f * w, 0.12f * h), Size(0.76f * w, 0.76f * h), androidx.compose.ui.geometry.CornerRadius(0.08f * w))
        Sym.WEITER -> { pfad(0.08f to 0.12f, 0.62f to 0.5f, 0.08f to 0.88f, zu = true, fuellen = true); drawRect(f, Offset(0.7f * w, 0.12f * h), Size(0.2f * w, 0.76f * h)) }
        Sym.LISTE -> {
            for (y in listOf(0.2f, 0.5f, 0.8f)) { drawCircle(f, 0.07f * w, Offset(0.1f * w, y * h)); pfad(0.32f to y, 0.92f to y) }
        }
        Sym.ZEILEN -> { pfad(0.1f to 0.2f, 0.9f to 0.2f); pfad(0.1f to 0.5f, 0.9f to 0.5f); pfad(0.1f to 0.8f, 0.6f to 0.8f) }
        Sym.MIKRO -> {
            drawRoundRect(f, Offset(0.32f * w, 0.05f * h), Size(0.36f * w, 0.52f * h), androidx.compose.ui.geometry.CornerRadius(0.18f * w), style = Stroke(s))
            drawArc(f, 0f, 180f, false, Offset(0.15f * w, 0.18f * h), Size(0.7f * w, 0.55f * h), style = strich)
            pfad(0.5f to 0.74f, 0.5f to 0.95f)
        }
        Sym.HAKEN -> pfad(0.12f to 0.52f, 0.4f to 0.8f, 0.9f to 0.2f)
        Sym.PLUS -> { pfad(0.5f to 0.1f, 0.5f to 0.9f); pfad(0.1f to 0.5f, 0.9f to 0.5f) }
        Sym.MINUS -> pfad(0.1f to 0.5f, 0.9f to 0.5f)
        Sym.KREUZ -> { pfad(0.15f to 0.15f, 0.85f to 0.85f); pfad(0.85f to 0.15f, 0.15f to 0.85f) }
        Sym.LINKS -> pfad(0.68f to 0.1f, 0.3f to 0.5f, 0.68f to 0.9f)
        Sym.RECHTS -> pfad(0.32f to 0.1f, 0.7f to 0.5f, 0.32f to 0.9f)
        Sym.HOCH -> pfad(0.1f to 0.7f, 0.5f to 0.3f, 0.9f to 0.7f)
        Sym.RUNTER -> pfad(0.1f to 0.3f, 0.5f to 0.7f, 0.9f to 0.3f)
        Sym.ORDNER -> pfad(0.08f to 0.25f, 0.4f to 0.25f, 0.5f to 0.35f, 0.92f to 0.35f, 0.92f to 0.82f, 0.08f to 0.82f, zu = true)
        Sym.PUNKTE -> for (x in listOf(0.18f, 0.5f, 0.82f)) drawCircle(f, 0.1f * w, Offset(x * w, 0.5f * h))
        Sym.AUFNAHME -> drawCircle(f, 0.4f * w, Offset(0.5f * w, 0.5f * h))
        Sym.PFEIL -> { pfad(0.08f to 0.5f, 0.9f to 0.5f); pfad(0.56f to 0.16f, 0.92f to 0.5f, 0.56f to 0.84f) }
        Sym.UNDO -> {
            pfad(0.36f to 0.1f, 0.1f to 0.34f, 0.36f to 0.58f); pfad(0.1f to 0.34f, 0.62f to 0.34f)
            drawArc(f, -90f, 180f, false, Offset(0.35f * w, 0.34f * h), Size(0.55f * w, 0.55f * h), style = strich)
            pfad(0.62f to 0.89f, 0.34f to 0.89f)
        }
        Sym.UHR -> { drawCircle(f, 0.42f * w, Offset(0.5f * w, 0.5f * h), style = strich); pfad(0.5f to 0.26f, 0.5f to 0.52f, 0.68f to 0.62f) }
        // Fußschalter: flacher Kasten mit drei Tastern.
        // Kapo (31.12., Jans Idee): der Balken quer über den Saiten, wie im Griffbild. Etwas Luft um den Balken,
        // sonst sieht es klein wie ein Gitter aus.
        Sym.KAPO -> {
            for (x in listOf(0.17f, 0.5f, 0.83f)) {
                drawLine(f, Offset(x * w, 0f), Offset(x * w, 0.13f * h), 0.1f * w)
                drawLine(f, Offset(x * w, 0.62f * h), Offset(x * w, h), 0.1f * w)
            }
            drawRoundRect(f, Offset(0f, 0.21f * h), Size(w, 0.33f * h), androidx.compose.ui.geometry.CornerRadius(0.14f * w))
        }
        Sym.FUSS -> {
            drawRoundRect(f, Offset(0.06f * w, 0.24f * h), Size(0.88f * w, 0.52f * h), androidx.compose.ui.geometry.CornerRadius(0.1f * w), style = Stroke(0.1f * w))
            for (x in listOf(0.28f, 0.5f, 0.72f)) drawCircle(f, 0.075f * w, Offset(x * w, 0.5f * h))
        }
        Sym.LAUTSPRECHER -> {
            pfad(0.06f to 0.36f, 0.26f to 0.36f, 0.5f to 0.12f, 0.5f to 0.88f, 0.26f to 0.64f, 0.06f to 0.64f, zu = true, fuellen = true)
            drawArc(f, -50f, 100f, false, Offset(0.42f * w, 0.32f * h), Size(0.3f * w, 0.36f * h), style = strich)
            drawArc(f, -50f, 100f, false, Offset(0.4f * w, 0.12f * h), Size(0.54f * w, 0.76f * h), style = strich)
        }
        Sym.KOPFHOERER -> {
            drawArc(f, 180f, 180f, false, Offset(0.13f * w, 0.12f * h), Size(0.74f * w, 0.84f * h), style = strich)
            drawRect(f, Offset(0.06f * w, 0.54f * h), Size(0.24f * w, 0.36f * h)); drawRect(f, Offset(0.7f * w, 0.54f * h), Size(0.24f * w, 0.36f * h))
        }
        Sym.BLUETOOTH -> pfad(0.24f to 0.28f, 0.76f to 0.72f, 0.5f to 0.94f, 0.5f to 0.06f, 0.76f to 0.28f, 0.24f to 0.72f)
        Sym.STECKER -> {
            drawRoundRect(f, Offset(0.2f * w, 0.36f * h), Size(0.6f * w, 0.36f * h), androidx.compose.ui.geometry.CornerRadius(0.1f * w))
            pfad(0.36f to 0.1f, 0.36f to 0.4f); pfad(0.64f to 0.1f, 0.64f to 0.4f); pfad(0.5f to 0.7f, 0.5f to 0.94f)
        }
        Sym.ZURUECK10 -> { pfad(0.55f to 0.15f, 0.2f to 0.5f, 0.55f to 0.85f); pfad(0.9f to 0.15f, 0.55f to 0.5f, 0.9f to 0.85f) }
        Sym.TRICHTER -> pfad(0.08f to 0.14f, 0.92f to 0.14f, 0.6f to 0.54f, 0.6f to 0.9f, 0.4f to 0.76f, 0.4f to 0.54f, zu = true)
        Sym.PERSON -> {
            drawCircle(f, 0.19f * w, Offset(0.5f * w, 0.27f * h), style = strich)
            drawPath(Path().apply {
                moveTo(0.12f * w, 0.92f * h); cubicTo(0.12f * w, 0.64f * h, 0.28f * w, 0.58f * h, 0.5f * w, 0.58f * h)
                cubicTo(0.72f * w, 0.58f * h, 0.88f * w, 0.64f * h, 0.88f * w, 0.92f * h)
            }, f, style = strich)
        }
        // Viertel, Achtel, Sechzehntel: je schneller, desto mehr Fähnchen.
        Sym.NOTE_LANGSAM -> { notenkopf(0.42f, 0.82f); strichAb(0.58f, 0.8f, 0.58f, 0.04f, 0.09f) }
        Sym.NOTE_MITTEL -> {
            notenkopf(0.34f, 0.82f); strichAb(0.5f, 0.8f, 0.5f, 0.04f, 0.09f)
            drawPath(Path().apply { moveTo(0.5f * w, 0.08f * h); cubicTo(0.54f * w, 0.3f * h, 0.78f * w, 0.3f * h, 0.75f * w, 0.56f * h) }, f, style = Stroke(0.09f * w, cap = StrokeCap.Round))
        }
        Sym.NOTE_SCHNELL -> {
            notenkopf(0.2f, 0.84f); notenkopf(0.74f, 0.76f)
            strichAb(0.36f, 0.82f, 0.36f, 0.1f, 0.09f); strichAb(0.9f, 0.74f, 0.9f, 0.04f, 0.09f)
            strichAb(0.32f, 0.16f, 0.94f, 0.08f, 0.13f); strichAb(0.36f, 0.4f, 0.9f, 0.33f, 0.13f)
        }
    }
}

// ── Kästchen-Fortschritt ─────────────────────────────────────────────────────

@Composable
fun Kaestchen(anzahl: Int, voll: Int, farbe: Color, modifier: Modifier = Modifier, hoehe: Dp = 6.dp) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(anzahl) { i ->
            val m = Modifier.weight(1f).height(hoehe)
            Box(if (i < voll) m.background(farbe) else m.border(1.5.dp, farbe))
        }
    }
}

// ── Kopfband und Blätterleiste ───────────────────────────────────────────────

@Composable
fun KopfBand(ober: String, titel: String, rechts: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().background(Schwarz).padding(start = 18.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Etikett(ober, farbe = Weiss)
            T(titel, titelStil(26.sp, Weiss), zeilen = 1)
        }
        if (rechts != null) rechts()
    }
}

/** Immer oben links im schwarzen Kopf, immer gleich: „‹“ und [wohin] er führt (2.1.2027). Gedrückt = invertiert. */
@Composable
fun ZurueckKnopf(wohin: String, onClick: () -> Unit) {
    val quelle = remember { MutableInteractionSource() }
    val gedrueckt by quelle.collectIsPressedAsState()
    val form = RoundedCornerShape(12.dp)
    val f = if (gedrueckt) Schwarz else Weiss
    Row(
        Modifier.height(40.dp).clip(form).background(if (gedrueckt) Weiss else Schwarz).border(2.5.dp, Weiss, form)
            .clickable(interactionSource = quelle, indication = null, onClickLabel = "Zurück", onClick = onClick)
            .semantics { contentDescription = "Zurück: $wohin" }.padding(start = 11.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Symbol(Sym.LINKS, f, 16.dp)
        T(wohin, titelStil(23.sp, f), zeilen = 1)
    }
}

/** „•••“ oben rechts im schwarzen Kopf: das Menü zu dem, was auf der Seite steht. */
@Composable
fun PunkteImBand(beschreibung: String, onClick: () -> Unit) {
    Box(Modifier.width(50.dp).height(40.dp).tipp(onClick = onClick).semantics { contentDescription = beschreibung }, contentAlignment = Alignment.Center) { Symbol(Sym.PUNKTE, Weiss, 24.dp) }
}

@Composable
fun WeisserKnopfImBand(text: String, symbol: Sym? = null, onClick: () -> Unit) {
    Row(
        Modifier.height(44.dp).clip(RoundedCornerShape(10.dp)).background(Weiss).border(2.5.dp, Schwarz, RoundedCornerShape(10.dp)).tipp(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        if (symbol != null) Symbol(symbol, Schwarz, 18.dp)
        T(text, textStil(16.sp, Schwarz, FontWeight.Bold), zeilen = 1)
    }
}

@Composable
fun Blaetterleiste(seite: Int, seiten: Int, zurueck: () -> Unit, vor: () -> Unit, mitteText: String? = null, mitteKlein: String? = null, onMitte: (() -> Unit)? = null) {
    // Nur eine Seite: Hier gibt es nichts zu blättern (2.1.2027, vorher „Seite 1 von 1“ mit zwei toten Knöpfen).
    if (seiten <= 1 && mitteText == null) return
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SymbolKnopf(Sym.LINKS, "Vorige Seite", Modifier.width(64.dp), aktiv = seite > 0, onClick = zurueck)
        val mitte = Modifier.weight(1f).height(56.dp)
        Column(
            (if (onMitte != null) mitte.clip(RoundedCornerShape(14.dp)).gestrichelt(14.dp).tipp(onClick = onMitte) else mitte),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            T(mitteText ?: "Seite ${seite + 1} von ${maxOf(1, seiten)}", textStil(17.sp, gewicht = FontWeight.Bold), zeilen = 1)
            if (mitteKlein != null) T(mitteKlein, textStil(12.sp), zeilen = 1)
            else if (seiten > 1) {
                if (seiten <= 8) Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(seiten) { i ->
                        val m = Modifier.width(18.dp).height(5.dp).clip(RoundedCornerShape(3.dp))
                        Box(if (i == seite) m.background(Schwarz) else m.border(1.5.dp, Schwarz, RoundedCornerShape(3.dp)))
                    }
                }
            }
        }
        SymbolKnopf(Sym.RECHTS, "Nächste Seite", Modifier.width(64.dp), art = Art.VOLL, aktiv = seite < seiten - 1, onClick = vor)
    }
}

@Composable
fun Abstand(h: Dp) = Spacer(Modifier.height(h))

@Composable
fun Segmente(optionen: List<String>, gewaehlt: Int, modifier: Modifier = Modifier, hoehe: Dp = 44.dp, groesse: TextUnit = 16.sp, breitNachText: Boolean = false, onWahl: (Int) -> Unit) {
    val form = RoundedCornerShape(12.dp)
    Row(modifier.fillMaxWidth().height(hoehe).clip(form).border(2.5.dp, Schwarz, form)) {
        optionen.forEachIndexed { i, o ->
            val an = i == gewaehlt
            if (i > 0) Box(Modifier.width(2.dp).height(hoehe).background(Schwarz))
            // Wörter („alle“, „ohne“) bekommen mehr Breite als einzelne Ziffern (18.12.: „o…“ im Kapo-Filter).
            Box(Modifier.weight(if (breitNachText) maxOf(1f, o.length * 0.45f) else 1f).height(hoehe).background(if (an) Schwarz else Weiss).tipp { onWahl(i) }, contentAlignment = Alignment.Center) {
                T(o, textStil(groesse, if (an) Weiss else Schwarz, FontWeight.Bold), zeilen = 1)
            }
        }
    }
}

fun zeit(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

fun minuten(ms: Long): String {
    val min = ((ms + 30_000) / 60_000).toInt()
    return if (min >= 60) "%d:%02d h".format(min / 60, min % 60) else "$min min"
}

/** Ein Knopf in der [AktionsLeiste]. */
class Aktion(val text: String, val symbol: Sym? = null, val voll: Boolean = false, val onClick: () -> Unit)

/** Höhe der [AktionsLeiste] inklusive Seitenzeile, für SeitenListe(fussHoehe = …). */
val AKTIONSLEISTE_HOEHE = 100.dp

/**
 * Feste Bedienzone unten: außen immer die Blätterpfeile (gleicher Platz auf jeder Seite),
 * dazwischen die wichtigsten Aktionen der Seite. Darüber eine schmale Seitenanzeige.
 */
@Composable
fun AktionsLeiste(seite: Int, seiten: Int, zurueck: () -> Unit, vor: () -> Unit, aktionen: List<Aktion>) {
    Column(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth().height(22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (seiten > 1) {
                T("Seite ${seite + 1} von $seiten", textStil(13.sp, gewicht = FontWeight.Bold), zeilen = 1)
            }
        }
        Abstand(4.dp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SymbolKnopf(Sym.LINKS, "Vorige Seite", Modifier.width(54.dp), aktiv = seite > 0, onClick = zurueck)
            aktionen.forEach { a ->
                TextKnopf(a.text, Modifier.weight(1f), if (a.voll) Art.VOLL else Art.UMRISS, hoehe = 56.dp, groesse = 17.sp, symbol = a.symbol, onClick = a.onClick)
            }
            SymbolKnopf(Sym.RECHTS, "Nächste Seite", Modifier.width(54.dp), aktiv = seite < seiten - 1, onClick = vor)
        }
    }
}

/**
 * Zeilenhöhe so knapp wie die Schrift selbst (20.11., kompakte Listen); die Schriftgröße bleibt.
 * Die Buchstaben stehen mittig in der Zeile, damit sie in Schildchen nicht unten anstoßen.
 */
fun TextStyle.knapp(f: Float = 1.02f) = copy(
    lineHeight = fontSize * f,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
)
