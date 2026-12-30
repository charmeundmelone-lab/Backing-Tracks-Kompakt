package show.jangregersen.buehne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import show.jangregersen.buehne.fuss.FussFunk
import show.jangregersen.buehne.fuss.Meldung
import show.jangregersen.buehne.fuss.MidiLeser
import show.jangregersen.buehne.fuss.Taste
import show.jangregersen.buehne.fuss.Tastenwahl
import show.jangregersen.buehne.fuss.tasteVonCode

class FussschalterTest {
    private fun paket(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }

    @Test fun programmwechsel() =
        assertEquals(listOf(Meldung(0xC0, 0, 2)), MidiLeser().lesen(paket(0x80, 0x80, 0xC0, 0x02)))

    @Test fun zweiMeldungenInEinemPaket() = assertEquals(
        listOf(Meldung(0xB0, 0, 1, 1), Meldung(0xB0, 0, 1, 0)),
        MidiLeser().lesen(paket(0xA5, 0x91, 0xB0, 0x01, 0x01, 0x91, 0xB0, 0x01, 0x00))
    )

    @Test fun laufenderStatusMitUndOhneZeitbyte() {
        assertEquals(listOf(Meldung(0xC0, 0, 1), Meldung(0xC0, 0, 2)), MidiLeser().lesen(paket(0x80, 0x80, 0xC0, 0x01, 0x81, 0x02)))
        assertEquals(listOf(Meldung(0xC0, 0, 1), Meldung(0xC0, 0, 2)), MidiLeser().lesen(paket(0x80, 0x80, 0xC0, 0x01, 0x02)))
    }

    @Test fun sysexUeberZweiPaketeWirdUebersprungen() {
        val l = MidiLeser()
        assertEquals(emptyList<Meldung>(), l.lesen(paket(0x80, 0x80, 0xF0, 0x01, 0x02)))
        assertEquals(listOf(Meldung(0xC0, 0, 3)), l.lesen(paket(0x80, 0x03, 0x04, 0x82, 0xF7, 0x82, 0xC0, 0x03)))
    }

    @Test fun kaputtePaketeGebenNichts() {
        val l = MidiLeser()
        for (p in listOf(paket(), paket(0x80), paket(0x80, 0x80), paket(0x80, 0x80, 0xC0), paket(0x80, 0x80, 0xB0, 0x01), paket(0x01, 0x02, 0x03)))
            assertEquals(emptyList<Meldung>(), l.lesen(p))
    }

    @Test fun jedeGruppeHatDieselbenTaster() {
        for (gruppe in 0..31) for (t in Taste.entries)
            assertEquals(t, Tastenwahl().taste(Meldung(Tastenwahl.PC, 0, gruppe * 4 + t.ordinal), 0))
    }

    @Test fun doppelteMeldungZaehltEinmal() {
        val w = Tastenwahl()
        assertEquals(Taste.B, w.taste(Meldung(Tastenwahl.CC, 0, 1, 1), 1_000))
        assertNull(w.taste(Meldung(Tastenwahl.CC, 0, 1, 0), 1_003))
        // Ein anderer Taster gleich danach geht sofort.
        assertEquals(Taste.C, w.taste(Meldung(Tastenwahl.CC, 0, 2, 1), 1_050))
        assertEquals(Taste.B, w.taste(Meldung(Tastenwahl.CC, 0, 1, 0), 1_300))
    }

    @Test fun loslassenZaehltNicht() {
        val w = Tastenwahl()
        assertEquals(Taste.A, w.taste(Meldung(Tastenwahl.NOTE_AN, 0, 60, 100), 0))
        assertNull(w.taste(Meldung(Tastenwahl.NOTE_AN, 0, 60, 0), 900))
        assertNull(w.taste(Meldung(0x80, 0, 60, 0), 900))
    }

    @Test fun tastenF1BisF4() {
        assertEquals(Taste.entries, listOf(131, 132, 133, 134).map { tasteVonCode(it) })
        // F5, Pfeil hoch, Lautstärke leiser: nicht vom Fußschalter.
        for (code in listOf(135, 19, 25)) assertNull(tasteVonCode(code))
    }

    @Test fun tasteUndMidiZusammenZaehlenEinmal() {
        val w = Tastenwahl()
        assertTrue(w.frei(Taste.A, 1_000))
        assertNull(w.taste(Meldung(Tastenwahl.PC, 0, 0), 1_010))
        assertTrue(w.frei(Taste.B, 1_020))
        assertTrue(w.frei(Taste.A, 1_250))
    }

    @Test fun nurDerChocolateWirdGenommen() {
        assertTrue(FussFunk.istFussschalter("FootCtrlPlus", false))
        assertTrue(FussFunk.istFussschalter("FootCtrl", true))
        assertFalse(FussFunk.istFussschalter("Digital Piano", true))
        assertFalse(FussFunk.istFussschalter(null, true))
    }
}
