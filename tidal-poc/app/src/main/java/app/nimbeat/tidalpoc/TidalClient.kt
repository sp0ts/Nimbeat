package app.nimbeat.tidalpoc

import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

class TidalException(message: String) : Exception(message)

data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Int,
    /** La mejor calidad que Tidal declara para la canción (LOSSLESS, HI_RES_LOSSLESS…). */
    val audioQuality: String,
    /** Etiquetas de Tidal: LOSSLESS, HIRES_LOSSLESS, DOLBY_ATMOS… */
    val tags: List<String>,
    val streamable: Boolean,
)

/** Lo que Tidal entrega para reproducir una canción. */
data class StreamInfo(
    val trackId: Long,
    val requested: Quality,
    val audioQuality: String,
    val audioMode: String,
    val bitDepth: Int?,
    val sampleRate: Int?,
    val codec: String,
    /** "BTS" (enlace directo) o "DASH" (manifiesto MPD por segmentos). */
    val kind: String,
    val url: String?,
    val mpd: String?,
    val encrypted: Boolean,
) {
    fun describe(): String = buildString {
        append(audioQuality)
        if (bitDepth != null && sampleRate != null) append(" · $bitDepth bit / ${"%.1f".format(sampleRate / 1000.0)} kHz")
        append(" · $codec · $kind")
    }
}

/** Datos del login con código: el usuario abre [url] y confirma [userCode]. */
data class DeviceLogin(
    val deviceCode: String,
    val userCode: String,
    val url: String,
    val expiresInSec: Int,
    val intervalSec: Int,
)

/** Datos del login web (PKCE): se abre [url] y se espera la redirección con el código. */
class PkceLogin(val url: String, val verifier: String, val uniqueKey: String)

/**
 * Cliente mínimo de la API no oficial de Tidal (v1), escrito a partir de python-tidal:
 * login con código o web, búsqueda, favoritos y datos de reproducción.
 */
