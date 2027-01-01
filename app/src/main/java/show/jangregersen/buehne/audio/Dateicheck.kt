package show.jangregersen.buehne.audio

import android.content.Context
import android.net.Uri
import show.jangregersen.buehne.daten.Song

/** Sind die Musikdateien da (1.1.2027)? Sieht nur nach und spielt nichts. Dauert einen Moment, also nur im Hintergrund. */
object Dateicheck {
    /** Nummern der Songs, deren Datei fehlt, leer ist oder sich nicht öffnen lässt. */
    fun fehlend(context: Context, songs: List<Song>): Set<Long> = songs.filterNot { da(context, it) }.map { it.id }.toSet()

    private fun da(context: Context, s: Song): Boolean = runCatching {
        val spuren = Spuren.finden(context, s.pfad)
        spuren.isNotEmpty() && spuren.all { sp -> context.contentResolver.openFileDescriptor(Uri.parse(sp.uri), "r")!!.use { it.statSize != 0L } }
    }.getOrDefault(false)
}
