// Lo que la app sabe en cada momento y las cuentas que salen de ahí: canción, cola, salida y ruta de señal.

const flatEq = () => ({ on: false, kind: "10", preset: "HD 650 (AutoEQ)", g: [...PRESETS[0][1]], pre: null,
  para: [["low", 60, 3.2, .7], ["peak", 250, -1.6, 1.1], ["peak", 3200, 3.4, 1.8], ["peak", 6800, -2.8, 3.2], ["high", 11000, 1.4, .7]] });
const device = (mode, vol, more = {}) => ({ mode, vol, muted: false, volmode: "auto", dsd: "dop", pcm: false, xf: 0, bal: 0, eq: flatEq(), ...more });

const S = {
  lang: "es", theme: "dark", profile: "audiophile", demo: "ok", acrylic: true,
  hist: [{ p: "inicio" }], at: 0, last: {}, player: null, back: false,
  dock: false, dialog: null, fly: [], snack: null, setup: null, shell: null, dropping: false,
  now: { alb: "animal", i: 1 }, playing: true, pos: 161, past: [["animal", 0]], from: { k: "album", id: "animal" }, outside: null,
  queue: [["kob", 2, 1], ["amor", 0, 1], ...[2, 3, 4, 5, 6, 7, 8, 9].map(i => ["animal", i])],
  shuffle: false, rep: 0, liked: new Set(PLAYLISTS[0].songs.map(([a, i]) => a + ":" + i)),
  out: "q11", sound: { q11: device("excl", 100), xm5: device("shared", 60), jack: device("shared", 70), spk: device("shared", 45), sala: device("remote", 38), cocina: device("remote", 25), dc03: device("excl", 100, { volmode: "dac" }) },
  names: {}, forgotten: new Set(),
  lib: { src: "all", q: "all", offline: false, albums: "artist", artists: "name", songs: ["artist", 1] },
  sel: { scope: "", ids: new Set(), anchor: null },
  sources: SOURCES.map(s => ({ ...s, organize: "tags", cover: "folder", user: "ana" })), playlists: PLAYLISTS, downloaded: new Set(["animal", "horas2", "clara", "marea", "bocanada"]),
  following: new Set(["Gustavo Cerati"]), kept: new Set(), order: null,
  search: { q: "", scope: "all", recent: ["cerati", "kind of blue", "clara vidal", "los faros"] }, setq: "", folder: { src: "dropbox", path: [] },
  lyr: { offset: 0, state: "synced", from: "LRCLIB", marks: [] }, form: {}, fmt: new Set(["FLAC", "DSF", "DFF", "ALAC", "APE", "WavPack", "WAV", "AIFF", "MP3", "AAC", "Ogg", "Opus"]),
  set: { cover: true, resting: 0, copy: "best", rg: "off", untagged: "0", clip: true, call: "resume", unplug: true, longpause: "10", dacopen: false, dsdproc: "native",
    artists: "album", onopen: "all", dup: "merge", mqa: true, images: true, noimage: "last", fanart: "", history: true,
    cache: "5", dlq: "max", metered: true, lrclib: true, lyrtidal: true, lyrsize: "normal", filter: "linear", autostart: false, starttray: true, closetray: "tray", mediakeys: true,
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
const total = () => Math.max(0, S.sources.reduce((n, s) => n + s.n, 0) - (S.sources.length > 1 ? SHARED : 0));
const sharedCount = () => S.sources.length > 1 ? SHARED : 0;
const offline = id => S.demo === "error" && id === "nas";
const signedOut = id => S.demo === "error" && id === "dropbox";
/** Si la copia de esa fuente no puede sonar ahora. La primera copia de un álbum descargado siempre puede. */
const gone = (a, id) => (offline(id) || signedOut(id)) && !(S.downloaded.has(a.id) && a.src[0] === id);
/** La fuente desde la que suena un álbum ahora: si la primera no está disponible, la siguiente. */
const playsFrom = a => a.src.find(id => !gone(a, id)) || a.src[0];
const quality = a => a.fmt + " " + dec(a.q);
const fullQuality = a => a.q.startsWith("DSD") ? `${a.fmt} · ${a.q}` : a.q.includes("/") ? `${a.fmt} · ${dec(a.q.replace("/", " bit / "))} kHz` : `${a.fmt} · ${a.q} kbps`;
const kbps = a => a.q === "DSD64" ? 5645 : a.q === "DSD128" ? 11290 : a.q === "320" ? 320 : Math.round(a.q.split("/").reduce((x, y) => x * y) * 2);
const hiRes = a => a.badge === "HI-RES" || a.badge === "DSD";
const songOf = ([alb, i]) => ({ a: album(alb), i, t: album(alb).tr[i], d: album(alb).d[i] });
const allSongs = () => ALBUMS.flatMap(a => a.tr.map((_, i) => [a.id, i]));
const inFilter = a => (S.lib.src === "all" || a.src.includes(S.lib.src)) && (!S.lib.offline || S.downloaded.has(a.id) || a.src.includes("pc")) &&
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
  Object.assign(S, { pos: 0, playing: true, from, shuffle, outside: null });
}
const playAlbum = (id, start = 0, shuffle = false) => playSongs(album(id).tr.map((_, i) => [id, i]), start, { k: "album", id }, shuffle);
/** Un orden al azar que siempre es el mismo, para que las capturas no cambien. */
const mix = list => list.map((v, k) => [v, (k * 7919 + 13) % 101]).sort((x, y) => x[1] - y[1]).map(x => x[0]);

function next(auto = false) {
  if (!cur()) return;
  if (auto && S.rep === 2) { S.pos = 0; return; }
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
const volumeFixed = () => snd().volmode === "dac" && snd().mode === "excl";
const processing = p => [p.eq.on && "eq", p.xf && "xf", p.bal && "bal", S.set.rg !== "off" && "rg"].filter(Boolean);

/** Los seis pasos desde el archivo hasta la salida, y qué se puede afirmar (D-73): en exclusivo nunca más que «solicitado». */
function signalPath() {
  const c = cur();
  if (!c) return null;
  const o = output(), p = snd(), a = c.a, from = src(playsFrom(a)), dsd = a.badge === "DSD", raw = processing(p);
  const native = dsd && p.mode === "excl" && p.dsd === "dop" && p.volmode !== "soft" && !(raw.length && S.set.dsdproc === "pcm");
  const applied = native ? [] : raw;
  const volume = volumeFixed() || native ? 100 : p.muted ? 0 : p.vol;
  const rate = dsd ? a.q : dec(a.q.split("/")[1] || "44.1") + " kHz", bits = a.q.split("/")[0];
  const names = applied.map(k => t("proc_" + k));
  const remote = o.kind === "dlna", converted = remote && (p.pcm || dsd || applied.length);
  const out = o.kind === "bt" ? [2, t("path_out_bt"), t("path_out_bt_note")]
    : remote ? [converted ? 1 : 0, converted ? t("path_out_wav") : t("path_out_original"), t("path_out_remote_note")]
    : p.mode === "excl" ? [0, native ? t("path_out_dop", dsd && a.q === "DSD128" ? "352,8".replace(",", S.lang === "en" ? "." : ",") : dec("176.4")) : dsd ? t("path_out_pcm", dec("176.4") + " kHz", 24) : t("path_out_pcm", rate, bits === "320" ? 16 : bits), t("path_out_excl_note")]
    : [1, t("path_out_mixer", 48), t("path_out_mixer_note")];
  const steps = [
    { k: "source", v: S.outside ? t("path_src_file") : from.name + (a.src.length > 1 ? " · " + t("path_best_of", a.src.length) : ""), d: S.outside || (from.kind === "tidal" ? t("path_src_stream") : folderOf(from, a)), c: 0 },
    { k: "file", v: fullQuality(a) + " · " + t("info_stereo"), d: a.badge === "MP3" ? t("path_file_lossy") : dsd ? t("path_file_dsd") : t("path_file_note"), c: 0 },
    { k: "decode", v: native ? t("path_dec_dop") : dsd ? t("path_dec_pcm") : t("path_dec_exact"), d: native ? t("path_dec_dop_note") : dsd ? t("path_dec_pcm_note") : t("path_dec_note"), c: dsd && !native ? 1 : 0 },
    { k: "process", v: names.length ? names.join(" · ") : t("path_nothing"), d: names.length ? t("path_proc_on") : native && raw.length ? t("path_proc_dsd") : t("path_proc_off"), c: names.length ? 1 : 0 },
    { k: "volume", v: remote ? t("path_vol_remote", p.vol) : volumeFixed() ? t("path_vol_dac") : t("path_vol_digital", volume), d: remote ? t("path_vol_remote_note") : volumeFixed() ? t("path_vol_dac_note") : volume === 100 ? t("path_vol_intact") : t("path_vol_dither"), c: !remote && volume < 100 ? 1 : 0 },
    { k: "output", v: outName(o) + " · " + out[1], d: out[2], c: out[0] },
  ];
  const n = steps.filter(s => s.c).length;
  const level = o.kind === "bt" ? "bad" : remote && !n ? "remote" : n ? "warn" : "ok";
  const title = { bad: t("level_altered"), remote: t("level_remote"), warn: remote ? t("level_converted") : t("level_processed"), ok: t("level_requested") }[level];
  const what = [names.length && t("strip_processing", names.join(", ")), steps[2].c && t("strip_dsd"), steps[4].c && t("strip_volume"), !remote && p.mode === "shared" && o.kind !== "bt" && t("strip_mixer"), o.kind === "bt" && t("strip_bt")].filter(Boolean);
  const which = steps.map((s, i) => s.c ? i + 1 : 0).filter(Boolean);
  const note = level === "ok" ? t("path_banner_ok") : level === "remote" ? t("path_banner_remote") : level === "bad" ? t("path_banner_bt") : which.length === 1 ? t("path_banner_one", which[0]) : t("path_banner_many", which.slice(0, -1).join(", "), which.at(-1));
  return { steps, level, title, note, what, n, summary: n ? t(n === 1 ? "path_changed_1" : "path_changed_n", n) : t("path_unchanged") };
}
const folderOf = (s, a) => { const sep = s.at.includes("\\") ? "\\" : "/"; return [s.at, a.a, a.t].join(sep); };

/** Lo que habría que cambiar para que Nimbeat no toque la señal. El volumen no se sube solo: se avisa. */
function bitPerfectChanges() {
  const p = snd(), list = processing(p).map(k => t("bp_" + k));
  if (S.out !== "q11") list.push(t("bp_out", outName(output("q11"))));
  if (snd("q11").mode !== "excl") list.push(t("bp_excl"));
  if (cur()?.a.badge === "DSD" && p.dsd === "pcm") list.push(t("bp_dsd"));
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
