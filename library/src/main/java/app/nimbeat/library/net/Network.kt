package app.nimbeat.library.net

import app.nimbeat.library.publish
import app.nimbeat.library.tr

import android.net.Uri
import android.os.ParcelFileDescriptor
import app.nimbeat.library.Credentials
import app.nimbeat.library.db.InstanceEntity
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.scan.LibrarySource
import app.nimbeat.library.scan.Listing
import app.nimbeat.library.scan.Scanner
import app.nimbeat.library.scan.SourceFile
import app.nimbeat.library.stream.StreamCache
import app.nimbeat.library.tags.RangeReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * Carpetas de red (D-135): SMB, SFTP, FTP y WebDAV. Se escanean como Dropbox (listado + etiquetas de lo nuevo) y se
 * escuchan por la caché de streaming. La dirección va en la fuente (`root`), el usuario en `account` y la clave cifrada
 * en las credenciales (`net.<id>`). Las conexiones quedan abiertas mientras se usan y se rehacen si se cortan.
 */
class Network internal constructor(
    private val http: OkHttpClient,
    private val credentials: Credentials,
    private val streamCache: StreamCache,
) {
    private val open = HashMap<Long, RemoteFs>()

    /** Abre una conexión con lo escrito en el formulario (para probar y elegir la carpeta); hay que cerrarla. */
    fun connect(address: NetAddress, user: String, password: String, hostKey: String? = null, onHostKey: (String) -> Unit = {}): RemoteFs =
        when (address.kind) {
            SourceKind.SMB -> SmbFs(address, user, password)
            SourceKind.SFTP -> SftpFs(address, user, password, hostKey, onHostKey)
            SourceKind.FTP -> FtpFs(address, user, password)
            SourceKind.WEBDAV -> WebDavFs(http, address, user, password)
            else -> throw IOException(tr("Tipo no admitido: ${address.kind}", "Unsupported type: ${address.kind}"))
        }

    /** Prueba la dirección: las subcarpetas y las canciones que hay en ella. Devuelve también la huella SFTP vista. */
    suspend fun browse(address: NetAddress, user: String, password: String): Pair<Pair<List<NetFolder>, Int>, String?> = withContext(Dispatchers.IO) {
        var key: String? = null
        connect(address, user, password, null) { key = it }.use { fs -> fs.folders("") to key }
    }

    /** Lo mismo que [browse], para una fuente ya conectada: con la clave guardada. */
    internal suspend fun check(s: SourceEntity) { withContext(Dispatchers.IO) { retrying(s) { it.folders("") } } }

    internal fun saveSecret(sourceId: Long, password: String, hostKey: String?) {
        credentials.put(key(sourceId), JSONObject().put("password", password).apply { hostKey?.let { put("hostKey", it) } }.toString())
        forget(sourceId, keepSecret = true)
    }

    private fun secret(sourceId: Long) = credentials.get(key(sourceId))?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()

    /** La conexión abierta de la fuente (o una nueva). */
    internal fun fs(s: SourceEntity): RemoteFs = synchronized(open) {
        open[s.id]?.let { return it }
        val sec = secret(s.id)
        val fs = connect(NetAddress.parse(s.root, s.kind), s.account, sec.optString("password"), sec.optString("hostKey").ifEmpty { null }) { k ->
            credentials.put(key(s.id), sec.put("hostKey", k).toString())
        }
        open[s.id] = fs
        fs
    }

    /** Una operación; si falla por red, cierra la conexión y la reintenta una vez con una nueva. */
    internal fun <T> retrying(s: SourceEntity, block: (RemoteFs) -> T): T = try {
        block(fs(s))
    } catch (e: NetAuthException) {
        throw e
    } catch (e: IOException) {
        drop(s.id)
        block(fs(s))
    }

    private fun drop(sourceId: Long) = synchronized(open) { open.remove(sourceId) }?.let { runCatching { it.close() } }

    internal fun forget(sourceId: Long, keepSecret: Boolean = false) {
        drop(sourceId)
        if (!keepSecret) credentials.remove(key(sourceId))
    }

    internal fun source(s: SourceEntity): LibrarySource = NetworkSource(s, this)

    /** El archivo por la caché de streaming (se reproduce mientras baja). */
    internal suspend fun open(s: SourceEntity, inst: InstanceEntity, key: String): ParcelFileDescriptor? = withContext(Dispatchers.IO) {
        val ext = inst.path.substringAfterLast('.', "bin").lowercase()
        try {
            streamCache.open(key, ext, inst.size) { offset, consume -> withContext(Dispatchers.IO) { retrying(s) { it.stream(inst.location, offset, consume) } } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            null
        }
    }

    internal suspend fun downloadTo(s: SourceEntity, inst: InstanceEntity, target: File) = withContext(Dispatchers.IO) {
        // Un FTP que se corta parece un archivo que terminó: se compara con lo que mide ahora o, si no lo dice, al escanear.
        publish(target, atLeast = if (s.kind == SourceKind.FTP) retrying(s) { it.size(inst.location) } ?: inst.size else 0) { tmp ->
            // El temporal se abre en cada intento: si el primero se cortó, el segundo empieza de cero y no a continuación.
            retrying(s) { fs -> tmp.outputStream().use { out -> fs.stream(inst.location, 0) { it.copyTo(out, 256 * 1024) } } }
        }
    }

    /** Un archivo pequeño entero (la letra .lrc junto a la canción), o null. */
    internal suspend fun small(s: SourceEntity, path: String, max: Int): ByteArray? = withContext(Dispatchers.IO) {
        runCatching { retrying(s) { fs -> var b = ByteArray(0); fs.stream(path, 0) { b = it.readUpTo(max) }; b } }.getOrNull()
    }

    companion object {
        const val SCHEME = "nimbeat-net"
        private fun key(sourceId: Long) = "net.$sourceId"
        fun uriOf(sourceId: Long, path: String): String = Uri.Builder().scheme(SCHEME).authority(sourceId.toString()).appendPath(path).build().toString()

        /** "smb://nas/Musica/Rock" → "Rock en nas". */
        fun displayName(a: NetAddress): String = a.path.trim('/').substringAfterLast('/').ifEmpty { a.host } + " · " + a.host
    }
}

/** Una carpeta de red como fuente del escaneo. */
private class NetworkSource(private val s: SourceEntity, private val net: Network) : LibrarySource {
    override val concurrency = 4

    override suspend fun list(onFound: (Int) -> Unit): Listing = withContext(Dispatchers.IO) {
        val audio = ArrayList<SourceFile>()
        val images = ArrayList<SourceFile>()
        try {
            net.retrying(s) { fs ->
                audio.clear(); images.clear()
                fs.walk { f ->
                    val ext = f.path.substringAfterLast('.', "").lowercase()
                    val file = SourceFile(f.path, Network.uriOf(s.id, f.path), f.path, f.size, "${f.size}-${f.modified}")
                    when (ext) {
                        in LibrarySource.AUDIO -> { audio += file; if (audio.size % 100 == 0) onFound(audio.size) }
                        in LibrarySource.IMAGES -> images += file
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: NetAuthException) {
            throw Scanner.SourceFailure(e.message ?: tr("Usuario o clave no válidos", "Invalid user or password"), e)
        } catch (e: IOException) {
            throw Scanner.SourceFailure(tr("No se pudo listar ${s.name}: ${e.message}", "Couldn't list ${s.name}: ${e.message}"), e)
        }
        onFound(audio.size)
        Listing(audio, images)
    }

    override suspend fun <T> open(file: SourceFile, block: suspend (RangeReader) -> T): T =
        block(RangeReader(file.size, maxBytes = 16L shl 20) { off, len -> fetch(file.location, off, len) })

    override suspend fun image(file: SourceFile, max: Int): ByteArray? {
        if (file.size <= 0 || file.size > max) return null
        return try { fetch(file.location, 0, file.size.toInt()) } catch (e: Scanner.SourceFailure) { throw e } catch (_: IOException) { null }
    }

    private suspend fun fetch(path: String, offset: Long, length: Int): ByteArray = withContext(Dispatchers.IO) {
        try {
            net.retrying(s) { it.read(path, offset, length) }
        } catch (e: NetAuthException) {
            throw Scanner.SourceFailure(e.message ?: "Sin permiso", e)
        } catch (e: IOException) {
            throw Scanner.SourceFailure(tr("Se cortó la conexión con ${s.name}: ${e.message}", "The connection to ${s.name} dropped: ${e.message}"), e)
        }
    }
}
