// Playlists: ver, editar, revisar coincidencias, actualizar desde un enlace, importar y Me gusta.

const playlist = id => S.playlists.find(p => p.id === id);
const originName = p => ({ tidal: "Tidal", spotify: "Spotify", m3u: "M3U", jellyfin: "Jellyfin" })[p.from];
const matched = p => p.missing ? p.n + p.missing.length : p.n;

const playlistTiles = () => S.playlists.length ? `<div class="tiles" data-rove="grid">${S.playlists.map(p => `<div class="tile" data-tile data-ctx="playlist" data-id="${p.id}"><span class="cvw"><button class="cv" ${act("go", p.id === "liked" ? "me-gusta" : "playlist", `data-id="${p.id}"`)} tabindex="-1" aria-hidden="true">${plArt(p)}</button>${ib("play", t("play_x", plName(p)), "playlist", p.id, { kind: "playover", size: 18 })}</span><button class="name" ${act("go", p.id === "liked" ? "me-gusta" : "playlist", `data-id="${p.id}"`)}>${esc(plName(p))}</button><span class="sub">${p.missing ? `<span class="warnt">${t("pl_partial_tile", p.n, matched(p), p.missing.length)}</span>` : `<span class="cut">${count("songs", p.n)}${p.from ? " · " + t("from_x", originName(p)) : ""}</span>`}</span></div>`).join("")}</div>`
  : emptyState(t("pl_none"), t("pl_none_body"), btn(t("new_playlist"), "dialog", "playlist-nueva", { icon: "plus" }) + btn(t("import"), "dialog", "importar", { kind: "sec", icon: "link" }));

const qualityMix = ([hi, cd, lossy]) => `<div class="mixw"><div class="mix" aria-hidden="true"><i class="ok" style="flex:${hi}"></i><i class="mid" style="flex:${cd}"></i><i class="low" style="flex:${lossy}"></i></div><p class="num"><span><i class="k ok"></i>${t("n_hires", hi)}</span>${cd ? `<span><i class="k mid"></i>${t("n_cd", cd)}</span>` : ""}${lossy ? `<span><i class="k low"></i>${t("n_lossy", lossy)}</span>` : ""}</p></div>`;

function playlistPage(p) {
  if (S.demo === "loading") return page(`<div class="split alb"><div class="side">${sk("100%", 0, 20, "square")}${sk("70%", 22)}${sk("45%", 14)}</div><div>${skRows(9)}</div></div>`);
  const liked = p.id === "liked", mine = !p.readOnly && !liked, off = S.demo === "error";
  const origin = p.readOnly ? t("pl_readonly") : p.from ? t("pl_imported", t("days_ago", 6)) : "";
  const buttons = playButtons("playlist", "shuffleplaylist", p.id, `${mine ? ib("edit", t("pl_edit"), "go", "playlist-editar", { more: `data-id="${p.id}"` }) : ""}${ib("more", t("more_x", plName(p)), "ctxplaylist", p.id)}`);
  const notices = (p.missing ? banner("warn", "info", t("pl_matched", p.n, matched(p)), t("pl_not_found", p.missing.length), link(t("pl_review"), "go", "revisar-coincidencias", { more: `data-id="${p.id}"` })) : "")
    + (p.readOnly ? banner("ok", "lock", t("pl_readonly_title"), t("pl_readonly_body"), link(t("duplicate"), "duplicate", p.id)) : "") + (off ? nasBanner() : "");
  const songs = p.songs.length ? songTable("pl:" + p.id, p.songs, { from: { k: "playlist", id: p.id }, pins: p.pins, tidal: p.from === "tidal", drag: mine ? "playlist:" + p.id : false }) : emptyState(t("pl_empty"), t("pl_empty_body"), btn(t("pl_add_songs"), "dialog", "agregar-canciones", { icon: "plus", more: `data-id="${p.id}"` }));
  return page(`<div class="split alb pl"><div class="side">${plArt(p, "big")}<div class="meta"><h1>${esc(plName(p))}</h1>${p.desc ? `<p>${esc(L(p.desc))}</p>` : ""}<p class="num">${count("songs", p.n)}${p.from ? ` · ${t("from_x", originName(p))} · ${origin}` : ""}</p>${p.n ? qualityMix(p.mix) : ""}${buttons}
<div class="row">${liked ? "" : `<button class="from" ${act("dialog", "regla-copias", `data-id="${p.id}"`)}>${ic("copies", 16)}<span>${t("pl_rule")}: <b>${t("cr_" + (p.rule || "settings"))}</b></span>${ic("chev", 14)}</button>`}</div>${mine ? `<div class="row">${btn(t("pl_add_songs"), "dialog", "agregar-canciones", { kind: "sec small", icon: "plus", more: `data-id="${p.id}"` })}${p.from === "spotify" ? btn(t("update"), "go", "actualizar-enlace", { kind: "sec small", icon: "refresh", more: `data-id="${p.id}"` }) : ""}</div>` : ""}</div></div>
<div class="tracks">${notices}${selecting() ? selectionBar() : ""}${songs}${p.n > p.songs.length ? `<p class="foot">${t("sample_of", p.songs.length, p.n)}</p>` : ""}</div></div>`);
}
PAGES.playlist = { tab: "biblioteca", html: ({ id }) => S.demo === "empty" ? page(emptyState(t("pl_none"), t("pl_none_body"), btn(t("new_playlist"), "dialog", "playlist-nueva", { icon: "plus" }))) : playlistPage(playlist(id) || S.playlists[1]) };
PAGES["me-gusta"] = { tab: "biblioteca", html: () => S.demo === "empty" ? page(head(t("liked")) + emptyState(t("liked_none"), t("liked_none_body"), "", likedArt("hug"))) : playlistPage(playlist("liked")) };

