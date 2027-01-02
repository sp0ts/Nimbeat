// La barra de afuera (no es parte de la app), el índice de pantallas con su nombre en el #, el tamaño de la ventana y el arranque.

const MIN = [820, 580];
const SIZES = { min: MIN, normal: [1180, 780], grande: [1600, 900], llenar: null };
const TOOL = { profile: "audiophile", size: "normal", index: false, find: "" };
const FIRST = JSON.stringify({ ...S, liked: [...S.liked], forgotten: [], downloaded: [...S.downloaded], following: [...S.following], kept: [], fmt: [...S.fmt], sel: null, playlists: PLAYLISTS });
/** Deja la app como recién abierta, sin tocar lo elegido en la barra. */
function reset() {
  const { lang, theme, demo, acrylic } = S, { profile } = TOOL, f = JSON.parse(FIRST);
  for (const k of Object.keys(S)) if (!(k in f)) delete S[k];
  Object.assign(S, f, { lang, theme, profile, demo, acrylic, wz: { scan: {} } });
  ["liked", "forgotten", "downloaded", "following", "kept", "fmt"].forEach(k => { S[k] = new Set(f[k]); });
  S.set.rg = profile === "essential" ? "album" : "off";
  clearSelection();
  for (const kept of [scrolls, spots]) Object.keys(kept).forEach(k => delete kept[k]);
  comeBack = null;
  shownLine = -2;
}

const at = (p, params) => () => go(p, params);
const over = (base, k, params = {}) => () => { base(); S.dialog = { k, ...params }; };
/** Abre un menú o panel de una pantalla ya dibujada, tocando el elemento que lo abre. */
const touch = (base, selector) => () => { base(); S.after = () => { const el = $(selector); if (el) { run(el); } }; };
const rightClick = (base, selector) => () => { base(); S.after = () => { const el = $(selector); if (!el) return; const b = el.getBoundingClientRect(); rowMenu(el, null, { x: b.left + Math.min(260, b.width / 2) * scale(), y: b.top + b.height / 2 }); draw(); }; };
const playing = k => () => { go("inicio"); S.player = k; };
const song = (a, i) => () => { go("album", { id: a }); S.ctx = { songs: [[a, i]] }; };
const wz = (step, more = {}) => () => { S.setup = { step, again: false, ...more }; if (S.setup.again) return; firstRun(); S.sources = SOURCES.slice(0, step > 2 ? 3 : step === 2 ? 2 : 0).map(s => ({ ...s, organize: "tags", cover: "folder", user: "ana" })); };
const conn = (k, form = {}, params = {}) => () => { go("fuentes"); S.dialog = { k, ...params }; S.form = form; };
const withSource = kind => () => { const m = MORE_SOURCES[kind], [c, cd] = SPARE_COLORS[0], [x, y, r] = SPARE_SPOTS[0]; S.sources = [...S.sources, { id: kind, kind, ...m, c, cd, x, y, r, organize: "tags", cover: "folder", user: "ana" }]; go("fuente", { id: kind }); };

/** La primera carga de Tidal, detenida en una etapa. */
const loading = (stage, done, paused = false) => () => { S.tload = { stage, done, paused }; go("streaming", { id: "albumes" }); };
/** Sin una fuente de ese tipo y, si es Tidal, sin las playlists de la cuenta. */
const without = kind => { S.sources = S.sources.filter(s => s.kind !== kind); if (kind === "tidal") S.playlists = S.playlists.filter(p => !p.account); };
const noKeys = () => { S.nokeys = true; without("tidal"); };

const menu = k => () => { go("inicio"); S.after = () => { const b = $(`#title [data-v="menu-${k}"]`); if (b) { run(b); return; } S.after = () => run($(`#fly [data-v="menu-${k}"]`)); run($('#title [data-v="menu-todo"]')); }; };
const side = tab => () => { go("albumes"); Object.assign(S.ui, { tab, panel: true }); };

