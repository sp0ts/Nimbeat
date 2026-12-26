package app.nimbeat.library

import app.nimbeat.library.db.InstanceEntity
import app.nimbeat.library.db.LibraryDao
import app.nimbeat.library.db.OfflineEntity
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.TrackEntity
import app.nimbeat.library.stream.StreamCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Cómo va la cola de descargas. */
data class DownloadState(val queued: Int = 0, val done: Int = 0, val failed: Int = 0, val current: String = "", val lastError: String? = null) {
    val active: Boolean get() = queued > 0
}

/**
 * Calidad de las descargas (D-148). Lo que ya viene con pérdida (MP3, AAC, Opus…) nunca se vuelve a comprimir: queda
 * como está en cualquier calidad.
 */
enum class DownloadQuality(val key: String, val label: String, val detail: String) {
    MAX("max", "Máxima", "El archivo original, sin tocar"),
    MID("mid", "Intermedia", "FLAC 16 bits a 44,1 o 48 kHz: calidad CD, sin pérdida audible"),
    LOW("low", "Bajo espacio", "Opus 160 kbps: suena casi igual y ocupa mucho menos");

    companion object {
        fun of(key: String?): DownloadQuality = entries.firstOrNull { it.key == key } ?: MAX
    }
}

/** Convierte un archivo descargado a una calidad más liviana; lo pone la app (usa el motor). */
fun interface AudioConverter {
    /**
     * Convierte [input] a [output] en [quality] (Intermedia u Opus) con las etiquetas [tags]. Devuelve cómo quedó
     * ("FLAC 16/48", "Opus 160"); lanza [IOException] si no pudo (sin dejar [output]).
     */
    suspend fun convert(input: File, output: File, quality: DownloadQuality, tags: Map<String, String>): String
}

/** Estimación de una descarga para el diálogo de calidad: canciones a bajar, las que ya están y bytes aproximados. */
/** [tracks] por bajar y lo que ocuparían; [already] ya están en el teléfono, [otherQuality] de ellas descargadas en otra calidad. */
data class DownloadEstimate(val tracks: Int, val already: Int, val bytes: Long, val otherQuality: Int = 0)

/**
 * Descargas para escuchar sin conexión (D-47): copias enteras en el almacenamiento de la app, que no se borran
 * solas (a diferencia de la caché de streaming). Se baja la mejor copia de la nube de cada canción (la propia antes
 * que Tidal); si la canción ya está en el teléfono, no hace falta. Dos a la vez, sin frenar la reproducción.
 *
 * D-148: cada descarga tiene una calidad. Máxima guarda el original; Intermedia y Bajo espacio lo convierten en el
 * teléfono después de bajarlo. Tidal se baja de a una (para no arriesgar bloqueos) y solo queda dentro de la app.
 *
 * La cola se guarda en un archivo (D-141): si Android cierra la app, al volver a abrirse el proceso (por la app o por
 * el trabajo en segundo plano que la mantiene viva mientras descarga) sigue donde quedó.
 */
