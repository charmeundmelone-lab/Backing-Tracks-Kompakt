package show.jangregersen.buehne.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import show.jangregersen.buehne.App
import show.jangregersen.buehne.audio.TonAusgang
import show.jangregersen.buehne.daten.ArchivSong
import show.jangregersen.buehne.daten.Bestand
import show.jangregersen.buehne.daten.SetListe
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.anderesSet
import show.jangregersen.buehne.daten.archivListe
import show.jangregersen.buehne.daten.dauerMs
import show.jangregersen.buehne.daten.schonImGig
import show.jangregersen.buehne.daten.songsHinzufuegen
import show.jangregersen.buehne.daten.zeilen
import show.jangregersen.buehne.daten.zuBuchstabe
import show.jangregersen.buehne.spiel.Buehne
import show.jangregersen.buehne.spiel.OHNE_GIG
import show.jangregersen.buehne.spiel.OHNE_SET
import show.jangregersen.buehne.spiel.folge

// ── Hauptbildschirm (15.11. abends, Jans Wunsch: Bedienung wie die alte App) ──
//
// Ein Bildschirm für den ganzen Abend: oben die Reiter „Set“ und „Archiv“, in der Mitte die
// Liste, unten immer die Player-Leiste. Optik wie Fassung 7 (Jan: „von den Textgrößen super“).
// 1.1.2027 (nach Silvester): Jede Zeile hat genau zwei Knöpfe, den Titel (kommt als Nächstes) und das Zeichen
// rechts („−“ raus aus dem Set, „+“ hinein). Das Wischen ist weg. Lang drücken öffnet die Einstellungen, Play gibt
// es nur unten.
// 2.1.2027: In der Mitte liegt auch die Übersicht mit Gigs und Sets. Was gerade zu sehen ist, sagt [Ansicht].

/**
 * Was auf dem Hauptbildschirm steht (2.1.2027). Die Seite selbst, die Zurück-Taste und die Knöpfe, die hierher führen,
 * fragen alle dieselbe Rechnung ([HauptZustand.ansicht]).
 */
class Ansicht(
    /** Das Set auf dem linken Reiter, null = Jan spielt frei. */
    val set: SetListe?,
    /** Es beginnt erst nach dem laufenden Song (21.11.). */
    val vorschau: Boolean,
    val archiv: Boolean,
    /** Spielt Jan frei, ist das Archiv seine Liste: Es steht von selbst da, solange kein Song groß bereitliegt. */
    val nurArchiv: Boolean,
    /** Der Song auf der großen Tafel mit Kapo und Tonart, null = sie steht nicht da. */
    val tafel: Song?,
    /** Das Set, zu dem [tafel] gehört. */
    val tafelSet: SetListe?
)

/** Was gerade gewählt ist, solange die App läuft (die Seite selbst verschwindet, wenn eine andere oben liegt). */
object HauptZustand {
    /** Jan hat das Archiv aufgemacht. */
    var archivOffen by mutableStateOf(false)
        private set
    /** Die Übersicht mit Gigs und Sets ist offen ([Uebersicht]). */
    var uebersicht by mutableStateOf(false)
    /** In der Übersicht links angetippt, rechts stehen seine Sets. null = der Gig, aus dem gerade gespielt wird. */
    var uebersichtGig by mutableStateOf<Long?>(null)
    /** Letzter Song-Start, auf den schon reagiert wurde (Text öffnet sich nur einmal pro Start). */
    var gesehenerStart = 0
    /**
     * 21.11. (Jan): Wählt man ein anderes Set, während ein Song läuft, beginnt es erst danach. Bis
     * dahin zeigt der Reiter „Set“ dieses Folge-Set als Vorschau (true) statt des laufenden.
     */
    var folgeZeigen by androidx.compose.runtime.mutableStateOf(false)
    /** Archiv: Buchstabenfeld oder Liste (30.12.). */
    val archiv = ArchivBlick(feld = true)
    /** Nach diesem Songende ([Buehne.Zustand.endeNr]) will Jan die Liste sehen statt der großen Tafel. Nach dem nächsten kommt sie wieder. */
    private var listeNachEnde by androidx.compose.runtime.mutableStateOf<Int?>(null)
    /** Auf der Tafel mit „−“ herausgenommen: Dort steht es, bis der nächste Song startet, und ein Tipp holt ihn zurück. */
    var tafelRaus by androidx.compose.runtime.mutableStateOf<Long?>(null)

    /** Archiv aufmachen, immer beim Buchstabenfeld, nach Titeln und ohne Filter. */
    fun zumArchiv() { uebersicht = false; archiv.frisch(); archivOffen = true }
    /** Archiv zu. Buchstabe und Filter sind damit weg: Steht es später von selbst wieder da, fängt es vorn an. */
    fun archivZu() { archivOffen = false; archiv.frisch() }
    /** Jans „Anfang“: die Liste, nichts liegt darüber. */
    fun zumAnfang() { uebersicht = false; archivZu() }
    fun uebersichtAuf(gigId: Long? = null) { uebersichtGig = gigId; uebersicht = true }

