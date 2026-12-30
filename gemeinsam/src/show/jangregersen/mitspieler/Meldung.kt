package show.jangregersen.mitspieler

import org.json.JSONArray
import org.json.JSONObject

/**
 * Was TrikTrak (Mudita) an die Mitspieler-Anzeige (zweites Handy) schickt. Diese Datei benutzen beide
 * Apps, sie enthält nichts von Android außer org.json.
 *
 * Ablauf im selben WLAN: Die Anzeige sucht den Mudita auf [Funk.PORT] und verbindet sich. TrikTrak
 * schickt zuerst [Funk.GRUSS], danach je eine Zeile JSON: „liste“ (Setliste, nur bei Änderung) und
 * „stand“ (was gerade passiert, bei jeder Änderung, sonst alle paar Sekunden als Lebenszeichen). Nach jeder Zeile
 * antwortet die Anzeige [Funk.OK]. Einziger Wunsch, den sie äußern kann: die Tonart eines Songs
 * eintragen ([Wunsch], jederzeit als eigene Zeile). Auf die Wiedergabe hat sie keinen Einfluss.
 *
 * Genaue Zeit (30.12.): Trägt eine Zeile die Uhrzeit des Mudita („uhr“), antwortet die Anzeige mit einer
 * [Quittung]. Daraus rechnet TrikTrak den Versatz der Uhren aus ([Uhrenabgleich]) und schickt zum Stand
 * dazu, wann er galt („am“, nach der Uhr der Anzeige). Eine Zeile „uhr“ ist nur dafür da. Fehlen die
 * Felder, gilt wie früher der Moment der Ankunft.
 */
object Funk {
    const val PORT = 47820
    const val GRUSS = "TRIKTRAK 1"
    const val OK = "ok"
    /**
     * Spätestens nach dieser Zeit schickt TrikTrak wieder einen Stand. Selten, das spart Akku: Die Zeit
     * zählt die Anzeige selbst, und jede Änderung kommt sofort.
     */
    const val TAKT_MS = 3000L
    /** So lange darf es still sein, bevor eine Seite die Verbindung aufgibt. */
    const val STILLE_MS = 8000
    /** Vorfahrt im WLAN, wie bei einem Telefongespräch („Expedited Forwarding“). */
    const val VORRANG = 0xB8
}

/**
 * Antwort der Anzeige mit Uhrzeiten: [raus] kommt unverändert aus der Zeile zurück (Uhr des Mudita), [da] und
 * [zurueck] sind ihre eigene Uhr bei Ankunft und Antwort.
 */
data class Quittung(val raus: Long, val da: Long, val zurueck: Long) {
    fun zeile(): String = "${Funk.OK} $raus $da $zurueck"

    companion object {
        fun lesen(t: String): Quittung? {
            val w = t.trim().split(" ")
            if (w.size != 4 || w[0] != Funk.OK) return null
            return Quittung(w[1].toLongOrNull() ?: return null, w[2].toLongOrNull() ?: return null, w[3].toLongOrNull() ?: return null)
        }
    }
}

data class Lied(
    val id: Long,
    val titel: String,
    val interpret: String = "",
    val tonart: String = "",
    val bpm: Int = 0,
    val dauerMs: Long = 0,
    val notiz: String = "",
    val gespielt: Boolean = false,
    /** Bund, in dem Jan den Kapo hat (0 = ohne). Die Tonart ist immer die klingende. */
    val kapo: Int = 0,
)

/**
 * „Song [id] steht in [neu]“, vom zweiten Handy eingetragen (30.12.). [alt] ist, was dort vorher zu
 * sehen war: Hat Jan die Tonart inzwischen selbst geändert, gilt seine, der Wunsch verfällt.
 */
data class Wunsch(val id: Long, val alt: String, val neu: String) {
    /** „tonart <id> <alt> <neu>“, Tonarten URL-kodiert, damit Leerzeichen und ♯ heil ankommen. */
    fun zeile(): String = "$WORT $id ${kodiert(alt)} ${kodiert(neu)}"

    companion object {
        private const val WORT = "tonart"
        /** Länger ist keine Tonart. */
        const val MAX_TONART = 12
        /** Länger wird keine gültige Zeile (auch wenn jedes Zeichen kodiert ist). */
        const val MAX_ZEILE = 260

        private fun kodiert(t: String) = "=" + java.net.URLEncoder.encode(t, "UTF-8")
        private fun roh(t: String): String? =
            if (!t.startsWith("=")) null else runCatching { java.net.URLDecoder.decode(t.drop(1), "UTF-8") }.getOrNull()

        /** null = keine gültige Zeile. */
        fun lesen(zeile: String): Wunsch? {
            val w = zeile.trim().split(' ')
            if (w.size != 4 || w[0] != WORT) return null
            val id = w[1].toLongOrNull() ?: return null
            val alt = roh(w[2]) ?: return null
            val neu = roh(w[3])?.trim() ?: return null
            if (neu.length > MAX_TONART || neu.any { it.isISOControl() }) return null
            return Wunsch(id, alt, neu)
        }
    }
}

data class SetInfo(val id: Long, val name: String, val lieder: List<Lied>)

data class SongTeil(val name: String, val startMs: Long)

/** [archiv] = alle Songs in TrikTrak, A–Z, zum Eintragen der Tonarten. */
data class Liste(val gig: String, val sets: List<SetInfo>, val archiv: List<Lied> = emptyList())

