// Sonido: el panel rápido, las salidas, la página de cada una y el ecualizador.

const kindOf = o => t("out_" + o.kind);
const outNow = o => { const p = snd(o.id); return o.kind === "usb" ? `${kindOf(o)} · ${t(p.mode === "excl" ? "exclusive" : "shared")}` : o.kind === "bt" ? `${kindOf(o)} · ${t("lossy_lc")}` : o.kind === "dlna" ? `DLNA · ${t("on_network")}` : `${kindOf(o)} · ${t(p.mode === "excl" ? "exclusive" : "shared")}`; };
const canExclusive = o => ["usb", "jack", "spk"].includes(o.kind);
const eqSummary = (id = S.out) => { const e = snd(id).eq; return `${t(e.on ? "on" : "off")} · ${presetName(e)}`; };
/** Las dos frecuencias a las que se convierte el DSD, para explicar la regla: la de DSD64 y DSD128, y la de DSD256 en adelante. */
const DSD_RULE = () => [64, 256].map(n => dec(pcmRateForDsd(n)));
const presetName = e => { const n = e.preset; return PRESETS.some(x => x.name === n) ? t("eq_" + n) : n === "*" ? t("eq_custom") : n; };

/** El panel rápido: el volumen queda siempre a la vista, abajo; lo demás se desplaza si no cabe. */
FLY.sonido = () => {
  const p = signalPath(), o = output(), s = snd(), list = OUTPUTS.filter(x => x.kind !== "dlna"), net = OUTPUTS.filter(x => x.kind === "dlna");
  const option = x => `<button class="opt" role="radio" aria-checked="${S.out === x.id}" ${act("output", x.id)}>${ic(x.icon, 20)}<span class="tx"><b class="cut">${esc(outName(x))}</b><span class="cut">${outNow(x)}</span></span></button>`;
  return { w: 440, cls: "soundfly", label: t("sound"), html: `<div class="flyhead"><h2>${t("sound")}</h2>${link(t("sound_all"), "go", "salidas", { icon: "chev" })}</div><div class="scroll" data-scroll="sound" data-more>
${p ? `${pathBanner(p, true, link(t("path"), "path", undefined, { icon: "chev", more: `aria-label="${esc(t("see_path"))}"` }))}${bitPerfectButton(p)}` : `<p class="hint">${t("sound_nothing")}</p>`}
<div role="radiogroup" aria-label="${esc(t("output"))}" data-rove="xy"><h3 class="glab">${t("output")}</h3><div class="optg">${[...list, ...(S.demo === "error" ? [] : net)].map(option).join("")}</div></div>${S.demo === "error" ? `<p class="hint">${t("net_none")}</p>` : ""}
${canExclusive(o) ? `<h3 class="glab">${t("mode")}</h3>${segment(t("mode"), [["excl", t("exclusive")], ["shared", t("shared")]], s.mode, "outmode", `data-id="${o.id}"`)}<p class="hint">${t(s.mode === "excl" ? "mode_excl_short" : "mode_shared_short")}</p>` : ""}
<div class="flyrows"><div class="srow sw" ${act("rowtoggle")}>${rowText(t("equalizer"), presetName(s.eq))}${ib("edit", t("eq_open"), "go", "ecualizador", { kind: "plain small", size: 16 })}${toggle(s.eq.on, "eqtoggle", undefined, t("equalizer"))}</div>${rowPick("Crossfeed", t("xf_note"), "xf")}</div></div>${moreLine()}<div class="flyfoot"><h3 class="glab">${t("volume")}</h3>${volumeRow(o)}</div>` };
};
FLY.volumen = () => ({ w: 280, cls: "volfly", label: t("volume"), html: `<div class="volcol"><b>${esc(outName(output()))}</b>${volumeRow(output())}</div>` });
const volumeRow = o => {
  const p = snd(o.id), fixed = volumeFixed(o.id), full = p.vol === 100 && !p.muted;
  const note = sendsDop(o.id) ? t("vol_dop", esc(outName(o))) : fixed ? t("vol_knob", esc(outName(o))) : o.kind === "dlna" ? t("vol_remote", esc(outName(o))) : !full ? t("vol_digital") : t(o.kind === "bt" ? "vol_bt" : p.mode === "shared" ? "vol_shared" : "vol_intact");
  return `<div class="volrow">${muteButton(o.id)}${volumeBar(o.id)}<span class="num">${fixed ? t("fixed") : (p.muted ? 0 : p.vol) + " %"}</span></div><p class="hint">${note}</p>`;
};

