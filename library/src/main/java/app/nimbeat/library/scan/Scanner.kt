package app.nimbeat.library.scan

import app.nimbeat.library.ArtStore
import app.nimbeat.library.Librarian
import app.nimbeat.library.PathTags
import app.nimbeat.library.db.InstanceEntity
import app.nimbeat.library.db.LibraryDatabase
import app.nimbeat.library.tags.AudioTagReader
import app.nimbeat.library.tags.TagResult
import kotlinx.coroutines.CancellationException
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
 * cambiado. Trabaja carpeta por carpeta y guarda cada una en su transacción: si se cancela o se cierra la app,
 * lo hecho queda y la próxima vez sigue desde ahí.
 */
class Scanner(private val db: LibraryDatabase, private val art: ArtStore) {
    private val dao = db.dao()
    private val librarian = Librarian(dao)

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

        val total = pending.size
        var done = 0
        report(ScanState(ScanState.Phase.READING, 0, total))
        val byFolder = pending.groupBy { it.folder }.toSortedMap()
        val gate = Semaphore(source.concurrency)
        var sinceCleanup = 0
        for ((folder, files) in byFolder) {
            val cover = bestCover(imagesByFolder[folder].orEmpty())
            val wantPicture = cover == null && dao.folderHasArt(sourceId, folder) == 0
            val results = coroutineScope {
                files.sortedBy { it.path }.mapIndexed { n, f ->
                    async { gate.withPermit { f to read(source, f, wantPicture && n == 0) } }
                }.awaitAll()
            }
            val coverBytes = cover?.let { source.image(it, MAX_COVER) } ?: results.firstNotNullOfOrNull { it.second?.picture }
            val coverPath = coverBytes?.let { runCatching { art.save(it) }.getOrNull() }
            val now = System.currentTimeMillis()
            db.runInTransaction {
                for ((f, r) in results) {
                    val fresh = instanceOf(sourceId, f, r, now)
                    val old = dao.instance(sourceId, f.location)
                    if (old == null) dao.insertInstance(fresh) else dao.updateInstance(fresh.copy(id = old.id, trackId = old.trackId))
                }
                val all = dao.folderInstances(sourceId, folder)
                librarian.attachFolder(all)
                if (coverPath != null) all.mapNotNull { dao.instance(sourceId, it.location)?.trackId }.toSet().let { ids ->
                    dao.tracks(ids.toList()).map { it.albumId }.toSet().forEach { if (dao.artOf(it) == null) dao.setAlbumArt(it, coverPath) }
                }
            }
            shrunk -= folder
            done += files.size
            report(ScanState(ScanState.Phase.READING, done, total, folder))
            if (++sinceCleanup >= 25) { sinceCleanup = 0; db.runInTransaction { librarian.cleanup() } }
        }
        db.runInTransaction {
            shrunk.forEach { librarian.attachFolder(dao.folderInstances(sourceId, it)) }
            librarian.cleanup()
        }
        dao.source(sourceId)?.let { dao.updateSource(it.copy(lastScanAt = System.currentTimeMillis(), lastError = null)) }
        report(ScanState(ScanState.Phase.DONE, done, total, "${listing.audio.size} archivos"))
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
