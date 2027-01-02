package show.jangregersen.buehne.audio

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import show.jangregersen.buehne.daten.Testdatei
import java.io.File

/**
 * Jan spielt immer mit voller Medienlautstärke (früher stand sie aus Versehen auf halb). Sobald die
 * App offen ist, steht sie auf voll und bleibt dort: solange die App zu sehen ist oder ein Song
 * bzw. eine Pause läuft (auch bei dunklem Bildschirm). Wird sie von außen verstellt, geht sie
 * sofort zurück auf voll. Verlässt Jan die App, gilt wieder die Lautstärke von vorher (sonst
 * wären z. B. Kopfhörer in anderen Apps plötzlich auf voll).
 *
 * 26.12. (Jan: „wenn ich schließe, dann bleibt die Lautstärke immer voll aufgerissen“): Bisher hielt
 * die App sie nach dem letzten Song noch 15 min fest, auch auf dem Startbildschirm, und jede leiser-
 * Taste wurde zurückgestellt. Jetzt lässt sie beim Verlassen sofort los, wenn nichts läuft; nur bei
 * gesperrtem Bildschirm (Set-Pause) hält sie weiter. Die alte Stufe steht pro Ausgang in einer Datei
 * ([LautstaerkeMerker]) und übersteht damit auch ein hartes Ende.
 *
 * Gehörschutz-Sperre (14.11., Jan am Gig: nach der Android-Frage "über den Schwellenwert?" kam kein
 * Ton mehr): Android lässt Kopfhörer/USB-Adapter erst nach einem OK im System-Fenster über eine
 * Schwelle (beim Kompakt Stufe 2 von 15) und schaltet diese Sperre nach 20 Stunden lauter Musik
 * wieder ein, am 1.1.2027 mitten im Song. Seit 2.1.2027 zählt [Hoerschutz] mit und meldet sich lange
 * vorher. Ist die Sperre doch einmal an, blockiert Android das Hochstellen ohne Meldung: [gedrosselt]
 * meldet das sofort, die App zeigt einen großen Hinweis, und [freigeben] holt das System-Fenster mit
 * dem OK-Knopf von selbst hervor.
 *
 * Zusammen mit der Lautstärke schaltet [ShowRuhe] "Bitte nicht stören" ein und wieder aus.
 *
 * Für Tests am Gerät: Liegt `files/test-leise`, fasst die App die Lautstärke nicht an.
 * Liegt `files/test-gedrosselt`, tut sie so, als wäre die Sperre aktiv (nur für den Hinweis).
 */
object VolleLautstaerke {
    private const val GEAENDERT = "android.media.VOLUME_CHANGED_ACTION"
    private const val STROM = "android.media.EXTRA_VOLUME_STREAM_TYPE"
    private const val MERKER = "lautstaerke-vorher.txt"

    private var ctx: Context? = null
    private var spielt: () -> Boolean = { false }
    private var showLaeuft: () -> Boolean = { false }
    private var sichtbar = false
    /** Jan hat TrikTrak verlassen (nicht nur den Bildschirm gesperrt). Gilt, bis es wieder zu sehen ist. */
    private var verlassen = false
    /** Lautstärke pro Ausgang, bevor die App sie hochgestellt hat. */
    private var merker: LautstaerkeMerker? = null
    private val haupt = Handler(Looper.getMainLooper())

    private val _gedrosselt = MutableStateFlow(false)
    /** true = App hält die Lautstärke, kommt aber nicht auf voll (Gehörschutz-Sperre). */
    val gedrosselt: StateFlow<Boolean> = _gedrosselt

