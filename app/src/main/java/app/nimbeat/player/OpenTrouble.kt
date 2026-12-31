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
        private const val AUDIO = "(?:flac|mp3|m4a|m4b|mp4|aac|ogg|oga|opus|wav|aiff?|ape|wv|tak|dsf|dff|alac|mka|wma|cue|m3u8?|lrc|jpe?g|png|part|tmp)\\b"
        /** Un nombre de carpeta puede llevar espacios: el espacio es de la ruta si poco después hay otra barra o un archivo. */
        private const val GAP = " (?!HTTP|\\(|https?:)(?=[^:\"'\\n·/\\\\]{0,60}(?:[/\\\\]|\\.$AUDIO))"
        private val FILE = Regex("(?i)\\bfile:/+")
        private val URL = Regex("(?i)\\b([a-z][a-z0-9+.-]*)://((?:[^\\s\"'<>]|$GAP)+)")
        private val HOST = Regex("[\\w.-]+(?::\\d+)?|\\[[0-9a-fA-F:.%]+\\](?::\\d+)?")
        private val SHARE = Regex("(?i)\\\\\\\\([^\\\\\\s\"']+)\\\\(?:[^\\s\"'<>:]|$GAP)*")
        private val PATH = Regex("(?i)(?<![\\w/…])/(?=[^/\\s…])(?:[^\\s\"'<>:]|$GAP)*")
        private val SONG_PATH = Regex("(?i)(?:[^\\s\"'<>:/…]+/)(?:[^\\s\"'<>:]|$GAP)*\\.$AUDIO")
        private val ENDING = Regex("(?i)\\.$AUDIO$")
        private val QUERY = Regex("[?&]?\\b[\\w.-]+=[^\\s&\"'<>]*(?:&[^\\s&\"'<>]*)+|[?&][\\w.-]+=[^\\s&\"'<>]*|\\b[utsp]=[^\\s&,;]+")
        private val MAIL = Regex("[\\w.+-]+@(?![0-9a-f]{5,8}\\b)[\\w-]+(\\.[\\w-]+)*")
        private val BEARER = Regex("(?i)\\b(bearer|basic)\\s+\\S+")
        /** La clave de un JSON, una cabecera o un parámetro; no el nombre de un error («DropboxAuthException: …»). */
        private val SECRET = Regex("(?i)\\b(?![\\w.]*(?:exception|error)\\b)([\\w-]*(?:token|password|passwd|passphrase|pwd|clave|secret|api[_-]?key|signature|" +
            "credentials?|cookie|session\\w*|auth\\w*|x-plex-\\w+|user|user[_-]?name|user[_-]?id|usuario|login|e?mail|account[_-]?id))\\b[\"']?\\s*[=:]\\s*" +
            "(?:\"[^\"]*\"?|'[^']*'?|[^\\s&,;\\}]+)")
        /** Un nombre de usuario en una frase: entre comillas, o en las que usan los servidores FTP y SMB. */
        private val QUOTED = Regex("(?i)\\b(for|user|username|usuario|account|cuenta|login)(\\s+)(?:\"[^\"]*\"|'[^']*'|«[^»]*»|“[^”]*”)")
        private val NAMED = Regex("(?i)\\b(for user|del? usuario)\\s+[^\\s:,;()]+|\\b(user)\\s+\\S+(?=\\s+(?:cannot|can't|not logged|logged in|access denied|login))")

        private fun ending(path: String) = ENDING.find(path)?.value.orEmpty()

        /** El servidor de una dirección. Una clave puede llevar «@» y «/»: si no se sabe dónde termina, no se dice ni el servidor. */
        private fun host(rest: String): String {
            fun String.place() = substringBefore('/').substringBefore('?').substringBefore('#')
            val first = rest.place()
            return when {
                HOST.matches(first) -> first
                '@' in first && '@' !in rest.drop(first.length) -> first.substringAfterLast('@')
                '@' !in first && rest.count { it == '@' } == 1 -> rest.substringAfter('@').place()
                else -> ""
            }.takeIf(HOST::matches) ?: "…"
        }

        /**
         * Sin lo que identifica a la persona o abre su cuenta: de una dirección queda el servidor, sin usuario, ruta ni parámetros, y de
         * un archivo, su tipo. Quedan el código HTTP, la clase del error y lo que dice.
         */
        fun clean(text: String): String = scrub(text).take(300)

        /**
         * Lo de [clean], sin acortar el resultado. Solo se miran los primeros [MOST] caracteres: con miles seguidos, como en una dirección
         * firmada, las expresiones agotan la pila. Como el corte puede dejar media clave o media ruta que ya no se reconoce, de un texto
         * cortado se bota también el final, hasta la última dirección: de esa ya solo queda el servidor.
         */
        internal fun scrub(text: String): String {
            val cut = text.length > MOST
            val from = text.take(MOST).replace(FILE, "file:/")
            var out = from.replace(URL) {
                val rest = it.groupValues[2]
                // Cortada antes de la ruta, no se sabe si eso era el servidor o el usuario.
                val host = if (cut && it.range.last == from.lastIndex && rest.none { c -> c in "/?#" }) "…" else host(rest)
                "${it.groupValues[1]}://$host/…"
            }
                .replace(SHARE) { "\\\\${it.groupValues[1]}\\…${ending(it.value)}" }
                .replace(PATH) { "/…${ending(it.value)}" }
                .replace(SONG_PATH) { "…${ending(it.value)}" }
                .replace(QUERY, "?…")
                .replace(MAIL, "<cuenta>")
                .replace(BEARER, "<oculto>")
                .replace(SECRET) { "${it.groupValues[1]} <oculto>" }
                .replace(QUOTED) { "${it.groupValues[1]}${it.groupValues[2]}<cuenta>" }
                .replace(NAMED) { "${it.groupValues[1]}${it.groupValues[2]} <cuenta>" }
            if (!cut) return out
            out = out.replace(HALF_PATH, "…")
            val sure = CLEAN_URL.findAll(out).lastOrNull()?.range?.last?.plus(1) ?: CLASS.find(out)?.value?.length ?: 0
            return out.take(sure) + out.drop(sure).dropLast(TAIL).dropLastWhile { !it.isWhitespace() } + "…"
        }

        /** Lo que se mira de un mensaje, y lo que se bota al final si era más largo. */
        internal const val MOST = 1_000
        private const val TAIL = 120
        /** Una ruta sin barra al principio se reconoce por su tipo de archivo, que quedó del otro lado del corte. */
        private val HALF_PATH = Regex("[^\\s\"'<>:/…]+/[^\"'<>:…]*$")
        private val CLEAN_URL = Regex("://[^\\s/]*/…")
        private val CLASS = Regex("^\\w*(?:Exception|Error)\\b:? ?")
    }
}
