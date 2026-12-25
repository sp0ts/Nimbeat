// Prueba la maqueta: recorre todas las pantallas del índice y la usa como una persona.
//
//   node docs/windows/maqueta/pruebas/probar.js                      todo
//   node docs/windows/maqueta/pruebas/probar.js --capturas carpeta   además guarda una captura de cada pantalla
//   Opciones: --solo=ruta,cola   --uso (solo las pruebas de uso)   --rapido (solo 1180 × 780)   --parte=1/3
//
// Falla si hay errores de consola, desbordes, texto cortado sin puntos suspensivos, textos fuera de la tabla o en el otro
// idioma, contraste menor que AA (4,5:1, o 3:1 en letra grande), controles sin nombre o que el teclado no alcanza, íconos
// fuera del centro, piezas pegadas, columnas corridas, paneles cortados a mitad de una línea o con contenido escondido sin
// avisar, y contenido que asoma alrededor del minirreproductor. El contraste se mide en todo el texto que se ve, también al
// desplazarse: un texto que no se pudo medir es una falla.
const { chromium } = require("playwright");
const fs = require("fs"), path = require("path");

const arg = k => { const a = process.argv.slice(2), i = a.findIndex(x => x === "--" + k || x.startsWith(`--${k}=`)); return i < 0 ? null : a[i].includes("=") ? a[i].split("=")[1] : a[i + 1] && !a[i + 1].startsWith("--") ? a[i + 1] : true; };
const OUT = arg("capturas"), ONLY = arg("solo") ? arg("solo").split(",") : null, QUICK = !!arg("rapido"), USE = !!arg("uso");
const URL = "file://" + path.resolve(__dirname, "../index.html");
const PART = arg("parte") ? arg("parte").split("/").map(Number) : [1, 1];
const SIZES = QUICK ? [["normal", 1180, 780]] : [["normal", 1180, 780], ["grande", 1600, 900], ["min", 820, 580]];
const problems = [], seen = new Set();
let checks = 0, shown = 0, measured = 0;
const fail = (where, what) => { const key = where.split(" ")[0] + what; if (!seen.has(key)) { seen.add(key); problems.push(`${where}: ${what}`); } };

