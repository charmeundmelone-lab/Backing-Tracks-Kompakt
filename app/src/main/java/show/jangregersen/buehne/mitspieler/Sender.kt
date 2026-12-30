package show.jangregersen.buehne.mitspieler

import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import show.jangregersen.buehne.audio.Mischpult
import show.jangregersen.buehne.daten.Ablage
import show.jangregersen.buehne.daten.Bestand
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.spiel.Buehne
import show.jangregersen.mitspieler.Funk
import show.jangregersen.mitspieler.Lage
import show.jangregersen.mitspieler.Liste
import show.jangregersen.mitspieler.MeldungJson
import show.jangregersen.mitspieler.Quittung
import show.jangregersen.mitspieler.SongTeil
import show.jangregersen.mitspieler.Stand
import show.jangregersen.mitspieler.Uhrenabgleich
import show.jangregersen.mitspieler.Wunsch
import java.io.File
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock
import kotlin.math.abs

/**
 * Schickt der Mitspieler-Anzeige im selben WLAN, was auf der Bühne passiert (30.12.).
 *
 * Oberste Regel: Die Show merkt davon nichts. Alles Netz läuft in eigenen Fäden, die Bühne wird nur
 * gelesen, jeder Fehler endet hier. Ohne verbundene Anzeige wartet ein einziger Faden auf Besuch und
 * rechnet nichts. Einziger Wunsch, den die Anzeige äußern kann, ist die Tonart eines Songs.
 *
 * Akku: Gesendet wird bei Änderungen, sonst nur alle [Funk.TAKT_MS] ein Lebenszeichen. Kein WifiLock:
 * TrikTrak schickt hinaus, das geht auch aus dem Stromsparen heraus sofort.
 *
 * Genaue Zeit (30.12.): Zu jedem Stand steht dabei, wann er galt, nach der Uhr der Anzeige ([Uhrenabgleich]).
 * Ein eigener Faden liest die Antworten, damit eine Änderung nie auf die Antwort zur letzten Zeile wartet.
 */
class Sender(private val ordner: File, private val buehne: Buehne, private val ablage: Ablage) {
    private class Bild(val liste: Liste, val stand: Stand, val gemessen: Long, val nr: Long)

    private val schloss = ReentrantLock()
    private val neu = schloss.newCondition()
    private var bild: Bild? = null
    private val gaeste = AtomicInteger(0)
    /**
     * Ein eigener Faden statt des Haupt-Fadens: Der zeichnet nach einem Tipp auf Play erst den Bildschirm neu,
     * auf dem Mudita dauert das 0,3 bis 0,4 s. So lange käme das Startsignal zu spät (gemessen 30.12.).
     */
    private val haupt = CoroutineScope(SupervisorJob() +
        Executors.newSingleThreadExecutor { r -> Thread(r, "Mitspieler-Ablesen").apply { isDaemon = true } }.asCoroutineDispatcher() +
        // Was hier schiefgeht, darf TrikTrak auf der Bühne nie beenden.
        CoroutineExceptionHandler { _, e -> Log.w(TAG, "Ablesen: ${e.message}") })
    private var beobachter: Job? = null
    /** Zuletzt vom zweiten Handy eingetragene Tonart je Song. */
    private val vonAnzeige = HashMap<Long, String>()

    fun starten() {
        thread(name = "Mitspieler-Tuer", isDaemon = true) {
            while (true) {
                runCatching { tuer() }.onFailure { Log.w(TAG, "Tür zu: ${it.message}") }
                Thread.sleep(5000)
            }
        }
    }

    private fun tuer() {
        ServerSocket().use { server ->
            server.reuseAddress = true
            server.bind(InetSocketAddress(Funk.PORT))
            while (true) {
                val s = server.accept()
                // Nur Geräte aus dem eigenen Netz, und nie mehr als eine Handvoll.
                val vonHier = (s.inetAddress as? Inet4Address)?.let { it.isSiteLocalAddress || it.isLoopbackAddress } == true
                if (!vonHier || gaeste.get() >= MAX_GAESTE) { runCatching { s.close() }; continue }
                thread(name = "Mitspieler", isDaemon = true) { gast(s) }
            }
        }
    }

