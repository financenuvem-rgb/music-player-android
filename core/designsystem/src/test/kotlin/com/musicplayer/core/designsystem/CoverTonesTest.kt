package com.musicplayer.core.designsystem.theme

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class CoverTonesTest {
    private fun atLeast(min: Double, fg: Long, bg: Long, name: String) =
        assertWithMessage(name).that(Contrast.ratio(fg, bg)).isAtLeast(min)

    /** Qualquer matiz de capa precisa manter texto >= 4,5:1 e ícones >= 3:1 (seção 17). */
    @Test fun everyHue_keepsMinimumContrast() {
        for (h in 0 until 360 step 5) for (s in listOf(0.2f, 0.6f, 1f)) {
            val argb = CoverTones.hsl(h.toFloat(), s, 0.5f).toInt()
            val t = CoverTones.from(IntArray(64) { argb })
            atLeast(4.5, ArcticTokens.Light.deep, t.light, "claro $h título")
            atLeast(4.5, ArcticTokens.Light.textSecondary, t.light, "claro $h secundário")
            atLeast(3.0, ArcticTokens.Light.primary, t.light, "claro $h ícone")
            atLeast(4.5, ArcticTokens.Dark.deep, t.dark, "escuro $h título")
            atLeast(4.5, ArcticTokens.Dark.textSecondary, t.dark, "escuro $h secundário")
            atLeast(3.0, ArcticTokens.Dark.primary, t.dark, "escuro $h ícone")
            atLeast(4.5, CoverTones.onDeep, t.deep, "imersivo $h título")
            atLeast(4.5, CoverTones.onDeepSecondary, t.deep, "imersivo $h secundário")
            atLeast(3.0, t.accent, t.deep, "imersivo $h destaque")
            atLeast(4.5, CoverTones.onAccent, t.accent, "destaque $h")
        }
    }

    @Test fun dominantArea_givesBase_andVividColor_givesAccent() {
        // Capa azul-escura com um sol laranja: fundo azul, destaque laranja.
        val pixels = IntArray(100) { if (it < 80) 0xFF123A5E.toInt() else 0xFFF2A65A.toInt() }
        val t = CoverTones.from(pixels)
        assertThat(t.deep and 0xFF).isGreaterThan((t.deep shr 16) and 0xFF)
        assertThat((t.accent shr 16) and 0xFF).isGreaterThan(t.accent and 0xFF)
    }

    @Test fun greyCover_staysNeutral() {
        val t = CoverTones.from(IntArray(100) { 0xFF777777.toInt() })
        val r = (t.light shr 16) and 0xFF
        val b = t.light and 0xFF
        assertThat(b - r).isLessThan(12L)
    }
}
