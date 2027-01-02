#!/usr/bin/env node
// Pasa los datos inventados de la maqueta (docs/windows/maqueta/codigo/datos.js) a Nimbeat.Core/Sample/muestra.json, que es lo que
// `Nimbeat.exe --muestra` escribe en una base nueva. Uso: node windows/muestra.mjs
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const root = path.join(path.dirname(fileURLToPath(import.meta.url)), "..");
const source = fs.readFileSync(path.join(root, "docs/windows/maqueta/codigo/datos.js"), "utf8");
const D = new Function("const S = { sources: [] };" + source + ";return { SOURCES, ALBUMS, CATALOG, PLAYLISTS, HISTORY, LYRICS };")();

const songs = list => list.map(([album, i]) => [album, i]);
const out = {
  sources: D.SOURCES.map(s => ({ id: s.id, kind: { pc: "LOCAL", dropbox: "DROPBOX", smb: "SMB", tidal: "TIDAL", jellyfin: "JELLYFIN" }[s.kind], name: s.name, root: s.at })),
  albums: D.ALBUMS.map(a => ({ id: a.id, title: a.t, artist: a.a, year: a.y, quality: a.q, format: a.fmt, sources: a.src, colors: a.colors, genre: a.genre, added: a.added, played: a.played,
    songs: a.tr, seconds: a.d, discs: a.discs ?? [], mqa: a.mqa ? +a.mqa.from : 0 })),
  // Solo para las playlists de la cuenta: sus canciones no están en la biblioteca.
  catalog: D.CATALOG.map(a => ({ id: a.id, title: a.t, artist: a.a, songs: a.tr, seconds: a.d })),
  liked: songs(D.PLAYLISTS[0].songs),
  playlists: D.PLAYLISTS.slice(1).map(p => ({ name: p.t, description: p.desc?.[0] ?? "", origin: p.account ? "TIDAL_SYNC" : { spotify: "SPOTIFY" }[p.from] ?? "NIMBEAT", songs: songs(p.songs), missing: p.missing ?? [] })),
  history: D.HISTORY.filter(h => h[0]).map(([album, i, at, days]) => [album, i, at, days]),
  lyrics: D.LYRICS,
  downloaded: ["animal", "clics", "rumours", "faros2", "tomas"],
};
fs.writeFileSync(path.join(root, "windows/Nimbeat.Core/Sample/muestra.json"), JSON.stringify(out) + "\n");
console.log(`${out.albums.length} álbumes, ${out.playlists.length} playlists, ${out.history.length} escuchas`);
