package app.nimbeat.library.stream

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.OsConstants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Caché de streaming (D-47): las canciones de la nube que se escucharon, enteras, hasta un límite configurable;
 * se borran las menos usadas. Mientras una canción se está bajando, el motor la lee por un descriptor "proxy" de
 * Android (StorageManager): para el motor es un archivo normal, y cada lectura espera su parte si todavía no llegó.
 */
class StreamCache(private val context: Context, private val dir: File, var maxBytes: Long) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val open = HashMap<String, Shared>()

    private class Shared(val stream: RemoteStream, var refs: Int)

    init {
        dir.mkdirs()
        // lo que quedó a medias de una sesión anterior no sirve: no se sabe qué partes llegaron
        dir.listFiles()?.filter { it.name.endsWith(PART) }?.forEach { it.delete() }
    }

    fun nameOf(key: String, ext: String) = sha1(key) + "." + ext.filter { it.isLetterOrDigit() }.take(8).ifEmpty { "bin" }

    /** La copia entera, si ya está en la caché (y la marca como recién usada). */
    fun complete(key: String, ext: String): File? =
        File(dir, nameOf(key, ext)).takeIf { it.exists() }?.also { it.setLastModified(System.currentTimeMillis()) }

    /** Está la copia entera, sin marcarla como usada (para decidir qué copia suena, no para leerla). */
    fun has(key: String, ext: String): Boolean = File(dir, nameOf(key, ext)).exists()

    /** Se está bajando ahora (por reproducción o por preparar con Wi-Fi). */
    fun inFlight(key: String, ext: String): Boolean = synchronized(open) { open.containsKey(nameOf(key, ext)) }

    /**
     * Guarda una canción entera escrita por [write] (las convertidas por el servidor, que no tienen tamaño conocido,
     * y lo que se prepara con Wi-Fi). Si falla no queda nada a medias. Devuelve la copia.
     */
    suspend fun store(key: String, ext: String, write: suspend (java.io.OutputStream) -> Unit): File = withContext(Dispatchers.IO) {
        complete(key, ext)?.let { return@withContext it }
        val part = newPart()
        try {
            part.outputStream().buffered(256 * 1024).use { write(it) }
        } catch (e: Throwable) {
            part.delete()
            throw e
        }
        adopt(key, ext, part)
    }

    /** Un archivo a medias dentro de la caché (si la app se cierra, se borra al abrir). */
    fun newPart(): File = File(dir, "store-" + java.util.UUID.randomUUID() + PART)

    /** Convierte [part] en la copia entera de [key]; si quedó vacío, lo borra y falla. */
    fun adopt(key: String, ext: String, part: File): File {
        val target = File(dir, nameOf(key, ext))
        if (part.length() == 0L) { part.delete(); throw IOException("el servidor no mandó datos") }
        if (!part.renameTo(target)) { part.delete(); throw IOException("no se pudo guardar en la caché") }
        target.setLastModified(System.currentTimeMillis())
        prune(keep = target)
        return target
    }

    /**
     * Un descriptor para el motor: el archivo entero si está en la caché; si no, uno que se llena mientras se lee.
     * Espera el primer bloque (o falla en [firstTimeoutMs]) para que un error de red se note al abrir, no a mitad.
     */
    suspend fun open(key: String, ext: String, size: Long, fetcher: RangeFetcher): ParcelFileDescriptor = withContext(Dispatchers.IO) {
        complete(key, ext)?.let { return@withContext ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
        val name = nameOf(key, ext)
        val shared = synchronized(open) {
            open[name]?.also { it.refs++ } ?: Shared(newStream(name, size, fetcher), 1).also { open[name] = it; it.stream.start() }
        }
        try {
            shared.stream.read(0, 1, ByteArray(1))   // espera el primer bloque
            try {
                proxy(name, shared.stream, size)
            } catch (e: IOException) {
                // Respaldo si Android no da el descriptor: se espera la canción entera, como antes de la 2c.
                wholeFile(name, shared.stream).also { release(name) }
            }
        } catch (e: Exception) {
            release(name)
            throw if (e is IOException) e else IOException(e.message ?: "no se pudo abrir", e)
        }
    }

    private fun newStream(name: String, size: Long, fetcher: RangeFetcher): RemoteStream {
        val part = File(dir, name + PART)
        return RemoteStream(size, part, fetcher, scope, onComplete = { finished(name, part) })
    }

    /** Terminó de bajar: pasa a ser una copia entera de la caché (el motor la sigue leyendo sin notarlo). */
    private fun finished(name: String, part: File) {
        val target = File(dir, name)
        if (part.renameTo(target)) {
            target.setLastModified(System.currentTimeMillis())
            prune(keep = target)
        }
    }

    private fun release(name: String) {
        val s = synchronized(open) {
            val sh = open[name] ?: return
            if (--sh.refs > 0) return
            open.remove(name)
            sh
        }
        s.stream.close()
        File(dir, name + PART).delete()   // si quedó a medias; si terminó, ya cambió de nombre
    }

    private fun wholeFile(name: String, stream: RemoteStream): ParcelFileDescriptor {
        var c = 0L
        while (c < stream.size) { stream.read(c, 1, ByteArray(1)); c += RemoteStream.CHUNK }
        val target = File(dir, name)
        repeat(100) { if (target.exists()) return ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY); Thread.sleep(50) }
        throw IOException("la canción no quedó en la caché")
    }

    private fun proxy(name: String, stream: RemoteStream, size: Long): ParcelFileDescriptor {
        // Un hilo por canción: cada lectura puede esperar a la red sin frenar a la otra (la actual y la siguiente).
        val thread = HandlerThread("nimbeat-stream").apply { start() }
        val sm = context.getSystemService(StorageManager::class.java)
        return try {
            sm.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, object : ProxyFileDescriptorCallback() {
                override fun onGetSize(): Long = size
                override fun onRead(offset: Long, length: Int, data: ByteArray): Int = try {
                    stream.read(offset, length, data)
                } catch (e: IOException) {
                    throw ErrnoException("read", OsConstants.EIO)
                }
                override fun onRelease() {
                    release(name)
                    thread.quitSafely()
                }
            }, Handler(thread.looper))
        } catch (e: Exception) {
            thread.quitSafely()
            throw IOException("Android no dio un descriptor para el streaming: ${e.message}", e)
        }
    }

    /** Lo que ocupa la caché (copias enteras). */
    fun usedBytes(): Long = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(PART) }?.sumOf { it.length() } ?: 0

    /** Borra todas las copias enteras que no se estén leyendo. */
    fun clear() {
        dir.listFiles()?.filter { it.isFile && !it.name.endsWith(PART) }?.forEach { it.delete() }
    }

    fun prune(keep: File? = null) {
        val files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(PART) } ?: return
        var total = files.sumOf { it.length() }
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= maxBytes) break
            if (f == keep) continue
            total -= f.length()
            f.delete()
        }
    }

    private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object { const val PART = ".part" }
}
