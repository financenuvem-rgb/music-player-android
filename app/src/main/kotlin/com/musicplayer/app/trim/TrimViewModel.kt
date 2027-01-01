package com.musicplayer.app.trim

import android.content.Context
import android.net.Uri
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.musicplayer.app.R
import com.musicplayer.core.common.PROBE_LOG_TAG
import com.musicplayer.core.model.Track
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TrimState(
    val track: Track,
    val range: TrimRange,
    /** Nulo até a primeira parte da onda ficar pronta. */
    val bars: List<Float>? = null,
    /** Posição na música enquanto o trecho toca; nula parado. */
    val previewMs: Long? = null,
    val saving: Boolean = false,
)

/**
 * Tela de cortar. O trecho toca em um player próprio, fora da sessão de mídia, para não mexer na fila;
 * o foco de áudio pausa a música principal.
 */
@HiltViewModel
class TrimViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val exporter: SoundExporter,
) : ViewModel() {
    private val _state = MutableStateFlow<TrimState?>(null)
    val state: StateFlow<TrimState?> = _state.asStateFlow()

    private var work: Job? = null
    private var ticker: Job? = null
    private var player: ExoPlayer? = null

    /** Chamado de novo ao girar a tela: a mesma música mantém o trecho escolhido. */
    fun open(track: Track) {
        if (_state.value?.track?.id == track.id) return
        close()
        _state.value = TrimState(track, TrimRange.of(track.durationMs))
        work = viewModelScope.launch {
            try {
                WaveformReader.read(context, Uri.parse(track.uri), track.durationMs) { bars ->
                    _state.update { if (it?.track?.id == track.id) it.copy(bars = bars.asList()) else it }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Sem a onda ainda dá para cortar pelos tempos.
                Log.w(PROBE_LOG_TAG, "waveform_failed", e)
            }
        }
    }

    fun close() {
        work?.cancel()
        stopPreview()
        player?.release()
        player = null
        _state.value = null
    }

    fun setStart(ms: Long) = setRange { it.withStart(ms) }
    fun setEnd(ms: Long) = setRange { it.withEnd(ms) }

    private fun setRange(change: (TrimRange) -> TrimRange) {
        stopPreview()
        _state.update { s -> if (s == null || s.saving) s else s.copy(range = change(s.range)) }
    }

    fun togglePreview() {
        val s = _state.value ?: return
        if (s.previewMs != null) { stopPreview(); return }
        val p = player ?: newPlayer().also { player = it }
        p.setMediaItem(s.track.clip(s.range))
        p.prepare()
        p.play()
        _state.value = s.copy(previewMs = s.range.startMs)
        ticker = viewModelScope.launch {
            while (true) {
                delay(50)
                _state.update { it?.copy(previewMs = it.range.startMs + p.currentPosition) }
            }
        }
    }

    fun stopPreview() {
        ticker?.cancel()
        player?.stop()
        _state.update { it?.copy(previewMs = null) }
    }

    private fun newPlayer() = ExoPlayer.Builder(context)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply {
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) { if (playbackState == Player.STATE_ENDED) stopPreview() }
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { if (!playWhenReady) stopPreview() }
                override fun onPlayerError(error: PlaybackException) { stopPreview(); toast(context.getString(R.string.trim_failed)) }
            })
        }

    fun canSetDefault() = exporter.canSetDefault()

    @RequiresApi(Build.VERSION_CODES.Q)
    fun save(name: String, kind: SoundKind, useAsDefault: Boolean, onDone: () -> Unit) = export(onDone) { s ->
        val uri = exporter.saveToLibrary(s.track, s.range, name, kind)
        when {
            !useAsDefault -> context.getString(R.string.trim_saved, name)
            exporter.setDefault(uri, kind) -> context.getString(R.string.trim_saved_default, name)
            else -> context.getString(R.string.trim_saved_not_default)
        }
    }

    fun saveTo(target: Uri, name: String, onDone: () -> Unit) = export(onDone) { s ->
        exporter.saveTo(s.track, s.range, target)
        context.getString(R.string.trim_saved, name)
    }

    private fun export(onDone: () -> Unit, run: suspend (TrimState) -> String) {
        val s = _state.value?.takeIf { !it.saving } ?: return
        stopPreview()
        work?.cancel() // a onda não precisa disputar o decodificador com a gravação
        _state.update { it?.copy(saving = true) }
        work = viewModelScope.launch {
            try {
                toast(run(s))
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(PROBE_LOG_TAG, "trim_failed", e)
                _state.update { it?.copy(saving = false) }
                toast(context.getString(R.string.trim_failed))
            }
        }
    }

    private fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    override fun onCleared() = close()
}
