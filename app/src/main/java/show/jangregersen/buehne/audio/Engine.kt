package show.jangregersen.buehne.audio

import android.content.Context
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.pow

private const val TAG = "Engine"

/** So lange blendet Stopp einen laufenden Song aus (Fehlstart, vor der Hälfte). */
const val AUSBLENDEN_MS = 1500L
/** So lange blendet Stopp nach der Hälfte aus, wie ein Fade-out: Da kürzt Jan meist das Ende ab. */
const val AUSBLENDEN_ENDE_MS = 3000L
private const val AUSBLENDEN_TAKT_MS = 40L

/**
 * Spielt einen Song (eine Stereo-Datei oder mehrere Einzelspuren) über ein [Mischpult] ab:
 * alle Spuren laufen sample-genau gemeinsam in einer Tonausgabe. Band liegt fest links,
 * Click/Cue/Ansage fest rechts. Nur vom Haupt-Thread aus benutzen.
 */
class Engine(private val context: Context) {

    private class Geladen(val songId: Long, val spuren: List<Spur>, val pult: Mischpult?)

    /** Geändert nur im Haupt-Thread, gelesen auch von der Mitspieler-Anzeige ([hoerbarMs]). */
    @Volatile private var aktuell: Geladen? = null
    private var vorrat: Geladen? = null
    /** Zählt die Aufträge zum Vorladen: Nur der letzte darf seinen Song hinlegen. */
    private var vorratNr = 0
    /** Für welchen Song gerade geöffnet wird. */
    private var vorratFuer: Long? = null
    private val haupt = Handler(Looper.getMainLooper())

    /** Ein Song ließ sich nicht öffnen: seine Nummer und der Grund. */
    var onFehler: ((Long, String) -> Unit)? = null

    val geladeneSongId: Long? get() = aktuell?.songId
    val hatSpuren: Boolean get() = aktuell?.pult != null
    /** Ist der geladene Song offen und in Ordnung? Sonst muss er neu geladen werden, Play bliebe stumm. */
    val lebt: Boolean get() = aktuell.lebt
    /** Datei oder Tonausgabe sind mitten im Song ausgefallen. Dann ist [istZuEnde] kein Songende. */
    val gerissen: Boolean get() = pult?.gerissen == true
    private val Geladen?.lebt: Boolean get() = this?.pult?.let { !it.gerissen } == true

    private val pult: Mischpult? get() = aktuell?.pult

    val spielt: Boolean get() = pult?.spielt == true
    val positionMs: Long get() = pult?.let { p -> p.positionFrames * 1000 / p.rate } ?: 0L
    /** Wie [positionMs], aber so, wie man es gerade hört (für die Mitspieler-Anzeige). */
    val hoerbarMs: Long get() = pult?.let { p -> p.hoerbarFrames * 1000 / p.rate } ?: 0L
    val dauerMs: Long get() = pult?.let { p -> if (p.frames > 0) p.frames * 1000 / p.rate else 0L } ?: 0L
    val istZuEnde: Boolean get() = pult?.zuEnde == true
    /** Wohin Android den geladenen Song leitet (null = nichts geladen). */
    val geroutet: android.media.AudioDeviceInfo? get() = pult?.geroutet

    // ── Laden ────────────────────────────────────────────────────────────────

    fun laden(songId: Long, spuren: List<Spur>, mix: Map<String, Int>) {
        ausblendNr++; blendetAus = false
        val v = vorrat
        // 30.12.: Ein missglückter Vorrat (Datei war kurz nicht da) wird neu versucht, statt stumm zu bleiben.
        if (v != null && v.lebt && v.songId == songId && v.spuren == spuren) {
            vorrat = null
            freigeben(aktuell)
            aktuell = v
        } else {
            freigeben(aktuell)
            aktuell = bauen(songId, spuren)
        }
        mixSetzen(mix)
        aktuell?.pult?.springen(0L)
    }

    /** Liegt [songId] schon offen da? Dann startet er ohne Wartezeit. */
    fun bereit(songId: Long): Boolean = vorrat?.songId == songId && vorrat.lebt

