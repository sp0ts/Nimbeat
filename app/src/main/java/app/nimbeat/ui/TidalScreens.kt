package app.nimbeat.ui

import app.nimbeat.R

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.Library
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.tidal.TAlbum
import app.nimbeat.library.tidal.TArtist
import app.nimbeat.library.tidal.TMix
import app.nimbeat.library.tidal.TSearch
import app.nimbeat.library.tidal.TTrack
import app.nimbeat.library.tidal.TidalException
import app.nimbeat.library.tidal.TidalState
import app.nimbeat.player.Player
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Tidal en la biblioteca, el catálogo y Buscar (D-132), según la ronda 3 de la maqueta de Tidal.

/** Cómo entran a la cola unas canciones del catálogo. */
enum class QueueMode { PLAY, SHUFFLE, NEXT, QUEUE }

/**
 * Canciones del catálogo listas para el reproductor. Si una ya está en tu biblioteca (en Tidal o en otra fuente) entra
 * como canción de la biblioteca, con la copia que corresponda (D-53); si no, por streaming desde Tidal.
 */
internal suspend fun tidalPlayerTracks(library: Library, list: List<TTrack>): List<Player.Track> = withContext(Dispatchers.IO) {
    val tidal = library.tidal
    val locals = list.map { runCatching { tidal.localTrackOf(it) }.getOrNull() }
    val byId = library.playablesOf(locals.filterNotNull().distinct()).associateBy { it.trackId }
    val covers = HashMap<String?, String?>()
    list.mapIndexedNotNull { i, t ->
        locals[i]?.let(byId::get)?.let(::trackOf) ?: run {
            val uri = tidal.uriOf(t.id)
            if (!t.streamable || uri == null) null
            else Player.Track(Uri.parse(uri), t.title, TIDAL_FOLDER, Player.TrackMeta(t.title, t.artist, t.album, null),
                covers.getOrPut(t.coverUrl) { tidal.image(t.coverUrl) })
        }
    }
}

/** La "carpeta" de una canción de Tidal que suena sin estar en la biblioteca: Reproduciendo la reconoce por esto. */
internal const val TIDAL_FOLDER = "Tidal"

/** Una imagen de Tidal como archivo local (las pantallas dibujan archivos). */
@Composable
internal fun rememberTidalImage(library: Library, url: String?): String? =
    produceState<String?>(null, url) { value = library.tidal.image(url) }.value

/** Sello de calidad de algo del catálogo (Tidal solo dice el nivel; la resolución exacta se sabe al reproducir). */
internal fun tidalQuality(quality: String, hiRes: Boolean): Quality = when {
    hiRes -> Quality(Quality.Tier.HIRES, "FLAC", "24 bit")
    quality == "HIGH" || quality == "LOW" -> Quality(Quality.Tier.LOSSY, "AAC", "320k")
    else -> Quality(Quality.Tier.CD, "FLAC", "16/44,1")
}

private fun minutes(sec: Int) = if (sec >= 3600) "${sec / 3600} h ${sec % 3600 / 60} min" else "${(sec + 30) / 60} min"
private fun mmss(sec: Int) = "%d:%02d".format(sec / 60, sec % 60)

/** Aviso breve al tocar un corazón, Seguir o Agregar. */
@Composable
internal fun rememberNotice(): (String) -> Unit {
    val context = LocalContext.current
    // Siempre en el hilo principal: también se llama al terminar trabajos en segundo plano (agregar a la biblioteca).
    return remember(context) {
        val main = android.os.Handler(android.os.Looper.getMainLooper());
        val show: (String) -> Unit = { text -> main.post { Toast.makeText(context, text, Toast.LENGTH_SHORT).show() } }
        show
    }
}

