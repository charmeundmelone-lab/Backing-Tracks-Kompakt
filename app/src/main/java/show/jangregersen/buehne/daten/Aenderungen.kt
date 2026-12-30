package show.jangregersen.buehne.daten

/** Reine Funktionen: nehmen einen Bestand und geben den geänderten zurück. */

fun Bestand.mitSong(song: Song): Bestand =
    if (songs.any { it.id == song.id }) copy(songs = songs.map { if (it.id == song.id) song else it })
    else copy(songs = songs + song)

fun Bestand.ohneSong(songId: Long): Bestand = copy(
    songs = songs.filterNot { it.id == songId },
    gigs = gigs.map { g -> g.copy(sets = g.sets.map { s -> s.copy(eintraege = s.eintraege.filterNot { it.songId == songId }) }) }
)

fun Bestand.songAendern(songId: Long, f: (Song) -> Song): Bestand =
    copy(songs = songs.map { if (it.id == songId) f(it) else it })

fun Bestand.mitGig(gig: Gig): Bestand =
    if (gigs.any { it.id == gig.id }) copy(gigs = gigs.map { if (it.id == gig.id) gig else it })
    else copy(gigs = gigs + gig)

fun Bestand.ohneGig(gigId: Long): Bestand = copy(gigs = gigs.filterNot { it.id == gigId })

fun Bestand.gigAendern(gigId: Long, f: (Gig) -> Gig): Bestand =
    copy(gigs = gigs.map { if (it.id == gigId) f(it) else it })

fun Bestand.setAendern(setId: Long, f: (SetListe) -> SetListe): Bestand =
    copy(gigs = gigs.map { g -> if (g.sets.any { it.id == setId }) g.copy(sets = g.sets.map { if (it.id == setId) f(it) else it }) else g })

fun Bestand.eintragAendern(setId: Long, songId: Long, f: (Eintrag) -> Eintrag): Bestand =
    setAendern(setId) { s -> s.copy(eintraege = s.eintraege.map { if (it.songId == songId) f(it) else it }) }

/** Schalter „Automatisch weiter“ auf der Set-Karte (5.12.). */
fun Bestand.automatikUmschalten(setId: Long): Bestand = setAendern(setId) { it.copy(automatik = !it.automatik) }

/**
 * Songs ans Ende von [setId] (Set bearbeiten → „Songs dazu“). Ein Song pro Gig (18.12.): Was schon
 * in einem Set des Gigs steht, kommt nicht noch einmal dazu und zieht auch nicht um (Jan: „das mit
 * dem ins Set umziehen finde ich kompliziert“).
 */
fun Bestand.songsHinzufuegen(setId: Long, songIds: List<Long>): Bestand {
    val imGig = schonImGig(setId).keys
    return setAendern(setId) { s ->
        s.copy(eintraege = s.eintraege + songIds.distinct().filterNot { it in imGig }.map { Eintrag(it) })
    }
}


/**
 * Räumt doppelte Songs auf (18.12.): In jedem Gig bleibt von jedem Song nur der erste Eintrag (erstes
 * Set, erste Stelle). War er irgendwo gespielt, gilt er als gespielt. Läuft beim Laden und nach jeder
 * Post vom Laptop, damit keine alten oder fremden Doppelten mehr stören.
 */
fun Bestand.einmalProGig(): Bestand {
    if (gigs.none { g -> g.sets.flatMap { s -> s.eintraege.map { it.songId } }.let { it.size != it.toSet().size } }) return this
    return copy(gigs = gigs.map { g ->
        val gespielt = g.sets.flatMap { it.eintraege }.filter { it.gespielt }.map { it.songId }.toSet()
        val gesehen = mutableSetOf<Long>()
        g.copy(sets = g.sets.map { s ->
            s.copy(eintraege = s.eintraege.filter { gesehen.add(it.songId) }.map { if (it.songId in gespielt) it.copy(gespielt = true) else it })
        })
    })
}

/** Wie viele Songs stehen in einem Gig mehrfach? (Für den Hinweis nach dem Aufräumen.) */
fun Bestand.doppelteZahl(): Int = gigs.sumOf { g -> g.sets.flatMap { s -> s.eintraege.map { it.songId } }.let { it.size - it.toSet().size } }

/** Neuer Tag, neue Haken (18.12.): alle Songs des Gigs wieder offen. */
fun Bestand.hakenWeg(gigId: Long): Bestand = gigAendern(gigId) { g ->
    g.copy(sets = g.sets.map { s -> s.copy(eintraege = s.eintraege.map { if (it.gespielt) it.copy(gespielt = false) else it }) })
}

