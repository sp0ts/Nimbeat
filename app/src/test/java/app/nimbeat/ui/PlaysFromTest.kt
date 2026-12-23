package app.nimbeat.ui

import app.nimbeat.library.Library
import app.nimbeat.library.db.SourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** L-4: la línea "Suena desde … · N copias" del álbum. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "es", application = android.app.Application::class)
class PlaysFromTest {
    // El texto sale de los recursos (en español, como lo ve la prueba).
    @org.junit.Before fun res() { UiText.res = org.robolectric.RuntimeEnvironment.getApplication().resources }

    private fun copy(source: String, plays: Boolean, format: String = "FLAC", rate: Int = 96000, bits: Int = 24) =
        Library.TrackCopy(1, source, source != "Teléfono", format, rate, bits, 0, false, plays, if (source == "Teléfono") SourceKind.LOCAL else SourceKind.DROPBOX)

    private fun look(vararg c: Library.TrackCopy) = Library.TrackLook(null, false, c.toList())

    @Test fun oneSourceSameQuality() {
        assertEquals("Suena desde NAS · FLAC 24/96", playsFromLine(listOf(look(copy("NAS", true)), look(copy("NAS", true)))))
    }

    @Test fun countsCopiesWhenThereAreMore() {
        assertEquals("Suena desde Teléfono · FLAC 16/44,1 · 2 copias",
            playsFromLine(listOf(look(copy("Teléfono", true, rate = 44100, bits = 16), copy("Dropbox", false)))))
    }

    @Test fun mixedSourcesListEachOne() {
        val l = listOf(look(copy("Teléfono", true)), look(copy("Teléfono", true)), look(copy("Dropbox", true, rate = 44100, bits = 16)))
        assertEquals("Suena desde Teléfono (2) y Dropbox (1)", playsFromLine(l))
    }

    @Test fun mixedQualityIsLeftOut() {
        val l = listOf(look(copy("NAS", true)), look(copy("NAS", true, rate = 44100, bits = 16)))
        assertEquals("Suena desde NAS", playsFromLine(l))
    }

    @Test fun oneDifferentSongKeepsTheUsualQuality() {
        val l = listOf(look(copy("NAS", true)), look(copy("NAS", true)), look(copy("NAS", true, rate = 44100, bits = 16)))
        assertEquals("Suena desde NAS · FLAC 24/96", playsFromLine(l))
    }

    @Test fun nothingCanPlay() {
        assertEquals("Ninguna copia puede sonar ahora", playsFromLine(listOf(look(copy("Dropbox", false)))))
        assertNull(playsFromLine(emptyList()))
    }

    @Test fun someWithoutCopy() {
        assertEquals("Suena desde NAS · FLAC 24/96 · 1 sin copia disponible", playsFromLine(listOf(look(copy("NAS", true)), look(copy("NAS", false)))))
    }
}
