// Helfer für testhandy.sh.
//   node testhandy.js daten <bestand.json> <zielordner>   Testdaten: gleiche Songs, stille WAVs mit echter Länge, nichts gespielt
//   node testhandy.js wo <dump.xml>                       alles Antippbare mit Mitte, Text und Zustand
//   node testhandy.js tasten <adb> <bestand.json>         auf jeder Seite mit Tastatur tippen: Feld zu sehen? Ein Druck zur Setliste? Text noch da?
const fs = require("fs"), path = require("path");
const [, , was, quelle, ziel] = process.argv;

if (was === "daten") {
  const P = "show.jangregersen.buehne", T = "/data/local/tmp/triktrak", RATE = 44100, F = 4; // Stereo, 16 Bit
  const b = JSON.parse(fs.readFileSync(quelle, "utf8"));
  fs.rmSync(ziel, { recursive: true, force: true }); fs.mkdirSync(path.join(ziel, "musik"), { recursive: true });
  const aussen = [`cd ${T}/musik`];
  for (const s of b.songs) {
    // Nur der WAV-Kopf reist über adb, die Stille dahinter entsteht auf dem Test-Handy.
    const n = Math.round(s.dauerMs * RATE / 1000) * F, k = Buffer.alloc(44);
    k.write("RIFF", 0); k.writeUInt32LE(36 + n, 4); k.write("WAVEfmt ", 8); k.writeUInt32LE(16, 16); k.writeUInt16LE(1, 20); k.writeUInt16LE(2, 22);
    k.writeUInt32LE(RATE, 24); k.writeUInt32LE(RATE * F, 28); k.writeUInt16LE(F, 32); k.writeUInt16LE(16, 34); k.write("data", 36); k.writeUInt32LE(n, 40);
    fs.writeFileSync(path.join(ziel, "musik", s.id + ".wav"), k);
    aussen.push(`truncate -s ${44 + n} ${s.id}.wav`);
    s.pfad = `file:///data/data/${P}/files/musik/${s.id}.wav`;
    s.ansageVorher = ""; s.ansageNachher = "";
  }
  for (const g of b.gigs) for (const t of g.sets) for (const e of t.eintraege) e.gespielt = false;
  aussen.push(`chmod -R 755 ${T}`);
  const innen = [
    "mkdir -p files/musik; rm -f files/*.txt files/*.json files/*.davor", `cp ${T}/bestand.json files/bestand.json`, "cd files/musik",
    `for f in ${T}/musik/*.wav; do n=\${f##*/}; g=$(stat -c %s $f); [ "$(stat -c %s $n 2>/dev/null)" = "$g" ] || { head -c 44 $f > $n; truncate -s $g $n; }; done`
  ];
  fs.writeFileSync(path.join(ziel, "bestand.json"), JSON.stringify(b));
  fs.writeFileSync(path.join(ziel, "aussen.sh"), aussen.join("\n") + "\n");
  fs.writeFileSync(path.join(ziel, "innen.sh"), innen.join("\n") + "\n");
  console.log(path.basename(quelle), "·", b.songs.length, "Songs,", b.gigs.length, "Gigs");
}

if (was === "wo") for (const [node] of fs.readFileSync(quelle, "utf8").matchAll(/<node [^>]*>/g)) {
  const a = s => (node.match(new RegExp(` ${s}="([^"]*)"`)) || [, ""])[1];
  const text = a("text"), wort = a("content-desc"), [x1, y1, x2, y2] = (a("bounds").match(/\d+/g) || []).map(Number);
  if (!text && !wort && a("clickable") !== "true" && a("checkable") !== "true") continue;
  console.log(`${(x1 + x2) >> 1},${(y1 + y2) >> 1}`.padEnd(9), (text || (wort ? `[${wort}]` : "·")).slice(0, 90), a("checkable") === "true" ? (a("checked") === "true" ? "AN" : "AUS") : "");
}

