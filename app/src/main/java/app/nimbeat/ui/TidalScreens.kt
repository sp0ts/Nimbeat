package app.nimbeat.ui

import app.nimbeat.ui.components.Banner
import app.nimbeat.ui.components.BannerTone
import app.nimbeat.ui.components.CopyDots
import app.nimbeat.ui.components.IconButton44
import app.nimbeat.ui.components.PrimaryButton
import app.nimbeat.ui.components.ScreenHeader
import app.nimbeat.ui.components.SecondaryButton
import app.nimbeat.ui.components.SmallButton
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import app.nimbeat.ui.components.TextLink
import app.nimbeat.ui.components.RowIcon
import app.nimbeat.ui.components.GlassCard
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.lazy.grid.itemsIndexed
import app.nimbeat.R

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import app.nimbeat.ui.components.QualityBadge
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.nimbeat.library.Library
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

/** Aviso breve (`.snack`) al tocar un corazón, Seguir o Agregar. */
@Composable
internal fun rememberNotice(): (String) -> Unit {
    val sheets = LocalSheets.current
    // Siempre en el hilo principal: también se llama al terminar trabajos en segundo plano (agregar a la biblioteca).
    return remember(sheets) {
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        val show: (String) -> Unit = { text -> main.post { sheets.snack = Snack(text) } }
        show
    }
}

/** Texto de un error del catálogo, en palabras del usuario. */
internal fun tidalError(e: Throwable): String = when {
    e is TidalException && e.offline -> str(R.string.td_offline)
    e is TidalException && e.expired -> str(R.string.td_expired)
    else -> e.message ?: str(R.string.td_read_failed)
}

/** "Sincronizado hace 2 min", "Sincronizando…". */
internal fun syncLabel(s: TidalState): String = when {
    s.syncing -> str(R.string.td_syncing)
    s.lastSyncAt == 0L -> str(R.string.td_not_synced)
    else -> {
        val min = ((System.currentTimeMillis() - s.lastSyncAt) / 60_000).toInt()
        str(R.string.td_synced_x, when {
            min < 1 -> str(R.string.td_just_now)
            min < 60 -> str(R.string.td_min_ago, min)
            min < 48 * 60 -> str(R.string.td_h_ago, min / 60)
            else -> qty(R.plurals.days_ago, min / 1440)
        })
    }
}

// ---------------------------------------------------------------- Biblioteca › Tidal

/**
 * Tarjeta de Tidal en la Biblioteca: qué entra desde tu cuenta y cuándo se sincronizó. El catálogo es la pestaña
 * «Catalogue» (D-160).
 */
