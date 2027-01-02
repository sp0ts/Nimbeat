package app.nimbeat.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.nimbeat.library.db.OWN_SOURCES

/**
 * Ajustes de la interfaz y de la biblioteca que valen para todas las fuentes (D-121, D-122). Se guardan en el
 * teléfono al cambiarlos. Los de cada fuente (organizar por, portada) se guardan con la fuente; "canciones repetidas" va en la biblioteca.
 */
class UiSettings(context: Context) {
    private val prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)

    /** Paleta elegida en Apariencia (D-102). */
    var paletteId by mutableStateOf(prefs.getString("palette", Palettes.Nocturno.id)!!)
        private set

    /** Artistas: false = del álbum (por defecto), true = de cada canción (D-122). */
    var artistsPerTrack by mutableStateOf(prefs.getBoolean("artistsPerTrack", false))
        private set

    /** Color según la portada que suena (D-103): en Ambient tiñe el fondo y viene encendido (D-150). */
    var coverColor by mutableStateOf(prefs.getBoolean("coverColor", true))
        private set

    /** Al abrir la app: true = la última biblioteca usada, false = la unificada (D-106, por defecto). */
    var openLastLibrary by mutableStateOf(prefs.getBoolean("openLastLibrary", false))
        private set

    /**
     * Lo elegido en la Biblioteca (D-349): el id de una fuente (la de Tidal es Streaming), [OWN_SOURCES] para todo lo propio,
     * [STREAMING] para Streaming aunque no haya cuenta, o 0 si no se eligió nada: lo propio o, si solo hay Tidal, Streaming.
     * Al abrir parte de la última solo si [openLastLibrary].
     */
    var librarySource by mutableStateOf(if (prefs.getBoolean("openLastLibrary", false)) prefs.getLong("librarySource", 0) else 0L)
        private set

    /** Tema (D-151): Sistema por defecto. */
    var themeMode by mutableStateOf(ThemeMode.entries.getOrElse(prefs.getInt("themeMode", 0)) { ThemeMode.SYSTEM })
        private set

    init { Nb.palette = Palettes.byId(paletteId); Nb.mode = themeMode }

    /** Búsquedas recientes, de la más nueva a la más vieja: consulta y cuándo se hizo. */
    var recentSearches by mutableStateOf(
        prefs.getString("recentSearches", "").orEmpty().lines().mapNotNull { line ->
            val at = line.indexOf('\t').takeIf { it > 0 } ?: return@mapNotNull null
            line.substring(at + 1) to line.substring(0, at).toLongOrNull().let { it ?: return@mapNotNull null }
        }
    )
        private set

    fun rememberSearch(raw: String) {
        val q = raw.trim().replace(Regex("\\s+"), " ")
        if (q.length < 2) return
        val next = (listOf(q to System.currentTimeMillis()) + recentSearches.filter { it.first != q }).take(12)
        recentSearches = next
        prefs.edit().putString("recentSearches", next.joinToString("\n") { "${it.second}\t${it.first}" }).apply()
    }

    fun clearSearchHistory() {
        recentSearches = emptyList()
        prefs.edit().remove("recentSearches").apply()
    }

    /** Perfil elegido en el asistente (D-154); null si nunca se eligió. */
    var profile by mutableStateOf(prefs.getString("profile", null)?.let { runCatching { ListenerProfile.valueOf(it) }.getOrNull() })
        private set

    /** El asistente de primer inicio ya se terminó o se descartó (D-154). */
    var setupDone by mutableStateOf(prefs.getBoolean("setupDone", false))
        private set

    /** Paso guardado del asistente: se retoma desde aquí (D-154). */
    var setupStep by mutableStateOf(prefs.getInt("setupStep", 0))
        private set

    /** Se saltó: al abrir la app se va a Inicio, que ofrece seguir (D-276). */
    var setupSkipped by mutableStateOf(prefs.getBoolean("setupSkipped", false))
        private set

    /** Se cerró la app a mitad: el asistente empieza por «Welcome back». */
    var setupResume by mutableStateOf(false)
        private set

    /** El asistente está en pantalla (no se guarda: al abrir la app se decide de nuevo). */
    var setupOpen by mutableStateOf(false)
        private set

    /** Se abrió desde Tú › Acerca de para repetirlo: termina en "Guardar cambios". */
    var setupRerun by mutableStateOf(false)
        private set

    fun changeProfile(v: ListenerProfile) {
        profile = v
        prefs.edit().putString("profile", v.name).apply()
    }

    /**
     * Abre el asistente. Si ya se terminó, para repetirlo con lo que hay; si se saltó, donde había quedado. Con [resume] la app
     * se cerró a mitad y primero se pregunta si seguir.
     */
    fun openSetup(resume: Boolean = false) {
        setupRerun = setupDone
        if (setupRerun || setupSkipped && setupStep == 0) changeSetupStep(1)
        changeSetupSkipped(false)
        setupResume = resume
        setupOpen = true
    }

    /** Desde «Welcome back»: seguir en el paso guardado, o empezar otra vez por [step] sin borrar lo elegido. */
    fun resumeSetup(step: Int = setupStep) {
        setupResume = false
        changeSetupStep(step)
    }

    private fun changeSetupSkipped(v: Boolean) {
        setupSkipped = v
        prefs.edit().putBoolean("setupSkipped", v).apply()
    }

    fun changeSetupStep(step: Int) {
        setupStep = step
        prefs.edit().putInt("setupStep", step).apply()
    }

    /** Cerrar sin terminar: Inicio muestra "Termina de configurar" (salvo al repetirlo desde Ajustes). */
    fun pauseSetup() {
        if (setupRerun) return finishSetup()
        setupOpen = false
        setupResume = false
        changeSetupSkipped(true)
    }

    fun finishSetup() {
        setupOpen = false
        setupRerun = false
        setupResume = false
        setupDone = true
        changeSetupSkipped(false)
        prefs.edit().putBoolean("setupDone", true).putInt("setupStep", 0).apply()
        setupStep = 0
    }

    fun changeThemeMode(v: ThemeMode) {
        themeMode = v
        Nb.mode = v
        prefs.edit().putInt("themeMode", v.ordinal).apply()
    }

    fun changeCoverColor(v: Boolean) {
        coverColor = v
        if (!v) Nb.tint = null
        prefs.edit().putBoolean("coverColor", v).apply()
    }

    fun changeOpenLastLibrary(v: Boolean) {
        openLastLibrary = v
        prefs.edit().putBoolean("openLastLibrary", v).apply()
    }

    fun selectLibrary(sourceId: Long) {
        librarySource = sourceId
        prefs.edit().putLong("librarySource", sourceId).apply()
    }

    fun setPalette(p: Palette) {
        paletteId = p.id
        Nb.palette = p
        prefs.edit().putString("palette", p.id).apply()
    }

    /** Imagen de respaldo de los artistas (D-129): último álbum o mosaico de 2 o 4. */
    var artistFallback by mutableStateOf(ArtistFallback.entries.getOrElse(prefs.getInt("artistFallback", 2)) { ArtistFallback.MOSAIC4 })
        private set

    fun changeArtistFallback(v: ArtistFallback) {
        artistFallback = v
        prefs.edit().putInt("artistFallback", v.ordinal).apply()
    }

    fun changeArtistsPerTrack(v: Boolean) {
        artistsPerTrack = v
        prefs.edit().putBoolean("artistsPerTrack", v).apply()
    }
}

/** Perfil de quien escucha (D-154): solo cambia los valores de partida, nunca quita opciones. */
enum class ListenerProfile { AUDIOPHILE, ESSENTIAL }

/** Streaming elegido sin una cuenta de Tidal: no es el id de ninguna fuente. */
internal const val STREAMING = -2L
