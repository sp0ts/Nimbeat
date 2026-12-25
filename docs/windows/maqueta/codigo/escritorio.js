// El diseño «Escritorio»: otra composición de las mismas pantallas, para compararla con la actual. Con el diseño actual, nada
// de este archivo actúa. No repite datos ni acciones: envuelve las funciones que dibujan y cambia el HTML de cada parte.

const DESK = { on: false, painting: false };
Object.assign(ICONS, {
  menu: '<path d="M4 7h16M4 12h16M4 17h16"/>', grid: '<rect x="4" y="4" width="6.5" height="6.5" rx="1"/><rect x="13.5" y="4" width="6.5" height="6.5" rx="1"/><rect x="4" y="13.5" width="6.5" height="6.5" rx="1"/><rect x="13.5" y="13.5" width="6.5" height="6.5" rx="1"/>',
  rows: '<path d="M4 6h16M4 10h16M4 14h16M4 18h16"/>', cols: '<rect x="4" y="5" width="16" height="14" rx="1.5"/><path d="M9.5 5v14M14.5 5v14"/>', side: '<rect x="3.5" y="5" width="17" height="14" rx="1.5"/><path d="M14.5 5v14"/>',
  full: '<path d="M14 4h6v6M10 20H4v-6M20 4l-7 7M4 20l7-7"/>', disc: '<circle cx="12" cy="12" r="8.5"/><circle cx="12" cy="12" r="2.2"/>', gear: '<circle cx="12" cy="12" r="3"/><path d="M12 3.5v2.4M12 18.1v2.4M3.5 12h2.4M18.1 12h2.4M6 6l1.7 1.7M16.3 16.3L18 18M18 6l-1.7 1.7M7.7 16.3L6 18"/>',
});

/** Lo que la persona ajusta en este diseño. `panel` y `slim` sin elegir (`null`) dependen del ancho de la ventana. */
const COLS0 = ["artist", "album", "quality", "src", "time"];
S.desk = { panel: null, tab: "cola", slim: null, dense: true, status: true, find: false, cols: [...COLS0], widths: {}, view: { albumes: "grid", artistas: "split" } };

const LAT = 216, SLIM = 52;
const winW = () => $("#win").offsetWidth, wide = () => winW() >= 1100;
const slim = () => S.desk.slim ?? !wide();
const panelOpen = () => !S.setup && !!cur() && (S.desk.panel ?? (S.dock || wide()));
/** El ancho que le queda a la página, sin sus márgenes. */
const room = () => winW() - (slim() ? SLIM : LAT) - (panelOpen() && wide() ? (winW() >= 1500 ? 340 : 300) : 0) - 40;

// ---------------------------------------------------------------- barra de título, con menús y buscador

const MENUS = ["archivo", "reproduccion", "ver", "ayuda"];
function deskTitle(html) {
  const caption = html.slice(html.indexOf('<div class="caption">'));
  if (S.setup) return `<div class="drag"></div>${caption}`;
  const q = S.search.q, find = S.desk.find && (here().p !== "buscar" || S.player), arrow = (icon, label, a, off) => ib(icon, t(label), a, undefined, { kind: "plain small", size: 17, more: off ? "disabled" : "" });
  return `<div class="dleft">${mark(20)}${wide() ? `<span class="appname">Nimbeat</span><div class="menubar" role="menubar" aria-label="${esc(t("menu"))}" data-rove="x">${MENUS.map(k => `<button role="menuitem" class="mb" ${act("fly", "menu-" + k)} aria-haspopup="menu" aria-expanded="${S.fly[0]?.k === "menu-" + k}">${t("dk_m_" + k)}</button>`).join("")}</div>` : ib("menu", t("menu"), "fly", "menu-todo", { kind: "plain small", size: 18, more: `aria-haspopup="menu"` })}</div>
<div class="dmid">${arrow("back", "back", "back", !S.player && !S.at)}${arrow("chev", "forward", "forward", S.at >= S.hist.length - 1)}<div class="dsearch${find ? " open" : ""}" role="search"><span class="field search">${ic("search", 15)}<input id="q" type="text" role="searchbox" value="${esc(q)}" placeholder="${esc(t("dk_search"))}" aria-label="${esc(t("dk_search"))}" autocomplete="off" spellcheck="false">${q ? ib("x", t("clear"), "clearq", undefined, { kind: "plain small", size: 13 }) : `<kbd>Ctrl F</kbd>`}</span>${find ? findList() : ""}</div></div>${caption}`;
}
/** Lo que cae del buscador: lo reciente, o los primeros resultados de cada tipo. */
function findList() {
  const q = S.search.q.trim(), r = results(), item = (a, v, more, pic, title, sub, right = "") => `<button class="fi" ${act(a, v, more)}>${pic}<span class="tx"><b class="cut">${esc(title)}</b>${sub ? `<span class="cut num">${sub}</span>` : ""}</span>${right}</button>`;
  const part = (label, list) => list.length ? `<p class="flab">${t(label)}</p>${list.join("")}` : "";
  let body;
  if (S.demo === "loading" && q) body = `<p class="flab" role="status">${t("loading")}</p>`;
  else if (!q) body = S.search.recent.length ? `<div class="flab two"><span>${t("search_recent")}</span>${link(t("search_clear"), "clearrecent")}</div>${S.search.recent.map(x => item("findrecent", x, "", `<span class="ico">${ic("clock", 15)}</span>`, x, "")).join("")}` : `<p class="flab">${t("search_no_recent")}</p>`;
  else if (r.none) body = `<p class="fnone"><b>${t("search_none", esc(q))}</b><span>${t(S.demo === "empty" ? "home_empty_body" : "search_none_body")}</span></p>`;
  else body = part("lib_artistas", r.ar.slice(0, 2).map(x => item("go", "artista", `data-id="${esc(x)}"`, avatar(x, 32), x, count("albums", albumsBy(x).length)))) + part("lib_albumes", r.al.slice(0, 3).map(a => item("go", "album", `data-id="${a.id}"`, cv(a.id, 32, 4), a.t, `${esc(a.a)} · ${a.y}`, `<span class="num fq">${dec(a.q)}</span>`)))
    + part("lib_canciones", r.so.slice(0, 4).map((s, n) => { const { a, t: title, d } = songOf(s); return item("findsong", n, "", cv(a.id, 32, 4), title, `${esc(a.a)} · ${esc(a.t)}`, `<span class="num fq">${mmss(d)}</span>`); })) + part("search_tidal", r.cat.slice(0, 2).map(c => item("go", "tidal-album", `data-id="${c.id}"`, cv(c.id, 32, 4), c.t, `${esc(c.a)} · ${c.y}`)));
  return `<div class="finder" data-rove="y">${body}${q && !r.none && S.demo !== "loading" ? `<button class="fall" ${act("findall")}><span>${t("dk_find_all")}</span><kbd>${t("key_enter")}</kbd></button>` : ""}</div>`;
}
Object.assign(ACT, {
  findall: () => { const q = S.search.q.trim(); if (!q) return; S.search.recent = [q, ...S.search.recent.filter(x => x !== q)].slice(0, 5); go("buscar"); }, findrecent: v => { S.search.q = v; go("buscar"); }, findsong: v => { S.desk.find = false; playSongs(results().so, +v, { k: "search", name: S.search.q }); },
  sidetab: v => { if (S.player) { S.player = { cola: "cola", letra: "letras", ruta: "ruta" }[v]; return; } S.desk.tab = v; S.desk.panel = true; }, view: (v, d) => { S.desk.view[d.of] = v; }, dense: () => { S.fly = []; S.desk.dense = !S.desk.dense; },
  col: v => { const on = S.desk.cols.includes(v); S.desk.cols = Object.keys(DCOLS).filter(k => k === v ? !on : S.desk.cols.includes(k)); }, colreset: () => { S.desk.cols = [...COLS0]; S.desk.widths = {}; },
  srcnav: v => ACT.filter(S.lib.src === v && LIB_TABS.includes(here().p) ? "all" : v), menudo: v => { S.fly = []; MENU_DO[v](); },
});
const dockBase = ACT.dock;
ACT.dock = (...x) => { if (DESK.on) { S.fly = []; S.desk.panel = !panelOpen(); } else dockBase(...x); };

// ---------------------------------------------------------------- menús

const MENU_DO = {
  pp: () => ACT.pp(), next: () => next(), prev: () => previous(), shuffle: () => toggleShuffle(), repeat: () => ACT.repeat(), up: () => bumpVolume(5), down: () => bumpVolume(-5), mute: () => ACT.mute(), open: () => ACT.openfile(), quit: () => ACT.quit(),
  slim: () => { S.desk.slim = !slim(); }, status: () => { S.desk.status = !S.desk.status; }, full: () => { S.player = S.player ? null : cur() ? "reproduciendo" : "nada-sonando"; },
};
const item = (icon, label, v, keys = "", more = {}) => ({ icon, t: t(label), a: "menudo", v, keys, ...more });
const ctrl = k => `Ctrl + ${k}`;
FLY["menu-archivo"] = () => ({ label: t("dk_m_archivo"), items: [item("folder", "st_open", "open", ctrl("O")), { icon: "cloud", t: t("add_source"), a: "dialog", v: "agregar-fuente" }, { icon: "refresh", t: t("dk_update_all"), a: "note", v: "updating_all" }, { sep: true },
  { icon: "plus", t: t("new_playlist"), a: "dialog", v: "playlist-nueva", keys: ctrl("N") }, { icon: "link", t: t("imp_title"), a: "dialog", v: "importar" }, { sep: true }, { icon: "gear", t: t("settings"), a: "go", v: "tu", keys: ctrl(",") }, item("x", "dk_quit", "quit")] });
