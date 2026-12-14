package app.nimbeat.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import app.nimbeat.library.db.InstanceEntity
import app.nimbeat.library.db.LibraryDatabase
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.TrackEntity
import app.nimbeat.library.scan.LibrarySource
import app.nimbeat.library.scan.LocalFolderSource
import app.nimbeat.library.scan.ScanState
import app.nimbeat.library.scan.Scanner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lo necesario para reproducir una canción de la biblioteca: la copia elegida y sus datos para mostrar. */
data class Playable(
    val trackId: Long, val uri: String, val title: String, val artist: String, val album: String,
    val artPath: String?, val durationMs: Long, val folder: String,
)

/**
 * Biblioteca de Nimbeat (fase 2): las fuentes, el índice (Room, D-50) y los escaneos. Vive con el proceso.
 */
class Library(private val context: Context) {
    val db = LibraryDatabase.open(context)
    val dao = db.dao()
    private val art = ArtStore(context)
    private val scanner = Scanner(db, art)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = HashMap<Long, Job>()

    private val _scans = MutableStateFlow<Map<Long, ScanState>>(emptyMap())
    /** Progreso de cada fuente (la última pasada, mientras la app siga abierta). */
    val scans: StateFlow<Map<Long, ScanState>> = _scans

    /** Agrega una carpeta del teléfono (con permiso permanente) y la escanea. */
    fun addLocalFolder(tree: Uri) {
        context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        scope.launch {
            val existing = dao.sources().firstOrNull { it.kind == SourceKind.LOCAL && it.root == tree.toString() }
            val id = existing?.id ?: dao.insertSource(SourceEntity(kind = SourceKind.LOCAL, name = folderName(tree), root = tree.toString()))
            scan(id)
        }
    }

    fun scan(sourceId: Long) {
        synchronized(jobs) {
            if (jobs[sourceId]?.isActive == true) return
            jobs[sourceId] = scope.launch {
                val s = dao.source(sourceId) ?: return@launch
                val report: (ScanState) -> Unit = { st -> _scans.update { it + (sourceId to st) } }
                try {
                    scanner.scan(sourceId, sourceOf(s), report)
                } catch (e: CancellationException) {
                    report(ScanState(ScanState.Phase.CANCELLED, detail = "Cancelado: lo leído queda guardado"))
                    throw e
                } catch (e: Exception) {
                    val text = e.message ?: e.javaClass.simpleName
                    dao.updateSource(s.copy(lastError = text))
                    report(ScanState(ScanState.Phase.ERROR, detail = text))
                } finally {
                    synchronized(jobs) { jobs.remove(sourceId) }
                    if (synchronized(jobs) { jobs.isEmpty() }) runCatching { art.prune(dao.artPaths()) }
                }
            }
        }
    }

    fun scanAll() = scope.launch { dao.sources().forEach { scan(it.id) } }

    fun cancel(sourceId: Long) { synchronized(jobs) { jobs[sourceId] }?.cancel() }

    /** Quita la fuente y todo lo que venía de ella (no toca los archivos). */
    fun remove(sourceId: Long) = scope.launch {
        synchronized(jobs) { jobs[sourceId] }?.let { it.cancel(); it.join() }
        val s = dao.source(sourceId)
        db.runInTransaction {
            dao.deleteSource(sourceId)
            Librarian(dao).cleanup()
        }
        if (s?.kind == SourceKind.LOCAL) runCatching {
            context.contentResolver.releasePersistableUriPermission(Uri.parse(s.root), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        _scans.update { it - sourceId }
        art.prune(dao.artPaths())
    }

    /** Búsqueda por palabras (prefijos): "beat abb" encuentra "Abbey Road" de The Beatles. */
    fun search(text: String) = dao.search(ftsQuery(text))

    /**
     * Las canciones listas para reproducir, cada una con su mejor copia (D-53): por ahora la de mayor calidad
     * entre las fuentes que se pueden abrir. Las descargas y la velocidad de la fuente llegan en la 2c.
     */
    suspend fun playables(tracks: List<TrackEntity>): List<Playable> = withContext(Dispatchers.IO) {
        val playableKinds = setOf(SourceKind.LOCAL)
        val kinds = dao.sources().associate { it.id to it.kind }
        tracks.mapNotNull { t ->
            val best = dao.instancesOf(t.id).filter { kinds[it.sourceId] in playableKinds }.maxWithOrNull(quality) ?: return@mapNotNull null
            Playable(t.id, best.uri, t.title, t.artist, t.album, dao.artOf(t.albumId), t.durationMs, best.folder)
        }
    }

    private val quality = compareBy<InstanceEntity>({ it.format in LOSSLESS }, { it.sampleRate.toLong() * maxOf(it.bitDepth, 1) }, { it.bitrateKbps })

    private fun sourceOf(s: SourceEntity): LibrarySource = when (s.kind) {
        SourceKind.LOCAL -> LocalFolderSource(context, Uri.parse(s.root))
        else -> error("Fuente ${s.kind} todavía no disponible")
    }

    private fun folderName(tree: Uri): String =
        DocumentsContract.getTreeDocumentId(tree).substringAfterLast(':').substringAfterLast('/').ifBlank { "Teléfono" }

    companion object {
        fun ftsQuery(text: String): String = Names.key(text).split(' ').filter { it.isNotEmpty() }.joinToString(" ") { "$it*" }
        private val LOSSLESS = setOf("FLAC", "WAV", "W64", "AIFF", "ALAC", "APE", "WV", "TTA", "DSF", "DFF")
    }
}
