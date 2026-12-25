// El marco de la ventana: barra de título, navegación, minirreproductor, cola lateral, avisos y el dibujo de todo.

const $ = s => document.querySelector(s);
const PAGES = {};   // cada pantalla: { tab, html(entrada) }. El nombre es el que va en el # de la dirección.
const PLAYER = {};  // las vistas de Reproduciendo
const FLY = {};     // menús y paneles que flotan junto a un botón
const DIALOG = {};  // diálogos en el centro de la ventana
const ACT = {};     // lo que hace cada `data-a`

const LIB_TABS = ["albumes", "artistas", "canciones", "playlists", "carpetas", "catalogo"];
const TABS = [["inicio", "home", "tab_home"], ["biblioteca", "lib", "tab_library"], ["buscar", "search", "tab_search"], ["tu", "user", "tab_you"]];
const here = () => S.hist[S.at];
const tabOf = e => PAGES[e.p].tab;

// ---------------------------------------------------------------- navegación

const closeLayers = () => Object.assign(S, { player: null, dialog: null, fly: [], shell: null });
const plainEntry = ({ over, ...e }) => e;
/** Cada lugar visitado guarda en `over` el panel de Reproduciendo que tenía encima, para volver ahí (D-134). */
function go(p, params = {}) {
  const over = S.player;
  closeLayers();
  if (p === "biblioteca") p = S.last.libtab || "albumes";
  const e = { p, ...params };
  if (LIB_TABS.includes(p)) S.last.libtab = p;
  if (!over && JSON.stringify(plainEntry(here())) === JSON.stringify(e)) return;
  if (over) here().over = over; else delete here().over;
  S.hist = [...S.hist.slice(0, S.at + 1), e];
  S.at++;
  Object.keys(scrolls).filter(k => +k.split(":")[1] >= S.at).forEach(k => delete scrolls[k]);
  S.last[tabOf(e)] = e;
  clearSelection();
}
function back() {
  if (S.fly.length) { S.fly = []; return; }
  if (S.dialog) { S.dialog = null; return; }
  if (S.player) { S.player = PLAYER[S.player].parent || null; return; }
  moveTo(S.at - 1);
}
function moveTo(at) {
  if (!S.hist[at]) return;
  const over = S.player;
  closeLayers();
  if (over) here().over = over;
  S.at = at;
  S.player = here().over || null;
  S.last[tabOf(here())] = here();
  clearSelection();
}
/** Saca del historial lo que ya no existe (una playlist borrada, una fuente quitada), para que Volver no pase por ahí. */
function dropFromHistory(gone) {
  const now = here();
  S.hist = S.hist.filter((e, i, all) => e === now || !gone(e)).filter((e, i, all) => !i || e === now || JSON.stringify(plainEntry(e)) !== JSON.stringify(plainEntry(all[i - 1])));
  S.at = S.hist.indexOf(now);
  for (const [k, e] of Object.entries(S.last)) if (e?.p && gone(e)) delete S.last[k];
  Object.keys(scrolls).filter(k => k.startsWith("main:")).forEach(k => delete scrolls[k]);
}
/** Tocar un destino lleva a donde quedó esa pestaña; tocarlo otra vez, a su comienzo. */
function selectTab(tab) {
  const same = tabOf(here()) === tab && !S.player;
  const last = S.last[tab];
  if (same || !last) go(tab); else { const { p, ...rest } = plainEntry(last); go(p, rest); }
}

/** El cuerpo de una pantalla, que se desplaza y recuerda dónde quedó. */
const page = (html, cls = "") => `<div class="scr" data-scroll="main:${S.at}" tabindex="-1"><div class="inner ${cls}">${html}</div></div>`;

// ---------------------------------------------------------------- piezas del marco

const titleBar = () => `<div class="drag">${S.player || S.setup ? "" : `${ib("back", t("back"), "back", undefined, { kind: "plain", size: 18, more: S.at > 0 ? "" : "disabled" })}${mark(20)}<span class="appname">Nimbeat</span>`}</div>
<div class="caption"><button ${act("minimize")} aria-label="${esc(t("win_min"))}"><svg viewBox="0 0 10 10" width="10" height="10" aria-hidden="true"><path d="M0 5h10" stroke="currentColor"/></svg></button><button ${act("maximize")} aria-label="${esc(t("win_max"))}"><svg viewBox="0 0 10 10" width="10" height="10" aria-hidden="true"><rect x=".5" y=".5" width="9" height="9" rx="1.2" fill="none" stroke="currentColor"/></svg></button><button class="closew" ${act("closewin")} aria-label="${esc(t("win_close"))}"><svg viewBox="0 0 10 10" width="10" height="10" aria-hidden="true"><path d="M0 0l10 10M10 0L0 10" stroke="currentColor"/></svg></button></div>`;

