package app.nimbeat.ui

import android.content.res.Resources
import androidx.annotation.StringRes

/**
 * Textos de la interfaz fuera de una función @Composable (el detalle de una salida, una explicación, el texto que arma
 * una función común): usan los recursos de la pantalla, que [NimbeatTheme] deja aquí. Al cambiar de idioma Android
 * vuelve a crear la actividad, así que se vuelven a leer en el idioma nuevo.
 */
internal object UiText {
    @Volatile var res: Resources? = null

    /** Los recursos de la app, para cuando no hay pantalla (el reproductor que retoma un botón Bluetooth o Android Auto). */
    @Volatile var app: Resources? = null

    fun init(context: android.content.Context) { app = context.applicationContext.resources }

    /** La app en curso: en el teléfono es la de [app]; en las pruebas, la de cada prueba (con su idioma). */
    private val currentApplication by lazy { runCatching { Class.forName("android.app.ActivityThread").getMethod("currentApplication") }.getOrNull() }

    private fun application(): android.app.Application? = runCatching { currentApplication?.invoke(null) as? android.app.Application }.getOrNull()

    val current: Resources get() = res ?: application()?.resources ?: app ?: Resources.getSystem()

    /**
     * El idioma de la interfaz, para los números con decimales (44,1 kHz en español; 44.1 kHz en inglés). Sin el país: en México o
     * Estados Unidos el español usa punto, y la app escribe con coma en todas partes (D-346).
     */
    val locale: java.util.Locale get() = java.util.Locale.forLanguageTag(dates.language)

    /** El idioma con el país del teléfono, para las fechas: «9 Dec 2026» en el Reino Unido, «Dec 9, 2026» en Estados Unidos. */
    val dates: java.util.Locale get() = current.configuration.locales[0] ?: java.util.Locale.getDefault()

    /** El orden de una fecha con lo que pide [skeleton] («dMMMy»), como se escribe en ese país. */
    fun datePattern(skeleton: String): String = android.text.format.DateFormat.getBestDateTimePattern(dates, skeleton)
}

/** El texto [id] en el idioma de la interfaz (con [args] si tiene formato). */
internal fun str(@StringRes id: Int, vararg args: Any): String {
    val res = UiText.current
    // Sin argumentos no se formatea: así un "%" suelto (100 %) queda tal cual.
    return if (args.isEmpty()) res.getString(id) else res.getString(id, *args)
}

/** El plural [id] para [n] en el idioma de la interfaz; sin [args], con [n] como único argumento. */
internal fun qty(@androidx.annotation.PluralsRes id: Int, n: Int, vararg args: Any): String =
    UiText.current.getQuantityString(id, n, *(if (args.isEmpty()) arrayOf<Any>(n) else args))
