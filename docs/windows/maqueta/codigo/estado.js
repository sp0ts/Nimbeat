// Lo que la app sabe en cada momento y las cuentas que salen de ahí: canción, cola, salida y ruta de señal.

/** Las columnas de una lista de canciones, hasta que se eligen otras. */
const USUAL_COLS = ["artist", "album", "quality", "src", "time"];
const flatEq = () => ({ on: false, kind: "10", preset: OWN_PRESET.name, g: [...OWN_PRESET.g], pre: null,
  para: [["low", 60, 3.2, .7], ["peak", 250, -1.6, 1.1], ["peak", 3200, 3.4, 1.8], ["peak", 6800, -2.8, 3.2], ["high", 11000, 1.4, .7], ["hp", 24, 0, .7]] });
const device = (mode, vol, more = {}) => ({ mode, vol, muted: false, volmode: "auto", dsd: "dop", pcm: false, xf: 0, bal: 0, eq: flatEq(), ...more });

const S = {
  lang: "es", theme: "dark", profile: "audiophile", demo: "ok", acrylic: true,
  hist: [{ p: "inicio" }], at: 0, libtab: "albumes", streamtab: "albumes", tload: null, player: null,
  dialog: null, fly: [], snack: null, setup: null, shell: null, dropping: false,
  now: { alb: "animal", i: 1 }, playing: true, pos: 161, past: [["animal", 0]], from: { k: "album", id: "animal" }, outside: null,
  queue: [["kob", 2, 1], ["amor", 0, 1], ...[2, 3, 4, 5, 6, 7, 8, 9].map(i => ["animal", i])],
  shuffle: false, rep: 0, liked: new Set(PLAYLISTS[0].songs.map(([a, i]) => a + ":" + i)),
  out: "q11", sound: { q11: device("excl", 100), xm5: device("shared", 60), jack: device("shared", 70), spk: device("shared", 45), sala: device("remote", 38), cocina: device("remote", 25), dc03: device("excl", 100, { volmode: "dac" }) },
  names: {}, forgotten: new Set(), winvol: 64,
  lib: { src: "all", q: "all", offline: false, albums: "artist", artists: "name", songs: ["artist", 1] },
  sel: { scope: "", ids: new Set(), anchor: null },
  sources: SOURCES.map(s => ({ ...s, organize: "tags", cover: "folder", user: "ana" })), playlists: PLAYLISTS, downloaded: new Set(["animal", "clics", "rumours", "faros2", "tomas"]),
  following: new Set(["Gustavo Cerati", "Clara Vidal", "Radio Norte", "Marea Alta", "Paloma Ruiz", "Las Horas", "Nara Quinteto"]), kept: new Set(), order: null,
  // Lo que la persona ajusta en la ventana. `panel` y `slim` sin elegir (`null`) dependen del ancho; `find` es el buscador desplegado.
  ui: { folded: [], plays: 100, panel: null, tab: "cola", slim: null, dense: true, status: true, find: false, cols: [...USUAL_COLS], picked: [], widths: {}, view: { albumes: "grid", artistas: "split", playlists: "list", agregados: "grid", redescubrir: "grid", descargas: "list" } },
  search: { q: "", scope: "all", recent: ["cerati", "kind of blue", "clara vidal", "los faros"] }, setq: "", folder: { src: "dropbox", path: [] },
  lyr: { offset: 0, state: "synced", from: "LRCLIB", marks: [] }, form: {}, fmt: new Set(["FLAC", "DSF", "DFF", "ALAC", "APE", "WavPack", "WAV", "AIFF", "MP3", "AAC", "Ogg", "Opus"]),
  set: { presets: [OWN_PRESET], cover: true, resting: 0, copy: "best", rg: "off", untagged: "0", clip: true, call: "resume", unplug: true, longpause: "5", dacopen: false, dsdproc: "native",
    artists: "album", onopen: "all", dup: "merge", mqa: true, images: true, noimage: "last", fanart: "", history: true,
    cache: "5", dlq: "max", metered: true, lrclib: true, lyrtidal: true, lyrsize: "normal", autostart: false, starttray: true, closetray: "tray", mediakeys: true,
    tquality: "hires", tfollow: "artist", townd: "mine", update: true },
};

