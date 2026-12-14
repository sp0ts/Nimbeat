package app.nimbeat.library.playlists

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.withTransaction
import app.nimbeat.library.Names
import app.nimbeat.library.db.LibraryDatabase
import app.nimbeat.library.db.PlaylistEntity
import app.nimbeat.library.db.PlaylistItemEntity
import app.nimbeat.library.db.PlaylistOrigin
import app.nimbeat.library.db.TrackEntity
import app.nimbeat.library.dropbox.DropboxClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Playlists unificadas (fase 6, D-54): propias o importadas de archivos (M3U/PLS/CSV) y de servicios (Spotify, Tidal).
 * Cada canción se empareja con la biblioteca (D-52, [PlaylistMatcher]); las que faltan se vuelven a intentar tras cada
 * escaneo y se pueden vincular a mano.
 */
class Playlists(
    private val context: Context,
    private val db: LibraryDatabase,
    private val scope: CoroutineScope,
    val spotify: SpotifyImport,
    val tidal: TidalImport,
) {
    private val dao = db.dao()
    private val matcher = PlaylistMatcher(dao)
    /** Una sola escritura de playlists a la vez (importar, reordenar, volver a emparejar). */
    private val lock = Mutex()

    /** Lo que está haciendo la importación, para mostrarlo. */
    data class ImportState(
        val running: Boolean = false, val name: String = "", val done: Int = 0, val total: Int = 0,
        val result: String? = null, val error: String? = null, val playlistId: Long? = null,
    )
    private val _state = MutableStateFlow(ImportState())
    val state: StateFlow<ImportState> = _state
    private var job: Job? = null

    val services: List<PlaylistService> get() = listOf(spotify, tidal)

    /** Cambia con cada login o desconexión, para refrescar la pantalla; y el último error de login. */
    private val _services = MutableStateFlow(0 to null as String?)
    val serviceEvents: StateFlow<Pair<Int, String?>> = _services

    /** La vuelta del navegador (nimbeat://spotify… o nimbeat://tidal…). */
    fun completeLogin(uri: String) {
        val service = services.firstOrNull { it.isRedirect(uri) } ?: return
        scope.launch {
            val error = runCatching { service.completeLogin(uri) }.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }
            _services.value = _services.value.first + 1 to error
        }
    }

    fun disconnect(service: PlaylistService) { service.disconnect(); _services.value = _services.value.first + 1 to null }
    fun setClientId(service: PlaylistService, id: String?) { service.clientId = id; _services.value = _services.value.first + 1 to null }

    fun all() = dao.playlists()
    fun items(id: Long) = dao.playlistItems(id)
    fun playlist(id: Long) = dao.playlistFlow(id)

    // ------------------------------------------------------------------ editar

    suspend fun create(name: String, trackIds: List<Long> = emptyList()): Long = withContext(Dispatchers.IO) {
        lock.withLock {
            val now = System.currentTimeMillis()
            val id = dao.insertPlaylist(PlaylistEntity(name = name.trim().ifEmpty { "Playlist" }, createdAt = now, updatedAt = now))
            addNow(id, trackIds)
            id
        }
    }

    fun rename(id: Long, name: String) = io { dao.renamePlaylist(id, name.trim().ifEmpty { "Playlist" }, now()) }
    fun delete(id: Long) = io { dao.deletePlaylist(id) }
    fun add(id: Long, trackIds: List<Long>) = io { addNow(id, trackIds) }
    fun remove(itemId: Long) = io {
        val it = dao.playlistItem(itemId) ?: return@io
        dao.deletePlaylistItem(itemId); dao.touchPlaylist(it.playlistId, now())
    }

    /** Mueve la canción de la posición [from] a [to] (en el orden actual). */
    fun move(id: Long, from: Int, to: Int) = io {
        val list = dao.playlistItemEntities(id).toMutableList()
        if (from !in list.indices || to !in list.indices || from == to) return@io
        list.add(to, list.removeAt(from))
        db.withTransaction { dao.updatePlaylistItems(list.mapIndexed { i, e -> e.copy(position = i) }) }
        dao.touchPlaylist(id, now())
    }

    /** Vincula a mano una canción de la playlist con una de la biblioteca. */
    fun link(itemId: Long, trackId: Long) = io {
        val item = dao.playlistItem(itemId) ?: return@io
        val t = dao.track(trackId) ?: return@io
        dao.updatePlaylistItems(listOf(item.copy(matchKey = t.matchKey, albumKey = albumKey(t), matchedBy = Match.MANUAL)))
        dao.touchPlaylist(item.playlistId, now())
    }

    private fun addNow(id: Long, trackIds: List<Long>) {
        if (trackIds.isEmpty()) return
        var pos = dao.lastPosition(id) + 1
        val now = now()
        dao.insertPlaylistItems(trackIds.mapNotNull(dao::track).map { t ->
            PlaylistItemEntity(playlistId = id, position = pos++, title = t.title, artist = t.artist, album = t.album,
                durationMs = t.durationMs, isrc = t.isrc, mbRecording = t.mbRecording, matchKey = t.matchKey,
                albumKey = albumKey(t), matchedBy = Match.MANUAL, addedAt = now)
        })
        dao.touchPlaylist(id, now)
    }

    private fun albumKey(t: TrackEntity) = dao.albumEntity(t.albumId)?.key.orEmpty()

    // ------------------------------------------------------------------ importar

    /**
     * Guarda una playlist importada y empareja sus canciones. Si ya se había importado (mismo origen y referencia), se
     * reemplaza su contenido y se conservan los vínculos hechos a mano.
     */
    suspend fun save(p: ImportedPlaylist, origin: String, onProgress: (Int) -> Unit = {}): Pair<Long, Int> = withContext(Dispatchers.IO) {
        lock.withLock {
            val now = now()
            val existing = p.ref.takeIf { it.isNotEmpty() }?.let { dao.playlistByOrigin(origin, it) }
            val manual = existing?.let { e ->
                dao.playlistItemEntities(e.id).filter { it.matchedBy == Match.MANUAL }.associateBy { Names.key(it.artist) + "|" + Names.key(it.title) }
            }.orEmpty()
            val id = existing?.id ?: dao.insertPlaylist(PlaylistEntity(name = p.name.ifBlank { "Playlist" }, origin = origin,
                originRef = p.ref, createdAt = now, updatedAt = now))
            var matched = 0
            val items = p.items.mapIndexed { i, c ->
                val keep = manual[Names.key(c.artist) + "|" + Names.key(c.title)]
                val found = if (keep == null) matcher.match(c) else null
                if (keep != null || found != null) matched++
                if (i % 20 == 0) onProgress(i)
                PlaylistItemEntity(playlistId = id, position = i, title = c.title, artist = c.artist, album = c.album,
                    durationMs = c.durationMs, isrc = c.isrc, mbRecording = c.mbRecording, path = c.path,
                    matchKey = keep?.matchKey ?: found?.track?.matchKey, albumKey = keep?.albumKey ?: found?.track?.let(::albumKey).orEmpty(),
                    matchedBy = keep?.matchedBy ?: found?.by.orEmpty(), addedAt = now)
            }
            db.withTransaction {
                if (existing != null) { dao.clearPlaylist(id); dao.renamePlaylist(id, p.name.ifBlank { existing.name }, now) }
                dao.insertPlaylistItems(items)
            }
            id to matched
        }
    }

    /** Importa en segundo plano, mostrando el avance en [state]. */
    private fun run(label: String, block: suspend () -> List<Pair<ImportedPlaylist, String>>) {
        if (job?.isActive == true) return
        job = scope.launch {
            _state.value = ImportState(running = true, name = label)
            try {
                val lists = block()
                if (lists.isEmpty()) { _state.value = ImportState(result = "No se encontraron canciones en $label."); return@launch }
                var total = 0; var matched = 0; var last: Long? = null
                lists.forEach { (p, origin) ->
                    _state.value = ImportState(running = true, name = p.name, total = p.items.size)
                    val (id, m) = save(p, origin) { done -> _state.value = ImportState(running = true, name = p.name, done = done, total = p.items.size) }
                    total += p.items.size; matched += m; last = id
                }
                val what = if (lists.size == 1) "\"${lists[0].first.name}\"" else "${lists.size} playlists"
                _state.value = ImportState(result = "Importada $what: $matched de $total canciones encontradas en tu biblioteca." +
                    (if (matched < total) " Las demás quedan para vincular a mano." else ""), playlistId = last.takeIf { lists.size == 1 })
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.value = ImportState(error = e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun clearState() { if (!_state.value.running) _state.value = ImportState() }

    /** Un archivo M3U/M3U8/PLS/CSV elegido en el teléfono. */
    fun importFile(uri: Uri) = run("el archivo") {
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment.orEmpty()
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("No se pudo leer el archivo")
        PlaylistFiles.parse(name, decode(bytes)).map { it.copy(ref = "") to origin(name) }
    }

    /** Un archivo de playlist que está en Dropbox. */
    fun importDropbox(client: DropboxClient, path: String, size: Long) = run("Dropbox") {
        val bytes = client.download(path, 0, size.coerceAtMost(8L shl 20).toInt())
        PlaylistFiles.parse(path, decode(bytes)).map { it.copy(ref = it.ref.ifEmpty { path.lowercase() }) to origin(path) }
    }

    /** Las playlists elegidas de un servicio. */
    fun importRemote(service: PlaylistService, chosen: List<RemotePlaylist>) = run(service.label) {
        chosen.map { p -> ImportedPlaylist(p.name, service.tracks(p), ref = p.id) to (if (service === spotify) PlaylistOrigin.SPOTIFY else PlaylistOrigin.TIDAL) }
    }

    /** Vuelve a intentar las canciones sin emparejar (tras un escaneo o al reagrupar la biblioteca). */
    fun rematch() = scope.launch {
        lock.withLock {
            val changed = dao.unmatchedItems().mapNotNull { it ->
                val f = matcher.match(Candidate(it.title, it.artist, it.album, it.durationMs, it.isrc, it.mbRecording, it.path)) ?: return@mapNotNull null
                if (f.track.matchKey == it.matchKey) null else it.copy(matchKey = f.track.matchKey, albumKey = albumKey(f.track), matchedBy = f.by)
            }
            if (changed.isNotEmpty()) dao.updatePlaylistItems(changed)
        }
    }

    private fun origin(name: String) = when (name.substringAfterLast('.').lowercase()) {
        "pls" -> PlaylistOrigin.PLS
        "csv" -> PlaylistOrigin.CSV
        else -> PlaylistOrigin.M3U
    }

    private fun io(block: suspend () -> Unit) = scope.launch { lock.withLock { block() } }
    private fun now() = System.currentTimeMillis()

    companion object {
        /** UTF-8 si es válido (los M3U8 y CSV lo son); si no, Windows-1252 (M3U viejos de Windows). */
        fun decode(bytes: ByteArray): String = try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1252"))
        }
    }
}
