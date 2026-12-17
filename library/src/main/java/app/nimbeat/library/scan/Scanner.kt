package app.nimbeat.library.scan

import app.nimbeat.library.tr

import app.nimbeat.library.ArtStore
import app.nimbeat.library.Librarian
import app.nimbeat.library.PathTags
import app.nimbeat.library.db.Cover
import app.nimbeat.library.db.InstanceEntity
import app.nimbeat.library.db.Organize
import app.nimbeat.library.db.LibraryDatabase
import app.nimbeat.library.tags.AudioTagReader
import app.nimbeat.library.tags.TagResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.IOException

/** Qué hace el escaneo de una fuente, para el progreso en pantalla. */
data class ScanState(val phase: Phase, val done: Int = 0, val total: Int = 0, val detail: String = "") {
    enum class Phase { LISTING, READING, DONE, CANCELLED, ERROR }
    val running: Boolean get() = phase == Phase.LISTING || phase == Phase.READING
}

/**
 * Escaneo incremental (D-42): lista la fuente, compara con lo guardado y solo lee las etiquetas de lo nuevo o
 * cambiado. Lee varias carpetas a la vez y guarda cada una, en orden, en su transacción: si se cancela o se cierra la app,
 * lo hecho queda y la próxima vez sigue desde ahí.
 */
class Scanner(private val db: LibraryDatabase, private val art: ArtStore, mergeDuplicates: () -> Boolean = { true }) {
    private val dao = db.dao()
    private val librarian = Librarian(dao, mergeDuplicates)

    /** Errores de la fuente que detienen el escaneo (sin conexión, sin permiso). Un archivo ilegible no detiene nada. */
    class SourceFailure(message: String, cause: Throwable? = null) : IOException(message, cause)

    suspend fun scan(sourceId: Long, source: LibrarySource, report: (ScanState) -> Unit) {
        report(ScanState(ScanState.Phase.LISTING))
        val listing = source.list { report(ScanState(ScanState.Phase.LISTING, it)) }
        val known = dao.revs(sourceId).associate { it.location to it.rev }
        val present = listing.audio.associateBy { it.location }
        val removed = known.keys - present.keys
        val pending = listing.audio.filter { known[it.location] != it.rev }
        val imagesByFolder = listing.images.groupBy { it.folder }

        // Carpetas que solo perdieron archivos: se vuelve a decidir el artista de sus álbumes.
        val shrunk = HashSet<String>()
        if (removed.isNotEmpty()) db.runInTransaction {
            removed.chunked(500).forEach { chunk ->
                chunk.mapNotNullTo(shrunk) { dao.instance(sourceId, it)?.folder }
                dao.deleteInstances(sourceId, chunk)
            }
        }

        val options = dao.source(sourceId)
        val byFolders = options?.organizeBy == Organize.FOLDERS
        val embeddedFirst = options?.coverFrom == Cover.EMBEDDED

        // Por carpetas (D-122): lo nuevo entra ya con los datos de la ruta, así la biblioteca aparece con el listado.
        // Su revisión queda vacía: la lectura de etiquetas que sigue la completa (y si se corta, se retoma).
        val fresh = pending.filter { known[it.location] == null }
        if (byFolders && fresh.isNotEmpty()) {
            val now = System.currentTimeMillis()
            for ((folder, files) in fresh.groupBy { it.folder }) db.runInTransaction {
                files.forEach { dao.insertInstance(instanceOf(sourceId, it, null, now).copy(rev = "")) }
                librarian.attachFolder(dao.folderInstances(sourceId, folder))
            }
            report(ScanState(ScanState.Phase.READING, 0, pending.size, "La biblioteca ya está armada con las carpetas"))
        }

        val total = pending.size
        var done = 0
        val started = System.currentTimeMillis()
        report(ScanState(ScanState.Phase.READING, 0, total))
        val byFolder = pending.groupBy { it.folder }.toSortedMap()
        // Un solo límite de lecturas simultáneas para todo el escaneo: en la nube cada lectura es sobre todo espera,
        // así que se leen varias carpetas a la vez en vez de esperar que termine cada álbum (D-42).
        val gate = Semaphore(source.concurrency)
        var sinceCleanup = 0
        coroutineScope {
            val ahead = Channel<Deferred<FolderRead>>(FOLDERS_AHEAD)
            launch {
                for ((folder, files) in byFolder) {
                    ahead.send(async { readFolder(sourceId, source, gate, folder, files, imagesByFolder[folder].orEmpty(), embeddedFirst) })
                }
                ahead.close()
            }
            // Se guardan en orden, cada carpeta en su transacción.
            for (next in ahead) {
                val r = next.await()
                commit(sourceId, r)
                shrunk -= r.folder
                done += r.results.size
                report(ScanState(ScanState.Phase.READING, done, total, r.folder))
                if (++sinceCleanup >= 25) { sinceCleanup = 0; db.runInTransaction { librarian.cleanup() } }
            }
        }
        db.runInTransaction {
            shrunk.forEach { librarian.attachFolder(dao.folderInstances(sourceId, it)) }
            librarian.cleanup()
        }
        dao.source(sourceId)?.let { dao.updateSource(it.copy(lastScanAt = System.currentTimeMillis(), lastError = null)) }
        val seconds = (System.currentTimeMillis() - started) / 1000
        val time = if (total == 0) "" else if (seconds >= 60) " en ${seconds / 60} min ${seconds % 60} s" else " en $seconds s"
        val stats = source.stats()?.let { " · $it" }.orEmpty()
        report(ScanState(ScanState.Phase.DONE, done, total, "${listing.audio.size} archivos$time$stats"))
    }

