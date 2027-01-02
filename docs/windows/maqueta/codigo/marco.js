// El marco de la ventana: barra de título, menú lateral, reproductor, barra de estado, panel «Sonando», avisos y el dibujo de todo.

const $ = s => document.querySelector(s);
const PAGES = {};   // cada pantalla: una función que recibe su entrada del historial y devuelve HTML. El nombre es el que va en el # de la dirección.
const PLAYER = {};  // las vistas de Reproduciendo
const FLY = {};     // menús y paneles que flotan junto a un botón
const DIALOG = {};  // diálogos en el centro de la ventana
const ACT = {};     // lo que hace cada `data-a`

const LIB_TABS = ["albumes", "artistas", "canciones", "playlists", "carpetas", "catalogo"];
/** Las pestañas de la página «Tidal», en Streaming. */
const STREAM_TABS = ["albumes", "artistas", "canciones", "playlists"];
/** Las pantallas de Mi música: se filtran por fuente, sin Tidal. */
const FILTERED = ["albumes", "artistas", "canciones", "carpetas"];
const here = () => S.hist[S.at];

// ---------------------------------------------------------------- medidas que dependen del ancho de la ventana

const LAT = 216, SLIM = 52;
const winW = () => $("#frame").offsetWidth, wide = () => winW() >= 1100;
const slim = () => S.ui.slim ?? !wide();
/** El panel «Sonando»: como lo dejó la persona o, si no lo ha tocado, a la vista cuando cabe. Ajustes tiene su propia lista al lado: ahí pide más ancho. */
const floating = () => !wide() && panelOpen() && !S.player;
const panelOpen = () => !S.setup && !!cur() && (S.ui.panel ?? winW() >= (placeOf() === "ajustes" ? 1500 : 1100));
/** El ancho que le queda a la página, sin sus márgenes. */
const room = () => winW() - (slim() ? SLIM : LAT) - (panelOpen() && wide() ? (winW() >= 1500 ? 340 : 300) : 0) - 40;

// ---------------------------------------------------------------- navegación

const closeLayers = () => Object.assign(S, { player: null, dialog: null, fly: [], shell: null });
const plainEntry = ({ over, ...e }) => e, sameEntry = (a, b) => JSON.stringify(plainEntry(a)) === JSON.stringify(plainEntry(b));
/** Lo que cada lugar del historial tenía puesto al salir de él: filtros, búsqueda de Ajustes y de AutoEQ, y el foco. */
const spots = {};
const leave = () => { spots[S.at] = { lib: { src: S.lib.src, q: S.lib.q, offline: S.lib.offline }, scope: S.search.scope, setq: S.setq, autoeq: S.form.autoeq, focus: $("#main").contains(document.activeElement) ? focusKey(document.activeElement) : null }; };
/** Borra lo recordado desde un lugar en adelante. */
const forgetFrom = at => { Object.keys(scrolls).filter(k => +k.split(":")[1] >= at).forEach(k => delete scrolls[k]); Object.keys(spots).filter(k => +k >= at).forEach(k => delete spots[k]); };
/** Lo que falta para que una pantalla sea un lugar exacto: qué carpeta, o qué búsqueda. «Carpetas», desde una carpeta, vuelve a su raíz. */
function complete(p, params) {
  if (p === "carpetas") return params.src ? { src: params.src, path: params.path || [] } : here().p === "carpetas" ? { src: here().src, path: [] } : folderSpot(S.folder);
  if (p === "streaming") return { id: STREAM_TABS.includes(params.id) ? params.id : S.streamtab };   // vuelve a la pestaña donde quedó
  if (p === "buscar") return { q: (params.q ?? S.search.q).trim() };
  return p === "buscar-todo" ? { ...params, q: here().q ?? S.search.q.trim() } : params;
}
/** Al llegar a un lugar, el buscador y las carpetas quedan como en él. */
function arrive(e) {
  if (LIB_TABS.includes(e.p) || e.p === "streaming") S.libtab = e.p;
  if (e.p === "streaming") S.streamtab = e.id;
  if (FILTERED.includes(e.p)) S.filtertab = e.p;
  if (e.p === "carpetas") S.folder = { src: e.src, path: e.path };
  if (e.p.startsWith("buscar")) S.search.q = e.q;
}
/** Lo que se escribió en la página de resultados también es una búsqueda: al salir de ella queda como un paso más. */
function keepSearch() {
  const e = here(), q = S.search.q.trim();
  if (e.p !== "buscar" || S.player || !q || q === e.q) return;
  if (!e.q) { e.q = q; return; }
  forgetFrom(S.at + 1);
  S.hist = [...S.hist.slice(0, S.at + 1), { p: "buscar", q }];
  S.at++;
  const box = $("#main .scr"); if (box) box.dataset.scroll = "main:" + S.at;   // lo que se ve ahora es de esa búsqueda
}
/**
 * Va a una pantalla. Cada lugar visitado guarda en `over` el panel de Reproduciendo que tenía encima, para volver ahí (D-134).
 * `change` es lo que cambia al llegar, como el filtro.
 */
