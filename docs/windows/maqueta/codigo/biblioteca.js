// Mi música y Streaming: álbumes, artistas, canciones, playlists, carpetas y catálogo, con filtros, orden, vistas y selección; y cada álbum y artista.

const filterCount = () => (S.lib.q !== "all" ? 1 : 0) + (S.lib.offline ? 1 : 0);
const sortKey = p => ({ albumes: "albums", artistas: "artists", canciones: "songs" })[p];
const sortNow = key => key === "songs" ? S.lib.songs[0] : S.lib[key];
const SORTS = { albums: ["artist", "title", "year", "added"], artists: ["name", "songs"], songs: ["title", "artist", "album", "added", "quality", "time"] };
const initial = text => { const c = text.normalize("NFD").replace(/[^A-Za-z0-9]/g, "").charAt(0).toUpperCase(); return /[A-Z]/.test(c) ? c : "#"; };

function sortedSongs(part) {
  const [by, dir] = S.lib.songs, n = s => String(s.i).padStart(2, "0");
  const val = { title: s => s.t, artist: s => s.a.a + s.a.y + n(s), album: s => s.a.t + n(s), year: s => s.a.y, genre: s => (s.a.genre || "") + s.a.t + n(s), quality: s => kbps(s.a), added: s => s.a.added, played: s => s.a.played, time: s => s.d }[by];
  return allSongs().map(songOf).filter(s => inFilter(s.a, part)).sort((x, y) => dir * (typeof val(x) === "number" ? val(x) - val(y) : val(x).localeCompare(val(y)))).map(s => [s.a.id, s.i]);
}
const sortedAlbums = part => owned().filter(a => inFilter(a, part)).sort((x, y) => ({ artist: x.a.localeCompare(y.a) || x.y - y.y, title: x.t.localeCompare(y.t), year: y.y - x.y, added: x.added - y.added })[S.lib.albums]);

const nothingMatches = part => {
  const where = part === "streaming" ? tidalSource().name : S.lib.src !== "all" ? src(S.lib.src).name : t(hasStreaming() ? "lib_mine" : "your_library_lc");
  const what = S.lib.offline && S.lib.q === "all" ? t("nothing_offline", where) : t("nothing_quality", t("q_" + S.lib.q), where);
  return emptyState(t("nothing_title"), what, btn(t("show_all"), "clearfilters", undefined, { kind: "sec" }));
};

/** La barra que reemplaza a los filtros mientras hay varias cosas elegidas. */
const selectionBar = () => {
  const n = S.sel.ids.size;
  return `<div class="selbar" role="toolbar" aria-label="${esc(t("selection"))}"><b>${count("selected", n)}</b>${btn(t("play"), "selplay", undefined, { icon: "play", kind: "small" })}${btn(t("play_next"), "selnext", undefined, { tip: t("play_next"), kind: "sec small", icon: "next" })}${btn(t("add_queue"), "selqueue", undefined, { tip: t("add_queue"), kind: "sec small", icon: "queue" })}${btn(t("add_playlist"), "selplaylist", undefined, { tip: t("add_playlist"), kind: "sec small", icon: "plus" })}${btn(t("download"), "seldownload", undefined, { tip: t("download"), kind: "sec small", icon: "download" })}${ib("x", t("clear_selection"), "selclear", undefined, { kind: "plain", size: 16 })}</div>`;
};
const selecting = () => S.sel.ids.size > 1;