/** Gig-Tag wie am Gig erlebt: bis 6 Uhr morgens zählt noch der Vortag (Tage seit 1970). */
fun spielTag(jetzt: java.time.LocalDateTime): Long =
    (if (jetzt.hour < 6) jetzt.toLocalDate().minusDays(1) else jetzt.toLocalDate()).toEpochDay()

/**
 * Letzter Spieltag eines Gigs laut Abend-Protokoll (Zeilen „2026-12-17 21:38:58 | Janni | Set 3 | …“).
 * Nur als Rückfall, solange TrikTrak sich den Tag noch nicht selbst gemerkt hat. null = nie gespielt.
 */
fun letzterSpieltag(protokoll: List<String>, gigName: String): Long? = protokoll.asReversed().firstNotNullOfOrNull { z ->
    val teile = z.split(" | ")
    if (teile.size < 4 || teile[1] != gigName) null
    else runCatching { spielTag(java.time.LocalDateTime.parse(teile[0].trim().replace(' ', 'T'))) }.getOrNull()
}

fun Bestand.ausSetNehmen(setId: Long, songId: Long): Bestand =
    setAendern(setId) { s -> s.copy(eintraege = s.eintraege.filterNot { it.songId == songId }) }

/** Verschiebt [songId] im Set direkt vor [vorSongId] (null = ans Ende). */
fun Bestand.verschieben(setId: Long, songId: Long, vorSongId: Long?): Bestand = setAendern(setId) { s ->
    val e = s.eintraege.firstOrNull { it.songId == songId } ?: return@setAendern s
    val rest = s.eintraege.filterNot { it.songId == songId }.toMutableList()
    val idx = if (vorSongId == null) rest.size else rest.indexOfFirst { it.songId == vorSongId }.let { if (it < 0) rest.size else it }
    rest.add(idx, e)
    s.copy(eintraege = rest)
}

/** Einen Platz nach oben (-1) oder unten (+1). */
fun Bestand.schieben(setId: Long, songId: Long, richtung: Int): Bestand = setAendern(setId) { s ->
    val l = s.eintraege.toMutableList()
    val i = l.indexOfFirst { it.songId == songId }
    val j = i + richtung
    if (i < 0 || j !in l.indices) return@setAendern s
    val x = l[i]; l[i] = l[j]; l[j] = x
    s.copy(eintraege = l)
}

/** Legt [songId] direkt hinter den gerade laufenden Song [aktuellId]. */
fun Bestand.alsNaechstes(setId: Long, songId: Long, aktuellId: Long?): Bestand = setAendern(setId) { s ->
    val e = s.eintraege.firstOrNull { it.songId == songId } ?: return@setAendern s
    val rest = s.eintraege.filterNot { it.songId == songId }.toMutableList()
    val anker = rest.indexOfFirst { it.songId == aktuellId }
    val idx = if (anker >= 0) anker + 1 else rest.indexOfFirst { !it.gespielt }.let { if (it < 0) rest.size else it }
    rest.add(idx, e.copy(gespielt = false))
    s.copy(eintraege = rest)
}

fun Bestand.gespieltZuruecksetzen(setId: Long): Bestand =
    setAendern(setId) { s -> s.copy(eintraege = s.eintraege.map { it.copy(gespielt = false) }) }

fun Bestand.setSchieben(gigId: Long, setId: Long, richtung: Int): Bestand = gigAendern(gigId) { g ->
    val l = g.sets.toMutableList()
    val i = l.indexOfFirst { it.id == setId }
    val j = i + richtung
    if (i < 0 || j !in l.indices) return@gigAendern g
    val x = l[i]; l[i] = l[j]; l[j] = x
    g.copy(sets = l)
}

fun Bestand.ohneSet(setId: Long): Bestand =
    copy(gigs = gigs.map { g -> g.copy(sets = g.sets.filterNot { it.id == setId }) })

/**
 * Der Song, der nach [aktuellId] dran ist (27.11., DANACH-Schild statt Umsortieren): Trägt ein
 * offener Song das Schild ([danachId]), kommt er. Sonst der erste offene Song von oben, also Jans
 * Plan in seiner Reihenfolge. Der aktuelle zählt nie.
 */
fun SetListe.naechster(aktuellId: Long?, danachId: Long?): Eintrag? =
    eintraege.firstOrNull { it.songId == danachId && !it.gespielt && it.songId != aktuellId }
        ?: eintraege.firstOrNull { !it.gespielt && it.songId != aktuellId }

