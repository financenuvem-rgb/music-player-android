package com.musicplayer.core.audio.dsp

import com.musicplayer.core.model.EqBandGain
import com.musicplayer.core.model.EqDefaults
import com.musicplayer.core.model.EqPreset
import kotlin.math.ln
import kotlin.math.sqrt

/** Parâmetros já resolvidos para uma taxa de amostragem. */
data class EqDesign(
    val sampleRate: Int,
    val filters: List<BiquadCoefficients>,
    val preampDb: Double,
) {
    val isIdentity: Boolean get() = filters.isEmpty() && preampDb == 0.0

    fun magnitudeDb(hz: Double): Double = filters.sumOf { it.magnitudeDb(hz, sampleRate) }
}

/**
 * Converte um [EqPreset] (formato independente do motor) num banco de biquads de pico de 1 oitava
 * + shelves de graves/agudos. Como bandas vizinhas se sobrepõem, os ganhos internos são corrigidos
 * iterativamente para que a resposta nos centros fique próxima do configurado (critério ±1 dB).
 */
object GraphicEqDesigner {
    /** Q de uma banda de 1 oitava. */
    val OCTAVE_Q = sqrt(2.0)
    const val BASS_SHELF_HZ = 100.0
    const val TREBLE_SHELF_HZ = 10_000.0
    private const val MAX_INTERNAL_GAIN_DB = 20.0
    private const val ITERATIONS = 12

    fun design(preset: EqPreset, sampleRate: Int): EqDesign {
        val nyquistGuard = sampleRate * 0.45
        val targets = resample(preset.bands).filter { it.frequencyHz < nyquistGuard }
        val freqs = targets.map { it.frequencyHz.toDouble() }
        val wanted = targets.map { it.gainDb.toDouble() }

        val gains = wanted.toDoubleArray()
        if (wanted.any { it != 0.0 }) {
            repeat(ITERATIONS) {
                val filters = freqs.indices.map { BiquadCoefficients.peaking(freqs[it], OCTAVE_Q, gains[it], sampleRate) }
                for (i in freqs.indices) {
                    val actual = filters.sumOf { f -> f.magnitudeDb(freqs[i], sampleRate) }
                    gains[i] = (gains[i] + (wanted[i] - actual)).coerceIn(-MAX_INTERNAL_GAIN_DB, MAX_INTERNAL_GAIN_DB)
                }
            }
        }

        val filters = buildList {
            freqs.indices.forEach { i -> if (gains[i] != 0.0) add(BiquadCoefficients.peaking(freqs[i], OCTAVE_Q, gains[i], sampleRate)) }
            if (preset.bassDb != 0f) add(BiquadCoefficients.lowShelf(BASS_SHELF_HZ, preset.bassDb.toDouble(), sampleRate))
            if (preset.trebleDb != 0f && TREBLE_SHELF_HZ < nyquistGuard) {
                add(BiquadCoefficients.highShelf(TREBLE_SHELF_HZ, preset.trebleDb.toDouble(), sampleRate))
            }
        }
        return EqDesign(sampleRate, filters, preset.preampDb.toDouble())
    }

    /**
     * Leva qualquer conjunto de bandas (ex.: preset criado para as 5 bandas do audiofx) para os 10 centros
     * do EQ próprio, interpolando em escala logarítmica de frequência.
     */
    fun resample(bands: List<EqBandGain>): List<EqBandGain> =
        EqDefaults.TEN_BAND_CENTERS_HZ.map { f -> EqBandGain(f, interpolateDb(bands, f)) }

    /** Interpolação linear do ganho em log(f); fora do intervalo, mantém o extremo. */
    fun interpolateDb(bands: List<EqBandGain>, hz: Float): Float {
        if (bands.isEmpty()) return 0f
        val sorted = bands.sortedBy { it.frequencyHz }
        if (hz <= sorted.first().frequencyHz) return sorted.first().gainDb
        if (hz >= sorted.last().frequencyHz) return sorted.last().gainDb
        val hi = sorted.indexOfFirst { it.frequencyHz >= hz }
        val a = sorted[hi - 1]; val b = sorted[hi]
        val t = (ln(hz.toDouble()) - ln(a.frequencyHz.toDouble())) / (ln(b.frequencyHz.toDouble()) - ln(a.frequencyHz.toDouble()))
        return (a.gainDb + (b.gainDb - a.gainDb) * t).toFloat()
    }
}
