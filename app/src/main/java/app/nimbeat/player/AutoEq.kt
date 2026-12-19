package app.nimbeat.player

import app.nimbeat.library.Names
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Búsqueda en la base de AutoEQ (D-126; github.com/jaakkopasanen/AutoEq, licencia MIT): el índice de ~9000 audífonos se
 * baja una vez (unos 850 KB) y se guarda en la caché; al elegir uno se baja su `ParametricEQ.txt`.
 */
class AutoEq(private val cacheDir: File) {
    /** [path]: la ruta dentro de `results/`, tal como la escribe el índice (con %20). */
    data class Entry(val name: String, val source: String, val path: String) {
        val key: String = Names.key(name)
    }

    @Volatile private var entries: List<Entry>? = null

    /** El índice (de la caché si tiene menos de 30 días; si no hay red, el que haya). */
    suspend fun index(): List<Entry> = withContext(Dispatchers.IO) {
        entries?.let { return@withContext it }
        val file = File(cacheDir, "autoeq_index.md")
        val fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < 30L * 24 * 3600 * 1000
        if (!fresh) runCatching {
            val text = get("$BASE/INDEX.md")
            if (text.contains("](./")) { file.parentFile?.mkdirs(); file.writeText(text) }
        }.onFailure { if (!file.exists()) throw it }
        parseIndex(file.readText()).also { entries = it }
    }

    suspend fun search(query: String, limit: Int = 60): List<Entry> {
        val words = Names.key(query).split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return index().filter { e -> words.all { it in e.key } }
            .sortedWith(compareBy<Entry> { !it.key.startsWith(words.first()) }.thenBy { it.name.length })
            .take(limit)
    }

    /** La corrección de [e] como preset paramétrico. */
    suspend fun load(e: Entry): Eq.Preset = withContext(Dispatchers.IO) {
        val folder = e.path.substringAfterLast('/')
        val text = get("$BASE/${e.path}/$folder%20ParametricEQ.txt")
        Eq.parse(text, e.name, "AutoEQ · ${e.source}") ?: throw IllegalStateException(app.nimbeat.ui.str(app.nimbeat.R.string.aeq_no_filters))
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.setRequestProperty("User-Agent", "Nimbeat")
        try {
            if (c.responseCode != 200) throw java.io.IOException(app.nimbeat.ui.str(app.nimbeat.R.string.aeq_http, c.responseCode))
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    companion object {
        const val BASE = "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results"

        /** Líneas `- [Nombre](./fuente/ruta/Nombre) by Fuente on Equipo`. */
        fun parseIndex(text: String): List<Entry> = text.lineSequence().mapNotNull { line ->
            if (!line.startsWith("- [")) return@mapNotNull null
            val mid = line.indexOf("](./")
            val by = line.lastIndexOf(") by ")
            if (mid < 0 || by < mid) return@mapNotNull null
            Entry(line.substring(3, mid), line.substring(by + 5).trim(), line.substring(mid + 4, by))
        }.toList()
    }
}
