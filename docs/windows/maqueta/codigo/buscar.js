// Buscar: lo que cae del buscador de la barra de título, y la página con todos los resultados.

const plain = s => s.normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLowerCase();
function results(q = S.search.q) {
  const words = plain(q).split(/\s+/).filter(Boolean), scope = S.search.scope;
  const has = text => words.every(w => plain(text).includes(w)), where = a => scope === "all" || a.src.includes(scope);
  if (!words.length || S.demo === "empty") return { none: true, ar: [], al: [], so: [], cat: [], top: null };
  const pool = owned().filter(where), ar = artists().filter(x => has(x) && pool.some(a => a.a === x)), al = pool.filter(a => has(a.t + " " + a.a));
  const so = pool.flatMap(a => a.tr.map((title, i) => has(title + " " + a.a) ? [a.id, i] : null).filter(Boolean));
  const cat = S.demo !== "error" && ["all", "tidal"].includes(scope) && S.sources.some(s => s.kind === "tidal") ? CATALOG.filter(c => has(c.t + " " + c.a)) : [];
  const starts = text => plain(text).split(/\s+/).some(w => words.some(x => w.startsWith(x)));
  const top = ar[0] && starts(ar[0]) ? ["artist", ar[0]] : al[0] ? ["album", al[0].id] : so[0] ? ["song", so[0]] : null;
  return { ar, al, so, cat, top, none: !ar.length && !al.length && !so.length && !cat.length };
}
const artistRow = x => `<button class="dir" ${act("go", "artista", `data-id="${esc(x)}"`)} data-ctx="artist" data-id="${esc(x)}">${avatar(x, 44)}<span class="tx"><b>${esc(x)}</b><span>${t("kind_artist")} · ${count("albums", albumsBy(x).length)}</span></span>${ic("chev", 16)}</button>`;

function topResult([kind, v]) {
  const a = kind === "artist" ? albumsBy(v)[0] : kind === "album" ? album(v) : album(v[0]);
  const title = kind === "artist" ? v : kind === "album" ? a.t : a.tr[v[1]];
  const sub = kind === "artist" ? `${t("kind_artist")} · ${count("albums", albumsBy(v).length)} · ${count("songs", albumsBy(v).reduce((n, x) => n + x.tr.length, 0))}` : kind === "album" ? `${t("kind_album")} · ${esc(a.a)} · ${a.y}` : `${t("kind_song")} · ${esc(a.a)} · ${quality(a)}`;
  const goTo = kind === "artist" ? act("go", "artista", `data-id="${esc(v)}"`) : act("go", "album", `data-id="${a.id}"`);
  return `<div class="card top" data-ctx="${{ artist: "artist", album: "album", song: "track" }[kind]}" data-id="${esc(kind === "song" ? v.join(":") : v)}"><button class="open" ${goTo}>${kind === "artist" ? avatar(v, 76) : cv(a.id, 76, 6)}<span class="tx"><b>${esc(title)}</b><span class="num">${sub}</span></span></button><button class="pp big" ${kind === "artist" ? act("playartist", v) : act("playalbum", a.id, kind === "song" ? `data-n="${v[1]}"` : "")} aria-label="${esc(t("play_x", title))}">${ic("play", 24)}</button></div>`;
}
/** Lo que cae del buscador: lo reciente, o los primeros resultados de cada tipo. */
function findList() {
  const q = S.search.q.trim(), r = results(), item = (a, v, more, pic, title, sub, right = "") => `<button class="fi" ${act(a, v, more)}>${pic}<span class="tx"><b class="cut">${esc(title)}</b>${sub ? `<span class="cut num">${sub}</span>` : ""}</span>${right}</button>`;
  const part = (label, list) => list.length ? `<p class="flab">${t(label)}</p>${list.join("")}` : "";
  let body;
  if (S.demo === "loading" && q) body = `<p class="flab" role="status">${t("loading")}</p>`;
  else if (!q) body = S.search.recent.length ? `<div class="flab two"><span>${t("search_recent")}</span>${link(t("search_clear"), "clearrecent")}</div>${S.search.recent.map(x => item("findrecent", x, "", `<span class="ico">${ic("clock", 15)}</span>`, x, "")).join("")}` : `<p class="flab">${t("search_no_recent")}</p>`;
  else if (r.none) body = `<p class="fnone"><b>${t("search_none", esc(q))}</b><span>${t(S.demo === "empty" ? "home_empty_body" : "search_none_body")}</span></p>`;
  else body = part("lib_artistas", r.ar.slice(0, 2).map(x => item("go", "artista", `data-id="${esc(x)}" data-ctx="artist"`, avatar(x, 32), x, count("albums", albumsBy(x).length)))) + part("lib_albumes", r.al.slice(0, 3).map(a => item("go", "album", `data-id="${a.id}" data-ctx="album"`, cv(a.id, 32, 4), a.t, `${esc(a.a)} · ${a.y}`, `<span class="num fq">${dec(a.q)}</span>`)))
    + part("lib_canciones", r.so.slice(0, 4).map((s, n) => { const { a, t: title, d } = songOf(s); return item("findsong", n, `data-id="${s.join(":")}" data-ctx="track"`, cv(a.id, 32, 4), title, `${esc(a.a)} · ${esc(a.t)}`, `<span class="num fq">${mmss(d)}</span>`); })) + part("search_tidal", r.cat.slice(0, 2).map(c => item("go", "tidal-album", `data-id="${c.id}" data-ctx="catalog"`, cv(c.id, 32, 4), c.t, `${esc(c.a)} · ${c.y}`)));
  return `<div class="finder" data-rove="y">${body}${q && !r.none && S.demo !== "loading" ? `<button class="fall" ${act("findall")}><span>${t("ui_find_all")}</span><kbd>${t("key_enter")}</kbd></button>` : ""}</div>`;
}

