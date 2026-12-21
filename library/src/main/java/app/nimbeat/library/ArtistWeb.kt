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
 * MusicBrainz pide como máximo una consulta por segundo: se respeta aquí. Si está saturado responde 503 (o 429): se
 * espera lo que pida (Retry-After) o cada vez más, se reintenta y se va más lento desde entonces (dev26). Si las
 * etiquetas traen el id de grabación de MusicBrainz, el artista sale exacto de esa grabación, sin buscar por nombre.
 */
open class ArtistWeb(
    private val http: OkHttpClient,
    private val userAgent: String,
    private val musicBrainz: String = "https://musicbrainz.org",
    private val fanart: String = "https://webservice.fanart.tv",
    private val wikidata: String = "https://www.wikidata.org",
    private val commons: String = "https://commons.wikimedia.org",
    private val mbInterval: Long = 1100,
    /** Primera espera tras un 503/429 sin Retry-After; se duplica en cada intento (2, 4, 8, 16, 30 s). */
    private val retryBaseMs: Long = 2000,
    private val retries: Int = 5,
) {
    /** El servidor está saturado (503, 429, 502, 504) incluso tras reintentar: conviene saltar este artista y seguir. */
    class Busy(val code: Int) : IOException("HTTP $code") { var retryAfterMs: Long? = null }
    /** Resultado de una búsqueda: el artista verificado (o null) y su foto, si se encontró. */
    data class Result(val mbid: String?, val image: ByteArray?)

    private val gate = Mutex()
    private var lastMb = 0L
    /** Espera entre consultas a MusicBrainz: crece si responde que está saturado. */
    private var interval = mbInterval

    /** Busca al artista [name] verificándolo con [titles] (canciones suyas en la biblioteca). Lanza IOException si falla la red. */
    open suspend fun find(name: String, titles: List<String>, fanartKey: String?, recordings: List<String> = emptyList()): Result {
        val wanted = titles.map(Names::key).filter { it.isNotEmpty() }.toSet()
        if (name.isBlank()) return Result(null, null)
        val exact = recordings.filter { it.isNotBlank() }.take(2).firstNotNullOfOrNull { artistOfRecording(it, name) }
        val mbid = exact ?: run {
            if (wanted.isEmpty()) return Result(null, null)
            searchArtists(name).firstOrNull { verified(it, titles, wanted) }
        } ?: return Result(null, null)
        val image = fanartKey?.takeIf { it.isNotBlank() }?.let { runCatching { fanartImage(mbid, it) }.getOrNull() }
            ?: wikidataImage(mbid)
        return Result(mbid, image)
    }

    // ------------------------------------------------------------------ MusicBrainz

    /** El artista llamado [name] entre los créditos de la grabación [recording] (id de las etiquetas): exacto. */
    private suspend fun artistOfRecording(recording: String, name: String): String? {
        val json = mbOrNull("/ws/2/recording/" + enc(recording) + "?fmt=json&inc=artist-credits") ?: return null
        val credits = json.optJSONArray("artist-credit") ?: return null
        val key = Names.key(name)
        return (0 until credits.length()).map { credits.getJSONObject(it) }.firstOrNull { c ->
            val a = c.optJSONObject("artist")
            key == Names.key(c.optString("name")) || key == Names.key(a?.optString("name").orEmpty()) ||
                key == Names.key(a?.optString("sort-name").orEmpty())
        }?.optJSONObject("artist")?.optString("id")?.takeIf { it.isNotBlank() }
    }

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

    private suspend fun mb(path: String): JSONObject = mbOrNull(path) ?: throw IOException(tr("Sin respuesta de MusicBrainz", "No answer from MusicBrainz"))

    /** Una consulta a MusicBrainz respetando su ritmo; null si no existe. Ante 503/429 espera y reintenta. */
    private suspend fun mbOrNull(path: String): JSONObject? = gate.withLock {
        retrying { attempt ->
            val wait = lastMb + interval - System.currentTimeMillis()
            if (wait > 0) delay(wait)
            try { getOrNull(musicBrainz + path)?.let { JSONObject(it.decodeToString()) } }
            catch (e: Busy) { if (attempt == 0) interval = minOf(interval * 2, 3000); throw e }
            finally { lastMb = System.currentTimeMillis() }
        }
    }

    /** Reintenta [block] mientras el servidor diga que está saturado, con esperas crecientes o las que pida. */
    private suspend fun <T> retrying(block: suspend (attempt: Int) -> T): T {
        var attempt = 0
        while (true) {
            try { return block(attempt) } catch (e: Busy) {
                if (attempt >= retries) throw e
                delay(e.retryAfterMs ?: minOf(retryBaseMs shl attempt, 30_000))
                attempt++
            }
        }
    }

    // ------------------------------------------------------------------ fotos

    private suspend fun fanartImage(mbid: String, key: String): ByteArray? {
        val body = retrying { getOrNull("$fanart/v3/music/$mbid?api_key=" + enc(key)) } ?: return null
        val thumbs = JSONObject(body.decodeToString()).optJSONArray("artistthumb") ?: return null
        val url = (0 until thumbs.length()).map { thumbs.getJSONObject(it) }.maxByOrNull { it.optInt("likes") }?.optString("url") ?: return null
        return retrying { getOrNull(url) }
    }

    private suspend fun wikidataImage(mbid: String): ByteArray? {
        val q = wikidataId(mbid) ?: return null
        val body = retrying { getOrNull("$wikidata/wiki/Special:EntityData/$q.json") } ?: return null
        val file = JSONObject(body.decodeToString()).optJSONObject("entities")?.optJSONObject(q)?.optJSONObject("claims")
            ?.optJSONArray("P18")?.optJSONObject(0)?.optJSONObject("mainsnak")?.optJSONObject("datavalue")?.optString("value")
            ?.takeIf { it.isNotBlank() } ?: return null
        return retrying { getOrNull("$commons/wiki/Special:FilePath/" + enc(file).replace("+", "%20") + "?width=600") }
    }

    // ------------------------------------------------------------------ HTTP

    /**
     * El cuerpo, o null si el servidor dice que no existe (404); [Busy] si está saturado; IOException si falla la red o
     * el servidor de otra forma.
     */
    private fun getOrNull(url: String): ByteArray? {
        val req = Request.Builder().url(url).header("User-Agent", userAgent).header("Accept", "application/json, image/*").build()
        http.newCall(req).execute().use { r ->
            if (r.code == 404 || r.code == 400) return null
            if (r.code in BUSY) throw Busy(r.code).apply {
                retryAfterMs = r.header("Retry-After")?.trim()?.toLongOrNull()?.coerceIn(1, 60)?.times(1000)
            }
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            return r.body?.bytes()
        }
    }

    private companion object { val BUSY = setOf(429, 502, 503, 504) }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Quita los caracteres especiales de la búsqueda de MusicBrainz (Lucene). */
    private fun lucene(s: String) = s.replace(Regex("""[+\-&|!(){}\[\]^"~*?:\\/]"""), " ").trim()
}