FLY["menu-reproduccion"] = () => { const off = !cur(); return { label: t("dk_m_reproduccion"), items: [item(S.playing && !off ? "pause" : "play", S.playing && !off ? "pause" : "play", "pp", t("key_space")), item("next", "next", "next", ctrl("→"), { off }), item("prev", "previous", "prev", ctrl("←"), { off }), { sep: true },
  item("shuffle", "shuffle", "shuffle", ctrl("S"), { on: S.shuffle }), item("repeat", ["repeat_off", "repeat_all", "repeat_one"][S.rep], "repeat", "", { on: S.rep > 0 }), { sep: true },
  item("volume", "sc_volup", "up", ctrl("↑")), item("volume", "sc_voldown", "down", ctrl("↓")), item("mute", "mute", "mute", ctrl("M"), { on: snd().muted }), { sep: true }, { icon: output().icon, t: t("output"), menu: "menu-salidas" }, { icon: "sliders", t: t("equalizer"), a: "go", v: "ecualizador" }] }; };
FLY["menu-salidas"] = () => ({ label: t("output"), items: OUTPUTS.filter(o => o.kind !== "dlna" || S.demo !== "error").map(o => ({ icon: o.icon, t: esc(outName(o)), sub: outNow(o), a: "output", v: o.id, on: S.out === o.id })) });
FLY["menu-ver"] = () => ({ label: t("dk_m_ver"), items: [{ icon: "side", t: t("dk_panel"), a: "dock", keys: ctrl("J"), on: panelOpen(), off: !cur() }, item("text", "dk_status", "status", "", { on: S.desk.status }), item("menu", "dk_slim", "slim", ctrl("B"), { on: slim() }), { icon: "rows", t: t("dk_dense"), a: "dense", on: S.desk.dense }, { sep: true },
  item("full", "dk_full", "full", ctrl("P"), { on: !!S.player }), { sep: true }, { icon: "palette", t: t("theme"), menu: "elegir", p: { key: "theme" } }, { icon: "globe", t: t("language"), menu: "elegir", p: { key: "lang" } }] });
FLY["menu-ayuda"] = () => ({ label: t("dk_m_ayuda"), items: [{ icon: "keyboard", t: t("w_shortcuts"), a: "dialog", v: "atajos" }, { icon: "star", t: t("ab_setup"), a: "setup", v: 1 }, { icon: "wave", t: t("diagnostics"), a: "go", v: "diagnostico" }, { sep: true }, { icon: "refresh", t: t("upd_check"), a: "go", v: "ajustes-acerca" }, { icon: "info", t: t("set_about"), a: "go", v: "ajustes-acerca" }] });
/** En una ventana angosta, los cuatro menús van dentro de un botón. */
FLY["menu-todo"] = () => ({ label: t("menu"), items: MENUS.map((k, i) => ({ icon: ["folder", "play", "side", "info"][i], t: t("dk_m_" + k), menu: "menu-" + k })) });

// ---------------------------------------------------------------- menú lateral

const TIDAL_PAGES = ["catalogo", "tidal-album", "tidal-artista", "tidal-mix"];
/** Qué opción del menú corresponde a la pantalla de ahora. */
function placeOf(e = here()) {
  const p = e.p;
  if (["inicio", "agregados", "redescubrir"].includes(p)) return "inicio";
  if (p === "album") return "albumes";
  if (p === "artista") return "artistas";
  if (TIDAL_PAGES.includes(p)) return "catalogo";
  if (p === "me-gusta") return "pl:liked";
  if (["playlist", "playlist-editar", "revisar-coincidencias", "actualizar-enlace"].includes(p)) return "pl:" + e.id;
  if (["albumes", "artistas", "canciones", "carpetas", "playlists", "historial", "descargas", "fuentes"].includes(p)) return p;
  return p === "fuente" ? "src:" + e.id : p.startsWith("buscar") ? "" : "ajustes";
}
function deskPane() {
  if (S.setup) return "";
  const at = S.player ? "" : placeOf(), thin = slim(), lists = S.demo === "empty" ? [] : S.playlists, sources = S.demo === "empty" ? [] : S.sources;
  const now = k => at === k ? ` aria-current="page"` : "", tip = label => thin ? ` data-tip="${esc(label)}" aria-label="${esc(label)}"` : "";
  const nav = (k, icon, label, p = k) => `<button class="dn" ${act("go", p)}${now(k)}${tip(t(label))}>${ic(icon, 17)}<span class="cut">${t(label)}</span></button>`;
  const title = (k, label, add) => `<div class="dh"><button class="dhb" ${act("go", k)}${now(k)}${tip(t(label))}><span>${t(label)}</span></button>${add}</div>`, plus = (label, v) => ib("plus", t(label), "dialog", v, { kind: "plain small", size: 14 });
  const right = s => { const [k, text] = sourceState(s); return k === "ok" ? `<span class="num">${num(s.n)}</span>` : k === "scan" ? `<i class="st scan"></i><span class="num">62 %</span>` : `<em class="${k}">${t(k === "warn" ? "offline_short" : "dk_signin")}</em>`; };
  return `<div class="nvlist dnav" data-scroll="dnav" data-rove="y">${nav("inicio", "home", "tab_home")}
<p class="dh lone"><span>${t("tab_library")}</span></p>${nav("albumes", "disc", "lib_albumes")}${nav("artistas", "user", "lib_artistas")}${nav("canciones", "note", "lib_canciones")}${nav("carpetas", "folder", "lib_carpetas")}${sources.some(s => s.kind === "tidal") ? nav("catalogo", "wave", "dk_catalog") : ""}${nav("historial", "clock", "dk_history")}${nav("descargas", "download", "st_downloads")}
${title("playlists", "playlists", plus("new_playlist", "playlist-nueva"))}${lists.map(p => `<button class="dn" ${act("go", p.id === "liked" ? "me-gusta" : "playlist", `data-id="${p.id}" data-ctx="playlist"`)} data-droppl="${p.id}"${now("pl:" + p.id)}${tip(plName(p))}>${plArt(p, "tiny")}<span class="cut">${esc(plName(p))}</span>${p.missing ? `<i class="lv warn" role="img" aria-label="${esc(t("pl_missing_short", p.missing.length))}"></i>` : ""}</button>`).join("") || `<p class="hint">${t("pl_none_short")}</p>`}
${title("fuentes", "sources", plus("add_source", "agregar-fuente"))}${sources.map(s => `<button class="dn src${S.lib.src === s.id && LIB_TABS.includes(here().p) ? " on" : ""}" ${act("srcnav", s.id, `data-ctx="source" data-id="${s.id}"`)}${now("src:" + s.id)} data-tip="${esc(s.name + ": " + sourceState(s)[1])}" aria-label="${esc(s.name + ": " + sourceState(s)[1])}"><i class="dot${offline(s.id) ? " off" : ""}"${offline(s.id) ? "" : ` style="background:${srcColor(s.id)}"`}></i><span class="cut">${esc(s.name)}</span>${right(s)}</button>`).join("") || `<p class="hint">${t("src_none_short")}</p>`}</div>
<div class="dfoot"><button class="dn" ${act("go", "tu")}${now("ajustes")}${tip(t("settings"))}>${ic("gear", 17)}<span class="cut">${t("settings")}</span></button></div>`;
}

// ---------------------------------------------------------------- reproductor inferior y barra de estado

const stepDots = p => `<span class="sdots" aria-hidden="true">${p.steps.map(s => `<i class="${["", "warn", "bad"][s.c]}"></i>`).join("")}</span>`;
function deskBar(html) {
  if (S.setup) return "";
  const c = cur(), p = snd(), empty = !c;
  const bar = empty ? html : `<div class="mini"><div class="nowp"><button class="open" ${act("player", "reproduciendo")} aria-label="${esc(t("open_playing", c.t, c.a.a))}" data-ctx="now">${cv(c.a.id, 52, 4)}</button><span class="tx"><button class="now1 cut" ${act("go", CATALOG.includes(c.a) ? "tidal-album" : "album", `data-id="${c.a.id}"`)}>${esc(c.t)}</button>${S.demo === "loading" ? `<span class="cut">${t("buffering", src(nowCopy().id).name)}</span>` : `<button class="now2 cut" ${act("go", "artista", `data-id="${esc(c.a.a)}"`)}>${esc(c.a.a)}</button>`}</span>${likeButton(c.a.id, c.i)}</div>
<div class="mid">${transport(17, 18)}<div class="seekrow num"><span data-pos></span>${seekBar(c.d)}<span data-left></span></div></div>
<div class="end">${chip()}<span class="volw">${muteButton()}${volumeBar()}</span><button class="ib plain volb" ${act("fly", "volumen")} aria-haspopup="dialog" aria-label="${esc(t("volume"))}">${ic(!volumeFixed() && p.muted ? "mute" : "volume")}</button><i class="vline"></i>${ib("side", t(panelOpen() ? "dk_panel_hide" : "dk_panel_show"), "dock", undefined, { kind: "plain", on: panelOpen() && !S.player, more: S.player ? "disabled" : "" })}${S.player ? ib("down", t("close_playing"), "closeplayer", undefined, { kind: "plain" }) : ib("full", t("dk_full"), "player", "reproduciendo", { kind: "plain", size: 17 })}</div></div>`;
  return bar + (S.desk.status ? statusBar() : "");
}
const minutesOf = songs => t("minutes", Math.round(songs.reduce((n, s) => n + songOf(s).d, 0) / 60));
/** Lo de la izquierda habla de la pantalla (cuántas canciones, cuáles están elegidas); lo de la derecha, de lo que suena. */
function statusBar() {
  const [k, text] = statusLine(), e = here(), c = cur(), path = signalPath(), o = output();
  const list = e.p === "album" ? artAlbum(e.id) : e.p === "artista" ? artistSongs(e.id) : null, chosen = S.sel.ids.size ? pickedSongs() : [];
  const what = S.demo === "empty" || S.player ? "" : chosen.length ? `${S.sel.scope === "albumes" ? count("albums", S.sel.ids.size) + " · " : ""}${count("selected", chosen.length)} · ${minutesOf(chosen)}` : list ? `${count("songs", list.length)} · ${minutesOf(list)}` : LIB_TABS.includes(e.p) ? count("songs", S.lib.src === "all" ? total() : src(S.lib.src).n) : "";
  const f = c && copyFile(c.a, nowCopy().id);
  return `<div class="dstat"><button class="sb" ${act("go", "fuentes")}><i class="st ${k}"></i><span class="cut">${text}</span></button>${what ? `<span class="sb num what">${what}</span>` : ""}<span class="grow"></span>${c ? `<button class="sb route" ${act("sidetab", "ruta")} aria-label="${esc(t("signal_path") + ": " + path.title + ", " + path.summary)}"><span class="num from1">${esc(S.outside ? t("path_src_file") : src(nowCopy().id).name)}</span><span class="num">${quality(f)}</span>${stepDots(path)}<span class="to1">${esc(outShort(o))}${canExclusive(o) ? " · " + t(snd().mode === "excl" ? "exclusive" : "shared") : ""}</span><b class="${path.level}">${path.title}</b></button>` : `<span class="sb">${t("nothing_playing")}</span>`}</div>`;
}