enum class Lage {
    /** Kein Song gewählt. */
    LEER,
    /** Song liegt bereit, noch nicht gestartet. */
    BEREIT,
    LAEUFT,
    /** Mitten im Song angehalten. */
    ANGEHALTEN,
    /** Zwischen zwei Songs, [Stand.restSek] zählt herunter, dann startet [Stand.lied] von selbst. */
    PAUSE,
    /** Zwischen zwei Songs, der Countdown steht, weil vorne ein Song gesucht wird. */
    SUCHT,
    /** Letzter Song des Sets ist vorbei. */
    SET_ENDE,
}

data class Stand(
    val lage: Lage = Lage.LEER,
    val setId: Long? = null,
    val lied: Lied? = null,
    val danach: Lied? = null,
    /** true = [danach] startet nach der Pause von selbst. */
    val weiter: Boolean = false,
    /** Länge der Pause vor [danach] in Sekunden (nur mit [weiter]). */
    val pauseSek: Int = 0,
    val positionMs: Long = 0,
    val dauerMs: Long = 0,
    val restSek: Int = 0,
    val teile: List<SongTeil> = emptyList(),
    /** Ab hier spielt die Band vom Track. Davor laufen nur Ansage und Vorzähler im Ohr. 0 = unbekannt oder sofort. */
    val bandMs: Long = 0,
) {
    /** Index des Teils an der Stelle [ms], -1 = vor dem ersten. */
    fun teilBei(ms: Long): Int = teile.indexOfLast { it.startMs <= ms }
}

object MeldungJson {
    fun liste(l: Liste): String = JSONObject().apply {
        put("art", "liste")
        put("gig", l.gig)
        put("sets", JSONArray().apply {
            l.sets.forEach { s ->
                put(JSONObject().put("id", s.id).put("name", s.name)
                    .put("lieder", JSONArray().apply { s.lieder.forEach { put(lied(it)) } }))
            }
        })
        put("archiv", JSONArray().apply { l.archiv.forEach { put(lied(it)) } })
    }.toString()

    /** Nur zum Abgleichen der Uhren, möglichst kurz. */
    fun uhr(jetzt: Long): String = "{\"art\":\"uhr\",\"uhr\":$jetzt}"

    /** [uhr] = Uhr des Mudita beim Absenden, [am] = wann [s] galt, nach der Uhr der Anzeige (null = unbekannt). */
    fun stand(s: Stand, uhr: Long = 0, am: Long? = null): String = JSONObject().apply {
        put("art", "stand")
        if (uhr > 0) put("uhr", uhr)
        am?.let { put("am", it) }
        put("lage", s.lage.name)
        s.setId?.let { put("set", it) }
        s.lied?.let { put("lied", lied(it)) }
        s.danach?.let { put("danach", lied(it)) }
        put("weiter", s.weiter)
        put("pause", s.pauseSek)
        put("pos", s.positionMs)
        put("dauer", s.dauerMs)
        put("rest", s.restSek)
        if (s.bandMs > 0) put("band", s.bandMs)
        if (s.teile.isNotEmpty()) put("teile", JSONArray().apply {
            s.teile.forEach { put(JSONObject().put("n", it.name).put("ms", it.startMs)) }
        })
    }.toString()

    /** [Liste], [Stand] oder null (unbekannt, z. B. von einer neueren Fassung). */
    fun lesen(zeile: String): Any? = brief(zeile)?.inhalt

    /** Eine Zeile mit ihren Uhrzeiten. [uhr] und [am] sind 0, wenn sie fehlen. */
    class Brief(val inhalt: Any?, val uhr: Long, val am: Long)

    fun brief(zeile: String): Brief? {
        val o = runCatching { JSONObject(zeile) }.getOrNull() ?: return null
        return Brief(inhalt(o), o.optLong("uhr"), o.optLong("am"))
    }

    private fun inhalt(o: JSONObject): Any? {
        return when (o.optString("art")) {
            "liste" -> Liste(o.optString("gig"), objekte(o.optJSONArray("sets")).map { s ->
                SetInfo(s.optLong("id"), s.optString("name"), objekte(s.optJSONArray("lieder")).map(::liedAus))
            }, objekte(o.optJSONArray("archiv")).map(::liedAus))
            "stand" -> Stand(
                lage = Lage.entries.firstOrNull { it.name == o.optString("lage") } ?: Lage.LEER,
                setId = if (o.has("set")) o.optLong("set") else null,
                lied = o.optJSONObject("lied")?.let(::liedAus),
                danach = o.optJSONObject("danach")?.let(::liedAus),
                weiter = o.optBoolean("weiter"),
                pauseSek = o.optInt("pause"),
                positionMs = o.optLong("pos"),
                dauerMs = o.optLong("dauer"),
                restSek = o.optInt("rest"),
                teile = objekte(o.optJSONArray("teile")).map { SongTeil(it.optString("n"), it.optLong("ms")) },
                bandMs = o.optLong("band"),
            )
            else -> null
        }
    }

    private fun lied(l: Lied) = JSONObject().apply {
        put("id", l.id)
        put("t", l.titel)
        if (l.interpret.isNotBlank()) put("i", l.interpret)
        if (l.tonart.isNotBlank()) put("k", l.tonart)
        if (l.bpm > 0) put("b", l.bpm)
        put("d", l.dauerMs)
        if (l.notiz.isNotBlank()) put("z", l.notiz)
        if (l.gespielt) put("g", true)
        if (l.kapo > 0) put("c", l.kapo)
    }

    private fun liedAus(o: JSONObject) = Lied(
        id = o.optLong("id"), titel = o.optString("t"), interpret = o.optString("i"), tonart = o.optString("k"),
        bpm = o.optInt("b"), dauerMs = o.optLong("d"), notiz = o.optString("z"), gespielt = o.optBoolean("g"),
        kapo = o.optInt("c"),
    )

    private fun objekte(a: JSONArray?): List<JSONObject> =
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }
}
