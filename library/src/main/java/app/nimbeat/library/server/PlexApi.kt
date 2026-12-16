package app.nimbeat.library.server

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.InputStream
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Un servidor de la cuenta de Plex y las direcciones por las que se puede llegar a él. */
data class PlexServer(val name: String, val id: String, val token: String, val connections: List<PlexConnection>)
data class PlexConnection(val uri: String, val local: Boolean, val relay: Boolean)
/** El código para aprobar en plex.tv/link o en la página que se abre. */
data class PlexPin(val id: Long, val code: String, val authUrl: String)

/**
 * Inicio de sesión de Plex con PIN: Nimbeat pide un código, la persona lo aprueba en plex.tv (con su clave, en Plex)
 * y Nimbeat recibe un token. La clave de Plex nunca pasa por Nimbeat.
 */
class PlexAuth(private val http: OkHttpClient, private val clientId: String, private val base: String = "https://plex.tv/") {
    private fun request(path: String) = Request.Builder().url(base + path)
        .header("Accept", "application/json").header("X-Plex-Product", PRODUCT).header("X-Plex-Client-Identifier", clientId)

    suspend fun startPin(): PlexPin = withContext(Dispatchers.IO) {
        val o = http.call(request("api/v2/pins?strong=true").post(ByteArray(0).toRequestBody()).build()).jsonOrThrow("Plex")
        val code = o.str("code")
        val url = "https://app.plex.tv/auth#?clientID=" + enc(clientId) + "&code=" + enc(code) + "&context%5Bdevice%5D%5Bproduct%5D=" + enc(PRODUCT)
        PlexPin(o.optLong("id"), code, url)
    }

    /** El token de la cuenta cuando ya se aprobó; null mientras tanto. */
    suspend fun checkPin(pin: PlexPin): String? = withContext(Dispatchers.IO) {
        val o = http.call(request("api/v2/pins/${pin.id}").build()).jsonOrThrow("Plex")
        o.str("authToken").ifEmpty { null }
    }

    /** Los servidores de la cuenta (propios y compartidos). */
    suspend fun servers(userToken: String): List<PlexServer> = withContext(Dispatchers.IO) {
        val r = http.call(request("api/v2/resources?includeHttps=1&includeRelay=1").header("X-Plex-Token", userToken).build())
        val text = r.use { if (it.code == 401) throw ServerAuthException("Plex rechazó la sesión"); it.body?.string().orEmpty() }
        val arr = runCatching { org.json.JSONArray(text) }.getOrElse { throw ServerException("Plex respondió algo que no se entiende") }
        arr.objects().filter { it.str("provides").split(',').contains("server") }.map { s ->
            PlexServer(s.str("name"), s.str("clientIdentifier"), s.str("accessToken").ifEmpty { userToken },
                s.arr("connections").objects().map { c -> PlexConnection(c.str("uri"), c.optBoolean("local"), c.optBoolean("relay")) })
        }
    }

    /** La primera dirección que responde: primero la de la casa, después la de internet, al final el relé de Plex. */
    suspend fun reachable(server: PlexServer): String? = withContext(Dispatchers.IO) {
        val quick = http.newBuilder().connectTimeout(4, TimeUnit.SECONDS).readTimeout(6, TimeUnit.SECONDS).build()
        server.connections.sortedWith(compareBy({ !it.local }, { it.relay })).firstOrNull { c ->
            runCatching {
                quick.newCall(Request.Builder().url(c.uri.trimEnd('/') + "/identity").header("X-Plex-Token", server.token).build()).execute().use { it.isSuccessful }
            }.getOrDefault(false)
        }?.uri
    }

    companion object {
        const val PRODUCT = "Nimbeat"
        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    }
}