if (was === "tasten") {
  const sh = b => require("child_process").execFileSync(quelle, ["-s", "emulator-5580", "exec-out", b], { encoding: "utf8", maxBuffer: 1e7 });
  const warte = ms => Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0, ms);
  const klar = s => s.replace(/&quot;/g, '"').replace(/&apos;|&#39;/g, "'").replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&amp;/g, "&");
  const seite = () => [...sh("uiautomator dump --compressed /dev/tty 2>/dev/null").matchAll(/<node [^>]*>/g)].map(([n]) => {
    const a = s => klar((n.match(new RegExp(` ${s}="([^"]*)"`)) || [, ""])[1]), [x1, y1, x2, y2] = (a("bounds").match(/\d+/g) || []).map(Number);
    return { text: a("text"), wort: a("content-desc"), feld: a("class").endsWith("EditText"), marke: a("focused") === "true", x: (x1 + x2) >> 1, y: (y1 + y2) >> 1, h: y2 - y1 };
  });
  const finde = (s, k) => s.find(n => typeof k === "function" ? k(n) : n.text === k || n.wort === k);
  // Auslesen dauert am längsten, darum merkt sich tipp, wo ein Knopf war. Trifft er daneben, fällt es beim nächsten pruefe auf.
  const bekannt = {};
  let zuletzt = 0;
  // Nach jedem Seitenwechsel gilt 0,7 s lang kein Tipp (Tippsperre). Das Auslesen allein dauert schon länger.
  const tu = b => { warte(Math.max(0, zuletzt + 850 - Date.now())); sh(b); zuletzt = Date.now(); };
  const tipp = (k, lang) => {
    const n = k.x ? k : bekannt[k] ||= finde(seite(), k) || (() => { throw new Error("nicht da: " + k); })();
    tu(lang ? `input swipe ${n.x} ${n.y} ${n.x} ${n.y} 700` : `input tap ${n.x} ${n.y}`);
  };
  const taste = () => tu("input keyevent 4");
  let fehler = 0;
  const pruefe = (gut, was) => { console.log(gut ? "  ok     " : "  FEHLER ", was); if (!gut) fehler++; };
  /** Oberkante der Tastatur, 0 = zu. */
  const tastatur = () => +(sh("dumpsys window | grep -m1 'type=ime.*visible=true'; true").match(/frame=\[\d+,(\d+)\]/) || [, 0])[1];
  /** Tippt in das Feld mit der Schreibmarke und drückt EINMAL Zurück. [hoehe]: so hoch ist das Feld, wenn nichts es verdeckt. */
  const einDruck = (wo, hoehe) => {
    const feld = finde(seite(), n => n.feld && n.marke);
    pruefe(feld && feld.h >= (hoehe || 30) && feld.y + feld.h / 2 <= tastatur(), `${wo}: Feld ganz zu sehen, über der Tastatur`);
    sh("input text QZ"); taste();
    const s = seite();
    pruefe(finde(s, "Archiv") && !s.some(n => n.feld) && !tastatur(), `${wo}: ein Druck, und die Setliste steht da`);
    return s;
  };
  const b = JSON.parse(fs.readFileSync(ziel, "utf8")), titel = id => b.songs.find(s => s.id === id).titel;
  const gig = b.gigs.filter(g => g.sets[0]?.eintraege.length > 3).pop(), set = gig.sets[0];
  const [, zweiter, dritter] = set.eintraege.map(e => titel(e.songId)), felder = () => seite().filter(n => n.feld);
  taste(); tipp(gig.name); tipp(set.name);

  for (const [i, name] of ["Titel", "Interpret", "Tonart"].entries()) {
    tipp(dritter, true); tipp("Bearbeiten"); const f = felder()[i]; tipp(f); einDruck("Song, " + name, f.h);
  }
  tipp(dritter, true); tipp("Bearbeiten");
  pruefe(felder().filter(f => f.text.includes("QZ")).length === 3, "Song: Titel, Interpret und Tonart sind gespeichert");
  taste(); tipp(zweiter, true); tipp("Notiz schreiben"); einDruck("Notiz");
  tipp(zweiter, true); pruefe(finde(seite(), "QZ"), "Notiz: ist gespeichert");
  taste(); taste(); tipp("Neuer Gig"); einDruck("Neuer Gig");
  taste(); pruefe(!seite().some(n => n.text.includes("QZ")), "Neuer Gig: ohne OK entsteht keiner");
  // Und mitten im Auftritt: Der Song läuft weiter.
  taste(); tipp("Abspielen"); if (!finde(seite(), "Archiv")) taste();
  tipp(dritter, true); tipp("Bearbeiten"); tipp(felder()[2]);
  pruefe(!finde(einDruck("Mitten im Song"), "Abspielen"), "Mitten im Song: er läuft weiter");
  console.log(fehler ? `${fehler} FEHLER` : "0 Fehler"); process.exitCode = fehler ? 1 : 0;
}
