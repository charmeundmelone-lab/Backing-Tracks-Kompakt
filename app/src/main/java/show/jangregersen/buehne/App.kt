package show.jangregersen.buehne

import android.app.Application
import kotlinx.coroutines.launch
import show.jangregersen.buehne.daten.Ablage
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
    }

    companion object {
        lateinit var ablage: Ablage; private set
        lateinit var buehne: Buehne; private set
    }
}
