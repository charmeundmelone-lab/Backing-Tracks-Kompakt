package show.jangregersen.buehne.audio

import java.io.File

/**
 * Welche Lautstärke galt, bevor TrikTrak auf voll gestellt hat (26.12., Jan: „wenn ich schließe, dann
 * bleibt die Lautstärke immer voll aufgerissen“).
 *
 * Android führt die Medienlautstärke pro Ausgang (Lautsprecher, Bluetooth, USB, Kabel). Darum steht hier
 * eine Stufe pro Ausgang, und zwar in einer Datei: Wird TrikTrak hart beendet, wusste der nächste Start
 * bisher nicht mehr, was vorher galt, und hielt die volle Stufe für Jans eigene.
 */
class LautstaerkeMerker(private val datei: File) {
    private val stufen: MutableMap<String, Int> = lesen(runCatching { datei.readText() }.getOrDefault("")).toMutableMap()

    /** TrikTrak hält [ausgang] gerade fest oder will es gleich tun; er steht im Moment auf [jetzt]. */
    fun merken(ausgang: String, jetzt: Int, voll: Int) {
        val alt = stufen[ausgang]
        // Steht er noch nicht auf voll, gilt diese Stufe, außer wir halten ihn schon (dann hat ihn nur
        // eine Taste kurz verstellt). Steht er auf voll und wir kennen eine Stufe, war das voll von uns.
        // Ein gemerktes „voll“ ist nur ein Notbehelf (z. B. Kopfhörer gerade erst verbunden): Die erste
        // echte Stufe darunter ersetzt es.
        if (alt == null || (jetzt < voll && (ausgang !in gehalten || alt >= voll))) setzen(ausgang, jetzt)
        gehalten += ausgang
    }

    /**
     * TrikTrak lässt los: Auf welche Stufe soll [ausgang] zurück? null = nichts zu tun. Hat Jan ihn
     * inzwischen selbst verstellt (nicht mehr voll und nicht mehr gehalten), bleibt seine Stufe.
     */
    fun zurueck(ausgang: String, jetzt: Int, voll: Int): Int? {
        val hielt = ausgang in gehalten
        gehalten.clear()
        val alt = stufen[ausgang] ?: return null
        stufen.remove(ausgang)
        schreiben()
        return alt.takeIf { it != jetzt && (hielt || jetzt >= voll) }
    }

    /** Ausgänge, die TrikTrak seit dem letzten Loslassen auf voll gestellt hat. */
    private val gehalten = mutableSetOf<String>()

    private fun setzen(ausgang: String, stufe: Int) {
        if (stufen[ausgang] == stufe) return
        stufen[ausgang] = stufe
        schreiben()
    }

    private fun schreiben() {
        runCatching { if (stufen.isEmpty()) datei.delete() else datei.writeText(stufen.entries.joinToString("\n") { "${it.key}=${it.value}" }) }
    }

    companion object {
        fun lesen(text: String): Map<String, Int> = text.lines().mapNotNull { z ->
            val stufe = z.substringAfter('=', "").trim().toIntOrNull()?.takeIf { it >= 0 } ?: return@mapNotNull null
            z.substringBefore('=').trim().takeIf { it.isNotEmpty() }?.let { it to stufe }
        }.toMap()

        /**
         * Soll TrikTrak die volle Lautstärke halten? Ja, solange es zu sehen ist oder ein Song bzw. eine
         * Pause läuft. In der Set-Pause danach auch bei gesperrtem oder dunklem Bildschirm (21.11.).
         * Hat Jan TrikTrak [verlassen] (Home, andere App, geschlossen), gibt es die Lautstärke sofort frei.
         */
        fun halten(sichtbar: Boolean, spielt: Boolean, showLaeuft: Boolean, verlassen: Boolean): Boolean =
            sichtbar || spielt || (showLaeuft && !verlassen)
    }
}
