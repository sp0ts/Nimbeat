// Datos inventados de la maqueta. Los nueve primeros álbumes son los del prototipo aprobado; el resto no existe.

/** Las fuentes conectadas. `x`, `y` y `r` son su círculo en la nube; `c` y `cd`, su color en claro y en oscuro (D-175). */
const SOURCES = [
  { id: "dropbox", kind: "dropbox", name: "Dropbox", n: 1712, c: "#1F5FD1", cd: "#7FA8FF", x: 130, y: 66, r: 46, at: "/Music" },
  { id: "nas", kind: "smb", name: "NAS", n: 1292, c: "#1A7A43", cd: "#6FD39B", x: 170, y: 104, r: 40, at: "\\\\NAS\\Musica" },
  { id: "pc", kind: "pc", name: "PC", n: 1204, c: "#C23B22", cd: "#FF8A73", x: 186, y: 58, r: 39, at: "C:\\Música" },
  { id: "tidal", kind: "tidal", name: "Tidal", n: 410, c: "#4A4550", cd: "#D6D0DA", x: 92, y: 102, r: 22, at: "Tidal" },
  { id: "jellyfin", kind: "jellyfin", name: "Jellyfin", n: 312, c: "#7B3FC4", cd: "#C29BFF", x: 222, y: 108, r: 20, at: "http://jellyfin.casa:8096" },
];
/** Las que se pueden agregar desde la maqueta, con lo que pasa a haber al conectarlas. */
const MORE_SOURCES = {
  pc: { name: "D:\\Discos", n: 640, at: "D:\\Discos" },
  dropbox: { name: "Dropbox 2", n: 224, at: "/Audio" },
  subsonic: { name: "Navidrome", n: 228, at: "http://navidrome.casa:4533" },
  jellyfin: { name: "Jellyfin 2", n: 96, at: "http://192.168.1.12:8096" },
  plex: { name: "Plex", n: 356, at: "Plex · Salón" },
  smb: { name: "NAS 2", n: 180, at: "\\\\192.168.1.20\\Discos" },
  sftp: { name: "SFTP", n: 512, at: "sftp://192.168.1.10/srv/musica" },
  ftp: { name: "FTP", n: 88, at: "ftp://192.168.1.10/musica" },
  webdav: { name: "WebDAV", n: 143, at: "https://nube.casa/remote.php/dav/musica" },
  tidal: { name: "Tidal 2", n: 120, at: "Tidal" },
};
const SPARE_COLORS = [["#0E7C86", "#6FD6DE"], ["#A2451B", "#FFA77A"], ["#5B6B1E", "#C3D46F"]];
const SPARE_SPOTS = [[62, 58, 26], [246, 62, 22], [130, 122, 20], [44, 104, 18], [272, 96, 16]];
const SHARED = 612;