/**
 * Mit welchem Song ein Set beginnt: der mit dem Schild ([danachId], z. B. in der Vorschau des
 * Folge-Sets angetippt), sonst der erste offene.
 */
fun SetListe.anfang(danachId: Long?): Eintrag? =
    eintraege.firstOrNull { it.songId == danachId && !it.gespielt } ?: ersterOffener()

fun SetListe.ersterOffener(): Eintrag? = eintraege.firstOrNull { !it.gespielt }

/**
 * Was nach [aktuellId] drankommt, mit Spontan-Songs (18.12., Jan: „zum Set hinzugefügt, aber danach
 * verschwindet er einfach wieder“): Der Song mit dem Schild [danachId] kommt, auch wenn er gar nicht
 * im Set steht (dann ist er nur für dieses eine Mal dabei, das Set ändert sich nicht). Sonst der erste
 * offene von oben.
 */
fun SetListe.kommtNach(aktuellId: Long?, danachId: Long?): Long? {
    if (danachId != null && danachId != aktuellId && eintraege.none { it.songId == danachId && it.gespielt }) return danachId
    return eintraege.firstOrNull { !it.gespielt && it.songId != aktuellId }?.songId
}

/**
 * Wie [SetListe.kommtNach], aber nur Songs, die es noch gibt (30.12.): Wurde der Song mit dem Schild
 * inzwischen gelöscht, kommt der nächste offene. Vorher blieb die Anzeige am Songende auf „läuft“ stehen.
 */
fun Bestand.kommtNach(setId: Long?, aktuellId: Long?, danachId: Long?): Song? {
    val s = set(setId) ?: return null
    return song(s.kommtNach(aktuellId, danachId))
        ?: s.eintraege.firstNotNullOfOrNull { e -> if (e.gespielt || e.songId == aktuellId) null else song(e.songId) }
}

/** Das nächste Set im Gig nach [setId], in dem noch Songs offen sind (durchgespielte und leere zählen nicht). */
fun Bestand.folgeSet(setId: Long): SetListe? =
    gigVonSet(setId)?.sets?.let { s -> s.drop(s.indexOfFirst { it.id == setId } + 1) }?.firstOrNull { it.ersterOffener() != null }

/**
 * Wie lange das Set auf der Bühne dauert (30.12., Jan: „will ich immer wissen, wie lang sie sind, wenn ich
 * hinzufüge Songs“): alle Songs und die Pausen oder Ansagen dazwischen. Nach dem letzten Song kommt keine
 * Pause mehr. Hält das Set nach einem Song an, zählt dort nichts, das weiß vorher niemand.
 */
fun SetListe.mitPausenMs(b: Bestand): Long {
    val songs = eintraege.mapNotNull { b.song(it.songId) }
    return songs.sumOf { it.dauerMs } + songs.zipWithNext().sumOf { (a, n) ->
        val ansage = (if (a.ansageNachher.isNotBlank()) a.ansageNachherMs else 0L) + (if (n.ansageVorher.isNotBlank()) n.ansageVorherMs else 0L)
        if (!weiterNach(a)) 0L else if (ansage > 0) ansage else a.pauseDanach * 1000L
    }
}

/** Steht [songId] in diesem Set? Sonst ist er hier ein Spontan-Song. */
fun SetListe.hat(songId: Long?): Boolean = songId != null && eintraege.any { it.songId == songId }

fun SetListe.dauerMs(b: Bestand, nurOffene: Boolean = false): Long =
    eintraege.filter { !nurOffene || !it.gespielt }.sumOf { b.song(it.songId)?.dauerMs ?: 0L }

/**
 * Testmodus (15.11., werkzeug/testlauf.sh): aus Jans Bestand eine Spielwiese machen. Alle Songs
 * bleiben (fürs Archiv/Wunschsong), Gigs werden ersetzt durch einen Gig "Testlauf" am Tag [heute]
 * mit zwei kurzen Sets aus den 8-s-Songs "Test Eins/Zwei/Drei" (sonst die drei kürzesten Songs),
 * Automatik mit 20 s Pause (lang genug, um die Pause-Seite zu prüfen), keine Ansagen.
 */
