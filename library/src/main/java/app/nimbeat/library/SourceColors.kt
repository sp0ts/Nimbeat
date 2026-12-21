package app.nimbeat.library

import app.nimbeat.library.db.LibraryDao
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind

/**
 * Un color por fuente (D-175): paleta de 8, estable y guardada en la fuente.
 *
 * La primera fuente de cada tipo toma su color preferido si sigue libre. Las demás toman el primer color libre en el
 * orden 5, 6, 7, 0, 1, 2, 3, 4. Cuando ya se usaron los 8, el ciclo continúa en ese mismo orden. Borrar una fuente no
 * cambia los colores de las restantes; el color libre queda disponible para una fuente nueva.
 */
object SourceColors {
    const val COUNT = 8
    const val UNASSIGNED = -1

    /** 0 nube (Dropbox), 1 carpeta de red, 2 este teléfono, 3 Tidal, 4 servidor, 5–7 las siguientes. */
    val LIGHT = intArrayOf(0xFF1F5FD1.toInt(), 0xFF1A7A43.toInt(), 0xFFC23B22.toInt(), 0xFF4A4550.toInt(),
        0xFF7B3FC4.toInt(), 0xFF0E7C86.toInt(), 0xFFA2451B.toInt(), 0xFF5B6B1E.toInt())
    val DARK = intArrayOf(0xFF7FA8FF.toInt(), 0xFF6FD39B.toInt(), 0xFFFF8A73.toInt(), 0xFFD6D0DA.toInt(),
        0xFFC29BFF.toInt(), 0xFF6FD6DE.toInt(), 0xFFFFA77A.toInt(), 0xFFC3D46F.toInt())
    val FALLBACK = intArrayOf(5, 6, 7, 0, 1, 2, 3, 4)

    fun preferred(kind: String): Int? = when (kind) {
        SourceKind.DROPBOX -> 0
        in SourceKind.NETWORK -> 1
        SourceKind.LOCAL -> 2
        SourceKind.TIDAL -> 3
        in SourceKind.SERVERS -> 4
        else -> null
    }

    /**
     * Copias de las fuentes sin color (o con un índice fuera de la paleta), en orden de [SourceEntity.id], con su
     * color asignado. No devuelve las fuentes que ya tenían uno válido.
     */
    fun assignMissing(sources: List<SourceEntity>): List<SourceEntity> {
        val ordered = sources.sortedBy { it.id }
        val used = BooleanArray(COUNT)
        for (s in ordered) if (s.colorIndex in 0 until COUNT) used[s.colorIndex] = true
        var cycle = 0
        val out = ArrayList<SourceEntity>()
        for (s in ordered) {
            if (s.colorIndex in 0 until COUNT) continue
            val wanted = preferred(s.kind)?.takeIf { !used[it] }
            val color = wanted ?: FALLBACK.firstOrNull { !used[it] } ?: FALLBACK[cycle++ % FALLBACK.size]
            used[color] = true
            out += s.copy(colorIndex = color)
        }
        return out
    }

    /** Persiste los colores que falten. La llama Library al arrancar y cuando cambia la lista de fuentes. */
    suspend fun ensure(dao: LibraryDao) {
        for (s in assignMissing(dao.sources())) dao.setSourceColor(s.id, s.colorIndex)
    }
}
