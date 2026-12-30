package show.jangregersen.mitspieler

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.BufferedReader
import java.io.File
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/**
 * Findet TrikTrak im WLAN und hält die Verbindung, ganz ohne Eingabe. Reißt sie ab, bleibt das
 * zuletzt Gesehene stehen (die Zeit läuft nach der eigenen Uhr weiter) und die Suche beginnt neu.
 */
class Verbindung(app: Context) {
    data class Bild(
        val liste: Liste = Liste("", emptyList()),
        val stand: Stand = Stand(),
        /** elapsedRealtime, als [stand] ankam. 0 = noch nie. */
        val empfangen: Long = 0,
        val verbunden: Boolean = false,
        /** Das Handy hängt in keinem WLAN und macht auch keins auf. */
        val ohneWlan: Boolean = false,
        /** Hier eingetragene Tonarten, die TrikTrak noch nicht bestätigt hat. */
        val offen: Map<Long, Wunsch> = emptyMap(),
    )

    private val _bild = MutableStateFlow(Bild())
    val bild: StateFlow<Bild> = _bild.asStateFlow()

    private val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val adressDatei = File(app.filesDir, "triktrak-adresse.txt")
    private val listenDatei = File(app.filesDir, "letzte-liste.json")
    /** Eingetragene Tonarten überstehen auch das Schließen der App, bis der Mudita sie hat. */
    private val offenDatei = File(app.filesDir, "offene-tonarten.txt")
    private val offene = Offene()
    /** Nur für Tests: feste Adresse „host:port“ statt Suche. */
    private val feste = File(app.filesDir, "test-adresse.txt")
    @Volatile private var aktiv = false
    private var faden: Thread? = null
    @Volatile private var offen: Socket? = null

    init {
        // Die letzte Setliste ist sofort da, auch ohne Verbindung (Vorbereiten zu Hause).
        runCatching { MeldungJson.lesen(listenDatei.readText()) as? Liste }.getOrNull()
            ?.let { _bild.value = Bild(liste = it) }
        runCatching { offenDatei.readLines().mapNotNull(Wunsch::lesen) }.getOrNull()?.let(offene::laden)
        _bild.value = _bild.value.copy(offen = offene.alle())
    }

    /** Merkt sich die Tonart und gibt sie weiter, sobald der Mudita da ist (meist sofort). */
    fun eintragen(songId: Long, tonart: String) {
        val lied = _bild.value.liste.archiv.firstOrNull { it.id == songId } ?: return
        offene.eintragen(lied, tonart.trim().take(Wunsch.MAX_TONART))
        offenGeaendert()
        // Gleich hinaus, nicht erst mit der nächsten Meldung. Klappt es nicht, geht es mit der nächsten mit.
        val los = wunschRaus ?: return
        thread(name = "Tonart", isDaemon = true) { runCatching(los) }
    }
    /** Schickt den nächsten offenen Wunsch sofort. null = keine Verbindung oder ein älteres TrikTrak. */
    @Volatile private var wunschRaus: (() -> Unit)? = null

    private fun offenGeaendert() {
        val alle = offene.alle()
        _bild.update { it.copy(offen = alle) }
        runCatching { if (alle.isEmpty()) offenDatei.delete() else offenDatei.writeText(alle.values.joinToString("\n") { it.zeile() }) }
            .onFailure { Log.w(TAG, "Merken: ${it.message}") }
    }

    fun an() {
        if (aktiv) return
        aktiv = true
        vergeblich = 0
        faden = thread(name = "TrikTrak-Verbindung", isDaemon = true) {
            while (aktiv && Thread.currentThread() === faden) {
                val gefunden = runCatching { suchen() }.onFailure { Log.w(TAG, "Suche: ${it.message}") }.getOrNull()
                if (gefunden != null) runCatching { zuhoeren(gefunden) }.onFailure { Log.i(TAG, "Getrennt: ${it.message}") }
                offen = null; wunschRaus = null
                funkWach(false)
                _bild.update { it.copy(verbunden = false) }
                try { Thread.sleep(if (gefunden != null) 300 else 1500) } catch (_: InterruptedException) { }
            }
        }
    }

    fun aus() {
        aktiv = false
        runCatching { offen?.close() }
        faden?.interrupt()
        faden = null
    }

    // ── Suchen ───────────────────────────────────────────────────────────────

