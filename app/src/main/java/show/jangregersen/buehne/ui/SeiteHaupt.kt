package show.jangregersen.buehne.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import show.jangregersen.buehne.audio.TonAusgang
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import show.jangregersen.buehne.App
import show.jangregersen.buehne.daten.Eintrag
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.dauerMs
import show.jangregersen.buehne.daten.ersterOffener
import show.jangregersen.buehne.daten.hat
import show.jangregersen.buehne.daten.schonImGig
import show.jangregersen.buehne.daten.wiederholungsFrage
import show.jangregersen.buehne.daten.archivListe
import show.jangregersen.buehne.spiel.OHNE_SET
import show.jangregersen.buehne.spiel.folge
import show.jangregersen.buehne.spiel.kapoSchritt
import kotlin.math.abs

// ── Hauptbildschirm (15.11. abends, Jans Wunsch: Bedienung wie die alte App) ──
//
// Ein Bildschirm für den ganzen Abend: oben die Reiter „Set“ und „Archiv“, in der Mitte die
// Liste, unten immer die Player-Leiste. Optik wie Fassung 7 (Jan: „von den Textgrößen super“).
// Wischen nach rechts = kommt als Nächstes, nach links = ans Ende vom Set (wie in der alten App).
// Antippen wählt einen Song aus (21.11.), lang drücken öffnet seine Einstellungen; Play gibt es nur unten.
// Der Entwurf dazu liegt in entwuerfe/wie-alt/.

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
    /** Song, dessen Kapo und Tonart groß stehen sollen, weil Jan ihn gerade aus dem Archiv geholt hat. */
    var tafelFuer by androidx.compose.runtime.mutableStateOf<Long?>(null)
    /** Jan will statt der großen Tafel die Liste sehen: gilt für diesen Song nach diesem Songende. */
    var listeStatt by androidx.compose.runtime.mutableStateOf<Pair<Int, Long?>?>(null)

    /** Archiv aufmachen, immer beim Buchstabenfeld. */
    fun zumArchiv() { reiter = REITER_ARCHIV; archiv.feld = true }

    fun tafelZeigen(songId: Long) { tafelFuer = songId; listeStatt = null; reiter = REITER_SET }
    /** Letztes Songende, auf das schon reagiert wurde. */
    var gesehenesEnde = 0
}

/** Ungefähre Höhe der Player-Leiste: Hinweise erscheinen knapp darüber. */
val PLAYER_HOEHE = 160.dp

