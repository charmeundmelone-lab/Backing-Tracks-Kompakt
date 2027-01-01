package show.jangregersen.werkstatt

import org.json.JSONArray
import org.json.JSONObject
import show.jangregersen.buehne.daten.Bestand
import show.jangregersen.buehne.daten.BestandJson
import show.jangregersen.buehne.daten.Gig
import show.jangregersen.buehne.daten.GigAbgleich
import show.jangregersen.buehne.daten.SichereDatei
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.songAendern
import show.jangregersen.buehne.lyrics.Abgleich
import show.jangregersen.buehne.lyrics.Abschnitt
import show.jangregersen.buehne.lyrics.Abschnitte
import java.io.File
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class Fehler(val meldung: String) : Exception(meldung)

/**
 * Die Arbeitskopie auf dem Laptop: derselbe Bestand wie auf dem Kompakt (`bestand.json`), dazu
 * was nur der Laptop wissen muss (welche Songs hier geändert wurden, welche Studio-One-Datei zu
 * welchem Song gehört). Vor jedem Überschreiben wird eine Sicherung abgelegt.
 */
class Arbeit(private val ordner: File) {
    private val datei = File(ordner, "bestand.json")
    private val sicher = SichereDatei(datei)
    private val zustand = SichereDatei(File(ordner, "zustand.json"))
    private val sicherungen = File(ordner, "sicherungen")

    var bestand: Bestand = Bestand(); private set
    /** Songs, deren Text oder Teile am Laptop geändert und noch nicht zum Kompakt gesendet wurden. */
    val geaendert = sortedSetOf<Long>()
    /** Song → Studio-One-Datei, von Jan gewählt ("" = bewusst keine). */
    val s1 = mutableMapOf<Long, String>()
    var geholtAm: Long = 0; private set
    private val verlauf = mutableMapOf<Long, ArrayDeque<Song>>()

    /**
     * B11: Gigs, die am Laptop geändert und noch nicht beim Mudita angekommen sind. Wert = Abdruck
     * des Mudita-Stands, auf dem die Änderung beruht (null = am Laptop neu angelegt). Danach
     * entscheidet der Mudita: Hat er den Gig inzwischen selbst geändert, bleibt seiner.
     */
    val gigsGeaendert = sortedMapOf<Long, String?>()
    /** Gesendet, aber vom Mudita noch nicht übernommen (eingang.json liegt dort noch): die Fassung, die dort liegt (null = am Laptop gelöscht). */
    val gigsGesendet = sortedMapOf<Long, Gig?>()
    /** Was [zumSenden] zuletzt herausgegeben hat. Während das unterwegs ist, kann Jan schon weiterbauen. */
    private var unterwegs: Map<Long, Gig?> = emptyMap()
    /**
     * Nicht übernommene Laptop-Gigs (Mudita war geändert), die Jan noch nicht gemeldet sind. Ein „Abgleichen“ holt bis zu
     * dreimal: Bis 1.1.2027 zählte nur das letzte Mal, mit neuen Songs im Ordner ging die Meldung deshalb verloren.
     */
    var gigKonflikte: List<String> = emptyList(); private set
    fun konflikteNehmen(): List<String> = gigKonflikte.also { gigKonflikte = emptyList() }

    /**
     * 15.11. (Jans Wunsch "Was ich am Mudita einstelle, bleibt"): Songdaten eines offenen Songs so,
     * wie sie vom Mudita kamen, als die Laptop-Änderung begann. Beim Holen gilt pro Feld: am Laptop
     * gegenüber dieser Basis geändert → Laptop, sonst → Mudita. So überschreibt ein am Laptop nur
     * im Text geänderter Song nicht mehr Kapo, Tonart, BPM, Tempo oder Titel vom Mudita.
     * [text] (1.1.2027) ist dasselbe für Text, Teile und Zeiten zusammen: Hat der Laptop nur den Kapo geändert, bleibt
     * ein Song, den Jan inzwischen am Mudita neu eingemessen hat, wie er dort ist. null = älterer Stand, da gilt der Laptop.
     */
    data class Songdaten(val titel: String, val tonart: String, val kapo: Int, val bpm: Int, val tempo: Int, val text: String? = null) {
        constructor(s: Song) : this(s.titel, s.tonart, s.kapo, s.bpm, s.tempo, textAbdruck(s))
    }
    val songBasis = sortedMapOf<Long, Songdaten>()

