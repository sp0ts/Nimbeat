package app.nimbeat.ui

import app.nimbeat.library.db.AlbumRow
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.SourceRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

/** La lógica de Inicio (paso 1 del rediseño): la nube de fuentes, los grupos de «See all» y el nombre corto de la salida. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en", application = android.app.Application::class)
class HomeTest {
    // Los textos salen de los recursos en inglés de esta prueba, no de los que dejó otra.
    @Before fun useResources() { UiText.res = RuntimeEnvironment.getApplication().resources }
    @After fun dropResources() { UiText.res = null }

    private fun source(id: Long, songs: Int) = SourceRow(id, SourceKind.LOCAL, "S$id", "", 0, null, songs, "", "")
    private fun album(id: Long) = AlbumRow(id, "A$id", "", 0, null, 1)
    private fun at(year: Int, month: Int, day: Int) = LocalDateTime.of(year, month, day, 12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val now = at(2026, 12, 22)

    @Test fun cloudMatchesThePrototype() {
        val circles = cloudCircles(listOf(1712, 1292, 1204, 410, 312).mapIndexed { i, n -> source(i + 1L, n) })
        // El prototipo trae los radios redondeados a mano.
        listOf(46f, 40f, 39f, 22f, 20f).zip(circles).forEach { (r, c) -> assertEquals(r, c.r, 0.6f) }
        assertEquals(listOf(130f to 66f, 170f to 104f, 186f to 58f, 92f to 102f, 222f to 108f), circles.map { it.x to it.y })
    }

    /** En el S24, con 4.264 canciones en una fuente y 150 en otra, el círculo grande se salía de la tarjeta. */
    @Test fun cloudAlwaysFits() {
        for (songs in listOf(listOf(4264, 150), listOf(200_000), listOf(0), listOf(90_000, 90_000, 90_000, 90_000, 90_000, 90_000, 90_000), listOf(5, 0, 0), List(5) { 900 }))
            for (c in cloudCircles(songs.mapIndexed { i, n -> source(i + 1L, n) }))
                assertTrue("$songs: $c", c.x - c.r >= 0 && c.x + c.r <= 300 && c.y - c.r >= 0 && c.y + c.r <= 152)
        assertEquals(emptyList<CloudCircle>(), cloudCircles(emptyList()))
    }

    @Test fun cloudJoinsTheRestFromTheSixthSource() {
        val circles = cloudCircles((1..8).map { source(it.toLong(), 900 - it * 100) })
        assertEquals(5, circles.size)
        assertNull(circles.last().source)
        assertEquals("+4", circles.last().name)
        assertEquals(26f, circles.last().r)
    }

    @Test fun rediscoverHasOnlyAlbumsNotPlayedInSixMonths() {
        val played = mapOf(1L to at(2026, 12, 1), 2L to at(2026, 6, 25), 3L to at(2026, 6, 20))
        assertEquals(listOf(3L, 4L), notPlayedLately((1L..4L).map(::album), played, now).map { it.id })
        assertEquals("Not played since June", playedGroup(at(2026, 6, 20), now))
        assertEquals("Not played since December 2025", playedGroup(at(2025, 12, 28), now))
        assertEquals("Not played for over a year", playedGroup(at(2025, 11, 2), now))
        assertEquals("No plays recorded", playedGroup(null, now))
    }

    @Test fun recentlyAddedIsGroupedByDate() {
        assertEquals("This week", addedGroup(at(2026, 12, 16), now))
        assertEquals("Earlier this month", addedGroup(at(2026, 12, 15), now))
        assertEquals("November", addedGroup(at(2026, 11, 30), now))
        assertEquals("December 2025", addedGroup(at(2025, 12, 20), now))
    }

    @Test fun outputChipUsesTheModel() {
        assertEquals("Q11", shortOutputName("FiiO Q11"))
        assertEquals("WH-1000XM5", shortOutputName("WH-1000XM5"))
        assertEquals("Phone speaker", shortOutputName("Phone speaker"))
        assertEquals("Living room 2", shortOutputName("Living room 2"))
    }
}