class TidalClient(private val store: SessionStore) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val refreshLock = Mutex()

    @Volatile
    var session: TidalSession? = store.load()
        private set

    // ---------- Login con código ----------

    suspend fun startDeviceLogin(): DeviceLogin = io {
        val json = postForm(
            TidalConfig.DEVICE_AUTH_URL,
            mapOf("client_id" to TidalConfig.DEVICE_CLIENT_ID, "scope" to "r_usr w_usr w_sub"),
        ).let { (code, body) ->
            if (code !in 200..299) throw TidalException("No se pudo iniciar el login ($code): $body")
            JSONObject(body)
        }
        val complete = json.optString("verificationUriComplete").ifEmpty { json.getString("verificationUri") }
        DeviceLogin(
            deviceCode = json.getString("deviceCode"),
            userCode = json.getString("userCode"),
            url = if (complete.startsWith("http")) complete else "https://$complete",
            expiresInSec = json.optInt("expiresIn", 300),
            intervalSec = json.optInt("interval", 2).coerceAtLeast(1),
        )
    }

    /** Espera a que el usuario apruebe el código. Devuelve la sesión o lanza error si caduca. */
    suspend fun awaitDeviceLogin(login: DeviceLogin): TidalSession {
        var remaining = login.expiresInSec
        while (remaining > 0) {
            val (code, body) = io {
                postForm(
                    TidalConfig.TOKEN_URL,
                    mapOf(
                        "client_id" to TidalConfig.DEVICE_CLIENT_ID,
                        "client_secret" to TidalConfig.DEVICE_CLIENT_SECRET,
                        "device_code" to login.deviceCode,
                        "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
                        "scope" to "r_usr w_usr w_sub",
                    ),
                    quiet = true,
                )
            }
            if (code in 200..299) {
                DebugLog.add("Login con código aprobado")
                return finishLogin(JSONObject(body), pkce = false)
            }
            val error = runCatching { JSONObject(body).optString("error") }.getOrDefault("")
            if (error == "expired_token") break
            if (error != "authorization_pending") DebugLog.add("Login con código: $code $body")
            delay(login.intervalSec * 1000L)
            remaining -= login.intervalSec
        }
        throw TidalException("El código caducó. Vuelve a intentarlo.")
    }

    // ---------- Login web (PKCE, Hi-Res) ----------

    fun startPkceLogin(): PkceLogin {
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val verifier = b64url(bytes)
        val challenge = b64url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val uniqueKey = java.lang.Long.toHexString(SecureRandom().nextLong())
        val url = Uri.parse(TidalConfig.PKCE_AUTH_URL).buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", TidalConfig.PKCE_REDIRECT)
            .appendQueryParameter("client_id", TidalConfig.PKCE_CLIENT_ID)
            .appendQueryParameter("lang", "ES")
            .appendQueryParameter("appMode", "android")
            .appendQueryParameter("client_unique_key", uniqueKey)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("restrict_signup", "true")
            .build().toString()
        return PkceLogin(url, verifier, uniqueKey)
    }

    /** [redirectUrl] es la dirección a la que Tidal redirige tras el login (trae `code`). */
    suspend fun finishPkceLogin(login: PkceLogin, redirectUrl: String): TidalSession {
        val code = Uri.parse(redirectUrl).getQueryParameter("code")
            ?: throw TidalException("La redirección no trae el código: $redirectUrl")
        val (status, body) = io {
            postForm(
                TidalConfig.TOKEN_URL,
                mapOf(
                    "code" to code,
                    "client_id" to TidalConfig.PKCE_CLIENT_ID,
                    "grant_type" to "authorization_code",
                    "redirect_uri" to TidalConfig.PKCE_REDIRECT,
                    "scope" to "r_usr+w_usr+w_sub",
                    "code_verifier" to login.verifier,
                    "client_unique_key" to login.uniqueKey,
                ),
                logBody = false,
            )
        }
        if (status !in 200..299) throw TidalException("Tidal rechazó el código ($status): $body")
        return finishLogin(JSONObject(body), pkce = true)
    }

    private suspend fun finishLogin(token: JSONObject, pkce: Boolean): TidalSession = io {
        val accessToken = token.getString("access_token")
        val tokenType = token.optString("token_type", "Bearer")
        val info = http.newCall(
            Request.Builder().url(TidalConfig.API_V1 + "sessions")
                .header("Authorization", "$tokenType $accessToken")
                .header("User-Agent", TidalConfig.USER_AGENT)
                .header("x-tidal-client-version", TidalConfig.CLIENT_VERSION)
                .build(),
        ).execute().use { response ->
            val body = response.body?.string().orEmpty()
            DebugLog.add("GET sessions → ${response.code} ${body.take(300)}")
            if (!response.isSuccessful) throw TidalException("No se pudo leer la sesión (${response.code})")
            JSONObject(body)
        }
        val s = TidalSession(
            accessToken = accessToken,
            refreshToken = token.getString("refresh_token"),
            tokenType = tokenType,
            expiresAt = System.currentTimeMillis() + token.optLong("expires_in", 3600) * 1000,
            userId = info.getLong("userId"),
            countryCode = info.getString("countryCode"),
            sessionId = info.optString("sessionId"),
            pkce = pkce,
        )
        DebugLog.add("Conectado: usuario ${s.userId}, país ${s.countryCode}, login ${if (pkce) "web (Hi-Res)" else "con código"}")
        setSession(s)
        s
    }

    fun logout() {
        setSession(null)
        DebugLog.add("Sesión cerrada")
    }

    private fun setSession(s: TidalSession?) {
        session = s
        store.save(s)
    }

    // ---------- Catálogo ----------

    suspend fun search(query: String): List<Track> {
        val json = get("search", mapOf("query" to query, "types" to "TRACKS", "limit" to "50", "offset" to "0"))
        return parseTracks(json.optJSONObject("tracks")?.optJSONArray("items"), wrapped = false)
    }

    suspend fun favoriteTracks(): List<Track> {
        val s = session ?: throw TidalException("No hay sesión")
        val json = get(
            "users/${s.userId}/favorites/tracks",
            mapOf("limit" to "200", "offset" to "0", "order" to "DATE", "orderDirection" to "DESC"),
        )
        return parseTracks(json.optJSONArray("items"), wrapped = true)
    }

    suspend fun stream(track: Track, quality: Quality): StreamInfo {
        val json = get(
            "tracks/${track.id}/playbackinfopostpaywall",
            mapOf("playbackmode" to "STREAM", "audioquality" to quality.name, "assetpresentation" to "FULL"),
        )
        val mime = json.optString("manifestMimeType")
        val manifest = String(Base64.decode(json.getString("manifest"), Base64.DEFAULT))
        val base = StreamInfo(
            trackId = track.id,
            requested = quality,
            audioQuality = json.optString("audioQuality"),
            audioMode = json.optString("audioMode"),
            bitDepth = json.optInt("bitDepth").takeIf { it > 0 },
            sampleRate = json.optInt("sampleRate").takeIf { it > 0 },
            codec = "?",
            kind = "?",
            url = null,
            mpd = null,
            encrypted = false,
        )
        val info = when {
            mime.contains("vnd.tidal.bts") -> {
                val m = JSONObject(manifest)
                val enc = m.optString("encryptionType", "NONE")
                base.copy(
                    codec = m.optString("codecs").uppercase(),
                    kind = "BTS",
                    url = m.getJSONArray("urls").getString(0),
                    encrypted = enc != "NONE" && enc.isNotEmpty(),
                )
            }
            mime.contains("dash+xml") -> base.copy(
                codec = Regex("codecs=\"([^\"]+)\"").find(manifest)?.groupValues?.get(1)?.uppercase() ?: "?",
                kind = "DASH",
                mpd = manifest,
                encrypted = manifest.contains("ContentProtection"),
            )
            else -> throw TidalException("Tipo de manifiesto desconocido: $mime")
        }
        DebugLog.add("Stream ${track.id}: pedida ${quality.name}, entregada ${info.describe()}${if (info.encrypted) " (CIFRADO)" else ""}")
        return info
    }

    private fun parseTracks(items: JSONArray?, wrapped: Boolean): List<Track> {
        if (items == null) return emptyList()
        return (0 until items.length()).mapNotNull { i ->
            val raw = items.optJSONObject(i) ?: return@mapNotNull null
            val o = if (wrapped) raw.optJSONObject("item") ?: return@mapNotNull null else raw
            val artists = o.optJSONArray("artists")
            val artistNames = if (artists != null && artists.length() > 0) {
                (0 until artists.length()).joinToString(", ") { artists.getJSONObject(it).optString("name") }
            } else {
                o.optJSONObject("artist")?.optString("name").orEmpty()
            }
            val version = o.optString("version").takeIf { it.isNotBlank() && it != "null" }
            val tagsJson = o.optJSONObject("mediaMetadata")?.optJSONArray("tags")
            Track(
                id = o.getLong("id"),
                title = o.optString("title") + (version?.let { " ($it)" } ?: ""),
                artist = artistNames,
                album = o.optJSONObject("album")?.optString("title").orEmpty(),
                durationSec = o.optInt("duration"),
                audioQuality = o.optString("audioQuality"),
                tags = tagsJson?.let { t -> (0 until t.length()).map { t.getString(it) } } ?: emptyList(),
                streamable = o.optBoolean("allowStreaming", true) && o.optBoolean("streamReady", true),
            )
        }
    }

    // ---------- HTTP ----------

    private suspend fun get(path: String, params: Map<String, String>): JSONObject {
        val first = getOnce(path, params)
        if (first.first == 401) {
            DebugLog.add("401: se renueva el token y se reintenta")
            refresh(force = true)
            val second = getOnce(path, params)
            return checkJson(path, second)
        }
        return checkJson(path, first)
    }

    private fun checkJson(path: String, result: Pair<Int, String>): JSONObject {
        val (code, body) = result
        if (code !in 200..299) {
            val msg = runCatching { JSONObject(body).optString("userMessage") }.getOrNull()?.takeIf { it.isNotBlank() }
            throw TidalException("Tidal respondió $code en $path${msg?.let { ": $it" } ?: ""}")
        }
        return JSONObject(body)
    }

    private suspend fun getOnce(path: String, params: Map<String, String>): Pair<Int, String> {
        refresh(force = false)
        val s = session ?: throw TidalException("No hay sesión")
        return io {
            val url = (TidalConfig.API_V1 + path).toHttpUrl().newBuilder().apply {
                params.forEach { (k, v) -> addQueryParameter(k, v) }
                addQueryParameter("countryCode", s.countryCode)
                if (s.sessionId.isNotEmpty()) addQueryParameter("sessionId", s.sessionId)
            }.build()
            http.newCall(
                Request.Builder().url(url)
                    .header("Authorization", "${s.tokenType} ${s.accessToken}")
                    .header("User-Agent", TidalConfig.USER_AGENT)
                    .header("x-tidal-client-version", TidalConfig.CLIENT_VERSION)
                    .build(),
            ).execute().use { response ->
                val body = response.body?.string().orEmpty()
                DebugLog.add("GET $path → ${response.code}${if (response.isSuccessful) "" else " ${body.take(400)}"}")
                response.code to body
            }
        }
    }

    /** Renueva el token si está por caducar (o siempre, con [force]). */
    private suspend fun refresh(force: Boolean) = refreshLock.withLock {
        val s = session ?: return@withLock
        if (!force && s.expiresAt - System.currentTimeMillis() > 60_000) return@withLock
        val (code, body) = io {
            postForm(
                TidalConfig.TOKEN_URL,
                mapOf(
                    "grant_type" to "refresh_token",
                    "refresh_token" to s.refreshToken,
                    "client_id" to if (s.pkce) TidalConfig.PKCE_CLIENT_ID else TidalConfig.DEVICE_CLIENT_ID,
                    "client_secret" to if (s.pkce) TidalConfig.PKCE_CLIENT_SECRET else TidalConfig.DEVICE_CLIENT_SECRET,
                ),
                logBody = false,
            )
        }
        if (code !in 200..299) {
            DebugLog.add("No se pudo renovar el token ($code): ${body.take(300)}")
            if (code == 400 || code == 401) {
                setSession(null)
                throw TidalException("La sesión caducó. Inicia sesión de nuevo.")
            }
            throw TidalException("No se pudo renovar el token ($code)")
        }
        val json = JSONObject(body)
        setSession(
            s.copy(
                accessToken = json.getString("access_token"),
                tokenType = json.optString("token_type", s.tokenType),
                expiresAt = System.currentTimeMillis() + json.optLong("expires_in", 3600) * 1000,
                // Tidal puede rotar el refresh token: si viene uno nuevo, el viejo deja de valer.
                refreshToken = json.optString("refresh_token").ifEmpty { s.refreshToken },
            ),
        )
        DebugLog.add("Token renovado")
    }

    private fun postForm(
        url: String,
        fields: Map<String, String>,
        logBody: Boolean = true,
        quiet: Boolean = false,
    ): Pair<Int, String> {
        val form = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
        return http.newCall(
            Request.Builder().url(url).post(form).header("User-Agent", TidalConfig.USER_AGENT).build(),
        ).execute().use { response ->
            val body = response.body?.string().orEmpty()
            val shown = if (logBody || !response.isSuccessful) " ${body.take(300)}" else ""
            if (!quiet) DebugLog.add("POST ${url.substringAfter("//")} → ${response.code}$shown")
            response.code to body
        }
    }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private fun b64url(bytes: ByteArray) =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
}
