package app.nimbeat.player

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothProfile
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBluetoothAdapter
import kotlin.concurrent.thread

/** La conexión con el servicio de Bluetooth: una sola, aunque se lea desde varios lugares a la vez y aunque no conteste. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es", application = android.app.Application::class, shadows = [BtStage.Headset::class, BtProxyTest.Service::class])
class BtProxyTest {
    companion object {
        val asked: MutableList<BluetoothProfile.ServiceListener> = java.util.Collections.synchronizedList(mutableListOf())
        @Volatile var answers = true
        fun answer(l: BluetoothProfile.ServiceListener) = l.onServiceConnected(BluetoothProfile.A2DP, Shadow.newInstanceOf(BluetoothA2dp::class.java))
    }
    @Implements(BluetoothAdapter::class)
    class Service : ShadowBluetoothAdapter() {
        @Implementation override fun getProfileProxy(c: Context?, l: BluetoothProfile.ServiceListener?, p: Int): Boolean {
            asked += l!!
            if (answers) thread { Thread.sleep(200); answer(l) }
            return true
        }
    }

    private lateinit var bt: BtCodecs
    @Before fun prepare() { BtStage.reset(); BtStage.allow(); asked.clear(); answers = true; bt = BtCodecs(RuntimeEnvironment.getApplication()) }
    private fun read() = runBlocking(Dispatchers.IO) { bt.status(BtStage.ADDRESS) }
    private fun seconds(work: () -> Unit): Double { val t = System.nanoTime(); work(); return (System.nanoTime() - t) / 1e9 }

    @Test fun readingFromSeveralPlacesOpensOneConnection() {
        val all = runBlocking(Dispatchers.IO) { List(8) { async { bt.status(BtStage.ADDRESS) } }.awaitAll() }
        all.forEach { assertNotNull(it) }
        assertNotNull(read())
        assertEquals(1, asked.size)
    }

    /** Si no contesta, se espera una vez; lo que sigue no se queda pegado ni abre otra. Si contesta tarde, sirve. */
    @Test fun aServiceThatNeverAnswersIsWaitedForOnce() {
        answers = false
        assertNull(read())
        val again = seconds { repeat(3) { assertNull(read()) } }
        assertTrue("$again s", again < 2.5)
        assertEquals(1, asked.size)
        answer(asked.single())
        assertNotNull(read())
        assertEquals(1, asked.size)
    }

    /** Al apagar el Bluetooth se va el servicio, y al encenderlo Android avisa al mismo que ya esperaba. */
    @Test fun afterTheServiceComesBackTheSameConnectionIsUsed() {
        assertNotNull(read())
        asked.single().onServiceDisconnected(BluetoothProfile.A2DP)
        answers = false
        thread { Thread.sleep(300); answer(asked.first()) }
        assertNotNull(read())
        assertEquals(1, asked.size)
    }
}
