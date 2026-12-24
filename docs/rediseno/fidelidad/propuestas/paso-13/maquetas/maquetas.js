/* Maquetas del paso 13. Cada pantalla es una entrada de M; index.html las muestra todas en claro y oscuro,
   ?s=<id>&t=light|dark muestra una sola y ?g=<prefijo> un grupo. */
Object.assign(IC,{up:'<path d="M6 15l6-6 6 6"/>',edit:'<path d="M4 20h4L19 9a2.8 2.8 0 0 0-4-4L4 16zM13.5 6.5l4 4"/>',sort:'<path d="M4 7h10M4 12h7M4 17h4M17 5v14M14 16l3 3 3-3"/>',
 image:'<path d="M5 4h14a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z"/><path d="M7.4 9a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0"/><path d="M20 16l-5-5-9 9"/>',
 minus:'<path d="M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0"/><path d="M8 12h8"/>',net:'<path d="M3 6a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2zM12 15v3M6 20h12M12 20h.01"/>',
 note:'<path d="M4.2 17.5a2.8 2.8 0 1 0 5.6 0a2.8 2.8 0 1 0 -5.6 0"/><path d="M14.2 15.5a2.8 2.8 0 1 0 5.6 0a2.8 2.8 0 1 0 -5.6 0"/><path d="M9.8 17.5V6l10-2v11.5"/>'});

/* ---------- piezas ---------- */
const T=t=>`<h3 class="t">${t}</h3>`, P=(t,x="")=>`<p class="sub" style="margin:0;${x}">${t}</p>`;
const back=(t,s="",r="")=>hdr(t,s,r,true);
const F=(icon,val,ph,o={})=>`<label class="field${o.on?" on":""}${o.pw&&val?" pw":""}">${icon?ic(icon,18):""}<input type="${o.pw?"password":"text"}" value="${esc(val)}" placeholder="${esc(ph)}" aria-label="${esc(o.a||ph)}">${o.x?`<button class="ib plain" aria-label="Clear">${ic("x",18)}</button>`:""}</label>`;
const tabs=(l,i,a)=>`<div class="tabs" role="radiogroup" aria-label="${a}">${l.map((p,k)=>`<button role="radio" aria-selected="${k===i}">${p}</button>`).join("")}</div>`;
const B=(t,o={})=>`<button class="btn${o.sec?" sec":""}${o.sm?" sm":""}${o.off?" off":""}${o.f?" f1":""}"${o.off?" disabled":""}>${o.i?ic(o.i,o.sm?16:18):""}${t}</button>`;
const two=(a,b)=>`<div class="row" style="gap:8px">${a}${b}</div>`;
const lnk=(t,x="")=>`<button class="lnk" style="${x}">${t}</button>`;
const stat=(k,t)=>`<span class="status ${k}"><i aria-hidden="true"></i>${t}</span>`;
const radio=(t,d,on,r="")=>`<button class="opt" role="radio" aria-checked="${!!on}" style="padding:4px 0"><span class="tx"><b>${t}</b>${d?`<span>${d}</span>`:""}</span>${r?`<span class="sub num">${r}</span>`:""}<span class="radio"></span></button>`;
const sw=(t,d,on)=>`<button class="opt" role="switch" aria-checked="${!!on}"><span class="tx"><b>${t}</b>${d?`<span>${d}</span>`:""}</span><span class="tog"></span></button>`;
const opt=(icon,t,d,end="chev")=>`<button class="opt">${icon?`<span class="ico">${ic(icon,18)}</span>`:""}<span class="tx"><b>${t}</b>${d?`<span>${d}</span>`:""}</span>${end?ic(end,18):""}</button>`;
const li=(lead,t,d,end="",x="")=>`<div class="li" style="${x}">${lead}<span class="tx"><b>${t}</b>${d?`<span class="num">${d}</span>`:""}</span>${end}</div>`;
const chev=()=>ic("chev",18), tick=(on,k="")=>`<span class="tick ${on?"on":""} ${k}">${on?ic("check",15):""}</span>`;
const dot=(id,s=12)=>`<span class="dot" style="width:${s}px;height:${s}px;border-radius:${s/2}px;background:${st.dark?S(id).cd:S(id).c}"></span>`;
const glab=(t,x="")=>`<span class="glab" style="margin-bottom:0;${x}">${t.toUpperCase()}</span>`;
const keyb=()=>`<div class="kb" aria-hidden="true">${["qwertyuiop","asdfghjkl"].map(r=>`<div>${[...r].map(c=>`<i>${c}</i>`).join("")}</div>`).join("")}<div><i class="w">⇧</i>${[..."zxcvbnm"].map(c=>`<i>${c}</i>`).join("")}<i class="w">⌫</i></div><div><i class="w">123</i><i>,</i><i class="s"></i><i>.</i><i class="w">⏎</i></div></div>`;
const mosaic=(c,s,r=16)=>`<span class="cv" style="width:${s}px;height:${s}px;border-radius:${r}px;display:grid;grid-template-columns:1fr 1fr">${c.map(k=>`<span style="display:block;aspect-ratio:1">${svgc(k)}</span>`).join("")}</span>`;
const missing=s=>`<span style="width:${s}px;height:${s}px;border-radius:12px;border:1.5px dashed var(--mut);display:flex;align-items:center;justify-content:center;flex-shrink:0;color:var(--mut)">${ic("note",18)}</span>`;
const M={};
const src=()=>V.sources(), alb=()=>V.album({id:"animal"}), pl=(id="rock")=>()=>V.playlist({id});
const player=()=>{st.panel="queue";return playerHTML()};

