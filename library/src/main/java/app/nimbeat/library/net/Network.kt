package app.nimbeat.library.net

import android.content.Context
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
    private val context: Context,
    private val http: OkHttpClient,
    private val credentials: Credentials,
    private val streamCache: StreamCache,
) {
    private val open = HashMap<Long, RemoteFs>()
    private val prefs = context.getSharedPreferences("network", Context.MODE_PRIVATE)

    // ------------------------------------------------------------------ ajustes de cada carpeta (D-146)

    /**
     * Solo con Wi-Fi: con datos móviles la carpeta no se escanea ni suena (otra copia toma su lugar). Por defecto,
     * encendido si la dirección es de la casa (192.168…, nas.local): con datos no se llega y solo se esperaría.
     */
    fun wifiOnly(s: SourceEntity): Boolean = wifiOnly(s.id, s.kind, s.root)
    fun wifiOnly(sourceId: Long, kind: String, root: String): Boolean =
        prefs.getBoolean(WIFI_ONLY + sourceId, runCatching { looksLocal(NetAddress.parse(root, kind).host) }.getOrDefault(false))
    fun setWifiOnly(sourceId: Long, on: Boolean) = prefs.edit().putBoolean(WIFI_ONLY + sourceId, on).apply()

    /** La carpeta no se puede usar ahora: es "Solo con Wi-Fi" y la red cobra por uso. */
    fun paused(s: SourceEntity): Boolean = wifiOnly(s) && isMetered(context)

    /** Abre una conexión con lo escrito en el formulario (para probar y elegir la carpeta); hay que cerrarla. */
    fun connect(address: NetAddress, user: String, password: String, hostKey: String? = null, onHostKey: (String) -> Unit = {}): RemoteFs =
        when (address.kind) {
            SourceKind.SMB -> SmbFs(address, user, password)
            SourceKind.SFTP -> SftpFs(address, user, password, hostKey, onHostKey)
            SourceKind.FTP -> FtpFs(address, user, password)
            SourceKind.WEBDAV -> WebDavFs(http, address, user, password)
            else -> throw IOException("Tipo no admitido: ${address.kind}")
        }

    /** Prueba la dirección: las subcarpetas y las canciones que hay en ella. Devuelve también la huella SFTP vista. */
    suspend fun browse(address: NetAddress, user: String, password: String): Pair<Pair<List<NetFolder>, Int>, String?> = withContext(Dispatchers.IO) {
        var key: String? = null
        connect(address, user, password, null) { key = it }.use { fs -> fs.folders("") to key }
    }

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
        if (!keepSecret) {
            credentials.remove(key(sourceId))
            prefs.edit().remove(WIFI_ONLY + sourceId).apply()
        }
    }

    internal fun source(s: SourceEntity): LibrarySource {
        if (paused(s)) throw Scanner.SourceFailure(WIFI_ONLY_MESSAGE)
        return NetworkSource(s, this)
    }

    /** El archivo por la caché de streaming (se reproduce mientras baja). */
    internal suspend fun open(s: SourceEntity, inst: InstanceEntity, key: String): ParcelFileDescriptor? = withContext(Dispatchers.IO) {
        val ext = inst.path.substringAfterLast('.', "bin").lowercase()
        streamCache.complete(key, ext)?.let { return@withContext ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
        if (paused(s)) return@withContext null
        try {
            streamCache.open(key, ext, inst.size) { offset, consume -> withContext(Dispatchers.IO) { retrying(s) { it.stream(inst.location, offset, consume) } } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            null
        }
    }

    /** Prepara con Wi-Fi (D-147): baja el archivo entero a la caché de streaming. */
    internal suspend fun prefetch(s: SourceEntity, inst: InstanceEntity, key: String) = withContext(Dispatchers.IO) {
        val ext = inst.path.substringAfterLast('.', "bin").lowercase()
        if (paused(s) || streamCache.has(key, ext) || streamCache.inFlight(key, ext)) return@withContext
        runCatching { streamCache.store(key, ext) { out -> withContext(Dispatchers.IO) { retrying(s) { fs -> fs.stream(inst.location, 0) { it.copyTo(out, 256 * 1024) } } } } }
            .onFailure { if (it is CancellationException) throw it }
    }

    internal suspend fun downloadTo(s: SourceEntity, inst: InstanceEntity, target: File) = withContext(Dispatchers.IO) {
        val tmp = File(target.path + ".part")
        tmp.parentFile?.mkdirs()
        tmp.outputStream().use { out -> retrying(s) { fs -> fs.stream(inst.location, 0) { it.copyTo(out, 256 * 1024) } } }
        if (!tmp.renameTo(target)) throw IOException("No se pudo guardar la descarga")
    }

    /** Un archivo pequeño entero (la letra .lrc junto a la canción), o null. */
    internal suspend fun small(s: SourceEntity, path: String, max: Int): ByteArray? = withContext(Dispatchers.IO) {
        runCatching { retrying(s) { fs -> var b = ByteArray(0); fs.stream(path, 0) { b = it.readUpTo(max) }; b } }.getOrNull()
    }

    companion object {
        const val SCHEME = "nimbeat-net"
        private fun key(sourceId: Long) = "net.$sourceId"
        private const val WIFI_ONLY = "wifiOnly."
        const val WIFI_ONLY_MESSAGE = "Solo con Wi-Fi: se actualiza al volver a una red Wi-Fi"

        /** Una dirección de la red de la casa (IP privada, nombre sin dominio, .local, .lan, .home). */
        fun looksLocal(host: String): Boolean {
            val h = host.trim().trim('[', ']').lowercase()
            if (h.isEmpty()) return false
            val v4 = h.split('.').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 4 && h.count { c -> c == '.' } == 3 }
            if (v4 != null) return v4[0] == 10 || (v4[0] == 192 && v4[1] == 168) || (v4[0] == 172 && v4[1] in 16..31) ||
                (v4[0] == 169 && v4[1] == 254) || v4[0] == 127
            if (':' in h) return h.startsWith("fe80") || h.startsWith("fd") || h.startsWith("fc") || h == "::1"
            return '.' !in h || h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".home") || h.endsWith(".internal") || h.endsWith(".home.arpa")
        }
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
            throw Scanner.SourceFailure(e.message ?: "Usuario o clave no válidos", e)
        } catch (e: IOException) {
            throw Scanner.SourceFailure("No se pudo listar ${s.name}: ${e.message}", e)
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
            throw Scanner.SourceFailure("Se cortó la conexión con ${s.name}: ${e.message}", e)
        }
    }
}