    private fun gast(s: Socket) {
        kommt()
        try {
            s.use {
                s.tcpNoDelay = true
                runCatching { s.trafficClass = Funk.VORRANG }
                s.soTimeout = Funk.STILLE_MS
                val raus = s.getOutputStream()
                fun zeile(t: String) { raus.write((t + "\n").toByteArray(Charsets.UTF_8)); raus.flush() }
                val uhren = Uhrenabgleich()
                var gefragt = 0
                val beantwortet = AtomicInteger()
                zeile(Funk.GRUSS)
                thread(name = "Mitspieler-Antwort", isDaemon = true) {
                    runCatching { antworten(s, uhren, beantwortet) }.onFailure { Log.i(TAG, "Keine Antwort: ${it.message}") }
                    runCatching { s.close() }
                    // Damit auch der schreibende Faden gleich merkt, dass Schluss ist.
                    schloss.withLock { neu.signalAll() }
                }
                var liste: Liste? = null
                var nr = -1L
                /**
                 * So viele kurze Zeilen zum Uhrenabgleich gehen höchstens noch hinaus, -1 = keine Runde. Immer erst die
                 * Antwort abwarten: Dicht hintereinander stauen sie sich alle hinter der ersten langsamen.
                 */
                var proben = PROBEN
                var letzteRunde = SystemClock.elapsedRealtime()
                while (!s.isClosed) {
                    val b = warten(nr, if (proben >= 0) PROBE_MS else Funk.TAKT_MS) { s.isClosed || proben >= 0 && beantwortet.get() >= gefragt } ?: continue
                    val neues = b.nr != nr
                    val erste = nr < 0
                    nr = b.nr
                    // Eine ältere Anzeige sagt nur „ok“, dann bringt Fragen nichts.
                    val stumm = gefragt >= 3 && beantwortet.get() == 0
                    if (!neues && proben > 0 && !stumm && uhren.fehler(SystemClock.elapsedRealtime()) > FEIN_MS) {
                        proben--; gefragt++
                        zeile(MeldungJson.uhr(SystemClock.elapsedRealtime()))
                        continue
                    }
                    gefragt++
                    // Was gerade passiert geht vor. Nur beim Verbinden kommt die Setliste zuerst.
                    if (!erste) stand(b, uhren, ::zeile)
                    if (b.liste != liste) {
                        liste = b.liste
                        // Eine Tonart vom zweiten Handy gilt dort als angekommen, sobald sie in der Liste steht: erst gespeichert, dann gesendet.
                        synchronized(vonAnzeige) { }
                        zeile(MeldungJson.liste(b.liste))
                    }
                    if (erste) stand(b, uhren, ::zeile)
                    // Sind die Uhren noch oder wieder ungenau, die nächste Runde, aber nicht pausenlos (Akku).
                    val jetzt = SystemClock.elapsedRealtime()
                    val fehler = uhren.fehler(jetzt)
                    if (!neues && proben >= 0) Log.i(TAG, "Uhren abgeglichen, höchstens ${if (uhren.versatz() == null) "?" else "%.1f".format(fehler)} ms daneben, $gefragt Zeilen")
                    if (!neues) proben = -1
                    val abstand = if (fehler > GROB_MS) RUNDE_BALD_MS else RUNDE_MS
                    if (proben < 0 && uhren.versatz() != null && fehler > GENAU_MS && jetzt - letzteRunde > abstand) { proben = PROBEN; letzteRunde = jetzt }
                }
            }
        } catch (e: Throwable) {
            Log.i(TAG, "Anzeige weg: ${e.message}")
        } finally {
            geht()
        }
    }

    private fun stand(b: Bild, uhren: Uhrenabgleich, zeile: (String) -> Unit) {
        val jetzt = SystemClock.elapsedRealtime()
        // Seit dem Ablesen läuft der Song weiter: Stelle auf jetzt nachführen. Die Pause zählt ab dem Ablesen.
        val laeuft = b.stand.lage == Lage.LAEUFT
        val st = if (laeuft) b.stand.copy(positionMs = b.stand.positionMs + jetzt - b.gemessen) else b.stand
        val galt = if (b.stand.lage == Lage.PAUSE) b.gemessen else jetzt
        zeile(MeldungJson.stand(st, jetzt, uhren.versatz()?.let { galt + it }))
    }