/* ---------- 1 · Tidal ---------- */
const TID={tab:"you",bg:()=>{const all=NB.SRC;NB.SRC=all.filter(s=>s.id!=="tidal");const h=V.sources().replace("4,318","3,908");NB.SRC=all;return h}};
M.tidal={...TID,l:"Hoja: elegir cómo entrar",sheet:()=>T("Connect Tidal")+P("You sign in on Tidal's page: Nimbeat never sees your password. You need an active subscription.")+B("Sign in on the web")+B("Use a code instead",{sec:1})+P("On the web you get up to Hi-Res. With a code, the top quality is CD quality.")};
const webp=(top,mid)=>`${back("Connect Tidal","Nimbeat doesn't see your password")}${top}${mid}`;
const web=(t=104)=>`<div class="web" style="top:${t}px"><span>Tidal's own sign-in page<br><span class="mut" style="padding:0;background:none;font-weight:500">takes all this space</span></span></div>`;
M.tidal_web={full:()=>webp(`<div style="margin-top:-8px">${lnk("Not loading? Connect with a code")}</div>`,web(112)),l:"Página web: sin menú ni mini"};
M.tidal_block={full:()=>webp(banner("warn","info","Couldn't load login.tidal.com","If you use a VPN or an ad blocker, turn it off and try again."),`<div style="margin-top:-8px">${lnk("Not loading? Connect with a code")}</div>`+web(196)),l:"La página no carga"};
M.tidal_wait={full:()=>webp("",`<div class="empty" style="margin:auto 0">${stat("scan","Connecting to your Tidal account…")}</div>`),l:"Volviendo de la página"};
const code=(mid,foot)=>T("Connect with a code")+P("Open the link in any browser (on your computer too), sign in and confirm this code. With this method the top quality is CD quality.")+mid+foot+lnk("Back to web sign-in","align-self:center");
M.tidal_code={...TID,l:"Hoja: con código",sheet:()=>code(`<div class="card col" style="gap:6px;align-items:center;padding:16px"><span class="code">ABCDE</span><span class="sub">link.tidal.com</span></div><span style="align-self:center">${stat("scan","Waiting for confirmation…")}</span>`,B("Open link",{i:"globe"})+B("Copy code",{sec:1}))};
M.tidal_code_load={...TID,l:"Pidiendo el código",sheet:()=>code(`<div class="card col" style="gap:10px;align-items:center;padding:18px">${sk("150px",30,10)}${sk("110px",12,6)}</div>`,B("Open link",{i:"globe",off:1})+B("Copy code",{sec:1,off:1}))};
M.tidal_code_err={...TID,l:"El código venció o falló",sheet:()=>code(banner("bad","info","Couldn't connect","The code expired."),B("Get another code",{i:"refresh"}))};

/* ---------- 2 · servidor ---------- */
const SK=["Navidrome / Subsonic","Jellyfin","Plex"];
const SH1=["Navidrome, Airsonic, Gonic, Ampache or any Subsonic-compatible server. The address is the same one you open in the browser.","Your Jellyfin address (the one you open in the browser) and your user.","You sign in on Plex's page with your account; Nimbeat doesn't see your password. Then you pick the server."];
const stabs=i=>`<div class="tabs" role="radiogroup">${SK.map((p,k)=>`<button role="radio" aria-selected="${k===i}" style="padding:0 10px">${p}</button>`).join("")}</div>`;
const srvF=(o={})=>{const k=o.k||0,v=o.v||["","",""];return(o.re?"":stabs(k))+P(SH1[k])+F("server",v[0],`Address · http://192.168.1.10:${k?8096:4533}`,{a:"Address",on:o.on===0})+(o.http?P("This address isn't encrypted (http). If the server is on the internet, use https.","color:var(--warn);padding:0 6px"):"")+F("user",v[1],"User",{on:o.on===1})+F("lock",v[2],"Password",{pw:1,on:o.on===2})+(o.st||"")+two(B("Test",{sec:1,f:1,off:o.dis}),B("Connect",{f:1,off:o.dis}))};
const srv=(l,o={})=>({tab:"you",bg:src,l,kb:o.kb,scroll:o.scroll,sheet:()=>T(o.re?"Reconnect Navidrome":"Connect a server")+srvF(o)});
const FULL=["http://music.home:4533","listener","example12"];
M.srv=srv("Opción A · hoja (recomendada)",{dis:1});
M.srv_b={tab:"you",l:"Opción B · página",bg:()=>back("Connect a server","Sources")+`<div class="col">${srvF({dis:1})}</div>`};
M.srv_ok=srv("Test: funciona",{v:FULL,st:banner("ok","check","Works: Navidrome 0.54","Home music")});
M.srv_bad=srv("Clave rechazada",{v:FULL,st:banner("bad","info","Invalid user or password","")});
M.srv_busy=srv("Conectando",{v:FULL,dis:1,st:stat("scan","Connecting…")});
M.srv_http=srv("http en internet",{k:1,v:["http://music.example.com:8096","listener","example12"],http:1});
M.srv_kb=srv("Teclado abierto",{v:["http://music.home:4533","listener","exam"],on:2,kb:1,scroll:9999});
M.srv_re=srv("Volver a conectar",{re:1,v:["http://music.home:4533","listener",""],dis:0,on:2});

/* ---------- 3 · Plex ---------- */
const plex=(l,f)=>({tab:"you",bg:src,l,sheet:()=>T("Connect a server")+stabs(2)+f()});
M.plex=plex("Antes de entrar",()=>P(SH1[2])+B("Sign in to Plex",{i:"globe"}));
M.plex_pin=plex("Esperando que confirmes",()=>P("Plex's page opened. Sign in and accept; this screen continues on its own.")+`<div class="card col" style="gap:4px;align-items:center;padding:16px"><span class="code">4F7K</span></div><span style="align-self:center">${stat("scan","Confirm on Plex")}</span>`+two(B("Cancel",{sec:1,f:1}),B("Open again",{f:1})));
const plrow=(t,d,x="")=>`<button class="card row" style="gap:12px;padding:12px;text-align:left"><span class="ico">${ic("server",18)}</span><span class="col f1" style="gap:1px"><b>${t}</b><span class="sub">${d}</span></span>${x||chev()}</button>`;
M.plex_pick=plex("Elegir el servidor",()=>glab("Pick the server")+P("The home address is tried first, then the internet one.")+plrow("Living room NAS","At home and over the internet")+plrow("Studio","Over the internet"));
M.plex_busy=plex("Conectando / no responde",()=>banner("bad","info","Studio isn't answering at any of its addresses.","")+glab("Pick the server")+P("The home address is tried first, then the internet one.")+plrow("Living room NAS",`<span class="status scan" style="font-size:12.5px"><i></i>Connecting to Living room NAS…</span>`," ")+plrow("Studio","Over the internet").replace("card row","card row off"));
M.plex_none=plex("Sin servidores / tiempo agotado",()=>banner("warn","info","Your Plex account has no servers.","")+P(SH1[2])+B("Sign in to Plex",{i:"globe"}));

