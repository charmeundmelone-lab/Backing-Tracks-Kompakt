package show.jangregersen.mitspieler

/**
 * Was die Anzeige in diesem Moment zeigt, ausgerechnet aus der letzten Meldung und der eigenen Uhr.
 * Ohne Android, damit es sich testen lässt.
 */
data class Ansicht(
    val lage: Lage,
    /** Stelle im Song, nach der eigenen Uhr weitergezählt. */
    val positionMs: Long,
    /** Sekunden, bis der Song startet (nur in der Pause). */
    val startInSek: Int,
    val teilJetzt: String?,
    val teilGleich: String?,
    /** Sekunden bis [teilGleich]. */
    val teilInSek: Int,
    /** 0..1 durch den laufenden Teil. */
    val teilAnteil: Float,
) {
    /** Der nächste Teil steht vor der Tür: Zeile hervorheben. */
    val teilNah: Boolean get() = teilGleich != null && lage == Lage.LAEUFT && teilInSek <= NAH_SEK

    companion object {
        const val NAH_SEK = 8

        /** [seitMs] = Zeit, seit [s] angekommen ist. */
        fun von(s: Stand, seitMs: Long): Ansicht {
            val seit = seitMs.coerceAtLeast(0)
            val pos = when (s.lage) {
                Lage.LAEUFT -> (s.positionMs + seit).let { if (s.dauerMs > 0) it.coerceAtMost(s.dauerMs) else it }
                else -> s.positionMs
            }
            val rest = if (s.lage == Lage.PAUSE) (s.restSek - (seit / 1000).toInt()).coerceAtLeast(0) else s.restSek
            val zeigen = s.lage == Lage.LAEUFT || s.lage == Lage.ANGEHALTEN
            val i = if (zeigen) s.teilBei(pos) else -1
            val gleich = if (zeigen) s.teile.getOrNull(i + 1) else null
            val anfang = if (i >= 0) s.teile[i].startMs else 0L
            val ende = gleich?.startMs ?: s.dauerMs
            return Ansicht(
                lage = s.lage,
                positionMs = pos,
                startInSek = rest,
                teilJetzt = s.teile.getOrNull(i)?.name,
                teilGleich = gleich?.name,
                teilInSek = if (gleich != null) ((gleich.startMs - pos + 999) / 1000).toInt() else 0,
                teilAnteil = if (ende > anfang) ((pos - anfang).toFloat() / (ende - anfang)).coerceIn(0f, 1f) else 0f,
            )
        }

        fun zeit(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return "%d:%02d".format(s / 60, s % 60) }

        /** „A#“ → „A♯ / B♭“ wäre zu lang: nur schöne Zeichen, sonst genau wie in TrikTrak eingetragen. */
        fun tonart(t: String): String = t.trim().let { if (it.isEmpty()) "–" else it.replace("#", "♯").replace(Regex("(?<=^[A-H])b"), "♭") }
    }
}
