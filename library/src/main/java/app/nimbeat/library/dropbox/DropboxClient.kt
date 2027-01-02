// Portado de Mod Aurora (sp0ts/ModAurora, cliente de Dropbox), Apache 2.0. Ver D-91 y el README.
// Cambios de Nimbeat: org.json en vez de Gson, descarga completa a archivo y prioridad de la reproducción.
package app.nimbeat.library.dropbox

import app.nimbeat.library.publish
import app.nimbeat.library.server.waitAsked
import app.nimbeat.library.tr

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.coroutineContext

data class DropboxAccount(val accountId: String, val displayName: String, val email: String)

/** Un archivo o un borrado de list_folder. Las carpetas no se devuelven (salvo los borrados, que pueden serlo). */
data class DropboxEntry(
    val deleted: Boolean,
    val id: String,
    val pathLower: String,
    val pathDisplay: String,
    val rev: String,
    val size: Long,
)

data class DropboxPage(val entries: List<DropboxEntry>, val cursor: String, val hasMore: Boolean)

data class DropboxFolder(val name: String, val path: String)
data class DropboxFolderListing(val folders: List<DropboxFolder>, val audioFiles: Int)

open class DropboxApiException(val status: Int, val summary: String, val retryAfterMs: Long? = null) : IOException("Dropbox HTTP $status: $summary")
/** El cursor de list_folder ya no vale: hay que listar desde cero. */
class DropboxCursorResetException : DropboxApiException(409, "reset")
class DropboxPathNotFoundException(val path: String) : DropboxApiException(409, "path/not_found")

/**
 * API v2 de Dropbox. El access token vive solo en memoria y se renueva con el refresh token cuando caduca o el
 * servidor lo rechaza. Con 429 o 5xx espera lo que diga Retry-After (D-42: el escaneo no debe pelear con el límite).
 */