    private class FolderRead(val folder: String, val results: List<Pair<SourceFile, TagResult?>>, val coverPath: String?)

    /**
     * Las etiquetas de una carpeta y su portada (D-122): la imagen de la carpeta o la incrustada en la primera canción,
     * según la fuente; si falta la preferida, la otra.
     */
    private suspend fun readFolder(
        sourceId: Long, source: LibrarySource, gate: Semaphore, folder: String, files: List<SourceFile>, images: List<SourceFile>,
        embeddedFirst: Boolean,
    ): FolderRead = coroutineScope {
        val cover = bestCover(images)
        val wantPicture = (embeddedFirst || cover == null) && dao.folderHasArt(sourceId, folder) == 0
        // Con la imagen de la carpeta preferida se baja en paralelo; con la incrustada, solo si la canción no trae.
        val coverBytes = if (!embeddedFirst) cover?.let { c -> async { gate.withPermit { source.image(c, MAX_COVER) } } } else null
        val results = files.sortedBy { it.path }.mapIndexed { n, f ->
            async { gate.withPermit { f to read(source, f, wantPicture && n == 0) } }
        }.awaitAll()
        val embedded = results.firstNotNullOfOrNull { it.second?.picture }
        val bytes = if (embeddedFirst) embedded ?: cover?.let { c -> gate.withPermit { source.image(c, MAX_COVER) } }
            else coverBytes?.await() ?: embedded
        FolderRead(folder, results, bytes?.let { runCatching { art.save(it) }.getOrNull() })
    }

    /**
     * Cambió la portada preferida de la fuente (D-122): una lectura por álbum, sin volver a leer etiquetas. Si la
     * preferida no existe en una carpeta, el álbum conserva la que tenía.
     */
    suspend fun refreshCovers(sourceId: Long, source: LibrarySource, report: (ScanState) -> Unit) {
        report(ScanState(ScanState.Phase.LISTING, detail = "Portadas"))
        val listing = source.list { report(ScanState(ScanState.Phase.LISTING, it, detail = "Portadas")) }
        val embeddedFirst = dao.source(sourceId)?.coverFrom == Cover.EMBEDDED
        val images = listing.images.groupBy { it.folder }
        val folders = listing.audio.groupBy { it.folder }.toSortedMap()
        val gate = Semaphore(source.concurrency)
        var done = 0
        coroutineScope {
            folders.entries.chunked(source.concurrency * 2).forEach { batch ->
                batch.map { (folder, files) ->
                    async {
                        val first = files.minBy { it.path }
                        val cover = bestCover(images[folder].orEmpty())
                        val bytes = gate.withPermit {
                            if (embeddedFirst) read(source, first, true)?.picture
                            else cover?.let { source.image(it, MAX_COVER) }
                        }
                        folder to bytes?.let { runCatching { art.save(it) }.getOrNull() }
                    }
                }.awaitAll().forEach { (folder, path) ->
                    if (path != null) db.runInTransaction { dao.folderAlbums(sourceId, folder).forEach { dao.setAlbumArt(it, path) } }
                    done++
                }
                report(ScanState(ScanState.Phase.READING, done, folders.size, "Portadas"))
            }
        }
        report(ScanState(ScanState.Phase.DONE, done, folders.size, tr("Portadas actualizadas: ${folders.size} carpetas", "Covers updated: ${folders.size} folders")))
    }

