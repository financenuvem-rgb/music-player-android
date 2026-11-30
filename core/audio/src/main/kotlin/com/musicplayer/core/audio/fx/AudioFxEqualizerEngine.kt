package com.musicplayer.core.audio.fx

import android.media.audiofx.AudioEffect
import android.media.audiofx.Equalizer
import android.util.Log
import com.musicplayer.core.audio.dsp.GraphicEqDesigner
import com.musicplayer.core.common.PROBE_LOG_TAG
import com.musicplayer.core.model.EqBandGain
import com.musicplayer.core.model.EqPreset
import kotlin.math.roundToInt

/** Capacidades informadas pelo efeito do aparelho. */
data class AudioFxCapabilities(
    val implementor: String,
    val bandCentersHz: List<Float>,
    val minLevelDb: Float,
    val maxLevelDb: Float,
)

sealed interface AudioFxState {
    data object Detached : AudioFxState
    data class Ready(val capabilities: AudioFxCapabilities, val appliedDb: List<Float>, val readBackDb: List<Float>) : AudioFxState
    /** Efeito indisponível no aparelho: o app informa e desativa o EQ sem falhar (seção 36). */
    data class Unavailable(val reason: String) : AudioFxState
}

/**
 * Opção A da prova técnica (seção 14): `android.media.audiofx.Equalizer` preso à sessão de áudio do player.
 * Bandas, faixa de ganho e implementação variam por fabricante; o preset é reamostrado para as bandas do aparelho.
 */
class AudioFxEqualizerEngine {
    private var equalizer: Equalizer? = null
    var state: AudioFxState = AudioFxState.Detached
        private set

    fun attach(audioSessionId: Int): AudioFxState {
        release()
        state = try {
            val eq = Equalizer(0, audioSessionId)
            equalizer = eq
            AudioFxState.Ready(capabilities(eq), emptyList(), emptyList())
        } catch (e: Exception) {
            // UnsupportedOperationException, IllegalArgumentException, RuntimeException(-3) etc.
            Log.w(PROBE_LOG_TAG, "audiofx_unavailable ${e.javaClass.simpleName}: ${e.message}")
            AudioFxState.Unavailable("${e.javaClass.simpleName}: ${e.message}")
        }
        return state
    }

    /** Aplica o preset e confere os níveis lendo o próprio efeito (critério da opção A). */
    fun apply(preset: EqPreset, enabled: Boolean): AudioFxState {
        val eq = equalizer ?: return state
        return try {
            val caps = capabilities(eq)
            val applied = mapToDevice(preset.bands, caps)
            applied.forEachIndexed { i, db -> eq.setBandLevel(i.toShort(), (db * 100).roundToInt().toShort()) }
            eq.enabled = enabled && !preset.isFlat
            val readBack = (0 until caps.bandCentersHz.size).map { eq.getBandLevel(it.toShort()) / 100f }
            Log.i(PROBE_LOG_TAG, "audiofx_apply enabled=${eq.enabled} applied=$applied readBack=$readBack")
            AudioFxState.Ready(caps, applied, readBack).also { state = it }
        } catch (e: Exception) {
            Log.w(PROBE_LOG_TAG, "audiofx_apply_failed ${e.javaClass.simpleName}: ${e.message}")
            release()
            AudioFxState.Unavailable("${e.javaClass.simpleName}: ${e.message}").also { state = it }
        }
    }

    fun setEnabled(enabled: Boolean) {
        runCatching { equalizer?.enabled = enabled }
    }

    fun release() {
        runCatching { equalizer?.release() }
        equalizer = null
        state = AudioFxState.Detached
    }

    private fun capabilities(eq: Equalizer): AudioFxCapabilities {
        val range = eq.bandLevelRange
        val centers = (0 until eq.numberOfBands).map { eq.getCenterFreq(it.toShort()) / 1000f } // mHz → Hz
        return AudioFxCapabilities(
            implementor = runCatching { eq.descriptor.let { "${it.name} / ${it.implementor}" } }.getOrDefault("?"),
            bandCentersHz = centers,
            minLevelDb = range[0] / 100f,
            maxLevelDb = range[1] / 100f,
        )
    }

    companion object {
        /** Reamostra a curva do preset para os centros do aparelho e limita à faixa suportada. */
        fun mapToDevice(bands: List<EqBandGain>, caps: AudioFxCapabilities): List<Float> =
            caps.bandCentersHz.map { f ->
                GraphicEqDesigner.interpolateDb(bands, f).coerceIn(caps.minLevelDb, caps.maxLevelDb)
            }

        /** Efeitos de equalização declarados pelo aparelho (diagnóstico). */
        fun describeDeviceEffects(): List<String> = runCatching {
            AudioEffect.queryEffects().map { "${it.name} (${it.implementor})" }
        }.getOrDefault(emptyList())
    }
}