// ---------------------------------------------------------------- idioma, números y colores

const L = pair => Array.isArray(pair) ? pair[S.lang === "en" ? 1 : 0] : pair;
const num = n => n.toLocaleString(S.lang === "en" ? "en-US" : "es-CL");
const dec = text => S.lang === "en" ? String(text) : String(text).replace(".", ",");
const mmss = s => Math.floor(s / 60) + ":" + String(Math.floor(s % 60)).padStart(2, "0");
const db = v => (v > 0 ? "+" : v < 0 ? "−" : "") + dec(Math.abs(v).toFixed(1)) + " dB";
const hz = f => f >= 1000 ? dec(+(f / 1000).toFixed(1)) + " kHz" : f + " Hz";

const hex = h => [1, 3, 5].map(i => parseInt(h.slice(i, i + 2), 16));
const toHsl = ([r, g, b]) => {
  [r, g, b] = [r / 255, g / 255, b / 255];
  const max = Math.max(r, g, b), min = Math.min(r, g, b), d = max - min, l = (max + min) / 2;
  const h = d === 0 ? 0 : max === r ? (g - b) / d : max === g ? (b - r) / d + 2 : (r - g) / d + 4;
  return [(h * 60 + 360) % 360, d === 0 ? 0 : d / (1 - Math.abs(2 * l - 1)), l];
};
const toRgb = ([h, s, l]) => {
  const c = (1 - Math.abs(2 * l - 1)) * s, x = c * (1 - Math.abs(h / 60 % 2 - 1)), m = l - c / 2;
  return [[c, x, 0], [x, c, 0], [0, c, x], [0, x, c], [x, 0, c], [c, 0, x]][Math.floor(h / 60) % 6].map(v => Math.round((v + m) * 255));
};
const luminance = rgb => rgb.map(v => (v /= 255) <= .04045 ? v / 12.92 : ((v + .055) / 1.055) ** 2.4).reduce((t, v, i) => t + v * [.2126, .7152, .0722][i], 0);
const contrast = (a, b) => { const [x, y] = [luminance(a), luminance(b)]; return (Math.max(x, y) + .05) / (Math.min(x, y) + .05); };
const css = ([r, g, b], a = 1) => `rgba(${r},${g},${b},${a})`;

/** Los colores que salen de una portada: el mismo cálculo de `CoverColors` en windows/Nimbeat.Lab/Ui/Ambient.cs. */
function meshes(first, second, dark) {
  const a = toHsl(hex(first)), b = second ? toHsl(hex(second)) : null;
  const fit = (color, saturation, light, text, step) => {
    const c = [color[0], Math.min(color[1], saturation), light];
    while (contrast(toRgb(c), hex(text)) < 4.5 && c[2] > .03 && c[2] < .98) c[2] += step;
    return css(toRgb(c));
  };
  const muted = dark ? "#E2C6C1" : "#4F454A";
  const player = dark ? [fit(a, .56, .33, muted, -.01), fit(b || a, .5, .14, muted, -.01), fit(a, .45, .075, muted, -.01)]
    : [fit(a, .66, .85, muted, .01), fit(b || a, .7, .89, muted, .01), fit(a, .6, .965, muted, .01)];
  if (dark) {
    const s = Math.min(a[1], .8);
    return { player, app: [css(toRgb([a[0], s, .13])), css(toRgb([a[0], s, .33]), .33), "#1E2436"] };
  }
  return { player, app: [fit(a, .75, .85, "#5E5459", .01), fit(b || [(a[0] + 6) % 360, a[1], a[2]], .7, .895, "#5E5459", .01), "#DCE6F0"] };
}
const isDark = () => S.theme === "system" ? matchMedia("(prefers-color-scheme: dark)").matches : S.theme === "dark";

// ---------------------------------------------------------------- biblioteca

