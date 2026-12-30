package show.jangregersen.buehne.spiel

import android.app.Application
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import show.jangregersen.buehne.audio.AUSBLENDEN_ENDE_MS
import show.jangregersen.buehne.audio.TonAusgang
import show.jangregersen.buehne.audio.Engine
import show.jangregersen.buehne.audio.Spuren
import show.jangregersen.buehne.audio.Stille
import show.jangregersen.buehne.audio.Warnton
import show.jangregersen.buehne.daten.Ablage
import show.jangregersen.buehne.daten.weiterNach
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.pauseDanach
import show.jangregersen.buehne.daten.eintragAendern
import show.jangregersen.buehne.daten.ersterOffener
import show.jangregersen.buehne.daten.kommtNach
import show.jangregersen.buehne.daten.setMit
import show.jangregersen.buehne.daten.setAendern
import show.jangregersen.buehne.daten.einplanen
import show.jangregersen.buehne.daten.ansEnde
import show.jangregersen.buehne.daten.hakenWeg
import show.jangregersen.buehne.daten.gigAendern
import show.jangregersen.buehne.daten.spielTag
import show.jangregersen.buehne.daten.letzterSpieltag
import show.jangregersen.buehne.fuss.Tat
import show.jangregersen.buehne.mitspieler.Bericht
import show.jangregersen.buehne.mitspieler.Teiledatei
import java.io.File

private const val TAG = "Buehne"

/**
 * Platzhalter für [Buehne.Zustand.setDanach] (18.12.): Nach dem laufenden Song geht es ohne Set
 * weiter, Jan spielt dann frei aus dem Archiv. Echte Nummern beginnen bei 1.
 */
const val OHNE_SET = 0L

/** Heutiger Spieltag (bis 6 Uhr morgens zählt der Vortag). */
fun heute(): Long = spielTag(java.time.LocalDateTime.now())

/**
 * So lange nach dem letzten Ton oder Antippen gilt die Show noch als laufend (21.11.): Bildschirm
 * bleibt an, Lautstärke und „Bitte nicht stören“ bleiben, die Tonausgabe bleibt wach. Deckt lange
 * Ansagen und eine normale Set-Pause ab. Danach darf der Mudita wieder schlafen (Akku).
 */
private const val SHOW_NACHLAUF_MS = 60 * 60_000L
/** Ist TrikTrak nicht zu sehen (Home gedrückt, Bildschirm von Hand aus), endet die Show schneller. */
private const val SHOW_NACHLAUF_VERSTECKT_MS = 15 * 60_000L

/** „Noch nie“ für [Buehne.letzteAktion]: weit genug zurück, dass jede Nachlaufzeit abgelaufen ist. */
private const val NIE = Long.MIN_VALUE / 4

/** So lange wartet der Stopp-Knopf auf den zweiten Tipp, während ein Song läuft (27.11.). */
private const val STOPP_SCHARF_MS = 4000L

/**
 * Herz der App: welcher Song liegt bereit oder läuft, welches Set ist aktiv, und die
 * Show-Automatik zwischen den Songs. Lebt in der Application (nicht in einer Activity), damit
 * Bildschirmwechsel die Wiedergabe nie berühren. Ein Vordergrund-Dienst hält den Prozess
 * am Leben, solange gespielt wird.
 */
class Buehne(private val app: Application, private val ablage: Ablage) {

    data class Pause(
        val restSek: Int,
        val gesamtSek: Int,
        /** "Ansage" oder "Pause". */
        val art: String,
        val beschreibung: String
    )

    data class Zustand(
        val songId: Long? = null,
        val setId: Long? = null,
        val spielt: Boolean = false,
        val dauerMs: Long = 0,
        val pause: Pause? = null,
        /** Song läuft außerhalb eines Sets (Probehören zu Hause). */
        val probe: Boolean = false,
        val fehler: String? = null,
        val hinweis: String? = null,
        /** Bleibender Hinweis auf der Bühne nach dem letzten Song eines Sets, bis wieder gespielt wird. */
        val setDurch: String? = null,
        /** Set, das nach dem laufenden Song beginnt (gewählt, während ein Song lief). */
        val setDanach: Long? = null,
        /** Hinweis mit Knopf "Rückgängig" nach dem Antippen eines Songs (verschwindet nach 8 s). */
        val rueckgaengig: String? = null,
        /** Zählt jeden frischen Start eines Set-Songs (ab 0:00). Der Hauptbildschirm öffnet dann den Text (20.11.). */
        val startNr: Int = 0,
        /** Stopp wurde einmal getippt, während der Song läuft: der nächste Tipp hält an (27.11.). */
        val stoppScharf: Boolean = false,
        /**
         * Song mit dem Schild DANACH (27.11., statt Umsortieren): angetippt, während ein Song lief.
         * Er bleibt an seinem Platz im Set und kommt als Nächstes; danach geht es mit dem ersten
         * offenen Song von oben weiter. Ein Schild auf einmal.
         */
        val danach: Wahl? = null,
        /** Die Pause zwischen zwei Songs wartet, solange Jan im Archiv sucht (18.12., gegen Fehlstarts). */
        val pauseWartet: Boolean = false,
        /** Vom Fußschalter bestellter Sprung oder Schleife, bis er vorbei ist (30.12.). */
        val eingriff: Eingriff? = null,
        /** Band stumm, der Click läuft weiter (30.12.). */
        val bandWeg: Boolean = false,
        /** Warum ein Tritt nichts tun konnte, ein paar Sekunden lang. Steht unten, nie über dem Liedtext. */
        val fussMeldung: String? = null
    ) {
        /** Steht statt „Danach“, solange etwas davon gilt. */
        val eingriffText: String? get() = fussMeldung ?: listOfNotNull(if (bandWeg) "Band weg" else null, eingriff?.text).joinToString(" · ").ifEmpty { null }
        /** Song mit dem Schild in [setId] (null = ohne Set, frei aus dem Archiv), sonst null. */
        fun danachIn(setId: Long?): Long? = danach?.takeIf { it.setId == setId }?.songId
        /** Ohne Set: Jan spielt frei aus dem Archiv (18.12.). Probehören zählt nicht. */
        val frei: Boolean get() = setId == null && !probe
    }

    data class Eingriff(val tat: Tat, val name: String) {
        val text: String get() = when (tat) {
            Tat.SCHLEIFE -> "Im Kreis: $name"
            Tat.NOCHMAL -> "Gleich nochmal: $name"
            else -> "Gleich: $name"
        }
    }

    /** Song mit dem Schild DANACH; [setId] null = frei aus dem Archiv. */
    data class Wahl(val setId: Long?, val songId: Long)

