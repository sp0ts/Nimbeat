package app.nimbeat.library.server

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
import app.nimbeat.library.net.isMetered
import app.nimbeat.library.playlists.Candidate
import app.nimbeat.library.playlists.ImportedPlaylist
import app.nimbeat.library.playlists.Playlists
import app.nimbeat.library.scan.ScanState
import app.nimbeat.library.scan.Scanner
import app.nimbeat.library.stream.StreamCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONArray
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
        File(dir, "$sourceId.stars.json").delete()
        prefs.edit().apply { listOf(WIFI_Q, MOBILE_Q, STARS, SCROBBLE, PLAYLISTS, SKIP, PENDING).forEach { remove(it + sourceId) } }.apply()
    }

    // ------------------------------------------------------------------ ajustes de cada servidor (D-146)

    /** Calidad pedida al servidor en kbps; 0 = el original. Con datos móviles se usa [mobile]. */
    fun quality(sourceId: Long, mobile: Boolean): Int = prefs.getInt((if (mobile) MOBILE_Q else WIFI_Q) + sourceId, 0)
    fun setQuality(sourceId: Long, mobile: Boolean, kbps: Int) = prefs.edit().putInt((if (mobile) MOBILE_Q else WIFI_Q) + sourceId, kbps).apply()

    /** La calidad que toca con la red de ahora. */
    fun currentQuality(sourceId: Long): Int = quality(sourceId, isMetered(context))

    /** Los me gusta van y vienen entre Nimbeat y el servidor (estrellas en Navidrome, favoritos en Jellyfin). */
    fun syncLikes(sourceId: Long): Boolean = prefs.getBoolean(STARS + sourceId, true)
    fun setSyncLikes(sourceId: Long, on: Boolean) {
        prefs.edit().putBoolean(STARS + sourceId, on).remove(PENDING + sourceId).apply()
        // Al volver a encender, la primera pasada vuelve a ser una unión (no se borra nada de ningún lado).
        if (!on) File(dir, "$sourceId.stars.json").delete()
    }

    /** Lo que suena se cuenta en el servidor (historial, "más escuchadas" y Last.fm si el servidor lo tiene). */
    fun countPlays(sourceId: Long): Boolean = prefs.getBoolean(SCROBBLE + sourceId, true)
    fun setCountPlays(sourceId: Long, on: Boolean) = prefs.edit().putBoolean(SCROBBLE + sourceId, on).apply()

    /** Copiar las playlists del servidor. Al apagarlo se borran las copias (las del servidor no se tocan). */
    fun copyPlaylists(sourceId: Long): Boolean = prefs.getBoolean(PLAYLISTS + sourceId, true)
    fun setCopyPlaylists(sourceId: Long, on: Boolean) {
        prefs.edit().putBoolean(PLAYLISTS + sourceId, on).apply()
        if (!on) {
            mirrors(sourceId).forEach { p -> p.imagePath?.let { File(it).delete() }; dao.deletePlaylist(p.id) }
            File(dir, "$sourceId.json").delete()
        }
    }

    /** Bibliotecas del servidor que no se traen (vacío: todas; las nuevas entran solas). */
    fun excludedFolders(sourceId: Long): Set<String> = prefs.getStringSet(SKIP + sourceId, emptySet())!!.toSet()
    fun setExcludedFolders(sourceId: Long, ids: Set<String>) = prefs.edit().putStringSet(SKIP + sourceId, ids).apply()

    /** Las bibliotecas de música del servidor, para elegir cuáles traer. */
    suspend fun folders(sourceId: Long): List<ServerFolder> = withContext(Dispatchers.IO) {
        val s = dao.source(sourceId) ?: return@withContext emptyList()
        api(s).folders()
    }

    // ------------------------------------------------------------------ sincronizar

    /** Trae todas las canciones y las playlists del servidor y deja la biblioteca igual. */
    internal suspend fun sync(s: SourceEntity, report: (ScanState) -> Unit) = withContext(Dispatchers.IO) {
        val api = api(s)
        report(ScanState(ScanState.Phase.LISTING))
        val found = try {
            val skip = excludedFolders(s.id)
            val only = if (skip.isEmpty()) null else api.folders().map { it.id }.takeIf { it.isNotEmpty() }?.filter { it !in skip }?.toSet()
            if (only != null && only.isEmpty()) emptyList()
            else api.tracks({ n -> report(ScanState(ScanState.Phase.LISTING, done = n)) }, only)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ServerAuthException) {
            throw Scanner.SourceFailure(RECONNECT, e)
        } catch (e: IOException) {
            throw Scanner.SourceFailure("No se pudo leer ${s.name}: ${e.message}", e)
        }
        val existing = dao.sourceInstances(s.id).associateBy { it.location }
        // Lo que ya tenía frecuencia y bits (de antes o de reproducirlo) no se vuelve a pedir.
        val known = found.map { t ->
            val old = existing[t.id]
            if (t.sampleRate == 0 && old != null && old.sampleRate > 0 && old.rev == revOf(t)) t.copy(sampleRate = old.sampleRate, bitDepth = old.bitDepth) else t
        }
        report(ScanState(ScanState.Phase.READING, done = 0, total = known.size))
        val tracks = runCatching { api.completeFormats(known) }.getOrDefault(known)
        val changed = apply(s, tracks, existing) { done -> report(ScanState(ScanState.Phase.READING, done = done, total = tracks.size)) }
        val lists = if (!copyPlaylists(s.id)) 0 else runCatching { mirrorPlaylists(s, api) }.getOrElse { if (it is CancellationException) throw it; 0 }
        val likes = if (!api.stars || !syncLikes(s.id)) 0 else runCatching { syncStars(s, api) }.getOrElse { if (it is CancellationException) throw it; 0 }
        dao.updateSource(s.copy(lastScanAt = System.currentTimeMillis(), lastError = null))
        report(ScanState(ScanState.Phase.DONE, total = changed,
            detail = "${tracks.size} canciones" + (if (lists > 0) " · $lists playlists" else "") + if (likes > 0) " · $likes me gusta" else ""))
    }

    // ------------------------------------------------------------------ me gusta y reproducciones (D-146)

    /**
     * Refleja los me gusta: primero manda lo que quedó pendiente, después lee las estrellas del servidor y las compara
     * con las de la vez anterior. Lo que se marcó en el servidor queda con me gusta aquí, y lo que se quitó, sin.
     * La primera vez es una unión: lo que tenías marcado en Nimbeat se marca en el servidor y viceversa.
     * Devuelve cuántas canciones cambiaron aquí.
     */
    private suspend fun syncStars(s: SourceEntity, api: ServerApi): Int {
        flushPending(s, api)
        val remote = api.starred()
        val file = File(dir, "${s.id}.stars.json")
        val before = runCatching { JSONArray(file.readText()).let { a -> (0 until a.length()).map(a::getString).toSet() } }.getOrNull()
        val now = System.currentTimeMillis()
        var changed = 0
        val likeHere = { loc: String -> dao.trackOf(s.id, loc)?.let { t -> if (!dao.isTrackLiked(t)) { dao.like(t, now); changed++ } } }
        val snapshot: Set<String>
        if (before == null) {
            val local = dao.likedLocations(s.id).toSet()
            (local - remote).forEach { loc -> if (runCatching { api.setStarred(loc, true) }.isFailure) addPending(s.id, loc, true) }
            (remote - local).forEach { likeHere(it) }
            snapshot = remote + local
        } else {
            (remote - before).forEach { likeHere(it) }
            (before - remote).forEach { loc -> dao.trackOf(s.id, loc)?.let { t -> if (dao.isTrackLiked(t)) { dao.unlike(t); changed++ } } }
            snapshot = remote
        }
        dir.mkdirs()
        File(file.path + ".tmp").apply { writeText(JSONArray(snapshot.toList()).toString()); renameTo(file) }
        return changed
    }

    /** Un me gusta puesto o quitado en Nimbeat: se refleja en cada servidor que tenga esa canción. */
    internal suspend fun likeChanged(trackId: Long, liked: Boolean) = withContext(Dispatchers.IO) {
        for (inst in dao.instancesOf(trackId)) {
            val s = dao.source(inst.sourceId) ?: continue
            if (!canStar(s.kind) || !syncLikes(s.id)) continue
            val ok = try {
                api(s).setStarred(inst.location, liked); true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            if (ok) removePending(s.id, inst.location) else addPending(s.id, inst.location, liked)
        }
    }

    private fun pending(sourceId: Long) = prefs.getStringSet(PENDING + sourceId, emptySet())!!.toSet()
    private fun addPending(sourceId: Long, loc: String, on: Boolean) = synchronized(prefs) {
        prefs.edit().putStringSet(PENDING + sourceId, pending(sourceId).filterNot { it.drop(2) == loc }.toSet() + "${if (on) 1 else 0}:$loc").apply()
    }
    private fun removePending(sourceId: Long, loc: String) = synchronized(prefs) {
        val p = pending(sourceId)
        if (p.any { it.drop(2) == loc }) prefs.edit().putStringSet(PENDING + sourceId, p.filterNot { it.drop(2) == loc }.toSet()).apply()
    }

    private suspend fun flushPending(s: SourceEntity, api: ServerApi) {
        for (e in pending(s.id)) {
            val loc = e.drop(2)
            try {
                api.setStarred(loc, e.startsWith("1"))
                removePending(s.id, loc)
            } catch (x: CancellationException) {
                throw x
            } catch (x: ServerAuthException) {
                throw x
            } catch (x: Exception) {
                // sigue pendiente; se reintenta en la próxima sincronización
            }
        }
    }

    /** Cuenta una reproducción en el servidor (después de 30 s o la mitad de la canción, como el historial). */
    internal suspend fun scrobble(sourceId: Long, location: String) = withContext(Dispatchers.IO) {
        val s = dao.source(sourceId) ?: return@withContext
        if (s.kind !in SourceKind.SERVERS || !countPlays(sourceId)) return@withContext
        try {
            api(s).scrobble(location)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // sin conexión o el servidor no lo acepta: no vale la pena insistir
        }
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

    /**
     * El original por la caché de streaming (se reproduce mientras baja). Si el servidor tiene una calidad elegida
     * para la red de ahora (D-146), suena la versión convertida por el servidor: se baja entera (pesa poco) y queda en
     * la caché. Si el original ya está entero en la caché, suena ese, porque no gasta datos. Null si no se pudo.
     */
    internal suspend fun open(inst: InstanceEntity): ParcelFileDescriptor? = withContext(Dispatchers.IO) {
        val s = dao.source(inst.sourceId) ?: return@withContext null
        try {
            val api = api(s)
            val ext = extOf(inst)
            streamCache.complete(cacheKey(inst), ext)?.let { return@withContext ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
            val kbps = if (api.converts) currentQuality(s.id) else 0
            if (kbps > 0 && (inst.bitrateKbps == 0 || inst.bitrateKbps > kbps)) {
                val converted = try {
                    converted(api, inst, kbps)
                } catch (e: ServerAuthException) {
                    throw e
                } catch (e: IOException) {
                    null   // si el servidor no convierte, suena el original: mejor gastar datos que quedarse sin música
                }
                converted?.let { return@withContext ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
            }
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

    /** La versión convertida a [kbps], desde la caché o pidiéndola al servidor. */
    private suspend fun converted(api: ServerApi, inst: InstanceEntity, kbps: Int): File {
        val key = cacheKey(inst) + "|q$kbps"
        CONVERTED_EXTS.firstNotNullOfOrNull { streamCache.complete(key, it) }?.let { return it }
        val part = streamCache.newPart()
        var ext = "ogg"
        try {
            api.fetchConverted(inst.location, kbps) { c ->
                ext = extOfType(c.contentType)
                part.outputStream().buffered(256 * 1024).use { c.input.copyTo(it, 256 * 1024) }
            }
        } catch (e: Throwable) {
            part.delete()
            throw e
        }
        return streamCache.adopt(key, ext, part)
    }

    /**
     * Prepara la canción con Wi-Fi (D-147): baja el original entero a la caché para que después suene sin gastar datos.
     * No hace nada si ya está o si se está bajando para sonar.
     */
    internal suspend fun prefetch(inst: InstanceEntity) = withContext(Dispatchers.IO) {
        val s = dao.source(inst.sourceId) ?: return@withContext
        val ext = extOf(inst)
        if (streamCache.has(cacheKey(inst), ext) || streamCache.inFlight(cacheKey(inst), ext)) return@withContext
        val api = runCatching { api(s) }.getOrNull() ?: return@withContext
        runCatching { streamCache.store(cacheKey(inst), ext) { out -> api.fetchFrom(inst.location, 0) { it.copyTo(out, 256 * 1024) } } }
            .onFailure { if (it is CancellationException) throw it }
    }

    /** Está entera en el teléfono (caché de streaming): suena sin gastar datos. */
    internal fun cachedWhole(inst: InstanceEntity): Boolean = streamCache.has(cacheKey(inst), extOf(inst))

    internal suspend fun directLink(inst: InstanceEntity): String? = withContext(Dispatchers.IO) {
        val s = dao.source(inst.sourceId) ?: return@withContext null
        runCatching { api(s).directUrl(inst.location) }.getOrNull()
    }

    /** Baja el original entero a [target] (descargas sin conexión). */
    internal suspend fun downloadTo(s: SourceEntity, inst: InstanceEntity, target: File) = withContext(Dispatchers.IO) {
        val tmp = File(target.path + ".part")
        tmp.parentFile?.mkdirs()
        tmp.outputStream().use { out -> api(s).fetchFrom(inst.location, 0) { it.copyTo(out, 256 * 1024) } }
        if (!tmp.renameTo(target)) throw IOException("No se pudo guardar la descarga")
    }

    private fun cacheKey(i: InstanceEntity) = "${i.sourceId}|${i.location}|${i.rev}"

    private fun extOf(i: InstanceEntity) = i.path.substringAfterLast('.', "").takeIf { it.length in 2..5 }?.lowercase() ?: i.format.lowercase()

    companion object {
        const val SCHEME = "nimbeat-server"
        const val RECONNECT = "El servidor pide volver a iniciar sesión"
        private const val CLIENT_ID = "clientId"
        private const val WIFI_Q = "wifiQ."
        private const val MOBILE_Q = "mobileQ."
        private const val STARS = "stars."
        private const val SCROBBLE = "scrobble."
        private const val PLAYLISTS = "playlists."
        private const val SKIP = "skip."
        private const val PENDING = "pending."
        private val CONVERTED_EXTS = listOf("ogg", "mp3", "m4a", "aac", "opus")

        /** Calidades que se pueden pedir al servidor (kbps; 0 = el original). */
        val QUALITIES = listOf(0, 320, 192, 128)

        /** El servidor convierte al vuelo (Navidrome/Subsonic y Jellyfin; Plex no, en esta versión). */
        fun canConvert(kind: String) = kind == SourceKind.SUBSONIC || kind == SourceKind.JELLYFIN

        /** El servidor tiene estrellas o favoritos para reflejar los me gusta. */
        fun canStar(kind: String) = kind == SourceKind.SUBSONIC || kind == SourceKind.JELLYFIN

        /** La extensión de la versión convertida, según lo que dijo el servidor. */
        internal fun extOfType(contentType: String): String {
            val t = contentType.substringBefore(';').trim().lowercase()
            return when {
                "mpeg" in t || "mp3" in t -> "mp3"
                "mp4" in t || "m4a" in t || "aac" in t -> "m4a"
                else -> "ogg"   // audio/ogg, audio/opus, application/ogg
            }
        }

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