const src = id => S.sources.find(s => s.id === id) || SOURCES.find(s => s.id === id);
const srcColor = id => { const s = src(id); return isDark() ? s.cd : s.c; };
/** Las canciones que están en más de una fuente se cuentan una vez. */
const sharedCount = (list = S.sources) => list.length > 1 ? Math.min(SHARED, 123 * list.length) : 0;
const total = (list = S.sources) => Math.max(0, list.reduce((n, s) => n + s.n, 0) - sharedCount(list));
/**
 * La biblioteca tiene dos partes (D-349 y D-352): «own», Mi música, que son todas las fuentes menos Tidal; y «streaming», lo de la
 * cuenta de Tidal. Se separa lo que se ve, no los datos: un álbum puede estar en las dos.
 */
const isTidal = id => src(id)?.kind === "tidal";
const ownSources = () => S.sources.filter(s => s.kind !== "tidal"), tidalSource = () => S.sources.find(s => s.kind === "tidal");
/** Sin claves de Tidal en la compilación no hay nada que separar: no aparece Streaming. */
const hasStreaming = () => !S.nokeys;
const isOwn = a => a.src.some(id => !isTidal(id));
const inStreaming = a => a.src.some(isTidal);
/** En qué parte se abre un álbum o un artista: la de la pantalla de la que se viene o, si no, Mi música cuando está ahí. */
const partOf = (e, albums) => e.part || (albums.some(isOwn) ? "own" : "streaming");
const ofPart = part => part === "streaming" ? ` data-part="streaming"` : "";

/** La primera carga de Tidal: canciones, playlists y datos de los álbumes, una etapa después de la otra (`S.tload`). */
const LOAD_STAGES = ["songs", "playlists", "albums"];
const loadTotal = stage => { const n = tidalSource()?.n || 0; return [n, 5, Math.round(n / 11)][stage]; };
const loadPct = () => Math.round(S.tload.done / loadTotal(S.tload.stage) * 100);
const tidalCount = () => S.tload?.stage === 0 ? S.tload.done : tidalSource()?.n || 0;
/** Mientras llegan las canciones, los álbumes aparecen de a poco. */
const tidalAlbums = () => { const list = owned().filter(inStreaming); return S.tload?.stage === 0 ? list.slice(0, Math.ceil(list.length * loadPct() / 100)) : list; };
/** Todavía no hay historial ni descargas: sin música, o Nimbeat recién instalado. */
const nothingYet = () => S.demo === "empty" || !!S.fresh;
/** Nada que recordar: recién instalado, o se borró el historial. */
const noHistory = () => nothingYet() || !!S.forgot;
const offline = id => S.demo === "error" && id === "nas";
const signedOut = id => S.demo === "error" && id === "dropbox";
/** Si la copia de esa fuente no puede sonar ahora. La primera copia de un álbum descargado siempre puede. */
const gone = (a, id) => (offline(id) || signedOut(id)) && !(S.downloaded.has(a.id) && a.src[0] === id);
/** Si suena sin red: está en este PC o descargada. */
const isDown = (a, i) => S.downloaded.has(a.id) && a.src[0] !== "pc" && !(i !== undefined && a.pending?.includes(i));
const localCopy = (a, id, i) => id === "pc" || isDown(a, i) && a.src[0] === id;
/** Las copias de un álbum en el orden de una regla (D-147). `a.src` va de mejor a peor calidad. */
function copyOrder(a, { mode, order = [] } = {}, i) {
  const local = a.src.filter(id => localCopy(a, id, i)), rest = a.src.filter(id => !localCopy(a, id, i));
  if (mode === "pconly") return local;
  if (mode === "pc") return [...local, ...rest];
  if (mode === "save") return [...local, ...rest.reverse()];
  if (mode === "order") return [...a.src].sort((x, y) => order.indexOf(x) - order.indexOf(y));
  return mode === "quality" || S.set.copy === "best" ? a.src : [...local, ...rest];
}
/** La fuente desde la que suena un álbum ahora: si la primera no está disponible, la siguiente. */
const playsFrom = a => copyOrder(a).find(id => !gone(a, id)) || a.src[0];
/**
 * Qué copia de una canción suena en la cola. Manda, en este orden: la elegida para esta vez, la fijada en la playlist, la
 * calidad de esta cola, la regla de la playlist y Ajustes. `null` si no puede sonar ninguna.
 */
