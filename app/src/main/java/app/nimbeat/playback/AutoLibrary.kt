package app.nimbeat.playback

import app.nimbeat.R
import app.nimbeat.ui.qty
import app.nimbeat.ui.str

import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import app.nimbeat.BuildConfig
import app.nimbeat.library.Library
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

/**
 * Android Auto (D-136): lo que se ve en la pantalla del auto. Cuatro pestañas (Recientes, Playlists, Álbumes y Artistas),
 * búsqueda por voz o con el teclado, y "Reproducir…" por voz. Solo describe la biblioteca: lo que se elige suena por el
 * motor de Nimbeat como si se hubiera tocado en el teléfono.
 *
 * Los ids: `album:<id>`, `artist:<id>`, `playlist:<id>`, `liked` (carpetas) y `t:<trackId>:<contexto>` (canciones). Al
 * tocar una canción suena su contexto entero (el álbum o la playlist) desde ella.
 */
class AutoBrowser(private val library: Library) {
    private val dao get() = library.dao

    fun root(): MediaItem = folder(ROOT, "Nimbeat", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)

    suspend fun children(parentId: String): List<MediaItem> = when {
        // Cuatro pestañas (D-164, O-4): Recientes, Me gusta, Playlists y Álbumes; Artistas va dentro de Álbumes.
        parentId == ROOT -> listOf(
            folder(RECENT, str(R.string.auto_recent), MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS, grid = true),
            item(LIKED, str(R.string.liked), MediaMetadata.MEDIA_TYPE_PLAYLIST, browsable = true, playable = true,
                subtitle = dao.likeCount().first().let { qty(R.plurals.songs, it, it) }),
            folder(PLAYLISTS, str(R.string.auto_playlists), MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
            folder(ALBUMS, str(R.string.albums_title), MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS, grid = true),
        )
        parentId == RECENT -> {
            val recent = dao.recentAlbums(40).first().map { it.albumId }
            val rows = if (recent.isEmpty()) emptyMap() else dao.albumsByIds(recent).first().associateBy { it.id }
            recent.mapNotNull { rows[it] }.map(::albumItem)
        }
        parentId == ALBUMS -> listOf(folder(ARTISTS, str(R.string.auto_artists), MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS)) + dao.albums().first().map(::albumItem)
        parentId == ARTISTS -> dao.artists(false).first().map { a ->
            item("artist:${a.id}", a.name, MediaMetadata.MEDIA_TYPE_ARTIST, browsable = true, playable = false,
                subtitle = qty(R.plurals.albums, a.albums, a.albums), art = a.userPath ?: a.userAlbumArt ?: a.webPath?.takeIf { library.artistWebEnabled },
                grid = true)
        }
        parentId == PLAYLISTS -> buildList {
            dao.playlists().first().forEach { p ->
                add(item("playlist:${p.id}", p.name, MediaMetadata.MEDIA_TYPE_PLAYLIST, browsable = true, playable = true,
                    subtitle = (p.items - p.unmatched).let { qty(R.plurals.songs, it, it) }, art = p.imagePath ?: p.artPath))
            }
        }
        parentId.startsWith("artist:") -> dao.albumsBy(parentId.id()).first().map(::albumItem)
        else -> songsOf(parentId)
    }

    /** Una canción, un álbum o una carpeta por su id (Android Auto lo pide al volver a la app). */
    suspend fun item(mediaId: String): MediaItem? = when {
        mediaId == ROOT -> root()
        mediaId.startsWith("t:") -> {
            val trackId = mediaId.split(':').getOrNull(1)?.toLongOrNull() ?: return null
            dao.tracks(listOf(trackId)).firstOrNull()?.let { t ->
                trackItem(mediaId, t.title, t.artist, t.album, dao.artOf(t.albumId))
            }
        }
        mediaId.startsWith("album:") -> dao.albumsByIds(listOf(mediaId.id())).first().firstOrNull()?.let(::albumItem)
        mediaId == ARTISTS -> folder(ARTISTS, str(R.string.auto_artists), MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS)
        else -> children(ROOT).firstOrNull { it.mediaId == mediaId }
    }

    /** Las canciones de una carpeta que se reproduce (álbum, playlist, Me gusta), con el contexto en el id. */
    suspend fun songsOf(parentId: String): List<MediaItem> {
        val songs = when {
            parentId.startsWith("album:") -> dao.albumTracks(parentId.id()).first().map { Song(it.id, it.title, it.artist, it.album, it.albumId) }
            parentId.startsWith("playlist:") -> {
                val ids = dao.playlistItems(parentId.id()).first().mapNotNull { it.trackId }
                val byId = ids.distinct().chunked(900).flatMap { dao.tracks(it) }.associateBy { it.id }
                ids.mapNotNull { byId[it] }.map { Song(it.id, it.title, it.artist, it.album, it.albumId) }
            }
            parentId == LIKED -> dao.likedSongs(0).first().map { Song(it.id, it.title, it.artist, it.album, it.albumId) }
            else -> return emptyList()
        }
        val arts = HashMap<Long, String?>()
        return songs.map { s -> trackItem("t:${s.id}:$parentId", s.title, s.artist, s.album, arts.getOrPut(s.albumId) { dao.artOf(s.albumId) }) }
    }

    /** Búsqueda (teclado o voz en la pantalla del auto): álbumes y canciones. */
    suspend fun search(query: String): List<MediaItem> {
        if (Library.ftsQuery(query).isBlank()) return emptyList()
        val albums = library.searchAlbums(query).first().take(10).map(::albumItem)
        val songs = library.search(query).first().take(50).map { s ->
            trackItem("t:${s.id}:album:${s.albumId}", s.title, s.artist, s.album, dao.artOf(s.albumId))
        }
        return albums + songs
    }

    /**
     * Lo que hay que poner en la cola al elegir [ids] (y desde cuál): una canción suena con su contexto; un álbum o una
     * playlist, entera; "Reproducir…" por voz llega como [voice].
     */
    suspend fun queueFor(ids: List<String>, start: Int, voice: String?): Pair<List<Long>, Int> {
        if (voice != null) {
            if (Library.ftsQuery(voice).isBlank()) {
                // "Reproduce música en Nimbeat": el último álbum escuchado, o todo en aleatorio.
                val last = dao.recentAlbums(1).first().firstOrNull()?.albumId
                return if (last != null) dao.albumTracks(last).first().map { it.id } to 0
                else dao.allTracks().first().map { it.id }.shuffled().take(200) to 0
            }
            val album = library.searchAlbums(voice).first().firstOrNull()
            val songs = library.search(voice).first()
            // Si el nombre es el de un álbum, el álbum; si no, las canciones encontradas.
            if (album != null && (songs.isEmpty() || album.title.equals(voice.trim(), true))) return dao.albumTracks(album.id).first().map { it.id } to 0
            return songs.take(100).map { it.id } to 0
        }
        if (ids.size == 1) {
            val id = ids[0]
            if (id.startsWith("t:")) {
                val parts = id.split(':', limit = 3)
                val trackId = parts.getOrNull(1)?.toLongOrNull() ?: return emptyList<Long>() to 0
                val context = parts.getOrNull(2).orEmpty()
                val all = trackIdsOf(context).ifEmpty { listOf(trackId) }
                return all to all.indexOf(trackId).coerceAtLeast(0)
            }
            return trackIdsOf(id) to 0
        }
        // Varios (una cola armada por el sistema): cada uno con su canción.
        val list = ids.mapNotNull { it.split(':').takeIf { p -> p[0] == "t" }?.getOrNull(1)?.toLongOrNull() }
        return list to start.coerceIn(0, (list.size - 1).coerceAtLeast(0))
    }

    private suspend fun trackIdsOf(parentId: String): List<Long> = when {
        parentId.startsWith("album:") -> dao.albumTracks(parentId.id()).first().map { it.id }
        parentId.startsWith("playlist:") -> dao.playlistItems(parentId.id()).first().mapNotNull { it.trackId }
        parentId == LIKED -> dao.likedSongs(0).first().map { it.id }
        else -> emptyList()
    }

    private data class Song(val id: Long, val title: String, val artist: String, val album: String, val albumId: Long)

    private fun albumItem(a: app.nimbeat.library.db.AlbumRow) =
        item("album:${a.id}", a.title, MediaMetadata.MEDIA_TYPE_ALBUM, browsable = true, playable = true,
            subtitle = a.artist + if (a.year > 0) " · ${a.year}" else "", art = a.artPath)

    private fun trackItem(id: String, title: String, artist: String, album: String, art: String?) =
        item(id, title, MediaMetadata.MEDIA_TYPE_MUSIC, browsable = false, playable = true, subtitle = artist, album = album, art = art)

    private fun folder(id: String, title: String, type: Int, grid: Boolean = false) =
        item(id, title, type, browsable = true, playable = false, grid = grid)

    private fun item(
        id: String, title: String, type: Int, browsable: Boolean, playable: Boolean, subtitle: String? = null,
        album: String? = null, art: String? = null, grid: Boolean = false,
    ): MediaItem {
        val md = MediaMetadata.Builder().setTitle(title).setIsBrowsable(browsable).setIsPlayable(playable).setMediaType(type)
        subtitle?.let { md.setSubtitle(it).setArtist(it) }
        album?.let { md.setAlbumTitle(it) }
        artUri(art)?.let { md.setArtworkUri(it) }
        if (browsable) md.setExtras(Bundle().apply {
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                if (grid) MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM else MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
        })
        return MediaItem.Builder().setMediaId(id).setMediaMetadata(md.build()).build()
    }

    private fun String.id() = substringAfter(':').toLongOrNull() ?: -1L

    companion object {
        const val ROOT = "root"
        const val RECENT = "recent"
        const val PLAYLISTS = "playlists"
        const val ALBUMS = "albums"
        const val ARTISTS = "artists"
        const val LIKED = "liked"

        /** La imagen como content:// de [ArtProvider], para que Android Auto la pueda abrir. */
        fun artUri(path: String?): Uri? {
            val f = path?.let(::File)?.takeIf { it.isFile } ?: return null
            val parent = f.parentFile ?: return null
            val folder = ArtProvider.FOLDERS.firstOrNull { parent.path.endsWith("/$it") } ?: return null
            return Uri.Builder().scheme("content").authority(ArtProvider.AUTHORITY).apply { folder.split('/').forEach(::appendPath) }
                .appendPath(f.name).build()
        }

    }
}

/** El puente entre la sesión de Media3 y [AutoBrowser]: cada pedido se responde fuera del hilo principal. */
@OptIn(UnstableApi::class)
class AutoLibraryCallback(
    private val browser: AutoBrowser,
    /** Comandos propios de la sesión (Me gusta en la notificación, D-164) y qué hacer con cada uno. */
    private val custom: Map<androidx.media3.session.SessionCommand, () -> Unit> = emptyMap(),
    private val play: suspend (List<Long>, Int) -> Unit,
) : MediaLibrarySession.Callback {
    override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
        // No se copia el resultado de super.onConnect: en Media3 1.11 es un marcador con las listas vacías («usa lo de
        // siempre»), y copiarlo dejaba sin permisos a todos, también a la notificación. Me gusta, solo a los de confianza (D-299).
        val base = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller).build()
        if (!controller.isTrusted) return base
        val commands = base.availableSessionCommands.buildUpon().apply { custom.keys.forEach { add(it) } }.build()
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller).setAvailableSessionCommands(commands).build()
    }

    override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo,
                                 customCommand: androidx.media3.session.SessionCommand, args: Bundle): ListenableFuture<androidx.media3.session.SessionResult> {
        val action = custom.entries.firstOrNull { it.key.customAction == customCommand.customAction }?.value
            ?: return super.onCustomCommand(session, controller, customCommand, args)
        action()
        return com.google.common.util.concurrent.Futures.immediateFuture(androidx.media3.session.SessionResult(androidx.media3.session.SessionResult.RESULT_SUCCESS))
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun <T> io(block: suspend () -> T): ListenableFuture<T> {
        val f = SettableFuture.create<T>()
        scope.launch { runCatching { block() }.onSuccess { f.set(it) }.onFailure { f.setException(it) } }
        return f
    }

    private fun page(list: List<MediaItem>, page: Int, size: Int): ImmutableList<MediaItem> =
        ImmutableList.copyOf(if (size in 1 until Int.MAX_VALUE) list.drop(page * size).take(size) else list)

    override fun onGetLibraryRoot(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?):
        ListenableFuture<LibraryResult<MediaItem>> {
        val extras = Bundle().apply {
            putBoolean("android.media.browse.SEARCH_SUPPORTED", true)   // la lupa en la pantalla del auto
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
        }
        return com.google.common.util.concurrent.Futures.immediateFuture(
            LibraryResult.ofItem(this.browser.root(), LibraryParams.Builder().setExtras(extras).build()))
    }

    override fun onGetChildren(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int,
                               params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
        io { LibraryResult.ofItemList(page(this.browser.children(parentId), page, pageSize), params) }

    override fun onGetItem(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String):
        ListenableFuture<LibraryResult<MediaItem>> =
        io { this.browser.item(mediaId)?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE) }

    override fun onSearch(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, params: LibraryParams?):
        ListenableFuture<LibraryResult<Void>> = io {
        session.notifySearchResultChanged(browser, query, this.browser.search(query).size, params)
        LibraryResult.ofVoid()
    }

    override fun onGetSearchResult(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, page: Int, pageSize: Int,
                                   params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
        io { LibraryResult.ofItemList(page(this.browser.search(query), page, pageSize), params) }

    /**
     * Elegir algo para reproducir (toque o voz). La cola la arma Nimbeat ([play]) y suena por el motor; a Media3 se le
     * devuelve lo mismo para que sepa qué quedó en la cola.
     */
    override fun onSetMediaItems(session: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>,
                                 startIndex: Int, startPositionMs: Long): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = io {
        val voice = mediaItems.singleOrNull()?.takeIf { it.mediaId.isEmpty() }?.requestMetadata?.searchQuery
            ?: mediaItems.singleOrNull()?.takeIf { it.mediaId.isEmpty() }?.let { "" }
        val (ids, start) = browser.queueFor(mediaItems.map { it.mediaId }, startIndex.coerceAtLeast(0), voice)
        play(ids, start)
        MediaSession.MediaItemsWithStartPosition(ids.map { MediaItem.Builder().setMediaId("t:$it:").build() }, start, 0)
    }

    override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>):
        ListenableFuture<MutableList<MediaItem>> = com.google.common.util.concurrent.Futures.immediateFuture(mediaItems)

    fun release() = scope.cancel()
}