    init {
        ordner.mkdirs()
        val da = sicher.laden { BestandJson.ausJson(JSONObject(it)) }?.also { bestand = it }
        zustand.laden { JSONObject(it) }?.let { o -> runCatching {
            o.optJSONArray("geaendert")?.let { a -> (0 until a.length()).forEach { geaendert += a.getLong(it) } }
            o.optJSONObject("s1")?.let { m -> m.keys().forEach { k -> s1[k.toLong()] = m.getString(k) } }
            o.optJSONObject("gigsGeaendert")?.let { m -> m.keys().forEach { k -> gigsGeaendert[k.toLong()] = if (m.isNull(k)) null else m.getString(k) } }
            // Bis 1.1.2027 standen hier nur die Nummern.
            o.optJSONArray("gigsGesendet")?.let { a -> (0 until a.length()).forEach { gigsGesendet[a.getLong(it)] = bestand.gig(a.getLong(it)) } }
            o.optJSONObject("gigsGesendet")?.let { m -> m.keys().forEach { k -> gigsGesendet[k.toLong()] = if (m.isNull(k)) null else BestandJson.ausJson(m.getJSONObject(k)).gigs.firstOrNull() } }
            o.optJSONObject("songBasis")?.let { m ->
                m.keys().forEach { k ->
                    val x = m.getJSONObject(k)
                    songBasis[k.toLong()] = Songdaten(x.optString("titel"), x.optString("tonart"), x.optInt("kapo"), x.optInt("bpm"), x.optInt("tempo"), x.optString("text").ifEmpty { null })
                }
            }
            geholtAm = o.optLong("geholtAm")
        } }
        // Ohne lesbaren Bestand ist hier nichts mehr offen (1.1.2027): Ein Gig, der fehlt, hieße sonst „am Laptop gelöscht“,
        // und „Abgleichen“ löschte ihn auf dem Mudita. So bringt der Mudita einfach alles frisch.
        if (da == null) { geaendert.clear(); gigsGeaendert.clear(); gigsGesendet.clear(); songBasis.clear() }
    }

    /** Unter Windows hält der Virenscanner eine Datei manchmal kurz fest, dann klappt es beim nächsten Mal. */
    private fun ablegen(ziel: SichereDatei, text: String) {
        repeat(10) { if (ziel.schreiben(text)) return; Thread.sleep(100) }
        throw Fehler("Das ließ sich auf dem Laptop nicht speichern. Ist auf C: noch Platz?")
    }

    /** Erst, was offen ist, dann der Bestand: Endet die Werkstatt dazwischen, ist höchstens etwas zu viel als offen vermerkt. */
    @Synchronized
    private fun speichern() {
        ablegen(zustand, JSONObject().apply {
            put("geaendert", JSONArray(geaendert.toList()))
            put("s1", JSONObject().apply { s1.forEach { (k, v) -> put(k.toString(), v) } })
            put("gigsGeaendert", JSONObject().apply { gigsGeaendert.forEach { (k, v) -> put(k.toString(), v ?: JSONObject.NULL) } })
            put("gigsGesendet", JSONObject().apply { gigsGesendet.forEach { (k, g) -> put(k.toString(), g?.let { BestandJson.alsJson(Bestand(gigs = listOf(it))) } ?: JSONObject.NULL) } })
            put("songBasis", JSONObject().apply {
                songBasis.forEach { (k, d) -> put(k.toString(), JSONObject().put("titel", d.titel).put("tonart", d.tonart).put("kapo", d.kapo).put("bpm", d.bpm).put("tempo", d.tempo).put("text", d.text ?: "")) }
            })
            put("geholtAm", geholtAm)
        }.toString(1))
        ablegen(sicher, BestandJson.alsJson(bestand).toString())
    }

