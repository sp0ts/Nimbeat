// Letras: sincronizadas, sin tiempos, opciones, buscar otra, escribir y sincronizar a mano.

const lyricAt = pos => { let k = -1; LYRICS.forEach(([s], i) => { if (s + S.lyr.offset <= pos) k = i; }); return k; };
const lyricsOptions = () => ib("more", t("ly_options"), "fly", "letra-opciones", { kind: "plain", size: 18 });

function lyricsPanel() {
  const l = S.lyr, message = (title, body, actions) => `<div class="lyrnone">${ic("lyrics", 36)}<h2>${title}</h2><p>${body}</p><div class="row">${actions}</div></div>`;
  const search = btn(t("ly_search_other"), "panel", "letra-buscar", { icon: "search" }), write = btn(t("ly_write"), "panel", "letra-editar", { kind: "sec", icon: "edit" });
  if (S.demo === "loading") return `<div class="lyr"><p class="hint" role="status">${t("ly_searching")}</p>${[60, 78, 46, 82, 58, 70, 38].map(w => sk(w + "%", 20, 10)).join("")}</div>`;
  if (S.demo === "error") return message(t("ly_none"), t("ly_none_offline"), write);
  if (l.state === "removed") return message(t("ly_removed_title"), t("ly_removed_body"), btn(t("ly_again"), "lyrstate", "synced", { icon: "refresh" }) + write);
  if (l.state === "instrumental") return message(t("ly_instrumental"), t("ly_instrumental_body"), write);
  if (l.state === "none") return message(t("ly_none"), t("ly_none_body"), search + write);
  const foot = `<p class="lyrfoot">${t(l.state === "plain" ? "ly_foot_plain" : "ly_foot_synced", l.from)}${l.offset ? " · " + t("ly_offset_x", offsetText()) : ""}</p>`;
  if (l.state === "plain") return `<div class="lyr plain"><div class="lyrbar">${lyricsOptions()}</div>${banner("glass", "info", t("ly_plain_title"), t("ly_plain_body"), link(t("ly_sync"), "panel", "letra-sincronizar"))}<div class="scroll" data-scroll="lyr">${LYRICS.map(([, line]) => `<p lang="es" data-lyric>${esc(line)}</p>`).join("")}${foot}</div></div>`;
  return `<div class="lyr"><div class="lyrbar">${lyricsOptions()}</div>${S.lyrfree ? `<div class="lyrback">${btn(t("ly_back"), "lyrback", undefined, { kind: "small", icon: "up" })}</div>` : ""}<div class="scroll" id="lyrics" data-rove="y">${LYRICS.map(([s, line], i) => `<button lang="es" data-lyric data-line="${i}" ${act("seekto", s + l.offset)} aria-label="${esc(line)}"><span>${esc(line)}</span></button>`).join("")}${foot}</div></div>`;
}
const offsetText = () => (S.lyr.offset > 0 ? "+" : "−") + dec(Math.abs(S.lyr.offset).toFixed(1)) + " s";

/** Marca la línea que suena y la lleva al centro, salvo que la persona se haya desplazado. */
let shownLine = -2;
function tickLyrics() {
  const box = $("#lyrics");
  if (!box) { shownLine = -2; return; }
  const k = lyricAt(S.pos), line = box.querySelector(`[data-line="${k}"]`);
  if (k === shownLine && (!line || line.classList.contains("cur"))) return;
  box.querySelectorAll(".cur").forEach(e => { e.classList.remove("cur"); e.removeAttribute("aria-current"); });
  line?.classList.add("cur");
  line?.setAttribute("aria-current", "true");
  if (!S.lyrfree) box.scrollTo({ top: line ? line.offsetTop - box.clientHeight / 2 + line.offsetHeight / 2 : 0, behavior: shownLine === -2 || calm() ? "auto" : "smooth" });
  shownLine = k;
}
const calm = () => matchMedia("(prefers-reduced-motion: reduce)").matches;

FLY["letra-opciones"] = () => ({ items: [
  { icon: "search", t: t("ly_search_other"), a: "panel", v: "letra-buscar" }, { icon: "edit", t: t("ly_edit"), a: "panel", v: "letra-editar" }, { icon: "clock", t: t("ly_sync_hand"), a: "panel", v: "letra-sincronizar" }, { icon: "sliders", t: t("ly_shift"), a: "dialog", v: "letra-desfase" }, { sep: true },
  { icon: S.lyr.state === "plain" ? "check" : "text", t: t("ly_as_plain"), a: "lyrstate", v: S.lyr.state === "plain" ? "synced" : "plain" }, { icon: "note", t: t("ly_instrumental_mark"), a: "lyrstate", v: "instrumental" }, { icon: "trash", t: t("ly_remove"), a: "lyrstate", v: "removed", danger: true }] });
DIALOG["letra-desfase"] = () => ({ title: t("ly_shift"), body: `<p>${t("ly_shift_body")}</p><div class="stepper">${btn(t("ly_later"), "lyroffset", ".5", { kind: "sec" })}<b class="num">${S.lyr.offset ? offsetText() : t("ly_no_offset")}</b>${btn(t("ly_earlier"), "lyroffset", "-.5", { kind: "sec" })}</div>`, ok: [t("done"), "closedialog"], cancel: null });