// ---------------------------------------------------------------- salidas

/** Las salidas, una por fila: elegir una hace sonar ahí. */
const outputRow = x => { const on = S.out === x.id; return `<div class="orow${on ? " on" : ""}" data-ctx="output" data-id="${x.id}"><button class="opt" role="radio" aria-checked="${on}" ${act("output", x.id)}><i class="radio"></i>${ic(x.icon, 20)}<span class="tx"><b class="cut">${esc(outName(x))}</b><span class="cut">${outNow(x)}</span></span>${on ? `<span class="tag ok">${t("out_here")}</span>` : ""}</button>${ib("gear", t("out_options_x", outName(x)), "go", "salida", { kind: "plain small", size: 16, more: `data-id="${x.id}"` })}${ib("more", t("more_x", outName(x)), "ctxoutput", x.id, { kind: "plain small", size: 16 })}</div>`; };
const outputGroup = (label, list) => `<div class="group" role="radiogroup" aria-label="${esc(label)}">${list.map(outputRow).join("")}</div>`;
/** Los tipos de salida, cada uno con su título. */
const OUT_KINDS = [["usb", "out_usb"], ["bt", "out_bt"], ["jack", "out_jack"], ["spk", "out_spk"], ["dlna", "on_network"]];
/** Un tipo de salida: tocar su título lo pliega, y se recuerda (D-125, D-272). Plegado, dice si ahí está sonando. */
function outputKind([kind, label]) {
  const list = OUTPUTS.filter(o => o.kind === kind), net = kind === "dlna", empty = net && ["error", "loading"].includes(S.demo), shut = S.ui.folded.includes(kind), here = list.some(o => o.id === S.out) && !empty;
  const body = !net || !empty ? outputGroup(t(label), list) : S.demo === "loading" ? `<p class="hint" role="status"><i class="st scan"></i> ${t("net_searching")}</p>` : banner("neutral", "network", t("net_none"), t("net_none_body"), link(t("net_again"), "retry"));
  return `<div class="labrow fold"><h2 class="glab"><button ${act("foldout", kind)} aria-expanded="${!shut}">${ic("chev", 14)}<span>${t(label)}</span>${empty ? "" : `<span class="num">${list.length}</span>`}${shut && here ? `<span class="tag ok">${t("out_here")}</span>` : ""}</button></h2>${net && !empty && !shut ? link(t("net_again"), "note", "net_searching") : ""}</div>${shut ? "" : body}`;
}
PAGES.salidas = () => {
  const o = output(), p = snd();

  const saved = S.forgotten.has("dc03") ? "" : group(t("out_saved"), [rowGo(OLD_DAC.name, t("out_saved_note"), "go", "salida", { icon: "usb", more: `data-id="dc03"` })]);
  return settingsPage("ajustes-sonido", t("set_sound"), t("sound_sub"), `${OUT_KINDS.map(outputKind).join("")}
${group(t("out_settings", esc(outName(o))), [rowGo(t("out_open"), outNow(o) + (p.volmode === "dac" && p.mode === "excl" ? " · " + t("vol_dac_lc") : ""), "go", "salida", { icon: o.icon, more: `data-id="${o.id}"` }), rowGo(t("equalizer"), eqSummary(), "go", "ecualizador", { icon: "sliders" }), rowPick("Crossfeed", t("xf_note"), "xf", { icon: "phones", info: "xf_body" }), row(t("balance"), t("balance_note"), balanceBar(), { icon: "volume" })])}
${group(t("processing"), [rowPick("ReplayGain", t("rg_note"), "rg", { info: "rg_body" }), rowPick(t("dsdproc"), t("dsdproc_note"), "dsdproc", { info: "dsdproc_body" })])}<p class="foot">${t("per_output_note")}</p>
${saved}${group("", [rowSwitch(t("dacopen"), t("dacopen_note"), "dacopen")])}`);
};
const balanceBar = (id = S.out) => { const v = snd(id).bal; return `<span class="bal"><span class="num">${v === 0 ? t("center") : t(v < 0 ? "left_x" : "right_x", Math.abs(v))}</span><input type="range" class="range" data-r="bal" data-v="${id}" min="-50" max="50" value="${v}" aria-label="${esc(t("balance"))}">${ib("undo", t("centerit"), "balcenter", id, { kind: "plain small", size: 14, more: v ? "" : "disabled" })}</span>`; };