/** So weit muss der Finger waagerecht wandern, bis ein Wischen zählt. */
private val WISCH_SCHWELLE = 64.dp
/** So weit rückt die Zeile zur Seite, sobald das Wischen zählt (E-Ink: nur zwei Bilder, kein Gleiten). */
private val WISCH_VERSATZ = 170.dp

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

    // Zurück schließt zuerst die Set-Klappe bzw. führt vom Archiv zurück zum Set.
    BackHandler(enabled = klappe || reiter != REITER_SET) { if (klappe) klappe = false else if (!HauptZustand.archiv.feld) HauptZustand.archiv.feld = true else reiter = REITER_SET }

    // 30.12. (Jan: „Ich verpasse manchmal Tonart und Kapo zum nächsten Song“): Zwischen zwei Songs steht statt
    // der Liste der nächste Song mit Kapo und Tonart, riesig. „Liste“ holt die Liste, ein neuer Song die Tafel.
    // Beendet Jan einen Song selbst, steht die Tafel schon da, während er noch ausklingt.
    val folgt = if (z.klingtAus) folge(b, z) else null
    val bereit = if (folgt != null) folgt.song else b.song(z.songId)?.takeIf { !z.spielt && !z.probe && !App.buehne.angespielt() }
    val vorherSong = b.song(if (z.klingtAus) z.songId else z.nachSong)
    // Für welchen Moment „Liste“ gilt. Beim Ausklingen schon der danach, sonst wäre die Tafel gleich wieder da.
    val moment = (if (z.klingtAus) z.endeNr + 1 else z.endeNr) to bereit?.id
    val tafel = bereit != null && !vorschau && (vorherSong != null || HauptZustand.tafelFuer == bereit.id || set == null) &&
        HauptZustand.listeStatt != moment
    // Das Set, zu dem dieser Song gehört (beginnt danach ein anderes, ist es schon das).
    val tafelSet = if (folgt != null) folgt.folgeSet ?: set?.takeIf { !folgt.ohneSet } else set

    // 18.12. (gegen Fehlstarts): Öffnet Jan in einer Pause das Archiv, wartet der Countdown, bis er
    // wählt oder zum Set zurückgeht. War das Archiv schon offen, als die Pause begann, läuft die
    // Automatik normal weiter (sonst bliebe sie nach einem Wunsch aus dem Archiv einfach stehen).
    val archivOffen = reiter == REITER_ARCHIV
    LaunchedEffect(archivOffen) { App.buehne.pauseHalten(archivOffen && App.buehne.zustand.value.pause != null) }
    // Rückfrage („Nochmal spielen?“) und „Bearbeiten“ gehören noch zum Wählen: Die Pause wartet weiter (30.12.).
    // Vorher lief sie dort ab, und der alte nächste Song startete, während die Frage noch da stand.
    DisposableEffect(Unit) { onDispose { if (navi.oben !is Seite.Frage && navi.oben !is Seite.Editor) App.buehne.pauseHalten(false) } }
    // „Ohne Set spielen“ ist gewählt und beginnt nach diesem Song: das Archiv wählt schon frei.
    val archivSet = if (z.setDanach == OHNE_SET) null else set?.id

    Column(Modifier.fillMaxSize()) {
        // 18.12.: ohne Set (frei aus dem Archiv) heißt der Reiter „Ohne Set“.
        val ohneSet = set == null && !z.probe
        val freiZahl = App.buehne.tagesbuch.frei.collectAsState().value.size
        val ober = when {
            // Ein Filter, der noch an ist, steht immer da: sonst fehlen Songs, und niemand weiß warum.
            reiter == REITER_ARCHIV && filterText().isNotEmpty() -> filterText()
            reiter == REITER_ARCHIV && HauptZustand.archiv.feld -> "Womit fängt der Song an?"
            reiter == REITER_ARCHIV && (z.spielt || z.klingtAus || App.buehne.angespielt()) -> "Tipp = kommt danach"
            reiter == REITER_ARCHIV -> "Tipp = liegt bereit"
            set != null && gig != null -> "${gig.name} · ${set.eintraege.count { it.gespielt }} von ${set.eintraege.size} gespielt · noch ${minuten(set.dauerMs(b, nurOffene = true))}"
            set != null -> "${set.eintraege.size} Songs"
            else -> "Ohne Set · heute $freiZahl gespielt"
        }
        HauptKopf(
            ober, set?.name ?: if (ohneSet) "Ohne Set" else "Set", reiter, klappe,
            onSet = { if (reiter != REITER_SET) { reiter = REITER_SET; klappe = false } else klappe = !klappe },
            onArchiv = { HauptZustand.zumArchiv(); klappe = false }
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                reiter == REITER_ARCHIV -> ArchivBereich(navi, archivSet)
                bereit != null && tafel -> {
                    val platz = tafelSet?.eintraege?.indexOfFirst { it.songId == bereit.id }?.takeIf { it >= 0 }?.let { " · ${it + 1} / ${tafelSet.eintraege.size}" } ?: ""
                    Lautstaerketasten { }
                    // Hat gerade ein anderes Set angefangen, steht dessen Name dabei.
                    val neuesSet = tafelSet != null && vorherSong != null && (if (z.klingtAus) z.setId else z.nachSet) != tafelSet.id
                    NaechsterTafel(bereit, vorherSong, (if (neuesSet) "${tafelSet?.name} beginnt" else "Als Nächstes") + platz) {
                        if (set != null) TextKnopf("Liste", Modifier, Art.UMRISS, 40.dp, 16.sp, symbol = Sym.LISTE, radius = 10.dp) { HauptZustand.listeStatt = moment }
                    }
                }
                set == null -> KeinSet(navi) { HauptZustand.zumArchiv() }
                else -> SetBereich(navi, set.id)
            }
            if (klappe && reiter == REITER_SET) SetKlappe(navi) { klappe = false }
        }
        PlayerLeiste(navi)
    }
}

// ── Kopf mit zwei Reitern ────────────────────────────────────────────────────

