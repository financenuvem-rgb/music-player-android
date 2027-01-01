package com.musicplayer.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicplayer.app.R
import com.musicplayer.core.designsystem.icon.ArcticIcons
import com.musicplayer.core.designsystem.theme.Spacing
import com.musicplayer.core.model.Track
import com.musicplayer.core.playback.NowPlaying

/** Fundo dos botões sobre a capa: garante contraste do ícone branco com qualquer imagem. */
internal val CoverButtonScrim = Color(0x9E091828)

@Composable
fun CoverIconButton(icon: Int, description: String, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).background(CoverButtonScrim), contentAlignment = Alignment.Center) {
        SmallIconButton(icon, description, onClick, tint = Color.White)
    }
}

/** Escurece o topo da capa para os ícones claros da barra de status. */
@Composable
fun CoverTopScrim() = Box(Modifier.fillMaxWidth().height(96.dp).background(Brush.verticalGradient(listOf(CoverButtonScrim, Color.Transparent))))

/** Avisa a tela principal que há uma imagem escura sob a barra de status. */
@Composable
fun ReportLightIcons(light: Boolean, onChange: (Boolean) -> Unit) {
    DisposableEffect(light) {
        onChange(light)
        onDispose { onChange(false) }
    }
}

@Composable
fun DetailScreen(d: Detail, now: NowPlaying, vm: LibraryViewModel, onLightIcons: (Boolean) -> Unit) {
    // Em telas baixas a capa encolhe para os botões aparecerem sem rolar.
    val coverHeight = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height * 0.36f).toDp() }.coerceIn(140.dp, 300.dp)
    val discs = d.tracks.mapNotNull { it.discNo }.distinct().size > 1
    val list = rememberLazyListState()
    val cover by rememberCover(d.artUri, 400.dp)
    val underBar by remember { derivedStateOf { list.firstVisibleItemIndex == 0 } }
    ReportLightIcons(cover != null && underBar, onLightIcons)
    LazyColumn(state = list, contentPadding = PaddingValues(bottom = Spacing.m)) {
        item {
            Box {
                CoverBox(d.artUri, 400.dp, Modifier.fillMaxWidth().height(coverHeight), RectangleShape)
                if (cover != null) CoverTopScrim()
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    CoverIconButton(ArcticIcons.Back, stringResource(R.string.cd_back), vm::closeDetail)
                    CoverIconButton(ArcticIcons.PlaylistAdd, stringResource(R.string.action_add_to_playlist)) { vm.askPlaylist(d.tracks) }
                }
            }
        }
        item {
            Column(Modifier.padding(start = ScreenEdge, end = ScreenEdge, top = ScreenEdge, bottom = Spacing.s)) {
                Text(d.title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                val minutes = (d.tracks.sumOf { it.durationMs } / 60_000).toInt()
                val info = listOfNotNull(
                    d.subtitle, d.year?.toString(), pluralStringResource(R.plurals.track_count, d.tracks.size, d.tracks.size),
                    if (minutes >= 60) stringResource(R.string.duration_hours, minutes / 60, minutes % 60) else stringResource(R.string.duration_minutes, minutes.coerceAtLeast(1)),
                )
                Text(info.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.padding(top = Spacing.m), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PillButton(stringResource(R.string.cd_play), { if (d.tracks.isNotEmpty()) vm.play(d.tracks, 0) }, Modifier.weight(1f), ArcticIcons.Play, primary = true)
                    PillButton(stringResource(R.string.action_shuffle_all), { vm.shuffleAll(d.tracks) }, Modifier.weight(1f), ArcticIcons.Shuffle)
                }
            }
        }
        itemsIndexed(d.tracks, key = { _, t -> t.id }) { i, t ->
            if (d.kind != DetailKind.ALBUM) {
                TrackRow(t, now.trackId == t.id, vm, onClick = { vm.play(d.tracks, i) })
            } else {
                Column {
                    if (discs && (i == 0 || d.tracks[i - 1].discNo != t.discNo)) {
                        SectionTitle(stringResource(R.string.disc_number, t.discNo ?: 1), Modifier.padding(horizontal = ScreenEdge, vertical = Spacing.s))
                    }
                    AlbumTrackRow(t, t.trackNo ?: (i + 1), now.trackId == t.id, vm) { vm.play(d.tracks, i) }
                }
            }
        }
    }
}

@Composable
private fun AlbumTrackRow(t: Track, number: Int, playing: Boolean, vm: LibraryViewModel, onClick: () -> Unit) {
    val color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 52.dp).padding(start = ScreenEdge, end = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(38.dp)) {
            if (playing) Icon(painterResource(ArcticIcons.NowPlaying), stringResource(R.string.home_playing), tint = color, modifier = Modifier.size(20.dp))
            else Text(number.toString(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(t.title, style = MaterialTheme.typography.bodyLarge, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(formatTime(t.durationMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = Spacing.s))
        TrackMenu(t, vm)
    }
}
