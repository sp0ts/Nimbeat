package app.nimbeat.library.lyrics

import android.content.Context
import android.net.Uri
import app.nimbeat.library.db.LibraryDao
import app.nimbeat.library.db.LyricsEntity
import app.nimbeat.library.db.LyricsSource
import app.nimbeat.library.tidal.Tidal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.util.Collections

/** La canción de la que se quiere la letra: lo que suena en el reproductor. */
data class LyricsRequest(
    /** La canción en la biblioteca, o null (catálogo de Tidal, archivo abierto con "Abrir con Nimbeat"). */
    val trackId: Long?, val uri: String, val title: String, val artist: String, val album: String, val durationMs: Long,
    /** La copia que suena (fuente y ubicación), para leer su letra incrustada o el .lrc de al lado. */
    val sourceId: Long? = null, val location: String? = null,
)

/** Lo que muestra el panel de Letras. */
sealed interface LyricsState {
    data object Loading : LyricsState
    data class Shown(val text: LyricText, val source: String, val offsetMs: Long, val raw: String) : LyricsState
    data object Instrumental : LyricsState
    /** El usuario quitó la letra: no se busca sola de nuevo. */
    data object Removed : LyricsState
    /** No se encontró. [offline]: faltó la conexión (se vuelve a intentar); [searchedOnline]: se buscó en internet. */
    data class Missing(val searchedOnline: Boolean, val offline: Boolean = false) : LyricsState
}

/**
 * Letras (D-133). Orden de búsqueda: la letra **incrustada** en el archivo, el **.lrc** con el mismo nombre al lado,
 * **Tidal** (si la canción está en Tidal y hay sesión) y **LRCLIB** (si "Buscar en internet" está activo). Gana la
 * primera **sincronizada**; si ninguna tiene tiempos, la primera sin tiempos. Lo encontrado se guarda en la tabla
 * `lyrics` (no se vuelve a pedir); lo del usuario (escrita, importada, sincronizada a mano o quitada) nunca se pisa.
 */
