package app.nimbeat.player

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** D-288: no sale música hasta tener el volumen aplicado y el foco, y un fallo nunca la suelta. */
class SoundGateTest {
    /** Un motor y un DAC de mentira. Cada orden al DAC queda esperando en [orders] hasta que la prueba la responde. */
    private class Fake : SoundGate.Out {
        class Order(val connection: Int, val db: Double) { val answer = CompletableDeferred<Boolean>() }
        var silent = false
        var gain = 1.0
        var focus = true
        var focusAsked = 0
        var refusals = 0
        val orders = mutableListOf<Order>()
        override fun silence(on: Boolean) { silent = on }
        var muted = false
        /** Cada cosa que se le manda al motor o al DAC, en orden. */
        val steps = mutableListOf<String>()
        var hearing: CompletableDeferred<Unit>? = null
        override fun gain(gain: Double) { this.gain = gain; steps += "motor $gain" }
        override fun mute(on: Boolean) { if (muted != on) steps += "callado $on"; muted = on }
        override suspend fun heard() { hearing?.await(); steps += "se oye" }
        override suspend fun order(connection: Int, db: Double): Boolean = Order(connection, db).also { orders += it; steps += "DAC $db" }.answer.await()
        override fun focus(): Boolean { focusAsked++; return focus }
        override fun refused() { refusals++ }
    }

    private val out = Fake()
    private val gate = SoundGate(out)

    /** Lo que hace el reproductor al abrir una salida: armar, volumen y, si nadie pausó, soltar. */
    private suspend fun open(volume: suspend () -> Unit) {
        gate.arm()
        gate.pause(false)
        volume()
        if (gate.agreed && !gate.paused) gate.release()
    }

    private fun CoroutineScope.now(block: suspend () -> Unit): Job = launch(start = CoroutineStart.UNDISPATCHED) { block() }
    private suspend fun answer(i: Int, ok: Boolean) { out.orders[i].answer.complete(ok); repeat(5) { yield() } }

    @Test fun lateFirstOrderHoldsTheMusic() = runBlocking {
        gate.connected(1)
        val start = now { open { gate.dac(-30.0) } }
        assertTrue(out.silent)
        assertEquals(0, out.focusAsked)   // ni siquiera le quita el sonido a otra app todavía
        gate.pause(false)                 // nada de lo que hace la pantalla la adelanta
        assertTrue(out.silent)
        answer(0, true)
        start.join()
        assertFalse(out.silent)
        assertFalse(gate.paused)
        assertEquals(listOf(1 to -30.0), out.orders.map { it.connection to it.db })
        assertEquals(1.0, out.gain, 0.0)
    }

    @Test fun refusedFirstOrderPausesAndPlayTriesAgain() = runBlocking {
        out.gain = 0.03   // lo que sonaba antes, por software
        gate.connected(1)
        val start = now { open { gate.dac(-30.0) } }
        answer(0, false)
        start.join()
        assertTrue(out.silent && gate.paused)
        assertEquals(1, out.refusals)
        assertEquals(0.03, out.gain, 0.0)   // un fallo no sube el volumen
        assertFalse(gate.release())         // sin volumen aplicado no hay forma de soltarla
        assertTrue(out.silent)
        assertEquals(0, out.focusAsked)
        // Reproducir otra vez: repite la orden, y si vuelve a fallar vuelve a avisar.
        val second = now { if (gate.agree()) gate.release() }
        answer(1, false)
        second.join()
        assertTrue(out.silent && gate.paused)
        assertEquals(2, out.refusals)
        val third = now { if (gate.agree()) gate.release() }
        assertEquals(-30.0, out.orders[2].db, 0.0)
        assertTrue(out.silent)
        answer(2, true)
        third.join()
        assertFalse(out.silent || gate.paused)
    }

    @Test fun softwareIsTheWayOutOfARefusal() = runBlocking {
        gate.connected(1)
        val start = now { open { gate.dac(-30.0) } }
        answer(0, false)
        start.join()
        gate.digital(0.1)
        assertTrue(out.silent && gate.paused)   // elegir Software no reproduce solo
        assertTrue(gate.agree() && gate.release())
        assertFalse(out.silent)
        assertEquals(0.1, out.gain, 0.0)
        assertEquals(1, out.orders.size)
    }

