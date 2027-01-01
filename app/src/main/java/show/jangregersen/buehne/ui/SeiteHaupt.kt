package show.jangregersen.buehne.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.mutableIntStateOf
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
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.anderesSet
import show.jangregersen.buehne.daten.archivListe
import show.jangregersen.buehne.daten.dauerMs
import show.jangregersen.buehne.daten.schonImGig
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

const val REITER_SET = 0
const val REITER_ARCHIV = 1

/** Gewählter Reiter, solange die App läuft (die Seite selbst verschwindet, wenn eine andere oben liegt). */
object HauptZustand {
    var reiter by androidx.compose.runtime.mutableIntStateOf(REITER_SET)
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
    fun zumArchiv() { reiter = REITER_ARCHIV; archiv.zuBuchstaben(); archiv.kuenstler = false }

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

    /** Letztes Songende, auf das schon reagiert wurde. */
    var gesehenesEnde = 0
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
    // Der Reiter bleibt gewählt, auch wenn man kurz eine andere Seite öffnet (Einstellungen, Rückfrage).
    var reiter by HauptZustand::reiter
    var klappe by remember { mutableStateOf(false) }
    // Gibt es das aktive Set nicht mehr (z. B. gelöscht), aber ein gewähltes kommt danach: das zeigen
    // statt „Noch kein Set gewählt“ (21.11.).
    // Vorschau des Folge-Sets nur, solange es wirklich danach beginnt (sonst von selbst zurück).
    LaunchedEffect(z.setDanach) { if (z.setDanach == null) HauptZustand.folgeZeigen = false }
    val vorschau = HauptZustand.folgeZeigen && b.set(z.setDanach) != null
    val set = if (vorschau) b.set(z.setDanach) else b.set(z.setId) ?: b.set(z.setDanach)
    val gig = b.gigVonSet(set?.id)

    // 20.11. (Jan): Startet ein Song mit Text, geht der Text von selbst auf; am Songende kommt
    // man von selbst hierher zurück (BuehneSeite). Ohne Text bleibt die Set-Ansicht.
    LaunchedEffect(z.startNr) {
        if (z.startNr != HauptZustand.gesehenerStart) {
            HauptZustand.gesehenerStart = z.startNr
            val s = b.song(z.songId)
            if (z.spielt && !z.probe && z.pause == null && s != null && s.lyrics.isNotBlank()) navi.zurBuehne()
        }
    }

    // 30.12.: Spielt Jan ohne Set und hat noch keinen nächsten Song gewählt, geht nach dem Song das Archiv auf.
    LaunchedEffect(z.endeNr, z.songId) {
        if (z.endeNr != HauptZustand.gesehenesEnde) {
            HauptZustand.gesehenesEnde = z.endeNr
            // Ist das Archiv schon offen, bleibt es, wie es ist: Sonst tippt Jan gerade auf einen Song und trifft einen Buchstaben.
            if (z.setId == null && z.songId == null && reiter != REITER_ARCHIV) HauptZustand.zumArchiv()
        }
    }

    // 30.12. (Jan: „Ich verpasse manchmal Tonart und Kapo zum nächsten Song“): Ist ein Song zu Ende, steht statt der
    // Liste der nächste mit Kapo und Tonart da, riesig. Wann genau, sagt [HauptZustand.tafelGilt].
    // Ohne Set steht die Tafel schon, während der alte noch ausklingt.
    val folgt = if (z.klingtAus && set == null) folge(b, z) else null
    val bereit = if (folgt != null) folgt.song else b.song(z.songId)?.takeIf { !z.spielt && !z.probe && !App.buehne.angespielt() }
    val vorherSong = b.song(if (z.klingtAus) z.songId else z.nachSong)
    // Das Set, zu dem dieser Song gehört.
    val tafelSet = set ?: folgt?.folgeSet
    val tafel = bereit != null && !vorschau && HauptZustand.tafelGilt(mitSet = tafelSet != null, z)

