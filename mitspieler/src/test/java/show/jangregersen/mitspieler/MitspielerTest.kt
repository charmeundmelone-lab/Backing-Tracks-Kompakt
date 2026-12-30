package show.jangregersen.mitspieler

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MitspielerTest {
    private val eins = Lied(1, "Erster „Song“", "Jemand", "F#m", 96, 200_000, "Einsatz nach\n2 Takten", true, 3)
    private val zwei = Lied(2, "Zweiter")
    private val teile = listOf(SongTeil("Strophe 1", 10_000), SongTeil("Solo", 40_000), SongTeil("Refrain", 70_000))

    @Test fun meldungenKommenUnveraendertAn() {
        val l = Liste("Gig", listOf(SetInfo(7, "Set 1", listOf(eins, zwei)), SetInfo(8, "Set 2", emptyList())), listOf(eins, zwei))
        val s = Stand(Lage.LAEUFT, 7, eins, zwei, true, 30, 12_345, 200_000, 0, teile)
        // Eine Meldung ist genau eine Zeile, auch mit Umbruch in der Notiz.
        assertFalse(MeldungJson.liste(l).contains('\n'))
        assertEquals(l, MeldungJson.lesen(MeldungJson.liste(l)))
        assertEquals(s, MeldungJson.lesen(MeldungJson.stand(s)))
        assertEquals(s.copy(bandMs = 4_400), MeldungJson.lesen(MeldungJson.stand(s.copy(bandMs = 4_400))))
        assertEquals(Stand(), MeldungJson.lesen(MeldungJson.stand(Stand())))
    }

    @Test fun bandSetztEin() {
        val s = Stand(Lage.LAEUFT, 7, eins, positionMs = 1_000, dauerMs = 200_000, teile = teile, bandMs = 9_600)
        Ansicht.von(s, 0).let { assertEquals(9, it.bandInSek); assertFalse(it.bandNah); assertNull("nur eine Zahl", it.teilGleich) }
        assertTrue(Ansicht.von(s, 2_000).bandNah)
        Ansicht.von(s, 8_600).let { assertEquals(0, it.bandInSek); assertFalse(it.bandNah); assertEquals("Strophe 1", it.teilGleich) }
        // Kommt die Band erst spät, laufen die Songteile davor schon mit.
        Ansicht.von(s.copy(bandMs = 45_000), 14_000).let { assertEquals(30, it.bandInSek); assertEquals("Strophe 1", it.teilJetzt) }
        assertEquals("noch nicht gestartet", 0, Ansicht.von(s.copy(lage = Lage.BEREIT, positionMs = 0), 0).bandInSek)
    }

    @Test fun fremdesWirdUebergangen() {
        assertNull(MeldungJson.lesen("HTTP/1.1 400 Bad Request"))
        assertNull(MeldungJson.lesen("{\"art\":\"neu\"}"))
        assertEquals(Lage.LEER, (MeldungJson.lesen("{\"art\":\"stand\",\"lage\":\"KENNT_KEINER\"}") as Stand).lage)
    }

    @Test fun spontanSongsStehenAnIhrerStelle() {
        val drei = Lied(3, "Dritter"); val vier = Lied(4, "Aus dem Archiv"); val fuenf = Lied(5, "Noch einer")
        val l = Liste("Gig", listOf(SetInfo(7, "Set 1", listOf(eins, zwei, drei)), SetInfo(8, "Set 2", listOf(Lied(6, "Später")))))
        fun titel(s: Stand) = zeilen(l, s).map { if (it.lied == null) "#" else (if (it.spontan) "+" else "") + it.lied!!.id }
        assertEquals(listOf("#", "1", "2", "3", "#", "6"), titel(Stand(Lage.LAEUFT, 7, zwei, drei)))
        assertEquals(listOf("#", "1", "2", "+4", "3", "#", "6"), titel(Stand(Lage.LAEUFT, 7, zwei, vier)))
        assertEquals(listOf("#", "1", "+4", "2", "3", "#", "6"), titel(Stand(Lage.LAEUFT, 7, vier, zwei)))
        assertEquals(listOf("#", "1", "+4", "+5", "2", "3", "#", "6"), titel(Stand(Lage.PAUSE, 7, vier, fuenf)))
        assertEquals("aus Set 2 vorgezogen: steht dort schon", listOf("#", "1", "2", "3", "#", "6"), titel(Stand(Lage.LAEUFT, 7, zwei, Lied(6, "Später"))))
    }

    @Test fun songLaeuftNachEigenerUhrWeiter() {
        val s = Stand(Lage.LAEUFT, 7, eins, positionMs = 38_000, dauerMs = 200_000, teile = teile)
        val a = Ansicht.von(s, 500)
        assertEquals(38_500, a.positionMs)
        assertEquals("Strophe 1", a.teilJetzt); assertEquals("Solo", a.teilGleich); assertEquals(2, a.teilInSek)
        assertTrue(a.teilNah)
        val b = Ansicht.von(s, 2_000)
        assertEquals("Solo", b.teilJetzt); assertEquals("Refrain", b.teilGleich); assertEquals(30, b.teilInSek)
        assertFalse(b.teilNah)
        assertEquals("über das Ende hinaus", 200_000, Ansicht.von(s, 900_000).positionMs)
    }

    @Test fun vorDemErstenUndNachDemLetztenTeil() {
        val s = Stand(Lage.LAEUFT, 7, eins, positionMs = 1_000, dauerMs = 200_000, teile = teile)
        assertNull(Ansicht.von(s, 0).teilJetzt); assertEquals("Strophe 1", Ansicht.von(s, 0).teilGleich); assertEquals(9, Ansicht.von(s, 0).teilInSek)
        val e = Ansicht.von(s, 80_000)
        assertEquals("Refrain", e.teilJetzt); assertNull(e.teilGleich); assertFalse(e.teilNah)
    }

    @Test fun pauseZaehltAngehaltenSteht() {
        assertEquals(17, Ansicht.von(Stand(Lage.PAUSE, 7, zwei, restSek = 20), 3_200).startInSek)
        assertEquals(0, Ansicht.von(Stand(Lage.PAUSE, 7, zwei, restSek = 2), 9_000).startInSek)
        assertEquals("Countdown steht", 20, Ansicht.von(Stand(Lage.SUCHT, 7, zwei, restSek = 20), 9_000).startInSek)
        assertEquals(5_000, Ansicht.von(Stand(Lage.ANGEHALTEN, 7, eins, positionMs = 5_000, dauerMs = 9_000), 60_000).positionMs)
    }

    @Test fun tonartSchoenGeschrieben() {
        assertEquals("F♯m", Ansicht.tonart("F#m")); assertEquals("E♭", Ansicht.tonart("Eb")); assertEquals("D♭m", Ansicht.tonart("Dbm"))
        assertEquals("–", Ansicht.tonart(" ")); assertEquals("G", Ansicht.tonart("G"))
    }

    @Test fun nachbarnImNetz() {
        val n = Suche.nachbarn("192.168.43.1")
        assertEquals(253, n.size); assertEquals("192.168.43.2", n.first()); assertFalse("192.168.43.1" in n)
        assertTrue(Suche.gleichesNetz("10.0.0.5", "10.0.0.77")); assertFalse(Suche.gleichesNetz("10.0.0.5", "10.0.1.5"))
        assertFalse(Suche.gleichesNetz("10.0.0.5", "")); assertTrue(Suche.nachbarn("quatsch").isEmpty())
    }
}
