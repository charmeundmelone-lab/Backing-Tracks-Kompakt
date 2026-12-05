package show.jangregersen.buehne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import show.jangregersen.buehne.audio.Import
import show.jangregersen.buehne.daten.Bestand
import show.jangregersen.buehne.daten.Eintrag
import show.jangregersen.buehne.daten.Gig
import show.jangregersen.buehne.daten.SetListe
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.alsNaechstes
import show.jangregersen.buehne.daten.naechsteStufe
import show.jangregersen.buehne.daten.KEINE_PAUSE
import show.jangregersen.buehne.daten.PAUSE_STOPP
import show.jangregersen.buehne.daten.automatikUmschalten
import show.jangregersen.buehne.daten.haeltAn
import show.jangregersen.buehne.daten.pauseStufe
import show.jangregersen.buehne.daten.weiterNach
import show.jangregersen.buehne.daten.pauseDanach
import show.jangregersen.buehne.daten.schonImGig
import show.jangregersen.buehne.daten.wiederholungsFrage
import show.jangregersen.buehne.daten.naechster
import show.jangregersen.buehne.daten.anfang
import show.jangregersen.buehne.daten.schieben
import show.jangregersen.buehne.daten.verschieben
import show.jangregersen.buehne.daten.eintragAendern
import show.jangregersen.buehne.daten.einplanen
import show.jangregersen.buehne.daten.jokerUmschalten
import show.jangregersen.buehne.daten.jokerSongs
import show.jangregersen.buehne.daten.kopie
import show.jangregersen.buehne.daten.nochNichtDran
import show.jangregersen.buehne.daten.ansEnde
import show.jangregersen.buehne.daten.wasKommt
import show.jangregersen.buehne.daten.testlauf
import show.jangregersen.buehne.lyrics.Abschnitte

class LogikTest {

    @Test fun dateinamen() {
        Import.nameLesen("Country Roads KeyA K0").let { assertEquals("Country Roads", it.titel); assertEquals("A", it.tonart); assertEquals(0, it.kapo) }
        Import.nameLesen("Get Lucky KeyBDorian K0").let { assertEquals("Get Lucky", it.titel); assertEquals("B dorisch", it.tonart) }
        Import.nameLesen("Shake it off KeyF#m K2").let { assertEquals("Shake it off", it.titel); assertEquals("F#m", it.tonart); assertEquals(2, it.kapo) }
        Import.nameLesen("Crazy KeyCm K3").let { assertEquals("Crazy", it.titel); assertEquals("Cm", it.tonart); assertEquals(3, it.kapo) }
        Import.nameLesen("Careless Whisper k0").let { assertEquals("Careless Whisper", it.titel); assertEquals("", it.tonart) }
        Import.nameLesen("Toto - Africa 92 bpm").let { assertEquals("Africa", it.titel); assertEquals("Toto", it.interpret); assertEquals(92, it.bpm) }
        Import.nameLesen("Dont look back in anger").let { assertEquals("Dont look back in anger", it.titel); assertEquals("", it.tonart) }
        Import.nameLesen("Grenade KeyBm K2").let { assertEquals("Bm", it.tonart) }
    }

    @Test fun abschnitteMitLabels() {
        val a = Abschnitte.zerlegen("[Verse 1]\nZeile eins\nZeile zwei\n\n[Chorus]\nRefrain\n\n[Instrumental]\n\n[Bridge]\nBrücke")
        assertEquals(listOf("Strophe 1", "Refrain", "Instrumental", "Bridge"), a.map { it.name })
        assertEquals(listOf("Zeile eins", "Zeile zwei"), a[0].zeilen)
        assertEquals(0, a[2].zeilen.size)
    }

    @Test fun abschnitteOhneLabels() {
        val a = Abschnitte.zerlegen("eins\nzwei\n\n\ndrei\n\nvier")
        assertEquals(listOf("Teil 1", "Teil 2", "Teil 3"), a.map { it.name })
        assertEquals(listOf("eins", "zwei"), a[0].zeilen)
    }

    private fun bestand(): Bestand {
        val songs = (1L..5L).map { Song(it, "S$it", pfad = "p$it") }
        val set = SetListe(100, "Set", (1L..5L).map { Eintrag(it) })
        return Bestand(songs, listOf(Gig(50, "Gig", 0, listOf(set))), 200)
    }

