package show.jangregersen.werkstatt

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.json.JSONArray
import org.json.JSONObject
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.pauseDanach
import show.jangregersen.buehne.daten.haeltAn
import show.jangregersen.buehne.daten.kopie
import show.jangregersen.buehne.daten.songDazu
import show.jangregersen.buehne.lyrics.Abgleich
import show.jangregersen.buehne.lyrics.Ablauf
import show.jangregersen.buehne.lyrics.Abschnitte
import show.jangregersen.buehne.lyrics.Einmessung
import show.jangregersen.buehne.lyrics.Teil
import show.jangregersen.buehne.lyrics.Uebernahme
import show.jangregersen.buehne.netz.Lrclib
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URLDecoder

/**
 * TrikTrak Werkstatt: kleiner Server nur für diesen Rechner (127.0.0.1). Die Seite im Browser ist
 * die Oberfläche; alle Regeln (Text zerlegen, Ablauf, Abgleich) kommen aus dem Code der Kompakt-App.
 */
/** Erster Versuch; ist der Anschluss belegt, wird der nächste freie genommen. */
const val ERSTER_PORT = 47811
private var port = ERSTER_PORT

private val heim = File(System.getProperty("user.home"))
private val arbeit by lazy { Arbeit(File(datenOrdner)) }
private val s1Wurzel = File(heim, "Documents/Studio One")
/** Letzte Suchtreffer je Song (die Seite wählt per Nummer). */
private val treffer = java.util.concurrent.ConcurrentHashMap<Long, List<Lrclib.Treffer>>()
private var s1Dateien: List<File> = emptyList()

private val datenOrdner = System.getProperty("triktrak.daten") ?: File(heim, "TrikTrak-Werkstatt").path

/** Läuft schon eine Werkstatt mit denselben Daten? Dann deren Anschluss (zweiter Doppelklick öffnet nur die Seite). */
private fun laeuftSchon(): Int? = (ERSTER_PORT until ERSTER_PORT + 10).firstOrNull { p ->
    runCatching {
        val c = java.net.URL("http://127.0.0.1:$p/api/wer").openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 300; c.readTimeout = 1000
        JSONObject(c.inputStream.readBytes().toString(Charsets.UTF_8)).optString("daten") == File(datenOrdner).absolutePath
    }.getOrDefault(false)
}

private fun browser(p: Int) = runCatching { ProcessBuilder("cmd", "/c", "start", "", "http://127.0.0.1:$p").start() }

/** Hält, solange dieses Programm läuft. Ohne den Verweis gäbe Java die Sperre irgendwann von selbst frei. */
private var sperre: java.nio.channels.FileLock? = null

/** Nur eine Werkstatt je Datenordner (1.1.2027). Kopiert die andere gerade Songs, antwortet sie auf [laeuftSchon] nicht, die Sperre hält sie trotzdem. */
private fun sperren(): Boolean = runCatching {
    File(datenOrdner).mkdirs()
    sperre = java.io.FileOutputStream(File(datenOrdner, "werkstatt.sperre")).channel.tryLock()
    sperre != null
}.getOrDefault(true)

/**
 * Den Stand vom Mudita holen. Erst fragen, ob dort noch eine Sendung wartet, dann lesen: Übernähme TrikTrak sie
 * dazwischen, sähe der alte Stand sonst aus, als hätte der Mudita die Änderungen abgelehnt. Keine Antwort zählt als „wartet noch“.
 */
private fun frischHolen() {
    val wartet = Geraet.wartetNoch() != false
    arbeit.vomGeraet(Geraet.bestandLesen(), wartet)
}

fun main(args: Array<String>) {
    (laeuftSchon() ?: ERSTER_PORT.takeUnless { sperren() })?.let { p ->
        println("Die Werkstatt läuft schon (http://127.0.0.1:$p). Ich öffne nur die Seite. Dieses Fenster kannst du schließen.")
        if ("--ohne-browser" !in args) browser(p)
        return
    }
    s1Dateien = StudioOne.alle(s1Wurzel)
    var server: HttpServer? = null
    for (p in ERSTER_PORT until ERSTER_PORT + 10) {
        server = runCatching { HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), p), 0) }.getOrNull()
        if (server != null) { port = p; break }
    }
    if (server == null) { println("Kein freier Anschluss gefunden. Läuft die Werkstatt schon?"); return }
    server.createContext("/") { x -> bedienen(x) }
    server.start()
    println("TrikTrak Werkstatt läuft: http://127.0.0.1:$port  (Fenster offen lassen, Strg+C beendet)")
    // Hängt der Mudita schon am Kabel: gleich frisch holen. Das legt nebenbei eine Sicherung an.
    if (Geraet.seriennummer() != null) {
        println("Hole die Daten vom Mudita …")
        runCatching { frischHolen() }.onFailure { println("Holen ging nicht: ${(it as? Fehler)?.meldung ?: it.message}") }
    }
    if ("--ohne-browser" !in args) browser(port)
}

