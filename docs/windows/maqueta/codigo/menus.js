// Menús, paneles flotantes y diálogos comunes.

/** Abre un panel junto a un elemento, o donde se hizo clic derecho. */
function openFly(k, params = {}, from = null, point = null, deep = false) {
  const box = $("#win").getBoundingClientRect(), z = scale();
  const r = point ? { x: (point.x - box.left) / z, y: (point.y - box.top) / z, w: 0, h: 0 } : (b => ({ x: (b.left - box.left) / z, y: (b.top - box.top) / z, w: b.width / z, h: b.height / z }))(from.getBoundingClientRect());
  const anchor = from && $("#win").contains(from) && from.closest("[data-part]") ? { part: from.closest("[data-part]").id, ...focusKey(from) } : null;
  const fly = { k, params, r, deep, anchor };
  if (!deep) S.flyFrom = anchor;
  S.fly = deep ? [...S.fly.slice(0, +from.closest("[data-fly]").dataset.fly + 1), fly] : [fly];   // junto a su opción, con los menús que llevan a ella
  S.flyfocus = true;
}
/** Cierra el último submenú: el teclado vuelve a la opción que lo abrió. */
function closeSubmenu() { S.flyback = S.fly.pop().anchor; }
/** El elemento que guardó `focusKey`, si sigue ahí. */
const findKey = from => from && (from.id ? document.getElementById(from.id) : document.getElementById(from.part)?.querySelectorAll(from.q)[from.n]);
const scale = () => $("#win").getBoundingClientRect().width / $("#win").offsetWidth || 1;
const menuItem = (it, depth) => it.sep ? "<hr>" : it.head ? `<p class="mhead">${it.head}</p>` : `<button role="${it.on === undefined ? "menuitem" : "menuitemradio"}"${it.on === undefined ? "" : ` aria-checked="${it.on}"`} class="${it.danger ? "danger" : ""}" ${it.menu ? act("submenu", it.menu, `aria-haspopup="menu" data-p='${JSON.stringify(it.p || {})}'`) : act(it.a, it.v, it.more)}${it.off ? " disabled" : ""}>${it.icon ? ic(it.icon, 17) : it.art || ""}<span class="tx"><span>${it.t}</span>${it.sub ? `<small>${it.sub}</small>` : ""}</span>${it.keys ? `<kbd>${it.keys}</kbd>` : ""}${it.menu ? ic("chev", 14) : it.on ? ic("check", 16) : ""}</button>`;

function drawFlies() {
  const html = S.fly.map((fl, i) => {
    const d = FLY[fl.k](fl.params);
    fl.w = d.w;
    return d.items ? `<div class="flyout menu" role="menu" data-fly="${i}" data-rove="y" aria-label="${esc(d.label || t("menu"))}">${d.head || ""}${d.items.filter(Boolean).map(it => menuItem(it, i)).join("")}</div>`
      : `<div class="flyout ${d.cls || ""}" role="dialog" data-fly="${i}" aria-label="${esc(d.label)}" style="width:${d.w}px">${d.html}</div>`;
  }).join("");
  const inside = $("#fly").contains(document.activeElement);
  const changed = paint("#fly", html ? `<div class="flyback" data-a="closefly"></div>${html}` : "");
  if (!html) { if (inside && !S.dialog) restoreFocus(S.flyFrom); return; }
  const W = $("#win").offsetWidth, H = $("#win").offsetHeight;
  S.fly.forEach((fl, i) => {
    const el = $(`[data-fly="${i}"]`), by = !fl.deep && findKey(fl.anchor);
    if (by?.offsetWidth) { const b = by.getBoundingClientRect(), w = $("#win").getBoundingClientRect(), z = scale(); fl.r = { x: (b.left - w.left) / z, y: (b.top - w.top) / z, w: b.width / z, h: b.height / z }; }   // la ventana pudo cambiar de tamaño
    const r = fl.r;
    el.style.maxHeight = "";
    el.querySelectorAll("[data-more]").forEach(box => { box.style.maxHeight = ""; box.classList.remove("cutoff"); });
    const full = el.offsetHeight, w = el.offsetWidth, below = H - r.y - r.h - 16, above = r.y - 52, up = r.w && !fl.deep && full > below && above > below;
    el.style.maxHeight = (up ? above : r.w && !fl.deep ? below : H - 60) + "px";
    fitPanels(el);
    const h = el.offsetHeight;
    let x, y;
    if (fl.deep) { x = r.x + r.w + w + 8 < W ? r.x + r.w - 4 : r.x - w + 4; y = Math.min(r.y - 6, H - h - 8); }
    else if (!r.w) { x = r.x + w + 8 > W ? r.x - w : r.x; y = Math.min(r.y, H - h - 8); }
    else { x = r.x + r.w / 2 > W / 2 ? r.x + r.w - w : r.x; y = up ? r.y - h - 8 : r.y + r.h + 8; el.classList.toggle("up", up); }
    el.style.left = Math.max(8, Math.min(x, W - w - 8)) + "px";
    el.style.top = Math.max(8, y) + "px";
  });
  if (S.flyback) { restoreFocus(S.flyback); S.flyback = null; }
  if (changed && S.flyfocus) { S.flyfocus = false; const last = $(`[data-fly="${S.fly.length - 1}"]`); (last.querySelector('[aria-checked="true"]:not(:disabled)') || last.querySelector("button:not(:disabled)"))?.focus({ preventScroll: true }); }
}

