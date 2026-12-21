package app.nimbeat.library.playlists

import app.nimbeat.library.tr

import app.nimbeat.library.db.PlaylistOrigin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * Importar playlists por enlace (D-131): sin cuenta, sin app registrada y sin API. Se lee la página pública de la
 * playlist, la misma que ve cualquiera con el enlace:
 *  - Spotify: el reproductor para insertar (`open.spotify.com/embed/playlist/…`), con hasta 100 canciones. Para el
 *    resto se usa lo mismo que su reproductor web sin iniciar sesión: la credencial anónima que trae esa página y la
 *    consulta `fetchPlaylist` de `api-partner.spotify.com` (vía no oficial, autorizada por el usuario en D-131). Si
 *    falla, queda lo de la página para insertar, marcado como parcial.
 *  - Apple Music: la página de la playlist (`music.apple.com/…/playlist/…/pl.…`), con la lista completa.
 *  - Tidal: el reproductor para insertar (`embed.tidal.com/playlists/…`).
 *
 * Son páginas pensadas para personas: si un servicio las cambia, el lector deja de entenderlas y hay que ajustarlo.
 * Por eso cada lector falla con un mensaje claro en vez de importar una lista vacía.
 */
object PlaylistLinks {
    /** Un enlace reconocido: servicio ([PlaylistOrigin]) e identificador de la playlist. */
    data class Link(val origin: String, val id: String, val country: String = "us") {
        /** La forma canónica del enlace, para guardar y reconocer reimportaciones. */
        val canonical: String get() = when (origin) {
            PlaylistOrigin.SPOTIFY -> "https://open.spotify.com/playlist/$id"
            PlaylistOrigin.APPLE -> "https://music.apple.com/$country/playlist/$id"
            else -> "https://tidal.com/playlist/$id"
        }
        val pageUrl: String get() = when (origin) {
            PlaylistOrigin.SPOTIFY -> "https://open.spotify.com/embed/playlist/$id"
            PlaylistOrigin.APPLE -> "https://music.apple.com/$country/playlist/x/$id"
            else -> "https://embed.tidal.com/playlists/$id"
        }
    }

    /** Lo leído de la página: nombre, canciones y, si el servicio lo dice, cuántas tiene en total. */
    data class Page(val name: String, val items: List<Candidate>, val total: Int? = null)

    class LinkException(message: String) : IOException(message)

    fun label(origin: String) = when (origin) {
        PlaylistOrigin.SPOTIFY -> "Spotify"
        PlaylistOrigin.APPLE -> "Apple Music"
        PlaylistOrigin.TIDAL -> "Tidal"
        PlaylistOrigin.M3U -> "M3U"
        PlaylistOrigin.PLS -> "PLS"
        else -> "Nimbeat"
    }

    private val UUID = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
    private val SHORT_SPOTIFY = setOf("spotify.link", "spotify.app.link")

    /** El primer enlace dentro de un texto (al compartir, las apps mandan "Escucha X en Spotify: https://…"). */
    fun firstUrl(text: String): String? = Regex("""https?://\S+""").find(text)?.value?.trimEnd('.', ',', ')', '"', '\'')

    /** Reconoce un enlace de playlist; null si no es de un servicio conocido o no es una playlist. */
    fun detect(text: String): Link? {
        val url = (firstUrl(text) ?: text.trim().let { if ("://" in it) it else "https://$it" }).toHttpUrlOrNull() ?: return null
        val host = url.host.lowercase().removePrefix("www.")
        val seg = url.pathSegments.filter { it.isNotEmpty() }
        return when {
            host == "open.spotify.com" || host == "play.spotify.com" -> {
                // /playlist/ID, /embed/playlist/ID, /intl-es/playlist/ID, /user/x/playlist/ID
                val i = seg.indexOf("playlist")
                seg.getOrNull(i + 1)?.takeIf { i >= 0 && it.matches(Regex("[A-Za-z0-9]{10,40}")) }?.let { Link(PlaylistOrigin.SPOTIFY, it) }
            }
            host == "music.apple.com" || host == "itunes.apple.com" -> {
                val i = seg.indexOf("playlist")
                val id = seg.drop(maxOf(i, 0)).lastOrNull { it.startsWith("pl.") }
                id?.takeIf { i >= 0 }?.let { Link(PlaylistOrigin.APPLE, it, seg.firstOrNull()?.takeIf { c -> c.length == 2 }?.lowercase() ?: "us") }
            }
            host.endsWith("tidal.com") -> {
                val i = seg.indexOfFirst { it == "playlist" || it == "playlists" }
                seg.getOrNull(i + 1)?.takeIf { i >= 0 && UUID.matches(it) }?.let { Link(PlaylistOrigin.TIDAL, it.lowercase()) }
            }
            else -> null
        }
    }

