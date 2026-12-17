// Captura el prototipo aprobado en claro y oscuro, al tamaño de la app (390 × 800), una PNG por pantalla.
// Uso (desde docs/rediseno/fidelidad/prototipo):
//   python3 -m http.server 8765 &
//   node ../herramientas/capturar-prototipo.js /ruta/de/salida
// Los nombres coinciden con referencias/ y con las capturas de FidelityShotsTest.
const {chromium}=require('playwright');
const out=(process.argv[2]||'capturas')+'/';require('fs').mkdirSync(out,{recursive:true});
const base=process.env.PROTO_URL||'http://localhost:8765/';
const S=[
 ['01-home','home',[]],
 ['02-library-albums','library',[]],
 ['03-library-artists','library',['[data-a="ltab"][data-v="Artists"]']],
 ['04-library-songs','library',['[data-a="ltab"][data-v="Songs"]']],
 ['05-library-playlists','library',['[data-a="ltab"][data-v="Playlists"]']],
 ['06-library-folders','library',['[data-a="ltab"][data-v="Folders"]']],
 ['07-album','library',['[data-a="album"]']],
 ['08-artist','library',['[data-a="album"]','button.lnk[data-a="artist"]']],
 ['09-search','search',['[data-a="clearq"]']],
 ['10-search-results','search',[]],
 ['11-you','you',['[data-a="pop"]']],
 ['12-you-sources','you',[]],
 ['13-set-playback','you',['[data-a="pop"]','[data-a="setpage"][data-v="playback"]']],
 ['14-set-sound','you',['[data-a="pop"]','[data-a="setpage"][data-v="sound"]']],
 ['15-set-library','you',['[data-a="pop"]','[data-a="setpage"][data-v="library"]']],
 ['16-set-storage','you',['[data-a="pop"]','[data-a="setpage"][data-v="storage"]']],
 ['17-set-lyrics','you',['[data-a="pop"]','[data-a="setpage"][data-v="lyrics"]']],
 ['18-set-appearance','you',['[data-a="pop"]','[data-a="setpage"][data-v="appearance"]']],
 ['19-set-advanced','you',['[data-a="pop"]','[data-a="setpage"][data-v="advanced"]']],
 ['20-set-about','you',['[data-a="pop"]','[data-a="setpage"][data-v="about"]']],
 ['21-dac','you',['[data-a="pop"]','[data-a="setpage"][data-v="sound"]','[data-a="dac"]']],
 ['22-eq','you',['[data-a="pop"]','[data-a="setpage"][data-v="sound"]','[data-a="eqpage"]']],
 ['23-srcpage','you',['[data-a="srcpage"]']],
 ['31-playing','player',[]],
 ['32-playing-lyrics','player',['#player [data-a="panel"][data-v="lyrics"]']],
 ['33-playing-queue','player',['#player [data-a="panel"][data-v="queue"]']],
 ['34-sound-sheet','player',['#player [data-a="sound"]']],
 ['35-path','player',['#player [data-a="path"]']],
 ['36-menu','library',['[data-a="ltab"][data-v="Songs"]','[data-a="menu"]']],
 ['37-filter','library',['[data-a="fsheet"]']],
 ['38-addsrc','you',['[data-a="addsrc"]']],
 ['39-profile','you',['[data-a="pop"]','[data-a="profile"]']],
 ['40-copies','library',['[data-a="album"]','[data-a="copies"]']],
];
(async()=>{const b=await chromium.launch();
for(const theme of ['light','dark'])for(const [n,page,clicks] of S){
 const p=await b.newPage({viewport:{width:1280,height:1000},deviceScaleFactor:2});
 await p.goto(base+page+'/');await p.waitForTimeout(400);
 const th=await p.$(`[data-ctl="th:${theme}"]`); if(th){await th.click();await p.waitForTimeout(200)}
 for(const c of clicks){const el=await p.$(c.startsWith('#')?c:'#dev '+c)||await p.$(c);if(!el){console.log('falta',n,c);break}await el.click();await p.waitForTimeout(350)}
 await (await p.$('#dev')).screenshot({path:out+theme+'-'+n+'.png'});await p.close()}
// Asistente: 6 pasos (w0 a w5), en claro.
const p=await b.newPage({viewport:{width:1280,height:1000},deviceScaleFactor:2});
await p.goto(base+'asistente/');await p.waitForTimeout(500);
const dev=async n=>{const d=await p.$('#dev')||await p.$('.device');await d.screenshot({path:out+'light-w'+n+'.png'})};
await dev(0);
for(let i=1;i<=5;i++){const nx=await p.$('#dev [data-a="next"]')||await p.$('[data-a="next"]');if(!nx)break;await nx.click();await p.waitForTimeout(400);await dev(i)}
await b.close()})();
