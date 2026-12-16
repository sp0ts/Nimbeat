package app.nimbeat

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import app.nimbeat.engine.MqaCheck
import app.nimbeat.library.Library
import app.nimbeat.library.db.AnalysisEntity
import app.nimbeat.library.db.MqaCandidate
import app.nimbeat.library.db.SourceKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Revisión de MQA en segundo plano (D-145): después de agregar canciones (al terminar un escaneo) y al abrir la app,
 * revisa las copias que todavía no se miraron, varias a la vez, sin reproducirlas.
 *
 * - Del teléfono (y lo descargado) se lee el archivo directo: no gasta datos.
 * - De la nube (Dropbox, servidores, carpetas de red) se bajan solo los primeros megas, y solo con Wi-Fi.
 * - Solo se guarda si es MQA o no; nada de "dudosos".
 */
class MqaScan(private val context: Context, private val library: Library, private val scope: CoroutineScope) {
    data class State(
        val running: Boolean = false, val checked: Int = 0, val found: Int = 0,
        /** Faltan copias de la nube y no hay Wi-Fi: se revisan cuando vuelva. */
        val waitingWifi: Boolean = false,
    )

    private val prefs = context.getSharedPreferences("mqa", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private var job: Job? = null
    private val tmp = File(context.cacheDir, "mqa-check").apply { mkdirs() }

    /** Interruptor de Ajustes › Biblioteca (encendido por defecto). */
    var enabled: Boolean
        get() = prefs.getBoolean(ENABLED, true)
        set(v) { prefs.edit().putBoolean(ENABLED, v).apply(); if (v) kick() else stop() }

    /** Revisa lo que falte (si ya está revisando, no hace nada). */
    fun kick(delayMs: Long = 0): Job? {
        if (!enabled) return null
        synchronized(this) {
            if (job?.isActive == true) return job
            return scope.launch(Dispatchers.IO) { if (delayMs > 0) delay(delayMs); run() }.also { job = it }
        }
    }

    fun stop() { job?.cancel() }

    private suspend fun run() {
        val skip = HashSet<Long>()   // no se pudieron abrir en esta pasada (red): se reintentan la próxima vez
        _state.update { it.copy(running = true, waitingWifi = false) }
        try {
            while (true) {
                val wifi = unmetered()
                val batch = library.dao.mqaPending(all = wifi, skip = skip.toList().takeLast(MAX_SKIP), limit = BATCH)
                if (batch.isEmpty()) break
                coroutineScope {
                    val local = Semaphore(LOCAL_PARALLEL)
                    val remote = Semaphore(REMOTE_PARALLEL)
                    batch.map { c ->
                        async {
                            (if (c.kind == SourceKind.LOCAL) local else remote).withPermit {
                                val ok = check(c)
                                if (!ok) synchronized(skip) { skip += c.id }
                            }
                        }
                    }.awaitAll()
                }
                if (skip.size >= MAX_SKIP) break
            }
            val left = library.dao.mqaPendingCount()
            _state.update { it.copy(waitingWifi = left > 0 && !unmetered()) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("Nimbeat", "Revisión MQA: ${e.message}")
        } finally {
            _state.update { it.copy(running = false) }
        }
    }

    /** Revisa una copia. False si no se pudo abrir (sin red, sin permiso): se reintenta otra vez. */
    private suspend fun check(c: MqaCandidate): Boolean = withContext(Dispatchers.IO) {
        val uri = Uri.parse(c.uri)
        val json = if (uri.scheme == "content" || uri.scheme == "file") {
            runCatching { context.contentResolver.openFileDescriptor(uri, "r")?.use { MqaCheck.analyze(it.fd, SECONDS) } }.getOrNull()
        } else {
            head(c, uri)?.let { f -> try { android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { MqaCheck.analyze(it.fd, SECONDS) } } finally { f.delete() } }
        } ?: return@withContext false
        val j = runCatching { JSONObject(json) }.getOrNull() ?: return@withContext false
        // Un archivo que el decodificador no entiende queda marcado (-1) para no volver a bajarlo.
        val hits = if (j.has("error")) -1 else j.optInt("mqa")
        library.dao.insertAnalysis(AnalysisEntity(
            instanceId = c.id, rev = c.rev, mqa = hits, mqaRate = j.optInt("mqaRate"), mqaStudio = j.optBoolean("mqaStudio"),
            upsampled = false, lossy = false, padded = false, realBits = 0, cutoffHz = 0, analyzedAt = System.currentTimeMillis(),
        ))
        _state.update { it.copy(checked = it.checked + 1, found = it.found + if (hits >= 2) 1 else 0) }
        true
    }

    /**
     * Los primeros megas de una copia de la nube en un archivo temporal (o el archivo descargado, entero): la cabecera
     * (que puede traer una portada grande) y unos 10 segundos de audio. Null si no se pudo.
     */
    private suspend fun head(c: MqaCandidate, uri: Uri): File? {
        val budget = (HEADER_BYTES + c.bitrateKbps.coerceAtLeast(3000).toLong() * 1000 / 8 * AUDIO_SECONDS).let { if (c.size > 0) minOf(it, c.size) else it }
        val pfd = runCatching { library.open(uri) }.getOrNull() ?: return null
        val out = File(tmp, "${c.id}.part")
        return try {
            pfd.use { p ->
                java.io.FileInputStream(p.fileDescriptor).use { input ->
                    out.outputStream().use { o ->
                        val buf = ByteArray(64 * 1024)
                        var left = budget
                        while (left > 0) {
                            val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                            if (n <= 0) break
                            o.write(buf, 0, n)
                            left -= n
                        }
                    }
                }
            }
            out.takeIf { it.length() > 0 }
        } catch (e: Exception) {
            out.delete()
            null
        }
    }

    private fun unmetered(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private companion object {
        const val ENABLED = "enabled"
        const val SECONDS = 10.0
        const val AUDIO_SECONDS = 12
        const val HEADER_BYTES = 2L * 1024 * 1024
        const val BATCH = 48
        const val LOCAL_PARALLEL = 4
        const val REMOTE_PARALLEL = 3
        const val MAX_SKIP = 400
    }
}