function queueCopy(a, i) {
  const key = a.id + ":" + i, list = S.from.k === "playlist" && playlist(S.from.id), ok = id => a.src.includes(id) && !gone(a, id);
  const once = S.once?.[key], pin = list?.pins?.[key];
  if (ok(once)) return { id: once, why: "once" };
  if (ok(pin)) return { id: pin, why: "pinned" };
  const rule = S.queueMode || (list?.rule && list.rule !== "settings" ? { mode: list.rule, order: S.order || [] } : {});
  const id = copyOrder(a, rule, i).find(ok);
  return id ? { id, why: "" } : rule.mode === "pconly" ? null : { id: a.src[0], why: "" };
}
const nowCopy = () => queueCopy(cur().a, cur().i) || { id: playsFrom(cur().a), why: "" };
/** El formato y la calidad de una copia: la primera es la del álbum, salvo la canción que tenga otra propia. */
const copyFile = (a, id, i) => { const k = Math.max(0, a.src.indexOf(id)), [fmt, q] = copyOf(a, k); return { fmt, q: !k && a.other?.[i] || q }; };
/** El archivo que suena ahora. */
const nowFile = () => copyFile(cur().a, nowCopy().id, cur().i);
const quality = a => a.fmt + " " + dec(a.q);
const fullQuality = a => a.q.startsWith("DSD") ? `${a.fmt} · ${a.q}` : a.q.includes("/") ? `${a.fmt} · ${dec(a.q.replace("/", " bit / "))} kHz` : `${a.fmt} · ${a.q} kbps`;
const kbps = a => a.q === "DSD64" ? 5645 : a.q === "DSD128" ? 11290 : a.q === "320" ? 320 : Math.round(a.q.split("/").reduce((x, y) => x * y) * 2);
const songOf = ([alb, i]) => ({ a: album(alb), i, t: album(alb).tr[i], d: album(alb).d[i] });
const allSongs = () => owned().flatMap(a => a.tr.map((_, i) => [a.id, i]));
/** Si un álbum se ve en una parte de la biblioteca con los filtros de ahora. Elegir una fuente es solo de Mi música. */
const inFilter = (a, part = "own") => (part === "streaming" ? tidalAlbums().includes(a) : S.lib.src === "all" ? isOwn(a) : a.src.includes(S.lib.src)) && (!S.lib.offline || S.downloaded.has(a.id) || a.src.includes("pc")) &&
  (S.lib.q === "all" || (S.lib.q === "hires" ? a.badge === "HI-RES" : S.lib.q === "dsd" ? a.badge === "DSD" : S.lib.q === "cd" && a.badge === "CD"));

// ---------------------------------------------------------------- reproducción

const cur = () => S.demo === "empty" || !S.now ? null : songOf([S.now.alb, S.now.i]);
const isNow = (alb, i) => cur() && !S.outside && S.now.alb === alb && S.now.i === i;

function playSongs(songs, start, from, shuffle = false) {
  const list = songs.map(s => [s[0], s[1]]);
  let rest = list.slice(start + 1);
  let first = list[start];
  if (shuffle) { const mixed = mix(list); first = mixed[0]; rest = mixed.slice(1); }
  S.past = shuffle ? [] : list.slice(0, start);
  S.now = { alb: first[0], i: first[1] };
  S.queue = [...S.queue.filter(q => q[2]), ...rest];
  Object.assign(S, { pos: 0, playing: true, from, shuffle, outside: null, once: {}, queueMode: null });   // la calidad elegida dura solo esa cola
}
const playAlbum = (id, start = 0, shuffle = false) => playSongs(album(id).tr.map((_, i) => [id, i]), start, { k: "album", id }, shuffle);
/** Un orden al azar que siempre es el mismo, para que las capturas no cambien. */
const mix = list => list.map((v, k) => [v, (k * 7919 + 13) % 101]).sort((x, y) => x[1] - y[1]).map(x => x[0]);

