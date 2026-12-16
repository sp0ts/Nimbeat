package app.nimbeat.library

import app.nimbeat.library.db.InstanceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.net.Network
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Qué copia suena con "Solo con Wi-Fi" (D-146) y con "Ahorrar datos" (D-147). */
class DataSaverTest {
    private fun copy(id: Long, kind: String, format: String = "FLAC", rate: Int = 44100, bits: Int = 16, kbps: Int = 900) =
        InstanceEntity(id = id, sourceId = id, location = "$id", uri = "", path = "$id.flac", folder = "", rev = "", size = 0, format = format,
            title = "", artist = "", album = "", albumArtist = "", genre = "", year = 0, disc = 0, number = 0, durationMs = 0,
            sampleRate = rate, bitDepth = bits, channels = 2, bitrateKbps = kbps, isrc = "", mbRecording = "", fromPath = false, scannedAt = 0)

    private val local = copy(1, SourceKind.LOCAL)
    private val dropboxHiRes = copy(2, SourceKind.DROPBOX, rate = 96000, bits = 24)
    private val tidal = copy(3, SourceKind.TIDAL)
    private val server = copy(4, SourceKind.SUBSONIC, rate = 96000, bits = 24)
    private val nas = copy(5, SourceKind.SMB, rate = 192000, bits = 24)
    private val kinds = mapOf(1L to SourceKind.LOCAL, 2L to SourceKind.DROPBOX, 3L to SourceKind.TIDAL, 4L to SourceKind.SUBSONIC, 5L to SourceKind.SMB)

    private fun best(
        copies: List<InstanceEntity>, preferQuality: Boolean = false, cost: Map<Long, Int>? = null, paused: Set<Long> = emptySet(),
        offline: Set<Long> = emptySet(), tidalFirst: Boolean = false,
    ) = copies.maxWithOrNull(Library.copyComparator(
        kind = { kinds[it.sourceId] }, onDevice = { kinds[it.sourceId] == SourceKind.LOCAL || it.id in offline },
        available = { it.id !in paused }, dataCost = cost?.let { c -> { i: InstanceEntity -> c.getValue(i.id) } },
        tidalFirst = tidalFirst, preferQuality = preferQuality,
    ))!!.id

    @Test fun withoutSavingTheUsualRuleHolds() {
        assertEquals(1L, best(listOf(local, dropboxHiRes, tidal)))
        assertEquals(2L, best(listOf(local, dropboxHiRes, tidal), preferQuality = true))
        assertEquals(3L, best(listOf(local, dropboxHiRes, tidal), tidalFirst = true))
    }

    @Test fun savingPrefersWhatCostsLessEvenOverQuality() {
        // Mejor calidad pedida, pero con datos: la del teléfono no gasta.
        assertEquals(1L, best(listOf(local, dropboxHiRes, tidal), preferQuality = true, cost = mapOf(1L to 0, 2L to 3, 3L to 2)))
        // Sin copia en el teléfono: Tidal en su calidad para datos antes que el 24/96 de Dropbox.
        assertEquals(3L, best(listOf(dropboxHiRes, tidal), preferQuality = true, cost = mapOf(2L to 3, 3L to 2)))
        // El servidor que convierte gasta menos que Tidal.
        assertEquals(4L, best(listOf(dropboxHiRes, tidal, server), cost = mapOf(2L to 3, 3L to 2, 4L to 1)))
        // Lo que ya está entero en la caché no gasta.
        assertEquals(2L, best(listOf(dropboxHiRes, tidal, server), cost = mapOf(2L to 0, 3L to 2, 4L to 1)))
    }

    @Test fun wifiOnlyFolderGoesLastWithMobileData() {
        assertEquals(5L, best(listOf(nas, dropboxHiRes), preferQuality = true))
        assertEquals(2L, best(listOf(nas, dropboxHiRes), preferQuality = true, paused = setOf(5L)))
        // Si es la única copia, igual se elige (y avisará al no poder abrirla).
        assertEquals(5L, best(listOf(nas), paused = setOf(5L)))
    }

    @Test fun homeAddressesAreWifiOnlyByDefault() {
        listOf("192.168.1.20", "10.0.0.5", "172.20.1.1", "nas", "nas.local", "diskstation.lan", "fd12::1").forEach { assertTrue(it, Network.looksLocal(it)) }
        listOf("musica.example.com", "8.8.8.8", "172.32.0.1", "100.101.102.103", "").forEach { assertFalse(it, Network.looksLocal(it)) }
    }
}
