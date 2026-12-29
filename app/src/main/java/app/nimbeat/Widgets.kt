package app.nimbeat

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.RemoteViews
import app.nimbeat.player.Player

/**
 * Widgets de la pantalla de inicio (D-142): uno chico (4×1) y uno grande (4×2). Muestran lo que suena y tienen
 * Anterior, Reproducir/Pausar y Siguiente. Los botones le hablan al reproductor del proceso; tocar el resto abre la app.
 * Nimbeat los actualiza cuando cambia la canción o la pausa ([Widgets.update], desde [NimbeatApp]).
 */
abstract class NowPlayingWidget(private val layout: Int) : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Widgets.update(context, (context.applicationContext as NimbeatApp).player)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val player = (context.applicationContext as NimbeatApp).player
        when (intent.action) {
            Widgets.PLAY -> if (player.current != null) player.togglePause { "el widget" }
            Widgets.NEXT -> if (player.current != null) player.next()
            Widgets.PREV -> if (player.current != null) player.previous()
            else -> return
        }
        Widgets.update(context, player)
    }

    internal fun views(context: Context, s: Widgets.State): RemoteViews = RemoteViews(context.packageName, layout).apply {
        setTextViewText(R.id.w_title, s.title)
        setTextViewText(R.id.w_artist, s.artist)
        if (layout == R.layout.widget_large) {
            setTextViewText(R.id.w_album, s.album)
            setTextViewText(R.id.w_quality, s.quality)
        }
        if (s.art != null) setImageViewBitmap(R.id.w_cover, s.art) else setImageViewResource(R.id.w_cover, R.drawable.ic_w_note)
        setImageViewResource(R.id.w_play, if (s.playing) R.drawable.ic_w_pause else R.drawable.ic_w_play)
        setContentDescription(R.id.w_play, if (s.playing) "Pausar" else "Reproducir")
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        setOnClickPendingIntent(R.id.w_root, open)
        if (s.empty) {
            // Nada cargado: los botones también abren la app (desde un widget no se puede elegir qué sonar).
            listOf(R.id.w_prev, R.id.w_play, R.id.w_next).forEach { setOnClickPendingIntent(it, open) }
        } else {
            setOnClickPendingIntent(R.id.w_prev, action(context, Widgets.PREV, 1))
            setOnClickPendingIntent(R.id.w_play, action(context, Widgets.PLAY, 2))
            setOnClickPendingIntent(R.id.w_next, action(context, Widgets.NEXT, 3))
        }
    }

    private fun action(context: Context, what: String, code: Int): PendingIntent =
        PendingIntent.getBroadcast(context, code + layout % 1000 * 10, Intent(context, javaClass).setAction(what), PendingIntent.FLAG_IMMUTABLE)
}

class WidgetSmall : NowPlayingWidget(R.layout.widget_small)
class WidgetLarge : NowPlayingWidget(R.layout.widget_large)

object Widgets {
    const val PLAY = "app.nimbeat.widget.PLAY"
    const val NEXT = "app.nimbeat.widget.NEXT"
    const val PREV = "app.nimbeat.widget.PREV"

    data class State(val title: String, val artist: String, val album: String, val quality: String, val playing: Boolean,
                     val art: Bitmap?, val empty: Boolean)

    private var artKey: String? = null
    private var artBitmap: Bitmap? = null

    /** Lo que muestran los widgets ahora. */
    fun state(player: Player): State {
        val t = player.current ?: return State("Nada sonando", "Toca para abrir Nimbeat", "", "", false, null, true)
        val m = player.meta[t.uri] ?: t.tags
        val c = t.info?.copy
        val quality = c?.let {
            listOfNotNull(it.format.takeIf { f -> f.isNotBlank() },
                if (it.sampleRate > 0 && it.bitDepth > 0) "${it.bitDepth}/${khz(it.sampleRate)}" else null).joinToString(" · ")
        } ?: ""
        val key = t.artPath ?: m?.art?.let { "bytes:${t.uri}" }
        if (key != artKey) {
            artKey = key
            artBitmap = runCatching {
                t.artPath?.let { decode(it) } ?: m?.art?.let { b -> decodeBytes(b) }
            }.getOrNull()
        }
        return State(
            m?.title?.ifBlank { null } ?: t.name.substringBeforeLast('.'), m?.artist.orEmpty(), m?.album.orEmpty(), quality,
            player.playing && !player.paused, artBitmap, false,
        )
    }

    fun update(context: Context, player: Player) {
        val s = state(player)
        val manager = AppWidgetManager.getInstance(context) ?: return
        for (w in listOf(WidgetSmall(), WidgetLarge())) {
            val ids = manager.getAppWidgetIds(ComponentName(context, w.javaClass))
            if (ids.isNotEmpty()) runCatching { manager.updateAppWidget(ids, w.views(context, s)) }
        }
    }

    private fun khz(hz: Int) = if (hz % 1000 == 0) "${hz / 1000}" else String.format(app.nimbeat.ui.UiText.locale, "%.1f", hz / 1000.0)

    /** Portada reducida (los widgets tienen un límite de memoria). */
    private fun decode(path: String): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        o.inSampleSize = sample(o.outWidth, o.outHeight)
        o.inJustDecodeBounds = false
        return BitmapFactory.decodeFile(path, o)?.let(::fit)
    }

    private fun decodeBytes(b: ByteArray): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(b, 0, b.size, o)
        o.inSampleSize = sample(o.outWidth, o.outHeight)
        o.inJustDecodeBounds = false
        return BitmapFactory.decodeByteArray(b, 0, b.size, o)?.let(::fit)
    }

    private fun sample(w: Int, h: Int): Int { var s = 1; while (w / (s * 2) >= 320 && h / (s * 2) >= 320) s *= 2; return s }

    private fun fit(b: Bitmap): Bitmap = if (b.width <= 320 && b.height <= 320) b else Bitmap.createScaledBitmap(b, 320, 320 * b.height / b.width.coerceAtLeast(1), true)
}
