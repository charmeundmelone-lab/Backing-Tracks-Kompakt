package show.jangregersen.buehne.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import show.jangregersen.buehne.App
import show.jangregersen.buehne.fuss.Taste
import show.jangregersen.buehne.fuss.Tat

// ── Navigation ───────────────────────────────────────────────────────────────

sealed class Seite {
    data object Gigs : Seite()
    /** Songs für dieses Set wählen. Das Archiv zum Spielen ist der Reiter „Archiv“ der Hauptseite (18.12.). */
    data class Archiv(val zielSetId: Long) : Seite()
    /** Set vorbereiten: Reihenfolge, Songs dazu, Einstellungen je Song (getrennt von der Bühne, 15.11.). */
    data class SetBearbeiten(val setId: Long) : Seite()
    data class GigSets(val gigId: Long) : Seite()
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
    class Eingabe(val titel: String, val start: String, val zahl: Boolean = false, val hinweis: String = "", val ok: (String) -> Unit) : Seite()
    class Frage(val titel: String, val text: String, val ja: String, val aktion: () -> Unit) : Seite()
}

class Navi {
    val stapel = mutableStateListOf<Seite>(Seite.Gigs, Seite.Setliste)
    val oben: Seite get() = stapel.last()
    fun zu(s: Seite) { stapel.add(s) }
    fun ersetzen(s: Seite) { stapel[stapel.size - 1] = s }
    fun zurueck(): Boolean { if (stapel.size <= 1) return false; stapel.removeAt(stapel.size - 1); return true }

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

    // Fester Weg (B18, Jans Wahl 14.11.): Die Hauptseiten liegen immer in derselben Reihenfolge im
    // Stapel, egal wie man hinkam: Gigs → Sets des Gigs → Setliste → Bühne. Zurück geht so immer
    // genau eine Stufe nach oben. Nebenseiten (Song-Karte, Mixer, Archiv …) liegen obendrauf und
    // führen zurück zu der Seite, von der sie geöffnet wurden.

    /** Vom Text zurück zum Hauptbildschirm, immer zum Reiter „Set“: dort steht, was als Nächstes kommt. */
    fun vomText() { HauptZustand.reiter = REITER_SET; zurSetliste() }
    fun zurBuehne() = wegSetzen(wegZurSetliste() + Seite.Buehne)
    fun zurSetliste() = wegSetzen(wegZurSetliste())
    fun zumGig(gigId: Long) = wegSetzen(listOf(Seite.Gigs, Seite.GigSets(gigId)))
    /** 18.12.: ein Archiv für alles, der Reiter „Archiv“ auf der Hauptseite. */
    fun zumArchiv() { HauptZustand.reiter = REITER_ARCHIV; zurSetliste() }

    private fun wegZurSetliste(): List<Seite> {
        val gig = App.ablage.jetzt.gigVonSet(App.buehne.zustand.value.setId)
        return if (gig != null) listOf(Seite.Gigs, Seite.GigSets(gig.id), Seite.Setliste) else listOf(Seite.Gigs, Seite.Setliste)
    }

    private fun wegSetzen(weg: List<Seite>) {
        if (stapel.toList() == weg) return
        // Erst ergänzen, dann kürzen: der Stapel ist nie leer, auch nicht für einen Augenblick.
        stapel.addAll(weg)
        repeat(stapel.size - weg.size) { stapel.removeAt(0) }
    }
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
        Tat.PLAY -> b.playPause()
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

@Composable
fun Wurzel(navi: Navi, beenden: () -> Unit) {
    // Auf der obersten Seite tut Zurück nichts: TrikTrak geht so nie aus Versehen zu (B18).
    // Verlassen geht über die Home-Taste.
    BackHandler { navi.zurueck() }
    Box(Modifier.fillMaxSize().background(Weiss)) {
        when (val s = navi.oben) {
            Seite.Gigs -> GigsSeite(navi)
            is Seite.Archiv -> ArchivSeite(navi, s.zielSetId)
            is Seite.GigSets -> GigSetsSeite(navi, s.gigId)
            Seite.Setliste -> HauptSeite(navi)
            Seite.Buehne -> BuehneSeite(navi)
            is Seite.SongKarte -> SongKarteSeite(navi, s.setId, s.songId)
            is Seite.SetBearbeiten -> SetBearbeitenSeite(navi, s.setId)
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
    Column(Modifier.fillMaxSize().padding(top = 40.dp), verticalArrangement = Arrangement.Top) {
        val fehler = z.fehler
        if (fehler != null) {
            Row(
                Modifier.fillMaxWidth().padding(10.dp).clip(RoundedCornerShape(14.dp)).background(Weiss)
                    .border(3.dp, Schwarz, RoundedCornerShape(14.dp)).tipp { App.buehne.fehlerWeg() }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Etikett("Problem")
                    T(fehler, textStil(16.sp))
                }
                Symbol(Sym.KREUZ, Schwarz, 18.dp)
            }
        }
    }
    // Hinweise: auf den meisten Seiten unten über der Bedienleiste (verdecken nie Kopfband, Zurück
    // oder "Fertig"). Auf der Bühne oben unter dem Kopf (15.11.): unten stehen dort "Danach" und
    // die Knöpfe, genau das, was man nach einem Tipp sehen will. Nach dem Antippen eines Songs
    // gibt es keinen Hinweis: das Ergebnis steht bei "Danach", dort sitzt auch "Rückgängig".
    // Kein Klick-Empfänger.
    // 30.12. (Jan: „nimmt mir den Platz auf dem Bildschirm“): Beim Zusammenstellen von Sets nie.
    val h = z.hinweis?.takeIf { navi.oben !is Seite.Archiv && navi.oben !is Seite.SetBearbeiten }
    if (h != null) {
        val buehne = navi.oben == Seite.Buehne || navi.oben is Seite.ProbeBuehne
        // Bühne: über "Danach" (dort ist meist Platz frei); oben säßen Kapo und Tonart darunter.
        val unten = when { buehne -> 112.dp; navi.oben == Seite.Setliste -> PLAYER_HOEHE + 6.dp; else -> 104.dp }
        Column(Modifier.fillMaxSize().padding(bottom = unten), verticalArrangement = Arrangement.Bottom) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp).clip(RoundedCornerShape(14.dp)).background(Schwarz).padding(14.dp)) {
                T(h, textStil(17.sp, Weiss, FontWeight.Bold), zeilen = 3)
            }
        }
    }
}

