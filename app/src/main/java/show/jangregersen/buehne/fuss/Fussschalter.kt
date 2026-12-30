package show.jangregersen.buehne.fuss

import android.view.KeyEvent

/** Die vier Taster des Chocolate, von links nach rechts. */
enum class Taste { A, B, C, D }

/**
 * Der Chocolate als Tastatur: A bis D schicken F1 bis F4 (30.12. im Programm „Midi Suite“ eingestellt,
 * „Custom Keyboard“). MIDI über Funk kommt vom Chocolate Plus an Android nicht an. F-Tasten statt Pfeile:
 * Einen Pfeil verschluckt Android, wenn vorher der Bildschirm berührt wurde.
 */
fun tasteVonCode(code: Int): Taste? = when (code) {
    KeyEvent.KEYCODE_F1 -> Taste.A
    KeyEvent.KEYCODE_F2 -> Taste.B
    KeyEvent.KEYCODE_F3 -> Taste.C
    KeyEvent.KEYCODE_F4 -> Taste.D
    else -> null
}

/** Eine MIDI-Meldung:[art] ist 0x80 bis 0xE0, [kanal] 0 bis 15. */
data class Meldung(val art: Int, val kanal: Int, val d1: Int, val d2: Int = 0)

/**
 * Liest Bluetooth-MIDI-Pakete (Kopfbyte, dann Zeitbyte + Meldung, auch mehrere pro Paket).
 * SysEx wird übersprungen, auch wenn es über mehrere Pakete geht. Kaputte Pakete geben nichts zurück.
 */
class MidiLeser {
    private var sysex = false

    fun lesen(p: ByteArray): List<Meldung> {
        if (p.size < 2 || (p[0].toInt() and 0x80) == 0) return emptyList()
        val raus = mutableListOf<Meldung>()
        var status = 0
        var i = 1
        fun b(k: Int) = p[k].toInt() and 0xFF
        while (i < p.size) {
            if (b(i) >= 0x80) {
                i++ // Zeitbyte
                if (i >= p.size) break
                if (b(i) >= 0x80) {
                    val s = b(i++)
                    when {
                        s == 0xF0 -> { sysex = true; status = 0 }
                        s == 0xF7 -> { sysex = false; status = 0 }
                        s >= 0xF8 -> {} // Takt, Active Sensing: ändert nichts
                        s > 0xF0 -> status = 0
                        else -> { sysex = false; status = s }
                    }
                    continue
                }
            }
            if (sysex || status == 0) { i++; continue }
            val laenge = if ((status and 0xF0) == 0xC0 || (status and 0xF0) == 0xD0) 1 else 2
            if (i + laenge > p.size || (0 until laenge).any { b(i + it) >= 0x80 }) break
            raus += Meldung(status and 0xF0, status and 0x0F, b(i), if (laenge == 2) b(i + 1) else 0)
            i += laenge
        }
        return raus
    }
}

/**
 * Welcher Taster war es? Der Chocolate schickt in jeder Gruppe vier aufeinanderfolgende Nummern
 * (A = 0, B = 1, C = 2, D = 3, nächste Gruppe 4 bis 7 …). Darum zählt nur der Rest durch vier: Auch
 * wenn Jan aus Versehen A+B oder C+D zusammen tritt und die Gruppe wechselt, bleiben die Taster gleich.
 *
 * Schickt ein Tritt zwei Meldungen (Modus 3: CC 1 und CC 0) oder prellt der Taster, zählt nur die erste.
 */
class Tastenwahl(private val sperreMs: Long = SPERRE_MS) {
    private val zuletzt = LongArray(Taste.entries.size) { -1_000_000L }

    fun taste(m: Meldung, jetztMs: Long): Taste? {
        val nummer = when (m.art) {
            PC, CC -> m.d1
            NOTE_AN -> if (m.d2 > 0) m.d1 else return null
            else -> return null
        }
        return Taste.entries[nummer % 4].takeIf { frei(it, jetztMs) }
    }

    /** Zählt dieser Tritt? Nein, wenn derselbe Taster gerade erst dran war (Prellen, zwei Meldungen, zwei Wege). */
    fun frei(t: Taste, jetztMs: Long): Boolean {
        if (jetztMs - zuletzt[t.ordinal] < sperreMs) return false
        zuletzt[t.ordinal] = jetztMs
        return true
    }

    companion object {
        const val PC = 0xC0
        const val CC = 0xB0
        const val NOTE_AN = 0x90
        const val SPERRE_MS = 250L
    }
}
