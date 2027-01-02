// Inicio, las vistas de «Ver todo» y el historial de escucha.

const greeting = () => { const h = TOOL.frozen ? 21 : new Date().getHours(); return t(h < 12 ? "greeting_morning" : h < 19 ? "greeting_afternoon" : "greeting_evening"); };
const nasBanner = () => banner("warn", "info", t("nas_off"), t("nas_off_body", 112, 1180), link(t("retry"), "retry"));
const dropboxBanner = () => banner("bad", "cloud", t("sign_in_again_x", "Dropbox"), t("songs_paused", 1712), link(t("reconnect"), "dialog", "conectar-dropbox"));
/** Sin música: las formas de agregarla, a la vista. */
const emptyLibrary = () => `<div class="firstrun">${cloud("dashed", { sources: [] })}<h2>${t("home_empty_title")}</h2><p>${t("home_empty_body")}</p><div class="kinds">${kindButton("pc")}${kindButton("dropbox")}${bigKind("server", "add_server", "add_server_note", "elegir-servidor")}${bigKind("drive", "kind_network", "add_network_note", "conectar-smb")}${kindButton("tidal")}${bigKind("star", "run_setup", "ab_setup_note", 1, "setup")}</div></div>`;
const bigKind = (icon, title, note, v, a = "dialog") => `<button class="kind" ${act(a, v)}><span class="ico">${ic(icon)}</span><span class="tx"><b>${t(title)}</b><span>${t(note)}</span></span></button>`;

const finishCard = () => S.unfinished == null ? "" : `<div class="card finish"><div class="tx"><b>${t("card_title")}</b><span>${t("card_body", S.unfinished, 4)}</span><span class="load"><i style="width:${S.unfinished * 25}%"></i></span></div>${btn(t("card_continue"), "setup", Math.max(1, S.unfinished + 1), { kind: "small" })}${btn(t("not_now"), "dismisssetup", undefined, { kind: "sec small" })}</div>`;
const byPlayed = () => owned().sort((a, b) => a.played - b.played);
/** Lo que llegó hace poco a las fuentes propias: la primera carga de Tidal no lo llena (D-349). */
const byAdded = () => owned().filter(isOwn).sort((a, b) => a.added - b.added);
const forgotten = () => owned().filter(a => a.played > 180).sort((a, b) => a.played - b.played);

const shelf = (title, list, all, note = "") => !list.length ? "" : `<section class="shelfw">${section(title, (note ? `<span class="hint">${note}</span>` : "") + link(t("see_all"), "go", all, { icon: "chev", more: `aria-label="${esc(t("see_all_of", title))}"` }))}<div class="shelf" data-rove="grid">${list.map(a => albumTile(a)).join("")}</div></section>`;

PAGES.inicio = () => {
  const [k, text] = statusLine(), hello = right => head(greeting(), `<span class="status"><i class="st ${k}"></i>${text}${k === "ok" ? " · " + t("new_albums", byAdded().filter(a => a.added < 3).length) : ""}</span>`, right);
  if (S.demo === "empty" || !S.sources.length) return page(head(t("welcome")) + finishCard() + emptyLibrary());
  if (S.demo === "loading") return page(hello("") + `<div class="dhome"><section class="listening">${section(t("keep_listening"))}<div class="quick">${`<div class="qk">${sk("100%", 58, 6)}</div>`.repeat(9)}</div></section><section class="lib">${section(t("your_library"))}${sk("100%", 190, 8)}</section></div>${section(t("recently_added"))}${skGrid(8, "shelf")}${section(t("ui_heard"))}${skRows(6)}`);
  const heard = HISTORY.filter(r => r[0]).slice(0, 6), a = ALBUMS[0];
  const resume = !S.now && !S.fresh ? `<button class="card resume" ${act("resume")}>${cv(a.id, 48, 4)}<span class="tx"><b>${esc(a.tr[1])}</b><span>${t("resume_title")} · ${esc(a.a)} · ${t("track_of", 2, a.tr.length)}</span></span><i class="pp">${ic("play", 18)}</i></button>` : "";
  const all = (label, p) => link(t("see_all"), "go", p, { icon: "chev", more: `aria-label="${esc(t("see_all_of", label))}"` });
  return page(`${hello(S.fresh ? "" : btn(t("st_shuffle"), "shuffleeverything", undefined, { icon: "shuffle", kind: "sec small" }))}${S.demo === "error" ? nasBanner() : ""}${finishCard()}${resume}
<div class="dhome"><section class="listening">${section(t("keep_listening"), all(t("keep_listening"), "historial"))}${noHistory() ? `<p class="hint">${t("history_empty_body")}</p>` : `<div class="quick">${byPlayed().slice(0, 9).map(x => `<div class="qk" data-ctx="album" data-id="${x.id}"><button class="open" ${act("go", "album", `data-id="${x.id}"`)}>${cv(x.id, 48, 4)}<span class="tx"><b>${esc(x.t)}</b><span>${esc(x.a)}</span></span></button>${ib("play", t("play_x", x.t), "playalbum", x.id, { kind: "playover", size: 14 })}</div>`).join("")}</div>`}</section>
<section class="lib">${section(t("your_library"), link(t("sources"), "go", "fuentes", { icon: "chev" }))}<button class="card libc" ${act("go", "fuentes")} aria-label="${esc(count("songs", total()) + ", " + t("sources"))}">${cloud("home", { names: true })}<span class="tx">${tidalSource() ? `<span class="num"><b>${num(total(ownSources()))}</b> ${t("in_mine_lc")}</span><span class="num"><b>${num(tidalCount())}</b> ${t("in_streaming_lc")}</span>` : `<b class="num">${count("songs", total())}</b>${sharedCount() ? `<span class="num">${t("ui_shared", sharedCount())}</span>` : ""}`}</span></button></section></div>
${shelf(t("recently_added"), byAdded().slice(0, 8), "agregados", onlyMine())}${noHistory() ? "" : `<section class="shelfw">${section(t("ui_heard"), all(t("ui_heard"), "historial"))}${songTable("home", heard.map(r => [r[0], r[1]]), { heads: false, from: { k: "history" }, extra: heard.map(playedAt) })}</section>${shelf(t("rediscover"), forgotten().slice(0, 8), "redescubrir")}`}`);
};

