package app.nimbeat.ui

import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.nimbeat.R
import app.nimbeat.library.CopyPolicy
import app.nimbeat.library.Library
import app.nimbeat.library.db.ArtistRef
import app.nimbeat.library.db.SongRow
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.SourceRow
import app.nimbeat.player.Player
import app.nimbeat.ui.components.CopyDots
import app.nimbeat.ui.components.EmptyState
import app.nimbeat.ui.components.IconButton44
import app.nimbeat.ui.components.Pill
import app.nimbeat.ui.components.PrimaryButton
import app.nimbeat.ui.components.ScreenHeader
import app.nimbeat.ui.components.SecondaryButton
import app.nimbeat.ui.components.Skeleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Un resultado que ya llegó, aunque sea null: distingue «cargando» de «no está». */
internal class Read<T>(val value: T)

internal val CoverShape = RoundedCornerShape(24.dp)

/** Un álbum (`V.album`). */
@Composable
internal fun AlbumPage(library: Library, id: Long, actions: SongActions, onBack: () -> Unit) {
    val sheets = LocalSheets.current
    val loaded by remember(id) { library.dao.album(id).map { Read(it) } }.collectAsState(null)
    val loadedSongs by remember(id) { library.dao.albumSongs(id) }.collectAsState(null)
    val tidal by library.tidal.state.collectAsState()
    val cloud by remember(id, tidal.connected) { library.dao.albumCloudTrackIds(id, tidal.connected) }.collectAsState(emptyList())
    val offline by remember { library.dao.offlineTrackIds() }.collectAsState(emptyList())
    val artist by produceState<ArtistRef?>(null, id, loadedSongs?.size) { value = withContext(Dispatchers.IO) { library.dao.albumArtist(id) } }
    val downloads by library.downloads.state.collectAsState()
    var downloadAsk by remember { mutableStateOf(false) }
    val online = rememberOnline()
    val album = loaded?.value
    val songs = loadedSongs.orEmpty()
    val ids = songs.map { it.id }
    val cloudIds = ids.filter { it in cloud }
    // L-4: de dónde suena el álbum, con la misma elección de copia que usa el motor ("Copia que suena", D-53).
    val looks by produceState<Map<Long, Library.TrackLook>?>(null, ids, offline, online) { if (ids.isNotEmpty()) value = library.looksOf(ids) }
    val usual = remember(looks) { usualQuality(looks.orEmpty().values) }
    // Se leen con la página y no al abrir las copias: así la hoja no cambia de alto al aparecer la cuenta y la carpeta.
    val sources by remember { library.dao.sourceRows() }.collectAsState(emptyList())

    fun openCopies() {
        val shown = looks ?: return
        sheets.show { AlbumCopiesSheet(library, album?.title.orEmpty(), shown.values, sources) { sheets.close(); actions.openPlayback() } }
    }

    fun openMenu() = sheets.show {
        SheetTitle(album?.title.orEmpty())
        SheetOption(str(R.string.add_to_queue), { sheets.close(); actions.addToQueue(ids) })
        SheetOption(str(R.string.add_to_playlist), { sheets.close(); actions.addToPlaylist(ids) })
        SheetOption(str(R.string.lib_play_modes), {
            sheets.show { PlayModesSheet { mode -> sheets.close(); actions.playWith(ids, 0, false, CopyPolicy(), emptyMap(), mode) } }
        }, trailing = LineIcons.Chevron)
        if (cloudIds.isNotEmpty()) SheetOption(str(R.string.lib_download_album), { sheets.close(); downloadAsk = true })
        else if (looks.orEmpty().values.any { l -> l.copies.any { it.kind == SourceKind.LOCAL } }) SheetOption(str(R.string.menu_on_device), null)
        val saved = cloudIds.filter { it in offline }
        if (saved.isNotEmpty()) SheetOption(str(R.string.remove_download), { sheets.close(); actions.download(saved, false) })
        SheetOption(str(R.string.menu_info_copies), ::openCopies)
    }

    if (downloadAsk) DownloadDialogHost(library, str(R.string.lib_download_album), cloudIds, library.downloadQuality, onClose = { downloadAsk = false })
    val loading = loaded == null || loadedSongs == null
    // El esqueleto usa otra posición: con la guardada, tan corto, la recortaría y al volver con Atrás la lista quedaría arriba (D-134).
    val state = rememberLazyListState()
    val skeletonState = remember { LazyListState() }
    LazyColumn(state = if (loading) skeletonState else state, contentPadding = screenPadding(), modifier = Modifier.fillMaxSize()) {
        item(key = "back") { ScreenHeader("", onBack = onBack) }
        if (loading) {
            item(key = "loading") { AlbumSkeleton() }
            return@LazyColumn
        }
        if (album == null) {
            item(key = "gone") { EmptyState(str(R.string.album_gone_title), body = str(R.string.album_gone_body), icon = LineIcons.Disc) }
            return@LazyColumn
        }
        item(key = "head") {
            Column(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(220.dp).nbShadow(NbShadows.cover, CoverShape)) { ArtImage(album.artPath, Modifier.matchParentSize(), corner = 24.dp, px = 600) }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(album.title, style = NbType.albumTitle, color = Nb.ink, textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading() }.cssLineBox(NbType.albumTitle))
                    ArtistLink(album.artist, artist?.let { a -> { actions.open(Page.Artist(a.id, a.name)) } })
                    val minutes = (songs.sumOf { it.durationMs } / 60000.0).roundToInt()
                    Text(listOfNotNull(album.year.takeIf { it > 0 }?.toString(), qty(R.plurals.songs, songs.size, thousands(songs.size)),
                        minutes.takeIf { it > 0 }?.let { "$it min" }).joinToString(" · "), style = NbType.sub.tabular())
                }
                PlaysFrom(looks?.values, ::openCopies)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton(str(R.string.play), { actions.play(ids, 0, false) }, enabled = ids.isNotEmpty(), icon = TransportIcons.Play, iconSize = 16.dp)
                    SecondaryButton(str(R.string.shuffle), { actions.play(ids, 0, true) }, enabled = ids.isNotEmpty(), icon = LineIcons.Shuffle, iconSize = 16.dp)
                    IconButton44(LineIcons.More, str(R.string.more_options_x, album.title), ::openMenu)
                }
                if (cloudIds.isNotEmpty()) {
                    val saved = cloudIds.count { it in offline }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(LineIcons.Download, null, tint = Nb.muted, modifier = Modifier.size(16.dp))
                        Text((if (saved == 0) str(R.string.info_not_downloaded) else str(R.string.lib_n_of_downloaded, saved, cloudIds.size)) +
                            if (downloads.active) str(R.string.lib_dot_downloading) else "", style = NbType.sub.tabular())
                    }
                }
            }
        }
        val discs = songs.map { it.disc }.distinct().size > 1
        itemsIndexed(songs, key = { _, s -> s.id }) { i, s ->
            if (discs && (i == 0 || songs[i - 1].disc != s.disc)) Text(str(R.string.lib_disc_n, s.disc).uppercase(), style = NbType.overline, color = Nb.muted,
                modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = if (i == 0) 0.dp else 14.dp, bottom = 4.dp).semantics { heading() })
            AlbumSongRow(s, looks?.get(s.id), usual, id, actions) { actions.play(ids, i, false) }
        }
    }
}

