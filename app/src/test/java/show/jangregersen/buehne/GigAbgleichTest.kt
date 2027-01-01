package show.jangregersen.buehne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import show.jangregersen.buehne.daten.Bestand
import show.jangregersen.buehne.daten.Ende
import show.jangregersen.buehne.daten.Eintrag
import show.jangregersen.buehne.daten.Gig
import show.jangregersen.buehne.daten.GigAbgleich
import show.jangregersen.buehne.daten.GigAbgleich.Aenderung
import show.jangregersen.buehne.daten.SetListe
import show.jangregersen.buehne.daten.Song

/** B11: Gigs vom Laptop, der Mudita wird geschützt. */
class GigAbgleichTest {
    private val songs = (1L..5L).map { Song(it, "S$it", pfad = "p$it") }
    private val gig = Gig(10, "Bar", 20000, listOf(SetListe(11, "Set 1", listOf(Eintrag(1, gespielt = true), Eintrag(2)))))
    private val mudita = Bestand(songs, listOf(gig), naechsteId = 20)
    private val G = GigAbgleich

    @Test fun gespieltZaehltNichtAlsAenderung() {
        val gespielt = gig.copy(sets = listOf(gig.sets[0].copy(eintraege = gig.sets[0].eintraege.map { it.copy(gespielt = true) })))
        assertEquals(G.abdruck(gig), G.abdruck(gespielt))
        assertTrue(G.abdruck(gig) != G.abdruck(gig.copy(name = "Bar 2")))
    }

    /** 5.12.: Der Schalter zählt als Änderung; der Abdruck einheitlicher Sets sieht aus wie vorher (pro Song „/2“). */
    @Test fun automatikImAbdruck() {
        val aus = gig.copy(sets = listOf(gig.sets[0].copy(automatik = false)))
        assertTrue(G.abdruck(gig) != G.abdruck(aus))
        assertEquals("Bar|20000|true|S11:Set 1,1/${Ende.WEITER},2/${Ende.WEITER}", G.abdruck(gig))
        assertEquals("Bar|20000|true|S11:Set 1,1/${Ende.ANHALTEN},2/${Ende.ANHALTEN}", G.abdruck(aus))
        val leer = gig.copy(sets = listOf(SetListe(11, "Set 1")))
        assertTrue(G.abdruck(leer) != G.abdruck(leer.copy(sets = listOf(SetListe(11, "Set 1", automatik = false)))))
    }

    @Test fun unveraenderterGigWirdErsetztHakenBleiben() {
        val laptop = gig.copy(name = "Bar Eriksson", sets = listOf(gig.sets[0].copy(eintraege = listOf(Eintrag(1), Eintrag(3), Eintrag(2)), automatik = false)))
        val r = G.uebernehmen(mudita, listOf(Aenderung(10, laptop, G.abdruck(gig))))
        val g = r.bestand.gig(10)!!
        assertEquals("Bar Eriksson", g.name)
        assertEquals(listOf(1L, 3L, 2L), g.sets[0].eintraege.map { it.songId })
        // Song 1 war am Mudita schon gespielt: der Haken bleibt.
        assertEquals(listOf(true, false, false), g.sets[0].eintraege.map { it.gespielt })
        // 5.12.: Der Schalter „Automatisch weiter“ kommt vom Laptop mit.
        assertEquals(false, g.sets[0].automatik)
        assertTrue(r.abgelehnt.isEmpty())
    }

    /** 1.1.2027: Am Laptop in ein anderes Set gezogen. Der Haken gehört zum Song, sonst käme er abends noch einmal. */
    @Test fun hakenZiehtMitInsAndereSet() {
        val zwei = gig.copy(sets = gig.sets + SetListe(12, "Set 2", listOf(Eintrag(3))))
        val laptop = zwei.copy(sets = listOf(SetListe(11, "Set 1", listOf(Eintrag(2))), SetListe(12, "Set 2", listOf(Eintrag(3), Eintrag(1)))))
        val neu = G.uebernehmen(mudita.copy(gigs = listOf(zwei)), listOf(Aenderung(10, laptop, G.abdruck(zwei)))).bestand.gig(10)!!
        assertEquals(listOf(Eintrag(2)), neu.sets[0].eintraege)
        assertEquals(listOf(Eintrag(3), Eintrag(1, gespielt = true)), neu.sets[1].eintraege)
    }

    @Test fun amMuditaGeaendertBleibtDerMuditaStand() {
        val amMudita = mudita.copy(gigs = listOf(gig.copy(name = "Bar (am Mudita umbenannt)")))
        val r = G.uebernehmen(amMudita, listOf(Aenderung(10, gig.copy(name = "Laptop"), G.abdruck(gig))))
        assertEquals("Bar (am Mudita umbenannt)", r.bestand.gig(10)!!.name)
        assertEquals(1, r.abgelehnt.size)
        assertTrue(r.abgelehnt[0].contains("am Mudita geändert"))
    }

    @Test fun neuerGigBekommtEchteNummern() {
        val neu = Gig(-1, "Hochzeit", 0, listOf(SetListe(-2, "Set 1", listOf(Eintrag(4), Eintrag(99), Eintrag(4)))))
        val r = G.uebernehmen(mudita, listOf(Aenderung(-1, neu, null)))
        val g = r.bestand.gigs.last()
        assertEquals("Hochzeit", g.name)
        assertTrue(g.id >= 20 && g.sets[0].id >= 20 && g.id != g.sets[0].id)
        // Unbekannter Song 99 und die Doppelung fallen weg.
        assertEquals(listOf(4L), g.sets[0].eintraege.map { it.songId })
        assertTrue(r.bestand.naechsteId > maxOf(g.id, g.sets[0].id))
    }

    /** 27.11. Joker: zählen als Änderung, alte Abdrücke ohne Joker bleiben gültig, Unbekannte fallen weg. */
    @Test fun jokerImAbgleich() {
        assertEquals(G.abdruck(gig), G.abdruck(gig.copy(joker = emptyList())))
        assertTrue(G.abdruck(gig) != G.abdruck(gig.copy(joker = listOf(3))))
        // Am Mudita Joker gesetzt: der Laptop (auf altem Stand) darf nicht überschreiben.
        val amMudita = mudita.copy(gigs = listOf(gig.copy(joker = listOf(3))))
        assertEquals(1, G.uebernehmen(amMudita, listOf(Aenderung(10, gig.copy(name = "Laptop"), G.abdruck(gig)))).abgelehnt.size)
        // Laptop bringt Joker mit, Song 99 gibt es am Mudita nicht.
        val r = G.uebernehmen(mudita, listOf(Aenderung(10, gig.copy(joker = listOf(4, 99, 4)), G.abdruck(gig))))
        assertEquals(listOf(4L), r.bestand.gig(10)!!.joker)
    }

    @Test fun loeschenNurWennUnveraendert() {
        val r = G.uebernehmen(mudita, listOf(Aenderung(10, null, G.abdruck(gig))))
        assertNull(r.bestand.gig(10))
        val amMudita = mudita.copy(gigs = listOf(gig.copy(datum = 1)))
        val r2 = G.uebernehmen(amMudita, listOf(Aenderung(10, null, G.abdruck(gig))))
        assertEquals(1L, r2.bestand.gig(10)!!.datum)
        assertEquals(1, r2.abgelehnt.size)
    }

}