/** El aviso va abajo al centro. Si ahí hay un panel abierto, se corre al lado libre; si no hay lado, sube bajo la barra de título. */
function placeSnack() {
  const holder = $("#snack"), box = holder.firstElementChild;
  Object.assign(holder.style, { left: "", right: "", top: "", bottom: "" });
  if (!box) return;
  const win = $("#win").getBoundingClientRect(), z = scale(), W = $("#win").offsetWidth, rect = e => { const r = e.getBoundingClientRect(); return { l: (r.left - win.left) / z, r: (r.right - win.left) / z, t: (r.top - win.top) / z, b: (r.bottom - win.top) / z }; };
  const hits = list => { const a = rect(box); return list.find(b => a.l < b.r && a.r > b.l && a.t < b.b && a.b > b.t); }, over = [...document.querySelectorAll(".flyout,.dlg")].map(rect), hit = hits(over);
  if (!hit) return;
  if (Math.max(hit.l, W - hit.r) >= 260) Object.assign(holder.style, hit.l > W - hit.r ? { right: W - hit.l + "px" } : { left: hit.r + "px" });
  if (hits(over)) Object.assign(holder.style, { left: "", right: "", bottom: "auto", top: "47px" });
}

let shownDialog = "";
function drawDialog() {
  const d = S.dialog ? DIALOG[S.dialog.k](S.dialog) : null;
  if (!d) { paint("#over", ""); if (shownDialog) { shownDialog = ""; restoreFocus(S.dialogFrom); } return; }
  const cancel = d.cancel === undefined ? t("cancel") : d.cancel, own = S.dialog.id ? ` data-id="${esc(S.dialog.id)}"` : "";
  const button = (b, kind) => b ? `<button class="btn ${kind}" ${act(b[1], b[2], (typeof b[3] === "string" ? b[3] : "") + own)}${b[3] === true ? " disabled" : ""}><span>${b[0]}</span></button>` : "";
  paint("#over", `<div class="veil" ${act("closedialog")}></div><div class="dlg${d.wide ? " wide" : ""}${d.big ? " big" : ""}" tabindex="-1" role="dialog" aria-modal="true" aria-labelledby="dlgt"><h2 id="dlgt">${d.title}</h2><div class="dbody" data-scroll="dlg" data-more>${d.body}</div>${moreLine()}<footer>${button(d.extra, "sec")}<span class="grow"></span>${cancel ? `<button class="btn sec" ${act("closedialog")}><span>${cancel}</span></button>` : ""}${button(d.ok && [d.ok[0], d.ok[1], d.ok[2], d.ok[3] === true ? true : (d.ok[3] || "") + " data-ok"], d.danger ? "dangerb" : "")}</footer></div>`);
  if (shownDialog !== S.dialog.k) {
    shownDialog = S.dialog.k;
    const el = $(".dlg");
    (el.querySelector("input") || el.querySelector('[aria-checked="true"]') || !d.ok && el.querySelector(".dbody button:not(:disabled)") || el.querySelector("footer .btn:not(:disabled):last-child"))?.focus({ preventScroll: true });
  }
}
function restoreFocus(from) {
  if (!from) return;
  const part = document.getElementById(from.part || "main");
  sameSpot(part, from)?.focus({ preventScroll: true });
}

// ---------------------------------------------------------------- menús