    fun ansicht(b: Bestand, z: Buehne.Zustand, angespielt: Boolean): Ansicht {
        // Die Vorschau gilt nur, solange das Set wirklich danach beginnt. Gibt es das aktive Set nicht mehr (gelöscht), aber
        // ein gewähltes kommt danach, steht dieses da (21.11.).
        val vorschau = folgeZeigen && b.set(z.setDanach) != null
        val set = if (vorschau) b.set(z.setDanach) else b.set(z.setId) ?: b.set(z.setDanach)
        // 30.12. (Jan: „Ich verpasse manchmal Tonart und Kapo zum nächsten Song“): Ist ein Song zu Ende, steht statt der
        // Liste der nächste mit Kapo und Tonart da, riesig. Ohne Set steht er schon da, während der alte noch ausklingt.
        val folgt = if (z.klingtAus && set == null) folge(b, z) else null
        val bereit = if (folgt != null) folgt.song else b.song(z.songId)?.takeIf { !z.spielt && !z.probe && !angespielt }
        val tafelSet = set ?: folgt?.folgeSet
        val tafel = bereit?.takeIf { !vorschau && tafelGilt(mitSet = tafelSet != null, z) }
        val nurArchiv = set == null && tafel == null
        return Ansicht(set, vorschau, archivOffen || nurArchiv, nurArchiv, tafel, tafelSet)
    }
    fun ansicht() = ansicht(App.ablage.jetzt, App.buehne.zustand.value, App.buehne.angespielt())

    /** Wie der Hauptbildschirm gerade heißt, für die Knöpfe „‹ …“ auf den Nebenseiten. */
    fun name(): String {
        val a = ansicht()
        return when { uebersicht -> "Übersicht"; a.archiv -> "Archiv"; a.set == null -> "Frei spielen"; else -> "Setliste" }
    }

    /**
     * Die große Tafel mit Kapo und Tonart kommt nur von selbst: Ein Song ging zu Ende, und TrikTrak hat den nächsten
     * hingelegt (1.1.2027, Jan: „Diese große Karte ist ja eigentlich nur dazu gedacht“). Sucht er selbst einen Song aus,
     * bleibt die Liste. „Liste“, die Zurück-Taste und eine eigene Wahl schließen sie bis zum nächsten Songende. Bis
     * Fassung 37 kam sie auch beim Wählen, und die Zurück-Taste tat dort nichts. Ohne Set gibt es keine Liste, da steht
     * sie immer.
     */
    fun tafelGilt(mitSet: Boolean, z: Buehne.Zustand): Boolean = !mitSet || (z.nachSong != null && z.vonSelbst && listeNachEnde != z.endeNr)

    /** Die Tafel schließen: Jan will die Liste sehen, oder er hat selbst gewählt. */
    fun zurListe() { listeNachEnde = App.buehne.zustand.value.endeNr }

    /** Wann Jan zuletzt im Archiv getippt hat. Fängt dann eine Pause an, sucht er noch. */
    var archivBeruehrt = 0L
}

/** Höhe der Player-Leiste: Hinweise erscheinen knapp darüber. */
val PLAYER_HOEHE = 151.dp

/** So lange nach dem letzten Tipp im Archiv gilt: Jan sucht noch, die Pause wartet auf ihn. */
private const val ARCHIV_SUCHT_MS = 20_000L

