package show.jangregersen.werkstatt

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 11.12. (Jan: „dieses Synchronisieren ist total kompliziert“): ein Knopf „Abgleichen“ statt
 * „Vom Mudita holen“, „Zum Mudita senden“ und der Seite „Neue Songs“. Hier steht, was der Kasten
 * oben in einem Satz sagt. Die Arbeit selbst macht `abgleichen()` in Main.kt.
 */
data class Abgleichstand(
    val mudita: Boolean,
    val testmodus: Boolean,
    /** Auf dem Mudita liegt noch eine Sendung, die TrikTrak nicht übernommen hat. */
    val wartet: Boolean,
    /** Am Laptop geänderte Songs und Gigs, die der Mudita noch nicht hat. */
    val songs: Int,
    val gigs: Int,
    val plan: NeueSongs.Plan,
    val geholtAm: Long,
    /** Freier Speicher auf dem Mudita in Bytes, null = unbekannt (1.1.2027). */
    val frei: Long? = null
) {
    /** "aus" = kein Mudita, "warnung" = Testmodus, "offen" = es gibt etwas zu tun, "gut" = alles gleich. */
    val art: String get() = when {
        !mudita -> "aus"
        testmodus -> "warnung"
        wartet || songs + gigs > 0 || plan.einlesen -> "offen"
        else -> "gut"
    }

    /** Der Knopf geht nur mit Mudita und ohne Testmodus. */
    val kann: Boolean get() = mudita && !testmodus

    /** Was ansteht, in Jans Worten ("2 neue Songs: …", "3 geänderte Songs"). */
    private fun teile(): List<String> = buildList {
        val neu = plan.neu
        if (neu.isNotEmpty()) add((if (neu.size == 1) "1 neuer Song: " else "${neu.size} neue Songs: ") + kurz(neu))
        val f = plan.fassungen
        if (f.isNotEmpty()) add((if (f.size == 1) "neue Fassung von " else "neue Fassungen von ") + kurz(f))
        if (songs > 0) add(if (songs == 1) "1 geänderter Song" else "$songs geänderte Songs")
        if (gigs > 0) add(if (gigs == 1) "1 geänderter Gig" else "$gigs geänderte Gigs")
        if (wartet) add("eine ältere Sendung wartet noch auf dem Mudita")
    }

    fun satz(jetzt: Long = System.currentTimeMillis()): String {
        val was = teile()
        val platz = NeueSongs.platzKnapp(frei)?.let { " $it" }.orEmpty()
        return when (art) {
            "warnung" -> TESTMODUS
            "aus" -> "Mudita nicht angeschlossen." +
                (if (was.isEmpty()) "" else " Bereit liegen: ${was.joinToString(", ")}.") +
                " Kabel dran und entsperren, dann „Abgleichen“."
            "offen" -> "Bereit zum Abgleichen: ${was.joinToString(", ")}.$platz"
            else -> "Alles gleich mit dem Mudita" + (if (geholtAm > 0) " (abgeglichen ${wann(geholtAm, jetzt)})." else ".") + platz
        }
    }

    companion object {
        const val TESTMODUS = "Achtung: TrikTrak steckt im Testmodus. So kommt nichts von hier an, und auf der Bühne " +
            "stellt TrikTrak die Lautstärke nicht auf voll. Bitte Claude Bescheid sagen."

        private fun kurz(titel: List<String>) = titel.take(3).joinToString(", ") + if (titel.size > 3) " …" else ""

        /** "heute 14:45" oder "10.12. 09:30". */
        fun wann(ms: Long, jetzt: Long, zone: ZoneId = ZoneId.systemDefault()): String {
            val t = Instant.ofEpochMilli(ms).atZone(zone)
            val heute = Instant.ofEpochMilli(jetzt).atZone(zone).toLocalDate()
            return if (t.toLocalDate() == heute) "heute " + t.format(DateTimeFormatter.ofPattern("HH:mm"))
            else t.format(DateTimeFormatter.ofPattern("dd.MM. HH:mm"))
        }
    }
}
