// Biblioteca: álbumes, artistas, canciones, playlists, carpetas y catálogo, con filtros, orden, salto por letra y selección.

const filterCount = () => (S.lib.q !== "all" ? 1 : 0) + (S.lib.offline ? 1 : 0);
const sortKey = p => ({ albumes: "albums", artistas: "artists", canciones: "songs" })[p];
const sortNow = key => key === "songs" ? S.lib.songs[0] : S.lib[key];
const SORTS = { albums: ["artist", "title", "year", "added"], artists: ["name", "songs"], songs: ["title", "artist", "album", "added", "quality", "time"] };
const libTabs = () => ["albumes", "artistas", "canciones", "playlists", S.lib.src === "tidal" ? "catalogo" : "carpetas"];

const sourceChips = (value, a, withCount) => `<div class="chips" role="group" aria-label="${esc(t("filter_source"))}"><button class="fchip" ${act(a, "all")} aria-pressed="${value === "all"}">${t("all")}${withCount ? ` <span class="num">${num(total())}</span>` : ""}</button>${S.sources.map(s => offline(s.id) ? `<button class="fchip off" ${act(a, s.id)} aria-pressed="${value === s.id}"><i class="dot off"></i>${esc(s.name)} <span>${t("offline_short")}</span></button>` : `<button class="fchip" ${act(a, s.id)} aria-pressed="${value === s.id}">${dot(s.id)}${esc(s.name)}${withCount ? ` <span class="num">${num(s.n)}</span>` : ""}</button>`).join("")}</div>`;

/** Lo que se ve al costado para saltar por letra: solo las letras que existen. */
const jumpRail = letters => letters.length > 5 ? `<div class="rail" data-rove="y" role="navigation" aria-label="${esc(t("jump_letter"))}">${letters.map(l => `<button ${act("jump", l)} aria-label="${esc(t("jump_to", l))}">${l}</button>`).join("")}</div>` : "";
const initial = text => { const c = text.normalize("NFD").replace(/[^A-Za-z0-9]/g, "").charAt(0).toUpperCase(); return /[A-Z]/.test(c) ? c : "#"; };

function sortedSongs() {
  const [by, dir] = S.lib.songs;
  const val = { title: s => s.t, artist: s => s.a.a + s.a.y + String(s.i).padStart(2, "0"), album: s => s.a.t + String(s.i).padStart(2, "0"), quality: s => kbps(s.a), added: s => s.a.added, time: s => s.d }[by];
  return allSongs().map(songOf).filter(s => inFilter(s.a)).sort((x, y) => dir * (typeof val(x) === "number" ? val(x) - val(y) : val(x).localeCompare(val(y)))).map(s => [s.a.id, s.i]);
}
const sortedAlbums = () => owned().filter(inFilter).sort((x, y) => ({ artist: x.a.localeCompare(y.a) || x.y - y.y, title: x.t.localeCompare(y.t), year: y.y - x.y, added: x.added - y.added })[S.lib.albums]);

const nothingMatches = () => {
  const what = S.lib.offline && S.lib.q === "all" ? t("nothing_offline", S.lib.src === "all" ? t("your_library_lc") : src(S.lib.src).name) : t("nothing_quality", t("q_" + S.lib.q), S.lib.src === "all" ? t("your_library_lc") : src(S.lib.src).name);
  return emptyState(t("nothing_title"), what, btn(t("show_all"), "clearfilters", undefined, { kind: "sec" }));
};

/** La barra que reemplaza a los filtros mientras hay varias cosas elegidas. */
const selectionBar = () => {
  const n = S.sel.ids.size;
  return `<div class="selbar" role="toolbar" aria-label="${esc(t("selection"))}"><b>${count("selected", n)}</b>${btn(t("play"), "selplay", undefined, { icon: "play", kind: "small" })}${btn(t("play_next"), "selnext", undefined, { tip: t("play_next"), kind: "sec small", icon: "next" })}${btn(t("add_queue"), "selqueue", undefined, { tip: t("add_queue"), kind: "sec small", icon: "queue" })}${btn(t("add_playlist"), "selplaylist", undefined, { tip: t("add_playlist"), kind: "sec small", icon: "plus" })}${btn(t("download"), "seldownload", undefined, { tip: t("download"), kind: "sec small", icon: "download" })}${ib("x", t("clear_selection"), "selclear", undefined, { kind: "plain", size: 16 })}</div>`;
};
const selecting = () => S.sel.ids.size > 1;

