// Ajustes: sus páginas, el buscador, el perfil, el diagnóstico, las licencias y los atajos.

const SETTINGS = [["tu", "gear", "set_general"], ["ajustes-reproduccion", "play", "set_playback"], ["ajustes-sonido", "sliders", "set_sound"], ["ajustes-biblioteca", "lib", "set_library"], ["ajustes-almacenamiento", "drive", "set_storage"],
  ["ajustes-letras", "lyrics", "set_lyrics"], ["ajustes-apariencia", "palette", "set_look"], ["ajustes-windows", "windows", "set_windows"], ["ajustes-avanzado", "wrench", "set_advanced"], ["ajustes-acerca", "info", "set_about"]];
const pageOfSetting = id => id === "ajustes-sonido" ? "salidas" : id;

/**
 * Lo que encuentra el buscador de ajustes, por pantalla: el texto de la fila y otras palabras, en los dos idiomas. Son las
 * entradas de `settingsIndex` en Android que valen aquí, más las de Windows. «dlg:» abre un diálogo.
 */
const SETTINGS_INDEX = Object.entries({
  "fuentes": [["ix_folder", "local disco escanear leer carpeta usb pendrive local drive scan folder"], ["Dropbox", "nube cuenta iniciar sesión cloud account sign in"], ["ix_server", "navidrome subsonic airsonic gonic ampache jellyfin plex servidor propio own server"], ["ix_network", "nas smb samba compartida sftp ssh ftp webdav nextcloud red casa shared network home folder"], ["Tidal", "streaming cuenta me gusta favoritos calidad hi-res sincronizar account likes favorites quality sync"], ["ix_organize", "carpetas etiquetas tags rápido folders fast"], ["ix_cover", "cover carátula imagen arte artwork image art"]],
  "ajustes-reproduccion": [["pb_gapless", "sin pausa encadenar gapless silencio silence"], ["pb_copy", "copia duplicados calidad pc nube preferir copy quality cloud prefer best"], ["ReplayGain", "normalizar nivelar volumen ganancia normalize loudness gain volume"], ["pb_untagged", "replaygain etiquetas volumen ganancia tags volume gain"], ["pb_clip", "replaygain saturar saturación distorsión pico volumen clip distortion peak volume"], ["pb_call", "llamada retomar otras apps interrupción call resume teams zoom other apps"], ["pb_unplug", "audífonos bluetooth desconectar headphones disconnect unplug"], ["pb_long", "pausa cerrar soltar salida minutos dac pause close release output minutes"]],
  "salidas": [["set_sound", "dac usb bluetooth dlna altavoces audífonos salida elegir speakers headphones output"], ["ix_mode", "exclusivo compartido wasapi bit perfect exclusive shared"], ["ix_volume", "volumen dac software perilla volume knob"], ["ix_dsd", "dsd dop pcm convertir convert"], ["ix_dac", "perfil perfiles dispositivo dac olvidar profile profiles device forget"], ["ix_rename", "renombrar nombre salida altavoz audífonos rename name output speaker headphones"], ["ix_bt", "ldac aptx aac sbc códec inalámbricos wireless codec headphones"], ["ix_dlna", "dlna upnp red wifi parlante televisor otro equipo cast network speaker tv"], ["dsdproc", "dsd procesar ecualizador process equalizer"], ["Crossfeed", "crossfeed audífonos bs2b mezcla canales headphones mix channels"], ["balance", "izquierda derecha canal oído left right channel ear"], ["dacopen", "dac usb abrir conectar mostrar open connect show"]],
  "ecualizador": [["equalizer", "eq gráfico paramétrico bandas graves agudos preset curva preamplificación filtro graphic parametric bands bass treble curve preamp filter"], ["eq_import", "equalizer apo autoeq importar archivo import file"]],
  "autoeq": [["eq_autoeq", "audífonos corrección autoeq headphones correction"]],
  "ajustes-biblioteca": [["lib_artists", "artista invitados aparece en álbum featuring artist guests appears on album"], ["lib_open", "última inicio abrir last home start open"], ["lib_dup", "duplicados repetidas copias unir duplicates copies merge"], ["lib_mqa", "mqa studio revisar segundo plano background"], ["lib_images", "foto fotos artista mosaico internet musicbrainz wikidata photo photos artist mosaic online"], ["lib_noimage", "foto artista mosaico photo artist mosaic"], ["lib_fanart", "fanart clave api imagen artista key image artist"], ["lib_history", "historial privacidad guardar history privacy"], ["clear_history", "historial borrar clear history privacy"]],
  "historial": [["history", "historial escuchar reciente seguir escuchando history recent listening"]],
  "ajustes-almacenamiento": [["st_cache", "caché streaming espacio gb límite cache space limit"], ["st_clear", "caché vaciar borrar espacio clear delete space"], ["st_quality", "descargas máxima intermedia bajo espacio opus flac convertir downloads maximum medium low space"], ["dl_convert", "convertir calidad descargas opus flac espacio convert quality downloads space"], ["st_metered", "uso medido datos descargar metered data download"]],
  "descargas": [["downloaded_music", "sin conexión descargar avión espacio offline download airplane space"]],
  "ajustes-letras": [["ly_lrclib", "letra letras buscar internet lrc sincronizar karaoke lyrics search online sync"], ["ly_tidal", "letra letras lyrics"], ["ly_size", "letra tamaño grande lyrics font size large"], ["ly_saved", "letra guardadas buscar de nuevo saved lyrics search again"], ["ly_sync_hand", "letra lrc sincronizar karaoke desfase lyrics sync offset"]],
  "ajustes-apariencia": [["theme", "tema claro oscuro sistema light dark system"], ["cover_color", "color portada teñir fondo cover color accent tint background"], ["resting", "paleta color nocturno medianoche bosque ámbar vino grafito nocturne palette color night midnight forest amber wine graphite"], ["transparency", "transparencia acrílico vidrio desenfoque transparency acrylic glass blur"], ["language", "idioma español inglés language english spanish"]],
  "ajustes-windows": [["w_autostart", "iniciar arrancar arranque startup boot"], ["w_starttray", "bandeja iniciar tray startup"], ["w_close", "bandeja cerrar salir tray close quit"], ["w_files", "archivos asociados abrir con predeterminada flac open with default files"], ["w_menu", "explorador clic derecho menú explorer right click menu"], ["w_media", "teclas multimedia media keys"], ["w_shortcuts", "atajos teclado shortcuts keyboard"]],
  "ajustes-avanzado": [["ad_resample", "soxr frecuencia khz remuestreo sample rate resampler frequency"], ["ad_filter", "fase filtro dither phase filter"], ["ix_dither", "volumen dither software bits volume"], ["ad_dsd", "dsd dop convertir convert"]],
  "diagnostico": [["ix_report", "log error copiar compartir informe diagnóstico copy share report diagnostics cortes dropouts"]],
  "dlg:perfil": [["profile_title", "perfil audiófilo esencial profile audiophile essential"]],
  "ajustes-acerca": [["ix_version", "versión actualizar actualización acerca version update about"], ["ab_setup", "asistente inicio configuración wizard assistant first run setup"], ["ab_code", "github código fuente source code"]],
  "licencias": [["ab_licenses", "licencia ffmpeg soxr license open source"]],
}).flatMap(([page, rows]) => rows.map(row => [page, ...row]));
const labelOf = key => TX[key] ? t(key) : key;