private fun bedienen(x: HttpExchange) {
    try {
        // Nur Aufrufe von der eigenen Seite: fremde Webseiten können weder die Adresse vortäuschen
        // noch den eigenen Kopf mitschicken.
        val host = x.requestHeaders.getFirst("Host") ?: ""
        if (host != "127.0.0.1:$port" && host != "localhost:$port") return antwort(x, 403, "text/plain", "Nur von diesem Rechner.".toByteArray())
        val pfad = x.requestURI.path
        if (!pfad.startsWith("/api/")) return datei(x, pfad)
        if (x.requestMethod == "POST" && x.requestHeaders.getFirst("X-TrikTrak") != "1") return antwort(x, 403, "text/plain", "Nicht erlaubt.".toByteArray())
        val frage = (x.requestURI.rawQuery ?: "").split('&').filter { '=' in it }.associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        val koerper = if (x.requestMethod == "POST") x.requestBody.readBytes().toString(Charsets.UTF_8).ifBlank { "{}" }.let { JSONObject(it) } else JSONObject()
        val ergebnis = try { api(pfad.removePrefix("/api/"), frage, koerper) } catch (e: Fehler) { JSONObject().put("fehler", e.meldung) }
        antwort(x, 200, "application/json; charset=utf-8", ergebnis.toString().toByteArray())
    } catch (e: Exception) {
        e.printStackTrace()
        runCatching { antwort(x, 500, "application/json; charset=utf-8", JSONObject().put("fehler", "Da ist etwas schiefgegangen: ${e.message ?: e.javaClass.simpleName}").toString().toByteArray()) }
    }
}

private fun antwort(x: HttpExchange, code: Int, typ: String, daten: ByteArray) {
    x.responseHeaders.add("Content-Type", typ)
    x.responseHeaders.add("Cache-Control", "no-store")
    x.sendResponseHeaders(code, daten.size.toLong())
    x.responseBody.use { it.write(daten) }
}

private fun datei(x: HttpExchange, pfad: String) {
    val name = if (pfad == "/") "index.html" else pfad.removePrefix("/")
    if (".." in name) return antwort(x, 404, "text/plain", ByteArray(0))
    val daten = object {}.javaClass.getResourceAsStream("/web/$name")?.use { it.readBytes() } ?: return antwort(x, 404, "text/plain", "Nicht gefunden.".toByteArray())
    val typ = when (name.substringAfterLast('.')) {
        "html" -> "text/html; charset=utf-8"; "js" -> "text/javascript; charset=utf-8"; "css" -> "text/css; charset=utf-8"; "ttf" -> "font/ttf"; else -> "application/octet-stream"
    }
    antwort(x, 200, typ, daten)
}

// ── Die Aufrufe der Seite ────────────────────────────────────────────────────

