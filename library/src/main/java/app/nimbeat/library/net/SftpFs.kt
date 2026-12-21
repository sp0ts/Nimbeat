package app.nimbeat.library.net

import app.nimbeat.library.tr

import app.nimbeat.library.scan.LibrarySource
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.UserInfo
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpException
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.LinkedBlockingDeque

/**
 * SFTP (SSH). Una sesión por fuente y varios canales sobre ella. La huella del servidor se guarda la primera vez
 * ([knownHostKey]) y después se exige la misma: si cambia, no se conecta (podría ser otro equipo haciéndose pasar).
 */
class SftpFs(
    private val address: NetAddress,
    private val user: String,
    private val password: String,
    private val knownHostKey: String?,
    /** La huella vista al conectar por primera vez, para guardarla. */
    private val onHostKey: (String) -> Unit = {},
) : RemoteFs {
    private val jsch = JSch()
    @Volatile private var session: Session? = null
    private val idle = LinkedBlockingDeque<ChannelSftp>()
    @Volatile private var closed = false
    private val base = "/" + address.path.trim('/')

    private fun abs(rel: String) = (base.trimEnd('/') + "/" + rel.trim('/')).trimEnd('/').ifEmpty { "/" }

    @Synchronized
    private fun session(): Session {
        session?.takeIf { it.isConnected }?.let { return it }
        try {
            val trust = TrustOnFirstUse(knownHostKey, onHostKey)
            jsch.hostKeyRepository = trust
            val s = jsch.getSession(user, address.host, address.port)
            s.setPassword(password)
            // La huella se revisa en el intercambio de claves, antes de enviar la clave: si cambió, no se autentica.
            s.setConfig("StrictHostKeyChecking", "yes")
            s.setConfig("PreferredAuthentications", "password,keyboard-interactive")
            s.timeout = 30_000
            s.connect(15_000)
            session = s
            return s
        } catch (e: JSchException) {
            val m = e.message.orEmpty()
            throw when {
                m.contains("HostKey", true) || m.contains("host key", true) ->
                    NetAuthException(tr("La huella del servidor SFTP cambió. Si reinstalaste el servidor, quita la carpeta y agrégala de nuevo.", "The SFTP server fingerprint changed. If you reinstalled the server, remove the folder and add it again."), e)
                m.contains("Auth", true) -> NetAuthException(tr("Usuario o clave no válidos", "Invalid user or password"), e)
                else -> IOException(tr("No se pudo conectar por SFTP: $m", "Couldn't connect over SFTP: $m"), e)
            }
        }
    }

    private inline fun <T> borrow(block: (ChannelSftp) -> T): T {
        if (closed) throw IOException(tr("Conexión cerrada", "Connection closed"))
        val ch = idle.pollFirst()?.takeIf { it.isConnected } ?: try {
            (session().openChannel("sftp") as ChannelSftp).apply { connect(15_000) }
        } catch (e: JSchException) {
            throw IOException(tr("No se pudo abrir SFTP: ${e.message}", "Couldn't open SFTP: ${e.message}"), e)
        }
        var ok = false
        try {
            val r = block(ch)
            ok = true
            return r
        } catch (e: SftpException) {
            ok = true
            throw if (e.id == ChannelSftp.SSH_FX_PERMISSION_DENIED) NetAuthException("Sin permiso: ${e.message}", e) else IOException(e.message, e)
        } finally {
            if (ok && !closed && idle.size < 4) idle.offerFirst(ch) else runCatching { ch.disconnect() }
        }
    }

    private fun ls(ch: ChannelSftp, rel: String): List<ChannelSftp.LsEntry> =
        ch.ls(abs(rel)).filterIsInstance<ChannelSftp.LsEntry>().filter { it.filename != "." && it.filename != ".." && !hiddenName(it.filename) }

    override fun walk(onFile: (NetFile) -> Unit) = borrow { ch ->
        val pending = ArrayDeque(listOf(""))
        while (pending.isNotEmpty()) {
            val rel = pending.removeFirst()
            for (e in ls(ch, rel)) {
                val path = joinPath(rel, e.filename)
                if (e.attrs.isDir) pending += path
                else if (e.attrs.isReg || e.attrs.isLink) onFile(NetFile(path, e.attrs.size, e.attrs.mTime * 1000L))
            }
        }
    }

    override fun folders(path: String): Pair<List<NetFolder>, Int> = borrow { ch ->
        val all = ls(ch, path.trim('/'))
        all.filter { it.attrs.isDir }.map { NetFolder(it.filename, joinPath(path.trim('/'), it.filename)) }.sortedBy { it.name.lowercase() } to
            all.count { !it.attrs.isDir && it.filename.substringAfterLast('.', "").lowercase() in LibrarySource.AUDIO }
    }

    override fun read(path: String, offset: Long, length: Int): ByteArray {
        var out = ByteArray(0)
        stream(path, offset) { out = it.readUpTo(length) }
        return out
    }

    override fun stream(path: String, offset: Long, consume: (InputStream) -> Unit) = borrow { ch ->
        ch.get(abs(path), null, offset).use(consume)
    }

    override fun close() {
        closed = true
        while (true) { val c = idle.pollFirst() ?: break; runCatching { c.disconnect() } }
        runCatching { session?.disconnect() }
    }
}

/**
 * Confía en la huella la primera vez (la entrega a [onFirst] para guardarla) y después exige la misma. Responder
 * CHANGED con StrictHostKeyChecking=yes corta la conexión antes de enviar el usuario y la clave.
 */
internal class TrustOnFirstUse(private var known: String?, private val onFirst: (String) -> Unit) : HostKeyRepository {
    override fun check(host: String?, key: ByteArray?): Int {
        val fp = fingerprint(key ?: return HostKeyRepository.NOT_INCLUDED)
        val k = known
        return when {
            k.isNullOrEmpty() -> { known = fp; onFirst(fp); HostKeyRepository.OK }
            k == fp -> HostKeyRepository.OK
            else -> HostKeyRepository.CHANGED
        }
    }
    override fun add(hostkey: HostKey?, ui: UserInfo?) = Unit
    override fun remove(host: String?, type: String?) = Unit
    override fun remove(host: String?, type: String?, key: ByteArray?) = Unit
    override fun getKnownHostsRepositoryID(): String = "nimbeat"
    override fun getHostKey(): Array<HostKey> = emptyArray()
    override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()

    companion object {
        fun fingerprint(key: ByteArray): String =
            "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(key))
    }
}