// ---------------------------------------------------------------- panel derecho «Sonando»

const sideTabs = (list, value, a) => `<div class="stabs" role="tablist" aria-label="${esc(t("tab_playing"))}" data-rove="x">${list.map(([v, label]) => `<button role="tab" aria-selected="${v === value}" ${act(a, v)}><span>${t(label)}</span></button>`).join("")}</div>`;
const songLinks = c => `<button class="link" ${act("go", "artista", `data-id="${esc(c.a.a)}"`)}><span class="cut">${esc(c.a.a)}</span></button><button class="link soft1" ${act("go", CATALOG.includes(c.a) ? "tidal-album" : "album", `data-id="${c.a.id}"`)}><span class="cut">${esc(c.a.t)}</span></button>`;
function deskPanel() {
  if (!panelOpen() || S.player) return "";
  const c = cur(), tab = S.desk.tab, f = copyFile(c.a, nowCopy().id);
  return `<div class="dside"><div class="dsh"><h2>${t("dk_now")}</h2>${ib("full", t("dk_full"), "player", "reproduciendo", { kind: "plain small", size: 15 })}${ib("x", t("dk_panel_hide"), "dock", undefined, { kind: "plain small", size: 15 })}</div>
<div class="dsnow"><button class="cvb" ${act("player", "reproduciendo")} aria-label="${esc(t("open_playing", c.t, c.a.a))}" data-ctx="now"><span class="cv">${art(c.a.id)}</span></button><div class="tx"><h3 class="cut">${esc(c.t)}</h3>${songLinks(c)}<span class="num dq">${fullQuality(f)}</span></div></div>
${sideTabs([["cola", "queue"], ["letra", "lyrics"], ["ruta", "path"]], tab, "sidetab")}<div class="dsbody t-${tab}">${tab === "cola" ? queuePanel(false) : tab === "letra" ? lyricsPanel() : pathPanel()}</div></div>`;
}

// ---------------------------------------------------------------- Reproduciendo, en toda la ventana

function deskPlaying(html) {
  if (!["reproduciendo", "cola", "letras", "ruta"].includes(S.player)) return html;
  const c = cur(), [origin, goTo] = originOf(), key = c.a.id + ":" + c.i, on = S.liked.has(key), v = S.player;
  const tab = (k, label, a) => `<button class="pill" ${act(a, k)} aria-pressed="${v === k}"><span>${t(label)}</span></button>`;
  return `<div class="dplay"><div class="dpl"><div class="dpc"><span class="cv" id="pcv" data-ctx="now">${art(c.a.id)}</span></div><div class="ptitle"><div class="tx"><h1>${esc(c.t)}</h1><p>${songLinks(c)}<span class="num">${c.a.y}</span></p></div>${ib(on ? "heartf" : "heart", t(on ? "unlike" : "like"), "like", key, { kind: "plain like", size: 20, on })}${ib("more", t("song_options"), "ctxnow", undefined, { kind: "plain", size: 18 })}</div></div>
<div class="dpr"><div class="dpt"><div class="pills">${tab("reproduciendo", "dk_sum", "player")}${tab("cola", "queue", "panel")}${tab("letras", "lyrics", "panel")}${tab("ruta", "path", "panel")}</div><button class="pfrom1" ${goTo || "disabled"}><span>${t("playing_from")}</span><b class="cut">${esc(origin)}</b></button></div><div class="ppanel p-${v}">${v === "reproduciendo" ? summary(c) : v === "cola" ? queuePanel(false) : v === "letras" ? lyricsPanel() : pathPanel()}</div></div></div>`;
}
/** Resumen: los seis pasos en una línea cada uno, y lo que viene. */
function summary(c) {
  const p = signalPath(), coming = S.queue.slice(0, 5);
  if (S.demo === "loading") return `<div class="scroll sumw">${strip()}</div>`;
  return `<div class="scroll sumw" data-scroll="sum" data-more>${S.demo === "error" ? banner("glass", "info", t("np_other_copy"), t("np_other_copy_body", src(playsFrom(c.a)).name), "") : ""}${S.outside ? banner("glass", "folder", t("outside_title"), `<span class="mono">${esc(S.outside)}</span>`, btn(t("outside_add"), "dialog", "conectar-carpeta", { kind: "sec small" })) : ""}
<button class="rcard" ${act("panel", "ruta")} aria-label="${esc(t("signal_path") + ": " + p.title + ", " + p.summary)}"><span class="rtop"><b>${levelDot(p.level)}${p.title}</b><span>${p.level === "remote" ? t("device_decides") : p.summary}</span></span>${p.steps.map((s, i) => `<span class="rstep ${["", "warn", "bad"][s.c]}"><i></i><span class="rk">${s.name || t("step_" + s.k)}</span><span class="rv cut">${esc(s.v)}</span></span>`).join("")}</button>
<div class="sect"><h2>${t("dk_coming")}</h2>${S.queue.length ? link(t("dk_see_queue"), "panel", "cola") : ""}</div>${coming.length ? `<div class="stack">${coming.map((q, n) => { const { a, t: title, d } = songOf(q); return `<button class="dir" ${act("qplay", n)}>${cv(a.id, 32, 4)}<span class="tx"><b>${esc(title)}</b><span>${esc(a.a)}</span></span><span class="num">${mmss(d)}</span></button>`; }).join("")}</div>` : `<p class="hint">${t("queue_none")}</p>`}</div>${moreLine()}`;
}

// ---------------------------------------------------------------- la tabla de canciones

/** Las columnas que se pueden elegir. `keep` ordena cuáles se van primero cuando no caben. */
const DCOLS = { artist: { w: 96, grow: 1, h: "sort_artist", keep: 9 }, album: { w: 110, grow: 1.15, h: "sort_album", keep: 8 }, year: { w: 52, h: "sort_year", keep: 3 }, genre: { w: 88, h: "info_genre", keep: 2 }, quality: { w: 104, h: "col_quality", keep: 7 }, src: { w: 62, h: "sources", keep: 5 }, added: { w: 104, h: "col_added", keep: 4 }, played: { w: 104, h: "dk_col_played", keep: 1 }, when: { w: 60, h: "dk_col_when", keep: 11 }, time: { w: 66, h: "col_time", keep: 10 } };
const NUMERIC = ["year", "time", "when"], ALB_COLS = { artist: "sort_artist", year: "sort_year", genre: "info_genre", tracks: "songs", quality: "col_quality", src: "sources", added: "col_added", time: "col_time" };
Object.defineProperty(DCOLS, "tracks", { value: { w: 76, h: "songs", keep: 6 }, enumerable: false });
const ago = d => d > 1 ? t("days_ago", d) : t(d ? "day_yesterday" : "day_today");
const colW = k => S.desk.widths[k] ?? DCOLS[k].w;
/** Las columnas que caben, con su ancho. El título, el artista y el álbum se reparten lo que sobra; una columna ajustada a mano queda fija. */
function fitCols(cols, space, { first = 34, last = 60, title = 150 } = {}) {
  let list = [...cols];
  const need = () => first + title + last + list.reduce((n, k) => n + colW(k) + 12, 0) + 28;
  while (list.length && need() > space) list = list.filter(k => k !== list.reduce((a, b) => DCOLS[a].keep < DCOLS[b].keep ? a : b));
  return { list, grid: `${first}px minmax(0,1.7fr) ${list.map(k => DCOLS[k].grow && !S.desk.widths[k] ? `minmax(${DCOLS[k].w}px,${DCOLS[k].grow}fr)` : colW(k) + "px").join(" ")} ${last}px` };
}
const headCell = (k, label, sort, on, dir, grip) => `<span role="columnheader" class="dc${NUMERIC.includes(k) || k === "tracks" ? " nr" : ""}"${sort ? ` aria-sort="${on ? dir > 0 ? "ascending" : "descending" : "none"}"` : ""}>${grip ? `<i class="colsize" data-col="${k}" aria-hidden="true"></i>` : ""}${sort ? `<button ${sort} data-colkey="${k}"><span class="cut">${label}</span>${on ? ic(dir > 0 ? "up" : "down", 11) : ""}</button>` : `<span class="cut">${label}</span>`}</span>`;