    /** Stand vor dem letzten Antippen, für "Rückgängig". */
    /**
     * Stand vor dem letzten Antippen, für "Rückgängig". Seit 18.12. alle Sets des Gigs ([sets]): Ein
     * Song, der aus einem anderen Set herübergezogen ist, muss dorthin zurück.
     */
    private class Vorher(val setId: Long, val sets: List<show.jangregersen.buehne.daten.SetListe>, val songId: Long?, val laeuft: Boolean, val songIdDanach: Long?, val danach: Wahl? = null)

    /** Alle Sets des Gigs von [setId], so wie sie jetzt sind (für [Vorher]). */
    private fun gigStand(setId: Long) = ablage.jetzt.gigVonSet(setId)?.sets
    private var vorher: Vorher? = null
    private var rueckJob: Job? = null

    private val engine = Engine(app)
    private val haupt = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _zustand = MutableStateFlow(Zustand())
    val zustand: StateFlow<Zustand> = _zustand.asStateFlow()

    /** Wiedergabeposition, alle 200 ms aktualisiert. Bewusst getrennt vom Zustand. */
    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position.asStateFlow()

    private var pauseJob: Job? = null
    private var hinweisJob: Job? = null
    private var scharfJob: Job? = null

    /** Wohin der Ton gerade geht (27.11.), jede Sekunde im Takt geprüft. */
    private val _ausgang = MutableStateFlow(TonAusgang.Stand(TonAusgang.Art.LAUTSPRECHER, ""))
    val ausgang: StateFlow<TonAusgang.Stand> = _ausgang.asStateFlow()
    private var endeBehandelt = false
    /** Song, der vor dem Probehören bereitlag. */
    private var vorProbe: Long? = null

    val engineZumAnhoeren: Engine get() = engine

    /** Show läuft: ein Set ist aktiv und es wurde in der letzten Stunde gespielt oder getippt (21.11.). */
    private val _show = MutableStateFlow(false)
    val showLaeuft: StateFlow<Boolean> = _show.asStateFlow()
    /**
     * Zeitpunkt des letzten Tons oder Tipps in einer laufenden Show. Beim Start „nie“ (27.11.): Vorher
     * zählte schon das Öffnen der App als Show, und „Bitte nicht stören“ blieb danach 15 min an, auch
     * wenn Jan TrikTrak nur kurz angesehen hatte (Anrufe kamen stumm an).
     */
    @Volatile private var letzteAktion = NIE
    private var dienstLaeuft = false

    /** TrikTrak ist gerade zu sehen (MainActivity onStart/onStop). */
    @Volatile var sichtbar = false

    /**
     * Jan hat den Bildschirm berührt oder die App geöffnet (MainActivity). Verlängert nur eine Show,
     * die schon läuft (nach dem ersten Song oder in der Set-Pause). Anfangen kann sie nur mit Ton.
     */
    fun beruehrt() { if (_show.value) letzteAktion = SystemClock.elapsedRealtime() }

    /**
     * Zuletzt gewähltes Set (21.11., Jan: nach einem Neustart hieß es „Noch kein Set gewählt“).
     * Steht in einer kleinen Datei, nicht im Bestand; beim Start liegt dieses Set wieder bereit.
     */
    private val merkDatei: File get() = File(app.filesDir, if (ablage.testmodus) "letztes-set-test.txt" else "letztes-set.txt")
    private var gemerktesSet: Long? = null

    /** Haken-Tage pro Gig und heute frei gespielte Songs (18.12.). */
    val tagesbuch = Tagesbuch(File(app.filesDir, if (ablage.testmodus) "tagesbuch-test.txt" else "tagesbuch.txt"))
    private var letzteTagPruefung = 0L
    /** Position beim Stopp-Tipp, fürs Protokoll (nach dem Ausblenden steht die Engine schon auf 0). */
    private var stoppPosMs: Long? = null

    init {
        engine.onFehler = { text -> _zustand.update { it.copy(fehler = text) } }
        // „frei:<tag>“ = Jan hat bewusst ohne Set gespielt (18.12.); sonst die Nummer des letzten Sets.
        runCatching { merkDatei.readText().trim().toLong() }.getOrNull()
            ?.takeIf { ablage.jetzt.set(it) != null }
            ?.let { runCatching { setWaehlen(it) }.onFailure { e -> Log.w(TAG, "Letztes Set: ${e.message}") } }
        gemerktesSet = _zustand.value.setId
        if (ablage.aufgeraeumt > 0) {
            val zusammen = if (ablage.aufgeraeumt == 1) "Ein doppelter Song ist zusammengelegt." else "${ablage.aufgeraeumt} doppelte Songs sind zusammengelegt."
            // Hat setWaehlen schon „Neuer Tag …“ gemeldet, steht das dahinter.
            hinweis(listOfNotNull("$zusammen Jeder Song steht jetzt nur noch einmal pro Gig.", _zustand.value.hinweis).joinToString(" "))
        }
        haupt.launch {
            while (true) {
                takt()
                // Akku (21.11.): nur während Song oder Pause fünfmal pro Sekunde nachsehen, sonst einmal.
                val z = _zustand.value
                delay(if (z.spielt || z.pause != null) 200 else 1000)
            }
        }
    }

    private fun showPruefen(z: Zustand) {
        val jetzt = SystemClock.elapsedRealtime()
        val laeuft = z.spielt || z.pause != null
        if (laeuft) letzteAktion = jetzt
        // Ohne Set (frei aus dem Archiv, 18.12.) hält die Show genauso nach wie mit Set.
        val setDa = (z.setId != null && ablage.jetzt.set(z.setId) != null) || (z.frei && z.songId != null)
        val an = laeuft || (setDa && jetzt - letzteAktion < if (sichtbar) SHOW_NACHLAUF_MS else SHOW_NACHLAUF_VERSTECKT_MS)
        if (an != _show.value) _show.value = an
        if (an) Stille.an() else Stille.aus()
        // Der Dienst hält den Prozess auch in der Set-Pause am Leben, nicht nur während ein Song läuft.
        if (an && !dienstLaeuft) dienstAn() else if (!an && dienstLaeuft) dienstAus()
    }

    // ── Takt: Position, Songende ─────────────────────────────────────────────