function go(p, params = {}, change) {
  const over = S.player;
  keepSearch();
  closeLayers();
  S.ui.find = false;
  if (floating()) S.ui.panel = null;   // encima de la página, el panel se cierra al ir a otro lugar
  if (document.activeElement?.id === "q") document.activeElement.blur();   // el teclado sigue en la página, no en el buscador
  if (p === "biblioteca") p = !ownSources().length && tidalSource() ? "streaming" : S.libtab;   // si solo hay Tidal, se abre en Streaming
  const e = { p, ...complete(p, params) };
  if (!over && sameEntry(here(), e)) { change?.(); arrive(e); return; }
  leave();
  if (over) here().over = over; else delete here().over;
  S.hist = [...S.hist.slice(0, S.at + 1), e];
  S.at++;
  forgetFrom(S.at);
  clearSelection();
  S.setq = "";
  change?.();
  arrive(e);
}
/** Termina una pantalla de paso (editar una playlist, actualizarla, elegir audífonos): Volver ya no pasa por ella. */
function finish(p, params = {}) {
  const e = { p, ...params }, back = S.hist[S.at - 1];
  if (back && sameEntry(back, e)) { moveTo(S.at - 1); S.player = null; } else { closeLayers(); clearSelection(); S.hist[S.at] = e; delete scrolls["main:" + S.at]; arrive(e); }
  S.hist = S.hist.slice(0, S.at + 1);
  forgetFrom(S.at + 1);
}
function back() {
  if (S.fly.length) { S.fly = []; return; }
  if (S.dialog) { S.dialog = null; return; }
  if (S.player) { S.player = PLAYER[S.player].parent || null; return; }
  moveTo(S.at - 1);
}
let comeBack = null;
/** Vuelve o avanza a un lugar del historial, tal como quedó. */
function moveTo(at) {
  const was = S.at;
  keepSearch();
  at += S.at - was;
  if (!S.hist[at]) return;
  const over = S.player;
  leave();
  closeLayers();
  if (over) here().over = over;
  S.at = at;
  S.player = here().over || null;
  clearSelection();
  arrive(here());
  const { lib, scope, setq = "", autoeq, focus } = spots[at] || {};
  if (lib) { Object.assign(S.lib, lib, lib.src === "all" || S.sources.some(s => s.id === lib.src) ? {} : { src: "all" }); S.search.scope = scope; S.form.autoeq = autoeq; }
  S.setq = setq;
  comeBack = focus;
}
/** Saca del historial lo que ya no existe (una playlist borrada, una fuente quitada), para que Volver no pase por ahí. */
function dropFromHistory(gone) {
  const now = here(), old = S.hist, tops = { ...scrolls }, had = { ...spots };
  S.hist = old.filter(e => e === now || !gone(e)).filter((e, i, all) => !i || e === now || !sameEntry(e, all[i - 1]));
  S.at = S.hist.indexOf(now);
  forgetFrom(0);
  S.hist.forEach((e, i) => { const was = old.indexOf(e); if (tops["main:" + was] !== undefined) scrolls["main:" + i] = tops["main:" + was]; if (had[was]) spots[i] = had[was]; });   // cada lugar conserva lo suyo
}
/** El cuerpo de una pantalla, que se desplaza y recuerda dónde quedó. */
const page = (html, cls = "") => `<div class="scr" data-scroll="main:${S.at}" tabindex="-1"><div class="inner${cls && " " + cls}">${html}</div></div>`;
/** El camino de vuelta de una pantalla que está dentro de otra: `to` es su pantalla, su nombre y, si hace falta, su id. */
const crumbs = (title, to) => to ? `<nav class="crumbs"><button ${act("go", to[0], to[2] ? `data-id="${esc(to[2])}"` : "")}>${to[1]}</button>${ic("chev", 14)}<b class="cut" aria-current="page">${title}</b></nav>` : "";
/** Una pantalla con su título, sus botones y, si está dentro de otra, el camino de vuelta. */
const titled = (title, sub, body, right = "", to = null) => page(crumbs(title, to) + head(title, sub, right) + body);

// ---------------------------------------------------------------- barra de título, con menús y buscador

const caption = () => `<div class="caption"><button ${act("minimize")} aria-label="${esc(t("win_min"))}"><svg viewBox="0 0 10 10" width="10" height="10" aria-hidden="true"><path d="M0 5h10" stroke="currentColor"/></svg></button><button ${act("maximize")} aria-label="${esc(t("win_max"))}"><svg viewBox="0 0 10 10" width="10" height="10" aria-hidden="true"><rect x=".5" y=".5" width="9" height="9" rx="1.2" fill="none" stroke="currentColor"/></svg></button><button class="closew" ${act("closewin")} aria-label="${esc(t("win_close"))}"><svg viewBox="0 0 10 10" width="10" height="10" aria-hidden="true"><path d="M0 0l10 10M10 0L0 10" stroke="currentColor"/></svg></button></div>`;
function titleBar() {
  if (S.setup) return `<div class="drag"></div>${caption()}`;
  const q = S.search.q, find = S.ui.find && (here().p !== "buscar" || S.player), arrow = (icon, label, a, off) => ib(icon, t(label), a, undefined, { kind: "plain small", size: 17, more: off ? "disabled" : "" });
  return `<div class="dleft">${mark(20)}${wide() ? `<span class="appname">Nimbeat</span><div class="menubar" role="menubar" aria-label="${esc(t("menu"))}" data-rove="x">${MENUS.map(k => `<button role="menuitem" class="mb" ${act("fly", "menu-" + k)} aria-haspopup="menu" aria-expanded="${S.fly[0]?.k === "menu-" + k}">${t("menu_" + k)}</button>`).join("")}</div>` : ib("menu", t("menu"), "fly", "menu-todo", { kind: "plain small", size: 18, more: `aria-haspopup="menu"` })}</div>
<div class="dmid">${arrow("back", "back", "back", !S.player && !S.at)}${arrow("chev", "forward", "forward", S.at >= S.hist.length - 1)}<div class="dsearch${find ? " open" : ""}" role="search"><span class="field search">${ic("search", 15)}<input id="q" type="text" role="searchbox" value="${esc(q)}" placeholder="${esc(t("ui_search"))}" aria-label="${esc(t("ui_search"))}" autocomplete="off" spellcheck="false">${q ? ib("x", t("clear"), "clearq", undefined, { kind: "plain small", size: 13 }) : `<kbd>Ctrl F</kbd>`}</span>${find ? findList() : ""}</div></div>${caption()}`;
}

