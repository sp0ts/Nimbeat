package app.nimbeat.library

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder

/**
 * Imagen de un artista en internet (D-129), solo si el usuario lo activa.
 *
 * 1. MusicBrainz identifica al artista por su nombre y lo **verifica**: solo se acepta si tiene una grabación, publicada
 *    en algún álbum, con el mismo título que una canción de la biblioteca (sin tildes ni mayúsculas). Así no se confunde
 *    con otro artista del mismo nombre.
 * 2. La foto sale de fanart.tv (con la clave personal del usuario, si la puso) o de Wikidata/Wikimedia Commons.
 *
 * MusicBrainz pide como máximo una consulta por segundo: se respeta aquí.
 */
open class ArtistWeb(
    private val http: OkHttpClient,
    private val userAgent: String,
    private val musicBrainz: String = "https://musicbrainz.org",
    private val fanart: String = "https://webservice.fanart.tv",
    private val wikidata: String = "https://www.wikidata.org",
    private val commons: String = "https://commons.wikimedia.org",
    private val mbInterval: Long = 1100,
) {
    /** Resultado de una búsqueda: el artista verificado (o null) y su foto, si se encontró. */
    data class Result(val mbid: String?, val image: ByteArray?)

    private val gate = Mutex()
    private var lastMb = 0L

    /** Busca al artista [name] verificándolo con [titles] (canciones suyas en la biblioteca). Lanza IOException si falla la red. */
    open suspend fun find(name: String, titles: List<String>, fanartKey: String?): Result {
        val wanted = titles.map(Names::key).filter { it.isNotEmpty() }.toSet()
        if (name.isBlank() || wanted.isEmpty()) return Result(null, null)
        val candidates = searchArtists(name)
        val mbid = candidates.firstOrNull { verified(it, titles, wanted) } ?: return Result(null, null)
        val image = fanartKey?.takeIf { it.isNotBlank() }?.let { runCatching { fanartImage(mbid, it) }.getOrNull() }
            ?: wikidataImage(mbid)
        return Result(mbid, image)
    }

    // ------------------------------------------------------------------ MusicBrainz

    private suspend fun searchArtists(name: String): List<String> {
        val json = mb("/ws/2/artist?fmt=json&limit=5&query=" + enc("artist:\"${lucene(name)}\""))
        val list = json.optJSONArray("artists") ?: return emptyList()
        val key = Names.key(name)
        return (0 until list.length()).map { list.getJSONObject(it) }.filter { a ->
            val score = a.optInt("score")
            score >= 100 || (score >= 80 && (Names.key(a.optString("name")) == key || Names.key(a.optString("sort-name")) == key))
        }.map { it.getString("id") }.take(3)
    }

    /** Una grabación del artista, publicada en algún álbum, con el título de una canción de la biblioteca. */
    private suspend fun verified(mbid: String, titles: List<String>, wanted: Set<String>): Boolean {
        val terms = titles.map(::lucene).filter { it.isNotBlank() }.distinct().take(8).joinToString(" OR ") { "recording:\"$it\"" }
        val json = mb("/ws/2/recording?fmt=json&limit=50&query=" + enc("arid:$mbid AND ($terms)"))
        val list = json.optJSONArray("recordings") ?: return false
        return (0 until list.length()).map { list.getJSONObject(it) }.any { r ->
            Names.key(r.optString("title")) in wanted && (r.optJSONArray("releases")?.length() ?: 0) > 0
        }
    }

    private suspend fun wikidataId(mbid: String): String? {
        val rels = mb("/ws/2/artist/$mbid?fmt=json&inc=url-rels").optJSONArray("relations") ?: return null
        return (0 until rels.length()).map { rels.getJSONObject(it) }.firstOrNull { it.optString("type") == "wikidata" }
            ?.optJSONObject("url")?.optString("resource")?.substringAfterLast('/')?.takeIf { it.startsWith("Q") }
    }

    private suspend fun mb(path: String): JSONObject = gate.withLock {
        val wait = lastMb + mbInterval - System.currentTimeMillis()
        if (wait > 0) delay(wait)
        try { JSONObject(get(musicBrainz + path).decodeToString()) } finally { lastMb = System.currentTimeMillis() }
    }

    // ------------------------------------------------------------------ fotos

    private fun fanartImage(mbid: String, key: String): ByteArray? {
        val body = getOrNull("$fanart/v3/music/$mbid?api_key=" + enc(key)) ?: return null
        val thumbs = JSONObject(body.decodeToString()).optJSONArray("artistthumb") ?: return null
        val url = (0 until thumbs.length()).map { thumbs.getJSONObject(it) }.maxByOrNull { it.optInt("likes") }?.optString("url") ?: return null
        return getOrNull(url)
    }

    private suspend fun wikidataImage(mbid: String): ByteArray? {
        val q = wikidataId(mbid) ?: return null
        val body = getOrNull("$wikidata/wiki/Special:EntityData/$q.json") ?: return null
        val file = JSONObject(body.decodeToString()).optJSONObject("entities")?.optJSONObject(q)?.optJSONObject("claims")
            ?.optJSONArray("P18")?.optJSONObject(0)?.optJSONObject("mainsnak")?.optJSONObject("datavalue")?.optString("value")
            ?.takeIf { it.isNotBlank() } ?: return null
        return getOrNull("$commons/wiki/Special:FilePath/" + enc(file).replace("+", "%20") + "?width=600")
    }

    // ------------------------------------------------------------------ HTTP

    private fun get(url: String): ByteArray = getOrNull(url) ?: throw IOException("Sin respuesta de $url")

    /** El cuerpo, o null si el servidor dice que no existe (404); lanza IOException si falla la red o el servidor. */
    private fun getOrNull(url: String): ByteArray? {
        val req = Request.Builder().url(url).header("User-Agent", userAgent).header("Accept", "application/json, image/*").build()
        http.newCall(req).execute().use { r ->
            if (r.code == 404 || r.code == 400) return null
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            return r.body?.bytes()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Quita los caracteres especiales de la búsqueda de MusicBrainz (Lucene). */
    private fun lucene(s: String) = s.replace(Regex("""[+\-&|!(){}\[\]^"~*?:\\/]"""), " ").trim()
}