PAGES.salida = ({ id = "q11" }) => {
  const o = output(id), p = snd(id), here = S.out === id, away = id === "dc03";
  const state = away ? banner("neutral", "usb", t("not_connected"), t("applies_connect")) : !here ? banner("neutral", o.icon, t("connected"), t("applies_choose"), link(t("play_here"), "output", id)) : signalPath() ? pathBanner(signalPath()) : banner("neutral", "info", t("nothing_playing"), t("sound_nothing"));
  const parts = [state], own = `data-id="${id}"`, how = [];
  if (canExclusive(o)) how.push(rowSeg(t("mode"), t(p.mode === "excl" ? "mode_excl" : "mode_shared", dec(MIXER_RATE)), [["excl", t("exclusive")], ["shared", t("shared")]], p.mode, "outmode", own));
  if (o.kind === "usb") how.push(rowSeg(t("vol_control"), t("volmode_" + (p.mode === "shared" ? "shared" : p.volmode)), [["auto", t("automatic")], ["dac", t("vol_only_dac")], ["soft", t("software")]], p.volmode, "volmode", own),
    rowSeg("DSD", t(p.mode === "shared" ? "dsd_shared" : "dsd_" + p.dsd, ...DSD_RULE()), [["dop", "DoP"], ["pcm", t("to_pcm")]], p.dsd, "dsdmode", own));
  else if (canExclusive(o)) how.push(row("DSD", t("dsd_nodop"), `<span class="tag">${t("to_pcm")}</span>`));
  if (o.kind === "bt") parts.push(banner("bad", "bt", t("bt_title"), t("bt_body")));
  if (o.kind === "dlna") how.push(rowSeg(t("format"), t("fmt_note"), [["", t("fmt_original")], ["1", t("fmt_pcm")]], p.pcm ? "1" : "", "outpcm", own));
  if (!away) how.push(`<div class="srow volr"><span class="tx"><b>${t("volume")}</b></span><div class="grow">${volumeRow(o)}</div></div>`);
  parts.push(group(t("how_plays"), how));
  if (o.kind === "dlna") parts.push(group(t("how_here"), [row(t("accepts"), `FLAC, WAV, MP3, AAC · 24 bit / ${dec(Math.max(...o.rates))} kHz`), row(t("between_songs"), t("gapless_remote")), row(t("connection"), o.at + " · DLNA")]));
  parts.push(group(t("out_profile"), [rowGo(t("equalizer"), eqSummary(id), "eqof", id, { icon: "sliders" }), row("Crossfeed", t("xf_note"), picker("Crossfeed", t("c_xf_" + p.xf), "elegir", `data-p='{"key":"xf","of":"${id}"}'`), { icon: "phones", info: "xf_body" }), row(t("balance"), t("balance_note"), balanceBar(id), { icon: "volume" })]));
  if (o.kind === "usb") parts.push(group(t("what_accepts"), [row(t("dac_rates"), `<span class="num">${dec(Math.min(...o.rates))} – ${dec(Math.max(...o.rates))} kHz · 16, 24, 32 bit</span>`), row(t("dac_dop"), dopTimes(o).map(n => "DSD" + n).join(", ")), rowGo(t("what_mean"), t("what_mean_note"), "dialog", "ayuda-dac")]));
  parts.push(group("", [rowGo(t("rename"), esc(outName(o)), "dialog", "nombre-salida", { icon: "edit", more: `data-id="${id}"` }), o.kind === "usb" ? rowGo(t("forget"), t(here ? "forget_unplug" : "forget_note"), here ? "note" : "dialog", here ? "forget_unplug" : "olvidar-salida", { danger: true, icon: "trash", more: `data-id="${id}"` }) : ""]));
  return settingsPage("ajustes-sonido", esc(outName(o)), kindOf(o) + (o.device ? " · " + o.device : ""), parts.join(""), "", ["salidas", t("set_sound")]);
};
DIALOG["ayuda-dac"] = () => ({ wide: true, title: t("what_mean"), body: [["exclusive", "help_excl"], ["shared", "help_shared"], ["volume", "help_volume"], ["DSD", "help_dsd"]].map(([k, v]) => `<h3>${k === "DSD" ? k : t(k)}</h3><p>${t(v)}</p>`).join(""), ok: [t("got_it"), "closedialog"], cancel: null });
DIALOG["nombre-salida"] = ({ id }) => ({ title: t("rename"), body: field("outname", t("name"), S.form.outname ?? outName(output(id)), { hint: L(output(id).name) }) + `<p class="hint">${t("rename_empty")}</p>`, ok: [t("save"), "renameout", id] });
DIALOG["olvidar-salida"] = ({ id }) => ({ title: t("forget_ask", esc(outName(output(id)))), body: `<p>${t("forget_body")}</p>`, ok: [t("forget_do"), "forgetout", id], danger: true });