const views = (of, items) => `<div class="segm" role="radiogroup" aria-label="${esc(t("ui_view"))}" data-rove="x">${items.map(([v, icon, label]) => `<button role="radio" aria-checked="${S.ui.view[of] === v}" ${act("view", v, `data-of="${of}"`)} aria-label="${esc(t(label))}" data-tip="${esc(t(label))}">${ic(icon, 15)}</button>`).join("")}</div>`;
const denseButton = () => ib("rows", t(S.ui.dense ? "ui_dense_on" : "ui_dense_off"), "dense", undefined, { kind: "plain", size: 16, on: S.ui.dense });
const sourcePick = value => `<button class="pick" ${act("fly", "elegir-origen")} aria-haspopup="menu" aria-label="${esc(t("filter_source"))}: ${esc(value === "all" ? t("ui_all_sources") : src(value).name)}">${value === "all" ? "" : dot(value)}<span>${value === "all" ? t("ui_all_sources") : esc(src(value).name)}</span>${ic("down", 13)}</button>`;
/** Las fuentes de Mi música. Tidal no está: lo suyo se ve en Streaming. */
FLY["elegir-origen"] = () => { const value = S.lib.src, a = "filter"; return { label: t("filter_source"), items: [{ t: t("ui_all_sources"), sub: count("songs", total(ownSources())), a, v: "all", on: value === "all" }, ...ownSources().map(s => ({ art: `<i class="dot${offline(s.id) ? " off" : ""}"${offline(s.id) ? "" : ` style="background:${srcColor(s.id)}"`}></i>`, t: esc(s.name), sub: offline(s.id) ? t("offline_short") : count("songs", s.n), a, v: s.id, on: value === s.id }))] }; };

/** El filtro de calidad, con lo activo a la vista. */
const filterBar = () => `<button class="pick icon${filterCount() ? " on" : ""}" ${act("fly", "filtrar")} aria-haspopup="dialog" aria-label="${esc(t(filterCount() ? "filters_on" : "filter"))}">${ic("filter", 15)}<span>${t("filter")}</span>${filterCount() ? `<em>${filterCount()}</em>` : ""}</button>${S.lib.q !== "all" ? `<button class="fchip" aria-pressed="true" ${act("setq", "all")} aria-label="${esc(t("remove_filter", t("q_" + S.lib.q)))}">${t("q_" + S.lib.q)}${ic("x", 12)}</button>` : ""}${S.lib.offline ? `<button class="fchip" aria-pressed="true" ${act("setoffline")} aria-label="${esc(t("remove_filter", t("offline_ready")))}">${t("offline_ready")}${ic("x", 12)}</button>` : ""}`;
/** A la derecha de los filtros: el orden, la vista y las filas compactas. */
const orderBar = tab => { const key = sortKey(tab); return `${key ? `<button class="pick wide" ${act("fly", "ordenar", `data-p='{"key":"${key}"}'`)} aria-haspopup="menu" aria-label="${esc(t("sort_by") + ": " + t("sort_" + sortNow(key)))}"><span>${t("by_x", lower(t("sort_" + sortNow(key))))}</span>${ic("down", 13)}</button>` : ""}${["albumes", "playlists"].includes(tab) ? gridOrList(tab) : tab === "artistas" ? views("artistas", [["split", "side", "ui_split"], ["grid", "grid", "ui_grid"]]) : ""}${tab === "canciones" ? denseButton() : ""}`; };
/** El cuerpo de una parte: entero, o con su desplazamiento. */
const libBody = ({ body, split }) => split ? `<div class="libbody">${body}</div>` : `<div class="libbody"><div class="scr" data-scroll="main:${S.at}" tabindex="-1"><div class="inner">${body}</div></div></div>`;
const libLoading = tab => tab === "carpetas" || S.ui.view[tab] === "split" ? { split: true, body: skSplit(tab) } : { body: tab === "canciones" || S.ui.view[tab] === "list" ? skRows(16) : skGrid(18) };
/** Solo hay Tidal: lo propio todavía no tiene nada. */
const ownEmpty = () => emptyState(t("own_empty"), t("own_empty_body"), btn(t("add_source"), "dialog", "agregar-fuente", { icon: "plus" }));