/** Lo que encuentra el buscador de ajustes: cada resultado dice en qué página está. */
function settingsFound(q) {
  const words = plain(q).split(/\s+/), hits = SETTINGS_INDEX.filter(([, key, more]) => words.every(w => plain((TX[key] || [key]).join(" ") + " " + more).includes(w)));
  const where = p => t((SETTINGS.find(s => pageOfSetting(s[0]) === p) || [0, 0, { fuentes: "sources", historial: "ui_history", descargas: "st_downloads", "dlg:perfil": "settings", diagnostico: "set_advanced", licencias: "set_about" }[p] || "set_sound"])[2]);
  return head(t("results")) + (hits.length ? group("", hits.map(([p, key]) => rowGo(labelOf(key), where(p), "setresult", p))) : emptyState(t("search_none", esc(q)), t("search_none_body")));
}
/** Una página de Ajustes: las secciones y el buscador a la izquierda, el detalle a la derecha. `key` es la sección marcada. */
function settingsPage(key, title, sub, body, right = "", backTo = null) {
  const q = S.setq.trim();
  const nav = ([id, icon, label]) => `<button class="dn" ${act("go", pageOfSetting(id))}${key === id && !q ? ` aria-current="page"` : ""}>${ic(icon, 16)}<span class="cut">${t(label)}</span></button>`;
  return `<div class="you dset"><div class="ylist" data-scroll="ylist"><h2 class="dst">${t("settings")}</h2>${searchField("setq", t("set_search"), S.setq, "clearsetq")}<div data-rove="y">${SETTINGS.map(nav).join("")}</div><button class="profile" ${act("dialog", "perfil")}>${ic("user", 16)}<span class="cut"><b>${t("profile_" + S.profile)}</b></span>${ic("chev", 14)}</button></div>
<div class="scr ydetail" data-scroll="main:${S.at}" tabindex="-1"><div class="inner">${q ? settingsFound(q) : crumbs(title, backTo) + head(title, sub, right) + body}</div></div></div>`;
}
/** General: lo que más se cambia, a mano. Cada opción está también en su página. */
PAGES.tu = () => settingsPage("tu", t("set_general"), t("set_general_sub"), `<h2 class="glab">${t("profile_title")}</h2>${profileChoices()}
${group(t("set_sound"), [row(t("output"), signalPath() ? `${levelDot(signalPath().level)} ${signalPath().title}` : t("nothing_playing"), picker(t("output"), outName(output()), "menu-salidas"), { icon: output().icon }), `<div class="srow sw" ${act("rowtoggle")}><span class="ico">${ic("sliders")}</span>${rowText(t("equalizer"), presetName(snd().eq))}${ib("edit", t("eq_open"), "go", "ecualizador", { kind: "plain small", size: 16 })}${toggle(snd().eq.on, "eqtoggle", undefined, t("equalizer"))}</div>`])}
${group(t("set_look"), [rowPick(t("theme"), t("theme_note"), "theme", { icon: "palette" }), rowSwitch(t("cover_color"), t("cover_color_note"), "cover", { icon: "star" }), rowPick(t("language"), t("language_note"), "lang", { icon: "globe" })])}
${group("Windows", [rowSwitch(t("w_autostart"), t("w_autostart_note"), "autostart", { icon: "windows" }), rowPick(t("w_close"), t("w_close_note"), "closetray", { icon: "x" })])}`);