/** La misma tabla de `songTable`, con filas de 34 px, encabezado fijo y columnas que se eligen y se ajustan. */
function deskTable(scope, songs, { kind = "pl", from, heads = true, drag = false, extra = {}, usual, pins = {}, tidal = false, space = room(), cols, slice, letter, tight, groups = {} } = {}) {
  keepSelection(scope, songs);
  LISTS[scope] = { songs, from };
  const alb = kind === "alb", lib = kind === "lib", [by, dir] = S.lib.songs, dense = S.desk.dense, size = dense ? 26 : 38;
  const wanted = cols || (alb ? ["quality", "time"] : [...S.desk.cols.slice(0, -1), ...(Object.keys(extra).length ? ["when"] : []), ...S.desk.cols.slice(-1)]);
  const { list, grid } = fitCols(wanted, space, { first: tight ? 22 : alb ? 30 : size, last: drag ? 88 : tight ? 52 : 60 });
  const rows = songs.map((s, n) => {
    if (slice && (n < slice[0] || n >= slice[1])) return "";
    const { a, i, t: title, d } = songOf(s), on = isNow(a.id, i), off = a.src.every(x => gone(a, x)), playing = on && S.playing, foreign = CATALOG.includes(a);
    const who = foreign && !albumsBy(a.a).some(x => owned().includes(x)) ? "tidal-artista" : "artista", key = a.id + ":" + i, pin = a.src.includes(pins[key]) && pins[key], q = a.other?.[i] || a.q, odd = usual && q !== usual, mine = tidal ? ["tidal"] : pin ? [pin] : a.src;
    const cell = { artist: () => `<button class="cell" ${act("go", who, `data-id="${esc(a.a)}"`)}>${esc(a.a)}</button>`, album: () => `<button class="cell" ${act("go", foreign ? "tidal-album" : "album", `data-id="${a.id}"`)}>${esc(a.t)}</button>`, year: () => a.y, genre: () => `<span class="cut">${esc(a.genre || "–")}</span>`, added: () => `<span class="cut">${a.added === undefined ? "–" : ago(a.added)}</span>`, played: () => `<span class="cut">${a.played === undefined ? "–" : ago(a.played)}</span>`, when: () => extra[n] || "", src: () => srcDots(mine), time: () => mmss(d),
      quality: () => `${isDown(a, i) ? `<i class="down" role="img" aria-label="${esc(t("downloaded"))}" data-tip="${esc(t("downloaded"))}">${ic("download", 13)}</i>` : ""}<span class="cut${odd ? " odd" : ""}">${tidal ? "FLAC " + dec(a.q) : pin ? quality(copyFile(a, pin)) : alb ? a.fmt + " " + dec(q) : quality(a)}</span>` };
    return `${groups[n] ? `<h2 class="dgroup">${groups[n]}</h2>` : ""}<div class="dr${on ? " on" : ""}${off ? " off" : ""}" role="row" data-row data-ctx="song" data-scope="${esc(scope)}" data-n="${n}" data-key="${n}"${letter ? ` data-letter="${letter(s)}"` : ""} aria-selected="${selected(scope, n)}"><span class="d1${alb ? " num" : ""}" role="gridcell">${alb ? `<em>${on ? ic("wave", 15) : i + 1}</em>` : cv(a.id, size, 3)}${ib(playing ? "pause" : "play", t(playing ? "pause" : "play_x", title), "playrow", undefined, { kind: alb ? "plain small" : "over", size: 13 })}</span>
<span class="dt1" role="gridcell"><b class="cut">${esc(title)}</b>${a.mqa && !tidal ? mqaTag : ""}${pin ? `<i class="pinned" role="img" aria-label="${esc(t("pl_pinned_x", src(pin).name))}" data-tip="${esc(t("pl_pinned_x", src(pin).name))}">${ic("lock", 12)}</i>` : ""}${off ? `<i class="pinned" role="img" aria-label="${esc(t("no_copy_now"))}" data-tip="${esc(t("no_copy_now"))}">${ic("info", 13)}</i>` : ""}</span>${list.map(k => `<span class="dc num${NUMERIC.includes(k) ? " nr" : ""} f-${k}" role="gridcell">${cell[k]()}</span>`).join("")}<span class="dx" role="gridcell">${likeButton(a.id, i)}${ib("more", t("more_x", title), "ctx", undefined, { kind: "plain small", size: 15 })}${drag ? `<span class="grip" data-grip data-tip="${esc(t("drag_tip"))}">${ic("drag", 15)}</span>` : ""}</span></div>`;
  }).join("");
  const sort = k => lib ? act("sortsongs", k) : "", sortable = k => lib && k !== "src";
  const head = heads ? `<div class="dth" role="row"${alb ? "" : ` data-ctx="cols"`}><span role="columnheader" class="d1${alb ? " num" : ""}">${alb ? "#" : ""}<span class="vh">${t(alb ? "dk_col_n" : "col_cover")}</span></span>${headCell("title", t("sort_title"), sort("title"), lib && by === "title", dir)}${list.map(k => headCell(k, t(DCOLS[k].h), sortable(k) ? sort(k) : "", lib && by === k, dir, !alb)).join("")}<span class="dx" role="columnheader"><span class="vh">${t("more_options")}</span>${alb ? "" : ib("cols", t("dk_cols"), "fly", "columnas", { kind: "plain small", size: 14, more: `aria-haspopup="dialog"` })}</span></div>` : "";
  return `<div class="dt${dense ? "" : " roomy"} k-${kind}" style="--c:${grid}" role="grid" aria-label="${esc(t("songs"))}" aria-multiselectable="true">${head}<div role="rowgroup" data-rove="y"${drag ? ` data-reorder="${drag}"` : ""}>${rows}</div></div>`;
}
FLY.columnas = () => ({ w: 236, cls: "colfly", label: t("dk_cols"), html: `<p class="mhead">${t("dk_cols")}</p>${Object.keys(DCOLS).filter(k => k !== "when").map(k => `<button class="check" role="checkbox" aria-checked="${S.desk.cols.includes(k)}" ${act("col", k)}><i>${ic("check", 11)}</i>${t(DCOLS[k].h)}</button>`).join("")}<p class="hint">${t("dk_cols_note")}</p>${btn(t("dk_cols_reset"), "colreset", undefined, { kind: "sec small", more: S.desk.cols.join() === COLS0.join() && !Object.keys(S.desk.widths).length ? "disabled" : "" })}` });

const tableBase = songTable;
songTable = (...x) => DESK.on ? deskTable(...x) : tableBase(...x);
const sortedBase = sortedSongs;
sortedSongs = function () {
  const [by, dir] = S.lib.songs, val = { year: a => a.y, genre: a => a.genre || "", played: a => a.played }[by];
  return val ? allSongs().filter(s => inFilter(album(s[0]))).sort((x, y) => { const p = val(album(x[0])), q = val(album(y[0])); return dir * (typeof p === "number" ? p - q : p.localeCompare(q)) || x[0].localeCompare(y[0]) || x[1] - y[1]; }) : sortedBase();
};
const rowMenuBase = rowMenu;
rowMenu = function (el, from, point) { return el.dataset.ctx === "cols" ? openFly("columnas", {}, from || el.querySelector("button"), null) : rowMenuBase(el, from, point); };

// ---------------------------------------------------------------- Biblioteca

/** Cambia el dibujo de una pantalla en este diseño. `old` es el del diseño actual. */
const onDesk = (p, draw) => { const old = PAGES[p].html; PAGES[p].html = e => DESK.on ? draw(e, old) : old(e); };
const views = (of, items) => `<div class="segm" role="radiogroup" aria-label="${esc(t("dk_view"))}" data-rove="x">${items.map(([v, icon, label]) => `<button role="radio" aria-checked="${S.desk.view[of] === v}" ${act("view", v, `data-of="${of}"`)} aria-label="${esc(t(label))}" data-tip="${esc(t(label))}">${ic(icon, 15)}</button>`).join("")}</div>`;
const denseButton = () => ib("rows", t(S.desk.dense ? "dk_dense_on" : "dk_dense_off"), "dense", undefined, { kind: "plain", size: 16, on: S.desk.dense });
const sourcePick = (value, a) => `<button class="pick" ${act("fly", "elegir-origen", `data-p='${JSON.stringify({ a })}'`)} aria-haspopup="menu" aria-label="${esc(t("filter_source"))}: ${esc(value === "all" ? t("dk_all_sources") : src(value).name)}">${value === "all" ? "" : dot(value)}<span>${value === "all" ? t("dk_all_sources") : esc(src(value).name)}</span>${ic("down", 13)}</button>`;
FLY["elegir-origen"] = ({ a }) => { const value = a === "scope" ? S.search.scope : S.lib.src; return { label: t("filter_source"), items: [{ t: t("dk_all_sources"), sub: count("songs", total()), a, v: "all", on: value === "all" }, ...S.sources.map(s => ({ art: `<i class="dot${offline(s.id) ? " off" : ""}"${offline(s.id) ? "" : ` style="background:${srcColor(s.id)}"`}></i>`, t: esc(s.name), sub: offline(s.id) ? t("offline_short") : count("songs", s.n), a, v: s.id, on: value === s.id }))] }; };
const scopeBase = ACT.scope;
ACT.scope = v => { S.fly = []; scopeBase(v); };

