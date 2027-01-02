package app.nimbeat.library.net

import app.nimbeat.library.tr

import app.nimbeat.library.db.SourceKind
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.URLDecoder

/** Un archivo de una carpeta de red, con la ruta relativa a la carpeta elegida ("Artista/Álbum/01.flac"). */
data class NetFile(val path: String, val size: Long, val modified: Long)

/** Una subcarpeta, para elegir dónde está la música. */
data class NetFolder(val name: String, val path: String)

/**
 * Lo que Nimbeat necesita de una carpeta de red (D-135): listar, leer un trozo (las etiquetas) y leer desde una
 * posición hasta el final (reproducir). Las llamadas bloquean: se usan desde hilos de E/S. Las rutas son relativas a
 * la carpeta de la dirección ("" es esa carpeta).
 */
interface RemoteFs : Closeable {
    /** Recorre la carpeta y sus subcarpetas; [onFile] recibe cada archivo. */
    fun walk(onFile: (NetFile) -> Unit)
    /** Las subcarpetas de [path] y cuántos archivos de audio hay directamente en ella. */
    fun folders(path: String): Pair<List<NetFolder>, Int>
    fun read(path: String, offset: Long, length: Int): ByteArray
    fun stream(path: String, offset: Long, consume: (InputStream) -> Unit)
    /** Cuánto mide el archivo ahora, o null si no se sabe. Solo hace falta donde un corte no se nota (FTP). */
    fun size(path: String): Long? = null
}

/** Usuario o clave incorrectos, o el servidor no deja entrar. */
class NetAuthException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Una dirección de carpeta de red: `smb://casa/Musica/Rock`, `sftp://nas:22/home/musica`, `ftp://nas/musica`,
 * `ftps://…`, `https://nube/remote.php/dav/files/ana/Musica` (WebDAV). La clave no va aquí: va cifrada aparte.
 */
data class NetAddress(val kind: String, val scheme: String, val host: String, val port: Int, val path: String) {
    /** En SMB, la primera parte de la ruta es la carpeta compartida. */
    val share: String get() = path.trim('/').substringBefore('/')
    val inShare: String get() = path.trim('/').substringAfter('/', "")
    val secure: Boolean get() = scheme == "ftps" || scheme == "https"

    override fun toString(): String = buildString {
        append(scheme).append("://").append(host)
        if (port > 0 && port != defaultPort(scheme)) append(':').append(port)
        append('/').append(path.trim('/'))
    }.trimEnd('/')

    /** La misma dirección en una subcarpeta. */
    fun child(rel: String) = copy(path = (path.trim('/') + "/" + rel.trim('/')).trim('/'))

    companion object {
        fun defaultPort(scheme: String) = when (scheme) {
            "smb" -> 445; "sftp" -> 22; "ftp", "ftps" -> 21; "http" -> 80; "https" -> 443; else -> 0
        }

        fun kindOf(scheme: String) = when (scheme) {
            "smb" -> SourceKind.SMB
            "sftp" -> SourceKind.SFTP
            "ftp", "ftps" -> SourceKind.FTP
            "http", "https", "dav", "davs", "webdav" -> SourceKind.WEBDAV
            else -> null
        }

        /**
         * Lee lo que escribió la persona: con o sin esquema (se usa el del tipo elegido), con barras invertidas de
         * Windows (`\\casa\Musica`), con espacios y tildes en la ruta.
         */
        fun parse(input: String, kindHint: String? = null): NetAddress {
            var t = input.trim().replace('\\', '/')
            if (t.startsWith("//")) t = "smb:$t"
            if (!t.contains("://")) {
                val scheme = when (kindHint) {
                    SourceKind.SMB -> "smb"; SourceKind.SFTP -> "sftp"; SourceKind.FTP -> "ftp"; SourceKind.WEBDAV -> "http"
                    else -> throw IOException("Falta el tipo de dirección (smb://, sftp://, ftp:// o https://)")
                }
                t = "$scheme://$t"
            }
            var scheme = t.substringBefore("://").lowercase()
            if (scheme == "dav" || scheme == "webdav") scheme = "http"
            if (scheme == "davs") scheme = "https"
            val kind = kindOf(scheme) ?: throw IOException(tr("Tipo de dirección no admitido: $scheme", "Unsupported address type: $scheme"))
            val rest = t.substringAfter("://")
            val authority = rest.substringBefore('/')
            val rawPath = rest.substringAfter('/', "")
            val hostPort = authority.substringAfterLast('@')
            val (host, port) = if (hostPort.startsWith("[")) {
                hostPort.substringBefore(']') + "]" to hostPort.substringAfter("]:", "").toIntOrNull()
            } else if (hostPort.count { it == ':' } == 1) {
                hostPort.substringBefore(':') to hostPort.substringAfter(':').toIntOrNull()
            } else hostPort to null
            if (host.isBlank()) throw IOException(tr("Falta el nombre o la IP del servidor", "The server name or IP is missing"))
            val path = runCatching { URLDecoder.decode(rawPath.replace("+", "%2B"), "UTF-8") }.getOrDefault(rawPath).trim('/')
            if (kind == SourceKind.SMB && path.isEmpty()) throw IOException("Falta la carpeta compartida: smb://$host/Carpeta")
            return NetAddress(kind, scheme, host, port ?: defaultPort(scheme), path)
        }
    }
}

/** Para todos: ¿es una carpeta que hay que saltar (oculta o de sistema)? */
internal fun hiddenName(name: String) = name.startsWith(".") || name.startsWith("@") || name == "#recycle" || name == "\$RECYCLE.BIN" || name == "System Volume Information"

internal fun joinPath(a: String, b: String) = if (a.isEmpty()) b else "$a/$b"

/** Lee hasta [length] bytes (menos si se acaba el archivo). */
internal fun InputStream.readUpTo(length: Int): ByteArray {
    val out = ByteArray(length)
    var n = 0
    while (n < length) {
        val r = read(out, n, length - n)
        if (r < 0) break
        n += r
    }
    return if (n == length) out else out.copyOf(n)
}

/** Para pruebas y para el URI de reproducción. */
internal fun uriEncodePath(p: String) = URI(null, null, "/$p", null).rawPath.removePrefix("/")