    /** Ein eigenes Bein im lokalen Netz: Adresse dieses Handys und, wenn es ein WLAN ist, das Netz dazu. */
    private class Bein(val eigene: Inet4Address, val netz: Network?)

    private fun beine(): List<Bein> {
        val wlan = cm.allNetworks.mapNotNull { n ->
            val f = cm.getNetworkCapabilities(n) ?: return@mapNotNull null
            if (!f.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !f.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return@mapNotNull null
            eigeneAdresse(cm.getLinkProperties(n))?.let { Bein(it, n) }
        }
        // Macht dieses Handy selbst den Hotspot auf, ist das kein „Network“, nur eine Schnittstelle.
        val hotspot = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback && HOTSPOT.containsMatchIn(it.name) }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>()
            .filter { a -> a.isSiteLocalAddress && wlan.none { it.eigene == a } }
            .map { Bein(it, null) }
        return wlan + hotspot
    }

    private fun eigeneAdresse(l: LinkProperties?): Inet4Address? =
        l?.linkAddresses?.map { it.address }?.filterIsInstance<Inet4Address>()?.firstOrNull { it.isSiteLocalAddress }

    private fun suchen(): Socket? {
        feste.takeIf { it.exists() }?.readText()?.trim()?.split(":")?.takeIf { it.size == 2 }
            ?.let { (h, p) -> return klopfen(h, p.toInt(), null, 1500) }
        val beine = beine()
        _bild.update { it.copy(ohneWlan = beine.isEmpty()) }
        if (beine.isEmpty()) return null
        // Meist sitzt der Mudita dort, wo er beim letzten Mal saß.
        val letzte = runCatching { adressDatei.readText().trim() }.getOrDefault("")
        for (b in beine) if (Suche.gleichesNetz(b.eigene.hostAddress.orEmpty(), letzte))
            klopfen(letzte, Funk.PORT, b.netz, 700)?.let { return it }
        // Alle Plätze abfragen kostet Strom: die ersten Male sofort, danach nur noch alle 15 Sekunden.
        val jetzt = SystemClock.elapsedRealtime()
        if (vergeblich >= 4 && jetzt - letzteRundfrage < 15_000) return null
        letzteRundfrage = jetzt
        for (b in beine) rundfrage(b)?.let { vergeblich = 0; return it }
        vergeblich++
        return null
    }
    private var vergeblich = 0
    private var letzteRundfrage = 0L

    /** Klopft bei allen 254 Plätzen des Netzes an, viele gleichzeitig. Dauert wenige Sekunden. */
    private fun rundfrage(b: Bein): Socket? {
        val treffer = AtomicReference<Socket?>()
        val helfer = Executors.newFixedThreadPool(48)
        try {
            for (host in Suche.nachbarn(b.eigene.hostAddress.orEmpty())) helfer.execute {
                if (treffer.get() != null || !aktiv) return@execute
                val s = klopfen(host, Funk.PORT, b.netz, 600) ?: return@execute
                if (treffer.compareAndSet(null, s)) runCatching { adressDatei.writeText(host) } else runCatching { s.close() }
            }
            helfer.shutdown()
            helfer.awaitTermination(12, TimeUnit.SECONDS)
        } finally { helfer.shutdownNow() }
        return treffer.get()
    }

    /** Verbindet und prüft den Gruß. null = dort wohnt kein TrikTrak. */
    private fun klopfen(host: String, port: Int, netz: Network?, ms: Int): Socket? {
        val s = Socket()
        return try {
            // Ohne Internet schickt Android sonst alles über den Mobilfunk statt ins WLAN.
            netz?.bindSocket(s)
            s.tcpNoDelay = true
            runCatching { s.trafficClass = Funk.VORRANG }
            s.connect(InetSocketAddress(host, port), ms)
            s.soTimeout = 1500
            val t = StringBuilder()
            val rein = s.getInputStream()
            while (t.length < 32) { val c = rein.read(); if (c < 0 || c == '\n'.code) break; t.append(c.toChar()) }
            if (t.toString().trim() == Funk.GRUSS) s else { s.close(); null }
        } catch (e: Exception) { runCatching { s.close() }; null }
    }

    // ── Zuhören ──────────────────────────────────────────────────────────────

