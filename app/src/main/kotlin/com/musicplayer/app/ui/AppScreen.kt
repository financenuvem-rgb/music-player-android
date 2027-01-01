package com.musicplayer.app.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musicplayer.app.R
import com.musicplayer.app.trim.TrimScreen
import com.musicplayer.app.diagnostics.DiagnosticsScreen
import com.musicplayer.app.diagnostics.DiagnosticsViewModel
import com.musicplayer.core.designsystem.icon.ArcticIcons
import com.musicplayer.core.designsystem.theme.Spacing
import com.musicplayer.core.designsystem.theme.isDark
import com.musicplayer.core.mediastore.AudioPermission
import com.musicplayer.core.playback.NowPlaying
import kotlin.math.abs

private class Destination(val label: Int, val icon: Int, val iconSelected: Int)

private val destinations = listOf(
    Destination(R.string.tab_home, ArcticIcons.Home, ArcticIcons.HomeFilled),
    Destination(R.string.tab_library, ArcticIcons.Library, ArcticIcons.LibraryFilled),
    Destination(R.string.tab_playlists, ArcticIcons.Queue, ArcticIcons.Queue),
    Destination(R.string.tab_search, ArcticIcons.Search, ArcticIcons.Search),
    Destination(R.string.tab_settings, ArcticIcons.Settings, ArcticIcons.SettingsFilled),
)

/** Estrutura do app (seção 6): cinco abas, mini-player fixo acima delas, player e fila por cima de tudo. */
@Composable
fun AppScreen(vm: LibraryViewModel) {
    val permission by vm.permissionGranted.collectAsStateWithLifecycle()
    val now by vm.nowPlaying.collectAsStateWithLifecycle()
    val detail by vm.detail.collectAsStateWithLifecycle()
    val tracks by vm.tracksById.collectAsStateWithLifecycle()
    val track = now.trackId?.let { tracks[it] }
    val photo by vm.photo.collectAsStateWithLifecycle()
    val trim by vm.trim.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var libraryTab by rememberSaveable { mutableIntStateOf(LIBRARY_SONGS) }
    var diagnostics by rememberSaveable { mutableStateOf(false) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var queueOpen by rememberSaveable { mutableStateOf(false) }
    var lyricsOpen by rememberSaveable { mutableStateOf(false) }
    val states = rememberSaveableStateHolder()
    val hasTrack = now.title != null
    val showPlayer = playerOpen && hasTrack
    val showQueue = queueOpen && showPlayer
    val showLyrics = lyricsOpen && showPlayer
    val playerRequest by vm.playerRequest.collectAsStateWithLifecycle()
    // A música só aparece depois de conectar ao serviço: o pedido espera por ela.
    LaunchedEffect(playerRequest, hasTrack) {
        if (playerRequest && hasTrack) { playerOpen = true; queueOpen = false; vm.playerRequestDone() }
    }

    // Ícones da barra de status: claros sobre capa ou fundo escuro; com a fila ou o corte aberto vale o tema.
    var detailLight by remember { mutableStateOf(false) }
    var playerLight by remember { mutableStateOf(false) }
    val theme by vm.themeMode.collectAsStateWithLifecycle()
    StatusIcons(light = theme.isDark() || (trim == null && (if (showPlayer) playerLight && !showQueue else detailLight)))

    LifecycleResumeEffect(Unit) { vm.onResume(); onPauseOrDispose { } }

    BackHandler(enabled = tab != 0 && detail == null && !diagnostics && !showPlayer) { tab = 0 }
    BackHandler(enabled = diagnostics && detail == null && !showPlayer) { diagnostics = false }
    BackHandler(enabled = detail != null && !showPlayer) { vm.closeDetail() }
    BackHandler(enabled = showPlayer) { if (showQueue) queueOpen = false else playerOpen = false }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box {
            // Com o player ou o corte aberto, o leitor de tela não enxerga o que está coberto.
            val trimming = trim != null
            val hidden = Modifier.clearAndSetSemantics {}
            val covered = if (showPlayer || trimming) hidden else Modifier
            PhotoBackdrop(photo) { Column(covered.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                if (!permission) {
                    PermissionGate(vm)
                    return@Column
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    val d = detail
                    when {
                        d?.playlistId != null -> PlaylistScreen(d.playlistId, now, vm, covered = showPlayer)
                        d != null -> DetailScreen(d, now, vm) { detailLight = it }
                        diagnostics -> {
                            val dvm: DiagnosticsViewModel = hiltViewModel()
                            val st by dvm.state.collectAsStateWithLifecycle()
                            DiagnosticsScreen(st, dvm)
                        }
                        else -> states.SaveableStateProvider(tab) {
                            when (tab) {
                                0 -> HomeScreen(vm) { libraryTab = it; tab = 1 }
                                1 -> LibraryScreen(vm, now, libraryTab) { libraryTab = it }
                                2 -> PlaylistsScreen(vm)
                                3 -> SearchScreen(vm, now)
                                else -> SettingsScreen(vm) { diagnostics = true }
                            }
                        }
                    }
                }
                if (hasTrack) MiniPlayer(now, track?.uri, vm, onOpen = { playerOpen = true }) { playerOpen = true; queueOpen = true }
                BottomBar(tab) { vm.closeAllDetails(); diagnostics = false; tab = it }
            } }
            AnimatedVisibility(showPlayer, modifier = if (trimming) hidden else Modifier, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                PlayerScreen(vm, now, track, onClose = { playerOpen = false }, onOpenQueue = { queueOpen = true }, onOpenLyrics = { lyricsOpen = true }, onLightIcons = { playerLight = it })
            }
            AnimatedVisibility(showQueue, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                QueueScreen(vm, now) { queueOpen = false }
            }
            AnimatedVisibility(showLyrics, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                LyricsScreen(vm, now, track, active = showLyrics) { lyricsOpen = false }
            }
            AddToPlaylistDialog(vm)
            trim?.let { TrimScreen(it, onClose = vm::closeTrim) }
        }
    }
}

