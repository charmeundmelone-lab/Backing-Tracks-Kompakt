package show.jangregersen.buehne.spiel

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** „Gig“-Nummer für Songs, die ganz ohne Set gespielt wurden. Echte Gigs beginnen bei 1. */
const val OHNE_GIG = 0L

/**
 * Kleines Tagebuch neben dem Bestand (18.12.), nur in der App, die Werkstatt braucht es nicht:
 * - pro Gig der Spieltag, an dem zuletzt ein Haken gesetzt wurde („Neuer Tag, neue Haken“),
 * - die Songs, die heute gespielt wurden, ohne in einem Set zu stehen: spontan aus dem Archiv, pro Gig
 *   (31.12.), oder ganz ohne Set ([OHNE_GIG]).
 *
 * Bis 31.12. galten die spontanen Songs für den ganzen Tag. Jan probte mittags in „El Circo“ und legte
 * danach „Eriksson“ an: Dort waren die Songs der Probe schon verbraucht, bevor es losging.
 *
 * Format, eine Zeile pro Eintrag: „gig <gigId> <tag>“, „frei <tag> <id,id,…>“ (ohne Set) und
 * „spontan <gigId> <tag> <id,id,…>“. Ältere Fassungen überlesen „spontan“.
 */
class Tagesbuch(private val datei: File) {
    private val tage = mutableMapOf<Long, Long>()
    private var freiTag = 0L
    private val _frei = MutableStateFlow<Map<Long, Set<Long>>>(emptyMap())
    /** Heute gespielte Songs, die in keinem Set stehen: Gig-Nummer ([OHNE_GIG] = ohne Set) → Songs. */
    val frei: StateFlow<Map<Long, Set<Long>>> = _frei.asStateFlow()

    init {
        runCatching {
            if (datei.exists()) datei.readLines().forEach { z ->
                val t = z.trim().split(" ")
                when {
                    t.size == 3 && t[0] == "gig" -> { val g = t[1].toLongOrNull(); val d = t[2].toLongOrNull(); if (g != null && d != null) tage[g] = d }
                    t.size == 3 && t[0] == "frei" -> einlesen(OHNE_GIG, t[1], t[2])
                    t.size == 4 && t[0] == "spontan" -> t[1].toLongOrNull()?.let { einlesen(it, t[2], t[3]) }
                }
            }
        }.onFailure { Log.w("Tagesbuch", "Nicht lesbar: ${it.message}") }
    }

    private fun einlesen(gigId: Long, tag: String, ids: String) {
        freiTag = tag.toLongOrNull() ?: return
        val songs = ids.split(",").mapNotNull { it.toLongOrNull() }.toSet()
        if (songs.isNotEmpty()) _frei.value = _frei.value + (gigId to songs)
    }

    /** Spieltag, an dem in diesem Gig zuletzt ein Song gespielt wurde, oder null (noch nie gemerkt). */
    fun tag(gigId: Long): Long? = tage[gigId]

    fun gigGespielt(gigId: Long, tag: Long) {
        if (tage[gigId] == tag) return
        tage[gigId] = tag
        schreiben()
    }

    /** Neuer Tag: die spontan gespielten Songs von gestern zählen nicht mehr. */
    fun tagPruefen(heute: Long) {
        if (freiTag != heute && _frei.value.isNotEmpty()) { freiTag = heute; _frei.value = emptyMap(); schreiben() }
    }

    /** [songId] wurde gespielt und steht in keinem Set. [gigId] = der Gig, in dem Jan gerade spielt, oder [OHNE_GIG]. */
    fun freiGespielt(gigId: Long, songId: Long, heute: Long) {
        if (freiTag != heute) { freiTag = heute; _frei.value = emptyMap() }
        val bisher = _frei.value[gigId].orEmpty()
        if (songId in bisher) return
        _frei.value = _frei.value + (gigId to bisher + songId)
        schreiben()
    }

    private fun schreiben() {
        runCatching {
            val zeilen = tage.map { (g, d) -> "gig $g $d" } +
                "frei $freiTag ${_frei.value[OHNE_GIG].orEmpty().joinToString(",")}".trim() +
                _frei.value.filterKeys { it != OHNE_GIG }.map { (g, ids) -> "spontan $g $freiTag ${ids.joinToString(",")}" }
            // Erst daneben schreiben, dann tauschen: Geht mittendrin der Strom weg, bleibt der alte Stand ganz.
            val neu = File(datei.parentFile, "${datei.name}.neu")
            neu.writeText(zeilen.joinToString("\n") + "\n")
            if (!neu.renameTo(datei)) { datei.delete(); neu.renameTo(datei) }
        }.onFailure { Log.w("Tagesbuch", "Nicht speicherbar: ${it.message}") }
    }
}
