package app.nimbeat.library.tidal

import app.nimbeat.library.tr
import app.nimbeat.library.Credentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Cliente de la API no oficial de Tidal (v1), para la fuente Tidal (D-132). No es la API pública de Tidal: es la que
 * usan sus propias apps. Se escribió a partir de cómo responde esa API (direcciones, parámetros y JSON), con la prueba
 * de concepto de la rama `claude/busy-maxwell-09gg5c` (commit c6d9d70) y la documentación de python-tidal
 * (EbbLabs/python-tidal) como referencia; no es una traducción de su código.
 *
 * Dos formas de iniciar sesión: web (PKCE, el único cliente al que Tidal entrega Hi-Res) y con código (como en un
 * televisor, hasta calidad CD). La sesión se guarda cifrada en [credentials] (D-84) y se renueva sola.
 */
class TidalApi(
    private val http: OkHttpClient,
    private val keys: TidalKeys,
    private val credentials: Credentials,
    val log: TidalLog = TidalLog(),
    private val apiBase: String = "https://api.tidal.com/v1/",
    private val authBase: String = "https://auth.tidal.com/v1/oauth2/",
    private val loginBase: String = "https://login.tidal.com/",
    /** La API oficial. Solo se usa para pedir álbumes en bloque ([albumArtistsBlock]). */
    private val openBase: String = "https://openapi.tidal.com/v2/",
) {
    private val refreshLock = Mutex()
    private val _session = MutableStateFlow(credentials.get(SESSION)?.let(TidalSession::fromJson)
        ?.takeIf { if (it.pkce) keys.pkceAvailable else keys.deviceAvailable })
    /** La sesión activa, o null si no hay cuenta conectada. */
    val session: StateFlow<TidalSession?> = _session

    private fun requireSession(): TidalSession = _session.value ?: throw TidalException(tr("No hay una cuenta de Tidal conectada", "No Tidal account is connected"))

    // ------------------------------------------------------------------ login con código (hasta calidad CD)

    suspend fun startDeviceLogin(): DeviceLogin = io {
        keys.requireDevice()
        val (code, body) = postForm(authBase + "device_authorization", mapOf("client_id" to keys.deviceClientId, "scope" to SCOPE))
        if (code !in 200..299) throw TidalException(tr("Tidal no inició el login con código ($code)", "Tidal didn't start the code sign-in ($code)"), code)
        val json = JSONObject(body)
        val complete = json.optString("verificationUriComplete").ifEmpty { json.optString("verificationUri") }
        DeviceLogin(
            deviceCode = json.getString("deviceCode"),
            userCode = json.getString("userCode"),
            url = if (complete.startsWith("http")) complete else "https://$complete",
            expiresInSec = json.optInt("expiresIn", 300),
            intervalSec = json.optInt("interval", 2).coerceAtLeast(1),
        )
    }

    /** Espera a que el usuario confirme el código en el enlace. Lanza error si caduca. */
    suspend fun awaitDeviceLogin(login: DeviceLogin): TidalSession {
        keys.requireDevice()
        var remaining = login.expiresInSec
        var interval = login.intervalSec
        while (remaining > 0) {
            val (code, body) = io {
                postForm(authBase + "token", mapOf(
                    "client_id" to keys.deviceClientId, "client_secret" to keys.deviceClientSecret,
                    "device_code" to login.deviceCode, "grant_type" to "urn:ietf:params:oauth:grant-type:device_code", "scope" to SCOPE,
                ), quiet = true)
            }
            if (code in 200..299) return finishLogin(JSONObject(body), pkce = false)
            val error = runCatching { JSONObject(body).optString("error") }.getOrDefault("")
            if (error == "expired_token") break
            if (error == "access_denied") throw TidalException(tr("Se canceló el acceso de Tidal con código", "Tidal code access was cancelled"), code)
            if (error == "invalid_client" || error == "invalid_grant") throw TidalException(tr("Tidal rechazó el acceso con código ($code)", "Tidal rejected the code access ($code)"), code)
            if (error == "slow_down") interval += 5
            delay(minOf(interval, remaining) * 1000L)
            remaining -= interval
        }
        throw TidalException(tr("El código caducó. Vuelve a intentarlo.", "The code expired. Try again."))
    }

    // ------------------------------------------------------------------ login web (PKCE, Hi-Res)

    fun startPkceLogin(): PkceLogin {
        keys.requirePkce()
        val random = SecureRandom()
        val verifier = b64url(ByteArray(32).also(random::nextBytes))
        val challenge = b64url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val uniqueKey = java.lang.Long.toHexString(random.nextLong())
        val url = (loginBase + "authorize").toHttpUrl().newBuilder()
            .addQueryParameter("response_type", "code")
            .addQueryParameter("redirect_uri", PKCE_REDIRECT)
            .addQueryParameter("client_id", keys.pkceClientId)
            .addQueryParameter("lang", "ES")
            .addQueryParameter("appMode", "android")
            .addQueryParameter("client_unique_key", uniqueKey)
            .addQueryParameter("code_challenge", challenge)
            .addQueryParameter("code_challenge_method", "S256")
            .addQueryParameter("restrict_signup", "true")
            .build().toString()
        return PkceLogin(url, verifier, uniqueKey)
    }

    /** [redirectUrl]: la dirección a la que Tidal vuelve tras el login (trae `code`). */
    suspend fun finishPkceLogin(login: PkceLogin, redirectUrl: String): TidalSession {
        keys.requirePkce()
        if (!isPkceRedirect(redirectUrl)) throw TidalException(tr("La dirección de retorno de Tidal no es válida", "Tidal's return address isn't valid"))
        val redirect = redirectUrl.toHttpUrl()
        if ("error" in redirect.queryParameterNames) throw TidalException(tr("No se autorizó el acceso web de Tidal", "Tidal web access wasn't authorized"))
        val code = redirect.queryParameterValues("code").singleOrNull()?.takeIf { it.isNotBlank() }
            ?: throw TidalException(tr("La dirección no trae un código de Tidal válido", "The address has no valid Tidal code"))
        val (status, body) = io {
            postForm(authBase + "token", mapOf(
                "code" to code, "client_id" to keys.pkceClientId, "grant_type" to "authorization_code",
                "redirect_uri" to PKCE_REDIRECT, "scope" to SCOPE, "code_verifier" to login.verifier,
                "client_unique_key" to login.uniqueKey,
            ))
        }
        if (status !in 200..299) throw TidalException(tr("Tidal rechazó el inicio de sesión ($status)", "Tidal rejected the sign-in ($status)"), status)
        return finishLogin(JSONObject(body), pkce = true)
    }

    private suspend fun finishLogin(token: JSONObject, pkce: Boolean): TidalSession = withContext(Dispatchers.IO) {
        val access = token.getString("access_token")
        val type = token.optString("token_type", "Bearer")
        val info = http.newCall(Request.Builder().url(apiBase + "sessions").header("Authorization", "$type $access").header("User-Agent", USER_AGENT)
            .header("x-tidal-client-version", CLIENT_VERSION).build()).execute().use { r ->
            log.add("GET sessions → ${r.code}")
            if (!r.isSuccessful) throw TidalException(tr("No se pudo leer la cuenta de Tidal (${r.code})", "Couldn't read the Tidal account (${r.code})"), r.code)
            JSONObject(r.body?.string().orEmpty())
        }
        val s = TidalSession(
            accessToken = access, refreshToken = token.getString("refresh_token"), tokenType = type,
            expiresAt = System.currentTimeMillis() + token.optLong("expires_in", 3600) * 1000,
            userId = info.getLong("userId"), countryCode = info.getString("countryCode"), sessionId = info.optString("sessionId"),
            pkce = pkce,
        )
        currentCoroutineContext().ensureActive()
        setSession(s)
        log.add("Conectado · país ${s.countryCode} · login ${if (pkce) "web (Hi-Res)" else "con código (hasta CD)"}")
        s
    }

    fun logout() {
        setSession(null)
        log.add("Sesión cerrada")
    }

    @Synchronized
    private fun setSession(s: TidalSession?, renewing: TidalSession? = null) {
        // Una renovación tardía no debe restaurar una sesión cerrada ni sustituir otra cuenta.
        if (renewing != null && _session.value !== renewing) throw TidalException(tr("La sesión de Tidal cambió", "The Tidal session changed"))
        if (s == null) credentials.remove(SESSION) else credentials.put(SESSION, s.toJson())
        _session.value = s
    }

    // ------------------------------------------------------------------ biblioteca del usuario

    /** [onPage] recibe cada página apenas llega (las canciones más nuevas primero) y cuántas son en total. */
    suspend fun favoriteTracks(onPage: suspend (List<TTrack>, Int?) -> Unit = { _, _ -> }): TList<TTrack> =
        list("users/${requireSession().userId}/favorites/tracks", ORDER, onPage = onPage) { TTrack.from(it.optJSONObject("item")) }
    suspend fun favoriteAlbums(): TList<TAlbum> = list("users/${requireSession().userId}/favorites/albums", ORDER) { TAlbum.from(it.optJSONObject("item")) }
    suspend fun favoriteArtists(): TList<TArtist> = list("users/${requireSession().userId}/favorites/artists", ORDER) { TArtist.from(it.optJSONObject("item")) }

    internal suspend fun ownPlaylists(): TList<TPlaylist> =
        list("users/${requireSession().userId}/playlists") { TPlaylist.from(it) }

    internal suspend fun favoritePlaylists(): TList<TPlaylist> =
        list("users/${requireSession().userId}/favorites/playlists", ORDER) { TPlaylist.from(it.optJSONObject("item")) }

    /** Respuesta y límite del listado conjunto, según python-tidal. */
    internal suspend fun playlistsAndFavorites(): TList<TPlaylist> =
        list("users/${requireSession().userId}/playlistsAndFavoritePlaylists", pageSize = 50) {
            TPlaylist.from(it.optJSONObject("playlist"))
        }

    suspend fun playlistTracks(uuid: String): TList<TTrack> =
        list("playlists/$uuid/items", only = ::isTrack) { TTrack.from(it.optJSONObject("item")) }

    // ------------------------------------------------------------------ catálogo

    suspend fun album(id: Long): TAlbum = TAlbum.from(get("albums/$id")) ?: throw TidalException("Álbum $id ilegible")

    /**
     * Los artistas de hasta [BLOCK] álbumes en un solo pedido, por la API oficial (D-347, D-348). Un álbum que Tidal no devuelve
     * no está en el resultado. Aquí un 401 no renueva la sesión: puede ser que esta API no acepte el inicio de sesión
     * de Nimbeat, y renovar por eso podría cerrarla.
     */
    suspend fun albumArtistsBlock(ids: List<Long>): Map<Long, List<String>> {
        require(ids.size in 1..BLOCK) { "De 1 a $BLOCK álbumes por pedido" }
        refresh(force = false)
        val s = requireSession()
        val url = (openBase + "albums").toHttpUrl().newBuilder().apply {
            addQueryParameter("countryCode", s.countryCode)
            addQueryParameter("include", "artists")
            ids.forEach { addQueryParameter("filter[id]", "$it") }
        }.build()
        val (code, body) = io { call(authorized(url, s).header("Accept", "application/vnd.api+json").build(), "GET v2/albums (${ids.size})") }
        val json = runCatching { JSONObject(body) }.getOrNull()
        if (code !in 200..299) {
            val detail = json?.optJSONArray("errors").objects().firstOrNull()?.let { it.optString("detail").ifBlank { it.optString("code") } }
            throw TidalException("HTTP $code" + (detail?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: ""), code)
        }
        val albums = json?.optJSONArray("data") ?: throw TidalException(tr("Tidal respondió algo ilegible en albums", "Tidal sent an unreadable answer for albums"))
        val names = json.optJSONArray("included").objects().filter { it.optString("type") == "artists" }
            .associate { it.optString("id") to it.optJSONObject("attributes")?.optString("name").orEmpty() }
        return albums.objects().mapNotNull { album ->
            val id = album.optString("id").toLongOrNull() ?: return@mapNotNull null
            val artists = album.optJSONObject("relationships")?.optJSONObject("artists")?.optJSONArray("data").objects()
            id to artists.mapNotNull { names[it.optString("id")]?.takeIf(String::isNotBlank) }
        }.toMap()
    }

    suspend fun albumTracks(id: Long): TList<TTrack> {
        val userId = requireSession().userId
        return try {
            list("albums/$id/tracks") { TTrack.from(it) }
        } catch (e: TidalException) {
            if (e.code != 404 || e.stopsSync || session.value?.userId != userId) throw e
            // El listado de elementos admite pistas y videos, y puede envolver cada pista en "item".
            val tracks = list("albums/$id/items", only = ::isTrack) {
                val track = TTrack.from(if (it.has("item")) it.optJSONObject("item") else it)
                if (track?.albumId == 0L) track.copy(albumId = id) else track
            }
            // El total de elementos incluye videos. No equivale al número de pistas del álbum.
            TList(tracks, tracks.complete, counted = false, unreadNames = tracks.unreadNames)
        }
    }
    suspend fun artist(id: Long): TArtist = TArtist.from(get("artists/$id")) ?: throw TidalException("Artista $id ilegible")
    suspend fun artistAlbums(id: Long, max: Int = 200): TList<TAlbum> = list("artists/$id/albums", max = max) { TAlbum.from(it) }
    suspend fun artistTopTracks(id: Long): List<TTrack> = get("artists/$id/toptracks", mapOf("limit" to "20")).optJSONArray("items").objects().mapNotNull { TTrack.from(it) }

    suspend fun search(query: String, limit: Int = 20): TSearch {
        val json = get("search", mapOf("query" to query, "types" to "ARTISTS,ALBUMS,TRACKS", "limit" to "$limit", "offset" to "0"))
        return TSearch(
            artists = json.optJSONObject("artists")?.optJSONArray("items").objects().mapNotNull { TArtist.from(it) },
            albums = json.optJSONObject("albums")?.optJSONArray("items").objects().mapNotNull { TAlbum.from(it) },
            tracks = json.optJSONObject("tracks")?.optJSONArray("items").objects().mapNotNull { TTrack.from(it) },
        )
    }

    /** Los mixes personales ("Para ti"). La página de Tidal cambia de forma: se buscan los mixes donde estén. */
    suspend fun mixes(): List<TMix> {
        val json = get("pages/my_collection_my_mixes", mapOf("deviceType" to "PHONE", "locale" to "es_ES"))
        val out = LinkedHashMap<String, TMix>()
        fun walk(o: Any?) {
            when (o) {
                is JSONObject -> {
                    TMix.from(o)?.let { out.putIfAbsent(it.id, it); return }
                    o.keys().forEach { walk(o.opt(it)) }
                }
                is JSONArray -> for (i in 0 until o.length()) walk(o.opt(i))
            }
        }
        walk(json)
        return out.values.toList()
    }

    suspend fun mixTracks(id: String): List<TTrack> =
        list("mixes/$id/items", max = 200, only = ::isTrack) { TTrack.from(it.optJSONObject("item")) }

    // ------------------------------------------------------------------ me gusta (se escriben en la cuenta)

    suspend fun setFavorite(kind: String, id: String, on: Boolean) {
        val uid = requireSession().userId
        val path = "users/$uid/favorites/$kind"
        if (on) send("POST", path, mapOf(FAVORITE_FIELD.getValue(kind) to id)) else send("DELETE", "$path/$id", emptyMap())
    }

    // ------------------------------------------------------------------ reproducción

    /** Qué entrega Tidal para escuchar [trackId] en [quality] (o lo más alto que permita la cuenta y la canción). */
    suspend fun playback(trackId: Long, quality: String): TStream {
        val q = if (requireSession().pkce) quality else minOf(quality, TidalQuality.LOSSLESS, TidalQuality.ORDER)
        val json = get("tracks/$trackId/playbackinfopostpaywall", mapOf("playbackmode" to "STREAM", "audioquality" to q, "assetpresentation" to "FULL"))
        val stream = TStream.from(json)
        log.add("Pista $trackId: pedida $q, entregada ${stream.describe()}")
        return stream
    }

    // ------------------------------------------------------------------ HTTP

    private fun isTrack(o: JSONObject) = o.optString("type", "track").equals("track", ignoreCase = true)

    /**
     * Lee una lista por páginas. Lo que falte o no se entienda no la invalida: devuelve lo leído y lo marca como
     * incompleto ([TList.complete]), porque Tidal cuenta en sus totales canciones que ya no entrega.
     */
    private suspend fun <T : Any> list(
        path: String, params: Map<String, String> = emptyMap(), max: Int? = null, pageSize: Int = PAGE,
        only: (JSONObject) -> Boolean = { true }, onPage: suspend (List<T>, Int?) -> Unit = { _, _ -> }, parse: (JSONObject) -> T?,
    ): TList<T> {
        val out = ArrayList<T>()
        val unreadNames = ArrayList<String>()
        var intact = true
        var total: Int? = null
        var offset = 0
        var seen = 0
        var previousPage: String? = null
        while (true) {
            val json = get(path, params + mapOf("limit" to "$pageSize", "offset" to "$offset"))
            val array = json.optJSONArray("items") ?: throw TidalException(tr("Tidal no devolvió la lista de $path", "Tidal didn't return the list for $path"))
            val count = json.optInt("totalNumberOfItems", -1).takeIf { it >= 0 }
            if (count != null && total != null && count != total) intact = false   // la lista cambió mientras se leía
            total = count ?: total
            if (array.length() == 0) break
            val page = array.toString()
            // Repitió la página o dio otra: seguir sería leer lo mismo sin fin.
            if (page == previousPage || json.optInt("offset", offset) != offset) { intact = false; break }
            previousPage = page
            val before = out.size
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i)
                if (o != null && !only(o)) continue
                val item = o?.let(parse)
                if (item == null) {
                    intact = false
                    val unread = o?.optJSONObject("item") ?: o?.optJSONObject("playlist") ?: o
                    val name = unread?.optString("title")?.takeIf { it.isNotBlank() } ?: unread?.optString("name")
                    if (!name.isNullOrBlank()) unreadNames += name
                } else out += item
            }
            seen += array.length()
            onPage(out.subList(before, out.size).toList(), total)
            if (max != null && out.size >= max) {
                return TList(out.take(max), complete = intact, counted = total != null, unreadNames = unreadNames)
            }
            // Una página puede traer menos de lo que abarca: se avanza por el límite que aplicó Tidal, si lo dice.
            offset += maxOf(array.length(), json.optInt("limit", 0).coerceAtMost(pageSize))
            if (total?.let { offset >= it } ?: (array.length() < pageSize)) break
            if (total == null && offset >= 10_000) { intact = false; break }
        }
        return TList(out, intact && seen >= (total ?: 0), counted = total != null, unreadNames = unreadNames)
    }

    suspend fun get(path: String, params: Map<String, String> = emptyMap()): JSONObject {
        val (code, body) = authed { s -> request("GET", path, params, s) }
        if (code !in 200..299) throw TidalException(errorText(path, code, body), code)
        return runCatching { JSONObject(body) }.getOrElse { throw TidalException(tr("Tidal respondió algo ilegible en $path", "Tidal sent an unreadable answer for $path")) }
    }

    private suspend fun send(method: String, path: String, form: Map<String, String>) {
        val (code, body) = authed { s -> request(method, path, emptyMap(), s, form) }
        if (code !in 200..299) throw TidalException(errorText(path, code, body), code)
    }

    /** Hace el pedido con la sesión; si Tidal dice 401, renueva el token y reintenta una vez. */
    private suspend fun authed(call: (TidalSession) -> Pair<Int, String>): Pair<Int, String> {
        refresh(force = false)
        val first = io { call(requireSession()) }
        if (first.first != 401) return first
        log.add("HTTP 401: se renueva la sesión y se reintenta")
        refresh(force = true)
        return io { call(requireSession()) }
    }

    private fun request(method: String, path: String, params: Map<String, String>, s: TidalSession, form: Map<String, String>? = null): Pair<Int, String> {
        val diagnosticPath = ACCOUNT_PATH.replaceFirst(path, "users/<cuenta>")
        val url = (apiBase + path).toHttpUrl().newBuilder().apply {
            params.forEach { (k, v) -> addQueryParameter(k, v) }
            addQueryParameter("countryCode", s.countryCode)
            if (s.sessionId.isNotEmpty() && method == "GET") addQueryParameter("sessionId", s.sessionId)
        }.build()
        val builder = authorized(url, s)
        when (method) {
            "POST" -> builder.post(FormBody.Builder().apply { form.orEmpty().forEach { (k, v) -> add(k, v) } }.build())
            "DELETE" -> builder.delete()
        }
        return call(builder.build(), "$method $diagnosticPath")
    }

    private fun authorized(url: HttpUrl, s: TidalSession) = Request.Builder().url(url)
        .header("Authorization", "${s.tokenType} ${s.accessToken}")
        .header("User-Agent", USER_AGENT)
        .header("x-tidal-client-version", CLIENT_VERSION)

    /** Hace el pedido y anota [label] con su resultado en el registro. */
    private fun call(request: Request, label: String): Pair<Int, String> = try {
        http.newCall(request).execute().use { r ->
            val body = r.body?.string().orEmpty()
            log.add("$label → ${r.code}")
            r.code to body
        }
    } catch (e: IOException) {
        log.add("$label → sin conexión")
        throw TidalException(tr("Sin conexión con Tidal", "No connection to Tidal"), 0, offline = true)
    }

    /** Renueva el token si está por caducar (o siempre, con [force]). */
    private suspend fun refresh(force: Boolean) = refreshLock.withLock {
        val s = _session.value ?: return@withLock
        if (!force && s.expiresAt - System.currentTimeMillis() > 60_000) return@withLock
        val (code, body) = io {
            try {
                postForm(authBase + "token", mapOf(
                    "grant_type" to "refresh_token", "refresh_token" to s.refreshToken,
                    "client_id" to if (s.pkce) keys.pkceClientId else keys.deviceClientId,
                    "client_secret" to if (s.pkce) keys.pkceClientSecret else keys.deviceClientSecret,
                ))
            } catch (e: IOException) {
                throw TidalException(tr("Sin conexión con Tidal", "No connection to Tidal"), 0, offline = true)
            }
        }
        if (code !in 200..299) {
            if (code == 400 || code == 401) {
                setSession(null, renewing = s)
                throw TidalException(tr("La sesión de Tidal caducó. Vuelve a conectar la cuenta.", "The Tidal session expired. Connect the account again."), code, expired = true)
            }
            throw TidalException(tr("No se pudo renovar la sesión de Tidal ($code)", "Couldn't renew the Tidal session ($code)"), code, authFailure = true)
        }
        val json = JSONObject(body)
        setSession(s.copy(
            accessToken = json.getString("access_token"),
            tokenType = json.optString("token_type", s.tokenType),
            expiresAt = System.currentTimeMillis() + json.optLong("expires_in", 3600) * 1000,
            // Tidal puede rotar el refresh token: si viene uno nuevo, el viejo deja de valer.
            refreshToken = json.optString("refresh_token").ifEmpty { s.refreshToken },
        ), renewing = s)
        log.add("Sesión renovada")
    }

    private fun postForm(url: String, fields: Map<String, String>, quiet: Boolean = false): Pair<Int, String> {
        val form = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
        return http.newCall(Request.Builder().url(url).post(form).header("User-Agent", USER_AGENT).build()).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (!quiet) log.add("POST ${url.substringAfter("//").substringBefore('?')} → ${r.code}")
            r.code to body
        }
    }

    private fun errorText(path: String, code: Int, body: String): String {
        val msg = runCatching { JSONObject(body).optString("userMessage") }.getOrNull()?.takeIf { it.isNotBlank() }
        return when (code) {
            404 -> tr("Tidal no encontró lo pedido", "Tidal didn't find what was asked for")
            429 -> tr("Tidal pide esperar un momento (demasiados pedidos)", "Tidal asks to wait a moment (too many requests)")
            else -> "Tidal respondió $code" + (msg?.let { ": $it" } ?: " en ${path.substringBefore('/')}")
        }
    }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private fun b64url(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    companion object {
        const val SESSION = "tidal.session"
        const val PKCE_REDIRECT = "https://tidal.com/android/login/auth"
        // Comparamos el destino literal antes de interpretar la consulta, sin normalizar la ruta.
        fun isPkceRedirect(target: String): Boolean =
            target.substringBefore('?') == PKCE_REDIRECT && '#' !in target

        const val CLIENT_VERSION = "2025.7.16"
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 12; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/91.0.4472.114 Safari/537.36"
        private const val SCOPE = "r_usr w_usr w_sub"
        private const val PAGE = 100
        /** Cuántos álbumes admite la API oficial por pedido. */
        const val BLOCK = 20
        private val ACCOUNT_PATH = Regex("^users/[^/]+")
        private val ORDER = mapOf("order" to "DATE", "orderDirection" to "DESC")
        private val FAVORITE_FIELD = mapOf("tracks" to "trackIds", "albums" to "albumIds", "artists" to "artistIds", "playlists" to "uuids")
    }
}

