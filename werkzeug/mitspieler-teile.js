// Songteile für die Mitspieler-Anzeige aus Studio One (30.12.).
//
//   node werkzeug/mitspieler-teile.js <bestand.json> <ausgabe.txt>
//
// Für jeden Song sucht es die Studio-One-Datei, liest den Arranger-Track und nimmt ihn nur, wenn beides stimmt:
//  1. Arranger (oder Start- bis End-Marker) und fertiger Track sind gleich lang (auf 0,1 s), also derselbe Stand.
//  2. Jeder Teil-Anfang liegt auf einem Click im rechten Kanal des Tracks (auf 40 ms).
// Sonst bleibt der Song ohne Teile: lieber nichts zeigen als etwas Falsches. Studio One wird nur gelesen.
//
// Dazu misst es bei jedem Track, wann links die Band einsetzt (davor laufen nur Ansage und Vorzähler rechts).
//
// Ausgabe, eine Zeile je Song: <songId>|<dauerMs>|<startMs>=<Name>;<startMs>=<Name>…|<bandMs>|<Taktanfänge in ms, mit Komma>
// Die Taktanfänge (Tempo und Taktart aus Studio One) braucht der Fußschalter: „Band weg“ schaltet auf der Eins.
// Auf den Mudita: als files/mitspieler-teile.txt. Selbst eingemessene Teile haben in TrikTrak Vorrang.
// Braucht unzip und ffmpeg im Pfad. Die Ausgabe enthält Jans Daten: nicht einchecken.
const fs = require("fs"), path = require("path"), cp = require("child_process");
const [, , BESTAND, AUS] = process.argv;
if (!AUS) { console.error("node mitspieler-teile.js <bestand.json> <ausgabe.txt>"); process.exit(2); }
const HEIM = process.env.USERPROFILE.replace(/\\/g, "/");
const S1 = HEIM + "/Documents/Studio One", TRACKS = HEIM + "/Music/Backing Tracks/Nothingphone";

const norm = n => n.toLowerCase().normalize("NFC").replace(/ä/g, "ae").replace(/ö/g, "oe").replace(/ü/g, "ue").replace(/\(.*?\)/g, "").replace(/[^a-z0-9]/g, "");
const attr = (t, n) => { const m = t.match(new RegExp("\\b" + n + '="([^"]*)"')); return m ? m[1] : null; };
const tags = (x, n) => x.match(new RegExp("<" + n + "\\b[^>]*>", "g")) || [];
const block = (x, n) => { const m = x.match(new RegExp("<" + n + "\\b[\\s\\S]*?</" + n + ">")); return m ? m[0] : ""; };

const dateien = [];
for (const o of fs.readdirSync(S1)) {
  if (!/^Songs|^SongBauer$/.test(o)) continue;
  for (const d of fs.readdirSync(path.join(S1, o), { withFileTypes: true })) if (d.isDirectory())
    for (const f of fs.readdirSync(path.join(S1, o, d.name))) if (f.endsWith(".song"))
      dateien.push({ pfad: path.join(S1, o, d.name, f), n: norm(f.slice(0, -5)), o: norm(d.name) });
}

