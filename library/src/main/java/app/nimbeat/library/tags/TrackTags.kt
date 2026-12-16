// Portado de Mod Aurora (sp0ts/ModAurora, lector de etiquetas de Dropbox), Apache 2.0. Ver D-91 y el README.
package app.nimbeat.library.tags

/** What a file's own tags and stream header say. Blank text and zero numbers mean "not in the file". */
data class TrackTags(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArtist: String = "",
    val genre: String = "",
    val year: Int = 0,
    val track: Int = 0,
    val disc: Int = 0,
    val durationMs: Long = 0,
    val sampleRate: Int = 0,
    val bitDepth: Int = 0,
    val channels: Int = 0,
    val bitrateKbps: Int = 0,
    val replayGainTrack: Float = 0f,
    val replayGainAlbum: Float = 0f,
    val isrc: String = "",           // Nimbeat: para emparejar copias (D-52)
    val mbRecording: String = "",    // Nimbeat: id de grabación de MusicBrainz (D-52)
    /** Nimbeat (D-133): letra incrustada; si es sincronizada, en formato LRC. Vacía si el archivo no trae. */
    val lyrics: String = "",
)

class TagResult(val tags: TrackTags, val picture: ByteArray?)

/** Collects fields from any tag format; the first value seen for single fields wins, lists keep every distinct value. */
internal class TagBuilder {
    var title = ""
    val artists = LinkedHashSet<String>()
    var album = ""
    val albumArtists = LinkedHashSet<String>()
    val genres = LinkedHashSet<String>()
    var year = 0
    private var originalYear = 0
    var track = 0
    var disc = 0
    var durationMs = 0L
    var sampleRate = 0
    var bitDepth = 0
    var channels = 0
    var bitrateKbps = 0
    var rgTrack: Float? = null
    var rgAlbum: Float? = null
    var isrc = ""
    var mbRecording = ""
    /** Nimbeat (D-133): la letra incrustada; una sincronizada gana a una sin tiempos. */
    var lyrics = ""
    /** Base64 FLAC picture blocks from Ogg comments, decoded only when the album needs a cover. */
    val pictureBlocks = ArrayList<String>()

    val hasText: Boolean get() = title.isNotBlank() || artists.isNotEmpty() || album.isNotBlank()

    /** A Vorbis/APE style field (KEY=value); ID3 and MP4 map their ids onto these keys. */
    fun field(rawKey: String, rawValue: String) {
        val value = rawValue.trim().trimEnd('\u0000').trim()
        if (value.isEmpty()) return
        when (rawKey.trim().uppercase()) {
            "TITLE" -> if (title.isEmpty()) title = value
            "ARTIST" -> artists += value
            "ALBUM" -> if (album.isEmpty()) album = value
            "ALBUMARTIST", "ALBUM ARTIST", "ALBUM_ARTIST", "BAND" -> albumArtists += value
            "GENRE" -> genres += genreName(value)
            "DATE", "YEAR" -> if (year == 0) year = yearOf(value)
            "ORIGINALDATE", "ORIGINALYEAR" -> if (originalYear == 0) originalYear = yearOf(value)
            "TRACKNUMBER", "TRACK" -> if (track == 0) track = numberOf(value)
            "DISCNUMBER", "DISC" -> if (disc == 0) disc = numberOf(value)
            "REPLAYGAIN_TRACK_GAIN" -> if (rgTrack == null) rgTrack = gainOf(value)
            "REPLAYGAIN_ALBUM_GAIN" -> if (rgAlbum == null) rgAlbum = gainOf(value)
            "METADATA_BLOCK_PICTURE" -> pictureBlocks += value
            "ISRC", "TSRC" -> if (isrc.isEmpty()) isrc = value.uppercase().filter { it.isLetterOrDigit() }
            "MUSICBRAINZ_TRACKID", "MUSICBRAINZ TRACK ID" -> if (mbRecording.isEmpty()) mbRecording = value.lowercase()
            "LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS", "UNSYNCED_LYRICS", "SYNCEDLYRICS", "SYNCED LYRICS", "LYRICS_SYNCED" ->
                if (lyrics.isEmpty() || (!hasTimes(lyrics) && hasTimes(value))) lyrics = value.replace("\r\n", "\n").replace('\r', '\n')
        }
    }

