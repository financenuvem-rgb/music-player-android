package com.musicplayer.core.audio.dsp

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow

/**
 * Núcleo de processamento do EQ próprio, independente do Media3 (testável na JVM com sinais sintéticos).
 * Amostras float intercaladas em [-1, 1].
 *
 * - Troca de parâmetros sem estalo: a cadeia nova herda o estado da antiga e as saídas são
 *   cruzadas linearmente durante [crossfadeMs].
 * - Limitador de pico com ataque instantâneo: nenhuma amostra de saída passa de [ceiling].
 */
class EqProcessorCore(
    private val channels: Int,
    private val sampleRate: Int,
    crossfadeMs: Double = 10.0,
    releaseMs: Double = 80.0,
    val ceiling: Double = 10.0.pow(-0.3 / 20), // -0,3 dBFS
) {
    private val crossfadeFrames = max(1, (sampleRate * crossfadeMs / 1000).toInt())
    private val releaseCoef = 1 - exp(-1.0 / (sampleRate * releaseMs / 1000))

    private var current = Chain(EqDesign(sampleRate, emptyList(), 0.0))
    private var previous: Chain? = null
    private var fadePos = 0
    private var limiterGain = 1.0

    /** Ganho mínimo aplicado pelo limitador desde o último [resetStats] (1.0 = nunca atuou). */
    var minLimiterGain = 1.0
        private set

    val isIdentity: Boolean get() = previous == null && current.design.isIdentity

    fun setDesign(design: EqDesign) {
        require(design.sampleRate == sampleRate) { "taxa diferente" }
        val next = Chain(design)
        next.inheritState(current)
        previous = current
        current = next
        fadePos = 0
    }

    fun process(buffer: FloatArray, frames: Int) {
        var prev = previous
        for (f in 0 until frames) {
            val base = f * channels
            var peak = 0.0
            val mix = if (prev != null) (fadePos.toDouble() / crossfadeFrames) else 1.0
            for (ch in 0 until channels) {
                val x = buffer[base + ch].toDouble()
                var y = current.process(ch, x)
                if (prev != null) y = y * mix + prev.process(ch, x) * (1 - mix)
                scratch[ch] = y
                peak = max(peak, abs(y))
            }
            // Limitador: ataque instantâneo, liberação exponencial.
            val needed = if (peak * limiterGain > ceiling) ceiling / peak else 1.0
            limiterGain = if (needed < limiterGain) needed else limiterGain + (1.0 - limiterGain) * releaseCoef
            if (peak * limiterGain > ceiling) limiterGain = ceiling / peak
            if (limiterGain < minLimiterGain) minLimiterGain = limiterGain
            for (ch in 0 until channels) {
                buffer[base + ch] = (scratch[ch] * limiterGain).coerceIn(-ceiling, ceiling).toFloat()
            }
            if (prev != null && ++fadePos >= crossfadeFrames) {
                previous = null
                prev = null
            }
        }
        if (previous == null) fadePos = 0
    }

    fun reset() {
        current.reset(); previous = null; fadePos = 0; limiterGain = 1.0
    }

    fun resetStats() { minLimiterGain = 1.0 }

    private val scratch = DoubleArray(channels)

    private inner class Chain(val design: EqDesign) {
        private val coeffs = design.filters
        private val states = Array(channels) { Array(coeffs.size) { BiquadState() } }
        private val preamp = 10.0.pow(design.preampDb / 20)

        fun process(ch: Int, x: Double): Double {
            var y = x * preamp
            val st = states[ch]
            for (i in coeffs.indices) y = st[i].process(coeffs[i], y)
            return y
        }

        fun inheritState(other: Chain) {
            // Herda o estado das posições equivalentes para reduzir o transitório da troca.
            for (ch in 0 until channels) {
                val n = minOf(states[ch].size, other.states[ch].size)
                for (i in 0 until n) states[ch][i].copyFrom(other.states[ch][i])
            }
        }

        fun reset() = states.forEach { s -> s.forEach { it.reset() } }
    }
}
