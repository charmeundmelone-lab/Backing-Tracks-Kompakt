package show.jangregersen.buehne.mitspieler

import show.jangregersen.buehne.daten.Bestand
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.kommtNach
import show.jangregersen.buehne.daten.pauseDanach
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

/**
 * Übersetzt den Zustand der Bühne in das, was die Mitspieler-Anzeige zeigt (30.12.). Nur Rechnen,
 * kein Android, damit es sich testen lässt. „Danach“ folgt derselben Regel wie auf dem Mudita.
 */
object Bericht {
    fun lied(s: Song, gespielt: Boolean = false) =
        Lied(s.id, s.titel, s.interpret, s.tonart, s.bpm, s.dauerMs, s.notiz, gespielt)

    /** Der ganze Gig des aktiven Sets. Ohne Set (frei aus dem Archiv) ist die Liste leer. */
    fun liste(b: Bestand, setId: Long?): Liste {
        val gig = b.gigVonSet(setId) ?: return Liste("", emptyList())
        return Liste(gig.name, gig.sets.map { s ->
            SetInfo(s.id, s.name, s.eintraege.mapNotNull { e -> b.song(e.songId)?.let { lied(it, e.gespielt) } })
        })
    }

    fun stand(b: Bestand, z: Buehne.Zustand, positionMs: Long): Stand {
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
            positionMs = if (pause != null) 0 else positionMs.coerceAtLeast(0),
            dauerMs = if (z.dauerMs > 0) z.dauerMs else song.dauerMs,
            restSek = pause?.restSek ?: 0,
            teile = teile(song),
        )
    }

    /** Eingemessene Teile des Songs in Spielreihenfolge. Leer, wenn der Song keine Zeiten hat. */
    fun teile(s: Song): List<SongTeil> {
        if (s.marken.isBlank()) return emptyList()
        val abschnitte = Abschnitte.zerlegen(s.lyrics)
        return Ablauf.von(s.marken, abschnitte).filter { it.eingemessen }
            .map { SongTeil(Ablauf.name(abschnitte, it), it.startMs) }.sortedBy { it.startMs }
    }
}