function library(tab) {
  const n = S.lib.src === "all" ? total() : src(S.lib.src).n, key = sortKey(tab);
  const sub = S.demo === "empty" ? t("lib_empty_sub") : S.lib.src === "all" ? `${count("songs", n)} ${count("from_sources", S.sources.length)}` : `${count("songs", n)} ${t("in_x", src(S.lib.src).name)}`;
  const top = head(t("tab_library"), sub);
  if (S.demo === "empty" || !S.sources.length) return page(top + emptyLibrary());
  const tools = tab === "playlists" ? btn(t("import"), "dialog", "importar", { kind: "sec small", icon: "link" }) + btn(t("new_playlist"), "dialog", "playlist-nueva", { kind: "small", icon: "plus" })
    : tab === "carpetas" || tab === "catalogo" ? "" : `${key ? `<button class="pick wide" ${act("fly", "ordenar", `data-p='{"key":"${key}"}'`)} aria-haspopup="menu" aria-label="${esc(t("sort_by") + ": " + t("sort_" + sortNow(key)))}"><span>${t("by_x", t("sort_" + sortNow(key)).toLowerCase())}</span>${ic("down", 14)}</button>` : ""}<button class="pick icon${filterCount() ? " on" : ""}" ${act("fly", "filtrar")} aria-haspopup="dialog" aria-label="${esc(t(filterCount() ? "filters_on" : "filter"))}">${ic("filter", 16)}<span>${t("filter")}</span>${filterCount() ? `<em>${filterCount()}</em>` : ""}</button>`;
  if (S.sel.scope === "albumes") S.sel.ids = new Set([...S.sel.ids].filter(id => inFilter(album(id))));
  const { body, rail = "" } = S.demo === "loading" ? { body: ["canciones", "carpetas"].includes(tab) ? skRows(10) : skGrid(12) } : LIBRARY[tab]();   // antes que la barra: puede cambiar la selección
  const bar = `<div class="libbar">${selecting() ? selectionBar() : `${tabs(t("lib_views"), libTabs().map(x => [x, t("lib_" + x)]), tab, "go")}<div class="right">${tools}</div>`}</div>`;
  const active = filterCount() && !["playlists", "carpetas", "catalogo"].includes(tab) ? `<div class="chips tight">${S.lib.q !== "all" ? `<button class="fchip" aria-pressed="true" ${act("setq", "all")} aria-label="${esc(t("remove_filter", t("q_" + S.lib.q)))}">${t("q_" + S.lib.q)}${ic("x", 13)}</button>` : ""}${S.lib.offline ? `<button class="fchip" aria-pressed="true" ${act("setoffline")} aria-label="${esc(t("remove_filter", t("offline_ready")))}">${t("offline_ready")}${ic("x", 13)}</button>` : ""}</div>` : "";
  return `<div class="libtop">${top}${sourceChips(S.lib.src, "filter", true)}${bar}${active}${S.demo === "error" ? nasBanner() : ""}</div><div class="libbody"><div class="scr" data-scroll="main:${S.at}" tabindex="-1"><div class="inner">${body}</div></div>${rail}</div>`;
}