@Composable
private fun HauptKopf(ober: String, setName: String, reiter: Int, klappe: Boolean, onSet: () -> Unit, onArchiv: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Schwarz).padding(start = 10.dp, end = 10.dp, top = 5.dp, bottom = 7.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Etikett(ober, Modifier.padding(start = 4.dp), Weiss)
        // 18.12.: zwei Reiter, immer an derselben Stelle: Set · Archiv (der Joker-Reiter ist weg,
        // das Archiv ist jetzt schnell genug).
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Reiter(Modifier.weight(1.4f), reiter == REITER_SET, onSet) { f ->
                T(setName, titelStil(26.sp, f), Modifier.weight(1f, fill = false), zeilen = 1)
                Symbol(if (klappe) Sym.HOCH else Sym.RUNTER, f, 16.dp)
            }
            Reiter(Modifier.weight(1f), reiter == REITER_ARCHIV, onArchiv) { f -> T("Archiv", titelStil(26.sp, f), zeilen = 1) }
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
    if (set.eintraege.isEmpty()) {
        Column(Modifier.padding(18.dp)) {
            T("Dieses Set ist noch leer.", titelStil(26.sp))
            Abstand(12.dp)
            TextKnopf("Songs dazu", Modifier.fillMaxWidth(), Art.VOLL, symbol = Sym.PLUS) { navi.zu(Seite.Archiv(set.id)) }
        }
        return
    }
    // 21.11. (Jan: "die alte App ist haushoch überlegen"): Die Setliste bleibt in ihrer Reihenfolge
    // wie in der alten App. Gespielte Songs bleiben an ihrem Platz und werden blass, der Song, der
    // jetzt dran ist, ist schwarz. Die Seite folgt ihm nur, wenn er sonst nicht zu sehen wäre.
    val folgeSet = b.set(z.setDanach)
    val laufendesSet = b.set(z.setId)
    // Vorschau: dieses Set beginnt erst nach dem laufenden Song (21.11.).
    val istVorschau = setId != z.setId
    // 18.12. Spontan-Songs (Jan: „zum Set hinzugefügt, aber danach verschwindet er einfach wieder“):
    // Im Archiv angetippt, stehen sie NICHT im Set. Hier erscheinen sie für dieses eine Mal mit „+“
    // an der Stelle, an der sie drankommen; nach dem Spielen sind sie wieder weg.
    val gastJetzt = z.songId?.takeIf { !istVorschau && z.setId == setId && !z.probe && !set.hat(it) }
    val gastDanach = z.danachIn(setId)?.takeIf { !set.hat(it) && it != gastJetzt }
    val gaeste = setOfNotNull(gastJetzt, gastDanach)
    val eintraege = remember(set.eintraege, gastJetzt, gastDanach, z.songId, istVorschau) {
        val l = set.eintraege.toMutableList()
        val offen = l.indexOfFirst { !it.gespielt }.let { if (it < 0) l.size else it }
        if (gastJetzt != null) l.add(offen, Eintrag(gastJetzt))
        if (gastDanach != null) {
            val nach = if (istVorschau) -1 else l.indexOfFirst { it.songId == z.songId }
            l.add(if (nach >= 0) nach + 1 else l.indexOfFirst { !it.gespielt }.let { if (it < 0) l.size else it }, Eintrag(gastDanach))
        }
        l.toList()
    }
    // Nummern wie in Jans Set: Spontan-Songs zählen nicht mit.
    val nummern = remember(eintraege, gaeste) { var n = 0; eintraege.map { if (it.songId in gaeste) "+" else "${++n}" } }
    // 5.12.: Schalter „Automatisch weiter“ am Set. Aus = die Pausen-Kästchen sind grau (wirken nicht).
    val mitAutomatik = set.automatik
    val jetztIndex = if (istVorschau) -1 else eintraege.indexOfFirst { it.songId == z.songId }
    val zeige = remember(setId, z.songId) { if (jetztIndex >= 0) Zeige(jetztIndex, nurWennVerdeckt = true) else null }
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
            eintraege = eintraege, zeilenHoehe = SET_ZEILE, modifier = Modifier.weight(1f), schluessel = "haupt$setId",
            zeige = zeige, fussHoehe = 0.dp, oben = 2.dp, seitenPunkte = true,
            fuss = { _, _, _, _, _ -> }
        ) { i, e ->
            val s = b.song(e.songId) ?: return@SeitenListe
            val jetzt = !istVorschau && e.songId == z.songId
            // Antippen (wie die alte App): Song auswählen. Er liegt dann bereit, Play startet ihn.
            // Läuft gerade ein Song, wird nichts abgebrochen: der angetippte kommt als Nächstes.
            // Gespielt: erst Rückfrage. Lang drücken: Einstellungen des Songs.
            val tippen = {
                when {
                    // Schon dran: große Tafel mit Kapo und Tonart, solange er nicht läuft (30.12., vorher nur ein Hinweis).
                    jetzt -> if (!App.buehne.angespielt()) HauptZustand.tafelZeigen(s.id)
                    e.gespielt -> einplanen(navi, setId, s, rechts = true)
                    else -> App.buehne.vorziehen(setId, s.id)
                }
            }
            val lang = { navi.zu(Seite.SongKarte(setId, s.id)) }
            val nr = nummern.getOrElse(i) { "${i + 1}" }
            key(e.songId) {
                when {
                    // Spontan-Song: kein Wischen, lang drücken = Song bearbeiten (er gehört zu keinem Set).
                    e.songId in gaeste -> SetZeile(nr, s, e, if (jetzt) SetArt.JETZT else SetArt.DANACH, mitAutomatik,
                        { if (jetzt && !App.buehne.angespielt()) HauptZustand.tafelZeigen(s.id) }, { navi.zu(Seite.Editor(s.id)) })
                    jetzt -> SetZeile(nr, s, e, SetArt.JETZT, mitAutomatik, tippen, lang)
                    e.gespielt -> WischZeile(e.songId, rechts = "NOCHMAL", links = null, onRechts = { einplanen(navi, setId, s, rechts = true) }, onLinks = {}) {
                        SetZeile(nr, s, e, SetArt.GESPIELT, mitAutomatik, tippen, lang)
                    }
                    else -> WischZeile(e.songId, rechts = "ALS NÄCHSTES", links = "ANS ENDE",
                        onRechts = { App.buehne.vorziehen(setId, s.id) }, onLinks = { App.buehne.ansEnde(setId, s.id) }) {
                        // 27.11.: Angetippt, während ein Song läuft = Schild DANACH, der Song bleibt an seinem Platz.
                        SetZeile(nr, s, e, if (e.songId == z.danachIn(setId)) SetArt.DANACH else SetArt.OFFEN, mitAutomatik, tippen, lang)
                    }
                }
            }
        }
    }
}

