package com.musicplayer.core.playback

/**
 * Regra da seção 16: a faixa conta como tocada após 30 s ou 50% da duração, o que vier primeiro.
 * Soma só o tempo realmente ouvido, então avançar na barra não conta. Lógica pura.
 */
class ListenCounter {
    private var listenedMs = 0L
    private var counted = false

    /** Nova faixa (ou a mesma recomeçando no modo repetir uma). */
    fun reset() {
        listenedMs = 0
        counted = false
    }

    /** Soma [elapsedMs] de áudio e devolve true uma única vez, quando a faixa passa a contar. */
    fun listened(elapsedMs: Long, durationMs: Long): Boolean {
        if (counted) return false
        listenedMs += elapsedMs.coerceAtLeast(0)
        val threshold = if (durationMs > 0) minOf(MAX_THRESHOLD_MS, durationMs / 2) else MAX_THRESHOLD_MS
        if (listenedMs < threshold) return false
        counted = true
        return true
    }

    private companion object {
        const val MAX_THRESHOLD_MS = 30_000L
    }
}
