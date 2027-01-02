package app.nimbeat.lab

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.IntentFilter
import android.media.AudioManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.content.ClipboardManager
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.net.Uri
import android.os.Bundle
import app.nimbeat.engine.UsbDac
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import app.nimbeat.engine.NativeEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private lateinit var engine: NativeEngine
    private lateinit var usb: UsbDac
    private lateinit var android: AndroidOutput

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        engine = NativeEngine()
        usb = UsbDac(this)
        android = AndroidOutput(this, engine)
        setContent {
            MaterialTheme(colorScheme = Nocturno) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    LabScreen(engine, usb, android, ::share)
                }
            }
        }
    }

    override fun onDestroy() {
        android.stop()
        engine.stop()
        engine.usbDetach()
        usb.releaseToSystem(engine::usbReconnectKernel)
        engine.close()
        super.onDestroy()
    }

    private fun share(text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "Informe Nimbeat Lab")
            .putExtra(Intent.EXTRA_TEXT, text)
        startActivity(Intent.createChooser(send, "Compartir informe"))
    }
}

private val Nocturno = darkColorScheme(
    primary = Color(0xFFB9A3E8), onPrimary = Color(0xFF14111B),
    secondary = Color(0xFF8FD1A8),
    background = Color(0xFF100E16), surface = Color(0xFF1A1723), surfaceVariant = Color(0xFF251F31),
    onBackground = Color(0xFFECE8F4), onSurface = Color(0xFFECE8F4), onSurfaceVariant = Color(0xFF9A92AB),
)

private enum class Output(val label: String) { USB("Exclusivo (USB directo)"), ANDROID_BP("Android bit-perfect"), ANDROID("Compartido (Android)") }
private enum class Dsd(val label: String, val mode: NativeEngine.DsdMode) {
    DOP("DoP", NativeEngine.DsdMode.DOP),
    NATIVE_A("Nativo A", NativeEngine.DsdMode.NATIVE_MSB_FIRST),
    NATIVE_B("Nativo B", NativeEngine.DsdMode.NATIVE_LSB_FIRST),
}