// ── Zeilen der Setliste (21.11., nach der alten App) ─────────────────────────
// Feste Schriftgrößen (nichts wird kleiner, zu Lange bekommen "…"). Oben der Titel groß, darunter
// Kapo · Tonart · Länge wie in der alten App, rechts daneben die Pause (Tipp = nächste Pause).
// 5 Songs pro Seite (Jan: lieber weniger Songs, dafür lesbar).

/** Höhe jeder Zeile im Reiter „Set“ (SeitenListe braucht eine feste Höhe). */
// 30.12.: 60 statt 63, gleiche Schrift. Über der Liste steht am Mudita noch die Statuszeile (36 dp), mit 63 passten nur noch vier Songs.
private val SET_ZEILE = 60.dp

private enum class SetArt { OFFEN, JETZT, GESPIELT, DANACH }


/** „Kapo 2 · G · 3:36“ wie die Meta-Zeile der alten App; ohne Kapo steht es ausdrücklich da. */
fun metaZeile(s: Song) = listOf(
    if (s.kapo > 0) "Kapo ${s.kapo}" else "ohne Kapo",
    s.tonart.trim(),
    if (s.dauerMs > 0) zeit(s.dauerMs) else ""
).filter { it.isNotBlank() }.joinToString(" · ")

/**
 * Eine Zeile der Setliste. JETZT = schwarz hinterlegt, GESPIELT = blass mit Haken, DANACH (27.11.) =
 * dicker Rahmen mit schwarzem Schild „DANACH“ oben links: angetippt, kommt als Nächstes, bleibt aber
 * an seinem Platz (Entwurf `entwuerfe/danach`).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SetZeile(nr: String, s: Song, e: Eintrag, art: SetArt, mitAutomatik: Boolean, onTipp: () -> Unit, onLang: () -> Unit) {
    val jetzt = art == SetArt.JETZT
    val gespielt = art == SetArt.GESPIELT
    val danach = art == SetArt.DANACH
    val vorne = when { jetzt -> Weiss; gespielt -> Grau; else -> Schwarz }
    val ansage = s.ansageVorher.isNotBlank() || s.ansageNachher.isNotBlank()
    val quelle = remember { MutableInteractionSource() }
    val form = RoundedCornerShape(12.dp)
    Box(Modifier.fillMaxWidth().height(SET_ZEILE)) {
        Row(
            Modifier.fillMaxSize()
                .then(when {
                    jetzt -> Modifier.padding(start = 6.dp, end = 12.dp, top = 1.dp, bottom = 1.dp).clip(form).background(Schwarz).semantics { contentDescription = "Jetzt dran" }
                    danach -> Modifier.padding(start = 6.dp, end = 12.dp, top = 1.dp, bottom = 1.dp).clip(form).border(3.dp, Schwarz, form).semantics { contentDescription = "Danach dran" }
                    else -> Modifier.padding(horizontal = 10.dp)
                })
                .combinedClickable(interactionSource = quelle, indication = null, onClick = onTipp, onLongClick = onLang)
                .padding(start = if (jetzt || danach) 12.dp else 8.dp, end = if (jetzt || danach) 8.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Links: Nummer (jetzt: weißes Kästchen), gespielt: Haken.
            Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) {
                when {
                    jetzt -> Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(Weiss), contentAlignment = Alignment.Center) {
                        T("$nr", titelStil(24.sp).knapp(), zeilen = 1, ueberlauf = TextOverflow.Visible)
                    }
                    gespielt -> Box(Modifier.size(26.dp).clip(RoundedCornerShape(13.dp)).border(2.dp, Grau, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) { Symbol(Sym.HAKEN, Grau, 13.dp) }
                    else -> T("$nr", titelStil(24.sp).knapp(), zeilen = 1, ueberlauf = TextOverflow.Visible)
                }
            }
            // Etwas nach oben gerückt, damit die Schilder unten nicht an den Rahmen stoßen.
            Column(Modifier.weight(1f).offset(y = (-1.5).dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                PassenderTitel(s.titel, { titelStil(it, vorne).knapp() }, 26)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // 27.11.: Hat der Song, der jetzt dran ist, eine Notiz, steht sie hier statt Kapo/Tonart/Länge
                    // (die stehen unten in der Leiste ohnehin).
                    val notizHier = jetzt && s.notiz.isNotBlank()
                    T(if (notizHier) s.notiz else metaZeile(s), textStil(16.sp, vorne, if (notizHier) FontWeight.Bold else FontWeight.SemiBold), Modifier.weight(1f, fill = false), zeilen = 1)
                    if (!gespielt) {
                        if (ansage) Symbol(Sym.MIKRO, vorne, 15.dp)
                        // Zeigt auch „■ Stopp“ (hält nach diesem Song an); grau, wenn die Automatik aus ist.
                        PausenKaestchen(s, vorne, kompakt = true, gilt = mitAutomatik)
                    }
                    if (danach) {
                        // 30.12.: Das Schild steht in der unteren Zeile. Auf der oberen Rahmenkante verdeckte es lange Titel.
                        Box(Modifier.clip(RoundedCornerShape(5.dp)).background(Schwarz).padding(horizontal = 6.dp)) {
                            T("DANACH", textStil(13.sp, Weiss, FontWeight.Bold).knapp(), zeilen = 1, ueberlauf = TextOverflow.Visible)
                        }
                    }
                }
            }
        }
        if (!jetzt && !danach) Linie(Modifier.align(Alignment.BottomCenter).padding(horizontal = 10.dp))
    }
}

/**
 * Wischen nach rechts oder links, wie in der alten App, aber für E-Ink: Die Zeile gleitet nicht
 * mit dem Finger, sondern springt einmal zur Seite, sobald das Wischen zählt; dahinter steht, was
 * beim Loslassen passiert. Nur klar waagerechtes Wischen zählt, ein Tipp bleibt ein Tipp.
 *
 * Gegen den Fehler der alten App ("trifft nach ein paar Mal den falschen Song"): Die Geste hängt
 * an [schluessel] (der Song-ID) und ruft die Aktionen immer in ihrer neuesten Fassung auf.
 */
