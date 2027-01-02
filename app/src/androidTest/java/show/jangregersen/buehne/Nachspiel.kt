package show.jangregersen.buehne

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.DocumentsContract
import show.jangregersen.buehne.daten.Eintrag
import show.jangregersen.buehne.daten.Gig
import show.jangregersen.buehne.daten.SetListe
import show.jangregersen.buehne.daten.ersterOffener
import show.jangregersen.buehne.daten.hat
import show.jangregersen.buehne.spiel.folge
import show.jangregersen.buehne.ui.HauptZustand
import java.io.File
import java.time.LocalDateTime
import kotlin.random.Random

/**
 * Spielt auf dem stummen Emulator ganze Abende nach (1.1.2027, nach dem Silvester-Gig): echte App, echte
 * Ton-Maschine, nur die Finger kommen von hier. Ohne Zusatz-Bibliothek, deshalb eine eigene Instrumentation.
 *
 *   ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest, beide APKs auf den Emulator, dann
 *   adb shell am instrument -w -e was ablaeufe show.jangregersen.buehne.test/show.jangregersen.buehne.Nachspiel
 *
 * was = ablaeufe (jeder Ablauf einmal, mit -e nur "Gig" nur die, in deren Namen das steht), sturm (zufällige Finger, -e saat 7 -e dauer 60) oder gig (Abend aus
 * files/nachspiel.txt: erste Zeile der Gig, dann „Set|Song-Nummer|gespielte Sekunden|1 = bis zum Ende“). Dazu
 * ordner: Musikordner freigeben, damit sich „Abgleichen“ der Werkstatt gegen den Emulator prüfen lässt.
 *
 * Läuft nie auf einem echten Gerät: Es baut den Bestand um.
 */
class Nachspiel : Instrumentation() {
    private var was = "ablaeufe"
    private var saat = 1
    private var dauerSek = 60
    private var nur = ""
    private val zeilen = mutableListOf<String>()
    private var fehler = 0