FLY.elegir = ({ key, of }) => ({ label: t("options"), items: CHOICES[key].map(v => ({ t: choiceLabel(key, v), sub: TX[`c_${key}_${v}_note`] ? t(`c_${key}_${v}_note`) : "", a: "choose", v: String(v), more: `data-k="${key}"${of ? ` data-of="${of}"` : ""}`, on: String(of ? S.sound[of].xf : choiceGet(key)) === String(v) })) });
FLY.ordenar = ({ key }) => ({ label: t("sort_by"), items: [{ head: t("sort_by") }, ...SORTS[key].map(v => ({ t: t("sort_" + v), a: "sort", v, more: `data-k="${key}"`, on: sortNow(key) === v })), ...(key === "songs" ? [{ sep: true }, { icon: S.lib.songs[1] > 0 ? "up" : "down", t: t("sort_invert"), a: "sort", v: S.lib.songs[0], more: `data-k="songs"` }] : [])] });
FLY["menu-cola"] = () => ({ label: t("queue_menu"), items: [{ icon: "copies", t: t("cr_queue_quality"), sub: t("cr_" + (S.queueMode?.mode || "settings")), a: "dialog", v: "calidad-cola" }, { icon: "x", t: t("queue_clear_next"), a: "qclear", off: !S.queue.length }] });
FLY.filtrar = () => ({ w: 300, cls: "filterfly", label: t("filter"), html: `<h2>${t("filter")}</h2><h3 class="glab">${t("quality")}</h3><div class="chips wrap" role="radiogroup" aria-label="${esc(t("quality"))}">${["all", "hires", "dsd", "cd"].map(q => `<button class="fchip" role="radio" aria-checked="${S.lib.q === q}" aria-pressed="${S.lib.q === q}" ${act("setq", q)}>${t("q_" + q)}</button>`).join("")}</div><div class="srow sw" ${act("rowtoggle")}>${rowText(t("offline_only"), t("offline_only_note"))}${toggle(S.lib.offline, "setoffline", undefined, t("offline_only"))}</div>${btn(t("show_all"), "clearfilters", undefined, { kind: "sec small", more: filterCount() ? "" : "disabled" })}` });
/** Las columnas de una lista. Las marcadas que no caben ahora lo dicen, y tocarlas las trae. */
FLY.columnas = ({ scope }) => {
  const hidden = LISTS[scope]?.hidden || [], usual = S.ui.cols.join() === USUAL_COLS.join() && !S.ui.picked.length && !Object.keys(S.ui.widths).length;
  return { w: 252, cls: "colfly", label: t("ui_cols"), html: `<p class="mhead">${t("ui_cols")}</p>${Object.keys(COLS).filter(k => k !== "when").map(k => { const out = hidden.includes(k); return `<button class="check${out ? " nofit" : ""}" role="checkbox" aria-checked="${out ? "mixed" : S.ui.cols.includes(k)}" ${act("col", k)}><i>${ic("check", 11)}</i><span>${t(COLS[k].h)}</span>${out ? `<em>${t("ui_cols_out")}</em>` : ""}</button>`; }).join("")}<p class="hint">${t(hidden.length ? "ui_cols_out_note" : "ui_cols_note")}</p>${btn(t("ui_cols_reset"), "colreset", undefined, { kind: "sec small", more: usual ? "disabled" : "" })}` };
};
FLY.modos = ({ play, v }) => ({ label: t("more_play"), items: [{ head: t("more_play") }, ...["quality", "save", "pc", "pconly"].map(m => ({ icon: { quality: "star", save: "cloud", pc: "pc", pconly: "lock" }[m], t: t("mode_" + m), sub: t("mode_" + m + "_note"), a: "playmode", v, more: `data-m="${m}" data-play="${play}"` }))] });

/** Las canciones del menú abierto: la de la fila o todas las elegidas. */
const ctxSongs = () => S.ctx.songs;
FLY["menu-cancion"] = () => {
  const list = S.ctx.songs, one = list.length === 1 ? songOf(list[0]) : null, extra = S.ctx.extra || [];
  const key = one && one.a.id + ":" + one.i, stored = one && (isDown(one.a, one.i) || one.a.src.includes("pc"));
  return { label: one ? one.t : count("selected", list.length), head: one ? `<div class="mtop">${cv(one.a.id, 40, 8)}<span class="tx"><b>${esc(one.t)}</b><span class="num">${esc(one.a.a)} · ${quality(one.a)}</span></span></div>` : `<p class="mhead">${count("selected", list.length)}</p>`, items: [
    { icon: "play", t: t("play"), a: "songplay", keys: t("key_enter") }, { icon: "next", t: t("play_next"), a: "songnext" }, { icon: "queue", t: t("add_queue"), a: "songqueue" }, { icon: "plus", t: t("add_playlist"), menu: "a-playlist" }, ...(extra.length ? [{ sep: true }, ...extra] : []), { sep: true },
    ...(one ? [{ icon: S.liked.has(key) ? "heartf" : "heart", t: t(S.liked.has(key) ? "unlike" : "like"), a: "like", v: key }, { icon: "lib", t: t("go_album"), a: "go", v: CATALOG.includes(one.a) ? "tidal-album" : "album", more: `data-id="${one.a.id}"` }, { icon: "user", t: t("go_artist"), a: "go", v: CATALOG.includes(one.a) ? "tidal-artista" : "artista", more: `data-id="${esc(one.a.a)}"` }] : []),
    { icon: stored && one ? "check" : "download", t: t(stored && one ? one.a.src.includes("pc") ? "already_here" : "remove_download" : "download"), a: stored && one ? one.a.src.includes("pc") ? "note" : "undownload" : "dialog", v: stored && one ? one.a.src.includes("pc") ? "already_here" : one.a.id : "descargar" },
    ...(one ? [{ icon: "copies", t: t("choose_copy"), a: "dialog", v: "elegir-copia", off: one.a.src.length < 2 }, { icon: "info", t: t("info_copies"), a: "dialog", v: "informacion" }] : [])] };
};
FLY["a-playlist"] = () => ({ label: t("add_playlist"), items: [{ icon: "plus", t: t("new_playlist"), a: "dialog", v: "playlist-nueva", more: `data-id="songs"` }, { sep: true }, ...S.playlists.filter(p => !p.readOnly).map(p => ({ art: plArt(p, "tiny"), t: esc(plName(p)), a: "addto", v: p.id }))] });
FLY["menu-album"] = ({ id }) => { const a = album(id); return { label: a.t, items: [{ icon: "play", t: t("play"), a: "playalbum", v: id }, { icon: "shuffle", t: t("shuffle"), a: "shufflealbum", v: id }, { icon: "next", t: t("play_next"), a: "songnext" }, { icon: "queue", t: t("add_queue"), a: "songqueue" }, { icon: "plus", t: t("add_playlist"), menu: "a-playlist" }, { sep: true }, { icon: "user", t: t("go_artist"), a: "go", v: "artista", more: `data-id="${esc(a.a)}"` },
  S.downloaded.has(id) && a.src[0] !== "pc" ? { icon: "check", t: t("remove_download"), a: "undownload", v: id } : { icon: "download", t: t("download_album"), a: "dialog", v: "descargar", off: a.src.includes("pc") }, { icon: "copies", t: t("info_copies"), a: "dialog", v: "copias-album", more: `data-id="${id}"` }] }; };
