package show.jangregersen.buehne.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onInterceptKeyBeforeSoftKeyboard
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import show.jangregersen.buehne.App
import show.jangregersen.buehne.fuss.Taste
import show.jangregersen.buehne.fuss.Tat

// ── Navigation ───────────────────────────────────────────────────────────────

sealed class Seite {
    /** Zuletzt gelöschte Gigs, Sets und Songs, zum Zurückholen (1.1.2027). */
    data object Geloescht : Seite()
    /**
     * „Songs dazu“: das Archiv vom Hauptbildschirm, nur füllen „+“ und „−“ hier dieses Set (2.1.2027, vorher eine eigene
     * Archiv-Seite mit anderen Regeln). Die Filterzeile steht gleich offen. Buchstabe und Filter (beides in [blick])
     * gehören zu dieser Seite und sind weg, sobald Jan sie verlässt.
     */
    class Archiv(val zielSetId: Long) : Seite() {
        val blick = ArchivBlick(feld = false).apply { filterZeile = true }
    }
    /** Set vorbereiten: Reihenfolge, Songs dazu, Einstellungen je Song (getrennt von der Bühne, 15.11.). */
    data class SetBearbeiten(val setId: Long) : Seite()
    data class Umstellen(val setId: Long) : Seite()
    /** Einen Gig ändern. Gewählt wird in der Übersicht auf dem Hauptbildschirm. */
    data class GigSets(val gigId: Long) : Seite()
    /** Der Hauptbildschirm, Jans „Anfang“: Liegt immer ganz unten im Stapel. */
    data object Setliste : Seite()
    data object Buehne : Seite()
    data class SongKarte(val setId: Long, val songId: Long) : Seite()
    /** [setId]: aus einem Set geöffnet, dann blättern die Pfeile in der Setliste, sonst im Archiv A–Z. */
    data class Editor(val songId: Long, val reiter: Int = 0, val setId: Long? = null) : Seite()
    data class Einmessen(val songId: Long, val abMs: Long = 0, val vonVorn: Boolean = false) : Seite()
    data class Mixer(val songId: Long) : Seite()
    data class TexteHolen(val ids: List<Long>, val einzeln: Boolean = false) : Seite()
    data class Pruefen(val songId: Long) : Seite()
    data class ProbeBuehne(val songId: Long) : Seite()
    /** Fußschalter: was tut jeder Taster (30.12.). */
    data object Fuss : Seite()
    data class FussWahl(val taste: Taste) : Seite()
    /** [sofort] gilt bei jedem Buchstaben: Was Jan zu einem Song tippt, bleibt auch dann, wenn er mit der Zurück-Taste geht. Namen und neue Gigs brauchen [ok]. */
    class Eingabe(val titel: String, val start: String, val zahl: Boolean = false, val hinweis: String = "", val sofort: (String) -> Unit = {}, val ok: (String) -> Unit) : Seite()
    class Frage(val titel: String, val text: String, val ja: String, val aktion: () -> Unit) : Seite()
    class Menue(val titel: String, val punkte: List<Pair<String, () -> Unit>>) : Seite()
}

/** Was ein Druck auf die Zurück-Taste tut. */
enum class Druck { ZUM_ANFANG, UEBERSICHT_ZU, TAFEL_ZU, ZUM_TEXT, UEBERSICHT_AUF }

/**
 * Die eine Regel für die Zurück-Taste am Gerät (2.1.2027, Jan: „wenn ich jetzt zum Anfang gehen will, dann muss ich ja mehrere
 * Male klicken“): Ein Druck führt von jeder Seite zur Setliste. Auf der Setliste wechselt sie hin und her, solange ein Song
 * mit Text dran ist zum [text], sonst zur Übersicht. Bis Fassung 40 tat sie dort nichts.
 */
fun druck(aufSetliste: Boolean, uebersicht: Boolean, archiv: Boolean, tafel: Boolean, text: Boolean): Druck = when {
    !aufSetliste -> Druck.ZUM_ANFANG
    uebersicht -> Druck.UEBERSICHT_ZU
    archiv -> Druck.ZUM_ANFANG
    tafel -> Druck.TAFEL_ZU
    text -> Druck.ZUM_TEXT
    else -> Druck.UEBERSICHT_AUF
}

