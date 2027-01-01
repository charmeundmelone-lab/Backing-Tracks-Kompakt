package show.jangregersen.werkstatt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.json.JSONObject
import org.junit.Test
import show.jangregersen.buehne.daten.Bestand
import show.jangregersen.buehne.daten.BestandJson
import show.jangregersen.buehne.daten.Eintrag
import show.jangregersen.buehne.daten.Geloescht
import show.jangregersen.buehne.daten.Gig
import show.jangregersen.buehne.daten.SetListe
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.Stelle
import show.jangregersen.buehne.daten.kopie
import show.jangregersen.buehne.lyrics.Abgleich
import show.jangregersen.buehne.lyrics.Ablauf
import show.jangregersen.buehne.lyrics.Abschnitte
import show.jangregersen.buehne.lyrics.Teil

/** Erfundene Daten im Aufbau von Jans Studio-One-Dateien. */
class WerkstattTest {
    @Test fun gigsInEingangJsonHinUndZurueck() {
        // B11: Laptop schreibt Gig-Änderungen in eingang.json, der Kompakt liest sie so wieder.
        val g = show.jangregersen.buehne.daten.Gig(10, "Bar", 20000, listOf(
            show.jangregersen.buehne.daten.SetListe(11, "Set 1", listOf(show.jangregersen.buehne.daten.Eintrag(1))),
            show.jangregersen.buehne.daten.SetListe(12, "Set 2", listOf(show.jangregersen.buehne.daten.Eintrag(2)), automatik = false)))
        val A = show.jangregersen.buehne.daten.GigAbgleich
        fun aend(id: Long, g: show.jangregersen.buehne.daten.Gig?, b: String?) = show.jangregersen.buehne.daten.GigAbgleich.Aenderung(id, g, b)
        val a = listOf(aend(10, g, A.abdruck(g)), aend(-1, show.jangregersen.buehne.daten.Gig(-1, "Neu"), null), aend(7, null, "x"))
        val text = BestandJson.eingangJson(emptyList(), a).toString()
        assertEquals(a, BestandJson.eingangGigsAus(JSONObject(text)))
        // Ohne Gigs bleibt die Datei wie bisher (ältere App-Fassungen lesen sie weiter).
        assertTrue(!BestandJson.eingangJson(emptyList()).has("gigs"))
    }

    /**
     * 5.12.: Schalter „Automatisch weiter“ pro Set und „Stopp“ als Pause. Hin und zurück bleibt
     * alles gleich; für ältere Fassungen steht pro Song weiter "ende" in der Datei.
     */
    @Test fun automatikUndStoppHinUndZurueck() {
        val songs = listOf(Song(1, "A", pfad = "a", pauseSek = show.jangregersen.buehne.daten.PAUSE_STOPP), Song(2, "B", pfad = "b"))
        val g = show.jangregersen.buehne.daten.Gig(10, "Bar", 0, listOf(
            show.jangregersen.buehne.daten.SetListe(11, "An", listOf(show.jangregersen.buehne.daten.Eintrag(1), show.jangregersen.buehne.daten.Eintrag(2))),
            show.jangregersen.buehne.daten.SetListe(12, "Aus", listOf(show.jangregersen.buehne.daten.Eintrag(2)), automatik = false),
            show.jangregersen.buehne.daten.SetListe(13, "Leer", automatik = false)))
        val b = Bestand(songs, listOf(g), 20)
        val json = BestandJson.alsJson(b)
        assertEquals(b, BestandJson.ausJson(JSONObject(json.toString())))
        val sets = json.getJSONArray("gigs").getJSONObject(0).getJSONArray("sets")
        assertEquals(2, sets.getJSONObject(0).getJSONArray("eintraege").getJSONObject(0).getInt("ende"))
        assertEquals(0, sets.getJSONObject(1).getJSONArray("eintraege").getJSONObject(0).getInt("ende"))
    }