/** Una carpeta: solo lo que hay dentro de ella. */
FLY["menu-carpeta"] = ({ src: from, path }) => ({ label: path.at(-1) || src(from).name, items: [{ icon: "folder", t: t("open"), a: "folder", v: from, more: `data-path="${esc(JSON.stringify(path))}"` }, { sep: true }, ...groupItems(), { sep: true }, { icon: "download", t: t("download"), a: "dialog", v: "descargar", off: src(from).kind === "pc" }] });
FLY["menu-mix"] = ({ id }) => ({ label: L(MIXES.find(m => m.id === id).t), items: groupItems() });
/** Lo que se puede hacer con un grupo de canciones que no es un álbum. */
const groupItems = () => [{ icon: "play", t: t("play"), a: "songplay" }, { icon: "shuffle", t: t("shuffle"), a: "songshuffle" }, { icon: "next", t: t("play_next"), a: "songnext" }, { icon: "queue", t: t("add_queue"), a: "songqueue" }, { icon: "plus", t: t("add_playlist"), menu: "a-playlist" }];
FLY["menu-artista"] = ({ id }) => ({ label: id, items: [{ icon: "play", t: t("play_all"), a: "playartist", v: id }, { icon: "shuffle", t: t("shuffle"), a: "shuffleartist", v: id }, { icon: "queue", t: t("add_queue"), a: "songqueue" }, { sep: true }, { head: t("artist_image") }, { icon: "lib", t: t("img_album"), a: "dialog", v: "imagen-artista", more: `data-id="${esc(id)}"` }, { icon: "folder", t: t("img_photo"), a: "pickfile", v: "image" }, { icon: "undo", t: t("img_auto"), a: "note", v: "img_auto_done" }] });
FLY["menu-playlist"] = ({ id }) => { const p = playlist(id), liked = id === "liked"; return { label: plName(p), items: [{ icon: "play", t: t("play"), a: "playlist", v: id }, { icon: "shuffle", t: t("shuffle"), a: "shuffleplaylist", v: id }, { icon: "queue", t: t("add_queue"), a: "songqueue" }, { icon: "plus", t: t("add_playlist"), menu: "a-playlist" }, { sep: true }, !liked && !p.readOnly && { icon: "edit", t: t("pl_edit"), a: "go", v: "playlist-editar", more: `data-id="${id}"` }, !liked && !p.readOnly && { icon: "plus", t: t("pl_add_songs"), a: "dialog", v: "agregar-canciones", more: `data-id="${id}"` }, p.readOnly && { icon: "copies", t: t("duplicate"), a: "duplicate", v: id }, linked(p) && { icon: "refresh", t: t("upd_title"), a: "go", v: "actualizar-enlace", more: `data-id="${id}"` }, p.missing?.length && { icon: "link", t: t("pl_review"), a: "go", v: "revisar-coincidencias", more: `data-id="${id}"` }, !liked && { icon: "copies", t: t("pl_rule"), a: "dialog", v: "regla-copias", more: `data-id="${id}"` }, { icon: "download", t: t("download"), a: "dialog", v: "descargar" }, p.songs.some(x => S.downloaded.has(x[0])) && { icon: "check", t: t("pl_remove_downloads"), a: "undownloadlist", v: id }, !liked && !p.readOnly && { sep: true }, !liked && !p.readOnly && { icon: "trash", t: t("pl_delete"), a: "dialog", v: "borrar-playlist", more: `data-id="${id}"`, danger: true }] }; };
FLY["menu-catalogo"] = ({ id }) => { const c = album(id), on = S.kept.has(id); return { label: c.t, items: [{ icon: "play", t: t("play"), a: "playalbum", v: id }, { icon: "queue", t: t("add_queue"), a: "songqueue" }, { sep: true }, { icon: on ? "check" : "plus", t: t(on ? "td_remove" : "td_add"), a: "keep", v: id }, { icon: S.liked.has("td:" + id) ? "heartf" : "heart", t: t("td_like_album"), a: "like", v: "td:" + id }, { icon: "user", t: t("go_artist"), a: "go", v: "tidal-artista", more: `data-id="${esc(c.a)}"` }] }; };
FLY["menu-salida"] = ({ id }) => ({ label: outName(output(id)), items: [{ icon: "play", t: t("play_here"), a: "output", v: id, off: S.out === id }, { icon: "sliders", t: t("options"), a: "go", v: "salida", more: `data-id="${id}"` }, { icon: "edit", t: t("rename"), a: "dialog", v: "nombre-salida", more: `data-id="${id}"` }] });
FLY["menu-fuente"] = ({ id }) => ({ label: src(id).name, items: [{ icon: "lib", t: t("see_in_library"), a: "filter", v: id }, { icon: "refresh", t: t("update_now"), a: "update", v: id }, { icon: "sliders", t: t("options"), a: "go", v: "fuente", more: `data-id="${id}"` }, { sep: true }, { icon: "trash", t: t("remove"), a: "dialog", v: "quitar-fuente", more: `data-id="${id}"`, danger: true }] });
FLY["menu-preset"] = ({ id }) => ({ label: presetName({ preset: id }), items: [{ icon: "check", t: t("apply"), a: "preset", v: id }, { icon: "trash", t: t("delete"), a: "presetdelete", v: id, danger: true, off: !S.set.presets.some(p => p.name === id) }] });
FLY.info = ({ key }) => ({ w: 320, cls: "tipfly", label: t("info"), html: `<p>${t(key)}</p>${btn(t("got_it"), "closefly", undefined, { kind: "sec small" })}` });

