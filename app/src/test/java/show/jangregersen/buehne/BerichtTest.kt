package show.jangregersen.buehne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import show.jangregersen.buehne.daten.Bestand
import show.jangregersen.buehne.daten.Eintrag
import show.jangregersen.buehne.daten.Gig
import show.jangregersen.buehne.daten.PAUSE_STOPP
import show.jangregersen.buehne.daten.SetListe
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.mitspieler.Bericht
import show.jangregersen.buehne.spiel.Buehne
import show.jangregersen.buehne.spiel.OHNE_SET
import show.jangregersen.mitspieler.Lage
import show.jangregersen.mitspieler.SongTeil
import show.jangregersen.mitspieler.Wunsch

/** Was die Mitspieler-Anzeige zu sehen bekommt, muss dasselbe sein wie auf dem Mudita. */
class BerichtTest {
    private fun song(id: Long, pause: Int = 0) = Song(id, "Song $id", tonart = "G", pfad = "", dauerMs = 180_000, pauseSek = pause)
    private val b = Bestand(
        songs = listOf(song(1), song(2, 60), song(3, PAUSE_STOPP), song(4), song(5)),
        gigs = listOf(Gig(50, "Gig", sets = listOf(
            SetListe(100, "Set 1", listOf(Eintrag(1, true), Eintrag(2), Eintrag(3))),
            SetListe(101, "Set 2", listOf(Eintrag(4))),
        ))),
    )
    private val z = Buehne.Zustand(songId = 2, setId = 100, dauerMs = 180_000)

    @Test fun listeZeigtDenGanzenGigMitHaken() {
        val l = Bericht.liste(b, 100)
        assertEquals("Gig", l.gig)
        assertEquals(listOf("Set 1", "Set 2"), l.sets.map { it.name })
        assertEquals(listOf(true, false, false), l.sets[0].lieder.map { it.gespielt })
        assertTrue("ohne Set", Bericht.liste(b, null).sets.isEmpty())
        assertEquals("alle Songs auch ohne Set", 5, Bericht.liste(b, null).archiv.size)
    }

    @Test fun teileAusStudioOne() {
        val m = Bericht.ausDatei("1|180000|0=Intro;12500=Strophe 1;40000=Refrain\n\nquatsch\n2|x|0=A\n3|180000|\n4|180000|9=B;=C;x=D;2=A|4400\n5|180000||9600\n")
        assertEquals(setOf(1L, 4L, 5L), m.keys)
        assertEquals(listOf(0L, 4_400L, 9_600L), listOf(1L, 4L, 5L).map { Bericht.gemessen(song(it), m)?.bandMs })
        assertNull("anderer Track", Bericht.gemessen(song(5).copy(dauerMs = 170_000), m))
        assertEquals(9_600L, Bericht.stand(b, z, 0, band = { 9_600 }).bandMs)
        assertEquals(listOf(SongTeil("Intro", 0), SongTeil("Strophe 1", 12_500), SongTeil("Refrain", 40_000)), Bericht.teile(song(1), m))
        assertEquals(listOf(SongTeil("A", 2), SongTeil("B", 9)), Bericht.teile(song(4), m))
        assertTrue("anderer Track", Bericht.teile(song(1).copy(dauerMs = 181_000), m).isEmpty())
        assertTrue(Bericht.teile(song(5), m).isEmpty())
        // Was Jan selbst eingemessen hat, geht vor.
        val eigene = song(1).copy(lyrics = "[Strophe 1]\nHallo", marken = "0:5000")
        assertEquals(listOf(5_000L), Bericht.teile(eigene, m).map { it.startMs })
    }

    @Test fun tonartVomZweitenHandy() {
        val neu = Bericht.eintragen(b, Wunsch(2, "G", "Am"), null)
        assertEquals("Am", neu.song(2)?.tonart)
        // Sonst bleibt alles, wie es ist.
        assertEquals(b, Bericht.eintragen(neu, Wunsch(2, "Am", "G"), null))
        // Jan hat inzwischen selbst etwas eingetragen: seins gilt.
        assertEquals(neu, Bericht.eintragen(neu, Wunsch(2, "G", "C"), null))
        // Außer der Stand kam selbst vom zweiten Handy (vertippt und gleich verbessert).
        assertEquals("C", Bericht.eintragen(neu, Wunsch(2, "G", "C"), "Am").song(2)?.tonart)
        assertEquals("unbekannter Song", b, Bericht.eintragen(b, Wunsch(99, "", "C"), null))
    }

    @Test fun lagen() {
        assertEquals(Lage.BEREIT, Bericht.stand(b, z, 0).lage)
        assertEquals(Lage.LAEUFT, Bericht.stand(b, z.copy(spielt = true), 5_000).lage)
        assertEquals(Lage.ANGEHALTEN, Bericht.stand(b, z, 5_000).lage)
        val pause = Buehne.Pause(18, 30, "Pause", "")
        Bericht.stand(b, z.copy(pause = pause), 5_000).let { assertEquals(Lage.PAUSE, it.lage); assertEquals(18, it.restSek); assertEquals(0, it.positionMs) }
        assertEquals(Lage.SUCHT, Bericht.stand(b, z.copy(pause = pause, pauseWartet = true), 0).lage)
        assertEquals(Lage.SET_ENDE, Bericht.stand(b, z.copy(setDurch = "Set 1 ist durch"), 0).lage)
        assertEquals(Lage.SET_ENDE, Bericht.stand(b, z.copy(songId = null, setDurch = "Set 1 ist durch"), 0).lage)
        assertEquals(Lage.LEER, Bericht.stand(b, Buehne.Zustand(), 0).lage)
    }

    @Test fun danachFolgtDemMudita() {
        Bericht.stand(b, z, 0).let { assertEquals(3L, it.danach?.id); assertTrue(it.weiter); assertEquals(60, it.pauseSek) }
        // Schild DANACH auf einem Spontan-Song.
        assertEquals(5L, Bericht.stand(b, z.copy(danach = Buehne.Wahl(100, 5)), 0).danach?.id)
        // Song 3 steht auf „Stopp“: danach kommt nichts von selbst.
        Bericht.stand(b, z.copy(songId = 3), 0).let { assertEquals(2L, it.danach?.id); assertFalse(it.weiter); assertEquals(0, it.pauseSek) }
        // Folge-Set gewählt.
        Bericht.stand(b, z.copy(setDanach = 101), 0).let { assertEquals(4L, it.danach?.id); assertFalse(it.weiter) }
        // Danach frei aus dem Archiv, bzw. schon ganz ohne Set.
        assertNull(Bericht.stand(b, z.copy(setDanach = OHNE_SET), 0).danach)
        assertEquals(5L, Bericht.stand(b, Buehne.Zustand(songId = 1, danach = Buehne.Wahl(null, 5)), 0).danach?.id)
    }

    @Test fun probehoerenBleibtPrivat() {
        val s = Bericht.stand(b, z.copy(probe = true, spielt = true), 9_000)
        assertEquals(Lage.LEER, s.lage); assertNull(s.lied)
    }

    @Test fun nurEingemesseneTeileInSpielreihenfolge() {
        val s = song(9).copy(lyrics = "[Strophe]\na\n[Refrain]\nb", marken = "0:5000,1:20000,-1:35000,1:-1")
        assertEquals(listOf(SongTeil("Refrain", 20_000), SongTeil("Instrumental", 35_000)), Bericht.teile(s).drop(1))
        assertEquals(5_000L, Bericht.teile(s).first().startMs)
        assertTrue(Bericht.teile(song(9)).isEmpty())
    }
}
