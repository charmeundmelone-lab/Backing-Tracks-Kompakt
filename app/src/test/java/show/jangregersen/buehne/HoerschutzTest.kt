package show.jangregersen.buehne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import show.jangregersen.buehne.audio.Hoerschutz
import show.jangregersen.buehne.audio.Hoerschutz.STUNDE
import show.jangregersen.buehne.audio.Hoerschutz.Stand
import kotlin.random.Random

/** Androids Hörschutz darf nie mitten im Song zuschlagen: TrikTrak zählt mit und meldet sich vorher (2.1.2027). */
class HoerschutzTest {
    /** Ein Mudita zum Durchspielen: Der Ton-Dienst zählt im Kopf, die Einstellungen haben nur eine Kopie. */
    private class Mudita {
        var kopf = 1
        var kopie = 1
        var start = 1
        var merker: Stand? = null
        fun laut(ms: Int) { kopf += ms; kopie = kopf }
        fun trikTrak() { merker = Hoerschutz.stand(kopie, merker, start); kopie = Hoerschutz.FRISCH }
        fun neustart() { start++; kopf = kopie }
        fun rat() = Hoerschutz.rat(merker!!.ms, recht = true)
    }

    @Test fun keinAbendErreichtDieSperre() {
        val m = Mudita()
        val zufall = Random(1)
        var neustarts = 0
        repeat(500) { abend ->
            m.laut(zufall.nextInt(2 * STUNDE)) // Podcasts zwischen den Gigs zählen auch
            m.trikTrak()
            if (m.rat() != null) {
                m.neustart(); m.trikTrak(); neustarts++
                assertNull("nach dem Neustart ist Ruhe", m.rat())
            }
            m.laut(zufall.nextInt(3 * STUNDE, 15 * STUNDE / 2))
            assertTrue("Abend $abend: ${m.kopf / STUNDE} h", m.kopf < 20 * STUNDE)
        }
        assertTrue("$neustarts Neustarts bei 500 Abenden", neustarts in 100..250)
    }

    @Test fun mehrmalsOeffnenVerdecktDenZaehlerNicht() {
        val m = Mudita()
        m.laut(13 * STUNDE)
        repeat(3) { m.trikTrak(); assertNotNull(m.rat()) }
    }

    @Test fun neustartOhneTrikTrakDavorZaehltWeiter() {
        val m = Mudita()
        m.laut(13 * STUNDE); m.neustart(); m.trikTrak()
        assertNotNull("der Mudita hat die alte Zahl wieder eingelesen", m.rat())
        m.neustart(); m.trikTrak()
        assertNull(m.rat())
    }

    @Test fun wenigGezaehltHeisstKeineMeldung() {
        assertNull(Hoerschutz.rat(0, recht = true))
        assertNull(Hoerschutz.rat(Hoerschutz.MELDEN_AB - 1, recht = false))
    }

    @Test fun ohneRechtHilftNurDerLaptop() {
        val mit = Hoerschutz.rat(Hoerschutz.MELDEN_AB, recht = true)
        val ohne = Hoerschutz.rat(Hoerschutz.MELDEN_AB, recht = false)
        assertTrue(mit!!.contains("aus und wieder ein"))
        assertTrue(ohne!!.contains("Laptop"))
        assertNotEquals(mit, ohne)
    }

    @Test fun merkerHinUndZurueck() {
        assertEquals(Stand(43_200_000, 57), Stand.lesen(Stand(43_200_000, 57).zeile()))
        listOf("", "12", "a b", "1 2 3").forEach { assertNull(it, Stand.lesen(it)) }
    }
}
