package app.nimbeat.library.server

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.InputStream

/** Sesión de Jellyfin: el token y el usuario (la clave no se guarda). */
data class JellyfinSession(val token: String, val userId: String, val userName: String)

/**
 * Jellyfin (y Emby, que habla casi igual). Se entra con usuario y clave una vez; después se usa el token. El audio se
 * pide con static=true: el archivo original, sin convertir (D-43); con una calidad elegida, convertido al vuelo (D-146).
 */
class JellyfinApi(
    private val http: OkHttpClient,
    baseUrl: String,
    private val deviceId: String,
    private val session: JellyfinSession?,
) : ServerApi {
    private val base: HttpUrl = normalizeUrl(baseUrl)

    private fun auth(token: String?) = buildString {
        append("MediaBrowser Client=\"Nimbeat\", Device=\"Android\", DeviceId=\"").append(deviceId).append("\", Version=\"1.0\"")
        if (token != null) append(", Token=\"").append(token).append('"')
    }

    private fun request(url: HttpUrl) = Request.Builder().url(url).header("Authorization", auth(session?.token)).header("Accept", "application/json")

    private fun url(path: String, vararg params: Pair<String, String>): HttpUrl =
        base.newBuilder().addPathSegments(path.trimStart('/')).apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }.build()

    private suspend fun get(path: String, vararg params: Pair<String, String>): JSONObject = withContext(Dispatchers.IO) {
        http.call(request(url(path, *params)).build()).jsonOrThrow("Jellyfin")
    }

    /** Entra con usuario y clave; devuelve la sesión para guardarla. */
    suspend fun login(user: String, password: String): JellyfinSession = withContext(Dispatchers.IO) {
        val body = JSONObject().put("Username", user).put("Pw", password).toString().toRequestBody("application/json".toMediaType())
        val r = http.call(Request.Builder().url(url("Users/AuthenticateByName")).header("Authorization", auth(null)).post(body).build())
        val o = r.jsonOrThrow("Jellyfin")
        val u = o.optJSONObject("User") ?: JSONObject()
        JellyfinSession(o.str("AccessToken").ifEmpty { throw ServerAuthException("Jellyfin no entregó la sesión") }, u.str("Id"), u.str("Name").ifEmpty { user })
    }

    private fun userId() = session?.userId ?: throw ServerAuthException("Falta iniciar sesión en Jellyfin")

    override suspend fun info(): ServerInfo {
        val o = get("System/Info/Public")
        val product = o.str("ProductName").ifEmpty { "Jellyfin" }.removeSuffix(" Server")
        if (session != null) get("Users/Me")   // comprueba que el token siga sirviendo
        return ServerInfo(o.str("ServerName").ifEmpty { product }, o.str("Version"), product)
    }

    override suspend fun tracks(onProgress: (Int) -> Unit, only: Set<String>?): List<ServerTrack> {
        val out = ArrayList<ServerTrack>()
        val seen = HashSet<String>()
        val scopes: List<String?> = if (only.isNullOrEmpty()) listOf(null) else only.toList()
        for (parent in scopes) {
            var start = 0
            while (true) {
                val params = mutableListOf("userId" to userId(), "IncludeItemTypes" to "Audio", "Recursive" to "true", "Fields" to FIELDS,
                    "StartIndex" to start.toString(), "Limit" to PAGE.toString(), "SortBy" to "SortName", "EnableImageTypes" to "Primary")
                if (parent != null) params += "ParentId" to parent
                val o = get("Items", *params.toTypedArray())
                val items = o.arr("Items").objects()
                items.forEach { item -> track(item)?.let { if (seen.add(it.id)) out += it } }
                onProgress(out.size)
                start += items.size
                if (items.isEmpty() || start >= o.optInt("TotalRecordCount", Int.MAX_VALUE)) break
            }
        }
        return out
    }

    /** Las vistas de música del usuario (cada biblioteca de música de Jellyfin). */
    override suspend fun folders(): List<ServerFolder> {
        val views = runCatching { get("UserViews", "userId" to userId()) }.getOrElse { get("Users/${userId()}/Views") }
        return views.arr("Items").objects().filter { it.str("CollectionType").equals("music", true) }.map { ServerFolder(it.str("Id"), it.str("Name")) }
    }

    override val converts: Boolean get() = true

    /** Jellyfin convierte al vuelo con stream.{contenedor}: Opus en Ogg primero; si falla, MP3. */
    override suspend fun fetchConverted(trackId: String, kbps: Int, consume: (Converted) -> Unit) = withContext(Dispatchers.IO) {
        var last: Exception? = null
        for ((container, codec) in listOf("ogg" to "opus", "mp3" to "mp3")) {
            try {
                val u = url("Audio/$trackId/stream.$container", "audioCodec" to codec, "audioBitRate" to (kbps * 1000).toString(),
                    "maxAudioChannels" to "2", "static" to "false")
                return@withContext http.call(request(u).header("Accept", "*/*").build()).consumeConverted(consume)
            } catch (e: ServerAuthException) {
                throw e
            } catch (e: java.io.IOException) {
                last = e
            }
        }
        throw last ?: ServerException("Jellyfin no convirtió la canción")
    }

    override val stars: Boolean get() = true

    override suspend fun starred(): Set<String> {
        val out = HashSet<String>()
        var start = 0
        while (true) {
            val o = get("Items", "userId" to userId(), "IncludeItemTypes" to "Audio", "Recursive" to "true", "Filters" to "IsFavorite",
                "StartIndex" to start.toString(), "Limit" to PAGE.toString(), "EnableImages" to "false")
            val items = o.arr("Items").objects()
            items.mapTo(out) { it.str("Id") }
            start += items.size
            if (items.isEmpty() || start >= o.optInt("TotalRecordCount", Int.MAX_VALUE)) break
        }
        out.remove("")
        return out
    }

    private suspend fun send(method: String, path: String) = withContext(Dispatchers.IO) {
        val body = if (method == "DELETE") null else ByteArray(0).toRequestBody(null)
        http.call(request(url(path)).method(method, body).build()).use { r ->
            if (r.code == 401 || r.code == 403) throw ServerAuthException("Jellyfin: la sesión ya no sirve (HTTP ${r.code})")
            if (!r.isSuccessful) throw ServerException("Jellyfin respondió HTTP ${r.code}", r.code)
        }
    }

    override suspend fun setStarred(trackId: String, on: Boolean) = send(if (on) "POST" else "DELETE", "Users/${userId()}/FavoriteItems/$trackId")

    override suspend fun scrobble(trackId: String) = send("POST", "Users/${userId()}/PlayedItems/$trackId")

    private fun track(o: JSONObject): ServerTrack? {
        val id = o.str("Id").ifEmpty { return null }
        val source = o.arr("MediaSources").objects().firstOrNull()
        val audio = source?.arr("MediaStreams")?.objects()?.firstOrNull { it.str("Type") == "Audio" }
        val path = source?.str("Path").orEmpty().ifEmpty { o.str("Path") }
        val container = source?.str("Container").orEmpty().ifEmpty { o.str("Container") }.substringBefore(',')
        val ids = o.optJSONObject("ProviderIds") ?: JSONObject()
        val albumId = o.str("AlbumId").ifEmpty { o.str("ParentId") }
        val artists = o.arr("Artists").let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }
        return ServerTrack(
            id = id, title = o.str("Name"),
            artist = if (artists.isNotEmpty()) artists.joinToString("; ") else o.str("AlbumArtist"),
            album = o.str("Album"), albumId = albumId, albumArtist = o.str("AlbumArtist"),
            number = o.optInt("IndexNumber"), disc = o.optInt("ParentIndexNumber"), year = o.optInt("ProductionYear"),
            genre = o.arr("Genres").optString(0, ""),
            durationMs = o.optLong("RunTimeTicks") / 10_000L, size = source?.optLong("Size") ?: 0L,
            ext = path.substringAfterLast('.', "").takeIf { it.length in 2..5 }?.lowercase() ?: container.lowercase(),
            codec = audio?.str("Codec").orEmpty(), sampleRate = audio?.optInt("SampleRate") ?: 0, bitDepth = audio?.optInt("BitDepth") ?: 0,
            channels = audio?.optInt("Channels") ?: 0,
            bitrateKbps = ((audio?.optInt("BitRate") ?: 0).takeIf { it > 0 } ?: source?.optInt("Bitrate") ?: 0) / 1000,
            isrc = ids.str("ISRC"), mbRecording = ids.str("MusicBrainzTrack").ifEmpty { ids.str("MusicBrainzRecording") },
            coverRef = when {
                o.str("AlbumPrimaryImageTag").isNotEmpty() && albumId.isNotEmpty() -> albumId
                o.optJSONObject("ImageTags")?.has("Primary") == true -> id
                else -> ""
            },
            path = path,
        )
    }

    override suspend fun playlists(): List<ServerPlaylist> =
        get("Items", "userId" to userId(), "IncludeItemTypes" to "Playlist", "Recursive" to "true", "Fields" to "ChildCount,DateLastMediaAdded,Overview,MediaType,Etag")
            .arr("Items").objects().filter { it.str("MediaType").let { m -> m.isEmpty() || m == "Audio" } }.map { p ->
                ServerPlaylist(p.str("Id"), p.str("Name"), p.str("Overview"), p.str("Etag") + "|" + p.optInt("ChildCount") + "|" + p.str("DateLastMediaAdded"),
                    if (p.optJSONObject("ImageTags")?.has("Primary") == true) p.str("Id") else "", p.optInt("ChildCount"))
            }

    override suspend fun playlistTracks(id: String): List<ServerTrack> =
        get("Playlists/$id/Items", "userId" to userId(), "Fields" to FIELDS).arr("Items").objects().mapNotNull { track(it) }

    override suspend fun cover(ref: String): ByteArray? = withContext(Dispatchers.IO) {
        http.call(request(url("Items/$ref/Images/Primary", "maxHeight" to "600", "quality" to "90")).build()).use { r ->
            if (!r.isSuccessful) null else r.body?.bytes()
        }
    }

    private fun fileUrl(trackId: String) = url("Audio/$trackId/stream", "static" to "true")

    override suspend fun fetchFrom(trackId: String, offset: Long, consume: (InputStream) -> Unit) = withContext(Dispatchers.IO) {
        http.call(request(fileUrl(trackId)).apply { if (offset > 0) header("Range", "bytes=$offset-") }.build()).consumeFrom(offset, consume)
    }

    override suspend fun size(trackId: String): Long = withContext(Dispatchers.IO) {
        http.call(request(fileUrl(trackId)).header("Range", "bytes=0-0").build()).use { r ->
            r.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull() ?: 0L
        }
    }

    override suspend fun directUrl(trackId: String): String? =
        fileUrl(trackId).newBuilder().addQueryParameter("api_key", session?.token.orEmpty()).build().toString()

    companion object {
        private const val PAGE = 500
        private const val FIELDS = "MediaSources,Path,ProviderIds,Genres,ParentId"

        /** "jellyfin.casa:8096/web/#/home" → "http://jellyfin.casa:8096/". */
        fun normalizeUrl(input: String): HttpUrl {
            var t = input.trim()
            if (!t.startsWith("http://", true) && !t.startsWith("https://", true)) t = "http://$t"
            t = t.substringBefore('#').trimEnd('/')
            listOf("/web/index.html", "/web").forEach { if (t.endsWith(it, true)) t = t.dropLast(it.length) }
            return (t.trimEnd('/') + "/").toHttpUrl()
        }
    }
}
