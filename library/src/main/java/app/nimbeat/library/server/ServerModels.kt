package app.nimbeat.library.server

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

/** Una biblioteca (carpeta de música) del servidor: Subsonic musicFolder, vista de música de Jellyfin, sección de Plex. */
data class ServerFolder(val id: String, val name: String)

/** Una versión convertida por el servidor (D-146): el tipo que entregó y el cuerpo. */
class Converted(val contentType: String, val input: InputStream)

/** Nombre y versión, para mostrar al probar la conexión. */
data class ServerInfo(val name: String, val version: String, val product: String)

/** Usuario o clave incorrectos, o sesión caducada: hay que volver a conectar. */
class ServerAuthException(message: String) : IOException(message)

/** El servidor respondió con un error. */
class ServerException(message: String, val status: Int = 0) : IOException(message)

/** Lo que Nimbeat necesita de Navidrome/Subsonic, Jellyfin o Plex. */
interface ServerApi {
    suspend fun info(): ServerInfo
    /** Todas las canciones de la cuenta, informando cuántas lleva. Con [only], solo las de esas bibliotecas. */
    suspend fun tracks(onProgress: (Int) -> Unit, only: Set<String>? = null): List<ServerTrack>
    /** Las bibliotecas del servidor (para elegir cuáles entran). */
    suspend fun folders(): List<ServerFolder> = emptyList()
    /** Convierte en el servidor al vuelo (D-146). False: solo entrega el original. */
    val converts: Boolean get() = false
    /** La canción convertida a unos [kbps] (Opus si se puede, si no MP3); [consume] lee el cuerpo entero. */
    suspend fun fetchConverted(trackId: String, kbps: Int, consume: (Converted) -> Unit): Unit = throw ServerException("Este servidor no convierte")
    /** Sincroniza me gusta (D-146). */
    val stars: Boolean get() = false
    /** Ids de las canciones con me gusta (estrella o favorito) en el servidor. */
    suspend fun starred(): Set<String> = emptySet()
    suspend fun setStarred(trackId: String, on: Boolean) {}
    /** Avisa que la canción se escuchó (cuenta reproducciones en el servidor). */
    suspend fun scrobble(trackId: String) {}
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
    if (r.code == 401 || r.code == 403) throw ServerAuthException("$what: usuario o clave no válidos (HTTP ${r.code})")
    if (!r.isSuccessful) throw ServerException("$what: el servidor respondió HTTP ${r.code}", r.code)
    val text = r.body?.string().orEmpty()
    try { JSONObject(text) } catch (e: Exception) { throw ServerException("$what: respuesta que no se entiende (¿es la dirección correcta?)") }
}

/** Lee el cuerpo de una descarga con Range: 206 desde [offset], o 200 completo (y se salta lo que sobra). */
internal fun Response.consumeFrom(offset: Long, consume: (InputStream) -> Unit) = use { r ->
    if (r.code == 401 || r.code == 403) throw ServerAuthException("El servidor no deja leer el archivo (HTTP ${r.code})")
    if (r.code == 416) return@use
    if (!r.isSuccessful) throw ServerException("El servidor respondió HTTP ${r.code} al pedir el archivo", r.code)
    val type = r.header("Content-Type").orEmpty()
    if (type.contains("json") || type.contains("xml") || type.startsWith("text/")) {
        throw ServerException("El servidor no entregó el archivo: " + r.body?.string().orEmpty().take(200))
    }
    val input = r.body?.byteStream() ?: throw IOException("sin contenido")
    if (offset > 0 && r.code == 200) {
        var skip = offset
        while (skip > 0) {
            val n = input.skip(skip)
            if (n <= 0) { if (input.read() < 0) return@use; skip-- } else skip -= n
        }
    }
    consume(input)
}

/** Lee una versión convertida (D-146): tiene que ser audio; si el servidor devolvió un error en texto, falla. */
internal fun Response.consumeConverted(consume: (Converted) -> Unit) = use { r ->
    if (r.code == 401 || r.code == 403) throw ServerAuthException("El servidor no deja leer la canción (HTTP ${r.code})")
    if (!r.isSuccessful) throw ServerException("El servidor respondió HTTP ${r.code} al convertir", r.code)
    val type = r.header("Content-Type").orEmpty().substringBefore(';').trim().lowercase()
    if (type.contains("json") || type.contains("xml") || type.startsWith("text/")) {
        throw ServerException("El servidor no convirtió la canción: " + r.body?.string().orEmpty().take(200))
    }
    consume(Converted(type, r.body?.byteStream() ?: throw IOException("sin contenido")))
}

internal fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key, "")
internal fun JSONObject.arr(key: String): JSONArray = optJSONArray(key) ?: JSONArray()
internal inline fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
