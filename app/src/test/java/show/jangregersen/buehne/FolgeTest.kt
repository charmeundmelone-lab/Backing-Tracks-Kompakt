package show.jangregersen.buehne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import show.jangregersen.buehne.daten.Bestand
import show.jangregersen.buehne.daten.Eintrag
import show.jangregersen.buehne.daten.Gig
import show.jangregersen.buehne.daten.KEINE_PAUSE
import show.jangregersen.buehne.daten.PAUSE_STOPP
import show.jangregersen.buehne.daten.SetListe
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.folgeSet
import show.jangregersen.buehne.daten.kommtNach
import show.jangregersen.buehne.daten.mitPausenMs
import show.jangregersen.buehne.spiel.Buehne.Wahl
import show.jangregersen.buehne.spiel.Buehne.Zustand
import show.jangregersen.buehne.spiel.OHNE_SET
import show.jangregersen.buehne.spiel.folge
import show.jangregersen.buehne.spiel.kapoSchritt
import show.jangregersen.buehne.ui.ArchivPosten
import show.jangregersen.buehne.ui.FeldOrt
import show.jangregersen.buehne.ui.feldTreffer
import show.jangregersen.buehne.ui.archivPosten
import show.jangregersen.buehne.ui.buchstabenZiele
import show.jangregersen.buehne.ui.kapoTonartText

/** 30.12.: Was kommt als Nächstes, wie lang ist das Set, was muss Jan am Kapo tun. */
class FolgeTest {
    private fun song(id: Long, titel: String = "S$id", kapo: Int = 0, ton: String = "", min: Int = 3, pause: Int = 30) =
        Song(id, titel, pfad = "p$id", kapo = kapo, tonart = ton, dauerMs = min * 60_000L, pauseSek = pause)

    /** Gig mit Set 100 (Songs 1–3), 101 (leer), 102 (durchgespielt: 4), 103 (5, 6). Song 7 steht nur im Archiv. */
    private fun welt(autoErstes: Boolean = true) = Bestand(
        (1L..7L).map { song(it) },
        listOf(Gig(50, "Gig", 0, listOf(
            SetListe(100, "Set 1", listOf(Eintrag(1), Eintrag(2), Eintrag(3)), automatik = autoErstes),
            SetListe(101, "Leer", emptyList()),
            SetListe(102, "Fertig", listOf(Eintrag(4, gespielt = true))),
            SetListe(103, "Set 4", listOf(Eintrag(5), Eintrag(6)))
        ))), 200)

    @Test fun kommtNachNimmtSchildDannPlan() {
        val b = welt()
        assertEquals(2L, b.kommtNach(100, 1, null)?.id)
        assertEquals(3L, b.kommtNach(100, 1, 3)?.id)
        // Spontan-Song aus dem Archiv, steht nicht im Set.
        assertEquals(7L, b.kommtNach(100, 1, 7)?.id)
        // Schild auf einem gelöschten Song: weiter mit dem Plan, nicht hängen.
        assertEquals(2L, b.kommtNach(100, 1, 999)?.id)
        // Gelöschtes Set: nichts.
        assertNull(b.kommtNach(999, 1, null))
    }

    @Test fun kommtNachUeberspringtGeloeschteSongs() {
        val b = welt().let { it.copy(songs = it.songs.filter { s -> s.id != 2L }) }
        assertEquals(3L, b.kommtNach(100, 1, null)?.id)
    }

    @Test fun folgeSetUeberspringtLeereUndGespielte() {
        val b = welt()
        assertEquals(103L, b.folgeSet(100)?.id)
        assertNull(b.folgeSet(103))
        assertNull(b.folgeSet(999))
    }

    @Test fun folgeImSet() {
        val b = welt()
        folge(b, Zustand(songId = 1, setId = 100, spielt = true)).let {
            assertEquals(2L, it.song?.id); assertTrue(it.weiter); assertFalse(it.ohneSet); assertNull(it.folgeSet)
        }
        folge(b, Zustand(songId = 1, setId = 100, spielt = true, danach = Wahl(100, 7))).let { assertEquals(7L, it.song?.id) }
        // Set mit „Hält an“: Song steht fest, startet aber nicht von selbst.
        folge(welt(autoErstes = false), Zustand(songId = 1, setId = 100, spielt = true)).let { assertEquals(2L, it.song?.id); assertFalse(it.weiter) }
    }

    @Test fun folgeMitGewaehltemSetUndOhneSet() {
        val b = welt()
        folge(b, Zustand(songId = 1, setId = 100, setDanach = 103)).let { assertEquals(5L, it.song?.id); assertEquals(103L, it.folgeSet?.id); assertFalse(it.weiter) }
        folge(b, Zustand(songId = 1, setId = 100, setDanach = 103, danach = Wahl(103, 6))).let { assertEquals(6L, it.song?.id) }
        // Ein Schild für das alte Set gilt im neuen nicht.
        folge(b, Zustand(songId = 1, setId = 100, setDanach = 103, danach = Wahl(100, 3))).let { assertEquals(5L, it.song?.id) }
        folge(b, Zustand(songId = 1, setId = 100, setDanach = OHNE_SET)).let { assertNull(it.song); assertTrue(it.ohneSet) }
        folge(b, Zustand(songId = 7, danach = Wahl(null, 2))).let { assertEquals(2L, it.song?.id); assertTrue(it.ohneSet); assertFalse(it.weiter) }
    }