@Composable
fun WischZeile(schluessel: Long, rechts: String?, links: String?, onRechts: () -> Unit, onLinks: () -> Unit, inhalt: @Composable () -> Unit) {
    var richtung by remember(schluessel) { mutableIntStateOf(0) }
    val r by rememberUpdatedState(onRechts)
    val l by rememberUpdatedState(onLinks)
    val rechtsAn by rememberUpdatedState(rechts != null)
    val linksAn by rememberUpdatedState(links != null)
    val schwelle = with(LocalDensity.current) { WISCH_SCHWELLE.toPx() }
    val slop = LocalViewConfiguration.current.touchSlop
    // 30.12.: wie beim Blättern, ein abrollender Finger bleibt ein Tipp.
    val wischAb = with(LocalDensity.current) { 20.dp.toPx() }
    Box(
        Modifier.fillMaxWidth().clipToBounds().pointerInput(schluessel) {
            awaitEachGesture {
                // Initial: Diese Zeile sieht den Finger vor ihren Knöpfen. Ist es ein Wischen,
                // verbraucht sie die Bewegung, dann löst kein Knopf darunter mehr aus.
                val runter = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var dx = 0f
                var dy = 0f
                var waagerecht = false
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    val c = ev.changes.firstOrNull { it.id == runter.id } ?: break
                    if (!c.pressed) {
                        if (waagerecht) {
                            c.consume()
                            val ri = richtung
                            richtung = 0
                            if (ri > 0) r() else if (ri < 0) l()
                        }
                        break
                    }
                    val d = c.positionChange()
                    dx += d.x; dy += d.y
                    if (!waagerecht) {
                        if (abs(dx) > wischAb && abs(dx) > abs(dy) * 1.5f) waagerecht = true
                        else if (abs(dy) > maxOf(slop * 2, wischAb)) break
                    }
                    if (waagerecht) {
                        c.consume()
                        val neu = when { dx > schwelle && rechtsAn -> 1; dx < -schwelle && linksAn -> -1; else -> 0 }
                        if (neu != richtung) richtung = neu
                    }
                }
                if (richtung != 0) richtung = 0
            }
        }
    ) {
        if (richtung != 0) {
            Row(
                Modifier.matchParentSize().background(Schwarz).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, if (richtung > 0) Alignment.Start else Alignment.End)
            ) {
                if (richtung > 0) { Symbol(Sym.RECHTS, Weiss, 16.dp); T(rechts ?: "", titelStil(22.sp, Weiss), zeilen = 1) }
                else { T(links ?: "", titelStil(22.sp, Weiss), zeilen = 1); Symbol(Sym.LINKS, Weiss, 16.dp) }
            }
        }
        val versatz = when { richtung > 0 -> WISCH_VERSATZ; richtung < 0 -> -WISCH_VERSATZ; else -> 0.dp }
        Box(Modifier.fillMaxWidth().offset(x = versatz).background(Weiss)) { inhalt() }
    }
}

/** Einplanen per Tipp oder Wischen, mit Rückfrage, wenn der Song heute schon gespielt wurde. [still] = ohne Band. */
private fun einplanen(navi: Navi, setId: Long, s: Song, rechts: Boolean, still: Boolean = false, danach: () -> Unit = {}) {
    val tun = { if (rechts) App.buehne.vorziehen(setId, s.id, still) else App.buehne.ansEnde(setId, s.id); danach() }
    val frage = App.ablage.jetzt.wiederholungsFrage(setId, s.id, App.buehne.tagesbuch.frei.value)
    if (frage == null) { tun(); return }
    navi.zu(Seite.Frage(
        if (rechts) "Nochmal spielen?" else "Nochmal einplanen?",
        "„${s.titel}“ $frage. Willst du ihn trotzdem ${if (rechts) "als Nächstes spielen" else "ans Ende vom Set setzen"}?",
        if (rechts) "Ja, als Nächstes" else "Ja, ans Ende"
    ) { navi.zurueck(); tun() })
}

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
            T(archivMeta(jetzt), textStil(17.sp), zeilen = 1)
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

