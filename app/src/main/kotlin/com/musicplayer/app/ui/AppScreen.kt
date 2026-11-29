package com.musicplayer.app.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musicplayer.app.R
import com.musicplayer.app.diagnostics.DiagnosticsScreen
import com.musicplayer.app.diagnostics.DiagnosticsViewModel
import androidx.hilt.navigation.compose.hiltViewModel
import com.musicplayer.core.designsystem.component.ControlIconButton
import com.musicplayer.core.designsystem.component.PrimaryPlayButton
import com.musicplayer.core.designsystem.icon.ArcticIcons
import com.musicplayer.core.designsystem.theme.Spacing
import com.musicplayer.core.mediastore.AudioPermission
import com.musicplayer.core.model.RepeatMode
import com.musicplayer.core.model.Track
import com.musicplayer.core.playback.NowPlaying

/**
 * Interface provisória de uso (pedido do usuário em 29/11/2026: testar o app no R1 antes das telas finais).
 * Usa o design system e controla a reprodução só pela sessão; será substituída pelas telas da F2.
 */
@Composable
fun AppScreen(vm: LibraryViewModel) {
    val permission by vm.permissionGranted.collectAsStateWithLifecycle()
    val now by vm.nowPlaying.collectAsStateWithLifecycle()
    val detail by vm.detail.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = playerOpen) { playerOpen = false }
    BackHandler(enabled = !playerOpen && detail != null) { vm.closeDetail() }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
            if (playerOpen && now.title != null) {
                FullPlayer(now, vm, onClose = { playerOpen = false })
                return@Column
            }
            if (!permission) {
                PermissionGate(vm)
                return@Column
            }
            val tabs = listOf(R.string.tab_songs, R.string.tab_albums, R.string.tab_artists, R.string.tab_search, R.string.tab_diagnostics)
            Box(Modifier.weight(1f)) {
                val d = detail
                if (d != null) {
                    DetailList(d, now, vm)
                } else {
                    Column {
                        ScrollableTabRow(selectedTabIndex = tab, edgePadding = Spacing.s, containerColor = MaterialTheme.colorScheme.background) {
                            tabs.forEachIndexed { i, label -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(label)) }) }
                        }
                        when (tab) {
                            0 -> SongsTab(vm, now)
                            1 -> AlbumsTab(vm)
                            2 -> ArtistsTab(vm)
                            3 -> SearchTab(vm, now)
                            else -> {
                                val dvm: DiagnosticsViewModel = hiltViewModel()
                                val st by dvm.state.collectAsStateWithLifecycle()
                                DiagnosticsScreen(st, dvm)
                            }
                        }
                    }
                }
            }
            if (now.title != null) MiniPlayer(now, vm, onOpen = { playerOpen = true })
        }
    }
}

@Composable
private fun PermissionGate(vm: LibraryViewModel) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), vm::onPermissionResult)
    Column(Modifier.fillMaxSize().padding(Spacing.l), verticalArrangement = Arrangement.Center) {
        Text(stringResource(R.string.welcome_title), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(Spacing.s))
        Text(stringResource(R.string.permission_denied), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(Spacing.l))
        Button(onClick = { launcher.launch(AudioPermission.required()) }) { Text(stringResource(R.string.permission_request)) }
    }
}