/** Corre dentro de la página: devuelve los problemas de lo que se ve. */
function inspect(mode) {
  const root = document.querySelector(document.querySelector("#win").hidden ? "#shell" : "#win"), out = [], frame = root.getBoundingClientRect();
  const short = e => { const c = [...e.classList].slice(0, 2).join("."); return e.tagName.toLowerCase() + (e.id ? "#" + e.id : "") + (c ? "." + c : "") + " «" + (e.getAttribute("aria-label") || e.textContent || "").trim().replace(/\s+/g, " ").slice(0, 44) + "»"; };
  const covered = e => { const r = e.getBoundingClientRect(); return S.dialog && !e.closest("#over,#fly") || S.fly.length && !e.closest("#fly") || S.dropping && !e.closest("#drop") || S.player && e.closest("#main,#pane,#mini,#dock"); };
  const visible = e => e.checkVisibility({ opacityProperty: false, visibilityProperty: true }) && !covered(e) && !e.closest(".vh,.sprite");
  // Desbordes y texto cortado. En el idioma de prueba no: los ⟦ ⟧ ocupan lugar.
  for (const e of mode === "zz" ? [] : root.querySelectorAll("*")) {
    if (e.closest("svg") || !visible(e)) continue;
    const st = getComputedStyle(e), r = e.getBoundingClientRect(), own = [...e.childNodes].some(n => n.nodeType === 3 && n.data.trim());
    const scrolls = /auto|scroll/.test(st.overflowY);
    if (scrolls && e.scrollWidth > e.clientWidth + 1) out.push("se desplaza hacia el costado: " + short(e));
    if (st.overflowX === "hidden" && !scrolls && st.textOverflow !== "ellipsis" && e.scrollWidth > e.clientWidth + 1 && e.textContent.trim()) out.push("texto cortado sin puntos suspensivos: " + short(e));
    if (st.overflowY === "hidden" && !scrolls && e.scrollHeight > e.clientHeight + 3 && own) out.push("texto cortado por abajo: " + short(e));
    if (own && st.overflowX === "visible" && e.scrollWidth > e.clientWidth + 1 && st.display !== "inline" && e.clientWidth) out.push("texto fuera de su caja: " + short(e));
    if (own || e.matches("button,input")) {
      if (r.width && (r.right > frame.right + 1 || r.left < frame.left - 1) && !e.closest("#ghost")) out.push("fuera de la ventana: " + short(e));
      const box = e.closest(".flyout,.dlg,.card,.group,.tabs,.pane,.dock,.mini,.wzmain,.osmenu,.strip,.side,.srow,.btn,.pick");
      if (box && box !== e) { const b = box.getBoundingClientRect(); if (r.width && (r.right > b.right + 1.5 || r.left < b.left - 1.5) && !e.matches(".yl,.pt") && !e.closest(".eqlab")) out.push(`se sale de ${short(box).split(" ")[0]}: ` + short(e)); }
    }
  }
  // Superposición de controles hermanos.
  for (const box of mode === "zz" ? [] : root.querySelectorAll(".row,.head,.right,.mini,.end,.libbar,.chips,.srow,.erow,.tr,.qtitle,footer,.meta,.syncbar,.selbar,.tabs,.ptitle,.hero,.group,.pctl,.inner,.side")) {
    if (!visible(box)) continue;
    const kids = [...box.children].filter(e => visible(e) && getComputedStyle(e).position === "static" && getComputedStyle(e).display !== "inline");
    for (let i = 1; i < kids.length; i++) { const a = kids[i - 1].getBoundingClientRect(), b = kids[i].getBoundingClientRect(); if (Math.min(a.right, b.right) - Math.max(a.left, b.left) > 2 && Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top) > 2) out.push(`se superponen ${short(kids[i - 1])} y ${short(kids[i])}`); }
  }
  // Íconos: centrados en su botón; al lado de un texto, a la misma altura que el botón.
  const mid = r => [r.left + r.width / 2, r.top + r.height / 2], z = scale();
  for (const e of root.querySelectorAll("button,.ico,.box,.pp,.check i,.wz ol i")) {
    if (!visible(e)) continue;
    const kids = [...e.children].filter(k => visible(k) && getComputedStyle(k).position !== "absolute"), icons = kids.filter(k => k.matches("svg.i")), st = getComputedStyle(e);
    if (!icons.length || !st.display.includes("flex")) continue;
    const alone = kids.length === 1 && !e.textContent.trim(), [x, y] = mid(e.getBoundingClientRect());
    for (const k of icons) { const [a, b] = mid(k.getBoundingClientRect()); if (alone && Math.abs(a - x) / z > 1.5) out.push(`ícono corrido ${((a - x) / z).toFixed(1)} px al costado: ` + short(e)); if ((alone || !st.flexDirection.startsWith("column")) && Math.abs(b - y) / z > 1.5) out.push(`ícono corrido ${((b - y) / z).toFixed(1)} px de alto: ` + short(e)); }
  }
  // Separación: una pieza con forma propia no toca a la de abajo.
  const SHAPE = ".tabs,.field,.fieldw,.banner,.group,.card,.btn,.pick,.browser,.webview,.chips,.skrows,.boxed,.code,.ring,.choices,.kinds,.themes,.swatches,.outs,.optg,.tiles,.covers,.songs,.picks,.libbar,details,.libtop > *";
  for (const box of root.querySelectorAll(".dbody,.inner,.libtop,.wzbody,.tracks,.files,.meta,.soundfly .scroll,.filterfly,.card,.srccloud,.lyrpage,.pctl,.found > div,.listening")) {
    if (!visible(box)) continue;
    const kids = [...box.children].filter(e => visible(e) && e.getBoundingClientRect().height > 1 && !["absolute", "fixed", "sticky"].includes(getComputedStyle(e).position));
    for (let i = 1; i < kids.length; i++) { const [p, q] = [kids[i - 1], kids[i]], edge = e => (e.matches(".two") ? e.firstElementChild : e.matches(".labrow") ? e.querySelector(".glab") : e).getBoundingClientRect(), a = edge(p), b = edge(q), gap = (b.top - a.bottom) / z; if ((p.matches(SHAPE) || q.matches(SHAPE)) && b.top > a.top + 2 && Math.min(a.right, b.right) - Math.max(a.left, b.left) > 2 && gap < 3.5) out.push(`piezas pegadas, ${gap.toFixed(1)} px: ${short(p)} y ${short(q)}`); }
  }
  // Columnas: la duración de cada fila de la cola y los títulos de las dos columnas de Atajos.
  const spread = list => list.length ? (Math.max(...list) - Math.min(...list)) / z : 0;
  for (const q of root.querySelectorAll(".queue")) if (visible(q)) { const d = spread([...q.querySelectorAll(".qrow > .num")].map(e => e.getBoundingClientRect().right)); if (d > 1.5) out.push(`columna corrida ${d.toFixed(0)} px: duración en la cola`); }
  for (const k of root.querySelectorAll(".keys")) if (visible(k)) { const tops = {}; for (const e of k.querySelectorAll(".glab")) { const r = e.getBoundingClientRect(), c = Math.round(r.left); tops[c] = Math.min(tops[c] ?? 1e9, r.top); } const d = spread(Object.values(tops)); if (d > 1.5) out.push(`columna corrida ${d.toFixed(0)} px: títulos de Atajos`); }
  // Paneles que se desplazan: terminan en una fila entera, avisan que hay más y usan todo el alto que tienen.
  for (const e of mode === "zz" ? [] : root.querySelectorAll("*")) {
    if (!/auto|scroll/.test(getComputedStyle(e).overflowY) || !visible(e) || e.scrollHeight - e.clientHeight < 5 || e.matches(".scr,.ylist,.you,.nvlist,.picks,#lyrics,.syncl,.cands,textarea,.pnothing") || e.closest(".queue") || e.matches(".lyr .scroll")) continue;
    if (e.matches(".flyout.menu")) { out.push("menú que no cabe: " + short(e)); continue; }
    if (!e.matches("[data-more]")) { out.push("panel cortado sin aviso de que hay más: " + short(e)); continue; }
    const r = e.getBoundingClientRect(), arrow = e.nextElementSibling?.querySelector(".moreb");
    if (e.scrollTop + e.clientHeight < e.scrollHeight - 8 && !(arrow && arrow.checkVisibility({ visibilityProperty: true }) && arrow.getBoundingClientRect().height)) out.push("panel cortado sin la flecha de «hay más»: " + short(e));
    if (!e.scrollTop) { const w = document.createTreeWalker(e, NodeFilter.SHOW_TEXT), g = document.createRange(); while (w.nextNode()) { if (!w.currentNode.data.trim()) continue; g.selectNodeContents(w.currentNode); for (const l of g.getClientRects()) if (l.top < r.bottom - 2 && l.bottom > r.bottom + 2) out.push(`línea partida al final de ${short(e).split(" ")[0]}: «${w.currentNode.data.trim().slice(0, 40)}»`); } }
    const holder = e.closest(".flyout,.dlg,.wzmain") || e.parentElement, h = holder.getBoundingClientRect(), last = e.nextElementSibling.getBoundingClientRect().bottom;
    const room = holder.matches(".flyout") ? holder.matches(".up") ? h.top - frame.top - 52 * z : frame.bottom - h.bottom - 16 * z : holder.matches(".dlg") ? frame.height - h.height - 64 * z : holder.matches(".wzmain") ? 0 : h.bottom - last - (r.top - h.top < 0 ? 0 : 0);
    if (room / z > 95) out.push(`panel cortado con ${Math.round(room / z)} px libres: ` + short(e));
  }
  // Alrededor del minirreproductor se ve solo el fondo.
  const mini = root.querySelector("#mini .mini");
  if (mini && visible(mini) && !S.player && !S.dialog && !S.fly.length && !S.dropping) {
    const m = mini.getBoundingClientRect(), around = [];
    for (let x = frame.left + 4; x < frame.right - 3; x += 9) around.push([x, frame.bottom - 5]);
    for (let y = m.top + 26 * z; y < frame.bottom - 3; y += 6) around.push([frame.left + 5, y], [frame.right - 5, y]);
    const peeks = around.map(([x, y]) => document.elementFromPoint(x, y)).find(e => e && e.closest("#main,#pane,#dock"));
    if (peeks) out.push("asoma alrededor del minirreproductor: " + short(peeks));
  }
  // Un texto de la app no se corta con puntos suspensivos: solo los nombres y otros datos.
  if (mode !== "zz") {
    if (!window.FIXED?.[mode]) (window.FIXED ||= {})[mode] = [new Set(Object.values(TX).map(p => p[mode === "en" ? 1 : 0]).filter(x => !x.includes("{"))), Object.values(TX).map(p => p[mode === "en" ? 1 : 0]).filter(x => x.includes("{") && x.replace(/\{\d\}/g, "").trim().length > 5).map(x => new RegExp("^" + x.replace(/[.*+?^$()|[\]\\]/g, "\\$&").replace(/\{\d\}/g, "[\\d.,:]+") + "$"))];
    const [plainTexts, withNumbers] = window.FIXED[mode], outs = new Set(OUTPUTS.flatMap(o => [L(o.name), L(o.short || o.name)]));
    for (const e of root.querySelectorAll("*")) { const st = getComputedStyle(e); if (st.textOverflow !== "ellipsis" || st.overflowX !== "hidden" || !visible(e) || e.scrollWidth <= e.clientWidth + 1) continue; const text = e.textContent.replace(/[\u00a0]/g, " ").trim(); if (plainTexts.has(text) || outs.has(text) || withNumbers.some(x => x.test(text))) out.push(`texto de la app cortado con puntos suspensivos: «${text}»`); }
  }
  // Nombre accesible y alcance con el teclado.
  const controls = [...root.querySelectorAll("button,input,textarea,a[href],summary,[role=slider]")].filter(e => visible(e) && !e.closest("[aria-hidden=true]"));
  for (const e of controls) {
    const label = e.getAttribute("aria-label") || (e.id && document.querySelector(`label[for="${e.id}"]`)?.textContent) || e.closest("label")?.textContent || (e.matches("input") ? "" : e.textContent);
    if (!label?.trim()) out.push("control sin nombre: " + short(e));
    if (e.tabIndex < 0 && !e.disabled) { const rove = e.closest("[data-rove]"); if (!rove || !rove.querySelector('[tabindex="0"]')) out.push("el teclado no llega: " + short(e)); }
  }
  for (const e of root.querySelectorAll("[data-a]")) if (!ACT[e.dataset.a]) out.push("botón sin acción: " + short(e));
  for (const e of root.querySelectorAll('[data-a="fly"]')) if (!FLY[e.dataset.v]) out.push("menú que no existe: " + e.dataset.v);
  for (const e of root.querySelectorAll('[data-a="dialog"]')) if (!DIALOG[e.dataset.v]) out.push("diálogo que no existe: " + e.dataset.v);
  for (const e of root.querySelectorAll('[data-a="go"]')) if (!PAGES[e.dataset.v] && e.dataset.v !== "biblioteca") out.push("pantalla que no existe: " + e.dataset.v);
  const quotes = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
  while (quotes.nextNode()) if (/[^\u202f\u27e7]»/.test(quotes.currentNode.data) && !quotes.currentNode.parentElement.closest("pre,textarea,.mono")) out.push("comilla pegada a la letra: «" + quotes.currentNode.data.trim().slice(0, 40));
  // Textos: en el idioma de prueba, todo lo que no sea un dato va entre ⟦ ⟧; en los otros, nada del idioma contrario.
  const texts = [];
  const walk = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
  while (walk.nextNode()) { const n = walk.currentNode, e = n.parentElement; if (n.data.trim() && !e.closest("style,.sprite,[data-lyric],#ghost,#tip,textarea,pre,svg")) texts.push([n.data.trim(), e]); }
  for (const e of root.querySelectorAll("[aria-label],[placeholder],[data-tip]")) if (!e.matches("[data-lyric]")) for (const a of ["aria-label", "placeholder", "data-tip"]) if (e.getAttribute(a)) texts.push([e.getAttribute(a), e]);
  if (mode === "zz") {
    if (!window.DATA_WORDS) { const all = []; const deep = v => { if (typeof v === "string") all.push(v); else if (v && typeof v === "object") Object.values(v).forEach(deep); }; deep([ALBUMS, CATALOG, MIXES, SOURCES, MORE_SOURCES, PLAYLISTS, HISTORY, OUTPUTS, OLD_DAC, PRESETS, HEADPHONES, RESTING, LICENSES.map(x => x[0]), FORMATS, KINDS, EXPLORER, S.search.recent, S.playlists]); window.DATA_WORDS = [...new Set(all.map(x => x.trim()).filter(x => x.length > 1))].sort((a, b) => b.length - a.length); }
    const NAMES = ["Nimbeat", "MQA", "ReplayGain", "Crossfeed", "AutoEQ", "DLNA", "DoP", "DSD", "Dropbox", "Tidal", "Plex", "SMB", "SFTP", "FTP", "WebDAV", "WASAPI", "FLAC", "WAV", "MP3", "AAC", "LRCLIB", "soxr", "zz", "Realtek HD Audio", "Spotify", "Apple Music", "github.com/sp0ts/Nimbeat", "link.tidal.com", "BKZDR", "K7QF", "SHA256:", "Este PC", "Descargas", "Documentos", "Música", "Musica", "Videos", "Copias", "Fotos", "Viaje al sur", "Fiesta 2019", "Radio.pls", "Español", "English", "ana", "kbps", "kHz", "bit", "Ctrl", "Alt", "Esc", "F10", "EQ", "Hz", "dB", "GB", "MB", "min", "Alta", "Domingo", "Verano", "Windows", "Mudanza", "Clara Vidal", "PCM", "Un vestido y un amor", "Fuerza natural", "Sennheiser HD 650", "Navidrome", "Q", "Oficina", "en vivo"];
    for (const [text, e] of texts) { let rest = text.replace(/⟦[^⟧]*(⟧|$)/g, " ").replace(/^[^⟦]*⟧/, " "); if (/^SHA256:/.test(rest.trim())) continue; for (const w of [...NAMES, ...window.DATA_WORDS].sort((a, b) => b.length - a.length)) if (rest.includes(w)) rest = rest.split(w).join(" "); rest = rest.replace(/\S*[A-Za-z0-9]{30,}|u7V\S*|\S*[\\/]\S*|\.\w{2,4}\b/g, " ").replace(/[^A-Za-zÀ-ÿ]/g, ""); if (rest.length > 1) out.push(`texto fuera de la tabla: «${text.slice(0, 60)}» (${rest.slice(0, 20)}) en ${short(e).split(" ")[0]}`); }
  } else {
    if (!window.OTHER) { window.OTHER = {}; for (const [k, i] of [["es", 1], ["en", 0]]) window.OTHER[k] = new Set(Object.values(TX).filter(p => p[0] !== p[1] && p[i].length > 3 && !Object.values(TX).some(q => q[1 - i] === p[i])).map(p => p[i])); }
    for (const [raw, e] of texts) { const text = raw.replace(/\u00a0/g, " ").replace(/\u202f/g, ""); if (window.OTHER[mode].has(text) && !e.closest('.songs,.queue,.tile,.erow,.qk,.dir,.pickrow')) out.push(`texto en el otro idioma: «${text}» en ${short(e).split(" ")[0]}`); }
  }
  return [...new Set(out)];
}

