package show.jangregersen.buehne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.Tempo
import show.jangregersen.buehne.ui.ArchivBlick
import show.jangregersen.buehne.ui.ArchivFilter
import show.jangregersen.buehne.ui.HauptZustand
import show.jangregersen.buehne.ui.Navi
import show.jangregersen.buehne.ui.Seite
import show.jangregersen.buehne.ui.filterbar
import show.jangregersen.buehne.ui.kapos

/** Filter im Archiv und die Zurück-Taste (1.1.2027). */
class ArchivFilterTest {
    private fun song(id: Long, titel: String, kapo: Int = 0, tempo: Int = Tempo.OHNE) = Song(id, titel, kapo = kapo, tempo = tempo, pfad = "$id.wav")
    private val songs = listOf(
        song(1, "Adler", kapo = 0, tempo = Tempo.LANGSAM),
        song(2, "Biber", kapo = 2, tempo = Tempo.SCHNELL),
        song(3, "Clown", kapo = 2, tempo = Tempo.MITTEL),
        song(4, "Dachs", kapo = 4, tempo = Tempo.MITTEL),
        song(5, "Esel", kapo = -1, tempo = Tempo.OHNE)
    )
    private fun ArchivFilter.titel() = songs.filter(::passt).map { it.titel }

    @Test fun ohneFilterSindAlleDa() {
        val f = ArchivFilter()
        assertFalse(f.aktiv); assertNull(f.text)
        assertEquals(songs.map { it.titel }, f.titel())
    }

    @Test fun kapoUndTempoZusammen() {
        val f = ArchivFilter()
        f.kapoTipp(2)
        assertEquals(listOf("Biber", "Clown"), f.titel()); assertEquals("Kapo 2", f.text)
        f.tempoTipp(Tempo.SCHNELL)
        assertEquals(listOf("Biber"), f.titel()); assertEquals("Kapo 2 · schnell", f.text)
    }

    @Test fun kapoNullMeintAuchNieEingetragene() {
        val f = ArchivFilter(); f.kapoTipp(0)
        assertEquals(listOf("Adler", "Esel"), f.titel()); assertEquals("Kapo 0", f.text); assertTrue(f.aktiv)
        assertEquals(listOf(0, 2, 4), kapos(songs))
    }

    @Test fun nochmalTippenNimmtZurueck() {
        val f = ArchivFilter()
        f.kapoTipp(2); f.tempoTipp(Tempo.MITTEL); f.kapoTipp(2)
        assertEquals("mittel", f.text); assertEquals(listOf("Clown", "Dachs"), f.titel())
        f.tempoTipp(Tempo.MITTEL); assertFalse(f.aktiv)
    }

    @Test fun andererKapoErsetztDenAlten() {
        val f = ArchivFilter(); f.kapoTipp(2); f.kapoTipp(4)
        assertEquals(listOf("Dachs"), f.titel())
    }

    @Test fun trichterSetztAllesZurueck() {
        val f = ArchivFilter(); f.kapoTipp(2); f.tempoTipp(Tempo.SCHNELL); f.aus()
        assertFalse(f.aktiv); assertEquals(5, f.titel().size)
    }

    @Test fun blassIstWasKeinenSongBraechte() {
        val f = ArchivFilter()
        assertTrue(f.hatKapo(songs, 4) && f.hatTempo(songs, Tempo.SCHNELL))
        f.tempoTipp(Tempo.SCHNELL)
        assertTrue(f.hatKapo(songs, 2)); assertFalse(f.hatKapo(songs, 4)); assertFalse(f.hatKapo(songs, 0))
        // Ein anderes Tempo bleibt wählbar, solange kein Kapo dagegen spricht.
        assertTrue(f.hatTempo(songs, Tempo.MITTEL))
        f.tempoTipp(Tempo.SCHNELL); f.kapoTipp(4)
        assertTrue(f.hatTempo(songs, Tempo.MITTEL)); assertFalse(f.hatTempo(songs, Tempo.SCHNELL)); assertTrue(f.hatKapo(songs, 2))
    }

    @Test fun keinTrichterWennEsNichtsZuFilternGibt() {
        assertTrue(filterbar(songs))
        assertFalse(filterbar(listOf(song(1, "A"), song(2, "B"))))
        assertTrue(filterbar(listOf(song(1, "A"), song(2, "B", kapo = 3))))
        assertTrue(filterbar(listOf(song(1, "A", tempo = Tempo.MITTEL))))
        assertFalse(filterbar(emptyList()))
    }

    /** Jan nach Silvester: „songs nicht mehr gefunden“. Im Buchstabenfeld und beim Aufmachen des Archivs darf nie ein Filter an sein. */
    @Test fun beiDenBuchstabenIstDerFilterAus() {
        val blick = ArchivBlick(feld = false)
        blick.filterZeile = true; blick.filter.kapoTipp(3)
        blick.zuBuchstaben()
        assertTrue(blick.feld); assertFalse(blick.filterZeile); assertFalse(blick.filter.aktiv)

        val archiv = HauptZustand.archiv
        archiv.feld = false; archiv.filterZeile = true; archiv.filter.tempoTipp(Tempo.LANGSAM); archiv.kuenstler = true
        HauptZustand.zumArchiv()
        assertTrue(archiv.feld); assertFalse(archiv.filterZeile); assertFalse(archiv.filter.aktiv); assertFalse(archiv.kuenstler)
    }

    @Test fun jedeSeiteSongsDazuFaengtOhneFilterAn() {
        val erste = Seite.Archiv(1); erste.blick.filter.kapoTipp(2)
        assertFalse(Seite.Archiv(1).blick.filter.aktiv)
    }

    @Test fun zurueckTasteBleibtBeimHauptbildschirmStehen() {
        val navi = Navi()
        val vorher = navi.stapel.toList()
        repeat(3) { navi.taste() }
        assertEquals(Seite.Setliste, navi.oben); assertEquals(vorher, navi.stapel.toList())
    }
}