function next(auto = false) {
  if (!cur()) return;
  if (auto && S.rep === 2) { S.pos = 0; return; }
  const skipped = S.queue.findIndex(([alb, i]) => queueCopy(album(alb), i));
  if (skipped > 0) S.queue.splice(0, skipped);   // las que no tienen copia en este PC se saltan
  if (!S.queue.length) {
    if (S.rep !== 1) { S.playing = false; S.pos = 0; return; }
    S.queue = [...S.past, [S.now.alb, S.now.i]]; S.past = [];
  }
  S.past.push([S.now.alb, S.now.i]);
  const [alb, i] = S.queue.shift();
  Object.assign(S, { now: { alb, i }, pos: 0, outside: null });
}
function previous() {
  if (!cur()) return;
  if (S.pos > 5 || !S.past.length) { S.pos = 0; return; }
  S.queue.splice(S.queue.filter(q => q[2]).length, 0, [S.now.alb, S.now.i]);
  const [alb, i] = S.past.pop();
  Object.assign(S, { now: { alb, i }, pos: 0, outside: null });
}
function toggleShuffle() {
  S.shuffle = !S.shuffle;
  const mine = S.queue.filter(q => q[2]), rest = S.queue.filter(q => !q[2]);
  S.queue = [...mine, ...(S.shuffle ? mix(rest) : rest.sort((x, y) => x[0] === y[0] ? x[1] - y[1] : 0))];
}

// ---------------------------------------------------------------- salida y ruta de señal

const output = (id = S.out) => OUTPUTS.find(o => o.id === id) || OLD_DAC;
const outName = o => S.names[o.id] || L(o.name);
const outShort = o => S.names[o.id] || L(o.short || o.name);
const snd = (id = S.out) => S.sound[id];
const processing = p => [eqActive(p.eq) && "eq", p.xf && "xf", p.bal && "bal", S.set.rg !== "off" && "rg"].filter(Boolean);
/** Un ecualizador encendido pero plano no toca la señal. */
const eqActive = e => e.on && (e.pre || curve(e).some(v => Math.abs(v) > .05));
/** La única frecuencia del mezclador de Windows, la de su Configuración de sonido. Es lo que entrega `wasapiCaps` en Compartido. */
const MIXER_RATE = 48;
const FAMILY = 44.1, dsdTimes = q => +String(q).slice(3), isDsd = q => String(q).startsWith("DSD");
/** La frecuencia PCM a la que se convierte un DSD: 88,2 kHz hasta DSD128 y 176,4 desde DSD256 (`pcmRateForDsd` en Converter.cpp). */
const pcmRateForDsd = times => FAMILY * (times / 64 >= 4 ? 4 : 2);
/** La frecuencia PCM que ocupa un DSD por DoP: 16 bits por muestra (`wireFor` en Engine.cpp). */
const dopRate = times => +(FAMILY * times / 16).toFixed(1);
/** La frecuencia que se usa si la salida no acepta la del archivo: un múltiplo exacto, la siguiente más alta o la mayor (`pickRate`). */
function pickRate(rate, accepted) {
  if (accepted.includes(rate)) return rate;
  const up = accepted.filter(r => r > rate).sort((a, b) => a - b);
  return up.find(r => Math.abs(r / rate - Math.round(r / rate)) < 1e-6) || up[0] || Math.max(...accepted);
}
/** Los DSD que un DAC puede recibir por DoP, según sus frecuencias. */
const dopTimes = o => o.dop ? [64, 128, 256].filter(n => o.rates.includes(dopRate(n))) : [];
/**
 * Con qué formato sale lo que suena: el único cálculo de frecuencias de la maqueta, igual al del motor (`wireFor` y `nb_start`).
 * De aquí salen la ruta, el informe, el registro y lo que explica cada ajuste. `from` es la frecuencia del archivo, `rate` la de la
 * salida; `resampled`: Nimbeat la cambió con soxr.
 */