@Composable
internal fun TidalLibraryCard(library: Library, onSettings: () -> Unit) {
    val s by library.tidal.state.collectAsState()
    GlassCard(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RowIcon(LineIcons.Tidal, tint = Nb.tidal, iconSize = 18.dp)
            Column(Modifier.weight(1f)) {
                Text("Tidal", style = NbType.rowTitle, color = Nb.ink)
                Text(syncLabel(s), style = NbType.secondary, color = if (s.error != null) Nb.warn else Nb.muted)
            }
            TextLink(str(R.string.settings), onSettings)
        }
        Text(
            listOf(qty(R.plurals.tidal_liked_songs, s.tracks, thousands(s.tracks)), qty(R.plurals.albums, s.albums, thousands(s.albums)),
                qty(R.plurals.tidal_followed_artists, s.artists, thousands(s.artists)), qty(R.plurals.playlists_count, s.playlists, thousands(s.playlists))).joinToString(" · "),
            style = NbType.secondary,
        )
        s.error?.let { Text(it, style = NbType.secondary, color = Nb.warn) }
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

/** La pestaña «Catalogue» de la Biblioteca: tus mixes y lo nuevo de los artistas que sigues. */
internal fun LazyGridScope.tidalCatalog(library: Library, data: TidalCatalogData, actions: SongActions, columns: Int) {
    val full = { content: @Composable () -> Unit ->
        item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.padding(top = 12.dp)) { content() } }
    }
    data.error?.let { full { Banner(it, icon = LineIcons.Info) }; return }
    if (data.loading) {
        items(4) { i -> SkeletonTile(Modifier.padding(top = tileTop(i, columns))) }
        return
    }
    full { Text(str(R.string.td_add_note), style = NbType.sub) }
    if (data.mixes.isNotEmpty()) {
        full { Text(str(R.string.td_for_you), style = NbType.section, color = Nb.ink, modifier = Modifier.semantics { heading() }) }
        itemsIndexed(data.mixes, key = { _, m -> m.id }) { i, m ->
            val art = rememberTidalImage(library, m.imageUrl)
            LibraryGridTile(m.title, { actions.open(Page.TidalMix(m.id, m.title, m.imageUrl)) }, Modifier.padding(top = tileTop(i, columns)),
                cover = { ArtImage(art, Modifier.matchParentSize(), corner = 16.dp) }) {
                Text(m.subTitle, style = NbType.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    full { Text(str(R.string.td_new_from_followed), style = NbType.section, color = Nb.ink, modifier = Modifier.semantics { heading() }) }
    if (data.releases.isEmpty()) full { Text(str(R.string.td_follow_hint), style = NbType.sub) }
    itemsIndexed(data.releases, key = { _, a -> "tr${a.id}" }) { i, a ->
        Box(Modifier.padding(top = tileTop(i, columns))) {
            CatalogAlbumTile(library, a) { actions.open(Page.TidalAlbum(a.id, a.title)) }
        }
    }
}

/** Un álbum del catálogo en cuadrícula (`.alb`), con + para agregarlo a la biblioteca. */
@Composable
internal fun CatalogAlbumTile(library: Library, a: TAlbum, onClick: () -> Unit) {
    val keep = rememberAlbumKeep(library, a)
    val quality = tidalQuality(a.quality, a.hiRes)
    LibraryGridTile(a.title, onClick, cover = {
        ArtImage(rememberTidalImage(library, a.coverUrl), Modifier.matchParentSize(), corner = 16.dp)
        quality.tier.label.takeIf { it.isNotBlank() }?.let { QualityBadge(it, Modifier.align(Alignment.BottomStart).padding(8.dp)) }
        AddBubble(keep.added, Modifier.align(Alignment.BottomEnd).padding(8.dp)) { keep.toggle(null) }
    }) {
        Text(a.artist + (a.year?.let { " · $it" } ?: ""), style = NbType.secondary.tabular(), maxLines = 2, overflow = TextOverflow.Ellipsis)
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
                mine -> { library.tidal.unkeep(albumIds = listOf(a.id)); notice(if (liked) str(R.string.td_still_by_like) else str(R.string.td_removed_m)) }
                liked -> notice(str(R.string.td_by_like_heart))
                else -> runCatching { library.tidal.keepAlbum(a, tracks) }
                    .onSuccess { notice(str(R.string.td_added_no_like)) }
                    .onFailure { notice(tidalError(it)) }
            }
        }
    }
}

/** El + (o ✓) redondo sobre una portada del catálogo (`.pbtn`). */
@Composable
private fun AddBubble(added: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val label = if (added) str(R.string.td_remove_from_library) else str(R.string.td_add_to_library)
    Box(
        modifier.size(44.dp).nbShadow(NbShadows.play, CircleShape).clip(CircleShape)
            .background(if (added) Nb.primary else Color.White.copy(alpha = .92f))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(if (added) LineIcons.Check else LineIcons.Plus, null, tint = if (added) Nb.onPrimary else Color(0xFF1B1418), modifier = Modifier.size(20.dp)) }
}

// ---------------------------------------------------------------- canciones del catálogo

/** Corazón de una canción del catálogo: me gusta aquí y en Tidal. */
@Composable
internal fun TidalHeart(library: Library, t: TTrack) {
    val favorites by library.tidal.favorites.collectAsState()
    val on = t.id in favorites.tracks
    val notice = rememberNotice()
    val label = str(if (on) R.string.unlike else R.string.td_like)
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label) {
            library.tidal.favoriteTrack(t, !on)
            notice(if (on) str(R.string.td_removed_both) else str(R.string.td_added_both))
        }.semantics { contentDescription = label; stateDescription = if (on) str(R.string.td_liked_state) else str(R.string.td_not_liked_state) },
        contentAlignment = Alignment.Center,
    ) { Icon(if (on) HeartFilled else LineIcons.Heart, null, tint = if (on) Like else Nb.muted, modifier = Modifier.size(20.dp)) }
}

