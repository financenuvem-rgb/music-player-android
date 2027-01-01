package com.musicplayer.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musicplayer.app.R
import com.musicplayer.core.designsystem.icon.ArcticIcons
import com.musicplayer.core.designsystem.theme.Spacing
import com.musicplayer.core.playback.NowPlaying
import com.musicplayer.core.playback.QueueEntry

@Composable
fun QueueScreen(vm: LibraryViewModel, now: NowPlaying, onBack: () -> Unit) {
    val upcoming by vm.upcoming.collectAsStateWithLifecycle()
    val tracks by vm.tracksById.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val drag = remember(listState) { ReorderState<QueueEntry>(listState, headers = 0) { it.key } }
    // A fila do serviço manda; durante o arrasto vale a cópia local.
    val shown = drag.items ?: upcoming
    Column(Modifier.fillMaxSize().blockTouches().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            SmallIconButton(ArcticIcons.ExpandMore, stringResource(R.string.cd_back_to_player), onBack)
            SectionTitle(stringResource(R.string.queue_title), Modifier.padding(start = Spacing.xs))
        }
        CurrentCard(now, now.trackId?.let { tracks[it]?.uri }, vm::togglePlayPause)
        Row(Modifier.fillMaxWidth().padding(start = ScreenEdge, end = ScreenEdge, top = Spacing.l, bottom = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(stringResource(R.string.queue_up_next), Modifier.weight(1f))
            Text(pluralStringResource(R.plurals.track_count, upcoming.size, upcoming.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (now.shuffle && upcoming.isNotEmpty()) {
            Text(stringResource(R.string.queue_shuffle_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = ScreenEdge))
        }
        if (upcoming.isEmpty()) EmptyState(stringResource(R.string.queue_empty))
        LazyColumn(Modifier.weight(1f), state = listState, contentPadding = PaddingValues(bottom = Spacing.s)) {
            itemsIndexed(shown, key = { _, e -> e.key }) { i, e ->
                val t = e.trackId?.let { tracks[it] }
                val dragging = drag.key == e.key
                EditableRow(
                    key = e.key, removeLabel = stringResource(R.string.queue_remove), title = t?.title ?: e.title.orEmpty(), artist = t?.artist ?: e.artist.orEmpty(), artUri = t?.uri,
                    canMove = !now.shuffle,
                    onPlay = { vm.playQueueIndex(e.index) },
                    onRemove = { vm.removeFromQueue(e.index) },
                    onMoveUp = shown.getOrNull(i - 1)?.let { target -> { vm.moveInQueue(e.index, target.index) } },
                    onMoveDown = shown.getOrNull(i + 1)?.let { target -> { vm.moveInQueue(e.index, target.index) } },
                    onDragStart = { drag.start(e.key, upcoming) },
                    onDrag = drag::drag,
                    onDragEnd = { drag.end()?.let { (from, to) -> vm.moveInQueue(from.index, to.index) } },
                    modifier = if (dragging) Modifier.zIndex(1f).graphicsLayer { translationY = drag.offset; shadowElevation = 8f } else Modifier.animateItem(),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = ScreenEdge, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (upcoming.isNotEmpty()) PillButton(stringResource(R.string.queue_clear), vm::clearUpcoming, Modifier.weight(1f))
            PillButton(
                stringResource(R.string.queue_save), { vm.askPlaylist((listOf(now.trackId) + upcoming.map { it.trackId }).mapNotNull { id -> id?.let { tracks[it] } }) },
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun CurrentCard(now: NowPlaying, artUri: String?, onToggle: () -> Unit) {
    val content = MaterialTheme.colorScheme.onBackground
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().padding(start = ScreenEdge, end = Spacing.s, top = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackArt(artUri, 72.dp, shape = MaterialTheme.shapes.small)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(stringResource(R.string.home_playing), style = MaterialTheme.typography.labelMedium, color = secondary)
            Text(now.title.orEmpty(), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val artist = now.artist
            if (!artist.isNullOrBlank()) Text(artist, style = MaterialTheme.typography.bodyMedium, color = secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PlayPauseButton(now.isPlaying, onToggle, 56, Color.Transparent, content)
    }
}
