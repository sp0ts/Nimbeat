// Prueba la maqueta: recorre todas las pantallas del índice y la usa como una persona.
//
//   node docs/windows/maqueta/pruebas/probar.js                      todo
//   node docs/windows/maqueta/pruebas/probar.js --capturas carpeta   además guarda una captura de cada pantalla
//   Opciones: --solo=ruta,cola   --uso (solo las pruebas de uso)   --prueba=W1-30 (solo las de uso con ese nombre)
//             --rapido (solo 1180 × 780)   --parte=1/3
//
// Falla si hay errores de consola, desbordes, texto cortado sin puntos suspensivos, textos fuera de la tabla o en el otro
// idioma, contraste menor que AA (4,5:1, o 3:1 en letra grande), controles sin nombre o que el teclado no alcanza, íconos
// fuera del centro, piezas pegadas, columnas corridas, paneles cortados a mitad de una línea o con contenido escondido sin
// avisar, y partes del marco que no calzan entre sí. El contraste se mide en todo el texto que se ve, también al
// desplazarse: un texto que no se pudo medir es una falla.
const { chromium } = require("playwright");
const fs = require("fs"), path = require("path");

const arg = k => { const a = process.argv.slice(2), i = a.findIndex(x => x === "--" + k || x.startsWith(`--${k}=`)); return i < 0 ? null : a[i].includes("=") ? a[i].split("=")[1] : a[i + 1] && !a[i + 1].startsWith("--") ? a[i + 1] : true; };
const OUT = arg("capturas"), ONLY = arg("solo") ? arg("solo").split(",") : null, QUICK = !!arg("rapido"), USE = !!arg("uso");
const URL = "file://" + path.resolve(__dirname, "../index.html");
const PART = arg("parte") ? arg("parte").split("/").map(Number) : [1, 1];
const SIZES = QUICK ? [["normal", 1180, 780]] : [["normal", 1180, 780], ["grande", 1600, 900], ["min", 820, 580]];
/** Los nombres del `#` de la ronda anterior: se conservan todos. */
const NAMES = `abrir-archivo abrir-con actualizar-enlace agregados agregar-a-playlist agregar-canciones agregar-fuente ajustes-acerca ajustes-almacenamiento ajustes-apariencia ajustes-avanzado ajustes-biblioteca ajustes-letras ajustes-reproduccion ajustes-windows album albumes-lista albumes archivos-asociados artista artistas-cuadricula artistas asistente-apariencia asistente-bienvenida asistente-fuentes asistente-perfil asistente-repetir asistente-resumen asistente-retomar asistente-saltar asistente-sonido-bluetooth asistente-sonido atajos autoeq avanzado-esencial ayuda-dac bandeja borrar-historial borrar-playlist buscador-recientes buscador buscar-ajustes buscar-resultados buscar-sin-resultados buscar-tidal buscar-todo buscar calidad-cola calidad-tidal canciones-comoda canciones carpeta carpetas catalogo cerrada clave-fanart cola-lateral cola columnas conectar-carpeta conectar-dropbox-espera conectar-dropbox conectar-error-clave conectar-error-servidor conectar-falta-dato conectar-ftp conectar-jellyfin conectar-navidrome conectar-plex-elegir conectar-plex conectar-sftp conectar-sin-cifrar conectar-smb conectar-tidal-codigo conectar-tidal-sin-webview conectar-tidal-web conectar-tidal conectar-webdav convertir copias-album cuenta-tidal dac descargar descargas diagnostico dos-direcciones ecualizador-parametrico ecualizador-satura ecualizador elegir-carpeta elegir-copia elegir-opcion elegir-servidor fijar-copia filtrar filtro-activo fuente-dropbox fuente-ftp fuente-jellyfin fuente-navidrome fuente-pc fuente-plex fuente-sftp fuente-smb fuente-tidal fuente-webdav fuentes guardar-preset historial huella-cambiada huella-servidor imagen-artista imagenes-artistas importada importando importar-dropbox importar-enlace importar-mal-enlace importar informacion inicio-sin-cola inicio-terminar inicio letra-buscar letra-desfase letra-editar letra-opciones letra-sincronizar letras-guardadas letras-no-hay letras-sin-tiempos letras licencias mas-opciones me-gusta menu-album menu-archivo menu-ayuda menu-cancion menu-cola menu-reproduccion menu-ver miniatura mqa nada-coincide nada-sonando nombre-fuente nombre-salida olvidar-salida ordenar-canciones ordenar panel-cerrado panel-letra panel-multimedia panel-ruta perfil playlist-editar playlist-lectura playlist-nueva playlist-parcial playlist-vacia playlist playlists que-entra quitar-fuente redescubrir regla-copias reproduciendo revisar-coincidencias ruta-bluetooth ruta-compartida ruta-dsd ruta-procesada ruta salida-altavoces salida-bluetooth salida-dlna salida-guardada salidas seleccion-albumes seleccion soltar-archivos sonido-mini sonido tidal-album tidal-artista tidal-mix tidal-no-sincronizado tidal-sin-claves tu ubicacion version-nueva vincular`.split(" ");
const problems = [], seen = new Set();
let checks = 0, shown = 0, measured = 0;
const fail = (where, what) => { const key = where.split(" ")[0] + what; if (!seen.has(key)) { seen.add(key); problems.push(`${where}: ${what}`); } };

