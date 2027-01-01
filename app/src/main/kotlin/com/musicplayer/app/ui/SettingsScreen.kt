package com.musicplayer.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musicplayer.app.BuildConfig
import com.musicplayer.app.R
import com.musicplayer.core.designsystem.icon.ArcticIcons
import com.musicplayer.core.designsystem.theme.Spacing
import com.musicplayer.core.model.PlayerLayout
import com.musicplayer.core.model.ShakeAction
import com.musicplayer.core.model.ThemeMode

/** Só o que a F2 entrega. Áudio, Automotivo, Backup e Privacidade entram com as fases deles. */
@Composable
fun SettingsScreen(vm: LibraryViewModel, onOpenDiagnostics: () -> Unit) {
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val indexing by vm.indexing.collectAsStateWithLifecycle()
    Column(Modifier.statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        ScreenTitle(stringResource(R.string.tab_settings))
        Setting(stringResource(R.string.section_theme)) {
            Segmented(
                listOf(ThemeMode.LIGHT to stringResource(R.string.theme_light), ThemeMode.DARK to stringResource(R.string.theme_dark), ThemeMode.SYSTEM to stringResource(R.string.theme_system)),
                prefs.themeMode, vm::setTheme,
            )
        }
        Setting(stringResource(R.string.settings_player_layout)) {
            Segmented(
                listOf(PlayerLayout.CLASSIC to stringResource(R.string.layout_classic), PlayerLayout.IMMERSIVE to stringResource(R.string.layout_immersive)),
                prefs.playerLayout, vm::setPlayerLayout,
            )
            Text(
                stringResource(if (prefs.playerLayout == PlayerLayout.CLASSIC) R.string.layout_classic_hint else R.string.layout_immersive_hint),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        PhotoSetting(vm)
        Setting(stringResource(R.string.settings_shake)) {
            Segmented(
                listOf(ShakeAction.OFF to stringResource(R.string.state_off), ShakeAction.NEXT to stringResource(R.string.cd_next), ShakeAction.PREVIOUS to stringResource(R.string.cd_previous)),
                prefs.shakeAction, vm::setShakeAction,
            )
            Text(stringResource(R.string.settings_shake_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Setting(stringResource(R.string.settings_lyrics)) {
            Segmented(listOf(true to stringResource(R.string.lyrics_online_on), false to stringResource(R.string.lyrics_online_off)), prefs.onlineLyrics, vm::setOnlineLyrics)
            Text(stringResource(R.string.settings_lyrics_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column {
            MediaRow(
                stringResource(R.string.settings_rescan), stringResource(if (indexing) R.string.library_indexing else R.string.settings_rescan_hint),
                onClick = vm::refreshLibrary, icon = ArcticIcons.Refresh,
            )
            MediaRow(
                stringResource(R.string.tab_diagnostics), stringResource(R.string.settings_diagnostics_hint), onClick = onOpenDiagnostics, icon = ArcticIcons.Info,
                trailing = { Icon(painterResource(ArcticIcons.Chevron), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 12.dp)) },
            )
        }
        Text(
            stringResource(R.string.settings_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = ScreenEdge),
        )
    }
}

/** A foto vem do seletor do Android, que entrega só a imagem escolhida, sem permissão de acesso à galeria. */
@Composable
private fun PhotoSetting(vm: LibraryViewModel) {
    val photo by vm.photo.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(vm::setPhoto) }
    Setting(stringResource(R.string.settings_photo)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            PillButton(
                stringResource(if (photo == null) R.string.photo_choose else R.string.photo_change),
                { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.weight(1f), icon = ArcticIcons.Image,
            )
            if (photo != null) PillButton(stringResource(R.string.photo_remove), vm::removePhoto, Modifier.weight(1f))
        }
        Text(stringResource(R.string.settings_photo_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Setting(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = ScreenEdge), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        SectionTitle(title)
        content()
    }
}
