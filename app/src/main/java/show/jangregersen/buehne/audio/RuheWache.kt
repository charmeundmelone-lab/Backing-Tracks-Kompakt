package show.jangregersen.buehne.audio

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import java.io.File

/**
 * Wache für die Show-Ruhe (3.12., Jan: "Wecker und Systemtöne gehen nicht, auch nach Neustart").
 *
 * "Bitte nicht stören" gehört Android, nicht TrikTrak: Endet die App hart (Neustart, leerer Akku,
 * Installation, Absturz), bleibt die Ruhe an, auch über Neustarts. Bisher half nur, TrikTrak
 * einmal zu öffnen. Jetzt weckt Android die App in diesen Fällen von selbst:
 *  - nach jedem Neustart (sobald das Telefon entsperrt ist),
 *  - nach jeder Installation einer neuen Fassung,
 *  - alle 15 Minuten, solange die Ruhe an ist (fängt Abstürze und harte Enden ohne Neustart).
 *
 * Ein frischer Start der App reicht schon: Beim Start läuft keine Show, also ruft [VolleLautstaerke]
 * sofort [ShowRuhe.aus] auf, und die alte Einstellung kommt zurück. Läuft die App noch und hält die
 * Ruhe zu Recht (Show), plant die Wache nur die nächste Runde.
 *
 * Für Tests am Gerät: `files/test-wache` mit einer Sekundenzahl verkürzt die 15 Minuten.
 */
class RuheWache : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Log.i(TAG, "Wache: ${i.action}")
        // App.onCreate ist schon gelaufen; pruefen() stellt zurück, wenn nichts mehr läuft.
        VolleLautstaerke.pruefen()
        if (ShowRuhe.merkerDa(c)) planen(c) else absagen(c)
    }

    companion object {
        private const val TAG = "RuheWache"
        const val AKTION = "show.jangregersen.buehne.RUHE_WACHE"
        const val STANDARD_SEK = 15 * 60L

        /** Abstand der Wache in Sekunden; ein Testwert aus `files/test-wache` gilt nur zwischen 5 s und 1 h. */
        fun abstandSek(testWert: String?): Long =
            testWert?.trim()?.toLongOrNull()?.takeIf { it in 5..3600 } ?: STANDARD_SEK

        private fun absicht(c: Context): PendingIntent = PendingIntent.getBroadcast(
            c, 0, Intent(c, RuheWache::class.java).setAction(AKTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        /** Nächste Runde planen (ersetzt eine schon geplante). Weckt das Telefon auch im Tiefschlaf. */
        fun planen(c: Context) {
            val am = c.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val test = runCatching { File(c.filesDir, "test-wache").takeIf { it.exists() }?.readText() }.getOrNull()
            val wann = System.currentTimeMillis() + abstandSek(test) * 1000
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, wann, absicht(c)) }
                .onFailure { Log.e(TAG, "Wache ließ sich nicht planen", it) }
        }

        fun absagen(c: Context) {
            val am = c.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            runCatching { am.cancel(absicht(c)) }
        }
    }
}