function library(tab, e) {
  const own = ownSources(), n = S.demo === "empty" || !S.sources.length ? 0 : libraryCount(), key = sortKey(tab), title = t(tab === "catalogo" ? "ui_catalog" : "lib_" + tab);
  const sub = S.demo === "empty" || !S.sources.length ? t("lib_empty_sub") : tab === "playlists" ? `${count("pl_count", ownLists().length)} · ${count("songs", ownLists().reduce((n, p) => n + p.n, 0))}` : tab === "catalogo" ? t("td_card_note", t("min_ago", 12)) : S.lib.src === "all" ? `${count("songs", n)} ${count("from_sources", own.length)}` : `${count("songs", n)} ${t("in_x", src(S.lib.src).name)}`;
  if (S.demo === "empty" || !S.sources.length) return page(head(title, sub) + emptyLibrary());
  if (!own.length && FILTERED.includes(tab)) return page(head(title) + ownEmpty());
  if (S.sel.scope === "albumes") S.sel.ids = new Set([...S.sel.ids].filter(id => inFilter(album(id))));
  const content = S.demo === "loading" ? libLoading(tab) : LIBRARY[tab](e);
  const list = tab === "canciones", plays = list && S.demo !== "loading" && LISTS.canciones?.songs.length;
  const right = plays ? btn(t("play_all"), "playlist-all", "canciones", { icon: "play", kind: "small" }) + btn(t("shuffle"), "shuffle-all", "canciones", { icon: "shuffle", kind: "sec small" }) : tab === "playlists" ? btn(t("import"), "dialog", "importar", { kind: "sec small", icon: "link" }) + btn(t("new_playlist"), "dialog", "playlist-nueva", { kind: "small", icon: "plus" }) : tab === "catalogo" ? btn(t("td_quality_short"), "dialog", "calidad-tidal", { kind: "sec small", icon: "star" }) + btn(t("td_settings"), "go", "fuente", { kind: "sec small", icon: "gear", more: `data-id="tidal"` }) : ["albumes", "artistas"].includes(tab) ? btn(t("shuffle"), "shufflepart", "own", { icon: "shuffle", kind: "sec small" }) : "";
  const quick = tab === "catalogo" ? "" : `<div class="dcmd">${selecting() ? selectionBar() : `${tab === "playlists" ? `<span class="hint">${t(tidalSource() ? "pl_page_note_tidal" : "pl_page_note")}</span>` : sourcePick(S.lib.src)}${["carpetas", "playlists"].includes(tab) ? "" : filterBar()}<span class="grow"></span>${orderBar(tab)}`}</div>`;
  return `<div class="libtop">${head(title, sub, right)}${quick}${S.demo === "error" && tab !== "catalogo" ? nasBanner() : ""}</div>${libBody(content)}`;
}
/** Los álbumes, artistas y canciones se dibujan igual en Mi música y en Streaming (`part`). */
const LIBRARY = {
  albumes(e, part) {
    const scope = part ? part + "-albumes" : "albumes", list = sortedAlbums(part), by = S.lib.albums, letter = a => initial(by === "title" ? a.t : a.a);
    if (!list.length) return { body: nothingMatches(part) };
    if (S.ui.view.albumes === "list") return { body: albumTable(list, { scope, sort: true, letter, part }) };
    return { body: `<div class="tiles" data-rove="grid" data-tiles="${scope}">${list.map(a => albumTile(a, { scope, part, sub: tileMeta(a) + alsoMine(a, part, true) }).replace("data-tile ", `data-tile data-letter="${letter(a)}" `)).join("")}</div>` };
  },
  artistas(e, part) {
    const list = artistList(part);
    if (!list.length) return { body: nothingMatches(part) };
    return S.ui.view.artistas === "grid" ? { body: artistTiles(list, part) } : { split: true, body: artistSplit(list, list[0], part) };
  },
  canciones(e, part) {
    const list = sortedSongs(part), [by] = S.lib.songs;
    if (!list.length) return { body: nothingMatches(part) };
    const letter = s => initial(by === "artist" ? album(s[0]).a : by === "album" ? album(s[0]).t : songOf(s).t);
    return { body: songTable(part ? part + "-canciones" : "canciones", list, { kind: "lib", from: { k: part || "library" }, letter, part }) + `<p class="foot center">${t("long_lists")}</p>` };
  },
  playlists: () => ({ body: playlistsBody() }), carpetas: e => ({ split: true, body: folders(e) }), catalogo: () => ({ body: tidalCatalog() }),
};
LIB_TABS.forEach(p => { PAGES[p] = e => library(p, e); });

/**
 * Álbumes en lista, una fila cada uno. `groups` pone un título antes de la fila de ese número; `sort`, los encabezados que ordenan
 * la biblioteca; `extra`, columnas propias de quien la usa; `acts`, botones antes de ⋮; `part`, la parte de la biblioteca donde está.
 */
