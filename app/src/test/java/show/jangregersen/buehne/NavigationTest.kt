package show.jangregersen.buehne

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import show.jangregersen.buehne.daten.Bestand
import show.jangregersen.buehne.daten.Eintrag
import show.jangregersen.buehne.daten.Gig
import show.jangregersen.buehne.daten.SetListe
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.spiel.Buehne.Wahl
import show.jangregersen.buehne.spiel.Buehne.Zustand
import show.jangregersen.buehne.ui.Druck
import show.jangregersen.buehne.ui.HauptZustand
import show.jangregersen.buehne.ui.druck
import show.jangregersen.buehne.ui.gigsSortiert
import show.jangregersen.buehne.ui.setStand

/** Die Zurück-Taste, was auf dem Hauptbildschirm steht und die Reihenfolge in der Übersicht (2.1.2027). */
class NavigationTest {
    private val janein = listOf(false, true)
    private fun song(id: Long, text: String = "") = Song(id, "S$id", pfad = "p$id", dauerMs = 180_000, lyrics = text)
    private val welt = Bestand(
        (1L..6L).map { song(it) },
        listOf(
            Gig(50, "Heute", 100, listOf(SetListe(100, "Set 1", listOf(Eintrag(1), Eintrag(2))), SetListe(101, "Set 2", listOf(Eintrag(3), Eintrag(4))))),
            Gig(51, "Morgen", 101, listOf(SetListe(102, "Set 1", listOf(Eintrag(5)))))
        ), 200)

    @After fun aufraeumen() { HauptZustand.zumAnfang(); HauptZustand.folgeZeigen = false }

    // ── Zurück-Taste ──

    /** Jan: „wenn ich jetzt zum Anfang gehen will, dann muss ich ja mehrere Male klicken“. Nie mehr als einmal. */
    @Test fun einDruckFuehrtVonJederSeiteZurSetliste() {
        for (u in janein) for (a in janein) for (t in janein) for (x in janein)
            assertEquals(Druck.ZUM_ANFANG, druck(aufSetliste = false, uebersicht = u, archiv = a, tafel = t, text = x))
        for (t in janein) for (x in janein) assertEquals(Druck.ZUM_ANFANG, druck(aufSetliste = true, uebersicht = false, archiv = true, tafel = t, text = x))
    }

    @Test fun aufDerSetlisteWechseltSieZumTextOderZurUebersicht() {
        assertEquals(Druck.ZUM_TEXT, druck(aufSetliste = true, uebersicht = false, archiv = false, tafel = false, text = true))
        assertEquals(Druck.UEBERSICHT_AUF, druck(aufSetliste = true, uebersicht = false, archiv = false, tafel = false, text = false))
        // Die große Tafel nach einem Songende liegt über der Liste: Erst geht sie zu.
        for (x in janein) assertEquals(Druck.TAFEL_ZU, druck(aufSetliste = true, uebersicht = false, archiv = false, tafel = true, text = x))
    }

    /** Aus der Übersicht kommt sie immer dorthin zurück, wo Jan war. */
    @Test fun inDerUebersichtSchliesstSieNurDieUebersicht() {
        for (a in janein) for (t in janein) for (x in janein) assertEquals(Druck.UEBERSICHT_ZU, druck(aufSetliste = true, uebersicht = true, archiv = a, tafel = t, text = x))
    }

    // ── Was auf dem Hauptbildschirm steht ──

    private fun ansicht(z: Zustand, angespielt: Boolean = z.spielt) = HauptZustand.ansicht(welt, z, angespielt)

    @Test fun ohneSetUndOhneSongStehtDasArchivDa() {
        val a = ansicht(Zustand())
        assertTrue(a.archiv); assertTrue(a.nurArchiv); assertNull(a.set); assertNull(a.tafel)
        // Kaum ist ein Set gewählt, steht seine Liste da, auch ohne dass jemand das Archiv zumacht.
        val b = ansicht(Zustand(songId = 1, setId = 100))
        assertFalse(b.archiv); assertEquals(100L, b.set?.id)
    }

