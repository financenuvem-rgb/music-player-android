package com.musicplayer.app.trim

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musicplayer.app.R
import com.musicplayer.app.ui.PillButton
import com.musicplayer.app.ui.ScreenEdge
import com.musicplayer.app.ui.SectionTitle
import com.musicplayer.app.ui.Segmented
import com.musicplayer.app.ui.SmallIconButton
import com.musicplayer.app.ui.blockTouches
import com.musicplayer.core.designsystem.icon.ArcticIcons
import com.musicplayer.core.designsystem.theme.Spacing
import com.musicplayer.core.model.Track
import kotlin.math.abs

/** Cortar música e criar toque: escolher o trecho na onda, ouvir e salvar como arquivo novo. */
@Composable
fun TrimScreen(track: Track, onClose: () -> Unit, vm: TrimViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val close = { vm.close(); onClose() }
    LaunchedEffect(track.id) { vm.open(track) }
    LifecycleResumeEffect(Unit) { onPauseOrDispose { vm.stopPreview() } }
    BackHandler(onBack = close)

    Column(
        Modifier.fillMaxSize().blockTouches().background(MaterialTheme.colorScheme.background)
            .statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = Spacing.l),
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        Row(Modifier.fillMaxWidth().padding(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            SmallIconButton(ArcticIcons.Back, stringResource(R.string.cd_back), close)
            SectionTitle(stringResource(R.string.trim_title), Modifier.padding(start = Spacing.xs))
        }
        val s = state?.takeIf { it.track.id == track.id } ?: return@Column
        Column(Modifier.padding(horizontal = ScreenEdge)) {
            Text(track.title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
            track.artist?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Waveform(s, vm)
        Text(
            stringResource(R.string.trim_length, formatTenths(s.range.lengthMs)), style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        TimeRow(stringResource(R.string.trim_start), s.range.startMs) { vm.setStart(s.range.startMs + it) }
        TimeRow(stringResource(R.string.trim_end), s.range.endMs) { vm.setEnd(s.range.endMs + it) }
        val playing = s.previewMs != null
        PillButton(
            stringResource(if (playing) R.string.trim_stop else R.string.trim_play), vm::togglePreview,
            Modifier.fillMaxWidth().padding(horizontal = ScreenEdge), icon = if (playing) ArcticIcons.Pause else ArcticIcons.Play, enabled = !s.saving,
        )
        SaveButton(s, vm, close)
    }
}

@Composable
private fun Waveform(s: TrimState, vm: TrimViewModel) {
    val range by rememberUpdatedState(s.range)
    val scheme = MaterialTheme.colorScheme
    val description = stringResource(R.string.trim_wave, formatTenths(s.range.startMs), formatTenths(s.range.endMs))
    Canvas(
        Modifier.padding(horizontal = ScreenEdge).fillMaxWidth().height(160.dp)
            .systemGestureExclusion() // arrastar perto da borda não aciona o gesto de voltar
            .semantics { contentDescription = description }
            .pointerInput(s.track.id) {
                var movingStart = true
                fun time(x: Float) = (x / size.width * range.durationMs).toLong()
                detectHorizontalDragGestures(
                    onDragStart = { at -> movingStart = time(at.x).let { abs(it - range.startMs) < abs(it - range.endMs) } },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        if (movingStart) vm.setStart(time(change.position.x)) else vm.setEnd(time(change.position.x))
                    },
                )
            },
    ) {
        fun x(ms: Long) = size.width * ms / range.durationMs.coerceAtLeast(1)
        val from = x(range.startMs)
        val to = x(range.endMs)
        drawRoundRect(scheme.surfaceVariant, cornerRadius = CornerRadius(16.dp.toPx()))
        drawRect(scheme.primary.copy(alpha = 0.18f), Offset(from, 0f), Size(to - from, size.height))
        val step = size.width / WaveformReader.BARS
        for (i in 0 until WaveformReader.BARS) {
            val h = ((s.bars?.getOrNull(i) ?: 0f) * size.height * 0.85f).coerceAtLeast(2.dp.toPx())
            val center = step * (i + 0.5f)
            drawRoundRect(
                if (center in from..to) scheme.primary else scheme.outline,
                Offset(step * (i + 0.2f), (size.height - h) / 2), Size(step * 0.6f, h), CornerRadius(step * 0.3f),
            )
        }
        val line = 3.dp.toPx()
        listOf(from, to).forEach { edge ->
            val left = (edge - line / 2).coerceIn(0f, size.width - line)
            drawRect(scheme.onBackground, Offset(left, 0f), Size(line, size.height))
            drawCircle(scheme.onBackground, 9.dp.toPx(), Offset(left + line / 2, size.height / 2))
        }
        s.previewMs?.let { drawRect(scheme.error, Offset(x(it.coerceAtMost(range.endMs)), 0f), Size(2.dp.toPx(), size.height)) }
    }
}

@Composable
private fun TimeRow(label: String, ms: Long, onMove: (Long) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = ScreenEdge), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
        SmallIconButton(ArcticIcons.Remove, stringResource(R.string.trim_earlier, label), { onMove(-100) })
        Text(formatTenths(ms), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        SmallIconButton(ArcticIcons.Add, stringResource(R.string.trim_later, label), { onMove(100) })
    }
}

@Composable
private fun SaveButton(s: TrimState, vm: TrimViewModel, onSaved: () -> Unit) {
    val defaultName = safeFileName(stringResource(R.string.trim_default_name, s.track.title)).orEmpty()
    var dialog by rememberSaveable { mutableStateOf(false) }
    val documents = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(SoundExporter.MIME)) { uri ->
        uri?.let { vm.saveTo(it, defaultName, onSaved) }
    }
    PillButton(
        stringResource(if (s.saving) R.string.trim_saving else R.string.trim_save),
        {
            vm.stopPreview()
            // Antes do Android 10, gravar nas pastas de som exigiria a permissão de armazenamento que o app não pede.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) dialog = true else documents.launch("$defaultName.m4a")
        },
        Modifier.fillMaxWidth().padding(horizontal = ScreenEdge), primary = true, enabled = !s.saving,
    )
    if (dialog && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        SaveDialog(defaultName, vm::canSetDefault, { dialog = false }) { name, kind, use -> dialog = false; vm.save(name, kind, use, onSaved) }
    }
}