    @Test fun nachDemLetztenSongKommtDasNaechsteSet() {
        val letzter = Zustand(songId = 3, setId = 100, spielt = true)
        val b = welt().let { it.copy(gigs = it.gigs.map { g -> g.copy(autoWeiter = true, sets = g.sets.map { s -> if (s.id == 100L) s.copy(eintraege = listOf(Eintrag(1, true), Eintrag(2, true), Eintrag(3))) else s }) }) }
        folge(b, letzter).let { assertEquals(5L, it.song?.id); assertEquals(103L, it.folgeSet?.id); assertFalse(it.weiter); assertFalse(it.ohneSet) }
        // Geht der Gig nicht von selbst weiter, ist Schluss.
        folge(b.copy(gigs = b.gigs.map { it.copy(autoWeiter = false) }), letzter).let { assertNull(it.song); assertNull(it.folgeSet) }
    }

    @Test fun folgeVomFreienSongInsSet() {
        folge(welt(), Zustand(songId = 7, spielt = true, setDanach = 100, danach = Wahl(100, 3))).let {
            assertEquals(3L, it.song?.id); assertEquals(100L, it.folgeSet?.id); assertFalse(it.ohneSet)
        }
        folge(welt(), Zustand(songId = 7, spielt = true, setDanach = 103)).let { assertEquals(5L, it.song?.id) }
    }

    @Test fun setLaengeMitPausen() {
        val b = welt()
        // 3 × 3 min + 2 Pausen à 30 s; nach dem letzten Song keine Pause.
        assertEquals(9 * 60_000L + 60_000L, b.gigs[0].sets[0].mitPausenMs(b))
        assertEquals(0L, b.gigs[0].sets[1].mitPausenMs(b))
        // Set hält an: Pausen zählen nicht.
        val aus = welt(autoErstes = false)
        assertEquals(9 * 60_000L, aus.gigs[0].sets[0].mitPausenMs(aus))
    }

    @Test fun setLaengeStoppKeinePauseUndAnsage() {
        val songs = listOf(song(1, pause = PAUSE_STOPP), song(2, pause = KEINE_PAUSE), song(3, pause = 60), song(4).copy(ansageVorher = "a.m4a", ansageVorherMs = 12_000))
        val set = SetListe(100, "Set", (1L..4L).map { Eintrag(it) })
        val b = Bestand(songs, listOf(Gig(50, "Gig", 0, listOf(set))), 200)
        // Nach 1 hält er an (0), nach 2 keine Pause (0), nach 3 läuft die Ansage statt der Pause (12 s).
        assertEquals(12 * 60_000L + 12_000L, set.mitPausenMs(b))
    }

    @Test fun kapoSchritte() {
        val ohne = song(1, kapo = 0); val zwei = song(2, kapo = 2); val fuenf = song(3, kapo = 5)
        assertNull(kapoSchritt(null, zwei))
        kapoSchritt(zwei, zwei)!!.let { assertFalse(it.wechsel); assertEquals("bleibt so", it.text) }
        kapoSchritt(ohne, zwei)!!.let { assertTrue(it.wechsel); assertEquals("aufsetzen", it.text) }
        kapoSchritt(zwei, ohne)!!.let { assertTrue(it.wechsel); assertEquals("abnehmen, war 2", it.text) }
        kapoSchritt(zwei, fuenf)!!.let { assertTrue(it.wechsel); assertEquals("umsetzen, war 2", it.text) }
    }

    @Test fun kapoSchild() {
        assertEquals("KAPO 2 · D", kapoTonartText(song(1, kapo = 2, ton = "D")))
        assertEquals("OHNE KAPO · F#m", kapoTonartText(song(1, ton = "F#m")))
        assertEquals("KAPO 5", kapoTonartText(song(1, kapo = 5)))
    }

    @Test fun fingerTrifftDasNaechsteFeld() {
        // Zwei Felder nebeneinander (0–70 und 78–148), das dritte darunter.
        val orte = listOf(FeldOrt(0f, 0f, 70f, 66f), FeldOrt(78f, 0f, 148f, 66f), FeldOrt(0f, 74f, 70f, 140f))
        assertEquals(0, feldTreffer(1f, 1f, orte, 18f))       // runde Ecke
        assertEquals(0, feldTreffer(73f, 30f, orte, 18f))     // Lücke, näher am ersten
        assertEquals(1, feldTreffer(76f, 30f, orte, 18f))     // Lücke, näher am zweiten
        assertEquals(2, feldTreffer(30f, 72f, orte, 18f))
        assertNull(feldTreffer(120f, 110f, orte, 18f))        // mitten auf einem blassen Buchstaben
    }

    @Test fun buchstabenFuehrenZumErstenOffenen() {
        val offen = listOf(song(1, "99 Luftballons"), song(2, "Alte Schuhe"), song(3, "Am Ende"), song(4, "Übermorgen"))
        val gespielt = listOf(song(5, "Abend"), song(6, "Zug"))
        val posten = archivPosten(offen, gespielt)
        assertTrue(posten[4] is ArchivPosten.Trenner)
        val z = buchstabenZiele(posten)
        assertEquals(0 to false, z['#'])
        assertEquals(1 to false, z['A'])      // nicht der gespielte „Abend“
        assertEquals(3 to false, z['U'])      // Ü zählt als U
        assertEquals(6 to true, z['Z'])       // nur gespielt: führt zu „Heute gespielt“
        assertNull(z['B'])
    }
}