/** So lange nach einem Druck zählt der nächste nicht: Das E-Ink zeigt die neue Seite erst kurz danach, und ein ungeduldiger zweiter Druck ginge schon wieder weiter. */
const val TASTE_EINMAL_MS = 700L

class Navi {
    val stapel = mutableStateListOf<Seite>(Seite.Setliste)
    val oben: Seite get() = stapel.last()
    fun zu(s: Seite) { Tippsperre.setzen(); stapel.add(s) }
    fun ersetzen(s: Seite) { Tippsperre.setzen(); stapel[stapel.size - 1] = s }
    fun zurueck(): Boolean { if (stapel.size <= 1) return false; Tippsperre.setzen(); stapel.removeAt(stapel.size - 1); return true }

    private var gedruecktUm = -TASTE_EINMAL_MS

    /** Die Zurück-Taste am Gerät, [um] = wann gedrückt. Was sie tut, steht in [druck]. */
    fun taste(um: Long = SystemClock.uptimeMillis()) {
        if (um - gedruecktUm < TASTE_EINMAL_MS) return
        gedruecktUm = um
        Tippsperre.setzen()
        val a = HauptZustand.ansicht()
        // Spielt Jan frei, ist das Archiv selbst der Anfang: Bei den Buchstaben geht es weiter zum Text oder zur Übersicht.
        val archiv = a.archiv && !(a.nurArchiv && HauptZustand.archiv.feld)
        when (druck(oben == Seite.Setliste, HauptZustand.uebersicht, archiv, tafel = a.tafel != null && a.tafelSet != null, App.buehne.textDran())) {
            Druck.ZUM_ANFANG -> zumAnfang()
            Druck.UEBERSICHT_ZU -> HauptZustand.uebersicht = false
            Druck.TAFEL_ZU -> HauptZustand.zurListe()
            Druck.ZUM_TEXT -> zurBuehne()
            Druck.UEBERSICHT_AUF -> HauptZustand.uebersichtAuf()
        }
    }

    /** Wohin „‹“ oben links führt: der Name der Seite darunter. */
    val darunter: String get() = when (stapel.getOrNull(stapel.size - 2)) {
        null, Seite.Setliste -> HauptZustand.name()
        Seite.Buehne -> "Text"
        Seite.Geloescht -> "Gelöscht"
        Seite.Fuss, is Seite.FussWahl -> "Fußschalter"
        is Seite.Archiv -> "Archiv"
        is Seite.SetBearbeiten, is Seite.Editor -> "Bearbeiten"
        is Seite.Umstellen -> "Umstellen"
        is Seite.GigSets -> "Gig"
        is Seite.SongKarte -> "Song"
        else -> "Zurück"
    }

    /**
     * Pfeile auf den Einstellungsseiten: Alle Song-Seiten im Stapel zeigen danach den Nachbar-Song.
     * So führt Zurück zur Auswahlseite des Songs, den man gerade sieht, nicht des ersten.
     */
    fun songWechseln(alt: Long, neu: Long) {
        for (i in stapel.indices) {
            val s = stapel[i]
            val n = when {
                s is Seite.SongKarte && s.songId == alt -> s.copy(songId = neu)
                s is Seite.Editor && s.songId == alt -> s.copy(songId = neu)
                else -> s
            }
            if (n !== s) stapel[i] = n
        }
    }

    // Ganz unten im Stapel liegt immer der Hauptbildschirm (2.1.2027). Der Text und alle Nebenseiten (Gig, Song, Mixer …)
    // liegen darüber und führen mit dem Knopf oben links zu der Seite, von der sie geöffnet wurden.

    /** Zur Setliste, wie Jan sie kennt: Übersicht zu, Archiv zu. */
    fun zumAnfang() { HauptZustand.zumAnfang(); zurSetliste() }
    /** Vom Text zurück zum Hauptbildschirm, immer zur Liste: dort steht, was als Nächstes kommt. */
    fun vomText() = zumAnfang()
    fun zurBuehne() { HauptZustand.uebersicht = false; wegSetzen(listOf(Seite.Setliste, Seite.Buehne)) }
    fun zurSetliste() = wegSetzen(listOf(Seite.Setliste))
    /** Aus einem Menü heraus: Die neue Seite tritt an seine Stelle, zurück geht es zur Seite davor. */
    fun statt(s: Seite) = if (oben is Seite.Menue) ersetzen(s) else zu(s)