// ---------------------------------------------------------------- menú lateral

function statusLine() {
  if (!S.sources.length || S.demo === "empty") return ["none", t("src_none_yet")];
  if (S.demo === "loading") return ["scan", t("status_updating", "NAS", 62)];
  if (S.tload) return S.tload.paused ? ["warn", t("td_paused_short")] : ["scan", t("status_updating", tidalSource().name, loadPct())];
  if (S.demo === "error") return ["warn", t("status_some_ok", S.sources.length - 2, S.sources.length)];
  return ["ok", S.sources.length === 1 ? t("status_one_ok") : t("status_all_ok", S.sources.length)];
}
const TIDAL_PAGES = ["catalogo", "tidal-album", "tidal-artista", "tidal-mix"];
/** Qué opción del menú corresponde a la pantalla de ahora. */
function placeOf(e = here()) {
  const p = e.p;
  if (["inicio", "agregados", "redescubrir"].includes(p)) return "inicio";
  if (p === "album") return partOf(e, [album(e.id)]) === "own" ? "albumes" : "streaming";
  if (p === "artista") return partOf(e, albumsBy(e.id)) === "own" ? "artistas" : "streaming";
  if (TIDAL_PAGES.includes(p)) return "catalogo";
  if (p === "me-gusta") return "pl:liked";
  if (["playlist", "playlist-editar", "revisar-coincidencias", "actualizar-enlace"].includes(p)) return playlist(e.id)?.account ? "streaming" : "pl:" + e.id;
  if (["streaming", "albumes", "artistas", "canciones", "carpetas", "playlists", "historial", "descargas", "fuentes"].includes(p)) return p;
  return p === "fuente" ? "src:" + e.id : p.startsWith("buscar") ? "" : "ajustes";
}
function sidebar() {
  if (S.setup) return "";
  const at = S.player ? "" : placeOf(), thin = slim(), lists = S.demo === "empty" ? [] : ownLists(), sources = S.demo === "empty" ? [] : S.sources;
  const now = k => at === k ? ` aria-current="page"` : "", tip = label => thin ? ` data-tip="${esc(label)}" aria-label="${esc(label)}"` : "";
  const nav = (k, icon, label, p = k) => `<button class="dn" ${act("go", p)}${now(k)}${tip(t(label))}>${ic(icon, 17)}<span class="cut">${t(label)}</span></button>`;
  const title = (k, label, add) => `<div class="dh"><button class="dhb" ${act("go", k)}${now(k)}${tip(t(label))}><span>${t(label)}</span></button>${add}</div>`, plus = (label, v) => ib("plus", t(label), "dialog", v, { kind: "plain small", size: 14 });
  const right = s => { const [k, text] = sourceState(s); return k === "ok" ? `<span class="num">${num(s.n)}</span>` : k === "scan" ? `<i class="st scan"></i><span class="num">${S.tload && s.kind === "tidal" ? loadPct() : 62} %</span>` : `<em class="${k}">${t(k === "warn" ? "offline_short" : "ui_signin")}</em>`; };
  return `<div class="nvlist dnav" data-scroll="dnav" data-rove="y">${nav("inicio", "home", "tab_home")}${nav("historial", "clock", "ui_history")}${nav("descargas", "download", "st_downloads")}
<p class="dh lone"><span>${t(hasStreaming() ? "lib_mine" : "tab_library")}</span></p>${nav("albumes", "disc", "lib_albumes")}${nav("artistas", "user", "lib_artistas")}${nav("canciones", "note", "lib_canciones")}${nav("carpetas", "folder", "lib_carpetas")}
${hasStreaming() ? `<p class="dh lone"><span>${t("lib_streaming")}</span></p>${nav("streaming", "wave", "stream_tidal")}${sources.some(s => s.kind === "tidal") ? nav("catalogo", "globe", "ui_catalog_short") : ""}` : ""}
${title("playlists", "playlists", plus("new_playlist", "playlist-nueva"))}${lists.map(p => `<button class="dn" ${act("go", p.id === "liked" ? "me-gusta" : "playlist", `data-id="${p.id}" data-ctx="playlist"`)} data-droppl="${p.id}"${now("pl:" + p.id)}${tip(plName(p))}>${plArt(p, "tiny")}<span class="cut">${esc(plName(p))}</span>${p.missing?.length ? `<i class="lv warn" role="img" aria-label="${esc(t("pl_missing_short", p.missing.length))}"></i>` : ""}</button>`).join("") || `<p class="hint">${t("pl_none_short")}</p>`}
${title("fuentes", "sources", plus("add_source", "agregar-fuente"))}${sources.map(s => `<button class="dn src${S.lib.src === s.id && FILTERED.includes(at) ? " on" : ""}" ${act("srcnav", s.id, `data-ctx="source" data-id="${s.id}"`)}${now("src:" + s.id)} data-tip="${esc(s.name + ": " + sourceState(s)[1])}" aria-label="${esc(s.name + ": " + sourceState(s)[1])}"><i class="dot${offline(s.id) ? " off" : ""}"${offline(s.id) ? "" : ` style="background:${srcColor(s.id)}"`}></i><span class="cut">${esc(s.name)}</span>${right(s)}</button>`).join("") || `<p class="hint">${t("src_none_short")}</p>`}</div>
<div class="dfoot"><button class="dn" ${act("go", "tu")}${now("ajustes")}${tip(t("settings"))}>${ic("gear", 17)}<span class="cut">${t("settings")}</span></button></div>`;
}