/* ---------- 4 · carpeta de red ---------- */
const NK=["SMB","SFTP","FTP","WebDAV"],NH=["A shared folder on Windows, macOS or a NAS (Synology, QNAP…). The address has the computer and the shared folder. To sign in as a guest, leave the user empty.","Over SSH, on a NAS, a Linux PC or a server. The first time, the server's fingerprint is remembered; if it changes, Nimbeat doesn't send the password.","FTP or FTPS (ftps://). Without a user it signs in as anonymous.","Nextcloud, ownCloud, a NAS or another WebDAV server. Use https if the server is on the internet."],NP=["\\\\192.168.1.10\\Music","sftp://192.168.1.10/home/user/Music","ftp://192.168.1.10/Music","https://cloud.home/remote.php/dav/files/user/Music"];
const net=(l,o={})=>({tab:"you",bg:src,l,kb:o.kb,scroll:o.scroll,sheet:()=>{const k=o.k||0,v=o.v||["","",""];return T(o.re?"Reconnect NAS":"Network folder")+(o.re?"":tabs(NK,k,"Protocol"))+P(NH[k])+F("net",v[0],NP[k],{a:"Address",on:o.on===0})+(o.http?P("This address isn't encrypted (http). If the server is on the internet, use https.","color:var(--warn);padding:0 6px"):"")+F("user",v[1],k?"User":"User (or DOMAIN\\user)",{on:o.on===1})+F("lock",v[2],"Password",{pw:1,on:o.on===2})+(o.st||"")+B("Test and pick folder",{off:o.dis})}});
const NV=["\\\\nas.local\\music","listener","example12"];
M.net=net("Hoja: dónde está",{dis:1});
M.net_busy=net("Leyendo",{v:NV,dis:1,st:stat("scan","Reading the folder…")});
M.net_err=net("El equipo no responde",{v:NV,st:banner("bad","info","The server isn't answering. Is it on and on the same network?","")});
M.net_dav=net("WebDAV sin cifrar",{k:3,v:["http://files.example.com/dav/Music","listener","example12"],http:1});
M.net_kb=net("Teclado abierto",{k:1,v:["sftp://nas.local/music","lis",""],on:1,kb:1,scroll:9999});
M.net_re=net("Volver a conectar",{re:1,v:["\\\\nas.local\\music","listener",""],on:2});

/* ---------- 5 · elegir la carpeta ---------- */
const pick=(l,o)=>({tab:"you",bg:src,l,long:1,sheet:()=>T("Music folder")+P(o.sub)+`<div class="card row" style="gap:10px;padding:8px 12px 8px 8px"><button class="ib plain${o.root?" off":""}" aria-label="Up">${ic("up")}</button><span class="col f1" style="gap:0"><b style="word-break:break-word;font-size:14.5px">${o.path}</b>${o.n?`<span class="sub num">${o.n} songs right here (plus those in subfolders)</span>`:""}</span></div>`+(o.body||`<div class="col" style="gap:0">${o.f.map(f=>opt("folder",f,"")).join("")}</div>`)+(o.key?P("Server fingerprint: SHA256:EXAMPLE0a1b2c3d4e5f6g7h8i9j","word-break:break-all;font-size:12px"):"")+`<div class="sfoot">${o.busy?`<span style="align-self:center">${stat("scan","Saving…")}</span>`:""}${o.sub===DS?two(B("Cancel",{sec:1,f:1}),B("Use this folder",{f:1})):B("Use this folder")}</div>`});
const NS="Pick the folder where your music is; its subfolders are read too.",DS="Dropbox · Listener · listener@example.com";
M.pick_net={...pick("Carpeta de red",{sub:NS,path:"smb://nas.local/music",n:12,f:["Albums","Charly García","Fito Páez","Miles Davis","Pescado Rabioso","Soda Stereo","Various"]})};
M.pick_db={...pick("Dropbox, al abrir",{sub:DS,path:"/ (all of Dropbox)",root:1,f:["Camera","Documents","Music","Projects","Work"]})};
M.pick_load={...pick("Leyendo",{sub:DS,path:"/Music",off:0,body:skList(6)})};
M.pick_err={...pick("No se pudo leer",{sub:DS,path:"/Music/Live",body:banner("bad","folder","Couldn't read the folder","No connection")})};
M.pick_none={...pick("SFTP, sin subcarpetas",{sub:NS,path:"sftp://nas.local/music/Live",n:48,key:1,f:[],body:P("No subfolders","padding:6px 0")})};

/* ---------- 6 · descargar ---------- */
const DQ=[["Maximum","The original file, untouched","≈ 1.2 GB"],["Medium","16-bit FLAC at 44.1 or 48 kHz: CD quality, no audible loss","≈ 310 MB"],["Low space","Opus 160 kbps: sounds almost the same and takes much less space","≈ 52 MB"]];
const dl=(l,o={})=>({tab:"lib",bg:o.bg||alb,l,sheet:()=>T(o.t||"Download album")+`<div class="col" style="gap:0" role="radiogroup">${DQ.map((q,i)=>radio(q[0],q[1],i===(o.q??0),o.calc?"":o.none?"—":(o.sz||[])[i]||q[2])).join("")}</div>`+(o.calc?stat("scan","Calculating…"):P(o.none?"Nothing left to download. · 10 already on the phone":(o.n||"2 songs to download · 8 already on the phone")+"<br>The size is approximate: the exact one is known when converting."))+(o.conv!=null?sw(o.convt,"They're in another quality. While they're redone, the existing one keeps playing.",o.conv):"")+B("Download",{i:"download",off:o.calc||(o.none&&!o.conv)})});
M.dl=dl("Hoja principal",{sz:["≈ 96 MB","≈ 24 MB","≈ 7 MB"]});
M.dl_conv=dl("Con otras ya descargadas",{t:"Download the playlist",bg:pl(),q:1,n:"34 songs to download · 8 already on the phone",conv:1,convt:"Also switch 8 downloaded ones to Medium"});
M.dl_calc=dl("Calculando",{calc:1});
M.dl_none=dl("Nada por bajar",{none:1});