const profileChoices = () => `<div class="choices two" role="radiogroup" aria-label="${esc(t("profile_title"))}">${["audiophile", "essential"].map(k => `<button class="choice" role="radio" aria-checked="${S.profile === k}" ${act("profile", k)}><span class="tx"><b>${t("profile_" + k)}</b><span>${t("profile_" + k + "_body")}</span></span><i class="radio"></i></button>`).join("")}</div>`;
DIALOG.perfil = () => ({ wide: true, title: t("profile_title"), body: `<p>${t("profile_body")}</p>${profileChoices().replace("choices two", "choices")}`, ok: [t("done"), "closedialog"], cancel: null });

DIALOG["borrar-historial"] = () => ({ title: t("hist_ask"), body: `<p>${t("hist_body")}</p>`, ok: [t("delete"), "notedlg", "hist_done"], danger: true });
/** Opciones en lista dentro de un diálogo, con la explicación de cada una. */
const radios = (key, values, value, a = "set") => `<div class="group radios" role="radiogroup" aria-label="${esc(t("options"))}" data-rove="y">${values.map(v => `<button class="opt" role="radio" aria-checked="${v === value}" ${act(a, key, `data-to="${v}"`)}><span class="tx"><b>${choiceLabel(key, v)}</b><span>${t(`c_${key}_${v}_note`)}</span></span><i class="radio"></i></button>`).join("")}</div>`;

