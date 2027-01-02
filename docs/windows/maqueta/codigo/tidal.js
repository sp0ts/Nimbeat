// Streaming: la página «Tidal», con lo de la cuenta, y su catálogo: mixes, novedades, álbum, artista y mix. Agregar (+) y Me gusta son cosas
// distintas (D-143).

/** La primera carga (D-349): mientras llegan las canciones, las tres etapas a la vista; después, una línea que se abre. */
function loadCard() {
  const { stage, done } = S.tload, songs = !stage, open = songs || S.ui.tload, now = loadTotal(stage), bar = `<span class="load"><i style="width:${loadPct()}%"></i></span>`, of = `<span class="num">${t("n_of", done, now)}</span>`;
  if (!open) return `<button class="card tload" ${act("tloadopen")} aria-expanded="false"><span class="lrow"><b>${t("td_load_doing_" + LOAD_STAGES[stage])}</b>${of}${ic("down", 16)}</span>${bar}</button>`;
  return `<div class="card tload" role="status"><span class="lrow"><span class="tx"><b>${t("td_load_title")}</b><span>${t("td_load_body")}</span></span>${songs ? "" : ib("up", t("td_load_less"), "tloadopen", undefined, { kind: "plain small", size: 16, more: `aria-expanded="true"` })}</span>${LOAD_STAGES.map((k, n) => `<span class="lrow ${n < stage ? "past" : n === stage ? "now" : ""}"><i class="lmark">${n < stage ? ic("check", 12) : ""}</i><b>${t("td_load_" + k)}</b>${n === stage ? of : `<span class="num">${n < stage ? num(loadTotal(n)) : t("td_load_later")}</span>`}</span>${n === stage ? bar : ""}`).join("")}</div>`;
}
const loadPaused = () => banner("warn", "info", t("td_paused_title"), t("td_paused_body"));
/** Lo que Tidal no entregó entero. */
const tidalIssues = () => banner("warn", "info", t("ts_not_synced", TIDAL_ISSUES.length), t("ts_incomplete"), link(t("ts_show_list"), "dialog", "tidal-no-sincronizado"));
const connectTidal = () => emptyState(t("td_connect_title"), `${t("td_connect_body")} ${t("td_connect_need")}`, btn(t("connect_x", "Tidal"), "dialog", "conectar-tidal", { icon: "wave" }));
/** La cuenta está conectada, pero todavía no tiene nada guardado. */
const tidalNothing = () => emptyState(t("td_none"), t("td_none_body"), btn(t("td_see_catalog"), "go", "catalogo", { icon: "globe" }));

PAGES.streaming = e => {
  const s = S.demo === "empty" ? null : tidalSource(), tab = e.id, load = S.tload, some = s && tidalCount() > 0;
  if (!s) return page(head(t("stream_tidal"), t("td_page_sub")) + connectTidal());
  if (S.sel.scope === "streaming-albumes") S.sel.ids = new Set([...S.sel.ids].filter(id => inFilter(album(id), "streaming")));
  const n = libraryCount("streaming"), sub = load && !load.paused && !load.stage ? t("td_load_subtitle", n, s.n) : count("songs", n) + (load ? "" : " · " + lower(s.busy ? t("updating_pct", 62) : t("synced_min", 12)));
  const content = S.demo === "loading" ? libLoading(tab) : tab === "playlists" ? { body: playlistsView(streamLists()) } : some ? LIBRARY[tab](e, "streaming") : load ? libLoading(tab) : { body: tidalNothing() };
  const plays = tab === "canciones" && some && S.demo !== "loading" && LISTS["streaming-canciones"]?.songs.length, right = plays ? btn(t("play_all"), "playlist-all", "streaming-canciones", { icon: "play", kind: "small" }) + btn(t("shuffle"), "shuffle-all", "streaming-canciones", { icon: "shuffle", kind: "sec small" }) : tab !== "playlists" && some ? btn(t("shuffle"), "shufflepart", "streaming", { icon: "shuffle", kind: "sec small" }) : "";
  const settings = plays ? ib("gear", t("td_settings"), "go", "fuente", { size: 16, more: `data-id="${s.id}"` }) : btn(t("td_settings"), "go", "fuente", { kind: "sec small", icon: "gear", more: `data-id="${s.id}"` });
  const bar = selecting() ? selectionBar() : tab === "playlists" ? `<span class="hint">${t("td_lists_note")}</span><span class="grow"></span>${orderBar(tab)}` : some ? `${filterBar()}<span class="grow"></span>${orderBar(tab)}` : "";
  return `<div class="libtop">${head(esc(s.name), sub, right + settings)}<div class="parttabs">${tabs(t("lib_streaming"), STREAM_TABS.map(k => [k, t("lib_" + k)]), tab, "streamtab")}</div>${bar ? `<div class="dcmd">${bar}</div>` : ""}${load ? load.paused ? loadPaused() : loadCard() : S.demo === "error" ? tidalIssues() : ""}</div>${libBody(content)}`;
};


