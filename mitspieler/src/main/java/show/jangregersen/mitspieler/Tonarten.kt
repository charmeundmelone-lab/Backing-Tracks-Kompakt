package show.jangregersen.mitspieler

/** Rechnen rund um das Eintragen der Tonarten. Ohne Android, damit es sich testen lässt. */
object Tonarten {
    private val NAMEN = listOf("C", "Db", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")
    private val NAMEN_MOLL = listOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "G#", "A", "Bb", "B")

    val DUR: List<String> = NAMEN
    val MOLL: List<String> = NAMEN_MOLL.map { it + "m" }

    /** Halbton 0–11 und Moll ja/nein. null = etwas Eigenes wie „B dorisch“ oder „G → A“. */
    fun lesen(t: String): Pair<Int, Boolean>? {
        val m = Regex("^([A-Ha-h])([#♯b♭]?)(m|moll|min)?$").find(t.trim()) ?: return null
        val grund = mapOf('C' to 0, 'D' to 2, 'E' to 4, 'F' to 5, 'G' to 7, 'A' to 9, 'B' to 11, 'H' to 11)[m.groupValues[1].uppercase()[0]] ?: return null
        val vor = when (m.groupValues[2]) { "#", "♯" -> 1; "b", "♭" -> -1; else -> 0 }
        return Math.floorMod(grund + vor, 12) to m.groupValues[3].isNotEmpty()
    }

    /** „A#“ und „Bb“ sind dieselbe Taste. */
    fun gleich(a: String, b: String): Boolean = lesen(a).let { it != null && it == lesen(b) }

    /** Was Jan mit Kapo greift, damit [tonart] klingt: A mit Kapo 2 ist Griff G. null = ohne Kapo. */
    fun griff(tonart: String, kapo: Int): String? {
        if (kapo <= 0) return null
        val (ton, moll) = lesen(tonart) ?: return null
        val n = Math.floorMod(ton - kapo, 12)
        return if (moll) MOLL[n] else DUR[n]
    }

    /**
     * Reihenfolge zum Abarbeiten: was fehlt zuerst, darin die Songs des Gigs in Setlisten-Folge, dann der
     * Rest A–Z. Danach die fertigen genauso.
     */
    fun reihenfolge(l: Liste): List<Long> {
        val gig = l.sets.flatMap { it.lieder }.map { it.id }.distinct()
        val platz = gig.withIndex().associate { it.value to it.index }
        return l.archiv.sortedWith(compareBy<Lied>({ it.tonart.isNotBlank() }, { platz[it.id] ?: Int.MAX_VALUE }, { it.titel.lowercase() })).map { it.id }
    }

    /** Der nächste Song ohne Tonart nach [id], sonst der erste überhaupt, null = alle fertig. */
    fun naechsterOhne(folge: List<Long>, id: Long?, l: Liste): Long? {
        val ohne = l.archiv.filter { it.tonart.isBlank() }.map { it.id }.toSet()
        val ab = folge.indexOf(id) + 1
        return (folge.drop(ab) + folge.take(ab)).firstOrNull { it in ohne && it != id }
    }
}

/** Setliste und Archiv so, wie sie aussehen, sobald alles Eingetragene angekommen ist. */
fun Liste.mit(offen: Map<Long, Wunsch>): Liste =
    if (offen.isEmpty()) this else copy(sets = sets.map { s -> s.copy(lieder = s.lieder.map { it.mit(offen) }) }, archiv = archiv.map { it.mit(offen) })

fun Stand.mit(offen: Map<Long, Wunsch>): Stand = if (offen.isEmpty()) this else copy(lied = lied?.mit(offen), danach = danach?.mit(offen))

private fun Lied.mit(offen: Map<Long, Wunsch>): Lied = offen[id]?.let { copy(tonart = it.neu) } ?: this

/**
 * Tonarten, die hier eingetragen, aber vom Mudita noch nicht bestätigt sind. Bestätigt ist erst, was in
 * seiner nächsten Liste steht. Wird vom Bildschirm und vom Verbindungs-Faden benutzt.
 */
class Offene {
    private val offen = LinkedHashMap<Long, Wunsch>()
    /** Alles, was für diesen Song schon hinausging: Kommt das zurück, war es nicht Jan. */
    private val gesendet = HashMap<Long, MutableSet<String>>()
    private var reihe = 0

    @Synchronized fun alle(): Map<Long, Wunsch> = LinkedHashMap(offen)

    @Synchronized fun laden(l: List<Wunsch>) { l.forEach { offen[it.id] = it } }

    /** [lied] mit der Tonart, die TrikTrak zuletzt gemeldet hat. */
    @Synchronized fun eintragen(lied: Lied, neu: String) {
        if (neu == lied.tonart && lied.id !in gesendet) offen.remove(lied.id) else offen[lied.id] = Wunsch(lied.id, lied.tonart, neu)
    }

    /** Was jetzt hinausgeht, reihum, damit ein hängender Eintrag die anderen nicht aufhält. */
    @Synchronized fun naechster(): Wunsch? {
        if (offen.isEmpty()) return null
        val w = offen.values.elementAt(reihe++ % offen.size)
        gesendet.getOrPut(w.id) { mutableSetOf() } += w.neu
        return w
    }

    /** Neue Liste vom Mudita: Bestätigtes streichen, und wo Jan selbst etwas anderes eingetragen hat, gilt seins. */
    @Synchronized fun abgleichen(archiv: List<Lied>): Boolean {
        if (offen.isEmpty()) { gesendet.clear(); return false }
        val da = archiv.associate { it.id to it.tonart }
        val weg = offen.values.filter { w ->
            val t = da[w.id]
            t == null || t == w.neu || (t != w.alt && t !in gesendet[w.id].orEmpty())
        }
        weg.forEach { offen.remove(it.id); gesendet.remove(it.id) }
        return weg.isNotEmpty()
    }
}
