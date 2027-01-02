// Playlists: ver, editar, revisar coincidencias, actualizar desde un enlace, importar y Me gusta.

const playlist = id => S.playlists.find(p => p.id === id);
/** Las playlists de la cuenta de Tidal van en Streaming; las demás, en Playlists. Me gusta es una sola y está en las dos. */
const ownLists = () => S.playlists.filter(p => !p.account);
const streamLists = () => S.playlists.filter(p => p.id === "liked" || p.account);
const originName = p => ({ tidal: "Tidal", spotify: "Spotify", apple: "Apple Music", m3u: "M3U", jellyfin: "Jellyfin" })[p.from];
/** Si vino de un enlace que se puede volver a leer. Las de solo lectura las actualiza Tidal. */
const linked = p => ["spotify", "apple", "tidal"].includes(p.from) && !p.readOnly;
/** Lo que cambió en su enlace y todavía no está aplicado. */
const linkChanges = p => ({ fresh: UPDATE.fresh.filter(x => !p.songs.some(s => sameSong(s, x))), gone: p.songs.filter(s => UPDATE.gone.some(x => sameSong(s, x))) });
const matched = p => p.missing?.length ? p.n + p.missing.length : p.n;

const playlistGo = p => act("go", p.id === "liked" ? "me-gusta" : "playlist", `data-id="${p.id}"`);
const playlistTiles = list => `<div class="tiles" data-rove="grid">${list.map(p => `<div class="tile" data-tile data-ctx="playlist" data-id="${p.id}"><span class="cvw"><button class="cv" ${playlistGo(p)} tabindex="-1" aria-hidden="true">${plArt(p)}</button>${ib("play", t("play_x", plName(p)), "playlist", p.id, { kind: "playover", size: 18 })}</span><button class="name" ${playlistGo(p)}>${esc(plName(p))}</button><span class="sub">${p.missing?.length ? `<span class="warnt">${t("pl_partial_tile", p.n, matched(p), p.missing.length)}</span>` : `<span class="cut">${count("songs", p.n)}</span>`}</span></div>`).join("")}</div>`;
const mixBar = ([hi, cd, lossy]) => `<span class="mix" aria-hidden="true"><i class="ok" style="flex:${hi}"></i><i class="mid" style="flex:${cd}"></i><i class="low" style="flex:${lossy}"></i></span>`;
const mixText = ([hi, cd, lossy]) => [hi && t("n_hires", hi), cd && t("n_cd", cd), lossy && t("n_lossy", lossy)].filter(Boolean).join(" · ");
function playlistTable(list) {
  const wide = room() >= 620, more = room() >= 860;
  const cols = [["", "38px"], [t("name"), "minmax(150px,1.6fr)"], [t("songs"), "76px", "nr"], ...(wide ? [[t("col_quality"), "minmax(110px,1fr)"]] : []), [t("pl_origin"), "minmax(80px,.7fr)"], ...(more ? [[t("pl_rule"), "minmax(110px,.9fr)"]] : []), ["", "32px"]];
  return `<div class="dt plain roomy" style="--c:${cols.map(c => c[1]).join(" ")}" role="group" aria-label="${esc(t("playlists"))}"><div class="dth">${cols.map(([label, , side = ""]) => `<span class="${side}"><span class="cut">${label}</span></span>`).join("")}</div><div data-rove="grid">${list.map(p => `<div class="dr" data-tile data-ctx="playlist" data-id="${p.id}"><span class="d1">${plArt(p, "row1")}${ib("play", t("play_x", plName(p)), "playlist", p.id, { kind: "over", size: 13 })}</span><span class="tx"><button class="name cut" ${playlistGo(p)}>${esc(plName(p))}</button>${p.missing?.length ? `<span class="warnt cut">${t("pl_partial_tile", p.n, matched(p), p.missing.length)}</span>` : p.desc ? `<span class="cut">${esc(L(p.desc))}</span>` : ""}</span><span class="dc nr num">${num(p.n)}</span>${wide ? `<span class="dc" role="img" aria-label="${esc(mixText(p.mix))}" data-tip="${esc(mixText(p.mix))}">${p.n ? mixBar(p.mix) : "–"}</span>` : ""}<span class="dc"><span class="cut">${p.from ? originName(p) : t("pl_own")}</span></span>${more ? `<span class="dc"><span class="cut">${t("cr_" + (p.id === "liked" ? "settings" : p.rule || "settings"))}</span></span>` : ""}<span class="dx">${ib("more", t("more_x", plName(p)), "ctxplaylist", p.id, { kind: "plain small", size: 15 })}</span></div>`).join("")}</div></div>`;
}
const playlistsView = list => S.ui.view.playlists === "grid" ? playlistTiles(list) : playlistTable(list);
/** Las playlists propias, en lista o en cuadrícula, y las formas de traer otra. */
const playlistsBody = () => ownLists().length ? `${playlistsView(ownLists())}
<h2 class="glab">${t("pl_bring")}</h2><div class="kinds three">${bigKind("link", "pl_bring_link", "pl_bring_link_note", "importar")}${bigKind("folder", "imp_file", "imp_file_note", "m3u", "pickfile")}${bigKind("cloud", "imp_dropbox", "imp_dropbox_note", "importar-dropbox")}</div>`
  : emptyState(t("pl_none"), t("pl_none_body"), btn(t("new_playlist"), "dialog", "playlist-nueva", { icon: "plus" }) + btn(t("import"), "dialog", "importar", { kind: "sec", icon: "link" }));

