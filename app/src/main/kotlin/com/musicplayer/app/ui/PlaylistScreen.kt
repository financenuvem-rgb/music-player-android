package com.musicplayer.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musicplayer.app.R
import com.musicplayer.core.common.TextNormalizer
import com.musicplayer.core.designsystem.icon.ArcticIcons
import com.musicplayer.core.designsystem.theme.Spacing
import com.musicplayer.core.model.PlaylistSummary
import com.musicplayer.core.model.PlaylistTrack
import com.musicplayer.core.model.Track
import com.musicplayer.core.playback.NowPlaying

@Composable
private fun PlaylistSummary.label() = if (isFavorites) stringResource(R.string.playlist_favorites) else name

/** Listas de reprodução, com botão próprio na barra inferior. */
@Composable
fun PlaylistsScreen(vm: LibraryViewModel) {
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    LazyColumn(Modifier.statusBarsPadding(), contentPadding = PaddingValues(bottom = Spacing.s)) {
        item { ScreenTitle(stringResource(R.string.tab_playlists)) { SmallIconButton(ArcticIcons.Add, stringResource(R.string.playlist_new), { creating = true }) } }
        items(playlists, key = { it.id }) { p -> PlaylistRow(p, { vm.openPlaylist(p.id) }) { vm.playPlaylist(p.id) } }
        item { NewPlaylistRow { creating = true } }
    }
    if (creating) NewPlaylistDialog(playlists, vm) { creating = false }
}

@Composable
internal fun NewPlaylistDialog(playlists: List<PlaylistSummary>, vm: LibraryViewModel, onDismiss: () -> Unit) =
    PlaylistNameDialog(R.string.playlist_new, R.string.playlist_create, "", playlists, onDismiss, vm::createPlaylist)

@Composable
private fun PlaylistSummary.info(): String {
    val count = pluralStringResource(R.plurals.track_count, trackCount, trackCount)
    return if (trackCount == 0) count else "$count · ${durationText(durationMs)}"
}

@Composable
private fun PlaylistRow(p: PlaylistSummary, onClick: () -> Unit, onPlay: () -> Unit) {
    val label = p.label()
    LargeRow(label, p.info(), onClick, { PlaylistCover(p, 64.dp) }) {
        if (p.trackCount > 0) SmallIconButton(ArcticIcons.Play, stringResource(R.string.playlist_play, label), onPlay)
    }
}

/** Convite para criar uma lista; aparece também no Início enquanto não há nenhuma. */
@Composable
internal fun NewPlaylistRow(onClick: () -> Unit) = LargeRow(
    stringResource(R.string.playlist_new), stringResource(R.string.playlist_new_hint), onClick,
    {
        Box(Modifier.size(64.dp).border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
            Icon(painterResource(ArcticIcons.Add), null, tint = MaterialTheme.colorScheme.onBackground)
        }
    },
)

