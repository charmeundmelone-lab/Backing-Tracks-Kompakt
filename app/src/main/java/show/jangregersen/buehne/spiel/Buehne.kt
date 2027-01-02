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
import show.jangregersen.buehne.audio.Dateicheck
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
import show.jangregersen.buehne.daten.Raus
import show.jangregersen.buehne.daten.ausSetNehmen
import show.jangregersen.buehne.daten.dazu
import show.jangregersen.buehne.daten.einfuegenNach
import show.jangregersen.buehne.daten.folgeSet
import show.jangregersen.buehne.daten.hakenWeg
import show.jangregersen.buehne.daten.rausMerken
import show.jangregersen.buehne.daten.wiederRein
import show.jangregersen.buehne.daten.zeilen
import show.jangregersen.buehne.daten.spielTag
import show.jangregersen.buehne.daten.letzterSpieltag
import show.jangregersen.buehne.daten.minutenRuhe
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
/** In der Pause einen anderen Song gewählt: So lange bleibt mindestens, um den Kapo umzusetzen (1.1.2027). */
private const val NEU_GEWAEHLT_SEK = 10

/**
 * Ab hier war ein angefangener Song dran (1.1.2027). Darunter ist es ein Fehlstart: Da liefen erst Ansage und
 * Einzähler, und der Song bleibt offen.
 */
const val WAR_DRAN_AB_MS = 10_000L

/** Erst so lange nach einer Wahl nimmt derselbe Tipp sie wieder zurück (davor war es ein ungeduldiger Doppeltipp). */
private const val NOCHMAL_AB_MS = 1500L

/** So kurz nach einem Start oder Songende gilt ein Tipp auf Play nicht ([Buehne.playTipp]). */
private const val PLAY_SPERRE_MS = 700L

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

/** Liegt das letzte Nachsehen so lange zurück, schaut TrikTrak in Ruhe wieder nach den Musikdateien: nach dem Soundcheck also noch einmal vor dem Auftritt. */
private const val DATEIEN_ALLE_MS = 30 * 60_000L

