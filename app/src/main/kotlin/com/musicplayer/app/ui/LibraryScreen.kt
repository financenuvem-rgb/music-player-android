package com.musicplayer.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musicplayer.app.R
import com.musicplayer.core.designsystem.icon.ArcticIcons
import com.musicplayer.core.designsystem.theme.Spacing
import com.musicplayer.core.designsystem.theme.TouchTarget
import com.musicplayer.core.model.GroupSummary
import com.musicplayer.core.model.SongSort
import com.musicplayer.core.playback.NowPlaying
import kotlinx.coroutines.launch

private val libraryTabs = listOf(R.string.tab_songs, R.string.tab_playlists, R.string.tab_albums, R.string.tab_artists, R.string.tab_genres, R.string.tab_folders)

@Composable
fun LibraryScreen(vm: LibraryViewModel, now: NowPlaying) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val indexing by vm.indexing.collectAsStateWithLifecycle()
    Column(Modifier.statusBarsPadding()) {
        ScreenTitle(stringResource(R.string.tab_library))
        LibraryTabs(tab) { tab = it }
        if (indexing) LinearProgressIndicator(Modifier.fillMaxWidth())
        when (tab) {
            0 -> SongsTab(vm, now, indexing)
            1 -> PlaylistsTab(vm)
            2 -> AlbumsTab(vm, indexing)
            3 -> ArtistsTab(vm, indexing)
            4 -> {
                val genres by vm.genres.collectAsStateWithLifecycle()
                GroupsTab(genres, ArcticIcons.MusicNote, stringResource(R.string.genres_empty)) { vm.openGenre(it) }
            }
            else -> {
                val folders by vm.folders.collectAsStateWithLifecycle()
                GroupsTab(folders, ArcticIcons.Folder, libraryEmptyText(indexing)) { vm.openFolder(it) }
            }
        }
    }
}

@Composable
private fun libraryEmptyText(indexing: Boolean) = stringResource(if (indexing) R.string.library_scanning else R.string.library_empty)

@Composable
private fun LibraryTabs(selected: Int, onSelect: (Int) -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 9.dp).selectableGroup(),
    ) {
        libraryTabs.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier.selectable(selected = on, role = Role.Tab, onClick = { onSelect(i) }).heightIn(min = TouchTarget.min).padding(horizontal = 11.dp)
                    .drawBehind { if (on) drawRect(primary, Offset(0f, size.height - 3.dp.toPx()), Size(size.width, 3.dp.toPx())) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(label), style = MaterialTheme.typography.bodyLarge,
                    color = if (on) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun ListHeader(text: String, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = ScreenEdge, end = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        actions()
    }
}

@Composable
private fun SongsTab(vm: LibraryViewModel, now: NowPlaying, indexing: Boolean) {
    val songs by vm.songs.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val tracks = songs.tracks
    ListHeader(pluralStringResource(R.plurals.track_count, tracks.size, tracks.size)) {
        SortMenu(prefs.songSort) { vm.setSongSort(it); scope.launch { list.scrollToItem(0) } }
        if (tracks.isNotEmpty()) {
            SmallIconButton(ArcticIcons.Shuffle, stringResource(R.string.action_shuffle_all), { vm.shuffleAll(tracks) }, tint = MaterialTheme.colorScheme.primary)
        }
    }
    if (tracks.isEmpty()) { EmptyState(libraryEmptyText(indexing)); return }
    val showIndex = songs.sections.size > 3 && tracks.size >= 30
    Row {
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(bottom = Spacing.s)) {
            itemsIndexed(tracks, key = { _, t -> t.id }) { i, t -> TrackRow(t, now.trackId == t.id, vm, onClick = { vm.play(tracks, i) }) }
        }
        if (showIndex) LetterIndex(songs.sections) { index -> scope.launch { list.scrollToItem(index) } }
    }
}

@Composable
private fun SortMenu(current: SongSort, onSelect: (SongSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        SmallIconButton(ArcticIcons.Sort, stringResource(R.string.cd_sort), { open = true }, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            listOf(
                SongSort.TITLE to R.string.sort_title, SongSort.ARTIST to R.string.sort_artist,
                SongSort.RECENTLY_ADDED to R.string.sort_recent, SongSort.DURATION to R.string.sort_duration,
            ).forEach { (sort, label) ->
                DropdownMenuItem(
                    text = { Text(stringResource(label), style = MaterialTheme.typography.labelLarge) },
                    trailingIcon = { if (sort == current) Icon(painterResource(ArcticIcons.Check), stringResource(R.string.cd_selected)) },
                    onClick = { open = false; onSelect(sort) },
                )
            }
        }
    }
}