const LIBRARY = {
  albumes() {
    const list = sortedAlbums();
    if (!list.length) return { body: nothingMatches() };
    const by = S.lib.albums, letter = a => initial(by === "title" ? a.t : a.a);
    return { body: `<div class="tiles" data-rove="grid" data-tiles="albumes">${list.map(a => albumTile(a, { scope: "albumes", sub: tileMeta(a) })).join("").replace(/data-tile /g, (m => { let k = 0; return () => `data-tile data-letter="${letter(list[k++])}" `; })())}</div>`, rail: by === "artist" || by === "title" ? jumpRail([...new Set(list.map(letter))]) : "" };
  },
  artistas() {
    let list = artists().filter(x => albumsBy(x).some(inFilter));
    if (!list.length) return { body: nothingMatches() };
    const songs = x => albumsBy(x).reduce((n, a) => n + a.tr.length, 0);
    if (S.lib.artists === "songs") list = list.sort((x, y) => songs(y) - songs(x));
    return { body: `<div class="tiles people" data-rove="grid">${list.map(x => `<div class="tile" data-tile data-letter="${initial(x)}" data-ctx="artist" data-id="${esc(x)}"><button class="cvw round" ${act("go", "artista", `data-id="${esc(x)}"`)} tabindex="-1" aria-hidden="true">${avatar(x)}</button><button class="name" ${act("go", "artista", `data-id="${esc(x)}"`)}>${esc(x)}</button><span class="sub">${count("albums", albumsBy(x).length)} · ${count("songs", songs(x))}</span></div>`).join("")}</div>`, rail: S.lib.artists === "name" ? jumpRail([...new Set(list.map(initial))]) : "" };
  },
  canciones() {
    const list = sortedSongs(), [by] = S.lib.songs;
    if (!list.length) return { body: nothingMatches() };
    const letter = s => initial(by === "title" ? songOf(s).t : by === "artist" ? album(s[0]).a : album(s[0]).t);
    const table = songTable("canciones", list, { heads: true, kind: "lib", from: { k: "library" } });
    let k = 0;
    return { body: `<div class="row playrow">${btn(t("play_all"), "playlist-all", "canciones", { icon: "play", kind: "small" })}${btn(t("shuffle"), "shuffle-all", "canciones", { icon: "shuffle", kind: "sec small" })}</div>${["title", "artist", "album"].includes(by) ? table.replace(/data-row /g, () => `data-row data-letter="${letter(list[k++])}" `) : table}<p class="foot center">${t("long_lists")}</p>`,
      rail: ["title", "artist", "album"].includes(by) ? jumpRail([...new Set(list.map(letter))]) : "" };
  },
  playlists: () => ({ body: playlistTiles() }),
  carpetas: () => ({ body: folders() }),
  catalogo: () => ({ body: tidalCatalog() }),
};
LIB_TABS.forEach(p => { PAGES[p] = { tab: "biblioteca", html: e => library(p, e) }; });

// ---------------------------------------------------------------- carpetas