function wire(id = S.out) {
  const c = cur(), o = output(id), p = snd(id), q = c ? nowFile().q : "24/96", dsd = isDsd(q), lossy = !q.includes("/") && !dsd;
  const from = dsd ? 0 : lossy ? 44.1 : +q.split("/")[1], direct = o.kind === "dlna", shared = !direct && (o.kind === "bt" || p.mode === "shared"), rates = shared ? [MIXER_RATE] : o.rates;
  const dop = dsd && !direct && !shared && o.kind === "usb" && p.dsd === "dop" && p.volmode !== "soft" && dopTimes(o).includes(dsdTimes(q)) && !(processing(p).length && S.set.dsdproc === "pcm");
  if (dop) return { from, dsd, dop, lossy, shared, rate: dopRate(dsdTimes(q)), bits: 24 };
  const rate = pickRate(dsd ? pcmRateForDsd(dsdTimes(q)) : from, rates);
  return { from, dsd, lossy, shared, rate, toPcm: dsd, resampled: !dsd && rate !== from, bits: lossy && o.kind === "usb" ? 32 : 24 };
}
/** Si el DSD que suena sale por DoP: solo en un DAC USB que lo acepta, en exclusivo, sin nada que lo obligue a pasar a PCM (D-73). */
const sendsDop = (id = S.out) => !!cur() && id === S.out && !!wire(id).dop;
/** El volumen de Nimbeat no actúa: lo lleva la perilla del DAC, o sale DSD por DoP, que no se puede escalar. */
const volumeFixed = (id = S.out) => snd(id).volmode === "dac" && snd(id).mode === "excl" || sendsDop(id);