// 18.12. (Jan: „Ich muss da schneller sein können“): offene Songs A–Z, „Heute gespielt“ gesammelt
// unten, ein Filter. Mit Set: Tipp = kommt als Nächstes; steht der Song nicht im Set, ist er ein
// Spontan-Song (das Set ändert sich nicht, danach steht er unter „Heute gespielt“). Ohne Set: Tipp
// legt den Song bereit bzw. danach bereit. Rechts an der Zeile steht, wo der Song heute steht: JETZT,
// DANACH oder sein Set (dann grau). 30.12.: Zuerst das große Buchstabenfeld, dann die Liste.

@Composable
private fun ArchivBereich(navi: Navi, setId: Long?) {
    val b by App.ablage.stand.collectAsState()
    val z by App.buehne.zustand.collectAsState()
    val frei by App.buehne.tagesbuch.frei.collectAsState()
    val (offen, gespielt) = b.archivListe(setId, frei) { passtFilter(it) }
    val imGig = if (setId != null) b.schonImGig(setId) else emptyMap()
    // Das Schild trägt nur ein gewählter Song, der auch wirklich als Nächster kommt.
    val danachId = z.danach?.songId?.takeIf { it == folge(b, z).song?.id }
    ArchivBlock(
        HauptZustand.archiv, archivPosten(offen, gespielt), b.songs, "hauptarchiv${setId ?: 0}${ArchivFilterZustand.kapo}${ArchivFilterZustand.tempo}",
        Modifier.fillMaxSize(),
        schild = { s ->
            val f = imGig[s.id]?.firstOrNull()
            when {
                s.id == z.songId && !z.probe -> Schild(if (z.spielt) "JETZT" else "BEREIT", true)
                s.id == danachId -> Schild("DANACH", true)
                f != null -> Schild(f.setName, false)
                else -> null
            }
        },
        leer = { T(if (b.songs.isEmpty()) "Noch keine Songs." else "Keine Songs mit diesem Filter.", titelStil(24.sp), Modifier.padding(18.dp)) },
        // Grau: steht schon in einem Set des Gigs (Jan 18.12.: „dann will ich, dass die ausgegraut werden“).
        // Was gerade dran ist oder danach kommt, bleibt schwarz.
        blass = { s -> imGig.containsKey(s.id) && s.id != z.songId && s.id != danachId },
        onLang = { s -> navi.zu(Seite.Editor(s.id)) }
    ) { s ->
        // Ein Tipp, kein Band über der Liste. Läuft ein Song, steht das Schild DANACH sofort am Song.
        // Läuft keiner, ist der gewählte gleich dran: Dann zeigt der Reiter „Set“ seinen Kapo und seine
        // Tonart ganz groß (30.12.), und Play sitzt darunter.
        val gewaehlt = { if (!App.buehne.angespielt()) HauptZustand.tafelZeigen(s.id) }
        if (setId != null) einplanen(navi, setId, s, rechts = true, still = true, danach = gewaehlt)
        else { App.buehne.frei(s.id); gewaehlt() }
    }
}

// ── Player-Leiste unten ──────────────────────────────────────────────────────