/** Buscar, editar y sincronizar ocupan el lugar de la letra, con la portada y el reproductor a la vista. */
const lyrTool = (title, note, body) => playerView("letras", `<div class="lyrtool"><div class="toolh">${ib("back", t("back"), "panel", "letras", { kind: "plain small", size: 16 })}<h2>${title}</h2></div>${note ? `<p class="hint">${note}</p>` : ""}${body}</div>`);
PLAYER["letra-buscar"] = { parent: "letras", html: () => {
  const c = cur(), q = S.form.lyrq ?? `${c.a.a} ${c.t}`, pick = S.form.lyrpick || 0;
  const hits = S.demo === "error" ? null : q.trim().length < 3 ? [] : [["synced", c.d], ["synced", c.d - 2], ["plain", c.d + 1], ["plain", c.d + 41]], [kind] = hits?.[pick] || [];
  const row = ([kind, d], n) => `<button class="dr" role="radio" aria-checked="${n === pick}" ${act("form", n, `data-k="lyrpick" data-num="1"`)}><span class="cut"><b>${esc(c.t)}</b> <span class="soft">${esc(n === 3 ? c.a.t + " (en vivo)" : c.a.t)}</span></span><span class="num nr">${mmss(d)}</span><span class="tag ${kind === "synced" ? "ok" : ""}">${t(kind === "synced" ? "ly_synced" : "ly_no_timing")}</span></button>`;
  return lyrTool(t("ly_search_title"), t("ly_results_note"), `${searchField("lyrq", t("ly_artist_title"), q, "lyrclear")}${S.demo === "loading" ? skRows(4) : !hits ? banner("bad", "info", t("ly_search_failed"), t("check_connection"), link(t("retry"), "retry"))
    : hits.length ? `<div class="cands" role="radiogroup" aria-label="${esc(t("ly_search_title"))}" data-rove="y">${hits.map(row).join("")}</div><div class="card cand"><div class="scroll" data-scroll="cand" data-more>${LYRICS.slice(pick, pick + 12).map(([, l]) => `<p lang="es" data-lyric>${esc(l)}</p>`).join("")}</div>${moreLine()}<div class="row"><span class="hint">${mmss(hits[pick][1])}${hits[pick][1] === c.d ? " · " + t("ly_same_time") : ""}</span><span class="grow"></span>${btn(t("ly_use"), "lyruse", kind, { kind: "small", icon: "check" })}</div></div>`
    : emptyState(t("ly_no_results"), t("ly_no_results_body"), btn(t("ly_write"), "panel", "letra-editar", { icon: "edit" }))}`);
} };
PLAYER["letra-editar"] = { parent: "letras", html: () => {
  const text = S.form.lyrtext ?? LYRICS.map(([s, l]) => `[${String(Math.floor(s / 60)).padStart(2, "0")}:${String(s % 60).padStart(2, "0")}.00] ${l}`).join("\n");
  return lyrTool(t("ly_edit"), t("ly_editor_hint"), `<textarea id="lyrtext" lang="es" spellcheck="false" aria-label="${esc(t("ly_text"))}">${esc(text)}</textarea><div class="row">${btn(t("ly_import"), "pickfile", "lrc", { kind: "sec small", icon: "folder" })}${btn(t("ly_clear_all"), "lyrwipe", undefined, { kind: "sec small" })}<span class="hint num" id="lyrcount">${count("lines", text.split("\n").filter(x => x.trim()).length)}</span><span class="grow"></span>${btn(t("cancel"), "panel", "letras", { kind: "sec small" })}${btn(t("save"), "lyrsave", undefined, { icon: "check", kind: "small" })}</div>`);
} };
PLAYER["letra-sincronizar"] = { parent: "letras", html: () => {
  const marks = S.lyr.marks, k = marks.length, done = k === LYRICS.length;
  return lyrTool(t("ly_sync_hand"), t("ly_sync_body"), `<div class="scroll syncl" data-scroll="sync" data-now="${k}">${LYRICS.map(([, l], i) => `<div class="sl${i === k ? " cur" : i < k ? " done" : ""}"><span class="num">${i < k ? mmss(marks[i]) : "–:––"}</span><p lang="es" data-lyric>${esc(l)}</p></div>`).join("")}</div>
<div class="syncbar"><span class="hint num">${t("n_of", k, LYRICS.length)}</span><span class="grow"></span>${btn(t("ly_to_start"), "syncreset", undefined, { kind: "sec small" })}${btn(t("undo"), "syncundo", undefined, { kind: "sec small", icon: "undo", more: k ? "" : "disabled" })}${done ? btn(t("ly_save_synced"), "syncsave", undefined, { icon: "check", kind: "small" }) : btn(t("ly_mark"), "syncmark", undefined, { icon: "check", kind: "small" })}</div>`);
} };
