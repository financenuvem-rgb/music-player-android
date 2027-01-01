package com.musicplayer.core.designsystem.theme

/**
 * Véu da cor do tema sobre a foto de fundo. Usa o mais fraco que ainda mantém o texto com contraste mínimo
 * sobre todos os pontos de uma miniatura da foto. Sem dependência do Android.
 */
object PhotoScrim {
    fun light(pixels: IntArray): Float = alpha(pixels, ArcticTokens.Light.background, ArcticTokens.Light.deep)
    fun dark(pixels: IntArray): Float = alpha(pixels, ArcticTokens.Dark.background, ArcticTokens.Dark.deep)

    internal fun alpha(pixels: IntArray, veil: Long, text: Long): Float {
        var step = MIN_STEP
        for (pixel in pixels) {
            while (step < 100 && Contrast.ratio(text, mix(pixel.toLong(), veil, step / 100.0)) < Contrast.MIN_TEXT) step++
        }
        return step / 100f
    }

    /** Cor resultante de [veil] com opacidade [alpha] sobre [pixel]. */
    internal fun mix(pixel: Long, veil: Long, alpha: Double): Long {
        fun channel(shift: Int): Long {
            val under = (pixel shr shift) and 0xFF
            val over = (veil shr shift) and 0xFF
            return (under + (over - under) * alpha).toLong().coerceIn(0, 255) shl shift
        }
        return 0xFF000000 or channel(16) or channel(8) or channel(0)
    }

    /** Folga para detalhes menores que a miniatura. */
    private const val MIN_STEP = 45
}
