package app.nimbeat.library.tidal

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.ParcelFileDescriptor
import app.nimbeat.library.tr
import app.nimbeat.library.ArtStore
import app.nimbeat.library.Librarian
import app.nimbeat.library.db.InstanceEntity
import app.nimbeat.library.db.LibraryDatabase
import app.nimbeat.library.db.PlaylistOrigin
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.TidalChangeEntity
import app.nimbeat.library.db.TidalPinEntity
import app.nimbeat.library.db.TidalKeptEntity
import app.nimbeat.library.playlists.Candidate
import app.nimbeat.library.playlists.ImportedPlaylist
import app.nimbeat.library.playlists.Playlists
import app.nimbeat.library.scan.ScanState
import app.nimbeat.library.stream.StreamCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Lo que muestra la tarjeta de Tidal en Ajustes y Biblioteca. */
data class TidalState(
    /** El APK incluye al menos un método de acceso completo. */
    val available: Boolean = false,
    val connected: Boolean = false,
    /** Login web: el único que da Hi-Res. */
    val hiRes: Boolean = false,
    val sourceId: Long? = null,
    val syncing: Boolean = false,
    val lastSyncAt: Long = 0,
    val error: String? = null,
    val tracks: Int = 0,
    val albums: Int = 0,
    val artists: Int = 0,
    val playlists: Int = 0,
)

/** Qué tiene marcado la cuenta, para los corazones y los botones "Seguir" y "Agregar". */
/** Lo de Tidal agregado a la biblioteca sin me gusta (D-143). */
data class TidalKept(val tracks: Set<Long> = emptySet(), val albums: Set<Long> = emptySet())

data class TidalFavorites(val tracks: Set<Long> = emptySet(), val albums: Set<Long> = emptySet(), val artists: Set<Long> = emptySet())

/**
 * La fuente Tidal (D-132). Lleva a la biblioteca de Nimbeat las canciones con me gusta, los álbumes favoritos, las
 * playlists (propias y favoritas) y, si se eligió, los álbumes de los artistas seguidos. Las playlists de la cuenta se
 * reflejan como playlists de solo lectura. Los me gusta van en las dos direcciones: un cambio en Nimbeat se envía a
 * Tidal (si no hay conexión, espera) y uno en Tidal llega en la siguiente sincronización (al abrir y cada 15 minutos).
 *
 * No hay descargas: Tidal no permite guardar copias. Se escucha por streaming, con la misma caché que Dropbox.
 */
