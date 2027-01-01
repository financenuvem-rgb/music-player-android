package com.musicplayer.app.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.musicplayer.app.R
import com.musicplayer.core.designsystem.icon.ArcticIcons
import com.musicplayer.core.designsystem.theme.TouchTarget
import com.musicplayer.core.model.RepeatMode
import com.musicplayer.core.playback.NowPlaying

/** Cores do player: texto claro sobre [background], que vem da capa. */
@Immutable
data class PlayerColors(val content: Color, val secondary: Color, val background: Color) {
    val track get() = content.copy(alpha = 0.3f)
}

private const val SEEK_STEP_MS = 10_000L

/** Play/Pause: círculo de [size] com troca de ícone em 150 ms (seção 9). */
@Composable
fun PlayPauseButton(playing: Boolean, onClick: () -> Unit, size: Int, container: Color, content: Color) {
    val label = stringResource(if (playing) R.string.cd_pause else R.string.cd_play)
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(container).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(playing, animationSpec = tween(150), label = "play") { on ->
            Icon(painterResource(if (on) ArcticIcons.Pause else ArcticIcons.Play), null, tint = content, modifier = Modifier.size((size * 0.55f).dp))
        }
    }
}

/** Anterior e próxima: toque troca a faixa, toque longo volta ou avança 10 s. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SkipButton(icon: Int, label: String, longLabel: String, color: Color, enabled: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    Box(
        Modifier.size(52.dp).clip(CircleShape).combinedClickable(
            role = Role.Button, onLongClickLabel = longLabel,
            onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onLongClick() },
            onClick = { if (enabled) onClick() },
        ).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), null, tint = color, modifier = Modifier.size(40.dp).alpha(if (enabled) 1f else 0.38f)) }
}

/** Estado ligado: ícone mais claro e ponto abaixo, para não depender só da cor. */
@Composable
private fun ToggleButton(icon: Int, label: String, state: String, on: Boolean, colors: PlayerColors, onClick: () -> Unit) {
    Column(
        Modifier.size(width = TouchTarget.min, height = TouchTarget.control).clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label; stateDescription = state },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.size(5.dp)) // mantém o ícone alinhado aos outros controles
        Icon(painterResource(icon), null, tint = if (on) colors.content else colors.secondary)
        Box(Modifier.size(5.dp).background(if (on) colors.content else Color.Transparent, CircleShape))
    }
}

@Composable
fun MainControls(now: NowPlaying, colors: PlayerColors, vm: LibraryViewModel) {
    val on = stringResource(R.string.state_on)
    val off = stringResource(R.string.state_off)
    Row(Modifier.fillMaxWidth().widthIn(max = 480.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        ToggleButton(ArcticIcons.Shuffle, stringResource(R.string.cd_shuffle), if (now.shuffle) on else off, now.shuffle, colors, vm::toggleShuffle)
        SkipButton(ArcticIcons.Previous, stringResource(R.string.cd_previous), stringResource(R.string.cd_rewind), colors.content, true, vm::previous) { vm.seekBy(-SEEK_STEP_MS) }
        PlayPauseButton(now.isPlaying, vm::togglePlayPause, 76, colors.content, colors.background)
        SkipButton(ArcticIcons.Next, stringResource(R.string.cd_next), stringResource(R.string.cd_forward), colors.content, now.hasNext, vm::next) { vm.seekBy(SEEK_STEP_MS) }
        ToggleButton(
            if (now.repeatMode == RepeatMode.ONE) ArcticIcons.RepeatOne else ArcticIcons.Repeat, stringResource(R.string.cd_repeat),
            stringResource(when (now.repeatMode) { RepeatMode.OFF -> R.string.state_off; RepeatMode.ALL -> R.string.repeat_all; RepeatMode.ONE -> R.string.repeat_one }),
            now.repeatMode != RepeatMode.OFF, colors, vm::cycleRepeat,
        )
    }
}

/** Barra fina que engrossa ao tocar e mostra o tempo sob o dedo enquanto arrasta. */
@Composable
fun SeekBar(positionMs: Long, durationMs: Long, colors: PlayerColors, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val duration = durationMs.coerceAtLeast(1)
    val fraction = drag ?: (positionMs.toFloat() / duration).coerceIn(0f, 1f)
    val shownMs = if (drag != null) (fraction * duration).toLong() else positionMs
    val currentDuration by rememberUpdatedState(duration)
    val currentSeek by rememberUpdatedState(onSeek)
    val label = stringResource(R.string.cd_progress)
    val stateText = stringResource(R.string.progress_state, formatTime(shownMs), formatTime(durationMs))
    Column(modifier) {
        Canvas(
            Modifier.fillMaxWidth().height(32.dp)
                .semantics {
                    contentDescription = label
                    stateDescription = stateText
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                    setProgress { target -> currentSeek((target.coerceIn(0f, 1f) * currentDuration).toLong()); true }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        fun at(x: Float) = (x / size.width).coerceIn(0f, 1f)
                        down.consume()
                        var value = at(down.position.x)
                        drag = value
                        var released = false
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            value = at(change.position.x)
                            if (!change.pressed) { released = true; break }
                            drag = value
                            change.consume()
                        }
                        if (released) currentSeek((value * currentDuration).toLong())
                        drag = null
                    }
                },
        ) {
            val h = (if (drag != null) 6.dp else 3.dp).toPx()
            val top = (size.height - h) / 2
            val radius = CornerRadius(h / 2)
            drawRoundRect(colors.track, Offset(0f, top), Size(size.width, h), radius)
            drawRoundRect(colors.content, Offset(0f, top), Size(size.width * fraction, h), radius)
            val knob = (if (drag != null) 9.dp else 6.5.dp).toPx()
            drawCircle(colors.content, knob, Offset((size.width * fraction).coerceIn(knob, size.width - knob), size.height / 2))
        }
        Row(Modifier.fillMaxWidth()) {
            Text(formatTime(shownMs), style = MaterialTheme.typography.labelMedium, color = if (drag != null) colors.content else colors.secondary, modifier = Modifier.weight(1f))
            Text("−" + formatTime(durationMs - shownMs), style = MaterialTheme.typography.labelMedium, color = colors.secondary)
        }
    }
}

@Composable
fun FavoriteButton(on: Boolean, color: Color, onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val label = stringResource(R.string.cd_favorite)
    val state = stringResource(if (on) R.string.state_on else R.string.state_off)
    Box(
        Modifier.size(TouchTarget.min).clip(CircleShape)
            .clickable(role = Role.Button) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onClick() }
            .semantics { contentDescription = label; stateDescription = state },
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(on, animationSpec = tween(150), label = "favorito") { filled ->
            Icon(painterResource(if (filled) ArcticIcons.FavoriteFilled else ArcticIcons.Favorite), null, tint = color, modifier = Modifier.size(28.dp))
        }
    }
}

/** Ação da linha secundária: só o ícone, com [text] embaixo quando há um estado para mostrar. */
@Composable
fun SecondaryAction(icon: Int, label: String, color: Color, onClick: () -> Unit, modifier: Modifier = Modifier, text: String? = null) {
    Column(
        modifier.clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label }.heightIn(min = TouchTarget.min).padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Icon(painterResource(icon), null, tint = color)
        if (text != null) Text(text, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
    }
}