    private fun wegSetzen(weg: List<Seite>) {
        if (stapel.toList() == weg) return
        Tippsperre.setzen()
        // Erst ergänzen, dann kürzen: der Stapel ist nie leer, auch nicht für einen Augenblick.
        stapel.addAll(weg)
        repeat(stapel.size - weg.size) { stapel.removeAt(0) }
    }
}

/**
 * Hat sich die Seite gerade unter dem Finger geändert, zählt der nächste Tipp für einen Moment nicht (1.1.2027): Er galt
 * noch dem, was vorher da stand, und das E-Ink zeigt die neue Seite erst kurz danach. Sonst wählt ein Doppeltipp auf
 * einen Buchstaben gleich einen Song, und geht ein Song zu Ende, trifft der Finger eine Zeile, die Jan nie sah.
 *
 * Play, Stopp und „Jetzt“ gehen immer: Sie liegen auf Hauptbildschirm und Textseite an derselben Stelle.
 */
object Tippsperre {
    private var bis = 0L
    fun setzen(ms: Long = 700) { bis = maxOf(bis, SystemClock.uptimeMillis() + ms) }
    /** [um] = wann der Finger aufsetzte. So gilt die Sperre auch, wenn die neue Seite erst noch gezeichnet werden musste. */
    fun gilt(um: Long) = um < bis
}

/** Lautstärketasten: die gerade sichtbare Seite meldet sich hier an (true = vor/runter). */
object Tasten {
    var handler: ((vor: Boolean) -> Boolean)? = null
}

@Composable
fun Lautstaerketasten(handler: (vor: Boolean) -> Unit) {
    DisposableEffect(handler) {
        val h: (Boolean) -> Boolean = { handler(it); true }
        Tasten.handler = h
        onDispose { if (Tasten.handler === h) Tasten.handler = null }
    }
}

// ── Fußschalter (30.12.) ─────────────────────────────────────────────────────

/** Seiten mit eigener Belegung (Einmessen) melden sich hier an. */
object Fuss {
    var handler: ((Taste) -> Unit)? = null
}

@Composable
fun Fusstasten(handler: (Taste) -> Unit) {
    DisposableEffect(handler) {
        Fuss.handler = handler
        onDispose { if (Fuss.handler === handler) Fuss.handler = null }
    }
}

/**
 * Ein Tritt tut, was Jan für den Taster gewählt hat ([show.jangregersen.buehne.fuss.Belegung]). Play, Stopp
 * und Blättern tun genau das, was der Knopf auf dem Bildschirm bzw. die Lautstärketaste tut.
 */
fun fussTritt(navi: Navi, t: Taste) {
    val b = App.buehne
    b.beruehrt()
    Fuss.handler?.let { it(t); return }
    when (val tat = App.belegung.tat(t)) {
        Tat.PLAY -> b.playTipp()
        // Wie auf dem Bildschirm: Ohne angefangenen Song ist Stopp ausgegraut und tut nichts.
        Tat.STOPP -> if ((b.angespielt() || b.zustand.value.pause != null || b.zustand.value.probe) && b.stoppTipp() && navi.oben == Seite.Buehne) navi.vomText()
        Tat.ZURUECK -> Tasten.handler?.invoke(false)
        Tat.VOR -> Tasten.handler?.invoke(true)
        Tat.BAND -> b.bandSchalten()
        Tat.SCHLEIFE, Tat.NOCHMAL, Tat.REFRAIN, Tat.SCHLUSS -> b.eingreifen(tat)
        Tat.VON_VORN -> b.vonVorn()
        Tat.WARTEN -> b.pauseHaltenUmschalten()
        Tat.NICHTS -> {}
    }
}

