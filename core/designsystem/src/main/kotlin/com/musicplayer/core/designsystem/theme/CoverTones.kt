package com.musicplayer.core.designsystem.theme

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Cor do player derivada da capa (seção 17). Só a matiz vem da imagem; claridade e saturação são fixadas
 * aqui para que textos e ícones mantenham o contraste mínimo com qualquer capa. Sem dependência do Android.
 */
data class CoverTones(
    /** Fundo do player clássico nos temas claro e escuro. */
    val light: Long,
    val dark: Long,
    /** Superfície escura para texto branco (cartão do Início e fundo do player imersivo). */
    val deep: Long,
    /** Destaque claro sobre [deep]; o conteúdo em cima dele usa [onAccent]. */
    val accent: Long,
) {
    companion object {
        const val onDeep = 0xFFFFFFFF
        const val onDeepSecondary = 0xFFDCE6F0
        const val onAccent = 0xFF101A26

        /** Arctic Blue, usado quando a faixa não tem capa ou a capa não tem cor. */
        val Default = fromHues(HUE_ARCTIC, HUE_ARCTIC, neutral = false)

        private const val HUE_ARCTIC = 208f
        private const val BUCKETS = 24

        /** [pixels] em ARGB; basta uma versão reduzida da capa (ex.: 24 × 24). */
        fun from(pixels: IntArray): CoverTones {
            val area = FloatArray(BUCKETS)
            val vivid = FloatArray(BUCKETS)
            val hsl = FloatArray(3)
            for (p in pixels) {
                toHsl(p, hsl)
                val (h, s, l) = hsl
                if (s < 0.12f || l < 0.06f || l > 0.95f) continue
                val b = ((h / 360f) * BUCKETS).toInt().coerceIn(0, BUCKETS - 1)
                area[b] += s
                // O destaque favorece cores vivas de claridade média, mesmo em área menor que a do fundo.
                val mid = 1f - abs(2f * l - 1.1f).coerceAtMost(1f)
                vivid[b] += s * s * mid * mid
            }
            if (area.sum() < pixels.size * 0.02f) return fromHues(HUE_ARCTIC, HUE_ARCTIC, neutral = true)
            return fromHues(center(area), center(vivid), neutral = false)
        }

        private fun center(buckets: FloatArray) = (buckets.indices.maxBy { buckets[it] } + 0.5f) * 360f / BUCKETS

        private fun fromHues(base: Float, accent: Float, neutral: Boolean): CoverTones {
            val k = if (neutral) 0.25f else 1f
            return CoverTones(
                light = hsl(base, 0.44f * k, 0.935f),
                dark = hsl(base, 0.46f * k, 0.13f),
                deep = hsl(base, 0.45f * k, 0.20f),
                accent = hsl(accent, 0.84f * k, 0.72f),
            )
        }

        private fun toHsl(argb: Int, out: FloatArray) {
            val r = ((argb shr 16) and 0xFF) / 255f
            val g = ((argb shr 8) and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f
            val hi = max(r, max(g, b))
            val lo = min(r, min(g, b))
            val d = hi - lo
            val l = (hi + lo) / 2f
            val h = when {
                d == 0f -> 0f
                hi == r -> 60f * (((g - b) / d + 6f) % 6f)
                hi == g -> 60f * ((b - r) / d + 2f)
                else -> 60f * ((r - g) / d + 4f)
            }
            out[0] = h
            out[1] = if (d == 0f) 0f else d / (1f - abs(2f * l - 1f))
            out[2] = l
        }

        internal fun hsl(h: Float, s: Float, l: Float): Long {
            val c = (1f - abs(2f * l - 1f)) * s
            val x = c * (1f - abs((h / 60f) % 2f - 1f))
            val m = l - c / 2f
            val (r, g, b) = when ((h / 60f).toInt() % 6) {
                0 -> Triple(c, x, 0f)
                1 -> Triple(x, c, 0f)
                2 -> Triple(0f, c, x)
                3 -> Triple(0f, x, c)
                4 -> Triple(x, 0f, c)
                else -> Triple(c, 0f, x)
            }
            fun ch(v: Float) = ((v + m) * 255f + 0.5f).toLong().coerceIn(0, 255)
            return (0xFFL shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
        }
    }
}