// ---------------------------------------------------------------- páginas de ajustes

const settings = (id, title, sub, rows, right) => { PAGES[id] = () => settingsPage(id, t(title), t(sub), rows(), right ? right() : ""); };
settings("ajustes-reproduccion", "set_playback", "set_playback_sub", () => group(t("pb_songs"), [row(t("pb_gapless"), t("pb_gapless_note"), `<span class="tag ok">${t("always")}</span>`, { info: "pb_gapless_body" }), rowPick(t("pb_copy"), t("pb_copy_note"), "copy", { info: "pb_copy_body" })])
  + group("ReplayGain", [rowPick("ReplayGain", t("rg_note"), "rg", { info: "rg_body" }), rowPick(t("pb_untagged"), t("pb_untagged_note"), "untagged"), rowSwitch(t("pb_clip"), t("pb_clip_note"), "clip")])
  + group(t("pb_pauses"), [rowPick(t("pb_call"), t("pb_call_note"), "call"), rowSwitch(t("pb_unplug"), t("pb_unplug_note"), "unplug"), rowPick(t("pb_long"), t("pb_long_note"), "longpause", { info: "pb_long_body" })]) + `<p class="foot">${t("np_resume_note")}</p>`);

settings("ajustes-biblioteca", "set_library", "lib_set_sub", () => group(t("lib_shows"), [rowPick(t("lib_artists"), t("lib_artists_note"), "artists", { info: "lib_artists_body" }), rowPick(t("lib_open"), t("lib_open_note"), "onopen"), rowPick(t("lib_dup"), t("lib_dup_note"), "dup", { info: "lib_dup_body" }), rowSwitch(t("lib_mqa"), t("lib_mqa_note", ALBUMS.filter(a => a.mqa).reduce((n, a) => n + a.tr.length, 0)), "mqa", { info: "lib_mqa_body" })])
  + group(t("lib_artist_images"), [rowSwitch(t("lib_images"), t("lib_images_note"), "images", { info: "lib_images_body" }), rowGo(t("lib_images_again"), t("lib_images_state", 18, 22), "dialog", "imagenes-artistas"), rowPick(t("lib_noimage"), t("lib_noimage_note"), "noimage"), rowGo(t("lib_fanart"), t(S.set.fanart ? "lib_fanart_set" : "lib_fanart_unset"), "dialog", "clave-fanart")])
  + group(t("history"), [rowSwitch(t("lib_history"), t("plays_month", 1204), "history", { info: "lib_history_body" }), rowGo(t("clear_history"), t("hist_undo"), "dialog", "borrar-historial", { danger: true, icon: "trash" })]) + `<p class="foot">${t("lib_sources_note")} ${link(t("sources"), "go", "fuentes")}</p>`);
DIALOG["imagenes-artistas"] = () => ({ wide: true, title: t("lib_images_again"), body: `<p>${t("lib_images_state", 18, 22)}</p><p>${t("lib_images_dlg")}</p>`, ok: [t("lib_images_missing"), "notedlg", "lib_images_done"], extra: [t("lib_images_all"), "notedlg", "lib_images_done"] });
DIALOG["clave-fanart"] = () => ({ title: t("lib_fanart"), body: field("fanart", t("lib_fanart_field"), S.form.fanart ?? S.set.fanart, { hint: t("lib_fanart_hint") }) + `<p class="hint">${t("lib_fanart_body")}</p>`, ok: [t("save"), "fanartsave"] });