const qualityMix = ([hi, cd, lossy]) => `<div class="mixw">${mixBar([hi, cd, lossy])}<p class="num">${hi ? `<span><i class="k ok"></i>${t("n_hires", hi)}</span>` : ""}${cd ? `<span><i class="k mid"></i>${t("n_cd", cd)}</span>` : ""}${lossy ? `<span><i class="k low"></i>${t("n_lossy", lossy)}</span>` : ""}</p></div>`;

function playlistPage(p) {
  if (S.demo === "loading") return page(`<div class="dhero">${sk(148, 148, 6)}<div class="col grow">${sk("50%", 24)}${sk("30%", 13)}${sk("36%", 32, 4)}</div></div>${skRows(10)}`);
  const liked = p.id === "liked", mine = !p.readOnly && !liked, id = `data-id="${p.id}"`;
  const notices = (p.missing?.length ? banner("warn", "info", t("pl_matched", p.n, matched(p)), t("pl_not_found", p.missing.length), link(t("pl_review"), "go", "revisar-coincidencias", { more: id })) : "") + (p.readOnly ? banner("ok", "lock", t("pl_readonly_title"), t("pl_readonly_body"), link(t("duplicate"), "duplicate", p.id)) : "") + (S.demo === "error" ? nasBanner() : "");
  const songs = p.songs.length ? songTable("pl:" + p.id, p.songs, { from: { k: "playlist", id: p.id }, pins: p.pins, tidal: !!p.readOnly, drag: mine ? "playlist:" + p.id : false }) : emptyState(t("pl_empty"), t("pl_empty_body"), btn(t("pl_add_songs"), "dialog", "agregar-canciones", { icon: "plus", more: id }));
  const about = [p.desc && esc(L(p.desc)), count("songs", p.n), p.from && t("from_x", originName(p)), p.readOnly ? t("pl_readonly") : p.from && t("pl_imported", p.today ? lower(t("day_today")) : t("days_ago", 6))].filter(Boolean).join(" · ");
  return page(`<div class="dhero" data-ctx="playlist" data-id="${p.id}">${plArt(p, "big")}<div class="meta"><h1>${esc(plName(p))}</h1><p class="num">${about}</p>${p.n ? qualityMix(p.mix) : ""}
<div class="row">${playButtons("playlist", "shuffleplaylist", p.id, (mine ? btn(t("pl_add_songs"), "dialog", "agregar-canciones", { kind: "sec", icon: "plus", more: id }) + ib("edit", t("pl_edit"), "go", "playlist-editar", { more: id }) : "") + (linked(p) && room() >= 760 ? ib("refresh", t("upd_title"), "go", "actualizar-enlace", { more: id }) : "") + ib("more", t("more_x", plName(p)), "ctxplaylist", p.id))}</div></div></div>
${liked ? "" : `<button class="from rule" ${act("dialog", "regla-copias", id)}>${ic("copies", 15)}<span>${t("pl_rule")}: <b>${t("cr_" + (p.rule || "settings"))}</b></span>${ic("chev", 13)}</button>`}${notices}<div class="tracks">${selecting() ? selectionBar() : ""}${songs}${p.n > p.songs.length ? `<p class="foot">${t("sample_of", p.songs.length, p.n)}</p>` : ""}</div>`);
}
PAGES.playlist = ({ id }) => S.demo === "empty" ? page(emptyState(t("pl_none"), t("pl_none_body"), btn(t("new_playlist"), "dialog", "playlist-nueva", { icon: "plus" }))) : playlistPage(playlist(id) || S.playlists[1]);
PAGES["me-gusta"] = () => S.demo === "empty" || !playlist("liked").n ? page(head(t("liked")) + emptyState(t("liked_none"), t("liked_none_body"), "", likedArt("hug"))) : playlistPage(playlist("liked"));

