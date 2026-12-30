package show.jangregersen.mitspieler

import org.json.JSONArray
import org.json.JSONObject

/**
 * Was TrikTrak (Mudita) an die Mitspieler-Anzeige (zweites Handy) schickt. Diese Datei benutzen beide
 * Apps, sie enthält nichts von Android außer org.json.
 *
 * Ablauf im selben WLAN: Die Anzeige sucht den Mudita auf [Funk.PORT] und verbindet sich. TrikTrak
 * schickt zuerst [Funk.GRUSS], danach je eine Zeile JSON: „liste“ (Setliste, nur bei Änderung) und
 * „stand“ (was gerade passiert, bei jeder Änderung und mindestens jede Sekunde). Nach jeder Zeile
 * antwortet die Anzeige [Funk.OK]. Mehr kann sie nicht sagen: TrikTrak nimmt keine Befehle an.
 */
object Funk {
    const val PORT = 47820
    const val GRUSS = "TRIKTRAK 1"
    const val OK = "ok"
    /** Spätestens nach dieser Zeit schickt TrikTrak wieder einen Stand. */
    const val TAKT_MS = 1000L
    /** So lange darf es still sein, bevor eine Seite die Verbindung aufgibt. */
    const val STILLE_MS = 4000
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
)

data class SetInfo(val id: Long, val name: String, val lieder: List<Lied>)

data class SongTeil(val name: String, val startMs: Long)

data class Liste(val gig: String, val sets: List<SetInfo>)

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
    }.toString()

    fun stand(s: Stand): String = JSONObject().apply {
        put("art", "stand")
        put("lage", s.lage.name)
        s.setId?.let { put("set", it) }
        s.lied?.let { put("lied", lied(it)) }
        s.danach?.let { put("danach", lied(it)) }
        put("weiter", s.weiter)
        put("pause", s.pauseSek)
        put("pos", s.positionMs)
        put("dauer", s.dauerMs)
        put("rest", s.restSek)
        if (s.teile.isNotEmpty()) put("teile", JSONArray().apply {
            s.teile.forEach { put(JSONObject().put("n", it.name).put("ms", it.startMs)) }
        })
    }.toString()

    /** [Liste], [Stand] oder null (unbekannt, z. B. von einer neueren Fassung). */
    fun lesen(zeile: String): Any? {
        val o = runCatching { JSONObject(zeile) }.getOrNull() ?: return null
        return when (o.optString("art")) {
            "liste" -> Liste(o.optString("gig"), objekte(o.optJSONArray("sets")).map { s ->
                SetInfo(s.optLong("id"), s.optString("name"), objekte(s.optJSONArray("lieder")).map(::liedAus))
            })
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
    }

    private fun liedAus(o: JSONObject) = Lied(
        id = o.optLong("id"), titel = o.optString("t"), interpret = o.optString("i"), tonart = o.optString("k"),
        bpm = o.optInt("b"), dauerMs = o.optLong("d"), notiz = o.optString("z"), gespielt = o.optBoolean("g"),
    )

    private fun objekte(a: JSONArray?): List<JSONObject> =
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }
}
