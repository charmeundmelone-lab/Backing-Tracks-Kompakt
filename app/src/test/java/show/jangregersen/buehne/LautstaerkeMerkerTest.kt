package show.jangregersen.buehne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import show.jangregersen.buehne.audio.LautstaerkeMerker
import java.io.File

/** 26.12.: Nach dem Schließen gilt wieder Jans eigene Lautstärke, pro Ausgang und auch nach hartem Ende. */
class LautstaerkeMerkerTest {
    @get:Rule val ordner = TemporaryFolder()
    private val datei: File get() = File(ordner.root, "lautstaerke-vorher.txt")

    @Test fun oeffnenUndSchliessen() {
        val m = LautstaerkeMerker(datei)
        m.merken("BLUETOOTH", 4, 15); m.merken("BLUETOOTH", 15, 15)
        assertEquals(4, m.zurueck("BLUETOOTH", 15, 15))
        assertFalse(datei.exists())
    }

    @Test fun danachGehoertDieLautstaerkeJan() {
        val m = LautstaerkeMerker(datei)
        m.merken("BLUETOOTH", 4, 15); m.zurueck("BLUETOOTH", 15, 15)
        assertNull(m.zurueck("BLUETOOTH", 9, 15))
        assertNull(m.zurueck("BLUETOOTH", 15, 15))
    }

    @Test fun leiserTasteWaehrendDesHaltensAendertNichts() {
        val m = LautstaerkeMerker(datei)
        m.merken("LAUTSPRECHER", 6, 15); m.merken("LAUTSPRECHER", 14, 15)
        assertEquals(6, m.zurueck("LAUTSPRECHER", 15, 15))
    }

    @Test fun ueberstehtHartesEnde() {
        LautstaerkeMerker(datei).merken("BLUETOOTH", 4, 15)
        val neu = LautstaerkeMerker(datei)
        neu.merken("BLUETOOTH", 15, 15)
        assertEquals(4, neu.zurueck("BLUETOOTH", 15, 15))
    }

    @Test fun hartesEndeOhneNeuesOeffnen() {
        LautstaerkeMerker(datei).merken("BLUETOOTH", 4, 15)
        assertEquals(4, LautstaerkeMerker(datei).zurueck("BLUETOOTH", 15, 15))
    }

    @Test fun nachHartemEndeSelbstVerstelltBleibt() {
        LautstaerkeMerker(datei).merken("BLUETOOTH", 4, 15)
        val neu = LautstaerkeMerker(datei)
        assertNull(neu.zurueck("BLUETOOTH", 8, 15))
        LautstaerkeMerker(datei).merken("BLUETOOTH", 4, 15)
        val drei = LautstaerkeMerker(datei)
        drei.merken("BLUETOOTH", 8, 15)
        assertEquals(8, drei.zurueck("BLUETOOTH", 15, 15))
    }

    @Test fun jederAusgangHatSeineStufe() {
        val m = LautstaerkeMerker(datei)
        m.merken("LAUTSPRECHER", 12, 15); m.merken("BLUETOOTH", 2, 15)
        assertEquals(2, m.zurueck("BLUETOOTH", 15, 15))
        // Kopfhörer ab: Der Lautsprecher steht noch auf unserem voll und geht jetzt auch zurück.
        assertEquals(12, m.zurueck("LAUTSPRECHER", 15, 15))
        assertFalse(datei.exists())
    }

    @Test fun gemerktesVollWirdDurchEchteStufeErsetzt() {
        val m = LautstaerkeMerker(datei)
        m.merken("BLUETOOTH", 15, 15); m.merken("BLUETOOTH", 3, 15)
        assertEquals(3, m.zurueck("BLUETOOTH", 15, 15))
    }

    @Test fun kaputteDateiSchadetNicht() {
        assertEquals(mapOf("USB" to 7), LautstaerkeMerker.lesen("USB=7\nBLUETOOTH=\n=3\nquatsch\nUSB2=-1"))
        assertEquals(emptyMap<String, Int>(), LautstaerkeMerker.lesen(""))
    }

    @Test fun wannGehaltenWird() {
        assertTrue(LautstaerkeMerker.halten(sichtbar = true, spielt = false, showLaeuft = false, verlassen = false))
        assertTrue(LautstaerkeMerker.halten(sichtbar = false, spielt = true, showLaeuft = true, verlassen = true))
        assertTrue("Set-Pause, Bildschirm gesperrt", LautstaerkeMerker.halten(sichtbar = false, spielt = false, showLaeuft = true, verlassen = false))
        assertFalse("Home nach dem Song", LautstaerkeMerker.halten(sichtbar = false, spielt = false, showLaeuft = true, verlassen = true))
        assertFalse(LautstaerkeMerker.halten(sichtbar = false, spielt = false, showLaeuft = false, verlassen = false))
    }
}