settings("ajustes-almacenamiento", "set_storage", "st_sub", () => {
  const used = Math.min(1.4, +S.set.cache);
  return storageCard()
    + group(t("st_cache_word"), [rowPick(t("st_cache"), t("st_cache_note"), "cache", { info: "st_cache_body" }), rowGo(t("st_clear"), S.cacheempty ? t("st_cleared") : dec(used) + " GB", S.cacheempty ? "note" : "clearcache", "st_cleared")])
    + group(t("st_downloads"), [rowGo(t("downloaded_music"), `${count("songs", 312)} · ${dec("2.1")} GB`, "go", "descargas"), rowPick(t("st_quality"), t("st_quality_note"), "dlq", { info: "st_quality_body" }), rowSwitch(t("st_metered"), t("st_metered_note"), "metered"), rowGo(t("dl_convert"), t("st_convert_note"), "dialog", "convertir")]) + `<p class="foot">${t("st_foot")}</p>`;
});

settings("ajustes-letras", "set_lyrics", "set_lyrics_sub", () => group(t("ly_search_online"), [rowSwitch(t("ly_lrclib"), t("ly_lrclib_note"), "lrclib", { info: "ly_lrclib_body" }), S.sources.some(s => s.kind === "tidal") ? rowSwitch(t("ly_tidal"), t("ly_tidal_note"), "lyrtidal") : row(t("ly_tidal"), t(S.nokeys ? "tidal_no_keys" : "ly_tidal_off"), `<span class="tag">${t("off")}</span>`)])
  + group(t("ly_order_title"), ["ly_order_1", "ly_order_2", "ly_order_3", "ly_order_4"].map((k, i) => `<div class="srow slim1"><i class="step1 num">${i + 1}</i><span class="tx"><b>${t(k)}</b></span></div>`)) + `<p class="hint">${t("ly_order_note")}</p>`
  + `<h2 class="glab">${t("ly_look")}</h2><div class="card lyrshow ${S.set.lyrsize}" aria-hidden="true">${LYRICS.slice(1, 4).map(([, l], i) => `<p data-lyric${i === 1 ? ` class="cur"` : ""}>${esc(l)}</p>`).join("")}</div>`
  + group("", [rowPick(t("ly_size"), t("ly_size_note"), "lyrsize"), rowGo(t("ly_saved"), t("ly_saved_n", 148, 6), "dialog", "letras-guardadas"), rowGo(t("ly_sync_hand"), t("ly_sync_where"), "info", "ly_how_body")]));
DIALOG["letras-guardadas"] = () => ({ title: t("ly_saved"), body: `<p>${t("ly_saved_body")}</p><div class="group">${row(t("ly_found_auto"), "", `<b class="num">148</b>`)}${row(t("ly_yours"), "", `<b class="num">6</b>`)}${row(t("ly_removed_n"), "", `<b class="num">3</b>`)}</div><p class="hint">${t("ly_again_body")}</p>`, ok: [t("ly_again_found"), "notedlg", "ly_again_done"] });

settings("ajustes-apariencia", "set_look", "look_sub", () => `<h2 class="glab">${t("theme")}</h2><div class="themes" role="radiogroup" aria-label="${esc(t("theme"))}">${["system", "light", "dark"].map(k => `<button class="theme t-${k}" role="radio" aria-checked="${S.theme === k}" ${act("theme", k)}><span class="shot" aria-hidden="true"><i></i><i></i><i></i></span><b>${t("c_theme_" + k)}</b><i class="radio"></i></button>`).join("")}</div>`
  + group("", [rowSwitch(t("cover_color"), t("cover_color_note"), "cover", { info: "cover_color_body" })])
  + `<h2 class="glab">${t("resting")}</h2><p class="hint">${t(S.set.cover ? "resting_note" : "resting_always")}</p><div class="swatches" role="radiogroup" aria-label="${esc(t("resting"))}" data-rove="x">${RESTING.map(([n, c], i) => `<button class="swatch" role="radio" aria-checked="${S.set.resting === i}" ${act("resting", i)}><i style="background:${c}"></i><b>${n}</b></button>`).join("")}</div>`
  + group("", [rowPick(t("language"), t("language_note"), "lang", { icon: "globe" }), row(t("transparency"), t("transparency_note"), `<span class="tag">${t(S.acrylic ? "on" : "off")}</span>`)]));

