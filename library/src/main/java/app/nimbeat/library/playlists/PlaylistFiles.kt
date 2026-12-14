package app.nimbeat.library.playlists

import app.nimbeat.library.PathTags

/** Archivos de playlist (D-54): M3U, M3U8 y PLS, y CSV exportados de Spotify, Apple Music, Tidal… */
object PlaylistFiles {
    val EXTENSIONS = setOf("m3u", "m3u8", "pls", "csv")

    /** Lee un archivo según su extensión. Un CSV puede traer varias playlists (columna "Playlist name"). */
    fun parse(fileName: String, text: String): List<ImportedPlaylist> {
        val name = fileName.substringAfterLast('/').substringBeforeLast('.').ifBlank { "Playlist" }
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "pls" -> listOf(parsePls(name, text))
            "csv" -> CsvPlaylists.parse(name, text)
            else -> listOf(parseM3u(name, text))
        }.filter { it.items.isNotEmpty() }
    }

    /** M3U/M3U8: rutas (relativas, absolutas o de Windows), con #EXTINF:segundos,Artista - Título si lo trae. */
    fun parseM3u(name: String, text: String): ImportedPlaylist {
        var title = name
        val items = ArrayList<Candidate>()
        var info: Pair<Long, String>? = null
        for (raw in text.removePrefix("﻿").lines()) {
            val line = raw.trim()
            when {
                line.isEmpty() -> {}
                line.startsWith("#PLAYLIST:", ignoreCase = true) -> title = line.substringAfter(':').trim().ifEmpty { title }
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    val body = line.substringAfter(':')
                    val secs = body.substringBefore(',').trim().substringBefore(' ').toDoubleOrNull() ?: -1.0
                    info = (if (secs > 0) (secs * 1000).toLong() else 0L) to body.substringAfter(',', "").trim()
                }
                line.startsWith("#") -> {}
                line.startsWith("http://", true) || line.startsWith("https://", true) -> info = null   // radios: no son archivos
                else -> { items += candidateFor(line, info); info = null }
            }
        }
        return ImportedPlaylist(title, items)
    }

    /** PLS: FileN=, TitleN= ("Artista - Título") y LengthN= (segundos). */
    fun parsePls(name: String, text: String): ImportedPlaylist {
        val map = HashMap<String, String>()
        text.lines().forEach { l -> val i = l.indexOf('='); if (i > 0) map[l.substring(0, i).trim().lowercase()] = l.substring(i + 1).trim() }
        val n = map.keys.mapNotNull { k -> k.removePrefix("file").takeIf { k.startsWith("file") }?.toIntOrNull() }.sorted()
        val items = n.mapNotNull { i ->
            val file = map["file$i"] ?: return@mapNotNull null
            if (file.startsWith("http", true)) return@mapNotNull null
            val secs = map["length$i"]?.toLongOrNull() ?: -1
            candidateFor(file, (if (secs > 0) secs * 1000 else 0L) to map["title$i"].orEmpty())
        }
        return ImportedPlaylist(name, items)
    }

    /** Con la ruta, más lo que diga #EXTINF; si no trae nada, artista, álbum y título salen de la ruta. */
    private fun candidateFor(path: String, info: Pair<Long, String>?): Candidate {
        val clean = PlaylistMatcher.cleanPath(path)
        val fromPath = PathTags.parse(clean)
        val text = info?.second.orEmpty()
        val (artist, title) = if (" - " in text) text.substringBefore(" - ").trim() to text.substringAfter(" - ").trim()
            else fromPath.artist to (text.ifEmpty { fromPath.title })
        return Candidate(title = title, artist = artist, album = fromPath.album, durationMs = info?.first ?: 0, path = path)
    }
}