/** Lo que hay dentro de una carpeta: artistas, después álbumes y al final canciones. */
function folderItems({ src: id, path }) {
  const list = (FOLDERS[id] || []).map(album);
  if (!path.length) return { dirs: [...new Set(list.map(a => a.a))].sort().map(name => ({ name, n: list.filter(a => a.a === name).reduce((s, a) => s + a.tr.length, 0) })) };
  if (path.length === 1) return { dirs: list.filter(a => a.a === path[0]).map(a => ({ name: a.t, n: a.tr.length, id: a.id })) };
  return { album: list.find(a => a.a === path[0] && a.t === path[1]) };
}
function folders() {
  const list = S.sources.filter(s => S.lib.src === "all" || s.id === S.lib.src), f = S.folder;
  if (!list.some(s => s.id === f.src)) Object.assign(f, { src: (list.find(s => FOLDERS[s.id]) || list[0]).id, path: [] });
  const none = list.filter(s => !FOLDERS[s.id]), at = src(f.src);
  const tree = list.filter(s => FOLDERS[s.id]).map(s => {
    const open = s.id === f.src;
    return `<button class="node${open && !f.path.length ? " on" : ""}" ${act("folder", s.id)} aria-expanded="${open}"${open && !f.path.length ? ` aria-current="page"` : ""}>${ic("chev", 14)}${dot(s.id)}<span class="cut">${esc(s.name)}</span></button>${open ? folderItems({ src: s.id, path: [] }).dirs.map(d => `<button class="node sub${f.path[0] === d.name ? " on" : ""}" ${act("folder", s.id, `data-path="${esc(JSON.stringify([d.name]))}"`)}>${ic("folder", 16)}<span class="cut">${esc(d.name)}</span></button>`).join("") : ""}`;
  }).join("");
  const crumbs = [[at.at, []], ...f.path.map((name, i) => [name, f.path.slice(0, i + 1)])];
  const items = folderItems(f);
  const bar = `<nav class="crumbs" aria-label="${esc(t("folder_path"))}">${crumbs.map(([name, path], i) => i === crumbs.length - 1 ? `<b class="mono cut" aria-current="page">${esc(name)}</b>` : `<button class="mono" ${act("folder", f.src, `data-path="${esc(JSON.stringify(path))}"`)}>${esc(name)}</button>${ic("chev", 14)}`).join("")}</nav>`;
  const content = !FOLDERS[f.src] ? emptyState(t("no_folders_title", at.name), t(at.kind === "tidal" ? "no_folders_tidal" : "no_folders_server"))
    : items.album ? `<div class="row playrow">${btn(t("play_all"), "playalbum", items.album.id, { icon: "play", kind: "small" })}${btn(t("shuffle"), "shufflealbum", items.album.id, { icon: "shuffle", kind: "sec small" })}</div>${songTable("folder", items.album.tr.map((_, i) => [items.album.id, i]), { kind: "alb", from: { k: "folder", name: f.path.at(-1) }, usual: items.album.q })}`
    : `<div class="dirs">${items.dirs.map(d => `<button class="dir" ${act("folder", f.src, `data-path="${esc(JSON.stringify([...f.path, d.name]))}"`)} data-ctx="folder" data-id="${esc(d.id || d.name)}"><span class="ico">${d.id ? cv(d.id, 40) : ic("folder", 22)}</span><span class="tx"><b>${esc(d.name)}</b><span>${count("songs", d.n)}</span></span>${ic("chev", 16)}</button>`).join("")}</div>`;
  return `<div class="split folders"><div class="tree" role="navigation" aria-label="${esc(t("lib_carpetas"))}" data-rove="y">${tree}${none.map(s => `<p class="node none">${dot(s.id)}<span>${esc(s.name)} · ${t("no_folders_short")}</span></p>`).join("")}</div><div class="files">${bar}${content}</div></div>`;
}

// ---------------------------------------------------------------- álbum y artista

const playsFromText = a => `${srcDots(a.src)}<span>${t("plays_from", `<b>${esc(src(playsFrom(a)).name)}</b>`)} · <span class="num">${quality(a)}</span>${a.src.length > 1 ? " · " + count("copies", a.src.length) : ""}</span>${ic("chev", 14)}`;
const playButtons = (play, shuffle, v, more = "", wide = false) => `<div class="row acts"><span class="splitbtn">${btn(t("play"), play, v, { icon: "play" })}<button class="btn arrow" ${act("fly", "modos", `data-p='${JSON.stringify({ play, v })}'`)} aria-haspopup="menu" aria-label="${esc(t("more_play"))}">${ic("down", 14)}</button></span>${wide ? btn(t("shuffle"), shuffle, v, { icon: "shuffle", kind: "sec" }) : ib("shuffle", t("shuffle"), shuffle, v)}${more}</div>`;
const megas = (a, i, scale = 1) => dec((a.d[i] * kbps(a) / 8000 * scale * (a.badge === "DSD" || a.badge === "MP3" ? 1 : .6)).toFixed(1)) + " MB";
const copyCards = (a, i) => a.src.map((id, k) => {
  const off = gone(a, id), plays = playsFrom(a) === id, [fmt, q] = copyOf(a, k);
  return `<div class="copy${off ? " off" : ""}"><div class="top">${dot(id)}<b>${esc(src(id).name)}</b><span class="tag ${off ? "bad" : plays ? "ok" : ""}">${t(off ? "cant_play" : plays ? i === undefined ? "plays_first" : "plays_this" : "backup")}</span></div><span class="num">${fmt} · ${dec(q)}${i === undefined ? "" : " · " + megas(a, i, k ? .5 : 1)}</span><span class="mono path">${id === "tidal" ? t("streams") : esc(folderOf(src(id), a) + (i === undefined ? "" : (src(id).at.includes("\\") ? "\\" : "/") + String(i + 1).padStart(2, "0") + "." + a.fmt.toLowerCase()))}</span>${i !== undefined ? `<span>${t(id === "pc" ? "in_this_pc" : localCopy(a, id, i) ? "downloaded" : "streams")}</span>` : ""}</div>`;
}).join("");
const copyOf = (a, k) => k === 0 || !a.q.startsWith("24") ? [a.fmt, a.q] : ["FLAC", "16/44.1"];

