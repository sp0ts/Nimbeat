// La música descargada: lo que se puede escuchar sin internet y lo que está bajando.

/** Lo que ya se descargó: las canciones de cada álbum que están en este PC sin ser suyas, y cuánto ocupan. */
const savedAlbums = () => owned().filter(a => a.src[0] !== "pc" && S.downloaded.has(a.id));
const savedSongs = a => a.tr.map((_, i) => i).filter(i => isDown(a, i));
const megasOf = a => savedSongs(a).reduce((n, i) => n + sizeOf(a, i), 0);
const savedTotal = () => { const list = savedAlbums(); return { n: list.reduce((n, a) => n + savedSongs(a).length, 0), mb: list.reduce((n, a) => n + megasOf(a), 0) }; };
const sayMegas = mb => mb > 1000 ? dec((mb / 1000).toFixed(1)) + " GB" : num(Math.round(mb)) + " MB";
/** Cuánto ocupan las descargas y la caché, y lo que queda para la caché. */
const storageCard = () => {
  const max = +S.set.cache, used = S.cacheempty ? 0 : Math.min(1.4, max), saved = (savedTotal().mb / 1000).toFixed(1);
  return `<div class="card space"><div class="meter" role="img" aria-label="${esc(t("st_used", dec(saved), dec(used)))}"><i class="a" style="flex:${saved}"></i><i class="b" style="flex:${used}"></i><i class="c" style="flex:${Math.max(.2, max - used)}"></i></div><p class="num"><span><i class="k a"></i>${t("st_downloads")} ${dec(saved)} GB</span><span><i class="k b"></i>${t("st_cache_word")} ${dec(used)} GB</span><span><i class="k c"></i>${t("st_free", dec((max - used).toFixed(1)))}</span></p></div>`;
};
const savedLine = () => { const { n, mb } = savedTotal(); return `${count("songs", n)} · ${sayMegas(mb)}`; };
PAGES.descargas = () => {
  if (S.demo === "empty" || S.fresh && !S.dl.length) return titled(t("downloaded_music"), t("no_internet"), emptyState(t("dl_none"), t("dl_none_body"), btn(t("go_library"), "go", "biblioteca", { icon: "lib" })));
  const list = savedAlbums(), going = S.demo === "error" ? [] : S.dl || (S.dl = [["ram", 7, 62], ["faros", 0, 0], ["faros", 1, 0], ["amor", 8, 0]]), wide = room() >= 640;
  const state = (n, pct, a) => n || S.dlpaused ? `<span class="cut">${t(S.dlpaused ? "dl_paused" : "dl_waiting")}</span>` : `<span class="load"><i style="width:${pct}%"></i></span><span class="num">${pct} %</span>`;
  const queue = columns(t("dl_now"), [[t("sort_title"), "minmax(120px,1.2fr)"], ...(wide ? [[t("sort_album"), "minmax(100px,1fr)"]] : []), [t("ui_col_source"), "84px"], [t("ui_col_state"), "minmax(130px,1fr)"], ...(wide ? [[t("dl_speed"), "84px", "nr"]] : []), ["", "28px"]], going.map(([id, i, pct], n) => { const { a, t: title } = songOf([id, i]); return [`${cv(id, 26, 3)}<b class="cut">${esc(title)}</b>`, ...(wide ? [`<span class="cut">${esc(a.t)}</span>`] : []), `<span class="cut">${esc(src(playsFrom(a)).name)}</span>`, state(n, pct, a), ...(wide ? [n || S.dlpaused ? "–" : dec("18.4") + " MB/s"] : []), ib("x", t("remove_x", title), "dlcancel", n, { kind: "plain small", size: 15 })]; }));
  const saved = a => `<span class="cut">${t("dlq_as", quality(a))}</span>`, ready = S.demo === "loading" ? skRows(6) : S.ui.view.descargas === "grid" ? `<div class="tiles" data-rove="grid">${list.map(a => albumTile(a, { sub: `<span class="cut">${esc(a.a)}</span><span class="tmeta num">${t("dlq_as", quality(a))}</span>` })).join("")}</div>`
    : albumTable(list, { cols: ["artist", "tracks", "saved", "size"], extra: { saved, size: a => sayMegas(megasOf(a)), tracks: a => { const n = savedSongs(a).length; return n < a.tr.length ? `${n} / ${a.tr.length}` : n; } }, acts: a => ib("trash", t("remove_download"), "undownload", a.id, { kind: "plain small", size: 15 }) });
  return titled(t("downloaded_music"), `${savedLine()} · ${t("no_internet")}`, `${S.demo === "error" ? banner("bad", "info", t("dl_failed", 2), t("dl_failed_body"), link(t("retry"), "retry")) : ""}${storageCard()}
${going.length ? group2(`${t("dl_now")} <span class="soft num">${going.length}</span>`, link(t(S.dlpaused ? "dl_resume" : "dl_pause"), "dlpause") + link(t("dl_stop"), "dlstop")) + queue : ""}
${group2(`${t("dl_ready")} <span class="soft num">${count("albums", list.length)}</span>`, gridOrList("descargas"))}${ready}`, btn(t("dl_convert"), "dialog", "convertir", { kind: "sec small", icon: "wave" }) + ib("drive", t("st_title"), "go", "ajustes-almacenamiento", { kind: "plain", size: 17 }));
};
DIALOG.convertir = () => ({ title: t("cv_title"), body: `<p>${t("cv_body", savedTotal().n)}</p>${radios("dlq", ["max", "mid", "low"], S.set.dlq)}<p class="hint">${t("cv_note")}</p>`, ok: [t("convert"), "notedlg", "cv_done"] });