    /** Liest „ok“, Uhrzeiten und Tonarten, bis die Verbindung endet. Alles andere, zu viel oder zu lange still: Verbindung zu. */
    private fun antworten(s: Socket, uhren: Uhrenabgleich, beantwortet: AtomicInteger) {
        val rein = s.getInputStream().buffered(1024)
        val t = StringBuilder()
        while (t.length <= Wunsch.MAX_ZEILE) {
            val c = rein.read()
            if (c < 0) return
            if (c != '\n'.code) { t.append(c.toChar()); continue }
            val da = SystemClock.elapsedRealtime()
            val zeile = t.toString().trim()
            t.clear()
            if (zeile == Funk.OK) continue
            val q = Quittung.lesen(zeile)
            if (q == null) { eintragen(Wunsch.lesen(zeile) ?: return); continue }
            uhren.probe(q.raus, q.da, q.zurueck, da)
            schloss.withLock { beantwortet.incrementAndGet(); neu.signalAll() }
        }
    }

    /** Das nächste Bild nach [nr], spätestens nach [ms] oder wenn [genug] das aktuelle noch einmal. */
    private fun warten(nr: Long, ms: Long, genug: () -> Boolean): Bild? = schloss.withLock {
        var rest = ms * 1_000_000
        while (rest > 0) {
            val b = bild
            if (b != null && (b.nr > nr || genug())) break
            rest = neu.awaitNanos(rest)
        }
        bild
    }

    /**
     * Läuft im Faden der Anzeige und speichert sofort: Friert Android TrikTrak gleich danach ein, darf
     * nichts verloren sein, was das zweite Handy schon als angekommen sieht.
     */
    private fun eintragen(w: Wunsch) = synchronized(vonAnzeige) {
        runCatching {
            val vorher = ablage.jetzt
            ablage.aendern { Bericht.eintragen(it, w, vonAnzeige[w.id]) }
            if (ablage.jetzt.song(w.id)?.tonart == w.neu) vonAnzeige[w.id] = w.neu
            if (ablage.jetzt !== vorher) ablage.sofortSichern()
        }.onFailure { Log.w(TAG, "Tonart: ${it.message}") }
        Unit
    }

    private fun kommt() { if (gaeste.incrementAndGet() == 1) haupt.launch { an() } }
    private fun geht() { if (gaeste.decrementAndGet() == 0) haupt.launch { aus() } }

    private fun an() {
        if (gaeste.get() == 0 || beobachter != null) return
        beobachter = haupt.launch {
            launch {
                var lief: Pair<Long?, Int>? = null
                var anfang: Job? = null
                combine(buehne.zustand, ablage.stand) { z, b -> z to b }.collect { (z, b) ->
                    ablesen(z, b)
                    val laeuft = if (z.spielt) z.songId to z.startNr else null
                    if (laeuft != lief) {
                        lief = laeuft
                        anfang?.cancel()
                        // Wie lange der Ton nach Play bis zum Lautsprecher braucht, steht erst kurz danach fest.
                        if (laeuft != null) anfang = launch { for (ms in NACHMESSEN) { delay(ms); nachmessen(sofort = true) } }
                    }
                }
            }
            // Springt vorne jemand im Song, ändert sich nur die Stelle. Das hier ist nur ein Vergleich, kein Funk.
            while (true) { delay(1000); nachmessen(sofort = false) }
        }
    }