function statusLine() {
  if (!S.sources.length || S.demo === "empty") return ["none", t("src_none_yet")];
  if (S.demo === "loading") return ["scan", t("status_updating", "NAS", 62)];
  if (S.demo === "error") return ["warn", t("status_some_ok", S.sources.length - 2, S.sources.length)];
  return ["ok", S.sources.length === 1 ? t("status_one_ok") : t("status_all_ok", S.sources.length)];
}
const sidebar = () => {
  const tab = tabOf(here()), [k, text] = statusLine(), lists = S.demo === "empty" ? [] : S.playlists;
  return `<div class="dest" data-rove="y">${TABS.map(([id, icon, label]) => `<button class="nv" ${act("tab", id)} ${tab === id && !S.player ? `aria-current="page"` : ""}>${ic(icon, 20)}<span>${t(label)}</span></button>`).join("")}</div>
<div class="nvpl"><div class="nvh"><span>${t("playlists")}</span>${ib("plus", t("new_playlist"), "dialog", "playlist-nueva", { kind: "plain small", size: 15 })}</div>
<div class="nvlist" data-scroll="nvlist" data-rove="y">${lists.length ? lists.map(p => `<button class="nvp" ${act("go", p.id === "liked" ? "me-gusta" : "playlist", `data-id="${p.id}" data-ctx="playlist"`)} data-droppl="${p.id}" ${here().id === p.id && !S.player ? `aria-current="page"` : ""}>${plArt(p, "tiny")}<span class="cut">${esc(plName(p))}</span>${p.missing ? `<i class="lv warn" role="img" aria-label="${esc(t("pl_missing_short", p.missing.length))}"></i>` : ""}</button>`).join("") : `<p class="hint">${t("pl_none_short")}</p>`}</div></div>
<button class="nvs" ${act("go", "fuentes")} data-tip="${esc(text)}" aria-label="${esc(t("sources") + ": " + text)}"><i class="st ${k}"></i><span class="cut">${k === "none" ? t("src_none_short") : text}</span></button>`;
};

const chip = (cls = "") => { const p = signalPath(), o = output(); return `<button class="chip ${cls}" ${act("fly", "sonido")} aria-haspopup="dialog" aria-label="${esc(t("sound_chip", outName(o), p ? p.title : t("nothing_playing")))}">${ic(o.icon, 16)}<span class="cut">${esc(cls ? outName(o) : outShort(o))}</span>${levelDot(p ? p.level : "off")}</button>`; };
const seekBar = d => `<input type="range" class="range seek" data-r="seek" min="0" max="${d}" step="1" value="${Math.floor(S.pos)}" aria-label="${esc(t("position"))}">`;
const volumeBar = (id = S.out, cls = "") => { const p = snd(id), fixed = volumeFixed(id); return `<input type="range" class="range vol ${cls}" data-r="vol" data-v="${id}" min="0" max="100" value="${fixed ? 100 : p.muted ? 0 : p.vol}" ${fixed ? "disabled" : ""} aria-label="${esc(t("volume"))}">`; };
const muteButton = (id = S.out) => { const p = snd(id), fixed = volumeFixed(id), off = !fixed && p.muted; return ib(off || !fixed && !p.vol ? "mute" : "volume", t(off ? "unmute" : "mute"), "mute", id, { kind: "plain", size: 18, more: fixed ? "disabled" : "" }); };
const transport = (size, big) => `<div class="transport">${ib("shuffle", t(S.shuffle ? "shuffle_on" : "shuffle_off"), "shuffle", undefined, { kind: "plain extra", size, on: S.shuffle })}${ib("prev", t("previous"), "prev", undefined, { kind: "plain", size: size + 2 })}<button class="pp" ${act("pp")} aria-label="${esc(t(S.playing ? "pause" : "play"))}">${ic(S.playing ? "pause" : "play", big)}</button>${ib("next", t("next"), "next", undefined, { kind: "plain", size: size + 2 })}<button class="ib plain extra" ${act("repeat")} aria-pressed="${S.rep > 0}" aria-label="${esc(t(["repeat_off", "repeat_all", "repeat_one"][S.rep]))}">${ic("repeat", size)}${S.rep === 2 ? `<em>1</em>` : ""}</button></div>`;