fun Bestand.testlauf(heute: Long): Bestand {
    val namen = listOf("Test Eins", "Test Zwei", "Test Drei")
    val drei = namen.mapNotNull { n -> songs.firstOrNull { it.titel == n } }.takeIf { it.size == 3 }
        ?: songs.filter { it.dauerMs > 0 }.sortedBy { it.dauerMs }.take(3)
    if (drei.size < 3) return copy(gigs = emptyList())
    // 18.12. (ein Song pro Gig): Set B bekommt zwei eigene Songs, die nächstkürzeren.
    val zwei = songs.filter { it.dauerMs > 0 && it.id !in drei.map { d -> d.id } }.sortedBy { it.dauerMs }.take(2)
    val ids = (drei + zwei).map { it.id }.toSet()
    val (a, bb, c) = drei
    var id = naechsteId
    val gig = Gig(id++, "Testlauf", heute, listOf(
        SetListe(id++, "Set A", listOf(Eintrag(a.id), Eintrag(bb.id), Eintrag(c.id)), automatik = true),
        SetListe(id++, "Set B", zwei.map { Eintrag(it.id) }, automatik = true)
    ), autoWeiter = false)
    return copy(
        songs = songs.map { if (it.id in ids) it.copy(pauseSek = 20, ansageVorher = "", ansageNachher = "") else it },
        gigs = listOf(gig), naechsteId = id
    )
}

/**
 * Antippen = kommt als Nächstes dran (Jans eine Regel, 15.11.), seit 27.11. ohne Umsortieren: Der
 * Song bleibt an seinem Platz (die Bühne gibt ihm das Schild DANACH oder legt ihn bereit). Hier
 * passiert nur: War er in diesem Set gespielt, gilt er wieder als offen. Seit 18.12. ändert ein Song
 * von außerhalb das Set nicht mehr (er ist ein Spontan-Song, siehe [kommtNach]).
 */
fun Bestand.einplanen(setId: Long, songId: Long): Bestand {
    if (set(setId)?.hat(songId) != true) return this
    return setAendern(setId) { s -> s.copy(eintraege = s.eintraege.map { if (it.songId == songId) it.copy(gespielt = false) else it }) }
}

/**
 * Werkstatt „Song hinzufügen“ (18.12.): [songId] ans Ende von [setId]. Steht er schon irgendwo im Gig,
 * bleibt alles, wie es ist (ein Song pro Gig, nichts zieht um).
 */
fun Gig.songDazu(setId: Long, songId: Long): Gig {
    if (sets.none { it.id == setId } || sets.any { s -> s.eintraege.any { it.songId == songId } }) return this
    return copy(sets = sets.map { s -> if (s.id == setId) s.copy(eintraege = s.eintraege + Eintrag(songId)) else s })
}

/**
 * Gig kopieren (27.11., Jans Wunsch aus dem StageTraxx-Vergleich): alle Sets mit ihren Songs,
 * Schalter „Automatisch weiter“ und Jokern, alles wieder ungespielt, unter neuem Namen und Datum.
 * [neueId] liefert die Nummern für die Sets (am Mudita echte, in der Werkstatt vorläufige negative).
 */
fun Gig.kopie(neueGigId: Long, name: String, datum: Long, neueId: () -> Long): Gig = copy(
    id = neueGigId, name = name, datum = datum,
    sets = sets.map { s -> s.copy(id = neueId(), eintraege = s.eintraege.map { it.copy(gespielt = false) }) }
)

/** Sortierschlüssel A–Z (Umlaute wie ihr Grundbuchstabe, Groß/klein egal). */
fun titelSchluessel(titel: String): String = java.text.Normalizer.normalize(titel.trim().lowercase(), java.text.Normalizer.Form.NFD)


/**
 * Das Archiv live (18.12., Jan: „wenn sie gespielt worden sind, werden sie nicht aus dem Archiv
 * rausgenommen“): oben alle Songs A–Z, die heute noch nicht gespielt sind, darunter „Heute gespielt“.
 * Gespielt sind die frei gespielten Songs [freiGespielt] (ohne Set oder spontan im Set) und mit Set
 * dazu die Haken des ganzen Gigs.
 */
fun Bestand.archivListe(setId: Long?, freiGespielt: Set<Long>, passt: (Song) -> Boolean = { true }): Pair<List<Song>, List<Song>> {
    val gespielt = freiGespielt + (if (setId != null && set(setId) != null) schonImGig(setId).filterValues { f -> f.any { it.gespielt } }.keys else emptySet())
    val alle = songs.filter(passt).sortedBy { titelSchluessel(it.titel) }
    return alle.filterNot { it.id in gespielt } to alle.filter { it.id in gespielt }
}

