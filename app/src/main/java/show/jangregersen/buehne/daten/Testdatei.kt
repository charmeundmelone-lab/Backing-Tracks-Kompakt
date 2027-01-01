package show.jangregersen.buehne.daten

import java.io.File

/**
 * Die Schalter für Tests am Gerät (`testmodus`, `test-leise` …) sind leere Dateien im App-Ordner. Bricht ein Test ab,
 * bleiben sie liegen: Am 5. und 6.12. spielte Jan so, ohne es zu wissen, im Testmodus und ohne volle Lautstärke.
 * Seit 1.1.2027 gilt so eine Datei nur zwei Stunden lang, und ein Start danach räumt sie weg.
 */
object Testdatei {
    const val FRIST_MS = 2 * 60 * 60 * 1000L
    private val ALLE = listOf("testmodus", "test-leise", "test-gedrosselt", "test-fuss", "test-lesezeile")

    /** Liegt [name] in [ordner], und zwar von eben? */
    fun liegt(ordner: File, name: String, jetzt: Long = System.currentTimeMillis()): Boolean = frisch(File(ordner, name), jetzt)

    fun aufraeumen(ordner: File, jetzt: Long = System.currentTimeMillis()) {
        ALLE.map { File(ordner, it) }.filter { it.exists() && !frisch(it, jetzt) }.forEach { it.delete() }
    }

    // Eine Minute nach vorn erlaubt: Die Uhr kann sich zwischen Anlegen und Nachsehen gestellt haben.
    private fun frisch(f: File, jetzt: Long): Boolean = f.exists() && jetzt - f.lastModified() in -60_000L..FRIST_MS
}
