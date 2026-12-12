package show.jangregersen.buehne

import org.junit.Assert.assertEquals
import org.junit.Test
import show.jangregersen.buehne.lyrics.Ablauf
import show.jangregersen.buehne.lyrics.Abschnitte
import show.jangregersen.buehne.lyrics.Lesefenster
import show.jangregersen.buehne.lyrics.Teil

/** Feste Lesezeile (4.12.). Erfundene Texte, nur zum Prüfen der Logik. */
class LesefensterTest {
    private val ab = Abschnitte.zerlegen("[Strophe 1]\na\nb\n\n[Refrain]\nc\nd")
    private val I = Ablauf.INSTRUMENTAL
    // Strophe · Instrumental · Refrain
    private val ablauf = listOf(Teil(0, 1_000), Teil(I, 9_000), Teil(1, 15_000))
    private val r = Lesefenster.reihen(ab, ablauf)

    @Test fun reihenInJansAblauf() {
        // Etikett Strophe, a, b, Etikett Instrumental, Etikett Refrain, c, d, Schluss
        assertEquals(listOf("Strophe 1", "a", "b", "Instrumental", "Refrain", "c", "d", "Schluss"), r.map { it.text })
        assertEquals(listOf(-1, 0, 1, -1, -1, 0, 1, -2), r.map { it.zeile })
        assertEquals(listOf(0, 0, 0, 1, 2, 2, 2, 3), r.map { it.teil })
    }

    @Test fun ankerFolgtDerZeile() {
        assertEquals(1 to false, Lesefenster.anker(r, null))      // vor dem Song: erste Zeile kommt gleich
        assertEquals(1 to false, Lesefenster.anker(r, 0 to -1))   // Vorspiel
        assertEquals(2 to true, Lesefenster.anker(r, 0 to 1))     // singt "b"
        assertEquals(5 to false, Lesefenster.anker(r, 1 to -1))   // Solo: "c" kommt gleich
        assertEquals(6 to true, Lesefenster.anker(r, 2 to 1))
    }

    @Test fun ankerAmEndeOhneGesang() {
        val mitOutro = Lesefenster.reihen(ab, listOf(Teil(0, 0), Teil(I, 5_000)))
        assertEquals(mitOutro.lastIndex to false, Lesefenster.anker(mitOutro, 1 to -1))
    }

    @Test fun pauseNachDemTeil() {
        // Strophe ab 1 s, Zeilen getippt bei 1 s und 3 s (typisch 2 s), Solo ab 9 s, Refrain ab 15 s.
        val l = listOf(Teil(0, 1_000, listOf(1_000, 3_000)), Teil(I, 9_000), Teil(1, 15_000, listOf(15_000, 17_000)))
        val st = show.jangregersen.buehne.lyrics.Zeitplan.zeilenStarts(ab, l, emptyList(), 30_000)
        assertEquals(0 to 1, Lesefenster.zeileMitPausen(l, st, 3_500))   // "b" läuft noch
        assertEquals(1 to -1, Lesefenster.zeileMitPausen(l, st, 6_500))  // "b" längst gesungen: nächster Teil kommt
        assertEquals(5 to false, Lesefenster.anker(Lesefenster.reihen(ab, l), 1 to -1))
        assertEquals(2 to 1, Lesefenster.zeileMitPausen(l, st, 25_000))  // letzte Zeile im Song: bleibt
    }

    // Reihen: 0 Etikett Strophe, 1 a, 2 b, 3 Etikett Instrumental, 4 Etikett Refrain, 5 c, 6 d, 7 Schluss
    @Test fun bloeckePassenInEineHaelfte() {
        val h = listOf(40, 50, 50, 40, 40, 50, 50, 40)
        // Platz 150: [Strophe a b] = 140 · [Instr. Refrain c] = 130 · [d Schluss] = 90
        assertEquals(listOf(0..2, 3..5, 6..7), Lesefenster.bloecke(r, h, 150))
    }

    @Test fun etikettNieAllein() {
        val h = listOf(40, 50, 50, 40, 40, 50, 50, 40)
        // Platz 220: nach "b" (140) passten die Etiketten noch (220), "c" aber nicht mehr:
        // Etiketten wandern mit "c" in den nächsten Block.
        assertEquals(listOf(0..2, 3..7), Lesefenster.bloecke(r, h, 220))
    }

    @Test fun zuHoheEinheitBekommtEigenenBlock() {
        val h = listOf(40, 300, 50, 40, 40, 50, 50, 40)
        assertEquals(0, Lesefenster.bloecke(r, h, 150).first().first)
        assertEquals(listOf(0..1, 2..2, 3..5, 6..7), Lesefenster.bloecke(r, h, 150))
    }

    @Test fun haelftenWechselnAbwechselnd() {
        assertEquals(0 to 1, Lesefenster.haelften(0, 4))   // läuft oben, unten kommt Block 1
        assertEquals(2 to 1, Lesefenster.haelften(1, 4))   // läuft unten: oben schon Block 2
        assertEquals(2 to 3, Lesefenster.haelften(2, 4))   // läuft oben: unten Block 3
        assertEquals(2 to 3, Lesefenster.haelften(3, 4))   // letzter Block unten: oben bleibt 2 stehen
        assertEquals(0 to -1, Lesefenster.haelften(0, 1))  // kurzer Text: unten leer
    }

    @Test fun blaetternVonHandUmEinenBlock() {
        val b = listOf(0..2, 3..5, 6..7)
        assertEquals(5, Lesefenster.blaetternBlock(r, b, 1, vor = true))   // erste Zeile in Block 1 ist "c"
        assertEquals(6, Lesefenster.blaetternBlock(r, b, 5, vor = true))
        assertEquals(1, Lesefenster.blaetternBlock(r, b, 5, vor = false))
        assertEquals(6, Lesefenster.blaetternBlock(r, b, 6, vor = true))   // am Ende bleibt es
        assertEquals(2, Lesefenster.blockVon(b, 7))
    }

    /** Messen per Zeichenzahl: 1 Zeichen = 10 px. */
    private val zeichen = { s: String -> s.length * 10 }

    @Test fun kurzeZeileBleibtGanz() {
        assertEquals(listOf("Like you"), Lesefenster.umbrechen("Like you", 230, 20, zeichen))
    }

    @Test fun langeZeileGleichmaessigGeteilt() {
        // Nicht "I took her to a" / "supermarket", sondern zwei ähnlich lange Hälften.
        assertEquals(listOf("I took her to", "a supermarket"), Lesefenster.umbrechen("I took her to a supermarket", 230, 20, zeichen))
    }

    @Test fun gleichmaessigAuchMitAnfuehrungszeichen() {
        assertEquals(listOf("I said, \"I'll, I'll", "see what I can do\""), Lesefenster.umbrechen("I said, \"I'll, I'll see what I can do\"", 230, 20, zeichen))
    }

    @Test fun nachDemKommaGetrennt() {
        // Gleichmäßiger wäre "Ich sag dir, das" / "wird ein Fest", nach dem Komma liest es sich besser.
        assertEquals(listOf("Ich sag dir,", "das wird ein Fest"), Lesefenster.umbrechen("Ich sag dir, das wird ein Fest", 230, 20, zeichen))
    }

    @Test fun sehrLangeZeileDreiteilig() {
        val z = Lesefenster.umbrechen("eins zwei drei vier fuenf sechs sieben acht neun zehn elf", 160, 20, zeichen)
        assertEquals(listOf("eins zwei drei", "vier fuenf", "sechs sieben", "acht neun zehn", "elf"), z)
    }
}