settings("ajustes-windows", "set_windows", "win_sub", () => group(t("w_startup"), [rowSwitch(t("w_autostart"), t("w_autostart_note"), "autostart"), S.set.autostart ? rowSwitch(t("w_starttray"), t("w_starttray_note"), "starttray") : "", rowPick(t("w_close"), t("w_close_note"), "closetray"), rowSwitch(t("dacopen"), t("dacopen_note"), "dacopen")])
  + group(t("w_files_title"), [rowGo(t("w_files"), t("w_files_note", S.fmt.size), "dialog", "archivos-asociados", { icon: "folder" }), row(t("w_menu"), t("w_menu_note"), `<span class="tag ok">${t("on")}</span>`)])
  + group(t("w_control"), [rowSwitch(t("w_media"), t("w_media_note"), "mediakeys"), rowGo(t("w_shortcuts"), t("w_shortcuts_note"), "dialog", "atajos", { icon: "keyboard" })]));

const FORMATS = [["FLAC", "ALAC", "APE", "WavPack", "WAV", "AIFF"], ["DSF", "DFF"], ["MP3", "AAC", "Ogg", "Opus"]];
DIALOG["archivos-asociados"] = () => ({ wide: true, title: t("w_files"), body: `<p>${t("w_files_body")}</p>${["fmt_lossless", "fmt_dsd", "fmt_lossy"].map((k, i) => `<h3 class="glab">${t(k)}</h3><div class="checks">${FORMATS[i].map(f => `<button class="check" role="checkbox" aria-checked="${S.fmt.has(f)}" ${act("fmt", f)}><i>${ic("check", 12)}</i>${f}</button>`).join("")}</div>`).join("")}`, ok: [t("w_files_open"), "notedlg", "w_files_opened"], cancel: t("close") });
const SHORTCUTS = [["sc_play", [["Space", "Espacio"], "sc_pp"], [["Ctrl", "→"], "next"], [["Ctrl", "←"], "previous"], [["Ctrl", "↑"], "sc_volup"], [["Ctrl", "↓"], "sc_voldown"], [["Ctrl", "M"], "mute"], [["Ctrl", "S"], "shuffle"]],
  ["sc_nav", [["Ctrl", "F"], "tab_search"], [["Alt", "←"], "back"], [["Alt", "→"], "forward"], [["Ctrl", "1–4"], "ui_tabs"], [["Ctrl", "P"], "tab_playing"], [["Ctrl", "J"], "ui_panel"], [["Ctrl", "O"], "st_open"], [["Ctrl", ","], "settings"], [["Esc"], "close"], [["Ctrl", "B"], "ui_slim"], [["Ctrl", "N"], "new_playlist"], [["F10"], "ui_menus"]],
  ["sc_lists", [["↑", "↓"], "sc_move"], [["Enter"], "sc_enter"], [["Ctrl", "A"], "sc_all"], [["Ctrl", "Space"], "sc_space"], [["Ctrl", "click"], "sc_click"], [["Shift", "click"], "sc_shift"], [["Alt", "↑"], "sc_reorder"], [["Del"], "sc_del"], [["Shift", "F10"], "sc_menu"], [["A–Z"], "ui_letter"], [["Shift", "←", "→"], "ui_colkeys"]]];