// id, título, artista, año, calidad, formato, sello, fuentes (la primera es la que suena), colores de la portada, género,
// días desde que llegó, días desde que sonó, canciones y duraciones en segundos
const ALBUMS = [
 ["animal","Canción Animal","Soda Stereo",1990,"24/96","FLAC","HI-RES",["dropbox","nas"],["#B02F38"],"Rock",52,0,
  "(En) el séptimo día|Un millón de años luz|Té para tres|Canción animal|1990|Sueles dejarme solo|Entre caníbales|Hombre al agua|Cae el sol|De música ligera",[262,318,140,255,233,272,252,269,282,212]],
 ["amor","El amor después del amor","Fito Páez",1992,"24/48","FLAC","HI-RES",["dropbox"],["#1F6A62","#F2C14E"],"Rock",47,4,
  "El amor después del amor|Dos días en la vida|La verónica|Tráfico por Katmandú|Pétalo de sal|Brillante sobre el mic|Sasha, Sissí y el círculo de baba|Detrás del muro de los lamentos|Un vestido y un amor|Tumbas de la gloria|A rodar mi vida|La rueda mágica",[302,225,236,244,219,230,322,268,232,241,277,250]],
 ["bocanada","Bocanada","Gustavo Cerati",1999,"16/44.1","FLAC","CD",["pc"],["#2B4966"],"Rock",19,1,
  "Tabú|Engaña|Puente|Río Babel|Bocanada|Paseo inmoral|Beautiful|Raíz|Aquellos besos|Verbo carne|Perdonar es divino|Rapto",[266,244,280,246,210,264,233,255,240,311,265,252]],
 ["kob","Kind of Blue","Miles Davis",1959,"DSD64","DSF","DSD",["nas"],["#215887"],"Jazz",15,0,
  "So What|Freddie Freeloader|Blue in Green|All Blues|Flamenco Sketches",[562,589,337,693,566]],
 ["train","Blue Train","John Coltrane",1957,"24/192","FLAC","HI-RES",["tidal"],["#13324F"],"Jazz",12,200,
  "Blue Train|Moment's Notice|Locomotion|I'm Old Fashioned|Lazy Bird",[643,551,434,478,423]],
 ["clics","Clics Modernos","Charly García",1983,"16/44.1","FLAC","CD",["jellyfin"],["#E2B230"],"Rock",40,1,
  "Nos siguen pegando abajo|No me dejan salir|Los dinosaurios|Plateado sobre plateado|Dos cero uno|Nuevos trapos|Bancate ese defecto|No soy un extraño|Ojos de video tape|Música de fondo para cualquier fiesta animada",[231,230,212,272,200,233,234,201,284,190]],
 ["artaud","Artaud","Pescado Rabioso",1973,"24/96","FLAC","HI-RES",["nas","dropbox"],["#CDB884"],"Rock",2,290,
  "Todas las hojas son del viento|Cementerio club|Por|Bajan|A Starosta, el idiota|La sed verdadera|Cantata de puentes amarillos|Superchería|Las habladurías del mundo",[164,204,152,175,201,152,555,196,233]],
 ["rumours","Rumours","Fleetwood Mac",1977,"24/96","FLAC","HI-RES",["tidal","dropbox"],["#C9B89C"],"Rock",4,5,
  "Second Hand News|Dreams|Never Going Back Again|Don't Stop|Go Your Own Way|Songbird|The Chain|You Make Loving Fun|I Don't Want to Know|Oh Daddy|Gold Dust Woman",[163,254,134,191,218,200,270,211,195,234,291]],
 ["ram","Random Access Memories","Daft Punk",2013,"24/88.2","FLAC","HI-RES",["dropbox","tidal"],["#3A3A42"],"Electrónica",1,5,
  "Give Life Back to Music|The Game of Love|Giorgio by Moroder|Within|Instant Crush|Lose Yourself to Dance|Touch|Get Lucky|Beyond|Motherboard|Fragments of Time|Doin' It Right|Contact",[275,322,544,228,337,353,498,369,290,341,279,251,381]],
  ["marea", "La marea de julio", "Marea Alta", 2021, "24/96", "FLAC", "HI-RES", ["pc", "dropbox"], ["#1D7F93", "#F0A46B"], "Indie", 3, 2,
  "Primera espuma|El faro apagado|Sal en la ventana|Corriente de fondo|Boya roja|Un puerto sin nombre|La marea de julio|Volver a tierra", [214, 251, 198, 305, 187, 266, 342, 221]],
  ["norte", "Radio del norte", "Radio Norte", 2018, "16/44.1", "FLAC", "CD", ["nas", "pc"], ["#C4562B"], "Rock", 6, 12,
  "Onda corta|Interferencia|Avenida de invierno|Los postes|Madrugada en AM|Señal perdida|Buenas noches, oyentes", [203, 188, 247, 219, 296, 231, 174]],
  ["faros", "Todas las luces", "Los Faros", 2015, "24/48", "FLAC", "HI-RES", ["dropbox"], ["#E0A93B", "#23305E"], "Rock", 9, 31,
  "Encender|Luz de cruce|Kilómetro cero|La última estación|Nadie en la ruta|Balizas|Todas las luces|Amanecer de paso", [176, 224, 262, 241, 209, 193, 318, 255]],
  ["faros2", "Mapa de niebla", "Los Faros", 2020, "24/96", "FLAC", "HI-RES", ["dropbox", "nas"], ["#5E7A86"], "Rock", 24, 210,
  "Banco de niebla|Coordenadas|Sirena lejana|Costa sin borde|Mapa de niebla|Dos millas|Ancla", [288, 215, 247, 263, 334, 198, 276]],
  ["clara", "Habitación propia", "Clara Vidal", 2019, "16/44.1", "ALAC", "CD", ["pc"], ["#B4577F", "#F1D3B0"], "Folk", 11, 18,
  "Hoy no salgo|Papel pintado|La silla azul|Domingo entero|Carta que no envié|Habitación propia|Llave", [192, 177, 226, 245, 214, 283, 159]],
  ["clara2", "Jardín de invierno", "Clara Vidal", 2023, "24/192", "FLAC", "HI-RES", ["tidal"], ["#2F6B4C", "#DDE8C9"], "Folk", 2, 8,
  "Semillas|Escarcha|Jardín de invierno|Bajo el vidrio|Raíz nueva|Tres camelias|Deshielo", [205, 233, 291, 218, 247, 196, 324]],
  ["puente", "Puente viejo", "Puente Viejo", 2011, "320", "MP3", "MP3", ["pc", "jellyfin"], ["#7A4B2B"], "Folk", 70, 400,
  "Tablas|El río pasa|Puente viejo|Orilla izquierda|Mil pasos|Piedra y agua", [184, 239, 271, 206, 228, 312]],
  ["horas", "Las horas lentas", "Las Horas", 2016, "24/88.2", "FLAC", "HI-RES", ["nas"], ["#4B3A7C", "#E3A0B4"], "Ambient", 33, 240,
  "Una de la tarde|Siesta|Reloj de pared|Tres menos diez|Persianas|Las horas lentas|Casi de noche", [312, 288, 341, 274, 365, 422, 397]],
  ["horas2", "Medianoche en punto", "Las Horas", 2022, "DSD128", "DSF", "DSD", ["pc"], ["#202B57", "#C9D2F4"], "Ambient", 8, 3,
  "Once cincuenta|Campanas|Medianoche en punto|Insomnio leve|Pasillo|Primera luz", [298, 254, 446, 327, 263, 381]],
  ["tomas", "Rey de nada", "Tomás Rey", 2014, "16/44.1", "FLAC", "CD", ["jellyfin"], ["#3D8C6E", "#F4E3A1"], "Pop", 58, 26,
  "Corona de papel|Rey de nada|Mudanza|Fiesta en casa ajena|Bajo perfil|Cuentas claras|El trono y la silla", [201, 217, 188, 232, 209, 195, 268]],
  ["nara", "Quinteto en azul", "Nara Quinteto", 1968, "DSD64", "DSF", "DSD", ["nas"], ["#1F4F8C", "#E8C15A"], "Jazz", 21, 9,
  "Azul de Nara|Contratiempo|Balada para dos vientos|Quinta esquina|Humo", [488, 392, 531, 447, 609]],
  ["atlas", "Atlas de sonidos", "Varios artistas", 2017, "24/44.1", "FLAC", "HI-RES", ["dropbox", "tidal"], ["#C2452D", "#2E7F8A"], "Electrónica", 14, 195,
  "Norte|Meridiano|Isla flotante|Trópico|Fosa|Latitud cero|Polos|Deriva|Corriente fría|Paralelo 40|Arrecife|Brújula", [241, 266, 312, 223, 354, 287, 249, 301, 275, 238, 326, 412]],
  ["cobre", "Cobre", "Marea Alta", 2017, "24/44.1", "FLAC", "HI-RES", ["dropbox"], ["#B3623A", "#223A40"], "Indie", 44, 320,
  "Alambre|Cobre|Taller|Chispa|Turno de noche|Hilo a tierra|Pátina", [196, 238, 217, 203, 279, 254, 288]],
  ["paloma", "Vuelo rasante", "Paloma Ruiz", 2024, "24/96", "FLAC", "HI-RES", ["tidal", "pc"], ["#D9789A", "#4C5FA8"], "Pop", 1, 1,
  "Despegue|Vuelo rasante|Sombra en el campo|Viento cruzado|Pista corta|Altura|Aterrizar", [187, 204, 243, 218, 176, 259, 231]],
  ["tren", "El tren de las seis", "Hermanos Lobo", 2009, "16/44.1", "FLAC", "CD", ["jellyfin", "nas"], ["#55606B", "#D8572F"], "Blues", 90, 500,
  "Andén 4|El tren de las seis|Vagón vacío|Maleta de cartón|Silbato|Última parada", [232, 285, 261, 244, 198, 337]],
].map(([id, t, a, y, q, fmt, badge, src, colors, genre, added, played, names, secs]) =>
  ({ id, t, a, y, q, fmt, badge, src, colors, genre, added, played, tr: names.split("|"), d: secs }));