PAGES["playlist-editar"] = ({ id }) => {
  const p = playlist(id) || S.playlists[1], own = `data-id="${p.id}"`, wide = room() >= 600;
  const grid = `24px 26px minmax(120px,1.6fr) minmax(90px,1fr) ${wide ? "minmax(90px,1.1fr) " : ""}52px 92px`;
  const line = (s, n) => { const { a, t: title, d } = songOf(s); return `<div class="dr" data-row data-ctx="edit" data-id="${p.id}" data-n="${n}" data-key="${n}" data-scope="edit"><span class="grip" data-grip data-tip="${esc(t("drag_tip"))}">${ic("drag", 15)}</span>${cv(a.id, 26, 3)}<span class="dt1"><b class="cut">${esc(title)}</b></span><span class="dc"><span class="cut">${esc(a.a)}</span></span>${wide ? `<span class="dc"><span class="cut">${esc(a.t)}</span></span>` : ""}<span class="dc nr num">${mmss(d)}</span><span class="dx on">${ib("up", t("move_up_x", title), "plmove", n, { kind: "plain small", size: 15, more: `data-d="-1" ${own} ${n ? "" : "disabled"}` })}${ib("down", t("move_down_x", title), "plmove", n, { kind: "plain small", size: 15, more: `data-d="1" ${own} ${n < p.songs.length - 1 ? "" : "disabled"}` })}${ib("x", t("remove_x", title), "plremove", n, { kind: "plain small", size: 15, more: own })}</span></div>`; };
  return page(`${crumbs(t("pl_edit"), backToList(p))}<div class="dhero"><span class="edart">${plArt(p, "big")}</span><div class="meta edit">${field("plname", t("name"), p.t, { more: `data-r="plname" data-v="${p.id}"` })}${field("pldesc", t("description"), p.desc ? L(p.desc) : "", { hint: t("pl_desc_hint"), more: `data-r="pldesc" data-v="${p.id}"` })}
<div class="row">${btn(t("done"), "finish", "playlist", { more: own, icon: "check", kind: "small" })}${btn(t("pl_change_image"), "note", "pl_image_note", { kind: "sec small" })}${btn(t("pl_add_songs"), "dialog", "agregar-canciones", { kind: "sec small", icon: "plus", more: own })}</div><p class="hint">${t("pl_no_image")}</p></div></div>
<div class="tracks"><p class="hint">${t("pl_drag_note")}</p><div class="dt plain editlist" style="--c:${grid}"><div class="dth"><span></span><span></span><span>${t("sort_title")}</span><span>${t("sort_artist")}</span>${wide ? `<span>${t("sort_album")}</span>` : ""}<span class="nr">${t("col_time")}</span><span></span></div><div data-rove="y" data-reorder="playlist:${p.id}">${p.songs.map(line).join("")}</div></div></div>`);
};

