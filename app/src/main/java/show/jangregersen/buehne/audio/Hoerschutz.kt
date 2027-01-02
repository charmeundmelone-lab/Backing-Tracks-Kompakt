package show.jangregersen.buehne.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import java.io.File

/**
 * Androids Hörschutz darf nie mitten im Song zuschlagen (2.1.2027, Jan nach dem Neujahrsgig: „das darf nicht
 * passieren“). Am 1.1. um 18:56:35 drehte Android mitten in einem Song auf Stufe 2 von 15, fast stumm, und fragte nach.
 *
 * So arbeitet die Sperre (im Android des Mudita nachgelesen, `services.jar`, AudioService): Jede Minute, in der Musik
 * lauter als die Schwelle über USB, Kabel oder Bluetooth läuft, zählt der Ton-Dienst hoch, egal aus welcher App. Nach
 * 20 Stunden sperrt er. Nach dem OK im Fenster fängt er wieder vorne an.
 *
 * Eine Kopie des Zählers steht in den Einstellungen. TrikTrak darf sie lesen und überschreiben, den Dienst aber nicht
 * bitten, sie neu einzulesen. Fassung 39 versuchte das, der Mudita lehnte ab (MANAGE_ROLE_HOLDERS bekommen nur
 * Systemprogramme). Von selbst liest der Dienst sie beim Hochfahren. Darum:
 * - TrikTrak stellt die Kopie beim Öffnen, Verlassen und Herunterfahren auf Anfang ([mitzaehlen]). Jeder Neustart des
 *   Mudita setzt den Zähler damit zurück.
 * - Hat Android [MELDEN_AB] gezählt, bittet TrikTrak beim Öffnen um diesen Neustart ([meldung]). Bis zur Sperre
 *   bleiben dann noch acht Stunden, da passt auch ein langer Abend hinein.
 * Am Ton ändert sich nichts.
 *
 * Überschreiben geht nur mit einem Recht, das der Laptop einmal gibt (es bleibt bei neuen Fassungen erhalten):
 * `adb shell pm grant show.jangregersen.buehne android.permission.WRITE_SECURE_SETTINGS`
 * Prüfen: `adb shell dumpsys audio | grep mMusicActiveMs` und `adb logcat -s Hoerschutz`.
 */
object Hoerschutz {
    private const val TAG = "Hoerschutz"
    private const val KOPIE = "unsafe_volume_music_active_ms"
    private const val MERKER = "hoerschutz.txt"
    const val STUNDE = 3_600_000

    /** „Gerade bestätigt“. 0 hieße „noch nie bestätigt“, dann sperrt Android nach dem nächsten Neustart. */
    const val FRISCH = 1

    /** Ab hier meldet sich TrikTrak. Android sperrt nach 20 Stunden. */
    const val MELDEN_AB = 12 * STUNDE

    /** Öfter als einmal in der Stunde sagt TrikTrak es nicht. */
    private const val ABSTAND_MS = 60 * 60_000L
    private var zuletztGemeldet: Long? = null

    /** So viel laute Musik hat Android gezählt, nachgesehen nach dem Hochfahren Nummer [start]. */
    data class Stand(val ms: Int, val start: Int) {
        fun zeile() = "$ms $start"

        companion object {
            fun lesen(zeile: String): Stand? {
                val zahlen = zeile.trim().split(' ').map { it.toIntOrNull() ?: return null }
                return if (zahlen.size == 2) Stand(zahlen[0], zahlen[1]) else null
            }
        }
    }

    /**
     * Steht in der Kopie [FRISCH], hat TrikTrak das selbst hineingeschrieben: Im Ton-Dienst läuft der alte Zähler
     * weiter, bis der Mudita neu startet. Jede andere Zahl kommt von Android und stimmt.
     */
    fun stand(kopie: Int, gemerkt: Stand?, start: Int): Stand =
        if (kopie == FRISCH && gemerkt != null && gemerkt.start == start) gemerkt else Stand(kopie, start)

    /** Was Jan vor dem nächsten Gig tun soll. null = nichts. */
    fun rat(ms: Int, recht: Boolean): String? = when {
        ms < MELDEN_AB -> null
        recht -> "Schalte den Mudita vor dem nächsten Gig einmal aus und wieder ein. $SONST"
        // Ohne das Recht hilft ein Neustart nicht.
        else -> "Steck den Mudita vor dem nächsten Gig an den Laptop und sag Claude Bescheid. $SONST"
    }

    private const val SONST = "Sonst kann Androids Hörschutz den Ton mitten im Song abdrehen."

    private fun recht(c: Context) = c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
    private fun datei(c: Context) = File(c.filesDir, MERKER)
    private fun gemerkt(c: Context) = runCatching { Stand.lesen(datei(c).readText()) }.getOrNull()

    /** Nachsehen, merken, dann die Kopie auf Anfang. Darf jederzeit laufen, auch während ein Song spielt. */
    fun mitzaehlen(c: Context) {
        runCatching {
            val kopie = Settings.Secure.getInt(c.contentResolver, KOPIE, 0)
            val alt = gemerkt(c)
            val neu = stand(kopie, alt, Settings.Global.getInt(c.contentResolver, Settings.Global.BOOT_COUNT, 0))
            if (neu != alt) {
                // Erst merken, dann überschreiben: Scheitert das Merken, bleibt Androids Zahl stehen.
                datei(c).writeText(neu.zeile())
                Log.i(TAG, "Android hat ${neu.ms / 60_000} min laute Musik gezählt, Sperre nach ${20 * 60} min")
            }
            if (kopie != FRISCH && recht(c)) check(Settings.Secure.putInt(c.contentResolver, KOPIE, FRISCH)) { "nicht geschrieben" }
            gescheitert = false
        }.onFailure { gescheitert = true; Log.w(TAG, "Zähler nicht erreichbar: $it") }
    }

    /** Kommt TrikTrak nicht mehr an den Zähler (z. B. nach einem Update des Mudita), soll Jan das wissen. */
    private var gescheitert = false

    /** Beim Öffnen, wenn nichts läuft: [rat], höchstens einmal in der Stunde. */
    fun meldung(c: Context): String? {
        val jetzt = SystemClock.elapsedRealtime()
        if (zuletztGemeldet.let { it != null && jetzt - it < ABSTAND_MS }) return null
        val text = if (gescheitert) rat(MELDEN_AB, recht = false) else rat(gemerkt(c)?.ms ?: 0, recht(c))
        return text?.also { zuletztGemeldet = jetzt }
    }
}