const keyName = k => ({ Space: t("key_space"), click: t("key_click"), Del: t("key_del"), Enter: t("key_enter"), Shift: t("key_shift") })[k] || k;
DIALOG.atajos = () => ({ wide: true, big: true, title: t("w_shortcuts"), body: `<div class="keys">${SHORTCUTS.map(([title, ...list]) => `<section><h3 class="glab">${t(title)}</h3>${list.map(([keys, what]) => `<p><span>${t(what)}</span><span class="kbds">${(keys[0] === "Space" ? ["Space"] : keys).map(k => `<kbd>${keyName(k)}</kbd>`).join("")}</span></p>`).join("")}</section>`).join("")}</div>`, ok: [t("close"), "closedialog"], cancel: null });

settings("ajustes-avanzado", "set_advanced", "adv_sub", () => (S.profile === "essential" && !S.advopen ? group(t("adv_engine"), [`<button class="srow go" ${act("advopen")} aria-expanded="false">${rowText(t("adv_show"), t("adv_folded_body"))}${ic("down", 16)}</button>`]) : group(t("adv_engine"), [row(t("ad_resample"), t("ad_resample_note"), `<span class="tag">soxr · ${t("ad_very_high")}</span>`, { info: "ad_resample_body" }), row(t("ad_filter"), t("ad_filter_note"), `<span class="tag">soxr · ${t("filter_fixed")}</span>`), row(t("ad_dsd"), t("ad_dsd_note"), `<span class="tag num">${dec("176.4")} kHz</span>`, { info: "ad_dsd_body" }), row(t("ad_volume"), t("ad_volume_note"), `<span class="tag">64 bit</span>`, { info: "ad_volume_body" })]))
  + `<h2 class="glab">${t("adv_now")}</h2>${engineStats()}` + group("", [rowGo(t("diagnostics"), t("diag_note"), "go", "diagnostico", { icon: "wave" }), rowGo(t("profile_title"), t("profile_" + S.profile), "dialog", "perfil", { icon: "user" })]));

/** Cómo va el motor en este momento. */
const engineStats = () => `<div class="card facts">${[["cuts", "0"], ["buffer", "98 %"], ["diag_cpu", dec("0.8") + " %"], ["diag_mem", "112 MB"]].map(([k, v]) => `<div><span>${t(k)}</span><b class="num">${v}</b></div>`).join("")}</div>`;
/** Cómo quedó abierta la salida. Sale de lo mismo que la ruta: en Compartido manda la frecuencia de Windows. */
const openedAs = () => {
  const p = snd(), o = output(), a = cur()?.a;
  if (o.kind === "dlna") return p.pcm ? "DLNA · WAV" : "DLNA";
  if (p.mode === "shared") return `WASAPI shared · ${MIXER_RATE * 1000} Hz · float 32 bit · 10 ms`;
  if (!a) return "WASAPI exclusive";
  const dop = sendsDop(), rate = a.badge === "DSD" ? dop && a.q === "DSD128" ? 352800 : 176400 : a.badge === "MP3" ? 44100 : Math.round(a.q.split("/")[1] * 1000);
  return `WASAPI exclusive · ${rate} Hz · ${a.badge === "MP3" && o.kind === "usb" ? 32 : 24} bit${dop ? " · DoP" : ""} · 30 ms`;
};
const reportLines = () => {
  const p = signalPath(), o = output(), c = cur();
  return [`Nimbeat 1.0.0 · Windows 11 24H2 (26100)`, `${t("output")}: ${outName(o)} · ${kindOf(o)}`, `${t("mode")}: ${openedAs()}`,
    ...(c ? [`${t("file")}: ${quality(c.a)}`, ...p.steps.map((s, i) => `${i + 1}. ${t("step_" + s.k)}: ${s.v}`), `${t("level")}: ${p.title}`] : [t("nothing_playing")]), `${t("cuts")}: 0 · ${t("buffer")}: 98 %`];
};
const LOG = () => [["21:31:04", "output", openedAs()], ...(cur() ? [["21:31:04", "track", `${cur().a.t}/${String(cur().i + 1).padStart(2, "0")}.${cur().a.fmt.toLowerCase()}`]] : []), ["21:29:50", "scan", "Dropbox +3 ~0 -0"], ["21:12:18", "device", "FiiO Q11 connected"], ["21:12:02", "app", "start 1.4 s"]];
PAGES.diagnostico = () => settingsPage("ajustes-avanzado", t("diagnostics"), t("diag_sub"), `${engineStats()}
<h2 class="glab">${t("diag_report")}</h2><pre class="card mono">${esc(reportLines().join("\n"))}</pre><p class="hint">${t("diag_report_body")}</p>
${group2(t("diag_log"), link(t(S.logopen ? "diag_hide" : "diag_show"), "logopen"))}<pre class="card mono">${esc(LOG().slice(0, S.logopen ? 9 : 2).map(([at, what, text]) => `${at}  ${what.padEnd(8)}${text}`).join("\n"))}</pre>${S.logopen ? "" : `<p class="hint">${t("diag_events", 214)}</p>`}`, btn(t("diag_copy"), "note", "diag_copied", { kind: "sec small", icon: "copies" }) + btn(t("diag_save"), "note", "diag_saved", { kind: "sec small", icon: "download" }), ["ajustes-avanzado", t("set_advanced")]);