/* ---------- 7 · reglas de copia ---------- */
const CM=[["As in Settings","Whatever You › Playback › Which copy plays says"],["What I have on the phone","The phone's or the downloaded copy first; if there's none, the cloud"],["Top quality","The best copy there is, even from the cloud or Tidal in Hi-Res"],["Save data","The phone's first; if not, the one that uses the least data (Tidal in AAC)"],["Only on the phone","Only the phone's or downloaded ones; the rest are skipped"],["Custom order","Sources in the order you choose"]];
const now=()=>sw("Also apply to what's playing","If the copy changes, it continues from the same point.",0);
M.rule_q={player:1,l:"Calidad de la cola",sheet:()=>T("Quality of this queue")+`<div class="col" style="gap:0">${CM.map((c,i)=>radio(c[0],c[1],i===0)).join("")}</div>`+`<div style="border-top:1px solid var(--line)">${now()}</div>`+B("Apply")};
const ord=()=>["phone","dropbox","nas","tidal"].map((s,i)=>`<div class="li" style="min-height:52px"><span class="num mut" style="width:14px;font-size:13px">${i+1}</span>${dot(s)}<span class="tx"><b>${S(s).name}</b></span><button class="ib plain${i?"":" off"}" aria-label="Move up">${ic("up")}</button><button class="ib plain${i<3?"":" off"}" aria-label="Move down">${ic("down")}</button></div>`).join("");
M.rule_ord={player:1,l:"Cola, orden propio (al final)",scroll:9999,sheet:()=>T("Quality of this queue")+`<div class="col" style="gap:0">${CM.map((c,i)=>radio(c[0],c[1],i===5)).join("")}</div>`+`<div class="grp">${ord()}</div>`+now()+B("Apply")};
const PM=[CM[0],CM[1],CM[2],["One source first","The copy from the source you choose; if it doesn't have one, the one from Settings"]];
M.rule_pl={tab:"lib",bg:pl(),l:"Regla de una playlist",sheet:()=>T("Which copy plays in this playlist")+`<div class="col" style="gap:0">${PM.map((c,i)=>radio(c[0],c[1],i===3)).join("")}</div>`+`<div class="grp">${["dropbox","nas","phone"].map((s,i)=>`<button class="li" role="radio" aria-checked="${i===0}" style="min-height:52px">${dot(s)}<span class="tx"><b>${S(s).name}</b></span><span class="radio"></span></button>`).join("")}</div>`+B("Apply")};

/* ---------- 8 · elegir copia ---------- */
const cp=(s,q,end,o="")=>`<button class="card row ${o}" style="gap:12px;padding:12px;text-align:left">${dot(s)}<span class="col f1" style="gap:1px"><b>${S(s).name}</b><span class="sub num">${q}</span></span>${end}</button>`;
const songH=(id,i)=>`<div class="row" style="gap:12px">${cv(id,48,12)}<span class="col" style="gap:0"><b>${esc(A(id).tr[i])}</b><span class="sub">${esc(A(id).a)}</span></span></div>`;
const once=P("This is just for this time. To pin it in a playlist, use the song's ⋮ there.");
M.copy={player:1,l:"Hoja: otra copia, solo esta vez",sheet:()=>songH("animal",1)+glab("Which copy plays?")+cp("dropbox","FLAC 24/96 · downloaded",`<span class="pill ok">Playing</span>`)+cp("nas","FLAC 24/96","")+cp("tidal","Streaming · can't play right now","","off")+once};
M.copy_load={player:1,l:"Leyendo las copias",sheet:()=>songH("animal",1)+glab("Which copy plays?")+sk("100%",62,22)+sk("100%",62,22)+once};

/* ---------- 9 · AutoEQ ---------- */
const aeq=(q,body,l,o={})=>({tab:"you",l,...o,bg:()=>back("AutoEQ","Equalizer")+`<div class="col">${F("search",q,"Your headphone model (e.g. HD 600, FH3)",{x:!!q,on:o.kb})}${body}</div>`});
const aeqI=P("Measured corrections for thousands of headphones (AutoEQ project, github.com/jaakkopasanen/AutoEq). The first search downloads the index, about 850 KB.","padding:0 6px");
const aeqR=(b=-1)=>`<div class="grp">${[["Sennheiser HD 600","oratory1990"],["Sennheiser HD 600","crinacle"],["Sennheiser HD 650","oratory1990"],["Sennheiser HD 660S","Rtings"],["Sennheiser HD 6XX","crinacle"]].map((r,i)=>`<button class="li${b>=0&&b!==i?" off":""}"><span class="tx"><b>${r[0]}</b>${b===i?`<span class="status scan" style="font-size:12.5px"><i></i>Loading…</span>`:`<span>Measured by ${r[1]}</span>`}</span>${chev()}</button>`).join("")}</div>`;
M.aeq={...aeq("",aeqI,"Al entrar")};
M.aeq_res={...aeq("Sennheiser HD 6",aeqR(),"Resultados")};
M.aeq_load={...aeq("Sennheiser HD 6",aeqR(0),"Bajando la corrección")};
M.aeq_find={...aeq("Senn",skList(5),"Buscando")};
M.aeq_none={...aeq("My headphones 900",`<div class="empty"><h3>No results</h3><p>No results for “My headphones 900”.</p></div>`,"Sin resultados")};
M.aeq_err={...aeq("Sennheiser HD 6",banner("bad","info","Couldn't download the AutoEQ index","No connection"),"Sin conexión")};
M.aeq_kb={...aeq("Sennheiser HD 6",aeqR(),"Teclado abierto",{kb:1})};