// ---------------------------------------------------------------- Archivo, Reproducción, Ver y Ayuda

const MENUS = ["archivo", "reproduccion", "ver", "ayuda"];
const MENU_DO = {
  pp: () => ACT.pp(), next: () => next(), prev: () => previous(), shuffle: () => toggleShuffle(), repeat: () => ACT.repeat(), up: () => bumpVolume(5), down: () => bumpVolume(-5), mute: () => ACT.mute(), open: () => ACT.openfile(), quit: () => ACT.quit(),
  slim: () => { S.ui.slim = !slim(); }, status: () => { S.ui.status = !S.ui.status; }, full: () => { S.player = S.player ? null : cur() ? "reproduciendo" : "nada-sonando"; },
};
const item = (icon, label, v, keys = "", more = {}) => ({ icon, t: t(label), a: "menudo", v, keys, ...more });
const ctrl = k => `Ctrl + ${k}`;
FLY["menu-archivo"] = () => ({ label: t("menu_archivo"), items: [item("folder", "st_open", "open", ctrl("O")), { icon: "cloud", t: t("add_source"), a: "dialog", v: "agregar-fuente" }, { icon: "refresh", t: t("ui_update_all"), a: "note", v: "updating_all" }, { sep: true },
  { icon: "plus", t: t("new_playlist"), a: "dialog", v: "playlist-nueva", keys: ctrl("N") }, { icon: "link", t: t("imp_title"), a: "dialog", v: "importar" }, { sep: true }, { icon: "gear", t: t("settings"), a: "go", v: "tu", keys: ctrl(",") }, item("x", "ui_quit", "quit")] });
FLY["menu-reproduccion"] = () => { const off = !cur(); return { label: t("menu_reproduccion"), items: [item(S.playing && !off ? "pause" : "play", S.playing && !off ? "pause" : "play", "pp", t("key_space")), item("next", "next", "next", ctrl("→"), { off }), item("prev", "previous", "prev", ctrl("←"), { off }), { sep: true },
  item("shuffle", "shuffle", "shuffle", ctrl("S"), { on: S.shuffle }), item("repeat", ["repeat_off", "repeat_all", "repeat_one"][S.rep], "repeat", "", { on: S.rep > 0 }), { sep: true },
  item("volume", "sc_volup", "up", ctrl("↑")), item("volume", "sc_voldown", "down", ctrl("↓")), item("mute", "mute", "mute", ctrl("M"), { on: snd().muted }), { sep: true }, { icon: output().icon, t: t("output"), menu: "menu-salidas" }, { icon: "sliders", t: t("equalizer"), a: "go", v: "ecualizador" }] }; };
FLY["menu-salidas"] = () => ({ label: t("output"), items: OUTPUTS.filter(o => o.kind !== "dlna" || S.demo !== "error").map(o => ({ icon: o.icon, t: esc(outName(o)), sub: outNow(o), a: "output", v: o.id, on: S.out === o.id })) });
FLY["menu-ver"] = () => ({ label: t("menu_ver"), items: [{ icon: "side", t: t("ui_panel"), a: "dock", keys: ctrl("J"), on: panelOpen(), off: !cur() }, item("text", "ui_status", "status", "", { on: S.ui.status }), item("menu", "ui_slim", "slim", ctrl("B"), { on: slim() }), { icon: "rows", t: t("ui_dense"), a: "dense", on: S.ui.dense }, { sep: true },
  item("full", "ui_full", "full", ctrl("P"), { on: !!S.player }), { sep: true }, { icon: "palette", t: t("theme"), menu: "elegir", p: { key: "theme" } }, { icon: "globe", t: t("language"), menu: "elegir", p: { key: "lang" } }] });
FLY["menu-ayuda"] = () => ({ label: t("menu_ayuda"), items: [{ icon: "keyboard", t: t("w_shortcuts"), a: "dialog", v: "atajos" }, { icon: "star", t: t("ab_setup"), a: "setup", v: 1 }, { icon: "wave", t: t("diagnostics"), a: "go", v: "diagnostico" }, { sep: true }, { icon: "refresh", t: t("upd_check"), a: "go", v: "ajustes-acerca" }, { icon: "info", t: t("set_about"), a: "go", v: "ajustes-acerca" }] });
/** En una ventana angosta, los cuatro menús van dentro de un botón. */
FLY["menu-todo"] = () => ({ label: t("menu"), items: MENUS.map((k, i) => ({ icon: ["folder", "play", "side", "info"][i], t: t("menu_" + k), menu: "menu-" + k })) });

