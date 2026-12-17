package app.nimbeat.library.lyrics

import app.nimbeat.library.tr

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/** Una letra de LRCLIB: sus datos para elegirla y el texto, sincronizado si lo tiene. */
data class LyricsCandidate(
    val id: Long, val artist: String, val title: String, val album: String, val durationSec: Double,
    val synced: String?, val plain: String?, val instrumental: Boolean,
) {
    val hasSync: Boolean get() = !synced.isNullOrBlank()
    val best: String? get() = synced?.takeIf { it.isNotBlank() } ?: plain?.takeIf { it.isNotBlank() }
}

class LyricsOffline(message: String) : IOException(message)

/**
 * [LRCLIB](https://lrclib.net) (D-133): base de letras abierta, gratuita y sin clave, con letras sincronizadas.
 * Solo se le envían artista, título, álbum y duración de la canción que suena (y lo que el usuario busque).
 */
class LrcLib(private val http: OkHttpClient, private val userAgent: String, private val base: String = "https://lrclib.net/api/") {

    /** La letra exacta por firma (artista, título, álbum y duración ±2 s), o null si LRCLIB no la tiene. */
    suspend fun get(artist: String, title: String, album: String, durationSec: Long): LyricsCandidate? {
        val url = (base + "get").toHttpUrl().newBuilder()
            .addQueryParameter("artist_name", artist).addQueryParameter("track_name", title)
            .apply { if (album.isNotBlank()) addQueryParameter("album_name", album) }
            .apply { if (durationSec > 0) addQueryParameter("duration", durationSec.toString()) }
            .build().toString()
        val body = call(url) ?: return null
        return candidate(JSONObject(body))
    }

    /** Búsqueda libre ("artista título") o por campos; hasta 20 resultados. */
    suspend fun search(query: String = "", artist: String = "", title: String = ""): List<LyricsCandidate> {
        val url = (base + "search").toHttpUrl().newBuilder().apply {
            if (query.isNotBlank()) addQueryParameter("q", query)
            if (title.isNotBlank()) addQueryParameter("track_name", title)
            if (artist.isNotBlank()) addQueryParameter("artist_name", artist)
        }.build().toString()
        val body = call(url) ?: return emptyList()
        val arr = JSONArray(body)
        return (0 until arr.length()).map { candidate(arr.getJSONObject(it)) }
    }

    /**
     * Lo mejor para una canción: primero la firma exacta; si no está o no trae tiempos, una búsqueda por artista y
     * título quedándose con la de duración más parecida (hasta 5 s), con tiempos si hay.
     */
    suspend fun find(artist: String, title: String, album: String, durationSec: Long): LyricsCandidate? {
        val exact = runCatching { get(artist, title, album, durationSec) }.getOrElse { if (it is LyricsOffline) throw it else null }
        if (exact?.hasSync == true || exact?.instrumental == true) return exact
        val near = search(artist = artist, title = title)
            .filter { durationSec <= 0 || kotlin.math.abs(it.durationSec - durationSec) <= 5 }
            .filter { it.best != null }
            .sortedWith(compareByDescending<LyricsCandidate> { it.hasSync }.thenBy { kotlin.math.abs(it.durationSec - durationSec) })
            .firstOrNull()
        return when {
            near == null -> exact
            exact == null || near.hasSync -> near
            else -> exact
        }
    }

    private suspend fun call(url: String): String? = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).header("User-Agent", userAgent).header("Accept", "application/json").build()
        try {
            http.newCall(req).execute().use { r ->
                when {
                    r.code == 404 -> null
                    r.isSuccessful -> r.body?.string()
                    else -> throw IOException(tr("LRCLIB respondió HTTP ${r.code}", "LRCLIB answered HTTP ${r.code}"))
                }
            }
        } catch (e: IOException) {
            if (e.message?.startsWith("LRCLIB") == true) throw e
            throw LyricsOffline(tr("Sin conexión con LRCLIB", "No connection to LRCLIB"))
        }
    }

    private fun candidate(o: JSONObject) = LyricsCandidate(
        id = o.optLong("id"), artist = o.optString("artistName"), title = o.optString("trackName"), album = o.optString("albumName"),
        durationSec = o.optDouble("duration", 0.0), synced = o.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" },
        plain = o.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }, instrumental = o.optBoolean("instrumental"),
    )
}
