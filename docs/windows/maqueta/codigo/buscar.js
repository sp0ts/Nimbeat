// Buscar: lo que cae del buscador de la barra de título, y la página con todos los resultados.

const plain = s => s.normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLowerCase();
/** Con música propia y de Tidal, se busca en todo, en una de las dos partes o en una fuente propia (D-349). Sin Tidal, en cada fuente. */
const grouping = () => ownSources().length > 0 && !!tidalSource();
const scopes = () => grouping() ? ["all", "own", "streaming", ...(ownSources().length > 1 ? ownSources().map(s => s.id) : [])] : S.sources.length > 1 ? ["all", ...S.sources.map(s => s.id)] : [];
const scopeNow = () => scopes().includes(S.search.scope) ? S.search.scope : "all";
const scopeName = k => k === "all" ? t("scope_all") : k === "own" ? t("lib_mine") : k === "streaming" ? t("lib_streaming") : src(k).name;
const scopeChips = () => scopes().length ? `<div class="chips" role="radiogroup" aria-label="${esc(t("search_in"))}" data-rove="x">${scopes().map(k => `<button class="fchip" role="radio" aria-checked="${k === scopeNow()}" aria-pressed="${k === scopeNow()}" ${act("scope", k)}>${["all", "own", "streaming"].includes(k) ? "" : dot(k)}${esc(scopeName(k))}</button>`).join("")}</div>` : "";
/**
 * Lo encontrado donde se busca ahora. Al buscar en todo, `groups` lo separa en Mi música y Streaming: lo que está en las dos partes sale
 * en las dos, y el mejor resultado no se repite.
 */
function results(q = S.search.q) {
  const words = plain(q).split(/\s+/).filter(Boolean), scope = scopeNow();
  const has = text => words.every(w => plain(text).includes(w));
  if (!words.length || S.demo === "empty") return { none: true, ar: [], al: [], so: [], cat: [], top: null };
  const find = where => {
    const pool = owned().filter(where), ar = artists().filter(x => has(x) && pool.some(a => a.a === x)), al = pool.filter(a => has(a.t + " " + a.a));
    return { ar, al, so: pool.flatMap(a => a.tr.map((title, i) => has(title + " " + a.a) ? [a.id, i] : null).filter(Boolean)) };
  };
  const { ar, al, so } = find(a => scope === "all" || (scope === "own" ? isOwn(a) : scope === "streaming" ? inStreaming(a) : a.src.includes(scope)));
  const cat = S.demo !== "error" && ["all", "streaming", tidalSource()?.id].includes(scope) && tidalSource() ? CATALOG.filter(c => has(c.t + " " + c.a)) : [];
  const starts = text => plain(text).split(/\s+/).some(w => words.some(x => w.startsWith(x)));
  const top = ar[0] && starts(ar[0]) ? ["artist", ar[0]] : al[0] ? ["album", al[0].id] : so[0] ? ["song", so[0]] : null;
  const group = (k, where) => {
    const g = find(where), rest = { k, ar: g.ar.filter(x => !(top?.[0] === "artist" && top[1] === x)), al: g.al.filter(a => !(top?.[0] === "album" && top[1] === a.id)), so: g.so.filter(s => !(top?.[0] === "song" && sameSong(s, top[1]))) };
    return { ...rest, n: rest.ar.length + rest.al.length + rest.so.length };
  };
  return { ar, al, so, cat, top, groups: scope === "all" && grouping() ? [group("own", isOwn), group("streaming", inStreaming)].filter(g => g.n) : null, none: !ar.length && !al.length && !so.length && !cat.length };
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
  // En un grupo van mezclados un artista, un álbum y canciones: cada uno dice qué es.
  const songItem = s => { const { a, t: title, d } = songOf(s); return item("findsong", undefined, `data-id="${s.join(":")}" data-ctx="track"`, cv(a.id, 32, 4), title, `${esc(a.a)} · ${esc(a.t)}`, `<span class="num fq">${mmss(d)}</span>`); };
  const albumItem = (a, kind, part) => item("go", "album", `data-id="${a.id}" data-ctx="album"${ofPart(part)}`, cv(a.id, 32, 4), a.t, `${kind ? t("kind_album") + " · " : ""}${esc(a.a)} · ${a.y}`, `<span class="num fq">${dec(a.q)}</span>`);
  const artistItem = (x, kind, part) => item("go", "artista", `data-id="${esc(x)}" data-ctx="artist"${ofPart(part)}`, avatar(x, 32), x, (kind ? t("kind_artist") + " · " : "") + count("albums", albumsBy(x).length));
  const part = (label, list) => list.length ? `<p class="flab">${t(label)}</p>${list.join("")}` : "";
  let body;
  if (S.demo === "loading" && q) body = `<p class="flab" role="status">${t("loading")}</p>`;
  else if (!q) body = S.search.recent.length ? `<div class="flab two"><span>${t("search_recent")}</span>${link(t("search_clear"), "clearrecent")}</div>${S.search.recent.map(x => item("findrecent", x, "", `<span class="ico">${ic("clock", 15)}</span>`, x, "")).join("")}` : `<p class="flab">${t("search_no_recent")}</p>`;
  else if (r.none) body = `<p class="fnone"><b>${t("search_none", esc(q))}</b><span>${t(S.demo === "empty" ? "home_empty_body" : "search_none_body")}</span></p>`;
  else body = (r.groups ? (r.top?.[0] === "artist" ? part("top_result", [artistItem(r.top[1], true)]) : "") + r.groups.map(g => { const [ar, al, so] = r.groups.length > 1 ? [1, 1, 1] : [1, 2, 3]; return part(g.k === "own" ? "lib_mine" : "lib_streaming", [...g.ar.slice(0, ar).map(x => artistItem(x, true, g.k)), ...(r.top?.[0] === "album" ? [album(r.top[1]), ...g.al].filter(a => g.k === "own" ? isOwn(a) : inStreaming(a)) : g.al).slice(0, al).map(a => albumItem(a, true, g.k)), ...g.so.slice(0, so).map(songItem)]); }).join("")
    : part("lib_artistas", r.ar.slice(0, 2).map(x => artistItem(x))) + part("lib_albumes", r.al.slice(0, 3).map(a => albumItem(a))) + part("lib_canciones", r.so.slice(0, 4).map(songItem))) + part("search_tidal", r.cat.slice(0, 2).map(c => item("go", "tidal-album", `data-id="${c.id}" data-ctx="catalog"`, cv(c.id, 32, 4), c.t, `${esc(c.a)} · ${c.y}`)));
  return `<div class="finder" data-rove="y">${q && S.demo !== "empty" ? scopeChips() : ""}${body}${q && !r.none && S.demo !== "loading" ? `<button class="fall" ${act("findall")}><span>${t("ui_find_all")}</span><kbd>${t("key_enter")}</kbd></button>` : ""}</div>`;
}