    private fun takt() {
        val z = _zustand.value
        showPruefen(z)
        runCatching { TonAusgang.bestimmen(app, engine.geroutet ?: Stille.geroutet) }.getOrNull()
            ?.let { if (it != _ausgang.value) _ausgang.value = it }
        // Stopp „scharf“ gilt nur, solange der Song läuft (Songende, Pause-Knopf usw. nehmen es zurück).
        if (z.stoppScharf && !z.spielt) { scharfJob?.cancel(); _zustand.update { it.copy(stoppScharf = false) } }
        if (z.setId != null && z.setId != gemerktesSet && !z.probe) {
            gemerktesSet = z.setId
            runCatching { merkDatei.writeText(z.setId.toString()) }
        }
        if (engine.hatSpuren) {
            _position.value = engine.positionMs
            // Sprung vorbei oder abgebrochen (Stopp, neuer Song), Band wieder da: Anzeige zurück.
            if (z.eingriff != null && !engine.nahtOffen) _zustand.update { it.copy(eingriff = null) }
            if (z.bandWeg && engine.bandDa) _zustand.update { it.copy(bandWeg = false) }
            val d = engine.dauerMs
            if (d > 0 && d != z.dauerMs) _zustand.update { it.copy(dauerMs = d) }
        }
        if (z.pause == null && z.spielt && engine.istZuEnde && !endeBehandelt) {
            endeBehandelt = true
            songEnde()
            return
        }
        if (z.pause != null || z.spielt) return
        // Einmal pro Minute: Ist ein neuer Tag angebrochen, sind die Haken von gestern weg (18.12.).
        val uhr = SystemClock.elapsedRealtime()
        if (uhr - letzteTagPruefung > 60_000L) {
            letzteTagPruefung = uhr
            tagesbuch.tagPruefen(heute())
            if (!angespielt()) hakenPruefen(z.setId)
        }
        val b = ablage.jetzt
        // Song wurde gelöscht oder aus dem Set genommen, während er nur bereit lag.
        if (z.songId != null && b.song(z.songId) == null) {
            engine.entladen(); _position.value = 0
            _zustand.update { it.copy(songId = null, dauerMs = 0) }
            return
        }
        // Set wurde gewählt, als es noch leer war, und hat inzwischen Songs: ersten bereitlegen.
        if (z.setId != null && z.songId == null && !z.probe) {
            val erster = b.set(z.setId)?.ersterOffener() ?: return
            b.song(erster.songId)?.let { laden(it, z.setId) }
        }
    }

    private fun songEnde(art: String = "zu Ende") {
        val z = _zustand.value
        val songId = z.songId ?: return
        val setId = z.setId
        if (z.probe) {
            engine.stop(); _position.value = 0
            _zustand.update { it.copy(spielt = false) }
            dienstAus()
            return
        }
        if (setId == null) { freiFertig(art); return }
        protokoll(art, songId, setId, if (art == "zu Ende") null else engine.positionMs)
        abhaken(setId, songId)
        if (setDanachBeginnen()) return
        val b = ablage.jetzt
        val set = b.set(setId) ?: return
        val fertig = b.song(songId)
        // 5.12.: Schalter „Automatisch weiter“ am Set; ein Song auf „Stopp“ hält trotzdem an.
        val weiter = set.weiterNach(fertig)
        // 18.12.: Der nächste kann ein Spontan-Song sein (im Archiv angetippt, steht nicht im Set).
        val naechster = set.kommtNach(songId, _zustand.value.danachIn(setId))
        if (naechster == null) {
            setFertig(setId)
            return
        }
        val kommt = b.song(naechster) ?: return
        if (!weiter) {
            laden(kommt, setId)
            _zustand.update { it.copy(spielt = false) }
        } else {
            if (fertig != null) automatik(fertig, kommt, setId) else { laden(kommt, setId); abspielen() }
        }
    }

    /**
     * Haken für [songId], und der Gig merkt sich den Spieltag (für „Neuer Tag, neue Haken“). Ein
     * Spontan-Song (18.12.) bekommt den Haken in dem Set des Gigs, in dem er steht; steht er in keinem,
     * merkt ihn das Tagesbuch. So steht er im Archiv unter „Heute gespielt“, und das Set bleibt, wie es war.
     */
    private fun abhaken(setId: Long, songId: Long) {
        val wo = ablage.jetzt.setMit(setId, songId)
        if (wo != null) ablage.aendern { it.eintragAendern(wo, songId) { e -> e.copy(gespielt = true) } }
        else tagesbuch.freiGespielt(songId, heute())
        ablage.jetzt.gigVonSet(setId)?.let { tagesbuch.gigGespielt(it.id, heute()) }
    }

    /**
     * Ein frei gespielter Song (ohne Set, 18.12.) ist fertig: Er steht im Archiv unter „Heute
     * gespielt“. Hat Jan schon den nächsten angetippt, liegt der bereit (startet nicht von selbst).
     */
    private fun freiFertig(art: String) {
        val z = _zustand.value
        val songId = z.songId ?: return
        protokoll(art, songId, null, if (art == "zu Ende") null else (stoppPosMs ?: engine.positionMs))
        stoppPosMs = null
        tagesbuch.freiGespielt(songId, heute())
        engine.stop(); _position.value = 0
        _zustand.update { it.copy(spielt = false) }
        if (setDanachBeginnen()) return
        val kommt = ablage.jetzt.song(z.danachIn(null))
        if (kommt != null) laden(kommt, null, frei = true)
        else { engine.entladen(); _zustand.update { it.copy(songId = null, dauerMs = 0, danach = null) } }
        dienstAus()
    }

    /**
     * Neuer Tag, neue Haken (18.12., Jan spielt „Janni“ an mehreren Tagen): Wurde in diesem Gig
     * zuletzt an einem früheren Tag gespielt, sind alle seine Songs wieder offen. Ist der Tag noch
     * nicht gemerkt (vor dieser Fassung), gilt das Abend-Protokoll.
     */
    private fun hakenPruefen(setId: Long?) {
        val gig = ablage.jetzt.gigVonSet(setId) ?: return
        if (gig.sets.none { s -> s.eintraege.any { it.gespielt } }) return
        val tag = tagesbuch.tag(gig.id)
            ?: letzterSpieltag(protokollZeilen(), gig.name)?.also { tagesbuch.gigGespielt(gig.id, it) }
            ?: return
        if (tag >= heute()) return
        ablage.aendern { it.hakenWeg(gig.id) }
        hinweis("Neuer Tag: In „${gig.name}“ sind alle Songs wieder offen.")
    }

    private fun protokollZeilen(): List<String> =
        runCatching { File(app.filesDir, if (ablage.testmodus) "protokoll-test.txt" else "protokoll.txt").readLines() }.getOrDefault(emptyList())

    /**
     * Ohne Set (18.12., Jan: „Songs ausschließlich aus dem Archiv heraus spielen“): Tipp im Archiv.
     * Läuft ein Song, liegt der angetippte danach bereit (Schild DANACH, er startet nicht von selbst).
     * Sonst liegt er sofort bereit. Ein neuer Tipp ersetzt die Wahl.
     */
    fun frei(songId: Long) {
        val z = _zustand.value
        if (z.probe) { hinweis("Erst das Probehören beenden."); return }
        val song = ablage.jetzt.song(songId) ?: return
        if (songId == z.songId && z.setId == null) { hinweis("„${song.titel}“ ist schon dran."); return }
        if (angespielt()) {
            _zustand.update { it.copy(danach = Wahl(null, songId)) }
            // 18.12.: kein Hinweis über der Liste, das Schild DANACH am Song und die Leiste zeigen es.
        } else {
            laden(song, null, frei = true)
            _zustand.update { it.copy(setDurch = null, setDanach = null, danach = null) }
            // 18.12.: kein Hinweis über der Liste, das Schild BEREIT am Song zeigt es.
        }
    }

