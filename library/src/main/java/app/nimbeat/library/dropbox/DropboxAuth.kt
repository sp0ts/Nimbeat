// Portado de Mod Aurora (sp0ts/ModAurora, cliente de Dropbox), Apache 2.0. Ver D-91 y el README.
// Cambios de Nimbeat: app key por configuración (D-44), org.json en vez de Gson, elegir cuenta (D-48).
package app.nimbeat.library.dropbox

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** OAuth2 PKCE sin app secret; el acceso offline devuelve un refresh token que no caduca. */
class DropboxAuth(val appKey: String, private val http: OkHttpClient, private val tokenUrl: String = TOKEN) {
    val redirectScheme get() = "db-$appKey"
    val redirect get() = "$redirectScheme://$REDIRECT_HOST"

    /** [chooseAccount]: obliga a Dropbox a preguntar la cuenta, para conectar una segunda (D-48). */
    fun authorizeUrl(verifier: String, state: String, chooseAccount: Boolean): String =
        AUTHORIZE.toHttpUrl().newBuilder()
            .addQueryParameter("client_id", appKey)
            .addQueryParameter("response_type", "code")
            .addQueryParameter("redirect_uri", redirect)
            .addQueryParameter("code_challenge_method", "S256")
            .addQueryParameter("code_challenge", challenge(verifier))
            .addQueryParameter("token_access_type", "offline")
            .addQueryParameter("scope", SCOPES)
            .addQueryParameter("state", state)
            .apply { if (chooseAccount) addQueryParameter("force_reauthentication", "true") }
            .build().toString()

    suspend fun exchangeCode(code: String, verifier: String): Token = withContext(Dispatchers.IO) {
        post(FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", redirect)
            .add("client_id", appKey)
            .add("code_verifier", verifier)
            .build())
    }

    /** Bloqueante: lo llama el cliente con su propio candado, en un hilo de E/S. */
    fun refresh(refreshToken: String): Token =
        post(FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .add("client_id", appKey)
            .build())

    private fun post(form: FormBody): Token {
        val req = Request.Builder().url(tokenUrl).post(form).build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                // 400 invalid_grant: se revocó el permiso o caducó el código
                if (resp.code == 400 || resp.code == 401) throw DropboxAuthException("token HTTP ${resp.code}: ${body.take(200)}")
                throw IOException("Dropbox token HTTP ${resp.code}")
            }
            val o = JSONObject(body)
            val access = o.optString("access_token")
            if (access.isBlank()) throw IOException("Dropbox no devolvió access_token")
            return Token(access, o.optString("refresh_token").ifBlank { null }, o.optLong("expires_in"), o.optString("account_id"))
        }
    }

    data class Token(val accessToken: String, val refreshToken: String?, val expiresIn: Long, val accountId: String) {
        override fun toString() = "Token(account=$accountId)"   // nunca al registro
    }

    companion object {
        const val REDIRECT_HOST = "oauth2"
        const val AUTHORIZE = "https://www.dropbox.com/oauth2/authorize"
        const val TOKEN = "https://api.dropboxapi.com/oauth2/token"
        const val SCOPES = "account_info.read files.metadata.read files.content.read"
        private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"

        fun newVerifier(): String {
            val rnd = SecureRandom()
            return (1..96).map { UNRESERVED[rnd.nextInt(UNRESERVED.length)] }.joinToString("")
        }

        fun newState(): String = newVerifier().take(32)

        fun challenge(verifier: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
        }
    }
}

/** Se revocó el permiso o ya no vale: hay que volver a conectar la cuenta. */
class DropboxAuthException(message: String) : IOException(message)
