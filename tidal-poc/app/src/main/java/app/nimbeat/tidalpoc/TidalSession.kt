package app.nimbeat.tidalpoc

import android.content.Context
import org.json.JSONObject

/** La sesión de Tidal guardada en el teléfono. [pkce] = login web (el único con Hi-Res). */
data class TidalSession(
    val accessToken: String,
    val refreshToken: String,
    val tokenType: String,
    val expiresAt: Long,
    val userId: Long,
    val countryCode: String,
    val sessionId: String,
    val pkce: Boolean,
) {
    fun toJson(): String = JSONObject()
        .put("accessToken", accessToken)
        .put("refreshToken", refreshToken)
        .put("tokenType", tokenType)
        .put("expiresAt", expiresAt)
        .put("userId", userId)
        .put("countryCode", countryCode)
        .put("sessionId", sessionId)
        .put("pkce", pkce)
        .toString()

    companion object {
        fun fromJson(text: String): TidalSession? = runCatching {
            val o = JSONObject(text)
            TidalSession(
                accessToken = o.getString("accessToken"),
                refreshToken = o.getString("refreshToken"),
                tokenType = o.optString("tokenType", "Bearer"),
                expiresAt = o.getLong("expiresAt"),
                userId = o.getLong("userId"),
                countryCode = o.getString("countryCode"),
                sessionId = o.optString("sessionId"),
                pkce = o.optBoolean("pkce"),
            )
        }.getOrNull()
    }
}

/** Guarda la sesión y la calidad elegida. Es una prueba: se guarda sin cifrar. */
class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("tidal", Context.MODE_PRIVATE)

    fun load(): TidalSession? = prefs.getString("session", null)?.let(TidalSession::fromJson)

    fun save(session: TidalSession?) {
        prefs.edit().apply {
            if (session == null) remove("session") else putString("session", session.toJson())
        }.apply()
    }

    var quality: Quality
        get() = Quality.entries.firstOrNull { it.name == prefs.getString("quality", null) } ?: Quality.HI_RES_LOSSLESS
        set(value) = prefs.edit().putString("quality", value.name).apply()
}

enum class Quality(val label: String) {
    LOW("AAC 96 kbps"),
    HIGH("AAC 320 kbps"),
    LOSSLESS("FLAC calidad CD (16/44,1)"),
    HI_RES_LOSSLESS("FLAC Hi-Res (hasta 24/192)"),
}
