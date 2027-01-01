package com.musicplayer.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import com.musicplayer.app.R
import com.musicplayer.core.designsystem.icon.ArcticIcons
import com.musicplayer.core.designsystem.theme.TouchTarget
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * Ordem provisória enquanto o dedo arrasta uma linha. Só ao soltar a ordem muda de verdade, com um único
 * movimento. [headers] é a quantidade de itens da lista antes da primeira linha arrastável.
 */
class ReorderState<T : Any>(private val list: LazyListState, private val headers: Int, private val keyOf: (T) -> String) {
    var items by mutableStateOf<List<T>?>(null)
        private set
    var key by mutableStateOf<String?>(null)
        private set
    var offset by mutableFloatStateOf(0f)
        private set
    private var original: List<T> = emptyList()
    private var position = 0

    fun start(startKey: String, current: List<T>) {
        original = current
        items = current
        key = startKey
        offset = 0f
        position = current.indexOfFirst { keyOf(it) == startKey }
    }

    fun drag(delta: Float) {
        val current = items ?: return
        offset += delta
        val visible = list.layoutInfo.visibleItemsInfo
        val me = visible.firstOrNull { it.key == key } ?: return
        // Depois de uma troca, espera o novo layout antes de trocar de novo.
        if (me.index != position + headers) return
        val center = me.offset + offset + me.size / 2f
        val target = visible.firstOrNull { it.index - headers in current.indices && it.key != key && center >= it.offset && center < it.offset + it.size } ?: return
        if (list.firstVisibleItemIndex == me.index || list.firstVisibleItemIndex == target.index) {
            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        }
        items = current.toMutableList().apply { add(target.index - headers, removeAt(me.index - headers)) }
        offset += (me.offset - target.offset).toFloat()
        position = target.index - headers
    }

    /** Devolve (item, item cujo lugar ele ocupou), ou nulo se nada mudou. */
    fun end(): Pair<T, T>? {
        val from = original.firstOrNull { keyOf(it) == key }
        val to = original.getOrNull(position)
        items = null
        key = null
        offset = 0f
        return if (from == null || to == null || keyOf(from) == keyOf(to)) null else from to to
    }
}

/** Linha que se arrasta pela alça, sai com um deslize lateral e oferece as mesmas ações ao leitor de tela. */
@Composable
fun EditableRow(
    key: String, removeLabel: String, title: String, artist: String, artUri: String?, canMove: Boolean,
    onPlay: () -> Unit, onRemove: () -> Unit, onMoveUp: (() -> Unit)?, onMoveDown: (() -> Unit)?,
    onDragStart: () -> Unit, onDrag: (Float) -> Unit, onDragEnd: () -> Unit, modifier: Modifier,
    highlighted: Boolean = false, menu: @Composable () -> Unit = {},
) {
    val swipe = remember(key) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var width by remember { mutableIntStateOf(1) }
    val upLabel = stringResource(R.string.queue_move_up)
    val downLabel = stringResource(R.string.queue_move_down)
    val start by rememberUpdatedState(onDragStart)
    val move by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onDragEnd)
    // Sobre a foto de fundo a linha só fica opaca enquanto se move por cima de algo.
    var dragging by remember { mutableStateOf(false) }
    val rowColor = if (LocalPhotoBackground.current && !dragging && swipe.value == 0f) Color.Transparent else MaterialTheme.colorScheme.background
    Box(modifier.fillMaxWidth().background(rowColor)) {
        if (swipe.value != 0f) {
            Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = ScreenEdge)) {
                Icon(
                    painterResource(ArcticIcons.Close), null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(if (swipe.value > 0) Alignment.CenterStart else Alignment.CenterEnd),
                )
            }
        }
        MediaRow(
            title, artist, onClick = onPlay, artUri = artUri, highlighted = highlighted,
            modifier = Modifier
                .onSizeChanged { width = it.width.coerceAtLeast(1) }
                .graphicsLayer { translationX = swipe.value }
                .background(rowColor)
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
                menu()
                if (canMove) {
                    Box(
                        Modifier.size(TouchTarget.min).pointerInput(key) {
                            detectDragGestures(
                                onDragStart = { dragging = true; start() }, onDragEnd = { dragging = false; end() }, onDragCancel = { dragging = false; end() },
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
