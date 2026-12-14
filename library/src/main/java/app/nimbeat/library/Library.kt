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
import app.nimbeat.library.dropbox.DropboxAccount
import app.nimbeat.library.dropbox.DropboxConnector
import app.nimbeat.library.dropbox.DropboxFolderListing
import app.nimbeat.library.dropbox.DropboxSource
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
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** Lo necesario para reproducir una canción de la biblioteca: la copia elegida y sus datos para mostrar. */
data class Playable(
    val trackId: Long, val uri: String, val title: String, val artist: String, val album: String,
    val artPath: String?, val durationMs: Long, val folder: String,
)

/**
 * Biblioteca de Nimbeat (fase 2): las fuentes, el índice (Room, D-50) y los escaneos. Vive con el proceso.
 */
class Library(
    private val context: Context,
    dropboxAppKey: String,
    credentials: Credentials = KeystoreCredentials(context),
) {
    val db = LibraryDatabase.open(context)
    val dao = db.dao()
    private val art = ArtStore(context)
    private val http = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    val dropbox = DropboxConnector(context, dropboxAppKey, credentials, http)
    private val remote = RemoteCache(File(context.cacheDir, "remote"))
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

    /** La vuelta del navegador tras el login de Dropbox. */
    fun completeDropboxLogin(uri: Uri) { scope.launch { dropbox.complete(uri) } }

    /** Para elegir la carpeta de música: las subcarpetas de [path] ("" es todo Dropbox). */
    suspend fun dropboxFolders(accountId: String, path: String): DropboxFolderListing =
        dropbox.client(accountId).folder(path) { it.substringAfterLast('.', "") in LibrarySource.AUDIO }

    /** Agrega (o reconecta) una carpeta de Dropbox y la escanea. */
    fun addDropbox(account: DropboxAccount, root: String) {
        val path = DropboxSource.normalizeRoot(root)
        dropbox.reset()
        scope.launch {
            val existing = dao.sources().firstOrNull { it.kind == SourceKind.DROPBOX && it.account == account.accountId && it.root.equals(path, true) }
            val id = existing?.id ?: dao.insertSource(SourceEntity(
                kind = SourceKind.DROPBOX, name = account.displayName.ifBlank { "Dropbox" } + " · " + path.ifEmpty { "/" },
                root = path, account = account.accountId,
            ))
            existing?.let { dao.updateSource(it.copy(lastError = null)) }
            scan(id)
        }
    }

    /** Se cerró el selector de carpeta sin elegir: si la cuenta no tiene carpetas, su token no se guarda. */
    fun cancelDropbox(accountId: String) {
        dropbox.reset()
        scope.launch { if (dao.sources().none { it.kind == SourceKind.DROPBOX && it.account == accountId }) dropbox.forget(accountId) }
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
        if (s?.kind == SourceKind.DROPBOX) {
            dropboxListing(sourceId).delete()
            // el token se borra cuando ya ninguna carpeta usa esa cuenta
            if (dao.sources().none { it.kind == SourceKind.DROPBOX && it.account == s.account }) dropbox.forget(s.account)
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
        val kinds = dao.sources().associate { it.id to it.kind }
        // a igual calidad, la del teléfono: no hay que descargar nada
        val order = quality.thenBy { kinds[it.sourceId] == SourceKind.LOCAL }
        tracks.mapNotNull { t ->
            val best = dao.instancesOf(t.id).filter { kinds[it.sourceId] != null }.maxWithOrNull(order) ?: return@mapNotNull null
            Playable(t.id, best.uri, t.title, t.artist, t.album, dao.artOf(t.albumId), t.durationMs, best.folder)
        }
    }

    private val quality = compareBy<InstanceEntity>({ it.format in LOSSLESS }, { it.sampleRate.toLong() * maxOf(it.bitDepth, 1) }, { it.bitrateKbps })

    /**
     * Lo que el motor puede abrir para una copia: la misma URI si está en el teléfono; si está en la nube, una copia
     * entera en la caché, descargada ahora si hace falta. Provisional hasta el streaming de la 2c. Null si no se pudo.
     */
    suspend fun openable(uri: Uri): Uri? {
        if (uri.scheme != DropboxSource.SCHEME) return uri
        val sourceId = uri.authority?.toLongOrNull() ?: return null
        val id = uri.pathSegments.firstOrNull() ?: return null
        return withContext(Dispatchers.IO) {
            val s = dao.source(sourceId) ?: return@withContext null
            val inst = dao.instance(sourceId, id) ?: return@withContext null
            val ext = inst.path.substringAfterLast('.', "bin").lowercase()
            remote.get("$sourceId|$id|${inst.rev}", ext) { target -> dropbox.client(s.account).downloadTo(id, target) }?.let(Uri::fromFile)
        }
    }

    private fun dropboxListing(sourceId: Long) = File(context.filesDir, "dropbox/$sourceId.list")

    private fun sourceOf(s: SourceEntity): LibrarySource = when (s.kind) {
        SourceKind.LOCAL -> LocalFolderSource(context, Uri.parse(s.root))
        SourceKind.DROPBOX -> {
            if (!dropbox.hasLogin(s.account)) throw Scanner.SourceFailure(DropboxSource.RECONNECT)
            DropboxSource(s.id, s.root, dropbox.client(s.account), dropboxListing(s.id))
        }
        else -> error("Fuente ${s.kind} todavía no disponible")
    }

    private fun folderName(tree: Uri): String =
        DocumentsContract.getTreeDocumentId(tree).substringAfterLast(':').substringAfterLast('/').ifBlank { "Teléfono" }

    companion object {
        fun ftsQuery(text: String): String = Names.key(text).split(' ').filter { it.isNotEmpty() }.joinToString(" ") { "$it*" }
        private val LOSSLESS = setOf("FLAC", "WAV", "W64", "AIFF", "ALAC", "APE", "WV", "TTA", "DSF", "DFF")
    }
}
