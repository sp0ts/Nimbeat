package app.nimbeat.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Ajustes de la interfaz y de la biblioteca que valen para todas las fuentes (D-121, D-122). Se guardan en el
 * teléfono al cambiarlos. Los de cada fuente (organizar por, portada) se guardan con la fuente, en la 3b.
 */
class UiSettings(context: Context) {
    private val prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)

    /** Paleta elegida en Apariencia (D-102). */
    var paletteId by mutableStateOf(prefs.getString("palette", Palettes.Nocturno.id)!!)
        private set

    /** Artistas: false = del álbum (por defecto), true = de cada canción (D-122). */
    var artistsPerTrack by mutableStateOf(prefs.getBoolean("artistsPerTrack", false))
        private set

    init { Nb.palette = Palettes.byId(paletteId) }

    fun setPalette(p: Palette) {
        paletteId = p.id
        Nb.palette = p
        prefs.edit().putString("palette", p.id).apply()
    }

    fun changeArtistsPerTrack(v: Boolean) {
        artistsPerTrack = v
        prefs.edit().putBoolean("artistsPerTrack", v).apply()
    }
}
