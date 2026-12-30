package show.jangregersen.mitspieler

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class UhrzeitTest {
    private val lied = Lied(1, "Eins", dauerMs = 200_000)

    /** Schickt [n] Zeilen über einen Funk, der hin und zurück verschieden lange braucht. Uhr der Anzeige = Mudita + [versatz]. */
    private fun abgleich(u: Uhrenabgleich, versatz: Long, ab: Long, n: Int, zufall: Random, hin: IntRange, her: IntRange): Long {
        var t = ab
        repeat(n) {
            val da = t + hin.random(zufall)
            val zurueck = da + (0..3).random(zufall)
            val rein = zurueck + her.random(zufall)
            u.probe(t, da + versatz, zurueck + versatz, rein)
            t = maxOf(t + 40, rein)
        }
        return t
    }

    @Test fun uhrenabgleich() {
        val u = Uhrenabgleich()
        assertNull(u.versatz())
        assertTrue(u.fehler(0) > 1e6)
        // Ein ruhiges WLAN: wenige Millisekunden, auch wenn die Uhren Tage auseinanderliegen.
        for (v in listOf(0L, 7_654_321_000L, -7_654_321_000L)) {
            val r = Uhrenabgleich(); val t = abgleich(r, v, 1_000, 8, Random(1), 2..25, 2..25)
            assertTrue("${r.versatz()} statt $v", abs(r.versatz()!! - v) <= 12)
            assertTrue(abs(r.versatz()!! - v) <= r.fehler(t))
        }
    }

    /** Der Empfänger döst: Hinweg oft 100 ms und mehr, Rückweg schnell. Einfach halbieren läge 50 ms daneben. */
    @Test fun schieferFunk() {
        var schlimmster = 0L
        repeat(200) { saat ->
            val u = Uhrenabgleich()
            val z = Random(saat)
            val t = abgleich(u, 5_000, 1_000, 20, z, 4..150, 2..12)
            val f = abs(u.versatz()!! - 5_000)
            assertTrue("Fehlergrenze hält", f <= u.fehler(t))
            schlimmster = maxOf(schlimmster, f)
        }
        assertTrue("schlimmster Fehler $schlimmster ms", schlimmster <= 25)
    }

    /** Ein ganzer Abend mit zwei Uhren, die 0,05 ms pro Sekunde auseinanderlaufen. */
    @Test fun uhrenGehenAuseinander() {
        val u = Uhrenabgleich()
        val z = Random(3)
        var t = 1_000L
        repeat(3_600) {
            val v = 5_000 + t / 20_000
            t = abgleich(u, v, t, 1, z, 3..40, 3..40) + 3_000
            assertTrue("nach ${t / 1000} s", abs(u.versatz()!! - v) <= 25)
        }
        // Springt eine Uhr, zählt die neue Messung, nicht die alte.
        t = abgleich(u, 90_000, t, 8, z, 3..10, 3..10)
        assertTrue(abs(u.versatz()!! - 90_000) <= 8)
    }

    @Test fun unsinnZaehltNicht() {
        val u = Uhrenabgleich()
        u.probe(100, 500, 400, 120); u.probe(100, 500, 500, 90); u.probe(100, 500, 900, 120)
        assertNull(u.versatz())
    }

    @Test fun zeilenMitUhrzeit() {
        val q = Quittung(12, 34, 56)
        assertEquals(q, Quittung.lesen(q.zeile()))
        for (t in listOf("ok", "ok 1 2", "ok a b c", "nein 1 2 3", "")) assertNull(t, Quittung.lesen(t))

        val s = Stand(Lage.LAEUFT, 7, lied, positionMs = -60, dauerMs = 200_000)
        MeldungJson.brief(MeldungJson.stand(s, 1_234, 5_678))!!.let { assertEquals(s, it.inhalt); assertEquals(1_234, it.uhr); assertEquals(5_678, it.am) }
        MeldungJson.brief(MeldungJson.stand(s))!!.let { assertEquals(s, it.inhalt); assertEquals(0, it.uhr); assertEquals(0, it.am) }
        MeldungJson.brief(MeldungJson.uhr(99))!!.let { assertNull("die alte Anzeige überliest das", it.inhalt); assertEquals(99, it.uhr) }
    }

    @Test fun anker() {
        assertEquals(9_920, Uhr.anker(9_920, 10_000))
        assertEquals("unbekannt", 10_000, Uhr.anker(0, 10_000))
        assertEquals("Zukunft", 10_000, Uhr.anker(10_004, 10_000))
        assertEquals("uralt", 100_000, Uhr.anker(50_000, 100_000))
    }

    /** Geht von Wechsel zu Wechsel und prüft jede Millisekunde dazwischen: Es darf sich nichts Sichtbares ändern. */
    private fun nichtsVerpasst(s: Stand, bis: Long) {
        fun sichtbar(t: Long) = Ansicht.von(s, t).let { listOf(it.startInSek, it.teilJetzt, it.teilInSek, it.bandInSek, it.teilNah, it.bandNah, Ansicht.zeit(s.dauerMs - it.positionMs)) }
        var t = 0L
        while (t < bis) {
            val n = Ansicht.bisWechsel(s, t)
            assertTrue(n in 1..1000)
            val a = sichtbar(t)
            for (x in t until t + n) assertEquals("bei $x ms", a, sichtbar(x))
            t += n
        }
    }

    @Test fun schaltetGenau() {
        val s = Stand(Lage.LAEUFT, 7, lied, positionMs = -63, dauerMs = 21_417, bandMs = 4_365, teile = listOf(SongTeil("Intro", 0), SongTeil("Strophe", 9_123), SongTeil("Refrain", 17_001)))
        nichtsVerpasst(s, 25_000)
        nichtsVerpasst(s.copy(lage = Lage.PAUSE, positionMs = 0, restSek = 3), 5_000)
        // Ohne Länge und am Ende nicht im Kreis rennen.
        assertEquals(250, Ansicht.bisWechsel(s.copy(dauerMs = 0, bandMs = 0, teile = emptyList()), 5_000))
        assertEquals(250, Ansicht.bisWechsel(s, 60_000))
        assertEquals(1_000, Ansicht.bisWechsel(s.copy(lage = Lage.BEREIT), 60_000))
    }

    @Test fun startAufDiePunkt() {
        val p = Stand(Lage.PAUSE, 7, lied, restSek = 1)
        assertFalse(Ansicht.von(p, 999).startetJetzt)
        assertTrue(Ansicht.von(p, 1_000).startetJetzt)
        assertFalse("Meldung blieb aus", Ansicht.von(p, 1_700).startetJetzt)
        assertFalse("Countdown angehalten", Ansicht.von(p.copy(lage = Lage.SUCHT), 1_000).startetJetzt)
        assertFalse(Ansicht.von(p.copy(restSek = 0), 0).startetJetzt)
        // Der Ton ist noch auf dem Weg: Es steht die volle Länge da, nicht mehr.
        assertEquals(0, Ansicht.von(Stand(Lage.LAEUFT, 7, lied, positionMs = -80, dauerMs = 200_000), 20).positionMs)
    }
}