// ---------------------------------------------------------------- ecualizador

const RATE = 48000;
/** Los siete filtros del motor (`Eq.Type` en Android). Los cuatro últimos no tienen ganancia. */
const EQ_TYPES = ["low", "peak", "high", "lp", "hp", "notch", "bp"], NO_GAIN = new Set(["lp", "hp", "notch", "bp"]);
/** La respuesta de un filtro (RBJ, el mismo cálculo del motor) en dB para una frecuencia. */
function response([type, f0, gain, q], f) {
  const A = 10 ** (gain / 40), w0 = 2 * Math.PI * f0 / RATE, c = Math.cos(w0), al = Math.sin(w0) / (2 * q), s = 2 * Math.sqrt(A) * al;
  const own = { lp: [(1 - c) / 2, 1 - c, (1 - c) / 2], hp: [(1 + c) / 2, -(1 + c), (1 + c) / 2], notch: [1, -2 * c, 1], bp: [al, 0, -al] }[type];
  const [b0, b1, b2, a0, a1, a2] = own ? [...own, 1 + al, -2 * c, 1 - al] : type === "peak" ? [1 + al * A, -2 * c, 1 - al * A, 1 + al / A, -2 * c, 1 - al / A]
    : type === "low" ? [A * (A + 1 - (A - 1) * c + s), 2 * A * (A - 1 - (A + 1) * c), A * (A + 1 - (A - 1) * c - s), A + 1 + (A - 1) * c + s, -2 * (A - 1 + (A + 1) * c), A + 1 + (A - 1) * c - s]
    : [A * (A + 1 + (A - 1) * c + s), -2 * A * (A - 1 + (A + 1) * c), A * (A + 1 + (A - 1) * c - s), A + 1 - (A - 1) * c + s, 2 * (A - 1 - (A + 1) * c), A + 1 - (A - 1) * c - s];
  const w = 2 * Math.PI * f / RATE, z = k => [Math.cos(-k * w), Math.sin(-k * w)], [z1, z2] = [z(1), z(2)];
  const mag = (x, y, v) => Math.hypot(x + y * z1[0] + v * z2[0], y * z1[1] + v * z2[1]);
  return Math.max(-60, 20 * Math.log10(mag(b0, b1, b2) / mag(a0, a1, a2)));
}
const eqBands = e => e.kind === "para" ? e.para : BANDS[e.kind].map((f, i) => ["peak", f, e.g[i] || 0, { 5: .7, 10: 1.41, 15: 2.15 }[e.kind]]);
const eqX = f => Math.log(f / 20) / Math.log(1000) * 100, eqF = x => 20 * 1000 ** (x / 100);
const curve = e => Array.from({ length: 121 }, (_, i) => { const f = Math.min(21000, eqF(i / 1.2)); return eqBands(e).reduce((n, b) => n + (b[2] || NO_GAIN.has(b[0]) ? response(b, f) : 0), 0); });
const autoPreamp = e => -Math.max(0, ...curve(e));
const presets = () => [...PRESETS, ...S.set.presets], presetOf = name => presets().find(p => p.name === name);
/** Unas ganancias llevadas de un ecualizador gráfico a otro con más o menos bandas. */
const spread = (g, kind, from = "10") => from === kind ? [...g] : BANDS[kind].map(f => { const at = BANDS[from], k = at.findIndex(x => x >= f), i = k < 0 ? at.length - 1 : Math.max(0, k - 1), next = Math.min(i + 1, at.length - 1), x = next === i || f <= at[i] ? 0 : Math.log(f / at[i]) / Math.log(at[next] / at[i]); return Math.round((g[i] + (g[next] - g[i]) * x) * 10) / 10; });
/** Lo que guarda un preset: el tipo, las bandas y la preamplificación, sin compartirlos con lo que suena. */
const presetFrom = (name, e) => ({ name, kind: e.kind, pre: e.pre, ...(e.kind === "para" ? { para: e.para.map(b => [...b]) } : { g: [...e.g] }) });
/** Aplica un preset. Los incluidos se adaptan a la cantidad de bandas que se esté usando; los propios vuelven tal como se guardaron. */
function applyPreset(e, p) {
  const own = !PRESETS.includes(p), kind = own ? p.kind : e.kind === "para" ? "10" : e.kind;
  Object.assign(e, { on: true, preset: p.name, kind, pre: own ? p.pre ?? null : null }, p.para ? { para: p.para.map(b => [...b]) } : { g: spread(p.g, kind, p.kind) });
}

