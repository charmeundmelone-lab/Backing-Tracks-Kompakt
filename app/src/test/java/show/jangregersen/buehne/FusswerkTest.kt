package show.jangregersen.buehne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import show.jangregersen.buehne.audio.Stellenplan
import show.jangregersen.buehne.fuss.Belegung
import show.jangregersen.buehne.fuss.Taste
import show.jangregersen.buehne.fuss.Tat
import show.jangregersen.buehne.mitspieler.Bericht
import show.jangregersen.buehne.spiel.Sprung
import show.jangregersen.buehne.spiel.Sprungplan
import show.jangregersen.mitspieler.SongTeil

/** Belegung, Sprünge und Stellen-Rechnung für den Fußschalter (30.12.). */
class FusswerkTest {
    private val teile = listOf(
        SongTeil("Intro", 0), SongTeil("Strophe", 10_000), SongTeil("Refrain", 30_000), SongTeil("Solo", 50_000),
        SongTeil("Strophe 2", 70_000), SongTeil("Refrain", 90_000), SongTeil("Refrain", 110_000), SongTeil("Outro", 130_000), SongTeil("Schluss", 140_000)
    )

    @Test fun `Belegung übersteht Speichern und kaputte Dateien`() {
        val m = Belegung.GRUND + (Taste.C to Tat.SCHLEIFE) + (Taste.D to Tat.BAND)
        assertEquals(m, Belegung.lesen(Belegung.schreiben(m)))
        assertEquals(Belegung.GRUND, Belegung.lesen(""))
        assertEquals(Belegung.GRUND + (Taste.B to Tat.SCHLUSS), Belegung.lesen("A=GIBTSNICHT\r\nB=SCHLUSS\nX=PLAY\nquatsch"))
        assertEquals("A Play · B Stopp · C zurück · D weiter", Belegung.kurz(Belegung.GRUND))
    }

    @Test fun `Schleife und nochmal springen vom Ende des laufenden Teils an seinen Anfang`() {
        assertEquals(Sprung(70_000, 50_000, "Solo"), Sprungplan.nochmal(teile, 55_000).first())
        // Knapp vor der Grenze: Ist es zu spät für das Solo, gilt der Teil, der gerade kommt.
        assertEquals(listOf(Sprung(70_000, 50_000, "Solo"), Sprung(90_000, 70_000, "Strophe 2")), Sprungplan.nochmal(teile, 69_900))
        // Genau auf der Eins zählt schon der neue Teil.
        assertEquals("Strophe 2", Sprungplan.nochmal(teile, 70_000).first().name)
    }

    @Test fun `Der letzte Teil lässt sich nicht wiederholen`() = assertTrue(Sprungplan.nochmal(teile, 145_000).isEmpty())

    @Test fun `Zum Schluss geht an den Anfang der Schlussteile`() {
        assertEquals(Sprung(50_000, 130_000, "Outro"), Sprungplan.zumSchluss(teile, 31_000).first())
        // Läuft schon der letzte Refrain, kommt der Schluss ohnehin.
        assertTrue(Sprungplan.zumSchluss(teile, 115_000).isEmpty())
        assertTrue(Sprungplan.zumSchluss(teile, 135_000).isEmpty())
        // Ohne eigenen Schluss: der letzte Teil.
        assertEquals("Refrain", Sprungplan.zumSchluss(teile.take(7), 12_000).first().name)
    }

    @Test fun `Zum letzten Refrain nur, wenn noch einer weiter hinten liegt`() {
        assertEquals(Sprung(70_000, 110_000, "Refrain"), Sprungplan.zumLetztenRefrain(teile, 60_000).first())
        assertTrue(Sprungplan.zumLetztenRefrain(teile, 95_000).isEmpty())
        assertTrue(Sprungplan.zumLetztenRefrain(teile, 120_000).isEmpty())
        assertTrue(Sprungplan.zumLetztenRefrain(teile.filter { it.name != "Refrain" }, 0).isEmpty())
    }

    @Test fun `Ohne Teile passiert nichts`() {
        assertTrue(Sprungplan.nochmal(emptyList(), 5).isEmpty())
        assertTrue(Sprungplan.zumSchluss(emptyList(), 5).isEmpty())
        assertTrue(Sprungplan.zumLetztenRefrain(emptyList(), 5).isEmpty())
    }

    @Test fun `Nächste Eins`() {
        assertEquals(4000L, Sprungplan.taktNach(listOf(0, 2000, 4000), 2000))
        assertNull(Sprungplan.taktNach(listOf(0, 2000), 2500))
        assertNull(Sprungplan.taktNach(emptyList(), 0))
    }

    @Test fun `Takte kommen aus der Datei, alte Dateien gehen weiter`() {
        val m = Bericht.ausDatei("1|200000|0=Intro;8000=Strophe|4400|0,2000,4000\n2|100000|0=A;5000=B|300")
        assertEquals(listOf(0L, 2000L, 4000L), m.getValue(1).takte)
        assertEquals(emptyList<Long>(), m.getValue(2).takte)
    }

    @Test fun `Stelle im Song mit Nähten und Vorrat`() {
        val p = Stellenplan()
        assertEquals(500, p.stelle(500))
        p.naht(1000, 200)               // nach 1000 gespielten Frames weiter bei 200
        assertEquals(999, p.stelle(999)) // noch die Zeit davor zu hören
        assertEquals(200, p.stelle(1000))
        assertEquals(700, p.stelle(1500))
        p.naht(1800, 200); p.naht(2600, 200)
        assertEquals(900, p.stelle(1700))
        assertEquals(999, p.stelle(2599))
        assertEquals(250, p.stelle(2650))
        p.neu(5000)
        assertEquals(5010, p.stelle(10))
    }
}