/** Los seis pasos desde el archivo hasta la salida, y qué se puede afirmar (D-73): en exclusivo nunca más que «solicitado». */
function signalPath() {
  const c = cur();
  if (!c) return null;
  const copy = nowCopy(), a = { ...c.a, ...nowFile() }, mqa = c.a.mqa && c.a.src[0] === copy.id && c.a.mqa, w = wire();
  const o = output(), p = snd(), from = src(copy.id), { dsd, lossy } = w, raw = processing(p);
  const bt = o.kind === "bt", remote = o.kind === "dlna", mixed = !bt && w.shared, dop = !!w.dop, toPcm = !!w.toPcm;
  const effects = (dop ? [] : raw).map(k => t("proc_" + k));
  // Quien cambia la frecuencia es Nimbeat, con soxr: Windows solo mezcla. El DSD llega a la suya en el mismo paso que lo pasa a PCM.
  const names = w.resampled ? [t("proc_rate", dec(w.from), dec(w.rate)), ...effects] : effects;
  const volume = p.muted ? 0 : p.vol, lowered = !remote && !volumeFixed() && volume < 100;
  const bits = a.q.split("/")[0], say = n => dec(n) + " kHz";
  const out = bt ? [2, t("path_out_bt"), t("path_out_bt_note")]
    : remote ? [0, toPcm || names.length ? t("path_out_wav", dec(w.rate)) : t(p.pcm ? "path_out_pcm_remote" : "path_out_original"), t("path_out_remote_note")]
    : mixed ? [1, t("path_out_mixer", dec(w.rate)), t("path_out_mixer_note")]
    : dop ? [0, t("path_out_dop", dec(w.rate)), t("path_out_excl_note")]
    : [0, t("path_out_pcm", say(w.rate), w.bits), t(bits === "16" ? "path_out_excl_16" : "path_out_excl_note")];
  const decode = dop ? ["path_dec_dop", "path_dec_dop_note"] : toPcm ? ["path_dec_pcm", remote ? "path_dec_pcm_remote" : mixed || bt ? "path_dec_pcm_mix" : o.dop ? "path_dec_pcm_choice" : "path_dec_pcm_note"] : remote && !p.pcm && !names.length ? ["path_dec_remote", "path_dec_remote_note"] : lossy ? ["path_dec_lossy", "path_dec_lossy_note"] : ["path_dec_exact", "path_dec_note"];
  const steps = [
    { k: "source", v: S.outside ? t("path_src_file") : from.name + (a.src.length > 1 ? " · " + (copy.why ? t("path_copy_" + copy.why) : t(a.src[0] === copy.id ? "path_best_of" : "path_copy_of", a.src.length)) : ""), d: S.outside || (from.kind === "tidal" ? t("path_src_stream") : folderOf(from, a)), c: 0 },
    { k: "file", v: fullQuality(a) + " · " + t("info_stereo"), name: mqa ? t("step_file_mqa") : "", d: mqa ? t("mqa_studio", dec(mqa.from)) : lossy ? t("path_file_lossy") : dsd ? t("path_file_dsd") : t("path_file_note"), c: 0 },
    { k: "decode", v: t(decode[0], dec(w.rate)), d: t(decode[1]), c: toPcm ? 1 : 0 },
    { k: "process", v: names.length ? names.join(" · ") : t("path_nothing"), d: w.resampled ? t(w.shared ? "path_proc_rate" : "path_proc_rate_excl", dec(w.from)) : names.length ? t("path_proc_on") : dop && raw.length ? t("path_proc_dsd") : t("path_proc_off"), c: names.length ? 1 : 0 },
    { k: "volume", v: remote ? t("path_vol_remote", volume) : dop ? t("path_vol_dop") : volumeFixed() ? t("path_vol_dac") : t("path_vol_digital", volume), d: remote ? t("path_vol_remote_note") : dop ? t("path_vol_dop_note") : volumeFixed() ? t("path_vol_dac_note") : lowered ? t("path_vol_dither") : t("path_vol_intact"), c: lowered ? 1 : 0 },
    { k: "output", v: outName(o) + " · " + out[1], d: out[2], c: out[0] },
  ];
  const n = steps.filter(s => s.c).length;
  // `level` es el color; `says`, lo que se afirma. Compartido nunca es «sin pérdida»: la música se mezcla con lo de otras apps.
  const level = bt ? "bad" : remote && !n ? "remote" : n ? "warn" : "ok";
  const says = bt ? "altered" : remote ? n ? "converted" : p.pcm ? "remote_pcm" : "remote" : mixed ? "mixed" : toPcm ? "dsd_pcm" : n ? lossy ? "lossy_processed" : "processed" : "requested";
  const what = [w.resampled && !remote && t("proc_rate", dec(w.from), dec(w.rate)), effects.length && t("strip_processing", effects.join(", ")), toPcm && says !== "dsd_pcm" && t("strip_dsd"), lowered && t("strip_volume"), mixed && t("strip_mixer"), bt && t("strip_bt")].filter(Boolean);
  const which = steps.map((s, i) => s.c ? i + 1 : 0).filter(Boolean);
  const note = level === "ok" ? t(lossy ? "path_banner_ok_lossy" : "path_banner_ok") : level === "remote" ? t(p.pcm ? "path_banner_remote_pcm" : "path_banner_remote") : bt ? t("path_banner_bt") : mixed ? !w.resampled ? t("path_banner_mixed") : t(w.from > w.rate ? "path_banner_mixed_rate" : "path_banner_mixed_up", dec(w.from), dec(w.rate))
    : which.length === 1 ? t("path_banner_one", which[0]) : t("path_banner_many", which.slice(0, -1).join(", "), which.at(-1));
  return { steps, level, says, title: t("level_" + says), note, what, n, dop, summary: n ? t(n === 1 ? "path_changed_1" : "path_changed_n", n) : t("path_unchanged") };
}
const folderOf = (s, a) => { const sep = s.at.includes("\\") ? "\\" : "/"; return [s.at, a.a, a.t].join(sep); };

/** Lo que habría que cambiar para que Nimbeat no toque la señal. El volumen no se sube solo: se avisa. */
function bitPerfectChanges() {
  const q = snd("q11"), list = processing(q).map(k => t("bp_" + k));
  if (S.out !== "q11") list.push(t("bp_out", outName(output("q11"))));
  if (q.mode !== "excl") list.push(t("bp_excl"));
  if (q.volmode === "soft") list.push(t("bp_soft"));
  if (cur()?.a.badge === "DSD" && q.dsd === "pcm") list.push(t("bp_dsd"));
  return list;
}
function makeBitPerfect() {
  const before = JSON.stringify([S.out, S.set.rg, S.sound.q11]);
  const q = S.sound.q11;
  S.out = "q11"; S.set.rg = "off";
  Object.assign(q, { mode: "excl", xf: 0, bal: 0, dsd: "dop" });
  if (q.volmode === "soft") q.volmode = "auto";
  q.eq.on = false;
  return () => { const [out, rg, sound] = JSON.parse(before); S.out = out; S.set.rg = rg; S.sound.q11 = sound; };
}