    private fun stempel() = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))

    /**
     * Es bleiben die neuesten [behalten] und dazu der letzte Stand jedes Tages (1.1.2027: 60 Kopien im 5-Minuten-Takt
     * reichten nur fünf Stunden zurück). Von Hand benannte Kopien, also ohne Zeitstempel, werden nie gelöscht.
     */
    private fun aufraeumen(vorsilbe: String, behalten: Int) {
        val muster = Regex(Regex.escape(vorsilbe) + "(\\d{8})-\\d{6}\\.json")
        val alle = sicherungen.listFiles()?.mapNotNull { f -> muster.matchEntire(f.name)?.let { f to it.groupValues[1] } }?.sortedByDescending { it.first.name } ?: return
        val letzteProTag = alle.distinctBy { it.second }.toSet()
        alle.drop(behalten).filter { it !in letzteProTag }.forEach { it.first.delete() }
    }

    private fun sichern() {
        if (!datei.exists()) return
        sicherungen.mkdirs()
        datei.copyTo(File(sicherungen, "bestand-" + stempel() + ".json"), overwrite = true)
        aufraeumen("bestand-", 40)
    }

    /** Genaue Kopie dessen, was auf dem Mudita lag (für "Mudita wiederherstellen"). Gleicher Stand wie zuletzt: keine neue Datei. */
    private fun muditaSichern(json: String) {
        sicherungen.mkdirs()
        val letzte = muditaSicherungen().firstOrNull()
        if (letzte != null && letzte.readText() == json) return
        File(sicherungen, "mudita-" + stempel() + ".json").writeText(json)
        aufraeumen("mudita-", 60)
    }

    /** Kopien vom Mudita, neueste zuerst, nach dem Zeitstempel im Namen. Sonst stünde „mudita-vor-…“ immer oben und jeder Stand sähe wie neu aus. */
    fun muditaSicherungen(): List<File> =
        sicherungen.listFiles { f -> f.name.startsWith("mudita-") && f.name.endsWith(".json") }
            ?.sortedByDescending { Regex("\\d{8}-\\d{6}").find(it.name)?.value ?: "" } ?: emptyList()

    /**
     * Frischer Stand vom Kompakt. Was hier am Laptop an Text und Teilen geändert und noch nicht
     * gesendet wurde, bleibt erhalten (wird auf den neuen Stand gelegt).
     */
    @Synchronized
    fun vomGeraet(json: String, eingangOffen: Boolean = false) {
        var neu = try { BestandJson.ausJson(JSONObject(json)) } catch (e: Exception) { throw Fehler("Die Daten vom Mudita sind nicht lesbar. Es wurde nichts geändert.") }
        if (neu.songs.isEmpty() && bestand.songs.isNotEmpty()) throw Fehler("Der Mudita meldet gar keine Songs. Das sieht falsch aus, es wurde nichts geändert. Falls er wirklich Daten verloren hat: oben „Sicherungen“.")
        muditaSichern(json)
        sichern()
        geaendert.retainAll(neu.songs.map { it.id }.toSet())
        // Hat der Mudita den Laptop-Stand schon (gesendet und übernommen), gilt der Song nicht mehr als offen.
        val angekommen = mutableSetOf<Long>()
        for (id in geaendert) {
            val roh = bestand.song(id) ?: continue
            val dort = neu.song(id) ?: continue
            // Ohne Basis (offen seit vor dem 15.11.): Songdaten gelten als am Laptop unverändert, sein Text als geändert.
            val basis = songBasis[id] ?: Songdaten(roh).copy(text = null)
            val (hier, neueBasis) = songdatenMischen(roh, dort, basis)
            songBasis[id] = neueBasis
            val zusammen = Abgleich.textUndTeile(dort, hier)
            if (zusammen == dort) angekommen += id else neu = neu.songAendern(id) { zusammen }
        }
        geaendert.removeAll(angekommen)
        songBasis.keys.retainAll(geaendert)
        neu = gigsDarauflegen(neu, eingangOffen)
        bestand = neu
        verlauf.clear()
        geholtAm = System.currentTimeMillis()
        speichern()
    }

    /** Ändert einen Song (Text, Teile, Tonart, Kapo). Der Stand davor bleibt für "Rückgängig" erhalten. */
    @Synchronized
    fun aendern(id: Long, f: (Song) -> Song): Boolean {
        val alt = bestand.song(id) ?: throw Fehler("Diesen Song gibt es nicht mehr.")
        val neu = f(alt)
        if (neu == alt) return false
        verlauf.getOrPut(id) { ArrayDeque() }.apply { addLast(alt); if (size > 50) removeFirst() }
        bestand = bestand.songAendern(id) { neu }
        if (id !in geaendert || id !in songBasis) songBasis[id] = Songdaten(alt)
        geaendert += id
        speichern()
        return true
    }

    /**
     * B11: Die offenen Laptop-Gigs auf den frischen Mudita-Stand legen. Regel "Mudita schützen":
     * Hat der Mudita einen Gig seit der Laptop-Änderung selbst geändert (oder gelöscht), gilt
     * seiner; der Laptop-Stand landet als Datei in `sicherungen/` und in [gigKonflikte].
     * Liegt eine gesendete Datei noch unübernommen auf dem Mudita ([eingangOffen]), bleibt der
     * Laptop-Stand einfach stehen. Ist sie übernommen, sind die gesendeten Gigs erledigt ([uebernommen]).
     */
    private fun gigsDarauflegen(mudita: Bestand, eingangOffen: Boolean): Bestand {
        if (!eingangOffen) { gigsGesendet.forEach { (id, gesendet) -> uebernommen(id, gesendet, mudita) }; gigsGesendet.clear() }
        var neu = mudita
        val konflikte = mutableListOf<String>()
        for ((id, basis) in gigsGeaendert.toList()) {
            val hier = bestand.gig(id)
            val dort = neu.gig(id)
            val wartet = id in gigsGesendet
            if (!wartet && hier != null && dort != null && GigAbgleich.abdruck(hier) == GigAbgleich.abdruck(dort)) { gigsGeaendert.remove(id); continue }
            if (!wartet && GigAbgleich.hindernis(neu, GigAbgleich.Aenderung(id, hier, basis)) != null) {
                sicherungen.mkdirs()
                hier?.let { File(sicherungen, "laptop-gig-${stempel()}-$id.json").writeText(BestandJson.alsJson(Bestand(gigs = listOf(it))).toString(1)) }
                konflikte += "„${hier?.name ?: dort?.name ?: "Gig"}“"
                gigsGeaendert.remove(id)
                continue
            }
            neu = when {
                hier == null -> neu.copy(gigs = neu.gigs.filterNot { it.id == id })
                dort == null -> neu.copy(gigs = neu.gigs + hier)
                // gespielt-Haken zeigt der Laptop so, wie der Mudita sie hat.
                else -> {
                    val gespielt = GigAbgleich.gespielt(dort)
                    val mitHaken = hier.copy(sets = hier.sets.map { s -> s.copy(eintraege = s.eintraege.map { it.copy(gespielt = it.songId in gespielt) }) })
                    neu.copy(gigs = neu.gigs.map { if (it.id == id) mitHaken else it })
                }
            }
        }
        gigKonflikte = (gigKonflikte + konflikte).distinct()
        return neu
    }

    /**
     * Der Mudita hat [gesendet] übernommen. Blieb der Gig hier seitdem gleich, ist er erledigt. Hat Jan am Laptop
     * weitergebaut, geht das beim nächsten Abgleichen mit (bis 1.1.2027 ging es still verloren): Seine neue Fassung
     * beruht jetzt auf dem, was der Mudita hat. Für neue Gigs und Sets hat der Mudita dabei echte Nummern vergeben,
     * die gelten dann auch hier. Hat er den Gig schon selbst weiter geändert, meldet [gigsDarauflegen] den Konflikt.
     */
    private fun uebernommen(id: Long, gesendet: Gig?, mudita: Bestand) {
        val hier = bestand.gig(id)
        if (id !in gigsGeaendert || gesendet == null || gleich(hier, gesendet)) { gigsGeaendert.remove(id); return }
        fun ohneNummern(g: Gig) = GigAbgleich.abdruck(g.copy(sets = g.sets.map { it.copy(id = 0) }))
        val dort = (if (id > 0) mudita.gig(id) else mudita.gigs.firstOrNull { bestand.gig(it.id) == null && ohneNummern(it) == ohneNummern(gesendet) })
            ?.takeIf { ohneNummern(it) == ohneNummern(gesendet) }
        if (dort == null) {
            // Nicht zu finden: Ein neuer Gig bleibt neu, ein hier wieder gelöschter ist erledigt.
            if (id > 0) gigsGeaendert[id] = GigAbgleich.abdruck(gesendet) else if (hier == null) gigsGeaendert.remove(id)
            return
        }
        val echt = gesendet.sets.map { it.id }.zip(dort.sets.map { it.id }).toMap()
        bestand = bestand.copy(gigs = bestand.gigs.map { g -> if (g.id != id) g else g.copy(id = dort.id, sets = g.sets.map { it.copy(id = echt[it.id] ?: it.id) }) })
        gigsGeaendert.remove(id)
        gigsGeaendert[dort.id] = GigAbgleich.abdruck(dort)
    }

    /** Neue vorläufige Nummer für einen am Laptop angelegten Gig oder ein Set (negativ, der Mudita vergibt die echte). */
    private fun vorlaeufigeId(): Long =
        // Auch die Nummern, die schon zum Mudita unterwegs sind: Ein zweiter neuer Gig hieße sonst wie der erste.
        (bestand.gigs + gigsGesendet.values.filterNotNull() + unterwegs.values.filterNotNull()).flatMap { g -> g.sets.map { it.id } + g.id }.plus(0L).min() - 1

    /**
     * Ändert einen Gig am Laptop. [gigId] null = neuen anlegen. [f] bekommt den Gig (bzw. einen
     * leeren neuen) und eine Quelle für vorläufige Nummern; Rückgabe null = Gig löschen.
     * Ergebnis: Nummer des Gigs (bei neuem die vorläufige).
     */
    @Synchronized
    fun gigAendern(gigId: Long?, f: (Gig, () -> Long) -> Gig?): Long {
        val alt = gigId?.let { bestand.gig(it) ?: throw Fehler("Diesen Gig gibt es nicht mehr.") }
        val id = gigId ?: vorlaeufigeId()
        var naechste = minOf(vorlaeufigeId(), id - 1)
        val neu = f(alt ?: Gig(id, "Neuer Gig"), { naechste-- })
        if (neu == alt) return id
        if (id !in gigsGeaendert) gigsGeaendert[id] = alt?.let { GigAbgleich.abdruck(it) }
        bestand = when {
            neu == null -> bestand.copy(gigs = bestand.gigs.filterNot { it.id == id })
            alt == null -> bestand.copy(gigs = bestand.gigs + neu.copy(id = id))
            else -> bestand.copy(gigs = bestand.gigs.map { if (it.id == id) neu.copy(id = id) else it })
        }
        // Am Laptop angelegt und wieder gelöscht: dann gibt es nichts zu senden. Außer er liegt schon beim Mudita.
        if (neu == null && gigsGeaendert[id] == null && id !in gigsGesendet) gigsGeaendert.remove(id)
        speichern()
        return id
    }

    /** Was „Abgleichen“ zum Mudita schickt: geänderte Songs plus geänderte Gigs. */
    fun offen(): Int = geaendert.size + gigsGeaendert.size

    /** Inhalt für `eingang.json`: alle hier geänderten, noch nicht angekommenen Songs und Gigs. */
    @Synchronized
    fun zumSenden(): String {
        unterwegs = gigsGeaendert.keys.associateWith { bestand.gig(it) }
        return BestandJson.eingangJson(
            geaendert.mapNotNull { bestand.song(it) },
            gigsGeaendert.map { (id, basis) -> GigAbgleich.Aenderung(id, bestand.gig(id), basis) }
        ).toString()
    }

    /** Nach dem Senden: Was [zumSenden] herausgab, wartet jetzt auf dem Mudita oder ist schon [uebernommen]. Woran Jan inzwischen weitergebaut hat, bleibt offen. */
    @Synchronized
    fun gigsGesendet(uebernommen: Boolean) {
        gigsGesendet.putAll(unterwegs)
        unterwegs = emptyMap()
        if (uebernommen) gigsGesendet.filter { (id, gesendet) -> gleich(bestand.gig(id), gesendet) }.keys.forEach { gigsGeaendert.remove(it); gigsGesendet.remove(it) }
        speichern()
    }

    /** Derselbe Gig, abgesehen von den Haken? */
    private fun gleich(a: Gig?, b: Gig?) = a?.let { GigAbgleich.abdruck(it) } == b?.let { GigAbgleich.abdruck(it) }

    fun kannZurueck(id: Long) = verlauf[id]?.isNotEmpty() == true

    @Synchronized
    fun zurueck(id: Long): Boolean {
        val alt = verlauf[id]?.removeLastOrNull() ?: return false
        bestand = bestand.songAendern(id) { alt }
        speichern()
        return true
    }

    @Synchronized
    fun s1Setzen(id: Long, pfad: String) { s1[id] = pfad; speichern() }
}

