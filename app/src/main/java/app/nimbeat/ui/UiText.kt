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
}

/** El texto [id] en el idioma de la interfaz (con [args] si tiene formato). */
internal fun str(@StringRes id: Int, vararg args: Any): String {
    val res = UiText.res ?: Resources.getSystem()
    // Sin argumentos no se formatea: así un "%" suelto (100 %) queda tal cual.
    return if (args.isEmpty()) res.getString(id) else res.getString(id, *args)
}

/** El plural [id] para [n] en el idioma de la interfaz; sin [args], con [n] como único argumento. */
internal fun qty(@androidx.annotation.PluralsRes id: Int, n: Int, vararg args: Any): String =
    (UiText.res ?: Resources.getSystem()).getQuantityString(id, n, *(if (args.isEmpty()) arrayOf<Any>(n) else args))