/** Texto de un error del catálogo, en palabras del usuario. */
internal fun tidalError(e: Throwable): String = when {
    e is TidalException && e.offline -> "Sin conexión: el catálogo de Tidal necesita internet."
    e is TidalException && e.expired -> "La sesión de Tidal caducó. Vuelve a conectar la cuenta en Ajustes › Fuentes y cuentas."
    else -> e.message ?: "No se pudo leer Tidal."
}

/** "Sincronizado hace 2 min", "Sincronizando…". */
internal fun syncLabel(s: TidalState): String = when {
    s.syncing -> "Sincronizando con tu cuenta…"
    s.lastSyncAt == 0L -> "Todavía sin sincronizar"
    else -> {
        val min = ((System.currentTimeMillis() - s.lastSyncAt) / 60_000).toInt()
        "Sincronizado " + when {
            min < 1 -> "recién"
            min < 60 -> "hace $min min"
            min < 48 * 60 -> "hace ${min / 60} h"
            else -> "hace ${min / 1440} días"
        }
    }
}

// ---------------------------------------------------------------- Biblioteca › Tidal

/** Tarjeta de Tidal en la Biblioteca: qué entra desde tu cuenta y cuándo se sincronizó. */
@Composable
internal fun TidalLibraryCard(library: Library, catalog: Boolean, onCatalog: (Boolean) -> Unit, onSettings: () -> Unit) {
    val s by library.tidal.state.collectAsState()
    NbCard(spacing = 8.dp, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Nb.tidal.copy(alpha = .14f)), contentAlignment = Alignment.Center) {
                Icon(LineIcons.Tidal, null, tint = Nb.tidal, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f)) {
                Text("Tidal", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
                Text(syncLabel(s), fontSize = 12.sp, color = if (s.error != null) Nb.warn else Nb.soft)
            }
            TextAction("Ajustes", onSettings)
        }
        Text(
            listOf(qty(R.plurals.tidal_liked_songs, s.tracks, thousands(s.tracks)), qty(R.plurals.albums, s.albums, thousands(s.albums)),
                qty(R.plurals.tidal_followed_artists, s.artists, thousands(s.artists)), qty(R.plurals.playlists_count, s.playlists, thousands(s.playlists))).joinToString(" · "),
            fontSize = 12.sp, lineHeight = 17.sp, color = Nb.muted,
        )
        s.error?.let { Text(it, fontSize = 12.sp, lineHeight = 17.sp, color = Nb.warn) }
        Segmented(listOf("En tu biblioteca", "Catálogo de Tidal"), if (catalog) 1 else 0, { onCatalog(it == 1) })
    }
}

/** Lo que muestra el catálogo: mixes para ti y novedades de los artistas que sigues. */
internal class TidalCatalogData(val mixes: List<TMix>, val releases: List<TAlbum>, val error: String?, val loading: Boolean)

@Composable
internal fun rememberTidalCatalog(library: Library, enabled: Boolean): TidalCatalogData {
    val favorites by library.tidal.favorites.collectAsState()
    return produceState(TidalCatalogData(emptyList(), emptyList(), null, true), enabled, favorites.artists.size) {
        if (!enabled) return@produceState
        value = try {
            TidalCatalogData(runCatching { library.tidal.mixes() }.getOrDefault(emptyList()), library.tidal.newReleases(), null, false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TidalCatalogData(emptyList(), emptyList(), tidalError(e), false)
        }
    }.value
}

/** El catálogo dentro de la grilla de la Biblioteca. */
internal fun LazyGridScope.tidalCatalog(library: Library, data: TidalCatalogData, actions: SongActions) {
    val full = { content: @Composable () -> Unit -> item(span = { GridItemSpan(maxLineSpan) }) { content() } }
    full {
        Text("Lo que agregues con + queda en tu biblioteca y como favorito en tu cuenta de Tidal.",
            fontSize = 12.sp, lineHeight = 17.sp, color = Nb.muted, modifier = Modifier.padding(horizontal = 4.dp))
    }
    data.error?.let { full { Banner(it) }; return }
    if (data.loading) { full { ThinProgress(null, color = Nb.tidal) }; return }
    if (data.mixes.isNotEmpty()) {
        full { SectionLabel("Para ti", Modifier.padding(top = 0.dp)) }
        full {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(data.mixes, key = { it.id }) { m -> MixTile(library, m) { actions.open(Page.TidalMix(m.id, m.title)) } }
            }
        }
    }
    full { SectionLabel("Novedades de artistas que sigues", Modifier.padding(top = 4.dp)) }
    if (data.releases.isEmpty()) full {
        Text("Sigue artistas en Tidal (o con Seguir en Buscar) y sus lanzamientos de los últimos 6 meses aparecen aquí.",
            fontSize = 13.sp, lineHeight = 18.sp, color = Nb.soft, modifier = Modifier.padding(horizontal = 4.dp))
    }
    items(data.releases, key = { "tr${it.id}" }) { a -> CatalogAlbumTile(library, a) { actions.open(Page.TidalAlbum(a.id, a.title)) } }
}

