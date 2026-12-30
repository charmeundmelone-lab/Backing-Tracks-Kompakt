package show.jangregersen.buehne.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import show.jangregersen.buehne.App
import show.jangregersen.buehne.daten.songAendern
import show.jangregersen.buehne.lyrics.Abschnitt
import show.jangregersen.buehne.lyrics.Abschnitte
import show.jangregersen.buehne.lyrics.Ablauf
import show.jangregersen.buehne.fuss.Taste
import show.jangregersen.buehne.lyrics.Einmessung
import show.jangregersen.buehne.lyrics.Lesefenster
import show.jangregersen.buehne.lyrics.Teil
import show.jangregersen.buehne.lyrics.Zeitplan

/**
 * Einmessen, Zeile für Zeile (12.12. vereinfacht): Die Seite startet den Song sofort, ab [abMs].
 * Oben steht der Text genau wie auf der Bühne (zwei Hälften); die Zeile mit dem hohlen Keil ist
 * die, die als Nächstes getippt wird, getippte sind grau. Jan tippt den großen Knopf in dem
 * Moment, in dem er die Zeile zu singen beginnt.
 *
 * Darunter drei Knöpfe: „Nochmal“ (kurz vor den letzten Tipp zurück und neu tippen), in der Mitte
 * „<Teil> kommt jetzt“ (12.12.: der geplante Teil kommt in der Aufnahme nicht, ein Tipp wirft ihn
 * raus und misst den nächsten anderen Teil ein; ersetzt „Auslassen“) und „Anderer Teil“ (alles
 * andere, aus der Liste). Läuft der Song bis zum Ende und es stehen noch geplante Teile offen,
 * fragt die Seite einmal: „Diese Teile kamen nicht. Weglassen?“. „Fertig“ geht ohne Frage zurück
 * (dann wird später weiter eingemessen).
 * [vonVorn]: vorher alle Zeiten löschen (erst, wenn der Song wirklich läuft).
 */