/** Claves de cliente (D-132): fuera del repositorio, se inyectan al compilar. Sin ellas, Tidal está desactivado. */
data class TidalKeys(val deviceClientId: String, val deviceClientSecret: String, val pkceClientId: String, val pkceClientSecret: String) {
    val deviceAvailable: Boolean get() = deviceClientId.isNotBlank() && deviceClientSecret.isNotBlank()
    val pkceAvailable: Boolean get() = pkceClientId.isNotBlank() && pkceClientSecret.isNotBlank()
    val available: Boolean get() = deviceAvailable || pkceAvailable

    internal fun requireDevice() {
        if (!deviceAvailable) throw TidalException(tr("Este APK no tiene configurado el acceso de Tidal con código", "This APK doesn't have Tidal code access configured"))
    }

    internal fun requirePkce() {
        if (!pkceAvailable) throw TidalException(tr("Este APK no tiene configurado el acceso web de Tidal", "This APK doesn't have Tidal web access configured"))
    }

    override fun toString() = "TidalKeys(deviceAvailable=$deviceAvailable, pkceAvailable=$pkceAvailable)"
}

/**
 * Una lista leída de Tidal. Si no está [complete], lo que falta no confirma ninguna baja. [counted]: Tidal dijo cuántos
 * elementos tiene; si no, solo se sabe que no hay más páginas.
 */