@Composable
private fun MixTile(library: Library, m: TMix, onClick: () -> Unit) {
    Column(Modifier.width(140.dp).clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ArtImage(rememberTidalImage(library, m.imageUrl), Modifier.fillMaxWidth().aspectRatio(1f))
        Text(m.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(m.subTitle, fontSize = 12.sp, color = Nb.muted, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
    }
}

/** Un álbum del catálogo, con + para agregarlo a la biblioteca (y a tus favoritos de Tidal). */
@Composable
internal fun CatalogAlbumTile(library: Library, a: TAlbum, onClick: () -> Unit) {
    val keep = rememberAlbumKeep(library, a)
    Column(Modifier.clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp))) {
            ArtImage(rememberTidalImage(library, a.coverUrl), Modifier.matchParentSize())
            CoverBadges(tidalQuality(a.quality, a.hiRes))
            AddBubble(keep.added, Modifier.align(Alignment.TopEnd).padding(6.dp)) { keep.toggle(null) }
        }
        Text(a.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SourceMark(SourceKind.TIDAL)
            Text(a.artist + (a.year?.let { " · $it" } ?: ""), color = Nb.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Agregar un álbum del catálogo a la biblioteca **sin** me gusta (D-143). Está "en la biblioteca" si se agregó así o
 * si tiene me gusta en Tidal; quitarlo solo deshace lo agregado aquí (el me gusta se quita con el corazón).
 */
internal class AlbumKeep(val added: Boolean, val liked: Boolean, val toggle: (tracks: List<TTrack>?) -> Unit)

@Composable
internal fun rememberAlbumKeep(library: Library, a: TAlbum): AlbumKeep {
    val favorites by library.tidal.favorites.collectAsState()
    val kept by library.tidal.kept.collectAsState()
    val notice = rememberNotice()
    val scope = rememberCoroutineScope()
    val liked = a.id in favorites.albums
    val mine = a.id in kept.albums
    return AlbumKeep(liked || mine, liked) { tracks ->
        scope.launch {
            when {
                mine -> { library.tidal.unkeep(albumIds = listOf(a.id)); notice(if (liked) "Sigue en tu biblioteca por el me gusta de Tidal." else "Quitado de tu biblioteca.") }
                liked -> notice("Está en tu biblioteca por el me gusta de Tidal: quítalo con el corazón.")
                else -> runCatching { library.tidal.keepAlbum(a, tracks) }
                    .onSuccess { notice("Agregado a tu biblioteca. No se marcó me gusta en Tidal.") }
                    .onFailure { notice(tidalError(it)) }
            }
        }
    }
}

/** El + (o ✓) redondo sobre una portada del catálogo. */
@Composable
private fun AddBubble(added: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val label = if (added) "Quitar de tu biblioteca" else "Agregar a tu biblioteca"
    Box(
        modifier.size(32.dp).clip(CircleShape).background(if (added) Nb.accent else Nb.bg.copy(alpha = 0.78f))
            .border(1.dp, if (added) Nb.accent else Nb.tidal.copy(alpha = 0.5f), CircleShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(if (added) LineIcons.Check else LineIcons.Plus, null, tint = if (added) Nb.onAccent else Nb.text, modifier = Modifier.size(16.dp)) }
}

// ---------------------------------------------------------------- canciones del catálogo

/** Corazón de una canción del catálogo: me gusta aquí y en Tidal. */
@Composable
internal fun TidalHeart(library: Library, t: TTrack) {
    val favorites by library.tidal.favorites.collectAsState()
    val on = t.id in favorites.tracks
    val notice = rememberNotice()
    val label = if (on) "Quitar me gusta" else "Me gusta"
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label) {
            library.tidal.favoriteTrack(t, !on)
            notice(if (on) "Quitado de tu biblioteca y de tus favoritos de Tidal." else "Agregado a tu biblioteca y a tus favoritos de Tidal.")
        }.semantics { contentDescription = label; stateDescription = if (on) "Con me gusta" else "Sin me gusta" },
        contentAlignment = Alignment.Center,
    ) { Icon(if (on) HeartFilled else LineIcons.Heart, null, tint = if (on) Like else Nb.muted, modifier = Modifier.size(20.dp)) }
}

/** + / ✓ de una canción del catálogo: agregarla a la biblioteca sin me gusta (D-143). */
@Composable
internal fun TidalKeepButton(library: Library, t: TTrack) {
    val favorites by library.tidal.favorites.collectAsState()
    val kept by library.tidal.kept.collectAsState()
    val notice = rememberNotice()
    val scope = rememberCoroutineScope()
    val mine = t.id in kept.tracks
    val other = t.id in favorites.tracks || t.albumId in favorites.albums || t.albumId in kept.albums
    val added = mine || other
    val label = if (added) "En tu biblioteca" else "Agregar a la biblioteca"
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label) {
            scope.launch {
                when {
                    mine -> { library.tidal.unkeep(trackIds = listOf(t.id)); notice(if (other) "Sigue en tu biblioteca por su me gusta o su álbum." else "Quitada de tu biblioteca.") }
                    other -> notice("Ya está en tu biblioteca (por su me gusta o su álbum).")
                    else -> { library.tidal.keepTracks(listOf(t)); notice("Agregada a tu biblioteca. No se marcó me gusta en Tidal.") }
                }
            }
        }.semantics { contentDescription = label; stateDescription = if (added) "En tu biblioteca" else "No está en tu biblioteca" },
        contentAlignment = Alignment.Center,
    ) { Icon(if (added) LineIcons.Check else LineIcons.Plus, null, tint = if (added) Nb.good else Nb.muted, modifier = Modifier.size(19.dp)) }
}