function deskLibrary(tab) {
  const n = S.lib.src === "all" ? total() : src(S.lib.src).n, key = sortKey(tab), title = t(tab === "catalogo" ? "dk_catalog" : "lib_" + tab);
  const sub = S.demo === "empty" || !S.sources.length ? t("lib_empty_sub") : S.lib.src === "all" ? `${count("songs", n)} ${count("from_sources", S.sources.length)}` : `${count("songs", n)} ${t("in_x", src(S.lib.src).name)}`;
  if (S.demo === "empty" || !S.sources.length) return page(head(title, sub) + emptyLibrary());
  if (S.sel.scope === "albumes") S.sel.ids = new Set([...S.sel.ids].filter(id => inFilter(album(id))));
  const { body, split } = S.demo === "loading" ? { body: ["canciones", "carpetas"].includes(tab) ? skRows(16) : skGrid(18) } : LIBRARY_DESK[tab]();
  const list = tab === "canciones", plays = list && S.demo !== "loading" && LISTS.canciones?.songs.length;
  const right = plays ? btn(t("play_all"), "playlist-all", "canciones", { icon: "play", kind: "small" }) + btn(t("shuffle"), "shuffle-all", "canciones", { icon: "shuffle", kind: "sec small" }) : tab === "playlists" ? btn(t("import"), "dialog", "importar", { kind: "sec small", icon: "link" }) + btn(t("new_playlist"), "dialog", "playlist-nueva", { kind: "small", icon: "plus" }) : ["albumes", "artistas"].includes(tab) ? btn(t("shuffle"), "shuffleeverything", undefined, { icon: "shuffle", kind: "sec small" }) : "";
  const quick = ["playlists", "catalogo"].includes(tab) ? "" : `<div class="dcmd">${selecting() ? selectionBar() : `${sourcePick(S.lib.src, "filter")}${tab === "carpetas" ? "" : `<button class="pick icon${filterCount() ? " on" : ""}" ${act("fly", "filtrar")} aria-haspopup="dialog" aria-label="${esc(t(filterCount() ? "filters_on" : "filter"))}">${ic("filter", 15)}<span>${t("filter")}</span>${filterCount() ? `<em>${filterCount()}</em>` : ""}</button>${S.lib.q !== "all" ? `<button class="fchip" aria-pressed="true" ${act("setq", "all")} aria-label="${esc(t("remove_filter", t("q_" + S.lib.q)))}">${t("q_" + S.lib.q)}${ic("x", 12)}</button>` : ""}${S.lib.offline ? `<button class="fchip" aria-pressed="true" ${act("setoffline")} aria-label="${esc(t("remove_filter", t("offline_ready")))}">${t("offline_ready")}${ic("x", 12)}</button>` : ""}`}<span class="grow"></span>${key ? `<button class="pick wide" ${act("fly", "ordenar", `data-p='{"key":"${key}"}'`)} aria-haspopup="menu" aria-label="${esc(t("sort_by") + ": " + t("sort_" + sortNow(key)))}"><span>${t("by_x", lower(t("sort_" + sortNow(key))))}</span>${ic("down", 13)}</button>` : ""}${tab === "albumes" ? views("albumes", [["grid", "grid", "dk_grid"], ["list", "rows", "dk_list"]]) : tab === "artistas" ? views("artistas", [["split", "side", "dk_split"], ["grid", "grid", "dk_grid"]]) : ""}${list ? denseButton() : ""}`}</div>`;
  return `<div class="libtop">${head(title, sub, right)}${quick}${S.demo === "error" && tab !== "catalogo" ? nasBanner() : ""}</div>${split ? `<div class="libbody">${body}</div>` : `<div class="libbody"><div class="scr" data-scroll="main:${S.at}" tabindex="-1"><div class="inner">${body}</div></div></div>`}`;
}
const LIBRARY_DESK = {
  albumes() {
    const list = sortedAlbums(), by = S.lib.albums, letter = a => initial(by === "title" ? a.t : a.a);
    if (!list.length) return { body: nothingMatches() };
    if (S.desk.view.albumes === "list") return { body: albumTable(list, letter) };
    return { body: `<div class="tiles" data-rove="grid" data-tiles="albumes">${list.map(a => albumTile(a, { scope: "albumes", sub: tileMeta(a) }).replace("data-tile ", `data-tile data-letter="${letter(a)}" `)).join("")}</div>` };
  },
  artistas() {
    if (S.desk.view.artistas === "grid") { const { body } = LIBRARY.artistas(); return { body }; }
    const list = artistList();
    return list.length ? { split: true, body: artistSplit(list, list[0]) } : { body: nothingMatches() };
  },
  canciones() {
    const list = sortedSongs(), [by] = S.lib.songs;
    if (!list.length) return { body: nothingMatches() };
    const letter = s => initial(by === "artist" ? album(s[0]).a : by === "album" ? album(s[0]).t : songOf(s).t);
    return { body: deskTable("canciones", list, { kind: "lib", from: { k: "library" }, letter }) + `<p class="foot center">${t("long_lists")}</p>` };
  },
  playlists: () => ({ body: playlistTiles() }), carpetas: () => ({ body: folders() }), catalogo: () => ({ body: tidalCatalog() }),
};
LIB_TABS.forEach(p => onDesk(p, () => deskLibrary(p)));

/** Los álbumes en lista: las mismas portadas, una por fila, con columnas que se ordenan. */
function albumTable(list, letter) {
  const { list: cols, grid } = fitCols(["artist", "year", "genre", "tracks", "quality", "src", "added", "time"], room(), { first: S.desk.dense ? 26 : 38, last: 28 });
  const cell = { artist: a => `<button class="cell" ${act("go", "artista", `data-id="${esc(a.a)}"`)}>${esc(a.a)}</button>`, year: a => a.y, genre: a => `<span class="cut">${esc(a.genre)}</span>`, tracks: a => a.tr.length, quality: a => quality(a), src: a => srcDots(a.src), added: a => `<span class="cut">${ago(a.added)}</span>`, time: a => minutesOf(artAlbum(a.id)) };
  const sort = k => ["artist", "title", "year", "added"].includes(k) ? act("sort", k, `data-k="albums"`) : "", by = S.lib.albums;
  return `<div class="dt k-albs${S.desk.dense ? "" : " roomy"}" style="--c:${grid}" role="grid" aria-label="${esc(t("lib_albumes"))}" aria-multiselectable="true"><div class="dth" role="row"><span role="columnheader" class="d1"><span class="vh">${t("col_cover")}</span></span>${headCell("title", t("sort_album"), sort("title"), by === "title", 1)}${cols.map(k => headCell(k, t(ALB_COLS[k]), sort(k), by === k, ["added", "year"].includes(k) ? -1 : 1)).join("")}<span class="dx" role="columnheader"><span class="vh">${t("more_options")}</span></span></div><div role="rowgroup" data-rove="grid">${list.map(a => `<div class="dr" role="row" data-tile data-letter="${letter(a)}" data-ctx="album" data-id="${a.id}" data-scope="albumes" data-key="${a.id}" aria-selected="${selected("albumes", a.id)}"><span class="d1" role="gridcell">${cv(a.id, S.desk.dense ? 26 : 38, 3)}${ib("play", t("play_x", a.t), "playalbum", a.id, { kind: "over", size: 13 })}</span><span class="dt1" role="gridcell"><button class="name cut" ${act("go", "album", `data-id="${a.id}"`)}>${esc(a.t)}</button></span>${cols.map(k => `<span class="dc num${NUMERIC.includes(k) || k === "tracks" ? " nr" : ""}" role="gridcell">${cell[k](a)}</span>`).join("")}<span class="dx" role="gridcell">${ib("more", t("more_x", a.t), "ctx", undefined, { kind: "plain small", size: 15 })}</span></div>`).join("")}</div></div>`;
}

const artistList = () => { const list = artists().filter(x => albumsBy(x).some(inFilter)), songs = x => artistSongs(x).length; return S.lib.artists === "songs" ? list.sort((x, y) => songs(y) - songs(x)) : list; };
/** Los artistas a la izquierda y, al lado, la discografía del elegido con sus canciones. */
function artistSplit(list, id) {
  return `<div class="dsplit"><div class="ylist alist" data-scroll="alist" data-rove="y" role="navigation" aria-label="${esc(t("lib_artistas"))}">${list.map(x => `<button class="dir" ${act("go", "artista", `data-id="${esc(x)}"`)} data-ctx="artist" data-id="${esc(x)}" data-letter="${initial(x)}"${x === id ? ` aria-current="page"` : ""}>${avatar(x, 32)}<span class="tx"><b>${esc(x)}</b><span>${count("albums", albumsBy(x).length)}</span></span></button>`).join("")}</div><div class="scr" data-scroll="main:${S.at}" tabindex="-1"><div class="inner">${artistBody(id, room() - 196)}</div></div></div>`;
}
function artistBody(id, space) {
  const list = albumsBy(id), songs = artistSongs(id), guest = id === "Gustavo Cerati" ? [album("animal")] : id === "Marea Alta" ? [album("atlas")] : [], art1 = space > 560 ? 140 : 80;
  let from = 0;
  return `<div class="ahead">${avatar(id, 72)}<div class="tx"><h1>${esc(id)}</h1><p>${count("albums", list.length)} · ${count("songs", songs.length)} · ${minutesOf(songs)}</p></div>${playButtons("playartist", "shuffleartist", id, ib("more", t("more_x", id), "ctxartist", id))}</div>
${list.map(a => { const slice = [from, from += a.tr.length]; return `<section class="ablock" style="--art:${art1}px"><button class="cvb" ${act("go", "album", `data-id="${a.id}"`)} aria-label="${esc(a.t)}" data-ctx="album" data-id="${a.id}"><span class="cv">${art(a.id)}</span></button><div class="abody"><div class="abh"><button class="link" ${act("go", "album", `data-id="${a.id}"`)}><span class="cut">${esc(a.t)}</span></button><span class="num">${a.y} · ${quality(a)}</span>${srcDots(a.src)}${ib("play", t("play_x", a.t), "playalbum", a.id, { kind: "plain small", size: 14 })}</div>${deskTable("artist:" + id, songs, { kind: "alb", heads: false, from: { k: "artist", name: id }, usual: a.q, slice, cols: ["time"], space, tight: true })}</div></section>`; }).join("")}
${guest.length ? `${section(t("appears_on"))}<div class="tiles" data-rove="grid">${guest.map(a => albumTile(a, { sub: tileMeta(a) })).join("")}</div>` : ""}`;
}
onDesk("artista", ({ id }, old) => {
  if (S.demo === "loading") return page(`<div class="ahead">${sk(72, 72, 36)}<div class="col grow">${sk("40%", 20)}${sk("25%", 12)}</div></div>${skRows(12)}`);
  const list = artistList();
  if (S.desk.view.artistas === "grid" || !list.includes(id)) return page(artistBody(id, room()));
  return `<div class="libbody">${artistSplit(list, id)}</div>`;
});