@Composable
fun HauptSeite(navi: Navi) {
    val b by App.ablage.stand.collectAsState()
    val z by App.buehne.zustand.collectAsState()
    // Was gewählt ist, bleibt es auch, wenn man kurz eine andere Seite öffnet (Einstellungen, Rückfrage).
    val a = HauptZustand.ansicht(b, z, App.buehne.angespielt())
    val set = a.set
    val gig = b.gigVonSet(set?.id)
    val uebersicht = HauptZustand.uebersicht
    LaunchedEffect(z.setDanach) { if (z.setDanach == null) HauptZustand.folgeZeigen = false }

    // 20.11. (Jan): Startet ein Song mit Text, geht der Text von selbst auf; am Songende kommt
    // man von selbst hierher zurück (BuehneSeite). Ohne Text bleibt die Set-Ansicht.
    LaunchedEffect(z.startNr) {
        if (z.startNr != HauptZustand.gesehenerStart) {
            HauptZustand.gesehenerStart = z.startNr
            val s = b.song(z.songId)
            if (z.spielt && !z.probe && z.pause == null && s != null && s.lyrics.isNotBlank()) navi.zurBuehne()
        }
    }
    PauseImArchiv(navi, a.archiv && !uebersicht)
    // Geht ein Song zu Ende, steht hier plötzlich etwas anderes: Der Finger meinte noch, was vorher da war.
    val ende = remember { intArrayOf(z.endeNr) }
    LaunchedEffect(z.endeNr) { if (ende[0] != z.endeNr) { ende[0] = z.endeNr; Tippsperre.setzen() } }

    Column(Modifier.fillMaxSize()) {
        val blick = HauptZustand.archiv
        val freiZahl = App.buehne.tagesbuch.frei.collectAsState().value[OHNE_GIG].orEmpty().size
        HauptKopf(
            when {
                a.archiv && !uebersicht -> archivZeile(b, blick)
                set != null && gig != null -> gig.name
                set != null -> "${set.eintraege.size} Songs"
                else -> "Heute $freiZahl gespielt"
            },
            name = set?.name ?: if (z.probe) "Set" else "Frei spielen",
            // Links schwarz auf weiß ist, was gerade zu sehen ist. Liegt das Archiv offen, führt der Reiter zurück zur Liste und
            // zeigt dabei die Länge des Sets, sie zählt bei jedem „+“ mit (2.1.2027).
            linksAn = uebersicht || !a.archiv,
            laenge = if (a.archiv && !uebersicht && set != null) minuten(set.dauerMs(b)) else null,
            pfeil = if (uebersicht) Sym.HOCH else if (a.archiv && !a.nurArchiv) null else Sym.RUNTER,
            onLinks = {
                when {
                    uebersicht -> HauptZustand.uebersicht = false
                    a.archiv && !a.nurArchiv -> HauptZustand.archivZu()
                    else -> HauptZustand.uebersichtAuf()
                }
                Tippsperre.setzen()
            },
            // Steht dort „‹ A–Z“, führt er zurück zu den Buchstaben.
            onArchiv = { if (a.archiv && !uebersicht) blick.zuBuchstaben() else HauptZustand.zumArchiv() },
            zuBuchstaben = a.archiv && !uebersicht && !blick.feld,
            stand = if ((uebersicht || !a.archiv) && set != null && gig != null) "${set.eintraege.count { it.gespielt }} / ${set.eintraege.size}" to minuten(set.dauerMs(b, nurOffene = true)) else null
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val bereit = a.tafel
            val tafelSet = a.tafelSet
            when {
                uebersicht -> Uebersicht(navi)
                // „Frei spielen“ ist gewählt und beginnt nach diesem Song: Das Archiv wählt schon frei.
                a.archiv -> ArchivBereich(navi, blick, if (z.setDanach == OHNE_SET) null else set?.id)
                bereit != null -> {
                    val platz = tafelSet?.eintraege?.indexOfFirst { it.songId == bereit.id }?.takeIf { it >= 0 }?.let { "${it + 1} / ${tafelSet.eintraege.size}" } ?: ""
                    Lautstaerketasten { }
                    // Hat gerade ein anderes Set angefangen, steht dessen Name dabei.
                    val neuesSet = tafelSet != null && z.nachSet != tafelSet.id
                    val rausSong = HauptZustand.tafelRaus?.takeIf { z.istRaus(it) }
                    NaechsterTafel(bereit, b.song(if (z.klingtAus) z.songId else z.nachSong), if (neuesSet) "${tafelSet?.name} beginnt" else platz,
                        raus = if (tafelSet == null) null else b.song(rausSong)?.titel,
                        onZurueck = { if (tafelSet != null && rausSong != null) { Tippsperre.setzen(1000); App.buehne.insSet(tafelSet.id, rausSong) } },
                        rechts = if (tafelSet == null) null else ({
                            // Die Sperre: Ein ungeduldiger zweiter Tipp träfe sonst schon eine Zeile der Liste.
                            SymbolKnopf(Sym.LISTE, "Liste", Modifier.width(60.dp), hoehe = 40.dp, groesse = 22.dp) { Tippsperre.setzen(); HauptZustand.zurListe() }
                            // Diesen Song will Jan heute nicht: Er ist raus, und die Tafel zeigt den nächsten. Ein
                            // Doppeltipp nimmt nicht gleich zwei heraus.
                            SymbolKnopf(Sym.MINUS, "Raus: ${bereit.titel}", Modifier.width(60.dp), hoehe = 40.dp, groesse = 20.dp) {
                                Tippsperre.setzen(1000)
                                HauptZustand.tafelRaus = bereit.id
                                App.buehne.ausSetNehmen(tafelSet.id, bereit.id)
                            }
                        }))
                }
                set != null -> SetBereich(navi, set.id)
            }
        }
        PlayerLeiste(navi, tafel = a.tafel != null && !a.archiv && !uebersicht)
    }
}

/**
 * „Songs dazu“ (2.1.2027, Jans Frage: „Und wenn man nur ein Archiv benutzen würde?“): dasselbe Archiv wie auf dem
 * Hauptbildschirm. Nur gehören „+“ und „−“ hier zu dem Set, das links auf dem Reiter steht, und ein Tipp auf einen Titel
 * lässt die Seite offen: Jan stellt gerade zusammen. Bis Fassung 40 war das eine eigene Seite, auf der ein Tipp auf den
 * Titel etwas anderes tat und Grau etwas anderes hieß.
 */
@Composable
fun SongsDazuSeite(navi: Navi, seite: Seite.Archiv) {
    val b by App.ablage.stand.collectAsState()
    val set = b.set(seite.zielSetId) ?: run { WegHier(navi); return }
    val blick = seite.blick
    PauseImArchiv(navi, true)
    Column(Modifier.fillMaxSize()) {
        HauptKopf(
            archivZeile(b, blick), set.name, linksAn = false, laenge = minuten(set.dauerMs(b)), pfeil = null,
            onLinks = { navi.zurueck() }, onArchiv = { blick.zuBuchstaben() }, zuBuchstaben = !blick.feld
        )
        Box(Modifier.weight(1f).fillMaxWidth()) { ArchivBereich(navi, blick, set.id, fuellen = true) }
        PlayerLeiste(navi, tafel = false)
    }
}

/**
 * 18.12. (gegen Fehlstarts): Öffnet Jan in einer Pause das Archiv, wartet der Countdown, bis er wählt oder zum Set
 * zurückgeht. 1.1.2027: Genauso, wenn er schon suchte, als der Song davor zu Ende ging. Liegt das Archiv nur vergessen
 * offen, läuft die Automatik normal weiter.
 */