const catalogTile = c => `<div class="tile" data-tile data-ctx="catalog" data-id="${c.id}"><span class="cvw"><button class="cv" ${act("go", "tidal-album", `data-id="${c.id}"`)} tabindex="-1" aria-hidden="true">${art(c.id)}</button>${seal(c)}${ib("play", t("play_x", c.t), "playalbum", c.id, { kind: "playover", size: 18 })}${ib(S.kept.has(c.id) ? "check" : "plus", t(S.kept.has(c.id) ? "td_remove_x" : "td_add_x", c.t), "keep", c.id, { kind: "tick keep", size: 14, on: S.kept.has(c.id) })}</span><button class="name" ${act("go", "tidal-album", `data-id="${c.id}"`)}>${esc(c.t)}</button><span class="sub"><span class="cut">${esc(c.a)}</span><span class="tmeta num">${c.y} · ${dec(c.q)}</span></span></div>`;
/** Lo que salió hace poco de los artistas que se siguen, primero lo último. */
const NEW_ALBUMS = () => CATALOG.filter(c => c.fresh !== undefined && S.following.has(c.a)).sort((x, y) => x.fresh - y.fresh);
const tidalDown = () => banner("bad", "cloud", t("tidal_down"), t("tidal_down_body"), link(t("retry"), "retry"));

const tidalCatalog = () => S.demo === "error" ? tidalDown() : `${section(t("td_for_you"))}<div class="quick four">${MIXES.map(m => `<div class="qk" data-ctx="mix" data-id="${m.id}"><button class="open" ${act("go", "tidal-mix", `data-id="${m.id}"`)}>${cv(m.cover, 48, 4)}<span class="tx"><b>${esc(L(m.t))}</b><span>${count("songs", m.songs.length)} · ${t("td_updated")}</span></span></button>${ib("play", t("play_x", L(m.t)), "playmix", m.id, { kind: "playover", size: 14 })}</div>`).join("")}</div>
${NEW_ALBUMS().length ? `${section(t("td_new"), `<span class="hint">${t("td_new_note")}</span>`)}<div class="tiles" data-rove="grid">${NEW_ALBUMS().map(catalogTile).join("")}</div>` : ""}
${section(t("td_like_yours"), `<span class="hint">${t("td_like_yours_note")}</span>`)}${songTable("tidalnew", ["c1", "c4", "c7", "c8"].flatMap(id => [[id, 0], [id, 2]]), { from: { k: "mix", name: "Tidal" }, tidal: true, heads: false })}`;
/** Lo que decide agregar y lo que hace el corazón, al lado de lo que se ve en el catálogo. */
const keepNote = () => `<section><h2 class="glab">${t("td_what")}</h2><p class="hint">${t("td_keep_note")}</p></section>`;
/** Una fila de portadas al final de un álbum o un mix, para seguir desde ahí: del catálogo o de la biblioteca. */
const alsoTiles = (title, ids) => `${section(title)}<div class="tiles" data-rove="grid">${ids.map(id => { const a = album(id); return CATALOG.includes(a) ? catalogTile(a) : albumTile(a, { sub: tileMeta(a) }); }).join("")}</div>`;
const catalogRow = c => `<button class="dir" ${act("go", "tidal-album", `data-id="${c.id}"`)} data-ctx="catalog" data-id="${c.id}">${cv(c.id, 36, 4)}<span class="tx"><b>${esc(c.t)}</b><span class="num">${c.y} · ${quality(c)}</span></span></button>`;
const heroLoading = (round = 6) => page(`<div class="dhero">${sk(148, 148, round)}<div class="col grow">${sk("50%", 24)}${sk("30%", 13)}${sk("36%", 32, 4)}</div></div>${skRows(10)}`);