// ---------------------------------------------------------------- álbum y playlist

onDesk("album", ({ id }) => {
  const a = album(id), list = artAlbum(a.id), more = albumsBy(a.a).filter(x => x !== a);
  if (S.demo === "loading") return page(`<div class="dhero">${sk(148, 148, 6)}<div class="col grow">${sk("50%", 24)}${sk("30%", 13)}${sk("36%", 32, 4)}</div></div>${skRows(10)}`);
  const where = S.downloaded.has(a.id) || a.src[0] === "pc" ? ` · ${t(a.src[0] === "pc" ? "in_this_pc" : "n_downloaded", a.tr.filter((_, i) => isDown(a, i)).length, a.tr.length)}` : "";
  const beside = room() >= 940, aside = `<div class="dextra"><section><h2 class="glab">${t("copies")}</h2><div class="stack">${copyCards(a)}</div></section>${more.length ? `<section><h2 class="glab">${t("more_from", esc(a.a))}</h2><div class="stack">${more.slice(0, 3).map(x => `<button class="dir" ${act("go", "album", `data-id="${x.id}"`)}>${cv(x.id, 36, 4)}<span class="tx"><b>${esc(x.t)}</b><span class="num">${x.y} · ${quality(x)}</span></span></button>`).join("")}</div></section>` : ""}</div>`;
  return page(`${S.demo === "error" && a.src.some(offline) ? nasBanner() : ""}<div class="dhero"><span class="cv big">${art(a.id)}</span><div class="meta"><h1>${esc(a.t)}</h1><p class="num"><button class="link strong" ${act("go", "artista", `data-id="${esc(a.a)}"`)}>${esc(a.a)}</button> · ${a.y} · ${esc(a.genre)} · ${count("songs", a.tr.length)} · ${minutesOf(list)}</p>
<div class="row"><button class="from" ${act("dialog", "copias-album", `data-id="${a.id}"`)}>${playsFromText(a)}</button></div>${playButtons("playalbum", "shufflealbum", a.id, btn(t("download"), "albumdownload", a.id, { icon: "download", kind: "sec", more: a.src.includes("pc") || S.downloaded.has(a.id) ? "disabled" : "" }) + ib("more", t("more_x", a.t), "ctxalbum", a.id), true)}</div></div>
<div class="dwith${beside ? " beside" : ""}"><div class="tracks">${selecting() ? selectionBar() : ""}${deskTable("album:" + a.id, list, { kind: "alb", from: { k: "album", id: a.id }, usual: a.q, space: beside ? room() - 300 : room() })}<p class="foot">${t("added_x", t("days_ago", a.added))}${where}</p></div>${aside}</div>`);
});
ACT.albumdownload = v => { S.ctx = { songs: artAlbum(v) }; ACT.dialog("descargar", {}); };

const playlistBase = playlistPage;
playlistPage = function (p) {
  if (!DESK.on) return playlistBase(p);
  if (S.demo === "loading") return page(`<div class="dhero">${sk(148, 148, 6)}<div class="col grow">${sk("50%", 24)}${sk("30%", 13)}${sk("36%", 32, 4)}</div></div>${skRows(10)}`);
  const liked = p.id === "liked", mine = !p.readOnly && !liked, id = `data-id="${p.id}"`;
  const notices = (p.missing ? banner("warn", "info", t("pl_matched", p.n, matched(p)), t("pl_not_found", p.missing.length), link(t("pl_review"), "go", "revisar-coincidencias", { more: id })) : "") + (p.readOnly ? banner("ok", "lock", t("pl_readonly_title"), t("pl_readonly_body"), link(t("duplicate"), "duplicate", p.id)) : "") + (S.demo === "error" ? nasBanner() : "");
  const songs = p.songs.length ? deskTable("pl:" + p.id, p.songs, { from: { k: "playlist", id: p.id }, pins: p.pins, tidal: p.from === "tidal", drag: mine ? "playlist:" + p.id : false }) : emptyState(t("pl_empty"), t("pl_empty_body"), btn(t("pl_add_songs"), "dialog", "agregar-canciones", { icon: "plus", more: id }));
  const about = [p.desc && esc(L(p.desc)), count("songs", p.n), p.from && t("from_x", originName(p)), p.readOnly ? t("pl_readonly") : p.from && t("pl_imported", t("days_ago", 6))].filter(Boolean).join(" · ");
  return page(`<div class="dhero">${plArt(p, "big")}<div class="meta"><h1>${esc(plName(p))}</h1><p class="num">${about}</p>${p.n ? qualityMix(p.mix) : ""}
<div class="row">${playButtons("playlist", "shuffleplaylist", p.id, (mine ? btn(t("pl_add_songs"), "dialog", "agregar-canciones", { kind: "sec", icon: "plus", more: id }) + ib("edit", t("pl_edit"), "go", "playlist-editar", { more: id }) : "") + (p.from === "spotify" ? ib("refresh", t("upd_title"), "go", "actualizar-enlace", { more: id }) : "") + ib("more", t("more_x", plName(p)), "ctxplaylist", p.id))}</div></div></div>
${liked ? "" : `<button class="from rule" ${act("dialog", "regla-copias", id)}>${ic("copies", 15)}<span>${t("pl_rule")}: <b>${t("cr_" + (p.rule || "settings"))}</b></span>${ic("chev", 13)}</button>`}${notices}<div class="tracks">${selecting() ? selectionBar() : ""}${songs}${p.n > p.songs.length ? `<p class="foot">${t("sample_of", p.songs.length, p.n)}</p>` : ""}</div>`);
};

// ---------------------------------------------------------------- Inicio, Buscar y Fuentes

onDesk("inicio", (e, old) => {
  if (S.demo === "empty" || !S.sources.length || S.demo === "loading") return old(e);
  const [k, text] = statusLine(), heard = HISTORY.flatMap(([, rows]) => rows).slice(0, 6), a = ALBUMS[0];
  const resume = !S.now && !S.fresh ? `<button class="card resume" ${act("resume")}>${cv(a.id, 48, 4)}<span class="tx"><b>${esc(a.tr[1])}</b><span>${t("resume_title")} · ${esc(a.a)} · ${t("track_of", 2, a.tr.length)}</span></span><i class="pp">${ic("play", 18)}</i></button>` : "";
  const all = (label, p) => link(t("see_all"), "go", p, { icon: "chev", more: `aria-label="${esc(t("see_all_of", label))}"` });
  return page(`${head(greeting(), `<span class="status"><i class="st ${k}"></i>${text}${k === "ok" ? " · " + t("new_albums", 3) : ""}</span>`, S.fresh ? "" : btn(t("st_shuffle"), "shuffleeverything", undefined, { icon: "shuffle", kind: "sec small" }))}${S.demo === "error" ? nasBanner() : ""}${finishCard()}${resume}
<div class="dhome"><section class="listening">${section(t("keep_listening"), all(t("keep_listening"), "historial"))}${S.fresh ? `<p class="hint">${t("history_empty_body")}</p>` : `<div class="quick">${byPlayed().slice(0, 9).map(x => `<div class="qk" data-ctx="album" data-id="${x.id}"><button class="open" ${act("go", "album", `data-id="${x.id}"`)}>${cv(x.id, 48, 4)}<span class="tx"><b>${esc(x.t)}</b><span>${esc(x.a)}</span></span></button>${ib("play", t("play_x", x.t), "playalbum", x.id, { kind: "playover", size: 14 })}</div>`).join("")}</div>`}</section>
<section class="lib">${section(t("your_library"), link(t("sources"), "go", "fuentes", { icon: "chev" }))}<button class="card libc" ${act("go", "fuentes")} aria-label="${esc(count("songs", total()) + ", " + t("sources"))}">${cloud("home", { names: true })}<span class="tx"><b class="num">${count("songs", total())}</b>${sharedCount() ? `<span class="num">${t("dk_shared", sharedCount())}</span>` : ""}</span></button></section></div>
${shelf(t("recently_added"), byAdded().slice(0, 8), "agregados")}${S.fresh ? "" : `<section class="shelfw">${section(t("dk_heard"), all(t("dk_heard"), "historial"))}${deskTable("home", heard.map(r => [r[0], r[1]]), { heads: false, from: { k: "history" }, extra: heard.map(r => r[2]) })}</section>${shelf(t("rediscover"), forgotten().slice(0, 8), "redescubrir")}`}`, "home");
});

