package app.nimbeat.player

import android.hardware.usb.UsbConfiguration
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import app.nimbeat.engine.UsbDac
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowUsbManager
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter.from

/** Tomar el DAC en exclusivo (D-298): hace falta la interfaz de reproducción; las demás, si se puede. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], shadows = [UsbDacTest.FakeManager::class, UsbDacTest.FakeConnection::class])
class UsbDacTest {
    /** Lo que Android deja tomar, y lo que quedó tomado. */
    object Kernel {
        val busy = mutableSetOf<Int>()
        val held = mutableSetOf<Int>()
        var open = false
    }

    @Implements(UsbManager::class)
    class FakeManager : ShadowUsbManager() {
        @Implementation override fun openDevice(device: UsbDevice): UsbDeviceConnection = Shadow.newInstanceOf(UsbDeviceConnection::class.java).also { Kernel.open = true }
    }

    @Implements(UsbDeviceConnection::class)
    class FakeConnection {
        @Implementation fun claimInterface(intf: UsbInterface, force: Boolean): Boolean = (force && intf.id !in Kernel.busy).also { if (it) Kernel.held += intf.id }
        @Implementation fun releaseInterface(intf: UsbInterface): Boolean = Kernel.held.remove(intf.id)
        @Implementation fun getFileDescriptor() = 42
        @Implementation fun getRawDescriptors() = byteArrayOf(1, 2)
        @Implementation fun close() { Kernel.open = false }
    }

    private fun endpoint(address: Int) = ReflectionHelpers.callConstructor(UsbEndpoint::class.java,
        from(Int::class.java, address), from(Int::class.java, 5), from(Int::class.java, 512), from(Int::class.java, 1))

    private fun face(id: Int, alt: Int, subclass: Int, vararg endpoints: Int, cls: Int = UsbConstants.USB_CLASS_AUDIO): UsbInterface =
        ReflectionHelpers.callConstructor(UsbInterface::class.java, from(Int::class.java, id), from(Int::class.java, alt), from(String::class.java, null),
            from(Int::class.java, cls), from(Int::class.java, subclass), from(Int::class.java, 0x20)).also {
            ReflectionHelpers.callInstanceMethod<Unit>(it, "setEndpoints", from(Array<android.os.Parcelable>::class.java, endpoints.map(::endpoint).toTypedArray()))
        }

    private fun device(vararg faces: UsbInterface): UsbDevice {
        val config = ReflectionHelpers.callConstructor(UsbConfiguration::class.java, from(Int::class.java, 1), from(String::class.java, null),
            from(Int::class.java, 0), from(Int::class.java, 50))
        ReflectionHelpers.callInstanceMethod<Unit>(config, "setInterfaces", from(Array<android.os.Parcelable>::class.java, faces))
        return Shadow.newInstanceOf(UsbDevice::class.java).also { ReflectionHelpers.setField(it, "mConfigurations", arrayOf(config)) }
    }

    // Control (0), micrófono (1), reproducción (2) y los botones, que no son de audio (3).
    private val dac = device(face(0, 0, 1), face(1, 0, 2), face(1, 1, 2, 0x82), face(2, 0, 2), face(2, 1, 2, 0x01, 0x81), face(3, 0, 0, 0x83, cls = 3))
    private val usb = UsbDac(RuntimeEnvironment.getApplication())

    @Before fun reset() { Kernel.busy.clear(); Kernel.held.clear(); Kernel.open = false }

    @Test fun takesTheAudioInterfaces() {
        assertEquals(42, usb.open(dac)?.first)
        assertEquals(setOf(0, 1, 2), Kernel.held)
        assertEquals(emptyList<Int>(), usb.unclaimed)
        usb.close()
        assertEquals(emptySet<Int>(), Kernel.held)
    }

    @Test fun withoutThePlaybackInterfaceItFailsAndLetsGo() {
        Kernel.busy += 2
        assertNull(usb.open(dac))
        assertEquals(emptySet<Int>(), Kernel.held)   // ni el micrófono ni el control quedan tomados
        assertEquals(false, Kernel.open)
        assertNull(usb.device)
        Kernel.busy.clear()
        assertNotNull(usb.open(dac))                 // y se puede volver a intentar
        assertEquals(setOf(0, 1, 2), Kernel.held)
    }

    @Test fun aBusyMicrophoneOrControlDoesNotStopTheMusic() {
        for (other in listOf(0, 1)) {
            reset()
            Kernel.busy += other
            assertNotNull(usb.open(dac))
            assertEquals(setOf(0, 1, 2) - other, Kernel.held)
            assertEquals(listOf(other), usb.unclaimed)
        }
    }

    /** Un DAC con MIDI: esa interfaz también tiene una salida, pero por ella no sale música. */
    @Test fun midiIsNotPlayback() {
        val midi = device(face(0, 0, 1), face(1, 0, 3, 0x03, 0x83), face(2, 0, 2), face(2, 1, 2, 0x01))
        Kernel.busy += 2
        assertNull(usb.open(midi))
        assertEquals(emptySet<Int>(), Kernel.held)
        Kernel.busy.clear()
        Kernel.busy += 1
        assertNotNull(usb.open(midi))   // y que Android no la suelte no impide sonar
        assertEquals(listOf(1), usb.unclaimed)
    }

    /** Con dos interfaces de reproducción basta una: cuál se usa lo decide el formato de la canción. */
    @Test fun oneOfTwoPlaybackInterfacesIsEnough() {
        val two = device(face(0, 0, 1), face(1, 0, 2), face(1, 1, 2, 0x01), face(2, 0, 2), face(2, 1, 2, 0x02))
        Kernel.busy += 1
        assertNotNull(usb.open(two))
        Kernel.busy += 2
        assertNull(usb.open(two))
    }
}