const chip = (cls = "") => { const p = signalPath(), o = output(); return `<button class="chip ${cls}" ${act("fly", "sonido")} aria-haspopup="dialog" aria-label="${esc(t("sound_chip", outName(o), p ? p.title : t("nothing_playing")))}">${ic(o.icon, 16)}<span class="cut">${esc(cls ? outName(o) : outShort(o))}</span>${levelDot(p ? p.level : "off")}</button>`; };
const seekBar = d => `<input type="range" class="range seek" data-r="seek" min="0" max="${d}" step="1" value="${Math.floor(S.pos)}" aria-label="${esc(t("position"))}">`;
const volumeBar = (id = S.out, cls = "") => { const p = snd(id), fixed = volumeFixed(id); return `<input type="range" class="range vol ${cls}" data-r="vol" data-v="${id}" min="0" max="100" value="${fixed ? 100 : p.muted ? 0 : p.vol}" ${fixed ? "disabled" : ""} aria-label="${esc(t("volume"))}">`; };
const muteButton = (id = S.out) => { const p = snd(id), fixed = volumeFixed(id), off = !fixed && p.muted; return ib(off || !fixed && !p.vol ? "mute" : "volume", t(off ? "unmute" : "mute"), "mute", id, { kind: "plain", size: 18, more: fixed ? "disabled" : "" }); };
const transport = (size, big) => `<div class="transport">${ib("shuffle", t(S.shuffle ? "shuffle_on" : "shuffle_off"), "shuffle", undefined, { kind: "plain extra", size, on: S.shuffle })}${ib("prev", t("previous"), "prev", undefined, { kind: "plain", size: size + 2 })}<button class="pp" ${act("pp")} aria-label="${esc(t(S.playing ? "pause" : "play"))}">${ic(S.playing ? "pause" : "play", big)}</button>${ib("next", t("next"), "next", undefined, { kind: "plain", size: size + 2 })}<button class="ib plain extra" ${act("repeat")} aria-pressed="${S.rep > 0}" aria-label="${esc(t(["repeat_off", "repeat_all", "repeat_one"][S.rep]))}">${ic("repeat", size)}${S.rep === 2 ? `<em>1</em>` : ""}</button></div>`;

// ---------------------------------------------------------------- reproductor inferior y barra de estado

