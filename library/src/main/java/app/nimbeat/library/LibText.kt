package app.nimbeat.library

/**
 * Idioma de los mensajes que arma la biblioteca (errores de conexión, avance de una sincronización). La biblioteca no
 * tiene pantalla: la app dice cuál es el idioma de la interfaz con [english]. Sin la app (las pruebas de la biblioteca)
 * quedan en español, como siempre. Los marcadores que la app compara (RECONNECT, "Portadas") no pasan por aquí.
 */
object LibText {
    @Volatile var english: () -> Boolean = { false }
}

/** [es] o [en] según el idioma de la interfaz. */
internal fun tr(es: String, en: String): String = if (runCatching { LibText.english() }.getOrDefault(false)) en else es