PAGES["tidal-album"] = ({ id }) => {
  const c = album(id) || CATALOG[0], on = S.kept.has(c.id), liked = S.liked.has("td:" + c.id), list = artAlbum(c.id), more = CATALOG.filter(x => x.a === c.a && x !== c), beside = room() >= 900;
  if (S.demo === "loading") return heroLoading();
  if (S.demo === "error") return page(tidalDown());
  return page(`<div class="dhero" data-ctx="catalog" data-id="${c.id}"><span class="cv big">${art(c.id)}</span><div class="meta"><h1>${esc(c.t)}</h1><p class="num"><button class="link strong" ${act("go", "tidal-artista", `data-id="${esc(c.a)}"`)}>${esc(c.a)}</button> · ${c.y} · ${count("songs", c.tr.length)} · ${minutesOf(list)} · ${t("td_album")}</p>
<div class="row"><button class="from" ${act("dialog", "calidad-tidal")}>${dot("tidal")}<span>${t("plays_from", "<b>Tidal</b>")} · <span class="num">${quality(c)}</span></span>${ic("chev", 13)}</button></div>${playButtons("playalbum", "shufflealbum", c.id, btn(t(on ? "td_in_library" : "add"), "keep", c.id, { kind: on ? "sec on" : "sec", icon: on ? "check" : "plus", tip: t(on ? "td_remove_x" : "td_add_x", c.t) }) + ib(liked ? "heartf" : "heart", t("td_like_album"), "like", "td:" + c.id, { on: liked }) + ib("more", t("more_x", c.t), "ctxcatalog", c.id))}</div></div>
<div class="dwith${beside ? " beside" : ""}"><div class="tracks">${songTable("tidal:" + c.id, list, { kind: "alb", from: { k: "catalog", id: c.id }, usual: c.q, space: beside ? room() - 300 : room() })}</div><div class="dextra">${more.length ? `<section><h2 class="glab">${t("more_from", esc(c.a))}</h2><div class="stack">${more.slice(0, 4).map(catalogRow).join("")}</div></section>` : ""}${keepNote()}</div></div>${alsoTiles(t("td_new"), NEW_ALBUMS().filter(x => x.a !== c.a).slice(0, 5).map(x => x.id))}`);
};

PAGES["tidal-artista"] = ({ id }) => {
  const list = CATALOG.filter(c => c.a === id), first = list[0] || CATALOG[0], on = S.following.has(id), top = list.flatMap(c => [[c.id, 4], [c.id, 1]]).slice(0, 5), mine = albumsBy(id);
  if (S.demo === "error") return page(tidalDown());
  if (S.demo === "loading") return page(`<div class="ahead">${sk(72, 72, 36)}<div class="col grow">${sk("40%", 20)}${sk("25%", 12)}</div></div>${skRows(5)}${section(t("td_albums"))}${skGrid(6)}`);
  return page(`<div class="ahead"><span class="cv round" style="width:72px;height:72px">${art(first.id)}</span><div class="tx"><h1>${esc(id)}</h1><p>${t("td_artist")} · ${count("albums", list.length)} · ${t(on ? "td_following_note" : "td_not_following")}</p></div><div class="row acts">${btn(t("play"), "playalbum", first.id, { icon: "play" })}${btn(t(on ? "td_following" : "td_follow"), "follow", id, { kind: on ? "sec on" : "sec", icon: on ? "check" : "plus" })}</div></div>
${section(t("td_top"))}${songTable("tdtop:" + id, top, { from: { k: "artist", name: id }, tidal: true, heads: false })}${section(t("td_albums"))}<div class="tiles" data-rove="grid">${list.map(catalogTile).join("")}</div>${mine.length ? `${section(t("td_in_yours"), link(t("go_artist"), "go", "artista", { icon: "chev", more: `data-id="${esc(id)}"` }))}<div class="tiles" data-rove="grid">${mine.map(a => albumTile(a, { sub: tileMeta(a) })).join("")}</div>` : ""}`);
};

PAGES["tidal-mix"] = ({ id }) => {
  const m = MIXES.find(x => x.id === id) || MIXES[0], beside = room() >= 900;
  if (S.demo === "error") return page(tidalDown());
  if (S.demo === "loading") return heroLoading();
  return page(`<div class="dhero" data-ctx="mix" data-id="${m.id}"><span class="cv big">${art(m.cover)}</span><div class="meta"><h1>${esc(L(m.t))}</h1><p class="num">${t("td_mix")} · ${count("songs", m.songs.length)} · ${minutesOf(m.songs)} · ${t("td_updated")}</p>${playButtons("playmix", "shufflemix", m.id, btn(t("td_add_all"), "note", "td_added_all", { kind: "sec", icon: "plus" }))}</div></div>
<div class="dwith${beside ? " beside" : ""}"><div class="tracks">${songTable("mix:" + m.id, m.songs, { from: { k: "mix", name: L(m.t) }, tidal: true, space: beside ? room() - 300 : room() })}</div><div class="dextra"><section><h2 class="glab">${t("td_other_mixes")}</h2><div class="stack">${MIXES.filter(x => x !== m).map(x => `<button class="dir" ${act("go", "tidal-mix", `data-id="${x.id}" data-ctx="mix"`)}>${cv(x.cover, 36, 4)}<span class="tx"><b>${esc(L(x.t))}</b><span>${count("songs", x.songs.length)}</span></span></button>`).join("")}</div></section>${keepNote()}</div></div>${alsoTiles(t("td_mix_albums"), [...new Set(m.songs.map(x => x[0]))])}`);
};