const stepDots = p => `<span class="sdots" aria-hidden="true">${p.steps.map(s => `<i class="${["", "warn", "bad"][s.c]}"></i>`).join("")}</span>`;
const stopped = () => `<div class="mini idle"><button class="open" ${act("player", "nada-sonando")}><span class="cv likedart">${ic("note", 22)}</span><span class="tx"><b>${t("nothing_playing")}</b><span>${t("what_shall")}</span></span></button><div class="end">${chip()}${S.sources.length && S.demo !== "empty" ? `<button class="pp" ${act("shuffleeverything")} aria-label="${esc(t("st_shuffle"))}">${ic("shuffle", 18)}</button>` : ""}</div></div>`;
function playerBar() {
  if (S.setup) return "";
  const c = cur(), p = snd();
  const bar = !c ? stopped() : `<div class="mini"><div class="nowp" data-ctx="now"><button class="open" ${act("player", "reproduciendo")} aria-label="${esc(t("open_playing", c.t, c.a.a))}" data-ctx="now">${cv(c.a.id, 52, 4)}</button><span class="tx"><button class="now1 cut" ${act("go", CATALOG.includes(c.a) ? "tidal-album" : "album", `data-id="${c.a.id}"`)}>${esc(c.t)}</button>${S.demo === "loading" ? `<span class="cut">${t("buffering", src(nowCopy().id).name)}</span>` : `<button class="now2 cut" ${act("go", "artista", `data-id="${esc(c.a.a)}"`)}>${esc(c.a.a)}</button>`}</span>${likeButton(c.a.id, c.i)}</div>
<div class="mid">${transport(17, 18)}<div class="seekrow num"><span data-pos></span>${seekBar(c.d)}<span data-left></span></div></div>
<div class="end">${chip()}<span class="volw">${muteButton()}${volumeBar()}</span><button class="ib plain volb" ${act("fly", "volumen")} aria-haspopup="dialog" aria-label="${esc(t("volume"))}">${ic(!volumeFixed() && p.muted ? "mute" : "volume")}</button><i class="vline"></i>${ib("side", t(panelOpen() ? "ui_panel_hide" : "ui_panel_show"), "dock", undefined, { kind: "plain", on: panelOpen() && !S.player, more: S.player ? "disabled" : "" })}${S.player ? ib("down", t("close_playing"), "closeplayer", undefined, { kind: "plain" }) : ib("full", t("ui_full"), "player", "reproduciendo", { kind: "plain", size: 17 })}</div></div>`;
  return bar + (S.ui.status ? statusBar() : "");
}
const minutesOf = songs => t("minutes", Math.round(songs.reduce((n, s) => n + songOf(s).d, 0) / 60));
/** Cuántas canciones hay en una parte de la biblioteca con la fuente y los filtros de ahora. */
const libraryCount = (part = "own") => filterCount() ? sortedSongs(part).length : part === "streaming" ? tidalCount() : S.lib.src === "all" ? total(ownSources()) : src(S.lib.src).n;
/** Lo que se ve en una pantalla, contado: sus canciones y su duración, o lo que tenga. */
function counted(e) {
  const songs = list => `${count("songs", list.length)} · ${minutesOf(list)}`, p = playlist(e.id);
  switch (e.p) {
    case "albumes": case "artistas": case "canciones": return ownSources().length ? count("songs", libraryCount()) : "";
    case "streaming": return !tidalSource() ? "" : e.id === "playlists" ? count("pl_count", streamLists().length) : count("songs", libraryCount("streaming"));
    case "carpetas": { const list = folderSongs(folderSpot(e)); return list.length ? songs(list) : ""; }
    case "catalogo": return S.demo === "ok" ? t("td_counts", MIXES.length, NEW_ALBUMS().length) : "";
    case "album": case "tidal-album": return songs(artAlbum(e.id));
    case "artista": return songs(artistSongs(e.id));
    case "tidal-artista": return count("albums", CATALOG.filter(c => c.a === e.id).length);
    case "tidal-mix": return songs((MIXES.find(m => m.id === e.id) || MIXES[0]).songs);
    case "playlists": return count("pl_count", ownLists().length);
    case "playlist": case "me-gusta": return p ? count("songs", p.n) : "";
    case "buscar": case "buscar-todo": { const r = results(e.p === "buscar" ? undefined : e.q); return r.none ? "" : count("songs", r.so.length); }
    default: return "";
  }
}
/** Lo de la izquierda habla de la pantalla (cuántas canciones, cuáles están elegidas); lo de la derecha, de lo que suena. */
function statusBar() {
  const [k, text] = statusLine(), e = here(), c = cur(), path = signalPath(), o = output(), chosen = S.sel.ids.size ? pickedSongs() : [];
  const what = S.demo === "empty" || !S.sources.length || S.player ? "" : chosen.length ? `${pickingAlbums() ? count("albums", S.sel.ids.size) + " · " : ""}${count("selected", chosen.length)} · ${minutesOf(chosen)}` : counted(e);
  const f = c && nowFile();
  return `<div class="dstat"><button class="sb" ${act("go", "fuentes")}><i class="st ${k}"></i><span class="cut">${text}</span></button>${what ? `<span class="sb num what">${what}</span>` : ""}<span class="grow"></span>${c ? `<button class="sb route" ${act("sidetab", "ruta")} aria-label="${esc(t("signal_path") + ": " + path.title + ", " + path.summary)}"><span class="num from1">${esc(S.outside ? t("path_src_file") : src(nowCopy().id).name)}</span><span class="num">${quality(f)}</span>${stepDots(path)}<span class="to1">${esc(outShort(o))}${canExclusive(o) ? " · " + t(snd().mode === "excl" ? "exclusive" : "shared") : ""}</span><b class="${path.level}">${path.title}</b></button>` : `<span class="sb">${t("nothing_playing")}</span>`}</div>`;
}

// ---------------------------------------------------------------- panel derecho «Sonando»

const sideTabs = (list, value, a) => `<div class="stabs" role="tablist" aria-label="${esc(t("tab_playing"))}" data-rove="x">${list.map(([v, label]) => `<button role="tab" aria-selected="${v === value}" ${act(a, v)}><span>${t(label)}</span></button>`).join("")}</div>`;
const songLinks = c => `<button class="link" ${act("go", "artista", `data-id="${esc(c.a.a)}"`)}><span class="cut">${esc(c.a.a)}</span></button><button class="link soft1" ${act("go", CATALOG.includes(c.a) ? "tidal-album" : "album", `data-id="${c.a.id}"`)}><span class="cut">${esc(c.a.t)}</span></button>`;
function nowPanel() {
  if (!panelOpen() || S.player) return "";
  const c = cur(), tab = S.ui.tab, f = nowFile();
  return `${wide() ? "" : `<div class="dback" ${act("dock")}></div>`}<div class="dside"><div class="dsh"><h2>${t("ui_now")}</h2>${ib("full", t("ui_full"), "player", "reproduciendo", { kind: "plain small", size: 15 })}${ib("x", t("ui_panel_hide"), "dock", undefined, { kind: "plain small", size: 15 })}</div>
<div class="dsnow" data-ctx="now"><button class="cvb" ${act("player", "reproduciendo")} aria-label="${esc(t("open_playing", c.t, c.a.a))}" data-ctx="now"><span class="cv">${art(c.a.id)}</span></button><div class="tx"><h3 class="cut">${esc(c.t)}</h3>${songLinks(c)}<span class="num dq">${fullQuality(f)}</span></div></div>
${sideTabs([["cola", "queue"], ["letra", "lyrics"], ["ruta", "path"]], tab, "sidetab")}<div class="dsbody t-${tab}">${tab === "cola" ? queuePanel() : tab === "letra" ? lyricsPanel() : pathPanel()}</div></div>`;
}