    // Zurück schließt zuerst die Set-Klappe, dann die große Tafel, und führt vom Archiv zurück zum Set. Bei der Liste ist
    // Schluss (Navi.taste).
    BackHandler(enabled = klappe || reiter != REITER_SET || (tafel && tafelSet != null)) {
        when {
            klappe -> klappe = false
            reiter == REITER_SET -> HauptZustand.zurListe()
            !HauptZustand.archiv.feld -> HauptZustand.archiv.zuBuchstaben()
            else -> reiter = REITER_SET
        }
    }

    // 18.12. (gegen Fehlstarts): Öffnet Jan in einer Pause das Archiv, wartet der Countdown, bis er
    // wählt oder zum Set zurückgeht. 1.1.2027: Genauso, wenn er schon suchte, als der Song davor zu Ende ging.
    // Liegt das Archiv nur vergessen offen, läuft die Automatik normal weiter.
    val archivOffen = reiter == REITER_ARCHIV
    LaunchedEffect(archivOffen) { App.buehne.pauseHalten(archivOffen && App.buehne.zustand.value.pause != null) }
    LaunchedEffect(z.pause != null) {
        if (z.pause != null && archivOffen && SystemClock.elapsedRealtime() - HauptZustand.archivBeruehrt < ARCHIV_SUCHT_MS) App.buehne.pauseHalten(true)
    }
    // Eine Rückfrage und „Bearbeiten“ gehören noch zum Wählen: Die Pause wartet weiter (30.12.).
    // Vorher lief sie dort ab, und der alte nächste Song startete, während die Seite noch offen war.
    DisposableEffect(Unit) { onDispose { if (navi.oben !is Seite.Frage && navi.oben !is Seite.Editor) App.buehne.pauseHalten(false) } }
    // „Ohne Set spielen“ ist gewählt und beginnt nach diesem Song: das Archiv wählt schon frei.
    val archivSet = if (z.setDanach == OHNE_SET) null else set?.id

