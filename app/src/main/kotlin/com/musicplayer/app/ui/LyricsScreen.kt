package com.musicplayer.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musicplayer.app.R
import com.musicplayer.core.data.LyricsLookup
import com.musicplayer.core.designsystem.icon.ArcticIcons
import com.musicplayer.core.designsystem.theme.ArcticTheme
import com.musicplayer.core.designsystem.theme.CoverTones
import com.musicplayer.core.designsystem.theme.Spacing
import com.musicplayer.core.model.Lyrics
import com.musicplayer.core.model.LyricsSync
import com.musicplayer.core.model.ThemeMode
import com.musicplayer.core.model.Track
import com.musicplayer.core.playback.NowPlaying
import kotlinx.coroutines.delay

private const val SHIFT_MS = 500L

/** Letra da música: passa sozinha quando tem tempo marcado. Também é onde se cola, edita e marca o tempo. */
@Composable
fun LyricsScreen(library: LibraryViewModel, now: NowPlaying, track: Track?, active: Boolean, onBack: () -> Unit) {
    val vm: LyricsViewModel = hiltViewModel()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val cover by rememberCover(track?.uri, 400.dp)
    val background = Color((cover?.tones ?: CoverTones.Default).deep)
    val colors = PlayerColors(Color(CoverTones.onDeep), Color(CoverTones.onDeepSecondary), background)
    val draft = vm.draft
    val sync = vm.sync
    var discarding by rememberSaveable { mutableStateOf(false) }
    val leave: () -> Unit = {
        when {
            draft?.changed == true || (sync != null && sync.sync.marks.isNotEmpty()) -> discarding = true
            draft != null || sync != null -> vm.discard()
            else -> onBack()
        }
    }
    BackHandler(enabled = active, onBack = leave)
    KeepScreenOn(now.isPlaying)

    // Escura nos dois temas, como o player.
    ArcticTheme(ThemeMode.DARK) {
        Column(Modifier.fillMaxSize().blockTouches().background(background).statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                SmallIconButton(ArcticIcons.ExpandMore, stringResource(R.string.cd_back_to_player), leave, tint = colors.content)
                Column(Modifier.weight(1f).padding(horizontal = Spacing.xs)) {
                    Text(draft?.title ?: now.title.orEmpty(), style = MaterialTheme.typography.titleMedium, color = colors.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val artist = now.artist
                    if (draft == null && !artist.isNullOrBlank()) {
                        Text(artist, style = MaterialTheme.typography.bodySmall, color = colors.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (draft == null && sync == null && ui.lyrics != null) LyricsMenu(ui, now.title.orEmpty(), vm, colors.content)
            }
            val lyrics = ui.lyrics
            when {
                draft != null -> Editor(draft, vm, Modifier.weight(1f))
                sync != null -> SyncPanel(sync.sync, now, colors, vm, library::togglePlayPause, Modifier.weight(1f))
                else -> {
                    when {
                        lyrics != null && lyrics.synced -> RunningLyrics(lyrics, colors, vm, library::seekTo, Modifier.weight(1f))
                        lyrics != null -> PlainLyrics(lyrics, colors, vm::startSync, Modifier.weight(1f))
                        ui.trackId != null -> {
                            val prefs by library.prefs.collectAsStateWithLifecycle()
                            NoLyrics(ui, ui.trackId!!, now, prefs.onlineLyrics, colors, vm, Modifier.weight(1f))
                        }
                        else -> Spacer(Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth().padding(start = ScreenEdge, end = Spacing.s, bottom = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                        SeekBar(now.positionMs, now.durationMs, colors, library::seekTo, Modifier.weight(1f))
                        PlayPauseButton(now.isPlaying, library::togglePlayPause, 56, Color.Transparent, colors.content)
                    }
                }
            }
        }
        if (discarding) {
            ConfirmDialog(R.string.lyrics_discard_question, R.string.lyrics_discard, R.string.lyrics_continue, onDismiss = { discarding = false }) { vm.discard() }
        }
    }
}

@Composable
private fun KeepScreenOn(on: Boolean) {
    val view = LocalView.current
    DisposableEffect(on) {
        view.keepScreenOn = on
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
private fun ConfirmDialog(question: Int, confirm: Int, cancel: Int, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(question), style = MaterialTheme.typography.titleLarge) },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(stringResource(confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(cancel)) } },
    )
}

/** Abre o seletor de arquivos. A faixa é a de quando o botão foi tocado. */
@Composable
private fun rememberFilePicker(vm: LyricsViewModel): (Long) -> Unit {
    var target by rememberSaveable { mutableStateOf(-1L) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.openFile(target, uri) }
    // O tipo do .lrc varia de um gerenciador de arquivos para outro.
    return { id -> target = id; launcher.launch(arrayOf("*/*")) }
}

@Composable
private fun LyricsMenu(ui: LyricsUi, title: String, vm: LyricsViewModel, tint: Color) {
    var open by remember { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val pick = rememberFilePicker(vm)
    Box {
        SmallIconButton(ArcticIcons.More, stringResource(R.string.lyrics_options), { open = true }, tint = tint)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            @Composable fun action(text: Int, close: Boolean = true, run: () -> Unit) =
                DropdownMenuItem(text = { Text(stringResource(text), style = MaterialTheme.typography.labelLarge) }, onClick = { if (close) open = false; run() })
            val synced = ui.lyrics?.synced == true
            action(R.string.lyrics_edit) { vm.edit(title) }
            action(if (synced) R.string.lyrics_sync_again else R.string.lyrics_sync, run = vm::startSync)
            if (synced) {
                // O menu continua aberto para ajustar várias vezes ouvindo a música.
                action(R.string.lyrics_earlier, close = false) { vm.shift(-SHIFT_MS) }
                action(R.string.lyrics_later, close = false) { vm.shift(SHIFT_MS) }
            }
            action(R.string.lyrics_open_file) { ui.trackId?.let(pick) }
            if (ui.saved) action(R.string.lyrics_delete) { deleting = true }
        }
    }
    if (deleting) ConfirmDialog(R.string.lyrics_delete_question, R.string.lyrics_delete, R.string.playlist_cancel, onDismiss = { deleting = false }, onConfirm = vm::delete)
}

/** O Letras não oferece acesso para aplicativos: o app só abre a busca do site no navegador. */
private fun openLetras(context: Context, now: NowPlaying) {
    val url = Uri.parse("https://www.letras.mus.br/").buildUpon().appendQueryParameter("q", listOfNotNull(now.title, now.artist).joinToString(" ")).build()
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.lyrics_no_browser, Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun NoLyrics(ui: LyricsUi, trackId: Long, now: NowPlaying, online: Boolean, colors: PlayerColors, vm: LyricsViewModel, modifier: Modifier) {
    val pick = rememberFilePicker(vm)
    val context = LocalContext.current
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(ScreenEdge), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        if (ui.lookup == LyricsLookup.SEARCHING || vm.retrying == trackId) {
            Text(stringResource(R.string.lyrics_online_searching), style = MaterialTheme.typography.headlineSmall, color = colors.content)
            return@Column
        }
        Text(stringResource(R.string.lyrics_empty), style = MaterialTheme.typography.headlineSmall, color = colors.content)
        when (ui.lookup) {
            LyricsLookup.NOT_FOUND -> Text(stringResource(R.string.lyrics_online_missing), style = MaterialTheme.typography.bodyMedium, color = colors.content)
            LyricsLookup.FAILED -> Text(stringResource(R.string.lyrics_online_failed), style = MaterialTheme.typography.bodyMedium, color = colors.content)
            else -> Unit
        }
        Text(stringResource(R.string.lyrics_empty_hint), style = MaterialTheme.typography.bodyMedium, color = colors.secondary)
        if (online && ui.lookup != LyricsLookup.NOT_FOUND) {
            PillButton(stringResource(R.string.lyrics_online_search), { vm.searchOnline(trackId) }, Modifier.fillMaxWidth(), ArcticIcons.Search)
        }
        PillButton(stringResource(R.string.lyrics_write), { vm.edit(now.title.orEmpty()) }, Modifier.fillMaxWidth(), primary = true)
        PillButton(stringResource(R.string.lyrics_browser), { openLetras(context, now) }, Modifier.fillMaxWidth())
        PillButton(stringResource(R.string.lyrics_open_file), { pick(trackId) }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun PlainLyrics(lyrics: Lyrics, colors: PlayerColors, onSync: () -> Unit, modifier: Modifier) {
    Column(modifier.fillMaxWidth()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = ScreenEdge, vertical = Spacing.s)) {
            itemsIndexed(lyrics.lines) { _, l ->
                Text(l.text, style = MaterialTheme.typography.titleMedium, color = colors.content, modifier = Modifier.padding(vertical = 6.dp))
            }
        }
        PillButton(stringResource(R.string.lyrics_sync), onSync, Modifier.fillMaxWidth().padding(horizontal = ScreenEdge, vertical = Spacing.s), ArcticIcons.Timer, primary = true)
    }
}

/** O verso atual fica a um terço da altura. Rolar com o dedo pausa o acompanhamento por alguns segundos; tocar num verso leva a música até ele. */
@Composable
private fun RunningLyrics(lyrics: Lyrics, colors: PlayerColors, vm: LyricsViewModel, onSeek: (Long) -> Unit, modifier: Modifier) {
    val current by vm.line.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val dragged by list.interactionSource.collectIsDraggedAsState()
    var browsing by remember { mutableStateOf(false) }
    LaunchedEffect(dragged) {
        if (dragged) browsing = true else if (browsing) { delay(4_000); browsing = false }
    }
    LaunchedEffect(current, browsing, lyrics) {
        if (!browsing) list.animateScrollToItem(current.coerceIn(0, lyrics.lines.lastIndex), -list.layoutInfo.viewportSize.height / 3)
    }
    LazyColumn(modifier.fillMaxWidth(), state = list, contentPadding = PaddingValues(top = Spacing.m, bottom = 240.dp)) {
        itemsIndexed(lyrics.lines) { i, l ->
            if (l.text.isBlank()) {
                Spacer(Modifier.height(24.dp))
            } else {
                val on = i == current
                val color by animateColorAsState(if (on) colors.content else colors.content.copy(alpha = 0.5f), label = "verso")
                Text(
                    l.text, style = MaterialTheme.typography.headlineSmall, color = color,
                    modifier = Modifier.fillMaxWidth().clickable { browsing = false; onSeek(l.timeMs ?: 0) }.semantics { selected = on }
                        .padding(horizontal = ScreenEdge, vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun Editor(draft: LyricsDraft, vm: LyricsViewModel, modifier: Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = ScreenEdge).padding(bottom = Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        OutlinedTextField(
            draft.text, vm::type, Modifier.weight(1f).fillMaxWidth(), label = { Text(stringResource(R.string.lyrics_field)) }, textStyle = MaterialTheme.typography.bodyLarge,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (draft.text.isBlank()) PillButton(stringResource(R.string.lyrics_paste), vm::paste, Modifier.weight(1f))
            PillButton(stringResource(R.string.lyrics_save), vm::saveDraft, Modifier.weight(1f), primary = true, enabled = draft.changed)
        }
    }
}

@Composable
private fun SyncPanel(sync: LyricsSync, now: NowPlaying, colors: PlayerColors, vm: LyricsViewModel, onToggle: () -> Unit, modifier: Modifier) {
    val next = sync.next(3)
    Column(modifier.fillMaxWidth().padding(horizontal = ScreenEdge).padding(bottom = Spacing.m)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Text(
                stringResource(R.string.lyrics_sync_progress, (sync.marks.size + 1).coerceAtMost(sync.total), sync.total) + " · " + formatTime(now.positionMs),
                style = MaterialTheme.typography.labelMedium, color = colors.secondary,
            )
            Text(sync.previous.orEmpty(), style = MaterialTheme.typography.titleMedium, color = colors.content.copy(alpha = 0.5f))
            Text(next.firstOrNull().orEmpty(), style = MaterialTheme.typography.headlineSmall, color = colors.content)
            next.drop(1).forEach { Text(it, style = MaterialTheme.typography.titleMedium, color = colors.content.copy(alpha = 0.5f)) }
        }
        Text(stringResource(R.string.lyrics_sync_hint), style = MaterialTheme.typography.bodyMedium, color = colors.secondary, modifier = Modifier.padding(vertical = Spacing.s))
        Box(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colors.content).clickable(role = Role.Button, onClick = vm::mark).heightIn(min = 112.dp),
            contentAlignment = Alignment.Center,
        ) { Text(stringResource(R.string.lyrics_sync_mark), style = MaterialTheme.typography.headlineSmall, color = colors.background, textAlign = TextAlign.Center) }
        Row(Modifier.fillMaxWidth().padding(top = Spacing.s), horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            PillButton(stringResource(R.string.lyrics_sync_undo), vm::undo, Modifier.weight(1f), enabled = sync.marks.isNotEmpty())
            PlayPauseButton(now.isPlaying, onToggle, 56, Color.Transparent, colors.content)
        }
    }
}
