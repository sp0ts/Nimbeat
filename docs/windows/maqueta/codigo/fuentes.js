// Fuentes: la lista con su estado, agregar, conectar, administrar y quitar cada una.

const KINDS = {
  pc: { icon: "folder", name: "k_pc", note: "add_pc_note" }, dropbox: { icon: "cloud", name: "Dropbox", note: "add_dropbox_note" }, tidal: { icon: "wave", name: "Tidal", note: "add_tidal_note" },
  subsonic: { icon: "server", name: "Navidrome / Subsonic", note: "add_subsonic_note", hint: "http://192.168.1.10:4533", help: "help_subsonic" }, jellyfin: { icon: "server", name: "Jellyfin", note: "add_jellyfin_note", hint: "http://192.168.1.10:8096", help: "help_jellyfin" }, plex: { icon: "server", name: "Plex", note: "add_plex_note" },
  smb: { icon: "drive", name: "SMB", note: "add_smb_note", hint: "\\\\192.168.1.10\\Musica", help: "help_smb" }, sftp: { icon: "lock", name: "SFTP", note: "add_sftp_note", hint: "sftp://192.168.1.10/srv/musica", help: "help_sftp" },
  ftp: { icon: "drive", name: "FTP", note: "add_ftp_note", hint: "ftp://192.168.1.10/musica", help: "help_ftp" }, webdav: { icon: "globe", name: "WebDAV", note: "add_webdav_note", hint: "https://nube.casa/remote.php/dav/musica", help: "help_webdav" },
};
const kindName = k => TX[KINDS[k].name] ? t(KINDS[k].name) : KINDS[k].name;
const DIALOG_OF = { pc: "conectar-carpeta", dropbox: "conectar-dropbox", subsonic: "conectar-navidrome", jellyfin: "conectar-jellyfin", plex: "conectar-plex", smb: "conectar-smb", sftp: "conectar-sftp", ftp: "conectar-ftp", webdav: "conectar-webdav", tidal: "conectar-tidal" };
const kindGroup = k => ["dropbox", "tidal"].includes(k) ? t("kind_cloud") : ["subsonic", "jellyfin", "plex"].includes(k) ? t("kind_server") : k === "pc" ? t("k_pc") : t("kind_network");

function sourceState(s) {
  if (offline(s.id)) return ["warn", t("st_offline", 18), 1];
  if (signedOut(s.id)) return ["bad", t("sign_in_again"), 2];
  if (S.tload && s.kind === "tidal") return S.tload.paused ? ["warn", t("td_paused_short"), 1] : ["scan", t("updating_pct", loadPct()), 0];
  if (S.demo === "loading" && s.id === "nas" || s.busy) return ["scan", t("updating_pct", 62), 0];
  return ["ok", { dropbox: t("synced_min", 5), smb: t("updated_today", "09:12"), pc: t("watching"), tidal: t("synced_min", 12), jellyfin: t("server_ok") }[s.kind] || t("synced_min", 1), 0];
}

PAGES.fuentes = () => {
  const list = [...S.sources].sort((a, b) => sourceState(b)[2] - sourceState(a)[2]);
  if (S.demo === "empty" || !list.length) return titled(t("sources"), t("src_none_yet"), emptyLibrary());
  const scan = S.demo === "loading" ? "nas" : "", place = room() >= 800;
  return titled(t("sources"), t("src_counts", total(), sharedCount()), `${S.demo === "error" ? dropboxBanner() + nasBanner() : ""}<div class="card srccloud">${cloud("full", { names: true, scan })}<div class="tx"><b class="num">${count("songs", total())}</b><p>${t("overlap_note")}</p>${scan ? `<span class="scanline"><b>${t("status_updating", "NAS", 62)}</b><span class="num">${t("reading_n", 801, 1292)}</span><span class="load"><i style="width:62%"></i></span></span>` : ""}</div></div>
<div class="dt k-src${place ? "" : " noplace"}" role="group" aria-label="${esc(t("sources"))}"><div class="dth"><span class="d1"></span><span>${t("ui_col_source")}</span><span>${t("ui_col_kind")}</span>${place ? `<span>${t("location")}</span>` : ""}<span class="nr">${t("songs")}</span><span>${t("ui_col_state")}</span><span></span></div>${list.map(s => { const [k, text] = sourceState(s); return `<button class="dr" ${act("go", "fuente", `data-id="${s.id}" data-ctx="source"`)}><span class="d1" style="color:${srcColor(s.id)}">${ic(KINDS[s.kind].icon, 18)}</span><b class="cut">${esc(s.name)}</b><span class="dc cut">${kindGroup(s.kind)}</span>${place ? `<span class="dc mono cut">${esc(s.at)}</span>` : ""}<span class="dc num nr">${num(s.n)}</span><span class="dc st1"><i class="st ${k}"></i><span class="cut">${text}</span></span>${ic("chev", 14)}</button>`; }).join("")}</div>
<h2 class="glab">${t("src_more")}</h2><div class="kinds three names">${["pc", "dropbox", "tidal", "subsonic", "jellyfin", "plex", "smb", "sftp", "ftp", "webdav"].filter(k => k !== "tidal" || !list.some(s => s.kind === "tidal")).map(k => `<button class="kind" ${act("dialog", DIALOG_OF[k])}${k === "tidal" && S.nokeys ? " disabled" : ""}><span class="ico">${ic(KINDS[k].icon, 17)}</span><b class="cut">${kindName(k)}</b></button>`).join("")}</div>`,
  btn(t("ui_update"), "note", "updating_all", { kind: "sec small", icon: "refresh" }) + btn(t("add_source"), "dialog", "agregar-fuente", { icon: "plus", kind: "small" }));
};

