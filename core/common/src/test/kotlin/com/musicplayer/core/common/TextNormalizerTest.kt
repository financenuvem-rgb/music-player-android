package com.musicplayer.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TextNormalizerTest {
    @Test fun removesAccentsAndCase() {
        assertThat(TextNormalizer.normalize("Ação & Reação")).isEqualTo("acao reacao")
        assertThat(TextNormalizer.normalize("CORAÇÃO Valente")).isEqualTo("coracao valente")
        assertThat(TextNormalizer.normalize("Beyoncé")).isEqualTo("beyonce")
    }

    @Test fun collapsesPunctuationAndSpaces() {
        assertThat(TextNormalizer.normalize("  AC/DC -- Back   in Black!! ")).isEqualTo("ac dc back in black")
    }

    @Test fun nullAndBlank() {
        assertThat(TextNormalizer.normalize(null)).isEmpty()
        assertThat(TextNormalizer.normalize("   ")).isEmpty()
    }

    @Test fun keepsNonLatinLetters() {
        assertThat(TextNormalizer.normalize("Sigur Rós – Ágætis byrjun")).isEqualTo("sigur ros agætis byrjun")
        assertThat(TextNormalizer.normalize("坂本龍一")).isEqualTo("坂本龍一")
    }

    @Test fun key_joinsNormalizedParts() {
        assertThat(TextNormalizer.key("Caetano Veloso", "Transa")).isEqualTo("caetano veloso|transa")
        assertThat(TextNormalizer.key(null, "Álbum")).isEqualTo("|album")
    }
}
