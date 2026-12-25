// Inicio, las vistas de «Ver todo» y el historial de escucha.

const greeting = () => { const h = TOOL.frozen ? 21 : new Date().getHours(); return t(h < 12 ? "greeting_morning" : h < 19 ? "greeting_afternoon" : "greeting_evening"); };
const nasBanner = () => banner("warn", "info", t("nas_off"), t("nas_off_body", 112, 1180), link(t("retry"), "retry"));
const dropboxBanner = () => banner("bad", "cloud", t("sign_in_again_x", "Dropbox"), t("songs_paused", 1712), link(t("reconnect"), "dialog", "conectar-dropbox"));
const addSource = () => btn(t("add_source"), "dialog", "agregar-fuente", { icon: "plus" });
const emptyLibrary = () => emptyState(t("home_empty_title"), t("home_empty_body"), addSource() + btn(t("run_setup"), "setup", 0, { kind: "sec" }), cloud("dashed", { sources: [] }));

const legend = () => {
  const list = [...S.sources].sort((a, b) => b.n - a.n), shown = list.length > 5 ? list.slice(0, 4) : list, rest = list.slice(shown.length);
  return `<div class="legend">${shown.map(s => `<button ${act("filter", s.id)} aria-label="${esc(t("see_source", s.name))}">${offline(s.id) ? `<i class="dot off"></i>` : dot(s.id)}<span class="cut">${esc(s.name)}</span>${offline(s.id) ? `<em>${t("offline_short")}</em>` : `<span class="num">${num(s.n)}</span>`}</button>`).join("")}${rest.length ? `<button ${act("go", "fuentes")}><i class="dot rest"></i><span>${t("n_more", rest.length)}</span><span class="num">${num(rest.reduce((n, s) => n + s.n, 0))}</span></button>` : ""}</div>`;
};
const finishCard = () => S.unfinished == null ? "" : `<div class="card finish"><div class="tx"><b>${t("card_title")}</b><span>${t("card_body", S.unfinished, 4)}</span><span class="load"><i style="width:${S.unfinished * 25}%"></i></span></div>${btn(t("card_continue"), "setup", Math.max(1, S.unfinished + 1), { kind: "small" })}${btn(t("not_now"), "dismisssetup", undefined, { kind: "sec small" })}</div>`;
const byPlayed = () => owned().sort((a, b) => a.played - b.played);
const byAdded = () => owned().sort((a, b) => a.added - b.added);
const forgotten = () => owned().filter(a => a.played > 180).sort((a, b) => a.played - b.played);

const shelf = (title, list, all) => `<section class="shelfw">${section(title, link(t("see_all"), "go", all, { icon: "chev", more: `aria-label="${esc(t("see_all_of", title))}"` }))}<div class="shelf" data-rove="grid">${list.map(a => albumTile(a)).join("")}</div></section>`;

PAGES.inicio = { tab: "inicio", html: () => {
  const [k, text] = statusLine(), hello = head(greeting(), `<span class="status"><i class="st ${k}"></i>${text}${k === "ok" ? " · " + t("new_albums", 3) : ""}</span>`);
  if (S.demo === "empty" || !S.sources.length) return page(head(t("welcome")) + finishCard() + emptyLibrary());
  if (S.demo === "loading") return page(hello + `<div class="hometop"><div class="card">${sk("40%", 16)}<div class="row">${sk(180, 130, 65)}<div class="col grow">${sk("80%", 12)}${sk("65%", 12)}${sk("72%", 12)}</div></div></div><div class="quick">${sk("100%", 76, 16).repeat(6)}</div></div>${section(t("recently_added"))}${skGrid(6)}`, "home");
  const a = ALBUMS[0];
  const resume = !S.now && !S.fresh ? `<button class="card resume" ${act("resume")}>${cv(a.id, 72, 14)}<span class="tx"><span>${t("resume_title")}</span><b>${esc(a.tr[1])}</b><span>${esc(a.a)} · ${t("track_of", 2, a.tr.length)} · ${t("yesterday_lc")}</span></span><i class="pp">${ic("play", 20)}</i></button>` : "";
  const quick = byPlayed().slice(0, 6);
  return page(`${hello}${S.demo === "error" ? nasBanner() : ""}${finishCard()}${resume}
<div class="hometop"><section class="card lib">${section(t("your_library"), link(t("sources"), "go", "fuentes", { icon: "chev" }))}<div class="cloudrow">${cloud("home", { names: true })}${legend()}</div><p class="foot"><b>${count("songs", total())}</b>${sharedCount() ? " · " + t("shared_summary", sharedCount()) : ""}</p></section>
<section class="listening">${section(t("keep_listening"), link(t("see_all"), "go", "historial", { icon: "chev", more: `aria-label="${esc(t("see_all_of", t("keep_listening")))}"` }))}${S.fresh ? `<p class="hint">${t("history_empty_body")}</p>` : `<div class="quick">${quick.map(x => `<div class="qk" data-ctx="album" data-id="${x.id}"><button class="open" ${act("go", "album", `data-id="${x.id}"`)}>${cv(x.id, 60, 12)}<span class="tx"><b>${esc(x.t)}</b><span>${esc(x.a)}</span></span></button>${ib("play", t("play_x", x.t), "playalbum", x.id, { kind: "playover", size: 16 })}</div>`).join("")}</div>`}</section></div>
${shelf(t("recently_added"), byAdded().slice(0, 8), "agregados")}${S.fresh ? "" : shelf(t("rediscover"), forgotten().slice(0, 8), "redescubrir")}`, "home");
} };

const groupedTiles = groups => groups.filter(g => g[1].length).map(([title, list]) => `<h2 class="glab">${title}</h2><div class="tiles" data-rove="grid">${list.map(a => albumTile(a, { sub: tileMeta(a) })).join("")}</div>`).join("");
const stateOr = (render, sk = () => skGrid(12)) => S.demo === "empty" ? emptyLibrary() : S.demo === "loading" ? sk() : render();

PAGES.agregados = { tab: "inicio", html: () => page(head(t("recently_added"), t("added_sub")) + stateOr(() => {
  const list = byAdded(), at = (a, b) => list.filter(x => x.added >= a && x.added < b);
  return groupedTiles([[t("this_week"), at(0, 7)], [t("earlier_month"), at(7, 24)], [t("month_nov"), at(24, 54)], [t("month_oct"), at(54, 999)]]);
})) };

PAGES.redescubrir = { tab: "inicio", html: () => page(head(t("rediscover"), t("rediscover_sub")) + stateOr(() => {
  const list = forgotten(), at = (a, b) => list.filter(x => x.played >= a && x.played < b);
  return groupedTiles([[t("not_since", t("month_june")), at(180, 230)], [t("not_since", t("month_march")), at(230, 365)], [t("not_year"), at(365, 999)]]);
})) };

PAGES.historial = { tab: "tu", html: () => you("historial", t("history"), t("history_sub"), !S.set.history ? emptyState(t("history_off"), t("history_off_body"), btn(t("turn_on"), "set", "history")) : nothingYet() ? emptyState(t("history_empty"), t("history_empty_body")) : S.demo === "loading" ? skRows(9)
  : HISTORY.map(([day, rows]) => `<h2 class="glab">${t("day_" + day)}</h2>${songTable("hist-" + day, rows.map(r => [r[0], r[1]]), { from: { k: "history" }, extra: rows.map(r => r[2]) })}`).join("") + `<p class="foot">${t("history_foot")}</p>`, !nothingYet() && S.demo !== "loading" ? btn(t("clear_history"), "dialog", "borrar-historial", { kind: "sec", icon: "trash" }) : "") };