const kindButton = k => { const off = k === "tidal" && S.nokeys; return `<button class="kind" ${act("dialog", DIALOG_OF[k])}${off ? " disabled" : ""}><span class="ico">${ic(KINDS[k].icon)}</span><span class="tx"><b>${kindName(k)}</b><span>${t(off ? "tidal_no_keys" : KINDS[k].note)}</span></span></button>`; };
DIALOG["agregar-fuente"] = () => ({ wide: true, big: true, title: t("add_source"), body: `<p>${t("add_intro")}</p>${[["this_pc", ["pc"]], ["kind_cloud_l", ["dropbox", "tidal"]], ["kind_servers", ["subsonic", "jellyfin", "plex"]], ["kind_networks", ["smb", "sftp", "ftp", "webdav"]]].map(([label, kinds]) => `<h3 class="glab">${t(label)}</h3><div class="kinds">${kinds.map(kindButton).join("")}</div>`).join("")}`, ok: null, cancel: t("cancel") });

/** Navidrome, Jellyfin y Plex se conectan distinto: primero se elige cuál. */
DIALOG["elegir-servidor"] = () => ({ title: t("server_pick"), body: `<div class="kinds one">${["subsonic", "jellyfin", "plex"].map(kindButton).join("")}</div>`, ok: null, cancel: t("cancel") });

// ---------------------------------------------------------------- una fuente

