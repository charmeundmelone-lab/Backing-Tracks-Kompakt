package show.jangregersen.buehne.spiel

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Kleines Tagebuch neben dem Bestand (18.12.), nur in der App, die Werkstatt braucht es nicht:
 * - pro Gig der Spieltag, an dem zuletzt ein Haken gesetzt wurde („Neuer Tag, neue Haken“),
 * - die Songs, die heute frei gespielt wurden (ohne Set, direkt aus dem Archiv).
 *
 * Format, eine Zeile pro Eintrag: „gig <gigId> <tag>“ und „frei <tag> <id,id,…>“.
 */
class Tagesbuch(private val datei: File) {
    private val tage = mutableMapOf<Long, Long>()
    private var freiTag = 0L
    private val _frei = MutableStateFlow<Set<Long>>(emptySet())
    /** Heute frei gespielte Songs (gilt nur für den Tag [freiTag]). */
    val frei: StateFlow<Set<Long>> = _frei.asStateFlow()

    init {
        runCatching {
            if (datei.exists()) datei.readLines().forEach { z ->
                val t = z.trim().split(" ")
                when {
                    t.size == 3 && t[0] == "gig" -> { val g = t[1].toLongOrNull(); val d = t[2].toLongOrNull(); if (g != null && d != null) tage[g] = d }
                    t.size >= 2 && t[0] == "frei" -> {
                        freiTag = t[1].toLongOrNull() ?: 0L
                        _frei.value = t.getOrNull(2)?.split(",")?.mapNotNull { it.toLongOrNull() }?.toSet().orEmpty()
                    }
                }
            }
        }.onFailure { Log.w("Tagesbuch", "Nicht lesbar: ${it.message}") }
    }

    /** Spieltag, an dem in diesem Gig zuletzt ein Song gespielt wurde, oder null (noch nie gemerkt). */
    fun tag(gigId: Long): Long? = tage[gigId]

    fun gigGespielt(gigId: Long, tag: Long) {
        if (tage[gigId] == tag) return
        tage[gigId] = tag
        schreiben()
    }

    /** Neuer Tag: die frei gespielten Songs von gestern zählen nicht mehr. */
    fun tagPruefen(heute: Long) {
        if (freiTag != heute && _frei.value.isNotEmpty()) { freiTag = heute; _frei.value = emptySet(); schreiben() }
    }

    fun freiGespielt(songId: Long, heute: Long) {
        if (freiTag != heute) { freiTag = heute; _frei.value = emptySet() }
        if (songId in _frei.value) return
        _frei.value = _frei.value + songId
        schreiben()
    }

    private fun schreiben() {
        runCatching {
            val zeilen = tage.map { (g, d) -> "gig $g $d" } + "frei $freiTag ${_frei.value.joinToString(",")}"
            // Erst daneben schreiben, dann tauschen: Geht mittendrin der Strom weg, bleibt der alte Stand ganz.
            val neu = File(datei.parentFile, "${datei.name}.neu")
            neu.writeText(zeilen.joinToString("\n") + "\n")
            if (!neu.renameTo(datei)) { datei.delete(); neu.renameTo(datei) }
        }.onFailure { Log.w("Tagesbuch", "Nicht speicherbar: ${it.message}") }
    }
}
