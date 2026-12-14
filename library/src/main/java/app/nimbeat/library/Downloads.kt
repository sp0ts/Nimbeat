package app.nimbeat.library

import app.nimbeat.library.db.InstanceEntity
import app.nimbeat.library.db.LibraryDao
import app.nimbeat.library.db.OfflineEntity
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.TrackEntity
import app.nimbeat.library.stream.StreamCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest

/** Cómo va la cola de descargas (mientras la app esté abierta). */
data class DownloadState(val queued: Int = 0, val done: Int = 0, val failed: Int = 0, val current: String = "", val lastError: String? = null) {
    val active: Boolean get() = queued > 0
}

/**
 * Descargas para escuchar sin conexión (D-47): copias enteras en el almacenamiento de la app, que no se borran
 * solas (a diferencia de la caché de streaming). Se baja la mejor copia de la nube de cada canción; si la canción ya
 * está en el teléfono, no hace falta. Dos a la vez, sin frenar la reproducción.
 */
class Downloads(
    private val dao: LibraryDao,
    private val dir: File,
    private val cache: StreamCache,
    private val scope: CoroutineScope,
    /** Cómo bajar el archivo de una instancia de esa fuente a [target], o null si la fuente no es de la nube. */
    private val downloader: (SourceEntity) -> (suspend (InstanceEntity, File) -> Unit)?,
) {
    private val queue = Channel<Long>(Channel.UNLIMITED)
    private val pending = HashSet<Long>()
    private val _state = MutableStateFlow(DownloadState())
    val state: StateFlow<DownloadState> = _state

    init {
        dir.mkdirs()
        repeat(WORKERS) { scope.launch { for (id in queue) work(id) } }
    }

    /** Pone en la cola las canciones que todavía no se pueden escuchar sin conexión. */
    fun enqueue(tracks: List<TrackEntity>) = scope.launch {
        val sources = dao.sources().associateBy { it.id }
        for (t in tracks) {
            val instances = dao.instancesOf(t.id).filter { sources[it.sourceId] != null }
            if (instances.any { sources[it.sourceId]!!.kind == SourceKind.LOCAL }) continue   // ya está en el teléfono
            val valid = dao.offlineOf(instances.map { it.id }).filter { o -> instances.any { it.id == o.instanceId && it.rev == o.rev } && File(o.path).exists() }
            if (valid.isNotEmpty()) continue
            val best = instances.filter { downloader(sources[it.sourceId]!!) != null }.maxWithOrNull(Library.QUALITY) ?: continue
            val added = synchronized(pending) { pending.add(best.id) }
            if (added) {
                _state.update { it.copy(queued = it.queued + 1) }
                queue.send(best.id)
            }
        }
    }

    private suspend fun work(instanceId: Long) {
        try {
            val inst = dao.instanceById(instanceId) ?: return
            val source = dao.source(inst.sourceId) ?: return
            val get = downloader(source) ?: return
            _state.update { it.copy(current = inst.title.ifBlank { inst.path.substringAfterLast('/') }) }
            val ext = inst.path.substringAfterLast('.', "bin").lowercase()
            val target = File(dir, sha1("${inst.sourceId}|${inst.location}") + "." + ext.filter { it.isLetterOrDigit() }.take(8))
            // si ya se escuchó entera, se copia de la caché de streaming sin volver a la red
            val cached = cache.complete(Library.streamKey(inst), ext)
            if (cached != null) {
                val tmp = File(target.path + ".part")
                cached.copyTo(tmp, overwrite = true)
                if (!tmp.renameTo(target)) error("No se pudo guardar ${target.name}")
            } else {
                get(inst, target)
            }
            dao.insertOffline(OfflineEntity(inst.id, target.path, inst.rev, target.length(), System.currentTimeMillis()))
            _state.update { it.copy(done = it.done + 1) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(failed = it.failed + 1, lastError = e.message ?: e.javaClass.simpleName) }
        } finally {
            synchronized(pending) { pending.remove(instanceId) }
            _state.update { val q = it.queued - 1; if (q <= 0) it.copy(queued = 0, current = "") else it.copy(queued = q) }
        }
    }

    /** Quita las copias descargadas de esas canciones (el original en la nube no se toca). */
    fun remove(tracks: List<TrackEntity>) = scope.launch {
        for (t in tracks) {
            val ids = dao.instancesOf(t.id).map { it.id }
            for (o in dao.offlineOf(ids)) {
                File(o.path).delete()
                dao.deleteOffline(o.instanceId)
            }
        }
    }

    /** Borra archivos que ya no corresponden a ninguna descarga (por ejemplo, de una fuente que se quitó). */
    fun cleanup() {
        if (_state.value.active) return   // una descarga en curso todavía no está en la base
        val used = dao.offlinePaths().toHashSet()
        dir.listFiles()?.forEach { if (it.path !in used) it.delete() }
    }

    private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object { const val WORKERS = 2 }
}