PAGES.buscar = () => {
  const q = S.search.q.trim(), r = results(), top = S.demo === "empty" || !S.sources.length ? "" : `<div class="dcmd">${sourcePick(S.search.scope, "scope")}</div>`;
  const found = body => `<div class="libtop">${head(q ? t("ui_results", esc(q)) : t("tab_search"), q ? "" : t("ui_search_where"))}${q ? top : ""}</div><div class="libbody"><div class="scr" data-scroll="main:${S.at}" tabindex="-1"><div class="inner">${body}</div></div></div>`;
  if (S.demo === "loading") return found(`<p class="vh" role="status">${t("loading")}</p>${skRows(8)}`);
  if (S.demo === "empty" && !q) return found(emptyLibrary());
  if (!q) return found(`<div class="recent"><section>${section(t("search_recent"), S.search.recent.length ? link(t("search_clear"), "clearrecent") : "")}${S.search.recent.length ? `<div class="stack">${S.search.recent.map(x => `<button class="dir" ${act("recent", x)}>${ic("clock", 16)}<span class="tx"><b>${esc(x)}</b></span></button>`).join("")}</div>` : `<p class="hint">${t("search_no_recent")}</p>`}</section><section class="card tip">${ic("info")}<p>${t("search_tip")}</p><p>${t("search_tip2")}</p></section></div>${shelf(t("keep_listening"), byPlayed().slice(0, 8), "historial")}${shelf(t("recently_added"), byAdded().slice(0, 8), "agregados")}`);
  if (r.none) return found(emptyState(t("search_none", esc(q)), t(S.search.scope === "all" ? "search_none_body" : "search_none_in", S.search.scope === "all" ? "" : src(S.search.scope).name), S.search.scope !== "all" ? btn(t("search_all"), "scope", "all", { kind: "sec" }) : btn(t("clear_search"), "clearq", undefined, { kind: "sec" })));
  const all = (n, k, max) => n > max ? link(t("see_all_n", n), "go", "buscar-todo", { more: `data-id="${k}"`, icon: "chev" }) : "", side = room() >= 600, rest = r.ar.filter(x => !(r.top?.[0] === "artist" && r.top[1] === x));
  const few = rest.length || r.al.length > 2 ? [] : r.al.filter(a => !(r.top?.[0] === "album" && r.top[1] === a.id));
  return `<div class="libtop">${head(t("ui_results", esc(q)), [r.ar.length && count("ui_artists", r.ar.length), r.al.length && count("albums", r.al.length), r.so.length && count("songs", r.so.length)].filter(Boolean).join(" · "))}${top}${S.demo === "error" ? nasBanner() : ""}</div><div class="libbody"><div class="scr" data-scroll="main:${S.at}" tabindex="-1"><div class="inner">
<div class="dfound${side ? "" : " one"}">${r.top ? `<section><h2 class="glab">${t("top_result")}</h2>${topResult(r.top)}</section>` : ""}${rest.length ? `<section><h2 class="glab">${t("lib_artistas")}</h2><div class="stack">${rest.slice(0, 2).map(artistRow).join("")}</div></section>` : few.length ? `<section><h2 class="glab">${t("lib_albumes")}</h2><div class="stack">${few.map(a => `<button class="dir" ${act("go", "album", `data-id="${a.id}"`)} data-ctx="album" data-id="${a.id}">${cv(a.id, 36, 4)}<span class="tx"><b>${esc(a.t)}</b><span class="num">${esc(a.a)} · ${a.y} · ${quality(a)}</span></span>${ic("chev", 14)}</button>`).join("")}</div></section>` : ""}</div>
${r.so.length ? `${section(t("lib_canciones"), all(r.so.length, "songs", 8))}${songTable("search", r.so.slice(0, 8), { from: { k: "search", name: q } })}` : ""}
${r.al.length && !few.length ? `${section(t("lib_albumes"), all(r.al.length, "albums", 6))}<div class="shelf" data-rove="grid">${r.al.slice(0, 8).map(a => albumTile(a, { sub: tileMeta(a) })).join("")}</div>` : ""}
${S.demo === "error" && ["all", "tidal"].includes(S.search.scope) ? tidalDown() : r.cat.length ? `${section(t("search_tidal"), `<span class="hint">${t("search_tidal_note")}</span>`)}<div class="shelf" data-rove="grid">${r.cat.map(catalogTile).join("")}</div>` : ""}</div></div></div>`;
};
PAGES["buscar-todo"] = ({ id = "songs", q }) => {
  const r = results(q), n = { artists: r.ar.length, albums: r.al.length, songs: r.so.length }[id];
  const body = id === "artists" ? `<div class="stack people2">${r.ar.map(artistRow).join("")}</div>` : id === "albums" ? `<div class="tiles" data-rove="grid">${r.al.map(a => albumTile(a, { sub: tileMeta(a) })).join("")}</div>` : songTable("searchall", r.so, { from: { k: "search", name: q } });
  return page(head(t({ artists: "lib_artistas", albums: "lib_albumes", songs: "lib_canciones" }[id]), t("n_for", n, esc(q))) + (S.demo === "loading" ? skRows(8) : body));
};
