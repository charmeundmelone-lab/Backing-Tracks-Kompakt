package show.jangregersen.buehne.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Live regelbare Verteilung einer Spur: links = inL*a + inR*b, rechts = inL*c + inR*d. */
class Pegel {
    @Volatile var a = 1f
    @Volatile var b = 0f
    @Volatile var c = 0f
    @Volatile var d = 1f
    fun setze(a: Float, b: Float, c: Float, d: Float) { this.a = a; this.b = b; this.c = c; this.d = d }
}

/**
 * Spielt alle Spuren eines Songs sample-genau gemeinsam ab: ein Faden liest aus jeder Quelle
 * denselben Block, mischt ihn auf Stereo (Band links, Ohr rechts) und schreibt ihn in EINE
 * AudioTrack. Spuren können so nie gegeneinander verrutschen.
 *
 * Der Faden füllt den Puffer schon vor dem Start, damit "Play" sofort klingt.
 */
class Mischpult(context: Context, private val quellen: List<Quelle>, val pegel: List<Pegel>, private val name: String) {
    val rate: Int = quellen.firstOrNull()?.rate ?: 48000
    val frames: Long = quellen.maxOfOrNull { it.frames } ?: 0L

    private val track: AudioTrack
    private val pufferFrames: Int
    private val lock = Object()
    private val wach: PowerManager.WakeLock =
        (context.getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "buehne:wiedergabe")

    @Volatile private var laeuft = false
    @Volatile private var beendet = false
    @Volatile private var quellenLeer = false
    @Volatile var zuEnde = false; private set
    /** Datei oder Tonausgabe sind mitten im Song ausgefallen (1.1.2027). Dann ist [zuEnde] kein Songende, und dieses Pult bleibt stumm. */
    @Volatile var gerissen = false; private set

    // Nur unter [lock] ändern
    private var sprungZiel = -1L
    private val stellen = Stellenplan()
    private var kopfBasis = 0L
    private var geschrieben = 0L

    // Naht und Band-Schalter (30.12., Fußschalter), nur unter [lock] ändern. Alles in Song-Frames.
    private var nahtAb = -1L
    private var nahtNach = 0L
    private var nahtImmer = false
    private var bandAb = -1L
    private var bandZiel = 1f
    /** Stelle im Song, bis zu der schon gemischt ist (dem Gehörten um den Tonpuffer voraus). */
    private var gelesen = 0L

    private val faden: Thread

