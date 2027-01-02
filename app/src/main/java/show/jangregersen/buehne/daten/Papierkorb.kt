package show.jangregersen.buehne.daten

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Zuletzt gelöscht (1.1.2027, Jan: „dass da nichts verschwinden kann auf mysteriöse Art und Weise“). Ein Gig, ein
 * Set oder ein Song verschwindet nur noch, wenn Jan „Löschen“ tippt oder der Laptop es so schickt, und liegt danach
 * hier, mit allem, was zum Zurückholen nötig ist. So sieht Jan auch später noch, was er wann gelöscht hat.
 *
 * [gig] = der ganze Gig. Mit [platz] nur ein Set daraus (dann das einzige in [gig]), das an dieser Stelle stand.
 * [song] = ein Song, [stellen] = wo er in den Sets stand.
 */
data class Geloescht(
    val zeit: Long,
    val gig: Gig? = null,
    val platz: Int = GANZ,
    val song: Song? = null,
    val stellen: List<Stelle> = emptyList()
) {
    val set: SetListe? get() = if (platz == GANZ) null else gig?.sets?.firstOrNull()
    val name: String get() = song?.titel ?: set?.name ?: gig?.name ?: ""

    companion object {
        const val GANZ = -1
        /** So viele bleiben in der Datei, egal wie alt. Nach Anzahl statt nach Datum: Eine falsch gehende Uhr wirft so nichts weg. */
        const val HOECHSTENS = 100
        /** So lange stehen sie zum Zurückholen in der Übersicht unter „Gelöscht“. */
        const val TAGE = 30
    }
}

data class Stelle(val setId: Long, val platz: Int, val gespielt: Boolean = false)

/** Was [neu] gegenüber [alt] fehlt: ganze Gigs, Sets aus Gigs, die noch da sind, und Songs. */
fun verschwunden(alt: Bestand, neu: Bestand, zeit: Long): List<Geloescht> {
    if (alt.gigs === neu.gigs && alt.songs === neu.songs) return emptyList()
    val gigs = neu.gigs.map { it.id }.toSet()
    val sets = neu.gigs.flatMap { g -> g.sets.map { it.id } }.toSet()
    val songs = neu.songs.map { it.id }.toSet()
    return buildList {
        alt.gigs.forEach { g ->
            if (g.id !in gigs) add(Geloescht(zeit, gig = g))
            else g.sets.forEachIndexed { i, s -> if (s.id !in sets) add(Geloescht(zeit, gig = g.copy(sets = listOf(s)), platz = i)) }
        }
        alt.songs.forEach { s -> if (s.id !in songs) add(Geloescht(zeit, song = s, stellen = alt.stellen(s.id))) }
    }
}

private fun Bestand.stellen(songId: Long): List<Stelle> = gigs.flatMap { it.sets }.mapNotNull { s ->
    val i = s.eintraege.indexOfFirst { it.songId == songId }
    if (i < 0) null else Stelle(s.id, i, s.eintraege[i].gespielt)
}

/** Songs, die in ihrem Gig in keinem Set mehr stehen, obwohl es Gig, Set und Song noch gibt. Nur fürs Mitschreiben. */
fun ausSetsGenommen(alt: Bestand, neu: Bestand): List<String> {
    if (alt.gigs === neu.gigs) return emptyList()
    return alt.gigs.flatMap { g ->
        val jetzt = neu.gig(g.id) ?: return@flatMap emptyList()
        val drin = jetzt.songIds()
        g.sets.filter { s -> jetzt.sets.any { it.id == s.id } }.flatMap { s ->
            s.eintraege.filter { it.songId !in drin }.mapNotNull { e -> neu.song(e.songId)?.let { "${it.titel} (${g.name}, ${s.name})" } }
        }
    }
}

/** Gibt es das Gelöschte (wieder)? Ein Song zählt auch, wenn seine Datei inzwischen neu eingelesen ist. */
fun Bestand.hat(g: Geloescht): Boolean = when {
    g.song != null -> songs.any { it.id == g.song.id || it.pfad == g.song.pfad }
    g.gig != null -> gig(g.gig.id)?.sets?.map { it.id }?.containsAll(g.gig.sets.map { it.id }) == true
    else -> true
}

