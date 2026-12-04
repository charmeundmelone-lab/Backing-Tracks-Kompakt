package show.jangregersen.buehne

import org.junit.Assert.assertEquals
import org.junit.Test
import show.jangregersen.buehne.lyrics.Ablauf
import show.jangregersen.buehne.lyrics.Abschnitte
import show.jangregersen.buehne.lyrics.Lesefenster
import show.jangregersen.buehne.lyrics.Lesefenster.Ausschnitt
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

    @Test fun ausschnittMitFesterLesezeile() {
        val h = List(10) { 50 }
        // Mitten im Song: 2 Reihen Kontext über der Lesezeile, darunter so viele ganze wie passen.
        assertEquals(Ausschnitt(3, 9, 0), Lesefenster.ausschnitt(h, 5, 100, 320))
        // Songanfang: kein Platz verschenkt, Lesezeile rückt nach oben.
        assertEquals(Ausschnitt(0, 6, 0), Lesefenster.ausschnitt(h, 1, 100, 320))
        // Gegen Ende: unten bleibt frei, Lesezeile steht weiter an ihrer Stelle.
        assertEquals(Ausschnitt(7, 10, 0), Lesefenster.ausschnitt(h, 9, 100, 320))
    }

    @Test fun ausschnittNurGanzeReihen() {
        val h = listOf(30, 80, 50, 50, 50)
        // Über der Lesezeile (Reihe 2) ist 100 px Platz, Reihe 1 (80) passt, Reihe 0 nicht mehr dazu.
        assertEquals(Ausschnitt(1, 4, 20), Lesefenster.ausschnitt(h, 2, 100, 220))
    }

    @Test fun zuHoheLesezeileStehtTrotzdem() {
        assertEquals(Ausschnitt(0, 1, 0), Lesefenster.ausschnitt(listOf(500, 50), 0, 100, 300))
    }

    @Test fun blaetternVonHand() {
        val aus = Ausschnitt(0, 5, 0) // zeigt Reihen 0..4, Lesezeile 1
        // Landet auf dem Etikett "Refrain" (4): weiter zur Zeile "c".
        assertEquals(5, Lesefenster.blaettern(r, aus, 1, vor = true))
        // Landet auf "Instrumental" (3), danach gleich "Refrain" (4): über beide hinweg.
        assertEquals(5, Lesefenster.blaettern(r, Ausschnitt(0, 4, 0), 1, vor = true))
        // Rückwärts auf ein Etikett: zur Zeile davor.
        assertEquals(2, Lesefenster.blaettern(r, Ausschnitt(3, 8, 0), 5, vor = false))
        assertEquals(r.lastIndex, Lesefenster.blaettern(r, Ausschnitt(4, 8, 0), 6, vor = true))
    }
}