/** + / ✓ de una canción del catálogo: agregarla a la biblioteca sin me gusta (D-143). */
@Composable
internal fun TidalKeepButton(library: Library, t: TTrack, glass: Boolean = false) {
    val favorites by library.tidal.favorites.collectAsState()
    val kept by library.tidal.kept.collectAsState()
    val notice = rememberNotice()
    val scope = rememberCoroutineScope()
    val mine = t.id in kept.tracks
    val other = t.id in favorites.tracks || t.albumId in favorites.albums || t.albumId in kept.albums
    val added = mine || other
    val label = if (added) str(R.string.td_in_library) else str(R.string.td_add_to_the_library)
    Box(
        Modifier.size(44.dp).clip(CircleShape)
            .then(if (glass) Modifier.background(Nb.glass, CircleShape).border(1.dp, Nb.glassLine, CircleShape) else Modifier)
            .clickable(role = Role.Button, onClickLabel = label) {
            scope.launch {
                when {
                    mine -> { library.tidal.unkeep(trackIds = listOf(t.id)); notice(if (other) str(R.string.td_still_by_like_album) else str(R.string.td_removed_f)) }
                    other -> notice(str(R.string.td_already))
                    else -> { library.tidal.keepTracks(listOf(t)); notice(str(R.string.td_added_no_like_f)) }
                }
            }
        }.semantics { contentDescription = label; stateDescription = if (added) str(R.string.td_in_library) else str(R.string.td_not_in_library) },
        contentAlignment = Alignment.Center,
    ) { Icon(if (added) LineIcons.Check else LineIcons.Plus, null, tint = if (added) Nb.good else if (glass) Nb.ink else Nb.muted,
        modifier = Modifier.size(if (glass) 20.dp else 19.dp)) }
}

/**
 * La información de una canción del catálogo (D-144), en la misma hoja que las demás. Se lee antes de abrirla: si está en
 * la biblioteca, sus copias; si no, lo que dice Tidal. Devuelve la acción que la abre.
 */
@Composable
private fun rememberTidalInfo(library: Library, t: TTrack): () -> Unit {
    val scope = rememberCoroutineScope()
    val sheets = LocalSheets.current
    return {
        scope.launch(Dispatchers.Main) {
            val known = library.tidal.localTrackOf(t)?.let { library.songDetails(it) }
            sheets.show { if (known != null) SongInfoSheet(library, known) else CatalogSongSheet(t) }
        }
    }
}

/** Reproducir, Aleatorio y ⋮ (a la cola, a una playlist y, con [keepAll], todas a la biblioteca) para unas canciones del catálogo. */
@Composable
private fun CatalogActions(library: Library, title: String, tracks: List<TTrack>, actions: SongActions, keepAll: Boolean = true) {
    val scope = rememberCoroutineScope()
    val sheets = LocalSheets.current
    val notice = rememberNotice()
    val any = tracks.any { it.streamable }
    fun openMenu() = sheets.show {
        SheetTitle(title)
        SheetOption(str(R.string.add_to_queue), { sheets.close(); actions.playTidal(tracks, 0, QueueMode.QUEUE) }, LineIcons.Plus)
        // Agregar a una playlist no pone me gusta: las canciones quedan en la biblioteca mientras alguna playlist las use.
        SheetOption(str(R.string.add_to_playlist), {
            sheets.close()
            scope.launch { actions.addToPlaylist(library.tidal.pin(tracks.filter { it.streamable })) }
        }, LineIcons.Library)
        // Todas a la biblioteca, sin me gusta (D-143).
        if (keepAll) SheetOption(str(R.string.td_add_all), {
            sheets.close()
            scope.launch { val n = library.tidal.keepTracks(tracks); notice(str(R.string.td_n_added, n)) }
        }, LineIcons.Download)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PrimaryButton(str(R.string.play), { actions.playTidal(tracks, 0, QueueMode.PLAY) }, enabled = any, icon = TransportIcons.Play, iconSize = 16.dp)
        SecondaryButton(str(R.string.shuffle), { actions.playTidal(tracks, 0, QueueMode.SHUFFLE) }, enabled = any, icon = LineIcons.Shuffle, iconSize = 16.dp)
        IconButton44(LineIcons.More, str(R.string.more_options_x, title), ::openMenu, enabled = any)
    }
}

