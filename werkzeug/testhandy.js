// Helfer für testhandy.sh.
//   node testhandy.js daten <bestand.json> <zielordner>   Testdaten: gleiche Songs, stille WAVs mit echter Länge, nichts gespielt
//   node testhandy.js wo <dump.xml>                       alles Antippbare mit Mitte, Text und Zustand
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