/* ---------- 10 · salida directa ---------- */
const fact=(a,b)=>`<div class="fact"><span>${a}</span><b>${b}</b></div>`;
const att=[["Normal (nothing requested)","What Android does with an ordinary track, without asking for direct output."],["Direct · 24-bit","The format UAPP and Poweramp use on the G7."],["Direct · 24-bit in 32","The same 24-bit samples, in a 32-bit container."],["Direct · 32-bit","32-bit integers, if the phone accepts them."]];
const dpA=(play=-1,ver={})=>`<div class="grp">${att.map((a,i)=>`<div class="li" style="padding:10px 0;align-items:flex-start"><span class="tx" style="gap:3px"><b class="nw">${a[0]}</b><span class="nw">${a[1]}</span>${ver[i]?`<span class="status ${ver[i][0]} nw" style="font-size:12.5px;color:var(--${ver[i][0]||"ok"});align-items:flex-start"><i style="margin-top:4px;background:currentColor"></i><span style="color:inherit" class="nw">${ver[i][1]}</span></span>`:""}${play===i?`<span class="num nw" style="font-family:'JetBrains Mono',monospace;font-size:11.5px">Output 29 at 96000 Hz · 12 s</span>`:""}</span>${B(play===i?"Stop":"Test",{sm:1,sec:play!==i,off:play>=0&&play!==i})}</div>`).join("")}</div>`;
const dpTop=(un="")=>back("Direct output test","You › Settings")+`<div class="col">${P("Tests whether LG's Quad DAC can receive audio without going through Android's mixer.","padding:0 6px")}${un}${glab("This phone")}<div class="card col" style="gap:7px">${fact("Phone","LGE LM-G710 · Android 9")}${fact("Quad DAC declared","Yes")}${fact("Hi-Fi setting (hifi_mode)","1")}${fact("Output now","Wired headphones")}${fact("System functions","Found")}</div><div class="grp"><button class="li" style="padding:8px 0"><span class="tx"><b>Open Hi-Fi settings</b><span class="nw">Nimbeat can't turn it on: it's enabled in LG's sound settings. Leave it on and use wired headphones.</span></span>${chev()}</button></div>`;
const dpTone=`${glab("Tone frequency")}${tabs(["44.1","48","96","192","384"],2,"kHz")}${P("A soft 440 Hz tone plays until you stop it (one minute at most). Lower the volume before testing.","padding:0 6px")}`;
const adb=()=>`${glab("Check with adb")}<div class="card col" style="gap:8px">${P("While the tone plays, with the phone connected to the computer. Truly direct: “type 1 (DIRECT)” and the chosen rate; through the mixer it shows “type 0 (MIXER)” at 48000 Hz.")}<div class="mono">adb shell dumpsys media.audio_flinger</div></div>`;
const VER={0:["mut","Mixer (output 13 at 48000 Hz)"],1:["","Direct output: runs at 96000 Hz, separate from the mixer (output 29)"],2:["warn","Another output, but it doesn't run at 96000 Hz (output 21 at 48000 Hz)"],3:["bad","Android didn't accept it (code −22)"]};
M.dp={tab:"you",l:"Al entrar",bg:()=>dpTop()+dpTone+dpA()+adb()+"</div>"};
M.dp_play={tab:"you",l:"Con un tono sonando",scroll:392,bg:()=>dpTop()+dpTone+dpA(1,{0:VER[0],1:VER[1]})+adb()+"</div>"};
M.dp_end={tab:"you",l:"Resultados (al final)",scroll:9999,bg:()=>dpTop()+dpTone+dpA(-1,VER)+adb()+`${glab("Results")}<div class="card col" style="gap:8px">${P("They also go at the end of the Diagnostics report.")}<div class="mono">10:42:07 Direct · 24-bit · 96 kHz → Direct output: runs at 96000 Hz</div></div></div>`};
M.dp_un={tab:"you",l:"La prueba anterior no terminó",bg:()=>dpTop(banner("warn","info","The last test didn't finish","“Direct · 32-bit · 192 kHz”: the app closed while it was playing. If it closed by itself, that method doesn't work on this phone; note it in the report."))+dpTone+dpA()+"</div>"};

/* ---------- 11 · diagnóstico ---------- */
const dg=(o={})=>back("Diagnostics","You › Settings")+`<div class="col"><div class="grp"><button class="li" style="padding:8px 0"><span class="tx"><b>Report</b><span class="nw">The DAC, the output, the signal path and what happened last. It doesn't include your accounts or your files.</span></span>${chev()}</button><button class="li" style="padding:8px 0"><span class="tx"><b>Direct output test</b><span class="nw">Tests whether LG's Quad DAC (G7, V50) can receive audio without Android's mixer. Android 9 to 11.</span></span>${chev()}</button></div>${glab("Live")}<div class="mono">96000 Hz · 24-bit · exclusive · buffer 48 ms · 0 dropouts</div><div class="grp"><button class="li"><span class="tx"><b>Log</b><span>3 events this session.</span></span><span class="lnk">${o.log?"Hide log":"Show log"}</span></button>${o.log?`<div style="padding:10px 0"><div class="mono">21:46:58 Output opened: FiiO Q11 · 96 kHz\n21:46:57 Song opened: FLAC 24/96\n21:46:55 USB DAC connected</div></div>`:""}</div><div class="grp"><button class="li"><span class="tx"><b>Tidal</b><span class="nw">12 events: login, sync and playback. No tokens or your password.</span></span><span class="lnk">Show log</span></button></div></div>`;
M.diag={tab:"you",l:"Principal",bg:()=>dg()};
M.diag_log={tab:"you",l:"Con el registro abierto",bg:()=>dg({log:1})};

