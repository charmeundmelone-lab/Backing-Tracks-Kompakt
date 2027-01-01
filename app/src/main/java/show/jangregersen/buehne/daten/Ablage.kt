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
 * JSON in den App-Speicher ([SichereDatei]: ein Absturz mitten im Schreiben kann die alte
 * Datei nicht zerstören).
 */
class Ablage(private val context: Context) {
    /**
     * Testmodus (15.11., werkzeug/testlauf.sh): Liegt files/testmodus, arbeitet die App nur mit
     * test-bestand.json. Jans bestand.json wird dann weder gelesen noch geschrieben (außer einmal
     * gelesen, um die Spielwiese anzulegen), Post vom Laptop bleibt liegen.
     */
    val testmodus = Testdatei.run { aufraeumen(context.filesDir); liegt(context.filesDir, "testmodus") }
    private val datei = File(context.filesDir, if (testmodus) "test-bestand.json" else "bestand.json")
    private val sicher = SichereDatei(datei)
    private val tage = Tageskopien(datei)
    private val korbDatei = SichereDatei(File(context.filesDir, if (testmodus) "test-papierkorb.json" else "papierkorb.json"))
    private val _korb = MutableStateFlow(korbDatei.laden { BestandJson.korbAus(JSONObject(it)) } ?: emptyList())
    /** Zuletzt Gelöschtes, das Neueste zuerst (1.1.2027). Enthält auch, was schon wieder da ist ([Bestand.hat]). */
    val korb: StateFlow<List<Geloescht>> = _korb.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var speicherJob: Job? = null

    /** Beim Start war bestand.json kaputt oder weg, es gilt der Stand davor oder die letzte Tageskopie (für den Hinweis an Jan). */
    var gerettet = false; private set

    /** Weder die Datei noch der Stand davor noch eine Tageskopie war lesbar: Die App ist leer, obwohl es Daten gab (1.1.2027). */
    var verloren = false; private set

