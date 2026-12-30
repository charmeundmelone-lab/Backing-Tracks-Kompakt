package show.jangregersen.buehne.audio

/**
 * Rechnet um, welche Stelle im Song gerade gespielt wird, wenn unterwegs Nähte liegen (30.12.: Teil
 * wiederholen, zum Schluss springen). Ohne Naht ist das einfach „Anfang plus gespielte Frames“.
 * Die Tonausgabe hat immer etwas Vorrat: Nach dem Mischen einer Naht ist noch eine Weile die Zeit
 * davor zu hören, darum gilt jede Naht erst, wenn so viele Frames wirklich gespielt sind.
 */
class Stellenplan {
    private class Stueck(val abGespielt: Long, val lied: Long)
    private val stuecke = ArrayList<Stueck>()

    init { neu(0) }

    /** Sprung mit geleertem Puffer: von vorn zählen, ab Songstelle [lied]. */
    fun neu(lied: Long) { stuecke.clear(); stuecke += Stueck(0, lied) }

    /** Nach [abGespielt] gemischten Frames geht es an der Songstelle [lied] weiter. */
    fun naht(abGespielt: Long, lied: Long) { stuecke += Stueck(abGespielt, lied) }

    fun stelle(gespielt: Long): Long {
        var i = stuecke.size - 1
        while (i > 0 && stuecke[i].abGespielt > gespielt) i--
        // Was lange vorbei ist, braucht niemand mehr (Schleife über viele Runden).
        if (i > 1) { repeat(i - 1) { stuecke.removeAt(0) }; i = 1 }
        return stuecke[i].lied + gespielt - stuecke[i].abGespielt
    }
}
