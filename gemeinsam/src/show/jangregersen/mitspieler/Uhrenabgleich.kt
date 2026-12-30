package show.jangregersen.mitspieler

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Findet heraus, um wie viel die Uhr der Anzeige gegen die des Mudita versetzt ist (30.12.). Damit sagt
 * TrikTrak nicht mehr „der Song ist jetzt bei 1:20“ (und das kommt je nach Funk 5 bis 150 ms zu spät an),
 * sondern „er war um soundso viel Uhr deiner Zeit bei 1:20“. Wie lange der Funk brauchte, ist dann egal.
 *
 * Jede Antwort der Anzeige gibt zwei sichere Grenzen: Sie bekam die Zeile nicht vor dem Absenden, und
 * TrikTrak bekam die Antwort nicht vor deren Absenden. Aus vielen Antworten bleibt der engste Bereich
 * übrig, auch wenn der Funk in eine Richtung viel länger braucht als in die andere.
 */
class Uhrenabgleich {
    // Grenzen für „Uhr der Anzeige minus Uhr des Mudita“ in ms, gültig zur Mudita-Zeit [stand].
    private var unten = 0.0
    private var oben = 0.0
    private var stand = 0L
    private var bekannt = false

    /**
     * [raus] und [rein] nach der Uhr des Mudita: Zeile abgeschickt, Antwort da. [da] und [zurueck] nach der
     * Uhr der Anzeige: Zeile angekommen, Antwort abgeschickt.
     */
    @Synchronized fun probe(raus: Long, da: Long, zurueck: Long, rein: Long) {
        if (rein < raus || zurueck < da || zurueck - da > rein - raus + 2) return
        // Die Zeiten sind auf ganze Millisekunden abgeschnitten, deshalb je 1 ms Luft.
        val u = (zurueck - rein - 1).toDouble()
        val o = (da - raus + 1).toDouble()
        if (bekannt) {
            val w = weite(rein)
            unten = max(unten - w, u); oben = min(oben + w, o)
        }
        // Passt nichts mehr zusammen, ging eine Uhr sprunghaft anders: neu anfangen.
        if (!bekannt || unten > oben) { unten = u; oben = o }
        stand = rein; bekannt = true
    }

    /** Zwei Uhren laufen nie ganz gleich schnell, die Grenzen werden mit der Zeit wieder weiter. */
    private fun weite(jetzt: Long): Double = (jetzt - stand).coerceAtLeast(0) * GANG

    /** Zur Mudita-Zeit dazuzählen, dann ist es die Zeit der Anzeige. null = noch keine Antwort. */
    @Synchronized fun versatz(): Long? = if (bekannt) ((unten + oben) / 2).roundToLong() else null

    /** So viele ms kann [versatz] zur Mudita-Zeit [jetzt] höchstens daneben liegen. */
    @Synchronized fun fehler(jetzt: Long): Double = if (bekannt) (oben - unten) / 2 + weite(jetzt) else Double.MAX_VALUE

    private companion object {
        /** 0,1 ms pro Sekunde, reichlich für zwei Handys (üblich sind höchstens 0,05). */
        const val GANG = 0.0001
    }
}