/** Was Jan tun kann, wenn eine Musikdatei fehlt: Die Werkstatt kopiert beim Abgleichen alles, was auf dem Mudita fehlt. */
private const val DATEI_RAT = "Am Laptop „Abgleichen“ holt sie zurück."
private const val UNGESICHERT = "Der Speicher ist voll. Deine letzte Änderung gilt, ist aber noch nicht gesichert. TrikTrak versucht es weiter."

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
        /**
         * Songs, die Jan eben aus dem Set genommen hat (1.1.2027). Bis der nächste Song startet, stehen sie
         * durchgestrichen an ihrem Platz, ein Tipp holt sie zurück.
         */
        val raus: List<Raus> = emptyList(),
        /** Der Song, der vor dem jetzigen lief. Dahinter steht ein Archiv-Song in der Liste (1.1.2027). */
        val zuletzt: Long? = null,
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
        /**
         * [nachSong] ging von selbst zu Ende, und TrikTrak hat den nächsten hingelegt. Nur dann steht der groß da
         * (1.1.2027, Jan: „Diese große Karte ist ja eigentlich nur dazu gedacht“). false = Jan hat ihn beendet, weil er
         * schon etwas anderes gewählt hatte.
         */
        val vonSelbst: Boolean = false,
        /** Der Song blendet aus (Stopp oder „Jetzt“), und Jan hat schon etwas anderes gewählt. */
        val klingtAus: Boolean = false,
        /** Zählt die Songenden: Hat Jan die große Anzeige weggetippt, kommt sie nach dem nächsten Song wieder. */
        val endeNr: Int = 0,
        /**
         * Der gewählte Song (27.11., statt Umsortieren): angetippt, während ein anderer lief. Er bleibt an
         * seinem Platz und kommt als Nächstes; danach geht es mit dem ersten offenen Song von oben weiter.
         * Immer nur einer, ein neuer Tipp ersetzt ihn.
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
        /** Jan hat selbst etwas für danach gewählt, einen Song oder ein Set. Dann gibt es den Knopf „Jetzt“ (1.1.2027). */
        val gewaehlt: Boolean get() = danach != null || setDanach != null
        /** [songId] ist eben herausgenommen worden. */
        fun istRaus(songId: Long?): Boolean = songId != null && raus.any { it.eintrag.songId == songId }
    }

    data class Eingriff(val tat: Tat, val name: String) {
        val text: String get() = when (tat) {
            Tat.SCHLEIFE -> "Im Kreis: $name"
            Tat.NOCHMAL -> "Gleich nochmal: $name"
            else -> "Gleich: $name"
        }
    }

    /** Der gewählte Song und das Set, in dem er drankommt; [setId] null = frei aus dem Archiv. */
    data class Wahl(val setId: Long?, val songId: Long)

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

    private val _fehlend = MutableStateFlow<Set<Long>>(emptySet())
    /**
     * Songs ohne lesbare Musikdatei (1.1.2027). In den Listen steht dann „Musikdatei fehlt“, damit Jan es vor dem
     * Auftritt merkt und nicht erst, wenn er den Song braucht.
     */
    val fehlend: StateFlow<Set<Long>> = _fehlend.asStateFlow()
    private var dateienUm = NIE

    private var endeBehandelt = false
    /** Song, der vor dem Probehören bereitlag. */
    private var vorProbe: Long? = null
    /** Angehaltene Stelle dieses Songs: Nach dem Probehören steht er wieder dort, nicht am Anfang (30.12.). */
    private var vorProbeMs = 0L
    /**
     * Was angefangen war, war dran (1.1.2027). Silvester brach Jan „Landslide“ zweimal ab, und es kam immer wieder,
     * weil nach jedem Song der erste offene drankommt. Jetzt bekommt ein angefangener Song seinen Haken, sobald Jan
     * einen anderen nimmt, und steht grau an seinem Platz. Stoppt er ihn nur, liegt er weiter bereit. [nachMs] = die
     * weiteste Stelle, bis zu der er lief; unter [WAR_DRAN_AB_MS] war es ein Fehlstart und zählt nicht.
     */
    private data class Angefangen(val songId: Long, val setId: Long?, val tag: Long, val nachMs: Long = 0L, val vonMs: Long = 0L) {
        /** Über die Hälfte: Da hat Jan nur das Ende abgekürzt, der Song ist gespielt. Davor war er nur angespielt. */
        val ganz: Boolean get() = vonMs > 0 && nachMs * 2 >= vonMs
    }
    private var angefangen: Angefangen? = null
    /** „Jetzt“ blendet gerade den alten Song aus: Was dann gewählt ist, startet gleich danach. */
    private var gleichStarten = false
    /** Live mit „+“ dazugeholt: Mehrere kommen in der Reihenfolge, in der Jan sie antippt. */
    private val dazugeholt = mutableListOf<Long>()
    /** In der Pause wurde ein anderer Song gewählt: Der Countdown lässt ihm noch [NEU_GEWAEHLT_SEK]. */
    private var neuGewaehlt = false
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

    init {
        engine.onFehler = { songId, grund ->
            Log.w(TAG, "Song $songId: $grund")
            _fehlend.update { it + songId }
            _zustand.update { it.copy(fehler = "Die Musikdatei von „${ablage.jetzt.song(songId)?.titel}“ lässt sich nicht öffnen. $DATEI_RAT") }
        }
        haupt.launch {
            ablage.ungesichert.collect { u ->
                if (u) _zustand.update { it.copy(fehler = UNGESICHERT) }
                else _zustand.update { if (it.fehler == UNGESICHERT) it.copy(fehler = null) else it }
            }
        }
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
        // Bleibt stehen, bis Jan es wegtippt: Nach einem leeren Akku startet der Prozess im Hintergrund, ein Hinweis
        // wäre längst vorbei, wenn er hinsieht (1.1.2027).
        if (ablage.verloren) _zustand.update { it.copy(fehler = "Die Daten sind nicht lesbar, darum ist TrikTrak leer. Die Musik ist noch da. Den letzten Stand holst du am Laptop unter „Sicherungen“ zurück.") }
        else if (ablage.gerettet) _zustand.update { it.copy(fehler = "Die Daten waren beschädigt. Es gilt der letzte lesbare Stand. Bitte Sets kurz prüfen.") }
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
        // Der gewählte Song wurde gelöscht: Es kommt der nächste offene.
        if (z.danach != null && ablage.jetzt.song(z.danach.songId) == null) wahlWeg(z.danach.songId)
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
            umgeschaltetUm = SystemClock.elapsedRealtime()
            if (engine.gerissen) songGerissen() else songEnde()
            return
        }
        if (z.pause != null || z.spielt) return
        val uhr = SystemClock.elapsedRealtime()
        if (sichtbar && uhr - dateienUm > DATEIEN_ALLE_MS) { dateienUm = uhr; dateienPruefen() }
        // Einmal pro Minute: Ist ein neuer Tag angebrochen, sind die Haken von gestern weg (18.12.).
        if (uhr - letzteTagPruefung > 60_000L) {
            letzteTagPruefung = uhr
            // Lässt sich immer noch nichts speichern, kommt die Warnung wieder: Der letzte Songstart oder ein Tipp hat sie weggenommen.
            if (ablage.ungesichert.value && z.fehler == null) _zustand.update { it.copy(fehler = UNGESICHERT) }
            tagesbuch.tagPruefen(heute())
            if (!z.probe) {
                // Der Soundcheck endete mit Pause statt Stopp: Nach einer Stunde Ruhe ist auch der vorbei.
                if (angespielt() && stundeRuhe()) anDenAnfang()
                if (!angespielt()) {
                    if (hakenPruefen(z.setId)) { z.setId?.let { setBereitlegen(it) }; return }
                    // Lag noch der zuletzt geprobte Song da, liegt jetzt wieder der erste offene bereit.
                    if (soundcheckVorbei(z.setId)) { z.setId?.let { setBereitlegen(it) }; return }
                }
            }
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

    /** Ist jede Musikdatei da? Gemeldet wird nur, was neu fehlt. */
    private fun dateienPruefen() {
        haupt.launch {
            // Erst den ersten Song in Ruhe laden lassen. Läuft inzwischen einer, wird in der nächsten Ruhe nachgesehen.
            delay(3000)
            if (_zustand.value.let { it.spielt || it.pause != null }) { dateienUm = NIE; return@launch }
            val songs = ablage.jetzt.songs
            suspend fun nachsehen() = withContext(Dispatchers.IO) { Dateicheck.fehlend(app, songs) }
            var weg = nachsehen()
            // Gleich nach dem Einschalten ist der Speicher manchmal noch nicht so weit: erst noch einmal nachsehen.
            if (weg.size > 1 && weg.size == songs.size) { delay(5000); weg = nachsehen() }
            val neu = weg - _fehlend.value
            _fehlend.value = weg
            if (neu.isEmpty()) return@launch
            val titel = songs.filter { it.id in neu }.map { "„${it.titel}“" }
            _zustand.update {
                it.copy(fehler = when {
                    weg.size == songs.size -> "TrikTrak kommt nicht an die Musikdateien. Starte den Mudita einmal neu. Hilft das nicht, am Laptop „Abgleichen“."
                    titel.size == 1 -> "Bei ${titel[0]} fehlt die Musikdatei. $DATEI_RAT"
                    else -> "Bei ${titel.size} Songs fehlt die Musikdatei: ${titel.take(3).joinToString(", ")}${if (titel.size > 3) " …" else ""}. $DATEI_RAT"
                })
            }
        }
    }

    private fun songEnde() {
        val z = _zustand.value
        val songId = z.songId ?: return
        val setId = z.setId
        if (z.probe) {
            anDenAnfang()
            _zustand.update { it.copy(spielt = false) }
            dienstAus()
            return
        }
        angefangen = null
        protokoll("zu Ende", songId, setId, null)
        abhaken(setId, songId)
        zwischenDenSongs(songId, vonSelbst = true)
        if (setId == null) { freiWeiter(); return }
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

    /**
     * Die Musikdatei ließ sich mitten im Song nicht weiterlesen, auch nicht beim zweiten Versuch (1.1.2027). Das ist
     * kein Songende: kein Haken, und nichts startet von selbst. Der Song liegt wieder am Anfang bereit.
     */
    private fun songGerissen() {
        val z = _zustand.value
        if (!z.probe) protokoll("abgerissen", z.songId ?: return, z.setId, engine.positionMs)
        anDenAnfang()
        _zustand.update { it.copy(spielt = false, fehler = "Der Ton ist mitten im Song abgerissen. Play startet ihn von vorn.") }
        dienstAus()
    }

    /** [fertigId] ist vorbei. Ging er [vonSelbst] zu Ende, steht ab jetzt groß da, was Jan für den nächsten Song umgreifen muss. */
    private fun zwischenDenSongs(fertigId: Long, vonSelbst: Boolean) =
        _zustand.update { it.copy(nachSong = fertigId, nachSet = it.setId, vonSelbst = vonSelbst, endeNr = it.endeNr + 1) }

    /**
     * Haken für [songId], und der Gig merkt sich den Spieltag (für „Neuer Tag, neue Haken“). Kam der Song aus dem
     * Archiv, steht er ab jetzt im Set (1.1.2027, Jan: „songs müssen während des spielens leicht hinzugefügt werden
     * können“). Steht er in einem anderen Set des Gigs, bekommt er den Haken dort. Hat Jan ihn herausgenommen,
     * während er lief, bleibt er draußen; im Archiv ist er dann trotzdem grau. [setId] null = ohne Set gespielt.
     *
     * [ganz] = false: Er war nur angespielt. Dann hakt ihn das nur ab, wenn er im Set steht (sonst käme er gleich
     * wieder), und bloß für diesen Auftritt ([soundcheckVorbei]). Ins Set kommt er dadurch nicht.
     */
    private fun abhaken(setId: Long?, songId: Long, ganz: Boolean = true) {
        if (ablage.jetzt.song(songId) == null) return // inzwischen gelöscht
        val gig = ablage.jetzt.gigVonSet(setId)
        if (setId == null || gig == null) { if (ganz) tagesbuch.freiGespielt(OHNE_GIG, songId, heute()); return }
        val z = _zustand.value
        if (ganz && !z.istRaus(songId)) ablage.aendern { it.einfuegenNach(setId, songId, z.zuletzt) }
        val wo = ablage.jetzt.setMit(setId, songId)
        val schonGespielt = ablage.jetzt.set(wo)?.eintraege?.any { it.songId == songId && it.gespielt } == true
        when {
            wo != null -> ablage.aendern { it.eintragAendern(wo, songId) { e -> e.copy(gespielt = true) } }
            ganz -> tagesbuch.freiGespielt(gig.id, songId, heute())
        }
        if (ganz) tagesbuch.ganzGespielt(gig.id, songId)
        else if (!schonGespielt && (wo != null || z.istRaus(songId))) tagesbuch.nurAngespielt(gig.id, songId, heute())
        // Eben herausgenommen: Holt Jan ihn jetzt zurück, ist er gespielt und kommt nicht gleich noch einmal dran.
        _zustand.update { it.copy(zuletzt = if (wo != null) songId else it.zuletzt, raus = it.raus.map { r -> if (r.eintrag.songId == songId) r.copy(eintrag = r.eintrag.copy(gespielt = true)) else r }) }
        tagesbuch.gigGespielt(gig.id, heute())
    }

    /**
     * Nach dem Soundcheck (1.1.2027, laut Protokoll macht Jan den oft Stunden vor dem Gig): Was er nur angespielt hat, ist
     * nach einer Stunde Ruhe wieder offen. Während des Auftritts bleibt es grau, auch in der Pause zwischen zwei Sets.
     * Ganz gespielte Songs behalten ihren Haken bis zum nächsten Tag.
     *
     * Der zuletzt geprobte hat noch gar keinen Haken: Den bekäme er erst abends, sobald Jan den ersten Song nimmt, und
     * fehlte dann den ganzen Auftritt. Auch er gilt wieder als nicht angefangen. true = er lag noch bereit.
     */
    private fun soundcheckVorbei(setId: Long?): Boolean {
        val gig = ablage.jetzt.gigVonSet(setId) ?: return false
        val ids = tagesbuch.angespielt(gig.id)
        val letzter = angefangen?.takeIf { !it.ganz && selberGig(it.setId, setId) }
        if (setId == null || (ids.isEmpty() && letzter == null) || !stundeRuhe()) return false
        if (letzter != null) angefangen = null
        // Der letzte Song vom Soundcheck sagt nicht, wohin abends ein Archiv-Song gehört.
        _zustand.update { it.copy(zuletzt = null) }
        if (ids.isNotEmpty()) {
            tagesbuch.angespieltWeg(gig.id)
            setOrdnen(setId) { it.hakenWeg(gig.id, ids) }
        }
        return letzter != null && letzter.songId == _zustand.value.songId
    }

    /** Seit einer Stunde ist laut Protokoll kein Song gestartet, zu Ende gegangen oder gestoppt worden. */
    private fun stundeRuhe(): Boolean = (minutenRuhe(protokollZeilen(), java.time.LocalDateTime.now()) ?: 0) >= 60

    /** Merkt sich, wie weit der angefangene Song schon war. Vor allem, was ihn an den Anfang stellt oder entlädt. */
    private fun stelleMerken() {
        val a = angefangen ?: return
        if (engine.geladeneSongId == a.songId && !_zustand.value.probe) angefangen = a.copy(nachMs = maxOf(a.nachMs, engine.positionMs), vonMs = engine.dauerMs)
    }

    private fun anDenAnfang() { stelleMerken(); engine.stop(); _position.value = 0 }

    /**
     * Jan nimmt jetzt [neuerSong] (null = irgendetwas anderes): Der angefangene davor war damit dran. Er bekommt seinen
     * Haken, außer es war ein Fehlstart. Siehe [Angefangen].
     */
    private fun angefangenerWarDran(neuerSong: Long?, neuesSet: Long? = null) {
        stelleMerken()
        val a = angefangen?.takeIf { it.songId != neuerSong || !selberGig(it.setId, neuesSet) } ?: return
        angefangen = null
        if (a.tag != heute()) return
        protokoll("gestoppt", a.songId, a.setId, a.nachMs)
        if (a.nachMs >= WAR_DRAN_AB_MS) abhaken(a.setId, a.songId, a.ganz)
    }

    /** Nachmittags geprobt, abends im neuen Gig derselbe erste Song: Das ist ein neuer Anfang, sein Haken gehört in den neuen Gig. */
    private fun selberGig(a: Long?, b: Long?): Boolean = a == b || ablage.jetzt.gigVonSet(a)?.let { it.id == ablage.jetzt.gigVonSet(b)?.id } == true

    /**
     * Ohne Set (18.12.) ist der Song vorbei. Hat Jan schon den nächsten angetippt, liegt der bereit (startet nicht
     * von selbst).
     */
    private fun freiWeiter() {
        val z = _zustand.value
        anDenAnfang()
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
        // Der letzte Song von gestern sagt nicht, wohin heute ein Archiv-Song gehört.
        _zustand.update { it.copy(zuletzt = null) }
        hinweis("Neuer Tag: In „${gig.name}“ sind alle Songs wieder offen.")
        return true
    }

    private fun protokollZeilen(): List<String> =
        runCatching { File(app.filesDir, if (ablage.testmodus) "protokoll-test.txt" else "protokoll.txt").readLines() }.getOrDefault(emptyList())

    /**
     * Ohne Set (18.12., Jan: „Songs ausschließlich aus dem Archiv heraus spielen“): Tipp im Archiv.
     * Läuft ein Song, liegt der angetippte danach bereit (er startet nicht von selbst). Sonst liegt er
     * sofort bereit, auch wenn einer auf Pause steht ([vorziehen]). Ein neuer Tipp ersetzt die Wahl, derselbe
     * noch einmal nimmt sie zurück.
     */
    fun frei(songId: Long) {
        val z = _zustand.value
        if (z.probe) { hinweis("Erst das Probehören beenden."); return }
        val song = ablage.jetzt.song(songId) ?: return
        if (songId == z.songId && z.setId == null) return
        if (klingt()) { danachWaehlen(Wahl(null, songId), z.setDanach); return }
        laden(song, null, frei = true)
        _zustand.update { it.copy(setDurch = null, setDanach = null, danach = null) }
    }

    /** „Frei spielen“ in der Übersicht: Jan spielt aus dem Archiv, ohne Set. Läuft gerade ein Song, erst danach. */
    fun ohneSet() {
        val z = _zustand.value
        if (z.probe) { hinweis("Erst das Probehören beenden."); return }
        if (z.setId == null) { _zustand.update { it.copy(setDanach = null) }; return }
        if (klingt()) {
            // Was vorher für danach gewählt war, gilt nicht mehr: Sonst nähme ein Tipp darauf es nur zurück (1.1.2027).
            _zustand.update { it.copy(setDanach = OHNE_SET, danach = it.danach?.takeIf { d -> d.setId == null }) }
            imAusklangGewaehlt()
            return
        }
        ohneSetJetzt()
    }

    /** Aus welchem Gig Jan ins freie Spielen ging: In der Übersicht steht er oben, mit seinen Sets für den Rückweg. */
    var gigVorFrei: Long? = null
        private set

    private fun ohneSetJetzt() {
        ablage.jetzt.gigVonSet(_zustand.value.setId)?.let { gigVorFrei = it.id }
        pauseJob?.cancel(); engine.notizStoppen()
        angefangenerWarDran(null)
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
        neuGewaehlt = false
        laden(kommt, setId)
        if (!engine.lebt) ersatzLaden(kommt, setId)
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
            // Hat Jan während der Ansage einen anderen Song genommen, hat er Zeit zum Umgreifen.
            val sek = if (!lief) fertig.pauseDanach else if (neuGewaehlt) NEU_GEWAEHLT_SEK else if (_zustand.value.pauseWartet) NACH_WARTEN_SEK else 0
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
                    // Anderer Song gewählt (1.1.2027): Er braucht vielleicht einen anderen Kapo, dafür bleiben
                    // mindestens 10 s. Der Warnton kommt dann noch einmal, kurz vor dem neuen Start.
                    if (neuGewaehlt) {
                        neuGewaehlt = false
                        if (gesamtMs - vergangen < NEU_GEWAEHLT_SEK * 1000L) { vergangen = gesamtMs - NEU_GEWAEHLT_SEK * 1000L; warnGespielt = false; engine.notizStoppen() }
                    }
                    val rest = gesamtMs - vergangen
                    if (rest <= 0) break
                    val restSek = ((rest + 999) / 1000).toInt()
                    pauseSetzen(Pause(restSek, maxOf(sek, restSek), if (wartet) "Pause wartet" else "Pause", "Stille Pause bis zum nächsten Song"))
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

    /**
     * Die Musikdatei von [stumm] lässt sich nicht öffnen (1.1.2027): Die Automatik nimmt den nächsten offenen Song, der
     * spielt. Vorher lief die Pause ab, und es blieb still, nach jedem weiteren Song aufs Neue. [stumm] bleibt offen,
     * die Meldung sagt, was ihm fehlt. Spielt keiner, liegt doch er bereit.
     */
    private fun ersatzLaden(stumm: Song, setId: Long) {
        val offen = ablage.jetzt.set(setId)?.eintraege.orEmpty().filter { !it.gespielt && it.songId != stumm.id }
        for (e in offen) { laden(ablage.jetzt.song(e.songId) ?: continue, setId); if (engine.lebt) return }
        laden(stumm, setId)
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
        // Kaputte Datei: Das ist keine Ansage, die Pause danach bleibt. Vorher startete der nächste Song sofort (1.1.2027).
        if (!engine.notizLaeuft) {
            _zustand.update { it.copy(fehler = "$beschreibung lässt sich nicht abspielen, bitte neu aufnehmen") }
            return false
        }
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

    /** Wann zuletzt ein Song losging oder zu Ende war. */
    private var umgeschaltetUm = NIE

    /**
     * Play-Knopf und Taster (1.1.2027). Das E-Ink zeigt alles einen Moment später: Startet der Song gerade von selbst,
     * wollte der Tipp auf Play ihn starten und nicht gleich wieder anhalten. Ging er eben zu Ende, sollte Pause ihn
     * anhalten und nicht den nächsten ohne Pause starten. So ein Tipp gilt deshalb nicht. Stopp wirkt immer.
     */
    fun playTipp() { if (SystemClock.elapsedRealtime() - umgeschaltetUm >= PLAY_SPERRE_MS) playPause() }

    fun playPause() {
        val z = _zustand.value
        if (z.pause != null) { pauseUeberspringen(); return }
        // 30.12.: Genau am Songende getippt, bevor der Takt es gemerkt hat: Der Song ist zu Ende und läuft nicht neu los.
        if (z.spielt && engine.istZuEnde) { takt(); return }
        // Play, während Stopp gerade ausblendet: Song beginnt wieder von vorn (Stopp = an den Anfang).
        if (engine.blendetAus) {
            gleichStarten = false
            anDenAnfang()
            if (!z.klingtAus) { abspielen(); return }
            // Beim Ausblenden schon einen anderen gewählt: Der steht groß da, also startet der (30.12.).
            gewaehlterBereit()
            if (_zustand.value.songId.let { it != null && it != z.songId }) abspielen()
            return
        }
        // Nichts liegt bereit, oder der Song ist inzwischen gelöscht: der nächste offene.
        if (!engine.spielt && ablage.jetzt.song(z.songId) == null) {
            // Kein Hinweis (31.12.): Warum nichts startet, steht schon groß in der Leiste („Song im Archiv wählen“, „Alle Songs gespielt“).
            val setId = z.setId ?: return
            laden(ablage.jetzt.kommtNach(setId, null, z.danachIn(setId)) ?: return, setId)
        }
        if (engine.spielt) { engine.pause(); _zustand.update { it.copy(spielt = false) } }
        else abspielen()
    }

    fun stopp() {
        val z = _zustand.value
        if (z.pause != null) {
            // Der wartende Song steht groß da und startet erst mit Play, das braucht keinen Hinweis.
            pauseJob?.cancel(); engine.notizStoppen()
            _zustand.update { it.copy(pause = null, pauseWartet = false, spielt = false) }
            return
        }
        anDenAnfang()
        _zustand.update { it.copy(spielt = false) }
    }

    /**
     * Stopp-Knopf (27.11., Jan: „Stopp sicherer machen“). Er liegt direkt neben Play; ein Fehlgriff
     * schnitt bisher den Song ab, und Play begann ihn von vorn. 27.11. bis 11.12. wollte Stopp zwei
     * Tipps; seit 12.12. (Jan: „soll auf einen Klick reagieren“) reicht wieder einer. Der Song blendet
     * aus statt hart abzubrechen und steht wieder am Anfang. true = hat angehalten.
     *
     * 31.12. (Jan: „wenn Stopp gedrückt wird, heißt es Stopp und zurück. Zum Anfang … aber nicht automatisch
     * anfangen“): Das gilt immer. 1.1.2027: Hat Jan schon einen anderen Song gewählt, liegt nach dem Stopp der
     * bereit. Vorher lag wieder der alte da, und Play startete den falschen.
     */
    fun stoppTipp(): Boolean {
        val z = _zustand.value
        if (z.pause != null || z.probe) { stopp(); return true }
        // Stopp, während „Jetzt“ noch ausblendet: Der gewählte Song liegt dann bereit, startet aber nicht.
        gleichStarten = false
        // Zweiter Tipp, während er schon ausblendet: nichts tun, der erste gilt.
        if (engine.blendetAus) return true
        // Aus dem Set genommen, während er lief: Auch dann ist der nächste dran, nicht wieder dieser.
        val anderer = z.gewaehlt || z.istRaus(z.songId)
        if (!z.spielt) { if (anderer) gewaehlterBereit() else stopp(); return true }
        stelleMerken()
        // Nach der Hälfte (Outro abgekürzt) blendet er langsamer aus, vorher (Fehlstart) kurz.
        val spaet = engine.dauerMs > 0 && engine.positionMs * 2 >= engine.dauerMs
        // spielt = false sofort: Läuft der Song während des Ausblendens zu Ende, zählt das nicht als Songende.
        _zustand.update { it.copy(spielt = false, klingtAus = anderer) }
        engine.ausblendenUndStoppen(if (spaet) AUSBLENDEN_ENDE_MS else AUSBLENDEN_MS) { ausgeklungen(z.songId) }
        return true
    }

    /**
     * „Jetzt“ in der Leiste (1.1.2027, Jan: „spontane Songwechsel sind durch komische Applogik kompliziert“): Der
     * laufende Song blendet kurz aus, der gewählte startet sofort danach. Erst prüfen, dann ausblenden: Lässt sich
     * der gewählte nicht öffnen, läuft der alte einfach weiter.
     */
    fun jetzt() {
        val z = _zustand.value
        if (z.pause != null) { pauseUeberspringen(); return }
        if (z.probe || z.songId == null || !z.gewaehlt) return
        // Stopp blendet den alten schon aus: Der gewählte startet, sobald er still ist.
        if (engine.blendetAus) { gleichStarten = true; return }
        val ziel = folge(ablage.jetzt, z).song ?: return
        haupt.launch {
            // Zwei Versuche: Kurz danebengehen darf es beim Öffnen, dann soll „Jetzt“ trotzdem wirken.
            repeat(2) { if (!engine.bereit(ziel.id)) engine.vorladen(ziel.id, withContext(Dispatchers.IO) { Spuren.finden(app, ziel.pfad) }, ziel.mix) }
            // Beim Öffnen vergeht ein Moment: Gilt das alles noch?
            val jetzt = _zustand.value
            // Der alte Song ging genau dabei zu Ende: Der gewählte wartet schon in der Pause, „Jetzt“ gilt auch da.
            if (jetzt.pause != null && jetzt.songId == ziel.id) { pauseUeberspringen(); return@launch }
            if (jetzt.songId != z.songId || jetzt.pause != null || engine.blendetAus || folge(ablage.jetzt, jetzt).song?.id != ziel.id) return@launch
            if (!engine.bereit(ziel.id)) {
                val weiter = if (jetzt.spielt) " „${ablage.jetzt.song(z.songId)?.titel}“ läuft weiter." else ""
                _zustand.update { it.copy(fehler = "„${ziel.titel}“ lässt sich nicht öffnen.$weiter") }
                return@launch
            }
            stelleMerken()
            if (!jetzt.spielt || engine.istZuEnde) { endeBehandelt = true; gewaehlterBereit(); abspielen(); return@launch }
            gleichStarten = true
            _zustand.update { it.copy(spielt = false, klingtAus = true) }
            engine.ausblendenUndStoppen(AUSBLENDEN_MS) { ausgeklungen(z.songId) }
        }
    }

    /** [songId] ist ausgeblendet. Ist inzwischen etwas anderes gewählt, liegt das jetzt bereit, nach „Jetzt“ läuft es gleich los. */
    private fun ausgeklungen(songId: Long?) {
        val z = _zustand.value
        val starten = gleichStarten && z.gewaehlt
        gleichStarten = false
        _zustand.update { it.copy(klingtAus = false) }
        if (z.songId != songId || z.spielt) return
        if (!z.klingtAus) { _position.value = 0; return }
        gewaehlterBereit()
        if (starten) abspielen()
    }

    /** Beim Ausblenden etwas anderes gewählt: Das steht sofort groß da und liegt danach bereit. */
    private fun imAusklangGewaehlt() { if (engine.blendetAus) _zustand.update { it.copy(klingtAus = true) } }

    /** Der alte Song ist vorbei, ohne zu Ende zu sein: Der gewählte liegt bereit, nichts startet von selbst. */
    private fun gewaehlterBereit() {
        val z = _zustand.value
        val setId = z.setId
        angefangenerWarDran(null)
        _zustand.update { it.copy(spielt = false, klingtAus = false) }
        z.songId?.let { zwischenDenSongs(it, vonSelbst = false) }
        if (setId == null) { freiWeiter(); return }
        if (setDanachBeginnen()) return
        val kommt = ablage.jetzt.kommtNach(setId, z.songId, _zustand.value.danachIn(setId))
        if (kommt == null) setFertig(setId) else laden(kommt, setId)
    }

    /** Pause/Ansage abbrechen und den nächsten Song sofort starten. */
    fun pauseUeberspringen() {
        if (_zustand.value.pause == null) return
        pauseJob?.cancel(); engine.notizStoppen()
        nachPauseStarten()
    }

    /** Ist gerade ein Song zu hören, auch einer, der ausblendet? Dann gilt ein Tipp für danach, sonst sofort. */
    private fun klingt(): Boolean = _zustand.value.spielt || engine.blendetAus

    /** Läuft gerade ein Song oder wurde er angespielt und pausiert (nicht die Pause zwischen Songs)? */
    fun angespielt(): Boolean {
        val z = _zustand.value
        return z.spielt || (z.pause == null && engine.hatSpuren && engine.positionMs > 0)
    }

    /** Ein Song mit Text läuft oder steht mittendrin auf Pause: Die Zurück-Taste führt dann von der Setliste zum Text (2.1.2027). */
    fun textDran(): Boolean = !_zustand.value.probe && angespielt() && ablage.jetzt.song(_zustand.value.songId)?.lyrics?.isNotBlank() == true

    /**
     * Gewähltes Set beginnt nach dem laufenden Song: jetzt bereitlegen. true = ist passiert.
     * Danach hält die App an (kein Automatik-Übergang in ein anderes Set).
     */
    private fun setDanachBeginnen(): Boolean {
        val danach = _zustand.value.setDanach ?: return false
        pauseJob?.cancel(); engine.notizStoppen()
        anDenAnfang()
        _zustand.update { it.copy(setDanach = null, spielt = false, pause = null, pauseWartet = false) }
        dienstAus()
        if (danach == OHNE_SET) { ohneSetJetzt(); return true }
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
        val z0 = _zustand.value
        if (z0.setId == setId && z0.songId != null && !z0.probe) {
            _zustand.update { it.copy(setDanach = null, danach = it.danach?.takeIf { d -> d.setId == setId }) }
            vorladen()
            if (angespielt() || z0.pause != null || !hakenPruefen(setId)) return
        }
        if (angespielt() && !z0.probe) {
            // 21.11. (Jan: Set ließ sich nicht öffnen, solange ein Song auf Pause stand): Nur ein
            // Song, der wirklich läuft, schiebt das neue Set nach hinten. Ein angehaltener Song wird
            // beendet, das gewählte Set liegt sofort bereit.
            if (klingt()) {
                // Neuer Tag: Die alten Haken gehen schon jetzt weg, sonst zeigt „Danach“ einen anderen Song, als dann kommt.
                hakenPruefen(setId)
                // Ein vorher gewählter Song aus einem anderen Set gilt nicht mehr, wie bei [ohneSet].
                _zustand.update { it.copy(setDanach = setId, danach = it.danach?.takeIf { d -> d.setId == setId }) }
                imAusklangGewaehlt()
                vorladen()
                return
            }
            anDenAnfang()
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
        // Ein Schild in einem anderen Set gilt nicht mehr; eins in diesem Set bestimmt den Anfang (unten). Was Jan in einem
        // anderen Gig herausgenommen hat, geht diesen nichts an: Derselbe Song gälte sonst auch hier als heraus (1.1.2027).
        _zustand.update {
            (if (it.setId != setId) it.copy(setDurch = null, setDanach = null) else it.copy(setDanach = null))
                .copy(danach = it.danach?.takeIf { d -> d.setId == setId }, raus = it.raus.filter { r -> selberGig(r.setId, setId) })
        }
        val z = _zustand.value
        if (z.spielt) { _zustand.update { it.copy(setId = setId, probe = false) }; return }
        // Neuer Tag, neue Haken (18.12.): vor dem ersten Song des Tages sind alle wieder offen.
        if (!hakenPruefen(setId)) soundcheckVorbei(setId)
        dazugeholt.clear()
        val erster = ablage.jetzt.kommtNach(setId, null, _zustand.value.danachIn(setId))
        if (erster == null) {
            angefangenerWarDran(null)
            engine.entladen(); _position.value = 0
            _zustand.update { it.copy(setId = setId, songId = null, probe = false, dauerMs = 0) }
            return
        }
        laden(erster, setId)
    }

    /**
     * Jans eine Regel (15.11.): Antippen = kommt als Nächstes dran. Seit 27.11. (Vergleich mit StageTraxx)
     * ohne Umsortieren: Der Song bleibt an seinem Platz, Jans geplante Reihenfolge bleibt. Läuft ein Song,
     * kommt der angetippte danach. Läuft nichts, liegt er sofort bereit; in der Pause zwischen zwei Songs
     * ersetzt er den wartenden, und der Countdown läuft weiter. Danach geht es mit dem ersten offenen Song
     * von oben weiter.
     *
     * Aus dem Archiv geht es genauso. Steht der Song nicht im Gig, kommt er beim Spielen ins Set ([abhaken]);
     * ein Fehltipp ändert also nichts. Ist [setId] nicht das laufende Set (Vorschau), beginnt es nach diesem
     * Song, und zwar mit dem angetippten (21.11.).
     *
     * Schon gespielt (31.12., Jan: „Ich brauche auch kein Kindermädchen“): Er kommt sofort, ohne Frage.
     * Seinen Haken behält er, sonst käme er nach einem Fehltipp später von selbst noch einmal.
     *
     * Steht ein Song mittendrin auf Pause, ist er mit dem Tipp auf einen anderen vorbei (1.1.2027), genau wie beim
     * Wählen eines Sets (21.11.). Vorher kam der angetippte erst danach, und Play spielte den alten weiter.
     */
    fun vorziehen(setId: Long, songId: Long) {
        val z = _zustand.value
        if (z.probe) { hinweis("Erst das Probehören beenden."); return }
        if (songId == z.songId && setId == z.setId) return
        val song = ablage.jetzt.song(songId) ?: return
        if (ablage.jetzt.set(setId) == null) return
        if (setId != z.setId) hakenPruefen(setId)
        if (klingt()) { danachWaehlen(Wahl(setId, songId), setId.takeIf { it != z.setId }); return }
        laden(song, setId)
        _zustand.update { it.copy(setDurch = null, setDanach = null, danach = null, raus = it.raus.filterNot { r -> r.eintrag.songId == songId }) }
        // Gewählt: Eine wartende Pause (Archiv offen) zählt jetzt weiter herunter.
        neuGewaehlt = z.pause != null
        wartetArchiv = false; wartenAnwenden()
    }

    /** Wann zuletzt gewählt: Das E-Ink zeigt einen Tipp erst nach einem Moment, ein ungeduldiger zweiter darf ihn nicht zurücknehmen. */
    private var gewaehltUm = NIE

    /** Ein Song läuft, [wahl] kommt danach. Derselbe Tipp noch einmal (nicht gleich hinterher) nimmt die Wahl zurück. */
    private fun danachWaehlen(wahl: Wahl, setDanach: Long?) {
        val jetzt = SystemClock.elapsedRealtime()
        if (_zustand.value.danach == wahl) { if (jetzt - gewaehltUm > NOCHMAL_AB_MS) wahlWeg(wahl.songId); return }
        gewaehltUm = jetzt
        _zustand.update { it.copy(danach = wahl, setDanach = setDanach, raus = it.raus.filterNot { r -> r.eintrag.songId == wahl.songId }) }
        imAusklangGewaehlt()
        vorladen()
    }

    /** [songId] ist nicht mehr gewählt. Blendet der alte Song gerade aus, bleibt er dann doch dran. */
    private fun wahlWeg(songId: Long) {
        if (_zustand.value.danach?.songId != songId) return
        _zustand.update { it.copy(danach = null) }
        bleibtDran()
        vorladen()
    }

    /** Nichts mehr gewählt und er selbst nicht herausgenommen: Der Song, der gerade ausblendet, liegt danach wieder bereit. */
    private fun bleibtDran() = _zustand.update { if (it.klingtAus && !it.gewaehlt && !it.istRaus(it.songId)) it.copy(klingtAus = false) else it }

    /**
     * „+“ an der Zeile (1.1.2027): aus dem Archiv ins Set, gleich hinter den Song, der gerade dran ist. Oder ein
     * eben herausgenommener Song zurück an seinen alten Platz, mit allem wie vorher.
     */
    fun insSet(setId: Long, songId: Long) {
        val z = _zustand.value
        val r = z.raus.firstOrNull { it.eintrag.songId == songId }
        if (r == null) {
            ablage.aendern { it.dazu(setId, songId, z.songId, dazugeholt) }
            dazugeholt -= songId; dazugeholt += songId
        } else {
            ablage.aendern { it.wiederRein(r.setId, songId, z.raus) }
            _zustand.update { it.copy(raus = it.raus - r) }
            bleibtDran()
            // Er lag bereit, und ein anderer war für ihn nachgerückt: Jetzt liegt er wieder da.
            val alt = verdraengt?.takeIf { it.songId == songId && !angespielt() }
            val song = ablage.jetzt.song(alt?.songId)
            if (song != null) { laden(song, alt?.setId); neuGewaehlt = z.pause != null; return }
        }
        vorladen()
    }

    /**
     * „−“ an der Zeile (1.1.2027, Jan: „entfernt genauso einfach“): Der Song ist aus dem Set, auch der, der gerade
     * dran ist oder als Nächstes kommt. Keine Rückfrage: Bis zum nächsten Songstart steht er durchgestrichen an
     * seinem Platz, und „+“ holt ihn zurück. Läuft er gerade, spielt er zu Ende. Liegt er bereit, wartet er in der
     * Pause oder steht er mittendrin auf Pause, rückt der nächste offene nach. Blendet er nach Stopp gerade aus, liegt
     * danach der nächste bereit (beides 1.1.2027, vorher spielte Play den herausgenommenen noch einmal).
     * [zeigen] = false: beim Zusammenstellen zu Hause, dort ist er gleich weg.
     */
    fun ausSetNehmen(setId: Long, songId: Long, zeigen: Boolean = true) {
        val z = _zustand.value
        val wo = ablage.jetzt.setMit(setId, songId) ?: setId
        val set = ablage.jetzt.set(wo) ?: return
        // Zu Hause lässt sich auch ein anderer Gig umbauen: Was gerade bereitliegt, geht das nichts an.
        val gig = ablage.jetzt.gigVonSet(wo)?.id
        fun imGig(s: Long?) = ablage.jetzt.gigVonSet(s)?.id.let { it != null && it == gig }
        val dran = songId == z.songId && !z.probe && imGig(z.setId)
        if (zeigen || dran) {
            val r = set.zeilen(z.songId?.takeIf { !z.probe && wo == z.setId }, z.danachIn(wo), z.zuletzt, z.raus).rausMerken(wo, songId)
            _zustand.update { it.copy(raus = it.raus.filterNot { x -> x.eintrag.songId == songId } + r) }
        }
        ablage.aendern { it.ausSetNehmen(wo, songId) }
        dazugeholt -= songId
        if (imGig(z.danach?.setId)) wahlWeg(songId)
        if (dran && !klingt()) nachruecken() else { if (dran) imAusklangGewaehlt(); vorladen() }
    }

    /** Für wen zuletzt ein anderer nachgerückt ist ([nachruecken]), bis irgendein Song geladen wird. */
    private var verdraengt: Wahl? = null

    /** Der Song, der bereitlag oder in der Pause wartete, ist herausgenommen: Der nächste offene nimmt seinen Platz ein. */
    private fun nachruecken() {
        angefangenerWarDran(null)
        val z = _zustand.value
        val setId = z.setId
        val kommt = if (setId == null) null else ablage.jetzt.kommtNach(setId, z.songId, z.danachIn(setId))
        when {
            kommt != null -> { laden(kommt, setId); neuGewaehlt = z.pause != null }
            z.pause != null && setId != null -> {
                pauseJob?.cancel(); engine.notizStoppen()
                _zustand.update { it.copy(pause = null, pauseWartet = false) }
                setFertig(setId)
            }
            else -> { engine.entladen(); _position.value = 0; _zustand.update { it.copy(songId = null, dauerMs = 0) } }
        }
        verdraengt = z.songId?.let { Wahl(setId, it) }
    }

    /**
     * Set umstellen oder seine Haken löschen (30.12.). Läuft nichts und lag der erste offene Song bereit,
     * liegt danach der neue erste bereit. Vorher startete Play noch den alten. [vonVorn] = in jedem Fall.
     */
    fun setOrdnen(setId: Long, vonVorn: Boolean = false, aenderung: (Bestand) -> Bestand) {
        val z = _zustand.value
        val vorher = ablage.jetzt.kommtNach(setId, null, null)?.id
        ablage.aendern(aenderung)
        if (z.setId != setId || z.probe || z.songId == null || angespielt() || z.pause != null || engine.blendetAus) { vorladen(); return }
        val neu = ablage.jetzt.kommtNach(setId, null, null)?.id ?: return
        // Haken gelöscht: Auch der gestoppte Song ist wieder offen.
        if (vonVorn) { angefangen = null; _zustand.update { it.copy(zuletzt = null) } }
        if (neu != z.songId && (vonVorn || z.songId == vorher)) setBereitlegen(setId) else vorladen()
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
        dateienUm = NIE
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
        gleichStarten = false
        anDenAnfang()
        abspielen()
    }

    fun mixGeaendert(songId: Long) {
        if (engine.geladeneSongId == songId) ablage.jetzt.song(songId)?.let { engine.mixSetzen(it.mix) }
    }

    fun fehlerWeg() { _zustand.update { it.copy(fehler = null) } }

    /**
     * Ein Problem, das Zeit hat: steht da, bis Jan es wegtippt oder einen Song startet. Nie, während etwas läuft oder
     * in der Set-Pause, und nie über einem anderen Problem. [text] wird nur gefragt, wenn es jetzt passt.
     */
    fun problemMelden(text: () -> String?) {
        val z = _zustand.value
        if (z.spielt || z.pause != null || z.fehler != null || showLaeuft.value) return
        text()?.let { t -> _zustand.update { it.copy(fehler = t) } }
    }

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
        gleichStarten = false; verdraengt = null
        if (probe) stelleMerken() else angefangenerWarDran(song.id, setId)
        val spuren = Spuren.finden(app, song.pfad)
        if (spuren.isEmpty()) {
            _fehlend.update { it + song.id }
            _zustand.update { it.copy(fehler = "Bei „${song.titel}“ fehlt die Musikdatei. $DATEI_RAT") }
        }
        engine.laden(song.id, spuren, song.mix)
        _position.value = 0
        // Der gewählte Song ist jetzt selbst dran: Die Wahl hat ihre Arbeit getan.
        _zustand.update { it.copy(songId = song.id, setId = if (frei) null else setId ?: it.setId, probe = probe, dauerMs = song.dauerMs, spielt = false, klingtAus = false, danach = it.danach?.takeIf { d -> d.songId != song.id }) }
        vorladen()
    }

    /** Den Song danach schon öffnen: Er startet dann ohne Wartezeit, und „Jetzt“ weiß, dass er wirklich da ist. */
    private fun vorladen() {
        val z = _zustand.value
        if (z.probe || z.songId == null) return
        val s = folge(ablage.jetzt, z).song ?: return
        haupt.launch {
            val spuren = withContext(Dispatchers.IO) { Spuren.finden(app, s.pfad) }
            val jetzt = _zustand.value
            if (jetzt.songId == z.songId && !jetzt.probe && folge(ablage.jetzt, jetzt).song?.id == s.id) engine.vorladen(s.id, spuren, s.mix)
        }
    }

    private fun abspielen() {
        // Ließ sich die Datei nicht öffnen, oder riss sie ab: jetzt noch einmal versuchen, sonst bliebe Play stumm.
        if (!engine.lebt) ablage.jetzt.song(_zustand.value.songId)?.let { song ->
            val stelle = if (engine.hatSpuren) engine.positionMs else 0L
            engine.laden(song.id, Spuren.finden(app, song.pfad), song.mix)
            if (stelle > 0) engine.seek(stelle)
        }
        if (!engine.lebt) return
        // Er spielt also wieder: Was eben noch fehlte, ist da, und kein Kasten liegt über dem Text.
        engine.geladeneSongId?.let { id -> if (id in _fehlend.value) _fehlend.update { it - id } }
        endeBehandelt = false
        wartetArchiv = false; wartetHand = false; neuGewaehlt = false
        val z = _zustand.value
        val frisch = !z.probe && engine.positionMs == 0L && z.songId != null
        // Derselbe Song noch einmal von vorn (nach Stopp oder Fehlstart) ist kein Wechsel.
        val derselbe = angefangen?.takeIf { it.songId == z.songId && selberGig(it.setId, z.setId) }
        val anderer = frisch && derselbe == null
        if (frisch && z.songId != null) {
            angefangen = derselbe?.copy(setId = z.setId) ?: Angefangen(z.songId, z.setId, heute())
            protokoll("Start", z.songId, z.setId, null)
        }
        engine.play()
        umgeschaltetUm = SystemClock.elapsedRealtime()
        // Probehören zählt nicht als Weiterspielen: der Set-Ende-Hinweis bleibt dann stehen.
        _zustand.update { it.copy(spielt = true, klingtAus = false, fehler = null, setDurch = if (it.probe) it.setDurch else null, nachSong = if (it.probe) it.nachSong else null, startNr = if (frisch) it.startNr + 1 else it.startNr, raus = if (anderer) emptyList() else it.raus) }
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