/** Una canción del catálogo: número o portada, título, artista, calidad, agregar, corazón. */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal fun TidalTrackLine(library: Library, t: TTrack, number: Int?, cover: Boolean, onClick: () -> Unit) {
    val dim = !t.streamable
    // La información se lee antes de abrir el diálogo (si está en la biblioteca, sus copias; si no, lo que dice Tidal).
    var info by remember { mutableStateOf<Pair<TTrack, app.nimbeat.library.SongDetails?>?>(null) }
    val infoScope = rememberCoroutineScope()
    info?.let { (track, d) -> TidalTrackInfoDialog(track, d) { info = null } }
    Row(
        // Mantener presionada: su información (D-144), aunque no esté disponible para reproducir.
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .combinedClickable(onClick = { if (!dim) onClick() }, onLongClickLabel = "Ver información",
                onLongClick = { infoScope.launch(kotlinx.coroutines.Dispatchers.Main) { info = t to library.tidal.localTrackOf(t)?.let { library.songDetails(it) } } })
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (cover) ArtImage(rememberTidalImage(library, t.coverUrl), Modifier.size(44.dp), corner = 8.dp, px = 120)
        else Text(number?.toString().orEmpty(), fontFamily = Mono, fontSize = 12.sp, color = Nb.muted, modifier = Modifier.width(28.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (dim) Nb.muted else Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SourceMark(SourceKind.TIDAL)
                Text(if (dim) "No disponible en tu país" else t.artists.joinToString(", ") + if (cover) " · ${t.album}" else "",
                    fontSize = 12.sp, color = Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (t.hiRes) QualityTag(tidalQuality(t.quality, true), 18.dp)
        Text(mmss(t.durationSec), fontFamily = Mono, fontSize = 11.sp, color = Nb.muted, modifier = Modifier.padding(start = 8.dp))
        if (!dim) TidalKeepButton(library, t)
        TidalHeart(library, t)
    }
}

/** Reproducir, Aleatorio y Agregar a playlist para unas canciones del catálogo. */
@Composable
private fun CatalogActions(library: Library, tracks: List<TTrack>, actions: SongActions, keepAll: Boolean = true) {
    val scope = rememberCoroutineScope()
    val notice = rememberNotice()
    val any = tracks.any { it.streamable }
    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            PillButton("Reproducir", TransportIcons.Play, { actions.playTidal(tracks, 0, QueueMode.PLAY) }, enabled = any)
            PillButton("Aleatorio", LineIcons.Shuffle, { actions.playTidal(tracks, 0, QueueMode.SHUFFLE) }, filled = false, enabled = any)
        }
        // D-147: en qué calidad suena (y se descarga) lo del catálogo.
        TidalQualityChip(library, Modifier.padding(top = 4.dp))
        Actions {
            TextAction("A la cola", { actions.playTidal(tracks, 0, QueueMode.QUEUE) }, enabled = any)
            // Agregar a una playlist no pone me gusta: las canciones quedan en la biblioteca mientras alguna playlist las use.
            TextAction("Agregar a playlist", { scope.launch { actions.addToPlaylist(library.tidal.pin(tracks.filter { it.streamable })) } }, enabled = any)
        }
        // Todas a la biblioteca, sin me gusta (D-143).
        if (keepAll) Actions {
            TextAction("Agregar todas a la biblioteca", {
                scope.launch { val n = library.tidal.keepTracks(tracks); notice("$n agregadas a tu biblioteca, sin me gusta en Tidal.") }
            }, enabled = any)
        }
    }
}

/** Cargar algo del catálogo con su estado de error. */
private class Loaded<T>(val value: T?, val error: String?)

@Composable
private fun <T> rememberLoad(key: Any, load: suspend () -> T): Loaded<T> =
    produceState(Loaded<T>(null, null), key) {
        value = try { Loaded(load(), null) } catch (e: CancellationException) { throw e } catch (e: Exception) { Loaded(null, tidalError(e)) }
    }.value

/** Cabecera de una página del catálogo: portada, etiqueta, título y datos. */
@Composable
private fun CatalogHeader(library: Library, image: String?, kicker: String, title: String, sub: String, round: Boolean = false, onBack: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        IconTap(LineIcons.Back, "Volver", onBack)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val size: Dp = 220.dp
            ArtImage(rememberTidalImage(library, image), Modifier.size(size).then(if (round) Modifier.clip(CircleShape) else Modifier),
                corner = if (round) size / 2 else 14.dp, px = 600)
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SourceMark(SourceKind.TIDAL)
            Text(kicker, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Nb.muted)
        }
        Text(title, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, lineHeight = 28.sp)
        if (sub.isNotEmpty()) Text(sub, fontSize = 13.sp, color = Nb.soft)
    }
}

