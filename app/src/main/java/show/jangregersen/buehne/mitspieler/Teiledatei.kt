package show.jangregersen.buehne.mitspieler

import java.io.File

/** Songteile und Takte aus Studio One (`files/mitspieler-teile.txt`). Liest nur neu, wenn sich die Datei geändert hat. */
class Teiledatei(ordner: File) {
    private val datei = File(ordner, "mitspieler-teile.txt")
    private var gelesen: Pair<Long, Map<Long, Bericht.Gemessen>>? = null

    @Synchronized
    fun lesen(): Map<Long, Bericht.Gemessen> {
        val stempel = datei.lastModified()
        gelesen?.takeIf { it.first == stempel }?.let { return it.second }
        val m = if (stempel == 0L) emptyMap() else runCatching { Bericht.ausDatei(datei.readText()) }.getOrDefault(emptyMap())
        gelesen = stempel to m
        return m
    }
}
