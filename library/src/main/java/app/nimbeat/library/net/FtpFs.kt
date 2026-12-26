package app.nimbeat.library.net

import app.nimbeat.library.tr

import app.nimbeat.library.scan.LibrarySource
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPFile
import org.apache.commons.net.ftp.FTPReply
import org.apache.commons.net.ftp.FTPSClient
import java.io.IOException
import java.io.InputStream
import java.time.Duration
import java.util.concurrent.LinkedBlockingDeque

/**
 * FTP y FTPS (TLS explícito). Una transferencia ocupa una conexión entera, así que se guardan algunas abiertas y se
 * presta una por lectura. Se prefiere MLSD (fechas y tamaños exactos); si el servidor no lo tiene, LIST.
 */
class FtpFs(private val address: NetAddress, private val user: String, private val password: String) : RemoteFs {
    private val idle = LinkedBlockingDeque<FTPClient>()
    @Volatile private var closed = false
    @Volatile private var mlsd: Boolean? = null
    private val base = "/" + address.path.trim('/')

    private fun abs(rel: String) = (base.trimEnd('/') + "/" + rel.trim('/')).trimEnd('/').ifEmpty { "/" }

    private fun connect(): FTPClient {
        val c = if (address.secure) FTPSClient(false) else FTPClient()
        c.controlEncoding = "UTF-8"
        c.setAutodetectUTF8(true)
        c.connectTimeout = 15_000
        c.setDataTimeout(Duration.ofSeconds(30))
        try {
            c.connect(address.host, address.port)
            if (!FTPReply.isPositiveCompletion(c.replyCode)) throw IOException(tr("El servidor FTP rechazó la conexión: ${c.replyString.trim()}", "The FTP server refused the connection: ${c.replyString.trim()}"))
            if (c is FTPSClient) { c.execPBSZ(0); c.execPROT("P") }
            if (!c.login(user.ifEmpty { "anonymous" }, if (user.isEmpty()) "nimbeat@" else password)) {
                throw NetAuthException(tr("Usuario o clave no válidos (${c.replyString.trim()})", "Invalid user or password (${c.replyString.trim()})"))
            }
            c.enterLocalPassiveMode()
            c.setFileType(FTP.BINARY_FILE_TYPE)
            c.soTimeout = 30_000
            if (mlsd == null) mlsd = runCatching { c.hasFeature("MLSD") }.getOrDefault(false)
            return c
        } catch (e: Exception) {
            runCatching { c.disconnect() }
            throw e as? IOException ?: IOException(e.message, e)
        }
    }

    private inline fun <T> borrow(block: (FTPClient) -> T): T {
        if (closed) throw IOException(tr("Conexión cerrada", "Connection closed"))
        val c = idle.pollFirst()?.takeIf { it.isConnected } ?: connect()
        var ok = false
        try {
            val r = block(c)
            ok = true
            return r
        } finally {
            if (ok && !closed && idle.size < MAX_IDLE) idle.offerFirst(c) else runCatching { c.disconnect() }
        }
    }

    private fun listDir(c: FTPClient, rel: String): Array<FTPFile> {
        val files = if (mlsd == true) c.mlistDir(abs(rel)) else c.listFiles(abs(rel))
        if (files == null || (files.isEmpty() && !FTPReply.isPositiveCompletion(c.replyCode))) {
            throw IOException(tr("No se pudo listar /$rel: ${c.replyString.trim()}", "Couldn't list /$rel: ${c.replyString.trim()}"))
        }
        return files
    }

    override fun walk(onFile: (NetFile) -> Unit) = borrow { c ->
        val pending = ArrayDeque(listOf(""))
        while (pending.isNotEmpty()) {
            val rel = pending.removeFirst()
            for (f in listDir(c, rel)) {
                val name = f.name?.substringAfterLast('/') ?: continue
                if (name == "." || name == ".." || hiddenName(name)) continue
                val path = joinPath(rel, name)
                when {
                    f.isDirectory -> pending += path
                    f.isFile || f.isSymbolicLink -> onFile(NetFile(path, f.size, f.timestamp?.timeInMillis ?: 0L))
                }
            }
        }
    }

    override fun folders(path: String): Pair<List<NetFolder>, Int> = borrow { c ->
        val all = listDir(c, path.trim('/')).filter { f -> f.name != null && f.name != "." && f.name != ".." && !hiddenName(f.name) }
        all.filter { it.isDirectory }.map { NetFolder(it.name, joinPath(path.trim('/'), it.name)) }.sortedBy { it.name.lowercase() } to
            all.count { !it.isDirectory && it.name.substringAfterLast('.', "").lowercase() in LibrarySource.AUDIO }
    }

    override fun read(path: String, offset: Long, length: Int): ByteArray {
        var out = ByteArray(0)
        stream(path, offset) { out = it.readUpTo(length) }
        return out
    }

    override fun stream(path: String, offset: Long, consume: (InputStream) -> Unit) = borrow { c ->
        c.restartOffset = offset
        val input = c.retrieveFileStream(abs(path)) ?: throw IOException(tr("No se pudo abrir /$path: ${c.replyString.trim()}", "Couldn't open /$path: ${c.replyString.trim()}"))
        try {
            consume(input)
        } finally {
            input.close()
            // Si se dejó de leer antes del final el servidor responde 426 y la conexión sigue sirviendo; si no
            // contesta bien, se cierra (borrow no la devuelve porque la excepción sigue).
            try { c.completePendingCommand() } catch (e: IOException) { runCatching { c.disconnect() } }
        }
    }

    override fun size(path: String): Long? = borrow { c -> c.getSize(abs(path))?.trim()?.toLongOrNull() }

    override fun close() {
        closed = true
        while (true) { val c = idle.pollFirst() ?: break; runCatching { c.logout(); c.disconnect() } }
    }

    private companion object { const val MAX_IDLE = 4 }
}