    /** 5.12.: Daten von vorher (Songende pro Eintrag, kein Schalter) werden richtig übernommen. */
    @Test fun automatikAusAltdaten() {
        fun setMit(vararg enden: Int?): Boolean {
            val eintraege = enden.mapIndexed { i, e -> "{\"songId\":${i + 1},\"gespielt\":false${if (e != null) ",\"ende\":$e" else ""}}" }
            val text = "{\"version\":1,\"naechsteId\":9,\"songs\":[],\"gigs\":[{\"id\":5,\"name\":\"G\",\"datum\":0,\"autoWeiter\":true,\"sets\":[{\"id\":6,\"name\":\"S\",\"eintraege\":[${eintraege.joinToString(",")}]}]}]}"
            return BestandJson.ausJson(JSONObject(text)).gigs[0].sets[0].automatik
        }
        assertEquals(true, setMit(2, 2, 2))      // alles „Weiter“ (El Circo bis 4.12. nachmittags)
        assertEquals(false, setMit(0, 0, 0))     // alles „Anhalten“ (neue Sets vom 4.12. abends)
        assertEquals(true, setMit(2, 2, 0))      // Automatik, letzter Song hielt an
        assertEquals(true, setMit(2, 0))         // Gleichstand: Automatik
        assertEquals(false, setMit(0, 0, 2))     // überwiegend „Anhalten“
        assertEquals(false, setMit(null, null))  // ganz alt, ohne Angabe = Anhalten
        assertEquals(true, setMit())             // leeres Set: Automatik an
    }

    private fun muditaJson(vararg s: Song) = BestandJson.alsJson(Bestand(songs = s.toList())).toString()

    @Test fun kapoVomMuditaBleibtWennAmLaptopNurDerTextGeaendertWurde() {
        // Wie "Bed of Roses" 14.11.: Text am Laptop geändert (nicht gesendet), Kapo am Mudita auf 2.
        val ordner = kotlin.io.path.createTempDirectory("arbeit").toFile()
        val a = Arbeit(ordner)
        val start = Song(3, "Bed of Roses", pfad = "p", lyrics = "[Strophe 1]\nalt", bpm = 160, tempo = 1)
        a.vomGeraet(muditaJson(start))
        a.aendern(3) { it.copy(lyrics = "[Strophe 1]\nneu") }
        a.vomGeraet(muditaJson(start.copy(kapo = 2, tonart = "D")))
        val s = a.bestand.song(3)!!
        assertEquals(2, s.kapo); assertEquals("D", s.tonart); assertEquals("[Strophe 1]\nneu", s.lyrics)
        val gesendet = BestandJson.eingangAus(JSONObject(a.zumSenden())).single()
        assertEquals(2, gesendet.kapo); assertEquals("[Strophe 1]\nneu", gesendet.lyrics)
        // Auch nach einem Neustart der Werkstatt (Basis steht in zustand.json).
        val b = Arbeit(ordner)
        b.vomGeraet(muditaJson(start.copy(kapo = 3)))
        assertEquals(3, b.bestand.song(3)!!.kapo)
    }

    /** 27.11.: Die Bühnen-Notiz wird nur am Mudita eingetragen. Sie übersteht Speichern/Laden und das Senden vom Laptop. */
    @Test fun notizVomMuditaUeberstehtSendenVomLaptop() {
        val start = Song(7, "Jolene", pfad = "p", lyrics = "[Strophe 1]\nalt", notiz = "Drop D")
        assertEquals("Drop D", BestandJson.ausJson(JSONObject(muditaJson(start))).song(7)!!.notiz)
        val a = Arbeit(kotlin.io.path.createTempDirectory("arbeit").toFile())
        a.vomGeraet(muditaJson(start))
        a.aendern(7) { it.copy(lyrics = "[Strophe 1]\nneu") }
        val laptop = BestandJson.eingangAus(JSONObject(a.zumSenden())).single()
        // Inzwischen hat Jan die Notiz am Mudita geändert: die vom Mudita gilt.
        val aufDemMudita = Abgleich.textUndTeile(start.copy(notiz = "Einsatz nach 2 Takten"), laptop)
        assertEquals("Einsatz nach 2 Takten", aufDemMudita.notiz)
        assertEquals("[Strophe 1]\nneu", aufDemMudita.lyrics)
    }

    /** 27.11.: Gig am Laptop kopieren (mit Jokern), senden, am Mudita mit echten Nummern übernehmen. */
    @Test fun gigKopieAmLaptopKommtMitJokernAufDenMudita() {
        val songs = (1L..4L).map { Song(it, "S$it", pfad = "p$it") }
        val gig = show.jangregersen.buehne.daten.Gig(10, "El Circo", 20000,
            listOf(show.jangregersen.buehne.daten.SetListe(11, "Set 1", listOf(show.jangregersen.buehne.daten.Eintrag(1, gespielt = true), show.jangregersen.buehne.daten.Eintrag(2)))),
            joker = listOf(3, 4))
        val mudita = Bestand(songs, listOf(gig), naechsteId = 30)
        // JSON hin und zurück: Joker bleiben.
        assertEquals(listOf(3L, 4L), BestandJson.ausJson(JSONObject(BestandJson.alsJson(mudita).toString())).gig(10)!!.joker)
        val a = Arbeit(kotlin.io.path.createTempDirectory("arbeit").toFile())
        a.vomGeraet(BestandJson.alsJson(mudita).toString())
        val neuId = a.gigAendern(null) { g, neueId -> a.bestand.gig(10)!!.kopie(g.id, "El Circo 2", 20100, neueId) }
        assertTrue(neuId < 0)
        val gesendet = BestandJson.eingangGigsAus(JSONObject(a.zumSenden()))
        val r = show.jangregersen.buehne.daten.GigAbgleich.uebernehmen(mudita, gesendet)
        val kopie = r.bestand.gigs.single { it.name == "El Circo 2" }
        assertTrue(kopie.id >= 30 && kopie.sets.all { it.id >= 30 })
        assertEquals(listOf(1L, 2L), kopie.sets[0].eintraege.map { it.songId })
        assertTrue(kopie.sets[0].eintraege.none { it.gespielt })
        assertEquals(listOf(3L, 4L), kopie.joker)
        assertEquals(20100L, kopie.datum)
        // Das Original am Mudita bleibt unberührt.
        assertEquals(true, r.bestand.gig(10)!!.sets[0].eintraege[0].gespielt)
    }

    @Test fun amLaptopGeaenderterKapoGehtZumMudita() {
        val a = Arbeit(kotlin.io.path.createTempDirectory("arbeit").toFile())
        val start = Song(5, "Riptide", pfad = "p", kapo = 0, bpm = 100)
        a.vomGeraet(muditaJson(start))
        a.aendern(5) { it.copy(kapo = 5) }
        // Am Mudita inzwischen nur das Tempo geändert: Kapo vom Laptop, Tempo vom Mudita.
        a.vomGeraet(muditaJson(start.copy(tempo = 2)))
        val s = BestandJson.eingangAus(JSONObject(a.zumSenden())).single()
        assertEquals(5, s.kapo); assertEquals(2, s.tempo)
        // Zurück auf den alten Wert am Laptop: dann gilt wieder der Mudita.
        a.aendern(5) { it.copy(kapo = 0) }
        a.vomGeraet(muditaJson(start.copy(kapo = 1)))
        assertEquals(1, a.bestand.song(5)!!.kapo)
    }

    @Test fun alterOffenerSongOhneBasisNimmtDieMuditaWerte() {
        // Jans Werkstatt: Songs 3 und 14 sind seit 13.11. offen, eine Basis gibt es dafür nicht.
        val ordner = kotlin.io.path.createTempDirectory("arbeit").toFile()
        val laptop = Song(3, "Bed of Roses", pfad = "p", lyrics = "[Strophe 1]\nneu")
        java.io.File(ordner, "bestand.json").writeText(muditaJson(laptop))
        java.io.File(ordner, "zustand.json").writeText("""{"geaendert":[3],"s1":{}}""")
        val a = Arbeit(ordner)
        a.vomGeraet(muditaJson(laptop.copy(lyrics = "[Strophe 1]\nalt", kapo = 2)))
        val s = a.bestand.song(3)!!
        assertEquals(2, s.kapo); assertEquals("[Strophe 1]\nneu", s.lyrics); assertTrue(3L in a.geaendert)
    }

    @Test fun songdatenMitTempoStempelKommenAufDenMudita() {
        // 14.11.: BPM und Tempo-Stempel vom Laptop, Ansage und Mixer bleiben wie am Mudita.
        val geraet = Song(1, "Riptide", pfad = "p", ansageVorher = "a.m4a", mix = mapOf("band" to 7))
        val laptop = geraet.copy(bpm = 100, tempo = 2, ansageVorher = "", mix = emptyMap())
        val neu = Abgleich.textUndTeile(geraet, laptop)
        assertEquals(100, neu.bpm); assertEquals(2, neu.tempo)
        assertEquals("a.m4a", neu.ansageVorher); assertEquals(7, neu.mix["band"])
        // Und der Weg über eingang.json verliert den Stempel nicht.
        val zurueck = BestandJson.eingangAus(JSONObject(BestandJson.eingangJson(listOf(laptop)).toString())).single()
        assertEquals(2, zurueck.tempo)
    }

    // Tempo 0,5 s pro Viertel (120 BPM): 8 Viertel = 4 s.
    private fun xml(arranger: String, marker: String = """<MarkerEvent markerStop="0" markerType="2" timeFormat="2" name="Start"/>""") = """
        <Song><TempoMap x:id="tempoMap"><TempoMapSegment curveType="0" start="0" end="1e+200" tempo="0.5"/></TempoMap>
        <List x:id="Tracks">
          <MarkerTrack version="1"><Attributes x:id="attributes" height="28"/>$marker</MarkerTrack>
          <ArrangerTrack version="1" timeFormat="2"><Attributes x:id="attributes" height="28"/>$arranger</ArrangerTrack>
        </List></Song>"""

    @Test fun arrangerTeileMitZeit() {
        // Wie in Jans Dateien: nicht nach Zeit sortiert, der erste Teil ohne start-Angabe.
        val s = StudioOne.ausXml("x.song", xml("""
            <ArrangerEvent start="40" timeFormat="2" length="32" name="Chorus" color="FF"/>
            <ArrangerEvent timeFormat="2" length="8" name="Intro"/>
            <ArrangerEvent start="8" timeFormat="2" length="32" name="VERS"/>"""))
        assertEquals(listOf(StudioOne.S1Teil("Intro", 0, 4_000), StudioOne.S1Teil("VERS", 4_000, 16_000), StudioOne.S1Teil("Chorus", 20_000, 16_000)), s.teile)
        assertEquals("", s.hinweis)
    }

    @Test fun startMarkerVerschiebtDenAnfang() {
        // Der Export beginnt am Start-Marker bei Viertel 8: alles rückt 4 s nach vorn.
        val s = StudioOne.ausXml("x.song", xml("""<ArrangerEvent start="8" length="32" name="Vers"/><ArrangerEvent start="40" length="32" name="Chorus"/>""",
            """<MarkerEvent markerType="2" start="8" name="Start"/>"""))
        assertEquals(listOf(0L, 16_000L), s.teile.map { it.startMs })
    }

    @Test fun zeitenInSekundenStattVierteln() {
        // Manche Dateien (z. B. Country Roads) speichern Sekunden (timeFormat 0), über mehrere Zeilen verteilt.
        val s = StudioOne.ausXml("x.song", xml("""
            <ArrangerEvent timeFormat="0" length="32.5" offset="-6.5"
                           name="Instrumental" color="FF"/>
            <ArrangerEvent start="32.5" timeFormat="0" length="26"
                           name="Vers"/>"""))
        assertEquals(listOf(StudioOne.S1Teil("Instrumental", 0, 32_500), StudioOne.S1Teil("Vers", 32_500, 26_000)), s.teile)
    }

    @Test fun markerStattArranger() {
        val s = StudioOne.ausXml("x.song", xml("", """
            <MarkerEvent markerType="2" name="Start"/><MarkerEvent markerType="3" start="80" name="End"/>
            <MarkerEvent markerType="0" start="8" name="INTRO"/><MarkerEvent markerType="0" start="40" name="Vers"/>"""))
        assertEquals(listOf(StudioOne.S1Teil("INTRO", 4_000, 16_000), StudioOne.S1Teil("Vers", 20_000, 20_000)), s.teile)
        assertTrue(s.hinweis.contains("Marker"))
    }

    @Test fun namenVergleichen() {
        assertEquals("grenade", StudioOne.norm("Grenade KeyBm K2.wav"))
        assertEquals("country roads", StudioOne.norm("Country Roads KeyA K0"))
        assertEquals("careless whisper", StudioOne.norm("Careless Whisper k0"))
        assertEquals("every breath", StudioOne.norm("Every breath.song"))
    }

    private fun t(n: String, s: Long, dauer: Long = 16_000) = StudioOne.S1Teil(n, s, dauer)
    private val I = Ablauf.INSTRUMENTAL

    @Test fun vorschlagLegtDenTextDerReiheNachInJansTeile() {
        // Wie bei "Two Princes": Jan nennt fast alles "Vers", auch Refrain und Vorrefrain ("BRIDGE"),
        // Tippfehler inklusive. Der Text aus dem Internet steht in der Reihenfolge des Songs.
        val ab = Abschnitte.zerlegen("[Strophe 1]\na\n\n[Vorrefrain]\nv\n\n[Refrain]\nr\n\n[Strophe 2]\nd\n\n[Refrain]\nr2\n\n[Bridge]\ne")
        val s1 = listOf(t("Intro", 0), t("Vers", 16_000), t("BRIDGE", 32_000), t("Vers", 48_000), t("INSTR,", 64_000), t("Vers", 80_000), t("Vers", 96_000), t("OURTO", 112_000), t("EN>D", 128_000))
        val l = Vorschlag.ablauf(ab, s1)
        assertEquals(listOf(I, 0, 1, 2, I, 3, 4, 5, I), l.map { it.abschnitt })
        assertEquals(s1.map { it.startMs }, l.map { it.startMs })
    }

    @Test fun vorschlagWiederholtDenRefrainWennErNurEinmalImTextSteht() {
        val ab = Abschnitte.zerlegen("[Strophe 1]\na\n\n[Refrain]\nr\n\n[Strophe 2]\nd\n\n[Bridge]\ne")
        val s1 = listOf(t("Intro", 0), t("Vers", 16_000), t("Chorus", 32_000), t("Vers", 48_000), t("Chorus", 64_000), t("Bridge", 80_000), t("Chorus", 96_000), t("Outro", 112_000))
        assertEquals(listOf(I, 0, 1, 2, 1, 3, 1, I), Vorschlag.ablauf(ab, s1).map { it.abschnitt })
    }

    @Test fun kurzerTeilGiltAlsOhneGesang() {
        // Wie bei "There she goes": ein 5-Sekunden-"Vers" am Anfang ist nur der Einzähler.
        val ab = Abschnitte.zerlegen("[Refrain]\nr\n\n[Strophe 1]\na")
        val s1 = listOf(t("Vers", 0, 5_000), t("Intro", 5_000), t("Vers", 36_000), t("Vers", 57_000))
        assertEquals(listOf(I, I, 0, 1), Vorschlag.ablauf(ab, s1).map { it.abschnitt })
    }

    @Test fun textRuecktEinFachWeiterUndZurueck() {
        val l = listOf(Teil(0, 0, listOf(0L, 2_000L)), Teil(1, 16_000), Teil(2, 32_000), Teil(I, 48_000))
        // Fach 2 (Index 1) ist doch ohne Gesang: Text rückt nach hinten, die Zeiten bleiben an den Fächern.
        val hinten = Vorschlag.nachHinten(l, 1)
        assertEquals(listOf(Teil(0, 0, listOf(0L, 2_000L)), Teil(I, 16_000), Teil(1, 32_000), Teil(2, 48_000)), hinten)
        // Und wieder zurück.
        assertEquals(l, Vorschlag.nachVorn(hinten, 1))
        // Kein freies Fach am Ende: Der letzte Textteil hängt ohne Zeit hinten an, nichts geht verloren.
        assertEquals(listOf(Teil(I, 0), Teil(0, 16_000), Teil(1)), Vorschlag.nachHinten(listOf(Teil(0, 0), Teil(1, 16_000)), 0))
        // Nach vorn geht nur an einem leeren Fach.
        assertEquals(l, Vorschlag.nachVorn(l, 1))
    }

    @Test fun soloBleibtStehenNurTextRueckt() {
        // B9, Jans Beispiel: Intro, Strophe 1, Refrain, Solo, Strophe 2, Refrain. Abschnitte im
        // Text: 0 Strophe 1, 1 Refrain, 2 Strophe 2, 3 Intro (leer), 4 Solo (leer).
        val ab = Abschnitte.zerlegen("[Strophe 1]\na\n\n[Refrain]\nr\n\n[Strophe 2]\nb\n\n[Intro]\n\n[Solo]")
        val leer = { a: Int -> show.jangregersen.buehne.lyrics.Abgleich.ohneGesang(ab, a) }
        val l = listOf(Teil(3, 0), Teil(0, 10_000), Teil(1, 20_000), Teil(4, 30_000), Teil(2, 40_000), Teil(1, 50_000))
        // Karte 2 ist doch ohne Gesang.
        val hinten = Vorschlag.nachHinten(l, 1, leer)
        assertEquals(listOf(Teil(3, 0), Teil(I, 10_000), Teil(0, 20_000), Teil(4, 30_000), Teil(1, 40_000), Teil(2, 50_000), Teil(1)), hinten)
        // "Text heraufholen" an Karte 2: alles wieder genau wie vorher, das Solo hat sich nie bewegt.
        assertEquals(l, Vorschlag.nachVorn(hinten, 1, leer))
        // Auf einem Platz ohne Gesang tut "Text ab hier" nichts.
        assertEquals(l, Vorschlag.nachHinten(l, 3, leer))
    }

    @Test fun labelsOhneGesang() {
        listOf("Intro", "Intrs", "Instr.", "INST", "INSTR,", "Instrumental", "Solo", "Outro", "END", "EN>D", "ENDING").forEach { assertTrue(it, Vorschlag.ohneGesang(it)) }
        listOf("Vers", "VERS", "Chorus", "Bridge", "Tag", "OURTO").forEach { assertTrue(it, !Vorschlag.ohneGesang(it)) }
    }

    @Test fun teilTeilen() {
        val text = "[Strophe 1]\na\nb\n\nc\nd\n\n[Refrain]\ne"
        val neu = Abschnitte.zerlegen(Texte.teilen(text, 0, 2))
        assertEquals(listOf("Strophe 1", "Strophe 2", "Refrain"), neu.map { it.name })
        assertEquals(listOf("a", "b"), neu[0].zeilen)
        assertEquals(listOf("c", "d"), neu[1].zeilen)
        assertEquals(text, Texte.teilen(text, 0, 0))   // vor der ersten Zeile gibt es nichts zu teilen
        assertEquals(text, Texte.teilen(text, 0, 9))
    }

    /** Ganzer Weg: holen, am Laptop ändern, senden, Kompakt übernimmt, wieder holen. */
    @Test fun sendenUndWiederHolen() {
        val text = "[Strophe 1]\na\nb\n\n[Refrain]\nc\nd\n\n[Strophe 2]\ne\nf"
        // Auf dem Kompakt eingemessen: alle drei Teile mit Zeiten.
        val geraet = Bestand(listOf(
            Song(1, "Eins", pfad = "x", lyrics = text, marken = "0:1000:1000|2000,1:5000:5000|6000,2:9000:9000|10000"),
            Song(2, "Zwei", pfad = "y", mix = mapOf("Gitarre" to 7))
        ), naechsteId = 3)
        val ordner = java.nio.file.Files.createTempDirectory("werkstatt-test").toFile()
        try {
            val arbeit = Arbeit(ordner)
            arbeit.vomGeraet(BestandJson.alsJson(geraet).toString())
            // Am Laptop: Tippfehler in Strophe 2 verbessert.
            val neuText = text.replace("\ne\nf", "\ne\nF")
            arbeit.aendern(1) { it.copy(lyrics = neuText, marken = Ablauf.markenNachText(it.marken, it.lyrics, neuText)) }
            assertEquals(setOf(1L), arbeit.geaendert.toSet())

            // Der Kompakt liest eingang.json und führt zusammen.
            val post = BestandJson.eingangAus(JSONObject(arbeit.zumSenden()))
            val (dort, titel) = Abgleich.eingang(geraet, post)
            assertEquals(listOf("Eins"), titel)
            val eins = dort.song(1)!!
            assertEquals(neuText, eins.lyrics)
            val teile = Ablauf.von(eins.marken, Abschnitte.zerlegen(eins.lyrics))
            assertTrue("Strophe 1 und Refrain behalten ihre Zeiten", teile[0].eingemessen && teile[1].eingemessen)
            assertEquals(geraet.song(2), dort.song(2))   // anderer Song unberührt

            // Zweites Senden derselben Daten ändert nichts mehr.
            assertEquals(dort to emptyList<String>(), Abgleich.eingang(dort, post))

            // Wieder holen: Der Song gilt als angekommen.
            arbeit.vomGeraet(BestandJson.alsJson(dort).toString())
            assertTrue(arbeit.geaendert.isEmpty())
            assertEquals(eins, arbeit.bestand.song(1))
        } finally { ordner.deleteRecursively() }
    }

    /** 26.12.: Neu berechnete Zeiten kommen an, wenn auf dem Kompakt nur vorläufige stehen; getippte bleiben. */
    @Test fun neueZeitenErsetzenNurVorlaeufige() {
        val text = "[Strophe 1]\na\nb\n\n[Refrain]\nc\nd"
        val alt = "0:9820,1:44350"
        val neu = "0:13680:13680|18262,1:48000:48000|50000"
        val geraet = Bestand(listOf(
            Song(1, "Netz", pfad = "x", lyrics = text, marken = alt, markenVorlaeufig = true),
            Song(2, "Getippt", pfad = "y", lyrics = text, marken = alt)
        ), naechsteId = 3)
        val ordner = java.nio.file.Files.createTempDirectory("werkstatt-test").toFile()
        try {
            val arbeit = Arbeit(ordner)
            arbeit.vomGeraet(BestandJson.alsJson(geraet).toString())
            for (id in listOf(1L, 2L)) arbeit.aendern(id) { it.copy(marken = neu, markenVorlaeufig = true) }
            // Vor dem Senden holt die Werkstatt frisch: Dabei darf die neue Messung nicht verloren gehen.
            arbeit.vomGeraet(BestandJson.alsJson(geraet).toString())
            assertEquals(neu, arbeit.bestand.song(1)!!.marken)
            assertEquals(setOf(1L), arbeit.geaendert.toSet())

            val (dort, titel) = Abgleich.eingang(geraet, BestandJson.eingangAus(JSONObject(arbeit.zumSenden())))
            assertEquals(listOf("Netz"), titel)
            assertEquals(neu, dort.song(1)!!.marken)
            assertTrue(dort.song(1)!!.markenVorlaeufig)
            assertEquals(geraet.song(2), dort.song(2))

            arbeit.vomGeraet(BestandJson.alsJson(dort).toString())
            assertTrue(arbeit.geaendert.isEmpty())
        } finally { ordner.deleteRecursively() }
    }

    /** Holen, bevor der Kompakt übernommen hat: Die Laptop-Änderung bleibt offen und erhalten. */
    @Test fun holenVorDerUebernahme() {
        val geraet = Bestand(listOf(Song(1, "Eins", pfad = "x", lyrics = "[Strophe 1]\na")), naechsteId = 2)
        val ordner = java.nio.file.Files.createTempDirectory("werkstatt-test").toFile()
        try {
            val arbeit = Arbeit(ordner)
            arbeit.vomGeraet(BestandJson.alsJson(geraet).toString())
            arbeit.aendern(1) { it.copy(lyrics = "[Strophe 1]\nA") }
            arbeit.vomGeraet(BestandJson.alsJson(geraet).toString())
            assertEquals(setOf(1L), arbeit.geaendert.toSet())
            assertEquals("[Strophe 1]\nA", arbeit.bestand.song(1)!!.lyrics)
            // Auch nach Neustart der Werkstatt noch offen.
            assertEquals(setOf(1L), Arbeit(ordner).geaendert.toSet())
        } finally { ordner.deleteRecursively() }
    }

    // ── B11: Gigs am Laptop, Regel "Mudita schützen" ──────────────────────────
    private val gigSongs = listOf(Song(1, "Eins", pfad = "x"), Song(2, "Zwei", pfad = "y"))
    private val bar = show.jangregersen.buehne.daten.Gig(10, "Bar", 0, listOf(show.jangregersen.buehne.daten.SetListe(11, "Set 1", listOf(show.jangregersen.buehne.daten.Eintrag(1)))))
    private fun mudita(vararg g: show.jangregersen.buehne.daten.Gig) = BestandJson.alsJson(Bestand(gigSongs, g.toList(), naechsteId = 20)).toString()

    private fun mitArbeit(f: (Arbeit, java.io.File) -> Unit) {
        val ordner = java.nio.file.Files.createTempDirectory("werkstatt-gig").toFile()
        try { f(Arbeit(ordner), ordner) } finally { ordner.deleteRecursively() }
    }

    @Test fun gigAmLaptopUeberstehtHolenWennMuditaUnveraendert() = mitArbeit { a, ordner ->
        a.vomGeraet(mudita(bar))
        a.gigAendern(10) { g, _ -> g.copy(name = "Bar Eriksson") }
        a.vomGeraet(mudita(bar))
        assertEquals("Bar Eriksson", a.bestand.gig(10)!!.name)
        assertEquals(setOf(10L), a.gigsGeaendert.keys)
        // Auch nach Neustart der Werkstatt mit derselben Basis.
        assertEquals(a.gigsGeaendert, Arbeit(ordner).gigsGeaendert)
    }

    @Test fun amMuditaGeaendertGewinntDerMudita() = mitArbeit { a, ordner ->
        a.vomGeraet(mudita(bar))
        a.gigAendern(10) { g, _ -> g.copy(name = "Laptop") }
        a.vomGeraet(mudita(bar.copy(name = "Am Mudita")))
        assertEquals("Am Mudita", a.bestand.gig(10)!!.name)
        assertTrue(a.gigsGeaendert.isEmpty())
        assertEquals(1, a.gigKonflikte.size)
        // Die Laptop-Fassung ist nicht verloren.
        assertTrue(java.io.File(ordner, "sicherungen").listFiles()!!.any { it.name.startsWith("laptop-gig-") && it.readText().contains("Laptop") })
        // „Abgleichen“ holt gleich noch einmal: Gemeldet wird der Konflikt trotzdem, und nur einmal.
        a.vomGeraet(mudita(bar.copy(name = "Am Mudita")))
        assertEquals(1, a.konflikteNehmen().size)
        assertTrue(a.konflikteNehmen().isEmpty())
    }

    @Test fun gespieltAmMuditaZaehltNichtAlsAenderung() = mitArbeit { a, _ ->
        a.vomGeraet(mudita(bar))
        a.gigAendern(10) { g, _ -> g.copy(name = "Laptop") }
        val gespielt = bar.copy(sets = listOf(bar.sets[0].copy(eintraege = listOf(show.jangregersen.buehne.daten.Eintrag(1, gespielt = true)))))
        a.vomGeraet(mudita(gespielt))
        assertEquals("Laptop", a.bestand.gig(10)!!.name)
        assertTrue(a.bestand.gig(10)!!.sets[0].eintraege[0].gespielt)
    }

    @Test fun neuerGigHatVorlaeufigeNummernUndGehtMit() = mitArbeit { a, _ ->
        a.vomGeraet(mudita(bar))
        val id = a.gigAendern(null) { g, neueId -> g.copy(name = "Hochzeit", sets = listOf(show.jangregersen.buehne.daten.SetListe(neueId(), "Set 1"))) }
        assertTrue(id < 0)
        val g = a.bestand.gig(id)!!
        assertTrue(g.sets[0].id < 0 && g.sets[0].id != id)
        assertEquals(setOf(id), a.gigsGeaendert.keys)
        assertNull(a.gigsGeaendert[id])
        val gesendet = BestandJson.eingangGigsAus(JSONObject(a.zumSenden()))
        assertEquals(listOf("Hochzeit"), gesendet.map { it.gig?.name })
        // Wieder gelöscht, bevor es raus war: nichts mehr zu senden.
        a.gigAendern(id) { _, _ -> null }
        assertTrue(a.gigsGeaendert.isEmpty())
    }

    @Test fun gesendetUndUebernommenIstErledigt() = mitArbeit { a, _ ->
        a.vomGeraet(mudita(bar))
        a.gigAendern(null) { g, neueId -> g.copy(name = "Hochzeit", sets = listOf(show.jangregersen.buehne.daten.SetListe(neueId(), "Set 1"))) }
        a.zumSenden(); a.gigsGesendet(false)
        // Noch nicht übernommen: Laptop-Stand bleibt sichtbar.
        a.vomGeraet(mudita(bar), eingangOffen = true)
        assertTrue(a.bestand.gigs.any { it.name == "Hochzeit" })
        // Jetzt hat der Mudita ihn mit echter Nummer: kein doppelter Gig am Laptop.
        a.vomGeraet(mudita(bar, show.jangregersen.buehne.daten.Gig(20, "Hochzeit", 0, listOf(show.jangregersen.buehne.daten.SetListe(21, "Set 1")))))
        assertEquals(listOf("Bar", "Hochzeit"), a.bestand.gigs.map { it.name })
        assertTrue(a.gigsGeaendert.isEmpty() && a.gigsGesendet.isEmpty())
    }

    // ── 1.1.2027: nichts geht zwischen Laptop und Mudita verloren ─────────────
    private fun neuerGig(a: Arbeit, name: String) =
        a.gigAendern(null) { g, neueId -> g.copy(name = name, sets = listOf(show.jangregersen.buehne.daten.SetListe(neueId(), "Set 1"))) }

    /** Jan baut am Laptop weiter, während die Sendung noch auf dem Mudita wartet, und startet die Werkstatt neu. */
    @Test fun weiterbauenWaehrendDieSendungWartet() = mitArbeit { a, ordner ->
        a.vomGeraet(mudita(bar))
        a.gigAendern(10) { g, _ -> g.copy(name = "Eins") }
        a.zumSenden(); a.gigsGesendet(false)
        a.gigAendern(10) { g, _ -> g.copy(name = "Zwei") }
        val b = Arbeit(ordner)
        b.vomGeraet(mudita(bar), eingangOffen = true)
        assertEquals("Zwei", b.bestand.gig(10)!!.name)
        // Der Mudita hat übernommen, was gesendet war: Der Rest bleibt offen und passt auf seinen Stand.
        val dort = mudita(bar.copy(name = "Eins"))
        b.vomGeraet(dort)
        assertEquals("Zwei", b.bestand.gig(10)!!.name)
        assertTrue(b.gigKonflikte.isEmpty() && b.gigsGesendet.isEmpty())
        val post = BestandJson.eingangGigsAus(JSONObject(b.zumSenden()))
        val danach = show.jangregersen.buehne.daten.GigAbgleich.uebernehmen(BestandJson.ausJson(JSONObject(dort)), post).bestand
        assertEquals(listOf("Zwei"), danach.gigs.map { it.name })
    }

    /** Weitergebaut wird auch, während [Arbeit.zumSenden] gerade unterwegs ist und der Mudita sofort übernimmt. */
    @Test fun weiterbauenWaehrendGesendetWird() = mitArbeit { a, _ ->
        a.vomGeraet(mudita(bar))
        a.gigAendern(10) { g, _ -> g.copy(name = "Eins") }
        a.zumSenden()
        a.gigAendern(10) { g, _ -> g.copy(name = "Zwei") }
        a.gigsGesendet(true)
        a.vomGeraet(mudita(bar.copy(name = "Eins")))
        assertEquals("Zwei", a.bestand.gig(10)!!.name)
        assertEquals(setOf(10L), a.gigsGeaendert.keys)
        assertTrue(a.gigKonflikte.isEmpty())
    }

    /** Ein neuer Gig bekommt am Mudita echte Nummern. Was Jan inzwischen dazugebaut hat, hängt danach am richtigen Gig. */
    @Test fun neuerGigWeitergebautBekommtDieEchtenNummern() = mitArbeit { a, _ ->
        a.vomGeraet(mudita(bar))
        val id = neuerGig(a, "Hochzeit")
        a.zumSenden(); a.gigsGesendet(false)
        a.gigAendern(id) { g, neueId -> g.copy(sets = g.sets + show.jangregersen.buehne.daten.SetListe(neueId(), "Set 2")) }
        a.vomGeraet(mudita(bar, show.jangregersen.buehne.daten.Gig(20, "Hochzeit", 0, listOf(show.jangregersen.buehne.daten.SetListe(21, "Set 1")))))
        val g = a.bestand.gigs.single { it.name == "Hochzeit" }
        assertEquals(listOf(20L, 21L), listOf(g.id, g.sets[0].id))
        assertTrue(g.sets[1].name == "Set 2" && g.sets[1].id < 0)
        assertEquals(setOf(20L), a.gigsGeaendert.keys)
        assertTrue(a.gigsGeaendert[20] != null && a.gigKonflikte.isEmpty())
    }

    /** Gelöscht, während die Sendung unterwegs war: Der Gig verschwindet auch am Mudita, und ein zweiter neuer heißt nicht wie er. */
    @Test fun neuerGigGeloeschtWaehrendErUnterwegsIst() = mitArbeit { a, _ ->
        a.vomGeraet(mudita(bar))
        val eins = neuerGig(a, "Hochzeit")
        a.zumSenden(); a.gigsGesendet(false)
        a.gigAendern(eins) { _, _ -> null }
        val zwei = neuerGig(a, "Kneipe")
        assertTrue(zwei != eins && a.bestand.gig(zwei)!!.sets[0].id !in listOf(eins, zwei))
        val dort = mudita(bar, show.jangregersen.buehne.daten.Gig(20, "Hochzeit", 0, listOf(show.jangregersen.buehne.daten.SetListe(21, "Set 1"))))
        a.vomGeraet(dort)
        assertEquals(listOf("Bar", "Kneipe"), a.bestand.gigs.map { it.name })
        val post = BestandJson.eingangGigsAus(JSONObject(a.zumSenden()))
        val danach = show.jangregersen.buehne.daten.GigAbgleich.uebernehmen(BestandJson.ausJson(JSONObject(dort)), post).bestand
        assertEquals(setOf("Bar", "Kneipe"), danach.gigs.map { it.name }.toSet())
    }

    /** Fehlt die Arbeitskopie, hieße jeder offene Gig sonst „am Laptop gelöscht“. */
    @Test fun ohneArbeitskopieLoeschtAbgleichenNichts() = mitArbeit { a, ordner ->
        a.vomGeraet(mudita(bar))
        a.gigAendern(10) { g, _ -> g.copy(name = "Laptop") }
        ordner.listFiles()!!.filter { it.name.startsWith("bestand.json") }.forEach { it.delete() }
        val b = Arbeit(ordner)
        b.vomGeraet(mudita(bar))
        assertEquals(listOf("Bar"), b.bestand.gigs.map { it.name })
        assertEquals(0, b.offen())
    }

    /** Am Laptop nur den Kapo geändert, am Mudita inzwischen neu eingemessen: beides gilt. */
    @Test fun neuEingemessenAmMuditaBleibtBeiKapoVomLaptop() = mitArbeit { a, _ ->
        val text = "[Strophe 1]\na\n\n[Refrain]\nb"
        val alt = Song(1, "Eins", pfad = "x", lyrics = text, marken = "0:1000,1:5000", kapo = 2)
        a.vomGeraet(muditaJson(alt))
        a.aendern(1) { it.copy(kapo = 3) }
        val dort = alt.copy(marken = "0:1500,1:6000")
        a.vomGeraet(muditaJson(dort))
        assertEquals(listOf(3, "0:1500,1:6000"), a.bestand.song(1)!!.let { listOf(it.kapo, it.marken) })
        val (danach, _) = Abgleich.eingang(Bestand(listOf(dort)), BestandJson.eingangAus(JSONObject(a.zumSenden())))
        assertEquals(listOf(3, "0:1500,1:6000"), danach.song(1)!!.let { listOf(it.kapo, it.marken) })
    }

    /** 60 Kopien im 5-Minuten-Takt reichten nur fünf Stunden zurück, und eine von Hand benannte Kopie stand immer oben. */
    @Test fun sicherungenBehaltenJedenTag() = mitArbeit { a, ordner ->
        val s = java.io.File(ordner, "sicherungen").apply { mkdirs() }
        fun da() = s.list()!!.filter { it.startsWith("mudita-") }.toSet()
        java.io.File(s, "mudita-vor-abgleich-20261225-235635.json").writeText("x")
        for (tag in 20261228..20261231) for (min in 10..40) java.io.File(s, "mudita-$tag-12${min}00.json").writeText("x")
        a.vomGeraet(mudita(bar))
        val danach = da()
        // Die neuesten 60, der letzte Stand der beiden Tage davor und die von Hand benannte.
        assertEquals(63, danach.size)
        assertTrue(danach.containsAll(listOf("mudita-vor-abgleich-20261225-235635.json", "mudita-20261228-124000.json", "mudita-20261229-124000.json")))
        assertEquals(danach.filter { "vor" !in it }.max(), a.muditaSicherungen().first().name)
        // Derselbe Stand noch einmal: keine neue Kopie.
        a.vomGeraet(mudita(bar))
        assertEquals(danach, da())
    }

    /** Ein neuer Export mit gleicher Länge ist auf das Byte genauso groß wie der alte. */
    @Test fun neuerExportMitGleicherGroesse() {
        fun m(g: Long, z: Long) = NeueSongs.Musik(g, z)
        val laptop = mapOf("A.wav" to m(100, 5000), "B.wav" to m(100, 5000), "C.wav" to m(90, 5000), "Notiz.txt" to m(1, 5000))
        val dort = NeueSongs.statLesen("100|4000|a.wav\n100|4999|B.wav\n80|1|C.wav\n1|1|Notiz.txt\n")
        assertEquals(listOf("A.wav"), NeueSongs.verdaechtig(laptop, dort))
        fun staende(anders: Set<String>) =
            NeueSongs.vergleichen(laptop.map { it.key to it.value.groesse }, Bestand(), dort.mapValues { it.value.groesse }, anders).associate { it.name to it.stand }
        assertEquals(mapOf("A.wav" to NeueSongs.Stand.ANDERS, "B.wav" to NeueSongs.Stand.GLEICH, "C.wav" to NeueSongs.Stand.ANDERS), staende(setOf("A.wav")))
        assertEquals(NeueSongs.Stand.GLEICH, staende(emptySet())["A.wav"])
    }

    @Test fun pruefsummeUndHalbFertigerExport() {
        val ordner = java.nio.file.Files.createTempDirectory("werkstatt-musik").toFile()
        try {
            val fertig = java.io.File(ordner, "Fertig.wav").apply { writeText("abc") }
            val abc = "900150983cd24fb0d6963f7d28e17f72"
            assertEquals(abc, NeueSongs.md5(fertig))
            assertEquals(mapOf("You Can't Judge.wav" to abc), NeueSongs.md5Lesen("$abc  You Can't Judge.wav\nmd5sum: x: No such file or directory\n"))
            val waechst = java.io.File(ordner, "Waechst.wav").apply { writeText("a") }
            val t = Thread { Thread.sleep(150); waechst.appendText("bc") }.apply { start() }
            assertEquals(listOf(waechst), NeueSongs.wirdGeschrieben(listOf(fertig, waechst), 600))
            t.join()
            assertEquals(emptyList<java.io.File>(), NeueSongs.wirdGeschrieben(listOf(fertig, waechst), 50))
        } finally { ordner.deleteRecursively() }
    }

    // ── B12: neue Songs vom Laptop ────────────────────────────────────────────
    private val pfadPerfect = "content://com.android.externalstorage.documents/tree/primary%3AMusic%2FBacking%20Tracks%2FNothingphone/document/primary%3AMusic%2FBacking%20Tracks%2FNothingphone%2FPerfect%20K1.wav"

    @Test fun muditaOrdnerUndDateinameAusDemSongPfad() {
        val b = Bestand(listOf(Song(1, "Perfect", pfad = pfadPerfect), Song(2, "Spuren", pfad = "content://x/tree/abc||Country Roads")))
        assertEquals("/sdcard/Music/Backing Tracks/Nothingphone", NeueSongs.muditaOrdner(b))
        assertEquals("Perfect K1.wav", NeueSongs.dateiname(pfadPerfect))
        assertNull(NeueSongs.dateiname("content://x/tree/abc||Country Roads"))
        assertEquals(NeueSongs.STANDARD_ORDNER, NeueSongs.muditaOrdner(Bestand()))
    }

    @Test fun laptopGegenMuditaVergleichen() {
        val b = Bestand(listOf(Song(1, "Perfect", pfad = pfadPerfect)))
        val laptop = listOf("Perfect K1.wav" to 100L, "Neu.wav" to 50L, "Gleich.wav" to 7L, "notizen.txt" to 1L)
        val mudita = NeueSongs.statLesen("120|1000|Perfect K1.wav\n7|5|./Gleich.wav\nkaputt\n").mapValues { it.value.groesse }
        val r = NeueSongs.vergleichen(laptop, b, mudita).associateBy { it.name }
        assertEquals(setOf("Perfect K1.wav", "Neu.wav", "Gleich.wav"), r.keys)
        // Perfect wurde neu exportiert (andere Größe), das zeigt die Werkstatt als "anders".
        assertEquals(NeueSongs.Stand.ANDERS, r["Perfect K1.wav"]!!.stand)
        assertEquals("Perfect", r["Perfect K1.wav"]!!.titel)
        assertEquals(NeueSongs.Stand.NEU, r["Neu.wav"]!!.stand)
        assertEquals(NeueSongs.Stand.GLEICH, r["Gleich.wav"]!!.stand)
        // Ohne Mudita: bekannt oder neu, mehr lässt sich nicht sagen.
        val ohne = NeueSongs.vergleichen(laptop, b, null).associateBy { it.name }
        assertEquals(NeueSongs.Stand.UNBEKANNT, ohne["Perfect K1.wav"]!!.stand)
        assertEquals(NeueSongs.Stand.NEU, ohne["Neu.wav"]!!.stand)
    }

    // ── 11.12.: ein Knopf „Abgleichen“ ──────────────────────────────────────────
    @Test fun abgleichPlanFindetAuchDateienDieTrikTrakNieEingelesenHat() {
        val b = Bestand(listOf(Song(1, "Perfect", pfad = pfadPerfect)))
        val laptop = listOf("Perfect K1.wav" to 100L, "Neu.wav" to 50L, "Schon drauf.wav" to 7L)
        // "Schon drauf.wav" liegt mit gleicher Größe auf dem Mudita, TrikTrak hat aber keinen Song dazu (11.12.).
        val p = NeueSongs.plan(NeueSongs.vergleichen(laptop, b, mapOf("Perfect K1.wav" to 120L, "Schon drauf.wav" to 7L)))
        assertEquals(listOf("Neu.wav", "Perfect K1.wav"), p.kopieren)
        assertEquals(listOf("Neu", "Schon drauf"), p.neu)
        assertEquals(listOf("Perfect"), p.fassungen)
        assertTrue(p.einlesen)
        // Alles gleich und bekannt: nichts zu tun.
        val gleich = NeueSongs.plan(NeueSongs.vergleichen(listOf("Perfect K1.wav" to 100L), b, mapOf("Perfect K1.wav" to 100L)))
        assertEquals(NeueSongs.Plan(emptyList(), emptyList(), emptyList()), gleich)
        assertTrue(!gleich.einlesen)
    }

    /** 1.1.2027 (Jan: „kein speicherplatz auf n mudita“): vorher sagen, wenn neue Songs nicht mehr draufpassen. */
    @Test fun platzAufDemMudita() {
        // So antwortet der echte Mudita (1.1.2027), dahinter die Dateiliste von TrikTrak.
        assertEquals(1_027_552L * 4096, NeueSongs.freiLesen("bestand.json\nfrei=1027552 4096\n"))
        assertNull(NeueSongs.freiLesen("bestand.json\nstat: not found\n"))
        assertNull(NeueSongs.platzFehlt(40_000_000, 4_200_000_000))
        // 300 MB bleiben immer frei.
        assertNull(NeueSongs.platzFehlt(40_000_000, 340_000_000))
        assertEquals("Auf dem Mudita ist zu wenig Platz: Die Songs brauchen 40 MB, frei sind 285 MB. Es wurde nichts kopiert. " +
            "Am meisten bringt es, auf dem Mudita geladene Podcasts und Hörbücher zu löschen.", NeueSongs.platzFehlt(40_000_000, 285_000_000))
        // Nichts zu kopieren oder nicht zu erfahren: kein Hindernis.
        assertNull(NeueSongs.platzFehlt(0, 1_000_000)); assertNull(NeueSongs.platzFehlt(40_000_000, null))
        assertEquals("4,2 GB", NeueSongs.menge(4_208_852_992))
        assertEquals("Alles gleich mit dem Mudita. Auf dem Mudita sind nur noch 285 MB frei.", stand().copy(frei = 285_000_000).satz())
        assertEquals("Alles gleich mit dem Mudita.", stand().copy(frei = 4_200_000_000).satz())
    }

    private val nichts = NeueSongs.Plan(emptyList(), emptyList(), emptyList())
    private fun stand(mudita: Boolean = true, testmodus: Boolean = false, wartet: Boolean = false, songs: Int = 0, gigs: Int = 0,
                      plan: NeueSongs.Plan = nichts, geholtAm: Long = 0) = Abgleichstand(mudita, testmodus, wartet, songs, gigs, plan, geholtAm)

    @Test fun abgleichKastenSagtInEinemSatzWasAnsteht() {
        val neu = NeueSongs.Plan(listOf("Karma Police.wav"), listOf("Karma Police", "Take Me to Church"), listOf("Bitter Sweet Symphony"))
        val s = stand(songs = 1, gigs = 2, plan = neu)
        assertEquals("offen", s.art)
        assertEquals("Bereit zum Abgleichen: 2 neue Songs: Karma Police, Take Me to Church, neue Fassung von Bitter Sweet Symphony, " +
            "1 geänderter Song, 2 geänderte Gigs.", s.satz())
        // Mehr als drei Titel werden abgekürzt.
        val viele = stand(plan = NeueSongs.Plan(emptyList(), listOf("A", "B", "C", "D"), emptyList())).satz()
        assertEquals("Bereit zum Abgleichen: 4 neue Songs: A, B, C ….", viele)
        assertEquals("offen", stand(wartet = true).art)
    }

    @Test fun abgleichKastenWarntBeiTestmodusUndOhneMudita() {
        val t = stand(testmodus = true, songs = 3)
        assertEquals("warnung", t.art)
        assertEquals(Abgleichstand.TESTMODUS, t.satz())
        assertTrue(!t.kann)
        val aus = stand(mudita = false, testmodus = true, songs = 1)
        assertEquals("aus", aus.art)
        assertTrue(!aus.kann)
        assertEquals("Mudita nicht angeschlossen. Bereit liegen: 1 geänderter Song. Kabel dran und entsperren, dann „Abgleichen“.", aus.satz())
        assertEquals("Mudita nicht angeschlossen. Kabel dran und entsperren, dann „Abgleichen“.", stand(mudita = false).satz())
    }

    @Test fun abgleichKastenAllesGleichMitUhrzeit() {
        val zone = java.time.ZoneId.systemDefault()
        val jetzt = java.time.LocalDateTime.of(2026, 12, 11, 15, 0).atZone(zone).toInstant().toEpochMilli()
        val heute = java.time.LocalDateTime.of(2026, 12, 11, 14, 45).atZone(zone).toInstant().toEpochMilli()
        val gestern = java.time.LocalDateTime.of(2026, 12, 10, 9, 30).atZone(zone).toInstant().toEpochMilli()
        val s = stand(geholtAm = heute)
        assertEquals("gut", s.art)
        assertTrue(s.kann)
        assertEquals("Alles gleich mit dem Mudita (abgeglichen heute 14:45).", s.satz(jetzt))
        assertEquals("10.12. 09:30", Abgleichstand.wann(gestern, jetzt))
        assertEquals("Alles gleich mit dem Mudita.", stand().satz(jetzt))
    }

    /** Datei `papierkorb.json` auf dem Mudita (1.1.2027): Gelöschtes übersteht Schreiben und Lesen ganz, ein kaputter Eintrag nimmt die anderen nicht mit. */
    @Test fun papierkorbSchreibenUndLesen() {
        val song = Song(7, "Jolene", "Dolly", 110, "Am", 2, 3, "musik/Jolene.wav", 191_000, "[Strophe]\nZeile", mix = mapOf("Bass" to 8), pauseSek = 60, notiz = "leise")
        val set = SetListe(11, "Set 1", listOf(Eintrag(7, true), Eintrag(8)), automatik = false)
        val korb = listOf(
            Geloescht(3000, gig = Gig(1, "Neujahr", 20819, listOf(set, SetListe(12, "Set 2")), autoWeiter = false)),
            Geloescht(2000, gig = Gig(2, "Probe", 0, listOf(set)), platz = 2),
            Geloescht(1000, song = song, stellen = listOf(Stelle(11, 0, true), Stelle(21, 4)))
        )
        val text = BestandJson.korbJson(korb).toString()
        assertEquals(korb, BestandJson.korbAus(JSONObject(text)))
        val kaputt = JSONObject(text).apply { getJSONArray("geloescht").getJSONObject(1).getJSONObject("gig").remove("id") }
        assertEquals(listOf(korb[0], korb[2]), BestandJson.korbAus(kaputt))
        assertEquals(emptyList<Geloescht>(), BestandJson.korbAus(BestandJson.korbJson(emptyList())))
    }

    @Test fun shellTextHaeltApostrophUndLeerzeichen() {
        assertEquals("'/sdcard/Music/Can'\\''t judge a book K0.wav'", Geraet.shText("/sdcard/Music/Can't judge a book K0.wav"))
    }
}