PAGES.album = { tab: "biblioteca", html: ({ id }) => {
  const a = album(id), list = a.tr.map((_, i) => [a.id, i]), min = Math.round(a.d.reduce((x, y) => x + y) / 60);
  if (S.demo === "loading") return page(`<div class="split alb"><div class="side">${sk("100%", 0, 20, "square")}${sk("70%", 22)}${sk("45%", 14)}</div><div>${skRows(9)}</div></div>`);
  const more = albumsBy(a.a).filter(x => x !== a);
  return page(`${S.demo === "error" && a.src.some(offline) ? nasBanner() : ""}<div class="split alb"><div class="side"><span class="cv big">${art(a.id)}</span><div class="meta"><h1>${esc(a.t)}</h1><button class="link strong" ${act("go", "artista", `data-id="${esc(a.a)}"`)}>${esc(a.a)}</button><p class="num">${a.y} · ${count("songs", a.tr.length)} · ${min} min</p>
<button class="from" ${act("dialog", "copias-album", `data-id="${a.id}"`)}>${playsFromText(a)}</button>${playButtons("playalbum", "shufflealbum", a.id, ib("more", t("more_x", a.t), "ctxalbum", a.id))}${S.downloaded.has(a.id) || a.src[0] === "pc" ? `<p class="foot downl">${ic("download", 14)}${t(a.src[0] === "pc" ? "in_this_pc" : "n_downloaded", a.tr.filter((_, i) => isDown(a, i)).length, a.tr.length)}</p>` : ""}</div></div>
<div class="tracks">${selecting() ? selectionBar() : ""}${songTable("album:" + a.id, list, { kind: "alb", from: { k: "album", id: a.id }, usual: a.q })}<p class="foot">${esc(a.genre)} · ${t("added_x", t("days_ago", a.added))}</p></div>
<aside class="aside"><h2 class="glab">${t("copies")}</h2><div class="stack">${copyCards(a)}</div>${more.length ? `<h2 class="glab">${t("more_from", esc(a.a))}</h2><div class="stack">${more.slice(0, 3).map(x => `<button class="dir" ${act("go", "album", `data-id="${x.id}"`)}>${cv(x.id, 44)}<span class="tx"><b>${esc(x.t)}</b><span class="num">${x.y}</span></span></button>`).join("")}</div>` : ""}</aside></div>`);
} };

PAGES.artista = { tab: "biblioteca", html: ({ id }) => {
  if (S.demo === "loading") return page(`<div class="hero">${sk(168, 168, 84)}<div class="col grow">${sk("40%", 28)}${sk("25%", 14)}</div></div>${skGrid(6)}`);
  const list = albumsBy(id), songs = list.flatMap(a => a.tr.map((_, i) => [a.id, i])), guest = id === "Gustavo Cerati" ? [album("animal")] : id === "Marea Alta" ? [album("atlas")] : [];
  return page(`<div class="hero">${avatar(id, 168)}<div class="tx"><h1>${esc(id)}</h1><p>${count("albums", list.length)} · ${count("songs", songs.length)}</p>${playButtons("playartist", "shuffleartist", id, ib("more", t("more_x", id), "ctxartist", id), true)}</div></div>
${section(t("lib_albumes"))}<div class="tiles" data-rove="grid">${list.map(a => albumTile(a, { sub: `<span class="cut num">${a.y} · ${dec(a.q)}</span>` })).join("")}</div>${guest.length ? `${section(t("appears_on"))}<div class="tiles" data-rove="grid">${guest.map(a => albumTile(a, { sub: tileMeta(a) })).join("")}</div>` : ""}${section(t("lib_canciones"))}${songTable("artist:" + id, songs, { from: { k: "artist", name: id } })}`);
} };
