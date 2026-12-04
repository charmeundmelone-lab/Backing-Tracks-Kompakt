package show.jangregersen.buehne.lyrics

/**
 * Feste Lesezeile auf der Bühne (Jans Wahl 4.12.: Teleprompter-Prinzip).
 *
 * Der ganze Text in Jans Ablauf ist eine Kette von Reihen: vor jedem Teil ein Etikett, dann seine
 * Zeilen, am Ende "Schluss". Die Zeile, die er gerade singt (die Lesezeile), steht immer an
 * derselben Stelle im oberen Teil, darüber das schon Gesungene als Kontext, darunter alles, was
 * kommt, auch über Abschnitte hinweg. So sieht er bei schnellen und langsamen Songs immer mehrere
 * Zeilen voraus und muss nie auf ein Umblättern warten.
 */
object Lesefenster {
    /** [Reihe.zeile] einer Etiketten-Reihe (Name des Teils). */
    const val ETIKETT = -1
    /** [Reihe.zeile] der letzten Reihe ("Schluss"). */
    const val ENDE = -2

    /** [teil] = Index im Ablauf, [zeile] = Textzeile im Teil (oder [ETIKETT]/[ENDE]). */
    data class Reihe(val teil: Int, val zeile: Int, val text: String, val name: String) {
        val istText: Boolean get() = zeile >= 0
    }

    fun reihen(abschnitte: List<Abschnitt>, ablauf: List<Teil>): List<Reihe> {
        val out = mutableListOf<Reihe>()
        ablauf.forEachIndexed { k, t ->
            val name = Ablauf.name(abschnitte, t)
            out += Reihe(k, ETIKETT, name, name)
            Zeitplan.zeilen(abschnitte, t).forEachIndexed { i, z -> out += Reihe(k, i, z, name) }
        }
        if (out.isNotEmpty()) out += Reihe(ablauf.size, ENDE, "Schluss", "")
        return out
    }

    /**
     * Die Lesezeile zur Zeile aus [Zeitplan.aktiveZeile] und ob sie schon läuft.
     * - (Teil, Zeile): genau diese Zeile, läuft.
     * - Teil hat begonnen, Gesang noch nicht (Vorspiel, Instrumental), oder vor dem ersten Teil:
     *   die nächste gesungene Zeile, kommt gleich. So steht beim Gitarrensolo schon da, womit es
     *   weitergeht.
     */
    fun anker(reihen: List<Reihe>, zeile: Pair<Int, Int>?): Pair<Int, Boolean> {
        if (reihen.isEmpty()) return 0 to false
        fun naechsteAb(teil: Int): Int {
            val r = reihen.indexOfFirst { it.teil >= teil && it.istText }
            return if (r >= 0) r else reihen.lastIndex
        }
        if (zeile == null) return naechsteAb(0) to false
        val (k, i) = zeile
        if (i >= 0) {
            val r = reihen.indexOfFirst { it.teil == k && it.zeile == i }
            if (r >= 0) return r to true
        }
        return naechsteAb(k) to false
    }

    /**
     * Wie [Zeitplan.aktiveZeile], aber mit Gefühl für Pausen: Ist die letzte Zeile eines Teils
     * längst gesungen (anderthalb typische Zeilenlängen dieses Teils) und folgt noch ein Teil, gilt
     * schon der nächste Teil als "kommt gleich". So steht beim Gitarrensolo die nächste gesungene
     * Zeile an der Lesestelle statt der alten. Mitten im Teil bleibt alles, wie es ist (lange Töne).
     */
    fun zeileMitPausen(ablauf: List<Teil>, starts: List<List<Long>?>, posMs: Long): Pair<Int, Int>? {
        val z = Zeitplan.aktiveZeile(ablauf, starts, posMs) ?: return null
        val (k, i) = z
        val s = starts.getOrNull(k) ?: return z
        if (i < 0 || i != s.lastIndex) return z
        if (ablauf.drop(k + 1).none { it.eingemessen && it.startMs > ablauf[k].startMs }) return z
        val luecken = s.zipWithNext { a, b -> b - a }.filter { it > 0 }.sorted()
        val typisch = if (luecken.isEmpty()) 4000L else luecken[luecken.size / 2]
        return if (posMs > s[i] + typisch * 3 / 2) (k + 1) to -1 else z
    }

    /** Gezeigt werden die Reihen [von] bis vor [bis]; Reihe [von] beginnt [obenPx] unter dem oberen Rand. */
    data class Ausschnitt(val von: Int, val bis: Int, val obenPx: Int)

    /**
     * Welche Reihen passen, wenn die Lesezeile [anker] bei [ankerY] beginnt. Nur ganze Reihen,
     * nichts halb abgeschnitten. Steht oben noch nicht genug Text (Songanfang), rückt die
     * Lesezeile nach oben, statt Platz zu verschenken: Der Text steht dann still, bis die Lesezeile
     * ihre feste Stelle erreicht hat.
     */
    fun ausschnitt(hoehen: List<Int>, anker: Int, ankerY: Int, hoehe: Int): Ausschnitt {
        if (hoehen.isEmpty()) return Ausschnitt(0, 0, 0)
        val a = anker.coerceIn(0, hoehen.lastIndex)
        val darueber = hoehen.take(a).sum()
        val y0 = minOf(ankerY, darueber).coerceAtLeast(0)
        var von = a
        var y = y0
        while (von > 0 && y - hoehen[von - 1] >= 0) { von--; y -= hoehen[von] }
        var bis = a
        var unten = y0
        while (bis < hoehen.size && unten + hoehen[bis] <= hoehe) { unten += hoehen[bis]; bis++ }
        if (bis == a) bis = a + 1 // Die Lesezeile steht immer da, auch wenn sie allein zu hoch ist.
        return Ausschnitt(von, bis, y)
    }

    /**
     * Blättern von Hand (Tipp links/rechts, Lautstärketasten): um so viele Reihen, wie unter der
     * Lesezeile zu sehen sind. Die bisher unterste Reihe wird zur Lesezeile, das Gelesene bleibt
     * darüber als Kontext. Etiketten sind nie Lesezeile: vorwärts geht es zur Zeile darunter,
     * rückwärts zur Zeile davor (ganz oben zur ersten Zeile).
     */
    fun blaettern(reihen: List<Reihe>, aus: Ausschnitt, anker: Int, vor: Boolean): Int {
        if (reihen.isEmpty()) return 0
        val schritt = (aus.bis - 1 - anker).coerceAtLeast(1)
        var neu = (if (vor) anker + schritt else anker - schritt).coerceIn(0, reihen.lastIndex)
        if (!vor) while (neu > 0 && reihen[neu].zeile == ETIKETT) neu--
        while (neu < reihen.lastIndex && reihen[neu].zeile == ETIKETT) neu++
        return neu
    }
}