/**
 * Lo que hace falta para medir el contraste: cada línea de texto que se ve, con su color y su tamaño. Si algo que flota la tapa
 * en parte, va solo lo que queda a la vista. `window.SEEN` junta lo ya medido de esta pantalla, para no repetirlo al desplazarse.
 */
function textBoxes(first) {
  if (first) window.SEEN = new Map();
  const root = document.querySelector(document.querySelector("#win").hidden ? "#shell" : "#win"), frame = document.querySelector("#frame").getBoundingClientRect(), out = [], CELL = 12;
  const blocked = e => S.dialog && !e.closest("#over,#fly") || S.fly.length && !e.closest("#fly") || S.dropping && !e.closest("#drop") || S.player && e.closest("#main,#pane,#mini,#dock");
  /** Lo que se ve de `e` después de los recortes de sus contenedores. */
  const clip = e => { let c = [frame.left, frame.top, frame.right, frame.bottom]; for (let p = e; p && p !== root; p = p.parentElement) { const st = getComputedStyle(p); if (st.position === "fixed") break; if (p !== e && st.overflowX === "visible" && st.overflowY === "visible") continue; if (st.overflowX === "visible") continue; const r = p.getBoundingClientRect(); c = [Math.max(c[0], r.left), Math.max(c[1], r.top), Math.min(c[2], r.right), Math.min(c[3], r.bottom)]; } return c; };
  const solid = e => { for (let p = e; p && p !== root; p = p.parentElement) if (getComputedStyle(p).opacity === "0") return false; return true; };   // un botón que aparece al pasar el mouse no tapa
  const push = (node, e, text, rects, color, key) => {
    const st = getComputedStyle(e), svg = e.closest("svg"), size = parseFloat(st.fontSize) * (svg ? svg.getBoundingClientRect().width / svg.viewBox.baseVal.width : 1), c = clip(e);
    let alpha = 1; for (let p = e; p && p !== root; p = p.parentElement) alpha *= +getComputedStyle(p).opacity;
    rects.forEach((r, n) => {
      const id = key + "|" + n, was = SEEN.get(node) || SEEN.set(node, new Set()).get(node);
      const x0 = Math.max(r.left, c[0]), x1 = Math.min(r.right, c[2]), y0 = Math.max(r.top, c[1]), y1 = Math.min(r.bottom, c[3]);
      if (was.has(id) || x1 - x0 < 1 || y1 - y0 < Math.min(8, r.height * .6)) return;
      const free = x => [.22, .5, .78].map(k => y0 + (y1 - y0) * k).every(y => { const top = document.elementsFromPoint(x, y).find(solid); return !top || e.contains(top) || top.contains(e) || e.parentElement.contains(top) && top.closest("svg,i") || svg && top.closest("svg") === svg; });
      const cells = Math.max(1, Math.round((x1 - x0) / CELL)), w = (x1 - x0) / cells; let from = null, any = false;
      for (let i = 0; i <= cells; i++) { const ok = i < cells && free(x0 + w * (i + .5)); if (ok && from === null) from = x0 + w * i; if (!ok && from !== null) { any = true; out.push({ text: text.slice(0, 40), color, alpha, big: size >= 24 || size >= 18.66 && +st.fontWeight >= 700, size, x: from - frame.left, y: y0 - frame.top + 1.5, w: x0 + w * i - from, h: y1 - y0 - 3 }); from = null; } }
      if (any) was.add(id);
    });
  };
  const walk = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
  while (walk.nextNode()) {
    const n = walk.currentNode, e = n.parentElement;
    if (!n.data.trim() || e.closest(".sprite,.vh,style,textarea,#ghost,#tip,[disabled]") || !e.checkVisibility({ opacityProperty: true, visibilityProperty: true }) || blocked(e)) continue;
    const range = document.createRange(); range.selectNodeContents(n);
    push(n, e, n.data.trim(), [...range.getClientRects()].filter(r => r.width > 1), e.closest("svg") ? getComputedStyle(e).fill : getComputedStyle(e).color, "t");
  }
  for (const e of root.querySelectorAll("input:not([type=range]),textarea")) {
    if (e.disabled || !e.checkVisibility({ opacityProperty: true }) || blocked(e) || !(e.value || e.placeholder)) continue;
    const r = e.getBoundingClientRect(), high = Math.min(r.height, 20), rect = { left: r.left, right: Math.min(r.right, r.left + 60), width: 60, height: high, top: r.top + (e.matches("textarea") ? 18 : (r.height - high) / 2) }; rect.bottom = rect.top + high;
    push(e, e, e.value || e.placeholder, [rect], getComputedStyle(e, e.value ? null : "::placeholder").color, "i");
  }
  return out;
}
/** Baja una pantalla en lo que se desplaza; la primera vez, si algo no empieza arriba (la letra), lo sube. Falso al llegar al final. */
function scrollOn(first) {
  let moved = false;
  for (const e of document.querySelectorAll("#stage *")) {
    if (e.scrollHeight - e.clientHeight < 5 || !/auto|scroll/.test(getComputedStyle(e).overflowY) || !e.checkVisibility() || e.closest("[inert]") || e.matches("textarea")) continue;
    if (S.dialog && !e.closest("#over") || S.fly.length && !e.closest("#fly") || S.player && e.closest("#main,#pane,#dock")) continue;
    const top = e.scrollTop; if (first && top > 0) { e.scrollTop = 0; moved = true; continue; } e.scrollTop = top + e.clientHeight * .7; if (e.scrollTop > top + 1) moved = true;
  }
  return moved;
}
/** Los textos que se ven y no se midieron en ningún momento. */
function unmeasured() {
  const root = document.querySelector(document.querySelector("#win").hidden ? "#shell" : "#win"), out = [], walk = document.createTreeWalker(root, NodeFilter.SHOW_TEXT), frame = root.getBoundingClientRect();
  while (walk.nextNode()) {
    const n = walk.currentNode, e = n.parentElement;
    if (!n.data.trim() || SEEN.get(n)?.size || e.closest(".sprite,.vh,style,textarea,#ghost,#tip,[disabled],.nvlist") || !e.checkVisibility({ opacityProperty: true, visibilityProperty: true })) continue;
    if (S.dialog && !e.closest("#over") || S.fly.length && !e.closest("#fly") || S.dropping && !e.closest("#drop") || S.player && e.closest("#main,#pane,#mini,#dock")) continue;
    if (S.dock && innerWidth < 1100 && e.closest("#main")) continue;   // la cola lateral tapa la página en una ventana angosta
    const range = document.createRange(); range.selectNodeContents(n); const r = range.getBoundingClientRect();
    if (r.width < 2 || r.right < frame.left || r.left > frame.right) continue;
    out.push("texto sin medir: «" + n.data.trim().slice(0, 40) + "»");
  }
  return out;
}
/** Mide cada texto contra el peor fondo que tiene detrás, en una captura sin letras. */
async function contrastOf(lab, png, boxes) {
  return lab.evaluate(async ({ png, boxes }) => {
    const img = new Image(); img.src = "data:image/png;base64," + png; await img.decode();
    const c = document.createElement("canvas"); c.width = img.width; c.height = img.height;
    const g = c.getContext("2d", { willReadFrequently: true }); g.drawImage(img, 0, 0);
    const lin = v => (v /= 255) <= .04045 ? v / 12.92 : ((v + .055) / 1.055) ** 2.4, lum = p => .2126 * lin(p[0]) + .7152 * lin(p[1]) + .0722 * lin(p[2]);
    const out = [];
    for (const b of boxes) {
      const m = b.color.match(/[\d.]+/g).map(Number), a = (m[3] ?? 1) * b.alpha, x = Math.max(0, Math.floor(b.x)), y = Math.max(0, Math.floor(b.y)), w = Math.min(c.width - x, Math.ceil(b.w)), h = Math.min(c.height - y, Math.ceil(b.h));
      if (w < 1 || h < 1) continue;
      const d = g.getImageData(x, y, w, h).data, all = [];
      for (let i = 0; i < d.length; i += 4 * Math.max(1, Math.floor(d.length / 4 / 260))) { const bg = [d[i], d[i + 1], d[i + 2]], fg = bg.map((v, k) => m[k] * a + v * (1 - a)), p = lum(fg), q = lum(bg); all.push((Math.max(p, q) + .05) / (Math.min(p, q) + .05)); }
      all.sort((p, q) => p - q);
      const worst = all[Math.floor(all.length * .05)];   // se ignora el 5 % de píxeles sueltos (bordes de un ícono vecino)
      if (worst < (b.big ? 3 : 4.5) - .02) out.push(`contraste ${worst.toFixed(2)} en «${b.text}» (${b.size.toFixed(1)} px)`);
      if (b.size < 10.9) out.push(`letra muy chica, ${b.size.toFixed(1)} px: «${b.text}»`);
    }
    return out;
  }, { png, boxes });
}