private fun api(was: String, frage: Map<String, String>, k: JSONObject): JSONObject {
    fun id() = (frage["id"]?.toLongOrNull() ?: k.optLong("id", -1)).also { if (arbeit.bestand.song(it) == null) throw Fehler("Diesen Song gibt es nicht (mehr).") }
    return when (was) {
        "liste" -> liste()
        "wer" -> JSONObject().put("daten", File(datenOrdner).absolutePath)
        "gigs" -> gigCheck()
        "lrcsuche" -> id().let { i ->
            val s = arbeit.bestand.song(i)!!
            val l = try {
                kotlinx.coroutines.runBlocking { Lrclib.suchen(s.titel, k.optString("suchwort").ifBlank { s.interpret }, s.dauerMs) }
            } catch (e: Lrclib.Fehler) { throw Fehler(e.meldung) }
            val gut = l.mapNotNull { t -> Uebernahme.vorschau(t)?.let { t to it } }.take(8)
            treffer[i] = gut.map { it.first }
            JSONObject().put("treffer", JSONArray(gut.mapIndexed { n, (t, v) ->
                JSONObject().put("nr", n).put("titel", t.titel).put("interpret", t.interpret).put("dauerMs", t.dauerMs)
                    .put("mitZeiten", !t.zeitmarken.isNullOrBlank()).put("teile", v.abschnitte.size).put("refrain", v.refrain).put("ersteZeile", v.ersteZeile)
            }))
        }
        "lrcnehmen" -> id().let { i ->
            val t = treffer[i]?.getOrNull(k.getInt("nr")) ?: throw Fehler("Bitte noch einmal suchen.")
            val s = arbeit.bestand.song(i)!!
            val verliert = if (s.markenVorlaeufig) 0 else Ablauf.von(s.marken, Abschnitte.zerlegen(s.lyrics)).count { it.eingemessen }
            if (verliert > 0 && !k.optBoolean("sicher")) return rueckfrage(verliert)
            arbeit.aendern(i) { Uebernahme.uebernehmen(it, t) ?: throw Fehler("Mit diesem Treffer ist nichts anzufangen.") }
            songJson(i)
        }
        "sicherungen" -> JSONObject().put("liste", JSONArray(arbeit.muditaSicherungen().mapNotNull { f ->
            runCatching {
                val b = show.jangregersen.buehne.daten.BestandJson.ausJson(JSONObject(f.readText()))
                JSONObject().put("datei", f.name).put("zeit", f.lastModified()).put("songs", b.songs.size).put("gigs", b.gigs.size)
                    .put("mitText", b.songs.count { it.lyrics.isNotBlank() })
            }.getOrNull()
        }))
        "wiederherstellen" -> {
            val f = arbeit.muditaSicherungen().firstOrNull { it.name == k.optString("datei") } ?: throw Fehler("Diese Sicherung gibt es nicht.")
            val inhalt = JSONObject().put("eingang", 1).put("ganz", true).put("bestand", JSONObject(f.readText()))
            val angekommen = Geraet.senden(inhalt.toString(), Geraet.GANZ_AB)
            if (angekommen) arbeit.vomGeraet(Geraet.bestandLesen())
            liste().put("gesendet", if (angekommen) "Der Mudita ist wiederhergestellt. Falls Musikdateien nicht mehr gefunden werden, zeigt TrikTrak das beim Song an."
                else "Gesendet. Die Sicherung liegt auf dem Mudita bereit und wird übernommen, sobald du TrikTrak öffnest (nicht während ein Song läuft). Danach hier einmal „Abgleichen“.")
        }
        // 11.12.: ein Knopf statt "Vom Mudita holen", "Zum Mudita senden" und der Seite "Neue Songs".
        "status" -> status()
        "abgleichen" -> abgleichen()
        // B11: Gigs und Setlisten am Laptop.
        "gigplan" -> gigplan()
        "gig" -> { gigTun(k); gigplan() }
        "song" -> songJson(id())
        // B22: Tabelle "Songdaten" (Tonart, Kapo). Ohne id = Liste, mit id = einen Song ändern.
        "songdaten" -> {
            if (k.has("id")) {
                val i = id()
                val kapo = k.optInt("kapo", 0)
                if (kapo !in 0..12) throw Fehler("Kapo geht von 0 (ohne) bis 12.")
                val bpm = k.optInt("bpm", 0)
                if (bpm !in 0..300) throw Fehler("BPM bitte zwischen 0 (unbekannt) und 300.")
                // Tempo-Stempel 0 = ohne, 1 Langsam, 2 Mittel, 3 Schnell (fehlt er, bleibt er, wie er ist).
                val tempo = k.optInt("tempo", -1)
                if (tempo !in -1..3) throw Fehler("Tempo bitte ohne, Langsam, Mittel oder Schnell.")
                arbeit.aendern(i) { s -> s.copy(titel = k.optString("titel", s.titel).trim().ifBlank { s.titel }.take(80), tonart = k.optString("tonart").trim().take(12), kapo = kapo, bpm = bpm, tempo = if (tempo < 0) s.tempo else tempo) }
            }
            songdaten()
        }
        "text" -> id().let { i -> arbeit.aendern(i) { s -> s.copy(lyrics = k.getString("text"), marken = Ablauf.markenNachText(s.marken, s.lyrics, k.getString("text"))) }; songJson(i) }
        "folge" -> folge(id(), k)
        "tauschen" -> tauschen(id(), k)
        "ruecken" -> id().let { i ->
            val pos = k.getInt("pos")
            arbeit.aendern(i) { s ->
                val ab = Abschnitte.zerlegen(s.lyrics)
                val alt = Ablauf.von(s.marken, ab)
                // B9: Plätze ohne Gesang (auch benannte wie "Solo") bleiben stehen, nur Text rückt.
                val leer = { a: Int -> Abgleich.ohneGesang(ab, a) }
                val neu = if (k.optBoolean("vor")) Vorschlag.nachVorn(alt, pos, leer) else Vorschlag.nachHinten(alt, pos, leer)
                s.copy(marken = Ablauf.schreiben(neu))
            }
            songJson(i)
        }
        // B8: Platz ohne Gesang bekommt einen Namen (Intro, Solo …), die Bühne zeigt ihn statt "Instrumental".
        "ohnegesang" -> id().let { i ->
            arbeit.aendern(i) { s ->
                val alt = Ablauf.von(s.marken, Abschnitte.zerlegen(s.lyrics))
                val (text, neu) = Abgleich.ohneGesangBenennen(s.lyrics, alt, k.getInt("pos"), k.optString("name"))
                    ?: throw Fehler("An diesem Platz wird gesungen. Namen ohne Gesang gibt es nur für Instrumental-Plätze.")
                s.copy(lyrics = text, marken = Ablauf.schreiben(neu))
            }
            songJson(i)
        }
        "etikett" -> id().let { i -> arbeit.aendern(i) { s -> s.copy(lyrics = Abschnitte.umbenennen(s.lyrics, k.getInt("abschnitt"), k.getString("name").trim().ifBlank { throw Fehler("Das Etikett braucht einen Namen.") })) }; songJson(i) }
        "verbinden" -> umbau(id(), k) { s, ab, l ->
            val a = k.getInt("abschnitt")
            if (a !in 1 until ab.size) throw Fehler("Dieser Teil hat keinen Vorgänger im Text.")
            Triple(Abschnitte.mitVorigem(s.lyrics, a), Ablauf.nachZusammenlegen(l, a), l.indexOfFirst { it.abschnitt == a || it.abschnitt == a - 1 })
        }
        "teilen" -> umbau(id(), k) { s, _, l ->
            val a = k.getInt("abschnitt")
            val neu = Texte.teilen(s.lyrics, a, k.getInt("zeile"))
            if (neu == s.lyrics) throw Fehler("An dieser Stelle lässt sich der Teil nicht teilen.")
            // Jeder Teil, der auf den Abschnitt zeigte, wird zu "erste Hälfte, zweite Hälfte"; spätere Nummern rücken auf.
            Triple(neu, l.flatMap { t -> when { t.abschnitt == a -> listOf(Teil(a, t.startMs), Teil(a + 1)); t.abschnitt > a -> listOf(t.copy(abschnitt = t.abschnitt + 1)); else -> listOf(t) } }, l.indexOfFirst { it.abschnitt == a })
        }
        "s1liste" -> JSONObject().put("dateien", JSONArray(s1Dateien.filter { f -> (frage["q"] ?: "").trim().lowercase().let { q -> q.isEmpty() || q in f.name.lowercase() || q in f.parentFile.name.lowercase() } }
            .sortedByDescending { it.lastModified() }.take(60).map { JSONObject().put("pfad", it.path).put("name", it.nameWithoutExtension).put("ordner", it.parentFile.name) }))
        "s1waehlen" -> id().let { i -> arbeit.s1Setzen(i, k.optString("datei")); songJson(i) }
        "s1vorschlag" -> s1Vorschlag(id(), k)
        "zurueck" -> id().let { i -> arbeit.zurueck(i); songJson(i) }
        else -> throw Fehler("Unbekannter Aufruf: $was")
    }
}