class Lyrics(
    context: Context,
    private val dao: LibraryDao,
    private val lrclib: LrcLib,
    private val tidal: Tidal,
    /** La letra incrustada de la copia que suena (lee solo las etiquetas). */
    private val embedded: suspend (LyricsRequest) -> String?,
    /** El .lrc al lado de la copia que suena. */
    private val sidecar: suspend (LyricsRequest) -> String?,
) {
    private val prefs = context.getSharedPreferences("lyrics", Context.MODE_PRIVATE)

    /** Buscar en LRCLIB lo que no traen tus archivos. Envía artista, título, álbum y duración de lo que suena. */
    var online: Boolean
        get() = prefs.getBoolean("online", true)
        set(v) { prefs.edit().putBoolean("online", v).apply(); misses.clear(); bump() }

    /** Usar las letras de Tidal para las canciones que también están en Tidal. */
    var useTidal: Boolean
        get() = prefs.getBoolean("tidal", true)
        set(v) { prefs.edit().putBoolean("tidal", v).apply(); misses.clear(); bump() }

    /** Tamaño del texto del panel: 0 normal, 1 grande. */
    var large: Boolean
        get() = prefs.getBoolean("large", false)
        set(v) { prefs.edit().putBoolean("large", v).apply(); bump() }

    /** Cambia cuando algo de las letras cambia: el panel vuelve a cargar. */
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version
    private fun bump() { _version.value++ }

    val foundCount: Flow<Int> = dao.foundLyricsCount()
    val ownCount: Flow<Int> = dao.lyricsCount(LyricsSource.USER)
    val removedCount: Flow<Int> = dao.lyricsCount(LyricsSource.NONE)

    /** Canciones sin letra en esta sesión: no se vuelve a preguntar a internet cada vez que suenan. */
    private val misses = Collections.synchronizedSet(HashSet<String>())

    suspend fun keyOf(r: LyricsRequest): String = withContext(Dispatchers.IO) {
        r.trackId?.let(dao::matchKeyOf)
            ?: Uri.parse(r.uri).takeIf { it.scheme == Tidal.SCHEME }?.lastPathSegment?.let { "tidal:$it" }
            ?: "uri:${r.uri}"
    }

    /** La letra guardada o, si no hay, la busca (con [force], también lo que ya se buscó sin éxito en esta sesión). */
    suspend fun load(r: LyricsRequest, force: Boolean = false): LyricsState = withContext(Dispatchers.IO) {
        val key = keyOf(r)
        dao.lyricsOf(key)?.let { return@withContext stateOf(it) }
        if (!force && key in misses) return@withContext LyricsState.Missing(searchedOnline = online)
        val found = ArrayList<Pair<String, String>>()   // (fuente, texto), en orden de preferencia
        var offline = false
        fun best(): Pair<String, String>? = found.firstOrNull { Lrc.parse(it.second).synced }

        runCatching { embedded(r) }.getOrNull()?.takeIf { it.isNotBlank() }?.let { found += LyricsSource.EMBEDDED to it }
        if (best() == null) runCatching { sidecar(r) }.getOrNull()?.takeIf { it.isNotBlank() }?.let { found += LyricsSource.FILE to it }
        val refs = HashMap<String, String>()
        if (best() == null && useTidal) {
            val tid = tidalIdOf(r)
            if (tid != null) try {
                tidal.lyrics(tid)?.let { (lrc, plain) -> (lrc ?: plain)?.let { found += LyricsSource.TIDAL to it; refs[LyricsSource.TIDAL] = tid.toString() } }
            } catch (_: LyricsOffline) { offline = true }
        }
        var instrumental = false
        if (best() == null && online && r.title.isNotBlank() && r.artist.isNotBlank()) try {
            lrclib.find(r.artist, r.title, r.album, r.durationMs / 1000)?.let { c ->
                if (c.instrumental && c.best == null) instrumental = true
                c.best?.let { found += LyricsSource.LRCLIB to it; refs[LyricsSource.LRCLIB] = c.id.toString() }
            }
        } catch (_: LyricsOffline) { offline = true } catch (_: Exception) { offline = false }

        val pick = best() ?: found.firstOrNull { !Lrc.parse(it.second).isEmpty }
        when {
            pick != null -> {
                val e = LyricsEntity(key, pick.first, pick.second.trim(), Lrc.parse(pick.second).synced,
                    ref = refs[pick.first], updatedAt = System.currentTimeMillis())
                dao.putLyrics(e)
                stateOf(e)
            }
            instrumental -> {
                dao.putLyrics(LyricsEntity(key, LyricsSource.LRCLIB, "", false, updatedAt = System.currentTimeMillis()))
                LyricsState.Instrumental
            }
            else -> {
                if (!offline) misses += key
                LyricsState.Missing(searchedOnline = online, offline = offline)
            }
        }
    }

    /** Buscar a mano en LRCLIB (para elegir otra versión). */
    suspend fun search(query: String): List<LyricsCandidate> = lrclib.search(query = query)
        .filter { it.best != null }
        .sortedByDescending { it.hasSync }

    /** Usar una letra elegida de LRCLIB para esta canción. */
    suspend fun choose(r: LyricsRequest, c: LyricsCandidate) = save(r, LyricsSource.LRCLIB, c.best.orEmpty(), c.id.toString())

    /** La letra escrita, pegada, importada o sincronizada a mano por el usuario. */
    suspend fun saveOwn(r: LyricsRequest, text: String) = save(r, LyricsSource.USER, text, null)

    /** Quitar la letra de esta canción: queda sin letra y no se vuelve a buscar sola. */
    suspend fun remove(r: LyricsRequest) = save(r, LyricsSource.NONE, "", null)

    /** Olvidar lo guardado (también "quitada") y buscar de nuevo. */
    suspend fun reset(r: LyricsRequest): LyricsState {
        val key = keyOf(r)
        withContext(Dispatchers.IO) { dao.deleteLyrics(key) }
        misses -= key
        bump()
        return load(r, force = true)
    }

    /** El desfase de esta canción (positivo: la letra va antes). */
    suspend fun setOffset(r: LyricsRequest, ms: Long) = withContext(Dispatchers.IO) {
        val key = keyOf(r)
        dao.lyricsOf(key)?.let { dao.putLyrics(it.copy(offsetMs = ms.coerceIn(-30_000, 30_000))) }
        bump()
    }

    /** Borrar las letras encontradas solas (se vuelven a buscar); las tuyas y las quitadas se quedan. */
    suspend fun clearFound() = withContext(Dispatchers.IO) { dao.clearFoundLyrics(); misses.clear(); bump() }

    private suspend fun save(r: LyricsRequest, source: String, text: String, ref: String?) = withContext(Dispatchers.IO) {
        val key = keyOf(r)
        dao.putLyrics(LyricsEntity(key, source, text.trim(), Lrc.parse(text).synced, ref = ref, updatedAt = System.currentTimeMillis()))
        misses -= key
        bump()
    }

    private fun tidalIdOf(r: LyricsRequest): Long? {
        val uri = Uri.parse(r.uri)
        if (uri.scheme == Tidal.SCHEME) return uri.lastPathSegment?.toLongOrNull()
        return r.trackId?.let(dao::tidalLocationOf)?.toLongOrNull()
    }

    private fun stateOf(e: LyricsEntity): LyricsState = when {
        e.source == LyricsSource.NONE -> LyricsState.Removed
        e.text.isBlank() -> LyricsState.Instrumental
        else -> LyricsState.Shown(Lrc.parse(e.text), e.source, e.offsetMs, e.text)
    }

    companion object {
        fun sourceName(source: String) = when (source) {
            LyricsSource.EMBEDDED -> "Del archivo"
            LyricsSource.FILE -> "Archivo .lrc"
            LyricsSource.TIDAL -> "Tidal"
            LyricsSource.LRCLIB -> "LRCLIB"
            LyricsSource.USER -> "Tuya"
            else -> ""
        }
    }
}