    @Test fun lastOrderWinsAndGoesOneAtATime() = runBlocking {
        gate.connected(1)
        val start = now { open { gate.dac(-30.0) } }
        val drag = (1..20).map { now { gate.dac(-30.0 - it) } }
        assertEquals(1, out.orders.size)   // en serie
        answer(0, true)
        assertTrue(out.silent)             // la primera ya es vieja: falta la que vale
        assertEquals(-50.0, out.orders[1].db, 0.0)
        answer(1, true)
        (drag + start).forEach { it.join() }
        assertEquals(2, out.orders.size)   // las intermedias no se mandan
        assertFalse(out.silent)
    }

    @Test fun refusalOfAnOldOrderDoesNotPause() = runBlocking {
        gate.connected(1)
        val start = now { open { gate.dac(-30.0) } }
        val move = now { gate.dac(-40.0) }
        answer(0, false)
        assertEquals(0, out.refusals)
        answer(1, true)
        listOf(start, move).forEach { it.join() }
        assertFalse(out.silent || gate.paused)
        assertEquals(0, out.refusals)
    }

    @Test fun manyWaitingOrdersFailOnce() = runBlocking {
        gate.connected(1)
        val start = now { open { gate.dac(-30.0) } }
        val drag = (1..5).map { now { gate.dac(-30.0 - it) } }
        answer(0, false)
        answer(1, false)
        (drag + start).forEach { it.join() }
        assertEquals(2, out.orders.size)
        assertEquals(1, out.refusals)
        assertTrue(out.silent && gate.paused)
    }

    @Test fun answersFromAPreviousDacAreDropped() = runBlocking {
        gate.connected(1)
        val old = now { open { gate.dac(-10.0) } }
        val waiting = now { gate.dac(-12.0) }   // en la fila, todavía sin mandar
        gate.connected(0)
        gate.connected(2)
        val start = now { open { gate.dac(-40.0) } }
        answer(0, true)
        listOf(old, waiting).forEach { it.join() }
        assertTrue(out.silent)                  // el "sí" del DAC anterior no suelta la música en el nuevo
        assertEquals(listOf(1 to -10.0, 2 to -40.0), out.orders.map { it.connection to it.db })
        answer(1, true)
        start.join()
        assertFalse(out.silent)
        // Y el "no" de un DAC que se fue no avisa ni pausa.
        now { gate.dac(-41.0) }
        gate.connected(3)
        answer(2, false)
        assertEquals(0, out.refusals)
        assertFalse(gate.paused)
        assertTrue(out.silent)
    }

    @Test fun deniedFocusStaysPaused() = runBlocking {
        out.focus = false
        open { gate.digital(0.5) }
        assertTrue(out.silent && gate.paused)
        out.focus = true
        assertTrue(gate.release())
        assertFalse(out.silent || gate.paused)
    }

    @Test fun focusLostWhileTheDacAnswers() = runBlocking {
        gate.connected(1)
        val start = now { open { gate.dac(-30.0) } }
        gate.pause(true)   // entra una llamada (o el usuario pausa) antes de la primera nota
        answer(0, true)
        start.join()
        assertTrue(out.silent && gate.paused)
        assertEquals(0, out.focusAsked)
        assertTrue(gate.release())   // vuelve el foco: el volumen ya está, sigue sin más órdenes
        assertFalse(out.silent)
        assertEquals(1, out.orders.size)
    }

    @Test fun pauseIsOnlyLiftedByRelease() = runBlocking {
        open { gate.digital(1.0) }
        gate.pause(true)
        assertTrue(out.silent)
        gate.pause(false)   // al elegir otra canción en pausa: se ve "reproduciendo", pero falta el foco
        assertTrue(out.silent)
        out.focus = false
        assertFalse(gate.release())
        assertTrue(out.silent && gate.paused)
    }