class DropboxClient(
    private val auth: DropboxAuth,
    private val refreshToken: () -> String,
    private val http: OkHttpClient,
    private val apiHost: String = "https://api.dropboxapi.com",
    private val contentHost: String = "https://content.dropboxapi.com",
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    @Volatile private var accessToken: String? = null
    @Volatile private var expiresAt: Long = 0

    /** El token del login: así las primeras llamadas no necesitan renovarlo. */
    fun prime(token: DropboxAuth.Token) = synchronized(lock) {
        accessToken = token.accessToken
        expiresAt = now() + token.expiresIn.coerceAtLeast(0) * 1000
    }

    private fun token(): String = synchronized(lock) {
        val current = accessToken
        // se renueva un minuto antes, para que un escaneo largo no empiece con un token a punto de caducar
        if (current != null && now() < expiresAt - 60_000) return current
        val fresh = auth.refresh(refreshToken())
        accessToken = fresh.accessToken
        expiresAt = now() + fresh.expiresIn.coerceAtLeast(0) * 1000
        fresh.accessToken
    }

    suspend fun currentAccount(): DropboxAccount {
        val o = rpc("users/get_current_account", null)
        val name = o.optJSONObject("name")
        return DropboxAccount(
            accountId = o.optString("account_id"),
            displayName = name?.optString("display_name").orEmpty().ifBlank { o.optString("email") },
            email = o.optString("email"),
        )
    }

    suspend fun listFolder(path: String, recursive: Boolean = true, limit: Int = 2000): DropboxPage {
        val body = JSONObject()
            .put("path", path)
            .put("recursive", recursive)
            .put("include_deleted", false)
            .put("include_non_downloadable_files", false)
            .put("limit", limit)
        return try {
            parsePage(rpc("files/list_folder", body))
        } catch (e: DropboxApiException) {
            if (e.status == 409 && e.summary.startsWith("path/not_found")) throw DropboxPathNotFoundException(path)
            throw e
        }
    }

    suspend fun listFolderContinue(cursor: String): DropboxPage = try {
        parsePage(rpc("files/list_folder/continue", JSONObject().put("cursor", cursor)))
    } catch (e: DropboxApiException) {
        if (e.status == 409 && e.summary.startsWith("reset")) throw DropboxCursorResetException()
        throw e
    }

    /** Las subcarpetas de una carpeta ("" es todo Dropbox) y cuántas canciones hay directamente en ella, para elegir la carpeta. */
    suspend fun folder(path: String, isAudio: (String) -> Boolean): DropboxFolderListing {
        val folders = ArrayList<DropboxFolder>()
        var audio = 0
        val first = JSONObject().put("path", path).put("recursive", false).put("include_deleted", false).put("limit", 2000)
        var page = try {
            rpc("files/list_folder", first)
        } catch (e: DropboxApiException) {
            if (e.status == 409 && e.summary.startsWith("path/not_found")) throw DropboxPathNotFoundException(path)
            throw e
        }
        while (true) {
            val entries = page.optJSONArray("entries")
            for (i in 0 until (entries?.length() ?: 0)) {
                val e = entries!!.getJSONObject(i)
                when (e.optString(".tag")) {
                    "folder" -> folders += DropboxFolder(e.optString("name"), e.optString("path_display"))
                    "file" -> if (isAudio(e.optString("path_lower"))) audio++
                }
            }
            if (!page.optBoolean("has_more")) break
            page = rpc("files/list_folder/continue", JSONObject().put("cursor", page.optString("cursor")))
        }
        return DropboxFolderListing(folders.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }), audio)
    }

    // Mientras se descarga algo para reproducir, las lecturas de etiquetas esperan: la canción va primero.
    private val playbackDownloads = AtomicInteger()
    private suspend fun yieldToPlayback() {
        var waited = 0L
        while (playbackDownloads.get() > 0 && waited < 60_000) { delay(250); waited += 250 }
    }

    /** Lecturas parciales hechas y bytes recibidos (para el resumen del escaneo). */
    val partialReads = java.util.concurrent.atomic.AtomicLong()
    val partialBytes = java.util.concurrent.atomic.AtomicLong()

    /** Enlace directo al archivo, válido unas 4 horas (para que un Chromecast lo lea sin pasar por el teléfono, D-124). */
    suspend fun temporaryLink(pathOrId: String): String =
        rpc("files/get_temporary_link", JSONObject().put("path", pathOrId)).getString("link")

    /** Bytes [offset, offset+length) de un archivo, para leer etiquetas sin bajar el audio. Menos bytes solo si el archivo es más corto. */
    suspend fun download(pathOrId: String, offset: Long, length: Int): ByteArray {
        require(offset >= 0 && length > 0)
        yieldToPlayback()
        partialReads.incrementAndGet()
        return call("files/download", contentHost, { b ->
            b.header("Dropbox-API-Arg", apiArg(JSONObject().put("path", pathOrId)))
                .header("Range", "bytes=$offset-${offset + length - 1}")
                .post(EMPTY)
        }, retryCuts = true) { resp ->
            val body = resp.body ?: return@call ByteArray(0)
            // un servidor que ignora Range responde 200 con todo el archivo: se lee solo lo pedido
            if (resp.code == 206) body.bytes() else body.byteStream().use { input ->
                var left = offset
                while (left > 0) { val s = input.skip(left); if (s <= 0) { if (input.read() < 0) break; left-- } else left -= s }
                input.readNBytesCompat(length)
            }
        }.also { partialBytes.addAndGet(it.size.toLong()) }
    }

    /**
     * Desde [offset] hasta el final del archivo, para el streaming (2c): [consume] lee el cuerpo mientras llega y
     * puede cortar cuando quiera. Tiene prioridad sobre el escaneo.
     */
    suspend fun fetchFrom(pathOrId: String, offset: Long, consume: (java.io.InputStream) -> Unit) {
        playbackDownloads.incrementAndGet()
        try {
            call("files/download", contentHost, { b ->
                b.header("Dropbox-API-Arg", apiArg(JSONObject().put("path", pathOrId)))
                    .apply { if (offset > 0) header("Range", "bytes=$offset-") }
                    .post(EMPTY)
            }) { resp ->
                val body = resp.body ?: throw IOException(tr("Dropbox respondió sin contenido", "Dropbox sent an empty answer"))
                body.byteStream().use { input ->
                    // un servidor que ignora Range manda todo: se salta hasta donde se pidió
                    if (offset > 0 && resp.code != 206) {
                        var left = offset
                        while (left > 0) { val s = input.skip(left); if (s <= 0) { if (input.read() < 0) break; left-- } else left -= s }
                    }
                    consume(input)
                }
            }
        } finally {
            playbackDownloads.decrementAndGet()
        }
    }

    /** El archivo entero a [target] (pasando por un temporal). [priority]: para reproducir (el escaneo espera). */
    suspend fun downloadTo(pathOrId: String, target: File, priority: Boolean = true) {
        if (priority) playbackDownloads.incrementAndGet()
        try {
            publish(target) { tmp ->
                call("files/download", contentHost, { b ->
                    b.header("Dropbox-API-Arg", apiArg(JSONObject().put("path", pathOrId))).post(EMPTY)
                }) { resp ->
                    val body = resp.body ?: throw IOException(tr("Dropbox respondió sin contenido", "Dropbox sent an empty answer"))
                    body.byteStream().use { input -> tmp.outputStream().use { out -> input.copyTo(out, 1 shl 16) } }
                }
            }
        } finally {
            if (priority) playbackDownloads.decrementAndGet()
        }
    }

    private suspend fun rpc(endpoint: String, body: JSONObject?): JSONObject =
        // get_current_account no lleva cuerpo: Dropbox quiere un "null" literal con el tipo JSON
        call(endpoint, apiHost, { it.post((body?.toString() ?: "null").toRequestBody(JSON)) }, retryCuts = true) { resp ->
            JSONObject(resp.body?.string().orEmpty())
        }

    /**
     * Una llamada con renovación del token ante 401 y esperas ante 429/5xx. [read] solo corre con respuesta correcta.
     * [retryCuts]: si la red se corta (cambio de Wi-Fi a datos, VPN), se espera y se repite. Solo donde repetir [read] no
     * tiene efectos: no en el streaming, que ya entregó parte del audio.
     */
    private suspend fun <T> call(endpoint: String, host: String, build: (Request.Builder) -> Request.Builder,
                                 retryCuts: Boolean = false, read: (Response) -> T): T =
        withContext(Dispatchers.IO) {
            var attempt = 0
            var cuts = 0
            var refreshed = false
            while (true) {
                coroutineContext.ensureActive()
                // Otra llamada ya recibió un 429: volver a abrir una canción no lo acorta (D-342).
                (quietUntil - System.currentTimeMillis()).takeIf { it > 0 }?.let { delay(it) }
                attempt++
                val outcome: Outcome<T> = try { http.newCall(
                    build(Request.Builder().url("$host/2/$endpoint").header("Authorization", "Bearer ${token()}")).build(),
                ).execute().use { resp ->
                    when {
                        resp.isSuccessful -> Outcome.Ok(read(resp))
                        resp.code == 401 && !refreshed -> Outcome.Refresh
                        resp.code == 401 -> throw DropboxAuthException("api HTTP 401 en $endpoint")
                        (resp.code == 429 || resp.code >= 500) && attempt < MAX_ATTEMPTS ->
                            Outcome.Wait(retryAfterMs(resp.header("Retry-After"), attempt)).also {
                                if (resp.code == 429) quietUntil = System.currentTimeMillis() + it.ms
                            }
                        else -> throw DropboxApiException(resp.code, errorSummary(resp.body?.string().orEmpty()), waitAsked(resp.header("Retry-After")))
                    }
                } } catch (e: IOException) {
                    if (!retryCuts || e is DropboxApiException || e is DropboxAuthException || ++cuts > MAX_CUTS) throw e
                    Outcome.Wait(retryAfterMs(null, cuts))
                }
                when (outcome) {
                    is Outcome.Ok -> return@withContext outcome.value
                    Outcome.Refresh -> { refreshed = true; synchronized(lock) { accessToken = null } }
                    is Outcome.Wait -> delay(outcome.ms)
                }
            }
            @Suppress("UNREACHABLE_CODE") error("inalcanzable")
        }

    /** Hasta cuándo pidió esperar Dropbox con su último 429. */
    @Volatile private var quietUntil = 0L

    /** Lo que falta de esa espera, como el error que sería, o null si no hay que esperar. */
    fun waiting(): DropboxApiException? = (quietUntil - System.currentTimeMillis()).takeIf { it > 0 }
        ?.let { DropboxApiException(429, "too_many_requests", it) }

    private sealed interface Outcome<out T> {
        class Ok<T>(val value: T) : Outcome<T>
        data object Refresh : Outcome<Nothing>
        class Wait(val ms: Long) : Outcome<Nothing>
    }

    companion object {
        private val JSON = "application/json".toMediaType()
        private val EMPTY = ByteArray(0).toRequestBody(null)
        private const val MAX_ATTEMPTS = 6
        private const val MAX_CUTS = 3   // 1, 2 y 4 s

        /** Dropbox-API-Arg va en una cabecera HTTP: todo lo que no es ASCII va como \uXXXX. */
        internal fun apiArg(json: JSONObject): String = buildString {
            json.toString().forEach { c -> if (c.code < 0x7F) append(c) else append("\\u%04x".format(c.code)) }
        }

        private fun java.io.InputStream.readNBytesCompat(n: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream(minOf(n, 1 shl 16))
            val buf = ByteArray(8192)
            var left = n
            while (left > 0) {
                val r = read(buf, 0, minOf(buf.size, left))
                if (r < 0) break
                out.write(buf, 0, r)
                left -= r
            }
            return out.toByteArray()
        }

        internal fun retryAfterMs(header: String?, attempt: Int): Long {
            val seconds = header?.trim()?.toLongOrNull()
            val base = seconds?.times(1000) ?: (1000L shl (attempt - 1).coerceAtMost(5))
            return base.coerceIn(500, 60_000)
        }

        private fun errorSummary(text: String): String =
            runCatching { JSONObject(text).optString("error_summary") }.getOrNull().orEmpty().ifBlank { text.take(120) }

        internal fun parsePage(o: JSONObject): DropboxPage {
            val arr = o.optJSONArray("entries")
            val entries = (0 until (arr?.length() ?: 0)).mapNotNull { i ->
                val e = arr!!.getJSONObject(i)
                when (e.optString(".tag")) {
                    "file" -> DropboxEntry(false, e.optString("id"), e.optString("path_lower"), e.optString("path_display"),
                        e.optString("rev"), e.optLong("size"))
                    "deleted" -> DropboxEntry(true, "", e.optString("path_lower"), e.optString("path_display"), "", 0)
                    else -> null
                }
            }
            return DropboxPage(entries, o.optString("cursor"), o.optBoolean("has_more"))
        }
    }
}