/** Schwarzer Balken unten: feste Höhen, damit nichts springt. */
@Composable
private fun PlayerLeiste(navi: Navi) {
    val b by App.ablage.stand.collectAsState()
    val z by App.buehne.zustand.collectAsState()
    val song = b.song(z.songId)
    val set = b.set(z.setId)
    // Nur "angefangen ja/nein" beobachten, nicht jede Position (sonst zeichnet die Leiste alle 200 ms neu).
    val pos = App.buehne.position.collectAsState()
    val angefangen by remember { derivedStateOf { pos.value > 0 } }
    val angespielt = z.spielt || angefangen
    val pause = z.pause
    val platz = set?.eintraege?.indexOfFirst { it.songId == song?.id }?.takeIf { it >= 0 }?.let { "${it + 1} / ${set.eintraege.size}" }
    val folge = folge(b, z)
    val danach = folge.song

    // 21.11. wie die alte App: oben der jetzige Song groß mit seiner Zeit, darunter "Danach: …".
    // Feste Schriftgrößen, feste Höhen, immer dieselben drei Knöpfe an derselben Stelle.
    Column(Modifier.fillMaxWidth().background(Schwarz).padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp)) {
        // Fortschritt als dünne Linie (nur solange der Song läuft; sonst bleibt der Platz leer).
        Box(Modifier.fillMaxWidth().height(5.dp)) {
            if (song != null && angespielt && pause == null) Fortschritt(song, z.dauerMs)
        }
        Abstand(2.dp)
        // Zeile 1: Zustand links, bei laufendem Song sein Kapo und seine Tonart klein rechts.
        Row(Modifier.fillMaxWidth().height(19.dp), verticalAlignment = Alignment.CenterVertically) {
            val fussStand by App.fuss.stand.collectAsState()
            val ton by App.buehne.ausgang.collectAsState()
            val fussDa = fussStand == show.jangregersen.buehne.fuss.FussFunk.Stand.VERBUNDEN
            val wort = when {
                song == null -> "Nichts bereit"
                // 18.12. (Jan): in der Pause klar sagen, ob sie von selbst weitergeht.
                pause != null && z.pauseWartet -> if (HauptZustand.reiter == REITER_ARCHIV) "Pause wartet, bis du wählst" else "Pause wartet"
                pause != null -> "${pause.art} · startet von selbst"
                z.probe -> "Probe"
                z.klingtAus -> "Klingt aus"
                else -> (if (z.spielt) "Läuft" else if (angefangen) "Angehalten" else "Bereit") + (platz?.takeIf { !angespielt || ton.art == TonAusgang.Art.USB }?.let { " · $it" } ?: "")
            } + if (fussDa && pause == null) " · Fuß" else "" // 30.12.: Fußschalter verbunden
            // 27.11.: Wohin der Ton geht. USB (der Adapter zur PA) steht klein hinter dem Zustand;
            // alles andere als weißes Schild daneben, damit es vor dem Start auffällt. Der Zustand
            // (Bereit/Läuft) bleibt immer stehen (am Gerät gesehen: das Schild hatte ihn verdrängt).
            // 18.12.: In der Pause nur der Zustand („startet von selbst“ wurde am Gerät abgeschnitten).
            if (song != null && pause == null && ton.art != TonAusgang.Art.USB) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Etikett(wort, Modifier.weight(1f, fill = false), Weiss)
                    Box(Modifier.clip(RoundedCornerShape(5.dp)).background(Weiss).padding(horizontal = 5.dp).semantics { contentDescription = ton.text }) {
                        T(ton.kurz, textStil(13.sp, Schwarz, FontWeight.Bold).knapp(), zeilen = 1, ueberlauf = TextOverflow.Visible)
                    }
                }
            } else Etikett(if (song != null && pause == null) "$wort · USB" else wort, Modifier.weight(1f), Weiss)
            if (song != null && angespielt && pause == null) T(kapoTonartText(song), titelStil(15.sp, Weiss).knapp(), Modifier.padding(start = 6.dp), zeilen = 1)
        }
        // Zeile 2: der jetzige Song groß, rechts seine Restzeit (bzw. Länge, in der Pause der Countdown).
        Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f).offset(y = (-2).dp)) {
                val ohneSong = when { z.setDurch != null -> "Set zu Ende"; set != null && set.eintraege.isNotEmpty() && set.eintraege.none { !it.gespielt } -> "Alle Songs gespielt"; set != null && set.eintraege.isEmpty() -> "Set ist leer"; set != null -> "Song antippen"; else -> "Song im Archiv wählen" }
                PassenderTitel(song?.titel ?: ohneSong, { titelStil(it, Weiss).knapp() }, 26)
            }
            if (song != null && pause != null) T(zeit(pause.restSek * 1000L), zeitStil(34.sp), zeilen = 1)
            else if (song != null) Restzeit(song, z.dauerMs, angespielt, 34.sp)
        }
        // Zeile 3 und 4 (30.12.): oben Kapo und Tonart für den nächsten Griff als Schild, darunter der Titel danach
        // über die ganze Breite (Jan: „Wenn der Danach-Song zu lang ist, ist er nicht erkennbar“). Liegt ein Song
        // bereit, ist das Schild seines; läuft einer, das des Songs danach. Weiß gefüllt: Kapo wandert oder gleich dran.
        Row(Modifier.fillMaxWidth().height(55.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (song != null) {
                val bereit = !angespielt && !z.probe
                val danachText = z.eingriffText ?: when {
                    danach == null && folge.ohneSet -> if (z.setDanach == OHNE_SET) "Ohne Set: im Archiv wählen" else "im Archiv wählen"
                    danach == null -> "Set-Ende"
                    z.setDanach == OHNE_SET -> "Ohne Set: ${danach.titel}"
                    folge.folgeSet != null -> "${folge.folgeSet.name}: ${danach.titel}"
                    else -> danach.titel
                }
                Column(Modifier.weight(1f)) {
                    Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (bereit) KapoSchild(song, auffaellig = true, aufSchwarz = true, hoehe = 29.dp, groesse = 21)
                        else {
                            Etikett("Danach", Modifier.weight(1f), Weiss)
                            if (danach != null) KapoSchild(danach, auffaellig = kapoSchritt(song, danach)?.wechsel == true, aufSchwarz = true, hoehe = 29.dp, groesse = 21)
                        }
                    }
                    Row(Modifier.fillMaxWidth().height(25.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (bereit) Etikett("Danach", farbe = Weiss)
                        // Die Schrift sitzt tief in ihrer Zeile: 3 dp hoch, sonst stößt sie an die Knöpfe.
                        Box(Modifier.weight(1f).offset(y = (-3).dp)) { PassenderTitel(danachText, { titelStil(it, Weiss).knapp() }, if (bereit) 20 else 22) }
                    }
                }
                // 8 s nach dem Antippen: zurücknehmen genau da, wo das Ergebnis steht (vorher ein Band über der Liste).
                if (z.rueckgaengig != null) TextKnopf("Rückgängig", Modifier, Art.UMRISS, 48.dp, 16.sp, radius = 12.dp) { App.buehne.rueckgaengig() }
            }
        }
        Abstand(4.dp)
        // Immer dieselben drei Knöpfe: Text · Play/Pause · Stopp. In der Pause zwischen zwei Songs
        // startet Play sofort und Stopp hält die Automatik an.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // 18.12. (Jan: „aus dem Automodus schnell herauskommen, für eine Ansage oder was anderes“):
            // In der Pause wird der linke Knopf zu „Anderer Song“ (Archiv, der Countdown wartet).
            // Rechts „Anhalten“ hält die Automatik an, der nächste Song bleibt bereit.
            if (pause != null) {
                LeistenKnopf(Modifier.weight(1f), beschreibung = "Anderer Song", onClick = { HauptZustand.zumArchiv(); App.buehne.pauseHalten(true); navi.zurSetliste() }) { f ->
                    T("Anderer", textStil(15.sp, f, FontWeight.Bold), zeilen = 1)
                    T("Song", textStil(15.sp, f, FontWeight.Bold), zeilen = 1)
                }
            } else {
                val textDa = song?.lyrics?.isNotBlank() == true
                LeistenKnopf(Modifier.weight(1f), beschreibung = "Text zeigen", aktiv = textDa, onClick = { navi.zurBuehne() }) { f ->
                    Symbol(Sym.ZEILEN, f, 20.dp)
                    T(if (song != null && song.lyrics.isBlank()) "Kein Text" else "Text", textStil(15.sp, f, FontWeight.Bold), zeilen = 1)
                }
            }
            val spielbar = pause != null || song != null || set?.eintraege?.any { !it.gespielt } == true
            LeistenKnopf(Modifier.weight(1.5f), voll = true, aktiv = spielbar,
                beschreibung = when { pause != null -> "Jetzt starten"; z.spielt -> "Pause"; else -> "Abspielen" },
                onClick = { if (pause != null) App.buehne.pauseUeberspringen() else App.buehne.playPause() }) { f ->
                Symbol(if (z.spielt && pause == null) Sym.PAUSE else Sym.PLAY, f, 26.dp)
                if (pause != null) T("Jetzt starten", textStil(14.sp, f, FontWeight.Bold), zeilen = 1)
            }
            // Stopp: anhalten und an den Anfang, der Song bleibt dran (20.11.); in der Pause: Automatik anhalten.
            // 12.12. (Jan): ein Tipp genügt (vorher seit 27.11. zwei Tipps mit „Nochmal tippen“).
            val stoppbar = angespielt || pause != null || z.probe
            LeistenKnopf(Modifier.weight(1f), voll = false, aktiv = stoppbar,
                beschreibung = if (pause != null) "Anhalten" else "Stopp",
                onClick = { App.buehne.stoppTipp() }) { f ->
                if (stoppbar) Symbol(Sym.STOP, f, 18.dp) else StoppLeer(f)
                T(if (pause != null) "Anhalten" else "Stopp", textStil(15.sp, f, FontWeight.Bold), zeilen = 1)
            }
        }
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