@Composable
private fun SaveDialog(defaultName: String, canSetDefault: () -> Boolean, onDismiss: () -> Unit, onSave: (String, SoundKind, Boolean) -> Unit) {
    val context = LocalContext.current
    var name by rememberSaveable { mutableStateOf(defaultName) }
    var kind by rememberSaveable { mutableStateOf(SoundKind.RINGTONE) }
    var use by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { use = canSetDefault() }
    val valid = safeFileName(name)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.trim_save_as), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Segmented(
                    listOf(
                        SoundKind.RINGTONE to stringResource(R.string.trim_kind_ringtone), SoundKind.NOTIFICATION to stringResource(R.string.trim_kind_notification),
                        SoundKind.MUSIC to stringResource(R.string.trim_kind_music),
                    ),
                    kind, { kind = it },
                )
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.trim_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (kind == SoundKind.MUSIC) {
                    Text(stringResource(R.string.trim_music_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Row(
                        Modifier.fillMaxWidth().toggleable(use, role = Role.Checkbox) { on ->
                            if (on && !canSetDefault()) {
                                permission.launch(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")))
                            } else {
                                use = on
                            }
                        }.heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                    ) {
                        Checkbox(use, onCheckedChange = null)
                        Column {
                            Text(
                                stringResource(if (kind == SoundKind.RINGTONE) R.string.trim_use_ringtone else R.string.trim_use_notification),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(stringResource(R.string.trim_use_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { valid?.let { onSave(it, kind, use && kind != SoundKind.MUSIC) } }, enabled = valid != null) { Text(stringResource(R.string.playlist_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.playlist_cancel)) } },
    )
}