function miniPlayer() {
  const c = cur(), p = snd();
  if (!c) return `<div class="mini idle"><button class="open" ${act("player", "nada-sonando")}><span class="cv likedart">${ic("note", 22)}</span><span class="tx"><b>${t("nothing_playing")}</b><span>${t("what_shall")}</span></span></button><div class="end">${chip()}${S.sources.length && S.demo !== "empty" ? `<button class="pp" ${act("shuffleeverything")} aria-label="${esc(t("st_shuffle"))}">${ic("shuffle", 18)}</button>` : ""}</div></div>`;
  const loading = S.demo === "loading";
  return `<div class="mini"><div class="nowp"><button class="open" ${act("player", "reproduciendo")} aria-label="${esc(t("open_playing", c.t, c.a.a))}" data-ctx="now">${cv(c.a.id, 52, 12)}<span class="tx"><b>${esc(c.t)}</b><span>${loading ? t("buffering", src(nowCopy().id).name) : esc(c.a.a)}</span></span></button>${likeButton(c.a.id, c.i)}</div>
<div class="mid">${transport(17, 18)}<div class="seekrow num"><span data-pos></span>${seekBar(c.d)}<span data-left></span></div></div>
<div class="end">${chip()}<span class="volw">${muteButton()}${volumeBar()}</span><button class="ib plain volb" ${act("fly", "volumen")} aria-haspopup="dialog" aria-label="${esc(t("volume"))}">${ic(!volumeFixed() && p.muted ? "mute" : "volume")}</button>${ib("queue", t(S.dock ? "queue_hide" : "queue_show"), "dock", undefined, { kind: "plain", on: S.dock })}</div><span class="miniprog" aria-hidden="true"><i></i></span></div>`;
}

// ---------------------------------------------------------------- dibujo

const painted = {};
/** Cambia el HTML de una parte solo si es distinto, y conserva el foco y el desplazamiento. */
function paint(id, html) {
  const el = $(id);
  if (painted[id] === html) return false;
  const focus = el.contains(document.activeElement) ? focusKey(document.activeElement) : null;
  el.querySelectorAll("[data-scroll]").forEach(s => scrolls[s.dataset.scroll] = s.scrollTop);
  el.innerHTML = painted[id] = html;
  el.querySelectorAll("[data-scroll]").forEach(s => { s.scrollTop = scrolls[s.dataset.scroll] || 0; });
  if (focus) (focus.id ? document.getElementById(focus.id) : el.querySelectorAll(focus.q)[focus.n] || el.querySelectorAll(focus.q)[0])?.focus({ preventScroll: true });
  if (focus?.id && focus.at != null) { const i = document.getElementById(focus.id); try { i?.setSelectionRange(focus.at, focus.at); } catch { } }
  return true;
}
const scrolls = {};
function focusKey(el) {
  if (el.id) return { id: el.id, at: el.type === "text" ? el.selectionStart : null };
  const row = el.closest("[data-key]");
  const q = (row && row !== el ? `[data-key="${row.dataset.key}"][data-scope="${row.dataset.scope}"] ` : "") + (el.dataset.a ? `[data-a="${el.dataset.a}"]` + (el.dataset.v !== undefined ? `[data-v="${CSS.escape(el.dataset.v)}"]` : ":not([data-v])")
    : el.dataset.r ? `[data-r="${el.dataset.r}"]` : el.dataset.key ? `[data-key="${el.dataset.key}"]` : el.tagName.toLowerCase());
  const root = el.closest("[data-part]");
  return { q, n: Math.max(0, [...root.querySelectorAll(q)].indexOf(el)) };
}

