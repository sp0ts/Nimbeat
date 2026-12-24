package app.nimbeat.library.tidal

import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64
import kotlin.math.roundToInt

/** Datos de Tidal tal como llegan de la API, ya reducidos a lo que usa Nimbeat. */

data class TArtist(val id: Long, val name: String, val picture: String?) {
    val imageUrl: String? get() = picture?.let { image(it, 750) }

    companion object {
        fun from(o: JSONObject?): TArtist? {
            o ?: return null
            val id = o.optLong("id", 0).takeIf { it > 0 } ?: return null
            return TArtist(id, o.optString("name"), o.str("picture"))
        }
    }
}

data class TAlbum(
    val id: Long, val title: String, val artists: List<String>, val cover: String?, val year: Int?,
    val tracks: Int, val durationSec: Int, val quality: String, val tags: List<String>, val explicit: Boolean,
    /** Fecha de publicación (AAAA-MM-DD) o vacío. */
    val released: String = "", val type: String = "ALBUM",
) {
    val artist: String get() = artists.joinToString("; ")
    val coverUrl: String? get() = cover?.let { image(it, 640) }
    /** Hi-Res según lo que anuncia Tidal para el álbum. */
    val hiRes: Boolean get() = "HIRES_LOSSLESS" in tags || quality == "HI_RES_LOSSLESS" || quality == "HI_RES"

    companion object {
        fun from(o: JSONObject?): TAlbum? {
            o ?: return null
            val id = o.optLong("id", 0).takeIf { it > 0 } ?: return null
            return TAlbum(
                id = id, title = o.optString("title"), artists = artistNames(o), cover = o.str("cover"),
                year = (o.str("releaseDate") ?: o.str("streamStartDate"))?.take(4)?.toIntOrNull(),
                tracks = o.optInt("numberOfTracks"), durationSec = o.optInt("duration"),
                quality = o.optString("audioQuality", "LOSSLESS"), tags = mediaTags(o), explicit = o.optBoolean("explicit"),
                released = o.str("releaseDate") ?: o.str("streamStartDate")?.take(10).orEmpty(), type = o.optString("type", "ALBUM"),
            )
        }
    }
}

data class TTrack(
    val id: Long, val title: String, val artists: List<String>, val albumId: Long, val album: String, val albumArtist: String,
    val cover: String?, val number: Int, val disc: Int, val durationSec: Int, val isrc: String?, val quality: String,
    val tags: List<String>, val year: Int?, val streamable: Boolean,
) {
    val artist: String get() = artists.joinToString("; ")
    val coverUrl: String? get() = cover?.let { image(it, 640) }
    val hiRes: Boolean get() = "HIRES_LOSSLESS" in tags || quality == "HI_RES_LOSSLESS" || quality == "HI_RES"
    val lossy: Boolean get() = quality == "HIGH" || quality == "LOW"

    /** Los mismos campos que la API, para guardarla y volver a leerla con [from]. */
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("title", title).put("trackNumber", number).put("volumeNumber", disc).put("duration", durationSec)
        .put("isrc", isrc ?: JSONObject.NULL).put("audioQuality", quality).put("streamStartDate", year?.toString() ?: JSONObject.NULL)
        .put("allowStreaming", streamable).put("streamReady", streamable)
        .put("artists", org.json.JSONArray().apply { artists.forEach { put(JSONObject().put("name", it)) } })
        .put("album", JSONObject().put("id", albumId).put("title", album).put("cover", cover ?: JSONObject.NULL)
            .put("artist", JSONObject().put("name", albumArtist)))
        .put("mediaMetadata", JSONObject().put("tags", org.json.JSONArray(tags)))

    companion object {
        fun from(o: JSONObject?): TTrack? {
            o ?: return null
            val id = o.optLong("id", 0).takeIf { it > 0 } ?: return null
            val album = o.optJSONObject("album")
            val artists = artistNames(o)
            // "title" no trae la versión (Remastered, Live…): se agrega como hacen las apps de Tidal.
            val version = o.str("version")
            val title = o.optString("title").let { if (version != null && !it.contains(version, true)) "$it ($version)" else it }
            return TTrack(
                id = id, title = title, artists = artists,
                albumId = album?.optLong("id") ?: 0, album = album?.optString("title").orEmpty(),
                albumArtist = album?.let(::artistNames)?.takeIf { it.isNotEmpty() }?.joinToString("; ")
                    ?: o.optJSONObject("artist")?.optString("name") ?: artists.firstOrNull().orEmpty(),
                cover = album?.str("cover"), number = o.optInt("trackNumber"), disc = o.optInt("volumeNumber", 1),
                durationSec = o.optInt("duration"), isrc = o.str("isrc"), quality = o.optString("audioQuality", "LOSSLESS"),
                tags = mediaTags(o), year = o.str("streamStartDate")?.take(4)?.toIntOrNull(),
                streamable = o.optBoolean("streamReady", true) && o.optBoolean("allowStreaming", true),
            )
        }
    }
}

