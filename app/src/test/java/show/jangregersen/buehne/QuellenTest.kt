package show.jangregersen.buehne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import show.jangregersen.buehne.audio.Abgerissen
import show.jangregersen.buehne.audio.Quelle
import show.jangregersen.buehne.audio.SichereQuelle

/** 1.1.2027: Bricht die Musikdatei mitten im Song weg, ist das kein Songende. */
class QuellenTest {
    /** Spielzeug-Datei: Frame n hat den Wert n. Ab [bruch] kommt ein Fehler ([wirft]) oder einfach nichts mehr. */
    private class Datei(override val frames: Long = 100, val bruch: Long = Long.MAX_VALUE, val wirft: Boolean = true, override val genau: Boolean = true, override val rate: Int = 48000) : Quelle {
        override val kanaele = 1
        var pos = 0L; var zu = false
        override fun lesen(ziel: FloatArray, n: Int): Int {
            if (pos >= bruch) { if (wirft) error("weg") else return 0 }
            val m = minOf(n.toLong(), (if (frames < 0) bruch else minOf(frames, bruch)) - pos).toInt().coerceAtLeast(0)
            for (i in 0 until m) ziel[i] = (pos + i).toFloat()
            pos += m
            return m
        }
        override fun springen(frame: Long) { pos = frame }
        override fun close() { zu = true }
    }

    private fun alles(q: Quelle): List<Float> {
        val l = mutableListOf<Float>(); val p = FloatArray(7)
        while (true) { val m = q.lesen(p, 7); if (m == 0) return l; for (i in 0 until m) l += p[i] }
    }
    private val ganz = (0 until 100).map { it.toFloat() }

    @Test fun ohneStoerungAllesDerReiheNach() {
        var geoeffnet = 0
        assertEquals(ganz, alles(SichereQuelle { geoeffnet++; Datei() }))
        assertEquals(1, geoeffnet)
    }

    @Test fun einLesefehlerWirdUeberbrueckt() {
        for (wirft in listOf(true, false)) {
            val auf = mutableListOf<Datei>()
            // Die erste Datei bricht bei Frame 30 weg, die zweite ist in Ordnung: Kein Frame fehlt, keiner kommt doppelt.
            val q = SichereQuelle { Datei(bruch = if (auf.isEmpty()) 30 else Long.MAX_VALUE, wirft = wirft).also { auf += it } }
            assertEquals(ganz, alles(q))
            assertEquals(2, auf.size)
            assertTrue("die kaputte ist zu", auf[0].zu)
        }
    }

    @Test fun bleibtSieWegIstEsKeinSongende() {
        for (wirft in listOf(true, false)) {
            val q = SichereQuelle { Datei(bruch = 30, wirft = wirft) }
            val p = FloatArray(30)
            assertEquals(30, q.lesen(p, 30))
            assertThrows(Abgerissen::class.java) { q.lesen(p, 30) }
        }
    }

    @Test fun laesstSieSichNichtWiederOeffnenIstSieAbgerissen() {
        var n = 0
        val q = SichereQuelle { if (n++ == 0) Datei(bruch = 30) else error("Ordner weg") }
        val p = FloatArray(30)
        q.lesen(p, 30)
        assertThrows(Abgerissen::class.java) { q.lesen(p, 30) }
    }

    /** Inzwischen eine andere Datei mit demselben Namen (neu vom Laptop): nicht mitten im Song mit falschem Tempo weiter. */
    @Test fun andereDateiZaehltNicht() {
        var n = 0
        val q = SichereQuelle { if (n++ == 0) Datei(bruch = 30) else Datei(rate = 44100) }
        val p = FloatArray(30)
        q.lesen(p, 30)
        assertThrows(Abgerissen::class.java) { q.lesen(p, 30) }
    }

    /** Bei MP3 ist die Länge nur geschätzt: Hört sie früher auf, ist das das Ende. Ein Lesefehler bleibt einer. */
    @Test fun geschaetzteLaengeIstEinEchtesEnde() {
        assertEquals(30, alles(SichereQuelle { Datei(bruch = 30, wirft = false, genau = false) }).size)
        assertEquals(30, alles(SichereQuelle { Datei(frames = -1, bruch = 30, wirft = false) }).size)
        val q = SichereQuelle { Datei(bruch = 30, genau = false) }
        q.lesen(FloatArray(30), 30)
        assertThrows(Abgerissen::class.java) { q.lesen(FloatArray(30), 30) }
    }

    @Test fun springenGehtAuchNachDemNeuOeffnen() {
        val auf = mutableListOf<Datei>()
        val q = SichereQuelle { Datei(bruch = if (auf.isEmpty()) 60 else Long.MAX_VALUE).also { auf += it } }
        q.springen(55)
        assertEquals((55 until 100).map { it.toFloat() }, alles(q))
        q.springen(0)
        assertEquals(ganz, alles(q))
        q.springen(5000)
        assertEquals(0, q.lesen(FloatArray(5), 5))
    }
}
