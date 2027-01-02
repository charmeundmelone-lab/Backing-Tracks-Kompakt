package show.jangregersen.buehne.ui

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import show.jangregersen.buehne.App
import show.jangregersen.buehne.audio.Aufnahme
import show.jangregersen.buehne.audio.PdfLyrics
import show.jangregersen.buehne.audio.Rolle
import show.jangregersen.buehne.audio.Spuren
import show.jangregersen.buehne.daten.Bestand
import show.jangregersen.buehne.daten.Song
import show.jangregersen.buehne.daten.Tempo
import show.jangregersen.buehne.daten.ohneSong
import show.jangregersen.buehne.daten.songAendern
import show.jangregersen.buehne.lyrics.Abschnitte
import show.jangregersen.buehne.lyrics.Ablauf
import show.jangregersen.buehne.lyrics.Einmessung
import show.jangregersen.buehne.lyrics.Zeitplan
import java.io.File
import java.text.Normalizer

private fun songAendern(id: Long, f: (Song) -> Song) = App.ablage.aendern { it.songAendern(id, f) }

/** Längste Notiz pro Song (27.11.): soll in einer, höchstens zwei Bühnenzeilen Platz haben. */
private const val NOTIZ_MAX = 60

// ── Song-Karte im Set ────────────────────────────────────────────────────────

@Composable
fun SongKarteSeite(navi: Navi, setId: Long, songId: Long) {
    val b by App.ablage.stand.collectAsState()
    val song = b.song(songId) ?: run { WegHier(navi); return }
    val set = b.set(setId) ?: run { WegHier(navi); return }
    val e = set.eintraege.firstOrNull { it.songId == songId } ?: run { WegHier(navi); return }
    val platz = set.eintraege.indexOf(e) + 1
    // An den Song gebunden: Wechselt man mit den Pfeilen, verstummt die Ansage des vorigen.
    var hoert by remember(songId) { mutableStateOf(false) }
    DisposableEffect(songId) { onDispose { if (hoert) App.buehne.notizStoppen() } }
    Lautstaerketasten { }

    Column(Modifier.fillMaxSize()) {
        SeitenKopf(navi, "Song")
        Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 8.dp)) {
            Etikett("${set.name} · Platz $platz${if (e.gespielt) " · gespielt" else ""}")
            PassenderTitel(song.titel, { titelStil(it) }, gross = 30)
            T(listOf(songInfo(song), zeit(song.dauerMs)).filter { it.isNotBlank() }.joinToString(" · "), textStil(16.sp), zeilen = 1)
        }
        Linie(Modifier.padding(horizontal = 14.dp), 2.5.dp)
        SongPfeile(navi, songId, setId, Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp))
        // Kompakt gebaut, damit auch die große Bühnenschrift ohne Abschneiden passt:
        // Die Beschriftung der Pause steht über der Knopfreihe (seit 5.12. mit „Stopp“, 6 Knöpfe).
        Column(Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // "Jetzt spielen", "Danach spielen" und "Nochmal einplanen" liegen seit B19 auf der
            // Auswahlseite davor; seit 15.11. gilt live "Antippen = kommt als Nächstes", diese Seite
            // erreicht man über "Set bearbeiten". Hier stehen nur die Einstellungen.
            Column {
                Etikett(if (song.ansageVorher.isNotBlank()) "Ansage vorher · ${zeit(song.ansageVorherMs)}" else "Keine Ansage vorher")
                Abstand(4.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (song.ansageVorher.isNotBlank()) TextKnopf(if (hoert) "Stopp" else "Anhören", Modifier.weight(1f), hoehe = 50.dp, groesse = 16.sp, symbol = if (hoert) Sym.STOP else Sym.PLAY) {
                        if (hoert) { App.buehne.notizStoppen(); hoert = false } else { hoert = true; App.buehne.notizAnhoeren(song.ansageVorher) { hoert = false } }
                    }
                    TextKnopf(if (song.ansageVorher.isBlank()) "Aufnehmen" else "Neu", Modifier.weight(1f), hoehe = 50.dp, groesse = 16.sp, symbol = Sym.AUFNAHME) {
                        navi.zu(Seite.Editor(songId, 2, setId))
                    }
                }
            }
            // 5.12.: „Am Ende: Weiter/Anhalten“ ist weg. Ob es weitergeht, sagt der Schalter am Set;
            // „Stopp“ hier heißt: nach diesem Song anhalten, auch wenn die Automatik an ist.
            Column {
                Etikett(if (set.automatik) "Pause danach" else "Pause danach · wirkt nur mit „Auto weiter“")
                Abstand(4.dp)
                PausenWahl(song, Modifier.fillMaxWidth())
            }
            // 27.11. (aus dem StageTraxx-Vergleich, Jans Ja): kurze Notiz für die Bühne, steht dann in
            // der „Jetzt dran“-Zeile, vor dem Start in der Textansicht und in der Pause davor.
            Column {
                Etikett("Notiz")
                Abstand(4.dp)
                TextKnopf(song.notiz.ifBlank { "Notiz schreiben" }, Modifier.fillMaxWidth(), if (song.notiz.isBlank()) Art.GESTRICHELT else Art.UMRISS, 50.dp, 17.sp) {
                    navi.zu(Seite.Eingabe("Notiz", song.notiz, hinweis = "Für „${song.titel}“",
                        sofort = { t -> songAendern(songId) { it.copy(notiz = t.trim().take(NOTIZ_MAX)) } }) { navi.zurueck() })
                }
            }
        }
        Row(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextKnopf("Bearbeiten", Modifier.weight(1.25f), Art.DUENN, 50.dp, 15.sp) { navi.zu(Seite.Editor(songId, setId = setId)) }
            TextKnopf("Mixer", Modifier.weight(0.9f), Art.DUENN, 50.dp, 15.sp) { navi.zu(Seite.Mixer(songId)) }
            // 1.1.2027: ohne Rückfrage und auch für den Song, der gerade dran ist, wie „−“ an der Zeile. Live steht er dort
            // noch durchgestrichen und lässt sich zurückholen, zu Hause ist er gleich weg. Im Archiv bleibt er immer.
            TextKnopf("Aus dem Set", Modifier.weight(1.2f), Art.GESTRICHELT, 50.dp, 15.sp) {
                App.buehne.ausSetNehmen(setId, songId, zeigen = navi.stapel.none { it is Seite.SetBearbeiten })
                navi.zurueck()
            }
        }
    }
}

