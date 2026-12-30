package show.jangregersen.buehne.mitspieler

import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import show.jangregersen.buehne.daten.Ablage
import show.jangregersen.buehne.daten.Bestand
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.spiel.Buehne
import show.jangregersen.mitspieler.Funk
import show.jangregersen.mitspieler.Lage
import show.jangregersen.mitspieler.Liste
import show.jangregersen.mitspieler.MeldungJson
import show.jangregersen.mitspieler.SongTeil
import show.jangregersen.mitspieler.Stand
import show.jangregersen.mitspieler.Wunsch
import java.io.File
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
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
 */
class Sender(private val ordner: File, private val buehne: Buehne, private val ablage: Ablage) {
    private class Bild(val liste: Liste, val stand: Stand, val gemessen: Long, val nr: Long)

    private val schloss = ReentrantLock()
    private val neu = schloss.newCondition()
    private var bild: Bild? = null
    private val gaeste = AtomicInteger(0)
    private val haupt = CoroutineScope(SupervisorJob() + Dispatchers.Main)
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
                s.soTimeout = Funk.STILLE_MS
                val raus = s.getOutputStream()
                val rein = s.getInputStream()
                fun zeile(t: String) { raus.write((t + "\n").toByteArray(Charsets.UTF_8)); raus.flush() }
                /** Wartet auf „ok“ oder eine Tonart. Alles andere, zu viel oder zu spät: Verbindung zu. */
                fun ok(): Boolean {
                    val t = StringBuilder()
                    while (t.length <= Wunsch.MAX_ZEILE) {
                        val c = rein.read()
                        if (c < 0) return false
                        if (c == '\n'.code) {
                            if (t.toString().trim() == Funk.OK) return true
                            eintragen(Wunsch.lesen(t.toString()) ?: return false)
                            return true
                        }
                        t.append(c.toChar())
                    }
                    return false
                }
                zeile(Funk.GRUSS)
                var liste: Liste? = null
                var nr = -1L
                while (true) {
                    val b = warten(nr) ?: continue
                    nr = b.nr
                    if (b.liste != liste) { liste = b.liste; zeile(MeldungJson.liste(b.liste)); if (!ok()) return }
                    // Seit dem Ablesen läuft der Song weiter: Stelle auf jetzt nachführen.
                    val alter = SystemClock.elapsedRealtime() - b.gemessen
                    val st = if (b.stand.lage == Lage.LAEUFT) b.stand.copy(positionMs = b.stand.positionMs + alter) else b.stand
                    zeile(MeldungJson.stand(st))
                    if (!ok()) return
                }
            }
        } catch (e: Throwable) {
            Log.i(TAG, "Anzeige weg: ${e.message}")
        } finally {
            geht()
        }
    }

    /** Das nächste Bild nach [nr], spätestens nach einem Takt das aktuelle noch einmal. */
    private fun warten(nr: Long): Bild? = schloss.withLock {
        if ((bild?.nr ?: -1L) <= nr || bild == null) neu.await(Funk.TAKT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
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
            launch { combine(buehne.zustand, ablage.stand) { z, b -> z to b }.collect { (z, b) -> ablesen(z, b) } }
            // Springt vorne jemand im Song, ändert sich nur die Stelle. Das hier ist nur ein Vergleich, kein Funk.
            while (true) {
                delay(1000)
                val b = bild ?: continue
                val soll = b.stand.positionMs + if (b.stand.lage == Lage.LAEUFT) SystemClock.elapsedRealtime() - b.gemessen else 0
                if (b.stand.lied != null && b.stand.restSek == 0 && abs(buehne.position.value - soll) > 500) ablesen(buehne.zustand.value, ablage.jetzt)
            }
        }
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
            val stand = Bericht.stand(b, z, buehne.position.value, ::teile) { Bericht.gemessen(it, gemessen())?.bandMs ?: 0 }
            val liste = liste(b, z.setId)
            schloss.withLock {
                bild = Bild(liste, stand, SystemClock.elapsedRealtime(), ++zaehler)
                neu.signalAll()
            }
        }.onFailure { Log.w(TAG, "Ablesen: ${it.message}") }
    }

    private companion object {
        const val TAG = "Mitspieler"
        const val MAX_GAESTE = 4
    }
}