    /** ¿Es un enlace corto de Spotify, que hay que seguir para saber a qué playlist apunta? */
    fun isShortLink(text: String): Boolean {
        val host = firstUrl(text)?.toHttpUrlOrNull()?.host?.lowercase() ?: return false
        return host in SHORT_SPOTIFY
    }

    // ------------------------------------------------------------------ lectores (texto de la página → canciones)

    /** Spotify, reproductor para insertar: JSON de Next.js con `entity.name` y `entity.trackList` (≤ 100). */
    fun parseSpotify(html: String): Page {
        val json = scriptJson(html, Regex("""<script id="__NEXT_DATA__" type="application/json">(.*?)</script>""", RegexOption.DOT_MATCHES_ALL))
            ?: throw LinkException(tr("Spotify cambió su página: no se encontró la lista", "Spotify changed its page: the list wasn't found"))
        val entity = json.optJSONObject("props")?.optJSONObject("pageProps")?.optJSONObject("state")
            ?.optJSONObject("data")?.optJSONObject("entity") ?: throw LinkException(tr("La playlist de Spotify no existe o es privada", "The Spotify playlist doesn't exist or is private"))
        val list = entity.optJSONArray("trackList") ?: JSONArray()
        val items = (0 until list.length()).mapNotNull { list.optJSONObject(it) }.mapNotNull { t ->
            val title = t.optString("title").trim()
            if (title.isEmpty() || t.optString("entityType", "track") != "track") return@mapNotNull null
            Candidate(title = title, artist = t.optString("subtitle").trim(), durationMs = t.optLong("duration"))
        }
        return Page(entity.optString("name").ifBlank { entity.optString("title") }.trim(), items)
    }