/** Reihenfolge für die Pfeile: im Set die Setliste, sonst das Archiv von A bis Z (wie die Archivliste). */
fun songFolge(b: Bestand, setId: Long?): List<Long> =
    b.set(setId)?.eintraege?.map { it.songId }
        ?: b.songs.sortedBy { Normalizer.normalize(it.titel.lowercase(), Normalizer.Form.NFD) }.map { it.id }

/**
 * Jans Wunsch 14.11.: Auf den Einstellungsseiten mit Pfeilen zum vorigen oder nächsten Song, ohne
 * Umweg über die Liste. Gespeichert ist schon vorher (jede Änderung sofort), beim Wechsel wird
 * zusätzlich sofort geschrieben.
 */
@Composable
private fun SongPfeile(navi: Navi, songId: Long, setId: Long?, modifier: Modifier = Modifier, hoehe: androidx.compose.ui.unit.Dp = 50.dp) {
    val b by App.ablage.stand.collectAsState()
    val folge = songFolge(b, setId)
    val i = folge.indexOf(songId)
    val vor = if (i > 0) folge[i - 1] else null
    val nach = if (i >= 0) folge.getOrNull(i + 1) else null
    fun wechseln(neu: Long?) {
        if (neu == null) return
        App.ablage.sofortSichern()
        navi.songWechseln(songId, neu)
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Knopf(Modifier.weight(1f), Art.UMRISS, hoehe, aktiv = vor != null, beschreibung = "Voriger Song", onClick = { wechseln(vor) }) { f ->
            Symbol(Sym.LINKS, f, 16.dp)
            T("Voriger", textStil(17.sp, f, FontWeight.Bold), zeilen = 1)
        }
        Column(Modifier.width(92.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            T(if (i >= 0) "${i + 1} von ${folge.size}" else "", titelStil(20.sp), zeilen = 1, mitte = true)
            T("gespeichert", textStil(13.sp), zeilen = 1, mitte = true)
        }
        Knopf(Modifier.weight(1f), Art.UMRISS, hoehe, aktiv = nach != null, beschreibung = "Nächster Song", onClick = { wechseln(nach) }) { f ->
            T("Nächster", textStil(17.sp, f, FontWeight.Bold), zeilen = 1)
            Symbol(Sym.RECHTS, f, 16.dp)
        }
    }
}

// ── Editor ───────────────────────────────────────────────────────────────────

@Composable
fun EditorSeite(navi: Navi, songId: Long, startReiter: Int, setId: Long? = null) {
    val b by App.ablage.stand.collectAsState()
    val song = b.song(songId) ?: run { WegHier(navi); return }
    var reiter by remember { mutableStateOf(startReiter) }
    Column(Modifier.fillMaxSize()) {
        // "Fertig" ist seit 14.11. weg: Es sah nach Speichern aus, gespeichert wird aber sofort.
        SeitenKopf(navi, song.titel)
        SongPfeile(navi, songId, setId, Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp), hoehe = 42.dp)
        Segmente(listOf("Daten", "Lyrics", "Ansage"), reiter, Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp), hoehe = 40.dp) {
            reiter = it
            // Reiter im Stapel merken: nach Einmessen, Bühnentest usw. kommt man im selben Reiter zurück.
            if (navi.oben is Seite.Editor) navi.ersetzen(Seite.Editor(songId, it, setId))
        }
        // Pro Song frisch: Mittippen, Probe und eine laufende Ansage-Aufnahme gehören zum alten Song.
        key(songId) {
            when (reiter) {
                0 -> DatenReiter(navi, song)
                1 -> LyricsReiter(navi, song)
                else -> AnsageReiter(song)
            }
        }
    }
}