PAGES.ecualizador = () => {
  const o = output(), e = snd().eq, bands = eqBands(e), line = curve(e), pre = e.pre ?? autoPreamp(e), native = sendsDop();
  const y = v => 50 - Math.max(-15, v) / 15 * 50, path = line.map((v, i) => `${i ? "L" : "M"}${(i / 1.2).toFixed(2)} ${y(v).toFixed(2)}`).join("");
  const graph = `<div class="eqg${e.on ? "" : " dim"}" id="eqg" role="group" aria-label="${esc(t("eq_curve", presetName(e)))}"><svg viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">${[-10, -5, 5, 10].map(v => `<path class="gl" d="M0 ${y(v)}H100"/>`).join("")}<path class="gl zero" d="M0 50H100"/>${[50, 100, 200, 500, 1000, 2000, 5000, 10000].map(f => `<path class="gl" d="M${eqX(f).toFixed(2)} 0V100"/>`).join("")}<path class="area" d="${path}L100 50L0 50Z"/><path class="ln" d="${path}"/></svg>${[10, 5, 0, -5, -10].map(v => `<span class="yl num" style="top:${y(v)}%">${v > 0 ? "+" + v : v < 0 ? "−" + -v : 0}</span>`).join("")}
${bands.map((b, i) => `<button class="pt" data-eq="${i}" role="slider" aria-label="${esc(t("band_x", i + 1, hz(b[1])))}" aria-valuemin="-12" aria-valuemax="12" aria-valuenow="${b[2]}" aria-valuetext="${NO_GAIN.has(b[0]) ? esc(t("eq_t_" + b[0])) : db(b[2])}" style="left:${eqX(b[1]).toFixed(2)}%;top:${y(b[2]).toFixed(2)}%"></button>`).join("")}</div>`;
  const labels = e.kind === "para" ? `<div class="eqlab free">${[20, 100, 1000, 10000].map(f => `<span class="num" style="left:${eqX(f)}%">${hz(f)}</span>`).join("")}</div>` : `<div class="eqlab">${bands.map(b => `<span class="num" style="left:${eqX(b[1])}%"><b>${dec(b[2].toFixed(1)).replace("-", "−")}</b>${b[1] >= 1000 ? dec(+(b[1] / 1000).toFixed(1)) + "k" : b[1]}</span>`).join("")}</div>`;
  const table = e.kind !== "para" ? "" : `<div class="ptable" role="table" aria-label="${esc(t("eq_bands"))}"><div role="row" class="ph"><span role="columnheader">${t("eq_type")}</span><span role="columnheader">${t("eq_freq")}</span><span role="columnheader">${t("eq_gain")}</span><span role="columnheader">Q</span><span role="columnheader"><span class="vh">${t("remove")}</span></span></div>${bands.map((b, i) => `<div role="row"><span role="cell">${picker(t("eq_type"), t("eq_t_" + b[0]), "tipo-banda", `data-p='{"i":${i}}'`)}</span>${[[1, "eq_freq", "Hz"], [2, "eq_gain", "dB"], [3, "eq_q", ""]].map(([k, name, unit]) => k === 2 && NO_GAIN.has(b[0]) ? `<span role="cell"><span class="nogain" data-tip="${esc(t("eq_no_gain"))}" aria-label="${esc(t("eq_no_gain"))}">–</span></span>` : `<span role="cell"><span class="field unit"><input type="text" inputmode="decimal" id="b${i}-${k}" data-r="band" data-i="${i}" data-k="${k}" value="${dec(b[k]).replace("-", "−")}" aria-label="${esc(t(name) + " · " + t("band_x", i + 1, hz(b[1])))}">${unit ? `<em>${unit}</em>` : ""}</span></span>`).join("")}<span role="cell">${ib("x", t("eq_remove_band", i + 1), "bandremove", i, { kind: "plain small", size: 15 })}</span></div>`).join("")}</div>${bands.length < 10 ? btn(t("eq_add_band"), "bandadd", undefined, { kind: "sec small", icon: "plus" }) : ""}`;
  const list = `<div class="eqside"><h2 class="glab">${t("eq_presets")}</h2><div class="plist" role="group" aria-label="${esc(t("eq_presets"))}">${presets().map(({ name: n }) => `<button ${act("preset", n)} aria-pressed="${e.preset === n}" data-ctx="preset" data-id="${esc(n)}"><span class="cut">${esc(presetName({ preset: n }))}</span>${e.preset === n ? ic("check", 14) : ""}</button>`).join("")}</div>${btn(t("eq_save"), "dialog", "guardar-preset", { kind: "sec small", icon: "plus" })}</div>`;
  return settingsPage("ajustes-sonido", t("equalizer"), t("eq_sub", esc(outName(o))), `<div class="eqtop">${segment(t("eq_kind"), [["5", t("eq_n", 5)], ["10", t("eq_n", 10)], ["15", t("eq_n", 15)], ["para", t("eq_para")]], e.kind, "eqkind")}</div>${native && e.on ? banner("warn", "info", t("eq_not_applied"), t("eq_not_applied_body")) : ""}
<div class="eqwrap"><div class="card eqcard">${graph}${labels}<div class="eqfoot"><span>${t("eq_drag")}</span><span>${t(e.on ? line.some(v => Math.abs(v) > .05) ? "eq_state_on" : "eq_state_flat" : "eq_state_off")}</span></div></div>${list}</div>${table}
${group("", [row(t("eq_preamp"), e.pre == null ? t("eq_preamp_auto") : t("eq_preamp_manual", db(autoPreamp(e))), `<span class="bal"><span class="num">${db(pre)}</span><input type="range" class="range" data-r="pre" min="-15" max="6" step=".1" value="${pre.toFixed(1)}" aria-label="${esc(t("eq_preamp"))}">${ib("undo", t("eq_back_auto"), "preauto", undefined, { kind: "plain small", size: 14, more: e.pre == null ? "disabled" : "" })}</span>`), e.pre != null && Math.max(...line) + e.pre > .05 ? banner("warn", "info", t("eq_clip"), t("eq_clip_body")) : ""])}
${group("", [rowGo(t("eq_autoeq"), t("eq_autoeq_note"), "go", "autoeq", { icon: "search" }), rowGo(t("eq_import"), t("eq_import_note"), "pickfile", "eq", { icon: "download" }), rowGo(t("eq_how"), t("eq_how_note"), "info", "eq_how_body", { icon: "info" })])}`, toggle(e.on, "eqtoggle", undefined, t("equalizer")), ["salidas", t("set_sound")]);
};
FLY["tipo-banda"] = ({ i }) => ({ items: EQ_TYPES.map(k => ({ t: t("eq_t_" + k), a: "bandtype", v: k, more: `data-i="${i}"`, on: snd().eq.para[i][0] === k })) });
DIALOG["guardar-preset"] = () => ({ title: t("eq_save"), body: field("presetname", t("name"), S.form.presetname || "", { hint: t("eq_preset_hint"), bad: S.form.bad === "presetname" ? t("needs_name") : "" }) + `<p class="hint">${t("eq_save_replace")}</p>`, ok: [t("save"), "presetsave"] });

PAGES.autoeq = () => {
  const q = S.form.autoeq ?? "", hits = HEADPHONES.filter(([n]) => plain(n).includes(plain(q)));
  const cols = [["", "20px"], [t("autoeq_model"), "minmax(150px,1.4fr)"], [t("autoeq_who"), "minmax(100px,1fr)"], ["", "90px", "nr"]];
  return settingsPage("ajustes-sonido", "AutoEQ", t("autoeq_sub"), `<div class="narrowfield">${searchField("autoeq", t("autoeq_hint"), q, "autoeqclear")}</div>${S.demo === "loading" ? skRows(10) : S.demo === "error" ? banner("bad", "cloud", t("autoeq_down"), t("check_connection"), link(t("retry"), "retry"))
    : hits.length ? columns("AutoEQ", cols, hits.map(([n, by]) => [`${act("autoeq", n)}`, [ic("phones", 16), `<b class="cut">${esc(n)}</b>`, esc(by), snd().eq.preset === n + " (AutoEQ)" ? `<span class="tag ok">${t("in_use")}</span>` : t("apply")]])) : emptyState(t("search_none", esc(q)), t("autoeq_none"))}<p class="foot">${t("autoeq_foot")}</p>`, "", ["ecualizador", t("equalizer")]);
};
