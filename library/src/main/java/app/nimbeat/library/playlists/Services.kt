package app.nimbeat.library.playlists

import app.nimbeat.library.Credentials
import app.nimbeat.library.dropbox.DropboxAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/** Una playlist en un servicio (Spotify, Tidal), antes de importarla. */
data class RemotePlaylist(val id: String, val name: String, val tracks: Int, val owner: String = "")

/** El servicio rechazó la sesión (token vencido o revocado): hay que volver a conectar. */
class ServiceAuthException(message: String) : IOException(message)

/**
 * Importar playlists de un servicio de streaming (D-55): solo se leen las listas y sus canciones (con ISRC cuando el
 * servicio lo da) y se emparejan con los archivos; nunca se reproduce desde el servicio.
 *
 * El login es OAuth con PKCE, sin secreto: el usuario registra su propia app en el servicio y pega aquí solo el
 * Client ID (que no es secreto). Los tokens se guardan cifrados en [credentials].
 */
abstract class PlaylistService(
    protected val http: OkHttpClient,
    private val credentials: Credentials,
    private val authorizeUrl: String,
    private val tokenUrl: String,
) {
    abstract val id: String               // "spotify", "tidal"
    abstract val label: String
    protected abstract val scopes: String
    /** Adónde vuelve el navegador tras el login: debe estar registrado igual en la app del servicio. */
    val redirectUri get() = "nimbeat://$id"

    abstract suspend fun playlists(): List<RemotePlaylist>
    abstract suspend fun tracks(p: RemotePlaylist): List<Candidate>

    var clientId: String?
        get() = credentials.get("$id.clientId")
        set(v) { if (v.isNullOrBlank()) credentials.remove("$id.clientId") else credentials.put("$id.clientId", v.trim()) }

    val connected: Boolean get() = credentials.get("$id.refresh") != null

    fun disconnect() { listOf("refresh", "access", "expires").forEach { credentials.remove("$id.$it") } }

    private var pending: Pair<String, String>? = null   // state, verifier

    /** La dirección para abrir en el navegador. */
    fun startLogin(): String {
        val cid = clientId ?: throw IOException("Falta el Client ID de $label")
        val verifier = DropboxAuth.newVerifier()
        val state = DropboxAuth.newState()
        pending = state to verifier
        return authorizeUrl.toHttpUrl().newBuilder()
            .addQueryParameter("response_type", "code").addQueryParameter("client_id", cid)
            .addQueryParameter("redirect_uri", redirectUri).addQueryParameter("scope", scopes)
            .addQueryParameter("code_challenge_method", "S256").addQueryParameter("code_challenge", DropboxAuth.challenge(verifier))
            .addQueryParameter("state", state).build().toString()
    }

    fun isRedirect(uri: String) = uri.startsWith(redirectUri)

    /** La vuelta del navegador (nimbeat://servicio?code=…&state=…). */
    suspend fun completeLogin(uri: String) = withContext(Dispatchers.IO) {
        val url = uri.replaceFirst("nimbeat://", "https://nimbeat.invalid/").toHttpUrl()
        url.queryParameter("error")?.let { throw IOException("$label: $it") }
        val (state, verifier) = pending ?: throw IOException("Login de $label vencido: vuelve a intentarlo")
        if (url.queryParameter("state") != state) throw IOException("Login de $label no válido")
        pending = null
        token(FormBody.Builder().add("grant_type", "authorization_code").add("code", url.queryParameter("code").orEmpty())
            .add("redirect_uri", redirectUri).add("client_id", clientId.orEmpty()).add("code_verifier", verifier).build())
    }

    private fun token(form: FormBody) {
        val req = Request.Builder().url(tokenUrl).post(form).build()
        http.newCall(req).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (r.code == 400 || r.code == 401) throw ServiceAuthException("$label rechazó el login (${r.code})")
            if (!r.isSuccessful) throw IOException("$label: HTTP ${r.code}")
            val o = JSONObject(body)
            credentials.put("$id.access", o.getString("access_token"))
            o.optString("refresh_token").takeIf { it.isNotEmpty() }?.let { credentials.put("$id.refresh", it) }
            credentials.put("$id.expires", (System.currentTimeMillis() + o.optLong("expires_in", 3600) * 1000 - 60_000).toString())
        }
    }

    private fun accessToken(): String {
        val exp = credentials.get("$id.expires")?.toLongOrNull() ?: 0
        val access = credentials.get("$id.access")
        if (access != null && System.currentTimeMillis() < exp) return access
        val refresh = credentials.get("$id.refresh") ?: throw ServiceAuthException("$label no está conectado")
        token(FormBody.Builder().add("grant_type", "refresh_token").add("refresh_token", refresh).add("client_id", clientId.orEmpty()).build())
        return credentials.get("$id.access")!!
    }

    /** GET con el token; ante 429 espera lo que pida. null si no existe (404). */
    protected suspend fun getJson(url: String, accept: String = "application/json"): JSONObject? = withContext(Dispatchers.IO) {
        var attempt = 0
        while (true) {
            val req = Request.Builder().url(url).header("Authorization", "Bearer " + accessToken()).header("Accept", accept).build()
            val wait = http.newCall(req).execute().use { r ->
                when {
                    r.code == 404 -> return@withContext null
                    r.code == 401 -> { credentials.remove("$id.expires"); if (attempt > 0) throw ServiceAuthException("$label: vuelve a conectar"); 0L }
                    r.code == 429 || r.code == 503 -> (r.header("Retry-After")?.toLongOrNull() ?: (2L shl attempt)).coerceIn(1, 30) * 1000
                    !r.isSuccessful -> throw IOException("$label: HTTP ${r.code}")
                    else -> return@withContext JSONObject(r.body?.string().orEmpty())
                }
            }
            if (++attempt > 5) throw IOException("$label no responde")
            if (wait > 0) delay(wait)
        }
        @Suppress("UNREACHABLE_CODE")
        null
    }

    protected fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
}

