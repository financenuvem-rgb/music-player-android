package com.musicplayer.core.audio.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Coeficientes normalizados (a0 = 1) de um filtro biquad, fórmulas do "Audio EQ Cookbook" (R. Bristow-Johnson).
 */
data class BiquadCoefficients(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double) {

    /** Magnitude em dB na frequência [hz] para a taxa [sampleRate]. */
    fun magnitudeDb(hz: Double, sampleRate: Int): Double {
        val w = 2 * PI * hz / sampleRate
        val c1 = cos(w); val s1 = sin(w); val c2 = cos(2 * w); val s2 = sin(2 * w)
        val numRe = b0 + b1 * c1 + b2 * c2; val numIm = -(b1 * s1 + b2 * s2)
        val denRe = 1 + a1 * c1 + a2 * c2; val denIm = -(a1 * s1 + a2 * s2)
        return 20 * log10(hypot(numRe, numIm) / hypot(denRe, denIm))
    }

    companion object {
        val IDENTITY = BiquadCoefficients(1.0, 0.0, 0.0, 0.0, 0.0)

        fun peaking(hz: Double, q: Double, gainDb: Double, sampleRate: Int): BiquadCoefficients {
            if (gainDb == 0.0) return IDENTITY
            val a = 10.0.pow(gainDb / 40)
            val w0 = 2 * PI * hz / sampleRate
            val alpha = sin(w0) / (2 * q)
            val cw = cos(w0)
            return normalize(1 + alpha * a, -2 * cw, 1 - alpha * a, 1 + alpha / a, -2 * cw, 1 - alpha / a)
        }

        fun lowShelf(hz: Double, gainDb: Double, sampleRate: Int): BiquadCoefficients {
            if (gainDb == 0.0) return IDENTITY
            val a = 10.0.pow(gainDb / 40)
            val w0 = 2 * PI * hz / sampleRate
            val cw = cos(w0)
            val alpha = sin(w0) / 2 * sqrt(2.0) // S = 1
            val sa = 2 * sqrt(a) * alpha
            return normalize(
                a * ((a + 1) - (a - 1) * cw + sa), 2 * a * ((a - 1) - (a + 1) * cw), a * ((a + 1) - (a - 1) * cw - sa),
                (a + 1) + (a - 1) * cw + sa, -2 * ((a - 1) + (a + 1) * cw), (a + 1) + (a - 1) * cw - sa,
            )
        }

        fun highShelf(hz: Double, gainDb: Double, sampleRate: Int): BiquadCoefficients {
            if (gainDb == 0.0) return IDENTITY
            val a = 10.0.pow(gainDb / 40)
            val w0 = 2 * PI * hz / sampleRate
            val cw = cos(w0)
            val alpha = sin(w0) / 2 * sqrt(2.0)
            val sa = 2 * sqrt(a) * alpha
            return normalize(
                a * ((a + 1) + (a - 1) * cw + sa), -2 * a * ((a - 1) + (a + 1) * cw), a * ((a + 1) + (a - 1) * cw - sa),
                (a + 1) - (a - 1) * cw + sa, 2 * ((a - 1) - (a + 1) * cw), (a + 1) - (a - 1) * cw - sa,
            )
        }

        private fun normalize(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) =
            BiquadCoefficients(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
    }
}

/** Estado de um biquad por canal (forma direta II transposta, precisão dupla para estabilidade em graves). */
class BiquadState {
    var z1 = 0.0
    var z2 = 0.0

    fun process(c: BiquadCoefficients, x: Double): Double {
        val y = c.b0 * x + z1
        z1 = c.b1 * x - c.a1 * y + z2
        z2 = c.b2 * x - c.a2 * y
        return y
    }

    fun copyFrom(other: BiquadState) { z1 = other.z1; z2 = other.z2 }

    fun reset() { z1 = 0.0; z2 = 0.0 }
}