album("atlas").discs = [7, 5];   // cuántas canciones trae cada disco
album("ram").other = { 12: "16/44.1" };
album("animal").pending = [8, 9];   // todavía sin descargar
album("faros").mqa = { from: "96" };   // la búsqueda en segundo plano encontró MQA

/** Álbumes que solo existen en el catálogo de Tidal. `fresh`: hace cuántos días salió, si es una novedad. */
const CATALOG = [
  { id: "c1", t: "Ahí vamos", a: "Gustavo Cerati", y: 2006, q: "24/44.1" }, { id: "c2", t: "Siempre es hoy", a: "Gustavo Cerati", y: 2002, q: "16/44.1" },
  { id: "c3", t: "Fuerza natural", a: "Gustavo Cerati", y: 2009, q: "24/96" }, { id: "c4", t: "Plaza vacía", a: "Clara Vidal", y: 2026, q: "24/96", fresh: 20 },
  { id: "c5", t: "Señales de humo", a: "Radio Norte", y: 2026, q: "24/48", fresh: 41 }, { id: "c6", t: "Islas", a: "Marea Alta", y: 2026, q: "24/96", fresh: 6 },
  { id: "c9", t: "Doble fondo", a: "Paloma Ruiz", y: 2026, q: "24/96", fresh: 83 }, { id: "c10", t: "Vísperas", a: "Las Horas", y: 2026, q: "24/88.2", fresh: 118 }, { id: "c11", t: "Cuarto turno", a: "Nara Quinteto", y: 2026, q: "24/192", fresh: 160 },
  { id: "c7", t: "Humo azul", a: "Trío Ribera", y: 2019, q: "24/96", tr: ["Entrada tarde", "Humo azul", "Mesa del fondo", "Balada sin prisa", "Última ronda"], d: [318, 402, 287, 366, 431] },
  { id: "c8", t: "Sesión del sótano", a: "Nara Quinteto", y: 2022, q: "24/48", tr: ["Prueba de sonido", "Escalera abajo", "Nudo", "Luz de una lámpara"], d: [204, 345, 298, 377] },
].map(c => ({ src: ["tidal"], fmt: "FLAC", badge: c.q.startsWith("24") ? "HI-RES" : "CD", colors: ["#3B2F5C"],
  tr: ["Apertura", "Calle larga", "Dos veces", "Interludio", "Contraluz", "La parte de atrás", "Final"], d: [212, 245, 198, 96, 267, 231, 304], ...c }));
