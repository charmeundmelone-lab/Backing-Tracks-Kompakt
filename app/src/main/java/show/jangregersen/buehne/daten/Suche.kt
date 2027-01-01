package show.jangregersen.buehne.daten

import java.text.Normalizer

// ── Songs finden (1.1.2027, Jan nach Silvester: „songsuche ist auch fummelig“) ──
//
// Buchstabe antippen, dann stehen nur noch die Songs mit diesem Buchstaben da. So ist jeder Song in zwei Tipps
// gefunden, egal wie viele es sind. Vorher ging die ganze Liste auf und sprang nur an die richtige Stelle.

/** Wörter am Anfang, an die live niemand denkt: „The World I Know“ steht unter T und unter W. */
private val ARTIKEL = setOf("the", "a", "an", "der", "die", "das", "ein", "eine", "el", "la", "le", "les", "los", "il")
private val FUELLWOERTER = setOf("and", "und", "feat", "ft", "of")

/** Kleingeschriebene Wörter ohne Umlautpunkte, Akzente und Satzzeichen. */
private fun woerter(text: String): List<String> =
    Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

/** Feld im Buchstabenfeld: A bis Z, alles andere (Ziffern) steht unter „#“. */
private fun feldZeichen(wort: String): Char = wort.first().uppercaseChar().takeIf { it in 'A'..'Z' } ?: '#'

/** Unter diesen Buchstaben steht ein Titel: unter seinem ersten, nach „The“, „Der“, „Ein“ … auch unter dem nächsten Wort. */
fun titelBuchstaben(titel: String): List<Char> {
    val w = woerter(titel)
    if (w.isEmpty()) return listOf('#')
    return listOfNotNull(feldZeichen(w[0]), w.getOrNull(1)?.takeIf { w[0] in ARTIKEL }?.let { feldZeichen(it) }).distinct()
}

/** Unter diesen Buchstaben steht ein Künstler: Vorname, Nachname, jedes Wort eines Bandnamens. */
fun kuenstlerBuchstaben(name: String): List<Char> =
    woerter(name).filterIndexed { i, w -> w !in ARTIKEL && w !in FUELLWOERTER && (i == 0 || w.length > 1) }
        .map { feldZeichen(it) }.distinct()

private fun buchstabenVon(s: Song, kuenstler: Boolean) = if (kuenstler) kuenstlerBuchstaben(s.interpret) else titelBuchstaben(s.titel)

/** Die Buchstaben, unter denen es überhaupt Songs gibt. Die anderen sind im Feld blass. */
fun List<ArchivSong>.buchstaben(kuenstler: Boolean = false): Set<Char> = flatMap { buchstabenVon(it.song, kuenstler) }.toSet()

/**
 * Die Songs zu einem Buchstaben, in der Reihenfolge, in der Jan sie erwartet: erst die Titel, die so anfangen, dahinter
 * die mit „The …“ davor. Nach Künstler: von A bis Z, bei gleichem Künstler nach Titel. null = alle Songs.
 */
fun List<ArchivSong>.zuBuchstabe(c: Char?, kuenstler: Boolean = false): List<ArchivSong> {
    if (c == null) return if (kuenstler) sortedBy { titelSchluessel(it.song.interpret) } else this
    val treffer = filter { c in buchstabenVon(it.song, kuenstler) }
    return if (kuenstler) treffer.sortedBy { titelSchluessel(it.song.interpret) }
    else treffer.sortedBy { if (titelBuchstaben(it.song.titel).first() == c) 0 else 1 }
}
