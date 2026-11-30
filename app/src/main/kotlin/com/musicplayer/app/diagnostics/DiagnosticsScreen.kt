package com.musicplayer.app.diagnostics

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.musicplayer.app.R
import com.musicplayer.core.audio.fx.AudioFxState
import com.musicplayer.core.designsystem.component.ArcticSection
import com.musicplayer.core.designsystem.component.ControlIconButton
import com.musicplayer.core.designsystem.component.PrimaryPlayButton
import com.musicplayer.core.designsystem.icon.ArcticIcons
import com.musicplayer.core.designsystem.theme.Spacing
import com.musicplayer.core.mediastore.AudioPermission
import com.musicplayer.core.model.EqDefaults
import com.musicplayer.core.model.EqEngineType
import com.musicplayer.core.model.ThemeMode

/**
 * Tela técnica da F1 para exercitar a fundação no R1 (índice, busca, serviço, EQ, tema).
 * Não é tela final: as telas do produto começam na F2.
 */
@Composable
fun DiagnosticsScreen(state: DiagnosticsState, actions: DiagnosticsActions) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
            contentPadding = PaddingValues(Spacing.m),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            item { Header(state) }
            item { ThemeSection(state, actions) }
            item { PermissionSection(state, actions) }
            item { LibrarySection(state, actions) }
            item { PlaybackSection(state, actions) }
            item { EqSection(state, actions) }
            item { SearchSection(state, actions) }
            items(state.results, key = { it.id }) { t ->
                Column(
                    Modifier.fillMaxWidth().clickable { actions.play(t) }.padding(vertical = Spacing.s),
                ) {
                    Text(t.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(t.artist, t.album).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    HorizontalDivider(Modifier.padding(top = Spacing.s))
                }
            }
        }
    }
}

@Composable
private fun Header(state: DiagnosticsState) = Column {
    Text(stringResource(R.string.diag_title), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
    Text(stringResource(R.string.diag_subtitle), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val (version, channel, sdk) = state.buildInfo
    Text(stringResource(R.string.diag_build, version, channel, sdk), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ThemeSection(state: DiagnosticsState, actions: DiagnosticsActions) = ArcticSection(stringResource(R.string.section_theme)) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        listOf(
            ThemeMode.SYSTEM to R.string.theme_system,
            ThemeMode.LIGHT to R.string.theme_light,
            ThemeMode.DARK to R.string.theme_dark,
        ).forEach { (mode, label) ->
            FilterChip(selected = state.themeMode == mode, onClick = { actions.setTheme(mode) }, label = { Text(stringResource(label)) })
        }
    }
}

@Composable
private fun PermissionSection(state: DiagnosticsState, actions: DiagnosticsActions) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), actions::onPermissionResult)
    ArcticSection(stringResource(R.string.section_permission)) {
        if (state.permissionGranted) {
            Text(stringResource(R.string.permission_granted), style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(stringResource(R.string.permission_denied), style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Button(onClick = { launcher.launch(AudioPermission.required()) }) { Text(stringResource(R.string.permission_request)) }
                OutlinedButton(onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }) { Text(stringResource(R.string.permission_settings)) }
            }
        }
    }
}

