package app.nimbeat.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import app.nimbeat.library.playlists.PlaylistFiles
import app.nimbeat.library.playlists.Playlists
import app.nimbeat.library.playlists.LinkReader
import app.nimbeat.library.dropbox.DropboxEntry
import app.nimbeat.library.db.AnalysisEntity
import app.nimbeat.library.db.ArtistImageEntity
import app.nimbeat.library.db.InstanceEntity
import app.nimbeat.library.db.LibraryDao
import app.nimbeat.library.db.LibraryDatabase
import app.nimbeat.library.db.OfflineEntity
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.TidalQualityRef
import app.nimbeat.library.db.TrackEntity
import app.nimbeat.library.dropbox.DropboxAccount
import app.nimbeat.library.dropbox.DropboxConnector
import app.nimbeat.library.dropbox.DropboxFolderListing
import app.nimbeat.library.dropbox.DropboxSource
import app.nimbeat.library.scan.LibrarySource
import app.nimbeat.library.scan.LocalFolderSource
import app.nimbeat.library.scan.ScanState
import app.nimbeat.library.scan.Scanner
import app.nimbeat.library.stream.RangeFetcher
import app.nimbeat.library.stream.StreamCache
import app.nimbeat.library.lyrics.LrcLib
import app.nimbeat.library.lyrics.Lyrics
import app.nimbeat.library.lyrics.LyricsRequest
import app.nimbeat.library.scan.SourceFile
import app.nimbeat.library.tags.AudioTagReader
import app.nimbeat.library.tidal.Tidal
import app.nimbeat.library.tidal.TidalKeys
import app.nimbeat.library.tidal.TidalAudioFormat
import app.nimbeat.library.tidal.TidalStreamQuality
import app.nimbeat.library.net.NetAddress
import app.nimbeat.library.net.Network
import app.nimbeat.library.server.PlexServer
import app.nimbeat.library.server.Servers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** Lo necesario para reproducir una canción de la biblioteca: la copia elegida y sus datos para mostrar. */
data class Playable(
    val trackId: Long, val uri: String, val title: String, val artist: String, val album: String,
    val artPath: String?, val durationMs: Long, val folder: String,
    /** La copia elegida (D-121: el reproductor muestra su origen y sus datos técnicos). */
    val copy: CopyInfo? = null,
    /**
     * false si con la regla no hay copia que pueda sonar ahora (D-147: "Solo en el teléfono" o sin conexión): la cola
     * la muestra atenuada y la salta.
     */
    val available: Boolean = true,
)

/** Todo lo que se sabe de una canción, para la hoja de información (D-144). [copies]: la primera es la que suena. */
/** Lo que el menú de una canción ofrece sobre la descarga. */
data class TrackDownload(val canDownload: Boolean, val offline: Boolean)

data class SongDetails(
    val track: TrackEntity, val copies: List<CopyDetails>, val lyrics: String?,
    /** Por qué suena la primera copia y cómo se supo que son la misma canción; null con una sola o si ninguna puede sonar. */
    val reason: CopyReason? = null, val matchedBy: CopyMatch? = null,
)

/** Por qué suena la primera de varias copias. */
enum class CopyReason {
    /** Es la única que puede sonar ahora. */
    ONLY_ONE,
    /** Ya está en el teléfono (o descargada) y así se eligió en Ajustes. */
    ON_DEVICE,
    BEST_QUALITY,
    /** Lo demás: igual calidad, o Tidal antes o después de las copias propias. */
    SETTINGS,
}

/** Con qué dato se juntaron las copias de una canción (D-53). */
enum class CopyMatch { MUSICBRAINZ, ISRC, TAGS }

/** Una copia de la canción con su fuente, si está descargada y lo que dijo el análisis MQA. */
data class CopyDetails(
    val instance: InstanceEntity, val sourceName: String, val sourceKind: String, val offline: Boolean, val analysis: AnalysisEntity?,
    /** D-148: en qué calidad quedó la descarga ("Intermedia · FLAC 16/48"); vacío si no está descargada. */
    val offlineNote: String = "",
    /** Color estable de la fuente (D-175). */
    val colorIndex: Int = -1,
    val tidalQuality: TidalStreamQuality? = null,
    /** La copia que sonaría ahora, y si no puede sonar (sin conexión), como en [Library.TrackCopy]. */
    val plays: Boolean = false, val blocked: Boolean = false,
    /** La raíz y la cuenta de su fuente, para mostrar dónde está el archivo. */
    val sourceRoot: String = "", val sourceAccount: String = "",
    /** El nombre que le puso el usuario a la fuente, si le puso uno. */
    val sourceLabel: String? = null,
)

/** Cómo se describe una descarga: la calidad y, si se convirtió, el formato en que quedó. */
fun offlineNote(o: OfflineEntity?): String {
    if (o == null) return ""
    val q = DownloadQuality.of(o.quality)
    return if (o.format.isBlank()) q.label else "${q.label} · ${o.format}"
}

/** De dónde sale lo que suena: fuente, ruta y datos del archivo. */
data class CopyInfo(
    val sourceId: Long, val location: String, val sourceName: String, val sourceKind: String, val path: String,
    val format: String, val sampleRate: Int, val bitDepth: Int, val channels: Int, val bitrateKbps: Int, val size: Long,
    val year: Int, val offline: Boolean,
    /** La instancia y su versión (D-140: el análisis se guarda por copia). 0 si no está en la biblioteca. */
    val instanceId: Long = 0, val rev: String = "",
    /** D-148: si suena la descarga, su calidad y formato ("Bajo espacio · Opus 160"); vacío si no. */
    val offlineNote: String = "",
    /** Color estable de la fuente (D-175). */
    val colorIndex: Int = -1,
)

/**
 * Biblioteca de Nimbeat (fase 2): las fuentes, el índice (Room, D-50) y los escaneos. Vive con el proceso.
 */