// ---------------------------------------------------------------- páginas

/** Un álbum del catálogo de Tidal (ronda 3: "Álbum del catálogo de Tidal"). */
@Composable
internal fun TidalAlbumPage(library: Library, page: Page.TidalAlbum, actions: SongActions, back: () -> Unit) {
    val loaded = rememberLoad(page.id) { library.tidal.album(page.id) to library.tidal.albumTracks(page.id) }
    val notice = rememberNotice()
    val (album, tracks) = loaded.value ?: (null to emptyList())
    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp)) {
        item {
            CatalogHeader(library, album?.coverUrl, "Álbum del catálogo de Tidal", album?.title ?: page.title,
                album?.let { a -> listOfNotNull(a.artist, a.year?.toString(), qty(R.plurals.songs, a.tracks, thousands(a.tracks)), minutes(a.durationSec)).joinToString(" · ") }.orEmpty(),
                onBack = back)
        }
        loaded.error?.let { item { Spacer(Modifier.height(12.dp)); Banner(it) }; return@LazyColumn }
        if (album == null) { item { Spacer(Modifier.height(16.dp)); ThinProgress(null, color = Nb.tidal) }; return@LazyColumn }
        item {
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QualityTag(tidalQuality(album.quality, album.hiRes))
                    if (album.explicit) MonoPill("E")
                }
                val keep = rememberAlbumKeep(library, album)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LibraryToggle(keep.added) { keep.toggle(tracks) }
                    // Me gusta del álbum en Tidal, aparte (D-143).
                    val label = if (keep.liked) "Quitar me gusta del álbum" else "Me gusta al álbum en Tidal"
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).border(1.dp, Nb.line, CircleShape).clickable(role = Role.Button, onClickLabel = label) {
                            library.tidal.favoriteAlbum(album, !keep.liked)
                            notice(if (keep.liked) "Quitado de tus favoritos de Tidal." else "Agregado a tu biblioteca y a tus favoritos de Tidal.")
                        }.semantics { contentDescription = label },
                        contentAlignment = Alignment.Center,
                    ) { Icon(if (keep.liked) HeartFilled else LineIcons.Heart, null, tint = if (keep.liked) Like else Nb.muted, modifier = Modifier.size(20.dp)) }
                }
                Text(when {
                    keep.liked -> "En tu biblioteca y en tus álbumes favoritos de Tidal."
                    keep.added -> "En tu biblioteca. En Tidal no se marcó nada."
                    else -> "Se agrega solo a Nimbeat. El corazón además lo marca en tus favoritos de Tidal."
                }, fontSize = 12.sp, color = if (keep.added) Nb.good else Nb.muted)
                CatalogActions(library, tracks, actions, keepAll = false)
            }
        }
        val discs = tracks.map { it.disc }.distinct().size > 1
        tracks.forEachIndexed { i, t ->
            if (discs && (i == 0 || tracks[i - 1].disc != t.disc)) item(key = "d${t.disc}") { SectionLabel("Disco ${t.disc}") }
            item(key = t.id) { TidalTrackLine(library, t, t.number, cover = false) { actions.playTidal(tracks, i, QueueMode.PLAY) } }
        }
    }
}

