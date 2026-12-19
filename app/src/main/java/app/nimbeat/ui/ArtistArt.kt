package app.nimbeat.ui

import app.nimbeat.R

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.Library
import app.nimbeat.library.db.ArtistRow

/** Respaldo cuando no hay imagen elegida ni de internet (D-129): el último álbum o un mosaico de 2 o 4. */
enum class ArtistFallback(@androidx.annotation.StringRes private val labelId: Int, val count: Int) {
    LAST(R.string.af_last_album, 1), MOSAIC2(R.string.af_mosaic2, 2), MOSAIC4(R.string.af_mosaic4, 4);

    val label: String get() = str(labelId)
}

/** Lo que hace falta para dibujar la imagen de cualquier artista: portadas por artista, internet activo y el respaldo. */
class ArtistArt(val covers: Map<Long, List<String>>, val web: Boolean, val fallback: ArtistFallback)

val LocalArtistArt = compositionLocalOf { ArtistArt(emptyMap(), false, ArtistFallback.MOSAIC4) }

@Composable
fun rememberArtistArt(library: Library, ui: UiSettings): ArtistArt {
    val rows by remember { library.dao.artistCovers() }.collectAsState(emptyList())
    val web by library.artistWeb.collectAsState()
    val covers = remember(rows) { rows.groupBy({ it.artistId }, { it.artPath }).mapValues { (_, v) -> v.distinct() } }
    return remember(covers, web, ui.artistFallback) { ArtistArt(covers, web, ui.artistFallback) }
}

/**
 * Imagen redonda de un artista (D-129). Orden: lo elegido a mano (foto o álbum), internet si está activo y, si no,
 * el último álbum o el mosaico; sin portadas, la inicial.
 */
@Composable
fun ArtistAvatar(a: ArtistRow, size: Dp, modifier: Modifier = Modifier) {
    val art = LocalArtistArt.current
    val single = a.userPath ?: a.userAlbumArt ?: a.webPath?.takeIf { art.web }
    val covers = art.covers[a.id].orEmpty()
    val px = if (size > 80.dp) 600 else 200
    Box(modifier.size(size).clip(CircleShape).background(Nb.surface2), contentAlignment = Alignment.Center) {
        when {
            single != null -> ArtImage(single, Modifier.fillMaxSize(), corner = 0.dp, px = px)
            covers.isEmpty() -> Text(a.name.take(1).uppercase(), fontWeight = FontWeight.ExtraBold, color = Nb.accent, fontSize = (size.value * .4f).sp)
            art.fallback == ArtistFallback.LAST || covers.size == 1 -> ArtImage(covers[0], Modifier.fillMaxSize(), corner = 0.dp, px = px)
            art.fallback == ArtistFallback.MOSAIC2 || covers.size < 4 -> Row(Modifier.fillMaxSize()) {
                covers.take(2).forEach { ArtImage(it, Modifier.weight(1f).fillMaxHeight(), corner = 0.dp, px = px / 2) }
            }
            else -> Column(Modifier.fillMaxSize()) {
                covers.take(4).chunked(2).forEach { pair ->
                    Row(Modifier.weight(1f).fillMaxWidth()) { pair.forEach { ArtImage(it, Modifier.weight(1f).fillMaxHeight(), corner = 0.dp, px = px / 2) } }
                }
            }
        }
    }
}