private fun liste(): JSONObject = JSONObject().apply {
    put("geholtAm", arbeit.geholtAm)
    put("mudita", Geraet.seriennummer() != null)
    put("offen", arbeit.offen())
    put("gigsOffen", arbeit.gigsGeaendert.size)
    put("songs", JSONArray(arbeit.bestand.songs.sortedBy { it.titel.lowercase() }.map { s ->
        val ab = Abschnitte.zerlegen(s.lyrics)
        val l = if (ab.isEmpty()) emptyList() else Ablauf.von(s.marken, ab)
        JSONObject().put("id", s.id).put("titel", s.titel).put("interpret", s.interpret).put("hatText", ab.isNotEmpty())
            .put("teile", l.size).put("eingemessen", l.count { it.eingemessen }).put("vorlaeufig", s.markenVorlaeufig).put("geaendert", s.id in arbeit.geaendert)
    }))
}

private fun songdaten(): JSONObject = liste().put("daten", JSONArray(arbeit.bestand.songs.sortedBy { it.titel.lowercase() }.map { s ->
    JSONObject().put("id", s.id).put("titel", s.titel).put("tonart", s.tonart).put("kapo", s.kapo).put("bpm", s.bpm).put("tempo", s.tempo).put("geaendert", s.id in arbeit.geaendert)
}))

/** B12: Jans fertige Songs am Laptop gegen den Mudita-Ordner und die Songs in TrikTrak. */
private fun musikVergleich(): List<NeueSongs.Datei> {
    val laptop = NeueSongs.laptopOrdner.listFiles()?.filter { it.isFile }?.associate { it.name to NeueSongs.Musik(it.length(), it.lastModified() / 1000) }.orEmpty()
    val ordner = NeueSongs.muditaOrdner(arbeit.bestand)
    val mudita = runCatching { Geraet.musikDateien(ordner) }.getOrNull()
    return NeueSongs.vergleichen(laptop.map { it.key to it.value.groesse }, arbeit.bestand, mudita?.mapValues { it.value.groesse }, andererInhalt(ordner, laptop, mudita.orEmpty()))
}

/** Datei mit Größe und Zeiten → steckt auf dem Mudita etwas anderes drin? Die Seite fragt alle paar Sekunden, gerechnet wird pro Stand nur einmal. */
private val inhaltAnders = mutableMapOf<String, Boolean>()

/** Gleich groß, aber auf dem Laptop neuer: Da hilft nur die Prüfsumme (1.1.2027). Ist sie gerade nicht zu bekommen, gilt die Datei bis zum nächsten Nachsehen als gleich. */
private fun andererInhalt(ordner: String, laptop: Map<String, NeueSongs.Musik>, mudita: Map<String, NeueSongs.Musik>): Set<String> {
    val dort = mutableMapOf<String, NeueSongs.Musik>().apply { mudita.forEach { (n, m) -> put(n.lowercase(), m) } }
    fun stand(n: String) = "$n ${laptop[n]} ${dort[n.lowercase()]}"
    val verdaechtig = NeueSongs.verdaechtig(laptop, mudita)
    val offen = verdaechtig.filter { stand(it) !in inhaltAnders }
    if (offen.isNotEmpty()) {
        val summen = runCatching { Geraet.pruefsummen(ordner, offen) }.getOrDefault(emptyMap())
        for (n in offen) {
            val hier = runCatching { NeueSongs.md5(File(NeueSongs.laptopOrdner, n)) }.getOrNull()
            summen[n]?.let { if (hier != null) inhaltAnders[stand(n)] = it != hier }
        }
    }
    return verdaechtig.filter { inhaltAnders[stand(it)] == true }.toSet()
}

/** 11.12.: Der Kasten oben (ein Satz). Fragt die Seite alle paar Sekunden ab. */
private fun status(): JSONObject {
    val s = Geraet.seriennummer()
    val z = s?.let { runCatching { Geraet.zustand(it) }.getOrNull() }
    val st = Abgleichstand(s != null, z?.testmodus == true, z?.wartet == true, arbeit.geaendert.size, arbeit.gigsGeaendert.size,
        NeueSongs.plan(musikVergleich()), arbeit.geholtAm, z?.frei)
    return JSONObject().put("art", st.art).put("satz", st.satz()).put("kann", st.kann).put("offen", arbeit.offen())
}

/**
 * 11.12.: Der eine Knopf „Abgleichen“. Holt frisch (was Jan am Mudita eingestellt hat, bleibt),
 * kopiert neue und neu exportierte Musikdateien, schickt die Änderungen von hier, holt TrikTrak
 * nach vorn, falls es die Sendung nicht von selbst übernimmt, und holt danach den neuen Stand.
 */
