package app.nimbeat.library.playlists

/**
 * CSV exportados de servicios (D-55): Exportify (Spotify), TuneMyMusic y Soundiiz (Spotify, Apple Music, Tidal,
 * YouTube Music…). Se reconocen las columnas por su nombre, en cualquier orden, con coma, punto y coma o tabulador.
 * Si hay columna de playlist, salen varias playlists de un solo archivo.
 */
object CsvPlaylists {
    private val TITLE = setOf("track name", "track", "title", "song", "song name", "name", "track title", "titulo", "título", "nombre")
    private val ARTIST = setOf("artist name(s)", "artist name", "artist names", "artist", "artists", "artista", "artistas")
    private val ALBUM = setOf("album name", "album", "album title", "álbum")
    private val DURATION_MS = setOf("duration (ms)", "duration_ms", "duration ms", "track duration (ms)")
    private val DURATION = setOf("duration", "length", "time", "duración")
    private val ISRC = setOf("isrc")
    private val PLAYLIST = setOf("playlist name", "playlist", "playlist title")

    fun parse(defaultName: String, text: String): List<ImportedPlaylist> {
        val lines = text.removePrefix("﻿").lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return emptyList()
        val sep = listOf(',', ';', '\t').maxBy { c -> lines[0].count { it == c } }
        val rows = records(text.removePrefix("﻿"), sep).filter { r -> r.any { it.isNotBlank() } }
        if (rows.size < 2) return emptyList()
        val header = rows[0].map { it.trim().lowercase() }
        fun col(names: Set<String>) = header.indexOfFirst { it in names }
        val title = col(TITLE).takeIf { it >= 0 } ?: return emptyList()
        val artist = col(ARTIST)
        val album = col(ALBUM)
        val durMs = col(DURATION_MS)
        val dur = col(DURATION)
        val isrc = col(ISRC)
        val playlist = col(PLAYLIST)
        val groups = LinkedHashMap<String, MutableList<Candidate>>()
        for (r in rows.drop(1)) {
            fun at(i: Int) = if (i in r.indices) r[i].trim() else ""
            val t = at(title).ifEmpty { continue }
            val ms = at(durMs).toLongOrNull() ?: duration(at(dur))
            val name = at(playlist).ifEmpty { defaultName }
            groups.getOrPut(name) { ArrayList() } += Candidate(t, at(artist), at(album), ms, at(isrc))
        }
        return groups.map { (n, items) -> ImportedPlaylist(n, items) }
    }

    /** "3:45", "1:02:03", "225" (segundos) o "225000" (ms). */
    private fun duration(s: String): Long {
        if (s.isBlank()) return 0
        if (':' in s) return s.split(':').fold(0L) { acc, p -> acc * 60 + (p.trim().toLongOrNull() ?: return 0) } * 1000
        val n = s.toDoubleOrNull() ?: return 0
        return if (n > 20_000) n.toLong() else (n * 1000).toLong()
    }

    /** Registros CSV con comillas ("a, b", comillas dobles "" y saltos de línea dentro de un campo). */
    internal fun records(text: String, sep: Char): List<List<String>> {
        val out = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && i + 1 < text.length && text[i + 1] == '"' -> { field.append('"'); i++ }
                c == '"' -> quoted = !quoted
                !quoted && c == sep -> { row += field.toString(); field.clear() }
                !quoted && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    row += field.toString(); field.clear(); out += row; row = ArrayList()
                }
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) { row += field.toString(); out += row }
        return out
    }
}