@Composable
private fun PauseImArchiv(navi: Navi, offen: Boolean) {
    val z by App.buehne.zustand.collectAsState()
    LaunchedEffect(offen) { App.buehne.pauseHalten(offen && App.buehne.zustand.value.pause != null) }
    LaunchedEffect(z.pause != null) {
        if (z.pause != null && offen && SystemClock.elapsedRealtime() - HauptZustand.archivBeruehrt < ARCHIV_SUCHT_MS) App.buehne.pauseHalten(true)
    }
    // Eine Rückfrage und „Bearbeiten“ gehören noch zum Wählen: Die Pause wartet weiter (30.12.).
    // Vorher lief sie dort ab, und der alte nächste Song startete, während die Seite noch offen war.
    DisposableEffect(Unit) { onDispose { if (navi.oben !is Seite.Frage && navi.oben !is Seite.Editor) App.buehne.pauseHalten(false) } }
}

/** Die kleine Zeile über den Reitern, solange das Archiv offen ist: „Alle · 68 Songs“. */
@Composable
private fun archivZeile(b: Bestand, blick: ArchivBlick): String {
    if (blick.feld) return if (blick.kuenstler) "Songs nach Künstler" else "Songs nach Titel"
    val filter = blick.filter
    val n = remember(b.songs, blick.buchstabe, blick.kuenstler, filter.kapo, filter.tempo) {
        b.songs.filter(filter::passt).map { ArchivSong(it, false) }.zuBuchstabe(blick.buchstabe, blick.kuenstler).size
    }
    return "${filter.text ?: blick.buchstabe ?: "Alle"} · $n ${if (n == 1) "Song" else "Songs"}"
}

// ── Kopf mit zwei Reitern ────────────────────────────────────────────────────

/** [laenge] steht hinter dem Namen des Sets, [pfeil] sagt, dass dort die Übersicht auf- oder zugeht. */
@Composable
private fun HauptKopf(
    ober: String, name: String, linksAn: Boolean, laenge: String?, pfeil: Sym?, onLinks: () -> Unit,
    onArchiv: () -> Unit, zuBuchstaben: Boolean, stand: Pair<String, String>? = null
) {
    Column(
        Modifier.fillMaxWidth().background(Schwarz).padding(start = 10.dp, end = 10.dp, top = 5.dp, bottom = 7.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Rechts der Stand des Sets: Haken = gespielt, Uhr = so lange noch (30.12., vorher ein Satz über die ganze Breite).
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Etikett(ober, Modifier.weight(1f), Weiss)
            // 27.11.: Wohin der Ton geht, seit 30.12. als Zeichen und hier oben. Der USB-Adapter zur PA ist ein
            // schlichter Stecker; Lautsprecher, Kopfhörer und Bluetooth stehen in einem weißen Schild, damit es
            // vor dem Start auffällt. Daneben der Fußschalter, solange er verbunden ist.
            val ton by App.buehne.ausgang.collectAsState()
            val fuss by App.fuss.stand.collectAsState()
            val usb = ton.art == TonAusgang.Art.USB
            if (fuss == show.jangregersen.buehne.fuss.FussFunk.Stand.VERBUNDEN) Box(Modifier.padding(end = 6.dp).semantics { contentDescription = "Fußschalter verbunden" }) { Symbol(Sym.FUSS, Weiss, 21.dp) }
            Box(Modifier.clip(RoundedCornerShape(5.dp)).background(if (usb) Schwarz else Weiss).padding(horizontal = if (usb) 0.dp else 6.dp, vertical = 1.dp).semantics { contentDescription = ton.text }) {
                Symbol(when (ton.art) {
                    TonAusgang.Art.USB -> Sym.STECKER
                    TonAusgang.Art.BLUETOOTH -> Sym.BLUETOOTH
                    TonAusgang.Art.KOPFHOERER -> Sym.KOPFHOERER
                    TonAusgang.Art.LAUTSPRECHER -> Sym.LAUTSPRECHER
                }, if (usb) Weiss else Schwarz, 16.dp)
            }
            if (stand != null) {
                Box(Modifier.width(2.dp))
                Box(Modifier.semantics { contentDescription = "Gespielt" }) { Symbol(Sym.HAKEN, Weiss, 13.dp) }
                Etikett(stand.first, Modifier.padding(end = 8.dp), Weiss)
                Box(Modifier.semantics { contentDescription = "Noch" }) { Symbol(Sym.UHR, Weiss, 15.dp) }
                Etikett(stand.second, farbe = Weiss)
            }
        }
        // 18.12.: zwei Reiter, immer an derselben Stelle: Set · Archiv (der Joker-Reiter ist weg,
        // das Archiv ist jetzt schnell genug).
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Reiter(Modifier.weight(1.4f), linksAn, onLinks) { f ->
                T(name, titelStil(26.sp, f), Modifier.weight(1f, fill = false), zeilen = 1)
                if (laenge != null) T("· $laenge", titelStil(26.sp, f), zeilen = 1)
                if (pfeil != null) Symbol(pfeil, f, 16.dp)
            }
            Reiter(Modifier.weight(1f), !linksAn, onArchiv) { f ->
                if (zuBuchstaben) Symbol(Sym.LINKS, f, 16.dp)
                T(if (zuBuchstaben) "A–Z" else "Archiv", titelStil(26.sp, f), zeilen = 1)
            }
        }
    }
}