data class TPlaylist(
    val uuid: String, val title: String, val description: String, val tracks: Int, val durationSec: Int,
    val image: String?, val lastUpdated: String, val creatorId: Long,
) {
    val imageUrl: String? get() = image?.let { image(it, 480) }

    companion object {
        fun from(o: JSONObject?): TPlaylist? {
            o ?: return null
            val uuid = o.str("uuid") ?: return null
            return TPlaylist(
                uuid = uuid, title = o.optString("title"), description = o.optString("description"),
                tracks = o.optInt("numberOfTracks"), durationSec = o.optInt("duration"),
                image = o.str("squareImage") ?: o.str("image"), lastUpdated = o.optString("lastUpdated"),
                creatorId = o.optJSONObject("creator")?.optLong("id") ?: 0,
            )
        }
    }
}

/** Un mix personal ("Mi mix 1", "Mix de descubrimiento"…). */
data class TMix(val id: String, val title: String, val subTitle: String, val imageUrl: String?) {
    companion object {
        fun from(o: JSONObject): TMix? {
            val id = o.str("id") ?: return null
            // Un mix tiene mixType o mixNumber; los ids de mix son cadenas hexadecimales, no números.
            if (!o.has("mixType") && !o.has("mixNumber")) return null
            if (id.toLongOrNull() != null) return null
            val images = o.optJSONObject("images")
            val url = images?.let { im ->
                listOf("MEDIUM", "LARGE", "SMALL").firstNotNullOfOrNull { im.optJSONObject(it)?.str("url") }
            }
            return TMix(id, o.optString("title"), o.optString("subTitle"), url)
        }
    }
}

class TSearch(val artists: List<TArtist>, val albums: List<TAlbum>, val tracks: List<TTrack>)

/** Una variante entregada por Tidal. Cero indica que el dato técnico no se pudo confirmar. */
data class TidalAudioFormat(
    val quality: String, val codec: String, val sampleRate: Int, val bitDepth: Int, val averageKbps: Int,
    val estimatedAverage: Boolean = false,
) {
    internal fun toJson() = JSONArray(listOf(quality, codec, sampleRate, bitDepth, averageKbps, estimatedAverage))

    companion object {
        internal fun fromJson(json: JSONArray) = TidalAudioFormat(
            json.getString(0), json.getString(1), json.getInt(2), json.getInt(3), json.getInt(4), json.optBoolean(5),
        )

        /** Promedio de los bytes de la variante entregada, incluido el contenedor. */
        internal fun averageKbps(bytes: Long, seconds: Double): Int =
            if (bytes > 0 && seconds > 0 && seconds.isFinite()) (bytes * 0.008 / seconds).roundToInt() else 0
    }
}

data class TidalStreamQuality(val requested: String, val actual: TidalAudioFormat?)