/** Corre dentro de la página: devuelve los problemas de lo que se ve. */
function inspect(mode) {
  const root = document.querySelector(document.querySelector("#win").hidden ? "#shell" : "#win"), out = [], frame = root.getBoundingClientRect();
  const short = e => { const c = [...e.classList].slice(0, 2).join("."); return e.tagName.toLowerCase() + (e.id ? "#" + e.id : "") + (c ? "." + c : "") + " «" + (e.getAttribute("aria-label") || e.textContent || "").trim().replace(/\s+/g, " ").slice(0, 44) + "»"; };
  const covered = e => { const r = e.getBoundingClientRect(); return S.dialog && !e.closest("#over,#fly") || S.fly.length && !e.closest("#fly") || S.dropping && !e.closest("#drop") || S.player && e.closest("#main,#pane,#dock"); };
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
    const box = e.closest(".flyout,.dlg,.card,.group,.tabs,.pane,.dock,.mini,.wzmain,.osmenu,.strip,.srow,.orow,.dr,.dth,.facts,.btn,.pick");
      if (box && box !== e) { const b = box.getBoundingClientRect(); if (r.width && (r.right > b.right + 1.5 || r.left < b.left - 1.5) && !e.matches(".yl,.pt") && !e.closest(".eqlab")) out.push(`se sale de ${short(box).split(" ")[0]}: ` + short(e)); }
    }
  }
  // Superposición de controles hermanos.
  for (const box of mode === "zz" ? [] : root.querySelectorAll(".row,.head,.right,.mini,.end,.chips,.srow,.erow,.orow,.toolh,.fbar,.labrow,.qtitle,footer,.meta,.syncbar,.selbar,.tabs,.ptitle,.group,.facts,.eqwrap,.eqside,.inner,.dr,.dth,.dth > span,.dleft,.dmid,.dstat,.sb,.dcmd,.dsnow,.dsh,.abh,.ahead,.dhero,.dpt,.dn,.dh,.nowp,.title")) {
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
  const SHAPE = ".tabs,.field,.fieldw,.banner,.group,.card,.btn,.pick,.browser,.webview,.chips,.skrows,.boxed,.code,.ring,.choices,.kinds,.themes,.swatches,.outs,.optg,.tiles,.covers,.picks,.facts,.revsum,.eqwrap,.plist,.cands,.cand,details,.libtop > *,.dcmd,.dhero,.dt,.dhome,.dwith,.dfound,.from.rule";
  for (const box of root.querySelectorAll(".dbody,.inner,.libtop,.wzbody,.tracks,.files,.meta,.soundfly .scroll,.filterfly,.card,.srccloud,.lyrtool,.listening,.pnothing > section,.revsum,.firstrun")) {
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
    const lines = document.createTreeWalker(e, NodeFilter.SHOW_TEXT), span = document.createRange(), floor = e.getBoundingClientRect().bottom; let below = false;
    while (lines.nextNode()) if (lines.currentNode.data.trim()) { span.selectNodeContents(lines.currentNode); if ([...span.getClientRects()].some(l => l.height && l.bottom > floor + 2)) { below = true; break; } }
    if (!below) continue;   // lo que sobra es solo margen
    if (!e.matches("[data-more]")) { out.push("panel cortado sin aviso de que hay más: " + short(e)); continue; }
    const r = e.getBoundingClientRect(), arrow = e.nextElementSibling?.querySelector(".moreb");
    if (e.scrollTop + e.clientHeight < e.scrollHeight - 8 && !(arrow && arrow.checkVisibility({ visibilityProperty: true }) && arrow.getBoundingClientRect().height)) out.push("panel cortado sin la flecha de «hay más»: " + short(e));
    if (!e.scrollTop) { const w = document.createTreeWalker(e, NodeFilter.SHOW_TEXT), g = document.createRange(); while (w.nextNode()) { if (!w.currentNode.data.trim()) continue; g.selectNodeContents(w.currentNode); for (const l of g.getClientRects()) if (l.top < r.bottom - 2 && l.bottom > r.bottom + 2) out.push(`línea partida al final de ${short(e).split(" ")[0]}: «${w.currentNode.data.trim().slice(0, 40)}»`); } }
    const holder = e.closest(".flyout,.dlg,.wzmain") || e.parentElement, h = holder.getBoundingClientRect(), last = e.nextElementSibling.getBoundingClientRect().bottom;
    const room = holder.matches(".flyout") ? holder.matches(".up") ? h.top - frame.top - 52 * z : frame.bottom - h.bottom - 16 * z : holder.matches(".dlg") ? frame.height - h.height - 64 * z : holder.matches(".wzmain") ? 0 : h.bottom - last - (r.top - h.top < 0 ? 0 : 0);
    if (room / z > 95) out.push(`panel cortado con ${Math.round(room / z)} px libres: ` + short(e));
  }
  // Las partes del marco van de borde a borde: se tocan sin huecos ni encimarse, salvo el panel que se abre sobre la página.
  if (root.id === "win" && !S.setup && !S.player) {
    const [title, pane, main, dock, mini] = ["#title", "#pane", "#main", "#dock", "#mini"].map(q => { const e = document.querySelector(q), r = e.getBoundingClientRect(); return r.width ? r : null; }), meets = (a, b) => Math.abs(a - b) / z < 1;
    const right = dock && !root.classList.contains("over1") ? dock.left : frame.right;
    for (const [ok, what] of [[meets(title.top, frame.top) && meets(title.left, frame.left) && meets(title.right, frame.right), "barra de título"], [meets(pane.left, frame.left) && meets(pane.top, title.bottom) && meets(pane.bottom, mini.top), "menú lateral"], [meets(main.left, pane.right) && meets(main.right, right) && meets(main.top, title.bottom) && meets(main.bottom, mini.top), "página"], [!dock || meets(dock.right, frame.right) && meets(dock.bottom, mini.top), "panel Sonando"], [meets(mini.bottom, frame.bottom) && meets(mini.left, frame.left) && meets(mini.right, frame.right), "reproductor"]]) if (!ok) out.push("el marco no calza: " + what);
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
    if (!window.DATA_WORDS) { const all = []; const deep = v => { if (typeof v === "string") all.push(v); else if (v && typeof v === "object") Object.values(v).forEach(deep); }; deep([ALBUMS, CATALOG, MIXES, SOURCES, MORE_SOURCES, PLAYLISTS, HISTORY, OUTPUTS, OLD_DAC, PRESETS, OWN_PRESET, IMPORTS, HEADPHONES, RESTING, LICENSES.map(x => x[0]), FORMATS, KINDS, EXPLORER, S.search.recent, S.playlists]); window.DATA_WORDS = [...new Set(all.map(x => x.trim()).filter(x => x.length > 1))].sort((a, b) => b.length - a.length); }
    const NAMES = ["Nimbeat", "MQA", "ReplayGain", "Crossfeed", "AutoEQ", "DLNA", "DoP", "DSD", "Dropbox", "Tidal", "Plex", "SMB", "SFTP", "FTP", "WebDAV", "WASAPI", "FLAC", "WAV", "MP3", "AAC", "LRCLIB", "soxr", "zz", "A–Z", "Realtek HD Audio", "Spotify", "Apple Music", "github.com/sp0ts/Nimbeat", "link.tidal.com", "BKZDR", "K7QF", "SHA256:", "Este PC", "Descargas", "Documentos", "Música", "Musica", "Videos", "Copias", "Fotos", "Viaje al sur", "Fiesta 2019", "Radio.pls", "Español", "English", "ana", "kbps", "kHz", "bit", "Ctrl", "Alt", "Esc", "F10", "EQ", "Hz", "dB", "GB", "MB", "min", "Alta", "Domingo", "Verano", "Windows", "Mudanza", "Clara Vidal", "PCM", "Un vestido y un amor", "Fuerza natural", "Sennheiser HD 650", "Navidrome", "Q", "Oficina", "en vivo"];
    for (const [text, e] of texts) { let rest = text.replace(/⟦[^⟧]*(⟧|$)/g, " ").replace(/^[^⟦]*⟧/, " "); if (/^SHA256:/.test(rest.trim())) continue; for (const w of [...NAMES, ...window.DATA_WORDS].sort((a, b) => b.length - a.length)) if (rest.includes(w)) rest = rest.split(w).join(" "); rest = rest.replace(/\S*[A-Za-z0-9]{30,}|u7V\S*|\S*[\\/]\S*|\.\w{2,4}\b/g, " ").replace(/[^A-Za-zÀ-ÿ]/g, ""); if (rest.length > 1) out.push(`texto fuera de la tabla: «${text.slice(0, 60)}» (${rest.slice(0, 20)}) en ${short(e).split(" ")[0]}`); }
  } else {
    if (!window.OTHER) { window.OTHER = {}; for (const [k, i] of [["es", 1], ["en", 0]]) window.OTHER[k] = new Set(Object.values(TX).filter(p => p[0] !== p[1] && p[i].length > 3 && !Object.values(TX).some(q => q[1 - i] === p[i])).map(p => p[i])); }
    for (const [raw, e] of texts) { const text = raw.replace(/\u00a0/g, " ").replace(/\u202f/g, ""); if (window.OTHER[mode].has(text) && !e.closest('.dt,.finder,.songs,.queue,.tile,.erow,.qk,.dir,.pickrow')) out.push(`texto en el otro idioma: «${text}» en ${short(e).split(" ")[0]}`); }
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
  const blocked = e => S.ui.find && !e.closest("#title") || S.dialog && !e.closest("#over,#fly") || S.fly.length && !e.closest("#fly") || S.dropping && !e.closest("#drop") || S.player && e.closest("#main,#pane,#dock");
  const limits = new Map();
  /** Lo que se ve de `e` después de los recortes de sus contenedores. */
  const clip = e => { if (limits.has(e)) return limits.get(e); let c = [frame.left, frame.top, frame.right, frame.bottom]; for (let p = e; p && p !== root; p = p.parentElement) { const st = getComputedStyle(p); if (st.position === "fixed") break; if (p !== e && st.overflowX === "visible" && st.overflowY === "visible") continue; if (st.overflowX === "visible") continue; const r = p.getBoundingClientRect(); c = [Math.max(c[0], r.left), Math.max(c[1], r.top), Math.min(c[2], r.right), Math.min(c[3], r.bottom)]; } limits.set(e, c); return c; };
  const shows = new Map(), solid = e => { if (!e || e === root) return true; if (!shows.has(e)) shows.set(e, getComputedStyle(e).opacity !== "0" && solid(e.parentElement)); return shows.get(e); };   // un botón que aparece al pasar el mouse no tapa
  const push = (node, e, text, rects, color, key) => {
    const st = getComputedStyle(e), svg = e.closest("svg"), size = parseFloat(st.fontSize) * (svg ? svg.getBoundingClientRect().width / svg.viewBox.baseVal.width : 1), c = clip(e);
    let alpha = 1; for (let p = e; p && p !== root; p = p.parentElement) alpha *= +getComputedStyle(p).opacity;
    const rim = e.matches(".mqa") ? 1.5 : 0;   // el borde del sello no es su fondo
    rects.forEach((r, n) => {
    const id = key + "|" + n, was = SEEN.get(node) || SEEN.set(node, new Set()).get(node);
      if (r.bottom < c[1] || r.top > c[3] || was.has(id)) return;
    const x0 = Math.max(r.left, c[0]), x1 = Math.min(r.right, c[2]), y0 = Math.max(r.top, c[1]), y1 = Math.min(r.bottom, c[3]);
      if (was.has(id) || x1 - x0 < 1 || y1 - y0 < Math.min(8, r.height * .6)) return;
    const free = x => [.22, .5, .78].map(k => y0 + (y1 - y0) * k).every(y => { const top = document.elementsFromPoint(x, y).find(solid); return !top || e.contains(top) || top.contains(e) || e.parentElement.contains(top) && top.closest("svg,i") || svg && top.closest("svg") === svg; });
    const cells = Math.max(1, Math.round((x1 - x0) / CELL)), w = (x1 - x0) / cells; let from = null, any = false;
      for (let i = 0; i <= cells; i++) { const ok = i < cells && free(x0 + w * (i + .5)); if (ok && from === null) from = x0 + w * i; if (!ok && from !== null) { any = true; out.push({ text: text.slice(0, 40), color, alpha, big: size >= 24 || size >= 18.66 && +st.fontWeight >= 700, size, x: from - frame.left, y: y0 - frame.top + rim, w: x0 + w * i - from, h: y1 - y0 - 2 * rim }); from = null; } }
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
    const r = e.getBoundingClientRect(), high = Math.min(r.height, 20), rect = { left: r.left + 3, right: Math.min(r.right, r.left + 63), width: 60, height: high, top: r.top + (e.matches("textarea") ? 18 : (r.height - high) / 2) }; rect.bottom = rect.top + high;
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
    if (S.dialog && !e.closest("#over") || S.fly.length && !e.closest("#fly") || S.dropping && !e.closest("#drop") || S.player && e.closest("#main,#pane,#dock")) continue;
    if (S.ui.find && !e.closest("#title") || panelOpen() && innerWidth < 1100 && e.closest("#main")) continue;   // debajo del buscador desplegado, o del panel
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
  for (let step = 0; step < 120; step++) {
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
  const st = (f, x) => page.evaluate(f, x), show = id => page.evaluate(id => show(id), id), $ = s => page.locator("#stage " + s);
  let n = 0;
  const test = async (name, f) => { if (arg("prueba") && !name.includes(arg("prueba"))) return; page.where = "uso"; n++; try { await f(); } catch (e) { fail("uso", `${name}: ${e.message.split("\n")[0]}`); } };
  const is = (a, b, what = "") => { if (JSON.stringify(a) !== JSON.stringify(b)) throw new Error(`${what} se esperaba ${JSON.stringify(b)} y salió ${JSON.stringify(a)}`); };
  const p = () => st(() => S.hist[S.at].p);
  const CELL = ".f-time", HEAD = ".dth", CHIP = "#mini .chip", SRC = k => `#pane [data-a=srcnav][data-v=${k}]`;

  await test("navegar y volver", async () => {
    await show("inicio"); await $("#pane button:has-text('Álbumes')").click(); is(await p(), "albumes");
    await $("#main .tile .name").first().click(); is(await p(), "album"); await $("#main .link.strong").click(); is(await p(), "artista");
    await page.keyboard.press("Alt+ArrowLeft"); is(await p(), "album"); await $("#title [aria-label=Volver]").click(); is(await p(), "albumes"); await $("#title [aria-label=Adelante]").click(); is(await p(), "album");
    await page.keyboard.press("Alt+ArrowLeft"); await page.keyboard.press("Alt+ArrowRight"); is(await p(), "album", "Alt + →:");
    for (const [name, id] of [["Artistas", "artistas"], ["Canciones", "canciones"], ["Carpetas", "carpetas"], ["Tidal", "streaming"], ["Catálogo", "catalogo"], ["Historial", "historial"], ["Descargas", "descargas"], ["Me gusta", "me-gusta"], ["Fuentes", "fuentes"], ["Ajustes", "tu"], ["Inicio", "inicio"]]) { await $(`#pane button:has-text('${name}')`).first().click(); is(await p(), id); is(await $("#pane [aria-current]").count(), 1, id + ", marcada en el menú:"); }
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
    await $(`#main [data-key='5'] ${CELL}`).dblclick();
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
    await page.keyboard.press("Control+f"); is(await p(), "inicio"); is(await st(() => document.activeElement.id), "q");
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
    const first = await st(() => playlist("rock").songs[0]), g = await $(".editlist [data-grip]").first().boundingBox(), { height } = await $(".editlist [data-row]").first().boundingBox();
    await page.mouse.move(g.x + 8, g.y + 10); await page.mouse.down(); await page.mouse.move(g.x + 8, g.y + 10 + height, { steps: 5 }); await page.mouse.move(g.x + 8, g.y + 10 + 2 * height, { steps: 5 }); await page.mouse.up();
    is(await st(() => playlist("rock").songs[2]), first);
  });
  await test("llevar una canción a una playlist", async () => {
    await show("canciones");
    const len = await st(() => playlist("bici").songs.length), a = await $(`#main [data-key='2'] ${CELL}`).boundingBox(), b = await $("#pane [data-droppl=bici]").boundingBox();
    await page.mouse.move(a.x + 4, a.y + 8); await page.mouse.down(); await page.mouse.move(a.x - 60, a.y + 10, { steps: 4 }); await page.mouse.move(b.x + 40, b.y + 12, { steps: 8 }); await page.mouse.up();
    is(await st(() => playlist("bici").songs.length), len + 1);
  });
  await test("selección con Ctrl y Mayús", async () => {
    await show("canciones");
    const row = k => $(`#main [data-key='${k}'] ${CELL}`);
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
    await show("canciones"); await $(`#main ${HEAD} button:has-text('Título')`).click(); is(await st(() => S.lib.songs), ["title", 1]);
    await $("#main [data-key='0']").focus(); await page.keyboard.press("s"); if (await st(() => document.querySelector("#main .scr").scrollTop) < 1000) throw new Error("no saltó");
    await $(`#main ${HEAD} button:has-text('Título')`).click(); is(await st(() => S.lib.songs), ["title", -1]);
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
    await $("#main .pick").click(); await page.locator("#fly button:has-text('English')").click(); if (!(await $("#pane").textContent()).includes("My music")) throw new Error("sigue en español");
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
  // ---- lo que encontró la revisión 1: cada prueba lleva el número de su error
  const route = (out, alb, more = "") => st(`(() => { show("ruta"); S.out = "${out}"; S.now = { alb: "${alb}", i: 0 }; const p = S.sound["${out}"]; ${more}; draw(); const r = signalPath(); return { level: r.level, title: r.title, c: r.steps.map(s => s.c), decode: r.steps[2].v, volume: r.steps[4].v, out: r.steps[5].v, note: r.note, fixed: volumeFixed() }; })()`);
  await test("W1-02: DoP solo en un DAC USB que lo acepta", async () => {
    for (const out of ["spk", "jack"]) { const r = await route(out, "kob", `p.mode = "excl"; p.vol = 100`); is([r.level, r.c[2], r.out.includes("DoP"), r.fixed], ["warn", 1, false, false], out + ":"); is(r.title, "DSD convertido a PCM"); }
    const q = await route("q11", "kob"); is([q.level, q.out.includes("DoP"), q.fixed], ["ok", true, true], "Q11:");
    is((await route("q11", "kob", `p.mode = "shared"`)).out.includes("DoP"), false, "Q11 en Compartido:");
    is((await route("q11", "kob", `p.volmode = "soft"`)).out.includes("DoP"), false, "Q11 con volumen por software:");
  });
  await test("W1-03: MP3 sin «bit a bit» y Compartido nunca «sin pérdida»", async () => {
    const mp3 = await route("q11", "puente"); is([mp3.decode, mp3.out.includes("PCM 16")], ["FFmpeg", false]);
    for (const alb of ["animal", "amor", "clara", "kob", "puente"]) for (const eq of [false, true]) { const r = await route("spk", alb, `p.vol = 100; p.eq.on = ${eq}`); is([r.title, r.level, r.c[5]], ["Mezclado por Windows", "warn", 1], alb + ":"); if (/sin p[eé]rdida/i.test(r.title + r.note)) throw new Error("promete «sin pérdida»"); }
    if (!(await route("spk", "animal", "p.vol = 100")).note.includes("de 96 a 48")) throw new Error("no dice que se remuestrea");
    await $("#player details summary").click(); if (/no se pierde calidad/i.test(await $("#player details").textContent())) throw new Error("la ayuda dice que no se pierde calidad");
    is((await route("q11", "puente", "p.vol = 80")).title, "Procesado", "un MP3 procesado:");
  });
  await test("W1-04: con DoP el volumen queda fijo; en Compartido se dice quién manda", async () => {
    await show("ruta-dsd"); await page.keyboard.press("Control+ArrowDown"); await page.keyboard.press("Control+ArrowDown"); await page.keyboard.press("Control+m");
    is(await st(() => [S.sound.q11.vol, S.sound.q11.muted, signalPath().level]), [100, false, "ok"]);
    await $(CHIP).click(); is(await page.locator("#fly .flyfoot .vol").isDisabled(), true); is(await page.locator("#fly .flyfoot [data-a=mute]").isDisabled(), true);
    if (!(await page.locator("#fly .flyfoot").textContent()).includes("queda fijo")) throw new Error("no explica por qué está fijo");
    await show("dac"); await $("#main [data-a=volmode][data-v=dac]").click(); is(await st(() => volumeFixed()), true); await $("#main [data-a=outmode][data-v=shared]").click(); is(await st(() => volumeFixed()), false);
    const text = await $("#main .ydetail").textContent(); if (/nunca toca la se/i.test(text) || !text.includes("manda el volumen de Nimbeat")) throw new Error("no dice qué control manda");
  });
  await test("W1-05: Tidal se abre dentro de la ventana, y sin WebView2 queda el código", async () => {
    await show("fuentes"); await st(() => { ACT.removesource("tidal"); draw(); }); await $("#main .head [data-v=agregar-fuente]").click(); await page.locator("#over .kind:has-text('Tidal')").click(); await page.locator("#over .choice").first().click();
    if (!(await $("#over .webview").textContent()).includes("Cargando")) throw new Error("no muestra que carga"); await page.waitForTimeout(1300);
    await page.locator("#over .webpage .btn").click(); if (!(await $("#over .webview").textContent()).includes("Conectando")) throw new Error("no muestra que conecta"); await page.waitForTimeout(1400);
    is(await st(() => [S.dialog, S.sources.at(-1).kind]), [null, "tidal"]);
    await show("conectar-tidal-sin-webview"); await page.locator("#over footer .btn:last-child").click(); is(await st(() => S.dialog.k), "conectar-tidal-codigo");
  });
  await test("W1-06: la selección sigue a las canciones", async () => {
    const names = () => st(() => pickedSongs().map(s => songOf(s).t)), row = k => $(`#main [data-key='${k}'] ${CELL}`);
    await show("canciones"); await row(2).click(); await row(4).click({ modifiers: ["Shift"] }); const a = await names();
    await $(SRC("jellyfin")).click(); is(await names(), a, "misma fuente:");
    await $(`#main ${HEAD} button:has-text('Título')`).click(); is((await names()).sort(), [...a].sort(), "otro orden:");
    await $(SRC("pc")).click(); is(await names(), [], "las que no se ven:"); is(await $("#main .selbar").count(), 0);
    await show("playlist"); await $(`#main [data-key='1'] ${CELL}`).click(); await $(`#main [data-key='3'] ${CELL}`).click({ modifiers: ["Control"] }); const b = await names();
    await st(() => { REORDER["playlist:rock"](0, 6); draw(); }); is(await names(), b, "al reordenar:");
  });
  await test("W1-07: Volver regresa a Reproduciendo, en su panel", async () => {
    await show("album"); await page.keyboard.press("Control+p"); await $("#player .pill:has-text('Cola')").click(); await $("#player .ptitle .link").first().click(); is(await st(() => [here().p, S.player]), ["artista", null]);
    await page.keyboard.press("Alt+ArrowLeft"); is(await st(() => [here().p, S.player]), ["album", "cola"]);
    await page.keyboard.press("Alt+ArrowRight"); is(await st(() => [here().p, S.player]), ["artista", null]); await $("#title [aria-label=Volver]").click(); is(await st(() => S.player), "cola");
    await page.keyboard.press("Escape"); await page.keyboard.press("Escape"); is(await st(() => [here().p, S.player]), ["album", null]);
  });
  await test("W1-08: cerrar puede salir de verdad", async () => {
    await show("ajustes-windows"); await $("#main .pick").click(); await page.locator("#fly button:has-text('Salir de Nimbeat')").click(); await $(".closew").click();
    is(await st(() => [S.shell, S.playing]), ["cerrada", false]); is(await page.locator("#shell .tray .mark").count(), 0, "ícono en la bandeja:");
    await page.locator("#shell .tk[data-a=restore]").click(); is(await st(() => [S.shell, S.closed, S.playing]), [null, false, false]);
  });
  await test("W1-09 y W1-18: el asistente conecta lo que se eligió, y saltarlo no agrega nada", async () => {
    await show("asistente-bienvenida"); await st(() => { ACT.setup(1); ACT.setup(2); draw(); });
    await page.locator("#setup .srow:has-text('Tu servidor') .btn").click(); is(await page.locator("#over .kind").allTextContents().then(x => x.length), 3); await page.locator("#over .kind:has-text('Navidrome')").click();
    await page.locator("#addr").fill("http://mi-servidor.casa:4533"); await page.locator("#user").fill("ana"); await page.locator("#pass").fill("buena"); await page.keyboard.press("Enter"); await page.waitForTimeout(2600);
    await page.locator("#setup .srow:has-text('Carpeta de red') .btn").click(); await page.locator("#over [role=radio]:has-text('SFTP')").click(); await page.locator("#addr").fill("sftp://10.0.0.5/musica"); await page.locator("#user").fill("ana"); await page.keyboard.press("Enter"); await page.waitForTimeout(1100);
    await page.locator("#over footer .btn:last-child").click(); await page.locator("#over footer .btn:last-child").click(); await page.waitForTimeout(1900);
    is(await st(() => S.sources.map(s => [s.name, s.at])), [["Navidrome", "http://mi-servidor.casa:4533"], ["SFTP", "sftp://10.0.0.5/musica"]]);
    const said = await $("#setup .group").first().textContent(); if (!said.includes("sftp://10.0.0.5") || said.includes("NAS")) throw new Error("muestra otra fuente: " + said.slice(0, 90));
    await page.locator("#setup footer .btn:has-text('Saltar')").click(); await page.locator("#over footer .btn:last-child").click(); is(await st(() => [here().p, S.sources.length, S.unfinished]), ["inicio", 2, 1]);
    await $("#main .finish .btn").first().click(); is(await st(() => [S.setup.step, S.setup.again]), [2, false]); if ((await $("#setup .kicker").textContent()).includes("Repetir")) throw new Error("dice Repetir");
    is(await $("#setup ol i").allTextContents().then(x => x.join("")), "234", "Resumen va sin número:");
  });
  await test("W1-10: calidad de la cola, copia fijada y filtros del ecualizador", async () => {
    await show("cola"); await $("#player .qtools .pick").click(); await page.locator("#over .opt:has-text('Solo en este PC')").click(); await page.locator("#over footer .btn:last-child").click();
    is(await st(() => S.queueMode.mode), "pconly"); if (!await $("#player .qrow.off").count()) throw new Error("no marca las que se saltan");
    await page.keyboard.press("Control+ArrowRight"); is(await st(() => localCopy(cur().a, nowCopy().id, cur().i)), true, "saltó las que no están en el PC:");
    await show("playlist"); await $("#main [data-key='0']").click({ button: "right" }); await page.locator("#fly button:has-text('qué copia suena aquí')").click(); await page.locator("#over .opt:has-text('NAS')").click();
    await $(`#main [data-key='0'] ${CELL}`).dblclick(); is(await st(() => [nowCopy().id, signalPath().steps[0].v]), ["nas", "NAS · fijada en la playlist"]);
    await show("ecualizador-parametrico"); await $("#main .ptable .pick").first().click(); is(await page.locator("#fly [role=menuitemradio]").count(), 7); await page.locator("#fly button:has-text('Paso alto')").click();
    is(await st(() => [snd().eq.para[0][0], Math.round(response(snd().eq.para[0], 20)) < -10]), ["hp", true]);
    await show("canciones"); await $("#main .pick[data-v=ordenar]").click(); await page.locator("#fly button:has-text('Llegada')").click(); is(await st(() => { const d = LISTS.canciones.songs.map(s => album(s[0]).added); return [S.lib.songs[0], d.every((x, i) => !i || d[i - 1] <= x)]; }), ["added", true]);
  });
  await test("W1-19: todo con el teclado", async () => {
    const focus = () => st(() => document.activeElement.dataset.key ?? document.activeElement.className);
    await show("canciones"); await $("#main [data-key='3']").focus(); await page.keyboard.press("Shift+F10"); await page.keyboard.press("End"); await page.keyboard.press("Enter"); is(await st(() => S.dialog.k), "informacion"); await page.keyboard.press("Escape"); is(await focus(), "3", "el foco vuelve a la fila:");
    await page.keyboard.press("Shift+F10"); await page.keyboard.press("ArrowDown"); await page.keyboard.press("Enter"); is(await focus(), "3", "después de una acción del menú:");
    await show("playlist-nueva"); await page.keyboard.type("Prueba"); await page.keyboard.press("Enter"); is(await st(() => [S.dialog, playlist(here().id).t]), [null, "Prueba"]);
    await show("importar"); await page.locator("#url").fill("https://open.spotify.com/playlist/37i9dQ"); await page.keyboard.press("Enter"); is(await st(() => S.dialog.k), "importando");
    await show("albumes"); const name = () => st(() => document.activeElement.closest("[data-tile]")?.dataset.id), at = k => st(k => sortedAlbums()[k].id, k), ids = await st(() => sortedAlbums().map(a => a.id)), cols = await st(() => getComputedStyle(document.querySelector("#main .tiles")).gridTemplateColumns.split(" ").length);
    await $("#main .tile .name").first().focus(); await page.keyboard.press("ArrowRight"); is(await name(), ids[1]); await page.keyboard.press("ArrowDown"); is(await name(), ids[1 + cols]); await page.keyboard.press("ArrowLeft"); await page.keyboard.press("ArrowUp"); is(await name(), ids[0]);
    await page.keyboard.press("Shift+ArrowRight"); is(await st(() => S.sel.ids.size), 2); await page.keyboard.press("Control+Space"); is(await st(() => S.sel.ids.size), 1); await page.keyboard.press("Control+a"); is(await st(() => S.sel.ids.size), ids.length); is(await $("#main .selbar").count(), 1);
    await page.keyboard.press("Escape"); await page.keyboard.press("Home"); await page.keyboard.press("Enter"); is(await p(), "album");
  });
  await test("W1-20: Volver se salta lo borrado, y Aplicar quita y agrega", async () => {
    await show("inicio"); await st(() => { go("album", { id: "kob" }); go("playlist", { id: "rock" }); ACT.pldelete("rock"); draw(); }); await page.keyboard.press("Alt+ArrowLeft"); is(await st(() => here()), { p: "album", id: "kob" });
    await show("fuente-smb"); await st(() => { ACT.removesource("nas"); draw(); }); await page.keyboard.press("Alt+ArrowLeft"); is(await p(), "inicio", "una fuente quitada:");
    const songs = () => st(() => playlist("dom").songs.map(s => songOf(s).t));
    await show("actualizar-enlace"); const a = await songs(); await $("#main .head .btn").click(); const b = await songs(); is([b.length, b.includes("Mudanza")], [a.length + 1, false]); await $("#snack button").click(); is(await songs(), a, "deshacer:");
    await show("actualizar-enlace"); await $("#main [data-a=form][data-v='1']").click(); await $("#main .head .btn").click(); is((await songs()).includes("Mudanza"), true, "si se deja:");
  });
  await test("W1-21: el buscador de ajustes encuentra lo que existe", async () => {
    for (const w of ["crossfeed", "perfil", "versión", "renombrar", "convertir", "transparencia", "carpeta", "dither", "profile", "rename", "folder"]) { await show("tu"); await $("#setq").fill(w); if (!await $("#main .ydetail .srow").count()) throw new Error("sin resultados: " + w); }
    await $("#setq").fill("volumen"); if (await $("#main .ydetail .srow").count() < 4) throw new Error("volumen encuentra muy poco");
    const bad = await st(() => SETTINGS_INDEX.filter(([p]) => !(p.startsWith("dlg:") ? DIALOG[p.slice(4)] : PAGES[p])).map(x => x[0])); is(bad, [], "llevan a pantallas que no existen:");
  });
  await test("W1-22: el informe de Diagnóstico dice lo mismo que la ruta", async () => {
    for (const [out, alb, mode, want] of [["q11", "kob", "excl", "176400 Hz"], ["q11", "animal", "excl", "96000 Hz"], ["spk", "animal", "shared", "48000 Hz"], ["q11", "clara", "excl", "44100 Hz"]]) { const line = await st(`(() => { show("diagnostico"); S.out = "${out}"; S.sound["${out}"].mode = "${mode}"; S.now = { alb: "${alb}", i: 0 }; return reportLines()[2]; })()`); if (!line.includes(want)) throw new Error(`${out} con ${alb}: ${line}`); }
    is(await st(() => PLAYLISTS.filter(p => p.from === "tidal").flatMap(p => p.songs).concat(MIXES.flatMap(m => m.songs)).filter(([a]) => ["DSD", "MP3"].includes(album(a).badge)).length), 0, "DSD en Tidal:");
    await show("album"); is(await $("#main .down").count(), 8, "«8 de 10 descargadas»:");
  });
  await test("W1-23: al arrastrar en la cola, el título se corre", async () => {
    await show("cola"); const rows = $("#player [data-reorder] [data-row]"), a = await rows.nth(0).locator("[data-grip]").boundingBox(), b = await rows.nth(6).boundingBox();
    await page.mouse.move(a.x + 8, a.y + 10); await page.mouse.down(); await page.mouse.move(a.x + 8, a.y + 80, { steps: 4 }); await page.mouse.move(a.x + 8, b.y + 26, { steps: 10 }); await page.waitForTimeout(250);
    const hits = await st(() => { const line = document.querySelector("#player [data-divider]").getBoundingClientRect(); return [...document.querySelectorAll("#player .qrow[data-row]:not(.dragging)")].filter(e => { const r = e.getBoundingClientRect(); return Math.min(r.bottom, line.bottom) - Math.max(r.top, line.top) > 4; }).length; }); await page.mouse.up(); is(hits, 0, "filas encima del título:");
  });
  await test("W1-26: la barra de la maqueta y el panel de Sonido, en ventanas angostas", async () => {
    const small = await browser.newPage({ viewport: { width: 1280, height: 860 }, reducedMotion: "reduce" }); await small.goto(`${URL}?lang=es&theme=light#sonido-mini`);
    for (const [w, h] of [[1024, 700], [720, 700], [390, 800]]) {
    await small.setViewportSize({ width: w, height: h }); await small.waitForTimeout(80);
    const off = await small.evaluate(() => { const bar = document.querySelector("#bar").getBoundingClientRect(); return [...document.querySelectorAll("#bar button")].filter(b => { const r = b.getBoundingClientRect(); return r.right > innerWidth + 1 || r.left < -1 || r.bottom > bar.bottom + 1; }).length; }); is(off, 0, w + " px, controles fuera:");
    await small.locator("[data-tool=index]").click(); is(await small.evaluate(() => document.querySelector(".mindex").getBoundingClientRect().top >= document.querySelector("#bar").getBoundingClientRect().bottom), true, w + " px, el índice tapa la barra:"); await small.keyboard.press("Escape");
      for (const size of ["min", "normal"]) { await small.locator(`[data-tool=size][data-v=${size}]`).click(); is(await small.evaluate(() => { const f = document.querySelector("#fly .soundfly").getBoundingClientRect(), win = document.querySelector("#win").getBoundingClientRect(); return f.bottom <= win.bottom + 1 && f.top >= win.top - 1; }), true, `${w} px, ${size}: el panel se sale`); }
    }
    await small.close();
  });
  // ---- lo que encontró la revisión 2
  await st(() => { TOOL.profile = "audiophile"; });   // el asistente lo dejó en Esencial
  /** Arrastra de un punto a otro con `steps` movimientos y corre `during` antes de soltar. */
  const dragTo = async (a, b, steps, during) => { await page.mouse.move(a.x, a.y); await page.mouse.down(); await page.mouse.move(a.x - 40, a.y + 6, { steps: 3 }); await page.mouse.move(b.x, b.y, { steps }); if (during) await during(); await page.mouse.up(); };
  const spot = async q => { const r = await $(q).boundingBox(); return { x: r.x + 30, y: r.y + r.height / 2, box: r }; };
  await test("W1-29: soltar una canción en una playlist, 24 veces", async () => {
    await show("canciones");
    for (let i = 0; i < 24; i++) {
      const id = ["bici", "rock", "dom"][i % 3], from = await spot(`#main [data-key='${2 + i % 5}'] ${CELL}`), to = await spot(`#pane [data-droppl=${id}]`), len = await st(`playlist("${id}").songs.length`);
      await dragTo(from, { x: to.x + i % 7, y: to.y + i % 3 }, 2 + i, async () => { const now = await spot(`#pane [data-droppl=${id}]`); is(now.box, to.box, `el nombre no se mueve (${id}):`); is(await st(() => [...document.querySelectorAll("#pane .target")].map(e => e.dataset.droppl)), [id], "marcada:"); });
      is(await st(`playlist("${id}").songs.length`), len + 1, `intento ${i + 1}, ${id}:`);
    }
    is(await $("#pane [data-droppl=jazz]").count(), 0, "las de la cuenta de Tidal no están en Playlists:");
    const fixed = await st(() => { const p = playlist("dom"); p.readOnly = true; draw(); return p.songs.length; }); await dragTo(await spot(`#main [data-key='2'] ${CELL}`), await spot("#pane [data-droppl=dom]"), 5); is(await st(() => playlist("dom").songs.length), fixed, "una de solo lectura:");
  });
  await test("W1-29: soltar un archivo en cada zona", async () => {
    const file = () => page.evaluateHandle(() => { const x = new DataTransfer(); x.items.add(new File(["x"], "Prueba.flac")); return x; });
    for (const [zone, ok] of [["queue", () => !S.dropping && !S.outside && S.snack.m.includes("Prueba.flac")], ["play", () => S.outside === "C:\\Descargas\\Prueba.flac"], ["folder", () => S.sources.length === 6]]) for (const times of [1, 2, 3]) {
      await show("albumes"); const d = await file(); await page.dispatchEvent("#main", "dragover", { dataTransfer: d }); const q = `#drop [data-drop=${zone}]`, box = await $(q).boundingBox();
      for (let i = 0; i < times; i++) await page.dispatchEvent(q, "dragover", { dataTransfer: d }); is(await $(q).boundingBox(), box, `la zona no cambia de tamaño (${zone}):`); is(await page.locator("#drop .target").count(), 1); await page.dispatchEvent(q, "drop", { dataTransfer: d }); is(await st(ok), true, zone + ":");
    }
  });
  await test("W1-30: las filas conservan el foco al redibujarse", async () => {
    const at = () => st(() => document.activeElement.dataset.key ?? document.activeElement.tagName), key = k => page.keyboard.press(k);
    await show("canciones"); await $(`#main [data-key='2'] ${CELL}`).click(); await key("ArrowDown"); is(await at(), "3", "clic y ↓:"); await key("Enter"); is(await at(), "3", "después de Entrar:"); await key("Space"); is([await at(), await st(() => S.playing)], ["3", false], "después de Espacio:"); await page.keyboard.press("Control+ArrowRight"); await key("ArrowDown"); is(await at(), "4", "al cambiar de canción:");
    await st(() => { S.pos = cur().d; next(true); draw(); }); await key("ArrowDown"); is(await at(), "5", "al terminar una canción:");
    await show("playlist"); const len = await st(() => playlist("rock").songs.length); await $(`#main [data-key='3'] ${CELL}`).click(); await key("Delete"); is([await st(() => playlist("rock").songs.length), await at()], [len - 1, "3"], "clic y Supr:"); await key("End"); await key("Delete"); is([await st(() => playlist("rock").songs.length), await at()], [len - 2, String(len - 3)], "quitar la última:");
    await show("album"); await $("#main [data-key='1']").focus(); for (let i = 0; i < 4; i++) await key("Shift+ArrowDown"); is([await st(() => [...S.sel.ids].map(Number)), await at()], [[1, 2, 3, 4, 5], "5"], "Mayús + ↓ cuatro veces:");
    await key("Escape"); await $("#main [data-key='0']").focus(); await key("Control+Space"); await key("ArrowDown"); await key("ArrowDown"); await key("Control+Space"); is([await st(() => [...S.sel.ids]), await at()], [["0", "2"], "2"], "Ctrl + Espacio y ↓ dos veces:");
    await show("cola"); await $("#player [data-row][data-key='3']").focus(); await key("Delete"); await key("ArrowDown"); is(await at(), "4", "en la cola, Supr y ↓:"); await key("Enter"); if (!await st(() => !!document.activeElement.closest("#player [data-row]"))) throw new Error("en la cola, Entrar suelta el foco");
    await show("canciones"); await $("#main [data-key='4']").click({ button: "right", position: { x: 200, y: 10 } }); await page.locator("#fly button:has-text('continuación')").click(); await key("ArrowDown"); is(await at(), "5", "después del menú:");
  });
  await test("W1-30: ningún control pierde el foco al redibujar su pantalla", async () => {
    let count = 0; const lost = [];
    for (const id of await st(() => FLAT.map(x => x[0]))) {
      await show(id);
      const [n, bad] = await st(() => {
        const all = () => [...document.querySelectorAll("#stage :is(button,input,textarea,summary,[data-row],.scr)")].filter(e => !e.disabled && e.checkVisibility() && !e.closest("[inert]") && !(S.fly.length && !e.closest("#fly")) && e.id !== "q"), out = [], name = e => e.tagName + "|" + (e.getAttribute("aria-label") || e.textContent).trim().slice(0, 40);
        // De cada tipo de control, el segundo que haya: si el foco se fuera al primero, se notaría.
        const kinds = {}; all().forEach((e, i) => { const k = [e.closest("[data-part]").id, e.tagName, e.dataset.a, e.dataset.r, e.matches("[data-row]") && e.dataset.scope].join(); (kinds[k] ||= []).push([i, name(e)]); });
        const keys = Object.values(kinds).map(x => x[1] || x[0]);
        for (const [i] of keys) {
          const now = all()[i]; if (!now) continue; const was = name(now);
          now.focus({ preventScroll: true }); if (document.activeElement !== now) continue;
          for (const k of Object.keys(painted)) painted[k] = null; draw();
          const a = document.activeElement; if (name(a) !== was || a === document.body) out.push(was + " → " + name(a));
        }
        return [keys.length, out];
      });
      count += n; if (bad.length) lost.push(`${id}: ${[...new Set(bad)].slice(0, 2).join("; ")}`);
    }
    console.log(`  ${count} controles enfocados y redibujados`); if (lost.length) throw new Error(`${lost.length} pantallas: ` + lost.slice(0, 8).join(" / "));
  });
  await test("W1-31: en Compartido, la frecuencia la cambia Nimbeat en el paso 4, y Windows solo mezcla", async () => {
    for (const [alb, change, c] of [["animal", "De 96 a 48 kHz", 1], ["clara", "De 44,1 a 48 kHz", 1], ["puente", "De 44,1 a 48 kHz", 1], ["amor", "Nada aplicado", 0]]) {
      const r = await st(`(() => { show("ruta-compartida"); S.now = { alb: "${alb}", i: 0 }; S.sound.spk.vol = 100; draw(); const r = signalPath(); return { v: r.steps[3].v, c: r.steps[3].c, d: r.steps[3].d, out: r.steps[5].v + r.steps[5].d, note: r.note, page: document.querySelector("#player").textContent.replace(/\\u00a0/g, " ") }; })()`);
      is([r.v.replace(/\u00a0/g, " "), r.c], [change, c], alb + ":"); if (c && !/Nimbeat, con soxr/.test(r.d)) throw new Error("no dice quién la cambia: " + r.d); if (/remuestrea|\bde \d/i.test(r.out)) throw new Error("el paso 6 habla de frecuencias: " + r.out); if (!r.page.includes(change)) throw new Error("no se ve en la ruta");
    }
    is(await st(() => Object.entries(TX).filter(([, v]) => /Windows[^.]*(remuestrea|convierte|cambia la frecuencia)|Windows[^.]*(resample|converts)/i.test(v.join(" · ").replace(/Nimbeat[^.]*/g, ""))).map(x => x[0])), [], "textos que dicen que lo hace Windows:");
    is(await st(() => { S.sound.spk.mode = "excl"; S.now = { alb: "animal", i: 0 }; const a = signalPath().steps[3].c; S.now = { alb: "horas", i: 0 }; return [a, signalPath().steps[3].v.replace(/\u00a0/g, " ")]; }), [0, "De 88,2 a 96 kHz"], "en exclusivo, solo si la salida no la acepta:");
  });
  await test("W1-32 y W1-33: las frecuencias son las del motor", async () => {
    is(await st(() => [64, 128, 256, 512].map(pcmRateForDsd)), [88.2, 88.2, 176.4, 176.4], "pcmRateForDsd:"); is(await st(() => [[96, [48]], [44.1, [48, 96]], [44.1, [48, 88.2]], [192, [48, 96]], [88.2, [44.1, 48, 96, 192]]].map(x => pickRate(...x))), [48, 48, 88.2, 96, 96], "pickRate:");
    const text = q => $(q).textContent().then(x => x.replace(/\u00a0/g, " "));
    for (const [alb, dsd, hertz, khz] of [["kob", "pcm", "88200 Hz", "88,2 kHz"], ["horas2", "pcm", "88200 Hz", "88,2 kHz"], ["kob", "dop", "176400 Hz", "176,4 kHz"], ["horas2", "dop", "352800 Hz", "352,8 kHz"]]) {
      await st(`(() => { show("ruta"); S.sound.q11.dsd = "${dsd}"; S.now = { alb: "${alb}", i: 0 }; draw(); })()`); if (!(await text("#player .path")).includes(khz)) throw new Error(`la ruta de ${alb} (${dsd}) no dice ${khz}`);
      await st(() => { go("diagnostico"); draw(); }); for (const s of ["#main pre >> nth=0", "#main pre >> nth=1"]) if (!(await text(s)).includes(hertz)) throw new Error(`el informe o el registro de ${alb} (${dsd}) no dice ${hertz}`);
    }
    await show("ajustes-avanzado"); const adv = await text("#main .ydetail"); if (!adv.includes("88,2 kHz para DSD64 y DSD128; 176,4 kHz desde DSD256")) throw new Error("Avanzado no dice la regla");
    await show("dac"); const q11 = await text("#main .ydetail"); if (!q11.includes("44,1 – 384 kHz") || !q11.includes("DSD64, DSD128") || q11.includes("DSD256") || q11.includes("768")) throw new Error("el Q11 no dice hasta 384 kHz y DSD128");
    is(await st(() => reportLines()[2].includes("ms") && (S.out = "spk", reportLines()[2].includes("100 ms"))), true, "búfer en Compartido:");
  });
  await test("W1-35: Volver y Adelante pasan por cada carpeta y cada búsqueda", async () => {
    const back = () => page.keyboard.press("Alt+ArrowLeft"), on = () => page.keyboard.press("Alt+ArrowRight"), path = () => st(() => [here().p, here().src, here().path]), title = () => $("#main .fbar [aria-current]").textContent();
    await show("inicio"); await $("#pane button:has-text('Carpetas')").click(); await $("#main .files .dr:has-text('Soda Stereo')").click(); await $("#main .files .dr:has-text('Canción Animal')").click(); is(await title(), "Canción Animal");
    await back(); is(await p(), "carpetas", "sube a la de antes:"); is([await path(), await title()], [["carpetas", "dropbox", ["Soda Stereo"]], "Soda Stereo"]); await back(); is(await path(), ["carpetas", "dropbox", []]); await back(); is(await p(), "inicio"); await on(); await on(); await on(); is([await path(), await title()], [["carpetas", "dropbox", ["Soda Stereo", "Canción Animal"]], "Canción Animal"], "Adelante:");
    await $(SRC("nas")).click(); is([await path(), await st(() => S.lib.src)], [["carpetas", "nas", []], "nas"]); await back(); is([await path(), await st(() => S.lib.src)], [["carpetas", "dropbox", ["Soda Stereo", "Canción Animal"]], "all"], "con el filtro de antes:");
    await st(() => { document.querySelector("#main .files .dr .cell"); go("album", { id: "kob" }); draw(); }); await back(); is(await title(), "Canción Animal", "desde otra pantalla:");
    const search = async q => { await page.keyboard.press("Control+f"); await page.keyboard.type(q); await page.keyboard.press("Enter"); }, h1 = () => $("#main .head h1").textContent(), field = () => page.locator("#q").inputValue();
    await show("inicio"); await search("azul"); await search("cerati"); is(await h1(), "Resultados para «cerati\u202f»"); await back(); is([await h1(), await field()], ["Resultados para «azul\u202f»", "azul"]); await back(); is(await p(), "inicio"); await on(); await on(); is(await h1(), "Resultados para «cerati\u202f»");
    await page.keyboard.press("Control+f"); await page.keyboard.type("faros"); await $("#main .card.top .open").click(); is(await p(), "artista", "sin Entrar:"); await back(); is([await h1(), await field()], ["Resultados para «faros\u202f»", "faros"]); await back(); is(await h1(), "Resultados para «cerati\u202f»");
    await page.keyboard.press("Control+f"); await page.keyboard.type("jazz"); await st(() => { go("inicio"); draw(); }); await st(() => { S.search.q = "otra cosa"; draw(); }); await back(); is(await field(), "jazz", "lo escrito después no cambia la búsqueda:");
    await show("playlist"); await $("#main [aria-label='Editar playlist']").click(); is(await p(), "playlist-editar"); await $("#main .btn:has-text('Listo')").click(); is(await p(), "playlist"); await back(); is(await p(), "inicio", "la edición terminada no es un paso:"); await on(); is(await p(), "playlist"); await on(); is(await p(), "playlist");
    await show("ecualizador"); await $("#main .srow:has-text('AutoEQ')").first().click(); await $("#main .dr").first().click(); is(await p(), "ecualizador"); await back(); is(await p(), "inicio", "después de elegir audífonos:");
    await show("tu"); await $("#setq").fill("crossfeed"); await $("#main .ydetail .srow").first().click(); is(await p(), "salidas"); await back(); is([await p(), await page.locator("#setq").inputValue()], ["tu", "crossfeed"], "la búsqueda de Ajustes:");
    await show("albumes"); await $("#main .tile .name").nth(5).focus(); const name = await st(() => document.activeElement.textContent); await page.keyboard.press("Enter"); is(await p(), "album"); await back(); is(await st(() => document.activeElement.textContent), name, "el foco vuelve a la misma portada:");
  });
  const menuPlay = () => page.locator("#fly button:has-text('Reproducir')").first().click(), now = () => st(() => [S.now.alb, S.now.i, S.queue.length, S.playing]);
  await test("W1-36: reproducir desde el menú de la cola salta a la canción y conserva lo que sigue", async () => {
    for (const [id, row] of [["inicio", "#dock [data-row][data-key='4']"], ["cola", "#player [data-row][data-key='4']"], ["reproduciendo", "#player .sumw .stack .dir >> nth=4"]]) {
      await show(id); const [alb, i] = await st(() => S.queue[4]); await st(() => ACT.qplay(4)); const want = await now(); is(want.slice(0, 2), [alb, i]);
      await show(id); await $(row).click({ button: "right" }); await menuPlay(); is(await now(), want, `${id}, igual que el doble clic:`);
    }
    await show("reproduciendo"); const a = await now(); await st(() => { S.playing = false; draw(); }); await $("#player .ptitle [data-a=ctxnow]").click(); await menuPlay(); is([await now(), await st(() => S.pos)], [a, 0], "la que suena:");
    await show("inicio"); await $("#mini .nowp").click({ button: "right", position: { x: 100, y: 12 } }); await menuPlay(); is(await now(), a, "desde el reproductor:");
    await show("canciones"); await $(`#main [data-key='6'] ${CELL}`).click({ button: "right" }); await menuPlay(); is(await st(() => S.queue.filter(q => !q[2]).length), await st(() => LISTS.canciones.songs.length - 7), "en una lista, sigue con ella:");
  });
  await test("W1-47: el clic derecho actúa sobre lo que se tocó", async () => {
    const songs = async q => { await $(q).first().click({ button: "right" }); if (!await st(() => S.fly.length)) throw new Error("sin menú: " + q); const n = await st(() => S.ctx.songs.length); await page.keyboard.press("Escape"); return n; };
    await show("carpetas"); await $(SRC("nas")).click(); is(await songs("#main .files .dr:has-text('Los Faros')"), 7, "Los Faros en el NAS:"); is(await songs("#main .tree .sub:has-text('Los Faros')"), 7, "en el árbol:"); is(await songs("#main .tree .node:has-text('NAS')"), await st(() => FOLDERS.nas.reduce((n, id) => n + album(id).tr.length, 0)), "la fuente entera:");
    await $("#main .files .dr:has-text('Los Faros')").click({ button: "right" }); if (/imagen|Elegir una foto/i.test(await page.locator("#fly").textContent())) throw new Error("ofrece la imagen del artista"); await menuPlay(); is(await st(() => S.queue.filter(q => !q[2]).length), 6);
    for (const [id, q, n] of [["catalogo", "#main .qk", 6], ["tidal-mix", "#main .dextra .dir", 6], ["buscar-resultados", "#main .card.top", 15], ["playlist-editar", "#main .editlist [data-row] >> nth=2", 1], ["reproduciendo", "#player .sumw .stack .dir", 1], ["reproduciendo", "#player .ptitle h1", 1], ["inicio", "#mini .now1", 1], ["inicio", "#dock .dsnow h3", 1], ["buscador", ".finder .fi", 15]]) { await show(id); is(await songs(q), n, `${id} ${q}:`); }
    await show("playlist-editar"); const len = await st(() => playlist("rock").songs.length); await $("#main .editlist [data-row] >> nth=2").click({ button: "right" }); await page.locator("#fly button:has-text('Quitar de la playlist')").click(); is(await st(() => playlist("rock").songs.length), len - 1);
  });
  await test("W1-38: un preset guardado vuelve igual, con su tipo y sus bandas", async () => {
    const eq = () => st(() => { const { kind, para, g, pre } = snd().eq; return kind === "para" ? { kind, para, pre } : { kind, g, pre }; }), save = async name => { await $("#main .eqside .btn").click(); await page.locator("#presetname").fill(name); await page.keyboard.press("Enter"); }, pick = name => $(`#main .plist button:has-text('${name}')`).click();
    await show("ecualizador-parametrico"); await page.locator("#b1-2").fill("4,5"); await page.keyboard.press("Tab"); await $("#main .ptable [data-a=bandremove]").last().click(); const a = await eq(); is([a.kind, a.para[1][2], a.para.length], ["para", 4.5, 5]);
    await save("Mis bandas"); await pick("Plano"); is((await eq()).kind, "10"); await pick("Mis bandas"); is(await eq(), a, "paramétrico:");
    await page.locator("#b1-2").fill("-3"); await page.keyboard.press("Tab"); await pick("Mis bandas"); is(await eq(), a, "cambiarlo después no cambia lo guardado:");
    await show("ecualizador"); await $("#main [data-a=eqkind][data-v='15']").click(); await st(() => { moveBand(14, 5); snd().eq.pre = -6; draw(); }); const b = await eq(); await save("Quince"); await pick("Voces"); is((await eq()).kind, "15", "uno incluido se adapta:"); await pick("Quince"); is(await eq(), b, "de 15 bandas, con su preamplificación:");
    is(await st(() => PRESETS.map(p => p.name + ":" + p.g.join())), ["flat:0,0,0,0,0,0,0,0,0,0", "bass:5,4,3,1.5,0,0,0,0,0,0", "vocal:-2,-1.5,-1,0,1.5,3,3,2,0.5,0", "soft:0,0,0,0,0,0,-0.5,-1.5,-3,-4", "loudness:5,4,2,0,-1,-1,0,1.5,3,4", "clarity:0,0,-1,-1.5,-1,0,1.5,3,3,2"], "los de Eq.BUILT_IN:");
  });
  await test("W1-39: marcar una columna siempre la muestra, y el menú dice cuáles no caben", async () => {
    const shown = () => page.locator("#main .dth [role=columnheader] .cut").allTextContents(), said = () => page.locator("#fly .check.nofit span").allTextContents(), mark = name => page.locator(`#fly .check:has-text('${name}')`).click();
    await show("canciones"); if (!(await shown()).includes("Calidad")) throw new Error("la lista principal sale sin la calidad: " + await shown());
    await show("columnas"); is(await said(), ["Fuentes"], "lo que no cabe al empezar:");
    for (const name of ["Año", "Género", "Llegada", "Última vez"]) { await show("columnas"); await mark(name); const now = await shown(); if (!now.includes(name)) throw new Error(`«${name}» no aparece: ${now}`); is((await said()).some(x => now.includes(x)), false, "lo que dice el menú:"); await mark(name); if ((await shown()).includes(name)) throw new Error(`«${name}» no se quita`); }
    await show("columnas"); await mark("Fuentes"); if (!(await shown()).includes("Fuentes")) throw new Error("tocar una que no cabe no la trae"); await mark("Fuentes"); is([(await shown()).includes("Fuentes"), await st(() => S.ui.cols.includes("src"))], [false, false], "tocarla otra vez la quita:");
    await show("columnas"); for (const name of ["Año", "Género", "Llegada", "Última vez"]) await mark(name); const all = await shown(), out = await said(); is(all.slice(1).concat(out).sort(), ["Artista", "Calidad", "Duración", "Fuentes", "Género", "Llegada", "Última vez", "Álbum", "Año"].sort(), "todas las marcadas están a la vista o en el aviso:"); if (!all.includes("Última vez")) throw new Error("la última marcada no se ve");
    await page.keyboard.press("Escape"); await page.keyboard.press("Control+j"); if ((await shown()).length <= all.length) throw new Error("no vuelven al cerrar el panel");
    await $("#main [data-v=columnas]").click(); await page.locator("#fly .btn").click(); is(await st(() => [S.ui.cols, S.ui.picked]), [["artist", "album", "quality", "src", "time"], []], "dejar como venían:");
  });
  await test("W1-40: una sola marca en el menú, y la barra cuenta lo que se ve", async () => {
    const marks = () => page.locator("#pane .dn.on, #pane [aria-current]").count(), what = () => $("#mini .sb.what").textContent().then(x => x.replace(/\u00a0/g, " "));
    await show("catalogo"); is(await marks(), 1); is(await what(), "4 mixes · 6 álbumes nuevos"); await show("inicio"); await $("#pane button:has-text('Catálogo')").click(); is([await marks(), await what()], [1, "4 mixes · 6 álbumes nuevos"], "desde el menú:");
    await show("albumes"); await $(SRC("pc")).click(); is([await marks(), await what()], [2, "1.204 canciones"], "en Álbumes la fuente sí filtra:"); await $("#pane button:has-text('Playlists')").first().click(); is([await marks(), await what()], [1, "4 playlists"], "en Playlists no:");
    await $(SRC("pc")).click(); is(await st(() => [here().p, S.lib.src]), ["albumes", "pc"], "tocar la fuente lleva a donde filtra:"); await show("carpeta"); if (!(await what()).startsWith("10 canciones")) throw new Error("dentro de una carpeta: " + await what()); await show("filtro-activo"); is(await what(), await st(() => count("songs", sortedSongs().length)), "con filtros:");
  });
  const small = async f => { await page.setViewportSize({ width: 844, height: 604 }); try { await f(); } finally { await page.setViewportSize({ width: 1204, height: 804 }); } };
  await test("W1-41: el panel que se abre encima se cierra con Esc y con un clic afuera", () => small(async () => {
    const open = () => st(() => panelOpen());
    await show("canciones"); await $("#main [data-key='1']").focus(); await page.keyboard.press("Control+j"); is([await open(), await st(() => !!document.activeElement.closest("#dock"))], [true, true]); await page.keyboard.press("Escape"); is([await open(), await st(() => document.activeElement.dataset.key)], [false, "1"], "Esc, y el foco vuelve:");
    await page.keyboard.press("Control+j"); const song = await st(() => S.now.i); await page.mouse.click(300, 300); is([await open(), await st(() => [S.sel.ids.size, S.now.i])], [false, [0, song]], "un clic afuera solo lo cierra:");
    await page.keyboard.press("Control+j"); await $("#dock .dsnow .link").first().click(); is([await p(), await open()], ["artista", false], "al ir a otro lugar:"); await page.keyboard.press("Control+j"); await $("#dock [role=tab]:has-text('Ruta')").click(); is(await open(), true, "un clic adentro no lo cierra:");
  }));
  await test("W1-41: con lugar al lado, el panel no se cierra solo", async () => { await show("canciones"); await page.keyboard.press("Escape"); await page.mouse.click(400, 95); is(await st(() => panelOpen()), true); });
  await test("W1-42: los tres niveles del menú quedan a la vista, y ← devuelve el foco", async () => {
    const said = () => st(() => document.activeElement.textContent.trim());
    await small(async () => {
      await show("inicio"); await $("#title [data-v=menu-todo]").click(); await page.locator("#fly button:has-text('Ver')").click();
      for (const [name, n] of [["Tema", 3], ["Idioma", 2]]) {
        await page.locator(`#fly [data-fly='1'] button:has-text('${name}')`).click(); is(await page.locator("#fly .flyout").count(), 3, name + ":");
        const r = await st(() => [...document.querySelectorAll("#fly .flyout")].map(e => { const b = e.getBoundingClientRect(); return [b.left, b.right, b.top, b.bottom]; })), from = await page.locator(`#fly [data-fly='1'] button:has-text('${name}')`).boundingBox(); if (r[2][0] < r[1][1] - 12 && r[2][1] > r[1][0] + 12) throw new Error("se monta sobre el del medio"); if (r[2][2] > from.y + from.height || r[2][3] < from.y) throw new Error("queda lejos de su opción"); if (r.some(b => b[0] < 12 || b[1] > 833)) throw new Error("se sale de la ventana");
        await page.keyboard.press("ArrowLeft"); is([await page.locator("#fly .flyout").count(), await said()], [2, name], "← en " + name + ":");
      }
      await page.keyboard.press("ArrowLeft"); is([await page.locator("#fly .flyout").count(), await said()], [1, "Ver"]);
    });
    await show("canciones"); await $("#main [data-key='3']").click({ button: "right" }); for (let i = 0; i < 3; i++) await page.keyboard.press("ArrowDown"); const name = await said(); await page.keyboard.press("ArrowRight"); is(await st(() => S.fly.length), 2); await page.keyboard.press("ArrowLeft"); is(await said(), name, "clic derecho, ←:"); await page.keyboard.press("ArrowRight"); await page.keyboard.press("Escape"); is([await st(() => S.fly.length), await said()], [1, name], "clic derecho, Esc:"); await page.keyboard.press("ArrowDown"); if (await said() === name) throw new Error("las flechas no siguen");
  });
  await test("W1-43: el aviso no tapa el panel abierto", async () => {
    const apart = () => st(() => { const a = document.querySelector("#snack .snack").getBoundingClientRect(), win = document.querySelector("#win").getBoundingClientRect(); return a.left >= win.left && a.right <= win.right && a.top >= win.top && [...document.querySelectorAll(".flyout,.dlg")].every(e => { const b = e.getBoundingClientRect(); return a.right <= b.left || a.left >= b.right || a.bottom <= b.top || a.top >= b.bottom; }); });
    for (const id of ["sonido-mini", "sonido"]) { await show(id); await page.locator("#fly [data-a=output][data-v=xm5]").click(); is(await apart(), true, id + ":"); await page.locator("#fly .flyfoot [data-a=mute]").click(); is(await st(() => snd("xm5").muted), true); }
    await small(async () => { for (const id of ["sonido-mini", "conectar-tidal-codigo", "conectar-plex-elegir"]) { await show(id); await st(() => { ACT.output("xm5"); done("opens_browser"); draw(); }); is(await apart(), true, id + ", ventana mínima:"); } });
  });
  await test("W1-44: la letra termina antes del botón de opciones", async () => {
    for (const size of ["normal", "large"]) for (const id of ["panel-letra", "letras"]) { await show(id); is(await st(size => { S.set.lyrsize = size; draw(); const b = document.querySelector(".lyrbar .ib").getBoundingClientRect(), g = document.createRange(); return [...document.querySelectorAll("#lyrics [data-lyric] span")].filter(e => { g.selectNodeContents(e); return [...g.getClientRects()].some(r => r.right > b.left); }).length; }, size), 0, `${id}, ${size}:`); }
  });
  await test("W1-45: lo importado, la mezcla de calidades y los corazones coinciden con la lista", async () => {
    const list = id => st(id => { const p = playlist(id); return { t: p.t, n: p.n, sum: p.mix.reduce((a, b) => a + b), mix: p.mix, songs: p.songs.length, missing: p.missing?.length || 0 }; }, id);
    const wait = async () => { await page.waitForTimeout(2300); };
    await show("playlists"); await $("#main .kind:has-text('Desde un archivo')").click(); await wait(); await page.locator("#over button:has-text('Abrir la playlist')").click(); let id = await st(() => here().id), p1 = await list(id); is([p1.t, p1.n, p1.sum, p1.missing, await $("#main h1").textContent()], ["Viaje al sur", 31, 31, 3, "Viaje al sur"]); is(await st(() => ownLists().length), 5); is(await $("#pane [aria-current]").textContent(), "Viaje al sur");
    await show("importar"); await page.locator("#url").fill("https://music.apple.com/cl/playlist/x"); await page.keyboard.press("Enter"); await wait(); await page.locator("#over button:has-text('Revisar')").click(); is([await p(), (await list(await st(() => here().id))).t], ["revisar-coincidencias", "Camino al trabajo"]); if (/Domingo/.test(await $("#main").textContent())) throw new Error("revisa otra playlist");
    await show("importar-dropbox"); await page.locator("#over button:has-text('Radio.pls')").click(); await wait(); await page.locator("#over footer button:has-text('Abrir')").click(); is((await list(await st(() => here().id))).missing, 0, "sin faltantes:");
    await show("playlists"); await st(() => { S.ctx = { songs: [["animal", 0], ["paloma", 1]] }; S.dialog = { k: "playlist-nueva", id: "songs" }; S.form = { plnew: "Nueva" }; ACT.plcreate(); draw(); }); id = await st(() => here().id); is((await list(id)).mix, [2, 0, 0], "dos 24/96:"); if (!(await $("#main .mixw").textContent()).includes("2 Hi-Res")) throw new Error("la barra no dice 2 Hi-Res");
    await st(id => { addToPlaylist(id, [["clics", 0], ["puente", 0]]); draw(); }, id); is((await list(id)).mix, [2, 1, 1]); await $("#main [data-key='0']").focus(); await page.keyboard.press("Delete"); is((await list(id)).mix, [1, 1, 1], "al quitar:"); await $("#snack button").click(); is((await list(id)).mix, [2, 1, 1], "deshacer:");
    const hearts = () => page.locator("#main [data-row] .like[aria-pressed=true]").count(), rows = () => page.locator("#main [data-row]").count(), same = async what => { is(await hearts(), await rows(), what); const l = await list("liked"); is([l.songs, l.sum], [await rows(), l.n], what); return l.n; };
    await show("me-gusta"); const n = await same("al abrir:"); await $("#main [data-key='2']").hover(); await $("#main [data-key='2'] .like").click(); is(await same("al apagar un corazón:"), n - 1); await $("#snack button").click(); is(await same("deshacer:"), n);
    await st(() => { addToPlaylist("liked", [["cobre", 3], ["animal", 1]]); draw(); }); is([await same("al arrastrar:"), await st(() => S.liked.has("cobre:3"))], [n + 1, true]);
    await show("canciones"); const key = await st(() => String(LISTS.canciones.songs.findIndex(s => s[0] === "cobre"))); await st(k => { document.querySelector(`#main [data-key='${k}'] .like`).click(); }, key); is(await st(() => playlist("liked").songs[0][0]), "cobre", "encender un corazón la agrega:"); await st(() => { addToPlaylist("bici", [["kob", 1]]); draw(); }); is(await st(() => S.liked.size), n + 1 - 72, "otra playlist no cambia los corazones:");
  });
  await test("W1-37: discos, historial completo y tipos de salida que se pliegan", async () => {
    const groups = () => page.locator("#main .dgroup").allTextContents();
    await show("album-discos"); is(await groups(), ["Disco 1", "Disco 2"]); is(await page.locator("#main [data-row] .d1 em").allTextContents(), ["1", "2", "3", "4", "5", "6", "7", "1", "2", "3", "4", "5"]); await $(`#main [data-key='8'] ${CELL}`).dblclick(); is(await st(() => [cur().t, S.queue.filter(q => !q[2]).length]), ["Corriente fría", 3], "el álbum sigue entero:"); await show("album"); is(await groups(), [], "con uno solo, sin títulos:");
    await show("historial"); is(await groups(), ["Hoy", "Ayer", "Esta semana", "Antes"]); const rows = () => page.locator("#main .tracks .dr:not(.dth)").count(); is(await rows(), 100, "de 100 en 100:"); const gone = await page.locator("#main .dr.missing").count(); if (gone < 2) throw new Error("no hay canciones que ya no están");
    await $("#main .dr.missing").first().dblclick(); is(await st(() => S.now.alb), "animal", "una que ya no está no suena:"); await $("#main [data-a=moreplays]").click(); is(await rows(), 200); while (await $("#main [data-a=moreplays]").count()) await $("#main [data-a=moreplays]").click(); is(await rows(), await st(() => HISTORY.length)); is(await $("#main .extra .num, #main .rank .num").first().textContent(), await st(() => String(monthAlbums()[0][1])));
    await $("#main .head .btn").click(); await page.locator("#over .dangerb").click(); if (!(await $("#main").textContent()).includes("Todavía no has escuchado nada")) throw new Error("borrar el historial no lo borra");
    const shown = () => page.locator("#main .orow").count(), fold = k => $(`#main [data-a=foldout][data-v=${k}]`);
    await show("salidas"); is([await page.locator("#main .fold").count(), await shown()], [5, 6]); await fold("dlna").focus(); await page.keyboard.press("Enter"); is([await shown(), await fold("dlna").getAttribute("aria-expanded"), await st(() => document.activeElement.dataset.v)], [4, "false", "dlna"]); await fold("usb").click(); if (!(await fold("usb").textContent()).includes("Suena aquí")) throw new Error("plegado no dice que ahí suena");
    await st(() => { go("inicio"); draw(); back(); draw(); }); is(await shown(), 3, "se recuerda:"); await st(() => { go("tu"); draw(); }); await $("#setq").fill("dlna"); await $("#main .ydetail .srow:has-text('Equipos DLNA')").click(); is(await fold("dlna").getAttribute("aria-expanded"), "true", "lo que se busca llega a la vista:");
  });
  await test("W1-46: los datos calzan entre sí", async () => {
    await show("descargas"); const rows = await st(() => savedAlbums().map(a => [savedSongs(a).length, megasOf(a), a.src[0]])), head = (await $("#main .head p").textContent()).replace(/\u00a0/g, " "); is(rows.some(r => r[2] === "pc"), false, "una de este PC figura descargada:"); if (!head.startsWith(`${rows.reduce((n, r) => n + r[0], 0)} canciones · ${await st(x => sayMegas(x).replace(/\u00a0/g, " "), rows.reduce((n, r) => n + r[1], 0))}`)) throw new Error("no suma: " + head);
    is(await st(() => NEW_ALBUMS().filter(c => c.y !== 2026 || c.fresh > 183 || !S.following.has(c.a)).length), 0, "novedades viejas o de quien no se sigue:");
    await show("huella-servidor"); const first = await page.locator("#over .boxed").allTextContents(); await show("huella-cambiada"); const now = await page.locator("#over .boxed").allTextContents(); is([now.length, now[0] === first[0], now[1] === first[0]], [2, true, false], "la huella que cambió:");
    await show("conectar-sftp"); await page.locator("#addr").fill("sftp://ana@mi-nas.casa:2222/musica"); await page.locator("#user").fill("ana"); await page.keyboard.press("Enter"); await page.waitForTimeout(1100); if (!(await $("#over").textContent()).includes("mi-nas.casa")) throw new Error("la huella no dice la dirección escrita"); await page.locator("#over footer .btn:last-child").click(); if (!(await $("#over .browser").textContent()).includes("mi-nas.casa")) throw new Error("la carpeta no dice la dirección escrita");
  });
  await test("W1-47: fuentes completas, y la carga tiene la forma de la vista", async () => {
    is(await st(() => { show("fuentes"); S.sources = S.sources.filter(s => s.kind !== "tidal"); draw(); return [...document.querySelectorAll("#main .kinds .kind")].map(b => b.dataset.v).sort().join() === Object.values(DIALOG_OF).sort().join(); }), true, "todos los tipos de fuente:");
    for (const id of ["artistas", "carpetas"]) for (const demo of ["ok", "loading"]) is(await st(([id, demo]) => { S.demo = demo; show(id); const n = document.querySelectorAll("#main .dsplit").length; S.demo = "ok"; return n; }, [id, demo]), 1, `${id}, ${demo}:`);
    is(await st(() => { S.demo = "loading"; go("artistas"); S.ui.view.artistas = "grid"; draw(); const n = document.querySelectorAll("#main .dsplit").length; S.demo = "ok"; draw(); return n; }), 0, "en cuadrícula:");
  });
  await test("D-352: Mi música y Streaming", async () => {
    const shown = () => st(() => [...document.querySelectorAll("#main .tile[data-id]")].map(e => e.dataset.id)), what = () => $(".dstat .what").textContent(), tab = name => $(`#main .parttabs [role=tab]:has-text('${name}')`).click(), marked = () => $("#pane [aria-current]").textContent();
    await show("albumes"); is(await st(() => sortedAlbums().every(isOwn)), true, "en Mi música, solo lo propio:"); is((await shown()).includes("train"), false, "lo que solo está en Tidal:"); is(await what(), "4.028 canciones");
    await $("#main [data-v=elegir-origen]").click(); is(await page.locator("#fly button").count(), 5, "todas las propias, sin Tidal:"); await page.keyboard.press("Escape");
    await show("carpetas"); is(await $("#main .tree:has-text('Tidal')").count(), 0, "en Carpetas:");
    await show("inicio"); is(await st(() => byAdded().some(a => !isOwn(a))), false, "Agregados recientemente:"); is((await $("#main .libc .tx").textContent()).replace(/\s+/g, " "), "4.028 en Mi música410 en Streaming", "la nube:");
    await $("#pane [data-a=go][data-v=streaming]").click(); is([await p(), await marked(), (await shown()).length, await what()], ["streaming", "Tidal", 6, "410 canciones"]); is(await $("#main .tile:has-text('También en Mi música')").count(), 4);
    await tab("Canciones"); is(await $("#main [data-row] [aria-label='También en Mi música']").count(), await st(() => sortedSongs("streaming").filter(([a]) => isOwn(album(a))).length)); await tab("Playlists"); is(await what(), "6 playlists"); await $("#main .name:has-text('Late night jazz')").click(); is([await p(), await marked()], ["playlist", "Tidal"]); is(await $("#pane :text('Late night jazz')").count(), 0, "las de la cuenta no están en Playlists:");
    await page.keyboard.press("Alt+ArrowLeft"); is(await st(() => here().id), "playlists", "al volver, la misma pestaña:"); await show("playlists"); is(await $("#main .name").allTextContents(), ["Me gusta", "Rock nacional", "Domingo", "Para salir en bici"]);
    await show("streaming"); await $("#main [role=tab]").first().focus(); await page.keyboard.press("ArrowRight"); is(await st(() => [here().id, document.activeElement.textContent]), ["artistas", "Artistas"], "las pestañas, con el teclado:"); await $("#main .alist .dir:has-text('Clara Vidal')").click(); is([await p(), await marked(), await $("#main .alist .dir").count()], ["artista", "Tidal", 6], "un artista, desde Streaming:"); if (!(await $("#main .sect h2").allTextContents()).includes("En Mi música")) throw new Error("no separa lo que está en Mi música");
    await show("albumes"); await $(SRC("tidal")).click(); is(await p(), "streaming", "Tidal, en Fuentes, lleva a Streaming:");
    await show("solo-streaming"); await st(() => { go("biblioteca"); draw(); }); is(await p(), "streaming", "si solo hay Tidal:"); await show("sin-streaming"); is(await $("#pane :text('Streaming')").count(), 0, "sin claves:"); is((await $("#pane .dh").first().textContent()).trim(), "Biblioteca");
  });
  await test("D-352: la primera carga de Tidal y el buscador por partes", async () => {
    await show("streaming-sin-cuenta"); await $("#main .empty .btn").click(); await page.locator("#over .choice").first().click(); await page.locator("#over [data-a=tidalweb]").click({ timeout: 4000 }); await page.waitForFunction(() => S.tload);
    is(await p(), "streaming", "se queda en Streaming:"); await page.locator("#stage #main .tload[role=status]").waitFor(); await page.waitForFunction(() => S.tload?.stage === 1, null, { timeout: 9000 }); await $("#main button.tload").click(); is(await $("#main .tload .lrow.past").count(), 1); await $("#main .tload [data-a=tloadopen]").click(); await page.waitForFunction(() => !S.tload, null, { timeout: 15000 }); is(await $("#main .tload").count(), 0, "al terminar:");
    await show("streaming-pausa"); await page.waitForTimeout(900); is(await st(() => S.tload.done), 246, "en pausa no avanza:");
    const chips = s => $(s + " .chips .fchip").allTextContents(), all = ["Todo", "Mi música", "Streaming", "Dropbox", "NAS", "PC", "Jellyfin"];
    await show("buscar-grupos"); is(await chips("#main"), all); is((await $("#main .sect h2").allTextContents()), ["Mi música", "Streaming", "En el catálogo de Tidal"]); await $("#main .sect [data-a=scope]").first().click(); is(await st(() => [S.search.scope, results().so.every(([a]) => isOwn(album(a)))]), ["own", true], "«Ver todo» busca en esa parte:"); is(await $("#main .sect:has-text('catálogo')").count(), 0, "sin catálogo en Mi música:");
    await show("buscador-grupos"); is(await chips(".finder"), all); is(await $(".finder .flab").allTextContents(), ["Mejor resultado", "Mi música", "Streaming", "En el catálogo de Tidal"]); await $(".finder .fchip:has-text('Streaming')").click(); is(await st(() => [S.ui.find, S.search.scope]), [true, "streaming"], "elegir dónde no lo cierra:"); await $("#q").focus(); await page.keyboard.press("ArrowDown"); is(await st(() => document.activeElement.matches(".fi")), true, "la flecha baja al primer resultado:");
    await show("buscador-grupos"); await $(".finder .fi:has-text('Semillas')").click(); is(await st(() => S.now), { alb: "clara2", i: 0 }, "suena la que se tocó:");
  });
  await test("W1-48: ningún texto de sobra", async () => {
    const dir = path.resolve(__dirname, "../codigo"), code = fs.readdirSync(dir).filter(f => f !== "textos.js").map(f => fs.readFileSync(path.join(dir, f), "utf8")).join("\n"), keys = await st(() => Object.keys(TX));
    // Una clave se usa por su nombre, o armada: un comienzo fijo, algo que el código nombra y, a veces, un final fijo: t("cr_" + v + "_note").
    const words = new Set(code.match(/[\w-]+/g)), starts = [...new Set([...code.matchAll(/["'`]([a-z0-9]+(?:_[a-z0-9]+)*_)(?=["'`$])/g)].map(m => m[1]))], ends = ["", ...new Set([...code.matchAll(/["'`}](_[a-z0-9]+)["'`]/g)].map(m => m[1]))];
    const built = k => starts.some(s => k.startsWith(s) && ends.some(e => k.endsWith(e) && k.length > s.length + e.length && (words.has(k.slice(s.length, k.length - e.length)) || (s === "c_" || s === "src_") && k.slice(s.length, k.length - e.length).split("_").every(x => words.has(x)) || s === "w_" && /^(audiophile|essential)_\w+$/.test(k.slice(2)))));
    is(keys.filter(k => !words.has(k) && !(/_[1n]$/.test(k) && words.has(k.slice(0, -2))) && !built(k)), []);
  });
  // ---- la ventana de escritorio
  await test("todos los nombres del # siguen, y no queda rastro del diseño anterior", async () => {
    const old = NAMES.filter(x => x), now = await st(() => FLAT.map(x => x[0])); is(old.filter(x => !now.includes(x)), [], "nombres que faltan:");
    is(await st(() => [document.querySelectorAll("#bar [data-tool=design]").length, typeof DESK, !!S.desk]), [0, "undefined", false]);
  });
  await test("buscador en la barra de título", async () => {
    await show("albumes"); await page.keyboard.press("Control+f"); is(await st(() => S.ui.find), true); await page.keyboard.type("faros"); if (!(await $(".finder").textContent()).includes("Mapa de niebla")) throw new Error("no muestra resultados");
    await page.keyboard.press("ArrowDown"); await page.keyboard.press("ArrowDown"); await page.keyboard.press("Enter"); is(await p(), "album"); is(await st(() => S.ui.find), false);
    await page.keyboard.press("Control+f"); await page.keyboard.press("Escape"); is(await st(() => S.ui.find), false); await page.keyboard.press("Control+f"); is(await st(() => S.ui.find), true, "se abre otra vez:"); await page.keyboard.press("Enter"); is(await p(), "buscar");
    await show("inicio"); await $("#q").click(); is(await $(".finder .fi").count(), 4, "recientes:"); await page.keyboard.type("bocanada"); await page.keyboard.press("Enter"); is(await p(), "buscar"); is(await st(() => S.search.recent[0]), "bocanada");
    await show("inicio"); await $("#q").click(); await page.mouse.click(500, 400); is(await st(() => S.ui.find), false, "clic afuera:");
  });
  await test("columnas", async () => {
    await st(() => { TOOL.size = "llenar"; }); await show("panel-cerrado"); const heads = () => page.locator("#main .dth [data-colkey]").evaluateAll(x => x.map(e => e.dataset.colkey)); is(await heads(), ["title", "artist", "album", "quality", "time"]);
    const grip = await $("#main .colsize[data-col=album]").boundingBox(), wide = () => st(() => document.querySelector("#main .dth [data-colkey=album]").closest(".dc").offsetWidth), a = await wide();
    await page.mouse.move(grip.x + 5, grip.y + 8); await page.mouse.down(); await page.mouse.move(grip.x - 45, grip.y + 8, { steps: 5 }); await page.mouse.up(); if (Math.abs(await wide() - a - 50) > 2) throw new Error("no cambió el ancho: " + a + " → " + await wide());
    await $("#main [data-colkey=album]").focus(); await page.keyboard.press("Shift+ArrowLeft"); if (Math.abs(await wide() - a - 38) > 2) throw new Error("con el teclado no cambió");
    await $("#main .dth").click({ button: "right", position: { x: 80, y: 10 } }); await page.locator("#fly .check:has-text('Calidad')").click(); await page.locator("#fly .check:has-text('Año')").click(); await page.keyboard.press("Escape"); is(await heads(), ["title", "artist", "album", "year", "time"]);
    await $("#main [data-colkey=year]").click(); is(await st(() => { const y = LISTS.canciones.songs.map(s => album(s[0]).y); return y.every((v, i) => !i || y[i - 1] <= v); }), true, "ordenar por año:");
  });
  await test("menús, panel y vistas", async () => {
    await show("inicio"); await page.keyboard.press("F10"); is(await st(() => S.fly[0].k), "menu-archivo"); await page.keyboard.press("ArrowRight"); is(await st(() => S.fly[0].k), "menu-reproduccion"); const ver = await $("#title [data-v=menu-ver]").boundingBox(); await page.mouse.move(ver.x + 10, ver.y + 10); is(await st(() => S.fly[0].k), "menu-ver", "al pasar el mouse:");
    await page.locator("#fly button:has-text('Filas compactas')").click(); is(await st(() => [S.ui.dense, S.fly.length]), [false, 0]); await page.keyboard.press("Control+j"); is(await $("#dock .dside").count(), 0); await page.keyboard.press("Control+j"); await $("#dock [role=tab]:has-text('Ruta')").click(); is(await $("#dock .steps li").count(), 6);
    await $("#mini .route").click(); is(await st(() => S.ui.tab), "ruta"); await page.keyboard.press("Control+b"); is(await st(() => document.querySelector("#pane").offsetWidth), 52); await page.keyboard.press("Control+2"); await $("#main [data-a=view][data-v=list]").click(); is(await $("#main .k-albs .dr").count(), await st(() => sortedAlbums().length));
    await page.keyboard.press("Control+3"); await $("#main .alist .dir").nth(3).click(); is(await $("#main .alist [aria-current]").count(), 1); await page.keyboard.press("l"); is(await p(), "artista");
    await page.keyboard.press("Control+p"); is(await $("#mini .pp").isEnabled(), true); await $("#mini .pp").click(); is(await st(() => [S.playing, S.player]), [false, "reproduciendo"], "el reproductor de abajo sigue activo:");
  });
  await test("«Tú» y Buscar ya no son destinos: todo lleva al lugar nuevo", async () => {
    await show("inicio"); const pane = await $("#pane").textContent(); if (/Tú|Buscar/.test(pane)) throw new Error("siguen en el menú lateral");
    is(await st(() => Object.entries(TX).filter(([, [es, en]]) => /(^|\W)Tú( ›|$)/.test(es) || /\bYou ›/.test(en)).map(x => x[0])), [], "textos que los nombran:");
    await page.keyboard.press("Control+,"); is(await p(), "tu"); is(await $("#main .head h1").textContent(), "General"); await $("#main .profile").click(); is(await st(() => S.dialog.k), "perfil"); await page.keyboard.press("Escape");
    for (const [word, id] of [["historial", "historial"], ["avión", "descargas"], ["github", "ajustes-acerca"]]) { await show("tu"); await $("#setq").fill(word); await $("#main .ydetail .srow").first().click(); const to = await p(); if (word !== "historial") is(to, id, word + ":"); is(await st(() => S.setq), "", "el buscador se vacía:"); }
    is(await st(() => { show("tu"); return [panelOpen(), (go("albumes"), draw(), panelOpen())]; }), [false, true], "en Ajustes el panel Sonando da su lugar:"); await show("tu"); await $("#mini [aria-label='Mostrar el panel Sonando']").click(); is(await $("#dock .dside").count(), 1, "si se pide, se abre:");
  });
  await test("cuadrícula o lista: la vista elegida se conserva", async () => {
    for (const id of ["playlists", "agregados", "redescubrir", "descargas"]) for (const v of ["grid", "list"]) { await show(id); await $(`#main [data-a=view][data-v=${v}]`).click(); is(await st(() => [document.querySelectorAll("#main .tiles").length > 0, !!document.querySelector("#main .dt [data-tile]")]), [v === "grid", v === "list"], `${id}, ${v}:`); await st(() => { go("inicio"); draw(); back(); draw(); }); is(await $(`#main [data-a=view][data-v=${v}]`).getAttribute("aria-checked"), "true", id + ", al volver:"); }
    await show("playlists"); await $("#main .dr[data-id=bici] .name").focus(); await page.keyboard.press("ArrowUp"); await page.keyboard.press("Enter"); is(await st(() => [here().p, here().id]), ["playlist", "dom"], "con el teclado:");
  });
  await test("buscar una letra: se elige y se ve antes de usarla", async () => {
    await show("letra-buscar"); await $("#player .cands .dr").nth(2).click(); is(await $("#player .cands [aria-checked=true]").count(), 1); await $("#player .cand .btn").click(); is(await st(() => [S.player, S.lyr.state]), ["letras", "plain"]);
    await show("letra-editar"); await $("#player [aria-label=Volver]").click(); is(await st(() => S.player), "letras");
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