/** Abdruck von Text, Teilen und Zeiten eines Songs. Gleicher Abdruck = am Laptop nichts davon geändert. */
private fun textAbdruck(s: Song): String =
    MessageDigest.getInstance("SHA-256").digest(listOf(s.lyrics, s.marken, s.markenVorlaeufig, s.zeilenZeiten, s.originalMs).toString().toByteArray())
        .joinToString("") { "%02x".format(it) }

/**
 * Songdaten pro Feld mischen: am Laptop gegenüber [basis] geändert → Laptop ([hier]), sonst der
 * Mudita ([dort]). Ergebnis: Laptop-Song mit gemischten Songdaten und die neue Basis (für
 * unveränderte Felder der Mudita-Wert, damit spätere Mudita-Änderungen weiter durchkommen).
 */
fun songdatenMischen(hier: Song, dort: Song, basis: Arbeit.Songdaten): Pair<Song, Arbeit.Songdaten> {
    fun <T> feld(h: T, b: T, d: T) = if (h != b) h else d
    val titel = feld(hier.titel, basis.titel, dort.titel)
    val tonart = feld(hier.tonart, basis.tonart, dort.tonart)
    val kapo = feld(hier.kapo, basis.kapo, dort.kapo)
    val bpm = feld(hier.bpm, basis.bpm, dort.bpm)
    val tempo = feld(hier.tempo, basis.tempo, dort.tempo)
    val neueBasis = Arbeit.Songdaten(
        if (hier.titel != basis.titel) basis.titel else dort.titel,
        if (hier.tonart != basis.tonart) basis.tonart else dort.tonart,
        if (hier.kapo != basis.kapo) basis.kapo else dort.kapo,
        if (hier.bpm != basis.bpm) basis.bpm else dort.bpm,
        if (hier.tempo != basis.tempo) basis.tempo else dort.tempo,
        if (basis.text != textAbdruck(hier)) basis.text else textAbdruck(dort)
    )
    // Text, Teile und Zeiten gehören zusammen: entweder alles vom Laptop oder alles vom Mudita.
    val text = if (basis.text != textAbdruck(hier)) hier else dort
    return hier.copy(
        titel = titel, tonart = tonart, kapo = kapo, bpm = bpm, tempo = tempo,
        lyrics = text.lyrics, marken = text.marken, markenVorlaeufig = text.markenVorlaeufig, zeilenZeiten = text.zeilenZeiten, originalMs = text.originalMs
    ) to neueBasis
}

/** Text-Umbauten, die es nur am Laptop gibt. */
object Texte {
    /**
     * Teilt Abschnitt [a] vor seiner Textzeile [zeile] (0 = erste Zeile; Leerzeilen zählen nicht).
     * Der neue zweite Abschnitt bekommt zunächst denselben Namen.
     */
    fun teilen(text: String, a: Int, zeile: Int): String {
        val l = Abschnitte.zerlegen(text).toMutableList()
        val ab = l.getOrNull(a) ?: return text
        var n = 0
        var schnitt = -1
        ab.zeilen.forEachIndexed { i, z -> if (z.isNotBlank()) { if (n == zeile) schnitt = i; n++ } }
        if (schnitt <= 0) return text
        l[a] = ab.copy(zeilen = ab.zeilen.take(schnitt).dropLastWhile { it.isBlank() })
        l.add(a + 1, Abschnitt(ab.name, ab.zeilen.drop(schnitt)))
        return Abschnitte.zusammensetzen(l)
    }
}
