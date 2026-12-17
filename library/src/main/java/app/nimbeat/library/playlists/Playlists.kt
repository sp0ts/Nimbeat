package app.nimbeat.library.playlists

import app.nimbeat.library.tr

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
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Playlists unificadas (fase 6, D-54, D-131): propias, de archivos (M3U/PLS) o importadas por enlace de Spotify,
 * Apple Music o Tidal (sin cuenta ni API: se lee la página pública, [LinkReader]). Cada canción se empareja con la
 * biblioteca (D-52, [PlaylistMatcher]); las que faltan se vuelven a intentar tras cada escaneo y se pueden vincular a
 * mano. Toda playlist se puede editar; las de enlace además se actualizan y el usuario elige qué hacer con las quitadas.
 */
class Playlists(
    private val context: Context,
    private val db: LibraryDatabase,
    private val scope: CoroutineScope,
    private val reader: LinkReader,
) {
    private val dao = db.dao()
    private val matcher = PlaylistMatcher(dao)
    /** Una sola escritura de playlists a la vez (importar, reordenar, volver a emparejar). */
    private val lock = Mutex()

    /** Lo que está haciendo la importación, para mostrarlo. */
    data class ImportState(
        val running: Boolean = false,
        val name: String = "",
        /** [PlaylistOrigin] del enlace que se está leyendo (vacío en archivos). */
        val origin: String = "",
        val done: Int = 0,
        val total: Int = 0,
        /** Al terminar: cuántas se encontraron en la biblioteca de cuántas. */
        val matched: Int = 0,
        val imported: Int = 0,
        /** El servicio tiene más canciones que las que mostró su página. */
        val remoteTotal: Int? = null,
        val result: String? = null,
        val error: String? = null,
        val playlistId: Long? = null,
        /** El enlace ya se había importado: se ofrece actualizar esa playlist. */
        val existingId: Long? = null,
    )
    private val _state = MutableStateFlow(ImportState())
    val state: StateFlow<ImportState> = _state
    private var job: Job? = null

    fun all() = dao.playlists()
    fun items(id: Long) = dao.playlistItems(id)
    fun playlist(id: Long) = dao.playlistFlow(id)

    // ------------------------------------------------------------------ editar

    suspend fun create(name: String, trackIds: List<Long> = emptyList(), description: String = ""): Long = withContext(Dispatchers.IO) {
        lock.withLock {
            val now = System.currentTimeMillis()
            val id = dao.insertPlaylist(PlaylistEntity(name = name.trim().ifEmpty { "Playlist" }, description = description.trim(),
                createdAt = now, updatedAt = now))
            addNow(id, trackIds)
            id
        }
    }

    fun rename(id: Long, name: String) = io { dao.renamePlaylist(id, name.trim().ifEmpty { "Playlist" }, now()) }

    /** Nombre y descripción a la vez (pantalla Editar). */
    fun describe(id: Long, name: String, description: String) = io {
        val p = dao.playlist(id) ?: return@io
        dao.updatePlaylist(p.copy(name = name.trim().ifEmpty { p.name }, description = description.trim(), updatedAt = now()))
    }

    /** Una imagen propia para la playlist (se copia a la app); null vuelve al mosaico de portadas. */
    fun setImage(id: Long, uri: Uri?) = io {
        val p = dao.playlist(id) ?: return@io
        val path = uri?.let { u ->
            val dir = File(context.filesDir, "playlist_art").apply { mkdirs() }
            val f = File(dir, "$id-${now()}.img")
            context.contentResolver.openInputStream(u)?.use { input -> f.outputStream().use { input.copyTo(it) } } ?: return@io
            f.absolutePath
        }
        p.imagePath?.let { File(it).delete() }
        dao.updatePlaylist(p.copy(imagePath = path, updatedAt = now()))
    }

    fun delete(id: Long) = io { dao.playlist(id)?.imagePath?.let { File(it).delete() }; dao.deletePlaylist(id) }
    fun add(id: Long, trackIds: List<Long>) = io { addNow(id, trackIds) }
    fun remove(itemId: Long) = io {
        val it = dao.playlistItem(itemId) ?: return@io
        dao.deletePlaylistItem(itemId); dao.touchPlaylist(it.playlistId, now())
    }

    /** Quita una canción y devuelve lo necesario para deshacerlo con [restore]. */
    suspend fun removeForUndo(itemId: Long): PlaylistItemEntity? = withContext(Dispatchers.IO) {
        lock.withLock {
            val it = dao.playlistItem(itemId) ?: return@withLock null
            dao.deletePlaylistItem(itemId); dao.touchPlaylist(it.playlistId, now())
            it
        }
    }

    /** Vuelve a poner una canción quitada, en su lugar. */
    fun restore(item: PlaylistItemEntity) = io {
        if (dao.playlist(item.playlistId) == null) return@io
        val list = dao.playlistItemEntities(item.playlistId).toMutableList()
        list.add(item.position.coerceIn(0, list.size), item)
        db.withTransaction {
            dao.insertPlaylistItems(listOf(item))
            dao.updatePlaylistItems(dao.playlistItemEntities(item.playlistId).let { now ->
                val byId = now.associateBy { it.id }
                list.mapIndexedNotNull { i, e -> byId[e.id]?.copy(position = i) }
            })
        }
        dao.touchPlaylist(item.playlistId, now())
    }

    /** Deja las canciones en el orden de [itemIds] (al soltar tras arrastrar). */
    fun reorder(id: Long, itemIds: List<Long>) = io {
        val list = dao.playlistItemEntities(id)
        val rank = itemIds.withIndex().associate { it.value to it.index }
        val sorted = list.sortedWith(compareBy({ rank[it.id] ?: Int.MAX_VALUE }, { it.position }))
        db.withTransaction { dao.updatePlaylistItems(sorted.mapIndexed { i, e -> e.copy(position = i) }) }
        dao.touchPlaylist(id, now())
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
        if (dao.playlist(id)?.origin?.let(PlaylistOrigin::readOnly) == true) return   // las de Tidal se duplican para editarlas
        var pos = dao.lastPosition(id) + 1
        val now = now()
        dao.insertPlaylistItems(trackIds.mapNotNull(dao::track).map { t ->
            PlaylistItemEntity(playlistId = id, position = pos++, title = t.title, artist = t.artist, album = t.album,
                durationMs = t.durationMs, isrc = t.isrc, mbRecording = t.mbRecording, matchKey = t.matchKey,
                albumKey = albumKey(t), matchedBy = Match.MANUAL, addedAt = now, userAdded = true)
        })
        dao.touchPlaylist(id, now)
    }

    private fun albumKey(t: TrackEntity) = dao.albumEntity(t.albumId)?.key.orEmpty()

    // ------------------------------------------------------------------ importar

    private fun item(id: Long, pos: Int, c: Candidate, now: Long, keep: PlaylistItemEntity? = null): Pair<PlaylistItemEntity, Boolean> {
        val found = if (keep == null) matcher.match(c) else null
        val e = PlaylistItemEntity(playlistId = id, position = pos, title = c.title, artist = c.artist, album = c.album,
            durationMs = c.durationMs, isrc = c.isrc, mbRecording = c.mbRecording, path = c.path,
            matchKey = keep?.matchKey ?: found?.track?.matchKey, albumKey = keep?.albumKey ?: found?.track?.let(::albumKey).orEmpty(),
            matchedBy = keep?.matchedBy ?: found?.by.orEmpty(), addedAt = now)
        return e to (keep?.matchKey != null || found != null)
    }

    /**
     * Guarda una playlist de archivo (M3U/PLS). Si ya se había importado (mismo origen y referencia), se reemplaza su
     * contenido y se conservan los vínculos hechos a mano y las canciones agregadas a mano.
     */
    suspend fun save(p: ImportedPlaylist, origin: String, onProgress: (Int) -> Unit = {}): Pair<Long, Int> = withContext(Dispatchers.IO) {
        lock.withLock {
            val now = now()
            val existing = p.ref.takeIf { it.isNotEmpty() }?.let { dao.playlistByOrigin(origin, it) }
            val old = existing?.let { dao.playlistItemEntities(it.id) }.orEmpty()
            val manual = old.filter { it.matchedBy == Match.MANUAL && !it.userAdded }.associateBy(::key)
            val id = existing?.id ?: dao.insertPlaylist(PlaylistEntity(name = p.name.ifBlank { "Playlist" }, origin = origin,
                originRef = p.ref, createdAt = now, updatedAt = now))
            var matched = 0
            val items = p.items.mapIndexed { i, c ->
                if (i % 20 == 0) onProgress(i)
                val (e, ok) = item(id, i, c, now, manual[key(c.artist, c.title)])
                if (ok) matched++
                e
            }
            val userAdded = old.filter { it.userAdded }.mapIndexed { i, e -> e.copy(id = 0, position = items.size + i) }
            db.withTransaction {
                if (existing != null) { dao.clearPlaylist(id); dao.renamePlaylist(id, p.name.ifBlank { existing.name }, now) }
                dao.insertPlaylistItems(items + userAdded)
            }
            id to matched
        }
    }

    /**
     * Copia de una playlist de la cuenta de Tidal (D-132): solo lectura, se reemplaza entera en cada sincronización.
     * [imagePath]: la imagen de Tidal ya descargada (o null).
     */
    suspend fun saveMirror(p: ImportedPlaylist, description: String, imagePath: String?, origin: String = PlaylistOrigin.TIDAL_SYNC): Long = withContext(Dispatchers.IO) {
        val (id, _) = save(p, origin)
        lock.withLock {
            dao.playlist(id)?.let { dao.updatePlaylist(it.copy(name = p.name.ifBlank { it.name }, description = description, imagePath = imagePath ?: it.imagePath, refreshedAt = now())) }
        }
        id
    }

    /** Una copia propia y editable de la playlist [id] (para las de Tidal, que son de solo lectura). */
    suspend fun duplicate(id: Long): Long = withContext(Dispatchers.IO) {
        lock.withLock {
            val p = dao.playlist(id) ?: return@withLock id
            val now = now()
            val copy = dao.insertPlaylist(PlaylistEntity(name = "${p.name} (copia)", description = p.description, createdAt = now, updatedAt = now))
            dao.insertPlaylistItems(dao.playlistItemEntities(id).mapIndexed { i, e -> e.copy(id = 0, playlistId = copy, position = i, userAdded = true, addedAt = now) })
            copy
        }
    }

    /** Importa en segundo plano, mostrando el avance en [state]. */
    private fun run(label: String, block: suspend () -> List<Pair<ImportedPlaylist, String>>) {
        if (job?.isActive == true) return
        job = scope.launch {
            _state.value = ImportState(running = true, name = label)
            try {
                val lists = block()
                if (lists.isEmpty()) { _state.value = ImportState(error = tr("No se encontraron canciones en $label.", "No songs found in $label.")); return@launch }
                var total = 0; var matched = 0; var last: Long? = null
                lists.forEach { (p, origin) ->
                    _state.value = ImportState(running = true, name = p.name, total = p.items.size)
                    val (id, m) = save(p, origin) { done -> _state.value = ImportState(running = true, name = p.name, done = done, total = p.items.size) }
                    total += p.items.size; matched += m; last = id
                }
                val what = if (lists.size == 1) "\"${lists[0].first.name}\"" else "${lists.size} playlists"
                _state.value = ImportState(name = what, matched = matched, imported = total,
                    result = tr("$matched de $total encontradas", "$matched of $total found"), playlistId = last.takeIf { lists.size == 1 })
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.value = ImportState(error = e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun clearState() { if (!_state.value.running) _state.value = ImportState() }

    /** Un archivo M3U/M3U8/PLS elegido en el teléfono. */
    fun importFile(uri: Uri) = run("el archivo") {
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment.orEmpty()
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error(tr("No se pudo leer el archivo", "Couldn't read the file"))
        PlaylistFiles.parse(name, decode(bytes)).map { it.copy(ref = "") to origin(name) }
    }

    /** Un archivo de playlist que está en Dropbox. */
    fun importDropbox(client: DropboxClient, path: String, size: Long) = run("Dropbox") {
        val bytes = client.download(path, 0, size.coerceAtMost(8L shl 20).toInt())
        PlaylistFiles.parse(path, decode(bytes)).map { it.copy(ref = it.ref.ifEmpty { path.lowercase() }) to origin(path) }
    }

    /** ¿Se reconoce el texto como enlace de playlist? (para avisar mientras se escribe). */
    fun detect(text: String): PlaylistLinks.Link? = PlaylistLinks.detect(text)

    /**
     * Importa por enlace (D-131). Si ese enlace ya se había importado no se duplica: [ImportState.existingId] dice
     * cuál es, para ofrecer actualizarla.
     */
    fun importLink(text: String) {
        if (job?.isActive == true) return
        job = scope.launch {
            _state.value = ImportState(running = true, name = tr("Leyendo el enlace…", "Reading the link…"), origin = PlaylistLinks.detect(text)?.origin.orEmpty())
            try {
                val link = reader.resolve(text)
                dao.playlistByOrigin(link.origin, link.canonical)?.let { e ->
                    _state.value = ImportState(name = e.name, origin = link.origin, existingId = e.id); return@launch
                }
                _state.value = ImportState(running = true, name = tr("Leyendo el enlace…", "Reading the link…"), origin = link.origin)
                val page = reader.read(link)
                val total = page.items.size
                _state.value = ImportState(running = true, name = page.name, origin = link.origin, total = total)
                val id = withContext(Dispatchers.IO) {
                    lock.withLock {
                        val now = now()
                        val id = dao.insertPlaylist(PlaylistEntity(name = page.name.ifBlank { PlaylistLinks.label(link.origin) }, origin = link.origin,
                            originRef = link.canonical, createdAt = now, updatedAt = now, refreshedAt = now, remoteTotal = page.total))
                        var matched = 0
                        val items = page.items.mapIndexed { i, c ->
                            if (i % 10 == 0) _state.value = _state.value.copy(done = i)
                            val (e, ok) = item(id, i, c, now); if (ok) matched++; e
                        }
                        dao.insertPlaylistItems(items)
                        _state.value = ImportState(name = page.name, origin = link.origin, matched = matched, imported = total,
                            remoteTotal = if (page.total != null) page.total.takeIf { it > total } else if (link.origin == PlaylistOrigin.SPOTIFY && total >= SPOTIFY_PAGE) -1 else null,
                            result = tr("$matched de $total encontradas", "$matched of $total found"), playlistId = id)
                        id
                    }
                }
                id
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.value = ImportState(error = e.message ?: e.javaClass.simpleName)
            }
        }
    }

    // ------------------------------------------------------------------ actualizar desde el enlace

    /** Lo que cambió en el servicio: canciones nuevas y las que ya no están. */
    data class UpdatePreview(
        val playlistId: Long,
        val service: String,
        val added: List<Candidate>,
        val removed: List<PlaylistItemEntity>,
        /** La página mostró solo una parte (p. ej. Spotify con solo su página para insertar, ≤ 100): no se pueden saber las quitadas. */
        val partial: Boolean,
        val name: String,
        val remoteTotal: Int?,
    )

    /** Lee el enlace otra vez y compara con lo guardado; no cambia nada hasta [applyUpdate]. */
    suspend fun previewUpdate(id: Long): UpdatePreview = withContext(Dispatchers.IO) {
        val p = dao.playlist(id) ?: throw PlaylistLinks.LinkException(tr("La playlist ya no existe", "The playlist no longer exists"))
        val link = PlaylistLinks.detect(p.originRef) ?: throw PlaylistLinks.LinkException(tr("Esta playlist no viene de un enlace", "This playlist doesn't come from a link"))
        val page = reader.read(link)
        diff(p, dao.playlistItemEntities(id), page, link.origin)
    }

    /**
     * Aplica la actualización: agrega las nuevas al final (emparejándolas) y quita solo las quitadas que eligió el
     * usuario ([removeIds]). Lo agregado o vinculado a mano no se toca.
     */
    suspend fun applyUpdate(u: UpdatePreview, removeIds: Set<Long>): Int = withContext(Dispatchers.IO) {
        lock.withLock {
            val now = now()
            var pos = dao.lastPosition(u.playlistId) + 1
            var matched = 0
            val items = u.added.map { c -> val (e, ok) = item(u.playlistId, pos++, c, now); if (ok) matched++; e }
            db.withTransaction {
                u.removed.filter { it.id in removeIds }.forEach { dao.deletePlaylistItem(it.id) }
                dao.insertPlaylistItems(items)
                val list = dao.playlistItemEntities(u.playlistId)
                dao.updatePlaylistItems(list.mapIndexed { i, e -> e.copy(position = i) })
                dao.playlist(u.playlistId)?.let { dao.updatePlaylist(it.copy(updatedAt = now, refreshedAt = now, remoteTotal = u.remoteTotal)) }
            }
            matched
        }
    }

    /** Marca la playlist como revisada aunque no haya cambios. */
    fun markRefreshed(id: Long) = io { dao.playlist(id)?.let { dao.updatePlaylist(it.copy(refreshedAt = now())) } }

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
        else -> PlaylistOrigin.M3U
    }

    private fun io(block: suspend () -> Unit) = scope.launch { lock.withLock { block() } }
    private fun now() = System.currentTimeMillis()

    companion object {
        /** Canciones que muestra la página pública de Spotify. */
        const val SPOTIFY_PAGE = 100

        private fun key(artist: String, title: String) = Names.key(artist) + "|" + Names.key(title)
        private fun key(e: PlaylistItemEntity) = key(e.artist, e.title)

        /**
         * Compara lo guardado con lo que dice el servicio, como multiconjunto (la misma canción puede estar dos veces):
         * las agregadas a mano nunca cuentan como quitadas.
         */
        fun diff(p: PlaylistEntity, items: List<PlaylistItemEntity>, page: PlaylistLinks.Page, origin: String): UpdatePreview {
            val fromLink = items.filter { !it.userAdded }
            val partial = page.total?.let { page.items.size < it } ?: (origin == PlaylistOrigin.SPOTIFY && page.items.size >= SPOTIFY_PAGE)
            val want = HashMap<String, Int>()
            page.items.forEach { want.merge(key(it.artist, it.title), 1, Int::plus) }
            val removed = if (partial) emptyList() else fromLink.filter { e ->
                val k = key(e); val n = want[k] ?: 0
                if (n > 0) { want[k] = n - 1; false } else true
            }
            val have = HashMap<String, Int>()
            fromLink.forEach { have.merge(key(it), 1, Int::plus) }
            val added = page.items.filter { c ->
                val k = key(c.artist, c.title); val n = have[k] ?: 0
                if (n > 0) { have[k] = n - 1; false } else true
            }
            return UpdatePreview(p.id, PlaylistLinks.label(origin), added, removed, partial, page.name, page.total)
        }

        /** UTF-8 si es válido (los M3U8 lo son); si no, Windows-1252 (M3U viejos de Windows). */
        fun decode(bytes: ByteArray): String = try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1252"))
        }
    }
}
