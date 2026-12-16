package app.nimbeat.library.playlists

import app.nimbeat.library.Library
import app.nimbeat.library.Names
import app.nimbeat.library.db.LibraryDao
import app.nimbeat.library.db.TrackEntity
import java.net.URLDecoder
import kotlin.math.abs

/** Una canción tal como viene en una playlist importada (M3U, CSV, Spotify, Tidal…). */
data class Candidate(
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0,
    val isrc: String = "",
    val mbRecording: String = "",
    val path: String = "",
)

/** Una playlist leída de afuera, antes de guardarla. */
data class ImportedPlaylist(val name: String, val items: List<Candidate>, val ref: String = "")

/** Cómo se emparejó una canción (D-52). */
object Match {
    const val MBID = "MBID"
    const val ISRC = "ISRC"
    const val PATH = "RUTA"
    const val DATA = "DATOS"
    const val FUZZY = "APROX"
    const val MANUAL = "MANO"
}

/**
 * Emparejamiento (D-52): busca en la biblioteca la canción de una playlist importada, en orden:
 * id de grabación de MusicBrainz → ISRC → ruta del archivo (M3U/PLS) → artista y título (con el álbum y la duración
 * para elegir entre versiones) → aproximado (título sin "Remastered", "Live"…, un artista en común y la duración ±3 s).
 * Si nada coincide queda sin emparejar y se puede vincular a mano.
 */
class PlaylistMatcher(private val dao: LibraryDao) {
    data class Found(val track: TrackEntity, val by: String)

    fun match(c: Candidate): Found? {
        if (c.mbRecording.isNotBlank()) best(dao.tracksByMbid(c.mbRecording.lowercase()), c)?.let { return Found(it, Match.MBID) }
        val isrc = c.isrc.uppercase().filter { it.isLetterOrDigit() }
        if (isrc.isNotEmpty()) best(dao.tracksByIsrc(isrc), c)?.let { return Found(it, Match.ISRC) }
        if (c.path.isNotBlank()) byPath(c.path, c.title)?.let { return Found(it, Match.PATH) }
        val titles = titleVariants(c.title)
        val artists = artistVariants(c.artist)
        val byData = artists.flatMap { a -> titles.flatMap { t -> dao.tracksByKey(Names.key(a) + "|" + Names.key(t)) } }.distinctBy { it.id }
        best(byData, c, maxDiffMs = 15_000)?.let { return Found(it, Match.DATA) }
        return fuzzy(c, titles, artists)?.let { Found(it, Match.FUZZY) }
    }

    /** Entre varias, la del mismo álbum y después la de duración más parecida (si la playlist la trae). */
    private fun best(list: List<TrackEntity>, c: Candidate, maxDiffMs: Long = Long.MAX_VALUE): TrackEntity? {
        if (list.isEmpty()) return null
        val album = Names.key(c.album)
        val ok = list.filter { c.durationMs <= 0 || it.durationMs <= 0 || abs(it.durationMs - c.durationMs) <= maxDiffMs }
        return ok.sortedWith(compareBy<TrackEntity>(
            { if (album.isNotEmpty() && titleVariants(it.album).any { a -> Names.key(a) == album }) 0 else 1 },
            { if (c.durationMs > 0 && it.durationMs > 0) abs(it.durationMs - c.durationMs) else 0 },
            { it.id },
        )).firstOrNull()
    }

    /** El archivo con el mismo nombre cuya ruta coincide en más carpetas desde el final. */
    private fun byPath(raw: String, title: String): TrackEntity? {
        val parts = cleanPath(raw).split('/').filter { it.isNotBlank() }
        val name = parts.lastOrNull() ?: return null
        val escaped = name.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        val found = dao.instancesByFileName(name, "%/$escaped")
        if (found.isEmpty()) return null
        fun score(path: String): Int {
            val p = path.split('/').filter { it.isNotBlank() }
            var n = 0
            while (n < p.size && n < parts.size && p[p.size - 1 - n].equals(parts[parts.size - 1 - n], ignoreCase = true)) n++
            return n
        }
        val scored = found.groupBy { score(it.path) }.maxBy { it.key }
        val ids = scored.value.mapNotNull { it.trackId }.distinct()
        // El mismo nombre en varias carpetas sin otra pista: no se adivina (sigue por artista y título).
        if (ids.size != 1 && scored.key < 2) return null
        val t = ids.firstOrNull()?.let(dao::track) ?: return null
        // Solo el nombre del archivo coincide: además el título tiene que ser el mismo (si la playlist lo dice).
        if (scored.key < 2 && title.isNotBlank() &&
            titleVariants(t.title).map(Names::key).intersect(titleVariants(title).map(Names::key).toSet()).isEmpty()) return null
        return t
    }

    private fun fuzzy(c: Candidate, titles: List<String>, artists: List<String>): TrackEntity? {
        val title = titles.last()
        val query = Library.ftsQuery("$title ${artists.firstOrNull().orEmpty()}")
        if (query.isBlank()) return null
        val wantTitle = titles.map(Names::key).toSet()
        val wantArtists = artists.map(Names::key).filter { it.isNotEmpty() }
        val list = runCatching { dao.tracksMatching(query) }.getOrDefault(emptyList()).filter { t ->
            titleVariants(t.title).any { Names.key(it) in wantTitle } &&
                artistVariants(t.artist).map(Names::key).any { a -> wantArtists.any { w -> a == w || a.contains(w) || w.contains(a) } }
        }
        return best(list, c, maxDiffMs = 3_000)
    }

    companion object {
        private val VERSION_WORDS = "remaster|remastered|remasterizado|live|en vivo|en directo|mono|stereo|version|versión|edit|" +
            "radio edit|mix|remix|deluxe|bonus|single|demo|acoustic|acústico|explicit|album version"
        private val DASH_SUFFIX = Regex("""\s+[-–—]\s+[^-–—]*\b($VERSION_WORDS)\b.*$""", RegexOption.IGNORE_CASE)
        private val BRACKETS = Regex("""\s*[(\[][^)\]]*\b($VERSION_WORDS)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)

        /** El título sin "feat." y, además, sin "- Remastered 2011", "(Live)"… */
        fun titleVariants(title: String): List<String> {
            val clean = Names.featuring(title).first.trim()
            val bare = BRACKETS.replace(DASH_SUFFIX.replace(clean, ""), "").trim()
            return listOf(clean, bare).filter { it.isNotEmpty() }.distinct().ifEmpty { listOf(title) }
        }

        /** Los artistas de un texto de servicio: "A, B & C", "A; B", "A feat. B". */
        fun artistVariants(artist: String): List<String> {
            val split = Names.splitArtists(artist)
            val more = artist.split(Regex("""\s*(?:,|&|\bx\b|\band\b|\by\b)\s*""", RegexOption.IGNORE_CASE)).map { it.trim() }.filter { it.isNotEmpty() }
            return (split + more + listOf(artist.trim())).filter { Names.key(it).isNotEmpty() }.distinctBy { Names.key(it) }
        }

        /** Una ruta de M3U normalizada: barras "/", sin "file://", sin unidad de Windows y con %20 → espacio. */
        fun cleanPath(raw: String): String {
            var p = raw.trim().replace('\\', '/')
            if (p.startsWith("file:", ignoreCase = true)) {
                p = p.substringAfter("file:").trimStart('/')
                p = runCatching { URLDecoder.decode(p.replace("+", "%2B"), "UTF-8") }.getOrDefault(p)
            }
            return p.replace(Regex("^[A-Za-z]:/"), "")
        }
    }
}
