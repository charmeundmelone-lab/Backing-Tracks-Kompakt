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

/** Neuer Tag, neue Haken (18.12.): alle Songs des Gigs wieder offen. [nur] = nur diese (nach dem Soundcheck, 1.1.2027). */
fun Bestand.hakenWeg(gigId: Long, nur: Set<Long>? = null): Bestand = gigAendern(gigId) { g ->
    g.copy(sets = g.sets.map { s -> s.copy(eintraege = s.eintraege.map { if (it.gespielt && (nur == null || it.songId in nur)) it.copy(gespielt = false) else it }) })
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

/** So viele Minuten ist laut Abend-Protokoll schon kein Song mehr gelaufen, egal in welchem Gig. null = noch nie. */
fun minutenRuhe(protokoll: List<String>, jetzt: java.time.LocalDateTime): Long? = protokoll.asReversed().firstNotNullOfOrNull { z ->
    runCatching { java.time.LocalDateTime.parse(z.substringBefore(" | ").trim().replace(' ', 'T')) }.getOrNull()
}?.let { java.time.temporal.ChronoUnit.MINUTES.between(it, jetzt) }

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

fun SetListe.ersterOffener(): Eintrag? = eintraege.firstOrNull { !it.gespielt }

/**
 * Was nach [aktuellId] drankommt: der Song, den Jan angetippt hat ([danachId]), sonst der erste offene von oben, also
 * Jans Plan in seiner Reihenfolge. Der angetippte darf auch in einem anderen Set des Gigs stehen (er bleibt dort) oder
 * schon gespielt sein (31.12.); seinen Haken behält er dann, damit er nach einem Fehltipp nicht später von selbst noch
 * einmal drankommt.
 */
fun SetListe.kommtNach(aktuellId: Long?, danachId: Long?): Long? {
    if (danachId != null && danachId != aktuellId) return danachId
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


/** Ein Song in der Archiv-Liste und ob er an diesem Abend schon gespielt ist. */
data class ArchivSong(val song: Song, val gespielt: Boolean)

/**
 * Das Archiv: immer ALLE Songs A–Z, jeder an seinem Platz (31.12., Jan: „Ich will einfach nur, dass
 * gespielte Songs ausgegraut werden“). Vom 18.12. bis dahin wanderten sie nach unten unter „Heute
 * gespielt“, und Jan fand sie live nicht wieder. Gespielt sind die Haken des Gigs von [setId] und dazu
 * [freiGespielt], die spontan gespielten Songs dieses Gigs (ohne Set: die von „Ohne Set“).
 */
fun Bestand.archivListe(setId: Long?, freiGespielt: Set<Long>, passt: (Song) -> Boolean = { true }): List<ArchivSong> {
    val gespielt = freiGespielt + schonImGig(setId).filterValues { f -> f.any { it.gespielt } }.keys
    return songs.filter(passt).sortedBy { titelSchluessel(it.titel) }.map { ArchivSong(it, it.id in gespielt) }
}

/** Wo ein Song im Gig schon steht. */
data class SchonImGig(val setId: Long, val setName: String, val gespielt: Boolean)

/** Alle Songs, die im Gig von [setId] schon in einem Set stehen: songId → Fundstellen. */
fun Bestand.schonImGig(setId: Long?): Map<Long, List<SchonImGig>> {
    val gig = gigVonSet(setId) ?: return emptyMap()
    val m = linkedMapOf<Long, MutableList<SchonImGig>>()
    gig.sets.forEach { s -> s.eintraege.forEach { e -> m.getOrPut(e.songId) { mutableListOf() }.add(SchonImGig(s.id, s.name, e.gespielt)) } }
    return m
}

/** Name eines ANDEREN Sets im Gig von [setId], in dem [songId] steht, sonst null. */
fun Bestand.anderesSet(setId: Long, songId: Long): String? =
    schonImGig(setId)[songId]?.firstOrNull { it.setId != setId }?.setName

/** Set des Gigs von [setId], in dem [songId] steht (dieses zuerst), sonst null. */
fun Bestand.setMit(setId: Long, songId: Long): Long? =
    (schonImGig(setId)[songId] ?: emptyList()).sortedBy { if (it.setId == setId) 0 else 1 }.firstOrNull()?.setId

/**
 * „+“ im Archiv (1.1.2027, Jan: „songs müssen während des spielens leicht hinzugefügt werden können“): [songId] steht
 * ab jetzt im Set und kommt gleich nach dem Song, der gerade dran ist ([aktuellId]), also vor allen offenen. Mehrere
 * ([schonDazu]) kommen in der Reihenfolge, in der Jan sie dazuholt, danach geht sein Plan weiter. Steht der Song
 * schon irgendwo im Gig, bleibt alles, wie es ist (ein Song pro Gig, nichts zieht um).
 */
fun Bestand.dazu(setId: Long, songId: Long, aktuellId: Long?, schonDazu: List<Long> = emptyList()): Bestand =
    if (songId in schonImGig(setId)) this else setAendern(setId) { s ->
        val l = s.eintraege.toMutableList()
        val vor = l.indexOfFirst { !it.gespielt && it.songId != aktuellId && it.songId !in schonDazu }
        l.add(if (vor < 0) l.size else vor, Eintrag(songId))
        s.copy(eintraege = l)
    }

/**
 * Ein Song aus dem Archiv wurde gespielt: Ab jetzt steht er im Set, hinter dem Song, der vor ihm lief ([nachId]), und
 * bleibt dort (Jan am 18.12.: „zum Set hinzugefügt, aber danach verschwindet er einfach wieder“). Ohne [nachId] steht
 * er vor dem ersten offenen.
 */
fun Bestand.einfuegenNach(setId: Long, songId: Long, nachId: Long?): Bestand =
    if (songId in schonImGig(setId)) this else setAendern(setId) { s ->
        val l = s.eintraege.toMutableList()
        val anker = l.indexOfFirst { it.songId == nachId }
        l.add(if (anker >= 0) anker + 1 else l.indexOfFirst { !it.gespielt }.let { if (it < 0) l.size else it }, Eintrag(songId))
        s.copy(eintraege = l)
    }

/**
 * Ein Song, den Jan gerade aus dem Set genommen hat (1.1.2027). Bis zum nächsten Songstart bleibt er durchgestrichen
 * an seinem Platz stehen: Nichts rutscht unter dem Finger weg, und ein Tipp holt ihn zurück. [nachId] = der Song,
 * der in der Liste über ihm stand.
 */
data class Raus(val setId: Long, val eintrag: Eintrag, val nachId: Long?)

/** Die Setliste, wie sie gerade zu sehen ist: mit den eben herausgenommenen Songs ([raus]) an ihrem alten Platz. */
fun SetListe.mitRaus(raus: List<Raus>): List<Eintrag> {
    val l = eintraege.toMutableList()
    var offen = raus.filter { it.setId == id && !hat(it.eintrag.songId) }
    while (offen.isNotEmpty()) {
        // Der Song darüber kann selbst herausgenommen sein, dann ist er vorher dran.
        val (dran, spaeter) = offen.partition { r -> r.nachId == null || l.any { it.songId == r.nachId } }
        if (dran.isEmpty()) { l += offen.map { it.eintrag }; break }
        dran.forEach { r -> l.add(if (r.nachId == null) 0 else l.indexOfFirst { it.songId == r.nachId } + 1, r.eintrag) }
        offen = spaeter
    }
    return l
}

/**
 * Eine Zeile der Setliste auf der Bühne. [gast] = steht nicht in diesem Set, ist aber gerade dran oder kommt als
 * Nächstes (aus dem Archiv oder einem anderen Set geholt). [raus] = eben herausgenommen, noch durchgestrichen da.
 */
data class Zeile(val songId: Long, val gespielt: Boolean, val gast: Boolean = false, val raus: Boolean = false)

/**
 * Alle Zeilen, von oben nach unten: das Set, dazu die Gäste dort, wo sie drankommen. Der aktuelle steht hinter dem,
 * der vor ihm lief ([zuletztId]), der gewählte ([danachId]) hinter dem aktuellen. Genau dort steht ein Archiv-Song
 * nach dem Spielen auch im Set ([einfuegenNach]), die Liste rückt also nicht.
 */
fun SetListe.zeilen(aktuellId: Long?, danachId: Long?, zuletztId: Long?, raus: List<Raus>): List<Zeile> {
    val l = mitRaus(raus).map { Zeile(it.songId, it.gespielt, raus = !hat(it.songId)) }.toMutableList()
    fun gast(songId: Long?, nachId: Long?) {
        if (songId == null || l.any { it.songId == songId }) return
        val anker = l.indexOfFirst { it.songId == nachId }
        l.add(if (anker >= 0) anker + 1 else l.indexOfFirst { !it.gespielt && !it.raus }.let { if (it < 0) l.size else it }, Zeile(songId, gespielt = false, gast = true))
    }
    gast(aktuellId, zuletztId)
    gast(danachId, aktuellId)
    return l
}

/** Merkt sich, wo [songId] in der sichtbaren Liste ([zeilen]) steht, bevor er herausgenommen wird. */
fun List<Zeile>.rausMerken(setId: Long, songId: Long): Raus {
    val i = indexOfFirst { it.songId == songId }
    return Raus(setId, Eintrag(songId, getOrNull(i)?.gespielt == true), take(i.coerceAtLeast(0)).lastOrNull { !it.gast }?.songId)
}

/** Holt einen eben herausgenommenen Song an seinen alten Platz zurück, mit seinem Haken, falls er einen hatte. */
fun Bestand.wiederRein(setId: Long, songId: Long, raus: List<Raus>): Bestand =
    if (songId in schonImGig(setId)) this else setAendern(setId) { s ->
        val drin = s.eintraege.map { it.songId }.toSet() + songId
        s.copy(eintraege = s.mitRaus(raus).filter { it.songId in drin })
    }