/** Rolagem rápida por letra. Oculta do leitor de tela, que já navega pela lista. */
@Composable
private fun LetterIndex(sections: List<SongList.Section>, onJump: (Int) -> Unit) {
    var active by remember { mutableStateOf<Char?>(null) }
    val density = LocalDensity.current
    val fontSize = with(density) { 11.dp.toSp() } // não cresce com a fonte do sistema: todas as letras precisam caber
    Column(
        Modifier.width(28.dp).fillMaxHeight().padding(vertical = Spacing.s).clearAndSetSemantics {}
            .pointerInput(sections) {
                awaitEachGesture {
                    fun jump(y: Float) {
                        val s = sections[(y / size.height * sections.size).toInt().coerceIn(sections.indices)]
                        if (s.letter != active) { active = s.letter; onJump(s.index) }
                    }
                    val down = awaitFirstDown()
                    down.consume(); jump(down.position.y)
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        change.consume(); jump(change.position.y)
                    }
                    active = null
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        sections.forEach { s ->
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    s.letter.toString(), style = MaterialTheme.typography.labelSmall.copy(fontSize = fontSize, lineHeight = fontSize),
                    color = if (s.letter == active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AlbumsTab(vm: LibraryViewModel, indexing: Boolean) {
    val albums by vm.albums.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val grid = prefs.albumsAsGrid
    ListHeader(pluralStringResource(R.plurals.album_count, albums.size, albums.size)) {
        SmallIconButton(
            if (grid) ArcticIcons.List else ArcticIcons.Grid, stringResource(if (grid) R.string.cd_show_list else R.string.cd_show_grid),
            { vm.setAlbumsAsGrid(!grid) }, tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (albums.isEmpty()) { EmptyState(libraryEmptyText(indexing)); return }
    if (!grid) {
        LazyColumn(contentPadding = PaddingValues(bottom = Spacing.s)) {
            items(albums, key = { it.key }) { a ->
                MediaRow(
                    a.name, listOfNotNull(a.artist, pluralStringResource(R.plurals.track_count, a.trackCount, a.trackCount)).joinToString(" · "),
                    onClick = { vm.openAlbum(a) }, artUri = a.artUri,
                )
            }
        }
        return
    }
    LazyVerticalGrid(
        GridCells.Adaptive(128.dp), contentPadding = PaddingValues(start = ScreenEdge, end = ScreenEdge, top = Spacing.xs, bottom = Spacing.m),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        items(albums, key = { it.key }) { a ->
            Column(Modifier.clip(MaterialTheme.shapes.medium).clickable { vm.openAlbum(a) }) {
                CoverBox(a.artUri, 168.dp, Modifier.fillMaxWidth().aspectRatio(1f), MaterialTheme.shapes.medium)
                Text(a.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = Spacing.xs, end = Spacing.xs, top = Spacing.s))
                Text(a.artist.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = Spacing.xs, end = Spacing.xs, bottom = Spacing.s))
            }
        }
    }
}

@Composable
private fun ArtistsTab(vm: LibraryViewModel, indexing: Boolean) {
    val artists by vm.artists.collectAsStateWithLifecycle()
    ListHeader(pluralStringResource(R.plurals.artist_count, artists.size, artists.size))
    if (artists.isEmpty()) { EmptyState(libraryEmptyText(indexing)); return }
    LazyColumn(contentPadding = PaddingValues(bottom = Spacing.s)) {
        items(artists, key = { it.key }) { a ->
            MediaRow(a.name, pluralStringResource(R.plurals.track_count, a.trackCount, a.trackCount), onClick = { vm.openArtist(a) }, artUri = a.artUri, artShape = CircleShape)
        }
    }
}

@Composable
private fun GroupsTab(groups: List<GroupSummary>, icon: Int, empty: String, onOpen: (GroupSummary) -> Unit) {
    if (groups.isEmpty()) { EmptyState(empty); return }
    LazyColumn(contentPadding = PaddingValues(vertical = Spacing.s)) {
        items(groups, key = { "${it.volume}|${it.key}" }) { g ->
            MediaRow(g.name, pluralStringResource(R.plurals.track_count, g.trackCount, g.trackCount), onClick = { onOpen(g) }, icon = icon)
        }
    }
}