PAGES.fuente = ({ id }) => {
  const s = src(id) || S.sources[0], [k, state] = sourceState(s), tidal = s.kind === "tidal", server = ["subsonic", "jellyfin", "plex"].includes(s.kind), files = !tidal && !server;
  const own = owned().filter(a => a.src.includes(s.id)).sort((a, b) => a.added - b.added), mine = own.length ? own : byAdded().slice(4, 12), beside = room() >= 900, fact = (label, value) => `<div><span>${label}</span><b class="num">${value}</b></div>`;
  const top = `<div class="card facts">${fact(t("ui_col_state"), `<i class="st ${k}"></i>${state}`)}${fact(t("songs"), num(s.n))}${fact(t("lib_albumes"), num(Math.round(s.n / 11)))}${fact(t("src_last_new"), mine.length ? ago(mine[0].added) : "–")}</div>`;
  const latest = mine.length ? `<section><h2 class="glab">${t("src_latest")}</h2>${beside ? `<div class="stack">${mine.slice(0, 7).map(a => `<button class="dir" ${act("go", "album", `data-id="${a.id}"`)} data-ctx="album" data-id="${a.id}">${cv(a.id, 36, 4)}<span class="tx"><b>${esc(a.t)}</b><span>${esc(a.a)}</span></span></button>`).join("")}</div>` : `<div class="shelf" data-rove="grid">${mine.slice(0, 8).map(a => albumTile(a)).join("")}</div>`}</section>` : "";
  const problem = offline(id) ? nasBanner() : signedOut(id) ? dropboxBanner() : tidal && S.tload?.paused ? loadPaused() : tidal && S.demo === "error" ? tidalIssues() : "";
  const pickOf = (title, sub, key, info) => row(title, sub, picker(title, t(`src_${key}_${s[key]}`), "elegir-fuente", `data-p='${JSON.stringify({ key, id: s.id })}'`), { info });
  const body = tidal ? group("", [rowPick(t("tq_title"), t("tq_note"), "tquality", { info: "tq_body" }), rowGo(t("tw_title"), t("tw_note"), "dialog", "que-entra"), rowPick(t("tf_title"), t("tf_note"), "tfollow", { info: "tf_body" }), rowPick(t("to_title"), t("to_note"), "townd", { info: "to_body" })]) + group("", [rowGo(t("t2_title"), t("t2_note"), "dialog", "dos-direcciones"), rowGo(t("ts_offline"), t("ts_offline_note"), "info", "ts_offline_body"), rowGo(t("account"), t(S.tidalcode ? "account_code" : "account_note"), "dialog", "cuenta-tidal", { icon: "user" })]) + `<p class="foot">${t("tidal_unofficial")}</p>`
    : group("", [rowGo(t("name"), esc(s.name), "dialog", "nombre-fuente", { more: `data-id="${s.id}"` }), files ? pickOf(t("organize"), t("organize_note"), "organize", "organize_body") : "", files ? pickOf(t("covers"), t("covers_note"), "cover", "covers_body") : "", rowGo(t(server ? "address" : s.kind === "dropbox" || s.kind === "pc" ? "folder" : "location"), `<span class="mono">${esc(s.at)}</span>`, "dialog", s.kind === "pc" || s.kind === "dropbox" ? "elegir-carpeta" : "ubicacion", { more: `data-id="${s.id}"` }), s.kind === "pc" || s.kind === "dropbox" ? "" : rowGo(t("change_login"), t("signed_as", esc(s.user || "ana")), "dialog", DIALOG_OF[s.kind], { more: `data-id="${s.id}"` }), s.kind === "sftp" ? row(t("fingerprint"), `<span class="mono">SHA256:u7Vq…R2kE</span>`, `<span class="tag ok">${t("trusted")}</span>`) : ""]) + (server ? `<p class="foot">${t("server_note")}</p>` : `<p class="foot">${t("options_note")}</p>`);
  return titled(esc(s.name), [...new Set([kindName(s.kind), kindGroup(s.kind)])].join(" · "), `${problem}${top}<div class="dwith${beside ? " beside" : ""}"><div>${body}${group("", [rowGo(t("remove_source", esc(s.name)), t("remove_source_note"), "dialog", "quitar-fuente", { danger: true, icon: "trash", more: `data-id="${s.id}"` })])}</div><div class="dextra one">${latest}</div></div>`,
    btn(t("see_in_library"), "filter", s.id, { kind: "sec small", icon: "lib" }) + (s.kind === "pc" || tidal || s.kind === "dropbox" ? "" : btn(t("test"), "test", s.id, { kind: "sec small" })) + btn(t("update_now"), "update", s.id, { kind: "sec small", icon: "refresh" }), ["fuentes", t("sources")]);
};
FLY["elegir-fuente"] = ({ key, id }) => ({ items: { organize: ["tags", "folders"], cover: ["folder", "embedded"] }[key].map(v => ({ t: t(`src_${key}_${v}`), sub: t(`src_${key}_${v}_note`), a: "setsource", v, more: `data-k="${key}" data-id="${id}"`, on: src(id)[key] === v })) });