@Composable
private fun LabScreen(engine: NativeEngine, usb: UsbDac, android: AndroidOutput, share: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val log = remember { mutableStateListOf<String>() }
    var fileInfo by remember { mutableStateOf<String?>(null) }
    var fileName by remember { mutableStateOf<String?>(null) }
    var usbName by remember { mutableStateOf<String?>(null) }
    var output by remember { mutableStateOf(Output.USB) }
    var dsd by remember { mutableStateOf(Dsd.DOP) }
    var altText by remember { mutableStateOf("") }
    var devices by remember { mutableStateOf(android.outputs()) }
    var device by remember { mutableStateOf<AudioDeviceInfo?>(null) }
    var playing by remember { mutableStateOf(false) }
    var starting by remember { mutableStateOf(false) }   // evita dos arranques si se toca dos veces Reproducir
    var playStartMs by remember { mutableStateOf(0L) }
    var stallWarned by remember { mutableStateOf(false) }
    // Salida con la que se está reproduciendo; puede ser distinta de la elegida en los chips.
    var playingOutput by remember { mutableStateOf<Output?>(null) }
    var live by remember { mutableStateOf("") }

    fun add(title: String, body: String) {
        val t = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        log.add("[$t] $title\n$body")
    }
    fun pretty(json: String) = runCatching { JSONObject(json).toString(2) }.getOrDefault(json)

    fun stopAll() {
        android.stop(); engine.stop(); playing = false; playingOutput = null
    }

    // Diagnóstico: qué tarjeta de sonido cree Android que es el DAC ("card=N") y qué tarjetas ve el kernel.
    fun audioDiag(): String = buildString {
        val usbOuts = android.outputs().filter(AndroidOutput::isUsb)
        appendLine("Android ve: " + if (usbOuts.isEmpty()) "ninguna salida USB"
            else usbOuts.joinToString(" | ") { "${AndroidOutput.deviceName(it)} [${AndroidOutput.address(it)}]" })
        val cards = runCatching { java.io.File("/proc/asound/cards").readText().trim() }
            .getOrElse { "no accesible (${it.javaClass.simpleName}: ${it.message})" }
        append("Tarjetas del kernel (/proc/asound/cards): $cards")
    }

    fun friendlyError(e: String) =
        if (e.contains("No such device", ignoreCase = true)) "El DAC se desconectó. Vuelve a conectarlo y toca \"Reconectar DAC\"."
        else if (e == "No hay un DAC USB conectado") "$e: toca \"Conectar DAC USB\" primero." else e

    // Refresca la lista de salidas de Android. En las salidas Android elige sola la primera salida USB (el DAC);
    // si el dispositivo elegido desapareció (p. ej. Android volvió a crear el DAC con otro id), se reemplaza.
    fun refreshDevices() {
        devices = android.outputs()
        val current = device
        if (current != null && devices.none { it.id == current.id }) device = null
        if (device == null && output != Output.USB) device = devices.firstOrNull(AndroidOutput::isUsb)
    }

    // Suelta el DAC tomado en modo exclusivo. En el S24, Android solo vuelve a usarlo después de reconectar el cable (D-27).
    fun releaseDac(why: String) {
        if (usbName == null) return
        if (playing) stopAll()
        engine.stop()
        engine.usbDetach()
        val r = usb.releaseToSystem(engine::usbReconnectKernel)
        add("DAC liberado ($why)", r + "\n⚠ Para que Android y las otras apps vuelvan a usar el DAC, desconecta y vuelve a conectar el cable.")
        usbName = null
        scope.launch {
            delay(2000)   // el kernel tarda un poco en volver a registrar la tarjeta de sonido
            refreshDevices()
            add("Diagnóstico después de liberar", audioDiag())
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        stopAll()
        val name = uri.lastPathSegment?.substringAfterLast('/') ?: uri.toString()
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            val info = engine.openFile(pfd.fd)   // el motor duplica el descriptor
            val j = JSONObject(info)
            if (j.has("error")) {
                fileInfo = null
                add("Archivo: $name", "Error: ${j.getString("error")}")
            } else {
                fileName = name
                fileInfo = if (j.getString("kind") == "DSD")
                    "${j.getString("codec")} · DSD${j.getInt("dsdMultiple")} · ${j.getInt("channels")} ch · %.0f s".format(j.getDouble("seconds"))
                else
                    "${j.getString("codec")} · ${j.getInt("bits")} bit / ${j.getInt("sampleRate")} Hz · ${j.getInt("channels")} ch · %.0f s".format(j.getDouble("seconds"))
                add("Archivo: $name", pretty(info))
            }
        }
    }

    // Si se desconecta el cable del DAC que tenemos en exclusivo, se suelta todo y se avisa.
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                @Suppress("DEPRECATION")
                val dev = i.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE) ?: return
                if (usbName == null || usb.device?.deviceName != dev.deviceName) return
                if (playing && playingOutput == Output.USB) { add("Fin de reproducción", live) }
                stopAll()
                engine.usbDetach()
                usb.close()
                usbName = null
                add("DAC desconectado", "Se desconectó el cable del DAC. Al volver a conectarlo, toca \"Conectar DAC USB\".")
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(UsbManager.ACTION_USB_DEVICE_DETACHED),
            ContextCompat.RECEIVER_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }

    // Si el DAC (o los audífonos) se desconecta mientras suena por la salida Android, se detiene:
    // así el audio no salta al altavoz del teléfono.
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (playing && playingOutput != Output.USB) {
                    stopAll()
                    add("Salida desconectada", "Android avisó que la salida de audio se desconectó. Reproducción detenida.")
                }
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }

    // Mantiene la lista de salidas al día cuando Android agrega o quita dispositivos.
    DisposableEffect(Unit) {
        val am = context.getSystemService(AudioManager::class.java)
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = refreshDevices()
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = refreshDevices()
        }
        am.registerAudioDeviceCallback(callback, null)
        onDispose { am.unregisterAudioDeviceCallback(callback) }
    }

    LaunchedEffect(playing) {
        while (playing) {
            val s = JSONObject(engine.stats())
            val e = s.getJSONObject("engine")
            val sb = StringBuilder()
            sb.append("Reproducido: %.1f s · silencios: %d · cola: %d frames".format(
                e.getLong("framesReal").toDouble() / maxOf(1, wireRate(s)), e.getLong("underruns"), e.getLong("buffered")))
            val usbStats = s.optJSONObject("usb")
            if (playingOutput == Output.USB && usbStats != null && usbStats.has("alt")) {
                val u = usbStats
                sb.append("\nUSB: ${u.optString("mode")} · alt ${u.optInt("alt")} · ${u.optInt("bits")} bit en ${u.optInt("subslot")} bytes")
                sb.append("\nFrecuencia: pedida ${u.optInt("wireRate")} · confirmada por el DAC ${u.optInt("confirmedRate")} · medida %.1f Hz".format(u.optDouble("measuredRate", 0.0)))
                sb.append("\nFeedback: ${if (u.optBoolean("asyncFeedback")) "asíncrono" else "no"} · ok ${u.optLong("feedbackPackets")} · rechazados ${u.optLong("feedbackRejected")} · URB con error ${u.optLong("urbErrors")}")
                if (u.has("error")) sb.append("\nError: ${friendlyError(u.getString("error"))}")
            } else if (playingOutput != Output.USB) {
                val a = android.stats()
                if (a.length() > 0) sb.append("\nAndroid: subdesbordes ${a.optInt("underruns")} · ruta ${a.optString("routedDevice")}")
                // Audio atascado: Android consume mucho más lento que el tiempo real (DAC sin sonido, D-27).
                val elapsed = (System.currentTimeMillis() - playStartMs) / 1000.0
                val played = e.getLong("framesReal").toDouble() / wireRate(s)
                if (!stallWarned && elapsed >= 4.0 && played < elapsed * 0.6) {
                    stallWarned = true
                    add("⚠ Audio atascado", "Android avanzó %.1f s en %.1f s: no está entregando audio a la salida. ".format(played, elapsed) +
                        "Si es el DAC USB, desconecta y vuelve a conectar el cable.\n" + audioDiag())
                }
                if (stallWarned) sb.append("\n⚠ Audio atascado: reconecta el cable del DAC")
            }
            live = sb.toString()
            if (e.getBoolean("finished") || (playingOutput == Output.USB && usbStats != null && !usbStats.getBoolean("running"))) {
                add("Fin de reproducción", live)
                playing = false
                playingOutput = null
            }
            delay(500)
        }
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Nimbeat Lab", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        Text("Fase 0 · prueba de bit-perfect, DoP y DSD nativo", color = MaterialTheme.colorScheme.onSurfaceVariant)

        Section("1. Archivo") {
            Button(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Elegir archivo") }
            Text(fileInfo?.let { "$fileName\n$it" } ?: "FLAC, WAV, AIFF, DSF o DFF copiados al teléfono.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Section("2. Salida") {
            ChipRow(Output.entries, output, { it.label }, enabled = !playing) {
                if (it != Output.USB) releaseDac("cambio a ${it.label}")
                output = it
                if (it != Output.USB) refreshDevices()
            }
            when (output) {
                Output.USB -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = !playing, onClick = {
                            scope.launch {
                                val list = usb.findAudioDevices()
                                if (list.isEmpty()) { add("DAC USB", "No se encontró ningún dispositivo de audio USB."); return@launch }
                                val dev = list.first()
                                if (!usb.requestPermission(dev)) { add("DAC USB", "Permiso denegado."); return@launch }
                                engine.usbDetach()   // suelta la conexión anterior antes de cerrar su descriptor
                                if (usbName == null) add("Diagnóstico antes de tomar el DAC", audioDiag())
                                val opened = usb.open(dev)
                                if (opened == null) { add("DAC USB", "No se pudo abrir el dispositivo."); return@launch }
                                usbName = usb.describe(dev)
                                add("DAC USB: $usbName", pretty(engine.usbAttach(opened.first, opened.second)))
                            }
                        }) { Text(if (usbName == null) "Conectar DAC USB" else "Reconectar DAC") }
                        if (usbName != null) OutlinedButton(onClick = { releaseDac("botón Liberar DAC") }) { Text("Liberar DAC") }
                    }
                    Text(usbName?.let { "Conectado en modo exclusivo: $it. \"Liberar DAC\" se lo devuelve a Android." }
                        ?: "Al conectar, Android deja de usar el DAC hasta que lo liberes o cambies a una salida Android.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(value = altText, onValueChange = { altText = it.filter(Char::isDigit) },
                        label = { Text("Alt setting (vacío = automático)") }, singleLine = true)
                }
                else -> {
                    OutlinedButton(onClick = { refreshDevices() }) { Text("Actualizar dispositivos") }
                    ChipRow(listOf<AudioDeviceInfo?>(null) + devices, device,
                        { it?.let { d -> AndroidOutput.deviceName(d) } ?: "Predeterminado" }, enabled = !playing) { device = it }
                }
            }
            Text("Modo DSD", fontWeight = FontWeight.SemiBold)
            ChipRow(Dsd.entries, dsd, { it.label }) { dsd = it }
        }

        Section("3. Reproducir") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = fileInfo != null && !playing && !starting, onClick = {
                    starting = true
                    scope.launch {
                      try {
                        val alt = altText.toIntOrNull() ?: -1
                        val wire = withContext(Dispatchers.IO) { if (output == Output.USB) engine.prepareUsb(dsd.mode, altOverride = alt) else engine.prepare(dsd.mode) }
                        val w = JSONObject(wire)
                        if (w.has("error")) { add("Reproducir", "Error: ${friendlyError(w.getString("error"))}"); return@launch }
                        val title = "Reproducir ${fileName ?: ""} · ${output.label} · DSD ${dsd.label}"
                        if (output == Output.USB) {
                            val r = JSONObject(engine.usbStart(alt))
                            if (r.has("error")) r.put("error", friendlyError(r.getString("error")))
                            add(title, "Formato de cable: ${w.toString(2)}\nUSB: ${r.toString(2)}")
                            if (!r.has("error")) { playStartMs = System.currentTimeMillis(); stallWarned = false; playing = true; playingOutput = Output.USB } else engine.stop()
                        } else {
                            val r = withContext(Dispatchers.IO) {
                                android.start(w, device, output == Output.ANDROID_BP) {
                                    scope.launch { add("Fin de reproducción", live); playing = false; playingOutput = null }
                                }
                            }
                            add(title, "Formato de cable: ${w.toString(2)}\nAndroid: ${r.toString(2)}")
                            if (!r.has("error")) { playStartMs = System.currentTimeMillis(); stallWarned = false; playing = true; playingOutput = output } else engine.stop()
                        }
                      } finally { starting = false }
                    }
                }) { Text("Reproducir") }
                OutlinedButton(enabled = playing, onClick = {
                    stopAll()
                    add("Detenido", live)
                }) { Text("Detener") }
            }
            if (live.isNotEmpty()) Mono(live)
        }

        Section("4. Informe") {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    scope.launch { add("Sonda de dispositivos", withContext(Dispatchers.IO) { DeviceProbe.run(context) }) }
                }) { Text("Sonda de salidas") }
                OutlinedButton(onClick = {
                    val cm = context.getSystemService(ClipboardManager::class.java)
                    cm.setPrimaryClip(ClipData.newPlainText("Informe Nimbeat Lab", log.joinToString("\n\n")))
                }) { Text("Copiar") }
                OutlinedButton(onClick = { share(log.joinToString("\n\n")) }) { Text("Compartir") }
                OutlinedButton(onClick = { log.clear() }) { Text("Limpiar") }
            }
            if (log.isEmpty()) Text("Aquí aparece todo lo que pasa. Cuando termines, compártelo.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            log.asReversed().forEach { Mono(it) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun wireRate(s: JSONObject): Int = s.getJSONObject("engine").optInt("wireRate").coerceAtLeast(1)

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        content()
    }
}

@Composable
private fun <T> ChipRow(items: List<T>, selected: T, label: (T) -> String, enabled: Boolean = true, onSelect: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { item ->
            FilterChip(selected = item == selected, enabled = enabled, onClick = { onSelect(item) }, label = { Text(label(item)) })
        }
    }
}

@Composable
private fun Mono(text: String) {
    SelectionContainer {
        Text(
            text, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp,
            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp)).padding(10.dp),
        )
    }
}