/** Spotify: Web API con una app propia del usuario (modo desarrollo, uso personal). */
class SpotifyImport(
    http: OkHttpClient, credentials: Credentials,
    private val api: String = "https://api.spotify.com/v1",
    accounts: String = "https://accounts.spotify.com",
) : PlaylistService(http, credentials, "$accounts/authorize", "$accounts/api/token") {
    override val id = "spotify"
    override val label = "Spotify"
    override val scopes = "playlist-read-private playlist-read-collaborative user-library-read"

    override suspend fun playlists(): List<RemotePlaylist> {
        val out = mutableListOf(RemotePlaylist(LIKED, "Canciones que te gustan", -1))
        var next: String? = "$api/me/playlists?limit=50"
        while (next != null) {
            val o = getJson(next) ?: break
            o.optJSONArray("items").objects().forEach { p ->
                val total = (p.optJSONObject("tracks") ?: p.optJSONObject("items"))?.optInt("total", -1) ?: -1
                out += RemotePlaylist(p.getString("id"), p.optString("name"), total, p.optJSONObject("owner")?.optString("display_name").orEmpty())
            }
            next = o.optString("next").takeIf { it.startsWith("http") }
        }
        return out
    }

    override suspend fun tracks(p: RemotePlaylist): List<Candidate> {
        val out = ArrayList<Candidate>()
        var next: String? = if (p.id == LIKED) "$api/me/tracks?limit=50" else "$api/playlists/${p.id}/items?limit=100"
        var triedOld = false
        while (next != null) {
            val o = getJson(next)
            if (o == null) {
                // Nombre anterior del recurso, por si la cuenta aún lo usa.
                if (!triedOld && p.id != LIKED) { triedOld = true; next = "$api/playlists/${p.id}/tracks?limit=100"; continue }
                break
            }
            o.optJSONArray("items").objects().forEach { item ->
                val t = item.optJSONObject("item") ?: item.optJSONObject("track") ?: return@forEach
                if (t.optString("type", "track") != "track") return@forEach   // episodios de podcast
                out += Candidate(
                    title = t.optString("name"),
                    artist = t.optJSONArray("artists").objects().joinToString(", ") { it.optString("name") },
                    album = t.optJSONObject("album")?.optString("name").orEmpty(),
                    durationMs = t.optLong("duration_ms"),
                    isrc = t.optJSONObject("external_ids")?.optString("isrc").orEmpty(),
                )
            }
            next = o.optString("next").takeIf { it.startsWith("http") }
        }
        return out.filter { it.title.isNotBlank() }
    }

    companion object { const val LIKED = "liked" }
}

