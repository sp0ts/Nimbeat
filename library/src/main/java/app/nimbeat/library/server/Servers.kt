package app.nimbeat.library.server

import app.nimbeat.library.tr

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import app.nimbeat.library.ArtStore
import app.nimbeat.library.Credentials
import app.nimbeat.library.Librarian
import app.nimbeat.library.db.InstanceEntity
import app.nimbeat.library.db.LibraryDatabase
import app.nimbeat.library.db.PlaylistOrigin
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.playlists.Candidate
import app.nimbeat.library.playlists.ImportedPlaylist
import app.nimbeat.library.playlists.Playlists
import app.nimbeat.library.scan.ScanState
import app.nimbeat.library.scan.Scanner
import app.nimbeat.library.stream.StreamCache
import app.nimbeat.library.tags.AudioTagReader
import app.nimbeat.library.tags.RangeReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Servidores propios (D-135): Navidrome/Subsonic, Jellyfin y Plex. No se leen etiquetas: la API da los datos de cada
 * canción y se escriben directo en la biblioteca, agrupadas por álbum del servidor. Se escucha el archivo original
 * (D-43) por la caché de streaming, se puede descargar y las playlists del servidor se copian en solo lectura.
 * Claves y tokens van cifrados en [credentials] (`server.<id>`), nunca en la base ni en el código.
 */