/** Lo encontrado en una parte de la biblioteca: un artista, álbumes y canciones. «Ver todo» busca solo en ella. */
function foundGroup({ k, ar, al, so, n }, q) {
  const cards = [...ar.slice(0, 1).map(x => ["artist", "artista", x, avatar(x, 48), x, `${t("kind_artist")} · ${count("albums", albumsIn(x, k).length)}`, "playartist"]), ...al.slice(0, 4 - Math.min(1, ar.length)).map(a => ["album", "album", a.id, cv(a.id, 48, 4), a.t, `${t("kind_album")} · ${esc(a.a)} · ${a.y}`, "playalbum"])], songs = so.slice(0, 5);
  return `<section>${section(scopeName(k), (k === "streaming" ? `<span class="hint">${t("search_saved")}</span>` : "") + (n > cards.length + songs.length ? link(t("see_all_n", n), "scope", k, { icon: "chev", more: `aria-label="${esc(t("see_all_of", scopeName(k)))}"` }) : ""))}${cards.length ? `<div class="quick">${cards.map(([ctx, go, id, pic, name, sub, play]) => `<div class="qk" data-ctx="${ctx}" data-id="${esc(id)}"><button class="open" ${act("go", go, `data-id="${esc(id)}"${ofPart(k)}`)}>${pic}<span class="tx"><b>${esc(name)}</b><span class="num">${sub}</span></span></button>${ib("play", t("play_x", name), play, id, { kind: "playover", size: 14 })}</div>`).join("")}</div>` : ""}${songs.length ? songTable("search:" + k, songs, { heads: false, from: { k: "search", name: q }, part: k }) : ""}</section>`;
}

