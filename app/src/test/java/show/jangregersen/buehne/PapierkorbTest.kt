package show.jangregersen.buehne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import show.jangregersen.buehne.daten.*
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.random.Random

/** 1.1.2027 (Jan: „dass da nichts verschwinden kann auf mysteriöse Art und Weise“). */
class PapierkorbTest {
    private fun song(id: Long) = Song(id, "Song $id", pfad = "musik/$id.wav", lyrics = "Text $id", kapo = (id % 5).toInt(), pauseSek = 60)
    private fun set(id: Long, vararg songs: Long, gespielt: Set<Long> = emptySet()) = SetListe(id, "Set $id", songs.map { Eintrag(it, it in gespielt) }, automatik = id % 2 == 0L)

    private val b = Bestand(
        songs = (1L..12L).map { song(it) },
        gigs = listOf(
            Gig(100, "Neujahr", 20819, listOf(set(101, 1, 2, 3, gespielt = setOf(1)), set(102, 4, 5), set(103, 6, 7, 8)), autoWeiter = false),
            Gig(200, "Probe", 0, listOf(set(201, 3, 9)))
        ),
        naechsteId = 300
    )

    private fun Bestand.geordnet() = copy(songs = songs.sortedBy { it.id }, gigs = gigs.sortedBy { it.id })
    private fun weg(alt: Bestand, neu: Bestand) = verschwunden(alt, neu, 1000)

    @Test fun gigKommtMitAllemZurueck() {
        val ohne = b.ohneGig(100)
        val g = weg(b, ohne).single()
        assertEquals("Neujahr", g.name); assertEquals("Gig · 3 Sets · 8 Songs", g.art())
        assertFalse(ohne.hat(g))
        assertEquals(b.geordnet(), ohne.zurueckgeholt(g).geordnet())
    }

    @Test fun setKommtAnSeinenPlatz() {
        val ohne = b.ohneSet(102)
        val g = weg(b, ohne).single()
        assertEquals("Set 102", g.name); assertEquals("Set aus „Neujahr“ · 2 Songs", g.art())
        assertEquals(b, ohne.zurueckgeholt(g))
    }

    @Test fun songKommtInAlleSetsZurueck() {
        val ohne = b.ohneSong(3)
        val g = weg(b, ohne).single()
        assertEquals("Song 3", g.name); assertEquals("Song", g.art())
        assertEquals(listOf(Stelle(101, 2), Stelle(201, 0)), g.stellen)
        assertEquals(b.geordnet(), ohne.zurueckgeholt(g).geordnet())
        // Der Haken von vorher ist auch wieder da.
        assertEquals(b.geordnet(), b.ohneSong(1).let { o -> o.zurueckgeholt(weg(b, o).single()) }.geordnet())
    }

    @Test fun zweiterTippAendertNichtsMehr() {
        val ohne = b.ohneGig(200)
        val g = weg(b, ohne).single()
        val da = ohne.zurueckgeholt(g)
        assertTrue(da.hat(g)); assertEquals(da, da.zurueckgeholt(g))
    }

    /** Jan hat nach dem Löschen weitergebaut: Seine neue Aufteilung bleibt. */
    @Test fun wasInzwischenGebautIstGehtVor() {
        val ohne = b.ohneSet(102)
        val g = weg(b, ohne).single()
        val umgebaut = ohne.songsHinzufuegen(103, listOf(4))
        val da = umgebaut.zurueckgeholt(g)
        assertEquals(listOf(5L), da.set(102)!!.eintraege.map { it.songId })
        assertEquals(listOf(6L, 7L, 8L, 4L), da.set(103)!!.eintraege.map { it.songId })
        assertEquals(emptyList<String>(), ausSetsGenommen(umgebaut, da))
    }