const MIXES = [
  { id: "m1", t: ["Mix de jazz", "Jazz mix"], cover: "train", songs: [["train", 0], ["c7", 1], ["c8", 1], ["train", 3], ["c7", 3], ["c8", 3]] },
  { id: "m2", t: ["Mix de rock en español", "Rock en español mix"], cover: "animal", songs: [["animal", 9], ["clics", 2], ["amor", 8], ["faros", 2], ["artaud", 1], ["norte", 4]] },
  { id: "m3", t: ["Descubrimiento diario", "Daily discovery"], cover: "paloma", songs: [["paloma", 1], ["clara2", 2], ["marea", 6], ["tomas", 1], ["atlas", 2], ["cobre", 4]] },
  { id: "m4", t: ["Mix para la noche", "Night mix"], cover: "c7", songs: [["c7", 4], ["horas", 5], ["bocanada", 7], ["clara", 5], ["ram", 3], ["atlas", 7]] },
];

/** `mix`: cuántas canciones hay en Hi-Res, en calidad CD y con pérdida. `missing`: las que no se encontraron. `account`: es de la cuenta de Tidal y va en Streaming. */
const PLAYLISTS = [
  { id: "liked", mix: [38, 40, 6], n: 84, covers: ["animal", "kob", "bocanada", "amor"],
    songs: [["animal", 1], ["kob", 0], ["bocanada", 7], ["amor", 8], ["marea", 6], ["clics", 2], ["nara", 0], ["paloma", 1], ["faros", 2], ["ram", 4], ["horas2", 2], ["artaud", 0]] },
  { id: "rock", t: "Rock nacional", pins: { "artaud:1": "dropbox" }, desc: ["Los domingos, fuerte", "Sundays, loud"], mix: [16, 24, 2], n: 42, covers: ["clics", "artaud", "animal", "amor"],
    songs: [["animal", 1], ["clics", 2], ["bocanada", 0], ["amor", 0], ["artaud", 1], ["norte", 0], ["animal", 6], ["faros", 2], ["clics", 5], ["amor", 9]] },
  { id: "jazz", t: "Late night jazz", from: "tidal", account: true, readOnly: true, mix: [20, 8, 0], n: 28, covers: ["train", "c7", "c8", "train"],
    songs: [["train", 0], ["c7", 0], ["c8", 1], ["train", 2], ["c7", 3], ["c8", 3], ["train", 3]] },
  { id: "dom", t: "Domingo", from: "spotify", fuzzy: ["clara", 3, "Domingo entero (demo)"], mix: [12, 22, 2], n: 36, covers: ["rumours", "ram", "amor", "bocanada"],
    missing: [["La siesta", "Otoño Eléctrico", 214], ["Pan y café", "Marta Sol", 187], ["Balcón (en vivo)", "Los Faros", 243], ["Lunes no", "Trío Ribera", 201]],
    songs: [["rumours", 1], ["ram", 4], ["clara", 3], ["amor", 4], ["bocanada", 2], ["rumours", 6], ["tomas", 2], ["puente", 1]] },
  { id: "bici", t: "Para salir en bici", desc: ["Rápidas y sin baladas", "Fast ones, no ballads"], mix: [9, 11, 1], n: 21, covers: ["paloma", "norte", "faros", "ram"],
    songs: [["paloma", 0], ["ram", 0], ["norte", 1], ["faros", 1], ["paloma", 3], ["ram", 11], ["marea", 4], ["norte", 0]] },
  { id: "foco", t: "Para concentrarse", from: "tidal", account: true, readOnly: true, mix: [31, 9, 0], n: 40, covers: ["atlas", "ram", "c10", "clara2"],
    songs: [["atlas", 2], ["ram", 9], ["c10", 1], ["clara2", 3], ["atlas", 4], ["c10", 4], ["ram", 3]] },
  { id: "estreno", t: "Lo nuevo de la semana", from: "tidal", account: true, readOnly: true, mix: [28, 2, 0], n: 30, covers: ["c6", "c4", "c9", "c5"],
    songs: [["c6", 0], ["c4", 1], ["c9", 4], ["c5", 0], ["paloma", 1], ["c11", 2]] },
  { id: "setenta", t: "Los setenta", from: "tidal", account: true, readOnly: true, mix: [22, 33, 0], n: 55, covers: ["rumours"],
    songs: [["rumours", 1], ["rumours", 4], ["rumours", 6], ["rumours", 10]] },
  { id: "siesta", t: "Siesta", from: "tidal", account: true, readOnly: true, mix: [14, 4, 0], n: 18, covers: ["clara2", "c7", "c4", "train"],
    songs: [["clara2", 2], ["c7", 3], ["c4", 4], ["train", 3], ["clara2", 5]] },
];