/** Wo ein Song im Gig schon steht (Jans Wunsch 15.11.: keine Wiederholung ohne Rückfrage). */
data class SchonImGig(val setId: Long, val setName: String, val gespielt: Boolean)

/** Alle Songs, die im Gig von [setId] schon in einem Set stehen: songId → Fundstellen. */
fun Bestand.schonImGig(setId: Long?): Map<Long, List<SchonImGig>> {
    val gig = gigVonSet(setId) ?: return emptyMap()
    val m = linkedMapOf<Long, MutableList<SchonImGig>>()
    gig.sets.forEach { s -> s.eintraege.forEach { e -> m.getOrPut(e.songId) { mutableListOf() }.add(SchonImGig(s.id, s.name, e.gespielt)) } }
    return m
}

/**
 * Muss vor dem Einplanen von [songId] in [setId] gefragt werden? Seit 18.12. nur, wenn er an diesem
 * Abend schon gespielt wurde (im Gig oder spontan, [freiGespielt]).
 */
fun Bestand.wiederholungsFrage(setId: Long, songId: Long, freiGespielt: Set<Long> = emptySet()): String? {
    val gespielt = schonImGig(setId)[songId]?.firstOrNull { it.gespielt }
    if (gespielt != null) return "wurde heute schon gespielt (${gespielt.setName})"
    return if (songId in freiGespielt) "wurde heute schon gespielt" else null
}

/** Name eines ANDEREN Sets im Gig von [setId], in dem [songId] steht, sonst null. */
fun Bestand.anderesSet(setId: Long, songId: Long): String? =
    schonImGig(setId)[songId]?.firstOrNull { it.setId != setId }?.setName

/** Set des Gigs von [setId], in dem [songId] steht (dieses zuerst), sonst null. */
fun Bestand.setMit(setId: Long, songId: Long): Long? =
    (schonImGig(setId)[songId] ?: emptyList()).sortedBy { if (it.setId == setId) 0 else 1 }.firstOrNull()?.setId

/**
 * Reihenfolge, in der die Songs wirklich drankommen (wie [naechster]): der aktuelle, dann der mit
 * dem Schild, dann alle übrigen offenen von oben.
 */
fun SetListe.wasKommt(aktuellId: Long?, danachId: Long? = null): List<Eintrag> {
    // Spontan-Songs (18.12.) stehen nicht im Set: Sie erscheinen hier trotzdem an ihrer Stelle.
    val jetzt = (eintraege.filter { it.songId == aktuellId }.ifEmpty { listOfNotNull(aktuellId?.let { Eintrag(it) }) }).take(1)
    val danachIdFrei = kommtNach(aktuellId, danachId).takeIf { it == danachId }
    val danach = (eintraege.filter { it.songId == danachIdFrei }.ifEmpty { listOfNotNull(danachIdFrei?.let { Eintrag(it) }) }).take(1)
    val rest = eintraege.filter { !it.gespielt && it.songId != aktuellId && it.songId != danach.firstOrNull()?.songId }
    return jetzt + danach + rest
}

/**
 * Nimmt [songId] neu ins Set auf, direkt hinter [nachId] (z. B. den laufenden Song).
 * Ohne Anker landet er vor dem ersten ungespielten Song. Ist er schon drin, bleibt alles, wie es ist.
 */
fun Bestand.einfuegenNach(setId: Long, songId: Long, nachId: Long?): Bestand = setAendern(setId) { s ->
    if (s.eintraege.any { it.songId == songId }) return@setAendern s
    val l = s.eintraege.toMutableList()
    val anker = l.indexOfFirst { it.songId == nachId }
    val idx = if (anker >= 0) anker + 1 else l.indexOfFirst { !it.gespielt }.let { if (it < 0) l.size else it }
    l.add(idx, Eintrag(songId))
    s.copy(eintraege = l)
}

/**
 * Wischen nach links (Jans Wunsch 15.11., wie in der alten App): [songId] rückt ganz ans Ende vom
 * Set und gilt wieder als offen. Seit 18.12. nur für Songs, die im Set stehen (im Archiv wird nicht
 * mehr gewischt).
 */
fun Bestand.ansEnde(setId: Long, songId: Long): Bestand = if (set(setId)?.hat(songId) != true) this else setAendern(setId) { s ->
    val e = (s.eintraege.firstOrNull { it.songId == songId } ?: Eintrag(songId)).copy(gespielt = false)
    s.copy(eintraege = s.eintraege.filterNot { it.songId == songId } + e)
}