/** "Agregar a la biblioteca" ↔ "En tu biblioteca". */
@Composable
private fun LibraryToggle(added: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier.heightIn(min = 44.dp).clip(shape).background(if (added) Nb.good.copy(alpha = 0.14f) else Nb.accent)
            .then(if (added) Modifier.border(1.dp, Nb.good.copy(alpha = 0.6f), shape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp)
            .semantics { stateDescription = if (added) "En tu biblioteca" else "No está en tu biblioteca" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(if (added) LineIcons.Check else LineIcons.Plus, null, tint = if (added) Nb.good else Nb.onAccent, modifier = Modifier.size(18.dp))
        Text(if (added) "En tu biblioteca" else "Agregar a la biblioteca", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
            color = if (added) Nb.good else Nb.onAccent)
    }
}

/** Un artista del catálogo: Seguir, lo más escuchado y su discografía. */
@Composable
internal fun TidalArtistPage(library: Library, page: Page.TidalArtist, actions: SongActions, back: () -> Unit) {
    val loaded = rememberLoad(page.id) {
        Triple(library.tidal.artist(page.id), library.tidal.artistTopTracks(page.id), library.tidal.artistAlbums(page.id))
    }
    val (artist, top, albums) = loaded.value ?: Triple(null, emptyList(), emptyList())
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp), modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val full = { key: String, content: @Composable () -> Unit -> item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() } }
        full("head") { CatalogHeader(library, artist?.imageUrl, "Artista en Tidal", artist?.name ?: page.name, "", round = true, onBack = back) }
        loaded.error?.let { e -> full("err") { Banner(e) }; return@LazyVerticalGrid }
        if (artist == null) { full("load") { ThinProgress(null, color = Nb.tidal) }; return@LazyVerticalGrid }
        full("follow") { FollowButton(library, artist) }
        if (top.isNotEmpty()) {
            full("topL") { SectionLabel("Lo más escuchado") }
            full("topA") { CatalogActions(library, top, actions) }
            top.take(10).forEachIndexed { i, t -> full("t${t.id}") { TidalTrackLine(library, t, null, cover = true) { actions.playTidal(top, i, QueueMode.PLAY) } } }
        }
        val (main, other) = albums.partition { it.type == "ALBUM" }
        if (main.isNotEmpty()) {
            full("alL") { SectionLabel("Álbumes") }
            items(main, key = { "a${it.id}" }) { a -> CatalogAlbumTile(library, a) { actions.open(Page.TidalAlbum(a.id, a.title)) } }
        }
        if (other.isNotEmpty()) {
            full("epL") { SectionLabel("EP y sencillos") }
            items(other, key = { "e${it.id}" }) { a -> CatalogAlbumTile(library, a) { actions.open(Page.TidalAlbum(a.id, a.title)) } }
        }
    }
}