/** Lo que se puede importar aquí: un enlace de cada servicio y los archivos de Dropbox. `total` es lo que trae; `missing`, lo que no se encontró. */
const IMPORTS = {
  Spotify: { t: "Tardes largas", from: "spotify", total: 40, missing: [["Hora dorada", "Otoño Eléctrico", 228], ["Cuadra larga", "Marta Sol", 196], ["Balizas (en vivo)", "Los Faros", 231], ["Vereda sur", "Trío Ribera", 342]], songs: [["paloma", 2], ["marea", 6], ["clara", 2], ["ram", 1], ["faros", 6], ["cobre", 1], ["tomas", 4], ["amor", 8]] },
  "Apple Music": { t: "Camino al trabajo", from: "apple", total: 26, missing: [["Semáforos", "Marta Sol", 184]], songs: [["norte", 0], ["paloma", 0], ["clics", 5], ["ram", 7], ["marea", 0], ["rumours", 4]] },
  Tidal: { t: "Café de la mañana", from: "tidal", total: 22, missing: [], songs: [["clara2", 0], ["clara", 3], ["horas", 3], ["train", 3], ["paloma", 5], ["amor", 4]] },
  "Viaje al sur.m3u8": { t: "Viaje al sur", from: "m3u", file: true, total: 34, missing: [["Ruta 5", "Otoño Eléctrico", 251], ["Kilómetro 700", "Marta Sol", 203], ["Peaje", "Trío Ribera", 188]], songs: [["tren", 1], ["faros", 2], ["norte", 1], ["animal", 9], ["puente", 1], ["marea", 7], ["artaud", 0]] },
  "Fiesta 2019.m3u": { t: "Fiesta 2019", from: "m3u", file: true, total: 58, missing: [["Hasta las seis", "Marta Sol", 214], ["Terraza", "Otoño Eléctrico", 236]], songs: [["ram", 7], ["paloma", 1], ["clics", 9], ["ram", 0], ["rumours", 1], ["tomas", 3], ["atlas", 1]] },
  "Radio.pls": { t: "Radio", from: "m3u", file: true, total: 12, missing: [], songs: [["norte", 0], ["norte", 1], ["norte", 4], ["norte", 6]] },
};