    @Test fun archivBleibtOffenBisJanGeht() {
        HauptZustand.zumArchiv()
        val a = ansicht(Zustand(songId = 1, setId = 100))
        assertTrue(a.archiv); assertFalse(a.nurArchiv); assertEquals(100L, a.set?.id)
        HauptZustand.zumAnfang()
        assertFalse(ansicht(Zustand(songId = 1, setId = 100)).archiv)
    }

    /** Ein anderes Set, während ein Song läuft: zu sehen ist es gleich, dran ist es erst danach. */
    @Test fun gewaehltesSetStehtSchonDa() {
        val z = Zustand(songId = 1, setId = 100, spielt = true, setDanach = 102)
        HauptZustand.folgeZeigen = true
        val a = ansicht(z); assertTrue(a.vorschau); assertEquals(102L, a.set?.id)
        HauptZustand.folgeZeigen = false
        assertEquals(100L, ansicht(z).set?.id)
        // Gibt es das gewählte nicht mehr, ist es auch keine Vorschau.
        HauptZustand.folgeZeigen = true
        assertFalse(ansicht(z.copy(setDanach = 999)).vorschau)
    }

    /** Die große Tafel kommt im Set nur nach einem Songende, nie beim Wählen. */
    @Test fun tafelNurNachEinemSongende() {
        assertNull(ansicht(Zustand(songId = 2, setId = 100)).tafel)
        val zuEnde = Zustand(songId = 2, setId = 100, nachSong = 1, nachSet = 100, vonSelbst = true, endeNr = 7)
        assertEquals(2L, ansicht(zuEnde).tafel?.id); assertEquals(100L, ansicht(zuEnde).tafelSet?.id)
        assertNull(ansicht(zuEnde.copy(vonSelbst = false)).tafel)
        assertNull(ansicht(zuEnde.copy(spielt = true)).tafel)
    }

    /** Jan: „einfach nach Lust und Laune zu spielen“. Der gewählte Song liegt groß da, und kaum läuft er, steht das Archiv für den nächsten da. */
    @Test fun freiSpielenOhneUmweg() {
        val bereit = ansicht(Zustand(songId = 5))
        assertEquals(5L, bereit.tafel?.id); assertNull(bereit.tafelSet); assertFalse(bereit.archiv)
        for (z in listOf(Zustand(songId = 5, spielt = true), Zustand(songId = 5))) {
            val a = ansicht(z, angespielt = true)
            assertTrue(a.archiv); assertTrue(a.nurArchiv); assertNull(a.tafel)
        }
        // Ausklingen: Der schon gewählte Song steht da, nicht der alte.
        assertEquals(6L, ansicht(Zustand(songId = 5, klingtAus = true, danach = Wahl(null, 6))).tafel?.id)
    }

    // ── Übersicht ──

    @Test fun derGigDenJanBrauchtStehtOben() {
        val gigs = listOf(
            Gig(1, "Alt", 90), Gig(2, "Ganz alt", 50), Gig(3, "Probe", 0), Gig(4, "Übermorgen", 102), Gig(5, "Heute", 100), Gig(6, "Ander Probe", 0), Gig(7, "Morgen", 101)
        )
        assertEquals(listOf("Heute", "Morgen", "Übermorgen", "Ander Probe", "Probe", "Alt", "Ganz alt"), gigsSortiert(gigs, null, 100).map { it.name })
        // Wird gerade aus einem alten gespielt, steht der oben. Verloren geht keiner.
        assertEquals(listOf("Ganz alt", "Heute", "Morgen", "Übermorgen", "Ander Probe", "Probe", "Alt"), gigsSortiert(gigs, 2, 100).map { it.name })
        assertEquals(gigs.map { it.id }.toSet(), gigsSortiert(gigs, 2, 100).map { it.id }.toSet())
    }

    @Test fun setSagtWieWeitEsIst() {
        assertEquals("leer", setStand(SetListe(1, "Set 1"), welt))
        assertEquals("1 / 2", setStand(SetListe(1, "Set 1", listOf(Eintrag(1, gespielt = true), Eintrag(2))), welt))
        assertEquals("6 min", setStand(SetListe(1, "Set 1", listOf(Eintrag(1), Eintrag(2))), welt))
    }
}