    private var daneben = 0
    /** Meldet die Stelle neu, wenn die Anzeige danebenliegt. Kleine Abweichungen erst beim zweiten Mal, die Messung schwankt. */
    private fun nachmessen(sofort: Boolean) {
        val b = bild ?: return
        if (b.stand.lied == null || b.stand.restSek != 0) return
        // Wechselt vorne genau jetzt der Song, ist die Tonspur schon weg. Dann eben beim nächsten Mal.
        val ist = runCatching { buehne.hoerbarJetzt() }.getOrNull() ?: return
        val soll = b.stand.positionMs + if (b.stand.lage == Lage.LAEUFT) SystemClock.elapsedRealtime() - b.gemessen else 0
        val ab = abs(ist - soll)
        if (sofort) Log.i(TAG, "Nach dem Start: zu hören $ist ms, gemeldet $soll ms, im Tonpuffer ${Mischpult.unterwegsMs} ms")
        daneben = if (ab > DANEBEN_MS) daneben + 1 else 0
        if (ab > SPRUNG_MS || daneben > 0 && (sofort || daneben >= 2)) { daneben = 0; ablesen(buehne.zustand.value, ablage.jetzt) }
    }

    private fun aus() {
        if (gaeste.get() > 0) return
        beobachter?.cancel(); beobachter = null
        listeVon = null; teileVon = null
        schloss.withLock { bild = null }
    }

    // Liste und Songteile nur neu ausrechnen, wenn sich ihre Quelle geändert hat.
    private var listeVon: Triple<Bestand, Long?, Liste>? = null
    private var teileVon: Pair<Song, List<SongTeil>>? = null
    private fun liste(b: Bestand, setId: Long?): Liste =
        listeVon?.takeIf { it.first === b && it.second == setId }?.third ?: Bericht.liste(b, setId).also { listeVon = Triple(b, setId, it) }
    private fun teile(s: Song): List<SongTeil> =
        teileVon?.takeIf { it.first === s }?.second ?: Bericht.teile(s, gemessen()).also { teileVon = s to it }
    private var gemessenVon: Pair<Long, Map<Long, Bericht.Gemessen>>? = null
    private fun gemessen(): Map<Long, Bericht.Gemessen> {
        val f = File(ordner, "mitspieler-teile.txt")
        val stempel = f.lastModified()
        gemessenVon?.takeIf { it.first == stempel }?.let { return it.second }
        val m = if (stempel == 0L) emptyMap() else runCatching { Bericht.ausDatei(f.readText()) }.getOrDefault(emptyMap())
        gemessenVon = stempel to m
        return m
    }

    private var zaehler = 0L
    private fun ablesen(z: Buehne.Zustand, b: Bestand) {
        runCatching {
            // Stelle und Uhr direkt hintereinander, alles Langsame danach.
            val stelle = buehne.hoerbarJetzt()
            val jetzt = SystemClock.elapsedRealtime()
            val stand = Bericht.stand(b, z, stelle, ::teile) { Bericht.gemessen(it, gemessen())?.bandMs ?: 0 }
            val liste = liste(b, z.setId)
            // Ändert sich mitten in einer Pausen-Sekunde etwas anderes, hat diese Sekunde trotzdem schon früher angefangen.
            val um = bild?.takeIf { stand.lage == Lage.PAUSE && it.stand.lage == Lage.PAUSE && it.stand.restSek == stand.restSek && it.stand.lied?.id == stand.lied?.id }?.gemessen ?: jetzt
            schloss.withLock {
                bild = Bild(liste, stand, um, ++zaehler)
                neu.signalAll()
            }
        }.onFailure { Log.w(TAG, "Ablesen: ${it.message}") }
    }

    private companion object {
        const val TAG = "Mitspieler"
        const val MAX_GAESTE = 4
        /** Uhrenabgleich: kurze Zeilen hin und her, bis höchstens [FEIN_MS] unklar sind. */
        const val PROBEN = 20
        const val FEIN_MS = 4.0
        /** So lange auf eine Antwort warten, dann trotzdem die nächste. */
        const val PROBE_MS = 300L
        /** Ab hier eine neue Runde, spätestens alle halbe Minute, ab [GROB_MS] schon nach 4 Sekunden. */
        const val GENAU_MS = 12.0
        const val GROB_MS = 20.0
        const val RUNDE_MS = 30_000L
        const val RUNDE_BALD_MS = 4_000L
        /** Abstände der Nachmessungen nach dem Start. */
        val NACHMESSEN = longArrayOf(120, 180, 400)
        /** Ab hier sieht man es: Die Stelle wird neu gemeldet. */
        const val DANEBEN_MS = 25L
        const val SPRUNG_MS = 200L
    }
}
