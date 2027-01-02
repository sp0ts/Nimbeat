// Las piezas que comparten todas las pantallas. Cada función devuelve HTML; lo que pasa al tocar va en `data-a`.

const esc = s => String(s ?? "").replace(/[&<>"']/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
/** Un texto de la tabla, con {0}, {1}… reemplazados. En el idioma de prueba «zz» queda entre ⟦ ⟧ para encontrar textos fuera de la tabla. */
function t(key, ...args) {
  const pair = TX[key];
  if (!pair) { console.error("Falta el texto " + key); return key; }
  const text = pair[S.lang === "en" ? 1 : 0].replace(/\{(\d)\}/g, (_, i) => typeof args[i] === "number" ? num(args[i]) : args[i] ?? "").replace(/(\d) (?=(kHz|Hz|bit|kbps|MB|GB|dB|min|ms|%)(?![\wÀ-ÿ]))/g, "$1\u00a0").replace(/(\S)»/g, "$1\u202f»");   // el número y su unidad van juntos; en Hanken Grotesk, » se monta sobre la última letra sin un espacio fino
  return S.lang === "zz" ? "⟦" + text.replace(/[⟦⟧]/g, "") + "⟧" : text;
}
/** Un texto en medio de una frase: solo baja la primera letra, para no tocar «PC» ni «Hi-Res». */
const lower = text => text.replace(/[A-ZÀ-Ý]/, c => c.toLowerCase());
/** `count("songs", 3)` usa songs_1 o songs_n. */
const count = (key, n) => t(key + (n === 1 ? "_1" : "_n"), n);

const act = (a, v, more = "") => `data-a="${a}"${v !== undefined ? ` data-v="${esc(v)}"` : ""}${more ? " " + more : ""}`;
const btn = (label, a, v, { kind = "", icon, more = "", tip } = {}) => `<button class="btn ${kind}" ${act(a, v, more)}${tip ? ` data-tip="${esc(tip)}" aria-label="${esc(tip)}"` : ""}>${icon ? ic(icon, 16) : ""}<span>${label}</span></button>`;
const ib = (icon, label, a, v, { kind = "", more = "", size = 18, on } = {}) => `<button class="ib ${kind}" ${act(a, v, more)} aria-label="${esc(label)}"${on === undefined ? "" : ` aria-pressed="${on}"`}>${ic(icon, size)}</button>`;
const link = (label, a, v, { icon, more = "" } = {}) => `<button class="link" ${act(a, v, more)}>${label}${icon ? ic(icon, 14) : ""}</button>`;
const picker = (label, value, fly, more = "") => `<button class="pick" ${act("fly", fly, more)} aria-haspopup="menu" aria-label="${esc(label)}: ${esc(value)}"><span>${esc(value)}</span>${ic("down", 14)}</button>`;

const cv = (id, size, radius = 8, cls = "") => `<span class="cv ${cls}" style="width:${size}px;height:${size}px;border-radius:${radius}px">${art(id)}</span>`;
const mosaic = (covers, cls = "") => `<span class="cv mosaic ${cls}">${covers.slice(0, 4).map(art).join("")}</span>`;
const likedArt = (cls = "") => `<span class="cv likedart ${cls}">${ic("heartf", 40)}</span>`;
const plArt = (p, cls = "") => p.id === "liked" ? likedArt(cls) : p.covers.length > 3 ? mosaic(p.covers, cls) : p.covers.length ? `<span class="cv ${cls}">${art(p.covers[0])}</span>` : `<span class="cv likedart ${cls}">${ic("note", 40)}</span>`;
const plName = p => p.id === "liked" ? t("liked") : p.t;
const dot = id => `<i class="dot" style="background:${srcColor(id)}"></i>`;
const srcDots = ids => `<span class="dots" role="img" aria-label="${esc(t("in_sources", ids.map(i => src(i).name).join(", ")))}" data-tip="${esc(ids.map(i => src(i).name).join(" · "))}">${ids.map(dot).join("")}</span>`;
const levelDot = level => `<i class="lv ${level}"></i>`;
const seal = a => `<span class="seal">${a.badge}</span>`;

const banner = (kind, icon, title, text, action = "", role = "status") => `<div class="banner ${kind}" role="${role}">${ic(icon, 18)}<span class="tx"><b>${title}</b>${text ? `<span>${text}</span>` : ""}</span>${action}</div>`;
const emptyState = (title, body, actions = "", image = "") => `<div class="empty">${image}<h2>${title}</h2><p>${body}</p>${actions ? `<div class="row">${actions}</div>` : ""}</div>`;
const sk = (w, h, r = 8, cls = "") => `<span class="sk ${cls}" style="width:${typeof w === "number" ? w + "px" : w};height:${h}px;border-radius:${r}px"></span>`;
const skRows = n => `<div class="skrows" aria-label="${esc(t("loading"))}" role="status">${Array.from({ length: n }, (_, i) => `<div class="skrow">${sk(26, 26, 3)}<span>${sk(38 + (i * 17) % 30 + "%", 12)}${sk(22 + (i * 11) % 18 + "%", 10)}</span>${sk(48, 10)}</div>`).join("")}</div>`;
/** Una lista en columnas que no es de canciones. `cols`: [título, ancho, "nr" si va a la derecha]; cada fila, sus celdas en HTML, o [atributos, celdas] si es un botón. */
const columns = (label, cols, rows, { cls = "", heads = true } = {}) => `<div class="dt plain ${cls}" style="--c:${cols.map(c => c[1]).join(" ")}" role="group" aria-label="${esc(label)}">${heads ? `<div class="dth">${cols.map(([name, , side = ""]) => `<span class="${side}"><span class="cut">${name}</span></span>`).join("")}</div>` : ""}<div${rows.some(r => typeof r[0] === "string" && r[0].startsWith("data-a")) ? ` data-rove="y"` : ""}>${rows.map(r => { const button = typeof r[0] === "string" && r[0].startsWith("data-a"), cells = (button ? r[1] : r).map((c, n) => `<span class="${n ? "dc " : ""}${cols[n]?.[2] || ""}">${c}</span>`).join(""); return button ? `<button class="dr" ${r[0]}>${cells}</button>` : `<div class="dr">${cells}</div>`; }).join("")}</div></div>`;
const group2 = (title, right = "") => `<div class="labrow"><h2 class="glab">${title}</h2>${right}</div>`;
const skGrid = (n, cls = "tiles") => `<div class="${cls}" aria-label="${esc(t("loading"))}" role="status">${`<div class="tile">${sk("100%", 0, 6, "square")}${sk("72%", 12)}${sk("48%", 10)}</div>`.repeat(n)}</div>`;

/** Va después de algo que se desplaza: aparece si queda contenido abajo. */
const moreLine = () => `<div class="moreline"><button class="moreb" ${act("more")} aria-label="${esc(t("see_more"))}">${ic("down", 15)}</button></div>`;

const head = (title, sub = "", right = "", back = "") => `<header class="head">${back}<div class="tx"><h1>${title}</h1>${sub ? `<p>${sub}</p>` : ""}</div><div class="right">${right}</div></header>`;
const section = (title, right = "") => `<div class="sect"><h2>${title}</h2>${right}</div>`;
const tabs = (label, items, value, a, more = "") => `<div class="tabs" role="tablist" aria-label="${esc(label)}" data-rove="x">${items.map(([v, text]) => `<button role="tab" aria-selected="${v === value}" ${act(a, v, more)}>${text}</button>`).join("")}</div>`;
const segment = (label, items, value, a, more = "") => `<div class="tabs" role="radiogroup" aria-label="${esc(label)}" data-rove="x">${items.map(([v, text]) => `<button role="radio" aria-checked="${v === value}" ${act(a, v, more)}>${text}</button>`).join("")}</div>`;
const field = (id, label, value, { hint = "", type = "text", icon = "", clear = "", bad = "", more = "" } = {}) =>
  `<label class="fieldw"><span class="flabel">${label}</span><span class="field${bad ? " bad" : ""}">${icon ? ic(icon, 16) : ""}<input id="${id}" type="${type}" value="${esc(value)}" placeholder="${esc(hint)}" autocomplete="off" spellcheck="false" ${bad ? `aria-invalid="true"` : ""} ${more}>${clear}</span>${bad ? `<span class="ferr" role="alert">${ic("info", 14)}${bad}</span>` : ""}</label>`;
const searchField = (id, label, value, clearAct) => `<span class="field search">${ic("search", 16)}<input id="${id}" type="text" role="searchbox" value="${esc(value)}" placeholder="${esc(label)}" aria-label="${esc(label)}" autocomplete="off" spellcheck="false">${value ? ib("x", t("clear"), clearAct, undefined, { kind: "plain small", size: 14 }) : ""}</span>`;

// ---------------------------------------------------------------- filas de ajustes

const group = (label, rows, cls = "") => `${label ? `<h2 class="glab">${label}</h2>` : ""}<div class="group ${cls}">${rows.filter(Boolean).join("")}</div>`;
const rowText = (title, sub) => `<span class="tx"><b>${title}</b>${sub ? `<span>${sub}</span>` : ""}</span>`;
const row = (title, sub, right = "", { icon = "", info = "" } = {}) => `<div class="srow">${icon ? `<span class="ico">${ic(icon)}</span>` : ""}${rowText(title, sub)}${info ? ib("info", t("about_x", title), "info", info, { kind: "plain small", size: 16 }) : ""}${right}</div>`;
const rowGo = (title, sub, a, v, { icon = "", more = "", danger = false, lead = "", right = "" } = {}) => `<button class="srow go${danger ? " danger" : ""}" ${act(a, v, more)}>${lead}${icon ? `<span class="ico">${ic(icon)}</span>` : ""}${rowText(title, sub)}${right}${danger ? "" : ic("chev", 16)}</button>`;
/** Una opción de pocas palabras: las alternativas a la vista, en la misma fila. */
const rowSeg = (title, sub, items, value, a, more = "") => row(title, sub, segment(title, items, value, a, more));
const toggle = (on, a, v, label, more = "") => `<button class="tog" role="switch" aria-checked="${!!on}" ${act(a, v, more)} aria-label="${esc(label)}"><i></i></button>`;
/** Un interruptor de ajustes: tocar la fila lo cambia. `key` es su nombre en S.set. */
const rowSwitch = (title, sub, key, { info = "", icon = "", on = S.set[key], a = "set" } = {}) => `<div class="srow sw" ${act("rowtoggle")}>${icon ? `<span class="ico">${ic(icon)}</span>` : ""}${rowText(title, sub)}${info ? ib("info", t("about_x", title), "info", info, { kind: "plain small", size: 16 }) : ""}${toggle(on, a, key, title)}</div>`;
/** Una opción con lista: `key` es su nombre en CHOICES. */
const rowPick = (title, sub, key, { info = "", icon = "" } = {}) => row(title, sub, picker(title, choiceLabel(key), "elegir", `data-p='${JSON.stringify({ key })}'`), { info, icon });

/** Las opciones con lista: nombre, explicación de cada valor y dónde se guarda. */
const CHOICES = {
  copy: ["best", "device"], rg: ["off", "track", "album", "auto"], untagged: ["0", "3", "6", "9"], call: ["resume", "pause", "keep"], longpause: ["5", "15", "30", "never"], artists: ["album", "track"], onopen: ["all", "last"], dup: ["merge", "all"],
  noimage: ["last", "two", "four"], cache: ["1", "2", "5", "10", "25"], dlq: ["max", "mid", "low"], lyrsize: ["normal", "large"], closetray: ["tray", "quit"], dsdproc: ["native", "pcm"],
  tquality: ["hires", "cd", "aac"], tfollow: ["artist", "albums"], townd: ["mine", "tidal"], xf: [0, 1, 2, 3], theme: ["system", "light", "dark"], lang: ["es", "en"],
};
const choiceGet = key => key === "theme" ? S.theme : key === "lang" ? S.lang : key === "xf" ? snd().xf : S.set[key];
function choiceSet(key, v) {
  if (key === "theme") S.theme = v; else if (key === "lang") S.lang = v; else if (key === "xf") snd().xf = +v; else S.set[key] = v;
}
const choiceLabel = (key, v = choiceGet(key)) => key === "lang" ? { es: "Español", en: "English", zz: "zz" }[v] : key === "cache" ? v + " GB" : t(`c_${key}_${v}`);

// ---------------------------------------------------------------- listas de canciones y cuadrículas

const LISTS = {};
/**
 * Las filas se eligen por su posición. Si la lista cambia (filtro, orden, algo que se quita o se mueve), la selección sigue
 * a sus canciones; las que ya no se ven dejan de estar elegidas.
 */
function keepSelection(scope, songs) {
  const old = LISTS[scope]?.songs, { sel } = S;
  if (sel.scope !== scope || !sel.ids.size || !old || JSON.stringify(old) === JSON.stringify(songs)) return;
  const names = list => { const seen = {}; return list.map(s => { const k = s[0] + ":" + s[1]; seen[k] = (seen[k] || 0) + 1; return k + "#" + seen[k]; }); };   // la misma canción puede estar dos veces
  const before = names(old), after = new Map(names(songs).map((k, n) => [k, String(n)]));
  const move = n => after.get(before[+n]);
  sel.anchor = sel.anchor === null ? null : move(sel.anchor) ?? null;
  sel.ids = new Set([...sel.ids].map(move).filter(n => n !== undefined));
}
const selected = (scope, key) => S.sel.scope === scope && S.sel.ids.has(String(key));
const likeButton = (alb, i) => { const on = S.liked.has(alb + ":" + i); return ib(on ? "heartf" : "heart", on ? t("unlike") : t("like"), "like", alb + ":" + i, { kind: "plain small like", size: 16, on }); };

/** Sello propio, no el logo de MQA: el archivo se revisó y lo es. */
const mqaTag = `<em class="mqa">MQA</em>`;

/** Las columnas que se pueden elegir. `keep` ordena cuáles se van primero cuando no caben, después de las que se marcaron a mano. */
const COLS = { artist: { w: 84, grow: 1, h: "sort_artist", keep: 9 }, album: { w: 90, grow: 1.15, h: "sort_album", keep: 8 }, year: { w: 52, h: "sort_year", keep: 3 }, genre: { w: 88, h: "info_genre", keep: 2 }, quality: { w: 104, h: "col_quality", keep: 7 }, src: { w: 62, h: "sources", keep: 5 }, added: { w: 104, h: "col_added", keep: 4 }, played: { w: 104, h: "ui_col_played", keep: 1 }, when: { w: 60, h: "ui_col_when", keep: 11 }, time: { w: 66, h: "col_time", keep: 10 } };
/** Las de una lista de álbumes, que no se eligen. */
const ALBUM_COLS = { artist: "sort_artist", year: "sort_year", genre: "info_genre", tracks: "songs", quality: "col_quality", src: "sources", added: "col_added", played: "ui_col_played", time: "col_time", saved: "dl_col_saved", size: "dl_col_size" };
const WIDTHS = { ...COLS, artist: { ...COLS.artist, w: 96 }, album: { ...COLS.album, w: 110 }, tracks: { w: 76, keep: 6 }, saved: { w: 150, keep: 8 }, size: { w: 72, keep: 7 } }, NUMERIC = ["year", "time", "when", "tracks", "size"];
const ago = d => d > 1 ? t("days_ago", d) : t(d ? "day_yesterday" : "day_today");
/**
 * Las columnas que caben, con su ancho. El título, el artista y el álbum se reparten lo que sobra; una columna ajustada a mano queda
 * fija. Si no caben todas, sale primero la de menor `keep`, y al final las que la persona acaba de marcar (`S.ui.picked`).
 */
function fitCols(cols, space, { first = 34, last = 60, title = 150, widths = WIDTHS } = {}) {
  let list = [...cols];
  const colW = k => S.ui.widths[k] ?? widths[k].w, rank = k => { const at = widths === COLS ? S.ui.picked.indexOf(k) : -1; return at < 0 ? WIDTHS[k].keep : 100 + at; };
  const need = () => first + title + last + list.reduce((n, k) => n + colW(k) + 12, 0) + 28;
  while (list.length && need() > space) list = list.filter(k => k !== list.reduce((a, b) => rank(a) < rank(b) ? a : b));
  return { list, hidden: cols.filter(k => !list.includes(k)), grid: `${first}px minmax(0,1.7fr) ${list.map(k => WIDTHS[k].grow && !S.ui.widths[k] ? `minmax(${widths[k].w}px,${WIDTHS[k].grow}fr)` : colW(k) + "px").join(" ")} ${last}px` };
}
const headCell = (k, label, sort, on, dir, grip) => `<span role="columnheader" class="dc${NUMERIC.includes(k) ? " nr" : ""}"${sort ? ` aria-sort="${on ? dir > 0 ? "ascending" : "descending" : "none"}"` : ""}>${grip ? `<i class="colsize" data-col="${k}" aria-hidden="true"></i>` : ""}${sort ? `<button ${sort} data-colkey="${k}"><span class="cut">${label}</span>${on ? ic(dir > 0 ? "up" : "down", 11) : ""}</button>` : `<span class="cut">${label}</span>`}</span>`;

/**
 * La tabla de canciones de toda la app: filas de 34 px, encabezado fijo y columnas que se eligen y se ajustan. `kind`: lib (biblioteca),
 * alb (álbum, con número) o pl (playlist y resultados). Los clics, la selección y el menú se resuelven con `scope` y la posición.
 */
function songTable(scope, songs, { kind = "pl", from, heads = true, drag = false, extra = {}, usual, pins = {}, tidal = false, space = room(), cols, slice, letter, tight, before = {}, part } = {}) {
  keepSelection(scope, songs);
  LISTS[scope] = { songs, from };
  const alb = kind === "alb", lib = kind === "lib", [by, dir] = S.lib.songs, dense = S.ui.dense, size = dense ? 26 : 38;
  const wanted = cols || (alb ? ["quality", "time"] : [...S.ui.cols.slice(0, -1), ...(Object.keys(extra).length ? ["when"] : []), ...S.ui.cols.slice(-1)]);
  const { list, grid, hidden } = fitCols(wanted, space, { first: tight ? 22 : alb ? 30 : size, last: drag ? 88 : tight ? 52 : 60, ...(alb ? {} : { title: 116, widths: COLS }) });
  LISTS[scope].hidden = hidden;
  // Lo que va antes de una fila: el título de un grupo (un día, un disco) o una canción que ya no está en la biblioteca.
  const blank = { src: x => srcDots([x.src]), when: x => x.when };
  const lead = list.findIndex(k => blank[k]), wide = lead < 0 ? list.length : lead;   // su aviso ocupa el lugar del título, el artista y el álbum
  const pieces = n => (before[n] || []).map(x => typeof x === "string" ? `<h2 class="dgroup">${x}</h2>` : `<div class="dr missing" role="row"><span class="d1" role="gridcell"><span class="cv likedart" style="width:${size}px;height:${size}px;border-radius:3px">${ic("note", 14)}</span></span><span class="dt1" role="gridcell" style="grid-column:span ${wide + 1}"><b class="cut">${t("history_missing")}</b>${list.includes("src") ? "" : srcDots([x.src])}</span>${list.slice(wide).map(k => `<span class="dc num${NUMERIC.includes(k) ? " nr" : ""}" role="gridcell">${blank[k]?.(x) || ""}</span>`).join("")}<span class="dx" role="gridcell"></span></div>`).join("");
  const rows = songs.map((s, n) => {
    if (slice && (n < slice[0] || n >= slice[1])) return "";
    const { a, i, t: title, d } = songOf(s), on = isNow(a.id, i), off = a.src.every(x => gone(a, x)), playing = on && S.playing, foreign = CATALOG.includes(a);
    const who = foreign && !albumsBy(a.a).some(x => owned().includes(x)) ? "tidal-artista" : "artista", key = a.id + ":" + i, pin = a.src.includes(pins[key]) && pins[key], q = a.other?.[i] || a.q, odd = usual && q !== usual, mine = tidal ? ["tidal"] : pin ? [pin] : a.src;
    const cell = { artist: () => `<button class="cell" ${act("go", who, `data-id="${esc(a.a)}"${ofPart(part)}`)}>${esc(a.a)}</button>`, album: () => `<button class="cell" ${act("go", foreign ? "tidal-album" : "album", `data-id="${a.id}"${ofPart(part)}`)}>${esc(a.t)}</button>`, year: () => a.y, genre: () => `<span class="cut">${esc(a.genre || "–")}</span>`, added: () => `<span class="cut">${a.added === undefined ? "–" : ago(a.added)}</span>`, played: () => `<span class="cut">${a.played === undefined ? "–" : ago(a.played)}</span>`, when: () => extra[n] || "", src: () => srcDots(mine), time: () => mmss(d),
      quality: () => `${isDown(a, i) ? `<i class="down" role="img" aria-label="${esc(t("downloaded"))}" data-tip="${esc(t("downloaded"))}">${ic("download", 13)}</i>` : ""}<span class="cut${odd ? " odd" : ""}">${tidal ? "FLAC " + dec(a.q) : pin ? quality(copyFile(a, pin)) : alb ? a.fmt + " " + dec(q) : quality(a)}</span>` };
    const place = trackOf(a, i), disc = alb && a.discs && place.n === 1 ? `<h2 class="dgroup">${t("info_disc", place.disc)}</h2>` : "";
    return `${pieces(n)}${disc}<div class="dr${on ? " on" : ""}${off ? " off" : ""}" role="row" data-row data-ctx="song" data-scope="${esc(scope)}" data-n="${n}" data-key="${n}"${letter ? ` data-letter="${letter(s)}"` : ""} aria-selected="${selected(scope, n)}"><span class="d1${alb ? " num" : ""}" role="gridcell">${alb ? `<em>${on ? ic("wave", 15) : place.n}</em>` : cv(a.id, size, 3)}${ib(playing ? "pause" : "play", t(playing ? "pause" : "play_x", title), "playrow", undefined, { kind: alb ? "plain small" : "over", size: 13 })}</span>
<span class="dt1" role="gridcell"><b class="cut">${esc(title)}</b>${a.mqa && !tidal ? mqaTag : ""}${pin ? `<i class="pinned" role="img" aria-label="${esc(t("pl_pinned_x", src(pin).name))}" data-tip="${esc(t("pl_pinned_x", src(pin).name))}">${ic("lock", 12)}</i>` : ""}${off ? `<i class="pinned" role="img" aria-label="${esc(t("no_copy_now"))}" data-tip="${esc(t("no_copy_now"))}">${ic("info", 13)}</i>` : ""}${alsoMine(a, part, space >= 980)}</span>${list.map(k => `<span class="dc num${NUMERIC.includes(k) ? " nr" : ""} f-${k}" role="gridcell">${cell[k]()}</span>`).join("")}<span class="dx" role="gridcell">${likeButton(a.id, i)}${ib("more", t("more_x", title), "ctx", undefined, { kind: "plain small", size: 15 })}${drag ? `<span class="grip" data-grip data-tip="${esc(t("drag_tip"))}">${ic("drag", 15)}</span>` : ""}</span></div>`;
  }).join("") + pieces(songs.length);
  const sort = k => lib ? act("sortsongs", k) : "", sortable = k => lib && k !== "src";
  const head = heads ? `<div class="dth" role="row"${alb ? "" : ` data-ctx="cols" data-scope="${esc(scope)}"`}><span role="columnheader" class="d1${alb ? " num" : ""}">${alb ? "#" : ""}<span class="vh">${t(alb ? "ui_col_n" : "col_cover")}</span></span>${headCell("title", t("sort_title"), sort("title"), lib && by === "title", dir)}${list.map(k => headCell(k, t(COLS[k].h), sortable(k) ? sort(k) : "", lib && by === k, dir, !alb)).join("")}<span class="dx" role="columnheader"><span class="vh">${t("more_options")}</span>${alb ? "" : ib("cols", t("ui_cols"), "fly", "columnas", { kind: "plain small", size: 14, more: `aria-haspopup="dialog" data-p='${esc(JSON.stringify({ scope }))}'` })}</span></div>` : "";
  return `<div class="dt${dense ? "" : " roomy"} k-${kind}" style="--c:${tight ? "22px minmax(0,1fr) 40px 52px" : grid}" role="grid" aria-label="${esc(t("songs"))}" aria-multiselectable="true">${head}<div role="rowgroup" data-rove="y"${drag ? ` data-reorder="${drag}"` : ""}>${rows}</div></div>`;
}

/** En Streaming, lo que también está en una fuente propia: escrito si cabe; si no, un ícono que lo dice. */
const alsoMine = (a, part, wide) => part !== "streaming" || !isOwn(a) ? "" : wide ? `<span class="also cut">${t("also_mine")}</span>` : `<i class="pinned" role="img" aria-label="${esc(t("also_mine"))}" data-tip="${esc(t("also_mine"))}">${ic("lib", 13)}</i>`;
const albumTile = (a, { scope = "", sub, ctx = "album", go = "album", part } = {}) => `<div class="tile" data-tile data-ctx="${ctx}" data-id="${a.id}" data-scope="${scope}" data-key="${a.id}" aria-selected="${selected(scope, a.id)}">
<span class="cvw">${`<button class="cv" ${act("go", go, `data-id="${a.id}"${ofPart(part)}`)} tabindex="-1" aria-hidden="true">${art(a.id)}</button>`}${seal(a)}${ib("play", t("play_x", a.t), "playalbum", a.id, { kind: "playover", size: 18 })}${scope ? ib("check", t("select_x", a.t), "pickone", undefined, { kind: "tick", size: 14, on: selected(scope, a.id) }) : ""}</span>
<button class="name" ${act("go", go, `data-id="${a.id}"${ofPart(part)}`)}>${esc(a.t)}</button><span class="sub">${sub ?? `<span class="cut">${esc(a.a)}</span>`}</span></div>`;
const tileMeta = a => `<span class="cut">${esc(a.a)}</span><span class="tmeta num">${dec(a.q)}${a.src.length > 1 ? " · " + srcDots(a.src) : ""}</span>`;
const avatar = (artist, size) => { const [a, b] = albumsBy(artist); return `<span class="cv round" style="${size ? `width:${size}px;height:${size}px` : ""}">${art((a || CATALOG.find(c => c.a === artist) || ALBUMS[0]).id)}</span>`; };

/** La nube de fuentes: un círculo por fuente, según sus canciones. Sin modos de mezcla, que WinUI no tiene: solo transparencia. */
function cloud(cls = "", { names = false, sources = S.sources, scan = "" } = {}) {
  const say = sources.map(s => `${s.name} ${num(s.n)}`).join(", ");
  if (!sources.length) return `<svg class="cloud ${cls}" viewBox="0 0 300 152" aria-hidden="true"><path d="M86 118a30 30 0 0 1 6-59 44 44 0 0 1 84-8 32 32 0 0 1 40 67z" fill="none" stroke="currentColor" opacity=".55" stroke-width="2" stroke-dasharray="6 6"/></svg>`;
  // Centrada en las fuentes que hay, sin agrandarse si son pocas.
  const [x0, x1, y0, y1] = [Math.min(...sources.map(s => s.x - s.r)), Math.max(...sources.map(s => s.x + s.r)), Math.min(...sources.map(s => s.y - s.r)), Math.max(...sources.map(s => s.y + s.r))], w = Math.max(200, x1 - x0 + 8), h = Math.max(136, y1 - y0 + 8);
  return `<svg class="cloud ${cls}" viewBox="${(x0 + x1 - w) / 2} ${(y0 + y1 - h) / 2} ${w} ${h}" role="img" aria-label="${esc(t("cloud_x", say))}">${sources.map(s => {
    const c = isDark() ? s.cd : s.c, off = offline(s.id);
    const ring = scan === s.id ? `<circle class="scan" cx="${s.x}" cy="${s.y}" r="${s.r + 4}" fill="none" stroke="${c}" stroke-width="2.5" stroke-linecap="round" stroke-dasharray="${(2 * Math.PI * (s.r + 4) * .62).toFixed(1)} 999" transform="rotate(-90 ${s.x} ${s.y})"/>` : "";
    return `<circle cx="${s.x}" cy="${s.y}" r="${s.r}" ${off ? `fill="none" stroke="currentColor" opacity=".6" stroke-width="1.6" stroke-dasharray="5 5"` : `fill="${c}" fill-opacity="${isDark() ? .42 : .52}"`}/>${ring}`;
  }).join("")}${names ? sources.filter(s => s.r >= 30).map(s => `<text x="${s.x + (s.id === "pc" ? 10 : s.id === "dropbox" ? -10 : 0)}" y="${s.y + (s.id === "nas" ? 12 : 0)}" text-anchor="middle">${esc(s.name)}</text>`).join("") : ""}</svg>`;
}