DIALOG["quitar-fuente"] = ({ id }) => ({ title: t("remove_ask", esc(src(id).name)), body: `<p>${t("remove_body", esc(src(id).name))}</p>`, ok: [t("remove"), "removesource", id], danger: true });
DIALOG["nombre-fuente"] = ({ id }) => ({ title: t("rename"), body: field("srcname", t("name"), S.form.srcname ?? src(id).name) + `<p class="hint">${t("name_body")}</p>`, ok: [t("save"), "renamesource", id] });
DIALOG.ubicacion = ({ id }) => ({ title: t("location"), body: `<p class="mono boxed">${esc(src(id).at)}</p><p>${t("location_body")}</p>`, ok: [t("change_login"), "dialog", DIALOG_OF[src(id).kind]] });
DIALOG["que-entra"] = () => ({ title: t("tw_title"), body: `<p>${t("tw_body")}</p><div class="group">${row(t("tw_songs"), "", `<b class="num">312</b>`)}${row(t("tw_albums"), "", `<b class="num">14</b>`)}${row(t("tw_artists"), "", `<b class="num">22</b>`)}${row(t("tw_playlists"), t("tw_playlists_note"), `<b class="num">5</b>`)}</div>`, ok: [t("done"), "closedialog"], cancel: null });
DIALOG["dos-direcciones"] = () => ({ wide: true, title: t("t2_title"), body: `<p>${t("t2_body")}</p><div class="group">${[["→", "Un vestido y un amor", "t2_liked", "21:40"], ["←", "Clara Vidal", "td_following", "20:12"], ["→", "Fuerza natural", "t2_unliked", "18:05"]].map(([d, n, k, at]) => `<div class="srow"><b class="dirn">${d}</b>${rowText(esc(n), t(k))}<span class="num">${at}</span></div>`).join("")}</div><p class="hint">${t("t2_legend")}</p>`, ok: [t("done"), "closedialog"], cancel: null });
DIALOG["cuenta-tidal"] = () => ({ title: t("account"), body: `<p>${t(S.tidalcode ? "account_code_body" : "account_body")}</p>`, ok: [t("sign_out"), "notedlg", "signed_out_done"], danger: true, extra: S.tidalcode ? [t("account_upgrade"), "dialog", "conectar-tidal-web"] : null });
DIALOG["tidal-no-sincronizado"] = () => ({ wide: true, title: t("ts_not_synced", TIDAL_ISSUES.length), body: `<p>${t("ts_incomplete")}</p><div class="group">${TIDAL_ISSUES.map(([k, name, why]) => row(esc(name), `${t(k)} · ${t(why)}`)).join("")}</div>`, ok: [t("close"), "closedialog"], cancel: null });
DIALOG["calidad-tidal"] = () => ({ title: t("td_quality"), body: `<p>${t("td_quality_body")}</p>` + radios("tquality", ["hires", "cd", "aac"], S.set.tquality), ok: [t("done"), "closedialog"], cancel: null });

// ---------------------------------------------------------------- conectar

const f = (id, label, hint = "", more = {}) => field(id, label, S.form[id] ?? "", { hint, bad: S.form.bad === id ? S.form.why : "", ...more });
const formError = () => S.form.error ? banner("bad", "info", t("cant_connect"), S.form.error, "", "alert") : "";
/** Los botones de un diálogo mientras se prueba la conexión. */
const connectOk = (label, a, v) => S.form.busy ? [`${t("connecting")}`, "none", "", true] : [label, a, v];

DIALOG["conectar-carpeta"] = () => ({ title: t("k_pc"), body: `<p>${t("pc_body")}</p>${browser([["Este PC", "This PC"], "C:"], [["Descargas", "Downloads"], ["Documentos", "Documents"], ["Música", "Music"], ["Videos", "Videos"]], 2)}<p class="hint">${t("songs_here", 640)}</p>`, ok: [t("use_folder"), "connect", "pc"], wide: true });
/** Un explorador de carpetas con la carpeta elegida marcada. */
const browser = (path, dirs, on) => S.form.up ? `<div class="browser"><div class="crumbs">${ib("up", t("folder_up"), "none", undefined, { kind: "plain small", size: 15, more: "disabled" })}<span class="mono">${esc(L(path[0]))}</span></div><div class="list">${[path[1] || "Musica", "Discos"].map(d => `<button ${act("browseup")}>${ic("drive", 17)}<span>${esc(L(d))}</span>${ic("chev", 15)}</button>`).join("")}</div></div>` : `<div class="browser"><div class="crumbs">${ib("up", t("folder_up"), "browseup", undefined, { kind: "plain small", size: 15 })}${path.map(p => `<span class="mono">${esc(L(p))}</span>`).join(ic("chev", 13))}</div><div class="list" role="radiogroup" aria-label="${esc(t("music_folder"))}" data-rove="y">${dirs.map((d, i) => `<button role="radio" aria-checked="${(S.form.dir ?? on) === i}" ${act("form", i, `data-k="dir" data-num="1"`)}>${ic("folder", 17)}<span>${esc(L(d))}</span>${(S.form.dir ?? on) === i ? ic("check", 16) : ""}</button>`).join("")}</div></div>`;
DIALOG["elegir-carpeta"] = ({ kind, id }) => {
  const k = kind || src(id)?.kind || "smb", server = MORE_SOURCES[k];
  return { wide: true, title: t("music_folder"), body: `<p>${t("music_folder_body")}</p>${browser(k === "dropbox" ? ["Dropbox"] : k === "pc" ? ["C:"] : [hostOf(S.form.addr || src(id)?.at || server.at)], [["Copias", "Backups"], ["Fotos", "Photos"], ["Musica", "Music"], ["Videos", "Videos"]], 2)}<p class="hint">${t("songs_here", server.n)}</p>`, ok: [t("use_folder"), id && !kind ? "notedlg" : "connect", id && !kind ? "folder_changed" : k] };
};
DIALOG["conectar-dropbox"] = () => S.form.wait ? { title: t("dropbox_title"), body: `<div class="waiting" role="status">${ic("external", 28)}<b>${t("dropbox_wait")}</b><p>${t("dropbox_wait_body")}</p></div>`, ok: [t("open_again"), "note", "opens_browser"] }
  : { title: t("dropbox_title"), body: `<p>${t("dropbox_body")}</p>${formError()}`, ok: [t("dropbox_open"), "formset", "wait"] };