// ---------------------------------------------------------------- dibujo

const painted = {};
let quiet = false;   // devolver el foco al buscador no lo despliega de nuevo
let floated = null;   // de dónde vino el foco al abrir el panel encima de la página
let hiddenYet = null;   // un control que recupera el foco y solo aparece al medir los paneles, como la flecha de «hay más»
/** Cambia el HTML de una parte solo si es distinto, y conserva el foco y el desplazamiento. `fresh`: es otra pantalla. */
function paint(id, html, fresh = false) {
  const el = $(id);
  if (painted[id] === html) return false;
  const focus = el.contains(document.activeElement) ? focusKey(document.activeElement) : null;
  el.querySelectorAll("[data-scroll]").forEach(s => scrolls[s.dataset.scroll] = s.scrollTop);
  el.innerHTML = painted[id] = html;
  el.querySelectorAll("[data-scroll]").forEach(s => { s.scrollTop = scrolls[s.dataset.scroll] || 0; });
  quiet = true;
  rove(el);   // antes de devolver el foco: una fila solo lo recibe si ya tiene su lugar en el orden de Tab
  if (focus && (!fresh || focus.stays)) { const to = sameSpot(el, focus); (to || !fresh && nearSpot(el, focus))?.focus({ preventScroll: true }); if (to && document.activeElement !== to) hiddenYet = to; }
  if (focus?.id && focus.at != null) { const i = document.getElementById(focus.id); try { i?.setSelectionRange(focus.at, focus.at); } catch { } }
  quiet = false;
  return true;
}
const scrolls = {};
const rowKey = row => `[data-key="${CSS.escape(row.dataset.key)}"][data-scope="${CSS.escape(row.dataset.scope || "")}"]`;
/** Cómo volver a encontrar un control después de dibujar: su fila, su acción y su posición entre los que son iguales. */
function focusKey(el) {
  const stays = !!el.id || !!el.closest(".ylist,.fbar,.parttabs");   // las listas de al lado siguen ahí al cambiar de pantalla
  if (el.id) return { id: el.id, at: el.type === "text" ? el.selectionStart : null, stays };
  const row = el.closest("[data-key]"), root = el.closest("[data-part]");
  const own = el.dataset.a ? `[data-a="${el.dataset.a}"]` + (el.dataset.v !== undefined ? `[data-v="${CSS.escape(el.dataset.v)}"]` : ":not([data-v])") + (el.dataset.id !== undefined ? `[data-id="${CSS.escape(el.dataset.id)}"]` : "")
    : el.dataset.r ? `[data-r="${el.dataset.r}"]` : el.dataset.eq ? `[data-eq="${el.dataset.eq}"]` : el.tagName.toLowerCase() + (el.classList.contains("scr") ? ".scr" : "");
  const q = !row ? own : row === el ? rowKey(row) : rowKey(row) + " " + own;
  return { q, n: Math.max(0, [...root.querySelectorAll(q)].indexOf(el)), at: tabStops(root).indexOf(el), row: row && { scope: row.dataset.scope || "", n: [...root.querySelectorAll(`[data-key][data-scope="${CSS.escape(row.dataset.scope || "")}"]`)].indexOf(row) }, stays };
}
const tabStops = root => [...root.querySelectorAll("button,input,textarea,summary,[tabindex]")].filter(e => e.tabIndex >= 0 && !e.disabled);
/** El control más cercano al que se fue o se apagó. */
const nearSpot = (root, key) => { const list = tabStops(root); return list[Math.max(0, Math.min(key.at, list.length - 1))]; };
/** El control de `focusKey`. Si ya no está o quedó apagado, su fila; y si la fila se fue, la que ocupa su lugar. */
function sameSpot(root, key) {
  if (key.id) return document.getElementById(key.id);
  const list = [...root.querySelectorAll(key.q)], same = list[key.n] || list[0];
  if (same && !same.disabled) return same;
  if (!key.row) return null;
  const rows = [...root.querySelectorAll(`[data-key][data-scope="${CSS.escape(key.row.scope)}"]`)], row = same?.closest("[data-key]") || rows[Math.min(key.row.n, rows.length - 1)];
  return row && (row.matches("[data-row]") ? row : row.querySelector(".name,button:not(:disabled)"));
}

