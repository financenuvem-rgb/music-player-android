package com.musicplayer.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musicplayer.app.R
import com.musicplayer.core.designsystem.icon.ArcticIcons
import com.musicplayer.core.designsystem.theme.CoverTones
import com.musicplayer.core.designsystem.theme.Spacing
import com.musicplayer.core.designsystem.theme.TouchTarget
import com.musicplayer.core.model.AlbumSummary
import com.musicplayer.core.playback.NowPlaying

@Composable
fun HomeScreen(vm: LibraryViewModel, now: NowPlaying, artUri: String?, onOpenPlayer: () -> Unit) {
    val played by vm.recentlyPlayed.collectAsStateWithLifecycle()
    val added by vm.recentlyAdded.collectAsStateWithLifecycle()
    val indexing by vm.indexing.collectAsStateWithLifecycle()
    LazyColumn(
        Modifier.statusBarsPadding(),
        contentPadding = PaddingValues(bottom = Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.l),
    ) {
        item { ScreenTitle(stringResource(R.string.tab_home)) }
        if (now.title != null) item { ContinueCard(now, artUri, onOpenPlayer, vm::togglePlayPause) }
        if (played.isNotEmpty()) item { Shelf(stringResource(R.string.shelf_recently_played), played, vm::openAlbum) }
        if (added.isNotEmpty()) item { Shelf(stringResource(R.string.shelf_recently_added), added, vm::openAlbum) }
        if (played.isEmpty() && added.isEmpty()) {
            item { EmptyState(stringResource(if (indexing) R.string.library_scanning else R.string.library_empty)) }
        }
    }
}

/** Parte do cartão ocupada pelo texto. */
private const val TEXT_SHARE = 0.56f

@Composable
private fun ContinueCard(now: NowPlaying, artUri: String?, onOpen: () -> Unit, onToggle: () -> Unit) {
    val cover by rememberCover(artUri, 176.dp)
    val tones = cover?.tones ?: CoverTones.Default
    val secondary = Color(CoverTones.onDeepSecondary)
    // O texto define a altura; a capa só preenche o que sobra, qualquer que seja o tamanho da imagem.
    Box(Modifier.padding(horizontal = ScreenEdge).fillMaxWidth().clip(MaterialTheme.shapes.large).background(Color(tones.deep)).clickable(onClick = onOpen)) {
        CoverBox(artUri, 176.dp, Modifier.matchParentSize().wrapContentWidth(Alignment.End).fillMaxWidth(1f - TEXT_SHARE), RectangleShape)
        Column(Modifier.fillMaxWidth(TEXT_SHARE).heightIn(min = 200.dp).padding(ScreenEdge)) {
            Text(stringResource(if (now.isPlaying) R.string.home_playing else R.string.home_continue), style = MaterialTheme.typography.labelMedium, color = secondary)
            Spacer(Modifier.height(6.dp))
            Text(now.album ?: now.title.orEmpty(), style = MaterialTheme.typography.headlineSmall, color = Color(CoverTones.onDeep), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(Spacing.xs))
            Text(
                if (now.shuffle || now.queueSize < 2) now.title.orEmpty() else stringResource(R.string.queue_position, now.queueIndex + 1, now.queueSize),
                style = MaterialTheme.typography.bodySmall, color = secondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(Spacing.l))
            Row(
                Modifier.clip(CircleShape).background(Color(tones.accent)).clickable(role = Role.Button, onClick = onToggle)
                    .heightIn(min = TouchTarget.min).padding(start = 12.dp, end = 18.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(painterResource(if (now.isPlaying) ArcticIcons.Pause else ArcticIcons.Play), null, tint = Color(CoverTones.onAccent))
                Text(stringResource(if (now.isPlaying) R.string.cd_pause else R.string.home_resume), style = MaterialTheme.typography.labelLarge, color = Color(CoverTones.onAccent), maxLines = 1)
            }
        }
    }
}

@Composable
private fun Shelf(title: String, albums: List<AlbumSummary>, onOpen: (AlbumSummary) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle(title, Modifier.padding(horizontal = ScreenEdge))
        LazyRow(contentPadding = PaddingValues(horizontal = ScreenEdge), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(albums, key = { it.key }) { a ->
                Column(Modifier.width(140.dp).clip(MaterialTheme.shapes.medium).clickable { onOpen(a) }) {
                    TrackArt(a.artUri, 140.dp, shape = MaterialTheme.shapes.medium)
                    Text(a.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = Spacing.xs, end = Spacing.xs, top = Spacing.s))
                    Text(a.artist.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = Spacing.xs, end = Spacing.xs, bottom = Spacing.s))
                }
            }
        }
    }
}