/** Knopf auf schwarzem Grund: weiß umrandet, [voll] = weiß gefüllt. Gedrückt = umgekehrt. */
@Composable
private fun LeistenKnopf(modifier: Modifier, voll: Boolean = false, aktiv: Boolean = true, beschreibung: String, onClick: () -> Unit, inhalt: @Composable ColumnScope.(Color) -> Unit) {
    val quelle = remember { MutableInteractionSource() }
    val gedrueckt by quelle.collectIsPressedAsState()
    val hell = voll != gedrueckt
    // 30.12. (Jan: „Der Kontrast der unteren Knöpfe am Rand im Player ist nicht gut“): kein Grau mehr auf
    // Schwarz. Was gerade nichts tut, ist genauso weiß beschriftet und hat nur einen dünnen Rand.
    val form = RoundedCornerShape(13.dp)
    Column(
        modifier.height(54.dp).clip(form).background(if (hell && aktiv) Weiss else Schwarz).border(if (aktiv) 3.dp else 1.5.dp, Weiss, form)
            .clickable(interactionSource = quelle, indication = null, enabled = aktiv, onClickLabel = beschreibung, onClick = onClick)
            .semantics { contentDescription = beschreibung },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) { inhalt(if (hell && aktiv) Schwarz else Weiss) }
}
