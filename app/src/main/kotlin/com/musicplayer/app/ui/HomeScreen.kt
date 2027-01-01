package com.musicplayer.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musicplayer.app.R
import com.musicplayer.core.designsystem.icon.ArcticIcons
import com.musicplayer.core.designsystem.theme.Spacing
import com.musicplayer.core.designsystem.theme.TouchTarget

private class Shortcut(val label: Int, val icon: Int, val count: Int, val onClick: () -> Unit)

/** Atalhos com contagem, listas do usuário e álbuns novos. */
@Composable
fun HomeScreen(vm: LibraryViewModel, onOpenLibrary: (Int) -> Unit) {
    val songs by vm.songs.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val recent by vm.recentTracks.collectAsStateWithLifecycle()
    val new by vm.newTracks.collectAsStateWithLifecycle()
    val top by vm.topTracks.collectAsStateWithLifecycle()
    val added by vm.recentlyAdded.collectAsStateWithLifecycle()
    val indexing by vm.indexing.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    val favorites = playlists.firstOrNull { it.isFavorites }
    val mine = playlists.filterNot { it.isFavorites }
    val shortcuts = listOf(
        Shortcut(R.string.tab_songs, ArcticIcons.MusicNote, songs.tracks.size) { onOpenLibrary(LIBRARY_SONGS) },
        Shortcut(R.string.tab_folders, ArcticIcons.Folder, folders.size) { onOpenLibrary(LIBRARY_FOLDERS) },
        Shortcut(R.string.playlist_favorites, ArcticIcons.Favorite, favorites?.trackCount ?: 0) { favorites?.let { vm.openPlaylist(it.id) } },
        Shortcut(R.string.mix_recent, ArcticIcons.History, recent.size) { vm.openMix(R.string.mix_recent, recent) },
        Shortcut(R.string.mix_new, ArcticIcons.LibraryAdd, new.size) { vm.openMix(R.string.mix_new, new) },
        Shortcut(R.string.mix_top, ArcticIcons.Trending, top.size) { vm.openMix(R.string.mix_top, top) },
    )
    LazyColumn(Modifier.statusBarsPadding(), contentPadding = PaddingValues(bottom = Spacing.l)) {
        item {
            ScreenTitle(stringResource(R.string.tab_home)) {
                if (songs.tracks.isNotEmpty()) PlayAllButton { vm.shuffleAll(songs.tracks) }
            }
        }
        item {
            Column(Modifier.padding(horizontal = ScreenEdge), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                shortcuts.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) { row.forEach { ShortcutTile(it, Modifier.weight(1f)) } }
                }
            }
        }
        if (songs.tracks.isEmpty()) item { EmptyState(stringResource(if (indexing) R.string.library_scanning else R.string.library_empty)) }
        item {
            ShelfHeader(stringResource(R.string.home_my_playlists)) {
                if (mine.isNotEmpty()) SmallIconButton(ArcticIcons.Add, stringResource(R.string.playlist_new), { creating = true })
            }
        }
        item {
            if (mine.isEmpty()) {
                NewPlaylistRow { creating = true }
            } else {
                LazyRow(contentPadding = PaddingValues(horizontal = ScreenEdge), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(mine, key = { it.id }) { p ->
                        ShelfItem(p.name, pluralStringResource(R.plurals.track_count, p.trackCount, p.trackCount), 118, { vm.openPlaylist(p.id) }) { PlaylistCover(p, 118.dp) }
                    }
                }
            }
        }
        if (added.isNotEmpty()) {
            item { ShelfHeader(stringResource(R.string.shelf_recently_added)) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = ScreenEdge), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(added, key = { it.key }) { a -> ShelfItem(a.name, a.artist.orEmpty(), 148, { vm.openAlbum(a) }) { TrackArt(a.artUri, 148.dp) } }
                }
            }
        }
    }
    if (creating) NewPlaylistDialog(playlists, vm) { creating = false }
}

@Composable
private fun PlayAllButton(onClick: () -> Unit) {
    Row(
        Modifier.clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onClick).heightIn(min = TouchTarget.min).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(painterResource(ArcticIcons.Shuffle), null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(22.dp))
        Text(stringResource(R.string.home_play_all), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground, maxLines = 1)
    }
}

@Composable
private fun ShortcutTile(s: Shortcut, modifier: Modifier) {
    Column(
        modifier.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surface).clickable(role = Role.Button, onClick = s.onClick)
            .heightIn(min = 92.dp).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(s.count.toString(), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, modifier = Modifier.weight(1f))
            Icon(painterResource(s.icon), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(stringResource(s.label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ShelfHeader(title: String, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = ScreenEdge, end = Spacing.s, top = Spacing.m).heightIn(min = TouchTarget.min), verticalAlignment = Alignment.CenterVertically) {
        SectionTitle(title, Modifier.weight(1f))
        action()
    }
}

@Composable
private fun ShelfItem(title: String, subtitle: String, width: Int, onClick: () -> Unit, cover: @Composable () -> Unit) {
    Column(Modifier.width(width.dp).clip(MaterialTheme.shapes.small).clickable(onClick = onClick)) {
        cover()
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = Spacing.s))
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