/** Todas las pantallas: grupo, nombre en el # y cómo se llega. `states`: los estados que cambian lo que se ve. */
const ALL = ["empty", "loading", "error"];
const SCREENS = [
  ["g_home", ["inicio", at("inicio"), ALL], ["inicio-sin-cola", () => { go("inicio"); S.now = null; }], ["inicio-terminar", () => { go("inicio"); S.unfinished = 1; }], ["agregados", at("agregados"), ALL], ["redescubrir", at("redescubrir"), ALL], ["historial", at("historial"), ALL], ["historial-antes", () => { go("historial"); S.after = () => $("#main .morerows").scrollIntoView({ block: "end" }); }]],
  ["g_library", ["albumes", at("albumes"), ALL], ["artistas", at("artistas"), ALL], ["canciones", at("canciones"), ALL], ["playlists", at("playlists"), ["loading"]], ["carpetas", at("carpetas"), ["loading", "error"]], ["filtrar", touch(at("albumes"), '[data-v="filtrar"]')], ["ordenar", touch(at("albumes"), '[data-v="ordenar"]')], ["ordenar-canciones", touch(at("canciones"), '[data-v="ordenar"]')], ["filtro-activo", () => { go("albumes"); S.lib.q = "hires"; }], ["nada-coincide", () => { go("albumes"); S.lib.q = "dsd"; S.lib.src = "jellyfin"; }],
    ["seleccion", () => { go("canciones"); S.sel = { scope: "canciones", ids: new Set(["1", "2", "3", "5"]), anchor: "1" }; }], ["seleccion-albumes", () => { go("albumes"); S.sel = { scope: "albumes", ids: new Set(["clics", "clara", "ram"]), anchor: "ram" }; }]],
  ["g_detail", ["album", at("album", { id: "animal" }), ["loading", "error"]], ["album-discos", at("album", { id: "atlas" })], ["artista", at("artista", { id: "Los Faros" }), ["loading"]], ["carpeta", at("carpetas", { src: "nas", path: ["Soda Stereo", "Canción Animal"] })], ["menu-cancion", rightClick(at("canciones"), '#main [data-key="4"]')], ["agregar-a-playlist", () => { rightClick(at("canciones"), '#main [data-key="4"]')(); const first = S.after; S.after = () => { first(); run($('[data-v="a-playlist"]')); }; }], ["menu-album", rightClick(at("albumes"), "#main [data-tile]")], ["mas-opciones", touch(at("album", { id: "ram" }), '#main [data-v="modos"]')],
    ["informacion", over(song("animal", 1), "informacion"), ["error"]], ["elegir-copia", over(song("animal", 1), "elegir-copia"), ["error"]], ["copias-album", over(at("album", { id: "animal" }), "copias-album", { id: "animal" }), ["error"]], ["descargar", over(() => { go("album", { id: "ram" }); S.ctx = { songs: album("ram").tr.map((_, i) => ["ram", i]) }; }, "descargar")], ["imagen-artista", over(at("artista", { id: "Los Faros" }), "imagen-artista", { id: "Los Faros" })]],
  ["g_playlists", ["me-gusta", at("me-gusta", { id: "liked" }), ALL], ["playlist", at("playlist", { id: "rock" }), ["loading", "error"]], ["playlist-lectura", at("playlist", { id: "jazz" })], ["playlist-parcial", at("playlist", { id: "dom" })], ["playlist-vacia", () => { S.playlists = [...S.playlists, { id: "nueva", t: "Verano", mix: [0, 0, 0], n: 0, covers: [], songs: [] }]; go("playlist", { id: "nueva" }); }], ["playlist-editar", at("playlist-editar", { id: "rock" })], ["playlist-nueva", over(at("playlists"), "playlist-nueva")], ["agregar-canciones", over(at("playlist", { id: "rock" }), "agregar-canciones", { id: "rock" })], ["revisar-coincidencias", at("revisar-coincidencias", { id: "dom" })], ["vincular", over(at("revisar-coincidencias", { id: "dom" }), "vincular", { id: "dom", n: 2 })],
    ["importar", over(at("playlists"), "importar")], ["importar-enlace", () => { go("playlists"); S.dialog = { k: "importar" }; S.form = { url: "https://open.spotify.com/playlist/37i9dQ" }; }], ["importar-mal-enlace", () => { go("playlists"); S.dialog = { k: "importar" }; S.form = { url: "https://ejemplo.cl/lista" }; }], ["importar-dropbox", over(at("playlists"), "importar-dropbox"), ["error"]], ["importando", () => { go("playlists"); S.dialog = { k: "importando", id: "Spotify" }; S.form = { step: 60 }; }], ["importada", () => { go("playlists"); S.dialog = { k: "importando", id: "Spotify" }; S.form = { step: 100, made: importList("Spotify") }; }], ["actualizar-enlace", at("actualizar-enlace", { id: "dom" }), ["loading", "error"]], ["regla-copias", over(at("playlist", { id: "rock" }), "regla-copias", { id: "rock" })], ["fijar-copia", over(() => { go("playlist", { id: "rock" }); S.ctx = { songs: [["artaud", 1]] }; }, "fijar-copia", { id: "rock" }), ["error"]], ["borrar-playlist", over(at("playlist", { id: "rock" }), "borrar-playlist", { id: "rock" })]],
  ["g_tidal", ["streaming", at("streaming", { id: "albumes" }), ALL], ["streaming-artistas", at("streaming", { id: "artistas" }), ["loading"]], ["streaming-canciones", at("streaming", { id: "canciones" }), ["loading"]], ["streaming-playlists", at("streaming", { id: "playlists" })], ["streaming-vacio", () => { S.sources = S.sources.map(s => s.kind === "tidal" ? { ...s, n: 0 } : s); S.playlists = S.playlists.filter(p => !p.account); go("streaming"); }], ["streaming-cargando", loading(0, 164)], ["streaming-cargando-playlists", loading(1, 3)], ["streaming-cargando-etapas", () => { loading(2, 12)(); S.ui.tload = true; }], ["streaming-pausa", loading(0, 246, true)], ["streaming-sin-cuenta", () => { without("tidal"); go("streaming"); }], ["solo-streaming", () => { S.sources = S.sources.filter(s => s.kind === "tidal"); go("albumes"); }], ["sin-streaming", () => { noKeys(); go("albumes"); }],
    ["catalogo", at("catalogo"), ["loading", "error"]], ["tidal-album", at("tidal-album", { id: "c3" }), ["loading", "error"]], ["tidal-artista", at("tidal-artista", { id: "Gustavo Cerati" }), ["loading", "error"]], ["tidal-mix", at("tidal-mix", { id: "m1" }), ["loading", "error"]], ["calidad-tidal", over(at("tidal-album", { id: "c3" }), "calidad-tidal")]],
  ["g_search", ["buscar", at("buscar"), ["empty"]], ["buscar-resultados", () => { S.search.q = "los faros"; go("buscar"); }, ["loading", "error"]], ["buscar-tidal", () => { S.search.q = "cerati"; go("buscar"); }], ["buscar-grupos", () => { S.search.q = "clara"; go("buscar"); }], ["buscar-streaming", () => { S.search.q = "clara"; S.search.scope = "streaming"; go("buscar"); }], ["buscar-sin-resultados", () => { S.search.q = "xilófono"; S.search.scope = "nas"; go("buscar"); }], ["buscar-todo", () => { S.search.q = "los faros"; go("buscar"); go("buscar-todo", { id: "songs" }); }]],
  ["g_playing", ["reproduciendo", playing("reproduciendo"), ["loading", "error"]], ["cola", playing("cola")], ["menu-cola", touch(playing("cola"), '#player [data-v="menu-cola"]')], ["calidad-cola", over(playing("cola"), "calidad-cola")], ["cola-lateral", () => { go("albumes"); S.ui.panel = true; }], ["letras", playing("letras"), ["loading", "error"]], ["letras-sin-tiempos", () => { playing("letras")(); S.lyr.state = "plain"; }], ["letras-no-hay", () => { playing("letras")(); S.lyr.state = "none"; }], ["letra-opciones", touch(playing("letras"), '[data-v="letra-opciones"]')], ["letra-desfase", over(playing("letras"), "letra-desfase")], ["letra-buscar", playing("letra-buscar"), ["loading", "error"]], ["letra-editar", playing("letra-editar")], ["letra-sincronizar", () => { playing("letra-sincronizar")(); S.lyr.marks = [8, 15, 23, 31, 44]; S.pos = 48; }],
    ["ruta", playing("ruta"), ["error"]], ["ruta-procesada", () => { playing("ruta")(); Object.assign(S.sound.q11, { vol: 72 }); S.sound.q11.eq.on = true; }], ["ruta-compartida", () => { playing("ruta")(); S.out = "spk"; }], ["ruta-bluetooth", () => { playing("ruta")(); S.out = "xm5"; }], ["ruta-dsd", () => { playing("ruta")(); S.now = { alb: "kob", i: 0 }; S.from = { k: "album", id: "kob" }; S.pos = 90; }], ["mqa", () => { playing("ruta")(); S.now = { alb: "faros", i: 2 }; S.from = { k: "album", id: "faros" }; S.pos = 60; }], ["sonido", touch(playing("reproduciendo"), '#mini [data-v="sonido"]'), ["error"]], ["sonido-mini", touch(at("inicio"), '#mini [data-v="sonido"]')], ["nada-sonando", () => { S.now = null; playing("nada-sonando")(); }, ["empty"]]],
  ["g_sound", ["salidas", at("salidas"), ["loading", "error"]], ["salidas-plegadas", () => { S.ui.folded = ["usb", "bt", "jack"]; go("salidas"); }], ["dac", at("salida", { id: "q11" })], ["salida-bluetooth", () => { S.out = "xm5"; go("salida", { id: "xm5" }); }], ["salida-altavoces", () => { S.out = "spk"; go("salida", { id: "spk" }); }], ["salida-dlna", () => { S.out = "sala"; go("salida", { id: "sala" }); }], ["salida-guardada", at("salida", { id: "dc03" })], ["ayuda-dac", over(at("salida", { id: "q11" }), "ayuda-dac")], ["nombre-salida", over(at("salida", { id: "q11" }), "nombre-salida", { id: "q11" })], ["olvidar-salida", over(at("salida", { id: "dc03" }), "olvidar-salida", { id: "dc03" })], ["ecualizador", () => { S.sound.q11.eq.on = true; go("ecualizador"); }], ["ecualizador-parametrico", () => { Object.assign(S.sound.q11.eq, { on: true, kind: "para", preset: "Sennheiser HD 650 (AutoEQ)" }); go("ecualizador"); }], ["ecualizador-satura", () => { Object.assign(S.sound.q11.eq, { on: true, pre: 0 }); go("ecualizador"); }], ["guardar-preset", over(at("ecualizador"), "guardar-preset")], ["autoeq", at("autoeq"), ["loading", "error"]]],
  ["g_you", ["tu", at("tu"), ALL], ["perfil", over(at("tu"), "perfil")], ["buscar-ajustes", () => { S.setq = "dac"; go("tu"); }], ["ajustes-reproduccion", at("ajustes-reproduccion")], ["elegir-opcion", touch(at("ajustes-reproduccion"), "#main .pick")], ["ajustes-biblioteca", at("ajustes-biblioteca")], ["imagenes-artistas", over(at("ajustes-biblioteca"), "imagenes-artistas")], ["clave-fanart", over(at("ajustes-biblioteca"), "clave-fanart")], ["borrar-historial", over(at("ajustes-biblioteca"), "borrar-historial")], ["ajustes-almacenamiento", at("ajustes-almacenamiento")], ["descargas", at("descargas"), ALL], ["convertir", over(at("descargas"), "convertir")], ["ajustes-letras", at("ajustes-letras")], ["letras-guardadas", over(at("ajustes-letras"), "letras-guardadas")], ["ajustes-apariencia", at("ajustes-apariencia")], ["ajustes-avanzado", at("ajustes-avanzado")], ["avanzado-esencial", () => { S.profile = "essential"; go("ajustes-avanzado"); }], ["diagnostico", at("diagnostico")], ["ajustes-acerca", at("ajustes-acerca")], ["version-nueva", over(at("ajustes-acerca"), "version-nueva")], ["licencias", at("licencias")]],
  ["g_sources", ["fuentes", at("fuentes"), ALL], ["agregar-fuente", over(at("fuentes"), "agregar-fuente")], ["tidal-sin-claves", () => { noKeys(); go("fuentes"); S.dialog = { k: "agregar-fuente" }; }], ["elegir-servidor", conn("elegir-servidor")], ["fuente-pc", at("fuente", { id: "pc" })], ["fuente-dropbox", at("fuente", { id: "dropbox" }), ["error"]], ["fuente-navidrome", withSource("subsonic")], ["fuente-jellyfin", at("fuente", { id: "jellyfin" })], ["fuente-plex", withSource("plex")], ["fuente-smb", at("fuente", { id: "nas" }), ["loading", "error"]], ["fuente-sftp", withSource("sftp")], ["fuente-ftp", withSource("ftp")], ["fuente-webdav", withSource("webdav")], ["fuente-tidal", at("fuente", { id: "tidal" }), ["error"]], ["tidal-no-sincronizado", over(at("fuente", { id: "tidal" }), "tidal-no-sincronizado")],
    ["conectar-carpeta", conn("conectar-carpeta")], ["conectar-dropbox", conn("conectar-dropbox")], ["conectar-dropbox-espera", conn("conectar-dropbox", { wait: 1 })], ["conectar-navidrome", conn("conectar-navidrome")], ["conectar-jellyfin", conn("conectar-jellyfin")], ["conectar-plex", conn("conectar-plex")], ["conectar-plex-elegir", conn("conectar-plex", { wait: 1 })], ["conectar-smb", conn("conectar-smb")], ["conectar-sftp", conn("conectar-sftp")], ["huella-servidor", conn("huella-servidor")], ["huella-cambiada", conn("huella-servidor", {}, { changed: true })], ["conectar-ftp", conn("conectar-ftp")], ["conectar-webdav", conn("conectar-webdav")], ["elegir-carpeta", conn("elegir-carpeta", {}, { kind: "smb" })], ["conectar-tidal", conn("conectar-tidal")], ["conectar-tidal-web", conn("conectar-tidal-web"), ["loading", "error"]], ["conectar-tidal-sin-webview", conn("conectar-tidal-web", { missing: true })], ["conectar-tidal-codigo", conn("conectar-tidal-codigo")],
    ["conectar-error-clave", () => conn("conectar-navidrome", { addr: "http://navidrome.casa:4533", user: "ana", pass: "1234", bad: "pass", why: t("err_login"), error: t("err_login") })()], ["conectar-error-servidor", () => conn("conectar-smb", { addr: "\\\\192.168.1.99\\Musica", user: "ana", pass: "x", error: t("err_no_answer") })()], ["conectar-falta-dato", () => conn("conectar-sftp", { bad: "addr", why: t("needs_address") })()], ["conectar-sin-cifrar", conn("conectar-jellyfin", { addr: "http://musica.ejemplo.cl:8096" })],
    ["que-entra", over(at("fuente", { id: "tidal" }), "que-entra")], ["dos-direcciones", over(at("fuente", { id: "tidal" }), "dos-direcciones")], ["cuenta-tidal", over(at("fuente", { id: "tidal" }), "cuenta-tidal")], ["nombre-fuente", over(at("fuente", { id: "nas" }), "nombre-fuente", { id: "nas" })], ["ubicacion", over(at("fuente", { id: "nas" }), "ubicacion", { id: "nas" })], ["quitar-fuente", over(at("fuente", { id: "nas" }), "quitar-fuente", { id: "nas" })]],
  ["g_window", ["buscador", () => { go("inicio"); S.search.q = "los faros"; S.after = openFind; }, ["loading", "empty"]], ["buscador-grupos", () => { go("inicio"); S.search.q = "clara"; S.after = openFind; }], ["buscador-recientes", () => { go("inicio"); S.after = openFind; }], ...MENUS.map(k => ["menu-" + k, menu(k)]), ["columnas", touch(at("canciones"), '#main [data-v="columnas"]')], ["canciones-comoda", () => { go("canciones"); S.ui.dense = false; }], ["albumes-lista", () => { go("albumes"); S.ui.view.albumes = "list"; }], ["artistas-cuadricula", () => { go("artistas"); S.ui.view.artistas = "grid"; }], ["panel-letra", side("letra")], ["panel-ruta", side("ruta")], ["panel-cerrado", () => { go("canciones"); S.ui.panel = false; }]],
  ["g_setup", ["asistente-bienvenida", wz(0)], ["asistente-perfil", wz(1)], ["asistente-fuentes", wz(2), ["error"]], ["asistente-sonido", wz(3)], ["asistente-sonido-bluetooth", () => { S.out = "xm5"; wz(3)(); }], ["asistente-apariencia", wz(4)], ["asistente-resumen", wz(5)], ["asistente-retomar", wz(3, { stopped: true })], ["asistente-saltar", () => { wz(2)(); S.dialog = { k: "asistente-saltar" }; }], ["asistente-repetir", wz(1, { again: true })]],
  ["g_windows", ["bandeja", () => { S.shell = "bandeja"; }, ["empty"]], ["miniatura", () => { S.shell = "miniatura"; }], ["panel-multimedia", () => { S.shell = "panel-multimedia"; }], ["cerrada", () => ACT.quit()], ["abrir-con", () => { S.shell = "abrir-con"; }], ["abrir-archivo", () => { go("inicio"); outside(["Ensayo del domingo.flac"]); }], ["soltar-archivos", () => { go("albumes"); S.dropping = true; }], ["ajustes-windows", at("ajustes-windows")], ["archivos-asociados", over(at("ajustes-windows"), "archivos-asociados")], ["atajos", over(at("ajustes-windows"), "atajos")]],
];
const FLAT = SCREENS.flatMap(([, ...list]) => list);