/** Lo que Tidal no entregó entero en la última sincronización: tipo, nombre y motivo. */
const TIDAL_ISSUES = [["kind_album", "Señales de humo", "ts_r_partial"], ["kind_song", "Contraluz", "ts_r_unavailable"], ["kind_artist", "Radio Norte", "ts_r_data"]];

/** Lo que cambió en el enlace de «Domingo»: canciones nuevas y quitadas. */
const UPDATE = { fresh: [["marea", 4], ["paloma", 2]], gone: [["tomas", 2]] };

/** El día en que transcurre la maqueta: el mismo del reloj de `#bandeja`. */
const TODAY = new Date(2026, 11, 24);
/**
 * Lo que sonó, desde lo último: álbum, canción, hora y hace cuántos días. Sin álbum es una canción que ya no está en la biblioteca, y
 * en vez de su número lleva la fuente donde estaba. Los días más viejos se arman solos, siempre iguales.
 */
const HISTORY = [
  ["animal", 1, "21:31", 0], ["animal", 0, "21:27", 0], ["kob", 1, "19:02", 0], ["kob", 0, "18:53", 0], ["paloma", 1, "09:14", 0], ["paloma", 0, "09:11", 0],
  ["bocanada", 2, "23:10", 1], ["bocanada", 0, "22:58", 1], ["marea", 6, "20:41", 1], [null, "nas", "18:02", 1], ["clics", 3, "14:20", 1],
  ["horas2", 2, "22:47", 2], ["amor", 3, "19:35", 2], ["rumours", 1, "18:20", 3], ["ram", 4, "11:05", 3], [null, "dropbox", "21:16", 4], ["clara2", 2, "10:32", 4], ["nara", 0, "00:12", 5],
  ...Array.from({ length: 36 }, (_, k) => 5 + k).flatMap(day => Array.from({ length: day === 5 ? 3 : 11 + day * 7 % 6 }, (_, n) => {
    const pool = ["animal", "bocanada", "clics", "paloma", "animal", "marea", "horas2", "amor", "bocanada", "rumours", "animal", "ram", "clara2", "tomas", "norte", "faros", "clics", "nara", "clara", "cobre"], a = album(pool[(day * 7 + (n >> 1) * 3) % pool.length]), at = 23 * 60 + 20 - n * 47 - day % 5 * 9;
    const time = `${String(Math.floor(at / 60)).padStart(2, "0")}:${String(at % 60).padStart(2, "0")}`;
    return (day * 31 + n) % 53 === 0 ? [null, day % 2 ? "nas" : "dropbox", time, day] : [a.id, (day + n * 2) % a.tr.length, time, day];
  })),
];
/** Lo que sonó este mes y cuántas veces cada álbum. */
const MONTH = HISTORY.filter(r => r[3] < TODAY.getDate());
const monthAlbums = () => Object.entries(MONTH.reduce((n, [a]) => { if (a) n[a] = (n[a] || 0) + 1; return n; }, {})).map(([id, n]) => [album(id), n]).filter(([a]) => !a.hidden).sort((x, y) => y[1] - x[1]);

