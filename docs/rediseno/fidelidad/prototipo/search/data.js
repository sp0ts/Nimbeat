window.NB={};
NB.SRC=[
 {id:"dropbox",name:"Dropbox",kind:"Cloud",n:1712,c:"#1F5FD1",cd:"#7FA8FF",x:130,y:66,r:46,sub:"Personal account · /Music",folders:true,status:"Synced 5 min ago"},
 {id:"nas",name:"NAS",kind:"Network folder · SMB",n:1292,c:"#1A7A43",cd:"#6FD39B",x:170,y:104,r:40,sub:"smb://nas.local/music",folders:true,status:"Updated today, 09:12"},
 {id:"phone",name:"Phone",kind:"On this phone",n:1204,c:"#C23B22",cd:"#FF8A73",x:186,y:58,r:39,sub:"Internal storage › Music",folders:true,status:"Watching for new files"},
 {id:"tidal",name:"Tidal",kind:"Streaming",n:410,c:"#4A4550",cd:"#D6D0DA",x:92,y:102,r:22,sub:"Signed in · Hi-Res on",folders:false,status:"Synced 1 h ago"},
 {id:"jellyfin",name:"Jellyfin",kind:"Server",n:312,c:"#7B3FC4",cd:"#C29BFF",x:222,y:108,r:20,sub:"jellyfin.home:8096",folders:false,status:"Server reachable"}];
NB.ALB=[
 {id:"animal",t:"Canción Animal",a:"Soda Stereo",y:1990,q:"24/96",fmt:"FLAC",badge:"HI-RES",src:["dropbox","nas"],tint:["#8E2A33","#3A1416","#1C0B0D"],lt:["#F1C4C2","#F6DAD3","#FBF1EF"],
  tr:["(En) el séptimo día","Un millón de años luz","Té para tres","Canción animal","1990","Sueles dejarme solo","Entre caníbales","Hombre al agua","Cae el sol","De música ligera"],d:[262,318,140,255,233,272,252,269,282,212]},
 {id:"amor",t:"El amor después del amor",a:"Fito Páez",y:1992,q:"24/48",fmt:"FLAC",badge:"HI-RES",src:["dropbox"],tint:["#1E6B66","#0F2E2F","#0A1A1B"],lt:["#BFE3DC","#F3E3B8","#F3F7F5"],
  tr:["El amor después del amor","Dos días en la vida","La verónica","Tráfico por Katmandú","Pétalo de sal","Brillante sobre el mic","Sasha, Sissí y el círculo de baba","Detrás del muro de los lamentos","Un vestido y un amor","Tumbas de la gloria","A rodar mi vida","La rueda mágica"],d:[302,225,236,244,219,230,322,268,232,241,277,250]},
 {id:"bocanada",t:"Bocanada",a:"Gustavo Cerati",y:1999,q:"16/44.1",fmt:"FLAC",badge:"CD",src:["phone"],tint:["#2C4A6E","#121F33","#0B1220"],lt:["#C9DAEA","#DCE3F0","#F3F6FA"],
  tr:["Tabú","Engaña","Puente","Río Babel","Bocanada","Paseo inmoral","Beautiful","Raíz","Aquellos besos","Verbo carne","Perdonar es divino","Rapto"],d:[266,244,280,246,210,264,233,255,240,311,265,252]},
 {id:"kob",t:"Kind of Blue",a:"Miles Davis",y:1959,q:"DSD64",fmt:"DSF",badge:"DSD",src:["nas"],tint:["#2E5A88","#0F1F33","#0A1320"],lt:["#C7D8EC","#D9E4F1","#F2F6FA"],
  tr:["So What","Freddie Freeloader","Blue in Green","All Blues","Flamenco Sketches"],d:[562,589,337,693,566]},
 {id:"train",t:"Blue Train",a:"John Coltrane",y:1957,q:"24/192",fmt:"FLAC",badge:"HI-RES",src:["tidal"],tint:["#1F4A70","#0E2033","#09131F"],lt:["#C6D8E8","#DDE6EE","#F3F6F9"],
  tr:["Blue Train","Moment's Notice","Locomotion","I'm Old Fashioned","Lazy Bird"],d:[643,551,434,478,423]},
 {id:"clics",t:"Clics Modernos",a:"Charly García",y:1983,q:"16/44.1",fmt:"FLAC",badge:"CD",src:["jellyfin"],tint:["#9A7410","#3A2A06","#1A1405"],lt:["#F2DE9E","#F4E8C4","#FBF7EA"],
  tr:["Nos siguen pegando abajo","No me dejan salir","Los dinosaurios","Plateado sobre plateado","Dos cero uno","Nuevos trapos","Bancate ese defecto","No soy un extraño","Ojos de video tape","Música de fondo para cualquier fiesta animada"],d:[231,230,212,272,200,233,234,201,284,190]},
 {id:"artaud",t:"Artaud",a:"Pescado Rabioso",y:1973,q:"24/96",fmt:"FLAC",badge:"HI-RES",src:["nas","dropbox"],tint:["#6B5A2E","#2A2414","#16130B"],lt:["#EFE2BF","#F3EAD3","#FAF7EE"],
  tr:["Todas las hojas son del viento","Cementerio club","Por","Bajan","A Starosta, el idiota","La sed verdadera","Cantata de puentes amarillos","Superchería","Las habladurías del mundo"],d:[164,204,152,175,201,152,555,196,233]},
 {id:"rumours",t:"Rumours",a:"Fleetwood Mac",y:1977,q:"24/96",fmt:"FLAC",badge:"HI-RES",src:["tidal","dropbox"],tint:["#6E5B48","#2A221B","#15110D"],lt:["#E9E2D6","#EFE8DD","#FAF8F4"],
  tr:["Second Hand News","Dreams","Never Going Back Again","Don't Stop","Go Your Own Way","Songbird","The Chain","You Make Loving Fun","I Don't Want to Know","Oh Daddy","Gold Dust Woman"],d:[163,254,134,191,218,200,270,211,195,234,291]},
 {id:"ram",qx:{12:"16/44.1"},t:"Random Access Memories",a:"Daft Punk",y:2013,q:"24/88.2",fmt:"FLAC",badge:"HI-RES",src:["dropbox","tidal"],tint:["#4A4A52","#1B1B1E","#0E0E10"],lt:["#DCDCE2","#E8E8EC","#F6F6F8"],
  tr:["Give Life Back to Music","The Game of Love","Giorgio by Moroder","Within","Instant Crush","Lose Yourself to Dance","Touch","Get Lucky","Beyond","Motherboard","Fragments of Time","Doin' It Right","Contact"],d:[275,322,544,228,337,353,498,369,290,341,279,251,381]}];
