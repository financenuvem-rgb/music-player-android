package com.musicplayer.core.audio

import android.util.Log
import com.musicplayer.core.audio.fx.AudioFxEqualizerEngine
import com.musicplayer.core.audio.fx.AudioFxState
import com.musicplayer.core.common.PROBE_LOG_TAG
import com.musicplayer.core.model.EqDefaults
import com.musicplayer.core.model.EqEngineType
import com.musicplayer.core.model.EqPreset
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class EqStatus(
    val engine: EqEngineType = EqEngineType.OFF,
    val preset: EqPreset = EqDefaults.SYSTEM_PRESETS.first(),
    val audioFx: AudioFxState = AudioFxState.Detached,
    val audioSessionId: Int = 0,
)

/**
 * Ponto único de controle do EQ na prova técnica. O serviço de reprodução entrega o processador
 * ([customProcessor]) ao ExoPlayer e informa a sessão de áudio ([onAudioSession]); a tela técnica
 * escolhe o motor e o preset. Os dois motores nunca ficam ativos ao mesmo tempo.
 */
@Singleton
class EqualizerController @Inject constructor() {
    val customProcessor = CustomEqAudioProcessor()
    private val audioFx = AudioFxEqualizerEngine()

    private val _status = MutableStateFlow(EqStatus())
    val status: StateFlow<EqStatus> = _status.asStateFlow()

    @Synchronized
    fun onAudioSession(sessionId: Int) {
        _status.value = _status.value.copy(audioSessionId = sessionId)
        apply()
    }

    @Synchronized
    fun select(engine: EqEngineType, preset: EqPreset = _status.value.preset) {
        val t0 = System.nanoTime()
        _status.value = _status.value.copy(engine = engine, preset = preset)
        apply()
        Log.i(PROBE_LOG_TAG, "eq_select engine=$engine preset=${preset.name} us=${(System.nanoTime() - t0) / 1000}")
    }

    @Synchronized
    fun onPlayerReleased() {
        audioFx.release()
        _status.value = _status.value.copy(audioFx = AudioFxState.Detached, audioSessionId = 0)
    }

    private fun apply() {
        val s = _status.value
        customProcessor.setPreset(s.preset)
        customProcessor.setEnabled(s.engine == EqEngineType.CUSTOM)
        val fxState = when {
            s.engine != EqEngineType.AUDIOFX -> { audioFx.release(); AudioFxState.Detached }
            s.audioSessionId == 0 -> AudioFxState.Detached
            else -> {
                if (audioFx.state !is AudioFxState.Ready) audioFx.attach(s.audioSessionId)
                if (audioFx.state is AudioFxState.Ready) audioFx.apply(s.preset, enabled = true) else audioFx.state
            }
        }
        _status.value = s.copy(audioFx = fxState)
    }
}