/** Carpetas dentro de cada fuente que las tiene. */
const FOLDERS = {
  dropbox: ["animal", "amor", "artaud", "rumours", "ram", "marea", "faros", "faros2", "atlas", "cobre"],
  nas: ["animal", "kob", "artaud", "norte", "faros2", "horas", "nara", "tren"],
  pc: ["bocanada", "marea", "norte", "clara", "puente", "horas2", "paloma"],
};

const RESTING = [["Nocturne", "#B9A3E8"], ["Midnight", "#8FB4F0"], ["Forest", "#8FD1A8"], ["Amber", "#F0B86E"], ["Wine", "#E8A0B8"], ["Graphite", "#D6D6DC"]];

/** Las frecuencias que puede llevar una salida, en kHz (`kRates` en WasapiOutput.cpp), hasta la que acepta cada una. */
const RATES = [44.1, 48, 88.2, 96, 176.4, 192, 352.8, 384, 705.6, 768], upTo = max => RATES.filter(r => r <= max);
/**
 * Salidas de sonido. `kind`: usb, bt, jack, spk o dlna. `rates`: lo que acepta en exclusivo (o el equipo, por DLNA). `dop`: acepta
 * DSD empaquetado como DoP; hasta cuál, lo dicen sus frecuencias. El Q11 llega a 384 kHz: DSD256 por DoP no le cabe.
 */
const OUTPUTS = [
  { id: "q11", name: "FiiO Q11", short: "Q11", kind: "usb", icon: "usb", dop: true, rates: upTo(384) },
  { id: "xm5", name: "WH-1000XM5", short: "XM5", kind: "bt", icon: "bt" },
  { id: "jack", name: ["Audífonos", "Headphones"], kind: "jack", icon: "phones", device: "Realtek HD Audio", rates: [44.1, 48, 96, 192] },
  { id: "spk", name: ["Altavoces del PC", "PC speakers"], short: ["Altavoces", "Speakers"], kind: "spk", icon: "speaker", device: "Realtek HD Audio", rates: [44.1, 48, 96, 192] },
  { id: "sala", name: ["Equipo de la sala", "Living room stereo"], short: ["Sala", "Living room"], kind: "dlna", icon: "network", rates: upTo(192), at: "192.168.1.31" },
  { id: "cocina", name: ["Parlante de la cocina", "Kitchen speaker"], short: ["Cocina", "Kitchen"], kind: "dlna", icon: "network", rates: upTo(192), at: "192.168.1.32" },
];
const OLD_DAC = { id: "dc03", name: "iBasso DC03 Pro", kind: "usb", icon: "usb", dop: true, rates: upTo(384) };