async function openPage(browser, w, h, theme, lang, demo = "ok", profile = "audiophile") {
  const page = await browser.newPage({ viewport: { width: w + 24, height: h + 24 }, reducedMotion: "reduce" });
  page.where = "arranque";
  page.on("console", m => { if (m.type() === "error" || m.type() === "warning") fail(page.where, "consola: " + m.text().slice(0, 200)); });
  page.on("pageerror", e => fail(page.where, "error: " + e.message.slice(0, 200)));
  await page.goto(`${URL}?frozen=1&size=llenar&theme=${theme}&lang=${lang}&demo=${demo}&profile=${profile}`);
  await page.evaluate(() => document.fonts.ready);
  return page;
}

const HIDE = `html body #stage .frame *:not(#x){color:transparent!important;text-shadow:none!important;caret-color:transparent!important}.frame text{fill:transparent!important}.frame ::placeholder{color:transparent!important}.frame .moreb{visibility:hidden!important}`;
/** Mide el contraste de lo que se ve, baja, y sigue hasta el final. */
async function readAll(page, lab) {
  for (let step = 0; step < 40; step++) {
    const boxes = await page.evaluate(first => { const s = document.createElement("style"); s.textContent = "#stage *{pointer-events:auto!important}#stage .title,#stage .drag,#stage .snackw,#stage .moreline,#stage .moreline *,#stage .rail:empty{pointer-events:none!important}"; document.head.append(s); const out = window.textBoxes(first); s.remove(); return out; }, step === 0);
    measured += boxes.length;
    if (boxes.length) {
      await page.evaluate(css => { const s = document.createElement("style"); s.id = "notext"; s.textContent = css; document.head.append(s); return new Promise(done => requestAnimationFrame(() => requestAnimationFrame(done))); }, HIDE);
      const png = await page.locator("#frame").screenshot();
      await page.evaluate(() => document.querySelector("#notext").remove());
      for (const p of await contrastOf(lab, png.toString("base64"), boxes)) fail(page.where, p);
    }
    if (!await page.evaluate(first => window.scrollOn(first), step === 0)) break;
  }
  for (const p of await page.evaluate(() => window.unmeasured())) fail(page.where, p);
}