/** De dónde suena (`.copyl`): Tidal, la calidad del álbum y la elegida para el catálogo (D-147), que se cambia al tocarla. */
@Composable
private fun PlaysFromTidal(library: Library, quality: Quality? = null) {
    val chosen by library.tidal.catalogQualityFlow.collectAsState()
    val sheets = LocalSheets.current
    val shape = RoundedCornerShape(22.dp)
    Row(Modifier.heightIn(min = 44.dp).clip(shape).background(Nb.glass, shape).border(1.dp, Nb.glassLine, shape)
        .clickable(role = Role.Button, onClickLabel = str(R.string.cr_change_x, str(R.string.ts_quality))) { sheets.show { CatalogQualitySheet(library) } }
        .padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CopyDots(listOf(Nb.tidal))
        Text(buildAnnotatedString {
            withStyle(SpanStyle(color = Nb.ink, fontWeight = FontWeight.Bold)) { append("Tidal") }
            quality?.let { append(" · " + it.line()) }
            append(" · " + if (chosen.isEmpty()) str(R.string.cr_by_network) else tidalQualityLabel(chosen))
        }, style = NbType.sub.tabular(), modifier = Modifier.weight(1f, fill = false))
        Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp))
    }
}

/** Cargar algo del catálogo con su estado de error. */
private class Loaded<T>(val value: T?, val error: String?, val offline: Boolean = false)

@Composable
private fun <T> rememberLoad(key: Any, retry: Int, load: suspend () -> T): Loaded<T> =
    produceState(Loaded<T>(null, null), key, retry) {
        if (value.error != null) value = Loaded(null, null)
        value = try { Loaded(load(), null) } catch (e: CancellationException) { throw e } catch (e: Exception) {
            Loaded(null, tidalError(e), offline = e is TidalException && e.offline)
        }
    }.value

/** El catálogo no respondió (`.banner.bad`), con «Retry»: sin conexión lo dice así; si no, el motivo (D-264). */
@Composable
private fun CatalogError(loaded: Loaded<*>, onRetry: () -> Unit) =
    Banner(loaded.error.orEmpty(), title = str(if (loaded.offline) R.string.search_tidal_unreachable else R.string.td_read_failed).trimEnd('.'), tone = BannerTone.Bad,
        icon = LineIcons.Cloud, actionLabel = str(R.string.retry), onAction = onRetry)

// ---------------------------------------------------------------- páginas

