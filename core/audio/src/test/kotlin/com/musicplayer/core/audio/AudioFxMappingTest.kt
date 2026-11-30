package com.musicplayer.core.audio

import com.google.common.truth.Truth.assertThat
import com.musicplayer.core.audio.fx.AudioFxCapabilities
import com.musicplayer.core.audio.fx.AudioFxEqualizerEngine
import com.musicplayer.core.model.EqDefaults
import org.junit.Test

class AudioFxMappingTest {
    /** Configuração típica de 5 bandas (60 Hz a 14 kHz, ±15 dB) informada por muitos aparelhos. */
    private val fiveBand = AudioFxCapabilities("teste", listOf(60f, 230f, 910f, 3600f, 14000f), -15f, 15f)

    @Test fun mapsTenBandPresetToDeviceBands() {
        val bass = EqDefaults.SYSTEM_PRESETS.first { it.name == "bass" }
        val mapped = AudioFxEqualizerEngine.mapToDevice(bass.bands, fiveBand)
        assertThat(mapped).hasSize(5)
        assertThat(mapped[0].toDouble()).isWithin(0.5).of(5.0) // entre 31 Hz (6) e 62,5 Hz (5)
        assertThat(mapped[4]).isEqualTo(0f)
    }

    @Test fun clampsToDeviceRange() {
        val caps = fiveBand.copy(minLevelDb = -3f, maxLevelDb = 3f)
        val mapped = AudioFxEqualizerEngine.mapToDevice(EqDefaults.SYSTEM_PRESETS.first { it.name == "rock" }.bands, caps)
        assertThat(mapped.all { it in -3f..3f }).isTrue()
    }

    @Test fun flatStaysFlat() {
        val mapped = AudioFxEqualizerEngine.mapToDevice(EqDefaults.SYSTEM_PRESETS.first().bands, fiveBand)
        assertThat(mapped.all { it == 0f }).isTrue()
    }
}