    /** La credencial anónima que trae la página para insertar de Spotify (la usa su propio reproductor). */
    fun spotifyToken(html: String): String? {
        val json = scriptJson(html, Regex("""<script id="__NEXT_DATA__" type="application/json">(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)) ?: return null
        return json.optJSONObject("props")?.optJSONObject("pageProps")?.optJSONObject("state")?.optJSONObject("settings")
            ?.optJSONObject("session")?.optString("accessToken")?.takeIf { it.isNotBlank() }
    }

    /** Una página de la consulta `fetchPlaylist` del reproductor web de Spotify. */
    class SpotifyChunk(val name: String, val items: List<Candidate>, val read: Int, val total: Int)

    /** Lee la respuesta de `fetchPlaylist`; `null` si no tiene la forma esperada (consulta cambiada o rechazada). */
    fun parseSpotifyQuery(text: String): SpotifyChunk? {
        val pl = runCatching { JSONObject(text) }.getOrNull()?.optJSONObject("data")?.optJSONObject("playlistV2") ?: return null
        val content = pl.optJSONObject("content") ?: return null
        val list = content.optJSONArray("items") ?: return null
        val items = ArrayList<Candidate>()
        for (i in 0 until list.length()) {
            val w = list.optJSONObject(i)?.optJSONObject("itemV2") ?: continue
            if (w.optString("__typename") != "TrackResponseWrapper") continue
            val t = w.optJSONObject("data") ?: continue
            val title = t.optString("name").trim()
            if (title.isEmpty()) continue
            val artists = t.optJSONObject("artists")?.optJSONArray("items")
            val artist = (0 until (artists?.length() ?: 0)).mapNotNull {
                artists!!.optJSONObject(it)?.optJSONObject("profile")?.optString("name")?.trim()?.takeIf { n -> n.isNotEmpty() }
            }.joinToString(", ")
            items += Candidate(title = title, artist = artist,
                album = t.optJSONObject("albumOfTrack")?.optString("name").orEmpty().trim(),
                durationMs = t.optJSONObject("trackDuration")?.optLong("totalMilliseconds") ?: 0)
        }
        return SpotifyChunk(pl.optString("name").trim(), items, list.length(), content.optInt("totalCount", list.length()))
    }

    /** El identificador de la consulta `fetchPlaylist` dentro del código del reproductor web (cambia con sus versiones). */
    fun spotifyQueryHash(js: String): String? =
        Regex("\"fetchPlaylist\",\"query\",\"([0-9a-f]{64})\"").find(js)?.groupValues?.get(1)

    /** Apple Music: JSON `serialized-server-data` con cada canción (título, artista, álbum, duración). */
    fun parseApple(html: String): Page {
        val json = scriptJson(html, Regex("""<script type="application/json" id="serialized-server-data">(.*?)</script>""", RegexOption.DOT_MATCHES_ALL))
            ?: throw LinkException(tr("Apple Music cambió su página: no se encontró la lista", "Apple Music changed its page: the list wasn't found"))
        val seen = HashSet<String>()
        val items = ArrayList<Candidate>()
        fun walk(o: Any?) {
            when (o) {
                is JSONObject -> {
                    if (o.has("artistName") && o.has("title") && o.has("duration")) {
                        val id = o.optString("id").ifEmpty { o.optString("title") + "|" + o.optString("artistName") + "|" + items.size }
                        if (seen.add(id)) {
                            val album = o.optJSONArray("tertiaryLinks")?.optJSONObject(0)?.optString("title").orEmpty()
                            items += Candidate(title = o.optString("title").trim(), artist = o.optString("artistName").trim(),
                                album = album.trim(), durationMs = o.optString("duration").toLongOrNull() ?: 0)
                        }
                        return
                    }
                    o.keys().forEach { walk(o.opt(it)) }
                }
                is JSONArray -> for (i in 0 until o.length()) walk(o.opt(i))
            }
        }
        walk(json)
        val total = Regex(""""trackCount":(\d+)""").find(html)?.groupValues?.get(1)?.toIntOrNull()
        val name = ldName(html)
            ?: Regex("""<title>\s*(.*?)\s*</title>""", RegexOption.DOT_MATCHES_ALL).find(html)?.groupValues?.get(1)
                ?.let(::unescape)?.replace("‎", "")?.substringBefore(" - Playlist")?.trim()
            ?: ""
        return Page(name, items.filter { it.title.isNotEmpty() }, total)
    }

    /** Tidal, reproductor para insertar: cada canción es un `<list-item>` y el álbum sale de `tidalMediaSessionMetadata`. */
    fun parseTidal(html: String): Page {
        val albums = HashMap<String, String>()
        Regex("""window\.tidalMediaSessionMetadata\s*=\s*(\{.*?\});""", RegexOption.DOT_MATCHES_ALL).find(html)?.let { m ->
            runCatching {
                val o = JSONObject(m.groupValues[1])
                o.keys().forEach { k -> o.optJSONObject(k)?.optString("album")?.takeIf { it.isNotBlank() }?.let { albums[k] = it } }
            }
        }
        val itemRe = Regex("""<list-item\b([^>]*)>(.*?)</list-item>""", RegexOption.DOT_MATCHES_ALL)
        val items = itemRe.findAll(html).mapNotNull { m ->
            val attrs = m.groupValues[1]
            if (!attrs.contains("product-type=\"track\"")) return@mapNotNull null
            val id = Regex("""product-id="([^"]+)"""").find(attrs)?.groupValues?.get(1).orEmpty()
            val body = m.groupValues[2]
            val title = slot(body, "title") ?: return@mapNotNull null
            val artist = Regex("""<span slot="artist">(.*?)</span>""", RegexOption.DOT_MATCHES_ALL).find(body)?.groupValues?.get(1)
                ?.let { stripTags(it) }.orEmpty()
            val dur = Regex("""<time slot="duration">([^<]*)</time>""").find(body)?.groupValues?.get(1)?.let(::clock) ?: 0
            Candidate(title = title, artist = artist, album = albums[id].orEmpty(), durationMs = dur)
        }.toList()
        if (items.isEmpty() && !html.contains("<list-item")) throw LinkException(tr("Tidal cambió su página o la playlist es privada", "Tidal changed its page or the playlist is private"))
        val name = Regex("""<h1 class="media-album"[^>]*>(.*?)</h1>""", RegexOption.DOT_MATCHES_ALL).find(html)?.groupValues?.get(1)
            ?.let { stripTags(it) }.orEmpty()
        return Page(name, items)
    }

    // ------------------------------------------------------------------ ayudas

    private fun scriptJson(html: String, re: Regex): JSONObject? =
        re.find(html)?.groupValues?.get(1)?.let { runCatching { JSONObject(it) }.getOrNull() }

    private fun ldName(html: String): String? =
        Regex("""<script[^>]*type="application/ld\+json"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL).findAll(html).firstNotNullOfOrNull { m ->
            runCatching { JSONObject(m.groupValues[1]).optString("name").takeIf { it.isNotBlank() } }.getOrNull()
        }