/** El artista bajo el título (`.lnk` de alto mínimo 32); sin su página, solo el nombre. */
@Composable
internal fun ArtistLink(name: String, onClick: (() -> Unit)?) {
    Box(Modifier.heightIn(min = 32.dp).clip(RoundedCornerShape(8.dp))
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = str(R.string.go_to_artist), onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center) {
        Text(name, style = NbType.chip, color = Nb.ink, textAlign = TextAlign.Center)
    }
}

/** De dónde suena (`.copyl`): los puntos de sus fuentes, la fuente en negrita, la calidad y cuántas copias. */
@Composable
private fun PlaysFrom(looks: Collection<Library.TrackLook>?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    val text = looks?.let { playsFromText(it) }
    if (text == null) {
        Skeleton(Modifier.width(260.dp).height(44.dp), shape)
        return
    }
    val colors = albumSources(looks).map { Nb.sourceColor(it.copy.colorIndex, it.copy.kind) }
    Row(Modifier.heightIn(min = 44.dp).clip(shape).background(Nb.glass, shape).border(1.dp, Nb.glassLine, shape)
        .clickable(role = Role.Button, onClickLabel = str(R.string.lib_which_copy), onClick = onClick).padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CopyDots(colors)
        Text(text, style = NbType.sub.tabular(), modifier = Modifier.weight(1f, fill = false))
        Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp))
    }
}