@Composable
fun EinmessenSeite(navi: Navi, songId: Long, abMs: Long = 0, vonVorn: Boolean = false) {
    val b by App.ablage.stand.collectAsState()
    val z by App.buehne.zustand.collectAsState()
    val song = b.song(songId) ?: run { WegHier(navi); return }
    val abschnitte = remember(song.lyrics) { Abschnitte.zerlegen(song.lyrics) }
    val ablauf = remember(song.marken, abschnitte) { Ablauf.von(song.marken, abschnitte) }
    val reihen = remember(abschnitte, ablauf) { Lesefenster.reihen(abschnitte, ablauf) }
    val laeuft = z.probe && z.songId == songId && z.spielt
    val dauer = if (z.dauerMs > 0) z.dauerMs else song.dauerMs
    var wahlAb by remember { mutableStateOf<Long?>(null) }
    // Erst zurück, wenn der Song wirklich lief und dann endet (nicht schon vor dem Start).
    var warLaeuft by remember { mutableStateOf(false) }
    var weg by remember { mutableStateOf(false) }
    fun fertig() { if (weg) return; weg = true; App.buehne.probeEnde(); navi.zurueck() }
    // Song lief bis zum Ende, aber geplante Teile kamen nie: einmal fragen (12.12.).
    var restFrage by remember { mutableStateOf(false) }
    // Letzte Spielstelle merken, ohne die Seite im 200-ms-Takt neu zu zeichnen (am Ende springt sie auf 0).
    val letztePos = remember { longArrayOf(0) }
    LaunchedEffect(Unit) { App.buehne.position.collect { if (it > 0) letztePos[0] = it } }
    Lautstaerketasten { }

    // Jede eigene Änderung macht den Ablauf "echt" (vorläufig = aus dem Original übernommen).
    fun setzen(l: List<Teil>) = App.ablage.aendern { it.songAendern(songId) { s -> s.copy(marken = Ablauf.schreiben(l), markenVorlaeufig = false) } }

    // Song gleich starten. Läuft gerade ein Set-Song, meldet probe() das und es geht zurück.
    LaunchedEffect(songId) {
        if (!App.buehne.probe(songId, abMs)) { navi.zurueck(); return@LaunchedEffect }
        if (vonVorn) setzen(Ablauf.abHierOhneZeit(ablauf, 0))
    }
    // Song zu Ende (oder anderswo gestoppt): zurück. Am echten Ende mit offenen Teilen erst fragen.
    LaunchedEffect(laeuft) {
        if (laeuft) { warLaeuft = true; return@LaunchedEffect }
        if (!warLaeuft) return@LaunchedEffect
        val amEnde = dauer > 0 && letztePos[0] >= dauer - 3_000
        if (amEnde && Einmessung.uebrig(ablauf).isNotEmpty()) restFrage = true else fertig()
    }
    DisposableEffect(Unit) { onDispose { App.buehne.probeEnde() } }

    val k = Einmessung.letzter(ablauf)
    val ziel = Einmessung.ziel(abschnitte, ablauf)
    fun tippen() {
        val neu = Einmessung.tippen(abschnitte, ablauf, App.buehne.positionJetzt())
        if (neu != ablauf) setzen(neu)
    }
    fun nochmal() {
        val (neu, sprung) = Einmessung.nochmal(abschnitte, ablauf) ?: return
        App.buehne.springen(sprung - App.buehne.positionJetzt())
        setzen(neu)
    }
    // 30.12.: Einmessen mit dem Fuß, beide Hände an der Gitarre: D = „Zeile beginnt“, C = „Nochmal“.
    // A und B tun hier nichts, damit kein Fehltritt das Einmessen beendet.
    Fusstasten { t ->
        if (!restFrage && wahlAb == null) when (t) {
            Taste.D -> if (ziel != null) tippen()
            Taste.C -> nochmal()
            else -> {}
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(Schwarz).padding(start = 18.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Etikett("Einmessen", farbe = Weiss)
                    LaufZeit(dauer)
                }
                T(song.titel, titelStil(24.sp, Weiss), zeilen = 1)
            }
            // Während der Frage am Songende kein „Fertig“: es wäre dasselbe wie „Behalten“.
            if (!restFrage) WeisserKnopfImBand("Fertig") { fertig() }
        }
        if (restFrage) {
            RestFrage(Einmessung.uebrig(ablauf).map { Ablauf.name(abschnitte, ablauf[it]) }, Modifier.weight(1f),
                weglassen = { setzen(Einmessung.ohneUebrige(ablauf)); fertig() }, behalten = { fertig() })
            return@Column
        }
        val ab = wahlAb
        if (ab != null) {
            TeilWahl(abschnitte, Modifier.weight(1f), abbrechen = { wahlAb = null }) { a ->
                setzen(Einmessung.teilBeginnt(abschnitte, ablauf, a, ab)); wahlAb = null
            }
            return@Column
        }
        // Lesezeile = die nächste zu tippende Zeile (bei einem Teil ohne Gesang: die danach).
        val anker = ziel?.let { (t, i) -> Lesefenster.anker(reihen, t to if (Zeitplan.zeilen(abschnitte, ablauf[t]).isEmpty()) -1 else i).first } ?: reihen.lastIndex
        TextHaelften(reihen, anker.coerceAtLeast(0), laeuft = false, marke = ziel != null, Modifier.weight(1f).fillMaxWidth())
        Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp, top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (ziel != null) {
                val zt = ablauf[ziel.first]
                val name = Ablauf.name(abschnitte, zt)
                val ohneGesang = Zeitplan.zeilen(abschnitte, zt).isEmpty()
                Knopf(Modifier.fillMaxWidth(), Art.VOLL, 84.dp, 16.dp, onClick = { tippen() }) { f ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        T(if (ziel.second == 0) "$name beginnt" else "Zeile beginnt", titelStil(28.sp, f), zeilen = 1, mitte = true)
                        T(if (ohneGesang) "tippen, wenn es losgeht" else "tippen, wenn du die markierte Zeile singst", textStil(15.sp, f, FontWeight.Bold), zeilen = 1, mitte = true)
                    }
                }
            } else {
                Knopf(Modifier.fillMaxWidth(), Art.UMRISS, 84.dp, 16.dp, onClick = { fertig() }) { f ->
                    Symbol(Sym.HAKEN, f, 24.dp); T("Alles getippt · Fertig", titelStil(26.sp, f))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextKnopf("Nochmal", Modifier.weight(0.85f), hoehe = 56.dp, groesse = 16.sp, aktiv = k != null) { nochmal() }
                // Mitte: der nächste ANDERE Teil kommt schon jetzt. Ein Tipp: der geplante fliegt raus, der hier ist gemessen.
                val alt = Einmessung.alternativen(abschnitte, ablauf).firstOrNull()
                Knopf(Modifier.weight(1.15f), Art.UMRISS, 56.dp, aktiv = alt != null, onClick = {
                    val a = alt ?: return@Knopf
                    val raus = (((Einmessung.letzter(ablauf) ?: -1) + 1) until a).map { Ablauf.name(abschnitte, ablauf[it]) }
                    val neu = Einmessung.kommtJetzt(abschnitte, ablauf, a, App.buehne.positionJetzt())
                    if (neu == ablauf) return@Knopf
                    setzen(neu)
                    if (raus.isNotEmpty()) App.buehne.hinweis("„${raus.joinToString(" · ")}“ kam nicht und ist raus.")
                }) { f ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        T(alt?.let { Einmessung.aufschrift(abschnitte, ablauf, it) } ?: "–", titelStil(18.sp, f), zeilen = 1, mitte = true)
                        T("kommt jetzt", textStil(13.sp, f, FontWeight.Bold), zeilen = 1, mitte = true)
                    }
                }
                TextKnopf("Anderer Teil", Modifier.weight(1.15f), hoehe = 56.dp, groesse = 16.sp) { wahlAb = App.buehne.positionJetzt() }
            }
        }
    }
}