    @Test fun naechster() {
        var b = bestand()
        assertEquals(2L, b.set(100)!!.naechster(1, null)!!.songId)
        b = b.copy(gigs = b.gigs.map { g -> g.copy(sets = g.sets.map { s -> s.copy(eintraege = s.eintraege.map { if (it.songId <= 3) it.copy(gespielt = true) else it }) }) })
        assertEquals(4L, b.set(100)!!.naechster(3, null)!!.songId)
        assertEquals(5L, b.set(100)!!.naechster(4, null)!!.songId)
        assertEquals(4L, b.set(100)!!.naechster(5, null)!!.songId)
        // Letzter offener Song läuft: nichts mehr danach.
        assertNull(b.eintragAendern(100, 4) { it.copy(gespielt = true) }.set(100)!!.naechster(5, null))
    }

    /** 27.11. (DANACH-Schild statt Umsortieren): Das Schild geht vor, danach weiter mit dem Plan von oben. */
    @Test fun danachSchild() {
        var b = bestand().eintragAendern(100, 1) { it.copy(gespielt = true) }.eintragAendern(100, 2) { it.copy(gespielt = true) }
        // Song 3 läuft, Song 5 hat das Schild: erst 5, die Reihenfolge im Set bleibt.
        assertEquals(5L, b.set(100)!!.naechster(3, 5)!!.songId)
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), ids(b))
        // Nach Song 5 (jetzt gespielt) geht der Plan oben weiter: Song 4.
        b = b.eintragAendern(100, 3) { it.copy(gespielt = true) }
        assertEquals(4L, b.set(100)!!.naechster(5, null)!!.songId)
        // Ein gespieltes oder der laufende Song taugt nicht als Schild.
        assertEquals(4L, b.set(100)!!.naechster(5, 1)!!.songId)
        assertEquals(4L, b.set(100)!!.naechster(5, 5)!!.songId)
        // Wer zuerst dran ist, wenn das Set beginnt (Vorschau des Folge-Sets).
        assertEquals(1L, bestand().set(100)!!.anfang(null)!!.songId)
        assertEquals(4L, bestand().set(100)!!.anfang(4)!!.songId)
    }

    /** Antippen sortiert nichts mehr um: Wunschsong kommt ans Ende, gespielter wird wieder offen. */
    @Test fun einplanenOhneUmsortieren() {
        var b = bestand().copy(songs = bestand().songs + Song(9, "Wunsch", pfad = "p9"))
        assertEquals(ids(b), ids(b.einplanen(100, 4)))
        b = b.einplanen(100, 9)
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 9L), ids(b))
        b = b.eintragAendern(100, 2) { it.copy(gespielt = true) }.einplanen(100, 2)
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 9L), ids(b))
        assertEquals(false, b.set(100)!!.eintraege.first { it.songId == 2L }.gespielt)
    }

    @Test fun verschiebenUndAlsNaechstes() {
        var b = bestand()
        b = b.verschieben(100, 5, 2)
        assertEquals(listOf(1L, 5L, 2L, 3L, 4L), b.set(100)!!.eintraege.map { it.songId })
        b = b.verschieben(100, 1, null)
        assertEquals(listOf(5L, 2L, 3L, 4L, 1L), b.set(100)!!.eintraege.map { it.songId })
        b = b.schieben(100, 4, -1)
        assertEquals(listOf(5L, 2L, 4L, 3L, 1L), b.set(100)!!.eintraege.map { it.songId })
        b = bestand().alsNaechstes(100, 5, 2)
        assertEquals(listOf(1L, 2L, 5L, 3L, 4L), b.set(100)!!.eintraege.map { it.songId })
    }

    private fun ids(b: Bestand) = b.set(100)!!.eintraege.map { it.songId }

    /** Pausen Stopp / 0 s / 10 s / 30 s / 1 min / 2 min (15.11., Stopp seit 5.12.), ohne Eintrag 30 s (5.12.). */
    @Test fun pausenUmschalten() {
        val ohne = Song(1, "A", pfad = "p")
        assertEquals(30, ohne.pauseDanach)
        assertEquals(30, ohne.pauseStufe)
        assertEquals(false, ohne.haeltAn)
        assertEquals(60, Song(1, "A", pfad = "p", pauseSek = 60).pauseDanach)
        assertEquals(0, Song(1, "A", pfad = "p", pauseSek = KEINE_PAUSE).pauseDanach)
        val stopp = Song(1, "A", pfad = "p", pauseSek = PAUSE_STOPP)
        assertEquals(0, stopp.pauseDanach)
        assertEquals(true, stopp.haeltAn)
        // Durchtippen: Stopp → 0 s → 10 s → 30 s → 1 min → 2 min → Stopp.
        assertEquals(listOf(KEINE_PAUSE, 10, 30, 60, 120, PAUSE_STOPP),
            listOf(PAUSE_STOPP, KEINE_PAUSE, 10, 30, 60, 120).map { naechsteStufe(it) })
        // Ohne Eintrag (30 s) geht es mit 1 min weiter; alte Werte springen auf die nächstgrößere Stufe.
        assertEquals(60, naechsteStufe(ohne.pauseStufe))
        assertEquals(30, naechsteStufe(20))
        assertEquals(PAUSE_STOPP, naechsteStufe(300))
    }

    /** 5.12.: Schalter „Automatisch weiter“ am Set, „Stopp“ am Song hält trotzdem an. */
    @Test fun automatikSchalterUndStopp() {
        val b = bestand()
        val set = b.set(100)!!
        assertEquals(true, set.automatik)
        assertEquals(true, set.weiterNach(b.song(1)))
        assertEquals(false, set.weiterNach(b.song(1)!!.copy(pauseSek = PAUSE_STOPP)))
        assertEquals(true, set.weiterNach(b.song(1)!!.copy(pauseSek = KEINE_PAUSE)))
        val aus = b.automatikUmschalten(100)
        assertEquals(false, aus.set(100)!!.automatik)
        assertEquals(false, aus.set(100)!!.weiterNach(b.song(1)))
        // Nur dieses Set, die Songs (Pausen) bleiben unberührt.
        assertEquals(b.songs, aus.songs)
        assertEquals(true, aus.automatikUmschalten(100).set(100)!!.automatik)
    }

    /** Jans Wunsch 15.11.: im Gig keine Wiederholung ohne Rückfrage. */
    @Test fun wiederholungImGig() {
        val songs = (1L..6L).map { Song(it, "S$it", pfad = "p$it") }
        val set1 = SetListe(100, "Set 1", listOf(Eintrag(1, gespielt = true), Eintrag(2)))
        val set2 = SetListe(101, "Set 2", listOf(Eintrag(3), Eintrag(4)))
        val b = Bestand(songs, listOf(Gig(50, "Gig", 0, listOf(set1, set2))), 200)
        assertEquals(setOf(1L, 2L, 3L, 4L), b.schonImGig(101).keys)
        assertEquals("wurde heute schon gespielt (Set 1)", b.wiederholungsFrage(101, 1))
        assertEquals("steht schon in Set 1", b.wiederholungsFrage(101, 2))
        assertNull(b.wiederholungsFrage(101, 3)) // offen im selben Set: nur nach vorn holen
        assertNull(b.wiederholungsFrage(101, 6)) // noch nirgends
        assertEquals("wurde heute schon gespielt (Set 1)", b.wiederholungsFrage(100, 1))
    }

    /** Jans eine Regel (15.11.): Antippen = kommt als Nächstes dran. */
    /** Wischen nach links: ganz ans Ende, gespielt wird wieder offen, fremde Songs kommen hinten dazu. */
    @Test fun ansEndeWischen() {
        var b = bestand().ansEnde(100, 3)
        assertEquals(listOf(1L, 2L, 4L, 5L, 3L), ids(b))
        assertEquals(3L, b.eintragAendern(100, 1) { it.copy(gespielt = true) }.set(100)!!.wasKommt(2).last().songId)
        b = b.eintragAendern(100, 1) { it.copy(gespielt = true) }.ansEnde(100, 1)
        assertEquals(listOf(2L, 4L, 5L, 3L, 1L), ids(b))
        assertEquals(false, b.set(100)!!.eintraege.last().gespielt)
        b = b.copy(songs = b.songs + Song(9, "Wunsch", pfad = "p9")).ansEnde(100, 9)
        assertEquals(9L, ids(b).last())
    }

    /** 27.11.: Joker dazu und wieder weg, in der Reihenfolge des Festlegens. */
    @Test fun jokerUmschalten() {
        var b = bestand()
        b = b.jokerUmschalten(50, 4).jokerUmschalten(50, 2)
        assertEquals(listOf(4L, 2L), b.gig(50)!!.joker)
        assertEquals(listOf("S4", "S2"), b.jokerSongs(50).map { it.titel })
        b = b.jokerUmschalten(50, 4)
        assertEquals(listOf(2L), b.gig(50)!!.joker)
        // Ein gelöschter Song taucht nicht als Joker auf.
        assertEquals(emptyList<String>(), b.copy(songs = b.songs.filterNot { it.id == 2L }).jokerSongs(50).map { it.titel })
        assertEquals(emptyList<Song>(), b.jokerSongs(null))
    }

    /** 27.11.: Gig kopieren – Sets, Songs, Automatik-Schalter, Joker; neue Nummern; alles ungespielt. */
    @Test fun gigKopieren() {
        val vorlage = bestand().eintragAendern(100, 1) { it.copy(gespielt = true) }.automatikUmschalten(100).jokerUmschalten(50, 3).gig(50)!!
        var n = 300L
        val k = vorlage.kopie(299, "Kopie", 12345) { n++ }
        assertEquals(299L, k.id); assertEquals("Kopie", k.name); assertEquals(12345L, k.datum)
        assertEquals(listOf(300L), k.sets.map { it.id })
        assertEquals((1L..5L).toList(), k.sets[0].eintraege.map { it.songId })
        assertEquals(false, k.sets[0].eintraege.any { it.gespielt })
        assertEquals(false, k.sets[0].automatik)
        assertEquals(listOf(3L), k.joker)
        // Die Vorlage bleibt, wie sie war.
        assertEquals(true, vorlage.sets[0].eintraege[0].gespielt)
    }

    /** 27.11.: Filter „noch nicht dran“ – weg ist, was im Gig gespielt oder eingeplant ist. */
    @Test fun nochNichtDran() {
        val b = bestand().copy(songs = bestand().songs + Song(8, "Frei", pfad = "p8") + Song(9, "Auch frei", pfad = "p9"))
            .eintragAendern(100, 1) { it.copy(gespielt = true) }
        assertEquals(listOf(8L, 9L), b.nochNichtDran(100, b.songs).map { it.id })
        // Ohne Gig: nichts ausgeblendet.
        assertEquals(b.songs.size, b.nochNichtDran(null, b.songs).size)
    }

    @Test fun wunschsongUebernimmtAutomatikDesSets() {
        // Seit 5.12. gilt der Schalter des Sets für jeden Song, auch für einen Wunschsong.
        val wunsch = Song(9, "Wunsch", pfad = "p9")
        val b = bestand().copy(songs = bestand().songs + wunsch).einplanen(100, 9)
        assertEquals(true, b.set(100)!!.weiterNach(wunsch))
        val c = bestand().automatikUmschalten(100).copy(songs = bestand().songs + wunsch).einplanen(100, 9)
        assertEquals(false, c.set(100)!!.weiterNach(wunsch))
    }

    /** 5.12.: Neue Sets haben die Automatik an (der Fehler vom 4.12.: neue Sets hielten überall an). */
    @Test fun neuesSetHatAutomatik() {
        assertEquals(true, SetListe(1, "Neu").automatik)
        assertEquals(true, SetListe(1, "Neu", listOf(Eintrag(1))).automatik)
    }

    @Test fun testlaufSpielwiese() {
        val songs = listOf(Song(1, "Lang", pfad = "a", dauerMs = 200_000), Song(2, "Test Eins", pfad = "b", dauerMs = 8000, ansageVorher = "x"),
            Song(3, "Test Zwei", pfad = "c", dauerMs = 8000), Song(4, "Test Drei", pfad = "d", dauerMs = 8000))
        val b = Bestand(songs, listOf(Gig(50, "Echter Gig", 0, listOf(SetListe(60, "S", listOf(Eintrag(1)))))), 100).testlauf(20000)
        assertEquals(listOf("Testlauf"), b.gigs.map { it.name })
        assertEquals(20000L, b.gigs[0].datum)
        assertEquals(listOf(2L, 3L, 4L), b.gigs[0].sets[0].eintraege.map { it.songId })
        assertEquals(listOf(4L, 2L), b.gigs[0].sets[1].eintraege.map { it.songId })
        assertEquals(4, b.songs.size)
        assertEquals("", b.song(2)!!.ansageVorher)
        assertEquals(20, b.song(3)!!.pauseSek)
        assertEquals(0, b.song(1)!!.pauseSek)
    }

    @Test fun wasKommtBeginntBeimLaufendenSong() {
        var b = bestand()
        b = b.eintragAendern(100, 1) { it.copy(gespielt = true) }.eintragAendern(100, 2) { it.copy(gespielt = true) }
        // Song 3 läuft, Song 1/2 gespielt: angezeigt werden 3, 4, 5.
        assertEquals(listOf(3L, 4L, 5L), b.set(100)!!.wasKommt(3).map { it.songId })
        // Ein übersprungener Song vor dem laufenden kommt als Nächstes (seit 27.11.: Plan von oben).
        b = b.eintragAendern(100, 2) { it.copy(gespielt = false) }
        assertEquals(listOf(3L, 2L, 4L, 5L), b.set(100)!!.wasKommt(3).map { it.songId })
        // Mit Schild auf Song 5: der kommt direkt nach dem laufenden.
        assertEquals(listOf(3L, 5L, 2L, 4L), b.set(100)!!.wasKommt(3, 5).map { it.songId })
        // Ohne laufenden Song: alle offenen in Reihenfolge.
        assertEquals(listOf(2L, 3L, 4L, 5L), b.set(100)!!.wasKommt(null).map { it.songId })
    }
}
