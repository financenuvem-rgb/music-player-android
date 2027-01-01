package com.musicplayer.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musicplayer.app.R
import com.musicplayer.core.designsystem.icon.ArcticIcons
import com.musicplayer.core.designsystem.theme.Spacing
import com.musicplayer.core.designsystem.theme.TouchTarget
import com.musicplayer.core.model.Track

/** Margem lateral das telas (visual aprovado). */
internal val ScreenEdge = 20.dp

internal fun formatTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/** "42 min" ou "2 h 51 min"; nunca zero. */
@Composable
internal fun durationText(ms: Long): String {
    val minutes = (ms / 60_000).toInt()
    return if (minutes >= 60) stringResource(R.string.duration_hours, minutes / 60, minutes % 60) else stringResource(R.string.duration_minutes, minutes.coerceAtLeast(1))
}

@Composable
fun ScreenTitle(text: String, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = ScreenEdge, end = Spacing.s, top = Spacing.m, bottom = Spacing.s).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        actions()
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground,
        modifier = modifier.semantics { heading() },
    )
}

@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier.padding(ScreenEdge))
}

@Composable
fun SmallIconButton(icon: Int, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onBackground) {
    IconButton(onClick = onClick, modifier = modifier.size(TouchTarget.min)) { Icon(painterResource(icon), description, tint = tint) }
}

/** Linha de 66 dp com capa, título e subtítulo. Cresce com fontes grandes. */
@Composable
fun MediaRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    artUri: String? = null,
    icon: Int? = null,
    artShape: Shape = MaterialTheme.shapes.extraSmall,
    highlighted: Boolean = false,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 66.dp).padding(start = ScreenEdge, end = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(Modifier.size(52.dp).clip(artShape).background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
                Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.onSurface)
            }
        } else {
            TrackArt(artUri, 52.dp, shape = artShape)
        }
        Column(Modifier.weight(1f).padding(start = 14.dp, top = 6.dp, bottom = 6.dp)) {
            Text(
                title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (highlighted) highlightColor() else MaterialTheme.colorScheme.onBackground,
                fontWeight = if (highlighted && LocalPhotoBackground.current) FontWeight.Bold else null,
            )
            if (subtitle.isNotEmpty()) Text(
                subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        trailing()
    }
}

@Composable
fun TrackRow(track: Track, playing: Boolean, vm: LibraryViewModel, onClick: () -> Unit, modifier: Modifier = Modifier) {
    MediaRow(
        title = track.title, subtitle = listOfNotNull(track.artist, track.album).joinToString(" · "), onClick = onClick,
        modifier = modifier, artUri = track.uri, highlighted = playing, trailing = { TrackMenu(track, vm) },
    )
}

/** Ações da faixa. [onRemove] aparece dentro de uma lista. Edição e compartilhamento entram com as fases seguintes. */
@Composable
fun TrackMenu(track: Track, vm: LibraryViewModel, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant, onNavigate: () -> Unit = {}, queueActions: Boolean = true, onRemove: (() -> Unit)? = null) {
    var open by remember { mutableStateOf(false) }
    Box {
        SmallIconButton(ArcticIcons.More, stringResource(R.string.cd_more_options, track.title), { open = true }, tint = tint)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            @Composable fun action(text: Int, run: () -> Unit) =
                DropdownMenuItem(text = { Text(stringResource(text), style = MaterialTheme.typography.labelLarge) }, onClick = { open = false; run() })
            if (queueActions) {
                // No aleatório o player sorteia a posição, então "tocar a seguir" não seria verdade.
                val now by vm.nowPlaying.collectAsStateWithLifecycle()
                if (!now.shuffle) action(R.string.action_play_next) { vm.playNext(track) }
                action(R.string.action_add_to_queue) { vm.addToQueue(track) }
            }
            action(R.string.action_add_to_playlist) { vm.askPlaylist(listOf(track)) }
            if (onRemove != null) action(R.string.playlist_remove, onRemove)
            action(R.string.action_trim) { vm.openTrim(track) }
            if (!track.album.isNullOrBlank()) action(R.string.action_go_to_album) { vm.openAlbumOf(track); onNavigate() }
            if (!(track.albumArtist ?: track.artist).isNullOrBlank()) action(R.string.action_go_to_artist) { vm.openArtistOf(track); onNavigate() }
        }
    }
}

/** Botão de texto de 48 dp: cor do texto no principal, cinza nos demais. */
@Composable
fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: Int? = null, primary: Boolean = false, enabled: Boolean = true) {
    val container = if (primary) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.surfaceVariant
    val content = if (primary) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onSurface
    Row(
        modifier.clip(MaterialTheme.shapes.medium).background(container).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = TouchTarget.min).padding(horizontal = Spacing.m),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(painterResource(icon), null, tint = content, modifier = Modifier.size(22.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = content, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Escolha única em segmentos (tema, layout do player). */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceVariant).padding(Spacing.xs).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier.weight(1f).clip(MaterialTheme.shapes.small)
                    .background(if (on) MaterialTheme.colorScheme.tertiary else Color.Transparent)
                    .selectable(selected = on, role = Role.RadioButton, onClick = { onSelect(value) })
                    .heightIn(min = TouchTarget.min).padding(horizontal = Spacing.xs),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (on) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
