package show.jangregersen.buehne.audio

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File

/**
 * "Bitte nicht stören" für die Show (14.11., Jan: am Gig kam ein Mail-Ton laut über die Anlage).
 *
 * Solange TrikTrak die Lautstärke hält (App offen oder etwas läuft), schaltet die App "Bitte nicht
 * stören" so ein, dass nur Medien durchkommen: keine Mail-, SMS- oder Klingeltöne, keine Wecker.
 * Danach kommt genau die Einstellung von vorher zurück. Was vorher galt, steht in einer kleinen
 * Datei: Stürzt die App ab, stellt der nächste Start es trotzdem zurück. Diesen Start löst seit
 * 3.12. [RuheWache] von selbst aus (Neustart, Installation, alle 15 min, solange die Ruhe an ist).
 *
 * Geht nur, wenn Jan TrikTrak den Zugriff einmal erlaubt hat (Einstellungen → "Bitte nicht
 * stören"-Zugriff). Ohne Erlaubnis tut dieser Teil nichts, die Gigs-Seite bittet darum.
 */
object ShowRuhe {
    private const val TAG = "ShowRuhe"
    private const val MERKER = "ruhe-vorher.txt"

    /**
     * Stumme Mitteilungen auch nicht zeigen (30.12., Jan will während der Show keine Nachrichten auf dem
     * Bildschirm): nicht aufklappen, kein Anruf-Vollbild, kein Symbol, nicht in der Liste. Sie gehen nicht
     * verloren, nach der Show stehen sie in der Liste. Vor Android 9 kennt das System nur Bildschirm an/aus.
     */
    private val UNSICHTBAR: Int = if (Build.VERSION.SDK_INT >= 28) {
        NotificationManager.Policy.SUPPRESSED_EFFECT_FULL_SCREEN_INTENT or
            NotificationManager.Policy.SUPPRESSED_EFFECT_LIGHTS or
            NotificationManager.Policy.SUPPRESSED_EFFECT_PEEK or
            NotificationManager.Policy.SUPPRESSED_EFFECT_STATUS_BAR or
            NotificationManager.Policy.SUPPRESSED_EFFECT_BADGE or
            NotificationManager.Policy.SUPPRESSED_EFFECT_AMBIENT or
            NotificationManager.Policy.SUPPRESSED_EFFECT_NOTIFICATION_LIST
    } else {
        @Suppress("DEPRECATION")
        (NotificationManager.Policy.SUPPRESSED_EFFECT_SCREEN_ON or NotificationManager.Policy.SUPPRESSED_EFFECT_SCREEN_OFF)
    }
    /** Schon eingeschaltet: [an] wird sehr oft aufgerufen (bei jeder Zustandsänderung), dann nichts tun. */
    @Volatile private var ist = false

    private fun nm(c: Context) = c.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    fun erlaubt(c: Context): Boolean = nm(c)?.isNotificationPolicyAccessGranted == true

    /** true = TrikTrak hat die Ruhe eingeschaltet und noch nicht zurückgegeben. */
    fun merkerDa(c: Context): Boolean = File(c.filesDir, MERKER).exists()

    /** Show-Ruhe an. Merkt sich beim ersten Mal, was vorher eingestellt war. */
    fun an(c: Context) {
        if (ist) return
        val nm = nm(c) ?: return
        if (!nm.isNotificationPolicyAccessGranted) return
        runCatching {
            val merker = File(c.filesDir, MERKER)
            val p = nm.notificationPolicy
            if (!merker.exists()) {
                val gespraeche = if (Build.VERSION.SDK_INT >= 30) p.priorityConversationSenders else -1
                merker.writeText(listOf(nm.currentInterruptionFilter, p.priorityCategories, p.priorityCallSenders, p.priorityMessageSenders, p.suppressedVisualEffects, gespraeche).joinToString(";"))
            }
            // Nur Medien dürfen durch (ab Android 9 eigene Kategorie; davor gehen Medien immer durch).
            val nurMedien = if (Build.VERSION.SDK_INT >= 28) NotificationManager.Policy.PRIORITY_CATEGORY_MEDIA else 0
            if (p.priorityCategories != nurMedien || p.suppressedVisualEffects != UNSICHTBAR) {
                nm.notificationPolicy = NotificationManager.Policy(nurMedien, 0, 0, UNSICHTBAR)
            }
            if (nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_PRIORITY) {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            }
            ist = true
            // Endet die App hart, weckt die Wache sie und gibt die Ruhe zurück (3.12.).
            RuheWache.planen(c)
        }.onFailure { Log.e(TAG, "Bitte nicht stören ließ sich nicht einschalten", it) }
    }

    /** Show-Ruhe aus: genau die Einstellung von vorher zurück. Ohne Merker (nie eingeschaltet) nichts. */
    fun aus(c: Context) {
        ist = false
        val merker = File(c.filesDir, MERKER)
        if (!merker.exists()) return
        val nm = nm(c)
        runCatching {
            val w = merker.readText().trim().split(";").map { it.toInt() }
            if (nm != null && nm.isNotificationPolicyAccessGranted) {
                // Ab Android 11 auch die Einstellung für Unterhaltungen genau zurück.
                nm.notificationPolicy = if (Build.VERSION.SDK_INT >= 30 && w.size > 5 && w[5] >= 0) NotificationManager.Policy(w[1], w[2], w[3], w[4], w[5])
                    else NotificationManager.Policy(w[1], w[2], w[3], w[4])
                nm.setInterruptionFilter(if (w[0] in 1..4) w[0] else NotificationManager.INTERRUPTION_FILTER_ALL)
            }
        }.onFailure { Log.e(TAG, "Bitte nicht stören ließ sich nicht zurückstellen", it) }
        merker.delete()
        RuheWache.absagen(c)
    }
}
