package show.jangregersen.buehne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import show.jangregersen.buehne.daten.Testdatei
import java.io.File
import java.nio.file.Files

/** Ein abgebrochener Test darf Jan nicht im Testmodus auf die Bühne schicken (so geschehen am 5. und 6.12.). */
class TestdateiTest {
    private val ordner = Files.createTempDirectory("testdatei").toFile().apply { deleteOnExit() }
    private val jetzt = 1_798_800_000_000L
    private val stunde = 3_600_000L

    private fun lege(name: String, um: Long) = File(ordner, name).apply { writeText(""); setLastModified(um) }

    @Test fun giltZweiStunden() {
        lege("testmodus", jetzt - 5_000)
        assertTrue(Testdatei.liegt(ordner, "testmodus", jetzt))
        assertTrue(Testdatei.liegt(ordner, "testmodus", jetzt + 1 * stunde))
        assertFalse(Testdatei.liegt(ordner, "testmodus", jetzt + 3 * stunde))
        assertFalse(Testdatei.liegt(ordner, "test-leise", jetzt))
    }

    @Test fun altesWirdWeggeraeumtSonstNichts() {
        lege("testmodus", jetzt - 9 * stunde); lege("test-leise", jetzt - 9 * stunde)
        lege("test-fuss", jetzt - 1_000)
        lege("bestand.json", jetzt - 9 * stunde); lege("test-bestand.json", jetzt - 9 * stunde)
        Testdatei.aufraeumen(ordner, jetzt)
        assertEquals(setOf("test-fuss", "bestand.json", "test-bestand.json"), ordner.list()!!.toSet())
    }

    /** Die Uhr stand beim Anlegen falsch: im Zweifel gelten Jans Daten. */
    @Test fun dateiAusDerZukunftGiltNicht() {
        lege("testmodus", jetzt + 5 * stunde)
        assertFalse(Testdatei.liegt(ordner, "testmodus", jetzt))
        Testdatei.aufraeumen(ordner, jetzt)
        assertFalse(File(ordner, "testmodus").exists())
    }
}
