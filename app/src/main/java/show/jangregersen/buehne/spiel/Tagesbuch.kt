package show.jangregersen.buehne.spiel

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** „Gig“-Nummer für Songs, die ganz ohne Set gespielt wurden. Echte Gigs beginnen bei 1. */
const val OHNE_GIG = 0L

/**
 * Kleines Tagebuch neben dem Bestand (18.12.), nur in der App, die Werkstatt braucht es nicht:
 * - pro Gig der Spieltag, an dem zuletzt ein Haken gesetzt wurde („Neuer Tag, neue Haken“),
 * - die Songs, die heute gespielt wurden, ohne in einem Set zu stehen: aus dem Gig genommen oder ganz ohne
 *   Set ([OHNE_GIG]). Bis 31.12. galten sie für den ganzen Tag, seitdem pro Gig.
 * - die Songs, die heute nur angespielt wurden (1.1.2027). Ihr Haken hält nicht bis morgen, siehe [nurAngespielt].
 *
 * Format, eine Zeile pro Eintrag: „gig <gigId> <tag>“, „frei <tag> <id,id,…>“ (ohne Set),
 * „spontan <gigId> <tag> <id,id,…>“ und „angespielt <gigId> <tag> <id,id,…>“. Was eine ältere Fassung nicht
 * kennt, überliest sie.
 */
class Tagesbuch(private val datei: File) {
    private val tage = mutableMapOf<Long, Long>()
    /** Für diesen Tag gelten [frei] und [kurz]. */
    private var heute = 0L
    private val _frei = MutableStateFlow<Map<Long, Set<Long>>>(emptyMap())
    /** Heute gespielte Songs, die in keinem Set stehen: Gig-Nummer ([OHNE_GIG] = ohne Set) → Songs. */
    val frei: StateFlow<Map<Long, Set<Long>>> = _frei.asStateFlow()
    private val kurz = mutableMapOf<Long, Set<Long>>()
    /** Das letzte Speichern ging schief (Speicher voll): [tagPruefen] versucht es einmal pro Minute wieder. */
    private var offen = false

    init {
        runCatching {
            if (datei.exists()) datei.readLines().forEach { z ->
                val t = z.trim().split(" ")
                when {
                    t.size == 3 && t[0] == "gig" -> { val g = t[1].toLongOrNull(); val d = t[2].toLongOrNull(); if (g != null && d != null) tage[g] = d }
                    t.size == 3 && t[0] == "frei" -> einlesen(OHNE_GIG, t[1], t[2]) { g, ids -> _frei.value += g to ids }
                    t.size == 4 && t[0] == "spontan" -> t[1].toLongOrNull()?.let { einlesen(it, t[2], t[3]) { g, ids -> _frei.value += g to ids } }
                    t.size == 4 && t[0] == "angespielt" -> t[1].toLongOrNull()?.let { einlesen(it, t[2], t[3]) { g, ids -> kurz[g] = ids } }
                }
            }
        }.onFailure { Log.w("Tagesbuch", "Nicht lesbar: ${it.message}") }
    }

    private fun einlesen(gigId: Long, tag: String, ids: String, hin: (Long, Set<Long>) -> Unit) {
        heute = tag.toLongOrNull() ?: return
        val songs = ids.split(",").mapNotNull { it.toLongOrNull() }.toSet()
        if (songs.isNotEmpty()) hin(gigId, songs)
    }

    /** Spieltag, an dem in diesem Gig zuletzt ein Song gespielt wurde, oder null (noch nie gemerkt). */
    fun tag(gigId: Long): Long? = tage[gigId]

    fun gigGespielt(gigId: Long, tag: Long) {
        if (tage[gigId] == tag) return
        tage[gigId] = tag
        schreiben()
    }

    /** Neuer Tag: Was gestern ohne Set gespielt oder angespielt wurde, zählt nicht mehr. */
    fun tagPruefen(tag: Long) { if (neuerTag(tag) || offen) schreiben() }

    private fun neuerTag(tag: Long): Boolean {
        if (heute == tag) return false
        heute = tag
        val etwas = _frei.value.isNotEmpty() || kurz.isNotEmpty()
        _frei.value = emptyMap(); kurz.clear()
        return etwas
    }

    /** [songId] wurde gespielt und steht in keinem Set. [gigId] = der Gig, in dem Jan gerade spielt, oder [OHNE_GIG]. */
    fun freiGespielt(gigId: Long, songId: Long, tag: Long) {
        neuerTag(tag)
        val bisher = _frei.value[gigId].orEmpty()
        if (songId in bisher) return
        _frei.value = _frei.value + (gigId to bisher + songId)
        schreiben()
    }

    /**
     * [songId] hat seinen Haken nur, weil Jan ihn angefangen und für einen anderen verlassen hat. Beim Soundcheck macht
     * er das ständig, abends sollen diese Songs wieder offen sein: Nach einer Stunde Ruhe nimmt [Buehne] die Haken weg.
     */
    fun nurAngespielt(gigId: Long, songId: Long, tag: Long) {
        neuerTag(tag)
        kurz[gigId] = kurz[gigId].orEmpty() + songId
        schreiben()
    }

    /** [songId] ist inzwischen ganz gespielt: Der Haken bleibt. */
    fun ganzGespielt(gigId: Long, songId: Long) {
        if (songId !in angespielt(gigId)) return
        kurz[gigId] = angespielt(gigId) - songId
        schreiben()
    }

    fun angespielt(gigId: Long): Set<Long> = kurz[gigId].orEmpty()

    fun angespieltWeg(gigId: Long) { if (kurz.remove(gigId) != null) schreiben() }

    private fun schreiben() {
        offen = true
        runCatching {
            val zeilen = tage.map { (g, d) -> "gig $g $d" } +
                "frei $heute ${_frei.value[OHNE_GIG].orEmpty().joinToString(",")}".trim() +
                _frei.value.filterKeys { it != OHNE_GIG }.map { (g, ids) -> "spontan $g $heute ${ids.joinToString(",")}" } +
                kurz.filterValues { it.isNotEmpty() }.map { (g, ids) -> "angespielt $g $heute ${ids.joinToString(",")}" }
            // Erst daneben schreiben, dann tauschen: Geht mittendrin der Strom weg, bleibt der alte Stand ganz.
            val neu = File(datei.parentFile, "${datei.name}.neu")
            neu.writeText(zeilen.joinToString("\n") + "\n")
            Files.move(neu.toPath(), datei.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            offen = false
        }.onFailure { Log.w("Tagesbuch", "Nicht speicherbar: ${it.message}") }
    }
}