const serverDialog = kind => ({ id } = {}) => {
  const k = KINDS[kind], http = (S.form.addr ?? "").startsWith("http://") && !/192\.168|\.casa|local/.test(S.form.addr);
  return { wide: true, title: id ? t("reconnect_x", src(id).name) : t("connect_x", k.name), body: `<p>${t(k.help)}</p>${f("addr", t("address"), k.hint, { icon: "server" })}${http ? `<p class="hint warnt">${ic("info", 14)} ${t("http_warn")}</p>` : ""}<div class="two">${f("user", t("user"), "", { icon: "user" })}${f("pass", t("password"), "", { type: "password", icon: "lock" })}</div>${formError()}${S.form.works ? banner("ok", "check", t("works"), `${k.name} · ${count("songs", MORE_SOURCES[kind].n)}`) : ""}`, ok: connectOk(t("connect"), "tryconnect", kind), extra: [t("test"), "tryconnect", kind, `data-test="1"`] };
};
DIALOG["conectar-navidrome"] = serverDialog("subsonic");
DIALOG["conectar-jellyfin"] = serverDialog("jellyfin");
DIALOG["conectar-plex"] = () => S.form.wait ? { wide: true, title: t("plex_pick"), body: `<div class="group radios" role="radiogroup" aria-label="${esc(t("plex_pick"))}" data-rove="y">${[["Plex · Salón", "plex_home_net"], ["Plex · Oficina", "plex_net"]].map(([n, k], i) => `<button class="opt" role="radio" aria-checked="${(S.form.dir || 0) === i}" ${act("form", i, `data-k="dir" data-num="1"`)}>${ic("server")}<span class="tx"><b>${esc(n)}</b><span>${t(k)}</span></span><i class="radio"></i></button>`).join("")}</div><p class="hint">${t("plex_order")}</p>`, ok: [t("connect"), "connect", "plex"] }
  : { title: t("connect_x", "Plex"), body: `<p>${t("help_plex")}</p><div class="code"><span>${t("plex_code")}</span><b class="mono">K7QF</b></div>${formError()}`, ok: [t("plex_open"), "formset", "wait"] };
