package show.jangregersen.buehne.lyrics

/**
 * Text auf der Bühne. Der ganze Text in Jans Ablauf ist eine Kette von Reihen: vor jedem Teil ein
 * Etikett, dann seine Zeilen, am Ende "Schluss". Die Lesezeile ist die Zeile, die er gerade singt
 * (oder die als Nächstes kommt).
 *
 * 4.12.: feste Lesezeile (Teleprompter), der Text rückte bei jeder Zeile hoch. 12.12. (Jan: „man
 * kommt beim Lesen durcheinander“): Der Text steht still in zwei Hälften, nur die Marke wandert,
 * siehe [bloecke] und [haelften].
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

    // ── Zwei Hälften (12.12., Jan: „man kommt beim Lesen durcheinander“) ──────────────────────
    //
    // Der Text steht still, nur die Marke wandert. Der Bildschirm hat zwei feste Hälften wie zwei
    // Buchseiten. Wer unten angekommen ist, liest oben weiter: Sobald die Marke in die untere Hälfte
    // wechselt, kommt oben schon das, was danach folgt (und umgekehrt). Neu gezeichnet wird also
    // immer nur die Hälfte, auf die Jan gerade NICHT schaut, und nie bei jeder Zeile der ganze Text.
    // Das gilt bei schnellen und langsamen Songs gleich.

    /**
     * Teilt die Reihen in Blöcke, die je in eine Hälfte ([platz] px) passen. Ein Etikett (und eine
     * Folge von Etiketten, z. B. „Instrumental“ vor „Refrain“) steht nie allein am Ende eines
     * Blocks, sondern immer zusammen mit der Zeile, die danach kommt.
     */
    fun bloecke(reihen: List<Reihe>, hoehen: List<Int>, platz: Int): List<IntRange> {
        if (reihen.isEmpty()) return emptyList()
        // Einheiten: Etiketten kleben an der nächsten Textzeile.
        val einheiten = mutableListOf<IntRange>()
        var i = 0
        while (i < reihen.size) {
            var j = i
            while (j < reihen.lastIndex && !reihen[j].istText) j++
            einheiten += i..j
            i = j + 1
        }
        val out = mutableListOf<IntRange>()
        var von = 0
        var belegt = 0
        for (e in einheiten) {
            val h = e.sumOf { hoehen[it] }
            if (belegt > 0 && belegt + h > platz) { out += von until e.first; von = e.first; belegt = 0 }
            belegt += h
        }
        out += von until reihen.size
        return out
    }

    /** Index des Blocks, in dem Reihe [reihe] steht. */
    fun blockVon(bloecke: List<IntRange>, reihe: Int): Int =
        bloecke.indexOfFirst { reihe in it }.let { if (it >= 0) it else if (reihe < 0) 0 else bloecke.lastIndex }.coerceAtLeast(0)

    /**
     * Was in den Hälften steht, wenn Block [c] läuft: (oben, unten), -1 = leer. Block c bleibt in
     * seiner Hälfte (gerade = oben, ungerade = unten), die andere zeigt, was danach kommt. Gibt es
     * nichts mehr (Songende), bleibt dort der vorige Block stehen, statt neu zu zeichnen.
     */
    fun haelften(c: Int, anzahl: Int): Pair<Int, Int> {
        val andere = if (c + 1 < anzahl) c + 1 else if (c > 0) c - 1 else -1
        return if (c % 2 == 0) c to andere else andere to c
    }

    /**
     * Blättern von Hand (Tipp links/rechts, Lautstärketasten): einen Block vor oder zurück, wie
     * eine halbe Seite. Lesezeile wird die erste Textzeile dieses Blocks.
     */
    fun blaetternBlock(reihen: List<Reihe>, bloecke: List<IntRange>, anker: Int, vor: Boolean): Int {
        if (bloecke.isEmpty()) return 0
        val c = blockVon(bloecke, anker)
        val ziel = (if (vor) c + 1 else c - 1).coerceIn(0, bloecke.lastIndex)
        val b = bloecke[ziel]
        return b.firstOrNull { reihen[it].istText } ?: b.first
    }

    /**
     * Bildschirmzeilen für eine Textzeile, die nicht in [max] passt. Bei zwei Zeilen wird dort
     * getrennt, wo beide Hälften am gleichmäßigsten werden; nach einem Komma oder Punkt wird
     * lieber getrennt (Sinnabschnitt). Folgezeilen sind um [einzug] eingerückt. Passt es nicht in
     * zwei, wird der Reihe nach aufgefüllt. [breite] misst einen Text in px.
     */
    fun umbrechen(text: String, max: Int, einzug: Int, breite: (String) -> Int): List<String> {
        val t = text.trim()
        if (t.isEmpty() || breite(t) <= max) return listOf(t)
        val woerter = t.split(Regex("\\s+"))
        if (woerter.size < 2) return listOf(t)
        val rest = max - einzug
        var beste: Pair<Int, Double>? = null
        for (i in 1 until woerter.size) {
            val links = woerter.subList(0, i).joinToString(" ")
            val rechts = woerter.subList(i, woerter.size).joinToString(" ")
            val bl = breite(links)
            val br = breite(rechts)
            if (bl > max || br > rest) continue
            var wert = maxOf(bl, br + einzug).toDouble()
            if (links.last() in ",;:.!?)–-") wert -= max * 0.2
            if (beste == null || wert < beste.second) beste = i to wert
        }
        beste?.let { (i, _) -> return listOf(woerter.subList(0, i).joinToString(" "), woerter.subList(i, woerter.size).joinToString(" ")) }
        // Zu lang für zwei Zeilen: auffüllen.
        val out = mutableListOf<String>()
        var zeile = ""
        for (w in woerter) {
            val probe = if (zeile.isEmpty()) w else "$zeile $w"
            val grenze = if (out.isEmpty()) max else rest
            if (zeile.isNotEmpty() && breite(probe) > grenze) { out += zeile; zeile = w } else zeile = probe
        }
        if (zeile.isNotEmpty()) out += zeile
        return out
    }
}