/** Seguir ↔ Siguiendo, también en Tidal. */
@Composable
internal fun FollowButton(library: Library, a: TArtist, compact: Boolean = false) {
    val favorites by library.tidal.favorites.collectAsState()
    val on = a.id in favorites.artists
    val notice = rememberNotice()
    val shape = RoundedCornerShape(20.dp)
    Text(
        if (on) "Siguiendo" else "Seguir", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = if (on) Nb.text else Nb.onAccent,
        modifier = Modifier.clip(shape).background(if (on) Nb.selected else Nb.accent, shape)
            .clickable(role = Role.Button) {
                library.tidal.follow(a, !on)
                notice(if (on) "Dejaste de seguir a ${a.name}, también en Tidal." else "Ahora sigues a ${a.name}, también en Tidal.")
            }
            .semantics { stateDescription = if (on) "Lo sigues" else "No lo sigues" }
            .padding(horizontal = if (compact) 12.dp else 18.dp, vertical = if (compact) 6.dp else 10.dp),
    )
}

/** Un mix de Tidal ("Mix diario 1", "Descubrir"…). */
@Composable
internal fun TidalMixPage(library: Library, page: Page.TidalMix, actions: SongActions, back: () -> Unit) {
    val loaded = rememberLoad(page.id) { library.tidal.mixTracks(page.id) }
    val tracks = loaded.value.orEmpty()
    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                IconTap(LineIcons.Back, "Volver", back)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SourceMark(SourceKind.TIDAL)
                    Text("Mix de Tidal para ti", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Nb.muted)
                }
                Text(page.title, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
                if (tracks.isNotEmpty()) Text(qty(R.plurals.songs, tracks.size, thousands(tracks.size)) + " · " + minutes(tracks.sumOf { it.durationSec }), fontSize = 13.sp, color = Nb.soft)
            }
        }
        loaded.error?.let { item { Spacer(Modifier.height(12.dp)); Banner(it) }; return@LazyColumn }
        if (loaded.value == null) { item { Spacer(Modifier.height(16.dp)); ThinProgress(null, color = Nb.tidal) }; return@LazyColumn }
        item { CatalogActions(library, tracks, actions) }
        tracks.forEachIndexed { i, t -> item(key = t.id) { TidalTrackLine(library, t, null, cover = true) { actions.playTidal(tracks, i, QueueMode.PLAY) } } }
    }
}