@Composable
private fun SongsTab(vm: LibraryViewModel, now: NowPlaying) {
    val tracks by vm.tracks.collectAsStateWithLifecycle()
    val indexing by vm.indexing.collectAsStateWithLifecycle()
    Column {
        if (indexing) LinearProgressIndicator(Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.m, vertical = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            Text(pluralStringResource(R.plurals.track_count, tracks.size, tracks.size), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            TextButton(onClick = vm::refreshLibrary, enabled = !indexing) { Text(stringResource(R.string.action_refresh)) }
            TextButton(onClick = { vm.shuffleAll(tracks) }, enabled = tracks.isNotEmpty()) { Text(stringResource(R.string.action_shuffle_all)) }
        }
        if (tracks.isEmpty() && !indexing) EmptyState(R.string.library_empty)
        TrackList(tracks, now, onPlay = { i -> vm.play(tracks, i) })
    }
}

@Composable
private fun AlbumsTab(vm: LibraryViewModel) {
    val albums by vm.albums.collectAsStateWithLifecycle()
    if (albums.isEmpty()) EmptyState(R.string.library_empty)
    LazyColumn(contentPadding = PaddingValues(vertical = Spacing.s)) {
        items(albums, key = { it.key }) { a ->
            ListRow(a.artUri, a.name, listOfNotNull(a.artist, pluralStringResource(R.plurals.track_count, a.trackCount, a.trackCount)).joinToString(" · "), false) { vm.openAlbum(a) }
        }
    }
}

@Composable
private fun ArtistsTab(vm: LibraryViewModel) {
    val artists by vm.artists.collectAsStateWithLifecycle()
    if (artists.isEmpty()) EmptyState(R.string.library_empty)
    LazyColumn(contentPadding = PaddingValues(vertical = Spacing.s)) {
        items(artists, key = { it.key }) { a ->
            ListRow(a.artUri, a.name, pluralStringResource(R.plurals.track_count, a.trackCount, a.trackCount), false) { vm.openArtist(a) }
        }
    }
}

@Composable
private fun SearchTab(vm: LibraryViewModel, now: NowPlaying) {
    val query by vm.query.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    Column {
        OutlinedTextField(
            value = query, onValueChange = vm::search, singleLine = true,
            leadingIcon = { Icon(painterResource(ArcticIcons.Search), null) },
            placeholder = { Text(stringResource(R.string.search_hint)) },
            modifier = Modifier.fillMaxWidth().padding(Spacing.m),
        )
        if (query.isNotBlank() && results.isEmpty()) EmptyState(R.string.search_empty)
        TrackList(results, now, onPlay = { i -> vm.play(results, i) })
    }
}

@Composable
private fun DetailList(d: Detail, now: NowPlaying, vm: LibraryViewModel) {
    Column {
        Row(Modifier.fillMaxWidth().padding(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = vm::closeDetail) { Icon(painterResource(ArcticIcons.Back), stringResource(R.string.cd_back)) }
            Column(Modifier.weight(1f)) {
                Text(d.title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                d.subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
            }
            TextButton(onClick = { vm.shuffleAll(d.tracks) }) { Text(stringResource(R.string.action_shuffle_all)) }
        }
        TrackList(d.tracks, now, onPlay = { i -> vm.play(d.tracks, i) })
    }
}

@Composable
private fun TrackList(tracks: List<Track>, now: NowPlaying, onPlay: (Int) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(bottom = Spacing.s)) {
        itemsIndexed(tracks, key = { _, t -> t.id }) { i, t ->
            ListRow(t.uri, t.title, listOfNotNull(t.artist, t.album).joinToString(" · "), now.trackId == t.id) { onPlay(i) }
        }
    }
}

@Composable
private fun ListRow(artUri: String?, title: String, subtitle: String, highlighted: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Spacing.m, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackArt(artUri, 48.dp)
        Column(Modifier.weight(1f).padding(start = Spacing.m)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun EmptyState(text: Int) {
    Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(Spacing.l))
}

@Composable
private fun MiniPlayer(now: NowPlaying, vm: LibraryViewModel, onOpen: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
        Column {
            if (now.durationMs > 0) LinearProgressIndicator(progress = { now.positionMs.toFloat() / now.durationMs }, modifier = Modifier.fillMaxWidth().height(2.dp))
            Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = Spacing.m, vertical = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(now.title.orEmpty(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(now.artist.orEmpty(), style = MaterialTheme.typography.bodySmall, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ControlIconButton(painterResource(if (now.isPlaying) ArcticIcons.Pause else ArcticIcons.Play),
                    stringResource(if (now.isPlaying) R.string.cd_pause else R.string.cd_play), vm::togglePlayPause)
                ControlIconButton(painterResource(ArcticIcons.Next), stringResource(R.string.cd_next), vm::next, enabled = now.hasNext)
            }
        }
    }
}

@Composable
private fun FullPlayer(now: NowPlaying, vm: LibraryViewModel, onClose: () -> Unit) {
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val tracks by vm.tracks.collectAsStateWithLifecycle()
    val artUri = tracks.firstOrNull { it.id == now.trackId }?.uri
    Column(Modifier.fillMaxSize().padding(Spacing.l), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth()) {
            IconButton(onClick = onClose) { Icon(painterResource(ArcticIcons.ExpandMore), stringResource(R.string.cd_close_player)) }
        }
        Spacer(Modifier.height(Spacing.m))
        Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) { TrackArt(artUri, 300.dp) }
        Spacer(Modifier.height(Spacing.l))
        Text(now.title.orEmpty(), style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(now.artist.orEmpty(), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Spacer(Modifier.height(Spacing.m))
        val duration = now.durationMs.coerceAtLeast(1)
        Slider(
            value = if (dragging) dragValue else now.positionMs.toFloat() / duration,
            onValueChange = { dragging = true; dragValue = it },
            onValueChangeFinished = { vm.seekTo((dragValue * duration).toLong()); dragging = false },
        )
        Row(Modifier.fillMaxWidth()) {
            Text(formatTime(if (dragging) (dragValue * duration).toLong() else now.positionMs), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            Text(formatTime(now.durationMs), style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.height(Spacing.m))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            ControlIconButton(painterResource(ArcticIcons.Shuffle), stringResource(R.string.cd_shuffle), vm::toggleShuffle, active = now.shuffle)
            ControlIconButton(painterResource(ArcticIcons.Previous), stringResource(R.string.cd_previous), vm::previous)
            PrimaryPlayButton(painterResource(if (now.isPlaying) ArcticIcons.Pause else ArcticIcons.Play),
                stringResource(if (now.isPlaying) R.string.cd_pause else R.string.cd_play), vm::togglePlayPause)
            ControlIconButton(painterResource(ArcticIcons.Next), stringResource(R.string.cd_next), vm::next, enabled = now.hasNext)
            ControlIconButton(
                painterResource(if (now.repeatMode == RepeatMode.ONE) ArcticIcons.RepeatOne else ArcticIcons.Repeat),
                stringResource(R.string.cd_repeat), vm::cycleRepeat, active = now.repeatMode != RepeatMode.OFF,
            )
        }
    }
}

private fun formatTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}
