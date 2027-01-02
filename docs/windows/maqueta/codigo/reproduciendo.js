// Reproduciendo: portada, letra, cola y ruta de señal. Parte de windows/Nimbeat.Lab/Ui/PlayingPage.cs.

function originOf() {
  const f = S.from, c = cur();
  if (S.outside) return [t("from_file"), null];
  if (f.k === "album" || f.k === "catalog") return [album(f.id).t, act("go", f.k === "album" ? "album" : "tidal-album", `data-id="${f.id}"`)];
  if (f.k === "playlist") return [plName(playlist(f.id) || playlist("liked")), act("go", f.id === "liked" ? "me-gusta" : "playlist", `data-id="${f.id}"`)];
  if (f.k === "artist") return [f.name, act("go", "artista", `data-id="${esc(f.name)}"`)];
  if (f.k === "folder" && f.src) return [f.name, act("folder", f.src, `data-path="${esc(JSON.stringify(f.path))}"`)];
  if (f.k === "streaming") return [t("stream_tidal"), act("go", "streaming", `data-id="canciones"`)];
  if (f.k === "search") return [t("tab_search"), act("go", "buscar", `data-q="${esc(f.name || "")}"`)];
  return [{ library: t("your_library"), history: t("history"), folder: f.name, mix: f.name }[f.k] || c.a.t, act("go", { library: "canciones", history: "historial", folder: "carpetas" }[f.k] || "catalogo")];
}

/** Mientras llega la canción: cuánto falta y de dónde viene. */
const buffering = () => { const a = cur().a, from = src(nowCopy().id).name; return `<div class="strip" role="status"><div class="load"><i style="width:38%"></i></div><p><b>${t("buffering", from)}</b><span class="num">38 %</span></p><p class="num"><span>${fullQuality(a)}</span></p></div>`; };

/** Reproduciendo ocupa la ventana: la portada a la izquierda y, a la derecha, Resumen, Cola, Letra o Ruta. */
function playerView(v, stage) {
  const c = cur(), [origin, goTo] = originOf(), key = c.a.id + ":" + c.i, on = S.liked.has(key);
  const tab = (k, label, a) => `<button class="pill" ${act(a, k)} aria-pressed="${v === k}"><span>${t(label)}</span></button>`;
  return `<div class="dplay"><div class="dpl"><div class="dpc"><span class="cv" id="pcv" data-ctx="now">${art(c.a.id)}</span></div><div class="ptitle" data-ctx="now"><div class="tx"><h1>${esc(c.t)}</h1><p>${songLinks(c)}<span class="num">${c.a.y}</span></p></div>${ib(on ? "heartf" : "heart", t(on ? "unlike" : "like"), "like", key, { kind: "plain like", size: 20, on })}${ib("more", t("song_options"), "ctxnow", undefined, { kind: "plain", size: 18 })}</div></div>
<div class="dpr"><div class="dpt"><div class="pills">${tab("reproduciendo", "ui_sum", "player")}${tab("cola", "queue", "panel")}${tab("letras", "lyrics", "panel")}${tab("ruta", "path", "panel")}</div><button class="pfrom1" ${goTo || "disabled"}><span>${t("playing_from")}</span><b class="cut">${esc(origin)}</b></button></div><div class="ppanel p-${v}" tabindex="-1">${stage}</div></div></div>`;
}
/** Resumen: los seis pasos en una línea cada uno, y lo que viene. */
function summary(c) {
  const p = signalPath(), coming = S.queue.slice(0, 5);
  if (S.demo === "loading") return `<div class="scroll sumw">${buffering()}</div>`;
  return `<div class="scroll sumw" data-scroll="sum" data-more>${S.demo === "error" ? banner("glass", "info", t("np_other_copy"), t("np_other_copy_body", src(playsFrom(c.a)).name), "") : ""}${S.outside ? banner("glass", "folder", t("outside_title"), `<span class="mono">${esc(S.outside)}</span>`, btn(t("outside_add"), "dialog", "conectar-carpeta", { kind: "sec small" })) : ""}
<button class="rcard" ${act("panel", "ruta")} aria-label="${esc(t("signal_path") + ": " + p.title + ", " + p.summary)}"><span class="rtop"><b>${levelDot(p.level)}${p.title}</b><span>${p.level === "remote" ? t("device_decides") : p.summary}</span></span>${p.steps.map((s, i) => `<span class="rstep ${["", "warn", "bad"][s.c]}"><i></i><span class="rk">${s.name || t("step_" + s.k)}</span><span class="rv cut">${esc(s.v)}</span></span>`).join("")}</button>
<div class="sect"><h2>${t("ui_coming")}</h2>${S.queue.length ? link(t("ui_see_queue"), "panel", "cola") : ""}</div>${coming.length ? `<div class="stack">${coming.map((q, n) => { const { a, t: title, d } = songOf(q); return `<button class="dir" ${act("qplay", n, `data-ctx="queue" data-n="${n}"`)}>${cv(a.id, 32, 4)}<span class="tx"><b>${esc(title)}</b><span>${esc(a.a)}</span></span><span class="num">${mmss(d)}</span></button>`; }).join("")}</div>` : `<p class="hint">${t("queue_none")}</p>`}</div>${moreLine()}`;
}
PLAYER.reproduciendo = { html: () => playerView("reproduciendo", summary(cur())) };
PLAYER.cola = { html: () => playerView("cola", queuePanel()) };
PLAYER.letras = { html: () => playerView("letras", lyricsPanel()) };
PLAYER.ruta = { html: () => playerView("ruta", pathPanel()) };