    @Test fun softwareToHardwareNeverGetsLouder() = runBlocking {
        gate.connected(1)
        open { gate.digital(0.03) }
        val change = now { gate.dac(-30.0) }
        assertEquals(0.03, out.gain, 0.0)   // el DAC puede estar a 0 dB: el motor no sube hasta que acepte
        assertFalse(out.silent)
        answer(0, true)
        change.join()
        assertEquals(1.0, out.gain, 0.0)
        // De vuelta a software con una orden en vuelo: su respuesta tardía no pone el motor al 100 %.
        val late = now { gate.dac(-20.0) }
        gate.digital(0.02)
        answer(1, true)
        late.join()
        assertEquals(0.02, out.gain, 0.0)
        assertFalse(out.silent || gate.paused)
    }

    @Test fun aRefusedChangeWhileSoundingPauses() = runBlocking {
        gate.connected(1)
        val start = now { open { gate.dac(-30.0) } }
        answer(0, true)
        start.join()
        now { gate.dac(-50.0) }
        assertFalse(out.silent)
        answer(1, false)
        assertTrue(out.silent && gate.paused)
        assertEquals(1, out.refusals)
    }

    @Test fun everyOutputAsksForItsVolumeAgain() = runBlocking {
        gate.connected(1)
        val first = now { open { gate.dac(-30.0) } }
        answer(0, true)
        first.join()
        val second = now { open { gate.dac(-30.0) } }   // cambio de formato: el DAC pudo volver a su volumen
        assertTrue(out.silent)
        assertEquals(2, out.orders.size)
        answer(1, true)
        second.join()
        assertFalse(out.silent)
    }

    @Test fun aPendingOrderDoesNotCountAsApplied() = runBlocking {
        gate.connected(1)
        val start = now { open { gate.dac(-5.0) } }
        answer(0, true)
        start.join()
        now { gate.dac(-45.0) }
        assertFalse(out.silent)             // mientras suena, bajar el volumen no la calla
        gate.pause(true)
        assertFalse(gate.agreed || gate.release())   // en pausa, el volumen de antes ya no basta
        assertTrue(out.silent)
        gate.pause(false)
        val play = now { if (gate.agree()) gate.release() }
        assertTrue(out.silent)
        assertEquals(2, out.orders.size)    // espera la que está en vuelo, no pide otra
        answer(1, true)
        play.join()
        assertFalse(out.silent)
    }

    @Test fun softwareWhileWaitingDoesNotNeedTheDac() = runBlocking {
        gate.connected(1)
        val start = now { open { gate.dac(-30.0) } }
        gate.digital(0.03)
        assertTrue(gate.agreed && gate.release())
        answer(0, false)                    // el rechazo de una orden que ya no manda
        start.join()
        assertFalse(out.silent || gate.paused)
        assertEquals(0, out.refusals)
        assertEquals(0.03, out.gain, 0.0)
    }

    @Test fun whoeverWaitsFollowsTheNewDac() = runBlocking {
        gate.connected(1)
        val start = now { open { gate.dac(-10.0) } }
        answer(0, false)
        start.join()
        gate.pause(false)
        val waiting = now { if (gate.agree()) gate.release() }   // Reproducir, y el DAC se va sin contestar
        gate.connected(0)
        gate.connected(2)
        gate.arm()
        now { gate.dac(-40.0) }
        answer(1, true)
        assertTrue(out.silent && !gate.paused)
        answer(2, true)
        waiting.join()
        assertFalse(out.silent || gate.paused)
        assertEquals(2 to -40.0, out.orders.last().let { it.connection to it.db })
    }

    @Test fun afterStoppingAnOldOrderDoesNotCount() = runBlocking {
        gate.connected(1)
        val start = now { open { gate.dac(-30.0) } }
        answer(0, true)
        start.join()
        val move = now { gate.dac(-40.0) }
        gate.forget()
        answer(1, false)
        move.join()
        assertEquals(0, out.refusals)
        assertFalse(gate.paused)
        // La próxima salida vuelve a esperar al DAC.
        val again = now { open { gate.dac(-40.0) } }
        assertTrue(out.silent)
        answer(2, true)
        again.join()
        assertFalse(out.silent)
    }

    // ---------------------------------------------- D-340: quién lleva el volumen, y el 0