/** Un álbum del catálogo de Tidal, como los de la biblioteca (`V.album`). */
@Composable
internal fun TidalAlbumPage(library: Library, page: Page.TidalAlbum, actions: SongActions, back: () -> Unit) {
    var retry by remember { mutableIntStateOf(0) }
    val loaded = rememberLoad(page.id, retry) { library.tidal.album(page.id) to library.tidal.albumTracks(page.id) }
    val (album, tracks) = loaded.value ?: (null to emptyList<TTrack>())
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding()) {
        item(key = "back") { ScreenHeader("", subtitle = str(R.string.td_catalog_album), onBack = back) }
        if (loaded.error != null) { item(key = "error") { CatalogError(loaded) { retry++ } }; return@LazyColumn }
        if (album == null) { item(key = "loading") { AlbumSkeleton() }; return@LazyColumn }
        item(key = "head") {
            val keep = rememberAlbumKeep(library, album)
            val notice = rememberNotice()
            Column(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(220.dp).nbShadow(NbShadows.cover, CoverShape)) {
                    ArtImage(rememberTidalImage(library, album.coverUrl), Modifier.matchParentSize(), corner = 24.dp, px = 600)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(album.title, style = NbType.albumTitle, color = Nb.ink, textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading() }.cssLineBox(NbType.albumTitle))
                    ArtistLink(album.artist, null)
                    Text(listOfNotNull(album.year?.toString(), qty(R.plurals.songs, album.tracks, thousands(album.tracks)), minutes(album.durationSec),
                        if (album.explicit) str(R.string.td_explicit) else null).joinToString(" · "), style = NbType.sub.tabular())
                }
                PlaysFromTidal(library, tidalQuality(album.quality, album.hiRes))
                CatalogActions(library, album.title, tracks, actions, keepAll = false)
                // A la biblioteca sin me gusta y, aparte, el me gusta del álbum en Tidal (D-143).
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val state = if (keep.added) str(R.string.td_in_library) else str(R.string.td_not_in_library)
                        SmallButton(str(if (keep.added) R.string.td_in_library else R.string.td_add_to_the_library), { keep.toggle(tracks) },
                            Modifier.semantics { stateDescription = state }, icon = if (keep.added) LineIcons.Check else LineIcons.Plus, filled = false, iconSize = 16.dp)
                        IconButton44(if (keep.liked) HeartFilled else LineIcons.Heart, str(if (keep.liked) R.string.td_unlike_album else R.string.td_like_album), {
                            library.tidal.favoriteAlbum(album, !keep.liked)
                            notice(str(if (keep.liked) R.string.td_removed_fav else R.string.td_added_both))
                        }, tint = if (keep.liked) Like else Nb.ink)
                    }
                    Text(str(when {
                        keep.liked -> R.string.td_in_lib_and_fav
                        keep.added -> R.string.td_in_lib_only
                        else -> R.string.td_add_only_nimbeat
                    }), style = NbType.sub, textAlign = TextAlign.Center)
                }
            }
        }
        val discs = tracks.map { it.disc }.distinct().size > 1
        tracks.forEachIndexed { i, t ->
            if (discs && (i == 0 || tracks[i - 1].disc != t.disc)) item(key = "d${t.disc}") {
                Text(str(R.string.lib_disc_n, t.disc).uppercase(), style = NbType.overline, color = Nb.muted,
                    modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = if (i == 0) 0.dp else 14.dp, bottom = 4.dp).semantics { heading() })
            }
            item(key = t.id) { CatalogSongRow(library, t, Modifier, number = t.number, albumArtists = album.artists) { actions.playTidal(tracks, i, QueueMode.PLAY) } }
        }
    }
}

