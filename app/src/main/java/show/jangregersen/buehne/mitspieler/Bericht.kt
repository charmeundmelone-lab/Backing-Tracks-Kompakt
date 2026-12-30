package show.jangregersen.buehne.mitspieler

import show.jangregersen.buehne.daten.Bestand
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.kommtNach
import show.jangregersen.buehne.daten.pauseDanach
import show.jangregersen.buehne.daten.songAendern
import show.jangregersen.buehne.daten.weiterNach
import show.jangregersen.buehne.lyrics.Ablauf
import show.jangregersen.buehne.lyrics.Abschnitte
import show.jangregersen.buehne.spiel.Buehne
import show.jangregersen.buehne.spiel.OHNE_SET
import show.jangregersen.mitspieler.Lage
import show.jangregersen.mitspieler.Lied
import show.jangregersen.mitspieler.Liste
import show.jangregersen.mitspieler.SetInfo
import show.jangregersen.mitspieler.SongTeil
import show.jangregersen.mitspieler.Stand
import show.jangregersen.mitspieler.Wunsch

/**
 * Übersetzt den Zustand der Bühne in das, was die Mitspieler-Anzeige zeigt (30.12.). Nur Rechnen,
 * kein Android, damit es sich testen lässt. „Danach“ folgt derselben Regel wie auf dem Mudita.
 */
object Bericht {
    fun lied(s: Song, gespielt: Boolean = false) =
        Lied(s.id, s.titel, s.interpret, s.tonart, s.bpm, s.dauerMs, s.notiz, gespielt, s.kapo)

    /** Der ganze Gig des aktiven Sets (ohne Set leer), dazu alle Songs zum Eintragen der Tonarten. */
    fun liste(b: Bestand, setId: Long?): Liste {
        val gig = b.gigVonSet(setId)
        return Liste(gig?.name.orEmpty(), gig?.sets.orEmpty().map { s ->
            SetInfo(s.id, s.name, s.eintraege.mapNotNull { e -> b.song(e.songId)?.let { lied(it, e.gespielt) } })
        }, b.songs.sortedBy { it.titel.lowercase() }.map { lied(it).copy(notiz = "") })
    }

    /**
     * Trägt eine Tonart vom zweiten Handy ein. [zuletzt] = was von dort für diesen Song zuletzt kam:
     * Vertippt und gleich verbessert soll gehen, auch wenn die Anzeige das erste noch nicht zurückbekam.
     * Hat Jan die Tonart inzwischen selbst geändert, bleibt seine stehen.
     */
    fun eintragen(b: Bestand, w: Wunsch, zuletzt: String?): Bestand {
        val s = b.song(w.id) ?: return b
        return if (s.tonart == w.alt || s.tonart == zuletzt) b.songAendern(w.id) { it.copy(tonart = w.neu) } else b
    }

    fun stand(
        b: Bestand, z: Buehne.Zustand, positionMs: Long,
        teile: (Song) -> List<SongTeil> = ::teile, band: (Song) -> Long = { 0 },
    ): Stand {
        val song = b.song(z.songId)
        // Probehören und Einmessen zu Hause gehen die Anzeige nichts an.
        if (song == null || z.probe) return Stand(setId = z.setId)
        val set = b.set(z.setId)
        val folgeSet = b.set(z.setDanach)
        val danach = when {
            z.setId == null -> b.song(z.danachIn(null))
            z.setDanach == OHNE_SET -> b.song(z.danach?.takeIf { it.setId == null }?.songId)
            folgeSet != null -> b.song(folgeSet.kommtNach(null, z.danachIn(folgeSet.id)))
            else -> b.song(set?.kommtNach(song.id, z.danachIn(set.id)))
        }
        val weiter = danach != null && z.setDanach == null && set?.weiterNach(song) == true
        val pause = z.pause
        return Stand(
            lage = when {
                pause != null && z.pauseWartet -> Lage.SUCHT
                pause != null -> Lage.PAUSE
                z.spielt -> Lage.LAEUFT
                z.setDurch != null -> Lage.SET_ENDE
                positionMs > 0 -> Lage.ANGEHALTEN
                else -> Lage.BEREIT
            },
            setId = z.setId,
            lied = lied(song),
            danach = danach?.let { lied(it) },
            weiter = weiter,
            pauseSek = if (weiter) song.pauseDanach else 0,
            // Kurz nach dem Start unter 0: Der Song läuft schon, zu hören ist er erst in ein paar Hundertsteln.
            positionMs = if (pause != null) 0 else if (z.spielt) positionMs else positionMs.coerceAtLeast(0),
            dauerMs = if (z.dauerMs > 0) z.dauerMs else song.dauerMs,
            restSek = pause?.restSek ?: 0,
            teile = teile(song),
            bandMs = band(song),
        )
    }

    /** Am Laptop aus dem fertigen Track gemessen. Gilt nur, solange der Track derselbe ist ([dauerMs]). */
    data class Gemessen(val dauerMs: Long, val teile: List<SongTeil>, val bandMs: Long, val takte: List<Long> = emptyList())

    /**
     * Liest, was `werkzeug/mitspieler-teile.js` gemessen hat, eine Zeile je Song:
     * `<songId>|<dauerMs>|<startMs>=<Name>;…|<bandMs>|<Taktanfang>,…`. Kaputte Zeilen fallen weg.
     */
    fun ausDatei(text: String): Map<Long, Gemessen> = text.lines().mapNotNull { z ->
        val f = z.trim().split('|')
        val id = f.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
        val dauer = f.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null
        val teile = f.getOrNull(2).orEmpty().split(';').mapNotNull { t ->
            val ms = t.substringBefore('=').toLongOrNull()
            val name = t.substringAfter('=', "").trim()
            if (ms == null || name.isEmpty()) null else SongTeil(name, ms)
        }.sortedBy { it.startMs }
        val band = f.getOrNull(3)?.toLongOrNull() ?: 0
        val takte = f.getOrNull(4).orEmpty().split(',').mapNotNull { it.toLongOrNull() }.sorted()
        if (teile.isEmpty() && band <= 0) null else id to Gemessen(dauer, teile, band, takte)
    }.toMap()

    /** Selbst eingemessene Teile gehen vor. Die aus Studio One gelten nur, solange der Track derselbe ist (gleiche Länge). */
    fun teile(s: Song, m: Map<Long, Gemessen>): List<SongTeil> = teile(s).ifEmpty { gemessen(s, m)?.teile.orEmpty() }

    fun gemessen(s: Song, m: Map<Long, Gemessen>): Gemessen? = m[s.id]?.takeIf { kotlin.math.abs(it.dauerMs - s.dauerMs) <= 100 }

    /** Eingemessene Teile des Songs in Spielreihenfolge. Leer, wenn der Song keine Zeiten hat. */
    fun teile(s: Song): List<SongTeil> {
        if (s.marken.isBlank()) return emptyList()
        val abschnitte = Abschnitte.zerlegen(s.lyrics)
        return Ablauf.von(s.marken, abschnitte).filter { it.eingemessen }
            .map { SongTeil(Ablauf.name(abschnitte, it), it.startMs) }.sortedBy { it.startMs }
    }
}
