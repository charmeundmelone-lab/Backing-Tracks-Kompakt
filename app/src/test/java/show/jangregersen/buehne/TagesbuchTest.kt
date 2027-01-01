package show.jangregersen.buehne

import org.junit.Assert.assertEquals
import org.junit.Test
import show.jangregersen.buehne.spiel.OHNE_GIG
import show.jangregersen.buehne.spiel.Tagesbuch
import java.io.File

/** Spontan gespielte Songs gelten nur in dem Gig, in dem Jan sie gespielt hat (31.12.). */
class TagesbuchTest {
    private fun datei(inhalt: String? = null) = File.createTempFile("tagesbuch", ".txt").apply {
        deleteOnExit(); if (inhalt == null) delete() else writeText(inhalt)
    }

    @Test fun probeAmMittagVerbrauchtDenAbendNicht() {
        val d = datei()
        val t = Tagesbuch(d)
        t.freiGespielt(58, 123, 20818); t.freiGespielt(58, 110, 20818); t.freiGespielt(OHNE_GIG, 7, 20818)
        assertEquals(setOf(123L, 110L), t.frei.value[58L])
        assertEquals(null, t.frei.value[114L])
        // Übersteht einen Neustart, auch getrennt nach Gig.
        t.gigGespielt(58, 20818)
        val neu = Tagesbuch(d)
        assertEquals(mapOf(58L to setOf(123L, 110L), OHNE_GIG to setOf(7L)), neu.frei.value)
        assertEquals(20818L, neu.tag(58))
        // Neuer Tag: alles wieder frei.
        neu.tagPruefen(20819)
        assertEquals(emptyMap<Long, Set<Long>>(), neu.frei.value)
        assertEquals(emptyMap<Long, Set<Long>>(), Tagesbuch(d).frei.value)
    }

    /** Die Datei von Fassung 33 (Jans echter Stand vom 31.12.): Die Songs gehören zu keinem Gig mehr, also ist jeder Gig frei. */
    @Test fun alteDatei() {
        val t = Tagesbuch(datei("gig 114 20818\ngig 58 20818\nfrei 20818 123,122,110\n"))
        assertEquals(mapOf(OHNE_GIG to setOf(123L, 122L, 110L)), t.frei.value)
        assertEquals(20818L, t.tag(114))
        assertEquals(emptyMap<Long, Set<Long>>(), Tagesbuch(datei("gig 114 20818\nfrei 20818 \n")).frei.value)
    }

    /** Speicher voll: Ohne den Spieltag hielte ein Neustart mitten im Gig den Abend für einen neuen Tag und nähme alle Haken weg. */
    @Test fun vollerSpeicherWirdNachgeholt() {
        val d = datei()
        val t = Tagesbuch(d)
        // Ein Ordner an der Stelle der Zwischendatei: Schreiben geht so wenig wie bei vollem Speicher.
        val sperre = File(d.parentFile, "${d.name}.neu").apply { mkdir() }
        File(sperre, "x").writeText("x")
        runCatching { t.gigGespielt(58, 20818) } // Log gibt es im Unit-Test nicht
        assertEquals(null, Tagesbuch(d).tag(58))
        sperre.deleteRecursively()
        t.tagPruefen(20818)
        assertEquals(20818L, Tagesbuch(d).tag(58))
    }

    /** Neuer Tag beim Spielen, ohne dass vorher jemand geprüft hat. */
    @Test fun ersterSongAmNeuenTag() {
        val t = Tagesbuch(datei("frei 20818 5\nspontan 58 20818 6\n"))
        t.freiGespielt(58, 9, 20819)
        assertEquals(mapOf(58L to setOf(9L)), t.frei.value)
    }

    /** 1.1.2027: Beim Soundcheck nur angespielte Songs merkt sich das Tagesbuch getrennt, auch über einen Neustart. */
    @Test fun nurAngespielt() {
        val d = datei()
        val t = Tagesbuch(d)
        t.nurAngespielt(58, 1, 20818); t.nurAngespielt(58, 2, 20818); t.nurAngespielt(114, 3, 20818)
        t.freiGespielt(58, 9, 20818)
        Tagesbuch(d).let { assertEquals(setOf(1L, 2L), it.angespielt(58)); assertEquals(setOf(3L), it.angespielt(114)); assertEquals(setOf(9L), it.frei.value[58L]) }
        // Später doch ganz gespielt: Der Haken bleibt.
        t.ganzGespielt(58, 2)
        assertEquals(setOf(1L), Tagesbuch(d).angespielt(58))
        t.ganzGespielt(58, 77) // war nie angespielt: nichts passiert
        t.angespieltWeg(58)
        Tagesbuch(d).let { assertEquals(emptySet<Long>(), it.angespielt(58)); assertEquals(setOf(3L), it.angespielt(114)) }
        // Neuer Tag: auch die anderen sind vergessen.
        t.tagPruefen(20819)
        assertEquals(emptySet<Long>(), Tagesbuch(d).angespielt(114))
    }
}