    /** Fill what this builder lacks from another source of the same file (ID3 inside WAV beside its INFO list). */
    fun fillFrom(o: TagBuilder) {
        if (title.isEmpty()) title = o.title
        if (artists.isEmpty()) artists += o.artists
        if (album.isEmpty()) album = o.album
        if (albumArtists.isEmpty()) albumArtists += o.albumArtists
        if (genres.isEmpty()) genres += o.genres
        if (year == 0) year = o.year
        if (originalYear == 0) originalYear = o.originalYear
        if (track == 0) track = o.track
        if (disc == 0) disc = o.disc
        if (rgTrack == null) rgTrack = o.rgTrack
        if (rgAlbum == null) rgAlbum = o.rgAlbum
        if (durationMs == 0L) durationMs = o.durationMs
        if (isrc.isEmpty()) isrc = o.isrc
        if (mbRecording.isEmpty()) mbRecording = o.mbRecording
        if (lyrics.isEmpty()) lyrics = o.lyrics
    }

    fun build() = TrackTags(
        title = title,
        artist = artists.joinToString("; "),
        album = album,
        albumArtist = albumArtists.joinToString("; "),
        genre = genres.filter { it.isNotBlank() }.joinToString("; "),
        year = if (year != 0) year else originalYear,
        track = track,
        disc = disc,
        durationMs = durationMs,
        sampleRate = sampleRate,
        bitDepth = bitDepth,
        channels = channels,
        bitrateKbps = bitrateKbps,
        replayGainTrack = rgTrack ?: 0f,
        replayGainAlbum = rgAlbum ?: 0f,
        isrc = isrc,
        mbRecording = mbRecording,
        lyrics = lyrics,
    )

    companion object {
        private val YEAR = Regex("""(\d{4})""")
        private val LEADING_NUMBER = Regex("""^\s*(\d{1,4})""")
        private val GAIN = Regex("""[-+]?\d+(?:[.,]\d+)?""")
        private val GENRE_REF = Regex("""^\((\d{1,3})\)(.*)$""")
        private val LRC_TIME = Regex("""\[\d{1,3}:\d{2}""")

        /** Si un texto de letra trae marcas de tiempo LRC ([mm:ss…]). */
        fun hasTimes(text: String) = LRC_TIME.containsMatchIn(text)

        fun yearOf(value: String): Int = YEAR.find(value)?.groupValues?.get(1)?.toInt()?.takeIf { it in 1000..2999 } ?: 0
        fun numberOf(value: String): Int = LEADING_NUMBER.find(value)?.groupValues?.get(1)?.toInt() ?: 0
        fun gainOf(value: String): Float? = GAIN.find(value)?.value?.replace(',', '.')?.toFloatOrNull()

        /** "(17)", "17" and "(17)Rock" are ID3v1 genre numbers. */
        fun genreName(value: String): String {
            GENRE_REF.matchEntire(value)?.let { m ->
                return m.groupValues[2].trim().ifEmpty { ID3V1_GENRES.getOrNull(m.groupValues[1].toInt()) ?: value }
            }
            value.toIntOrNull()?.let { return ID3V1_GENRES.getOrNull(it) ?: value }
            return value
        }

        val ID3V1_GENRES = listOf(
            "Blues", "Classic Rock", "Country", "Dance", "Disco", "Funk", "Grunge", "Hip-Hop", "Jazz", "Metal",
            "New Age", "Oldies", "Other", "Pop", "R&B", "Rap", "Reggae", "Rock", "Techno", "Industrial",
            "Alternative", "Ska", "Death Metal", "Pranks", "Soundtrack", "Euro-Techno", "Ambient", "Trip-Hop", "Vocal", "Jazz+Funk",
            "Fusion", "Trance", "Classical", "Instrumental", "Acid", "House", "Game", "Sound Clip", "Gospel", "Noise",
            "Alternative Rock", "Bass", "Soul", "Punk", "Space", "Meditative", "Instrumental Pop", "Instrumental Rock", "Ethnic", "Gothic",
            "Darkwave", "Techno-Industrial", "Electronic", "Pop-Folk", "Eurodance", "Dream", "Southern Rock", "Comedy", "Cult", "Gangsta",
            "Top 40", "Christian Rap", "Pop/Funk", "Jungle", "Native American", "Cabaret", "New Wave", "Psychedelic", "Rave", "Showtunes",
            "Trailer", "Lo-Fi", "Tribal", "Acid Punk", "Acid Jazz", "Polka", "Retro", "Musical", "Rock & Roll", "Hard Rock",
        )
    }
}
