package show.jangregersen.mitspieler

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TonartenTest {
    private fun lied(id: Long, titel: String, tonart: String = "") = Lied(id, titel, tonart = tonart)
    private val archiv = listOf(lied(1, "Angels", "E"), lied(2, "Crazy"), lied(3, "Jolene"), lied(4, "Valerie"), lied(5, "Yesterday", "F"))
    private val liste = Liste("Gig", listOf(SetInfo(9, "Set 1", listOf(archiv[3], archiv[0], archiv[2]))), archiv)

    @Test fun wunschKommtHeilAn() {
        for (w in listOf(Wunsch(12, "", "Bb"), Wunsch(3, "A#", ""), Wunsch(4, "G", "G → A♭ 7"), Wunsch(5, "a b", "100% +")))
            assertEquals(w, Wunsch.lesen(w.zeile()))
        assertTrue(Wunsch(Long.MAX_VALUE, "♯".repeat(12), "♯".repeat(12)).zeile().length <= Wunsch.MAX_ZEILE)
    }

    @Test fun unsinnIstKeinWunsch() {
        for (t in listOf("ok", "", "GET / HTTP/1.1", "tonart 1 =", "tonart x = =G", "tonart 1 G A", "tonart 1 = =%zz", "tonart 1 = =" + "G".repeat(13), "tonart 1 = =G%0AA"))
            assertNull(t, Wunsch.lesen(t))
    }

    @Test fun tonartenLesenUndGriff() {
        assertTrue(Tonarten.gleich("A#", "Bb"))
        assertTrue(Tonarten.gleich("H", "B"))
        assertTrue(Tonarten.gleich("hm", "Bm"))
        assertFalse(Tonarten.gleich("A", "Am"))
        assertFalse(Tonarten.gleich("B dorisch", "B dorisch"))
        // Grenade: Kapo 2, Griff Am klingt als Bm.
        assertEquals("Am", Tonarten.griff("Bm", 2))
        assertEquals("G", Tonarten.griff("Bb", 3))
        assertEquals("D", Tonarten.griff("Db", 11))
        assertNull(Tonarten.griff("G", 0))
        assertEquals(24, (Tonarten.DUR + Tonarten.MOLL).mapNotNull(Tonarten::lesen).toSet().size)
    }

    @Test fun fehlendeDesGigsZuerstUndDannWeiter() {
        val folge = Tonarten.reihenfolge(liste)
        assertEquals(listOf(4L, 3L, 2L, 1L, 5L), folge)
        assertEquals(4L, Tonarten.naechsterOhne(folge, null, liste))
        assertEquals(3L, Tonarten.naechsterOhne(folge, 4, liste))
        assertEquals("am Ende wieder von vorn", 4L, Tonarten.naechsterOhne(folge, 2, liste))
        assertNull(Tonarten.naechsterOhne(folge, 1, liste.copy(archiv = archiv.map { it.copy(tonart = "C") })))
    }

    @Test fun eintragBleibtBisDerMuditaIhnHat() {
        val o = Offene()
        o.eintragen(archiv[1], "Cm")
        assertEquals("Cm", liste.mit(o.alle()).archiv[1].tonart)
        assertEquals(Wunsch(2, "", "Cm"), o.naechster())
        assertFalse("noch nicht angekommen", o.abgleichen(archiv))
        assertEquals("wird wiederholt", Wunsch(2, "", "Cm"), o.naechster())
        assertTrue(o.abgleichen(archiv.map { if (it.id == 2L) it.copy(tonart = "Cm") else it }))
        assertNull(o.naechster())
    }

    @Test fun vertipptUndGleichVerbessert() {
        val o = Offene()
        o.eintragen(archiv[1], "C"); o.naechster()
        o.eintragen(archiv[1], "Cm")
        // Erst kommt noch der Tippfehler zurück, das ist nicht Jan.
        assertFalse(o.abgleichen(archiv.map { if (it.id == 2L) it.copy(tonart = "C") else it }))
        assertEquals("Cm", o.naechster()?.neu)
        // Zurück auf leer, obwohl schon etwas hinausging: muss auch hinaus.
        val p = Offene(); p.eintragen(archiv[1], "C"); p.naechster(); p.eintragen(archiv[1], "")
        assertEquals("", p.naechster()?.neu)
        // Noch nichts hinausgegangen: einfach vergessen.
        val q = Offene(); q.eintragen(archiv[1], "C"); q.eintragen(archiv[1], "")
        assertNull(q.naechster())
    }

    @Test fun jansEigeneAenderungGilt() {
        val o = Offene()
        o.eintragen(archiv[1], "Cm")
        assertTrue(o.abgleichen(archiv.map { if (it.id == 2L) it.copy(tonart = "Dm") else it }))
        assertTrue(o.alle().isEmpty())
        o.eintragen(archiv[2], "Bm")
        assertTrue("Song gelöscht", o.abgleichen(archiv.filter { it.id != 3L }))
        assertTrue(o.alle().isEmpty())
    }
}
