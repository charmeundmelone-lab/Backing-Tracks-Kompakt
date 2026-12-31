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
import show.jangregersen.buehne.daten.naechster
import show.jangregersen.buehne.daten.anfang
import show.jangregersen.buehne.daten.schieben
import show.jangregersen.buehne.daten.verschieben
import show.jangregersen.buehne.daten.eintragAendern
import show.jangregersen.buehne.daten.kopie
import show.jangregersen.buehne.daten.gigAendern
import show.jangregersen.buehne.daten.anderesSet
import show.jangregersen.buehne.daten.setMit
import show.jangregersen.buehne.daten.kommtNach
import show.jangregersen.buehne.daten.hat
import show.jangregersen.buehne.daten.ausSetNehmen
import show.jangregersen.buehne.daten.einmalProGig
import show.jangregersen.buehne.daten.doppelteZahl
import show.jangregersen.buehne.daten.songsHinzufuegen
import show.jangregersen.buehne.daten.songDazu
import show.jangregersen.buehne.daten.hakenWeg
import show.jangregersen.buehne.daten.spielTag
import show.jangregersen.buehne.daten.letzterSpieltag
import show.jangregersen.buehne.daten.archivListe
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

    /** 31.12.: Ein gespielter Song kommt beim Antippen sofort und behält seinen Haken; danach geht der Plan weiter. */
    @Test fun gespieltenNochmalSpielen() {
        val b = bestand().eintragAendern(100, 1) { it.copy(gespielt = true) }.eintragAendern(100, 2) { it.copy(gespielt = true) }
        val s = b.set(100)!!
        assertEquals(2L, s.kommtNach(3, 2))      // läuft Song 3: der angetippte gespielte kommt danach
        assertEquals(2L, s.kommtNach(null, 2))   // nichts läuft: er liegt bereit
        assertEquals(3L, s.kommtNach(2, null))   // nach ihm der erste offene, Song 1 kommt nicht von selbst wieder
        assertEquals(listOf(2L, 1L), listOf(s.wasKommt(2).first().songId, b.set(100)!!.eintraege.first { it.gespielt }.songId))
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

    /** Wo ein Song im Gig steht. Seit 31.12. fragt TrikTrak vor dem Wiederholen nicht mehr nach. */
    @Test fun woImGig() {
        val songs = (1L..6L).map { Song(it, "S$it", pfad = "p$it") }
        val set1 = SetListe(100, "Set 1", listOf(Eintrag(1, gespielt = true), Eintrag(2)))
        val set2 = SetListe(101, "Set 2", listOf(Eintrag(3), Eintrag(4)))
        val b = Bestand(songs, listOf(Gig(50, "Gig", 0, listOf(set1, set2))), 200)
        assertEquals(setOf(1L, 2L, 3L, 4L), b.schonImGig(101).keys)
        assertEquals("Set 1", b.anderesSet(101, 2))
        assertNull(b.anderesSet(101, 3))
    }

    // ── 18.12.: ein Song pro Gig, neuer Tag, Archiv, frei spielen ──────────────

    private fun zweiSets(): Bestand {
        val songs = (1L..6L).map { Song(it, "S$it", pfad = "p$it") }
        val set1 = SetListe(100, "Set 1", listOf(Eintrag(1, gespielt = true), Eintrag(2), Eintrag(3)))
        val set2 = SetListe(101, "Set 2", listOf(Eintrag(4), Eintrag(5)))
        return Bestand(songs, listOf(Gig(50, "Gig", 0, listOf(set1, set2))), 200)
    }

    private fun idsIn(b: Bestand, setId: Long) = b.set(setId)!!.eintraege.map { it.songId }

    /** Jans Fund 18.12.: „Common People“ stand in allen drei Sets von „Janni“. Aufräumen: erste Stelle bleibt. */
    @Test fun einmalProGig() {
        val songs = (1L..4L).map { Song(it, "S$it", pfad = "p$it") }
        val set1 = SetListe(100, "Set 1", listOf(Eintrag(1), Eintrag(2)))
        val set2 = SetListe(101, "Set 2", listOf(Eintrag(3), Eintrag(1, gespielt = true), Eintrag(2)))
        val set3 = SetListe(102, "Set 3", listOf(Eintrag(1), Eintrag(4)))
        val andererGig = Gig(60, "Anderer", 0, listOf(SetListe(103, "A", listOf(Eintrag(1)))))
        val b = Bestand(songs, listOf(Gig(50, "Gig", 0, listOf(set1, set2, set3)), andererGig), 200)
        assertEquals(3, b.doppelteZahl())
        val n = b.einmalProGig()
        assertEquals(listOf(1L, 2L), idsIn(n, 100))
        assertEquals(listOf(3L), idsIn(n, 101))
        assertEquals(listOf(4L), idsIn(n, 102))
        // Irgendwo gespielt = gespielt.
        assertEquals(true, n.set(100)!!.eintraege.first { it.songId == 1L }.gespielt)
        // Andere Gigs bleiben, auch mit demselben Song.
        assertEquals(listOf(1L), idsIn(n, 103))
        assertEquals(0, n.doppelteZahl())
        // Ohne Doppelte: derselbe Bestand (nichts wird geschrieben).
        assertEquals(true, n.einmalProGig() === n)
    }

    /**
     * Jan 18.12.: „Das mit dem ins Set umziehen finde ich kompliziert.“ Nichts zieht um. Ein Song aus
     * dem Archiv kommt spontan einmal dran, das Set bleibt, wie Jan es gebaut hat.
     */
    @Test fun spontanOhneUmziehen() {
        val b = zweiSets()
        // Ans-Ende ändert keine Sets, wenn der Song nicht drin steht.
        assertEquals(b, b.ansEnde(101, 3))
        // Spontan-Song 6 als Nächstes nach 4: Er kommt, danach geht es oben weiter (5).
        val set2 = b.set(101)!!
        assertEquals(6L, set2.kommtNach(4, 6))
        assertEquals(4L, set2.kommtNach(6, null)) // Spontan-Song vor dem Set: danach beginnt es oben
        assertEquals(5L, b.eintragAendern(101, 4) { it.copy(gespielt = true) }.set(101)!!.kommtNach(6, null))
        assertEquals(4L, set2.kommtNach(null, null))
        // Ein Song aus Set 1 spontan in Set 2: kommt auch (er bekommt dann in Set 1 den Haken).
        assertEquals(2L, set2.kommtNach(4, 2))
        assertEquals(100L, b.setMit(101, 2))
        assertEquals(101L, b.setMit(101, 4))
        assertNull(b.setMit(101, 6))
        // Gespielter Song im Set mit Schild: kommt trotzdem (31.12.); das Schild am aktuellen Song zählt nicht.
        assertEquals(5L, b.eintragAendern(101, 5) { it.copy(gespielt = true) }.set(101)!!.kommtNach(null, 5))
        assertEquals(5L, set2.kommtNach(4, 4))
        assertEquals(false, set2.hat(6)); assertEquals(true, set2.hat(4))
        // Bühne „Was kommt“: Spontan-Song an seiner Stelle, obwohl er nicht im Set steht.
        assertEquals(listOf(4L, 6L, 5L), set2.wasKommt(4, 6).map { it.songId })
        assertEquals(listOf(6L, 4L, 5L), set2.wasKommt(6, null).map { it.songId })
        // „Songs dazu“: was schon im Gig steht, kommt nicht noch einmal und zieht nicht um.
        val c = b.songsHinzufuegen(101, listOf(2, 6, 2, 6))
        assertEquals(listOf(1L, 2L, 3L), idsIn(c, 100))
        assertEquals(listOf(4L, 5L, 6L), idsIn(c, 101))
        assertEquals(listOf(4L, 5L), idsIn(c.ausSetNehmen(101, 6), 101))
        // Werkstatt: dieselbe Regel auf dem Gig.
        val g = b.gig(50)!!
        assertEquals(g, g.songDazu(101, 3))
        assertEquals(listOf(4L, 5L, 6L), g.songDazu(101, 6).sets[1].eintraege.map { it.songId })
        assertEquals(g, g.songDazu(999, 6))
    }

    /** Neuer Tag, neue Haken: alle Songs des Gigs wieder offen, andere Gigs bleiben. */
    @Test fun hakenWeg() {
        val b = zweiSets().eintragAendern(101, 5) { it.copy(gespielt = true) }
        val n = b.hakenWeg(50)
        assertEquals(false, n.gig(50)!!.sets.any { s -> s.eintraege.any { it.gespielt } })
        assertEquals(idsIn(b, 100), idsIn(n, 100))
        assertEquals(idsIn(b, 101), idsIn(n, 101))
    }

    /** Spieltag: bis 6 Uhr morgens zählt noch der Abend davor. */
    @Test fun spielTagUndProtokoll() {
        val abend = java.time.LocalDateTime.of(2026, 12, 17, 21, 38)
        val nachts = java.time.LocalDateTime.of(2026, 12, 18, 1, 15)
        val morgens = java.time.LocalDateTime.of(2026, 12, 18, 6, 0)
        assertEquals(spielTag(abend), spielTag(nachts))
        assertEquals(spielTag(abend) + 1, spielTag(morgens))
        val protokoll = listOf(
            "2026-12-14 20:01:02 | Janni | Set 1 | Song A | zu Ende",
            "2026-12-17 21:38:58 | Janni | Set 3 | Song B | gestoppt nach 3:10",
            "2026-12-18 00:40:00 | El Circo | Set 1 | Song C | zu Ende",
            "kaputte Zeile"
        )
        assertEquals(spielTag(abend), letzterSpieltag(protokoll, "Janni"))
        assertEquals(spielTag(abend), letzterSpieltag(protokoll, "El Circo")) // 0:40 Uhr = noch der 17.
        assertNull(letzterSpieltag(protokoll, "Unbekannt"))
        assertNull(letzterSpieltag(emptyList(), "Janni"))
    }

    /** Archiv: immer alle Songs A–Z an ihrem Platz, gespielte nur markiert (31.12.). */
    @Test fun archivListe() {
        val songs = listOf(Song(1, "Zombie", pfad = "a"), Song(2, "Ätsch", pfad = "b"), Song(3, "bed of roses", pfad = "c"), Song(4, "Africa", pfad = "d", kapo = 2))
        val set = SetListe(100, "Set 1", listOf(Eintrag(1, gespielt = true), Eintrag(3)))
        val b = Bestand(songs, listOf(Gig(50, "Gig", 0, listOf(set))), 200)
        val alle = listOf("Africa", "Ätsch", "bed of roses", "Zombie")
        // Mit Set zählen die Haken des Gigs UND die spontan gespielten Songs. Kein Song fehlt, keiner rückt.
        val mitSet = b.archivListe(100, setOf(2L))
        assertEquals(alle, mitSet.map { it.song.titel })
        assertEquals(listOf(false, true, false, true), mitSet.map { it.gespielt })
        // Ohne Set: nur, was heute ohne Set gespielt wurde.
        assertEquals(alle, b.archivListe(null, setOf(2L)).map { it.song.titel })
        assertEquals(listOf(false, true, false, false), b.archivListe(null, setOf(2L)).map { it.gespielt })
        // Filter (z. B. Kapo 2).
        assertEquals(listOf("Africa"), b.archivListe(null, emptySet()) { it.kapo == 2 }.map { it.song.titel })
    }

    /** Jan 31.12.: „wenn ich einen neuen Gig starte … sind die Songs im Archiv noch ausgegraut“. Ein neuer Gig ist ganz frei. */
    @Test fun neuerGigHatFreiesArchiv() {
        val songs = (1L..4L).map { Song(it, "S$it", pfad = "p$it") }
        val probe = Gig(50, "Probe", 0, listOf(SetListe(100, "Set 1", listOf(Eintrag(1, gespielt = true), Eintrag(3)))))
        val neu = Gig(60, "Abend", 0, listOf(SetListe(200, "Set 1")))
        val b = Bestand(songs, listOf(probe, neu, probe.kopie(70, "Kopie", 0) { 300 }), 400)
        assertEquals(listOf(1L), b.archivListe(100, emptySet()).filter { it.gespielt }.map { it.song.id })
        assertEquals(0, b.archivListe(200, emptySet()).count { it.gespielt })
        assertEquals(0, b.archivListe(300, emptySet()).count { it.gespielt })
        assertEquals(emptyMap<Long, Any>(), b.schonImGig(200))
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
        // 18.12.: Songs außerhalb des Sets werden nicht mehr angehängt (im Archiv wird nicht gewischt).
        val c = b.copy(songs = b.songs + Song(9, "Wunsch", pfad = "p9"))
        assertEquals(ids(c), ids(c.ansEnde(100, 9)))
    }

    /** 27.11.: Gig kopieren – Sets, Songs, Automatik-Schalter, alte Joker; neue Nummern; alles ungespielt. */
    @Test fun gigKopieren() {
        val vorlage = bestand().eintragAendern(100, 1) { it.copy(gespielt = true) }.automatikUmschalten(100).let { b -> b.gigAendern(50) { it.copy(joker = listOf(3L)) } }.gig(50)!!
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

    @Test fun wunschsongUebernimmtAutomatikDesSets() {
        // Seit 5.12. gilt der Schalter des Sets für jeden Song, auch für einen Spontan-Song (steht nicht im Set).
        val wunsch = Song(9, "Wunsch", pfad = "p9")
        val b = bestand().copy(songs = bestand().songs + wunsch)
        assertEquals(true, b.set(100)!!.weiterNach(wunsch))
        val c = bestand().automatikUmschalten(100).copy(songs = bestand().songs + wunsch)
        assertEquals(false, c.set(100)!!.weiterNach(wunsch))
    }

    /** 5.12.: Neue Sets haben die Automatik an (der Fehler vom 4.12.: neue Sets hielten überall an). */
    @Test fun neuesSetHatAutomatik() {
        assertEquals(true, SetListe(1, "Neu").automatik)
        assertEquals(true, SetListe(1, "Neu", listOf(Eintrag(1))).automatik)
    }

    @Test fun testlaufSpielwiese() {
        val songs = listOf(Song(1, "Lang", pfad = "a", dauerMs = 200_000), Song(2, "Test Eins", pfad = "b", dauerMs = 8000, ansageVorher = "x"),
            Song(3, "Test Zwei", pfad = "c", dauerMs = 8000), Song(4, "Test Drei", pfad = "d", dauerMs = 8000), Song(5, "Kurz", pfad = "e", dauerMs = 90_000))
        val b = Bestand(songs, listOf(Gig(50, "Echter Gig", 0, listOf(SetListe(60, "S", listOf(Eintrag(1)))))), 100).testlauf(20000)
        assertEquals(listOf("Testlauf"), b.gigs.map { it.name })
        assertEquals(20000L, b.gigs[0].datum)
        assertEquals(listOf(2L, 3L, 4L), b.gigs[0].sets[0].eintraege.map { it.songId })
        // 18.12.: Set B mit eigenen Songs (ein Song pro Gig), die nächstkürzeren.
        assertEquals(listOf(5L, 1L), b.gigs[0].sets[1].eintraege.map { it.songId })
        assertEquals(0, b.doppelteZahl())
        assertEquals(5, b.songs.size)
        assertEquals("", b.song(2)!!.ansageVorher)
        assertEquals(20, b.song(3)!!.pauseSek)
        assertEquals(20, b.song(1)!!.pauseSek)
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
