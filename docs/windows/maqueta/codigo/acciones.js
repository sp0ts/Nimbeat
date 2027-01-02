// Lo que hace cada botón, los atajos, la selección, arrastrar y los tiempos simulados.

const done = (key, ...args) => notify(t(key, ...args));
/** Aplica un cambio que se puede deshacer y avisa. */
function undoable(message, undo) { notify(message, () => { undo(); }); }
const later = (ms, fn) => { const id = setTimeout(() => { fn(); draw(); }, ms); return id; };
const data = el => el?.dataset || {};

Object.assign(ACT, {
  none() {}, more: (v, d, el) => { const box = el.closest(".moreline").previousElementSibling; box.scrollBy({ top: box.clientHeight * .8, behavior: calm() ? "auto" : "smooth" }); }, browseup: () => { S.form.up = !S.form.up; },
  // navegación
  go: (v, d) => go(v, { ...(d.id !== undefined ? { id: d.id } : {}), ...(d.q !== undefined ? { q: d.q } : {}), ...(d.part ? { part: d.part } : {}) }), finish: (v, d) => finish(v, d.id !== undefined ? { id: d.id } : {}), back: () => back(), forward: () => moveTo(S.at + 1),
  player: v => { closeLayers(); S.player = v; }, closeplayer: () => { S.player = null; S.fly = []; }, path: () => { S.fly = []; S.dialog = null; S.player = "ruta"; },
  panel: v => { S.fly = []; S.lyrfree = false; if (v === "letra-sincronizar") Object.assign(S, { pos: 0, playing: true }), S.lyr.marks = []; if (v.startsWith("letra-")) S.form = {}; S.player = S.player === v ? "reproduciendo" : v; },
  dock: () => { S.fly = []; S.ui.panel = !panelOpen(); }, sidetab: v => { if (S.player) S.player = { cola: "cola", letra: "letras", ruta: "ruta" }[v]; else Object.assign(S.ui, { tab: v, panel: true }); },
  view: (v, d) => { S.ui.view[d.of] = v; }, dense: () => { S.fly = []; S.ui.dense = !S.ui.dense; }, menudo: v => { S.fly = []; MENU_DO[v](); },
  minimize: () => { S.shell = "miniatura"; }, closewin: () => { if (S.set.closetray === "quit") { ACT.quit(); return; } S.shell = "bandeja"; done("sh_still"); }, maximize: () => toggleMax(), restore: () => { S.shell = null; S.closed = false; }, shell: v => { S.shell = S.shell !== v ? v : S.closed ? "cerrada" : "miniatura"; }, shellgo: v => { S.shell = null; if (PLAYER[v]) S.player = v; else go(v); }, quit: () => { closeLayers(); Object.assign(S, { playing: false, closed: true, shell: "cerrada", snack: null }); },
  setup: v => { closeLayers(); S.setup = { step: Math.min(5, +v), again: S.setup ? S.setup.again : S.demo !== "empty" && S.sources.length > 0 && S.unfinished == null && +v > 0 }; if (!S.setup.again && S.unfinished == null && !S.fresh) firstRun(); }, setupskip: () => { S.unfinished = Math.max(0, S.setup.step - 1); S.setup = null; S.dialog = null; leaveSetup(); }, setupclose: () => { S.setup = null; done("w_closed"); }, setupdone: () => { const again = S.setup.again; S.setup = null; S.unfinished = null; leaveSetup(); if (again) done("w_saved"); }, dismisssetup: () => { S.unfinished = null; done("card_dismissed"); },

  // capas
  dialog: (v, d) => { const n = d.n !== undefined ? +d.n : undefined; const keep = S.dialog && DIALOG_OF[S.dialog.kind || "x"]; if (!keep) S.form = {}; const from = document.activeElement?.closest?.("[data-part]"); if (!S.dialog) S.dialogFrom = S.fly.length ? S.flyFrom : from ? { part: from.id, ...focusKey(document.activeElement) } : null; S.fly = []; S.dialog = { k: v, id: d.id || undefined, kind: d.kind, n };
    if (v === "conectar-tidal-web") { S.form = { step: "loading" }; const mine = S.dialog; later(1100, () => { if (S.dialog === mine) S.form.step = ""; }); }
    if (v === "conectar-tidal-codigo") { const mine = S.dialog; later(3200, () => { if (S.dialog === mine) { S.tidalcode = true; ACT.connect("tidal"); } }); } },
  tidalweb: v => { S.form.step = v; const mine = S.dialog; later(1200, () => { if (S.dialog !== mine) return; S.tidalcode = false; if (S.sources.some(s => s.kind === "tidal")) ACT.notedlg("reconnected"); else ACT.connect("tidal"); }); },
  closedialog: () => { S.dialog = null; }, closefly: () => { S.fly = []; restoreFocus(S.flyFrom); }, info: (v, d, el) => openFly("info", { key: v }, el), notedlg: v => { S.dialog = null; done(v); }, note: v => { S.fly = []; done(v); },
  fly: (v, d, el) => { if (S.fly[0]?.k === v) { S.fly = []; return; } openFly(v, d.p ? JSON.parse(d.p) : {}, el); }, submenu: (v, d, el) => openFly(v, d.p ? JSON.parse(d.p) : {}, el, null, true),
  undo: () => { const u = S.snack?.undo; S.snack = null; u?.(); }, form: (v, d) => { S.form[d.k] = d.num ? +v : v; }, formset: v => { S.form[v] = 1; if (S.dialog?.k === "conectar-dropbox") { const mine = S.dialog; later(2600, () => { if (S.dialog === mine) { S.form = {}; S.dialog = { k: "elegir-carpeta", kind: "dropbox" }; } }); } },
  retry: () => { if (S.demo === "error") { S.demo = "ok"; syncTools(); done("retry_ok"); } else done("retrying"); },

  // reproducción
  pp: () => { if (cur()) S.playing = !S.playing; else S.player = "nada-sonando"; }, next: () => next(), prev: () => previous(), shuffle: () => toggleShuffle(), repeat: () => { S.rep = (S.rep + 1) % 3; }, seekto: v => { S.pos = Math.max(0, +v); S.playing = true; S.lyrfree = false; }, resume: () => { S.now = { alb: "animal", i: 1 }; S.playing = true; },
  mute: v => { const id = v || S.out, p = snd(id); if (volumeFixed(id)) { saysFixed(id); return; } p.muted = !p.muted; }, playalbum: (v, d) => { S.fly = []; playAlbum(v, +d.n || 0); }, shufflealbum: v => { S.fly = []; playAlbum(v, 0, true); }, albumdownload: v => { S.ctx = { songs: artAlbum(v) }; ACT.dialog("descargar", {}); }, playartist: v => { S.fly = []; playSongs(artistSongs(v), 0, { k: "artist", name: v }); }, shuffleartist: v => { S.fly = []; playSongs(artistSongs(v), 0, { k: "artist", name: v }, true); },
  playlist: v => { S.fly = []; const p = playlist(v); if (p.songs.length) playSongs(p.songs, 0, { k: "playlist", id: v }); else done("pl_empty"); }, shuffleplaylist: v => { S.fly = []; if (playlist(v).songs.length) playSongs(playlist(v).songs, 0, { k: "playlist", id: v }, true); else done("pl_empty"); }, playmix: v => { const m = MIXES.find(x => x.id === v); playSongs(m.songs, 0, { k: "mix", name: L(m.t) }); }, shufflemix: v => { const m = MIXES.find(x => x.id === v); playSongs(m.songs, 0, { k: "mix", name: L(m.t) }, true); },
  "playlist-all": v => playSongs(LISTS[v].songs, 0, LISTS[v].from), "shuffle-all": v => playSongs(LISTS[v].songs, 0, LISTS[v].from, true), shuffleeverything: () => playSongs(allSongs(), 0, { k: "library" }, true), shufflepart: v => { const list = sortedSongs(v); if (list.length) playSongs(list, 0, { k: v === "streaming" ? v : "library" }, true); }, randomalbum: () => playAlbum(ALBUMS[(cur() ? ALBUMS.indexOf(cur().a) + 7 : 5) % ALBUMS.length].id), playrecent: () => playSongs(byAdded().slice(0, 4).flatMap(a => a.tr.map((_, i) => [a.id, i])), 0, { k: "library" }),
  playmode: (v, d) => { S.fly = []; ACT[d.play](v, {}); S.queueMode = { mode: d.m }; done("mode_on", t("mode_" + d.m)); }, playrow: (v, d, el) => { const r = el.closest("[data-row]"), { songs, from } = LISTS[r.dataset.scope], [alb, i] = songs[+r.dataset.n]; if (isNow(alb, i)) S.playing = !S.playing; else playSongs(songs, +r.dataset.n, from); },
  // El corazón de una canción y la playlist Me gusta son lo mismo. El de un álbum de Tidal (td:) va aparte.
  like: v => {
    S.fly = [];
    const on = S.liked.has(v), [alb, i] = v.split(":");
    if (alb !== "td") { const p = playlist("liked"); editSongs(p, on ? p.songs.filter(s => s[0] + ":" + s[1] !== v) : [[alb, +i], ...p.songs], t(on ? "unliked" : "liked_done")); return; } on ? S.liked.delete(v) : S.liked.add(v); undoable(t(on ? "unliked" : "liked_done"), () => { on ? S.liked.add(v) : S.liked.delete(v); }); },

  // canciones del menú y de la selección
  // Reproducir desde un menú es lo mismo que el doble clic: en la cola salta a esa canción y conserva lo que sigue; en una lista, sigue con ella.
  songplay: () => {
    S.fly = [];
    const { songs, list, n, queued, now, from } = S.ctx, at = S.queue.indexOf(queued);
    if (queued && at >= 0) ACT.qplay(at); else if (now) Object.assign(S, { pos: 0, playing: true }); else if (songs.length === 1 && list) playSongs(list.songs, n, list.from); else playSongs(songs, 0, from || list?.from || { k: "library" });
  },
  songshuffle: () => { S.fly = []; playSongs(S.ctx.songs, 0, S.ctx.from, true); }, songnext: () => { S.fly = []; enqueue(ctxSongs(), true); }, songqueue: () => { S.fly = []; enqueue(ctxSongs(), false); }, addto: v => { S.fly = []; addToPlaylist(v, ctxSongs()); },
  selplay: () => { playSongs(pickedSongs(), 0, LISTS[S.sel.scope]?.from || { k: "library" }); clearSelection(); }, selnext: () => { enqueue(pickedSongs(), true); clearSelection(); }, selqueue: () => { enqueue(pickedSongs(), false); clearSelection(); }, selplaylist: (v, d, el) => { S.ctx = { songs: pickedSongs() }; openFly("a-playlist", {}, el); }, seldownload: () => { S.ctx = { songs: pickedSongs() }; ACT.dialog("descargar", {}); }, selclear: () => clearSelection(), pickone: (v, d, el) => select(el.closest("[data-key]"), { ctrlKey: true }),
  ctx: (v, d, el) => rowMenu(el.closest("[data-ctx]"), el), ctxnow: (v, d, el) => rowMenu({ dataset: { ctx: "now" } }, el), ctxalbum: (v, d, el) => { S.ctx = { songs: album(v).tr.map((_, i) => [v, i]) }; openFly("menu-album", { id: v }, el); }, ctxartist: (v, d, el) => { S.ctx = { songs: artistSongs(v) }; openFly("menu-artista", { id: v }, el); }, ctxplaylist: (v, d, el) => { S.ctx = { songs: playlist(v).songs }; openFly("menu-playlist", { id: v }, el); }, ctxcatalog: (v, d, el) => { S.ctx = { songs: album(v).tr.map((_, i) => [v, i]) }; openFly("menu-catalogo", { id: v }, el); }, ctxoutput: (v, d, el) => openFly("menu-salida", { id: v }, el),
  download: () => { const list = S.ctx?.songs || []; S.dialog = null; list.forEach(([a]) => { if (S.dl?.every(x => x[0] !== a)) S.dl.push([a, 0, 0]); }); undoable(t("dl_started", count("songs", list.length || 1)), () => { S.dl = (S.dl || []).filter(x => !list.some(s => s[0] === x[0] && x[2] === 0)); }); }, undownload: v => { S.fly = []; S.downloaded.delete(v); undoable(t("dl_removed"), () => S.downloaded.add(v)); }, usecopy: v => { const [a, i] = S.ctx?.songs?.[0] || ["animal", 1]; S.once = { ...S.once, [a + ":" + i]: v }; S.dialog = null; done("copy_using", src(v).name); }, undownloadlist: v => { S.fly = []; const old = new Set(S.downloaded); playlist(v).songs.forEach(s => S.downloaded.delete(s[0])); undoable(t("dl_removed"), () => { S.downloaded = old; }); },
  pincopy: (v, d) => { const p = playlist(d.id), old = p.pins; p.pins = { ...old, [d.key]: v }; if (!v) delete p.pins[d.key]; S.dialog = null; undoable(v ? t("pl_pinned", src(v).name) : t("pl_unpinned"), () => { p.pins = old; }); },
  queuemode: v => { const c = cur(), old = [S.queueMode, S.once]; if (c && !S.form.qnow) S.once = { ...S.once, [c.a.id + ":" + c.i]: nowCopy().id }; else S.once = {}; S.queueMode = v === "settings" ? null : { mode: v, order: v === "order" ? [...S.order] : [] }; S.dialog = null; undoable(t("cr_queue_done", lower(t("cr_" + v))), () => { [S.queueMode, S.once] = old; }); }, formtoggle: v => { S.form[v] = !S.form[v]; },

  // cola
  qplay: v => { const n = +v; S.past.push([S.now.alb, S.now.i]); const [alb, i] = S.queue[n]; S.queue = S.queue.filter((q, k) => k > n || (q[2] && k !== n)); Object.assign(S, { now: { alb, i }, pos: 0, playing: true, outside: null }); }, qremove: v => { const [q] = S.queue.splice(+v, 1); S.fly = []; undoable(t("q_removed"), () => S.queue.splice(+v, 0, q)); }, qclear: () => { S.fly = []; const old = S.queue; S.queue = []; undoable(t("q_cleared"), () => { S.queue = old; }); }, qmove: (v, d) => { S.fly = []; REORDER.queue(+v, +v + +d.d); },

  // biblioteca
  // Filtrar por fuente vale en las cuatro pantallas de Mi música; desde otro lugar, lleva a la última que se usó. En Carpetas es ir a otra
  // carpeta. Tidal no es un filtro: lleva a su página, en Streaming.
  filter: v => {
    S.fly = [];
    if (isTidal(v)) { go("streaming"); return; }
    const p = here().p, set = () => { S.lib.src = v; }, to = FILTERED.includes(p) ? p : S.filtertab || "albumes";
    if (to !== "carpetas") { if (to === p) set(); else go(to, {}, set); } else if (v === "all") { if (to === p) set(); else go(to, { ...S.folder }, set); } else go(to, { src: v, path: S.folder.src === v ? S.folder.path : [] }, set);
  },
  setq: v => { S.lib.q = v; }, setoffline: () => { S.lib.offline = !S.lib.offline; }, clearfilters: () => { Object.assign(S.lib, { q: "all", offline: false }); S.fly = []; }, sort: (v, d) => { if (d.k === "songs") ACT.sortsongs(v); else S.lib[d.k] = v; S.fly = []; }, sortsongs: v => { const [by, dir] = S.lib.songs; S.lib.songs = by === v ? [v, -dir] : [v, 1]; }, srcnav: v => ACT.filter(S.lib.src === v && FILTERED.includes(here().p) ? "all" : v),
  // Marcar una columna siempre la muestra, aunque salga otra: una marcada que no cabe entra en vez de desmarcarse.
  col: v => {
    const bring = LISTS[S.fly.at(-1)?.params.scope]?.hidden.includes(v), on = S.ui.cols.includes(v) && !bring;
    S.ui.cols = Object.keys(COLS).filter(k => k === v ? !on : S.ui.cols.includes(k));
    S.ui.picked = [...S.ui.picked.filter(k => k !== v), ...(on ? [] : [v])];
  },
  streamtab: v => go("streaming", { id: v }), tloadopen: () => { S.ui.tload = !S.ui.tload; },
  colreset: () => { Object.assign(S.ui, { cols: [...USUAL_COLS], picked: [], widths: {} }); }, folder: (v, d) => go("carpetas", { src: v, path: d.path ? JSON.parse(d.path) : [] }),

  // playlists
  plcreate: () => { const name = (S.form.plnew || "").trim(); if (!name) { S.form.bad = "plnew"; return; } const songs = S.dialog.id === "songs" ? [...S.ctx.songs] : [], id = newList({ t: name, mix: mixOf(songs), n: songs.length, covers: songs.slice(0, 4).map(s => s[0]), songs }); go("playlist", { id }); done("pl_created", name); }, pldelete: v => { const old = S.playlists, p = playlist(v); S.playlists = old.filter(x => x.id !== v); go("playlists"); dropFromHistory(e => ["playlist", "playlist-editar", "revisar-coincidencias", "actualizar-enlace"].includes(e.p) && e.id === v); undoable(t("pl_deleted", p.t), () => { S.playlists = old; }); },
  plmove: (v, d) => { S.fly = []; REORDER["playlist:" + d.id](+v, +v + +d.d); }, plremove: (v, d) => { S.fly = []; const p = playlist(d.id); editSongs(p, p.songs.filter((_, n) => n !== +v), t("pl_removed_song", songOf(p.songs[+v]).t)); }, duplicate: v => { S.fly = []; const p = playlist(v), name = `${plName(p)} (${t("copy_lc")})`, id = newList({ ...p, t: name, account: false, readOnly: false, from: null, songs: [...p.songs] }); go("playlist", { id }); done("pl_created", name); }, rule: (v, d) => { const p = playlist(d.id); if (p) p.rule = v; }, ordermove: (v, d) => { const [x] = S.order.splice(+v, 1); S.order.splice(+v + +d.d, 0, x); },
  pickadd: v => { const list = S.form.picked || []; S.form.picked = list.includes(v) ? list.filter(x => x !== v) : [...list, v]; }, pladd: v => { const list = (S.form.picked || []).map(k => [k.split(":")[0], +k.split(":")[1]]); S.dialog = null; addToPlaylist(v, list); }, addqclear: () => { S.form.addq = ""; }, linkqclear: () => { S.form.linkq = ""; }, linksong: (v, d) => { const p = playlist(d.id), m = p.missing[+d.n]; S.dialog = null; editSongs(p, [...p.songs, [v.split(":")[0], +v.split(":")[1]]], t("linked", m[0]), { missing: p.missing.filter(x => x !== m) }); },
  importnow: v => { S.form = { step: 0 }; const mine = S.dialog = { k: "importando", id: v }; const run = () => { if (S.dialog !== mine) return; S.form.step = Math.min(100, S.form.step + 14); if (S.form.step < 100) later(260, run); else S.form.made = importList(v); }; later(260, run); }, updapply: v => { const p = playlist(v), { fresh, gone } = linkChanges(p), off = S.form.updkeep ? [] : gone; finish("playlist", { id: v }); editSongs(p, [...p.songs.filter(s => !off.some(x => sameSong(x, s))), ...fresh], t("upd_done")); },
  pickfile: v => { S.dialog = null; S.fly = []; if (v === "m3u") { ACT.importnow("Viaje al sur.m3u8"); return; } if (v === "eq") { Object.assign(snd().eq, { kind: "para", on: true, preset: "ParametricEQ.txt", para: flatEq().para.slice(0, 5) }); S.form = {}; } if (v === "lrc") { S.lyr.from = t("ly_from_lrc"); S.player = "letras"; } done("picked_" + v); }, openfile: () => { S.shell = "abrir-con"; }, openoutside: v => outside([v]), queueoutside: v => { S.shell = null; S.closed = false; done("queued_file", v); },

  // buscar
  clearq: () => { S.search.q = ""; later(0, () => $("#q")?.focus()); }, findall: () => { const q = S.search.q.trim(); if (!q) return; S.search.recent = [q, ...S.search.recent.filter(x => x !== q)].slice(0, 5); go("buscar"); }, findrecent: v => { S.search.q = ""; go("buscar", { q: v }); }, findsong: (v, d) => { const list = results().so, [alb, i] = d.id.split(":"); S.ui.find = false; playSongs(list, list.findIndex(s => sameSong(s, [alb, +i])), { k: "search", name: S.search.q }); }, scope: v => { S.fly = []; S.search.scope = v; }, recent: v => go("buscar", { q: v }), clearrecent: () => { const old = S.search.recent; S.search.recent = []; undoable(t("recent_cleared"), () => { S.search.recent = old; }); }, clearsetq: () => { S.setq = ""; }, setresult: (v, d) => { const kind = { ix_dlna: "dlna", ix_bt: "bt" }[d.ix]; S.ui.folded = S.ui.folded.filter(k => k !== kind); /* lo que se buscó llega a la vista aunque esté plegado */ if (v === "ajustes-avanzado") S.advopen = true; if (v.startsWith("dlg:")) { go("tu"); S.dialog = { k: v.slice(4) }; } else go(v); S.setq = ""; },
  keep: v => { S.fly = []; const on = S.kept.has(v); on ? S.kept.delete(v) : S.kept.add(v); undoable(t(on ? "td_removed" : "td_added"), () => { on ? S.kept.add(v) : S.kept.delete(v); }); }, follow: v => { const on = S.following.has(v); on ? S.following.delete(v) : S.following.add(v); undoable(t(on ? "td_unfollowed" : "td_followed", v), () => { on ? S.following.add(v) : S.following.delete(v); }); },

  // ajustes
  rowtoggle: (v, d, el) => { const b = el.querySelector(".tog"); run(b); }, set: (v, d) => { S.set[v] = d.to !== undefined ? d.to : !S.set[v]; }, choose: (v, d) => { S.fly = []; if (d.of) S.sound[d.of].xf = +v; else choiceSet(d.k, v); if (d.k === "theme" || d.k === "lang") syncTools(); restoreFocus(S.flyFrom); }, theme: v => { S.theme = v; syncTools(); }, resting: v => { S.set.resting = +v; }, profile: v => { S.profile = TOOL.profile = v; S.advopen = false; S.set.rg = v === "essential" ? "album" : "off"; syncTools(); if (!S.setup) done("profile_on", t("profile_" + v)); }, advopen: () => { S.advopen = true; }, logopen: () => { S.logopen = !S.logopen; }, fmt: v => { S.fmt.has(v) ? S.fmt.delete(v) : S.fmt.add(v); }, clearcache: () => { S.cacheempty = true; done("st_cleared"); }, checkupdate: () => { S.set.update = true; done("upd_found", "1.1.0"); }, fanartsave: () => { S.set.fanart = (S.form.fanart || "").trim(); S.dialog = null; done("saved"); },
  dlpause: () => { S.dlpaused = !S.dlpaused; }, dlstop: () => { const old = S.dl; S.dl = []; undoable(t("dl_stopped"), () => { S.dl = old; }); }, dlcancel: v => { const [x] = S.dl.splice(+v, 1); undoable(t("dl_cancelled"), () => S.dl.splice(+v, 0, x)); },

  moreplays: () => { S.ui.plays += 100; }, forgetplays: () => { S.dialog = null; S.forgot = true; S.ui.plays = 100; done("hist_done"); },
  foldout: v => { S.ui.folded = S.ui.folded.includes(v) ? S.ui.folded.filter(k => k !== v) : [...S.ui.folded, v]; },

  // sonido
  output: v => { const old = S.out; S.fly = S.fly.filter(x => x.k === "sonido"); if (v === "dc03" || v === old) return; S.out = v; undoable(t("playing_on", outName(output(v))), () => { S.out = old; }); }, outmode: (v, d) => { snd(d.id).mode = v; }, volmode: (v, d) => { snd(d.id).volmode = v; }, dsdmode: (v, d) => { snd(d.id).dsd = v; }, outpcm: (v, d) => { snd(d.id).pcm = !!v; done("next_song"); }, rgset: v => { S.set.rg = v; }, balcenter: v => { snd(v).bal = 0; }, bitperfect: () => { const undo = makeBitPerfect(); S.fly = S.fly.filter(x => x.k === "sonido"); undoable(t("bp_done"), undo); }, renameout: v => { const n = (S.form.outname ?? "").trim(); if (n) S.names[v] = n; else if (S.form.outname !== undefined) delete S.names[v]; S.dialog = null; done("saved"); }, forgetout: v => { S.forgotten.add(v); S.dialog = null; go("salidas"); dropFromHistory(e => e.p === "salida" && e.id === v); undoable(t("forgotten", outName(output(v))), () => S.forgotten.delete(v)); },
  eqof: v => { if (v === S.out || v === "dc03") go("ecualizador"); else { ACT.output(v); go("ecualizador"); } }, eqtoggle: () => { const e = snd().eq; e.on = !e.on; }, eqkind: v => { const e = snd().eq; if (v !== "para" && e.kind !== v) { const base = presetOf(e.preset), from = { 5: "5", 10: "10", 15: "15" }[e.g.length]; e.g = base?.g ? spread(base.g, v, base.kind) : spread(e.g, v, from); } e.kind = v; }, preset: v => { S.fly = []; applyPreset(snd().eq, presetOf(v)); }, presetsave: () => { const n = (S.form.presetname || "").trim(); if (!n) { S.form.bad = "presetname"; return; } S.set.presets = [...S.set.presets.filter(p => p.name !== n), presetFrom(n, snd().eq)]; snd().eq.preset = n; S.dialog = null; done("eq_saved", n); }, presetdelete: v => { S.fly = []; const old = S.set.presets; S.set.presets = old.filter(p => p.name !== v); undoable(t("deleted"), () => { S.set.presets = old; }); }, preauto: () => { snd().eq.pre = null; }, bandadd: () => { snd().eq.para.push(["peak", 1000, 0, 1]); }, bandremove: v => { const e = snd().eq, [b] = e.para.splice(+v, 1); undoable(t("eq_band_removed"), () => e.para.splice(+v, 0, b)); }, bandtype: (v, d) => { S.fly = []; const b = snd().eq.para[+d.i]; b[0] = v; if (NO_GAIN.has(v)) b[2] = 0; snd().eq.preset = "*"; },
  autoeq: v => { const e = snd().eq; Object.assign(e, { kind: "para", on: true, preset: v + " (AutoEQ)", pre: null, para: flatEq().para }); finish("ecualizador"); done("eq_applied", v); }, autoeqclear: () => { S.form.autoeq = ""; },

  // letras
  lyrstate: v => { S.fly = []; const old = S.lyr.state; S.lyr.state = v; undoable(t("ly_changed"), () => { S.lyr.state = old; }); }, lyroffset: v => { S.lyr.offset = Math.max(-10, Math.min(10, S.lyr.offset + +v)); shownLine = -3; }, lyrback: () => { S.lyrfree = false; shownLine = -3; }, lyrclear: () => { S.form.lyrq = ""; }, lyruse: v => { Object.assign(S.lyr, { state: v, from: "LRCLIB" }); S.player = "letras"; done("ly_changed"); }, lyrsave: () => { const timed = /\[\d+:\d+/.test(S.form.lyrtext ?? "[0:00]"); Object.assign(S.lyr, { state: timed ? "synced" : "plain", from: t("ly_from_you") }); S.player = "letras"; done("saved"); }, lyrwipe: () => { S.form.lyrtext = ""; }, syncmark: () => { if (S.lyr.marks.length < LYRICS.length) S.lyr.marks.push(S.pos); }, syncundo: () => { const p = S.lyr.marks.pop(); S.pos = Math.max(0, (p || 0) - 3); }, syncreset: () => { S.lyr.marks = []; S.pos = 0; }, syncsave: () => { Object.assign(S.lyr, { state: "synced", from: t("ly_from_you") }); S.player = "letras"; done("saved"); },

  // fuentes
  tryconnect: (v, d) => { const f = S.form; f.error = f.bad = ""; f.works = false; const need = (id, k) => { f.bad = id; f.why = t(k); }; if (!(f.addr || "").trim()) return need("addr", "needs_address"); if (["subsonic", "jellyfin", "sftp"].includes(v) && !(f.user || "").trim()) return need("user", "needs_user"); f.busy = true; const mine = S.dialog; later(900, () => { if (S.dialog !== mine) return; f.busy = false; if (S.demo === "error" || /^(mala|bad|1234)$/i.test(f.pass || "")) { f.error = t(S.demo === "error" ? "err_no_answer" : "err_login"); if (S.demo !== "error") { f.bad = "pass"; f.why = t("err_login"); } } else if (d.test) f.works = true; else if (S.dialog.id) ACT.notedlg("reconnected"); else if (["subsonic", "jellyfin"].includes(v)) ACT.connect(v); else S.dialog = { k: v === "sftp" ? "huella-servidor" : "elegir-carpeta", kind: v }; }); },
  connect: v => connectSource(v), removesource: v => { const old = S.sources, s = src(v); S.sources = old.filter(x => x.id !== v); if (S.lib.src === v) S.lib.src = "all"; if (s.kind === "tidal") S.tload = null; go("fuentes"); dropFromHistory(e => e.p === "fuente" && e.id === v); undoable(t("source_removed", s.name), () => { S.sources = old; }); }, renamesource: v => { const s = src(v), n = (S.form.srcname ?? s.name).trim(); if (n) s.name = n; S.dialog = null; done("saved"); }, setsource: (v, d) => { S.fly = []; src(d.id)[d.k] = v; done("regrouping"); }, update: v => { S.fly = []; const s = src(v); s.busy = true; done("updating_x", s.name); later(2600, () => { s.busy = false; done("up_to_date", s.name); }); }, test: v => done(offline(v) ? "err_no_answer" : "works"),
});

const artistSongs = v => albumsBy(v).flatMap(a => a.tr.map((_, i) => [a.id, i]));
function enqueue(songs, first) {
  const list = songs.map(s => [s[0], s[1], 1]), mine = S.queue.filter(q => q[2]).length;
  if (!cur()) { playSongs(songs, 0, S.from); return; }
  const at = first ? 0 : mine;
  S.queue.splice(at, 0, ...list);
  undoable(songs.length === 1 ? t(first ? "plays_next" : "added_queue") : t(first ? "n_play_next" : "n_added_queue", songs.length), () => { S.queue = S.queue.filter(q => !list.includes(q)); });
}
const sameSong = (a, b) => a[0] === b[0] && a[1] === b[1];
/** Cuántas canciones hay en Hi-Res (también DSD), en calidad CD y con pérdida. */
const mixOf = songs => songs.reduce((m, [alb, i]) => { const a = album(alb), q = a.other?.[i] || a.q; m[isDsd(q) || q.startsWith("24") ? 0 : q.includes("/") ? 1 : 2]++; return m; }, [0, 0, 0]);
/** Los corazones encendidos son los de Me gusta. */
const syncLiked = () => { S.liked = new Set([...[...S.liked].filter(k => k.startsWith("td:")), ...playlist("liked").songs.map(s => s[0] + ":" + s[1])]); };
/** Cambia las canciones de una playlist, con Deshacer. La cantidad y la barra de calidades cambian con ellas. */
function editSongs(p, songs, message, more = {}) {
  const old = { songs: p.songs, n: p.n, mix: p.mix, covers: p.covers, missing: p.missing }, was = mixOf(p.songs), now = mixOf(songs);
  Object.assign(p, { songs, n: p.n + songs.length - p.songs.length, mix: p.mix.map((x, i) => Math.max(0, x + now[i] - was[i])), covers: p.covers.length ? p.covers : songs.slice(0, 4).map(s => s[0]), ...more });
  syncLiked();
  undoable(message, () => { Object.assign(p, old); syncLiked(); });
}
function newList(p) { S.made = (S.made || 0) + 1; const id = "n" + S.made; S.playlists = [...S.playlists, { ...p, id }]; return id; }
/** Agrega la playlist importada: las canciones de muestra y, para el resto, la misma mezcla de calidades. */
function importList(v) {
  const { t: name, from, total, missing, songs } = IMPORTS[v], n = total - missing.length, own = mixOf(songs), hi = own[0] + Math.round((n - songs.length) / 2), low = own[2];
  return newList({ t: name, from, n, mix: [hi, n - hi - low, low], covers: [...new Set(songs.map(s => s[0]))].slice(0, 4), songs: songs.map(s => [...s]), ...(missing.length ? { missing: missing.map(m => [...m]) } : {}), today: true });
}
function addToPlaylist(id, songs) {
  const p = playlist(id), list = songs.map(s => [s[0], s[1]]).filter(s => id !== "liked" || !p.songs.some(x => sameSong(x, s)));   // en Me gusta, cada canción una vez
  editSongs(p, [...p.songs, ...list], t("added_to", plName(p)));
}
/** Una fuente recién conectada, con la dirección que se escribió. La primera de cada tipo es la de los datos; las demás, otra parecida. */
function newSource(kind, at) {
  const own = SOURCES.find(s => s.kind === kind && !S.sources.some(x => x.id === s.id)), used = S.sources.filter(s => !SOURCES.some(x => x.id === s.id)).length;
  const [c, cd] = SPARE_COLORS[used % SPARE_COLORS.length], [x, y, r] = SPARE_SPOTS[used % SPARE_SPOTS.length];
  const s = { ...(own || { id: kind + S.sources.length, kind, ...MORE_SOURCES[kind], c, cd, x, y, r }), organize: "tags", cover: "folder", user: "ana" };
  if (at) s.at = at;
  return s;
}
function connectSource(kind) {
  const at = ["pc", "dropbox", "plex", "tidal"].includes(kind) ? "" : (S.form.addr || "").trim();
  S.dialog = null;
  if (S.demo === "error" && kind === "dropbox" && !S.setup) { S.demo = "ok"; syncTools(); done("reconnected"); return; }
  if (S.demo === "empty") { S.demo = "ok"; syncTools(); }
  const s = newSource(kind, at);
  S.sources = [...S.sources, s];
  if (S.setup) {
    S.wz.scan[s.id] = .1;
    const step = () => { S.wz.scan[s.id] += .18; if (S.wz.scan[s.id] >= 1) delete S.wz.scan[s.id]; else later(260, step); };
    later(260, step);
    return;
  }
  if (kind === "tidal") firstLoad(s);
  else { s.busy = true; later(3200, () => { s.busy = false; }); }
  if (here().p !== "streaming") go("fuentes");   // quien conecta desde Streaming se queda ahí, viendo llegar su música
  done("source_added", s.name);
}
/** La primera carga de Tidal avanza sola, etapa por etapa. En pausa espera a que vuelva internet. */
function firstLoad(s) {
  const load = S.tload = { stage: 0, done: 0 };
  const step = () => {
    if (S.tload !== load || !S.sources.includes(s)) return;
    const all = loadTotal(load.stage);
    if (!load.paused) load.done = Math.min(all, load.done + Math.ceil(all / 9));
    if (load.done < all) { later(420, step); return; }
    if (load.stage === 2) { S.tload = null; return; }
    later(420, () => { if (S.tload !== load) return; load.stage++; load.done = 0; step(); });
  };
  later(420, step);
}
/** Nimbeat recién instalado: sin fuentes, sin playlists y sin nada que retomar. */
function firstRun() { Object.assign(S, { fresh: true, sources: [], playlists: S.playlists.filter(p => p.id === "liked").map(p => ({ ...p, n: 0, mix: [0, 0, 0], covers: [], songs: [] })), liked: new Set(), downloaded: new Set(), dl: [], now: null, queue: [], past: [], playing: false }); }
function leaveSetup() { if (S.demo === "empty" && S.sources.length) { S.demo = "ok"; syncTools(); } go("inicio"); }
function outside(names) {
  closeLayers();
  S.closed = false;
  Object.assign(S, { outside: "C:\\Descargas\\" + names[0], now: { alb: "tren", i: 2 }, pos: 0, playing: true, player: "reproduciendo", dropping: false });
}

// ---------------------------------------------------------------- selección y menú de clic derecho

const clearSelection = () => { S.sel = { scope: "", ids: new Set(), anchor: null }; };
/** Lo que se elige son álbumes, no canciones. */
const pickingAlbums = () => S.sel.scope.endsWith("albumes");
const pickedSongs = () => pickingAlbums() ? [...S.sel.ids].flatMap(id => album(id).tr.map((_, i) => [id, i])) : [...S.sel.ids].map(Number).sort((a, b) => a - b).map(n => LISTS[S.sel.scope].songs[n]);
/** Elige una fila o portada: sola, con Ctrl se suma o se quita, y con Mayús se toma todo hasta la última. */
function select(el, ev) {
  const { scope, key } = el.dataset;
  if (S.sel.scope !== scope) S.sel = { scope, ids: new Set(), anchor: null };
  if (ev.shiftKey && S.sel.anchor !== null) {
    const keys = [...document.querySelectorAll(`#stage [data-key][data-scope="${CSS.escape(scope)}"]`)].map(e => e.dataset.key), [a, b] = [keys.indexOf(S.sel.anchor), keys.indexOf(key)].sort((x, y) => x - y);
    S.sel.ids = new Set(keys.slice(a, b + 1));
    return;
  }
  if (ev.ctrlKey || ev.metaKey) S.sel.ids.has(key) ? S.sel.ids.delete(key) : S.sel.ids.add(key); else S.sel.ids = new Set([key]);
  S.sel.anchor = key;
}
/** Ctrl + A: toda la lista donde está el foco; si no está en ninguna, la de la pantalla. */
function selectAll(from) {
  const tiles = from.closest?.("[data-tile][data-scope]:not([data-scope=''])") || !from.closest?.("[data-row]") && $("#main [data-tile][data-scope]:not([data-scope=''])");
  if (tiles) { const ids = sortedAlbums(tiles.dataset.scope === "albumes" ? "own" : "streaming").map(a => a.id); S.sel = { scope: tiles.dataset.scope, ids: new Set(ids), anchor: ids[0] }; return; }
  const row = from.closest?.("[data-row][data-ctx=song]") || $("#main [data-row][data-ctx=song]");
  if (row) S.sel = { scope: row.dataset.scope, ids: new Set(LISTS[row.dataset.scope].songs.map((_, n) => String(n))), anchor: "0" };
}
function rowMenu(el, from, point) {
  const { ctx, id } = el.dataset;
  if (ctx === "none") return;
  if (ctx === "cols") return openFly("columnas", { scope: el.dataset.scope }, from || el.querySelector("button"), null);
  if (ctx === "song") {
    const { scope } = el.dataset, n = +el.dataset.n;
    if (!(selected(scope, n) && S.sel.ids.size > 1)) select(el, {});
    const many = S.sel.ids.size > 1, pl = scope.startsWith("pl:") && playlist(scope.slice(3));
    S.ctx = { scope, n, list: LISTS[scope], songs: many ? pickedSongs() : [LISTS[scope].songs[n]], extra: pl && !pl.readOnly && pl.id !== "liked" && !many ? [{ icon: "lock", t: t("pl_pick_copy"), a: "dialog", v: "fijar-copia", more: `data-id="${pl.id}"`, off: album(LISTS[scope].songs[n][0]).src.length < 2 }, { icon: "x", t: t("pl_remove_from"), a: "plremove", v: n, more: `data-id="${pl.id}"` }] : [] };
    return openFly("menu-cancion", {}, from, point);
  }
  if (ctx === "queue") {
    const n = +el.dataset.n;
    S.ctx = { songs: [S.queue[n]], queued: S.queue[n], extra: [{ icon: "up", t: t("move_up"), a: "qmove", v: n, more: `data-d="-1"`, off: n === 0 }, { icon: "down", t: t("move_down"), a: "qmove", v: n, more: `data-d="1"`, off: n === S.queue.length - 1 }, { icon: "x", t: t("q_remove"), a: "qremove", v: n }] };
    return openFly("menu-cancion", {}, from, point);
  }
  if (ctx === "now") { S.ctx = { songs: [[S.now.alb, S.now.i]], now: true }; return openFly("menu-cancion", {}, from, point); }
  if (ctx === "track") { const [alb, i] = id.split(":"); S.ctx = { songs: [[alb, +i]], from: { k: "search", name: S.search.q } }; return openFly("menu-cancion", {}, from, point); }
  if (ctx === "edit") {   // una fila al editar una playlist
    const n = +el.dataset.n, p = playlist(id), own = `data-id="${id}"`;
    S.ctx = { n, list: { songs: p.songs, from: { k: "playlist", id } }, songs: [p.songs[n]], extra: [{ icon: "up", t: t("move_up"), a: "plmove", v: n, more: `data-d="-1" ${own}`, off: n === 0 }, { icon: "down", t: t("move_down"), a: "plmove", v: n, more: `data-d="1" ${own}`, off: n === p.songs.length - 1 }, { icon: "x", t: t("pl_remove_from"), a: "plremove", v: n, more: own }] };
    return openFly("menu-cancion", {}, from, point);
  }
  if (ctx === "folder") { const place = { src: el.dataset.src, path: JSON.parse(el.dataset.path) }; S.ctx = { songs: folderSongs(place), from: { k: "folder", name: place.path.at(-1) || src(place.src).name, ...place } }; return openFly("menu-carpeta", place, from, point); }
  if (ctx === "mix") { const m = MIXES.find(x => x.id === id); S.ctx = { songs: m.songs, from: { k: "mix", name: L(m.t) } }; return openFly("menu-mix", { id }, from, point); }
  if (ctx === "album" && pickingAlbums() && S.sel.ids.has(id) && S.sel.ids.size > 1) { S.ctx = { songs: pickedSongs() }; return openFly("menu-cancion", {}, from, point); }
  const map = { album: ["menu-album", () => artAlbum(id)], artist: ["menu-artista", () => artistSongs(id)], playlist: ["menu-playlist", () => playlist(id).songs], catalog: ["menu-catalogo", () => artAlbum(id)], output: ["menu-salida", () => []], source: ["menu-fuente", () => []], preset: ["menu-preset", () => []] }[ctx];
  if (map) { S.ctx = { songs: map[1]() }; openFly(map[0], { id }, from, point); }
}
const artAlbum = id => album(id).tr.map((_, i) => [id, i]);

// ---------------------------------------------------------------- arrastrar para ordenar

const REORDER = new Proxy({}, { get: (_, name) => (from, to) => {
  if (name === "queue") {
    if (to < 0 || to >= S.queue.length || from === to) return;
    const old = S.queue, list = [...old], [q] = list.splice(from, 1), near = list[Math.min(to, list.length - 1)] || q;
    list.splice(to, 0, to === 0 || list[to - 1]?.[2] && (list[to]?.[2] || near[2]) ? [q[0], q[1], 1] : [q[0], q[1]]);
    S.queue = [...list.filter(x => x[2]), ...list.filter(x => !x[2])];
    undoable(t("q_moved"), () => { S.queue = old; });
  } else if (name.startsWith("playlist:")) {
    const p = playlist(name.slice(9));
    if (to < 0 || to >= p.songs.length || from === to) return;
    const old = p.songs, list = [...old], [s] = list.splice(from, 1);
    list.splice(to, 0, s); p.songs = list;
    undoable(t("pl_moved"), () => { p.songs = old; });
  }
} });
let drag = null;
function dragStart(ev) {
  const grip = ev.target.closest("[data-grip]"), box = grip?.closest("[data-reorder]");
  if (!box || ev.button) return;
  ev.preventDefault();
  const row = grip.closest("[data-row]"), rows = [...box.querySelectorAll("[data-row]")], tops = rows.map(r => r.getBoundingClientRect());
  drag = { box, row, rows, tops, from: rows.indexOf(row), to: rows.indexOf(row), y: ev.clientY, z: scale() };
  row.classList.add("dragging"); box.classList.add("sorting");
}
function dragMove(ev) {
  if (!drag) return;
  const dy = ev.clientY - drag.y, mid = drag.tops[drag.from].top + drag.tops[drag.from].height / 2 + dy;
  let to = drag.tops.findIndex(r => mid < r.top + r.height / 2 + (dy > 0 ? r.height / 2 : 0));
  if (to < 0) to = drag.rows.length - 1;
  drag.to = to;
  drag.row.style.transform = `translateY(${dy / drag.z}px)`;
  const h = drag.tops[drag.from].height / drag.z;
  drag.rows.forEach((r, i) => { if (r !== drag.row) r.style.transform = i > drag.from && i <= to ? `translateY(${-h}px)` : i < drag.from && i >= to ? `translateY(${h}px)` : ""; });
  // El título que separa las dos partes de la cola se corre con las filas que lo cruzan.
  const line = drag.box.querySelector("[data-divider]");
  if (line) { const first = drag.rows.filter(r => r.compareDocumentPosition(line) & Node.DOCUMENT_POSITION_FOLLOWING).length; line.style.transform = drag.from < first && to >= first ? `translateY(${-h}px)` : drag.from >= first && to < first ? `translateY(${h}px)` : ""; }
}
function dragEnd(cancel) {
  if (!drag) return;
  const { box, rows, from, to } = drag;
  rows.forEach(r => { r.style.transform = ""; r.classList.remove("dragging"); });
  box.querySelectorAll("[data-divider]").forEach(e => { e.style.transform = ""; });
  box.classList.remove("sorting");
  drag = null;
  if (cancel !== true && from !== to) { REORDER[box.dataset.reorder](from, to); draw(); }
}

/** Llevar canciones a una playlist de la izquierda. */
let carry = null;
function carryMove(ev) {
  if (!carry) return;
  if (!carry.on && Math.hypot(ev.clientX - carry.x, ev.clientY - carry.y) < 8) return;
  if (!carry.on) { carry.on = true; const n = +carry.row.dataset.n, { scope } = carry.row.dataset; carry.songs = selected(scope, n) ? pickedSongs() : [LISTS[scope].songs[n]]; $("#ghost").textContent = carry.songs.length === 1 ? songOf(carry.songs[0]).t : count("songs", carry.songs.length); $("#ghost").hidden = false; }
  const box = $("#win").getBoundingClientRect(), z = scale();
  $("#ghost").style.transform = `translate(${(ev.clientX - box.left) / z + 12}px,${(ev.clientY - box.top) / z + 10}px)`;
  const under = document.elementFromPoint(ev.clientX, ev.clientY)?.closest("[data-droppl]");
  carry.to = under && !playlist(under.dataset.droppl).readOnly ? under.dataset.droppl : null;
  document.querySelectorAll("[data-droppl]").forEach(e => e.classList.toggle("target", e.dataset.droppl === carry.to));
}
function carryEnd() {
  if (!carry) return;
  $("[data-droppl].target")?.classList.remove("target");
  if (carry.on && carry.to) addToPlaylist(carry.to, carry.songs);
  if (carry.on) { $("#ghost").hidden = true; draw(); }
  carry = null;
}

function carryCancel() { if (!carry) return; carry.to = null; carryEnd(); }

/** Mueve un punto del ecualizador con el mouse. */
let point = null;
function moveBand(i, gain, freq) {
  const e = snd().eq, b = e.kind === "para" && NO_GAIN.has(e.para[i][0]) ? 0 : Math.max(-12, Math.min(12, Math.round(gain * 10) / 10));
  if (e.kind === "para") { e.para[i][2] = b; if (freq) e.para[i][1] = Math.round(Math.max(20, Math.min(20000, freq))); } else e.g[i] = b;
  if (e.preset !== "*") e.preset = "*";
}

// ---------------------------------------------------------------- eventos

function run(el, ev) {
  const f = ACT[el.dataset.a];
  if (!f) { console.error("Falta la acción " + el.dataset.a); return; }
  f(el.dataset.v, data(el), el, ev);
  draw();
}
function events() {
  const stage = $("#stage");
  stage.addEventListener("click", ev => {
    const el = ev.target.closest("[data-a]"), tile = ev.target.closest("[data-tile][data-scope]"), row = ev.target.closest("[data-row][data-scope]");
    if ((ev.ctrlKey || ev.metaKey || ev.shiftKey) && tile?.dataset.scope) { select(tile, ev); draw(); return; }
    if (el && !(row && (ev.ctrlKey || ev.shiftKey) && !el.closest("button"))) { if (!el.disabled) run(el, ev); return; }
    if (row && ev.detail === 2 && !ev.target.closest("[data-grip]")) { activate(row); return; }
    if (row && row.dataset.ctx === "song") { select(row, ev); row.focus({ preventScroll: true }); draw(); }
    else if (S.sel.ids.size && ev.target.closest("#main") && !ev.target.closest("button")) { clearSelection(); draw(); }
  });
  stage.addEventListener("contextmenu", ev => {
    ev.preventDefault();
    if (S.shell) { if (ev.target.closest(".run,.tray")) { S.shell = S.closed ? S.shell : "bandeja"; draw(); } return; }
    const el = ev.target.closest("[data-ctx]");
    if (!el) return;
    const keyboard = menuKey || !ev.clientX && !ev.clientY;
    menuKey = false;
    rowMenu(el, keyboard ? (el.matches("[data-row]") ? el.querySelector("b") || el : el) : null, keyboard ? null : { x: ev.clientX, y: ev.clientY });
    const back = el.matches("[data-row],button") ? el : el.contains(document.activeElement) ? document.activeElement : el.querySelector(".name,button");
    if (S.fly[0] && back) S.flyFrom = { part: el.closest("[data-part]").id, ...focusKey(back) };   // el foco vuelve aquí al cerrar el menú o lo que abra
    draw();
  });
  stage.addEventListener("input", ev => {
    const e = ev.target, k = e.dataset.r;
    if (e.id === "q") { S.search.q = e.value; S.ui.find = true; draw(); } else if (e.id === "setq") { S.setq = e.value; draw(); } else if (["addq", "linkq", "lyrq", "autoeq", "url", "addr"].includes(e.id)) { S.form[e.id] = e.value; draw(); }
    else if (e.id === "lyrtext") { S.form.lyrtext = e.value; $("#lyrcount").textContent = count("lines", e.value.split("\n").filter(x => x.trim()).length); }
    else if (k === "seek") { dragging = e; S.pos = +e.value; tick(); } else if (k === "vol") { const p = snd(e.dataset.v); p.vol = +e.value; p.muted = false; draw(); } else if (k === "winvol") { S.winvol = +e.value; draw(); } else if (k === "bal") { const v = +e.value; snd(e.dataset.v).bal = Math.abs(v) < 3 ? 0 : v; draw(); } else if (k === "pre") { snd().eq.pre = +e.value; draw(); }
    else if (k === "plname") { playlist(e.dataset.v).t = e.value || "–"; paint("#pane", sidebar()); } else if (k === "pldesc") playlist(e.dataset.v).desc = [e.value, e.value];
    else if (e.id) S.form[e.id] = e.value;
  });
  stage.addEventListener("change", ev => {
    const e = ev.target;
    dragging = null;
    if (e.dataset.r === "band") { const v = parseFloat(e.value.replace(",", ".").replace("−", "-")), k = +e.dataset.k, [min, max] = [0, [20, 20000], [-12, 12], [.1, 10]][k]; if (!isNaN(v)) { snd().eq.para[+e.dataset.i][k] = Math.max(min, Math.min(max, v)); snd().eq.preset = "*"; } painted["#main"] = ""; draw(); }
  });
  stage.addEventListener("pointerdown", ev => {
    if (sizeStart(ev)) return;
    dragStart(ev);
    const song = ev.target.closest("[data-row][data-ctx=song]");
    if (song && !ev.button && ev.pointerType === "mouse" && !ev.target.closest("button,[data-grip]")) carry = { row: song, x: ev.clientX, y: ev.clientY };
    const pt = ev.target.closest(".pt");
    if (pt) { point = { i: +pt.dataset.eq, box: $("#eqg").getBoundingClientRect() }; pt.focus(); ev.preventDefault(); }
  });
  addEventListener("pointermove", ev => { if (sizing) { sizeMove(ev); return; } dragMove(ev); carryMove(ev); if (point) { const { i, box } = point; moveBand(i, (.5 - (ev.clientY - box.top) / box.height) * 30, snd().eq.kind === "para" ? eqF((ev.clientX - box.left) / box.width * 100) : 0); draw(); } });
  addEventListener("pointerup", ev => { if (sizing) { sizing = null; painted["#main"] = null; draw(); return; } dragMove(ev); carryMove(ev); dragEnd(); carryEnd(); point = null; });
  addEventListener("pointercancel", () => { dragEnd(true); carryCancel(); point = null; });
  addEventListener("mouseup", ev => { if (ev.button === 3) { ev.preventDefault(); back(); draw(); } if (ev.button === 4) { ACT.forward(); draw(); } });
  stage.addEventListener("wheel", ev => { if (ev.target.closest("#lyrics") && !S.lyrfree) { S.lyrfree = true; draw(); } }, { passive: true });
  stage.addEventListener("focusin", ev => { const box = ev.target.closest("[data-rove]"); if (box) { const items = roveItems(box), item = items.find(e => e === ev.target || e.contains(ev.target)); if (item) setActive(items, item); } });
  stage.addEventListener("scroll", ev => { if (ev.target.matches?.("[data-more]")) showMore(ev.target); }, true);
  findEvents(stage);
  dropEvents(stage);
  tooltips(stage);
}
const activate = row => { if (row.dataset.ctx === "queue") { ACT.qplay(row.dataset.n); draw(); } else if (LISTS[row.dataset.scope]) { const { songs, from } = LISTS[row.dataset.scope]; playSongs(songs, +row.dataset.n, from); draw(); } };

/** El buscador se despliega al llegar a él y se cierra al salir. Con un menú de la barra abierto, pasar por otro lo abre. */
function findEvents(stage) {
  const open = v => { S.ui.find = v; draw(); };
  stage.addEventListener("focusin", ev => { if (quiet) return; if (ev.target.id === "q" && !S.ui.find) open(true); else if (S.ui.find && !ev.target.closest(".dsearch")) open(false); });
  document.addEventListener("pointerdown", ev => { if (S.ui.find && !ev.target.closest(".dsearch")) { if (document.activeElement?.id === "q") document.activeElement.blur(); open(false); } }, true);
  addEventListener("pointermove", ev => { if (sizing || !S.fly.length || !MENUS.some(m => S.fly[0].k === "menu-" + m)) return; const b = document.elementsFromPoint(ev.clientX, ev.clientY).find(x => x.matches?.(".mb")); if (b && b.dataset.v !== S.fly[0].k) run(b); });
}

/** Soltar archivos del Explorador en la ventana, y canciones de una lista en una playlist de la izquierda. */
function dropEvents(stage) {
  const files = ev => [...(ev.dataTransfer?.types || [])].includes("Files");
  stage.addEventListener("dragover", ev => { if (!files(ev)) return; ev.preventDefault(); if (!S.dropping) { S.dropping = true; draw(); } document.querySelectorAll(".dz").forEach(z => z.classList.toggle("target", z === ev.target.closest(".dz"))); });
  stage.addEventListener("dragleave", ev => { if (S.dropping && !stage.contains(ev.relatedTarget)) { S.dropping = false; draw(); } });
  stage.addEventListener("drop", ev => { if (!files(ev)) return; ev.preventDefault(); drop(ev.target.closest(".dz")?.dataset.drop || "play", [...ev.dataTransfer.files].map(x => x.name)); });
  stage.addEventListener("click", ev => { const z = ev.target.closest(".dz"); if (z) drop(z.dataset.drop, [EXPLORER[0][0]]); });
}
function drop(where, names) {
  S.dropping = false;
  if (where === "folder") ACT.connect("pc"); else if (where === "queue") done("queued_file", names[0] || ""); else outside(names.length ? names : [EXPLORER[0][0]]);
  draw();
}

function tooltips(stage) {
  let timer = 0;
  const hide = () => { clearTimeout(timer); $("#tip").hidden = true; };
  stage.addEventListener("pointerover", ev => {
    const el = ev.target.closest("[data-tip],.ib[aria-label],.caption button,.chip");
    hide();
    if (!el || ev.pointerType === "touch") return;
    timer = setTimeout(() => {
      if (!el.isConnected || S.shell) return;
      const tip = $("#tip"), box = $("#win").getBoundingClientRect(), z = scale(), r = el.getBoundingClientRect();
      tip.textContent = el.dataset.tip || el.getAttribute("aria-label");
      tip.hidden = false;
      const x = (r.left + r.width / 2 - box.left) / z - tip.offsetWidth / 2, y = (r.top - box.top) / z - tip.offsetHeight - 6;
      tip.style.left = Math.max(6, Math.min(x, $("#win").offsetWidth - tip.offsetWidth - 6)) + "px";
      tip.style.top = (y < 4 ? (r.bottom - box.top) / z + 6 : y) + "px";
    }, 550);
  });
  stage.addEventListener("pointerdown", hide);
  stage.addEventListener("pointerleave", hide);
}

let menuKey = false;   // el menú se pidió con Mayús + F10 o con la tecla de menú
function keys(ev) {
  menuKey = ev.key === "ContextMenu" || ev.key === "F10" && ev.shiftKey;
  const e = document.activeElement, typing = e?.matches("input[type=text],input[type=password],textarea"), stage = $("#stage"), inside = e === document.body || stage.contains(e), k = ev.key, ctrl = ev.ctrlKey || ev.metaKey;
  if (!inside) return;
  const doIt = f => { ev.preventDefault(); f(); draw(); };
  if (k === "Escape") return doIt(() => { if (drag) dragEnd(true); else if (carry?.on) carryCancel(); else if (S.ui.find) { openFind(); S.ui.find = false; } else if (e.id === "q" && !S.fly.length && !S.dialog) e.blur(); else if (S.dropping) S.dropping = false; else if (S.fly.length) { S.fly.length > 1 ? closeSubmenu() : ACT.closefly(); } else if (S.dialog) S.dialog = null; else if (S.shell) S.shell = null; else if (floating()) S.ui.panel = false; else if (S.sel.ids.size) clearSelection(); else if (S.player) back(); });
  if (S.shell) return;
  const modal = S.dialog || S.fly.length;
  if (k === "Tab" && modal) { const box = S.fly.length ? $(`[data-fly="${S.fly.length - 1}"]`) : $(".dlg"), list = [...box.querySelectorAll("button,input,textarea,summary")].filter(x => !x.disabled && x.tabIndex >= 0 && x.offsetParent); const n = list.indexOf(e); if (ev.shiftKey ? n <= 0 : n === list.length - 1) { ev.preventDefault(); list.at(ev.shiftKey ? -1 : 0)?.focus(); } return; }
  if (e?.matches(".pt") && k.startsWith("Arrow")) return doIt(() => { const i = +e.dataset.eq, q = snd().eq, b = eqBands(q)[i], up = { ArrowUp: .5, ArrowDown: -.5 }[k] || 0; if (up || q.kind === "para") moveBand(i, b[2] + up, up ? 0 : b[1] * (k === "ArrowRight" ? 1.06 : 1 / 1.06)); });
  // Con un menú de la barra de título abierto, las flechas pasan al de al lado.
  const menu = S.fly.length === 1 ? MENUS.findIndex(m => S.fly[0].k === "menu-" + m) : -1;
  if (menu >= 0 && (k === "ArrowLeft" || k === "ArrowRight" && !e.matches('[data-a="submenu"]'))) return doIt(() => run($(`#title [data-v="menu-${MENUS[(menu + (k === "ArrowRight" ? 1 : MENUS.length - 1)) % MENUS.length]}"]`) || e));
  if (ctrl && !modal && !S.setup) {
    const map = { f: () => openFind(true), ArrowRight: () => next(), ArrowLeft: () => previous(), ArrowUp: () => bumpVolume(5), ArrowDown: () => bumpVolume(-5), m: () => ACT.mute(), s: () => toggleShuffle(), p: () => MENU_DO.full(), j: () => { if (S.player) ACT.panel("cola"); else ACT.dock(); }, b: () => MENU_DO.slim(), n: () => ACT.dialog("playlist-nueva", {}), o: () => ACT.openfile(), ",": () => go("tu"), 1: () => go("inicio"), 2: () => go("albumes"), 3: () => go("artistas"), 4: () => go("canciones"), a: () => selectAll(e) };
    const f = map[k.length === 1 ? k.toLowerCase() : k];
    if (f && !(typing && ["a", "ArrowLeft", "ArrowRight", "ArrowUp", "ArrowDown"].includes(k))) return doIt(f);
  }
  if (k === "F10" && !ev.shiftKey && !modal && !S.setup) return doIt(() => run($("#title .mb, #title [data-v='menu-todo']")));
  if (!modal && findKeys(ev, e, doIt)) return;
  if (ev.altKey && (k === "ArrowLeft" || k === "ArrowRight")) return doIt(() => k === "ArrowLeft" ? back() : ACT.forward());
  // En un diálogo, Entrar en un campo es lo mismo que su botón principal. En un buscador, no.
  if (k === "Enter" && S.dialog && !S.fly.length && e.matches("input:not([role=searchbox])")) { const ok = $(".dlg footer .btn[data-ok]:not(:disabled)"); if (ok) doIt(() => run(ok)); return; }
  if (typing) return;
  const tile = e?.closest?.("[data-tile]"), grid = tile?.closest('[data-rove="grid"]');
  if (grid && ["ArrowUp", "ArrowDown", "ArrowLeft", "ArrowRight", "Home", "End"].includes(k) && !ev.altKey && !ctrl) {
    const to = nextTile(roveItems(grid), tile, k);
    ev.preventDefault();
    if (!to) return;
    to.querySelector(".name").focus();
    to.scrollIntoView({ block: "nearest" });
    if (ev.shiftKey && to.dataset.scope) { if (S.sel.anchor === null) select(tile, {}); select(to, { shiftKey: true }); draw(); }
    return;
  }
  if (ctrl && k === " ") { const it = e?.closest?.("[data-tile][data-scope]:not([data-scope=''])") || e?.closest?.("[data-row][data-ctx=song]"); if (it) doIt(() => select(it, { ctrlKey: true })); return; }
  const row = e?.closest?.("[data-row]");
  if (ev.altKey && row && (k === "ArrowUp" || k === "ArrowDown")) { const box = row.closest("[data-reorder]"); if (box) { const n = +row.dataset.key, to = n + (k === "ArrowUp" ? -1 : 1); doIt(() => REORDER[box.dataset.reorder](n, to)); document.querySelector(`#stage [data-scope="${CSS.escape(row.dataset.scope)}"][data-key="${to}"]`)?.focus(); } return; }
  if (e === row && row) {
    if (k === "Enter") return doIt(() => activate(row));
    if (k === "Delete") { const x = row.querySelector('[data-a="qremove"],[data-a="plremove"]'); if (x) return doIt(() => run(x)); const pl = row.dataset.scope.startsWith("pl:") && playlist(row.dataset.scope.slice(3)); if (pl && !pl.readOnly && pl.id !== "liked") return doIt(() => ACT.plremove(row.dataset.n, { id: pl.id })); }
  }
  const box = e?.closest?.("[data-rove]");
  if (box && ["ArrowUp", "ArrowDown", "ArrowLeft", "ArrowRight", "Home", "End"].includes(k)) {
    const items = roveItems(box), n = items.findIndex(x => x === e || x.contains(e)), step = { ArrowDown: 1, ArrowUp: -1, ArrowRight: 1, ArrowLeft: -1 }[k];
    if (box.closest(".menu") && k === "ArrowRight" && e.dataset.a === "submenu") return doIt(() => run(e));
    if (box.closest(".menu") && k === "ArrowLeft" && S.fly.length > 1) return doIt(closeSubmenu);
    if (box.dataset.rove === "y" && (k === "ArrowLeft" || k === "ArrowRight")) return;
    ev.preventDefault();
    const to = items[k === "Home" ? 0 : k === "End" ? items.length - 1 : Math.max(0, Math.min(items.length - 1, n + step))];
    to?.focus();
    if (ev.shiftKey && to?.matches("[data-row][data-ctx=song]")) { if (S.sel.anchor === null) select(row, {}); select(to, { shiftKey: true }); draw(); }
    else if (to?.matches('[role="tab"],[role="radio"]') && !box.closest(".radios,.menu,.browser")) { run(to); }
    return;
  }
  // En el encabezado de una columna, Mayús y las flechas cambian su ancho.
  const col = e?.dataset?.colkey;
  if (col && ev.shiftKey && (k === "ArrowLeft" || k === "ArrowRight") && COLS[col] && e.closest('.dth[data-ctx="cols"]')) return doIt(() => { S.ui.widths[col] = Math.max(44, Math.min(360, e.closest(".dc").offsetWidth + (k === "ArrowRight" ? 12 : -12))); });
  // Una letra lleva a la primera fila que empieza con ella, como en el Explorador.
  if (/^[\p{L}\p{N}]$/u.test(k) && !ev.altKey && !ctrl && !modal && e?.closest?.("#main [data-row],#main [data-tile],#main .alist")) {
    const list = [...e.closest("[data-rove]").querySelectorAll("[data-letter]")], at = list.indexOf(e.closest("[data-letter]")), want = initial(k), to = [...list.slice(at + 1), ...list.slice(0, at + 1)].find(x => x.dataset.letter === want);
    if (to) { ev.preventDefault(); (to.matches("[data-tile]") ? to.querySelector(".name") : to).focus(); to.scrollIntoView({ block: "center" }); }
    return;
  }
  if (k === " " && !(e?.matches("button,summary,input") && e.matches(":focus-visible"))) return doIt(() => ACT.pp());
}
/** El buscador de la barra de título: abrirlo, y sus teclas. */
const openFind = (select = false) => { quiet = true; $("#q").focus(); quiet = false; S.ui.find = true; draw(); if (select) $("#q").select(); };
function findKeys(ev, e, doIt) {
  const k = ev.key, items = [...document.querySelectorAll(".finder button:not(.fchip)")].filter(b => b.closest("[data-rove]"));
  const focus = to => { ev.preventDefault(); to.focus(); return true; };
  if (e.id === "q") {
    if (k === "Enter") { doIt(() => ACT.findall()); return true; }
    return k === "ArrowDown" && items.length > 0 && focus(items[0]);
  }
  return k === "ArrowUp" && e === items[0] && focus($("#q"));
}

/** Ajustar columnas arrastrando el borde del encabezado: lo que gana una lo pierde la de al lado. */
let sizing = null;
function sizeStart(ev) {
  const grip = ev.target.closest(".colsize");
  if (!grip || S.fly.length || S.dialog) return false;
  const table = grip.closest(".dt"), grips = [...table.querySelectorAll(".dth .colsize")], names = grips.map(x => x.dataset.col), n = names.indexOf(grip.dataset.col), width = i => grips[i].parentElement.offsetWidth;
  ev.preventDefault();
  sizing = { table, x: ev.clientX, z: scale(), right: names[n], left: names[n - 1], w: width(n), l: n ? width(n - 1) : 0, at: n };
  return true;
}
function sizeMove(ev) {
  const { left, right, w, l, x, z, table, at: n } = sizing, d = Math.max(left ? 44 - l : -160, Math.min(w - 44, (ev.clientX - x) / z));
  S.ui.widths[right] = Math.round(w - d); if (left) S.ui.widths[left] = Math.round(l + d);
  const grid = table.style.getPropertyValue("--c").trim().match(/minmax\([^)]*\)|\S+/g);
  grid[2 + n] = S.ui.widths[right] + "px"; if (left) grid[1 + n] = S.ui.widths[left] + "px";
  table.style.setProperty("--c", grid.join(" "));
}

const saysFixed = (id = S.out) => done(sendsDop(id) ? "vol_dop" : "vol_knob", outName(output(id)));
function bumpVolume(by) { const p = snd(); if (volumeFixed()) { saysFixed(); return; } p.vol = Math.max(0, Math.min(100, p.vol + by)); p.muted = false; notify(t("volume") + ": " + p.vol + " %"); }

/** El reloj de la maqueta: avanza la canción y la descarga en curso. */
function clock() {
  const c = cur();
  if (c && S.playing && S.demo !== "loading" && !dragging) { S.pos++; if (S.pos >= c.d) { next(true); draw(); } else tick(); }
}