// ── Wurzel ───────────────────────────────────────────────────────────────────

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Wurzel(navi: Navi, beenden: () -> Unit) {
    // TrikTrak geht mit Zurück nie aus Versehen zu (B18). Verlassen geht über die Home-Taste.
    BackHandler { navi.taste() }
    // Ist die Tastatur offen, bekäme sie den Druck zuerst und klappte nur zu. Hier kommt er vorher an, auf jeder Seite
    // (2.1.2027, Jan: „das tastaturproblem mit den zwei Klicks“). Nur zuklappen geht mit dem Haken auf der Tastatur.
    Box(Modifier.fillMaxSize().background(Weiss).onInterceptKeyBeforeSoftKeyboard { e ->
        if (e.key == Key.Back && e.type == KeyEventType.KeyUp && !e.nativeKeyEvent.isCanceled) navi.taste()
        e.key == Key.Back
    // Platz für die Tastatur: Der Mudita (Android 12) verkleinert die Seite selbst, ab Android 15 muss die App es tun.
    }.imePadding().pointerInput(Unit) {
        awaitEachGesture {
            val runter = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!Tippsperre.gilt(runter.uptimeMillis)) return@awaitEachGesture
            val spielen = (navi.oben == Seite.Setliste || navi.oben == Seite.Buehne || navi.oben is Seite.Archiv) &&
                runter.position.y > size.height - 62.dp.toPx() && runter.position.x > 88.dp.toPx()
            if (spielen) return@awaitEachGesture
            runter.consume()
            do { val ev = awaitPointerEvent(PointerEventPass.Initial); ev.changes.forEach { it.consume() } } while (ev.changes.any { it.pressed })
        }
    }) {
        when (val s = navi.oben) {
            Seite.Geloescht -> GeloeschtSeite(navi)
            is Seite.Archiv -> SongsDazuSeite(navi, s)
            is Seite.GigSets -> GigSetsSeite(navi, s.gigId)
            Seite.Setliste -> HauptSeite(navi)
            Seite.Buehne -> BuehneSeite(navi)
            is Seite.SongKarte -> SongKarteSeite(navi, s.setId, s.songId)
            is Seite.SetBearbeiten -> SetBearbeitenSeite(navi, s.setId)
            is Seite.Umstellen -> UmstellenSeite(navi, s.setId)
            is Seite.Editor -> EditorSeite(navi, s.songId, s.reiter, s.setId)
            is Seite.Einmessen -> EinmessenSeite(navi, s.songId, s.abMs, s.vonVorn)
            is Seite.Mixer -> MixerSeite(navi, s.songId)
            is Seite.TexteHolen -> TexteHolenSeite(navi, s.ids, s.einzeln)
            is Seite.Pruefen -> PruefenSeite(navi, s.songId)
            is Seite.ProbeBuehne -> ProbeBuehneSeite(navi, s.songId)
            Seite.Fuss -> FussSeite(navi)
            is Seite.FussWahl -> FussWahlSeite(navi, s.taste)
            is Seite.Eingabe -> EingabeSeite(navi, s)
            is Seite.Frage -> FrageSeite(navi, s)
            is Seite.Menue -> MenueSeite(navi, s)
        }
        Meldungen(navi)
        DrosselHinweis()
    }
}

/**
 * Gehörschutz-Sperre aktiv (Ton praktisch stumm): großer Hinweis über allem, bis der Ton frei ist.
 * Der Knopf holt Androids Fenster hervor, dort muss Jan auf OK tippen.
 */
@Composable
private fun DrosselHinweis() {
    val gedrosselt by show.jangregersen.buehne.audio.VolleLautstaerke.gedrosselt.collectAsState()
    if (!gedrosselt) return
    Column(Modifier.fillMaxSize().padding(top = 116.dp), verticalArrangement = Arrangement.Top) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp).clip(RoundedCornerShape(14.dp)).background(Schwarz).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Etikett("Achtung · Ton gedrosselt", farbe = Weiss)
            T("Android hat die Lautstärke gesperrt, die Anlage bekommt fast nichts.", titelStil(26.sp, Weiss), zeilen = 3)
            T("Tippe auf „Ton freigeben“. Im Fenster danach auf OK tippen, nicht auf Abbrechen.", textStil(17.sp, Weiss, FontWeight.Bold), zeilen = 3)
            TextKnopf("Ton freigeben", Modifier.fillMaxWidth(), Art.UMRISS, 60.dp, 21.sp) { show.jangregersen.buehne.audio.VolleLautstaerke.freigeben() }
        }
    }
}