// ── Seitenrahmen mit "Jetzt"-Band ────────────────────────────────────────────

/**
 * Liegt ein Song bereit oder läuft, zeigt das schwarze Band oben immer ihn (Tipp = Bühne).
 * Sonst steht dort der Seitentitel. [kopf] = false: Liegt ein Song bereit, steht unter dem schwarzen Band
 * keine Überschrift (31.12., bei den Gigs sagen es schon die Reiter).
 */
@Composable
fun Rahmen(navi: Navi, ober: String, titel: String, rechts: (@Composable () -> Unit)? = null, kopf: Boolean = true, inhalt: @Composable ColumnScope.() -> Unit) {
    val z by App.buehne.zustand.collectAsState()
    val b by App.ablage.stand.collectAsState()
    val song = b.song(z.songId)
    // Sichtbarer Zurück-Knopf auf jeder Seite außer der ersten (Gigs).
    val zurueck: (() -> Unit)? = if (navi.stapel.size > 1) ({ navi.zurueck() }) else null
    Column(Modifier.fillMaxSize()) {
        if (song != null) {
            JetztBand(navi, song.titel)
            if (kopf) Row(
                Modifier.fillMaxWidth().padding(start = if (zurueck != null) 10.dp else 18.dp, end = 10.dp, top = 8.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (zurueck != null) ZurueckKnopf(aufSchwarz = false, onClick = zurueck)
                Column(Modifier.weight(1f)) {
                    Etikett(ober)
                    T(titel, titelStil(24.sp), zeilen = 1)
                }
                if (rechts != null) rechts()
            }
        } else {
            KopfBand(ober, titel, rechts = rechts?.let { r -> { WeissUmrahmt(r) } }, zurueck = zurueck)
        }
        inhalt()
    }
}

@Composable
private fun WeissUmrahmt(inhalt: @Composable () -> Unit) = Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Weiss)) { inhalt() }

@Composable
fun JetztBand(navi: Navi, titel: String) {
    val z by App.buehne.zustand.collectAsState()
    val pos by App.buehne.position.collectAsState()
    val ober = when {
        z.pause != null -> "${z.pause!!.art} · noch ${zeit(z.pause!!.restSek * 1000L)}"
        z.spielt -> "Jetzt · noch ${zeit(z.dauerMs - pos)}"
        z.setDurch != null -> "Set durch · bereit · ${zeit(z.dauerMs)}"
        else -> "Bereit · ${zeit(z.dauerMs)}"
    }
    // 30.12.: führt dahin, wo es weitergeht. Läuft ein Song mit Text, zum Text, sonst zum Hauptbildschirm (vorher
    // immer zur „Bühne“, die ohne Text nur eine zweite, andere Set-Ansicht war).
    val b by App.ablage.stand.collectAsState()
    val zumText = z.spielt && b.song(z.songId)?.lyrics?.isNotBlank() == true
    val hin = { if (zumText) navi.zurBuehne() else navi.zurSetliste() }
    KopfBand(ober, titel, rechts = { WeisserKnopfImBand(if (zumText) "Text" else "Set", if (zumText) Sym.ZEILEN else Sym.LISTE) { hin() } }, onClick = hin)
}