let shownPage = "", shownMesh = "", shownSources = "";
function draw() {
  const ids = S.sources.map(s => s.id);
  if (ids.join() !== shownSources) { shownSources = ids.join(); matchSources(ids); }
  const win = $("#win"), dark = isDark(), c = cur(), e = here();
  win.classList.toggle("dark", dark);
  win.classList.toggle("solid", !S.acrylic);
  win.classList.toggle("docked", S.dock && !!c);
  win.lang = S.lang === "en" ? "en" : "es";
  document.documentElement.lang = win.lang;
  const colors = c && S.set.cover && !S.setup ? c.a.colors : [RESTING[S.set.resting][1]];
  const m = meshes(colors[0], colors[1], dark);
  "abc".split("").forEach((k, i) => { win.style.setProperty("--p" + k, m.player[i]); });
  const base = dark ? "#140E12" : "#F7F4F3";
  const mesh = `radial-gradient(90% 45% at 15% 0%,${m.app[0]},transparent 70%),radial-gradient(70% 40% at 100% 20%,${m.app[1]},transparent 70%),radial-gradient(80% 50% at 50% 100%,${m.app[2]},transparent 70%),${base}`;
  if (mesh !== shownMesh) {
    shownMesh = mesh;
    const layer = document.createElement("div");
    layer.style.background = mesh;
    const holder = $("#mesh");
    holder.append(layer);
    setTimeout(() => { while (holder.firstChild !== layer && holder.contains(layer)) holder.firstChild.remove(); }, 320);
  }
  paint("#title", titleBar());
  paint("#pane", S.setup ? "" : sidebar());
  const key = JSON.stringify(plainEntry(e)) + S.at;
  const changed = paint("#main", S.setup ? "" : PAGES[e.p].html(e));
  if (key !== shownPage && changed && document.activeElement === document.body) $("#main .scr")?.focus({ preventScroll: true });   // el teclado sigue en la pantalla nueva
  if (key !== shownPage && changed) { $("#main").classList.remove("enter"); void $("#main").offsetWidth; $("#main").classList.add("enter"); }
  if (key !== shownPage) $("#main .yi[aria-current]")?.scrollIntoView({ block: "nearest" });   // el ajuste abierto se ve en la lista
  shownPage = key;
  paint("#dock", S.dock && c && !S.setup ? queuePanel(true) : "");
  paint("#mini", S.setup ? "" : miniPlayer());
  const player = S.player && !S.setup ? S.player : "";
  if (player && c && PLAYER[player].empty) S.player = "reproduciendo";
  if (player && !c && !PLAYER[player].empty) S.player = "nada-sonando";
  $("#player").classList.toggle("open", !!player);
  paint("#player", player ? PLAYER[S.player].html() : "");
  paint("#setup", S.setup ? setupView() : "");
  $("#win").classList.toggle("lyrlarge", S.set.lyrsize === "large");
  [["#pane", !!player], ["#main", !!player], ["#dock", !!player], ["#mini", !!player]].forEach(([id, off]) => { $(id).inert = off || !!S.dialog; });
  $("#player").inert = $("#setup").inert = !!S.dialog;
  drawDialog();
  drawFlies();
  paint("#snack", S.snack ? `<div class="snack" role="status"><span>${S.snack.m}</span>${S.snack.undo ? `<button ${act("undo")}>${t("undo")}</button>` : ""}</div>` : "");
  paint("#drop", S.dropping ? dropView() : "");
  paint("#shell", S.shell ? shellView() : "");
  win.hidden = !!S.shell;
  $("#shell").hidden = !S.shell;
  fitPanels();
  rove();
  tick();
  afterDraw();
}

/** Escribe el tiempo y el avance sin volver a dibujar nada. */
function tick() {
  const c = cur();
  if (!c) return;
  const pct = Math.min(100, S.pos / c.d * 100);
  $("#win").style.setProperty("--pos", pct + "%");
  document.querySelectorAll("[data-pos]").forEach(e => { e.textContent = mmss(S.pos); });
  document.querySelectorAll("[data-left]").forEach(e => { e.textContent = "−" + mmss(c.d - S.pos); });
  document.querySelectorAll('[data-r="seek"]').forEach(e => { if (e !== dragging) { e.value = S.pos; e.setAttribute("aria-valuetext", t("position_of", mmss(S.pos), mmss(c.d))); } });
  document.querySelectorAll(".range").forEach(fillRange);
  tickLyrics();
}
let dragging = null;
const fillRange = e => e.style.setProperty("--f", (e.value - e.min) / (e.max - e.min) * 100 + "%");

