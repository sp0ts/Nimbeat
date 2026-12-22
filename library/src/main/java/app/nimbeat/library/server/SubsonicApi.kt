package app.nimbeat.library.server

import app.nimbeat.library.tr

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.InputStream
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Navidrome, Subsonic, Airsonic, Gonic y demás compatibles (API Subsonic 1.16 con lo de OpenSubsonic si está).
 * La clave nunca viaja: cada pedido lleva md5(clave + sal) con una sal nueva. Los servidores con LDAP no aceptan eso
 * (error 41) y entonces se envía la clave codificada, como pide la API.
 */
class SubsonicApi(
    private val http: OkHttpClient,
    baseUrl: String,
    private val user: String,
    private val password: String,
) : ServerApi {
    private val base: HttpUrl = normalizeUrl(baseUrl)
    @Volatile private var plainAuth = false
    /** Sin permiso de descarga: se pide el original con stream?format=raw (también sin convertir). */
    @Volatile private var useStream = false
    private val random = SecureRandom()

    private fun url(method: String, params: List<Pair<String, String>> = emptyList()): HttpUrl {
        val b = base.newBuilder().addPathSegment("rest").addPathSegment(method)
            .addQueryParameter("u", user).addQueryParameter("v", "1.16.1").addQueryParameter("c", CLIENT).addQueryParameter("f", "json")
        if (plainAuth) {
            b.addQueryParameter("p", "enc:" + password.toByteArray().joinToString("") { "%02x".format(it) })
        } else {
            val salt = ByteArray(8).also(random::nextBytes).joinToString("") { "%02x".format(it) }
            b.addQueryParameter("t", md5(password + salt)).addQueryParameter("s", salt)
        }
        params.forEach { (k, v) -> b.addQueryParameter(k, v) }
        return b.build()
    }

    private suspend fun get(method: String, vararg params: Pair<String, String>): JSONObject = withContext(Dispatchers.IO) {
        val o = http.call(Request.Builder().url(url(method, params.toList())).build()).jsonOrThrow("Subsonic")
        val r = o.optJSONObject("subsonic-response") ?: throw ServerException(tr("No parece un servidor Subsonic o Navidrome", "This doesn't look like a Subsonic or Navidrome server"))
        if (r.str("status") != "failed") return@withContext r
        val e = r.optJSONObject("error") ?: JSONObject()
        val code = e.optInt("code")
        val msg = e.str("message")
        when {
            code == 41 && !plainAuth -> { plainAuth = true; get(method, *params) }
            code == 40 || code == 41 || code == 44 -> throw ServerAuthException(tr("Usuario o clave no válidos", "Invalid user or password"))
            code == 50 -> throw ServerException(tr("La cuenta no tiene permiso: $msg", "The account has no permission: $msg"), 403)
            code == 70 -> throw ServerException(tr("No encontrado: $msg", "Not found: $msg"), 404)
            else -> throw ServerException(tr("El servidor dijo: $msg (código $code)", "The server said: $msg (code $code)"))
        }
    }

    override suspend fun info(): ServerInfo {
        val r = get("ping")
        val type = r.str("type")
        val product = when (type.lowercase()) {
            "" -> "Subsonic"
            "navidrome" -> "Navidrome"
            else -> type.replaceFirstChar { it.uppercase() }
        }
        return ServerInfo(product, r.str("serverVersion").ifEmpty { r.str("version") }, product)
    }

    override suspend fun tracks(onProgress: (Int) -> Unit): List<ServerTrack> {
        // Los álbumes dan el artista del álbum (la API clásica no lo trae en cada canción).
        val albums = HashMap<String, JSONObject>()
        var offset = 0
        while (true) {
            val page = get("getAlbumList2", "type" to "alphabeticalByName", "size" to PAGE.toString(), "offset" to offset.toString())
                .optJSONObject("albumList2")?.arr("album")?.objects().orEmpty()
            page.forEach { albums[it.str("id")] = it }
            if (page.size < PAGE) break
            offset += PAGE
        }
        val out = LinkedHashMap<String, ServerTrack>()
        // Todas las canciones de a 500 con una búsqueda vacía (Navidrome y la mayoría lo admiten).
        offset = 0
        while (true) {
            val page = get("search3", "query" to "", "songCount" to PAGE.toString(), "songOffset" to offset.toString(),
                "artistCount" to "0", "albumCount" to "0").optJSONObject("searchResult3")?.arr("song")?.objects().orEmpty()
            page.forEach { s -> track(s, albums)?.let { out[it.id] = it } }
            onProgress(out.size)
            if (page.size < PAGE) break
            offset += PAGE
        }
        // Si la búsqueda vacía no devolvió nada, álbum por álbum.
        if (out.isEmpty() && albums.isNotEmpty()) {
            for (id in albums.keys) {
                get("getAlbum", "id" to id).optJSONObject("album")?.arr("song")?.objects()?.forEach { s -> track(s, albums)?.let { out[it.id] = it } }
                onProgress(out.size)
            }
        }
        return out.values.toList()
    }

    private fun track(s: JSONObject, albums: Map<String, JSONObject>): ServerTrack? {
        if (s.optBoolean("isDir") || s.optBoolean("isVideo")) return null
        val id = s.str("id").ifEmpty { return null }
        val album = albums[s.str("albumId")]
        val artists = s.arr("artists").objects().map { it.str("name") }.filter { it.isNotBlank() }
        val albumArtists = s.arr("albumArtists").objects().map { it.str("name") }.filter { it.isNotBlank() }
        val isrc = when (val v = s.opt("isrc")) { is org.json.JSONArray -> v.optString(0, ""); is String -> v; else -> "" }
        val path = s.str("path")
        return ServerTrack(
            id = id, title = s.str("title"),
            artist = if (artists.isNotEmpty()) artists.joinToString("; ") else s.str("artist"),
            album = s.str("album"), albumId = s.str("albumId").ifEmpty { s.str("parent") },
            // La lista antes que el texto para mostrar, que puede juntarlos con signos que no se separan (D-200).
            albumArtist = albumArtists.ifEmpty { album?.arr("artists")?.objects()?.map { it.str("name") }?.filter { it.isNotBlank() }.orEmpty() }
                .joinToString("; ").ifEmpty { s.str("displayAlbumArtist") }.ifEmpty { album?.str("artist").orEmpty() },
            number = s.optInt("track"), disc = s.optInt("discNumber"), year = s.optInt("year").takeIf { it > 0 } ?: album?.optInt("year") ?: 0,
            genre = s.str("genre"), durationMs = s.optLong("duration") * 1000L, size = s.optLong("size"),
            ext = s.str("suffix").ifEmpty { path.substringAfterLast('.', "") }.lowercase(),
            codec = s.str("codec"), sampleRate = s.optInt("samplingRate"), bitDepth = s.optInt("bitDepth"),
            channels = s.optInt("channelCount"), bitrateKbps = s.optInt("bitRate"),
            isrc = isrc, mbRecording = s.str("musicBrainzId"),
            coverRef = s.str("coverArt").ifEmpty { album?.str("coverArt").orEmpty() }, path = path,
        )
    }

    override suspend fun playlists(): List<ServerPlaylist> =
        get("getPlaylists").optJSONObject("playlists")?.arr("playlist")?.objects().orEmpty().map { p ->
            ServerPlaylist(p.str("id"), p.str("name"), p.str("comment"), p.str("changed") + "|" + p.optInt("songCount"), p.str("coverArt"), p.optInt("songCount"))
        }

    override suspend fun playlistTracks(id: String): List<ServerTrack> =
        get("getPlaylist", "id" to id).optJSONObject("playlist")?.arr("entry")?.objects().orEmpty().mapNotNull { track(it, emptyMap()) }

    override suspend fun cover(ref: String): ByteArray? = withContext(Dispatchers.IO) {
        http.call(Request.Builder().url(url("getCoverArt", listOf("id" to ref, "size" to "600"))).build()).use { r ->
            if (!r.isSuccessful || r.header("Content-Type")?.startsWith("image/") != true) null else r.body?.bytes()
        }
    }

    private fun fileUrl(trackId: String, stream: Boolean): HttpUrl =
        if (stream) url("stream", listOf("id" to trackId, "format" to "raw")) else url("download", listOf("id" to trackId))

    override suspend fun fetchFrom(trackId: String, offset: Long, consume: (InputStream) -> Unit) = withContext(Dispatchers.IO) {
        fun request(stream: Boolean) = Request.Builder().url(fileUrl(trackId, stream)).apply { if (offset > 0) header("Range", "bytes=$offset-") }.build()
        if (!useStream) {
            try {
                return@withContext http.call(request(false)).consumeFrom(offset, consume)
            } catch (e: ServerException) {
                // Sin permiso de descarga: el mismo original por stream, sin convertir.
                useStream = true
            } catch (e: ServerAuthException) {
                useStream = true
            }
        }
        http.call(request(true)).consumeFrom(offset, consume)
    }

    override suspend fun size(trackId: String): Long = withContext(Dispatchers.IO) {
        http.call(Request.Builder().url(fileUrl(trackId, useStream)).header("Range", "bytes=0-0").build()).use { r ->
            r.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull() ?: r.body?.contentLength()?.takeIf { it > 1 } ?: 0L
        }
    }

    override suspend fun directUrl(trackId: String): String? = fileUrl(trackId, true).toString()

    companion object {
        private const val CLIENT = "Nimbeat"
        private const val PAGE = 500

        private fun md5(s: String) = MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

        /** "musica.casa:4533" → "http://musica.casa:4533/"; quita lo que sobre del final (/app, /rest). */
        fun normalizeUrl(input: String): HttpUrl {
            val t = input.trim().trimEnd('/')
            val withScheme = if (t.startsWith("http://", true) || t.startsWith("https://", true)) t else "http://$t"
            val cleaned = withScheme.removeSuffix("/rest").removeSuffix("/app").removeSuffix("/web").removeSuffix("/#")
            return (cleaned.trimEnd('/') + "/").toHttpUrl()
        }
    }
}
