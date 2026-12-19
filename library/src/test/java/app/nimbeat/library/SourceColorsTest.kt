package app.nimbeat.library

import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** D-175: color preferido por tipo, primer libre para las repetidas, ciclo después de ocho y estabilidad al borrar. */
class SourceColorsTest {
    private fun source(id: Long, kind: String, color: Int = SourceColors.UNASSIGNED) =
        SourceEntity(id = id, kind = kind, name = kind, root = "/", colorIndex = color)

    private fun colors(vararg kinds: String): Map<Long, Int> {
        val sources = kinds.mapIndexed { i, kind -> source(i + 1L, kind) }
        return SourceColors.assignMissing(sources).associate { it.id to it.colorIndex }
    }

    @Test fun firstSourceOfEachTypeGetsItsPreferredColor() {
        val kinds = listOf(SourceKind.DROPBOX, SourceKind.SMB, SourceKind.LOCAL, SourceKind.TIDAL, SourceKind.JELLYFIN)
        val assigned = colors(*kinds.toTypedArray())
        assertEquals(
            listOf(0, 1, 2, 3, 4),
            kinds.indices.map { assigned.getValue(it + 1L) },
        )
    }

    @Test fun repeatedTypesTakeTheFirstFreeColorInSpareOrder() {
        val assigned = colors(SourceKind.DROPBOX, SourceKind.DROPBOX, SourceKind.LOCAL, SourceKind.SMB, SourceKind.SMB)
        assertEquals(mapOf(1L to 0, 2L to 5, 3L to 2, 4L to 1, 5L to 6), assigned)
    }

    @Test fun afterEightSourcesTheSpareOrderRepeats() {
        val assigned = colors(
            SourceKind.DROPBOX, SourceKind.SMB, SourceKind.LOCAL, SourceKind.TIDAL, SourceKind.JELLYFIN,
            SourceKind.DROPBOX, SourceKind.SMB, SourceKind.LOCAL, SourceKind.TIDAL,
        )
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6, 7, 5), (1L..9L).map { assigned.getValue(it) })
    }

    @Test fun deletingOneSourceKeepsTheOthersAndFreesOnlyItsColor() {
        val kinds = listOf(
            SourceKind.DROPBOX, SourceKind.SMB, SourceKind.LOCAL, SourceKind.TIDAL, SourceKind.JELLYFIN,
            SourceKind.DROPBOX, SourceKind.SMB, SourceKind.LOCAL,
        )
        val original = kinds.mapIndexed { i, kind -> source(i + 1L, kind) }
        val old = SourceColors.assignMissing(original).associate { it.id to it.colorIndex }
        val remaining = original.map { it.copy(colorIndex = old.getValue(it.id)) }.filter { it.id != 3L }
        assertTrue(SourceColors.assignMissing(remaining).isEmpty())
        val withNew = remaining + source(9, SourceKind.DROPBOX)
        // Dropbox ya usa el 0; el único color libre es el 2 que dejó la fuente borrada.
        assertEquals(listOf(9L to 2), SourceColors.assignMissing(withNew).map { it.id to it.colorIndex })
        assertEquals(old.filterKeys { it != 3L }, remaining.associate { it.id to it.colorIndex })
    }
}
