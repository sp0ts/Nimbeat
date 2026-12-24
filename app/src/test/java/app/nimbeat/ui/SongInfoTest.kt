package app.nimbeat.ui

import app.nimbeat.library.CopyDetails
import app.nimbeat.library.Library
import app.nimbeat.library.db.InstanceEntity
import app.nimbeat.library.db.SourceKind
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Los textos de las hojas de información y de copias (paso 3): dónde está cada archivo, su calidad y qué fuentes tiene un álbum. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "es", application = android.app.Application::class)
class SongInfoTest {
    @org.junit.Before fun res() { UiText.res = org.robolectric.RuntimeEnvironment.getApplication().resources }

    private fun details(kind: String, root: String, path: String, name: String = "X", account: String = "", format: String = "FLAC", bits: Int = 24,
                        rate: Int = 96_000, kbps: Int = 4608, size: Long = 40_055_603) = CopyDetails(
        InstanceEntity(sourceId = 1, location = "1", uri = "x://1", path = path, folder = "", rev = "1", size = size, trackId = 1, format = format,
            title = "t", artist = "a", album = "b", albumArtist = "a", genre = "", year = 0, disc = 1, number = 1, durationMs = 0, sampleRate = rate,
            bitDepth = bits, channels = 2, bitrateKbps = kbps, isrc = "", mbRecording = "", fromPath = false, scannedAt = 0),
        name, kind, false, null, sourceRoot = root, sourceAccount = account)

    @Test fun whereTheFileIs() {
        assertEquals("smb://nas.local/music/A/01.flac", copyPath(details(SourceKind.SMB, "smb://nas.local/music", "A/01.flac")))
        assertEquals("Personal account · /Music/A/01.flac", copyPath(details(SourceKind.DROPBOX, "/Music", "A/01.flac", account = "Personal account")))
        // Dropbox guarda un identificador, que no le dice nada a nadie: se muestra el nombre de la persona.
        assertEquals("Ana · /Music/A/01.flac", copyPath(details(SourceKind.DROPBOX, "/Music", "A/01.flac", name = "Ana · /Music", account = "dbid:AAAx")))
        assertEquals("Almacenamiento interno › Music/A/01.flac",
            copyPath(details(SourceKind.LOCAL, "content://com.android.externalstorage.documents/tree/primary%3AMusic", "A/01.flac")))
        assertEquals("Tarjeta SD › Música/A/01.flac",
            copyPath(details(SourceKind.LOCAL, "content://com.android.externalstorage.documents/tree/1A2B-3C4D%3AM%C3%BAsica", "A/01.flac")))
        assertEquals("/srv/musica/01.flac", copyPath(details(SourceKind.JELLYFIN, "https://casa:8096", "/srv/musica/01.flac")))
    }

    @Test fun whatTheFileIs() {
        assertEquals("FLAC · 24-bit / 96 kHz · 4.608 kbps · 38.2 MB", copyAudio(details(SourceKind.SMB, "", "")))
        assertEquals("DSF · DSD64 · 5.645 kbps", copyAudio(details(SourceKind.SMB, "", "", format = "DSF", bits = 1, rate = 2_822_400, kbps = 5645, size = 0)))
        assertEquals("MP3 · 44.1 kHz · 320 kbps", copyAudio(details(SourceKind.SMB, "", "", format = "MP3", bits = 0, rate = 44_100, kbps = 320, size = 0)))
    }

    private fun copy(source: Long, plays: Boolean, rate: Int = 96_000, blocked: Boolean = false) =
        Library.TrackCopy(source, "F$source", true, "FLAC", rate, 24, 0, false, plays, SourceKind.SMB, blocked = blocked)

    @Test fun sourcesOfAnAlbum() {
        val looks = listOf(listOf(copy(1, true), copy(2, false)), listOf(copy(1, true), copy(2, false)), listOf(copy(2, true, rate = 48_000), copy(3, false, blocked = true)))
            .map { Library.TrackLook(null, false, it) }
        val sources = albumSources(looks)
        assertEquals(listOf("F1", "F2", "F3"), sources.map { it.copy.source })
        assertEquals(listOf(2, 1, 0), sources.map { it.plays })
        assertEquals(listOf(false, false, true), sources.map { it.blocked })
        assertEquals("FLAC 24/96", sources[1].quality)
        assertEquals("24/96", usualQuality(looks))
    }

    /** La nota de la descarga se guarda en español: en pantalla la calidad sale en el idioma de la interfaz. */
    @Test @org.robolectric.annotation.Config(qualifiers = "en") fun offlineNoteFollowsTheLanguage() {
        UiText.res = org.robolectric.RuntimeEnvironment.getApplication().resources
        org.junit.Assert.assertEquals("Maximum", offlineNoteLabel("Máxima"))
        org.junit.Assert.assertEquals("Opus 160", offlineNoteLabel("Opus 160"))
        org.junit.Assert.assertTrue(offlineNoteLabel("Intermedia · FLAC 16/48").endsWith(" · FLAC 16/48"))
        org.junit.Assert.assertFalse(offlineNoteLabel("Intermedia · FLAC 16/48").startsWith("Intermedia"))
    }
}