private fun abgleichen(): JSONObject {
    val s = Geraet.seriennummer() ?: throw Fehler("Kein Mudita gefunden. Bitte per USB-Kabel anschließen und entsperren.")
    val z = Geraet.zustand(s)
    if (z.testmodus) throw Fehler(Abgleichstand.TESTMODUS)
    if (z.wartet) {
        Geraet.trikTrakOeffnen()
        if (!Geraet.wartenBisUebernommen(20)) throw Fehler("Auf dem Mudita wartet noch eine ältere Sendung, und TrikTrak übernimmt sie gerade nicht. $HAENGT")
    }
    arbeit.vomGeraet(Geraet.bestandLesen())
    val plan = NeueSongs.plan(musikVergleich())
    if (arbeit.offen() == 0 && !plan.einlesen)
        return liste().put("gesendet", listOfNotNull(konfliktMeldung(), "Alles gleich: Der Mudita hat schon alles, und hier ist sein neuester Stand.").joinToString(" "))
    val ordner = NeueSongs.muditaOrdner(arbeit.bestand)
    // 1.1.2027: erst sehen, ob alles draufpasst, statt mittendrin mit halben Dateien stecken zu bleiben.
    val dateien = plan.kopieren.map { File(NeueSongs.laptopOrdner, it) }
    NeueSongs.platzFehlt(dateien.sumOf { it.length() }, Geraet.frei())?.let { throw Fehler(it) }
    NeueSongs.wirdGeschrieben(dateien).firstOrNull()?.let {
        throw Fehler("„${it.nameWithoutExtension}“ wird gerade noch geschrieben. Bitte den Export abwarten und dann noch einmal „Abgleichen“. Es wurde nichts gesendet.")
    }
    for (f in dateien) Geraet.musikKopieren(f, ordner)
    return sendenAlles(neuSuchen = plan.einlesen, neueSongs = plan.neu.size)
}

private const val HAENGT = "Ist der Mudita entsperrt? Läuft gerade ein Song oder ist eine Bearbeiten-Seite offen? Dann kurz zurück zur Liste und noch einmal „Abgleichen“."

/**
 * Geänderte Songs und Gigs senden, bei [neuSuchen] dazu der Auftrag, den Musikordner neu zu lesen
 * (B12). B11: Erst frisch holen. Gigs, die inzwischen am Mudita geändert wurden, bleiben dort
 * (Regel "Mudita schützen") und gehen gar nicht erst mit. [neueSongs] = so viele Songs kommen
 * beim Neu-Einlesen dazu (darauf wartet die Werkstatt beim Holen danach).
 */
private fun sendenAlles(neuSuchen: Boolean, neueSongs: Int = 0): JSONObject {
    frischHolen()
    if (arbeit.offen() == 0 && !neuSuchen) return liste().put("gesendet", konfliktMeldung() ?: "Alles gleich: Der Mudita hat schon alles.")
    val n = arbeit.geaendert.size
    val g = arbeit.gigsGeaendert.size
    val vorher = arbeit.bestand.songs.map { it.id }.toSet()
    val inhalt = JSONObject(arbeit.zumSenden()).apply { if (neuSuchen) put("neuSuchen", true) }.toString()
    var angekommen = Geraet.senden(inhalt, if (g > 0 || neuSuchen) Geraet.GIGS_AB else Geraet.EINGANG_AB)
    // 11.12.: Übernimmt TrikTrak nicht von selbst (App zu oder im Hintergrund), holt die Werkstatt es nach vorn.
    if (!angekommen) { Geraet.trikTrakOeffnen(); angekommen = Geraet.wartenBisUebernommen(20) }
    arbeit.gigsGesendet(angekommen)
    // Angekommen: frisch holen, dabei fallen die übernommenen Songs aus "geändert" heraus.
    if (angekommen) arbeit.vomGeraet(if (neueSongs > 0) Geraet.bestandMitSongs(vorher.size + neueSongs) else Geraet.bestandLesen())
    if (!angekommen) return liste().put("gesendet", listOfNotNull(konfliktMeldung(),
        "Gesendet, aber TrikTrak hat es noch nicht übernommen. Es liegt auf dem Mudita bereit. $HAENGT").joinToString(" "))
    val dazu = arbeit.bestand.songs.filter { it.id !in vorher }.map { it.titel }
    val was = listOfNotNull(
        n.takeIf { it > 0 }?.let { if (it == 1) "1 geänderter Song" else "$it geänderte Songs" },
        g.takeIf { it > 0 }?.let { if (it == 1) "1 geänderter Gig" else "$it geänderte Gigs" },
        dazu.takeIf { it.isNotEmpty() }?.let { "neu in TrikTrak: ${it.joinToString(", ")}" },
        if (neuSuchen && dazu.isEmpty()) "die Musikdateien neu gelesen" else null
    ).joinToString(" · ")
    return liste().put("gesendet", listOfNotNull(konfliktMeldung(),
        "Abgeglichen. TrikTrak hat alles übernommen: $was.",
        if (n > 0) "Deine Zeiten vom Einmessen sind geblieben, wo der Text gleich blieb." else null,
        if (dazu.size < neueSongs) "Noch nicht alle neuen Songs sind zu sehen. In ein paar Sekunden noch einmal „Abgleichen“." else null
    ).joinToString(" "))
}