/** Tidal: API oficial (JSON:API) con una app propia del usuario en developer.tidal.com. */
class TidalImport(
    http: OkHttpClient, credentials: Credentials,
    private val api: String = "https://openapi.tidal.com/v2",
    login: String = "https://login.tidal.com/authorize",
    token: String = "https://auth.tidal.com/v1/oauth2/token",
) : PlaylistService(http, credentials, login, token) {
    override val id = "tidal"
    override val label = "Tidal"
    override val scopes = "user.read collection.read playlists.read"
    private val jsonApi = "application/vnd.api+json"
    private var me: Pair<String, String>? = null   // id, país

    private suspend fun me(): Pair<String, String> = me ?: run {
        val d = getJson("$api/users/me", jsonApi)?.optJSONObject("data") ?: throw IOException("Tidal: no se pudo leer la cuenta")
        (d.getString("id") to d.optJSONObject("attributes")?.optString("country").orEmpty().ifEmpty { "US" }).also { me = it }
    }

    private fun abs(link: String) = if (link.startsWith("http")) link else api + link.removePrefix("/v2")

    override suspend fun playlists(): List<RemotePlaylist> {
        val (uid, country) = me()
        val out = LinkedHashMap<String, RemotePlaylist>()
        fun add(p: JSONObject) {
            val a = p.optJSONObject("attributes") ?: return
            out.putIfAbsent(p.getString("id"), RemotePlaylist(p.getString("id"), a.optString("name"), a.optInt("numberOfItems", -1)))
        }
        // Las propias
        var next: String? = "$api/playlists?countryCode=$country&filter%5Bowners.id%5D=$uid"
        while (next != null) {
            val o = getJson(next, jsonApi) ?: break
            o.optJSONArray("data").objects().forEach(::add)
            next = o.optJSONObject("links")?.optString("next")?.takeIf { it.isNotEmpty() }?.let(::abs)
        }
        // Las guardadas en "Mi colección"
        next = "$api/userCollections/$uid/relationships/playlists?countryCode=$country&include=playlists"
        while (next != null) {
            val o = runCatching { getJson(next!!, jsonApi) }.getOrNull() ?: break
            o.optJSONArray("included").objects().filter { it.optString("type") == "playlists" }.forEach(::add)
            next = o.optJSONObject("links")?.optString("next")?.takeIf { it.isNotEmpty() }?.let(::abs)
        }
        return out.values.toList()
    }

    override suspend fun tracks(p: RemotePlaylist): List<Candidate> {
        val (_, country) = me()
        val ids = ArrayList<String>()
        var next: String? = "$api/playlists/${p.id}/relationships/items?countryCode=$country"
        while (next != null) {
            val o = getJson(next, jsonApi) ?: break
            o.optJSONArray("data").objects().filter { it.optString("type") == "tracks" }.forEach { ids += it.getString("id") }
            next = o.optJSONObject("links")?.optString("next")?.takeIf { it.isNotEmpty() }?.let(::abs)
        }
        val byId = HashMap<String, Candidate>()
        ids.distinct().chunked(20).forEach { chunk ->
            val o = getJson("$api/tracks?countryCode=$country&include=artists,albums&filter%5Bid%5D=" + chunk.joinToString(","), jsonApi) ?: return@forEach
            val included = o.optJSONArray("included").objects().associateBy { it.optString("type") + ":" + it.optString("id") }
            fun names(t: JSONObject, rel: String, type: String, attr: String) =
                t.optJSONObject("relationships")?.optJSONObject(rel)?.optJSONArray("data").objects()
                    .mapNotNull { included["$type:" + it.optString("id")]?.optJSONObject("attributes")?.optString(attr) }
            o.optJSONArray("data").objects().forEach { t ->
                val a = t.optJSONObject("attributes") ?: return@forEach
                val version = a.optString("version").takeIf { it.isNotBlank() && it != "null" }
                byId[t.getString("id")] = Candidate(
                    title = a.optString("title") + (version?.let { " ($it)" } ?: ""),
                    artist = names(t, "artists", "artists", "name").joinToString(", "),
                    album = names(t, "albums", "albums", "title").firstOrNull().orEmpty(),
                    durationMs = isoDuration(a.optString("duration")),
                    isrc = a.optString("isrc"),
                )
            }
        }
        return ids.mapNotNull(byId::get)
    }

    companion object {
        /** "PT3M35S" → 215000. */
        fun isoDuration(s: String): Long {
            val m = Regex("""PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+(?:\.\d+)?)S)?""").matchEntire(s) ?: return 0
            val (h, mi, se) = m.destructured
            return ((h.toLongOrNull() ?: 0) * 3600 + (mi.toLongOrNull() ?: 0) * 60) * 1000 + ((se.toDoubleOrNull() ?: 0.0) * 1000).toLong()
        }
    }
}
