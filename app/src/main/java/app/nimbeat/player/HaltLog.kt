package app.nimbeat.player

import android.content.SharedPreferences
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Por qué se detuvo o se pausó la música cada vez (D-344), para Diagnóstico. Se guarda: sirve también si Android cerró la app. */
internal class HaltLog(private val prefs: SharedPreferences) {
    fun note(why: String) {
        val at = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
        val all = (lines() + "[$at] ${OpenTrouble.clean(why)}").takeLast(MOST)
        prefs.edit().putString(KEY, JSONArray(all).toString()).apply()
    }

    fun lines(): List<String> = runCatching { JSONArray(prefs.getString(KEY, "[]")).let { a -> List(a.length()) { a.getString(it) } } }.getOrDefault(emptyList())

    private companion object {
        const val KEY = "halts"
        const val MOST = 40
    }
}