@Composable
private fun LargeRow(title: String, subtitle: String, onClick: () -> Unit, cover: @Composable () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 84.dp).padding(start = ScreenEdge, end = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        cover()
        Column(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

@Composable
fun PlaylistScreen(id: Long, now: NowPlaying, vm: LibraryViewModel, covered: Boolean) {
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val entries by remember(id) { vm.playlistTracks(id) }.collectAsStateWithLifecycle(null)
    val playlist = playlists.firstOrNull { it.id == id }
    val list = rememberLazyListState()
    val drag = remember(list) { ReorderState<PlaylistTrack>(list, headers = 1) { it.entryId.toString() } }
    val current = entries.orEmpty()
    val shown = drag.items ?: current
    val tracks = remember(current) { current.map { it.track } }
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) {
        SongPicker(vm, tracks.mapTo(HashSet()) { it.id }, covered, onClose = { picking = false }) { vm.addToPlaylist(id, it); picking = false }
        return
    }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), state = list, contentPadding = PaddingValues(bottom = Spacing.m)) {
        item {
            Column {
                Row(Modifier.fillMaxWidth().padding(Spacing.s), horizontalArrangement = Arrangement.SpaceBetween) {
                    SmallIconButton(ArcticIcons.Back, stringResource(R.string.cd_back), vm::closeDetail)
                    if (playlist != null && !playlist.isFavorites) PlaylistMenu(playlist, playlists, vm)
                }
                Row(Modifier.padding(horizontal = ScreenEdge), verticalAlignment = Alignment.CenterVertically) {
                    if (playlist != null) PlaylistCover(playlist, 104.dp) else Spacer(Modifier.size(104.dp))
                    Column(Modifier.padding(start = Spacing.m)) {
                        Text(
                            playlist?.label().orEmpty(), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            playlist?.info().orEmpty(),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (tracks.isNotEmpty()) {
                    Row(Modifier.padding(start = ScreenEdge, end = ScreenEdge, top = Spacing.m), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        PillButton(stringResource(R.string.cd_play), { vm.play(tracks, 0) }, Modifier.weight(1f), ArcticIcons.Play, primary = true)
                        PillButton(stringResource(R.string.action_shuffle_all), { vm.shuffleAll(tracks) }, Modifier.weight(1f), ArcticIcons.Shuffle)
                    }
                }
                PillButton(
                    stringResource(R.string.playlist_add_songs), { picking = true },
                    Modifier.fillMaxWidth().padding(start = ScreenEdge, end = ScreenEdge, top = Spacing.s, bottom = Spacing.m), ArcticIcons.Add, primary = entries != null && tracks.isEmpty(),
                )
                if (entries != null && tracks.isEmpty()) {
                    EmptyState(stringResource(if (playlist?.isFavorites == true) R.string.favorites_empty else R.string.playlist_empty))
                }
            }
        }
        itemsIndexed(shown, key = { _, e -> e.entryId.toString() }) { i, e ->
            val key = e.entryId.toString()
            val t = e.track
            EditableRow(
                key = key, removeLabel = stringResource(R.string.playlist_remove), title = t.title, artist = t.artist.orEmpty(), artUri = t.uri, canMove = shown.size > 1,
                onPlay = { vm.play(tracks, i) },
                onRemove = { vm.removeFromPlaylist(e.entryId) },
                onMoveUp = shown.getOrNull(i - 1)?.let { target -> { vm.moveInPlaylist(id, e.entryId, target.entryId) } },
                onMoveDown = shown.getOrNull(i + 1)?.let { target -> { vm.moveInPlaylist(id, e.entryId, target.entryId) } },
                onDragStart = { drag.start(key, current) },
                onDrag = drag::drag,
                onDragEnd = { drag.end()?.let { (from, to) -> vm.moveInPlaylist(id, from.entryId, to.entryId) } },
                modifier = if (drag.key == key) Modifier.zIndex(1f).graphicsLayer { translationY = drag.offset; shadowElevation = 8f } else Modifier.animateItem(),
                highlighted = now.trackId == t.id,
                menu = { TrackMenu(t, vm, onRemove = { vm.removeFromPlaylist(e.entryId) }) },
            )
        }
    }
}

@Composable
private fun PlaylistMenu(p: PlaylistSummary, all: List<PlaylistSummary>, vm: LibraryViewModel) {
    var open by remember { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    Box {
        SmallIconButton(ArcticIcons.More, stringResource(R.string.cd_more_options, p.name), { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.playlist_rename), style = MaterialTheme.typography.labelLarge) }, onClick = { open = false; renaming = true })
            DropdownMenuItem(text = { Text(stringResource(R.string.playlist_delete), style = MaterialTheme.typography.labelLarge) }, onClick = { open = false; deleting = true })
        }
    }
    if (renaming) PlaylistNameDialog(R.string.playlist_rename, R.string.playlist_save, p.name, all, { renaming = false }) { vm.renamePlaylist(p.id, it) }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.playlist_delete_question, p.name), style = MaterialTheme.typography.titleLarge) },
            text = { Text(stringResource(R.string.playlist_delete_hint)) },
            confirmButton = { TextButton(onClick = { deleting = false; vm.deletePlaylist(p.id) }) { Text(stringResource(R.string.playlist_delete)) } },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.playlist_cancel)) } },
        )
    }
}