function albumTable(list, { cols = ["artist", "year", "genre", "tracks", "quality", "src", "added", "time"], scope = "", groups = {}, sort = false, extra = {}, acts, letter = a => initial(a.a), space = room(), part } = {}) {
  const size = S.ui.dense ? 26 : 38, { list: shown, grid } = fitCols(cols, space, { first: size, last: acts ? 60 : 28 });
  const cell = { artist: a => `<button class="cell" ${act("go", "artista", `data-id="${esc(a.a)}"${ofPart(part)}`)}>${esc(a.a)}</button>`, year: a => a.y, genre: a => `<span class="cut">${esc(a.genre)}</span>`, tracks: a => a.tr.length, quality: a => quality(a), src: a => srcDots(a.src), added: a => `<span class="cut">${ago(a.added)}</span>`, played: a => `<span class="cut">${ago(a.played)}</span>`, time: a => minutesOf(artAlbum(a.id)), ...extra };
  const by = S.lib.albums, key = k => sort && ["artist", "title", "year", "added"].includes(k) ? act("sort", k, `data-k="albums"`) : "", heading = (k, label) => headCell(k, label, key(k), by === k, ["added", "year"].includes(k) ? -1 : 1);
  const row = (a, n) => `${groups[n] ? `<h2 class="dgroup">${groups[n]}</h2>` : ""}<div class="dr" role="row" data-tile data-letter="${letter(a)}" data-ctx="album" data-id="${a.id}" data-scope="${scope}" data-key="${a.id}" aria-selected="${selected(scope, a.id)}"><span class="d1" role="gridcell">${cv(a.id, size, 3)}${ib("play", t("play_x", a.t), "playalbum", a.id, { kind: "over", size: 13 })}</span><span class="dt1" role="gridcell"><button class="name cut" ${act("go", "album", `data-id="${a.id}"${ofPart(part)}`)}>${esc(a.t)}</button>${alsoMine(a, part, space >= 980)}</span>${shown.map(k => `<span class="dc num${NUMERIC.includes(k) ? " nr" : ""}" role="gridcell">${cell[k](a)}</span>`).join("")}<span class="dx" role="gridcell">${acts ? acts(a) : ""}${ib("more", t("more_x", a.t), "ctx", undefined, { kind: "plain small", size: 15 })}</span></div>`;
  return `<div class="dt k-albs${S.ui.dense ? "" : " roomy"}" style="--c:${grid}" role="grid" aria-label="${esc(t("lib_albumes"))}" aria-multiselectable="${!!scope}"><div class="dth" role="row"><span role="columnheader" class="d1"><span class="vh">${t("col_cover")}</span></span>${heading("title", t("sort_album"))}${shown.map(k => heading(k, t(ALBUM_COLS[k]))).join("")}<span class="dx" role="columnheader"><span class="vh">${t("more_options")}</span></span></div><div role="rowgroup" data-rove="grid">${list.map(row).join("")}</div></div>`;
}
/** Álbumes por grupos, en cuadrícula o en lista según la vista elegida. `view` es su nombre en S.ui.view. */
function albumGroups(view, groups, cols) {
  const full = groups.filter(g => g[1].length), at = {};
  if (S.ui.view[view] !== "list") return full.map(([title, list]) => `<h2 class="glab">${title} <span class="soft num">${list.length}</span></h2><div class="tiles" data-rove="grid">${list.map(a => albumTile(a, { sub: tileMeta(a) })).join("")}</div>`).join("");
  let n = 0; for (const [title, list] of full) { at[n] = title; n += list.length; }
  return albumTable(full.flatMap(g => g[1]), { groups: at, cols });
}
const gridOrList = of => views(of, [["grid", "grid", "ui_grid"], ["list", "rows", "ui_list"]]);
const artistTiles = (list, part = "own") => `<div class="tiles people" data-rove="grid">${list.map(x => `<div class="tile" data-tile data-letter="${initial(x)}" data-ctx="artist" data-id="${esc(x)}"><button class="cvw round" ${act("go", "artista", `data-id="${esc(x)}"${ofPart(part)}`)} tabindex="-1" aria-hidden="true">${avatar(x)}</button><button class="name" ${act("go", "artista", `data-id="${esc(x)}"${ofPart(part)}`)}>${esc(x)}</button><span class="sub">${count("albums", albumsIn(x, part).length)} · ${count("songs", albumsIn(x, part).reduce((n, a) => n + a.tr.length, 0))}</span></div>`).join("")}</div>`;
// ---------------------------------------------------------------- carpetas

