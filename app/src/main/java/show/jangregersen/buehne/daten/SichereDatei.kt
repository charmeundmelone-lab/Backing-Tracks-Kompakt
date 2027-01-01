package show.jangregersen.buehne.daten

import java.io.File
import java.io.FileOutputStream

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

    /** Inhalt, von [lesen] gedeutet (wirft, wenn er kaputt ist). null = es gibt nichts Lesbares. [kaputt] = die Datei ist da, aber unlesbar. */
    fun <T : Any> laden(kaputt: (Exception) -> Unit = {}, lesen: (String) -> T): T? {
        ausDavor = false
        if (datei.exists()) try { return lesen(datei.readText()) } catch (e: Exception) { kaputt(e) }
        return runCatching { lesen(davor.readText()) }.getOrNull()?.also { ausDavor = true }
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

    private fun tauschen(von: File, nach: File) {
        if (von.renameTo(nach)) return
        // Windows (Tests) benennt nicht über eine vorhandene Datei um.
        nach.delete()
        if (!von.renameTo(nach)) error("${nach.name} lässt sich nicht ersetzen")
    }
}
