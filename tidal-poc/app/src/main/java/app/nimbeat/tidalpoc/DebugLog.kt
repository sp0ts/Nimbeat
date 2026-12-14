package app.nimbeat.tidalpoc

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Registro en memoria de lo que responde Tidal en cada paso, para ver los fallos en la app. */
object DebugLog {
    private const val MAX = 300
    private val time = SimpleDateFormat("HH:mm:ss", Locale.ROOT)
    private val _entries = MutableStateFlow<List<String>>(emptyList())
    val entries: StateFlow<List<String>> = _entries

    fun add(message: String) {
        val line = "${synchronized(time) { time.format(Date()) }}  $message"
        android.util.Log.d("TidalPoc", line)
        _entries.update { (listOf(line) + it).take(MAX) }
    }

    fun clear() = _entries.update { emptyList() }

    fun all(): String = _entries.value.reversed().joinToString("\n")
}