/** Lo que hay dentro de una carpeta: artistas, después álbumes y al final canciones. */
function folderItems({ src: id, path }) {
  const list = (FOLDERS[id] || []).map(album);
  if (!path.length) return { dirs: [...new Set(list.map(a => a.a))].sort().map(name => ({ name, n: list.filter(a => a.a === name).reduce((s, a) => s + a.tr.length, 0) })) };
  if (path.length === 1) return { dirs: list.filter(a => a.a === path[0]).map(a => ({ name: a.t, n: a.tr.length, id: a.id })) };
  return { album: list.find(a => a.a === path[0] && a.t === path[1]) };
}
/** La carpeta que se ve: la última abierta o, si es de una fuente que el filtro deja fuera, la primera que tenga carpetas. */
function folderSpot({ src: id, path }) {
  const list = ownSources().filter(s => S.lib.src === "all" || s.id === S.lib.src);
  return list.some(s => s.id === id) || !list.length ? { src: id, path } : { src: (list.find(s => FOLDERS[s.id]) || list[0]).id, path: [] };
}
/** Las canciones que hay dentro de una carpeta, con las de sus carpetas. */
const folderSongs = ({ src: id, path: [artist, title] }) => (FOLDERS[id] || []).map(album).filter(a => (!artist || a.a === artist) && (!title || a.t === title)).flatMap(a => artAlbum(a.id));
/** Cada carpeta abierta es un lugar del historial: `src` es la fuente y `path`, las carpetas desde su raíz. */
function folders(e) {
  const list = ownSources().filter(s => S.lib.src === "all" || s.id === S.lib.src), f = folderSpot(e);
  const none = list.filter(s => !FOLDERS[s.id]), at = src(f.src), menu = (id, path) => `data-ctx="folder" data-src="${id}" data-path="${esc(JSON.stringify(path))}"`;
  const tree = list.filter(s => FOLDERS[s.id]).map(s => {
    const open = s.id === f.src;
    return `<button class="node${open && !f.path.length ? " on" : ""}" ${act("folder", s.id, menu(s.id, []))} aria-expanded="${open}"${open && !f.path.length ? ` aria-current="page"` : ""}>${ic("chev", 14)}${dot(s.id)}<span class="cut">${esc(s.name)}</span></button>${open ? folderItems({ src: s.id, path: [] }).dirs.map(d => `<button class="node sub${f.path[0] === d.name ? " on" : ""}" ${act("folder", s.id, menu(s.id, [d.name]))}>${ic("folder", 16)}<span class="cut">${esc(d.name)}</span></button>`).join("") : ""}`;
  }).join("");
  const crumbs = [[at.at, []], ...f.path.map((name, i) => [name, f.path.slice(0, i + 1)])];
  const items = folderItems(f);
  const bar = `<nav class="crumbs" aria-label="${esc(t("folder_path"))}">${crumbs.map(([name, path], i) => i === crumbs.length - 1 ? `<b class="mono cut" aria-current="page">${esc(name)}</b>` : `<button class="mono" ${act("folder", f.src, `data-path="${esc(JSON.stringify(path))}"`)}>${esc(name)}</button>${ic("chev", 14)}`).join("")}</nav>`;
  const space = room() - 222, path = p => `data-path="${esc(JSON.stringify(p))}"`;
  const content = !FOLDERS[f.src] ? emptyState(t("no_folders_title", at.name), t("no_folders_server"))
    : items.album ? songTable("folder", artAlbum(items.album.id), { kind: "alb", from: { k: "folder", name: f.path.at(-1), src: f.src, path: f.path }, usual: items.album.q, space })
    : columns(t("lib_carpetas"), [[t("name"), "minmax(140px,1.6fr)"], ...(space > 460 ? [[t("fo_kind"), "minmax(80px,.8fr)"]] : []), [t("songs"), "76px", "nr"], [t("col_time"), "80px", "nr"]], items.dirs.map(d => { const time = d.id ? minutesOf(artAlbum(d.id)) : minutesOf((FOLDERS[f.src] || []).map(album).filter(a => a.a === d.name).flatMap(a => artAlbum(a.id))); return [act("folder", f.src, menu(f.src, [...f.path, d.name])), [`${d.id ? cv(d.id, 26, 3) : `<i class="fico">${ic("folder", 18)}</i>`}<b class="cut">${esc(d.name)}</b>`, ...(space > 460 ? [t("folder")] : []), num(d.n), time]]; }));
  const plays = !items.album ? "" : space > 560 ? btn(t("play_all"), "playalbum", items.album.id, { icon: "play", kind: "small" }) + btn(t("shuffle"), "shufflealbum", items.album.id, { icon: "shuffle", kind: "sec small" }) : ib("play", t("play_all"), "playalbum", items.album.id, { size: 16 }) + ib("shuffle", t("shuffle"), "shufflealbum", items.album.id, { size: 16 });
  return `<div class="dsplit folders"><div class="ylist tree" data-scroll="tree" role="navigation" aria-label="${esc(t("lib_carpetas"))}" data-rove="y">${tree}${none.map(s => `<p class="node none">${dot(s.id)}<span class="cut">${esc(s.name)} · ${t("no_folders_short")}</span></p>`).join("")}</div><div class="files"><div class="fbar">${ib("up", t("folder_up"), "folder", f.src, { kind: "plain small", size: 16, more: f.path.length ? path(f.path.slice(0, -1)) : "disabled" })}${bar}<span class="grow"></span>${plays}</div><div class="scr" data-scroll="main:${S.at}" tabindex="-1"><div class="inner">${content}</div></div></div></div>`;
}