/* ---------- 12 · editar playlist ---------- */
const CV4=["clics","artaud","animal","amor"],eds=[["clics",0],["clics",1],["artaud",0],["animal",2],["amor",4],["clics",4]];
const edRow=([id,i])=>`<div class="li"><button class="ib plain" style="color:var(--bad);margin-left:-10px" aria-label="Remove">${ic("minus",22)}</button>${cv(id,44,12)}<span class="tx"><b>${esc(A(id).tr[i])}</b><span>${esc(A(id).a)}</span></span><span class="mut" style="width:32px;display:flex;justify-content:center">${ic("drag",18)}</span></div>`;
const edTop=(own)=>`<div class="row" style="gap:14px">${own?cv("bocanada",96,16):mosaic(CV4,96)}<div class="col" style="gap:6px;align-items:flex-start">${B("Change image",{sm:1,sec:1,i:"image"})}${own?lnk("Use the covers","padding:0 4px;min-height:36px"):P("No image of its own: cover mosaic.","padding:0 4px")}</div></div>`;
const edForm=o=>glab("Name")+F("","Rock nacional","Name",{on:o&&o.on})+glab("Description")+`<div class="area" style="min-height:74px">${o&&o.nodesc?`<span class="ph">What it's for, when you listen to it…</span>`:"Sundays, loud"}</div>`;
const edP=(l,o={})=>({tab:"lib",l,kb:o.kb,scroll:o.scroll,bg:()=>back("Edit playlist","",lnk("Done","padding:0 6px"))+`<div class="col">${edTop(o.own)}${edForm(o)}${B("Add songs",{sec:1,i:"plus"})}${glab(`${o.snack?41:42} songs · drag ≡ to reorder`)}<div class="col" style="gap:0">${(o.snack?eds.filter((e,i)=>i!==1):eds).map(edRow).join("")}</div></div>`,snack:o.snack});
M.edit=edP("Opción A · página (recomendada)");
M.edit_b={tab:"lib",bg:pl(),l:"Opción B · hoja, sin lista",sheet:()=>T("Edit playlist")+edTop()+edForm()+two(B("Cancel",{sec:1,f:1}),B("Save",{f:1}))};
M.edit_own=edP("Con imagen propia, sin descripción",{own:1,nodesc:1});
M.edit_rm=edP("Al quitar una canción",{scroll:260,snack:["You removed “No me dejan salir”","Undo"]});
M.edit_kb=edP("Teclado abierto",{on:1,kb:1});

/* ---------- 13 · agregar canciones ---------- */
const pr=(id,i,on,al)=>`<button class="li${al?" off":""}">${cv(id,44,12)}<span class="tx"><b>${esc(A(id).tr[i])}</b><span>${al?"Already in the playlist":esc(A(id).a)+" · "+esc(A(id).t)}</span></span>${tick(on||al)}</button>`;
const adP=(l,o={})=>({tab:"lib",l,kb:o.kb,foot:o.kb?null:()=>B(o.n?`Add ${o.n}`:"Pick songs",{i:"plus",off:!o.n}),bg:()=>back("Add songs","to “Rock nacional”")+`<div class="col" style="gap:12px">${F("search",o.q||"","Search your library",{x:!!o.q,on:o.kb})}<div class="chips">${["Songs","Albums","Liked songs"].map((c,i)=>`<button class="chip" aria-pressed="${i===(o.m||0)}">${c}</button>`).join("")}</div>${o.body?o.body():`<div class="col" style="gap:0">${pr("animal",0,0,1)+pr("kob",3,1)+pr("bocanada",8)+pr("kob",2,1)+pr("ram",8)+pr("train",0,1)+pr("artaud",3,0,1)+pr("rumours",1)+pr("amor",10)}</div>`}</div>`});
M.add=adP("Con canciones elegidas",{n:"3 songs"});
M.add_0=adP("Nada elegido todavía",{body:()=>`<div class="col" style="gap:0">${pr("animal",0,0,1)+pr("kob",3)+pr("bocanada",8)+pr("kob",2)+pr("ram",8)+pr("train",0)}</div>`});
M.add_alb=adP("Álbumes",{m:1,n:"17 songs",body:()=>`<div class="col" style="gap:0">${[["animal",0],["kob",1],["bocanada",1],["ram",0],["train",0],["artaud",0]].map(([id,on])=>`<button class="li">${cv(id,44,12)}<span class="tx"><b>${esc(A(id).t)}</b><span>${esc(A(id).a)}</span></span>${tick(on)}</button>`).join("")}</div>`});
M.add_none=adP("Sin resultados",{q:"xylophone",body:()=>`<div class="empty"><h3>No results</h3><p>Try fewer words.</p></div>`});
M.add_liked=adP("Me gusta, vacío",{m:2,body:()=>`<div class="empty">${ic("heart",30)}<h3>No songs in Liked yet</h3></div>`});
M.add_kb=adP("Teclado abierto",{q:"blue",kb:1,body:()=>`<div class="col" style="gap:0">${pr("train",0)+pr("kob",2)+pr("kob",3)}</div>`});

