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
    /** Die Pause ist in diesem Moment abgelaufen, der Song startet. Die Meldung dazu ist noch unterwegs. */
    val startetJetzt: Boolean = false,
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
        /** So lange nach Ablauf der Pause wird auf die Bestätigung gewartet, danach zeigt die Anzeige wieder, was sie weiß. */
        const val START_WARTEN_MS = 600L

        /** So lange dauert es vom Ausrechnen, bis das Bild leuchtet: am Nothing Phone 14 ms Zeichnen (gemessen) und das nächste Bild abwarten. */
        const val VORLAUF_MS = 25L
        /** So oft rücken die Balken beim Spielen weiter. */
        private const val BALKEN_MS = 250L

        /**
         * Millisekunden, bis sich die nächste Zahl ändert oder der nächste Teil beginnt. Genau dann wird neu
         * gezeichnet, statt mehrmals pro Sekunde auf gut Glück nachzusehen.
         */
        fun bisWechsel(s: Stand, seitMs: Long): Long {
            val seit = seitMs.coerceAtLeast(0)
            return when (s.lage) {
                Lage.PAUSE -> 1000 - seit % 1000
                Lage.LAEUFT -> {
                    val pos = s.positionMs + seit
                    // Die Restzeit springt gleich nach der vollen Sekunde, „Band in“ und „dann …“ genau auf ihr.
                    val rest = if (s.dauerMs > pos) (s.dauerMs - pos) % 1000 + 1 else BALKEN_MS
                    val ziele = listOf(s.bandMs, s.teile.firstOrNull { it.startMs > pos }?.startMs ?: 0L)
                    ziele.filter { it > pos }.map { (it - pos - 1) % 1000 + 1 }.plus(rest).min().coerceAtMost(BALKEN_MS)
                }
                else -> 1000L
            }.coerceIn(1L, 1000L)
        }

        /** [seitMs] = Zeit, seit [s] galt. */
        fun von(s: Stand, seitMs: Long): Ansicht {
            val seit = seitMs.coerceAtLeast(0)
            val pos = when (s.lage) {
                // Unter 0 ist der Ton noch auf dem Weg zum Lautsprecher.
                Lage.LAEUFT -> (s.positionMs + seit).coerceAtLeast(0).let { if (s.dauerMs > 0) it.coerceAtMost(s.dauerMs) else it }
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
                startetJetzt = s.lage == Lage.PAUSE && s.restSek > 0 && seit - s.restSek * 1000L in 0 until START_WARTEN_MS,
            )
        }

        fun zeit(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return "%d:%02d".format(s / 60, s % 60) }

        /** „A#“ → „A♯ / B♭“ wäre zu lang: nur schöne Zeichen, sonst genau wie in TrikTrak eingetragen. */
        fun tonart(t: String): String = t.trim().let { if (it.isEmpty()) "–" else it.replace("#", "♯").replace(Regex("(?<=^[A-H])b"), "♭") }
    }
}
