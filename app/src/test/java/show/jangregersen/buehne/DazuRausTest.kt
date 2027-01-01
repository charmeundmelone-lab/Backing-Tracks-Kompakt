package show.jangregersen.buehne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import show.jangregersen.buehne.daten.Bestand
import show.jangregersen.buehne.daten.Eintrag
import show.jangregersen.buehne.daten.Gig
import show.jangregersen.buehne.daten.GigAbgleich
import show.jangregersen.buehne.daten.Raus
import show.jangregersen.buehne.daten.SetListe
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.Zeile
import show.jangregersen.buehne.daten.ausSetNehmen
import show.jangregersen.buehne.daten.dazu
import show.jangregersen.buehne.daten.einfuegenNach
import show.jangregersen.buehne.daten.eintragAendern
import show.jangregersen.buehne.daten.hakenWeg
import show.jangregersen.buehne.daten.kommtNach
import show.jangregersen.buehne.daten.minutenRuhe
import show.jangregersen.buehne.daten.rausMerken
import show.jangregersen.buehne.daten.verschieben
import show.jangregersen.buehne.daten.wiederRein
import show.jangregersen.buehne.daten.zeilen
import show.jangregersen.buehne.spiel.Buehne.Wahl
import show.jangregersen.buehne.spiel.Buehne.Zustand
import show.jangregersen.buehne.spiel.folge
import java.time.LocalDateTime

/** 1.1.2027, nach Silvester (Jan: „songs müssen während des spielens leicht hinzugefügt werden können und entfernt genauso einfach“). */
class DazuRausTest {
    /** Set 1 (Nr. 100): 1 und 2 gespielt, 3, 4, 5 offen. Set 2 (Nr. 101): 6, 7. Nur im Archiv: 8, 9, 10. */
    private val b = Bestand(
        (1L..10L).map { Song(it, "S$it", pfad = "p$it") },
        listOf(Gig(50, "Silvester", 0, listOf(
            SetListe(100, "Set 1", listOf(Eintrag(1, true), Eintrag(2, true), Eintrag(3), Eintrag(4), Eintrag(5))),
            SetListe(101, "Set 2", listOf(Eintrag(6), Eintrag(7)))
        ))), 200)

    private fun ids(x: Bestand, setId: Long = 100) = x.set(setId)!!.eintraege.map { it.songId }
    private fun gespielt(x: Bestand, songId: Long) = x.eintragAendern(100, songId) { it.copy(gespielt = true) }
    private fun nummern(z: List<Zeile>) = z.map { it.songId }

    // ── „+“ ──────────────────────────────────────────────────────────────────

    @Test fun dazuStehtGleichNachDemLaufenden() {
        // Song 3 läuft: 8 kommt direkt danach, auch in der Rechnung „was kommt als Nächstes“.
        val n = b.dazu(100, 8, 3)
        assertEquals(listOf(1L, 2L, 3L, 8L, 4L, 5L), ids(n))
        assertEquals(8L, n.kommtNach(100, 3, null)?.id)
        // Springt Jan vor und spielt gerade 5: Auch dann steht er vor allem, was noch offen ist.
        assertEquals(listOf(1L, 2L, 8L, 3L, 4L, 5L), ids(b.dazu(100, 8, 5)))
        // Nichts läuft und nichts liegt bereit: ebenso vor dem ersten offenen.
        assertEquals(listOf(1L, 2L, 8L, 3L, 4L, 5L), ids(b.dazu(100, 8, null)))
    }

    @Test fun mehrereDazuBleibenInJansReihenfolge() {
        var n = b.dazu(100, 8, 3)
        n = n.dazu(100, 9, 3, listOf(8))
        n = n.dazu(100, 10, 3, listOf(8, 9))
        assertEquals(listOf(1L, 2L, 3L, 8L, 9L, 10L, 4L, 5L), ids(n))
        // Ist 8 inzwischen dran (und 3 gespielt), stellt sich ein weiterer hinter 9.
        n = gespielt(b.dazu(100, 8, 3).dazu(100, 9, 3, listOf(8)), 3)
        assertEquals(listOf(1L, 2L, 3L, 8L, 9L, 10L, 4L, 5L), ids(n.dazu(100, 10, 8, listOf(8, 9))))
    }