async function screens(browser) {
  const runs = [];
  for (const [size, w, h] of SIZES) for (const theme of ["light", "dark"]) for (const lang of ["es", "en"]) runs.push([size, w, h, theme, lang, "audiophile"]);
  // El perfil Esencial cambia textos y opciones: se recorre entero en el tamaño inicial y, si no es la corrida rápida, en el mínimo.
  runs.push(["normal", 1180, 780, "light", "es", "essential"]);
  if (!QUICK) runs.push(["min", 820, 580, "dark", "es", "essential"]);
  const mine = runs.filter((_, i) => i % PART[1] === PART[0] - 1);
  await Promise.all([0, 1, 2].map(async () => { for (let r; (r = mine.shift());) await oneRun(browser, ...r); }));
}
async function oneRun(browser, size, w, h, theme, lang, profile) {
  const lab = await browser.newPage(), page = await openPage(browser, w, h, theme, lang, "ok", profile);
  await page.addScriptTag({ content: [textBoxes, scrollOn, unmeasured].join("\n") });
  const list = (await page.evaluate(() => FLAT.map(([id, , states]) => [id, states || []]))).filter(([id]) => !ONLY || ONLY.includes(id));
  for (const [id, states] of list) for (const demo of ["ok", ...states]) {
    page.where = `${id}${demo === "ok" ? "" : "/" + demo} [${size}, ${theme}, ${lang}${profile === "essential" ? ", Esencial" : ""}]`;
    await page.evaluate(([id, demo]) => { S.demo = demo; show(id); }, [id, demo]);
    const now = await page.evaluate(() => TOOL.now);
    if (now !== id) fail(page.where, "abre otra pantalla: " + now);
    for (const p of await page.evaluate(inspect, lang)) fail(page.where, p);
    if (lang === "es" && theme === "light" && size === "normal") {   // el idioma de prueba, una vez por pantalla
      await page.evaluate(([id]) => { S.lang = "zz"; show(id); }, [id]);
      for (const p of await page.evaluate(inspect, "zz")) fail(page.where, p);
      await page.evaluate(([id]) => { S.lang = "es"; show(id); }, [id]);
    }
    if (OUT && profile === "audiophile") { const dir = path.join(OUT, `${w}x${h}`, `${theme === "light" ? "claro" : "oscuro"}-${lang}`); fs.mkdirSync(dir, { recursive: true }); await page.locator("#frame").screenshot({ path: path.join(dir, id + (demo === "ok" ? "" : "-" + { empty: "vacio", loading: "cargando", error: "error" }[demo]) + ".png") }); }
    await readAll(page, lab);
    checks++;
  }
  await page.close(); await lab.close();
  if (arg("detalle")) { console.log(problems.slice(shown).join("\n")); shown = problems.length; }
  console.log(`${size} ${w} × ${h}, ${theme}, ${lang}${profile === "essential" ? ", Esencial" : ""}: listo. Van ${checks} pantallas, ${measured} textos medidos y ${problems.length} problemas`);
}

