package app.nimbeat.player

import android.Manifest
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothCodecConfig
import android.bluetooth.BluetoothCodecStatus
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.companion.CompanionDeviceManager
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.AudioDeviceInfoBuilder
import org.robolectric.shadows.ShadowBluetoothA2dp
import org.robolectric.util.ReflectionHelpers

/**
 * Unos audífonos Bluetooth de mentira, como los ve Android: la lista de salidas, el permiso, la autorización y el códec, con los objetos
 * de Android de verdad (los de la versión de cada prueba). Parten como los del usuario: LDAC, y un teléfono que no dice la calidad.
 */
object BtStage {
    const val ADDRESS = "00:11:22:33:44:55"
    const val KEY = "bt:$ADDRESS"
    const val MASKED = "XX:XX:XX:XX:44:55"
    const val NAME = "WH-1000XM4"

    class Raw(val type: Int, val rates: Int, val bits: Int, val s1: Long = 0, val s2: Long = 0, val s3: Long = 0, val s4: Long = 0, val name: String? = null)

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val adapter: BluetoothAdapter get() = context.getSystemService(BluetoothManager::class.java).adapter
    private val audio get() = shadowOf(context.getSystemService(AudioManager::class.java))
    private var device: AudioDeviceInfo? = null

    @Volatile var current = Raw(BtCodecs.LDAC, 0x1, 0x2)
    @Volatile var able = emptyList<Raw>()
    /** El teléfono dice con qué calidad va el LDAC. El S24 del usuario, no. */
    @Volatile var tellsQuality = false
    /** Android acepta el pedido, pero deja todo como estaba. */
    @Volatile var stubborn = false
    @Volatile var refuses: String? = null
    /** Android no contesta con qué códec van. [mutesAfterAsk]: deja de contestar al pedirle un cambio, como si se fueran. */
    @Volatile var mute = false
    @Volatile var mutesAfterAsk = false
    /** Lo que se le pidió: tipo, frecuencia, bits y calidad. */
    val asked = java.util.Collections.synchronizedList(mutableListOf<Raw>())

    fun reset() {
        current = Raw(BtCodecs.LDAC, 0x1, 0x2); tellsQuality = false; stubborn = false; refuses = null; mute = false; mutesAfterAsk = false; asked.clear(); device = null
        able = listOf(Raw(BtCodecs.SBC, 0x3, 0x1), Raw(BtCodecs.AAC, 0x3, 0x1), Raw(BtCodecs.LDAC, 0xF, 0x7))
        shadowOf(adapter).setProfileProxy(BluetoothProfile.A2DP, Shadow.newInstanceOf(BluetoothA2dp::class.java))
    }

    /** Android los da por conectados, con la dirección que muestra ([address]: entera, tapada o vacía). */
    fun connect(address: String, type: Int = AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, name: String = NAME, tell: Boolean = true, id: Int = 0) {
        disconnect(tell = false)
        device = AudioDeviceInfoBuilder.newBuilder().setType(type).build().also {
            val port = ReflectionHelpers.getField<Any>(it, "mPort")
            ReflectionHelpers.setField(port, "mAddress", address)
            if (id != 0) ReflectionHelpers.setField(ReflectionHelpers.getField<Any>(port, "mHandle"), "mId", id)
            ReflectionHelpers.setField(port, "mName", name)
        }
        audio.addOutputDevice(device!!, tell)
    }
    fun disconnect(tell: Boolean = true) { device?.let { audio.removeOutputDevice(it, tell) }; device = null }

    /** Android ya sabe con quién está emparejado el teléfono (hace falta el permiso para preguntarlo). */
    fun bond(address: String = ADDRESS, name: String = NAME) {
        val d = adapter.getRemoteDevice(address)
        shadowOf(d).setName(name)
        shadowOf(adapter).setBondedDevices(setOf(d))
    }

    fun allow() = shadowOf(context as android.app.Application).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
    fun forbid() = shadowOf(context as android.app.Application).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)
    fun authorize() = shadowOf(context.getSystemService(CompanionDeviceManager::class.java)).addAssociation(ADDRESS)

    private fun real(r: Raw): BluetoothCodecConfig {
        val k = BluetoothCodecConfig::class.java.constructors.first { it.parameterTypes.size == 9 && it.parameterTypes[0] == Int::class.java }
        val s1 = if (r.type == BtCodecs.LDAC && !tellsQuality) 0L else r.s1
        val c = k.newInstance(r.type, 0, r.rates, r.bits, 2, s1, r.s2, r.s3, r.s4) as BluetoothCodecConfig
        if (r.name != null) {
            val t = Class.forName("android.bluetooth.BluetoothCodecType").constructors.first { it.parameterTypes.size == 3 }.newInstance(r.type, 1L, r.name)
            ReflectionHelpers.setField(c, "mCodecType", t)
        }
        return c
    }

    private fun status(): BluetoothCodecStatus {
        val k = BluetoothCodecStatus::class.java.constructors.first { it.parameterTypes.size == 3 }
        val caps: Any = able.map(::real).let { if (Build.VERSION.SDK_INT >= 33 || k.parameterTypes[1] == List::class.java) it else it.toTypedArray() }
        return k.newInstance(real(current), caps, caps) as BluetoothCodecStatus
    }

    @Implements(BluetoothA2dp::class)
    class Headset : ShadowBluetoothA2dp() {
        @Implementation override fun getCodecStatus(device: BluetoothDevice): BluetoothCodecStatus? {
            refuses?.let { throw SecurityException(it) }
            return if (mute) null else status()
        }
        @Implementation override fun setCodecConfigPreference(device: BluetoothDevice, config: BluetoothCodecConfig) {
            refuses?.let { throw SecurityException(it) }
            val r = Raw(config.codecType, config.sampleRate, config.bitsPerSample, config.codecSpecific1)
            asked += r
            if (!stubborn) current = r
            if (mutesAfterAsk) mute = true
        }
    }
}