    private fun slot(body: String, name: String): String? =
        Regex("""<span slot="$name">(.*?)</span>""", RegexOption.DOT_MATCHES_ALL).find(body)?.groupValues?.get(1)?.let { stripTags(it) }?.takeIf { it.isNotEmpty() }

    private fun stripTags(s: String) = unescape(s.replace(Regex("<[^>]+>"), "")).trim()

    /** "3:29" o "1:02:03" → milisegundos. */
    private fun clock(s: String): Long {
        val p = s.trim().split(':').map { it.toLongOrNull() ?: return 0 }
        return p.fold(0L) { acc, v -> acc * 60 + v } * 1000
    }

    fun unescape(s: String): String = s
        .replace(Regex("&#(\\d+);")) { it.groupValues[1].toIntOrNull()?.let { c -> String(Character.toChars(c)) } ?: it.value }
        .replace(Regex("&#x([0-9a-fA-F]+);")) { it.groupValues[1].toIntOrNull(16)?.let { c -> String(Character.toChars(c)) } ?: it.value }
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
}

/** Descarga la página pública de un enlace y la lee con [PlaylistLinks]. */
open class LinkReader(private val http: OkHttpClient, private val userAgent: String) {
    /** Identificador conocido de la consulta `fetchPlaylist` (reproductor web de Spotify, diciembre de 2026). */
    @Volatile private var spotifyHash = "9d10e82a075b6d371a5a8161fc8b1b802ca55971d52bb79d127a0251a432c57e"

    /** Resuelve el enlace (también los cortos de Spotify) a una playlist conocida. */
    open suspend fun resolve(text: String): PlaylistLinks.Link = withContext(Dispatchers.IO) {
        PlaylistLinks.detect(text)?.let { return@withContext it }
        if (PlaylistLinks.isShortLink(text)) {
            val final = get(PlaylistLinks.firstUrl(text)!!).first
            PlaylistLinks.detect(final)?.let { return@withContext it }
        }
        throw PlaylistLinks.LinkException(tr("No es un enlace de playlist de Spotify, Apple Music o Tidal", "Not a Spotify, Apple Music or Tidal playlist link"))
    }

    open suspend fun read(link: PlaylistLinks.Link): PlaylistLinks.Page = withContext(Dispatchers.IO) {
        val (_, html) = get(link.pageUrl)
        val page = when (link.origin) {
            app.nimbeat.library.db.PlaylistOrigin.SPOTIFY -> spotifyComplete(link, html, PlaylistLinks.parseSpotify(html))
            app.nimbeat.library.db.PlaylistOrigin.APPLE -> PlaylistLinks.parseApple(html)
            else -> PlaylistLinks.parseTidal(html)
        }
        if (page.items.isEmpty()) throw PlaylistLinks.LinkException(tr("La playlist está vacía, es privada o ${PlaylistLinks.label(link.origin)} cambió su página", "The playlist is empty or private, or ${PlaylistLinks.label(link.origin)} changed its page"))
        page
    }