PAGES.buscar = () => {
  const q = S.search.q.trim(), r = results(), top = S.demo === "empty" || !S.sources.length ? "" : scopeChips() && `<div class="dcmd">${scopeChips()}</div>`, scope = scopeNow();
  const found = body => `<div class="libtop">${head(q ? t("ui_results", esc(q)) : t("tab_search"), q ? "" : t("ui_search_where"))}${q ? top : ""}</div><div class="libbody"><div class="scr" data-scroll="main:${S.at}" tabindex="-1"><div class="inner">${body}</div></div></div>`;
  if (S.demo === "loading") return found(`<p class="vh" role="status">${t("loading")}</p>${skRows(8)}`);
  if (S.demo === "empty" && !q) return found(emptyLibrary());
  if (!q) return found(`<div class="recent"><section>${section(t("search_recent"), S.search.recent.length ? link(t("search_clear"), "clearrecent") : "")}${S.search.recent.length ? `<div class="stack">${S.search.recent.map(x => `<button class="dir" ${act("recent", x)}>${ic("clock", 16)}<span class="tx"><b>${esc(x)}</b></span></button>`).join("")}</div>` : `<p class="hint">${t("search_no_recent")}</p>`}</section><section class="card tip">${ic("info")}<p>${t("search_tip")}</p><p>${t("search_tip2")}</p></section></div>${shelf(t("keep_listening"), byPlayed().slice(0, 8), "historial")}${shelf(t("recently_added"), byAdded().slice(0, 8), "agregados")}`);
  if (r.none) return found(emptyState(t("search_none", esc(q)), t(scope === "all" ? "search_none_body" : "search_none_in", scopeName(scope)), scope !== "all" ? btn(t("search_all"), "scope", "all", { kind: "sec" }) : btn(t("clear_search"), "clearq", undefined, { kind: "sec" })));
  const all = (n, k, max) => n > max ? link(t("see_all_n", n), "go", "buscar-todo", { more: `data-id="${k}"`, icon: "chev" }) : "", side = room() >= 600, rest = r.ar.filter(x => !(r.top?.[0] === "artist" && r.top[1] === x));
  const few = rest.length || r.al.length > 2 ? [] : r.al.filter(a => !(r.top?.[0] === "album" && r.top[1] === a.id));
  return `<div class="libtop">${head(t("ui_results", esc(q)), [r.ar.length && count("ui_artists", r.ar.length), r.al.length && count("albums", r.al.length), r.so.length && count("songs", r.so.length)].filter(Boolean).join(" · "))}${top}${S.demo === "error" ? nasBanner() : ""}</div><div class="libbody"><div class="scr" data-scroll="main:${S.at}" tabindex="-1"><div class="inner">
${r.groups ? (r.top ? `<h2 class="glab">${t("top_result")}</h2>${topResult(r.top)}` : "") + r.groups.map(g => foundGroup(g, q)).join("") : `<div class="dfound${side ? "" : " one"}">${r.top ? `<section><h2 class="glab">${t("top_result")}</h2>${topResult(r.top)}</section>` : ""}${rest.length ? `<section><h2 class="glab">${t("lib_artistas")}</h2><div class="stack">${rest.slice(0, 2).map(artistRow).join("")}</div></section>` : few.length ? `<section><h2 class="glab">${t("lib_albumes")}</h2><div class="stack">${few.map(a => `<button class="dir" ${act("go", "album", `data-id="${a.id}"`)} data-ctx="album" data-id="${a.id}">${cv(a.id, 36, 4)}<span class="tx"><b>${esc(a.t)}</b><span class="num">${esc(a.a)} · ${a.y} · ${quality(a)}</span></span>${ic("chev", 14)}</button>`).join("")}</div></section>` : ""}</div>
${r.so.length ? `${section(t("lib_canciones"), all(r.so.length, "songs", 8))}${songTable("search", r.so.slice(0, 8), { from: { k: "search", name: q } })}` : ""}
${r.al.length && !few.length ? `${section(t("lib_albumes"), all(r.al.length, "albums", 6))}<div class="shelf" data-rove="grid">${r.al.slice(0, 8).map(a => albumTile(a, { sub: tileMeta(a) })).join("")}</div>` : ""}`}
${S.demo === "error" && tidalSource() && ["all", "streaming"].includes(scope) ? tidalDown() : r.cat.length ? `${section(t("search_tidal"), `<span class="hint">${t("search_tidal_note")}</span>`)}<div class="shelf" data-rove="grid">${r.cat.map(catalogTile).join("")}</div>` : ""}</div></div></div>`;
};
PAGES["buscar-todo"] = ({ id = "songs", q }) => {
  const r = results(q), n = { artists: r.ar.length, albums: r.al.length, songs: r.so.length }[id];
  const body = id === "artists" ? `<div class="stack people2">${r.ar.map(artistRow).join("")}</div>` : id === "albums" ? `<div class="tiles" data-rove="grid">${r.al.map(a => albumTile(a, { sub: tileMeta(a) })).join("")}</div>` : songTable("searchall", r.so, { from: { k: "search", name: q } });
  return page(head(t({ artists: "lib_artistas", albums: "lib_albumes", songs: "lib_canciones" }[id]), scopeNow() === "all" ? t("n_for", n, esc(q)) : t("n_for_in", n, esc(q), esc(scopeName(scopeNow())))) + (S.demo === "loading" ? skRows(8) : body));
};