/** Una canción que falta o que se compara: su nota en vez de portada, si no está en la biblioteca. */
const missingRow = (m, n, right) => `<div class="erow"><span class="cv likedart">${ic("note", 18)}</span><span class="tx"><b>${esc(m[0])}</b><span>${esc(m[1])} · <span class="num">${mmss(m[2])}</span></span></span>${right}</div>`;
/** Filas de una revisión, en una sola tabla con un título por grupo: [título, filas]. Cada fila: portada, título, detalle, duración, estado y botones. */
function reviewTable(label, groups, acts = "") {
  const wide = room() >= 620, grid = `26px minmax(120px,1.2fr) minmax(110px,1.3fr) ${wide ? "52px " : ""}minmax(${acts ? 104 : 118}px,.6fr) ${acts}`;
  return `<div class="dt plain review" style="--c:${grid}" role="group" aria-label="${esc(label)}">${groups.filter(g => g[1].length).map(([title, rows, right = ""]) => `<div class="dgroup"><span>${title}</span>${right}</div>${rows.map(([pic, title, detail, d, state, own = ""]) => `<div class="dr"><span>${pic}</span><b class="cut">${esc(title)}</b><span class="dc"><span class="cut">${detail}</span></span>${wide ? `<span class="dc nr num">${mmss(d)}</span>` : ""}<span class="dc">${state}</span>${acts ? `<span class="dx on">${own}</span>` : ""}</div>`).join("")}`).join("")}</div>`;
}
PAGES["revisar-coincidencias"] = ({ id }) => {
  const p = playlist(id) || playlist("dom"), left = p.missing || [], own = n => ({ kind: "sec small", more: `data-id="${p.id}" data-n="${n}"` }), near = p.fuzzy && p.songs.find(s => sameSong(s, p.fuzzy)), of = near && songOf(near);
  const found = p.songs.filter(s => s !== near).map(s => { const { a, t: title, d } = songOf(s); return [cv(a.id, 26, 3), title, `${esc(a.a)} · ${esc(a.t)}`, d, `<span class="okt">${ic("check", 13)}${t("rev_same")}</span>`]; });
  return titled(t("rev_title"), `${esc(p.t)} · ${t("from_x", originName(p) || "Spotify")}`, `<div class="card revsum"><b class="num">${t("pl_matched", p.n, matched(p))}</b><span class="load"><i style="width:${p.n / matched(p) * 100}%"></i></span><p>${t("rev_foot")}</p></div>
${left.length ? "" : banner("ok", "check", t("rev_all_done"), "")}${reviewTable(t("rev_title"), [[t("rev_missing", left.length), left.map((m, n) => [missingArt(), m[0], esc(m[1]), m[2], `<span class="cut">${artists().includes(m[1]) ? t("rev_candidates", 2) : t("rev_none")}</span>`, btn(t("rev_link"), "dialog", "vincular", { ...own(n), icon: "link" })])],
    [t("rev_fuzzy"), !of ? [] : [[cv(of.a.id, 26, 3), of.t, t("rev_fuzzy_note", esc(p.fuzzy[2])), of.d, `<span class="cut">${t("rev_similar")}</span>`, ib("edit", t("rev_change"), "dialog", "vincular", { kind: "small", size: 15, more: `data-id="${p.id}" data-n="0"` }) + btn(t("rev_ok"), "note", "rev_ok_note", { kind: "sec small", icon: "check" })]]], [t("rev_exact", p.n - (of ? 1 : 0)), found]], "150px")}${p.n > p.songs.length ? `<p class="foot">${t("sample_of", p.songs.length, p.n)}</p>` : ""}`,
    S.sources.some(s => s.kind === "tidal") && left.length ? btn(t("rev_tidal"), "note", "rev_tidal_note", { kind: "sec small", icon: "wave" }) : "", backToList(p));
};
const missingArt = () => `<span class="cv likedart row1">${ic("note", 14)}</span>`;
const backToList = p => ["playlist", esc(p.t), p.id];

PAGES["actualizar-enlace"] = ({ id }) => {
  const p = playlist(id) || playlist("dom"), from = originName(p) || "Spotify", { fresh, gone } = linkChanges(p), sub = t("from_x", from), back = backToList(p);
  if (S.demo === "loading") return titled(t("upd_title"), t("upd_reading"), skRows(12), "", back);
  if (S.demo === "error") return titled(t("upd_title"), sub, banner("bad", "info", t("upd_partial", from), t("upd_partial_body"), link(t("retry"), "retry")), "", back);
  const line = state => s => { const { a, t: title, d } = songOf(s); return [cv(a.id, 26, 3), title, `${esc(a.a)} · ${esc(a.t)}`, d, state]; }, same = p.songs.filter(s => !gone.includes(s)), keep = S.form.updkeep;
  return titled(t("upd_title"), `${sub} · ${t("upd_new_note")}`, `${reviewTable(t("upd_title"), [[t("upd_new", fresh.length), fresh.map(line(`<span class="okt">${ic("plus", 13)}${t("upd_is_new")}</span>`))],
    [t("upd_removed", from, gone.length), gone.map(line(keep ? `<span class="cut">${t("upd_keeps")}</span>` : `<span class="badt">${ic("x", 13)}${t("upd_goes")}</span>`)), segment(t("upd_remove_too"), [["", t("upd_remove")], ["1", t("upd_keep")]], keep || "", "form", `data-k="updkeep"`)], [t("upd_same", p.n - gone.length), same.map(line(`<span class="cut">${t("upd_equal")}</span>`))]])}<p class="foot">${t("upd_manual")} ${t("sample_of", same.length, p.n - gone.length)}</p>`,
    btn(t("upd_apply", fresh.length, keep ? 0 : gone.length), "updapply", p.id, { kind: "small", icon: "check" }), back);
};
