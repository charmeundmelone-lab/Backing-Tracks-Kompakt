package show.jangregersen.buehne.mitspieler

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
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
import show.jangregersen.buehne.spiel.Buehne
import show.jangregersen.mitspieler.Funk
import show.jangregersen.mitspieler.Lage
import show.jangregersen.mitspieler.Liste
import show.jangregersen.mitspieler.MeldungJson
import show.jangregersen.mitspieler.Stand
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock

/**
 * Schickt der Mitspieler-Anzeige im selben WLAN, was auf der Bühne passiert (30.12.).
 *
 * Oberste Regel: Die Show merkt davon nichts. Alles Netz läuft in eigenen Fäden, die Bühne wird nur
 * gelesen, jeder Fehler endet hier. Ohne verbundene Anzeige wartet ein einziger Faden auf Besuch und
 * rechnet nichts. Befehle nimmt TrikTrak nicht an, die Anzeige kann nur „ok“ sagen.
 */
class Sender(private val app: Context, private val buehne: Buehne, private val ablage: Ablage) {
    private class Bild(val liste: Liste, val stand: Stand, val gemessen: Long, val nr: Long)

    private val schloss = ReentrantLock()
    private val neu = schloss.newCondition()
    private var bild: Bild? = null
    private val gaeste = AtomicInteger(0)
    private val haupt = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var beobachter: Job? = null
    private var wlan: WifiManager.WifiLock? = null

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
                /** Wartet auf „ok“. Alles andere, zu viel oder zu spät: Verbindung zu. */
                fun ok(): Boolean {
                    val t = StringBuilder()
                    while (t.length < 16) {
                        val c = rein.read()
                        if (c < 0) return false
                        if (c == '\n'.code) return t.toString().trim() == Funk.OK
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

    private fun kommt() { if (gaeste.incrementAndGet() == 1) haupt.launch { an() } }
    private fun geht() { if (gaeste.decrementAndGet() == 0) haupt.launch { aus() } }

    private fun an() {
        if (gaeste.get() == 0 || beobachter != null) return
        beobachter = haupt.launch {
            launch { combine(buehne.zustand, ablage.stand) { z, b -> z to b }.collect { (z, b) -> ablesen(z, b) } }
            while (true) { delay(Funk.TAKT_MS); ablesen(buehne.zustand.value, ablage.jetzt) }
        }
        // WLAN wach halten, sonst schläft es zwischen den Meldungen ein und die Anzeige hinkt nach.
        runCatching {
            val wm = app.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            val art = if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else WifiManager.WIFI_MODE_FULL_HIGH_PERF
            wlan = wm.createWifiLock(art, "TrikTrak:Mitspieler").apply { setReferenceCounted(false); acquire() }
        }
    }

    private fun aus() {
        if (gaeste.get() > 0) return
        beobachter?.cancel(); beobachter = null
        runCatching { wlan?.release() }; wlan = null
        schloss.withLock { bild = null }
    }

    private var zaehler = 0L
    private fun ablesen(z: Buehne.Zustand, b: Bestand) {
        runCatching {
            val stand = Bericht.stand(b, z, buehne.position.value)
            val liste = Bericht.liste(b, z.setId)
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
