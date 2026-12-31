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
import show.jangregersen.buehne.audio.AUSBLENDEN_MS
import show.jangregersen.buehne.audio.TonAusgang
import show.jangregersen.buehne.audio.Engine
import show.jangregersen.buehne.audio.Spuren
import show.jangregersen.buehne.audio.Stille
import show.jangregersen.buehne.audio.Warnton
import show.jangregersen.buehne.daten.Bestand
import show.jangregersen.buehne.daten.Ablage
import show.jangregersen.buehne.daten.weiterNach
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.pauseDanach
import show.jangregersen.buehne.daten.eintragAendern
import show.jangregersen.buehne.daten.ersterOffener
import show.jangregersen.buehne.daten.kommtNach
import show.jangregersen.buehne.daten.setMit
import show.jangregersen.buehne.daten.setAendern
import show.jangregersen.buehne.daten.ansEnde
import show.jangregersen.buehne.daten.ausSetNehmen
import show.jangregersen.buehne.daten.folgeSet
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

/** So früh vor dem Song beginnt der Warnton mindestens: Er dauert 5 s und soll nicht hineinklingen (30.12.). */
private const val WARNTON_VORLAUF_MS = 5500L
/** Hat die Pause während einer Ansage gewartet, bleiben Jan danach noch so viele Sekunden. */
private const val NACH_WARTEN_SEK = 5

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
        /**
         * Song, der gerade zu Ende ging (30.12., Jan: „Ich verpasse manchmal Tonart und Kapo zum nächsten
         * Song“). Solange er gesetzt ist, zeigt der Hauptbildschirm Kapo und Tonart des nächsten Songs riesig,
         * und ob der Kapo wandert. Weg, sobald der nächste läuft oder Jan selbst ein Set wählt.
         */
        val nachSong: Long? = null,
        /** Das Set, in dem [nachSong] lief: Ist jetzt ein anderes dran, sagt die Anzeige es dazu. */
        val nachSet: Long? = null,
        /** Stopp blendet noch aus, und Jan hat schon etwas anderes gewählt: Das wird schon groß gezeigt. */
        val klingtAus: Boolean = false,
        /** Zählt die Songenden: Hat Jan die große Anzeige weggetippt, kommt sie nach dem nächsten Song wieder. */
        val endeNr: Int = 0,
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

    /**
     * Stand vor dem letzten Antippen, für "Rückgängig". Seit 18.12. alle Sets des Gigs ([sets]): Ein
     * Song, der aus einem anderen Set herübergezogen ist, muss dorthin zurück. Seit 30.12. auch das
     * Folge-Set ([setDanach]): Es blieb nach „Rückgängig“ stehen.
     */
    private class Vorher(val setId: Long, val sets: List<show.jangregersen.buehne.daten.SetListe>, val songId: Long?, val laeuft: Boolean, val songIdDanach: Long?, val danach: Wahl?, val setDanach: Long?, val altSetId: Long?)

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

    /** Wohin der Ton gerade geht (27.11.), jede Sekunde im Takt geprüft. */
    private val _ausgang = MutableStateFlow(TonAusgang.Stand(TonAusgang.Art.LAUTSPRECHER, ""))
    val ausgang: StateFlow<TonAusgang.Stand> = _ausgang.asStateFlow()
    private var endeBehandelt = false
    /** Song, der vor dem Probehören bereitlag. */
    private var vorProbe: Long? = null
    /** Angehaltene Stelle dieses Songs: Nach dem Probehören steht er wieder dort, nicht am Anfang (30.12.). */
    private var vorProbeMs = 0L
    /** Der Stopp-Tipp kam nach der Hälfte: Dann blendet der Song in Ruhe aus, auch wenn Jan schon den nächsten antippt. */
    private var stoppSpaet = false
    /**
     * Nach der Hälfte gestoppt (31.12.): Der Song liegt wieder am Anfang bereit, ohne Haken. Den bekommt er erst,
     * wenn Jan einen anderen Song nimmt. Ohne ihn käme er danach noch einmal, weil es immer mit dem ersten offenen weitergeht.
     */
    private data class Gestoppt(val songId: Long, val setId: Long?, val tag: Long, val nachMs: Long)
    private var gestoppt: Gestoppt? = null
    /** Zuletzt so abgehakt, für „Rückgängig“. */
    private var gestopptAbgehakt: Gestoppt? = null
    /** Warum die Pause wartet: das Archiv ist offen, oder Jan hat den Taster „Pause anhalten“ getreten. */
    private var wartetArchiv = false
    private var wartetHand = false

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
        if (ablage.gerettet) hinweis("Die Daten waren beschädigt. Es gilt der Stand kurz davor. Bitte Sets kurz prüfen.")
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
        // Der Song mit dem Schild DANACH wurde gelöscht: Schild weg, es kommt der nächste offene.
        if (z.danach != null && ablage.jetzt.song(z.danach.songId) == null) _zustand.update { it.copy(danach = null) }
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
            if (!angespielt() && !z.probe && hakenPruefen(z.setId)) { z.setId?.let { setBereitlegen(it) }; return }
        }
        val b = ablage.jetzt
        // Das Set wurde gelöscht (hier oder am Laptop): Was bereitliegt, bleibt ohne Set liegen (30.12.).
        if (z.setId != null && !z.probe && b.set(z.setId) == null) {
            gemerktesSet = null
            _zustand.update { it.copy(setId = null, setDanach = null, danach = it.danach?.takeIf { d -> d.setId == null }) }
            return
        }
        // Song wurde gelöscht oder aus dem Set genommen, während er nur bereit lag.
        if (z.songId != null && b.song(z.songId) == null) {
            engine.entladen(); _position.value = 0
            _zustand.update { it.copy(songId = null, dauerMs = 0) }
            return
        }
        // Set wurde gewählt, als es noch leer war, und hat inzwischen Songs: ersten bereitlegen.
        if (z.setId != null && z.songId == null && !z.probe) {
            val erster = b.set(z.setId)?.ersterOffener() ?: return
            b.song(erster.songId)?.let { laden(it, z.setId); _zustand.update { it.copy(setDurch = null) } }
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
        zwischenDenSongs(songId)
        if (setDanachBeginnen()) return
        val b = ablage.jetzt
        // 30.12.: Set oder Gig wurde gelöscht, während der Song lief. Vorher blieb „läuft“ für immer stehen.
        val set = b.set(setId) ?: run { setIstWeg(); return }
        val fertig = b.song(songId)
        // 5.12.: Schalter „Automatisch weiter“ am Set; ein Song auf „Stopp“ hält trotzdem an.
        val weiter = set.weiterNach(fertig)
        // 18.12.: Der nächste kann ein Spontan-Song sein (im Archiv angetippt, steht nicht im Set).
        val kommt = b.kommtNach(setId, songId, _zustand.value.danachIn(setId))
        if (kommt == null) {
            setFertig(setId)
            return
        }
        if (!weiter) {
            laden(kommt, setId)
            _zustand.update { it.copy(spielt = false) }
        } else {
            if (fertig != null) automatik(fertig, kommt, setId) else { laden(kommt, setId); abspielen() }
        }
    }

    /** [fertigId] ist zu Ende: Ab jetzt steht groß da, was Jan für den nächsten Song umgreifen muss. */
    private fun zwischenDenSongs(fertigId: Long) = _zustand.update { it.copy(nachSong = fertigId, nachSet = it.setId, endeNr = it.endeNr + 1) }

    /**
     * Haken für [songId], und der Gig merkt sich den Spieltag (für „Neuer Tag, neue Haken“). Ein
     * Spontan-Song (18.12.) bekommt den Haken in dem Set des Gigs, in dem er steht; steht er in keinem,
     * merkt ihn das Tagesbuch für diesen Gig. So ist er im Archiv grau, und das Set bleibt, wie es war.
     */
    private fun abhaken(setId: Long, songId: Long) {
        val gig = ablage.jetzt.gigVonSet(setId)
        val wo = ablage.jetzt.setMit(setId, songId)
        if (wo != null) ablage.aendern { it.eintragAendern(wo, songId) { e -> e.copy(gespielt = true) } }
        else tagesbuch.freiGespielt(gig?.id ?: OHNE_GIG, songId, heute())
        gig?.let { tagesbuch.gigGespielt(it.id, heute()) }
    }

    /**
     * Ein frei gespielter Song (ohne Set, 18.12.) ist fertig und im Archiv grau. Hat Jan schon den
     * nächsten angetippt, liegt der bereit (startet nicht von selbst).
     */
    private fun freiFertig(art: String) {
        val z = _zustand.value
        val songId = z.songId ?: return
        protokoll(art, songId, null, if (art == "zu Ende") null else (stoppPosMs ?: engine.positionMs))
        stoppPosMs = null
        tagesbuch.freiGespielt(OHNE_GIG, songId, heute())
        zwischenDenSongs(songId)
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
     * nicht gemerkt (vor dieser Fassung), gilt das Abend-Protokoll. true = Haken sind weg.
     */
    private fun hakenPruefen(setId: Long?): Boolean {
        val gig = ablage.jetzt.gigVonSet(setId) ?: return false
        if (gig.sets.none { s -> s.eintraege.any { it.gespielt } }) return false
        val tag = tagesbuch.tag(gig.id)
            ?: letzterSpieltag(protokollZeilen(), gig.name)?.also { tagesbuch.gigGespielt(gig.id, it) }
            ?: return false
        if (tag >= heute()) return false
        ablage.aendern { it.hakenWeg(gig.id) }
        hinweis("Neuer Tag: In „${gig.name}“ sind alle Songs wieder offen.")
        return true
    }

    private fun protokollZeilen(): List<String> =
        runCatching { File(app.filesDir, if (ablage.testmodus) "protokoll-test.txt" else "protokoll.txt").readLines() }.getOrDefault(emptyList())

    /**
     * Ohne Set (18.12., Jan: „Songs ausschließlich aus dem Archiv heraus spielen“): Tipp im Archiv.
     * Läuft ein Song, liegt der angetippte danach bereit (Schild DANACH, er startet nicht von selbst).
     * Sonst liegt er sofort bereit. Ein neuer Tipp ersetzt die Wahl.
     */
    fun frei(songId: Long) {
        fehlstartWeg()
        val z = _zustand.value
        if (z.probe) { hinweis("Erst das Probehören beenden."); return }
        val song = ablage.jetzt.song(songId) ?: return
        if (songId == z.songId && z.setId == null) return
        if (angespielt()) {
            _zustand.update { it.copy(danach = Wahl(null, songId)) }
            imAusklangGewaehlt()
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
        if (z.spielt || klingtNoch()) {
            _zustand.update { it.copy(setDanach = OHNE_SET) }
            imAusklangGewaehlt()
            return
        }
        ohneSetJetzt()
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
    fun pauseHalten(an: Boolean) { wartetArchiv = an; wartenAnwenden() }

    /**
     * Taster „Pause anhalten“: wartet oder läuft weiter. Getrennt vom Archiv (30.12.): Vorher ließ schon das
     * Öffnen und Schließen irgendeiner Seite die getretene Pause wieder weiterlaufen.
     */
    fun pauseHaltenUmschalten() {
        val an = !_zustand.value.pauseWartet
        wartetHand = an
        if (!an) wartetArchiv = false
        wartenAnwenden()
    }

    private fun wartenAnwenden() {
        if (_zustand.value.pause == null) { wartetArchiv = false; wartetHand = false }
        val an = wartetArchiv || wartetHand
        if (_zustand.value.pauseWartet != an) _zustand.update { it.copy(pauseWartet = an) }
    }

    private fun setFertig(setId: Long) {
        val b = ablage.jetzt
        val folgeSet = if (b.gigVonSet(setId)?.autoWeiter == true) b.folgeSet(setId) else null
        engine.stop(); engine.entladen(); _position.value = 0
        // 30.12.: Der letzte Song ist nicht mehr geladen. Vorher startete ein Tritt auf Play ihn noch einmal.
        _zustand.update { it.copy(spielt = false, songId = null, dauerMs = 0) }
        dienstAus()
        val name = b.set(setId)?.name ?: "Set"
        val text = if (folgeSet != null) {
            setBereitlegen(folgeSet.id)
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
            // 30.12.: Hat Jan währenddessen einen anderen Song angetippt, wird der angesagt, nicht der alte.
            val dran = ablage.jetzt.song(_zustand.value.songId) ?: kommt
            if (segment(dran.ansageVorher, "Ansage vor „${dran.titel}“")) lief = true
            // Jeder Song hat eine Pause danach (0 s, 10 s, 30 s, 1 min, 2 min; ohne Eintrag 30 s, seit 5.12.).
            // Nach einer Ansage geht es sofort weiter, außer die Pause wartet gerade (Archiv offen, Taster):
            // Dann bleiben danach noch ein paar Sekunden, statt dass der Song unter der Hand losläuft (30.12.).
            val sek = if (!lief) fertig.pauseDanach else if (_zustand.value.pauseWartet) NACH_WARTEN_SEK else 0
            if (sek > 0) {
                val gesamtMs = sek * 1000L
                // Der Warnton dauert 5 s und muss vor dem Song fertig sein (30.12.: Bei 10 s Pause begann er
                // erst 3,3 s vorher und klang in den Einzähler). Ist die Pause kürzer, gibt es keinen.
                val warnVorMs = (gesamtMs / 3).coerceIn(WARNTON_VORLAUF_MS, 5 * 60_000L)
                var warnGespielt = gesamtMs < WARNTON_VORLAUF_MS
                // 18.12.: Solange Jan im Archiv sucht ([Zustand.pauseWartet]), steht der Countdown.
                // 30.12.: gemessen mit der Laufzeit-Uhr, die Uhrzeit kann mitten in der Pause springen (Netz).
                var vergangen = 0L
                var letzte = SystemClock.elapsedRealtime()
                while (true) {
                    val jetzt = SystemClock.elapsedRealtime()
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
        // notizLaeuft: Hat jemand sie abgebrochen, kommt kein „fertig“ mehr, und die Pause hinge für immer.
        while (!fertig && engine.notizLaeuft) {
            val dauer = engine.notizDauerMs.takeIf { it > 0 } ?: 1000L
            val rest = (dauer - engine.notizPositionMs).coerceAtLeast(0)
            pauseSetzen(Pause(((rest + 999) / 1000).toInt(), ((dauer + 999) / 1000).toInt(), "Ansage", beschreibung))
            delay(100)
        }
        return true
    }

    private fun pauseSetzen(p: Pause) { if (_zustand.value.pause != p) _zustand.update { it.copy(pause = p) } }

    private fun setIstWeg() {
        ohneSetJetzt()
        dienstAus()
        hinweis("Dieses Set gibt es nicht mehr. Wähle ein anderes oder einen Song im Archiv.")
    }

    private fun nachPauseStarten() {
        engine.notizStoppen()
        // Set in der Pause gelöscht: nicht mit einem Song daraus weitermachen.
        _zustand.value.setId?.let { if (ablage.jetzt.set(it) == null) { setIstWeg(); return } }
        _zustand.update { it.copy(pause = null, pauseWartet = false) }
        abspielen()
    }

    // ── Bedienung ────────────────────────────────────────────────────────────

    fun playPause() {
        val z = _zustand.value
        if (z.pause != null) { pauseUeberspringen(); return }
        // 30.12.: Genau am Songende getippt, bevor der Takt es gemerkt hat: Der Song ist zu Ende und läuft nicht neu los.
        if (z.spielt && engine.istZuEnde) { if (!endeBehandelt) { endeBehandelt = true; songEnde() }; return }
        // Play, während Stopp gerade ausblendet: Song beginnt wieder von vorn (Stopp = an den Anfang).
        if (engine.blendetAus) {
            engine.stop(); _position.value = 0
            if (!z.klingtAus) { abspielen(); return }
            // Beim Ausblenden schon einen anderen gewählt: Der steht groß da, also startet der (30.12.).
            _zustand.update { it.copy(klingtAus = false) }
            songBeendet()
            if (_zustand.value.songId.let { it != null && it != z.songId }) abspielen()
            return
        }
        if (!engine.hatSpuren) {
            // Kein Hinweis (31.12.): Warum nichts startet, steht schon groß in der Leiste („Song im Archiv wählen“, „Alle Songs gespielt“).
            val setId = z.setId ?: return
            val erster = ablage.jetzt.kommtNach(setId, null, z.danachIn(setId)) ?: return
            laden(ablage.jetzt.song(z.songId) ?: erster, setId)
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
     * aus statt hart abzubrechen und steht wieder am Anfang. true = hat angehalten.
     *
     * 31.12. (Jan: „wenn Stopp gedrückt wird, heißt es Stopp und zurück. Zum Anfang … aber nicht automatisch
     * anfangen“): Das gilt immer. Vom 27.11. bis dahin galt ein Song nach der Hälfte als gespielt und der
     * nächste lag bereit. Den Haken gibt es jetzt erst, wenn Jan einen anderen Song nimmt ([Gestoppt]).
     */
    fun stoppTipp(): Boolean {
        val z = _zustand.value
        if (z.pause != null || z.probe) { stopp(); return true }
        // Zweiter Tipp, während er schon ausblendet: nichts tun, der erste gilt.
        if (engine.blendetAus) return true
        // Nach der Hälfte (Outro abgekürzt) blendet er langsamer aus, vorher (Fehlstart) kurz.
        stoppSpaet = z.songId != null && engine.dauerMs > 0 && engine.positionMs * 2 >= engine.dauerMs
        stoppPosMs = engine.positionMs
        gestoppt = z.songId?.takeIf { stoppSpaet }?.let { Gestoppt(it, z.setId, heute(), engine.positionMs) }
        if (!z.spielt) { stopp(); return true }
        // 12.12. (Jan): Stopp reagiert auf EINEN Tipp. Der zweite Tipp („Nochmal tippen“, seit 27.11.) ist weg.
        val songId = z.songId
        // spielt = false sofort: Läuft der Song während des Ausblendens zu Ende, zählt das nicht als Songende.
        _zustand.update { it.copy(spielt = false, klingtAus = false) }
        engine.ausblendenUndStoppen(if (stoppSpaet) AUSBLENDEN_ENDE_MS else AUSBLENDEN_MS) {
            val gewaehlt = _zustand.value.klingtAus
            _zustand.update { it.copy(klingtAus = false) }
            if (_zustand.value.songId == songId && !_zustand.value.spielt) { if (gewaehlt) songBeendet() else _position.value = 0 }
        }
        return true
    }

    /**
     * Stopp in der ersten Hälfte (falscher Song) und gleich den richtigen angetippt (30.12.): Der alte blendet
     * noch aus. Vorher bekam der richtige dann nur das Schild DANACH, und Play startete wieder den falschen.
     */
    private fun fehlstartWeg() {
        if (!engine.blendetAus || stoppSpaet) return
        engine.stop(); _position.value = 0
    }

    /** Der Song blendet gerade in Ruhe aus (Stopp nach der Hälfte). */
    private fun klingtNoch() = engine.blendetAus && stoppSpaet

    /** Beim Ausblenden etwas anderes gewählt: Das steht sofort groß da und liegt danach bereit. */
    private fun imAusklangGewaehlt() { if (klingtNoch()) _zustand.update { it.copy(klingtAus = true) } }

    /** Gestoppt und schon einen anderen gewählt: Haken, der gewählte liegt bereit, nichts startet von selbst. */
    private fun songBeendet() {
        val z = _zustand.value
        if (ablage.jetzt.song(z.songId) == null) return
        gestoppt = null
        if (z.setId == null) { freiFertig("gestoppt"); return }
        // Sonst braucht es keinen Hinweis: Der nächste Song steht groß da (30.12.).
        weiter("gestoppt")
    }

    /** Pause/Ansage abbrechen und den nächsten Song sofort starten. */
    fun pauseUeberspringen() {
        if (_zustand.value.pause == null) return
        pauseJob?.cancel(); engine.notizStoppen()
        nachPauseStarten()
    }

    /** Der Song gilt als gespielt, der nächste liegt bereit. */
    private fun weiter(art: String) {
        val z = _zustand.value
        val setId = z.setId ?: return
        val songId = z.songId
        if (songId != null) {
            // 18.12.: die Stelle vom Stopp-Tipp (nach dem Ausblenden stünde hier 0:00).
            protokoll(art, songId, setId, stoppPosMs ?: engine.positionMs)
            stoppPosMs = null
            abhaken(setId, songId)
            zwischenDenSongs(songId)
        }
        if (setDanachBeginnen()) return
        val kommt = ablage.jetzt.kommtNach(setId, songId, _zustand.value.danachIn(setId))
        if (kommt == null) { setFertig(setId); return }
        laden(kommt, setId)
        _zustand.update { it.copy(spielt = false) }
    }

    /** Läuft gerade ein Song oder wurde er angespielt und pausiert (nicht die Pause zwischen Songs)? */
    fun angespielt(): Boolean {
        val z = _zustand.value
        return z.spielt || (z.pause == null && engine.hatSpuren && engine.positionMs > 0)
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
        // Wurde das gewählte Set inzwischen gelöscht, geht es im alten weiter.
        if (ablage.jetzt.set(danach) == null) { _zustand.update { it.copy(setDanach = null) }; return false }
        setBereitlegen(danach)
        // Set-Name und erster Song stehen groß auf dem Hauptbildschirm, kein Hinweis darüber (30.12.).
        return true
    }

    /**
     * Set aktiv machen. Läuft gerade ein Song, wird er nicht unterbrochen und das Set beginnt erst
     * danach (früher wurde es sofort aktiv: der Song bekam dann keinen Haken, die Automatik stand
     * und als Nächstes kam ein Song aus dem anderen Set). In der Pause zwischen zwei Songs endet
     * die Automatik und das Set liegt sofort bereit.
     *
     * 30.12.: Das Set, das schon dran ist, noch einmal angetippt, ändert nichts mehr (nur ein gewähltes
     * Folge-Set ist wieder weg). Vorher brach das in der Pause die Automatik ab und legte den ersten
     * offenen Song hin, auch wenn Jan nur vom Gig zurück zur Liste wollte.
     */
    fun setWaehlen(setId: Long) {
        fehlstartWeg()
        val z0 = _zustand.value
        if (z0.setId == setId && z0.songId != null && !z0.probe) {
            _zustand.update { it.copy(setDanach = null, danach = it.danach?.takeIf { d -> d.setId == setId }) }
            if (angespielt() || z0.pause != null || !hakenPruefen(setId)) return
        }
        if (angespielt() && !z0.probe) {
            // 21.11. (Jan: Set ließ sich nicht öffnen, solange ein Song auf Pause stand): Nur ein
            // Song, der wirklich läuft, schiebt das neue Set nach hinten. Ein angehaltener Song wird
            // beendet (bekommt keinen Haken), das gewählte Set liegt sofort bereit.
            if (z0.spielt || klingtNoch()) {
                // Neuer Tag: Die alten Haken gehen schon jetzt weg, sonst zeigt „Danach“ einen anderen Song, als dann kommt.
                hakenPruefen(setId)
                _zustand.update { it.copy(setDanach = setId) }
                imAusklangGewaehlt()
                return
            }
            engine.stop(); _position.value = 0
        }
        if (z0.pause != null) {
            pauseJob?.cancel(); engine.notizStoppen()
            _zustand.update { it.copy(pause = null, pauseWartet = false, spielt = false) }
        }
        // Selbst gewählt: Jan schaut auf die Liste, nicht auf „Als Nächstes“.
        _zustand.update { it.copy(nachSong = null) }
        setBereitlegen(setId)
    }

    /**
     * Ein Gig wurde gerade angelegt oder kopiert (31.12.): Sein erstes Set ist gleich dran, damit das Archiv
     * sofort zu ihm gehört und alle Songs frei sind. Vorher zeigte es weiter die grauen Songs des alten Gigs.
     * Nicht, wenn gerade etwas läuft, und nicht bei einem Gig, der erst an einem anderen Tag ist ([datum]).
     */
    fun neuerGig(setId: Long?, datum: Long) {
        val z = _zustand.value
        if (setId == null || (datum > 0 && datum != heute())) return
        if (z.spielt || z.pause != null || z.probe || angespielt() || engine.blendetAus) return
        setWaehlen(setId)
    }

    /** [setId] ist dran, sein erster offener Song liegt bereit (oder der mit dem Schild). Es läuft nichts. */
    private fun setBereitlegen(setId: Long) {
        // Ein Schild in einem anderen Set gilt nicht mehr; eins in diesem Set bestimmt den Anfang (unten).
        _zustand.update { (if (it.setId != setId) it.copy(setDurch = null, setDanach = null) else it.copy(setDanach = null)).copy(danach = it.danach?.takeIf { d -> d.setId == setId }) }
        val z = _zustand.value
        if (z.spielt) { _zustand.update { it.copy(setId = setId, probe = false) }; return }
        // Neuer Tag, neue Haken (18.12.): vor dem ersten Song des Tages sind alle wieder offen.
        hakenPruefen(setId)
        val erster = ablage.jetzt.kommtNach(setId, null, _zustand.value.danachIn(setId))
        if (erster == null) {
            engine.entladen()
            _zustand.update { it.copy(setId = setId, songId = null, probe = false, dauerMs = 0) }
            return
        }
        laden(erster, setId)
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
     * ([kommtNach]) und ist danach im Archiv grau. [still] = aus dem Archiv: kein Band über der Liste,
     * das Ergebnis steht am Song selbst (Schild BEREIT/DANACH) und in der Leiste.
     *
     * Schon gespielt (31.12., Jan: „Ich brauche auch kein Kindermädchen“): Er kommt sofort, ohne Frage.
     * Seinen Haken behält er, sonst käme er nach einem Fehltipp später von selbst noch einmal.
     */
    fun vorziehen(setId: Long, songId: Long, still: Boolean = false) {
        fehlstartWeg()
        val z = _zustand.value
        if (z.probe) { hinweis("Erst das Probehören beenden."); return }
        if (songId == z.songId && setId == z.setId) return
        val song = ablage.jetzt.song(songId) ?: return
        if (setId != z.setId) hakenPruefen(setId)
        val vorSets = gigStand(setId) ?: return
        val melden = { v: Vorher, text: String -> if (still) { vorher = null; rueckJob?.cancel(); _zustand.update { it.copy(rueckgaengig = null) } } else merken(v, text) }
        // 21.11.: Antippen in einem ANDEREN Set, während ein Song läuft (Vorschau des Folge-Sets):
        // Der laufende Song bleibt unberührt. Das Set beginnt danach, und zwar mit dem angetippten.
        // 30.12.: auch, wenn gerade ein freier Song ohne Set läuft (der wurde sonst mittendrin abgeschnitten).
        val laeuft = angespielt()
        if (laeuft && z.setId != setId) {
            _zustand.update { it.copy(setDanach = setId, danach = Wahl(setId, songId)) }
            imAusklangGewaehlt()
            val name = ablage.jetzt.set(setId)?.name ?: "Set"
            melden(Vorher(setId, vorSets, z.songId, true, z.songId, z.danach, z.setDanach, z.setId), "Nach diesem Song: „$name“ mit „${song.titel}“.")
            return
        }
        val text: String
        if (laeuft) {
            // Der letzte Tipp gilt: War schon ein Folge-Set gewählt, kommt trotzdem erst dieser Song (30.12.).
            _zustand.update { it.copy(danach = Wahl(setId, songId), setDanach = null) }
            imAusklangGewaehlt()
            z.songId?.let { vorladen(setId, it) }
            text = "„${song.titel}“ kommt als Nächstes."
        } else {
            laden(song, setId)
            // Gewählt: Eine wartende Pause (Archiv offen) zählt jetzt weiter herunter.
            _zustand.update { it.copy(setDurch = null, setDanach = null, danach = null) }
            wartetArchiv = false; wartenAnwenden()
            text = if (z.pause != null) "„${song.titel}“ kommt nach der Pause." else "„${song.titel}“ liegt bereit."
        }
        melden(Vorher(setId, vorSets, z.songId, laeuft, _zustand.value.songId, z.danach, z.setDanach, z.setId), text)
    }

    /**
     * Song aus dem Set nehmen (Einstellungen, „Songs dazu“). Trug er das Schild DANACH, ist es weg (30.12.):
     * Vorher galt er dann als Spontan-Song und startete trotzdem von selbst als Nächster.
     */
    fun ausSetNehmen(setId: Long, songId: Long) {
        schildWeg(songId)
        ablage.aendern { it.ausSetNehmen(setId, songId) }
        val z = _zustand.value
        if (z.setId == setId && !z.probe) z.songId?.let { vorladen(setId, it) }
    }

    /**
     * Set umstellen oder seine Haken löschen (30.12.). Läuft nichts und lag der erste offene Song bereit,
     * liegt danach der neue erste bereit. Vorher startete Play noch den alten. [vonVorn] = in jedem Fall.
     */
    fun setOrdnen(setId: Long, vonVorn: Boolean = false, aenderung: (Bestand) -> Bestand) {
        val z = _zustand.value
        val vorher = ablage.jetzt.kommtNach(setId, null, null)?.id
        ablage.aendern(aenderung)
        if (z.setId != setId || z.probe || z.songId == null) return
        if (angespielt() || z.pause != null || engine.blendetAus) { vorladen(setId, z.songId); return }
        val neu = ablage.jetzt.kommtNach(setId, null, null)?.id ?: return
        // Haken gelöscht: Auch der gestoppte Song ist wieder offen.
        if (vonVorn) gestoppt = null
        if (neu != z.songId && (vonVorn || z.songId == vorher)) setBereitlegen(setId)
    }

    private fun schildWeg(songId: Long) = _zustand.update { if (it.danach?.songId == songId) it.copy(danach = null) else it }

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
        // 30.12.: Ans Ende heißt ans Ende. Mit dem Schild DANACH wäre er trotzdem gleich drangekommen.
        schildWeg(songId)
        if (z.setId == setId) z.songId?.let { vorladen(setId, it) }
        // laeuft = true: Rückgängig stellt nur die Reihenfolge zurück und lädt den aktuellen Song nicht neu.
        merken(Vorher(setId, vorSets, z.songId, true, z.songId, z.danach, z.setDanach, z.setId), "„${song.titel}“ steht jetzt am Ende.")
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
            _zustand.update { it.copy(danach = v.danach, setDanach = v.setDanach, klingtAus = false) }
            if (z.setId == v.setId) z.songId?.let { vorladen(v.setId, it) }
        } else {
            val alt = ablage.jetzt.song(v.songId)
            // 30.12.: Auch das Set von vorher ist wieder dran (der Tipp konnte in einem anderen Set gewesen sein).
            if (alt != null) {
                laden(alt, v.altSetId, frei = v.altSetId == null)
                // Er war gestoppt und liegt jetzt wieder so da: Der Haken kommt beim nächsten Wechsel neu.
                gestoppt = gestopptAbgehakt?.takeIf { it.songId == alt.id }
            }
            else { engine.entladen(); _position.value = 0; _zustand.update { it.copy(songId = null, setId = v.altSetId, dauerMs = 0) } }
            _zustand.update { it.copy(danach = v.danach, setDanach = v.setDanach) }
        }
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
        if (!z.probe) { vorProbe = z.songId; vorProbeMs = if (engine.hatSpuren && !engine.blendetAus) engine.positionMs else 0L }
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
        val song = ablage.jetzt.song(vorProbe); vorProbe = null
        val setId = z.setId?.takeIf { ablage.jetzt.set(it) != null }
        when {
            // Ohne Set: Der frei gewählte Song liegt nach dem Probehören wieder bereit. Mit Set genauso, auch
            // ein Spontan-Song, der nicht im Set steht (30.12., vorher lag dann der erste offene da).
            song != null -> {
                laden(song, setId, frei = setId == null)
                if (vorProbeMs > 0) { engine.seek(vorProbeMs); _position.value = engine.positionMs }
            }
            setId != null -> setBereitlegen(setId)
        }
        vorProbeMs = 0L
    }

    /** Der Laptop hat Musikdateien gebracht: Was schon geladen war, käme sonst noch aus der alten Datei (30.12.). */
    fun musikNeuGelesen() {
        engine.vorratWeg()
        val z = _zustand.value
        if (z.probe || z.pause != null || angespielt()) return
        ablage.jetzt.song(z.songId)?.let { laden(it, z.setId, frei = z.setId == null) }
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

    // In der Pause gehört die Ansage der Automatik (30.12.): Wer sie von einer anderen Seite aus stoppte
    // oder ersetzte, ließ die Pause hängen.
    fun notizAnhoeren(pfad: String, fertig: () -> Unit) {
        if (_zustand.value.pause != null) { hinweis("Geht erst nach der Pause."); fertig(); return }
        engine.notizSpielen(pfad) { fertig() }
    }
    fun notizStoppen() { if (_zustand.value.pause == null) engine.notizStoppen() }

    // ── Intern ───────────────────────────────────────────────────────────────

    /** [frei] = ohne Set aus dem Archiv (18.12.): das Set wird abgewählt statt behalten. */
    private fun laden(song: Song, setId: Long?, probe: Boolean = false, frei: Boolean = false) {
        endeBehandelt = false
        if (!probe) gestoppterFertig(song.id)
        val spuren = Spuren.finden(app, song.pfad)
        if (spuren.isEmpty()) {
            _zustand.update { it.copy(fehler = "Keine Audiodatei für „${song.titel}“ gefunden. Ist der Ordner noch da?") }
        }
        engine.laden(song.id, spuren, song.mix)
        _position.value = 0
        // Der Song mit dem Schild ist jetzt selbst dran: das Schild hat seine Arbeit getan.
        _zustand.update { it.copy(songId = song.id, setId = if (frei) null else setId ?: it.setId, probe = probe, dauerMs = song.dauerMs, spielt = false, klingtAus = false, danach = it.danach?.takeIf { d -> d.songId != song.id }) }
        if (!probe && setId != null) vorladen(setId, song.id)
    }

    /** Jan nimmt einen anderen Song: Der davor nach der Hälfte gestoppte ist damit gespielt und bekommt seinen Haken. */
    private fun gestoppterFertig(neuerSong: Long) {
        val g = gestoppt?.takeIf { it.songId != neuerSong } ?: return
        gestoppt = null
        if (g.tag != heute()) return
        gestopptAbgehakt = g
        protokoll("gestoppt", g.songId, g.setId, g.nachMs)
        if (g.setId != null) abhaken(g.setId, g.songId) else tagesbuch.freiGespielt(OHNE_GIG, g.songId, heute())
    }

    private fun vorladen(setId: Long, songId: Long) {
        val s = ablage.jetzt.kommtNach(setId, songId, _zustand.value.danachIn(setId)) ?: return
        haupt.launch {
            val spuren = withContext(Dispatchers.IO) { Spuren.finden(app, s.pfad) }
            if (_zustand.value.songId == songId) engine.vorladen(s.id, spuren, s.mix)
        }
    }

    private fun abspielen() {
        if (!engine.hatSpuren) return
        endeBehandelt = false
        stoppPosMs = null
        wartetArchiv = false; wartetHand = false
        val frisch = _zustand.value.let { z -> !z.probe && engine.positionMs == 0L && z.songId != null }
        if (frisch) gestoppt = null
        _zustand.value.let { z -> if (frisch) z.songId?.let { protokoll("Start", it, z.setId, null) } }
        engine.play()
        // Probehören zählt nicht als Weiterspielen: der Set-Ende-Hinweis bleibt dann stehen.
        _zustand.update { it.copy(spielt = true, klingtAus = false, setDurch = if (it.probe) it.setDurch else null, nachSong = if (it.probe) it.nachSong else null, startNr = if (frisch) it.startNr + 1 else it.startNr) }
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
