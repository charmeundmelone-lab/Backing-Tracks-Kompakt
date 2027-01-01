package show.jangregersen.buehne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import show.jangregersen.buehne.daten.SichereDatei
import java.io.File
import java.nio.file.Files

/** 1.1.2027 (Jan: „kein speicherplatz auf n mudita“): Ein voller Speicher darf keine Sets kosten. */
class SichereDateiTest {
    private val ordner = Files.createTempDirectory("sicher").toFile().apply { deleteOnExit() }
    private val datei = File(ordner, "bestand.json")
    private fun da(name: String) = File(ordner, name)
    /** Deutet nur, was mit „ok“ anfängt. */
    private val deuten = { t: String -> require(t.startsWith("ok")) { "kaputt" }; t }

    /** Ein Ordner an der Stelle der Zwischendatei: Schreiben geht so wenig wie bei vollem Speicher. */
    private fun voll() { da("bestand.json.neu").mkdir(); File(da("bestand.json.neu"), "x").writeText("x") }
    private fun wiederPlatz() { da("bestand.json.neu").deleteRecursively() }

    @Test fun schreibenUndLesen() {
        val s = SichereDatei(datei)
        assertNull(s.laden(lesen = deuten))
        assertTrue(s.schreiben("ok 1")); assertTrue(s.schreiben("ok 2"))
        assertEquals("ok 2", SichereDatei(datei).laden(lesen = deuten))
        assertEquals("ok 1", da("bestand.json.davor").readText())
        assertEquals(setOf("bestand.json", "bestand.json.davor"), ordner.list()!!.toSet())
    }

    @Test fun vollerSpeicherLaesstDenAltenStandGanz() {
        val s = SichereDatei(datei)
        s.schreiben("ok 1"); s.schreiben("ok 2")
        voll()
        assertFalse(s.schreiben("ok 3"))
        assertEquals("ok 2", datei.readText()); assertEquals("ok 1", da("bestand.json.davor").readText())
        wiederPlatz()
        assertTrue(s.schreiben("ok 3"))
        assertEquals("ok 3", datei.readText()); assertEquals("ok 2", da("bestand.json.davor").readText())
    }

    /** Für die neue Datei reicht der Platz gerade noch, für die Kopie davor nicht: Der ältere Stand bleibt liegen. */
    @Test fun keinPlatzFuerDieKopie() {
        val s = SichereDatei(datei)
        s.schreiben("ok 1"); s.schreiben("ok 2")
        da("bestand.json.davor.neu").mkdir(); File(da("bestand.json.davor.neu"), "x").writeText("x")
        assertTrue(s.schreiben("ok 3"))
        assertEquals("ok 3", datei.readText()); assertEquals("ok 1", da("bestand.json.davor").readText())
    }

    @Test fun kaputteDateiNimmtDenStandDavor() {
        SichereDatei(datei).apply { schreiben("ok 1"); schreiben("ok 2") }
        datei.writeText("")
        val s = SichereDatei(datei); var gemeldet = 0
        assertEquals("ok 1", s.laden({ gemeldet++ }, deuten))
        assertEquals(1, gemeldet); assertTrue(s.ausDavor)
        // Das nächste Speichern rettet den guten Stand davor nicht weg.
        assertTrue(s.schreiben("ok 3"))
        assertEquals("ok 3", datei.readText()); assertEquals("ok 1", da("bestand.json.davor").readText())
        assertFalse(s.ausDavor)
    }

    /** Absturz genau zwischen Löschen und Umbenennen: Die Datei fehlt, der Stand davor ist noch da. */
    @Test fun fehlendeDateiNimmtDenStandDavor() {
        SichereDatei(datei).apply { schreiben("ok 1"); schreiben("ok 2") }
        datei.delete()
        val s = SichereDatei(datei); var gemeldet = 0
        assertEquals("ok 1", s.laden({ gemeldet++ }, deuten))
        assertEquals(0, gemeldet); assertTrue(s.ausDavor)
    }

    @Test fun beideKaputt() {
        datei.writeText("x"); da("bestand.json.davor").writeText("y")
        assertNull(SichereDatei(datei).laden(lesen = deuten))
    }
}
