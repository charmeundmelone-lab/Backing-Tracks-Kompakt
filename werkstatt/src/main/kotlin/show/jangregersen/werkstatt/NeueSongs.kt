package show.jangregersen.werkstatt

import show.jangregersen.buehne.daten.Bestand
import java.io.File
import java.net.URLDecoder

/**
 * B12: Neue oder neu exportierte Songs vom Laptop auf den Mudita. Maßgeblich sind Jans fertige
 * WAVs in `Music\Backing Tracks\Nothingphone` (Entscheidung 13.11.). Die Werkstatt vergleicht
 * sie mit den Dateien auf dem Mudita, kopiert die gewählten per USB in denselben Ordner, und
 * TrikTrak liest den Ordner danach selbst neu (Flag `neuSuchen` in eingang.json).
 */
object NeueSongs {
    val laptopOrdner = File(System.getProperty("user.home"), "Music/Backing Tracks/Nothingphone")
    const val STANDARD_ORDNER = "/sdcard/Music/Backing Tracks/Nothingphone"
    private val AUDIO = setOf("wav", "mp3", "m4a", "flac", "ogg", "aac")

    fun istAudio(name: String) = name.substringAfterLast('.', "").lowercase() in AUDIO

    /**
     * Ordner auf dem Mudita, aus dem TrikTrak seine Stereo-Songs hat: aus dem Pfad eines Songs
     * ("content://…/tree/primary%3AMusic%2FBacking%20Tracks%2FNothingphone/document/…").
     */
    fun muditaOrdner(b: Bestand): String {
        for (s in b.songs) {
            val baum = Regex("/tree/([^/]+)/document/").find(s.pfad)?.groupValues?.get(1) ?: continue
            val pfad = URLDecoder.decode(baum, "UTF-8")
            if (pfad.startsWith("primary:")) return "/sdcard/" + pfad.removePrefix("primary:")
        }
        return STANDARD_ORDNER
    }

    /** Dateiname, der zu einem Song gehört (nur Stereo-Songs aus einer Datei), sonst null. */
    fun dateiname(pfad: String): String? {
        if ("||" in pfad) return null
        val dok = pfad.substringAfterLast("/document/", "").ifEmpty { return null }
        return URLDecoder.decode(dok, "UTF-8").substringAfterLast('/')
    }

    enum class Stand { NEU, GLEICH, ANDERS, UNBEKANNT }

    data class Datei(val name: String, val groesse: Long, val stand: Stand, val titel: String?)

    /**
     * Vergleich Laptop ↔ Mudita. [mudita] = Dateiname → Größe auf dem Mudita (null = Mudita nicht
     * angeschlossen; dann zählt nur, ob es schon einen Song mit diesem Dateinamen gibt).
     */
    fun vergleichen(laptop: List<Pair<String, Long>>, b: Bestand, mudita: Map<String, Long>?): List<Datei> {
        val songVon = b.songs.mapNotNull { s -> dateiname(s.pfad)?.let { it.lowercase() to s.titel } }.toMap()
        val dort = mudita?.mapKeys { it.key.lowercase() }
        return laptop.filter { istAudio(it.first) }.sortedBy { it.first.lowercase() }.map { (name, groesse) ->
            val titel = songVon[name.lowercase()]
            val stand = when {
                dort == null -> if (titel != null) Stand.UNBEKANNT else Stand.NEU
                name.lowercase() !in dort -> Stand.NEU
                dort[name.lowercase()] == groesse -> Stand.GLEICH
                else -> Stand.ANDERS
            }
            Datei(name, groesse, stand, titel)
        }
    }

    /**
     * 11.12. (ein Knopf „Abgleichen“): was mit den Musikdateien zu tun ist. [kopieren] = fehlt auf
     * dem Mudita oder ist dort anders. [neu] = Titel, die TrikTrak noch nicht als Song kennt, auch
     * wenn die Datei schon dort liegt (so am 11.12. nach dem Testmodus). [fassungen] = bekannte
     * Songs mit neu exportierter Datei.
     */
    data class Plan(val kopieren: List<String>, val neu: List<String>, val fassungen: List<String>) {
        /** TrikTrak muss den Musikordner neu lesen. */
        val einlesen: Boolean get() = kopieren.isNotEmpty() || neu.isNotEmpty()
    }

    fun plan(dateien: List<Datei>) = Plan(
        kopieren = dateien.filter { it.stand == Stand.NEU || it.stand == Stand.ANDERS }.map { it.name },
        neu = dateien.filter { it.titel == null }.map { it.name.substringBeforeLast('.') },
        fassungen = dateien.mapNotNull { d -> d.titel?.takeIf { d.stand == Stand.ANDERS } }
    )

    /** Ausgabe von `stat -c '%s|%n'` im Mudita-Ordner → Dateiname → Größe. */
    fun statLesen(ausgabe: String): Map<String, Long> = ausgabe.lines().mapNotNull { z ->
        val i = z.indexOf('|')
        if (i <= 0) null else z.substring(0, i).trim().toLongOrNull()?.let { z.substring(i + 1).trim().substringAfterLast('/') to it }
    }.toMap()

    // ── Platz auf dem Mudita (1.1.2027, Jan: „kein speicherplatz auf n mudita“) ─────

    /** So viel bleibt auf dem Mudita immer frei, sonst wird Android selbst zäh, und TrikTrak könnte Sets nicht mehr speichern. */
    private const val RESERVE = 300_000_000L
    /** Darunter steht es schon oben im Kasten, bevor ein neuer Song nicht mehr passt. */
    private const val KNAPP = 1_000_000_000L

    /** Zeile „frei=<Blöcke> <Blockgröße>“ aus `stat -f` → freie Bytes. */
    fun freiLesen(ausgabe: String): Long? = Regex("frei=(\\d+) (\\d+)").find(ausgabe)?.let { it.groupValues[1].toLong() * it.groupValues[2].toLong() }

    /** Passen [brauche] Bytes noch auf den Mudita? null = ja, oder es ließ sich nicht feststellen ([frei] null). Sonst der Satz für Jan. */
    fun platzFehlt(brauche: Long, frei: Long?): String? =
        if (frei == null || brauche == 0L || brauche + RESERVE <= frei) null
        else "Auf dem Mudita ist zu wenig Platz: Die Songs brauchen ${menge(brauche)}, frei sind ${menge(frei)}. Es wurde nichts kopiert. " +
            "Am meisten bringt es, auf dem Mudita geladene Podcasts und Hörbücher zu löschen."

    fun platzKnapp(frei: Long?): String? = frei?.takeIf { it < KNAPP }?.let { "Auf dem Mudita sind nur noch ${menge(it)} frei." }

    /** „280 MB“ oder „4,1 GB“. */
    fun menge(bytes: Long): String =
        if (bytes < 1_000_000_000L) "${(bytes + 500_000) / 1_000_000} MB" else "%.1f GB".format(java.util.Locale.GERMANY, bytes / 1e9)
}