    @Test fun erstDasSetDannDerGigGeloescht() {
        val ohneSet = b.ohneSet(102); val set = weg(b, ohneSet).single()
        val ohneGig = ohneSet.ohneGig(100); val gig = weg(ohneSet, ohneGig).single()
        // In beiden Reihenfolgen steht am Ende der ganze Gig wieder da.
        assertEquals(b.geordnet(), ohneGig.zurueckgeholt(gig).zurueckgeholt(set).geordnet())
        val nurSet = ohneGig.zurueckgeholt(set)
        assertEquals("Neujahr", nurSet.gigVonSet(102)?.name); assertFalse(nurSet.hat(gig))
        assertEquals(b.gig(100)!!.sets.toSet(), nurSet.zurueckgeholt(gig).gig(100)!!.sets.toSet())
    }

    @Test fun geloeschterSongFehltImZurueckgeholtenGig() {
        val ohneGig = b.ohneGig(100); val g = weg(b, ohneGig).single()
        val da = ohneGig.ohneSong(5).zurueckgeholt(g)
        assertEquals(listOf(4L), da.set(102)!!.eintraege.map { it.songId })
    }

    @Test fun neuEingeleseneDateiGiltAlsWiederDa() {
        val ohne = b.ohneSong(3); val g = weg(b, ohne).single()
        assertTrue(ohne.mitSong(song(3).copy(id = 301)).hat(g))
    }

    @Test fun korbMerktSichDasNeuesteZuerst() {
        val eins = b.ohneGig(200); var korb = emptyList<Geloescht>().mit(verschwunden(b, eins, 1000), b)
        val zwei = eins.ohneSong(12); korb = korb.mit(verschwunden(eins, zwei, 2000), eins)
        assertEquals(listOf("Song 12", "Probe"), korb.map { it.name })
        // „Probe“ zurückgeholt und wieder gelöscht: steht nur einmal da.
        val drei = zwei.zurueckgeholt(korb[1])
        val vier = drei.ohneGig(200); korb = korb.mit(verschwunden(drei, vier, 3000), drei)
        assertEquals(listOf("Probe" to 3000L, "Song 12" to 2000L), korb.map { it.name to it.zeit })
        var voll = korb
        repeat(150) { voll = voll.mit(listOf(Geloescht(4000L + it, gig = Gig(1000L + it, "Gig $it"))), vier) }
        assertEquals(Geloescht.HOECHSTENS, voll.size); assertEquals("Gig 149", voll.first().name)
    }

    @Test fun inDerListeStehtNurWasFehltUndNichtZuAltIst() {
        val tag = 86_400_000L
        val ohne = b.ohneGig(200).ohneSong(12)
        val korb = listOf(Geloescht(40 * tag, gig = b.gig(200)), Geloescht(40 * tag, song = song(1)), Geloescht(9 * tag, song = song(12)))
        assertEquals(listOf("Probe"), korb.zumZurueckholen(ohne, 40 * tag).map { it.name })
        // Ging die Uhr beim Löschen vor, steht es trotzdem da.
        assertEquals(listOf("Probe", "Song 12"), korb.zumZurueckholen(ohne, 20 * tag).map { it.name })
    }

    @Test fun uhrzeitInWorten() {
        val jetzt = LocalDateTime.of(2027, 1, 1, 15, 0)
        fun am(t: LocalDateTime) = Geloescht(t.toInstant(ZoneOffset.UTC).toEpochMilli()).wann(jetzt, ZoneOffset.UTC)
        assertEquals("heute 13:08", am(LocalDateTime.of(2027, 1, 1, 13, 8)))
        assertEquals("gestern 22:05", am(LocalDateTime.of(2026, 12, 31, 22, 5)))
        assertEquals("28.12. 09:15", am(LocalDateTime.of(2026, 12, 28, 9, 15)))
    }