    /** Set-Klappe „Ohne Set“: Jan spielt frei aus dem Archiv. Läuft gerade ein Song, erst danach. */
    fun ohneSet() {
        val z = _zustand.value
        if (z.probe) { hinweis("Erst das Probehören beenden."); return }
        if (z.setId == null) { _zustand.update { it.copy(setDanach = null) }; return }
        if (z.spielt) {
            _zustand.update { it.copy(setDanach = OHNE_SET) }
            hinweis("Nach diesem Song spielst du ohne Set, frei aus dem Archiv.")
            return
        }
        ohneSetJetzt()
        hinweis("Ohne Set: Tipp im Archiv legt einen Song bereit.")
    }

    /** Aus welchem Gig Jan ins freie Spielen ging: die Set-Klappe zeigt dessen Sets für den Rückweg. */
    var gigVorFrei: Long? = null
        private set

    private fun ohneSetJetzt() {
        ablage.jetzt.gigVonSet(_zustand.value.setId)?.let { gigVorFrei = it.id }
        pauseJob?.cancel(); engine.notizStoppen()
        engine.stop(); engine.entladen(); _position.value = 0
        val wahl = _zustand.value.danachIn(null)
        _zustand.update { it.copy(setId = null, songId = null, dauerMs = 0, spielt = false, pause = null, pauseWartet = false, setDanach = null, setDurch = null, danach = it.danach?.takeIf { d -> d.setId == null }, probe = false) }
        gemerktesSet = null
        runCatching { merkDatei.writeText("frei:${heute()}") }
        ablage.jetzt.song(wahl)?.let { laden(it, null, frei = true) }
    }

    /** Archiv offen in der Pause zwischen zwei Songs: der Countdown wartet (18.12., gegen Fehlstarts). */
    fun pauseHalten(an: Boolean) {
        if (an && _zustand.value.pause == null) return
        if (_zustand.value.pauseWartet != an) _zustand.update { it.copy(pauseWartet = an) }
    }

    private fun setFertig(setId: Long) {
        val b = ablage.jetzt
        val gig = b.gigVonSet(setId)
        val idx = gig?.sets?.indexOfFirst { it.id == setId } ?: -1
        val folgeSet = gig?.sets?.getOrNull(idx + 1)
        engine.stop(); _position.value = 0
        _zustand.update { it.copy(spielt = false) }
        dienstAus()
        val name = b.set(setId)?.name ?: "Set"
        val text = if (gig != null && gig.autoWeiter && folgeSet != null && folgeSet.ersterOffener() != null) {
            setWaehlen(folgeSet.id)
            "„$name“ ist durch. „${folgeSet.name}“ liegt bereit."
        } else {
            "„$name“ ist durch."
        }
        _zustand.update { it.copy(setDurch = text) }
    }

    // ── Show-Automatik ───────────────────────────────────────────────────────

    private fun automatik(fertig: Song, kommt: Song, setId: Long) {
        pauseJob?.cancel()
        laden(kommt, setId)
        _zustand.update { it.copy(spielt = false) }
        pauseJob = haupt.launch {
            var lief = false
            if (segment(fertig.ansageNachher, "Ansage nach „${fertig.titel}“")) lief = true
            if (segment(kommt.ansageVorher, "Ansage vor „${kommt.titel}“")) lief = true
            // Jeder Song hat eine Pause danach (0 s, 10 s, 30 s, 1 min, 2 min; ohne Eintrag 30 s, seit 5.12.).
            val sek = fertig.pauseDanach
            if (!lief) {
                val gesamtMs = sek * 1000L
                val warnVorMs = (gesamtMs / 3).coerceAtMost(5 * 60_000L)
                var warnGespielt = false
                // 18.12.: Solange Jan im Archiv sucht ([Zustand.pauseWartet]), steht der Countdown.
                var vergangen = 0L
                var letzte = System.currentTimeMillis()
                while (true) {
                    val jetzt = System.currentTimeMillis()
                    val wartet = _zustand.value.pauseWartet
                    if (!wartet) vergangen += jetzt - letzte
                    letzte = jetzt
                    val rest = gesamtMs - vergangen
                    if (rest <= 0) break
                    pauseSetzen(Pause(((rest + 999) / 1000).toInt(), sek, if (wartet) "Pause wartet" else "Pause", "Stille Pause bis zum nächsten Song"))
                    if (!wartet && !warnGespielt && rest <= warnVorMs) {
                        warnGespielt = true
                        engine.notizSpielen(Warnton.datei(app).absolutePath, 0.5f) { }
                    }
                    // Genau zur nächsten vollen Sekunde aufwachen (30.12.): Zahl und Start kamen sonst bis zu 0,1 s zu spät.
                    delay(if (wartet) 100 else minOf(100, (rest - 1) % 1000 + 1))
                }
            }
            nachPauseStarten()
        }
    }

    /** Spielt eine Ansage rechts ab, zählt dabei herunter. false = keine (lesbare) Ansage da. */
    private suspend fun segment(pfad: String, beschreibung: String): Boolean {
        if (pfad.isBlank()) return false
        val f = File(pfad)
        if (!f.exists() || f.length() == 0L) {
            _zustand.update { it.copy(fehler = "$beschreibung fehlt, bitte neu aufnehmen") }
            return false
        }
        var fertig = false
        engine.notizSpielen(pfad) { fertig = true }
        while (!fertig) {
            val dauer = engine.notizDauerMs.takeIf { it > 0 } ?: 1000L
            val rest = (dauer - engine.notizPositionMs).coerceAtLeast(0)
            pauseSetzen(Pause(((rest + 999) / 1000).toInt(), ((dauer + 999) / 1000).toInt(), "Ansage", beschreibung))
            delay(100)
        }
        return true
    }

    private fun pauseSetzen(p: Pause) { if (_zustand.value.pause != p) _zustand.update { it.copy(pause = p) } }

    private fun nachPauseStarten() {
        _zustand.update { it.copy(pause = null, pauseWartet = false) }
        abspielen()
    }

    // ── Bedienung ────────────────────────────────────────────────────────────