function open(id) {
  const s = FLAT.find(x => x[0] === id) || FLAT[0];
  reset();
  S.hist = [{ p: "inicio" }]; S.at = 0;   // «reset» ya borró lo que recordaba cada lugar
  shownDialog = "";
  for (const part of ["#main", "#player", "#over", "#fly", "#setup"]) { $(part).innerHTML = ""; painted[part] = ""; }   // cada pantalla empieza arriba
  s[1]();
  TOOL.now = s[0];
  draw();
}
/** Después de dibujar: abre lo que la pantalla dejó pendiente y pone su nombre en la dirección. */
function afterDraw() {
  if (S.after) { const f = S.after; S.after = null; f(); return; }
  const id = whereAmI();
  if (id !== TOOL.now) TOOL.now = id;
  try { if (location.hash.slice(1) !== TOOL.now) history.replaceState(null, "", "#" + TOOL.now); } catch { }
  drawBar();
}
/** El nombre de lo que se ve ahora. Si no es una pantalla del índice, la más parecida. */
function whereAmI() {
  const known = k => FLAT.some(x => x[0] === k) && k, now = FLAT.find(x => x[0] === TOOL.now), e = here();
  const base = S.shell || S.dropping && "soltar-archivos" || S.fly.length && known(S.fly.at(-1).k === "a-playlist" ? "agregar-a-playlist" : S.fly.at(-1).k) || S.dialog && known(S.dialog.k) || S.setup && ["asistente-bienvenida", "asistente-perfil", "asistente-fuentes", "asistente-sonido", "asistente-apariencia", "asistente-resumen"][S.setup.step]
    || S.player && (S.outside && S.player === "reproduciendo" ? "abrir-archivo" : S.player) || (e.p === "salida" ? { q11: "dac", xm5: "salida-bluetooth", dc03: "salida-guardada", sala: "salida-dlna", cocina: "salida-dlna" }[e.id] || "salida-altavoces" : e.p === "fuente" ? "fuente-" + ({ subsonic: "navidrome" }[src(e.id)?.kind] || src(e.id)?.kind) : e.p === "carpetas" && e.path.length ? "carpeta" : e.p === "playlist" ? { jazz: "playlist-lectura", dom: "playlist-parcial" }[e.id] || "playlist" : e.p === "buscar" && S.search.q ? "buscar-resultados" : e.p === "streaming" ? tidalSource() ? e.id === "albumes" ? e.p : "streaming-" + e.id : "streaming-sin-cuenta" : e.p);
  // Una variante del índice (por ejemplo «ruta-dsd») se conserva mientras no se salga de su pantalla.
  const family = now && TOOL.family === base ? now[0] : base;
  if (TOOL.opening) { TOOL.opening = false; TOOL.family = base; return TOOL.now; }
  TOOL.family = base;
  return known(family) || known(base) || "inicio";
}

