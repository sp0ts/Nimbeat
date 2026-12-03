package app.nimbeat.lab

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.IntentFilter
import android.media.AudioManager
import android.content.ClipboardManager
import android.content.Intent
import android.media.AudioDeviceInfo
import android.net.Uri
import android.os.Bundle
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
        usb.close()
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

private enum class Output(val label: String) { USB("USB directo"), ANDROID_BP("Android bit-perfect"), ANDROID("Android normal") }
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
    var live by remember { mutableStateOf("") }

    fun add(title: String, body: String) {
        val t = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        log.add("[$t] $title\n$body")
    }
    fun pretty(json: String) = runCatching { JSONObject(json).toString(2) }.getOrDefault(json)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        android.stop(); engine.stop(); playing = false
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

    // Si el DAC (o los audífonos) se desconecta mientras suena por la salida Android, se detiene:
    // así el audio no salta al altavoz del teléfono.
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (playing && output != Output.USB) {
                    android.stop(); engine.stop(); playing = false
                    add("Salida desconectada", "Android avisó que la salida de audio se desconectó. Reproducción detenida.")
                }
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }

    LaunchedEffect(playing) {
        while (playing) {
            val s = JSONObject(engine.stats())
            val e = s.getJSONObject("engine")
            val sb = StringBuilder()
            sb.append("Reproducido: %.1f s · silencios: %d · cola: %d frames".format(
                e.getLong("framesReal").toDouble() / maxOf(1, wireRate(s)), e.getLong("underruns"), e.getLong("buffered")))
            if (output == Output.USB && s.has("usb")) {
                val u = s.getJSONObject("usb")
                sb.append("\nUSB: ${u.optString("mode")} · alt ${u.optInt("alt")} · ${u.optInt("bits")} bit en ${u.optInt("subslot")} bytes")
                sb.append("\nFrecuencia: pedida ${u.optInt("wireRate")} · confirmada por el DAC ${u.optInt("confirmedRate")} · medida %.1f Hz".format(u.optDouble("measuredRate")))
                sb.append("\nFeedback: ${if (u.optBoolean("asyncFeedback")) "asíncrono" else "no"} · ok ${u.optLong("feedbackPackets")} · rechazados ${u.optLong("feedbackRejected")} · URB con error ${u.optLong("urbErrors")}")
                if (u.has("error")) sb.append("\nError: ${u.getString("error")}")
            } else {
                val a = android.stats()
                if (a.length() > 0) sb.append("\nAndroid: subdesbordes ${a.optInt("underruns")} · ruta ${a.optString("routedDevice")}")
            }
            live = sb.toString()
            if (e.getBoolean("finished") || (s.has("usb") && output == Output.USB && !s.getJSONObject("usb").getBoolean("running"))) {
                add("Fin de reproducción", live)
                playing = false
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
            ChipRow(Output.entries, output, { it.label }) { output = it }
            when (output) {
                Output.USB -> {
                    OutlinedButton(onClick = {
                        scope.launch {
                            val list = usb.findAudioDevices()
                            if (list.isEmpty()) { add("DAC USB", "No se encontró ningún dispositivo de audio USB."); return@launch }
                            val dev = list.first()
                            if (!usb.requestPermission(dev)) { add("DAC USB", "Permiso denegado."); return@launch }
                            val opened = usb.open(dev)
                            if (opened == null) { add("DAC USB", "No se pudo abrir el dispositivo."); return@launch }
                            usbName = usb.describe(dev)
                            add("DAC USB: $usbName", pretty(engine.usbAttach(opened.first, opened.second)))
                        }
                    }) { Text(if (usbName == null) "Conectar DAC USB" else "Reconectar DAC") }
                    Text(usbName?.let { "Conectado en modo exclusivo: $it" } ?: "Al conectar, Android deja de usar el DAC.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(value = altText, onValueChange = { altText = it.filter(Char::isDigit) },
                        label = { Text("Alt setting (vacío = automático)") }, singleLine = true)
                }
                else -> {
                    OutlinedButton(onClick = { devices = android.outputs() }) { Text("Actualizar dispositivos") }
                    ChipRow(listOf<AudioDeviceInfo?>(null) + devices, device,
                        { it?.let { d -> AndroidOutput.deviceName(d) } ?: "Predeterminado" }) { device = it }
                }
            }
            Text("Modo DSD", fontWeight = FontWeight.SemiBold)
            ChipRow(Dsd.entries, dsd, { it.label }) { dsd = it }
        }

        Section("3. Reproducir") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = fileInfo != null && !playing, onClick = {
                    scope.launch {
                        val wire = withContext(Dispatchers.IO) { engine.prepare(dsd.mode) }
                        val w = JSONObject(wire)
                        if (w.has("error")) { add("Reproducir", "Error: ${w.getString("error")}"); return@launch }
                        val title = "Reproducir ${fileName ?: ""} · ${output.label} · DSD ${dsd.label}"
                        if (output == Output.USB) {
                            val r = JSONObject(engine.usbStart(altText.toIntOrNull() ?: -1))
                            add(title, "Formato de cable: ${w.toString(2)}\nUSB: ${r.toString(2)}")
                            if (!r.has("error")) playing = true else engine.stop()
                        } else {
                            val r = withContext(Dispatchers.IO) {
                                android.start(w, device, output == Output.ANDROID_BP) { scope.launch { playing = false } }
                            }
                            add(title, "Formato de cable: ${w.toString(2)}\nAndroid: ${r.toString(2)}")
                            if (!r.has("error")) playing = true
                        }
                    }
                }) { Text("Reproducir") }
                OutlinedButton(enabled = playing, onClick = {
                    android.stop(); engine.stop(); playing = false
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
private fun <T> ChipRow(items: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { item ->
            FilterChip(selected = item == selected, onClick = { onSelect(item) }, label = { Text(label(item)) })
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