// ---------------------------------------------------------------- diálogos de canciones, copias y playlists

const songHead = s => `<div class="shead">${cv(s.a.id, 64, 12)}<span class="tx"><b>${esc(s.t)}</b><span>${esc(s.a.a)} · ${esc(s.a.t)} (${s.a.y})</span></span></div>`;
const ctxOne = () => songOf(S.ctx?.songs?.[0] || ["animal", 1]);
DIALOG.informacion = () => {
  const s = ctxOne(), a = s.a, line = (k, v) => `<div><dt>${t(k)}</dt><dd>${v}</dd></div>`;
  return { wide: true, big: true, title: t("info_copies"), body: `${songHead(s)}<h3 class="glab">${count("copies", a.src.length)}</h3><div class="stack">${copyCards(a, s.i)}</div>${a.src.length > 1 ? `<p class="hint">${t("info_match")} ${t(gone(a, a.src[0]) ? "info_why_only" : "info_why")}</p>` : ""}<h3 class="glab">${t("info_tags")}</h3><dl>${line("info_track", `${t("info_disc", trackOf(a, s.i).disc)} · ${trackOf(a, s.i).n} / ${a.discs?.[trackOf(a, s.i).disc - 1] || a.tr.length}`)}${line("info_album_artist", esc(a.a))}${line("info_year", a.y)}${line("info_genre", esc(a.genre || "–"))}${line("info_time", mmss(s.d))}${line("info_format", fullQuality(a) + " · " + num(kbps(a)) + " kbps")}${a.mqa ? line("info_mqa", t("mqa_studio", dec(a.mqa.from))) : ""}${line("info_lyrics", "LRCLIB · " + lower(t("ly_synced")))}${line("info_added", t("days_ago", a.added || 5))}</dl>`, ok: a.src.length > 1 ? [t("choose_copy"), "dialog", "elegir-copia"] : null, cancel: t("close") };
};
DIALOG["elegir-copia"] = () => {
  const s = ctxOne(), a = s.a, picked = S.form.copy ?? playsFrom(a);
  return { wide: true, title: t("copy_title"), body: `${songHead(s)}<div class="group radios" role="radiogroup" aria-label="${esc(t("copy_title"))}" data-rove="y">${a.src.map((id, k) => { const [fmt, q] = copyOf(a, k), off = gone(a, id); return `<button class="opt" role="radio" aria-checked="${picked === id}" ${act("form", id, `data-k="copy"`)} ${off ? "disabled" : ""}>${dot(id)}<span class="tx"><b>${esc(src(id).name)}</b><span class="num">${fmt} ${dec(q)} · ${megas(a, s.i, k ? .5 : 1)}${off ? " · " + lower(t("cant_play")) : ""}</span></span><i class="radio"></i></button>`; }).join("")}</div><p class="hint">${t("copy_once")}</p>`, ok: [t("copy_use"), "usecopy", picked] };
};
DIALOG["copias-album"] = ({ id }) => { const a = album(id || "animal"); return { wide: true, title: t("info_copies"), body: `<div class="shead">${cv(a.id, 64, 12)}<span class="tx"><b>${esc(a.t)}</b><span>${count("in_n_sources", a.src.length)}${a.src.length > 1 ? " " + t("best_first") : ""}</span></span></div><div class="stack">${copyCards(a)}</div><div class="group">${rowGo(t("pb_copy"), t("copy_order_hint"), "go", "ajustes-reproduccion")}</div>`, ok: [t("close"), "closedialog"], cancel: null }; };
DIALOG.descargar = () => {
  const list = S.ctx?.songs || [["ram", 0]], mb = list.reduce((n, s) => { return n + sizeOf(album(s[0]), s[1]); }, 0), size = { max: mb, mid: list.reduce((n, s) => n + songOf(s).d * .11, 0), low: list.reduce((n, s) => n + songOf(s).d * .02, 0) }, say = v => v > 1000 ? dec((v / 1000).toFixed(1)) + " GB" : num(Math.max(1, Math.round(v))) + " MB", value = S.form.dlq || S.set.dlq;
  return { wide: true, title: t("dl_title"), body: `<p>${count("to_download", list.length)}</p><div class="group radios" role="radiogroup" aria-label="${esc(t("st_quality"))}" data-rove="y">${["max", "mid", "low"].map(v => `<button class="opt" role="radio" aria-checked="${v === value}" ${act("form", v, `data-k="dlq"`)}><span class="tx"><b>${t("c_dlq_" + v)}${S.set.dlq === v ? ` <span class="soft">· ${t("by_default")}</span>` : ""}</b><span>${t(`c_dlq_${v}_note`)}</span></span><span class="num">≈ ${say(size[v])}</span><i class="radio"></i></button>`).join("")}</div><p class="hint">${t("dl_where")}</p>`, ok: [t("download"), "download"] };
};
DIALOG["imagen-artista"] = ({ id }) => ({ wide: true, title: t("image_of", esc(id || "Soda Stereo")), body: `<p>${t("img_album_body")}</p><div class="covers">${albumsBy(id || "Soda Stereo").map(a => `<button ${act("notedlg", "img_done")} aria-label="${esc(t("use_x", a.t))}"><span class="cv">${art(a.id)}</span><span class="cut">${esc(a.t)}</span></button>`).join("")}</div>`, ok: null, cancel: t("cancel") });