    fun playPause() {
        val z = _zustand.value
        if (z.pause != null) { pauseUeberspringen(); return }
        if (z.stoppScharf) { scharfJob?.cancel(); _zustand.update { it.copy(stoppScharf = false) } }
        // Play, während Stopp gerade ausblendet: Song beginnt wieder von vorn (Stopp = an den Anfang).
        if (engine.blendetAus) { engine.stop(); _position.value = 0; abspielen(); return }
        if (!engine.hatSpuren) {
            val setId = z.setId ?: run { hinweis("Tippe im Archiv auf einen Song, dann liegt er hier bereit."); return }
            val erster = ablage.jetzt.set(setId)?.kommtNach(null, z.danachIn(setId)) ?: run { hinweis("Alle Songs im Set sind gespielt."); return }
            ablage.jetzt.song(erster)?.let { laden(it, setId) }
        }
        if (engine.spielt) { engine.pause(); _zustand.update { it.copy(spielt = false) } }
        else abspielen()
    }

    fun stopp() {
        val z = _zustand.value
        if (z.pause != null) {
            pauseJob?.cancel(); engine.notizStoppen()
            _zustand.update { it.copy(pause = null, pauseWartet = false, spielt = false) }
            val titel = ablage.jetzt.song(z.songId)?.titel
            hinweis(if (titel != null) "Angehalten. „$titel“ liegt bereit, Play startet ihn." else "Angehalten.")
            return
        }
        engine.stop(); _position.value = 0
        _zustand.update { it.copy(spielt = false) }
    }

    /**
     * Stopp-Knopf (27.11., Jan: „Stopp sicherer machen“). Er liegt direkt neben Play; ein Fehlgriff
     * schnitt bisher den Song ab, und Play begann ihn von vorn. 27.11. bis 11.12. wollte Stopp zwei
     * Tipps; seit 12.12. (Jan: „soll auf einen Klick reagieren“) reicht wieder einer. Der Song blendet
     * aus ([AUSBLENDEN_MS]) statt hart abzubrechen und steht wieder am Anfang. Angehalten, in der Pause zwischen zwei Songs und beim Probehören reicht ein
     * Tipp (dort bricht nichts Hörbares ab). true = hat angehalten.
     */
    fun stoppTipp(): Boolean {
        val z = _zustand.value
        if (z.pause != null || z.probe) { stopp(); return true }
        // 27.11. (aus dem StageTraxx-Vergleich, Jans Ja): Nach mehr als der Hälfte beendet Jan den
        // Song absichtlich (z. B. Outro abgekürzt). Dann blendet er langsam aus, bekommt den Haken,
        // und der nächste Song liegt bereit. Vorher (Fehlstart) kurz ausblenden, zurück an den Anfang.
        // 18.12.: auch ohne Set (frei aus dem Archiv).
        val beendet = z.songId != null && engine.dauerMs > 0 && engine.positionMs * 2 >= engine.dauerMs
        stoppPosMs = engine.positionMs
        if (!z.spielt) { if (beendet && angespielt()) songBeendet() else stopp(); return true }
        // 12.12. (Jan): Stopp reagiert auf EINEN Tipp. Der zweite Tipp („Nochmal tippen“, seit 27.11.) ist weg.
        scharfJob?.cancel()
        val songId = z.songId
        // spielt = false sofort: Läuft der Song während des Ausblendens zu Ende, zählt das nicht als Songende.
        _zustand.update { it.copy(stoppScharf = false, spielt = false) }
        val nochGleich = { _zustand.value.songId == songId && !_zustand.value.spielt }
        if (beendet) engine.ausblendenUndStoppen(AUSBLENDEN_ENDE_MS) { if (nochGleich()) songBeendet() }
        else engine.ausblendenUndStoppen { if (nochGleich()) _position.value = 0 }
        return true
    }

    /** Jan hat den Song absichtlich beendet: Haken, der nächste Song liegt bereit, nichts startet von selbst. */
    private fun songBeendet() {
        val z = _zustand.value
        val titel = ablage.jetzt.song(z.songId)?.titel ?: return
        val setId = z.setId ?: run {
            val kommt = ablage.jetzt.song(z.danachIn(null))?.titel
            freiFertig("gestoppt")
            hinweis(if (kommt != null) "„$titel“ beendet. „$kommt“ liegt bereit." else "„$titel“ beendet. Tipp im Archiv auf den nächsten Song.")
            return
        }
        // Beginnt danach ein anderes Set oder ist das Set zu Ende, sagt das weiter() selbst.
        val eigenerHinweis = z.setDanach == null && ablage.jetzt.set(setId)?.kommtNach(z.songId, z.danachIn(setId)) != null
        weiter("gestoppt")
        val kommt = ablage.jetzt.song(_zustand.value.songId)?.titel
        if (eigenerHinweis && kommt != null) hinweis("„$titel“ beendet. „$kommt“ liegt bereit.")
    }

    /** Pause/Ansage abbrechen und den nächsten Song sofort starten. */
    fun pauseUeberspringen() {
        if (_zustand.value.pause == null) return
        pauseJob?.cancel(); engine.notizStoppen()
        nachPauseStarten()
    }

    /** Nächsten Song bereitlegen (laufender gilt als gespielt). Auf der Bühne: "Überspringen". */
    fun weiter(art: String = "übersprungen") {
        val z = _zustand.value
        if (z.pause != null) { pauseUeberspringen(); return }
        val setId = z.setId ?: run { if (z.songId != null && !z.probe) freiFertig(art); return }
        val songId = z.songId
        if (songId != null) {
            // 18.12.: die Stelle vom Stopp-Tipp (nach dem Ausblenden stünde hier 0:00).
            protokoll(art, songId, setId, if (art == "übersprungen") null else (stoppPosMs ?: engine.positionMs))
            stoppPosMs = null
            abhaken(setId, songId)
        }
        if (setDanachBeginnen()) return
        val naechster = ablage.jetzt.set(setId)?.kommtNach(songId, _zustand.value.danachIn(setId))
        if (naechster == null) { setFertig(setId); return }
        ablage.jetzt.song(naechster)?.let { laden(it, setId) }
        _zustand.update { it.copy(spielt = false) }
    }

    /** Läuft gerade ein Song oder wurde er angespielt und pausiert (nicht die Pause zwischen Songs)? */
    fun angespielt(): Boolean {
        val z = _zustand.value
        return z.spielt || (z.pause == null && engine.hatSpuren && engine.positionMs > 0)
    }

    /**
     * "Beenden" auf der Bühne (zweiter Tipp): Der Song gilt als fertig, danach geht es genau so
     * weiter wie am normalen Songende (Pause/Ansage, Automatik, Set-Ende).
     */
    fun beenden() {
        val z = _zustand.value
        if (z.pause != null || z.songId == null) return
        if (z.probe) { stopp(); return }
        if (!angespielt()) return
        engine.pause()
        endeBehandelt = true
        songEnde("beendet")
    }