    private fun zuhoeren(s: Socket) {
        offen = s
        s.use {
            s.soTimeout = Funk.STILLE_MS
            val rein: BufferedReader = s.getInputStream().bufferedReader(Charsets.UTF_8)
            val raus = s.getOutputStream()
            fun schreiben(t: String) = synchronized(raus) { raus.write((t + "\n").toByteArray()); raus.flush() }
            fun wunsch() { offene.naechster()?.let { schreiben(it.zeile()) } }
            /** TrikTrak ab Fassung 28 will Uhrzeiten und liest Tonarten jederzeit, nicht nur als Antwort. */
            var genau = false
            while (aktiv) {
                val zeile = rein.readLine() ?: return
                val da = SystemClock.elapsedRealtime()
                val brief = MeldungJson.brief(zeile)
                // Zuerst antworten: Je schneller, desto genauer der Uhrenabgleich.
                if (brief != null && brief.uhr > 0) {
                    schreiben(Quittung(brief.uhr, da, SystemClock.elapsedRealtime()).zeile())
                    if (!genau) { genau = true; wunschRaus = ::wunsch }
                }
                when (val m = brief?.inhalt) {
                    is Liste -> {
                        _bild.update { it.copy(liste = m, verbunden = true, ohneWlan = false) }
                        if (m.sets.isNotEmpty() || m.archiv.isNotEmpty()) runCatching { listenDatei.writeText(zeile) }
                        if (offene.abgleichen(m.archiv)) offenGeaendert()
                    }
                    is Stand -> {
                        val ab = Uhr.anker(brief.am, da)
                        _bild.update { it.copy(stand = m, empfangen = ab, verbunden = true, ohneWlan = false) }
                        funkWach(m.lage in WARTET)
                    }
                }
                if (!genau) schreiben(offene.naechster()?.zeile() ?: Funk.OK)
                else if (brief != null && brief.uhr == 0L) schreiben(Funk.OK)
                if (genau && brief?.inhalt != null) wunsch()
            }
        }
    }

    private val wlanWach = (app.getSystemService(Context.WIFI_SERVICE) as WifiManager)
        .createWifiLock(if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else WifiManager.WIFI_MODE_FULL_HIGH_PERF, "TrikTrak")
        .apply { setReferenceCounted(false) }

    /**
     * Zwischen zwei Songs hält Android das WLAN wach, damit das Startsignal nicht erst mit dem nächsten
     * Aufwachen ankommt. Läuft der Song, zählt die Anzeige selbst, dann darf der Funk dösen (Akku).
     */
    private fun funkWach(an: Boolean) { runCatching { if (an != wlanWach.isHeld) { if (an) wlanWach.acquire() else wlanWach.release() } } }

    private companion object {
        /** Gleich kann vorne jemand auf Play tippen. */
        val WARTET = setOf(Lage.BEREIT, Lage.PAUSE, Lage.SUCHT, Lage.ANGEHALTEN)
        const val TAG = "Verbindung"
        /** Namen, unter denen Android den eigenen Hotspot führt. */
        val HOTSPOT = Regex("^(ap|swlan|softap|wlan|wifi)", RegexOption.IGNORE_CASE)
    }
}

object Uhr {
    /**
     * Ab wann die Anzeige weiterzählt: ab dem Moment, in dem der Stand vorne galt ([am]), nicht ab der
     * Ankunft [da]. Aus der Zukunft oder uralt kann er nicht sein, dann stimmt der Abgleich nicht.
     */
    fun anker(am: Long, da: Long): Long = if (am in (da - Funk.STILLE_MS)..da) am else da
}

/** Rechnen mit Adressen, ohne Android, damit es sich testen lässt. */
object Suche {
    private fun teile(a: String): List<Int>? =
        a.split(".").mapNotNull { it.toIntOrNull()?.takeIf { z -> z in 0..255 } }.takeIf { it.size == 4 }

    fun gleichesNetz(a: String, b: String): Boolean {
        val x = teile(a) ?: return false
        val y = teile(b) ?: return false
        return x.take(3) == y.take(3)
    }

    /** Alle anderen Plätze im selben Netz, die Nachbarn der eigenen Nummer zuerst (dort sitzt der Mudita meist). */
    fun nachbarn(eigene: String): List<String> {
        val t = teile(eigene) ?: return emptyList()
        val vorn = t.take(3).joinToString(".")
        return (1..254).filter { it != t[3] }.sortedBy { kotlin.math.abs(it - t[3]) }.map { "$vorn.$it" }
    }
}