/** Con Tidal conectado, lo nuevo dice que cuenta solo lo propio. */
const onlyMine = () => tidalSource() ? t("only_mine") : "";
/** Una vista de «Ver todo»: álbumes por grupos, en cuadrícula o en lista. */
const seeAll = (view, title, sub, cols, groups) => {
  const some = S.demo !== "empty" && S.sources.length, body = !some ? emptyLibrary() : view === "agregados" && !ownSources().length ? ownEmpty() : S.demo === "loading" ? S.ui.view[view] === "list" ? skRows(16) : skGrid(18) : albumGroups(view, groups(), cols);
  return titled(title, sub, body, some ? gridOrList(view) : "");
};
PAGES.agregados = () => seeAll("agregados", t("recently_added"), [t("added_sub"), onlyMine()].filter(Boolean).join(" · "), ["artist", "added", "tracks", "quality", "src", "time"], () => {
  const list = byAdded(), at = (a, b) => list.filter(x => x.added >= a && x.added < b);
  return [[t("this_week"), at(0, 7)], [t("earlier_month"), at(7, 24)], [t("month_nov"), at(24, 54)], [t("month_oct"), at(54, 999)]];
});
PAGES.redescubrir = () => seeAll("redescubrir", t("rediscover"), t("rediscover_sub"), ["artist", "played", "tracks", "quality", "src", "time"], () => {
  const list = forgotten(), at = (a, b) => list.filter(x => x.played >= a && x.played < b);
  return [[t("not_since", t("month_june")), at(180, 230)], [t("not_since", t("month_march")), at(230, 365)], [t("not_year"), at(365, 999)]];
});

/** Cuándo sonó: la hora, si fue hoy o ayer; después, el día de la semana y, desde hace una semana, la fecha (D-271). */
function playedAt([, , time, days]) {
  if (days < 2) return time;
  const day = new Date(TODAY); day.setDate(day.getDate() - days);
  const text = days < 7 ? t("dow_" + day.getDay()) : t("date_short", day.getDate(), t("mon_" + day.getMonth()));
  return `<span data-tip="${esc(text)}, ${time}">${text}</span>`;
}
const HISTORY_DAYS = [["today", 0, 0], ["yesterday", 1, 1], ["week", 2, 6], ["earlier", 7, 1e4]];

/** Lo más escuchado del mes, al lado del historial. */
const monthTop = () => `<div class="dextra one"><section><h2 class="glab">${t("month_title")}</h2><p class="hint">${t("plays_month", MONTH.length)}</p><div class="stack rank">${monthAlbums().slice(0, 6).map(([a, n]) => `<button class="dir" ${act("go", "album", `data-id="${a.id}"`)} data-ctx="album" data-id="${a.id}">${cv(a.id, 36, 4)}<span class="tx"><b>${esc(a.t)}</b><span>${esc(a.a)}</span></span><span class="num" data-tip="${esc(count("plays", n))}">${n}</span></button>`).join("")}</div></section></div>`;

/** El historial en una sola tabla, con el día como separador, de 100 en 100 (D-174). */
PAGES.historial = () => {
  if (!S.set.history) return titled(t("history"), t("history_sub"), emptyState(t("history_off"), t("history_off_body"), btn(t("turn_on"), "set", "history")));
  if (noHistory()) return titled(t("history"), t("history_sub"), emptyState(t("history_empty"), t("history_empty_body")));
  if (S.demo === "loading") return titled(t("history"), t("history_sub"), skRows(14));
  const rows = HISTORY.slice(0, S.ui.plays), songs = [], extra = [], before = {}, beside = room() >= 900;
  let last = "";
  for (const r of rows) {
    const [day] = HISTORY_DAYS.find(([, a, b]) => r[3] >= a && r[3] <= b), put = x => (before[songs.length] ||= []).push(x);
    if (day !== last) put(t("day_" + (last = day)));
    if (r[0]) { songs.push([r[0], r[1]]); extra.push(playedAt(r)); } else put({ src: r[1], when: playedAt(r) });
  }
  const more = HISTORY.length > rows.length ? `<div class="row morerows">${btn(t("history_more"), "moreplays", undefined, { kind: "sec small", icon: "down" })}<span class="hint num">${t("n_of", rows.length, HISTORY.length)}</span></div>` : "";
  return titled(t("history"), t("history_sub"), `<div class="dwith${beside ? " beside" : ""}"><div class="tracks">${songTable("hist", songs, { from: { k: "history" }, extra, before, space: beside ? room() - 300 : room() })}${more}<p class="foot">${t("history_foot")}</p></div>${monthTop()}</div>`, btn(t("clear_history"), "dialog", "borrar-historial", { kind: "sec small", icon: "trash" }));
};