const networkDialog = kind => ({ id } = {}) => ({ wide: true, title: id ? t("reconnect_x", src(id).name) : t("connect_network"), body: `${id ? "" : segment(t("protocol"), ["smb", "sftp", "ftp", "webdav"].map(k => [DIALOG_OF[k], KINDS[k].name]), DIALOG_OF[kind], "dialog")}<p>${t(KINDS[kind].help)}</p>${f("addr", t("address"), KINDS[kind].hint, { icon: "server" })}<div class="two">${f("user", t(kind === "smb" ? "user_domain" : "user"), t(kind === "sftp" ? "required" : "optional"), { icon: "user" })}${f("pass", t("password"), "", { type: "password", icon: "lock" })}</div>${formError()}`, ok: connectOk(t("test_pick"), "tryconnect", kind) });
["smb", "sftp", "ftp", "webdav"].forEach(k => { DIALOG[DIALOG_OF[k]] = networkDialog(k); });
/** El equipo de una dirección, sin el protocolo, el usuario, el puerto ni la carpeta. */
const hostOf = at => String(at || "").replace(/^\w+:\/\//, "").replace(/^\\\\/, "").split(/[\\/]/)[0].replace(/^.*@/, "").replace(/:\d+$/, "");
/** La huella de la primera vez y otra distinta, para el aviso de que cambió. */
const FINGERPRINT = "SHA256:u7VqL0m2x9Yt4Pz1Kd8sWf3Hb6NcJ5eQa7TgR2kE", OTHER_FINGERPRINT = "SHA256:Gx4nZc9Rw0Jp6Ty2Lh8mVe1Ks5BdQ3uFa7NoXr4iM";
DIALOG["huella-servidor"] = ({ changed }) => ({ wide: !!changed, title: t(changed ? "fp_changed" : "fp_title"), body: `<p>${t(changed ? "fp_changed_body" : "fp_body", esc(hostOf(S.form.addr || MORE_SOURCES.sftp.at)))}</p>${changed ? `<h3 class="glab">${t("fp_before")}</h3><p class="mono boxed">${FINGERPRINT}</p><h3 class="glab">${t("fp_now")}</h3><p class="mono boxed">${OTHER_FINGERPRINT}</p>` : `<p class="mono boxed">${FINGERPRINT}</p><p class="hint">${t("fp_hint")}</p>`}`, ok: changed ? [t("fp_forget"), "notedlg", "fp_forgotten"] : [t("fp_trust"), "dialog", "elegir-carpeta", `data-kind="sftp"`], danger: !!changed });

DIALOG["conectar-tidal"] = () => S.nokeys ? { title: t("connect_x", "Tidal"), body: banner("neutral", "info", t("tidal_no_keys"), t("tidal_no_keys_body")), ok: [t("got_it"), "closedialog"], cancel: null } : ({ wide: true, title: t("connect_x", "Tidal"), body: `<p>${t("tidal_body")}</p><div class="choices">${[["conectar-tidal-web", "tidal_web", "tidal_web_note", "globe"], ["conectar-tidal-codigo", "tidal_code", "tidal_code_note", "keyboard"]].map(([d, a, b, icon]) => `<button class="choice" ${act("dialog", d)}><span class="ico">${ic(icon)}</span><span class="tx"><b>${t(a)}</b><span>${t(b)}</span></span>${ic("chev", 16)}</button>`).join("")}</div><p class="hint">${t("tidal_unofficial")}</p>`, ok: null, cancel: t("cancel") });
/** La página de Tidal dentro de la ventana (D-132). En la app es un WebView2: aquí va un marcador neutro, que no imita la página. */
DIALOG["conectar-tidal-web"] = () => {
  const { step, missing } = S.form, code = link(t("tidal_web_code"), "dialog", "conectar-tidal-codigo", { icon: "chev" });
  const waiting = text => `<div class="webwait" role="status"><b>${text}</b><span class="load"><i style="width:45%"></i></span></div>`;
  const inside = missing ? "" : S.demo === "error" ? banner("bad", "globe", t("tidal_web_blocked"), t("tidal_web_blocked_body"), link(t("retry"), "retry"), "alert")
    : step === "connecting" ? waiting(t("tidal_web_connecting")) : S.demo === "loading" || step === "loading" ? waiting(t("tidal_web_loading"))
    : `<div class="webpage"><b class="webname">Tidal</b><p>${t("tidal_web_here")}</p><p class="hint">${t("tidal_web_here_body")}</p>${btn(t("tidal_web_go"), "tidalweb", "connecting", { kind: "sec small" })}</div>`;
  return { wide: true, big: !missing, title: t("connect_x", "Tidal"), body: missing ? banner("warn", "info", t("tidal_web_missing"), t("tidal_web_missing_body")) + `<div class="linkrow">${link(t("tidal_web_install"), "note", "opens_browser", { icon: "external" })}</div>`
    : `<p>${t("tidal_web_sub")}</p><div class="webview">${inside}</div>${step === "connecting" ? "" : `<div class="linkrow">${code}</div>`}`, ok: missing ? [t("tidal_code"), "dialog", "conectar-tidal-codigo"] : null };
};
DIALOG["conectar-tidal-codigo"] = () => ({ title: t("tidal_code"), body: `<p>${t("tidal_code_body")}</p><div class="code"><span class="mono">link.tidal.com</span><b class="mono">BKZDR</b></div><p class="hint" role="status"><i class="st scan"></i> ${t("tidal_code_wait", "4:52")}</p>`, ok: [t("open_link"), "note", "opens_browser"] });
