package com.musicplayer.core.playback

/**
 * Reconhece o gesto de agitar pela sequência de picos de aceleração. Agitar com a mão gera de 6 a 10 picos
 * por segundo; caminhar ou correr gera até 3, e um tranco isolado gera 1 ou 2. Lógica pura.
 */
class ShakeDetector {
    private val peaks = ArrayDeque<Long>()
    private var above = false
    private var quietUntilMs = Long.MIN_VALUE

    /** Recebe uma leitura em g (1 = parado) e devolve true uma vez por gesto. */
    fun onSample(g: Float, timeMs: Long): Boolean {
        if (timeMs < quietUntilMs) return false
        if (above) {
            if (g < RELEASE_G) above = false
            return false
        }
        if (g < PEAK_G) return false
        above = true
        while (peaks.isNotEmpty() && timeMs - peaks.first() > WINDOW_MS) peaks.removeFirst()
        peaks.addLast(timeMs)
        if (peaks.size < PEAKS) return false
        peaks.clear()
        above = false
        quietUntilMs = timeMs + QUIET_MS
        return true
    }

    private companion object {
        const val PEAK_G = 2.2f
        const val RELEASE_G = 1.6f
        const val PEAKS = 4
        const val WINDOW_MS = 800L
        const val QUIET_MS = 1_500L
    }
}