class Tidal internal constructor(
    private val context: Context,
    private val db: LibraryDatabase,
    private val http: OkHttpClient,
    keys: TidalKeys,
    private val credentials: app.nimbeat.library.Credentials,
    private val art: ArtStore,
    private val playlists: Playlists,
    private val streamCache: StreamCache,
    private val scope: CoroutineScope,
    private val mergeDuplicates: () -> Boolean,
    /** Progreso de la sincronización, en el mismo lugar que el escaneo de las otras fuentes. */
    private val report: (Long, ScanState) -> Unit,
    /** Tras sincronizar: volver a emparejar playlists y limpiar portadas. */
    private val afterSync: () -> Unit,
    apiBase: String? = null,
    authBase: String? = null,
) {
    private val dao = db.dao()
    private val prefs = context.getSharedPreferences("tidal", Context.MODE_PRIVATE)
    private val dir = File(context.filesDir, "tidal").apply { mkdirs() }
    private val imageDir = File(context.cacheDir, "tidal-img").apply { mkdirs() }
    private val log = TidalLog()

    val deviceAvailable = keys.deviceAvailable
    val pkceAvailable = keys.pkceAvailable

    /** Null si el APK no trae las claves de cliente. */
    val api: TidalApi? = if (!keys.available) null else TidalApi(http, keys, credentials, log,
        apiBase = apiBase ?: "https://api.tidal.com/v1/", authBase = authBase ?: "https://auth.tidal.com/v1/oauth2/")

    /** Pedidos a Tidal (sin tokens), para Ajustes › Diagnóstico. */
    val diagnostics: StateFlow<List<String>> = log.lines

    private val _state = MutableStateFlow(TidalState(available = keys.available))
    val state: StateFlow<TidalState> = _state
    private val _favorites = MutableStateFlow(TidalFavorites())
    val favorites: StateFlow<TidalFavorites> = _favorites
    private val _kept = MutableStateFlow(TidalKept())
    /** Canciones y álbumes agregados a la biblioteca sin me gusta (D-143). */
    val kept: StateFlow<TidalKept> = _kept
    /** Registro ←/→ de me gusta y seguidos. */
    fun changes(limit: Int = 30) = dao.tidalChanges(limit)

    private val lock = Mutex()
    private var job: Job? = null

    init {
        val snap = loadSnapshot()
        if (snap != null) _favorites.value = TidalFavorites(snap.tracks, snap.albums, snap.artists)
        refreshState()
    }

    // ------------------------------------------------------------------ ajustes

    /** "Al seguir un artista": false = solo el artista; true = también sus álbumes. */
    var followAlbums: Boolean
        get() = prefs.getBoolean(FOLLOW_ALBUMS, false)
        set(v) { prefs.edit().putBoolean(FOLLOW_ALBUMS, v).apply(); syncNow() }

    var wifiQuality: String
        get() = prefs.getString(WIFI_QUALITY, TidalQuality.HI_RES)!!
        set(v) { prefs.edit().putString(WIFI_QUALITY, v).apply() }

    var mobileQuality: String
        get() = prefs.getString(MOBILE_QUALITY, TidalQuality.LOSSLESS)!!
        set(v) { prefs.edit().putString(MOBILE_QUALITY, v).apply() }

    /**
     * Calidad elegida en Buscar y en las páginas de Tidal (D-147) para lo que suena desde el catálogo; vacío = según la
     * red (Wi-Fi o datos, arriba).
     */
    var catalogQuality: String
        get() = prefs.getString(CATALOG_QUALITY, "")!!
        set(v) { prefs.edit().putString(CATALOG_QUALITY, v).apply(); _catalogQualityFlow.value = v }

    private val _catalogQualityFlow = MutableStateFlow(prefs.getString(CATALOG_QUALITY, "")!!)
    val catalogQualityFlow: StateFlow<String> = _catalogQualityFlow

    /**
     * "Si la canción también está en tu biblioteca": false = suena tu copia (D-53, Tidal de respaldo);
     * true = suena Tidal, salvo que no haya conexión.
     */
    var preferTidal: Boolean
        get() = prefs.getBoolean(PREFER_TIDAL, false)
        set(v) { prefs.edit().putBoolean(PREFER_TIDAL, v).apply() }

    /** Tidal va primero al elegir la copia: se prefiere y hay conexión. */
    internal fun tidalFirst(): Boolean {
        if (!preferTidal || api?.session?.value == null) return false
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.activeNetwork?.let(cm::getNetworkCapabilities) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    // ------------------------------------------------------------------ cuenta

    fun startPkceLogin(): PkceLogin = requireApi().startPkceLogin()

    /** Termina el login web con la dirección a la que volvió Tidal; crea la fuente y sincroniza. */
    suspend fun finishPkceLogin(login: PkceLogin, redirectUrl: String) {
        requireApi().finishPkceLogin(login, redirectUrl)
        connected()
    }

    suspend fun startDeviceLogin(): DeviceLogin = requireApi().startDeviceLogin()

    suspend fun awaitDeviceLogin(login: DeviceLogin) {
        requireApi().awaitDeviceLogin(login)
        connected()
    }

    private suspend fun connected() {
        val session = requireApi().session.value ?: return
        withContext(Dispatchers.IO) { ensureSource(session) }
        refreshState()
        syncNow()
    }

    /** Cierra la sesión; la biblioteca de Tidal queda (sin sonar) hasta volver a conectar o quitar Tidal. */
    fun logout() {
        job?.cancel()
        api?.logout() ?: credentials.remove(TidalApi.SESSION)
        refreshState()
        onSignedOut()
    }

    /** Al cerrar sesión o quitar Tidal: la biblioteca borra lo descargado de Tidal (D-148). */
    @Volatile var onSignedOut: () -> Unit = {}

    /**
     * Quitar Tidal (lo llama la biblioteca al quitar la fuente): borra las playlists reflejadas, las canciones fijadas,
     * el registro y los datos guardados, y cierra la sesión. Los me gusta siguen en la cuenta de Tidal.
     */
    internal suspend fun forget() = withContext(Dispatchers.IO) {
        job?.cancel()
        onSignedOut()
        lock.withLock {
            dao.playlistsByOrigin(PlaylistOrigin.TIDAL_SYNC).forEach { p -> p.imagePath?.let { File(it).delete() }; dao.deletePlaylist(p.id) }
            dao.clearTidalPins()
            dao.clearTidalKept()
            _kept.value = TidalKept()
            dao.clearTidalChanges()
            dir.deleteRecursively(); dir.mkdirs()
            imageDir.deleteRecursively(); imageDir.mkdirs()
            prefs.edit().remove(LAST_SYNC).remove(COUNTS).apply()
            api?.logout() ?: credentials.remove(TidalApi.SESSION)
            _favorites.value = TidalFavorites()
        }
        refreshState()
    }

    private fun ensureSource(session: TidalSession): Long {
        val account = session.userId.toString()
        val existing = dao.sources().firstOrNull { it.kind == SourceKind.TIDAL }
        if (existing != null && existing.account == account) return existing.id
        if (existing != null) db.runInTransaction { dao.deleteSource(existing.id); Librarian(dao).cleanup() }   // otra cuenta
        return dao.insertSource(SourceEntity(kind = SourceKind.TIDAL, name = "Tidal", root = "", account = account))
    }

    private fun sourceId(): Long? = dao.sources().firstOrNull { it.kind == SourceKind.TIDAL }?.id

    private fun refreshState() = scope.launch {
        loadKept()
        val sid = sourceId()
        val counts = prefs.getString(COUNTS, null)?.split(',')?.mapNotNull { it.toIntOrNull() }.orEmpty()
        val session = api?.session?.value
        _state.update {
            it.copy(available = api != null, connected = session != null && sid != null, hiRes = session?.pkce == true, sourceId = sid,
                lastSyncAt = prefs.getLong(LAST_SYNC, 0),
                tracks = counts.getOrElse(0) { 0 }, albums = counts.getOrElse(1) { 0 }, artists = counts.getOrElse(2) { 0 },
                playlists = counts.getOrElse(3) { 0 })
        }
    }

    private fun requireApi() = api ?: throw TidalException("Este APK no trae Tidal")

    // ------------------------------------------------------------------ sincronización

    /** Sincroniza en segundo plano (si ya está sincronizando, no hace nada). */
    fun syncNow(): Job? {
        if (api?.session?.value == null) return null
        synchronized(this) {
            if (job?.isActive == true) return job
            return scope.launch { sync() }.also { job = it }
        }
    }

    /** Sincroniza ahora y espera (para la prueba y para el ciclo de 15 minutos). */
    suspend fun sync() = lock.withLock {
        val api = api ?: return@withLock
        val session = api.session.value ?: return@withLock
        val sid = ensureSource(session)
        val progress = { text: String, done: Int, total: Int -> report(sid, ScanState(ScanState.Phase.READING, done, total, text)) }
        _state.update { it.copy(syncing = true, error = null, sourceId = sid) }
        report(sid, ScanState(ScanState.Phase.LISTING, detail = tr("Tidal: enviando cambios", "Tidal: sending changes")))
        try {
            pushPending()
            report(sid, ScanState(ScanState.Phase.LISTING, detail = tr("Tidal: leyendo tus favoritos", "Tidal: reading your favorites")))
            val favTracks = api.favoriteTracks()
            val favAlbums = api.favoriteAlbums()
            val favArtists = api.favoriteArtists()
            report(sid, ScanState(ScanState.Phase.LISTING, detail = tr("Tidal: leyendo tus playlists", "Tidal: reading your playlists")))
            val lists = api.playlists()

            // Lo que no se pudo leer entero: se conserva lo que ya había de esa parte y el resto se sincroniza igual.
            val before = dao.sourceInstances(sid).groupBy { it.folder }
            val snap = loadSnapshot()
            val parts = Parts(api, session.userId)
            if (!favTracks.complete) parts.skip("canciones con me gusta")
            if (!favAlbums.complete) parts.skip("álbumes con me gusta")
            if (!favArtists.complete) parts.skip("artistas que sigues")
            if (!lists.complete) parts.skip("tus playlists")
            // Los ids leídos y, si la lista llegó incompleta, los que ya se conocían.
            fun known(ids: List<Long>, complete: Boolean, previous: Set<Long>?) =
                if (complete) ids.toSet() else ids.toSet() + previous.orEmpty()

            // Lo enviado hace poco que Tidal todavía no muestra (tarda unos segundos en reflejarse).
            val recent = dao.sentTidalChangesSince(System.currentTimeMillis() - RECENT_MS)
            fun overlay(kind: String, ids: Set<Long>): Set<Long> {
                val out = ids.toMutableSet()
                recent.filter { it.kind == kind }.forEach { c -> c.ref.toLongOrNull()?.let { if (c.on) out += it else out -= it } }
                return out
            }
            val trackIds = overlay(TRACKS, known(favTracks.map { it.id }, favTracks.complete, snap?.tracks))
            val albumIds = overlay(ALBUMS, known(favAlbums.map { it.id }, favAlbums.complete, snap?.albums))
            val artistIds = overlay(ARTISTS, known(favArtists.map { it.id }, favArtists.complete, snap?.artists))

            val desired = LinkedHashMap<Long, Pair<TTrack, String>>()
            val keep = HashSet<String>()   // copias a conservar aunque Tidal todavía no las liste
            favTracks.filter { it.id in trackIds }.forEach { desired[it.id] = it to it.albumArtist }
            recent.filter { it.on && it.kind == TRACKS }.forEach { keep += it.ref }
            if (!favTracks.complete) trackIds.forEach { keep += it.toString() }

            // Playlists de la cuenta: sus canciones entran a la biblioteca.
            val listTracks = LinkedHashMap<String, List<TTrack>>()
            val stamps = LinkedHashMap<String, String>()   // la versión de cada playlist que queda guardada
            lists.forEachIndexed { n, p ->
                progress("Tidal: playlist ${p.title}", n, lists.size)
                val old = snap?.playlists?.get(p.uuid)
                val read = parts.read("playlist ${p.title}") { playlistTracks(p, old) }
                listTracks[p.uuid] = if (read?.complete == true) read else withCached(read, playlistCache(p.uuid))
                when {
                    read == null -> old?.let { stamps[p.uuid] = it }
                    read.complete -> stamps[p.uuid] = p.lastUpdated
                    // Distinta de lastUpdated: se vuelve a leer cada vez, y la copia solo se reescribe si trae algo más.
                    else -> stamps[p.uuid] = "${p.lastUpdated}#${listTracks.getValue(p.uuid).size}"
                }
            }
            // Playlists que no aparecieron en una lista incompleta: siguen como estaban.
            if (!lists.complete) snap?.playlists.orEmpty().filterKeys { it !in listTracks }.forEach { (uuid, stamp) ->
                listTracks[uuid] = withCached(null, playlistCache(uuid))
                stamps[uuid] = stamp
            }
            listTracks.values.flatten().forEach { t -> desired.putIfAbsent(t.id, t to t.albumArtist) }

            // Canciones del catálogo agregadas a playlists de Nimbeat: se quedan mientras alguna playlist las use.
            pins(sid).forEach { t -> desired.putIfAbsent(t.id, t to t.albumArtist) }
            // Agregadas a la biblioteca sin me gusta (D-143).
            val kept = dao.tidalKept()
            kept.filter { it.kind == KEPT_TRACK }.forEach { k ->
                runCatching { TTrack.from(JSONObject(k.json)) }.getOrNull()?.let { t -> desired.putIfAbsent(t.id, t to t.albumArtist) }
            }

            // Álbumes favoritos y, si se eligió, los de los artistas seguidos.
            val albums = LinkedHashMap<Long, TAlbum?>()
            favAlbums.filter { it.id in albumIds }.forEach { albums[it.id] = it }
            kept.filter { it.kind == KEPT_ALBUM }.forEach { albums.putIfAbsent(it.ref, null) }
            albumIds.forEach { albums.putIfAbsent(it, null) }   // los enviados hace poco y los que faltaron en la lista
            var removeOthers = true
            if (followAlbums) {
                val names = favArtists.associate { it.id to it.name }
                artistIds.forEachIndexed { n, id ->
                    val name = names[id] ?: "artista $id"
                    progress("Tidal: álbumes de $name", n, artistIds.size)
                    val ids = parts.read("álbumes de $name") { artistAlbumIds(id) } ?: cachedArtistAlbums(id)
                    // Sin saber qué álbumes son suyos no se puede decidir qué sobra.
                    if (ids == null) removeOthers = false else ids.forEach { albums.putIfAbsent(it, null) }
                }
            }
            var n = 0
            for ((id, album) in albums) {
                progress("Tidal: álbumes", n++, albums.size)
                val read = parts.read("álbum ${album?.title ?: id}") { albumTracks(id, album?.tracks ?: 0) }
                // Un álbum que no se leyó entero no confirma que se hayan eliminado sus canciones.
                if (read?.complete != true) before["album:$id"].orEmpty().forEach { keep += it.location }
                val tracks = if (read?.complete == true) read else withCached(read, albumCache(id))
                val artist = album?.artist ?: tracks.firstOrNull()?.albumArtist.orEmpty()
                tracks.forEach { t -> desired[t.id] = t to artist.ifBlank { t.albumArtist } }
            }

            currentCoroutineContext().ensureActive()
            progress(tr("Tidal: ordenando la biblioteca", "Tidal: sorting the library"), 0, desired.size)
            apply(sid, desired, keep, removeOthers)

            // Me gusta: lo marcado en Tidal es Me gusta en Nimbeat; lo desmarcado allá se desmarca acá.
            val sentKeys = recent.filter { it.kind == TRACKS }.map { it.ref }.toSet()
            db.runInTransaction {
                val previous = snap?.tracks
                val now = System.currentTimeMillis()
                if (previous == null) {
                    trackIds.forEach { id -> dao.trackOf(sid, id.toString())?.let { dao.like(it, now) } }
                    if (trackIds.isNotEmpty()) dao.insertTidalChange(TidalChangeEntity(at = now, outbound = false, kind = TRACKS, ref = "",
                        title = "${trackIds.size} canciones con me gusta", on = true))
                } else {
                    (trackIds - previous).filter { it.toString() !in sentKeys }.forEach { id ->
                        val tid = dao.trackOf(sid, id.toString()) ?: return@forEach
                        dao.like(tid, now)
                        dao.insertTidalChange(TidalChangeEntity(at = now, outbound = false, kind = TRACKS, ref = id.toString(), title = titleOf(tid), on = true))
                    }
                    (previous - trackIds).filter { it.toString() !in sentKeys }.forEach { id ->
                        // La canción puede seguir en la biblioteca (por un álbum o una playlist): se le quita el me gusta.
                        val tid = dao.trackOf(sid, id.toString())
                        if (tid != null) dao.unlike(tid)
                        dao.insertTidalChange(TidalChangeEntity(at = now, outbound = false, kind = TRACKS, ref = id.toString(),
                            title = tid?.let(::titleOf) ?: "Canción $id", on = false))
                    }
                }
                dao.trimTidalChanges(KEEP_CHANGES)
            }

            // Playlists de la cuenta, de solo lectura.
            mirrorPlaylists(lists, listTracks, snap?.playlists.orEmpty(), stamps)

            saveSnapshot(Snapshot(trackIds, albumIds, artistIds, stamps))
            _favorites.value = TidalFavorites(trackIds, albumIds, artistIds)
            prefs.edit().putLong(LAST_SYNC, System.currentTimeMillis())
                .putString(COUNTS, listOf(trackIds.size, albumIds.size, artistIds.size, lists.size).joinToString(",")).apply()
            dao.source(sid)?.let { dao.updateSource(it.copy(lastScanAt = System.currentTimeMillis(), lastError = null)) }
            report(sid, ScanState(ScanState.Phase.DONE, desired.size, desired.size,
                "Tidal: ${desired.size} canciones · ${trackIds.size} me gusta · ${albumIds.size} álbumes · ${lists.size} playlists" +
                    if (parts.skipped.isEmpty()) "" else " · ${parts.skipped.size} sin leer completo"))
            afterSync()
        } catch (e: CancellationException) {
            report(sid, ScanState(ScanState.Phase.CANCELLED, detail = tr("Tidal: sincronización detenida", "Tidal: sync stopped")))
            throw e
        } catch (e: Exception) {
            val text = when {
                e is TidalException && e.expired -> tr("La sesión de Tidal caducó. Vuelve a conectar la cuenta.", "The Tidal session expired. Connect the account again.")
                e is TidalException && e.offline -> tr("Sin conexión: Tidal se sincroniza cuando vuelva.", "Offline: Tidal will sync when the connection is back.")
                else -> e.message ?: e.javaClass.simpleName
            }
            log.add("Sincronización: $text")
            _state.update { it.copy(error = text) }
            dao.source(sid)?.let { dao.updateSource(it.copy(lastError = text)) }
            report(sid, ScanState(ScanState.Phase.ERROR, detail = text))
        } finally {
            _state.update { it.copy(syncing = false) }
            refreshState()
        }
    }

    /** Las partes de una sincronización: si Tidal falla solo en una, se anota, se salta y las demás siguen. */
    private inner class Parts(private val api: TidalApi, private val userId: Long) {
        val skipped = LinkedHashSet<String>()
        private var limited = false

        fun skip(name: String, why: String = "lista incompleta") {
            if (skipped.add(name)) log.add("Sincronización: $name: $why")
        }

        /** Lo leído, o null si falló. Tras un 429 no se le pide nada más a Tidal: el resto sale de lo guardado. */
        suspend fun <T : List<*>> read(name: String, block: suspend () -> T): T? {
            if (limited) { skip(name, "se deja para después"); return null }
            return try {
                block().also { if (it is TList<*> && !it.complete) skip(name) }
            } catch (e: TidalException) {
                // Sin conexión, sin sesión o con otra cuenta no hay nada que rescatar.
                if (e.offline || e.expired || api.session.value?.userId != userId) throw e
                limited = e.code == 429
                skip(name, e.message.orEmpty())
                null
            }
        }
    }

    /** Lo que se alcanzó a leer más lo que ya se tenía guardado de esa lista. */
    private fun withCached(read: List<TTrack>?, cache: File): List<TTrack> {
        val got = read.orEmpty()
        val ids = got.mapTo(HashSet()) { it.id }
        return got + readTracks(cache).orEmpty().filter { it.id !in ids }
    }

    /**
     * Pone en la biblioteca las pistas [desired] (id → pista y artista del álbum). Con [removeOthers] quita las demás
     * copias de Tidal (salvo [keep]). Arma canciones y álbumes por álbum de Tidal y baja las portadas que falten.
     */
    private suspend fun apply(sid: Long, desired: Map<Long, Pair<TTrack, String>>, keep: Set<String>, removeOthers: Boolean) {
        val existing = dao.sourceInstances(sid).associateBy { it.location }
        val now = System.currentTimeMillis()
        val folders = HashSet<String>()
        val covers = HashMap<String, String>()
        val librarian = Librarian(dao, mergeDuplicates)
        val syncContext = currentCoroutineContext()
        db.runInTransaction {
            syncContext.ensureActive()
            if (removeOthers) {
                val gone = existing.keys - desired.keys.map { it.toString() }.toSet() - keep
                gone.forEach { existing[it]?.folder?.let(folders::add) }
                gone.chunked(500).forEach { dao.deleteInstances(sid, it) }
            }
            for ((id, pair) in desired) {
                val (t, albumArtist) = pair
                val fresh = instanceOf(sid, t, albumArtist, now)
                t.coverUrl?.let { covers.putIfAbsent(fresh.folder, it) }
                val old = existing[fresh.location]
                when {
                    old == null -> { dao.insertInstance(fresh); folders += fresh.folder }
                    signature(old) != signature(fresh) -> {
                        // Se conserva la frecuencia exacta que dio Tidal al reproducir si la calidad no cambió.
                        val exact = old.rev == fresh.rev && old.sampleRate > 0
                        dao.updateInstance(fresh.copy(id = old.id, trackId = old.trackId,
                            sampleRate = if (exact) old.sampleRate else fresh.sampleRate, bitDepth = if (exact) old.bitDepth else fresh.bitDepth))
                        folders += fresh.folder
                        folders += old.folder
                    }
                }
            }
            folders.forEach { librarian.attachFolder(dao.folderInstances(sid, it)) }
            librarian.cleanup()
            syncContext.ensureActive()
        }
        // Portadas de los álbumes nuevos.
        val missing = folders.filter { covers[it] != null && dao.folderHasArt(sid, it) == 0 }
        val gate = Semaphore(6)
        coroutineScope {
            missing.map { folder ->
                async(Dispatchers.IO) {
                    gate.withPermit {
                        val bytes = runCatching { download(covers.getValue(folder)) }.getOrNull() ?: return@withPermit
                        val path = runCatching { art.save(bytes) }.getOrNull() ?: return@withPermit
                        db.runInTransaction { dao.folderAlbums(sid, folder).forEach { if (dao.artOf(it) == null) dao.setAlbumArt(it, path) } }
                    }
                }
            }.awaitAll()
        }
    }

    private fun signature(i: InstanceEntity) =
        listOf(i.rev, i.title, i.artist, i.album, i.albumArtist, i.number, i.disc, i.durationMs, i.isrc, i.year, i.folder, i.path).joinToString("\u0001")

    private fun playlistCache(uuid: String) = File(dir, "playlists/$uuid.json")
    private fun albumCache(id: Long) = File(dir, "albums/$id.json")
    private fun artistCache(id: Long) = File(dir, "artists/$id.json")

    private suspend fun playlistTracks(p: TPlaylist, knownUpdate: String?): TList<TTrack> {
        val cache = playlistCache(p.uuid)
        if (knownUpdate == p.lastUpdated) readTracks(cache)?.takeIf { it.size >= p.tracks }?.let { return TList(it, complete = true, counted = true) }
        val tracks = confirmed(requireApi().playlistTracks(p.uuid), p.tracks)
        if (tracks.complete || !cache.exists()) writeTracks(cache, tracks)
        return tracks
    }

    /** Las pistas de un álbum (no cambian: se guardan). Si tiene menos de las que anuncia, se revisa una vez al día. */
    suspend fun albumTracks(id: Long, expected: Int = 0): TList<TTrack> {
        val cache = albumCache(id)
        readTracks(cache)?.takeIf { it.size >= expected || isFresh(cache) }?.let { return TList(it, complete = true, counted = true) }
        val tracks = confirmed(requireApi().albumTracks(id), expected)
        if (tracks.complete) writeTracks(cache, tracks)
        return tracks
    }

    /**
     * [expected] es lo que anuncia la ficha, que cuenta canciones que Tidal ya no entrega. Solo sirve para dudar de una
     * lista que no dice su propio total.
     */
    private fun confirmed(tracks: TList<TTrack>, expected: Int) =
        TList(tracks, tracks.complete && (tracks.counted || tracks.size >= expected), tracks.counted)

    private fun isFresh(cache: File) = System.currentTimeMillis() - cache.lastModified() < DAY_MS

    /** Los álbumes (no EP ni sencillos) de un artista seguido; se revisan una vez al día. */
    private suspend fun artistAlbumIds(id: Long): List<Long> {
        val cache = artistCache(id)
        val old = cachedArtistAlbums(id)
        if (old != null && isFresh(cache)) return old
        val albums = requireApi().artistAlbums(id, MAX_ARTIST_ALBUMS)
        val read = albums.filter { it.type == "ALBUM" }.map { it.id }
        val ids = if (albums.complete) read else (read + old.orEmpty()).distinct()
        cache.parentFile?.mkdirs()
        cache.writeText(JSONArray(ids).toString())
        return ids
    }

    private fun cachedArtistAlbums(id: Long): List<Long>? =
        runCatching { JSONArray(artistCache(id).readText()).let { a -> (0 until a.length()).map { a.getLong(it) } } }.getOrNull()

    /** Las canciones fijadas que alguna playlist propia usa; las demás se sueltan. */
    private fun pins(sid: Long): List<TTrack> {
        val used = dao.ownPlaylistMatchKeys().toHashSet()
        val (keep, drop) = dao.tidalPins().partition { p ->
            val tid = dao.trackOf(sid, p.trackId.toString()) ?: return@partition true   // aún no está: se agrega ahora
            dao.track(tid)?.matchKey in used
        }
        if (drop.isNotEmpty()) dao.deleteTidalPins(drop.map { it.trackId })
        return keep.mapNotNull { runCatching { TTrack.from(JSONObject(it.json)) }.getOrNull() }
    }

    private suspend fun mirrorPlaylists(lists: List<TPlaylist>, tracks: Map<String, List<TTrack>>, known: Map<String, String>, stamps: Map<String, String>) {
        val mirrors = dao.playlistsByOrigin(PlaylistOrigin.TIDAL_SYNC).associateBy { it.originRef }
        mirrors.filterKeys { it !in stamps && lists.none { p -> p.uuid == it } }.values.forEach { p ->
            p.imagePath?.let { File(it).delete() }
            dao.deletePlaylist(p.id)
        }
        for (p in lists) {
            // Sin versión nueva no hay cambios, o no se pudo leer: la copia queda como está.
            if (stamps[p.uuid] == null || (mirrors[p.uuid] != null && known[p.uuid] == stamps[p.uuid])) continue
            val items = tracks[p.uuid].orEmpty().map { t ->
                Candidate(title = t.title, artist = t.artists.joinToString("; "), album = t.album, durationMs = t.durationSec * 1000L, isrc = t.isrc.orEmpty())
            }
            val image = p.imageUrl?.let { url ->
                runCatching {
                    val f = File(dir, "playlist-images/${p.uuid}.jpg")
                    f.parentFile?.mkdirs()
                    f.writeBytes(download(url))
                    f.absolutePath
                }.getOrNull()
            }
            playlists.saveMirror(ImportedPlaylist(p.title, items, p.uuid), p.description, image)
        }
    }

    // ------------------------------------------------------------------ me gusta, álbumes y artistas

    /** Me gusta cambiado en Nimbeat: si la canción tiene copia en Tidal, se envía. */
    internal fun likeChanged(trackId: Long, liked: Boolean) {
        if (api?.session?.value == null) return
        scope.launch {
            val ref = dao.tidalLocationOf(trackId) ?: return@launch
            enqueue(TRACKS, ref, titleOf(trackId), liked)
        }
    }

    /** El corazón en una canción del catálogo: la agrega (o quita) de la biblioteca y de los favoritos de Tidal. */
    fun favoriteTrack(t: TTrack, on: Boolean) = scope.launch {
        val sid = sourceId() ?: return@launch
        if (on) {
            apply(sid, mapOf(t.id to (t to t.albumArtist)), emptySet(), removeOthers = false)
            dao.trackOf(sid, t.id.toString())?.let { dao.like(it, System.currentTimeMillis()) }
        } else {
            dao.trackOf(sid, t.id.toString())?.let { dao.unlike(it) }
        }
        _favorites.update { it.copy(tracks = if (on) it.tracks + t.id else it.tracks - t.id) }
        enqueue(TRACKS, t.id.toString(), "${t.title} · ${t.artist}", on)
        afterSync()
    }

    /** "Agregar a la biblioteca" en un álbum del catálogo (o quitarlo): queda también en tus álbumes favoritos de Tidal. */
    fun favoriteAlbum(a: TAlbum, on: Boolean) = scope.launch {
        val sid = sourceId() ?: return@launch
        if (on) runCatching { albumTracks(a.id) }.getOrNull()?.let { tracks ->
            apply(sid, tracks.associate { it.id to (it to a.artist.ifBlank { it.albumArtist }) }, emptySet(), removeOthers = false)
        }
        _favorites.update { it.copy(albums = if (on) it.albums + a.id else it.albums - a.id) }
        enqueue(ALBUMS, a.id.toString(), "${a.title} · ${a.artist}", on)
        afterSync()
    }

    /** Seguir (o dejar de seguir) a un artista, también en Tidal. */
    fun follow(a: TArtist, on: Boolean) = scope.launch {
        _favorites.update { it.copy(artists = if (on) it.artists + a.id else it.artists - a.id) }
        enqueue(ARTISTS, a.id.toString(), a.name, on)
    }

    /**
     * Canciones del catálogo para agregar a una playlist de Nimbeat: quedan en la biblioteca (sin me gusta) mientras
     * alguna playlist las use. Devuelve sus ids de canción en Nimbeat.
     */
    suspend fun pin(tracks: List<TTrack>): List<Long> = withContext(Dispatchers.IO) {
        val sid = sourceId() ?: return@withContext emptyList()
        val now = System.currentTimeMillis()
        tracks.forEach { dao.putTidalPin(TidalPinEntity(it.id, it.toJson().toString(), now)) }
        apply(sid, tracks.associate { it.id to (it to it.albumArtist) }, emptySet(), removeOthers = false)
        tracks.mapNotNull { dao.trackOf(sid, it.id.toString()) }
    }

    /**
     * Agrega canciones del catálogo a la biblioteca **sin** me gusta (D-143): quedan hasta que se quiten, aunque no
     * estén en tus favoritos ni en playlists. No cambia nada en tu cuenta de Tidal.
     */
    suspend fun keepTracks(tracks: List<TTrack>): Int = withContext(Dispatchers.IO) {
        val sid = sourceId() ?: return@withContext 0
        val list = tracks.filter { it.streamable }
        val now = System.currentTimeMillis()
        list.forEach { dao.putTidalKept(TidalKeptEntity(KEPT_TRACK, it.id, it.toJson().toString(), now)) }
        apply(sid, list.associate { it.id to (it to it.albumArtist) }, emptySet(), removeOthers = false)
        loadKept()
        afterSync()
        list.size
    }

    /** Agrega un álbum entero del catálogo a la biblioteca sin me gusta (D-143). */
    suspend fun keepAlbum(album: TAlbum, tracks: List<TTrack>? = null): Int = withContext(Dispatchers.IO) {
        val sid = sourceId() ?: return@withContext 0
        val list = (tracks ?: albumTracks(album.id)).filter { it.streamable }
        dao.putTidalKept(TidalKeptEntity(KEPT_ALBUM, album.id, "", System.currentTimeMillis()))
        apply(sid, list.associate { it.id to (it to album.artist.ifBlank { it.albumArtist }) }, emptySet(), removeOthers = false)
        loadKept()
        afterSync()
        list.size
    }

    /**
     * Quita de la biblioteca lo agregado sin me gusta. Lo que además tenga me gusta, esté en un álbum favorito o en una
     * playlist se queda (lo decide la sincronización, que corre enseguida).
     */
    suspend fun unkeep(trackIds: List<Long> = emptyList(), albumIds: List<Long> = emptyList()) = withContext(Dispatchers.IO) {
        if (trackIds.isNotEmpty()) dao.deleteTidalKept(KEPT_TRACK, trackIds)
        if (albumIds.isNotEmpty()) dao.deleteTidalKept(KEPT_ALBUM, albumIds)
        loadKept()
        syncNow()
    }

    private fun loadKept() {
        val all = dao.tidalKept()
        _kept.value = TidalKept(all.filter { it.kind == KEPT_TRACK }.map { it.ref }.toSet(), all.filter { it.kind == KEPT_ALBUM }.map { it.ref }.toSet())
    }

    /** El id de la canción en Nimbeat de una pista de Tidal (si está en la biblioteca, en Tidal o en otra fuente). */
    suspend fun localTrackOf(t: TTrack): Long? = withContext(Dispatchers.IO) {
        sourceId()?.let { dao.trackOf(it, t.id.toString()) }
            ?: t.isrc?.takeIf { it.isNotBlank() }?.let { dao.tracksByIsrc(it.uppercase()).firstOrNull()?.id }
    }

    private suspend fun enqueue(kind: String, ref: String, title: String, on: Boolean) {
        withContext(Dispatchers.IO) {
            dao.insertTidalChange(TidalChangeEntity(at = System.currentTimeMillis(), outbound = true, kind = kind, ref = ref, title = title, on = on, pending = true))
        }
        val sent = runCatching { pushPending() }.isSuccess
        // Seguir a un artista con "también sus álbumes", o quitar algo: la biblioteca se ordena con una sincronización.
        if (sent && (!on || (kind == ARTISTS && followAlbums))) syncNow()
    }

    /** Envía a Tidal lo pendiente, en orden. Sin conexión se detiene y queda para después. */
    private suspend fun pushPending() {
        val api = api ?: return
        if (api.session.value == null) return
        for (c in withContext(Dispatchers.IO) { dao.pendingTidalChanges() }) {
            try {
                api.setFavorite(c.kind, c.ref, c.on)
                withContext(Dispatchers.IO) { dao.updateTidalChange(c.copy(pending = false, at = System.currentTimeMillis())) }
            } catch (e: TidalException) {
                if (!c.on && e.code == 404) {   // ya no estaba: cuenta como hecho
                    withContext(Dispatchers.IO) { dao.updateTidalChange(c.copy(pending = false, at = System.currentTimeMillis())) }
                    continue
                }
                if (e.offline || e.expired || e.code == 0 || e.code == 429 || e.code >= 500) throw e
                // Tidal lo rechazó (pista que ya no existe…): se anota y no se reintenta.
                withContext(Dispatchers.IO) { dao.updateTidalChange(c.copy(pending = false, error = e.message)) }
            }
        }
    }

    private fun titleOf(trackId: Long) = dao.track(trackId)?.let { "${it.title} · ${it.artist.substringBefore(';')}" } ?: "Canción"

    // ------------------------------------------------------------------ catálogo (para las pantallas)

    suspend fun mixes(): List<TMix> = requireApi().mixes()
    suspend fun mixTracks(id: String): List<TTrack> = requireApi().mixTracks(id)
    suspend fun album(id: Long): TAlbum = requireApi().album(id)
    suspend fun artist(id: Long): TArtist = requireApi().artist(id)
    suspend fun artistAlbums(id: Long): List<TAlbum> = requireApi().artistAlbums(id, MAX_ARTIST_ALBUMS)
    suspend fun artistTopTracks(id: Long): List<TTrack> = requireApi().artistTopTracks(id)
    suspend fun search(query: String): TSearch = requireApi().search(query)

    /**
     * La letra de una pista de Tidal (D-133): (LRC, texto sin tiempos); null si no hay sesión o Tidal no la tiene.
     * Sin conexión lanza [app.nimbeat.library.lyrics.LyricsOffline] para no recordarla como "sin letra".
     */
    suspend fun lyrics(trackId: Long): Pair<String?, String?>? {
        val api = api ?: return null
        if (api.session.value == null) return null
        return try {
            val o = api.get("tracks/$trackId/lyrics")
            val lrc = o.optString("subtitles").takeIf { it.isNotBlank() && it != "null" }
            val plain = o.optString("lyrics").takeIf { it.isNotBlank() && it != "null" }
            if (lrc == null && plain == null) null else lrc to plain
        } catch (e: TidalException) {
            if (e.offline) throw app.nimbeat.library.lyrics.LyricsOffline(tr("Sin conexión con Tidal", "No connection to Tidal"))
            null
        }
    }

    @Volatile private var releases: Pair<Long, List<TAlbum>>? = null

    /** Novedades de los artistas que sigues: lo publicado en los últimos 6 meses, lo más nuevo primero. */
    suspend fun newReleases(): List<TAlbum> {
        releases?.takeIf { System.currentTimeMillis() - it.first < HOUR_MS }?.let { return it.second }
        val artists = _favorites.value.artists.take(MAX_RELEASE_ARTISTS)
        val since = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(java.util.Date(System.currentTimeMillis() - 182L * DAY_MS))
        val gate = Semaphore(4)
        val found = coroutineScope {
            artists.map { id -> async { gate.withPermit { runCatching { requireApi().artistAlbums(id, 20) }.getOrDefault(emptyList()) } } }.awaitAll()
        }.flatten().filter { it.released >= since }.distinctBy { it.id }.sortedByDescending { it.released }.take(24)
        releases = System.currentTimeMillis() to found
        return found
    }

    /** Una imagen de Tidal guardada en la caché del teléfono (para las pantallas, que leen archivos). */
    suspend fun image(url: String?): String? {
        url ?: return null
        val f = File(imageDir, sha1(url) + ".jpg")
        if (f.exists()) return f.path
        return withContext(Dispatchers.IO) {
            runCatching {
                val tmp = File(f.path + ".tmp")
                tmp.writeBytes(download(url))
                tmp.renameTo(f)
                f.path
            }.getOrNull()
        }
    }

    // ------------------------------------------------------------------ reproducción

    /**
     * URI de una pista de Tidal para el reproductor (aunque no esté en la biblioteca). Lee la base: va en IO, porque Room
     * no deja consultarla desde el hilo principal (eso cerraba la app al reproducir desde Buscar en la dev29/dev30).
     */
    suspend fun uriOf(trackId: Long): String? = withContext(Dispatchers.IO) {
        sourceId()?.let { sid -> "$SCHEME://$sid/$trackId" + (catalogQuality.takeIf { it.isNotEmpty() }?.let { "?q=$it" } ?: "") }
    }

    /**
     * Abre una pista para el motor: desde la caché si ya se escuchó en esta calidad o mejor; si no, por streaming.
     * Null si no se pudo (sin conexión, sin sesión, pista cifrada); el motor salta a la siguiente.
     */
    suspend fun open(uri: Uri): ParcelFileDescriptor? {
        val api = api ?: return null
        val trackId = uri.pathSegments.firstOrNull()?.toLongOrNull() ?: return null
        val sourceId = uri.authority?.toLongOrNull()
        // D-147: la cola o el catálogo pueden pedir una calidad (`?q=`); si no, la de la red.
        val quality = uri.getQueryParameter("q")?.takeIf { TidalQuality.rank(it) >= 0 && it.isNotBlank() } ?: currentQuality()
        return withContext(Dispatchers.IO) {
            for (q in listOf(TidalQuality.HI_RES, TidalQuality.LOSSLESS, TidalQuality.HIGH)) {
                if (TidalQuality.rank(q) < TidalQuality.rank(quality)) break
                for (ext in listOf("mp4", "flac", "m4a")) streamCache.complete(cacheKey(trackId, q), ext)?.let {
                    return@withContext ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY)
                }
            }
            try {
                val stream = api.playback(trackId, quality)
                val media = TidalMedia.prepare(http, stream) { api.playback(trackId, quality) }
                val pfd = streamCache.open(cacheKey(trackId, stream.quality.ifEmpty { quality }), media.ext, media.size, media.fetcher)
                if (sourceId != null && stream.sampleRate > 0) dao.setTidalFormat(sourceId, trackId.toString(), stream.sampleRate, stream.bitDepth)
                pfd
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                log.add("No se pudo abrir la pista $trackId: ${e.message}")
                null
            }
        }
    }

    /**
     * Descarga una pista para escuchar sin conexión (D-148, cambia D-132): queda dentro de la app, en [quality] (o lo
     * más alto que dé Tidal). [target] da el archivo según la extensión. Devuelve el archivo y cómo llegó
     * ("FLAC 24/96"). Si ya se escuchó entera en esa calidad, se copia de la caché sin volver a la red.
     */
    suspend fun download(trackId: Long, quality: String, target: (String) -> File): Pair<File, String> = withContext(Dispatchers.IO) {
        val api = api ?: throw IOException(tr("Tidal no está disponible", "Tidal isn't available"))
        for (ext in listOf("mp4", "flac", "m4a")) streamCache.complete(cacheKey(trackId, quality), ext)?.let { c ->
            val f = target(ext)
            val tmp = File(f.path + ".part")
            c.copyTo(tmp, overwrite = true)
            if (!tmp.renameTo(f)) throw IOException(tr("No se pudo guardar ${f.name}", "Couldn't save ${f.name}"))
            return@withContext f to ""
        }
        val stream = api.playback(trackId, quality)
        val media = TidalMedia.prepare(http, stream) { api.playback(trackId, quality) }
        val f = target(media.ext)
        val tmp = File(f.path + ".part")
        var offset = 0L
        try {
            java.io.FileOutputStream(tmp).use { out ->
                val buf = ByteArray(64 * 1024)
                while (offset < media.size) {
                    val before = offset
                    media.fetcher.fetch(offset) { input ->
                        while (offset < media.size) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            offset += n
                        }
                    }
                    if (offset == before) throw IOException(tr("La descarga de Tidal se cortó", "The Tidal download was cut"))
                }
            }
            if (!tmp.renameTo(f)) throw IOException(tr("No se pudo guardar ${f.name}", "Couldn't save ${f.name}"))
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }
        log.add("Descarga de $trackId: pedida $quality, entregada ${stream.describe()}")
        val codec = if (stream.lossless) "FLAC" else "AAC"
        f to (if (stream.bitDepth > 0 && stream.lossless) "$codec ${stream.bitDepth}/${formatKhz(stream.sampleRate)}" else codec)
    }

    /**
     * Si una pista descargada se puede seguir teniendo (D-148, cada 30 días): true si Tidal la sigue entregando, false
     * si ya no existe o no está disponible, null si no se pudo saber (sin conexión o sin sesión).
     */
    suspend fun stillAvailable(trackId: Long): Boolean? {
        val api = api ?: return null
        if (!state.value.connected) return null
        return try {
            api.playback(trackId, TidalQuality.LOSSLESS) !is TStream.Encrypted
        } catch (e: CancellationException) {
            throw e
        } catch (e: TidalException) {
            if (e.code == 404 || e.code == 403) false else null
        } catch (e: IOException) {
            null
        }
    }

    private fun formatKhz(hz: Int): String = if (hz % 1000 == 0) "${hz / 1000}" else "%.1f".format(java.util.Locale("es"), hz / 1000.0)

    /** La calidad que corresponde a la red actual (Wi-Fi u otra sin límite, o datos móviles). */
    fun currentQuality(): String {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = cm?.activeNetwork?.let(cm::getNetworkCapabilities)
        val unmetered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ?: true
        return if (unmetered) wifiQuality else mobileQuality
    }

    private fun cacheKey(trackId: Long, quality: String) = "tidal|$trackId|$quality"

    // ------------------------------------------------------------------ datos guardados

    private class Snapshot(val tracks: Set<Long>, val albums: Set<Long>, val artists: Set<Long>, val playlists: Map<String, String>)

    private fun loadSnapshot(): Snapshot? = runCatching {
        val o = JSONObject(File(dir, "snapshot.json").readText())
        fun ids(k: String) = o.getJSONArray(k).let { a -> (0 until a.length()).map { a.getLong(it) }.toSet() }
        val pl = o.optJSONObject("playlists") ?: JSONObject()
        Snapshot(ids("tracks"), ids("albums"), ids("artists"), pl.keys().asSequence().associateWith { pl.getString(it) })
    }.getOrNull()

    private fun saveSnapshot(s: Snapshot) {
        val o = JSONObject().put("tracks", JSONArray(s.tracks)).put("albums", JSONArray(s.albums)).put("artists", JSONArray(s.artists))
            .put("playlists", JSONObject(s.playlists))
        val f = File(dir, "snapshot.json")
        val tmp = File(dir, "snapshot.json.tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(f)
    }

    private fun readTracks(f: File): List<TTrack>? = if (!f.exists()) null else runCatching {
        JSONArray(f.readText()).let { a -> (0 until a.length()).map { TTrack.from(a.optJSONObject(it)) ?: return null } }
    }.getOrNull()

    private fun writeTracks(f: File, tracks: List<TTrack>) {
        f.parentFile?.mkdirs()
        f.writeText(JSONArray().apply { tracks.forEach { put(it.toJson()) } }.toString())
    }

    private fun download(url: String): ByteArray =
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            r.body?.bytes() ?: throw IOException(tr("sin contenido", "empty answer"))
        }

    companion object {
        internal const val KEPT_TRACK = "TRACK"
        internal const val KEPT_ALBUM = "ALBUM"
        const val SCHEME = "tidal"
        private const val TRACKS = "tracks"
        private const val ALBUMS = "albums"
        private const val ARTISTS = "artists"
        private const val FOLLOW_ALBUMS = "followAlbums"
        private const val WIFI_QUALITY = "wifiQuality"
        private const val PREFER_TIDAL = "preferTidal"
        private const val MOBILE_QUALITY = "mobileQuality"
        private const val CATALOG_QUALITY = "catalogQuality"
        private const val LAST_SYNC = "lastSync"
        private const val COUNTS = "counts"
        private const val RECENT_MS = 3 * 60_000L
        private const val DAY_MS = 24 * 3600_000L
        private const val HOUR_MS = 3600_000L
        private const val KEEP_CHANGES = 200
        private const val MAX_ARTIST_ALBUMS = 60
        private const val MAX_RELEASE_ARTISTS = 30
        /** Cada cuánto se sincroniza con la app abierta. */
        const val SYNC_EVERY_MS = 15 * 60_000L

        /** La copia de Tidal de una pista, como si fuera un archivo: `Artista/Álbum/NN - Título.flac` dentro de su álbum. */
        internal fun instanceOf(sid: Long, t: TTrack, albumArtist: String, now: Long): InstanceEntity {
            val hiRes = t.hiRes
            val ext = if (t.lossy) "m4a" else "flac"
            val folderArtist = albumArtist.ifBlank { t.artist }
            val path = "${clean(folderArtist)}/${clean(t.album.ifBlank { t.title })}/%02d - %s.%s".format(t.number, clean(t.title), ext)
            return InstanceEntity(
                sourceId = sid, location = t.id.toString(), uri = "$SCHEME://$sid/${t.id}", path = path, folder = "album:${t.albumId}",
                rev = t.quality + (if (hiRes) "+HIRES" else ""), size = 0,
                format = if (t.lossy) "AAC" else "FLAC",
                title = t.title, artist = t.artists.joinToString("; "), album = t.album, albumArtist = albumArtist,
                genre = "", year = t.year ?: 0, disc = t.disc, number = t.number, durationMs = t.durationSec * 1000L,
                // Frecuencia desconocida hasta reproducir (Tidal la dice al entregar el audio): Hi-Res = 24 bits.
                sampleRate = if (hiRes || t.lossy) 0 else 44_100, bitDepth = if (hiRes) 24 else if (t.lossy) 0 else 16,
                channels = 2, bitrateKbps = if (t.lossy) 320 else 0,
                isrc = t.isrc?.uppercase()?.filter { it.isLetterOrDigit() }.orEmpty(), mbRecording = "",
                fromPath = false, scannedAt = now,
            )
        }

        private fun clean(s: String) = s.replace('/', '-').trim()

        private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