    @Test fun dazuAnsEndeWennNichtsMehrOffenIst() {
        val fertig = listOf(3L, 4L, 5L).fold(b) { x, id -> gespielt(x, id) }
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 8L), ids(fertig.dazu(100, 8, 5)))
        // Der letzte läuft noch und hat noch keinen Haken.
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 8L), ids(gespielt(gespielt(b, 3), 4).dazu(100, 8, 5)))
    }

    @Test fun dazuVerschiebtNichtsUndVerdoppeltNichts() {
        assertSame(b, b.dazu(100, 4, 3))   // steht schon im Set
        assertSame(b, b.dazu(100, 6, 3))   // steht in Set 2, zieht nicht um
        // Wurde ein dazugeholter Song inzwischen verschoben, zählt er trotzdem nur als „schon dazu“: 9 kommt vor 3.
        val n = b.dazu(100, 8, null).verschieben(100, 8, null)
        assertEquals(listOf(1L, 2L, 9L, 3L, 4L, 5L, 8L), ids(n.dazu(100, 9, null, listOf(8))))
    }

    @Test fun gespielterArchivSongStehtDanachImSet() {
        // 8 lief nach 2 und bleibt dort stehen.
        assertEquals(listOf(1L, 2L, 8L, 3L, 4L, 5L), ids(b.einfuegenNach(100, 8, 2)))
        // Lief davor ein Song, den es im Set nicht gibt (oder keiner): vor den ersten offenen.
        assertEquals(listOf(1L, 2L, 8L, 3L, 4L, 5L), ids(b.einfuegenNach(100, 8, 99)))
        assertEquals(listOf(1L, 2L, 8L, 3L, 4L, 5L), ids(b.einfuegenNach(100, 8, null)))
        assertSame(b, b.einfuegenNach(100, 7, 2))
    }

    // ── „−“ ──────────────────────────────────────────────────────────────────

    /** Nimmt [songId] heraus wie die App: erst merken, wo er zu sehen war, dann aus dem Set. */
    private fun raus(x: Bestand, songId: Long, bisher: List<Raus>, aktuell: Long? = null, danach: Long? = null, zuletzt: Long? = null): Pair<Bestand, List<Raus>> {
        val r = x.set(100)!!.zeilen(aktuell, danach, zuletzt, bisher).rausMerken(100, songId)
        return x.ausSetNehmen(100, songId) to bisher + r
    }

    @Test fun herausgenommenerBleibtDurchgestrichenStehen() {
        val (n, r) = raus(b, 4, emptyList(), aktuell = 3)
        assertEquals(listOf(1L, 2L, 3L, 5L), ids(n))
        assertEquals(5L, n.kommtNach(100, 3, null)?.id)
        val z = n.set(100)!!.zeilen(3, null, null, r)
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), nummern(z))
        assertEquals(listOf(4L), z.filter { it.raus }.map { it.songId })
        // Zurückgeholt: alles wie vorher.
        assertEquals(ids(b), ids(n.wiederRein(100, 4, r)))
        // Nach dem nächsten Songstart merkt sich niemand mehr etwas: Er ist weg.
        assertEquals(listOf(1L, 2L, 3L, 5L), nummern(n.set(100)!!.zeilen(5, null, 3, emptyList())))
    }

    @Test fun mehrereHintereinanderRausUndInAndererReihenfolgeZurueck() {
        var x = b; var r = emptyList<Raus>()
        for (id in listOf(4L, 5L, 3L)) { val (n, s) = raus(x, id, r); x = n; r = s }
        assertEquals(listOf(1L, 2L), ids(x))
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), nummern(x.set(100)!!.zeilen(null, null, null, r)))
        // 5 zuerst zurück, dann 3, dann 4: Jeder findet seinen alten Platz.
        x = x.wiederRein(100, 5, r); r = r.filterNot { it.eintrag.songId == 5L }
        assertEquals(listOf(1L, 2L, 5L), ids(x))
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), nummern(x.set(100)!!.zeilen(null, null, null, r)))
        x = x.wiederRein(100, 3, r); r = r.filterNot { it.eintrag.songId == 3L }
        x = x.wiederRein(100, 4, r)
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), ids(x))
    }

    @Test fun derErsteUndEinGespielterKommenMitHakenZurueck() {
        val (n, r) = raus(b, 1, emptyList())
        assertNull(r.single().nachId)
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), nummern(n.set(100)!!.zeilen(null, null, null, r)))
        val z = n.wiederRein(100, 1, r)
        assertEquals(ids(b), ids(z))
        assertTrue(z.set(100)!!.eintraege[0].gespielt)
    }

    @Test fun gastAusDemArchivKannRausUndZurueck() {
        // 8 kommt aus dem Archiv und läuft nach 2, Jan nimmt ihn heraus, während er läuft.
        val z = b.set(100)!!.zeilen(8, null, 2, emptyList())
        assertEquals(listOf(1L, 2L, 8L, 3L, 4L, 5L), nummern(z))
        assertTrue(z[2].gast)
        val r = listOf(z.rausMerken(100, 8))
        val danach = b.set(100)!!.zeilen(8, null, 2, r)
        assertEquals(nummern(z), nummern(danach))
        assertTrue(danach[2].raus)
        assertEquals(listOf(1L, 2L, 8L, 3L, 4L, 5L), ids(b.wiederRein(100, 8, r)))
    }

    /** Die Zeile rückt nicht, wenn aus dem Gast ein Song des Sets wird: Er steht vorher und nachher an derselben Stelle. */
    @Test fun gastStehtDortWoErDanachImSetSteht() {
        val davor = nummern(b.set(100)!!.zeilen(8, null, 2, emptyList()))
        assertEquals(davor, ids(b.einfuegenNach(100, 8, 2)))
        // Gewählt, während 3 läuft: gleich darunter.
        val gewaehlt = b.set(100)!!.zeilen(3, 8, 2, emptyList())
        assertEquals(listOf(1L, 2L, 3L, 8L, 4L, 5L), nummern(gewaehlt))
        assertEquals(nummern(gewaehlt), ids(gespielt(b, 3).einfuegenNach(100, 8, 3)))
        // Ein Song, der im Set steht, wird beim Wählen nie zum Gast und bleibt an seinem Platz.
        assertFalse(b.set(100)!!.zeilen(3, 5, 2, emptyList()).any { it.gast })
    }

    /** Landslide: Nimmt Jan den Song heraus, der gerade dran ist oder als Nächstes kommt, kommt er nicht wieder. */
    @Test fun herausgenommenerKommtNichtWieder() {
        val ohne4 = b.ausSetNehmen(100, 4)
        assertEquals(5L, folge(ohne4, Zustand(songId = 3, setId = 100, spielt = true)).song?.id)
        // Auch wenn er gerade läuft: danach der nächste offene, nie er selbst.
        val ohne3 = b.ausSetNehmen(100, 3)
        assertEquals(4L, folge(ohne3, Zustand(songId = 3, setId = 100, spielt = true, raus = listOf(Raus(100, Eintrag(3), 2)))).song?.id)
        // Der letzte offene ist raus: Das Set ist zu Ende, der Gig geht im nächsten weiter.
        val ohneAlle = listOf(4L, 5L).fold(b) { x, id -> x.ausSetNehmen(100, id) }
        assertNull(ohneAlle.kommtNach(100, 3, null))
    }

    @Test fun zustandKenntGewaehltUndRaus() {
        assertTrue(Zustand(songId = 3, setId = 100, danach = Wahl(100, 5)).gewaehlt)
        assertFalse(Zustand(songId = 3, setId = 100).gewaehlt)
        val z = Zustand(songId = 3, setId = 100, raus = listOf(Raus(100, Eintrag(4), 3)))
        assertTrue(z.istRaus(4)); assertFalse(z.istRaus(3)); assertFalse(z.istRaus(null))
    }

    // ── Haken, Soundcheck, Abgleich mit dem Laptop ───────────────────────────

    @Test fun nachDemSoundcheckNurDieAngespieltenOffen() {
        val n = b.hakenWeg(50, setOf(2L, 9L))
        assertEquals(listOf(true, false, false, false, false), n.set(100)!!.eintraege.map { it.gespielt })
        assertEquals(0, b.hakenWeg(50).set(100)!!.eintraege.count { it.gespielt })
    }

    @Test fun ruheSeitDemLetztenSong() {
        val jetzt = LocalDateTime.of(2026, 12, 31, 23, 28)
        val zeilen = listOf("2026-12-31 20:09:11 | Silvester | Set 1 | A | Start", "2026-12-31 21:52:30 | Silvester | Set 1 | B | gestoppt nach 0:26", "kaputte Zeile")
        assertEquals(95L, minutenRuhe(zeilen, jetzt))
        assertNull(minutenRuhe(emptyList(), jetzt))
        assertNull(minutenRuhe(listOf("kaputt"), jetzt))
        // Über Mitternacht.
        assertEquals(20L, minutenRuhe(listOf("2026-12-31 23:55:00 | S | 1 | B | zu Ende"), LocalDateTime.of(2027, 1, 1, 0, 15)))
    }

    /** Live dazugeholt oder herausgenommen zählt als Änderung am Mudita: Die Werkstatt überschreibt es nicht. Haken zählen nicht. */
    @Test fun werkstattSchuetztWasLiveGeaendertWurde() {
        val gig = b.gig(50)!!
        assertTrue(GigAbgleich.abdruck(gig) != GigAbgleich.abdruck(b.dazu(100, 8, 3).gig(50)!!))
        assertTrue(GigAbgleich.abdruck(gig) != GigAbgleich.abdruck(b.ausSetNehmen(100, 4).gig(50)!!))
        assertEquals(GigAbgleich.abdruck(gig), GigAbgleich.abdruck(gespielt(b, 3).gig(50)!!))
    }
}