@Composable
private fun Reiter(modifier: Modifier, an: Boolean, onClick: () -> Unit, inhalt: @Composable RowScope.(Color) -> Unit) {
    val form = RoundedCornerShape(12.dp)
    Row(
        modifier.height(40.dp).clip(form).background(if (an) Weiss else Schwarz).border(2.5.dp, Weiss, form)
            .tipp(onClick = onClick).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
    ) { inhalt(if (an) Schwarz else Weiss) }
}

// ── Reiter „Set“ ─────────────────────────────────────────────────────────────

@Composable
private fun SetBereich(navi: Navi, setId: Long) {
    val b by App.ablage.stand.collectAsState()
    val z by App.buehne.zustand.collectAsState()
    val set = b.set(setId) ?: return
    // Vorschau: dieses Set beginnt erst nach dem laufenden Song (21.11.).
    val istVorschau = setId != z.setId
    val aktuell = z.songId?.takeIf { !istVorschau && !z.probe }
    val danach = z.danachIn(setId)
    // 21.11. (Jan: "die alte App ist haushoch überlegen"): Die Setliste bleibt in ihrer Reihenfolge. Gespielte
    // Songs bleiben an ihrem Platz und werden blass, der Song, der jetzt dran ist, ist schwarz. Dazu kommen die
    // Gäste aus dem Archiv und die eben herausgenommenen, jeder dort, wo er hingehört ([SetListe.zeilen]).
    val zeilen = remember(set, aktuell, danach, z.zuletzt, z.raus) { set.zeilen(aktuell, danach, z.zuletzt, z.raus) }
    if (zeilen.isEmpty()) {
        Column(Modifier.padding(18.dp)) {
            T("Dieses Set ist noch leer.", titelStil(26.sp))
            Abstand(12.dp)
            TextKnopf("Songs dazu", Modifier.fillMaxWidth(), Art.VOLL, symbol = Sym.PLUS) { navi.zu(Seite.Archiv(set.id)) }
        }
        return
    }
    val folgeSet = b.set(z.setDanach)
    val laufendesSet = b.set(z.setId)
    // Die Seite folgt dem Song, der dran ist, nur wenn er sonst nicht zu sehen wäre. Beim Start soll auch zu sehen
    // sein, was danach kommt.
    val zeige = remember(setId, z.songId, z.startNr) {
        val i = if (aktuell == null) -1 else zeilen.indexOfFirst { it.songId == aktuell }
        if (i < 0) null else Zeige(i, nurWennVerdeckt = true, mitFolgendem = z.spielt)
    }
    Column(Modifier.fillMaxSize()) {
        z.setDurch?.let { SetEndeHinweis(it) }
        // Band oben: was nach dem laufenden Song kommt, mit Knopf zum Hin- und Herschauen.
        if (istVorschau || folgeSet != null) {
            Row(
                Modifier.padding(start = 10.dp, end = 10.dp, top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Schwarz)
                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                T(if (istVorschau) "Vorschau · beginnt nach diesem Song" else "Danach beginnt „${folgeSet?.name}“", textStil(16.sp, Weiss, FontWeight.Bold), Modifier.weight(1f), zeilen = 2)
                if (istVorschau && laufendesSet != null) TextKnopf("Zu „${laufendesSet.name}“", Modifier, Art.UMRISS, 42.dp, 16.sp, radius = 10.dp) { HauptZustand.folgeZeigen = false }
                else if (!istVorschau) TextKnopf("Ansehen", Modifier, Art.UMRISS, 42.dp, 16.sp, radius = 10.dp) { HauptZustand.folgeZeigen = true }
            }
        }
        SeitenListe(
            eintraege = zeilen, zeilenHoehe = SET_ZEILE, modifier = Modifier.weight(1f), schluessel = "haupt$setId",
            zeige = zeige, fussHoehe = 0.dp, oben = 2.dp, balken = true,
            fuss = { _, _, _, _, _ -> }
        ) { _, e ->
            val s = b.song(e.songId) ?: return@SeitenListe
            val jetzt = e.songId == aktuell
            // Ein Gast kommt aus dem Archiv (und steht nach dem Spielen im Set) oder aus einem anderen Set.
            val woanders = if (e.gast) b.anderesSet(setId, s.id) else null
            key(e.songId) {
                SongZeile(
                    s, when { jetzt -> ZeilenArt.JETZT; e.songId == danach -> ZeilenArt.DANACH; e.gespielt -> ZeilenArt.GESPIELT; else -> ZeilenArt.OFFEN },
                    SET_ZEILE, 26, vorne = if (e.gast) woanders ?: "Archiv" else "", pauseGilt = set.automatik, raus = e.raus,
                    zeichen = when { e.raus -> Zeichen.DAZU; e.gespielt || woanders != null -> null; else -> Zeichen.RAUS },
                    onZeichen = { if (e.raus) App.buehne.insSet(setId, s.id) else App.buehne.ausSetNehmen(setId, s.id) },
                    onLang = { navi.zu(if (e.gast || e.raus) Seite.Editor(s.id) else Seite.SongKarte(setId, s.id)) },
                    onPause = { pauseWeiter(s.id) },
                    // Er kommt als Nächstes, auch ein gespielter, ohne Rückfrage (31.12.). Ist er schon dran, passiert
                    // nichts (1.1.2027, vorher ging die große Tafel auf).
                    onTipp = { if (!jetzt) { App.buehne.vorziehen(setId, s.id); zumText(navi) } }
                )
            }
        }
    }
}