// ---------------------------------------------------------------- la barra de la maqueta

const tool = (k, label, items, value) => `<div class="ts" role="group" aria-label="${esc(label)}"><span>${label}</span>${items.map(([v, text]) => `<button data-tool="${k}" data-v="${v}" aria-pressed="${v === value}">${text}</button>`).join("")}</div>`;
let paintedBar = "";
function drawBar() {
  const n = FLAT.findIndex(x => x[0] === TOOL.now), q = plain(TOOL.find);
  const html = `<strong>${t("m_title")}</strong><button class="tb" data-tool="index" aria-expanded="${TOOL.index}">${ic("group", 15)}<span>${t("p_" + TOOL.now)}</span>${ic("down", 13)}</button><button class="tb icon" data-tool="step" data-v="-1" aria-label="${esc(t("m_prev"))}">${ic("back", 15)}</button><button class="tb icon" data-tool="step" data-v="1" aria-label="${esc(t("m_next"))}">${ic("chev", 15)}</button><span class="num">${n + 1} / ${FLAT.length}</span>
${tool("size", t("m_size"), [["min", t("m_min")], ["normal", "1180"], ["grande", "1600"], ["llenar", t("m_fill")]], TOOL.size)}${tool("theme", t("theme"), ["system", "light", "dark"].map(k => [k, t("c_theme_" + k)]), S.theme)}${tool("lang", t("language"), [["es", "ES"], ["en", "EN"]], S.lang)}${tool("demo", t("m_state"), [["ok", t("m_ok")], ["empty", t("m_empty")], ["loading", t("m_loading")], ["error", t("m_error")]], S.demo)}${tool("profile", t("m_profile"), ["audiophile", "essential"].map(k => [k, t("m_" + k)]), S.profile)}<div class="ts"><button data-tool="acrylic" data-v="${S.acrylic ? "" : 1}" aria-pressed="${S.acrylic}">${t("m_glass")}</button></div><button class="tb icon alone" data-tool="reset" aria-label="${esc(t("m_reset"))}" title="${esc(t("m_reset"))}">${ic("refresh", 15)}</button>`;
  const index = TOOL.index ? `<div class="mindex" role="dialog" aria-label="${esc(t("m_index"))}"><input type="text" id="mfind" value="${esc(TOOL.find)}" placeholder="${esc(t("m_find"))}" aria-label="${esc(t("m_find"))}"><div class="mcols">${SCREENS.map(([g, ...list]) => { const hits = list.filter(([id]) => !q || plain(t("p_" + id) + " " + id).includes(q)); return hits.length ? `<section><h2>${t(g)}</h2>${hits.map(([id]) => `<a href="#${id}" data-tool="open" data-v="${id}"${id === TOOL.now ? ` aria-current="page"` : ""}>${t("p_" + id)}<code>#${id}</code></a>`).join("")}</section>` : ""; }).join("")}</div></div>` : "";
  if (html + index === paintedBar) return;
  paintedBar = html + index;
  const caret = document.activeElement?.id === "mfind" ? document.activeElement.selectionStart : null, box = document.querySelector(".mcols"), top = box ? box.scrollTop : 0;
  $("#bar").innerHTML = html;
  $("#mindex").innerHTML = index;
  fit();   // el alto de la barra depende de lo que dice
  const cols = document.querySelector(".mcols"); if (cols) cols.scrollTop = top;
  if (caret !== null && $("#mfind")) { $("#mfind").focus(); $("#mfind").setSelectionRange(caret, caret); }
}
const syncTools = () => { paintedBar = ""; };