    init {
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT)
        val ziel = maxOf(min * 2, rate / 5 * 8) // mind. 200 ms
        track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build())
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(ziel)
            .build()
        pufferFrames = track.bufferSizeInFrames
        faden = Thread({ schleife() }, "Mischpult-$name").also { it.start() }
    }

    // ── Steuerung (beliebiger Faden) ─────────────────────────────────────────

    fun play() {
        synchronized(lock) {
            if (zuEnde) springenIntern(0)
            laeuft = true
            if (!wach.isHeld) wach.acquire(6 * 60 * 60 * 1000L)
            runCatching { track.play() }
            lock.notifyAll()
        }
    }

    fun pause() {
        synchronized(lock) {
            laeuft = false
            runCatching { track.pause() }
            if (wach.isHeld) wach.release()
        }
    }

    /** Gerät, an das Android diese Tonausgabe gerade leitet (USB-Adapter, Bluetooth, Lautsprecher …). */
    val geroutet: android.media.AudioDeviceInfo? get() = runCatching { track.routedDevice }.getOrNull()

    /** Lautstärke dieser Tonausgabe, 0..1 (Ausblenden beim Stopp, 27.11.). Wirkt sofort, auch auf schon gepufferten Ton. */
    fun lautstaerke(v: Float) { runCatching { track.setVolume(v.coerceIn(0f, 1f)) } }

    fun springen(frame: Long) { synchronized(lock) { springenIntern(frame); lock.notifyAll() } }

    private fun springenIntern(frame: Long) {
        sprungZiel = frame.coerceIn(0L, maxOf(0L, frames))
        zuEnde = false
        // Wer springt oder stoppt, fängt sauber an: keine Naht mehr offen, Band wieder da.
        nahtAb = -1; bandAb = -1; bandZiel = 1f
    }

    /**
     * Ohne Lücke von Songstelle [ab] nach [nach] (30.12.). Der Ton läuft durch, nichts wird geleert.
     * Die Blende liegt kurz VOR beiden Stellen, damit der Schlag auf der Eins ganz bleibt.
     * [immer] = jedes Mal wieder (Schleife). false = zu spät, diese Stelle ist schon gemischt.
     */
    fun naht(ab: Long, nach: Long, immer: Boolean = false): Boolean = synchronized(lock) {
        if (sprungZiel >= 0 || quellenLeer || nach < 0 || ab > frames) return false
        if (ab - vorlauf(nach) < gelesen) return false
        nahtAb = ab; nahtNach = nach; nahtImmer = immer
        true
    }

    fun nahtWeg() { synchronized(lock) { nahtAb = -1 } }

    /** Kommt noch eine Naht? Nach einem Sprung, Stopp oder einer einmaligen Naht nicht mehr. */
    val nahtOffen: Boolean get() = synchronized(lock) { nahtAb >= 0 }

    /**
     * Schaltet die Band (links) kurz vor der Songstelle [ab] an oder aus, damit der Schlag dort schon ganz
     * da bzw. ganz weg ist. Der Click rechts läuft weiter. Schon vorbei = sofort.
     */
    fun band(an: Boolean, ab: Long) {
        synchronized(lock) { bandZiel = if (an) 1f else 0f; bandAb = maxOf(ab - bandVor, gelesen) }
    }

    /** Soll die Band zu hören sein (auch wenn sie erst auf der nächsten Eins wechselt)? */
    val bandDa: Boolean get() = synchronized(lock) { bandZiel > 0f }

    /** Bis hierhin ist schon gemischt, früher lässt sich nichts mehr ändern. */
    val gemischtBis: Long get() = synchronized(lock) { if (sprungZiel >= 0) sprungZiel else gelesen }

    private val bandVor: Long get() = rate * BAND_VOR_MS / 1000L

    private fun vorlauf(nach: Long): Long = minOf(rate * NAHT_VOR_MS / 1000L, nach)

    val spielt: Boolean get() = laeuft && !zuEnde

    val positionFrames: Long
        get() = synchronized(lock) {
            if (sprungZiel >= 0) return sprungZiel
            val kopf = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
            stellen.stelle((kopf - kopfBasis).coerceIn(0L, geschrieben))
        }

    private val stempel = AudioTimestamp()

    /**
     * Was in diesem Moment wirklich zu hören ist: [positionFrames] ohne das, was noch auf dem Weg zum
     * Lautsprecher ist. Kurz nach dem Start auch unter 0. Nur für die Mitspieler-Anzeige, ändert nichts am Ton.
     */
    val hoerbarFrames: Long
        get() = synchronized(lock) {
            val pos = positionFrames
            if (!spielt || sprungZiel >= 0) return pos
            if (runCatching { track.getTimestamp(stempel) }.getOrDefault(false)) {
                val kopf = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                val gehoert = (stempel.framePosition and 0xFFFFFFFFL) + (System.nanoTime() - stempel.nanoTime) * rate / 1_000_000_000L
                // Gleich nach Start oder Sprung meldet Android manchmal Unsinn, dann gilt der letzte gute Wert.
                val unterwegs = (kopf - gehoert) * 1000 / rate
                if (unterwegs in 0L..MAX_UNTERWEGS_MS) unterwegsMs = unterwegs
            }
            pos - unterwegsMs * rate / 1000
        }

    fun freigeben() {
        beendet = true
        synchronized(lock) { laeuft = false; lock.notifyAll() }
        faden.join(1000)
        runCatching { track.pause(); track.flush() }
        runCatching { track.release() }
        quellen.forEach { runCatching { it.close() } }
        if (wach.isHeld) wach.release()
    }

    // ── Mischfaden ───────────────────────────────────────────────────────────

    private fun schleife() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val block = 1024
        val aus = FloatArray(block * 2)
        val ein = quellen.map { FloatArray(block * maxOf(2, it.kanaele) * 4) }
        var offen = 0          // noch nicht geschriebene Werte in [aus]
        var offenAb = 0
        var stillSeit = 0L
        var letzterKopf = -1L
        var letzteMeldung = SystemClock.elapsedRealtime()
        var aussetzerGemeldet = 0
        var schreibFehler = 0
        val blende = (rate * NAHT_BLENDE_MS / 1000).coerceAtMost(block)
        val alt = FloatArray(blende * 2)
        var bandFaktor = 1f
        val bandSchritt = 1000f / (rate * BAND_RAMPE_MS)
        val mitschnitt = Mitschnitt.starten(name, rate)
        try {
            while (!beendet) {
                // Selbstkontrolle: läuft die Tonausgabe leer, steht es im Protokoll (Tag Mischpult).
                if (SystemClock.elapsedRealtime() - letzteMeldung > 5000) {
                    letzteMeldung = SystemClock.elapsedRealtime()
                    val u = runCatching { track.underrunCount }.getOrDefault(0)
                    if (u != aussetzerGemeldet) { Log.w(TAG, "$name: Tonausgabe lief leer, insgesamt $u Mal"); aussetzerGemeldet = u }
                    else if (laeuft) Log.i(TAG, "$name: läuft sauber, Position ${positionFrames / rate} s")
                }
                // Sprünge erledigen
                synchronized(lock) {
                    if (sprungZiel >= 0) {
                        runCatching { track.pause(); track.flush() }
                        quellen.forEach { it.springen(sprungZiel) }
                        stellen.neu(sprungZiel); gelesen = sprungZiel; geschrieben = 0; offen = 0; offenAb = 0
                        bandFaktor = 1f
                        kopfBasis = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                        quellenLeer = false; zuEnde = false; sprungZiel = -1
                        if (laeuft) runCatching { track.play() }
                    }
                }
                if (offen == 0) {
                    if (quellenLeer) {
                        // Ausklingen abwarten, dann Ende melden
                        val kopf = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                        val gespielt = kopf - kopfBasis
                        if (laeuft && !zuEnde) {
                            if (kopf != letzterKopf) { letzterKopf = kopf; stillSeit = SystemClock.elapsedRealtime() }
                            if (gespielt >= geschrieben || SystemClock.elapsedRealtime() - stillSeit > 600) zuEnde = true
                        }
                        warten(20); continue
                    }
                    // Angehalten: nur bis zum Puffer vorfüllen
                    // Akku (21.11.): angehalten fast schlafen, play() und Sprünge wecken sofort (notifyAll).
                    if (!laeuft && geschrieben >= pufferFrames - block) { warten(500); continue }
                    // Einen Block mischen, höchstens bis zur nächsten Naht bzw. bis zum Schalten der Band
                    var menge = block
                    var nahtJetzt = -1L
                    var bandNach = bandFaktor
                    synchronized(lock) {
                        if (nahtAb >= 0) {
                            val start = nahtAb - vorlauf(nahtNach)
                            if (gelesen >= start) {
                                nahtJetzt = nahtNach - vorlauf(nahtNach)
                                // Wartet die Band auf diese Eins, gilt jetzt die Eins am Ziel.
                                if (bandAb >= start) bandAb = maxOf(nahtJetzt, nahtNach - bandVor)
                                if (!nahtImmer) nahtAb = -1
                            }
                            else menge = minOf(menge.toLong(), start - gelesen).toInt()
                        }
                        if (bandAb >= 0 && nahtJetzt < 0) {
                            if (gelesen >= bandAb) bandAb = -1 else menge = minOf(menge.toLong(), bandAb - gelesen).toInt()
                        }
                        if (bandAb < 0) bandNach = bandZiel
                    }
                    var maxGelesen: Int
                    if (nahtJetzt >= 0) {
                        // Ende des alten Stücks merken, umsetzen, Anfang des neuen darüberblenden.
                        mischen(aus, ein, blende)
                        aus.copyInto(alt, 0, 0, blende * 2)
                        quellen.forEach { it.springen(nahtJetzt) }
                        maxGelesen = mischen(aus, ein, blende)
                        for (i in 0 until blende) {
                            val t = (i + 1f) / (blende + 1f)
                            aus[2 * i] = alt[2 * i] * (1 - t) + aus[2 * i] * t
                            aus[2 * i + 1] = alt[2 * i + 1] * (1 - t) + aus[2 * i + 1] * t
                        }
                        synchronized(lock) { if (sprungZiel < 0) { stellen.naht(geschrieben, nahtJetzt); gelesen = nahtJetzt } }
                    } else maxGelesen = mischen(aus, ein, menge)
                    synchronized(lock) { if (sprungZiel < 0) gelesen += maxGelesen }
                    if (bandFaktor != bandNach || bandFaktor != 1f) {
                        for (i in 0 until maxGelesen) {
                            if (bandFaktor < bandNach) bandFaktor = minOf(bandNach, bandFaktor + bandSchritt)
                            else if (bandFaktor > bandNach) bandFaktor = maxOf(bandNach, bandFaktor - bandSchritt)
                            aus[2 * i] *= bandFaktor
                        }
                    }
                    if (maxGelesen == 0) { quellenLeer = true; stillSeit = SystemClock.elapsedRealtime(); continue }
                    for (i in 0 until maxGelesen * 2) {
                        val v = aus[i] * AUSGANG; aus[i] = if (v > 1f) 1f else if (v < -1f) -1f else v
                    }
                    mitschnitt?.schreiben(aus, maxGelesen * 2)
                    offen = maxGelesen * 2; offenAb = 0
                }
                // Schreiben, ohne zu blockieren (Pause und Sprung bleiben so sofort wirksam)
                val w = track.write(aus, offenAb, offen, AudioTrack.WRITE_NON_BLOCKING)
                if (w < 0) {
                    Log.e(TAG, "write $w")
                    // Fängt sich die Tonausgabe nicht binnen einer Sekunde, ist sie weg (1.1.2027, vorher blieb es endlos still).
                    if (++schreibFehler > 20) error("Tonausgabe meldet Fehler $w")
                    warten(50); continue
                }
                schreibFehler = 0
                synchronized(lock) { if (sprungZiel < 0) geschrieben += w / 2 }
                offenAb += w; offen -= w
                if (offen > 0) warten(if (laeuft) 5 else 500)
            }
        } catch (e: Exception) {
            Log.e(TAG, "$name: Mischfaden abgebrochen", e)
            gerissen = true
            quellenLeer = true; zuEnde = true
        } finally {
            mitschnitt?.schliessen()
        }
    }

    /** Mischt die nächsten [n] Frames aller Quellen nach [aus]. Gibt zurück, wie viele es wirklich waren (0 = Ende). */
    private fun mischen(aus: FloatArray, ein: List<FloatArray>, n: Int): Int {
        aus.fill(0f)
        var maxGelesen = 0
        for (s in quellen.indices) {
            val q = quellen[s]
            val m = q.lesen(ein[s], n)
            if (m <= 0) continue
            if (m > maxGelesen) maxGelesen = m
            val k = q.kanaele
            val p = pegel[s]
            val pa = p.a; val pb = p.b; val pc = p.c; val pd = p.d
            val e = ein[s]
            if (k == 1) {
                val l = pa + pb; val r = pc + pd
                for (i in 0 until m) { val v = e[i]; aus[2 * i] += v * l; aus[2 * i + 1] += v * r }
            } else {
                for (i in 0 until m) {
                    val l = e[i * k]; val r = e[i * k + 1]
                    aus[2 * i] += l * pa + r * pb
                    aus[2 * i + 1] += l * pc + r * pd
                }
            }
        }
        return maxGelesen
    }

    private fun warten(ms: Long) { synchronized(lock) { if (!beendet && sprungZiel < 0) lock.wait(ms) } }

    companion object {
        private const val TAG = "Mischpult"

        /** Weg vom Mischpult zum Lautsprecher in ms, zuletzt gemessen. Gilt für alle Songs, es ist derselbe Ausgang. */
        @Volatile var unterwegsMs = 0L
            private set
        /** Mehr ist kein Tonpuffer, sondern ein Messfehler. */
        private const val MAX_UNTERWEGS_MS = 500L

        /** Naht: Die Blende beginnt 30 ms vor der Eins und ist 10 ms davor fertig, der Schlag selbst bleibt unberührt. */
        const val NAHT_VOR_MS = 30
        const val NAHT_BLENDE_MS = 20
        private const val BAND_RAMPE_MS = 6
        private const val BAND_VOR_MS = 10

        /**
         * Ausgangspegel der ganzen App in dB. Jan fand den Kompakt am Gig lauter als sein altes
         * Nothing Phone 3a (gleicher USB-Adapter, beide auf voll). Ausgelesen am 14.11.: Die
         * Lautstärkekurve des Nothing endet bei −2 dB, die des Kompakt bei 0 dB. Die
         * Medienlautstärke bleibt auf voll (VolleLautstaerke), nur die App gibt 2 dB weniger aus.
         */
        const val AUSGANG_DB = -2f
        val AUSGANG: Float = Math.pow(10.0, AUSGANG_DB / 20.0).toFloat()
    }
}