/** Un artista del catálogo, como los de la biblioteca (`V.artist`): Seguir, lo más escuchado y su discografía. */
@Composable
internal fun TidalArtistPage(library: Library, page: Page.TidalArtist, actions: SongActions, back: () -> Unit) {
    var retry by remember { mutableIntStateOf(0) }
    val loaded = rememberLoad(page.id, retry) {
        Triple(library.tidal.artist(page.id), library.tidal.artistTopTracks(page.id), library.tidal.artistAlbums(page.id))
    }
    val (artist, top, all) = loaded.value ?: Triple(null, emptyList(), emptyList())
    val (albums, singles) = all.partition { it.type == "ALBUM" }
    val columns = if (LocalConfiguration.current.screenWidthDp >= 700) 4 else 2
    LazyVerticalGrid(GridCells.Fixed(columns), Modifier.fillMaxSize(), contentPadding = screenPadding(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        fun full(key: String, content: @Composable () -> Unit) = item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
        fun tiles(title: String, key: String, list: List<TAlbum>) {
            if (list.isEmpty()) return
            full("$key-title") { GridTitle(title) }
            itemsIndexed(list, key = { _, a -> "$key${a.id}" }) { i, a ->
                Box(Modifier.padding(top = if (i < columns) 10.dp else 14.dp)) { CatalogAlbumTile(library, a) { actions.open(Page.TidalAlbum(a.id, a.title)) } }
            }
        }
        full("back") { ScreenHeader("", subtitle = str(R.string.td_artist_on_tidal), onBack = back) }
        if (loaded.error != null) { full("error") { CatalogError(loaded) { retry++ } }; return@LazyVerticalGrid }
        full("head") {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ArtImage(rememberTidalImage(library, artist?.imageUrl), Modifier.size(150.dp).clip(CircleShape), corner = 75.dp, px = 600)
                Text(artist?.name ?: page.name, style = NbType.screenTitle, color = Nb.ink, textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() }.cssLineBox(NbType.screenTitle))
                if (artist != null) {
                    if (albums.isNotEmpty()) Text(qty(R.plurals.albums, albums.size, thousands(albums.size)), style = NbType.sub.tabular())
                    if (top.isNotEmpty()) CatalogActions(library, artist.name, top, actions)
                    FollowPill(library, artist)
                    PlaysFromTidal(library)
                }
            }
        }
        if (artist == null) {
            full("loading") { SkeletonRows(4, Modifier.padding(top = 18.dp), label = str(R.string.loading)) }
            return@LazyVerticalGrid
        }
        if (top.isNotEmpty()) {
            full("top-title") { GridTitle(str(R.string.td_top)) }
            top.take(10).forEachIndexed { i, t ->
                full("t${t.id}") { CatalogSongRow(library, t, Modifier.padding(top = if (i == 0) 6.dp else 0.dp)) { actions.playTidal(top, i, QueueMode.PLAY) } }
            }
        }
        tiles(str(R.string.albums_title), "a", albums)
        tiles(str(R.string.td_eps), "e", singles)
    }
}

/** Un mix de Tidal ("Mix diario 1", "Descubrir"…), con la cabecera de una playlist (`V.playlist`). */
@Composable
internal fun TidalMixPage(library: Library, page: Page.TidalMix, actions: SongActions, back: () -> Unit) {
    var retry by remember { mutableIntStateOf(0) }
    val loaded = rememberLoad(page.id, retry) { library.tidal.mixTracks(page.id) }
    val tracks = loaded.value.orEmpty()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding()) {
        item(key = "back") { ScreenHeader("", onBack = back) }
        item(key = "head") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ArtImage(rememberTidalImage(library, page.image), Modifier.size(120.dp), corner = 16.dp, px = 300)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(page.title, style = NbType.albumTitle, color = Nb.ink, modifier = Modifier.semantics { heading() }.cssLineBox(NbType.albumTitle))
                    if (tracks.isNotEmpty()) Text(qty(R.plurals.songs, tracks.size, thousands(tracks.size)) + " · " + minutes(tracks.sumOf { it.durationSec }), style = NbType.sub.tabular())
                    Text(str(R.string.td_mix), style = NbType.sub)
                }
            }
        }
        if (loaded.error != null) { item(key = "error") { Box(Modifier.padding(top = 12.dp)) { CatalogError(loaded) { retry++ } } }; return@LazyColumn }
        if (loaded.value == null) { item(key = "loading") { SkeletonRows(6, Modifier.padding(top = 12.dp), label = str(R.string.loading)) }; return@LazyColumn }
        item(key = "actions") {
            Column(Modifier.padding(top = 12.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CatalogActions(library, page.title, tracks, actions)
                PlaysFromTidal(library)
            }
        }
        itemsIndexed(tracks, key = { i, t -> "$i-${t.id}" }) { i, t -> CatalogSongRow(library, t, Modifier) { actions.playTidal(tracks, i, QueueMode.PLAY) } }
    }
}

// ---------------------------------------------------------------- Buscar