/* ---------- 14 · actualizar desde el enlace ---------- */
const chg=(b,k,t,d,body)=>`<div class="card col" style="gap:8px"><div class="row"><span class="pill" style="background:var(--${k}bg);color:var(--${k})">${b}</span><span class="col" style="gap:0"><b>${t}</b><span class="sub">${d}</span></span></div>${body}</div>`;
const lines=l=>l.map(([t,a])=>`<div class="li" style="min-height:46px"><span class="tx"><b>${t}</b><span>${a}</span></span></div>`).join("");
const rem=(m)=>[["Second Hand News","Fleetwood Mac",1],["Dreams","Fleetwood Mac",0],["Within","Daft Punk",1]].map(([t,a,on])=>{const r=m===0||(m===1&&on);return`<button class="li" style="min-height:46px">${m===1?tick(r,r?"del":""):""}<span class="tx"><b class="${r?"strike":""}">${t}</b><span>${a}</span></span></button>`}).join("");
const upP=(l,body,foot)=>({tab:"lib",l,foot:foot?()=>B(foot):null,bg:()=>back("Update from the link","Domingo · from Spotify")+`<div class="col">${body()}</div>`});
const kept=P("What you added or linked by hand is kept.","padding:0 6px");
const upB=m=>()=>chg("+2","ok","New songs","They're added at the end of the playlist.",lines([["Beyond","Daft Punk"],["Raíz","Gustavo Cerati"]]))+chg("−3","bad","Removed on Spotify","Remove them from your playlist too?",tabs(["All","Choose","None"],m,"Remove")+`<div class="col" style="gap:0">${rem(m)}</div>`)+kept;
M.upd=upP("Con cambios, eligiendo cuáles",upB(1),"Apply: +2, −2");
M.upd_all=upP("Quitar todas",upB(0),"Apply: +2, −3");
M.upd_read=upP("Leyendo",()=>banner("ok","refresh","Reading Spotify's public page…","")+skList(5));
M.upd_err=upP("No se pudo leer",()=>banner("bad","link","Couldn't read the link","Spotify answered 404: the playlist isn't public.","Retry"));
M.upd_same=upP("Sin cambios",()=>banner("ok","check","It's up to date","No new or removed songs on Spotify.")+kept,"Done");
M.upd_part=upP("La página mostró una parte",()=>chg("+1","ok","New song","They're added at the end of the playlist.",lines([["Beyond","Daft Punk"]]))+banner("warn","info","Spotify's page only showed part of the playlist","There's no way to know which songs were removed.")+kept,"Apply: +1, −0");

/* ---------- 15 · vincular a mano ---------- */
const lkR=l=>`<div class="col" style="gap:0">${l.map(([id,i])=>`<button class="li">${cv(id,44,12)}<span class="tx"><b>${esc(A(id).tr[i])}</b><span class="num">${esc(A(id).a)} · ${esc(A(id).t)} · ${mmss(A(id).d[i])}</span></span></button>`).join("")}</div>`;
const lk=(l,q,body,o={})=>({tab:"lib",bg:pl("dom"),l,...o,sheet:()=>T("Search your library")+`<div class="row" style="gap:12px">${missing(44)}<span class="col f1" style="gap:0"><b>Blue Train (Remastered)</b><span class="sub">John Coltrane · not in your library</span></span></div>`+F("search",q,"Search your library",{x:1,on:o.kb})+body()});
M.link=lk("Hoja: buscar y tocar","Blue Train",()=>lkR([["train",0],["kob",2],["kob",3],["animal",9]]));
M.link_none=lk("Sin resultados","Blue Train (Remastered) John",()=>`<div class="empty" style="padding:22px 12px"><h3>No results</h3><p>Try fewer words.</p></div>`);
M.link_kb=lk("Teclado abierto","Blue Tr",()=>lkR([["train",0],["kob",2],["kob",3]]),{kb:1});

/* ---------- 16 · carpeta ---------- */
const fd=(n,c)=>`<button class="li"><span class="ico">${ic("folder",18)}</span><span class="tx"><b>${n}</b><span>${c}</span></span>${chev()}</button>`;
const fdA=`<div class="row">${B("Play",{sm:1,i:"play"})}${B("Shuffle",{sm:1,sec:1,i:"shuffle"})}<button class="ib" style="width:40px;height:40px" aria-label="Add to Up next">${ic("plus",18)}</button></div>`;
const fdP=(l,t,s,b)=>({tab:"lib",l,bg:()=>back(t,s)+`<div class="col">${b()}</div>`});
M.fold=fdP("Carpetas y canciones","Soda Stereo","Rock/Soda Stereo",()=>`<div class="grp">${fd("Canción Animal","10 files")}${fd("Live","24 files")}</div>${fdA}<div class="col" style="gap:0">${[0,1,2,3,4].map(i=>songRow(A("animal"),i)).join("")}</div>`);
M.fold_root=fdP("Solo carpetas","Dropbox","Personal account · /Music",()=>`<div class="grp">${[["Charly García","10 files"],["Daft Punk","13 files"],["Fito Páez","12 files"],["Pescado Rabioso","9 files"],["Soda Stereo","34 files"],["Various","208 files"]].map(x=>fd(...x)).join("")}</div>`);
M.fold_load=fdP("Leyendo","Soda Stereo","Rock/Soda Stereo",()=>skList(6));
M.fold_empty=fdP("Vacía","Notes","Documents/Notes",()=>`<div class="empty"><span class="mut">${ic("folder",30)}</span><h3>Empty folder</h3></div>`);

/* ---------- 17 · letras: buscar otra ---------- */
const SUBT="Un millón de años luz · Soda Stereo";
const ls=(l,body,o={})=>({bare:1,l,...o,bg:()=>back("Search lyrics",SUBT)+`<div class="col">${F("search","Soda Stereo Un millón de años luz","Artist and title",{x:1,on:o.kb})}${P("Results from LRCLIB, an open lyrics database. Synced ones come first; the duration helps you pick the same version.","padding:0 6px")}${body()}</div>`});
const lc=(t,al,d,same,sync)=>`<button class="card col" style="gap:3px;text-align:left"><span class="row"><b class="f1" style="font-size:15px">${t}</b>${sync?`<span class="pill ok">Synced</span>`:`<span class="sub">No timing</span>`}</span><span class="sub num">Soda Stereo · ${al} · ${d}${same?` · <b style="color:var(--ok)">same duration</b>`:""}</span><span style="font-size:13.5px;margin-top:4px">First example line of the lyrics<br>Second example line, a bit longer</span></button>`;
M.ly_s=ls("Resultados",()=>lc("Un millón de años luz","Canción Animal","5:18",1,1)+lc("Un millón de años luz (Live)","Example live album","6:02",0,1)+lc("Un millón de años luz","Canción Animal","5:18",1,0));
M.ly_s_load=ls("Buscando",()=>sk("100%",104,22)+sk("100%",104,22)+sk("100%",104,22));
M.ly_s_none=ls("Sin resultados",()=>`<div class="empty"><h3>No results</h3><p>Try just the title, or write the lyrics yourself.</p></div>`);
M.ly_s_err=ls("Sin conexión",()=>banner("bad","info","Couldn't search","Check the connection."));