const TOOLS = {
  size: v => { TOOL.size = v; fit(); }, theme: v => { S.theme = v; }, lang: v => { S.lang = v; }, demo: v => { S.demo = v; S.form = {}; if (S.now === null && v !== "empty" && S.player !== "nada-sonando" && TOOL.now !== "inicio-sin-cola") S.now = { alb: "animal", i: 1 }; }, profile: v => { S.profile = TOOL.profile = v; S.set.rg = v === "essential" ? "album" : "off"; }, acrylic: v => { S.acrylic = !!v; },
  reset: () => { TOOL.opening = true; open(TOOL.now); }, index: () => { TOOL.index = !TOOL.index; TOOL.find = ""; setTimeout(() => $("#mfind")?.focus()); }, step: v => { const n = FLAT.findIndex(x => x[0] === TOOL.now); show(FLAT[(n + +v + FLAT.length) % FLAT.length][0]); }, open: v => { TOOL.index = false; show(v); },
};
function show(id) { TOOL.now = id; TOOL.opening = true; open(id); }
const toggleMax = () => { TOOL.size = TOOL.size === "llenar" ? "normal" : "llenar"; fit(); };

/** Da a la ventana su tamaño y, si no cabe, la achica a escala. */
function fit() {
  document.body.style.setProperty("--bar", $("#bar").offsetHeight + "px");
  const stage = $("#stage"), box = [stage.clientWidth - 24, stage.clientHeight - 24], [w, h] = SIZES[TOOL.size] || [Math.max(MIN[0], box[0]), Math.max(MIN[1], box[1])], z = Math.min(1, box[0] / w, box[1] / h), frame = $("#frame");
  Object.assign(frame.style, { width: w + "px", height: h + "px", transform: `translate(${Math.max(0, (box[0] - w * z) / 2) + 12}px,${Math.max(0, (box[1] - h * z) / 2) + 12}px) scale(${z})` });
}

