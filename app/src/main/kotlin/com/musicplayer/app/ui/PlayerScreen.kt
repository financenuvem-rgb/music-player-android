package com.musicplayer.app.ui

import android.app.Activity
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musicplayer.app.R
import com.musicplayer.core.designsystem.icon.ArcticIcons
import com.musicplayer.core.designsystem.theme.CoverTones
import com.musicplayer.core.designsystem.theme.Spacing
import com.musicplayer.core.designsystem.theme.isDark
import com.musicplayer.core.model.PlayerLayout
import com.musicplayer.core.model.Track
import com.musicplayer.core.playback.NowPlaying
import com.musicplayer.core.playback.SleepTimerState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PlayerScreen(vm: LibraryViewModel, now: NowPlaying, track: Track?, onClose: () -> Unit, onOpenQueue: () -> Unit, covered: Boolean) {
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val immersive = prefs.playerLayout == PlayerLayout.IMMERSIVE
    val dark = prefs.themeMode.isDark()
    val cover by rememberCover(track?.uri, 400.dp)
    val tones = cover?.tones ?: CoverTones.Default
    val scheme = MaterialTheme.colorScheme
    val colors = if (immersive) {
        PlayerColors(Color(CoverTones.onDeep), Color(CoverTones.onDeepSecondary), Color(tones.accent), Color(CoverTones.onAccent), Color.White.copy(alpha = 0.3f))
    } else {
        PlayerColors(scheme.onBackground, scheme.onSurfaceVariant, scheme.primary, scheme.onPrimary, scheme.outline.copy(alpha = 0.4f))
    }
    // Ícones claros só com fundo escuro ou capa atrás deles; com a fila por cima vale o tema.
    LightStatusIcons(light = !covered && (immersive || cover != null), darkTheme = dark)

    val background = Color(if (immersive) tones.deep else if (dark) tones.dark else tones.light)
    Box(Modifier.fillMaxSize().blockTouches().background(background)) {
        if (immersive) {
            cover?.let { c ->
                // Miniatura de 8 × 8 esticada: desfoque leve para a GPU e igual em todas as versões do Android.
                Image(c.blurred, null, contentScale = ContentScale.Crop, filterQuality = FilterQuality.High, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Color(tones.deep).copy(alpha = 0.78f)))
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val screenWidth = maxWidth
            val landscape = screenWidth > maxHeight
            if (landscape) {
                val side = maxHeight
                Row {
                    SwipeCover(track?.uri, vm, now, Modifier.width(side).fillMaxHeight().padding(Spacing.l), MaterialTheme.shapes.large)
                    Controls(vm, now, track, colors, onClose, onOpenQueue, Modifier.weight(1f).heightIn(min = side).statusBarsPadding().navigationBarsPadding(), showClose = true)
                }
            } else {
                val coverHeight = (maxHeight * if (maxHeight < 640.dp) 0.38f else 0.5f).coerceAtMost(maxWidth * 1.15f)
                val rest = maxHeight - coverHeight
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (immersive) {
                        Box(Modifier.fillMaxWidth().height(coverHeight).statusBarsPadding().padding(top = 64.dp), contentAlignment = Alignment.Center) {
                            val edge = minOf(coverHeight - 104.dp, screenWidth - 72.dp)
                            SwipeCover(track?.uri, vm, now, Modifier.size(edge), MaterialTheme.shapes.large)
                        }
                    } else {
                        SwipeCover(track?.uri, vm, now, Modifier.fillMaxWidth().height(coverHeight), RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
                    }
                    Controls(vm, now, track, colors, onClose, onOpenQueue, Modifier.fillMaxWidth().heightIn(min = rest).navigationBarsPadding(), showClose = false)
                }
                if (cover != null && !immersive) Box(Modifier.fillMaxWidth().height(96.dp).background(Brush.verticalGradient(listOf(CoverButtonScrim, Color.Transparent))))
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    CoverIconButton(ArcticIcons.ExpandMore, stringResource(R.string.cd_close_player), onClose)
                    if (track != null) Box(Modifier.background(CoverButtonScrim, RoundedCornerShape(50))) { TrackMenu(track, vm, tint = Color.White, onNavigate = onClose, queueActions = false) }
                }
            }
        }
    }
}

