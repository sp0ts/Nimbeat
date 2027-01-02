package app.nimbeat.library.server

import app.nimbeat.library.tr

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream

/** Una canción tal como la describe el servidor (D-135): ya trae sus datos, no hay que leer etiquetas. */
data class ServerTrack(
    val id: String,
    val title: String,
    /** Artistas de la canción separados por "; ". */
    val artist: String,
    val album: String,
    val albumId: String,
    val albumArtist: String,
    val number: Int = 0,
    val disc: Int = 0,
    val year: Int = 0,
    val genre: String = "",
    val durationMs: Long = 0,
    val size: Long = 0,
    /** Extensión del archivo original (flac, mp3…). */
    val ext: String = "",
    /** Códec si el servidor lo dice (alac, aac…), para distinguir los .m4a. */
    val codec: String = "",
    val sampleRate: Int = 0,
    val bitDepth: Int = 0,
    val channels: Int = 0,
    val bitrateKbps: Int = 0,
    val isrc: String = "",
    val mbRecording: String = "",
    /** Cómo pedir la portada del álbum (depende del servidor); vacío si no tiene. */
    val coverRef: String = "",
    /** Ruta del archivo en el servidor, si la dice (para mostrar). */
    val path: String = "",
) {
    /** Como el escaneo de archivos: FLAC, MP3, ALAC, AAC… */
    val format: String get() {
        val e = ext.lowercase()
        return when {
            e == "m4a" || e == "mp4" || e == "m4b" -> if (codec.equals("alac", true) || bitDepth > 0) "ALAC" else "AAC"
            e == "oga" -> "OGG"
            e == "aif" || e == "aifc" -> "AIFF"
            e.isEmpty() -> codec.uppercase()
            else -> e.uppercase()
        }
    }
}

/** Una playlist del servidor; [version] cambia cuando cambia su contenido (si el servidor lo dice). */
data class ServerPlaylist(val id: String, val name: String, val description: String = "", val version: String = "", val coverRef: String = "", val count: Int = 0)

/** Nombre y versión, para mostrar al probar la conexión. */
data class ServerInfo(val name: String, val version: String, val product: String)

/** Usuario o clave incorrectos, o sesión caducada: hay que volver a conectar. */
class ServerAuthException(message: String) : IOException(message)

/** El servidor respondió con un error. */
class ServerException(message: String, val status: Int = 0, val retryAfterMs: Long? = null) : IOException(message)

/** Los milisegundos que pide esperar una cabecera Retry-After en segundos, o null si no los dice. */
internal fun waitAsked(header: String?): Long? = header?.trim()?.toLongOrNull()?.coerceIn(1, 3600)?.times(1000)

/** Lo que Nimbeat necesita de Navidrome/Subsonic, Jellyfin o Plex. */
interface ServerApi {
    suspend fun info(): ServerInfo
    /** Todas las canciones de la cuenta, informando cuántas lleva. */
    suspend fun tracks(onProgress: (Int) -> Unit): List<ServerTrack>
    suspend fun playlists(): List<ServerPlaylist>
    suspend fun playlistTracks(id: String): List<ServerTrack>
    /** La portada (bytes de imagen) o null. */
    suspend fun cover(ref: String): ByteArray?
    /** El archivo original (D-43, sin convertir) desde [offset]. */
    suspend fun fetchFrom(trackId: String, offset: Long, consume: (InputStream) -> Unit)
    /** Tamaño del original cuando el listado no lo dijo. */
    suspend fun size(trackId: String): Long
    /** Enlace directo para un equipo de la red (Chromecast); lleva la credencial en la dirección. */
    suspend fun directUrl(trackId: String): String?
    /** Completa frecuencia y bits si el listado no los trae (Plex). */
    suspend fun completeFormats(tracks: List<ServerTrack>): List<ServerTrack> = tracks
}

// ------------------------------------------------------------------ utilidades HTTP comunes

internal fun OkHttpClient.call(req: Request): Response = newCall(req).execute()

internal fun Response.jsonOrThrow(what: String): JSONObject = use { r ->
    if (r.code == 401 || r.code == 403) throw ServerAuthException(tr("$what: usuario o clave no válidos (HTTP ${r.code})", "$what: invalid user or password (HTTP ${r.code})"))
    if (!r.isSuccessful) throw ServerException(tr("$what: el servidor respondió HTTP ${r.code}", "$what: the server answered HTTP ${r.code}"), r.code, waitAsked(r.header("Retry-After")))
    val text = r.body?.string().orEmpty()
    try { JSONObject(text) } catch (e: Exception) { throw ServerException(tr("$what: respuesta que no se entiende (¿es la dirección correcta?)", "$what: unreadable answer (is the address right?)")) }
}

/** Lee el cuerpo de una descarga con Range: 206 desde [offset], o 200 completo (y se salta lo que sobra). */
internal fun Response.consumeFrom(offset: Long, consume: (InputStream) -> Unit) = use { r ->
    if (r.code == 401 || r.code == 403) throw ServerAuthException(tr("El servidor no deja leer el archivo (HTTP ${r.code})", "The server won't let us read the file (HTTP ${r.code})"))
    if (r.code == 416) return@use
    if (!r.isSuccessful) throw ServerException(tr("El servidor respondió HTTP ${r.code} al pedir el archivo", "The server answered HTTP ${r.code} when asked for the file"), r.code, waitAsked(r.header("Retry-After")))
    val type = r.header("Content-Type").orEmpty()
    if (type.contains("json") || type.contains("xml") || type.startsWith("text/")) {
        throw ServerException(tr("El servidor no entregó el archivo: ", "The server didn't send the file: ") + r.body?.string().orEmpty().take(200))
    }
    val input = r.body?.byteStream() ?: throw IOException(tr("sin contenido", "empty answer"))
    if (offset > 0 && r.code == 200) {
        var skip = offset
        while (skip > 0) {
            val n = input.skip(skip)
            if (n <= 0) { if (input.read() < 0) return@use; skip-- } else skip -= n
        }
    }
    consume(input)
}

internal fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key, "")
internal fun JSONObject.arr(key: String): JSONArray = optJSONArray(key) ?: JSONArray()
internal inline fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