/** Nada sonando: por dónde empezar a la izquierda y, a la derecha, lo que se escuchó hace poco. */
PLAYER["nada-sonando"] = { empty: true, html: () => {
  if (!S.sources.length || S.demo === "empty") return `<div class="pnothing alone">${emptyLibrary()}</div>`;
  const start = (icon, title, sub, a, v) => `<button class="start" ${act(a, v)}><span class="ico">${ic(icon, 18)}</span><span class="tx"><b>${title}</b><span>${sub}</span></span></button>`;
  const recent = noHistory() ? [] : byPlayed().slice(0, 7);
  return `<div class="pnothing"><section>${mark(56, "breathe")}<h1>${t("what_shall")}</h1><p class="lead">${t("np_resume_note")}</p><div class="starts">${start("shuffle", t("st_shuffle"), count("songs", total()), "shuffleeverything")}${start("clock", t("st_last"), esc(byPlayed()[0].t), "playalbum", byPlayed()[0].id)}${start("lib", t("st_random"), t("st_random_note", num(ALBUMS.length)), "randomalbum")}${start("plus", t("recently_added"), t("st_recent_note"), "playrecent")}${start("heart", t("liked"), count("songs", S.playlists[0].n), "playlist", "liked")}${start("folder", t("st_open"), t("st_open_note"), "openfile")}</div></section>
<section class="again"><div class="sect"><h2>${t("keep_listening")}</h2>${link(t("history"), "go", "historial", { icon: "chev" })}</div>${recent.length ? `<div class="stack">${recent.map(a => `<button class="dir" ${act("playalbum", a.id)} data-ctx="album" data-id="${a.id}" aria-label="${esc(t("play_x", a.t))}">${cv(a.id, 40, 4)}<span class="tx"><b>${esc(a.t)}</b><span>${esc(a.a)}</span></span><span class="num">${ago(a.played)}</span>${ic("play", 14)}</button>`).join("")}</div>` : `<p class="hint">${t("history_empty_body")}</p>`}</section></div>`;
} };

// ---------------------------------------------------------------- cola