// ---------------------------------------------------------------- álbum y artista

const playsFromText = a => `${srcDots(a.src)}<span>${t("plays_from", `<b>${esc(src(playsFrom(a)).name)}</b>`)} · <span class="num">${quality(a)}</span>${a.src.length > 1 ? " · " + count("copies", a.src.length) : ""}</span>${ic("chev", 14)}`;
const playButtons = (play, shuffle, v, more = "", wide = false) => `<div class="row acts"><span class="splitbtn">${btn(t("play"), play, v, { icon: "play" })}<button class="btn arrow" ${act("fly", "modos", `data-p='${JSON.stringify({ play, v })}'`)} aria-haspopup="menu" aria-label="${esc(t("more_play"))}">${ic("down", 14)}</button></span>${wide ? btn(t("shuffle"), shuffle, v, { icon: "shuffle", kind: "sec" }) : ib("shuffle", t("shuffle"), shuffle, v)}${more}</div>`;
/** En qué disco va una canción y su número en él. */
const trackOf = (a, i) => { let disc = 1, n = i; for (const k of a.discs || []) { if (n < k) break; n -= k; disc++; } return { disc, n: n + 1 }; };
/** El nombre de su archivo: con más de un disco, el número del disco va primero. */
const fileName = (a, i) => { const { disc, n } = trackOf(a, i); return (a.discs ? disc + "-" : "") + String(n).padStart(2, "0") + "." + a.fmt.toLowerCase(); };
/** Lo que pesa una canción, en MB: el FLAC ocupa cerca del 60 % de la señal; el DSD y el MP3, todo. */
const sizeOf = (a, i) => a.d[i] * kbps(a) / 8000 * (a.badge === "DSD" || a.badge === "MP3" ? 1 : .6);
const megas = (a, i, scale = 1) => dec((sizeOf(a, i) * scale).toFixed(1)) + " MB";
const copyCards = (a, i) => a.src.map((id, k) => {
  const off = gone(a, id), plays = playsFrom(a) === id, [fmt, q] = copyOf(a, k);
  return `<div class="copy${off ? " off" : ""}"><div class="top">${dot(id)}<b>${esc(src(id).name)}</b><span class="tag ${off ? "bad" : plays ? "ok" : ""}">${t(off ? "cant_play" : plays ? i === undefined ? "plays_first" : "plays_this" : "backup")}</span></div><span class="num">${fmt} · ${dec(q)}${i === undefined ? "" : " · " + megas(a, i, k ? .5 : 1)}</span><span class="mono path">${id === "tidal" ? t("streams") : esc(folderOf(src(id), a) + (i === undefined ? "" : (src(id).at.includes("\\") ? "\\" : "/") + fileName(a, i)))}</span>${i !== undefined ? `<span>${t(id === "pc" ? "in_this_pc" : localCopy(a, id, i) ? "downloaded" : "streams")}</span>` : ""}</div>`;
}).join("");
const copyOf = (a, k) => k === 0 || !a.q.startsWith("24") ? [a.fmt, a.q] : ["FLAC", "16/44.1"];

