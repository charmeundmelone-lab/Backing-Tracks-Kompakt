// Entwurf Fußschalter kurz/lang (31.12.). Aufruf: node entwurf.js  → schreibt 1-uebersicht.html, 2-wahl.html, 3-tritt.html
// Danach mit chromium_headless_shell 360x564 bei Faktor 1.3333333 fotografieren (wie werkzeug/render.sh).
const fs = require("fs"), path = require("path"), hier = __dirname;
const font = n => "file:///" + path.resolve(hier, "../../app/src/main/res/font/" + n + ".ttf").replace(/\\/g, "/");
const css = `
@font-face{font-family:T;src:url("${font("barlow_cond_bold")}")}
@font-face{font-family:B;font-weight:500;src:url("${font("barlow_semi_medium")}")}
@font-face{font-family:B;font-weight:700;src:url("${font("barlow_semi_bold")}")}
*{box-sizing:border-box;margin:0}body{width:360px;height:564px;background:#fff;color:#000;font:500 16px B;overflow:hidden}
.kopf{background:#000;color:#fff;height:62px;display:flex;align-items:center;gap:10px;padding:0 10px}
.zur{width:52px;height:44px;border:2.5px solid #fff;border-radius:10px;display:grid;place-items:center}
.et{font:700 13px B;letter-spacing:.09em}.ti{font:26px/28px T}.fuell{flex:1}
.weiss{background:#fff;color:#000;border-radius:10px;padding:10px 12px;font:700 15px B}
.verb{padding:10px 14px 0;font:700 15px B;display:flex;align-items:center;gap:8px}.punkt{width:12px;height:12px;border-radius:50%;background:#000}
.g{display:grid;grid-template-columns:44px 1fr 1fr;gap:8px;padding:8px 14px 0}.sp{font:700 14px B;letter-spacing:.09em;text-align:center}
.b{background:#000;color:#fff;border-radius:10px;font:32px T;display:grid;place-items:center}
.f{height:74px;border:2.5px solid #000;border-radius:14px;font:21px/22px T;display:flex;align-items:center;justify-content:center;text-align:center;padding:4px}
.f.leer{border:1.5px dashed #000;font:500 15px B}.f.an{background:#000;color:#fff}
.seg{display:flex;border:2.5px solid #000;border-radius:12px;height:42px;overflow:hidden}.seg div{flex:1;display:grid;place-items:center;font:700 15px B;border-left:2px solid #000}.seg div:first-child{border:0}.seg .an{background:#000;color:#fff}
.z{margin:6px 14px 0;height:58px;border:1.5px solid #000;border-radius:12px;padding:5px 12px;position:relative}.z.an{background:#000;color:#fff}.z b{font:22px/25px T;display:block}.z span{font:500 15.5px B}.z i{position:absolute;right:12px;top:9px;font:700 12px B;letter-spacing:.08em}
`;
const pfeil = `<svg width="20" height="20" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="2.5"><path d="M13 3 6 10l7 7"/></svg>`;
const kopf = (o, t, r = "") => `<div class="kopf"><div class="zur">${pfeil}</div><div class="fuell"><div class="et">${o}</div><div class="ti">${t}</div></div>${r}</div>`;
const uebersicht = (an, satz) => {
  const r = [["A", "Play / Pause", ""], ["B", "Stopp", "Fertig,<br>nächster Song"], ["C", "Zurück", "Band weg /<br>wieder da"], ["D", "Weiter", "Nächsten Griff<br>groß zeigen"]];
  return kopf("TRIKTRAK", "Fußschalter", `<div class="weiss">Zurücksetzen</div>`) + `<div class="verb"><div class="punkt"></div>${satz}</div>
  <div class="g"><div></div><div class="sp">KURZ</div><div class="sp">LANG</div>${r.map(([b, k, l]) => `<div class="b">${b}</div><div class="f ${an === b + "k" ? "an" : ""}">${k}</div><div class="f ${l ? "" : "leer"} ${an === b + "l" ? "an" : ""}">${l || "frei"}</div>`).join("")}</div>
  <div style="padding:14px 14px 0"><div class="et" style="margin-bottom:5px">LANG HEISST</div><div class="seg"><div>0,4 s</div><div class="an">0,6 s</div><div>1 s</div></div></div>`;
};
const wahl = kopf("TASTER B", "Lang halten") + `<div style="padding:12px 14px 2px"><div class="seg"><div class="an">Spielen</div><div>Anzeige</div><div>Band</div><div>Teile</div></div></div>` +
  [["Fertig, nächster Song", "Blendet aus, der nächste liegt bereit", 1], ["Stopp", "Hält an, zurück zum Anfang", 0, "KURZ AUF B"], ["Play / Pause", "Startet, hält an, spielt weiter", 0, "KURZ AUF A"], ["Von vorn", "Fehlstart: sofort noch mal"], ["Pause anhalten", "Für Ansagen zwischen zwei Songs"], ["Frei", "Lang halten tut nichts"]]
    .map(([t, s, an, i]) => `<div class="z ${an ? "an" : ""}"><b>${t}</b><span>${s}</span>${i ? `<i>${i}</i>` : ""}</div>`).join("");
for (const [n, h] of [["1-uebersicht", uebersicht("", "Verbunden. Tritt drauf zum Ausprobieren.")], ["2-wahl", wahl], ["3-tritt", uebersicht("Dl", "D lang erkannt, 0,8 s gehalten.")]])
  fs.writeFileSync(path.join(hier, n + ".html"), `<!doctype html><html lang="de"><meta charset="utf-8"><style>${css}</style><body>${h}</body></html>`);