@Composable
private fun LightStatusIcons(light: Boolean, darkTheme: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, light, darkTheme) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.isAppearanceLightStatusBars = !light && !darkTheme
        onDispose { controller?.isAppearanceLightStatusBars = !darkTheme }
    }
}

/** Deslizar a capa para os lados troca de faixa. */
@Composable
private fun SwipeCover(uri: String?, vm: LibraryViewModel, now: NowPlaying, modifier: Modifier, shape: Shape) {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val threshold = with(LocalDensity.current) { 72.dp.toPx() }
    CoverBox(
        uri, 400.dp,
        modifier.graphicsLayer { translationX = offset.value }.draggable(
            orientation = Orientation.Horizontal,
            state = rememberDraggableState { d -> scope.launch { offset.snapTo(offset.value + d) } },
            onDragStopped = {
                if (offset.value < -threshold && now.hasNext) vm.next() else if (offset.value > threshold) vm.previous()
                scope.launch { offset.animateTo(0f) }
            },
        ),
        shape,
    )
}

@Composable
private fun Controls(
    vm: LibraryViewModel, now: NowPlaying, track: Track?, colors: PlayerColors, onClose: () -> Unit, onOpenQueue: () -> Unit, modifier: Modifier, showClose: Boolean,
) {
    val favorite by vm.isFavorite.collectAsStateWithLifecycle()
    val timer by vm.timer.collectAsStateWithLifecycle()
    var timerOpen by rememberSaveable { mutableStateOf(false) }
    Column(modifier.padding(horizontal = Spacing.l, vertical = Spacing.m), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.padding(top = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    now.title.orEmpty(), style = MaterialTheme.typography.headlineMedium, color = colors.content, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    listOfNotNull(now.artist, now.album).joinToString(" · "), style = MaterialTheme.typography.bodyLarge, color = colors.secondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (now.trackId != null) FavoriteButton(favorite, colors.accent, vm::toggleFavorite)
            if (showClose) SmallIconButton(ArcticIcons.ExpandMore, stringResource(R.string.cd_close_player), onClose, tint = colors.content)
        }
        SeekBar(now.positionMs, now.durationMs, colors, vm::seekTo, Modifier.padding(vertical = Spacing.s))
        MainControls(now, colors, vm)
        Row(Modifier.fillMaxWidth().padding(top = Spacing.s)) {
            SecondaryAction(ArcticIcons.Queue, stringResource(R.string.queue_title), colors.secondary, onOpenQueue, Modifier.weight(1f))
            SecondaryAction(
                ArcticIcons.PlaylistAdd, stringResource(R.string.tab_playlists), colors.secondary, { track?.let { vm.askPlaylist(listOf(it)) } }, Modifier.weight(1f),
            )
            val active = timer != SleepTimerState.Off
            SecondaryAction(
                if (active) ArcticIcons.TimerFilled else ArcticIcons.Timer, timerLabel(timer), if (active) colors.accent else colors.secondary,
                { timerOpen = true }, Modifier.weight(1f),
            )
        }
    }
    if (timerOpen) TimerDialog(timer, vm) { timerOpen = false }
}

@Composable
private fun timerLabel(state: SleepTimerState): String = when (state) {
    SleepTimerState.Off -> stringResource(R.string.timer_title)
    SleepTimerState.EndOfTrack -> stringResource(R.string.timer_end_of_track_short)
    is SleepTimerState.At -> {
        val remaining by produceState(state.remainingMs(), state) { while (true) { value = state.remainingMs(); delay(1_000) } }
        formatTime(remaining)
    }
}

@Composable
private fun TimerDialog(state: SleepTimerState, vm: LibraryViewModel, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.timer_dialog_title), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                listOf(listOf(15, 30), listOf(45, 60)).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        pair.forEach { m -> PillButton(stringResource(R.string.duration_minutes, m), { vm.startTimer(m); onDismiss() }, Modifier.weight(1f)) }
                    }
                }
                PillButton(stringResource(R.string.timer_end_of_track), { vm.startTimerEndOfTrack(); onDismiss() }, Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
        dismissButton = {
            if (state != SleepTimerState.Off) TextButton(onClick = { vm.cancelTimer(); onDismiss() }) { Text(stringResource(R.string.timer_cancel)) }
        },
    )
}