@Composable
private fun Feld(etikett: String, wert: String, modifier: Modifier = Modifier, zahl: Boolean = false, onWert: (String) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Etikett(etikett)
        BasicTextField(
            value = wert, onValueChange = onWert, singleLine = true,
            textStyle = textStil(21.sp),
            keyboardOptions = KeyboardOptions(keyboardType = if (zahl) KeyboardType.Number else KeyboardType.Text, capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth().height(44.dp).border(2.5.dp, Schwarz, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

/** Steht die Schreibmarke in dieser Zeile, meldet sie, von wo bis wo die Zeile in der Seite reicht. */
@Composable
private fun Modifier.tippzeile(melden: (IntRange) -> Unit): Modifier {
    val wo = remember { arrayOf(0..0) }
    return onPlaced { val y = it.positionInParent().y.toInt(); wo[0] = y..y + it.size.height }.onFocusChanged { if (it.hasFocus) melden(wo[0]) }
}

/**
 * Die Tastatur verdeckt auf dem Kompakt die halbe Seite, Interpret und Tonart tippte man darum blind (2.1.2027). Liegt die
 * [zeile] mit der Schreibmarke darunter, rückt der Inhalt hoch: Sie steht dann da, wo sonst der Titel steht, bei einer sehr
 * hohen Tastatur gerade noch darüber. Ohne Tastatur ändert sich nichts.
 */
private fun Modifier.ueberDerTastatur(zeile: () -> IntRange) = clipToBounds().layout { inhalt, platz ->
    val p = inhalt.measure(platz.copy(minHeight = platz.maxHeight, maxHeight = Constraints.Infinity))
    layout(p.width, platz.maxHeight) {
        val zuTief = zeile().last + 14.dp.roundToPx() - platz.maxHeight
        p.place(0, if (zuTief > 0) -maxOf(zuTief, zeile().first + 2.dp.roundToPx()) else 0)
    }
}

@Composable
private fun DatenReiter(navi: Navi, song: Song) {
    val ctx = LocalContext.current
    var tippt by remember { mutableStateOf(0..0) }
    val z by App.buehne.zustand.collectAsState()
    val hoertProbe = z.probe && z.songId == song.id && z.spielt
    val tipps = remember { mutableStateListOf<Long>() }
    var spuren by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(song.pfad) {
        spuren = withContext(Dispatchers.IO) {
            val s = Spuren.finden(ctx, song.pfad)
            when {
                s.isEmpty() -> "Audiodatei nicht gefunden"
                s.size == 1 && s[0].rolle == Rolle.STEREO -> "Stereo-Datei · links Band, rechts Click"
                else -> "${s.size} Spuren · ${s.count { it.rolle == Rolle.OHR }} davon im Ohr"
            }
        }
    }
    DisposableEffect(Unit) { onDispose { if (App.buehne.zustand.value.probe) App.buehne.probeEnde() } }
    Lautstaerketasten { }
    // Seit den Pfeilen (14.11.) enger gebaut, damit Probe/Mixer/Löschen unten sichtbar bleiben.
    Column(Modifier.fillMaxSize().ueberDerTastatur { tippt }.padding(start = 14.dp, end = 14.dp, top = 5.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Feld("Titel", song.titel, Modifier.tippzeile { tippt = it }) { t -> songAendern(song.id) { it.copy(titel = t) } }
        Feld("Interpret", song.interpret, Modifier.tippzeile { tippt = it }) { t -> songAendern(song.id) { it.copy(interpret = t) } }
        Row(Modifier.tippzeile { tippt = it }, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Feld("Tonart", song.tonart, Modifier.weight(1f)) { t -> songAendern(song.id) { it.copy(tonart = t) } }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Etikett("Kapo")
                KleinStufen("${song.kapo}", { songAendern(song.id) { it.copy(kapo = (it.kapo - 1).coerceAtLeast(0)) } }, { songAendern(song.id) { it.copy(kapo = (it.kapo + 1).coerceAtMost(11)) } })
            }
        }
        // Ohne eigene Überschrift: "BPM" und die Stempel erklären sich selbst.
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) {
                    KleinStufen(if (song.bpm > 0) "${song.bpm} BPM" else "– BPM", { songAendern(song.id) { it.copy(bpm = (it.bpm - 1).coerceAtLeast(0)) } }, { songAendern(song.id) { it.copy(bpm = (it.bpm + 1).coerceAtMost(300)) } })
                }
                TextKnopf("Mittippen", Modifier.width(120.dp), hoehe = 44.dp, groesse = 16.sp) {
                    val jetzt = System.currentTimeMillis()
                    if (tipps.isNotEmpty() && jetzt - tipps.last() > 2500) tipps.clear()
                    tipps.add(jetzt); while (tipps.size > 6) tipps.removeAt(0)
                    if (tipps.size >= 3) {
                        val schnitt = (tipps.last() - tipps.first()).toDouble() / (tipps.size - 1)
                        val bpm = (60000.0 / schnitt).toInt().coerceIn(30, 300)
                        songAendern(song.id) { it.copy(bpm = bpm) }
                    }
                }
            }
        }
        Segmente(listOf("–", "Langsam", "Mittel", "Schnell"), song.tempo, hoehe = 40.dp, groesse = 15.sp) { t -> songAendern(song.id) { it.copy(tempo = t) } }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Symbol(Sym.ORDNER, Schwarz, 20.dp)
            T(spuren ?: "…", textStil(14.sp), Modifier.weight(1f), zeilen = 2)
        }
        Box(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextKnopf(if (hoertProbe) "Stopp" else "Probe", Modifier.weight(1f), if (hoertProbe) Art.VOLL else Art.UMRISS, 48.dp, 15.sp, symbol = if (hoertProbe) Sym.STOP else Sym.PLAY) {
                if (hoertProbe) App.buehne.probeEnde() else App.buehne.probe(song.id)
            }
            TextKnopf("Mixer", Modifier.weight(1f), Art.UMRISS, 48.dp, 15.sp) { navi.zu(Seite.Mixer(song.id)) }
            TextKnopf("Löschen", Modifier.weight(1f), Art.GESTRICHELT, 48.dp, 15.sp) {
                loeschFrage(navi, song.titel, "Der Song verschwindet aus dem Archiv und aus allen Sets. Die Musikdatei bleibt auf dem Mudita.") {
                    App.ablage.loeschen { it.ohneSong(song.id) }
                    navi.zurueck(); navi.zurueck()
                }
            }
        }
    }
}