class Library(
    private val context: Context,
    dropboxAppKey: String,
    private val credentials: Credentials = KeystoreCredentials(context),
    userAgent: String = "Nimbeat",
    /** Para pruebas: otro buscador de imágenes de artistas. */
    web: ArtistWeb? = null,
    /** Para pruebas: otro lector de enlaces de playlists. */
    links: LinkReader? = null,
    /** Claves de cliente de Tidal (D-132): se inyectan al compilar; sin ellas, Tidal no aparece. */
    tidalKeys: TidalKeys = TidalKeys("", "", "", ""),
    /** Para pruebas: otras direcciones de la API de Tidal (api, auth). */
    tidalHosts: Pair<String, String>? = null,
    /** Para pruebas: otra dirección de LRCLIB. */
    lrclibBase: String? = null,
) {
    val db = LibraryDatabase.open(context)
    val dao = db.dao()
    private val art = ArtStore(context)
    private val http = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    val dropbox = DropboxConnector(context, dropboxAppKey, credentials, http)
    private val artistArt = ArtStore(context, "artists", 600)
    private val webFinder = web ?: ArtistWeb(http, userAgent)
    private val prefs = context.getSharedPreferences("library", Context.MODE_PRIVATE)
    /** Caché de streaming (D-47): canciones escuchadas, hasta el límite elegido. */
    val streamCache = StreamCache(context, File(context.cacheDir, "stream"), prefs.getLong(CACHE_LIMIT, DEFAULT_CACHE_MB) shl 20)
    /** D-122: unir las copias de una misma canción (por defecto) o mostrarlas todas. */
    var mergeDuplicates: Boolean
        get() = prefs.getBoolean(MERGE, true)
        set(v) {
            if (v == mergeDuplicates) return
            prefs.edit().putBoolean(MERGE, v).apply()
            regroup(null)
        }
    private val scanner = Scanner(db, art) { mergeDuplicates }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Playlists unificadas e importación (fase 6). */
    val playlists = Playlists(context, db, scope, links ?: LinkReader(http, "Mozilla/5.0 (Linux; Android) $userAgent"))

    init {
        // dev26 guardaba sesiones de Spotify y Tidal; desde D-131 se importa solo por enlace y no se usan.
        listOf("spotify", "tidal").forEach { s -> listOf("clientId", "refresh", "access", "expires").forEach { credentials.remove("$s.$it") } }
    }
    /** D-174: si se guarda el historial de escucha. Apagarlo no borra lo ya guardado. */
    private val _keepHistory = MutableStateFlow(prefs.getBoolean("keepHistory", true))
    val keepHistory: kotlinx.coroutines.flow.StateFlow<Boolean> = _keepHistory

    fun setKeepHistory(v: Boolean) {
        if (v == _keepHistory.value) return
        _keepHistory.value = v
        prefs.edit().putBoolean("keepHistory", v).apply()
    }
    /** Descargas para escuchar sin conexión (D-47). */
    val downloads = Downloads(dao, File(context.filesDir, "offline"), streamCache, scope) { s ->
        when (s.kind) {
            SourceKind.DROPBOX -> { inst, target -> dropbox.client(s.account).downloadTo(inst.location, target, priority = false) }
            in SourceKind.SERVERS -> { inst, target -> servers.downloadTo(s, inst, target) }
            in SourceKind.NETWORK -> { inst, target -> network.downloadTo(s, inst, target) }
            else -> null
        }
    }

    init {
        downloads.defaultQuality = { downloadQuality }
        scope.launch {
            File(context.cacheDir, "remote").deleteRecursively()   // la caché provisional de la 2b
            runCatching { downloads.cleanup() }
        }
        // D-175: cada fuente recibe un color estable. Al arrancar completa las migradas y también las fuentes nuevas.
        scope.launch {
            dao.sourceRows().collect { rows ->
                if (rows.any { it.colorIndex !in 0 until SourceColors.COUNT }) runCatching { SourceColors.ensure(dao) }
            }
        }
    }

    /** El conversor de descargas (D-148): lo pone la app con el motor. */
    var converter: AudioConverter?
        get() = conv
        set(v) { conv = v; downloads.converter = { conv } }
    @Volatile private var conv: AudioConverter? = null

    /** Calidad por defecto de las descargas (Ajustes › Descargas, D-148). */
    var downloadQuality: DownloadQuality
        get() = DownloadQuality.of(prefs.getString(DOWNLOAD_QUALITY, null))
        set(v) = prefs.edit().putString(DOWNLOAD_QUALITY, v.key).apply()

    /** La calidad de descarga de una playlist (la suya o, si no tiene, la de Ajustes). */
    suspend fun playlistDownloadQuality(id: Long): DownloadQuality? = withContext(Dispatchers.IO) {
        dao.playlist(id)?.downloadQuality?.takeIf { it.isNotBlank() }?.let(DownloadQuality::of)
    }

    fun setPlaylistDownloadQuality(id: Long, q: DownloadQuality?) = scope.launch { dao.setPlaylistDownloadQuality(id, q?.key.orEmpty()) }

    /** Cuánto ocuparía descargar esas canciones en [quality]. */
    suspend fun estimateDownload(trackIds: List<Long>, quality: DownloadQuality): DownloadEstimate = withContext(Dispatchers.IO) {
        downloads.estimate(trackIds.chunked(900).flatMap { dao.tracks(it) }, quality)
    }

    /** Límite de la caché de streaming en MB (se aplica ya, borrando lo menos usado si sobra). */
    var streamCacheLimitMb: Long
        get() = prefs.getLong(CACHE_LIMIT, DEFAULT_CACHE_MB)
        set(mb) {
            prefs.edit().putLong(CACHE_LIMIT, mb).apply()
            streamCache.maxBytes = mb shl 20
            scope.launch { streamCache.prune() }
        }
    private val jobs = HashMap<Long, Job>()

    private val _scans = MutableStateFlow<Map<Long, ScanState>>(emptyMap())
    /** Progreso de cada fuente (la última pasada, mientras la app siga abierta). */
    val scans: StateFlow<Map<Long, ScanState>> = _scans

    /** Tidal (D-132): cuenta, sincronización, catálogo y reproducción. */
    val tidal = Tidal(context, db, http, tidalKeys, credentials, art, playlists, streamCache, scope, { mergeDuplicates },
        report = { sid, st -> _scans.update { it + (sid to st) } },
        afterSync = { playlists.rematch(); scope.launch { runCatching { art.prune(dao.artPaths()) } } },
        apiBase = tidalHosts?.first, authBase = tidalHosts?.second)

    /** Servidores propios (D-135): Navidrome/Subsonic, Jellyfin y Plex. */
    val servers = Servers(context, db, http, credentials, art, playlists, streamCache) { mergeDuplicates }

    /** Carpetas de red (D-135): SMB, SFTP, FTP y WebDAV. */
    val network = Network(http, credentials, streamCache)

    /** Letras (D-133): incrustadas, .lrc al lado, Tidal y LRCLIB. */
    val lyrics = Lyrics(context, dao, LrcLib(http, userAgent, lrclibBase ?: "https://lrclib.net/api/"), tidal,
        embedded = ::embeddedLyrics, sidecar = ::sidecarLyrics)

    init {
        // D-148: Tidal se descarga de a una, se borra al cerrar sesión y se revalida cada 30 días.
        downloads.tidal = {
            if (!tidal.state.value.connected) null
            else { inst, quality, target -> tidal.download(inst.location.toLong(), quality, target) }
        }
        tidal.onSignedOut = { downloads.removeKind(SourceKind.TIDAL) }
        if (tidal.api != null) scope.launch {
            delay(30_000)   // con la sesión ya restaurada
            if (tidal.state.value.connected && isOnline()) runCatching {
                downloads.revalidate(SourceKind.TIDAL, TIDAL_RECHECK_MS) { inst -> inst.location.toLongOrNull()?.let { tidal.stillAvailable(it) } }
            }
        }
        // Al abrir la app y cada 15 minutos mientras siga abierta. Si la primera carga se cortó por falta de internet,
        // sigue apenas vuelve, cada vez con más espera por si la red no sirve (D-349).
        if (tidal.api != null) scope.launch {
            var wait = RESUME_MS
            while (true) {
                tidal.syncNow()?.join()
                val resumed = withTimeoutOrNull(Tidal.SYNC_EVERY_MS) { tidal.awaitResume(); delay(wait); true } != null
                wait = if (resumed) minOf(wait * 2, MAX_RESUME_MS) else RESUME_MS
            }
        }
    }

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
        // Tidal no se escanea: se sincroniza con la cuenta. Los servidores tampoco: su API da los datos.
        scope.launch {
            when (dao.source(sourceId)?.kind) {
                SourceKind.TIDAL -> tidal.syncNow()
                in SourceKind.SERVERS -> runJob(sourceId) { s, report -> servers.sync(s, report) }
                else -> runJob(sourceId) { s, report -> scanner.scan(sourceId, sourceOf(s), report) }
            }
        }
    }

    /** Conecta un servidor con usuario y clave (Navidrome/Subsonic o Jellyfin) y lo sincroniza. Lanza el motivo si falla. */
    suspend fun connectServer(kind: String, url: String, user: String, password: String): Long =
        servers.connect(kind, url, user, password).also { scan(it) }

    /** Conecta un servidor de Plex elegido tras el PIN y lo sincroniza. */
    suspend fun connectPlex(server: PlexServer, uri: String, account: String): Long =
        servers.connectPlex(server, uri, account).also { scan(it) }

    /** Agrega una carpeta de red ya probada (o la vuelve a conectar con otra clave) y la escanea. */
    suspend fun addNetworkFolder(address: NetAddress, user: String, password: String, hostKey: String?): Long = withContext(Dispatchers.IO) {
        val root = address.toString()
        val existing = dao.sources().firstOrNull { it.kind == address.kind && it.root.equals(root, true) && it.account == user.trim() }
        val id = existing?.id ?: dao.insertSource(SourceEntity(kind = address.kind, name = Network.displayName(address), root = root, account = user.trim()))
        existing?.let { dao.updateSource(it.copy(lastError = null)) }
        network.saveSecret(id, password, hostKey)
        scan(id)
        id
    }

    /** Prueba la conexión de un servidor o una carpeta de red ya conectados, sin cambiar nada. Lanza el motivo si falla. */
    suspend fun testConnection(sourceId: Long) {
        val s = withContext(Dispatchers.IO) { dao.source(sourceId) } ?: return
        if (s.kind in SourceKind.SERVERS) servers.check(s) else if (s.kind in SourceKind.NETWORK) network.check(s)
    }

    /** Un trabajo de la fuente (escaneo o portadas), uno a la vez por fuente, con su progreso en [scans]. */
    private fun runJob(sourceId: Long, work: suspend (SourceEntity, (ScanState) -> Unit) -> Unit) {
        synchronized(jobs) {
            if (jobs[sourceId]?.isActive == true) return
            jobs[sourceId] = scope.launch {
                val s = dao.source(sourceId) ?: return@launch
                val report: (ScanState) -> Unit = { st -> _scans.update { it + (sourceId to st) } }
                try {
                    work(s, report)
                } catch (e: CancellationException) {
                    report(ScanState(ScanState.Phase.CANCELLED, detail = tr("Cancelado: lo leído queda guardado", "Cancelled: what was read stays saved")))
                    throw e
                } catch (e: Exception) {
                    val text = e.message ?: e.javaClass.simpleName
                    dao.updateSource(s.copy(lastError = text))
                    report(ScanState(ScanState.Phase.ERROR, detail = text))
                } finally {
                    synchronized(jobs) { jobs.remove(sourceId) }
                    if (synchronized(jobs) { jobs.isEmpty() }) {
                        runCatching { art.prune(dao.artPaths()) }
                        if (artistWebEnabled) refreshArtistImages()
                        playlists.rematch()
                    }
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
        if (s?.kind == SourceKind.TIDAL) tidal.forget()
        if (s != null && s.kind in SourceKind.SERVERS) servers.forget(sourceId)
        if (s != null && s.kind in SourceKind.NETWORK) network.forget(sourceId)
        if (s?.kind == SourceKind.DROPBOX) {
            dropboxListing(sourceId).delete()
            // el token se borra cuando ya ninguna carpeta usa esa cuenta
            if (dao.sources().none { it.kind == SourceKind.DROPBOX && it.account == s.account }) dropbox.forget(s.account)
        }
        _scans.update { it - sourceId }
        art.prune(dao.artPaths())
        dao.pruneAnalysis()
        downloads.cleanup()
    }

    // ------------------------------------------------------------------ imagen de los artistas (D-129)

    /** Progreso de la búsqueda en internet: [done] de [total], [found] con foto; [error] si se cortó. */
    /** [skipped]: artistas que no se pudieron revisar (servicio saturado); se buscan la próxima vez. */
    data class ArtistImageState(val running: Boolean = false, val done: Int = 0, val total: Int = 0, val found: Int = 0,
                                val skipped: Int = 0, val error: String? = null)
    private val _artistImages = MutableStateFlow(ArtistImageState())
    val artistImages: StateFlow<ArtistImageState> = _artistImages
    private var artistJob: Job? = null

    private val _artistWeb = MutableStateFlow(prefs.getBoolean(ARTIST_WEB, false))
    /** Buscar imágenes de artistas en internet: apagado por defecto (envía los nombres de los artistas a esos servicios). */
    val artistWeb: StateFlow<Boolean> = _artistWeb
    var artistWebEnabled: Boolean
        get() = _artistWeb.value
        set(v) {
            prefs.edit().putBoolean(ARTIST_WEB, v).apply()
            _artistWeb.value = v
            if (v) refreshArtistImages() else artistJob?.cancel()
        }

    init { if (artistWebEnabled) refreshArtistImages() }   // después de declarar lo anterior

    /** Clave personal de fanart.tv (opcional): se guarda cifrada en el teléfono, nunca en el código. */
    var fanartKey: String?
        get() = credentials.get(FANART_KEY)
        set(v) {
            if (v.isNullOrBlank()) credentials.remove(FANART_KEY) else credentials.put(FANART_KEY, v.trim())
        }

    /** Busca en internet los artistas que faltan (uno a la vez). Con [again], vuelve a buscar también los ya revisados. */
    fun refreshArtistImages(again: Boolean = false) {
        if (!artistWebEnabled) return
        synchronized(this) {
            if (artistJob?.isActive == true) { if (!again) return; artistJob?.cancel() }
            artistJob = scope.launch {
                if (again) dao.resetArtistWeb()
                val todo = dao.artistsToCheck()
                var found = 0
                _artistImages.value = ArtistImageState(running = true, total = todo.size)
                try {
                    val key = fanartKey
                    var skipped = 0
                    var failsInARow = 0
                    todo.forEachIndexed { i, a ->
                        val r = try {
                            webFinder.find(a.name, dao.artistTitles(a.id, 8), key, dao.artistRecordings(a.id, 2)).also { failsInARow = 0 }
                        } catch (e: ArtistWeb.Busy) {
                            // Saturado aun tras reintentar: este artista queda para la próxima vez y se sigue con el resto.
                            skipped++
                            if (++failsInARow >= 5) throw e
                            null
                        }
                        if (r != null) {
                            val path = r.image?.let(artistArt::save)
                            if (path != null) found++
                            val old = dao.artistImage(a.key) ?: ArtistImageEntity(a.key)
                            dao.putArtistImage(old.copy(webPath = path, mbid = r.mbid, checkedAt = System.currentTimeMillis()))
                        }
                        _artistImages.value = ArtistImageState(running = true, done = i + 1, total = todo.size, found = found, skipped = skipped)
                    }
                    _artistImages.value = ArtistImageState(done = todo.size, total = todo.size, found = found, skipped = skipped)
                    pruneArtistArt()
                } catch (e: CancellationException) {
                    _artistImages.update { it.copy(running = false) }
                    throw e
                } catch (e: Exception) {
                    // Sin red o un servicio caído: lo que falta se busca la próxima vez.
                    _artistImages.update {
                        it.copy(running = false, error = if (e is ArtistWeb.Busy) tr("MusicBrainz está saturado", "MusicBrainz is overloaded") else e.message ?: e.javaClass.simpleName)
                    }
                }
            }
        }
    }

    /** Una foto elegida por el usuario para el artista [key]: pasa delante de todo (D-129). */
    fun setArtistPhoto(key: String, bytes: ByteArray) = scope.launch {
        val path = artistArt.save(bytes) ?: return@launch
        val old = dao.artistImage(key) ?: ArtistImageEntity(key)
        dao.putArtistImage(old.copy(userPath = path, userAlbumKey = null))
        pruneArtistArt()
    }

    /** La portada de un álbum como imagen del artista [key]. */
    fun setArtistAlbum(key: String, albumId: Long) = scope.launch {
        val album = dao.albumEntity(albumId) ?: return@launch
        val old = dao.artistImage(key) ?: ArtistImageEntity(key)
        dao.putArtistImage(old.copy(userAlbumKey = album.key, userPath = null))
        pruneArtistArt()
    }

    /** Vuelve a lo automático (internet si está activo; si no, el último álbum o el mosaico). */
    fun clearArtistChoice(key: String) = scope.launch {
        val old = dao.artistImage(key) ?: return@launch
        dao.putArtistImage(old.copy(userPath = null, userAlbumKey = null))
        pruneArtistArt()
    }

    private fun pruneArtistArt() = runCatching { artistArt.prune(dao.artistImagePaths()) }

    /** Búsqueda por palabras (prefijos): "beat abb" encuentra "Abbey Road" de The Beatles. */
    /** Buscar en toda la biblioteca o, con [kind], solo en lo de ese tipo de fuente (OWN_KIND: lo propio, todo menos Tidal). */
    fun search(text: String, kind: String? = null) = if (kind == null) dao.search(ftsQuery(text)) else dao.searchIn(ftsQuery(text), kind)
    fun searchArtists(text: String, kind: String? = null) =
        if (kind == null) dao.searchArtists(likePattern(text)) else dao.searchArtistsIn(likePattern(text), kind)
    fun searchAlbums(text: String, kind: String? = null) =
        if (kind == null) dao.searchAlbums(likePattern(text)) else dao.searchAlbumsIn(likePattern(text), kind)

    // ------------------------------------------------------------------ opciones por fuente (D-122)

    private val _regrouping = MutableStateFlow(false)
    /** Se está reagrupando la biblioteca tras cambiar una opción (segundos, sin red). */
    val regrouping: StateFlow<Boolean> = _regrouping

    /** Organizar la fuente por etiquetas o por carpetas: solo se reagrupa lo guardado, no se vuelve a escanear. */
    fun setOrganizeBy(sourceId: Long, organizeBy: String) = scope.launch {
        if (dao.source(sourceId)?.organizeBy == organizeBy) return@launch
        dao.setOrganizeBy(sourceId, organizeBy)
        regroupNow(listOf(sourceId))
    }

    /** Portada preferida de la fuente: baja la que falte, una por carpeta (con el escaneo de esa fuente detenido). */
    fun setCoverFrom(sourceId: Long, coverFrom: String) {
        scope.launch {
            if (dao.source(sourceId)?.coverFrom == coverFrom) return@launch
            dao.setCoverFrom(sourceId, coverFrom)
            refreshCovers(sourceId)
        }
    }

    private fun refreshCovers(sourceId: Long) = runJob(sourceId) { s, report -> scanner.refreshCovers(sourceId, sourceOf(s), report) }

    private fun regroup(sourceIds: List<Long>?) { scope.launch { regroupNow(sourceIds) } }

    /**
     * Vuelve a armar canciones, álbumes y artistas desde las copias guardadas (D-122). Las portadas se conservan por
     * carpeta. Las descargas e historial van por copia, así que no se pierden.
     */
    internal suspend fun regroupNow(sourceIds: List<Long>?) = withContext(Dispatchers.IO) {
        _regrouping.value = true
        try {
            val ids = sourceIds ?: dao.sources().map { it.id }
            if (ids.isEmpty()) return@withContext
            Librarian.regroup(db, ids) { mergeDuplicates }
            playlists.rematch()
        } finally {
            _regrouping.value = false
        }
    }

    // ------------------------------------------------------------------ historial (fase 3d)

    /** Anota que sonó [p] (desde la biblioteca). Se guardan los últimos 2 años. */
    fun recordPlay(p: Playable) {
        if (!_keepHistory.value) return
        val c = p.copy ?: return
        scope.launch {
            dao.insertPlay(app.nimbeat.library.db.PlayEntity(sourceId = c.sourceId, location = c.location, playedAt = System.currentTimeMillis()))
            dao.deletePlaysBefore(System.currentTimeMillis() - 730L * 24 * 3600 * 1000)
        }
    }

    fun clearHistory() = scope.launch { dao.clearPlays() }

    /** Guarda lo que el motor encontró al analizar una copia mientras sonaba (D-140). */
    fun saveAnalysis(a: AnalysisEntity) = scope.launch {
        if (a.instanceId <= 0) return@launch
        val inst = dao.instanceById(a.instanceId) ?: return@launch
        if (inst.rev == a.rev) dao.insertAnalysis(a)
    }

    /** El análisis guardado de esa copia, si sigue al día con el archivo. */
    suspend fun analysisOf(instanceId: Long, rev: String): AnalysisEntity? = withContext(Dispatchers.IO) {
        dao.analysisOf(instanceId)?.takeIf { it.rev == rev }
    }

    /** Cuántas copias son MQA y cuántas tienen algo dudoso (Ajustes › Biblioteca). */
    /** Canciones MQA encontradas y copias que falta revisar (D-145). */
    suspend fun analysisCounts(): Pair<Int, Int> = withContext(Dispatchers.IO) { dao.mqaCount() to dao.mqaPendingCount() }

    /** Me gusta (D-127). Si la canción tiene copia en Tidal, también se marca en la cuenta (D-132). */
    fun setLiked(trackId: Long, liked: Boolean) = scope.launch {
        if (liked) dao.like(trackId, System.currentTimeMillis()) else dao.unlike(trackId)
        tidal.likeChanged(trackId, liked)
    }

    /**
     * Orden de las copias (D-53): la que está en el teléfono (o la de mejor calidad con [preferQuality]). Tidal va
     * al final (D-132): si tienes la canción en el teléfono o en Dropbox, suena tu copia. Con "Preferir Tidal" va
     * primero mientras haya conexión.
     */
    private fun copyOrder(kind: (InstanceEntity) -> String?, offline: Map<Long, OfflineEntity>, policy: CopyPolicy = CopyPolicy()): Comparator<InstanceEntity> {
        val onDevice = { i: InstanceEntity -> kind(i) == SourceKind.LOCAL || i.id in offline }
        val own = { i: InstanceEntity -> kind(i) != SourceKind.TIDAL }
        fun settings(): Comparator<InstanceEntity> {
            val tidalFirst = tidal.tidalFirst()
            val first = compareBy<InstanceEntity> { own(it) != tidalFirst }
            return first.then(if (preferQuality) QUALITY.then(compareBy(onDevice)) else compareBy(onDevice).then(QUALITY))
        }
        // D-147: el modo de la cola o la regla de la playlist. Mayor = preferida.
        val order = when (policy.mode) {
            CopyMode.SETTINGS -> settings()
            CopyMode.DEVICE, CopyMode.DEVICE_ONLY -> compareBy(own).then(compareBy(onDevice)).then(QUALITY)
            CopyMode.QUALITY -> QUALITY.then(compareBy(onDevice)).then(compareBy(own))
            CopyMode.SAVE_DATA -> compareBy(onDevice).thenByDescending<InstanceEntity> { dataCost(it, kind(it)) }.then(compareBy(own))
            CopyMode.ORDER -> compareBy<InstanceEntity> { i -> policy.order.indexOf(i.sourceId).let { if (it < 0) Int.MIN_VALUE else -it } }.then(settings())
        }
        return order.thenBy { kind(it) == SourceKind.LOCAL }
    }

    /** Lo que cuesta en datos traer una copia (kbps): Tidal en "Ahorrar datos" llega en AAC 320. */
    private fun dataCost(i: InstanceEntity, kind: String?): Int = when {
        kind == SourceKind.TIDAL -> 320
        i.bitrateKbps > 0 -> i.bitrateKbps
        else -> (i.sampleRate.toLong() * maxOf(i.bitDepth, 16) * maxOf(i.channels, 2) / 1000).toInt()
    }

    /**
     * Las copias que pueden sonar con [policy], de la preferida a la última (D-147): la fijada primero; sin conexión o con
     * "Solo en el teléfono", solo las del teléfono. Después de la primera vienen los respaldos si una falla.
     */
    private fun candidates(instances: List<InstanceEntity>, kind: (InstanceEntity) -> String?, offline: Map<Long, OfflineEntity>, policy: CopyPolicy, online: Boolean): List<InstanceEntity> {
        val onDevice = { i: InstanceEntity -> kind(i) == SourceKind.LOCAL || i.id in offline }
        val allowed = if (policy.mode == CopyMode.DEVICE_ONLY || !online) instances.filter(onDevice) else instances
        val sorted = allowed.sortedWith(copyOrder(kind, offline, policy).reversed())
        val pinned = policy.pin?.let { p -> sorted.firstOrNull { it.id == p } } ?: return sorted
        return listOf(pinned) + sorted.filter { it !== pinned }
    }

    /** Hay conexión a internet (D-147: sin ella, solo suenan las copias del teléfono). Las pruebas lo cambian. */
    @Volatile var onlineCheck: () -> Boolean = {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        val caps = cm?.activeNetwork?.let(cm::getNetworkCapabilities)
        @Suppress("DEPRECATION")
        cm == null || caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) ?: (cm.activeNetworkInfo?.isConnected == true)
    }

    fun isOnline(): Boolean = runCatching { onlineCheck() }.getOrDefault(true)

    /** La calidad de Tidal que pide un modo (va en la URI: `?q=`); null = la de la red (Ajustes › Tidal). */
    private fun tidalQualityFor(mode: CopyMode): String? = when (mode) {
        CopyMode.QUALITY -> app.nimbeat.library.tidal.TidalQuality.HI_RES
        CopyMode.SAVE_DATA -> app.nimbeat.library.tidal.TidalQuality.HIGH
        else -> null
    }

    /**
     * Las canciones listas para reproducir, cada una con su copia elegida (D-53): primero la que está en el
     * teléfono (archivo local o descarga vigente), después la de mayor calidad; a igual calidad, la local.
     */
    suspend fun playables(tracks: List<TrackEntity>): List<Playable> = playablesFrom(dao, tracks)

    /**
     * D-53: qué copia suena cuando hay varias. Por defecto, la que ya está en el teléfono (sin gastar datos ni esperar);
     * con [preferQuality], la de mejor calidad aunque haya que traerla de la nube.
     */
    var preferQuality: Boolean
        get() = prefs.getBoolean(PREFER_QUALITY, false)
        set(v) = prefs.edit().putBoolean(PREFER_QUALITY, v).apply()

    /** El nombre propio de una biblioteca (vacío: el automático). */
    fun setLabel(sourceId: Long, label: String?) = scope.launch { dao.setSourceLabel(sourceId, label?.trim()?.takeIf { it.isNotEmpty() }) }

    /** Archivos de playlist (M3U, M3U8, PLS) dentro de las carpetas de Dropbox conectadas. */
    suspend fun dropboxPlaylistFiles(): List<Pair<Long, DropboxEntry>> = withContext(Dispatchers.IO) {
        dao.sources().filter { it.kind == SourceKind.DROPBOX }.flatMap { s ->
            val client = dropbox.client(s.account)
            val out = ArrayList<Pair<Long, DropboxEntry>>()
            var page = client.listFolder(s.root, recursive = true)
            while (true) {
                page.entries.filter { !it.deleted && it.pathLower.substringAfterLast('.', "") in PlaylistFiles.EXTENSIONS }.forEach { out += s.id to it }
                if (!page.hasMore) break
                page = client.listFolderContinue(page.cursor)
            }
            out
        }.sortedBy { it.second.pathLower }
    }

    fun importDropboxPlaylist(sourceId: Long, entry: DropboxEntry) = scope.launch {
        val s = dao.sources().firstOrNull { it.id == sourceId } ?: return@launch
        playlists.importDropbox(dropbox.client(s.account), entry.id, entry.size)
    }

    /** Una copia de una canción, para mostrar en las playlists (D-131): de dónde, en qué calidad y si es la que suena. */
    data class TrackCopy(
        val sourceId: Long, val source: String, val cloud: Boolean, val format: String, val rate: Int, val bits: Int,
        val kbps: Int, val downloaded: Boolean, val plays: Boolean,
        /** Tipo de la fuente (Teléfono, Dropbox, Tidal): da el color y la sigla de la copia. */
        val kind: String = if (cloud) SourceKind.DROPBOX else SourceKind.LOCAL,
        /** La instancia (para fijarla o elegirla en la cola, D-147). */
        val instanceId: Long = 0,
        /** Fijada en la playlist. */
        val pinned: Boolean = false,
        /** No puede sonar ahora con la regla (sin conexión o "Solo en el teléfono"). */
        val blocked: Boolean = false,
        /** D-148: la calidad de la descarga, si está descargada. */
        val offlineNote: String = "",
        /** Color estable de la fuente (D-175). */
        val colorIndex: Int = -1,
    )

    /** Cómo se ve una canción en una playlist: imagen (portada, si no la foto del artista) y sus copias. */
    data class TrackLook(val art: String?, val artistPhoto: Boolean, val copies: List<TrackCopy>)

    /** [TrackLook] de cada canción [ids], con la copia que sonaría según "Copia que suena" (D-53). */
    suspend fun looksOf(ids: Collection<Long>, policyOf: (Long) -> CopyPolicy = { CopyPolicy() }): Map<Long, TrackLook> = withContext(Dispatchers.IO) {
        val sources = dao.sources().associateBy { it.id }
        val kind = { i: InstanceEntity -> sources[i.sourceId]?.kind }
        val web = artistWebEnabled
        val online = isOnline()
        ids.distinct().chunked(900).flatMap { dao.tracks(it) }.associate { t ->
            val instances = dao.instancesOf(t.id).filter { sources[it.sourceId] != null }
            val offline = validOffline(dao, instances)
            val policy = policyOf(t.id)
            // D-147: primero las que pueden sonar con la regla (la fijada al principio), después las bloqueadas.
            val ok = candidates(instances, kind, offline, policy, online)
            val best = ok.firstOrNull()
            val ordered = ok + instances.filter { it !in ok }.sortedWith(copyOrder(kind, offline, policy).reversed())
            val copies = ordered.map { i ->
                val s = sources.getValue(i.sourceId)
                TrackCopy(i.sourceId, s.label ?: when (s.kind) { SourceKind.DROPBOX -> "Dropbox"; SourceKind.TIDAL -> "Tidal"; SourceKind.LOCAL -> "Teléfono"; else -> s.name.substringBefore(" · ") }, s.kind != SourceKind.LOCAL,
                    i.format, i.sampleRate, i.bitDepth, i.bitrateKbps, i.id in offline, i === best, s.kind,
                    instanceId = i.id, pinned = i.id == policy.pin, blocked = i !in ok, offlineNote = offlineNote(offline[i.id]),
                    colorIndex = s.colorIndex)
            }
            val cover = dao.artOf(t.albumId)
            val photo = if (cover == null) dao.mainArtistKey(t.id)?.let(dao::artistImage)?.let { im ->
                im.userPath ?: im.userAlbumKey?.let { k -> dao.albumByKey(k)?.artPath } ?: im.webPath?.takeIf { web }
            }?.takeIf { File(it).exists() } else null
            t.id to TrackLook(cover ?: photo, cover == null && photo != null, copies)
        }
    }

    /** Las canciones [ids] en ese orden, listas para reproducir. */
    suspend fun playablesOf(ids: List<Long>, policy: CopyPolicy = CopyPolicy(), pins: Map<Long, Long> = emptyMap()): List<Playable> = withContext(Dispatchers.IO) {
        val byId = ids.chunked(900).flatMap { dao.tracks(it) }.associateBy { it.id }
        playablesFrom(dao, ids.mapNotNull { byId[it] }) { t -> pins[t.id]?.let { policy.copy(pin = it) } ?: policy }
    }

    /** Vuelve a elegir la copia de cada canción con su regla (al cambiar el modo de la cola, D-147). */
    suspend fun resolve(items: List<Pair<Long, CopyPolicy>>): List<Playable?> = withContext(Dispatchers.IO) {
        val byId = items.map { it.first }.distinct().chunked(900).flatMap { dao.tracks(it) }.associateBy { it.id }
        items.map { (id, policy) -> byId[id]?.let { t -> playablesFrom(dao, listOf(t)) { policy }.firstOrNull() } }
    }

    /** Las fuentes conectadas, para elegir un orden propio (D-147). */
    suspend fun sourceList(): List<SourceEntity> = withContext(Dispatchers.IO) { dao.sources() }

    /** La regla de copia de una playlist (D-147); "Según ajustes" si no tiene. */
    suspend fun playlistPolicy(playlistId: Long): CopyPolicy = withContext(Dispatchers.IO) {
        val p = dao.playlist(playlistId) ?: return@withContext CopyPolicy()
        CopyPolicy(CopyMode.of(p.copyRule), CopyPolicy.parseOrder(p.copyOrder))
    }

    fun setPlaylistPolicy(playlistId: Long, policy: CopyPolicy) = scope.launch(Dispatchers.IO) {
        dao.setPlaylistCopyRule(playlistId, if (policy.mode == CopyMode.SETTINGS) "" else policy.mode.name, CopyPolicy.formatOrder(policy.order))
    }

    /** Fija (o suelta, con null) la copia de una canción dentro de una playlist (D-147). */
    fun pinPlaylistItem(itemId: Long, instanceId: Long?) = scope.launch(Dispatchers.IO) { dao.pinPlaylistItem(itemId, instanceId) }

    /** Metadatos de una canción en todas sus copias, la que suena primero al principio (D-144). */
    /**
     * Para el menú de una canción (D-144): si se puede descargar (tiene copia en una nube propia o un servidor y ninguna
     * en el teléfono) y si ya está descargada.
     */
    suspend fun downloadState(trackId: Long): TrackDownload = withContext(Dispatchers.IO) {
        val sources = dao.sources().associateBy { it.id }
        val instances = dao.instancesOf(trackId).filter { sources[it.sourceId] != null }
        val kinds = instances.map { sources.getValue(it.sourceId).kind }
        val offline = validOffline(dao, instances).isNotEmpty()
        // D-148: Tidal también se descarga (dentro de la app) mientras haya sesión.
        val remote = kinds.any { it != SourceKind.LOCAL && (it != SourceKind.TIDAL || tidal.state.value.connected) }
        TrackDownload(canDownload = remote && SourceKind.LOCAL !in kinds && !offline, offline = offline)
    }

    suspend fun songDetails(trackId: Long): SongDetails? = withContext(Dispatchers.IO) {
        val t = dao.track(trackId) ?: return@withContext null
        val sources = dao.sources().associateBy { it.id }
        val instances = dao.instancesOf(t.id).filter { sources[it.sourceId] != null }
        val offline = validOffline(dao, instances)
        val kind = { i: InstanceEntity -> sources[i.sourceId]?.kind }
        // Como en [looksOf]: primero las que pueden sonar ahora y después las bloqueadas.
        val ok = candidates(instances, kind, offline, CopyPolicy(), isOnline())
        val ordered = ok + instances.filter { it !in ok }.sortedWith(copyOrder(kind, offline).reversed())
        val copies = ordered.map { i ->
            val s = sources.getValue(i.sourceId)
            val quality = if (s.kind == SourceKind.TIDAL) tidal.audioFor(TidalQualityRef(i.sourceId, i.location, i.rev)) else null
            CopyDetails(i, s.label ?: s.name, s.kind, i.id in offline, dao.analysisOf(i.id)?.takeIf { it.rev == i.rev }, offlineNote(offline[i.id]), s.colorIndex, quality,
                plays = i === ok.firstOrNull(), blocked = i !in ok, sourceRoot = s.root, sourceAccount = s.account, sourceLabel = s.label)
        }
        val lyrics = runCatching { dao.lyricsOf(t.matchKey)?.source }.getOrNull()
        SongDetails(t, copies, lyrics, reasonOf(ok, instances.size) { kind(it) == SourceKind.LOCAL || it.id in offline }, matchOf(instances))
    }

    /** Por qué suena la primera de [ok] (las que pueden sonar, en orden) y no la segunda. */
    private fun reasonOf(ok: List<InstanceEntity>, total: Int, onDevice: (InstanceEntity) -> Boolean): CopyReason? {
        val first = ok.firstOrNull()?.takeIf { total > 1 } ?: return null
        val second = ok.getOrNull(1) ?: return CopyReason.ONLY_ONE
        val quality = QUALITY.compare(first, second)
        return when {
            onDevice(first) && !onDevice(second) && (!preferQuality || quality == 0) -> CopyReason.ON_DEVICE
            quality > 0 -> CopyReason.BEST_QUALITY
            else -> CopyReason.SETTINGS
        }
    }

    private fun matchOf(copies: List<InstanceEntity>): CopyMatch? = when {
        copies.size < 2 -> null
        copies.map { it.mbRecording }.distinct().let { it.size == 1 && it[0].isNotEmpty() } -> CopyMatch.MUSICBRAINZ
        copies.map { it.isrc }.distinct().let { it.size == 1 && it[0].isNotEmpty() } -> CopyMatch.ISRC
        else -> CopyMatch.TAGS
    }

    fun songDetailsChanges(trackId: Long): Flow<SongDetails?> = tidal.audioQualityChanges.map { songDetails(trackId) }

    fun tidalSongAudio(trackId: Long) = tidalAudio(dao.tidalFormatsOfTrack(trackId))
    fun tidalAlbumAudio(albumId: Long) = tidalAudio(dao.tidalFormatsOfAlbum(albumId))

    private fun tidalAudio(refs: Flow<List<TidalQualityRef>>): Flow<TidalAudioFormat?> =
        combine(refs.distinctUntilChanged(), tidal.audioQualityChanges) { copies, (quality) ->
            copies.asSequence().mapNotNull { tidal.audioFor(it, quality).actual }.filter { it.codec.isNotEmpty() }
                .maxWithOrNull(compareBy<TidalAudioFormat> { app.nimbeat.library.tidal.TidalQuality.rank(it.quality) }
                    .thenBy { it.bitDepth }.thenBy { it.sampleRate })
        }.distinctUntilChanged().flowOn(Dispatchers.IO)

    internal suspend fun playablesFrom(dao: LibraryDao, tracks: List<TrackEntity>, policyOf: (TrackEntity) -> CopyPolicy = { CopyPolicy() }): List<Playable> = withContext(Dispatchers.IO) {
        val sources = dao.sources().associateBy { it.id }
        val kinds = sources.mapValues { it.value.kind }
        val kind = { i: InstanceEntity -> kinds[i.sourceId] }
        val online = isOnline()
        tracks.mapNotNull { t ->
            val instances = dao.instancesOf(t.id).filter { kinds[it.sourceId] != null }
            if (instances.isEmpty()) return@mapNotNull null
            val offline = validOffline(dao, instances)
            val policy = policyOf(t)
            val best = candidates(instances, kind, offline, policy, online).firstOrNull()
            // Sin copia que pueda sonar ahora: entra igual (atenuada, se salta) con la que sonaría con conexión.
                ?: return@mapNotNull playableOf(dao, t, instances.maxWith(copyOrder(kind, offline, policy)), sources, offline, policy.mode).copy(available = false)
            playableOf(dao, t, best, sources, offline, policy.mode)
        }
    }

    private fun playableOf(dao: LibraryDao, t: TrackEntity, best: InstanceEntity, sources: Map<Long, SourceEntity>, offline: Map<Long, OfflineEntity>, mode: CopyMode): Playable {
        val s = sources.getValue(best.sourceId)
        val q = if (s.kind == SourceKind.TIDAL) tidalQualityFor(mode) else null
        // D-148: en "Máxima calidad" con conexión, una descarga reducida no reemplaza al original.
        val o = offline[best.id]?.takeIf { mode != CopyMode.QUALITY || DownloadQuality.of(it.quality) == DownloadQuality.MAX || !isOnline() }
        val uri = o?.let { Uri.fromFile(File(it.path)).toString() }
            ?: q?.let { Uri.parse(best.uri).buildUpon().appendQueryParameter("q", it).build().toString() } ?: best.uri
        val copy = CopyInfo(
            best.sourceId, best.location, s.name, s.kind, best.path, best.format, best.sampleRate, best.bitDepth,
            best.channels, best.bitrateKbps, best.size, t.year, o != null, best.id, best.rev, offlineNote(o), s.colorIndex,
        )
        return Playable(t.id, uri, t.title, t.artist, t.album, dao.artOf(t.albumId), t.durationMs, best.folder, copy)
    }

    /**
     * La copia que sigue cuando una falla (D-147): la siguiente según [policy], sin las ya probadas ([tried], ids de
     * instancia). Null si no queda ninguna.
     */
    suspend fun alternative(trackId: Long, policy: CopyPolicy, tried: Set<Long>): Playable? = withContext(Dispatchers.IO) {
        val t = dao.track(trackId) ?: return@withContext null
        val sources = dao.sources().associateBy { it.id }
        val kind = { i: InstanceEntity -> sources[i.sourceId]?.kind }
        val instances = dao.instancesOf(t.id).filter { sources[it.sourceId] != null && it.id !in tried }
        val offline = validOffline(dao, instances)
        val next = candidates(instances, kind, offline, policy.copy(pin = policy.pin?.takeIf { it !in tried }), isOnline()).firstOrNull()
            ?: return@withContext null
        playableOf(dao, t, next, sources, offline, policy.mode)
    }

    /** Las copias de una canción, la que sonaría con [policy] primero (para elegir otra en la cola, D-147). */
    suspend fun copiesOf(trackId: Long, policy: CopyPolicy = CopyPolicy()): List<TrackCopy> =
        looksOf(listOf(trackId)) { policy }[trackId]?.copies.orEmpty()

    /** Una canción con una copia concreta ([instanceId]), para "Usar esta copia" en la cola. */
    suspend fun playableWith(trackId: Long, instanceId: Long, mode: CopyMode = CopyMode.SETTINGS): Playable? = withContext(Dispatchers.IO) {
        val t = dao.track(trackId) ?: return@withContext null
        val sources = dao.sources().associateBy { it.id }
        val inst = dao.instancesOf(t.id).firstOrNull { it.id == instanceId && sources[it.sourceId] != null } ?: return@withContext null
        playableOf(dao, t, inst, sources, validOffline(dao, listOf(inst)), mode)
    }

    /**
     * La descarga que sirve al abrir la copia de la nube: la de calidad máxima, o cualquiera sin conexión. Si la copia
     * se pidió por la nube teniendo una descarga reducida, es porque se quiere el original (D-148, "Máxima calidad").
     */
    private fun fullOffline(inst: InstanceEntity): OfflineEntity? =
        validOffline(dao, listOf(inst))[inst.id]?.takeIf { DownloadQuality.of(it.quality) == DownloadQuality.MAX || !isOnline() }

    /** instancia → descarga, solo las que siguen al día con la nube y existen. */
    private fun validOffline(dao: LibraryDao, instances: List<InstanceEntity>): Map<Long, OfflineEntity> {
        if (instances.isEmpty()) return emptyMap()
        val byId = instances.associateBy { it.id }
        return dao.offlineOf(instances.map { it.id })
            .filter { o -> byId[o.instanceId]?.rev == o.rev && File(o.path).exists() }
            .associateBy { it.instanceId }
    }

    /**
     * Un descriptor para que el motor abra una copia de la nube: la descarga si existe; si no, streaming (2c): se lee
     * mientras baja, desde la caché si ya se escuchó entera. Null si esa copia ya no está; si falló (sin conexión, sin
     * permiso, el servidor pide esperar), lanza el motivo: quien reproduce decide si reintentar (D-342).
     */
    suspend fun open(uri: Uri): ParcelFileDescriptor? {
        if (uri.scheme == Tidal.SCHEME) {
            // D-148: lo descargado de Tidal suena desde el teléfono (la descarga reducida, solo sin conexión).
            val sourceId = uri.authority?.toLongOrNull()
            val trackId = uri.pathSegments.firstOrNull()
            if (sourceId != null && trackId != null) withContext(Dispatchers.IO) {
                dao.instance(sourceId, trackId)?.let(::fullOffline)?.let { ParcelFileDescriptor.open(File(it.path), ParcelFileDescriptor.MODE_READ_ONLY) }
            }?.let { return it }
            return tidal.open(uri)
        }
        if (uri.scheme == Servers.SCHEME || uri.scheme == Network.SCHEME) return openOther(uri)
        if (uri.scheme != DropboxSource.SCHEME) return null
        val sourceId = uri.authority?.toLongOrNull() ?: return null
        val id = uri.pathSegments.firstOrNull() ?: return null
        return withContext(Dispatchers.IO) {
            val s = dao.source(sourceId) ?: return@withContext null
            val inst = dao.instance(sourceId, id) ?: return@withContext null
            fullOffline(inst)?.let { return@withContext ParcelFileDescriptor.open(File(it.path), ParcelFileDescriptor.MODE_READ_ONLY) }
            val ext = inst.path.substringAfterLast('.', "bin").lowercase()
            val client = dropbox.client(s.account)
            streamCache.open(streamKey(inst), ext, inst.size, object : RangeFetcher {
                override suspend fun fetch(offset: Long, consume: (java.io.InputStream) -> Unit) = client.fetchFrom(id, offset, consume)
                override fun waiting() = client.waiting()
            })
        }
    }

    /** Servidores y carpetas de red: la descarga si existe; si no, por la caché de streaming. */
    private suspend fun openOther(uri: Uri): ParcelFileDescriptor? = withContext(Dispatchers.IO) {
        val sourceId = uri.authority?.toLongOrNull() ?: return@withContext null
        val location = uri.pathSegments.joinToString("/").ifEmpty { return@withContext null }
        val s = dao.source(sourceId) ?: return@withContext null
        val inst = dao.instance(sourceId, location) ?: return@withContext null
        fullOffline(inst)?.let { return@withContext ParcelFileDescriptor.open(File(it.path), ParcelFileDescriptor.MODE_READ_ONLY) }
        if (s.kind in SourceKind.SERVERS) servers.open(inst) else network.open(s, inst, streamKey(inst))
    }

    /**
     * Enlace directo de la nube para un equipo de la red (Chromecast, D-124). Null si la copia está descargada en el
     * teléfono (entonces la entrega el teléfono) o si no se pudo pedir.
     */
    suspend fun directLink(uri: Uri): String? {
        if (uri.scheme == Servers.SCHEME) return withContext(Dispatchers.IO) {
            val sourceId = uri.authority?.toLongOrNull() ?: return@withContext null
            val inst = dao.instance(sourceId, uri.pathSegments.joinToString("/")) ?: return@withContext null
            if (validOffline(dao, listOf(inst)).isNotEmpty()) null else servers.directLink(inst)
        }
        if (uri.scheme != DropboxSource.SCHEME) return null
        val sourceId = uri.authority?.toLongOrNull() ?: return null
        val id = uri.pathSegments.firstOrNull() ?: return null
        return withContext(Dispatchers.IO) {
            val s = dao.source(sourceId) ?: return@withContext null
            val inst = dao.instance(sourceId, id) ?: return@withContext null
            if (validOffline(dao, listOf(inst)).isNotEmpty()) return@withContext null
            runCatching { dropbox.client(s.account).temporaryLink(id) }.getOrNull()
        }
    }

    /** Ocupación de la caché de streaming en bytes. */
    suspend fun streamCacheUsed(): Long = withContext(Dispatchers.IO) { streamCache.usedBytes() }

    fun clearStreamCache() = scope.launch { streamCache.clear() }

    private fun dropboxListing(sourceId: Long) = File(context.filesDir, "dropbox/$sourceId.list")

    // ------------------------------------------------------------------ letras (D-133)

    private fun instanceOf(r: LyricsRequest): InstanceEntity? {
        val sid = r.sourceId ?: return null
        return dao.instanceAt(sid, r.location ?: return null)
    }

    /** La letra incrustada en la copia que suena: del teléfono (archivo o descarga) o leyendo solo las etiquetas en la nube. */
    private suspend fun embeddedLyrics(r: LyricsRequest): String? = withContext(Dispatchers.IO) {
        val uri = Uri.parse(r.uri)
        if (uri.scheme == "file" || uri.scheme == "content") {
            return@withContext LocalFolderSource(context, uri).open(SourceFile("", r.uri, "", 0, "")) { AudioTagReader.read(it, false)?.tags?.lyrics }
        }
        val inst = instanceOf(r) ?: return@withContext null
        val s = dao.source(inst.sourceId)?.takeIf { it.kind != SourceKind.TIDAL } ?: return@withContext null
        sourceOf(s).open(SourceFile(inst.location, inst.uri, inst.path, inst.size, inst.rev)) { AudioTagReader.read(it, false)?.tags?.lyrics }
    }

    /** El archivo .lrc con el mismo nombre, en la misma carpeta (teléfono o Dropbox). */
    private suspend fun sidecarLyrics(r: LyricsRequest): String? = withContext(Dispatchers.IO) {
        val inst = instanceOf(r) ?: return@withContext null
        val s = dao.source(inst.sourceId) ?: return@withContext null
        val max = 512 * 1024
        when (s.kind) {
            SourceKind.LOCAL -> {
                val id = inst.location.substringBeforeLast('.', "").takeIf { it.isNotEmpty() } ?: return@withContext null
                val doc = android.provider.DocumentsContract.buildDocumentUriUsingTree(Uri.parse(s.root), "$id.lrc")
                runCatching { context.contentResolver.openInputStream(doc)?.use { String(it.readNBytesCompat(max), Charsets.UTF_8) } }.getOrNull()
            }
            SourceKind.DROPBOX -> {
                if (!dropbox.hasLogin(s.account)) return@withContext null
                val rel = inst.path.substringBeforeLast('.', "").takeIf { it.isNotEmpty() } ?: return@withContext null
                val path = s.root.trimEnd('/') + "/" + rel + ".lrc"
                runCatching {
                    var bytes = ByteArray(0)
                    dropbox.client(s.account).fetchFrom(path, 0) { input -> bytes = input.readNBytesCompat(max) }
                    String(bytes, Charsets.UTF_8)
                }.getOrNull()
            }
            in SourceKind.NETWORK -> {
                val rel = inst.location.substringBeforeLast('.', "").takeIf { it.isNotEmpty() } ?: return@withContext null
                network.small(s, "$rel.lrc", max)?.let { String(it, Charsets.UTF_8) }
            }
            else -> null
        }?.trimStart('\uFEFF')
    }

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (out.size() < max) {
            val n = read(buf, 0, minOf(buf.size, max - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun sourceOf(s: SourceEntity): LibrarySource = when (s.kind) {
        SourceKind.LOCAL -> LocalFolderSource(context, Uri.parse(s.root))
        SourceKind.DROPBOX -> {
            if (!dropbox.hasLogin(s.account)) throw Scanner.SourceFailure(DropboxSource.RECONNECT)
            DropboxSource(s.id, s.root, dropbox.client(s.account), dropboxListing(s.id))
        }
        in SourceKind.NETWORK -> network.source(s)
        else -> error(tr("Fuente ${s.kind} todavía no disponible", "Source ${s.kind} isn't available yet"))
    }

    private fun folderName(tree: Uri): String =
        DocumentsContract.getTreeDocumentId(tree).substringAfterLast(':').substringAfterLast('/').ifBlank { "Teléfono" }

    companion object {
        fun ftsQuery(text: String): String = Names.key(text).split(' ').filter { it.isNotEmpty() }.joinToString(" ") { "$it*" }
        /** Para buscar en las claves normalizadas: "%te%para%" (sin tildes ni signos). */
        fun likePattern(text: String): String = Names.key(text).split(' ').filter { it.isNotEmpty() }.joinToString("%", "%", "%")
        private const val MERGE = "mergeDuplicates"
        private const val RESUME_MS = 5_000L
        private const val MAX_RESUME_MS = 5 * 60_000L
        private const val PREFER_QUALITY = "preferQuality"
        private const val DOWNLOAD_QUALITY = "downloadQuality"
        private const val TIDAL_RECHECK_MS = 30L * 24 * 3600 * 1000
        private const val ARTIST_WEB = "artistWeb"
        private const val FANART_KEY = "fanart.tv"
        /** Formatos sin pérdida (D-128). */
        val LOSSLESS = setOf("FLAC", "WAV", "W64", "AIFF", "ALAC", "APE", "WV", "TTA", "DSF", "DFF")
        /** Calidad de una copia: sin pérdida, después frecuencia × bits, después bitrate. */
        val QUALITY = compareBy<InstanceEntity>({ it.format in LOSSLESS }, { it.sampleRate.toLong() * maxOf(it.bitDepth, 1) }, { it.bitrateKbps })
        /** Identifica una versión concreta de un archivo de la nube en la caché. */
        fun streamKey(i: InstanceEntity) = "${i.sourceId}|${i.location}|${i.rev}"
        private const val CACHE_LIMIT = "streamCacheMb"
        const val DEFAULT_CACHE_MB = 2048L
    }
}