class TList<T>(items: List<T>, val complete: Boolean, val counted: Boolean, internal val unreadNames: List<String> = emptyList()) : List<T> by items

/** Un error de Tidal con su código HTTP (0 si no hubo respuesta). */
class TidalException(
    message: String, val code: Int = 0, val offline: Boolean = false, val expired: Boolean = false,
    private val authFailure: Boolean = false,
) : IOException(message) {
    internal val stopsSync: Boolean get() = offline || expired || authFailure || code == 401 || code == 403
}

/** La sesión guardada (cifrada). [pkce] = login web, el único con Hi-Res. */
data class TidalSession(
    val accessToken: String, val refreshToken: String, val tokenType: String, val expiresAt: Long,
    val userId: Long, val countryCode: String, val sessionId: String, val pkce: Boolean,
) {
    fun toJson(): String = JSONObject().put("accessToken", accessToken).put("refreshToken", refreshToken).put("tokenType", tokenType)
        .put("expiresAt", expiresAt).put("userId", userId).put("countryCode", countryCode).put("sessionId", sessionId).put("pkce", pkce).toString()

    companion object {
        fun fromJson(text: String): TidalSession? = runCatching {
            val o = JSONObject(text)
            TidalSession(o.getString("accessToken"), o.getString("refreshToken"), o.optString("tokenType", "Bearer"), o.getLong("expiresAt"),
                o.getLong("userId"), o.getString("countryCode"), o.optString("sessionId"), o.optBoolean("pkce"))
        }.getOrNull()
    }
}

