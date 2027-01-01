package show.jangregersen.buehne.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.Parcel
import android.os.SystemClock
import android.provider.Settings
import android.util.Log

/**
 * Androids Hörschutz darf nie mitten im Song zuschlagen (2.1.2027, Jan nach dem Neujahrsgig: „das darf nicht
 * passieren“). Am 1.1. um 18:56:35 drehte Android mitten in einem Song auf Stufe 2 von 15, fast stumm, und fragte nach.
 *
 * So arbeitet die Sperre (im Android des Mudita nachgelesen, `services.jar`, AudioService.onCheckMusicActive): Jede
 * Minute, in der Musik lauter als die Schwelle über USB, Kabel oder Bluetooth läuft, zählt Android hoch, egal aus
 * welcher App. Nach 20 Stunden sperrt es. Nach dem OK im Fenster fängt der Zähler wieder vorne an.
 *
 * Der Zähler steht in den Einstellungen, gelesen wird er aber nur beim Neustart, oder wenn jemand den Ton-Dienst
 * bittet, alles neu einzulesen. Beides tut TrikTrak beim Öffnen, solange nichts läuft ([zuruecksetzen]): Ein Abend
 * dauert keine 20 Stunden, also kommt die Sperre auf der Bühne nicht mehr. Am Ton selbst ändert sich nichts.
 *
 * Dafür braucht es einmal ein Recht, das nur der Laptop geben kann (es bleibt bei neuen Fassungen erhalten):
 * `adb shell pm grant show.jangregersen.buehne android.permission.WRITE_SECURE_SETTINGS`
 * Kann TrikTrak den Zähler nicht zurücksetzen, steht das auf der Gig-Seite ([Lage.OFFEN]), also zu Hause und nicht
 * erst auf der Bühne. Prüfen: `adb shell dumpsys audio | grep mMusicActiveMs`.
 */
object Hoerschutz {
    private const val TAG = "Hoerschutz"
    private const val ZAEHLER = "unsafe_volume_music_active_ms"

    /** „Gerade bestätigt“. 0 hieße „noch nie bestätigt“, dann sperrt Android nach dem nächsten Neustart. */
    private const val FRISCH = 1

    /**
     * Nummer von `IAudioService.reloadAudioSettings` je System. Sie kann sich mit jedem Update verschieben, darum gilt
     * sie nur für genau das System, in dem sie nachgelesen wurde (`framework.jar`, `dexdump`, Feld
     * `TRANSACTION_reloadAudioSettings`). Kommt ein neues MuditaOS: dort nachlesen und hier dazuschreiben.
     */
    private val NEU_EINLESEN = mapOf("Mudita/Kompakt/Kompakt:12/SP1A.210812.016/20261116:user/dev-keys" to 48)

    /** Öfter als einmal in der Stunde bringt es nichts. */
    private const val ABSTAND_MS = 60 * 60_000L
    private var zuletzt: Long? = null
    private var gescheitert = false

    enum class Lage {
        /** Kein Mudita: TrikTrak fasst nichts an. */
        FREMD,
        /** Der Zähler lässt sich zurücksetzen. */
        BEREIT,
        /** Recht fehlt oder MuditaOS ist neu: Die Sperre kann wieder mitten im Song kommen. */
        OFFEN
    }

    fun lage(system: String, recht: Boolean): Lage = when {
        !system.startsWith("Mudita/") -> Lage.FREMD
        recht && system in NEU_EINLESEN -> Lage.BEREIT
        else -> Lage.OFFEN
    }

    fun lage(c: Context): Lage =
        lage(Build.FINGERPRINT, c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED)
            .let { if (it == Lage.BEREIT && gescheitert) Lage.OFFEN else it }

    /**
     * Den Zähler auf Anfang stellen. Nur aufrufen, wenn nichts läuft, und BEVOR die Lautstärke auf voll geht: Android
     * liest dabei auch die gespeicherten Lautstärken neu ein, und eine eben erst gesetzte steht dort noch nicht.
     */
    fun zuruecksetzen(c: Context) {
        val jetzt = SystemClock.elapsedRealtime()
        if (zuletzt.let { it != null && jetzt - it < ABSTAND_MS } || lage(c) != Lage.BEREIT) return
        runCatching {
            check(Settings.Secure.putInt(c.contentResolver, ZAEHLER, FRISCH)) { "Zähler lässt sich nicht schreiben" }
            neuEinlesen(NEU_EINLESEN.getValue(Build.FINGERPRINT))
            zuletzt = jetzt
            Log.i(TAG, "Zähler auf Anfang, ${SystemClock.elapsedRealtime() - jetzt} ms")
        }.onFailure { gescheitert = true; Log.w(TAG, "Zähler nicht zurückgesetzt: $it") }
    }

    /** Direkt über die Nummer: Den Namen gibt Android Apps nicht mehr heraus. */
    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun neuEinlesen(nummer: Int) {
        val dienst = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, Context.AUDIO_SERVICE) as IBinder
        val hin = Parcel.obtain()
        val her = Parcel.obtain()
        try {
            hin.writeInterfaceToken("android.media.IAudioService")
            check(dienst.transact(nummer, hin, her, 0)) { "Aufruf $nummer unbekannt" }
            her.readException()
        } finally {
            hin.recycle(); her.recycle()
        }
    }
}