/** El historial en una sola tabla, con el día como separador. */
onDesk("historial", (e, old) => {
  if (!S.set.history || nothingYet() || S.demo === "loading") return old(e);
  const rows = HISTORY.flatMap(([, list]) => list), groups = {};
  let n = 0; for (const [day, list] of HISTORY) { groups[n] = t("day_" + day); n += list.length; }
  return deskPage(t("history"), t("history_sub"), deskTable("hist", rows.map(r => [r[0], r[1]]), { from: { k: "history" }, extra: rows.map(r => r[2]), groups }) + `<p class="foot">${t("history_foot")}</p>`, btn(t("clear_history"), "dialog", "borrar-historial", { kind: "sec small", icon: "trash" }));
});

onDesk("buscar", (e, old) => {
  const q = S.search.q.trim(), r = results(), top = S.demo === "empty" || !S.sources.length ? "" : `<div class="dcmd">${sourcePick(S.search.scope, "scope")}</div>`;
  if (!q || r.none || S.demo === "loading") { const html = old(e), at = html.indexOf('<div class="libbody">'); return `<div class="libtop">${head(q ? t("dk_results", esc(q)) : t("tab_search"), q ? "" : t("dk_search_where"))}${q ? top : ""}</div>${html.slice(at)}`; }
  const all = (n, k, max) => n > max ? link(t("see_all_n", n), "go", "buscar-todo", { more: `data-id="${k}"`, icon: "chev" }) : "", side = room() >= 600, rest = r.ar.filter(x => !(r.top?.[0] === "artist" && r.top[1] === x));
  const few = rest.length || r.al.length > 2 ? [] : r.al.filter(a => !(r.top?.[0] === "album" && r.top[1] === a.id));
  return `<div class="libtop">${head(t("dk_results", esc(q)), [r.ar.length && count("dk_artists", r.ar.length), r.al.length && count("albums", r.al.length), r.so.length && count("songs", r.so.length)].filter(Boolean).join(" · "))}${top}${S.demo === "error" ? nasBanner() : ""}</div><div class="libbody"><div class="scr" data-scroll="main:${S.at}" tabindex="-1"><div class="inner">
<div class="dfound${side ? "" : " one"}">${r.top ? `<section><h2 class="glab">${t("top_result")}</h2>${topResult(r.top)}</section>` : ""}${rest.length ? `<section><h2 class="glab">${t("lib_artistas")}</h2><div class="stack">${rest.slice(0, 2).map(artistRow).join("")}</div></section>` : few.length ? `<section><h2 class="glab">${t("lib_albumes")}</h2><div class="stack">${few.map(a => `<button class="dir" ${act("go", "album", `data-id="${a.id}"`)} data-ctx="album" data-id="${a.id}">${cv(a.id, 36, 4)}<span class="tx"><b>${esc(a.t)}</b><span class="num">${esc(a.a)} · ${a.y} · ${quality(a)}</span></span>${ic("chev", 14)}</button>`).join("")}</div></section>` : ""}</div>
${r.so.length ? `${section(t("lib_canciones"), all(r.so.length, "songs", 8))}${deskTable("search", r.so.slice(0, 8), { from: { k: "search", name: q } })}` : ""}
${r.al.length && !few.length ? `${section(t("lib_albumes"), all(r.al.length, "albums", 6))}<div class="shelf" data-rove="grid">${r.al.slice(0, 8).map(a => albumTile(a, { sub: tileMeta(a) })).join("")}</div>` : ""}
${S.demo === "error" && ["all", "tidal"].includes(S.search.scope) ? tidalDown() : r.cat.length ? `${section(t("search_tidal"), `<span class="hint">${t("search_tidal_note")}</span>`)}<div class="shelf" data-rove="grid">${r.cat.map(catalogTile).join("")}</div>` : ""}</div></div></div>`;
});

onDesk("fuentes", (e, old) => {
  const list = [...S.sources].sort((a, b) => sourceState(b)[2] - sourceState(a)[2]);
  if (S.demo === "empty" || !list.length) return old(e);
  const scan = S.demo === "loading" ? "nas" : "", place = room() >= 800;
  return deskPage(t("sources"), t("src_counts", total(), sharedCount()), `${S.demo === "error" ? dropboxBanner() + nasBanner() : ""}<div class="card srccloud">${cloud("full", { names: true, scan })}<div class="tx"><b class="num">${count("songs", total())}</b><p>${t("overlap_note")}</p>${scan ? `<span class="scanline"><b>${t("status_updating", "NAS", 62)}</b><span class="num">${t("reading_n", 801, 1292)}</span><span class="load"><i style="width:62%"></i></span></span>` : ""}</div></div>
<div class="dt k-src${place ? "" : " noplace"}" role="group" aria-label="${esc(t("sources"))}"><div class="dth"><span class="d1"></span><span>${t("dk_col_source")}</span><span>${t("dk_col_kind")}</span>${place ? `<span>${t("location")}</span>` : ""}<span class="nr">${t("songs")}</span><span>${t("dk_col_state")}</span><span></span></div>${list.map(s => { const [k, text] = sourceState(s); return `<button class="dr" ${act("go", "fuente", `data-id="${s.id}" data-ctx="source"`)}><span class="d1" style="color:${srcColor(s.id)}">${ic(KINDS[s.kind].icon, 18)}</span><b class="cut">${esc(s.name)}</b><span class="dc cut">${kindGroup(s.kind)}</span>${place ? `<span class="dc mono cut">${esc(s.at)}</span>` : ""}<span class="dc num nr">${num(s.n)}</span><span class="dc st1"><i class="st ${k}"></i><span class="cut">${text}</span></span>${ic("chev", 14)}</button>`; }).join("")}</div>`,
  btn(t("dk_update"), "note", "updating_all", { kind: "sec small", icon: "refresh" }) + btn(t("add_source"), "dialog", "agregar-fuente", { icon: "plus", kind: "small" }));
});

// ---------------------------------------------------------------- lo que era «Tú»: páginas sueltas y Ajustes

const crumbs = (title, to) => to ? `<nav class="crumbs"><button ${act("go", to[0])}>${to[1]}</button>${ic("chev", 14)}<b class="cut" aria-current="page">${title}</b></nav>` : "";
const deskPage = (title, sub, body, right = "", to = null) => page(crumbs(title, to) + head(title, sub, right) + body);
const youBase = you;
you = function (key, title, sub, body, right = "", backTo = null) {
  if (!DESK.on) return youBase(key, title, sub, body, right, backTo);
  if (["fuentes", "descargas", "historial"].includes(key)) return deskPage(title, sub, body, right, backTo);
  const q = S.setq.trim(), html = q ? youBase(key, title, sub, body, right, backTo) : "";
  const found = q && html.slice(html.indexOf('<header class="head">'), html.lastIndexOf("</div></div></div>"));
  const nav = ([id, icon, label]) => `<button class="dn" ${act("go", pageOfSetting(id))}${key === id && !q ? ` aria-current="page"` : ""}>${ic(icon, 16)}<span class="cut">${t(label)}</span></button>`;
  return `<div class="you dset"><div class="ylist" data-scroll="ylist"><h2 class="dst">${t("settings")}</h2>${searchField("setq", t("set_search"), S.setq, "clearsetq")}<div data-rove="y">${SETTINGS.map(nav).join("")}</div><button class="profile" ${act("dialog", "perfil")}>${ic("user", 16)}<span class="cut"><b>${t("profile_" + S.profile)}</b></span>${ic("chev", 14)}</button></div>
<div class="scr ydetail" data-scroll="main:${S.at}" tabindex="-1"><div class="inner">${q ? found : crumbs(title, backTo) + head(title, sub, right) + body}</div></div></div>`;
};
/** Ajustes sin una sección elegida: todas, con lo que tienen puesto. */
onDesk("tu", () => you("tu", t("settings"), "", group("", SETTINGS.map(([id, icon, label, note]) => rowGo(t(label), { "ajustes-sonido": `${esc(outShort(output()))} · EQ ${lower(t(snd().eq.on ? "on" : "off"))}`, "ajustes-apariencia": `${t("c_theme_" + S.theme)} · ${choiceLabel("lang")}` }[id] || t(note), "go", pageOfSetting(id), { icon })))));

const DESK_KEYS = [["sc_nav", [["Ctrl", "B"], "dk_slim"], [["Ctrl", "N"], "new_playlist"], [["F10"], "dk_menus"]], ["sc_lists", [["A–Z"], "dk_letter"], [["Shift", "←", "→"], "dk_colkeys"]]];
const shortcutsBase = DIALOG.atajos;
DIALOG.atajos = d => {
  if (!DESK.on) return shortcutsBase(d);
  const old = SHORTCUTS.map(s => [...s]), nav = SHORTCUTS[1];
  SHORTCUTS.forEach(s => s.push(...(DESK_KEYS.find(x => x[0] === s[0]) || []).slice(1)));
  nav.forEach((r, i) => { if (r[1] === "sc_tabs") nav[i] = [r[0], "dk_tabs"]; if (r[1] === "sc_queue") nav[i] = [r[0], "dk_panel"]; });
  const out = shortcutsBase(d);
  old.forEach((s, i) => { SHORTCUTS[i].length = 0; SHORTCUTS[i].push(...s); });
  return out;
};

// ---------------------------------------------------------------- dibujo, teclado y mouse