    /**
     * Öffnet den Song danach schon. Im Hintergrund (1.1.2027): Hängt die Datei, hängt sonst die ganze Bedienung,
     * mitten im laufenden Song.
     */
    suspend fun vorladen(songId: Long, spuren: List<Spur>, mix: Map<String, Int>) {
        // Nur ein anderer Song bricht das Öffnen ab. Song antippen und sofort „Jetzt“ fordert denselben zweimal an: Wer
        // zuerst fertig ist, liefert ihn. Vorher brach der zweite den ersten ab, und „Jetzt“ tat nichts.
        if (vorratFuer != songId) { vorratNr++; vorratFuer = songId }
        val nr = vorratNr
        if (bereit(songId) || aktuell?.songId == songId) return
        val neu = withContext(Dispatchers.IO) { bauen(songId, spuren) }
        if (nr != vorratNr || aktuell?.songId == songId || bereit(songId)) { freigeben(neu); return }
        freigeben(vorrat)
        vorrat = neu
        mixAnwenden(neu, mix)
    }

    /** Der Laptop hat Musikdateien ersetzt (30.12.): Der vorgeladene Song hielte sonst noch die alte Datei offen. */
    fun vorratWeg() { vorratNr++; vorratFuer = null; freigeben(vorrat); vorrat = null }

    fun entladen() { ausblendNr++; blendetAus = false; freigeben(aktuell); aktuell = null }

    // ── Wiedergabe ───────────────────────────────────────────────────────────

    fun play() { ausblendenAbbrechen(); pult?.play() }

    fun pause() { pult?.pause(); ausblendenAbbrechen() }

    fun stop() { pult?.let { it.pause(); it.springen(0L) }; ausblendenAbbrechen() }

    // ── Ausblenden (27.11., Jan: „Stopp sicherer machen“) ───────────────────
    // Stopp schnitt den Song hart ab. Jetzt wird er leiser bis still, dann angehalten und an den
    // Anfang gestellt. Jeder andere Befehl (Play, Pause, Stopp, neuer Song) bricht das Ausblenden ab
    // und stellt die Lautstärke zurück.

    private var ausblendNr = 0
    var blendetAus = false; private set

    fun ausblendenUndStoppen(dauerMs: Long = AUSBLENDEN_MS, fertig: () -> Unit = {}) {
        val p = pult ?: run { fertig(); return }
        val nr = ++ausblendNr
        blendetAus = true
        val schritte = (dauerMs / AUSBLENDEN_TAKT_MS).toInt().coerceAtLeast(1)
        var i = 0
        val schritt = object : Runnable {
            override fun run() {
                if (nr != ausblendNr || pult !== p) return
                i++
                // Quadratisch: klingt gleichmäßiger leiser als eine gerade Linie.
                val rest = 1f - i.toFloat() / schritte
                p.lautstaerke(rest * rest)
                if (i < schritte) { haupt.postDelayed(this, AUSBLENDEN_TAKT_MS); return }
                p.pause(); p.springen(0L); p.lautstaerke(1f)
                blendetAus = false
                fertig()
            }
        }
        haupt.post(schritt)
    }

    private fun ausblendenAbbrechen() {
        ausblendNr++
        blendetAus = false
        pult?.lautstaerke(1f)
    }

    fun seek(ms: Long) {
        val p = pult ?: return
        val ziel = ms.coerceIn(0L, maxOf(0L, dauerMs - 50))
        p.springen(ziel * p.rate / 1000)
    }

    // ── Eingriffe vom Fußschalter (30.12.) ───────────────────────────────────

    /** Ohne Lücke von [abMs] nach [nachMs], mit [immer] jedes Mal wieder. false = zu spät dafür. */
    fun naht(abMs: Long, nachMs: Long, immer: Boolean): Boolean = pult?.let { it.naht(abMs * it.rate / 1000, nachMs * it.rate / 1000, immer) } ?: false
    fun nahtWeg() { pult?.nahtWeg() }
    val nahtOffen: Boolean get() = pult?.nahtOffen == true

    /** Band an oder aus, der Click läuft weiter. [abMs] = auf dieser Eins, null = sofort. */
    fun band(an: Boolean, abMs: Long?) { pult?.let { it.band(an, (abMs ?: 0L) * it.rate / 1000) } }
    val bandDa: Boolean get() = pult?.bandDa != false
    val gemischtBisMs: Long get() = pult?.let { it.gemischtBis * 1000 / it.rate } ?: 0L

