package app.nimbeat.player

import app.nimbeat.library.dropbox.DropboxApiException
import app.nimbeat.library.dropbox.DropboxAuthException
import app.nimbeat.library.net.NetAuthException
import app.nimbeat.library.server.ServerAuthException
import app.nimbeat.library.server.ServerException
import app.nimbeat.library.tidal.TidalException
import org.json.JSONObject
import java.io.FileNotFoundException

/**
 * Por qué no se abrió una canción (D-342), y si vale la pena insistir. [why] es para Diagnóstico: sin direcciones con claves ni
 * cuentas. [waitMs]: lo que el servidor pidió esperar.
 */
internal data class OpenTrouble(val kind: Kind, val why: String, val waitMs: Long? = null) {
    enum class Kind {
        /** Es de esta canción: dañada, borrada o sin permiso. */
        SONG,
        /** No se llegó a ella: sin red, o el servidor no respondió. */
        NETWORK,
        /** El servidor pide esperar (HTTP 429). */
        BUSY,
    }

    companion object {
        val MISSING = OpenTrouble(Kind.SONG, "ya no está en su fuente")

        /** Lo que respondió el motor. Solo un archivo de la nube puede fallar por la red. */
        fun of(answer: JSONObject, remote: Boolean) =
            OpenTrouble(if (remote && answer.optString("reason") == "read") Kind.NETWORK else Kind.SONG, clean(answer.optString("error")))

        fun of(e: Throwable, remote: Boolean): OpenTrouble {
            val chain = generateSequence(e) { it.cause }.take(6).toList()
            val why = clean(chain.joinToString(" · ") { x -> x.javaClass.simpleName + (x.message?.let { ": $it" } ?: "") })
            if (!remote) return OpenTrouble(Kind.SONG, why)
            val (code, wait) = chain.firstNotNullOfOrNull(::http) ?: (0 to null)
            val kind = when {
                code == 429 -> Kind.BUSY
                code in listOf(401, 403, 404, 409, 410) -> Kind.SONG
                code != 0 -> Kind.NETWORK
                chain.any { it is DropboxAuthException || it is ServerAuthException || it is NetAuthException ||
                    it is FileNotFoundException || it is TidalException && it.expired } -> Kind.SONG
                else -> Kind.NETWORK
            }
            return OpenTrouble(kind, why, wait)
        }

        /** El código HTTP y lo que pidió esperar. Las carpetas de red lo dicen solo en el texto. */
        private fun http(e: Throwable): Pair<Int, Long?>? = when (e) {
            is DropboxApiException -> e.status to e.retryAfterMs
            is ServerException -> e.status to e.retryAfterMs
            is TidalException -> e.code to null
            else -> e.message?.let { HTTP.find(it) }?.let { it.groupValues[1].toInt() to null }
        }?.takeIf { it.first != 0 }

        private val HTTP = Regex("\\bHTTP (\\d{3})\\b")
        private val URL = Regex("\\b([a-z][a-z0-9+.-]*)://(?:[^\\s/@]*@)?([^\\s/?#\"'<>]+)[^\\s\"'<>]*", RegexOption.IGNORE_CASE)
        private val MAIL = Regex("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+")
        private val BEARER = Regex("(?i)\\b(bearer|basic)\\s+\\S+")
        private val SECRET = Regex("(?i)\\b([\\w-]*(?:token|password|passwd|clave|secret|apikey|api_key|signature|session\\w*|auth\\w*|x-plex-\\w+))\\b\\s*[=:]\\s*[^\\s&,;]+")

        /** Sin lo que identifica a la persona o abre su cuenta: de una dirección queda el servidor, sin usuario, ruta ni parámetros. */
        fun clean(text: String): String = text
            .replace(URL) { "${it.groupValues[1]}://${it.groupValues[2]}/…" }
            .replace(MAIL, "<cuenta>")
            .replace(BEARER, "<oculto>")
            .replace(SECRET) { "${it.groupValues[1]} <oculto>" }
            .take(300)
    }
}
