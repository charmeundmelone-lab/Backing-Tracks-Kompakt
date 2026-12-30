package show.jangregersen.mitspieler

/** Eine Zeile der Setliste. [lied] null = Überschrift des Sets, [spontan] = steht nicht im Set, kommt aus dem Archiv. */
data class Zeile(val set: SetInfo, val lied: Lied?, val spontan: Boolean = false)

/**
 * Die Setliste mit Jans Spontan-Songs an ihrer Stelle, wie auf dem Mudita: der laufende vor dem ersten
 * offenen Song, der nächste gleich hinter dem laufenden.
 */
fun zeilen(l: Liste, s: Stand): List<Zeile> {
    val imGig = l.sets.flatMap { it.lieder }.map { it.id }.toSet()
    return l.sets.flatMap { set ->
        val z = set.lieder.map { Zeile(set, it) }.toMutableList()
        if (set.id == s.setId) {
            val jetzt = s.lied
            if (jetzt != null && jetzt.id !in imGig) z.add(z.indexOfFirst { it.lied?.gespielt == false }.let { if (it < 0) z.size else it }, Zeile(set, jetzt, true))
            val danach = s.danach
            if (danach != null && danach.id !in imGig && danach.id != jetzt?.id) z.add(z.indexOfFirst { it.lied?.id == jetzt?.id } + 1, Zeile(set, danach, true))
        }
        listOf(Zeile(set, null)) + z
    }
}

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
    /** Sekunden, bis die Band vom Track einsetzt. 0 = spielt schon oder unbekannt. */
    val bandInSek: Int = 0,
) {
    /** Der nächste Teil steht vor der Tür: Zeile hervorheben. */
    val teilNah: Boolean get() = teilGleich != null && lage == Lage.LAEUFT && teilInSek <= NAH_SEK
    val bandNah: Boolean get() = bandInSek in 1..NAH_SEK && lage == Lage.LAEUFT

    companion object {
        const val NAH_SEK = 8
        /** Setzt die Band so früh ein, zählt nur sie: Der erste Songteil käme daneben mit einer zweiten Zahl. */
        const val VORZAEHLER_MS = 16_000L
        /** So lange nach dem Start gilt ein Song als eben gestartet (Startsignal). */
        const val FRISCH_MS = 4_000L
        /** Die letzten Sekunden der Pause stehen groß über allem. */
        const val COUNTDOWN_SEK = 3

        /** [seitMs] = Zeit, seit [s] angekommen ist. */
        fun von(s: Stand, seitMs: Long): Ansicht {
            val seit = seitMs.coerceAtLeast(0)
            val pos = when (s.lage) {
                Lage.LAEUFT -> (s.positionMs + seit).let { if (s.dauerMs > 0) it.coerceAtMost(s.dauerMs) else it }
                else -> s.positionMs
            }
            val rest = if (s.lage == Lage.PAUSE) (s.restSek - (seit / 1000).toInt()).coerceAtLeast(0) else s.restSek
            val zeigen = s.lage == Lage.LAEUFT || s.lage == Lage.ANGEHALTEN
            val vorBand = zeigen && pos < s.bandMs
            val mitTeilen = zeigen && !(vorBand && s.bandMs <= VORZAEHLER_MS)
            val i = if (mitTeilen) s.teilBei(pos) else -1
            val gleich = if (mitTeilen) s.teile.getOrNull(i + 1) else null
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
                bandInSek = if (vorBand) ((s.bandMs - pos + 999) / 1000).toInt() else 0,
            )
        }

        fun zeit(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return "%d:%02d".format(s / 60, s % 60) }

        /** „A#“ → „A♯ / B♭“ wäre zu lang: nur schöne Zeichen, sonst genau wie in TrikTrak eingetragen. */
        fun tonart(t: String): String = t.trim().let { if (it.isEmpty()) "–" else it.replace("#", "♯").replace(Regex("(?<=^[A-H])b"), "♭") }
    }
}