/** Fehlersuche: liegt files/mitschnitt.an, schreibt jedes Mischpult seine ersten 20 s Ausgabe
 * (float32 LE, stereo) mit. Steht eine Zahl darin, so viele Sekunden. */
class Mitschnitt private constructor(private val f: FileOutputStream, private var rest: Long) {
    private val buf = ByteBuffer.allocate(8192 * 4).order(ByteOrder.LITTLE_ENDIAN)

    fun schreiben(werte: FloatArray, n: Int) {
        if (rest <= 0) return
        val m = minOf(n.toLong(), rest).toInt()
        var i = 0
        while (i < m) {
            buf.clear()
            val stueck = minOf(m - i, buf.capacity() / 4)
            for (j in 0 until stueck) buf.putFloat(werte[i + j])
            f.write(buf.array(), 0, stueck * 4)
            i += stueck
        }
        rest -= m
        if (rest <= 0) schliessen()
    }

    fun schliessen() { runCatching { f.close() }; rest = 0 }

    companion object {
        @Volatile var ordner: File? = null
        fun starten(name: String, rate: Int): Mitschnitt? {
            val o = ordner ?: return null
            val an = File(o, "mitschnitt.an")
            if (!an.exists()) return null
            val sek = runCatching { an.readText().trim().toLong() }.getOrDefault(20L)
            val sauber = name.replace(Regex("[^A-Za-z0-9]"), "_")
            return Mitschnitt(FileOutputStream(File(o, "mitschnitt-$sauber-$rate.f32")), rate * 2L * sek)
        }
    }
}