    /**
     * Spotify completo: la página para insertar trae ≤ 100 canciones; el resto se pide como su reproductor web.
     * Si eso falla de cualquier forma, se devuelve [embed] tal cual (Nimbeat la marca como parcial).
     */
    private fun spotifyComplete(link: PlaylistLinks.Link, html: String, embed: PlaylistLinks.Page): PlaylistLinks.Page {
        val token = PlaylistLinks.spotifyToken(html) ?: return embed
        return try {
            val items = ArrayList<Candidate>()
            var offset = 0
            var total = Int.MAX_VALUE
            var name = ""
            while (offset < total && offset < SPOTIFY_MAX) {
                val chunk = spotifyChunk(link.id, token, offset) ?: return embed
                if (offset == 0) name = chunk.name
                total = chunk.total
                items += chunk.items
                if (chunk.read == 0) break
                offset += chunk.read
            }
            if (items.isEmpty()) embed
            else PlaylistLinks.Page(name.ifBlank { embed.name }, items, items.size.coerceAtLeast(embed.items.size))
        } catch (e: java.util.concurrent.CancellationException) {
            throw e
        } catch (_: Exception) {
            embed
        }
    }

    /** Una página de `fetchPlaylist`; si la consulta guardada ya no sirve, busca la actual una vez y reintenta. */
    private fun spotifyChunk(id: String, token: String, offset: Int): PlaylistLinks.SpotifyChunk? {
        PlaylistLinks.parseSpotifyQuery(spotifyQuery(id, token, offset, spotifyHash))?.let { return it }
        val fresh = discoverSpotifyHash(id) ?: return null
        if (fresh == spotifyHash) return null
        spotifyHash = fresh
        return PlaylistLinks.parseSpotifyQuery(spotifyQuery(id, token, offset, fresh))
    }

    private fun spotifyQuery(id: String, token: String, offset: Int, hash: String): String {
        val body = JSONObject()
            .put("variables", JSONObject().put("uri", "spotify:playlist:$id").put("offset", offset).put("limit", SPOTIFY_CHUNK)
                .put("enableWatchFeedEntrypoint", false))
            .put("operationName", "fetchPlaylist")
            .put("extensions", JSONObject().put("persistedQuery", JSONObject().put("version", 1).put("sha256Hash", hash)))
        val req = Request.Builder().url("https://api-partner.spotify.com/pathfinder/v2/query")
            .header("User-Agent", userAgent)
            .header("Authorization", "Bearer $token")
            .header("App-Platform", "WebPlayer")
            .post(body.toString().toRequestBody("application/json;charset=UTF-8".toMediaType()))
            .build()
        http.newCall(req).execute().use { r -> return if (r.isSuccessful) r.body?.string().orEmpty() else "" }
    }

    /** Lee la página del reproductor web y su código para saber el identificador actual de `fetchPlaylist`. */
    private fun discoverSpotifyHash(id: String): String? {
        // La versión móvil del reproductor no trae la consulta: se pide la de escritorio.
        val (_, page) = get("https://open.spotify.com/playlist/$id", DESKTOP_UA)
        val script = Regex("""src="(https://[^"]+/web-player\.[0-9a-f]+\.js)"""").find(page)?.groupValues?.get(1) ?: return null
        return PlaylistLinks.spotifyQueryHash(get(script).second)
    }

    /** Devuelve la dirección final (tras redirecciones) y el texto. */
    private fun get(url: String, agent: String = userAgent): Pair<String, String> {
        val req = Request.Builder().url(url)
            .header("User-Agent", agent)
            .header("Accept", "text/html,application/xhtml+xml")
            .header("Accept-Language", "es,en;q=0.8")
            .build()
        http.newCall(req).execute().use { r ->
            if (r.code == 404) throw PlaylistLinks.LinkException(tr("La playlist no existe o es privada", "The playlist doesn't exist or is private"))
            if (!r.isSuccessful) throw IOException(tr("El servicio respondió HTTP ${r.code}", "The service answered HTTP ${r.code}"))
            return r.request.url.toString() to (r.body?.string() ?: "")
        }
    }

    private companion object {
        const val SPOTIFY_CHUNK = 100
        /** Tope de seguridad (Spotify admite playlists de hasta 10 000 canciones). */
        const val SPOTIFY_MAX = 10_000
        const val DESKTOP_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"
    }
}