const gelesen = {};
/** Mögliche Lesarten: Arranger-Teile in Sekunden ab dem ersten Teil bzw. ab dem Start-Marker, dazu die ganze Länge. */
function arranger(f) {
  if (f in gelesen) return gelesen[f];
  let x;
  try { x = cp.execFileSync("unzip", ["-p", f, "Song/song.xml"], { maxBuffer: 3e8, stdio: ["ignore", "pipe", "ignore"] }).toString("utf8"); } catch (e) { return gelesen[f] = []; }
  const tempi = tags(x, "TempoMapSegment").map(t => [+attr(t, "start") || 0, +attr(t, "tempo")]).filter(t => t[1] > 0);
  const viertel = v => { let s = 0; for (let i = 0; i < tempi.length; i++) { const a = tempi[i][0], e = i + 1 < tempi.length ? tempi[i + 1][0] : Infinity; if (v <= a) break; s += (Math.min(v, e) - a) * tempi[i][1]; } return s; };
  const sek = (t, v) => attr(t, "timeFormat") === "0" ? v : tempi.length ? viertel(v) : v * 0.5;
  const z = (t, n) => +attr(t, n) || 0;
  const l = tags(block(x, "ArrangerTrack"), "ArrangerEvent").map(t => ({ name: (attr(t, "name") || "").trim(), a: sek(t, z(t, "start")), e: sek(t, z(t, "start") + z(t, "length")) })).sort((p, q) => p.a - q.a);
  if (l.length < 2) return gelesen[f] = [];
  const marker = k => { const m = tags(block(x, "MarkerTrack"), "MarkerEvent").find(t => attr(t, "markerType") === k); return m ? sek(m, z(m, "start")) : null; };
  // Taktanfänge über den ganzen Song, aus Taktart und Tempo.
  const arten = tags(x, "TimeSignatureMapSegment").map(t => [+attr(t, "start") || 0, (+attr(t, "numerator") || 4) * 4 / (+attr(t, "denominator") || 4)]);
  if (!arten.length) arten.push([0, 4]);
  const takte = (a, e) => {
    const r = [];
    for (let i = 0; i < arten.length; i++) {
      const bis = i + 1 < arten.length ? arten[i + 1][0] : Infinity;
      for (let v = arten[i][0]; v < bis - 1e-6; v += arten[i][1]) { const s = (tempi.length ? viertel(v) : v * 0.5) - a; if (s > e - a - 0.05) return r; if (s > -0.005) r.push(Math.max(0, s)); }
    }
    return r;
  };
  const lesart = (a, e) => ({ laenge: e - a, takte: takte(a, e), teile: l.filter(t => t.e > a + 0.05 && t.a < e - 0.05).map(t => ({ name: t.name, sek: Math.max(0, t.a - a) })) });
  const wege = [lesart(l[0].a, Math.max(...l.map(t => t.e)))], a = marker("2"), e = marker("3");
  if (a != null && e != null) wege.push(lesart(a, e));
  return gelesen[f] = wege;
}

/** Zeitpunkte der Clicks im rechten Kanal. */
function clicks(wav) {
  const r = cp.spawnSync("ffmpeg", ["-v", "error", "-i", wav, "-af", "pan=mono|c0=c1,highpass=f=700", "-ar", "8000", "-f", "s16le", "-"], { maxBuffer: 3e8 }).stdout;
  const x = new Int16Array(r.buffer, r.byteOffset, r.length >> 1), h = 40, n = Math.floor(x.length / h), e = new Float32Array(n);
  for (let i = 0; i < n; i++) { let s = 0; for (let j = 0; j < h; j++) { const v = x[i * h + j] / 32768; s += v * v; } e[i] = Math.sqrt(s / h); }
  const laut = [...e].sort((a, b) => b - a)[Math.floor(n * 0.01)] || 1, on = [];
  for (let i = 3; i < n; i++) if (e[i] > 0.25 * laut && e[i] > 4 * (Math.max(e[i - 2], e[i - 3]) + 1e-5) && (!on.length || i * h / 8000 - on[on.length - 1] > 0.12)) on.push(i * h / 8000);
  return on;
}

/** Millisekunden, bis links Musik kommt (nur die ersten 90 s). 0 = sofort oder gar nicht. */
function band(wav) {
  const r = cp.spawnSync("ffmpeg", ["-v", "error", "-t", "90", "-i", wav, "-af", "pan=mono|c0=c0", "-ar", "8000", "-f", "s16le", "-"], { maxBuffer: 5e7 }).stdout;
  const x = new Int16Array(r.buffer, r.byteOffset, r.length >> 1), h = 160, e = [];
  for (let i = 0; i + h <= x.length; i += h) { let s = 0; for (let j = 0; j < h; j++) { const v = x[i + j] / 32768; s += v * v; } e.push(Math.sqrt(s / h)); }
  const zweiSek = k => { const t = e.slice(k, k + 100); return Math.sqrt(t.reduce((s, v) => s + v * v, 0) / t.length); };
  let laut = 0;
  for (let k = 0; k + 100 <= e.length; k += 100) laut = Math.max(laut, zweiSek(k));
  if (laut < 0.0005) return 0;
  // Die zwei Sekunden danach höchstens 26 dB leiser als die lauteste Stelle: Bei Riptide rauscht es links lange
  // vor der Musik, bei Disco blendet das Intro wirklich so leise ein.
  const i = e.findIndex((v, k) => v > laut * 0.03 && e[k + 1] > laut * 0.015 && zweiSek(k) > laut * 0.05);
  return i * 20 < 500 ? 0 : i * 20;
}