    Column(Modifier.fillMaxSize()) {
        // 18.12.: ohne Set (frei aus dem Archiv) heißt der Reiter „Ohne Set“.
        val ohneSet = set == null && !z.probe
        val freiZahl = App.buehne.tagesbuch.frei.collectAsState().value[OHNE_GIG].orEmpty().size
        val blick = HauptZustand.archiv
        val ober = when {
            archivOffen && blick.feld -> if (blick.kuenstler) "Songs nach Künstler" else "Songs nach Titel"
            archivOffen -> {
                val filter = blick.filter
                val n = remember(b.songs, blick.buchstabe, blick.kuenstler, filter.kapo, filter.tempo) {
                    b.songs.filter(filter::passt).map { ArchivSong(it, false) }.zuBuchstabe(blick.buchstabe, blick.kuenstler).size
                }
                "${filter.text ?: blick.buchstabe ?: "Alle"} · $n ${if (n == 1) "Song" else "Songs"}"
            }
            set != null && gig != null -> gig.name
            set != null -> "${set.eintraege.size} Songs"
            else -> "Ohne Set · heute $freiZahl gespielt"
        }
        HauptKopf(
            ober, set?.name ?: if (ohneSet) "Ohne Set" else "Set", reiter, klappe,
            onSet = { if (reiter != REITER_SET) { reiter = REITER_SET; klappe = false } else klappe = !klappe },
            // Steht dort „‹ A–Z“, führt er zurück zu den Buchstaben.
            onArchiv = { if (archivOffen) blick.zuBuchstaben() else HauptZustand.zumArchiv(); klappe = false },
            zuBuchstaben = archivOffen && !blick.feld,
            stand = if (reiter == REITER_SET && set != null && gig != null) "${set.eintraege.count { it.gespielt }} / ${set.eintraege.size}" to minuten(set.dauerMs(b, nurOffene = true)) else null
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                archivOffen -> ArchivBereich(navi, archivSet)
                bereit != null && tafel -> {
                    val platz = tafelSet?.eintraege?.indexOfFirst { it.songId == bereit.id }?.takeIf { it >= 0 }?.let { "${it + 1} / ${tafelSet.eintraege.size}" } ?: ""
                    Lautstaerketasten { }
                    // Hat gerade ein anderes Set angefangen, steht dessen Name dabei.
                    val neuesSet = tafelSet != null && z.nachSet != tafelSet.id
                    val rausSong = HauptZustand.tafelRaus?.takeIf { z.istRaus(it) }
                    NaechsterTafel(bereit, vorherSong, if (neuesSet) "${tafelSet?.name} beginnt" else platz,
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
                set == null -> KeinSet(navi) { HauptZustand.zumArchiv() }
                else -> SetBereich(navi, set.id)
            }
            if (klappe && reiter == REITER_SET) SetKlappe(navi) { klappe = false }
        }
        PlayerLeiste(navi, tafel = tafel && !archivOffen)
    }
}

// ── Kopf mit zwei Reitern ────────────────────────────────────────────────────

@Composable
private fun HauptKopf(ober: String, setName: String, reiter: Int, klappe: Boolean, onSet: () -> Unit, onArchiv: () -> Unit, zuBuchstaben: Boolean, stand: Pair<String, String>? = null) {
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
            Reiter(Modifier.weight(1.4f), reiter == REITER_SET, onSet) { f ->
                T(setName, titelStil(26.sp, f), Modifier.weight(1f, fill = false), zeilen = 1)
                Symbol(if (klappe) Sym.HOCH else Sym.RUNTER, f, 16.dp)
            }
            Reiter(Modifier.weight(1f), reiter == REITER_ARCHIV, onArchiv) { f ->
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
                    onTipp = { if (!jetzt) App.buehne.vorziehen(setId, s.id) }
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

/**
 * Kein Set (18.12.): Jan spielt frei aus dem Archiv, oder er wählt einen Gig. Liegt ein frei
 * gewählter Song bereit, steht er groß da (wie in der Setliste), darunter der Weg zum Archiv.
 */
@Composable
private fun KeinSet(navi: Navi, onArchiv: () -> Unit) {
    val b by App.ablage.stand.collectAsState()
    val z by App.buehne.zustand.collectAsState()
    val jetzt = b.song(z.songId)?.takeIf { !z.probe }
    val danach = b.song(z.danach?.takeIf { it.setId == null }?.songId)
    Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
        if (jetzt != null) {
            Etikett(if (z.spielt) "Ohne Set · läuft" else "Ohne Set · liegt bereit")
            Abstand(4.dp)
            PassenderTitel(jetzt.titel, { titelStil(it) }, 32)
            T(metaZeile(jetzt), textStil(17.sp), zeilen = 1)
            if (danach != null) {
                Abstand(12.dp)
                Etikett("Danach")
                PassenderTitel(danach.titel, { titelStil(it) }, 26)
            }
            Abstand(16.dp)
            T("Den nächsten Song wählst du im Archiv.", textStil(17.sp))
        } else {
            T("Kein Set gewählt.", titelStil(26.sp))
            Abstand(8.dp)
            T("Spiel frei aus dem Archiv, oder wähle einen Gig und darin ein Set.", textStil(17.sp))
        }
        Abstand(14.dp)
        TextKnopf("Zum Archiv", Modifier.fillMaxWidth(), Art.VOLL) { onArchiv() }
        Abstand(10.dp)
        TextKnopf("Zu den Gigs", Modifier.fillMaxWidth()) { navi.stapel.clear(); navi.stapel.add(Seite.Gigs) }
    }
}

/** Set wechseln: klappt unter dem Reiter auf. Tipp = dieses Set (läuft ein Song, erst danach). */
@Composable
private fun SetKlappe(navi: Navi, onZu: () -> Unit) {
    val b by App.ablage.stand.collectAsState()
    val z by App.buehne.zustand.collectAsState()
    // Ohne Set (18.12.): die Sets des Gigs, aus dem Jan kam, sonst die des heutigen Gigs (Rückweg).
    val heuteTag = java.time.LocalDate.now().toEpochDay()
    val gig = b.gigVonSet(z.setId) ?: b.gig(App.buehne.gigVorFrei) ?: b.gigs.firstOrNull { it.datum == heuteTag }
    val set = b.set(z.setId)
    val form = RoundedCornerShape(14.dp)
    BoxWithConstraints(Modifier.fillMaxSize().background(Weiss.copy(alpha = 0.8f)).tipp(onClick = onZu)) {
        // 30.12.: Bei drei Sets lagen die Knöpfe unten außerhalb. Die Zeilen teilen sich jetzt, was da ist.
        // Name links, Stand rechts, alles in einer Zeile.
        val sets = gig?.sets ?: emptyList()
        // Mehr Sets, als lesbar hinpassen: seitenweise, mit einer eigenen Zeile zum Weiterblättern.
        val passen = ((maxHeight - 122.dp) / 39.dp).toInt().coerceAtLeast(4)
        val proSeite = if (sets.size + 1 <= passen) sets.size.coerceAtLeast(1) else passen - 2
        val seiten = (sets.size + proSeite - 1) / proSeite
        var seite by remember { mutableIntStateOf((sets.indexOfFirst { it.id == z.setId }.coerceAtLeast(0)) / proSeite) }
        val zeilen = if (seiten > 1) passen else sets.size + 1
        val zeileH = ((maxHeight - 122.dp) / zeilen - 5.dp).coerceIn(30.dp, 52.dp)
        val titelSp = if (zeileH < 40.dp) 19.sp else 24.sp
        Column(
            Modifier.padding(10.dp).fillMaxWidth().clip(form).background(Weiss).border(3.dp, Schwarz, form).tipp { }.padding(vertical = 6.dp)
        ) {
            Etikett(if (gig != null) "Sets · ${gig.name}" else "Sets", Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
            sets.drop(seite * proSeite).take(proSeite).forEach { s ->
                val aktiv = s.id == z.setId
                val gesp = s.eintraege.count { it.gespielt }
                val text = when {
                    s.id == z.setDanach -> "nach diesem Song"
                    aktiv -> "$gesp von ${s.eintraege.size} gespielt"
                    gesp > 0 && gesp == s.eintraege.size -> "ganz gespielt"
                    gesp > 0 -> "$gesp von ${s.eintraege.size} · noch ${minuten(s.dauerMs(b, nurOffene = true))}"
                    else -> "${s.eintraege.size} ${if (s.eintraege.size == 1) "Song" else "Songs"} · ${minuten(s.dauerMs(b))}"
                }
                val f = if (aktiv) Weiss else Schwarz
                Row(
                    Modifier.padding(horizontal = 8.dp, vertical = 2.dp).fillMaxWidth().height(zeileH).clip(RoundedCornerShape(10.dp))
                        .background(if (aktiv) Schwarz else Weiss).tipp { App.buehne.setWaehlen(s.id); HauptZustand.folgeZeigen = App.buehne.zustand.value.setDanach == s.id; onZu() }.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    T(s.name, titelStil(titelSp, f).knapp(), Modifier.weight(1f), zeilen = 1)
                    T(text, textStil(15.sp, f).knapp(), zeilen = 1)
                    if (aktiv) Symbol(Sym.HAKEN, Weiss, 18.dp)
                }
                if (!aktiv) Linie(Modifier.padding(horizontal = 14.dp))
            }
            if (seiten > 1) {
                Row(
                    Modifier.padding(horizontal = 8.dp, vertical = 2.dp).fillMaxWidth().height(zeileH).clip(RoundedCornerShape(10.dp))
                        .tipp { seite = (seite + 1) % seiten }.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    T("Weitere Sets", titelStil(titelSp).knapp(), Modifier.weight(1f), zeilen = 1)
                    T("Seite ${seite + 1} von $seiten", textStil(15.sp).knapp(), zeilen = 1)
                    Symbol(Sym.RUNTER, Schwarz, 16.dp)
                }
                Linie(Modifier.padding(horizontal = 14.dp))
            }
            // 18.12. (Jan: „Songs ausschließlich aus dem Archiv heraus spielen“).
            if (gig != null && z.setId != null) {
                val ohne = z.setDanach == OHNE_SET
                Row(
                    Modifier.padding(horizontal = 8.dp, vertical = 2.dp).fillMaxWidth().height(zeileH).clip(RoundedCornerShape(10.dp))
                        .tipp { App.buehne.ohneSet(); if (!App.buehne.zustand.value.spielt) HauptZustand.zumArchiv(); onZu() }.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    T("Ohne Set spielen", titelStil(titelSp).knapp(), Modifier.weight(1f), zeilen = 1)
                    if (ohne) T("nach diesem Song", textStil(15.sp).knapp(), zeilen = 1)
                    Symbol(Sym.RECHTS, Schwarz, 16.dp)
                }
            }
            Row(Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (set != null) TextKnopf("Bearbeiten", Modifier.weight(1f), hoehe = 48.dp, groesse = 15.sp) { onZu(); navi.zu(Seite.SetBearbeiten(set.id)) }
                TextKnopf("Fußschalter", Modifier.weight(1.1f), hoehe = 48.dp, groesse = 15.sp) { onZu(); navi.zu(Seite.Fuss) }
                TextKnopf("Alle Gigs", Modifier.weight(0.9f), hoehe = 48.dp, groesse = 15.sp) {
                    onZu()
                    if (gig != null) navi.zumGig(gig.id) else { navi.stapel.clear(); navi.stapel.add(Seite.Gigs) }
                }
            }
        }
    }
}

// ── Reiter „Archiv“ ──────────────────────────────────────────────────────────

// 1.1.2027 (Jan: „songsuche ist auch fummelig“, „songs müssen während des spielens leicht hinzugefügt werden können“):
// Buchstabe, dann Titel: Der Song kommt als Nächstes, und das Archiv ist zu. Das Zeichen rechts ändert nur das Set,
// das Archiv bleibt offen: „+“ stellt den Song gleich hinter den laufenden, „−“ nimmt ihn heraus, egal in welchem Set
// des Gigs er steht. Grau ist nur, was heute schon gespielt ist (Haken), auch das kommt beim Tipp sofort (31.12.).
// Der Trichter neben „Alle“ zeigt alle Songs mit der Filterzeile darüber. Zurück zu den Buchstaben, ein gewählter Song
// oder der Reiter „Set“: Der Filter ist wieder aus.

@Composable
private fun ArchivBereich(navi: Navi, setId: Long?) {
    val b by App.ablage.stand.collectAsState()
    val z by App.buehne.zustand.collectAsState()
    val frei by App.buehne.tagesbuch.frei.collectAsState()
    val blick = HauptZustand.archiv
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
            blick, posten, "hauptarchiv${setId ?: 0}", Modifier.fillMaxSize(),
            leer = { T(if (b.songs.isEmpty()) "Noch keine Songs." else blick.leerText, titelStil(24.sp), Modifier.padding(18.dp)) }
        ) { p ->
            val s = p.song
            val wo = imGig[s.id]?.firstOrNull()
            SongZeile(
                s, when { s.id == z.songId && !z.probe -> ZeilenArt.JETZT; s.id == danachId -> ZeilenArt.DANACH; p.gespielt -> ZeilenArt.GESPIELT; else -> ZeilenArt.OFFEN },
                ARCHIV_ZEILE, 24, vorne = if (blick.kuenstler) s.interpret else wo?.setName ?: "", mitText = true,
                zeichen = when { setId == null || p.gespielt -> null; wo != null -> Zeichen.RAUS; else -> Zeichen.DAZU }, imArchiv = true,
                onZeichen = { if (setId != null) { if (wo != null) App.buehne.ausSetNehmen(setId, s.id) else App.buehne.insSet(setId, s.id) } },
                onLang = { navi.zu(Seite.Editor(s.id)) },
                onTipp = {
                    // Schon gewählt und noch einmal gesucht: Er meint diesen Song, die Wahl bleibt.
                    if (s.id != danachId) { if (setId != null) App.buehne.vorziehen(setId, s.id) else App.buehne.frei(s.id) }
                    nachDerWahl(navi)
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
    val z = App.buehne.zustand.value
    HauptZustand.reiter = REITER_SET
    HauptZustand.zurListe()
    if (z.spielt && App.ablage.jetzt.song(z.songId)?.lyrics?.isNotBlank() == true) navi.zurBuehne()
}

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
                        pause != null && z.pauseWartet -> if (HauptZustand.reiter == REITER_ARCHIV) "wartet, bis du wählst" else "wartet"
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