@Composable
private fun KleinStufen(wert: String, minus: () -> Unit, plus: () -> Unit) {
    val form = RoundedCornerShape(12.dp)
    Row(Modifier.fillMaxWidth().height(44.dp).clip(form).border(2.5.dp, Schwarz, form), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(44.dp).height(44.dp).tipp(onClick = minus), contentAlignment = Alignment.Center) { Symbol(Sym.MINUS, Schwarz, 16.dp) }
        Box(Modifier.width(2.dp).height(44.dp).background(Schwarz))
        T(wert, titelStil(24.sp), Modifier.weight(1f), zeilen = 1, mitte = true)
        Box(Modifier.width(2.dp).height(44.dp).background(Schwarz))
        Box(Modifier.width(44.dp).height(44.dp).tipp(onClick = plus), contentAlignment = Alignment.Center) { Symbol(Sym.PLUS, Schwarz, 16.dp) }
    }
}

@Composable
private fun LyricsReiter(navi: Navi, song: Song) {
    // Seit 13.11. (Jans Entscheidung): Text und Teile entstehen nur in der Werkstatt am Laptop.
    // Hier: ansehen, einmessen, auf der Bühne testen.
    // 12.12. (Jan: „unübersichtlich, doppelte, dreifache Funktionen“): Das hier ist die einzige
    // Schaltzentrale. Vorher gab es dieselben Knöpfe noch einmal auf einer Einmessen-Startseite
    // („Teile ansehen“ = „Teile & Ablauf ansehen“, „Auf der Bühne testen“ = „… prüfen“).
    val abschnitte = remember(song.lyrics) { Abschnitte.zerlegen(song.lyrics) }
    val ablauf = remember(song.marken, abschnitte) { Ablauf.von(song.marken, abschnitte) }
    val setLaeuft = App.buehne.zustand.collectAsState().value.let { (it.spielt || it.pause != null) && !it.probe }
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (abschnitte.isEmpty()) {
            T("Noch kein Text.", titelStil(26.sp))
            Column(Modifier.fillMaxWidth().border(2.5.dp, Schwarz, RoundedCornerShape(12.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Etikett("Text kommt vom Laptop")
                T("In der TrikTrak Werkstatt den Song wählen, „Text aus dem Internet“ holen, dann „Abgleichen“.", textStil(18.sp))
            }
            return@Column
        }
        val zeilenGesamt = ablauf.sumOf { Zeitplan.zeilen(abschnitte, it).size }
        val getippt = if (song.markenVorlaeufig) 0 else ablauf.sumOf { Einmessung.getippt(abschnitte, it).size.coerceAtMost(Zeitplan.zeilen(abschnitte, it).size) }
        val ziel = Einmessung.ziel(abschnitte, ablauf)
        val mitZeiten = Ablauf.hatZeiten(ablauf)
        val vorlaeufig = song.markenVorlaeufig && mitZeiten
        // Ein Satz, wo der Song steht.
        val (stand, erklaerung) = when {
            !mitZeiten -> "Noch nicht eingemessen" to "Song läuft, du tippst bei jeder Zeile, sobald du sie singst."
            vorlaeufig -> "Zeiten aus dem Original" to "Noch nicht geprüft. Sieh es dir auf der Bühne an. Singst du es anders: neu einmessen."
            ziel == null -> "Fertig eingemessen" to "$zeilenGesamt Zeilen in ${ablauf.size} Teilen."
            else -> "Halb eingemessen" to "$getippt von $zeilenGesamt Zeilen. Weiter geht es bei „${Ablauf.name(abschnitte, ablauf[ziel.first])}“."
        }
        T(stand, titelStil(28.sp), zeilen = 1)
        T(erklaerung, textStil(17.sp, gewicht = FontWeight.Medium), zeilen = 3)
        Abstand(2.dp)
        val einmessenText = if (!mitZeiten) "Einmessen" else "Weiter einmessen"
        // Hauptknopf: was als Nächstes dran ist.
        if (!mitZeiten || (ziel != null && !vorlaeufig)) {
            TextKnopf(einmessenText, Modifier.fillMaxWidth(), Art.VOLL, 60.dp, 22.sp, symbol = Sym.PLAY, aktiv = !setLaeuft) {
                navi.zu(Seite.Einmessen(song.id, if (mitZeiten) Einmessung.weiterAb(abschnitte, ablauf) else 0))
            }
            if (mitZeiten) TextKnopf("Auf der Bühne ansehen", Modifier.fillMaxWidth(), hoehe = 52.dp, groesse = 18.sp, symbol = Sym.PLAY, aktiv = !setLaeuft) { navi.zu(Seite.ProbeBuehne(song.id)) }
        } else {
            TextKnopf("Auf der Bühne ansehen", Modifier.fillMaxWidth(), Art.VOLL, 60.dp, 22.sp, symbol = Sym.PLAY, aktiv = !setLaeuft) { navi.zu(Seite.ProbeBuehne(song.id)) }
            if (vorlaeufig) TextKnopf("Passt so", Modifier.fillMaxWidth(), hoehe = 52.dp, groesse = 18.sp, symbol = Sym.HAKEN) {
                App.ablage.aendern { it.songAendern(song.id) { s -> s.copy(markenVorlaeufig = false) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextKnopf("Ganzen Text lesen", Modifier.weight(1f), hoehe = 48.dp, groesse = 16.sp) { navi.zu(Seite.Pruefen(song.id)) }
            if (mitZeiten) TextKnopf("Neu einmessen", Modifier.weight(1f), Art.GESTRICHELT, 48.dp, 16.sp, aktiv = !setLaeuft) {
                navi.zu(Seite.Frage("Neu einmessen?", "Alle getippten Zeiten von „${song.titel}“ werden gelöscht. Der Song startet sofort, du tippst jede Zeile neu.", "Ja, von vorn") {
                    navi.zurueck(); navi.zu(Seite.Einmessen(song.id, 0, vonVorn = true))
                })
            }
        }
        if (setLaeuft) T("Gerade läuft ein Song aus dem Set. Einmessen geht danach.", textStil(15.sp, gewicht = FontWeight.Bold))
        else T("Text und Teile änderst du in der Werkstatt am Laptop.", textStil(15.sp))
    }
}

@Composable
private fun AnsageReiter(song: Song) {
    val ctx = LocalContext.current
    val z by App.buehne.zustand.collectAsState()
    var laufend by remember { mutableStateOf<Triple<MediaRecorder, File, Boolean>?>(null) }
    var seit by remember { mutableLongStateOf(0L) }
    var hoert by remember { mutableStateOf<Boolean?>(null) }
    var warteAuf by remember { mutableStateOf<Boolean?>(null) }

    fun starten(vorher: Boolean) {
        if ((z.spielt || z.pause != null) && !z.probe) { App.buehne.hinweis("Während ein Song läuft, kann nicht aufgenommen werden."); return }
        val f = Aufnahme.dateiFuer(ctx, song.id, vorher)
        val r = Aufnahme.starten(ctx, f)
        if (r == null) { App.buehne.hinweis("Aufnahme startet nicht. Ist der Offline+-Schalter an? Er trennt das Mikrofon."); return }
        laufend = Triple(r, f, vorher); seit = System.currentTimeMillis()
    }

    val erlaubnis = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val v = warteAuf; warteAuf = null
        if (ok && v != null) starten(v) else if (!ok) App.buehne.hinweis("Ohne Mikrofon-Erlaubnis keine Ansagen.")
    }

    fun stoppen() {
        val (r, f, vorher) = laufend ?: return
        laufend = null
        val ms = Aufnahme.stoppen(r, f)
        if (ms < 400) { f.delete(); App.buehne.hinweis("Aufnahme war leer. Mikrofon frei? Offline+-Schalter aus?"); return }
        songAendern(song.id) { s ->
            if (vorher) { if (s.ansageVorher.isNotBlank()) File(s.ansageVorher).delete(); s.copy(ansageVorher = f.absolutePath, ansageVorherMs = ms) }
            else { if (s.ansageNachher.isNotBlank()) File(s.ansageNachher).delete(); s.copy(ansageNachher = f.absolutePath, ansageNachherMs = ms) }
        }
    }

    DisposableEffect(Unit) { onDispose { laufend?.let { (r, f, _) -> Aufnahme.stoppen(r, f); f.delete() }; App.buehne.notizStoppen() } }
    Lautstaerketasten { }

    val l = laufend
    if (l != null) {
        var jetzt by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) { while (true) { jetzt = System.currentTimeMillis(); delay(250) } }
        Column(Modifier.fillMaxSize().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Etikett(if (l.third) "Aufnahme · Ansage vor dem Song" else "Aufnahme · Ansage nach dem Song")
            T(zeit(jetzt - seit), titelStil(110.sp).copy(lineHeight = 110.sp))
            T("Sprich jetzt. Die Ansage läuft später nur rechts im Ohr.", textStil(16.sp), mitte = true)
            Abstand(24.dp)
            TextKnopf("Aufnahme beenden", Modifier.fillMaxWidth(), Art.VOLL, 72.dp, 20.sp, symbol = Sym.STOP) { stoppen() }
        }
        return
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        for (vorher in listOf(true, false)) {
            val pfad = if (vorher) song.ansageVorher else song.ansageNachher
            val ms = if (vorher) song.ansageVorherMs else song.ansageNachherMs
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Etikett(if (vorher) "Ansage vor dem Song" else "Ansage nach dem Song")
                T(if (pfad.isBlank()) "keine" else zeit(ms), titelStil(28.sp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val hoertHier = hoert == vorher
                    TextKnopf(if (hoertHier) "Stopp" else "Anhören", Modifier.weight(1f), hoehe = 48.dp, groesse = 15.sp, symbol = if (hoertHier) Sym.STOP else Sym.PLAY, aktiv = pfad.isNotBlank()) {
                        if (hoertHier) { App.buehne.notizStoppen(); hoert = null } else { hoert = vorher; App.buehne.notizAnhoeren(pfad) { hoert = null } }
                    }
                    TextKnopf("Aufnehmen", Modifier.weight(1f), Art.VOLL, 48.dp, 15.sp, symbol = Sym.AUFNAHME) {
                        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) starten(vorher)
                        else { warteAuf = vorher; erlaubnis.launch(Manifest.permission.RECORD_AUDIO) }
                    }
                    SymbolKnopf(Sym.KREUZ, "Ansage löschen", Modifier.width(52.dp), Art.GESTRICHELT, 48.dp, 16.dp, aktiv = pfad.isNotBlank()) {
                        File(pfad).delete()
                        songAendern(song.id) { s -> if (vorher) s.copy(ansageVorher = "", ansageVorherMs = 0) else s.copy(ansageNachher = "", ansageNachherMs = 0) }
                    }
                }
            }
            Linie()
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Etikett("Stille Pause danach (nur ohne Ansage)")
            PausenWahl(song)
        }
    }
}

// ── Lyrics einmessen ─────────────────────────────────────────────────────────

// ── Mixer ────────────────────────────────────────────────────────────────────

@Composable
fun MixerSeite(navi: Navi, songId: Long) {
    val ctx = LocalContext.current
    val b by App.ablage.stand.collectAsState()
    val song = b.song(songId) ?: run { WegHier(navi); return }
    var kanaele by remember { mutableStateOf<List<Pair<String, Rolle>>?>(null) }
    LaunchedEffect(song.pfad) { kanaele = withContext(Dispatchers.IO) { Spuren.kanaele(Spuren.finden(ctx, song.pfad)) } }
    Lautstaerketasten { }
    fun setzen(name: String, wert: Int) {
        songAendern(songId) { it.copy(mix = it.mix + (name to wert)) }
        App.buehne.mixGeaendert(songId)
    }
    Column(Modifier.fillMaxSize()) {
        SeitenKopf(navi, "Mixer")
        T("Nur für „${song.titel}“", textStil(18.sp, gewicht = FontWeight.Bold), Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp), zeilen = 1)
        val k = kanaele
        Column(Modifier.weight(1f).padding(top = 4.dp)) {
            if (k == null) T("…", textStil(18.sp), Modifier.padding(18.dp))
            else if (k.isEmpty()) T("Keine Audiodatei gefunden.", textStil(18.sp), Modifier.padding(18.dp))
            else for (rolle in listOf(Rolle.BAND, Rolle.OHR)) {
                val gruppe = k.filter { it.second == rolle }
                if (gruppe.isEmpty()) continue
                Row(Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Etikett(if (rolle == Rolle.BAND) "Fürs Publikum · links" else "Nur im Ohr · rechts")
                    Linie(Modifier.weight(1f), 1.5.dp)
                }
                for ((name, _) in gruppe.take(if (rolle == Rolle.BAND) 5 else 2)) {
                    val roh = song.mix[name] ?: 10
                    val stumm = roh < 0
                    val stufe = kotlin.math.abs(roh).coerceIn(0, 10)
                    Row(Modifier.padding(horizontal = 12.dp).height(50.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        T(name.replaceFirstChar { it.uppercase() }, titelStil(20.sp), Modifier.width(66.dp), zeilen = 1, durchgestrichen = stumm)
                        SymbolKnopf(Sym.MINUS, "leiser", Modifier.width(40.dp), hoehe = 44.dp, groesse = 16.dp) { setzen(name, (stufe - 1).coerceAtLeast(1).let { if (stumm) -it else it }) }
                        Row(Modifier.weight(1f).height(26.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
                            for (i in 0 until 10) {
                                val m = Modifier.weight(1f).height((8 + i * 2).dp)
                                Box(if (!stumm && i < stufe) m.background(Schwarz) else m.border(1.5.dp, Schwarz))
                            }
                        }
                        SymbolKnopf(Sym.PLUS, "lauter", Modifier.width(40.dp), hoehe = 44.dp, groesse = 16.dp) { setzen(name, (stufe + 1).coerceAtMost(10).let { if (stumm) -it else it }) }
                        Knopf(Modifier.width(48.dp), if (stumm) Art.VOLL else Art.UMRISS, 44.dp, 10.dp, onClick = { setzen(name, if (stumm) stufe.coerceAtLeast(1) else -stufe.coerceAtLeast(1)) }) { f ->
                            T("AUS", titelStil(15.sp, f))
                        }
                    }
                }
            }
        }
        TextKnopf("Alles auf Standard", Modifier.padding(14.dp).fillMaxWidth(), hoehe = 50.dp, groesse = 16.sp) {
            songAendern(songId) { it.copy(mix = emptyMap()) }; App.buehne.mixGeaendert(songId)
        }
    }
}


// ── Eingabe und Rückfrage ────────────────────────────────────────────────────

@Composable
fun EingabeSeite(navi: Navi, s: Seite.Eingabe) {
    var text by remember(s) { mutableStateOf(s.start) }
    val fokus = remember { FocusRequester() }
    LaunchedEffect(s) { runCatching { fokus.requestFocus() } }
    Column(Modifier.fillMaxSize()) {
        SeitenKopf(navi, s.titel)
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Wird es mit der Tastatur eng, gibt der Hinweis nach, nie das Feld oder „OK“.
            if (s.hinweis.isNotBlank()) T(s.hinweis, textStil(16.sp), Modifier.weight(1f, fill = false), zeilen = 4)
            BasicTextField(
                value = text, onValueChange = { text = it; s.sofort(it) }, singleLine = true, textStyle = textStil(24.sp),
                keyboardOptions = KeyboardOptions(keyboardType = if (s.zahl) KeyboardType.Number else KeyboardType.Text, capitalization = KeyboardCapitalization.Sentences, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { s.ok(text) }),
                modifier = Modifier.fillMaxWidth().height(58.dp).border(2.5.dp, Schwarz, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 12.dp).focusRequester(fokus)
            )
            TextKnopf("OK", Modifier.fillMaxWidth(), Art.VOLL) { s.ok(text) }
        }
    }
}

@Composable
fun FrageSeite(navi: Navi, s: Seite.Frage) {
    Lautstaerketasten { }
    Column(Modifier.fillMaxSize()) {
        SeitenKopf(navi, "")
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            T(s.titel, titelStil(34.sp))
            T(s.text, textStil(18.sp))
            Abstand(10.dp)
            TextKnopf(s.ja, Modifier.fillMaxWidth(), Art.VOLL) { s.aktion() }
            TextKnopf("Abbrechen", Modifier.fillMaxWidth()) { navi.zurueck() }
        }
    }
}