/** Song zu Ende, geplante Teile kamen nicht: weglassen (Favorit) oder behalten. */
@Composable
private fun ColumnScope.RestFrage(namen: List<String>, modifier: Modifier, weglassen: () -> Unit, behalten: () -> Unit) {
    Column(modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        T("Der Song ist zu Ende.", titelStil(30.sp))
        T(if (namen.size == 1) "Dieser Teil kam nicht vor:" else "Diese Teile kamen nicht vor:", textStil(20.sp, gewicht = FontWeight.Bold))
        T(namen.joinToString(" · "), titelStil(26.sp), zeilen = 3)
    }
    Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Knopf(Modifier.fillMaxWidth(), Art.VOLL, 76.dp, 16.dp, onClick = weglassen) { f ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                T("Weglassen", titelStil(28.sp, f), zeilen = 1, mitte = true)
                T("der Text bleibt, nur der Ablauf wird kürzer", textStil(14.sp, f, FontWeight.Bold), zeilen = 1, mitte = true)
            }
        }
        TextKnopf("Behalten, später weiter einmessen", Modifier.fillMaxWidth(), hoehe = 56.dp, groesse = 17.sp, onClick = behalten)
    }
}

/** Laufzeit im Kopf. Eigener Baustein, damit der 200-ms-Takt nur diese eine Zahl neu zeichnet. */
@Composable
private fun LaufZeit(dauer: Long) {
    val pos by App.buehne.position.collectAsState()
    T("${zeit(pos)} / ${zeit(dauer)}", textStil(16.sp, Weiss, FontWeight.Bold), zeilen = 1)
}

/** Auswahl eines Teils: jeder Abschnitt einmal (gleiche Wiederholungen zusammengefasst) und Instrumental. */
@Composable
fun ColumnScope.TeilWahl(abschnitte: List<Abschnitt>, modifier: Modifier, frage: String = "Welcher Teil beginnt? Die Zeit ist schon gemerkt.", abbrechen: () -> Unit, waehlen: (Int) -> Unit) {
    val eintraege = remember(abschnitte) {
        abschnitte.indices.filter { i -> (0 until i).none { j -> abschnitte[j].name == abschnitte[i].name && abschnitte[j].zeilen == abschnitte[i].zeilen } } + Ablauf.INSTRUMENTAL
    }
    T(frage, textStil(16.sp, gewicht = FontWeight.Bold), Modifier.padding(start = 18.dp, end = 14.dp, top = 10.dp))
    SeitenListe(eintraege, 60.dp, modifier, schluessel = "teilwahl", oben = 4.dp, fussHoehe = 82.dp,
        fuss = { s, n, _, zz, v -> Blaetterleiste(s, n, zz, v, mitteText = "Abbrechen", mitteKlein = if (n > 1) "Seite ${s + 1}/$n" else null, onMitte = abbrechen) }
    ) { _, a ->
        Row(
            Modifier.padding(horizontal = 10.dp).fillMaxWidth().height(58.dp).tipp { waehlen(a) }.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AbschnittPille(if (a == Ablauf.INSTRUMENTAL) "Instrumental" else abschnitte[a].name, hoehe = 38.dp, groesse = 15.sp, breite = 128.dp)
            T(if (a == Ablauf.INSTRUMENTAL) "Solo, Zwischenspiel, ohne Gesang" else abschnitte[a].zeilen.firstOrNull { it.isNotBlank() } ?: "", textStil(17.sp, gewicht = FontWeight.Medium), Modifier.weight(1f), zeilen = 1)
        }
        Linie(Modifier.padding(horizontal = 10.dp))
    }
}
