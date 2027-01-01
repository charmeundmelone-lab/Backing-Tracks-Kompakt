package show.jangregersen.buehne.daten

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Vom letzten Stand jedes Tages bleibt eine Kopie auf dem Mudita (1.1.2027), auch wenn er wochenlang nicht am Laptop
 * hängt. Ist [datei] samt ihrem Stand davor unlesbar, gilt die neueste lesbare Kopie.
 */
class Tageskopien(private val datei: File, private val behalten: Int = 30) {
    private val ordner = File(datei.parentFile, "sicherung")
    private fun kopien() = ordner.listFiles { f -> f.name.startsWith("${datei.nameWithoutExtension}-") && f.name.endsWith(".json") }.orEmpty().sortedByDescending { it.name }

    /** Vor jedem Speichern: Stammt [datei] von einem früheren Tag, bleibt sie als Kopie dieses Tages liegen. */
    fun merken(heute: LocalDate = LocalDate.now()) {
        if (datei.length() == 0L) return
        val tag = Instant.ofEpochMilli(datei.lastModified()).atZone(ZoneId.systemDefault()).toLocalDate()
        val ziel = File(ordner, "${datei.nameWithoutExtension}-$tag.json")
        if (tag == heute || ziel.exists()) return
        val neu = File(ordner, "kopie.neu")
        runCatching {
            ordner.mkdirs()
            datei.copyTo(neu, overwrite = true)
            Files.move(neu.toPath(), ziel.toPath(), StandardCopyOption.ATOMIC_MOVE)
            kopien().drop(behalten).forEach { it.delete() }
        }.onFailure { neu.delete() }
    }

    fun <T : Any> neueste(lesen: (String) -> T): T? = kopien().firstNotNullOfOrNull { f -> runCatching { lesen(f.readText()) }.getOrNull() }
}

/**
 * Eine Datei, die weder ein Absturz noch ein leerer Akku noch ein voller Speicher zerstört. Geschrieben wird
 * erst daneben (`<name>.neu`), dann umbenannt. Der Stand davor bleibt als `<name>.davor` liegen und springt ein,
 * wenn die Datei selbst kaputt oder weg ist (bis 1.1.2027 stand das in [Ablage]).
 */
class SichereDatei(val datei: File) {
    private val neu = File(datei.parentFile, "${datei.name}.neu")
    private val davor = File(datei.parentFile, "${datei.name}.davor")

    /** Es gilt der Stand davor. Das nächste Speichern darf ihn nicht mit der kaputten Datei überschreiben. */
    var ausDavor = false; private set

    /** Es gab Daten, aber weder die Datei noch der Stand davor war lesbar. */
    var verloren = false; private set

    /** Inhalt, von [lesen] gedeutet (wirft, wenn er kaputt ist). null = es gibt nichts Lesbares. [kaputt] = die Datei ist da, aber unlesbar. */
    fun <T : Any> laden(kaputt: (Exception) -> Unit = {}, lesen: (String) -> T): T? {
        ausDavor = false; verloren = false
        if (datei.exists()) try { return lesen(datei.readText()) } catch (e: Exception) { kaputt(e) }
        val alt = runCatching { lesen(davor.readText()) }.getOrNull()
        ausDavor = alt != null
        verloren = alt == null && (datei.exists() || davor.exists())
        return alt
    }

    /** false = nicht gespeichert (zum Beispiel Speicher voll). Dann ist die alte Datei noch ganz. */
    fun schreiben(text: String): Boolean = try {
        // Erst sicher auf dem Speicher, dann umbenennen: sonst kann die Datei nach einem leeren Akku leer sein.
        FileOutputStream(neu).use { it.write(text.toByteArray()); it.fd.sync() }
        if (!ausDavor && datei.length() > 0) davorMerken()
        tauschen(neu, datei)
        ausDavor = false
        true
    } catch (e: Exception) {
        neu.delete()
        false
    }

    /** Kopieren statt umbenennen: Die Datei ist so in keinem Moment weg (die Werkstatt liest sie auch). Reicht der Platz nicht, bleibt der ältere Stand. */
    private fun davorMerken() {
        val kopie = File(datei.parentFile, "${davor.name}.neu")
        runCatching { datei.copyTo(kopie, overwrite = true); tauschen(kopie, davor) }.onFailure { kopie.delete() }
    }

    /** In einem Zug ersetzen. Klappt es nicht, wirft das hier, und [nach] bleibt, wie es war (bis 1.1.2027 wurde es vorher gelöscht). */
    private fun tauschen(von: File, nach: File) {
        Files.move(von.toPath(), nach.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}
