package show.jangregersen.buehne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import show.jangregersen.buehne.daten.Bestand
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.Tempo
import show.jangregersen.buehne.daten.archivListe
import show.jangregersen.buehne.daten.buchstaben
import show.jangregersen.buehne.daten.kuenstlerBuchstaben
import show.jangregersen.buehne.daten.titelBuchstaben
import show.jangregersen.buehne.daten.zuBuchstabe
import show.jangregersen.buehne.ui.ArchivFilter

/** 1.1.2027 (Jan: „songsuche ist auch fummelig“): Buchstabe, dann stehen nur noch die passenden Songs da. */
class SucheTest {
    private val songs = listOf(
        Song(1, "The World I Know", "Collective Soul", pfad = "a"), Song(2, "Wonderwall", "Oasis", pfad = "b"), Song(3, "Ätsch", "Die Ärzte", pfad = "c"),
        Song(4, "Africa", "Toto", pfad = "d"), Song(5, "99 Luftballons", "Nena", pfad = "e"), Song(6, "Two Princes", "Spin Doctors", pfad = "f"),
        Song(7, "Über den Wolken", "Reinhard Mey", pfad = "g"), Song(8, "Bed of Roses", "Bon Jovi", pfad = "h"), Song(9, "Runaway", "Bon Jovi", pfad = "i"))
    private val liste = Bestand(songs, emptyList(), 100).archivListe(null, emptySet())
    private fun titel(c: Char?, kuenstler: Boolean = false) = liste.zuBuchstabe(c, kuenstler).map { it.song.titel }

    @Test fun artikelZaehltNichtAlleinAberAuch() {
        assertEquals(listOf('T', 'W'), titelBuchstaben("The World I Know"))
        assertEquals(listOf('T'), titelBuchstaben("Two Princes"))
        assertEquals(listOf('D', 'W'), titelBuchstaben("Der Weg"))
        // Besteht der Titel nur aus dem Artikel, steht er eben dort.
        assertEquals(listOf('A'), titelBuchstaben("A"))
        assertEquals(listOf('#'), titelBuchstaben("99 Luftballons"))
        assertEquals(listOf('#'), titelBuchstaben("  "))
        assertEquals(listOf('I'), titelBuchstaben("(I Can't Get No) Satisfaction"))
    }

    @Test fun nurDiePassendenSongs() {
        assertEquals(listOf("Africa", "Ätsch"), titel('A'))
        // Erst die Titel, die wirklich so anfangen, dann die mit „The“ davor.
        assertEquals(listOf("Wonderwall", "The World I Know"), titel('W'))
        assertEquals(listOf("The World I Know", "Two Princes"), titel('T'))
        assertEquals(listOf("Über den Wolken"), titel('U'))
        assertEquals(listOf("99 Luftballons"), titel('#'))
        assertEquals(emptyList<String>(), titel('Q'))
        assertEquals(9, titel(null).size)
    }

    @Test fun buchstabenFeldZeigtNurWasEsGibt() {
        assertEquals(setOf('T', 'W', 'A', '#', 'U', 'B', 'R'), liste.buchstaben())
        // Jeder Song ist über mindestens ein Feld zu finden, nach Titel und nach Künstler.
        for (k in listOf(false, true)) assertEquals(songs.map { it.id }.toSet(), liste.buchstaben(k).flatMap { liste.zuBuchstabe(it, k) }.map { it.song.id }.toSet())
    }

    @Test fun nachKuenstler() {
        assertEquals(listOf('B', 'J'), kuenstlerBuchstaben("Bon Jovi"))
        assertEquals(listOf('A'), kuenstlerBuchstaben("Die Ärzte"))
        assertEquals(listOf('S', 'G'), kuenstlerBuchstaben("Simon & Garfunkel"))
        assertEquals(emptyList<Char>(), kuenstlerBuchstaben(""))
        assertEquals(listOf("Bed of Roses", "Runaway"), titel('B', true))
        assertEquals(listOf("Bed of Roses", "Runaway"), titel('J', true))
        // S: Spin Doctors und Collective Soul, sortiert nach Künstler.
        assertEquals(listOf("The World I Know", "Two Princes"), titel('S', true))
    }

    /** Die Filter gibt es nur noch beim Zusammenstellen. Jede Seite beginnt ohne. */
    @Test fun filterPasst() {
        val ohne = Song(1, "a", pfad = "a", kapo = 0, tempo = Tempo.OHNE); val zwei = Song(2, "b", pfad = "b", kapo = 2, tempo = 3)
        val f = ArchivFilter()
        assertTrue(f.passt(ohne) && f.passt(zwei))
        f.kapo = 2
        assertTrue(f.passt(zwei)); assertFalse(f.passt(ohne))
        f.kapo = 0
        assertTrue(f.passt(ohne)); assertFalse(f.passt(zwei))
        f.kapo = -1; f.tempo = 3
        assertTrue(f.passt(zwei)); assertFalse(f.passt(ohne))
        assertTrue(ArchivFilter().passt(ohne))
    }
}