private fun konfliktMeldung(): String? = arbeit.konflikteNehmen().takeIf { it.isNotEmpty() }?.let {
    "Nicht übernommen, weil am Mudita inzwischen geändert: ${it.joinToString(", ")}. Dort gilt der Mudita-Stand; " +
        "deine Laptop-Fassung liegt in „sicherungen“ (Datei laptop-gig-…)."
}

// ── B11: Gigs und Setlisten am Laptop ─────────────────────────────────────────

/** Alle Gigs mit Sets und Songs (für die Seite "Gigs"), dazu die Songliste zum Auswählen. */
private fun gigplan(): JSONObject = liste().apply {
    put("gigs", JSONArray(arbeit.bestand.gigs.sortedWith(compareBy({ if (it.datum <= 0) Long.MAX_VALUE else it.datum }, { it.name.lowercase() })).map { g ->
        JSONObject().put("id", g.id).put("name", g.name).put("datum", g.datum).put("autoWeiter", g.autoWeiter)
            .put("geaendert", g.id in arbeit.gigsGeaendert).put("neu", g.id < 0)
            .put("sets", JSONArray(g.sets.map { s ->
                JSONObject().put("id", s.id).put("name", s.name).put("automatik", s.automatik).put("songs", JSONArray(s.eintraege.map { e ->
                    val song = arbeit.bestand.song(e.songId)
                    JSONObject().put("id", e.songId).put("titel", song?.titel ?: "(Song fehlt)").put("dauerMs", song?.dauerMs ?: 0)
                        .put("stopp", song?.haeltAn == true).put("gespielt", e.gespielt)
                }))
            }))
    }))
    put("alleSongs", JSONArray(arbeit.bestand.songs.sortedBy { it.titel.lowercase() }.map { JSONObject().put("id", it.id).put("titel", it.titel).put("dauerMs", it.dauerMs) }))
}

/** Eine Änderung an Gigs/Sets. "tun" sagt, was; alle Änderungen laufen über [Arbeit.gigAendern]. */
private fun gigTun(k: JSONObject) {
    val tun = k.getString("tun")
    val gigId = if (k.has("gig")) k.getLong("gig") else null
    val setId = k.optLong("set", Long.MIN_VALUE)
    val songId = k.optLong("song", Long.MIN_VALUE)
    fun name(feld: String = "name") = k.optString(feld).trim().ifBlank { throw Fehler("Bitte einen Namen eingeben.") }.take(60)
    fun mitSet(g: show.jangregersen.buehne.daten.Gig, f: (show.jangregersen.buehne.daten.SetListe) -> show.jangregersen.buehne.daten.SetListe) =
        g.copy(sets = g.sets.map { if (it.id == setId) f(it) else it }).also { if (g.sets.none { it.id == setId }) throw Fehler("Dieses Set gibt es nicht mehr.") }
    fun tauschen(l: List<Any>, i: Int, r: Int): Boolean = i >= 0 && i + r in l.indices
    when (tun) {
        "neu" -> arbeit.gigAendern(null) { g, neueId -> g.copy(name = name(), datum = k.optLong("datum", 0), sets = listOf(show.jangregersen.buehne.daten.SetListe(neueId(), "Set 1"))) }
        "aendern" -> arbeit.gigAendern(gigId ?: throw Fehler("Welcher Gig?")) { g, _ ->
            g.copy(name = if (k.has("name")) name() else g.name, datum = if (k.has("datum")) k.getLong("datum") else g.datum, autoWeiter = if (k.has("autoWeiter")) k.getBoolean("autoWeiter") else g.autoWeiter)
        }
        "loeschen" -> arbeit.gigAendern(gigId ?: throw Fehler("Welcher Gig?")) { _, _ -> null }
        // 27.11.: Gig kopieren (neuer Gig, vorläufige negative Nummern, alles ungespielt).
        // Joker gibt es seit 18.12. nicht mehr (am Mudita nie benutzt).
        "kopieren" -> {
            val vorlage = arbeit.bestand.gig(gigId ?: throw Fehler("Welcher Gig?")) ?: throw Fehler("Diesen Gig gibt es nicht mehr.")
            arbeit.gigAendern(null) { g, neueId -> vorlage.kopie(g.id, name(), k.optLong("datum", 0), neueId) }
        }
        "setNeu" -> arbeit.gigAendern(gigId ?: throw Fehler("Welcher Gig?")) { g, neueId -> g.copy(sets = g.sets + show.jangregersen.buehne.daten.SetListe(neueId(), "Set ${g.sets.size + 1}")) }
        "setName" -> arbeit.gigAendern(gigId ?: throw Fehler("Welcher Gig?")) { g, _ -> mitSet(g) { it.copy(name = name()) } }
        "setLoeschen" -> arbeit.gigAendern(gigId ?: throw Fehler("Welcher Gig?")) { g, _ ->
            if (g.sets.size <= 1) throw Fehler("Ein Gig braucht mindestens ein Set.")
            g.copy(sets = g.sets.filterNot { it.id == setId })
        }
        "setSchieben" -> arbeit.gigAendern(gigId ?: throw Fehler("Welcher Gig?")) { g, _ ->
            val l = g.sets.toMutableList(); val i = l.indexOfFirst { it.id == setId }; val r = k.getInt("richtung")
            if (tauschen(l, i, r)) { val x = l[i]; l[i] = l[i + r]; l[i + r] = x }
            g.copy(sets = l)
        }
        "songHinzu" -> arbeit.gigAendern(gigId ?: throw Fehler("Welcher Gig?")) { g, _ ->
            if (arbeit.bestand.song(songId) == null) throw Fehler("Diesen Song gibt es nicht.")
            // 18.12. (wie am Mudita): ein Song steht pro Gig nur einmal, und nichts zieht um.
            mitSet(g) { s -> if (s.eintraege.any { it.songId == songId }) throw Fehler("Der Song steht schon in diesem Set.") else s }
            g.sets.firstOrNull { s -> s.eintraege.any { it.songId == songId } }?.let { throw Fehler("Der Song steht schon in „${it.name}“.") }
            g.songDazu(setId, songId)
        }
        "songWeg" -> arbeit.gigAendern(gigId ?: throw Fehler("Welcher Gig?")) { g, _ -> mitSet(g) { s -> s.copy(eintraege = s.eintraege.filterNot { it.songId == songId }) } }
        "songSchieben" -> arbeit.gigAendern(gigId ?: throw Fehler("Welcher Gig?")) { g, _ ->
            mitSet(g) { s ->
                val l = s.eintraege.toMutableList(); val i = l.indexOfFirst { it.songId == songId }
                if (k.has("nach")) {
                    // Ziehen: an Stelle "nach" (0 = ganz oben).
                    if (i >= 0) { val x = l.removeAt(i); l.add(k.getInt("nach").coerceIn(0, l.size), x) }
                } else { val r = k.getInt("richtung"); if (tauschen(l, i, r)) { val x = l[i]; l[i] = l[i + r]; l[i + r] = x } }
                s.copy(eintraege = l)
            }
        }
        // 5.12.: Schalter „Automatisch weiter“ pro Set (statt „danach weiter“ pro Song).
        "setAuto" -> arbeit.gigAendern(gigId ?: throw Fehler("Welcher Gig?")) { g, _ -> mitSet(g) { it.copy(automatik = k.getBoolean("automatik")) } }
        else -> throw Fehler("Unbekannte Gig-Änderung.")
    }
}

