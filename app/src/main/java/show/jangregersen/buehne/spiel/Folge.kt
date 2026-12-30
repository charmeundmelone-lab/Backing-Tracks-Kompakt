package show.jangregersen.buehne.spiel

import show.jangregersen.buehne.daten.Bestand
import show.jangregersen.buehne.daten.SetListe
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.kommtNach
import show.jangregersen.buehne.daten.weiterNach

/**
 * Was nach dem jetzigen Song kommt (30.12.). Eine Rechnung für alle: Leiste, Textseite, große Anzeige
 * zwischen den Songs und Mitspieler-Handy. Vorher rechnete jede Seite selbst.
 *
 * [song] null = nichts mehr (Set-Ende), oder ohne Set noch nichts gewählt ([ohneSet]).
 * [folgeSet] = danach beginnt ein anderes Set. [weiter] = es geht von selbst weiter (Pause, dann Start).
 */
class Folge(val song: Song?, val folgeSet: SetListe?, val ohneSet: Boolean, val weiter: Boolean)

fun folge(b: Bestand, z: Buehne.Zustand): Folge {
    val set = b.set(z.setId)
    val folgeSet = b.set(z.setDanach)
    // Ein gewähltes Folge-Set geht vor, auch wenn gerade ein freier Song ohne Set läuft.
    val ohneSet = folgeSet == null && (z.setId == null || z.setDanach == OHNE_SET)
    val kommt = when {
        ohneSet -> b.song(z.danachIn(null))
        folgeSet != null -> b.kommtNach(folgeSet.id, null, z.danachIn(folgeSet.id))
        else -> b.kommtNach(z.setId, z.songId, z.danachIn(z.setId))
    }
    return Folge(kommt, folgeSet, ohneSet, kommt != null && !ohneSet && folgeSet == null && set?.weiterNach(b.song(z.songId)) == true)
}

/** Was Jan für [kommt] am Kapo tun muss, wenn vorher [vorher] lief. [wechsel] = er muss umgreifen. */
data class KapoSchritt(val wechsel: Boolean, val text: String)

fun kapoSchritt(vorher: Song?, kommt: Song): KapoSchritt? {
    if (vorher == null) return null
    val alt = vorher.kapo.coerceAtLeast(0)
    val neu = kommt.kapo.coerceAtLeast(0)
    return when {
        alt == neu -> KapoSchritt(false, "bleibt so")
        alt == 0 -> KapoSchritt(true, "aufsetzen")
        neu == 0 -> KapoSchritt(true, "abnehmen, war $alt")
        else -> KapoSchritt(true, "umsetzen, war $alt")
    }
}