/** Una canción del álbum (`songRow` con número): el número o la onda si es la que suena, título, duración y ⋮. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumSongRow(s: SongRow, look: Library.TrackLook?, usual: String?, albumId: Long, actions: SongActions, onClick: () -> Unit) {
    val playing = actions.playing() == s.id
    val copy = look?.copies?.firstOrNull { it.plays }
    // Sin copia que pueda sonar ahora se atenúa, como en las playlists (D-147).
    val blocked = look != null && copy == null
    // Mantener presionada: los metadatos de la canción (D-144).
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
        .combinedClickable(onClick = onClick, onLongClickLabel = str(R.string.see_info), onLongClick = { actions.info(s.id) })
        .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.weight(1f).alpha(if (blocked) 0.45f else 1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.width(22.dp), contentAlignment = Alignment.CenterEnd) {
                if (playing) Icon(LineIcons.Playing, str(R.string.tab_playing), tint = Nb.muted, modifier = Modifier.size(16.dp))
                else Text(if (s.number > 0) "${s.number}" else "·", style = NbType.sub.tabular(), maxLines = 1, softWrap = false)
            }
            Column(Modifier.weight(1f)) {
                Text(s.title, style = NbType.rowTitle, color = if (playing) Nb.good else Nb.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val other = copy?.quality()?.detail?.replace(",", ".")?.takeIf { usual != null && it.isNotBlank() && it != usual }
                Text(buildAnnotatedString {
                    if (s.durationMs > 0) append(Player.time(s.durationMs / 1000.0))
                    // La calidad, solo si no es la del resto del álbum.
                    if (other != null) {
                        if (length > 0) append(" · ")
                        withStyle(SpanStyle(color = Nb.warn, fontWeight = FontWeight.Bold)) { append(other) }
                    }
                    if (blocked) append((if (length > 0) " · " else "") + str(R.string.lib_no_copy_plays))
                }, style = NbType.secondary.tabular(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        IconButton44(LineIcons.More, str(R.string.more_options_x, s.title), { actions.menu(s.id, SongMenuOptions(album = albumId)) }, plain = true)
    }
}

/** La página mientras se lee, con la forma que va a tener. */
@Composable
internal fun AlbumSkeleton() {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Skeleton(Modifier.size(220.dp), CoverShape)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Skeleton(Modifier.width(180.dp).height(24.dp), RoundedCornerShape(12.dp))
            Skeleton(Modifier.width(110.dp).height(14.dp), RoundedCornerShape(7.dp))
        }
        Skeleton(Modifier.width(260.dp).height(44.dp), RoundedCornerShape(22.dp))
        Column(Modifier.fillMaxWidth()) {
            repeat(5) {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Skeleton(Modifier.size(22.dp), CircleShape)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Skeleton(Modifier.fillMaxWidth(0.6f).height(14.dp), RoundedCornerShape(7.dp))
                        Skeleton(Modifier.fillMaxWidth(0.2f).height(12.dp), RoundedCornerShape(6.dp))
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- copias

/** Una fuente del álbum: su copia de muestra, la calidad más común, cuántas canciones suenan desde ella y si puede sonar. */
internal class AlbumSource(val copy: Library.TrackCopy, val quality: String, val plays: Int, val blocked: Boolean)

/** Las fuentes de un álbum: primero las que suenan, después los respaldos y al final las que no pueden sonar ahora. */
internal fun albumSources(looks: Collection<Library.TrackLook>): List<AlbumSource> =
    looks.flatMap { l -> l.copies.mapIndexed { i, c -> i to c } }.groupBy { (_, c) -> c.sourceId }.values.map { list ->
        val copies = list.map { it.second }
        val quality = copies.groupingBy { it.qualityLine() }.eachCount().maxBy { it.value }.key
        list.minOf { it.first } to AlbumSource(copies.firstOrNull { it.plays } ?: copies.first(), quality, copies.count { it.plays }, copies.all { it.blocked })
    }.sortedWith(compareByDescending<Pair<Int, AlbumSource>> { it.second.plays }.thenBy { it.second.blocked }.thenBy { it.first }).map { it.second }

/** La calidad de la mayoría de las canciones («24/96»), para marcar las que son distintas; null si no se sabe. */
internal fun usualQuality(looks: Collection<Library.TrackLook>): String? =
    looks.mapNotNull { l -> l.copies.firstOrNull { it.plays }?.quality()?.detail?.replace(",", ".")?.takeIf { it.isNotBlank() } }
        .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key

/** Cuenta y carpeta de una fuente: «Personal account · /Music», «smb://nas.local/music», «jellyfin.home:8096». */
internal fun sourceDetail(s: SourceRow): String = when (s.kind) {
    SourceKind.LOCAL -> phoneFolder(s.root)
    SourceKind.TIDAL -> ""
    SourceKind.DROPBOX -> listOf(dropboxAccount(s.name, s.account), s.root).filter { it.isNotBlank() }.joinToString(" · ")
    else -> s.root.removePrefix("https://").removePrefix("http://").trimEnd('/')
}

/** Las copias de un álbum (`SH.copies`): una tarjeta por fuente y el acceso a «Cuál copia suena». */
@Composable
private fun AlbumCopiesSheet(library: Library, title: String, looks: Collection<Library.TrackLook>, rows: List<SourceRow>, onPlayback: () -> Unit) {
    val sources = remember(looks) { albumSources(looks) }
    val playing = remember(looks) { looks.mapNotNull { l -> l.copies.firstOrNull { it.plays } } }
    SheetTitle(title)
    Text(qty(R.plurals.lib_in_sources, sources.size, sources.size) + "." + when {
        playing.isEmpty() -> " " + str(R.string.lib_no_copy_plays) + "."
        sources.size < 2 -> ""
        // Sin «la mejor calidad primero» en Ajustes, una copia del teléfono o descargada gana aunque haya otra mejor.
        !library.preferQuality && playing.any { it.kind == SourceKind.LOCAL || it.downloaded } -> " " + str(R.string.lib_device_first)
        playing.any { it.kind == SourceKind.TIDAL } -> ""
        else -> " " + str(R.string.lib_best_first)
    }, style = NbType.sub)
    sources.forEach { s -> SourceCard(s, rows.firstOrNull { it.id == s.copy.sourceId }, alone = sources.count { it.plays > 0 } == 1) }
    SheetOption(str(R.string.lib_which_copy), onPlayback, description = str(R.string.lib_copy_order_hint), trailing = LineIcons.Chevron)
}

@Composable
private fun SourceCard(s: AlbumSource, row: SourceRow?, alone: Boolean) = SheetCardRow {
    Box(Modifier.size(12.dp).background(Nb.sourceColor(s.copy.colorIndex, s.copy.kind), CircleShape))
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(copySource(s.copy), style = NbType.optionTitle, color = Nb.ink)
        val quality = if (s.copy.kind == SourceKind.TIDAL) str(R.string.copy_streaming) else s.quality
        Text(listOf(quality, row?.let(::sourceDetail).orEmpty()).filter { it.isNotBlank() }.joinToString(" · ").replace(" /", " \u200B/\u2060"),   // «/Music» se corta antes de la barra, no después
            style = NbType.sub.tabular())
    }
    when {
        s.plays > 0 && alone -> Pill(str(R.string.lib_plays_first))
        s.plays > 0 -> Pill(qty(R.plurals.lib_plays_n, s.plays))
        s.blocked -> Text(str(R.string.lib_cant_play_now), style = NbType.sub)
        else -> Text(str(R.string.lib_backup), style = NbType.sub)
    }
}

/** El nombre de la fuente de una copia: el del teléfono sale en el idioma de la interfaz. */
internal fun copySource(c: Library.TrackCopy): String = if (c.kind == SourceKind.LOCAL && c.source == "Teléfono") str(R.string.np_phone) else c.source

/**
 * "Suena desde NAS · FLAC 24/96 · 2 copias" (L-4): la fuente de la copia que suena en cada canción, con su calidad si
 * es la de más de la mitad del álbum y cuántas copias hay si hay más de una. Con varias fuentes: "Suena desde Teléfono (8) y
 * Dropbox (4)". Null mientras no se sabe.
 */
internal fun playsFromLine(looks: Collection<Library.TrackLook>): String? {
    if (looks.isEmpty()) return null
    val playing = looks.mapNotNull { l -> l.copies.firstOrNull { it.plays } }
    if (playing.isEmpty()) return str(R.string.lib_no_copy_plays)
    val bySource = playing.groupBy(::copySource)
    val copies = looks.maxOf { it.copies.size }
    val parts = mutableListOf<String>()
    if (bySource.size == 1) {
        parts += str(R.string.lib_plays_from, bySource.keys.first())
        val q = playing.map { c -> listOf(c.format.uppercase(), qualityLabel(c.rate, c.bits, c.format.uppercase() in DSD_FORMATS)).filter { it.isNotBlank() }.joinToString(" ") }
        // La de más de la mitad del álbum: las canciones distintas muestran la suya en su fila ([usualQuality]).
        q.groupingBy { it }.eachCount().maxBy { it.value }.takeIf { it.value * 2 > q.size && it.key.isNotBlank() }?.let { parts += it.key }
    } else {
        val list = bySource.entries.sortedByDescending { it.value.size }.map { "${it.key} (${it.value.size})" }
        parts += str(R.string.lib_plays_from_many, list.dropLast(1).joinToString(", "), list.last())
    }
    if (copies > 1) parts += str(R.string.lib_copies, copies)
    if (playing.size < looks.size) parts += str(R.string.lib_no_copy_n, looks.size - playing.size)
    return parts.joinToString(" · ")
}

private val DSD_FORMATS = setOf("DSF", "DFF", "DSD")
/** Los decimales de una calidad, «16/44,1»: en pantalla van con punto, como en las demás listas. */
private val RATE_COMMA = Regex("(?<=/\\d{2,3}),(?=\\d)")

/** [playsFromLine] con el nombre de cada fuente en negrita (`.copyl b`). */
@Composable
private fun playsFromText(looks: Collection<Library.TrackLook>): AnnotatedString? {
    val line = playsFromLine(looks)?.replace(RATE_COMMA, ".") ?: return null
    val names = looks.mapNotNull { l -> l.copies.firstOrNull { it.plays }?.let(::copySource) }.distinct()
    return buildAnnotatedString {
        append(line)
        names.forEach { name ->
            val at = line.indexOf(name)
            if (at >= 0) addStyle(SpanStyle(color = Nb.ink, fontWeight = FontWeight.Bold), at, at + name.length)
        }
    }
}