/** Jans Kürzel in die Wörter, die er auch in seinen Texten benutzt. */
function name(roh) {
  const t = roh.toLowerCase().trim(), k = t.replace(/[^a-zäöü]/g, ""), nr = (t.match(/\d+$/) || [""])[0], mit = n => nr ? `${n} ${nr}` : n;
  if (/^versleise/.test(k)) return "Strophe leise";
  if (/^(vers|strophe)/.test(k)) return mit("Strophe");
  if (/^pre/.test(k)) return "Pre-Chorus";
  if (/^short/.test(k)) return "Kurzer Refrain";
  if (/^(cho|cjo|ref|hook)/.test(k)) return mit("Refrain");
  if (/^(inst|intrs)/.test(k)) return "Instrumental";
  if (/^intro/.test(k)) return "Intro";
  if (/^(outro|ourto)/.test(k)) return "Outro";
  if (/^(end|ens|stop)/.test(k)) return "Schluss";
  if (/^acap/.test(k)) return "A cappella";
  if (/^keychange/.test(k)) return "Tonartwechsel";
  if (/^(bridge|solo|tag|drums|breakdown|ansage|break)/.test(k)) return mit(k[0].toUpperCase() + k.slice(1));
  return "Zwischenteil";
}

const wavs = fs.readdirSync(TRACKS).filter(f => /\.wav$/i.test(f));
const zeilen = [], raus = [];
let mitTeilen = 0, mitBand = 0, mitTakten = 0;
const ohneTakte = [];

/** Geprüfte Teile des Songs als Text oder "" mit Begründung in [raus]. */
function teile(s, wav) {
  const t = norm(s.titel), sek = s.dauerMs / 1000, ohne = grund => { raus.push(`${s.titel}: ${grund}`); return ["", ""]; };
  const eigene = dateien.filter(f => f.n === t || f.o === t || (t.length > 5 && (f.n.startsWith(t) || f.o.startsWith(t))) || (f.n.length > 6 && t.startsWith(f.n)));
  const a = eigene.concat(dateien.filter(f => /^neu/.test(f.o))).flatMap(f => arranger(f.pfad)).filter(a => Math.abs(a.laenge - sek) < 0.1 && a.teile.length > 1);
  if (!a.length) return ohne(eigene.length ? "andere Länge" : "keine Datei");
  const c = clicks(wav);
  const daneben = w => w.teile.filter(p => p.sek > 1 && p.sek < sek - 1 && !c.some(v => Math.abs(v - p.sek) <= 0.04)).length;
  const gut = a.find(w => daneben(w) === 0);
  if (!gut) return ohne(`${daneben(a[0])} von ${a[0].teile.length} Teilen nicht auf dem Click`);
  const einerlei = new Set(gut.teile.map(p => p.name.toLowerCase())).size === 1; // alles „Vers“ genannt: nur zählen
  // Takte nur, wenn sie zu den Clicks passen (mindestens 9 von 10, manche Songs haben Stellen ohne Click).
  const drauf = gut.takte.filter(t => c.some(v => Math.abs(v - t) <= 0.04)).length;
  const takte = drauf >= gut.takte.length * 0.9 ? gut.takte.map(t => Math.round(t * 1000)).join(",") : "";
  if (takte) mitTakten++; else ohneTakte.push(`${s.titel} (${drauf} von ${gut.takte.length})`);
  return [gut.teile.map((p, i) => `${Math.round(p.sek * 1000)}=${einerlei ? `Teil ${i + 1}` : name(p.name)}`).join(";"), takte];
}

for (const s of JSON.parse(fs.readFileSync(BESTAND, "utf8")).songs) {
  const datei = wavs.find(f => f === decodeURIComponent(s.pfad || "").split(/[\/:]/).pop()) || wavs.find(f => norm(f.slice(0, -4)) === norm(s.titel));
  if (!datei) { raus.push(`${s.titel}: Track nicht gefunden`); continue; }
  const wav = TRACKS + "/" + datei, [l, t] = teile(s, wav), b = band(wav);
  if (l) mitTeilen++;
  if (b) mitBand++;
  if (l || b) zeilen.push(`${s.id}|${s.dauerMs}|${l}|${b}|${t}`);
}
fs.writeFileSync(AUS, zeilen.join("\n") + "\n");
console.log(`${mitTeilen} Songs mit geprüften Teilen (${mitTakten} mit Takten, ohne: ${ohneTakte.join(", ") || "keiner"}), ${mitBand} mit Einsatz der Band. Ohne Teile: ${raus.length}\n  ${raus.join("\n  ")}`);