    @Test fun hardwareToSoftwareLowersFirstAndLiftsLater() = runBlocking {
        gate.connected(1)
        val start = now { open { gate.dac(-30.0) } }
        answer(0, true)
        start.join()
        out.steps.clear()
        out.hearing = CompletableDeferred()
        val change = now { gate.digital(0.03, lift = true) }
        assertEquals(listOf("motor 0.03"), out.steps)          // el DAC sigue bajo: suena más bajo un momento, nunca más fuerte
        out.hearing!!.complete(Unit)
        repeat(5) { yield() }
        assertEquals(listOf("motor 0.03", "se oye", "DAC 0.0"), out.steps)
        answer(1, true)
        change.join()
        assertEquals(0.03, out.gain, 0.0)
        assertFalse(out.silent || gate.paused)
    }

    @Test fun movingTheBarDuringTheLiftOrdersItOnce() = runBlocking {
        gate.connected(1)
        gate.arm()
        out.hearing = CompletableDeferred()
        val first = now { gate.digital(0.03, lift = true) }
        val drag = (1..10).map { now { gate.digital(0.03 + it / 100.0, lift = true) } }
        out.hearing!!.complete(Unit)
        repeat(5) { yield() }
        assertEquals(1, out.orders.size)
        assertFalse(gate.agreed)                               // recién abierta, espera a que el DAC vuelva a 0 dB
        answer(0, true)
        (drag + first).forEach { it.join() }
        assertEquals(1, out.orders.size)
        assertEquals(0.13, out.gain, 1e-9)
        assertTrue(gate.agreed)
    }

    @Test fun aRefusedLiftIsNotAReasonToPause() = runBlocking {
        gate.connected(1)
        val start = now { open { gate.digital(0.03, lift = true) } }
        repeat(5) { yield() }
        answer(0, false)
        start.join()
        assertEquals(0, out.refusals)
        assertFalse(out.silent || gate.paused)
        assertEquals(0.03, out.gain, 0.0)
    }

    @Test fun backToTheDacDuringTheLift() = runBlocking {
        gate.connected(1)
        gate.arm()
        val lift = now { gate.digital(0.03, lift = true) }
        repeat(5) { yield() }
        val back = now { gate.dac(-30.0) }                     // el DAC ya recibió «0 dB» y todavía no contesta
        answer(0, true)
        assertEquals(0.03, out.gain, 0.0)                      // ese sí no pone el motor al 100 %
        assertEquals(listOf(0.0, -30.0), out.orders.map { it.db })
        answer(1, true)
        listOf(lift, back).forEach { it.join() }
        assertEquals(1.0, out.gain, 0.0)
    }

    @Test fun zeroMutesBeforeTheOrderAndComesBackAfterTheAnswer() = runBlocking {
        gate.connected(1)
        val start = now { open { gate.dac(-30.0) } }
        answer(0, true)
        start.join()
        out.steps.clear()
        val down = now { gate.dac(-200.0, mute = true) }
        assertEquals(listOf("callado true", "DAC -200.0"), out.steps)
        answer(1, true)
        down.join()
        assertTrue(out.muted)
        out.steps.clear()
        val up = now { gate.dac(-40.0) }
        assertEquals(listOf("DAC -40.0"), out.steps)
        assertTrue(out.muted)
        answer(2, true)
        up.join()
        assertEquals(listOf("DAC -40.0", "motor 1.0", "callado false"), out.steps)
        // Si no acepta el volumen nuevo, sigue callada.
        now { gate.dac(-200.0, mute = true) }
        answer(3, true)
        now { gate.dac(-20.0) }
        answer(4, false)
        assertTrue(out.muted && gate.paused)
        // Y al pasar a Software (o a una salida de Android) manda la ganancia, que se pone antes.
        out.steps.clear()
        gate.digital(0.5)
        assertEquals(listOf("motor 0.5", "callado false"), out.steps)
    }

    @Test fun blockedMusicIsNotReleased() = runBlocking {
        open { gate.digital(0.03) }
        gate.block()
        assertTrue(out.silent && gate.paused)
        assertEquals(0.03, out.gain, 0.0)
        gate.pause(false)
        assertFalse(gate.agree() || gate.release())
        assertTrue(out.silent && gate.paused)
        gate.digital(1.0)
        assertTrue(gate.release())
    }
}
