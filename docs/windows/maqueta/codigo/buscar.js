// Buscar: el mejor resultado, artistas, álbumes, canciones y el catálogo de Tidal, mientras se escribe.

const plain = s => s.normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLowerCase();
function results() {
  const words = plain(S.search.q).split(/\s+/).filter(Boolean), scope = S.search.scope;
  const has = text => words.every(w => plain(text).includes(w)), where = a => scope === "all" || a.src.includes(scope);
  if (!words.length || S.demo === "empty") return { none: true, ar: [], al: [], so: [], cat: [], top: null };
  const pool = owned().filter(where), ar = artists().filter(x => has(x) && pool.some(a => a.a === x)), al = pool.filter(a => has(a.t + " " + a.a));
  const so = pool.flatMap(a => a.tr.map((title, i) => has(title + " " + a.a) ? [a.id, i] : null).filter(Boolean));
  const cat = S.demo !== "error" && ["all", "tidal"].includes(scope) && S.sources.some(s => s.kind === "tidal") ? CATALOG.filter(c => has(c.t + " " + c.a)) : [];
  const starts = text => plain(text).split(/\s+/).some(w => words.some(x => w.startsWith(x)));
  const top = ar[0] && starts(ar[0]) ? ["artist", ar[0]] : al[0] ? ["album", al[0].id] : so[0] ? ["song", so[0]] : null;
  return { ar, al, so, cat, top, none: !ar.length && !al.length && !so.length && !cat.length };
}
const searchHead = () => `<div class="searchtop">${head(t("tab_search"))}${searchField("q", t("search_hint"), S.search.q, "clearq")}${S.demo === "empty" || !S.sources.length ? "" : sourceChips(S.search.scope, "scope", false)}</div>`;
const artistRow = x => `<button class="dir" ${act("go", "artista", `data-id="${esc(x)}"`)} data-ctx="artist" data-id="${esc(x)}">${avatar(x, 44)}<span class="tx"><b>${esc(x)}</b><span>${t("kind_artist")} · ${count("albums", albumsBy(x).length)}</span></span>${ic("chev", 16)}</button>`;

function topResult([kind, v]) {
  const a = kind === "artist" ? albumsBy(v)[0] : kind === "album" ? album(v) : album(v[0]);
  const title = kind === "artist" ? v : kind === "album" ? a.t : a.tr[v[1]];
  const sub = kind === "artist" ? `${t("kind_artist")} · ${count("albums", albumsBy(v).length)} · ${count("songs", albumsBy(v).reduce((n, x) => n + x.tr.length, 0))}` : kind === "album" ? `${t("kind_album")} · ${esc(a.a)} · ${a.y}` : `${t("kind_song")} · ${esc(a.a)} · ${quality(a)}`;
  const goTo = kind === "artist" ? act("go", "artista", `data-id="${esc(v)}"`) : act("go", "album", `data-id="${a.id}"`);
  return `<div class="card top"><button class="open" ${goTo}>${kind === "artist" ? avatar(v, 112) : cv(a.id, 112, 16)}<span class="tx"><b>${esc(title)}</b><span class="num">${sub}</span></span></button><button class="pp big" ${kind === "artist" ? act("playartist", v) : act("playalbum", a.id, kind === "song" ? `data-n="${v[1]}"` : "")} aria-label="${esc(t("play_x", title))}">${ic("play", 24)}</button></div>`;
}
PAGES.buscar = { tab: "buscar", html: () => {
  const q = S.search.q.trim(), r = results();
  let body;
  if (S.demo === "loading") body = `<p class="vh" role="status">${t("loading")}</p>${skRows(8)}`;
  else if (S.demo === "empty" && !q) body = emptyLibrary();
  else if (!q) body = `<div class="recent"><section>${section(t("search_recent"), S.search.recent.length ? link(t("search_clear"), "clearrecent") : "")}${S.search.recent.length ? `<div class="stack">${S.search.recent.map(x => `<button class="dir" ${act("recent", x)}><span class="ico">${ic("clock")}</span><span class="tx"><b>${esc(x)}</b></span></button>`).join("")}</div>` : `<p class="hint">${t("search_no_recent")}</p>`}</section><section class="card tip">${ic("info")}<p>${t("search_tip")}</p><p>${t("search_tip2")}</p></section></div>`;
  else if (r.none) body = emptyState(t("search_none", esc(q)), t(S.search.scope === "all" ? "search_none_body" : "search_none_in", S.search.scope === "all" ? "" : src(S.search.scope).name), S.search.scope !== "all" ? btn(t("search_all"), "scope", "all", { kind: "sec" }) : btn(t("clear_search"), "clearq", undefined, { kind: "sec" }));
  else {
    const all = (n, k) => n > 5 ? link(t("see_all_n", n), "go", "buscar-todo", { more: `data-id="${k}"`, icon: "chev" }) : "";
    const ar = r.ar.filter(x => !(r.top?.[0] === "artist" && r.top[1] === x));
    body = `${S.demo === "error" ? nasBanner() : ""}<div class="found"><div>${r.top ? `<h2 class="glab">${t("top_result")}</h2>${topResult(r.top)}` : ""}${ar.length ? `${section(t("lib_artistas"), all(ar.length, "artists"))}<div class="stack">${ar.slice(0, 3).map(artistRow).join("")}</div>` : ""}</div>
<div>${r.so.length ? `${section(t("lib_canciones"), all(r.so.length, "songs"))}${songTable("search", r.so.slice(0, 5), { kind: "pl", from: { k: "search", name: q } })}` : ""}</div></div>
${r.al.length ? `${section(t("lib_albumes"), all(r.al.length, "albums"))}<div class="shelf" data-rove="grid">${r.al.slice(0, 8).map(a => albumTile(a, { sub: tileMeta(a) })).join("")}</div>` : ""}
${S.demo === "error" && ["all", "tidal"].includes(S.search.scope) ? tidalDown() : r.cat.length ? `${section(t("search_tidal"), `<span class="hint">${t("search_tidal_note")}</span>`)}<div class="shelf" data-rove="grid">${r.cat.map(catalogTile).join("")}</div>` : ""}`;
  }
  return `<div class="libtop">${searchHead()}</div><div class="libbody"><div class="scr" data-scroll="main:${S.at}" tabindex="-1"><div class="inner">${body}</div></div></div>`;
} };
PAGES["buscar-todo"] = { tab: "buscar", html: ({ id = "songs" }) => {
  const r = results(), n = { artists: r.ar.length, albums: r.al.length, songs: r.so.length }[id];
  const body = id === "artists" ? `<div class="stack">${r.ar.map(artistRow).join("")}</div>` : id === "albums" ? `<div class="tiles" data-rove="grid">${r.al.map(a => albumTile(a, { sub: tileMeta(a) })).join("")}</div>` : songTable("searchall", r.so, { from: { k: "search", name: S.search.q } });
  return page(head(t({ artists: "lib_artistas", albums: "lib_albumes", songs: "lib_canciones" }[id]), t("n_for", n, esc(S.search.q))) + (S.demo === "loading" ? skRows(8) : body));
} };
