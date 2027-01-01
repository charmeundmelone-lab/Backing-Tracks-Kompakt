package show.jangregersen.buehne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import show.jangregersen.buehne.daten.SichereDatei
import show.jangregersen.buehne.daten.Tageskopien
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.ZoneId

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

    /** Dann ist die App leer, und das muss Jan erfahren. Beim allerersten Start ist sie auch leer, aber nichts ist verloren. */
    @Test fun beideKaputt() {
        SichereDatei(datei).apply { assertNull(laden(lesen = deuten)); assertFalse(verloren) }
        datei.writeText("x"); da("bestand.json.davor").writeText("y")
        SichereDatei(datei).apply { assertNull(laden(lesen = deuten)); assertTrue(verloren); assertFalse(ausDavor) }
        datei.delete()
        SichereDatei(datei).apply { assertNull(laden(lesen = deuten)); assertTrue(verloren) }
        da("bestand.json.davor").writeText("ok 1")
        SichereDatei(datei).apply { assertEquals("ok 1", laden(lesen = deuten)); assertFalse(verloren); assertTrue(ausDavor) }
    }

    /** Unter Windows lässt sich eine offene Datei nicht ersetzen. Dann bleibt sie, wie sie war, und nichts Halbes bleibt liegen. */
    @Test fun offeneDateiBleibtGanz() {
        val s = SichereDatei(datei)
        s.schreiben("ok 1")
        val ging = datei.inputStream().use { s.schreiben("ok 2") }
        assertEquals(if (ging) "ok 2" else "ok 1", datei.readText())
        assertTrue(s.schreiben("ok 3")); assertEquals("ok 3", datei.readText())
        assertEquals(setOf("bestand.json", "bestand.json.davor"), ordner.list()!!.toSet())
    }

    /** Der letzte Stand jedes Tages bleibt liegen, höchstens so viele wie gewünscht, und die neueste lesbare springt ein. */
    @Test fun jedenTagEineKopie() {
        val tage = Tageskopien(datei, behalten = 3)
        fun amTag(tag: Int, text: String) {
            datei.writeText(text); datei.setLastModified(LocalDate.of(2027, 1, tag).atTime(20, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
        }
        tage.merken(LocalDate.of(2027, 1, 1)); assertNull(tage.neueste(deuten))
        amTag(1, "ok eins"); tage.merken(LocalDate.of(2027, 1, 1)); assertNull("am selben Tag noch keine", tage.neueste(deuten))
        tage.merken(LocalDate.of(2027, 1, 2)); assertEquals("ok eins", tage.neueste(deuten))
        amTag(2, "ok zwei"); tage.merken(LocalDate.of(2027, 1, 5))
        amTag(2, "ok später"); tage.merken(LocalDate.of(2027, 1, 5)); assertEquals("die erste Kopie eines Tages bleibt", "ok zwei", tage.neueste(deuten))
        amTag(5, "ok fünf"); tage.merken(LocalDate.of(2027, 1, 6)); amTag(6, "kaputt"); tage.merken(LocalDate.of(2027, 1, 7))
        assertEquals(setOf("bestand-2027-01-02.json", "bestand-2027-01-05.json", "bestand-2027-01-06.json"), da("sicherung").list()!!.toSet())
        assertEquals("ok fünf", tage.neueste(deuten))
    }
}