    /** [spielt] = Song oder Pause läuft; [showLaeuft] = dazu die Zeit danach (Set-Pause, [Buehne.showLaeuft]). */
    fun einrichten(app: Context, spielt: () -> Boolean, showLaeuft: () -> Boolean) {
        val c = app.applicationContext
        ctx = c
        this.spielt = spielt
        this.showLaeuft = showLaeuft
        merker = LautstaerkeMerker(File(c.filesDir, MERKER))
        val empfaenger = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                // Entsperrt: Kommt TrikTrak dabei nicht nach vorn, hat Jan es verlassen.
                if (i.action == Intent.ACTION_USER_PRESENT) gleichPruefen()
                // Ausschalten, ohne TrikTrak vorher zu verlassen: Auch dann soll der Neustart zählen.
                else if (i.action == Intent.ACTION_SHUTDOWN) Hoerschutz.mitzaehlen(c)
                else if (i.getIntExtra(STROM, AudioManager.STREAM_MUSIC) == AudioManager.STREAM_MUSIC) pruefen()
            }
        }
        val filter = IntentFilter(GEAENDERT).apply { addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_SHUTDOWN) }
        ContextCompat.registerReceiver(c, empfaenger, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        // Kopfhörer oder USB dran/ab: Der neue Ausgang hat seine eigene Stufe.
        (c.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(neu: Array<out AudioDeviceInfo>) = gleichPruefen()
            override fun onAudioDevicesRemoved(weg: Array<out AudioDeviceInfo>) = gleichPruefen()
        }, haupt)
    }

    /** Mit etwas Abstand prüfen: Android leitet den Ton um bzw. holt TrikTrak nach vorn. */
    private fun gleichPruefen() { haupt.postDelayed({ pruefen() }, 1500) }

    /** Die App ist zu sehen (true) oder nicht mehr (false). */
    fun sichtbar(an: Boolean) {
        sichtbar = an
        if (an) verlassen = false
        ctx?.let { Hoerschutz.mitzaehlen(it) }
        pruefen()
    }

    /** Bildschirm aus oder gesperrt: TrikTrak ist dann nicht zu sehen, aber auch nicht verlassen. */
    private fun gesperrt(c: Context): Boolean =
        (c.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isInteractive == false ||
            (c.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isKeyguardLocked == true

    /** Stellt voll ein oder gibt die alte Lautstärke zurück. Antwort: Steht sie jetzt, wie sie soll? */
    fun pruefen(): Boolean {
        val c = ctx ?: return true
        if (!sichtbar && !gesperrt(c)) verlassen = true
        val halten = LautstaerkeMerker.halten(sichtbar, spielt(), showLaeuft(), verlassen)
        // 30.12. (Jan: „sobald ich rausgehe, dass ich dann wieder Nachrichten bekomme“): Die Ruhe folgt
        // derselben Regel wie die Lautstärke. Vorher blieb sie nach dem Verlassen noch bis zu 15 min an.
        val ruhe = halten
        val testLeise = Testdatei.liegt(c.filesDir, "test-leise")
        // Testläufe (test-leise) schalten "Bitte nicht stören" nie ein (27.11.): Das Testskript beendet
        // die App am Ende hart, dann blieb die Ruhe an, und Anrufe kamen stumm an.
        if (ruhe && !testLeise) ShowRuhe.an(c) else ShowRuhe.aus(c)
        if (testLeise) {
            _gedrosselt.value = halten && File(c.filesDir, "test-gedrosselt").exists()
            return true
        }
        val am = c.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return true
        val voll = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val jetzt = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val ausgang = TonAusgang.bestimmen(c, Stille.geroutet).art.name
        if (halten) {
            merker?.merken(ausgang, jetzt, voll)
            if (jetzt < voll) runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, voll, 0) }
            val ok = am.getStreamVolume(AudioManager.STREAM_MUSIC) >= voll
            _gedrosselt.value = !ok
            return ok
        }
        _gedrosselt.value = false
        merker?.zurueck(ausgang, jetzt, voll)?.let { v -> runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0) } }
        return true
    }

    /**
     * Knopf "Ton freigeben": stellt auf voll MIT Anzeige. Ist die Gehörschutz-Sperre aktiv, zeigt
     * Android dabei sein Fenster mit OK; nach dem OK meldet sich die Lautstärke und [pruefen] läuft.
     */
    fun freigeben() {
        val c = ctx ?: return
        if (Testdatei.liegt(c.filesDir, "test-leise")) { File(c.filesDir, "test-gedrosselt").delete(); pruefen(); return }
        val am = c.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), AudioManager.FLAG_SHOW_UI) }
        pruefen()
    }
}