/**
 * Höhe jeder Zeile im Reiter „Set“: fünf Songs pro Seite (Jan: lieber weniger, dafür lesbar). Vorsicht: Über der App
 * steht am Mudita noch die Statuszeile (36 dp); im Emulator mit `wm size 480x752` prüfen (Fassung 32 zeigte am Gerät
 * nur vier).
 */
private val SET_ZEILE = 66.dp

// ── Archiv ───────────────────────────────────────────────────────────────────

// 1.1.2027 (Jan: „songsuche ist auch fummelig“, „songs müssen während des spielens leicht hinzugefügt werden können“):
// Buchstabe, dann Titel: Der Song kommt als Nächstes, und das Archiv ist zu. Das Zeichen rechts ändert nur das Set,
// das Archiv bleibt offen: „+“ stellt den Song gleich hinter den laufenden, „−“ nimmt ihn heraus, egal in welchem Set
// des Gigs er steht. Grau ist nur, was heute schon gespielt ist (Haken), auch das kommt beim Tipp sofort (31.12.).
// Der Trichter neben „Alle“ zeigt alle Songs mit der Filterzeile darüber. Zurück zu den Buchstaben, ein gewählter Song
// oder der Reiter „Set“: Der Filter ist wieder aus.
// [fuellen] (2.1.2027) = „Songs dazu“: Jan stellt [setId] zusammen. „+“ hängt hinten an, und nach einem Tipp auf den Titel
// bleibt das Archiv offen. Der Song kommt dann in dem Set als Nächstes, das gerade dran ist, nicht in dem, das er füllt.

@Composable
private fun ArchivBereich(navi: Navi, blick: ArchivBlick, setId: Long?, fuellen: Boolean = false) {
    val b by App.ablage.stand.collectAsState()
    val z by App.buehne.zustand.collectAsState()
    val frei by App.buehne.tagesbuch.frei.collectAsState()
    val imGig = remember(b.gigs, setId) { b.schonImGig(setId) }
    // Als „danach“ gilt nur ein gewählter Song, der auch wirklich als Nächster kommt.
    val danachId = z.danach?.songId?.takeIf { it == folge(b, z).song?.id }
    val posten = remember(b.songs, b.gigs, setId, frei) { b.archivListe(setId, frei[b.gigVonSet(setId)?.id ?: OHNE_GIG].orEmpty()) }
    Box(Modifier.fillMaxSize().pointerInput(Unit) {
        // Tippt Jan hier, sucht er noch: Eine Pause wartet auf ihn, auch wenn sie erst gleich beginnt.
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial)
                HauptZustand.archivBeruehrt = SystemClock.elapsedRealtime()
                if (App.buehne.zustand.value.let { it.pause != null && !it.pauseWartet }) App.buehne.pauseHalten(true)
            }
        }
    }) {
        ArchivBlock(
            blick, posten, "${if (fuellen) "set" else "haupt"}archiv${setId ?: 0}", Modifier.fillMaxSize(),
            leer = { T(if (b.songs.isEmpty()) "Noch keine Songs. Neue kommen vom Laptop: in der Werkstatt „Abgleichen“." else blick.leerText, titelStil(24.sp), Modifier.padding(18.dp)) }
        ) { p ->
            val s = p.song
            val wo = imGig[s.id]?.firstOrNull()
            SongZeile(
                s, when { s.id == z.songId && !z.probe -> ZeilenArt.JETZT; s.id == danachId -> ZeilenArt.DANACH; p.gespielt -> ZeilenArt.GESPIELT; else -> ZeilenArt.OFFEN },
                ARCHIV_ZEILE, 24, vorne = if (blick.kuenstler) s.interpret else wo?.setName ?: "", mitText = true,
                zeichen = when { setId == null || p.gespielt -> null; wo != null -> Zeichen.RAUS; else -> Zeichen.DAZU }, imArchiv = true,
                onZeichen = {
                    if (setId != null) when {
                        wo != null -> App.buehne.ausSetNehmen(setId, s.id, zeigen = !fuellen)
                        // Eben erst herausgenommen und noch durchgestrichen in der Liste: zurück an seinen alten Platz.
                        fuellen && !z.istRaus(s.id) -> App.ablage.aendern { it.songsHinzufuegen(setId, listOf(s.id)) }
                        else -> App.buehne.insSet(setId, s.id)
                    }
                },
                onLang = { navi.zu(Seite.Editor(s.id)) },
                onTipp = {
                    // Schon gewählt und noch einmal gesucht: Er meint diesen Song, die Wahl bleibt.
                    if (s.id != danachId) {
                        val wohin = if (fuellen) z.setId?.takeIf { z.setDanach != OHNE_SET && b.set(it) != null } else setId
                        if (wohin != null) App.buehne.vorziehen(wohin, s.id) else App.buehne.frei(s.id)
                    }
                    if (!fuellen) nachDerWahl(navi)
                }
            )
        }
    }
}

/**
 * Im Archiv gewählt, das Archiv ist zu. Läuft ein Song mit Text, steht der Text wieder da, mit dem gewählten
 * darunter. Sonst steht die Liste da, mit dem gewählten in Schwarz, und Kapo und Tonart unten in der Leiste.
 */
private fun nachDerWahl(navi: Navi) {
    Tippsperre.setzen()
    HauptZustand.archivZu()
    HauptZustand.zurListe()
    zumText(navi)
}

/** Jan hat beim Singen den nächsten Song gewählt: Der Text steht von selbst wieder da (2.1.2027 auch aus der Setliste, vorher ein Tipp mehr). */
private fun zumText(navi: Navi) { if (App.buehne.zustand.value.spielt && App.buehne.textDran()) navi.zurBuehne() }