/** Login con código: el usuario abre [url] y confirma [userCode]. */
data class DeviceLogin(val deviceCode: String, val userCode: String, val url: String, val expiresInSec: Int, val intervalSec: Int)

/** Login web: se abre [url] y se espera la vuelta a [TidalApi.PKCE_REDIRECT] con el código. */
class PkceLogin(val url: String, val verifier: String, val uniqueKey: String)

/** Calidades que se le piden a Tidal, de menor a mayor. */
object TidalQuality {
    const val HIGH = "HIGH"                       // AAC 320 kbps
    const val LOSSLESS = "LOSSLESS"               // FLAC 16/44,1
    const val HI_RES = "HI_RES_LOSSLESS"          // FLAC hasta 24/192
    val ORDER = Comparator<String> { a, b -> rank(a) - rank(b) }
    fun rank(q: String) = when (q) { "LOW" -> 0; HIGH -> 1; LOSSLESS -> 2; "HI_RES" -> 3; HI_RES -> 4; else -> 2 }
    fun label(q: String) = when (q) { HIGH -> "AAC 320"; LOSSLESS -> "Calidad CD"; HI_RES -> "Hi-Res"; else -> q }
}

/** Registro de diagnóstico de los pedidos a Tidal (sin tokens), para Ajustes › Diagnóstico. */
class TidalLog(private val max: Int = 200) {
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines
    fun add(text: String) {
        val t = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date())
        synchronized(this) { _lines.value = (_lines.value + "$t $text").takeLast(max) }
    }
}

internal fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
