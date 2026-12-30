package show.jangregersen.buehne.spiel

import show.jangregersen.mitspieler.SongTeil

/** Ohne Lücke von [abMs] nach [nachMs]. [name] = der Teil, der danach kommt. */
data class Sprung(val abMs: Long, val nachMs: Long, val name: String)

/**
 * Wohin springt „Teil nochmal“, „Zum Schluss“ usw.? (30.12., Fußschalter.) Nur Rechnen, kein Android.
 * Jeder Sprung liegt am Ende des laufenden Teils, also dort, wo die Musik ohnehin neu ansetzt. Gegeben
 * wird immer auch der Sprung am Ende des nächsten Teils: Tritt Jan so knapp vor der Grenze, dass der Ton
 * schon gemischt ist, meint er den Teil, der gerade kommt.
 */
object Sprungplan {
    private val SCHLUSS = Regex("^(Outro|Schluss|Tag|Ende|Coda)\\b.*", RegexOption.IGNORE_CASE)
    private val REFRAIN = Regex("^(Kurzer )?Refrain\\b.*", RegexOption.IGNORE_CASE)

    fun teilBei(teile: List<SongTeil>, posMs: Long): Int = teile.indexOfLast { it.startMs <= posMs }

    /** Den laufenden Teil noch einmal. Der letzte Teil geht nicht: Dahinter ist der Track zu Ende. */
    fun nochmal(teile: List<SongTeil>, posMs: Long): List<Sprung> = ab(teile, posMs) { i -> i }

    /** Nach diesem Teil direkt zum Schluss: der erste der Schlussteile am Ende, sonst der letzte Teil. */
    fun zumSchluss(teile: List<SongTeil>, posMs: Long): List<Sprung> {
        var ziel = teile.lastIndex
        if (ziel < 1) return emptyList()
        if (SCHLUSS.matches(teile[ziel].name)) while (ziel > 1 && SCHLUSS.matches(teile[ziel - 1].name)) ziel--
        return ab(teile, posMs) { i -> ziel.takeIf { it > i + 1 } }
    }

    /** Nach diesem Teil direkt zum letzten Refrain. */
    fun zumLetztenRefrain(teile: List<SongTeil>, posMs: Long): List<Sprung> {
        val ziel = teile.indexOfLast { REFRAIN.matches(it.name) }
        return if (ziel < 1) emptyList() else ab(teile, posMs) { i -> ziel.takeIf { it > i + 1 } }
    }

    private fun ab(teile: List<SongTeil>, posMs: Long, ziel: (Int) -> Int?): List<Sprung> {
        val jetzt = teilBei(teile, posMs).coerceAtLeast(0)
        return listOf(jetzt, jetzt + 1).mapNotNull { i ->
            val ende = teile.getOrNull(i + 1)?.startMs ?: return@mapNotNull null
            ziel(i)?.let { Sprung(ende, teile[it].startMs, teile[it].name) }
        }
    }

    /** Alle Taktanfänge nach [posMs], für „Band weg“ auf der Eins. */
    fun taktNach(takte: List<Long>, posMs: Long): Long? = takte.firstOrNull { it > posMs }
}
