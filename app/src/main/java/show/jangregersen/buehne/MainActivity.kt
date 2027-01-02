package show.jangregersen.buehne

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import show.jangregersen.buehne.daten.Testdatei
import show.jangregersen.buehne.fuss.FussFunk
import show.jangregersen.buehne.fuss.tasteVonCode
import show.jangregersen.buehne.ui.HauptZustand
import show.jangregersen.buehne.ui.REITER_ARCHIV
import show.jangregersen.buehne.ui.Navi
import show.jangregersen.buehne.ui.Seite
import show.jangregersen.buehne.ui.Tasten
import show.jangregersen.buehne.ui.Wurzel
import show.jangregersen.buehne.ui.fussTritt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val navi = remember { Navi() }
            val z by App.buehne.zustand.collectAsState()
            val showAn by App.buehne.showLaeuft.collectAsState()
            // Am Gig-Tag (oder wenn gerade etwas läuft) gleich auf dem Hauptbildschirm öffnen, erstes Set bereit.
            // Seit 21.11. auch sonst, wenn ein Set gemerkt ist (Buehne merkt sich das letzte).
            // 18.12. (eine Hauptansicht): immer auf dem Hauptbildschirm. Ohne Set und ohne Song gleich im Archiv.
            LaunchedEffect(Unit) {
                App.buehne.gigHeute()
                val jetzt = App.buehne.zustand.value
                if (App.ablage.jetzt.set(jetzt.setId) == null && jetzt.songId == null) HauptZustand.zumArchiv()
                navi.zurSetliste()
            }
            // Post vom Laptop (Werkstatt "Zum Mudita senden"): alle 2 s nachsehen, aber nur, wenn die
            // App zu sehen ist, nichts spielt und Jan gerade nicht an einem Text oder Song arbeitet.
            LaunchedEffect(Unit) {
                while (true) {
                    val zz = App.buehne.zustand.value
                    val ruhig = navi.stapel.none {
                        it is Seite.Einmessen || it is Seite.Editor || it is Seite.TexteHolen || it is Seite.Pruefen ||
                            it is Seite.ProbeBuehne || it is Seite.Eingabe || it is Seite.Frage || it is Seite.Archiv || it is Seite.SetBearbeiten
                    }
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && !zz.spielt && zz.pause == null && ruhig)
                        {
                        var musik = false
                        val text = withContext(Dispatchers.IO) { App.ablage.eingangUebernehmen { musik = true } }
                        if (musik) App.buehne.musikNeuGelesen()
                        text?.let { App.buehne.hinweis(it) }
                    }
                    delay(2000)
                }
            }
            // Foto-Test der Lyrics (4.12.): Nur wenn `test-leise` liegt. `test-lesezeile` mit "songId ms"
            // öffnet die Probe-Bühne dieses Songs, hält sie an und zeigt die Lyrics zur Stelle ms;
            // "ende" schließt sie wieder. Für Jan nie aktiv.
            LaunchedEffect(Unit) {
                val datei = java.io.File(filesDir, "test-lesezeile")
                while (true) {
                    if (Testdatei.liegt(filesDir, "test-leise") && datei.exists()) {
                        val teile = runCatching { datei.readText() }.getOrDefault("").trim().split(Regex("\\s+"))
                        datei.delete()
                        val id = teile.getOrNull(0)?.toLongOrNull()
                        val ms = teile.getOrNull(1)?.toLongOrNull() ?: 0L
                        if (id == null) {
                            show.jangregersen.buehne.ui.Testblick.position.value = null
                            if (navi.oben is Seite.ProbeBuehne) navi.zurueck()
                        } else {
                            show.jangregersen.buehne.ui.Testblick.position.value = ms
                            if ((navi.oben as? Seite.ProbeBuehne)?.songId != id) {
                                if (navi.oben is Seite.ProbeBuehne) { navi.zurueck(); delay(500) }
                                navi.zu(Seite.ProbeBuehne(id))
                                delay(1200)
                                if (App.buehne.zustand.value.spielt) App.buehne.playPause()
                            }
                        }
                    }
                    delay(400)
                }
            }
            // 30.12.: Fußschalter. Zum Testen ohne Gerät (nur mit `test-leise`): `test-fuss` mit den
            // Bytes eines Bluetooth-MIDI-Pakets, z. B. "80 80 C0 00" für A.
            LaunchedEffect(Unit) { App.tritte.collect { fussTritt(navi, it) } }
            LaunchedEffect(Unit) {
                val datei = java.io.File(filesDir, "test-fuss")
                while (true) {
                    val leise = Testdatei.liegt(filesDir, "test-leise")
                    if (leise && datei.exists()) {
                        val bytes = runCatching { datei.readText().trim().split(Regex("\\s+")).map { it.toInt(16).toByte() }.toByteArray() }.getOrNull()
                        datei.delete()
                        bytes?.let { App.fussPaket(it) }
                    }
                    delay(if (leise) 100 else 5000)
                }
            }
            // 21.11. (Jan: in langen Pausen kam die Bildschirmsperre): wach, solange die Show läuft,
            // egal welche Seite offen ist. Ohne Set oder eine Stunde nach dem Letzten darf er schlafen (Akku).
            val bildschirmAn = showAn || z.spielt || z.pause != null
            LaunchedEffect(bildschirmAn) {
                if (bildschirmAn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            // Feste Schriftgröße: das Layout ist auf den Kompakt-Bildschirm abgestimmt.
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, 1f)) {
                Wurzel(navi) { finish() }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        tasteVonCode(event.keyCode)?.takeIf { FussFunk.istFussschalter(event.device?.name, false) }?.let {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) App.fussTaste(it, SystemClock.uptimeMillis() - event.eventTime)
            return true
        }
        val vor = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> true
            KeyEvent.KEYCODE_VOLUME_UP -> false
            else -> return super.dispatchKeyEvent(event)
        }
        val h = Tasten.handler ?: return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) h(vor)
        return true
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        App.buehne.beruehrt()
    }

    /** Fußschalter (30.12.): Android fragt einmal „Geräte in der Nähe finden“. Ohne Ja bleibt alles wie vorher. */
    private val bluetoothFrage = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { App.fussPruefen() }

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        if (savedInstanceState == null && FussFunk.RECHTE.isNotEmpty() && !App.fuss.darf()) bluetoothFrage.launch(FussFunk.RECHTE)
    }

    override fun onStart() {
        super.onStart()
        // Ein abgebrochener Test hat den Testmodus liegen lassen, und der Prozess lebt noch von damals: einmal frisch
        // anfangen, dann gelten wieder Jans Daten ([Testdatei], 1.1.2027).
        if (App.ablage.testmodus && !Testdatei.liegt(filesDir, "testmodus") && !App.buehne.zustand.value.spielt) {
            packageManager.getLaunchIntentForPackage(packageName)?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) }
            Runtime.getRuntime().exit(0)
        }
        App.buehne.sichtbar = true
        App.fussPruefen()
        App.buehne.beruehrt()
        // Kommt sie nicht auf voll (Gehörschutz-Sperre), zeigt die Wurzel einen großen Hinweis mit
        // Knopf "Ton freigeben" (VolleLautstaerke.gedrosselt).
        show.jangregersen.buehne.audio.VolleLautstaerke.sichtbar(true)
        // Lange bevor sie kommt: um einen Neustart bitten (2.1.2027).
        App.buehne.problemMelden { show.jangregersen.buehne.audio.Hoerschutz.meldung(this) }
    }

    override fun onStop() {
        super.onStop()
        App.buehne.sichtbar = false
        App.fussPruefen()
        show.jangregersen.buehne.audio.VolleLautstaerke.sichtbar(false)
        App.ablage.sofortSichern()
    }
}
