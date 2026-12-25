// El catálogo de Tidal: mixes, novedades, álbum, artista y mix. Agregar (+) y Me gusta son cosas distintas (D-143).

const keepButton = (id, title, small = "") => { const on = S.kept.has(id); return ib(on ? "check" : "plus", t(on ? "td_remove_x" : "td_add_x", title), "keep", id, { kind: small || "", size: 16, on }); };
const catalogTile = c => `<div class="tile" data-tile data-ctx="catalog" data-id="${c.id}"><span class="cvw"><button class="cv" ${act("go", "tidal-album", `data-id="${c.id}"`)} tabindex="-1" aria-hidden="true">${art(c.id)}</button>${seal(c)}${ib("play", t("play_x", c.t), "playalbum", c.id, { kind: "playover", size: 18 })}${ib(S.kept.has(c.id) ? "check" : "plus", t(S.kept.has(c.id) ? "td_remove_x" : "td_add_x", c.t), "keep", c.id, { kind: "tick keep", size: 14, on: S.kept.has(c.id) })}</span><button class="name" ${act("go", "tidal-album", `data-id="${c.id}"`)}>${esc(c.t)}</button><span class="sub"><span class="cut">${esc(c.a)}</span><span class="tmeta num">${c.y} · ${dec(c.q)}</span></span></div>`;
const tidalDown = () => banner("bad", "cloud", t("tidal_down"), t("tidal_down_body"), link(t("retry"), "retry"));

const tidalCatalog = () => S.demo === "error" ? tidalDown() : `${row(t("td_card"), t("td_card_note", t("min_ago", 12)), `${btn(t("td_settings"), "go", "fuente", { kind: "sec small", more: `data-id="tidal"` })}`, { icon: "wave" }).replace("srow", "srow card")}
${section(t("td_for_you"))}<div class="tiles" data-rove="grid">${MIXES.map(m => `<div class="tile" data-tile><span class="cvw"><button class="cv" ${act("go", "tidal-mix", `data-id="${m.id}"`)} tabindex="-1" aria-hidden="true">${art(m.cover)}</button>${ib("play", t("play_x", L(m.t)), "playmix", m.id, { kind: "playover", size: 18 })}</span><button class="name" ${act("go", "tidal-mix", `data-id="${m.id}"`)}>${esc(L(m.t))}</button><span class="sub">${t("td_mix_sub")}</span></div>`).join("")}</div>
${section(t("td_new"), `<span class="hint">${t("td_new_note")}</span>`)}<div class="tiles" data-rove="grid">${CATALOG.filter(c => !c.known).map(catalogTile).join("")}</div>`;

PAGES["tidal-album"] = { tab: "biblioteca", html: ({ id }) => {
  const c = album(id) || CATALOG[0], on = S.kept.has(c.id), min = Math.round(c.d.reduce((x, y) => x + y) / 60);
  if (S.demo === "loading") return page(`<div class="split alb"><div class="side">${sk("100%", 0, 20, "square")}${sk("70%", 22)}</div><div>${skRows(7)}</div></div>`);
  if (S.demo === "error") return page(tidalDown());
  return page(`<div class="split alb"><div class="side"><span class="cv big">${art(c.id)}</span><div class="meta"><p class="kicker">${t("td_album")}</p><h1>${esc(c.t)}</h1><button class="link strong" ${act("go", "tidal-artista", `data-id="${esc(c.a)}"`)}>${esc(c.a)}</button><p class="num">${c.y} · ${count("songs", c.tr.length)} · ${min} min</p>
<button class="from" ${act("dialog", "calidad-tidal")}>${dot("tidal")}<span>${t("plays_from", "<b>Tidal</b>")} · <span class="num">${quality(c)}</span></span>${ic("chev", 14)}</button>${playButtons("playalbum", "shufflealbum", c.id, ib("more", t("more_x", c.t), "ctxcatalog", c.id))}
<div class="row">${btn(t(on ? "td_in_library" : "td_add"), "keep", c.id, { kind: on ? "sec on" : "sec", icon: on ? "check" : "plus" })}${ib(S.liked.has("td:" + c.id) ? "heartf" : "heart", t("td_like_album"), "like", "td:" + c.id, { on: S.liked.has("td:" + c.id) })}</div><p class="foot">${t("td_keep_note")}</p></div></div>
<div class="tracks">${songTable("tidal:" + c.id, c.tr.map((_, i) => [c.id, i]), { kind: "alb", from: { k: "catalog", id: c.id }, usual: c.q })}</div></div>`);
} };

PAGES["tidal-artista"] = { tab: "biblioteca", html: ({ id }) => {
  const list = CATALOG.filter(c => c.a === id), on = S.following.has(id), top = list.flatMap(c => [[c.id, 4], [c.id, 1]]).slice(0, 5);
  if (S.demo === "error") return page(tidalDown());
  if (S.demo === "loading") return page(`<div class="hero">${sk(168, 168, 84)}<div class="col grow">${sk("40%", 28)}${sk("25%", 14)}</div></div>${skGrid(5)}`);
  return page(`<div class="hero"><span class="cv round" style="width:168px;height:168px">${art((list[0] || CATALOG[0]).id)}</span><div class="tx"><p class="kicker">${t("td_artist")}</p><h1>${esc(id)}</h1><p>${count("albums", list.length)} · ${t(on ? "td_following_note" : "td_not_following")}</p><div class="row acts">${btn(t("play"), "playalbum", (list[0] || CATALOG[0]).id, { icon: "play" })}${btn(t(on ? "td_following" : "td_follow"), "follow", id, { kind: on ? "sec on" : "sec", icon: on ? "check" : "plus" })}</div></div></div>
${section(t("td_top"))}${songTable("tdtop:" + id, top, { from: { k: "artist", name: id } })}${section(t("lib_albumes"))}<div class="tiles" data-rove="grid">${list.map(catalogTile).join("")}</div>`);
} };

PAGES["tidal-mix"] = { tab: "biblioteca", html: ({ id }) => {
  const m = MIXES.find(x => x.id === id) || MIXES[0];
  if (S.demo === "error") return page(tidalDown());
  return page(`<div class="split alb"><div class="side"><span class="cv big">${art(m.cover)}</span><div class="meta"><p class="kicker">${t("td_mix")}</p><h1>${esc(L(m.t))}</h1><p class="num">${count("songs", m.songs.length)} · ${t("td_updated")}</p>${playButtons("playmix", "shufflemix", m.id)}<div class="row">${btn(t("td_add_all"), "note", "td_added_all", { kind: "sec small", icon: "plus" })}</div><p class="foot">${t("td_keep_note")}</p></div></div>
<div class="tracks">${S.demo === "loading" ? skRows(6) : songTable("mix:" + m.id, m.songs, { from: { k: "mix", name: L(m.t) }, tidal: true })}</div></div>`);
} };