/** Gig-Check: pro Gig und Set, was jedem Song noch fehlt (neueste Gigs zuerst). */
private fun gigCheck(): JSONObject = JSONObject().put("gigs", JSONArray(arbeit.bestand.gigs.sortedByDescending { it.datum }.map { g ->
    JSONObject().put("name", g.name).put("datum", g.datum).put("sets", JSONArray(g.sets.map { set ->
        JSONObject().put("name", set.name).put("songs", JSONArray(set.eintraege.mapNotNull { e -> arbeit.bestand.song(e.songId) }.map { s ->
            val ab = Abschnitte.zerlegen(s.lyrics)
            val l = if (ab.isEmpty()) emptyList() else Ablauf.von(s.marken, ab)
            JSONObject().put("id", s.id).put("titel", s.titel).put("dauerMs", s.dauerMs).put("hatText", ab.isNotEmpty())
                .put("teile", l.size).put("eingemessen", l.count { it.eingemessen }).put("vorlaeufig", s.markenVorlaeufig)
                .put("geaendert", s.id in arbeit.geaendert)
                // Ungefähre Länge auf der Bühne: Song, Ansagen und stille Pause danach.
                .put("buehneMs", s.dauerMs + s.ansageVorherMs + s.ansageNachherMs + s.pauseDanach * 1000L)
        }))
    }))
}))

private fun s1Fuer(s: Song): StudioOne.S1Song? {
    val gewaehlt = arbeit.s1[s.id]
    val f = when {
        gewaehlt == "" -> null
        gewaehlt != null -> File(gewaehlt).takeIf { it.exists() }
        else -> StudioOne.passend(s.titel, s1Dateien)
    } ?: return null
    return StudioOne.lesen(f)
}