    private val _ungesichert = MutableStateFlow(false)
    /** Der letzte Stand ließ sich nicht speichern, meist ist der Speicher voll (1.1.2027). Gespielt wird damit trotzdem, und alle paar Sekunden versucht es die App wieder. */
    val ungesichert: StateFlow<Boolean> = _ungesichert.asStateFlow()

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
            notieren("beim Öffnen zusammengelegt", "$aufgeraeumt Songs standen doppelt in einem Gig")
            schreiben()
        }
    }
    val stand: StateFlow<Bestand> = _stand.asStateFlow()

    val jetzt: Bestand get() = _stand.value

    /**
     * Alles außer Löschen. Fehlt danach ein Gig, ein Set oder ein Song, ist das ein Fehler im Programm, und er bleibt
     * stehen (1.1.2027, Jan: „dass da nichts verschwinden kann auf mysteriöse Art und Weise“).
     */
    @Synchronized
    fun aendern(f: (Bestand) -> Bestand) {
        val alt = _stand.value
        var neu = f(alt)
        if (neu == alt) return
        verschwunden(alt, neu, System.currentTimeMillis()).forEach {
            Log.e(TAG, "sollte ohne Auftrag verschwinden: ${it.name}", Throwable())
            notieren("FEHLER, bleibt stehen", it)
            neu = neu.zurueckgeholt(it)
        }
        ausSetsGenommen(alt, neu).forEach { notieren("aus dem Set genommen", it) }
        setzen(neu)
    }

    /** Der einzige Weg, auf dem etwas verschwinden darf: Jan hat „Löschen“ getippt. Es liegt danach im Papierkorb. */
    @Synchronized
    fun loeschen(f: (Bestand) -> Bestand) {
        val alt = _stand.value
        val neu = f(alt)
        if (neu == alt) return
        mitschreiben(alt, neu, weglegen(alt, neu), "gelöscht")
        setzen(neu)
    }

    private fun setzen(neu: Bestand) {
        _stand.value = neu
        speicherJob?.cancel()
        speicherJob = scope.launch { delay(300); schreiben() }
    }

    /** Bevor [neu] gilt: Was gegenüber [alt] fehlt, kommt in den Papierkorb. Aufgenommene Ansagen gelöschter Songs bleiben dafür liegen. */
    private fun weglegen(alt: Bestand, neu: Bestand): List<Geloescht> {
        val weg = verschwunden(alt, neu, System.currentTimeMillis())
        if (weg.isNotEmpty()) { _korb.value = _korb.value.mit(weg, alt); korbSichern() }
        return weg
    }

    /** Der Papierkorb ließ sich nicht speichern (Speicher voll): Beim nächsten Speichern kommt er vor dem Bestand dran. */
    private var korbOffen = false
    private fun korbSichern() {
        korbOffen = !korbDatei.schreiben(BestandJson.korbJson(_korb.value).toString())
        if (korbOffen) Log.e(TAG, "Papierkorb nicht gespeichert")
    }

    private fun mitschreiben(alt: Bestand, neu: Bestand, weg: List<Geloescht>, warum: String) {
        weg.forEach { notieren(warum, it) }
        ausSetsGenommen(alt, neu).forEach { notieren("aus dem Set genommen, $warum", it) }
    }

    private fun notieren(warum: String, g: Geloescht) = notieren(warum, "${g.name} · ${g.art()}")

    /** files/geloescht.txt: was wann verschwand und wodurch, eine Zeile pro Sache (1.1.2027). */
    private fun notieren(warum: String, was: String) {
        val zeit = java.time.LocalDateTime.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString().replace('T', ' ')
        runCatching { File(context.filesDir, if (testmodus) "geloescht-test.txt" else "geloescht.txt").appendText("$zeit | $warum | $was\n") }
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
            listOf(when (neue) {
                null -> "Der Musikordner ließ sich nicht lesen, neue Songs fehlen noch (am Laptop noch einmal „Abgleichen“)"
                0 -> "Musikdateien neu gelesen"; 1 -> "1 neuer Song"; else -> "$neue neue Songs"
            }) + p.teile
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
            val kopie = File(datei.parentFile, "bestand-vor-wiederherstellung-${System.currentTimeMillis()}.json")
            runCatching { kopie.writeText(alsJson(alt).toString()) }
            // Sonst läge nach jedem Versuch eine weitere Kopie auf dem vollen Speicher.
            if (!annehmen(neu)) { kopie.delete(); return KEIN_PLATZ }
            f.delete()
            return Post("Vom Laptop wiederhergestellt: ${neu.songs.size} Songs, ${neu.gigs.size} Gigs.")
        }
        val (mitSongs, titel) = show.jangregersen.buehne.lyrics.Abgleich.eingang(_stand.value, songs)
        // B11: Gigs vom Laptop, der Mudita wird geschützt (GigAbgleich).
        val gigs = runCatching { BestandJson.eingangGigsAus(o) }.getOrDefault(emptyList())
        val g = GigAbgleich.uebernehmen(mitSongs, gigs)
        // Ein Song pro Gig (18.12.): auch was vom Laptop kommt.
        val neu = g.bestand.einmalProGig()
        if (neu != _stand.value && !annehmen(neu)) return KEIN_PLATZ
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

    /** Der Stand vom Laptop gilt erst, wenn er sicher gespeichert ist (1.1.2027). Sonst bleibt alles, wie es war, und die Sendung liegen. */
    private fun annehmen(neu: Bestand): Boolean {
        val alt = _stand.value
        // Erst der Papierkorb: Bricht es dazwischen ab, steht dort höchstens etwas, das noch da ist, und das blendet die Liste aus.
        val weg = weglegen(alt, neu)
        if (!sicher.schreiben(alsJson(neu).toString())) { Log.e(TAG, "Sendung nicht speicherbar"); return false }
        speicherJob?.cancel(); _stand.value = neu; _ungesichert.value = false
        mitschreiben(alt, neu, weg, "vom Laptop")
        return true
    }

    /**
     * Alle Musikordner, die Jan früher mit "Songs holen" freigegeben hat, noch einmal durchsuchen.
     * Neue Dateien werden neue Songs, vorhandene bekommen nur die neue Länge (alles andere bleibt).
     * null = kein Ordner ließ sich lesen (1.1.2027, vorher hieß es dann „Musikdateien neu gelesen“).
     */
    private fun neuSuchen(): Int? {
        repeat(3) { mal ->
            if (mal > 0) Thread.sleep(1500)
            val gelesen = context.contentResolver.persistedUriPermissions
                .filter { it.isReadPermission && android.provider.DocumentsContract.isTreeUri(it.uri) }
                .mapNotNull { runCatching { show.jangregersen.buehne.audio.Import.ordnerHolen(context, it.uri, this) { } }.getOrNull() }
            if (gelesen.isNotEmpty()) return gelesen.sumOf { it.neu }
        }
        return null
    }

    fun sofortSichern() { speicherJob?.cancel(); schreiben() }

    private fun laden(): Bestand {
        if (testmodus && !datei.exists()) return runCatching {
            val echt = File(context.filesDir, "bestand.json").let { if (it.exists()) ausJson(JSONObject(it.readText())) else Bestand() }
            // Gig-Tag wie in Buehne.gigHeute: bis 6 Uhr morgens zählt der Vortag.
            val tag = java.time.LocalDateTime.now().let { if (it.hour < 6) it.toLocalDate().minusDays(1) else it.toLocalDate() }.toEpochDay()
            echt.testlauf(tag).also { sicher.schreiben(alsJson(it).toString()) }
        }.getOrDefault(Bestand())
        // 30.12.: Ist die Datei kaputt, gilt der Stand von einem Speichern vorher. Ohne ihn stünde Jan auf der Bühne
        // vor einer leeren App. Seit 1.1.2027 auch, wenn sie ganz fehlt.
        val b = sicher.laden(kaputt = { e ->
            Log.e(TAG, "Bestand nicht lesbar, sichere Kopie und nehme den Stand davor", e)
            runCatching { datei.copyTo(File(datei.parentFile, "bestand-defekt-${System.currentTimeMillis()}.json")) }
        }) { ausJson(JSONObject(it)) }
        // Beides unlesbar: Dann gilt die letzte Tageskopie (1.1.2027).
        val kopie = if (b == null) tage.neueste { ausJson(JSONObject(it)) } else null
        gerettet = sicher.ausDavor || kopie != null
        verloren = sicher.verloren && kopie == null
        return b ?: kopie ?: Bestand()
    }

    /** Schreibt immer den neuesten Stand, auch wenn der Auftrag dazu länger gewartet hat (30.12.). Klappt es nicht, gleich noch einmal. */
    @Synchronized
    private fun schreiben() {
        if (!testmodus) tage.merken()
        if (korbOffen) korbSichern()
        val ok = sicher.schreiben(alsJson(_stand.value).toString())
        _ungesichert.value = !ok
        if (ok) return
        Log.e(TAG, "Speichern fehlgeschlagen, frei: ${datei.parentFile?.usableSpace}")
        speicherJob?.cancel()
        speicherJob = scope.launch { delay(NOCHMAL_MS); schreiben() }
    }

    companion object {
        private const val TAG = "Ablage"
        private const val NOCHMAL_MS = 10_000L
        private val KEIN_PLATZ = Post("Der Speicher ist voll. Was vom Laptop kam, wartet, bis wieder Platz ist.")

        fun alsJson(b: Bestand): JSONObject = BestandJson.alsJson(b)
        fun ausJson(o: JSONObject): Bestand = BestandJson.ausJson(o)
    }
}
