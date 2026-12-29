package app.nimbeat.player

import app.nimbeat.player.PlayerStartTest.Bench
import org.junit.Assert.assertEquals
import org.junit.Test

/** Cambiar la cola o el modo de repetir sin que haya sonado nada no toca el motor nativo (en el PC no existe). */
class PlayerQueueIdleTest : PlayerRig() {
    @Test fun editingTheQueueWithoutEverSoundingLeavesTheEngineAlone() {
        player = Player(context)
        player.showPlayingForTest(tracks, 0, 10.0, Player.Source("FLAC", false, 96000, 2, 24, 200.0, true, false, 0, 0), Player.Path(null, null, emptyList()), "DAC")
        Bench.next = 99   // cualquier replaceNext lo pisa
        player.cycleRepeat()
        player.removeFromQueue(tracks[1])
        repeat(50) { idle(); Thread.sleep(10) }
        assertEquals(2, player.queue.size)
        assertEquals(99, Bench.next)
        assertEquals(emptyList<Int>(), Bench.asked.toList())
    }
}