const BANDS = { 5: [60, 230, 910, 3600, 14000], 10: [31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000], 15: [25, 40, 63, 100, 160, 250, 400, 630, 1000, 1600, 2500, 4000, 6300, 10000, 16000] };
/** Los presets incluidos: los mismos de `Eq.BUILT_IN` en Android, con la ganancia de sus 10 bandas. */
const PRESETS = [
  ["flat", [0, 0, 0, 0, 0, 0, 0, 0, 0, 0]], ["bass", [5, 4, 3, 1.5, 0, 0, 0, 0, 0, 0]], ["vocal", [-2, -1.5, -1, 0, 1.5, 3, 3, 2, .5, 0]],
  ["soft", [0, 0, 0, 0, 0, 0, -.5, -1.5, -3, -4]], ["loudness", [5, 4, 2, 0, -1, -1, 0, 1.5, 3, 4]], ["clarity", [0, 0, -1, -1.5, -1, 0, 1.5, 3, 3, 2]],
].map(([name, g]) => ({ name, kind: "10", g }));
/** Un preset que la persona ya guardó. Los suyos conservan su tipo, sus bandas y su preamplificación (`Eq.Preset`). */
const OWN_PRESET = { name: "HD 650 (AutoEQ)", kind: "10", g: [3.2, 2.1, 0, -1.4, -.8, 0, 1.6, 3.4, -2.1, 1.2], pre: null };
const HEADPHONES = [["Sennheiser HD 600", "oratory1990"], ["Sennheiser HD 650", "oratory1990"], ["Sennheiser HD 560S", "Rtings"], ["Sony WH-1000XM5", "oratory1990"], ["FiiO FH3", "crinacle"],
  ["Beyerdynamic DT 770 Pro", "oratory1990"], ["AKG K371", "oratory1990"], ["Moondrop Aria", "crinacle"], ["HiFiMAN Sundara", "oratory1990"], ["Audio-Technica ATH-M50x", "Rtings"], ["Etymotic ER4XR", "crinacle"]];

// Letra escrita para esta maqueta: no es la de ninguna canción.
const LYRICS = [[8, "Dejé la radio encendida en el pasillo"], [15, "y una lámpara a medio apagar"], [23, "por si volvías con la noche en los bolsillos"], [31, "y no supieras dónde entrar"],
  [44, "Hay un reloj que cuenta para atrás"], [52, "y un tren que pasa sin llamar"], [61, "yo guardo el ruido de la calle en un cajón"], [70, "por si hace falta para bailar"],
  [88, "Súbele un poco, que no se oye el mar"], [97, "súbele un poco más"], [106, "que la ciudad duerme del lado del jardín"], [116, "y aquí nadie se quiere acostar"],
  [138, "Dejé tu nombre escrito en la ventana"], [147, "con el invierno por papel"], [157, "si sale el sol lo borra la mañana"], [166, "si vuelve el frío, vuelve él"],
  [184, "Súbele un poco, que no se oye el mar"], [193, "súbele un poco más"], [203, "que la ciudad duerme del lado del jardín"], [214, "y aquí nadie se quiere acostar"], [236, "Nadie se quiere acostar"]];

function album(id) { return ALBUMS.find(a => a.id === id) || (typeof CATALOG === "undefined" ? undefined : CATALOG.find(a => a.id === id)); }
/** Los álbumes de las fuentes conectadas. Si ninguna de las propias trae datos de ejemplo, los que sobran pasan a ser de la primera. */
const owned = () => ALBUMS.filter(a => !a.hidden);
function matchSources(ids) {
  for (const a of ALBUMS) { a.all = a.all || a.src; a.src = a.all.filter(id => ids.includes(id)); a.hidden = !a.src.length; }
  const spare = ids.find(id => !isTidal(id)), none = spare && !ALBUMS.some(a => !a.hidden && isOwn(a));
  for (const a of ALBUMS) if (a.hidden) { a.src = none ? [spare] : a.all; a.hidden = !none; }
}
const artists = () => [...new Set(owned().map(a => a.a))].sort((a, b) => a.localeCompare(b));
const albumsBy = artist => { const mine = owned().filter(a => a.a === artist); return (mine.length ? mine : ALBUMS.filter(a => a.a === artist)).sort((a, b) => b.y - a.y); };
