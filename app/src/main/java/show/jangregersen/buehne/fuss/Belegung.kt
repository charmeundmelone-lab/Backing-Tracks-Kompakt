package show.jangregersen.buehne.fuss

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * Was ein Taster tun kann. [kurz] steht in Hinweisen, [titel] und [text] in der Auswahl.
 * [genau] = braucht die genauen Songteile aus Studio One, geht also nicht bei jedem Song.
 */
enum class Tat(val kurz: String, val titel: String, val text: String, val genau: Boolean = false) {
    PLAY("Play", "Play / Pause", "Startet, hält an, spielt weiter"),
    STOPP("Stopp", "Stopp", "Hält an, zurück zum Anfang"),
    VOR("weiter", "Weiterblättern", "Im Text und in der Setliste"),
    ZURUECK("zurück", "Zurückblättern", "Im Text und in der Setliste"),
    BAND("Band weg", "Band weg / wieder da", "Publikum singt, nur Click läuft"),
    SCHLEIFE("Schleife", "Teil im Kreis", "Läuft, bis du nochmal trittst", genau = true),
    NOCHMAL("nochmal", "Teil einmal mehr", "Der Teil kommt gleich noch mal", genau = true),
    REFRAIN("Refrain", "Zum letzten Refrain", "Sobald dieser Teil zu Ende ist", genau = true),
    SCHLUSS("Schluss", "Zum Schluss", "Sobald dieser Teil zu Ende ist", genau = true),
    VON_VORN("von vorn", "Von vorn", "Fehlstart: sofort noch mal"),
    WARTEN("warten", "Pause anhalten", "Für Ansagen zwischen zwei Songs"),
    NICHTS("nichts", "Nichts", "Der Taster ist aus"),
}

/** Welcher Taster was tut. Gespeichert in `files/fussbelegung.txt`, eine Zeile je Taster: `A=PLAY`. */
class Belegung(ordner: File) {
    private val datei = File(ordner, "fussbelegung.txt")
    private val _stand = MutableStateFlow(lesen(runCatching { datei.readText() }.getOrDefault("")))
    val stand: StateFlow<Map<Taste, Tat>> = _stand

    fun tat(t: Taste): Tat = _stand.value.getValue(t)

    fun setzen(t: Taste, was: Tat) = alle(_stand.value + (t to was))

    fun grundbelegung() = alle(GRUND)

    private fun alle(m: Map<Taste, Tat>) {
        _stand.value = m
        runCatching { datei.writeText(schreiben(m)) }
    }

    companion object {
        /** Womit der Fußschalter ausgeliefert ist (30.12.). */
        val GRUND = mapOf(Taste.A to Tat.PLAY, Taste.B to Tat.STOPP, Taste.C to Tat.ZURUECK, Taste.D to Tat.VOR)

        fun schreiben(m: Map<Taste, Tat>) = Taste.entries.joinToString("\n") { "$it=${m[it] ?: GRUND.getValue(it)}" }

        /** Fehlt etwas oder ist es unbekannt, gilt für diesen Taster die Grundbelegung. */
        fun lesen(text: String): Map<Taste, Tat> {
            val da = text.lines().mapNotNull { z ->
                val t = Taste.entries.firstOrNull { it.name == z.substringBefore('=').trim() }
                val w = Tat.entries.firstOrNull { it.name == z.substringAfter('=', "").trim() }
                if (t == null || w == null) null else t to w
            }.toMap()
            return GRUND + da
        }

        /** „A Play · B Stopp · C zurück · D weiter“ */
        fun kurz(m: Map<Taste, Tat>) = Taste.entries.joinToString(" · ") { "$it ${m.getValue(it).kurz}" }
    }
}