class Servers internal constructor(
    private val context: Context,
    private val db: LibraryDatabase,
    private val http: OkHttpClient,
    private val credentials: Credentials,
    private val art: ArtStore,
    private val playlists: Playlists,
    private val streamCache: StreamCache,
    private val mergeDuplicates: () -> Boolean,
) {
    private val dao = db.dao()
    private val prefs = context.getSharedPreferences("servers", Context.MODE_PRIVATE)
    private val apis = HashMap<Long, ServerApi>()
    private val dir = File(context.filesDir, "servers")

    /** Identificador de esta instalación (Jellyfin y Plex lo piden para listar los dispositivos conectados). */
    val clientId: String = prefs.getString(CLIENT_ID, null) ?: UUID.randomUUID().toString().also { prefs.edit().putString(CLIENT_ID, it).apply() }

    val plexAuth = PlexAuth(http, clientId)

    // ------------------------------------------------------------------ conectar

    /** Prueba la conexión sin guardar nada: el nombre y la versión del servidor, o una excepción con el motivo. */
    suspend fun test(kind: String, url: String, user: String, password: String): ServerInfo = when (kind) {
        SourceKind.SUBSONIC -> SubsonicApi(http, url, user, password).info()
        SourceKind.JELLYFIN -> JellyfinApi(http, url, clientId, null).let { j -> JellyfinApi(http, url, clientId, j.login(user, password)).info() }
        else -> throw IllegalArgumentException(kind)
    }

    /** Conecta un servidor con usuario y clave (Subsonic o Jellyfin): prueba, guarda y devuelve el id de la fuente. */
    suspend fun connect(kind: String, url: String, user: String, password: String): Long = withContext(Dispatchers.IO) {
        val secret: JSONObject
        val info: ServerInfo
        val root: String
        when (kind) {
            SourceKind.SUBSONIC -> {
                val api = SubsonicApi(http, url, user, password)
                info = api.info()
                root = SubsonicApi.normalizeUrl(url).toString().trimEnd('/')
                secret = JSONObject().put("password", password)
            }
            SourceKind.JELLYFIN -> {
                val session = JellyfinApi(http, url, clientId, null).login(user, password)
                info = JellyfinApi(http, url, clientId, session).info()
                root = JellyfinApi.normalizeUrl(url).toString().trimEnd('/')
                secret = JSONObject().put("token", session.token).put("userId", session.userId).put("userName", session.userName)
            }
            else -> throw IllegalArgumentException(kind)
        }
        save(kind, root, user.trim(), info.name, secret)
    }

    /** Conecta un servidor de Plex ya elegido (tras el PIN), por la dirección que respondió. */
    suspend fun connectPlex(server: PlexServer, uri: String, account: String): Long = withContext(Dispatchers.IO) {
        val info = PlexApi(http, uri, server.token, clientId).info()
        save(SourceKind.PLEX, PlexApi.normalizeUrl(uri).toString().trimEnd('/'), account, info.name.ifBlank { server.name },
            JSONObject().put("token", server.token).put("serverId", server.id))
    }

    private fun save(kind: String, root: String, account: String, name: String, secret: JSONObject): Long {
        val existing = dao.sources().firstOrNull { it.kind == kind && it.root.equals(root, true) && it.account == account }
        val id = existing?.id ?: dao.insertSource(SourceEntity(kind = kind, name = name, root = root, account = account))
        existing?.let { dao.updateSource(it.copy(name = name, lastError = null)) }
        credentials.put(key(id), secret.toString())
        synchronized(apis) { apis.remove(id) }
        return id
    }

    /** Lo mismo que [test], para una fuente ya conectada: con la credencial guardada. */
    internal suspend fun check(s: SourceEntity) { withContext(Dispatchers.IO) { api(s).info() } }

    /** Hay credenciales guardadas para esta fuente. */
    fun hasLogin(sourceId: Long) = credentials.get(key(sourceId)) != null

    private fun api(s: SourceEntity): ServerApi = synchronized(apis) {
        apis[s.id]?.let { return it }
        val secret = credentials.get(key(s.id))?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: throw ServerAuthException(RECONNECT)
        val api = when (s.kind) {
            SourceKind.SUBSONIC -> SubsonicApi(http, s.root, s.account, secret.str("password"))
            SourceKind.JELLYFIN -> JellyfinApi(http, s.root, clientId, JellyfinSession(secret.str("token"), secret.str("userId"), secret.str("userName")))
            SourceKind.PLEX -> PlexApi(http, s.root, secret.str("token"), clientId)
            else -> throw IllegalArgumentException(s.kind)
        }
        apis[s.id] = api
        api
    }

    /** Al quitar la fuente: borra la credencial, las playlists copiadas y lo guardado. */
    internal fun forget(sourceId: Long) {
        credentials.remove(key(sourceId))
        synchronized(apis) { apis.remove(sourceId) }
        mirrors(sourceId).forEach { p -> p.imagePath?.let { File(it).delete() }; dao.deletePlaylist(p.id) }
        File(dir, "$sourceId.json").delete()
    }

    // ------------------------------------------------------------------ sincronizar

    /** Trae todas las canciones y las playlists del servidor y deja la biblioteca igual. */
    internal suspend fun sync(s: SourceEntity, report: (ScanState) -> Unit) = withContext(Dispatchers.IO) {
        val api = api(s)
        report(ScanState(ScanState.Phase.LISTING))
        val found = try {
            api.tracks { n -> report(ScanState(ScanState.Phase.LISTING, done = n)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ServerAuthException) {
            throw Scanner.SourceFailure(RECONNECT, e)
        } catch (e: IOException) {
            throw Scanner.SourceFailure(tr("No se pudo leer ${s.name}: ${e.message}", "Couldn't read ${s.name}: ${e.message}"), e)
        }
        val existing = dao.sourceInstances(s.id).associateBy { it.location }
        // Lo que ya tenía frecuencia y bits (de antes o de reproducirlo) no se vuelve a pedir.
        val known = found.map { t ->
            val old = existing[t.id]
            if (t.sampleRate == 0 && old != null && old.sampleRate > 0 && old.rev == revOf(t)) t.copy(sampleRate = old.sampleRate, bitDepth = old.bitDepth) else t
        }
        report(ScanState(ScanState.Phase.READING, done = 0, total = known.size))
        val completed = runCatching { api.completeFormats(known) }.getOrDefault(known)
        // Plex da un solo nombre como artista del álbum: los demás están en las etiquetas del archivo (D-257).
        val tracks = if (api is PlexApi) albumArtistsFromFiles(s, api, completed, existing) else completed
        val changed = apply(s, tracks, existing) { done -> report(ScanState(ScanState.Phase.READING, done = done, total = tracks.size)) }
        val lists = runCatching { mirrorPlaylists(s, api) }.getOrElse { if (it is CancellationException) throw it; 0 }
        dao.updateSource(s.copy(lastScanAt = System.currentTimeMillis(), lastError = null))
        report(ScanState(ScanState.Phase.DONE, total = changed,
            detail = "${tracks.size} canciones" + if (lists > 0) " · $lists playlists" else ""))
    }

    /**
     * Lee las etiquetas de una canción por álbum, por trozos, y usa su artista del álbum en todas. Lo leído se guarda
     * hasta que cambie ese archivo. Si no se puede leer, se conserva lo que ya había.
     */
    private suspend fun albumArtistsFromFiles(
        s: SourceEntity, api: ServerApi, tracks: List<ServerTrack>, existing: Map<String, InstanceEntity>,
    ): List<ServerTrack> {
        val cacheFile = File(dir, "${s.id}-album-artists.json")
        val cache = runCatching { JSONObject(cacheFile.readText()) }.getOrElse { JSONObject() }
        val albums = tracks.filter { it.albumId.isNotEmpty() }.groupBy { it.albumId }
        val next = JSONObject()
        val gate = Semaphore(4)
        val found = coroutineScope {
            albums.map { (albumId, list) ->
                async(Dispatchers.IO) {
                    val sample = list.minBy { it.id }
                    val key = "$albumId|${sample.id}|${revOf(sample)}"
                    val names = if (cache.has(key)) cache.getString(key) else gate.withPermit { fileAlbumArtist(api, sample) }
                    Triple(albumId, key, names)
                }
            }.awaitAll()
        }
        val byAlbum = HashMap<String, String>()
        for ((albumId, key, names) in found) {
            if (names == null) continue
            next.put(key, names)
            byAlbum[albumId] = names
        }
        dir.mkdirs()
        File(cacheFile.path + ".tmp").apply { writeText(next.toString()); renameTo(cacheFile) }
        return tracks.map { t ->
            val names = byAlbum[t.albumId]
            when {
                names == null -> existing[t.id]?.albumArtist?.takeIf { it.isNotBlank() }?.let { t.copy(albumArtist = it) } ?: t
                names.isEmpty() -> t
                else -> t.copy(albumArtist = names)
            }
        }
    }

    /** El artista del álbum según el archivo; "" si no lo dice y null si no se pudo leer. */
    private suspend fun fileAlbumArtist(api: ServerApi, t: ServerTrack): String? = try {
        val size = if (t.size > 0) t.size else api.size(t.id)
        val reader = RangeReader(size) { offset, length ->
            val bytes = ByteArray(length)
            var read = 0
            api.fetchFrom(t.id, offset) { input ->
                while (read < length) {
                    val n = input.read(bytes, read, length - read)
                    if (n < 0) break
                    read += n
                }
            }
            if (read == length) bytes else bytes.copyOf(read)
        }
        AudioTagReader.read(reader, false)?.tags?.albumArtist.orEmpty()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /** Escribe las canciones en la biblioteca (como Tidal): agrega, actualiza y quita; arma álbumes y baja portadas. */
    private suspend fun apply(s: SourceEntity, tracks: List<ServerTrack>, existing: Map<String, InstanceEntity>, progress: (Int) -> Unit): Int {
        val now = System.currentTimeMillis()
        val folders = HashSet<String>()
        val covers = HashMap<String, String>()
        val librarian = Librarian(dao, mergeDuplicates)
        var changed = 0
        val wanted = tracks.associateBy { it.id }
        db.runInTransaction {
            val gone = existing.keys - wanted.keys
            gone.forEach { existing[it]?.folder?.let(folders::add) }
            gone.chunked(500).forEach { dao.deleteInstances(s.id, it) }
            changed += gone.size
            tracks.forEachIndexed { i, t ->
                val fresh = instanceOf(s.id, t, now)
                if (t.coverRef.isNotEmpty()) covers.putIfAbsent(fresh.folder, t.coverRef)
                val old = existing[fresh.location]
                when {
                    old == null -> { dao.insertInstance(fresh); folders += fresh.folder; changed++ }
                    signature(old) != signature(fresh) -> {
                        dao.updateInstance(fresh.copy(id = old.id, trackId = old.trackId))
                        folders += fresh.folder; folders += old.folder; changed++
                    }
                }
                if (i % 200 == 0) progress(i)
            }
            folders.forEach { librarian.attachFolder(dao.folderInstances(s.id, it)) }
            librarian.cleanup()
        }
        progress(tracks.size)
        val api = api(s)
        val missing = covers.keys.filter { dao.folderHasArt(s.id, it) == 0 }
        val gate = Semaphore(6)
        coroutineScope {
            missing.map { folder ->
                async(Dispatchers.IO) {
                    gate.withPermit {
                        val bytes = runCatching { api.cover(covers.getValue(folder)) }.getOrNull() ?: return@withPermit
                        val path = runCatching { art.save(bytes) }.getOrNull() ?: return@withPermit
                        db.runInTransaction { dao.folderAlbums(s.id, folder).forEach { if (dao.artOf(it) == null) dao.setAlbumArt(it, path) } }
                    }
                }
            }.awaitAll()
        }
        return changed
    }

    private fun mirrors(sourceId: Long) = dao.playlistsByOrigin(PlaylistOrigin.SERVER_SYNC).filter { it.originRef.startsWith("$sourceId:") }

    /** Copia las playlists del servidor (solo las que cambiaron). Devuelve cuántas hay. */
    private suspend fun mirrorPlaylists(s: SourceEntity, api: ServerApi): Int {
        val lists = api.playlists()
        val stateFile = File(dir, "${s.id}.json")
        val known = runCatching { JSONObject(stateFile.readText()) }.getOrElse { JSONObject() }
        val mirrors = mirrors(s.id).associateBy { it.originRef.substringAfter(':') }
        mirrors.filterKeys { k -> lists.none { it.id == k } }.values.forEach { p -> p.imagePath?.let { File(it).delete() }; dao.deletePlaylist(p.id) }
        val next = JSONObject()
        for (p in lists) {
            next.put(p.id, p.version)
            if (mirrors[p.id] != null && p.version.isNotEmpty() && known.optString(p.id) == p.version) continue
            val items = api.playlistTracks(p.id).map { t ->
                Candidate(title = t.title, artist = t.artist, album = t.album, durationMs = t.durationMs, isrc = t.isrc, mbRecording = t.mbRecording)
            }
            val image = p.coverRef.takeIf { it.isNotEmpty() }?.let { ref ->
                runCatching {
                    val bytes = api.cover(ref) ?: return@runCatching null
                    File(dir, "playlist-images/${s.id}-${p.id.hashCode()}.jpg").apply { parentFile?.mkdirs(); writeBytes(bytes) }.absolutePath
                }.getOrNull()
            }
            playlists.saveMirror(ImportedPlaylist(p.name, items, "${s.id}:${p.id}"), p.description, image, PlaylistOrigin.SERVER_SYNC)
        }
        dir.mkdirs()
        File(stateFile.path + ".tmp").apply { writeText(next.toString()); renameTo(stateFile) }
        return lists.size
    }

    // ------------------------------------------------------------------ reproducir y descargar

    /** El original por la caché de streaming (se reproduce mientras baja). Null si no se pudo. */
    internal suspend fun open(inst: InstanceEntity): ParcelFileDescriptor? = withContext(Dispatchers.IO) {
        val s = dao.source(inst.sourceId) ?: return@withContext null
        try {
            val api = api(s)
            val ext = inst.path.substringAfterLast('.', "").takeIf { it.length in 2..5 }?.lowercase() ?: inst.format.lowercase()
            streamCache.complete(cacheKey(inst), ext)?.let { return@withContext ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
            var size = inst.size
            if (size <= 0) {
                size = api.size(inst.location)
                if (size > 0) dao.updateInstance(inst.copy(size = size))
            }
            if (size <= 0) return@withContext null
            streamCache.open(cacheKey(inst), ext, size) { offset, consume -> api.fetchFrom(inst.location, offset, consume) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            null
        }
    }

    internal suspend fun directLink(inst: InstanceEntity): String? = withContext(Dispatchers.IO) {
        val s = dao.source(inst.sourceId) ?: return@withContext null
        runCatching { api(s).directUrl(inst.location) }.getOrNull()
    }

    /** Baja el original entero a [target] (descargas sin conexión). */
    internal suspend fun downloadTo(s: SourceEntity, inst: InstanceEntity, target: File) = withContext(Dispatchers.IO) {
        val tmp = File(target.path + ".part")
        tmp.parentFile?.mkdirs()
        tmp.outputStream().use { out -> api(s).fetchFrom(inst.location, 0) { it.copyTo(out, 256 * 1024) } }
        if (!tmp.renameTo(target)) throw IOException(tr("No se pudo guardar la descarga", "Couldn't save the download"))
    }

    private fun cacheKey(i: InstanceEntity) = "${i.sourceId}|${i.location}|${i.rev}"

    companion object {
        const val SCHEME = "nimbeat-server"
        const val RECONNECT = "El servidor pide volver a iniciar sesión"
        private const val CLIENT_ID = "clientId"

        private fun key(sourceId: Long) = "server.$sourceId"

        fun uriOf(sourceId: Long, id: String): String = Uri.Builder().scheme(SCHEME).authority(sourceId.toString()).appendPath(id).build().toString()

        /** Cambia si cambió el archivo (no por completar la frecuencia después). */
        internal fun revOf(t: ServerTrack) = "${t.size}|${t.ext}"

        internal fun instanceOf(sid: Long, t: ServerTrack, now: Long): InstanceEntity {
            val albumArtist = t.albumArtist.ifBlank { t.artist.substringBefore(';') }
            val ext = t.ext.ifEmpty { t.format.lowercase() }
            val path = t.path.trim().trimStart('/').ifEmpty {
                "${clean(albumArtist)}/${clean(t.album.ifBlank { t.title })}/%02d - %s.%s".format(t.number, clean(t.title), ext)
            }
            return InstanceEntity(
                sourceId = sid, location = t.id, uri = uriOf(sid, t.id), path = path,
                folder = "album:" + t.albumId.ifEmpty { (albumArtist + "|" + t.album).lowercase() },
                rev = revOf(t), size = t.size, format = t.format,
                title = t.title.ifBlank { path.substringAfterLast('/').substringBeforeLast('.') }, artist = t.artist, album = t.album,
                albumArtist = t.albumArtist, genre = t.genre, year = t.year, disc = t.disc, number = t.number, durationMs = t.durationMs,
                sampleRate = t.sampleRate, bitDepth = t.bitDepth, channels = t.channels, bitrateKbps = t.bitrateKbps,
                isrc = t.isrc.uppercase().filter { it.isLetterOrDigit() }, mbRecording = t.mbRecording,
                fromPath = false, scannedAt = now,
            )
        }

        private fun signature(i: InstanceEntity) = listOf(i.rev, i.title, i.artist, i.album, i.albumArtist, i.number, i.disc, i.durationMs,
            i.isrc, i.year, i.folder, i.path, i.sampleRate, i.bitDepth, i.genre).joinToString("\u0001")

        private fun clean(s: String) = s.replace('/', '-').trim()
    }
}