// ---------------------------------------------------------------- Buscar

/** Resultados del catálogo de Tidal en Buscar ("EN EL CATÁLOGO DE TIDAL"). Espera a que se deje de escribir. */
@Composable
internal fun rememberTidalSearch(library: Library, query: String, enabled: Boolean): Loaded2 =
    produceState(Loaded2(null, null, false), query, enabled) {
        if (!enabled || query.trim().length < 2) { value = Loaded2(null, null, false); return@produceState }
        // Al volver a Buscar con Atrás, la misma búsqueda aparece al instante (y la lista queda donde estaba).
        lastTidalSearch?.takeIf { it.first == query.trim() }?.let { value = Loaded2(it.second, null, false); return@produceState }
        value = Loaded2(value.result, null, true)
        delay(450)
        value = try {
            Loaded2(library.tidal.search(query.trim()).also { lastTidalSearch = query.trim() to it }, null, false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Loaded2(null, tidalError(e), false)
        }
    }.value

/** La última búsqueda en el catálogo de Tidal. */
private var lastTidalSearch: Pair<String, TSearch>? = null

internal class Loaded2(val result: TSearch?, val error: String?, val loading: Boolean)

/** Las filas del catálogo dentro de la lista de Buscar. */
internal fun androidx.compose.foundation.lazy.LazyListScope.tidalSearchResults(library: Library, found: Loaded2, actions: SongActions, title: String) {
    item(key = "tdL") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel(title, Modifier.weight(1f))
            TidalQualityChip(library, Modifier.padding(top = 12.dp))
        }
    }
    found.error?.let { item(key = "tdE") { Banner(it) }; return }
    val r = found.result
    if (r == null) { if (found.loading) item(key = "tdP") { ThinProgress(null, color = Nb.tidal) }; return }
    if (r.artists.isEmpty() && r.albums.isEmpty() && r.tracks.isEmpty()) {
        item(key = "tdN") { Text("Nada en el catálogo de Tidal.", fontSize = 13.sp, color = Nb.soft) }
        return
    }
    r.artists.take(3).forEach { a ->
        item(key = "tda${a.id}") {
            Row(Modifier.fillMaxWidth().clickable { actions.open(Page.TidalArtist(a.id, a.name)) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                ArtImage(rememberTidalImage(library, a.imageUrl), Modifier.size(48.dp).clip(CircleShape), corner = 24.dp, px = 120)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(a.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SourceMark(SourceKind.TIDAL)
                        Text("Artista", fontSize = 12.sp, color = Nb.muted)
                    }
                }
                FollowButton(library, a, compact = true)
            }
        }
    }
    if (r.albums.isNotEmpty()) item(key = "tdAl") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 6.dp)) {
            items(r.albums.take(12), key = { it.id }) { a -> Box(Modifier.width(132.dp)) { CatalogAlbumTile(library, a) { actions.open(Page.TidalAlbum(a.id, a.title)) } } }
        }
    }
    r.tracks.take(10).forEachIndexed { i, t ->
        item(key = "tdt${t.id}") { TidalTrackLine(library, t, null, cover = true) { actions.playTidal(r.tracks, i, QueueMode.PLAY) } }
    }
    item(key = "tdNote") {
        Text("+ agrega solo a tu biblioteca de Nimbeat; en Tidal no se marca nada. El corazón además la deja como favorita en tu cuenta de Tidal (quitarlo la saca de los dos lados).",
            fontSize = 12.sp, lineHeight = 17.sp, color = Nb.muted, modifier = Modifier.padding(top = 8.dp))
    }
}