    /**
     * Der Beweis zur Frage, ob etwas von selbst verschwinden kann: alles, was die App mit Sets und Songs macht, in
     * zufälliger Folge. Nur „−“ und die drei Löschen-Knöpfe nehmen etwas weg, und genau das Verlangte.
     */
    @Test fun nichtsVerschwindetOhneLoeschen() {
        repeat(300) { lauf ->
            val r = Random(lauf)
            var jetzt = b
            val korb = mutableListOf<Geloescht>()
            repeat(120) { schritt ->
                val gig = jetzt.gigs.randomOrNull(r); val set = gig?.sets?.randomOrNull(r); val song = jetzt.songs.random(r).id
                val drin = set?.eintraege?.randomOrNull(r)?.songId
                val wo = "Lauf $lauf, Schritt $schritt"
                if (gig != null && set != null && r.nextInt(8) > 0) {
                    val ziel = set.id
                    val neu = when (r.nextInt(15)) {
                        0 -> jetzt.songsHinzufuegen(ziel, listOf(song, jetzt.songs.random(r).id))
                        1 -> jetzt.dazu(ziel, song, drin)
                        2 -> jetzt.einfuegenNach(ziel, song, drin)
                        3 -> jetzt.verschieben(ziel, drin ?: song, set.eintraege.randomOrNull(r)?.songId)
                        4 -> jetzt.verschieben(ziel, song, null)
                        5 -> jetzt.schieben(ziel, drin ?: song, if (r.nextBoolean()) 1 else -1)
                        6 -> jetzt.setSchieben(gig.id, ziel, if (r.nextBoolean()) 1 else -1)
                        7 -> jetzt.hakenWeg(gig.id, if (r.nextBoolean()) null else setOf(song))
                        8 -> jetzt.gespieltZuruecksetzen(ziel)
                        9 -> jetzt.eintragAendern(ziel, song) { it.copy(gespielt = true) }
                        10 -> jetzt.automatikUmschalten(ziel)
                        11 -> jetzt.songAendern(song) { it.copy(pauseSek = 30) }
                        12 -> jetzt.gigAendern(gig.id) { it.copy(name = "Neu", autoWeiter = !it.autoWeiter) }
                        13 -> jetzt.einmalProGig()
                        else -> jetzt.mitGig(gig.kopie(1000L + schritt, "Kopie", 0) { 5000L + lauf * 1000L + schritt * 10L + r.nextInt(10) }.let { k -> k.copy(sets = k.sets.distinctBy { it.id }) })
                    }
                    assertEquals(wo, emptyList<Geloescht>(), verschwunden(jetzt, neu, 0)); assertEquals(wo, emptyList<String>(), ausSetsGenommen(jetzt, neu))
                    jetzt = neu
                    if (drin != null && jetzt.set(ziel)!!.hat(drin) && r.nextInt(4) == 0) {
                        // „−“ und gleich wieder „+“: alles wie vorher.
                        val raus = jetzt.set(ziel)!!.zeilen(null, null, null, emptyList()).rausMerken(ziel, drin)
                        val ohne = jetzt.ausSetNehmen(ziel, drin)
                        assertEquals(wo, emptyList<Geloescht>(), verschwunden(jetzt, ohne, 0)); assertEquals(wo, 1, ausSetsGenommen(jetzt, ohne).size)
                        assertEquals(wo, jetzt, ohne.wiederRein(ziel, drin, listOf(raus)))
                    }
                } else {
                    val neu = when (r.nextInt(3)) { 0 -> jetzt.ohneSong(song); 1 -> jetzt.ohneSet(set?.id ?: 0); else -> jetzt.ohneGig(gig?.id ?: 0) }
                    val weg = verschwunden(jetzt, neu, 0)
                    assertTrue(wo, weg.size <= 1)
                    weg.forEach { assertEquals(wo, jetzt.geordnet(), neu.zurueckgeholt(it).geordnet()) }
                    if (jetzt.songs.size > 4) { korb += weg; jetzt = neu }
                }
            }
            // Am Ende alles zurück: jeder Gig, jedes Set und jeder Song, den es je gab, steht wieder da.
            korb.asReversed().forEach { jetzt = jetzt.zurueckgeholt(it) }
            korb.forEach { assertTrue("Lauf $lauf: ${it.name}", jetzt.hat(it)) }
            assertEquals("Lauf $lauf", b.songs.map { it.id }.toSet(), jetzt.songs.map { it.id }.toSet())
            assertEquals("Lauf $lauf", 0, jetzt.doppelteZahl())
        }
    }
}
