package app.nimbeat.library

/**
 * Qué copia suena cuando una canción está en varias fuentes (D-147). Se decide en este orden: la copia fijada en la
 * playlist (o elegida en la cola) › el modo de la cola › la regla de la playlist › Ajustes (D-53).
 */
enum class CopyMode(val label: String, val detail: String) {
    SETTINGS("Según ajustes", "Lo que diga Ajustes › Copia que suena"),
    DEVICE("Lo que tengo en el teléfono", "Primero la del teléfono o la descargada; si no hay, la nube"),
    QUALITY("Máxima calidad", "La mejor copia que haya, aunque sea de la nube o de Tidal en Hi-Res"),
    SAVE_DATA("Ahorrar datos", "Primero la del teléfono; si no, la que gaste menos datos (Tidal en AAC)"),
    DEVICE_ONLY("Solo en el teléfono", "Solo las del teléfono o descargadas; el resto se salta"),
    ORDER("Orden propio", "Las fuentes en el orden que elijas"),
    ;

    companion object {
        fun of(name: String?): CopyMode = entries.firstOrNull { it.name == name } ?: SETTINGS
    }
}

/**
 * Una regla: el [mode] y, para [CopyMode.ORDER], las fuentes en orden ([order], ids de fuente; las que no están van
 * después). [pin]: la copia fijada (id de instancia) para una canción concreta.
 */
data class CopyPolicy(val mode: CopyMode = CopyMode.SETTINGS, val order: List<Long> = emptyList(), val pin: Long? = null) {
    /** La regla de la cola sobre la de la playlist: la copia fijada se mantiene; "Según ajustes" deja la de abajo. */
    fun over(below: CopyPolicy?): CopyPolicy =
        if (mode == CopyMode.SETTINGS) (below ?: CopyPolicy()).copy(pin = pin ?: below?.pin) else copy(pin = pin ?: below?.pin)

    companion object {
        /** "3,1,7" → [3, 1, 7]. */
        fun parseOrder(s: String): List<Long> = s.split(',').mapNotNull { it.trim().toLongOrNull() }
        fun formatOrder(order: List<Long>): String = order.joinToString(",")
    }
}