const PARTS = { "#title": deskTitle, "#pane": deskPane, "#mini": deskBar, "#dock": deskPanel, "#player": html => html && deskPlaying(html) };
const paintBase = paint, drawBase = draw, goBase = go;
paint = function (id, html) {
  if (!DESK.on) return paintBase(id, html);
  DESK.painting = true;   // devolver el foco al buscador no lo abre de nuevo
  try { return paintBase(id, PARTS[id] ? PARTS[id](html) : html); } finally { DESK.painting = false; }
};
draw = function () {
  const win = $("#win"), on = DESK.on;
  for (const [k, v] of Object.entries({ dsk: on, slim: on && slim(), panel: on && panelOpen() && wide() && !S.player, over1: on && panelOpen() && !wide(), big: on && winW() >= 1500, nostat: on && !S.desk.status, playing: on && !!S.player && !S.setup, insetup: on && !!S.setup, dense: on && S.desk.dense })) win.classList.toggle(k, v);
  drawBase();
  if (on) { $("#mini").inert = !!S.dialog; $("#pane").inert = !!S.dialog || !!S.player; }
};
go = function (p, params) {
  if (DESK.on) { S.desk.find = false; if (document.activeElement?.id === "q") document.activeElement.blur(); }   // el teclado sigue en la página, no en el buscador
  return goBase(p, params);
};

/** Lo que el diseño agrega al índice: solo se ve con él puesto. */
const DESK_SCREENS = () => { const menu = k => () => { go("inicio"); S.after = () => { const b = $(`#title [data-v="menu-${k}"]`); if (b) { run(b); return; } S.after = () => run($(`#fly [data-v="menu-${k}"]`)); run($('#title [data-v="menu-todo"]')); }; }, side = tab => () => { go("albumes"); S.desk.tab = tab; S.desk.panel = true; };
  return ["g_desk", ["buscador", () => { go("inicio"); S.search.q = "los faros"; S.after = openFind; }, ["loading", "empty"]], ["buscador-recientes", () => { go("inicio"); S.after = openFind; }], ...MENUS.map(k => ["menu-" + k, menu(k)]), ["columnas", touch(at("canciones"), '#main [data-v="columnas"]')], ["canciones-comoda", () => { go("canciones"); S.desk.dense = false; }], ["albumes-lista", () => { go("albumes"); S.desk.view.albumes = "list"; }], ["artistas-cuadricula", () => { go("artistas"); S.desk.view.artistas = "grid"; }], ["panel-letra", side("letra")], ["panel-ruta", side("ruta")], ["panel-cerrado", () => { go("canciones"); S.desk.panel = false; }]]; };
DESK.set = v => {
  const on = v === "escritorio";
  if (on === DESK.on) return;
  DESK.on = on;
  if (on) { const g = DESK_SCREENS(); SCREENS.push(g); FLAT.push(...g.slice(1)); }
  else { const own = SCREENS.pop().slice(1).map(x => x[0]); FLAT.length -= own.length; if (own.includes(TOOL.now)) TOOL.now = here().p; }
  const sound = FLAT.find(x => x[0] === "sonido");   // en Reproduciendo, la salida está en el reproductor de abajo
  if (on) { DESK.sound = sound[1]; sound[1] = touch(playing("reproduciendo"), '#mini [data-v="sonido"]'); } else sound[1] = DESK.sound;
  Object.assign(S, { fly: [], dock: false }); S.desk.find = false;
  for (const k of Object.keys(painted)) painted[k] = null;
};

const openFind = () => { quiet(() => $("#q").focus()); S.desk.find = true; draw(); };

function deskKeys(ev) {
  const e = document.activeElement, k = ev.key, ctrl = ev.ctrlKey || ev.metaKey;
  if (!DESK.on || !(e === document.body || $("#stage").contains(e)) || S.shell || S.setup) return;
  const doIt = f => { ev.preventDefault(); ev.stopImmediatePropagation(); f(); draw(); };
  const menu = S.fly.length === 1 && MENUS.findIndex(m => S.fly[0].k === "menu-" + m);
  if (S.fly.length === 1 && menu >= 0 && (k === "ArrowLeft" || k === "ArrowRight" && !e.matches('[data-a="submenu"]'))) return doIt(() => run($(`#title [data-v="menu-${MENUS[(menu + (k === "ArrowRight" ? 1 : MENUS.length - 1)) % MENUS.length]}"]`) || e));
  if (S.dialog || S.fly.length) return;
  if (ctrl) {
    const f = { f: () => { quiet(() => $("#q").focus()); S.desk.find = true; }, j: () => { if (S.player) ACT.panel("cola"); else ACT.dock(); }, b: () => MENU_DO.slim(), n: () => ACT.dialog("playlist-nueva", {}), ",": () => go("tu"), 1: () => go("inicio"), 2: () => go("albumes"), 3: () => go("artistas"), 4: () => go("canciones") }[k.toLowerCase()];
    if (f) { doIt(f); if (k.toLowerCase() === "f") $("#q").select(); }
    return;
  }
  if (k === "F10" && !ev.shiftKey) return doIt(() => run($("#title .mb, #title [data-v='menu-todo']")));
  const items = [...document.querySelectorAll(".finder button")].filter(b => b.closest("[data-rove]"));
  if (e.id === "q") {
    if (k === "Enter") return doIt(() => ACT.findall());
    if (k === "Escape") return doIt(() => { if (S.desk.find) S.desk.find = false; else e.blur(); });
    if (k === "ArrowDown" && items.length) { ev.preventDefault(); ev.stopImmediatePropagation(); items[0].focus(); }
    return;
  }
  if (e.closest(".finder")) { if (k === "Escape") return doIt(() => { S.desk.find = false; quiet(() => $("#q").focus()); }); if (k === "ArrowUp" && e === items[0]) { ev.preventDefault(); ev.stopImmediatePropagation(); $("#q").focus(); } return; }
  const col = e.dataset?.colkey;
  if (col && ev.shiftKey && (k === "ArrowLeft" || k === "ArrowRight") && DCOLS[col] && e.closest('.dth[data-ctx="cols"]')) return doIt(() => { S.desk.widths[col] = Math.max(44, Math.min(360, e.closest(".dc").offsetWidth + (k === "ArrowRight" ? 12 : -12))); });
  // Una letra lleva a la primera fila que empieza con ella, como en el Explorador.
  if (/^[\p{L}\p{N}]$/u.test(k) && !ev.altKey && e.closest?.("#main [data-row],#main [data-tile],#main .alist")) {
    const list = [...e.closest("[data-rove]").querySelectorAll("[data-letter]")], from = list.indexOf(e.closest("[data-letter]")), wantd = initial(k), to = [...list.slice(from + 1), ...list.slice(0, from + 1)].find(x => x.dataset.letter === wantd);
    if (to) { ev.preventDefault(); ev.stopImmediatePropagation(); (to.matches("[data-tile]") ? to.querySelector(".name") : to).focus(); to.scrollIntoView({ block: "center" }); }
  }
}
const quiet = f => { DESK.painting = true; f(); DESK.painting = false; };

/** Ajustar columnas arrastrando el borde del encabezado: lo que gana una lo pierde la de al lado. */
let sizing = null;
function deskEvents() {
  const stage = $("#stage"), open = v => { S.desk.find = v; draw(); };
  document.addEventListener("keydown", deskKeys, true);
  stage.addEventListener("focusin", ev => { if (DESK.on && !DESK.painting) { if (ev.target.id === "q" && !S.desk.find) open(true); else if (S.desk.find && !ev.target.closest(".dsearch")) open(false); } });
  stage.addEventListener("input", ev => { if (DESK.on && ev.target.id === "q") S.desk.find = true; }, true);
  document.addEventListener("pointerdown", ev => {
    if (!DESK.on) return;
    if (S.desk.find && !ev.target.closest(".dsearch")) { document.activeElement?.id === "q" && document.activeElement.blur(); open(false); }
    if (S.fly.length || S.dialog) return;
    const grip = ev.target.closest(".colsize");
    if (!grip) return;
    const table = grip.closest(".dt"), grips = [...table.querySelectorAll(".dth .colsize")], names = grips.map(x => x.dataset.col), n = names.indexOf(grip.dataset.col);
    const width = i => grips[i].parentElement.offsetWidth;
    ev.preventDefault(); ev.stopPropagation();
    sizing = { table, x: ev.clientX, z: scale(), right: names[n], left: names[n - 1], w: width(n), l: n ? width(n - 1) : 0, at: n };
  }, true);
  addEventListener("pointermove", ev => {
    if (sizing) {
      const { left, right, w, l, x, z, table, at: n } = sizing, d = Math.max(left ? 44 - l : -160, Math.min(w - 44, (ev.clientX - x) / z));
      S.desk.widths[right] = Math.round(w - d); if (left) S.desk.widths[left] = Math.round(l + d);
      const grid = table.style.getPropertyValue("--c").trim().match(/minmax\([^)]*\)|\S+/g);
      grid[2 + n] = S.desk.widths[right] + "px"; if (left) grid[1 + n] = S.desk.widths[left] + "px";
      table.style.setProperty("--c", grid.join(" "));
      return;
    }
    // Con un menú de la barra abierto, pasar por otro lo abre.
    if (DESK.on && S.fly.length && MENUS.some(m => S.fly[0].k === "menu-" + m)) { const b = document.elementsFromPoint(ev.clientX, ev.clientY).find(x => x.matches?.(".mb")); if (b && b.dataset.v !== S.fly[0].k) run(b); }
  });
  addEventListener("pointerup", () => { if (sizing) { sizing = null; painted["#main"] = null; draw(); } });
}