/**
 * Holt [g] zurück, an seinen alten Platz und mit allem, was dazugehörte. Was Jan inzwischen gebaut hat, geht vor: Ein
 * Song, der schon in einem anderen Set des Gigs steht, bleibt dort. Songs, die es nicht mehr gibt, fehlen im Set.
 */
fun Bestand.zurueckgeholt(g: Geloescht): Bestand = when {
    hat(g) -> this
    g.song != null -> copy(songs = songs + g.song, gigs = gigs.map { gig ->
        if (g.song.id in gig.songIds()) gig
        else gig.copy(sets = gig.sets.map { s ->
            val st = g.stellen.firstOrNull { it.setId == s.id }
            if (st == null) s else s.copy(eintraege = s.eintraege.mit(st.platz, Eintrag(g.song.id, st.gespielt)))
        })
    })
    g.gig != null -> {
        val da = if (gig(g.gig.id) != null) this else copy(gigs = gigs + g.gig.copy(sets = emptyList()))
        da.gigAendern(g.gig.id) { gig ->
            g.gig.sets.foldIndexed(gig) { i, bisher, s ->
                val drin = bisher.songIds()
                if (bisher.sets.any { it.id == s.id }) bisher
                else bisher.copy(sets = bisher.sets.mit(if (g.platz == Geloescht.GANZ) i else g.platz, s.copy(eintraege = s.eintraege.filter { song(it.songId) != null && it.songId !in drin })))
            }
        }
    }
    else -> this
}

private fun Gig.songIds(): Set<Long> = sets.flatMap { s -> s.eintraege.map { it.songId } }.toSet()
private fun <T> List<T>.mit(platz: Int, x: T): List<T> = toMutableList().apply { add(platz.coerceIn(0, size), x) }

/** „Gig · 4 Sets · 42 Songs“, „Set aus „Sommerfest“ · 12 Songs“ oder „Song“. */
fun Geloescht.art(): String {
    val songs = gig?.sets?.sumOf { it.eintraege.size } ?: 0
    val zahl = if (songs == 1) "1 Song" else "$songs Songs"
    return when {
        song != null -> "Song"
        platz != Geloescht.GANZ -> "Set aus „${gig?.name}“ · $zahl"
        else -> "Gig · ${if (gig?.sets?.size == 1) "1 Set" else "${gig?.sets?.size ?: 0} Sets"} · $zahl"
    }
}

/** „heute 13:18“, „gestern 22:05“, „28.12. 09:15“. */
fun Geloescht.wann(jetzt: LocalDateTime = LocalDateTime.now(), zone: ZoneId = ZoneId.systemDefault()): String {
    val t = Instant.ofEpochMilli(zeit).atZone(zone).toLocalDateTime()
    val tag = when (t.toLocalDate()) {
        jetzt.toLocalDate() -> "heute"
        jetzt.toLocalDate().minusDays(1) -> "gestern"
        else -> "${t.dayOfMonth}.${t.monthValue}."
    }
    return "%s %02d:%02d".format(tag, t.hour, t.minute)
}

/** Der Papierkorb, nachdem [weg] aus [alt] gelöscht wurde, das Neueste zuerst. Was Jan davor schon zurückgeholt hatte, fällt heraus. */
fun List<Geloescht>.mit(weg: List<Geloescht>, alt: Bestand): List<Geloescht> = (weg + filterNot { alt.hat(it) }).take(Geloescht.HOECHSTENS)

/** Was davon in der Übersicht zum Zurückholen steht: alles aus den letzten 30 Tagen, das wirklich fehlt. */
fun List<Geloescht>.zumZurueckholen(b: Bestand, jetzt: Long): List<Geloescht> = filter { it.zeit > jetzt - Geloescht.TAGE * 86_400_000L && !b.hat(it) }