@Composable
private fun StatusIcons(light: Boolean) {
    val activity = LocalActivity.current
    val view = LocalView.current
    LaunchedEffect(light) { activity?.window?.let { WindowCompat.getInsetsController(it, view).isAppearanceLightStatusBars = !light } }
}

/** Impede que toques em áreas vazias de uma tela sobreposta cheguem à tela de baixo. */
internal fun Modifier.blockTouches(): Modifier = pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }

@Composable
private fun BottomBar(selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding().padding(horizontal = Spacing.xs).selectableGroup()) {
        destinations.forEachIndexed { i, d ->
            val on = i == selected
            val color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            Column(
                Modifier.weight(1f).clip(MaterialTheme.shapes.medium).selectable(selected = on, role = Role.Tab, onClick = { onSelect(i) }).heightIn(min = 60.dp).padding(vertical = Spacing.s),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
            ) {
                Icon(painterResource(if (on) d.iconSelected else d.icon), null, tint = color)
                Text(stringResource(d.label), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = color)
            }
        }
    }
}

/** Toque ou deslizar para cima abre o player; deslizar para os lados troca a faixa. */
@Composable
private fun MiniPlayer(now: NowPlaying, artUri: String?, vm: LibraryViewModel, onOpen: () -> Unit, onOpenQueue: () -> Unit) {
    val content = MaterialTheme.colorScheme.onSurface
    Box(
        Modifier.fillMaxWidth().height(64.dp).background(MaterialTheme.colorScheme.surface)
            .pointerInput(Unit) {
                var x = 0f
                var y = 0f
                detectDragGestures(
                    onDragStart = { x = 0f; y = 0f },
                    onDrag = { change, amount -> change.consume(); x += amount.x; y += amount.y },
                    onDragEnd = {
                        val min = 48.dp.toPx()
                        if (abs(x) > abs(y)) { if (x < -min) vm.next() else if (x > min) vm.previous() } else if (y < -min) onOpen()
                    },
                )
            }
            .clickable(onClickLabel = stringResource(R.string.cd_open_player), onClick = onOpen),
    ) {
        Row(Modifier.fillMaxSize().padding(start = ScreenEdge, end = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            TrackArt(artUri, 44.dp, shape = MaterialTheme.shapes.extraSmall)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(now.title.orEmpty(), style = MaterialTheme.typography.titleSmall, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val artist = now.artist
                if (!artist.isNullOrBlank()) Text(artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            PlayPauseButton(now.isPlaying, vm::togglePlayPause, 48, Color.Transparent, content)
            SmallIconButton(ArcticIcons.Next, stringResource(R.string.cd_next), { if (now.hasNext) vm.next() }, tint = content)
            SmallIconButton(ArcticIcons.Queue, stringResource(R.string.queue_title), onOpenQueue, tint = content)
        }
        if (now.durationMs > 0) {
            Box(Modifier.fillMaxWidth((now.positionMs.toFloat() / now.durationMs).coerceIn(0f, 1f)).height(2.dp).background(content))
        }
    }
}

@Composable
private fun PermissionGate(vm: LibraryViewModel) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), vm::onPermissionResult)
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(Spacing.l),
        verticalArrangement = Arrangement.spacedBy(Spacing.m, Alignment.CenterVertically),
    ) {
        Text(stringResource(R.string.welcome_title), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.welcome_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        PillButton(stringResource(R.string.permission_request), { launcher.launch(AudioPermission.required()) }, Modifier.fillMaxWidth(), primary = true)
    }
}