// ---------------------------------------------------------------- pruebas de uso

async function use(browser) {
  const page = await openPage(browser, 1180, 780, "dark", "es");
  const st = f => page.evaluate(f), show = id => page.evaluate(id => show(id), id), $ = s => page.locator("#stage " + s);
  let n = 0;
  const test = async (name, f) => { page.where = "uso"; n++; try { await f(); } catch (e) { fail("uso", `${name}: ${e.message.split("\n")[0]}`); } };
  const is = (a, b, what = "") => { if (JSON.stringify(a) !== JSON.stringify(b)) throw new Error(`${what} se esperaba ${JSON.stringify(b)} y salió ${JSON.stringify(a)}`); };
  const p = () => st(() => S.hist[S.at].p);

  await test("navegar y volver", async () => {
    await show("inicio");
    await $("#pane button:has-text('Biblioteca')").click(); is(await p(), "albumes");
    await $("#main .tile .name").first().click(); is(await p(), "album");
    await $("#main .link.strong").click(); is(await p(), "artista");
    await page.keyboard.press("Alt+ArrowLeft"); is(await p(), "album");
    await $("#title [aria-label=Volver]").click(); is(await p(), "albumes");
    await page.keyboard.press("Alt+ArrowRight"); is(await p(), "album");
    await $("#pane button:has-text('Tú')").click(); is(await p(), "tu");
    await $("#pane button:has-text('Biblioteca')").click(); is(await p(), "album", "la pestaña recuerda dónde quedó:");
    await $("#pane button:has-text('Biblioteca')").click(); is(await p(), "albumes");
  });
  await test("volver recuerda el desplazamiento", async () => {
    await show("canciones");
    await st(() => { document.querySelector("#main .scr").scrollTop = 900; });
    await st(() => { go("album", { id: "kob" }); draw(); back(); draw(); });
    is(await st(() => document.querySelector("#main .scr").scrollTop), 900);
  });
  await test("clic derecho abre el mismo menú que ⋮", async () => {
    const items = () => page.locator("#fly [role^=menuitem]").allTextContents();
    await show("canciones");
    const row = $("#main [data-key='3']");
    await row.click({ button: "right" }); const a = await items();
    await page.keyboard.press("Escape"); is(await st(() => S.fly.length), 0);
    await row.hover(); await row.locator("[data-a=ctx]").click(); const b = await items();
    is(a, b); if (a.length < 9) throw new Error("menú corto: " + a.length);
    await page.keyboard.press("Escape");
    await row.focus(); await page.keyboard.press("Shift+F10"); is(await items(), a, "con el teclado:");
    await page.keyboard.press("Escape");
  });
  await test("el menú se maneja con flechas", async () => {
    await show("canciones");
    await $("#main [data-key='3']").click({ button: "right" });
    for (let i = 0; i < 3; i++) await page.keyboard.press("ArrowDown");
    await page.keyboard.press("ArrowRight"); is(await st(() => S.fly.length), 2, "submenú:");
    await page.keyboard.press("ArrowLeft"); is(await st(() => S.fly.length), 1);
    await page.keyboard.press("Escape"); is(await st(() => S.fly.length), 0);
  });
  await test("reproducir, pausar, avanzar y saltar", async () => {
    await show("canciones");
    await $("#main [data-key='5'] .c-q").dblclick();
    const want = await st(() => LISTS.canciones.songs[5]); is(await st(() => [S.now.alb, S.now.i]), want);
    await $("#mini .pp").click(); is(await st(() => S.playing), false);
    await page.keyboard.press("Control+ArrowRight"); is(await st(() => S.past.length), 6);
    await page.keyboard.press("Control+ArrowLeft"); is(await st(() => [S.now.alb, S.now.i]), want);
    await $("#mini .seek").focus(); await page.keyboard.press("End"); if (await st(() => S.pos) < 200) throw new Error("no saltó");
    await $("#mini [aria-label^=Aleatorio]").click(); is(await st(() => S.shuffle), true);
    await $("#mini [aria-label^='Repetir']").click(); is(await st(() => S.rep), 1);
  });
  await test("espacio pausa, pero escribe en un campo", async () => {
    await show("inicio"); await page.mouse.click(700, 160);
    await page.keyboard.press("Space"); is(await st(() => S.playing), false);
    await page.keyboard.press("Control+f"); is(await p(), "buscar"); is(await st(() => document.activeElement.id), "q");
    await page.keyboard.type("los faros"); is(await st(() => S.search.q), "los faros"); is(await st(() => S.playing), false);
  });
  await test("buscar encuentra sin tildes y por partes", async () => {
    await show("buscar"); await $("#q").fill("cancion ani"); if (!(await $("#main .top.card").textContent()).includes("Canción Animal")) throw new Error("no encontró");
  });
  await test("volumen: teclado, silencio y ruta de señal", async () => {
    await show("ruta");
    is(await st(() => signalPath().level), "ok");
    await page.keyboard.press("Control+ArrowDown"); is(await st(() => [signalPath().level, signalPath().steps[4].c]), ["warn", 1]);
    if (!(await $("#player .path").textContent()).includes("Digital al 95")) throw new Error("la ruta no muestra el volumen");
    await show("ruta-procesada"); await $("#player .path .bp .btn").click(); is(await st(() => [signalPath().steps[3].c, S.sound.q11.vol]), [0, 72], "el volumen no sube solo:");
    await $("#snack button").click(); is(await st(() => signalPath().steps[3].c), 1, "deshacer:");
  });
  await test("arrastrar en la cola", async () => {
    await show("cola");
    const before = await st(() => S.queue.map(q => q[0] + q[1])), rows = $("#player [data-reorder] [data-row]");
    const a = await rows.nth(4).locator("[data-grip]").boundingBox(), b = await rows.nth(7).boundingBox();
    await page.mouse.move(a.x + 8, a.y + 10); await page.mouse.down(); await page.mouse.move(a.x + 8, a.y + 60, { steps: 4 }); await page.mouse.move(a.x + 8, a.y + 10 + 3 * b.height, { steps: 8 }); await page.mouse.up();
    const after = await st(() => S.queue.map(q => q[0] + q[1])), want = [...before]; want.splice(7, 0, want.splice(4, 1)[0]);
    is(after, want);
    await $("#snack button").click(); is(await st(() => S.queue.map(q => q[0] + q[1])), before, "deshacer:");
    await rows.nth(4).focus(); await page.keyboard.press("Alt+ArrowDown"); is(await st(() => S.queue[5][0] + S.queue[5][1]), before[4], "con el teclado:");
    const len = before.length; await rows.nth(2).focus(); await page.keyboard.press("Delete"); is(await st(() => S.queue.length), len - 1);
  });
  await test("arrastrar en una playlist", async () => {
    await show("playlist-editar");
    const first = await st(() => playlist("rock").songs[0]), g = await $(".editlist [data-grip]").first().boundingBox();
    await page.mouse.move(g.x + 8, g.y + 10); await page.mouse.down(); await page.mouse.move(g.x + 8, g.y + 80, { steps: 5 }); await page.mouse.move(g.x + 8, g.y + 130, { steps: 5 }); await page.mouse.up();
    is(await st(() => playlist("rock").songs[2]), first);
  });
  await test("llevar una canción a una playlist", async () => {
    await show("canciones");
    const len = await st(() => playlist("bici").songs.length), a = await $("#main [data-key='2'] .c-q").boundingBox(), b = await $("#pane [data-droppl=bici]").boundingBox();
    await page.mouse.move(a.x + 4, a.y + 8); await page.mouse.down(); await page.mouse.move(a.x - 60, a.y + 10, { steps: 4 }); await page.mouse.move(b.x + 40, b.y + 12, { steps: 8 }); await page.mouse.up();
    is(await st(() => playlist("bici").songs.length), len + 1);
  });
  await test("selección con Ctrl y Mayús", async () => {
    await show("canciones");
    const row = k => $(`#main [data-key='${k}'] .c-q`);
    await row(1).click(); await row(4).click({ modifiers: ["Shift"] }); is(await st(() => S.sel.ids.size), 4);
    await row(7).click({ modifiers: ["Control"] }); is(await st(() => S.sel.ids.size), 5);
    if (!(await $("#main .selbar").textContent()).includes("5 seleccionadas")) throw new Error("sin barra de selección");
    const q = await st(() => S.queue.length); await $("#main .selbar [data-a=selqueue]").click(); is(await st(() => S.queue.length), q + 5);
    await show("albumes"); await $("#main .tile .cv").nth(0).click({ modifiers: ["Control"] }); await $("#main .tile .cv").nth(2).click({ modifiers: ["Control"] }); is(await st(() => S.sel.ids.size), 2, "álbumes:");
    await page.keyboard.press("Escape"); is(await st(() => S.sel.ids.size), 0);
    await show("canciones"); await $("#main [data-key='1']").focus(); await page.keyboard.press("Control+a"); if (await st(() => S.sel.ids.size) < 150) throw new Error("Ctrl+A no seleccionó");
  });
  await test("flechas en las listas y Entrar", async () => {
    await show("canciones"); await $("#main [data-key='0']").focus();
    await page.keyboard.press("ArrowDown"); await page.keyboard.press("ArrowDown"); is(await st(() => document.activeElement.dataset.key), "2");
    await page.keyboard.press("Enter"); is(await st(() => [S.now.alb, S.now.i]), await st(() => LISTS.canciones.songs[2]));
  });
  await test("ordenar por columna y saltar por letra", async () => {
    await show("canciones"); await $("#main .th button:has-text('Título')").click(); is(await st(() => S.lib.songs), ["title", 1]);
    await $("#main .rail button:has-text('S')").click(); if (await st(() => document.querySelector("#main .scr").scrollTop) < 1000) throw new Error("no saltó");
    await $("#main .th button:has-text('Título')").click(); is(await st(() => S.lib.songs), ["title", -1]);
  });
  await test("cada interruptor cambia y se puede volver", async () => {
    let count = 0;
    for (const id of await st(() => FLAT.map(x => x[0]))) {
      await show(id);
      const total = await page.locator("#stage [role=switch]:visible").count();
      for (let i = 0; i < total; i++) {
        const read = () => page.evaluate(i => { const e = [...document.querySelectorAll("#stage [role=switch]")].filter(x => x.checkVisibility())[i]; return [e?.getAttribute("aria-label"), e?.getAttribute("aria-checked")]; }, i);
        const press = () => page.evaluate(i => [...document.querySelectorAll("#stage [role=switch]")].filter(x => x.checkVisibility())[i].click(), i);
        const [name, before] = await read(); await press(); const [, after] = await read(); if (before === after && name) throw new Error(`«${name}» en ${id} no cambia`);
        if (!(await read())[0]) break; await press(); is((await read())[1], before, `«${name}» en ${id}:`); count++;
      }
    }
    console.log(`  ${count} interruptores probados`);
  });
  await test("cada lista de opciones guarda lo elegido", async () => {
    let count = 0;
    for (const id of ["ajustes-reproduccion", "ajustes-biblioteca", "ajustes-almacenamiento", "ajustes-letras", "ajustes-windows", "ajustes-avanzado", "salidas", "fuente-tidal", "fuente-smb"]) {
      await show(id);
      const total = await $("#main .ydetail .pick").count();
      for (let i = 0; i < total; i++) { const b = $("#main .ydetail .pick").nth(i), old = await b.textContent(); await b.click(); const other = page.locator("#fly [aria-checked=false]").first(), want = (await other.locator(".tx > span").textContent()).trim(); await other.click(); is((await b.textContent()).trim(), want, id + ":"); if (old.trim() === want) throw new Error("no cambió"); count++; }
    }
    console.log(`  ${count} listas de opciones probadas`);
  });
  await test("tema, idioma y color de la portada se ven al momento", async () => {
    await show("ajustes-apariencia"); await $("#main .theme").nth(1).click(); is(await st(() => document.querySelector("#win").classList.contains("dark")), false);
    const bg = () => st(() => document.querySelector("#mesh").lastChild.style.background), a = await bg(); await $("#main [data-v=cover]").click(); if (a === await bg()) throw new Error("el fondo no cambió");
    await $("#main .pick").click(); await page.locator("#fly button:has-text('English')").click(); if (!(await $("#pane").textContent()).includes("Library")) throw new Error("sigue en español");
    await st(() => { S.lang = "es"; S.theme = "dark"; draw(); });
  });
  await test("ecualizador: arrastrar un punto cambia la ruta", async () => {
    await show("ecualizador"); const b = await $(".pt").nth(5).boundingBox();
    await page.mouse.move(b.x + 9, b.y + 9); await page.mouse.down(); await page.mouse.move(b.x + 9, b.y - 40, { steps: 5 }); await page.mouse.up();
    if (await st(() => S.sound.q11.eq.g[5]) < 3) throw new Error("no subió"); is(await st(() => signalPath().steps[3].c), 1);
    await $(".pt").nth(5).focus(); const g = await st(() => S.sound.q11.eq.g[5]); await page.keyboard.press("ArrowDown"); is(await st(() => S.sound.q11.eq.g[5]), Math.round((g - .5) * 10) / 10);
  });
  await test("cambiar de salida cambia lo que se promete", async () => {
    for (const [out, level] of [["spk", "warn"], ["xm5", "bad"], ["sala", "remote"], ["q11", "ok"]]) { await show("sonido"); await page.locator(`#fly [data-a=output][data-v=${out}]`).click(); is(await st(() => signalPath().level), level, out + ":"); }
    const said = await st(() => { const all = []; for (const o of OUTPUTS) for (const a of ALBUMS) { S.out = o.id; S.now = { alb: a.id, i: 0 }; all.push(signalPath().title); } return all.some(x => /verificado/i.test(x)); }); is(said, false, "nunca «verificado»:");
  });
  await test("conectar una fuente, con datos malos y buenos", async () => {
    await show("agregar-fuente"); await page.locator("#over .kind:has-text('Navidrome')").click();
    await page.locator("#over footer .btn:last-child").click(); if (!(await $("#over").textContent()).includes("Escribe la dirección")) throw new Error("no pidió la dirección");
    await page.locator("#addr").fill("http://navidrome.casa:4533"); await page.locator("#user").fill("ana"); await page.locator("#pass").fill("1234"); await page.locator("#over footer .btn:last-child").click(); await page.waitForTimeout(1100);
    if (!(await $("#over").textContent()).includes("no válidos")) throw new Error("no explicó la clave mala");
    await page.locator("#pass").fill("buena"); await page.locator("#over footer .btn:last-child").click(); await page.waitForTimeout(1100);
    is(await st(() => [S.sources.length, S.hist[S.at].p, S.dialog]), [6, "fuentes", null]);
    await st(() => { go("fuente", { id: "nas" }); draw(); }); await $("#main .danger").click(); await page.locator("#over .dangerb").click(); is(await st(() => S.sources.length), 5); await $("#snack button").click(); is(await st(() => S.sources.length), 6, "deshacer:");
  });
  await test("el asistente, de principio a fin y con teclado", async () => {
    await show("asistente-bienvenida"); const nextB = page.locator("#setup footer .btn").last();
    await nextB.click(); await page.locator("#setup .choice").nth(1).click(); is(await st(() => S.profile), "essential"); await nextB.click();
    await page.locator("#setup .srow .btn").first().click(); await page.locator("#over footer .btn:last-child").click(); await page.waitForTimeout(1900); is(await st(() => S.sources.map(s => s.kind)), ["pc"]);
    for (let i = 0; i < 3; i++) await nextB.focus(), await page.keyboard.press("Enter"); is(await st(() => S.setup.step), 5); await nextB.click(); is(await st(() => [S.setup, S.sources.length]), [null, 1]);
  });
  await test("los diálogos atrapan el foco y lo devuelven", async () => {
    await show("tu"); await $("#main .profile").focus(); await page.keyboard.press("Enter"); if (!await st(() => S.dialog)) throw new Error("no abrió");
    for (let i = 0; i < 8; i++) { await page.keyboard.press("Tab"); if (!await st(() => !!document.activeElement.closest(".dlg"))) throw new Error("el foco se escapó"); }
    await page.keyboard.press("Escape"); is(await st(() => document.activeElement.className), "profile");
  });
  await test("ventana: minimizar, bandeja, abrir y soltar un archivo", async () => {
    await show("inicio"); await $(".caption button").nth(0).click(); is(await st(() => S.shell), "miniatura"); await page.locator("#shell .run").click(); is(await st(() => S.shell), null);
    await $(".closew").click(); is(await st(() => S.shell), "bandeja"); await page.locator("#shell .osmenu [data-a=restore]").click();
    await st(() => { S.shell = "abrir-con"; draw(); }); await page.locator("#shell .strong").click(); if (!(await $("#player").textContent()).includes("No está en tu biblioteca")) throw new Error("no abrió el archivo");
    await show("albumes"); const d = await page.evaluateHandle(() => { const x = new DataTransfer(); x.items.add(new File(["x"], "Prueba.flac")); return x; });
    await page.dispatchEvent("#main", "dragover", { dataTransfer: d }); is(await st(() => S.dropping), true); await page.dispatchEvent("#drop .dz", "drop", { dataTransfer: d }); is(await st(() => S.outside), "C:\\Descargas\\Prueba.flac");
  });
  await test("deshacer: me gusta, playlist y fuente", async () => {
    await show("reproduciendo"); const like = $("#player .ptitle .like"), a = await like.getAttribute("aria-pressed"); await like.click(); if (a === await like.getAttribute("aria-pressed")) throw new Error("no cambió"); await $("#snack button").click(); is(await like.getAttribute("aria-pressed"), a);
  });
  await test("ningún botón muerto", async () => {
    let count = 0; const dead = [], free = await st(() => FLAT.map(x => x[0]));
    for (const id of free) {
      await show(id);
      // Cada botón distinto se prueba una vez, en la primera pantalla donde aparece.
      const list = await page.evaluate(() => { window.DONE = window.DONE || new Set(); window.BTN = () => [...document.querySelectorAll("#stage button:not(:disabled)")].filter(b => b.checkVisibility() && !b.closest("[inert],.rail,.pt")); return window.BTN().map((b, i) => { const key = [b.dataset.a, b.dataset.v, b.dataset.k, b.dataset.id].join("|"); if (window.DONE.has(key)) return -1; window.DONE.add(key); return i; }).filter(i => i >= 0); });
      for (const i of list) {
        await show(id);
        const r = await page.evaluate(i => {
          const b = window.BTN()[i]; if (!b) return null;
          const same = () => { const { after, ...rest } = S; return JSON.stringify([rest, TOOL.size], (k, v) => v instanceof Set ? [...v] : k === "undo" ? undefined : v) + [...document.querySelectorAll("#stage .scr, #stage .scroll")].map(e => e.scrollTop) + (document.activeElement?.id || ""); };
          const a = same(), chosen = b.matches("[aria-checked=true],[aria-selected=true],[aria-current],[aria-pressed=true]"), name = (b.getAttribute("aria-label") || b.textContent).trim().slice(0, 40);
          b.click(); return [name, a !== same(), chosen];
        }, i);
        if (!r) continue; count++; if (!r[1] && !r[2]) dead.push(`${id} «${r[0]}»`);
      }
    }
    console.log(`  ${count} botones presionados`);
    if (dead.length) throw new Error(dead.length + " sin respuesta: " + [...new Set(dead)].slice(0, 14).join("; "));
  });
  console.log(`Uso: ${n} pruebas`);
  await page.close();
}

(async () => {
  const browser = await chromium.launch(), start = Date.now();
  if (!USE) await screens(browser);
  if (!ONLY && PART[0] === 1) await use(browser);
  await browser.close();
  console.log(problems.length ? `\n${problems.length} problemas:\n` + problems.join("\n") : "\nSin problemas.");
  console.log(`${checks} pantallas revisadas y ${measured} textos medidos en ${Math.round((Date.now() - start) / 1000)} s`);
  process.exit(problems.length ? 1 : 0);
})();