/** El bloque STREAMINFO del FLAC directo cabe en la lectura de tamaño que ya hace el reproductor. */
internal fun flacStreamInfo(head: ByteArray): Triple<Int, Int, Long>? {
    if (head.size < 42 || String(head, 0, 4, Charsets.US_ASCII) != "fLaC" ||
        head[4].toInt() and 0x7f != 0 || head[5] != 0.toByte() || head[6] != 0.toByte() || head[7] != 34.toByte()) return null
    val info = java.nio.ByteBuffer.wrap(head, 18, 8).long
    val rate = (info ushr 44).toInt()
    val bits = ((info ushr 36).toInt() and 31) + 1
    return Triple(rate, bits, info and 0xFFFFFFFFFL)
}

/** Lo que Tidal entrega para escuchar una pista. */
sealed class TStream {
    abstract val bitDepth: Int
    abstract val sampleRate: Int
    abstract val quality: String

    /** Un archivo directo (FLAC o AAC). */
    data class Direct(val url: String, val codec: String, override val bitDepth: Int, override val sampleRate: Int, override val quality: String) : TStream()
    /** Segmentos DASH (Hi-Res): se unen en un MP4 fragmentado. */
    data class Dash(val mpd: String, val codec: String, override val bitDepth: Int, override val sampleRate: Int, override val quality: String) : TStream()
    /** Cifrado: Nimbeat no puede reproducirlo. */
    data class Encrypted(override val bitDepth: Int, override val sampleRate: Int, override val quality: String) : TStream()

    val lossless: Boolean get() = when (this) {
        is Direct -> codec.contains("flac", true) || codec.contains("alac", true)
        is Dash -> codec.contains("flac", true) || codec.contains("alac", true)
        is Encrypted -> false
    }

    internal val audioCodec: String get() {
        val codec = when (this) {
            is Direct -> codec
            is Dash -> codec
            is Encrypted -> ""
        }.lowercase(java.util.Locale.ROOT)
        return when {
            codec == "flac" -> "FLAC"
            codec == "alac" -> "ALAC"
            codec == "aac" || codec.startsWith("mp4a.40.") -> "AAC"
            else -> ""
        }
    }

    fun describe(): String = when (this) {
        is Direct -> "$quality directo $codec ${bitDepth}/${sampleRate}"
        is Dash -> "$quality DASH $codec ${bitDepth}/${sampleRate}"
        is Encrypted -> "$quality cifrado"
    }

    companion object {
        fun from(o: JSONObject): TStream {
            val quality = o.optString("audioQuality")
            val bits = o.optInt("bitDepth").takeIf { it > 0 } ?: 0
            val rate = o.optInt("sampleRate").takeIf { it > 0 } ?: 0
            val mime = o.optString("manifestMimeType")
            val manifest = String(Base64.getDecoder().decode(o.optString("manifest")))
            return when {
                mime.contains("dash", true) ->
                    if (manifest.contains("ContentProtection")) Encrypted(bits, rate, quality)
                    else Dash(manifest, Regex("codecs=\"([^\"]+)\"").find(manifest)?.groupValues?.get(1).orEmpty(), bits, rate, quality)
                else -> {
                    val m = JSONObject(manifest)
                    val enc = m.optString("encryptionType", "NONE")
                    val url = m.optJSONArray("urls")?.optString(0).orEmpty()
                    if (enc != "NONE" || url.isEmpty()) Encrypted(bits, rate, quality)
                    else Direct(url, m.optString("codecs"), bits, rate, quality)
                }
            }
        }
    }
}

internal fun image(uuid: String, size: Int) = "https://resources.tidal.com/images/${uuid.replace('-', '/')}/${size}x$size.jpg"

private fun JSONObject.str(key: String): String? = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

private fun artistNames(o: JSONObject): List<String> {
    val list = o.optJSONArray("artists").objects().map { it.optString("name") }.filter { it.isNotBlank() }
    return list.ifEmpty { listOfNotNull(o.optJSONObject("artist")?.optString("name")?.takeIf { it.isNotBlank() }) }
}

private fun mediaTags(o: JSONObject): List<String> {
    val tags = o.optJSONObject("mediaMetadata")?.optJSONArray("tags") ?: return emptyList()
    return (0 until tags.length()).map { tags.optString(it) }
}
