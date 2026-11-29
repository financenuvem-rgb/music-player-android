package com.musicplayer.core.designsystem.theme

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Razão de contraste WCAG 2.x entre duas cores ARGB opacas. Texto normal exige >= 4,5:1 (seção 36). */
object Contrast {
    const val MIN_TEXT = 4.5

    fun ratio(argbA: Long, argbB: Long): Double {
        val la = luminance(argbA)
        val lb = luminance(argbB)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    fun luminance(argb: Long): Double {
        fun channel(shift: Int): Double {
            val c = ((argb shr shift) and 0xFF).toDouble() / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }
}
