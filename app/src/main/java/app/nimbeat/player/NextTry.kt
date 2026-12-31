package app.nimbeat.player

/**
 * Cuándo volver a intentar abrir la canción que sigue (D-342): con espera creciente mientras suena la actual, sin insistir con un
 * archivo que no sirve ni apurar a un servidor que pidió esperar. [now]: milisegundos que no retroceden.
 */
internal class NextTry(private val now: () -> Long) {
    /** Por qué falló la última vez; null: no hay nada que reintentar. */
    var trouble: OpenTrouble? = null; private set
    private var tries = 0
    private var last = 0L
    private var at = 0L

    fun clear() { trouble = null; tries = 0 }

    fun failed(t: OpenTrouble) {
        trouble = t
        tries++
        last = now()
        at = last + when (t.kind) {
            OpenTrouble.Kind.NETWORK -> (FIRST_MS shl (tries - 1).coerceAtMost(10)).coerceAtMost(MOST_MS)
            OpenTrouble.Kind.BUSY -> t.waitMs ?: (BUSY_MS * tries).coerceAtMost(MOST_MS)
            // El archivo no sirve: una segunda mirada por si la causa era pasajera, y nada más hasta que le toque.
            OpenTrouble.Kind.SONG -> if (tries < 2) SONG_MS else NEVER
        }
    }

    /** Toca reintentar. [left]: segundos que quedan de la canción actual; cerca del final se adelanta, si nadie pidió esperar. */
    fun due(left: Double): Boolean {
        val t = trouble ?: return false
        return now() >= at || t.kind == OpenTrouble.Kind.NETWORK && left < SOON_S && now() - last >= FIRST_MS * 2
    }

    /** El servidor dijo cuánto esperar y todavía falta: ni siquiera al llegar al final se le pide otra vez. */
    fun mustWait(): Boolean = trouble?.waitMs != null && now() < at

    companion object {
        const val FIRST_MS = 5_000L
        const val MOST_MS = 300_000L
        const val BUSY_MS = 60_000L
        const val SONG_MS = 30_000L
        const val SOON_S = 20.0
        private const val NEVER = Long.MAX_VALUE / 2
        /** Canciones seguidas que se saltan por no poder abrirlas, antes de detenerse. */
        const val MOST_SKIPS = 5
    }
}