NB.PL=[
 {id:"liked",t:"Liked songs",n:84,own:true,ro:false,covers:["animal","kob","bocanada","amor"],cov:[38,40,6]},
 {id:"rock",t:"Rock nacional",n:42,own:true,ro:false,covers:["clics","artaud","animal","amor"],cov:[16,24,2],desc:"Sundays, loud"},
 {id:"jazz",t:"Late night jazz",n:28,own:false,ro:true,from:"Tidal",covers:["kob","train","kob","train"],cov:[20,8,0]},
 {id:"dom",t:"Domingo",n:36,own:true,ro:false,from:"Spotify link",partial:"36 of 40 matched",covers:["rumours","ram","amor","bocanada"],cov:[12,22,2]}];
NB.TIDALCAT=[{t:"Ahí vamos",a:"Gustavo Cerati",y:2006,q:"24/44.1",cv:"c1"},{t:"Siempre es hoy",a:"Gustavo Cerati",y:2002,q:"16/44.1",cv:"c2"},{t:"Fuerza natural",a:"Gustavo Cerati",y:2009,q:"24/96",cv:"c3"}];
NB.PAL=[["Nocturne","#B9A3E8"],["Midnight","#8FB4F0"],["Forest","#8FD1A8"],["Amber","#F0B86E"],["Wine","#E8A0B8"],["Graphite","#D6D6DC"]];
NB.OUT=[
 {id:"q11",name:"FiiO Q11",kind:"USB DAC",sub:"USB DAC · Exclusive",ic:"usb",lvl:"perfect"},
 {id:"xm5",name:"WH-1000XM5",kind:"Bluetooth",sub:"Bluetooth · LDAC 990 kbps",ic:"bt",lvl:"alt"},
 {id:"spk",name:"Phone speaker",kind:"Speaker",sub:"Built-in",ic:"speaker",lvl:"proc"},
 {id:"cast",name:"Living room",kind:"On your network",sub:"Chromecast · sends the original file",ic:"cast",lvl:"proc"}];
NB.SRC_MORE=[
 {id:"dbwork",name:"Dropbox (work)",kind:"Cloud",n:640,c:"#0E7C86",cd:"#6FD6DE",sub:"Work account · /Audio",folders:true,status:"Synced 20 min ago",alias:"dropbox"},
 {id:"navidrome",name:"Navidrome",kind:"Server · Subsonic",n:228,c:"#A2451B",cd:"#FFA77A",sub:"music.home:4533",folders:false,status:"Server reachable",alias:"jellyfin"},
 {id:"webdav",name:"WebDAV",kind:"Network folder · WebDAV",n:96,c:"#5B6B1E",cd:"#C3D46F",sub:"dav.home/music",folders:true,status:"Updated yesterday",alias:"nas"}];
NB.HIST=[["Today",[["animal",1,"21:31"],["animal",0,"21:27"],["kob",1,"19:02"],["kob",0,"18:53"]]],["Yesterday",[["bocanada",2,"23:10"],["bocanada",0,"22:58"],["clics",3,"14:20"]]],["This week",[["amor",3,"Mon"],["rumours",1,"Sun"],["ram",4,"Sun"]]]];