    private fun commit(sourceId: Long, r: FolderRead) {
        val now = System.currentTimeMillis()
        db.runInTransaction {
            for ((f, t) in r.results) {
                val fresh = instanceOf(sourceId, f, t, now)
                val old = dao.instance(sourceId, f.location)
                if (old == null) dao.insertInstance(fresh) else dao.updateInstance(fresh.copy(id = old.id, trackId = old.trackId))
            }
            val all = dao.folderInstances(sourceId, r.folder)
            librarian.attachFolder(all)
            if (r.coverPath != null) all.mapNotNull { dao.instance(sourceId, it.location)?.trackId }.toSet().let { ids ->
                dao.tracks(ids.toList()).map { it.albumId }.toSet().forEach { if (dao.artOf(it) == null) dao.setAlbumArt(it, r.coverPath) }
            }
        }
    }

    private suspend fun read(source: LibrarySource, f: SourceFile, wantPicture: Boolean): TagResult? =
        try {
            source.open(f) { AudioTagReader.read(it, wantPicture) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SourceFailure) {
            throw e
        } catch (e: Exception) {
            null   // archivo que el lector no entiende: quedan los datos de la ruta
        }

    private fun instanceOf(sourceId: Long, f: SourceFile, r: TagResult?, now: Long): InstanceEntity {
        val t = r?.tags
        val p = PathTags.parse(f.path)
        val hasText = t != null && (t.title.isNotBlank() || t.artist.isNotBlank() || t.album.isNotBlank())
        val ext = f.extension
        val format = when {
            ext == "m4a" || ext == "mp4" -> if ((t?.bitDepth ?: 0) > 0) "ALAC" else "AAC"
            ext == "oga" -> "OGG"
            ext == "aif" || ext == "aifc" -> "AIFF"
            else -> ext.uppercase()
        }
        return InstanceEntity(
            sourceId = sourceId, location = f.location, uri = f.uri, path = f.path, folder = f.folder, rev = f.rev, size = f.size,
            format = format,
            title = t?.title?.takeIf { it.isNotBlank() } ?: p.title,
            artist = t?.artist?.takeIf { it.isNotBlank() } ?: p.artist,
            album = t?.album?.takeIf { it.isNotBlank() } ?: p.album,
            albumArtist = t?.albumArtist.orEmpty(),
            genre = t?.genre.orEmpty(), year = t?.year ?: 0,
            disc = t?.disc?.takeIf { it > 0 } ?: p.disc, number = t?.track?.takeIf { it > 0 } ?: p.track,
            durationMs = t?.durationMs ?: 0, sampleRate = t?.sampleRate ?: 0, bitDepth = t?.bitDepth ?: 0,
            channels = t?.channels ?: 0, bitrateKbps = t?.bitrateKbps ?: 0,
            isrc = t?.isrc.orEmpty(), mbRecording = t?.mbRecording.orEmpty(),
            fromPath = !hasText, scannedAt = now,
        )
    }

    companion object {
        private const val MAX_COVER = 12 shl 20
        /** Carpetas leídas por delante de la que se está guardando (acota la memoria). */
        private const val FOLDERS_AHEAD = 12
        private val COVER_NAMES = listOf("cover", "folder", "front", "albumart", "album", "art")

        /** La imagen que la carpeta usa como portada: un nombre conocido, o la única imagen que haya (del mod). */
        fun bestCover(images: List<SourceFile>): SourceFile? {
            if (images.isEmpty()) return null
            val byName = images.associateBy { it.name.substringBeforeLast('.').lowercase() }
            COVER_NAMES.forEach { name -> byName[name]?.let { return it } }
            images.firstOrNull { i -> COVER_NAMES.any { i.name.lowercase().startsWith(it) } }?.let { return it }
            return images.singleOrNull()
        }
    }
}