/** Resultados del catálogo de Tidal en Search. Espera a que se deje de escribir; [retry] vuelve a pedirlos. */
@Composable
internal fun rememberTidalSearch(library: Library, query: String, enabled: Boolean, retry: Int): Loaded2 =
    produceState(Loaded2(null, null, false, ""), query, enabled, retry) {
        val q = query.trim()
        if (!enabled || q.length < 2) { value = Loaded2(null, null, false, q); return@produceState }
        // Al volver a Buscar con Atrás, la misma búsqueda aparece al instante (y la lista queda donde estaba).
        lastTidalSearch?.takeIf { it.first == q }?.let { value = Loaded2(it.second, null, false, q); return@produceState }
        value = Loaded2(value.result, null, true, q)
        delay(450)
        value = try {
            Loaded2(library.tidal.search(q).also { lastTidalSearch = q to it }, null, false, q)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Loaded2(null, tidalError(e), false, q, offline = e is TidalException && e.offline)
        }
    }.value

/** La última búsqueda en el catálogo de Tidal. */
private var lastTidalSearch: Pair<String, TSearch>? = null

internal class Loaded2(val result: TSearch?, val error: String?, val loading: Boolean, val query: String, val offline: Boolean = false)

/** El aviso de que el catálogo no respondió (`.banner.bad`), con «Retry». Sin conexión lo dice así; si no, el motivo (D-264). */
internal fun androidx.compose.foundation.lazy.LazyListScope.tidalUnreachable(found: Loaded2, onRetry: () -> Unit) {
    item(key = "tdE") {
        Banner(
            stringResource(R.string.search_library_only), Modifier.padding(top = 10.dp),
            title = if (found.offline) stringResource(R.string.search_tidal_unreachable) else found.error,
            tone = BannerTone.Bad, icon = LineIcons.Cloud,
            actionLabel = stringResource(R.string.retry), onAction = onRetry,
        )
    }
}

/** Las filas del catálogo dentro de la lista de Search («From the Tidal catalogue»). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
internal fun androidx.compose.foundation.lazy.LazyListScope.tidalSearchResults(library: Library, found: Loaded2, pending: Boolean, actions: SongActions) {
    item(key = "tdL") {
        // La calidad del catálogo (D-147) va a la derecha del título, o debajo si no entra.
        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionTitle(stringResource(R.string.search_tidal_catalog), Modifier.align(Alignment.CenterVertically))
            TidalQualityChip(library, Modifier.align(Alignment.CenterVertically))
        }
    }
    val r = found.result
    if (r == null) { if (pending) item(key = "tdP") { SkeletonRows(3, Modifier.padding(top = 10.dp)) }; return }
    if (r.artists.isEmpty() && r.albums.isEmpty() && r.tracks.isEmpty()) {
        item(key = "tdN") { Text(str(R.string.td_nothing), style = NbType.sub, modifier = Modifier.padding(top = 10.dp)) }
        return
    }
    val artists = r.artists.take(3)
    val albums = r.albums.take(12)
    fun first(index: Int) = Modifier.padding(top = if (index == 0) 10.dp else 0.dp)
    artists.forEachIndexed { i, a ->
        item(key = "tda${a.id}") {
            SearchRow(a.name, stringResource(R.string.search_kind_artist), first(i),
                leading = { ArtImage(rememberTidalImage(library, a.imageUrl), Modifier.size(48.dp).clip(CircleShape), corner = 24.dp, px = 120) },
                trailing = { FollowPill(library, a) }) { actions.open(Page.TidalArtist(a.id, a.name)) }
        }
    }
    albums.forEachIndexed { i, a ->
        item(key = "tdal${a.id}") { CatalogAlbumRow(library, a, first(i + artists.size)) { actions.open(Page.TidalAlbum(a.id, a.title)) } }
    }
    r.tracks.take(10).forEachIndexed { i, t ->
        item(key = "tdt${t.id}") {
            CatalogSongRow(library, t, first(i + artists.size + albums.size)) { actions.playTidal(r.tracks, i, QueueMode.PLAY) }
        }
    }
    item(key = "tdNote") {
        Text(str(R.string.td_search_note), style = NbType.secondary, modifier = Modifier.padding(top = 10.dp))
    }
}

/** Seguir en la fila de un artista del catálogo (`.btn.sm`). */
@Composable
private fun FollowPill(library: Library, a: TArtist) {
    val favorites by library.tidal.favorites.collectAsState()
    val on = a.id in favorites.artists
    val notice = rememberNotice()
    val state = if (on) str(R.string.td_you_follow) else str(R.string.td_not_following)
    SmallButton(if (on) str(R.string.td_following) else str(R.string.follow), {
        library.tidal.follow(a, !on)
        notice(if (on) str(R.string.td_unfollowed_x, a.name) else str(R.string.td_followed_x, a.name))
    }, Modifier.semantics { stateDescription = state }, filled = !on)
}

