package app.nimbeat.library.net

import app.nimbeat.library.tr

import app.nimbeat.library.scan.LibrarySource
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mserref.NtStatus
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.protocol.commons.EnumWithValue
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.security.bc.BCSecurityProvider
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File as SmbFile
import java.io.IOException
import java.io.InputStream
import java.util.EnumSet
import java.util.concurrent.TimeUnit

/**
 * Carpetas compartidas de Windows, Samba y NAS (SMB 2 y 3). Una conexión por fuente; smbj deja leer en paralelo sobre
 * ella. El usuario puede llevar dominio: `OFICINA\ana`. Sin usuario se entra como invitado.
 */
class SmbFs(private val address: NetAddress, user: String, private val password: String) : RemoteFs {
    private val domain = user.substringBefore('\\', "").ifEmpty { null }
    private val name = user.substringAfter('\\')
    private val client = SMBClient(
        SmbConfig.builder().withSecurityProvider(BCSecurityProvider()).withTimeout(30, TimeUnit.SECONDS)
            .withSoTimeout(60, TimeUnit.SECONDS).withMultiProtocolNegotiate(true).build(),
    )
    private var connection: Connection? = null
    private var session: Session? = null
    private var share: DiskShare? = null
    private val base = address.inShare.trim('/')

    private fun smbPath(rel: String) = joinPath(base, rel.trim('/')).replace('/', '\\')

    @Synchronized
    private fun share(): DiskShare {
        share?.takeIf { it.isConnected }?.let { return it }
        runCatching { connection?.close() }
        try {
            val c = client.connect(address.host, address.port)
            val auth = if (name.isEmpty()) AuthenticationContext.guest() else AuthenticationContext(name, password.toCharArray(), domain)
            val s = c.authenticate(auth)
            val d = s.connectShare(address.share) as? DiskShare ?: throw IOException(tr("${address.share} no es una carpeta compartida de archivos", "${address.share} isn't a shared file folder"))
            connection = c; session = s; share = d
            return d
        } catch (e: SMBApiException) {
            throw when (e.status) {
                NtStatus.STATUS_LOGON_FAILURE, NtStatus.STATUS_ACCESS_DENIED, NtStatus.STATUS_ACCOUNT_DISABLED, NtStatus.STATUS_PASSWORD_EXPIRED ->
                    NetAuthException(tr("Usuario o clave no válidos", "Invalid user or password"), e)
                NtStatus.STATUS_BAD_NETWORK_NAME -> IOException(tr("No existe la carpeta compartida \"${address.share}\" en ${address.host}", "There is no shared folder \"${address.share}\" on ${address.host}"), e)
                else -> IOException("SMB: ${e.status}", e)
            }
        }
    }

    /** Una operación; si la conexión se cayó (Wi-Fi, el NAS se durmió), se reconecta una vez. */
    private fun <T> withShare(block: (DiskShare) -> T): T = try {
        block(share())
    } catch (e: SMBApiException) {
        throw if (e.status == NtStatus.STATUS_ACCESS_DENIED) NetAuthException("Sin permiso: ${e.message}", e) else IOException(e.message, e)
    } catch (e: com.hierynomus.smbj.common.SMBRuntimeException) {
        synchronized(this) { share = null }
        try { block(share()) } catch (e2: com.hierynomus.smbj.common.SMBRuntimeException) { throw IOException(tr("Se cortó la conexión SMB: ${e2.message}", "The SMB connection dropped: ${e2.message}"), e2) }
    }

    private data class Entry(val name: String, val dir: Boolean, val size: Long, val modified: Long)

    private fun list(d: DiskShare, rel: String): List<Entry> = d.list(smbPath(rel)).mapNotNull { f ->
        val n = f.fileName
        if (n == "." || n == ".." || hiddenName(n)) return@mapNotNull null
        val dir = EnumWithValue.EnumUtils.isSet(f.fileAttributes, FileAttributes.FILE_ATTRIBUTE_DIRECTORY)
        val hidden = EnumWithValue.EnumUtils.isSet(f.fileAttributes, FileAttributes.FILE_ATTRIBUTE_HIDDEN)
        if (hidden) null else Entry(n, dir, f.endOfFile, f.lastWriteTime.toEpochMillis())
    }

    override fun walk(onFile: (NetFile) -> Unit) = withShare { d ->
        val pending = ArrayDeque(listOf(""))
        while (pending.isNotEmpty()) {
            val rel = pending.removeFirst()
            for (e in list(d, rel)) {
                val path = joinPath(rel, e.name)
                if (e.dir) pending += path else onFile(NetFile(path, e.size, e.modified))
            }
        }
    }

    override fun folders(path: String): Pair<List<NetFolder>, Int> = withShare { d ->
        val all = list(d, path.trim('/'))
        all.filter { it.dir }.map { NetFolder(it.name, joinPath(path.trim('/'), it.name)) }.sortedBy { it.name.lowercase() } to
            all.count { !it.dir && it.name.substringAfterLast('.', "").lowercase() in LibrarySource.AUDIO }
    }

    private fun open(d: DiskShare, rel: String): SmbFile = d.openFile(smbPath(rel), EnumSet.of(AccessMask.GENERIC_READ), null,
        SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null)

    override fun read(path: String, offset: Long, length: Int): ByteArray = withShare { d ->
        open(d, path).use { f ->
            val out = ByteArray(length)
            var n = 0
            while (n < length) {
                val r = f.read(out, offset + n, n, length - n)
                if (r <= 0) break
                n += r
            }
            if (n == length) out else out.copyOf(n)
        }
    }

    override fun stream(path: String, offset: Long, consume: (InputStream) -> Unit) = withShare { d ->
        open(d, path).use { f -> consume(SmbStream(f, offset)) }
    }

    override fun close() {
        runCatching { share?.close() }
        runCatching { session?.close() }
        runCatching { connection?.close() }
        runCatching { client.close() }
    }

    /** Lee el archivo desde una posición, de a 512 KB. */
    private class SmbStream(private val f: SmbFile, private var pos: Long) : InputStream() {
        private val buf = ByteArray(512 * 1024)
        private var len = 0
        private var at = 0
        private var eof = false

        private fun fill(): Boolean {
            if (eof) return false
            if (at < len) return true
            val r = f.read(buf, pos, 0, buf.size)
            if (r <= 0) { eof = true; return false }
            pos += r; len = r; at = 0
            return true
        }

        override fun read(): Int = if (!fill()) -1 else buf[at++].toInt() and 0xFF

        override fun read(b: ByteArray, off: Int, n: Int): Int {
            if (n == 0) return 0
            if (!fill()) return -1
            val take = minOf(n, len - at)
            System.arraycopy(buf, at, b, off, take)
            at += take
            return take
        }
    }
}