    // ── Mixer ────────────────────────────────────────────────────────────────

    fun mixSetzen(mix: Map<String, Int>) { aktuell?.let { mixAnwenden(it, mix) } }

    private fun mixAnwenden(g: Geladen, mix: Map<String, Int>) {
        val p = g.pult ?: return
        g.spuren.forEachIndexed { i, spur ->
            val pg = p.pegel[i]
            when (spur.rolle) {
                Rolle.STEREO -> pg.setze(verstaerkung(mix[Spuren.KANAL_BAND]), 0f, 0f, verstaerkung(mix[Spuren.KANAL_CLICK]))
                Rolle.BAND -> { val v = verstaerkung(mix[spur.name.lowercase()]) / 2f; pg.setze(v, v, 0f, 0f) }
                Rolle.OHR -> { val v = verstaerkung(mix[spur.name.lowercase()]) / 2f; pg.setze(0f, 0f, v, v) }
            }
        }
    }

    // ── Sprachnotizen (Ansagen, Warnton): hart rechts ────────────────────────

    private var notiz: MediaPlayer? = null

    val notizPositionMs: Long get() = notiz?.let { runCatching { it.currentPosition.toLong() }.getOrDefault(0L) } ?: 0L
    val notizDauerMs: Long get() = notiz?.let { runCatching { it.duration.toLong() }.getOrDefault(0L) } ?: 0L
    val notizLaeuft: Boolean get() = notiz != null

    fun notizSpielen(pfad: String, lautstaerke: Float = 1f, fertig: () -> Unit) {
        notizStoppen()
        if (pfad.isBlank()) { fertig(); return }
        val mp = MediaPlayer()
        try {
            mp.setDataSource(pfad)
            @Suppress("DEPRECATION") mp.setVolume(0f, lautstaerke.coerceIn(0f, 1f) * Mischpult.AUSGANG)
            mp.setOnCompletionListener { notizStoppen(); fertig() }
            mp.setOnErrorListener { _, _, _ -> notizStoppen(); fertig(); true }
            mp.prepare()
            mp.start()
            notiz = mp
        } catch (e: Exception) {
            Log.e(TAG, "Notiz nicht abspielbar: $pfad", e)
            runCatching { mp.release() }
            fertig()
        }
    }

    fun notizStoppen() {
        notiz?.let { p -> runCatching { p.stop() }; runCatching { p.release() } }
        notiz = null
    }

    fun freigebenAlles() { vorratNr++; vorratFuer = null; freigeben(aktuell); freigeben(vorrat); aktuell = null; vorrat = null; notizStoppen() }

    // ── Bauen (läuft auch im Hintergrund, ändert hier nichts) ────────────────

    private fun freigeben(g: Geladen?) { g?.pult?.let { runCatching { it.freigeben() } } }

    private fun bauen(songId: Long, spuren: List<Spur>): Geladen {
        if (spuren.isEmpty()) return Geladen(songId, spuren, null)
        val quellen = ArrayList<Quelle>()
        return try {
            spuren.forEach { quellen += Quellen.oeffnen(context, it.uri) }
            // Alle Spuren auf die Rate der ersten bringen (normalerweise sind sie gleich).
            val rate = quellen[0].rate
            val gleich = quellen.map { if (it.rate == rate) it else Umrechner(it, rate) }
            Geladen(songId, spuren, Mischpult(context, gleich, gleich.map { Pegel() }, "song$songId"))
        } catch (e: Exception) {
            Log.e(TAG, "Song $songId nicht ladbar", e)
            quellen.forEach { runCatching { it.close() } }
            haupt.post { onFehler?.invoke(songId, e.message ?: e.javaClass.simpleName) }
            Geladen(songId, spuren, null)
        }
    }

    companion object {
        /** Stufe 10 = volle Lautstärke, jede Stufe darunter 3 dB leiser, negativ = stumm. */
        fun verstaerkung(stufe: Int?): Float {
            val s = stufe ?: 10
            if (s <= 0) return 0f
            return 10f.pow((s.coerceAtMost(10) - 10) * 3f / 20f)
        }
    }
}
