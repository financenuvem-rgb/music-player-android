package com.musicplayer.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musicplayer.app.R
import com.musicplayer.core.designsystem.icon.ArcticIcons
import com.musicplayer.core.designsystem.theme.Spacing
import com.musicplayer.core.designsystem.theme.TouchTarget
import com.musicplayer.core.playback.NowPlaying
import com.musicplayer.core.playback.QueueEntry
import kotlin.math.abs
import kotlinx.coroutines.launch

@Composable
fun QueueScreen(vm: LibraryViewModel, now: NowPlaying, onBack: () -> Unit) {
    val upcoming by vm.upcoming.collectAsStateWithLifecycle()
    val tracks by vm.tracksById.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val drag = remember(listState) { QueueDragState(listState) }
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
                QueueRow(
                    entry = e, title = t?.title ?: e.title.orEmpty(), artist = t?.artist ?: e.artist.orEmpty(), artUri = t?.uri,
                    canMove = !now.shuffle,
                    onPlay = { vm.playQueueIndex(e.index) },
                    onRemove = { vm.removeFromQueue(e.index) },
                    onMoveUp = shown.getOrNull(i - 1)?.let { target -> { vm.moveInQueue(e.index, target.index) } },
                    onMoveDown = shown.getOrNull(i + 1)?.let { target -> { vm.moveInQueue(e.index, target.index) } },
                    onDragStart = { drag.start(e.key, upcoming) },
                    onDrag = drag::drag,
                    onDragEnd = { drag.end()?.let { (from, to) -> vm.moveInQueue(from, to) } },
                    modifier = if (dragging) Modifier.zIndex(1f).graphicsLayer { translationY = drag.offset; shadowElevation = 8f } else Modifier.animateItem(),
                )
            }
        }
        if (upcoming.isNotEmpty()) PillButton(stringResource(R.string.queue_clear), vm::clearUpcoming, Modifier.fillMaxWidth().padding(horizontal = ScreenEdge, vertical = 12.dp))
    }
}

/** Ordem provisória enquanto o dedo arrasta. Só ao soltar a fila do serviço muda, com um único movimento. */
private class QueueDragState(private val list: LazyListState) {
    var items by mutableStateOf<List<QueueEntry>?>(null)
        private set
    var key by mutableStateOf<String?>(null)
        private set
    var offset by mutableFloatStateOf(0f)
        private set
    private var original: List<QueueEntry> = emptyList()
    private var position by mutableIntStateOf(0)

    fun start(startKey: String, current: List<QueueEntry>) {
        original = current
        items = current
        key = startKey
        offset = 0f
        position = current.indexOfFirst { it.key == startKey }
    }

    fun drag(delta: Float) {
        val current = items ?: return
        offset += delta
        val visible = list.layoutInfo.visibleItemsInfo
        val me = visible.firstOrNull { it.key == key } ?: return
        // Depois de uma troca, espera o novo layout antes de trocar de novo.
        if (me.index != position) return
        val center = me.offset + offset + me.size / 2f
        val target = visible.firstOrNull { it.key != key && center >= it.offset && center < it.offset + it.size } ?: return
        if (list.firstVisibleItemIndex == me.index || list.firstVisibleItemIndex == target.index) {
            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        }
        items = current.toMutableList().apply { add(target.index, removeAt(me.index)) }
        offset += (me.offset - target.offset).toFloat()
        position = target.index
    }

    /** Devolve (origem, destino) na lista do player, ou nulo se nada mudou. */
    fun end(): Pair<Int, Int>? {
        val from = original.firstOrNull { it.key == key }
        val to = original.getOrNull(position)
        items = null
        key = null
        offset = 0f
        return if (from == null || to == null || from.index == to.index) null else from.index to to.index
    }
}

@Composable
private fun CurrentCard(now: NowPlaying, artUri: String?, onToggle: () -> Unit) {
    val content = MaterialTheme.colorScheme.onPrimary
    Row(
        Modifier.padding(horizontal = 12.dp).fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.primary).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackArt(artUri, 72.dp, shape = MaterialTheme.shapes.small)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(stringResource(R.string.home_playing), style = MaterialTheme.typography.labelMedium, color = content)
            Text(now.title.orEmpty(), style = MaterialTheme.typography.titleLarge, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val artist = now.artist
            if (!artist.isNullOrBlank()) Text(artist, style = MaterialTheme.typography.bodyMedium, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PlayPauseButton(now.isPlaying, onToggle, 56, MaterialTheme.colorScheme.primary, content)
    }
}

@Composable
private fun QueueRow(
    entry: QueueEntry, title: String, artist: String, artUri: String?, canMove: Boolean,
    onPlay: () -> Unit, onRemove: () -> Unit, onMoveUp: (() -> Unit)?, onMoveDown: (() -> Unit)?,
    onDragStart: () -> Unit, onDrag: (Float) -> Unit, onDragEnd: () -> Unit, modifier: Modifier,
) {
    val swipe = remember(entry.key) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var width by remember { mutableIntStateOf(1) }
    val removeLabel = stringResource(R.string.queue_remove)
    val upLabel = stringResource(R.string.queue_move_up)
    val downLabel = stringResource(R.string.queue_move_down)
    val start by rememberUpdatedState(onDragStart)
    val move by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onDragEnd)
    Box(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        if (swipe.value != 0f) {
            Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = ScreenEdge)) {
                Icon(
                    painterResource(ArcticIcons.Close), null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(if (swipe.value > 0) Alignment.CenterStart else Alignment.CenterEnd),
                )
            }
        }
        MediaRow(
            title, artist, onClick = onPlay, artUri = artUri,
            modifier = Modifier
                .onSizeChanged { width = it.width.coerceAtLeast(1) }
                .graphicsLayer { translationX = swipe.value }
                .background(MaterialTheme.colorScheme.background)
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { d -> scope.launch { swipe.snapTo(swipe.value + d) } },
                    onDragStopped = {
                        scope.launch {
                            if (abs(swipe.value) > width * 0.4f) {
                                swipe.animateTo(if (swipe.value > 0) width.toFloat() else -width.toFloat())
                                onRemove()
                                swipe.snapTo(0f) // outra faixa igual pode herdar a mesma chave
                            } else {
                                swipe.animateTo(0f)
                            }
                        }
                    },
                )
                .semantics {
                    customActions = buildList {
                        if (canMove && onMoveUp != null) add(CustomAccessibilityAction(upLabel) { onMoveUp(); true })
                        if (canMove && onMoveDown != null) add(CustomAccessibilityAction(downLabel) { onMoveDown(); true })
                        add(CustomAccessibilityAction(removeLabel) { onRemove(); true })
                    }
                },
            trailing = {
                if (canMove) {
                    Box(
                        Modifier.size(TouchTarget.min).pointerInput(entry.key) {
                            detectDragGestures(
                                onDragStart = { start() }, onDragEnd = { end() }, onDragCancel = { end() },
                                onDrag = { change, amount -> change.consume(); move(amount.y) },
                            )
                        },
                        contentAlignment = Alignment.Center,
                    ) { Icon(painterResource(ArcticIcons.DragHandle), null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            },
        )
    }
}
