package app.nimbeat.library.lyrics

import java.util.Locale

/** Una línea de una letra: su inicio (o -1 si la letra no tiene tiempos) y el texto. */
data class LyricLine(val timeMs: Long, val text: String)

/** Una letra lista para mostrar: líneas en orden y si tiene tiempos para seguir la canción. */
data class LyricText(val lines: List<LyricLine>, val synced: Boolean) {
    val isEmpty: Boolean get() = lines.none { it.text.isNotBlank() }

    /** La línea que suena en [positionMs] (con el desfase ya aplicado), o -1 antes de la primera. */
    fun lineAt(positionMs: Long): Int {
        if (!synced) return -1
        var lo = 0
        var hi = lines.lastIndex
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= positionMs) { found = mid; lo = mid + 1 } else hi = mid - 1
        }
        return found
    }
}

/**
 * Formato LRC (D-133): `[mm:ss.xx]texto`, varias marcas por línea, `[offset:±ms]` y etiquetas como `[ar:…]`, que se
 * ignoran. Las marcas por palabra del LRC "mejorado" (`<mm:ss.xx>`) se quitan: se sincroniza por línea.
 */
object Lrc {
    private val TIME = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val TAG = Regex("""^\[([a-zA-Z#]+):(.*)]\s*$""")
    private val WORD = Regex("""<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>""")

    fun parse(raw: String): LyricText {
        val text = raw.replace("\r\n", "\n").replace('\r', '\n').trim('﻿', '\n', ' ')
        if (text.isEmpty()) return LyricText(emptyList(), false)
        var offset = 0L
        val timed = ArrayList<LyricLine>()
        val plain = ArrayList<LyricLine>()
        for (line in text.split('\n')) {
            val stamps = ArrayList<Long>()
            var rest = line.trim()
            while (true) {
                val m = TIME.matchAt(rest, 0) ?: break
                stamps += toMs(m)
                rest = rest.substring(m.range.last + 1)
            }
            if (stamps.isEmpty()) {
                val tag = TAG.matchEntire(rest)
                if (tag != null) {
                    if (tag.groupValues[1].equals("offset", true)) offset = tag.groupValues[2].trim().toLongOrNull() ?: 0L
                    continue
                }
                plain += LyricLine(-1, WORD.replace(rest, "").trim())
            } else {
                val words = WORD.replace(rest, "").trim()
                stamps.forEach { timed += LyricLine(it, words) }
            }
        }
        if (timed.isEmpty()) return LyricText(trimBlank(plain), false)
        // [offset:+500] adelanta la letra medio segundo
        return LyricText(timed.map { it.copy(timeMs = (it.timeMs - offset).coerceAtLeast(0)) }.sortedBy { it.timeMs }, true)
    }

    /** Una letra con tiempos como texto LRC. */
    fun format(lines: List<LyricLine>): String = lines.joinToString("\n") { l ->
        if (l.timeMs < 0) l.text else "[${stamp(l.timeMs)}]${l.text}"
    }

    fun stamp(ms: Long): String = String.format(Locale.ROOT, "%02d:%02d.%02d", ms / 60000, ms / 1000 % 60, ms % 1000 / 10)

    private fun toMs(m: MatchResult): Long {
        val min = m.groupValues[1].toLong()
        val sec = m.groupValues[2].toLong()
        val frac = m.groupValues[3]
        val ms = when (frac.length) { 0 -> 0L; 1 -> frac.toLong() * 100; 2 -> frac.toLong() * 10; else -> frac.take(3).toLong() }
        return min * 60_000 + sec * 1000 + ms
    }

    /** Sin líneas vacías al principio ni al final; las del medio separan estrofas. */
    private fun trimBlank(lines: List<LyricLine>): List<LyricLine> {
        val first = lines.indexOfFirst { it.text.isNotBlank() }
        if (first < 0) return emptyList()
        val last = lines.indexOfLast { it.text.isNotBlank() }
        return lines.subList(first, last + 1)
    }
}