    /**
     * Gewähltes Set beginnt nach dem laufenden Song: jetzt bereitlegen. true = ist passiert.
     * Danach hält die App an (kein Automatik-Übergang in ein anderes Set).
     */
    private fun setDanachBeginnen(): Boolean {
        val danach = _zustand.value.setDanach ?: return false
        pauseJob?.cancel(); engine.notizStoppen()
        engine.stop(); _position.value = 0
        _zustand.update { it.copy(setDanach = null, spielt = false, pause = null, pauseWartet = false) }
        dienstAus()
        if (danach == OHNE_SET) {
            ohneSetJetzt()
            hinweis(if (_zustand.value.songId != null) "Ohne Set: Dein gewählter Song liegt bereit." else "Ohne Set: Tipp im Archiv legt einen Song bereit.")
            return true
        }
        setWaehlen(danach)
        val name = ablage.jetzt.set(danach)?.name ?: "Set"
        hinweis("„$name“ beginnt, der erste Song liegt bereit.")
        return true
    }

    /**
     * Set aktiv machen. Läuft gerade ein Song, wird er nicht unterbrochen und das Set beginnt erst
     * danach (früher wurde es sofort aktiv: der Song bekam dann keinen Haken, die Automatik stand
     * und als Nächstes kam ein Song aus dem anderen Set). In der Pause zwischen zwei Songs endet
     * die Automatik und das Set liegt sofort bereit.
     */
    fun setWaehlen(setId: Long) {
        val z0 = _zustand.value
        if (angespielt() && !z0.probe) {
            if (z0.setId == setId) { _zustand.update { it.copy(setDanach = null) }; return }
            // 21.11. (Jan: Set ließ sich nicht öffnen, solange ein Song auf Pause stand): Nur ein
            // Song, der wirklich läuft, schiebt das neue Set nach hinten. Ein angehaltener Song wird
            // beendet (bekommt keinen Haken), das gewählte Set liegt sofort bereit.
            if (z0.spielt) {
                _zustand.update { it.copy(setDanach = setId) }
                hinweis("„${ablage.jetzt.set(setId)?.name ?: "Set"}“ beginnt nach diesem Song.")
                return
            }
            engine.stop(); _position.value = 0
        }
        if (z0.pause != null) {
            pauseJob?.cancel(); engine.notizStoppen()
            _zustand.update { it.copy(pause = null, pauseWartet = false, spielt = false) }
        }
        // Ein Schild in einem anderen Set gilt nicht mehr; eins in diesem Set bestimmt den Anfang (unten).
        _zustand.update { (if (it.setId != setId) it.copy(setDurch = null, setDanach = null) else it.copy(setDanach = null)).copy(danach = it.danach?.takeIf { d -> d.setId == setId }) }
        val z = _zustand.value
        if (z.spielt) { _zustand.update { it.copy(setId = setId, probe = false) }; return }
        // Neuer Tag, neue Haken (18.12.): vor dem ersten Song des Tages sind alle wieder offen.
        hakenPruefen(setId)
        val erster = ablage.jetzt.set(setId)?.kommtNach(null, _zustand.value.danachIn(setId))
        if (erster == null) {
            engine.entladen()
            _zustand.update { it.copy(setId = setId, songId = null, probe = false, dauerMs = 0) }
            return
        }
        ablage.jetzt.song(erster)?.let { laden(it, setId) }
    }

    /**
     * Jans eine Regel (15.11.): Antippen = kommt als Nächstes dran. Seit 27.11. (Vergleich mit
     * StageTraxx, Jans Ja zum Entwurf `entwuerfe/danach`) ohne Umsortieren: Der Song bleibt an
     * seinem Platz, Jans geplante Reihenfolge bleibt. Läuft ein Song, bekommt der angetippte das
     * Schild DANACH (ein Schild auf einmal, ein neuer Tipp versetzt es). Läuft nichts, liegt er sofort
     * bereit; in der Pause zwischen zwei Songs ersetzt er den wartenden, der Countdown läuft weiter.
     * Danach geht es mit dem ersten offenen Song von oben weiter. 8 s lang "Rückgängig".
     *
     * Spontan-Song (18.12., Jan: „zum Set hinzugefügt, aber danach verschwindet er einfach wieder“):
     * Steht der Song nicht in diesem Set, ändert sich das Set NICHT. Er kommt nur dieses eine Mal dran
     * ([kommtNach]) und steht danach im Archiv unter „Heute gespielt“. [still] = aus dem Archiv: kein
     * Band über der Liste, das Ergebnis steht am Song selbst (Schild BEREIT/DANACH) und in der Leiste.
     */
    fun vorziehen(setId: Long, songId: Long, still: Boolean = false) {
        val z = _zustand.value
        if (z.probe) { hinweis("Erst das Probehören beenden."); return }
        if (songId == z.songId && setId == z.setId) return
        val song = ablage.jetzt.song(songId) ?: return
        val vorSets = gigStand(setId) ?: return
        // War er in diesem Set gespielt, ist er wieder offen. Sonst bleibt das Set unverändert.
        ablage.aendern { it.einplanen(setId, songId) }
        val melden = { v: Vorher, text: String -> if (still) { vorher = null; rueckJob?.cancel(); _zustand.update { it.copy(rueckgaengig = null) } } else merken(v, text) }
        // 21.11.: Antippen in einem ANDEREN Set, während ein Song läuft (Vorschau des Folge-Sets):
        // Der laufende Song bleibt unberührt. Das Set beginnt danach, und zwar mit dem angetippten.
        if (angespielt() && z.setId != null && z.setId != setId && ablage.jetzt.set(z.setId) != null) {
            _zustand.update { it.copy(setDanach = setId, danach = Wahl(setId, songId)) }
            val name = ablage.jetzt.set(setId)?.name ?: "Set"
            melden(Vorher(setId, vorSets, z.songId, true, z.songId, z.danach), "Nach diesem Song: „$name“ mit „${song.titel}“.")
            return
        }
        val laeuft = angespielt() && z.setId == setId
        val text: String
        if (laeuft) {
            _zustand.update { it.copy(danach = Wahl(setId, songId)) }
            z.songId?.let { vorladen(setId, it) }
            text = "„${song.titel}“ kommt als Nächstes."
        } else {
            laden(song, setId)
            // Gewählt: Eine wartende Pause (Archiv offen) zählt jetzt weiter herunter.
            _zustand.update { it.copy(setDurch = null, setDanach = null, danach = null, pauseWartet = false) }
            text = if (z.pause != null) "„${song.titel}“ kommt nach der Pause." else "„${song.titel}“ liegt bereit."
        }
        melden(Vorher(setId, vorSets, z.songId, laeuft, _zustand.value.songId, z.danach), text)
    }