let shownPage = "", shownMesh = "", shownSources = "", shownFocus = "";
function draw() {
  const ids = S.sources.filter(s => s.n).map(s => s.id);
  if (ids.join() !== shownSources) { shownSources = ids.join(); matchSources(ids); }
  const win = $("#win"), dark = isDark(), c = cur(), e = here(), setup = !!S.setup;
  const classes = { dark, solid: !S.acrylic, slim: slim(), panel: panelOpen() && wide() && !S.player, over1: panelOpen() && !wide(), big: winW() >= 1500, nostat: !S.ui.status, playing: !!S.player && !setup, insetup: setup, dense: S.ui.dense, lyrlarge: S.set.lyrsize === "large" };
  for (const [k, on] of Object.entries(classes)) win.classList.toggle(k, on);
  win.lang = S.lang === "en" ? "en" : "es";
  document.documentElement.lang = win.lang;
  const colors = c && S.set.cover && !S.setup ? c.a.colors : [RESTING[S.set.resting][1]];
  const m = meshes(colors[0], colors[1], dark);
  "abc".split("").forEach((k, i) => { win.style.setProperty("--p" + k, m.player[i]); });
  const base = dark ? "#140E12" : "#F7F4F3";
  const mesh = `radial-gradient(90% 45% at 15% 0%,${m.app[0]},transparent 70%),radial-gradient(70% 40% at 100% 20%,${m.app[1]},transparent 70%),radial-gradient(80% 50% at 50% 100%,${m.app[2]},transparent 70%),${base}`;
  if (mesh !== shownMesh) {
    shownMesh = mesh;
    const layer = document.createElement("div");
    layer.style.background = mesh;
    const holder = $("#mesh");
    holder.append(layer);
    setTimeout(() => { while (holder.firstChild !== layer && holder.contains(layer)) holder.firstChild.remove(); }, 320);
  }
  paint("#title", titleBar());
  paint("#pane", sidebar());
  const key = JSON.stringify(plainEntry(e)) + S.at;
  const had = $("#stage").contains(document.activeElement);
  const changed = paint("#main", setup ? "" : PAGES[e.p](e), key !== shownPage);
  const inside = ["carpetas", "buscar", "streaming"].includes(e.p) && shownPage.startsWith(`{"p":"${e.p}"`);   // otra carpeta u otra búsqueda: la misma pantalla, sin volver a entrar
  if (key !== shownPage && changed && !inside) { $("#main").classList.remove("enter"); void $("#main").offsetWidth; $("#main").classList.add("enter"); }
  if (key !== shownPage) $("#pane [aria-current]")?.scrollIntoView({ block: "nearest" });   // lo marcado se ve en el menú lateral
  shownPage = key;
  const floats = floating();
  if (floats && !floated) floated = $("#stage").contains(document.activeElement) ? { part: document.activeElement.closest("[data-part]")?.id, ...focusKey(document.activeElement) } : {};
  paint("#dock", nowPanel());
  paint("#mini", playerBar());
  const player = S.player && !S.setup ? S.player : "";
  if (player && c && PLAYER[player].empty) S.player = "reproduciendo";
  if (player && !c && !PLAYER[player].empty) S.player = "nada-sonando";
  $("#player").classList.toggle("open", !!player);
  paint("#player", player ? PLAYER[S.player].html() : "");
  paint("#setup", S.setup ? setupView() : "");
  ["#pane", "#main", "#dock"].forEach(id => { $(id).inert = !!player || !!S.dialog; });
  ["#mini", "#player", "#setup"].forEach(id => { $(id).inert = !!S.dialog; });   // el reproductor sigue activo en Reproduciendo
  drawDialog();
  drawFlies();
  paint("#snack", S.snack ? `<div class="snack" role="status"><span>${S.snack.m}</span>${S.snack.undo ? `<button ${act("undo")}>${t("undo")}</button>` : ""}</div>` : "");
  placeSnack();
  paint("#drop", S.dropping ? dropView() : "");
  paint("#shell", S.shell ? shellView() : "");
  win.hidden = !!S.shell;
  $("#shell").hidden = !S.shell;
  fitPanels();
  rove();
  // Como `SplitView` en `Overlay`: al abrirse encima toma el foco y al cerrarse lo devuelve.
  if (floats && !floated.in) { floated.in = true; if (floated.part) $("#dock [aria-selected=true]")?.focus({ preventScroll: true }); }
  if (!floats && floated) { if (document.activeElement === document.body && floated.part) restoreFocus(floated); floated = null; }
  if (comeBack && document.activeElement === document.body) sameSpot($("#main"), comeBack)?.focus({ preventScroll: true });   // al volver, el teclado sigue donde estaba
  comeBack = null;
  if (hiddenYet) { if (document.activeElement === document.body) hiddenYet.focus({ preventScroll: true }); hiddenYet = null; }
  // Lo que tenía el foco ya no está: el teclado sigue en lo que se ve, no se pierde.
  if ((had || key !== shownFocus) && document.activeElement === document.body) (S.shell ? null : $(".dlg") || S.setup && $("#setup .scroll") || S.player && $("#player .ppanel") || $("#main .scr"))?.focus({ preventScroll: true });
  shownFocus = key;
  tick();
  afterDraw();
}

/** Escribe el tiempo y el avance sin volver a dibujar nada. */
function tick() {
  const c = cur();
  if (!c) return;
  const pct = Math.min(100, S.pos / c.d * 100);
  $("#win").style.setProperty("--pos", pct + "%");
  document.querySelectorAll("[data-pos]").forEach(e => { e.textContent = mmss(S.pos); });
  document.querySelectorAll("[data-left]").forEach(e => { e.textContent = "−" + mmss(c.d - S.pos); });
  document.querySelectorAll('[data-r="seek"]').forEach(e => { if (e !== dragging) { e.value = S.pos; e.setAttribute("aria-valuetext", t("position_of", mmss(S.pos), mmss(c.d))); } });
  document.querySelectorAll(".range").forEach(fillRange);
  tickLyrics();
}
let dragging = null;
const fillRange = e => e.style.setProperty("--f", (e.value - e.min) / (e.max - e.min) * 100 + "%");