// ── Player-Leiste unten ──────────────────────────────────────────────────────

/**
 * Schwarzer Balken unten. 30.12. neu gebaut (Jan: „generell unübersichtlich und zu groß … teilweise schlecht
 * lesbar“): der Song mit seiner Zeit, darunter der nächste Griff, darunter die Knöpfe, sonst nichts. Liegt ein
 * Song bereit, ist der Griff sein Kapo und seine Tonart; läuft einer, der des Songs danach. Wohin der Ton geht
 * und ob der Fußschalter da ist, steht oben im Kopf. Feste Höhen und Plätze, nichts springt; ein Knopf, der
 * gerade nichts tun kann, ist nicht zu sehen, sein Platz bleibt frei. [tafel] = darüber steht gerade die große Tafel.
 */
@Composable
private fun PlayerLeiste(navi: Navi, tafel: Boolean) {
    val b by App.ablage.stand.collectAsState()
    val z by App.buehne.zustand.collectAsState()
    val song = b.song(z.songId)
    val set = b.set(z.setId)
    // Nur "angefangen ja/nein" beobachten, nicht jede Position (sonst zeichnet die Leiste alle 200 ms neu).
    val pos = App.buehne.position.collectAsState()
    val angefangen by remember { derivedStateOf { pos.value > 0 } }
    val angespielt = z.spielt || angefangen
    val pause = z.pause
    val zustand = when {
        song == null -> "NICHTS BEREIT"
        pause != null -> if (z.pauseWartet) "PAUSE WARTET" else "PAUSE"
        z.probe -> "PROBE"
        z.klingtAus -> "KLINGT AUS"
        z.spielt -> "LÄUFT"
        angefangen -> "ANGEHALTEN"
        else -> "BEREIT"
    }
    // Nichts bereit und nichts zu starten: ein Satz in der Mitte statt eines fast leeren Balkens (31.12.).
    val leer = song == null && pause == null && set?.eintraege?.any { !it.gespielt } != true
    if (leer) return Box(Modifier.fillMaxWidth().height(PLAYER_HOEHE).background(Schwarz).semantics { contentDescription = zustand }.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
        T(when { z.setDurch != null -> "Set zu Ende"; set == null -> "Song im Archiv wählen"; set.eintraege.isEmpty() -> "Set ist leer"; else -> "Alle Songs gespielt" },
            titelStil(28.sp, Weiss).knapp(), zeilen = 1)
    }
    Column(Modifier.fillMaxWidth().height(PLAYER_HOEHE).background(Schwarz).padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 8.dp)) {
        if (tafel && pause != null) StartIn(pause, z.pauseWartet, zustand)
        else {
            // Fortschritt als dünne Linie (nur solange der Song läuft; sonst bleibt der Platz leer).
            Box(Modifier.fillMaxWidth().height(5.dp)) {
                if (song != null && angespielt && pause == null) Fortschritt(song, z.dauerMs)
            }
            // Zeile 1: der Song, rechts seine Restzeit (bereit: Länge, Pause: Countdown).
            Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f).semantics { contentDescription = zustand }) {
                    val ohneSong = if (z.setDurch != null) "Set zu Ende" else "Song antippen"
                    PassenderTitel(song?.titel ?: ohneSong, { titelStil(it, Weiss).knapp() }, 28)
                }
                if (song != null && pause != null) T(zeit(pause.restSek * 1000L), zeitStil(34.sp), zeilen = 1)
                else if (song != null) Restzeit(song, z.dauerMs, angespielt, 34.sp)
            }
            // Zeile 2: der nächste Griff.
            Box(Modifier.fillMaxWidth().height(34.dp), contentAlignment = Alignment.CenterStart) {
                if (song != null && pause == null && !z.probe && (angespielt || z.klingtAus)) DanachZeile(folge(b, z), song, true, z.eingriffText)
                else if (song != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    KapoSchild(song, auffaellig = true, aufSchwarz = true, hoehe = 32.dp, groesse = 22)
                    // 18.12. (Jan): in der Pause klar sagen, ob sie von selbst weitergeht.
                    val dazu = when {
                        pause != null && z.pauseWartet -> if (HauptZustand.archivOffen || navi.oben is Seite.Archiv) "wartet, bis du wählst" else "wartet"
                        pause != null -> "startet von selbst"
                        z.probe -> "Probe"
                        else -> ""
                    }
                    T(dazu, textStil(17.sp, Weiss, FontWeight.Bold).knapp(), Modifier.weight(1f), zeilen = 1)
                }
            }
        }
        Abstand(6.dp)
        SpielKnoepfe(
            z, angespielt, spielbar = song != null || set?.eintraege?.any { !it.gespielt } == true, aufSchwarz = true,
            links = if (pause == null && song?.lyrics?.isNotBlank() == true) Sym.ZEILEN else null, linksText = "Text zeigen", onLinks = { navi.zurBuehne() },
            onStopp = { App.buehne.stoppTipp() }
        )
    }
}

/**
 * Der Countdown unter der großen Tafel (2.1.2027, Jan: „gut sichtbar bis zum nächsten Song. Weil manchmal fällt mir
 * nicht auf, wenn der Song auf Auto weiterläuft“). Titel, Kapo und Tonart stehen schon auf der Tafel, also gehört der
 * ganze Platz über den Knöpfen der Zeit. Steht hier keine Zahl, startet nichts von selbst.
 */