@Composable
private fun Meldungen(navi: Navi) {
    val z by App.buehne.zustand.collectAsState()
    val buehne = navi.oben == Seite.Buehne || navi.oben is Seite.ProbeBuehne
    // Ein Problem bleibt stehen, bis Jan es antippt. Seit 1.1.2027 unten wie die Hinweise, vorher verdeckte es die
    // Reiter und damit den Weg zu einem anderen Song. Nie über dem Text, den er gerade singt: Fehlt der nächsten
    // Musik die Datei, steht das dort in der Zeile mit dem Pfeil.
    val fehler = z.fehler?.takeIf { !(buehne && z.spielt) }
    // Hinweise: auf den meisten Seiten unten über der Bedienleiste (verdecken nie Kopfband, Zurück
    // oder "Fertig"). Auf der Bühne oben unter dem Kopf (15.11.): unten stehen dort "Danach" und
    // die Knöpfe, genau das, was man nach einem Tipp sehen will. Nach dem Antippen eines Songs
    // gibt es keinen Hinweis: Das Ergebnis steht bei "Danach". Kein Klick-Empfänger.
    // 30.12. (Jan: „nimmt mir den Platz auf dem Bildschirm“): Beim Zusammenstellen von Sets nie.
    val h = z.hinweis?.takeIf { navi.oben !is Seite.Archiv && navi.oben !is Seite.SetBearbeiten && navi.oben !is Seite.Umstellen }
    if (h == null && fehler == null) return
    // Bühne: über "Danach" (dort ist meist Platz frei); oben säßen Kapo und Tonart darunter.
    val unten = when { buehne -> 112.dp; navi.oben == Seite.Setliste || navi.oben is Seite.Archiv -> PLAYER_HOEHE + 6.dp; else -> 104.dp }
    Column(Modifier.fillMaxSize().padding(start = 10.dp, end = 10.dp, bottom = unten), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)) {
        if (fehler != null) Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Weiss)
                .border(3.dp, Schwarz, RoundedCornerShape(14.dp)).tipp { App.buehne.fehlerWeg() }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Etikett("Problem")
                T(fehler, textStil(17.sp, gewicht = FontWeight.Bold))
            }
            Symbol(Sym.KREUZ, Schwarz, 20.dp)
        }
        if (h != null) Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Schwarz).padding(14.dp)) {
            T(h, textStil(17.sp, Weiss, FontWeight.Bold), zeilen = 3)
        }
    }
}

// ── Kopf der Nebenseiten ─────────────────────────────────────────────────────

/**
 * Der Kopf jeder Nebenseite (2.1.2027, Jan: „etwas Einheitliches“): oben klein der Song, der läuft oder bereitliegt,
 * darunter immer an derselben Stelle derselbe Knopf. Er geht genau eine Seite zurück und sagt, wohin. So hoch wie der Kopf
 * des Hauptbildschirms. Vorher gab es je nach Seite einen Pfeil, ein Kreuz, „Fertig“ oder gar nichts.
 */
@Composable
fun SeitenKopf(navi: Navi, titel: String, rechts: (@Composable () -> Unit)? = null, stand: @Composable RowScope.() -> Unit = { SpielStand() }, zurueck: () -> Unit = { navi.zurueck() }) {
    Column(
        Modifier.fillMaxWidth().background(Schwarz).padding(start = 10.dp, end = 10.dp, top = 5.dp, bottom = 7.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp), content = stand)
        Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ZurueckKnopf(navi.darunter, zurueck)
            Box(Modifier.weight(1f)) { PassenderTitel(titel, { titelStil(it, Weiss) }, 24) }
            if (rechts != null) rechts()
        }
    }
}

/** „Bereit · Stand by Me · 3:45“. Ein langer Titel wird gekürzt, die Zeit dahinter bleibt stehen. */
@Composable
fun RowScope.SpielStand() {
    val b by App.ablage.stand.collectAsState()
    val z by App.buehne.zustand.collectAsState()
    val song = b.song(z.songId)
    if (song == null) { Etikett("Nichts bereit", farbe = Weiss); return }
    val pos = App.buehne.position.collectAsState()
    val sek by remember { derivedStateOf { pos.value / 1000 } }
    val pause = z.pause
    val dauer = if (z.dauerMs > 0) z.dauerMs else song.dauerMs
    Etikett(when {
        pause != null -> if (z.pauseWartet) "Pause wartet" else "Pause"
        z.probe -> "Probe"
        z.spielt -> "Läuft"
        sek > 0 -> "Angehalten"
        else -> "Bereit"
    }, farbe = Weiss)
    Etikett("·", farbe = Weiss)
    Etikett(song.titel, Modifier.weight(1f, fill = false), Weiss)
    Etikett("·", farbe = Weiss)
    Etikett(zeit(if (pause != null) pause.restSek * 1000L else (dauer - sek * 1000L).coerceAtLeast(0)), farbe = Weiss)
}