PAGES["playlist-editar"] = { tab: "biblioteca", html: ({ id }) => {
  const p = playlist(id) || S.playlists[1];
  return page(`${head(t("pl_edit"), esc(plName(p)), btn(t("done"), "go", "playlist", { more: `data-id="${p.id}"`, icon: "check" }))}<div class="split alb"><div class="side">${plArt(p, "big")}<div class="meta edit"><div class="row">${btn(t("pl_change_image"), "note", "pl_image_note", { kind: "sec small" })}</div>${field("plname", t("name"), p.t, { more: `data-r="plname" data-v="${p.id}"` })}${field("pldesc", t("description"), p.desc ? L(p.desc) : "", { hint: t("pl_desc_hint"), more: `data-r="pldesc" data-v="${p.id}"` })}<p class="foot">${t("pl_no_image")}</p></div></div>
<div class="tracks"><p class="foot">${t("pl_drag_note")}</p><div class="editlist" data-rove="y" data-reorder="playlist:${p.id}">${p.songs.map((s, n) => { const { a, t: title } = songOf(s); return `<div class="erow" data-row data-key="${n}" data-scope="edit"><span class="grip" data-grip>${ic("drag", 18)}</span>${cv(a.id, 40)}<span class="tx"><b>${esc(title)}</b><span>${esc(a.a)} · ${esc(a.t)}</span></span>${ib("up", t("move_up_x", title), "plmove", n, { kind: "plain small", size: 16, more: `data-d="-1" data-id="${p.id}" ${n ? "" : "disabled"}` })}${ib("down", t("move_down_x", title), "plmove", n, { kind: "plain small", size: 16, more: `data-d="1" data-id="${p.id}" ${n < p.songs.length - 1 ? "" : "disabled"}` })}${ib("x", t("remove_x", title), "plremove", n, { kind: "plain small", size: 16, more: `data-id="${p.id}"` })}</div>`; }).join("")}</div></div></div>`);
} };

const missingRow = (m, n, right) => `<div class="erow"><span class="cv likedart">${ic("note", 18)}</span><span class="tx"><b>${esc(m[0])}</b><span>${esc(m[1])} · <span class="num">${mmss(m[2])}</span></span></span>${right}</div>`;
PAGES["revisar-coincidencias"] = { tab: "biblioteca", html: ({ id }) => {
  const p = playlist(id) || playlist("dom"), left = p.missing || [];
  return page(`${head(t("rev_title"), `${esc(p.t)} · ${t("pl_matched", p.n, matched(p))}`, S.sources.some(s => s.kind === "tidal") && left.length ? btn(t("rev_tidal"), "note", "rev_tidal_note", { kind: "sec", icon: "wave" }) : "")}
${left.length ? `<h2 class="glab">${t("rev_missing", left.length)}</h2><div class="group">${left.map((m, n) => missingRow(m, n, `${n === 2 ? `<span class="tag">${t("rev_candidates", 2)}</span>` : ""}${btn(t("rev_link"), "dialog", "vincular", { kind: "sec small", icon: "link", more: `data-id="${p.id}" data-n="${n}"` })}`)).join("")}</div>` : banner("ok", "check", t("rev_all_done"), "")}
<h2 class="glab">${t("rev_fuzzy")}</h2><div class="group"><div class="erow">${cv("clara", 40)}<span class="tx"><b>${esc("Domingo entero")}</b><span>${t("rev_fuzzy_note", "Domingo entero (demo)")}</span></span>${btn(t("rev_change"), "dialog", "vincular", { kind: "sec small", more: `data-id="${p.id}" data-n="0"` })}${btn(t("rev_ok"), "note", "rev_ok_note", { kind: "sec small", icon: "check" })}</div></div><p class="foot">${t("rev_foot")}</p>`, "narrow");
} };

PAGES["actualizar-enlace"] = { tab: "biblioteca", html: ({ id }) => {
  const p = playlist(id) || playlist("dom");
  if (S.demo === "loading") return page(head(t("upd_title"), esc(p.t)) + skRows(6), "narrow");
  if (S.demo === "error") return page(head(t("upd_title"), esc(p.t)) + banner("bad", "info", t("upd_partial"), t("upd_partial_body"), link(t("retry"), "retry")), "narrow");
  return page(`${head(t("upd_title"), `${esc(p.t)} · ${t("from_x", "Spotify")}`, btn(t("upd_apply", UPDATE.fresh.length, S.form.updkeep ? 0 : UPDATE.gone.length), "updapply", p.id))}
<h2 class="glab">${t("upd_new", UPDATE.fresh.length)}</h2><div class="group">${UPDATE.fresh.map(s => { const { a, t: title, d } = songOf(s); return `<div class="erow">${cv(a.id, 40)}<span class="tx"><b>${esc(title)}</b><span>${esc(a.a)}</span></span><span class="num">${mmss(d)}</span></div>`; }).join("")}</div><p class="foot">${t("upd_new_note")}</p>
<h2 class="glab">${t("upd_removed", UPDATE.gone.length)}</h2><div class="group">${UPDATE.gone.map(s => { const { a, t: title } = songOf(s); return `<div class="erow">${cv(a.id, 40)}<span class="tx"><b>${esc(title)}</b><span>${esc(a.a)}</span></span></div>`; }).join("")}${row(t("upd_remove_too"), t("upd_manual"), segment(t("upd_remove_too"), [["", t("upd_remove")], ["1", t("upd_keep")]], S.form.updkeep || "", "form", `data-k="updkeep"`))}</div>`, "narrow");
} };