/** Deja un solo control de cada lista en el orden de Tab; con las flechas se llega al resto. En una cuadrícula, una portada. */
function rove() {
  document.querySelectorAll("#stage [data-rove]").forEach(box => {
    const items = roveItems(box);
    if (!items.length) return;
    const active = items.find(e => e === document.activeElement || e.contains(document.activeElement)) || items.find(e => e.matches('[aria-selected="true"],[aria-checked="true"],[aria-current]')) || items[0];
    setActive(items, active);
  });
}
const roveItems = box => box.dataset.rove === "grid" ? [...box.querySelectorAll("[data-tile]")].filter(e => e.offsetWidth) : [...box.querySelectorAll("[data-row],button")].filter(e => e.closest("[data-rove]") === box && (e.matches("[data-row]") || !e.closest("[data-row]")) && !e.disabled && !e.matches(".norove"));
function setActive(items, active) {
  for (const e of items) {
    const on = e === active;
    if (e.matches("[data-tile]")) { e.querySelectorAll("button:not([aria-hidden])").forEach(b => { b.tabIndex = on ? 0 : -1; }); continue; }
    e.tabIndex = on ? 0 : -1;
    if (e.matches("[data-row]")) e.querySelectorAll("button").forEach(b => { b.tabIndex = on ? 0 : -1; });
  }
}
/** La portada que queda al lado, arriba o abajo de otra. */
function nextTile(items, from, k) {
  const n = items.indexOf(from), r = from.getBoundingClientRect();
  if (k === "Home" || k === "End") return items.at(k === "Home" ? 0 : -1);
  if (k === "ArrowLeft" || k === "ArrowRight") return items[n + (k === "ArrowRight" ? 1 : -1)];
  const rows = items.map(e => [e, e.getBoundingClientRect()]).filter(([, b]) => k === "ArrowDown" ? b.top > r.top + 4 : b.top < r.top - 4);
  if (!rows.length) return;
  const top = k === "ArrowDown" ? Math.min(...rows.map(([, b]) => b.top)) : Math.max(...rows.map(([, b]) => b.top));
  return rows.filter(([, b]) => Math.abs(b.top - top) < 4).sort((x, y) => Math.abs(x[1].left - r.left) - Math.abs(y[1].left - r.left))[0][0];
}

/**
 * Un panel que no cabe termina en una fila entera, nunca a mitad de una línea, y muestra la flecha de `moreLine`. En la app es
 * lo mismo: el alto del ScrollViewer se ajusta a la última fila completa cuando cambia el tamaño.
 */
function fitPanels(root = $("#stage")) {
  root.querySelectorAll("[data-more]").forEach(box => {
    if (root.id === "stage" && box.closest(".flyout")) return;   // los que flotan se ajustan al ubicarlos
    box.style.maxHeight = "";
    box.classList.remove("cutoff");
    box.end = 0;
    if (box.scrollHeight - box.clientHeight > 4) {
      const own = box.getBoundingClientRect(), z = own.height / box.offsetHeight || 1, top = own.top - box.scrollTop * z, pieces = [];
      const add = r => { if (r.height) pieces.push([(r.top - top) / z, (r.bottom - top) / z]); };
      box.querySelectorAll(".srow,.opt,.kind,.copy,.banner,.btn,.tabs,.choice,.erow,.pickrow,.field,.out,.theme,.card,summary,li,.check,.keys p,dl > div").forEach(e => add(e.getBoundingClientRect()));
      const walk = document.createTreeWalker(box, NodeFilter.SHOW_TEXT), range = document.createRange();
      while (walk.nextNode()) if (walk.currentNode.data.trim()) { range.selectNodeContents(walk.currentNode); [...range.getClientRects()].forEach(add); }
      box.end = Math.max(...pieces.map(([, b]) => b));
      if (box.end > box.clientHeight + 1) {   // si solo sobra margen, no hay nada que avisar
        box.classList.add("cutoff");   // guarda el lugar de la flecha
        const room = box.clientHeight;
        box.querySelectorAll(".glab").forEach(e => { const r = e.getBoundingClientRect(), after = e.nextElementSibling?.getBoundingClientRect(); if (after) pieces.push([(r.top - top) / z, (after.top - top) / z + 24]); });   // un título no queda solo al final
        const small = pieces.filter(([a, b]) => b - a < room * .6);
        let end = room;
        for (let cut; (cut = small.filter(([a, b]) => a < end - 1 && b > end + 1).sort((x, y) => x[0] - y[0])[0]);) end = cut[0];
        const last = Math.max(0, ...small.map(([, b]) => b).filter(b => b <= end + 1));
        if (last > room * .45) box.style.maxHeight = Math.min(room, last + 1) + "px";
      }
    }
    showMore(box);
  });
}
const showMore = box => box.classList.toggle("hasmore", (box.end || 0) - box.clientHeight - box.scrollTop > 6);

function notify(m, undo) {
  S.snack = { m, undo };
  clearTimeout(notify.timer);
  notify.timer = setTimeout(() => { S.snack = null; draw(); }, 5200);
}