private fun zeit(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

/**
 * Jan exportiert genau den Bereich seiner Arranger-Teile: Deren Ende trifft die Länge der fertigen
 * Datei (an seinen Songs nachgemessen, meist auf 0,1 s). Weicht es deutlich ab, gehört die
 * Studio-One-Datei wohl zu einer anderen Fassung, und ihre Zeiten taugen nicht.
 */
private fun laengenHinweis(so: StudioOne.S1Song, s: Song): String {
    val ende = so.teile.maxOfOrNull { it.startMs + it.dauerMs } ?: return ""
    if (s.dauerMs <= 0 || kotlin.math.abs(ende - s.dauerMs) <= 3000) return ""
    return "Achtung: In Studio One enden die Teile bei ${zeit(ende)}, dein Track ist ${zeit(s.dauerMs)} lang. Vermutlich eine andere Fassung: Die Zeiten können falsch sein."
}

private fun songJson(id: Long): JSONObject {
    val s = arbeit.bestand.song(id)!!
    val ab = Abschnitte.zerlegen(s.lyrics)
    val l = if (ab.isEmpty()) emptyList() else Ablauf.von(s.marken, ab)
    return JSONObject().apply {
        put("id", s.id); put("titel", s.titel); put("interpret", s.interpret); put("dauerMs", s.dauerMs); put("text", s.lyrics)
        put("vorlaeufig", s.markenVorlaeufig); put("geaendert", s.id in arbeit.geaendert); put("kannZurueck", arbeit.kannZurueck(id))
        put("abschnitte", JSONArray(ab.mapIndexed { i, a ->
            JSONObject().put("name", a.name).put("art", Abschnitte.art(a.name).name).put("zeilen", JSONArray(a.zeilen)).put("imAblauf", l.count { it.abschnitt == i })
        }))
        put("ablauf", JSONArray(l.map { t ->
            JSONObject().put("abschnitt", t.abschnitt).put("startMs", t.startMs).put("getippt", if (s.markenVorlaeufig) 0 else Einmessung.getippt(ab, t).size)
        }))
        s1Fuer(s)?.let { so ->
            put("s1", JSONObject().put("datei", so.datei).put("name", File(so.datei).nameWithoutExtension).put("hinweis", listOf(so.hinweis, laengenHinweis(so, s)).filter { it.isNotBlank() }.joinToString(" "))
                .put("teile", JSONArray(so.teile.map { JSONObject().put("name", it.name).put("startMs", it.startMs).put("dauerMs", it.dauerMs) })))
        }
    }
}

/** Antwort "frage": So viele eingemessene Teile verlören ihre Zeiten. Die Seite fragt nach und ruft mit sicher=true erneut auf. */
private fun rueckfrage(verliert: Int) = JSONObject().put("frage", verliert)

private fun folge(id: Long, k: JSONObject): JSONObject {
    val s = arbeit.bestand.song(id)!!
    val ab = Abschnitte.zerlegen(s.lyrics)
    val alt = Ablauf.von(s.marken, ab)
    val f = k.getJSONArray("folge").let { a -> (0 until a.length()).map { a.getInt(it) } }
    if (f.isEmpty()) throw Fehler("Ein Teil muss im Ablauf bleiben.")
    if (f.any { it != Ablauf.INSTRUMENTAL && it !in ab.indices }) throw Fehler("Diesen Textteil gibt es nicht.")
    val verliert = if (s.markenVorlaeufig) 0 else Abgleich.verliertZeiten(alt, f)
    if (verliert > 0 && !k.optBoolean("sicher")) return rueckfrage(verliert)
    val neu = Abgleich.folgeSetzen(alt, f)
    arbeit.aendern(id) { it.copy(marken = Ablauf.schreiben(neu), markenVorlaeufig = it.markenVorlaeufig && Ablauf.hatZeiten(neu)) }
    return songJson(id)
}

/**
 * Anderer Text für denselben Platz im Ablauf (z. B. der Vorschlag hat die falsche Strophe gewählt).
 * Der Anfang des Teils auf dem Track bleibt, nur seine getippten Zeilen gelten nicht mehr.
 */
private fun tauschen(id: Long, k: JSONObject): JSONObject {
    val s = arbeit.bestand.song(id)!!
    val ab = Abschnitte.zerlegen(s.lyrics)
    val alt = Ablauf.von(s.marken, ab)
    val pos = k.getInt("pos")
    val a = k.getInt("abschnitt")
    if (pos !in alt.indices || (a != Ablauf.INSTRUMENTAL && a !in ab.indices)) throw Fehler("Diesen Teil gibt es nicht.")
    if (!s.markenVorlaeufig && alt[pos].zeilenMs.size > 1 && !k.optBoolean("sicher")) return rueckfrage(1)
    val neu = alt.toMutableList().also { it[pos] = Teil(a, alt[pos].startMs) }
    arbeit.aendern(id) { it.copy(marken = Ablauf.schreiben(neu)) }
    return songJson(id)
}

/** Umbau am Text, der die Nummern der Abschnitte ändert: neuer Text, neuer Ablauf, ab welcher Stelle Zeiten wegfallen. */
private fun umbau(id: Long, k: JSONObject, f: (Song, List<show.jangregersen.buehne.lyrics.Abschnitt>, List<Teil>) -> Triple<String, List<Teil>, Int>): JSONObject {
    val s = arbeit.bestand.song(id)!!
    val ab = Abschnitte.zerlegen(s.lyrics)
    val alt = Ablauf.von(s.marken, ab)
    val (text, neu, ab0) = f(s, ab, alt)
    val stelle = if (ab0 < 0) neu.size else ab0
    val verliert = if (s.markenVorlaeufig) 0 else alt.drop(stelle).count { it.eingemessen }
    if (verliert > 0 && !k.optBoolean("sicher")) return rueckfrage(verliert)
    val ohne = Ablauf.abHierOhneZeit(neu, stelle)
    arbeit.aendern(id) { it.copy(lyrics = text, marken = Ablauf.schreiben(ohne), markenVorlaeufig = it.markenVorlaeufig && Ablauf.hatZeiten(ohne)) }
    return songJson(id)
}

private fun s1Vorschlag(id: Long, k: JSONObject): JSONObject {
    val s = arbeit.bestand.song(id)!!
    val ab = Abschnitte.zerlegen(s.lyrics)
    if (ab.isEmpty()) throw Fehler("Erst braucht der Song einen Text.")
    val so = s1Fuer(s) ?: throw Fehler("Zu diesem Song ist keine Studio-One-Datei gewählt.")
    if (so.teile.isEmpty()) throw Fehler("In der Studio-One-Datei stehen keine benannten Teile.")
    val verliert = if (s.markenVorlaeufig) 0 else Ablauf.von(s.marken, ab).count { it.eingemessen }
    if (verliert > 0 && !k.optBoolean("sicher")) return rueckfrage(verliert)
    val neu = Vorschlag.ablauf(ab, so.teile)
    // Die Zeiten kommen aus Studio One, nicht von Jans Tippen: als "vorläufig" merken.
    arbeit.aendern(id) { it.copy(marken = Ablauf.schreiben(neu), markenVorlaeufig = true) }
    return songJson(id)
}
