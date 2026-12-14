package app.nimbeat.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import java.io.File
import java.security.MessageDigest

/**
 * Copias enteras de canciones de la nube para que el motor las abra como un archivo (provisional hasta el streaming
 * de la 2c). Se borran las menos usadas al pasar de [maxBytes]. Si dos pedidos llegan juntos, se descarga una vez.
 */
class RemoteCache(private val dir: File, private val maxBytes: Long = 2L shl 30) {
    private val inFlight = HashMap<String, CompletableDeferred<File?>>()

    suspend fun get(key: String, ext: String, download: suspend (File) -> Unit): File? {
        val name = sha1(key) + "." + ext.filter { it.isLetterOrDigit() }.take(8)
        val target = File(dir, name)
        if (target.exists()) { target.setLastModified(System.currentTimeMillis()); return target }
        val (mine, wait) = synchronized(inFlight) {
            inFlight[name]?.let { false to it } ?: (true to CompletableDeferred<File?>().also { inFlight[name] = it })
        }
        if (!mine) return wait.await()
        var result: File? = null
        try {
            dir.mkdirs()
            download(target)
            result = target.takeIf { it.exists() }
            prune(keep = target)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            result = null
        } finally {
            synchronized(inFlight) { inFlight.remove(name) }
            wait.complete(result)
        }
        return result
    }

    private fun prune(keep: File) {
        val files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") } ?: return
        var total = files.sumOf { it.length() }
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= maxBytes) break
            if (f == keep) continue
            total -= f.length()
            f.delete()
        }
    }

    private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