    /**
     * Wischen nach links (Jans Wunsch 15.11.): Song ganz ans Ende vom Set. Der laufende oder
     * bereite Song bleibt, wie er ist; nur was danach kommt, ändert sich. 8 s "Rückgängig".
     */
    fun ansEnde(setId: Long, songId: Long) {
        val z = _zustand.value
        if (z.probe) { hinweis("Erst das Probehören beenden."); return }
        if (songId == z.songId && setId == z.setId) { hinweis("Dieser Song ist gerade dran."); return }
        val song = ablage.jetzt.song(songId) ?: return
        val vorSets = gigStand(setId) ?: return
        ablage.aendern { it.ansEnde(setId, songId) }
        if (z.setId == setId) z.songId?.let { vorladen(setId, it) }
        // laeuft = true: Rückgängig stellt nur die Reihenfolge zurück und lädt den aktuellen Song nicht neu.
        merken(Vorher(setId, vorSets, z.songId, true, z.songId, z.danach), "„${song.titel}“ steht jetzt am Ende.")
    }

    private fun merken(v: Vorher, text: String) {
        vorher = v
        _zustand.update { it.copy(rueckgaengig = text, hinweis = null) }
        rueckJob?.cancel()
        rueckJob = haupt.launch { delay(8000); vorher = null; _zustand.update { it.copy(rueckgaengig = null) } }
    }

    /** Letztes Antippen zurücknehmen, solange sich auf der Bühne nichts weiter getan hat. */
    fun rueckgaengig() {
        val v = vorher ?: return
        vorher = null; rueckJob?.cancel()
        _zustand.update { it.copy(rueckgaengig = null) }
        val z = _zustand.value
        val nochGleich = z.songId == v.songIdDanach && (v.laeuft || !z.spielt)
        if (!nochGleich) { hinweis("Geht nicht mehr, der Song hat schon begonnen."); return }
        ablage.aendern { b -> b.gigVonSet(v.setId)?.let { g -> b.gigAendern(g.id) { it.copy(sets = v.sets) } } ?: b }
        if (v.laeuft) {
            _zustand.update { it.copy(danach = v.danach) }
            z.songId?.let { vorladen(v.setId, it) }
        } else {
            val alt = ablage.jetzt.song(v.songId)
            if (alt != null) laden(alt, v.setId) else { engine.entladen(); _position.value = 0; _zustand.update { it.copy(songId = null, dauerMs = 0) } }
            _zustand.update { it.copy(danach = v.danach) }
        }
        hinweis("Zurückgenommen.")
    }

    /**
     * Beim Öffnen der App: Gibt es heute einen Gig (bis 6 Uhr morgens zählt noch der Vortag), wird
     * sein erstes offenes Set aktiv, sofern nicht schon ein Set dieses Gigs aktiv ist.
     * true = die App soll gleich auf der Bühne aufgehen.
     */
    fun gigHeute(): Boolean {
        val z = _zustand.value
        if (z.spielt || z.pause != null) return true
        val b = ablage.jetzt
        val tag = heute()
        // 18.12.: Hat Jan heute bewusst ohne Set gespielt, bleibt es dabei.
        if (z.setId == null && runCatching { merkDatei.readText().trim() }.getOrNull() == "frei:$tag") return true
        val gig = b.gigs.firstOrNull { it.datum == tag && it.sets.any { s -> s.eintraege.isNotEmpty() } } ?: return false
        if (gig.sets.any { it.id == z.setId }) return z.songId != null
        val set = gig.sets.firstOrNull { it.ersterOffener() != null } ?: gig.sets.firstOrNull { it.eintraege.isNotEmpty() } ?: return false
        setWaehlen(set.id)
        return _zustand.value.songId != null
    }

    /**
     * Abend-Protokoll (15.11.): eine Zeile pro Song in files/protokoll.txt, damit wir nach einem Gig
     * wissen, was wirklich lief (und als Grundlage für die GEMA-Liste).
     */
    private fun protokoll(art: String, songId: Long, setId: Long?, nachMs: Long?) {
        runCatching {
            val b = ablage.jetzt
            val gig = b.gigVonSet(setId)
            val zeit = java.time.LocalDateTime.now().withNano(0).toString().replace('T', ' ')
            val zeile = listOf(zeit, gig?.name ?: "-", b.set(setId)?.name ?: "-", b.song(songId)?.titel ?: "?",
                art + (nachMs?.let { " nach ${it / 60000}:%02d".format((it / 1000) % 60) } ?: "")).joinToString(" | ")
            File(app.filesDir, if (ablage.testmodus) "protokoll-test.txt" else "protokoll.txt").appendText(zeile + "\n")
        }.onFailure { Log.w(TAG, "Protokoll: ${it.message}") }
    }

    /** Probehören außerhalb eines Sets. Verweigert, solange ein Set-Song läuft. */
    fun probe(songId: Long, abMs: Long = 0): Boolean {
        val z = _zustand.value
        if ((z.spielt || z.pause != null) && !z.probe) { hinweis("Erst den laufenden Song stoppen."); return false }
        val s = ablage.jetzt.song(songId) ?: return false
        // Was vorher bereitlag, merken: nach der Probe liegt genau dieser Song wieder bereit.
        if (!z.probe) vorProbe = z.songId
        laden(s, null, probe = true)
        if (abMs > 0) engine.seek(abMs)
        abspielen()
        return true
    }

    fun probeEnde() {
        val z = _zustand.value
        if (!z.probe) return
        engine.stop(); engine.entladen(); _position.value = 0
        _zustand.update { it.copy(songId = null, spielt = false, probe = false, dauerMs = 0) }
        dienstAus()
        val vorher = vorProbe; vorProbe = null
        // Ohne Set: Der frei gewählte Song liegt nach dem Probehören wieder bereit.
        val setId = z.setId ?: run { ablage.jetzt.song(vorher)?.let { laden(it, null, frei = true) }; return }
        val set = ablage.jetzt.set(setId)
        val song = ablage.jetzt.song(vorher)
        if (song != null && set != null && set.eintraege.any { it.songId == song.id }) laden(song, setId) else setWaehlen(setId)
    }

    /** Position in diesem Moment (der 200-ms-Takt wäre fürs Einmessen zu grob). */
    fun positionJetzt(): Long = if (engine.hatSpuren) engine.positionMs else _position.value

    /** Was man in diesem Moment hört, für die Mitspieler-Anzeige. Kurz nach dem Start auch unter 0. */
    fun hoerbarJetzt(): Long = if (engine.hatSpuren && _zustand.value.spielt) engine.hoerbarMs else _position.value

    fun springen(deltaMs: Long) { if (engine.hatSpuren) { engine.seek(engine.positionMs + deltaMs); _position.value = engine.positionMs } }

    // ── Eingriffe vom Fußschalter (30.12.) ───────────────────────────────────