class Downloads(
    private val dao: LibraryDao,
    private val dir: File,
    private val cache: StreamCache,
    private val scope: CoroutineScope,
    /** Cómo bajar el archivo de una instancia de esa fuente a [target], o null si la fuente no es de la nube. */
    private val downloader: (SourceEntity) -> (suspend (InstanceEntity, File) -> Unit)?,
) {
    /** La calidad por defecto (Ajustes › Descargas). */
    var defaultQuality: () -> DownloadQuality = { DownloadQuality.MAX }
    /** El conversor (lo pone la app; sin él, se guarda el original). */
    var converter: () -> AudioConverter? = { null }
    /**
     * Tidal (D-148): baja la pista de [InstanceEntity] en la calidad de Tidal pedida; [target] da el archivo según la
     * extensión. Devuelve el archivo y cómo llegó. Null = Tidal no está conectado.
     */
    var tidal: (() -> (suspend (InstanceEntity, String, (String) -> File) -> Pair<File, String>)?) = { null }

    private data class Job(val instanceId: Long, val quality: DownloadQuality, val replace: Boolean)

    private val queue = Channel<Job>(Channel.UNLIMITED)
    private val pending = LinkedHashMap<Long, Job>()
    private val _state = MutableStateFlow(DownloadState())
    val state: StateFlow<DownloadState> = _state
    private val tidalLock = Mutex()   // de a una

    private val queueFile = File(dir.parentFile, dir.name + "-queue.txt")   // fuera de la carpeta de audio

    init {
        dir.mkdirs()
        repeat(WORKERS) { scope.launch { for (job in queue) work(job) } }
        // Lo que quedó pendiente la última vez ("id calidad reemplazo"; antes de la dev40, solo el id).
        val saved = runCatching {
            queueFile.readLines().mapNotNull { line ->
                val p = line.trim().split(' ')
                p[0].toLongOrNull()?.let { Job(it, DownloadQuality.of(p.getOrNull(1)), p.getOrNull(2) == "1") }
            }
        }.getOrDefault(emptyList())
        if (saved.isNotEmpty()) scope.launch { for (j in saved) add(j) }
    }

    private suspend fun add(job: Job) {
        val added = synchronized(pending) {
            if (job.instanceId in pending) false else { pending[job.instanceId] = job; savePending(); true }
        }
        if (added) {
            _state.update { it.copy(queued = it.queued + 1) }
            queue.send(job)
        }
    }

    /** Con el candado de [pending]. */
    private fun savePending() {
        runCatching {
            val tmp = File(queueFile.path + ".tmp")
            tmp.writeText(pending.values.joinToString("\n") { "${it.instanceId} ${it.quality.key} ${if (it.replace) 1 else 0}" })
            tmp.renameTo(queueFile)
        }
    }

    /**
     * Vacía la cola (lo que ya se bajó queda). Las que esperaban se saltan al llegarles el turno; las que se están
     * bajando terminan.
     */
    fun cancelAll() {
        synchronized(pending) { pending.clear(); savePending() }
    }

    /** Las fuentes de las que se puede descargar (las de la nube y servidores; Tidal si está conectado). */
    private fun canFetch(s: SourceEntity): Boolean = if (s.kind == SourceKind.TIDAL) tidal() != null else downloader(s) != null

    /** La copia que se bajaría de una canción: la propia antes que Tidal, después la de mejor calidad. */
    private fun pick(instances: List<InstanceEntity>, sources: Map<Long, SourceEntity>): InstanceEntity? =
        instances.filter { canFetch(sources.getValue(it.sourceId)) }
            .maxWithOrNull(compareBy<InstanceEntity> { sources.getValue(it.sourceId).kind != SourceKind.TIDAL }.then(Library.QUALITY))

    /**
     * Pone en la cola las canciones que todavía no se pueden escuchar sin conexión, en [quality]. Con [replace], las que
     * ya están descargadas en otra calidad se vuelven a hacer en esta ("Convertir lo descargado").
     */
    fun enqueue(tracks: List<TrackEntity>, quality: DownloadQuality? = null, replace: Boolean = false) = scope.launch { enqueueNow(tracks, quality, replace) }

    /**
     * Como [enqueue], con los ids de las canciones. Lee las canciones en el alcance de las descargas y no en el de la
     * pantalla: el diálogo que lo pide se cierra en el mismo toque, y con él se cancelaría su alcance.
     */
    fun enqueueIds(ids: List<Long>, quality: DownloadQuality? = null, replace: Boolean = false) = scope.launch {
        enqueueNow(ids.chunked(900).flatMap { dao.tracks(it) }, quality, replace)
    }

    private suspend fun enqueueNow(tracks: List<TrackEntity>, quality: DownloadQuality?, replace: Boolean) {
        val q = quality ?: defaultQuality()
        val sources = dao.sources().associateBy { it.id }
        for (t in tracks) {
            val instances = dao.instancesOf(t.id).filter { sources[it.sourceId] != null }
            if (instances.any { sources.getValue(it.sourceId).kind == SourceKind.LOCAL }) continue   // ya está en el teléfono
            val valid = validOf(instances)
            if (valid.isNotEmpty()) {
                if (!replace) continue
                val o = valid.first()
                if (DownloadQuality.of(o.quality) != q) add(Job(o.instanceId, q, true))
                continue
            }
            val best = pick(instances, sources) ?: continue
            add(Job(best.id, q, false))
        }
    }

    /** "Convertir lo descargado" (D-148): todo lo descargado pasa a [quality]. */
    fun convertAll(quality: DownloadQuality) = scope.launch {
        for (o in dao.allOffline()) {
            if (DownloadQuality.of(o.quality) == quality) continue
            val inst = dao.instanceById(o.instanceId) ?: continue
            if (inst.rev != o.rev || !File(o.path).exists()) continue
            add(Job(o.instanceId, quality, true))
        }
    }

    /** Cuánto ocuparía bajar [tracks] en [quality] (aproximado: antes de bajar no se sabe el tamaño exacto). */
    suspend fun estimate(tracks: List<TrackEntity>, quality: DownloadQuality): DownloadEstimate = withContext(Dispatchers.IO) {
        val sources = dao.sources().associateBy { it.id }
        var count = 0
        var already = 0
        var bytes = 0L
        var other = 0
        for (t in tracks) {
            val instances = dao.instancesOf(t.id).filter { sources[it.sourceId] != null }
            if (instances.any { sources.getValue(it.sourceId).kind == SourceKind.LOCAL }) { already++; continue }
            val valid = validOf(instances)
            if (valid.isNotEmpty()) { already++; if (valid.none { DownloadQuality.of(it.quality) == quality }) other++; continue }
            val best = pick(instances, sources) ?: continue
            count++
            bytes += estimateOf(best, sources.getValue(best.sourceId).kind, quality, mqa(best))
        }
        DownloadEstimate(count, already, bytes, other)
    }

    private fun validOf(instances: List<InstanceEntity>): List<OfflineEntity> =
        dao.offlineOf(instances.map { it.id }).filter { o -> instances.any { it.id == o.instanceId && it.rev == o.rev } && File(o.path).exists() }

    private fun mqa(inst: InstanceEntity): Boolean = (dao.analysisOf(inst.id)?.takeIf { it.rev == inst.rev }?.mqa ?: 0) >= 2

    private suspend fun work(job: Job) {
        if (synchronized(pending) { pending[job.instanceId] != job }) {   // se canceló mientras esperaba
            _state.update { it.copy(queued = (it.queued - 1).coerceAtLeast(0)) }
            return
        }
        var closing = false
        try {
            val inst = dao.instanceById(job.instanceId) ?: return
            val source = dao.source(inst.sourceId) ?: return
            _state.update { it.copy(current = inst.title.ifBlank { inst.path.substringAfterLast('/') }) }
            download(inst, source, job)
            _state.update { it.copy(done = it.done + 1) }
        } catch (e: CancellationException) {
            closing = true   // se cierra el scope (la app): la descarga sigue en la cola guardada para la próxima vez (D-141)
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(failed = it.failed + 1, lastError = e.message ?: e.javaClass.simpleName) }
        } finally {
            if (!closing) synchronized(pending) { if (pending[job.instanceId] == job) pending.remove(job.instanceId); savePending() }
            _state.update { val q = it.queued - 1; if (q <= 0) it.copy(queued = 0, current = "") else it.copy(queued = q) }
        }
    }

    private suspend fun download(inst: InstanceEntity, source: SourceEntity, job: Job) {
        val q = job.quality
        val existing = dao.offline(inst.id)?.takeIf { it.rev == inst.rev && File(it.path).exists() }
        if (existing != null && DownloadQuality.of(existing.quality) == q) return
        val isTidal = source.kind == SourceKind.TIDAL
        val convertTo = convertFor(inst.format, inst.sampleRate, inst.bitDepth, source.kind, q, mqa(inst))
        val base = sha1("${inst.sourceId}|${inst.location}")
        fun named(ext: String, part: String = "") = File(dir, base + part + "." + ext.lowercase().filter { it.isLetterOrDigit() }.take(8))

        // 1. El archivo de partida: lo ya descargado si alcanza (bajar calidad no necesita la red), si no la nube.
        val have = existing?.let { DownloadQuality.of(it.quality) }
        if (existing != null && convertTo == null && have != null && have.ordinal <= q.ordinal) {
            // Bajar de calidad algo que en la nueva queda igual (un FLAC 16/44,1 en Intermedia, un MP3): solo se anota.
            dao.insertOffline(existing.copy(quality = q.key))
            return
        }
        val reuse = existing != null && convertTo != null && have != null && (have == DownloadQuality.MAX || (have == DownloadQuality.MID && q == DownloadQuality.LOW))
        var original: File
        var arrived = ""
        if (reuse) {
            original = File(existing!!.path)
        } else if (isTidal) {
            val get = tidal() ?: throw IOException(tr("Tidal no está conectado", "Tidal isn't connected"))
            val tq = tidalQualityFor(q)
            val (file, how) = tidalLock.withLock { get(inst, tq) { ext -> if (convertTo != null) named(ext, ".src") else named(ext) } }
            original = file
            arrived = how
        } else {
            val get = downloader(source) ?: return
            val ext = inst.path.substringAfterLast('.', "bin")
            val target = if (convertTo != null) named(ext, ".src") else named(ext)
            // si ya se escuchó entera, se copia de la caché de streaming sin volver a la red
            val cached = cache.complete(Library.streamKey(inst), ext.lowercase())
            if (cached != null) {
                publish(target, atLeast = cached.length()) { cached.copyTo(it, overwrite = true) }
            } else {
                get(inst, target)
            }
            original = target
        }

        // 2. Convertir (D-148) si hace falta y la app sabe hacerlo; si no, queda el original.
        var final = original
        var format = arrived
        var quality = q
        val conv = convertTo?.let { converter() }
        if (convertTo != null && conv != null) {
            val out = named(if (convertTo == DownloadQuality.LOW) "opus" else "flac")
            val tmp = File(out.path + ".part")
            try {
                format = conv.convert(original, tmp, convertTo, tagsOf(inst))
                if (!tmp.renameTo(out)) throw IOException(tr("No se pudo guardar ${out.name}", "Couldn't save ${out.name}"))
            } catch (e: Exception) {
                tmp.delete()
                if (!reuse) original.delete()
                throw e
            }
            if (original.path != out.path) original.delete()
            final = out
        } else if (convertTo != null) {
            quality = DownloadQuality.MAX   // sin conversor: el original
        }
        if (final.path.contains(".src.")) {   // se iba a convertir y no se pudo: queda con su nombre normal
            val plain = File(final.path.replace(".src.", "."))
            if (final.renameTo(plain)) final = plain
        }
        dao.insertOffline(OfflineEntity(inst.id, final.path, inst.rev, final.length(), System.currentTimeMillis(), quality.key, format))
        if (existing != null && existing.path != final.path) File(existing.path).delete()
    }

    private fun tagsOf(i: InstanceEntity): Map<String, String> = buildMap {
        put("TITLE", i.title); put("ARTIST", i.artist); put("ALBUM", i.album); put("ALBUMARTIST", i.albumArtist)
        put("GENRE", i.genre)
        if (i.year > 0) put("DATE", i.year.toString())
        if (i.number > 0) put("TRACKNUMBER", i.number.toString())
        if (i.disc > 0) put("DISCNUMBER", i.disc.toString())
        if (i.isrc.isNotBlank()) put("ISRC", i.isrc)
    }.filterValues { it.isNotBlank() }

    /** Quita las copias descargadas de esas canciones (el original en la nube no se toca). */
    fun remove(tracks: List<TrackEntity>) = scope.launch {
        for (t in tracks) {
            val ids = dao.instancesOf(t.id).map { it.id }
            for (o in dao.offlineOf(ids)) {
                File(o.path).delete()
                dao.deleteOffline(o.instanceId)
            }
        }
    }

    /** Borra todo lo descargado de un tipo de fuente (Tidal al cerrar sesión, D-148). */
    fun removeKind(kind: String) = scope.launch {
        synchronized(pending) {
            val gone = pending.values.filter { j -> dao.instanceById(j.instanceId)?.let { dao.source(it.sourceId)?.kind } == kind }
            gone.forEach { pending.remove(it.instanceId) }
            if (gone.isNotEmpty()) savePending()
        }
        for (o in dao.offlineOfKind(kind)) {
            File(o.path).delete()
            dao.deleteOffline(o.instanceId)
        }
    }

    /**
     * Revalida las descargas de Tidal cada 30 días (D-148): [check] dice si la pista se puede seguir teniendo (true),
     * si ya no (false: se borra) o si no se pudo saber (null: se prueba otro día).
     */
    suspend fun revalidate(kind: String, maxAgeMs: Long, check: suspend (InstanceEntity) -> Boolean?) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        for (o in dao.offlineOfKind(kind)) {
            val last = if (o.checkedAt > 0) o.checkedAt else o.addedAt
            if (now - last < maxAgeMs) continue
            val inst = dao.instanceById(o.instanceId) ?: continue
            when (check(inst)) {
                true -> dao.setOfflineChecked(o.instanceId, now)
                false -> { File(o.path).delete(); dao.deleteOffline(o.instanceId) }
                null -> {}
            }
        }
    }

    /** Borra archivos que ya no corresponden a ninguna descarga (por ejemplo, de una fuente que se quitó). */
    fun cleanup() {
        if (_state.value.active) return   // una descarga en curso todavía no está en la base
        val used = dao.offlinePaths().toHashSet()
        dir.listFiles()?.forEach { if (it.path !in used) it.delete() }
    }

    private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        private const val WORKERS = 2
        private val LOSSY = setOf("MP3", "AAC", "OGG", "OPUS", "VORBIS", "WMA", "MPC", "MP2", "AC3")
        private val DSD = setOf("DSF", "DFF", "DSD")

        /** Calidad de Tidal para bajar en [q]: Bajo espacio parte del FLAC 16/44,1 y lo pasa a Opus (pesa menos que AAC 320). */
        fun tidalQualityFor(q: DownloadQuality): String = when (q) {
            DownloadQuality.MAX -> app.nimbeat.library.tidal.TidalQuality.HI_RES
            else -> app.nimbeat.library.tidal.TidalQuality.LOSSLESS
        }

        /**
         * A qué se convierte una copia para guardarla en [q] (null = se guarda tal cual): lo que ya tiene pérdida nunca;
         * Intermedia no toca lo que ya es FLAC de 16 bits hasta 48 kHz, ni MQA (se perdería el desplegado), ni Tidal en
         * calidad CD (ya llega así).
         */
        fun convertFor(format: String, rate: Int, bits: Int, kind: String, q: DownloadQuality, mqa: Boolean): DownloadQuality? {
            if (q == DownloadQuality.MAX) return null
            if (format.uppercase() in LOSSY) return null
            if (q == DownloadQuality.LOW) return DownloadQuality.LOW
            if (kind == SourceKind.TIDAL || mqa) return null
            val dsd = format.uppercase() in DSD
            if (!dsd && format.equals("FLAC", true) && bits in 1..16 && rate in 1..48000) return null
            return DownloadQuality.MID
        }

        /** Bytes aproximados de bajar [i] en [q]. */
        fun estimateOf(i: InstanceEntity, kind: String, q: DownloadQuality, mqa: Boolean): Long {
            val seconds = i.durationMs / 1000.0
            fun kbps(k: Int) = (seconds * k * 1000 / 8).toLong()
            val original = when {
                kind == SourceKind.TIDAL -> if (q == DownloadQuality.MAX && (i.sampleRate > 48000 || i.bitDepth > 16)) kbps(2600) else kbps(900)
                i.size > 0 -> i.size
                else -> kbps(maxOf(i.bitrateKbps, 900))
            }
            return when (convertFor(i.format, i.sampleRate, i.bitDepth, kind, q, mqa)) {
                null -> original
                DownloadQuality.LOW -> minOf(original, kbps(165))
                else -> minOf(original, if (i.format.uppercase() in DSD) kbps(2400) else kbps(850))
            }
        }
    }
}

/**
 * Deja [target] solo si [write] lo escribió entero (D-289): pasa por un temporal, que se borra si algo falla, y la copia
 * que hubiera antes queda como estaba. [atLeast]: los bytes que dijo tener la fuente (0 = no se sabe).
 */
internal inline fun publish(target: File, atLeast: Long = 0, write: (File) -> Unit) {
    val tmp = File(target.path + ".part")
    tmp.parentFile?.mkdirs()
    try {
        write(tmp)
        val size = tmp.length()
        if (size == 0L || size < atLeast) throw IOException(tr("llegó incompleta: $size de $atLeast bytes", "it arrived incomplete: $size of $atLeast bytes"))
        java.io.RandomAccessFile(tmp, "rw").use { it.fd.sync() }   // que el disco lleno se note aquí y no después
        if (!tmp.renameTo(target)) throw IOException(tr("No se pudo guardar ${target.name}", "Couldn't save ${target.name}"))
    } catch (e: Throwable) {
        tmp.delete()
        throw e
    }
}