DIALOG["playlist-nueva"] = ({ id }) => ({ title: t("new_playlist"), body: field("plnew", t("name"), S.form.plnew || "", { hint: t("pl_name_hint"), bad: S.form.bad === "plnew" ? t("needs_name") : "" }) + (id === "songs" ? `<p class="hint">${t("pl_new_with", count("songs", S.ctx.songs.length))}</p>` : ""), ok: [t("create"), "plcreate"] });
DIALOG["borrar-playlist"] = ({ id }) => ({ title: t("pl_delete_ask", esc(playlist(id)?.t || "")), body: `<p>${t("pl_delete_body")}</p>`, ok: [t("delete"), "pldelete", id], danger: true });
DIALOG["agregar-canciones"] = ({ id }) => {
  const p = playlist(id) || playlist("rock"), q = S.form.addq || "", picked = S.form.picked || [], has = new Set(p.songs.map(s => s[0] + ":" + s[1]));
  const hits = allSongs().map(songOf).filter(s => plain(s.t + " " + s.a.a).includes(plain(q))).slice(0, 40);
  return { wide: true, big: true, title: t("pl_add_to", esc(p.t)), body: `${searchField("addq", t("search_library"), q, "addqclear")}<div class="picks" data-rove="y">${hits.length ? hits.map(s => { const key = s.a.id + ":" + s.i, already = has.has(key), on = picked.includes(key); return `<button class="pickrow" role="checkbox" aria-checked="${on || already}" ${act("pickadd", key)} ${already ? "disabled" : ""}>${cv(s.a.id, 36, 8)}<span class="tx"><b>${esc(s.t)}</b><span>${esc(s.a.a)}${already ? " · " + t("already_in") : ""}</span></span><i class="box">${ic("check", 12)}</i></button>`; }).join("") : `<p class="hint">${t("search_none", esc(q))}</p>`}</div>`, ok: [picked.length ? t("add_n", picked.length) : t("add"), "pladd", p.id, picked.length ? "" : true] };
};
/** Las fuentes en el orden que se elija, para «Orden propio». */
const sourceOrder = () => `<div class="order">${(S.order || (S.order = S.sources.map(s => s.id))).map((x, n, all) => `<div class="erow"><span class="num">${n + 1}</span>${dot(x)}<b>${esc(src(x).name)}</b><span class="grow"></span>${ib("up", t("move_up_x", src(x).name), "ordermove", n, { kind: "plain small", size: 15, more: `data-d="-1" ${n ? "" : "disabled"}` })}${ib("down", t("move_down_x", src(x).name), "ordermove", n, { kind: "plain small", size: 15, more: `data-d="1" ${n < all.length - 1 ? "" : "disabled"}` })}</div>`).join("")}</div>`;
const COPY_RULES = ["settings", "pc", "quality", "save", "pconly", "order"];
/** Qué copia suena en esta cola (`CopyModeSheet` en Android): no cambia nada hasta Aplicar. */
DIALOG["calidad-cola"] = () => {
  const mode = S.form.qmode ?? S.queueMode?.mode ?? "settings", now = !!S.form.qnow;
  return { wide: true, title: t("cr_queue_quality"), body: `<p>${t("cr_queue_body")}</p><div class="group radios" role="radiogroup" aria-label="${esc(t("cr_queue_quality"))}" data-rove="y">${COPY_RULES.map(v => `<button class="opt" role="radio" aria-checked="${v === mode}" ${act("form", v, `data-k="qmode"`)}><span class="tx"><b>${t("cr_" + v)}</b><span>${t("cr_" + v + "_note")}</span></span><i class="radio"></i></button>${v === mode && v === "order" ? sourceOrder() : ""}`).join("")}</div><div class="group">${rowSwitch(t("cr_apply_now"), t("cr_apply_now_body"), "qnow", { on: now, a: "formtoggle" })}</div>`, ok: [t("apply"), "queuemode", mode] };
};
/** Fijar la copia de una canción en una playlist (`PickCopySheet` en Android): manda sobre la regla. */
DIALOG["fijar-copia"] = ({ id }) => {
  const p = playlist(id) || playlist("rock"), s = ctxOne(), key = s.a.id + ":" + s.i, pin = p.pins?.[key], plays = pin || playsFrom(s.a);
  return { wide: true, title: t("pl_pick_title"), body: `${songHead(s)}<p>${t("pl_pick_copy_body")}</p><div class="group">${s.a.src.map(x => { const f = copyFile(s.a, x), off = gone(s.a, x); return `<button class="opt" ${act("pincopy", x, `data-id="${p.id}" data-key="${key}"`)}>${dot(x)}<span class="tx"><b>${esc(src(x).name)}</b><span class="num">${f.fmt} ${dec(f.q)}${localCopy(s.a, x, s.i) ? " · " + lower(t(x === "pc" ? "in_this_pc" : "downloaded")) : ""}</span></span><span class="tag ${off ? "bad" : x === plays ? "ok" : ""}">${x === pin ? ic("lock", 12) : ""}${t(x === pin ? "pl_pinned_here" : off ? "cant_play" : x === plays ? "pl_plays_here" : "backup")}</span></button>`; }).join("")}</div>${pin ? `<div class="linkrow">${link(t("pl_unpin"), "pincopy", "", { more: `data-id="${p.id}" data-key="${key}"` })}</div>` : ""}`, ok: null, cancel: t("close") };
};
DIALOG["regla-copias"] = ({ id }) => ({ wide: true, title: t("rule_title"), body: `<p>${t("rule_body")}</p><div class="group radios" role="radiogroup" aria-label="${esc(t("rule_title"))}" data-rove="y">${COPY_RULES.map(v => { const on = (playlist(id)?.rule || "settings") === v; return `<button class="opt" role="radio" aria-checked="${on}" ${act("rule", v, `data-id="${id}"`)}><span class="tx"><b>${t("cr_" + v)}</b><span>${t("cr_" + v + "_note")}</span></span><i class="radio"></i></button>${on && v === "order" ? sourceOrder() : ""}`; }).join("")}</div>`, ok: [t("done"), "closedialog"], cancel: null });
DIALOG.vincular = ({ id, n = 0 }) => {
  const p = playlist(id) || playlist("dom"), m = p.missing?.[n] || ["Balcón (en vivo)", "Los Faros", 243], q = S.form.linkq ?? m[1], hits = allSongs().map(songOf).filter(s => plain(s.t + " " + s.a.a).includes(plain(q))).sort((x, y) => Math.abs(x.d - m[2]) - Math.abs(y.d - m[2])).slice(0, 12);
  return { wide: true, big: true, title: t("link_title"), body: `<p>${t("link_body")}</p><div class="group">${missingRow(m, n, `<span class="tag warn">${t("not_in_library")}</span>`)}</div>${searchField("linkq", t("search_library"), q, "linkqclear")}<div class="picks" data-rove="y">${hits.length ? hits.map((s, i) => `<button class="pickrow" ${act("linksong", s.a.id + ":" + s.i, `data-id="${p.id}" data-n="${n}"`)} aria-label="${esc(t("link_with", s.t))}">${cv(s.a.id, 36, 8)}<span class="tx"><b>${esc(s.t)}</b><span>${esc(s.a.a)} · ${esc(s.a.t)}</span></span>${i < 2 && Math.abs(s.d - m[2]) < 20 ? `<span class="tag ok">${t("link_close")}</span>` : ""}<span class="num">${mmss(s.d)}</span></button>`).join("") : emptyState(t("search_none", esc(q)), t("link_none"))}</div>`, ok: null, cancel: t("cancel") };
};
DIALOG.importar = () => {
  const url = S.form.url ?? "", kind = /spotify/.test(url) ? "Spotify" : /apple/.test(url) ? "Apple Music" : /tidal/.test(url) ? "Tidal" : "", bad = url && !kind;
  return { wide: true, title: t("imp_title"), body: `<p>${t("imp_body")}</p>${field("url", t("imp_link"), url, { hint: "https://open.spotify.com/playlist/…", icon: "link", bad: bad ? t("imp_bad") : "" })}${kind ? `<p class="hint">${ic("check", 14)} ${t("imp_detected", kind)}</p>` : `<p class="hint">${t("imp_hint")}</p>`}<div class="or"><span>${t("or")}</span></div><div class="group">${rowGo(t("imp_file"), t("imp_file_note"), "pickfile", "m3u", { icon: "folder" })}${rowGo(t("imp_dropbox"), t("imp_dropbox_note"), "dialog", "importar-dropbox", { icon: "cloud" })}</div>`, ok: [t("import"), "importnow", kind, kind ? "" : true] };
};
DIALOG["importar-dropbox"] = () => ({ wide: true, title: t("imp_dropbox"), body: S.demo === "error" ? banner("bad", "cloud", t("sign_in_again_x", "Dropbox"), "") : `<div class="group">${Object.entries(IMPORTS).filter(([, x]) => x.file).map(([n, x]) => rowGo(esc(n), count("songs", x.total), "importnow", n, { icon: "text" })).join("")}</div>`, ok: [t("back"), "dialog", "importar"], cancel: t("cancel") });
DIALOG.importando = ({ id = "Spotify" }) => {
  const { t: name, total, missing, file } = IMPORTS[id], step = S.form.step ?? 60, open = `data-id="${S.form.made}"`;
  if (step < 100) return { wide: true, title: t("imp_doing", esc(name)), body: `<p>${t(file ? "imp_reading_file" : "imp_reading", total)}</p><span class="load wide" role="progressbar" aria-label="${esc(t("imp_title"))}" aria-valuenow="${step}"><i style="width:${step}%"></i></span><p class="hint num">${t("imp_matching", Math.round(step / 100 * total), total)}</p>`, ok: null, cancel: t("cancel") };
  return { wide: true, title: t("imp_done", esc(name)), body: `<div class="ring">${ic("check", 28)}<b>${t("pl_matched", total - missing.length, total)}</b></div><p>${missing.length ? t("imp_done_body", missing.length) : t("imp_done_all")}</p>`, ok: missing.length ? [t("pl_review"), "go", "revisar-coincidencias", open] : [t("imp_open"), "go", "playlist", open], extra: missing.length ? [t("imp_open"), "go", "playlist", open] : null, cancel: null };
};
