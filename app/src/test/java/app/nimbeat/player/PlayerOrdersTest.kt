package app.nimbeat.player

import app.nimbeat.player.Player.VolumeMode
import app.nimbeat.player.PlayerStartTest.Bench
import app.nimbeat.remote.Formats
import app.nimbeat.remote.RemoteDevice
import app.nimbeat.remote.RemoteException
import app.nimbeat.remote.RemoteItem
import app.nimbeat.remote.RemoteState
import app.nimbeat.remote.RemoteStatus
import app.nimbeat.remote.Renderer
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.CountDownLatch

/** D-344: ninguna orden se pierde ni deja la pantalla esperando. */
class PlayerOrdersTest : PlayerRig() {
    private fun dac(mode: VolumeMode = VolumeMode.AUTO) {
        plugDac()
        profile(mode, bar(-30.0))
        playing()
    }

    // ------------------------------------------------------------ nada bloquea la pantalla

    /** El motor tarda en detenerse (lee sin red): la música calla ya, y quien llama no espera. */
    @Test fun stoppingASlowEngineDoesNotBlock() {
        dac()
        val slow = CountDownLatch(1).also { Bench.stopping = it }
        val from = System.nanoTime()
        player.stop()
        assertFalse("calla en el acto", Bench.sounding)
        settle()
        assertTrue("la pantalla sigue viva", System.nanoTime() - from < 3_000_000_000L)
        assertFalse(player.playing)
        // Y lo que se pida después espera su turno: el motor se detiene antes de abrir otra.
        player.playIndex(1)
        settle()
        assertFalse(Bench.sounding)
        slow.countDown()
        until("la elegida") { Bench.sounding && player.index == 1 }
        val calls = Bench.calls.toList()
        assertTrue(calls.lastIndexOf("stop") < calls.lastIndexOf("openFile"))
    }

    /** Cambiar el modo de volumen no le pregunta nada al motor desde la pantalla. */
    @Test fun changingTheVolumeModeDoesNotWaitForTheEngine() {
        dac(VolumeMode.SOFTWARE)
        val slow = CountDownLatch(1).also { Bench.wait = it }   // el DAC no contesta
        val from = System.nanoTime()
        player.selectVolumeMode(VolumeMode.DAC)
        player.selectVolumeMode(VolumeMode.SOFTWARE)
        assertTrue(System.nanoTime() - from < 2_000_000_000L)
        assertTrue(Bench.sounding)
        slow.countDown()
        drained()
        assertNeverLouder(-30.0)
    }

    // ------------------------------------------------------------ equipos de la red

    private inner class Room : Renderer {
        val did = java.util.Collections.synchronizedList(mutableListOf<String>())
        var loading: CompletableDeferred<Unit>? = null
        var state = RemoteState.STOPPED
        override val device = RemoteDevice("dlna:sala", "Sala", RemoteDevice.Kind.DLNA)
        override val caps = Formats.Caps(setOf("audio/flac"), 192_000)
        override var supportsNext = false
        var giving: CompletableDeferred<Unit>? = null
        override val hasVolume = true
        var refuses = false
        override suspend fun load(item: RemoteItem, at: Double) { did += "load $at"; val no = refuses; loading?.await(); if (no) throw RemoteException("no la acepta"); state = RemoteState.PLAYING }
        override suspend fun setNext(item: RemoteItem?) { giving?.await() }
        override suspend fun play() { did += "play"; state = RemoteState.PLAYING }
        override suspend fun pause() { did += "pause"; state = RemoteState.PAUSED }
        override suspend fun seek(seconds: Double) {}
        override suspend fun stop() { did += "stop"; state = RemoteState.STOPPED }
        override suspend fun setVolume(v: Float) {}
        override suspend fun status() = RemoteStatus(state, 41.0, 200.0, null)
        override fun release() {}
    }
    private val room = Room()