/* ---------- 18 · letras: editar y sincronizar ---------- */
const LX=["First example line","Second example line","A third one, somewhat longer than the rest","Fourth example line","Fifth example line","Sixth example line","Seventh example line"];
const le=(l,o={})=>({l,kb:o.kb,full:()=>back("Edit lyrics",SUBT)+two(B("Paste",{sec:1,f:1}),B("Import .lrc",{sec:1,f:1}))+`<div class="area f1${o.kb?" on":""}" style="overflow:hidden">${o.empty?`<span class="ph">Write or paste the lyrics. One line per verse; with [mm:ss.xx] at the start they're synced.</span>`:LX.map((t,i)=>(o.sync?`<span class="mut num">[00:${String(12+i*7).padStart(2,"0")}.40]</span> `:"")+t).join("\n")+(o.kb?`<i class="caret"></i>`:"")}</div><div class="row sp" style="min-height:44px">${o.empty?`<span class="sub">Empty</span>`:stat(o.sync?"":"warn",`7 lines · ${o.sync?"synced":"no timing"}`)}${o.empty?"":lnk("Clear all")}</div>`+two(B("Sync",{sec:1,f:1,off:o.empty}),B("Save",{f:1,i:"check",off:o.empty}))});
M.ly_e=le("Editar",{sync:1});
M.ly_e_empty=le("Vacía",{empty:1});
M.ly_e_kb=le("Teclado abierto",{kb:1});
const lsy=(l,n,o={})=>({l,full:()=>back("Sync by hand",SUBT)+(o.other?banner("warn","info","Another song is playing now","These lyrics are for “Un millón de años luz”. Go back to it to sync."):"")+(`<div class="card col" style="gap:2px"><b>Tap Mark right when each line starts.</b>${P("It starts from the beginning. If you're early or late, use Undo: the song goes back a little before that line.")}</div>`)+`<div class="col f1" style="gap:4px;overflow:hidden">${LX.map((t,i)=>`<div class="lrow ${i<n?"done":i===n?"now":"next"}"><time>${i<n?`00:${String(12+i*7).padStart(2,"0")}.40`:"--:--.--"}</time><b>${t}</b></div>`).join("")}</div><span class="sub num" style="text-align:center">${n} of 7 · 00:${n>=7?"58":"29"}.10</span>`+two(B("To the start",{sec:1,f:1,i:"refresh",off:o.other}),B("Undo",{sec:1,f:1,off:!n}))+(n>=7?`<button class="btn" style="min-height:64px;border-radius:32px;font-size:17px">${ic("check")}Save synced lyrics</button>`:`<button class="btn${o.other?" off":""}" style="min-height:64px;border-radius:32px;font-size:18px">Mark line ${n+1}</button>`)});
M.ly_y=lsy("Sincronizar",2);
M.ly_y_other=lsy("Suena otra canción",0,{other:1});
M.ly_y_end=lsy("Todas marcadas",7);

/* ---------- dibujo ---------- */
function device(id,dark){
 const m=M[id];st.dark=dark;st.now={alb:"animal",i:1,pos:161,playing:true,like:false};st.player=false;st.panel="cover";st.demo="ok";
 const a=A("animal"),mood=dark?[a.tint[1],a.tint[0]+"55","#1E2436"]:[a.lt[0],a.lt[1],"#DCE6F0"];
 const cls=["device",dark?"dark":"",m.kb?"withkb":"",m.full||m.bare?"bare":""].join(" ");
 let h=`<div class="${cls}" id="d-${id}-${dark?"dark":"light"}" data-scroll="${m.scroll||0}" style="--m1:${mood[0]};--m2:${mood[1]};--m3:${mood[2]}"><div class="app"><div class="sbar" aria-hidden="true"><span>21:47</span><span>84%</span></div>`;
 if(m.player)h+=player();
 else if(m.full)h+=`<main class="full">${m.full()}</main>`;
 else{h+=`<main class="scr">${m.bg()}</main>`;
  if(!m.bare&&!(m.kb&&!m.sheet)){h+=`<div class="mini"><button class="open">${cv("animal",42,12)}<span class="tx"><b>${esc(a.tr[1])}</b><span>${esc(a.a)}</span></span></button><button class="och">${ic("usb",16)}Q11<span class="dot" style="width:7px;height:7px;background:var(--ok)"></span></button><button class="pp">${ic("pause",18)}</button><span class="prog"><i style="width:51%"></i></span></div><nav class="nav">${[["home","home","Home"],["lib","lib","Library"],["search","search","Search"],["you","user","You"]].map(([k,i,t])=>`<button aria-current="${m.tab===k?"page":"false"}">${ic(i,20)}<span>${t}</span></button>`).join("")}</nav>`}
  if(m.foot)h+=`<div class="pfoot">${m.foot()}</div>`}
 if(m.sheet)h+=`<div class="veil"></div><div class="sheet${m.long?" long":""}"><span class="handle"></span>${m.sheet()}</div>`;
 if(m.snack)h+=`<div class="snack"><span style="flex:1">${m.snack[0]}</span><button>${m.snack[1]}</button></div>`;
 return h+(m.kb?keyb():"")+`</div></div>`}
const q=new URLSearchParams(location.search),ids=q.get("s")?q.get("s").split(","):Object.keys(M).filter(k=>!q.get("g")||k.startsWith(q.get("g"))),th=q.get("t")?[q.get("t")]:["light","dark"];
document.getElementById("all").innerHTML=ids.flatMap(i=>th.map(t=>`<div class="shot"><b>${i} · ${M[i].l}</b>${device(i,t==="dark")}</div>`)).join("");
document.querySelectorAll(".device").forEach(d=>{const s=+d.dataset.scroll;if(s){const e=d.querySelector(".sheet")||d.querySelector(".scr");e.scrollTop=s}});
