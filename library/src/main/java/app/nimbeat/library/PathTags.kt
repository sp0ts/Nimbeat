// Portado de Mod Aurora (sp0ts/ModAurora, DropboxPathTags), Apache 2.0. Ver D-91 y el README.
package app.nimbeat.library

/** Metadata guessed from a path like "Artist/Album/01 - Title.flac", the fallback when a file has no tags. */
data class PathGuess(val title: String, val artist: String, val album: String, val track: Int, val disc: Int)

/** En Nimbeat lo que falta queda vacío: [Librarian] pone "Artista desconocido" o "Álbum desconocido". */
object PathTags {

    private val DISC_FOLDER = Regex("""(?i)^(?:cd|disc|disk|disco)\s*[-_.]?\s*(\d{1,2})$""")
    // "1-02 Title", "02 - Title", "02. Title", "02_Title", "102 Title" stays a title when it has no separator after digits
    private val NUMBERED = Regex("""^(?:(\d{1,2})[-.])?(\d{1,3})\s*(?:[-._)]\s*|\s+)(.+)$""")

    fun parse(relativePath: String): PathGuess {
        val parts = relativePath.split('/').filter { it.isNotBlank() }
        val fileName = parts.lastOrNull().orEmpty()
        var folders = parts.dropLast(1)
        var disc = 0
        DISC_FOLDER.matchEntire(folders.lastOrNull().orEmpty())?.let {
            disc = it.groupValues[1].toInt()
            folders = folders.dropLast(1)
        }
        var artist = ""
        var album = ""
        when {
            folders.size >= 2 -> { artist = folders[folders.size - 2]; album = folders.last() }
            folders.size == 1 -> {
                val split = folders[0].split(" - ", limit = 2)
                if (split.size == 2) { artist = split[0]; album = split[1] } else album = folders[0]
            }
        }

        var title = fileName.substringBeforeLast('.').ifBlank { fileName }
        var track = 0
        NUMBERED.matchEntire(title)?.let { m ->
            track = m.groupValues[2].toInt()
            if (m.groupValues[1].isNotEmpty() && disc == 0) disc = m.groupValues[1].toInt()
            title = m.groupValues[3]
        }
        // "Artist - Title" in the file name: use it when the folders gave no artist, drop it when it repeats the folder
        val dash = title.split(" - ", limit = 2)
        if (dash.size == 2) {
            if (artist.isBlank()) { artist = dash[0]; title = dash[1] }
            else if (dash[0].trim().equals(artist.trim(), ignoreCase = true)) title = dash[1]
        }
        return PathGuess(
            title = title.trim().ifBlank { fileName },
            artist = artist.trim(),
            album = album.trim(),
            track = track,
            disc = disc,
        )
    }
}