@Composable
private fun StartIn(pause: Buehne.Pause, wartet: Boolean, zustand: String) {
    Row(Modifier.fillMaxWidth().height(79.dp).semantics { contentDescription = zustand }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        T(if (wartet) "wartet" else "startet\nvon selbst in", titelStil(32.sp, Weiss).knapp(), Modifier.weight(1f), zeilen = 2)
        // Die Zeile ist höher als ihr Platz, zu sehen sind nur die Ziffern: oben und unten bleibt gleich viel Schwarz.
        T(zeit(pause.restSek * 1000L), titelStil(100.sp, Weiss).copy(lineHeight = 120.sp, fontFeatureSettings = "tnum"), Modifier.wrapContentHeight(unbounded = true).offset(y = (-5).dp), zeilen = 1, ueberlauf = TextOverflow.Visible)
    }
}

/**
 * Die Knöpfe zum Spielen (1.1.2027): vier feste Plätze, auf dem Hauptbildschirm und auf der Textseite genau an
 * derselben Stelle: Text bzw. Liste · Play/Pause · Stopp · Jetzt. Ein Knopf, der gerade nichts tun kann, ist nicht zu
 * sehen, sein Platz bleibt frei.
 *
 * Play startet in der Pause sofort. Stopp hält an und stellt an den Anfang, ein Tipp genügt (12.12.); in der Pause hält
 * er die Automatik an. „Jetzt“ gibt es nur, wenn Jan etwas für danach gewählt hat: Der laufende Song blendet aus, der
 * gewählte startet.
 */
@Composable
fun SpielKnoepfe(z: Buehne.Zustand, angespielt: Boolean, spielbar: Boolean, aufSchwarz: Boolean, links: Sym?, linksText: String, onLinks: () -> Unit, onStopp: () -> Unit) {
    val pause = z.pause != null
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val platz = Modifier.weight(72f)
        if (links != null) LeistenKnopf(platz, aufSchwarz, beschreibung = linksText, onClick = onLinks) { f -> Symbol(links, f, 26.dp) } else Box(platz)
        val mitte = Modifier.weight(96f)
        if (spielbar || pause) LeistenKnopf(mitte, aufSchwarz, voll = true, beschreibung = when { pause -> "Jetzt starten"; z.spielt -> "Pause"; else -> "Abspielen" }, onClick = { App.buehne.playTipp() }) { f ->
            Symbol(if (z.spielt && !pause) Sym.PAUSE else Sym.PLAY, f, 29.dp)
        } else Box(mitte)
        if (angespielt || pause || z.probe) LeistenKnopf(platz, aufSchwarz, beschreibung = if (pause) "Anhalten" else "Stopp", onClick = onStopp) { f -> Symbol(Sym.STOP, f, 27.dp) } else Box(platz)
        if (z.gewaehlt && !pause && !z.probe && z.songId != null) LeistenKnopf(platz, aufSchwarz, beschreibung = "Jetzt wechseln", onClick = { App.buehne.jetzt() }) { f -> Symbol(Sym.WEITER, f, 27.dp) } else Box(platz)
    }
}

private fun zeitStil(g: TextUnit) = titelStil(g, Weiss).copy(lineHeight = g, fontFeatureSettings = "tnum")

@Composable
private fun Restzeit(song: Song, dauerMs: Long, angespielt: Boolean, groesse: TextUnit = 40.sp) {
    val pos by App.buehne.position.collectAsState()
    val dauer = if (dauerMs > 0) dauerMs else song.dauerMs
    T(zeit(if (angespielt) (dauer - pos).coerceAtLeast(0) else dauer), zeitStil(groesse), zeilen = 1)
}

@Composable
private fun Fortschritt(song: Song, dauerMs: Long) {
    val pos = App.buehne.position.collectAsState()
    val dauer = if (dauerMs > 0) dauerMs else song.dauerMs
    // Nur neu zeichnen, wenn ein Kästchen dazukommt.
    val voll by remember(dauer) { derivedStateOf { if (dauer > 0) ((pos.value * 20) / dauer).toInt().coerceIn(0, 20) else 0 } }
    Kaestchen(20, voll, Weiss, Modifier.fillMaxWidth(), hoehe = 5.dp)
}

/** Ein Spiel-Knopf: umrandet, [voll] = gefüllt. Gedrückt = umgekehrt. */
@Composable
private fun LeistenKnopf(modifier: Modifier, aufSchwarz: Boolean, voll: Boolean = false, beschreibung: String, onClick: () -> Unit, inhalt: @Composable (Color) -> Unit) {
    val quelle = remember { MutableInteractionSource() }
    val gedrueckt by quelle.collectIsPressedAsState()
    val gefuellt = voll != gedrueckt
    val vorne = if (aufSchwarz) Weiss else Schwarz
    val grund = if (aufSchwarz) Schwarz else Weiss
    val form = RoundedCornerShape(13.dp)
    Box(
        modifier.height(52.dp).clip(form).background(if (gefuellt) vorne else grund).border(3.dp, vorne, form)
            .clickable(interactionSource = quelle, indication = null, onClickLabel = beschreibung, onClick = onClick)
            .semantics { contentDescription = beschreibung },
        contentAlignment = Alignment.Center
    ) { inhalt(if (gefuellt) grund else vorne) }
}
