package app.nimbeat.ui

import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.SourceRow
import app.nimbeat.library.dropbox.DropboxSource
import app.nimbeat.library.scan.ScanState
import app.nimbeat.library.server.Servers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Lo que Sources calcula sin pantalla: la nube grande, sus nombres, cómo se llama cada fuente y cuándo pide iniciar sesión. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en", application = android.app.Application::class)
class SourcesTest {
    @Before fun useResources() { UiText.res = RuntimeEnvironment.getApplication().resources }
    @After fun dropResources() { UiText.res = null }

    private fun source(id: Long, songs: Int, name: String = "S$id", kind: String = SourceKind.LOCAL, error: String? = null, label: String? = null) =
        SourceRow(id, kind, name, "", 0, error, songs, "", "", label)

    private val cases = listOf(listOf(1712, 1292, 1204, 410, 312), listOf(4264, 150), listOf(150, 4264), listOf(200_000, 1), listOf(0), listOf(0, 0, 0), List(3) { 500 },
        List(5) { 900 }, List(9) { 900 }, listOf(1000, 990, 980, 5, 4), listOf(1000, 700, 650, 640, 630), listOf(100_000, 3, 2, 1, 1, 1, 1))

    /** Con lugar para el arco de progreso (6 y medio trazo de 3), también si se actualizan todas. */
    @Test fun largeCloudAlwaysFitsWithItsProgressRings() {
        for (songs in cases) for (c in fitCloud(cloudCircles(songs.sortedDescending().mapIndexed { i, n -> source(i + 1L, n) }), 7.5f, center = songs.size <= 2)) {
            val r = c.r + 7.5f - 0.01f
            assertTrue("$songs: $c", c.x - r >= 0 && c.x + r <= 300 && c.y - r >= 0 && c.y + r <= 152)
        }
    }

    /** Con las proporciones del prototipo, la nube grande no mueve nada: los nombres van al centro de cada círculo. */
    @Test fun largeCloudKeepsThePrototype() {
        val names = listOf("Dropbox", "NAS", "Phone", "Tidal", "Jellyfin")
        val circles = cloudCircles(listOf(1712, 1292, 1204, 410, 312).mapIndexed { i, n -> source(i + 1L, n, names[i]) })
        assertEquals(circles, fitCloud(circles, 7.5f))
        val labels = cloudLabels(circles) { it.length * 6f to 14f }
        assertEquals(listOf("Dropbox", "NAS", "Phone"), labels.map { it.name })
        labels.zip(circles).forEach { (l, c) -> assertEquals(c.x, l.x + l.width / 2, 0.01f); assertEquals(c.y, l.y + l.height / 2, 0.01f) }
    }

    @Test fun oneOrTwoSourcesAreCentered() {
        for (songs in listOf(listOf(4264, 150), listOf(30), listOf(500, 500))) {
            val circles = fitCloud(cloudCircles(songs.mapIndexed { i, n -> source(i + 1L, n) }), 7.5f, center = true)
            assertEquals(150f, (circles.minOf { it.x - it.r } + circles.maxOf { it.x + it.r }) / 2, 0.01f)
            assertEquals(76f, (circles.minOf { it.y - it.r } + circles.maxOf { it.y + it.r }) / 2, 0.01f)
        }
    }

    /** Con nombres de cualquier largo y cualquier proporción, ninguno pisa a otro ni se sale de su círculo. */
    @Test fun cloudNamesNeverOverlap() {
        for (songs in cases) for (length in listOf(3, 9, 40)) {
            val circles = fitCloud(cloudCircles(songs.sortedDescending().mapIndexed { i, n -> source(i + 1L, n, "$i".padEnd(length, 'x')) }), 7.5f, center = songs.size <= 2)
            val labels = cloudLabels(circles) { it.length * 6f to 14f }
            for (l in labels) {
                val c = circles.first { it.name == l.name }
                assertTrue("$songs $length: $l", l.x >= c.x - c.r - 0.01f && l.x + l.width <= c.x + c.r + 0.01f && l.y >= c.y - c.r && l.y + l.height <= c.y + c.r)
                for (o in labels) if (o !== l) assertTrue("$songs $length: $l / $o",
                    l.x + l.width <= o.x || o.x + o.width <= l.x || l.y + l.height <= o.y || o.y + o.height <= l.y)
            }
            if (songs.size > 1 && songs.max() > 0) assertTrue(labels.isNotEmpty())
        }
    }

    @Test fun namesAndKinds() {
        assertEquals("Dropbox · Music", sourceTitle(source(1, 1, "Ana Pérez · /Music", SourceKind.DROPBOX)))
        assertEquals("Phone", sourceTitle(source(1, 1, "Teléfono")))
        assertEquals("Mi música", sourceTitle(source(1, 1, "casa", SourceKind.PLEX, label = "Mi música")))
        assertEquals("Server · Plex", sourceKindLine(source(1, 1, "casa", SourceKind.PLEX)))
        assertEquals("Server", sourceKindLine(source(1, 1, "Jellyfin", SourceKind.JELLYFIN)))
        assertEquals("Network folder · SMB", sourceKindLine(source(1, 1, "NAS", SourceKind.SMB)))
        assertEquals("On this phone", sourceKindLine(source(1, 1, "Music")))
        assertEquals("Streaming", sourceKindLine(source(1, 1, "Tidal", SourceKind.TIDAL)))
    }

    /** Los mensajes de las fuentes salen en español o en inglés: en los dos se reconoce que piden iniciar sesión. */
    @Test fun asksToSignInAgainInBothLanguages() {
        fun asks(kind: String, error: String, scan: ScanState? = null) = needsReconnect(source(1, 1, kind = kind, error = error), scan)
        assertTrue(asks(SourceKind.DROPBOX, DropboxSource.RECONNECT))
        assertTrue(asks(SourceKind.JELLYFIN, Servers.RECONNECT))
        assertTrue(asks(SourceKind.TIDAL, "The Tidal session expired. Connect the account again."))
        assertTrue(asks(SourceKind.TIDAL, "La sesión de Tidal caducó. Vuelve a conectar la cuenta."))
        assertTrue(asks(SourceKind.SMB, "Usuario o clave no válidos"))
        assertTrue(asks(SourceKind.SMB, "Invalid user or password"))
        assertTrue(asks(SourceKind.SFTP, "The SFTP server fingerprint changed."))
        assertFalse(asks(SourceKind.SMB, "Couldn't list NAS: timeout"))
        assertFalse(asks(SourceKind.TIDAL, "Offline: Tidal will sync when the connection is back."))
        // Mientras vuelve a intentar no se avisa, aunque el error anterior siga guardado.
        assertFalse(asks(SourceKind.DROPBOX, DropboxSource.RECONNECT, ScanState(ScanState.Phase.LISTING)))
        assertTrue(asks(SourceKind.DROPBOX, DropboxSource.RECONNECT, ScanState(ScanState.Phase.CANCELLED, detail = "Cancelled")))
    }
}