function boot() {
  document.body.insertAdjacentHTML("afterbegin", coverSprite());
  let saved = {};
  try { saved = JSON.parse(localStorage.getItem("nimbeat-maqueta") || "{}"); } catch { }
  const wanted = new URLSearchParams(location.search);
  for (const k of ["lang", "theme", "profile", "demo", "size", "acrylic", "frozen"]) {   // «frozen» detiene el reloj y quita esta barra: es para las capturas
    const v = wanted.get(k) ?? saved[k];
    if (v === undefined || v === null) continue;
    if (k === "size") TOOL.size = v in SIZES ? v : TOOL.size; else if (k === "acrylic") S.acrylic = v !== "0" && v !== false; else if (k === "frozen") { TOOL.frozen = true; document.body.classList.add("bare"); } else S[k] = v;
    if (k === "profile") TOOL.profile = v;
  }
  if (!wanted.get("theme") && !saved.theme) S.theme = matchMedia("(prefers-color-scheme: light)").matches ? "light" : "dark";
  document.addEventListener("click", ev => {
    const b = ev.target.closest("[data-tool]");
    if (!b) { if (TOOL.index && !ev.target.closest("#mindex")) { TOOL.index = false; drawBar(); } return; }
    ev.preventDefault();
    TOOLS[b.dataset.tool](b.dataset.v);
    painted["#main"] = painted["#player"] = "";
    draw();
    try { localStorage.setItem("nimbeat-maqueta", JSON.stringify({ lang: S.lang, theme: S.theme, size: TOOL.size, acrylic: S.acrylic })); } catch { }
  });
  document.addEventListener("input", ev => { if (ev.target.id === "mfind") { TOOL.find = ev.target.value; drawBar(); } });
  document.addEventListener("keydown", ev => { if (TOOL.index && ev.key === "Escape") { TOOL.index = false; drawBar(); ev.stopImmediatePropagation(); } }, true);
  document.addEventListener("keydown", keys);
  events();
  addEventListener("resize", () => { fit(); draw(); });
  addEventListener("hashchange", () => { const id = location.hash.slice(1); if (id !== TOOL.now && FLAT.some(x => x[0] === id)) show(id); });
  matchMedia("(prefers-color-scheme: dark)").addEventListener("change", () => draw());
  fit();
  show(FLAT.some(x => x[0] === location.hash.slice(1)) ? location.hash.slice(1) : "inicio");
  document.fonts?.ready.then(() => draw());   // las medidas cambian al llegar la letra
  if (!TOOL.frozen) setInterval(clock, 1000);
}
