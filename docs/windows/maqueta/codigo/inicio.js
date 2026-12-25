// Inicio, las vistas de «Ver todo» y el historial de escucha.

const greeting = () => { const h = TOOL.frozen ? 21 : new Date().getHours(); return t(h < 12 ? "greeting_morning" : h < 19 ? "greeting_afternoon" : "greeting_evening"); };
const nasBanner = () => banner("warn", "info", t("nas_off"), t("nas_off_body", 112, 1180), link(t("retry"), "retry"));
const dropboxBanner = () => banner("bad", "cloud", t("sign_in_again_x", "Dropbox"), t("songs_paused", 1712), link(t("reconnect"), "dialog", "conectar-dropbox"));
const addSource = () => btn(t("add_source"), "dialog", "agregar-fuente", { icon: "plus" });
const emptyLibrary = () => emptyState(t("home_empty_title"), t("home_empty_body"), addSource() + btn(t("run_setup"), "setup", 0, { kind: "sec" }), cloud("dashed", { sources: [] }));

const finishCard = () => S.unfinished == null ? "" : `<div class="card finish"><div class="tx"><b>${t("card_title")}</b><span>${t("card_body", S.unfinished, 4)}</span><span class="load"><i style="width:${S.unfinished * 25}%"></i></span></div>${btn(t("card_continue"), "setup", Math.max(1, S.unfinished + 1), { kind: "small" })}${btn(t("not_now"), "dismisssetup", undefined, { kind: "sec small" })}</div>`;
const byPlayed = () => owned().sort((a, b) => a.played - b.played);
const byAdded = () => owned().sort((a, b) => a.added - b.added);
const forgotten = () => owned().filter(a => a.played > 180).sort((a, b) => a.played - b.played);

const shelf = (title, list, all) => `<section class="shelfw">${section(title, link(t("see_all"), "go", all, { icon: "chev", more: `aria-label="${esc(t("see_all_of", title))}"` }))}<div class="shelf" data-rove="grid">${list.map(a => albumTile(a)).join("")}</div></section>`;

PAGES.inicio = () => {
  const [k, text] = statusLine(), hello = right => head(greeting(), `<span class="status"><i class="st ${k}"></i>${text}${k === "ok" ? " · " + t("new_albums", 3) : ""}</span>`, right);
  if (S.demo === "empty" || !S.sources.length) return page(head(t("welcome")) + finishCard() + emptyLibrary());
  if (S.demo === "loading") return page(hello("") + `<div class="dhome"><section class="listening">${section(t("keep_listening"))}<div class="quick">${`<div class="qk">${sk("100%", 58, 6)}</div>`.repeat(9)}</div></section><section class="lib">${section(t("your_library"))}${sk("100%", 190, 8)}</section></div>${section(t("recently_added"))}${skGrid(8, "shelf")}${section(t("ui_heard"))}${skRows(6)}`);
  const heard = HISTORY.flatMap(([, rows]) => rows).slice(0, 6), a = ALBUMS[0];
  const resume = !S.now && !S.fresh ? `<button class="card resume" ${act("resume")}>${cv(a.id, 48, 4)}<span class="tx"><b>${esc(a.tr[1])}</b><span>${t("resume_title")} · ${esc(a.a)} · ${t("track_of", 2, a.tr.length)}</span></span><i class="pp">${ic("play", 18)}</i></button>` : "";
  const all = (label, p) => link(t("see_all"), "go", p, { icon: "chev", more: `aria-label="${esc(t("see_all_of", label))}"` });
  return page(`${hello(S.fresh ? "" : btn(t("st_shuffle"), "shuffleeverything", undefined, { icon: "shuffle", kind: "sec small" }))}${S.demo === "error" ? nasBanner() : ""}${finishCard()}${resume}
<div class="dhome"><section class="listening">${section(t("keep_listening"), all(t("keep_listening"), "historial"))}${S.fresh ? `<p class="hint">${t("history_empty_body")}</p>` : `<div class="quick">${byPlayed().slice(0, 9).map(x => `<div class="qk" data-ctx="album" data-id="${x.id}"><button class="open" ${act("go", "album", `data-id="${x.id}"`)}>${cv(x.id, 48, 4)}<span class="tx"><b>${esc(x.t)}</b><span>${esc(x.a)}</span></span></button>${ib("play", t("play_x", x.t), "playalbum", x.id, { kind: "playover", size: 14 })}</div>`).join("")}</div>`}</section>
<section class="lib">${section(t("your_library"), link(t("sources"), "go", "fuentes", { icon: "chev" }))}<button class="card libc" ${act("go", "fuentes")} aria-label="${esc(count("songs", total()) + ", " + t("sources"))}">${cloud("home", { names: true })}<span class="tx"><b class="num">${count("songs", total())}</b>${sharedCount() ? `<span class="num">${t("ui_shared", sharedCount())}</span>` : ""}</span></button></section></div>
${shelf(t("recently_added"), byAdded().slice(0, 8), "agregados")}${S.fresh ? "" : `<section class="shelfw">${section(t("ui_heard"), all(t("ui_heard"), "historial"))}${songTable("home", heard.map(r => [r[0], r[1]]), { heads: false, from: { k: "history" }, extra: heard.map(r => r[2]) })}</section>${shelf(t("rediscover"), forgotten().slice(0, 8), "redescubrir")}`}`);
};

const groupedTiles = groups => groups.filter(g => g[1].length).map(([title, list]) => `<h2 class="glab">${title}</h2><div class="tiles" data-rove="grid">${list.map(a => albumTile(a, { sub: tileMeta(a) })).join("")}</div>`).join("");
const stateOr = (render, sk = () => skGrid(12)) => S.demo === "empty" ? emptyLibrary() : S.demo === "loading" ? sk() : render();

PAGES.agregados = () => page(head(t("recently_added"), t("added_sub")) + stateOr(() => {
  const list = byAdded(), at = (a, b) => list.filter(x => x.added >= a && x.added < b);
  return groupedTiles([[t("this_week"), at(0, 7)], [t("earlier_month"), at(7, 24)], [t("month_nov"), at(24, 54)], [t("month_oct"), at(54, 999)]]);
}));

PAGES.redescubrir = () => page(head(t("rediscover"), t("rediscover_sub")) + stateOr(() => {
  const list = forgotten(), at = (a, b) => list.filter(x => x.played >= a && x.played < b);
  return groupedTiles([[t("not_since", t("month_june")), at(180, 230)], [t("not_since", t("month_march")), at(230, 365)], [t("not_year"), at(365, 999)]]);
}));

/** El historial en una sola tabla, con el día como separador. */
PAGES.historial = () => {
  if (!S.set.history) return titled(t("history"), t("history_sub"), emptyState(t("history_off"), t("history_off_body"), btn(t("turn_on"), "set", "history")));
  if (nothingYet()) return titled(t("history"), t("history_sub"), emptyState(t("history_empty"), t("history_empty_body")));
  if (S.demo === "loading") return titled(t("history"), t("history_sub"), skRows(14));
  const rows = HISTORY.flatMap(([, list]) => list), groups = {};
  let n = 0; for (const [day, list] of HISTORY) { groups[n] = t("day_" + day); n += list.length; }
  return titled(t("history"), t("history_sub"), songTable("hist", rows.map(r => [r[0], r[1]]), { from: { k: "history" }, extra: rows.map(r => r[2]), groups }) + `<p class="foot">${t("history_foot")}</p>`, btn(t("clear_history"), "dialog", "borrar-historial", { kind: "sec small", icon: "trash" }));
};