PAGES.album = ({ id }) => {
  const a = album(id), list = artAlbum(a.id), more = albumsBy(a.a).filter(x => x !== a);
  if (S.demo === "loading") return page(`<div class="dhero">${sk(148, 148, 6)}<div class="col grow">${sk("50%", 24)}${sk("30%", 13)}${sk("36%", 32, 4)}</div></div>${skRows(10)}`);
  const where = S.downloaded.has(a.id) || a.src[0] === "pc" ? ` · ${t(a.src[0] === "pc" ? "in_this_pc" : "n_downloaded", a.tr.filter((_, i) => isDown(a, i)).length, a.tr.length)}` : "";
  const beside = room() >= 940, aside = `<div class="dextra"><section><h2 class="glab">${t("copies")}</h2><div class="stack">${copyCards(a)}</div></section>${more.length ? `<section><h2 class="glab">${t("more_from", esc(a.a))}</h2><div class="stack">${more.slice(0, 3).map(x => `<button class="dir" ${act("go", "album", `data-id="${x.id}"`)}>${cv(x.id, 36, 4)}<span class="tx"><b>${esc(x.t)}</b><span class="num">${x.y} · ${quality(x)}</span></span></button>`).join("")}</div></section>` : ""}</div>`;
  return page(`${S.demo === "error" && a.src.some(offline) ? nasBanner() : ""}<div class="dhero" data-ctx="album" data-id="${a.id}"><span class="cv big">${art(a.id)}</span><div class="meta"><h1>${esc(a.t)}</h1><p class="num"><button class="link strong" ${act("go", "artista", `data-id="${esc(a.a)}"`)}>${esc(a.a)}</button> · ${a.y} · ${esc(a.genre)} · ${a.discs ? t("n_discs", a.discs.length) + " · " : ""}${count("songs", a.tr.length)} · ${minutesOf(list)}</p>
<div class="row"><button class="from" ${act("dialog", "copias-album", `data-id="${a.id}"`)}>${playsFromText(a)}</button></div>${playButtons("playalbum", "shufflealbum", a.id, btn(t("download"), "albumdownload", a.id, { icon: "download", kind: "sec", more: a.src.includes("pc") || S.downloaded.has(a.id) ? "disabled" : "" }) + ib("more", t("more_x", a.t), "ctxalbum", a.id), true)}</div></div>
<div class="dwith${beside ? " beside" : ""}"><div class="tracks">${selecting() ? selectionBar() : ""}${songTable("album:" + a.id, list, { kind: "alb", from: { k: "album", id: a.id }, usual: a.q, space: beside ? room() - 300 : room() })}<p class="foot">${t("added_x", t("days_ago", a.added))}${where}</p></div>${aside}</div>`);
};
/** Los álbumes de un artista que están en una parte de la biblioteca. */
const albumsIn = (x, part) => albumsBy(x).filter(part === "streaming" ? inStreaming : isOwn);
const artistList = part => { const list = artists().filter(x => albumsBy(x).some(a => inFilter(a, part))), songs = x => albumsIn(x, part || "own").reduce((n, a) => n + a.tr.length, 0); return S.lib.artists === "songs" ? list.sort((x, y) => songs(y) - songs(x)) : list; };
/** Mientras carga: la misma división, con una lista a la izquierda y lo elegido a la derecha. */
const skSplit = tab => `<div class="dsplit${tab === "carpetas" ? " folders" : ""}"><div class="ylist ${tab === "carpetas" ? "tree" : "alist"}" aria-hidden="true">${Array.from({ length: 12 }, (_, i) => `<div class="skside">${tab === "carpetas" ? sk(18, 18, 4) : sk(32, 32, 16)}${sk(46 + i * 13 % 34 + "%", 12)}</div>`).join("")}</div><div class="scr"><div class="inner">${tab === "carpetas" ? "" : `<div class="ahead">${sk(72, 72, 36)}<div class="col grow">${sk("40%", 20)}${sk("25%", 12)}</div></div>`}${skRows(12)}</div></div></div>`;
/** Los artistas a la izquierda y, al lado, la discografía del elegido con sus canciones. */
function artistSplit(list, id, part = "own") {
  return `<div class="dsplit"><div class="ylist alist" data-scroll="alist" data-rove="y" role="navigation" aria-label="${esc(t("lib_artistas"))}">${list.map(x => `<button class="dir" ${act("go", "artista", `data-id="${esc(x)}"${ofPart(part)}`)} data-ctx="artist" data-letter="${initial(x)}"${x === id ? ` aria-current="page"` : ""}>${avatar(x, 32)}<span class="tx"><b>${esc(x)}</b><span>${count("albums", albumsIn(x, part).length)}</span></span></button>`).join("")}</div><div class="scr" data-scroll="main:${S.at}" tabindex="-1"><div class="inner">${artistBody(id, room() - 196, part)}</div></div></div>`;
}
/** Un artista, con todo lo suyo: primero los álbumes de la parte donde se abrió y después, con su título, los que solo están en la otra. */
function artistBody(id, space, part) {
  const all = albumsBy(id), here1 = all.filter(part === "streaming" ? inStreaming : isOwn), list = [...here1, ...all.filter(a => !here1.includes(a))], songs = list.flatMap(a => artAlbum(a.id)), guest = id === "Gustavo Cerati" ? [album("animal")] : id === "Marea Alta" ? [album("atlas")] : [], art1 = space > 560 ? 140 : 80;
  let from = 0;
  return `<div class="ahead" data-ctx="artist" data-id="${esc(id)}">${avatar(id, 72)}<div class="tx"><h1>${esc(id)}</h1><p>${count("albums", list.length)} · ${count("songs", songs.length)} · ${minutesOf(songs)}</p></div>${playButtons("playartist", "shuffleartist", id, ib("more", t("more_x", id), "ctxartist", id))}</div>
${list.map((a, n) => { const slice = [from, from += a.tr.length]; return `${n && n === here1.length ? section(t(part === "streaming" ? "in_mine" : "in_streaming")) : ""}<section class="ablock" style="--art:${art1}px"><button class="cvb" ${act("go", "album", `data-id="${a.id}"`)} aria-label="${esc(a.t)}" data-ctx="album" data-id="${a.id}"><span class="cv">${art(a.id)}</span></button><div class="abody"><div class="abh"><button class="link" ${act("go", "album", `data-id="${a.id}"`)}><span class="cut">${esc(a.t)}</span></button><span class="num">${a.y} · ${quality(a)}</span>${srcDots(a.src)}${ib("play", t("play_x", a.t), "playalbum", a.id, { kind: "plain small", size: 14 })}</div>${songTable("artist:" + id, songs, { kind: "alb", heads: false, from: { k: "artist", name: id }, usual: a.q, slice, cols: ["time"], space, tight: true, part })}</div></section>`; }).join("")}
${guest.length ? `${section(t("appears_on"))}<div class="tiles" data-rove="grid">${guest.map(a => albumTile(a, { sub: tileMeta(a) })).join("")}</div>` : ""}`;
}
PAGES.artista = e => {
  const { id } = e, part = partOf(e, albumsBy(e.id));
  if (S.demo === "loading" && S.ui.view.artistas === "split") return `<div class="libbody">${skSplit("artistas")}</div>`;
  if (S.demo === "loading") return page(`<div class="ahead">${sk(72, 72, 36)}<div class="col grow">${sk("40%", 20)}${sk("25%", 12)}</div></div>${skRows(12)}`);
  const list = artistList(part);
  if (S.ui.view.artistas === "grid" || !list.includes(id)) return page(artistBody(id, room(), part));
  return `<div class="libbody">${artistSplit(list, id, part)}</div>`;
};
