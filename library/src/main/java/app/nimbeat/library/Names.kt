package app.nimbeat.library

import java.text.Normalizer

/** Normalización de nombres para agrupar y emparejar (D-52, D-56). */
object Names {
    const val UNKNOWN_ARTIST = "Artista desconocido"
    const val UNKNOWN_ALBUM = "Álbum desconocido"
    const val VARIOUS = "Varios artistas"

    private val MARKS = Regex("\\p{Mn}+")
    private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val FEAT = Regex("""\s*[(\[]?\s*\b(?:feat\.?|ft\.|featuring)\s+(.+?)\s*[)\]]?\s*$""", RegexOption.IGNORE_CASE)
    private val SEPARATORS = Regex("""\s*;\s*|\s+/\s+|\u0000""")

    /** Clave sin mayúsculas, tildes ni signos: "Café  Tacvba!" y "cafe tacvba" dan la misma. */
    fun key(s: String): String =
        NOT_WORD.replace(MARKS.replace(Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD), ""), " ").trim()

    /**
     * Artistas de un texto de etiqueta (D-56): separados por ";" o " / " (con espacios: "AC/DC" es uno solo),
     * más los invitados de "feat." en el artista. Sin repetidos y en orden.
     */
    fun splitArtists(text: String): List<String> {
        val out = LinkedHashMap<String, String>()
        for (part in SEPARATORS.split(text)) {
            val (main, guests) = featuring(part)
            (listOf(main) + guests).forEach { name ->
                val n = name.trim()
                if (n.isNotEmpty() && key(n).isNotEmpty()) out.putIfAbsent(key(n), n)
            }
        }
        return out.values.toList()
    }

    /** Invitados de "Canción (feat. X & Y)": la canción sin el feat y los invitados. */
    fun featuring(title: String): Pair<String, List<String>> {
        val m = FEAT.find(title) ?: return title to emptyList()
        val guests = m.groupValues[1].split(Regex("""\s*(?:,|&)\s*""")).map { it.trim() }.filter { it.isNotEmpty() }
        return title.substring(0, m.range.first).trim() to guests
    }
}
