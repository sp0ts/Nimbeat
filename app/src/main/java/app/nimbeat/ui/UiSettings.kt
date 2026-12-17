package app.nimbeat.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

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

    /** Selector de bibliotecas: false = fila de botones (por defecto), true = menú desplegable (D-105). */
    var selectorMenu by mutableStateOf(prefs.getBoolean("selectorMenu", false))
        private set

    /** La biblioteca elegida (id de la fuente; 0 = unificada). Al abrir parte de la última solo si [openLastLibrary]. */
    var librarySource by mutableStateOf(if (prefs.getBoolean("openLastLibrary", false)) prefs.getLong("librarySource", 0) else 0L)
        private set

    /** Tema (D-151): Sistema por defecto. */
    var themeMode by mutableStateOf(ThemeMode.entries.getOrElse(prefs.getInt("themeMode", 0)) { ThemeMode.SYSTEM })
        private set

    init { Nb.palette = Palettes.byId(paletteId); Nb.mode = themeMode }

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

    fun changeSelectorMenu(v: Boolean) {
        selectorMenu = v
        prefs.edit().putBoolean("selectorMenu", v).apply()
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
