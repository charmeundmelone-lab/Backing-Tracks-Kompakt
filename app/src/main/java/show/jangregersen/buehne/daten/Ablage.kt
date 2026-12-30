package show.jangregersen.buehne.daten

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

/**
 * Hält den kompletten Bestand im Speicher und schreibt ihn kurz nach jeder Änderung als
 * JSON in den App-Speicher (erst in eine Zwischendatei, dann umbenennen: ein Absturz mitten
 * im Schreiben kann die alte Datei nicht zerstören).
 */
class Ablage(private val context: Context) {
    /**
     * Testmodus (15.11., werkzeug/testlauf.sh): Liegt files/testmodus, arbeitet die App nur mit
     * test-bestand.json. Jans bestand.json wird dann weder gelesen noch geschrieben (außer einmal
     * gelesen, um die Spielwiese anzulegen), Post vom Laptop bleibt liegen.
     */
    val testmodus = File(context.filesDir, "testmodus").exists()
    private val datei = File(context.filesDir, if (testmodus) "test-bestand.json" else "bestand.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var speicherJob: Job? = null

    /** bestand.json war kaputt, es gilt die Kopie davor: Die darf das nächste Speichern nicht mit der kaputten überschreiben. */
    private var ausDavor = false
    /** Dasselbe für den Hinweis an Jan (bleibt an, auch wenn schon wieder gespeichert ist). */
    var gerettet = false; private set

    /** Doppelte Songs in Gigs, die beim Laden aufgeräumt wurden (18.12., ein Song pro Gig). */
    val aufgeraeumt: Int
    private val _stand: MutableStateFlow<Bestand>

    init {
        val roh = laden()
        aufgeraeumt = roh.doppelteZahl()
        val sauber = roh.einmalProGig()
        _stand = MutableStateFlow(sauber)
        if (sauber != roh) {
            // Den alten Stand als Datei behalten, dann den aufgeräumten speichern.
            // Im Testmodus heißt die Sicherung „test-bestand-vor-aufraeumen-…“ (nicht mit Jans Daten verwechseln).
            runCatching { File(datei.parentFile, "${datei.nameWithoutExtension}-vor-aufraeumen-${System.currentTimeMillis()}.json").writeText(alsJson(roh).toString()) }
            schreiben()
        }
    }
    val stand: StateFlow<Bestand> = _stand.asStateFlow()

    val jetzt: Bestand get() = _stand.value

    @Synchronized
    fun aendern(f: (Bestand) -> Bestand) {
        val neu = f(_stand.value)
        if (neu == _stand.value) return
        _stand.value = neu
        speicherJob?.cancel()
        speicherJob = scope.launch { delay(300); schreiben() }
    }

    /** Vergibt eine neue, nie wiederverwendete Nummer. */
    @Synchronized
    fun neueId(): Long {
        val id = _stand.value.naechsteId
        _stand.value = _stand.value.copy(naechsteId = id + 1)
        return id
    }

    /**
     * Hat die Werkstatt am Laptop `eingang.json` abgelegt, kommen Text und Teile dieser Songs in
     * den Bestand (getippte Zeiten bleiben, wo sie noch passen). Erst speichern, dann die Datei
     * löschen. Ergebnis: Hinweis für Jan, oder null, wenn nichts da war. [musikNeu] wird gerufen, wenn
     * Musikdateien neu gelesen wurden.
     *
     * 30.12.: Das Lesen der Musikdateien dauert Sekunden und läuft jetzt außerhalb der Sperre. Vorher
     * stand der Bildschirm so lange, sobald Jan währenddessen etwas antippte.
     */
    fun eingangUebernehmen(musikNeu: () -> Unit = {}): String? {
        val p = postOeffnen() ?: return null
        if (p.text != null) return p.text
        val teile = if (!p.neuSuchen) p.teile else {
            val neue = neuSuchen()
            musikNeu()
            listOf(when (neue) { 0 -> "Musikdateien neu gelesen"; 1 -> "1 neuer Song"; else -> "$neue neue Songs" }) + p.teile
        }
        val text = if (teile.isEmpty()) "Vom Laptop: alles war schon auf dem neuesten Stand." else "Vom Laptop übernommen: " + teile.joinToString(" · ")
        return if (p.abgelehnt.isEmpty()) text else "$text · Nicht übernommen, weil hier geändert: " + p.abgelehnt.joinToString(", ")
    }

    @Synchronized
    private fun postOeffnen(): Post? {
        if (testmodus) return null
        val f = File(datei.parentFile, "eingang.json")
        if (!f.exists()) return null
        val o: JSONObject
        val songs = try {
            o = JSONObject(f.readText())
            if (o.optBoolean("ganz")) BestandJson.ausJson(o.getJSONObject("bestand")).also { require(it.songs.isNotEmpty()) }
            BestandJson.eingangAus(o)
        } catch (e: Exception) {
            Log.e(TAG, "eingang.json nicht lesbar", e)
            runCatching { f.renameTo(File(datei.parentFile, "eingang-defekt-${System.currentTimeMillis()}.json")) }
            return Post("Die Daten vom Laptop waren nicht lesbar. Bitte am Laptop noch einmal senden.")
        }
        if (o.optBoolean("ganz")) {
            // Wiederherstellen aus einer Laptop-Sicherung: Der ganze Bestand wird ersetzt. Der Stand
            // davor bleibt als Datei liegen, falls das ein Irrtum war.
            val alt = _stand.value
            val neu = BestandJson.ausJson(o.getJSONObject("bestand")).let { it.copy(naechsteId = maxOf(it.naechsteId, alt.naechsteId)) }.einmalProGig()
            runCatching { File(datei.parentFile, "bestand-vor-wiederherstellung-${System.currentTimeMillis()}.json").writeText(alsJson(alt).toString()) }
            speicherJob?.cancel(); _stand.value = neu; schreiben()
            f.delete()
            return Post("Vom Laptop wiederhergestellt: ${neu.songs.size} Songs, ${neu.gigs.size} Gigs.")
        }
        val (mitSongs, titel) = show.jangregersen.buehne.lyrics.Abgleich.eingang(_stand.value, songs)
        // B11: Gigs vom Laptop, der Mudita wird geschützt (GigAbgleich).
        val gigs = runCatching { BestandJson.eingangGigsAus(o) }.getOrDefault(emptyList())
        val g = GigAbgleich.uebernehmen(mitSongs, gigs)
        // Ein Song pro Gig (18.12.): auch was vom Laptop kommt.
        val neu = g.bestand.einmalProGig()
        if (neu != _stand.value) { speicherJob?.cancel(); _stand.value = neu; schreiben() }
        f.delete()
        val teile = buildList {
            when (titel.size) {
                0 -> {}
                1 -> add("Song ${titel[0]}")
                else -> add("${titel.size} Songs: " + titel.take(3).joinToString(", ") + if (titel.size > 3) " …" else "")
            }
            if (g.uebernommen.isNotEmpty()) add("Gigs: " + g.uebernommen.joinToString(", "))
        }
        // B12: Der Laptop hat neue oder neu exportierte Songs in den Musikordner kopiert.
        return Post(null, o.optBoolean("neuSuchen"), teile, g.abgelehnt)
    }

    /** Was aus der Post vom Laptop kam. [text] = schon fertiger Satz. */
    private class Post(val text: String?, val neuSuchen: Boolean = false, val teile: List<String> = emptyList(), val abgelehnt: List<String> = emptyList())

    /**
     * Alle Musikordner, die Jan früher mit "Songs holen" freigegeben hat, noch einmal durchsuchen.
     * Neue Dateien werden neue Songs, vorhandene bekommen nur die neue Länge (alles andere bleibt).
     */
    private fun neuSuchen(): Int = context.contentResolver.persistedUriPermissions
        .filter { it.isReadPermission && android.provider.DocumentsContract.isTreeUri(it.uri) }
        .sumOf { runCatching { show.jangregersen.buehne.audio.Import.ordnerHolen(context, it.uri, this) { }.neu }.getOrDefault(0) }

    fun sofortSichern() { speicherJob?.cancel(); schreiben() }

    private fun laden(): Bestand = try {
        if (testmodus && !datei.exists()) {
            val echt = File(context.filesDir, "bestand.json").let { if (it.exists()) ausJson(JSONObject(it.readText())) else Bestand() }
            // Gig-Tag wie in Buehne.gigHeute: bis 6 Uhr morgens zählt der Vortag.
            val tag = java.time.LocalDateTime.now().let { if (it.hour < 6) it.toLocalDate().minusDays(1) else it.toLocalDate() }.toEpochDay()
            echt.testlauf(tag).also { schreiben(it) }
        } else if (datei.exists()) ausJson(JSONObject(datei.readText())) else Bestand()
    } catch (e: Exception) {
        Log.e(TAG, "Bestand nicht lesbar, sichere Kopie und nehme den Stand davor", e)
        runCatching { datei.copyTo(File(datei.parentFile, "bestand-defekt-${System.currentTimeMillis()}.json")) }
        // 30.12.: Der Stand von einem Speichern vorher. Ohne ihn stünde Jan auf der Bühne vor einer leeren App.
        runCatching { ausJson(JSONObject(davor.readText())) }.getOrNull()?.also { ausDavor = true; gerettet = true } ?: Bestand()
    }

    private val davor: File get() = File(datei.parentFile, "${datei.name}.davor")

    /** Schreibt immer den neuesten Stand, auch wenn der Auftrag dazu länger gewartet hat (30.12.). */
    @Synchronized
    private fun schreiben() = schreiben(_stand.value)

    private fun schreiben(b: Bestand) {
        try {
            val tmp = File(datei.parentFile, "bestand.json.neu")
            // Erst sicher auf dem Speicher, dann umbenennen: sonst kann die Datei nach einem leeren Akku leer sein.
            java.io.FileOutputStream(tmp).use { it.write(alsJson(b).toString().toByteArray()); it.fd.sync() }
            // Kopieren statt umbenennen: bestand.json ist so in keinem Moment weg (die Werkstatt liest sie auch).
            if (datei.length() > 0 && !ausDavor) runCatching { datei.copyTo(davor, overwrite = true) }
            if (!tmp.renameTo(datei)) { datei.delete(); tmp.renameTo(datei) }
            ausDavor = false
        } catch (e: Exception) {
            Log.e(TAG, "Speichern fehlgeschlagen", e)
        }
    }

    companion object {
        private const val TAG = "Ablage"

        fun alsJson(b: Bestand): JSONObject = BestandJson.alsJson(b)
        fun ausJson(o: JSONObject): Bestand = BestandJson.ausJson(o)
    }
}
