package com.musicplayer.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musicplayer.app.R
import com.musicplayer.core.designsystem.icon.ArcticIcons
import com.musicplayer.core.designsystem.theme.Spacing
import com.musicplayer.core.playback.NowPlaying

@Composable
fun SearchScreen(vm: LibraryViewModel, now: NowPlaying) {
    val query by vm.query.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    Column(Modifier.statusBarsPadding().imePadding()) {
        ScreenTitle(stringResource(R.string.tab_search))
        SearchField(query, vm::search)
        val r = results
        if (query.isBlank() || r == null) return@Column
        if (r.isEmpty) { EmptyState(stringResource(R.string.search_empty)); return@Column }
        LazyColumn(contentPadding = PaddingValues(bottom = Spacing.m)) {
            val header: (Int) -> Unit = { label ->
                item(key = "h$label") { SectionTitle(stringResource(label), Modifier.padding(start = ScreenEdge, top = Spacing.m, bottom = Spacing.xs)) }
            }
            // Artistas e álbuns são poucos e vêm antes quando há muitas músicas; senão, a ordem do visual aprovado.
            val songsLast = r.songs.size > MANY_SONGS
            fun songs() {
                if (r.songs.isEmpty()) return
                header(R.string.tab_songs)
                itemsIndexed(r.songs, key = { _, t -> "t${t.id}" }) { i, t -> TrackRow(t, now.trackId == t.id, vm, onClick = { vm.play(r.songs, i) }) }
            }
            if (!songsLast) songs()
            if (r.albums.isNotEmpty()) {
                header(R.string.tab_albums)
                items(r.albums, key = { "a${it.key}" }) { a ->
                    MediaRow(a.name, listOfNotNull(a.artist, a.year?.toString()).joinToString(" · "), onClick = { vm.openAlbum(a) }, artUri = a.artUri)
                }
            }
            if (r.artists.isNotEmpty()) {
                header(R.string.tab_artists)
                items(r.artists, key = { "p${it.key}" }) { a ->
                    MediaRow(a.name, pluralStringResource(R.plurals.track_count, a.trackCount, a.trackCount), onClick = { vm.openArtist(a) }, artUri = a.artUri, artShape = CircleShape)
                }
            }
            if (songsLast) songs()
        }
    }
}

private const val MANY_SONGS = 8

@Composable
internal fun SearchField(query: String, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    val hint = stringResource(R.string.search_hint)
    BasicTextField(
        value = query, onValueChange = onChange, singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenEdge, vertical = Spacing.s).semantics { contentDescription = hint },
        decorationBox = { field ->
            Row(
                Modifier.background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.medium)
                    .border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium).heightIn(min = 56.dp).padding(start = Spacing.m, end = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(ArcticIcons.Search), null, tint = MaterialTheme.colorScheme.primary)
                Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    if (query.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    field()
                }
                if (query.isNotEmpty()) SmallIconButton(ArcticIcons.Close, stringResource(R.string.cd_clear_search), { onChange("") }, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
    )
}