settings("ajustes-acerca", "set_about", "about_sub", () => `<div class="card about">${mark(72)}<div class="tx"><b>Nimbeat</b><span class="num">${t("version_x", "1.0.0")}</span><p>${t("about_body")}</p></div></div>${S.set.update ? banner("ok", "download", t("upd_ready", "1.1.0"), t("upd_ready_body"), btn(t("upd_see"), "dialog", "version-nueva", { kind: "small" })) : `<p class="hint">${ic("check", 14)} ${t("upd_none")}</p>`}`
  + group("", [rowGo(t("upd_check"), t("upd_check_note"), "checkupdate", undefined, { icon: "refresh" }), rowGo(t("ab_licenses"), t("ab_licenses_note"), "go", "licencias", { icon: "text" }), rowGo(t("ab_setup"), t("ab_setup_note"), "setup", 1, { icon: "star" }), rowGo(t("ab_code"), "github.com/sp0ts/Nimbeat", "note", "opens_browser", { icon: "external" })]) + (S.set.update ? `<h2 class="glab">${t("ab_whatsnew", "1.1.0")}</h2><div class="card news"><ul>${[1, 2, 3].map(n => `<li>${t("upd_n" + n)}</li>`).join("")}</ul></div>` : ""));
DIALOG["version-nueva"] = () => ({ wide: true, title: t("upd_ready", "1.1.0"), body: `<p>${t("upd_size", "48")}</p><h3>${t("upd_whats")}</h3><ul><li>${t("upd_n1")}</li><li>${t("upd_n2")}</li><li>${t("upd_n3")}</li></ul><p class="hint">${t("upd_keep_data")}</p>`, ok: [t("upd_install"), "notedlg", "upd_installing"], cancel: t("not_now") });
const LICENSES = [["FFmpeg", "lic_ffmpeg"], ["soxr", "lic_soxr"], ["Opus", "lic_opus"], ["Aurora", "lic_aurora"], ["WinUI 3 · Windows App SDK", "lic_winui"], ["SQLite", "lic_sqlite"], ["Hanken Grotesk · JetBrains Mono", "lic_fonts"]];
PAGES.licencias = () => settingsPage("ajustes-acerca", t("ab_licenses"), t("lic_sub"), columns(t("ab_licenses"), [[t("lic_part"), "minmax(200px,1fr)"], [t("lic_license"), "minmax(130px,.9fr)"], [t("lic_use"), "minmax(160px,1.6fr)"]], LICENSES.map(([n, k]) => { const [license, ...use] = t(k).split(". "); return [`<b class="cut">${esc(n)}</b>`, `<span>${license.replace(/\.$/, "")}</span>`, `<span class="wrap">${use.join(". ") || "–"}</span>`]; }), { cls: "tall" }), "", ["ajustes-acerca", t("set_about")]);
