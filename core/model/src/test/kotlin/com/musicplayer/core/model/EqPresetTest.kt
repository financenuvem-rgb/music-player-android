package com.musicplayer.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class EqPresetTest {
    @Test
    fun systemPresets_haveTenBandsWithinRange() {
        EqDefaults.SYSTEM_PRESETS.forEach { p ->
            assertThat(p.bands).hasSize(10)
            p.bands.forEach { assertThat(it.gainDb).isIn(com.google.common.collect.Range.closed(EqDefaults.MIN_GAIN_DB, EqDefaults.MAX_GAIN_DB)) }
        }
    }

    @Test
    fun flatAndCar_startFlat() {
        // "Carro" parte de plano e o assistente sugere ajustar a central primeiro (seção 14).
        assertThat(EqDefaults.SYSTEM_PRESETS.first { it.name == "flat" }.isFlat).isTrue()
        assertThat(EqDefaults.SYSTEM_PRESETS.first { it.name == "car" }.isFlat).isTrue()
        assertThat(EqDefaults.SYSTEM_PRESETS.first { it.name == "rock" }.isFlat).isFalse()
    }
}