    /** Una red Wi-Fi con dirección: la que usaría el equipo para pedir la canción. */
    private fun homeNetwork() {
        val cm = shadowOf(context.getSystemService(android.net.ConnectivityManager::class.java))
        val net = org.robolectric.shadows.ShadowNetwork.newInstance(55)
        val caps = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance().also { shadowOf(it).addTransportType(android.net.NetworkCapabilities.TRANSPORT_WIFI) }
        val ip = Class.forName("android.net.LinkAddress").getDeclaredConstructor(java.net.InetAddress::class.java, Int::class.java)
            .apply { isAccessible = true }.newInstance(java.net.InetAddress.getByAddress(byteArrayOf(10, 0, 0, 9)), 24)
        val link = android.net.LinkProperties()
        android.net.LinkProperties::class.java.getMethod("addLinkAddress", Class.forName("android.net.LinkAddress")).invoke(link, ip)
        @Suppress("DEPRECATION")
        cm.addNetwork(net, org.robolectric.shadows.ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED, android.net.ConnectivityManager.TYPE_WIFI, 0, true, true))
        cm.setNetworkCapabilities(net, caps)
        cm.setLinkProperties(net, link)
    }

    /** Suena en el DAC en 40 s y se elige el equipo, que tarda en conectar. */
    private fun connecting(): CompletableDeferred<Unit> {
        Bench.reset(); focusAnswer(true)
        room.did.clear(); room.loading = null; room.state = RemoteState.STOPPED
        dac()
        Bench.position = 40.0
        until("en 40 s") { player.positionSeconds() == 40.0 }
        val link = CompletableDeferred<Unit>()
        homeNetwork()
        player.remotes.keepDevicesForTest = true
        player.remotes.connectForTest = { link.await(); room }
        player.selectTarget(room.device)
        until("conectando") { player.connecting != null }
        settle()
        return link
    }

    @Test fun connectingIsNotAStop() {
        val link = connecting()
        assertTrue("la sesión no ve un detenido", player.busy && player.isActive() && player.suspended)
        assertEquals(40.0, player.positionSeconds(), 1e-6)
        link.complete(Unit)
        until("en el equipo") { player.target != null && player.playing && !player.busy }
        assertEquals(listOf("load 40.0"), room.did.toList())
        assertFalse(player.paused)
    }

    @Test fun pauseWhileConnectingCounts() {
        val link = connecting()
        player.pause()
        assertTrue("se ve en pausa", player.paused)
        link.complete(Unit)
        until("conectado") { player.target != null && !player.busy }
        live(1500)
        assertEquals("no suena ni un instante", emptyList<String>(), room.did.toList())
        assertTrue(player.suspended && !player.isActive())
        assertEquals(40.0, player.positionSeconds(), 1e-6)
        player.play()
        until("en el equipo") { player.playing && !player.busy }
        assertEquals(listOf("load 40.0"), room.did.toList())
        assertFalse(player.paused)
    }

    @Test fun pauseAndPlayWhileConnectingPlays() {
        val link = connecting()
        player.pause()
        player.play()
        link.complete(Unit)
        until("en el equipo") { player.playing && !player.busy }
        assertEquals(listOf("load 40.0"), room.did.toList())
        assertFalse(player.paused)
    }

    @Test fun stopWhileConnectingCounts() {
        val link = connecting()
        player.stop()
        link.complete(Unit)
        until("conectado") { player.target != null && !player.busy }
        live(1500)
        drained()
        assertFalse("load 40.0" in room.did)
        assertFalse(player.playing || player.suspended || player.isActive())
    }

    /** También mientras el equipo carga la canción. */
    @Test fun pauseWhileTheDeviceLoadsCounts() {
        val link = connecting()
        val load = CompletableDeferred<Unit>().also { room.loading = it }
        link.complete(Unit)
        until("cargando") { "load 40.0" in room.did }
        player.pause()
        load.complete(Unit)
        until("cargada") { player.playing && !player.busy }
        assertTrue(player.paused)
        assertEquals(listOf("load 40.0", "pause"), room.did.toList())
        // Esa pausa ya se cumplió: la canción siguiente no la hereda.
        player.play()
        until("suena") { !player.paused }
        live(4000)
        room.loading = null
        room.state = RemoteState.ENDED
        until("la segunda") { player.index == 1 && player.playing && !player.busy }
        assertFalse(player.paused)
    }

    /** El equipo suena y la canción elegida todavía se prepara. */
    private fun preparing(from: Boolean): CountDownLatch {
        val link = connecting()
        val slow = CountDownLatch(1)
        if (from) {   // la primera que se le manda, todavía sin sonar nada ahí
            player.openRemote = { slow.await(30, java.util.concurrent.TimeUnit.SECONDS); android.os.ParcelFileDescriptor.open(java.io.File(tracks[0].uri.path!!), android.os.ParcelFileDescriptor.MODE_READ_ONLY) }
            replaceWithCloud(0)
            link.complete(Unit)
            until("conectado") { player.target != null && player.busy }
        } else {
            link.complete(Unit)
            until("en el equipo") { player.target != null && player.playing && !player.busy }
            player.openRemote = { slow.await(30, java.util.concurrent.TimeUnit.SECONDS); android.os.ParcelFileDescriptor.open(java.io.File(tracks[0].uri.path!!), android.os.ParcelFileDescriptor.MODE_READ_ONLY) }
            replaceWithCloud(2)
            player.playIndex(2)
        }
        settle()
        assertTrue("preparándola", player.busy && player.isActive())
        return slow
    }
    private fun replaceWithCloud(i: Int) { player.queue[i] = Player.Track(android.net.Uri.parse("nube://1/$i"), "Nube $i.flac", "") }

    @Test fun pauseWhileTheSongIsPreparedForTheDeviceCounts() = listOf(true, false).forEach { first ->
        val slow = preparing(first)
        val song = if (first) 0 else 2
        val at = if (first) 40.0 else 0.0
        player.pause()
        settle()
        assertTrue("se ve en pausa", player.paused && !player.isActive())
        if (!first) assertEquals("la que sonaba calla", "pause", room.did.last())
        val before = room.did.toList()
        slow.countDown()
        until("lista") { !player.busy }
        live(1500)
        drained()
        assertEquals("no se le manda", before, room.did.toList())
        assertTrue(player.suspended && !player.isActive() && player.index == song)
        assertEquals(at, player.positionSeconds(), 1e-6)
        player.play()
        until("en el equipo") { player.playing && !player.busy }
        assertEquals("load $at", room.did.last())
        assertFalse(player.paused)
        closePlayer()
    }

    /** La elegida no se pudo preparar o el equipo no la aceptó: la app queda en pausa en ella, y el equipo no sigue con la anterior. */
    @Test fun aSongTheDeviceCannotGetSilencesIt() = listOf("no se prepara", "no la acepta", "en pausa").forEach { how ->
        connecting().complete(Unit)
        until("en el equipo") { player.target != null && player.playing && !player.busy }
        if (how == "no la acepta") room.refuses = true
        else { player.openRemote = { throw java.io.IOException("sin red") }; replaceWithCloud(2) }
        player.playIndex(2)
        if (how == "en pausa") player.pause()
        until("$how: en pausa ahí") { player.suspended && !player.busy }
        drained()
        assertTrue(how, player.index == 2 && !player.isActive() && (how == "en pausa" || player.message != null))
        assertTrue("$how: ${room.state} ${room.did}", room.state != RemoteState.PLAYING)
        val notice = player.message
        live(3000)
        assertEquals("$how: el aviso queda", notice, player.message)
        // Reproducir vuelve a intentarlo, y no se detiene lo que ya suena.
        room.refuses = false
        player.queue[2] = tracks[2]
        player.play()
        until("$how: la elegida") { player.index == 2 && player.playing && !player.busy }
        drained()
        assertEquals("$how: ${room.did}", RemoteState.PLAYING, room.state)
        closePlayer()
    }

    @Test fun pauseAndPlayWhileTheSongIsPreparedPlaysTheChosen() {
        val slow = preparing(false)
        player.pause()
        settle()
        player.play()
        settle()
        assertTrue(player.isActive())
        assertFalse("la anterior no vuelve", "play" in room.did)
        slow.countDown()
        until("la elegida") { player.index == 2 && player.playing && !player.busy }
        assertEquals("load 0.0", room.did.last())
        assertFalse(player.paused)
    }

    /** Se tocan dos canciones seguidas y después Pausa, con el equipo lento: la primera que llega no se lleva la pausa de la segunda. */
    @Test fun pauseCountsForEverySongInLine() = listOf("cargando la primera", "preparando la primera", "la primera falla", "el equipo rechaza la primera", "conectando").forEach { how ->
        for (again in listOf(false, true)) {
            val link = connecting()
            val slow = CountDownLatch(1)
            val load = CompletableDeferred<Unit>()
            room.refuses = false
            fun toDevice() { link.complete(Unit); until("en el equipo") { player.target != null && player.playing && !player.busy }; drained() }
            if (how == "conectando") { player.playIndex(1); settle() }
            else {
                toDevice()
                if (how == "cargando la primera") room.loading = load
                else if (how == "el equipo rechaza la primera") { room.loading = load; room.refuses = true }
                else {
                    player.openRemote = { slow.await(30, java.util.concurrent.TimeUnit.SECONDS); throw java.io.IOException("sin red") }
                    if (how == "preparando la primera") player.openRemote = { slow.await(30, java.util.concurrent.TimeUnit.SECONDS); android.os.ParcelFileDescriptor.open(java.io.File(tracks[0].uri.path!!), android.os.ParcelFileDescriptor.MODE_READ_ONLY) }
                    replaceWithCloud(1)
                }
                player.playIndex(1); settle()
                player.playIndex(2); settle()
            }
            val last = if (how == "conectando") 1 else 2
            player.pause(); settle()
            assertFalse("$how: se ve en pausa", player.isActive())
            room.state = RemoteState.PAUSED   // lo que sonaba ya calló
            val before = room.did.size
            if (again) { player.play(); settle(); assertTrue("$how: se ve sonando", player.isActive()) }
            room.refuses = false
            link.complete(Unit); load.complete(Unit); slow.countDown()
            until("$how: llega la última") { player.index == last && !player.busy && player.target != null }
            drained(); live(2000); drained()
            assertEquals("$how, Reproducir después=$again: ${room.did.drop(before)}", again, player.isActive())
            assertEquals("$how, Reproducir después=$again: ${room.did.drop(before)}", again, room.state == RemoteState.PLAYING)
            if (!again) {
                player.play()
                until("$how: Reproducir") { player.index == last && player.isActive() && !player.busy && room.state == RemoteState.PLAYING }
            }
            closePlayer()
        }
    }

    /** Se elige otra justo cuando el equipo termina la suya, con el turno ocupado o ya mandándola: suena la elegida, no la que seguía. */
    @Test fun choosingAtTheEndOnADevicePlaysTheChosen() = listOf("ocupado", "mandándola", "antes de saberlo").forEach { how ->
        room.supportsNext = true
        connecting().complete(Unit)
        until("en el equipo") { player.target != null && player.playing && !player.busy }
        live(4000); Thread.sleep(2700); live(1500)   // el estado del equipo cuenta 2,5 s después de una orden (reloj de verdad)
        val turn = CompletableDeferred<Unit>()
        when (how) {
            "ocupado" -> { room.giving = turn; player.cycleRepeat(); settle(); room.state = RemoteState.ENDED; live(3000); player.playIndex(1) }
            "mandándola" -> { room.giving = turn; player.cycleRepeat(); settle(); player.playIndex(1); settle(); room.state = RemoteState.ENDED; live(3000) }
            else -> { turn.complete(Unit); room.state = RemoteState.ENDED; player.playIndex(1) }
        }
        settle()
        room.giving = null
        turn.complete(Unit)
        live(6000)
        drained()
        assertEquals("$how: ${room.did}", 1, player.index)
        assertEquals("$how: ${room.did}", 2, room.did.count { it.startsWith("load") })
        assertTrue(how, player.playing && !player.busy)
        player.cycleRepeat(); player.cycleRepeat()
        closePlayer()
        room.supportsNext = false
    }

    /** Un final de verdad sí avanza, también si la canción se repite. */
    @Test fun aRealEndOnADeviceGoesOn() {
        connecting().complete(Unit)
        until("en el equipo") { player.target != null && player.playing && !player.busy }
        repeat(2) { player.cycleRepeat() }   // repetir la misma
        live(4000); Thread.sleep(2700); live(1500)
        room.state = RemoteState.ENDED
        until("otra vuelta") { room.did.count { it.startsWith("load") } == 2 && !player.busy }
        assertEquals(0, player.index)
        player.cycleRepeat()
        live(4000); Thread.sleep(2700); live(1500)
        room.state = RemoteState.ENDED
        until("la segunda") { player.index == 1 && player.playing && !player.busy }
        assertFalse(player.paused)
    }

    @Test fun aDeviceThatFailsKeepsThePoint() {
        val link = connecting()
        player.remotes.connectForTest = null
        link.completeExceptionally(RemoteException("no responde"))
        until("en pausa en el teléfono") { player.connecting == null && !player.busy }
        assertNull(player.target)
        assertTrue(player.suspended && !player.isActive())
        assertEquals(40.0, player.positionSeconds(), 1e-6)
    }
}