@Composable
private fun PlaylistNameDialog(title: Int, confirm: Int, initial: String, existing: List<PlaylistSummary>, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    val key = TextNormalizer.key(name)
    val favorites = stringResource(R.string.playlist_favorites)
    val taken = key != TextNormalizer.key(initial) && existing.any { TextNormalizer.key(if (it.isFavorites) favorites else it.name) == key }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title), style = MaterialTheme.typography.titleLarge) },
        text = {
            OutlinedTextField(
                name, { name = it.take(MAX_NAME) }, singleLine = true, label = { Text(stringResource(R.string.playlist_name)) }, isError = taken,
                supportingText = { if (taken) Text(stringResource(R.string.playlist_name_taken)) },
            )
        },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm(name.trim()) }, enabled = name.isNotBlank() && !taken) { Text(stringResource(confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.playlist_cancel)) } },
    )
}

private const val MAX_NAME = 80

/** Escolha da lista para as músicas pedidas em qualquer tela (menu da faixa, álbum, player ou fila). */
@Composable
fun AddToPlaylistDialog(vm: LibraryViewModel) {
    val target by vm.playlistTarget.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val tracks = target ?: return
    var creating by rememberSaveable { mutableStateOf(false) }
    if (creating) {
        PlaylistNameDialog(R.string.playlist_new, R.string.playlist_create, "", playlists, vm::dismissPlaylistTarget) { vm.createPlaylistWith(it, tracks) }
        return
    }
    AlertDialog(
        onDismissRequest = vm::dismissPlaylistTarget,
        title = { Text(stringResource(R.string.action_add_to_playlist), style = MaterialTheme.typography.titleLarge) },
        text = {
            LazyColumn {
                item { DialogRow(stringResource(R.string.playlist_new), ArcticIcons.Add) { creating = true } }
                items(playlists, key = { it.id }) { p ->
                    val label = p.label()
                    DialogRow(label, if (p.isFavorites) ArcticIcons.FavoriteFilled else ArcticIcons.Queue) { vm.dismissPlaylistTarget(); vm.addToPlaylist(p, label, tracks) }
                }
            }
        },
        confirmButton = { TextButton(onClick = vm::dismissPlaylistTarget) { Text(stringResource(R.string.playlist_cancel)) } },
    )
}

@Composable
private fun DialogRow(text: String, icon: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(horizontal = Spacing.s),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.onSurface)
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Escolha de várias músicas de uma vez para a lista aberta. */
@Composable
private fun SongPicker(vm: LibraryViewModel, present: Set<Long>, covered: Boolean, onClose: () -> Unit, onAdd: (List<Track>) -> Unit) {
    val songs by vm.songs.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var chosen by rememberSaveable { mutableStateOf(listOf<Long>()) }
    val available = remember(songs, present) { songs.tracks.filter { it.id !in present } }
    val visible = remember(available, query) {
        val q = TextNormalizer.normalize(query)
        if (q.isEmpty()) available else available.filter { TextNormalizer.matchesPrefixes(q, listOfNotNull(it.title, it.artist, it.album, it.composer).joinToString(" ")) }
    }
    BackHandler(enabled = !covered, onBack = onClose)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            SmallIconButton(ArcticIcons.Close, stringResource(R.string.action_close), onClose)
            SectionTitle(stringResource(R.string.playlist_add_songs), Modifier.padding(start = Spacing.xs))
        }
        SearchField(query) { query = it }
        LazyColumn(Modifier.weight(1f)) {
            items(visible, key = { it.id }) { t ->
                val on = t.id in chosen
                Row(
                    Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox) { chosen = if (it) chosen + t.id else chosen - t.id }
                        .heightIn(min = 66.dp).padding(start = ScreenEdge, end = Spacing.m),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TrackArt(t.uri, 52.dp, shape = MaterialTheme.shapes.extraSmall)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(t.title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val artist = t.artist
                        if (!artist.isNullOrEmpty()) Text(artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Checkbox(on, onCheckedChange = null, modifier = Modifier.size(24.dp))
                }
            }
        }
        if (chosen.isNotEmpty()) {
            PillButton(
                pluralStringResource(R.plurals.playlist_add_selected, chosen.size, chosen.size),
                { val byId = available.associateBy { it.id }; onAdd(chosen.mapNotNull { byId[it] }) },
                Modifier.fillMaxWidth().padding(horizontal = ScreenEdge, vertical = 12.dp), primary = true,
            )
        }
    }
}