@Composable
private fun LibrarySection(state: DiagnosticsState, actions: DiagnosticsActions) = ArcticSection(stringResource(R.string.section_library)) {
    Text(stringResource(R.string.library_count, state.trackCount), style = MaterialTheme.typography.bodyMedium)
    state.lastIndex?.let { r ->
        Text(
            if (r.skipped) stringResource(R.string.library_skipped)
            else stringResource(R.string.library_result, r.total, r.added, r.removed, r.excluded, r.scanMs.toInt(), r.writeMs.toInt()),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Button(onClick = actions::index, enabled = state.permissionGranted && !state.indexing) {
        Text(stringResource(if (state.indexing) R.string.library_indexing else R.string.library_index))
    }
}

@Composable
private fun SearchSection(state: DiagnosticsState, actions: DiagnosticsActions) = ArcticSection(stringResource(R.string.section_search)) {
    OutlinedTextField(
        value = state.query,
        onValueChange = actions::search,
        placeholder = { Text(stringResource(R.string.search_hint)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    state.searchMs?.let { ms ->
        Text(
            if (state.results.isEmpty()) stringResource(R.string.search_empty) else stringResource(R.string.search_time, state.results.size, ms),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    OutlinedButton(onClick = actions::benchmarkSearch, enabled = state.trackCount > 0) { Text(stringResource(R.string.search_benchmark)) }
    state.searchBenchmark?.let { (p50, p90, max) ->
        Text(stringResource(R.string.search_benchmark_result, p50, p90, max), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun PlaybackSection(state: DiagnosticsState, actions: DiagnosticsActions) = ArcticSection(stringResource(R.string.section_playback)) {
    val np = state.nowPlaying
    Text(
        when {
            !np.connected -> stringResource(R.string.playback_connecting)
            np.title == null -> stringResource(R.string.playback_idle)
            else -> listOfNotNull(np.title, np.artist).joinToString(" · ")
        },
        style = MaterialTheme.typography.bodyMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
        ControlIconButton(painterResource(ArcticIcons.Previous), stringResource(R.string.cd_previous), actions::previous, enabled = np.connected)
        PrimaryPlayButton(
            icon = painterResource(if (np.isPlaying) ArcticIcons.Pause else ArcticIcons.Play),
            contentDescription = stringResource(if (np.isPlaying) R.string.cd_pause else R.string.cd_play),
            onClick = actions::togglePlayPause,
            enabled = np.connected,
        )
        ControlIconButton(painterResource(ArcticIcons.Next), stringResource(R.string.cd_next), actions::next, enabled = np.connected)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EqSection(state: DiagnosticsState, actions: DiagnosticsActions) = ArcticSection(stringResource(R.string.section_eq)) {
    Text(stringResource(R.string.eq_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        listOf(
            EqEngineType.OFF to R.string.eq_engine_off,
            EqEngineType.AUDIOFX to R.string.eq_engine_audiofx,
            EqEngineType.CUSTOM to R.string.eq_engine_custom,
        ).forEach { (engine, label) ->
            FilterChip(selected = state.eq.engine == engine, onClick = { actions.selectEqEngine(engine) }, label = { Text(stringResource(label)) })
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        EqDefaults.SYSTEM_PRESETS.forEach { p ->
            FilterChip(selected = state.eq.preset.id == p.id, onClick = { actions.selectPreset(p) }, label = { Text(stringResource(presetLabel(p.name))) })
        }
    }
    when (val fx = state.eq.audioFx) {
        is AudioFxState.Ready -> {
            Text(
                stringResource(R.string.eq_audiofx_caps, fx.capabilities.bandCentersHz.size, fx.capabilities.bandCentersHz.joinToString { "%.0f".format(it) },
                    fx.capabilities.minLevelDb, fx.capabilities.maxLevelDb),
                style = MaterialTheme.typography.bodySmall,
            )
            if (fx.appliedDb.isNotEmpty()) {
                Text(stringResource(R.string.eq_audiofx_readback, fx.appliedDb.joinToString { "%.1f".format(it) }, fx.readBackDb.joinToString { "%.1f".format(it) }), style = MaterialTheme.typography.bodySmall)
            }
        }
        is AudioFxState.Unavailable -> Text(stringResource(R.string.eq_audiofx_unavailable, fx.reason), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        AudioFxState.Detached -> Unit
    }
    if (state.eq.engine == EqEngineType.CUSTOM) {
        Text(stringResource(R.string.eq_custom_stats, state.eqCpuPercent, state.eqMinLimiterGain), style = MaterialTheme.typography.bodySmall)
    }
    OutlinedButton(onClick = actions::benchmarkEq) { Text(stringResource(R.string.eq_benchmark)) }
    state.eqBenchmark?.let { (ms, factor) -> Text(stringResource(R.string.eq_benchmark_result, ms.toInt(), factor), style = MaterialTheme.typography.bodySmall) }
    if (state.deviceEffects.isNotEmpty()) {
        Text(stringResource(R.string.eq_device_effects, state.deviceEffects.joinToString()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun presetLabel(name: String) = when (name) {
    "bass" -> R.string.preset_bass
    "vocal" -> R.string.preset_vocal
    "rock" -> R.string.preset_rock
    "acoustic" -> R.string.preset_acoustic
    "car" -> R.string.preset_car
    "night" -> R.string.preset_night
    else -> R.string.preset_flat
}