/** Un álbum del catálogo en Search: portada de 48, «artista · año · calidad» y + (`.ib`). */
@Composable
private fun CatalogAlbumRow(library: Library, a: TAlbum, modifier: Modifier, onClick: () -> Unit) {
    val keep = rememberAlbumKeep(library, a)
    val quality = tidalQuality(a.quality, a.hiRes)
    val detail = if (quality.tier == Quality.Tier.LOSSY) quality.format else quality.detail.replace(",", ".")
    SearchRow(a.title, listOfNotNull(a.artist.takeIf { it.isNotBlank() }, a.year?.toString(), detail).joinToString(" · "), modifier,
        leading = { ArtImage(rememberTidalImage(library, a.coverUrl), Modifier.size(48.dp), corner = 12.dp, px = 200) },
        trailing = {
            IconButton44(if (keep.added) LineIcons.Check else LineIcons.Plus,
                if (keep.added) str(R.string.td_remove_from_library) else str(R.string.td_add_to_library), { keep.toggle(null) },
                tint = if (keep.added) Nb.good else Nb.ink)
        }, onClick = onClick)
}

/**
 * Una canción del catálogo: como la de un álbum, con su duración, + y el corazón. Con [number] (la página del álbum) va su
 * número en vez de la portada y el artista solo si no es el del álbum ([albumArtists]).
 */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun CatalogSongRow(
    library: Library, t: TTrack, modifier: Modifier, number: Int? = null, albumArtists: List<String> = emptyList(), onClick: () -> Unit,
) {
    val dim = !t.streamable
    val showInfo = rememberTidalInfo(library, t)
    val artists = t.artists.joinToString(", ")
    Row(
        // Mantener presionada: su información (D-144), aunque no esté disponible para reproducir.
        modifier.fillMaxWidth().heightIn(min = 56.dp)
            .combinedClickable(onClick = { if (!dim) onClick() }, onLongClickLabel = str(R.string.see_info), onLongClick = showInfo)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (number == null) ArtImage(rememberTidalImage(library, t.coverUrl), Modifier.size(48.dp), corner = 12.dp, px = 200)
        else Box(Modifier.width(22.dp), contentAlignment = Alignment.CenterEnd) {
            Text(if (number > 0) "$number" else "·", style = NbType.sub.tabular(), maxLines = 1, softWrap = false)
        }
        Column(Modifier.weight(1f)) {
            Text(t.title, style = NbType.rowTitle, color = if (dim) Nb.muted else Nb.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detail = when {
                dim -> str(R.string.td_not_in_country)
                number == null -> artists + " · " + t.album
                t.artists != albumArtists -> artists
                else -> null
            }
            if (detail != null) Text(detail, style = NbType.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // En su propia línea: con + y el corazón al lado, la duración y el Hi-Res no caben detrás del álbum.
            Text(mmss(t.durationSec) + if (t.hiRes) " · Hi-Res" else "", style = NbType.secondary.tabular(), maxLines = 1)
        }
        if (!dim) TidalKeepButton(library, t, glass = true)
        TidalHeart(library, t)
    }
}
