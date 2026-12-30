package show.jangregersen.buehne

import android.app.Application
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import show.jangregersen.buehne.daten.Ablage
import show.jangregersen.buehne.fuss.Belegung
import show.jangregersen.buehne.fuss.FussFunk
import show.jangregersen.buehne.fuss.MidiLeser
import show.jangregersen.buehne.fuss.Taste
import show.jangregersen.buehne.fuss.Tastenwahl
import show.jangregersen.buehne.spiel.Buehne

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        show.jangregersen.buehne.audio.Mitschnitt.ordner = filesDir
        // Schriftstufe: vorerst über files/schrift.txt (0–3) zum Vergleichen der Varianten.
        runCatching { show.jangregersen.buehne.ui.Schriftbild.stufe = java.io.File(filesDir, "schrift.txt").readText().trim().toInt().coerceIn(0, 3) }
        ablage = Ablage(this)
        buehne = Buehne(this, ablage)
        // Volle Medienlautstärke, solange die App offen ist oder etwas läuft (Jans Wunsch, 13.11.).
        // Seit 21.11. auch, solange die Show läuft (Set-Pause mit gesperrtem Bildschirm). Seit 26.12. nicht
        // mehr, wenn Jan TrikTrak verlassen hat und nichts läuft.
        show.jangregersen.buehne.audio.VolleLautstaerke.einrichten(this,
            spielt = { buehne.zustand.value.let { it.spielt || it.pause != null } }, showLaeuft = { buehne.showLaeuft.value })
        kotlinx.coroutines.MainScope().launch { buehne.zustand.collect { show.jangregersen.buehne.audio.VolleLautstaerke.pruefen() } }
        kotlinx.coroutines.MainScope().launch { buehne.showLaeuft.collect { show.jangregersen.buehne.audio.VolleLautstaerke.pruefen() } }
        // 30.12.: Setliste und Spielstand für die Mitspieler-Anzeige im selben WLAN, ohne Knopf und ohne Einstellung.
        show.jangregersen.buehne.mitspieler.Sender(filesDir, buehne, ablage).starten()
        fussschalterEinrichten()
    }

    /**
     * 30.12.: Fußschalter (Chocolate Plus). Verbunden, solange TrikTrak zu sehen ist oder die Show läuft.
     * Gemeldet wird nur, wenn gerade kein Song läuft: Der Hinweis läge sonst über dem Text.
     */
    private fun fussschalterEinrichten() {
        belegung = Belegung(filesDir)
        fuss = FussFunk(this, filesDir) { fussPaket(it) }
        val haupt = kotlinx.coroutines.MainScope()
        haupt.launch { buehne.showLaeuft.collect { fussPruefen() } }
        haupt.launch {
            var gemeldet = false
            combine(fuss.stand, buehne.zustand.map { it.spielt }.distinctUntilChanged()) { s, spielt -> s to spielt }.collectLatest { (s, spielt) ->
                if (spielt) return@collectLatest
                val da = s == FussFunk.Stand.VERBUNDEN
                if (da == gemeldet) return@collectLatest
                if (!da) {
                    // Kurze Aussetzer (Neuverbinden dauert 1 bis 3 s) nicht melden; beim Verlassen der App auch nicht.
                    delay(5_000)
                    if (!buehne.sichtbar) { gemeldet = false; return@collectLatest }
                }
                gemeldet = da
                buehne.hinweis(if (da) "Fußschalter verbunden: ${Belegung.kurz(belegung.stand.value)}" else "Fußschalter ist weg. Ist er eingeschaltet?")
            }
        }
    }

    companion object {
        lateinit var fuss: FussFunk; private set
        lateinit var belegung: Belegung; private set
        /** Tritte in der Reihenfolge, wie sie kommen. Ohne Zuhörer verfallen sie, statt später nachzuwirken. */
        val tritte = MutableSharedFlow<Taste>(extraBufferCapacity = 8)
        private val leser = MidiLeser()
        private val wahl = Tastenwahl()

        fun fussPaket(p: ByteArray) {
            for (m in leser.lesen(p)) {
                val t = wahl.taste(m, SystemClock.elapsedRealtime())
                Log.i("Fussschalter", "$m -> ${t ?: "-"}")
                if (t != null) tritte.tryEmit(t)
            }
        }

        /** Ein Tritt als Tastendruck. [alterMs] = so lange war er in Android schon unterwegs. */
        fun fussTaste(t: Taste, alterMs: Long) {
            val zaehlt = wahl.frei(t, SystemClock.elapsedRealtime())
            Log.i("Fussschalter", "Taste $t, $alterMs ms${if (zaehlt) "" else ", doppelt"}")
            if (zaehlt) tritte.tryEmit(t)
        }

        fun fussPruefen() = fuss.wollen(buehne.sichtbar || buehne.showLaeuft.value)

        lateinit var ablage: Ablage; private set
        lateinit var buehne: Buehne; private set
    }
}