/** Un servidor de Plex Media Server: las bibliotecas de música, sus playlists y el archivo original de cada canción. */
class PlexApi(
    private val http: OkHttpClient,
    baseUrl: String,
    private val token: String,
    private val clientId: String,
) : ServerApi {
    private val base: HttpUrl = normalizeUrl(baseUrl)
    /** ratingKey → ruta del archivo en el servidor (/library/parts/…). */
    private val parts = ConcurrentHashMap<String, String>()

    private fun request(url: HttpUrl) = Request.Builder().url(url)
        .header("Accept", "application/json").header("X-Plex-Token", token)
        .header("X-Plex-Product", PlexAuth.PRODUCT).header("X-Plex-Client-Identifier", clientId)

    private fun url(path: String, vararg params: Pair<String, String>): HttpUrl =
        base.newBuilder().addEncodedPathSegments(path.trimStart('/')).apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }.build()

    private suspend fun container(path: String, vararg params: Pair<String, String>): JSONObject = withContext(Dispatchers.IO) {
        http.call(request(url(path, *params)).build()).jsonOrThrow("Plex").optJSONObject("MediaContainer") ?: JSONObject()
    }

    override suspend fun info(): ServerInfo {
        val c = container("")
        return ServerInfo(c.str("friendlyName").ifEmpty { "Plex" }, c.str("version"), "Plex")
    }

    override suspend fun folders(): List<ServerFolder> =
        container("library/sections").arr("Directory").objects().filter { it.str("type") == "artist" }.map { ServerFolder(it.str("key"), it.str("title")) }

    /** Cuenta la reproducción en Plex (como la marca "escuchada" de sus apps). */
    override suspend fun scrobble(trackId: String) = withContext(Dispatchers.IO) {
        http.call(request(url(":/scrobble", "key" to trackId, "identifier" to "com.plexapp.plugins.library")).build()).use { }
    }

    override suspend fun tracks(onProgress: (Int) -> Unit, only: Set<String>?): List<ServerTrack> {
        val sections = container("library/sections").arr("Directory").objects().filter { it.str("type") == "artist" }
            .filter { only.isNullOrEmpty() || it.str("key") in only }
        val out = ArrayList<ServerTrack>()
        for (s in sections) {
            var start = 0
            while (true) {
                val c = container("library/sections/${s.str("key")}/all", "type" to "10", "includeGuids" to "1",
                    "X-Plex-Container-Start" to start.toString(), "X-Plex-Container-Size" to PAGE.toString())
                val items = c.arr("Metadata").objects()
                items.mapNotNullTo(out) { track(it) }
                onProgress(out.size)
                start += items.size
                val total = c.optInt("totalSize", -1)
                if (items.size < PAGE || total in 0..start) break
            }
        }
        return out
    }

    private fun track(o: JSONObject): ServerTrack? {
        val id = o.str("ratingKey").ifEmpty { return null }
        val media = o.arr("Media").objects().firstOrNull()
        val part = media?.arr("Part")?.objects()?.firstOrNull()
        part?.str("key")?.takeIf { it.isNotEmpty() }?.let { parts[id] = it }
        val stream = part?.arr("Stream")?.objects()?.firstOrNull { it.optInt("streamType") == 2 }
        val file = part?.str("file").orEmpty()
        val mbid = o.arr("Guid").objects().map { it.str("id") }.firstOrNull { it.startsWith("mbid://") }?.removePrefix("mbid://").orEmpty()
        val albumArtist = o.str("grandparentTitle")
        return ServerTrack(
            id = id, title = o.str("title"), artist = o.str("originalTitle").ifEmpty { albumArtist },
            album = o.str("parentTitle"), albumId = o.str("parentRatingKey"), albumArtist = albumArtist,
            number = o.optInt("index"), disc = o.optInt("parentIndex"), year = o.optInt("parentYear").takeIf { it > 0 } ?: o.optInt("year"),
            genre = o.arr("Genre").objects().firstOrNull()?.str("tag").orEmpty(),
            durationMs = o.optLong("duration"), size = part?.optLong("size") ?: 0L,
            ext = file.substringAfterLast('.', "").takeIf { it.length in 2..5 }?.lowercase() ?: part?.str("container").orEmpty().ifEmpty { media?.str("container").orEmpty() },
            codec = media?.str("audioCodec").orEmpty(),
            sampleRate = stream?.optInt("samplingRate") ?: 0, bitDepth = stream?.optInt("bitDepth") ?: 0,
            channels = stream?.optInt("channels")?.takeIf { it > 0 } ?: media?.optInt("audioChannels") ?: 0,
            bitrateKbps = media?.optInt("bitrate") ?: 0, mbRecording = mbid,
            coverRef = o.str("parentThumb").ifEmpty { o.str("thumb") }, path = file,
        )
    }

    /** El listado no trae frecuencia ni bits: se piden de a 50 para las canciones sin pérdida que no los tienen. */
    override suspend fun completeFormats(tracks: List<ServerTrack>): List<ServerTrack> {
        val need = tracks.filter { it.sampleRate == 0 && it.format in LOSSLESS }.map { it.id }
        if (need.isEmpty()) return tracks
        val found = HashMap<String, ServerTrack>()
        for (chunk in need.chunked(50)) {
            runCatching { container("library/metadata/" + chunk.joinToString(",")).arr("Metadata").objects().mapNotNull { track(it) } }
                .getOrNull()?.forEach { found[it.id] = it }
        }
        return tracks.map { t -> found[t.id]?.takeIf { it.sampleRate > 0 }?.let { f -> t.copy(sampleRate = f.sampleRate, bitDepth = f.bitDepth, channels = f.channels) } ?: t }
    }

    override suspend fun playlists(): List<ServerPlaylist> =
        container("playlists", "playlistType" to "audio").arr("Metadata").objects().map { p ->
            ServerPlaylist(p.str("ratingKey"), p.str("title"), p.str("summary"), p.str("updatedAt") + "|" + p.optInt("leafCount"),
                p.str("composite").ifEmpty { p.str("thumb") }, p.optInt("leafCount"))
        }

    override suspend fun playlistTracks(id: String): List<ServerTrack> =
        container("playlists/$id/items").arr("Metadata").objects().mapNotNull { track(it) }

    override suspend fun cover(ref: String): ByteArray? = withContext(Dispatchers.IO) {
        val u = url("photo/:/transcode", "width" to "600", "height" to "600", "minSize" to "1", "upscale" to "0", "url" to ref)
        http.call(request(u).header("Accept", "image/*").build()).use { r -> if (!r.isSuccessful) null else r.body?.bytes() }
    }

    /** La ruta del archivo de una canción; si no se vio en esta sesión, se pregunta al servidor. */
    private suspend fun part(trackId: String): String {
        parts[trackId]?.let { return it }
        container("library/metadata/$trackId").arr("Metadata").objects().firstOrNull()?.let { track(it) }   // guarda la ruta en [parts]
        return parts[trackId] ?: throw ServerException("La canción ya no está en el servidor de Plex", 404)
    }

    override suspend fun fetchFrom(trackId: String, offset: Long, consume: (InputStream) -> Unit) {
        val p = part(trackId)
        withContext(Dispatchers.IO) {
            http.call(request(url(p)).header("Accept", "*/*").apply { if (offset > 0) header("Range", "bytes=$offset-") }.build()).consumeFrom(offset, consume)
        }
    }

    override suspend fun size(trackId: String): Long {
        val p = part(trackId)
        return withContext(Dispatchers.IO) {
            http.call(request(url(p)).header("Range", "bytes=0-0").build()).use { r -> r.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull() ?: 0L }
        }
    }

    override suspend fun directUrl(trackId: String): String? =
        runCatching { url(part(trackId), "X-Plex-Token" to token).toString() }.getOrNull()

    companion object {
        private const val PAGE = 500
        private val LOSSLESS = setOf("FLAC", "ALAC", "WAV", "AIFF", "APE", "WV", "DSF", "DFF")

        fun normalizeUrl(input: String): HttpUrl {
            var t = input.trim()
            if (!t.startsWith("http://", true) && !t.startsWith("https://", true)) t = "http://$t"
            t = t.substringBefore('#').trimEnd('/').removeSuffix("/web/index.html").removeSuffix("/web")
            return (t.trimEnd('/') + "/").toHttpUrl()
        }
    }
}