    private val teiledatei = Teiledatei(app.filesDir)
    private fun gemessen() = ablage.jetzt.song(_zustand.value.songId)?.let { Bericht.gemessen(it, teiledatei.lesen()) }
    private fun songLaeuft() = _zustand.value.let { it.spielt && it.pause == null } && !engine.blendetAus

    /** Teil im Kreis, Teil nochmal, zum Refrain, zum Schluss. Derselbe Tritt noch einmal nimmt es zurück. */
    fun eingreifen(tat: Tat) {
        if (!songLaeuft()) return
        if (_zustand.value.eingriff?.tat == tat && engine.nahtOffen) {
            engine.nahtWeg()
            _zustand.update { it.copy(eingriff = null) }
            return
        }
        val teile = gemessen()?.teile.orEmpty()
        if (teile.size < 2) { fussMeldung("Geht bei diesem Song nicht"); return }
        val pos = engine.positionMs
        val plan = when (tat) {
            Tat.SCHLEIFE, Tat.NOCHMAL -> Sprungplan.nochmal(teile, pos)
            Tat.REFRAIN -> Sprungplan.zumLetztenRefrain(teile, pos)
            Tat.SCHLUSS -> Sprungplan.zumSchluss(teile, pos)
            else -> return
        }
        val s = plan.firstOrNull { engine.naht(it.abMs, it.nachMs, tat == Tat.SCHLEIFE) }
        if (s == null) {
            fussMeldung(when (tat) {
                Tat.REFRAIN -> "Ist schon der letzte Refrain"
                Tat.SCHLUSS -> "Schluss kommt ohnehin"
                else -> "Letzter Teil, geht nicht"
            })
            return
        }
        _zustand.update { it.copy(eingriff = Eingriff(tat, s.name)) }
    }

    private var fussJob: Job? = null
    private fun fussMeldung(text: String) {
        _zustand.update { it.copy(fussMeldung = text) }
        fussJob?.cancel()
        fussJob = haupt.launch { delay(3000); _zustand.update { it.copy(fussMeldung = null) } }
    }

    /** Bei so vielen Songs sind die Teile genau bekannt (Studio One). */
    fun songsMitTeilen(): Int = teiledatei.lesen().let { m -> ablage.jetzt.songs.count { (Bericht.gemessen(it, m)?.teile?.size ?: 0) > 1 } }

    /** Band stumm oder wieder da, der Click läuft weiter. Auf der nächsten Eins; ohne bekannte Takte sofort. */
    fun bandSchalten() {
        if (!songLaeuft()) return
        val an = !engine.bandDa
        engine.band(an, gemessen()?.takte?.let { Sprungplan.taktNach(it, engine.gemischtBisMs + 10) })
        _zustand.update { it.copy(bandWeg = !an) }
    }

    /** Fehlstart: sofort noch einmal von vorn, mit Einzähler. Liegt der Song nur bereit, startet er. */
    fun vonVorn() {
        if (_zustand.value.pause != null || !engine.hatSpuren) return
        engine.stop(); _position.value = 0
        abspielen()
    }

    fun mixGeaendert(songId: Long) {
        if (engine.geladeneSongId == songId) ablage.jetzt.song(songId)?.let { engine.mixSetzen(it.mix) }
    }

    fun fehlerWeg() { _zustand.update { it.copy(fehler = null) } }

    fun hinweis(text: String) {
        _zustand.update { it.copy(hinweis = text) }
        hinweisJob?.cancel()
        // Lange Meldungen (zwei Sätze) bleiben länger stehen. 18.12. (Jan: „verschwindet erst nach einer Zeit,
        // dauert zu lange“): 4 statt 5 s, lange 7 statt 9 s. Der Hinweis fängt keine Tipps ab.
        hinweisJob = haupt.launch { delay(if (text.length > 80) 7000 else 4000); _zustand.update { it.copy(hinweis = null) } }
    }

    fun notizAnhoeren(pfad: String, fertig: () -> Unit) = engine.notizSpielen(pfad) { fertig() }
    fun notizStoppen() = engine.notizStoppen()

    // ── Intern ───────────────────────────────────────────────────────────────

    /** [frei] = ohne Set aus dem Archiv (18.12.): das Set wird abgewählt statt behalten. */
    private fun laden(song: Song, setId: Long?, probe: Boolean = false, frei: Boolean = false) {
        endeBehandelt = false
        val spuren = Spuren.finden(app, song.pfad)
        if (spuren.isEmpty()) {
            _zustand.update { it.copy(fehler = "Keine Audiodatei für „${song.titel}“ gefunden. Ist der Ordner noch da?") }
        }
        engine.laden(song.id, spuren, song.mix)
        _position.value = 0
        // Der Song mit dem Schild ist jetzt selbst dran: das Schild hat seine Arbeit getan.
        _zustand.update { it.copy(songId = song.id, setId = if (frei) null else setId ?: it.setId, probe = probe, dauerMs = song.dauerMs, spielt = false, danach = it.danach?.takeIf { d -> d.songId != song.id }) }
        if (!probe && setId != null) vorladen(setId, song.id)
    }

    private fun vorladen(setId: Long, songId: Long) {
        val n = ablage.jetzt.set(setId)?.kommtNach(songId, _zustand.value.danachIn(setId)) ?: return
        val s = ablage.jetzt.song(n) ?: return
        haupt.launch {
            val spuren = withContext(Dispatchers.IO) { Spuren.finden(app, s.pfad) }
            if (_zustand.value.songId == songId) engine.vorladen(s.id, spuren, s.mix)
        }
    }

    private fun abspielen() {
        if (!engine.hatSpuren) return
        endeBehandelt = false
        val frisch = _zustand.value.let { z -> !z.probe && engine.positionMs == 0L && z.songId != null }
        _zustand.value.let { z -> if (frisch) z.songId?.let { protokoll("Start", it, z.setId, null) } }
        engine.play()
        // Probehören zählt nicht als Weiterspielen: der Set-Ende-Hinweis bleibt dann stehen.
        _zustand.update { it.copy(spielt = true, setDurch = if (it.probe) it.setDurch else null, startNr = if (frisch) it.startNr + 1 else it.startNr) }
        dienstAn()
    }

    private fun dienstAn() {
        runCatching { ContextCompat.startForegroundService(app, Intent(app, WiedergabeDienst::class.java)) }
            .onSuccess { dienstLaeuft = true }
            .onFailure { Log.w(TAG, "Dienst nicht startbar: ${it.message}") }
    }

    /** Dienst aus, aber nur, wenn keine Show mehr läuft (sonst hält er die Set-Pause am Leben). */
    private fun dienstAus() {
        val z = _zustand.value
        if (_show.value || z.spielt || z.pause != null) return
        runCatching { app.stopService(Intent(app, WiedergabeDienst::class.java)) }
        dienstLaeuft = false
    }
}