function queuePanel() {
  const c = cur(), mine = S.queue.filter(q => q[2]).length;
  const line = (q, n) => { const { a, i, t: title, d } = songOf(q), skip = !queueCopy(a, i); return `<div class="qrow${skip ? " off" : ""}" data-row data-ctx="queue" data-scope="queue" data-key="${n}" data-n="${n}"><span class="grip" data-grip>${ic("drag", 16)}</span>${cv(a.id, 30, 3)}<button class="open norove" ${act("qplay", n)} aria-label="${esc(t("play_x", title))}"><b>${esc(title)}</b><span>${skip ? t("queue_no_copy") : esc(a.a)}</span></button><span class="num">${mmss(d)}</span>${ib("x", t("remove_x", title), "qremove", n, { kind: "plain small", size: 15 })}</div>`; };
  const secs = c.d - S.pos + S.queue.reduce((n, q) => n + songOf(q).d, 0);
  const titleRow = `<div class="qtitle"><span class="num">${count("songs", S.queue.length)} · ${t("minutes", Math.round(secs / 60))}</span>${ib("more", t("queue_menu"), "fly", "menu-cola", { kind: "plain small", size: 16, more: `aria-haspopup="menu"` })}</div><div class="qtools"><button class="pick" ${act("dialog", "calidad-cola")} aria-haspopup="dialog"><span>${t("cr_queue_x", lower(t("cr_" + (S.queueMode?.mode || "settings"))))}</span>${ic("down", 14)}</button>${S.queue.length ? btn(t("queue_clear"), "qclear", undefined, { kind: "text small" }) : ""}</div>`;
  return `<div class="queue">${titleRow}<div class="scroll" data-scroll="queue"><h3 class="glab">${t("queue_now")}</h3><div class="qrow now" data-ctx="now"><span class="grip">${ic("wave", 16)}</span>${cv(c.a.id, 30, 3)}<span class="open"><b>${esc(c.t)}</b><span>${esc(c.a.a)}</span></span><span class="num">${mmss(c.d)}</span><i class="gap"></i></div>
<div data-rove="y" data-reorder="queue"><h3 class="glab">${t("queue_yours")}</h3>${mine ? S.queue.slice(0, mine).map(line).join("") : `<p class="hint">${t("queue_yours_none")}</p>`}<h3 class="glab" data-divider>${t("queue_from", esc(originOf()[0]))}</h3>${S.queue.length > mine ? S.queue.slice(mine).map((q, k) => line(q, k + mine)).join("") : `<p class="hint">${t("queue_none")}</p>`}</div></div></div>`;
}

// ---------------------------------------------------------------- ruta de señal

const pathBanner = (p, small = false, action = "") => banner({ ok: "ok", warn: "warn", bad: "bad", remote: "neutral" }[p.level], p.level === "ok" ? "check" : p.level === "remote" ? "network" : "info", p.title, small ? p.what.join(" · ") || p.summary : p.note, action);
function bitPerfectButton(p) {
  const list = bitPerfectChanges();
  const q = snd("q11"), low = q.volmode !== "dac" && cur().a.badge !== "DSD" && (q.vol < 100 || q.muted);
  return p.level === "ok" ? "" : `<div class="bp">${list.length ? `${btn(t("bp_title"), "bitperfect", undefined, { icon: "check" })}<p>${t("bp_this", list.join(", "))}</p>` : ""}${low ? `<p>${t("bp_volume")}</p>` : ""}</div>`;
}
function pathPanel() {
  const p = signalPath();
  return `<div class="scroll path" data-scroll="path" data-more><h2 class="vh">${t("signal_path")}</h2>${pathBanner(p)}<ol class="steps">${p.steps.map((s, i) => `<li class="${["", "warn", "bad"][s.c]}"><i>${s.c ? "!" : i + 1}</i><div><b>${s.name || t("step_" + s.k)}${s.c ? ` <em>${t(s.c === 2 ? "step_lossy" : "step_changes")}</em>` : ""}</b><p>${esc(s.v)}</p><p class="mut${s.k === "source" && !S.outside && src(nowCopy().id).kind !== "tidal" ? " mono" : ""}">${esc(s.d)}</p></div></li>`).join("")}</ol>
${bitPerfectButton(p)}<details><summary>${t("path_meaning")}</summary>${[["ok", "level_requested", "mean_requested"], ["ok", "level_verified", "mean_verified"], ["warn", "level_processed", "mean_processed"], ["warn", "level_dsd_pcm", "mean_dsd_pcm"], ["warn", "level_mixed", "mean_mixed"], ["bad", "level_altered", "mean_altered"], ["remote", "level_remote", "mean_remote"]].map(([k, name, body]) => `<p>${levelDot(k)}<span><b>${t(name)}.</b> ${t(body)}</span></p>`).join("")}</details></div>${moreLine()}`;
}