/** Deja un solo control de cada lista en el orden de Tab; con las flechas se llega al resto. En una cuadrícula, una portada. */
function rove(root = $("#stage")) {
  root.querySelectorAll("[data-rove]").forEach(box => {
    const items = roveItems(box);
    if (!items.length) return;
    const active = items.find(e => e === document.activeElement || e.contains(document.activeElement)) || items.find(e => e.matches('[aria-selected="true"],[aria-checked="true"],[aria-current]')) || items[0];
    setActive(items, active);
  });
}
const roveItems = box => box.dataset.rove === "grid" ? [...box.querySelectorAll("[data-tile]")].filter(e => e.offsetWidth) : [...box.querySelectorAll("[data-row],button")].filter(e => e.closest("[data-rove]") === box && (e.matches("[data-row]") || !e.closest("[data-row]")) && !e.disabled && !e.matches(".norove"));
function setActive(items, active) {
  for (const e of items) {
    const on = e === active;
    if (e.matches("[data-tile]")) { e.querySelectorAll("button:not([aria-hidden])").forEach(b => { b.tabIndex = on ? 0 : -1; }); continue; }
    e.tabIndex = on ? 0 : -1;
    if (e.matches("[data-row]")) e.querySelectorAll("button").forEach(b => { b.tabIndex = on ? 0 : -1; });
  }
}
/** La portada que queda al lado, arriba o abajo de otra. */
function nextTile(items, from, k) {
  const n = items.indexOf(from), r = from.getBoundingClientRect();
  if (k === "Home" || k === "End") return items.at(k === "Home" ? 0 : -1);
  if (k === "ArrowLeft" || k === "ArrowRight") return items[n + (k === "ArrowRight" ? 1 : -1)];
  const rows = items.map(e => [e, e.getBoundingClientRect()]).filter(([, b]) => k === "ArrowDown" ? b.top > r.top + 4 : b.top < r.top - 4);
  if (!rows.length) return;
  const top = k === "ArrowDown" ? Math.min(...rows.map(([, b]) => b.top)) : Math.max(...rows.map(([, b]) => b.top));
  return rows.filter(([, b]) => Math.abs(b.top - top) < 4).sort((x, y) => Math.abs(x[1].left - r.left) - Math.abs(y[1].left - r.left))[0][0];
}

/**
 * Un panel que no cabe termina en una fila entera, nunca a mitad de una línea, y muestra la flecha de `moreLine`. En la app es
 * lo mismo: el alto del ScrollViewer se ajusta a la última fila completa cuando cambia el tamaño.
 */
function fitPanels(root = $("#stage")) {
  root.querySelectorAll("[data-more]").forEach(box => {
    if (root.id === "stage" && box.closest(".flyout")) return;   // los que flotan se ajustan al ubicarlos
    box.style.maxHeight = "";
    box.classList.remove("cutoff");
    box.end = 0;
    if (box.scrollHeight - box.clientHeight > 4) {
      const own = box.getBoundingClientRect(), z = own.height / box.offsetHeight || 1, top = own.top - box.scrollTop * z, pieces = [];
      const add = r => { if (r.height) pieces.push([(r.top - top) / z, (r.bottom - top) / z]); };
      box.querySelectorAll(".srow,.opt,.kind,.copy,.banner,.btn,.tabs,.choice,.erow,.pickrow,.field,.out,.theme,.card,summary,li,.check,.keys p,dl > div").forEach(e => add(e.getBoundingClientRect()));
      const walk = document.createTreeWalker(box, NodeFilter.SHOW_TEXT), range = document.createRange();
      while (walk.nextNode()) if (walk.currentNode.data.trim()) { range.selectNodeContents(walk.currentNode); [...range.getClientRects()].forEach(add); }
      box.end = Math.max(...pieces.map(([, b]) => b));
      if (box.end > box.clientHeight + 1) {   // si solo sobra margen, no hay nada que avisar
        box.classList.add("cutoff");   // guarda el lugar de la flecha
        const room = box.clientHeight;
        box.querySelectorAll(".glab").forEach(e => { const r = e.getBoundingClientRect(), after = e.nextElementSibling?.getBoundingClientRect(); if (after) pieces.push([(r.top - top) / z, (after.top - top) / z + 24]); });   // un título no queda solo al final
        const small = pieces.filter(([a, b]) => b - a < room * .6);
        let end = room;
        for (let cut; (cut = small.filter(([a, b]) => a < end - 1 && b > end + 1).sort((x, y) => x[0] - y[0])[0]);) end = cut[0];
        const last = Math.max(0, ...small.map(([, b]) => b).filter(b => b <= end + 1));
        if (last > room * .45) box.style.maxHeight = Math.min(room, last + 1) + "px";
      }
    }
    showMore(box);
  });
}
const showMore = box => box.classList.toggle("hasmore", (box.end || 0) - box.clientHeight - box.scrollTop > 6);

function notify(m, undo) {
  S.snack = { m, undo };
  clearTimeout(notify.timer);
  notify.timer = setTimeout(() => { S.snack = null; draw(); }, 5200);
}