    private val b get() = App.buehne
    private val z get() = b.zustand.value
    private val stand get() = App.ablage.jetzt
    private val ton get() = b.engineZumAnhoeren

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        arguments?.getString("was")?.let { was = it }
        arguments?.getString("saat")?.toIntOrNull()?.let { saat = it }
        arguments?.getString("dauer")?.toIntOrNull()?.let { dauerSek = it }
        nur = arguments?.getString("nur").orEmpty()
        start()
    }

    override fun onStart() {
        if (Build.HARDWARE !in setOf("ranchu", "goldfish")) { ende("Nur auf dem Emulator. Hier wurde nichts angefasst."); return }
        // Die Oberfläche läuft mit: Sie muss jeden Zustand zeichnen können.
        val fenster = addMonitor(MainActivity::class.java.name, null, false)
        targetContext.packageManager.getLaunchIntentForPackage(targetContext.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { targetContext.startActivity(it) }
        SystemClock.sleep(2500)
        val t0 = SystemClock.elapsedRealtime()
        try {
            when (was) { "gig" -> gig(); "sturm" -> sturm(); "ordner" -> ordner(fenster.lastActivity); else -> ablaeufe() }
        } catch (e: Throwable) { fehler++; zeilen += "  FEHLER Abbruch: $e" + e.stackTrace.take(4).joinToString("") { "\n         $it" } }
        ende("${zeilen.joinToString("\n")}\n$was: $fehler Fehler in ${(SystemClock.elapsedRealtime() - t0) / 1000} s")
    }

    /**
     * Gibt TrikTrak den Musikordner frei, für den Test von „Abgleichen“ gegen den Emulator. Der Knopf dafür („Songs holen“)
     * fiel am 18.12. mit dem neuen Archiv weg. Den Android-Dialog („Use this folder“, „Allow“) tippt das Skript von außen an.
     */
    private fun ordner(seite: Activity?) {
        val haus = "content://com.android.externalstorage.documents"; val pfad = "primary%3AMusic%2FBacking%20Tracks%2FNothingphone"
        val baum = Uri.parse("$haus/tree/$pfad")
        seite ?: error("TrikTrak ging nicht auf")
        runOnMainSync {
            @Suppress("DEPRECATION")
            seite.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .putExtra(DocumentsContract.EXTRA_INITIAL_URI, Uri.parse("$haus/document/$pfad"))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION), 4711)
        }
        val bis = SystemClock.elapsedRealtime() + dauerSek * 1000L
        while (SystemClock.elapsedRealtime() < bis) {
            SystemClock.sleep(500)
            if (runCatching { targetContext.contentResolver.takePersistableUriPermission(baum, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isSuccess) {
                zeilen += "  ok     Musikordner freigegeben"; return
            }
        }
        error("Der Musikordner wurde nicht freigegeben")
    }

    private fun ende(text: String) = finish(if (fehler == 0) Activity.RESULT_OK else Activity.RESULT_CANCELED, Bundle().apply { putString(REPORT_KEY_STREAMRESULT, "\n$text\n") })

    // ── Werkzeug ─────────────────────────────────────────────────────────────

    /** Die längste Zeit, die ein Griff auf sich warten ließ: So lange stand die Oberfläche. */
    private var laengsteMs = 0L
    /** Bei welchem Griff und wann das war. */
    private var laengsteBei = ""
    private var zuletzt = "Anfang"
    private val beginn = SystemClock.elapsedRealtime()
    private fun <T> haupt(tun: () -> T): T {
        var r: Result<T>? = null
        val t = SystemClock.elapsedRealtime()
        runOnMainSync { r = runCatching(tun) }
        val dauer = SystemClock.elapsedRealtime() - t
        if (dauer > laengsteMs) { laengsteMs = dauer; laengsteBei = "$zuletzt, Sekunde ${(t - beginn) / 1000}" }
        return r!!.getOrThrow()
    }

    private fun warten(ms: Long, bis: () -> Boolean): Boolean {
        val ende = SystemClock.elapsedRealtime() + ms
        while (true) {
            if (haupt(bis)) return true
            if (SystemClock.elapsedRealtime() > ende) return false
            SystemClock.sleep(25)
        }
    }

    private fun pruefe(ok: Boolean, text: String): Boolean {
        if (!ok) { fehler++; zeilen += "  FEHLER $text   [${haupt(::lage)}]" } else zeilen += "  ok     $text"
        return ok
    }

    private fun name(id: Long?) = stand.song(id)?.titel?.take(18) ?: "-"
    private fun lage() = "spielt=${z.spielt} song=${name(z.songId)} danach=${name(danach())} gewählt=${z.gewaehlt} pause=${z.pause?.restSek} ton=${name(ton.geladeneSongId)}/${ton.spielt}/${ton.positionMs} fehler=${z.fehler}"
    private fun danach(): Long? = folge(stand, z).song?.id
    private fun laeuft(id: Long) = z.spielt && z.songId == id && ton.geladeneSongId == id && ton.spielt
    private fun gestartet(id: Long, ms: Long = 5000) = warten(ms) { laeuft(id) && ton.positionMs > 30 }
    private fun bisStelle(sek: Int) = haupt { b.springen(sek * 1000L - ton.positionMs) }
    /** Kurz vor den Schluss springen, der Song geht dann von selbst zu Ende. */
    private fun zumEnde() { haupt { b.springen(ton.dauerMs - ton.positionMs - 250) } }
    private fun haken(set: Long, id: Long) = stand.set(set)?.eintraege?.firstOrNull { it.songId == id }?.gespielt
    private fun liste(set: Long) = stand.set(set)?.eintraege?.map { it.songId }.orEmpty()

    /** Das Protokoll um [min] Minuten zurückdatieren, als wäre so lange nichts gelaufen, und TrikTrak sofort nachsehen lassen. */
    private fun ruhe(min: Long) {
        val f = File(targetContext.filesDir, "protokoll.txt")
        f.writeText(f.readLines().joinToString("\n", postfix = "\n") { l ->
            val um = runCatching { LocalDateTime.parse(l.substringBefore(" | ").replace(' ', 'T')) }.getOrNull()
            if (um == null) l else um.minusMinutes(min).toString().replace('T', ' ') + " | " + l.substringAfter(" | ")
        })
        b.javaClass.getDeclaredField("letzteTagPruefung").apply { isAccessible = true }.setLong(b, 0L)
        SystemClock.sleep(1400)
    }

    /** Ein frischer Gig mit eigenen Nummern, damit nichts vom vorigen Ablauf nachwirkt. */
    private class Probe(val s1: Long, val s2: Long, val set1: List<Long>, val set2: List<Long>, val archiv: List<Long>)

    private fun neu(pause: Int = 10): Probe = haupt {
        if (z.pause != null) b.stopp()
        b.stopp()
        val ids = stand.songs.filter { it.dauerMs > 120_000 }.map { it.id }.take(12)
        val n = stand.naechsteId
        val p = Probe(n + 1, n + 2, ids.subList(0, 5), ids.subList(5, 8), ids.subList(8, 12))
        // Ersetzt alle Gigs: Das darf nur `loeschen` (mit `aendern` blieben die alten stehen).
        App.ablage.loeschen { st ->
            st.copy(
                songs = st.songs.map { it.copy(pauseSek = pause, ansageVorher = "", ansageNachher = "") },
                gigs = listOf(Gig(n, "Probe $n", sets = listOf(SetListe(p.s1, "Set 1", p.set1.map { Eintrag(it) }), SetListe(p.s2, "Set 2", p.set2.map { Eintrag(it) })))),
                naechsteId = n + 3
            )
        }
        b.fehlerWeg(); b.setWaehlen(p.s1)
        p
    }

    private fun ablauf(name: String, tun: (Probe) -> Unit) {
        if (nur !in name) return
        zeilen += name; zuletzt = name
        val p = neu()
        if (pruefe(haupt { z.songId == p.set1[0] && !z.spielt && z.setId == p.s1 }, "erster Song liegt bereit")) tun(p)
    }

    /** Play drücken und den ersten Song bis [sek] laufen lassen. */
    private fun los(p: Probe, sek: Int) { haupt { b.playPause() }; pruefe(gestartet(p.set1[0]), "Play startet ihn"); bisStelle(sek) }

    // ── Jeder Ablauf einmal ──────────────────────────────────────────────────

    private fun ablaeufe() {
        ablauf("Automatik") { p ->
            val (a, b1, c) = p.set1
            los(p, 60); zumEnde()
            pruefe(warten(3000) { z.pause != null && z.songId == b1 }, "nach dem Song läuft die Pause, der zweite wartet")
            pruefe(haupt { haken(p.s1, a) } == true, "der erste hat seinen Haken")
            haupt { b.pauseUeberspringen() }
            pruefe(gestartet(b1), "der zweite spielt")
            pruefe(haupt(::danach) == c, "danach kommt der dritte")
        }
        ablauf("Pause zählt herunter und startet selbst") { p ->
            los(p, 60); zumEnde()
            warten(3000) { z.pause != null }
            haupt { b.pauseHalten(true) }
            val steht = haupt { z.pause?.restSek }; SystemClock.sleep(2200)
            pruefe(haupt { z.pause?.restSek } == steht, "Archiv offen: der Countdown steht")
            haupt { b.pauseHalten(false) }
            pruefe(gestartet(p.set1[1], 12_000), "Archiv zu: er zählt weiter, der zweite startet von selbst")
        }
        ablauf("Dazu beim Spielen") { p ->
            val (x, y) = p.archiv
            los(p, 60)
            haupt { b.insSet(p.s1, x) }
            pruefe(haupt { danach() == x && liste(p.s1).take(3) == listOf(p.set1[0], x, p.set1[1]) }, "er steht gleich hinter dem laufenden und kommt als Nächster")
            haupt { b.insSet(p.s1, y) }
            pruefe(haupt { danach() == x && liste(p.s1).take(4) == listOf(p.set1[0], x, y, p.set1[1]) }, "ein zweiter stellt sich dahinter")
            zumEnde(); warten(3000) { z.pause != null }; haupt { b.pauseUeberspringen() }
            pruefe(gestartet(x), "der dazugeholte spielt")
            bisStelle(80); zumEnde(); warten(3000) { z.pause != null }
            pruefe(haupt { z.songId == y && haken(p.s1, x) == true }, "danach ist der zweite dran")
        }
        ablauf("Raus: der nächste") { p ->
            los(p, 60)
            haupt { b.ausSetNehmen(p.s1, p.set1[1]) }
            pruefe(haupt { danach() == p.set1[2] && !stand.set(p.s1)!!.hat(p.set1[1]) }, "der übernächste rückt nach")
            zumEnde(); warten(3000) { z.pause != null }; haupt { b.pauseUeberspringen() }
            pruefe(gestartet(p.set1[2]), "und der spielt auch")
        }
        ablauf("Raus: der laufende (Landslide)") { p ->
            los(p, 30)
            haupt { b.ausSetNehmen(p.s1, p.set1[0]) }
            val vorher = haupt { ton.positionMs }; SystemClock.sleep(600)
            pruefe(haupt { laeuft(p.set1[0]) && ton.positionMs > vorher + 300 }, "er spielt ungestört weiter")
            zumEnde(); warten(3000) { z.pause != null }
            pruefe(haupt { z.songId == p.set1[1] && !stand.set(p.s1)!!.hat(p.set1[0]) }, "danach kommt der nächste, er ist weg")
            haupt { b.pauseUeberspringen() }; gestartet(p.set1[1]); bisStelle(60); zumEnde(); warten(3000) { z.pause != null }
            pruefe(haupt { z.songId } == p.set1[2], "er kommt auch später nicht wieder")
        }
        ablauf("Raus und zurück") { p ->
            los(p, 30)
            haupt { b.ausSetNehmen(p.s1, p.set1[2]); b.ausSetNehmen(p.s1, p.set1[1]) }
            pruefe(haupt(::danach) == p.set1[3], "zwei heraus")
            haupt { b.insSet(p.s1, p.set1[1]); b.insSet(p.s1, p.set1[2]) }
            pruefe(haupt { liste(p.s1) } == p.set1 && haupt(::danach) == p.set1[1], "zurückgeholt steht alles wie vorher")
        }
        ablauf("Abbrechen und anderen nehmen") { p ->
            los(p, 26)
            haupt { b.vorziehen(p.s1, p.set1[3]) }
            pruefe(haupt { z.gewaehlt && danach() == p.set1[3] && laeuft(p.set1[0]) }, "angetippt: kommt als Nächster, der alte läuft weiter")
            val t = SystemClock.elapsedRealtime(); haupt { b.jetzt() }
            pruefe(gestartet(p.set1[3]), "Jetzt: er spielt nach ${SystemClock.elapsedRealtime() - t} ms")
            pruefe(haupt { haken(p.s1, p.set1[0]) == true && danach() == p.set1[1] }, "der abgebrochene ist erledigt und kommt nicht wieder")
        }
        ablauf("Derselbe erste Song in zwei Gigs (Probe, dann Auftritt)") { p ->
            val n = haupt { stand.naechsteId }
            haupt {
                App.ablage.aendern { st ->
                    st.copy(gigs = st.gigs + Gig(n, "Abend $n", sets = listOf(SetListe(n + 1, "Set 1", p.set1.map { Eintrag(it) }))), naechsteId = n + 2)
                }
            }
            los(p, 40); haupt { b.stopp() }
            pruefe(warten(4000) { !z.spielt && ton.positionMs == 0L }, "geprobt und gestoppt")
            haupt { b.setWaehlen(n + 1) }
            pruefe(haupt { z.setId == n + 1 && z.songId == p.set1[0] && haken(n + 1, p.set1[0]) == false }, "im neuen Gig liegt er offen bereit")
            pruefe(haupt { haken(p.s1, p.set1[0]) } == true, "in der Probe war er dran")
            haupt { b.playPause() }; gestartet(p.set1[0]); bisStelle(30)
            haupt { b.vorziehen(n + 1, p.set1[2]); b.jetzt() }
            pruefe(gestartet(p.set1[2]), "im neuen Gig abgebrochen, der andere spielt")
            pruefe(haupt { haken(n + 1, p.set1[0]) == true && danach() == p.set1[1] }, "der Haken steht im neuen Gig")
        }
        ablauf("In einem Gig heraus, im anderen dran") { p ->
            val n = haupt { stand.naechsteId }
            haupt {
                App.ablage.aendern { st ->
                    st.copy(gigs = st.gigs + Gig(n, "Abend $n", sets = listOf(SetListe(n + 1, "Set 1", p.set1.map { Eintrag(it) }))), naechsteId = n + 2)
                }
                b.ausSetNehmen(p.s1, p.set1[0]); b.ausSetNehmen(p.s1, p.set1[1])
            }
            pruefe(haupt { z.songId == p.set1[2] && z.istRaus(p.set1[0]) }, "im ersten Gig rückt der dritte nach")
            haupt { b.setWaehlen(n + 1) }
            pruefe(haupt { z.songId == p.set1[0] && !z.istRaus(p.set1[0]) && danach() == p.set1[1] && !z.istRaus(p.set1[1]) }, "im zweiten Gig liegen beide ganz normal da")
            haupt { b.stoppTipp() }
            pruefe(haupt { z.songId } == p.set1[0], "Stopp lässt ihn bereit liegen")
            haupt { b.setWaehlen(p.s1) }
            pruefe(haupt { liste(p.s1) } == p.set1.drop(2) && haupt { z.songId } == p.set1[2], "im ersten Gig bleiben sie heraus")
        }
        ablauf("Antippen und im selben Moment Jetzt, zehnmal") { p ->
            los(p, 20)
            val reihe = p.set1.drop(1) + p.set2 + p.archiv
            var gut = 0
            reihe.take(10).forEachIndexed { i, id ->
                val set = if (id in p.set2) p.s2 else p.s1
                haupt { b.vorziehen(set, id); if (i % 2 == 0) b.jetzt() }
                if (i % 2 == 1) { SystemClock.sleep(i * 7L); haupt { b.jetzt() } }
                if (gestartet(id)) gut++ else zeilen += "         ${i + 1}. ${name(id)} startet nicht   [${haupt(::lage)}]"
                SystemClock.sleep(50)
            }
            pruefe(gut == 10, "$gut von 10 starten")
        }
        ablauf("Fehlstart") { p ->
            los(p, 5)
            haupt { b.vorziehen(p.s1, p.set1[3]); b.jetzt() }
            pruefe(gestartet(p.set1[3]), "der andere spielt")
            pruefe(haupt { haken(p.s1, p.set1[0]) == false && danach() == p.set1[0] }, "nach 5 s war es ein Fehlstart, er bleibt offen")
        }
        ablauf("Anderen wählen, Stopp, Play") { p ->
            los(p, 40)
            haupt { b.vorziehen(p.s1, p.set1[2]); b.stoppTipp() }
            pruefe(warten(3000) { z.songId == p.set1[2] && !z.spielt }, "der gewählte liegt bereit")
            SystemClock.sleep(1500)
            pruefe(haupt { !z.spielt && !ton.spielt }, "nichts startet von selbst")
            haupt { b.playPause() }
            pruefe(gestartet(p.set1[2]), "Play startet den gewählten, nicht den alten")
        }
        ablauf("Stopp allein") { p ->
            los(p, 40)
            haupt { b.stoppTipp() }; SystemClock.sleep(2600)
            pruefe(haupt { z.songId == p.set1[0] && !z.spielt && !ton.spielt && ton.positionMs == 0L && z.pause == null }, "er steht am Anfang, nichts startet")
            haupt { b.playPause() }
            pruefe(gestartet(p.set1[0]) && haupt { ton.positionMs } < 1500, "Play spielt ihn von vorn")
        }
        ablauf("Stopp in der Pause") { p ->
            los(p, 40); zumEnde(); warten(3000) { z.pause != null }
            haupt { b.stoppTipp() }; SystemClock.sleep(1200)
            pruefe(haupt { z.pause == null && !z.spielt && z.songId == p.set1[1] }, "der nächste liegt bereit, nichts zählt mehr")
        }
        ablauf("In der Pause anderen wählen") { p ->
            los(p, 40); zumEnde(); warten(3000) { z.pause != null }
            haupt { b.vorziehen(p.s1, p.set1[3]) }; SystemClock.sleep(400)
            pruefe(haupt { z.songId == p.set1[3] && (z.pause?.restSek ?: 0) >= 9 }, "er wartet jetzt, mit Zeit zum Umgreifen")
            haupt { b.jetzt() }
            pruefe(gestartet(p.set1[3]) && haupt(::danach) == p.set1[1], "Jetzt startet ihn, danach geht es oben weiter")
        }
        // 1.1.2027 (Jan: „Diese große Karte ist ja eigentlich nur dazu gedacht“): bis Fassung 37 kam sie auch beim Wählen.
        ablauf("Große Tafel nur nach einem Songende") { p ->
            fun tafel() = haupt { HauptZustand.tafelGilt(mitSet = true, z) }
            haupt { b.vorziehen(p.s1, p.set1[1]); b.vorziehen(p.s1, p.set1[0]) }
            pruefe(!tafel(), "selbst gewählt: die Liste bleibt")
            los(p, 60); zumEnde()
            pruefe(warten(3000) { z.pause != null } && tafel(), "Song zu Ende, in der Pause steht sie da")
            haupt { HauptZustand.zurListe() }
            pruefe(!tafel(), "„Liste“ oder Zurück-Taste: sie ist zu")
            haupt { b.vorziehen(p.s1, p.set1[3]) }
            pruefe(!tafel(), "danach einen anderen gewählt: sie bleibt zu")
            haupt { b.jetzt() }; gestartet(p.set1[3]); bisStelle(60); zumEnde()
            pruefe(warten(3000) { z.pause != null } && tafel(), "nach dem nächsten Songende kommt sie wieder")
            haupt { b.ausSetNehmen(p.s1, p.set1[1]) }
            pruefe(tafel() && haupt { z.songId } == p.set1[2], "auf ihr herausgenommen: sie zeigt den nächsten")
            haupt { b.jetzt() }; gestartet(p.set1[2]); bisStelle(40)
            haupt { b.vorziehen(p.s1, p.set1[4]); b.stoppTipp() }
            pruefe(warten(3000) { z.songId == p.set1[4] && !z.spielt && !z.klingtAus } && !tafel(), "selbst gewählt und gestoppt: die Liste bleibt")
        }
        ablauf("In der Pause herausnehmen") { p ->
            los(p, 40); zumEnde(); warten(3000) { z.pause != null }
            haupt { b.ausSetNehmen(p.s1, p.set1[1]) }; SystemClock.sleep(400)
            pruefe(haupt { z.songId == p.set1[2] && z.pause != null }, "der nächste rückt nach, die Pause läuft")
            haupt { b.insSet(p.s1, p.set1[1]) }
            pruefe(haupt { z.songId == p.set1[1] && z.pause != null }, "zurückgeholt wartet wieder der erste")
        }
        ablauf("Archiv: Fehltipp und gespielter Gast") { p ->
            val (x, y) = p.archiv
            los(p, 40)
            haupt { b.vorziehen(p.s1, x); b.vorziehen(p.s1, y); b.jetzt() }
            pruefe(gestartet(y), "der Archiv-Song spielt")
            pruefe(haupt { !stand.set(p.s1)!!.hat(x) && !stand.set(p.s1)!!.hat(y) }, "noch steht keiner im Set")
            bisStelle(60); zumEnde(); warten(3000) { z.pause != null }
            pruefe(haupt { haken(p.s1, y) == true && !stand.set(p.s1)!!.hat(x) && z.songId == p.set1[1] }, "gespielt steht er im Set, der Fehltipp nicht")
        }
        ablauf("Zweimal Jetzt, Jetzt ohne Wahl") { p ->
            los(p, 40)
            haupt { b.jetzt() }; SystemClock.sleep(1900)
            pruefe(haupt { laeuft(p.set1[0]) }, "ohne Wahl passiert nichts")
            haupt { b.vorziehen(p.s1, p.set1[2]); b.jetzt(); b.jetzt() }; SystemClock.sleep(200); haupt { b.jetzt() }
            pruefe(gestartet(p.set1[2]), "der gewählte spielt"); SystemClock.sleep(1800)
            pruefe(haupt { laeuft(p.set1[2]) }, "und bleibt dran")
        }
        ablauf("Play, während Jetzt ausblendet") { p ->
            los(p, 40)
            haupt { b.vorziehen(p.s1, p.set1[2]); b.jetzt() }; warten(1000) { ton.blendetAus }
            haupt { b.playPause() }
            pruefe(gestartet(p.set1[2]), "der gewählte startet sofort"); SystemClock.sleep(1800)
            pruefe(haupt { laeuft(p.set1[2]) }, "und läuft weiter")
        }
        ablauf("Anderes Set, während ein Song läuft") { p ->
            los(p, 40)
            haupt { b.setWaehlen(p.s2) }
            pruefe(haupt { laeuft(p.set1[0]) && danach() == p.set2[0] && z.gewaehlt }, "er läuft weiter, danach kommt Set 2")
            haupt { b.jetzt() }
            pruefe(gestartet(p.set2[0]) && haupt { z.setId } == p.s2, "Jetzt startet Set 2")
        }
        ablauf("Set zu Ende") { p ->
            haupt { b.vorziehen(p.s1, p.set1[4]); b.playPause() }; gestartet(p.set1[4])
            haupt { p.set1.take(4).forEach { b.ausSetNehmen(p.s1, it) } }
            pruefe(haupt { folge(stand, z).let { it.song?.id == p.set2[0] && it.folgeSet?.id == p.s2 } }, "schon im letzten Song steht da, was Set 2 eröffnet")
            bisStelle(60); zumEnde()
            pruefe(warten(3000) { z.setId == p.s2 && z.songId == p.set2[0] && !z.spielt && z.setDurch != null }, "Set 2 liegt bereit und wartet auf Jan")
            SystemClock.sleep(800); pruefe(haupt { !z.spielt && z.pause == null }, "nichts startet von selbst")
        }
        ablauf("Musikdatei fehlt") { p ->
            haupt { App.ablage.aendern { st -> st.copy(songs = st.songs.map { if (it.id == p.set1[3]) it.copy(pfad = it.pfad + ".weg") else it }) } }
            los(p, 40)
            haupt { b.vorziehen(p.s1, p.set1[3]); b.jetzt() }; SystemClock.sleep(900)
            pruefe(haupt { laeuft(p.set1[0]) && z.fehler != null }, "Jetzt auf einen Song ohne Datei: der alte läuft weiter, mit Meldung")
            haupt { App.ablage.aendern { st -> st.copy(songs = st.songs.map { if (it.id == p.set1[3]) it.copy(pfad = it.pfad.removeSuffix(".weg")) else it }) } }
        }
        // ── Prüfbericht vom 1.1.2027 ──
        ablauf("Soundcheck mit Stopp, eine Stunde Ruhe") { p ->
            los(p, 40); haupt { b.vorziehen(p.s1, p.set1[3]); b.jetzt() }; gestartet(p.set1[3]); bisStelle(30)
            haupt { b.stoppTipp() }; SystemClock.sleep(2600); ruhe(30)
            pruefe(haupt { z.songId == p.set1[3] && haken(p.s1, p.set1[0]) == true }, "nach einer halben Stunde bleibt alles, wie Jan es ließ")
            ruhe(31)
            pruefe(haupt { z.songId == p.set1[0] && !z.spielt && p.set1.none { haken(p.s1, it) == true } }, "danach liegt der erste bereit, alle sind offen")
            haupt { b.vorziehen(p.s1, p.set1[1]); b.playPause() }; gestartet(p.set1[1])
            pruefe(haupt { haken(p.s1, p.set1[3]) == false && danach() == p.set1[0] }, "abends fehlt der zuletzt geprobte nicht")
        }
        ablauf("Soundcheck mit Pause, eine Stunde Ruhe") { p ->
            los(p, 40); haupt { b.vorziehen(p.s1, p.set1[3]); b.jetzt() }; gestartet(p.set1[3]); bisStelle(30)
            haupt { b.playPause() }; SystemClock.sleep(300); ruhe(61)
            pruefe(haupt { z.songId == p.set1[0] && !b.angespielt() && p.set1.none { haken(p.s1, it) == true } }, "der erste liegt bereit, alle sind offen")
        }
        ablauf("Play im selben Moment wie der Start") { p ->
            los(p, 60); zumEnde(); warten(3000) { z.pause != null }
            haupt { b.playTipp() }; SystemClock.sleep(150)
            pruefe(haupt { z.pause != null && !z.spielt }, "Tipp genau am Songende: Die Pause bleibt")
            pruefe(warten(12_000) { laeuft(p.set1[1]) }, "der nächste startet von selbst")
            haupt { b.playTipp() }; SystemClock.sleep(150)
            pruefe(haupt { laeuft(p.set1[1]) }, "Tipp genau beim Start: Er läuft weiter")
            SystemClock.sleep(700); haupt { b.playTipp() }; SystemClock.sleep(150)
            pruefe(haupt { !z.spielt && z.songId == p.set1[1] && b.angespielt() }, "später hält derselbe Knopf ihn an")
            haupt { b.playTipp(); b.playTipp() }; SystemClock.sleep(150)
            pruefe(haupt { laeuft(p.set1[1]) }, "Doppeltipp auf Play startet ihn")
        }
        ablauf("Der nächste hat keine Musikdatei") { p ->
            fun pfad(um: (String) -> String) = haupt { App.ablage.aendern { st -> st.copy(songs = st.songs.map { if (it.id == p.set1[1]) it.copy(pfad = um(it.pfad)) else it }) }; b.musikNeuGelesen() }
            pfad { "$it.weg" }
            los(p, 40); zumEnde(); warten(3000) { z.pause != null }
            pruefe(haupt { z.songId == p.set1[2] && z.fehler != null }, "der übernächste wartet, mit Meldung")
            haupt { b.pauseUeberspringen() }
            pruefe(gestartet(p.set1[2]), "und spielt"); bisStelle(60); zumEnde(); warten(3000) { z.pause != null }
            pruefe(haupt { z.songId } == p.set1[3], "auch danach geht es weiter")
            haupt { b.stopp() }; pfad { it.removeSuffix(".weg") }
        }
        ablauf("Kaputte Ansage") { p ->
            val f = File(targetContext.filesDir, "kaputt.m4a").apply { writeText("keine Musik") }
            haupt { App.ablage.aendern { st -> st.copy(songs = st.songs.map { if (it.id == p.set1[1]) it.copy(ansageVorher = f.path) else it }) } }
            los(p, 40); zumEnde(); warten(3000) { z.pause != null }; SystemClock.sleep(500)
            pruefe(haupt { (z.pause?.restSek ?: 0) >= 8 && z.fehler != null }, "die Pause bleibt, mit Meldung")
            f.delete()
        }
        ablauf("Erst Song, dann Set 2, dann doch wieder der Song") { p ->
            los(p, 40)
            haupt { b.vorziehen(p.s1, p.set1[3]); b.setWaehlen(p.s2) }; SystemClock.sleep(1700)
            haupt { b.vorziehen(p.s1, p.set1[3]) }
            pruefe(haupt { danach() == p.set1[3] && z.setDanach == null }, "der letzte Tipp gilt")
        }
        ablauf("Angehalten und anderen antippen") { p ->
            los(p, 40); haupt { b.playPause(); b.vorziehen(p.s1, p.set1[2]) }
            pruefe(haupt { z.songId == p.set1[2] && !z.spielt && !b.angespielt() && haken(p.s1, p.set1[0]) == true }, "der angetippte liegt bereit, der alte war dran")
            haupt { b.playPause() }
            pruefe(gestartet(p.set1[2]), "Play startet ihn, nicht den alten")
        }
        ablauf("Angehalten und herausnehmen") { p ->
            los(p, 40); haupt { b.playPause(); b.ausSetNehmen(p.s1, p.set1[0]) }
            pruefe(haupt { z.songId == p.set1[1] && !b.angespielt() }, "der nächste liegt bereit")
            haupt { b.playPause() }
            pruefe(gestartet(p.set1[1]), "Play startet ihn")
        }
        ablauf("Stopp und gleich herausnehmen") { p ->
            los(p, 40); haupt { b.stoppTipp() }; SystemClock.sleep(200); haupt { b.ausSetNehmen(p.s1, p.set1[0]) }
            pruefe(warten(4000) { z.songId == p.set1[1] && !z.spielt && !ton.blendetAus }, "ausgeklungen liegt der nächste bereit")
            haupt { b.playPause() }
            pruefe(gestartet(p.set1[1]), "Play startet ihn, nicht den herausgenommenen")
        }
        ablauf("Stopp, herausnehmen, doch behalten") { p ->
            los(p, 40); haupt { b.stoppTipp() }; SystemClock.sleep(200)
            haupt { b.ausSetNehmen(p.s1, p.set1[0]); b.insSet(p.s1, p.set1[0]) }; SystemClock.sleep(3200)
            pruefe(haupt { z.songId == p.set1[0] && !z.spielt && ton.positionMs == 0L && liste(p.s1) == p.set1 }, "er liegt wieder am Anfang bereit")
        }
        ablauf("Frei spielen") { p ->
            val (x, y) = p.archiv
            haupt { b.ohneSet(); b.frei(x); b.playPause() }
            pruefe(gestartet(x) && haupt { z.frei }, "frei aus dem Archiv")
            bisStelle(40); haupt { b.frei(y); b.jetzt() }
            pruefe(gestartet(y), "Jetzt wechselt auch hier")
            zumEnde(); pruefe(warten(3000) { !z.spielt && z.songId == null }, "danach wartet TrikTrak auf die nächste Wahl")
        }
        ablauf("Mitten im Set frei spielen und zurück") { p ->
            val x = p.archiv[0]
            los(p, 40); haupt { b.ohneSet() }
            pruefe(haupt { laeuft(p.set1[0]) && danach() == null }, "der Song läuft weiter, danach ist frei")
            haupt { b.frei(x); b.jetzt() }; pruefe(gestartet(x) && haupt { z.frei }, "Archiv-Song läuft ohne Set")
            bisStelle(40); haupt { b.setWaehlen(p.s1) }
            pruefe(haupt { laeuft(x) && danach() == p.set1[1] }, "Set 1 gewählt: danach kommt der erste offene Song")
            zumEnde(); pruefe(warten(4000) { !z.spielt && z.setId == p.s1 && z.songId == p.set1[1] }, "er liegt bereit, und das Set ist, wie es war")
            pruefe(haupt { liste(p.s1) == p.set1 }, "der freie Song steht nicht im Set")
            haupt { b.playPause() }; pruefe(gestartet(p.set1[1]), "Play spielt dort weiter")
        }
        zeilen += "Längster Griff: $laengsteMs ms ($laengsteBei)"
    }

    // ── Zufällige Finger ─────────────────────────────────────────────────────

    /**
     * Tippt [dauerSek] lang wild durcheinander und prüft nach jedem Griff, was immer gelten muss: Anzeige und Ton sind
     * sich einig, ein herausgenommener Song startet nie von selbst, nach Stopp bleibt es still.
     */
    private fun sturm() {
        val r = Random(saat)
        var p = neu(3)
        val letzte = ArrayDeque<String>()
        /** Was Jan selbst verlangt hat: Nur das darf trotz „−“ noch spielen. */
        val verlangt = mutableSetOf<Long>()
        var griffe = 0
        var starts = 0; var letzteNr = haupt { z.startNr }
        val bis = SystemClock.elapsedRealtime() + dauerSek * 1000L
        fun merke(t: String, tun: () -> Unit) { zuletzt = t; letzte += t; while (letzte.size > 14) letzte.removeFirst(); haupt(tun) }
        fun fehl(text: String) { fehler++; zeilen += "  FEHLER Griff $griffe: $text   [${haupt(::lage)}]\n         ${letzte.joinToString(" · ")}" }
        while (SystemClock.elapsedRealtime() < bis && fehler < 5) {
            griffe++
            if (griffe % 60 == 0) { p = neu(3); verlangt.clear(); letzte.clear(); letzteNr = haupt { z.startNr } }
            val alle = p.set1 + p.set2 + p.archiv
            val song = alle.random(r)
            val set = if (r.nextInt(5) == 0) p.s2 else haupt { z.setId } ?: p.s1
            when (r.nextInt(20)) {
                0, 1, 2, 3 -> merke("tipp ${name(song)}") { verlangt += song; b.vorziehen(set, song) }
                4, 5 -> merke("jetzt") { b.jetzt() }
                6, 7, 8 -> merke("play") { z.songId?.let { verlangt += it }; b.playTipp() }
                9, 10 -> merke("stopp") { b.stoppTipp() }
                11, 12 -> merke("− ${name(song)}") { verlangt -= song; b.ausSetNehmen(set, song) }
                13, 14 -> merke("+ ${name(song)}") { b.insSet(set, song) }
                15, 16 -> merke("zum Ende") { if (z.spielt) b.springen(ton.dauerMs - ton.positionMs - 120) }
                17 -> merke("Set ${if (set == p.s2) 2 else 1}") { b.setWaehlen(set) }
                18 -> merke("Archiv ${griffe % 2}") { b.pauseHalten(griffe % 2 == 0) }
                else -> merke("20 s") { if (z.spielt) b.springen(20_000) }
            }
            SystemClock.sleep(longArrayOf(15, 60, 150, 400, 900)[r.nextInt(5)])
            // Anzeige und Ton müssen sich spätestens nach dem Ausblenden einig sein.
            if (!warten(2500) { ton.blendetAus || (z.spielt == ton.spielt && (z.songId == ton.geladeneSongId || !ton.hatSpuren)) }) fehl("Anzeige und Ton sind sich nicht einig")
            if (haupt { z.pause != null && ton.spielt }) fehl("in der Pause läuft Ton")
            haupt { z.startNr to z.songId }.let { (nr, id) ->
                if (nr != letzteNr) {
                    starts++; letzteNr = nr
                    val drin = haupt { stand.gigs.flatMap { it.sets }.any { it.hat(id) } }
                    if (id != null && !drin && id !in verlangt && haupt { z.songId == id && !z.istRaus(id) }) fehl("${name(id)} startete, obwohl er heraus ist")
                }
            }
            // Was als Nächstes dasteht, ist nie ein herausgenommener Song, außer Jan hat ihn selbst gewählt.
            haupt { danach()?.takeIf { z.istRaus(it) && z.danach?.songId != it } }?.let { fehl("${name(it)} steht als Nächster da, obwohl er heraus ist") }
            // Und bereit liegt er auch nicht: Sonst spielte Play ihn noch einmal (Landslide).
            haupt { z.songId?.takeIf { !z.spielt && !ton.blendetAus && ton.positionMs == 0L && z.istRaus(it) } }?.let { fehl("${name(it)} liegt bereit, obwohl er heraus ist") }
        }
        zeilen += "  $griffe Griffe, $starts Songstarts, längster Griff $laengsteMs ms ($laengsteBei), Saat $saat"
    }

    // ── Der Abend noch einmal ────────────────────────────────────────────────

    private class Start(val set: Long, val song: Long, val sek: Int, val fertig: Boolean)

    private fun gig() {
        val text = File(targetContext.filesDir, "nachspiel.txt").readLines().filter { it.isNotBlank() }
        val gig = stand.gigs.first { it.name == text[0] }
        val starts = text.drop(1).map { l -> l.split("|").let { Start(gig.sets.first { s -> s.name == it[0] }.id, it[1].toLong(), it[2].toInt(), it[3] == "1") } }
        val abgebrochen = mutableSetOf<Long>()
        var richtig = 0; var lästig = 0; var griffe = 0
        val wechsel = mutableListOf<Long>()
        haupt { if (z.setId != starts[0].set) b.setWaehlen(starts[0].set) }
        starts.forEachIndexed { i, s ->
            val vorher = starts.getOrNull(i - 1)
            val vorschlag = haupt { if (i == 0) z.songId else danach() }
            val passt = vorschlag == s.song && haupt { folge(stand, z).folgeSet?.id ?: z.setId } == s.set
            if (i > 0) {
                if (vorschlag == s.song) richtig++ else zeilen += "    ${i + 1}. wollte ${name(s.song)}, vorgeschlagen ${name(vorschlag)}"
                if (vorschlag != s.song && vorschlag in abgebrochen) lästig++
            }
            fun waehlen() { griffe++; haupt { b.vorziehen(s.set, s.song) } }
            val t = SystemClock.elapsedRealtime()
            when {
                vorher == null -> { if (!passt) waehlen(); griffe++; haupt { b.playPause() } }
                vorher.fertig -> {
                    if (!passt) waehlen()
                    zumEnde(); warten(4000) { z.pause != null || !z.spielt || laeuft(s.song) }
                    // Die Pause liefe von selbst ab, hier wird sie nur abgekürzt. Bei 0 s Pause spielt er schon. Am Set-Ende drückt Jan Play.
                    if (haupt { z.pause != null }) haupt { b.pauseUeberspringen() } else if (!haupt { laeuft(s.song) }) { griffe++; haupt { b.playPause() } }
                }
                else -> { waehlen(); griffe++; haupt { b.jetzt() } }
            }
            val ok = gestartet(s.song)
            if (vorher?.fertig == false) wechsel += SystemClock.elapsedRealtime() - t
            if (!ok || haupt { z.setId } != s.set) { fehler++; zeilen += "  FEHLER ${i + 1}. ${name(s.song)} spielt nicht   [${haupt(::lage)}]" }
            val p0 = haupt { ton.positionMs }; SystemClock.sleep(120)
            if (haupt { ton.positionMs } <= p0) { fehler++; zeilen += "  FEHLER ${i + 1}. ${name(s.song)} steht" }
            bisStelle(s.sek.coerceIn(1, haupt { (ton.dauerMs / 1000).toInt() - 2 }))
            if (!s.fertig) abgebrochen += s.song
        }
        zeilen += "  ${starts.size} Starts, Vorschlag richtig $richtig von ${starts.size - 1}, abgebrochene Songs erneut vorgeschlagen: $lästig, Griffe: $griffe"
        zeilen += "  Wechsel mitten im Song: ${wechsel.size}, im Mittel ${wechsel.average().toInt()} ms, höchstens ${wechsel.maxOrNull()} ms; längster Griff $laengsteMs ms"
        zeilen += "  Noch offen: " + gig.sets.joinToString("; ") { s -> "${s.name} ${haupt { stand.set(s.id)?.eintraege?.count { !it.gespielt } }}, zuerst ${name(haupt { stand.set(s.id)?.ersterOffener()?.songId })}" }
    }
}
