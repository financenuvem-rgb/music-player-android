package com.musicplayer.core.designsystem.theme

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/** Critério de Personalização (seção 36): nenhuma combinação de texto abaixo de 4,5:1. */
class ArcticContrastTest {
    private fun assertText(name: String, fg: Long, bg: Long) {
        val r = Contrast.ratio(fg, bg)
        assertWithMessage("%s contraste=%s", name, "%.2f".format(r)).that(r).isAtLeast(Contrast.MIN_TEXT)
    }

    @Test fun light_textPairs() = with(ArcticTokens.Light) {
        listOf(background, surface, surfaceVariant).forEach { bg ->
            assertText("deep/${bg.toString(16)}", deep, bg)
            assertText("secondary/${bg.toString(16)}", textSecondary, bg)
        }
        assertText("onPrimary/primary", onPrimary, primary)
        assertText("primary/background", primary, background)
        assertText("onError/error", onError, error)
    }

    @Test fun dark_textPairs() = with(ArcticTokens.Dark) {
        listOf(background, surface, surfaceVariant).forEach { bg ->
            assertText("deep/${bg.toString(16)}", deep, bg)
            assertText("secondary/${bg.toString(16)}", textSecondary, bg)
        }
        assertText("onPrimary/primary", onPrimary, primary)
        assertText("primary/background", primary, background)
        assertText("onError/error", onError, error)
    }

    @Test fun ratio_knownValues() {
        assertWithMessage("preto/branco").that(Contrast.ratio(0xFF000000, 0xFFFFFFFF)).isWithin(0.01).of(21.0)
        assertWithMessage("igual").that(Contrast.ratio(0xFF2F6FA8, 0xFF2F6FA8)).isWithin(0.001).of(1.0)
    }
}
